package com.butcher.render;

import com.butcher.render.art.ChopArt;

import static com.butcher.anim.SlayerTimeline.backOut;
import static com.butcher.anim.SlayerTimeline.clamp01;
import static com.butcher.anim.SlayerTimeline.ease;
import static com.butcher.render.SlayerFx.U;
import static com.butcher.render.SlayerFx.a;
import static com.butcher.render.SlayerFx.cells;
import static com.butcher.render.SlayerFx.g;
import static com.butcher.render.SlayerFx.rnd;
import static com.butcher.render.SlayerFx.square;

/**
 * The polish pass's kit (the user, 2026-11-13), for Necron's Chest, The Hunt and The Totem: light that pools on what it
 * falls on, shadows where things stand, a soft vignette, a beam with a core and a halo, particles with trails, and a
 * reveal that stands off the set behind it. Only the look: nothing here knows a timeline's clock but what it is handed,
 * and nothing before a reveal is handed the drop.
 *
 * <p>No new art: the soft parts are the mod's one small glow texture ({@link ChopArt#TEX_GLOW}, 40 texels, eight
 * steps), laid on the floor or a wall as a quad, or stretched as a sprite; the rest is cells on the scene's grid, which
 * the game batches into a layer ({@link BatchCanvas}), so the pass costs a few dozen draws a frame, not thousands.
 */
final class Polish {
    private Polish() {}

    static final String GLOW = ChopArt.TEX_GLOW;
    private static final int[] WHOLE = {0, 0, 40, 40};
    /** The lower half of the glow, its middle: brightest at the middle of its top edge, falling away down and out. */
    private static final int[] DOWN = {8, 20, 24, 20};

    // ================================================================== light and shadow on the set

    /**
     * The air behind a set: one wide glow of {@code rgb} over the dim, brightest behind the middle of the scene, so the
     * dark is deeper at the edges than behind the set and the set is not on a flat field (as Diana's has had).
     */
    static void backdrop(ChopScene.Canvas c, int w, int h, int rgb, float alpha) {
        c.sprite(GLOW, w / 2f, h * 0.5f, w * 1.35f, h * 1.55f, 0f, a(alpha) | (rgb & 0xFFFFFF));
    }

    /** Light lying on the plane at {@code y}: an ellipse {@code rx} by {@code rz} round (x, z), brightest in the middle. */
    static void pool(ChopScene.Canvas c, float x, float y, float z, float rx, float rz, int rgb, float alpha) {
        int argb = ChopScene.alpha(clamp01(alpha)) | (rgb & 0xFFFFFF);
        if ((argb >>> 24) < 4) return;
        ChopScene.worldQuad(GLOW, WHOLE, x - rx, y, z - rz, 2f * rx, 0f, 0f, 0f, 0f, 2f * rz, argb, c);
    }

    /** A shadow lying on the plane at {@code y}: where something stands, or under a whole set. */
    static void shadow(ChopScene.Canvas c, float x, float y, float z, float rx, float rz, float alpha) {
        pool(c, x, y, z, rx, rz, 0x030208, alpha);
    }

    /**
     * Light running down a wall from the middle of its top edge: (ox, oy, oz) its top corner, u along the top, v down
     * the wall as far as the light reaches.
     */
    static void wash(ChopScene.Canvas c, float ox, float oy, float oz, float ux, float uy, float uz, float vx, float vy, float vz, int rgb,
                     float alpha) {
        int argb = ChopScene.alpha(clamp01(alpha)) | (rgb & 0xFFFFFF);
        if ((argb >>> 24) < 4) return;
        ChopScene.worldQuad(GLOW, DOWN, ox, oy, oz, ux, uy, uz, vx, vy, vz, argb, c);
    }

    /**
     * Rim lights on every outlined box drawn while this is set ({@link SlayerScene#inked}, The Hunt's models): each
     * {@link #rim} is the box's own shape in a colour, shifted a few pixels and drawn between its outline and itself,
     * so a sliver of light shows along its edges on that side. Null for none; set round what it lights, and unset.
     */
    static float[][] rims;
    private static final int[] WHITE_RECT = {0, 0, 4, 4};

    /** A rim light: shifted (dx, dy) pixels, {@code rgb}, as strong as {@code alpha}. */
    static float[] rim(float dx, float dy, int rgb, float alpha) {
        return new float[]{dx, dy, Float.intBitsToFloat(rgb & 0xFFFFFF), alpha};
    }

