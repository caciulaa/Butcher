package com.butcher.render.model;

/**
 * A Santa hat for a player head ({@link PlayerHeadMesh}: eight units, centred on the origin, its face on +Z) - Christmas
 * ({@link com.butcher.Seasonal}). Stacked boxes narrowing as they climb, the tip flopping over the back of the head with
 * the bobble hanging off it, and a band of fur round the bottom that sits over the head's hat layer. Drawn with
 * {@link com.butcher.render.art.ChristmasArt#santaHat()}: felt in the sheet's top half, fur in the bottom.
 */
public final class SantaHatMesh {
    private SantaHatMesh() {}

    private static final int FELT = 0, FUR = 16;

    /**
     * The boxes, in head units: {x, y, z, w, h, d, u0, v0, uw, vh} - the minimum corner, the size, and the patch of the
     * sheet every face of it shows. The scenes that draw boxes themselves ({@link com.butcher.render.ChristmasHat}) read
     * the same table, so the hat is one shape everywhere.
     */
    public static final float[][] BOXES = {
            // The fur band, just wider than the head's hat layer (4.5 a side), over its top edge.
            {-5f, 3.6f, -5f, 10f, 2f, 10f, 0, FUR, 10, 2},
            // The felt, narrowing and leaning back as it climbs.
            {-4f, 5.6f, -4.4f, 8f, 2.6f, 8f, 0, FELT, 8, 3},
            {-3f, 8.2f, -4.4f, 6f, 2.4f, 6f, 9, FELT, 6, 2},
            {-2f, 10.6f, -5f, 4f, 2f, 4f, 16, FELT, 4, 2},
            // The tip, flopped over the back.
            {-1.25f, 11.4f, -7.2f, 2.5f, 2f, 3f, 21, FELT, 3, 2},
            // The bobble, hanging off it.
            {-1.5f, 9.6f, -9.6f, 3f, 3f, 3f, 12, FUR + 4, 3, 3},
    };

    public static Mesh build() {
        BoxMesh m = new BoxMesh(32, 32);
        for (float[] b : BOXES) {
            m.boxFlat(b[0], b[1], b[2], b[3], b[4], b[5], (int) b[6], (int) b[7], (int) b[8], (int) b[9]);
        }
        return m.build();
    }
}
