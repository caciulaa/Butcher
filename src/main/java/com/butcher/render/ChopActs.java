package com.butcher.render;

import com.butcher.anim.ChopTimeline;
import com.butcher.render.art.ChopArt;

import java.util.Random;

import static com.butcher.render.ChopScene.SHEET;
import static com.butcher.render.ChopScene.depth;
import static com.butcher.render.ChopScene.ease01;

/**
 * Every creature's own animation on the Chopping Block (0.4.1; the user, 2026-12-01: "make animations for every
 * diana mob"). Until now the twelve differed only by the head on the board. Each now brings something of its own
 * from the moment it lands to the split:
 *
 * <pre>
 *   Siamese Lynxes   there are two of them: the twin flinches at each blow and bolts before the last
 *   Stranded Nymph   the tide comes in round the board, higher with every blow
 *   Cretan Bull      horns and a ring through the nose
 *   Harpy            wings beating faster and faster
 *   Gaia Construct   its rubble orbits the head; every blow knocks two stones out of the ring
 *   Minotaur         horns
 *   Minos Champion   a laurel wreath that loses its leaves at every blow
 *   Sphinx           the sand piling up on the board as its time runs out
 *   Manticore        the tail rears up behind the board and jabs at the cleaver
 *   King Minos       the first blow knocks his crown off
 * </pre>
 *
 * <b>Only 3D (0.5.0, the user: "if they are not 3d, remove them").</b> Every pixel square, line, rune, flat item card
 * and flat coin went: the Hunter's arrows, the Lynx's speed lines, the Nymph's ripples and spray, the Bull's steam, the
 * Harpy's loose feathers and screech, Gaia's sparks, the Minotaur's labyrinth, the Champion's sword, the Sphinx's runes
 * and falling sand, the Inquisitor's chains, the Manticore's venom and King Minos's coins. The Hunter and the Inquisitor
 * have no act now.
 *
 * The rule holds: everything here is a function of the creature, the seed and the scene's clock - never the
 * verdict - so the frames before the split stay the same whatever dropped (ChopTest). At the split the creature's
 * things are gone within a third of a second, and the drop's own ending has the screen.
 *
 * Drawn in three passes, each thing in the pass where it sits: on the ground behind the board (before the board is
 * drawn), over the board behind the head (before the head), and in front (after the cleaver). Boxes of the sheet's
 * 16px tiles only, outlined as the head is.
 */
final class ChopActs {
    private ChopActs() {}

    static final int GROUND = 0, BEHIND = 1, FRONT = 2;

    private static final float H = ChopTimeline.HEAD, BW = ChopTimeline.BLOCK_W, BD = ChopTimeline.BLOCK_D, BH = ChopTimeline.BLOCK_H;
    private static final long LAND = ChopTimeline.LAND, CYCLE = ChopTimeline.CYCLE, SPLIT = ChopTimeline.SPLIT;
    private static final float PI = (float) Math.PI, TAU = (float) (Math.PI * 2);
    private static final String[] TEX = ChopScene.all(SHEET);

    // This frame's state. Drawn from one thread only, as the scene is.
    private static int pass;
    /** 1 until the split, then down to 0 in a third of a second: everything shrinks or fades by it. */
    private static float keep;
    private static ChopScene.Canvas c;
    private static long seed;
    /** The end of the board nearer the camera along x: +1 or -1. The head's front (+z) always faces it. */
    private static int nearX;

    static void draw(ChopTimeline tl, long t, int which, ChopScene.Canvas canvas) {
        float gone = ease01((t - SPLIT) / 300f);
        if (gone >= 1f || ChopScene.sceneAlpha <= 0.01f) return;
        // The endings' overlays (the Crown's gold, the glint) are theirs: nothing here wears them.
        ChopScene.Gild gild = ChopScene.gild;
        ChopScene.Glint glint = ChopScene.glintHook;
        boolean four = ChopScene.inkFour;
        ChopScene.gild = null;
        ChopScene.glintHook = null;
        ChopScene.inkFour = true;
        pass = which;
        keep = 1f - gone;
        c = canvas;
        seed = tl.seed();
        nearX = depth(1f, 0f, 0f) > depth(-1f, 0f, 0f) ? 1 : -1;
        switch (tl.creature()) {
            case SIAMESE_LYNX -> lynx(tl, t);
            case STRANDED_NYMPH -> nymph(tl, t);
            case CRETAN_BULL -> bull(tl, t);
            case HARPY -> harpy(tl, t);
            case GAIA_CONSTRUCT -> gaia(tl, t);
            case MINOTAUR -> minotaur(tl, t);
            case CHAMPION -> champion(tl, t);
            case SPHINX -> sphinx(tl, t);
            case MANTICORE -> manticore(tl, t);
            case KING_MINOS -> king(tl, t);
            // The Minos Hunter's arrows were flat cards, the Inquisitor's chains flat squares - and its four steel
            // anchor blocks went with them, as nothing hung from them any more: neither has an act now.
            default -> { }
        }
        ChopScene.inkWidth = 0f;
        ChopScene.inkFour = four;
        ChopScene.gild = gild;
        ChopScene.glintHook = glint;
    }

