package com.butcher.audio;

import com.butcher.anim.SlayerTimeline;
import com.butcher.anim.SlayerTimeline.Boss;
import com.butcher.anim.SlayerTimeline.Ending;

import java.util.ArrayList;
import java.util.Comparator;
import com.butcher.render.CelesteFight;
import java.util.List;

/**
 * The Grave's and the Cocoon's soundtrack as one list of timed cues, worked out once from the timeline - the screen
 * plays what is due. Pure. Every cue before {@link SlayerTimeline#REVEAL} is the same for every drop (SlayerTest);
 * at the reveal everything is cut and the outcome speaks. The special endings add their own ({@link #ending}).
 */
public final class SlayerSound {
    private SlayerSound() {}

    public static List<HellionSound.Cue> schedule(SlayerTimeline tl) {
        long seed = tl.seed();
        long R = SlayerTimeline.REVEAL;
        long[] beats = SlayerTimeline.BEATS;
        long last = beats[beats.length - 1];
        boolean grave = tl.boss() == Boss.REVENANT;
        List<HellionSound.Cue> out = new ArrayList<>();
        if (tl.boss() == Boss.SVEN) {
            den(out, tl);
            out.sort(Comparator.comparingLong(c -> c.at));
            return out;
        }
        if (tl.boss() == Boss.NECRON) {
            chest(out, tl);
            out.sort(Comparator.comparingLong(c -> c.at));
            return out;
        }

        // ---- before the reveal: identical for every drop
        out.add(new HellionSound.Cue(0, false, Voices.labRise(seed)));
        for (int i = 0; i < beats.length; i++) {
            if (grave) {
                out.add(new HellionSound.Cue(beats[i] - 180, false, Voices.chopWhoosh(Math.min(2, i), seed + i)));
                out.add(new HellionSound.Cue(beats[i], false, i == beats.length - 1 ? Voices.labKnock(seed + i) : Voices.chopHit(Math.min(2, i), seed + i)));
            } else {
                out.add(new HellionSound.Cue(beats[i] - 140, false, Voices.stingWhoosh(0.22f, seed + i)));
                out.add(new HellionSound.Cue(beats[i] + 10, false, Voices.chopHit(Math.min(2, i), seed + 40 + i)));
            }
        }
        out.add(new HellionSound.Cue(last + 120, false, Voices.thawBuildUp((R - last - 120) / 1000f)));
        out.add(new HellionSound.Cue(last, false, Voices.heartRumble((R - last) / 1000f, seed)));

        // ---- the reveal
        if (!tl.drop().win()) {
            out.add(new HellionSound.Cue(R, true, grave ? Voices.labEmpty() : Voices.chopSplit()));
            out.add(new HellionSound.Cue(R + 380, false, grave ? Voices.chopCrumble(seed) : Voices.labEmpty()));
        } else {
            out.add(new HellionSound.Cue(R, true, grave ? Voices.thawExplode(seed) : Voices.chopSplit()));
            if (!grave) out.add(new HellionSound.Cue(R + 60, false, Voices.stingDrip(seed)));
            if (tl.ending() == Ending.PLAIN) {
                out.add(new HellionSound.Cue(tl.arrive(), false, tl.intensity() >= 0.4f ? Voices.fanfare() : Voices.labArrive()));
            } else {
                ending(out, tl);
                out.add(new HellionSound.Cue(tl.arrive(), false, Voices.fanfare()));
                out.add(new HellionSound.Cue(tl.arrive() + 120, false, Voices.midasCrowned()));
            }
        }
        out.sort(Comparator.comparingLong(c -> c.at));
        return out;
    }

