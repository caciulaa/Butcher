package com.butcher.skymaxx.render.art;

import java.awt.image.BufferedImage;

/**
 * The halo that lights up behind the top mask when the fourth one lands.
 *
 * <p>A soft radial falloff with a ring of rays through it, generated white so it can be tinted to
 * whatever gold the moment wants. The GUI layer only blends normally - there is no additive pass to
 * reach for - so the falloff is carried entirely in the alpha channel and the effect comes from
 * laying it over the darkened world behind the totem.
 */
public final class GlowArt {

    /** Generated size. Scaled up hugely in use, which is fine: there is no hard edge in it. */
    public static final int SIZE = 256;

    /** Rays around the halo. Enough to read as a starburst, few enough to stay a glow. */
    private static final int RAYS = 12;

    private GlowArt() {
    }

    public static BufferedImage halo() {
        BufferedImage img = new BufferedImage(SIZE, SIZE, BufferedImage.TYPE_INT_ARGB);
        float centre = SIZE * 0.5F;

        for (int y = 0; y < SIZE; y++) {
            for (int x = 0; x < SIZE; x++) {
                float dx = (x + 0.5F - centre) / centre;
                float dy = (y + 0.5F - centre) / centre;
                float r = (float) Math.sqrt(dx * dx + dy * dy);
                if (r >= 1.0F) {
                    continue;
                }

                // Bright core falling away fast, then a long soft skirt.
                float core = falloff(r, 0.34F) * 0.85F;
                float skirt = falloff(r, 1.0F) * 0.42F;

                // Rays, faded in past the core so they radiate rather than cut through it.
                float angle = (float) Math.atan2(dy, dx);
                float spokes = (float) Math.cos(angle * RAYS);
                float rayMask = clamp01((r - 0.22F) * 2.2F) * clamp01(1.0F - r * 1.05F);
                float rays = Math.max(0.0F, spokes) * rayMask * 0.38F;

                float alpha = clamp01(core + skirt + rays);
                if (alpha <= 0.002F) {
                    continue;
                }
                // White; the caller tints it. Slightly warm in the core so gold stays gold.
                int warm = (int) (255 - 26 * clamp01(r * 1.4F));
                img.setRGB(x, y, ((int) (alpha * 255) << 24) | (255 << 16) | (255 << 8) | warm);
            }
        }
        return img;
    }

    /**
     * A soap bubble, white to be tinted: a thin bright rim, the faintest skin across the middle, a
     * crescent of light caught on its upper left and a pin of it beside that, and the lower right
     * rim a little dimmer, turned away from the light. Drawn round the masks as they turn into bubbles.
     */
    public static BufferedImage bubble() {
        int s = 64;
        BufferedImage img = new BufferedImage(s, s, BufferedImage.TYPE_INT_ARGB);
        float c = s * 0.5F;
        for (int y = 0; y < s; y++) {
            for (int x = 0; x < s; x++) {
                float dx = (x + 0.5F - c) / c;
                float dy = (y + 0.5F - c) / c;
                float r = (float) Math.sqrt(dx * dx + dy * dy);
                if (r >= 1.0F) {
                    continue;
                }
                float rim = (float) Math.exp(-Math.pow((r - 0.86F) / 0.07F, 2));
                float skin = 0.10F + 0.22F * r * r;
                // Light from the upper left: the rim facing it is brighter than the rim turned away.
                float facing = (-dx - dy) / (float) Math.sqrt(2.0);
                rim *= 0.78F + 0.22F * facing;
                float crescentR = (float) Math.exp(-Math.pow((r - 0.62F) / 0.09F, 2));
                float crescentA = clamp01((float) Math.cos(Math.atan2(dy, dx) + 2.36F) * 1.6F - 0.6F);
                float crescent = crescentR * crescentA * 0.95F;
                float pdx = dx + 0.18F;
                float pdy = dy + 0.50F;
                float pin = clamp01(1.0F - (float) Math.sqrt(pdx * pdx + pdy * pdy) / 0.11F);
                float edge = clamp01((1.0F - r) / 0.04F);
                float alpha = clamp01(Math.max(skin, rim) + crescent + pin * pin) * edge;
                if (alpha <= 0.004F) {
                    continue;
                }
                img.setRGB(x, y, ((int) (alpha * 255) << 24) | 0xFFFFFF);
            }
        }
        return img;
    }

    /**
     * A small soft mote of light, white to be tinted: the whirl round a mask turning into a bubble is
     * drawn as trails of these. Small so it is not sampled from a quarter of a halo.
     */
    public static BufferedImage mote() {
        int s = 32;
        BufferedImage img = new BufferedImage(s, s, BufferedImage.TYPE_INT_ARGB);
        float c = s * 0.5F;
        for (int y = 0; y < s; y++) {
            for (int x = 0; x < s; x++) {
                float dx = (x + 0.5F - c) / c;
                float dy = (y + 0.5F - c) / c;
                float r = (float) Math.sqrt(dx * dx + dy * dy);
                float alpha = falloff(r, 1.0F);
                alpha = clamp01(alpha * 1.1F + (r < 0.3F ? 0.25F * (1.0F - r / 0.3F) : 0.0F));
                if (alpha <= 0.004F) {
                    continue;
                }
                img.setRGB(x, y, ((int) (alpha * 255) << 24) | 0xFFFFFF);
            }
        }
        return img;
    }

    /** Smooth 1-to-0 over {@code reach}, squared so the centre stays hot. */
    private static float falloff(float r, float reach) {
        float t = clamp01(1.0F - r / reach);
        return t * t;
    }

    private static float clamp01(float v) {
        return v < 0.0F ? 0.0F : (v > 1.0F ? 1.0F : v);
    }
}
