package com.butcher.anim;

import static com.butcher.anim.ChopTimeline.*;

/**
 * Chimera I's ending, "The Page Storm" - pure, like the rest of {@link ChopTimeline}. The user's pick (2026-12-02) of three
 * pitched, asking for something simple that looks good and does not get repetitive. It replaced "The Glint", which was a
 * mood rather than an event: glint spreading, glyphs drifting, no single hit. Since November's update the Inquisitor
 * drops it 1 in 40, so the storm is short, and its shape comes from the run's seed - how many pages, which way they
 * turn, how the vortex leans, which ones stray - so it is never quite the same twice.
 *
 * <pre>
 *  SPLIT          the Inquisitor's head falls open; the glint seeps over the halves and the board
 *  +120  BURST    loose enchanted pages blast out of the split, every way
 *  +450  SWIRL    a wind takes them: round the block in a vortex that tightens and climbs, faster and faster, the
 *                 pages fluttering
 *  +2000 CLAP     they snap together into one book with a clap, above the head; a few strays are thrown clear and
 *                 drift down past it
 *  +2100 ARRIVE   the book, its name and its price
 * </pre>
 *
 * Nothing here runs before the split, so ChopTest's rule holds.
 */
public final class PagesEnding {

    public static final long BURST = SPLIT + 120, SWIRL = SPLIT + 450, CLAP = SPLIT + 2000, ARRIVE = SPLIT + 2100,
            END = ARRIVE + 4200;
    /** Where the pages meet and the book appears. */
    public static final float POINT_Y = 11f;
    /** Pages in a storm: between {@link #MIN_PAGES} and this many, by the seed. */
    public static final int PAGES = 60, MIN_PAGES = 46;
    /** Pages that miss the clap and drift down past the book. */
    public static final int STRAYS = 5;
    /** A page's size, texels. */
    public static final float PAGE_W = 2.8f, PAGE_H = 3.6f;
    /** How long the rush into the point takes, at the end of the swirl. */
    public static final long RUSH = 170;

    private final ChopTimeline tl;
    private final int count;
    private final float tilt, dir;

    PagesEnding(ChopTimeline tl) {
        this.tl = tl;
        this.count = MIN_PAGES + Math.min(PAGES - MIN_PAGES, (int) (frac(1, 3) * (PAGES - MIN_PAGES + 1)));
        this.tilt = (frac(2, 5) - 0.5f) * 0.7f;
        this.dir = tl.side();
    }

    /** How many pages this run's storm has. */
    public int count() {
        return count;
    }

    // ------------------------------------------------------------------ the glint on the halves and the board

    /** How strongly a surface at (x, y, z) glints: out from the split, drained as the pages are pulled in. */
    public float glint(float x, float y, float z, long t) {
        if (t < SPLIT) return 0f;
        float d = (float) Math.sqrt(x * x + y * y + z * z);
        float on = ease((t - SPLIT - 60 - d * 60f) / 260f);
        float pulse = 0.85f + 0.15f * (float) Math.sin(t / 140.0 - d * 0.6);
        return 0.7f * on * pulse * drain(t);
    }

    /** Where the glint texture is scrolled to, texels: it slides diagonally, as the game's does. */
    public static int[] scroll(long t) {
        return new int[]{(int) ((t / 14) % 96), (int) ((t / 22) % 96)};
    }

    /** The glint left in the world, 1 .. 0: pulled out with the pages. */
    public float drain(long t) {
        return 1f - ease((t - (CLAP - 500)) / 500f);
    }

    // ------------------------------------------------------------------ the pages

    /**
     * Page {@code k}: {x, y, z, yaw, pitch, roll, alpha, shimmer} - the page's middle, its turn (radians), how much of it
     * shows, and how hard the glint flashes on it - or null. Blasted out of the split, caught by the wind into a vortex
     * round the block that tightens and climbs ever faster, rushed into the point at the clap. A stray is thrown clear
     * there instead and drifts down, rocking like a leaf.
     */
    public float[] page(int k, long t) {
        if (k >= count) return null;
        long born = BURST + (long) (frac(k, 11) * 170);
        if (t < born) return null;
        boolean stray = k >= count - STRAYS;
        if (!stray && t >= CLAP) return null;
        if (stray && t >= CLAP) return strayed(k, t);
        float[] p = flight(k, t, born);
        return new float[]{p[0], p[1], p[2], p[3], p[4], p[5], ease((t - born) / 110f), p[6]};
    }

