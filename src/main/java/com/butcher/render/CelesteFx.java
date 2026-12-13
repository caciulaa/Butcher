package com.butcher.render;

import java.awt.image.BufferedImage;
import java.util.function.Function;

/**
 * The Celeste Dye fight's effects, in the world - the user: "pixel art mixed with 3d doesn't look so good". Every hit,
 * ring, beam, flame and spark is now the game's own particle (the warden's sonic boom, the wind charge's gust, the
 * sword's sweep, explosions, firework glitter and sparks, smoke, soul fire, souls) or a beam of the beacon's own
 * texture, placed in 3D and rasterised with the models' depth at the models' resolution - the way the game draws its
 * particles. Light is added ({@link ModelRaster#additive}), so it glows where it is, brighter where it crosses, and a
 * wolf or a tree that stands nearer hides it. Pure: the preview and the game draw the same pixels.
 */
public final class CelesteFx {
    private CelesteFx() {}

    // ------------------------------------------------------------------ texture slots (SvenRaster's), past the Hunt's own
    static final int SONIC = 24, EXPLOSION = 25, GUST = 26, SWEEP = 27, GLITTER = 28, SPARK = 29, SMOKE = 30, SOUL = 31, SOUL_FIRE = 32,
            CRIT = 33, STARP = 34, BEAM = 35, SHRIEK = 36, PODZOL = 37, COARSE = 38, DIRT = 39, ENCHANT = 40, SMALL_GUST = 41,
            GLOW = 42, BAND = 43, FLAME = 44, RING = 45, CRESCENT = 46, MOON = 47;

    /** Frames in each slot's strip (top to bottom). */
    static final int[] FRAMES = new int[64];

    /** The game's own: {slot, path (a frame's number is appended when there are several), frames, made grey to be tinted}. */
    static final int[] G_SLOT = {SONIC, EXPLOSION, GUST, SWEEP, GLITTER, SPARK, SMOKE, SOUL, SOUL_FIRE, CRIT, STARP, BEAM, SHRIEK, PODZOL,
            COARSE, DIRT, ENCHANT, SMALL_GUST, FLAME};
    static final String[] G_PATH = {"textures/particle/sonic_boom_", "textures/particle/explosion_", "textures/particle/gust_",
            "textures/particle/sweep_", "textures/particle/glitter_", "textures/particle/spark_", "textures/particle/big_smoke_",
            "textures/particle/soul_", "textures/particle/soul_fire_flame", "textures/particle/critical_hit", "textures/particle/glow",
            "textures/entity/beacon/beacon_beam", "textures/particle/shriek", "textures/block/podzol_top", "textures/block/coarse_dirt",
            "textures/block/dirt", "textures/particle/enchanted_hit", "textures/particle/small_gust_", "textures/particle/flame"};
    static final int[] G_COUNT = {16, 16, 12, 8, 8, 8, 12, 11, 1, 1, 1, 1, 1, 1, 1, 1, 1, 7, 1};
    static final boolean[] G_GREY = {true, false, false, false, false, false, false, false, true, false, false, false, true, false, false,
            false, false, false, true};

    static {
        int[] glow = glowTexture();
        SvenRaster.texture(GLOW, glow, 128, 128);
        FRAMES[GLOW] = 1;
        SvenRaster.texture(BAND, bandTexture(), 8, 8);
        FRAMES[BAND] = 1;
        SvenRaster.texture(RING, ringTexture(), 256, 256);
        FRAMES[RING] = 1;
        SvenRaster.texture(CRESCENT, crescentTexture(), 64, 64);
        FRAMES[CRESCENT] = 1;
        SvenRaster.texture(MOON, moonTexture(), 128, 128);
        FRAMES[MOON] = 1;
    }

