package com.butcher.skymaxx.audio;

import com.butcher.skymaxx.anim.AnimationDirector;
import com.butcher.skymaxx.anim.Prize;
import com.butcher.skymaxx.anim.ReelProfile;
import com.butcher.skymaxx.config.TikiConfig;
import com.butcher.skymaxx.synth.DeathWhistleVoice;
import com.butcher.skymaxx.synth.NoiseVoice;
import com.butcher.skymaxx.synth.ShepardVoice;
import com.butcher.skymaxx.synth.SynthEngine;
import com.butcher.skymaxx.synth.ToneVoice;
import com.butcher.skymaxx.synth.Voice;

/**
 * The sound design for the animation.
 *
 * <p>Nothing here uses a Minecraft sound. Every sound is synthesised as it plays, and the game audio
 * is silenced for the whole thing, kill to stamp, so there is no vanilla sample left playing that
 * could give the result away
 * before the totem does. Which instrument plays each part is {@link SoundTheme}'s decision - the
 * classic gambling cabinet, the only palette the mod has - and everything below is the arrangement.
 *
 * <h2>What a slot floor does, and what of it is worth stealing</h2>
 *
 * <p>Five things, and every one of them is about the moment <em>before</em> an outcome or about
 * making room for one, rather than about piling more on top:
 *
 * <ul>
 *   <li><b>The anticipation spin.</b> When a machine is one symbol away from a feature it stops
 *       behaving normally: the last reel runs longer and a build comes in over it. Here the fight at
 *       the corner of every turn gets a build, and it is a <em>{@link ShepardVoice Shepard tone}</em>
 *       rather than a rising note. That is not decoration. A note that glides up a fifth has a
 *       ceiling, and the moment you hear it approach that ceiling the build is over even though the
 *       mask is still fighting - and the mask can fight for four seconds. A Shepard tone climbs for
 *       as long as it is given and never arrives, which is exactly the shape of the fight.</li>
 *   <li><b>Ducking.</b> Every event that matters pulls the bed down for a moment before it speaks,
 *       through {@link SynthEngine#duck}. Cutting what is already sounding is louder than adding
 *       another layer over it, and it is the difference between a landing that is in the mix and a
 *       landing that arrives.
 *
 *       <p>It pulls <em>the bed</em> down and nothing else, which is the whole of it working. The
 *       drums, the riff, the drone, the risers and the sustained pads go to one bus and everything
 *       else to another, and only the first is touched. A duck on the whole output is not a duck, it
 *       is a volume knob: it turns down the very sound it has just made room for, and when the payout
 *       asked for the deepest one in the mod it arrived at a seventh of its level and swelled up over
 *       the next half second - which is heard, correctly, as the sound cutting out at the best moment
 *       in the run.</li>
 *   <li><b>Silence as an instrument.</b> The whole bed stops for the last stretch of the top mask's
 *       fight, and only that one - a second gap in the same run stops reading as a held breath and
 *       starts reading as a fault. The step clock keeps running underneath, so the bar comes back in
 *       phase rather than restarting, and the build keeps climbing over the top of it, so the hold is
 *       a held breath rather than a hole.</li>
 *   <li><b>Win presentation in tiers.</b> Four landings, four distinct sizes, each one longer and
 *       thicker than the last: one strike and three grains at the foot of the totem, a full chord
 *       with a rising tail at the third, and the whole machine at the top. A single landing sound
 *       reused four times flattens the one thing the totem is built to do.</li>
 *   <li><b>Ascending resolution.</b> Everything is pitched from one place, every mask moves the whole
 *       arrangement up a degree, and every landing is an arpeggio going up - so four masks is one
 *       rising line across the animation rather than four separate noises. The payout is a cascade of
 *       grains at closing intervals with the pitch drifting down, which is what a tray filling
 *       actually sounds like, and the stamp lands on the same chord the payout arrived on, so the run
 *       ends where it said it would.</li>
 * </ul>
 *
 * <p>And the mirror of it. Reaching the fourth mask and having it come up bare is the near miss the
 * whole machine is built around, so it does not get the flat wooden knock the first three get: it
 * gets the build <em>running backwards</em> - a falling Shepard tone under a deflating slide - and
 * then nothing at all.
 *
 * <h2>The music</h2>
 *
 * <p>A scale sits over a low drone and each tier of the totem moves the whole arrangement up a
 * degree, so the bass, the riff and the landing climb together and building the totem is heard as a
 * progression rather than as four noises.
 *
 * <p><b>One tempo per mask, and it only ever goes up.</b> Each mask has a fixed tempo, glided over
 * about half a second when a new mask starts, so within a turn the pulse is rock steady and every
 * step up is heard as a gear change. The riff is written out per tier and repeats every bar rather
 * than being picked off the scale by bar number, so it is a tune you can learn over four masks. There
 * is no ritardando anywhere in here on purpose.
 */
public class AudioDirector {

    /** Steps of the drum bar. Sixteenths, so one bar is four beats. */
    private static final int STEPS = 16;

    /**
     * The riff, one row per tier, as scale degrees with -1 for a rest.
     *
     * <p>Written out rather than generated. It repeats every bar and gets busier as the totem does,
     * so the four masks are heard as one tune tightening rather than four piles of notes.
     */
    private static final int[][] MOTIF = {
            {-1, -1, 0, -1, -1, -1, -1, -1, -1, -1, 2, -1, -1, -1, -1, -1},
            {-1, -1, 0, -1, -1, 3, -1, -1, -1, -1, 2, -1, -1, 1, -1, -1},
            {-1, 0, 2, -1, -1, 3, -1, 1, -1, 0, 2, -1, -1, 3, -1, -1},
            {-1, 0, 2, 3, -1, 3, 2, -1, -1, 0, 2, 3, -1, 4, 3, 1}
    };

    /** How quickly the tempo slides to a new mask setting. Half a second, near enough. */
    private static final float TEMPO_GLIDE = 2.2F;

    /** Degrees remaining at which the build starts. The fight begins a little above this. */
    private static final float BUILD_FROM = 135.0F;

    /**
     * How far into a mask's fight the bed drops out, per tier.
     *
     * <p><b>Only the top mask gets one.</b> The third had a short one for a while and it was a
     * mistake: silence is the most expensive thing in the arrangement, spending it on a mask that
     * cannot hand you anything wastes it, and a second gap in the same run stops reading as a held
     * breath and starts reading as the sound cutting out. Which is what it was reported as.
     */
    private static final float[] SILENCE_FROM = {2.0F, 2.0F, 2.0F, 0.72F};

    /**
     * How hard each landing pulls the bed down before it speaks.
     *
     * <p>Climbs with the tier, like everything else does. The fourth is the deepest of the four but
     * still not the deepest in the mod: the payout that follows it takes almost the whole room.
     */
    private static final float[] LAND_DUCK = {0.38F, 0.46F, 0.58F, 0.70F};

    /**
     * The scare's death whistle: where its shriek and its moan are, and how long it blows. Taken off
     * the recording the user sent on 2026-09-18 - 1.85 kHz, 1.15 kHz, three and a half seconds. The gain
     * is measured with {@code RenderAudio scare=true}; see {@link #onScareRevealed}.
     */
    private static final float SCREAM_SHRIEK_HZ = 1850.0F;
    private static final float SCREAM_MOAN_HZ = 1150.0F;
    private static final float SCREAM_SECONDS = 3.5F;
    private static final float SCREAM_GAIN = 2.2F;
    /** How overblown the scream is, and how loud each of the two either side is against the middle one. */
    private static final float SCREAM_GRIT = 0.7F;
    private static final float SCREAM_CROWD = 0.45F;

