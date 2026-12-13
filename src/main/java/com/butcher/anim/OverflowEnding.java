package com.butcher.anim;

import static com.butcher.anim.ChopTimeline.*;

/**
 * Looting VII's ending, "Overflow" - pure, like the rest of {@link ChopTimeline}. The user's pick (2026-12-02): the Sphinx
 * has dropped the book since November's update (1 in 200), and Looting means more loot, so the split head spills the
 * Sphinx's own drops - Ancient Claws, Enchanted Ancient Claws, Enchanted Gold - and the pile doubles on every beat while
 * a numeral climbs I, II, III... then stalls with a crack, because III is as high as Looting goes in the vanilla game,
 * then IV, V, VI, each faster. VII, and the board snaps under the weight: the pile falls away and the book rises out of
 * the gold. One climb, one hit.
 *
 * <pre>
 *  SPLIT          the Sphinx's head falls open; Egyptian blue light pours out of the split
 *  BEATS[0..2]    I, II, III: a burst of loot each, double the last
 *  CRACK          the stall: III trembles, the board cracks
 *  BEATS[3..6]    IV, V, VI, VII: faster each time, the pile spilling over the board's edges
 *  SNAP           the board snaps under the weight; the pile falls away with it
 *  BOOK .. ARRIVE the book rises out of where the pile was
 * </pre>
 *
 * Nothing here runs before the split, so ChopTest's rule holds.
 */
public final class OverflowEnding {

    public static final long[] BEATS = {SPLIT + 500, SPLIT + 900, SPLIT + 1250, SPLIT + 2050, SPLIT + 2330, SPLIT + 2560,
            SPLIT + 2760};
    public static final long CRACK = SPLIT + 1650, SNAP = SPLIT + 3300, BOOK = SNAP + 150, ARRIVE = SNAP + 800,
            END = ARRIVE + 5200;
    /** How many pieces each beat throws: the pile doubles. */
    public static final int[] COUNTS = {1, 2, 4, 8, 16, 32, 64};
    public static final int PIECES = 127;
    /** A piece's flight from the split to the pile, and the most a beat's pieces are spread over. */
    public static final long FLIGHT = 430, SPREAD = 230, LAST_FLIGHT = 300, LAST_SPREAD = 130;
    /** Where the pieces leave the split, and where the book rests. */
    public static final float MOUTH_Y = 2f, ITEM_Y = 12f;
    /** The three kinds of piece: the Sphinx's real drops. */
    public static final int CLAW = 0, ENCHANTED_CLAW = 1, GOLD = 2;
    /** The numerals, I to VII. */
    public static final String[] NUMERALS = {"I", "II", "III", "IV", "V", "VI", "VII"};

    private final ChopTimeline tl;

    OverflowEnding(ChopTimeline tl) {
        this.tl = tl;
    }

    // ------------------------------------------------------------------ the beats

    /** Which beat piece {@code i} is thrown on. */
    public static int beat(int i) {
        int first = 0;
        for (int b = 0; b < COUNTS.length; b++) {
            if (i < first + COUNTS[b]) return b;
            first += COUNTS[b];
        }
        return COUNTS.length - 1;
    }

    private static int first(int b) {
        int n = 0;
        for (int k = 0; k < b; k++) n += COUNTS[k];
        return n;
    }

    /** When piece {@code i} leaves the split, and when it lands. VII's 64 go out faster, so all are down before the snap. */
    public static long launch(int i) {
        int b = beat(i);
        long spread = b == BEATS.length - 1 ? LAST_SPREAD : Math.min(SPREAD, Math.round((BEATS[b + 1] - BEATS[b]) * 0.7));
        return BEATS[b] + (COUNTS[b] <= 1 ? 0 : (i - first(b)) * spread / (COUNTS[b] - 1));
    }

    public static long flight(int i) {
        return beat(i) == BEATS.length - 1 ? LAST_FLIGHT : FLIGHT;
    }

    public static long land(int i) {
        return launch(i) + flight(i);
    }

    /** The numeral showing: 0 for I .. 6 for VII, -1 before the first. */
    public int numeral(long t) {
        int n = -1;
        for (int b = 0; b < BEATS.length; b++) if (t >= BEATS[b]) n = b;
        return n;
    }