    /**
     * The Hunt: the howl it comes in with; on each blow the sword's sweep, the blow landing and its yelp, growls
     * between; the pups' puffs and yaps at half health; the last blow and its dying whine; then, cut at the reveal,
     * the puff it goes up in and its teeth falling - and each ending its own.
     */
    static void den(List<HellionSound.Cue> out, SlayerTimeline tl) {
        long seed = tl.seed();
        long R = SlayerTimeline.REVEAL;
        long[] beats = SlayerTimeline.BEATS;
        long last = beats[beats.length - 1];
        // ---- before the reveal: identical for every drop. It is dead: its last whine, the death puff.
        out.add(new HellionSound.Cue(0, false, Voices.gained(Voices.fleeceWind(3.6f, seed), 0.5f)));
        out.add(new HellionSound.Cue(0, false, Voices.svenWhine(seed + 20)));
        out.add(new HellionSound.Cue(60, false, Voices.seraphPoof(seed + 9)));
        // Its soul tearing out of it, and away into the trees, the woods rushing past.
        out.add(new HellionSound.Cue(com.butcher.render.SvenScene.RISE, false, Voices.ghostWail(seed)));
        out.add(new HellionSound.Cue(com.butcher.render.SvenScene.BOLT - 60, false, Voices.stingWhoosh(0.5f, seed + 1)));
        out.add(new HellionSound.Cue(com.butcher.render.SvenScene.BOLT, false,
                Voices.gained(Voices.fleeceAir((com.butcher.render.SvenScene.ARRIVE - com.butcher.render.SvenScene.BOLT) / 1000f, seed), 0.8f)));
        // Every beat it flickers - coming apart - and the pack growls in the dark.
        for (int i = 0; i < beats.length; i++) out.add(new HellionSound.Cue(beats[i], false, Voices.seraphFlicker(i)));
        out.add(new HellionSound.Cue(beats[0] + 450, false, Voices.svenGrowl(0.5f, seed + 3)));
        out.add(new HellionSound.Cue(beats[2] + 300, false, Voices.svenGrowl(0.4f, seed + 4)));
        // Up onto the rock; it turns, and howls into the reveal.
        out.add(new HellionSound.Cue(com.butcher.render.SvenScene.UP, false, Voices.gained(Voices.chopLand(seed + 5), 0.5f)));
        out.add(new HellionSound.Cue(com.butcher.render.SvenScene.HOWL, false,
                Voices.svenHowl(1.1f, (R - com.butcher.render.SvenScene.HOWL) / 1000f + 0.5f, 0.2f, false, seed + 6)));
        out.add(new HellionSound.Cue(last, false, Voices.heartRumble((R - last) / 1000f, seed)));
        // ---- the reveal
        if (!tl.drop().win()) {
            out.add(new HellionSound.Cue(R, true, Voices.ghostBurst(seed + 9)));
            out.add(new HellionSound.Cue(R + 150, false, Voices.gained(Voices.dustWind(1.0f, seed), 0.7f)));
            return;
        }
        switch (tl.ending()) {
            case STORM -> {
                // In step with SvenScene: the clouds over 1.1 s, the charge in the ground from 0.5 s, the bolt at 1.5 s.
                out.add(new HellionSound.Cue(R, true, Voices.seraphRumble(1.6f, seed)));
                for (int i = 0; i < 4; i++) out.add(new HellionSound.Cue(R + 600 + i * 210L, false, Voices.eruptionZap(seed + 40 + i)));
                out.add(new HellionSound.Cue(R + 1500, false, Voices.eruptionThunder(1f, seed)));
                out.add(new HellionSound.Cue(R + 1500, false, Voices.seraphShock(seed)));
                for (int i = 0; i < 8; i++) out.add(new HellionSound.Cue(R + 1900 + i * 290L, false, Voices.eruptionZap(seed + 60 + i)));
                out.add(new HellionSound.Cue(tl.arrive(), false, Voices.fanfare()));
                out.add(new HellionSound.Cue(tl.arrive() + 120, false, Voices.midasCrowned()));
            }
            case MOON -> moonfang(out, tl, seed, R);
            default -> {
                out.add(new HellionSound.Cue(R, true, Voices.ghostBurst(seed + 9)));
                out.add(new HellionSound.Cue(R, false, Voices.relicIgnite()));
                out.add(new HellionSound.Cue(tl.arrive(), false, tl.intensity() >= 0.4f ? Voices.fanfare() : Voices.labArrive()));
            }
        }
    }

    private static final int[] AEOLIAN = {0, 2, 3, 5, 7, 8, 10};
    private static final int[] HARMONIC_MINOR = {0, 2, 3, 5, 7, 8, 11};