    /**
     * How much louder than the volume slider the scare plays, capped at full volume.
     *
     * <p>The scream already sits at the top of the mix - any louder inside it and it clips - so the one
     * way left to make it louder was the slider. Asked for twice on 2026-09-18 ("make the tiki scare
     * louder"); the user plays with the animation at a fifth of full volume, and at that the scare came
     * out as quiet as everything else. Now it plays at two and a half times the slider, up to full: a
     * jump scare is supposed to be louder than what came before it. Nothing else plays while it does - it
     * silences the synth as it starts - and every run puts the slider back as it starts. At full volume
     * nothing changes, so the measured headroom still holds.
     */
    private static final float SCARE_VOLUME_BOOST = 2.5F;

    private final TikiConfig cfg;
    private final SynthEngine synth = new SynthEngine();

    /** See {@link #setEnsemble}. */
    private volatile float ensemble = 1.0F;

    /** The classic gambling palette: the one set of instruments the mod plays. */
    private final SoundTheme theme = SoundTheme.CLASSIC;

    /**
     * Silences the game while the totem is up.
     *
     * <p>Created on first use rather than in the constructor, which is not fussiness: it is the only
     * thing in this class that touches Minecraft, and leaving it unbuilt until something asks for it
     * is what lets the whole arrangement be constructed and rendered outside a game.
     */

    // drum state
    private boolean drumsRunning;
    private int step;
    private float stepTimer;
    private float climb;
    private int tier;
    private float droneTimer;
    /** Tempo actually being played, and the one it is sliding toward. */
    private float bpm;
    private float targetBpm;

    // rotation ticking
    private float lastAngle;
    private float tickAccumulator;
    private int tickIndex;

    // anticipation
    /** 0 before the fight, 1 at the corner. What every build layer is scaled by. */
    private float build;
    /** Seconds of Shepard tone still in the air, so a new one is laid before the last runs out. */
    private float riserLeft;
    /** True while the bed is deliberately holding its breath before a mask breaks. */
    private boolean holding;
    /** Set once the mask has torn past the corner, so the break only speaks once. */
    private boolean broke;

    public AudioDirector(TikiConfig cfg) {
        this.cfg = cfg;
    }

    public void init() {
        synth.start();
        applyVolume();
    }

    /**
     * The mixer, for rendering the arrangement without an audio device.
     *
     * <p>Package private, and there for exactly one caller: {@code tools/RenderAudio.java}, which
     * drives this class through a whole four mask run and writes the result to a WAV. That is how the
     * gain staging in {@link Voice#HEADROOM} is measured, and it is the only way to tell whether a
     * change to the arrangement has quietly started clipping - which is not a thing you can hear
     * until it is bad.
     */
    SynthEngine engine() {
        return synth;
    }

    public void shutdown() {
        synth.shutdown();
    }

    /** Called when the volume slider moves. */
    public void applyVolume() {
        synth.setMaster(cfg.volume * theme.trim() * ensemble);
    }

    /**
     * How loud the mix sits, against a single reveal at 1.
     *
     * <p>Pulled down while two runs share the screen. Two of anything is twice the level, and a
     * limiter squashing a landing is a landing that has stopped landing; it costs nothing on the
     * every-other-kill case where there is only one of them.
     */
    public void setEnsemble(float value) {
        ensemble = Math.max(0.1F, Math.min(1.0F, value));
        applyVolume();
    }

    public boolean audioBroken() {
        return synth.broken();
    }

    /**
     * Called from the client tick: checks the sound output has not stopped taking audio, and starts a
     * fresh one if it has. See {@link SynthEngine#watchdog}.
     */
    public void tick() {
        synth.watchdog();
    }

    /** The palette currently in use. */
    public SoundTheme theme() {
        return theme;
    }

    // ------------------------------------------------------------- lifecycle

    public void onAnimationStart() {
        scaring = false;
        applyVolume();
        drumsRunning = true;
        step = 0;
        stepTimer = 0.0F;
        droneTimer = 0.0F;
        climb = 0.0F;
        tier = 0;
        lastAngle = 0.0F;
        tickAccumulator = 0.0F;
        tickIndex = 0;
        build = 0.0F;
        riserLeft = 0.0F;
        holding = false;
        broke = true;
        bpm = tempoFor(0);
        targetBpm = bpm;

        if (!cfg.soundsEnabled) {
            return;
        }
        // The totem waking up: a low drone, a breath, and a distant landing tone.
        float root = theme.root();
        synth.playBed(theme.drone(root * 0.5F, 0.30F, 3.4F));
        synth.play(theme.air(0.16F, -0.3F, 2.6F));
        synth.play(theme.land(root, 0.32F, 0.15F));
    }

    public void onReelStart(int index, float duration) {
        tier = index;
        targetBpm = tempoFor(index);
        build = 0.0F;
        riserLeft = 0.0F;
        holding = false;
        broke = false;
        lastAngle = 0.0F;
        if (!cfg.soundsEnabled) {
            return;
        }
        // Stone grinding into motion, on this tier root so the move up is heard immediately.
        float hz = theme.tierHz(index);
        synth.play(NoiseVoice.whoosh(0.22F, Math.min(1.4F, duration * 0.4F)));
        synth.play(theme.lead(hz * 2.0F, 0.30F, 0.0F));
        synth.playBed(theme.bass(hz * 0.5F, 0.34F, 1.4F));
        // A layer of held harmony that thickens as the totem does: the bed is not just louder at the
        // top of the totem, it has more in it.
        for (int voice = 0; voice <= index; voice++) {
            float degree = theme.scale()[Math.min(theme.scale().length - 1, voice * 2)];
            synth.playBed(theme.pad(hz * degree, 0.055F + 0.012F * index,
                    (voice % 2 == 0) ? -0.45F : 0.45F, 2.2F + 0.5F * index));
        }
    }

    /**
     * A wooden click every few degrees of rotation.
     *
     * <p>Tied to the motion rather than to the clock, which is the point: through the stalls near the
     * corner the ticks almost stop, and when the mask finally breaks they machine-gun. The fight is
     * as audible as it is visible.
     */
    private void onRotation(float angle) {
        if (!cfg.soundsEnabled || scaring) {
            return;
        }
        float delta = Math.abs(angle - lastAngle);
        lastAngle = angle;
        tickAccumulator += delta;
        // Sparse and quiet: these are aperiodic by nature, so too many of them fight the beat and
        // the whole bed starts to sound arbitrary.
        while (tickAccumulator >= 9.0F) {
            tickAccumulator -= 9.0F;
            // Pitched from the scale so a run of ticks is a run up the mode, not a rattle.
            int degree = 5 + (tickIndex++ % 5);
            float hz = theme.tierHz(tier) * theme.scale()[degree];
            synth.playBed(theme.tick(hz, 0.045F));
            // The click alone is unpitched, so the run up the mode was never actually heard. A short
            // tuned note on each one puts it in the key the rest of the totem is playing in - at most
            // one every sixtieth of a second or so, so the burst when a mask breaks stays a ratchet
            // rather than piling up into a chord.
            if (tickNoteGap <= 0.0F) {
                tickNoteGap = 0.055F;
                float pan = (tickIndex % 2 == 0) ? -0.15F : 0.15F;
                synth.playBed(new ToneVoice(hz, new float[]{1.0F, 2.0F, 3.0F},
                        new float[]{1.0F, 0.35F, 0.12F}, new float[]{0.16F, 0.08F, 0.05F}, 0.001F,
                        0.045F, pan, 0.2F, 0, 0, 0, 0));
            }
        }
    }

    /** Seconds until the rotation ticks may sound another note. */
    private float tickNoteGap;

    /**
     * The moment the mask gives at the corner, once per turn: the drop.
     *
     * <p>It arrives out of the hole the hold left, which is the whole reason the hold is there, and
     * it takes the room for itself on the way in. A sub sweeping downward under a crash is the
     * oldest impact in the book and it is still the one that lands.
     */
    private void onBreak() {
        onBreak(1.0F);
    }

