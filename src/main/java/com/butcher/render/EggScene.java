package com.butcher.render;

import com.butcher.anim.EggTimeline;
import com.butcher.anim.EggTimeline.Ending;
import com.butcher.render.art.EggArt;

import java.awt.image.BufferedImage;
import java.util.Random;
import java.util.function.Function;

import static com.butcher.anim.EggTimeline.ease;

/**
 * Draws "The Egg" - the Ender Dragon's cutscene - one routine for the game and the preview: the game's own dragon egg
 * on a bedrock block over the dimmed game. See {@link EggTimeline} for what happens and the user's rule for it (one
 * object, one hit, then the text).
 *
 * The egg is vanilla's model (models/block/dragon_egg.json, six boxes that run through one another), so everything
 * solid goes into one depth buffer ({@link ModelRaster}): the pedestal, the egg, its shell in pieces, a head drop. The
 * cracks and the dye's pearl are 16 x 16 overlays on the egg's own UVs ({@link EggArt}), so they sit on the texels and
 * break apart with the shell. When it bursts, the shell is the same boxes cut into about a hundred pieces, each showing
 * the texels it showed on the egg.
 *
 * Effects are pixel squares and there are few of them: a glow behind the egg in the cracks' light, the dragon's own
 * colour drifting into it as the game's dragon egg does, a little dust on each knock, rays behind a pet or the dye.
 */
public final class EggScene {
    private EggScene() {}

    public static final String KEY_SCENE = "egg_scene_raster";

    private static final int S_EGG = 0, S_BEDROCK = 1, S_CRACK = 2, S_PEARL = 5, S_DROP = 8, S_OBSIDIAN = 9, S_CRYSTAL = 10,
            S_BLOCK_PEARL = 11, S_RIBBON = 12, S_BOW = 15;
    /** The texel grid a slot's rects are given on, whatever size a resource pack's texture is. */
    private static final int[] GRID_W = {16, 16, 16, 16, 16, 16, 16, 16, 64, 16, 128, 16, 16, 16, 16, 16},
            GRID_H = {16, 16, 16, 16, 16, 16, 16, 16, 64, 16, 64, 16, 16, 16, 16, 16};
    static final ModelRaster SCENE = new ModelRaster();

    static {
        SCENE.budget = 450_000;
    }

    /** Image pixels a GUI pixel for the models (the screen sets it from the GUI scale). */
    public static float rasterScale = 2f;
    /** The layer behind the models and how to put it down; null in the preview. */
    public static CrystalVeins.Fill under;
    public static Runnable flushUnder;
    /** Puts the front pixel layer down before the words; null in the preview. */
    public static Runnable flushFront;
    /** "your 3rd" after the odds, set by the screen each frame; null for a test. */
    public static String nthNote;

    private static final String[] GAME_TEX = {"textures/block/dragon_egg.png", "textures/block/bedrock.png",
            "textures/block/obsidian.png", "textures/entity/end_crystal/end_crystal.png"};
    private static final int[] GAME_SLOT = {S_EGG, S_BEDROCK, S_OBSIDIAN, S_CRYSTAL};
    private static boolean dropHead;

    /** The game's own textures, as pixels - through the resource manager in game (a pack's are used), never bundled. */
    public static void loadTextures(Function<String, BufferedImage> read) {
        for (int i = 0; i < GAME_TEX.length; i++) {
            BufferedImage img = read.apply(GAME_TEX[i]);
            if (img != null) SCENE.texture(GAME_SLOT[i], img);
        }
    }

    /** A head drop's skin (64 x 64), so the head stands in the scene's own depth; null for an item the canvas draws. */
    public static void dropSkin(BufferedImage img) {
        dropHead = img != null;
        if (img != null) SCENE.texture(S_DROP, img);
    }

    // ================================================================== the world (units: the egg model's texels)

    /** Vanilla's dragon egg: {x0, y0, z0, x1, y1, z1} each, 0..16. */
    private static final int[][] ELEMENTS = {
            {6, 15, 6, 10, 16, 10}, {5, 14, 5, 11, 15, 11}, {4, 13, 4, 12, 14, 12},
            {3, 0, 3, 13, 13, 13}, {2, 1, 2, 14, 11, 14}, {1, 3, 1, 15, 8, 15}};
    /** The parts of each ring of shell the eye can see: {x0, x1, y0, y1} - the ring's span and its uncovered height. */
    private static final int[][] BANDS = {
            {6, 10, 15, 16}, {5, 11, 14, 15}, {4, 12, 13, 14}, {3, 13, 11, 13}, {3, 13, 0, 1},
            {2, 14, 8, 11}, {2, 14, 1, 3}, {1, 15, 3, 8}};
    /** Where the drop stands: the egg's middle. */
    static final float DROP_Y = 9f;
    private static final float GRAVITY = 150f;
    private static final int[] FULL = {0, 0, 16, 16};
    private static final int[][] FULL6 = {FULL, FULL, FULL, FULL, FULL, FULL};

    // ================================================================== the frame