    // ================================================================== the clock

    /** Seconds since chop {@code k} landed; negative before it. */
    private static float since(long t, int k) {
        return (t - ChopTimeline.blowTime(k)) / 1000f;
    }

    /** How many of the three chops have landed. */
    private static int landed(long t) {
        int n = 0;
        for (int k = 0; k < 3; k++) if (t >= ChopTimeline.STRIKES[k]) n++;
        return n;
    }

    /** The last wind-up, 0..1. */
    private static float wind(long t) {
        float w = (t - CYCLE) / (float) (SPLIT - CYCLE);
        return w < 0f ? 0f : Math.min(1f, w);
    }

    // ================================================================== drawing

    /** Which pass a thing at this place is drawn in. */
    private static int layerOf(float x, float y, float z) {
        boolean over = y >= -0.6f && Math.abs(x) <= BW + 0.6f && Math.abs(z) <= BD + 0.6f;
        float d = depth(x, y, z);
        if (over) return d < depth(0f, H, 0f) ? BEHIND : FRONT;
        return d < depth(0f, -BH / 2f, 0f) ? GROUND : FRONT;
    }

    private static float ink() {
        return Math.max(1.2f, ChopScene.size / 4.5f);
    }

    /** A box of one sheet tile, outlined, tinted - in the pass its middle belongs to. */
    private static void tile(int[] rect, float x, float y, float z, float ax, float ay, float az,
                             float hx, float hy, float hz, int rgb, float glow) {
        tileIn(layerOf(x, y, z), rect, x, y, z, ax, ay, az, hx, hy, hz, rgb, glow);
    }

    private static void tileIn(int layer, int[] rect, float x, float y, float z, float ax, float ay, float az,
                               float hx, float hy, float hz, int rgb, float glow) {
        if (layer != pass) return;
        hx *= keep; hy *= keep; hz *= keep;
        if (hx < 0.04f || hy < 0.04f || hz < 0.04f) return;
        int[][] r = {rect, rect, rect, rect, rect, rect};
        float cr = (rgb >> 16 & 255) / 255f, cg = (rgb >> 8 & 255) / 255f, cb = (rgb & 255) / 255f;
        ChopScene.inkWidth = ink();
        ChopScene.box(x, y, z, ax, ay, az, hx, hy, hz, TEX, r, cr, cg, cb, glow, 1f, c);
        ChopScene.inkWidth = 0f;
        ChopScene.box(x, y, z, ax, ay, az, hx, hy, hz, TEX, r, cr, cg, cb, glow, 1f, c);
    }

