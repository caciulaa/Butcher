package com.butcher.skymaxx.render.model;

import java.util.List;

/**
 * Projects a {@link TikiModel} into 2D parallelograms.
 *
 * <p>The GUI layer (26.1 and 26.2 alike) only exposes a 2D affine transform, so true perspective is off the table -
 * but that turns out not to matter. Under an <em>axonometric</em> projection every quad of a boxy
 * model maps to a parallelogram, and a parallelogram is exactly what a textured quad under a 2D
 * affine becomes. So each visible face is one blit with a hand built matrix, and you get a genuine
 * rotating tiki with its corner swinging toward you, the same read as a Minecraft player head.
 *
 * <p>Pitch is applied as a downward tilt of the world, which puts the camera <em>below</em> the
 * totem looking up: you see the undersides of the masks, and the stack reads as something tall.
 *
 * <p>Faces are emitted into a caller owned list along with a depth, so a whole totem of four tiers
 * can be sorted as one scene. Sorting per tier is not enough: seen from below, the tier under you is
 * nearer than the one above it, and drawing them in stack order is what makes the bottom of one mask
 * appear to clip over the top of the mask beneath it.
 *
 * <h2>The lighting</h2>
 *
 * <p>Three lights, then a hard quantisation. A warm key from above and in front, a <em>cool fill
 * from below</em>, and a flat ambient floor. The fill is the important one and it is not decoration:
 * the camera sits under the totem, so the undersides of the masks are the largest thing on screen,
 * and with a single overhead key they came out at roughly the brightness of the darkened world
 * behind them - which is what "the bottom of the mask is see-through" actually was. Lit from below
 * they read as surfaces.
 *
 * <p>The result is then snapped to one of {@link #BANDS} fixed levels rather than used continuously.
 * That is the cel shading: hard steps between flat blocks of tone, no gradients anywhere, and the
 * band index is handed to the renderer as well so it can tint warm at the top of the range and cool
 * at the bottom.
 *
 * <p>No Minecraft imports, so the whole totem can be rendered to a PNG offline.
 */
public final class ModelProjection {

    /** One visible face: the affine basis that maps a texture rectangle onto the screen. */
    public static final class Face {

        /** Which tier of the totem this came from; the caller uses it to pick the skin. */
        public int tier;

        /** Screen position of the source rectangle top left corner, relative to the totem centre. */
        public float ox;
        public float oy;
        /** Screen vector spanning the source rectangle width. */
        public float ux;
        public float uy;
        /** Screen vector spanning the source rectangle height. */
        public float vx;
        public float vy;

        /** Source rectangle in texture pixels. */
        public int u0;
        public int v0;
        public int uw;
        public int vh;

        /** Distance toward the viewer. Larger is nearer, so a list sorted ascending draws correctly. */
        public float depth;

        /** Quantised light level: one of the {@link #LEVELS}. */
        public float brightness;

        /**
         * Which band {@link #brightness} came from, 0 for the deepest shadow and {@code BANDS-1} for
         * full light.
         */
        public int band;

        /**
         * The light on this face before it was quantised, 0 to 1.
         *
         * <p>The renderer tints off this rather than off {@link #band} - warm in the light, cool in
         * the shade. Tinting off the band index meant the colour jumped a whole step at once as a
         * mask turned, which is the one place the hard quantisation was doing damage rather than
         * good: a face rotating away should get colder <em>continuously</em> even while its value
         * steps.
         */
        public float tone;

        /** True for the carved face, which is the one that gets the glow when a mask lands. */
        public boolean front;

        /** True for the inside wall of the hat shell. Always the darkest band, never tinted warm. */
        public boolean interior;

        /**
         * True for the underside of the head - the inner layer's own bottom face, seen from outside -
         * and for the cap drawn across the footprint from it. The totem draws only these the other way
         * round when they land on the screen mirror-image, so they are not culled; see
         * {@code TotemHud.blit}.
         */
        public boolean underside;

        /** Butcher's Christmas: a face of the Santa hat on the top mask, drawn from the hat's own texture. */
        public boolean hat;


        /**
         * How squarely the face is turned to the camera: 0 edge on, 1 straight at it. A renderer can
         * fade a face in by this as it turns into view, rather than have it arrive as a sliver.
         */
        public float facing = 1.0F;
    }

    // ------------------------------------------------------------------ light

    /** Warm key, from above and in front and a little to the left. Torchlight at the foot of it. */
    private static final float KX = -0.42F;
    private static final float KY = 0.62F;
    private static final float KZ = 0.66F;
    private static final float KEY = 0.55F;

