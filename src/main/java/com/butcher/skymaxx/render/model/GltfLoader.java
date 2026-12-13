package com.butcher.skymaxx.render.model;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;

import javax.imageio.ImageIO;
import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.Reader;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Base64;
import java.util.List;

/**
 * Reads the Blockbench glTF exports the totem is built from.
 *
 * <p>This is not a general glTF implementation and does not try to be. It handles exactly what
 * Blockbench writes for a boxy Minecraft model: embedded base64 buffers, one embedded PNG, and
 * primitives that are six quads of four vertices with POSITION, NORMAL and TEXCOORD_0. Anything it
 * does not recognise is skipped rather than throwing, so a hand edited model that is slightly off
 * still renders whatever parts of it made sense.
 *
 * <p>Two deliberate departures from the file:
 *
 * <ul>
 *   <li><b>Node rotations are ignored by default.</b> A skin exported from Blockbench carries the
 *       viewport idle pose - the head tilted a few degrees, the limbs swung. Four identically
 *       tilted heads stacked up read as a leaning tower rather than a totem, so the totem asks for
 *       the rest pose. Translations are always applied; pass posed to honour the rotations.</li>
 *   <li><b>The model is turned to face the camera.</b> Minecraft models face north, which is -Z, so
 *       everything is spun half a turn on load. After that the convention the rest of the mod uses
 *       holds: yaw 0 shows the carved face, yaw 180 shows the back.</li>
 * </ul>
 */
public final class GltfLoader {

    /** Alpha at or below this counts as empty, matching the alphaCutoff Blockbench writes. */
    private static final int ALPHA_CUTOFF = 12;

    private GltfLoader() {
    }

    /**
     * @param in       the .gltf file
     * @param override a skin to use instead of the one embedded in the file, or null
     * @param posed    honour node rotations; see the class note
     */
    public static TikiModel load(InputStream in, BufferedImage override, boolean posed)
            throws IOException {
        JsonObject root;
        try (Reader reader = new InputStreamReader(in, StandardCharsets.UTF_8)) {
            root = JsonParser.parseReader(reader).getAsJsonObject();
        }

        byte[][] buffers = readBuffers(root);
        BufferedImage skin = override != null ? override : readImage(root);
        if (skin == null) {
            throw new IOException("no texture in the model and no override supplied");
        }

        List<TikiModel.Quad> quads = new ArrayList<>();
        List<Box> boxes = new ArrayList<>();
        JsonArray nodes = array(root, "nodes");

        for (JsonElement sceneNode : sceneRoots(root)) {
            walk(root, buffers, skin, nodes, sceneNode.getAsInt(),
                    0.0F, 0.0F, 0.0F, identity(), posed, quads, boxes);
        }

        if (quads.isEmpty()) {
            throw new IOException("model has no visible faces");
        }

        float minY = Float.MAX_VALUE;
        float maxY = -Float.MAX_VALUE;
        float radiusSq = 0.0F;
        float halfX = 0.0F;
        float halfZ = 0.0F;
        for (TikiModel.Quad q : quads) {
            for (int corner = 0; corner < 4; corner++) {
                float a = (corner & 1) == 0 ? 0.0F : 1.0F;
                float b = (corner & 2) == 0 ? 0.0F : 1.0F;
                float x = q.ox + q.ux * a + q.vx * b;
                float y = q.oy + q.uy * a + q.vy * b;
                float z = q.oz + q.uz * a + q.vz * b;
                minY = Math.min(minY, y);
                maxY = Math.max(maxY, y);
                radiusSq = Math.max(radiusSq, x * x + z * z);
                halfX = Math.max(halfX, Math.abs(x));
                halfZ = Math.max(halfZ, Math.abs(z));
            }
        }

        int[] bottomRect = null;
        int bottomInk = 0;
        for (TikiModel.Quad q : quads) {
            if (q.ny > -0.9F) {
                continue;
            }
            int ink = inkCount(skin, new int[]{q.u0, q.v0, q.u0 + q.uw, q.v0 + q.vh});
            if (ink > bottomInk) {
                bottomInk = ink;
                bottomRect = new int[]{q.u0, q.v0, q.uw, q.vh};
            }
        }

        Box core = core(boxes);
        float coreHeight = core == null ? 0.0F : core.maxY - core.minY;
        float coreCentre = core == null ? 0.0F : (core.minY + core.maxY) * 0.5F;
        float coreHalfX = core == null ? 0.0F : core.halfX;
        float coreHalfZ = core == null ? 0.0F : core.halfZ;

        return new TikiModel(quads, skin, minY, maxY, (float) Math.sqrt(radiusSq),
                coreHeight, coreCentre, halfX, halfZ, coreHalfX, coreHalfZ, bottomRect);
    }