    /** The rim pass of one box, given as {@link ChopScene#boxAxes} takes it. */
    static void rimAxes(ChopScene.Canvas c, float cx, float cy, float cz, float[] X, float[] Y, float[] Z, float hx, float hy, float hz,
                        int[][] rects, float alpha) {
        if (rims == null || alpha <= 0.02f) return;
        // Flat colour: the scene's lights would draw it towards theirs, and it is a light itself.
        int lights = ChopScene.lightCount;
        ChopScene.lightCount = 0;
        float sx = ChopScene.sx0, sy = ChopScene.sy0;
        int[][] white = new int[6][];
        for (int f = 0; f < 6; f++) white[f] = rects[f] == null ? null : WHITE_RECT;
        String[] tex = SlayerScene.six(SlayerScene.WHITE);
        for (float[] rim : rims) {
            if (rim[3] * alpha <= 0.02f) continue;
            int rgb = Float.floatToRawIntBits(rim[2]);
            ChopScene.sx0 = sx + rim[0];
            ChopScene.sy0 = sy + rim[1];
            ChopScene.boxAxes(cx, cy, cz, X, Y, Z, hx, hy, hz, tex, white, (rgb >> 16 & 255) / 255f, (rgb >> 8 & 255) / 255f, (rgb & 255) / 255f,
                    0.2f, rim[3] * alpha, c);
        }
        ChopScene.sx0 = sx;
        ChopScene.sy0 = sy;
        ChopScene.lightCount = lights;
    }

    /** The rim pass of one box, given as {@link ChopScene#box} takes it (angles about X, Y, Z). */
    static void rimBox(ChopScene.Canvas c, float x, float y, float z, float ax, float ay, float az, float hx, float hy, float hz, int[][] rects,
                       float alpha) {
        if (rims == null || alpha <= 0.02f) return;
        float ca = (float) Math.cos(ax), sa = (float) Math.sin(ax);
        float cb = (float) Math.cos(ay), sb = (float) Math.sin(ay);
        float cc = (float) Math.cos(az), sc = (float) Math.sin(az);
        float[] X = {cb * cc, cb * sc, -sb};
        float[] Y = {sa * sb * cc - ca * sc, sa * sb * sc + ca * cc, sa * cb};
        float[] Z = {ca * sb * cc + sa * sc, ca * sb * sc - sa * cc, ca * cb};
        rimAxes(c, x, y, z, X, Y, Z, hx, hy, hz, rects, alpha);
    }

    /**
     * A soft vignette: the screen darkening towards its edges and most in its corners, in twelve steps of cells drawn as
     * runs two rows tall (some hundreds of fills, all on the grid). In place of the six hard bands round the edge.
     */
    static void vignette(ChopScene.Canvas c, int w, int h, int rgb, float strength) {
        vignette(c, w, h, rgb, strength, 0.58f, 0.72f);
    }

    /**
     * The same, starting {@code from} of the way out (1 is the middle of the top edge) and full {@code range} further:
     * a colour over the edges only - a scene's mood (a laugh's red, a waking mask's gold) - wants to start well out,
     * or it lies over the whole set like fog.
     */
    static void vignette(ChopScene.Canvas c, int w, int h, int rgb, float strength, float from, float range) {
        if (strength < 0.01f) return;
        int gw = (int) Math.ceil(w / U), gh = (int) Math.ceil(h / U);
        int levels = 12;
        rgb &= 0xFFFFFF;
        // Two rows of cells at a time: it is too soft for a row to show, and it halves what it costs.
        for (int gy = 0; gy < gh; gy += 2) {
            int tall = Math.min(2, gh - gy);
            float ny = ((gy + 0.5f * tall) / gh - 0.5f) * 2f;
            int run = 0, runLevel = 0;
            for (int gx = 0; gx <= gw; gx++) {
                int level = 0;
                if (gx < gw) {
                    float nx = ((gx + 0.5f) / gw - 0.5f) * 2f;
                    float d = (float) Math.sqrt(nx * nx * 0.8f + ny * ny);
                    float k = clamp01((d - from) / range);
                    level = Math.round(k * k * (3f - 2f * k) * levels);
                }
                if (level != runLevel || gx == gw) {
                    if (runLevel > 0) cells(c, run, gy, gx - run, tall, a(strength * runLevel / levels) | rgb);
                    run = gx;
                    runLevel = level;
                }
            }
        }
    }