    /**
     * Cool fill, from below.
     *
     * <p>Not artistic licence. Standing under the totem means the undersides of four masks are most
     * of what is on the screen, and lighting them only from above leaves them at the brightness of
     * the darkened world behind, which reads as a hole rather than as a mask.
     */
    private static final float FX = 0.25F;
    private static final float FY = -0.85F;
    private static final float FZ = 0.45F;
    private static final float FILL = 0.30F;

    /** Flat floor under everything, so nothing is ever pure black. */
    private static final float AMBIENT = 0.30F;

    /** Cel bands, and the level each one is drawn at. */
    public static final int BANDS = 6;
    private static final float[] LEVELS = {0.40F, 0.52F, 0.63F, 0.74F, 0.87F, 1.00F};

    /**
     * How much of each band is a ramp into the next one rather than a plateau.
     *
     * <p>Pure quantisation is right for a still frame and wrong for a turning one. A mask rotating
     * through half a revolution walks its side faces across every band in the table, and with a hard
     * step at each boundary the side visibly <em>snapped</em> darker four or five times on the way
     * round - which reads as flickering, not as shading. A shoulder at the top of each band keeps the
     * plateaus that make it cel shaded and makes the crossings a fade, so a face turning away from
     * the light gets darker smoothly and a face turning into it gets brighter smoothly.
     */
    private static final float SHOULDER = 0.55F;

    /** Faces edge on to this degree are dropped; they would be a hairline of stretched texels. */
    private static final float FACING_EPSILON = 0.02F;

    /**
     * How much darker the inside of the model is drawn.
     *
     * <p>Interior surfaces are lit by nothing, so they read as the shadow inside a hollow carving.
     */
    private static final float INTERIOR_SHADE = 0.55F;

    private ModelProjection() {
    }

    /**
     * Appends every visible face of one tier to {@code out}.
     *
     * @param model    the tiki to draw
     * @param blanked  swap every carved face for the bare timber on the other side of the same box
     * @param yawDeg   rotation about the vertical axis; 0 puts the carving toward the viewer
     * @param pitchDeg downward tilt of the world - positive means looking up from below
     * @param size     screen pixels per model unit
     * @param liftY    model space offset of this tier up the totem
     * @param tier     tag copied onto every face
     * @param pool     reusable faces; entries are recycled so a frame allocates nothing
     */
    public static void project(TikiModel model, boolean blanked, float yawDeg, float pitchDeg,
                               float size, float liftY, int tier,
                               List<Face> out, FacePool pool) {
        project(model, blanked, yawDeg, pitchDeg, size, 0.0F, liftY, 0.0F, tier, out, pool);
    }

    /**
     * Appends every visible face of one model standing anywhere in the scene.
     *
     * <p>The totem only ever needs to move a model up and down, because a totem is a column. Since the
     * depth a face is sorted by already comes out of its own model-space centre, giving the origin two
     * more components is the whole of what a scene laid out on a floor needs - every model in it
     * comes out of one sorted list rather than one per object.
     *
     * @param offX  model space offset across the scene
     * @param liftY model space offset up
     * @param offZ  model space offset into the scene
     */
    public static void project(TikiModel model, boolean blanked, float yawDeg, float pitchDeg,
                               float size, float offX, float liftY, float offZ, int tier,
                               List<Face> out, FacePool pool) {
        double yaw = Math.toRadians(yawDeg);
        double pitch = Math.toRadians(pitchDeg);
        float cy = (float) Math.cos(yaw);
        float sy = (float) Math.sin(yaw);
        float cp = (float) Math.cos(pitch);
        float sp = (float) Math.sin(pitch);
        int[] bottom = model.bottomRect();

        for (TikiModel.Quad q : model.quads()) {
            int u0 = q.u0;
            int v0 = q.v0;
            int uw = q.uw;
            int vh = q.vh;
            if (blanked && q.isFront()) {
                if (q.blank == null) {
                    continue;
                }
                u0 = q.blank[0];
                v0 = q.blank[1];
                uw = q.blank[2];
                vh = q.blank[3];
            }

            // Normal after yaw, then tilt. Both are rotations, so the normal rides along unchanged.
            float nz1 = -q.nx * sy + q.nz * cy;
            float nz2 = -q.ny * sp + nz1 * cp;
            if (Math.abs(nz2) <= FACING_EPSILON) {
                continue;
            }
            // Interior surfaces are drawn too, and this is not optional. A tiki is a head inside a
            // hat layer, and that hat layer is a shell with holes in it - most of these skins have no
            // underside on the hat at all. Culling it left the brim floating over a void, which is
            // exactly what "the bottom is see-through" looks like. Drawing the far wall of the shell
            // closes the model without filling in the gaps between the fronds, which a solid cap
            // would have done. Painter's order handles it: a back face is always further away.
            boolean interior = nz2 < 0.0F;

            Face face = pool.take(out);
            face.tier = tier;
            face.facing = Math.abs(nz2);
            face.u0 = u0;
            face.v0 = v0;
            face.uw = uw;
            face.vh = vh;
            face.interior = interior;
            // Only the carving seen from the outside counts as the front; the inside of it is a wall.
            face.front = q.isFront() && !interior;
            // The head's own bottom, from outside: the downward face painted in the head's bottom square.
            face.underside = !interior && q.ny < -0.5F && bottom != null
                    && q.u0 == bottom[0] && q.v0 == bottom[1] && q.uw == bottom[2] && q.vh == bottom[3];

            // The origin carries where the model is standing; the edge vectors are directions, so
            // they do not. The offset is applied after the yaw, because a model turns on its own
            // spot rather than orbiting the middle of the scene.
            float ox = q.ox * cy + q.oz * sy + offX;
            float oz1 = -q.ox * sy + q.oz * cy + offZ;
            float oyw = q.oy + liftY;
            face.ox = ox * size;
            face.oy = -(oyw * cp + oz1 * sp) * size;

            float ux = q.ux * cy + q.uz * sy;
            float uz1 = -q.ux * sy + q.uz * cy;
            face.ux = ux * size;
            face.uy = -(q.uy * cp + uz1 * sp) * size;

            float vx = q.vx * cy + q.vz * sy;
            float vz1 = -q.vx * sy + q.vz * cy;
            face.vx = vx * size;
            face.vy = -(q.vy * cp + vz1 * sp) * size;

            // Depth of the face centre. Using the centre rather than the normal is what lets four
            // tiers be sorted against each other instead of only within one model.
            float cxm = q.centreX();
            float cym = q.centreY() + liftY;
            float czm = q.centreZ();
            float cz1 = -cxm * sy + czm * cy + offZ;
            face.depth = -cym * sp + cz1 * cp;

            // Lit in world space rather than view space, so the light stays put as the mask turns -
            // which is what makes the rotation legible instead of looking like a flat picture
            // brightening and dimming.
            float wnx = q.nx * cy + q.nz * sy;
            shade(face, wnx, q.ny, nz1, interior);
        }
    }

