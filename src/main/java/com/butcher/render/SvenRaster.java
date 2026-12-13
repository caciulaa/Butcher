package com.butcher.render;

/**
 * The Hunt's models through {@link ModelRaster}: one depth buffer for the woods, the ruins, the rock and the body, so a
 * tree's leaf layers, its trunk and the wolf lying in front of it never draw through each other (the painter's sort
 * did, and outlined every leaf block on its own - "chopped up", the user). Each tree, ruin and wolf is one object, so
 * the outline runs round its silhouette only. Faces follow ChopScene.boxAxes's texture layout, lit as SeraphScene's
 * are: a key light, then the coloured lights near each face. Pure: the preview and the game draw the same pixels.
 */
final class SvenRaster {
    final ModelRaster r = new ModelRaster();
    private static final int[] TW = new int[64], TH = new int[64];
    private static final int[][] TEX = new int[64][];

    /** The lights on the faces: {x, y, z, range, rgb bits, strength}. Set per frame by the scene. */
    static final float[][] LIGHTS = new float[10][6];
    static int lights;

    /** The key light's colour (the moon's), multiplied into every face. */
    static float keyR = 1f, keyG = 1f, keyB = 1f;

    SvenRaster(int budget) {
        r.budget = budget;
    }

    static void texture(int slot, int[] argb, int w, int h) {
        TEX[slot] = argb;
        TW[slot] = w;
        TH[slot] = h;
    }

    static boolean has(int slot) {
        return TEX[slot] != null;
    }

    static int[] pixels(int slot) {
        return TEX[slot];
    }

    /** Hands every texture to this raster (they are shared; each raster keeps its own reference). */
    void bind() {
        for (int i = 0; i < TEX.length; i++) if (TEX[i] != null) r.texture(i, TEX[i], TW[i], TH[i]);
    }

    static void light(float x, float y, float z, float range, int rgb, float strength) {
        if (lights >= LIGHTS.length || strength <= 0.005f) return;
        float[] l = LIGHTS[lights++];
        l[0] = x;
        l[1] = y;
        l[2] = z;
        l[3] = range;
        l[4] = Float.intBitsToFloat(rgb);
        l[5] = strength;
    }

    /** One face in the world: a corner, two edges; the texel rect (u, v, w, h) of {@code slot}; tint (RGB) and added light. */
    void face(float ox, float oy, float oz, float ux, float uy, float uz, float vx, float vy, float vz,
              int slot, float tu, float tv, float tw, float th, int tint, int add, boolean overlay) {
        if (TEX[slot] == null) return;
        ChopScene.project(ox, oy, oz);
        float px = ChopScene.P[0], py = ChopScene.P[1];
        float d0 = ChopScene.depth(ox, oy, oz);
        ChopScene.project(ox + ux, oy + uy, oz + uz);
        float qx = ChopScene.P[0] - px, qy = ChopScene.P[1] - py;
        float du = ChopScene.depth(ox + ux, oy + uy, oz + uz) - d0;
        ChopScene.project(ox + vx, oy + vy, oz + vz);
        float rx = ChopScene.P[0] - px, ry = ChopScene.P[1] - py;
        float dv = ChopScene.depth(ox + vx, oy + vy, oz + vz) - d0;
        r.face(px, py, qx, qy, rx, ry, d0, du, dv, Float.NaN, 0f, 0f,
                tu / TW[slot], tv / TH[slot], (tu + tw) / TW[slot], (tv + th) / TH[slot], slot, 1f, tint, add, overlay);
    }

