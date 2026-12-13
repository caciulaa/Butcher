package com.butcher.render;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import net.minecraft.client.Minecraft;
import net.minecraft.resources.Identifier;

import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.HashMap;
import java.util.Map;

/**
 * Textures read out of whatever resource packs are loaded - Hypixel's own SkyBlock pack above all - adopted into the
 * TextureBank to draw, never bundled. An animated one (Divan's Alloy: frames stacked down a strip, its .mcmeta saying
 * which in what order and how long each holds) is played as the game plays it, {@link #frameNow} giving the frame.
 */
public final class PackTextures {
    private PackTextures() {}

    /** {width, height} by bank key; a path no pack has is not remembered (the pack may come with the server). */
    private static final Map<String, int[]> SIZES = new HashMap<>();
    /** An animated texture's frames (in play order) and ticks per frame, by bank key; absent for a still one. */
    private static final Map<String, Anim> ANIMS = new HashMap<>();
    /** Every texture's pixels (ARGB, row by row, the whole strip for an animated one), by bank key - for the 3D item. */
    private static final Map<String, int[]> PIXELS = new HashMap<>();
    /** An item model's flat texture path, or "" when it has none (a block, a layered or tinted item), by model id. */
    private static final Map<String, String> ITEM_TEXTURES = new HashMap<>();

    public record Anim(int[] frames, int[] ticks, boolean interpolate, int count) {}

    /** The bank key of {@code path} ("hypixel_skyblock:textures/item/....png") out of the loaded packs, or null. */
    public static String get(String path) {
        Identifier id = Identifier.tryParse(path);
        if (id == null) return null;
        var res = Minecraft.getInstance().getResourceManager().getResource(id);
        if (res.isEmpty()) return null;
        String key = "rngpack:" + path;
        int[] size = SIZES.get(key);
        if (size == null) {
            try (InputStream in = res.get().open()) {
                java.awt.image.BufferedImage img = javax.imageio.ImageIO.read(in);
                if (img == null) return null;
                size = new int[]{img.getWidth(), img.getHeight()};
                SIZES.put(key, size);
                PIXELS.put(key, img.getRGB(0, 0, size[0], size[1], null, 0, size[0]));
            } catch (Exception e) {
                return null;
            }
            readAnim(key, id, size);
        }
        TextureBank.adopt(key, id, size[0], size[1]);
        return key;
    }

    private static void readAnim(String key, Identifier id, int[] size) {
        if (size[1] <= size[0] || size[1] % size[0] != 0) return;
        int count = size[1] / size[0];
        Identifier meta = Identifier.tryParse(id + ".mcmeta");
        if (meta == null) return;
        var res = Minecraft.getInstance().getResourceManager().getResource(meta);
        if (res.isEmpty()) return;
        try (InputStream in = res.get().open()) {
            Anim a = parse(JsonParser.parseReader(new InputStreamReader(in, StandardCharsets.UTF_8)).getAsJsonObject(), count);
            if (a != null) ANIMS.put(key, a);
        } catch (Exception e) {
            // A broken .mcmeta shows the first frame.
        }
    }

    /** An .mcmeta's animation: frames as numbers or {index, time}; the default order is top to bottom. */
    public static Anim parse(JsonObject root, int count) {
        if (!root.has("animation")) return null;
        JsonObject an = root.getAsJsonObject("animation");
        int frametime = an.has("frametime") ? Math.max(1, an.get("frametime").getAsInt()) : 1;
        boolean interp = an.has("interpolate") && an.get("interpolate").getAsBoolean();
        int[] frames, ticks;
        if (an.has("frames")) {
            JsonArray arr = an.getAsJsonArray("frames");
            frames = new int[arr.size()];
            ticks = new int[arr.size()];
            for (int i = 0; i < arr.size(); i++) {
                JsonElement e = arr.get(i);
                if (e.isJsonObject()) {
                    frames[i] = e.getAsJsonObject().get("index").getAsInt();
                    ticks[i] = e.getAsJsonObject().has("time") ? Math.max(1, e.getAsJsonObject().get("time").getAsInt()) : frametime;
                } else {
                    frames[i] = e.getAsInt();
                    ticks[i] = frametime;
                }
                frames[i] = Math.floorMod(frames[i], count);
            }
        } else {
            frames = new int[count];
            ticks = new int[count];
            for (int i = 0; i < count; i++) {
                frames[i] = i;
                ticks[i] = frametime;
            }
        }
        if (frames.length == 0) return null;
        return new Anim(frames, ticks, interp, count);
    }

