package com.butcher.render;

import com.butcher.anim.SeraphTimeline;
import com.butcher.anim.SeraphTimeline.Ending;
import com.butcher.anim.SeraphTimeline.Glass;
import com.butcher.render.art.SeraphArt;

import java.awt.image.BufferedImage;
import java.util.ArrayList;
import java.util.List;
import java.util.Random;
import java.util.function.Function;

import static com.butcher.anim.SeraphTimeline.ease;

/**
 * Draws a frame of "The Seraph's Glyph" onto a {@link ChopScene.Canvas} - the game and the offline preview share it,
 * on the Chopping Block's camera (ChopScene's project and depth).
 *
 * <b>Every model is rasterised into one depth buffer</b> ({@link #SCENE}, a {@link ModelRaster}) and drawn as one
 * image: the Seraph, the glyph, the pillars, the crystals, the core, the wings, the end stone - with each object
 * outlined on its own ({@link ModelRaster#inkObjects}) and the beams depth-tested, translucent, after them. The
 * rework of 2026-11-08 (the user: "no more lasers that are supposed to be behind the eman be in front") - painter's
 * sorting by part drew crystal beams over the Seraph they passed behind, and every box faded on its own at the end.
 * Pixel effects sit on two layers: behind everything (the void creeping in, the End's particles) and in front.
 *
 * <b>The Seraph is the vanilla enderman</b>, read with javap from the 26.2 jar (EndermanModel): an 8-cube head with
 * the "hat" as an inner jaw (8-cube shrunk half a pixel, at 0,16), an 8x12x4 body, and 2x30x2 arms and legs (the left
 * ones mirrored), texture 64 x 32; the eyes are the enderman_eyes layer, full bright. Creepy lifts the head 5 px and
 * leaves the jaw. <b>It carries the beacon exactly as an enderman carries a block</b>: both arms xRot -0.5 (zRot
 * +/-0.05), and the block placed by CarriedBlockLayer - translate (0, 0.6875, -0.75), rotate X 20, Y 45, translate
 * (0.25, 0.1875, 0.25), scale (-0.5, -0.5, 0.5), rotate Y 90 - half a block, in front of it at hand height. The
 * beacon is the vanilla block model (models/block/beacon.json: glass shell, obsidian base, beacon core).
 *
 * Model space is y down with the front on -Z; the world here is y up with the front on +Z, the camera at +Z: world =
 * (x, 1 - y + FEET + 23, -z), a half turn about X, so every model rotation keeps its X angle and negates its Y and Z
 * (conjugation by diag(1, -1, -1)).
 *
 * The End Crystals are the vanilla model too (EndCrystalModel): outer glass, inner glass at 0.875, the cube at 0.875
 * squared, each turned 60 degrees about the (1, 0, 1) diagonal and spinning, on the base, texture 128 x 64 (a
 * double-size sheet for a 64 x 32 layout), drawn cutout with no culling, as vanilla does.
 */
public final class SeraphScene {
    private SeraphScene() {}

    // ================================================================== textures

    /** The game's own textures, read as pixels through the resource manager (a pack's are used), never bundled. */
    public static final String[] GAME_TEX = {"textures/entity/enderman/enderman.png", "textures/entity/enderman/enderman_eyes.png",
            "textures/block/beacon.png", "textures/block/obsidian.png", "textures/block/glass.png", "textures/entity/beacon/beacon_beam.png",
            "textures/entity/end_crystal/end_crystal.png", "textures/entity/end_crystal/end_crystal_beam.png", "textures/block/end_stone.png"};
    static final int S_ENDERMAN = 0, S_EYES = 1, S_BEACON = 2, S_OBSIDIAN = 3, S_GLASS = 4, S_BEAM = 5, S_CRYSTAL = 6,
            S_CRYSTAL_BEAM = 7, S_END_STONE = 8, S_WHITE = 9, S_DROP = 10, S_CRACK = 11, S_EYE = 12, S_WING = 13, S_PAINT = 14,
            S_GLYPHS = 15, S_HAT = 16;
    /** The enchanting table's glyphs, for the Wings' halo: the game's own particle sprites, 8 of them in one strip. */
    public static final String[] GLYPHS = {"textures/particle/sga_s.png", "textures/particle/sga_e.png", "textures/particle/sga_r.png",
            "textures/particle/sga_a.png", "textures/particle/sga_p.png", "textures/particle/sga_h.png", "textures/particle/sga_i.png",
            "textures/particle/sga_m.png"};
    static final int[] TW = new int[24], TH = new int[24];
    /** A plain white GUI texture other scenes borrow (Eruption, the Grave): registered by ButcherClient. */
    public static final String TEX_WHITE = "seraph_white";

    /**
     * The whole scene's models: one depth buffer, one image a frame - about 450k image pixels at most (a 960 x 540 GUI at
     * 0.93 an image pixel a GUI pixel; a texel is still seven of them), ~3-6 ms a frame offline. 600k looked no smoother
     * and cost a third more, and frame rate is smoothness too.
     */
    public static final ModelRaster SCENE = new ModelRaster();

    static {
        SCENE.budget = 450_000;
    }
    /** Image pixels a GUI pixel: the screen sets its GUI scale (capped at 2); ModelRaster's budget lowers it on a big screen. */
    public static float rasterScale = 2f;
    public static final String KEY_SCENE = "seraph_scene";

    /** Reads every texture the scene needs: the game's (through {@code read}) and the generated ones. Once a cutscene. */
    public static void loadTextures(Function<String, BufferedImage> read) {
        for (int i = 0; i < GAME_TEX.length; i++) texture(i, read.apply(GAME_TEX[i]));
        texture(S_WHITE, SeraphArt.white(), 4, 4);
        texture(S_WING, SeraphArt.wing(5), SeraphArt.WING_W, SeraphArt.WING_H);
        int[] strip = new int[8 * 8 * GLYPHS.length];
        for (int g = 0; g < GLYPHS.length; g++) {
            BufferedImage img = read.apply(GLYPHS[g]);
            if (img == null) continue;
            for (int y = 0; y < 8; y++) {
                for (int x = 0; x < 8; x++) {
                    int c = img.getRGB(x * img.getWidth() / 8, y * img.getHeight() / 8);
                    strip[y * 8 * GLYPHS.length + g * 8 + x] = c;
                }
            }
        }
        texture(S_GLYPHS, strip, 8 * GLYPHS.length, 8);
        texture(S_HAT, com.butcher.render.art.ChristmasArt.santaHat());
    }

    /** The drop's own skin (64 x 64), when it is a head: the Eye's core is drawn with it. */
    public static void dropSkin(BufferedImage img) {
        texture(S_DROP, img);
    }

    static void texture(int slot, BufferedImage img) {
        if (img == null) return;
        texture(slot, img.getRGB(0, 0, img.getWidth(), img.getHeight(), null, 0, img.getWidth()), img.getWidth(), img.getHeight());
    }

    static void texture(int slot, int[] argb, int w, int h) {
        SCENE.texture(slot, argb, w, h);
        TW[slot] = w;
        TH[slot] = h;
    }

    static boolean has(int slot) {
        return TW[slot] > 0 && SCENE.has(slot);
    }

    // ================================================================== hooks and settings set by the screen

    /** The layer behind the models (the void creeping in, the End's particles) and how to put it down; null in the preview. */
    public static CrystalVeins.Fill under;
    public static Runnable flushUnder;
    /** Puts the front pixel layer down before the words, so no particle covers a name or a price; null in the preview. */
    public static Runnable flushFront;
    /** The menu's banner switch, set by the screen each frame. */
    public static boolean showBanner = true;
    /** "your 3rd" after the odds, set by the screen each frame; null for a test. */
    public static String nthNote;
    /** The drop line's own tier word and its colour, set by the screen each frame; null: Hypixel's top word. */
    public static String bannerWord;

    // ================================================================== the world

    /** World y of the ground the Seraph stands on. */
    static final float FEET = -23f;
    /** Where the glyph lands: in front of its feet, in the middle of the shot, so every drop is shown in the middle. */
    static final float BX = 0f, BZ = 18f;
    /** The camera's resting yaw: the pillars stand along its sideways so they sit level on screen. */
    static final float YAW0 = 20f;
    /** The void creeping in from the screen's edges: the Thaw's frost, in the End's colours. */
    private static final int[] VOID_SHADES = {0x6A33A0, 0x3E1C66, 0x22103A};

    /**
     * The size of a pixel effect's square, in GUI pixels - always even, so a square is exactly two of the finer cells
     * ({@link #fineUnit}) its position moves on.
     */
    public static int unitFor(int h) {
        return 2 * Math.max(1, Math.round(h / 240f));
    }

    /**
     * The grid the pixel effects move on: half a square (the user, 2026-11-08: smoother). A square still has hard edges and
     * the same size; it just no longer hops a whole square at a time, which made slow particles jitter.
     */
    public static int fineUnit(int h) {
        return Math.max(1, unitFor(h) / 2);
    }

    private static float fine = 2f;

    /** A position on the fine grid. */
    static float sn(float v) {
        return Math.round(v / fine) * fine;
    }

    static int screenW = 640, screenH = 360;

    /** The screen size, for the pillars' spread; set by the caller each frame. */
    public static void screen(int w, int h) {
        screenW = w;
        screenH = h;
    }

    // ================================================================== the frame

    public static void draw(ChopScene.Canvas c, CrystalVeins.Fill layer, SeraphTimeline tl, long t, int w, int h) {
        screen(w, h);
        fine = fineUnit(h);
        float master = tl.master(t);
        c.fill(0, 0, w, h, ChopScene.alpha(tl.dim(t) * ChopScene.dimScale) | 0x07040A);
        if (master <= 0.01f) return;
        Snow.screen(c::fill, w, h, Snow.unitFor(h), tl.phys(t), master);
        ChopScene.sceneAlpha = master;
        ChopScene.lightCount = 0;
        ChopScene.gild = null;
        ChopScene.glintHook = null;
        ChopScene.insideOut = false;
        ChopScene.yShift = 0f;
        lights = 0;
        glowRgb = 0xFFFFFF;
        camera(tl, t, w, h);
        long pt = tl.phys(t);
        Ending e = tl.ending();

        // ---- behind everything: the void creeping in, the End's particles
        CrystalVeins.Fill back = under != null ? under : c::fill;
        creep(back, tl, t, w, h);
        particles(back, tl, t, pt, h);
        if (e == Ending.EYE) SeraphEndings.eyeBehind(back, tl, t, h);
        if (e == Ending.WINGS) SeraphEndings.wingBehind(back, tl, t, h);
        if (flushUnder != null) flushUnder.run();

        // ---- the models, into one depth buffer
        if (t >= SeraphTimeline.REVEAL && tl.beam(t) > 0.05f) light(BX, FEET + 30f, BZ, 80f, beamColour(tl, t), 0.55f);
        if (t < SeraphTimeline.REVEAL && t >= SeraphTimeline.APPEAR) {
            float[] cp = carryPoint(tl, Math.min(t, SeraphTimeline.RELEASE), pt);
            light(cp[0], cp[1] + 6f, cp[2], 34f, tl.glassRgb(t), 0.45f + 0.3f * SeraphTimeline.hit(t));
        }
        if (e == Ending.EYE) SeraphEndings.eyeLights(tl, t);
        if (e == Ending.WINGS) SeraphEndings.wingLights(tl, t);
        if (SCENE.begin(0f, 0f, w, h, rasterScale)) {
            greyNow = e == Ending.WINGS ? tl.grey(t) : 0f;
            paintNow = e == Ending.WINGS ? tl.paint(t) : 0f;
            if (paintNow > 0f) texture(S_PAINT, SeraphArt.paint(paintNow, tl.seed()), 16, 16);
            pillars(tl, t, pt);
            seraph(tl, t, pt);
            if (e == Ending.JACKPOT) SeraphEndings.jackpotModels(tl, t, pt);
            beacon(tl, t, pt);
            if (e == Ending.EYE) SeraphEndings.eyeModels(tl, t, pt, h);
            if (e == Ending.WINGS) SeraphEndings.wingModels(tl, t, pt);
            world = false;
            SCENE.desaturate = 0f;
            SCENE.object = 0;
            SCENE.faceAlpha = 255;
            SCENE.inkObjects(Math.max(1, Math.round(inkGui() * SCENE.scale)));
            crystalBeams(tl, t, pt);
            landedBeam(tl, t, pt);
            if (e == Ending.WINGS) {
                SeraphEndings.haloRing(tl, t);
                SeraphEndings.halo(tl, t);
            }
            flushSee();
            SCENE.fade(master);
            c.image(KEY_SCENE, SCENE.px, SCENE.w, SCENE.h, SCENE.x, SCENE.y, SCENE.w / SCENE.scale, SCENE.h / SCENE.scale);
        }

        // ---- in front: the pixel effects
        effects(c, layer, tl, t, pt, w, h);
        if (e == Ending.JACKPOT) SeraphEndings.jackpotEffects(c, layer, tl, t, w, h);
        if (e == Ending.EYE) SeraphEndings.eyeEffects(c, layer, tl, t, w, h);
        if (e == Ending.WINGS) SeraphEndings.wingEffects(c, layer, tl, t, w, h);
        if (flushFront != null) flushFront.run();

        // ---- the words, over everything
        bars(c, tl, t, w, h);
        nametag(c, tl, t, h);
        if (tl.drop().win()) drop(c, tl, t, w, h);
        ChopScene.sceneAlpha = 1f;
    }

