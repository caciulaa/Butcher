package com.butcher.render.model;

/**
 * A Christmas light bulb as a real 3D model, in the scene with whatever it hangs on, turned and shaded as that is: a
 * dark metal cap, a glass body and a smaller glass tip - three boxes, hanging down from its hook at the origin. Never
 * a sprite (the user, 0.4.42: nothing flat on something 3D). The Vanguard's ice ({@link com.butcher.render.IceLights})
 * uses it. Its sheet is {@link com.butcher.render.art.ChristmasArt#bulbSheet()}.
 */
public final class BulbMesh {
    private BulbMesh() {}

    /** Red, green, blue, gold. */
    public static final int[] COLOURS = {0xE8302A, 0x2FBF4F, 0x3A6BEA, 0xF5C531};
    public static final int TEX = 16;
    /** The cap's 2 x 2 and the wire's one texel. */
    public static final int[] CAP = {0, 0, 2, 2}, WIRE = {2, 0, 1, 1};

    /** Colour {@code c}'s 3 x 3 of glass, lit or not. */
    public static int[] glassRect(int c, boolean lit) {
        return new int[]{c * 4, 4 + (lit ? 0 : 4), 3, 3};
    }

    /**
     * The bulb's boxes, {x, y, z, w, h, d, u0, v0, uw, vh}, for a glass 1 wide: the cap from the hook down, the body, the
     * tip. Scale them to the scene.
     */
    public static float[][] boxes(int colour, boolean lit) {
        int[] g = glassRect(Math.floorMod(colour, COLOURS.length), lit);
        return new float[][]{
                {-0.34f, -0.5f, -0.34f, 0.68f, 0.5f, 0.68f, CAP[0], CAP[1], CAP[2], CAP[3]},
                {-0.5f, -1.75f, -0.5f, 1f, 1.3f, 1f, g[0], g[1], g[2], g[3]},
                {-0.3f, -2.1f, -0.3f, 0.6f, 0.4f, 0.6f, g[0], g[1], g[2], g[3]},
        };
    }

    private static final Mesh[][] MESHES = new Mesh[COLOURS.length][2];

    /** The bulb as a {@link Mesh} for the MeshRenderer, a glass {@code size} model units wide. Made once per size. */
    public static synchronized Mesh mesh(int colour, boolean lit, float size) {
        int c = Math.floorMod(colour, COLOURS.length), l = lit ? 1 : 0;
        Mesh m = MESHES[c][l];
        if (m != null && meshSize == size) return m;
        if (meshSize != size) {
            for (Mesh[] row : MESHES) java.util.Arrays.fill(row, null);
            meshSize = size;
        }
        BoxMesh b = new BoxMesh(TEX, TEX);
        for (float[] x : boxes(c, lit)) {
            b.boxFlat(x[0] * size, x[1] * size, x[2] * size, x[3] * size, x[4] * size, x[5] * size,
                    (int) x[6], (int) x[7], (int) x[8], (int) x[9]);
        }
        m = b.build();
        MESHES[c][l] = m;
        return m;
    }

    private static float meshSize = -1f;

    /**
     * A piece of wire from {@code a} to {@code b}, {@code thick} across: a thin box along it, squared off against
     * {@code up}. {ox, oy, oz, along(3), across(3), third(3), u0, v0, uw, vh}, or null for no length.
     */
    public static float[] wireBox(float[] a, float[] b, float thick, float[] up) {
        float dx = b[0] - a[0], dy = b[1] - a[1], dz = b[2] - a[2];
        float len = (float) Math.sqrt(dx * dx + dy * dy + dz * dz);
        if (len < 1e-4f) return null;
        float[] s = cross(dx, dy, dz, up[0], up[1], up[2]);
        if (norm(s) < 1e-4f * len) s = cross(dx, dy, dz, 1f, 0f, 0f);
        if (norm(s) < 1e-4f * len) s = cross(dx, dy, dz, 0f, 0f, 1f);
        float[] t = cross(s[0], s[1], s[2], dx, dy, dz);
        scaleTo(s, thick);
        scaleTo(t, thick);
        return new float[]{a[0] - (s[0] + t[0]) / 2f, a[1] - (s[1] + t[1]) / 2f, a[2] - (s[2] + t[2]) / 2f,
                dx, dy, dz, s[0], s[1], s[2], t[0], t[1], t[2], WIRE[0], WIRE[1], WIRE[2], WIRE[3]};
    }

    /** {@link #wireBox} as a {@link Mesh} for the MeshRenderer. */
    public static Mesh wire(float[] a, float[] b, float thick, float[] up) {
        float[] w = wireBox(a, b, thick, up);
        if (w == null) return null;
        return new BoxMesh(TEX, TEX).skewBoxFlat(w[0], w[1], w[2], w[3], w[4], w[5], w[6], w[7], w[8], w[9], w[10], w[11],
                (int) w[12], (int) w[13], (int) w[14], (int) w[15]).build();
    }

    private static float[] cross(float ax, float ay, float az, float bx, float by, float bz) {
        return new float[]{ay * bz - az * by, az * bx - ax * bz, ax * by - ay * bx};
    }

    private static float norm(float[] v) {
        return (float) Math.sqrt(v[0] * v[0] + v[1] * v[1] + v[2] * v[2]);
    }

    private static void scaleTo(float[] v, float k) {
        float n = norm(v);
        if (n < 1e-6f) return;
        v[0] *= k / n;
        v[1] *= k / n;
        v[2] *= k / n;
    }
}
