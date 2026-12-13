package com.butcher.render;

import com.butcher.anim.SlayerTimeline;

import static com.butcher.render.CelesteMotion.backOut;
import static com.butcher.render.CelesteMotion.clamp01;
import static com.butcher.render.SlayerFx.rnd;

/**
 * The fight's sound effects lettered on the screen, as a manga or an anime has them: katakana in thick strokes, a black
 * edge, a shadow cast behind - the menacing ゴゴゴ of a stare-down, the ドドドド of a barrage, ドン on a blow that lands,
 * ザン on the slash. Drawn over everything, as the focus lines and the cut-ins are: they are the page, not the world.
 */
final class Manga {
    private Manga() {}

    // Strokes in a box a glyph high (y down): {x0, y0, x1, y1, width}. Width 1 is a full stroke; the voicing marks are thinner.
    static final float[][] GO = {{0.14f, 0.2f, 0.84f, 0.2f, 1f}, {0.84f, 0.2f, 0.84f, 0.86f, 1f}, {0.14f, 0.86f, 0.84f, 0.86f, 1f},
            {0.92f, 0.0f, 0.98f, 0.13f, 0.7f}, {1.05f, -0.03f, 1.11f, 0.1f, 0.7f}};
    static final float[][] DO = {{0.36f, 0.02f, 0.36f, 0.98f, 1f}, {0.4f, 0.4f, 0.84f, 0.64f, 1f},
            {0.64f, 0.04f, 0.7f, 0.17f, 0.7f}, {0.78f, 0.01f, 0.84f, 0.14f, 0.7f}};
    static final float[][] N = {{0.14f, 0.24f, 0.32f, 0.4f, 1f}, {0.16f, 0.94f, 0.56f, 0.74f, 1f}, {0.56f, 0.74f, 0.9f, 0.22f, 1f}};
    static final float[][] ZA = {{0.06f, 0.38f, 0.94f, 0.38f, 1f}, {0.3f, 0.08f, 0.3f, 0.64f, 1f}, {0.68f, 0.08f, 0.68f, 0.62f, 1f},
            {0.68f, 0.62f, 0.4f, 0.96f, 1f}, {0.86f, 0.02f, 0.92f, 0.15f, 0.7f}, {0.98f, -0.01f, 1.04f, 0.12f, 0.7f}};
    static final float[][] BANG = {{0.5f, 0.06f, 0.5f, 0.24f, 1.25f}, {0.5f, 0.24f, 0.5f, 0.56f, 0.85f}, {0.5f, 0.86f, 0.5f, 0.88f, 1.05f}};

    static float[][] glyph(char ch) {
        return switch (ch) {
            case 'ゴ' -> GO;
            case 'ド' -> DO;
            case 'ン' -> N;
            case 'ザ' -> ZA;
            case '!' -> BANG;
            default -> new float[0][];
        };
    }

    static float advance(char ch) {
        return ch == '!' ? 0.42f : 1.08f;
    }

    /**
     * A word at (x, y) - its middle - {@code size} pixels high, slanted forward a little and turned by {@code tilt}; in a
     * column when {@code down}. Shadows first, then every edge, then every fill, so no stroke's edge crosses another's fill.
     */
    static void word(ChopScene.Canvas c, String text, float x, float y, float size, float tilt, float alpha, int fill, int edge, int shadow,
                     boolean down) {
        if (alpha <= 0.02f || size < 3f) return;
        float total = 0f;
        for (int i = 0; i < text.length(); i++) total += down ? 1.08f : advance(text.charAt(i));
        float cs = (float) Math.cos(tilt), sn = (float) Math.sin(tilt);
        float stroke = size * 0.13f, rim = Math.max(1.5f, size * 0.05f), cast = size * 0.07f;
        int a = Math.round(255 * clamp01(alpha)) << 24;
        for (int pass = 0; pass < 3; pass++) {
            float at = -total / 2f;
            for (int i = 0; i < text.length(); i++) {
                char ch = text.charAt(i);
                float adv = down ? 1.08f : advance(ch);
                for (float[] st : glyph(ch)) {
                    // The glyph's box, slanted, then the word turned about its middle.
                    float lx0 = st[0] - 0.5f, ly0 = st[1] - 0.5f, lx1 = st[2] - 0.5f, ly1 = st[3] - 0.5f;
                    if (down) {
                        ly0 += at + 0.54f;
                        ly1 += at + 0.54f;
                    } else {
                        lx0 += at + adv / 2f;
                        lx1 += at + adv / 2f;
                    }
                    lx0 -= 0.14f * ly0;
                    lx1 -= 0.14f * ly1;
                    float x0 = (lx0 * cs - ly0 * sn) * size, y0 = (lx0 * sn + ly0 * cs) * size;
                    float x1 = (lx1 * cs - ly1 * sn) * size, y1 = (lx1 * sn + ly1 * cs) * size;
                    float wdt = stroke * st[4];
                    float extra = pass == 2 ? 0f : rim;
                    float ox = pass == 0 ? cast : 0f, oy = pass == 0 ? cast : 0f;
                    int col = pass == 0 ? shadow : pass == 1 ? edge : fill;
                    capped(c, x + x0 + ox, y + y0 + oy, x + x1 + ox, y + y1 + oy, wdt + 2f * extra, a | col & 0xFFFFFF);
                }
                at += adv;
            }
        }
    }