    /**
     * Key, fill, ambient, then banded with a soft shoulder.
     *
     * <p>The key uses a half-Lambert wrap rather than a clamp: a hard {@code max(0, n.l)} puts every
     * surface past ninety degrees from the light at exactly the same value, which on a box means the
     * two sides facing away are indistinguishable and the model loses its corners. Wrapping keeps
     * them apart, and the banding then puts the hard edge back deliberately.
     *
     * <p>Most of each band is flat and the top {@link #SHOULDER} of it ramps into the next, so the
     * look is still blocks of tone but a surface turning through the bands fades between them rather
     * than snapping. See {@link #SHOULDER}.
     */
    private static void shade(Face face, float nx, float ny, float nz, boolean interior) {
        float key = (nx * KX + ny * KY + nz * KZ) * 0.5F + 0.5F;
        float fill = Math.max(0.0F, nx * FX + ny * FY + nz * FZ);

        float lit = AMBIENT + KEY * key + FILL * fill;
        if (interior) {
            lit *= INTERIOR_SHADE;
        }
        lit = lit < 0.0F ? 0.0F : (lit > 1.0F ? 1.0F : lit);
        face.tone = lit;

        float scaled = lit * BANDS;
        int band = (int) scaled;
        if (band >= BANDS) {
            band = BANDS - 1;
        }
        float within = scaled - band;

        // Flat until the shoulder, then smoothstepped into the level above.
        float t = (within - (1.0F - SHOULDER)) / SHOULDER;
        t = t < 0.0F ? 0.0F : (t > 1.0F ? 1.0F : t);
        t = t * t * (3.0F - 2.0F * t);

        float low = LEVELS[band];
        float high = LEVELS[Math.min(BANDS - 1, band + 1)];
        face.band = band;
        face.brightness = low + (high - low) * t;
    }

    // The cap is drawn across the head's own footprint - see TikiModel.coreHalfX. It used to be drawn
    // across nine tenths of the whole model's footprint, which is the hat layer's box: a shade wider
    // than the head, so a couple of pixels of bottom stood out past the carving down both sides and
    // further than that at the corners, where the ink outline then traced the overhang rather than the
    // mask (the user, 2026-09-17: "the bottom of the masks sticking out a couple pixels to the side
    // which creates a mess with the cell shading effect ... especially in the corners"). The hat's brim
    // ring is left open, as it always effectively was: the ninety percent cap reached a tenth of the
    // way into it.