    /**
     * @param low how much of the low end - the drum and the falling sub - to play. Less than all of it
     *            when the break is sounded ahead of a mask that comes round quicker than the buffer:
     *            then it lands on the landing's own low hit rather than a fifth of a second before it,
     *            and at full weight the two stacked into the limiter (RenderAudio, 2026-09-18).
     */
    private void onBreak(float low) {
        if (!cfg.soundsEnabled) {
            return;
        }
        // Hard on the top mask, lighter at the foot: the break should be felt to get bigger.
        synth.duck(0.34F + 0.16F * tier);
        float hz = theme.tierHz(tier);
        synth.play(NoiseVoice.crash(0.26F + 0.10F * tier, 0.7F + 0.2F * tier));
        synth.play(NoiseVoice.whoosh(0.30F + 0.10F * tier, 0.38F));
        synth.play(theme.hit(44.0F, (0.55F + 0.15F * tier) * low, 0.0F));
        synth.play(theme.accent(0.18F, 0.0F));
        // The sub: a sine falling through the floor. Felt rather than heard, which is the point.
        synth.play(ToneVoice.sweepDown(64.0F + 8.0F * tier, (0.42F + 0.12F * tier) * low, 0.55F));
        synth.play(theme.bass(hz * 0.5F, 0.26F, 0.7F));
    }

    /**
     * The break, sounded ahead of the corner because the mask will hit its stop before a sound started
     * at the corner could be heard - see {@code AnimationDirector.BREAK_AUDIO_LEAD}. Once per turn: the
     * corner passing afterwards does not sound it again.
     */
    public void onBreakAhead() {
        if (broke || scaring) {
            return;
        }
        broke = true;
        onBreak(BREAK_AHEAD_LOW);
    }

    /** The low end of a break sounded ahead of the corner; see {@link #onBreak(float)}. Measured. */
    private static final float BREAK_AHEAD_LOW = 0.72F;

    /**
     * A mask has settled.
     *
     * <p>The four landings are four sizes, not one sound played four times. Each adds a voice to the
     * chord, a grain to the arpeggio and length to the tail, so a totem heard end to end is one thing
     * opening out - which is the whole reason to build it a mask at a time.
     */
    public void onReelLanded(int index, boolean won) {
        holding = false;
        onSecondLanded(index, won);
    }

    /**
     * A mask landing on the <b>second</b> totem: the same sound, and none of the state behind it.
     *
     * <p>Two totems can be on screen at once and only one of them carries the arrangement - two drum
     * beds at two tempos is not two pieces of music. What the second one keeps is the sound of its
     * own masks landing, because that is the moment its half of the screen is telling you about, and
     * it lands into the first one's music rather than over the top of it.
     */
    public void onSecondLanded(int index, boolean won) {
        if (!cfg.soundsEnabled) {
            return;
        }
        int t = Math.max(0, Math.min(3, index));
        synth.duck(LAND_DUCK[t]);
        synth.play(NoiseVoice.detent(0.26F, 0.0F));

        if (won) {
            landed(t);
        } else if (index >= 3) {
            nearMiss(index);
        } else {
            deadWood(index);
        }
    }

    /**
     * A Bobbin' Scriptures carved into the third mask on the way to a better crown (2026-09-21): a small
     * chime over the landing it already had - two bells and a run of sparkle - so it is heard as a find
     * and not as the ending. Quiet, because the fourth mask still has to turn and land over it.
     */
    public void onExtraLanded() {
        if (!cfg.soundsEnabled) {
            return;
        }
        float hz = theme.tierHz(2);
        float[] scale = theme.scale();
        synth.play(ToneVoice.bell(hz * 2.0F, 0.09F, -0.25F));
        schedule(0.07F, () -> synth.play(ToneVoice.bell(hz * 3.0F, 0.07F, 0.25F)));
        for (int i = 0; i < 4; i++) {
            float pitch = hz * 2.0F * scale[Math.min(scale.length - 1, 2 + i)];
            float pan = (i % 2 == 0) ? 0.3F : -0.3F;
            schedule(0.12F + i * 0.06F, () -> synth.play(theme.sparkle(pitch, 0.08F, pan)));
        }
    }

    /** A mask beginning to turn on the second totem: the stone, and nothing that belongs to the bed. */
    public void onSecondReelStart(int index, float duration) {
        if (!cfg.soundsEnabled) {
            return;
        }
        float hz = theme.tierHz(Math.max(0, Math.min(3, index)));
        synth.play(NoiseVoice.whoosh(0.20F, Math.min(1.4F, duration * 0.4F)));
        synth.play(theme.lead(hz * 2.0F, 0.26F, 0.0F));
    }

    /** A mask landing carved. Bigger every time. */
    private void landed(int t) {
        float hz = theme.tierHz(t);
        float[] scale = theme.scale();
        int[] chord = theme.chordDegrees();

        // The strike, and then a note of the chord for every tier below this one: one voice at the
        // foot of the totem, four at the top.
        synth.play(theme.land(hz, 0.55F + 0.06F * t, 0.0F));
        for (int voice = 1; voice <= t; voice++) {
            float degree = scale[Math.min(scale.length - 1, chord[Math.min(chord.length - 1, voice)])];
            synth.play(theme.land(hz * degree, 0.20F + 0.03F * t,
                    (voice % 2 == 0) ? 0.28F : -0.28F));
        }

        // Held harmony under it, longer the higher up the totem it is.
        float hold = 1.5F + 0.45F * t;
        synth.play(theme.pad(hz * 2.0F, 0.12F + 0.02F * t, -0.35F, hold));
        synth.play(theme.pad(hz * scale[chord[2]], 0.09F + 0.02F * t, 0.35F, hold * 0.9F));
        synth.play(theme.bass(hz * 0.5F, 0.42F, 1.8F));
        synth.play(theme.air(0.13F + 0.02F * t, 0.0F, 1.6F + 0.3F * t));

        // Ascending resolution, and it climbs with the tier: four masks is one rising line across the
        // whole animation rather than four separate noises.
        int grains = 3 + t * 2;
        for (int i = 0; i < grains; i++) {
            float pitch = hz * scale[Math.min(scale.length - 1, 5 + t + i)];
            float gain = 0.16F - 0.008F * i;
            schedule(0.06F + i * (0.075F - 0.008F * t),
                    () -> synth.play(theme.sparkle(pitch, gain, (grains % 2 == 0) ? -0.2F : 0.2F)));
        }

        // From the third mask on, the landing leaves something climbing behind it, so the pause
        // before the next turn is not a stop. The bottom two do not get one: at that height of the
        // totem nothing has been decided yet, and a tail there would be the machine overselling.
        if (t >= 2) {
            schedule(0.10F, () -> synth.play(ShepardVoice.riser(hz, 0.06F + 0.02F * t, 1.1F)));
        }

        if (t >= 3) {
            // The fourth mask carved is a Tiki Mask or a Troubled Bubble - a dye plays the max win
            // instead - and it lands with a hit under it (asked for 2026-09-17, "a little bit of
            // impact ... not as big as the aquamarine dye").
            //
            // Weight rather than crack (reworked the same day: "change the sound effect to sound more
            // heavy"). The first version led with a slap and a bright crash, which is a hard, small
            // sound - the size of a hit is carried by how low it goes and how long it takes to go, so
            // the drum is lower and louder, the sweep falls further and slower, there is a sub under
            // the whole of it, and the transient on top is a quarter of what it was.
            synth.play(NoiseVoice.slap(0.06F));
            synth.play(theme.hit(32.0F, 0.30F, 0.0F));
            synth.play(ToneVoice.sweepDown(56.0F, 0.30F, 1.15F));
            synth.play(ToneVoice.sub(32.0F, 0.15F, 0.95F));
            synth.play(NoiseVoice.crash(0.05F, 1.8F));
        }
    }

    /**
     * The near miss. Three masks up, the whole build spent, and nothing on top of it.
     *
     * <p>This one does not get the flat knock the others do, because a near miss is the moment the
     * whole machine exists for. It gets the build running backwards - a Shepard tone falling, which
     * is the same illusion that carried the anticipation, now going the other way - and then nothing.
     */
    private void nearMiss(int index) {
        float hz = theme.tierHz(index);
        synth.play(ShepardVoice.faller(hz, 0.20F, 1.5F));
        synth.play(ToneVoice.sag(hz, 0.34F, 0.9F));
        synth.play(ToneVoice.sag(hz * 1.5F, 0.16F, 0.75F));
        synth.play(NoiseVoice.slap(0.14F));
    }

