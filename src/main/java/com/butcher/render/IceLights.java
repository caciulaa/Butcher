package com.butcher.render;

import com.butcher.render.model.BulbMesh;
import com.butcher.render.model.Mesh;
import com.butcher.render.model.ModelProjection;
import com.butcher.render.model.ThawMeshes;

/**
 * Christmas lights strung round the Vanguard's ice block ({@link com.butcher.Seasonal}): two garlands, each drooping
 * between the points it is hung from, laid on the ice's own surface ({@link ThawMeshes#surface}) and turned with the
 * block. Real 3D: a thin wire of boxes and {@link BulbMesh} bulbs hanging off it, in the block's own model space, so they
 * turn and shade with it - nothing flat over the 3D (the user, 0.4.42). Only what is on the side facing the camera is
 * handed out - the ice is in the way of the rest. Pure: the screen hands it a {@link Sink} (its MeshRenderer).
 */
public final class IceLights {
    private IceLights() {}

    /** Per garland: the height it is hung at, how far it tilts round the block and where, its hooks, its droop. */
    private static final float[][] STRANDS = {
            {8.6f, 3.0f, -0.8f, 7f, 2.2f},
            {-3.0f, 2.6f, 2.2f, 8f, 1.9f},
    };
    private static final int SAMPLES = 180, BULBS = 24;
    /** The wire is a piece every this many samples. */
    private static final int WIRE_STEP = 3;
    /** How far off the ice the wire runs; how wide a bulb's glass is; how thick the wire is (model units). */
    private static final float LIFT = 0.35f, BULB = 0.75f, WIRE = 0.16f;
    /** How often the chase moves on, ms. */
    private static final long CHASE_MS = 420;

    private static float[][][] wire, bulbs;
    private static Mesh[][] pieces;

    /** Where the lights go: a model, placed at (x, y, z) in the block's space. */
    public interface Sink {
        void add(Mesh mesh, float x, float y, float z);
    }

    private static synchronized void build() {
        if (wire != null) return;
        float[][][] w = new float[STRANDS.length][SAMPLES][];
        float[][][] b = new float[STRANDS.length][BULBS][];
        Mesh[][] m = new Mesh[STRANDS.length][SAMPLES / WIRE_STEP];
        for (int s = 0; s < STRANDS.length; s++) {
            for (int i = 0; i < SAMPLES; i++) w[s][i] = at(s, Math.PI * 2 * i / SAMPLES, LIFT);
            for (int i = 0; i < BULBS; i++) b[s][i] = at(s, Math.PI * 2 * (i + 0.5) / BULBS, LIFT + BULB * 0.5f);
            for (int i = 0; i < m[s].length; i++) {
                float[] p = w[s][i * WIRE_STEP], q = w[s][((i + 1) * WIRE_STEP) % SAMPLES];
                m[s][i] = BulbMesh.wire(p, q, WIRE, new float[]{p[3], p[4], p[5]});
            }
        }
        bulbs = b;
        pieces = m;
        wire = w;
    }

    /** Garland {@code s} at {@code angle} round the block: a point on the ice, pushed {@code out}, and its normal. */
    private static float[] at(int s, double angle, float out) {
        float[] g = STRANDS[s];
        double hooks = angle * g[3] / (Math.PI * 2);
        float f = (float) (hooks - Math.floor(hooks));
        float y = g[0] + g[1] * (float) Math.sin(angle + g[2]) - g[4] * 4f * f * (1f - f);
        float[] p = ThawMeshes.surface(y, angle);
        return new float[]{p[0] + p[3] * out, p[1] + p[4] * out, p[2] + p[5] * out, p[3], p[4], p[5]};
    }

    /**
     * Hands out the lights on the side of the block facing {@code cam}.
     *
     * @param dead  0..1: how many of the bulbs have gone out (the Thaw's loss dulls the ice; its lights die with it)
     */
    public static void draw(Sink f, ModelProjection.Camera cam, long t, float dead) {
        build();
        double yaw = Math.toRadians(cam.yawDeg()), pitch = Math.toRadians(cam.pitchDeg());
        float sy = (float) Math.sin(yaw), cy = (float) Math.cos(yaw);
        float sp = (float) Math.sin(pitch), cp = (float) Math.cos(pitch);
        long step = t / CHASE_MS;
        for (int s = 0; s < STRANDS.length; s++) {
            for (int i = 0; i < pieces[s].length; i++) {
                float[] p = wire[s][i * WIRE_STEP], q = wire[s][((i + 1) * WIRE_STEP) % SAMPLES];
                if (pieces[s][i] == null || !facing(p, sy, cy, sp, cp) || !facing(q, sy, cy, sp, cp)) continue;
                f.add(pieces[s][i], 0f, 0f, 0f);
            }
            for (int i = 0; i < BULBS; i++) {
                float[] p = bulbs[s][i];
                if (!facing(p, sy, cy, sp, cp)) continue;
                int k = i + s;
                boolean out = dead > 0f && dead >= frac(k);
                boolean lit = !out && (k + step) % 4 != 0;
                // Hung from the wire: its cap's top on it.
                f.add(BulbMesh.mesh(k, lit, BULB), p[0], p[1] + BULB * 0.2f, p[2]);
            }
        }
    }

    /** Whether a point's facet faces the camera - the test ModelProjection culls with. */
    private static boolean facing(float[] p, float sy, float cy, float sp, float cp) {
        float nz1 = -p[3] * sy + p[5] * cy;
        return -p[4] * sp + nz1 * cp > 0.02f;
    }

    /** A fixed fraction 0..1 for bulb {@code k}: when it goes out. */
    private static float frac(int k) {
        long h = k * 0x9E3779B97F4A7C15L ^ 0x2545F4914F6CDD1DL;
        h ^= h >>> 31;
        h *= 0xBF58476D1CE4E5B9L;
        h ^= h >>> 29;
        return (h & 0xFFFF) / 65536f;
    }
}
