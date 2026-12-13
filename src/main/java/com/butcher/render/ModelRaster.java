package com.butcher.render;

import java.awt.image.BufferedImage;
import java.util.Arrays;

/**
 * Models drawn the way the game draws them: every polygon rasterised into one image with a real depth buffer,
 * then that image drawn once. First written for the Ender Dragon (0.2.68 - a centre sort drew far parts over
 * near ones, "you can kind of see through him"); now every big model goes through it.
 *
 * <ul>
 *   <li><b>Cutout</b>, as vanilla draws entities: a texel is there (alpha above 0) or a hole.</li>
 *   <li><b>Texture slots</b>: a model may use several (Ragnarok's skin, its horse, the saddle).</li>
 *   <li><b>Overlays</b> (an eyes layer, a glowing crack mask) draw only on the surface already there.</li>
 *   <li><b>Occluders</b> write depth and no colour: the lava's surface, so whatever has sunk under it is cut off
 *       at the waterline - a sinking creature is clipped exactly, with its outline along the cut.</li>
 *   <li><b>The lava's glow</b> ({@link #glow}): parts near the surface take its heat colour, fading with height.</li>
 *   <li><b>The outline</b> is the covered area grown by the ink width - a true silhouette. With {@link #object} set,
 *       {@link #inkObjects} outlines each object on its own, over whatever lies behind it, as ChopScene's ink did -
 *       but cut exactly where something nearer covers it.</li>
 *   <li><b>Translucent faces</b> ({@link #translucent}): depth-tested, blended over what is there, never written to
 *       the depth buffer - beams and stained glass that pass behind a body are hidden by it.</li>
 * </ul>
 * Pure Java: the preview and the game run the very same pixels.
 */
public final class ModelRaster {

    private final int[][] tex = new int[64][];
    private final int[] texW = new int[64], texH = new int[64];

    /** Sets slot {@code slot}'s texture from an image (the game reads them through its resource manager). */
    public void texture(int slot, BufferedImage img) {
        if (img == null) {
            tex[slot] = null;
            return;
        }
        texW[slot] = img.getWidth();
        texH[slot] = img.getHeight();
        tex[slot] = img.getRGB(0, 0, texW[slot], texH[slot], null, 0, texW[slot]);
    }

    public void texture(int slot, int[] argb, int w, int h) {
        tex[slot] = argb;
        texW[slot] = w;
        texH[slot] = h;
    }

    public boolean has(int slot) {
        return tex[slot] != null;
    }

    /** The finished image, straight ARGB, {@code w x h}, covering the GUI rect from ({@code x}, {@code y}) at {@code scale}. */
    public int[] px = new int[0];
    public int w, h;
    public float x, y, scale;
    private float[] z = new float[0];
    private boolean[] cover = new boolean[0], across = new boolean[0];
    private int[] ids = new int[0];
    /** The rows and columns any solid face has covered this frame, so the outline pass skips the empty sky. */
    private int coverX0, coverY0, coverX1, coverY1;

    /**
     * The object the next faces belong to (0 by default): {@link #inkObjects} outlines each object separately. Objects
     * at or above {@link #INKLESS} are never outlined (light, glowing things).
     */
    public int object;
    public static final int INKLESS = 1 << 20;

    /**
     * The next faces are translucent: depth-tested, blended (by their texel alpha times {@link #faceAlpha}) over what is
     * already drawn, and they write neither depth nor coverage. Draw them after every solid face.
     */
    public boolean translucent;
    /**
     * The next faces are light: depth-tested like {@link #translucent} ones, but added to what is there (their texel
     * times the tint, by texel alpha times {@link #faceAlpha}) - overlapping light grows brighter, as a glow does. Over
     * an empty pixel the result keeps its alpha as its brightness, so drawn over the world it adds rather than covers.
     */
    public boolean additive;
    /** The most image pixels a frame may cost: the scale drops for a model that fills a large screen. */
    public static final int BUDGET = 600_000;
    /** This raster's own pixel budget (a whole-screen scene spends less per pixel than one model may). */
    public int budget = BUDGET;

    /** The surface glow: parts within {@code range} world units above {@code y} take {@code rgb}, at most {@code strength}. */
    private float glowY = Float.NaN, glowRange = 1f, glowStrength;
    private int glowRgb;