    /** Dead wood. No tail, no shimmer: the sound of an empty face. */
    private void deadWood(int index) {
        float hz = theme.tierHz(index);
        synth.play(theme.deadWood(hz * 0.72F, 0.75F));
        synth.play(theme.deadWood(hz * 1.05F, 0.35F));
        synth.play(NoiseVoice.slap(0.10F));
    }

    public void onFailOutro() {
        drumsRunning = false;
        holding = false;
        if (cfg.soundsEnabled) {
            synth.play(theme.drone(theme.root() * 0.5F, 0.16F, 1.1F));
        }
    }

    /** The payout, at full size. */
    public void onWin() {
        onWin(1.0F);
    }

    /**
     * The payout.
     *
     * <p>The one moment the arrangement is allowed to spend everything: the room is emptied, a sweep
     * runs up into a chord a whole octave above where the totem has been living, the bell on top of
     * the cabinet is struck in a run, and then the tray fills. Everything before this has been
     * building toward a chord that has not been played yet, and this is it.
     *
     * <p><b>Not every prize is worth all of that</b>, so it can be played smaller. What shrinks is
     * the <em>size</em> of it and never the shape: the sweep, the chord, the bell and the tray all
     * still happen and still in that order, with fewer strikes, fewer coins, less gain and less time
     * to run out in. That is the difference between a smaller payout and a broken one - drop the bell
     * or the tray and it stops being the sound a machine makes when it pays, which is the one thing
     * every part of this is for.
     *
     * @param celebration 1 for the full payout, less for a prize that gets a smaller ending
     */
    public void onWin(float celebration) {
        drumsRunning = false;
        holding = false;
        payout(celebration);
    }

    /**
     * The payout for a totem that is not carrying the music, while the one that is keeps turning: the
     * same payout, with the drums left running under it for the totem that is still going.
     */
    public void onSecondWin(float celebration) {
        payout(celebration);
    }

    /**
     * The other totem of a pair has finished and left this one still going, and this one takes the
     * music on: the drums pick up at its mask, the build from wherever its turn has got to.
     *
     * @param angle how far through its turn the mask is, or 0 when it is not turning
     */
    public void resumeBed(int index, float angle, float animClimb) {
        drumsRunning = true;
        holding = false;
        tier = Math.max(0, Math.min(3, index));
        targetBpm = Math.max(targetBpm, tempoFor(tier));
        climb = Math.max(climb, animClimb);
        lastAngle = angle;
        build = 0.0F;
        riserLeft = 0.0F;
        // A mask already past its corner has already broken; one that has not still will.
        broke = ReelProfile.TOTAL_DEGREES - angle <= ReelProfile.CORNER_DEGREES;
    }

    private void payout(float celebration) {
        if (!cfg.soundsEnabled) {
            return;
        }
        float size = Math.max(0.15F, Math.min(1.0F, celebration));
        // Clear whatever is left of the bed - the pads laid under the crown are still ringing and the
        // payout wants the room. This cannot touch the fanfare below it: the duck is on the bed bus
        // and the fanfare is not on it. A smaller payout empties the room less completely, because
        // there is less coming to fill it.
        synth.duck(0.55F + 0.35F * size);

        float root = theme.root();
        float[] scale = theme.scale();
        int[] chord = theme.chordDegrees();

        // A short sweep into it, so the chord is arrived at rather than started.
        synth.play(ShepardVoice.riser(root * 2.0F, 0.16F * size, 0.5F));

        // The chord, an octave up from where the totem has been: the major triad, because a payout
        // has to read as good news.
        // The chord is held back least of anything here: it is the resolution the whole climb was
        // for, and a prize that reached a crown has earned hearing it.
        float chordGain = 0.75F + 0.25F * size;
        schedule(0.24F, () -> {
            synth.play(theme.land(root, 0.55F * chordGain, 0.0F));
            synth.play(theme.land(root * 2.0F, 0.30F * chordGain, 0.0F));
            for (int i = 0; i < chord.length; i++) {
                float degree = scale[Math.min(scale.length - 1, chord[i])];
                synth.play(theme.pad(root * degree * 2.0F, (0.20F - 0.02F * i) * chordGain,
                        (i % 2 == 0) ? -0.4F : 0.4F, 2.0F + 1.2F * size));
            }
            synth.play(theme.bass(root * 0.5F, 0.5F * chordGain, 1.8F + 0.8F * size));
            synth.play(theme.air(0.20F * size, 0.0F, 3.0F));
            synth.play(NoiseVoice.crash(0.20F * size, 1.8F));
        });

        // The bell on top of the cabinet: a fast run of strikes, not one hit. Anybody who has stood
        // on a slot floor knows this rhythm before they know what won. Two of them is still that
        // rhythm; one of them is a bell being rung, which is a different thing entirely.
        int strikes = Math.max(2, Math.round(6.0F * size));
        for (int i = 0; i < strikes; i++) {
            float pitch = root * scale[10] * (i % 2 == 0 ? 1.0F : 1.5F);
            float gain = (i == strikes - 1 ? 0.34F : 0.26F) * size;
            schedule(0.30F + i * 0.135F, () -> synth.play(theme.land(pitch, gain, 0.0F)));
        }

        // The tray filling: grains at closing intervals, pitch drifting down the scale, panning
        // across. One of these is a coin; a run of them at closing intervals is a payout. Both the
        // count and the span shrink together, so a smaller tray fills faster rather than thinner -
        // the same number of coins spread over the same time would just be a quieter cascade.
        int grains = Math.max(8, Math.round(30.0F * size));
        float span = 1.7F * (0.55F + 0.45F * size);
        for (int i = 0; i < grains; i++) {
            float t = i / (float) (grains - 1);
            float delay = 0.46F + t * span - 0.30F * t * t * size;
            float pitch = root * scale[Math.max(0, 13 - (int) (t * 7.0F))] * 2.0F;
            float gain = 0.17F * (1.0F - 0.5F * t) * (0.7F + 0.3F * size);
            float pan = (i % 3 - 1) * 0.38F;
            schedule(delay, () -> synth.play(theme.sparkle(pitch, gain, pan)));
        }
        schedule(0.44F, () -> synth.play(theme.air(0.14F * size, 0.0F, 1.6F)));
    }

    /** One click of the counter rolling up under the stamp. */
    public void onCountTick(float progress) {
        if (!cfg.soundsEnabled) {
            return;
        }
        float[] scale = theme.scale();
        int degree = Math.min(scale.length - 1, 8 + (int) (progress * 6.0F));
        float hz = theme.root() * scale[degree] * 2.0F;
        synth.play(theme.sparkle(hz, 0.10F, 0.0F));
    }

