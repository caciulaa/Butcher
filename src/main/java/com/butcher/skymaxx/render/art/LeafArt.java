package com.butcher.skymaxx.render.art;

import java.awt.image.BufferedImage;

/**
 * The jungle leaves that swing in from both edges of the screen while the totem is up.
 *
 * <p>Generated rather than shipped, for the same reason the rest of the mod generates what it can:
 * six leaves at a decent resolution are a few hundred lines of art to maintain and about forty lines
 * of maths. Each is drawn as a coverage function - a half width profile along the midrib, cut by
 * whatever that species does to its edge - and supersampled, so the silhouette stays clean when the
 * overlay scales one up to half the height of the screen.
 *
 * <p>Every leaf is drawn with its stem at the left edge and the blade pointing right. The overlay
 * mirrors it for the other side of the screen.
 *
 * <h2>Cel shading</h2>
 *
 * <p>The shading is quantised to {@link #TONES} flat greens and nothing in between, so a leaf is
 * blocks of colour meeting at hard edges rather than a soft airbrushed thing. The silhouette itself
 * keeps its antialiasing - that is the shape, not the shading, and a jagged leaf edge scaled across
 * half the screen looks like a mistake rather than like a drawing.
 *
 * <p>Then the whole outline is inked: any pixel within {@link #INK_RADIUS} of the edge becomes the
 * line colour, veins included. One pass over the finished image, and it is what makes the leaves
 * read as drawn rather than as cut out.
 */
public final class LeafArt {

    public static final int VARIANTS = 6;
    /** Generated size. Big enough that a leaf scaled across half the screen still reads as drawn. */
    public static final int SIZE = 160;

    /** Supersampling per axis. Leaves are silhouettes, so their edge quality is the whole job. */
    private static final int SAMPLES = 3;

    /** Flat tones a leaf is allowed to be. Hard steps between them: that is the cel shading. */
    private static final int TONES = 4;

    private static final int[] PALETTE = {
            0x16351A, 0x235128, 0x347A38, 0x4CA24A
    };

    /** The vein and midrib colour, a step brighter than anything in the palette. */
    private static final int VEIN = 0x63BC58;

    /** The outline. A very dark green rather than black, so it sits in the same palette. */
    private static final int INK = 0x08160B;

    /** How thick the inked outline is, in pixels of the generated image. */
    private static final int INK_RADIUS = 2;

    private LeafArt() {
    }

    public static BufferedImage leaf(int variant) {
        int v = Math.floorMod(variant, VARIANTS);
        BufferedImage img = new BufferedImage(SIZE, SIZE, BufferedImage.TYPE_INT_ARGB);

        for (int py = 0; py < SIZE; py++) {
            for (int px = 0; px < SIZE; px++) {
                float coverage = 0.0F;
                for (int sy = 0; sy < SAMPLES; sy++) {
                    for (int sx = 0; sx < SAMPLES; sx++) {
                        float fx = (px + (sx + 0.5F) / SAMPLES) / SIZE;
                        float fy = (py + (sy + 0.5F) / SAMPLES) / SIZE * 2.0F - 1.0F;
                        if (inside(v, fx, fy)) {
                            coverage += 1.0F;
                        }
                    }
                }
                coverage /= SAMPLES * SAMPLES;
                if (coverage <= 0.0F) {
                    continue;
                }

                float fx = (px + 0.5F) / SIZE;
                float fy = (py + 0.5F) / SIZE * 2.0F - 1.0F;
                img.setRGB(px, py, (clamp255((int) (coverage * 255)) << 24) | shade(v, fx, fy));
            }
        }
        return ink(img);
    }

    // ---------------------------------------------------------------- outline

    /**
     * Lays a dark line around whatever is in the image.
     *
     * <p>A pixel is on the line if anything within {@link #INK_RADIUS} of it is transparent, which
     * catches the outside edge and every hole a split leaf or a palm frond cuts into itself. Done as
     * a pass over the finished image rather than inside the coverage function because the coverage
     * function does not know where the edge is - it only knows whether it is inside one.
     */
    private static BufferedImage ink(BufferedImage src) {
        int w = src.getWidth();
        int h = src.getHeight();
        BufferedImage out = new BufferedImage(w, h, BufferedImage.TYPE_INT_ARGB);
        int r2 = INK_RADIUS * INK_RADIUS;

        for (int y = 0; y < h; y++) {
            for (int x = 0; x < w; x++) {
                int argb = src.getRGB(x, y);
                int a = argb >>> 24;
                if (a == 0) {
                    continue;
                }
                boolean edge = false;
                for (int dy = -INK_RADIUS; dy <= INK_RADIUS && !edge; dy++) {
                    for (int dx = -INK_RADIUS; dx <= INK_RADIUS; dx++) {
                        if (dx * dx + dy * dy > r2) {
                            continue;
                        }
                        int nx = x + dx;
                        int ny = y + dy;
                        // Outside the image counts as transparent, so a leaf running off the edge of
                        // its own texture is still inked along that edge.
                        if (nx < 0 || ny < 0 || nx >= w || ny >= h
                                || (src.getRGB(nx, ny) >>> 24) < 48) {
                            edge = true;
                            break;
                        }
                    }
                }
                out.setRGB(x, y, (a << 24) | (edge ? INK : (argb & 0xFFFFFF)));
            }
        }
        return out;
    }

