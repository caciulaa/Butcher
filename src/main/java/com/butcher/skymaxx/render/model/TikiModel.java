package com.butcher.skymaxx.render.model;

import java.awt.image.BufferedImage;
import java.util.List;

/**
 * A loaded tiki: a flat list of textured quads in model space, plus the skin they sample.
 *
 * <p>The source is a Blockbench glTF export (see {@link GltfLoader}). Every primitive in those files
 * is a box, so a model reduces to a handful of quads with no index buffers, no shared vertices and
 * no runtime transforms - which is exactly what the GUI layer can draw, one blit per quad.
 *
 * <p>Deliberately free of Minecraft imports so the whole totem can be projected and written to a PNG
 * offline while tuning the spin.
 */
public final class TikiModel {

    /**
     * One quad of the model.
     *
     * <p>{@code origin} is the corner the texture's (u0,v0) lands on, and {@code u}/{@code v} are the
     * model-space vectors spanning the source rectangle's width and height. Storing it this way -
     * rather than four corners - is what lets the renderer hand the whole face to a single 2D affine.
     */
    public static final class Quad {

        public final float ox;
        public final float oy;
        public final float oz;

        public final float ux;
        public final float uy;
        public final float uz;

        public final float vx;
        public final float vy;
        public final float vz;

        /** Outward normal. Decides visibility and shading. */
        public final float nx;
        public final float ny;
        public final float nz;

        /** Source rectangle in texture pixels. */
        public final int u0;
        public final int v0;
        public final int uw;
        public final int vh;

        /**
         * Source rectangle to use when this face has to read as uncarved - the matching rectangle
         * from the opposite side of the same box, which on a tiki head is plain wood. Null when the
         * opposite face is fully transparent, in which case a blanked face simply is not drawn.
         *
         * @see #isFront()
         */
        public final int[] blank;

        /** True for the face that carries the carving: the one pointing at the viewer at yaw 0. */
        private final boolean front;

        Quad(float ox, float oy, float oz, float ux, float uy, float uz, float vx, float vy, float vz,
             float nx, float ny, float nz, int u0, int v0, int uw, int vh, int[] blank, boolean front) {
            this.ox = ox;
            this.oy = oy;
            this.oz = oz;
            this.ux = ux;
            this.uy = uy;
            this.uz = uz;
            this.vx = vx;
            this.vy = vy;
            this.vz = vz;
            this.nx = nx;
            this.ny = ny;
            this.nz = nz;
            this.u0 = u0;
            this.v0 = v0;
            this.uw = uw;
            this.vh = vh;
            this.blank = blank;
            this.front = front;
        }

        public boolean isFront() {
            return front;
        }

        /** Model-space centre, used to sort the whole totem back to front. */
        public float centreX() {
            return ox + (ux + vx) * 0.5F;
        }

        public float centreY() {
            return oy + (uy + vy) * 0.5F;
        }

        public float centreZ() {
            return oz + (uz + vz) * 0.5F;
        }
    }

    private final List<Quad> quads;
    private final BufferedImage skin;

    private final float minY;
    private final float maxY;
    /** Half the diagonal of the horizontal footprint: how far the silhouette can reach while turning. */
    private final float radius;
    private final float coreHeight;
    private final float coreCentreY;
    private final float halfX;
    private final float halfZ;
    private final float coreHalfX;
    private final float coreHalfZ;
    private final int[] bottomRect;

    TikiModel(List<Quad> quads, BufferedImage skin, float minY, float maxY, float radius,
              float coreHeight, float coreCentreY, float halfX, float halfZ,
              float coreHalfX, float coreHalfZ, int[] bottomRect) {
        this.quads = quads;
        this.skin = skin;
        this.minY = minY;
        this.maxY = maxY;
        this.radius = radius;
        this.coreHeight = coreHeight > 0.0F ? coreHeight : maxY - minY;
        this.coreCentreY = coreHeight > 0.0F ? coreCentreY : (minY + maxY) * 0.5F;
        this.halfX = halfX;
        this.halfZ = halfZ;
        this.coreHalfX = coreHalfX > 0.0F ? coreHalfX : halfX;
        this.coreHalfZ = coreHalfZ > 0.0F ? coreHalfZ : halfZ;
        this.bottomRect = bottomRect;
    }