    /**
     * The stamp hitting the screen.
     *
     * <p>The last sound the animation makes, and the only one that plays over live gameplay - the
     * screen has been handed back by now, the bed stopped a second ago, and nothing else of the mod
     * is sounding. It has the room entirely to itself, so it is built like a top-tier win rather than
     * like a punctuation mark: <b>transient, sub, crash, chord, shimmer</b>, which is the layering
     * every big moment on a slot floor is made of - something metallic, something bright, and
     * something you feel rather than hear, arriving in that order over about a fifth of a second.
     *
     * <p>The chord is the theme's own, struck an octave above where the totem has been living, so the
     * stamp resolves the progression the four masks climbed rather than just banging. It is the same
     * chord the payout arrives on, which is the point: the run ends where it said it would.
     *
     * <p>It does not duck. There is nothing left running to duck, and asking would only have taken
     * the edge off the thing itself.
     */
    public void onStamp() {
        if (!cfg.soundsEnabled) {
            return;
        }
        float root = theme.root();
        float[] scale = theme.scale();
        int[] chord = theme.chordDegrees();

        // The impact. A slap is the paper, the crash is the room, and the sub is the weight behind
        // the arm - felt more than heard, and the half of an impact a small speaker cannot give you.
        synth.play(NoiseVoice.slap(0.60F));
        synth.play(NoiseVoice.crash(0.30F, 2.4F));
        synth.play(theme.hit(46.0F, 1.00F, 0.0F));
        synth.play(theme.accent(0.24F, 0.0F));
        synth.play(ToneVoice.sweepDown(76.0F, 0.50F, 0.75F));

        // The metal: the whole chord struck at once so it rings out rather than thuds.
        for (int i = 0; i < chord.length; i++) {
            float degree = scale[Math.min(scale.length - 1, chord[i])];
            synth.play(theme.land(root * degree * 2.0F, 0.30F - 0.05F * i,
                    (i % 2 == 0) ? -0.3F : 0.3F));
        }
        synth.play(theme.pad(root * 2.0F, 0.16F, 0.0F, 2.4F));

        // And the shimmer over the top, a fraction late so the impact is heard on its own first.
        for (int i = 0; i < 5; i++) {
            float pitch = root * scale[Math.min(scale.length - 1, 9 + i)] * 2.0F;
            float pan = (i % 2 == 0) ? 0.28F : -0.28F;
            schedule(0.05F + i * 0.045F,
                    () -> synth.play(theme.sparkle(pitch, 0.17F, pan)));
        }
        schedule(0.06F, () -> synth.play(theme.air(0.16F, 0.0F, 2.2F)));
    }

    // ---------------------------------------------------------------- the jackpot

    /**
     * The dye has landed: the max win. See {@link Jackpot}.
     *
     * <p>There is no build of its own before it any more. The dye's crown used to turn in slow motion
     * from its corner with a sound of its own under it; the user had the slow motion taken out on
     * 2026-09-14, so the crown breaks at the corner like every other mask and the max win lands with
     * it.
     */
    public void onJackpotLanded() {
        drumsRunning = false;
        holding = false;
        build = 0.0F;
        if (!cfg.soundsEnabled) {
            return;
        }
        markJackpot();
        Jackpot.play(synth, theme);
    }

    /** When the max win last started, on the nano clock; zero when it is not playing. */
    private volatile long jackpotSince;

    /** Notes that the max win has started, from either creature. */
    void markJackpot() {
        jackpotSince = System.nanoTime();
    }

    /**
     * The animation was skipped: if the max win is still ringing, it stops, the way the rest of a run's
     * sound stops on a skip. Every bell, coin and firework it had queued goes with it.
     */
    public void onJackpotSkipped() {
        long since = jackpotSince;
        if (since == 0L) {
            return;
        }
        jackpotSince = 0L;
        // Its whole length and the tails after it; anything later is not the jackpot any more.
        if (System.nanoTime() - since < (long) ((Jackpot.LENGTH + 5.0F) * 1.0E9F)) {
            synth.silence();
        }
    }

    // ------------------------------------------------------------ the turn chain

    /**
     * The note each mask of a chain sounds, as degrees of the theme's scale: root, third, fifth and
     * octave of the tonic chord, from the crown down to the foot. The totem turns from the top down
     * and the notes climb, so the whole chain is heard as one chord being spelled out going up - in
     * the same key and on the same chord the payout under it is playing.
     */
    private static final int[] CHAIN_NOTES = {5, 7, 8, 10};

    /**
     * One mask of the totem taking its turn in a chain, top to bottom, after the crown lands a prize
     * that has one: a bubble, a mask or a dye. See {@link AnimationDirector#chainTurns}.
     *
     * <p>Rebuilt 2026-09-15 ("more satisfying and clearer, and following a key"). Every mask's turn is
     * the same four moments, locked to the turn's own curve and every one of them on a note of the
     * key:
     *
     * <ol>
     *   <li><b>The wind back</b>: a soft pluck an octave under the mask's note.</li>
     *   <li><b>The sweep</b>: air going past, and under it the note itself sliding up an octave into
     *       place - once for every time round, so a dye's double turn is heard going round twice.</li>
     *   <li><b>The ding</b>, as its back goes past at speed: the mask's note, clean and bright, on the
     *       prize's own instrument - carved wood under a gold bell for a Tiki Mask, a bubble's bloop
     *       under a bell for a Troubled Bubble, and glass for an Aquamarine Dye.</li>
     *   <li><b>The lock</b> as it comes square: a click and the fifth above the note.</li>
     * </ol>
     *
     * <p>After the last mask, the chord it spelled out rings once more an octave up, and resolves.
     *
     * @param step 0 for the crown's, then 1, 2 and 3 on the way down
     * @param lead seconds until the mask starts to turn; its sounds are started early to cover the
     *             buffer, the way the scare's are
     * @param last true for the foot of the totem, the last mask to turn
     */
    public void onChainTurn(Prize prize, int step, float lead, boolean last) {
        int turns = AnimationDirector.chainTurns(prize);
        if (!cfg.soundsEnabled || turns == 0) {
            return;
        }
        float at = Math.max(0.0F, lead - AnimationDirector.CHAIN_AUDIO_LEAD);
        float seconds = AnimationDirector.chainSeconds(prize);
        // Where the back goes past at speed, and where it comes square, off the turn's curve.
        float changeAt = at + (turns >= 2 ? 0.60F : 0.46F) * seconds;
        float lockAt = at + 0.82F * seconds;
        float[] scale = theme.scale();
        float root = theme.root();
        float note = root * scale[CHAIN_NOTES[Math.max(0, Math.min(CHAIN_NOTES.length - 1, step))]];
        // Down the totem from one side to the other, so the chain is heard moving as well as climbing.
        float pan = (step % 2 == 0 ? -1.0F : 1.0F) * 0.28F;

        // The wind back.
        schedule(at, () -> synth.play(ToneVoice.pluck(note * 0.5F, 0.06F, -pan)));

        // The sweep: once round for a single turn, twice for a double, the note climbing an octave
        // each time it goes round.
        float sweepFrom = 0.12F;
        float sweepTo = turns >= 2 ? 0.66F : 0.46F;
        float sweep = (sweepTo - sweepFrom) / turns;
        for (int k = 0; k < turns; k++) {
            float start = at + (sweepFrom + k * sweep) * seconds;
            float length = sweep * seconds;
            float lowHz = note * (k == 0 ? 0.5F : 1.0F);
            float highHz = lowHz * 2.0F;
            float sweepPan = (k % 2 == 0 ? pan : -pan) * 1.6F;
            schedule(start, () -> {
                synth.play(new NoiseVoice(600.0F, 2800.0F, 2.2F, true, length * 0.55F, length * 0.35F,
                        0.045F, sweepPan, 0.4F));
                synth.play(new ToneVoice(lowHz, new float[]{1.0F, 2.0F}, new float[]{1.0F, 0.22F},
                        new float[]{length * 0.9F, length * 0.5F}, length * 0.6F, 0.055F, sweepPan, 0.35F,
                        highHz, length, 0, 0));
            });
        }

        // The ding.
        schedule(changeAt, () -> {
            switch (prize) {
                case MASK -> {
                    synth.play(ToneVoice.logDrum(note, 0.17F, pan));
                    synth.play(ToneVoice.bell(note * 2.0F, 0.08F, -pan));
                }
                case BUBBLE -> {
                    // A bloop landing on the fifth: it slides, but it slides into the key.
                    synth.play(new ToneVoice(note, new float[]{1.0F, 2.0F}, new float[]{1.0F, 0.2F},
                            new float[]{0.14F, 0.07F}, 0.002F, 0.14F, pan, 0.4F, note * 1.5F, 0.05F, 0, 0));
                    synth.play(ToneVoice.bell(note * 2.0F, 0.08F, -pan));
                }
                default -> {
                    synth.play(ToneVoice.bell(note * 2.0F, 0.13F, pan));
                    synth.play(new ToneVoice(note * 4.0F, new float[]{1.0F, 2.0F, 3.0F},
                            new float[]{1.0F, 0.3F, 0.12F}, new float[]{0.55F, 0.32F, 0.2F}, 0.003F, 0.035F,
                            -pan, 0.6F, 0, 0, 6.0F, 0.003F));
                }
            }
        });

        // The lock.
        schedule(lockAt, () -> {
            synth.play(NoiseVoice.detent(0.13F, -pan));
            synth.play(ToneVoice.pluck(note * 1.5F, 0.06F, -pan));
        });

        if (last) {
            // The chord the chain spelled out, an octave up, one note after another and held.
            float resolve = at + 0.92F * seconds;
            for (int i = 0; i < CHAIN_NOTES.length; i++) {
                float hz = root * scale[CHAIN_NOTES[i]] * 2.0F;
                float spread = (i % 2 == 0) ? -0.3F : 0.3F;
                schedule(resolve + i * 0.06F, () -> synth.play(prize == Prize.MASK
                        ? theme.sparkle(hz, 0.11F, spread)
                        : ToneVoice.bell(hz, 0.08F, spread)));
            }
            schedule(resolve + 0.2F, () -> synth.play(theme.pad(root * 2.0F, 0.07F, 0.0F, 1.6F)));
        }
    }