    // ------------------------------------------------------------ silhouette

    /**
     * @param x 0 at the stem, 1 at the tip
     * @param y -1 to 1 across the leaf, 0 on the midrib
     */
    private static boolean inside(int variant, float x, float y) {
        if (x <= 0.0F || x >= 1.0F) {
            return false;
        }
        float ay = Math.abs(y);

        // The stalk, so a leaf never floats free of the edge it grew from.
        float stalk = variant == 2 ? 0.030F : 0.024F;
        if (x < stemLength(variant) && ay < stalk * (1.0F - x * 0.4F)) {
            return true;
        }

        return switch (variant) {
            // Broad ovate blade with a finely serrated edge.
            case 0 -> {
                float w = width(x, 0.45F, 0.85F) * 0.62F;
                w *= 1.0F + 0.05F * (float) Math.sin(26.0 * Math.PI * x);
                yield ay < w;
            }
            // Split leaf: an ovate blade with slits cut in from the edge toward the midrib.
            case 1 -> {
                float w = width(x, 0.40F, 0.70F) * 0.70F;
                if (ay >= w) {
                    yield false;
                }
                // Slits run at an angle, and stop short of the midrib so the leaf holds together.
                float slit = x * 7.0F - ay * 1.35F;
                float phase = slit - (float) Math.floor(slit);
                yield !(phase > 0.72F && ay > w * 0.30F);
            }
            // Palm frond: leaflets fanning off a central rachis.
            case 2 -> {
                float w = width(x, 0.30F, 0.55F) * 0.78F;
                if (ay >= w) {
                    yield false;
                }
                if (ay < 0.035F) {
                    yield true;
                }
                float leaflet = x * 6.0F - ay * 1.6F;
                float phase = leaflet - (float) Math.floor(leaflet);
                yield phase < 0.74F;
            }
            // Narrow lance leaf, for filling gaps between the broad ones.
            case 3 -> {
                float w = width(x, 0.70F, 1.25F) * 0.40F;
                yield ay < w;
            }
            // Heart-shaped monstera-ish blade, notched deeply at the base.
            case 4 -> {
                float w = width(x, 0.28F, 0.62F) * 0.82F;
                if (ay >= w) {
                    yield false;
                }
                // A shallow wedge cut back into the base, which is what makes the shoulders read.
                yield !(x < 0.20F && ay < (0.20F - x) * 0.9F);
            }
            // A pair of long fingers off one rib, for depth behind the broad leaves.
            default -> {
                float w = width(x, 0.55F, 0.90F) * 0.58F;
                if (ay >= w) {
                    yield false;
                }
                if (ay < 0.030F) {
                    yield true;
                }
                float finger = x * 3.0F - ay * 0.55F;
                float phase = finger - (float) Math.floor(finger);
                yield phase < 0.80F;
            }
        };
    }

    /** Classic leaf profile: rises off the stem, peaks past the middle, tapers to a point. */
    private static float width(float x, float a, float b) {
        return (float) (Math.pow(x, a) * Math.pow(1.0 - x, b)) * 2.6F;
    }

    private static float stemLength(int variant) {
        return variant == 3 ? 0.16F : 0.22F;
    }

    // --------------------------------------------------------------- shading

    /**
     * One of four flat greens, chosen by how much light that part of the leaf would catch.
     *
     * <p>The underlying quantity is the same one a smooth shader would use - brighter toward the tip
     * and the midrib, darker at the base and the rim - it is simply thrown away into four steps
     * before it is used, which is the whole of cel shading in one line.
     */
    private static int shade(int variant, float x, float y) {
        float ay = Math.abs(y);

        // Midrib and the veins running off it, drawn as flat lines a step above the palette.
        boolean rib = ay < 0.028F * (1.0F - x * 0.5F);
        float vein = x * (variant == 2 ? 6.0F : 8.0F) - ay * 2.1F;
        boolean side = !rib && ay > 0.04F && Math.abs(vein - Math.round(vein)) < 0.055F;
        if (rib || side) {
            return VEIN;
        }

        float lift = (1.0F - ay * 0.9F) * (0.35F + x * 0.65F);
        int tone = (int) (clamp01(lift * 1.35F) * TONES);
        if (tone >= TONES) {
            tone = TONES - 1;
        }
        return PALETTE[tone];
    }

    private static float clamp01(float v) {
        return v < 0.0F ? 0.0F : (v > 1.0F ? 1.0F : v);
    }

    private static int clamp255(int v) {
        return v < 0 ? 0 : (v > 255 ? 255 : v);
    }
}