    // ================================================================== beams, streams, bursts

    /**
     * A column of light up out of (x, y): a soft halo (the glow, stretched), a bloom at its foot, a bright core of cells
     * with a white heart that breathes, and dust drifting up through it.
     */
    static void beam(ChopScene.Canvas c, float x, float y, float height, float width, long t, int rgb, float alpha, long seed) {
        if (alpha <= 0.01f) return;
        int hot = ChopScene.mix(rgb, 0xFFFFFF, 0.6f);
        float soft = ChopScene.calm ? 0.6f : 1f;
        c.sprite(GLOW, x, y - height * 0.46f, width * 6f, height * 1.3f, 0f, a(0.42f * alpha * soft) | rgb);
        c.sprite(GLOW, x, y - height * 0.4f, width * 2.6f, height * 1.1f, 0f, a(0.5f * alpha * soft) | hot);
        c.sprite(GLOW, x, y, width * 6.5f, width * 3.4f, 0f, a(0.6f * alpha * soft) | hot);
        int gx = g(x), gTop = g(y - height), gBot = g(y);
        int half = Math.max(0, Math.round(width / U * 0.22f));
        for (int gy = gTop; gy <= gBot; gy++) {
            float up = (gBot - gy) / (float) Math.max(1, gBot - gTop);
            float fall = (float) Math.sqrt(1f - up);
            // A brighter stretch travelling up it, and the whole of it swaying a cell.
            float pulse = 0.5f + 0.5f * (float) Math.sin(gy * 0.33 + t / 120.0);
            int wob = Math.round((float) Math.sin(t / 340.0 + gy * 0.11) * 0.6f);
            cells(c, gx - half - 1 + wob, gy, 2 * half + 3, 1, a(alpha * 0.34f * fall) | rgb);
            cells(c, gx - half + wob, gy, 2 * half + 1, 1, a(alpha * (0.55f + 0.3f * pulse) * fall) | hot);
            if (half > 0) cells(c, gx + wob, gy, 1, 1, a(alpha * (0.7f + 0.3f * pulse) * fall) | 0xFFFFFF);
        }
        for (int k = 0; k < 28; k++) {
            float life = 1700f + 1700f * rnd(seed, k, 201);
            float ph = ((t + rnd(seed, k, 202) * life) % life) / life;
            float side = (rnd(seed, k, 203) - 0.5f) * 2f;
            float px = x + side * width * 2.1f + (float) Math.sin(t / 700.0 + k * 1.7) * width * 0.4f;
            float py = y - ph * height * (0.5f + 0.5f * rnd(seed, k, 204));
            float al = alpha * (float) Math.sin(Math.PI * ph) * (1f - 0.55f * Math.abs(side));
            square(c, px, py, rnd(seed, k, 205) < 0.22f ? 2 : 1, a(al) | (k % 3 == 0 ? 0xFFFFFF : hot));
        }
    }