    /**
     * How far toward the viewer the cap is biased in the depth sort, in model units.
     *
     * <p>Every mask above the foot has its own painted underside sitting in <em>exactly</em> the same
     * plane as the crown of the mask below it, and the two therefore come out of the projection with
     * the same depth to within float error. Which one won the sort was decided by rounding, per tier
     * and per frame - and the crown is drawn as an interior face, in the deepest band, so the frames
     * it won were frames where the bottom of that mask went black. That is what "the bottom is not
     * rendering" was on every tier but the first.
     *
     * <p>A bias resolves it once and for all rather than leaving it to arithmetic. It is a fiftieth
     * of a mask height: far larger than the error it is settling and far smaller than the gap to
     * anything it must not jump in front of - the nearest side wall of a mask is a hundred times
     * this in front of its own underside.
     */
    private static final float CAP_DEPTH_BIAS = 0.01F;

    /**
     * Draws the underside of one tier, across the footprint, at the plane the caller names.
     *
     * <p>The masks are hollow shells and a Minecraft hat layer has no underside painted on it, so
     * around the head's own bottom face there is a ring of brim with no floor in it - and standing
     * under the totem, that is a hole you look straight through into nothing. Drawing the far wall of
     * the shell closes the model everywhere else, but it cannot close this: there is no far wall
     * under a brim, only a hole.
     *
     * <p>So the model's own underside is drawn again, stretched over the full footprint rather than
     * only over the head. It is the model's own texture, at a plane of the model's own, lit as the
     * downward face it is - the same surface the model already has, extended to where the model
     * forgot to have one.
     *
     * <p><b>Every tier gets one, and where the plane goes is the whole difference between them.</b>
     * The foot of the totem has nothing underneath it, so its cap goes at the very bottom of the
     * model and closes the hat's brim as well as the head. Every mask above is standing on the one
     * below, so its cap goes at the <em>seam</em> - the plane where the two masks meet, which the
     * caller knows and the model does not. Put it any lower and the cap hangs inside the mask
     * underneath and cuts through the shell of its hat; put it at the seam and it lies exactly in the
     * join, closing the brim of the mask above without reaching into anything below it.
     *
     * @param planeY totem-space height to draw the cap at: the foot of the bottom model, and the
     *               seam between one mask and the next for every tier above it
     */
    public static void projectUnderside(TikiModel model, float yawDeg, float pitchDeg, float size,
                                        float planeY, int tier, List<Face> out, FacePool pool) {
        int[] rect = model.bottomRect();
        if (rect == null) {
            return;
        }
        double yaw = Math.toRadians(yawDeg);
        double pitch = Math.toRadians(pitchDeg);
        float cy = (float) Math.cos(yaw);
        float sy = (float) Math.sin(yaw);
        float cp = (float) Math.cos(pitch);
        float sp = (float) Math.sin(pitch);

        float hx = model.coreHalfX();
        float hz = model.coreHalfZ();
        float y = planeY;
        if (hx <= 0.0F || hz <= 0.0F) {
            return;
        }

        Face face = pool.take(out);
        face.tier = tier;
        face.facing = Math.abs(sp);
        face.u0 = rect[0];
        face.v0 = rect[1];
        face.uw = rect[2];
        face.vh = rect[3];
        face.front = false;
        face.interior = false;
        face.underside = true;

        // Corner at (-hx, plane, -hz); u spans the footprint in x, v spans it in z.
        float ox = -hx * cy + -hz * sy;
        float oz = hx * sy + -hz * cy;
        face.ox = ox * size;
        face.oy = -(y * cp + oz * sp) * size;

        float ux = (2.0F * hx) * cy;
        float uz = -(2.0F * hx) * sy;
        face.ux = ux * size;
        face.uy = -(uz * sp) * size;

        float vx = (2.0F * hz) * sy;
        float vz = (2.0F * hz) * cy;
        face.vx = vx * size;
        face.vy = -(vz * sp) * size;

        // The lowest point of the tier, biased toward the viewer so that against the crown of the
        // mask below - the same plane, the same depth to within rounding - this one always wins.
        face.depth = -y * sp + CAP_DEPTH_BIAS;

        // Lit as the downward face it is: no key at all, all fill.
        shade(face, 0.0F, -1.0F, 0.0F, false);
    }

    /**
     * Recycles {@link Face} objects between frames.
     *
     * <p>The totem is redrawn every frame at whatever the player framerate is, and a face is a small
     * mutable bundle of floats; churning a few hundred of them a second through the collector for no
     * reason is the kind of thing that shows up as a stutter in the middle of the spin.
     */
    public static final class FacePool {

        private final java.util.ArrayList<Face> store = new java.util.ArrayList<>();
        private int used;

        /** Call once at the start of a frame. */
        public void reset() {
            used = 0;
        }

        Face take(List<Face> out) {
            if (used == store.size()) {
                store.add(new Face());
            }
            Face face = store.get(used++);
            face.front = false;
            face.interior = false;
            face.hat = false;
            out.add(face);
            return face;
        }
    }
}