    /**
     * The full moon, smooth (0.4.40 - the user: no pixel art; the game's own moon is an 8 x 8 square): a disc with a
     * soft edge, a little darker towards its rim, and broad soft seas - light to be added, white, tinted when drawn.
     */
    static int[] moonTexture() {
        int n = 128;
        float[][] seas = {{-0.12f, -0.1f, 0.16f, 0.22f}, {0.1f, -0.16f, 0.1f, 0.18f}, {0.05f, 0.12f, 0.13f, 0.2f},
                {-0.18f, 0.15f, 0.07f, 0.16f}, {0.2f, 0.05f, 0.05f, 0.14f}};
        int[] px = new int[n * n];
        for (int y = 0; y < n; y++) {
            for (int x = 0; x < n; x++) {
                float fx = (x + 0.5f) / n - 0.5f, fy = (y + 0.5f) / n - 0.5f;
                float d = (float) Math.sqrt(fx * fx + fy * fy);
                float edge = Math.max(0f, Math.min(1f, (0.46f - d) * n + 0.5f));
                if (edge <= 0.004f) continue;
                float limb = 1f - 0.28f * (float) Math.pow(d / 0.46f, 3);
                float sea = 0f;
                for (float[] s : seas) {
                    float sx = fx - s[0], sy = fy - s[1];
                    float k = 1f - (float) Math.sqrt(sx * sx + sy * sy) / s[2];
                    if (k > 0f) sea = Math.max(sea, s[3] * k * k * (3f - 2f * k));
                }
                float v = Math.max(0f, Math.min(1f, limb - sea));
                int c = Math.round(255 * v);
                px[y * n + x] = Math.min(255, Math.round(edge * 255)) << 24 | c << 16 | c << 8 | c;
            }
        }
        return px;
    }

    /** A crescent moon: a disc with a smaller one cut out off its side, a soft edge of a texel; white, tinted when drawn. */
    static int[] crescentTexture() {
        int n = 64;
        int[] px = new int[n * n];
        for (int y = 0; y < n; y++) {
            for (int x = 0; x < n; x++) {
                float fx = (x + 0.5f) / n - 0.5f, fy = (y + 0.5f) / n - 0.5f;
                float outer = 0.44f - (float) Math.sqrt(fx * fx + fy * fy);
                float cx = fx - 0.17f, cy = fy + 0.05f;
                float inner = (float) Math.sqrt(cx * cx + cy * cy) - 0.37f;
                float a = Math.max(0f, Math.min(1f, Math.min(outer, inner) * n + 0.5f));
                if (a <= 0.004f) continue;
                px[y * n + x] = Math.min(255, Math.round(a * 255)) << 24 | 0xFFFFFF;
            }
        }
        return px;
    }

    /** The paths to read, each frame's, in order: the screen reads them once through the game's resources. */
    static String path(int source, int frame) {
        return G_COUNT[source] == 1 ? G_PATH[source] + ".png" : G_PATH[source] + frame + ".png";
    }

    public static boolean loaded;

    /**
     * Reads every one of the game's textures through {@code read} (a game path to its image, null if missing - a pack's
     * are used in game, files in the preview) into strips. What is missing is drawn plain instead, never left empty.
     */
    public static void load(Function<String, BufferedImage> read) {
        for (int s = 0; s < G_SLOT.length; s++) {
            int n = G_COUNT[s];
            BufferedImage first = read.apply(path(s, 0));
            int fw = first == null ? 16 : first.getWidth(), fh = first == null ? 16 : first.getHeight();
            // The beacon's beam is a strip of its own; one square of it is a tile.
            if (G_SLOT[s] == BEAM && first != null) fh = Math.min(fh, fw);
            int[] strip = new int[fw * fh * n];
            for (int f = 0; f < n; f++) {
                BufferedImage img = f == 0 ? first : read.apply(path(s, f));
                for (int y = 0; y < fh; y++) {
                    for (int x = 0; x < fw; x++) {
                        int c;
                        if (img == null) {
                            float dx = (x + 0.5f) / fw - 0.5f, dy = (y + 0.5f) / fh - 0.5f;
                            c = dx * dx + dy * dy < 0.16f ? 0xFFFFFFFF : 0;
                        } else {
                            int sx = Math.min(img.getWidth() - 1, x * img.getWidth() / fw), sy = Math.min(img.getHeight() - 1, y * img.getHeight() / fh);
                            c = img.getRGB(sx, sy);
                        }
                        strip[(f * fh + y) * fw + x] = c;
                    }
                }
            }
            if (G_GREY[s]) grey(strip);
            SvenRaster.texture(G_SLOT[s], strip, fw, fh * n);
            FRAMES[G_SLOT[s]] = n;
        }
        loaded = true;
    }

