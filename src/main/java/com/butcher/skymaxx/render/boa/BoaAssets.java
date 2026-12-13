package com.butcher.skymaxx.render.boa;

import com.mojang.blaze3d.platform.NativeImage;
import com.butcher.skymaxx.SkyMaxx;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.texture.DynamicTexture;
import net.minecraft.resources.Identifier;

import javax.imageio.ImageIO;
import java.awt.image.BufferedImage;
import java.io.File;
import java.io.FileInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.util.EnumMap;
import java.util.Map;

/**
 * The Titanoboa's art, uploaded.
 *
 * <p>Its own loader rather than the totem's, and its own folders: a model dropped into
 * {@code config/skymaxx/models/boa/} replaces the shipped one, and a PNG named after a model in
 * {@code config/skymaxx/textures/boa/} replaces its skin. Nothing here touches the totem's art.
 */
public final class BoaAssets {

    private static final String RESOURCE = "/assets/butcher/skymaxx/models/boa/%s.gltf";

    private static final Map<BoaTex, Identifier> IDS = new EnumMap<>(BoaTex.class);
    private static BoaArtSet art;
    private static File modelDir;
    private static File textureDir;
    private static boolean ready;
    private static boolean failed;

    private BoaAssets() {
    }

    /** Called during client init, before anything renders. */
    public static void bind(File configDir) {
        modelDir = new File(configDir, "models/boa");
        textureDir = new File(configDir, "textures/boa");
    }

    public static boolean ready() {
        return ready;
    }

    public static BoaArtSet art() {
        return art;
    }

    public static Identifier id(BoaTex tex) {
        return IDS.get(tex);
    }

    /** Safe to call every frame; only the first successful call does any work. */
    public static void init() {
        if (ready || failed) {
            return;
        }
        try {
            art = BoaArtSet.build(BoaAssets::open, BoaAssets::skin);
            for (BoaTex tex : BoaTex.values()) {
                BufferedImage image = art.image(tex);
                if (image != null) {
                    IDS.put(tex, upload(tex.name().toLowerCase(java.util.Locale.ROOT), image));
                }
            }
            ready = true;
        } catch (Throwable t) {
            SkyMaxx.LOGGER.error("[SkyMaxx] could not build the Titanoboa's art", t);
            failed = true;
        }
    }

    /** Throws the textures away so the next frame rebuilds everything from disk. */
    public static void reload() {
        Minecraft mc = Minecraft.getInstance();
        for (Identifier id : IDS.values()) {
            try {
                mc.getTextureManager().release(id);
            } catch (Throwable ignored) {
                // A texture that was never registered is not worth a crash on a reload.
            }
        }
        IDS.clear();
        ready = false;
        failed = false;
        init();
    }

    private static InputStream open(String name) throws IOException {
        if (modelDir != null) {
            File custom = new File(modelDir, name + ".gltf");
            if (custom.isFile()) {
                SkyMaxx.LOGGER.info("[SkyMaxx] using custom Titanoboa model {}", custom);
                return new FileInputStream(custom);
            }
        }
        return BoaAssets.class.getResourceAsStream(String.format(RESOURCE, name));
    }

    private static BufferedImage skin(String name) {
        if (textureDir == null) {
            return null;
        }
        File file = new File(textureDir, name + ".png");
        if (!file.isFile()) {
            return null;
        }
        try {
            return ImageIO.read(file);
        } catch (Exception e) {
            SkyMaxx.LOGGER.warn("[SkyMaxx] could not read {}, using the built-in skin", file, e);
            return null;
        }
    }

    private static Identifier upload(String name, BufferedImage img) {
        int w = img.getWidth();
        int h = img.getHeight();
        NativeImage image = new NativeImage(w, h, false);
        for (int y = 0; y < h; y++) {
            for (int x = 0; x < w; x++) {
                int argb = img.getRGB(x, y);
                int a = (argb >>> 24) & 0xFF;
                int r = (argb >> 16) & 0xFF;
                int g = (argb >> 8) & 0xFF;
                int b = argb & 0xFF;
                // NativeImage holds RGBA bytes, which pack into an int as ABGR.
                image.setPixelABGR(x, y, (a << 24) | (b << 16) | (g << 8) | r);
            }
        }
        Identifier id = SkyMaxx.id("boa_" + name);
        Minecraft.getInstance().getTextureManager().register(id, new DynamicTexture(() -> name, image));
        return id;
    }
}