    /**
     * The Celeste Dye's fight (render/CelesteFight), every cue on its beat - placed in real time through the fight's own
     * clock (CelesteFight.real), so a hit lands on its frame even where time stops round it: the howl and the
     * constellation, the comets and the star wolf built, the standoff and the two shings, the first clash frozen, the
     * fight over a driving score, the climb, the slam, the pack and the roar, the beams' struggle and the choir as the soul
     * takes the moon's colour, the blast held in slow motion, the last howl and the dye. No cue cuts the sound after the
     * reveal: each ends where its moment does.
     */
    static void moonfang(List<HellionSound.Cue> out, SlayerTimeline tl, long seed, long R) {
        Fight f = new Fight(out, R);
        // The moon answering the howl; the stars, one note each; the lines between them a harp; the flare.
        out.add(new HellionSound.Cue(R, true, Voices.relicMoon(3.2f)));
        f.at(250, Voices.svenHowl(1.25f, 1.9f, 0.18f, false, seed + 9));
        f.at(CelesteFight.STARS - 150, Voices.gained(Voices.chiShimmer(2.2f, seed), 0.7f));
        for (int i = 0; i < CelesteFight.CONSTELLATION.length; i++) f.at(CelesteFight.STARS + i * 55L, Voices.gained(Voices.seraphPlip(i), 0.7f));
        f.at(CelesteFight.LINES, Voices.fleeceHarp(0.75f, false));
        f.at(CelesteFight.FLARE - 250, Voices.celesteCharge(0.35f, 330f, 1320f));
        // The stars fall as comets; each lands with its note, and the wolf is there.
        f.at(CelesteFight.FALL, Voices.stingWhoosh(0.5f, seed + 12));
        for (int i = 0; i < CelesteFight.CONSTELLATION.length; i += 2) {
            f.at((long) CelesteFight.partArrives(i), Voices.gained(Voices.seraphPlip(11 - i), 0.55f));
        }
        f.at(CelesteFight.FORMED_FOE - 40, Voices.seraphVwoop(1.2f, seed + 10));
        f.at(CelesteFight.FORMED_FOE + 60, Voices.seraphRoar(0.9f, true, 0.5f, seed + 11));
        f.at(CelesteFight.LAND, Voices.seraphLand(seed + 13));
        f.at(CelesteFight.LAND, Voices.gained(Voices.eruptionBoom(2, 0.6f, seed + 14), 0.8f));
        // The standoff: a hop, wind, a growl; the world holds its breath on one high note - and each looks up.
        f.at(CelesteFight.HOP_LAND, Voices.gained(Voices.chopLand(seed + 15), 0.45f));
        f.at(CelesteFight.CIRCLE, Voices.gained(Voices.fleeceWind(1.6f, seed + 16), 0.9f));
        f.at(CelesteFight.CIRCLE + 60, Voices.svenGrowl(0.7f, seed + 17));
        f.at(CelesteFight.CUT1 - 150, Voices.seraphStill(1.0f));
        f.at(CelesteFight.CUT1 + 240, Voices.celesteShing(seed + 18));
        f.at(CelesteFight.CUT2 + 240, Voices.celesteShing(seed + 19));
        f.at(CelesteFight.CROUCH, Voices.svenGrowl(0.35f, seed + 20));
        // The leap, and the first clash - the biggest, frozen: the shock wave and one held note while the camera walks round.
        f.at(CelesteFight.LEAP, Voices.celesteDash(0.24f, seed + 21));
        f.at(CelesteFight.CLASH, Voices.celesteClash(1f, seed + 22));
        f.at(CelesteFight.CLASH, Voices.seraphShock(seed + 23));
        f.at(CelesteFight.CLASH + 20, Voices.seraphStill(f.len(CelesteFight.CLASH + 20, CelesteFight.CLASH + 60)));
        f.at(CelesteFight.CLASH + 60, Voices.celesteDash(0.3f, seed + 24));
        f.at(CelesteFight.SKID, Voices.gained(Voices.eruptionGroundCrack(seed + 25), 0.5f));
        // The fight, over a score in A minor that drives to the slam.
        f.at(CelesteFight.SKID + 100, Voices.gained(Voices.score(110f, AEOLIAN, f.len(CelesteFight.SKID + 100, CelesteFight.SLAM) - 0.1f, 0.3f, 0.16f), 0.85f));
        // Up: both spring off the ground, meet in the air, round each other higher; the sky goes still and rumbles.
        f.at(CelesteFight.LIFTOFF - 40, Voices.gained(Voices.eruptionGroundCrack(seed + 26), 0.45f));
        f.at(CelesteFight.LIFTOFF, Voices.celesteDash(f.len(CelesteFight.LIFTOFF, CelesteFight.ASC1) + 0.1f, seed + 27));
        f.at(CelesteFight.ASC1, Voices.celesteClash(0.6f, seed + 28));
        f.at(CelesteFight.ASC1 + 20, Voices.stingWhoosh(0.45f, seed + 29));
        f.at(CelesteFight.ASC2, Voices.gained(Voices.celesteClash(0.45f, seed + 30), 0.8f));
        f.at(CelesteFight.SKY - 120, Voices.gained(Voices.fleeceWind(f.len(CelesteFight.SKY - 120, CelesteFight.DASH) + 0.3f, seed + 31), 0.8f));
        f.at(CelesteFight.SKY, Voices.gained(Voices.seraphRumble(f.len(CelesteFight.SKY, CelesteFight.DASH), seed + 32), 0.9f));
        f.at(CelesteFight.SKY + 150, Voices.svenGrowl(0.5f, seed + 33));
        // The barrage: paw on paw, faster and faster, a little higher as it goes; the wind-up; the break.
        f.at(CelesteFight.DASH, Voices.celesteDash(0.16f, seed + 34));
        for (int j = 0; j < CelesteFight.RUSH_HITS.length; j++) {
            long at = CelesteFight.RUSH_HITS[j];
            f.at(at, Voices.gained(Voices.celesteClash(0.18f + 0.012f * j, seed + 200 + j), 0.55f + 0.02f * j));
            if (j % 3 == 0) f.at(at, Voices.gained(Voices.svenStrike(false, seed + 260 + j), 0.5f));
        }
        f.at(CelesteFight.WINDUP - 60, Voices.celesteCharge(f.len(CelesteFight.WINDUP - 60, CelesteFight.BREAK), 220f, 660f));
        f.at(CelesteFight.BREAK, Voices.celesteClash(1f, seed + 35));
        f.at(CelesteFight.BREAK, Voices.seraphShock(seed + 36));
        f.at(CelesteFight.BREAK + 10, Voices.seraphStill(f.len(CelesteFight.BREAK + 10, CelesteFight.BREAK + 40)));
        f.at(CelesteFight.BREAK + 40, Voices.stingWhoosh(0.4f, seed + 37));
        // The lightning: a crack and a zap for every dash, the thunder after it.
        for (int i = 0; i < CelesteFight.ZIGS.length; i++) {
            long at = CelesteFight.ZIGS[i];
            f.at(at - CelesteFight.ZIG_HALF, Voices.gained(Voices.eruptionZap(seed + 40 + i), 0.75f));
            f.at(at, Voices.gained(Voices.celesteClash(0.35f + 0.05f * i, seed + 50 + i), 0.85f));
        }
        f.at(CelesteFight.ZIGS[CelesteFight.ZIGS.length - 1] + 60, Voices.gained(Voices.eruptionThunder(0.7f, seed + 58), 0.8f));
        // The crescent: the blade drawn, the slash, the moons ringing off it.
        f.at(CelesteFight.HOVER + 60, Voices.celesteCharge(f.len(CelesteFight.HOVER + 60, CelesteFight.SLASH), 330f, 990f));
        f.at(CelesteFight.SLASH - 160, Voices.stingWhoosh(0.35f, seed + 60));
        f.at(CelesteFight.SLASH, Voices.celesteShing(seed + 61));
        f.at(CelesteFight.SLASH, Voices.svenStrike(true, seed + 62));
        f.at(CelesteFight.SLASH + 14, Voices.gained(Voices.celesteClash(0.8f, seed + 63), 0.8f));
        for (int i = 0; i < 4; i++) f.at(CelesteFight.SLASH + 60 + i * 70L, Voices.gained(Voices.seraphPlip(8 - i), 0.45f));
        // The climb: a riser, the air rushing, a blow every turn; the flip at the top.
        f.at(CelesteFight.CLIMB, Voices.eruptionSwell(f.len(CelesteFight.CLIMB, CelesteFight.SLAM), seed + 64));
        for (int j = 0; j < CelesteFight.BLOWS.length; j++) {
            long at = CelesteFight.BLOWS[j];
            f.at(at - 110, Voices.hellionRodPass(1.4f, seed + 70 + j));
            f.at(at, Voices.svenSweep(j == CelesteFight.BLOWS.length - 1, seed + 80 + j));
            f.at(at, Voices.gained(Voices.celesteClash(0.3f + 0.06f * j, seed + 90 + j), 0.8f));
        }
        f.at(CelesteFight.FLIP, Voices.stingWhoosh(0.35f, seed + 96));
        // The slam, the fall, and the soul driven into the ground - the impact frame silent but for the crack.
        f.at(CelesteFight.SLAM, Voices.celesteClash(0.9f, seed + 97));
        f.at(CelesteFight.SLAM, Voices.svenStrike(true, seed + 98));
        f.at(CelesteFight.SLAM + 60, Voices.celesteDash(f.len(CelesteFight.SLAM + 60, CelesteFight.CRASH), seed + 99));
        f.at(CelesteFight.CRASH, Voices.eruptionBoom(3, 0.85f, seed + 100));
        f.at(CelesteFight.CRASH, Voices.eruptionGroundCrack(seed + 101));
        f.at(CelesteFight.CRASH + 100, Voices.gained(Voices.seraphRumble(1.4f, seed + 102), 0.8f));
        // It gets up and howls; the pack's ghosts pour out of the woods; the star wolf roars them apart; they run home.
        f.at(CelesteFight.RISE, Voices.svenGrowl(0.6f, seed + 103));
        f.at(CelesteFight.HOWL, Voices.svenHowl(1.05f, 0.85f, 0.24f, false, seed + 104));
        f.at(CelesteFight.PACK, Voices.svenPack(5, seed + 105));
        f.at(CelesteFight.ROAR - 80, Voices.seraphRoar(1.0f, false, 0.85f, seed + 106));
        f.at(CelesteFight.ROAR, Voices.huntShock(seed + 107));
        for (int i = 0; i < 3; i++) f.at(CelesteFight.ROAR + 60 + i * 60L, Voices.gained(Voices.ghostBurst(seed + 108 + i), 0.6f));
        f.at(CelesteFight.ABSORB + 260, Voices.gained(Voices.chiShimmer(1.0f, seed + 112), 0.6f));
        // The beams: each charges, then the struggle - one buzzing drone the whole way, the soul pushed back on three
        // heartbeats; the moon's own beam and the choir as it takes its colour, its drone over the first; the drive.
        f.at(CelesteFight.CHARGE, Voices.celesteCharge(f.len(CelesteFight.CHARGE, CelesteFight.BEAM), 110f, 440f));
        f.at(CelesteFight.BEAM, Voices.gained(Voices.seraphShock(seed + 120), 0.8f));
        f.at(CelesteFight.BEAM, Voices.celesteBeam(f.len(CelesteFight.BEAM, CelesteFight.BOOM), 82.41f, 1f, seed + 121));
        f.at(CelesteFight.BEAM_MEET, Voices.celesteClash(0.7f, seed + 122));
        for (int i = 0; i < 3; i++) {
            long at = CelesteFight.BEAM_MEET + 600 + i * (CelesteFight.POWER - CelesteFight.BEAM_MEET - 600) / 3;
            f.at(at, Voices.gained(Voices.heartbeat(seed + 123 + i), 1.1f + 0.2f * i));
        }
        f.at(CelesteFight.POWER - 500, Voices.celesteCharge(0.5f, 220f, 880f));
        f.at(CelesteFight.POWER, Voices.seraphPowerUp(3, seed + 127));
        f.at(CelesteFight.POWER + 100, Voices.seraphJudgement(1.8f, seed + 128));
        f.at(CelesteFight.POWER + 150, Voices.celesteBeam(f.len(CelesteFight.POWER + 150, CelesteFight.BOOM), 123.47f, 1.2f, seed + 129));
        f.at(CelesteFight.DRIVE, Voices.eruptionSwell(f.len(CelesteFight.DRIVE, CelesteFight.BOOM), seed + 130));
        // The blast, held in slow motion: the tape winding down, one ringing note; the stars going home.
        f.at(CelesteFight.BOOM, Voices.hellionSupernova(seed + 131));
        f.at(CelesteFight.BOOM, Voices.celesteClash(1f, seed + 132));
        f.at(CelesteFight.BOOM + 20, Voices.hellionSlow(f.len(CelesteFight.BOOM + 20, CelesteFight.BOOM + 260)));
        f.at(CelesteFight.BOOM + 60, Voices.seraphStill(f.len(CelesteFight.BOOM + 60, CelesteFight.STARRISE + 300)));
        f.at(CelesteFight.STARRISE, Voices.gained(Voices.chiShimmer(2.0f, seed + 133), 0.8f));
        // Home: a hop back onto the rock, one more howl; its flame folds into the dye.
        f.at(CelesteFight.HOP2, Voices.celesteDash(0.3f, seed + 134));
        f.at(CelesteFight.LANDED, Voices.gained(Voices.chopLand(seed + 135), 0.5f));
        f.at(CelesteFight.HOWL2, Voices.svenHowl(1.2f, 1.3f, 0.2f, false, seed + 136));
        f.at(CelesteFight.CONDENSE, Voices.seraphImplode(f.len(CelesteFight.CONDENSE, CelesteFight.FORMED)));
        f.at(CelesteFight.FORMED, Voices.relicIgnite());
        out.add(new HellionSound.Cue(tl.arrive(), false, Voices.fanfare()));
        out.add(new HellionSound.Cue(tl.arrive() + 120, false, Voices.midasCrowned()));
    }