    /**
     * The solid box at the heart of the model, which on any of these skins is the head.
     *
     * <p>Picked by painted area rather than by name or by order, because the file has neither: a
     * Blockbench export is an anonymous pile of primitives. The head is the only box whose six faces
     * are painted right through, so it wins on ink by a wide margin over a hat layer that is mostly
     * fronds and holes. Ties are broken on height, so a model built as one solid box still answers.
     */
    private static Box core(List<Box> boxes) {
        Box best = null;
        for (Box box : boxes) {
            if (box.ink <= 0) {
                continue;
            }
            if (best == null || box.ink > best.ink
                    || (box.ink == best.ink && box.maxY - box.minY > best.maxY - best.minY)) {
                best = box;
            }
        }
        return best;
    }

    /** Extent of one primitive, and how much of its texture is actually painted. */
    private static final class Box {
        float minY = Float.MAX_VALUE;
        float maxY = -Float.MAX_VALUE;
        float halfX;
        float halfZ;
        int ink;
    }

    // ------------------------------------------------------------- traversal

    private static void walk(JsonObject root, byte[][] buffers, BufferedImage skin, JsonArray nodes,
                             int index, float tx, float ty, float tz, float[] rot, boolean posed,
                             List<TikiModel.Quad> out, List<Box> boxes) {
        if (index < 0 || index >= nodes.size()) {
            return;
        }
        JsonObject node = nodes.get(index).getAsJsonObject();

        float[] local = identity();
        if (posed && node.has("rotation")) {
            local = quaternionToMatrix(floats(node.getAsJsonArray("rotation")));
        }
        float[] combined = multiply(rot, local);

        float lx = 0.0F;
        float ly = 0.0F;
        float lz = 0.0F;
        if (node.has("translation")) {
            float[] t = floats(node.getAsJsonArray("translation"));
            lx = t[0];
            ly = t[1];
            lz = t[2];
        }
        // world = parent then local, so the child offset is rotated by the parent orientation.
        float wx = tx + rot[0] * lx + rot[1] * ly + rot[2] * lz;
        float wy = ty + rot[3] * lx + rot[4] * ly + rot[5] * lz;
        float wz = tz + rot[6] * lx + rot[7] * ly + rot[8] * lz;

        if (node.has("mesh")) {
            emit(root, buffers, skin, node.get("mesh").getAsInt(), wx, wy, wz, combined, out, boxes);
        }
        if (node.has("children")) {
            for (JsonElement child : node.getAsJsonArray("children")) {
                walk(root, buffers, skin, nodes, child.getAsInt(), wx, wy, wz, combined, posed, out,
                        boxes);
            }
        }
    }

