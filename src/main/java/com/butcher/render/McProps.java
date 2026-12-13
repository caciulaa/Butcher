package com.butcher.render;

/**
 * Scenery out of the game's own textures, for filling a cutscene's ground: trees of log and leaf blocks, plants as
 * the game draws them (two quads crossed), things lying flat (a lily pad, a bone). Leaves, ferns and lily pads come
 * grey in the game's files and are tinted by biome; these take the game's own tints ({@link #SPRUCE_LEAVES}...).
 */
final class McProps {
    private McProps() {}

    /** The game's foliage colours: spruce's and mangrove's are fixed, the rest are a plains/swamp guess. */
    static final int SPRUCE_LEAVES = 0x619961, MANGROVE_LEAVES = 0x92C648, LILY_PAD = 0x208030, GRASS = 0x79A64A, SWAMP_GRASS = 0x6A7039;

    static final int[] TILE = {0, 0, 16, 16};
    static final int[][] TILES = {TILE, TILE, TILE, TILE, TILE, TILE};

    static float r(int rgb) { return ((rgb >> 16) & 255) / 255f; }
    static float g(int rgb) { return ((rgb >> 8) & 255) / 255f; }
    static float b(int rgb) { return (rgb & 255) / 255f; }

    /** A block-sized box (or any box) with one texture all round, outlined, tinted {@code rgb} times {@code k}. */
    static void block(ChopScene.Canvas c, String tex, float x, float y, float z, float hx, float hy, float hz, float yaw, int rgb, float k, float alpha) {
        SlayerScene.inked(x, y, z, 0f, yaw, 0f, hx, hy, hz, tex, SlayerScene.scaled(hx, hy, hz, Math.round(x * 7 + z * 13)),
                r(rgb) * k, g(rgb) * k, b(rgb) * k, alpha, c);
    }

    /**
     * A spruce as the game grows one: a log trunk and stepped layers of leaves narrowing to the top. {@code s} is a
     * block's size in the scene.
     */
    static void spruce(ChopScene.Canvas c, String log, String logTop, String leaves, float x, float z, int height, float s, float shade, float alpha) {
        float trunkH = height * s;
        String[] wood = {log, log, logTop, logTop, log, log};
        ChopScene.inkWidth = SlayerScene.ink();
        ChopScene.box(x, trunkH / 2f, z, 0f, 0f, 0f, s / 2f * 1.02f, trunkH / 2f, s / 2f * 1.02f, wood, TILES, 1f, 1f, 1f, 0f, alpha, c);
        ChopScene.inkWidth = 0f;
        ChopScene.box(x, trunkH / 2f, z, 0f, 0f, 0f, s / 2f, trunkH / 2f, s / 2f, wood, TILES, 0.7f * shade, 0.62f * shade, 0.56f * shade, 0f, alpha, c);
        // Layers from the bottom up: wide, narrower, wide again a little less - the spruce's ragged cone.
        int[] widths = height >= 9 ? new int[]{5, 3, 4, 2, 3, 1} : new int[]{3, 2, 3, 1};
        float y = s * 2.5f;
        for (int i = 0; i < widths.length; i++) {
            float half = widths[i] * s / 2f;
            float layerY = y + i * s;
            if (layerY > trunkH + s) break;
            float k = shade * (0.78f + 0.05f * i);
            SlayerScene.inked(x, layerY, z, 0f, 0f, 0f, half, s / 2f, half, leaves, SlayerScene.scaled(half, s / 2f, half, i + 3),
                    r(SPRUCE_LEAVES) * k, g(SPRUCE_LEAVES) * k, b(SPRUCE_LEAVES) * k, alpha, c);
        }
        // Its tip: one leaf block on top.
        float tip = Math.min(y + widths.length * s, trunkH + s);
        SlayerScene.inked(x, tip, z, 0f, 0f, 0f, s / 2f, s / 2f, s / 2f, leaves, TILES, r(SPRUCE_LEAVES) * shade, g(SPRUCE_LEAVES) * shade,
                b(SPRUCE_LEAVES) * shade, alpha, c);
    }