    /** The fight's cues, each placed at its beat's real time after the reveal. */
    private record Fight(List<HellionSound.Cue> out, long R) {
        void at(long world, Voice[] v) {
            out.add(new HellionSound.Cue(R + CelesteFight.real(world), false, v));
        }

        /** Seconds of real time between two beats. */
        float len(long from, long to) {
            return Math.max(0.05f, (CelesteFight.real(to) - CelesteFight.real(from)) / 1000f);
        }
    }

    /**
     * Necron's Chest: a torch catching on each beat (the four lords' fires), the chest knocking on its hinge, the rattle
     * held to the reveal; then the lid, and each ending its own.
     */
    static void chest(List<HellionSound.Cue> out, SlayerTimeline tl) {
        long seed = tl.seed();
        long R = SlayerTimeline.REVEAL;
        long[] beats = SlayerTimeline.BEATS;
        long last = beats[beats.length - 1];
        // ---- before the reveal: identical for every drop
        out.add(new HellionSound.Cue(0, false, Voices.gained(Voices.seraphRumble(3.6f, seed), 0.6f)));
        for (int i = 0; i < beats.length; i++) {
            out.add(new HellionSound.Cue(beats[i], false, Voices.labTorch(seed + i)));
            out.add(new HellionSound.Cue(beats[i] + 60, false, Voices.labKnock(seed + 10 + i)));
        }
        out.add(new HellionSound.Cue(last + 120, false, Voices.thawBuildUp((R - last - 120) / 1000f)));
        out.add(new HellionSound.Cue(last, false, Voices.heartRumble((R - last) / 1000f, seed)));
        // ---- the reveal
        if (!tl.drop().win()) {
            out.add(new HellionSound.Cue(R, true, Voices.stingCreak(0.5f, 180f, 120f, seed)));
            out.add(new HellionSound.Cue(R + 650, false, Voices.labSlam()));
            out.add(new HellionSound.Cue(R + 700, false, Voices.labEmpty()));
            return;
        }
        out.add(new HellionSound.Cue(R, true, Voices.stingCreak(0.35f, 220f, 140f, seed)));
        out.add(new HellionSound.Cue(R + 60, false, Voices.hellionOpen(seed)));
        switch (tl.ending()) {
            case SCROLL -> {
                switch (tl.drop()) {
                    case IMPLOSION -> {
                        out.add(new HellionSound.Cue(R + 250, false, Voices.seraphImplode(0.95f)));
                        out.add(new HellionSound.Cue(R + 1220, false, Voices.seraphShock(seed)));
                    }
                    case SHADOW_WARP -> {
                        for (int k = 0; k < 4; k++) out.add(new HellionSound.Cue(R + 300 + k * 330L, false, Voices.enderPop(seed + k)));
                    }
                    default -> {
                        out.add(new HellionSound.Cue(R + 300, false, Voices.chiShimmer(1.2f, seed)));
                        out.add(new HellionSound.Cue(R + 900, false, Voices.midasShine()));
                    }
                }
                out.add(new HellionSound.Cue(tl.arrive(), false, Voices.fanfare()));
            }
            case LORDS -> {
                // The fires pouring in from 0.3 s, the gold column at 1.9 s.
                out.add(new HellionSound.Cue(R + 300, false, Voices.relicWind(1.6f)));
                for (int i = 0; i < 4; i++) out.add(new HellionSound.Cue(R + 300 + i * 150L, false, Voices.hellionFire(0.8f, seed + 20 + i)));
                out.add(new HellionSound.Cue(R + 1900, false, Voices.hellionIgnite(seed)));
                out.add(new HellionSound.Cue(R + 1950, false, Voices.seraphJudgement(1.8f, seed)));
                out.add(new HellionSound.Cue(tl.arrive(), false, Voices.fanfare()));
                out.add(new HellionSound.Cue(tl.arrive() + 120, false, Voices.midasCrowned()));
            }
            case CLAYMORE -> {
                // The lid blown off at once, the smoke, the blade falling from 1.5 s into the floor at 2 s.
                out.add(new HellionSound.Cue(R, false, Voices.thawCrash(seed)));
                out.add(new HellionSound.Cue(R + 200, false, Voices.gained(Voices.dustWind(2.0f, seed), 0.8f)));
                out.add(new HellionSound.Cue(R + 1500, false, Voices.stingWhoosh(0.5f, seed)));
                out.add(new HellionSound.Cue(R + 2000, false, Voices.chopHit(2, seed)));
                out.add(new HellionSound.Cue(R + 2010, false, Voices.eruptionGroundCrack(seed)));
                out.add(new HellionSound.Cue(tl.arrive(), false, Voices.fanfare()));
                out.add(new HellionSound.Cue(tl.arrive() + 120, false, Voices.midasCrowned()));
            }
            case CRIMSON -> {
                // A fire turning red every 0.3 s, the floor cracking from 1.2 s, the rays at 1.6 s, the dye at 3.2 s.
                for (int i = 0; i < 4; i++) out.add(new HellionSound.Cue(R + 300 + i * 300L, false, Voices.hellionIgnite(seed + i)));
                out.add(new HellionSound.Cue(R + 1200, false, Voices.eruptionGroundCrack(seed)));
                out.add(new HellionSound.Cue(R + 1600, false, Voices.hellionSupernova(seed)));
                out.add(new HellionSound.Cue(R + 3200, false, Voices.labRising(1.7f)));
                out.add(new HellionSound.Cue(tl.arrive(), false, Voices.fanfare()));
                out.add(new HellionSound.Cue(tl.arrive() + 120, false, Voices.midasCrowned()));
            }
            default -> out.add(new HellionSound.Cue(tl.arrive(), false, Voices.labArrive()));
        }
    }

    /** A special ending's own cues, between the reveal and the drop's arrival. */
    static void ending(List<HellionSound.Cue> out, SlayerTimeline tl) {
        // Filled in with the endings themselves (SlayerEndingSound).
        SlayerEndingSound.add(out, tl);
    }
}