    private static void emit(JsonObject root, byte[][] buffers, BufferedImage skin, int meshIndex,
                             float tx, float ty, float tz, float[] rot, List<TikiModel.Quad> out,
                             List<Box> boxes) {
        JsonArray meshes = array(root, "meshes");
        if (meshIndex < 0 || meshIndex >= meshes.size()) {
            return;
        }
        for (JsonElement primElement : meshes.get(meshIndex).getAsJsonObject()
                .getAsJsonArray("primitives")) {
            JsonObject prim = primElement.getAsJsonObject();
            JsonObject attributes = prim.getAsJsonObject("attributes");
            if (!attributes.has("POSITION") || !attributes.has("TEXCOORD_0")
                    || !attributes.has("NORMAL")) {
                continue;
            }

            float[][] pos = readAccessor(root, buffers, attributes.get("POSITION").getAsInt(), 3);
            float[][] nrm = readAccessor(root, buffers, attributes.get("NORMAL").getAsInt(), 3);
            float[][] uv = readAccessor(root, buffers, attributes.get("TEXCOORD_0").getAsInt(), 2);
            if (pos == null || nrm == null || uv == null || pos.length % 4 != 0
                    || nrm.length < pos.length || uv.length < pos.length) {
                continue;
            }

            int faces = pos.length / 4;
            int[][] rects = new int[faces][];
            float[][] normals = new float[faces][];
            for (int f = 0; f < faces; f++) {
                rects[f] = rectFor(uv, f * 4, skin.getWidth(), skin.getHeight());
                normals[f] = nrm[f * 4];
            }

            Box box = new Box();
            for (int f = 0; f < faces; f++) {
                int[] rect = rects[f];
                if (rect == null) {
                    continue;
                }
                int ink = inkCount(skin, rect);
                if (ink <= 0) {
                    continue;
                }
                box.ink += ink;
                int[] blank = blankRectFor(rects, normals, f, skin);
                TikiModel.Quad quad = buildQuad(pos, uv, normals[f], f * 4, rect, blank,
                        tx, ty, tz, rot, skin);
                if (quad != null) {
                    out.add(quad);
                    for (int corner = 0; corner < 4; corner++) {
                        float a = (corner & 1) == 0 ? 0.0F : 1.0F;
                        float b = (corner & 2) == 0 ? 0.0F : 1.0F;
                        float y = quad.oy + quad.uy * a + quad.vy * b;
                        box.minY = Math.min(box.minY, y);
                        box.maxY = Math.max(box.maxY, y);
                        box.halfX = Math.max(box.halfX,
                                Math.abs(quad.ox + quad.ux * a + quad.vx * b));
                        box.halfZ = Math.max(box.halfZ,
                                Math.abs(quad.oz + quad.uz * a + quad.vz * b));
                    }
                }
            }
            if (box.ink > 0 && box.maxY > box.minY) {
                boxes.add(box);
            }
        }
    }

    /**
     * The rectangle a blanked face borrows: the matching face on the opposite side of the same box.
     * On a tiki head that is the back of the skull, which is plain wood - so a mask that did not
     * land shows bare timber where the carving would be. Null when the opposite face is empty, and a
     * blanked face with nothing to show simply is not drawn.
     */
    private static int[] blankRectFor(int[][] rects, float[][] normals, int face, BufferedImage skin) {
        float[] n = normals[face];
        if (n[0] == 0.0F && n[1] == 0.0F && n[2] == 0.0F) {
            return null;
        }
        for (int other = 0; other < rects.length; other++) {
            if (other == face || rects[other] == null) {
                continue;
            }
            float[] m = normals[other];
            if (n[0] + m[0] == 0.0F && n[1] + m[1] == 0.0F && n[2] + m[2] == 0.0F) {
                return hasInk(skin, rects[other]) ? rects[other] : null;
            }
        }
        return null;
    }

    private static TikiModel.Quad buildQuad(float[][] pos, float[][] uv, float[] normal, int base,
                                            int[] rect, int[] blank, float tx, float ty, float tz,
                                            float[] rot, BufferedImage skin) {
        int origin = -1;
        int alongU = -1;
        int alongV = -1;
        for (int i = 0; i < 4; i++) {
            int u = Math.round(uv[base + i][0] * skin.getWidth());
            int v = Math.round(uv[base + i][1] * skin.getHeight());
            boolean left = u == rect[0];
            boolean top = v == rect[1];
            if (left && top) {
                origin = base + i;
            } else if (!left && top) {
                alongU = base + i;
            } else if (left) {
                alongV = base + i;
            }
        }
        if (origin < 0 || alongU < 0 || alongV < 0) {
            // UVs that are not axis aligned; nothing sensible to blit.
            return null;
        }

        float[] o = transform(pos[origin], rot, tx, ty, tz);
        float[] a = transform(pos[alongU], rot, tx, ty, tz);
        float[] b = transform(pos[alongV], rot, tx, ty, tz);
        float[] n = rotate(normal, rot);

        // Minecraft models face north; spin the whole thing so the carving looks at the camera.
        o = faceCamera(o);
        a = faceCamera(a);
        b = faceCamera(b);
        n = faceCamera(n);

        boolean front = n[2] > 0.5F;

        return new TikiModel.Quad(
                o[0], o[1], o[2],
                a[0] - o[0], a[1] - o[1], a[2] - o[2],
                b[0] - o[0], b[1] - o[1], b[2] - o[2],
                n[0], n[1], n[2],
                rect[0], rect[1], rect[2] - rect[0], rect[3] - rect[1],
                blank == null ? null
                        : new int[]{blank[0], blank[1], blank[2] - blank[0], blank[3] - blank[1]},
                front);
    }

