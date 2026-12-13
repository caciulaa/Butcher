package com.butcher.render.art;

import java.awt.image.BufferedImage;
import java.util.Random;

/**
 * Christmas's art ({@link com.butcher.Seasonal}), painted at runtime like the rest of {@code render/art}: the Santa hat's
 * sheet. Pixel noise in Minecraft's manner - the hat's boxes are cel-shaded by the projection, the noise gives the felt
 * and the fur their grain.
 */
public final class ChristmasArt {
    private ChristmasArt() {}

    public static final String TEX_SANTA_HAT = "santa_hat", TEX_CANDY = "xmas_candy", TEX_COAL = "xmas_coal",
            TEX_SNOW = "xmas_snow";
    /** The 3D light bulbs' sheet ({@link com.butcher.render.model.BulbMesh}). */
    public static final String TEX_BULB = "xmas_bulb";

    /** Every Christmas texture by name - registered by the game, and loaded by the offline previews. */
    public static java.util.Map<String, BufferedImage> textures() {
        java.util.Map<String, BufferedImage> m = new java.util.LinkedHashMap<>();
        m.put(TEX_SANTA_HAT, santaHat());
        m.put(TEX_CANDY, candyCane());
        m.put(TEX_COAL, coal());
        m.put(TEX_SNOW, snow());
        m.put(TEX_BULB, bulbSheet());
        return m;
    }

    /** Candy-cane stripes, 16 x 16: red and white bands on the diagonal, so they wrap round a handle or a rod. */
    public static BufferedImage candyCane() {
        BufferedImage img = new BufferedImage(16, 16, BufferedImage.TYPE_INT_ARGB);
        for (int y = 0; y < 16; y++) {
            for (int x = 0; x < 16; x++) {
                int band = Math.floorMod(x + y, 8);
                int c = band < 4 ? (band == 0 ? 0xA81A22 : 0xD8282E) : (band == 4 ? 0xE6E6EA : 0xFAFAFA);
                img.setRGB(x, y, 0xFF000000 | c);
            }
        }
        return img;
    }

    /**
     * Candy-cane stripes painted over a patch of another sheet ({@code {x, y, w, h}}) - the cleaver's handle, the pick's
     * haft: the same diagonal bands as {@link #candyCane()}, so they wrap round whatever box the patch is laid on.
     */
    public static void candyPatch(BufferedImage img, int[] patch) {
        BufferedImage cane = candyCane();
        for (int y = patch[1]; y < patch[1] + patch[3]; y++) {
            for (int x = patch[0]; x < patch[0] + patch[2]; x++) img.setRGB(x, y, cane.getRGB(Math.floorMod(x, 16), Math.floorMod(y, 16)));
        }
    }

    /** Coal, 16 x 16: near black with the dull glints of the game's coal. */
    public static BufferedImage coal() {
        BufferedImage img = new BufferedImage(16, 16, BufferedImage.TYPE_INT_ARGB);
        Random rng = new Random(2512);
        int[] pal = {0x1C1C1E, 0x232325, 0x2A2A2D, 0x18181A, 0x3A3A3E, 0x2A2A2D};
        for (int y = 0; y < 16; y++) {
            for (int x = 0; x < 16; x++) img.setRGB(x, y, 0xFF000000 | pal[rng.nextInt(pal.length)]);
        }
        for (int i = 0; i < 6; i++) img.setRGB(rng.nextInt(16), rng.nextInt(16), 0xFF5A5A60);
        return img;
    }

    /** Snow lying on something, 16 x 16: white with faint blue in its hollows. */
    public static BufferedImage snow() {
        BufferedImage img = new BufferedImage(16, 16, BufferedImage.TYPE_INT_ARGB);
        Random rng = new Random(1712);
        int[] pal = {0xF6F8FC, 0xF6F8FC, 0xFFFFFF, 0xE8EEF6, 0xDCE4F0};
        for (int y = 0; y < 16; y++) {
            for (int x = 0; x < 16; x++) img.setRGB(x, y, 0xFF000000 | pal[rng.nextInt(pal.length)]);
        }
        return img;
    }

    /** The hat's sheet, 32 x 32: red felt in the top half, white fur in the bottom half. */
    public static BufferedImage santaHat() {
        BufferedImage img = new BufferedImage(32, 32, BufferedImage.TYPE_INT_ARGB);
        Random rng = new Random(1225);
        int[] felt = {0xC8202A, 0xC8202A, 0xC8202A, 0xB81C26, 0x9E1520, 0xE0383A};
        int[] fur = {0xF2F2F2, 0xF2F2F2, 0xE6E8EC, 0xDCDFE5, 0xFFFFFF, 0xFFFFFF};
        for (int y = 0; y < 32; y++) {
            for (int x = 0; x < 32; x++) {
                int[] pal = y < 16 ? felt : fur;
                img.setRGB(x, y, 0xFF000000 | pal[rng.nextInt(pal.length)]);
            }
        }
        return img;
    }

    // ------------------------------------------------------------------ string lights

    /**
     * The light bulbs' sheet, 16 x 16 ({@link com.butcher.render.model.BulbMesh} says where): the cap's dark metal, the
     * wire's green, and a 3 x 3 of glass per colour, lit and unlit - a white glint in its top corner, the colour lighter
     * through the middle and deeper at the bottom edge. The bulbs are boxes in the scene, shaded as it is: no sprite,
     * nothing flat over the 3D (the user, 0.4.42).
     */
    public static BufferedImage bulbSheet() {
        BufferedImage img = new BufferedImage(16, 16, BufferedImage.TYPE_INT_ARGB);
        int[][] cap = {{0x4A4A50, 0x34343A}, {0x2B2B30, 0x222226}};
        for (int y = 0; y < 2; y++) for (int x = 0; x < 2; x++) img.setRGB(x, y, 0xFF000000 | cap[y][x]);
        img.setRGB(2, 0, 0xFF1C3A22);
        int[] cols = com.butcher.render.model.BulbMesh.COLOURS;
        for (int c = 0; c < cols.length; c++) {
            for (int lit = 0; lit < 2; lit++) {
                int[] r = com.butcher.render.model.BulbMesh.glassRect(c, lit == 1);
                for (int y = 0; y < 3; y++) {
                    for (int x = 0; x < 3; x++) {
                        int rgb;
                        if (lit == 1) {
                            if (x == 0 && y == 0) rgb = 0xFFFFFF;
                            else if (x == 1 && y == 1) rgb = mix(cols[c], 0xFFFFFF, 0.45f);
                            else if (y == 2) rgb = mix(cols[c], 0x000000, 0.12f);
                            else rgb = mix(cols[c], 0xFFFFFF, 0.18f);
                        } else {
                            int dark = mix(cols[c], 0x000000, 0.62f);
                            rgb = x == 0 && y == 0 ? mix(dark, 0xFFFFFF, 0.35f) : y == 2 ? mix(dark, 0x000000, 0.2f) : dark;
                        }
                        img.setRGB(r[0] + x, r[1] + y, 0xFF000000 | rgb);
                    }
                }
            }
        }
        return img;
    }

    private static int mix(int a, int b, float k) {
        int r = Math.round((a >> 16 & 255) + ((b >> 16 & 255) - (a >> 16 & 255)) * k);
        int g = Math.round((a >> 8 & 255) + ((b >> 8 & 255) - (a >> 8 & 255)) * k);
        int bl = Math.round((a & 255) + ((b & 255) - (a & 255)) * k);
        return r << 16 | g << 8 | bl;
    }
}
