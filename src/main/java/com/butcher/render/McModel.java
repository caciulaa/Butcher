package com.butcher.render;

import java.util.ArrayList;
import java.util.List;

/**
 * Minecraft's entity models drawn box by box, as the game builds them: parts hung from pivots and turned Z, Y, X
 * ({@code PartPose}), cubes at the game's texture offsets ({@code CubeListBuilder}). For the models a scene borrows
 * whole - the Ender Dragon, the Wither.
 *
 * <p>Model space is the game's: +y down, the front -z, sixteen units a block. A model is put into the scene at an
 * origin with three scene axes - the model's +x, its up (-y) and its front (-z) - and a scale. Its cubes are gathered,
 * then drawn back to front: their outlines first (one silhouette round the whole model), then the cubes.
 */
final class McModel {
    private final List<Cube> cubes = new ArrayList<>();
    String tex;
    float ox, oy, oz, ws = 1f;
    float[] X = {1f, 0f, 0f}, U = {0f, 1f, 0f}, F = {0f, 0f, 1f};
    float r = 1f, g = 1f, b = 1f, glow, alpha = 1f;

    /** A part's frame in model space: a turn (rows) and where its pivot is. */
    static final class Pose {
        final float[] m = new float[9], t = new float[3];
    }

    private static final class Cube {
        float cx, cy, cz, hx, hy, hz, depth;
        float[] X, Y, Z;
        int[][] rects;
        String tex;
    }

    /**
     * Puts the model's origin at (x, y, z), its front turned {@code yaw} about the scene's up from +z (towards the
     * camera), then raised {@code pitch} (nose up), then banked {@code roll}; {@code ws} scene units a model unit.
     */
    McModel at(float x, float y, float z, float yaw, float pitch, float roll, float ws) {
        ox = x;
        oy = y;
        oz = z;
        this.ws = ws;
        float cy = (float) Math.cos(yaw), sy = (float) Math.sin(yaw);
        float[] f = {sy, 0f, cy}, u = {0f, 1f, 0f};
        // Pitch: the front and up turned about the side.
        float cp = (float) Math.cos(pitch), sp = (float) Math.sin(pitch);
        float[] f2 = {f[0] * cp + u[0] * sp, f[1] * cp + u[1] * sp, f[2] * cp + u[2] * sp};
        float[] u2 = {u[0] * cp - f[0] * sp, u[1] * cp - f[1] * sp, u[2] * cp - f[2] * sp};
        float[] x2 = SlayerScene.cross(u2, f2);
        // Roll: the side and up turned about the front.
        float cr = (float) Math.cos(roll), sr = (float) Math.sin(roll);
        X = new float[]{x2[0] * cr + u2[0] * sr, x2[1] * cr + u2[1] * sr, x2[2] * cr + u2[2] * sr};
        U = new float[]{u2[0] * cr - x2[0] * sr, u2[1] * cr - x2[1] * sr, u2[2] * cr - x2[2] * sr};
        F = f2;
        return this;
    }

    McModel tint(float r, float g, float b, float glow, float alpha) {
        this.r = r;
        this.g = g;
        this.b = b;
        this.glow = glow;
        this.alpha = alpha;
        return this;
    }

    static Pose root() {
        Pose p = new Pose();
        p.m[0] = p.m[4] = p.m[8] = 1f;
        return p;
    }

    /** A child part: its pivot at (px, py, pz) in its parent's frame, turned (xr, yr, zr) - the game's Z, then Y, then X. */
    static Pose child(Pose parent, float px, float py, float pz, float xr, float yr, float zr) {
        Pose p = new Pose();
        float[] m = parent.m;
        p.t[0] = parent.t[0] + m[0] * px + m[1] * py + m[2] * pz;
        p.t[1] = parent.t[1] + m[3] * px + m[4] * py + m[5] * pz;
        p.t[2] = parent.t[2] + m[6] * px + m[7] * py + m[8] * pz;
        float cx = (float) Math.cos(xr), sx = (float) Math.sin(xr), cy = (float) Math.cos(yr), sy = (float) Math.sin(yr),
                cz = (float) Math.cos(zr), sz = (float) Math.sin(zr);
        // Rz * Ry * Rx.
        float[] r = {
                cz * cy, cz * sy * sx - sz * cx, cz * sy * cx + sz * sx,
                sz * cy, sz * sy * sx + cz * cx, sz * sy * cx - cz * sx,
                -sy, cy * sx, cy * cx};
        for (int i = 0; i < 3; i++) {
            for (int j = 0; j < 3; j++) {
                p.m[i * 3 + j] = m[i * 3] * r[j] + m[i * 3 + 1] * r[3 + j] + m[i * 3 + 2] * r[6 + j];
            }
        }
        return p;
    }

