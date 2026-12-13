package com.butcher.render;

/**
 * A flat item texture turned about its upright on the screen, as a dropped item turns: it narrows as it goes edge-on and
 * shows a texel of thickness, never mirrored (a flipped quad may be culled). Pure - drawn through a Canvas - so a scene
 * and its offline preview show the same thing. An animated texture (Divan's Alloy) plays its .mcmeta frames.
 */
public final class ItemSprite {
    private ItemSprite() {}

    public static void spin(ChopScene.Canvas c, String key, float cx, float cy, float size, float yawDeg, float alpha) {
        if (alpha <= 0.02f || size < 2f) return;
        double yaw = Math.toRadians(yawDeg);
        float cs = (float) Math.cos(yaw), sn = (float) Math.sin(yaw);
        float wdt = size * Math.max(0.08f, Math.abs(cs));
        int ts = c.textureSize(key);
        float[] fr = c.frameNow(key);
        int v0 = fr == null ? 0 : Math.round(fr[0]) * ts;
        float texel = size / ts;
        int layers = 4;
        int a8 = Math.round(255 * Math.max(0f, Math.min(1f, alpha * ChopScene.sceneAlpha)));
        float ink = Math.max(1.2f, size / 18f);
        float edge = sn * texel * 0.5f * (cs >= 0 ? 1f : -1f);
        float fx = cx - wdt / 2f + edge * (layers - 1) / 2f, fy = cy - size / 2f;
        for (float[] o : ChopScene.INK) c.quad(key, fx + o[0] * ink, fy + o[1] * ink, wdt, 0f, 0f, size, 0, v0, ts, ts, a8 << 24);
        for (int l = 0; l < layers; l++) {
            // The back layers darker: the edge reads as thickness.
            float k = l == layers - 1 ? 1f : 0.5f + 0.1f * l;
            int v = ChopScene.channel(k);
            float ox = cx - wdt / 2f + edge * (l - (layers - 1) / 2f) + edge * (layers - 1) / 2f;
            c.quad(key, ox, fy, wdt, 0f, 0f, size, 0, v0, ts, ts, a8 << 24 | v << 16 | v << 8 | v);
            if (l == layers - 1 && fr != null && fr[2] > 0.02f) {
                int na = Math.round(a8 * fr[2]);
                c.quad(key, ox, fy, wdt, 0f, 0f, size, 0, Math.round(fr[1]) * ts, ts, ts, na << 24 | 0xFFFFFF);
            }
        }
    }

    /** Where a slab's quads go: a scene's Canvas ({@code c::quad}), or the game's GUI directly. */
    public interface Quads {
        void quad(String tex, float ox, float oy, float ux, float uy, float vx, float vy, int u0, int v0, int uw, int vh, int argb);
    }

