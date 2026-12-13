package com.butcher.audio;

import com.butcher.anim.SeraphTimeline;
import com.butcher.anim.SeraphTimeline.Drop;
import com.butcher.anim.SeraphTimeline.Ending;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

/**
 * The Seraph's whole soundtrack as one list of timed cues, worked out once from the timeline - the screen plays what is
 * due and {@code tools/SeraphSoundtrack} renders the same list to a WAV. Pure.
 *
 * <b>Every cue before {@link SeraphTimeline#REVEAL} is the same for every drop</b> (SeraphTest renders them and
 * compares): the End drone, the crystals' hum, a thud and a glass clink per hit in the colour of the moment, a vwoop on
 * each teleport, the angry scream, a tick a step through the last race of colours, the throw. At the reveal everything
 * is cut and the outcome speaks. The voices are the ones the user liked (2026-11-08: "the sounds are great"); the
 * rework only moved them to the new beats and built the new endings out of them.
 */
public final class SeraphSound {
    private SeraphSound() {}

    public static final class Cue {
        public final long at;
        public final boolean cut;
        public final Voice[] voices;

        Cue(long at, boolean cut, Voice[] voices) {
            this.at = at;
            this.cut = cut;
            this.voices = voices;
        }
    }

    private static final int[] PHRYGIAN_DOMINANT = {0, 1, 4, 5, 7, 8, 10};
    private static final int[] HARMONIC_MINOR = {0, 2, 3, 5, 7, 8, 11};

