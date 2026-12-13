package com.butcher.skymaxx.synth;

import com.butcher.skymaxx.SkyMaxx;

import javax.sound.sampled.AudioFormat;
import javax.sound.sampled.AudioSystem;
import javax.sound.sampled.DataLine;
import javax.sound.sampled.SourceDataLine;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.ConcurrentLinkedQueue;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * A tiny software synthesiser with its own audio output.
 *
 * <p>This deliberately does not go through the Minecraft sound system. Every sound in the animation
 * is generated here, which means the game audio can be silenced completely for the duration - there
 * is no stray vanilla sample left playing that could hint at the result before the totem shows it.
 * It also means the mod ships no audio files.
 *
 * <p>A background thread renders blocks of samples into a {@link SourceDataLine}. Voices are added
 * from the game thread through a queue and are only ever touched by the audio thread after that.
 *
 * <h2>Not going silent for good</h2>
 *
 * <p>The user, 2026-09-21: "animation sounds randomly stop working after some point. It may have to do
 * with it clashing with other mods." Four ways the output could die for the rest of a session, all
 * closed here:
 *
 * <ul>
 *   <li><b>A device that went away.</b> The line was opened once at startup, on whatever the default
 *       output was then, and kept forever. Unplug a headset, let a monitor with speakers sleep, switch
 *       the default device, and the mod kept writing to a device that was no longer there - so its
 *       sound went nowhere, or the write threw until the engine gave up on itself. The line is now
 *       <b>closed whenever nothing has sounded for a few seconds</b> and opened again, on the current
 *       default, the next time something plays - which is every reveal, since the pre-roll wakes it
 *       ({@link #keepAwake}) before the kill.</li>
 *   <li><b>A write that never returns.</b> A line whose device stops taking samples blocks the audio
 *       thread forever, with no exception to see. The game thread now watches for the thread going
 *       quiet ({@link #watchdog}) and starts a fresh one on a fresh line; the stuck one is abandoned
 *       and can never touch the mix again.</li>
 *   <li><b>Giving up for good.</b> A run of failures used to switch audio off until the game restarted.
 *       Now the line is closed and opened again, with a pause that grows while it keeps failing.</li>
 *   <li><b>Another mod's mixer.</b> {@code AudioSystem} hands out the first mixer any installed library
 *       offers - and mods bundle sound libraries that register their own. The line is now opened on
 *       the JDK's own output first ({@link #openLine}), and only on anything else if that fails.</li>
 * </ul>
 *
 * <h2>Not cutting out</h2>
 *
 * <p>Four things were making it drop sound mid-animation, and all four are handled here:
 *
 * <ul>
 *   <li>The output line held about twenty milliseconds of audio. One slow frame anywhere in the game
 *       and it ran dry. It now holds {@value #BUFFER_BLOCKS} blocks, comfortably over a tenth of a
 *       second, and is primed with silence before the first note so the cushion exists from the
 *       start.</li>
 *   <li>Clearing the voice list from the game thread while the audio thread walked it threw out of
 *       the render loop, and the catch-all below then disabled sound for the rest of the session.
 *       Silencing is a flag the audio thread reads instead.</li>
 *   <li>One unlucky exception disabled audio permanently. It now takes a run of them, and the voice
 *       that threw is dropped rather than the engine.</li>
 *   <li>Rendering was doing millions of {@code sin} and {@code exp} calls a second; see
 *       {@link Waveform}. The thread also asks for priority now, because it is competing with a
 *       render loop that will happily use every core.</li>
 * </ul>
 */
public final class SynthEngine {

    private static final float SAMPLE_RATE = 44100.0F;
    private static final int BLOCK = 512;

    /** Output line depth, in blocks. 16 blocks is 186ms of slack against a stuttering game thread. */
    private static final int BUFFER_BLOCKS = 16;

    /** Silence written before the first note so the line starts with its cushion already full. */
    private static final int PRIME_BLOCKS = 6;

    /**
     * Voices sounding at once.
     *
     * <p>A gong plus its tail, a full drum row and the rotation ticks is about thirty, and the payout
     * is the busy one - a fanfare, its pads, the bell run and thirty coin grains over two seconds.
     * The cap is a backstop so a bug cannot spiral into an underrun, and it is generous because of
     * what happens when it is reached: the oldest voice is dropped, and the oldest voice in the middle
     * of a payout is the sustained chord under it. Hitting this is heard as the fanfare disappearing.
     */
    private static final int MAX_VOICES = 192;

    /** Consecutive failures to open or write before the engine reports itself broken (it keeps trying). */
    private static final int FAILURES_BEFORE_GIVING_UP = 8;

    /**
     * How long the mix has to have been silent - no voice, no timer, nothing queued - before the line is
     * closed, in nanoseconds. Long enough for any tail to ring out; see "Not going silent for good".
     */
    private static final long IDLE_CLOSE_NANOS = 4_000_000_000L;

    /** How long the audio thread may go without finishing a write before it is taken to be stuck. */
    private static final long STUCK_NANOS = 1_500_000_000L;

    /**
     * How fast a duck recovers, as a fraction of the way back per second.
     *
     * <p>Fast enough that the bed is audibly back before the next bar, slow enough that the return
     * is a swell rather than a switch. This is the half of a sidechain that people actually hear.
     */
    private static final float DUCK_RECOVERY = 4.6F;

    /** How much of the way back a duck comes in one block. Worked out once, not per block. */
    private static final float DUCK_STEP =
            1.0F - (float) Math.exp(-DUCK_RECOVERY * BLOCK / SAMPLE_RATE);

    /**
     * One queued voice, and which bus it belongs on.
     *
     * <p>The bed is the drums, the riff, the drone and the sustained pads - everything that is
     * playing continuously and that a landing has to be heard over. Everything else is an event, and
     * events are never ducked, because an event is what the ducking is for.
     */
    private record Queued(Voice voice, boolean bed) {
    }

    private final ConcurrentLinkedQueue<Queued> pending = new ConcurrentLinkedQueue<>();
    private final List<Voice> active = new ArrayList<>();
    private final List<Voice> activeBed = new ArrayList<>();
    private final Reverb reverb = new Reverb(SAMPLE_RATE);

    /** Something to run on the audio thread once its delay is up. */
    private record Delayed(float seconds, Runnable action) {
    }

    private final ConcurrentLinkedQueue<Delayed> queuedActions = new ConcurrentLinkedQueue<>();
    private final List<Delayed> timers = new ArrayList<>();

    /** Scratch, owned by the audio thread and allocated once. */
    private final float[] eventL = new float[BLOCK];
    private final float[] eventR = new float[BLOCK];
    private final float[] bedL = new float[BLOCK];
    private final float[] bedR = new float[BLOCK];
    private final float[] send = new float[BLOCK];

    /** Bumped from the game thread to ask the audio thread to drop everything it is holding. */
    private final AtomicInteger silenceRequests = new AtomicInteger();
    private int silenceHandled;
    private final AtomicInteger bedSilenceRequests = new AtomicInteger();
    private int bedSilenceHandled;

    /**
     * The deepest duck asked for since the audio thread last looked, in thousandths.
     *
     * <p>A duck is how a big sound is made to land into a hole rather than into a mix: the bed is
     * pulled down for a moment so the new thing arrives on its own, and then swells back underneath
     * it. Cutting what is already there is louder than adding another layer on top of it, and it is
     * the one lesson from a slot floor that costs nothing to take.
     *
     * <p><b>It applies to the bed and to nothing else.</b> It used to be a gain on the whole output,
     * which is not a duck - it is a volume knob, and it turned down the very sound it had just made
     * room for. The payout asked for the deepest duck in the mod and then arrived at a seventh of its
     * level and swelled up over the next half second, which is heard, accurately, as the sound
     * cutting out at the best moment. The bed and the events are separate buses now and only the bed
     * is touched.
     *
     * <p>Held as a single atomic accumulated with max, rather than as a field, because the game
     * thread writes it and the audio thread owns everything else in the mix. Reading and clearing it
     * once a block is race free, and eleven milliseconds is finer than any duck worth hearing.
     */
    private final AtomicInteger duckRequest = new AtomicInteger();

    /** Current gain reduction on the bed, 1 for none. Audio thread only. */
    private float duck = 1.0F;

    private volatile float master = 0.85F;
    private volatile boolean running;
    private volatile boolean broken;
    private Thread thread;
    /** The line the current audio thread writes to, or null while it is closed for being idle. */
    private volatile SourceDataLine line;

    /**
     * Bumped whenever a new audio thread takes over from a stuck one. A thread whose generation is not
     * the current one stops at once and never touches the mix again.
     */
    private volatile int generation;

    /** Held by the audio thread while it mixes a block, so an old one waking up can never mix beside a new one. */
    private final Object mixLock = new Object();

    /** When the audio thread last finished a write, or 0 while it is not writing. */
    private volatile long lastWriteNanos;

    /** Until when the line is kept open even with nothing sounding: a reveal is up or about to be. */
    private volatile long awakeUntilNanos;

    /** 0-1. The slider in the settings screen writes straight to this. */
    public void setMaster(float value) {
        this.master = value < 0.0F ? 0.0F : (value > 1.0F ? 1.0F : value);
    }

    public boolean broken() {
        return broken;
    }

    /**
     * Starts the audio thread. The line itself is opened by that thread the first time there is
     * something to play, and closed again once the mix has been silent a while - see the class note.
     */
    public synchronized void start() {
        if (running) {
            return;
        }
        running = true;
        startThread();
    }

    private synchronized void startThread() {
        int mine = ++generation;
        lastWriteNanos = 0L;
        thread = new Thread(() -> run(mine), "SkyMaxx-Synth");
        thread.setDaemon(true);
        try {
            // Losing the race against the render thread is exactly what a dropout sounds like.
            thread.setPriority(Thread.MAX_PRIORITY);
        } catch (Throwable ignored) {
            // A security manager or an exotic JVM may refuse; the default priority still works.
        }
        thread.start();
    }

    public synchronized void shutdown() {
        running = false;
        generation++;
        if (thread != null) {
            try {
                thread.join(400);
            } catch (InterruptedException ignored) {
                Thread.currentThread().interrupt();
            }
            thread = null;
        }
        closeLineAsync(line);
        line = null;
    }

    /**
     * Keeps the line open for the next few seconds whether or not anything is sounding - and opens it
     * now if it was closed for being idle, so the first note of a reveal does not wait on a device.
     * Called every frame something of a reveal owns the screen, from the pre-roll on.
     */
    public void keepAwake() {
        awakeUntilNanos = System.nanoTime() + IDLE_CLOSE_NANOS;
    }

    /**
     * Called from the game thread every tick. If the audio thread has not finished a write for well over
     * a second while it has a line open, the write is stuck - the device stopped taking samples - and a
     * fresh thread on a fresh line takes over. The stuck one is left to die: it checks its generation
     * before it could ever touch the mix again.
     */
    public void watchdog() {
        long last = lastWriteNanos;
        if (!running || last == 0L || line == null) {
            return;
        }
        if (System.nanoTime() - last > STUCK_NANOS) {
            SkyMaxx.LOGGER.warn("[SkyMaxx] the sound output stopped taking audio; reopening it");
            SourceDataLine stuck = line;
            line = null;
            synchronized (this) {
                if (!running) {
                    return;
                }
                startThread();
            }
            closeLineAsync(stuck);
        }
    }

    /**
     * Opens a line on the JDK's own output for the system default device, or anything else that will
     * take the format if that fails. Mods can bundle sound libraries that register mixers of their own,
     * and {@code AudioSystem} would otherwise hand out the first one on offer.
     */
    private static SourceDataLine openLine(AudioFormat format) throws Exception {
        DataLine.Info info = new DataLine.Info(SourceDataLine.class, format);
        Exception firstProblem = null;
        for (javax.sound.sampled.Mixer.Info mixerInfo : AudioSystem.getMixerInfo()) {
            try {
                javax.sound.sampled.Mixer mixer = AudioSystem.getMixer(mixerInfo);
                if (!mixer.getClass().getName().startsWith("com.sun.media.sound.")
                        || !mixer.isLineSupported(info)) {
                    continue;
                }
                SourceDataLine candidate = (SourceDataLine) mixer.getLine(info);
                candidate.open(format, BLOCK * 4 * BUFFER_BLOCKS);
                candidate.start();
                return candidate;
            } catch (Exception e) {
                if (firstProblem == null) {
                    firstProblem = e;
                }
            }
        }
        if (!AudioSystem.isLineSupported(info)) {
            throw firstProblem != null ? firstProblem : new IllegalStateException("no audio output");
        }
        SourceDataLine fallback = (SourceDataLine) AudioSystem.getLine(info);
        fallback.open(format, BLOCK * 4 * BUFFER_BLOCKS);
        fallback.start();
        return fallback;
    }

    /** Closes a line off the calling thread: closing one whose write is stuck can block. */
    private static void closeLineAsync(SourceDataLine old) {
        if (old == null) {
            return;
        }
        Thread closer = new Thread(() -> {
            try {
                old.stop();
                old.flush();
                old.close();
            } catch (Throwable ignored) {
                // Closing a line that the mixer already tore down is not worth reporting.
            }
        }, "SkyMaxx-Synth-Close");
        closer.setDaemon(true);
        closer.start();
    }

    /**
     * Queue a voice on the event bus, which is never ducked. Safe from any thread.
     *
     * <p>This is the default, and deliberately: a voice that cannot be ducked cannot be mysteriously
     * quiet. Anything that should get out of the way of the next landing has to say so.
     */
    public void play(Voice voice) {
        enqueue(voice, false);
    }

    /**
     * Queue a voice on the bed, which is what ducking pulls down.
     *
     * <p>The drums, the riff, the drone, the risers and the sustained pads - the things that are
     * playing continuously and that a landing has to be heard over.
     */
    public void playBed(Voice voice) {
        enqueue(voice, true);
    }

    private void enqueue(Voice voice, boolean bed) {
        if (!running || voice == null) {
            return;
        }
        // Guard against runaway scheduling if something ever loops badly.
        if (pending.size() < 512) {
            pending.add(new Queued(voice, bed));
        }
    }

    /**
     * Runs something on the audio thread after a delay.
     *
     * <p>This used to be a silent voice that did its work when its time was up, which was cheap and
     * needed no scheduler - and put thirty of them in the voice list during a payout, competing for
     * the cap with the fanfare they were queueing. They live in their own list now, so a cascade
     * cannot evict the chord it is cascading over.
     *
     * <p>Dies with the rest of the mix on {@link #silence()}, so a cascade queued a second ago cannot
     * outlive the animation that queued it.
     */
    public void after(float seconds, Runnable action) {
        if (!running || action == null) {
            return;
        }
        if (queuedActions.size() < 512) {
            queuedActions.add(new Delayed(seconds, action));
        }
    }

    /**
     * Pulls everything already sounding down for a moment, so the next thing lands on its own.
     *
     * <p>Called immediately before the sound it is making room for. Depth 1 silences the bed; a
     * landing wants about half of that and the break at the corner of the top mask wants rather more.
     * Asking for one when no bed is running does nothing at all, which is the correct amount.
     *
     * @param depth 0 to 1, how far down the bed is pulled
     */
    public void duck(float depth) {
        int milli = (int) (Math.max(0.0F, Math.min(1.0F, depth)) * 1000.0F);
        duckRequest.accumulateAndGet(milli, Math::max);
    }

    /**
     * Drops everything currently sounding.
     *
     * <p>Only ever sets a flag: the voice list belongs to the audio thread, and reaching into it from
     * the game thread was what used to kill the sound for the rest of the session.
     */
    public void silence() {
        pending.clear();
        queuedActions.clear();
        silenceRequests.incrementAndGet();
        duckRequest.set(0);
    }

    /**
     * Drops the bed and leaves everything else sounding.
     *
     * <p>For the moment a run stops being a run: the drums, the riff and the build go, and the thing
     * that just happened - and the tail of whatever was ringing when it did - carries on into the
     * quiet. A duck would only lean on them for a moment and let them back up, which is the opposite
     * of what an ending needs. Sets a flag for the same reason {@link #silence} does.
     */
    public void silenceBed() {
        bedSilenceRequests.incrementAndGet();
    }

    // ------------------------------------------------------------ audio thread

    private void run(int mine) {
        byte[] out = new byte[BLOCK * 4];
        AudioFormat format = new AudioFormat(SAMPLE_RATE, 16, 2, true, false);
        SourceDataLine own = null;
        int failures = 0;
        long quietSince = 0L;

        while (running && mine == generation) {
            try {
                if (own == null) {
                    // Nothing to play and nobody about to: wait with the device let go.
                    if (!hasWork() && System.nanoTime() > awakeUntilNanos) {
                        lastWriteNanos = 0L;
                        Thread.sleep(15L);
                        continue;
                    }
                    own = openLine(format);
                    if (mine != generation) {
                        closeLineAsync(own);
                        return;
                    }
                    line = own;
                    // Counted from here, so a priming write that never returns is caught too.
                    lastWriteNanos = System.nanoTime();
                    broken = false;
                    failures = 0;
                    quietSince = 0L;
                    // Prime the line so the very first note is not racing an empty buffer.
                    java.util.Arrays.fill(out, (byte) 0);
                    for (int i = 0; i < PRIME_BLOCKS; i++) {
                        own.write(out, 0, out.length);
                    }
                    lastWriteNanos = System.nanoTime();
                }
                boolean sounding;
                synchronized (mixLock) {
                    if (mine != generation) {
                        return;
                    }
                    renderBlock(out);
                    sounding = hasWork();
                }
                own.write(out, 0, out.length);
                if (mine != generation) {
                    // Taken over while this write was stuck; the new thread owns everything now.
                    return;
                }
                long now = System.nanoTime();
                lastWriteNanos = now;
                failures = 0;
                if (sounding || now < awakeUntilNanos) {
                    quietSince = 0L;
                } else if (quietSince == 0L) {
                    quietSince = now;
                } else if (now - quietSince > IDLE_CLOSE_NANOS) {
                    // Silent for a while: let the device go, so the next reveal opens a line on whatever
                    // the default output is by then.
                    line = null;
                    lastWriteNanos = 0L;
                    closeLineAsync(own);
                    own = null;
                }
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                return;
            } catch (Throwable t) {
                if (mine != generation) {
                    return;
                }
                failures++;
                if (failures == 1 || failures == FAILURES_BEFORE_GIVING_UP) {
                    SkyMaxx.LOGGER.warn("[SkyMaxx] sound output failed ({}); trying again", failures, t);
                }
                if (failures >= FAILURES_BEFORE_GIVING_UP) {
                    broken = true;
                }
                line = null;
                lastWriteNanos = 0L;
                closeLineAsync(own);
                own = null;
                synchronized (mixLock) {
                    active.clear();
                    activeBed.clear();
                    timers.clear();
                }
                try {
                    // Longer between tries while it keeps failing, never longer than a few seconds.
                    Thread.sleep(Math.min(5_000L, 100L * failures * failures));
                } catch (InterruptedException e) {
                    Thread.currentThread().interrupt();
                    return;
                }
            }
        }
        if (own != null && mine != generation) {
            closeLineAsync(own);
        }
    }

    /** True while anything is sounding, waiting to sound, or scheduled. Audio thread only. */
    private boolean hasWork() {
        return !pending.isEmpty() || !queuedActions.isEmpty() || !active.isEmpty()
                || !activeBed.isEmpty() || !timers.isEmpty();
    }

    /**
     * One block of the mix: voices in, reverb, duck the bed, headroom, soft clip, 16 bit out.
     *
     * <p>Separate from the thread that normally calls it, so the whole sound design can be rendered
     * and measured without an audio device. That is where the number in {@link Voice#HEADROOM} comes
     * from, and it is the only way to know whether a change to the arrangement has quietly started
     * clipping. See {@code tools/RenderAudio.java}.
     *
     * <p>Two buses. The bed - drums, riff, drone, risers, sustained pads - is ducked; the events are
     * not. That split is the whole of the duck being a duck rather than a volume knob, and the reverb
     * runs into the event bus so a tail is never yanked out from under the thing that caused it.
     *
     * @param out interleaved little endian 16 bit stereo, {@code BLOCK * 4} bytes
     */
    public void renderBlock(byte[] out) {
        int requested = silenceRequests.get();
        if (requested != silenceHandled) {
            silenceHandled = requested;
            active.clear();
            activeBed.clear();
            timers.clear();
            reverb.reset();
            duck = 1.0F;
        }

        int bedRequested = bedSilenceRequests.get();
        if (bedRequested != bedSilenceHandled) {
            bedSilenceHandled = bedRequested;
            activeBed.clear();
            duck = 1.0F;
        }

        Queued q;
        while ((q = pending.poll()) != null) {
            List<Voice> into = q.bed() ? activeBed : active;
            if (into.size() >= MAX_VOICES) {
                // Oldest first: the newest sound is the one the player is waiting on.
                into.remove(0);
            }
            into.add(q.voice());
        }

        // Timers first, so anything they queue is heard in this block rather than the next.
        Delayed d;
        while ((d = queuedActions.poll()) != null) {
            timers.add(d);
        }
        float blockSeconds = BLOCK / SAMPLE_RATE;
        for (int i = timers.size() - 1; i >= 0; i--) {
            Delayed timer = timers.get(i);
            float left = timer.seconds() - blockSeconds;
            if (left > 0.0F) {
                timers.set(i, new Delayed(left, timer.action()));
                continue;
            }
            timers.remove(i);
            try {
                timer.action().run();
            } catch (Throwable t) {
                SkyMaxx.LOGGER.warn("[SkyMaxx] a scheduled sound failed", t);
            }
        }
        // Whatever those just queued joins this block too.
        while ((q = pending.poll()) != null) {
            List<Voice> into = q.bed() ? activeBed : active;
            if (into.size() >= MAX_VOICES) {
                into.remove(0);
            }
            into.add(q.voice());
        }

        java.util.Arrays.fill(eventL, 0.0F);
        java.util.Arrays.fill(eventR, 0.0F);
        java.util.Arrays.fill(bedL, 0.0F);
        java.util.Arrays.fill(bedR, 0.0F);
        java.util.Arrays.fill(send, 0.0F);

        render(active, eventL, eventR);
        render(activeBed, bedL, bedR);

        // Into the event bus, so a gong's tail is never pulled down by a duck that arrived after it.
        reverb.process(send, eventL, eventR, BLOCK);

        // The duck, taken all at once at the top of the block it was asked for, then let back up.
        int wanted = duckRequest.getAndSet(0);
        if (wanted > 0) {
            duck = Math.min(duck, 1.0F - wanted / 1000.0F);
        }
        float start = duck;
        duck += (1.0F - duck) * DUCK_STEP;
        float slope = (duck - start) / BLOCK;

        float g = master * Voice.HEADROOM;
        int k = 0;
        for (int i = 0; i < BLOCK; i++) {
            float bedGain = start + slope * i;
            // Soft clip so a pile-up of voices distorts gracefully instead of tearing.
            int li = pcm(softClip((eventL[i] + bedL[i] * bedGain) * g));
            int ri = pcm(softClip((eventR[i] + bedR[i] * bedGain) * g));
            out[k++] = (byte) (li & 0xFF);
            out[k++] = (byte) ((li >> 8) & 0xFF);
            out[k++] = (byte) (ri & 0xFF);
            out[k++] = (byte) ((ri >> 8) & 0xFF);
        }
    }

    /** Renders one bus, dropping any voice that has finished or thrown. */
    private void render(List<Voice> voices, float[] l, float[] r) {
        for (int i = voices.size() - 1; i >= 0; i--) {
            boolean alive;
            try {
                alive = voices.get(i).render(l, r, send, BLOCK, SAMPLE_RATE);
            } catch (Throwable t) {
                // One bad voice must not take the mixer with it.
                alive = false;
                SkyMaxx.LOGGER.warn("[SkyMaxx] a voice failed to render", t);
            }
            if (!alive) {
                voices.remove(i);
            }
        }
    }

    /**
     * Starts the engine with no audio device, for offline rendering.
     *
     * <p>Voices queue and {@link #renderBlock} mixes exactly as it does in the game; nothing is
     * written anywhere and no thread is started.
     */
    public void startOffline() {
        running = true;
    }

    /** Samples per second the mix runs at. */
    public static float sampleRate() {
        return SAMPLE_RATE;
    }

    /** Frames in one block of the mix. */
    public static int blockSize() {
        return BLOCK;
    }

    private static float softClip(float x) {
        if (x > 1.4F) {
            return 1.0F;
        }
        if (x < -1.4F) {
            return -1.0F;
        }
        return x - (x * x * x) / 5.88F;
    }

    private static int pcm(float x) {
        int v = (int) (x * 32767.0F);
        return v > 32767 ? 32767 : (v < -32768 ? -32768 : v);
    }
}