    /**
     * A mangrove as the bayou's: its roots arching out of the water, a leaning trunk, a broad flat crown of leaves.
     */
    static void mangrove(ChopScene.Canvas c, String log, String logTop, String roots, String leaves, float x, float z, float s, float shade,
                         float alpha) {
        String[] wood = {log, log, logTop, logTop, log, log};
        // The roots: a cluster of root blocks round the foot, half out of the water.
        float[][] rootAt = {{0f, 0f}, {-1f, 0.4f}, {1f, -0.3f}, {0.2f, 1f}, {-0.4f, -1f}};
        for (float[] ra : rootAt) {
            ChopScene.box(x + ra[0] * s, s * 0.45f, z + ra[1] * s, 0f, 0f, 0f, s / 2f, s / 2f, s / 2f, SlayerScene.six(roots), TILES,
                    0.62f * shade, 0.5f * shade, 0.42f * shade, 0f, alpha, c);
        }
        float trunkH = 5f * s;
        ChopScene.inkWidth = SlayerScene.ink();
        ChopScene.box(x, s + trunkH / 2f, z, 0f, 0f, 0.06f, s / 2f * 1.02f, trunkH / 2f, s / 2f * 1.02f, wood, TILES, 1f, 1f, 1f, 0f, alpha, c);
        ChopScene.inkWidth = 0f;
        ChopScene.box(x, s + trunkH / 2f, z, 0f, 0f, 0.06f, s / 2f, trunkH / 2f, s / 2f, wood, TILES, 0.72f * shade, 0.55f * shade, 0.5f * shade, 0f, alpha, c);
        // The crown: wide and flat, a smaller one on top.
        float top = s + trunkH;
        int lr = MANGROVE_LEAVES;
        SlayerScene.inked(x - 0.3f * s, top, z, 0f, 0.2f, 0f, 3.5f * s, s * 0.9f, 3f * s, leaves, SlayerScene.scaled(3.5f * s, s * 0.9f, 3f * s, 4),
                r(lr) * 0.8f * shade, g(lr) * 0.8f * shade, b(lr) * 0.8f * shade, alpha, c);
        SlayerScene.inked(x + 0.2f * s, top + 1.4f * s, z - 0.3f * s, 0f, -0.15f, 0f, 2.2f * s, s * 0.6f, 2f * s, leaves,
                SlayerScene.scaled(2.2f * s, s * 0.6f, 2f * s, 6), r(lr) * 0.9f * shade, g(lr) * 0.9f * shade, b(lr) * 0.9f * shade, alpha, c);
    }

    /** A plant as the game draws one: two upright quads crossed at its middle, its foot at (x, y, z), {@code h} tall. */
    static void cross(ChopScene.Canvas c, String tex, float x, float y, float z, float h, float sway, int rgb, float alpha) {
        if (alpha <= 0.02f) return;
        int col = ChopScene.alpha(alpha * ChopScene.sceneAlpha) | (rgb & 0xFFFFFF);
        for (int k = 0; k < 2; k++) {
            float ang = (float) (Math.PI / 4 + k * Math.PI / 2);
            float dx = (float) Math.cos(ang) * h / 2f, dz = (float) Math.sin(ang) * h / 2f;
            // Top-left corner, u along the quad, v down to the foot (the top leans with the sway).
            ChopScene.worldQuad(tex, TILE, x - dx + sway, y + h, z - dz, 2 * dx, 0f, 2 * dz, -sway, -h, 0f, col, c);
        }
    }

    /** A texture lying flat on the ground (a lily pad, a bone), centred at (x, y, z), turned {@code ang} about upright. */
    static void flat(ChopScene.Canvas c, String tex, float x, float y, float z, float half, float ang, int rgb, float alpha) {
        if (alpha <= 0.02f) return;
        float cs = (float) Math.cos(ang), sn = (float) Math.sin(ang);
        float ux = cs * 2 * half, uz = sn * 2 * half, vx = -sn * 2 * half, vz = cs * 2 * half;
        int col = ChopScene.alpha(alpha * ChopScene.sceneAlpha) | (rgb & 0xFFFFFF);
        ChopScene.worldQuad(tex, TILE, x - ux / 2f - vx / 2f, y, z - uz / 2f - vz / 2f, ux, 0f, uz, vx, 0f, vz, col, c);
    }
}