    // ------------------------------------------------------------------ the scare

    /** True from the scream on: nothing of the run's own arrangement may sound over the scare. */
    private volatile boolean scaring;

    /**
     * The scary tiki's face is swinging into view.
     *
     * <p>Called {@code lead} seconds before it does. The synth writes into a sound card buffer, so a
     * sound started on the frame something happens is heard a fraction of a second after it - the
     * scream is started early and lands with the face. Every time below is measured from the face and
     * pushed back by the lead, so the whole score stays locked to the picture.
     *
     * <p>Two acts, with a cut between them:
     *
     * <ol>
     *   <li><b>The reveal.</b> The drums and the build stop dead and a death whistle screams - two, a
     *       breath apart, either side of you - over a hit, a sub falling through the floor and a
     *       cluster of low notes nothing can resolve. Then, under the first line, a drone that
     *       wavers, a bell, whispers either side and a heartbeat.</li>
     *   <li><b>The swap.</b> As the first line tears away, a breath very close in one ear, and a shriek
     *       with the face.</li>
     *   <li><b>The second line</b> arrives on a boom, over a lower drone, a choir that cannot agree on
     *       its note, a music box running down and a heartbeat that has sped up - and that carries on
     *       past the picture, into the quiet, where one last heartbeat comes long after it should have
     *       stopped.</li>
     * </ol>
     *
     * <p>Everything is on the event bus, so {@link #onScareSkipped} can take all of it away at once.
     */
    public void onScareRevealed(float lead) {
        scaring = true;
        drumsRunning = false;
        holding = false;
        build = 0.0F;
        riserLeft = 0.0F;
        if (!cfg.soundsEnabled) {
            return;
        }
        synth.silence();
        synth.setMaster(Math.min(1.0F, cfg.volume * SCARE_VOLUME_BOOST) * theme.trim() * ensemble);
        // Where the face is on the scheduler's clock, less the buffer the lead is there to cover - which
        // is now, when the director asked on time.
        float at = Math.max(0.0F, lead - AnimationDirector.SCARE_AUDIO_LEAD);

        // The scream: one blast of the whistle, shaped on the recording of a real one the user sent on
        // 2026-09-18 ("make the tiki scare sound more like the mp3") - a rasping shriek high up, held,
        // handing over to the lower moan and sagging off. It used to be two synthetic whistles sweeping
        // a harmonic stack, a breath apart; the recording is one, and the second only blurred it. The
        // crash under it is lighter than it was, so the whistle is what carries the moment, as it does
        // in the recording. Still the bright whistle - see the 2026-09-17 note on the scare.
        //
        // Later the same day the user found it "lack luster and not scary": louder and scarier. One whistle
        // is the recording; what these whistles are remembered for is a crowd of them. So the one in the
        // middle is overblown - saturated, harsher, with no dynamics left in it - and two more come in a
        // breath behind it either side of you, tuned a few percent apart so the three grind against each
        // other, over a sub that drops out of the floor with the face.
        schedule(at, () -> {
            synth.play(new DeathWhistleVoice(SCREAM_SHRIEK_HZ, SCREAM_MOAN_HZ, SCREAM_SECONDS,
                    SCREAM_GAIN, -0.05F, 0.60F, SCREAM_GRIT));
            synth.play(NoiseVoice.slap(0.60F));
            synth.play(NoiseVoice.crash(0.08F, 2.4F));
            synth.play(ToneVoice.sub(36.7F, 0.32F, 2.6F));
            synth.play(ToneVoice.sweepDown(92.0F, 0.62F, 1.4F));
            // Root, a semitone above it, and the tritone: nothing in there can resolve.
            synth.play(ToneVoice.bass(55.0F, 0.32F, 3.0F));
            synth.play(ToneVoice.bass(55.0F * 1.0595F, 0.26F, 2.8F));
            synth.play(ToneVoice.bass(55.0F * 1.4142F, 0.20F, 2.6F));
        });
        schedule(at + 0.07F, () -> synth.play(new DeathWhistleVoice(SCREAM_SHRIEK_HZ * 1.047F,
                SCREAM_MOAN_HZ * 1.03F, SCREAM_SECONDS - 0.3F, SCREAM_GAIN * SCREAM_CROWD, -0.75F, 0.75F,
                SCREAM_GRIT)));
        schedule(at + 0.15F, () -> synth.play(new DeathWhistleVoice(SCREAM_SHRIEK_HZ * 0.953F,
                SCREAM_MOAN_HZ * 0.97F, SCREAM_SECONDS + 0.2F, SCREAM_GAIN * SCREAM_CROWD, 0.75F, 0.75F,
                SCREAM_GRIT)));

        scareFirstLine(at);
        scareSecondLine(at);
    }

    /** Under the first line. {@code at} is where the face is on the scheduler's clock. */
    private void scareFirstLine(float at) {
        float lineOne = AnimationDirector.SCARE_LINE_ONE;
        schedule(at + lineOne - 0.6F, () -> {
            synth.play(new ToneVoice(55.0F, new float[]{1.0F, 2.0F, 3.0F, 4.02F},
                    new float[]{1.0F, 0.30F, 0.15F, 0.06F}, new float[]{4.0F, 3.5F, 3.0F, 2.5F},
                    1.6F, 0.30F, -0.15F, 0.50F, 0, 0, 0.27F, 0.012F));
            synth.play(new ToneVoice(55.0F * 1.0595F, new float[]{1.0F, 2.0F, 3.0F},
                    new float[]{1.0F, 0.26F, 0.10F}, new float[]{3.8F, 3.0F, 2.4F},
                    2.0F, 0.20F, 0.15F, 0.50F, 0, 0, 0.19F, 0.015F));
        });
        schedule(at + lineOne, () -> {
            synth.play(ToneVoice.gong(73.4F, 0.42F, 0.0F));
            synth.play(ToneVoice.bell(155.6F, 0.12F, 0.0F));
            synth.play(ToneVoice.sub(41.2F, 0.30F, 1.6F));
        });
        // Whispers, one each side, too quiet to be sure of.
        schedule(at + 3.9F, () -> synth.play(whisper(-0.85F, 0.09F)));
        schedule(at + 4.8F, () -> synth.play(whisper(0.85F, 0.08F)));
        float[] box = {659.3F, 622.3F, 523.3F};
        float[] boxAt = {2.7F, 3.5F, 4.6F};
        for (int i = 0; i < box.length; i++) {
            float hz = box[i] * (1.0F - 0.012F * i);
            float pan = (i % 2 == 0) ? -0.35F : 0.35F;
            schedule(at + boxAt[i], () -> {
                synth.play(ToneVoice.pluck(hz, 0.07F, pan));
                synth.play(ToneVoice.bell(hz * 2.0F, 0.025F, pan));
            });
        }
        heartbeat(at, lineOne + 0.5F, AnimationDirector.SCARE_LINE_ONE_OUT - 0.1F, 0.95F, 1.02F, 1.0F);
    }