    public void glow(float surfaceY, float range, int rgb, float strength) {
        glowY = surfaceY;
        glowRange = Math.max(0.01f, range);
        glowRgb = rgb;
        glowStrength = strength;
    }

    public void noGlow() {
        glowY = Float.NaN;
    }

    /**
     * Pixels of the next faces whose world height is below this are not drawn (NaN: none) - a surface the camera
     * looks down on hides exactly what is under it, so this does an occluder's work without rasterising one.
     */
    public float cutBelow = Float.NaN;

    /**
     * A second texture laid over the next faces in the same pass (NaN-free: -1 for none): its texels, where not
     * clear, are drawn in {@code secondTint} (times the texel) plus {@code secondAdd} over the face - the magma's
     * glowing cracks over the block, without rasterising every face twice.
     */
    public int secondSlot = -1, secondTint = 0xFFFFFF, secondAdd;

    /** The next faces' alpha (255 opaque): still depth-tested and written, so a faded block hides what is behind it. */
    public int faceAlpha = 255;

    /** How far the next faces' texels are drained of colour before the tint, 0..1 (a stopped world going grey). */
    public float desaturate;

    /**
     * How far the next faces have dissolved, 0..1: their pixels drop out in a fixed 4x4 ordered dither, so a model can
     * come and go as pixel art does - and what is behind shows through the gaps, depth and all (nothing blends).
     */
    public float dissolve;

    /** The outline's colour (RGB): black, or a glow's own rim. */
    public int inkRgb;

    /**
     * {@link #inkObjects} leaves empty pixels alone where a nearer surface's depth is already there ({@link #depthFrom}):
     * a ghost drawn on its own is not outlined over the tree in front of it.
     */
    public boolean inkDepthTested;

    private static final int[] BAYER = {0, 8, 2, 10, 12, 4, 14, 6, 3, 11, 1, 9, 15, 7, 13, 5};

    // ------------------------------------------------------------------ fading objects, whole
    private float[] fadeZ = new float[0], keptZ;
    private int[] fadePx = new int[0], keptPx;
    private boolean fading, faded;

    /**
     * Starts the pass for objects that are fading: call it after every solid face and the outlines. Faces drawn until
     * {@link #endFaded} go into a layer of their own, depth-tested against everything already drawn and against each
     * other, each pixel keeping its face's {@link #faceAlpha} - so an object at half alpha is seen as itself, half there,
     * never its inside nor a dither. They write no depth and no coverage: what is drawn later is not hidden by them.
     */
    public void beginFaded() {
        if (fading) return;
        int n = w * h;
        if (fadeZ.length < n) {
            fadeZ = new float[n];
            fadePx = new int[n];
        }
        System.arraycopy(z, 0, fadeZ, 0, n);
        java.util.Arrays.fill(fadePx, 0, n, 0);
        faded = false;
        keptZ = z;
        keptPx = px;
        z = fadeZ;
        px = fadePx;
        fading = true;
    }

    /** Lays the fading layer over the image, each pixel by its own alpha. */
    public void endFaded() {
        if (!fading) return;
        z = keptZ;
        px = keptPx;
        keptZ = null;
        keptPx = null;
        fading = false;
        faded = true;
        int n = w * h;
        for (int i = 0; i < n; i++) {
            int c = fadePx[i];
            if (c >>> 24 != 0) px[i] = over(c, px[i]);
        }
    }

    /**
     * Thins this image where {@code front}'s fading layer ({@link #beginFaded}) is nearer than what this one drew there,
     * by that layer's alpha: a raster drawn after it with {@link #depthFrom} (the soul) shows through a tree going out
     * only as much as the tree has gone - the fading layer writes no depth, so without this it showed through whole.
     */
    public void veiledBy(ModelRaster front) {
        if (!front.faded || front.w != w || front.h != h) return;
        int n = w * h;
        for (int i = 0; i < n; i++) {
            int fa = front.fadePx[i] >>> 24, c = px[i];
            if (fa == 0 || c >>> 24 == 0 || front.fadeZ[i] <= z[i]) continue;
            px[i] = ((c >>> 24) * (255 - fa) / 255) << 24 | (c & 0xFFFFFF);
        }
    }