    /**
     * A box from one place to another: {@code hw} half across (the way that is level and square to it, as near as
     * may be) and {@code hd} half thick. The tile's top is at the far end.
     */
    private static void rod(int[] rect, float x0, float y0, float z0, float x1, float y1, float z1,
                            float hw, float hd, int rgb, float glow) {
        float dx = x1 - x0, dy = y1 - y0, dz = z1 - z0;
        float len = (float) Math.sqrt(dx * dx + dy * dy + dz * dz);
        if (len < 0.01f) return;
        float mx = (x0 + x1) / 2f, my = (y0 + y1) / 2f, mz = (z0 + z1) / 2f;
        if (layerOf(mx, my, mz) != pass) return;
        float[] Y = {dx / len, dy / len, dz / len};
        // Thickness runs as near the world's z as it can; if the rod itself lies along z, along x.
        float[] Z = perp(Y, 0f, 0f, 1f);
        if (Z == null) Z = perp(Y, 1f, 0f, 0f);
        float[] X = {Y[1] * Z[2] - Y[2] * Z[1], Y[2] * Z[0] - Y[0] * Z[2], Y[0] * Z[1] - Y[1] * Z[0]};
        float hl = len / 2f * keep;
        hw *= keep; hd *= keep;
        if (hl < 0.04f || hw < 0.03f || hd < 0.03f) return;
        int[][] r = {rect, rect, rect, rect, rect, rect};
        float cr = (rgb >> 16 & 255) / 255f, cg = (rgb >> 8 & 255) / 255f, cb = (rgb & 255) / 255f;
        ChopScene.inkWidth = ink();
        ChopScene.boxAxes(mx, my, mz, X, Y, Z, hw, hl, hd, TEX, r, cr, cg, cb, glow, 1f, c);
        ChopScene.inkWidth = 0f;
        ChopScene.boxAxes(mx, my, mz, X, Y, Z, hw, hl, hd, TEX, r, cr, cg, cb, glow, 1f, c);
    }

    /** The part of (x, y, z) square to the unit vector {@code n}, made a unit vector; null if there is none. */
    private static float[] perp(float[] n, float x, float y, float z) {
        float d = x * n[0] + y * n[1] + z * n[2];
        float px = x - d * n[0], py = y - d * n[1], pz = z - d * n[2];
        float l = (float) Math.sqrt(px * px + py * py + pz * pz);
        if (l < 0.2f) return null;
        return new float[]{px / l, py / l, pz / l};
    }

    // ================================================================== Siamese Lynxes: the twin

    private static void lynx(ChopTimeline tl, long t) {
        long late = 130;
        if (t < late) return;
        float h = 2.45f;
        int end = -nearX;
        float x0 = end * 6.5f, z0 = 4.3f;
        float x = x0, z = z0, y = h + tl.headDrop(t - late), roll = 0f;
        long looks = LAND + late + 220;
        if (t > looks && t < ChopTimeline.STRIKES[0]) roll = 0.2f * (float) Math.sin((t - looks) / 105.0);
        for (int k = 0; k < 3; k++) {
            long dt = t - ChopTimeline.STRIKES[k];
            if (dt < 0 || dt >= 360) continue;
            float u = dt / 360f;
            y += 3.4f * (float) Math.sin(Math.PI * u);
            roll += end * 0.4f * (float) Math.sin(Math.PI * u);
        }
        if (t >= CYCLE) {
            // It has seen enough: a crouch, and off the end of the board.
            float u = (t - CYCLE) / 480f;
            if (u > 1.6f) return;
            float crouch = Math.min(1f, u / 0.22f), go = Math.max(0f, (u - 0.22f) / 0.78f);
            y = h - 0.5f * crouch * (go > 0f ? 0f : 1f) + 11f * go * (1f - go * 0.62f);
            x = x0 + end * 30f * go * go;
            z = z0 + 6f * go;
            roll = -end * 0.9f * go;
        }
        if (layerOf(x, y, z) == pass && keep > 0.05f) {
            ChopScene.wholeHead(c.creatureSkin(tl.creature()), x, y, z, h * keep, roll, 1f, c);
        }
    }

    // ================================================================== Stranded Nymph: the tide

    private static void nymph(ChopTimeline tl, long t) {
        float lvl = 0.8f * ease01((t - 280) / 520f);
        for (int k = 0; k < 3; k++) lvl += 0.75f * ease01((t - ChopTimeline.STRIKES[k]) / 260f);
        lvl += 0.65f * wind(t) + 0.07f * (float) Math.sin(t / 170.0);
        lvl *= keep;
        if (lvl <= 0.03f) return;
        float top = -BH + lvl, bot = -BH - 3f;
        float x1 = BW + 6.5f, z1 = BD + 6.5f;
        int[] wtr = ChopArt.WATER;
        // The sea round the board, in four pieces: only their outer walls and their tops are drawn.
        strip(-(BW + x1) / 2f, 0f, (x1 - BW) / 2f, z1, top, bot, new int[][]{null, wtr, wtr, null, wtr, wtr});
        strip((BW + x1) / 2f, 0f, (x1 - BW) / 2f, z1, top, bot, new int[][]{wtr, null, wtr, null, wtr, wtr});
        strip(0f, -(BD + z1) / 2f, BW, (z1 - BD) / 2f, top, bot, new int[][]{null, null, wtr, null, null, wtr});
        strip(0f, (BD + z1) / 2f, BW, (z1 - BD) / 2f, top, bot, new int[][]{null, null, wtr, null, wtr, null});
    }

