package com.butcher.skymaxx.boa;

import java.util.Random;

/**
 * The odds, and none of them can be changed from outside this file.
 *
 * <h2>Two things that sound like they contradict each other</h2>
 *
 * <p>The chamber loads five to eight bullets at fixed odds - forty percent five, thirty six, twenty
 * seven, ten eight - and more bullets have to mean better chances. Rolled independently of the drop
 * those two cannot both be true: the drop is decided by the game before the chamber has loaded a
 * thing, so a count rolled without looking at it would tell you nothing, and eight bullets would be
 * exactly as good as five.
 *
 * <p>So the count is drawn <b>knowing what dropped</b>. A kill that dropped something draws from a
 * table that leans hard toward a full chamber, a kill that dropped nothing draws from one that leans
 * very slightly the other way, and the two are balanced against the drop rates so that across every
 * kill the chamber still loads at exactly {@link #BULLET_ODDS}. The count is then a true reading of
 * the odds rather than a decoration: about two drops in three start on seven or eight bullets, one in
 * nine starts on five, and a full chamber drops something about twelve times as often as five
 * bullets do.
 *
 * <h2>The shots</h2>
 *
 * <p>Every shot is a story told at {@link #HIT}: a chance to hit the segment in front of it, a little
 * worse the closer to the head it gets, and worse again <b>straight after a hit</b>, because the
 * snake is thrashing - which is also what the picture shows it doing. The whole run is drawn from
 * that story conditioned on the ending that really happened, one shot at a time. That is what makes
 * the shots look like shots: the misses land where a fair miss would, a run can be re-planned halfway
 * through if a late drop changes the ending, and the thrash spreads the hits out - so a full
 * chamber that goes on to hit the head almost never does it with the first five in a row.
 */
public final class BoaOdds {

    public static final int MIN_BULLETS = 5;
    public static final int MAX_BULLETS = 8;

    /** Slots in the cylinder. Eight bullets is a full chamber. */
    public static final int CHAMBERS = 8;

    /** How often the chamber loads five, six, seven and eight, across every kill. Fixed. */
    private static final double[] BULLET_ODDS = {0.40, 0.30, 0.20, 0.10};

    /**
     * How often each count loads on a kill whose item is in the fourth segment - a Condensed Lily
     * Pad or a Bobbin' Scriptures - and on one whose item is in the head.
     *
     * <p>Written down rather than derived, because what they have to do is a fact about how the run
     * should feel: most drops start on a high count, a head drop more so, and five bullets is rare
     * for either but never impossible. The table for nothing is worked out from these so the long
     * run still comes to exactly {@link #BULLET_ODDS}.
     */
    private static final double[] GIVEN_FOURTH = {0.12, 0.22, 0.32, 0.34};
    private static final double[] GIVEN_HEAD = {0.06, 0.16, 0.34, 0.44};

    /**
     * The story's chance of hitting the segment in front of it, tail first and the head last.
     *
     * <p>Worse as it goes, and <b>much</b> worse. The tail is a lazy target a shooter is expected to
     * take; the head is small, turned toward you and moving. The steepness is the whole point of the
     * table. A run that spends half its chamber flailing at the tail cannot get anywhere near the
     * fourth segment, and a five bullet run then has nothing in it worth watching - so the first two
     * segments mostly land, and what a chamber is really being spent on is the third segment and
     * everything past it. Every round still in the cylinder when the rifle gets that far is one more
     * swing at the part that can actually hand you something, which is what makes a full chamber on
     * the fourth segment the moment the whole reveal is built around.
     *
     * <p>They are still only chances, and the tail can be missed. Twice in a row, with five bullets,
     * and the snake is gone before the rifle ever gets near it.
     */
    private static final double[] HIT = {0.82, 0.72, 0.46, 0.32, 0.30};

    /**
     * The chance is multiplied by this for the shot straight after a hit.
     *
     * <p>The hit segment boils away and the rest of the snake thrashes, and a thrashing target is
     * harder to hit - so a run of hits is rarer than a run of fair coin flips, and a drop's hits come
     * spread through the chamber with misses between them. The picture makes the same promise: the
     * snake visibly thrashes after every hit.
     */
    private static final double THRASH = 0.70;

    /**
     * The drop rates the no-drop table is balanced against: a Condensed Lily Pad and a Bobbin'
     * Scriptures at one percent each, and a Shed, Snake Eyes and an Aquamarine Dye at 0.2%, 0.11% and
     * one in fifty thousand. Magic find moves them a little, and the long-run bullet odds with them by
     * a fraction of a percent; nothing else depends on them.
     */
    private static final double COMMON_RATE = 0.020;
    private static final double RARE_RATE = 0.00312;

    /** Enough shots for any chamber plus any reload a late drop could ever call for. */
    private static final int MAX_SHOTS = 24;

    /**
     * reach[target][hits][shots][thrashing]: the chance of getting to {@code target} hits from here.
     * {@code thrashing} is 1 when the last shot hit.
     */
    private static final double[][][][] REACH = new double[BoaPrize.SEGMENTS + 1][][][];

    /** spare[hits][shots][thrashing]: the chance of never hitting the head from here. */
    private static final double[][][] SPARE = new double[BoaPrize.SEGMENTS + 1][MAX_SHOTS + 1][2];

    /** Bullet counts given the ending: nothing, the fourth segment, and the head. */
    private static final double[][] GIVEN = new double[3][];