    /** Starts a frame covering the GUI rect (x0, y0)-(x1, y1), at {@code scale} image pixels a GUI pixel. */
    public boolean begin(float x0, float y0, float x1, float y1, float scale) {
        if (fading) {
            z = keptZ;
            px = keptPx;
            fading = false;
        }
        faded = false;
        x = (float) Math.floor(x0);
        y = (float) Math.floor(y0);
        float area = Math.max(1f, (x1 - x) * (y1 - y));
        scale = Math.min(scale, (float) Math.sqrt(budget / area));
        this.scale = scale = Math.max(0.5f, scale);
        w = Math.max(0, (int) Math.ceil((x1 - x) * scale));
        h = Math.max(0, (int) Math.ceil((y1 - y) * scale));
        if (w == 0 || h == 0) return false;
        int n = w * h;
        if (px.length < n) {
            px = new int[n];
            z = new float[n];
            cover = new boolean[n];
            across = new boolean[n];
            ids = new int[n];
        }
        Arrays.fill(px, 0, n, 0);
        Arrays.fill(z, 0, n, Float.NEGATIVE_INFINITY);
        Arrays.fill(cover, 0, n, false);
        object = 0;
        translucent = false;
        additive = false;
        faceAlpha = 255;
        desaturate = 0f;
        dissolve = 0f;
        inkRgb = 0;
        inkDepthTested = false;
        coverX0 = w;
        coverY0 = h;
        coverX1 = -1;
        coverY1 = -1;
        return true;
    }