    /** A point in a part's frame, in model space. */
    static float[] point(Pose p, float x, float y, float z) {
        float[] m = p.m;
        return new float[]{p.t[0] + m[0] * x + m[1] * y + m[2] * z, p.t[1] + m[3] * x + m[4] * y + m[5] * z, p.t[2] + m[6] * x + m[7] * y + m[8] * z};
    }

    /** A model-space point in the scene. */
    float[] scene(float[] q) {
        float a = q[0] * ws, b = -q[1] * ws, c = -q[2] * ws;
        return new float[]{ox + a * X[0] + b * U[0] + c * F[0], oy + a * X[1] + b * U[1] + c * F[1], oz + a * X[2] + b * U[2] + c * F[2]};
    }

    private float[] dir(float x, float y, float z) {
        return new float[]{x * X[0] - y * U[0] - z * F[0], x * X[1] - y * U[1] - z * F[1], x * X[2] - y * U[2] - z * F[2]};
    }

    /** A cube of the part at {@code p}: corner (x0, y0, z0), size (sx, sy, sz), its texture at (u, v). A flat one is a membrane. */
    void cube(Pose p, float x0, float y0, float z0, int sx, int sy, int sz, int u, int v) {
        cube(p, x0, y0, z0, sx, sy, sz, u, v, tex);
    }

    void cube(Pose p, float x0, float y0, float z0, int sx, int sy, int sz, int u, int v, String tex) {
        Cube q = new Cube();
        float[] c = scene(point(p, x0 + sx / 2f, y0 + sy / 2f, z0 + sz / 2f));
        q.cx = c[0];
        q.cy = c[1];
        q.cz = c[2];
        float[] m = p.m;
        q.X = dir(m[0], m[3], m[6]);
        float[] ay = dir(m[1], m[4], m[7]), az = dir(m[2], m[5], m[8]);
        q.Y = new float[]{-ay[0], -ay[1], -ay[2]};
        q.Z = new float[]{-az[0], -az[1], -az[2]};
        q.hx = sx / 2f * ws;
        q.hy = Math.max(sy / 2f * ws, 0.0005f);
        q.hz = sz / 2f * ws;
        q.rects = SlayerScene.uv(u, v, sx, sy, sz);
        if (sy == 0) {
            q.rects[0] = q.rects[1] = q.rects[4] = q.rects[5] = null;
        }
        q.tex = tex;
        q.depth = ChopScene.depth(q.cx, q.cy, q.cz);
        cubes.add(q);
    }

    /** Rim lights for the next {@link #flush}: {dx, dy, rgb as bits, alpha} each. */
    private final List<float[]> rims = new ArrayList<>();
    private static final int[] WHITE_RECT = {0, 0, 4, 4};

    /**
     * A rim light on the next flush: the model's own shape in {@code rgb}, shifted (dx, dy) pixels and drawn under it,
     * so a sliver of that colour shows along the edges on that side, inside its outline - light from behind it.
     */
    McModel rim(float dx, float dy, int rgb, float alpha) {
        if (alpha > 0.02f) rims.add(new float[]{dx, dy, Float.intBitsToFloat(rgb & 0xFFFFFF), alpha});
        return this;
    }

    /** Draws what has been gathered, back to front, its outline first ({@code ink}), and forgets it. */
    void flush(ChopScene.Canvas c, boolean ink, boolean inkFour) {
        cubes.sort((p, q) -> Float.compare(p.depth, q.depth));
        if (ink) {
            ChopScene.inkWidth = SlayerScene.ink();
            boolean before = ChopScene.inkFour;
            ChopScene.inkFour = inkFour;
            for (Cube q : cubes) {
                ChopScene.boxAxes(q.cx, q.cy, q.cz, q.X, q.Y, q.Z, q.hx, q.hy, q.hz, SlayerScene.six(q.tex), q.rects, 1f, 1f, 1f, 0f, alpha, c);
            }
            ChopScene.inkFour = before;
            ChopScene.inkWidth = 0f;
        }
        if (!rims.isEmpty()) {
            // Flat colour: the scene's lights would draw it towards theirs, and it is a light itself.
            int lights = ChopScene.lightCount;
            ChopScene.lightCount = 0;
            float sx = ChopScene.sx0, sy = ChopScene.sy0;
            String[] white = SlayerScene.six(SlayerScene.WHITE);
            for (float[] rim : rims) {
                int rgb = Float.floatToRawIntBits(rim[2]);
                float rr = (rgb >> 16 & 255) / 255f, gg = (rgb >> 8 & 255) / 255f, bb = (rgb & 255) / 255f;
                ChopScene.sx0 = sx + rim[0];
                ChopScene.sy0 = sy + rim[1];
                for (Cube q : cubes) {
                    int[][] rects = new int[6][];
                    for (int f = 0; f < 6; f++) rects[f] = q.rects[f] == null ? null : WHITE_RECT;
                    ChopScene.boxAxes(q.cx, q.cy, q.cz, q.X, q.Y, q.Z, q.hx, q.hy, q.hz, white, rects, rr, gg, bb, 0.2f, rim[3] * alpha, c);
                }
            }
            ChopScene.sx0 = sx;
            ChopScene.sy0 = sy;
            ChopScene.lightCount = lights;
            rims.clear();
        }
        for (Cube q : cubes) {
            ChopScene.boxAxes(q.cx, q.cy, q.cz, q.X, q.Y, q.Z, q.hx, q.hy, q.hz, SlayerScene.six(q.tex), q.rects, r, g, b, glow, alpha, c);
        }
        cubes.clear();
    }