    /**
     * A flat item as a real slab one texel thick, the way the game builds a dropped item's model: its picture on the
     * front and the back, and a wall along every edge between a solid texel and a clear one, each wall in the colour of
     * the texel it closes. Turned {@code yawDeg} about its upright and tipped {@code pitchDeg} towards the camera (the
     * top edges show), orthographic, centred on ({@code cx}, {@code cy}), {@code size} across. An outline is stamped
     * round the whole silhouette first. {@code glintKey} non-null lays the enchantment glint over the front, solid
     * texels only, scrolling by {@code glintMs}. {@code px} is the texture's pixels ({@code tw} x {@code th}; taller is a
     * strip of square frames, {@code frame} the one shown). Pure: game and preview draw it alike.
     */
    public static void solid(Quads q, String key, int[] px, int tw, int th, int frame, float cx, float cy, float size,
                             float alpha, float yawDeg, float pitchDeg, String glintKey, long glintMs, int glintRgb) {
        if (alpha <= 0.02f || size < 2f || px == null || tw <= 0) return;
        int ts = tw;
        int frames = Math.max(1, th / ts);
        frame = Math.floorMod(frame, frames);
        Shape sh = shape(key, px, tw, frame);
        int v0 = frame * ts;
        int a8 = Math.round(255 * Math.max(0f, Math.min(1f, alpha)));
        float t = size / ts, half = size / 2f, d = t;

        double yaw = Math.toRadians(yawDeg), pitch = Math.toRadians(pitchDeg);
        float cyw = (float) Math.cos(yaw), syw = (float) Math.sin(yaw);
        float cp = (float) Math.cos(pitch), sp = (float) Math.sin(pitch);
        // Rows of the rotation, yaw about y then pitch about x; local x right, y up, z out of the picture.
        float r00 = cyw, r01 = 0f, r02 = syw;
        float r10 = sp * syw, r11 = cp, r12 = -sp * cyw;
        float r20 = -cp * syw, r21 = sp, r22 = cp * cyw;
        // Screen vectors of the three local axes.
        float xX = r00, xY = -r10, xZ = r20;
        float yX = r01, yY = -r11, yZ = r21;
        float zX = r02, zY = -r12, zZ = r22;

        float frontZ = zZ;
        boolean front = frontZ >= 0f;
        // The visible picture face sits on the camera's side, at z = +d/2 (front) or -d/2 (back).
        float faceZ = front ? d / 2f : -d / 2f;
        float hideZ = -faceZ;

        // ---- the outline: the picture at both its faces, black, stamped round (from behind, the face it shows only)
        float ink = Math.max(1.2f, size / 18f);
        for (float z : front ? new float[]{faceZ, hideZ} : new float[]{faceZ}) {
            for (float[] o : ChopScene.INK) {
                picture(q, key, front, cx + o[0] * ink, cy + o[1] * ink, half, z, t, ts, v0, xX, xY, yX, yY, zX, zY, a8 << 24);
            }
        }

        // ---- the walls, each facing the camera, darker than the picture
        int wallSide = shadeOf(0.66f), wallTop = shadeOf(0.9f), wallBottom = shadeOf(0.5f);
        boolean seeLeft = -xZ > 0f, seeRight = xZ > 0f, seeTop = yZ > 0f, seeBottom = -yZ > 0f;
        for (int[] r : sh.cols) {
            // {column, first row, rows, which side: 0 left, 1 right}
            boolean left = r[3] == 0;
            if (left ? !seeLeft : !seeRight) continue;
            float x = -half + (left ? r[0] : r[0] + 1) * t, y = half - r[1] * t;
            float ox = cx + x * xX + y * yX + (d / 2f) * zX, oy = cy + x * xY + y * yY + (d / 2f) * zY;
            // u across the thickness (the column itself in the texture), v down the run.
            face(q, key, ox, oy, -d * zX, -d * zY, -r[2] * t * yX, -r[2] * t * yY, r[0], v0 + r[1], 1, r[2], a8 << 24 | wallSide);
        }
        for (int[] r : sh.rows) {
            // {row, first column, columns, which side: 0 top, 1 bottom}
            boolean top = r[3] == 0;
            if (top ? !seeTop : !seeBottom) continue;
            float x = -half + r[1] * t, y = half - (top ? r[0] : r[0] + 1) * t;
            float ox = cx + x * xX + y * yX + (d / 2f) * zX, oy = cy + x * xY + y * yY + (d / 2f) * zY;
            face(q, key, ox, oy, r[2] * t * xX, r[2] * t * xY, -d * zX, -d * zY, r[1], v0 + r[0], r[2], 1, a8 << 24 | (top ? wallTop : wallBottom));
        }

        // ---- the picture on the side the camera sees
        picture(q, key, front, cx, cy, half, faceZ, t, ts, v0, xX, xY, yX, yY, zX, zY, a8 << 24 | shadeOf(front ? 1f : 0.82f));

        // ---- the glint, over solid texels only: a strip per run of them along each row
        if (glintKey != null) {
            int ga = Math.round(a8 * 0.62f);
            int scrollU = (int) Math.floorMod(glintMs / 28L, 64L), scrollV = (int) Math.floorMod(glintMs / 61L, 64L);
            // The glint texture is 128 across: an item's 16 texels take 64 of it, so a scrolled run never runs off it.
            int k = Math.max(1, 64 / ts);
            float gz = faceZ + (front ? 0.01f : -0.01f);
            for (int[] r : sh.solid) {
                // {row, first column, columns}
                float x = -half + r[1] * t, y = half - r[0] * t;
                float gx = cx + x * xX + y * yX + gz * zX, gy = cy + x * xY + y * yY + gz * zY;
                face(q, glintKey, gx, gy, r[2] * t * xX, r[2] * t * xY, -t * yX, -t * yY,
                        scrollU + r[1] * k, scrollV + r[0] * k, r[2] * k, k, ga << 24 | (glintRgb & 0xFFFFFF));
            }
        }
    }