    /**
     * A stream of sparks from (x0, y0) into (x1, y1) along an arc: each its own size and pace, slow off the start and
     * quick into the end, bunching in as it arrives, a trail behind it that lengthens as it speeds up. {@code d} is how
     * long it has been pouring; {@code lap} how long one takes.
     */
    static void stream(ChopScene.Canvas c, float x0, float y0, float x1, float y1, float arc, long d, float lap, int n, int rgb, float alpha,
                       long seed) {
        if (d < 0 || alpha <= 0.01f) return;
        int hot = ChopScene.mix(rgb, 0xFFFFFF, 0.7f), warm = ChopScene.mix(rgb, 0xFFFFFF, 0.25f), deep = ChopScene.mix(rgb, 0x000000, 0.3f);
        float dx = x1 - x0, dy = y1 - y0, len = (float) Math.hypot(dx, dy);
        if (len < 1f) return;
        float nx = -dy / len, ny = dx / len;
        for (int k = 0; k < n; k++) {
            float own = lap / (0.75f + 0.6f * rnd(seed, k, 211));
            float ph = (d / own + rnd(seed, k, 212)) % 1f;
            // Only those that have set off since it began.
            if (ph * own > d) continue;
            float side = (rnd(seed, k, 213) - 0.5f) * 2f;
            float pick = rnd(seed, k, 214);
            int big = pick < 0.22f ? 3 : pick < 0.6f ? 2 : 1;
            for (int s = 0; s < 5; s++) {
                float p = ph - s * 0.02f * (0.6f + 1.4f * ph);
                if (p <= 0f) break;
                float u = (float) Math.pow(p, 1.7);
                float bulge = (float) Math.sin(Math.PI * u);
                float off = side * arc * 0.34f * bulge + (float) Math.sin(u * 11f + k * 2.1f) * arc * 0.05f * (1f - u);
                float px = x0 + dx * u + nx * off, py = y0 + dy * u + ny * off - bulge * arc;
                int size = s == 0 ? big : Math.max(1, big - (s + 1) / 2);
                float al = alpha * clamp01(p / 0.07f) * (s == 0 ? 0.95f : 0.62f / s);
                square(c, px, py, size, a(al) | (s == 0 ? hot : s == 1 ? warm : s < 4 ? rgb : deep));
            }
        }
    }

    /**
     * {@link SlayerFx#burst}, livelier, on the same clock: flung out fast and slowing (not at one speed), in three
     * sizes that shrink as they die, each with a short trail, a few gone early.
     */
    static void burst(ChopScene.Canvas c, float x, float y, long since, long ms, int n, float speed, long seed, int[] cols, float alpha,
                      float gravity) {
        if (since < 0 || since > ms) return;
        float k = since / (float) ms;
        for (int i = 0; i < n; i++) {
            float life = 0.6f + 0.4f * rnd(seed, i, 4);
            if (k > life) continue;
            float kk = k / life;
            double ang = rnd(seed, i, 1) * Math.PI * 2;
            float cs = (float) Math.cos(ang), sn = (float) Math.sin(ang);
            float v = speed * (0.35f + 0.65f * rnd(seed, i, 2));
            float pick = rnd(seed, i, 3);
            int big = pick < 0.16f ? 3 : pick < 0.5f ? 2 : 1;
            int col = cols[i % cols.length];
            for (int tr = 0; tr < 3; tr++) {
                float s = (since - tr * 36f) / 1000f;
                if (s < 0f) break;
                // Drag: twice as fast off the mark, then easing out.
                float e = (1f - (float) Math.exp(-3.2f * s)) * 0.66f;
                float px = x + cs * v * e, py = y + sn * v * e * 0.7f - 0.4f * speed * e + gravity * s * s;
                int size = tr == 0 ? (kk < 0.55f ? big : Math.max(1, big - 1)) : Math.max(1, big - tr);
                float al = alpha * (1f - kk * kk) * (tr == 0 ? 1f : tr == 1 ? 0.5f : 0.24f);
                square(c, px, py, size, a(al) | (tr == 0 && i % 4 == 0 ? ChopScene.mix(col, 0xFFFFFF, 0.5f) : col));
            }
        }
    }

    /**
     * A comet along a path on screen: its head at {@code u} (0..1) of the way from (x0, y0) to (x1, y1), a tail behind
     * it thinning out to {@code tail} of the way back, sparks jumping off the head.
     */
    static void comet(ChopScene.Canvas c, float x0, float y0, float x1, float y1, float u, float tail, int rgb, float alpha, long t, long seed) {
        if (alpha <= 0.01f) return;
        int hot = ChopScene.mix(rgb, 0xFFFFFF, 0.7f);
        float len = (float) Math.hypot(x1 - x0, y1 - y0);
        int n = Math.max(4, (int) (len * tail / U));
        for (int s = n; s >= 0; s--) {
            float back = s / (float) n, p = u - back * tail;
            if (p < 0f) continue;
            float px = x0 + (x1 - x0) * p, py = y0 + (y1 - y0) * p;
            float f = 1f - back;
            square(c, px, py, back < 0.12f ? 3 : back < 0.45f ? 2 : 1, a(alpha * f * f) | (back < 0.12f ? hot : ChopScene.mix(rgb, 0x000000, 0.35f * back)));
        }
        float hx = x0 + (x1 - x0) * u, hy = y0 + (y1 - y0) * u;
        for (int s = 0; s < 5; s++) {
            float ph = ((t + rnd(seed, s, 221) * 260f) % 260f) / 260f;
            double ang = rnd(seed, s + (int) (t / 260), 222) * Math.PI * 2;
            square(c, hx + (float) Math.cos(ang) * ph * 5f * U, hy - Math.abs((float) Math.sin(ang)) * ph * 5f * U, 1, a(alpha * (1f - ph)) | hot);
        }
    }