    /** One piece of the sea: see-through, its top at {@code top}. Behind the board or in front of it, by where it is. */
    private static void strip(float cx, float cz, float hx, float hz, float top, float bot, int[][] rects) {
        int layer = depth(cx, 0f, cz) < depth(0f, 0f, 0f) ? GROUND : FRONT;
        if (layer != pass) return;
        ChopScene.inkWidth = 0f;
        ChopScene.box(cx, (top + bot) / 2f, cz, 0f, 0f, 0f, hx, (top - bot) / 2f, hz, TEX, rects, 1f, 1f, 1f, 0f, 0.62f * keep, c);
    }

    // ================================================================== horns: the Bull's and the Minotaur's

    private static void horns(float drop, float out, float up, float thick, int root, int tip) {
        for (int s = -1; s <= 1; s += 2) {
            float[][] p = {{H - 0.3f, 6.2f}, {H + 2.6f * out, 6.9f}, {H + 3.9f * out, 6.9f + 2.3f * up}, {H + 3.2f * out, 6.9f + 5.0f * up}};
            for (int i = 0; i < 3; i++) {
                float k = thick * (1f - 0.27f * i);
                rod(ChopArt.HORN, s * p[i][0], p[i][1] + drop, 0f, s * p[i + 1][0], p[i + 1][1] + drop, 0f, k, k,
                        ChopScene.mix(root, tip, i / 2f), 0f);
            }
        }
    }

    // ================================================================== Cretan Bull: the snort

    private static void bull(ChopTimeline tl, long t) {
        float drop = tl.headDrop(t);
        horns(drop, 1f, 1f, 1.0f, 0xC8B48A, 0xFFFFFF);
        // The ring through its nose.
        float ry = 1.15f + drop, rz = H + 0.45f;
        rod(ChopArt.GOLD, -0.95f, ry + 1.5f, rz, -0.95f, ry, rz, 0.24f, 0.24f, 0xFFFFFF, 0f);
        rod(ChopArt.GOLD, 0.95f, ry + 1.5f, rz, 0.95f, ry, rz, 0.24f, 0.24f, 0xFFFFFF, 0f);
        rod(ChopArt.GOLD, -1.15f, ry, rz, 1.15f, ry, rz, 0.24f, 0.24f, 0xFFFFFF, 0f);
    }

    // ================================================================== Harpy: wings

    private static final int[] PLUME = {0x8E5AD8, 0x6B3FB0, 0xA874EC, 0x7B4BC0, 0xC060D0, 0xE070C0};

    private static void harpy(ChopTimeline tl, long t) {
        float drop = tl.headDrop(t), w = wind(t);
        // The beat quickens with every chop, and races through the wind-up.
        float beats = 1.25f * t / 1000f + 2.2f * w * w;
        for (int k = 0; k < 3; k++) beats += 0.55f * Math.max(0f, since(t, k));
        float flap = (float) Math.sin(beats * TAU);
        float open = ease01((t - (LAND - 160)) / 320f);
        if (open > 0.01f) {
            for (int s = -1; s <= 1; s += 2) {
                float rx = s * (H + 0.05f), ry = 5.3f + drop, rz = -1.3f;
                for (int i = 5; i >= 0; i--) {
                    float f = i / 5f;
                    float ang = (0.95f - 1.3f * f) * open + 0.42f * flap * (1f - 0.45f * f) * open;
                    float len = (9.6f - 3.3f * f) * (0.3f + 0.7f * open);
                    float oy = ry - 2.3f * f;
                    rod(ChopArt.FEATHER, rx, oy, rz, rx + s * (float) Math.cos(ang) * len, oy + (float) Math.sin(ang) * len, rz - 1.0f - 0.35f * i,
                            1.05f, 0.14f, PLUME[i], 0f);
                }
            }
        }
    }

    // ================================================================== Gaia Construct: rubble