    /**
     * One polygon: the parallelogram from corner (ox, oy) along (ux, uy) and (vx, vy), in GUI pixels; its depth at
     * the corner and along each edge (larger is nearer); its world height likewise (for the glow; NaN for none);
     * the texel rect it shows, normalised 0..1. {@code lit} darkens it. {@code tint} multiplies its colour (RGB),
     * {@code add} adds light (RGB, its alpha byte how much). {@code overlay}: draw only on the surface already there.
     */
    public void face(float ox, float oy, float ux, float uy, float vx, float vy, float d0, float du, float dv,
                     float wy0, float wyu, float wyv, float u0, float v0, float u1, float v1, int slot,
                     float lit, int tint, int add, boolean overlay) {
        int[] src = tex[slot];
        if (src == null) return;
        int sw = texW[slot], sh = texH[slot];
        ox = (ox - x) * scale;
        oy = (oy - y) * scale;
        ux *= scale;
        uy *= scale;
        vx *= scale;
        vy *= scale;
        float det = ux * vy - uy * vx;
        if (Math.abs(det) < 1e-4f) return;
        float inv = 1f / det;
        int minX = Math.max(0, (int) Math.floor(Math.min(Math.min(ox, ox + ux), Math.min(ox + vx, ox + ux + vx))));
        int maxX = Math.min(w - 1, (int) Math.ceil(Math.max(Math.max(ox, ox + ux), Math.max(ox + vx, ox + ux + vx))));
        int minY = Math.max(0, (int) Math.floor(Math.min(Math.min(oy, oy + uy), Math.min(oy + vy, oy + uy + vy))));
        int maxY = Math.min(h - 1, (int) Math.ceil(Math.max(Math.max(oy, oy + uy), Math.max(oy + vy, oy + uy + vy))));
        float tu0 = u0 * sw, tv0 = v0 * sh, tdu = (u1 - u0) * sw, tdv = (v1 - v0) * sh;
        int tr = (int) (Math.max(0f, Math.min(1f, lit)) * (tint >> 16 & 255)), tg = (int) (Math.max(0f, Math.min(1f, lit)) * (tint >> 8 & 255)),
                tb = (int) (Math.max(0f, Math.min(1f, lit)) * (tint & 255));
        int aa = add >>> 24, ar = (add >> 16 & 255) * aa / 255, ag = (add >> 8 & 255) * aa / 255, ab = (add & 255) * aa / 255;
        boolean glowing = !Float.isNaN(glowY) && !Float.isNaN(wy0) && glowStrength > 0f;
        boolean cutting = !Float.isNaN(cutBelow) && !Float.isNaN(wy0);
        float cut = cutBelow;
        int gr = glowRgb >> 16 & 255, gg = glowRgb >> 8 & 255, gb = glowRgb & 255;
        int[] src2 = secondSlot >= 0 && !overlay ? tex[secondSlot] : null;
        int sw2 = src2 == null ? 1 : texW[secondSlot], sh2 = src2 == null ? 1 : texH[secondSlot];
        float tu2 = u0 * sw2, tv2 = v0 * sh2, tdu2 = (u1 - u0) * sw2, tdv2 = (v1 - v0) * sh2;
        int s2r = secondTint >> 16 & 255, s2g = secondTint >> 8 & 255, s2b = secondTint & 255;
        int s2a = secondAdd >>> 24, s2ar = (secondAdd >> 16 & 255) * s2a / 255, s2ag = (secondAdd >> 8 & 255) * s2a / 255,
                s2ab = (secondAdd & 255) * s2a / 255;
        float sdx = vy * inv, tdx = -uy * inv;
        int desat = Math.round(Math.max(0f, Math.min(1f, desaturate)) * 256);
        int gone = Math.round(Math.max(0f, Math.min(1f, dissolve)) * 16);
        if (gone >= 16) return;
        for (int py = minY; py <= maxY; py++) {
            float dy = py + 0.5f - oy;
            float dx0 = 0.5f - ox;
            float s0 = (dx0 * vy - dy * vx) * inv, t0 = (ux * dy - uy * dx0) * inv;
            // Where both s and t lie in [0, 1) along this row - no allocation, this runs per row per face.
            float lo = minX, hi = maxX + 1;
            if (Math.abs(sdx) < 1e-9f) {
                if (s0 < 0f || s0 >= 1f) continue;
            } else {
                float ea = -s0 / sdx, eb = (1f - s0) / sdx;
                lo = Math.max(lo, Math.min(ea, eb));
                hi = Math.min(hi, Math.max(ea, eb));
            }
            if (Math.abs(tdx) < 1e-9f) {
                if (t0 < 0f || t0 >= 1f) continue;
            } else {
                float ea = -t0 / tdx, eb = (1f - t0) / tdx;
                lo = Math.max(lo, Math.min(ea, eb));
                hi = Math.min(hi, Math.max(ea, eb));
            }
            if (lo > hi) continue;
            int xa = Math.max(minX, (int) Math.ceil(lo - 1e-4f)), xb = Math.min(maxX, (int) Math.floor(hi + 1e-4f));
            int row = py * w;
            if (!overlay && !translucent && !additive && !fading && xa <= xb) {
                if (py < coverY0) coverY0 = py;
                if (py > coverY1) coverY1 = py;
                if (xa < coverX0) coverX0 = xa;
                if (xb > coverX1) coverX1 = xb;
            }
            for (int pxl = xa; pxl <= xb; pxl++) {
                float s = s0 + sdx * pxl, t = t0 + tdx * pxl;
                if (s < 0f || s >= 1f || t < 0f || t >= 1f) continue;
                int i = row + pxl;
                if (cutting && wy0 + s * wyu + t * wyv < cut) continue;
                if (gone > 0 && BAYER[(py & 3) << 2 | (pxl & 3)] < gone) continue;
                float d = d0 + s * du + t * dv;
                if (overlay) {
                    if (!cover[i] || d < z[i] - 0.6f) continue;
                } else if (d <= z[i]) continue;
                boolean see = translucent && !overlay;
                int tx = Math.min(sw - 1, Math.max(0, (int) (tu0 + s * tdu)));
                int ty = Math.min(sh - 1, Math.max(0, (int) (tv0 + t * tdv)));
                int c = src[ty * sw + tx];
                int a = c >>> 24;
                if (a == 0) continue;
                if (desat > 0) {
                    int lr = c >> 16 & 255, lg = c >> 8 & 255, lb = c & 255, l = (lr * 77 + lg * 150 + lb * 29) >> 8;
                    c = (c & 0xFF000000) | (lr + ((l - lr) * desat >> 8)) << 16 | (lg + ((l - lg) * desat >> 8)) << 8 | (lb + ((l - lb) * desat >> 8));
                }
                int cr = (c >> 16 & 255) * tr / 255 + ar, cg = (c >> 8 & 255) * tg / 255 + ag, cb = (c & 255) * tb / 255 + ab;
                if (glowing) {
                    float wy = wy0 + s * wyu + t * wyv;
                    float k = glowStrength * (1f - Math.max(0f, Math.min(1f, (wy - glowY) / glowRange)));
                    if (k > 0f) {
                        cr += (int) ((gr - cr * 0.4f) * k);
                        cg += (int) ((gg - cg * 0.4f) * k);
                        cb += (int) ((gb - cb * 0.4f) * k);
                    }
                }
                int out = 0xFF000000 | Math.min(255, Math.max(0, cr)) << 16 | Math.min(255, Math.max(0, cg)) << 8 | Math.min(255, Math.max(0, cb));
                if (src2 != null) {
                    int x2 = Math.min(sw2 - 1, Math.max(0, (int) (tu2 + s * tdu2)));
                    int y2 = Math.min(sh2 - 1, Math.max(0, (int) (tv2 + t * tdv2)));
                    int c2 = src2[y2 * sw2 + x2];
                    int a2 = c2 >>> 24;
                    if (a2 > 0) {
                        int r2 = Math.min(255, (c2 >> 16 & 255) * s2r / 255 + s2ar), g2 = Math.min(255, (c2 >> 8 & 255) * s2g / 255 + s2ag),
                                b2 = Math.min(255, (c2 & 255) * s2b / 255 + s2ab);
                        out = blend(a2 << 24 | r2 << 16 | g2 << 8 | b2, out);
                    }
                }
                if (overlay) {
                    px[i] = blend(a << 24 | (out & 0xFFFFFF), px[i]);
                    continue;
                }
                if (additive) {
                    int sa = a * faceAlpha / 255;
                    if (sa > 0) px[i] = add(out, sa, px[i]);
                    continue;
                }
                if (see) {
                    int sa = a * faceAlpha / 255;
                    if (sa > 0) px[i] = over(sa << 24 | (out & 0xFFFFFF), px[i]);
                    continue;
                }
                z[i] = d;
                if (!fading) {
                    cover[i] = true;
                    ids[i] = object;
                }
                px[i] = faceAlpha >= 255 ? out : faceAlpha << 24 | (out & 0xFFFFFF);
            }
        }
    }

