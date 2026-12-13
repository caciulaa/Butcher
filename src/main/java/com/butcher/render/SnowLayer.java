package com.butcher.render;

import net.minecraft.client.gui.GuiGraphicsExtractor;

import java.util.HashMap;
import java.util.Map;

/**
 * {@link Snow} for the screens that draw straight onto the GUI (the Scatha, the Thaw, the pop-ups, SkyMaxx's): the
 * flakes go into a {@link PixelLayer} and onto the screen as one image. A layer per caller - two drawn in one frame would
 * share a texture, and the GUI draws both after the frame is built, with the last one's flakes.
 */
public final class SnowLayer {
    private SnowLayer() {}

    private static final Map<String, PixelLayer> LAYERS = new HashMap<>();

    private static PixelLayer layer(String key) {
        return LAYERS.computeIfAbsent(key, k -> new PixelLayer("snow_" + k));
    }

    /** Snow over the whole screen, for {@code key}'s cutscene, at {@code alpha}. */
    public static void screen(GuiGraphicsExtractor g, String key, int w, int h, long t, float alpha) {
        if (!com.butcher.Seasonal.christmas() || alpha <= 0.02f || w <= 0 || h <= 0) return;
        int u = Snow.unitFor(h);
        PixelLayer l = layer(key);
        l.begin(w, h, u);
        Snow.screen(l::fill, w, h, u, t, alpha);
        l.end(g);
    }

    /** A flurry in a box round a pop-up. */
    public static void around(GuiGraphicsExtractor g, String key, float x0, float y0, float bw, float bh, long t, float alpha) {
        if (!com.butcher.Seasonal.christmas() || alpha <= 0.02f) return;
        int w = g.guiWidth(), h = g.guiHeight();
        if (w <= 0 || h <= 0) return;
        int u = Snow.unitFor(h);
        PixelLayer l = layer(key);
        l.begin(w, h, u);
        // On the layer's grid, so the box's flakes are whole cells.
        float sx = Math.round(x0 / u) * u, sy = Math.round(y0 / u) * u;
        Snow.around(l::fill, sx, sy, bw, bh, u, t, alpha);
        l.end(g);
    }
}