    /** The newest numeral stamping in: its scale, 1 at rest. */
    public float stamp(long t) {
        int n = numeral(t);
        if (n < 0) return 1f;
        float u = (t - BEATS[n]) / 140f;
        return u >= 1f ? 1f : 1f + 0.7f * (1f - easeOutBack(u));
    }

    /** III's tremble through the stall, 0..1: it shakes, harder to the crack, and the crack makes it jump. */
    public float tremble(long t) {
        if (t < BEATS[2] + 120 || t >= BEATS[3]) return 0f;
        float rise = ease((t - BEATS[2] - 120) / (float) (CRACK - BEATS[2] - 120));
        float kick = t >= CRACK ? 1.6f * (float) Math.exp(-(t - CRACK) / 120.0) : 0f;
        return Math.min(1.6f, 0.35f + 0.65f * rise + kick);
    }

    /** The numerals going as the board snaps, 1 .. 0. */
    public float numeralAlpha(long t) {
        return ease((t - BEATS[0] + 80) / 120f) * (1f - ease((t - SNAP) / 260f));
    }

    // ------------------------------------------------------------------ the pile

    /** Which of the Sphinx's drops piece {@code i} is. */
    public int kind(int i) {
        float f = frac(i, 3);
        return f < 0.25f ? CLAW : f < 0.4f ? ENCHANTED_CLAW : GOLD;
    }

    /** Whether the piece glints, as an enchanted item does. */
    public boolean glints(int i) {
        return kind(i) != CLAW;
    }

    /** Where piece {@code i} comes to rest on the pile, {x, y, z}, and whether that is on the board (else it falls off). */
    private float[] spot(int i) {
        double a = i * 2.39996 + frac(i, 5) * 0.6;
        float r = (1.2f + 10.5f * (float) Math.sqrt((i + 1) / (float) PIECES)) * (0.55f + 0.45f * frac(i, 7));
        float x = (float) Math.cos(a) * r, z = (float) Math.sin(a) * r * 0.85f;
        boolean on = Math.abs(x) < BLOCK_W - 0.5f && Math.abs(z) < BLOCK_D - 0.5f;
        // A cone that grows as the pieces land: what lands later lands higher, near the middle.
        float n = i / (float) PIECES;
        float reach = 2.5f + 9.5f * (float) Math.sqrt(n), top = 0.8f + 9f * (float) Math.pow(n, 0.7);
        float y = on ? 0.4f + top * Math.max(0f, 1f - r / reach) : 0.3f;
        return new float[]{x, y, z, on ? 1f : 0f};
    }

    /** The pile's height over the middle at {@code t}, texels: what the camera and the book keep clear of. */
    public float top(long t) {
        int landed = 0;
        for (int i = 0; i < PIECES && land(i) <= t; i++) landed = i + 1;
        return 0.8f + 9f * (float) Math.pow(landed / (float) PIECES, 0.7);
    }

    /**
     * Piece {@code i} now: {x, y, z, spin (degrees, in the screen's plane), turn (-1..1 - its width, as a coin turning),
     * alpha}, or null. Out of the split in an arc to its place on the pile, landing with a little bounce - or, past the
     * board's edge, falling off it. When the board snaps, everything falls away with it, scattering.
     */
    public float[] piece(int i, long t) {
        long at = launch(i), fl = flight(i), l = at + fl;
        if (t < at) return null;
        float[] s = spot(i);
        float arc = 5f + 5f * frac(i, 9);
        double ph = frac(i, 13) * 6.283;
        float spinSpeed = (frac(i, 17) - 0.5f) * 900f;
        float x, y, z, spin, turn;
        if (t < l) {
            float u = (t - at) / (float) fl;
            x = s[0] * u;
            z = s[2] * u;
            y = MOUTH_Y + (s[1] - MOUTH_Y) * u + arc * 4f * u * (1f - u);
            spin = spinSpeed * u;
            turn = (float) Math.cos(u * 9 + ph);
        } else {
            float dt = (t - l) / 1000f;
            x = s[0];
            z = s[2];
            y = s[1] + 0.5f * bump(t - l, 200);
            spin = spinSpeed;
            turn = (float) Math.cos(9 + ph);
            if (s[3] < 0.5f) {
                // Over the edge: it slides off and drops.
                double a = Math.atan2(z, x);
                x += (float) Math.cos(a) * 3f * dt;
                z += (float) Math.sin(a) * 3f * dt;
                y -= 30f * dt * dt;
                spin += 300f * dt;
                turn = (float) Math.cos(9 + ph + dt * 8);
            }
        }
        float alpha = ease((t - at) / 60f);
        if (s[3] < 0.5f && t > l) alpha *= 1f - ease(((t - l) / 1000f - 0.5f) / 0.4f);
        if (t >= SNAP) {
            // The board gives: down it goes, and the pile with it, every piece its own way.
            float d = (t - SNAP) / 1000f;
            double a = Math.atan2(z, x) + (frac(i, 19) - 0.5f);
            float out = 4f + 6f * frac(i, 23);
            x += (float) Math.cos(a) * out * d;
            z += (float) Math.sin(a) * out * d;
            y += (3f + 5f * frac(i, 29)) * d - 34f * d * d;
            spin += (frac(i, 31) - 0.5f) * 1200f * d;
            alpha *= 1f - ease((d - 0.25f) / 0.35f);
        }
        if (alpha <= 0.01f) return null;
        return new float[]{x, y, z, spin, turn, alpha};
    }