    private static void gaia(ChopTimeline tl, long t) {
        Random r = new Random(seed * 17 + 9);
        float w = wind(t);
        float turn = turnAt(t);
        for (int i = 0; i < 8; i++) {
            float size = 0.95f + 0.6f * r.nextFloat(), tum = r.nextFloat() * TAU, tumV = 1.4f + 2f * r.nextFloat();
            int k = i / 2;                              // the chop that knocks this one out of the ring; 3 is none
            float a0 = i * TAU / 8f + (i % 2) * 0.25f;
            float hgt = i % 2 == 0 ? 3.1f : 7.5f, rad = 7.6f;
            long rise = 220 + i * 55L;
            if (t < rise) continue;
            float x, y, z;
            if (k < 3 && t >= ChopTimeline.STRIKES[k]) {
                float sec = since(t, k), ab = turnAt(ChopTimeline.STRIKES[k]) + a0;
                float ca = (float) Math.cos(ab), sa = (float) Math.sin(ab);
                // Off at a tangent, out, and down past the board.
                x = ca * rad + (-sa * 6.5f + ca * 7f) * sec;
                z = sa * rad + (ca * 6.5f + sa * 7f) * sec;
                y = hgt + 6f * sec - 36f * sec * sec;
                if (y < -BH - 12f) continue;
            } else {
                float a = turn + a0, up = ease01((t - rise) / 520f);
                x = (float) Math.cos(a) * rad;
                z = (float) Math.sin(a) * rad;
                y = -7f + (hgt + 7f) * up + 0.5f * (float) Math.sin(t / 300.0 + i) + 0.6f * w * (float) Math.sin(t / 40.0 + i * 2);
            }
            float sec = t / 1000f;
            tile(ChopArt.STONE, x, y, z, tum + sec * tumV, tum * 0.7f + sec * tumV * 0.6f, 0f, size, size, size, 0xFFFFFF, 0f);
        }
    }

    /** How far the rubble's ring has turned by {@code t}, radians: steady, then spinning up through the wind-up. */
    private static float turnAt(long t) {
        float w = wind(t);
        return t / 1000f * 0.9f + 3.4f * w * w;
    }

    // ================================================================== Minotaur: the labyrinth

    private static void minotaur(ChopTimeline tl, long t) {
        horns(tl.headDrop(t), 0.72f, 1.2f, 0.9f, 0x6E5A40, 0xD8C8A0);
    }

    // ================================================================== Minos Champion: the laurels

    private static void champion(ChopTimeline tl, long t) {
        float drop = tl.headDrop(t);
        int n = 16;
        int[] lostBy = {0, 5, 10, 14};
        int lost = lostBy[landed(t)];
        for (int i = 0; i < n; i++) {
            // Round the head like a square band: four leaves a side.
            int side = i / 4;
            float along = -3.45f + 2.3f * (i % 4), off = H + 0.55f;
            float lx, lz, turn;
            switch (side) {
                case 0 -> { lx = along; lz = off; turn = 0f; }
                case 1 -> { lx = off; lz = -along; turn = PI / 2f; }
                case 2 -> { lx = -along; lz = -off; turn = 0f; }
                default -> { lx = -off; lz = along; turn = PI / 2f; }
            }
            float ly = 6.35f + drop + (i % 2) * 0.45f;
            int rank = (i * 7 + (int) Math.floorMod(seed, 16)) % n;
            int rgb = i % 4 == 3 ? 0xE8C44A : (i % 2 == 0 ? 0x4FA84A : 0x7AC85A);
            if (rank < lost) {
                // Struck off: it flutters down.
                int k = rank < 5 ? 0 : rank < 10 ? 1 : 2;
                float sec = since(t, k);
                if (sec > 1.0f) continue;
                float ox = lx / (H + 0.55f), oz = lz / (H + 0.55f);
                float x = lx + ox * 6f * sec + 1.2f * (float) Math.sin(sec * 7f + i), z = lz + oz * 6f * sec;
                float y = ly + 5f * sec - 13f * sec * sec;
                float spin = sec * 6f + i, shrink = 1f - sec;
                tile(ChopArt.LEAF, x, y, z, spin * 0.6f, turn + spin, 0.3f + spin * 0.8f, 1.05f * shrink, 0.5f * shrink, 0.24f * shrink, rgb, 0f);
            } else {
                tile(ChopArt.LEAF, lx, ly, lz, 0f, turn, 0.3f * (i % 2 == 0 ? 1f : -1f), 1.05f, 0.5f, 0.24f, rgb, 0f);
            }
        }
    }