    /**
     * Light that is the same all round a centre - a glow or a ring - added onto what is there over the ellipse the unit
     * disc (centre + s U + t V, s^2 + t^2 <= 1, GUI pixels) maps to, depth-tested, writing no depth. {@code lut} is its
     * alpha (0..255) by the squared radius, {@code lut.length} steps from 0 to 1; every row is solved for where it
     * crosses the disc, and for where it crosses {@code hole} (the squared radius inside which the light is 0) so a
     * ring's empty middle is skipped. As a textured quad a screen-sized glow or ring cost every pixel of its square
     * (the Celeste Dye's explosion spent 12 ms a frame on them).
     */
    public void radial(float cx, float cy, float ux, float uy, float vx, float vy, float d0, float du, float dv, int[] lut, float hole,
                       int rgb, float alpha) {
        int al = Math.round(Math.max(0f, Math.min(1f, alpha)) * 256f);
        if (al <= 0) return;
        cx = (cx - x) * scale;
        cy = (cy - y) * scale;
        ux *= scale;
        uy *= scale;
        vx *= scale;
        vy *= scale;
        float det = ux * vy - uy * vx;
        if (Math.abs(det) < 1e-4f) return;
        float inv = 1f / det;
        float ex = (float) Math.sqrt(ux * ux + vx * vx), ey = (float) Math.sqrt(uy * uy + vy * vy);
        int minX = Math.max(0, (int) Math.floor(cx - ex)), maxX = Math.min(w - 1, (int) Math.ceil(cx + ex));
        int minY = Math.max(0, (int) Math.floor(cy - ey)), maxY = Math.min(h - 1, (int) Math.ceil(cy + ey));
        if (minX > maxX || minY > maxY) return;
        float sdx = vy * inv, tdx = -uy * inv;
        float qa = sdx * sdx + tdx * tdx;
        if (qa < 1e-12f) return;
        int n = lut.length;
        float steps = n - 0.001f;
        for (int py = minY; py <= maxY; py++) {
            float dy = py + 0.5f - cy, dx0 = 0.5f - cx;
            float s0 = (dx0 * vy - dy * vx) * inv, t0 = (ux * dy - uy * dx0) * inv;
            // r^2(x) = qa x^2 + qb x + qc along the row: where it is under 1, and where it is under the hole.
            float qb = 2f * (s0 * sdx + t0 * tdx), qc = s0 * s0 + t0 * t0;
            float disc = qb * qb - 4f * qa * (qc - 1f);
            if (disc <= 0f) continue;
            float sq = (float) Math.sqrt(disc);
            int xa = Math.max(minX, (int) Math.ceil((-qb - sq) / (2f * qa))), xb = Math.min(maxX, (int) Math.floor((-qb + sq) / (2f * qa)));
            int ha = Integer.MAX_VALUE, hb = Integer.MIN_VALUE;
            if (hole > 0f) {
                float dh = qb * qb - 4f * qa * (qc - hole);
                if (dh > 0f) {
                    float sh = (float) Math.sqrt(dh);
                    ha = (int) Math.floor((-qb - sh) / (2f * qa)) + 1;
                    hb = (int) Math.ceil((-qb + sh) / (2f * qa)) - 1;
                }
            }
            int row = py * w;
            for (int pxl = xa; pxl <= xb; pxl++) {
                if (pxl >= ha && pxl <= hb) {
                    pxl = hb;
                    continue;
                }
                float s = s0 + sdx * pxl, t = t0 + tdx * pxl;
                float r2 = s * s + t * t;
                if (r2 >= 1f) continue;
                int i = row + pxl;
                if (d0 + s * du + t * dv <= z[i]) continue;
                int a = lut[(int) (r2 * steps)] * al >> 8;
                if (a > 0) px[i] = add(rgb, a, px[i]);
            }
        }
    }

