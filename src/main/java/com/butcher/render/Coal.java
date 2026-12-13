package com.butcher.render;

import com.butcher.Seasonal;

/**
 * Christmas: a bust's lumps of coal ({@link Seasonal#christmas()}) - the naughty list. Where a bust happens, a handful
 * of pixel lumps pop up, fall, land on the floor and lie there until the scene fades. Diana's head crumbles into coal and
 * Hellion's ash is coal already; this is the same for the scenes that had nothing to turn into it.
 *
 * <p>Pure, like {@link Snow}: a fill, a place, a clock. Only ever drawn once the outcome is known, so it tells nothing.
 */
public final class Coal {
    private Coal() {}

    /** Lumps as Minecraft draws its coal: a black body, grey facets catching the light, a pale glint. */
    private static final String[][] LUMPS = {
            {".HG.", "GBBB", "BBBD", ".DD."},
            {"HB.", "BBD", ".D."},
            {".GH", "BBB", "DD."},
    };

    private static int colour(char ch) {
        return switch (ch) {
            case 'H' -> 0xB4B4C0;
            case 'G' -> 0x6E6E7A;
            case 'B' -> 0x2E2E33;
            default -> 0x141416;
        };
    }

    /**
     * The lumps thrown from ({@code x}, {@code y}) {@code since} ms ago, landing on the line {@code floor} (GUI px),
     * on a grid of {@code g}-pixel cells.
     */
    public static void burst(Snow.Fill f, float x, float y, float floor, float g, long since, long seed, float alpha) {
        if (!Seasonal.christmas() || since < 0 || alpha <= 0.02f) return;
        float s = since / 1000f;
        float fade = alpha * (1f - Math.max(0f, Math.min(1f, (since - 1800f) / 500f)));
        if (fade <= 0.02f) return;
        float k = g / 2f;
        int a = Math.round(255 * fade) << 24;
        for (int i = 0; i < 7; i++) {
            float vx = (frac(seed, i, 1) - 0.5f) * 110f * k;
            float vy = -(70f + 80f * frac(seed, i, 2)) * k;
            float grav = 520f * k;
            // Where it lands: when y + vy t + grav t^2 / 2 reaches the floor.
            float drop = floor - y;
            float tLand = (-vy + (float) Math.sqrt(Math.max(0f, vy * vy + 2f * grav * drop))) / grav;
            float tt = Math.min(s, tLand);
            float px = x + vx * tt, py = y + vy * tt + grav * tt * tt / 2f;
            String[] lump = LUMPS[(int) (frac(seed, i, 3) * LUMPS.length) % LUMPS.length];
            int w = lump[0].length(), h = lump.length;
            float cx = Math.round(px / g - w / 2f) * g, cy = Math.round(py / g - h) * g;
            for (int r = 0; r < h; r++) {
                for (int col = 0; col < w; col++) {
                    char ch = lump[r].charAt(col);
                    if (ch != '.') f.fill(cx + col * g, cy + r * g, g, g, a | colour(ch));
                }
            }
        }
    }

    private static float frac(long seed, int i, int salt) {
        long h = seed * 0x9E3779B97F4A7C15L + i * 0xC2B2AE3D27D4EB4FL + salt * 0x165667B19E3779F9L;
        h ^= h >>> 29;
        h *= 0xBF58476D1CE4E5B9L;
        h ^= h >>> 32;
        return (h & 0xFFFFFF) / (float) 0x1000000;
    }
}