    /** The Thaw's letterbox bars, on the Eye and the Wings. */
    static void bars(ChopScene.Canvas c, SeraphTimeline tl, long t, int w, int h) {
        float k = tl.bars(t);
        if (k <= 0.01f) return;
        float bh = Math.round(h * 0.07f * k);
        c.fill(0, 0, w, bh, 0xFF000000);
        c.fill(0, h - bh, w, bh, 0xFF000000);
    }

    // ================================================================== camera

    static void camera(SeraphTimeline tl, long t, int w, int h) {
        double yaw = Math.toRadians(YAW0 + 4f * (float) Math.sin(t / 1800.0));
        double pitch = Math.toRadians(-10f);
        ChopScene.cy = (float) Math.cos(yaw);
        ChopScene.sy = (float) Math.sin(yaw);
        ChopScene.cp = (float) Math.cos(pitch);
        ChopScene.sp = (float) Math.sin(pitch);
        // A push in that tightens as it goes (the user, 2026-11-09: no adrenaline), a bump on each hit and heartbeat.
        float bk = Math.min(1f, t / (float) SeraphTimeline.REVEAL);
        float push = 1f + 0.12f * bk * bk + 0.02f * SeraphTimeline.hit(t) + 0.015f * SeraphTimeline.pulse(t);
        ChopScene.size = baseSize(h) * (0.85f + 0.15f * SeraphTimeline.appear(t)) * push;
        ChopScene.fx = 0f;
        ChopScene.fy = 2f;
        ChopScene.fz = 0f;
        ChopScene.sx0 = w / 2f;
        ChopScene.sy0 = h * 0.54f;

        // The hold and the flight: a tremor that grows until the glyph lands.
        if (t >= SeraphTimeline.THROW && t < SeraphTimeline.REVEAL && !ChopScene.calm) {
            float k = (t - SeraphTimeline.THROW) / (float) (SeraphTimeline.REVEAL - SeraphTimeline.THROW);
            float amp = h * 0.0045f * k * ChopScene.shakeK;
            ChopScene.sx0 += amp * (float) Math.sin(t * 0.83);
            ChopScene.sy0 += amp * (float) Math.cos(t * 1.27);
        }
        // The landing: a jolt down as it hits, then a short shake (the shake slider and calm effects apply).
        long land = t - SeraphTimeline.REVEAL;
        if (land >= 0 && land < 320 && !ChopScene.calm) {
            float amp = h * 0.012f * (1f - land / 320f) * ChopScene.shakeK;
            ChopScene.sy0 += amp * (land < 60 ? 1f : (float) Math.cos(land * 0.11));
            ChopScene.sx0 += amp * 0.6f * (float) Math.sin(land * 0.17);
        }

        Ending e = tl.ending();
        // A win's camera eases its focus onto where the drop comes to rest, the whole block of words in the middle.
        float[] show = showTarget(tl);
        if (show != null && e != Ending.EYE && e != Ending.WINGS) {
            float k = ease((t - tl.arrive() + 900) / 900f);
            float pan = tl.pan(t);
            ChopScene.size *= 1f + 0.06f * pan;
            if (k > 0f) {
                float ts = Math.min(1.35f, h / 300f);
                float above = tl.banner() && showBanner ? 24f * ts : 0f, below = 45f * ts;
                ChopScene.fx += (show[0] - ChopScene.fx) * k;
                ChopScene.fy += (show[1] - ChopScene.fy) * k;
                ChopScene.fz += (show[2] - ChopScene.fz) * k;
                ChopScene.sx0 += (w / 2f - ChopScene.sx0) * k;
                ChopScene.sy0 += (h / 2f - (below - above) / 2f - ChopScene.sy0) * k;
            }
        }
        if (e == Ending.EYE) SeraphEndings.eyeCamera(tl, t, w, h);
        if (e == Ending.WINGS) SeraphEndings.wingCamera(tl, t, w, h);
        if (e == Ending.JACKPOT) {
            // Back a little while the endermen stand round the beam, so all eight are in the shot, feet and all.
            float out = ease((t - SeraphTimeline.J_IN + 300) / 600f) * (1f - ease((t - SeraphTimeline.J_SHOCK - 200) / 800f));
            ChopScene.size *= 1f - 0.14f * out;
            long since = t - SeraphTimeline.J_SHOCK;
            if (since >= 0 && since < 450 && !ChopScene.calm) {
                float amp = h * 0.014f * (1f - since / 450f) * ChopScene.shakeK;
                ChopScene.sx0 += amp * (float) Math.sin(since * 0.13);
                ChopScene.sy0 += amp * (float) Math.cos(since * 0.17);
            }
        }
    }

    /** GUI pixels a world unit at rest: the Seraph (46 units) about two thirds of the screen high. */
    static float baseSize(int h) {
        return h * 0.64f / 46f;
    }

    // ================================================================== matrices (3x3, row-major)

    static float[] rx(double a) {
        float c = (float) Math.cos(a), s = (float) Math.sin(a);
        return new float[]{1, 0, 0, 0, c, -s, 0, s, c};
    }

    static float[] ry(double a) {
        float c = (float) Math.cos(a), s = (float) Math.sin(a);
        return new float[]{c, 0, s, 0, 1, 0, -s, 0, c};
    }

    static float[] rz(double a) {
        float c = (float) Math.cos(a), s = (float) Math.sin(a);
        return new float[]{c, -s, 0, s, c, 0, 0, 0, 1};
    }

    static float[] axisAngle(float x, float y, float z, double a) {
        float c = (float) Math.cos(a), s = (float) Math.sin(a), k = 1 - c;
        return new float[]{
                c + x * x * k, x * y * k - z * s, x * z * k + y * s,
                y * x * k + z * s, c + y * y * k, y * z * k - x * s,
                z * x * k - y * s, z * y * k + x * s, c + z * z * k};
    }

    static float[] mul(float[] a, float[] b) {
        float[] o = new float[9];
        for (int i = 0; i < 3; i++) {
            for (int j = 0; j < 3; j++) {
                o[i * 3 + j] = a[i * 3] * b[j] + a[i * 3 + 1] * b[3 + j] + a[i * 3 + 2] * b[6 + j];
            }
        }
        return o;
    }

    static float[] apply(float[] m, float x, float y, float z) {
        return new float[]{m[0] * x + m[1] * y + m[2] * z, m[3] * x + m[4] * y + m[5] * z, m[6] * x + m[7] * y + m[8] * z};
    }

    static final float[] I3 = {1, 0, 0, 0, 1, 0, 0, 0, 1};

    /** Model rotation to world: conjugate by diag(1, -1, -1). */
    static float[] toWorld(float[] m) {
        float[] f = {1, -1, -1};
        float[] o = new float[9];
        for (int i = 0; i < 3; i++) for (int j = 0; j < 3; j++) o[i * 3 + j] = f[i] * f[j] * m[i * 3 + j];
        return o;
    }

    static float[] col(float[] m, int j) {
        return new float[]{m[j], m[3 + j], m[6 + j]};
    }

    // ================================================================== the rasteriser

    /** The ink round every outlined object, in GUI pixels. */
    static float inkGui() {
        return Math.max(1.5f, ChopScene.size / 2.5f);
    }

    /** The next faces belong to the stopped world (the Wings grey it and paint it); set by whoever draws them. */
    static boolean world;
    static float greyNow, paintNow;
    /** The colour a glowing face is pushed towards: white, or the Wings' Byzantium light as he flares. */
    static int glowRgb = 0xFFFFFF;

    /** Lights: a coloured light near a face draws it towards its colour (the beam's, the glyph's). */
    private static final float[][] LIGHTS = new float[8][6];
    private static int lights;

    static void light(float x, float y, float z, float range, int rgb, float strength) {
        if (lights >= LIGHTS.length) return;
        float[] l = LIGHTS[lights++];
        l[0] = x;
        l[1] = y;
        l[2] = z;
        l[3] = range;
        l[4] = Float.intBitsToFloat(rgb);
        l[5] = strength;
    }