    /** A surface that hides what is behind (below) it and draws nothing: the lava, cutting off what has sunk. */
    public void occluder(float ox, float oy, float ux, float uy, float vx, float vy, float d0, float du, float dv) {
        ox = (ox - x) * scale;
        oy = (oy - y) * scale;
        ux *= scale;
        uy *= scale;
        vx *= scale;
        vy *= scale;
        float det = ux * vy - uy * vx;
        if (Math.abs(det) < 1e-4f) return;
        float inv = 1f / det;
        int minX = Math.max(0, (int) Math.floor(Math.min(Math.min(ox, ox + ux), Math.min(ox + vx, ox + ux + vx))));
        int maxX = Math.min(w - 1, (int) Math.ceil(Math.max(Math.max(ox, ox + ux), Math.max(ox + vx, ox + ux + vx))));
        int minY = Math.max(0, (int) Math.floor(Math.min(Math.min(oy, oy + uy), Math.min(oy + vy, oy + uy + vy))));
        int maxY = Math.min(h - 1, (int) Math.ceil(Math.max(Math.max(oy, oy + uy), Math.max(oy + vy, oy + uy + vy))));
        float sdx = vy * inv, tdx = -uy * inv;
        for (int py = minY; py <= maxY; py++) {
            float dy = py + 0.5f - oy;
            float dx0 = 0.5f - ox;
            float s0 = (dx0 * vy - dy * vx) * inv, t0 = (ux * dy - uy * dx0) * inv;
            // Where both s and t lie in [0, 1) along this row - no allocation, this runs per row per face.
            float lo = minX, hi = maxX + 1;
            if (Math.abs(sdx) < 1e-9f) {
                if (s0 < 0f || s0 >= 1f) continue;
            } else {
                float ea = -s0 / sdx, eb = (1f - s0) / sdx;
                lo = Math.max(lo, Math.min(ea, eb));
                hi = Math.min(hi, Math.max(ea, eb));
            }
            if (Math.abs(tdx) < 1e-9f) {
                if (t0 < 0f || t0 >= 1f) continue;
            } else {
                float ea = -t0 / tdx, eb = (1f - t0) / tdx;
                lo = Math.max(lo, Math.min(ea, eb));
                hi = Math.min(hi, Math.max(ea, eb));
            }
            if (lo > hi) continue;
            int xa = Math.max(minX, (int) Math.ceil(lo - 1e-4f)), xb = Math.min(maxX, (int) Math.floor(hi + 1e-4f));
            int row = py * w;
            for (int pxl = xa; pxl <= xb; pxl++) {
                float s = s0 + sdx * pxl, t = t0 + tdx * pxl;
                if (s < 0f || s >= 1f || t < 0f || t >= 1f) continue;
                int i = row + pxl;
                float d = d0 + s * du + t * dv;
                if (d > z[i]) z[i] = d;
            }
        }
    }