    public static void draw(ChopScene.Canvas c, CrystalVeins.Fill layer, EggTimeline tl, long t, int w, int h) {
        float master = tl.master(t);
        c.fill(0, 0, w, h, ChopScene.alpha(tl.dim(t) * ChopScene.dimScale) | 0x06040A);
        if (master <= 0.01f) return;
        Snow.screen(c::fill, w, h, Snow.unitFor(h), t, master);
        ChopScene.sceneAlpha = master;
        ChopScene.lightCount = 0;
        ChopScene.gild = null;
        ChopScene.glintHook = null;
        ChopScene.insideOut = false;
        ChopScene.yShift = 0f;
        camera(tl, t, w, h);
        long pt = tl.phys(t);
        float g = SeraphScene.unitFor(h);
        int light = tl.lightRgb(t);
        float strength = tl.lightStrength(t);

        // ---- behind the models
        CrystalVeins.Fill back = under != null ? under : c::fill;
        behind(back, tl, t, pt, light, strength, g, h);
        if (flushUnder != null) flushUnder.run();

        // ---- the models, into one depth buffer
        if (SCENE.begin(0f, 0f, w, h, rasterScale)) {
            float cracked = tl.cracks(t);
            float pearl = tl.pearl(t);
            int shift = (int) (t / 170);
            pearlShift = shift;
            java.util.Arrays.fill(PEARL_ROWS, null);
            float world = tl.pearlWorld(t);
            for (int f = 0; f < 3; f++) {
                SCENE.texture(S_CRACK + f, EggArt.cracks(cracked, tl.seed(), f, light, strength), 16, 16);
                SCENE.texture(S_PEARL + f, EggArt.pearl(pearl, f, shift), 16, 16);
            }
            ribbon(tl, t);
            spikes(t, pt, w, h, Math.max(0f, Math.min(1f, (world - 0.3f) / 0.7f)));
            pedestal(tl, t, light, strength, Math.min(1f, world / 0.35f));
            // The dye's hit freezes the egg as it is struck; any other burst takes it as the hit left it.
            // A bust's egg settles after the last knock (held at the hit it hung in the air, tipped, to the end).
            float[] jolt = jolt(tl, !tl.drop().win() ? t
                    : tl.ending() == Ending.DYE && t >= EggTimeline.HIT ? EggTimeline.HIT : Math.min(t, tl.burst()));
            if (tl.whole(t)) egg(tl, t, jolt, light, strength, pearl > 0f);
            else if (tl.shatters()) shell(tl, pt, jolt, pearl > 0f);
            if (ribbonGone >= 0f) bow(tl, t, pt, jolt);
            if (dropHead) head(tl, t, h);
            SCENE.object = 0;
            SCENE.faceAlpha = 255;
            SCENE.inkObjects(Math.max(1, Math.round(Math.max(1.5f, ChopScene.size / 2.5f) * SCENE.scale)));
            SCENE.fade(master);
            c.image(KEY_SCENE, SCENE.px, SCENE.w, SCENE.h, SCENE.x, SCENE.y, SCENE.w / SCENE.scale, SCENE.h / SCENE.scale);
        }

        // ---- in front: the little there is
        dust(layer, tl, t, light, g);
        if (flushFront != null) flushFront.run();

        // ---- the words, over everything
        bars(c, tl, t, w, h);
        nametag(c, tl, t, h);
        if (tl.drop().win()) drop(c, tl, t, h);
        ChopScene.sceneAlpha = 1f;
    }

    // ================================================================== camera

    /** GUI pixels a world unit: the egg and its block (32 units) about two thirds of the screen high at the hit. */
    static float baseSize(int h) {
        return h * 0.6f / 34f;
    }

    static void camera(EggTimeline tl, long t, int w, int h) {
        double yaw = Math.toRadians(30f + 3f * (float) Math.sin(t / 2100.0));
        double pitch = Math.toRadians(-16f);
        ChopScene.cy = (float) Math.cos(yaw);
        ChopScene.sy = (float) Math.sin(yaw);
        ChopScene.cp = (float) Math.cos(pitch);
        ChopScene.sp = (float) Math.sin(pitch);
        float bk = Math.min(1f, t / (float) EggTimeline.HIT);
        float push = 1f + 0.10f * bk * bk + 0.012f * EggTimeline.knock(t);
        ChopScene.size = baseSize(h) * (0.85f + 0.15f * EggTimeline.appear(t)) * push;
        ChopScene.fx = 0f;
        // The dye's egg lifts off its block: the camera goes most of the way up with it.
        ChopScene.fy = 3f + 0.7f * tl.lift(t);
        ChopScene.fz = 0f;
        ChopScene.sx0 = w / 2f;
        ChopScene.sy0 = h * 0.6f;
        if (!ChopScene.calm) {
            // The hold: a tremor that grows until the hit; the hit: a jolt down, then a short shake.
            float hold = EggTimeline.hold(t);
            if (hold > 0f) {
                float amp = h * 0.004f * hold * ChopScene.shakeK;
                ChopScene.sx0 += amp * (float) Math.sin(t * 0.83);
                ChopScene.sy0 += amp * (float) Math.cos(t * 1.27);
            }
            long land = t - EggTimeline.HIT;
            if (land >= 0 && land < 320) {
                float amp = h * 0.014f * (1f - land / 320f) * ChopScene.shakeK;
                ChopScene.sy0 += amp * (land < 60 ? 1f : (float) Math.cos(land * 0.11));
                ChopScene.sx0 += amp * 0.6f * (float) Math.sin(land * 0.17);
            }
        }
        if (!tl.drop().win()) return;
        // A win: the focus eases onto the drop, the whole block of words in the middle; closer for a pet or the dye.
        boolean big = tl.slow() > 0;
        float k = ease((t - tl.burst()) / (big ? 800f : 480f));
        if (k <= 0f) return;
        float ts = Math.min(1.35f, h / 300f);
        ChopScene.size *= 1f + (big ? 0.2f : 0.06f) * k;
        ChopScene.fy += (dropY(tl, t) - ChopScene.fy) * k;
        ChopScene.sy0 += (h / 2f - 22f * ts - ChopScene.sy0) * k;
    }

    // ================================================================== the models

    /** The egg's tilt and hop: {about z, about x, up}. A knock tips it and lifts it; in the hold it trembles. */
    static float[] jolt(EggTimeline tl, long t) {
        float k = EggTimeline.knock(t);
        float hold = EggTimeline.hold(t);
        float az = tl.knockSide(t) * 0.075f * k + 0.022f * hold * (float) Math.sin(t * 0.11);
        float ax = 0.03f * k + 0.016f * hold * (float) Math.cos(t * 0.13);
        return new float[]{az, ax, 0.9f * k};
    }

    private static float[] joltMatrix(float[] jolt) {
        return SeraphScene.mul(SeraphScene.rz(jolt[0]), SeraphScene.rx(jolt[1]));
    }

    /** Where the drop stands: the egg's middle - higher for the dye, whose egg has lifted off its block. */
    static float dropY(EggTimeline tl, long t) {
        return DROP_Y + tl.lift(t);
    }

    // ---- the dye's pearl on whole blocks (its block, the spikes): an overlay coming down each one from its top

