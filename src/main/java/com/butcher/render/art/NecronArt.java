package com.butcher.render.art;

import java.awt.image.BufferedImage;

/**
 * What Necron's Chest makes of the game's own textures: Master Mode's dragons, which are the game's Ender Dragon
 * coloured (Power, Flame, Apex, Ice) - its dark skin paled so a colour can be laid over it and still read - and its
 * eyes as a mask, to burn in a dragon's colour. Pure: the game's images in, ours out (tools/SlayerPreview the same).
 */
public final class NecronArt {
    private NecronArt() {}

    public static final String TEX_DRAGON_PALE = "necron_dragon_pale", TEX_SHAFT = "necron_shaft";

    /**
     * A shaft of light, white (tinted when drawn): smooth, brightest at its foot (the bottom row) and gone at its top,
     * soft across. Light pouring out of the open chest - not pixel art (0.4.40, the user).
     */
    public static BufferedImage shaft() {
        int w = 32, h = 128;
        BufferedImage out = new BufferedImage(w, h, BufferedImage.TYPE_INT_ARGB);
        for (int y = 0; y < h; y++) {
            double v = y / (double) (h - 1);
            double along = Math.pow(v, 1.7) * Math.min(1.0, (h - 1 - y) / 5.0 + 0.55);
            for (int x = 0; x < w; x++) {
                double u = (x + 0.5) / w * 2 - 1;
                double across = Math.exp(-u * u * 3.2) * (1 - u * u);
                int a = (int) Math.round(255 * Math.max(0, Math.min(1, along * across)));
                if (a > 0) out.setRGB(x, y, a << 24 | 0xFFFFFF);
            }
        }
        return out;
    }

    /**
     * The dragon's skin with its darks lifted: each texel's brightness spread over 70..255 (its own range is about
     * 3..200, mostly near 40), grey, its alpha kept. Null in (the game would not give it): a plain grey sheet.
     */
    public static BufferedImage pale(BufferedImage src) {
        int w = src == null ? 256 : src.getWidth(), h = src == null ? 256 : src.getHeight();
        BufferedImage out = new BufferedImage(w, h, BufferedImage.TYPE_INT_ARGB);
        int max = 1;
        if (src != null) {
            for (int y = 0; y < h; y++) {
                for (int x = 0; x < w; x++) {
                    int p = src.getRGB(x, y);
                    if ((p >>> 24) == 0) continue;
                    max = Math.max(max, lum(p));
                }
            }
        }
        for (int y = 0; y < h; y++) {
            for (int x = 0; x < w; x++) {
                int p = src == null ? 0xFF404040 : src.getRGB(x, y);
                int a = p >>> 24;
                if (a == 0) continue;
                float l = lum(p) / (float) max;
                int v = Math.min(255, Math.round(70f + 185f * (float) Math.pow(l, 0.75)));
                out.setRGB(x, y, a << 24 | v << 16 | v << 8 | v);
            }
        }
        return out;
    }

    private static int lum(int p) {
        return ((p >> 16 & 255) * 3 + (p >> 8 & 255) * 5 + (p & 255) * 2) / 10;
    }
}