    /** The outline: every empty pixel within {@code r} image pixels of the model turns black. */
    public void ink(int r) {
        if (r <= 0) return;
        int n = w * h;
        Arrays.fill(across, 0, n, false);
        for (int yy = 0; yy < h; yy++) {
            int run = -1_000_000;
            for (int xx = 0; xx < w; xx++) {
                if (cover[yy * w + xx]) run = xx;
                if (xx - run <= r) across[yy * w + xx] = true;
            }
            run = 1_000_000;
            for (int xx = w - 1; xx >= 0; xx--) {
                if (cover[yy * w + xx]) run = xx;
                if (run - xx <= r) across[yy * w + xx] = true;
            }
        }
        // Then down the columns - walked row by row, a last-seen row per column, so memory is read in order.
        if (lastRow.length < w) lastRow = new int[w];
        Arrays.fill(lastRow, 0, w, -1_000_000);
        for (int yy = 0; yy < h; yy++) {
            int row = yy * w;
            for (int xx = 0; xx < w; xx++) {
                if (across[row + xx]) lastRow[xx] = yy;
                if (yy - lastRow[xx] <= r && !cover[row + xx] && (px[row + xx] >>> 24) == 0) px[row + xx] = 0xFF000000 | inkRgb;
            }
        }
        Arrays.fill(lastRow, 0, w, 1_000_000);
        for (int yy = h - 1; yy >= 0; yy--) {
            int row = yy * w;
            for (int xx = 0; xx < w; xx++) {
                if (across[row + xx]) lastRow[xx] = yy;
                if (lastRow[xx] - yy <= r && !cover[row + xx] && (px[row + xx] >>> 24) == 0) px[row + xx] = 0xFF000000 | inkRgb;
            }
        }
    }

    private int[] lastRow = new int[0];

    /**
     * Each object's own outline, {@code r} image pixels wide: round every object's silhouette, black is laid over empty
     * space and over any other object that lies behind it - so a body in front of a pillar is outlined against the
     * pillar, and a pillar in front of the body cuts the body's outline off. Parts of one object do not outline each
     * other. Only the silhouette's edge pixels stamp a disc, so it costs about the outline's area. Call it after the
     * solid faces and before the translucent ones.
     */
    public void inkObjects(int r) {
        inkObjects(r, Integer.MIN_VALUE, INKLESS - 1);
    }

    /** {@link #inkObjects(int)} for the objects {@code fromId..toId} only - one colour of outline for some, another for the rest. */
    public void inkObjects(int r, int fromId, int toId) {
        if (r <= 0 || coverX1 < coverX0) return;
        int r2 = r * r + r;
        for (int yy = coverY0; yy <= coverY1; yy++) {
            int row = yy * w;
            for (int xx = coverX0; xx <= coverX1; xx++) {
                int i = row + xx;
                if (!cover[i] || ids[i] >= INKLESS || ids[i] < fromId || ids[i] > toId) continue;
                int id = ids[i];
                float d = z[i];
                // An edge: a neighbour that is empty, or another object behind this one (the image's own border is not one).
                boolean edge = xx > 0 && outside(i - 1, id, d) || xx < w - 1 && outside(i + 1, id, d)
                        || yy > 0 && outside(i - w, id, d) || yy < h - 1 && outside(i + w, id, d);
                if (!edge) continue;
                int y0 = Math.max(0, yy - r), y1 = Math.min(h - 1, yy + r), x0 = Math.max(0, xx - r), x1 = Math.min(w - 1, xx + r);
                for (int sy = y0; sy <= y1; sy++) {
                    int dy = sy - yy, srow = sy * w;
                    for (int sx = x0; sx <= x1; sx++) {
                        int dx = sx - xx;
                        if (dx * dx + dy * dy > r2) continue;
                        int j = srow + sx;
                        if (!cover[j]) {
                            if ((px[j] >>> 24) == 0 && (!inkDepthTested || z[j] < d - 0.35f)) px[j] = 0xFF000000 | inkRgb;
                        } else if (ids[j] != id && z[j] < d - 0.35f) {
                            px[j] = 0xFF000000 | inkRgb;
                        }
                    }
                }
            }
        }
    }

    /** Whether pixel {@code j} is outside object {@code id}'s surface at depth {@code d} - empty, or another object behind it. */
    private boolean outside(int j, int id, float d) {
        return !cover[j] || ids[j] != id && z[j] < d - 0.35f;
    }