    /**
     * One face into the scene: its corner and two edges in the world, the texel rect (u, v, w, h) of {@code slot} it
     * shows. {@code tint} multiplies it (RGB), {@code add} adds light (its alpha byte how much); an overlay draws only on
     * the surface already there (the enderman's eyes, the core's eye, cracks, paint).
     */
    static void face(float ox, float oy, float oz, float ux, float uy, float uz, float vx, float vy, float vz,
                     int slot, float tu, float tv, float tw, float th, int tint, int add, boolean overlay) {
        if (!has(slot)) return;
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
                tu / TW[slot], tv / TH[slot], (tu + tw) / TW[slot], (tv + th) / TH[slot], slot, 1f, tint, add, overlay);
    }

    /**
     * A box with its own axes - the faces {+X, -X, +Y, -Y, +Z, -Z} each a texel rect of {@code slot} (null skips one) -
     * laid out exactly as ChopScene.boxAxes lays a Minecraft model's UVs, lit the same way: a key light, the coloured
     * lights near it, pushed towards white by {@code glow}. {@code cull} false draws the faces turned away too (the End
     * Crystal's glass, cutout, as vanilla draws it). An overlay slot draws its rects over the same faces, full bright.
     */
    static void box(float cx, float cy, float cz, float[] X, float[] Y, float[] Z, float hx, float hy, float hz,
                    int slot, int[][] rects, float r, float g, float b, float glow, boolean cull, int overSlot, int[][] overRects) {
        float[][] axes = {X, Y, Z};
        float[] half = {hx, hy, hz};
        for (int axis = 0; axis < 3; axis++) {
            for (int sign = 1; sign >= -1; sign -= 2) {
                int fi = axis * 2 + (sign > 0 ? 0 : 1);
                if (rects[fi] == null) continue;
                float[] n = axes[axis];
                float nx = n[0] * sign, ny = n[1] * sign, nz = n[2] * sign;
                float facing = -ny * ChopScene.sp + (-nx * ChopScene.sy + nz * ChopScene.cy) * ChopScene.cp;
                if (cull && facing <= 0.01f) continue;
                int ua = axis == 1 ? 0 : (axis == 0 ? 2 : 0), va = axis == 1 ? 2 : 1;
                float[] U = axes[ua], V = axes[va];
                float uh = half[ua], vh = half[va];
                float us = (axis == 0 && sign > 0) || (axis == 2 && sign < 0) ? -1f : 1f;
                float vsgn = axis == 1 ? 1f : -1f;
                float fx0 = cx + nx * half[axis], fy0 = cy + ny * half[axis], fz0 = cz + nz * half[axis];
                float ox = fx0 - U[0] * uh * us - V[0] * vh * vsgn, oy = fy0 - U[1] * uh * us - V[1] * vh * vsgn,
                        oz = fz0 - U[2] * uh * us - V[2] * vh * vsgn;
                float ux = U[0] * 2 * uh * us, uy = U[1] * 2 * uh * us, uz = U[2] * 2 * uh * us;
                float vx = V[0] * 2 * vh * vsgn, vy = V[1] * 2 * vh * vsgn, vz = V[2] * 2 * vh * vsgn;
                int tint = shade(fx0, fy0, fz0, nx, ny, nz, r, g, b, glow);
                int add = glow > 0f ? Math.round(255 * Math.min(1f, glow)) << 24 | glowRgb : 0;
                int[] rect = rects[fi];
                boolean painted = world && paintNow >= 0.999f;
                if (painted) {
                    // Wholly painted: the paint over the grey in one pass - the texture's grey at 28% as relief, Byzantium's
                    // own light for the rest - which is what the overlay comes to once every texel has arrived (half the work
                    // for the whole showcase).
                    int sh = tint;
                    float k = ((sh >> 16 & 255) + (sh >> 8 & 255) + (sh & 255)) / (3f * 255f);
                    int grey = channel(0.28f * k);
                    tint = grey << 16 | grey << 8 | grey;
                    add = Math.round(255 * 0.72f * k) << 24 | SeraphTimeline.BYZANTIUM;
                    SCENE.desaturate = 1f;
                } else {
                    SCENE.desaturate = world ? greyNow * (1f - 0.85f * paintNow) : 0f;
                }
                face(ox, oy, oz, ux, uy, uz, vx, vy, vz, slot, rect[0], rect[1], rect[2], rect[3], tint, add, false);
                if (overSlot >= 0 && overRects != null && overRects[fi] != null) {
                    int[] or = overRects[fi];
                    face(ox, oy, oz, ux, uy, uz, vx, vy, vz, overSlot, or[0], or[1], or[2], or[3], 0xFFFFFF, 0, true);
                }
                if (world && paintNow > 0f && !painted) face(ox, oy, oz, ux, uy, uz, vx, vy, vz, S_PAINT, 0, 0, 16, 16, 0xFFFFFF, 0, true);
            }
        }
        SCENE.desaturate = 0f;
    }

    /** A face's light: the key light (as ChopScene's boxes), towards white by {@code glow}, and the coloured lights near it. */
    static int shade(float fx, float fy, float fz, float nx, float ny, float nz, float r, float g, float b, float glow) {
        float lambert = Math.max(0f, nx * -0.4f + ny * 0.8f + nz * 0.45f);
        float k = (0.55f + 0.45f * lambert) * (1f - Math.min(1f, glow));
        float fr = r * k, fg = g * k, fb = b * k;
        if (lights > 0) {
            float wsum = 0f, lr = 0f, lg = 0f, lb = 0f;
            for (int li = 0; li < lights; li++) {
                float[] l = LIGHTS[li];
                float dx = l[0] - fx, dy = l[1] - fy, dz = l[2] - fz, d = (float) Math.sqrt(dx * dx + dy * dy + dz * dz);
                if (d >= l[3]) continue;
                float fall = 1f - d / l[3];
                float face = d < 1e-3f ? 1f : Math.max(0f, 0.25f + 0.75f * (nx * dx + ny * dy + nz * dz) / d);
                float wgt = fall * fall * face * l[5];
                int rgb = Float.floatToRawIntBits(l[4]);
                wsum += wgt;
                lr += wgt * (rgb >> 16 & 255) / 255f;
                lg += wgt * (rgb >> 8 & 255) / 255f;
                lb += wgt * (rgb & 255) / 255f;
            }
            if (wsum > 0.005f) {
                float a = Math.min(0.5f, wsum);
                fr += (lr / wsum - fr) * a;
                fg += (lg / wsum - fg) * a;
                fb += (lb / wsum - fb) * a;
            }
        }
        return channel(fr) << 16 | channel(fg) << 8 | channel(fb);
    }

    static int channel(float v) {
        return Math.max(0, Math.min(255, Math.round(v * 255f)));
    }

    // ---- the translucent faces: beams, stained glass, the halo - queued, drawn after the outlines, far first

    private static final List<float[]> SEE = new ArrayList<>();

    /**
     * A translucent face in screen space: corner, edges, depth at the corner and along each edge, texel rect, tint, alpha.
     * {@code key} orders it among the others, far first; faces with the same key keep the order they came in - a beam's
     * layers (glow, edge, core) share one key, so they stack as drawn (sorted tile by tile, glow landed over the core).
     */
    static void see(float px, float py, float qx, float qy, float rx, float ry, float d0, float du, float dv,
                    int slot, float tu, float tv, float tw, float th, int rgb, float alpha, int add, float key) {
        if (alpha <= 0.01f || !has(slot)) return;
        SEE.add(new float[]{px, py, qx, qy, rx, ry, d0, du, dv, slot, tu, tv, tw, th, Float.intBitsToFloat(rgb), alpha,
                Float.intBitsToFloat(add), key});
    }

    /** A translucent face in the world. */
    static void seeWorld(float ox, float oy, float oz, float ux, float uy, float uz, float vx, float vy, float vz,
                         int slot, float tu, float tv, float tw, float th, int rgb, float alpha, int add) {
        ChopScene.project(ox, oy, oz);
        float px = ChopScene.P[0], py = ChopScene.P[1], d0 = ChopScene.depth(ox, oy, oz);
        ChopScene.project(ox + ux, oy + uy, oz + uz);
        float qx = ChopScene.P[0] - px, qy = ChopScene.P[1] - py, du = ChopScene.depth(ox + ux, oy + uy, oz + uz) - d0;
        ChopScene.project(ox + vx, oy + vy, oz + vz);
        float rx = ChopScene.P[0] - px, ry = ChopScene.P[1] - py, dv = ChopScene.depth(ox + vx, oy + vy, oz + vz) - d0;
        see(px, py, qx, qy, rx, ry, d0, du, dv, slot, tu, tv, tw, th, rgb, alpha, add, d0 + (du + dv) / 2f);
    }

    static void flushSee() {
        SEE.sort((a, b) -> Float.compare(a[17], b[17]));
        SCENE.translucent = true;
        for (float[] f : SEE) {
            int slot = (int) f[9];
            SCENE.faceAlpha = Math.round(255 * Math.min(1f, f[15]));
            SCENE.face(f[0], f[1], f[2], f[3], f[4], f[5], f[6], f[7], f[8], Float.NaN, 0f, 0f,
                    f[10] / TW[slot], f[11] / TH[slot], (f[10] + f[12]) / TW[slot], (f[11] + f[13]) / TH[slot], slot, 1f,
                    Float.floatToRawIntBits(f[14]), Float.floatToRawIntBits(f[16]), false);
        }
        SCENE.translucent = false;
        SCENE.faceAlpha = 255;
        SEE.clear();
    }

    /**
     * A beam: a ribbon square to the camera from (x0, y0, z0) to (x1, y1, z1), {@code halfWidth} world units, the texture
     * tiled along it every {@code tile} units and scrolling - translucent and depth-tested, so it passes behind a body
     * that stands in front of it.
     */
    static void beam(int slot, float x0, float y0, float z0, float x1, float y1, float z1, float halfWidth, float tile,
                     float scroll, int rgb, float alpha, int add) {
        float len = (float) Math.sqrt((x1 - x0) * (x1 - x0) + (y1 - y0) * (y1 - y0) + (z1 - z0) * (z1 - z0));
        if (len < 0.5f || alpha <= 0.01f || !has(slot)) return;
        ChopScene.project(x0, y0, z0);
        float ax = ChopScene.P[0], ay = ChopScene.P[1], ad = ChopScene.depth(x0, y0, z0);
        ChopScene.project(x1, y1, z1);
        float bx = ChopScene.P[0], by = ChopScene.P[1], bd = ChopScene.depth(x1, y1, z1);
        float dx = bx - ax, dy = by - ay, dl = (float) Math.sqrt(dx * dx + dy * dy);
        if (dl < 0.5f) return;
        float nx = -dy / dl * halfWidth * ChopScene.size, ny = dx / dl * halfWidth * ChopScene.size;
        float off = ((scroll % tile) + tile) % tile;
        int texH = TH[slot], texW = TW[slot];
        // One key for the whole beam, rounded so a beam's layers drawn one after another land together.
        float key = Math.round((ad + bd) / 2f * 4f) / 4f;
        for (float s = -off; s < len; s += tile) {
            float a = Math.max(0f, s), b = Math.min(len, s + tile);
            if (b <= a) continue;
            float v0 = (a - s) / tile * texH, v1 = (b - s) / tile * texH;
            float fa = a / len, fb = b / len;
            float sx = ax + dx * fa, sy = ay + dy * fa;
            see(sx - nx, sy - ny, 2 * nx, 2 * ny, dx * (fb - fa), dy * (fb - fa), ad + (bd - ad) * fa, 0f, (bd - ad) * (fb - fa),
                    slot, 0, v0, texW, v1 - v0, rgb, alpha, add, key);
        }
    }

    // ================================================================== the vanilla enderman

    /**
     * Box UVs of a vanilla cube from its texOffs and size, in the face order {+X, -X, +Y, -Y, +Z, -Z} with the front on
     * +Z: the entity's left (model +X) is texOffs + d + w, its right texOffs, its top (model -Y) texOffs + d at row 0. A
     * mirrored cube swaps the two sides.
     */
    static int[][] uv(int u, int v, int w, int h, int d, boolean mirror) {
        int[] left = {u + d + w, v + d, d, h}, right = {u, v + d, d, h};
        return new int[][]{mirror ? right : left, mirror ? left : right, {u + d, v, w, d}, {u + d + w, v, w, d},
                {u + d, v + d, w, h}, {u + 2 * d + w, v + d, w, h}};
    }

    static final int[][] HEAD_UV = uv(0, 0, 8, 8, 8, false), JAW_UV = uv(0, 16, 8, 8, 8, false),
            BODY_UV = uv(32, 16, 8, 12, 4, false), LIMB_UV = uv(56, 0, 2, 30, 2, false), LIMB_UV_M = uv(56, 0, 2, 30, 2, true);
    /** The player head layout, for skins (the Judgement Core). */
    static final int[][] SKULL = uv(0, 0, 8, 8, 8, false), SKULL_HAT = uv(32, 0, 8, 8, 8, false);

    /** One box of a rig, ready to draw. */
    static final class Part {
        float x, y, z, hx, hy, hz, r = 1, g = 1, b = 1, glow;
        float[] X, Y, Z;
        int slot = S_ENDERMAN, overlay = -1;
        int[][] rects, overRects;
        /** Which of the Seraph's parts it is, for the Eye's pull (0 head ... 6 a leg); the beacon is -1. */
        int index;
    }

    /** How the Seraph stands this frame. */
    static final class Pose {
        float x, z, yaw, roll, lift, creepy, headX, headZ, bodyX, r = 1f, g = 1f, b = 1f, glow, shakeX, shakeZ;
        float[] armX = {-0.5f, -0.5f}, armZ = {0.05f, -0.05f}, legX = {0f, 0f};
        boolean carry = true;
    }

    /** The world transform of the whole rig: yaw, then the death roll about its own facing, about its feet. */
    static float[] rigTransform(Pose p) {
        return mul(ry(p.yaw), rz(p.roll));
    }

    static float[] rigPoint(Pose p, float[] g, float lx, float ly, float lz) {
        float[] q = apply(g, lx, ly - FEET, lz);
        return new float[]{p.x + p.shakeX + q[0], FEET + p.lift + q[1], p.z + p.shakeZ + q[2]};
    }

    /** A model part's box as a world Part. */
    static Part modelBox(Pose p, float[] g, float px, float py, float pz, float rx, float ry, float rz,
                         float bx, float by, float bz, float sw, float sh, float sd, float inflate, int[][] rects) {
        float[] r = mul(rz(rz), mul(ry(ry), rx(rx)));
        float cx = bx + sw / 2f, cy = by + sh / 2f, cz = bz + sd / 2f;
        float[] cm = apply(r, cx, cy, cz);
        float wx = px + cm[0], wy = FEET + 24f - (py + cm[1]), wz = -(pz + cm[2]);
        float[] rw = mul(g, toWorld(r));
        Part part = new Part();
        float[] pos = rigPoint(p, g, wx, wy, wz);
        part.x = pos[0];
        part.y = pos[1];
        part.z = pos[2];
        part.X = col(rw, 0);
        part.Y = col(rw, 1);
        part.Z = col(rw, 2);
        part.hx = sw / 2f + inflate;
        part.hy = sh / 2f + inflate;
        part.hz = sd / 2f + inflate;
        part.rects = rects;
        part.r = p.r;
        part.g = p.g;
        part.b = p.b;
        part.glow = p.glow;
        return part;
    }

    /** The vanilla carried-block transform (CarriedBlockLayer), in model px: centre of the block and its rotation. */
    static final float[] CARRY_ROT, CARRY_CENTRE;

    static {
        float[] rot = mul(rx(Math.toRadians(20)), ry(Math.toRadians(45)));
        float[] t2 = apply(rot, 0.25f * 16, 0.1875f * 16, 0.25f * 16);
        float[] lin = mul(rot, mul(new float[]{-1, 0, 0, 0, -1, 0, 0, 0, 1}, ry(Math.toRadians(90))));
        CARRY_ROT = lin;
        float[] c8 = apply(lin, 8 * 0.5f, 8 * 0.5f, 8 * 0.5f);
        CARRY_CENTRE = new float[]{t2[0] + c8[0], 0.6875f * 16 + t2[1] + c8[1], -0.75f * 16 + t2[2] + c8[2]};
    }

    /** The Seraph's boxes for a pose: head (with its eyes as an overlay, full bright), the jaw, body, arms, legs. */
    static List<Part> rig(Pose p) {
        List<Part> out = new ArrayList<>();
        float[] g = rigTransform(p);
        float headY = -13f - 5f * p.creepy;
        Part head = modelBox(p, g, 0, headY, 0, p.headX, 0, p.headZ, -4, -8, -4, 8, 8, 8, 0f, HEAD_UV);
        head.overlay = S_EYES;
        head.overRects = HEAD_UV;
        head.index = 0;
        out.add(head);
        if (com.butcher.Seasonal.christmas()) santaHat(head, out);
        Part jaw = modelBox(p, g, 0, -13f, 0, p.headX, 0, p.headZ, -4, -8, -4, 8, 8, 8, -0.5f, JAW_UV);
        jaw.index = 0;
        out.add(jaw);
        Part body = modelBox(p, g, 0, -14f, 0, p.bodyX, 0, 0, -4, 0, -2, 8, 12, 4, 0f, BODY_UV);
        body.index = 1;
        out.add(body);
        Part a0 = modelBox(p, g, -5f, -12f, 0, p.armX[0], 0, p.armZ[0], -1, -2, -1, 2, 30, 2, 0f, LIMB_UV);
        a0.index = 2;
        out.add(a0);
        Part a1 = modelBox(p, g, 5f, -12f, 0, p.armX[1], 0, p.armZ[1], -1, -2, -1, 2, 30, 2, 0f, LIMB_UV_M);
        a1.index = 3;
        out.add(a1);
        Part l0 = modelBox(p, g, -2f, -5f, 0, p.legX[0], 0, 0, -1, 0, -1, 2, 30, 2, 0f, LIMB_UV);
        l0.index = 4;
        out.add(l0);
        Part l1 = modelBox(p, g, 2f, -5f, 0, p.legX[1], 0, 0, -1, 0, -1, 2, 30, 2, 0f, LIMB_UV_M);
        l1.index = 5;
        out.add(l1);
        return out;
    }

    /**
     * Christmas: a Santa hat ({@link com.butcher.render.model.SantaHatMesh}) on the head - its boxes as parts of the rig, on
     * the head's own axes (the enderman's head is the same 8-unit cube a player's is), so they lift with its creepy head,
     * fall with it and are pulled into the Eye with it.
     */
    static void santaHat(Part head, List<Part> out) {
        for (float[] b : com.butcher.render.model.SantaHatMesh.BOXES) {
            float lx = b[0] + b[3] / 2f, ly = b[1] + b[4] / 2f, lz = b[2] + b[5] / 2f;
            Part q = new Part();
            q.x = head.x + head.X[0] * lx + head.Y[0] * ly + head.Z[0] * lz;
            q.y = head.y + head.X[1] * lx + head.Y[1] * ly + head.Z[1] * lz;
            q.z = head.z + head.X[2] * lx + head.Y[2] * ly + head.Z[2] * lz;
            q.X = head.X;
            q.Y = head.Y;
            q.Z = head.Z;
            q.hx = b[3] / 2f;
            q.hy = b[4] / 2f;
            q.hz = b[5] / 2f;
            int[] rect = {(int) b[6], (int) b[7], (int) b[8], (int) b[9]};
            q.rects = new int[][]{rect, rect, rect, rect, rect, rect};
            q.slot = S_HAT;
            q.r = head.r;
            q.g = head.g;
            q.b = head.b;
            q.glow = head.glow;
            q.index = 0;
            out.add(q);
        }
    }

    static void drawPart(Part q) {
        box(q.x, q.y, q.z, q.X, q.Y, q.Z, q.hx, q.hy, q.hz, q.slot, q.rects, q.r, q.g, q.b, q.glow, true, q.overlay, q.overRects);
    }

    /** Where the carried glyph is: vanilla's carried-block spot on the rig. */
    static float[] carryPoint(SeraphTimeline tl, long t, long pt) {
        Pose p = pose(tl, t, pt);
        float[] g = rigTransform(p);
        float[] cm = CARRY_CENTRE;
        return rigPoint(p, g, cm[0], FEET + 24f - cm[1], -cm[2]);
    }

    /** How far into the hold, 0..1: the glyph charges over LIFT_MS, then shakes in its hands until the release. */
    static float liftK(long t) {
        return ease((t - SeraphTimeline.THROW) / (float) SeraphTimeline.LIFT_MS);
    }

    static Pose pose(SeraphTimeline tl, long t, long pt) {
        Pose p = new Pose();
        p.x = SeraphTimeline.seraphX(Math.min(t, SeraphTimeline.REVEAL));
        float hit = SeraphTimeline.hit(t);
        p.creepy = SeraphTimeline.creepy(Math.min(t, SeraphTimeline.REVEAL + 1));
        p.bodyX = -0.12f * hit;
        p.headX = -0.15f * hit;
        // Hurt: vanilla's red flash on each hit.
        p.g = p.b = 1f - 0.45f * hit;
        float sway = 0.03f * (float) Math.sin(pt / 600.0);
        p.armZ = new float[]{0.05f + sway, -0.05f - sway};
        // Shaking when angry, as an angry enderman does - harder as it charges the glyph.
        if (p.creepy > 0.5f && t < SeraphTimeline.REVEAL) {
            float k = p.creepy * (1f + 0.8f * liftK(t));
            p.shakeX = 0.35f * (float) Math.sin(t * 1.7) * k;
            p.shakeZ = 0.35f * (float) Math.cos(t * 2.3) * k;
        }
        // The throw. A vanilla enderman never lifts its arms (the user): they stay in the carry pose (xRot -0.5) through
        // the hold, and only push a little forward as the glyph leaves them; the body leans into it.
        float tk = SeraphTimeline.throwK(t);
        if (tk > 0f) {
            float push = t >= SeraphTimeline.RELEASE ? (float) Math.sin(Math.PI * Math.min(1f, (t - SeraphTimeline.RELEASE) / 320f)) : 0f;
            float a = -0.5f - 0.35f * push;
            p.armX = new float[]{a, a};
            p.carry = tk < 0.5f;
            p.bodyX = -0.1f * push - 0.05f * liftK(t) * (1f - push);
            p.headX = -0.08f * push;
        }
        if (t >= SeraphTimeline.REVEAL) {
            p.carry = false;
            p.armX = new float[]{-0.4f, -0.4f};
        }
        Ending e = tl.ending();
        // A bust: it laughs - head thrown back, jaw wide, shaking - then blinks away.
        if (e == Ending.BUST && t >= SeraphTimeline.B_LAUGH) {
            float k = ease((t - SeraphTimeline.B_LAUGH) / 120f);
            p.creepy = 1f;
            p.headX = -0.35f * k;
            p.shakeX = 0.25f * k * (float) Math.sin(t * 0.09);
            p.armX = new float[]{-0.15f, -0.15f};
        }
        float death = tl.death(t);
        if (death >= 0f) {
            // Vanilla's death: a red flash and a fall onto its side, 90 degrees, about its feet.
            p.roll = (float) Math.toRadians(90) * death;
            p.g = p.b = 0.4f;
        }
        if (e == Ending.WINGS) SeraphEndings.wingPose(tl, t, p);
        return p;
    }

    /** The Seraph, its rig into the scene (the Eye pulls it apart, the Wings lift it and light it). */
    static void seraph(SeraphTimeline tl, long t, long pt) {
        if (!tl.seraphShown(t)) return;
        if (t < SeraphTimeline.TELEPORT_IN + 90 && (t / 30) % 2 == 0) return;
        Pose p = pose(tl, t, pt);
        List<Part> parts = rig(p);
        SCENE.object = 1;
        world = false;
        for (Part q : parts) {
            if (tl.ending() == Ending.EYE && !SeraphEndings.pullPart(tl, t, q, q.index)) continue;
            drawPart(q);
        }
    }

    // ================================================================== the glyph (a vanilla beacon)

    static final class Beacon {
        float x, y, z, scale = 1f, obsidian, squash = 1f;
        float[] X = {1, 0, 0}, Y = {0, 1, 0}, Z = {0, 0, 1};
        int glass = -1;
        int cracks;
    }

    private static final int[][] BASE_UV = {{2, 13, 12, 3}, {2, 13, 12, 3}, {2, 2, 12, 12}, {2, 2, 12, 12}, {2, 13, 12, 3}, {2, 13, 12, 3}};
    private static final int[][] CORE_UV = {{3, 2, 10, 11}, {3, 2, 10, 11}, {3, 3, 10, 10}, {3, 3, 10, 10}, {3, 2, 10, 11}, {3, 2, 10, 11}};
    static final int[] FULL = {0, 0, 16, 16};
    static final int[][] FULL6 = {FULL, FULL, FULL, FULL, FULL, FULL};

    /** A point of the beacon's own model (block px, 0..16) in the world. */
    static float[] beaconAt(Beacon b, float bx, float by, float bz) {
        float s = b.scale, ox = (bx - 8f) * s, oy = (by - 8f) * s * b.squash, oz = (bz - 8f) * s;
        return new float[]{b.x + b.X[0] * ox + b.Y[0] * oy + b.Z[0] * oz, b.y + b.X[1] * ox + b.Y[1] * oy + b.Z[1] * oz,
                b.z + b.X[2] * ox + b.Y[2] * oy + b.Z[2] * oz};
    }

    /** The beacon: obsidian base, the core, the glass shell (cutout), and a stained wash in the colour of the moment. */
    static void drawBeacon(Beacon b) {
        float s = b.scale, q = b.squash;
        float[] base = beaconAt(b, 8f, 1.55f, 8f), core = beaconAt(b, 8f, 8.5f, 8f);
        boolean obs = b.obsidian > 0.5f;
        world = true;
        SCENE.object = 2;
        box(base[0], base[1], base[2], b.X, b.Y, b.Z, 6f * s, 1.45f * s * q, 6f * s, S_OBSIDIAN, BASE_UV, 1, 1, 1, 0f, true, -1, null);
        float cr = 1f, cg = 1f, cb = 1f;
        if (b.glass >= 0 && !obs) {
            cr = 0.55f + 0.45f * (b.glass >> 16 & 255) / 255f;
            cg = 0.55f + 0.45f * (b.glass >> 8 & 255) / 255f;
            cb = 0.55f + 0.45f * (b.glass & 255) / 255f;
        }
        box(core[0], core[1], core[2], b.X, b.Y, b.Z, 5f * s, 5.5f * s * q, 5f * s, obs ? S_OBSIDIAN : S_BEACON, CORE_UV, cr, cg, cb,
                obs ? 0f : 0.3f, true, -1, null);
        float hs = 8f * s;
        if (obs) {
            // A bust's glyph turns to plain obsidian.
            box(b.x, b.y, b.z, b.X, b.Y, b.Z, hs, hs * q, hs, S_OBSIDIAN, FULL6, 0.85f, 0.8f, 0.9f, 0f, true, -1, null);
            return;
        }
        int glassRgb = b.glass >= 0 ? b.glass : 0xFFFFFF;
        float gr = (glassRgb >> 16 & 255) / 255f, gg = (glassRgb >> 8 & 255) / 255f, gb = (glassRgb & 255) / 255f;
        boolean cracked = b.cracks > 0 && has(S_CRACK);
        box(b.x, b.y, b.z, b.X, b.Y, b.Z, hs, hs * q, hs, S_GLASS, FULL6, 0.6f + 0.4f * gr, 0.6f + 0.4f * gg, 0.6f + 0.4f * gb, 0.15f,
                true, cracked ? S_CRACK : -1, cracked ? FULL6 : null);
        world = false;
        if (b.glass >= 0) {
            // The stained glass: a wash of its colour over each face, translucent.
            washBox(b.x, b.y, b.z, b.X, b.Y, b.Z, hs * 1.002f, hs * q * 1.002f, hs * 1.002f, glassRgb, luma(glassRgb) < 0.12f ? 0.8f : 0.55f);
        }
    }

    /** A box's front faces as translucent washes of one colour (stained glass). */
    static void washBox(float cx, float cy, float cz, float[] X, float[] Y, float[] Z, float hx, float hy, float hz, int rgb, float alpha) {
        float[][] axes = {X, Y, Z};
        float[] half = {hx, hy, hz};
        for (int axis = 0; axis < 3; axis++) {
            for (int sign = 1; sign >= -1; sign -= 2) {
                float[] n = axes[axis];
                float nx = n[0] * sign, ny = n[1] * sign, nz = n[2] * sign;
                float facing = -ny * ChopScene.sp + (-nx * ChopScene.sy + nz * ChopScene.cy) * ChopScene.cp;
                if (facing <= 0.01f) continue;
                int ua = axis == 1 ? 0 : (axis == 0 ? 2 : 0), va = axis == 1 ? 2 : 1;
                float[] U = axes[ua], V = axes[va];
                float uh = half[ua], vh = half[va];
                float fx0 = cx + nx * half[axis], fy0 = cy + ny * half[axis], fz0 = cz + nz * half[axis];
                float ox = fx0 - U[0] * uh - V[0] * vh, oy = fy0 - U[1] * uh - V[1] * vh, oz = fz0 - U[2] * uh - V[2] * vh;
                seeWorld(ox, oy, oz, U[0] * 2 * uh, U[1] * 2 * uh, U[2] * 2 * uh, V[0] * 2 * vh, V[1] * 2 * vh, V[2] * 2 * vh,
                        S_WHITE, 0, 0, 4, 4, rgb, alpha * ChopScene.sceneAlpha, 0);
            }
        }
    }

    static Beacon carriedBeacon(SeraphTimeline tl, long t, long pt) {
        Beacon b = new Beacon();
        b.glass = tl.glassRgb(t);
        Pose p = pose(tl, t, pt);
        float[] g = rigTransform(p);
        float[] cm = CARRY_CENTRE;
        float[] pos = rigPoint(p, g, cm[0], FEET + 24f - cm[1], -cm[2]);
        float[] rw = mul(g, toWorld(CARRY_ROT));
        b.x = pos[0];
        b.y = pos[1];
        b.z = pos[2];
        b.X = col(rw, 0);
        b.Y = col(rw, 1);
        b.Z = col(rw, 2);
        b.scale = 0.5f;
        if (SeraphTimeline.throwK(t) > 0f) {
            // The hold: it shakes in its hands, harder as it charges.
            float k = liftK(t);
            b.x += 0.8f * k * (float) Math.sin(t * 0.09);
            b.y += 0.8f * k * (float) Math.cos(t * 0.07);
        }
        return b;
    }

    /** The glyph: in its hands, in flight, or landed. */
    static void beacon(SeraphTimeline tl, long t, long pt) {
        float tk = SeraphTimeline.throwK(t);
        if (t < SeraphTimeline.APPEAR - 300 || !tl.seraphShown(Math.min(t, SeraphTimeline.REVEAL - 1)) && t < SeraphTimeline.REVEAL) return;
        if (tk < 0.5f) {
            if (!tl.seraphShown(t)) return;
            drawBeacon(carriedBeacon(tl, t, pt));
            return;
        }
        Beacon b = landedBeacon(tl, t);
        if (b != null) drawBeacon(b);
    }

    /** The thrown glyph: a high arc from its hands, turning, growing to a full block; landed, it squashes and settles. */
    static Beacon landedBeacon(SeraphTimeline tl, long t) {
        Beacon b = new Beacon();
        b.glass = tl.glassRgb(t);
        if (t < SeraphTimeline.REVEAL) {
            float k = (t - SeraphTimeline.RELEASE) / (float) SeraphTimeline.FLIGHT_MS;
            k = Math.max(0f, Math.min(1f, k));
            float[] from = carryPoint(tl, SeraphTimeline.RELEASE, SeraphTimeline.RELEASE);
            float gx = BX, gy = FEET + 8f, gz = BZ;
            // Fast off the hands, hanging at the top, falling hard: a real throw's timing.
            float along = k * (2f - k) * 0.5f + k * k * 0.5f;
            b.x = from[0] + (gx - from[0]) * along;
            b.z = from[2] + (gz - from[2]) * along;
            b.y = from[1] + (gy - from[1]) * k * k + 16f * (float) Math.sin(Math.PI * k) * (1f - 0.25f * k);
            b.scale = 0.5f + 0.5f * ease(k * 1.6f);
            float[] r = mul(ry(2.6f * k), rx(1.1f * (1f - k) * (float) Math.sin(Math.PI * k) + 0.2f));
            b.X = col(r, 0);
            b.Y = col(r, 1);
            b.Z = col(r, 2);
            return b;
        }
        if (!tl.beaconStands(t)) return null;
        b.x = BX;
        b.y = FEET + 8f;
        b.z = BZ;
        float[] yaw = ry(Math.toRadians(-12));
        b.X = col(yaw, 0);
        b.Y = col(yaw, 1);
        b.Z = col(yaw, 2);
        b.glass = tl.drop().lands.rgb;
        // Landed hard: squashed, then springing back.
        long land = t - SeraphTimeline.REVEAL;
        if (land < 260) {
            float k = land / 260f;
            b.squash = 1f - 0.22f * (float) Math.exp(-k * 4f) * (float) Math.cos(k * 9f);
            b.y = FEET + 8f * b.squash;
        }
        float bust = tl.bust(t);
        if (bust >= 0f) b.obsidian = ease((t - SeraphTimeline.B_DEAD) / 200f);
        b.cracks = tl.eyeCracks(t);
        if (b.cracks > 0) texture(S_CRACK, SeraphArt.cracks(b.cracks, tl.seed(), 0xC060FF), 16, 16);
        if (tl.ending() == Ending.WINGS) b.glass = mix(b.glass, SeraphTimeline.BYZANTIUM, tl.deepen(t));
        return b;
    }

    // ================================================================== the glyph's beams

    /** The edge drawn round a black beam, so the bust's tell shows against the night. */
    static final int BLACK_RIM = 0x9A5CF0;

    static int beamColour(SeraphTimeline tl, long t) {
        int rgb = tl.drop().lands.rgb;
        if (tl.ending() == Ending.WINGS) rgb = mix(rgb, SeraphTimeline.BYZANTIUM, tl.deepen(t));
        return rgb;
    }

    /** The beam where the glyph landed - the answer, all the way up. A bust's chokes and sputters. */
    static void landedBeam(SeraphTimeline tl, long t, long pt) {
        float beam = tl.beam(t);
        if (beam <= 0.01f) return;
        int rgb = beamColour(tl, t);
        float bottom = FEET + 16f, top = bottom + 420f * beam;
        float wid = tl.beamWidth(t);
        float scroll = -pt / 25f;
        boolean black = rgb == Glass.BLACK.rgb;
        float a = ChopScene.sceneAlpha;
        if (black) {
            // The bust's beam: solid black with a bright purple edge (the texture tinted black read as a ladder).
            beam(S_BEAM, BX, bottom, BZ, BX, top, BZ, 4.6f * wid, 6.4f, scroll * 0.5f, BLACK_RIM, 0.35f * a, 0);
            beam(S_WHITE, BX, bottom, BZ, BX, top, BZ, 2.4f * wid + 0.6f, 20f, 0f, BLACK_RIM, 0.95f * a, 0);
            beam(S_WHITE, BX, bottom, BZ, BX, top, BZ, 2.4f * wid, 20f, 0f, 0x0C0810, a, 0);
            return;
        }
        beam(S_BEAM, BX, bottom, BZ, BX, top, BZ, 4.6f * wid, 6.4f, scroll * 0.5f, rgb, 0.25f * a, 0);
        beam(S_WHITE, BX, bottom, BZ, BX, top, BZ, 2.0f * wid, 20f, 0f, rgb, 0.75f * a, 0);
        beam(S_BEAM, BX, bottom, BZ, BX, top, BZ, 2.4f * wid, 6.4f, scroll, mix(rgb, 0xFFFFFF, 0.15f), a, 0);
    }

    // ================================================================== the pillars and the End Crystals

    /**
     * A block's half-size: the pillars are whole blocks, as Hellion's are, and like Hellion's a little smaller than the
     * creature's own scale, so the crystals sit at its head's height and stay in the shot.
     */
    static final float BLOCK = 6f;
    static final int PILLAR_BLOCKS = 2;

    /**
     * How far out the pillars stand, like Hellion's: along the camera's own sideways, well clear of the Seraph's dodges,
     * and within about two thirds of the screen's half-width so they never leave it (the user, 2026-11-08: further
     * back, not as close to the camera).
     */
    static float pillarX(int w, int h) {
        float halfW = w / (2f * baseSize(Math.max(1, h)));
        return Math.max(26f, Math.min(42f, halfW * 0.6f));
    }

    private static final float PILLAR_COS = (float) Math.cos(Math.toRadians(YAW0)), PILLAR_SIN = (float) Math.sin(Math.toRadians(YAW0));
    /** Both pillars stand this far behind the Seraph's line. */
    static final float PILLAR_BACK = 14f;
    /**
     * Both pillars shifted along the camera's sideways so they stand even about the middle of the shot whether it is on
     * the Seraph or, after the reveal, on the drop in front of it (whose spot is that far over on screen).
     */
    static final float PILLAR_SHIFT = (BX * (float) Math.cos(Math.toRadians(YAW0)) + BZ * (float) Math.sin(Math.toRadians(YAW0))) / 2f
            + PILLAR_BACK * (float) Math.sin(Math.toRadians(YAW0));

    /** The foot of pillar {@code side} (-1 left, 1 right). */
    static float[] pillarAt(int side) {
        float px = side * pillarX(screenW, screenH) + PILLAR_SHIFT;
        return new float[]{px * PILLAR_COS, FEET, px * PILLAR_SIN - PILLAR_BACK};
    }

    /** The top of a pillar, where the crystal's base sits. */
    static float pillarTop() {
        return FEET + BLOCK * 2 * PILLAR_BLOCKS;
    }

    static final int[][] CRYSTAL_UV = scale2(uv(0, 0, 8, 8, 8, false)), CORE_CUBE_UV = scale2(uv(32, 0, 8, 8, 8, false)),
            CRYSTAL_BASE_UV = scale2(uv(0, 16, 12, 4, 12, false));

    static int[][] scale2(int[][] r) {
        int[][] o = new int[r.length][];
        for (int i = 0; i < r.length; i++) o[i] = new int[]{r[i][0] * 2, r[i][1] * 2, r[i][2] * 2, r[i][3] * 2};
        return o;
    }

    /** Where a crystal's heart is now (it bobs, as vanilla's does). */
    static float[] crystalAt(int side, long pt) {
        float[] p = pillarAt(side);
        float age = pt / 50f + (side > 0 ? 17f : 0f);
        float bob = 2.5f * (float) Math.sin(age * 0.2f);
        return new float[]{p[0], pillarTop() + 5f + 11f + bob, p[2]};
    }

    /** The pillars rise out of the ground as the scene opens. */
    static float pillarLift(long t) {
        return (1f - ease((t - 100) / 500f)) * 70f;
    }

    static void pillars(SeraphTimeline tl, long t, long pt) {
        float lift = pillarLift(t);
        if (lift >= 69f) return;
        float blow = tl.crystalsBlow(t), dim = Math.max(0f, tl.crystalsDim(t));
        for (int side = -1; side <= 1; side += 2) {
            float[] foot = pillarAt(side);
            int id = side < 0 ? 3 : 4;
            world = true;
            SCENE.object = id;
            // Obsidian, whole blocks, standing on the ground.
            for (int row = 0; row < PILLAR_BLOCKS; row++) {
                float y = FEET + BLOCK + row * BLOCK * 2 - lift;
                float[] pp = SeraphEndings.pullPoint(tl, t, SeraphEndings.blockIndex(side, row), new float[]{foot[0], y, foot[2]});
                if (pp == null) continue;
                float[] r = ry(pp[4]);
                box(pp[0], pp[1], pp[2], col(r, 0), col(r, 1), col(r, 2), BLOCK * pp[3], BLOCK * pp[3], BLOCK * pp[3], S_OBSIDIAN, FULL6,
                        0.92f, 0.9f, 0.98f, 0f, true, -1, null);
            }
            // The crystal's own base (vanilla's plinth), three quarters of vanilla's size, as the crystal is.
            float by = pillarTop() + 2.5f - lift;
            float[] pb = SeraphEndings.pullPoint(tl, t, SeraphEndings.blockIndex(side, PILLAR_BLOCKS), new float[]{foot[0], by, foot[2]});
            if (pb != null) {
                float[] r = ry(pb[4]);
                box(pb[0], pb[1], pb[2], col(r, 0), col(r, 1), col(r, 2), 7.5f * pb[3], 2.5f * pb[3], 7.5f * pb[3], S_CRYSTAL, CRYSTAL_BASE_UV,
                        1, 1, 1, 0f, true, -1, null);
            }
            if (blow >= 0f) continue;
            float[] ctr = crystalAt(side, pt);
            ctr[1] -= lift;
            float shrink = 1f;
            if (tl.ending() == Ending.EYE) {
                float[] pulled = SeraphEndings.pullPoint(tl, t, SeraphEndings.crystalIndex(side), ctr);
                if (pulled == null) continue;
                ctr = new float[]{pulled[0], pulled[1], pulled[2]};
                shrink = pulled[3];
            }
            float age = pt / 50f + (side > 0 ? 17f : 0f);
            double spin = Math.toRadians(age * 3f);
            float s45 = (float) Math.sin(Math.PI / 4);
            float[] diag = axisAngle(s45, 0, s45, Math.toRadians(60));
            float[] outer = mul(ry(spin), diag);
            float[] inner = mul(outer, mul(diag, ry(spin)));
            float[] cube = mul(inner, mul(diag, ry(spin)));
            float[][] rots = {toWorld(cube), toWorld(inner), toWorld(outer)};
            float[] halves = {6f * 0.765625f * shrink, 6f * 0.875f * shrink, 6f * shrink};
            int[][][] uvs = {CORE_CUBE_UV, CRYSTAL_UV, CRYSTAL_UV};
            // Crystals glow and carry no outline (their glass is cutout lines); a bust's go dark.
            SCENE.object = ModelRaster.INKLESS + (side < 0 ? 1 : 2);
            float lit = 1f - 0.55f * dim;
            // Christmas: baubles - the glass red on the left and gold on the right, with a cap and its loop on top.
            boolean xmas = com.butcher.Seasonal.christmas();
            float[] glass = !xmas ? new float[]{1f, 1f, 1f} : side < 0 ? new float[]{1f, 0.32f, 0.3f} : new float[]{1f, 0.8f, 0.3f};
            for (int k = 0; k < 3; k++) {
                float[] r = rots[k];
                float hs = halves[k];
                box(ctr[0], ctr[1], ctr[2], col(r, 0), col(r, 1), col(r, 2), hs, hs, hs, S_CRYSTAL, uvs[k],
                        lit * glass[0], lit * glass[1], lit * glass[2], (k == 0 ? 0.25f : 0.1f) * (1f - dim), k == 0, -1, null);
            }
            if (xmas) {
                SCENE.object = id;
                float cs = shrink, top = ctr[1] + 9.4f * cs;
                box(ctr[0], top + 1.2f * cs, ctr[2], I3X, I3Y, I3Z, 2.4f * cs, 1.2f * cs, 2.4f * cs, S_WHITE, FULL6,
                        0.86f * lit, 0.72f * lit, 0.34f * lit, 0f, true, -1, null);
                box(ctr[0], top + 3.2f * cs, ctr[2], I3X, I3Y, I3Z, 0.5f * cs, 0.8f * cs, 1.4f * cs, S_WHITE, FULL6,
                        0.7f * lit, 0.6f * lit, 0.3f * lit, 0f, true, -1, null);
            }
        }
        world = false;
    }

    static final float[] I3X = {1, 0, 0}, I3Y = {0, 1, 0}, I3Z = {0, 0, 1};

    /** Where the crystals' beams go: the glyph in its hands, then on the ground. */
    static float[] beamTarget(SeraphTimeline tl, long t, long pt) {
        if (SeraphTimeline.throwK(t) >= 0.5f) return new float[]{BX, FEET + 8f, BZ};
        Beacon b = carriedBeacon(tl, t, pt);
        return new float[]{b.x, b.y, b.z};
    }

    static void crystalBeams(SeraphTimeline tl, long t, long pt) {
        if (t < SeraphTimeline.TELEPORT_IN + 250) return;
        float a = ease((t - SeraphTimeline.TELEPORT_IN - 250) / 300f);
        if (tl.crystalsBlow(t) >= 0f) return;
        if (!tl.drop().win() && t >= SeraphTimeline.REVEAL) a *= 1f - ease((t - SeraphTimeline.REVEAL - 60) / 120f);
        if (tl.ending() == Ending.JACKPOT && t >= SeraphTimeline.J_VANISH) a *= 1f - ease((t - SeraphTimeline.J_VANISH) / 200f);
        float wide = 1f + 0.5f * SeraphTimeline.hit(t);
        if (a < 0.02f) return;
        int beamRgb = 0xF0D8FF;
        if (tl.ending() == Ending.WINGS) beamRgb = mix(beamRgb, 0x9A9A9A, tl.grey(t));
        float[] to = beamTarget(tl, t, pt);
        float cell = unitFor(screenH) / ChopScene.size;
        float alpha = a * ChopScene.sceneAlpha;
        for (int side = -1; side <= 1; side += 2) {
            float taken = tl.ending() == Ending.EYE ? SeraphEndings.crystalTaken(tl, t, side) : 0f;
            if (taken >= 1f) continue;
            alpha = a * ChopScene.sceneAlpha * (1f - taken);
            float[] from = crystalAt(side, pt);
            from[1] -= pillarLift(t);
            beam(S_WHITE, from[0], from[1], from[2], to[0], to[1], to[2], cell * wide, 20f, 0f, mix(beamRgb, 0xA040F0, 0.55f), 0.4f * alpha, 0);
            beam(S_WHITE, from[0], from[1], from[2], to[0], to[1], to[2], 0.5f * cell * wide, 20f, 0f, beamRgb, 0.8f * alpha, 0);
            beam(S_CRYSTAL_BEAM, from[0], from[1], from[2], to[0], to[1], to[2], 1.5f * cell * wide, 80f, -pt / 20f, beamRgb, 0.7f * alpha, 0);
        }
    }

    // ================================================================== behind everything: the void creeping in

    private static ThawFrost voidCreep;
    private static long voidSeed = Long.MIN_VALUE;

    /**
     * The void creeping in from the screen's edges, the Thaw's frost in the End's colours (the user, 2026-11-08: the
     * Vanguard's style as far as it goes): a little as the scene opens, a step with each hit, catching the hit's colour,
     * racing in the hold. At the landing it shatters on a win and drains away on a bust. The same on every run before it.
     */
    static void creep(CrystalVeins.Fill back, SeraphTimeline tl, long t, int w, int h) {
        if (voidCreep == null || voidSeed != tl.seed()) {
            voidCreep = new ThawFrost(tl.seed(), VOID_SHADES, SeraphScene::unitFor);
            voidSeed = tl.seed();
        }
        ThawFrost.End end = ThawFrost.End.NONE;
        float endT = 0f;
        if (t >= SeraphTimeline.REVEAL) {
            end = tl.drop().win() ? ThawFrost.End.SHATTER : ThawFrost.End.MELT;
            endT = Math.min(1f, (t - SeraphTimeline.REVEAL) / (tl.drop().win() ? 900f : 700f));
            if (endT >= 1f) return;
        }
        voidCreep.draw(back::fill, w, h, SeraphTimeline.creep(t), t >= SeraphTimeline.REVEAL ? tl.drop().lands.rgb : tl.glassRgb(t),
                SeraphTimeline.creepGlint(t), end, endT, ChopScene.sceneAlpha);
    }

    /** The End's portal particles drifting up everywhere, and the swirl it blinks in from. */
    static void particles(CrystalVeins.Fill back, SeraphTimeline tl, long t, long pt, int h) {
        float g = unitFor(h);
        float a = ChopScene.sceneAlpha * ease(t / 400f);
        int[] cols = {0x8A2BE2, 0xB866F0, 0x5A1E8C, 0xE0B0FF, 0x6E2BB8};
        float grey = tl.grey(t);
        if (grey > 0f) for (int i = 0; i < cols.length; i++) cols[i] = mix(cols[i], 0x8A8A90, grey * (1f - tl.paint(t)));
        Random r = new Random(tl.seed() * 11 + 3);
        float sec = pt / 1000f;
        for (int i = 0; i < 80; i++) {
            float x = (r.nextFloat() - 0.5f) * 150f, z = -30f + (r.nextFloat() - 0.5f) * 50f, y0 = FEET - 20f + r.nextFloat() * 90f;
            float speed = 6f + 10f * r.nextFloat(), ph = r.nextFloat();
            float life = (sec * speed / 90f + ph) % 1f;
            float y = y0 + life * 60f;
            x += 3f * (float) Math.sin(sec * 1.5f + i);
            ChopScene.project(x, y, z);
            float al = a * (float) Math.sin(Math.PI * life) * 0.8f;
            if (al < 0.03f) continue;
            back.fill(sn(ChopScene.P[0]), sn(ChopScene.P[1]), g, g, (Math.round(al * 255) << 24) | cols[i % cols.length]);
        }
    }

    // ================================================================== in front: the pixel effects

    static void effects(ChopScene.Canvas c, CrystalVeins.Fill layer, SeraphTimeline tl, long t, long pt, int w, int h) {
        float g = unitFor(h);
        float a = ChopScene.sceneAlpha;
        // The teleport in: the swirl closing in, then a burst.
        if (t < SeraphTimeline.TELEPORT_IN + 500) swirl(layer, t, 0f, g);
        // Each dodge: a burst where it was and where it lands.
        for (int k = 0; k < SeraphTimeline.DODGE_STEPS.length; k++) {
            long at = SeraphTimeline.STEPS[SeraphTimeline.DODGE_STEPS[k]];
            float from = k == 0 ? 0f : SeraphTimeline.DODGE_X[k - 1];
            burst(layer, t - at, from, 0f, g, 30 + k);
            burst(layer, t - at, SeraphTimeline.DODGE_X[k], 0f, g, 40 + k);
        }
        // The hits: magenta sparks off the shield.
        float hit = SeraphTimeline.hit(t);
        if (hit > 0.05f && t < SeraphTimeline.HANG + 150) {
            int k = SeraphTimeline.step(t);
            Random r = new Random(tl.seed() * 3 + k);
            ChopScene.project(SeraphTimeline.seraphX(t), FEET + 32f, 6f);
            float ox = ChopScene.P[0], oy = ChopScene.P[1];
            float s = 1f - hit;
            for (int i = 0; i < 14; i++) {
                double ang = r.nextFloat() * Math.PI * 2;
                float sp = h * (0.04f + 0.06f * r.nextFloat());
                layer.fill(sn((ox + (float) Math.cos(ang) * sp * s)), sn((oy + (float) Math.sin(ang) * sp * s)),
                        g, g, ChopScene.alpha(hit * a) | (i % 3 == 0 ? 0xFFFFFF : 0xFF55FF));
            }
        }
        // The hold: the glyph's colour sparking off it as it charges.
        if (t >= SeraphTimeline.THROW && t < SeraphTimeline.RELEASE) {
            float[] cp = carryPoint(tl, t, pt);
            ChopScene.project(cp[0], cp[1], cp[2]);
            float ox = ChopScene.P[0], oy = ChopScene.P[1];
            Random r = new Random(tl.seed() * 7 + (t / 60));
            int rgb = tl.glassRgb(t);
            for (int i = 0; i < 10; i++) {
                double ang = r.nextFloat() * Math.PI * 2;
                float rr = h * (0.03f + 0.05f * r.nextFloat()) * liftK(t);
                layer.fill(sn((ox + (float) Math.cos(ang) * rr)), sn((oy + (float) Math.sin(ang) * rr)), g, g,
                        ChopScene.alpha(0.85f * a) | (i % 3 == 0 ? 0xFFFFFF : rgb));
            }
        }
        if (t < SeraphTimeline.REVEAL) return;
        long land = t - SeraphTimeline.REVEAL;
        // The landing: dust kicked out along the ground both ways, and a ring of the true colour.
        if (land < 700) {
            float k = land / 700f;
            Random r = new Random(tl.seed() * 41 + 2);
            for (int i = 0; i < 40; i++) {
                double ang = r.nextFloat() * Math.PI * 2;
                float dist = (6f + 22f * r.nextFloat()) * (1f - (1f - k) * (1f - k));
                ChopScene.project(BX + (float) Math.cos(ang) * dist, FEET + 1f + 5f * r.nextFloat() * k, BZ + (float) Math.sin(ang) * dist * 0.6f);
                float s = g * (1 + (i % 3 == 0 ? 1 : 0));
                layer.fill(sn(ChopScene.P[0]), sn(ChopScene.P[1]), s, s,
                        ChopScene.alpha(0.8f * (1f - k) * a) | (i % 2 == 0 ? 0x4A3C5A : 0x6E6478));
            }
            if (land < 420) {
                float rk = land / 420f;
                int rgb = tl.drop().win() ? tl.drop().lands.rgb : BLACK_RIM;
                for (int i = 0; i < 48; i++) {
                    double ang = i / 48.0 * Math.PI * 2;
                    float rr = 30f * ease(rk);
                    ChopScene.project(BX + (float) Math.cos(ang) * rr, FEET + 0.5f, BZ + (float) Math.sin(ang) * rr * 0.6f);
                    layer.fill(sn(ChopScene.P[0]), sn(ChopScene.P[1]), g * 2, g,
                            ChopScene.alpha((1f - rk) * a) | (i % 2 == 0 ? rgb : mix(rgb, 0xFFFFFF, 0.5f)));
                }
            }
        }
        // A bust: the beam's sputter throws sparks, then the Seraph blinks away.
        if (!tl.drop().win()) {
            long sp = t - SeraphTimeline.B_SPUTTER;
            if (sp >= 0 && sp < 400) {
                Random r = new Random(tl.seed() * 61 + 5);
                ChopScene.project(BX, FEET + 22f, BZ);
                float ox = ChopScene.P[0], oy = ChopScene.P[1];
                for (int i = 0; i < 16; i++) {
                    float k = sp / 400f;
                    double ang = Math.PI * (1.1 + 0.8 * r.nextFloat());
                    float rr = h * (0.02f + 0.08f * r.nextFloat()) * k;
                    layer.fill(sn((ox + (float) Math.cos(ang) * rr)), sn((oy + (float) Math.sin(ang) * rr + h * 0.1f * k * k)),
                            g, g, ChopScene.alpha((1f - k) * a) | (i % 2 == 0 ? BLACK_RIM : 0x2A1840));
                }
            }
            burst(layer, t - SeraphTimeline.B_BLINK, SeraphTimeline.seraphX(SeraphTimeline.REVEAL), 0f, g, 50);
            // Christmas: coal out of the dead beacon, onto the end stone in front of it.
            ChopScene.project(BX, FEET, BZ + 6f);
            float floor = ChopScene.P[1];
            ChopScene.project(BX, FEET + 4f, BZ);
            Coal.burst(layer::fill, ChopScene.P[0], ChopScene.P[1], floor, g, sp, tl.seed() + 19, a);
            return;
        }
        // A win's glass bursting where the glyph stood (the plain win and the jackpot): pixel shards, no glow.
        if (tl.ending() == Ending.PLAIN || tl.ending() == Ending.JACKPOT) shards(layer, tl, t - SeraphTimeline.SHATTER, tl.drop().lands.rgb, g, h);
        // The crystals exploding: vanilla's explosion, in pixels - puffs of white and grey that swell and rise.
        float blow = tl.crystalsBlow(t);
        if (blow >= 0f && blow < 1f) {
            for (int side = -1; side <= 1; side += 2) {
                float[] ctr = crystalAt(side, tl.phys(t));
                explosion(layer, ctr, blow, g, h, tl.seed() * 13 + side);
            }
        }
        // The death poof: vanilla's white smoke along the fallen body.
        long poof = t - SeraphTimeline.POOF;
        if (tl.death(t) >= 0f && poof >= 0 && poof < 700) {
            float k = poof / 700f;
            Random r = new Random(tl.seed() * 17 + 9);
            float x0 = SeraphTimeline.seraphX(SeraphTimeline.REVEAL);
            for (int i = 0; i < 34; i++) {
                float along = r.nextFloat() * 46f;
                ChopScene.project(x0 - along + (r.nextFloat() - 0.5f) * 6f, FEET + 2f + r.nextFloat() * 6f + 16f * k, (r.nextFloat() - 0.5f) * 8f);
                float s = g * (1 + r.nextInt(2) + (k > 0.4f ? 1 : 0));
                layer.fill(sn(ChopScene.P[0]), sn(ChopScene.P[1]), s, s,
                        (Math.round(a * 230 * (1f - k)) << 24) | (i % 3 == 0 ? 0xFFFFFF : i % 3 == 1 ? 0xD8D8D8 : 0xA8A8A8));
            }
        }
    }

    /** Glass shards bursting off the glyph, {@code since} ms ago: pixel slivers in its colour and white, falling. */
    static void shards(CrystalVeins.Fill layer, SeraphTimeline tl, long since, int rgb, float g, int h) {
        if (since < 0 || since >= 900) return;
        float k = since / 900f;
        Random r = new Random(tl.seed() * 5 + 1);
        ChopScene.project(BX, FEET + 8f, BZ);
        float ox = ChopScene.P[0], oy = ChopScene.P[1];
        for (int i = 0; i < 50; i++) {
            double ang = Math.PI * (1.0 + r.nextFloat());
            float sp = h * (0.08f + 0.2f * r.nextFloat());
            float x = ox + (float) Math.cos(ang) * sp * k * 1.3f, y = oy + (float) Math.sin(ang) * sp * k + h * 0.4f * k * k;
            int col = i % 4 == 0 ? 0xFFFFFF : (i % 4 == 1 ? 0x1E1428 : mix(rgb, 0xFFFFFF, 0.35f));
            float sw = g * (1 + i % 2), sh = g * (i % 3 == 0 ? 2 : 1);
            layer.fill(sn(x), sn(y), sw, sh, ChopScene.alpha((1f - ease((k - 0.5f) / 0.5f)) * ChopScene.sceneAlpha) | col);
        }
    }

    /** Vanilla's explosion in pixels: a white core that bursts into grey puffs, swelling, rising and thinning. */
    static void explosion(CrystalVeins.Fill layer, float[] at, float k, float g, int h, long seed) {
        ChopScene.project(at[0], at[1], at[2]);
        float ox = ChopScene.P[0], oy = ChopScene.P[1];
        Random r = new Random(seed);
        float a = ChopScene.sceneAlpha;
        for (int i = 0; i < 22; i++) {
            double ang = r.nextFloat() * Math.PI * 2;
            float rr = h * (0.03f + 0.13f * r.nextFloat()) * (1f - (1f - k) * (1f - k));
            float px = ox + (float) Math.cos(ang) * rr, py = oy + (float) Math.sin(ang) * rr * 0.8f - h * 0.05f * k;
            int cells = Math.max(1, Math.round((3 + r.nextInt(3)) * (0.6f + 0.6f * k)));
            int col = k < 0.15f ? 0xFFFFFF : i % 3 == 0 ? 0xE8E8E8 : i % 3 == 1 ? 0xB4B4B4 : 0x7E7E7E;
            float al = (1f - ease((k - 0.35f) / 0.65f)) * a;
            // A puff: a square with its corners cut, darker at the bottom - the explosion particle's own look.
            for (int dy = 0; dy < cells; dy++) {
                for (int dx = 0; dx < cells; dx++) {
                    if (cells > 2 && (dx == 0 || dx == cells - 1) && (dy == 0 || dy == cells - 1)) continue;
                    int cc = dy == cells - 1 ? mix(col, 0x404040, 0.35f) : col;
                    layer.fill(sn(px) + (dx - cells / 2) * g, sn(py) + (dy - cells / 2) * g, g, g,
                            (Math.round(al * 235) << 24) | cc);
                }
            }
        }
        // The crystal's own glass flying off in slivers.
        for (int i = 0; i < 16; i++) {
            double ang = r.nextFloat() * Math.PI * 2;
            float rr = h * (0.05f + 0.15f * r.nextFloat()) * k;
            layer.fill(sn((ox + (float) Math.cos(ang) * rr)), sn((oy + (float) Math.sin(ang) * rr + h * 0.15f * k * k)),
                    g, g, ChopScene.alpha((1f - k) * a) | (i % 2 == 0 ? 0xF0C8FF : 0xC060E0));
        }
    }

    static void swirl(CrystalVeins.Fill layer, long t, float cx, float g) {
        int[] cols = {0x8A2BE2, 0xB866F0, 0xE0B0FF};
        float k = t / (float) SeraphTimeline.TELEPORT_IN;
        if (k < 1f) {
            for (int i = 0; i < 40; i++) {
                double ang = i / 40.0 * Math.PI * 2 + k * 3;
                float rr = 40f * (1f - ease(k)) + 2f;
                ChopScene.project(cx + (float) Math.cos(ang) * rr, FEET + 10f + (i % 7) * 5f, (float) Math.sin(ang) * rr * 0.5f);
                layer.fill(sn(ChopScene.P[0]), sn(ChopScene.P[1]), g, g,
                        (Math.round(255 * ChopScene.sceneAlpha * k) << 24) | cols[i % 3]);
            }
        }
        burst(layer, t - SeraphTimeline.TELEPORT_IN, cx, 0f, g, 7);
    }

    /** A teleport burst at world (x, z), {@code since} ms ago: vanilla's portal particles, in pixels. */
    static void burst(CrystalVeins.Fill layer, long since, float cx, float cz, float g, int salt) {
        if (since < 0 || since > 500) return;
        float k = since / 500f;
        int[] cols = {0x8A2BE2, 0xB866F0, 0xE0B0FF, 0x5A1E8C};
        Random r = new Random(salt * 7919L);
        for (int i = 0; i < 36; i++) {
            float x = cx + (r.nextFloat() - 0.5f) * 10f, y = FEET + r.nextFloat() * 46f, z = cz + (r.nextFloat() - 0.5f) * 6f;
            float vx = (r.nextFloat() - 0.5f) * 30f, vy = (r.nextFloat() - 0.3f) * 20f;
            ChopScene.project(x + vx * k, y + vy * k, z);
            float a = ChopScene.sceneAlpha * (1f - k);
            layer.fill(sn(ChopScene.P[0]), sn(ChopScene.P[1]), g, g, (Math.round(a * 255) << 24) | cols[i % 4]);
        }
    }

    // ================================================================== the nametag

    static void nametag(ChopScene.Canvas c, SeraphTimeline tl, long t, int h) {
        if (t < SeraphTimeline.APPEAR - 200 || t >= SeraphTimeline.REVEAL) return;
        float a = ChopScene.sceneAlpha * ease((t - SeraphTimeline.APPEAR + 200) / 200f)
                * (1f - ease((t - SeraphTimeline.RELEASE) / (float) (SeraphTimeline.REVEAL - SeraphTimeline.RELEASE)));
        if (a < 0.03f) return;
        // Christmas: higher, over the Santa hat's tip (the creepy head lifts it to FEET + 59).
        ChopScene.project(SeraphTimeline.seraphX(t), FEET + (com.butcher.Seasonal.christmas() ? 62f : 54f), 0f);
        float ts = Math.min(1.2f, h / 300f);
        float x = ChopScene.P[0], y = ChopScene.P[1];
        String name = "Voidgloom Seraph", hits = SeraphTimeline.hitsLeft(t) + " Hits";
        float cw = 6f * ts, wTot = (name.length() + 1 + hits.length()) * cw;
        c.fill(x - wTot / 2f - 2f, y - 6f * ts, wTot + 4f, 11f * ts, ChopScene.alpha(0.45f * a));
        c.text(name, x - wTot / 2f + name.length() * cw / 2f, y, ts, ChopScene.alpha(a) | 0xAA00AA);
        c.text(hits, x + wTot / 2f - hits.length() * cw / 2f, y, ts,
                ChopScene.alpha(a) | (SeraphTimeline.hit(t) > 0.3f ? 0xFFFFFF : 0xFF55FF));
    }

    // ================================================================== the showcase

    /** Where the drop comes to rest, for the camera to centre on; null when there is no drop to show. */
    static float[] showTarget(SeraphTimeline tl) {
        if (!tl.drop().win()) return null;
        return switch (tl.ending()) {
            case EYE -> SeraphEndings.eyeRest();
            case WINGS -> SeraphEndings.dyeRest();
            default -> new float[]{BX, FEET + 34f, BZ};
        };
    }

    /** The drop rises out of the beam from the top of the glyph it stands in. */
    static float[] dropPoint(SeraphTimeline tl, long t) {
        float rise = tl.itemRise(t);
        return new float[]{BX, FEET + 16f + 18f * rise, BZ};
    }

    /**
     * The showcase, Hellion's way (the user, 2026-11-08): the drop big in the middle, pixel rays turning behind it in the
     * beam's colour and motes rising, the banner stamped, the name spelled out, the odds, the price counting up.
     */
    static void drop(ChopScene.Canvas c, SeraphTimeline tl, long t, int w, int h) {
        Ending e = tl.ending();
        float ts = Math.min(1.35f, h / 300f);
        if (e == Ending.EYE) {
            SeraphEndings.eyeWords(c, tl, t, w, h);
            return;
        }
        float x, y, size, grow;
        if (e == Ending.WINGS) {
            float[] p = SeraphEndings.dyePoint(tl, t);
            if (p == null) return;
            ChopScene.project(p[0], p[1], p[2]);
            x = ChopScene.P[0];
            y = ChopScene.P[1];
            grow = tl.dyeForm(t);
            size = h * 0.21f * grow;
        } else {
            if (tl.itemRise(t) <= 0f) return;
            float[] p = dropPoint(tl, t);
            ChopScene.project(p[0], p[1], p[2]);
            x = ChopScene.P[0];
            y = ChopScene.P[1];
            grow = Math.min(1f, 0.3f + tl.itemRise(t));
            size = h * (e == Ending.JACKPOT ? 0.2f : 0.17f) * grow;
        }
        int rgb = e == Ending.WINGS ? SeraphTimeline.BYZANTIUM : tl.drop().lands.rgb;
        float show = ease((t - tl.arrive() + 300) / 500f);
        if (show > 0f) {
            rays(c, x, y, h, t, show, rgb == Glass.WHITE.rgb ? 0xE8E0FF : rgb);
            motes(c, tl, t, x, y, w, h, show, rgb);
        }
        float yaw = 32f + 7f * (float) Math.sin(t / 700.0);
        // The dye bursts out of its orb spinning, and slows to the showcase's sway as it comes down.
        if (e == Ending.WINGS) yaw += 900f * (1f - ease((t - SeraphTimeline.W_FORM) / 1500f));
        float bob = (float) Math.sin(t / 520.0) * h * 0.006f * show;
        c.item(x, y + bob, size, ChopScene.sceneAlpha * Math.min(1f, grow * 2f), yaw);
        banner(c, tl, t, x, y - size * 0.62f - 12f * ts, h);
        labels(c, tl, t, x, y + size * 0.62f, h);
    }

    static void labels(ChopScene.Canvas c, SeraphTimeline tl, long t, float x, float below, int h) {
        float na = tl.nameAlpha(t) * ChopScene.sceneAlpha;
        float ts = Math.min(1.35f, h / 300f);
        if (na > 0.02f) c.name(x, below + 8f * ts, 1.6f * ts, ChopScene.alpha(na) | tl.drop().colour, tl.letters(t));
        float la = tl.lineAlpha(t) * ChopScene.sceneAlpha;
        if (la > 0.02f) {
            if (tl.drop().oneIn > 0) {
                c.text("1 in ~" + String.format("%,d", tl.drop().oneIn) + " tier IV bosses" + (nthNote == null ? "" : " · " + nthNote),
                        x, below + 22f * ts, ts, ChopScene.alpha(la) | 0xC8C8C8);
            }
            long price = tl.price();
            if (price > 0 && t >= tl.countStart()) {
                float k = Math.min(1f, (t - tl.countStart()) / (float) SeraphTimeline.COUNT_MS);
                long shown = Math.round(price * (1f - (1f - k) * (1f - k) * (1f - k)));
                c.text(String.format("%,d coins", shown), x, below + 35f * ts, 1.25f * ts, ChopScene.alpha(la) | 0xFFD84A);
                if (tl.priceSource() != null) c.text(tl.priceSource(), x, below + 45f * ts, 0.7f * ts, ChopScene.alpha(la) | 0x9A9A9A);
            }
        }
    }

    static void banner(ChopScene.Canvas c, SeraphTimeline tl, long t, float x, float y, int h) {
        if (!showBanner) return;
        float k = tl.bannerStamp(t);
        if (k <= 0f) return;
        float ts = Math.min(1.35f, h / 300f);
        float scale = ts * (1.5f + 1.4f * (1f - ease(k)));
        float a = Math.min(1f, k * 2.5f) * ChopScene.sceneAlpha;
        String word = bannerWord == null ? "PRAY TO RNGESUS DROP!" : bannerWord;
        int rgb = com.butcher.detect.HellionDrops.tierColour(word);
        c.text(word, x, y, scale, ChopScene.alpha(a) | rgb);
    }

    /** Pixel rays turning behind a drop in the beam's colour (Hellion's). */
    static void rays(ChopScene.Canvas c, float x, float y, int h, long t, float alpha, int rgb) {
        float u = Math.max(1f, Math.round(h / 180f));
        int n = 12;
        float turn = t / 2600f, len = h * 0.42f;
        for (int i = 0; i < n; i++) {
            float ang = turn + i * (float) Math.PI * 2f / n;
            float cs = (float) Math.cos(ang), sn = (float) Math.sin(ang);
            for (float r = h * 0.08f; r < len; r += u * 1.5f) {
                float fall = 1f - r / len;
                int col = i % 2 == 0 ? rgb : mix(rgb, 0xFFFFFF, 0.45f);
                square(c, x + cs * r, y + sn * r * 0.8f, u * (fall > 0.6f ? 2 : 1), u, ChopScene.alpha(alpha * ChopScene.sceneAlpha * fall * fall * 0.7f) | col);
            }
        }
    }

    /** Motes of the beam's colour rising round the drop for the whole showcase - something always moving. */
    static void motes(ChopScene.Canvas c, SeraphTimeline tl, long t, float x, float y, int w, int h, float show, int rgb) {
        float u = Math.max(1f, Math.round(h / 180f));
        Random r = new Random(tl.seed() * 71 + 1);
        float sec = (t - tl.arrive()) / 1000f;
        for (int i = 0; i < 36; i++) {
            float x0 = x + (r.nextFloat() - 0.5f) * w * 0.5f, speed = 0.18f + 0.25f * r.nextFloat(), ph = r.nextFloat();
            float life = (sec * speed + ph) % 1f;
            float px = x0 + (float) Math.sin(sec * 1.3f + i) * u * 3f, py = y + h * 0.3f - life * h * 0.55f;
            float a = show * ChopScene.sceneAlpha * (float) Math.sin(Math.PI * life) * 0.8f;
            square(c, px, py, u * (i % 4 == 0 ? 2 : 1), u, ChopScene.alpha(a) | (i % 3 == 0 ? 0xFFFFFF : mix(rgb, 0xFFFFFF, 0.3f)));
        }
    }

    // ================================================================== bits

    static void square(ChopScene.Canvas c, float x, float y, float s, float grid, int argb) {
        if ((argb >>> 24) < 4) return;
        c.fill(Math.round(x / grid) * grid - s / 2f, Math.round(y / grid) * grid - s / 2f, s, s, argb);
    }

    static int mix(int a, int b, float t) {
        t = Math.max(0f, Math.min(1f, t));
        int r = Math.round(((a >> 16) & 255) * (1 - t) + ((b >> 16) & 255) * t);
        int g = Math.round(((a >> 8) & 255) * (1 - t) + ((b >> 8) & 255) * t);
        int bl = Math.round((a & 255) * (1 - t) + (b & 255) * t);
        return (r << 16) | (g << 8) | bl;
    }

    static float luma(int rgb) {
        return ((rgb >> 16 & 255) * 0.3f + (rgb >> 8 & 255) * 0.59f + (rgb & 255) * 0.11f) / 255f;
    }
}