    // ================================================================== Sphinx: the riddle

    private static void sphinx(ChopTimeline tl, long t) {
        // Its time running out: sand piling up on the far end of the board, until the split.
        float sx = -nearX * 6.5f, sz = 3.2f;
        float g = Math.max(0f, Math.min(1f, (t - 620) / (float) (SPLIT - 620)));
        if (t < 520) return;
        float b = 0.7f + 2.1f * g;
        tile(ChopArt.SAND, sx, 0.4f, sz, 0f, 0f, 0f, b, 0.4f, b, 0xFFFFFF, 0f);
        if (b > 1.3f) tile(ChopArt.SAND, sx, 1.2f, sz, 0f, 0f, 0f, b - 0.9f, 0.4f, b - 0.9f, 0xFFFFFF, 0f);
        if (b > 2.2f) tile(ChopArt.SAND, sx, 2.0f, sz, 0f, 0f, 0f, b - 1.8f, 0.4f, b - 1.8f, 0xFFFFFF, 0f);
    }

    // ================================================================== Manticore: the tail

    private static void manticore(ChopTimeline tl, long t) {
        int s = -nearX;
        float in = ease01((t - 220) / 620f), w = wind(t);
        if (in <= 0f) return;
        float jab = 0f;
        int jk = 0;
        for (int k = 0; k < 3; k++) {
            long dt = t - ChopTimeline.STRIKES[k] + 70;
            if (dt >= 0 && dt < 280) { jab = (float) Math.sin(Math.PI * dt / 280.0); jk = k; }
        }
        float sway = 0.5f * (float) Math.sin(t / 260.0), tremble = 0.3f * w * (float) Math.sin(t / 12.0);
        float bx = s * 7.4f;
        float[] p0 = {bx, -BH - 3f, -BD - 3.2f};
        float[] p1 = {bx + s * 1.6f, 1f + 7f * in, -BD - 7.2f};
        float[] p2 = {bx + s * 0.6f + sway, 1f + (16f + 3f * w) * in, -BD - 1.0f};
        float[] p3 = {bx - s * 2.3f + sway * 0.6f, 1f + (12.2f + 2.4f * w) * in + tremble, 1.4f};
        // The jab: the barb darts at where the blade comes down.
        p3[0] += (tl.strikeX(jk) - p3[0]) * 0.42f * jab;
        p3[1] += (2f * H + 1.5f - p3[1]) * 0.42f * jab;
        p3[2] += (0f - p3[2]) * 0.42f * jab;
        int segs = 9;
        float[] prev = p0;
        float[] dir = {0f, -1f, 0f};
        for (int i = 1; i <= segs; i++) {
            float u = i / (float) segs, v = 1f - u;
            float[] p = {
                    v * v * v * p0[0] + 3 * v * v * u * p1[0] + 3 * v * u * u * p2[0] + u * u * u * p3[0],
                    v * v * v * p0[1] + 3 * v * v * u * p1[1] + 3 * v * u * u * p2[1] + u * u * u * p3[1],
                    v * v * v * p0[2] + 3 * v * v * u * p1[2] + 3 * v * u * u * p2[2] + u * u * u * p3[2]};
            float k = 1.75f - 0.8f * u;
            rod(ChopArt.CHITIN, prev[0], prev[1], prev[2], p[0], p[1], p[2], k, k, 0xFFFFFF, 0f);
            dir = new float[]{p[0] - prev[0], p[1] - prev[1], p[2] - prev[2]};
            prev = p;
        }
        float dl = (float) Math.sqrt(dir[0] * dir[0] + dir[1] * dir[1] + dir[2] * dir[2]);
        if (dl < 0.01f) return;
        dir[0] /= dl; dir[1] /= dl; dir[2] /= dl;
        // The sting: a bulb, and the barb.
        float tx = prev[0] + dir[0] * 1.0f, ty = prev[1] + dir[1] * 1.0f, tz = prev[2] + dir[2] * 1.0f;
        tile(ChopArt.BULB, tx, ty, tz, t / 900f, 0.4f, 0f, 1.3f, 1.3f, 1.3f, 0xFFFFFF, 0f);
        float ex = tx + dir[0] * 3.6f, ey = ty + dir[1] * 3.6f - 0.8f, ez = tz + dir[2] * 3.6f;
        rod(ChopArt.HORN, tx + dir[0] * 1.1f, ty + dir[1] * 1.1f, tz + dir[2] * 1.1f, ex, ey, ez, 0.36f, 0.36f, 0x50202A, 0f);
    }

