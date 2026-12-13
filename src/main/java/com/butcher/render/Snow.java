package com.butcher.render;

import com.butcher.Seasonal;

/**
 * Christmas snow ({@link Seasonal#christmas()}): pixel flakes falling behind a cutscene, drawn just after its dim and
 * before anything else, so the scene stands in front of it. Pure - a fill callback, a clock and a size - so every scene
 * draws it the same way in game and in the offline tools.
 *
 * <p>Three depths: far flakes small, faint and slow; near ones bigger, brighter and quicker, a few of them a plus. All
 * drift a little with the wind and sway as they fall. Where a flake is depends only on the clock passed in and the
 * screen, never on the run's outcome or seed, so the honesty checks still hold; a scene whose time stops passes its
 * stopped clock and the snow hangs in the air with everything else.
 */
public final class Snow {
    private Snow() {}

    /** Where the squares go: a canvas, a {@link PixelLayer}, the menu's own fill. */
    public interface Fill {
        void fill(float x, float y, float w, float h, int argb);
    }

    /** A cell of snow for a screen {@code h} GUI pixels high: 2 at 360. */
    public static int unitFor(int h) {
        return Math.max(1, Math.round(h / 180f));
    }

    /** Falling speed (cells a second), sway (cells) and strength of the far, middle and near flakes. */
    private static final float[] SPEED = {6f, 10f, 16f}, SWAY = {1f, 1.5f, 2.5f}, ALPHA = {0.35f, 0.6f, 0.9f};
    private static final int[] COLOUR = {0xB8C8E0, 0xDCE6F5, 0xFFFFFF};
    /** The wind, cells a second, to the right. */
    private static final float DRIFT = 1.5f;

    /** Over a whole {@code w x h} screen, at {@code alpha} (the cutscene's own fade). */
    public static void screen(Fill f, int w, int h, float unit, long t, float alpha) {
        if (!Seasonal.christmas()) return;
        draw(f, 0f, 0f, w, h, unit, t, alpha, 400, 24, 320, false);
    }

    /** A flurry in a box - a pop-up's, which has no background of its own - thinning out to its edges. */
    public static void around(Fill f, float x0, float y0, float w, float h, float unit, long t, float alpha) {
        if (!Seasonal.christmas()) return;
        draw(f, x0, y0, w, h, unit, t, alpha, 120, 12, 80, true);
    }

    private static void draw(Fill f, float x0, float y0, float w, float h, float unit, long t, float alpha,
                             int cellsPerFlake, int min, int max, boolean soft) {
        if (alpha <= 0.02f) return;
        float u = Math.max(1f, unit);
        int gw = Math.max(1, (int) (w / u)), gh = Math.max(1, (int) (h / u));
        int n = Math.max(min, Math.min(max, gw * gh / cellsPerFlake));
        double sec = t / 1000.0;
        float spanY = gh + 8;
        for (int k = 0; k < n; k++) {
            float depth = frac(k, 1);
            int layer = depth < 0.45f ? 0 : depth < 0.8f ? 1 : 2;
            double speed = SPEED[layer] * (0.8 + 0.4 * frac(k, 2));
            double y = (frac(k, 3) * spanY + speed * sec) % spanY - 4;
            double x = frac(k, 6) * gw + DRIFT * sec * (layer + 1) / 3.0
                    + SWAY[layer] * Math.sin(sec * (0.5 + 0.7 * frac(k, 4)) + frac(k, 5) * 6.283);
            x = ((x % gw) + gw) % gw;
            int cx = (int) Math.floor(x), cy = (int) Math.floor(y);
            float a = alpha * ALPHA[layer];
            if (soft) a *= edge(cx, gw) * edge(cy, gh);
            int ai = Math.round(255 * Math.min(1f, a));
            if (ai < 4) continue;
            int argb = ai << 24 | COLOUR[layer];
            float px = x0 + cx * u, py = y0 + cy * u;
            if (layer == 2 && frac(k, 7) < 0.35f) {
                // A big flake: a plus, three squares that do not overlap.
                f.fill(px - u, py, 3 * u, u, argb);
                f.fill(px, py - u, u, u, argb);
                f.fill(px, py + u, u, u, argb);
            } else if (layer == 2) {
                f.fill(px, py, 2 * u, 2 * u, argb);
            } else {
                f.fill(px, py, u, u, argb);
            }
        }
    }

    /** 0 at a box's edge, 1 a fifth of the way in. */
    private static float edge(int c, int n) {
        float d = Math.min(c + 1, n - c) / (n * 0.22f);
        return Math.max(0f, Math.min(1f, d));
    }

    /** A fixed fraction 0..1 for flake {@code i} and salt {@code s}: the same every run. */
    private static float frac(int i, int s) {
        long h = (i * 0x9E3779B97F4A7C15L) ^ (s * 0xC2B2AE3D27D4EB4FL) ^ 0x5DEECE66DL;
        h ^= h >>> 29;
        h *= 0xBF58476D1CE4E5B9L;
        h ^= h >>> 32;
        return (h & 0xFFFFFF) / (float) 0x1000000;
    }
}