    /** A stroke with square ends: run on by half its width each way, so strokes that meet close their corners. */
    static void capped(ChopScene.Canvas c, float x0, float y0, float x1, float y1, float width, int argb) {
        float dx = x1 - x0, dy = y1 - y0, len = (float) Math.sqrt(dx * dx + dy * dy);
        if (len < 1e-3f) {
            c.fill(x0 - width / 2f, y0 - width / 2f, width, width, argb);
            return;
        }
        float ex = dx / len * width / 2f, ey = dy / len * width / 2f;
        c.line(x0 - ex, y0 - ey, x1 + ex, y1 + ey, width, argb);
    }

    // ================================================================== Moonfang's

    static final int MENACE = 0xB45CFF, MENACE_SHADOW = 0x3A0A5C, RUSH = 0xFF4FC8, RUSH_SHADOW = 0x5C0A3A, HIT_SHADOW = 0x0E3A80,
            SLASH_SHADOW = 0x1B5FA8;

    /** Places for the menacing letters, as fractions of the screen: {x, y, size of h, tilt}. Kept off the cut-in bands. */
    static final float[][] MENACE_GROUND = {{0.07f, 0.42f, 0.08f, -0.14f}, {0.13f, 0.55f, 0.065f, -0.1f}, {0.9f, 0.4f, 0.08f, 0.14f},
            {0.85f, 0.56f, 0.065f, 0.1f}, {0.05f, 0.6f, 0.06f, -0.18f}, {0.94f, 0.6f, 0.06f, 0.18f}};
    static final float[][] MENACE_SKY = {{0.07f, 0.24f, 0.09f, -0.14f}, {0.13f, 0.4f, 0.075f, -0.1f}, {0.06f, 0.57f, 0.085f, -0.16f},
            {0.11f, 0.74f, 0.07f, -0.1f}, {0.91f, 0.22f, 0.09f, 0.14f}, {0.86f, 0.38f, 0.075f, 0.1f}, {0.93f, 0.55f, 0.085f, 0.16f},
            {0.88f, 0.72f, 0.07f, 0.1f}};

    static void sfx(ChopScene.Canvas c, SlayerTimeline tl, long since, float s, int w, int h) {
        float r = since;
        long seed = tl.seed();
        menace(c, r, CelesteFight.CIRCLE + 250, CelesteFight.LEAP - 30, MENACE_GROUND, w, h, seed);
        menace(c, r, CelesteFight.SKY + 60, CelesteFight.DASH + 40, MENACE_SKY, w, h, seed + 7);
        rush(c, r, w, h, seed);
        bang(c, r, CelesteFight.CLASH, CelesteFight.CLASH + 60, "ドン", w * 0.7f, h * 0.27f, h * 0.17f, -0.08f, 0xFFFFFF, HIT_SHADOW, w, h, seed);
        bang(c, r, CelesteFight.ASC1, CelesteFight.ASC1 + 5, "ドン", w * 0.3f, h * 0.3f, h * 0.1f, 0.1f, 0xFFFFFF, HIT_SHADOW, w, h, seed + 1);
        bang(c, r, CelesteFight.BREAK, CelesteFight.BREAK + 40, "ドン!!", w * 0.36f, h * 0.17f, h * 0.15f, -0.05f, 0xFFFFFF, HIT_SHADOW, w, h, seed + 2);
        bang(c, r, CelesteFight.SLASH, CelesteFight.SLASH + 14, "ザン", w * 0.72f, h * 0.25f, h * 0.17f, 0.12f, 0xDFFFFF, SLASH_SHADOW, w, h, seed + 3);
        bang(c, r, CelesteFight.CRASH, CelesteFight.CRASH + 80, "ドン", w * 0.33f, h * 0.3f, h * 0.18f, -0.1f, 0xFFFFFF, HIT_SHADOW, w, h, seed + 4);
    }