    /**
     * A box with its own axes, its faces {+X, -X, +Y, -Y, +Z, -Z} each a slot and a texel rect (null skips one), laid out
     * as ChopScene.boxAxes lays a Minecraft model's UVs, coloured (r, g, b) and lit; {@code glow} pushes it towards its
     * own light (a ghost, a flame). {@code over}: a slot drawn over the top face, and {@code overSide} over the sides'
     * top rows (snow lying on it), or -1.
     */
    void box(float cx, float cy, float cz, float[] X, float[] Y, float[] Z, float hx, float hy, float hz,
             int[] slots, int[][] rects, float cr, float cg, float cb, float glow, int glowRgb, int over, int overSide) {
        float[][] axes = {X, Y, Z};
        float[] half = {hx, hy, hz};
        for (int axis = 0; axis < 3; axis++) {
            for (int sign = 1; sign >= -1; sign -= 2) {
                int fi = axis * 2 + (sign > 0 ? 0 : 1);
                if (rects[fi] == null) continue;
                float[] n = axes[axis];
                float nx = n[0] * sign, ny = n[1] * sign, nz = n[2] * sign;
                float facing = -ny * ChopScene.sp + (-nx * ChopScene.sy + nz * ChopScene.cy) * ChopScene.cp;
                if (facing <= 0.005f) continue;
                int ua = axis == 1 ? 0 : (axis == 0 ? 2 : 0), va = axis == 1 ? 2 : 1;
                float[] U = axes[ua], V = axes[va];
                float uh = half[ua], vh = half[va];
                float us = (axis == 0 && sign > 0) || (axis == 2 && sign < 0) ? -1f : 1f;
                float vsgn = axis == 1 ? 1f : -1f;
                float fx0 = cx + nx * half[axis], fy0 = cy + ny * half[axis], fz0 = cz + nz * half[axis];
                float ox = fx0 - U[0] * uh * us - V[0] * vh * vsgn, oy = fy0 - U[1] * uh * us - V[1] * vh * vsgn,
                        oz = fz0 - U[2] * uh * us - V[2] * vh * vsgn;
                float ux = U[0] * 2 * uh * us, uy = U[1] * 2 * uh * us, uz = U[2] * 2 * uh * us;
                float vx = V[0] * 2 * vh * vsgn, vy = V[1] * 2 * vh * vsgn, vz = V[2] * 2 * vh * vsgn;
                int tint = shade(fx0, fy0, fz0, nx, ny, nz, cr, cg, cb, glow);
                int add = glow > 0f ? Math.round(255 * Math.min(1f, glow)) << 24 | (glowRgb & 0xFFFFFF) : 0;
                int[] rect = rects[fi];
                face(ox, oy, oz, ux, uy, uz, vx, vy, vz, slots[fi], rect[0], rect[1], rect[2], rect[3], tint, add, false);
                // Snow: over a top face whole; down a side's top rows (its own texel rows, so it lies as deep on every side).
                if (ny > 0.7f && over >= 0) {
                    face(ox, oy, oz, ux, uy, uz, vx, vy, vz, over, 0, 0, Math.abs(rect[2]), Math.abs(rect[3]), snowTint(fx0, fy0, fz0, nx, ny, nz), 0, true);
                } else if (Math.abs(ny) < 0.3f && overSide >= 0 && axis != 1) {
                    face(ox, oy, oz, ux, uy, uz, vx, vy, vz, overSide, 0, 0, Math.abs(rect[2]), Math.abs(rect[3]),
                            snowTint(fx0, fy0, fz0, nx, ny, nz), 0, true);
                }
            }
        }
    }

    /**
     * Blocks as the game draws them: every face cut into whole-block tiles ({@code tile} world units each, a tile the
     * texture's whole 16 x 16), shaded the game's way by the face's direction - top full, north and south 0.8, east and
     * west 0.6, bottom 0.5 - then the coloured lights. Snow ({@code over}, {@code overSide}) lies on the top tiles, and
     * down the sides' top row of tiles only.
     */
    void blocks(float cx, float cy, float cz, float[] X, float[] Y, float[] Z, float hx, float hy, float hz, float tile,
                int[] slots, float cr, float cg, float cb, int over, int overSide) {
        float[][] axes = {X, Y, Z};
        float[] half = {hx, hy, hz};
        for (int axis = 0; axis < 3; axis++) {
            for (int sign = 1; sign >= -1; sign -= 2) {
                int fi = axis * 2 + (sign > 0 ? 0 : 1);
                float[] n = axes[axis];
                float nx = n[0] * sign, ny = n[1] * sign, nz = n[2] * sign;
                float facing = -ny * ChopScene.sp + (-nx * ChopScene.sy + nz * ChopScene.cy) * ChopScene.cp;
                if (facing <= 0.005f) continue;
                int ua = axis == 1 ? 0 : (axis == 0 ? 2 : 0), va = axis == 1 ? 2 : 1;
                float[] U = axes[ua], V = axes[va];
                float uh = half[ua], vh = half[va];
                float us = (axis == 0 && sign > 0) || (axis == 2 && sign < 0) ? -1f : 1f;
                float vsgn = axis == 1 ? 1f : -1f;
                float fx0 = cx + nx * half[axis], fy0 = cy + ny * half[axis], fz0 = cz + nz * half[axis];
                float ox = fx0 - U[0] * uh * us - V[0] * vh * vsgn, oy = fy0 - U[1] * uh * us - V[1] * vh * vsgn,
                        oz = fz0 - U[2] * uh * us - V[2] * vh * vsgn;
                float ux = U[0] * 2 * uh * us, uy = U[1] * 2 * uh * us, uz = U[2] * 2 * uh * us;
                float vx = V[0] * 2 * vh * vsgn, vy = V[1] * 2 * vh * vsgn, vz = V[2] * 2 * vh * vsgn;
                // The game's face shading, by the face's own direction in the world.
                float k = Math.abs(ny) > 0.7f ? (ny > 0f ? 1f : 0.5f) : Math.abs(nz) >= Math.abs(nx) ? 0.8f : 0.6f;
                int tint = lit(fx0, fy0, fz0, nx, ny, nz, cr * k, cg * k, cb * k);
                int nu = Math.max(1, Math.round(2 * uh / tile)), nv = Math.max(1, Math.round(2 * vh / tile));
                boolean top = ny > 0.7f, side = Math.abs(ny) < 0.3f;
                for (int j = 0; j < nv; j++) {
                    for (int i = 0; i < nu; i++) {
                        float ax = ox + ux * i / nu + vx * j / nv, ay = oy + uy * i / nu + vy * j / nv, az = oz + uz * i / nu + vz * j / nv;
                        face(ax, ay, az, ux / nu, uy / nu, uz / nu, vx / nv, vy / nv, vz / nv, slots[fi], 0, 0, 16, 16, tint, 0, false);
                        if (top && over >= 0) {
                            face(ax, ay, az, ux / nu, uy / nu, uz / nu, vx / nv, vy / nv, vz / nv, over, 0, 0, 16, 16,
                                    lit(fx0, fy0, fz0, nx, ny, nz, 0.94f, 0.96f, 1f), 0, true);
                        } else if (side && j == 0 && overSide >= 0) {
                            face(ax, ay, az, ux / nu, uy / nu, uz / nu, vx / nv, vy / nv, vz / nv, overSide, 0, 0, 16, 16,
                                    lit(fx0, fy0, fz0, nx, ny, nz, 0.94f * k, 0.96f * k, k), 0, true);
                        }
                    }
                }
            }
        }
    }