    /** A coloured texture made grey, its brightest texel white, so a tint gives it any colour. */
    static void grey(int[] px) {
        int max = 1;
        for (int c : px) {
            if ((c >>> 24) == 0) continue;
            max = Math.max(max, lum(c));
        }
        for (int i = 0; i < px.length; i++) {
            int c = px[i];
            if ((c >>> 24) == 0) continue;
            int l = Math.min(255, lum(c) * 255 / max);
            px[i] = (c & 0xFF000000) | l << 16 | l << 8 | l;
        }
    }

    static int lum(int c) {
        return ((c >> 16 & 255) * 77 + (c >> 8 & 255) * 150 + (c & 255) * 29) >> 8;
    }

    /** A ring of light: a thin bright annulus with a soft glow either side, white - tinted at draw time. */
    static float ringAlpha(float d) {
        if (d > 1f) return 0f;
        float e = Math.abs(d - 0.86f);
        return Math.min(1f, (float) Math.exp(-e * e * 900f) + 0.35f * (float) Math.exp(-e * e * 90f));
    }

    static float glowAlpha(float d) {
        if (d >= 1f) return 0f;
        return (float) Math.pow(1f - d, 2.2) * (0.75f + 0.25f * (float) Math.exp(-d * d * 18f) * 4f) / 1.75f;
    }

    static int[] ringTexture() {
        int[] px = new int[256 * 256];
        for (int y = 0; y < 256; y++) {
            for (int x = 0; x < 256; x++) {
                float dx = x + 0.5f - 128f, dy = y + 0.5f - 128f, d = (float) Math.sqrt(dx * dx + dy * dy) / 128f;
                float a = ringAlpha(d);
                if (a <= 0.004f) continue;
                px[y * 256 + x] = Math.min(255, Math.round(a * 255)) << 24 | 0xFFFFFF;
            }
        }
        return px;
    }

    /** A glow: a soft disc of light, white - tinted at draw time. Smooth, as light in the 3D world is (the user, 2026-12-10). */
    static int[] glowTexture() {
        int[] px = new int[128 * 128];
        for (int y = 0; y < 128; y++) {
            for (int x = 0; x < 128; x++) {
                float dx = x + 0.5f - 64f, dy = y + 0.5f - 64f, d = (float) Math.sqrt(dx * dx + dy * dy) / 64f;
                float a = glowAlpha(d);
                if (a <= 0.004f) continue;
                px[y * 128 + x] = Math.min(255, Math.round(a * 255)) << 24 | 0xFFFFFF;
            }
        }
        return px;
    }

    /** Across a trail: bright in the middle, two steps down to its edges. */
    static int[] bandTexture() {
        int[] px = new int[64];
        int[] a = {70, 150, 230, 255, 255, 230, 150, 70};
        for (int y = 0; y < 8; y++) for (int x = 0; x < 8; x++) px[y * 8 + x] = a[y] << 24 | 0xFFFFFF;
        return px;
    }

    // ================================================================== drawing

    static int frames(int slot) {
        return Math.max(1, FRAMES[slot]);
    }

    /** One face already on the screen (GUI px, depth at its corner and along its edges), frame {@code frame}, added as light. */
    static void face(SvenRaster k, int slot, int frame, float ox, float oy, float ux, float uy, float vx, float vy, float d0, float du, float dv,
                     int rgb, float alpha, int add) {
        face(k, slot, frame, ox, oy, ux, uy, vx, vy, d0, du, dv, 0f, 0f, 1f, 1f, rgb, alpha, add);
    }