    private static final int[][] PEARL_ROWS = new int[18][];
    private static int pearlShift;
    private static float blockPearl;

    /** The next boxes wear the pearl {@code k} 0..1 of the way down (0: none). */
    private static void pearlOn(float k) {
        blockPearl = k;
        if (k <= 0f) return;
        int rows = Math.max(1, Math.min(17, Math.round(k * 17f)));
        if (PEARL_ROWS[rows] == null) PEARL_ROWS[rows] = EggArt.pearlBlock(rows, pearlShift);
        SCENE.texture(S_BLOCK_PEARL, PEARL_ROWS[rows], 16, 16);
    }

    static void pedestal(EggTimeline tl, long t, int light, float strength, float pearl) {
        float fall = tl.blockFall(t);
        if (fall >= 1f) return;
        SCENE.object = 1;
        SCENE.faceAlpha = Math.round(255 * (1f - fall));
        // The light out of the cracks falls on the block's top.
        int add = Math.round(255 * 0.22f * strength) << 24 | light;
        pearlOn(pearl);
        box(0f, -8f - 60f * fall, 0f, SeraphScene.rx(0), 8f, 8f, 8f, S_BEDROCK, FULL6, 1f, new int[]{0, 0, add, 0, 0, 0}, -1, false, false, true);
        pearlOn(0f);
        SCENE.faceAlpha = 255;
    }

    // ---- the sides: the dragon fight's own obsidian spikes with their End Crystals (the user, 2026-11-13: the screen
    // felt empty). Scenery only - set back, darker than the egg, the same on every run, and nothing ever happens to it.

    /** A spike's blocks are well under the egg's block: orthographic, so smaller is all that says "further off". */
    private static final float SPIKE = 5f;
    private static final float SPIKE_BACK = 22f, SPIKE_LIT = 0.66f;
    /** Where each spike's top stands on screen: how far out from the middle (a share of the width) and how far down. */
    private static final float SPIKE_OUT = 0.37f;
    private static final float[] SPIKE_DOWN = {0.47f, 0.6f};

    /** {@code pearl}: the dye's pearl reaching them, 0..1 - the crystal first, then down the spike block by block. */
    static void spikes(long t, long pt, int w, int h, float pearl) {
        float rise = (1f - ease((t - 60) / 420f)) * 60f;
        if (rise >= 59f) return;
        float s45 = (float) Math.sin(Math.PI / 4);
        for (int side = 0; side < 2; side++) {
            // Pinned to the screen, not the world: wherever the camera goes for the showcase, the spikes stay at the
            // sides and their crystals in the shot (they went off the top when it closed in on a pet).
            float rx = ((side == 0 ? -1f : 1f) * SPIKE_OUT * w + w / 2f - ChopScene.sx0) / ChopScene.size;
            float x = ChopScene.fx + (rx + SPIKE_BACK * ChopScene.sy) / ChopScene.cy, z = ChopScene.fz - SPIKE_BACK;
            float rz = -(x - ChopScene.fx) * ChopScene.sy + (z - ChopScene.fz) * ChopScene.cy;
            float top = ChopScene.fy + ((ChopScene.sy0 - SPIKE_DOWN[side] * h) / ChopScene.size - rz * ChopScene.sp) / ChopScene.cp - rise;
            SCENE.object = 5 + side;
            for (int row = 0; row < 5; row++) {
                pearlOn(Math.max(0f, Math.min(1f, pearl * 6f - 1f - row)));
                box(x, top - SPIKE - row * SPIKE * 2f, z, SeraphScene.rx(0), SPIKE, SPIKE, SPIKE, S_OBSIDIAN, FULL6, SPIKE_LIT, null, -1, false, false, true);
            }
            pearlOn(Math.max(0f, Math.min(1f, pearl * 6f - 0.5f)));
            // The crystal on its plinth: vanilla's three cubes, each turned 60 degrees about (1, 0, 1) and spinning.
            float k = SPIKE / 8f;
            box(x, top + 2.5f * k, z, SeraphScene.rx(0), 7.5f * k, 2.5f * k, 7.5f * k, S_CRYSTAL, SeraphScene.CRYSTAL_BASE_UV, SPIKE_LIT, null, -1, false, false, true);
            pearlOn(0f);
            float age = pt / 50f + side * 17f;
            double spin = Math.toRadians(age * 3f);
            float[] diag = SeraphScene.axisAngle(s45, 0, s45, Math.toRadians(60));
            float[] outer = SeraphScene.mul(SeraphScene.ry(spin), diag);
            float[] inner = SeraphScene.mul(outer, SeraphScene.mul(diag, SeraphScene.ry(spin)));
            float[] cube = SeraphScene.mul(inner, SeraphScene.mul(diag, SeraphScene.ry(spin)));
            float cy = top + (5f + 11f + 2.5f * (float) Math.sin(age * 0.2f)) * k;
            // No outline: the glass is cutout lines.
            SCENE.object = ModelRaster.INKLESS + 1 + side;
            // The crystal takes the pearl as light: its glass is lines, with nothing for an overlay to sit on.
            float crystalPearl = Math.min(1f, pearl * 4f);
            int glow = Math.round(255 * 0.06f) << 24 | 0xE6B8FF;
            if (crystalPearl > 0f) glow = Math.round(255 * (0.06f + 0.5f * crystalPearl)) << 24 | 0xFFD8F0;
            int[] adds = {glow, glow, glow, glow, glow, glow};
            int[] glassAdds = crystalPearl > 0f ? adds : null;
            box(x, cy, z, SeraphScene.toWorld(cube), 6f * 0.765625f * k, 6f * 0.765625f * k, 6f * 0.765625f * k, S_CRYSTAL,
                    SeraphScene.CORE_CUBE_UV, SPIKE_LIT + 0.1f, adds, -1, false, false, true);
            box(x, cy, z, SeraphScene.toWorld(inner), 6f * 0.875f * k, 6f * 0.875f * k, 6f * 0.875f * k, S_CRYSTAL,
                    SeraphScene.CRYSTAL_UV, SPIKE_LIT + 0.1f, glassAdds, -1, false, false, false);
            box(x, cy, z, SeraphScene.toWorld(outer), 6f * k, 6f * k, 6f * k, S_CRYSTAL,
                    SeraphScene.CRYSTAL_UV, SPIKE_LIT + 0.1f, glassAdds, -1, false, false, false);
        }
    }

