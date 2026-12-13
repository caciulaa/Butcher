package com.butcher.skymaxx.render.boa;

import java.util.ArrayList;
import java.util.List;

/**
 * One frame of the Titanoboa run, as a list of things to draw.
 *
 * <p>The scene is composed into this rather than drawn directly, so that exactly the same frame can
 * be played back through Minecraft's GUI in the game and through a software rasteriser in
 * {@code tools/RenderBoa.java}. Five kinds of thing are all it needs: a textured quad under any 2D
 * affine (every model face, sprite and particle), the same quad cut down to a four-cornered piece of
 * itself (a segment cut off at the waterline), a flat fill, a flat four-cornered shape in one colour,
 * and a line of text.
 *
 * <p>Ops are pooled and reused frame to frame, so drawing a run allocates nothing.
 */
public final class BoaDrawList {

    public enum Kind { QUAD, TEX_POLY, FILL, POLY, TEXT }

    /** One thing to draw. Public and flat, because it is read in the hot loop of two renderers. */
    public static final class Op {
        public Kind kind;
        public BoaTex tex;
        /** The source rectangle, in texels. */
        public int u0;
        public int v0;
        public int uw;
        public int vh;
        /**
         * Maps a point of the source rectangle, in texels from its corner, to the screen:
         * {@code sx = m00 * x + m10 * y + m20}, {@code sy = m01 * x + m11 * y + m21}.
         */
        public float m00;
        public float m01;
        public float m10;
        public float m11;
        public float m20;
        public float m21;
        public int argb;
        public float x0;
        public float y0;
        public float x1;
        public float y1;
        /**
         * A {@link Kind#POLY}'s or {@link Kind#TEX_POLY}'s four corners, in the order the GUI wants
         * them wound. A TEX_POLY's corners are somewhere inside the quad its affine describes, and
         * each renderer works out the texel under a corner by running that affine backwards.
         */
        public final float[] px = new float[4];
        public final float[] py = new float[4];
        public String text;
        public float scale;
        public boolean centered;
    }

    private final List<Op> ops = new ArrayList<>();
    private int size;

    /** Multiplies the alpha of everything added while it is set: the fade in and out of the run. */
    private float alpha = 1.0F;

    public void clear() {
        size = 0;
        alpha = 1.0F;
    }

    public int size() {
        return size;
    }

    public Op get(int i) {
        return ops.get(i);
    }

    public void alpha(float value) {
        alpha = Math.max(0.0F, Math.min(1.0F, value));
    }

    public float alpha() {
        return alpha;
    }

    private Op next(Kind kind) {
        Op op;
        if (size == ops.size()) {
            op = new Op();
            ops.add(op);
        } else {
            op = ops.get(size);
        }
        size++;
        op.kind = kind;
        return op;
    }

    private int faded(int argb) {
        float mul = alpha;
        if (mul >= 0.999F) {
            return argb;
        }
        int a = (int) (((argb >>> 24) & 0xFF) * mul);
        return (a << 24) | (argb & 0x00FFFFFF);
    }

    /** A region of a texture under an explicit affine. */
    public void quad(BoaTex tex, int u0, int v0, int uw, int vh,
                     float m00, float m01, float m10, float m11, float m20, float m21, int argb) {
        int colour = faded(argb);
        if ((colour >>> 24) < 2) {
            return;
        }
        Op op = next(Kind.QUAD);
        op.tex = tex;
        op.u0 = u0;
        op.v0 = v0;
        op.uw = Math.max(1, uw);
        op.vh = Math.max(1, vh);
        op.m00 = m00;
        op.m01 = m01;
        op.m10 = m10;
        op.m11 = m11;
        op.m20 = m20;
        op.m21 = m21;
        op.argb = colour;
    }

    /**
     * A four-cornered piece of the quad {@code quad} would have drawn under the same affine: the
     * corners are in screen pixels and the texture is read through the affine, so the piece carries
     * exactly the texels it carried before it was cut. A triangle repeats its last corner.
     *
     * <p>This is how a segment is cut off at the waterline. Painting the water back over the part
     * below it - which is what the scene used to do - can only ever be as good as the guess about
     * what the water there looked like, and where two segments' guesses overlapped the overlap
     * showed.
     */
    public void texPoly(BoaTex tex, int u0, int v0, int uw, int vh,
                        float m00, float m01, float m10, float m11, float m20, float m21,
                        float ax, float ay, float bx, float by, float cx, float cy, float dx, float dy,
                        int argb) {
        int colour = faded(argb);
        if ((colour >>> 24) < 2) {
            return;
        }
        float area = (ax * by - bx * ay) + (bx * cy - cx * by) + (cx * dy - dx * cy) + (dx * ay - ax * dy);
        if (Math.abs(area) < 0.02F) {
            return;
        }
        Op op = next(Kind.TEX_POLY);
        op.tex = tex;
        op.u0 = u0;
        op.v0 = v0;
        op.uw = Math.max(1, uw);
        op.vh = Math.max(1, vh);
        op.m00 = m00;
        op.m01 = m01;
        op.m10 = m10;
        op.m11 = m11;
        op.m20 = m20;
        op.m21 = m21;
        op.px[0] = ax;
        op.py[0] = ay;
        op.px[2] = cx;
        op.py[2] = cy;
        // Wound the way the GUI's own blits are, so nothing here is thrown away as back facing; a
        // face the GUI would cull is dropped by the scene before it gets here.
        if (area < 0.0F) {
            op.px[1] = bx;
            op.py[1] = by;
            op.px[3] = dx;
            op.py[3] = dy;
        } else {
            op.px[1] = dx;
            op.py[1] = dy;
            op.px[3] = bx;
            op.py[3] = by;
        }
        op.argb = colour;
    }