    // ================================================================== the reveal

    /** What a reveal needs of its timeline and its screen - the slayers' and the Totem's timelines are not one class. */
    static final class Reveal {
        long t, arrive, countStart, countMs, price, seed;
        float rise, intensity, fadeOut, bannerAlpha, nameAlpha, lineAlpha;
        int letters, nameColour, bannerColour;
        /** How dark the soft dark behind the drop is: less where the set behind it is part of the picture (the split head). */
        float backing = 0.78f;
        /**
         * The ending already showed the drop, solid, where the showcase takes it from (Necron's scrolls, the Handle, the
         * dye): the showcase carries it on at full strength instead of fading it in, so it never blinks out and back.
         */
        boolean handed;
        /** The drop's size in the showcase, times this (the Hunt's plain drop stands bigger). */
        float sizeK = 1f;
        /** What the screen says: the odds and the count, the chat's word for it, where the price is from. Never fixed here. */
        String line, banner, priceSource;
    }

    /**
     * Rays of cells round (x, y): {@code n} of them from {@code r0} out to {@code reach}, {@code thick} cells at the
     * root thinning to one, fading smoothly out, every other one shorter; turning {@code turn} radians.
     */
    static void rays(ChopScene.Canvas c, float x, float y, float turn, float alpha, int colA, int colB, int n, float r0, float reach, int thick) {
        if (alpha <= 0.01f) return;
        for (int i = 0; i < n; i++) {
            float ang = turn + i * (float) Math.PI * 2f / n;
            float cs = (float) Math.cos(ang), sn = (float) Math.sin(ang);
            float len = reach * (i % 2 == 0 ? 1f : 0.68f);
            for (float r = r0; r < len; r += U * 1.25f) {
                float fall = 1f - (r - r0) / (len - r0);
                int size = fall > 0.7f ? thick : fall > 0.35f ? Math.max(1, thick - 1) : 1;
                square(c, x + cs * r, y + sn * r * 0.82f, size, a(alpha * fall * fall) | (i % 2 == 0 ? colA : colB));
            }
        }
    }