    /**
     * The whole egg: vanilla's six boxes, tipped by the knock, the cracks (and the pearl) on them. The dye's lifts off its
     * block, turns about its upright, brightens, and at the last draws in on itself.
     */
    static void egg(EggTimeline tl, long t, float[] jolt, int light, float strength, boolean pearl) {
        SCENE.object = 2;
        float charge = tl.charge(t);
        float[] r = SeraphScene.mul(SeraphScene.ry(tl.spin(t)), joltMatrix(jolt));
        // The whole shell answers a knock with a breath of the light; the dye's, winding up, goes towards white.
        int add = Math.round(255 * 0.10f * strength) << 24 | light;
        if (charge > 0f) add = Math.round(255 * (0.10f + 0.5f * charge * charge)) << 24 | EggTimeline.mix(light, 0xFFFFFF, charge);
        int[] adds = {add, add, add, add, add, add};
        eggScale = tl.eggScale(t);
        for (int[] e : ELEMENTS) element(e[0], e[1], e[2], e[3], e[4], e[5], r, 0f, jolt[2] + tl.lift(t), 0f, null, adds, -1, pearl);
        eggScale = 1f;
    }

    // ------------------------------------------------------------------ Christmas: the egg wrapped as a gift

    /** How much of the ribbon has come off (0..1); below 0 there is none (out of season). */
    private static float ribbonGone = -1f;
    private static int ribbonRows = -1;
    /** The Dye's ribbon coming undone: the bow lifts away and the band slides up off the egg, before the pearl climbs. */
    private static final long UNTIE_FROM = EggTimeline.HIT + 120, UNTIE_MS = 1100;

    /** The ribbon's overlays for this frame: whole, or the Dye's coming undone. */
    private static void ribbon(EggTimeline tl, long t) {
        if (!com.butcher.Seasonal.christmas()) {
            ribbonGone = -1f;
            return;
        }
        ribbonGone = tl.ending() == Ending.DYE ? ease((t - UNTIE_FROM) / (float) UNTIE_MS) : 0f;
        int rows = Math.round(ribbonGone * 16f);
        if (rows == ribbonRows && SCENE.has(S_BOW)) return;
        ribbonRows = rows;
        for (int f = 0; f < 3; f++) SCENE.texture(S_RIBBON + f, EggArt.ribbon(f, ribbonGone), 16, 16);
        SCENE.texture(S_BOW, EggArt.bow(), 16, 16);
    }

    /**
     * The bow on the egg's cap: two loops leaning out and the knot. It rides the egg's knocks; a burst throws it up and
     * away with the shell; the Dye's lifts off, turning, its loops slipping loose, and is gone before the egg rises.
     */
    private static void bow(EggTimeline tl, long t, long pt, float[] jolt) {
        float[] r = joltMatrix(jolt);
        float ox = 0f, oy = jolt[2], oz = 0f, loops = 1f;
        int alpha = 255;
        if (tl.shatters() && !tl.whole(t)) {
            // Thrown up with the shell, turning, gone with it.
            float sec = Math.max(0f, (pt - EggTimeline.HIT) / 1000f);
            float fade = 1f - ease((sec - 0.45f) / 0.4f);
            if (fade <= 0.01f) return;
            alpha = Math.round(255 * fade);
            ox = 7f * sec;
            oy = jolt[2] + 46f * sec - GRAVITY * sec * sec / 2f;
            oz = 5f * sec;
            r = SeraphScene.mul(SeraphScene.axisAngle(0.3f, 1f, 0.5f, 9f * sec), r);
            SCENE.object = 3;
        } else if (ribbonGone > 0f) {
            // Coming undone: up off the cap, turning, the loops slipping smaller, fading.
            if (ribbonGone >= 0.98f) return;
            oy = jolt[2] + 12f * ribbonGone * ribbonGone;
            r = SeraphScene.mul(SeraphScene.ry(5f * ribbonGone), r);
            loops = 1f - ease(ribbonGone * 1.4f);
            alpha = Math.round(255 * (1f - ease((ribbonGone - 0.55f) / 0.4f)));
            SCENE.object = 3;
        } else {
            SCENE.object = 2;
        }
        SCENE.faceAlpha = alpha;
        float[] knot = SeraphScene.apply(r, 0f, 16.9f, 0f);
        box(knot[0] + ox, knot[1] + oy, knot[2] + oz, r, 0.9f, 0.9f, 0.9f, S_BOW, FULL6, 1f, null, -1, false, false, true);
        if (loops > 0.05f) {
            for (int side = -1; side <= 1; side += 2) {
                float[] c = SeraphScene.apply(r, side * 2.2f * loops, 16.9f + 0.7f * loops, 0f);
                float[] m = SeraphScene.mul(r, SeraphScene.rz(side * 0.45f));
                box(c[0] + ox, c[1] + oy, c[2] + oz, m, 1.9f * loops, 1.15f * loops, 0.55f, S_BOW, FULL6, 1f, null, -1, false, false, true);
            }
        }
        SCENE.faceAlpha = 255;
    }

    /** The whole egg's size about its middle (the dye's draws in); 1 for anything else. */
    private static float eggScale = 1f;

    /**
     * The shell in pieces. Each piece is a slab of the egg a texel thick, cut from one of its rings, showing the texels
     * it showed on the egg; it flies out from where it sat, turning, and falls away. {x0, y0, z0, x1, y1, z1, the face
     * that was the outside, vx, vy, vz, spin axis x y z, spin rate}.
     */
    private static float[][] pieces;
    private static long piecesSeed = Long.MIN_VALUE;