    /** A colour under the moon (the key light's colour) and the coloured lights near it - no direction shading of its own. */
    static int lit(float fx, float fy, float fz, float nx, float ny, float nz, float r, float g, float b) {
        return shade(fx, fy, fz, nx, ny, nz, r, g, b, 0f, true);
    }

    /** The same slot on every face. */
    void box(float cx, float cy, float cz, float[] X, float[] Y, float[] Z, float hx, float hy, float hz,
             int slot, int[][] rects, float cr, float cg, float cb, float glow, int glowRgb) {
        box(cx, cy, cz, X, Y, Z, hx, hy, hz, new int[]{slot, slot, slot, slot, slot, slot}, rects, cr, cg, cb, glow, glowRgb, -1, -1);
    }

    private static int snowTint(float fx, float fy, float fz, float nx, float ny, float nz) {
        return shade(fx, fy, fz, nx, ny, nz, 0.92f, 0.95f, 1f, 0f);
    }

    /** A face's light: the key light (the moon's colour), the coloured lights near it, towards its own by {@code glow}. */
    static int shade(float fx, float fy, float fz, float nx, float ny, float nz, float r, float g, float b, float glow) {
        return shade(fx, fy, fz, nx, ny, nz, r, g, b, glow, false);
    }

    static int shade(float fx, float fy, float fz, float nx, float ny, float nz, float r, float g, float b, float glow, boolean flat) {
        float lambert = Math.max(0f, nx * -0.4f + ny * 0.8f + nz * 0.45f);
        float k = (flat ? 1f : 0.55f + 0.45f * lambert) * (1f - Math.min(1f, glow));
        float fr = r * k * keyR, fg = g * k * keyG, fb = b * k * keyB;
        if (lights > 0) {
            float wsum = 0f, lr = 0f, lg = 0f, lb = 0f;
            for (int li = 0; li < lights; li++) {
                float[] l = LIGHTS[li];
                float dx = l[0] - fx, dy = l[1] - fy, dz = l[2] - fz, d = (float) Math.sqrt(dx * dx + dy * dy + dz * dz);
                if (d >= l[3]) continue;
                float fall = 1f - d / l[3];
                float face = d < 1e-3f ? 1f : Math.max(0f, 0.25f + 0.75f * (nx * dx + ny * dy + nz * dz) / d);
                float wgt = fall * fall * face * l[5];
                int rgb = Float.floatToRawIntBits(l[4]);
                wsum += wgt;
                lr += wgt * (rgb >> 16 & 255) / 255f;
                lg += wgt * (rgb >> 8 & 255) / 255f;
                lb += wgt * (rgb & 255) / 255f;
            }
            if (wsum > 0.005f) {
                float a = Math.min(0.55f, wsum);
                fr += (lr / wsum - fr) * a;
                fg += (lg / wsum - fg) * a;
                fb += (lb / wsum - fb) * a;
            }
        }
        return ch(fr) << 16 | ch(fg) << 8 | ch(fb);
    }

    static int ch(float v) {
        return Math.max(0, Math.min(255, Math.round(v * 255f)));
    }

    /** A plant as the game draws one: two upright quads crossed, its foot at (x, y, z); both sides drawn, cutout. */
    void cross(int slot, float x, float y, float z, float h, float sway, int rgb) {
        for (int k = 0; k < 2; k++) {
            float ang = (float) (Math.PI / 4 + k * Math.PI / 2);
            float dx = (float) Math.cos(ang) * h / 2f, dz = (float) Math.sin(ang) * h / 2f;
            int tint = shade(x, y + h / 2f, z, 0f, 1f, 0f, (rgb >> 16 & 255) / 255f, (rgb >> 8 & 255) / 255f, (rgb & 255) / 255f, 0f);
            face(x - dx + sway, y + h, z - dz, 2 * dx, 0f, 2 * dz, -sway, -h, 0f, slot, 0, 0, TW[slot], TH[slot], tint, 0, false);
        }
    }
}