    public static int width(String key) {
        int[] s = SIZES.get(key);
        return s == null ? 16 : s[0];
    }

    /** {this frame, the next, how far to it 0..1 (0 unless it interpolates)} now; null for a still texture. */
    public static float[] frameNow(String key) {
        Anim a = ANIMS.get(key);
        return a == null ? null : frameAt(a, System.currentTimeMillis());
    }

    /** The frame of {@code a} at {@code ms} - a game tick is 50 ms. */
    public static float[] frameAt(Anim a, long ms) {
        int total = 0;
        for (int t : a.ticks()) total += t;
        float tick = (ms % (total * 50L)) / 50f;
        int i = 0;
        while (i < a.frames().length - 1 && tick >= a.ticks()[i]) {
            tick -= a.ticks()[i];
            i++;
        }
        int next = a.frames()[(i + 1) % a.frames().length];
        float k = a.interpolate() ? Math.min(1f, tick / a.ticks()[i]) : 0f;
        return new float[]{a.frames()[i], next, k};
    }

    public static int height(String key) {
        int[] s = SIZES.get(key);
        return s == null ? 16 : s[1];
    }

    /** The texture's pixels (ARGB, the whole strip), or null if it was never read. */
    public static int[] pixels(String key) {
        return PIXELS.get(key);
    }

    /**
     * The flat texture an item model is drawn with ("minecraft:textures/item/diamond.png" for "minecraft:diamond"), or
     * null when it is not one flat layer: a block, an item with an overlay or a tint, or anything the game builds
     * specially. Read through the loaded packs: the item's definition (items/), its model, and the models it inherits,
     * until one names layer0 and the chain reaches the game's generated item.
     */
    public static String itemTexture(String model) {
        if (model == null) return null;
        String known = ITEM_TEXTURES.get(model);
        if (known != null) return known.isEmpty() ? null : known;
        String found = null;
        try {
            found = resolveItem(model);
        } catch (Exception e) {
            found = null;
        }
        ITEM_TEXTURES.put(model, found == null ? "" : found);
        return found;
    }

    private static String resolveItem(String model) throws Exception {
        Identifier item = Identifier.tryParse(model);
        if (item == null) return null;
        String modelId = null;
        JsonObject def = json(Identifier.fromNamespaceAndPath(item.getNamespace(), "items/" + item.getPath() + ".json"));
        if (def != null && def.has("model") && def.get("model").isJsonObject()) {
            JsonObject m = def.getAsJsonObject("model");
            String type = m.has("type") ? m.get("type").getAsString() : "";
            if (!type.endsWith("model") || m.has("tints") || !m.has("model")) return null;
            modelId = m.get("model").getAsString();
        }
        if (modelId == null) modelId = item.getNamespace() + ":item/" + item.getPath();
        String layer0 = null;
        boolean generated = false;
        for (int depth = 0; depth < 8 && modelId != null; depth++) {
            Identifier mid = Identifier.tryParse(modelId);
            if (mid == null) return null;
            String path = mid.getPath();
            if (path.equals("item/generated") || path.equals("builtin/generated") || path.startsWith("item/handheld")) {
                generated = true;
                break;
            }
            JsonObject m = json(Identifier.fromNamespaceAndPath(mid.getNamespace(), "models/" + path + ".json"));
            if (m == null) return null;
            if (m.has("elements")) return null;
            if (m.has("textures")) {
                JsonObject tex = m.getAsJsonObject("textures");
                if (tex.has("layer1")) return null;
                if (layer0 == null && tex.has("layer0")) layer0 = tex.get("layer0").getAsString();
            }
            modelId = m.has("parent") ? m.get("parent").getAsString() : null;
            if (modelId != null && !modelId.contains(":")) modelId = "minecraft:" + modelId;
        }
        if (!generated || layer0 == null) return null;
        Identifier tex = Identifier.tryParse(layer0.contains(":") ? layer0 : "minecraft:" + layer0);
        if (tex == null) return null;
        return tex.getNamespace() + ":textures/" + tex.getPath() + ".png";
    }

    private static JsonObject json(Identifier id) {
        var res = Minecraft.getInstance().getResourceManager().getResource(id);
        if (res.isEmpty()) return null;
        try (InputStream in = res.get().open()) {
            var e = JsonParser.parseReader(new InputStreamReader(in, StandardCharsets.UTF_8));
            return e.isJsonObject() ? e.getAsJsonObject() : null;
        } catch (Exception e) {
            return null;
        }
    }
}
