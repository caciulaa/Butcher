package com.butcher.render.art;

import java.util.Random;

/**
 * The Egg's own pixels, laid over the game's dragon egg texture texel for texel (16 x 16, the egg model's own UVs): the
 * cracks with the light in them, and the Pearlescent Dye's pearl. Pure - straight ARGB arrays, made every frame.
 *
 * Three families, so the two sides of the egg the camera sees never carry the same pattern: 0 the faces across X, 1 the
 * faces across Z, 2 the tops.
 */
public final class EggArt {
    private EggArt() {}

    public static final int N = 16;

    /** The egg's outline on a side texture: the columns it covers in each row (row 0 the top). */
    private static final int[][] SPAN = {
            {6, 9}, {5, 10}, {4, 11}, {3, 12}, {3, 12}, {2, 13}, {2, 13}, {2, 13},
            {1, 14}, {1, 14}, {1, 14}, {1, 14}, {1, 14}, {2, 13}, {2, 13}, {3, 12}};

    private static boolean inside(int family, int x, int y) {
        if (x < 0 || y < 0 || x >= N || y >= N) return false;
        if (family == 2) return x >= 1 && x <= 14 && y >= 1 && y <= 14;
        return x >= SPAN[y][0] && x <= SPAN[y][1];
    }

    /** A family's cracks, in the order they open: each a run of texels {x, y}. Fixed per seed. */
    private static int[][][] paths(long seed, int family) {
        Random r = new Random(seed * 131 + family * 977 + 5);
        int n = family == 2 ? 4 : 8;
        int[][][] out = new int[n][][];
        for (int i = 0; i < n; i++) {
            int x, y;
            if (family == 2) {
                // The tops crack out from the middle.
                x = 7 + r.nextInt(2);
                y = 7 + r.nextInt(2);
            } else {
                do {
                    x = 2 + r.nextInt(12);
                    y = 3 + r.nextInt(11);
                } while (!inside(family, x, y));
            }
            int len = family == 2 ? 5 + r.nextInt(3) : 5 + r.nextInt(5);
            int dy = r.nextBoolean() ? 1 : -1, dx = r.nextBoolean() ? 1 : -1;
            if (family == 2) {
                dx = i % 2 == 0 ? 1 : -1;
                dy = i < 2 ? 1 : -1;
            }
            java.util.List<int[]> run = new java.util.ArrayList<>();
            run.add(new int[]{x, y});
            for (int s = 0; s < len; s++) {
                // Mostly along its way, a step aside now and then: a jagged line, never a straight one.
                int roll = r.nextInt(10);
                int nx = x, ny = y;
                if (family == 2) {
                    if (roll < 5) nx += dx;
                    else ny += dy;
                } else if (roll < 6) {
                    ny += dy;
                } else if (roll < 9) {
                    nx += dx;
                    if (roll == 8) ny += dy;
                } else {
                    nx -= dx;
                }
                if (!inside(family, nx, ny)) break;
                x = nx;
                y = ny;
                run.add(new int[]{x, y});
            }
            out[i] = run.toArray(new int[0][]);
        }
        return out;
    }

    /**
     * A family's cracks at {@code cracked} 0..1 (they open one after another, each growing as the next ones start), the
     * light in them {@code rgb} at {@code glow} 0..1: a bright core a texel wide, the texels round it darkened - or lit a
     * little once the light is strong.
     */
    public static int[] cracks(float cracked, long seed, int family, int rgb, float glow) {
        int[] out = new int[N * N];
        if (cracked <= 0f) return out;
        int[][][] paths = paths(seed, family);
        boolean[] core = new boolean[N * N];
        for (int i = 0; i < paths.length; i++) {
            // Crack i starts once the shell is i/n cracked and is whole two steps on.
            float open = (cracked * paths.length - i) / 2f;
            if (open <= 0f) continue;
            int shown = Math.min(paths[i].length, Math.max(1, Math.round(paths[i].length * Math.min(1f, open))));
            for (int k = 0; k < shown; k++) core[paths[i][k][1] * N + paths[i][k][0]] = true;
        }
        glow = Math.max(0f, Math.min(1f, glow));
        int lit = mix(0x0E0A14, mix(rgb, 0xFFFFFF, 0.45f * glow), 0.2f + 0.8f * glow);
        int rim = mix(0x000000, rgb, 0.55f * glow);
        int rimAlpha = Math.round(0x60 + 0x30 * glow);
        for (int y = 0; y < N; y++) {
            for (int x = 0; x < N; x++) {
                int i = y * N + x;
                if (core[i]) {
                    out[i] = 0xFF000000 | lit;
                    continue;
                }
                if (!inside(family, x, y)) continue;
                boolean near = x > 0 && core[i - 1] || x < N - 1 && core[i + 1] || y > 0 && core[i - N] || y < N - 1 && core[i + N];
                if (near) out[i] = rimAlpha << 24 | rim;
            }
        }
        return out;
    }

