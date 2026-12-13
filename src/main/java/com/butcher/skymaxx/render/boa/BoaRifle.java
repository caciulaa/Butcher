package com.butcher.skymaxx.render.boa;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * The rifle, first person and in true perspective: a solid held at the shoulder, seen from behind it,
 * and a camera that travels up it and into the eyepiece.
 *
 * <p>It used to be a picture of a rifle lying diagonally across the screen, zoomed into. A picture
 * cannot change its perspective, so however it was scaled it stayed a rifle seen from the side. This
 * is built once as a handful of closed meshes - barrel, wood, receiver, scope, bolt and two blocky
 * arms - in the rifle's own space: x to the right, y up and z out along the barrel, in units of about
 * ten centimetres. Every frame it is posed, lit, clipped against the camera and projected, so as the
 * camera moves to the eyepiece and the rifle straightens up to meet it, everything about the view
 * changes the way it would: the barrel swings in behind the scope and the eyepiece grows into a
 * circle that fills the screen.
 *
 * <h2>Perspective through a layer that only draws parallelograms</h2>
 *
 * <p>The GUI draws a textured quad under a 2D affine, and that is a parallelogram. A projected face is
 * a general polygon, but every polygon is a fan of triangles and a triangle is half a parallelogram,
 * so each face is drawn as triangles cut out of {@link BoaTex#TRI} by alpha. The two sides of a
 * triangle that are edges of the quad come out crisp; the third is cut by alpha and is stepped, so the
 * fan is laid out with every stepped side inside the polygon, where its neighbour covers it.
 *
 * <p>Drawn in the mod's style: three flat tones for each material, picked by the light, a hard edge
 * between them and ink round the outside of every part. Free of Minecraft, so the offline renderer
 * draws exactly what the game does.
 */
final class BoaRifle {

    /** Where the scope's axis runs, and where its eyepiece ends, in rifle space. */
    static final float SCOPE_Y = 0.66F;
    static final float EYEPIECE_Z = -0.95F;
    /** The glass in the eyepiece, which the camera ends up looking straight into. */
    static final float GLASS_R = 0.2F;

    private static final float NEAR = 0.06F;

    // Three tones per material: lit, mid, shadow.
    private static final int[] WOOD = {0xFFB47B46, 0xFF86522B, 0xFF55321B};
    private static final int[] STEEL = {0xFF8C97A3, 0xFF535C67, 0xFF2B3139};
    private static final int[] BLUED = {0xFF626C78, 0xFF363D46, 0xFF191D22};
    private static final int[] SCOPE = {0xFF58616C, 0xFF2B3038, 0xFF14171B};
    private static final int[] KNOB = {0xFFB8C2CC, 0xFF76818D, 0xFF3E454E};
    private static final int[] SLEEVE = {0xFF7D7A4E, 0xFF5B5833, 0xFF3A381F};
    private static final int[] CUFF = {0xFF5F5C39, 0xFF454327, 0xFF2B2A16};
    private static final int[] SKIN = {0xFFE4B48E, 0xFFC4906A, 0xFF8E6044};

    /**
     * The key light: high, from the left and a touch ahead. Chosen so the three sides of a part you
     * can see from behind the shoulder - the top, the near side and the back - come out in the three
     * different tones, which is what makes a box read as a box.
     */
    private static final float LX;
    private static final float LY;
    private static final float LZ;

    static {
        float x = -0.45F;
        float y = 0.85F;
        float z = 0.1F;
        float l = (float) Math.sqrt(x * x + y * y + z * z);
        LX = x / l;
        LY = y / l;
        LZ = z / l;
    }

    // Draw order, back to front, for a camera behind the rifle and to its left. Within a group, far
    // faces first. The bolt is on the far side of the receiver, so it goes before it.
    private static final int BARREL = 0;
    private static final int LEFT_ARM = 1;
    private static final int FOREND = 2;
    private static final int THUMB = 3;
    private static final int BOLT = 4;
    private static final int RECEIVER = 5;
    private static final int STOCK = 6;
    private static final int RIGHT_ARM = 7;
    private static final int MOUNTS = 8;
    private static final int TUBE = 9;
    private static final int FITTINGS = 10;
    private static final int GROUPS = 11;

    /**
     * Where everything is this frame.
     *
     * <p>The rifle turns about a pivot at the shoulder and then moves; the bolt handle first lifts
     * about the bolt's own axis and slides back along it; the camera sits anywhere, pointing along
     * its yaw and pitch.
     */
    static final class Pose {
        float yaw;
        float pitch;
        float roll;
        float pivotX;
        float pivotY = -0.6F;
        float pivotZ = -3.2F;
        float moveX;
        float moveY;
        float moveZ;
        float boltLift;
        float boltBack;
        float camX;
        float camY;
        float camZ;
        float camYaw;
        float camPitch;
        float camRoll;
        /** Pixels per unit of distance at one unit away: the lens. */
        float focal;
        /** Where the camera's axis lands on the screen. */
        float centreX;
        float centreY;
        float ink;
        /** How dark the eyepiece glass has gone, 0 to 1, as the camera goes in. */
        float glassDark;
    }

    // ------------------------------------------------------------------ mesh

    /** One closed solid, flat-shaded, with the edges it can be outlined along. */
    private static final class Mesh {
        final int group;
        final int[] palette;
        /** Rides the bolt: lifted and drawn back with it. */
        boolean bolt;
        final float[] mx;
        final float[] my;
        final float[] mz;
        final int[][] faces;
        final float[] nx;
        final float[] ny;
        final float[] nz;
        /** a, b, the face on one side, and the face on the other or -1. */
        final int[][] edges;

        final float[] cx;
        final float[] cy;
        final float[] cz;
        final boolean[] front;
        final int[] colour;
        final float[] depth;
        final Integer[] order;
        float meshDepth;
        /**
         * Which way this part stands out of the scope's tube, in model space, or zero for a part that
         * does not stand on it. A turret on the far side of the tube is hidden by it; see
         * {@link #outAway}.
         */
        float outX;
        float outY;
        float outZ;
        boolean hasOut;
        /** Set each frame when this part stands out of the tube on the side away from the camera. */
        boolean outAway;

        Mesh(int group, int[] palette, List<float[]> verts, List<int[]> faceList,
             List<float[]> insides) {
            this.group = group;
            this.palette = palette;
            int n = verts.size();
            mx = new float[n];
            my = new float[n];
            mz = new float[n];
            for (int i = 0; i < n; i++) {
                mx[i] = verts.get(i)[0];
                my[i] = verts.get(i)[1];
                mz[i] = verts.get(i)[2];
            }
            faces = faceList.toArray(new int[0][]);
            int f = faces.length;
            nx = new float[f];
            ny = new float[f];
            nz = new float[f];
            for (int i = 0; i < f; i++) {
                normal(i, insides.get(i));
            }
            Map<Long, int[]> byKey = new HashMap<>();
            List<int[]> edgeList = new ArrayList<>();
            for (int i = 0; i < f; i++) {
                int[] face = faces[i];
                for (int k = 0; k < face.length; k++) {
                    int a = face[k];
                    int b = face[(k + 1) % face.length];
                    long key = Math.min(a, b) * 100_000L + Math.max(a, b);
                    int[] edge = byKey.get(key);
                    if (edge == null) {
                        edge = new int[]{a, b, i, -1};
                        byKey.put(key, edge);
                        edgeList.add(edge);
                    } else {
                        edge[3] = i;
                    }
                }
            }
            edges = edgeList.toArray(new int[0][]);
            cx = new float[n];
            cy = new float[n];
            cz = new float[n];
            front = new boolean[f];
            colour = new int[f];
            depth = new float[f];
            order = new Integer[f];
            for (int i = 0; i < f; i++) {
                order[i] = i;
            }
        }

        /** Newell's normal, turned to face away from the point given as inside. */
        private void normal(int i, float[] inside) {
            int[] face = faces[i];
            float x = 0;
            float y = 0;
            float z = 0;
            float gx = 0;
            float gy = 0;
            float gz = 0;
            for (int k = 0; k < face.length; k++) {
                int a = face[k];
                int b = face[(k + 1) % face.length];
                x += (my[a] - my[b]) * (mz[a] + mz[b]);
                y += (mz[a] - mz[b]) * (mx[a] + mx[b]);
                z += (mx[a] - mx[b]) * (my[a] + my[b]);
                gx += mx[a];
                gy += my[a];
                gz += mz[a];
            }
            gx /= face.length;
            gy /= face.length;
            gz /= face.length;
            float l = (float) Math.sqrt(x * x + y * y + z * z);
            if (l < 1.0E-9F) {
                l = 1.0F;
            }
            x /= l;
            y /= l;
            z /= l;
            if (x * (gx - inside[0]) + y * (gy - inside[1]) + z * (gz - inside[2]) < 0.0F) {
                x = -x;
                y = -y;
                z = -z;
            }
            nx[i] = x;
            ny[i] = y;
            nz[i] = z;
        }
    }

    /** Collects vertices and faces for one mesh. */
    private static final class Builder {
        final List<float[]> verts = new ArrayList<>();
        final List<int[]> faces = new ArrayList<>();
        final List<float[]> insides = new ArrayList<>();

        int v(float x, float y, float z) {
            verts.add(new float[]{x, y, z});
            return verts.size() - 1;
        }

        void face(float[] inside, int... idx) {
            faces.add(idx);
            insides.add(inside);
        }

        float[] centroid() {
            float x = 0;
            float y = 0;
            float z = 0;
            for (float[] v : verts) {
                x += v[0];
                y += v[1];
                z += v[2];
            }
            int n = Math.max(1, verts.size());
            return new float[]{x / n, y / n, z / n};
        }
    }

    private static final int GLASS_SIDES = 24;

    private final List<Mesh> meshes = new ArrayList<>();
    /** The meshes of each draw group, so a frame only has to sort them. */
    private final List<List<Mesh>> groups = new ArrayList<>();
    /** The rubber lip round the glass, drawn after the glass so it tidies the glass's edge. */
    private Mesh lip;
    private final float[] glassX = new float[GLASS_SIDES];
    private final float[] glassY = new float[GLASS_SIDES];

    // Per-frame camera and rifle transforms.
    private float r00, r01, r02, r10, r11, r12, r20, r21, r22;
    private float c00, c01, c02, c10, c11, c12, c20, c21, c22;
    private float bCos;
    private float bSin;
    private Pose pose;

    // Scratch for clipping and projecting one polygon.
    private final float[] px = new float[64];
    private final float[] py = new float[64];
    private final float[] pz = new float[64];
    private final float[] qx = new float[64];
    private final float[] qy = new float[64];
    private final float[] qz = new float[64];
    private final float[] sx = new float[64];
    private final float[] sy = new float[64];

    BoaRifle() {
        build();
        for (int g = 0; g < GROUPS; g++) {
            List<Mesh> group = new ArrayList<>();
            for (Mesh m : meshes) {
                if (m.group == g) {
                    group.add(m);
                }
            }
            groups.add(group);
        }
        for (int k = 0; k < GLASS_SIDES; k++) {
            double a = k * Math.PI * 2 / GLASS_SIDES;
            glassX[k] = (float) Math.cos(a);
            glassY[k] = (float) Math.sin(a);
        }
    }

    // ================================================================= build

    private void build() {
        // The barrel: steel narrowing to the muzzle, in short bands so it sorts against the wood.
        add(lathe(BARREL, BLUED, 2, 0.0F, 0.02F,
                new float[]{1.40F, 2.2F, 3.0F, 3.8F, 4.6F, 5.4F, 6.2F, 6.9F, 6.9F, 7.05F},
                new float[]{0.135F, 0.126F, 0.118F, 0.111F, 0.104F, 0.098F, 0.093F, 0.090F, 0.102F, 0.102F},
                10));

        // The left arm, reaching up under the forend from below, and the hand cupping it.
        add(arm(LEFT_ARM, SLEEVE, -0.95F, -3.3F, 0.2F, -0.28F, -1.1F, 1.95F, 0.43F));
        add(arm(LEFT_ARM, CUFF, -0.36F, -1.34F, 1.74F, -0.27F, -1.02F, 2.03F, 0.46F));
        add(box(LEFT_ARM, SKIN, -0.47F, 0.40F, -0.98F, -0.40F, 1.95F, 2.85F));

        add(hexa(FOREND, WOOD,
                new float[][]{{-0.27F, -0.62F, 1.15F}, {0.27F, -0.62F, 1.15F}, {0.27F, -0.04F, 1.15F},
                        {-0.27F, -0.04F, 1.15F}, {-0.21F, -0.46F, 4.4F}, {0.21F, -0.46F, 4.4F},
                        {0.21F, -0.06F, 4.4F}, {-0.21F, -0.06F, 4.4F}}));
        // The thumb, up the near side of the forend.
        add(box(THUMB, SKIN, -0.45F, -0.25F, -0.52F, -0.14F, 2.18F, 2.62F));

        add(box(RECEIVER, BLUED, -0.2F, 0.2F, -0.3F, 0.3F, -0.9F, 1.5F));
        add(box(RECEIVER, SCOPE, -0.15F, 0.15F, -0.56F, -0.3F, -0.05F, 0.95F));
        add(box(RECEIVER, STEEL, -0.14F, 0.14F, 0.0F, 0.26F, -1.18F, -0.9F));

        // The stock: the pistol grip, then the comb and butt running back into the shoulder.
        add(hexa(STOCK, WOOD,
                new float[][]{{-0.2F, -0.35F, -1.5F}, {0.2F, -0.35F, -1.5F}, {0.2F, -0.35F, -0.75F},
                        {-0.2F, -0.35F, -0.75F}, {-0.18F, -1.45F, -1.95F}, {0.18F, -1.45F, -1.95F},
                        {0.18F, -1.45F, -1.3F}, {-0.18F, -1.45F, -1.3F}}));
        add(hexa(STOCK, WOOD,
                new float[][]{{-0.22F, -0.6F, -0.9F}, {0.22F, -0.6F, -0.9F}, {0.22F, -0.02F, -0.9F},
                        {-0.22F, -0.02F, -0.9F}, {-0.25F, -1.5F, -4.3F}, {0.25F, -1.5F, -4.3F},
                        {0.25F, -0.2F, -4.3F}, {-0.25F, -0.2F, -4.3F}}));

        // The right arm, from behind your shoulder down to the hand on the grip.
        add(arm(RIGHT_ARM, SLEEVE, 1.35F, -2.5F, -3.4F, 0.42F, -1.34F, -1.98F, 0.43F));
        add(arm(RIGHT_ARM, CUFF, 0.52F, -1.44F, -2.1F, 0.38F, -1.28F, -1.9F, 0.46F));
        add(arm(RIGHT_ARM, SKIN, 0.06F, -0.5F, -1.14F, 0.06F, -1.28F, -1.52F, 0.46F));

        // The bolt handle, out to the right, with its knob. Lifted and worked during the raise.
        Mesh handle = arm(BOLT, STEEL, 0.19F, 0.08F, -0.55F, 0.6F, -0.04F, -0.63F, 0.055F);
        handle.bolt = true;
        add(handle);
        Mesh knob = lathe(BOLT, KNOB, 0, -0.05F, -0.64F, new float[]{0.56F, 0.62F, 0.74F, 0.8F},
                new float[]{0.07F, 0.105F, 0.105F, 0.07F}, 10);
        knob.bolt = true;
        add(knob);

        // The scope bases, the tube, and its rings and turrets.
        add(box(MOUNTS, BLUED, -0.11F, 0.11F, 0.3F, SCOPE_Y - 0.1F, -0.1F, 0.12F));
        add(box(MOUNTS, BLUED, -0.11F, 0.11F, 0.3F, SCOPE_Y - 0.1F, 1.55F, 1.77F));
        add(lathe(TUBE, SCOPE, 2, 0.0F, SCOPE_Y,
                new float[]{EYEPIECE_Z, -0.72F, -0.58F, -0.42F, -0.28F, 0.1F, 0.5F, 0.9F, 1.3F, 1.7F,
                        2.1F, 2.35F, 2.6F, 2.85F, 3.25F},
                new float[]{0.27F, 0.27F, 0.235F, 0.2F, 0.165F, 0.165F, 0.165F, 0.165F, 0.165F, 0.165F,
                        0.165F, 0.2F, 0.26F, 0.29F, 0.29F},
                14));
        add(lathe(FITTINGS, BLUED, 2, 0.0F, SCOPE_Y, new float[]{-0.1F, 0.12F},
                new float[]{0.205F, 0.205F}, 14));
        add(lathe(FITTINGS, BLUED, 2, 0.0F, SCOPE_Y, new float[]{1.55F, 1.77F},
                new float[]{0.205F, 0.205F}, 14));
        // The turrets stand out of the tube, one up and one to the right, and say so: whichever of
        // them is on the far side of the tube this frame is drawn before it rather than over it.
        add(sticksOut(lathe(FITTINGS, SCOPE, 1, 0.0F, 0.8F,
                new float[]{SCOPE_Y + 0.15F, SCOPE_Y + 0.4F}, new float[]{0.13F, 0.13F}, 10),
                0.0F, 1.0F, 0.0F));
        add(sticksOut(lathe(FITTINGS, SCOPE, 0, SCOPE_Y, 0.8F, new float[]{0.15F, 0.38F},
                new float[]{0.12F, 0.12F}, 10), 1.0F, 0.0F, 0.0F));
        // The rubber lip round the glass, facing you. Not in a group: see glass().
        lip = annulus(FITTINGS, SCOPE, EYEPIECE_Z - 0.004F, GLASS_R, 0.27F, GLASS_SIDES);
    }

    private void add(Mesh mesh) {
        meshes.add(mesh);
    }

    /** Says which way a part stands out of the scope tube. See {@link Mesh#outX}. */
    private static Mesh sticksOut(Mesh mesh, float x, float y, float z) {
        mesh.outX = x;
        mesh.outY = y;
        mesh.outZ = z;
        mesh.hasOut = true;
        return mesh;
    }

    private static Mesh box(int group, int[] pal, float x0, float x1, float y0, float y1, float z0,
                            float z1) {
        return hexa(group, pal, new float[][]{{x0, y0, z0}, {x1, y0, z0}, {x1, y1, z0}, {x0, y1, z0},
                {x0, y0, z1}, {x1, y0, z1}, {x1, y1, z1}, {x0, y1, z1}});
    }

    /** Eight corners, the first four one end and the last four the other, in matching order. */
    private static Mesh hexa(int group, int[] pal, float[][] c) {
        Builder b = new Builder();
        int[] v = new int[8];
        for (int i = 0; i < 8; i++) {
            v[i] = b.v(c[i][0], c[i][1], c[i][2]);
        }
        float[] in = b.centroid();
        b.face(in, v[0], v[1], v[2], v[3]);
        b.face(in, v[4], v[5], v[6], v[7]);
        b.face(in, v[0], v[1], v[5], v[4]);
        b.face(in, v[1], v[2], v[6], v[5]);
        b.face(in, v[2], v[3], v[7], v[6]);
        b.face(in, v[3], v[0], v[4], v[7]);
        return new Mesh(group, pal, b.verts, b.faces, b.insides);
    }

    /** A square-sectioned limb from one point to another: a Minecraft arm, near enough. */
    private static Mesh arm(int group, int[] pal, float ax, float ay, float az, float bx, float by,
                            float bz, float half) {
        float dx = bx - ax;
        float dy = by - ay;
        float dz = bz - az;
        float l = (float) Math.sqrt(dx * dx + dy * dy + dz * dz);
        dx /= l;
        dy /= l;
        dz /= l;
        // Side: across the limb and level, unless the limb is nearly upright. Up: the third way.
        float hx = Math.abs(dy) > 0.9F ? 1.0F : 0.0F;
        float hy = Math.abs(dy) > 0.9F ? 0.0F : 1.0F;
        float sx = -dz * hy;
        float sy = dz * hx;
        float sz = dx * hy - dy * hx;
        float sl = (float) Math.sqrt(sx * sx + sy * sy + sz * sz);
        sx = sx / sl * half;
        sy = sy / sl * half;
        sz = sz / sl * half;
        // Perpendicular to both, and already the same length as the side.
        float ux = dy * sz - dz * sy;
        float uy = dz * sx - dx * sz;
        float uz = dx * sy - dy * sx;
        float[][] c = new float[8][];
        float[][] ends = {{ax, ay, az}, {bx, by, bz}};
        for (int e = 0; e < 2; e++) {
            float[] p = ends[e];
            c[e * 4] = new float[]{p[0] - sx - ux, p[1] - sy - uy, p[2] - sz - uz};
            c[e * 4 + 1] = new float[]{p[0] + sx - ux, p[1] + sy - uy, p[2] + sz - uz};
            c[e * 4 + 2] = new float[]{p[0] + sx + ux, p[1] + sy + uy, p[2] + sz + uz};
            c[e * 4 + 3] = new float[]{p[0] - sx + ux, p[1] - sy + uy, p[2] - sz + uz};
        }
        return hexa(group, pal, c);
    }

    /**
     * A solid of revolution: rings of {@code sides} vertices at each station along an axis, joined by
     * bands and closed at both ends.
     *
     * @param axis 0 for x, 1 for y, 2 for z
     * @param a    the axis's position in the first of the other two coordinates (y for x, x for y
     *             and z)
     * @param b    and in the second (z for x and y, y for z)
     */
    private static Mesh lathe(int group, int[] pal, int axis, float a, float b, float[] at, float[] r,
                              int sides) {
        Builder bl = new Builder();
        int[][] ring = new int[at.length][sides];
        for (int s = 0; s < at.length; s++) {
            for (int k = 0; k < sides; k++) {
                double th = (k + 0.5) * Math.PI * 2 / sides;
                float u = (float) Math.cos(th) * r[s];
                float w = (float) Math.sin(th) * r[s];
                ring[s][k] = switch (axis) {
                    case 0 -> bl.v(at[s], a + w, b + u);
                    case 1 -> bl.v(a + u, at[s], b + w);
                    default -> bl.v(a + u, b + w, at[s]);
                };
            }
        }
        for (int s = 0; s + 1 < at.length; s++) {
            float mid = (at[s] + at[s + 1]) * 0.5F;
            float[] in = axisPoint(axis, a, b, mid);
            if (Math.abs(at[s + 1] - at[s]) < 1.0E-5F) {
                // A step in radius at one station: an annulus facing back where the radius grows
                // and forward where it shrinks - away from the side the solid carries on into.
                float[] off = axisPoint(axis, a, b, mid + (r[s + 1] > r[s] ? 1.0F : -1.0F));
                for (int k = 0; k < sides; k++) {
                    int k1 = (k + 1) % sides;
                    bl.face(off, ring[s][k], ring[s][k1], ring[s + 1][k1], ring[s + 1][k]);
                }
                continue;
            }
            for (int k = 0; k < sides; k++) {
                int k1 = (k + 1) % sides;
                bl.face(in, ring[s][k], ring[s][k1], ring[s + 1][k1], ring[s + 1][k]);
            }
        }
        int last = at.length - 1;
        bl.face(axisPoint(axis, a, b, at[0] + 1.0F), ring[0]);
        bl.face(axisPoint(axis, a, b, at[last] - 1.0F), ring[last]);
        return new Mesh(group, pal, bl.verts, bl.faces, bl.insides);
    }

    private static float[] axisPoint(int axis, float a, float b, float t) {
        return switch (axis) {
            case 0 -> new float[]{t, a, b};
            case 1 -> new float[]{a, t, b};
            default -> new float[]{a, b, t};
        };
    }

    /** A flat ring facing back down the scope at the camera: the rubber round the glass. */
    private static Mesh annulus(int group, int[] pal, float z, float inner, float outer, int sides) {
        Builder bl = new Builder();
        int[] in = new int[sides];
        int[] out = new int[sides];
        for (int k = 0; k < sides; k++) {
            double th = (k + 0.5) * Math.PI * 2 / sides;
            in[k] = bl.v((float) Math.cos(th) * inner, SCOPE_Y + (float) Math.sin(th) * inner, z);
            out[k] = bl.v((float) Math.cos(th) * outer, SCOPE_Y + (float) Math.sin(th) * outer, z);
        }
        float[] behind = {0.0F, SCOPE_Y, z + 1.0F};
        for (int k = 0; k < sides; k++) {
            int k1 = (k + 1) % sides;
            bl.face(behind, in[k], in[k1], out[k1], out[k]);
        }
        return new Mesh(group, pal, bl.verts, bl.faces, bl.insides);
    }

    // ================================================================== draw

    void draw(BoaDrawList out, Pose p) {
        this.pose = p;
        setup(p);
        for (Mesh m : meshes) {
            transform(m);
        }
        transform(lip);
        // Group by group; within a group, far meshes first; within a mesh, far faces first.
        //
        // The one exception is the scope's own fittings. They are drawn after the tube so that a ring
        // or a turret on the near side of it sits on it - and that put the turret on the <em>far</em>
        // side of it on top of the tube as well, standing out of the silhouette with its outline
        // through the metal, on every frame of the rifle coming up (the user, 2026-09-17: "fix the
        // scope on the 3d sniper clipping through itself in the scoping in animation"). Whichever
        // turret is pointing away from the camera goes down before the tube instead, and the tube
        // covers it the way it should.
        for (int g = 0; g < groups.size(); g++) {
            List<Mesh> group = groups.get(g);
            group.sort((a, b) -> Float.compare(b.meshDepth, a.meshDepth));
            if (g == TUBE) {
                for (Mesh m : groups.get(FITTINGS)) {
                    if (m.hasOut && m.outAway) {
                        drawMesh(out, m);
                    }
                }
            }
            for (Mesh m : group) {
                if (g == FITTINGS && m.hasOut && m.outAway) {
                    continue;
                }
                drawMesh(out, m);
            }
        }
        glass(out);
    }

    private void setup(Pose p) {
        // The rifle: roll, then pitch, then yaw.
        float cy = (float) Math.cos(Math.toRadians(p.yaw));
        float sy = (float) Math.sin(Math.toRadians(p.yaw));
        float cp = (float) Math.cos(Math.toRadians(p.pitch));
        float sp = (float) Math.sin(Math.toRadians(p.pitch));
        float cr = (float) Math.cos(Math.toRadians(p.roll));
        float sr = (float) Math.sin(Math.toRadians(p.roll));
        // Rz(roll)
        float[][] rz = {{cr, -sr, 0}, {sr, cr, 0}, {0, 0, 1}};
        // Rx(pitch): +pitch lifts the muzzle.
        float[][] rx = {{1, 0, 0}, {0, cp, sp}, {0, -sp, cp}};
        // Ry(yaw): +yaw swings the muzzle right.
        float[][] ry = {{cy, 0, sy}, {0, 1, 0}, {-sy, 0, cy}};
        float[][] r = mul(ry, mul(rx, rz));
        r00 = r[0][0];
        r01 = r[0][1];
        r02 = r[0][2];
        r10 = r[1][0];
        r11 = r[1][1];
        r12 = r[1][2];
        r20 = r[2][0];
        r21 = r[2][1];
        r22 = r[2][2];

        // The camera: forward from yaw and pitch, right level with the world, then rolled.
        float cyaw = (float) Math.toRadians(p.camYaw);
        float cpit = (float) Math.toRadians(p.camPitch);
        float fx = (float) (Math.sin(cyaw) * Math.cos(cpit));
        float fy = (float) Math.sin(cpit);
        float fz = (float) (Math.cos(cyaw) * Math.cos(cpit));
        float rxv = fz;
        float ryv = 0.0F;
        float rzv = -fx;
        float rl = (float) Math.sqrt(rxv * rxv + rzv * rzv);
        rxv /= rl;
        rzv /= rl;
        float uxv = fy * rzv - fz * ryv;
        float uyv = fz * rxv - fx * rzv;
        float uzv = fx * ryv - fy * rxv;
        float crl = (float) Math.cos(Math.toRadians(p.camRoll));
        float srl = (float) Math.sin(Math.toRadians(p.camRoll));
        float rX = rxv * crl + uxv * srl;
        float rY = ryv * crl + uyv * srl;
        float rZ = rzv * crl + uzv * srl;
        float uX = -rxv * srl + uxv * crl;
        float uY = -ryv * srl + uyv * crl;
        float uZ = -rzv * srl + uzv * crl;
        c00 = rX;
        c01 = rY;
        c02 = rZ;
        c10 = uX;
        c11 = uY;
        c12 = uZ;
        c20 = fx;
        c21 = fy;
        c22 = fz;

        bCos = (float) Math.cos(Math.toRadians(p.boltLift));
        bSin = (float) Math.sin(Math.toRadians(p.boltLift));
    }

    private static float[][] mul(float[][] a, float[][] b) {
        float[][] c = new float[3][3];
        for (int i = 0; i < 3; i++) {
            for (int j = 0; j < 3; j++) {
                c[i][j] = a[i][0] * b[0][j] + a[i][1] * b[1][j] + a[i][2] * b[2][j];
            }
        }
        return c;
    }

    /** Model space to camera space, for every vertex, and each face's facing, depth and colour. */
    private void transform(Mesh m) {
        Pose p = pose;
        float depthSum = 0.0F;
        for (int i = 0; i < m.mx.length; i++) {
            float x = m.mx[i];
            float y = m.my[i];
            float z = m.mz[i];
            if (m.bolt) {
                // Lifted about the bolt's axis, which runs along z through (0, 0.08), then drawn back.
                float ly = y - 0.08F;
                float nx = x * bCos - ly * bSin;
                float ny = x * bSin + ly * bCos;
                x = nx;
                y = ny + 0.08F;
                z -= p.boltBack;
            }
            float wx = world(0, x, y, z);
            float wy = world(1, x, y, z);
            float wz = world(2, x, y, z);
            float dx = wx - p.camX;
            float dy = wy - p.camY;
            float dz = wz - p.camZ;
            m.cx[i] = c00 * dx + c01 * dy + c02 * dz;
            m.cy[i] = c10 * dx + c11 * dy + c12 * dz;
            m.cz[i] = c20 * dx + c21 * dy + c22 * dz;
            depthSum += m.cz[i];
        }
        m.meshDepth = depthSum / m.mx.length;
        if (m.hasOut) {
            // Which side of the tube it stands on, from the camera: turn the direction it sticks out
            // in with the rifle, then read it along the way the camera is looking.
            float wx = r00 * m.outX + r01 * m.outY + r02 * m.outZ;
            float wy = r10 * m.outX + r11 * m.outY + r12 * m.outZ;
            float wz = r20 * m.outX + r21 * m.outY + r22 * m.outZ;
            m.outAway = c20 * wx + c21 * wy + c22 * wz > 0.0F;
        }
        for (int f = 0; f < m.faces.length; f++) {
            float nx = m.nx[f];
            float ny = m.ny[f];
            float nz = m.nz[f];
            if (m.bolt) {
                float bx = nx * bCos - ny * bSin;
                float by = nx * bSin + ny * bCos;
                nx = bx;
                ny = by;
            }
            float wnx = r00 * nx + r01 * ny + r02 * nz;
            float wny = r10 * nx + r11 * ny + r12 * nz;
            float wnz = r20 * nx + r21 * ny + r22 * nz;
            float cnx = c00 * wnx + c01 * wny + c02 * wnz;
            float cny = c10 * wnx + c11 * wny + c12 * wnz;
            float cnz = c20 * wnx + c21 * wny + c22 * wnz;
            int[] face = m.faces[f];
            float gx = 0;
            float gy = 0;
            float gz = 0;
            for (int k : face) {
                gx += m.cx[k];
                gy += m.cy[k];
                gz += m.cz[k];
            }
            gx /= face.length;
            gy /= face.length;
            gz /= face.length;
            m.front[f] = cnx * gx + cny * gy + cnz * gz < 0.0F;
            m.depth[f] = (float) Math.sqrt(gx * gx + gy * gy + gz * gz);
            float tone = 0.5F + 0.5F * (wnx * LX + wny * LY + wnz * LZ);
            m.colour[f] = tone > 0.78F ? m.palette[0] : (tone > 0.52F ? m.palette[1] : m.palette[2]);
        }
    }

    private float world(int axis, float x, float y, float z) {
        Pose p = pose;
        float lx = x - p.pivotX;
        float ly = y - p.pivotY;
        float lz = z - p.pivotZ;
        return switch (axis) {
            case 0 -> r00 * lx + r01 * ly + r02 * lz + p.pivotX + p.moveX;
            case 1 -> r10 * lx + r11 * ly + r12 * lz + p.pivotY + p.moveY;
            default -> r20 * lx + r21 * ly + r22 * lz + p.pivotZ + p.moveZ;
        };
    }

    private void drawMesh(BoaDrawList out, Mesh m) {
        Integer[] order = m.order;
        java.util.Arrays.sort(order, (a, b) -> Float.compare(m.depth[b], m.depth[a]));
        for (Integer f : order) {
            if (!m.front[f]) {
                continue;
            }
            int[] face = m.faces[f];
            for (int k = 0; k < face.length; k++) {
                px[k] = m.cx[face[k]];
                py[k] = m.cy[face[k]];
                pz[k] = m.cz[face[k]];
            }
            polygon(out, face.length, m.colour[f]);
        }
        // Ink round the outside: every edge between a face you can see and one you cannot.
        for (int[] e : m.edges) {
            boolean a = m.front[e[2]];
            boolean b = e[3] >= 0 && m.front[e[3]];
            if (a == b) {
                continue;
            }
            edge(out, m.cx[e[0]], m.cy[e[0]], m.cz[e[0]], m.cx[e[1]], m.cy[e[1]], m.cz[e[1]]);
        }
    }

    /** The polygon in px/py/pz, clipped to the near plane, projected and filled. */
    private void polygon(BoaDrawList out, int n, int argb) {
        int m = clip(n);
        if (m < 3) {
            return;
        }
        for (int k = 0; k < m; k++) {
            sx[k] = pose.centreX + pose.focal * qx[k] / qz[k];
            sy[k] = pose.centreY - pose.focal * qy[k] / qz[k];
        }
        fill(out, m, argb);
    }

    /** Fills the projected polygon in sx/sy as a fan with every stepped side inside it. */
    private void fill(BoaDrawList out, int m, int argb) {
        if (m == 3) {
            float mx = (sx[1] + sx[2]) * 0.5F;
            float my = (sy[1] + sy[2]) * 0.5F;
            tri(out, sx[1], sy[1], sx[0], sy[0], mx, my, argb);
            tri(out, sx[2], sy[2], sx[0], sy[0], mx, my, argb);
            return;
        }
        for (int i = 1; i <= m - 2; i++) {
            if (i == m - 2) {
                tri(out, sx[m - 1], sy[m - 1], sx[m - 2], sy[m - 2], sx[0], sy[0], argb);
            } else {
                tri(out, sx[i], sy[i], sx[0], sy[0], sx[i + 1], sy[i + 1], argb);
            }
        }
    }

    /**
     * One triangle with its right angle at (ox, oy): the sides to a and to b are crisp, the side
     * between a and b is the stepped one. Grown by half a pixel so neighbours never leave a crack.
     */
    private static void tri(BoaDrawList out, float ox, float oy, float ax, float ay, float bx, float by,
                            int argb) {
        float gx = (ox + ax + bx) / 3.0F;
        float gy = (oy + ay + by) / 3.0F;
        float reach = Math.max(Math.max(dist(ox, oy, gx, gy), dist(ax, ay, gx, gy)), dist(bx, by, gx, gy));
        if (reach < 0.2F) {
            return;
        }
        float k = 1.0F + 0.5F / reach;
        ox = gx + (ox - gx) * k;
        oy = gy + (oy - gy) * k;
        ax = gx + (ax - gx) * k;
        ay = gy + (ay - gy) * k;
        bx = gx + (bx - gx) * k;
        by = gy + (by - gy) * k;
        float ux = ax - ox;
        float uy = ay - oy;
        float vx = bx - ox;
        float vy = by - oy;
        float det = ux * vy - uy * vx;
        if (Math.abs(det) < 0.01F) {
            return;
        }
        if (det < 0.0F) {
            // The GUI throws away a quad drawn mirror-image. The texture is symmetric about its
            // diagonal, so swapping the sides draws the same triangle the right way round.
            float tx = ux;
            float ty = uy;
            ux = vx;
            uy = vy;
            vx = tx;
            vy = ty;
        }
        float s = BoaArt.TRI;
        out.quad(BoaTex.TRI, 0, 0, BoaArt.TRI, BoaArt.TRI, ux / s, uy / s, vx / s, vy / s, ox, oy, argb);
    }

    private static float dist(float ax, float ay, float bx, float by) {
        float dx = ax - bx;
        float dy = ay - by;
        return (float) Math.sqrt(dx * dx + dy * dy);
    }

    /** Sutherland-Hodgman against the near plane, from px/py/pz into qx/qy/qz. */
    private int clip(int n) {
        int m = 0;
        for (int i = 0; i < n; i++) {
            int j = (i + 1) % n;
            boolean in = pz[i] >= NEAR;
            boolean next = pz[j] >= NEAR;
            if (in) {
                qx[m] = px[i];
                qy[m] = py[i];
                qz[m] = pz[i];
                m++;
            }
            if (in != next) {
                float t = (NEAR - pz[i]) / (pz[j] - pz[i]);
                qx[m] = px[i] + (px[j] - px[i]) * t;
                qy[m] = py[i] + (py[j] - py[i]) * t;
                qz[m] = NEAR;
                m++;
            }
        }
        return m;
    }

    /** One inked edge, clipped to the near plane. */
    private void edge(BoaDrawList out, float ax, float ay, float az, float bx, float by, float bz) {
        if (az < NEAR && bz < NEAR) {
            return;
        }
        if (az < NEAR) {
            float t = (NEAR - az) / (bz - az);
            ax += (bx - ax) * t;
            ay += (by - ay) * t;
            az = NEAR;
        } else if (bz < NEAR) {
            float t = (NEAR - bz) / (az - bz);
            bx += (ax - bx) * t;
            by += (ay - by) * t;
            bz = NEAR;
        }
        float x0 = pose.centreX + pose.focal * ax / az;
        float y0 = pose.centreY - pose.focal * ay / az;
        float x1 = pose.centreX + pose.focal * bx / bz;
        float y1 = pose.centreY - pose.focal * by / bz;
        float dx = x1 - x0;
        float dy = y1 - y0;
        float len = (float) Math.sqrt(dx * dx + dy * dy);
        if (len < 0.01F) {
            return;
        }
        // Run on by half a width each end, so the corners of an outline close.
        float ex = dx / len * pose.ink * 0.5F;
        float ey = dy / len * pose.ink * 0.5F;
        out.line(x0 - ex, y0 - ey, x1 + ex, y1 + ey, pose.ink, BoaArt.INK);
    }

    /**
     * The eyepiece glass: a dark lens with the light caught in its upper rim and a glint, going to
     * black as the camera goes in. Drawn under the rubber lip, which is drawn again over it to tidy
     * the edge of the shading.
     */
    private void glass(BoaDrawList out) {
        float dark = pose.glassDark;
        int base = lerp(0xFF1B4E58, 0xFF020404, dark);
        int deep = lerp(0xFF0C2327, 0xFF020404, dark);
        disc(out, 0.0F, 0.0F, GLASS_R, base);
        disc(out, 0.035F, -0.035F, GLASS_R * 0.97F, deep);
        drawMesh(out, lip);
        if (dark < 0.95F) {
            int glint = (int) (255 * 0.85F * (1.0F - dark)) << 24 | 0xFFFFFF;
            disc(out, -0.085F, 0.085F, 0.035F, glint);
        }
    }

    /** A disc on the plane of the glass, centred off the scope's axis by (ox, oy). */
    private void disc(BoaDrawList out, float ox, float oy, float r, int argb) {
        for (int k = 0; k < GLASS_SIDES; k++) {
            float x = ox + glassX[k] * r;
            float y = SCOPE_Y + oy + glassY[k] * r;
            float z = EYEPIECE_Z - 0.002F;
            float wx = world(0, x, y, z);
            float wy = world(1, x, y, z);
            float wz = world(2, x, y, z);
            float dx = wx - pose.camX;
            float dy = wy - pose.camY;
            float dz = wz - pose.camZ;
            px[k] = c00 * dx + c01 * dy + c02 * dz;
            py[k] = c10 * dx + c11 * dy + c12 * dz;
            pz[k] = c20 * dx + c21 * dy + c22 * dz;
        }
        polygon(out, GLASS_SIDES, argb);
    }

    /**
     * Where a point of the rifle lands on screen in this pose, or null behind the camera. The scene
     * uses it to put the wide view of the bayou where the barrel is pointing.
     */
    float[] project(Pose p, float x, float y, float z) {
        this.pose = p;
        setup(p);
        float wx = world(0, x, y, z);
        float wy = world(1, x, y, z);
        float wz = world(2, x, y, z);
        float dx = wx - pose.camX;
        float dy = wy - pose.camY;
        float dz = wz - pose.camZ;
        float cxv = c00 * dx + c01 * dy + c02 * dz;
        float cyv = c10 * dx + c11 * dy + c12 * dz;
        float czv = c20 * dx + c21 * dy + c22 * dz;
        if (czv < NEAR) {
            return null;
        }
        return new float[]{pose.centreX + pose.focal * cxv / czv, pose.centreY - pose.focal * cyv / czv};
    }

    private static int lerp(int a, int b, float t) {
        t = Math.max(0.0F, Math.min(1.0F, t));
        int ar = (a >> 16) & 0xFF;
        int ag = (a >> 8) & 0xFF;
        int ab = a & 0xFF;
        return 0xFF000000 | ((int) (ar + (((b >> 16) & 0xFF) - ar) * t) << 16)
                | ((int) (ag + (((b >> 8) & 0xFF) - ag) * t) << 8)
                | (int) (ab + ((b & 0xFF) - ab) * t);
    }
}