    private static float[][] pieces(long seed) {
        if (pieces != null && piecesSeed == seed) return pieces;
        Random r = new Random(seed * 53 + 11);
        java.util.List<float[]> out = new java.util.ArrayList<>();
        for (int[] b : BANDS) {
            int x0 = b[0], x1 = b[1], y0 = b[2], y1 = b[3];
            // Two rows where the ring is tall, pieces three or four texels long.
            int[] rows = y1 - y0 >= 4 ? new int[]{y0, y0 + (y1 - y0 + 1) / 2, y1} : new int[]{y0, y1};
            for (int row = 0; row + 1 < rows.length; row++) {
                for (int side = 0; side < 4; side++) {
                    // The sides across Z take the ring's whole length; the sides across X fit between them.
                    int from = side < 2 ? x0 : x0 + 1, to = side < 2 ? x1 : x1 - 1;
                    for (int a = from; a < to; ) {
                        int len = Math.min(to - a, 3 + r.nextInt(2));
                        if (to - a - len == 1) len++;
                        float[] p = switch (side) {
                            case 0 -> new float[]{a, rows[row], x1 - 1, a + len, rows[row + 1], x1, 4};
                            case 1 -> new float[]{a, rows[row], x0, a + len, rows[row + 1], x0 + 1, 5};
                            case 2 -> new float[]{x1 - 1, rows[row], a, x1, rows[row + 1], a + len, 0};
                            default -> new float[]{x0, rows[row], a, x0 + 1, rows[row + 1], a + len, 1};
                        };
                        out.add(thrown(p, r));
                        a += len;
                    }
                }
            }
        }
        // The cap.
        out.add(thrown(new float[]{6, 15, 6, 10, 16, 10, 2}, r));
        pieces = out.toArray(new float[0][]);
        piecesSeed = seed;
        return pieces;
    }

    /** A piece with its throw: out from the egg's middle and up, turning about an axis of its own. */
    private static float[] thrown(float[] p, Random r) {
        float cx = (p[0] + p[3]) / 2f - 8f, cy = (p[1] + p[4]) / 2f, cz = (p[2] + p[5]) / 2f - 8f;
        float dx = cx, dy = (cy - 7f) * 0.7f, dz = cz;
        float len = Math.max(0.01f, (float) Math.sqrt(dx * dx + dy * dy + dz * dz));
        float speed = 26f + 30f * r.nextFloat();
        float ax = r.nextFloat() - 0.5f, ay = r.nextFloat() - 0.5f, az = r.nextFloat() - 0.5f;
        float al = Math.max(0.01f, (float) Math.sqrt(ax * ax + ay * ay + az * az));
        return new float[]{p[0], p[1], p[2], p[3], p[4], p[5], p[6],
                dx / len * speed, dy / len * speed + 22f + 30f * r.nextFloat(), dz / len * speed,
                ax / al, ay / al, az / al, (4f + 7f * r.nextFloat()) * (r.nextBoolean() ? 1f : -1f)};
    }

    static void shell(EggTimeline tl, long pt, float[] jolt, boolean pearl) {
        float sec = Math.max(0f, (pt - EggTimeline.HIT) / 1000f);
        // Gone under a second of their own time after the burst, before they can scatter over the whole screen.
        float fade = 1f - ease((sec - 0.45f) / 0.4f);
        if (fade <= 0.01f) return;
        SCENE.object = 3;
        SCENE.faceAlpha = Math.round(255 * fade);
        eggScale = 1f;
        float[] r0 = joltMatrix(jolt);
        for (float[] p : pieces(tl.seed())) {
            float[] spin = SeraphScene.axisAngle(p[10], p[11], p[12], p[13] * sec);
            float ox = p[7] * sec, oy = jolt[2] + p[8] * sec - GRAVITY * sec * sec / 2f, oz = p[9] * sec;
            element((int) p[0], (int) p[1], (int) p[2], (int) p[3], (int) p[4], (int) p[5], r0, ox, oy, oz, spin, null, (int) p[6], pearl);
        }
        SCENE.faceAlpha = 255;
    }

    /**
     * One box of the egg model, in model texels: turned by {@code r} about the egg's foot, moved by (ox, oy, oz), and -
     * a piece of shell - turned by {@code spin} about its own middle. Its faces take the texels the model gives them,
     * with the cracks and the pearl over them. {@code outer}: the one face that was the egg's outside, the rest the
     * shell's darker inside (-1: all outside).
     */
    private static void element(int x0, int y0, int z0, int x1, int y1, int z1, float[] r, float ox, float oy, float oz,
                                float[] spin, int[] adds, int outer, boolean pearl) {
        float hx = (x1 - x0) / 2f * eggScale, hy = (y1 - y0) / 2f * eggScale, hz = (z1 - z0) / 2f * eggScale;
        float[] c = SeraphScene.apply(r, (x0 + x1) / 2f - 8f, (y0 + y1) / 2f, (z0 + z1) / 2f - 8f);
        // About where the drop will stand, so the egg draws in onto the very spot the dye appears.
        if (eggScale != 1f) c = new float[]{c[0] * eggScale, DROP_Y + (c[1] - DROP_Y) * eggScale, c[2] * eggScale};
        float[] m = spin == null ? r : SeraphScene.mul(spin, r);
        int[] side = {0, 16 - y1, 0, y1 - y0};
        int[][] rects = {
                {16 - z1, side[1], z1 - z0, side[3]}, {z0, side[1], z1 - z0, side[3]},
                {x0, z0, x1 - x0, z1 - z0}, {x0, z0, x1 - x0, z1 - z0},
                {x0, side[1], x1 - x0, side[3]}, {16 - x1, side[1], x1 - x0, side[3]}};
        box(c[0] + ox, c[1] + oy, c[2] + oz, m, hx, hy, hz, S_EGG, rects, 1f, adds, outer, true, pearl, true);
    }

    /** Minecraft's own face shading for a block, for any way a face may be turned: top 1, across Z 0.8, across X 0.6, bottom 0.5. */
    private static float blockShade(float nx, float ny, float nz) {
        return nx * nx * 0.6f + nz * nz * 0.8f + ny * ny * (ny > 0f ? 1f : 0.5f);
    }