    // ================================================================== the Ender Dragon

    /**
     * The Ender Dragon as {@code EnderDragonModel} builds it, flying: {@code flap} the wingbeat (0..1 a beat, as the
     * game's flap time), {@code sway} the neck's and tail's slow swing, {@code jaw} how far its mouth is open (radians),
     * {@code rise} how much its neck lifts its head (radians). Texture {@link #tex}; the eyes' layer at {@code eyes}
     * (null for none) is gathered too, drawn by the caller's second flush.
     */
    void dragon(float flap, float sway, float jaw, float rise) {
        Pose root = root();
        float f = flap * (float) Math.PI * 2f;
        // The neck: five segments of ten, each turned a little more, from the body's front.
        float nx = 0f, ny = 20f, nz = -12f;
        float pitch = 0f, yaw = 0f;
        for (int i = 0; i < 5; i++) {
            pitch = -rise * (0.5f + 0.15f * i) + 0.06f * (float) Math.sin(sway + i * 0.7f);
            yaw = 0.08f * (float) Math.sin(sway * 0.7f + i * 0.5f);
            Pose seg = child(root, nx, ny, nz, pitch, yaw, 0f);
            cube(seg, -5f, -5f, -5f, 10, 10, 10, 192, 104);
            cube(seg, -1f, -9f, -3f, 2, 4, 6, 48, 0);
            float[] nxt = point(seg, 0f, 0f, -10f);
            nx = nxt[0];
            ny = nxt[1];
            nz = nxt[2];
        }
        Pose head = child(root, nx, ny + 0f, nz, pitch * 0.5f + 0.15f, yaw, 0f);
        cube(head, -6f, -1f, -24f, 12, 5, 16, 176, 44);
        cube(head, -8f, -8f, -10f, 16, 16, 16, 112, 30);
        cube(head, -5f, -12f, -4f, 2, 4, 6, 0, 0);
        cube(head, -5f, -3f, -22f, 2, 2, 4, 112, 0);
        cube(head, 3f, -12f, -4f, 2, 4, 6, 0, 0);
        cube(head, 3f, -3f, -22f, 2, 2, 4, 112, 0);
        Pose jawP = child(head, 0f, 4f, -8f, jaw, 0f, 0f);
        cube(jawP, -6f, 0f, -16f, 12, 4, 16, 176, 65);
        headPose = head;
        // The body, rolling a little with the beat.
        Pose body = child(root, 0f, 3f, 8f, 0f, 0f, 0.06f * (float) Math.sin(f));
        cube(body, -12f, 1f, -16f, 24, 24, 64, 0, 0);
        for (int z = -10; z <= 30; z += 20) cube(body, -1f, -5f, z, 2, 6, 12, 220, 53);
        // The wings, as the game beats them.
        float wx = 0.125f - (float) Math.cos(f) * 0.2f, wy = -0.25f, wz = -((float) Math.sin(f) + 0.125f) * 0.8f;
        float tz = ((float) Math.sin(f + 2f) + 0.5f) * 0.75f;
        Pose lw = child(body, 12f, 2f, -6f, wx, wy, wz);
        cube(lw, 0f, -4f, -4f, 56, 8, 8, 112, 88);
        cube(lw, 0f, 0f, 2f, 56, 0, 56, -56, 88);
        Pose lt = child(lw, 56f, 0f, 0f, 0f, 0f, tz);
        cube(lt, 0f, -2f, -2f, 56, 4, 4, 112, 136);
        cube(lt, 0f, 0f, 2f, 56, 0, 56, -56, 144);
        Pose rw = child(body, -12f, 2f, -6f, wx, -wy, -wz);
        cube(rw, -56f, -4f, -4f, 56, 8, 8, 112, 88);
        cube(rw, -56f, 0f, 2f, 56, 0, 56, -56, 88);
        Pose rt = child(rw, -56f, 0f, 0f, 0f, 0f, -tz);
        cube(rt, -56f, -2f, -2f, 56, 4, 4, 112, 136);
        cube(rt, -56f, 0f, 2f, 56, 0, 56, -56, 144);
        // The legs, tucked as it flies.
        float tuck = 0.1f * (float) Math.sin(f);
        for (int s = -1; s <= 1; s += 2) {
            Pose fl = child(body, 12f * s, 17f, -6f, 1.3f + tuck, 0f, 0f);
            cube(fl, -4f, -4f, -4f, 8, 24, 8, 112, 104);
            Pose ft = child(fl, 0f, 20f, -1f, -0.5f, 0f, 0f);
            cube(ft, -3f, -1f, -3f, 6, 24, 6, 226, 138);
            Pose ff = child(ft, 0f, 23f, 0f, 0.75f, 0f, 0f);
            cube(ff, -4f, 0f, -12f, 8, 4, 16, 144, 104);
            Pose hl = child(body, 16f * s, 13f, 34f, 1.0f + tuck * 0.5f, 0f, 0f);
            cube(hl, -8f, -4f, -8f, 16, 32, 16, 0, 0);
            Pose ht = child(hl, 0f, 32f, -4f, 0.5f, 0f, 0f);
            cube(ht, -6f, -2f, 0f, 12, 32, 12, 196, 0);
            Pose hf = child(ht, 0f, 31f, 4f, 0.75f, 0f, 0f);
            cube(hf, -9f, 0f, -20f, 18, 6, 24, 112, 0);
        }
        // The tail: twelve segments back from the body, swinging.
        float tx = 0f, ty = 10f, tzz = 60f;
        for (int i = 0; i < 12; i++) {
            float k = (i + 1) / 12f;
            float ty0 = 0.22f * k * (float) Math.sin(sway - i * 0.45f);
            float tp = -0.04f + 0.05f * (float) Math.sin(sway * 0.8f - i * 0.4f);
            Pose seg = child(root, tx, ty, tzz, tp, ty0, 0f);
            cube(seg, -5f, -5f, -5f, 10, 10, 10, 192, 104);
            cube(seg, -1f, -9f, -3f, 2, 4, 6, 48, 0);
            float[] nxt = point(seg, 0f, 0f, 10f);
            tx = nxt[0];
            ty = nxt[1];
            tzz = nxt[2];
        }
    }

