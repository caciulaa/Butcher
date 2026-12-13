package com.butcher.render.art;

import java.util.Random;

/**
 * The Seraph's generated textures, as plain ARGB arrays for the scene's rasteriser (pure: the game and the preview
 * make the same pixels). Everything else it draws is the game's own texture or a NEU skin.
 */
public final class SeraphArt {
    private SeraphArt() {}

    public static int[] white() {
        int[] px = new int[16];
        java.util.Arrays.fill(px, 0xFFFFFFFF);
        return px;
    }

    // ================================================================== the Judgement Core's eye

    /** The front of the core: white rim, a dark gold band top and bottom, as its NEU skin has them (base under hat). */
    private static final int BAND = 0xFF2F2917, LID = 0xFFF2F2F0, LID_SHADE = 0xFFCBCACA, LASH = 0xFF2B2515,
            SOCKET = 0xFF050505, IRIS = 0xFF8C0000, PUPIL = 0xFFD42F2F, PUPIL_HOT = 0xFFFF6A5A, RIM = 0xFFC6C5C5;

    /**
     * The core's front face, 8 x 8, as one texture: its frame, the lids at {@code lids} (0 shut, 1 a slit, 2 half, 3
     * open), the iris and pupil looking {@code dx}, {@code dy} texels off centre, the pupil hotter by {@code pulse}.
     * The lids close from top and bottom onto a dark lash line, the way the skin's own white lids sit round its slit.
     */
    public static int[] eye(int lids, int dx, int dy, float pulse) {
        int[] f = new int[64];
        for (int y = 0; y < 8; y++) {
            for (int x = 0; x < 8; x++) {
                int c = RIM;
                if (y == 0 || y == 7) c = (x == 0 || x == 7) ? 0xFF7C7C7B : BAND;
                else if (x == 0 || x == 7) c = y == 1 || y == 6 ? RIM : 0xFF504F4C;
                f[y * 8 + x] = c;
            }
        }
        // The socket, rows 2..5, columns 1..6, black.
        for (int y = 2; y <= 5; y++) for (int x = 1; x <= 6; x++) f[y * 8 + x] = SOCKET;
        // The iris, a 4 x 4 of dark red with the 2 x 2 pupil, moved by the look and kept inside the socket.
        int ix = Math.max(1, Math.min(3, 2 + dx)), iy = Math.max(2, Math.min(2, 2 + dy));
        for (int y = 0; y < 4; y++) {
            for (int x = 0; x < 4; x++) {
                int px = ix + x, py = iy + y;
                if ((x == 0 || x == 3) && (y == 0 || y == 3)) continue;
                f[py * 8 + px] = IRIS;
            }
        }
        int pdx = Math.max(0, Math.min(2, 1 + (dx > 0 ? 1 : dx < 0 ? -1 : 0))), pdy = Math.max(0, Math.min(2, 1 + dy));
        int pc = pulse > 0.4f ? PUPIL_HOT : PUPIL;
        for (int y = 0; y < 2; y++) for (int x = 0; x < 2; x++) f[(iy + pdy + y) * 8 + ix + pdx + x] = pc;
        // Looking up, the upper lid lifts and the iris sits a row higher: the pupil's top row shows in row 2.
        if (dy < 0) for (int x = 1; x <= 6; x++) if (f[5 * 8 + x] == IRIS) f[5 * 8 + x] = SOCKET;
        // The lids: rows 1 and 6 are always lid; the rest close in from top and bottom.
        int top, bottom;
        switch (lids) {
            case 0 -> { top = 3; bottom = 4; }
            case 1 -> { top = 3; bottom = 5; }
            case 2 -> { top = 2; bottom = 5; }
            default -> { top = dy < 0 ? 1 : 2; bottom = 6; }
        }
        for (int x = 1; x <= 6; x++) {
            f[8 + x] = LID;
            f[6 * 8 + x] = LID;
            for (int y = 2; y <= top; y++) f[y * 8 + x] = y == top ? LASH : LID;
            for (int y = bottom; y <= 5; y++) f[y * 8 + x] = y == bottom ? (lids == 0 ? LASH : LID_SHADE) : LID;
        }
        if (lids == 0) for (int x = 1; x <= 6; x++) f[3 * 8 + x] = LASH;
        return f;
    }

    // ================================================================== the glyph's glass cracking