    /**
     * A box with its own axes (the columns of {@code m}); the faces {+X, -X, +Y, -Y, +Z, -Z} each a texel rect of
     * {@code slot}, laid out as SeraphScene.box lays them. {@code adds}: light added per face (alpha byte how much).
     * {@code cracks}: the egg's overlays go over each face on the same texels. {@code cull} false draws the faces
     * turned away too (the End Crystal's glass, cutout, as vanilla draws it).
     */
    private static void box(float cx, float cy, float cz, float[] m, float hx, float hy, float hz, int slot, int[][] rects,
                            float lit, int[] adds, int outer, boolean cracks, boolean pearl, boolean cull) {
        float[][] axes = {SeraphScene.col(m, 0), SeraphScene.col(m, 1), SeraphScene.col(m, 2)};
        float[] half = {hx, hy, hz};
        float gw = GRID_W[slot], gh = GRID_H[slot];
        for (int axis = 0; axis < 3; axis++) {
            for (int sign = 1; sign >= -1; sign -= 2) {
                int fi = axis * 2 + (sign > 0 ? 0 : 1);
                if (rects[fi] == null) continue;
                float[] n = axes[axis];
                float nx = n[0] * sign, ny = n[1] * sign, nz = n[2] * sign;
                float facing = -ny * ChopScene.sp + (-nx * ChopScene.sy + nz * ChopScene.cy) * ChopScene.cp;
                if (cull && facing <= 0.01f) continue;
                int ua = axis == 1 ? 0 : (axis == 0 ? 2 : 0), va = axis == 1 ? 2 : 1;
                float[] u = axes[ua], v = axes[va];
                float uh = half[ua], vh = half[va];
                float us = (axis == 0 && sign > 0) || (axis == 2 && sign < 0) ? -1f : 1f;
                float vs = axis == 1 ? 1f : -1f;
                float fx0 = cx + nx * half[axis], fy0 = cy + ny * half[axis], fz0 = cz + nz * half[axis];
                float px = fx0 - u[0] * uh * us - v[0] * vh * vs, py = fy0 - u[1] * uh * us - v[1] * vh * vs,
                        pz = fz0 - u[2] * uh * us - v[2] * vh * vs;
                float ux = u[0] * 2 * uh * us, uy = u[1] * 2 * uh * us, uz = u[2] * 2 * uh * us;
                float vx = v[0] * 2 * vh * vs, vy = v[1] * 2 * vh * vs, vz = v[2] * 2 * vh * vs;
                float shade = lit * blockShade(nx, ny, nz) * (outer >= 0 && fi != outer ? 0.5f : 1f);
                int ch = SeraphScene.channel(shade);
                int tint = ch << 16 | ch << 8 | ch;
                int[] rect = rects[fi];
                face(px, py, pz, ux, uy, uz, vx, vy, vz, slot, rect, gw, gh, tint, adds == null ? 0 : adds[fi], false);
                // Pearl is bright whatever it lies on: the spikes are kept dark, their pearl is not.
                if (blockPearl > 0f) {
                    int pc = SeraphScene.channel(Math.max(0.82f, blockShade(nx, ny, nz)) * (0.86f + 0.14f * blockShade(nx, ny, nz)));
                    face(px, py, pz, ux, uy, uz, vx, vy, vz, S_BLOCK_PEARL, FULL, 16f, 16f, pc << 16 | pc << 8 | pc, 0, true);
                }
                if (!cracks || outer >= 0 && fi != outer) continue;
                int family = axis == 0 ? 0 : axis == 2 ? 1 : 2;
                // The pearl under the cracks: the light still shows through a shell turned to pearl.
                if (pearl) face(px, py, pz, ux, uy, uz, vx, vy, vz, S_PEARL + family, rect, 16f, 16f, tint, 0, true);
                face(px, py, pz, ux, uy, uz, vx, vy, vz, S_CRACK + family, rect, 16f, 16f, 0xFFFFFF, 0, true);
                if (ribbonGone >= 0f && ribbonGone < 1f) face(px, py, pz, ux, uy, uz, vx, vy, vz, S_RIBBON + family, rect, 16f, 16f, tint, 0, true);
            }
        }
    }

    private static void face(float ox, float oy, float oz, float ux, float uy, float uz, float vx, float vy, float vz,
                             int slot, int[] rect, float gw, float gh, int tint, int add, boolean overlay) {
        if (!SCENE.has(slot)) return;
        ChopScene.project(ox, oy, oz);
        float px = ChopScene.P[0], py = ChopScene.P[1];
        float d0 = ChopScene.depth(ox, oy, oz);
        ChopScene.project(ox + ux, oy + uy, oz + uz);
        float qx = ChopScene.P[0] - px, qy = ChopScene.P[1] - py;
        float du = ChopScene.depth(ox + ux, oy + uy, oz + uz) - d0;
        ChopScene.project(ox + vx, oy + vy, oz + vz);
        float rx = ChopScene.P[0] - px, ry = ChopScene.P[1] - py;
        float dv = ChopScene.depth(ox + vx, oy + vy, oz + vz) - d0;
        SCENE.face(px, py, qx, qy, rx, ry, d0, du, dv, Float.NaN, 0f, 0f,
                rect[0] / gw, rect[1] / gh, (rect[0] + rect[2]) / gw, (rect[1] + rect[3]) / gh, slot, 1f, tint, add, overlay);
    }

    /** A head drop (a pet, the dye), standing in the scene so the shell's pieces pass in front of it and behind. */
    static void head(EggTimeline tl, long t, int h) {
        float pop = tl.dropPop(t);
        if (pop <= 0f) return;
        float half = dropPx(tl, h) * pop / (2.2f * ChopScene.size);
        float show = ease((t - tl.arrive()) / 600f);
        float y = dropY(tl, t) + (float) Math.sin(t / 520.0) * 0.5f * show;
        float[] m = SeraphScene.ry(Math.toRadians(-(30f + 9f * (float) Math.sin(t / 700.0))));
        SCENE.object = 4;
        int glow = Math.round(255 * 0.5f * tl.flash(t)) << 24 | tl.drop().lands.rgb;
        int[] adds = {glow, glow, glow, glow, glow, glow};
        box(0f, y, 0f, m, half, half, half, S_DROP, SeraphScene.SKULL, 1f, adds, -1, false, false, true);
        float hat = half * 1.09f;
        box(0f, y, 0f, m, hat, hat, hat, S_DROP, SeraphScene.SKULL_HAT, 1f, adds, -1, false, false, true);
    }