    static void face(SvenRaster k, int slot, int frame, float ox, float oy, float ux, float uy, float vx, float vy, float d0, float du, float dv,
                     float u0, float v0, float u1, float v1, int rgb, float alpha, int add) {
        if (alpha <= 0.004f || !SvenRaster.has(slot)) return;
        int n = frames(slot);
        frame = Math.max(0, Math.min(n - 1, frame));
        k.r.faceAlpha = Math.max(1, Math.min(255, Math.round(alpha * 255f)));
        float fv0 = (frame + v0) / n, fv1 = (frame + v1) / n;
        k.r.face(ox, oy, ux, uy, vx, vy, d0, du, dv, Float.NaN, 0f, 0f, u0, fv0, u1, fv1, slot, 1f, rgb & 0xFFFFFF, add, false);
        k.r.faceAlpha = 255;
    }

    /** How far towards the camera a facing particle is drawn, in halves of its size. */
    static final float BIAS = 0.6f;

    /** A particle facing the camera: {@code size} world units across, turned {@code rot} (radians). */
    static void sprite(SvenRaster k, int slot, int frame, float x, float y, float z, float size, float rot, int rgb, float alpha) {
        sprite(k, slot, frame, x, y, z, size, size, rot, rgb, alpha, 0);
    }

    static void sprite(SvenRaster k, int slot, int frame, float x, float y, float z, float w, float h, float rot, int rgb, float alpha, int add) {
        if (alpha <= 0.004f || w <= 0f || h <= 0f) return;
        ChopScene.project(x, y, z);
        float px = ChopScene.P[0], py = ChopScene.P[1];
        // Drawn a little nearer than its centre, by half its size: a flash between two wolves lights them both rather
        // than vanishing inside the nearer one.
        float d = ChopScene.depth(x, y, z) + BIAS * Math.max(w, h) * 0.5f;
        float hw = w * ChopScene.size / 2f, hh = h * ChopScene.size / 2f;
        if (hw < 0.3f && hh < 0.3f) return;
        float cs = (float) Math.cos(rot), sn = (float) Math.sin(rot);
        float ux = cs * hw, uy = sn * hw, vx = -sn * hh, vy = cs * hh;
        face(k, slot, frame, px - ux - vx, py - uy - vy, 2 * ux, 2 * uy, 2 * vx, 2 * vy, d, 0f, 0f, rgb, alpha, add);
    }

    /**
     * A glow: {@code radius} world units, facing the camera and drawn half its size nearer, as a sprite is. Drawn as
     * {@link ModelRaster#radial}, the same light as the {@link #GLOW} texture but only over its disc.
     */
    static void glow(SvenRaster k, float x, float y, float z, float radius, int rgb, float alpha) {
        if (alpha <= 0.004f || radius <= 0f) return;
        float r = radius * ChopScene.size;
        if (r < 0.3f) return;
        ChopScene.project(x, y, z);
        float d = ChopScene.depth(x, y, z) + BIAS * radius;
        k.r.radial(ChopScene.P[0], ChopScene.P[1], r, 0f, 0f, r, d, 0f, 0f, GLOW_LUT, 0f, rgb & 0xFFFFFF, alpha);
    }

    /** {@link #glowTexture}'s and {@link #ringTexture}'s alpha by squared radius, for {@link ModelRaster#radial}. */
    static final int[] GLOW_LUT = lut(false), RING_LUT = lut(true);
    /** The squared radius inside which the ring is dark: its light is under 0.4% inside 0.637 of its radius. */
    static final float RING_HOLE = 0.39f;

    static int[] lut(boolean ring) {
        int[] out = new int[1024];
        for (int i = 0; i < out.length; i++) {
            float d = (float) Math.sqrt((i + 0.5f) / out.length);
            out[i] = Math.min(255, Math.round(255f * (ring ? ringAlpha(d) : glowAlpha(d))));
        }
        return out;
    }