    // ------------------------------------------------------------------ the board

    /** The crack across the board: how far it has run, 0..1 - from the stall's jolt, all the way at the snap. */
    public float crack(long t) {
        if (t < CRACK) return 0f;
        return t < SNAP ? 0.45f * ease((t - CRACK) / 180f) + 0.2f * ease((t - BEATS[5]) / 300f) : 1f;
    }

    /** The board snapping and falling, with the halves on it: {how far down, how much is left}. */
    public float[] fall(long t) {
        if (t < SNAP) return new float[]{0f, 1f};
        return new float[]{-30f * easeIn((t - SNAP) / 700f), 1f - ease((t - SNAP - 150) / 450f)};
    }

    // ------------------------------------------------------------------ the book

    /** The book rising out of where the pile was: {y, size 0..1}, or null before it. */
    public float[] book(long t) {
        if (t < BOOK) return null;
        float u = ease((t - BOOK) / (float) (ARRIVE - BOOK));
        return new float[]{1f + (ITEM_Y - 1f) * u, easeOutBack((t - BOOK) / 450f)};
    }

    /** The light out of the snap where the book comes from, 0..1. */
    public float burst(long t) {
        return t < SNAP ? 0f : (float) Math.exp(-(t - SNAP) / 260.0);
    }

    // ------------------------------------------------------------------ camera and shake

    public float zoom(long t) {
        float z = 1.26f - 0.12f * ease((t - SPLIT) / 600f);
        for (int b = 0; b < BEATS.length; b++) z += 0.022f * ease((t - BEATS[b]) / 160f);
        return z - 0.12f * ease((t - SNAP) / 700f);
    }

    public float[] focus(long t) {
        float y = HEAD + 2f + 0.5f * top(t);
        y += (ITEM_Y - 1f - y) * ease((t - SNAP) / 900f);
        return new float[]{0f, y, 0f};
    }

    public float yaw(long t) {
        return -16f * ease((t - SPLIT) / 4200f) + 6f * ease((t - SNAP) / 2500f);
    }

    /** A knock on each beat, harder as the numbers climb; the crack's jolt; the snap. */
    public float shake(long t) {
        float a = 0f;
        for (int b = 0; b < BEATS.length; b++) {
            if (t >= BEATS[b] && t < BEATS[b] + 300) a = Math.max(a, (0.8f + 0.35f * b) * (float) Math.exp(-(t - BEATS[b]) / 90.0));
        }
        if (t >= CRACK && t < CRACK + 400) a = Math.max(a, 3f * (float) Math.exp(-(t - CRACK) / 110.0));
        if (t >= SNAP && t < SNAP + 600) a = Math.max(a, 6f * (float) Math.exp(-(t - SNAP) / 150.0));
        return a;
    }

    // ------------------------------------------------------------------ maths

    /** A fixed fraction 0..1 for index {@code i} and salt {@code s}: seeded by the run. */
    float frac(int i, int s) {
        long h = (i * 0x9E3779B97F4A7C15L) ^ (s * 0xC2B2AE3D27D4EB4FL) ^ (tl.seed() * 0x165667B19E3779F9L);
        h ^= h >>> 29;
        h *= 0xBF58476D1CE4E5B9L;
        h ^= h >>> 32;
        return (h & 0xFFFFFF) / (float) 0x1000000;
    }
}