    /** How big the drop is shown, GUI px: bigger for a pet and the dye. */
    static float dropPx(EggTimeline tl, int h) {
        return h * switch (tl.ending()) {
            case PET -> tl.drop() == EggTimeline.Drop.PET_LEGENDARY ? 0.26f : 0.23f;
            case DYE -> 0.26f;
            default -> 0.22f;
        };
    }

    // ================================================================== behind the models

    static void behind(CrystalVeins.Fill back, EggTimeline tl, long t, long pt, int light, float strength, float g, int h) {
        float a = ChopScene.sceneAlpha;
        ChopScene.project(0f, 8f + tl.lift(t), 0f);
        float ex = ChopScene.P[0], ey = ChopScene.P[1];
        boolean win = tl.drop().win() && t >= tl.burst();
        if (!win) {
            // The light inside, seen round the egg: bigger and brighter with every knock - and as the dye's egg winds up.
            float charge = tl.charge(t);
            float r = h * (0.2f + 0.14f * strength + 0.04f * EggTimeline.knock(t) + 0.1f * charge);
            glow(back, ex, ey, r, light, (0.62f + 0.3f * charge) * strength * a, g);
            if (charge > 0f) rays(back, ex, ey, h, t, charge * charge * 0.85f * a, light, true, g);
            motes(back, tl, t, g, a);
            return;
        }
        ChopScene.project(0f, dropY(tl, t), 0f);
        float dx = ChopScene.P[0], dy = ChopScene.P[1];
        int rgb = tl.drop().lands.rgb;
        // The burst's flash, where it happens; then the drop's own light.
        float flash = tl.flash(t);
        if (flash > 0f) glow(back, dx, dy, h * (0.2f + 0.3f * (1f - flash)), EggTimeline.mix(rgb, 0xFFFFFF, 0.5f), 0.9f * flash * a, g);
        float pop = Math.min(1f, tl.dropPop(t));
        glow(back, dx, dy, h * 0.2f, rgb, 0.45f * pop * a, g);
        if (tl.slow() > 0) rays(back, dx, dy, h, t, pop * a, rgb, tl.ending() == Ending.DYE, g);
    }

    /** A pixel glow: squares two cells wide, in five steps of light fading from the middle. */
    static void glow(CrystalVeins.Fill f, float cx, float cy, float radius, int rgb, float alpha, float g) {
        if (alpha <= 0.02f || radius < g) return;
        if (ChopScene.calm) alpha *= 0.55f;
        float cell = g * 2f;
        int n = (int) Math.ceil(radius / cell);
        float x0 = Math.round(cx / cell) * cell, y0 = Math.round(cy / cell) * cell;
        for (int j = -n; j <= n; j++) {
            for (int i = -n; i <= n; i++) {
                float d = (float) Math.sqrt(i * i + j * j) * cell / radius;
                if (d >= 1f) continue;
                float step = (float) Math.ceil((1f - d) * 5f) / 5f;
                int argb = ChopScene.alpha(alpha * step * step) | (rgb & 0xFFFFFF);
                if ((argb >>> 24) < 4) continue;
                f.fill(x0 + i * cell - cell / 2f, y0 + j * cell - cell / 2f, cell, cell, argb);
            }
        }
    }

    /** The dragon's colour drifting into the egg, as the game's dragon egg draws its portal specks; gone by the hit. */
    static void motes(CrystalVeins.Fill f, EggTimeline tl, long t, float g, float a) {
        float k = ease((t - EggTimeline.APPEAR) / 300f) * (1f - ease((t - EggTimeline.HOLD) / (float) (EggTimeline.HIT - EggTimeline.HOLD)));
        if (k <= 0.01f || t >= EggTimeline.HIT) return;
        Random r = new Random(tl.seed() * 17 + 3);
        int rgb = tl.dragon().rgb;
        for (int i = 0; i < 18; i++) {
            float ang = r.nextFloat() * 6.2832f, rad = 13f + 9f * r.nextFloat(), up = -2f + 20f * r.nextFloat();
            float speed = 0.5f + 0.5f * r.nextFloat(), phase = r.nextFloat();
            float life = (t / 1000f * speed + phase) % 1f;
            float pull = 1f - life * life;
            ChopScene.project((float) Math.cos(ang) * rad * pull, 8f + (up - 8f) * pull, (float) Math.sin(ang) * rad * pull);
            float al = k * a * (float) Math.sin(Math.PI * life) * 0.85f;
            square(f, ChopScene.P[0], ChopScene.P[1], g, g, ChopScene.alpha(al) | (i % 3 == 0 ? EggTimeline.mix(rgb, 0xFFFFFF, 0.5f) : rgb));
        }
    }

    /** Pixel rays turning slowly behind a pet or the dye; the dye's run through the pearl's shades. */
    static void rays(CrystalVeins.Fill f, float x, float y, int h, long t, float alpha, int rgb, boolean pearl, float g) {
        if (alpha <= 0.02f) return;
        int n = 10;
        float turn = t / 3200f, len = h * 0.46f;
        int[] shades = {0xFFD9F2, 0xD6ECFF, 0xFFF3C8, 0xE8D4FF};
        for (int i = 0; i < n; i++) {
            float ang = turn + i * 6.2832f / n;
            float cs = (float) Math.cos(ang), sn = (float) Math.sin(ang);
            int col = pearl ? shades[Math.floorMod(i + (int) (t / 400), 4)] : i % 2 == 0 ? rgb : EggTimeline.mix(rgb, 0xFFFFFF, 0.4f);
            for (float d = h * 0.1f; d < len; d += g * 1.5f) {
                float fall = 1f - d / len;
                square(f, x + cs * d, y + sn * d * 0.82f, g * (fall > 0.55f ? 2f : 1f), g, ChopScene.alpha(alpha * fall * fall * 0.75f) | col);
            }
        }
    }