    /** The dragon's head's frame, from the last {@link #dragon}: its eyes are on the upper head's front. */
    Pose headPose;

    // ================================================================== the Wither

    /**
     * The Wither as {@code WitherBossModel} builds it, with four heads on a long shoulder bar - one for each of the
     * Wither Lords: two small ones outside (the side heads' texture), two big ones inside (the centre head's).
     * {@code age} its ticks (the ribcage and tail breathe with it), {@code look[i]} each head's {pitch, yaw}.
     * {@link #heads} holds the heads' frames afterwards, outer left first.
     */
    void wither(float age, float[][] look) {
        Pose root = root();
        // The shoulders: two lengths of the bar.
        cube(root, -14f, 3.9f, -0.5f, 14, 3, 3, 0, 16);
        cube(root, 0f, 3.9f, -0.5f, 14, 3, 3, 6, 16);
        float rx = (0.065f + 0.05f * (float) Math.cos(age * 0.1f)) * (float) Math.PI;
        Pose rib = child(root, -2f, 6.9f, -0.5f, rx, 0f, 0f);
        cube(rib, 0f, 0f, 0f, 3, 10, 3, 0, 22);
        for (float y : new float[]{1.5f, 4f, 6.5f}) cube(rib, -4f, y, 0.5f, 11, 2, 2, 24, 22);
        Pose tail = child(root, -2f, 6.9f + (float) Math.cos(rx) * 10f, -0.5f + (float) Math.sin(rx) * 10f,
                (0.265f + 0.1f * (float) Math.cos(age * 0.1f)) * (float) Math.PI, 0f, 0f);
        cube(tail, 0f, 0f, 0f, 3, 6, 3, 12, 22);
        for (int i = 0; i < 4; i++) {
            boolean big = i == 1 || i == 2;
            float hx = HEAD_X[i], hy = big ? 0f : 3f;
            Pose hp = child(root, hx, hy, 0f, look[i][0], look[i][1], 0f);
            if (big) cube(hp, -4f, -4f, -4f, 8, 8, 8, 0, 0);
            else cube(hp, -3f, -3f, -3f, 6, 6, 6, 32, 0);
            heads[i] = hp;
        }
    }

    /** The four heads' pivots across the bar, and their frames after {@link #wither}. */
    static final float[] HEAD_X = {-9f, -4.1f, 4.1f, 9f};
    final Pose[] heads = new Pose[4];
}