    /** The swap, the face, and the second line. {@code at} is where the face is on the scheduler's clock. */
    private void scareSecondLine(float at) {
        float flash = AnimationDirector.SCARE_FLASH;
        float lineTwo = AnimationDirector.SCARE_LINE_TWO;
        float end = AnimationDirector.SCARE_HOLD_UNTIL;
        float gone = end + AnimationDirector.SCARE_FADE_SECONDS;

        // A breath, right against one ear.
        schedule(at + flash - 0.16F, () -> synth.play(new NoiseVoice(1500.0F, 700.0F, 1.4F, true,
                0.12F, 0.10F, 0.20F, 0.85F, 0.04F)));
        // The shriek, with the face.
        schedule(at + flash, () -> {
            // The same whistle, blown short and a little higher.
            synth.play(new DeathWhistleVoice(SCREAM_SHRIEK_HZ * 1.08F, SCREAM_MOAN_HZ * 1.08F, 0.42F,
                    SCREAM_GAIN, 0.0F, 0.35F, SCREAM_GRIT));
            synth.play(NoiseVoice.slap(0.50F));
        });
        // The second line lands on a boom.
        schedule(at + lineTwo, () -> {
            synth.play(ToneVoice.sweepDown(72.0F, 0.72F, 2.0F));
            synth.play(ToneVoice.gong(49.0F, 0.50F, 0.0F));
            synth.play(ToneVoice.sub(36.7F, 0.42F, 2.6F));
            synth.play(NoiseVoice.crash(0.10F, 2.4F));
            synth.play(ToneVoice.bell(155.6F, 0.10F, 0.0F));
        });
        // Lower now, and wider apart.
        schedule(at + lineTwo - 0.2F, () -> {
            synth.play(new ToneVoice(41.2F, new float[]{1.0F, 2.0F, 3.0F, 4.02F},
                    new float[]{1.0F, 0.32F, 0.16F, 0.07F}, new float[]{8.0F, 6.5F, 5.0F, 4.0F},
                    2.0F, 0.34F, -0.2F, 0.50F, 0, 0, 0.22F, 0.014F));
            synth.play(new ToneVoice(43.65F, new float[]{1.0F, 2.0F, 3.0F},
                    new float[]{1.0F, 0.28F, 0.10F}, new float[]{7.5F, 6.0F, 4.5F},
                    2.6F, 0.24F, 0.2F, 0.50F, 0, 0, 0.17F, 0.016F));
            synth.play(new ToneVoice(58.3F, new float[]{1.0F, 2.0F},
                    new float[]{1.0F, 0.2F}, new float[]{7.0F, 5.0F},
                    3.2F, 0.14F, 0.0F, 0.55F, 0, 0, 0.11F, 0.02F));
        });
        schedule(at + lineTwo + 0.4F, () -> {
            synth.play(ToneVoice.choir(196.0F, 0.09F, -0.35F, 5.5F));
            synth.play(ToneVoice.choir(207.65F, 0.08F, 0.35F, 5.5F));
            synth.play(ToneVoice.choir(138.6F, 0.07F, 0.0F, 6.0F));
        });
        float[] box = {493.9F, 466.2F};
        float[] boxAt = {8.1F, 9.7F};
        for (int i = 0; i < box.length; i++) {
            float hz = box[i] * (0.97F - 0.02F * i);
            float pan = (i % 2 == 0) ? 0.4F : -0.4F;
            schedule(at + boxAt[i], () -> {
                synth.play(ToneVoice.pluck(hz, 0.06F, pan));
                synth.play(ToneVoice.bell(hz * 2.0F, 0.02F, pan));
            });
        }
        // Faster now, and slowing to a stop as the picture goes.
        heartbeat(at, lineTwo + 0.4F, gone - 0.4F, 0.64F, 1.05F, 0.0F);
        schedule(at + end, () -> {
            synth.play(ToneVoice.sag(55.0F, 0.28F, 3.4F));
            synth.play(NoiseVoice.breath(0.10F, 0.0F, 3.2F));
        });
        // Long after it has gone and the game is back: one more beat.
        float lone = gone + cfg.stampDelaySeconds + 2.3F;
        schedule(at + lone, () -> synth.play(ToneVoice.drum(44.0F, 0.52F)));
        schedule(at + lone + 0.18F, () -> synth.play(ToneVoice.drum(39.0F, 0.34F)));
    }

    /**
     * A heartbeat from {@code from} to {@code to}, face-relative, each beat further apart than the
     * last by {@code slowing}, fading toward {@code floor} of its level by the end.
     */
    private void heartbeat(float at, float from, float to, float interval, float slowing, float floor) {
        float beat = from;
        float gap = interval;
        while (beat < to) {
            float k = (beat - from) / Math.max(0.01F, to - from);
            float level = 1.0F - (1.0F - floor) * k * k;
            float lub = 0.60F * level;
            float dub = 0.40F * level;
            schedule(at + beat, () -> synth.play(ToneVoice.drum(46.0F, lub)));
            schedule(at + beat + 0.17F, () -> synth.play(ToneVoice.drum(40.0F, dub)));
            beat += gap;
            gap *= slowing;
        }
    }

    /** Breath shaped like a voice that is not quite saying anything. */
    private static NoiseVoice whisper(float pan, float gain) {
        return new NoiseVoice(2400.0F, 900.0F, 2.2F, true, 0.35F, 0.28F, gain, pan, 0.25F);
    }

    /** The scare was cut short: every scream, bell and heartbeat queued for it goes. */
    public void onScareSkipped() {
        synth.silence();
        applyVolume();
    }

    public void onAnimationEnd(boolean won) {
        drumsRunning = false;
        holding = false;
        build = 0.0F;
    }

    /** Disconnect cleanup: never leave the player muted or with a tail ringing. */
    public void forceRestore() {
        drumsRunning = false;
        holding = false;
        synth.silence();
        applyVolume();
    }

    // ------------------------------------------------------------------ clock

    /**
     * Drives the bed.
     *
     * <p>Takes the few numbers it reads rather than the animation itself, so the whole sound design
     * can be rendered and measured offline without dragging the state machine, the stamp and half of
     * Minecraft in behind it. See {@code tools/RenderAudio.java}.
     *
     * @param spinning  true while a mask is actually turning
     * @param index     which mask that is
     * @param angle     how far through its half turn it has got, in degrees
     * @param animClimb how far along the whole four mask ascent the animation is, 0 to 1
     */
    public void update(float dt, boolean spinning, int index, float angle, float animClimb) {
        tickNoteGap -= dt;
        if (spinning) {
            tier = index;
            onRotation(angle);
            anticipation(dt, angle);
        } else {
            build = 0.0F;
            holding = false;
        }
        // Never backwards: the bed accelerates from the first mask to the last, full stop.
        climb = Math.max(climb, animClimb);
        drums(dt);
    }