    /** A streak from (x0, y0, z0) to (x1, y1, z1), {@code width} world units across, the texture laid along it. */
    static void streak(SvenRaster k, int slot, int frame, float x0, float y0, float z0, float x1, float y1, float z1, float width, int rgb,
                       float alpha, int add) {
        if (alpha <= 0.004f) return;
        ChopScene.project(x0, y0, z0);
        float ax = ChopScene.P[0], ay = ChopScene.P[1];
        float da = ChopScene.depth(x0, y0, z0);
        ChopScene.project(x1, y1, z1);
        float bx = ChopScene.P[0], by = ChopScene.P[1];
        float db = ChopScene.depth(x1, y1, z1);
        float dx = bx - ax, dy = by - ay, len = (float) Math.sqrt(dx * dx + dy * dy);
        float hw = width * ChopScene.size / 2f;
        if (len < 0.5f) {
            sprite(k, slot, frame, (x0 + x1) / 2f, (y0 + y1) / 2f, (z0 + z1) / 2f, width, width, 0f, rgb, alpha, add);
            return;
        }
        float nx = -dy / len * hw, ny = dx / len * hw;
        face(k, slot, frame, ax - nx, ay - ny, dx, dy, 2 * nx, 2 * ny, da, db - da, 0f, rgb, alpha, add);
    }

    /** A flat face in the world: its centre and two half-axes. */
    static void quad(SvenRaster k, int slot, int frame, float cx, float cy, float cz, float[] U, float[] V, int rgb, float alpha, int add) {
        worldFace(k, slot, frame, cx - U[0] - V[0], cy - U[1] - V[1], cz - U[2] - V[2], 2 * U[0], 2 * U[1], 2 * U[2], 2 * V[0], 2 * V[1], 2 * V[2],
                0f, 0f, 1f, 1f, rgb, alpha, add);
    }

    /** A face in the world from a corner along two edges, showing texture rect (u0, v0)-(u1, v1) of a frame. */
    static void worldFace(SvenRaster k, int slot, int frame, float ox, float oy, float oz, float ux, float uy, float uz, float vx, float vy, float vz,
                          float u0, float v0, float u1, float v1, int rgb, float alpha, int add) {
        if (alpha <= 0.004f) return;
        ChopScene.project(ox, oy, oz);
        float px = ChopScene.P[0], py = ChopScene.P[1];
        float d0 = ChopScene.depth(ox, oy, oz);
        ChopScene.project(ox + ux, oy + uy, oz + uz);
        float qx = ChopScene.P[0] - px, qy = ChopScene.P[1] - py;
        float du = ChopScene.depth(ox + ux, oy + uy, oz + uz) - d0;
        ChopScene.project(ox + vx, oy + vy, oz + vz);
        float rx = ChopScene.P[0] - px, ry = ChopScene.P[1] - py;
        float dv = ChopScene.depth(ox + vx, oy + vy, oz + vz) - d0;
        face(k, slot, frame, px, py, qx, qy, rx, ry, d0, du, dv, u0, v0, u1, v1, rgb, alpha, add);
    }

    /** Two unit vectors square to {@code n} and to each other. */
    static float[][] basis(float[] n) {
        float nl = (float) Math.sqrt(n[0] * n[0] + n[1] * n[1] + n[2] * n[2]);
        float nx = n[0] / nl, ny = n[1] / nl, nz = n[2] / nl;
        float[] up = Math.abs(ny) < 0.9f ? new float[]{0f, 1f, 0f} : new float[]{1f, 0f, 0f};
        float[] a = cross(new float[]{nx, ny, nz}, up);
        norm(a);
        float[] b = cross(new float[]{nx, ny, nz}, a);
        norm(b);
        return new float[][]{a, b};
    }