    /** Half a turn about the vertical axis. */
    private static float[] faceCamera(float[] p) {
        return new float[]{-p[0], p[1], -p[2]};
    }

    private static float[] transform(float[] p, float[] m, float tx, float ty, float tz) {
        float[] r = rotate(p, m);
        return new float[]{r[0] + tx, r[1] + ty, r[2] + tz};
    }

    private static float[] rotate(float[] p, float[] m) {
        return new float[]{
                m[0] * p[0] + m[1] * p[1] + m[2] * p[2],
                m[3] * p[0] + m[4] * p[1] + m[5] * p[2],
                m[6] * p[0] + m[7] * p[1] + m[8] * p[2]
        };
    }

    // -------------------------------------------------------------- textures

    /** Pixel bounds of a face texture rectangle, as u0, v0, u1, v1. */
    private static int[] rectFor(float[][] uv, int base, int width, int height) {
        int u0 = Integer.MAX_VALUE;
        int v0 = Integer.MAX_VALUE;
        int u1 = Integer.MIN_VALUE;
        int v1 = Integer.MIN_VALUE;
        for (int i = 0; i < 4; i++) {
            int u = Math.round(uv[base + i][0] * width);
            int v = Math.round(uv[base + i][1] * height);
            u0 = Math.min(u0, u);
            v0 = Math.min(v0, v);
            u1 = Math.max(u1, u);
            v1 = Math.max(v1, v);
        }
        u0 = Math.max(0, u0);
        v0 = Math.max(0, v0);
        u1 = Math.min(width, u1);
        v1 = Math.min(height, v1);
        return (u1 <= u0 || v1 <= v0) ? null : new int[]{u0, v0, u1, v1};
    }

    /**
     * Whether a rectangle has anything in it. The tiki skins only paint the head and its hat layer;
     * the body, arms and legs the exporter still writes are entirely transparent, so this is what
     * quietly reduces a twelve box player model to the two boxes that are actually a mask.
     */
    private static boolean hasInk(BufferedImage skin, int[] rect) {
        return inkCount(skin, rect) > 0;
    }

    /** How many texels of a rectangle are painted. Also how the solid core box is picked. */
    private static int inkCount(BufferedImage skin, int[] rect) {
        int ink = 0;
        for (int y = rect[1]; y < rect[3]; y++) {
            for (int x = rect[0]; x < rect[2]; x++) {
                if ((skin.getRGB(x, y) >>> 24) > ALPHA_CUTOFF) {
                    ink++;
                }
            }
        }
        return ink;
    }

    private static BufferedImage readImage(JsonObject root) throws IOException {
        if (!root.has("images")) {
            return null;
        }
        JsonArray images = root.getAsJsonArray("images");
        if (images.isEmpty()) {
            return null;
        }
        JsonObject image = images.get(0).getAsJsonObject();
        if (!image.has("uri")) {
            return null;
        }
        byte[] png = decodeDataUri(image.get("uri").getAsString());
        return png == null ? null : ImageIO.read(new ByteArrayInputStream(png));
    }

    // --------------------------------------------------------------- buffers

    private static byte[][] readBuffers(JsonObject root) throws IOException {
        JsonArray buffers = array(root, "buffers");
        byte[][] out = new byte[buffers.size()][];
        for (int i = 0; i < buffers.size(); i++) {
            JsonObject buffer = buffers.get(i).getAsJsonObject();
            if (!buffer.has("uri")) {
                throw new IOException("buffer " + i + " has no uri; .glb files are not supported");
            }
            out[i] = decodeDataUri(buffer.get("uri").getAsString());
            if (out[i] == null) {
                throw new IOException("buffer " + i + " is not embedded; an external .bin is not supported");
            }
        }
        return out;
    }