    // ================================================================== King Minos: the crown, and gold

    private static void king(ChopTimeline tl, long t) {
        float drop = tl.headDrop(t);
        float cx = 0f, cy = 2f * H + 0.6f + drop, cz = 0f, roll = 0f;
        long off = ChopTimeline.STRIKES[0];
        boolean on = true;
        if (t >= off) {
            // The first chop takes it off: up, over the near end of the board, and down out of sight.
            float sec = (t - off) / 1000f;
            cx = nearX * 15f * sec;
            cy += 17f * sec - 34f * sec * sec;
            cz = 4f * sec;
            roll = -nearX * 5.5f * sec;
            on = cy > -BH - 14f;
        }
        if (on) crown(cx, cy, cz, roll);
    }

    private static void crown(float cx, float cy, float cz, float roll) {
        float cr = (float) Math.cos(roll), sr = (float) Math.sin(roll);
        float e = H + 0.45f;
        // {x, y, z, hx, hy, hz}: the band's four sides, then eight points.
        float[][] parts = {
                {0f, 0f, e, e + 0.25f, 0.55f, 0.27f}, {0f, 0f, -e, e + 0.25f, 0.55f, 0.27f},
                {e, 0f, 0f, 0.27f, 0.55f, e - 0.25f}, {-e, 0f, 0f, 0.27f, 0.55f, e - 0.25f},
                {e, 1.15f, e, 0.32f, 0.62f, 0.32f}, {-e, 1.15f, e, 0.32f, 0.62f, 0.32f},
                {e, 1.15f, -e, 0.32f, 0.62f, 0.32f}, {-e, 1.15f, -e, 0.32f, 0.62f, 0.32f},
                {0f, 1.35f, e, 0.32f, 0.82f, 0.32f}, {0f, 1.35f, -e, 0.32f, 0.82f, 0.32f},
                {e, 1.35f, 0f, 0.32f, 0.82f, 0.32f}, {-e, 1.35f, 0f, 0.32f, 0.82f, 0.32f}};
        for (float[] p : parts) {
            float x = cx + p[0] * cr - p[1] * sr, y = cy + p[0] * sr + p[1] * cr;
            tile(ChopArt.GOLD, x, y, cz + p[2], 0f, 0f, roll, p[3], p[4], p[5], 0xFFFFFF, 0f);
        }
        // Its stones: a ruby at the front, sapphires at the sides.
        float[][] gems = {{0f, 0f, e + 0.35f}, {e + 0.35f, 0f, 0f}, {-e - 0.35f, 0f, 0f}};
        for (int i = 0; i < gems.length; i++) {
            float x = cx + gems[i][0] * cr, y = cy + gems[i][0] * sr;
            // Steel tinted: the gold tile would turn a sapphire green.
            tile(ChopArt.STEEL, x, y, cz + gems[i][2], 0f, 0f, roll, 0.3f, 0.3f, 0.12f, i == 0 ? 0xFF3A5A : 0x4AA8FF, 0f);
        }
        // Christmas: a sprig of holly tucked into the band beside the ruby - two leaves and three berries.
        if (com.butcher.Seasonal.christmas()) {
            float[][] holly = {{-1.2f, 0.75f, 0x2E7A2E}, {-2.0f, 0.55f, 0x1F5A22}, {-1.55f, 1.05f, 0xD8262E},
                    {-1.0f, 1.25f, 0xD8262E}, {-1.9f, 1.15f, 0xB01820}};
            for (float[] q : holly) {
                float x = cx + q[0] * cr - q[1] * sr, y = cy + q[0] * sr + q[1] * cr;
                boolean berry = (int) q[2] != 0x2E7A2E && (int) q[2] != 0x1F5A22;
                if (berry) tile(ChopArt.STEEL, x, y, cz + e + 0.4f, 0f, 0f, roll, 0.24f, 0.24f, 0.24f, (int) q[2], 0f);
                else tile(ChopArt.LEAF, x, y, cz + e + 0.4f, 0f, 0f, roll + 0.5f, 0.5f, 0.26f, 0.1f, (int) q[2], 0f);
            }
        }
    }
}