    /** A ring (or any round particle) lying square to {@code n}: radius {@code r}, turned {@code spin} in its plane. */
    static void disc(SvenRaster k, int slot, int frame, float cx, float cy, float cz, float[] n, float r, float spin, int rgb, float alpha, int add) {
        if (alpha <= 0.004f || r <= 0f) return;
        float[][] b = basis(n);
        float cs = (float) Math.cos(spin) * r, sn = (float) Math.sin(spin) * r;
        float[] U = {b[0][0] * cs + b[1][0] * sn, b[0][1] * cs + b[1][1] * sn, b[0][2] * cs + b[1][2] * sn};
        float[] V = {-b[0][0] * sn + b[1][0] * cs, -b[0][1] * sn + b[1][1] * cs, -b[0][2] * sn + b[1][2] * cs};
        if (slot == RING && add == 0) {
            // Only the ring itself is drawn, not the square round it - and not its empty middle.
            ChopScene.project(cx, cy, cz);
            float px = ChopScene.P[0], py = ChopScene.P[1], d0 = ChopScene.depth(cx, cy, cz);
            ChopScene.project(cx + U[0], cy + U[1], cz + U[2]);
            float ux = ChopScene.P[0] - px, uy = ChopScene.P[1] - py, du = ChopScene.depth(cx + U[0], cy + U[1], cz + U[2]) - d0;
            ChopScene.project(cx + V[0], cy + V[1], cz + V[2]);
            float vx = ChopScene.P[0] - px, vy = ChopScene.P[1] - py, dv = ChopScene.depth(cx + V[0], cy + V[1], cz + V[2]) - d0;
            k.r.radial(px, py, ux, uy, vx, vy, d0, du, dv, RING_LUT, RING_HOLE, rgb & 0xFFFFFF, alpha);
            return;
        }
        quad(k, slot, frame, cx, cy, cz, U, V, rgb, alpha, add);
    }

    /**
     * A beam from {@code a} to {@code b}: a prism of {@code sides} faces round its axis, each the beacon beam's texture
     * running along it in tiles {@code tile} long, scrolling by {@code scroll} tiles. Both sides of the prism are drawn,
     * so it is brighter down its middle, as a beam of light is.
     */
    static void prism(SvenRaster k, int slot, float[] a, float[] b, float r, int sides, float tile, float scroll, float spin, int rgb, float alpha,
                      int add) {
        if (alpha <= 0.004f || r <= 0f) return;
        float[] d = {b[0] - a[0], b[1] - a[1], b[2] - a[2]};
        float len = (float) Math.sqrt(d[0] * d[0] + d[1] * d[1] + d[2] * d[2]);
        if (len < 0.05f) return;
        float[] dir = {d[0] / len, d[1] / len, d[2] / len};
        float[][] bs = basis(dir);
        float frac = scroll - (float) Math.floor(scroll);
        int segs = (int) Math.ceil(len / tile + 1f);
        for (int j = 0; j < sides; j++) {
            double t0 = spin + j * 2 * Math.PI / sides, t1 = spin + (j + 1) * 2 * Math.PI / sides;
            float c0 = (float) Math.cos(t0) * r, s0 = (float) Math.sin(t0) * r, c1 = (float) Math.cos(t1) * r, s1 = (float) Math.sin(t1) * r;
            float[] e0 = {bs[0][0] * c0 + bs[1][0] * s0, bs[0][1] * c0 + bs[1][1] * s0, bs[0][2] * c0 + bs[1][2] * s0};
            float[] e1 = {bs[0][0] * c1 + bs[1][0] * s1, bs[0][1] * c1 + bs[1][1] * s1, bs[0][2] * c1 + bs[1][2] * s1};
            float[] across = {e1[0] - e0[0], e1[1] - e0[1], e1[2] - e0[2]};
            for (int i = 0; i < segs; i++) {
                float s0w = (i - frac) * tile, s1w = s0w + tile;
                float c0w = Math.max(0f, s0w), c1w = Math.min(len, s1w);
                if (c1w <= c0w) continue;
                float v0 = (c0w - s0w) / tile, v1 = (c1w - s0w) / tile;
                float ox = a[0] + dir[0] * c0w + e0[0], oy = a[1] + dir[1] * c0w + e0[1], oz = a[2] + dir[2] * c0w + e0[2];
                float l = c1w - c0w;
                worldFace(k, slot, 0, ox, oy, oz, across[0], across[1], across[2], dir[0] * l, dir[1] * l, dir[2] * l, 0f, v0, 1f, v1, rgb, alpha,
                        add);
            }
        }
    }

