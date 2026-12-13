package com.butcher.audio;

import com.butcher.anim.EggTimeline;
import com.butcher.anim.EggTimeline.Drop;
import com.butcher.anim.EggTimeline.Ending;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

/**
 * The Egg's whole soundtrack as one list of timed cues, worked out once from the timeline - the screen plays what is due
 * and {@code tools/EggSoundtrack} renders the same list to a WAV. Pure.
 *
 * <b>Every cue before {@link EggTimeline#HIT} is the same for every drop</b> (EggTest renders them and compares): the
 * drone, a knock a beat - each a semitone higher and harder - the riser from half way, the race and the held breath. The
 * hit cuts all of it, and the outcome speaks. After the hit nothing is cut: every sound rings out (the user, on the
 * Seraph: a cut there is heard as a sound cut off).
 */
public final class EggSound {
    private EggSound() {}

    public static List<SeraphSound.Cue> schedule(EggTimeline tl) {
        long seed = tl.seed();
        long hit = EggTimeline.HIT;
        List<SeraphSound.Cue> out = new ArrayList<>();

        // ---- before the hit: the same for every drop
        out.add(cue(0, Voices.eggDrone(hit / 1000f)));
        long[] knocks = EggTimeline.KNOCKS;
        for (int i = 0; i < knocks.length; i++) {
            out.add(cue(knocks[i], Voices.eggKnock(i, i / (float) (knocks.length - 1), seed + 100 + i)));
        }
        long build = knocks[knocks.length / 2];
        out.add(cue(build, Voices.eggBuild((hit - build) / 1000f)));
        out.add(cue(EggTimeline.HOLD + 40, Voices.eggBreath((hit - EggTimeline.HOLD - 40) / 1000f, seed + 200)));
        int step = 0;
        for (long t = EggTimeline.HOLD + EggTimeline.RACE_MS; t < hit - 20; t += EggTimeline.RACE_MS) out.add(cue(t, Voices.eggRace(step++)));

        // ---- the hit
        Drop d = tl.drop();
        if (!d.win()) {
            out.add(new SeraphSound.Cue(hit, true, Voices.eggDud(seed + 300)));
            return sorted(out);
        }
        long arrive = tl.arrive(), burst = tl.burst();
        boolean big = tl.slow() > 0;
        float slow = tl.slow() / 1000f;
        switch (d.ending) {
            // A little under full: on some seeds the pieces' ringing stacked on the blow and clipped.
            case PLAIN -> out.add(new SeraphSound.Cue(hit, true, Voices.gained(Voices.eggBurst(0.5f, seed + 400), 0.72f)));
            case PET -> {
                // The hit in slow motion: the Thaw's own deep boom and rush under the shell coming apart, a heartbeat
                // for each second of it.
                out.add(new SeraphSound.Cue(hit, true, Voices.gained(Voices.eggBurst(slow, seed + 400), 0.66f)));
                out.add(cue(hit, Voices.gained(Voices.slowMotion(slow, seed + 401), 0.8f)));
                for (long t = hit + 260; t < arrive - 200; t += 520) out.add(cue(t, Voices.gained(Voices.heartbeat(seed + 410 + t), 0.6f)));
            }
            case DYE -> {
                out.add(new SeraphSound.Cue(hit, true, Voices.eggFreeze((burst - hit) / 1000f, seed + 400)));
                // The pearl climbing the shell, a glass note a step; quieter ones as it goes on out over the block and
                // the spikes; the egg winding up; and the one note of it becoming the dye. Nothing breaks.
                long span = EggTimeline.D_PEARLED - EggTimeline.D_PEARL;
                for (int i = 0; i < 11; i++) out.add(cue(EggTimeline.D_PEARL + span * i / 11, Voices.eggPearl(i)));
                long spread = EggTimeline.D_WORLD - EggTimeline.D_PEARLED;
                for (int i = 0; i < 6; i++) out.add(cue(EggTimeline.D_PEARLED + 120 + spread * i / 6, Voices.gained(Voices.eggPearl(10 - i), 0.5f)));
                out.add(cue(EggTimeline.D_RISE, Voices.eggSpin((burst - EggTimeline.D_RISE) / 1000f)));
                out.add(cue(burst, Voices.eggForm(seed + 420)));
            }
            default -> { }
        }
        out.add(cue(arrive, Voices.gained(Voices.eggArrive(big, seed + 500), 0.85f)));
        out.add(cue(arrive + 300, Voices.eggGlow((tl.total() - arrive) / 1000f + 1f, big)));
        return sorted(out);
    }

    private static SeraphSound.Cue cue(long at, Voice[] voices) {
        return new SeraphSound.Cue(at, false, voices);
    }

    /** By time; at the same moment a cut goes first, so it does not silence what it was cut for. */
    private static List<SeraphSound.Cue> sorted(List<SeraphSound.Cue> cues) {
        cues.sort(Comparator.comparingLong((SeraphSound.Cue c) -> c.at).thenComparing(c -> !c.cut));
        return cues;
    }
}