    /** Where page {@code k} is in the burst and the vortex: {x, y, z, yaw, pitch, roll, shimmer}. */
    private float[] flight(int k, long t, long born) {
        float sec = (t - born) / 1000f;
        // The burst: flung out of the split, slowing in the air, arcing.
        double a0 = frac(k, 13) * Math.PI * 2;
        float v = 8f + 9f * frac(k, 17), vy = 9f + 9f * frac(k, 19);
        float drag = (1f - (float) Math.exp(-3f * sec)) / 3f;
        float bx = (float) Math.cos(a0) * v * drag, bz = (float) Math.sin(a0) * v * drag;
        float by = 2f + vy * drag - 4f * sec * sec;
        // The vortex: round the block, tightening and climbing, faster and faster.
        float s = clamp((t - SWIRL) / (float) (CLAP - SWIRL));
        float w = ease((t - SWIRL) / 380f);
        float r0 = 12f + 9f * frac(k, 23);
        float rad = r0 * (1f - 0.78f * easeIn(s));
        float layer = (frac(k, 29) - 0.5f) * 10f;
        double ang = a0 + dir * (1.1 * Math.max(0, t - SWIRL) / 1000.0 + 7.5 * s * s + 0.4 * Math.sin(s * 6 + k));
        float ox = (float) Math.cos(ang) * rad, oz = (float) Math.sin(ang) * rad;
        float oy = 3f + layer * (1f - s) + (POINT_Y - 3f) * ease(s) + 0.8f * (float) Math.sin(t / 160.0 + k);
        // The vortex leans a little, by the seed.
        oy += oz * tilt;
        float x = bx + (ox - bx) * w, y = by + (oy - by) * w, z = bz + (oz - bz) * w;
        // The rush into the point, the last moment before the clap.
        float in = easeIn((t - (CLAP - RUSH)) / (float) RUSH);
        x *= 1f - in;
        z *= 1f - in;
        y += (POINT_Y - y) * in;
        // Fluttering: the page turns along the wind and flaps.
        float yaw = (float) ang + (float) Math.PI / 2f * dir + 0.6f * (float) Math.sin(t / 70.0 + k);
        float pitch = 0.9f * (float) Math.sin(t / 55.0 + k * 1.3);
        float roll = (frac(k, 31) - 0.5f) * 8f * sec;
        float shimmer = w * Math.max(0f, (float) Math.sin(t / 95.0 + k * 0.7)) + 0.6f * in;
        return new float[]{x, y, z, yaw, pitch, roll, shimmer};
    }

    /** A stray after the clap: thrown out from where it was, then drifting down, rocking. */
    private float[] strayed(int k, long t) {
        long born = BURST + (long) (frac(k, 11) * 170);
        // From where it is at the clap - the point, the rush has brought it there - thrown back out the way it came in.
        float[] at = flight(k, CLAP, born), was = flight(k, CLAP - RUSH, born);
        float sec = (t - CLAP) / 1000f;
        float out = 1f - (float) Math.exp(-4f * sec);
        double a = Math.atan2(was[2], was[0]);
        float x = at[0] + (float) Math.cos(a) * 6f * out + 1.6f * (float) (Math.sin(sec * 3.1 + k) - Math.sin(k));
        float z = at[2] + (float) Math.sin(a) * 6f * out;
        float y = at[1] + 3f * out - 2.6f * sec;
        float alpha = 1f - ease((t - (END - 1600)) / 900f);
        if (alpha <= 0f) return null;
        float rock = 0.7f * (float) Math.sin(sec * 3.1 + k);
        return new float[]{x, y, z, at[3] + 0.4f * sec, rock, 0.3f * rock, alpha, 0f};
    }

    /** The clap's flash, 0..1. */
    public float flash(long t) {
        return t < CLAP ? 0f : (float) Math.exp(-(t - CLAP) / 180.0);
    }

    /** How hard the storm blows: 0 before the swirl, 1 at the clap - for the wind and the screen's shake. */
    public float wind(long t) {
        return t < SWIRL || t >= CLAP ? 0f : easeIn((t - SWIRL) / (float) (CLAP - SWIRL));
    }

    // ------------------------------------------------------------------ camera

    public float zoom(long t) {
        // Pulled back to take the whole storm in, a push towards the point as it closes, out again for the book.
        return 1.26f - 0.36f * ease((t - BURST) / 700f) + 0.16f * easeIn((t - SWIRL) / (float) (CLAP - SWIRL))
                - 0.06f * ease((t - CLAP) / 600f);
    }

    public float[] focus(long t) {
        float y = HEAD + 3f + 2f * ease((t - BURST) / 900f);
        y += (POINT_Y - 1f - y) * ease((t - SWIRL) / (float) (ARRIVE - SWIRL));
        return new float[]{0f, y, 0f};
    }

    /** The camera turns against the storm, so it streams past. */
    public float yaw(long t) {
        return -10f * ease((t - SPLIT) / 900f) + 12f * ease((t - SWIRL) / (float) (CLAP - SWIRL)) - 8f * ease((t - CLAP) / 2500f);
    }

    /** A shudder through the storm, rising to the clap, and the clap itself. */
    public float shake(long t) {
        float a = 1.4f * wind(t) * (0.6f + 0.4f * (float) Math.sin(t / 37.0));
        if (t >= CLAP) a = Math.max(a, 4f * (float) Math.exp(-(t - CLAP) / 110.0));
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