    /**
     * The picture at depth {@code z}. From the front it is one quad. From behind it must show mirror-image, and a quad
     * wound the other way can only be turned round, which un-mirrors it - so it goes column by column, each a texel wide
     * in its own mirrored place, where turning one round changes nothing that shows.
     */
    private static void picture(Quads q, String key, boolean front, float cx, float cy, float half, float z, float t, int ts,
                                int v0, float xX, float xY, float yX, float yY, float zX, float zY, int argb) {
        float size = 2f * half;
        if (front) {
            float ox = cx + (-half) * xX + half * yX + z * zX, oy = cy + (-half) * xY + half * yY + z * zY;
            face(q, key, ox, oy, size * xX, size * xY, -size * yX, -size * yY, 0, v0, ts, ts, argb);
            return;
        }
        for (int i = 0; i < ts; i++) {
            float x = -half + i * t;
            float ox = cx + x * xX + half * yX + z * zX, oy = cy + x * xY + half * yY + z * zY;
            face(q, key, ox, oy, t * xX, t * xY, -size * yX, -size * yY, i, v0, 1, ts, argb);
        }
    }

    /** A quad, turned round if the camera sees it from behind (the GUI drops a quad wound the other way). */
    private static void face(Quads q, String tex, float ox, float oy, float ux, float uy, float vx, float vy,
                             int u0, int v0, int uw, int vh, int argb) {
        if (ux * vy - uy * vx < 0f) {
            ox += ux;
            oy += uy;
            ux = -ux;
            uy = -uy;
        }
        q.quad(tex, ox, oy, ux, uy, vx, vy, u0, v0, uw, vh, argb);
    }

    private static int shadeOf(float k) {
        int v = ChopScene.channel(k);
        return v << 16 | v << 8 | v;
    }

    /** A frame's edges: walls down the columns and along the rows, and the runs of solid texels. */
    private record Shape(int[][] cols, int[][] rows, int[][] solid) {}

    private static final java.util.Map<String, Shape> SHAPES = new java.util.HashMap<>();

    private static Shape shape(String key, int[] px, int ts, int frame) {
        String k = key + "#" + frame;
        Shape s = SHAPES.get(k);
        if (s != null) return s;
        boolean[] on = new boolean[ts * ts];
        for (int j = 0; j < ts; j++) for (int i = 0; i < ts; i++) {
            int idx = (frame * ts + j) * ts + i;
            on[j * ts + i] = idx < px.length && (px[idx] >>> 24) >= 128;
        }
        java.util.List<int[]> cols = new java.util.ArrayList<>(), rows = new java.util.ArrayList<>(), solid = new java.util.ArrayList<>();
        for (int side = 0; side < 2; side++) {
            int dx = side == 0 ? -1 : 1;
            for (int i = 0; i < ts; i++) {
                int run = -1;
                for (int j = 0; j <= ts; j++) {
                    boolean wall = j < ts && on[j * ts + i] && !(i + dx >= 0 && i + dx < ts && on[j * ts + i + dx]);
                    if (wall && run < 0) run = j;
                    if (!wall && run >= 0) {
                        cols.add(new int[]{i, run, j - run, side});
                        run = -1;
                    }
                }
            }
            int dy = side == 0 ? -1 : 1;
            for (int j = 0; j < ts; j++) {
                int run = -1;
                for (int i = 0; i <= ts; i++) {
                    boolean wall = i < ts && on[j * ts + i] && !(j + dy >= 0 && j + dy < ts && on[(j + dy) * ts + i]);
                    if (wall && run < 0) run = i;
                    if (!wall && run >= 0) {
                        rows.add(new int[]{j, run, i - run, side});
                        run = -1;
                    }
                }
            }
        }
        for (int j = 0; j < ts; j++) {
            int run = -1;
            for (int i = 0; i <= ts; i++) {
                boolean solidHere = i < ts && on[j * ts + i];
                if (solidHere && run < 0) run = i;
                if (!solidHere && run >= 0) {
                    solid.add(new int[]{j, run, i - run});
                    run = -1;
                }
            }
        }
        s = new Shape(cols.toArray(new int[0][]), rows.toArray(new int[0][]), solid.toArray(new int[0][]));
        if (SHAPES.size() > 256) SHAPES.clear();
        SHAPES.put(k, s);
        return s;
    }
}