    // ================================================================== in front of the models

    /** A little shell dust off the newest crack on each knock, and a bust's last puff. */
    static void dust(CrystalVeins.Fill f, EggTimeline tl, long t, int light, float g) {
        float a = ChopScene.sceneAlpha;
        long[] knocks = EggTimeline.KNOCKS;
        for (int i = 0; i < knocks.length; i++) {
            long since = t - knocks[i];
            if (since < 0 || since > 380) continue;
            chips(f, tl.seed() * 31 + i, since / 380f, 5, light, g, a);
        }
        if (!tl.drop().win() && t >= EggTimeline.HIT) {
            long since = t - EggTimeline.HIT;
            if (since <= 600) chips(f, tl.seed() * 31 + 99, since / 600f, 12, 0x8A8494, g, a);
            // Christmas: the egg was on the naughty list - coal pops out and lands on the bedrock.
            ChopScene.project(0f, 0f, 6f);
            float floor = ChopScene.P[1];
            ChopScene.project(0f, 10f, 0f);
            Coal.burst(f::fill, ChopScene.P[0], ChopScene.P[1], floor, g, since - 120, tl.seed() + 17, a);
        }
    }

    private static void chips(CrystalVeins.Fill f, long seed, float k, int n, int rgb, float g, float a) {
        Random r = new Random(seed);
        float ang0 = r.nextFloat() * 6.2832f, y0 = 3f + 9f * r.nextFloat();
        float sec = k * 0.38f;
        for (int i = 0; i < n; i++) {
            float ang = ang0 + (r.nextFloat() - 0.5f) * (n > 6 ? 6.2832f : 0.9f);
            float out = 7.5f + (14f + 22f * r.nextFloat()) * sec, up = (10f + 26f * r.nextFloat()) * sec - 90f * sec * sec;
            ChopScene.project((float) Math.cos(ang) * out, y0 + up, (float) Math.sin(ang) * out);
            int col = i % 2 == 0 ? 0x2A1B3D : EggTimeline.mix(0x2A1B3D, rgb, 0.7f);
            square(f, ChopScene.P[0], ChopScene.P[1], g, g, ChopScene.alpha(a * (1f - k)) | col);
        }
    }

    // ================================================================== the words

    /** The Thaw's letterbox bars, for the pets and the dye. */
    static void bars(ChopScene.Canvas c, EggTimeline tl, long t, int w, int h) {
        float k = tl.bars(t);
        if (k <= 0.01f) return;
        float bh = Math.round(h * 0.07f * k);
        c.fill(0, 0, w, bh, 0xFF000000);
        c.fill(0, h - bh, w, bh, 0xFF000000);
    }

    /** Which dragon it was, over the egg in its colour; gone as the hold begins. */
    static void nametag(ChopScene.Canvas c, EggTimeline tl, long t, int h) {
        float a = ChopScene.sceneAlpha * ease((t - EggTimeline.APPEAR) / 250f) * (1f - ease((t - EggTimeline.HOLD + 250) / 250f));
        if (a < 0.03f) return;
        ChopScene.project(0f, 24f, 0f);
        float ts = Math.min(1.2f, h / 300f);
        c.text(tl.dragon().title + " Dragon", ChopScene.P[0], ChopScene.P[1], ts, ChopScene.alpha(a) | tl.dragon().rgb);
    }

    /** The drop where the egg was (an item the canvas draws; a head is in the scene), and the text reveal under it. */
    static void drop(ChopScene.Canvas c, EggTimeline tl, long t, int h) {
        float pop = tl.dropPop(t);
        if (pop <= 0f) return;
        float ts = Math.min(1.35f, h / 300f);
        float size = dropPx(tl, h);
        ChopScene.project(0f, dropY(tl, t), 0f);
        float x = ChopScene.P[0], y = ChopScene.P[1];
        if (!dropHead) {
            float show = ease((t - tl.arrive()) / 600f);
            float bob = (float) Math.sin(t / 520.0) * h * 0.005f * show;
            // The canvas draws it over the models, so it waits a moment for the shell to open in front of it.
            float seen = ease((t - tl.burst() - 90) / 180f);
            c.item(x, y + bob, size * pop, ChopScene.sceneAlpha * seen, 30f + 9f * (float) Math.sin(t / 700.0));
        }
        float below = y + size * 0.62f;
        float na = tl.nameAlpha(t) * ChopScene.sceneAlpha;
        if (na > 0.02f) c.name(x, below + 8f * ts, 1.6f * ts, ChopScene.alpha(na) | tl.drop().colour, tl.letters(t));
        float la = tl.lineAlpha(t) * ChopScene.sceneAlpha;
        if (la <= 0.02f) return;
        String line = tl.odds();
        if (tl.ending() == Ending.PET) line = (tl.drop() == EggTimeline.Drop.PET_LEGENDARY ? "Legendary pet" : "Epic pet") + (line == null ? "" : " · " + line);
        if (nthNote != null) line = line == null ? nthNote : line + " · " + nthNote;
        if (line != null) c.text(line, x, below + 22f * ts, ts, ChopScene.alpha(la) | 0xC8C8C8);
        long price = tl.price();
        if (price > 0 && t >= tl.countStart()) {
            float k = Math.min(1f, (t - tl.countStart()) / (float) EggTimeline.COUNT_MS);
            long shown = Math.round(price * (1f - (1f - k) * (1f - k) * (1f - k)));
            c.text(String.format("%,d coins", shown), x, below + 35f * ts, 1.25f * ts, ChopScene.alpha(la) | 0xFFD84A);
            if (tl.priceSource() != null) c.text(tl.priceSource(), x, below + 45f * ts, 0.7f * ts, ChopScene.alpha(la) | 0x9A9A9A);
        }
    }

    // ================================================================== bits

    private static void square(CrystalVeins.Fill f, float x, float y, float s, float grid, int argb) {
        if ((argb >>> 24) < 4) return;
        float fine = Math.max(1f, grid / 2f);
        f.fill(Math.round(x / fine) * fine - s / 2f, Math.round(y / fine) * fine - s / 2f, s, s, argb);
    }
}