    /**
     * A region of a texture as a rectangle of {@code w} by {@code h}, centred on (cx, cy) and turned
     * by {@code rot} radians.
     */
    public void region(BoaTex tex, int u0, int v0, int uw, int vh,
                       float cx, float cy, float w, float h, float rot, int argb) {
        float cos = (float) Math.cos(rot);
        float sin = (float) Math.sin(rot);
        float sx = w / uw;
        float sy = h / vh;
        quad(tex, u0, v0, uw, vh,
                sx * cos, sx * sin, -sy * sin, sy * cos,
                cx - 0.5F * w * cos + 0.5F * h * sin,
                cy - 0.5F * w * sin - 0.5F * h * cos, argb);
    }

    /** A whole texture, centred and turned. */
    public void sprite(BoaTex tex, int texW, int texH, float cx, float cy, float w, float h,
                       float rot, int argb) {
        region(tex, 0, 0, texW, texH, cx, cy, w, h, rot, argb);
    }

    /** A flat line from one point to another, as a thin rotated quad. */
    public void line(float x0, float y0, float x1, float y1, float width, int argb) {
        float dx = x1 - x0;
        float dy = y1 - y0;
        float len = (float) Math.sqrt(dx * dx + dy * dy);
        if (len < 0.01F) {
            return;
        }
        region(BoaTex.WHITE, 0, 0, 4, 4, (x0 + x1) * 0.5F, (y0 + y1) * 0.5F, len, width,
                (float) Math.atan2(dy, dx), argb);
    }

    public void fill(float x0, float y0, float x1, float y1, int argb) {
        int colour = faded(argb);
        if ((colour >>> 24) < 2 || x1 <= x0 || y1 <= y0) {
            return;
        }
        Op op = next(Kind.FILL);
        op.x0 = x0;
        op.y0 = y0;
        op.x1 = x1;
        op.y1 = y1;
        op.argb = colour;
    }

    /**
     * A convex four-cornered shape in one colour, corners in order round it either way; a triangle
     * repeats its last corner.
     *
     * <p>Its edges are exact. A triangle cut out of a texture by alpha is not - its long side is
     * stepped at the texture's resolution, so two see-through pieces laid edge to edge either overlap
     * or leave a crack along it. Anything on the water is laid in pieces and is see-through, so it is
     * drawn with this.
     */
    public void poly(float ax, float ay, float bx, float by, float cx, float cy, float dx, float dy,
                     int argb) {
        int colour = faded(argb);
        if ((colour >>> 24) < 2) {
            return;
        }
        // Twice the signed area. The GUI throws away a shape wound the other way from its own
        // rectangles, which come out negative here with y pointing down.
        float area = (ax * by - bx * ay) + (bx * cy - cx * by) + (cx * dy - dx * cy) + (dx * ay - ax * dy);
        if (Math.abs(area) < 0.02F) {
            return;
        }
        Op op = next(Kind.POLY);
        op.px[0] = ax;
        op.py[0] = ay;
        op.px[2] = cx;
        op.py[2] = cy;
        if (area < 0.0F) {
            op.px[1] = bx;
            op.py[1] = by;
            op.px[3] = dx;
            op.py[3] = dy;
        } else {
            op.px[1] = dx;
            op.py[1] = dy;
            op.px[3] = bx;
            op.py[3] = by;
        }
        op.argb = colour;
    }

    /**
     * A line of text. {@code scale} is a multiple of the game font, whose capitals are seven pixels
     * tall; the text sits with its top at {@code y}.
     */
    public void text(String text, float x, float y, float scale, int argb, boolean centered) {
        int colour = faded(argb);
        if ((colour >>> 24) < 4 || text == null || text.isEmpty()) {
            return;
        }
        Op op = next(Kind.TEXT);
        op.text = text;
        op.x0 = x;
        op.y0 = y;
        op.scale = scale;
        op.argb = colour;
        op.centered = centered;
    }
}