    static {
        for (int target = 1; target <= BoaPrize.SEGMENTS; target++) {
            double[][][] table = new double[target + 1][MAX_SHOTS + 1][2];
            for (int n = 0; n <= MAX_SHOTS; n++) {
                table[target][n][0] = 1.0;
                table[target][n][1] = 1.0;
                for (int h = target - 1; h >= 0; h--) {
                    for (int last = 0; last < 2; last++) {
                        double q = chance(h, last == 1);
                        table[h][n][last] = n == 0 ? 0.0
                                : q * table[h + 1][n - 1][1] + (1.0 - q) * table[h][n - 1][0];
                    }
                }
            }
            REACH[target] = table;
        }

        for (int n = 0; n <= MAX_SHOTS; n++) {
            for (int h = BoaPrize.SEGMENTS - 1; h >= 0; h--) {
                for (int last = 0; last < 2; last++) {
                    if (n == 0) {
                        SPARE[h][n][last] = 1.0;
                        continue;
                    }
                    double q = chance(h, last == 1);
                    double onHit = h + 1 >= BoaPrize.SEGMENTS ? 0.0 : SPARE[h + 1][n - 1][1];
                    SPARE[h][n][last] = q * onHit + (1.0 - q) * SPARE[h][n - 1][0];
                }
            }
        }

        GIVEN[1] = GIVEN_FOURTH.clone();
        GIVEN[2] = GIVEN_HEAD.clone();
        double[] none = new double[4];
        double total = 0.0;
        for (int i = 0; i < 4; i++) {
            double left = BULLET_ODDS[i] - COMMON_RATE * GIVEN[1][i] - RARE_RATE * GIVEN[2][i];
            none[i] = Math.max(1.0E-6, left / (1.0 - COMMON_RATE - RARE_RATE));
            total += none[i];
        }
        for (int i = 0; i < 4; i++) {
            none[i] /= total;
        }
        GIVEN[0] = none;
    }

    private BoaOdds() {
    }

    /** The story's chance of a hit at this stage, lower straight after a hit. */
    private static double chance(int stage, boolean thrashing) {
        double base = HIT[Math.max(0, Math.min(HIT.length - 1, stage))];
        return thrashing ? base * THRASH : base;
    }

    // ----------------------------------------------------------------- tables

    /** How often the chamber loads this many, across every kill. */
    public static double bulletOdds(int bullets) {
        int i = bullets - MIN_BULLETS;
        return i < 0 || i > 3 ? 0.0 : BULLET_ODDS[i];
    }

    /** How often the chamber loads this many on a kill that dropped this prize. */
    public static double bulletOdds(int bullets, BoaPrize prize) {
        int i = bullets - MIN_BULLETS;
        return i < 0 || i > 3 ? 0.0 : GIVEN[row(prize)][i];
    }

    /** The story's chance of hitting the segment at this stage, 0 the tail and 4 the head. */
    public static double hitChance(int stage, boolean thrashing) {
        return chance(stage, thrashing);
    }

    /** The chance of getting from {@code hits} to {@code target} within {@code shots}. */
    public static double reach(int target, int hits, int shots, boolean thrashing) {
        if (hits >= target) {
            return 1.0;
        }
        if (shots <= 0) {
            return 0.0;
        }
        return REACH[target][hits][Math.min(MAX_SHOTS, shots)][thrashing ? 1 : 0];
    }

    /** The chance of never hitting the head in {@code shots}, starting from {@code hits}. */
    public static double spare(int hits, int shots, boolean thrashing) {
        if (hits >= BoaPrize.SEGMENTS) {
            return 0.0;
        }
        if (shots <= 0) {
            return 1.0;
        }
        return SPARE[hits][Math.min(MAX_SHOTS, shots)][thrashing ? 1 : 0];
    }

    private static int row(BoaPrize prize) {
        if (prize == null || !prize.dropped()) {
            return 0;
        }
        return prize.inHead() ? 2 : 1;
    }

    // ------------------------------------------------------------------ draws

    /** How many bullets the chamber loads, given what really dropped. */
    public static int rollBullets(Random rng, BoaPrize prize) {
        double[] odds = GIVEN[row(prize)];
        double roll = rng.nextDouble();
        for (int i = 0; i < 3; i++) {
            roll -= odds[i];
            if (roll < 0.0) {
                return MIN_BULLETS + i;
            }
        }
        return MAX_BULLETS;
    }

    /**
     * The chance the next shot hits, given what this run has to end on.
     *
     * <p>The story's chance, reweighted by how the rest of the run would have to go for the ending to
     * still happen. Drawing every shot this way is drawing the whole run from the story conditioned
     * on its ending, one shot at a time - so a run can be re-planned halfway through if a late drop
     * line changes the ending, and every shot is still honest to the story.
     *
     * @param target    0 when nothing dropped, otherwise how many segments the prize shoots off
     * @param shots     shots left, this one included
     * @param thrashing true when the last shot hit
     */
    public static double nextHit(int target, int hits, int shots, boolean thrashing) {
        if (shots <= 0) {
            return 0.0;
        }
        double q = chance(hits, thrashing);
        if (target <= 0) {
            if (hits >= BoaPrize.SEGMENTS - 1) {
                return 0.0;
            }
            double now = spare(hits, shots, thrashing);
            return now <= 0.0 ? 0.0 : q * spare(hits + 1, shots - 1, true) / now;
        }
        if (hits >= target) {
            return 0.0;
        }
        double now = reach(target, hits, shots, thrashing);
        if (now <= 0.0) {
            // Unreachable, which the run avoids by reloading first. Hit rather than make it worse.
            return 1.0;
        }
        return q * reach(target, hits + 1, shots - 1, true) / now;
    }
}