    /**
     * Butcher's Christmas: a model of plain boxes, {x, y, z, w, h, d, u0, v0, uw, vh} each, every face of a box showing
     * the same texture rectangle - the Santa hat ({@code com.butcher.render.model.SantaHatMesh.BOXES}) - scaled by
     * {@code s}.
     */
    public static TikiModel ofBoxes(float[][] boxes, float s) {
        List<Quad> quads = new java.util.ArrayList<>();
        float minY = Float.MAX_VALUE, maxY = -Float.MAX_VALUE, radius = 0.0F;
        for (float[] b : boxes) {
            float x0 = b[0] * s, y0 = b[1] * s, z0 = b[2] * s;
            float w = b[3] * s, h = b[4] * s, d = b[5] * s;
            float x1 = x0 + w, y1 = y0 + h, z1 = z0 + d;
            int u0 = (int) b[6], v0 = (int) b[7], uw = (int) b[8], vh = (int) b[9];
            // Each face from its top-left as seen from outside, u across, v down.
            quads.add(new Quad(x0, y1, z1, w, 0, 0, 0, -h, 0, 0, 0, 1, u0, v0, uw, vh, null, false));
            quads.add(new Quad(x1, y1, z0, -w, 0, 0, 0, -h, 0, 0, 0, -1, u0, v0, uw, vh, null, false));
            quads.add(new Quad(x1, y1, z1, 0, 0, -d, 0, -h, 0, 1, 0, 0, u0, v0, uw, vh, null, false));
            quads.add(new Quad(x0, y1, z0, 0, 0, d, 0, -h, 0, -1, 0, 0, u0, v0, uw, vh, null, false));
            quads.add(new Quad(x0, y1, z0, w, 0, 0, 0, 0, d, 0, 1, 0, u0, v0, uw, vh, null, false));
            quads.add(new Quad(x0, y0, z1, w, 0, 0, 0, 0, -d, 0, -1, 0, u0, v0, uw, vh, null, false));
            minY = Math.min(minY, y0);
            maxY = Math.max(maxY, y1);
            radius = Math.max(radius, (float) Math.max(Math.hypot(x0, z0), Math.hypot(x1, z1)));
        }
        return new TikiModel(quads, null, minY, maxY, radius, 0.0F, 0.0F, radius, radius, 0.0F, 0.0F, null);
    }

    public List<Quad> quads() {
        return quads;
    }

    public BufferedImage skin() {
        return skin;
    }

    /** Made on first use; see {@link #bareBottomSkin()}. */
    private BufferedImage bareBottomSkin;

    /**
     * The skin with the head's bottom plain wood right across, for a mask that came up bare.
     *
     * <p>Every one of these skins runs its carving's lip one row round the front edge of the bottom
     * face, so from below the chin carries on under the mask. A mask that came up bare has bare timber
     * where the carving was, and that row was left under it as a stripe of colour on nothing (the user,
     * 2026-09-19: "remove the orange stripe from the bottom of the purple mask when it has failed,
     * replace it with the normal wooden bottom"). Here the front row takes the wood of the back row -
     * the edge that meets the back of the skull, which is the very wood a bare mask shows in front.
     *
     * <p>Rows run from the back of the head to the front, the way {@code ModelProjection
     * .projectUnderside} lays the bottom out. Nothing else in the skin changes. The skin itself when
     * the model has no bottom.
     */
    public BufferedImage bareBottomSkin() {
        if (bareBottomSkin == null) {
            bareBottomSkin = plainFrontEdge();
        }
        return bareBottomSkin;
    }

    private BufferedImage plainFrontEdge() {
        if (bottomRect == null || bottomRect[3] < 2) {
            return skin;
        }
        int w = skin.getWidth();
        int h = skin.getHeight();
        BufferedImage out = new BufferedImage(w, h, BufferedImage.TYPE_INT_ARGB);
        out.setRGB(0, 0, w, h, skin.getRGB(0, 0, w, h, null, 0, w), 0, w);
        int back = bottomRect[1];
        int front = bottomRect[1] + bottomRect[3] - 1;
        for (int x = bottomRect[0]; x < bottomRect[0] + bottomRect[2]; x++) {
            out.setRGB(x, front, skin.getRGB(x, back));
        }
        return out;
    }

    public float height() {
        return maxY - minY;
    }

    /** Model-space y of the middle of the carving, so tiers can be centred on each other. */
    public float centreY() {
        return coreCentreY;
    }

    /**
     * Height of the solid box at the heart of the model - the head, not the hat layer around it.
     *
     * <p>This is what the tiers are spaced by, and it is not the same as {@link #height()}. A
     * Minecraft head sits inside a hat layer half a pixel larger on every side, so stacking on the
     * full bounding box leaves an eighth of a mask of daylight between one skull and the next, and
     * the hat cannot cover it because a hat layer is mostly holes. Stacking on the head instead puts
     * the skulls flush and lets the fronds of each mask overhang the one below, which is what a
     * carved totem actually does.
     */
    public float coreHeight() {
        return coreHeight;
    }

    public float radius() {
        return radius;
    }

    /** Model-space y of the very bottom of the model: where the underside cap sits. */
    public float bottomY() {
        return minY;
    }

    /**
     * Half the footprint, so a cap drawn across it covers everything the silhouette can reach.
     *
     * <p>Wider than the head, because it has to cover the hat layer too - the ring between the two
     * is exactly the part with no floor in it.
     */
    public float halfX() {
        return halfX;
    }

    public float halfZ() {
        return halfZ;
    }

    /**
     * Half the footprint of the solid box at the heart of the model - the head, not the hat layer
     * around it. This is what the underside cap is drawn across: the hat's own footprint is wider than
     * the head by about an eighth of a pixel of skin all round, and a cap that size shows past the
     * carving as a couple of pixels of bottom sticking out at the sides and, worse, at the corners.
     */
    public float coreHalfX() {
        return coreHalfX;
    }

    public float coreHalfZ() {
        return coreHalfZ;
    }

    /**
     * The model's own underside, as {@code u0, v0, width, height} in the skin, or null if nothing in
     * this model faces down.
     *
     * <p>The bottom of the head: the one downward face on these skins that is painted right through.
     * Used to close the foot of the totem, where the hat layer around it has no underside at all.
     */
    public int[] bottomRect() {
        return bottomRect;
    }
}