    /** A trail through world points, {@code half[i]} wide and {@code alpha[i]} bright at each: the band texture across it. */
    static void ribbon(SvenRaster k, float[][] pts, float[] half, float[] alpha, int rgb, int add) {
        for (int i = 0; i + 1 < pts.length; i++) {
            float al = (alpha[i] + alpha[i + 1]) / 2f;
            if (al <= 0.004f) continue;
            float w = half[i] + half[i + 1];
            streak(k, BAND, 0, pts[i][0], pts[i][1], pts[i][2], pts[i + 1][0], pts[i + 1][1], pts[i + 1][2], w, rgb, al, add);
        }
    }

    /** Lightning between two points: a jagged run of solid segments, new each 40 ms, and a glow along it. */
    static void bolt(SvenRaster k, float[] a, float[] b, long seed, long t, int segs, float jag, float width, int rgb, float alpha) {
        if (alpha <= 0.01f) return;
        long frame = t / 40;
        float[][] p = new float[segs + 1][];
        float[] d = {b[0] - a[0], b[1] - a[1], b[2] - a[2]};
        float[][] bs = basis(d);
        for (int i = 0; i <= segs; i++) {
            float u = i / (float) segs;
            float env = (float) Math.sin(Math.PI * u);
            float j1 = (SlayerFx.rnd(seed + frame * 31, i, 1) - 0.5f) * 2f * jag * env, j2 = (SlayerFx.rnd(seed + frame * 31, i, 2) - 0.5f) * 2f * jag * env;
            p[i] = new float[]{a[0] + d[0] * u + bs[0][0] * j1 + bs[1][0] * j2, a[1] + d[1] * u + bs[0][1] * j1 + bs[1][1] * j2,
                    a[2] + d[2] * u + bs[0][2] * j1 + bs[1][2] * j2};
        }
        int hot = ChopScene.mix(rgb, 0xFFFFFF, 0.6f);
        for (int i = 0; i < segs; i++) {
            streak(k, SvenScene.S_WHITE, 0, p[i][0], p[i][1], p[i][2], p[i + 1][0], p[i + 1][1], p[i + 1][2], width * 3f, rgb, alpha * 0.35f, 0);
            streak(k, SvenScene.S_WHITE, 0, p[i][0], p[i][1], p[i][2], p[i + 1][0], p[i + 1][1], p[i + 1][2], width, hot, alpha, 0);
        }
    }

    // ================================================================== small vector maths

    static float[] cross(float[] a, float[] b) {
        return new float[]{a[1] * b[2] - a[2] * b[1], a[2] * b[0] - a[0] * b[2], a[0] * b[1] - a[1] * b[0]};
    }

    static void norm(float[] v) {
        float l = (float) Math.sqrt(v[0] * v[0] + v[1] * v[1] + v[2] * v[2]);
        if (l < 1e-6f) return;
        v[0] /= l;
        v[1] /= l;
        v[2] /= l;
    }

    static float len(float[] v) {
        return (float) Math.sqrt(v[0] * v[0] + v[1] * v[1] + v[2] * v[2]);
    }

    /** Where a ballistic thing is after {@code t} seconds: launched at {@code v}, slowed by {@code drag} (1/s), pulled by {@code g}. */
    static float[] fly(float[] p, float[] v, float drag, float g, float t) {
        float k = drag <= 1e-4f ? t : (1f - (float) Math.exp(-drag * t)) / drag;
        float gy = drag <= 1e-4f ? -0.5f * g * t * t : -g / drag * (t - k);
        return new float[]{p[0] + v[0] * k, p[1] + v[1] * k + gy, p[2] + v[2] * k};
    }

    /** The camera's way towards us (the direction a face turned to us has), for discs that face it. */
    static float[] toCamera() {
        return new float[]{-ChopScene.cp * ChopScene.sy, -ChopScene.sp, ChopScene.cp * ChopScene.cy};
    }
}