    /**
     * Cracks across the beacon's glass, 16 x 16, {@code stage} 1..3 of them: jagged lines from the middle out to the
     * edges, a bright core of light in each crack and a darker rim beside it. Clear elsewhere (an overlay).
     */
    public static int[] cracks(int stage, long seed, int light) {
        int[] f = new int[256];
        Random r = new Random(seed * 31 + 7);
        int branches = stage == 1 ? 3 : stage == 2 ? 6 : 10;
        int core = 0xFF000000 | light, hot = 0xFF000000 | mix(light, 0xFFFFFF, 0.55f), rim = 0xFF000000 | mix(light, 0x000000, 0.6f);
        for (int b = 0; b < branches; b++) {
            float x = 7.5f + (r.nextFloat() - 0.5f) * 2f, y = 7.5f + (r.nextFloat() - 0.5f) * 2f;
            double a = r.nextDouble() * Math.PI * 2;
            int len = 5 + r.nextInt(5) + stage;
            for (int i = 0; i < len; i++) {
                a += (r.nextDouble() - 0.5) * 0.9;
                x += (float) Math.cos(a);
                y += (float) Math.sin(a);
                int ix = Math.round(x), iy = Math.round(y);
                if (ix < 0 || iy < 0 || ix > 15 || iy > 15) break;
                f[iy * 16 + ix] = i < 3 ? hot : core;
                int sx = ix + (Math.abs(Math.cos(a)) > 0.7 ? 0 : 1), sy = iy + (Math.abs(Math.cos(a)) > 0.7 ? 1 : 0);
                if (sx < 16 && sy < 16 && f[sy * 16 + sx] == 0) f[sy * 16 + sx] = rim;
            }
        }
        return f;
    }

    // ================================================================== the wings

    public static final int WING_W = 32, WING_H = 16;

    /**
     * One wing panel's feathers, 32 x 16, in Byzantium light: rows of long feathers (lighter shafts, darker vanes), the
     * tips ragged along the bottom edge, a bright leading edge along the top. Pixel art; alpha only on the ragged tips.
     */
    public static int[] wing(long seed) {
        int[] f = new int[WING_W * WING_H];
        Random r = new Random(seed * 17 + 3);
        int[] shades = {0xFF4A1A42, 0xFF702963, 0xFF8E3A7E, 0xFFB65AA6, 0xFFE4A6DA};
        int[] tip = new int[WING_W];
        for (int x = 0; x < WING_W; x++) tip[x] = WING_H - 1 - ((x / 4) % 2 == 0 ? r.nextInt(2) : 2 + r.nextInt(3));
        for (int x = 0; x < WING_W; x++) {
            int feather = x / 4;
            boolean shaft = x % 4 == 1;
            for (int y = 0; y < WING_H; y++) {
                if (y > tip[x]) continue;
                int s;
                if (y <= 1) s = 4;
                else if (y <= 3) s = 3;
                else if (shaft) s = 3;
                else s = (feather + y / 5) % 2 == 0 ? 1 : 2;
                if (y >= tip[x] - 1 && !shaft) s = Math.max(0, s - 1);
                f[y * WING_W + x] = shades[s];
            }
        }
        return f;
    }

    // ================================================================== the Byzantium paint

    /**
     * Paint over a face, 16 x 16, {@code k} 0..1 of the way spread: it runs down from the top in drips, each texel
     * arriving at its own moment, so it creeps over the stopped world texel by texel. Its alpha lets the face's own
     * texture show through a little, as relief.
     */
    public static int[] paint(float k, long seed) {
        int[] f = new int[256];
        Random r = new Random(seed);
        float[] drip = new float[16];
        for (int x = 0; x < 16; x++) drip[x] = r.nextFloat();
        for (int y = 0; y < 16; y++) {
            for (int x = 0; x < 16; x++) {
                float arrival = y / 16f * 0.75f * (0.55f + 0.45f * drip[x]) + r.nextFloat() * 0.2f;
                if (arrival > k) continue;
                float n = r.nextFloat();
                int c = n < 0.08f ? 0xB65AA6 : n < 0.16f ? 0x5A1F50 : 0x702963;
                f[y * 16 + x] = 0xB8 << 24 | c;
            }
        }
        return f;
    }

    static int mix(int a, int b, float t) {
        t = Math.max(0f, Math.min(1f, t));
        int r = Math.round(((a >> 16) & 255) * (1 - t) + ((b >> 16) & 255) * t);
        int g = Math.round(((a >> 8) & 255) * (1 - t) + ((b >> 8) & 255) * t);
        int bl = Math.round((a & 255) * (1 - t) + (b & 255) * t);
        return (r << 16) | (g << 8) | bl;
    }
}
