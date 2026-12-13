package com.butcher.render;

import com.butcher.render.art.ChopArt;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.renderer.RenderPipelines;
import net.minecraft.resources.Identifier;
import org.joml.Matrix3x2f;
import org.joml.Matrix3x2fStack;

/**
 * Every flat item a cutscene or pop-up shows, drawn as the game draws a dropped item - a slab a texel thick
 * ({@link ItemSprite#solid}) - and kept alive: a slow sway, and now and then a whole turn (the user, 2026-12-10: "give
 * them a little spin, a little something so that they don't look like pngs"). The texture is read out of the loaded
 * packs ({@link PackTextures}), so a resource pack's item is the one shown. Render thread only.
 */
public final class SolidItems {
    private SolidItems() {}

    /** The game's glint is purple; the slab's glint quads carry it as their tint. */
    public static final int GLINT_RGB = 0x9A5CE8;

    /**
     * {@code path} ("minecraft:textures/item/diamond.png", a pack's "hypixel_skyblock:textures/item/....png") as a
     * turning slab, centred, {@code size} across. False when no pack has the texture - the caller draws its own.
     */
    public static boolean draw(GuiGraphicsExtractor g, String path, float cx, float cy, float size, float alpha, boolean glint) {
        return draw(gui(g), path, cx, cy, size, alpha, glint);
    }

    public static boolean draw(ItemSprite.Quads q, String path, float cx, float cy, float size, float alpha, boolean glint) {
        if (path == null) return false;
        String key = PackTextures.get(path);
        if (key == null) return false;
        int[] px = PackTextures.pixels(key);
        if (px == null) return false;
        float[] fr = PackTextures.frameNow(key);
        long now = System.currentTimeMillis();
        ItemSprite.solid(q, key, px, PackTextures.width(key), PackTextures.height(key), fr == null ? 0 : Math.round(fr[0]),
                cx, cy, size, alpha, yaw(now), 14f, glint ? ChopArt.TEX_GLINT : null, now, GLINT_RGB);
        return true;
    }

    /** The flat texture of an item model ("minecraft:diamond"), or null when it is not one flat layer. */
    public static String pathOf(String model) {
        return PackTextures.itemTexture(model);
    }

    /** A sway either side of face-on, and every few seconds one whole turn, quick through the edge. */
    static float yaw(long now) {
        float sway = 24f * (float) Math.sin(now / 1150.0);
        long p = Math.floorMod(now, 5600L);
        if (p < 950L) {
            float k = p / 950f;
            sway += 360f * k * k * (3f - 2f * k);
        }
        return sway;
    }

    private static final Matrix3x2f MATRIX = new Matrix3x2f();

    /** Quads straight into the GUI, through the TextureBank keys PackTextures adopts them under. */
    public static ItemSprite.Quads gui(GuiGraphicsExtractor g) {
        return (tex, ox, oy, ux, uy, vx, vy, u0, v0, uw, vh, argb) -> {
            Identifier id = TextureBank.id(tex);
            if (id == null || uw <= 0 || vh <= 0) return;
            MATRIX.set(ux / uw, uy / uw, vx / vh, vy / vh, ox, oy);
            Matrix3x2fStack pose = g.pose();
            pose.pushMatrix();
            pose.mul(MATRIX);
            g.blit(RenderPipelines.GUI_TEXTURED, id, 0, 0, u0, v0, uw, vh, TextureBank.width(tex), TextureBank.height(tex), argb);
            pose.popMatrix();
        };
    }
}