    /**
     * The build.
     *
     * <p>{@link #build} runs 0 to 1 across the stretch between {@link #BUILD_FROM} degrees remaining
     * and the corner - which is exactly the stretch the mask spends fighting - and everything here is
     * scaled by it and by how high up the totem we are. The top mask gets roughly twice the weight of
     * the bottom one, because the top mask is the only one that can hand you anything.
     */
    private void anticipation(float dt, float angle) {
        if (scaring) {
            // The scream has the room. No break, no build under it.
            build = 0.0F;
            holding = false;
            return;
        }
        float remaining = ReelProfile.TOTAL_DEGREES - angle;
        if (remaining <= ReelProfile.CORNER_DEGREES) {
            if (!broke) {
                broke = true;
                onBreak();
            }
            build = 1.0F;
            holding = false;
            return;
        }

        float span = BUILD_FROM - ReelProfile.CORNER_DEGREES;
        build = clamp01((BUILD_FROM - remaining) / Math.max(1.0F, span));
        if (build <= 0.0F) {
            return;
        }

        float weight = 0.55F + 0.15F * tier;

        // Silence as an instrument, and only on the masks it is worth spending on. The step clock
        // keeps running underneath, so the bar comes back in phase rather than restarting.
        holding = build > SILENCE_FROM[Math.max(0, Math.min(3, tier))];

        if (!cfg.soundsEnabled) {
            return;
        }

        // The build is the riser and nothing else. It had an accelerating low thump under it as well
        // - a heartbeat, on paper - and the trouble is that a heartbeat is a kick drum that is never
        // on the beat: it landed between the drum steps, and because its interval was closing the
        // whole time it landed somewhere different on every repeat. Against a bed that is
        // deliberately rock steady within a mask, that reads as a mistake rather than as tension.
        //
        // A fresh Shepard tone is laid before the last one has finished, so the climb is continuous
        // however long the mask fights - which is the whole reason it is a Shepard tone.
        riserLeft -= dt;
        if (riserLeft <= 0.0F) {
            float length = 1.6F;
            riserLeft = length * 0.62F;
            // Present from the moment the fight starts rather than fading up out of nothing. The
            // drum row under a middle mask is sparse by design and the ticks nearly stop through the
            // stalls, so a build that began at a third of its weight left that stretch to carry
            // itself. It still doubles across the fight, which is the part that has to be heard.
            float gain = 0.17F * weight * (0.5F + 0.5F * build);
            synth.playBed(ShepardVoice.riser(theme.tierHz(tier), gain, length));
            synth.playBed(NoiseVoice.riser(gain * 0.55F, length * 0.8F));
            // The cabinet's own sizzle over the top of the illusion.
            synth.playBed(theme.air(gain * 0.45F, 0.0F, length * 0.7F));
        }
    }

    /**
     * The tribal bed. Tempo, density and weight all climb together and never let up, and the bass
     * follows whichever tier is turning, so the loop is harmony rather than a metronome.
     */
    private void drums(float dt) {
        if (!drumsRunning || !cfg.drumsEnabled || !cfg.soundsEnabled) {
            return;
        }
        // Steady within a mask, glided between them, and it never slides backwards.
        targetBpm = Math.max(targetBpm, tempoFor(tier));
        bpm = Math.max(bpm, 20.0F);
        bpm += (targetBpm - bpm) * Math.min(1.0F, dt * TEMPO_GLIDE);
        float stepSeconds = 60.0F / bpm / 4.0F;

        stepTimer += dt;
        int guard = 0;
        while (stepTimer >= stepSeconds && guard++ < 8) {
            stepTimer -= stepSeconds;
            // The clock keeps running through a hold, so the bar comes back in phase rather than
            // restarting - a hold that lost the beat would read as a glitch instead of as a breath.
            if (!holding) {
                playStep(step);
            }
            step++;
            if (step >= STEPS) {
                step = 0;
            }
        }

        droneTimer -= dt;
        if (droneTimer <= 0.0F) {
            droneTimer = STEPS * stepSeconds;
            if (!holding) {
                synth.playBed(theme.drone(theme.root() * 0.5F,
                        (0.12F + climb * 0.12F) * bedGain(), 3.0F));
            }
        }
    }

    private void playStep(int s) {
        // Density steps with the mask, like the tempo does. Deriving it from a continuous climb
        // meant the pattern could thicken halfway through a bar, which is heard as a mistake.
        int row = Math.max(0, Math.min(3, tier));
        // Weight steps with it too. The tempo and the pattern were already climbing and the bed was
        // not, so a run measured end to end came out flat until the last few seconds - which is the
        // opposite of what four masks are for. Every win level on a slot floor is louder than the one
        // under it, and that has to include the bed the level is heard against.
        float vol = cfg.drumVolume * bedGain();
        float root = theme.tierHz(tier) * 0.5F;
        float[] scale = theme.scale();

        boolean kick = switch (row) {
            case 0 -> s == 0 || s == 8;
            case 1 -> s == 0 || s == 6 || s == 8 || s == 14;
            case 2 -> s == 0 || s == 3 || s == 6 || s == 8 || s == 11 || s == 14;
            default -> s % 2 == 0 || s == 3 || s == 11;
        };
        if (kick) {
            boolean downbeat = s == 0;
            synth.playBed(theme.hit(downbeat ? 48.0F : 58.0F, (downbeat ? 0.95F : 0.62F) * vol, 0.0F));
            if (downbeat) {
                synth.playBed(theme.accent(0.16F * vol, 0.0F));
            }
        }

        // Backbeat: the thing that makes it a groove rather than a pulse.
        if (row >= 1 && (s == 4 || s == 12)) {
            synth.playBed(theme.tom(104.0F, 0.50F * vol));
            synth.playBed(theme.accent(0.13F * vol, s == 4 ? -0.25F : 0.25F));
        }
        if (row >= 2 && s % 2 == 1) {
            synth.playBed(theme.hat(0.10F * vol, (s % 4 == 1) ? -0.35F : 0.35F));
        }
        if (row >= 3 && (s == 7 || s == 15)) {
            synth.playBed(theme.tom(88.0F, 0.34F * vol));
        }

        // The harmony. Bass on the anchors, and from the second tier up a riff over it.
        if (s == 0 || s == 6 || s == 10) {
            float degree = s == 6 ? scale[3] : 1.0F;
            synth.playBed(theme.bass(root * degree, (s == 0 ? 0.46F : 0.30F) * vol, 0.55F));
        }
        // The riff. Written out and identical every bar, so it is a tune rather than a scatter.
        int degree = MOTIF[row][s];
        if (degree >= 0) {
            synth.playBed(theme.lead(theme.tierHz(tier) * scale[degree],
                    (0.12F + 0.08F * climb) * vol, (s % 8 < 4) ? -0.3F : 0.3F));
        }
    }

    /**
     * How loud the bed is under whichever mask is turning.
     *
     * <p>Stepped per mask rather than run off {@link #climb}, for the same reason the pattern is: a
     * bed that got louder continuously would swell within a single turn, and everything inside a turn
     * is meant to be rock steady so that the fight at the corner is the only thing moving.
     */
    private float bedGain() {
        return 0.70F + 0.10F * Math.max(0, Math.min(3, tier));
    }

    /**
     * Tempo for a mask. The four are spread evenly across the configured range, so the bed steps up
     * a gear every time a mask lands and holds that gear until the next one.
     */
    private float tempoFor(int index) {
        int i = Math.max(0, Math.min(3, index));
        return lerp(cfg.drumBpmMin, cfg.drumBpmMax, i / 3.0F);
    }

    /** Runs something on the audio thread after a delay. See {@link SynthEngine#after}. */
    private void schedule(float delaySeconds, Runnable action) {
        synth.after(delaySeconds, action);
    }

    // ------------------------------------------------------------------ mute

    /**
     * Called every frame with whether the animation currently owns the screen, the stamp included.
     *
     * <p>Driving it from one place per frame rather than from the start and end of the animation is
     * what makes "the whole animation" mean it: the mute goes on within a frame of the kill and does
     * not lift until the stamp has faded, and no early exit can leave the player silenced.
     */
    public void setMuted(boolean wanted) {
        if (wanted) {
            // A reveal owns the screen or is about to: the sound output is opened now if it had been let
            // go, and kept open, so the first note is not kept waiting on a device. See SynthEngine.
            synth.keepAwake();
        }
        // The game itself is silenced by Butcher (audio/GameMute and mixin/SoundEngineMixin), which asks
        // SkyMaxx.gameShouldBeSilent() along with every other cutscene.
    }

    private static float lerp(float a, float b, float t) {
        return a + (b - a) * t;
    }

    private static float clamp01(float v) {
        return v < 0.0F ? 0.0F : (v > 1.0F ? 1.0F : v);
    }
}