    private static byte[] decodeDataUri(String uri) {
        int comma = uri.indexOf(',');
        if (!uri.startsWith("data:") || comma < 0) {
            return null;
        }
        return Base64.getDecoder().decode(uri.substring(comma + 1));
    }

    /** Reads a float accessor, honouring byteStride. Returns null for anything unexpected. */
    private static float[][] readAccessor(JsonObject root, byte[][] buffers, int index, int components) {
        JsonArray accessors = array(root, "accessors");
        if (index < 0 || index >= accessors.size()) {
            return null;
        }
        JsonObject accessor = accessors.get(index).getAsJsonObject();
        if (!accessor.has("bufferView") || accessor.get("componentType").getAsInt() != 5126) {
            return null;
        }
        int count = accessor.get("count").getAsInt();

        JsonArray views = array(root, "bufferViews");
        int viewIndex = accessor.get("bufferView").getAsInt();
        if (viewIndex < 0 || viewIndex >= views.size()) {
            return null;
        }
        JsonObject view = views.get(viewIndex).getAsJsonObject();
        int bufferIndex = view.get("buffer").getAsInt();
        if (bufferIndex < 0 || bufferIndex >= buffers.length) {
            return null;
        }
        byte[] data = buffers[bufferIndex];

        int offset = optInt(view, "byteOffset", 0) + optInt(accessor, "byteOffset", 0);
        int stride = optInt(view, "byteStride", components * 4);

        ByteBuffer bb = ByteBuffer.wrap(data).order(ByteOrder.LITTLE_ENDIAN);
        float[][] out = new float[count][components];
        for (int i = 0; i < count; i++) {
            int base = offset + i * stride;
            if (base < 0 || base + components * 4 > data.length) {
                return null;
            }
            for (int c = 0; c < components; c++) {
                out[i][c] = bb.getFloat(base + c * 4);
            }
        }
        return out;
    }

    // ----------------------------------------------------------------- maths

    private static float[] identity() {
        return new float[]{1, 0, 0, 0, 1, 0, 0, 0, 1};
    }

    private static float[] multiply(float[] a, float[] b) {
        float[] out = new float[9];
        for (int r = 0; r < 3; r++) {
            for (int c = 0; c < 3; c++) {
                out[r * 3 + c] = a[r * 3] * b[c] + a[r * 3 + 1] * b[3 + c] + a[r * 3 + 2] * b[6 + c];
            }
        }
        return out;
    }

    private static float[] quaternionToMatrix(float[] q) {
        float x = q[0];
        float y = q[1];
        float z = q[2];
        float w = q[3];
        return new float[]{
                1 - 2 * (y * y + z * z), 2 * (x * y - z * w), 2 * (x * z + y * w),
                2 * (x * y + z * w), 1 - 2 * (x * x + z * z), 2 * (y * z - x * w),
                2 * (x * z - y * w), 2 * (y * z + x * w), 1 - 2 * (x * x + y * y)
        };
    }

    // ------------------------------------------------------------------ json

    private static JsonArray array(JsonObject root, String name) {
        return root.has(name) ? root.getAsJsonArray(name) : new JsonArray();
    }

    private static JsonArray sceneRoots(JsonObject root) {
        JsonArray scenes = array(root, "scenes");
        if (scenes.isEmpty()) {
            return new JsonArray();
        }
        int index = optInt(root, "scene", 0);
        if (index < 0 || index >= scenes.size()) {
            index = 0;
        }
        JsonObject scene = scenes.get(index).getAsJsonObject();
        return scene.has("nodes") ? scene.getAsJsonArray("nodes") : new JsonArray();
    }

    private static int optInt(JsonObject object, String name, int fallback) {
        return object.has(name) ? object.get(name).getAsInt() : fallback;
    }

    private static float[] floats(JsonArray array) {
        float[] out = new float[array.size()];
        for (int i = 0; i < out.length; i++) {
            out[i] = array.get(i).getAsFloat();
        }
        return out;
    }
}