    public static List<Cue> schedule(SeraphTimeline tl) {
        long seed = tl.seed();
        long R = SeraphTimeline.REVEAL;
        List<Cue> out = new ArrayList<>();

        // ---- before the reveal: the same for every drop
        out.add(new Cue(0, false, Voices.seraphSwirl(SeraphTimeline.TELEPORT_IN / 1000f, seed)));
        out.add(new Cue(SeraphTimeline.TELEPORT_IN, false, Voices.seraphVwoop(1f, seed + 1)));
        out.add(new Cue(100, false, Voices.seraphPillars(seed + 2)));
        out.add(new Cue(0, false, Voices.seraphDrone(R / 1000f, seed + 3)));
        long hum = SeraphTimeline.TELEPORT_IN + 250;
        out.add(new Cue(hum, false, Voices.seraphCrystalHum((R - hum) / 1000f)));
        long[] steps = SeraphTimeline.STEPS;
        // Each hit a semitone higher than the last, and harder (the user, 2026-11-09: no adrenaline).
        for (int i = 0; i < steps.length; i++) {
            int glass = SeraphTimeline.CYCLE[i % SeraphTimeline.CYCLE.length].ordinal();
            out.add(new Cue(steps[i], false, Voices.seraphHit(glass, i, i / (float) (steps.length - 1), seed + 100 + i)));
        }
        // The heartbeat, racing from the first hits to the throw.
        long[] hearts = SeraphTimeline.HEARTS;
        for (int i = 0; i < hearts.length; i++) {
            float k = i / (float) (hearts.length - 1);
            float gap = i + 1 < hearts.length ? (hearts[i + 1] - hearts[i]) / 1000f : 0.5f;
            out.add(new Cue(hearts[i], false, Voices.seraphPulse(k, gap, seed + 150 + i)));
        }
        for (int k = 0; k < SeraphTimeline.DODGE_STEPS.length; k++) {
            out.add(new Cue(steps[SeraphTimeline.DODGE_STEPS[k]] + 20, false, Voices.seraphVwoop(0.9f + 0.12f * k, seed + 200 + k)));
        }
        long scream = steps[5];
        out.add(new Cue(scream, false, Voices.seraphScream((R - scream) / 1000f, seed + 300)));
        // The riser from half way through the hits, so the whole second half climbs.
        long build = steps[4];
        out.add(new Cue(build, false, Voices.seraphBuild((R - build) / 1000f)));
        // The flight: a held breath to the landing.
        out.add(new Cue(SeraphTimeline.RELEASE, false, Voices.seraphInhale((R - SeraphTimeline.RELEASE) / 1000f, seed + 502)));
        // The race of colours: a tick a step, a semitone up each time, as the Thaw's last strike.
        long[] flicks = SeraphTimeline.FLICKS;
        for (int f = 0; f < flicks.length; f++) out.add(new Cue(flicks[f], false, Voices.seraphFlicker(f)));
        out.add(new Cue(SeraphTimeline.THROW, false, Voices.seraphThrow(false, seed + 500)));
        out.add(new Cue(SeraphTimeline.RELEASE, false, Voices.seraphThrow(true, seed + 501)));

        // ---- the reveal
        Drop d = tl.drop();
        if (!d.win()) {
            // +5 dB: the bust was 6 dB softer than the other animations' busts (the review, sound).
            out.add(new Cue(R, true, Voices.gained(Voices.seraphPowerDown(seed + 600), 1.78f)));
            for (int i = 0; i < 3; i++) out.add(new Cue(SeraphTimeline.B_SPUTTER + i * 100L, false, Voices.gained(Voices.seraphFlicker(2 - i), 0.8f)));
            out.add(new Cue(SeraphTimeline.B_LAUGH, false, Voices.gained(Voices.seraphScream(0.4f, seed + 602), 0.7f)));
            out.add(new Cue(SeraphTimeline.B_BLINK, false, Voices.gained(Voices.seraphVwoop(0.7f, seed + 601), 1.78f)));
            return sorted(out);
        }
        out.add(new Cue(R, true, Voices.seraphPowerUp(d.lands.ordinal(), seed + 600)));
        long arrive = tl.arrive();
        Ending e = d.ending;
        switch (e) {
            case PLAIN -> {
                out.add(new Cue(SeraphTimeline.SHATTER, false, Voices.seraphShatter(seed + 610)));
                out.add(new Cue(SeraphTimeline.CRYSTALS_BLOW, false, Voices.seraphCrystalsBlow(seed + 620)));
                out.add(new Cue(SeraphTimeline.DEATH, false, Voices.seraphDeath(seed + 630)));
                out.add(new Cue(SeraphTimeline.POOF, false, Voices.seraphPoof(seed + 640)));
                out.add(new Cue(R + 300, false, Voices.seraphRise((arrive - R - 300) / 1000f)));
            }
            case JACKPOT -> {
                out.add(new Cue(R + 100, false, Voices.score(138.59f, PHRYGIAN_DOMINANT, (SeraphTimeline.J_SHOCK - R - 100) / 1000f, 0.5f, 0.24f)));
                out.add(new Cue(SeraphTimeline.SHATTER, false, Voices.seraphShatter(seed + 610)));
                out.add(new Cue(SeraphTimeline.J_VANISH, false, Voices.seraphVwoop(0.8f, seed + 730)));
                for (int k = 0; k < SeraphTimeline.J_COUNT; k++) {
                    out.add(new Cue(SeraphTimeline.jIn(k), false, Voices.seraphVwoop(0.9f + 0.09f * k, seed + 740 + k)));
                }
                out.add(new Cue(SeraphTimeline.J_STARE, false, Voices.gained(Voices.seraphScream((SeraphTimeline.J_PULL - SeraphTimeline.J_STARE) / 1000f, seed + 745), 0.8f)));
                out.add(new Cue(SeraphTimeline.J_PULL, false, Voices.seraphImplode((SeraphTimeline.J_PULLED - SeraphTimeline.J_PULL) / 1000f)));
                out.add(new Cue(SeraphTimeline.J_SHOCK, false, Voices.seraphShock(seed + 750)));
                out.add(new Cue(SeraphTimeline.J_SHOCK, false, Voices.seraphCrystalsBlow(seed + 751)));
                out.add(new Cue(SeraphTimeline.J_SHOCK + 100, false, Voices.seraphRumble(3f, seed + 752)));
                // The end stone landing, each thud when its stone hits the ground, the bigger ones louder; stones landing
                // within 60 ms of one already heard are one thud - the biggest one's, so they go in biggest first.
                float[][] stones = SeraphTimeline.jStones(seed);
                long[] lands = new long[stones.length];
                for (int i = 0; i < stones.length; i++) lands[i] = SeraphTimeline.J_SHOCK + Math.round(SeraphTimeline.jStoneLands(stones[i]) * 1000f);
                Integer[] bySize = new Integer[stones.length];
                for (int i = 0; i < bySize.length; i++) bySize[i] = i;
                java.util.Arrays.sort(bySize, (a, b) -> Float.compare(stones[b][2], stones[a][2]));
                java.util.List<Long> heard = new java.util.ArrayList<>();
                for (int i : bySize) {
                    boolean near = false;
                    for (long h : heard) near |= Math.abs(h - lands[i]) < 60;
                    if (near) continue;
                    heard.add(lands[i]);
                    out.add(new Cue(lands[i], false, Voices.gained(Voices.seraphLand(seed + 753 + i), 0.14f + 0.07f * stones[i][2])));
                }
                out.add(new Cue(SeraphTimeline.J_SHOCK + 150, false, Voices.seraphRise((arrive - SeraphTimeline.J_SHOCK - 150) / 1000f)));
            }
            case EYE -> {
                // The beam sucked back into the glyph; time stops. Nothing is cut: every sound rings out (the user, 2026-11-08).
                out.add(new Cue(SeraphTimeline.E_SUCK, false, Voices.seraphImplode(0.32f)));
                out.add(new Cue(SeraphTimeline.E_SUCK + 300, false, Voices.seraphFreeze(seed + 760)));
                for (int i = 0; i < SeraphTimeline.E_CRACK.length; i++) {
                    out.add(new Cue(SeraphTimeline.E_CRACK[i], false, Voices.seraphCrack(0.22f, 0.07f + 0.03f * i, seed + 770 + i)));
                }
                out.add(new Cue(SeraphTimeline.E_BURST, false, Voices.seraphShatter(seed + 771)));
                out.add(new Cue(SeraphTimeline.E_BURST, false, Voices.seraphCoreHum((SeraphTimeline.E_SHOW - SeraphTimeline.E_BURST) / 1000f)));
                out.add(new Cue(SeraphTimeline.E_OPEN[0], false, Voices.seraphEyeOpen(seed + 772)));
                out.add(new Cue(SeraphTimeline.E_UP, false, Voices.seraphGlance(seed + 773)));
                out.add(new Cue(SeraphTimeline.E_LEFT, false, Voices.seraphGlance(seed + 774)));
                out.add(new Cue(SeraphTimeline.E_RIGHT, false, Voices.seraphGlance(seed + 775)));
                out.add(new Cue(SeraphTimeline.E_BLINK, false, Voices.gained(Voices.seraphGlance(seed + 776), 0.5f)));
                out.add(new Cue(SeraphTimeline.E_PULSE, false, Voices.seraphHeartboom(seed + 777)));
                out.add(new Cue(SeraphTimeline.E_PULL, false, Voices.seraphImplode((SeraphTimeline.E_PULLED - SeraphTimeline.E_PULL) / 1000f)));
                for (int k = 0; k < 5; k++) {
                    out.add(new Cue(SeraphTimeline.E_PULL + 120 + k * 230L, false, Voices.seraphVwoop(0.75f - 0.07f * k, seed + 780 + k)));
                }
                // The transform: a swell as it turns, a chime as the real head comes round.
                out.add(new Cue(SeraphTimeline.E_TRANSFORM, false, Voices.seraphRise(SeraphTimeline.E_TURN / 1000f)));
                out.add(new Cue(SeraphTimeline.E_TRANSFORM + SeraphTimeline.E_TURN / 2, false, Voices.gained(Voices.seraphShatter(seed + 790), 0.6f)));
                out.add(new Cue(SeraphTimeline.E_SHOW, false, Voices.seraphRise((arrive - SeraphTimeline.E_SHOW) / 1000f)));
            }
            case WINGS -> {
                out.add(new Cue(SeraphTimeline.W_DEEPEN, false, Voices.seraphRise(0.4f)));
                out.add(new Cue(SeraphTimeline.W_FREEZE, false, Voices.seraphFreeze(seed + 760)));
                out.add(new Cue(SeraphTimeline.W_RISE, false, Voices.seraphRise((SeraphTimeline.W_RISEN - SeraphTimeline.W_RISE) / 1000f)));
                out.add(new Cue(SeraphTimeline.W_RISE, false, Voices.score(138.59f, HARMONIC_MINOR, (SeraphTimeline.W_HUSH - SeraphTimeline.W_RISE) / 1000f, 0.5f, 0.24f)));
                for (int p = 0; p < 3; p++) out.add(new Cue(SeraphTimeline.W_PAIR[p], false, Voices.seraphFlap(0.7f + 0.25f * p, seed + 800 + p)));
                for (int i = 0; i < 8; i++) out.add(new Cue(SeraphTimeline.W_HALO + i * 70L, false, Voices.seraphPlip(i)));
                out.add(new Cue(SeraphTimeline.W_FLARE, false, Voices.seraphCoreHum((SeraphTimeline.W_HUSH - SeraphTimeline.W_FLARE) / 1000f)));
                out.add(new Cue(SeraphTimeline.W_FLARE + 200, false, Voices.seraphHeartboom(seed + 810)));
                // The splash and the glass a beat after it: together at full they peaked over 1.
                out.add(new Cue(SeraphTimeline.W_BURST, false, Voices.gained(Voices.paintSplash(seed + 766), 0.82f)));
                Voice[] glass = Voices.gained(Voices.seraphShatter(seed + 767), 0.8f);
                for (int i = 0; i < glass.length; i++) glass[i] = Voices.after(0.22f, glass[i]);
                out.add(new Cue(SeraphTimeline.W_BURST, false, glass));
                for (int i = 0; i < 9; i++) out.add(new Cue(SeraphTimeline.W_BURST + 250 + i * 160L, false, Voices.seraphGlug(i)));
                // The dye's coming: the paint drawn back in, the orb's three beats, its burst, the descent.
                out.add(new Cue(SeraphTimeline.W_GATHER, false, Voices.seraphImplode((SeraphTimeline.W_ORB - SeraphTimeline.W_GATHER) / 1000f)));
                for (long beat : SeraphTimeline.W_BEATS) out.add(new Cue(beat, false, Voices.seraphHeartboom(seed + 820 + beat)));
                out.add(new Cue(SeraphTimeline.W_FORM, false, Voices.gained(Voices.seraphShatter(seed + 830), 0.7f)));
                out.add(new Cue(SeraphTimeline.W_FORM, false, Voices.seraphPowerUp(SeraphTimeline.Glass.PURPLE.ordinal(), seed + 831)));
                out.add(new Cue(SeraphTimeline.W_DROP, false, Voices.seraphRise((arrive - SeraphTimeline.W_DROP) / 1000f)));
            }
            default -> { }
        }
        boolean big = e == Ending.JACKPOT || e == Ending.EYE || e == Ending.WINGS;
        out.add(new Cue(arrive, false, Voices.seraphArrive(big, seed + 800)));
        out.add(new Cue(arrive + 300, false, Voices.seraphGlow((tl.total() - arrive) / 1000f + 1.0f, big, seed + 900)));
        return sorted(out);
    }

    /** By time; at the same moment a cut goes first, so it does not silence what it was cut for. */
    private static List<Cue> sorted(List<Cue> cues) {
        cues.sort(Comparator.comparingLong((Cue c) -> c.at).thenComparing(c -> !c.cut));
        return cues;
    }
}