    /**
     * The drop up in the middle, as {@link SlayerScene#showcase} shows one, on the same clock and with the same words
     * (the banner, the name as it types, the odds and the count, the price counting up, its source - all the screen's),
     * dressed: a soft dark behind it so it stands off the set, two layers of rays turning against each other over soft
     * shafts, a tight halo that outlines the item, the item a quarter larger, and one feathered band behind the words
     * in place of a plate a line.
     */
    static void showcase(ChopScene.Canvas c, Reveal r, float fromX, float fromY, int w, int h, int rgb) {
        float rise = r.rise;
        if (rise <= 0f) return;
        long t = r.t;
        float x = fromX + (w / 2f - fromX) * rise;
        float y = fromY + (h * 0.4f - fromY) * rise;
        float in = r.intensity;
        float pop = backOut(clamp01((t - r.arrive + 450) / 650f));
        float size = h * (0.215f + 0.055f * in) * (0.35f + 0.65f * pop) * r.sizeK;
        float bob = size * 0.05f * (float) Math.sin(t / 430.0) * rise;
        float yaw = 32f + 7f * (float) Math.sin(t / 900.0);
        float soft = ChopScene.calm ? 0.6f : 1f;
        long s = t - (r.arrive - 150);
        float on = s < 0 ? 0f : ease(s / 400f) * r.fadeOut;
        float ts = Math.max(1f, Math.min(1.35f, h * 0.7f / 150f));
        int pale = ChopScene.mix(rgb, 0xFFFFFF, 0.45f), hot = ChopScene.mix(rgb, 0xFFFFFF, 0.75f);
        float breathe = 1f + 0.05f * (float) Math.sin(t / 520.0);

        // ---- behind it: the dark it stands off, the light it gives
        c.sprite(GLOW, x, y + size * 0.3f, size * 6.4f, size * 5.6f, 0f, a(r.backing * Math.min(1f, rise * 1.5f) * r.fadeOut) | 0x040208);
        if (on > 0.01f) {
            // Soft shafts: the glow stretched thin, three of them crossing, turning slowly.
            for (int k = 0; k < 3; k++) {
                float rot = (float) (t / 95.0 + k * 60.0);
                c.sprite(GLOW, x, y, size * (4.4f + 0.8f * in), size * 0.5f, rot, a(0.2f * on * soft) | pale);
            }
            float reach = h * (0.3f + 0.1f * in);
            rays(c, x, y, t / 5200f, on * (0.3f + 0.15f * in), rgb, pale, 14, size * 0.62f, reach * 1.25f, 1);
            rays(c, x, y, -t / 3100f + 0.4f, on * (0.5f + 0.25f * in), pale, rgb, 8, size * 0.56f, reach * 0.8f, 2);
            if (in >= 0.55f && s < 900) {
                float k = s / 900f;
                float dd = h * (0.15f + 0.7f * ease(k));
                SlayerFx.ring(c, x, y, dd, dd * 0.8f, a((1f - k) * (1f - k) * 0.55f) | rgb);
                SlayerFx.ring(c, x, y, dd * 0.72f, dd * 0.58f, a((1f - k) * (1f - k) * 0.3f) | pale);
            }
        }
        // The halo: wide and its colour, then tight and near white - the item's outline of light.
        c.sprite(GLOW, x, y, size * (2.9f + 0.6f * in) * breathe, size * (2.9f + 0.6f * in) * breathe, 0f, a((0.4f + 0.2f * in) * rise * soft) | rgb);
        c.sprite(GLOW, x, y + bob, size * 1.75f * breathe, size * 1.75f * breathe, 0f, a(0.62f * rise * soft) | hot);
        ChopScene.showItem(c, x, y + bob, size, ChopScene.sceneAlpha * (r.handed ? 1f : Math.min(1f, rise * 2f)), yaw);

        if (on > 0.01f) {
            // Motes rising past it, drifting; glints that open into four-pointed stars.
            for (int k = 0; k < 12 + Math.round(12 * in); k++) {
                float life = 1500f + 1100f * rnd(r.seed, k, 71);
                float ph = ((s + rnd(r.seed, k, 72) * life) % life) / life;
                float mx = x + (rnd(r.seed, k, 73) - 0.5f) * h * 0.62f + (float) Math.sin(s / 600.0 + k) * h * 0.012f;
                float my = y + h * 0.26f - ph * h * 0.52f;
                square(c, mx, my, rnd(r.seed, k, 74) < 0.25f ? 2 : 1, a(on * 0.75f * (float) Math.sin(Math.PI * ph)) | (k % 3 == 0 ? 0xFFFFFF : rgb));
            }
            int stars = Math.round(4 + 7 * in);
            for (int k = 0; k < stars; k++) {
                double ang = rnd(r.seed, k, 61) * Math.PI * 2;
                float dist = size * 0.7f + h * (0.03f + (0.08f + 0.16f * in) * rnd(r.seed, k, 62));
                float period = 600f + 700f * rnd(r.seed, k, 63);
                float ph = ((s + rnd(r.seed, k, 64) * period) % period) / period;
                float al = on * (float) Math.sin(Math.PI * ph);
                if (al < 0.05f) continue;
                int gx = g(x + (float) Math.cos(ang) * dist), gy = g(y + (float) Math.sin(ang) * dist * 0.8f);
                cells(c, gx, gy, 1, 1, a(al) | 0xFFFFFF);
                if (ph > 0.25f && ph < 0.75f) {
                    int arm = ph > 0.4f && ph < 0.6f && rnd(r.seed, k, 65) < 0.5f ? 2 : 1;
                    int col = a(al * 0.8f) | (k % 3 == 0 ? 0xFFFFFF : rgb);
                    cells(c, gx - arm, gy, arm, 1, col);
                    cells(c, gx + 1, gy, arm, 1, col);
                    cells(c, gx, gy - arm, 1, arm, col);
                    cells(c, gx, gy + 1, 1, arm, col);
                }
            }
        }

        // ---- the words: the banner stamped over it; under it one band, and on it the name, the odds, the price
        float ba = r.bannerAlpha * ChopScene.sceneAlpha;
        float below = y + size * 0.66f;
        float na = r.nameAlpha * ChopScene.sceneAlpha, la = r.lineAlpha * ChopScene.sceneAlpha;
        boolean priced = r.price > 0 && t >= r.countStart;
        String coins = null;
        if (priced) {
            float k = clamp01((t - r.countStart) / (float) r.countMs);
            coins = String.format("%,d coins", Math.round(r.price * (1f - (1f - k) * (1f - k) * (1f - k))));
        }
        boolean plates = ChopScene.plates;
        ChopScene.plates = false;
        try {
            if (r.banner != null && ba > 0.02f) {
                float k = clamp01((t - r.arrive + 150) / 260f);
                float scale = ts * (1.3f + 1.2f * (1f - ease(k)));
                float by = y - size * 0.7f - 12f * ts;
                if (k < 1f) ChopScene.glow(c, x, by, 120f * ts, r.bannerColour, 0.5f * (1f - k));
                if (k >= 1f) band(c, x, by - 8f * ts, c.textWidth("§l" + r.banner, ts * 1.3f) + 44f * ts, 16f * ts, 0.5f * Math.min(1f, ba / ChopScene.sceneAlpha));
                c.text("§l" + r.banner, x, by, scale, ChopScene.alpha(Math.min(ba, k * 2.5f)) | r.bannerColour);
            }
            float back = Math.max(r.nameAlpha, r.lineAlpha);
            if (back > 0.02f) {
                // As wide as the widest line it will hold, as tall as the lines that are up.
                float wide = c.nameWidth(1.6f * ts);
                if (r.line != null) wide = Math.max(wide, c.textWidth(r.line, ts));
                if (r.price > 0) wide = Math.max(wide, c.textWidth(String.format("%,d coins", r.price), 1.25f * ts));
                float tall = (r.lineAlpha > 0.02f ? (r.price > 0 ? (r.priceSource != null ? 58f : 48f) : 34f) : 20f) * ts;
                band(c, x, below - 3f * ts, wide + 64f * ts, tall, 0.62f * back);
            }
            if (na > 0.02f) c.name(x, below + 8f * ts, 1.6f * ts, ChopScene.alpha(na) | r.nameColour, r.letters);
            if (la > 0.02f) {
                if (r.line != null) c.text(r.line, x, below + 22f * ts, ts, ChopScene.alpha(la) | 0xC8C8C8);
                if (coins != null) {
                    c.text(coins, x, below + 35f * ts, 1.25f * ts, ChopScene.alpha(la) | 0xFFD84A);
                    if (r.priceSource != null) c.text(r.priceSource, x, below + 46f * ts, 0.75f * ts, ChopScene.alpha(la * 0.7f) | 0x9A9A9A);
                }
            }
        } finally {
            ChopScene.plates = plates;
        }
    }