    /** Mother-of-pearl: rose, sky, cream and lilac, in slanting bands two texels wide. */
    private static final int[] PEARL = {0xFFB0DC, 0xA8D8FF, 0xFFE99A, 0xCDB0FF};

    private static int sheen(int x, int y, int shift) {
        // A white glint crosses the bands every so often.
        int band = Math.floorMod(x + 2 * y + shift, 16);
        if (band == 0) return 0xFFFFFF;
        return mix(PEARL[Math.floorMod((x + 2 * y + shift) / 2, 4)], 0xFFFFFF, 0.14f);
    }

    /**
     * The pearl climbing a family's faces from the bottom, {@code k} 0..1, its sheen drifting with {@code shift}: four
     * pale shades in slanting bands, a white line where it is still climbing. The tops turn last.
     */
    public static int[] pearl(float k, int family, int shift) {
        int[] out = new int[N * N];
        if (k <= 0f) return out;
        if (family == 2) {
            if (k < 0.97f) return out;
            for (int y = 0; y < N; y++) {
                for (int x = 0; x < N; x++) out[y * N + x] = 0xF4000000 | sheen(x, y, shift);
            }
            return out;
        }
        // Row 15 is the egg's foot: the front climbs from there.
        int front = N - Math.round(k * (N + 1));
        for (int y = Math.max(0, front); y < N; y++) {
            for (int x = 0; x < N; x++) {
                if (!inside(family, x, y)) continue;
                boolean edge = y == front && k < 1f;
                out[y * N + x] = edge ? 0xFFFFFFFF : 0xF4000000 | sheen(x, y, shift);
            }
        }
        return out;
    }

    /** The pearl coming down over a whole block's face from its top, {@code rows} of 16 (17: all of it). */
    public static int[] pearlBlock(int rows, int shift) {
        int[] out = new int[N * N];
        for (int y = 0; y < Math.min(N, rows); y++) {
            for (int x = 0; x < N; x++) out[y * N + x] = y == rows - 1 && rows <= N ? 0xFFFFFFFF : 0xF4000000 | sheen(x, y, shift);
        }
        return out;
    }

    /** Christmas: the gift ribbon's colours - the band, its lit edge and its shaded one. */
    public static final int RIBBON = 0xC8202A, RIBBON_LIGHT = 0xE8453E, RIBBON_DARK = 0x8E1420;

    /**
     * Christmas: the gift ribbon round the egg, laid on its texels like the cracks - a band two texels wide down the
     * middle of every side, crossed on the tops. {@code gone} 0..1: how much of it has slid up and off (the Dye's ribbon
     * coming undone), bottom rows first; the tops go once it starts.
     */
    public static int[] ribbon(int family, float gone) {
        int[] out = new int[N * N];
        if (gone >= 1f) return out;
        int left = Math.round((1f - gone) * N);
        for (int y = 0; y < N; y++) {
            for (int x = 0; x < N; x++) {
                boolean down = x == 7 || x == 8, across = family == 2 && (y == 7 || y == 8);
                if (!down && !across) continue;
                if (family == 2 ? gone > 0f : y >= left) continue;
                int c = down && across ? RIBBON_DARK : (down ? x == 7 : y == 7) ? RIBBON_LIGHT : RIBBON;
                out[y * N + x] = 0xFF000000 | c;
            }
        }
        return out;
    }

    /** The bow's own block of colour: the band's red, lit along the top and left, shaded along the bottom and right. */
    public static int[] bow() {
        int[] out = new int[N * N];
        for (int y = 0; y < N; y++) {
            for (int x = 0; x < N; x++) {
                int c = y < 3 || x < 3 ? RIBBON_LIGHT : y > 12 || x > 12 ? RIBBON_DARK : RIBBON;
                out[y * N + x] = 0xFF000000 | c;
            }
        }
        return out;
    }

    static int mix(int a, int b, float t) {
        t = Math.max(0f, Math.min(1f, t));
        int r = Math.round((a >> 16 & 255) * (1 - t) + (b >> 16 & 255) * t);
        int g = Math.round((a >> 8 & 255) * (1 - t) + (b >> 8 & 255) * t);
        int bl = Math.round((a & 255) * (1 - t) + (b & 255) * t);
        return r << 16 | g << 8 | bl;
    }
}
