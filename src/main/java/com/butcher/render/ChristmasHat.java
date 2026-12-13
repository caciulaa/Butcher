package com.butcher.render;

import com.butcher.render.art.ChristmasArt;
import com.butcher.render.model.SantaHatMesh;

/**
 * The Santa hat ({@link SantaHatMesh#BOXES}) for the scenes that draw their own boxes through {@link ChopScene}'s box
 * renderer - Diana's creatures, the blaze, anything with a player-head-shaped head. Placed by the head's centre and its
 * own three axes, so it turns, tips and flies with whatever it sits on. Outline first, then the boxes far to near.
 */
final class ChristmasHat {
    private ChristmasHat() {}

    /**
     * @param x, y, z    the head's centre, world units
     * @param X, Y, Z    the head's axes (unit vectors; its face looks along +Z, its top along +Y)
     * @param scale      world units per head unit (a ChopScene head, 8 units across, is 1)
     */
    static void draw(ChopScene.Canvas c, float x, float y, float z, float[] X, float[] Y, float[] Z,
                     float scale, float alpha) {
        draw(c, x, y, z, X, Y, Z, scale, alpha, 1f, 1f, 1f);
    }

    /** The same, its colour multiplied by {@code tr, tg, tb} - a scene whose world goes cold or grey takes the hat with it. */
    static void draw(ChopScene.Canvas c, float x, float y, float z, float[] X, float[] Y, float[] Z,
                     float scale, float alpha, float tr, float tg, float tb) {
        if (alpha <= 0.01f) return;
        float[][] B = SantaHatMesh.BOXES;
        float[][] centre = new float[B.length][];
        Integer[] order = new Integer[B.length];
        for (int i = 0; i < B.length; i++) {
            float[] b = B[i];
            float lx = (b[0] + b[3] / 2f) * scale, ly = (b[1] + b[4] / 2f) * scale, lz = (b[2] + b[5] / 2f) * scale;
            centre[i] = new float[]{x + X[0] * lx + Y[0] * ly + Z[0] * lz, y + X[1] * lx + Y[1] * ly + Z[1] * lz,
                    z + X[2] * lx + Y[2] * ly + Z[2] * lz};
            order[i] = i;
        }
        java.util.Arrays.sort(order, (p, q) -> Float.compare(ChopScene.depth(centre[p][0], centre[p][1], centre[p][2]),
                ChopScene.depth(centre[q][0], centre[q][1], centre[q][2])));
        float ink = ChopScene.inkWidth;
        ChopScene.inkWidth = Math.max(1.5f, ChopScene.size / 3f);
        for (int pass = 0; pass < 2; pass++) {
            for (int i : order) {
                float[] b = B[i], p = centre[i];
                int[] rect = {(int) b[6], (int) b[7], (int) b[8], (int) b[9]};
                ChopScene.boxAxes(p[0], p[1], p[2], X, Y, Z, b[3] / 2f * scale, b[4] / 2f * scale, b[5] / 2f * scale,
                        ChopScene.all(ChristmasArt.TEX_SANTA_HAT), new int[][]{rect, rect, rect, rect, rect, rect},
                        tr, tg, tb, 0f, alpha, c);
            }
            ChopScene.inkWidth = 0f;
        }
        ChopScene.inkWidth = ink;
    }

    /** The axes of a head turned by {@code yaw} about the vertical, then tipped by {@code roll} about its own Z. */
    static float[][] axes(float yaw, float roll) {
        float cy = (float) Math.cos(yaw), sy = (float) Math.sin(yaw), cr = (float) Math.cos(roll), sr = (float) Math.sin(roll);
        float[] X0 = {cy, 0f, -sy}, Y0 = {0f, 1f, 0f}, Z0 = {sy, 0f, cy};
        float[] X = {X0[0] * cr + Y0[0] * sr, X0[1] * cr + Y0[1] * sr, X0[2] * cr + Y0[2] * sr};
        float[] Y = {Y0[0] * cr - X0[0] * sr, Y0[1] * cr - X0[1] * sr, Y0[2] * cr - X0[2] * sr};
        return new float[][]{X, Y, Z0};
    }
}