    /**
     * A dark band behind words: {@code w} wide round {@code cx}, {@code tall} down from {@code top}, full in its middle
     * and feathering out to nothing over the last third of each side, its top and bottom rows softened. Cells.
     */
    static void band(ChopScene.Canvas c, float cx, float top, float w, float tall, float alpha) {
        if (alpha <= 0.02f) return;
        int g0 = g(cx - w / 2f), g1 = g(cx + w / 2f), gy0 = g(top), gy1 = Math.max(gy0 + 3, g(top + tall));
        int steps = 9, wing = Math.max(steps, (g1 - g0) / 3), per = Math.max(1, wing / steps);
        int rgb = 0x06040A;
        for (int gy = gy0; gy < gy1; gy++) {
            int edge = Math.min(gy - gy0, gy1 - 1 - gy);
            float row = edge == 0 ? 0.3f : edge == 1 ? 0.62f : edge == 2 ? 0.86f : 1f;
            cells(c, g0 + steps * per, gy, Math.max(0, g1 - g0 - 2 * steps * per), 1, a(alpha * row) | rgb);
            for (int s = 0; s < steps; s++) {
                float k = (s + 1f) / (steps + 1f);
                int col = a(alpha * row * k * k) | rgb;
                cells(c, g0 + s * per, gy, per, 1, col);
                cells(c, g1 - (s + 1) * per, gy, per, 1, col);
            }
        }
    }
}