    /** ゴゴゴ: letters appearing one by one down the sides, swelling and settling, breathing, rising, gone at the end. */
    static void menace(ChopScene.Canvas c, float r, long from, long to, float[][] slots, int w, int h, long seed) {
        float r0 = CelesteFight.real((float) from), r1 = CelesteFight.real((float) to);
        if (r < r0 || r > r1 + 200f) return;
        for (int i = 0; i < slots.length; i++) {
            float born = r0 + i * 90f;
            float d = r - born;
            if (d < 0f) continue;
            float[] q = slots[i];
            float pop = backOut(clamp01(d / 170f), 2.4f);
            float out = clamp01((r - r1) / 200f);
            float breathe = 1f + 0.06f * (float) Math.sin(d / 110.0 + i);
            float size = h * q[2] * (0.4f + 0.6f * pop) * breathe * (1f + 0.3f * out);
            float y = h * q[1] - h * 0.02f * d / 1000f;
            float jx = (rnd(seed, i + (int) (r / 60) * 17, 1) - 0.5f) * 1.2f;
            word(c, "ゴ", w * q[0] + jx, y, size, q[3], clamp01(d / 60f) * (1f - out), MENACE, 0x000000, MENACE_SHADOW, false);
        }
    }

    /** ドドドド down both sides through the barrage: columns that fill a letter at a time, shaking with the blows. */
    static void rush(ChopScene.Canvas c, float r, int w, int h, long seed) {
        float r0 = CelesteFight.real((float) CelesteFight.BARRAGE), r1 = CelesteFight.real((float) CelesteFight.WINDUP + 60);
        if (r < r0 || r > r1 + 180f) return;
        float out = clamp01((r - r1) / 180f);
        for (int side = 0; side < 2; side++) {
            float x = side == 0 ? w * 0.09f : w * 0.91f;
            int shown = Math.min(4, 1 + (int) ((r - r0 - side * 60f) / 110f));
            if (shown < 1) continue;
            float size = h * 0.085f;
            StringBuilder sb = new StringBuilder();
            for (int i = 0; i < shown; i++) sb.append('ド');
            float jx = (rnd(seed + 11, side + (int) (r / 40) * 5, 1) - 0.5f) * 2.5f, jy = (rnd(seed + 11, side + (int) (r / 40) * 5, 2) - 0.5f) * 2.5f;
            float top = h * 0.2f;
            float len = shown * 1.08f * size;
            word(c, sb.toString(), x + jx, top + len / 2f + jy, size * (1f + 0.25f * out), side == 0 ? -0.1f : 0.1f, 1f - out, RUSH, 0x000000,
                    RUSH_SHADOW, true);
        }
    }

    /** A blow's word: slammed on big and settling, held while the blow is held, then thrown off larger as it goes. */
    static void bang(ChopScene.Canvas c, float r, long at, long held, String text, float x, float y, float size, float tilt, int fill, int shadow,
                     int w, int h, long seed) {
        float ra = CelesteFight.real((float) at), rh = CelesteFight.real((float) held);
        float d = r - ra;
        if (d < 0f || r > rh + 380f) return;
        float pop = backOut(clamp01(d / 130f), 2.6f);
        float out = clamp01((r - rh - 120f) / 260f);
        float sc = (1.9f - 0.9f * pop) * (1f + 0.35f * out);
        float jx = d < 160f ? (rnd(seed, (int) (r / 30), 1) - 0.5f) * size * 0.08f : 0f;
        word(c, text, x + jx, y, size * sc, tilt, clamp01(d / 30f) * (1f - out), fill, 0x000000, shadow, false);
    }
}