    /**
     * Takes another raster's depth (same frame, same size) without its colour or coverage: what is drawn next is hidden
     * wherever that raster's models are nearer - a see-through ghost drawn on its own, then faded, still goes behind
     * the trees in front of it.
     */
    public void depthFrom(ModelRaster o) {
        if (o.w != w || o.h != h) return;
        System.arraycopy(o.z, 0, z, 0, w * h);
    }

    /** The depth of the nearest surface at a GUI point (larger is nearer), or negative infinity for none. */
    public float depthAt(float guiX, float guiY) {
        int ix = (int) ((guiX - x) * scale), iy = (int) ((guiY - y) * scale);
        if (ix < 0 || iy < 0 || ix >= w || iy >= h) return Float.NEGATIVE_INFINITY;
        return z[iy * w + ix];
    }

    /** Whether a point at depth {@code d} would be hidden by a surface here (a particle behind a tree). */
    public boolean hides(float guiX, float guiY, float d) {
        return d < depthAt(guiX, guiY) - 0.35f;
    }

    /** Fades the whole image. */
    public void fade(float alpha) {
        if (alpha >= 0.999f) return;
        int n = w * h, k = Math.round(Math.max(0f, alpha) * 256);
        for (int i = 0; i < n; i++) {
            int c = px[i];
            if (c == 0) continue;
            px[i] = ((c >>> 24) * k >> 8) << 24 | (c & 0xFFFFFF);
        }
    }

    /** Whether anything at all was drawn. */
    public boolean any() {
        int n = w * h;
        for (int i = 0; i < n; i++) if (px[i] != 0) return true;
        return false;
    }

    /**
     * Light added to a straight-alpha pixel: {@code rgb} times {@code a}/255 added to its premultiplied colour; the alpha
     * grows to the brightest channel, so over nothing the light is its own coverage.
     */
    private static int add(int rgb, int a, int dst) {
        int da = dst >>> 24;
        // Light of a full colour (a channel at 255) on nothing is itself at its own coverage: skips the divisions on
        // most of a big glow's pixels, and comes out within a step of the long way.
        if (da == 0 && a <= 255 && ((rgb >> 16 & 255) == 255 || (rgb >> 8 & 255) == 255 || (rgb & 255) == 255)) return a << 24 | rgb & 0xFFFFFF;
        int pr = (dst >> 16 & 255) * da / 255 + (rgb >> 16 & 255) * a / 255;
        int pg = (dst >> 8 & 255) * da / 255 + (rgb >> 8 & 255) * a / 255;
        int pb = (dst & 255) * da / 255 + (rgb & 255) * a / 255;
        if (pr > 255) pr = 255;
        if (pg > 255) pg = 255;
        if (pb > 255) pb = 255;
        int na = Math.max(da, Math.max(pr, Math.max(pg, pb)));
        if (na == 0) return dst;
        return na << 24 | (pr * 255 / na) << 16 | (pg * 255 / na) << 8 | (pb * 255 / na);
    }

    /** Straight-alpha "over" for a destination that may itself be see-through (a translucent face over empty space). */
    private static int over(int src, int dst) {
        int sa = src >>> 24, da = dst >>> 24;
        if (sa >= 255 || da == 0) return src;
        if (da >= 255) return blend(src, dst);
        int oa = sa + da * (255 - sa) / 255;
        if (oa <= 0) return 0;
        int db = da * (255 - sa) / 255;
        int r = ((src >> 16 & 255) * sa + (dst >> 16 & 255) * db) / oa;
        int g = ((src >> 8 & 255) * sa + (dst >> 8 & 255) * db) / oa;
        int b = ((src & 255) * sa + (dst & 255) * db) / oa;
        return oa << 24 | r << 16 | g << 8 | b;
    }

    private static int blend(int src, int dst) {
        int sa = src >>> 24;
        if (sa == 255) return src;
        int ia = 255 - sa;
        // x / 255, rounded, for x up to 255 * 255, as a multiply and a shift.
        int r = (((src >> 16 & 255) * sa + (dst >> 16 & 255) * ia) + 128) * 257 >> 16;
        int g = (((src >> 8 & 255) * sa + (dst >> 8 & 255) * ia) + 128) * 257 >> 16;
        int b = (((src & 255) * sa + (dst & 255) * ia) + 128) * 257 >> 16;
        return 0xFF000000 | r << 16 | g << 8 | b;
    }
}
