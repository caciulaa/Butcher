package com.butcher.render;

import com.butcher.anim.SlayerTimeline;
import com.butcher.anim.SlayerTimeline.Ending;

import static com.butcher.anim.SlayerTimeline.clamp01;
import static com.butcher.anim.SlayerTimeline.ease;
import static com.butcher.anim.SlayerTimeline.easeIn;
import static com.butcher.anim.SlayerTimeline.easeOut;
import static com.butcher.render.SlayerFx.U;
import static com.butcher.render.SlayerFx.a;
import static com.butcher.render.SlayerFx.rnd;
import static com.butcher.render.SlayerFx.square;

/**
 * The Hunt - the Sven Packmaster's cutscene, on The Grave's and The Cocoon's clock ({@link SlayerTimeline}). The fight
 * is over before it starts: the Packmaster lies dead on its side in a moonlit clearing of the Hub's woods, in the
 * game's death puff - and its soul tears out of it, a wolf of blue flame, and bolts into the trees. The camera runs
 * after it from behind, down a path through the spruces, the pack's eyes opening in the dark on every beat while the
 * soul flickers (it is coming apart). At the end of the woods it leaps onto a rock under the moon, turns round to face
 * us and howls - and at the reveal it is caught: the drop, or nothing (the user: "the sven should die and then an
 * animation pursues"; "a chase through the woods, from behind and then he reaches the end turns around howls and the
 * drop/bust"). Everything before {@link SlayerTimeline#REVEAL} is the same for every outcome.
 *
 * <ul>
 *   <li><b>Bust</b>: it comes apart into blue embers mid-howl, a cloud goes over the moon, the eyes go out.</li>
 *   <li><b>A win</b>: it bursts into light in the drop's colour, and the drop comes out of it.</li>
 *   <li><b>The Overflux Capacitor</b> ({@link Ending#STORM}): clouds roll in over the moon as it howls, one bolt finds
 *       it, and the rock holds the charge - arcs crawl over it, the capacitor rises out of it.</li>
 *   <li><b>The Celeste Dye</b> ({@link Ending#MOON}): the moon turns celeste from its rim in as it howls at it, the soul
 *       goes up into the light, and the moon lets the dye down onto the rock.</li>
 * </ul>
 */
public final class SvenScene {
    private SvenScene() {}

    // ------------------------------------------------------------------ textures: the game's own, adopted at runtime
    public static final String WOLF = "sven_wolf", STONE = "sven_stone", ANDESITE = "sven_andesite", SPRUCE_LOG = "sven_spruce_log",
            SPRUCE_TOP = "sven_spruce_top", SPRUCE_LEAVES = "sven_spruce_leaves", BRICKS = "sven_bricks", MOSSY = "sven_mossy_bricks",
            CRACKED = "sven_cracked_bricks", FERN = "sven_fern", BONE = "sven_bone", CRIT = "sven_crit", HEART = "sven_damage",
            TOOTH = "sven_tooth", PUP = "sven_pup";
    /** The game's particles: the sword's sweep (eight frames), the puff a mob dies in (eight, large to small). */
    static final String SWEEP = "sven_sweep_", POOF = "sven_poof_";
    /** The Wolf Tooth as Hypixel's pack draws it: the teeth Sven drops wear it when the pack is loaded (the ghast tear else). */
    public static final String TOOTH_PACK = "hypixel_skyblock:textures/item/slayer/wolf/wolf_tooth.png";
    public static final String[] ADOPT;
    public static final String[] ADOPT_PATH;
    public static final int[][] ADOPT_SIZE;

    static {
        java.util.List<String> names = new java.util.ArrayList<>(java.util.List.of(WOLF, STONE, ANDESITE, SPRUCE_LOG, SPRUCE_TOP,
                SPRUCE_LEAVES, BRICKS, MOSSY, CRACKED, FERN, BONE, CRIT, HEART, TOOTH, PUP));
        java.util.List<String> paths = new java.util.ArrayList<>(java.util.List.of("textures/entity/wolf/wolf_angry.png",
                "textures/block/stone.png", "textures/block/andesite.png", "textures/block/spruce_log.png", "textures/block/spruce_log_top.png",
                "textures/block/spruce_leaves.png", "textures/block/stone_bricks.png", "textures/block/mossy_stone_bricks.png",
                "textures/block/cracked_stone_bricks.png", "textures/block/fern.png", "textures/item/bone.png",
                "textures/particle/critical_hit.png", "textures/particle/damage.png", "textures/item/ghast_tear.png",
                "textures/entity/wolf/wolf_angry.png"));
        java.util.List<int[]> sizes = new java.util.ArrayList<>(java.util.List.of(new int[]{64, 32}, new int[]{16, 16}, new int[]{16, 16},
                new int[]{16, 16}, new int[]{16, 16}, new int[]{16, 16}, new int[]{16, 16}, new int[]{16, 16}, new int[]{16, 16},
                new int[]{16, 16}, new int[]{16, 16}, new int[]{8, 8}, new int[]{8, 8}, new int[]{16, 16}, new int[]{64, 32}));
        for (int i = 0; i < 8; i++) {
            names.add(SWEEP + i);
            paths.add("textures/particle/sweep_" + i + ".png");
            sizes.add(new int[]{32, 32});
            names.add(POOF + i);
            paths.add("textures/particle/generic_" + i + ".png");
            sizes.add(new int[]{8, 8});
        }
        ADOPT = names.toArray(new String[0]);
        ADOPT_PATH = paths.toArray(new String[0]);
        ADOPT_SIZE = sizes.toArray(new int[0][]);
    }

    static final int CELESTE = 0x55FFFF, CELESTE_DEEP = 0x3FB8E0, VIOLET = 0xB45CFF, VIOLET_HOT = 0xE7C2FF;
    /** The moonlight on everything: a cold blue-white. */
    static final float MR = 0.74f, MG = 0.80f, MB = 0.95f;

    /** The soul: the game's wolf of blue flame. */
    static final int SOUL = 0x5FE6FF, SOUL_DEEP = 0x1E7FD6;
    /** The wolf's size: model units to the scene's (the game's 16 a block; a boss, so twice a wolf and more). */
    static final float WS = 0.62f;
    /** The way the body lies: at us and to the left, so we see its flank. */
    static final float[] FACING = {-0.55f, 0f, 0.83f};
    /** A block's size in the scene: the plot's tiles are 4, the props a little smaller so the wolf stays the thing. */
    static final float BLOCK = 2.2f;

    /**
     * The chase, on the clock: the soul tears out of the body from {@link #RISE}, bolts at {@link #BOLT}, runs the path
     * to the rock at its end by {@link #ARRIVE}, is up on it and turned round to us by {@link #TURNED}, howling from
     * {@link #HOWL}. The path runs from the body (z 0) away from us to {@link #END_Z}; the rock is {@link #ROCK_TOP} high.
     */
    public static final long RISE = 250, BOLT = 650, ARRIVE = 2650, UP = 2870, TURNED = 3120, HOWL = 3150;
    static final float END_Z = -64f, ROCK_TOP = BLOCK;
    /** Where it ends and the drop comes up: on the rock at the end of the woods. */
    static final float SPOT_X = 0f, SPOT_Y = ROCK_TOP + 0.6f, SPOT_Z = END_Z;

    // ------------------------------------------------------------------ the raster: one depth buffer for the models
    /** Texture slots in the rasters. The soul's and the star wolf's skins are made from the wolf's own at load. */
    static final int S_WOLF = 0, S_STONE = 1, S_ANDESITE = 2, S_LOG = 3, S_LOG_TOP = 4, S_LEAVES = 5, S_BRICKS = 6, S_MOSSY = 7,
            S_CRACKED = 8, S_FERN = 9, S_SOUL = 10, S_STAR = 11, S_SNOW = 12, S_SNOW_SIDE = 13, S_HAT = 14, S_WHITE = 15, S_SOUL_CEL = 16;
    /** The woods, the ruins, the rock and the body; the soul on its own (drawn whole, then faded - see-through, never inside out). */
    static final SvenRaster SCENE = new SvenRaster(450_000), GHOST = new SvenRaster(450_000), FX = new SvenRaster(450_000);
    public static final String KEY_SCENE = "sven_scene", KEY_GHOST = "sven_ghost", KEY_FX = "sven_fx";

    static {
        SvenRaster.texture(S_SNOW, argbOf(com.butcher.render.art.ChristmasArt.snow()), 16, 16);
        SvenRaster.texture(S_HAT, argbOf(com.butcher.render.art.ChristmasArt.santaHat()), 32, 32);
        SvenRaster.texture(S_SNOW_SIDE, snowSide(), 16, 16);
        int[] white = new int[16];
        java.util.Arrays.fill(white, 0xFFFFFFFF);
        SvenRaster.texture(S_WHITE, white, 4, 4);
    }

    /**
     * One of the game's textures for the rasters, by its {@link #ADOPT} name (the screen reads them through the
     * resource manager once, so a pack's are used; the preview from files). The wolf's also makes the soul's skin.
     */
    public static void rasterTexture(String name, int[] argb, int w, int h) {
        if (argb == null) return;
        int slot = switch (name) {
            case WOLF -> S_WOLF;
            case STONE -> S_STONE;
            case ANDESITE -> S_ANDESITE;
            case SPRUCE_LOG -> S_LOG;
            case SPRUCE_TOP -> S_LOG_TOP;
            case SPRUCE_LEAVES -> S_LEAVES;
            case BRICKS -> S_BRICKS;
            case MOSSY -> S_MOSSY;
            case CRACKED -> S_CRACKED;
            case FERN -> S_FERN;
            default -> -1;
        };
        if (slot < 0) return;
        if (slot == S_LEAVES) argb = solidLeaves(argb);
        SvenRaster.texture(slot, argb, w, h);
        if (slot == S_WOLF) {
            SvenRaster.texture(S_SOUL, flame(argb, false), w, h);
            SvenRaster.texture(S_SOUL_CEL, flame(argb, true), w, h);
            SvenRaster.texture(S_STAR, starSkin(argb, w, h), w, h);
        }
    }

    /** Whether the rasters have the game's textures yet (the screen reads them once). */
    public static boolean rasterReady() {
        return SvenRaster.has(S_WOLF) && SvenRaster.has(S_LEAVES);
    }

    static int[] argbOf(java.awt.image.BufferedImage img) {
        return img.getRGB(0, 0, img.getWidth(), img.getHeight(), null, 0, img.getWidth());
    }

    /** Leaves as the game's fast graphics draw them: the holes filled dark, so a tree is one solid crown. */
    static int[] solidLeaves(int[] src) {
        int[] out = src.clone();
        for (int i = 0; i < out.length; i++) if ((out[i] >>> 24) < 128) out[i] = 0xFF3A3A3A;
        return out;
    }

    /** The wolf's skin as blue flame: each texel's brightness onto a ramp, deep blue to white-hot; the eyes white. */
    static int[] flame(int[] src, boolean celeste) {
        int[] out = new int[src.length];
        int[] ramp = celeste ? new int[]{0x2A7FB8, 0x3FB8E0, 0x55FFFF, 0xB8FFFF, 0xFFFFFF} : new int[]{0x123E9C, 0x1E7FD6, 0x5FE6FF, 0xBFF6FF, 0xFFFFFF};
        for (int i = 0; i < src.length; i++) {
            int c = src[i];
            if ((c >>> 24) == 0) continue;
            int r = c >> 16 & 255, g = c >> 8 & 255, b = c & 255;
            float l = (r * 0.3f + g * 0.59f + b * 0.11f) / 255f;
            boolean eye = r > 150 && g < 90 && b < 90;
            float k = eye ? 1f : Math.min(0.999f, Math.max(0f, (l - 0.18f) / 0.75f));
            float pos = k * (ramp.length - 1);
            int lo = (int) pos;
            out[i] = 0xFF000000 | ChopScene.mix(ramp[lo], ramp[Math.min(ramp.length - 1, lo + 1)], pos - lo);
        }
        return out;
    }

    /** The star wolf's skin: the night sky - deep blue, dusted with stars - in the wolf's own shape; its eyes celeste. */
    static int[] starSkin(int[] src, int w, int h) {
        int[] out = new int[src.length];
        java.util.Random rng = new java.util.Random(77_301);
        for (int i = 0; i < src.length; i++) {
            int c = src[i];
            if ((c >>> 24) == 0) continue;
            int r = c >> 16 & 255, g = c >> 8 & 255, b = c & 255;
            boolean eye = r > 150 && g < 90 && b < 90;
            float l = (r * 0.3f + g * 0.59f + b * 0.11f) / 255f;
            int base = ChopScene.mix(0x0A1636, 0x1D3F86, Math.min(1f, l * 1.3f));
            float roll = rng.nextFloat();
            int col = eye ? 0xDFFFFF : roll < 0.05f ? 0xFFFFFF : roll < 0.1f ? CELESTE : roll < 0.16f ? 0x4F7BD0 : base;
            out[i] = 0xFF000000 | col;
        }
        return out;
    }

    /** Snow down a block's side: its top two rows white, a third ragged, nothing under. */
    static int[] snowSide() {
        int[] out = new int[256];
        java.util.Random rng = new java.util.Random(1213);
        int[] pal = {0xF6F8FC, 0xFFFFFF, 0xE8EEF6, 0xDCE4F0};
        for (int x = 0; x < 16; x++) {
            int deep = 2 + (rng.nextFloat() < 0.45f ? 1 : 0) + (rng.nextFloat() < 0.15f ? 1 : 0);
            for (int y = 0; y < deep; y++) out[y * 16 + x] = 0xFF000000 | pal[rng.nextInt(pal.length)];
        }
        return out;
    }

    public static void draw(ChopScene.Canvas c, SlayerTimeline tl, SlayerScene.Show show, long t, int w, int h) {
        long seed = tl.seed();
        long R = SlayerTimeline.REVEAL;
        long since = t - R;
        boolean win = tl.drop().win();
        Ending end = tl.ending();
        int rgb = tl.drop().colour;
        boolean celesteFight = win && end == Ending.MOON && since >= 0;
        float[] s = soul(t);
        // Which trees and ruins stand in this run - worked out once, from the whole of its camera (it moves the camera).
        plan(tl, w, h);
        screenW = w;
        screenH = h;
        // ---- the camera: on the body, then after the soul from behind and a little to its side, down the path; at the
        // end it settles and closes in. The Celeste Dye's fight runs a camera of its own.
        if (celesteFight) {
            CelesteFight.camera(tl, t, since, w, h);
        } else {
            huntCamera(tl, t, w, h);
        }
        standing = celesteFight ? fightStanding(since) : planHunt;
        float camZ = ChopScene.fz;

        // ---- no sky (0.4.40 - the user: "the background from sven can go all together", and no pixel art): the game,
        // dimmed, is behind the woods, as behind every other cutscene. The moon still lights the scene, and the Celeste
        // Dye's fight draws its own moon as light in the world (CelesteFight.moon).
        float celeste = end == Ending.MOON && since >= 0 ? clamp01(since / 1300f) : 0f;
        float cover = cloudCover(tl, t, since, win, end);
        float moonOn = 1f - (end == Ending.STORM ? 0.9f : 0.75f) * cover;

        // ---- the ground: the woods' own shadow under it, the clearing and the path, and what lies on them - the
        // soul's light, the moon's, the endings', and a shadow where each thing stands
        Polish.shadow(c, 0f, -0.1f, camZ - 8f, 50f, 40f, 0.8f);
        trail(c, seed, camZ);
        ground(c, tl, t, since, s, camZ, moonOn, win, end, rgb);
        if (celesteFight) CelesteFight.ground(c, tl, t, since, w, h);
        foregroundFlat(c, t);

        // ---- the models, into one depth buffer: the woods, the ruins, the rock, the body, the ferns
        SvenRaster.lights = 0;
        SvenRaster.keyR = MR * 0.72f;
        SvenRaster.keyG = MG * 0.72f;
        SvenRaster.keyB = MB * 0.72f;
        SvenRaster.light(-30f, 40f, camZ - 40f, 90f, ChopScene.mix(0x9FB6E0, CELESTE, celeste), 0.35f * moonOn + 0.25f * celeste);
        lights(tl, t, since, win, end, rgb, s);
        if (celesteFight) CelesteFight.lights(tl, t, since);
        float master = ChopScene.sceneAlpha;
        int scale = GraveEndings.rasterScale;
        boolean drew = false;
        SCENE.bind();
        if (SCENE.r.begin(0f, 0f, w, h, scale)) {
            drew = true;
            int id = 1;
            id = backdrop(SCENE, tl, t, id, w, h);
            id = rock(SCENE, tl, t, since, moonOn, id);
            id = woods(SCENE, t, camZ, id, w, h);
            if (t < CORPSE_GONE) corpse(SCENE, t, id++);
            if (celesteFight) id = CelesteFight.models(SCENE, tl, t, since, id);
            hat(SCENE, tl, t, since, s);
            ferns(SCENE, t, camZ);
            SCENE.r.object = 0;
            if (celesteFight) {
                // The star wolf is outlined in its own light, everything else in black.
                SCENE.r.inkObjects(inkPx(SCENE.r.scale), Integer.MIN_VALUE, CelesteFight.FOE_ID - 1);
                SCENE.r.inkRgb = CelesteFight.STAR_RIM;
                SCENE.r.inkObjects(inkPx(SCENE.r.scale), CelesteFight.FOE_ID, CelesteFight.FOE_ID);
            } else {
                SCENE.r.inkObjects(inkPx(SCENE.r.scale));
            }
            SCENE.r.faceAlpha = 255;
            SCENE.r.object = 0;
        }
        boolean impact = celesteFight && CelesteFight.impact(since);

        // ---- the soul: drawn whole on its own, outlined in its own light, then faded - and hidden where a tree is nearer
        float ghostAlpha = celesteFight ? CelesteFight.soulAlpha(tl, t, since) : soulAlpha(tl, t, since);
        boolean ghostDrew = false;
        if (drew && ghostAlpha > 0.02f) {
            GHOST.bind();
            if (GHOST.r.begin(0f, 0f, w, h, scale)) {
                if (!impact) GHOST.r.depthFrom(SCENE.r);
                ghostDrew = celesteFight ? CelesteFight.ghostModels(GHOST, tl, t, since) : ghost(GHOST, tl, t, since, s, false);
                if (ghostDrew) {
                    GHOST.r.object = 1;
                    GHOST.r.inkRgb = impact ? 0xFFFFFF : celesteFight && CelesteFight.poweredNow > 0.5f ? 0xDFFFFF : 0xA8F4FF;
                    GHOST.r.inkDepthTested = true;
                    GHOST.r.inkObjects(Math.max(1, Math.round(inkPx(GHOST.r.scale) * 0.75f)));
                    GHOST.r.fade(ghostAlpha * master);
                }
            }
        }
        // ---- the Celeste Dye's light: every glow, ring, spark and beam, in the world, added onto what is behind it and
        // hidden by whatever is nearer
        boolean fxDrew = false;
        // The Hunt's own light is in the world too; without the game's particles it falls back to the flat effects.
        boolean worldFx = drew && !impact && CelesteFx.loaded;
        if (worldFx) {
            FX.bind();
            if (FX.r.begin(0f, 0f, w, h, scale)) {
                FX.r.depthFrom(ghostDrew ? GHOST.r : SCENE.r);
                FX.r.additive = true;
                fxDrew = celesteFight ? CelesteFight.fx(FX, tl, t, since, w, h) : huntFx(FX, tl, t, since, s, win, end, rgb);
                FX.r.additive = false;
                if (fxDrew) FX.r.fade(master);
            }
        }
        // The fight hands its 2D glow and flame over to that light in its first moments.
        float handOver = celesteFight ? 1f - clamp01(since / 400f) : 1f;
        // The soul's glow behind it all, then the woods and the body, then the soul over them.
        if (impact) {
            // An impact frame: the world goes black for a few frames, the two of them white on it.
            CelesteFight.impactBack(c, w, h);
        } else if (ghostAlpha * handOver > 0.02f && (celesteFight || !worldFx)) {
            soulGlow(c, tl, t, s, ghostAlpha * handOver, h, celesteFight);
        }
        if (drew && !impact) {
            SCENE.r.fade(master);
            c.image(KEY_SCENE, SCENE.r.px, SCENE.r.w, SCENE.r.h, SCENE.r.x, SCENE.r.y, SCENE.r.w / SCENE.r.scale, SCENE.r.h / SCENE.r.scale);
        }
        ghostDrawn = ghostDrew;
        if (ghostDrew) {
            c.image(KEY_GHOST, GHOST.r.px, GHOST.r.w, GHOST.r.h, GHOST.r.x, GHOST.r.y, GHOST.r.w / GHOST.r.scale, GHOST.r.h / GHOST.r.scale);
        }
        if (fxDrew) {
            c.image(KEY_FX, FX.r.px, FX.r.w, FX.r.h, FX.r.x, FX.r.y, FX.r.w / FX.r.scale, FX.r.h / FX.r.scale);
        }
        boolean flat = celesteFight || !worldFx;
        if (ghostAlpha * handOver > 0.02f && !impact && flat) flames(c, tl, t, s, ghostAlpha * handOver, h, celesteFight);
        puffs(c, tl, t, h, flat);
        if (!worldFx) howlRings(c, tl, t, since, end, w, h);

        if (since >= 0) {
            if (!win) {
                if (flat) bust(c, tl, t, since, w, h);
            } else if (end == Ending.STORM) {
                if (flat) storm(c, tl, t, since, w, h);
                else stormItem(c, tl, t, since, h);
            }
            else if (end == Ending.MOON) {
                // The Celeste Dye's effects are all in its light raster, above.
            }
            else if (flat) plainWin(c, tl, t, since, w, h, rgb);
        }
        if (!impact) Polish.vignette(c, w, h, 0x040816, 0.64f);
        if (celesteFight) CelesteFight.overlay(c, tl, t, since, w, h);
        if (win && since >= 0) {
            float[] at = celesteFight ? CelesteFight.showAt(tl, t, since) : new float[]{SPOT_X, SPOT_Y + 2.5f, SPOT_Z};
            ChopScene.project(at[0], at[1], at[2]);
            Polish.Reveal rv = SlayerScene.reveal(tl, show, t);
            // A plain drop is the only thing left once the soul is gone: bigger, out of a puff (itemPoof).
            if (end == Ending.PLAIN) rv.sizeK = PLAIN_SIZE;
            Polish.showcase(c, rv, ChopScene.P[0], ChopScene.P[1], w, h, end == Ending.STORM ? VIOLET : rgb);
        }
    }

    /** The Hunt's camera, which depends on nothing but the time: after the soul down the path, settling at the end. */
    static void huntCamera(SlayerTimeline tl, long t, int w, int h) {
        float[] s = soul(t);
        float camZ = soul(Math.max(0, t - 140))[2];
        float chase = ease(clamp01((t - BOLT) / 600f)) * (1f - ease(clamp01((t - ARRIVE) / 700f)));
        float close = ease(clamp01((t - ARRIVE) / 900f)) + 0.1f * tl.tension(t);
        float appear = 0.9f + 0.1f * ease(t / (float) SlayerTimeline.APPEAR);
        SlayerScene.camera(-16f - 14f * chase - 2f * close + 2f * (float) Math.sin(t / 2600.0), -11f - 11f * chase + 1f * close,
                appear * (1.55f + 0.2f * chase + 0.3f * close), s[0] * 0.6f * chase, 4.4f + 0.6f * chase + 1.4f * close,
                camZ + 1f - 2.5f * close - 3f * chase, tl, t, w, h);
    }

    // ------------------------------------------------------------------ which trees stand

    /*
     * 0.4.40 - the user did not like trees fading (or, before that, dithering) out as the camera ran past them. Now every
     * tree and ruin is solid, and one that would ever come between the camera and what it watches - the soul, the body
     * it rose from, and in the Celeste Dye's fight both wolves - is simply never there. That is worked out once per run
     * by sampling the whole camera path (orthographic: only what covers the soul on the screen and is nearer than it
     * matters). The Hunt's camera is the same for every outcome, so its set holds for the whole run and nothing before
     * the reveal depends on the drop. The fight's camera is its own: its extra trees go only on its impact frames,
     * when the world is black, so none vanishes on screen.
     */

    /** Objects: the woods' trees (TREES order), then the clearing's three spruces, then its five ruin parts. */
    static final int BACK_TREES = 3, RUINS = 5;
    static final float[][] BACK_TREE = {{-24f, -17f, 9}, {23f, -19f, 10}, {30f, -6f, 7}};
    /** The ruin parts' boxes: {x, z, half width, height}. */
    static final float[][] RUIN_BOX = {{-15f, -10f, 1.4f, 3.3f * BLOCK}, {14f, -12f, 1.2f, 2.6f * BLOCK}, {17.5f, -7.5f, 1.2f, 0.9f * BLOCK},
            {-9.5f, -9f, 1.6f, 0.8f * BLOCK}, {8.5f, -10.5f, 1.2f, 0.6f * BLOCK}};

    static long planKey = Long.MIN_VALUE;
    /** What stands through the Hunt (and through the fight's camera until it changes it). */
    static boolean[] planHunt;
    /** The fight's: what stands from each of its impact frames on ({@link #FIGHT_CUTS}, real ms after the reveal). */
    static boolean[][] planFight;
    static long[] FIGHT_CUTS;
    /** This frame's. */
    static boolean[] standing;

    static int objects() {
        return TREES.length + BACK_TREES + RUINS;
    }

    /** {x, z, half width, height} of object {@code i}. */
    static float[] box(int i) {
        if (i < TREES.length) {
            float[] p = TREES[i];
            return new float[]{p[0], p[1], (p[2] >= 9 ? 5 : 3) * TREE_BLOCK / 2f, (p[2] + 1) * TREE_BLOCK};
        }
        i -= TREES.length;
        if (i < BACK_TREES) {
            float[] p = BACK_TREE[i];
            return new float[]{p[0], p[1], (p[2] >= 9 ? 5 : 3) * BLOCK / 2f, (p[2] + 1) * BLOCK};
        }
        return RUIN_BOX[i - BACK_TREES];
    }

    static boolean stands(int i) {
        return standing == null || i >= standing.length || standing[i];
    }

    static boolean[] fightStanding(long since) {
        if (planFight == null) return planHunt;
        int seg = -1;
        for (int i = 0; i < FIGHT_CUTS.length; i++) if (since >= FIGHT_CUTS[i]) seg = i;
        return seg < 0 ? planHunt : planFight[seg];
    }

    static void plan(SlayerTimeline tl, int w, int h) {
        boolean fight = tl.drop().win() && tl.ending() == Ending.MOON;
        long key = ((w * 4099L + h) * 31L + (fight ? 1 : 0)) * 1_000_003L + tl.seed();
        if (key == planKey && planHunt != null) return;
        int n = objects();
        float[][] boxes = new float[n][];
        for (int i = 0; i < n; i++) boxes[i] = box(i);
        // The Hunt: every ending's camera is this one; to well past the longest ending's end.
        boolean[] hunt = new boolean[n];
        java.util.Arrays.fill(hunt, true);
        long end = SlayerTimeline.REVEAL + 9000;
        for (long t = 0; t <= end; t += PLAN_STEP) {
            huntCamera(tl, t, w, h);
            float[] s = soul(t);
            if (t >= RISE) block(hunt, boxes, s[0], s[1], s[2], w, h);
            if (t < CORPSE_GONE) block(hunt, boxes, 0f, 0f, 0f, w, h);
        }
        // The Celeste Dye's fight, up to its first impact frame, goes into every run's set: its camera takes over at the
        // reveal with no cut, so a tree it needs gone must be gone already - and so the set before the reveal is the
        // same whatever the drop.
        long[] cuts = new long[CelesteFight.IMPACTS.length + 1];
        for (int i = 0; i < CelesteFight.IMPACTS.length; i++) cuts[i + 1] = (long) CelesteFight.real(CelesteFight.IMPACTS[i][0]);
        fightBlock(tl, hunt, boxes, cuts[0], cuts[1], w, h);
        planHunt = hunt;
        planFight = null;
        FIGHT_CUTS = null;
        if (fight) {
            boolean[][] segs = new boolean[cuts.length][];
            segs[0] = hunt;
            long fightEnd = SlayerTimeline.MOON_ARRIVE + 6000;
            for (int g = 1; g < cuts.length; g++) {
                boolean[] st = hunt.clone();
                fightBlock(tl, st, boxes, cuts[g], g + 1 < cuts.length ? cuts[g + 1] : fightEnd, w, h);
                segs[g] = st;
            }
            planFight = segs;
            FIGHT_CUTS = cuts;
        }
        planKey = key;
    }

    /** How often the plan samples the camera, ms: it moves smoothly and the boxes are generous. */
    static final long PLAN_STEP = 50;

    /** Takes out what stands between the fight's camera and either wolf, from {@code from} to {@code to} after the reveal. */
    static void fightBlock(SlayerTimeline tl, boolean[] st, float[][] boxes, long from, long to, int w, int h) {
        for (long since = from; since < to; since += PLAN_STEP) {
            CelesteFight.camera(tl, SlayerTimeline.REVEAL + since, since, w, h);
            CelesteFight.Pose sp = CelesteFight.soulNow, fp = CelesteFight.foeNow;
            if (sp.dissolve < 0.9f) block(st, boxes, sp.x, sp.y, sp.z, w, h);
            if (fp.on) block(st, boxes, fp.x, fp.y, fp.z, w, h);
        }
    }

    /** Takes out of {@code st} anything that covers a wolf standing at (x, y, z) and is nearer than it, this frame. */
    static void block(boolean[] st, float[][] boxes, float x, float y, float z, int w, int h) {
        // The wolf's box: a boss-sized wolf (twice the game's, at WS) from its feet up.
        float[] tb = screenBox(x, z, 8f, y, y + 12f);
        float td = ChopScene.depth(x, y + 5f, z);
        for (int i = 0; i < st.length; i++) {
            if (!st[i]) continue;
            float[] b = boxes[i];
            float[] ob = screenBox(b[0], b[1], b[2], 0f, b[3]);
            if (ob[0] > tb[2] || ob[2] < tb[0] || ob[1] > tb[3] || ob[3] < tb[1]) continue;
            if (ob[4] <= td) continue;
            st[i] = false;
        }
    }

    /** {min x, min y, max x, max y, nearest depth} on the screen of a box {@code half} round (x, z), y0 to y1 high. */
    static float[] screenBox(float x, float z, float half, float y0, float y1) {
        float[] o = {Float.MAX_VALUE, Float.MAX_VALUE, -Float.MAX_VALUE, -Float.MAX_VALUE, -Float.MAX_VALUE};
        for (int c = 0; c < 8; c++) {
            float cx = x + ((c & 1) == 0 ? -half : half), cy = (c & 2) == 0 ? y0 : y1, cz = z + ((c & 4) == 0 ? -half : half);
            ChopScene.project(cx, cy, cz);
            o[0] = Math.min(o[0], ChopScene.P[0]);
            o[1] = Math.min(o[1], ChopScene.P[1]);
            o[2] = Math.max(o[2], ChopScene.P[0]);
            o[3] = Math.max(o[3], ChopScene.P[1]);
            o[4] = Math.max(o[4], ChopScene.depth(cx, cy, cz));
        }
        return o;
    }

    /** Whether object {@code i}'s box is anywhere on a {@code w} x {@code h} screen this frame. */
    static boolean onScreen(int i, int w, int h) {
        float[] b = box(i);
        float[] o = screenBox(b[0], b[1], b[2], 0f, b[3]);
        return o[2] >= -8f && o[0] <= w + 8f && o[3] >= -8f && o[1] <= h + 8f;
    }

    /** The outline, in image pixels: a little thinner than a box's ink, so a whole tree's silhouette does not go heavy. */
    static int inkPx(float scale) {
        return Math.max(1, Math.round(SlayerScene.ink() * 0.72f * scale));
    }

    /** Whether the soul's raster drew this frame (its depth then hides the sparks behind it). */
    static boolean ghostDrawn;

    /** When the body has gone from the shot for good (the camera never comes back to it). */
    static final long CORPSE_GONE = 2300;

    // ================================================================== the sky

    /** How much of the moon the clouds have, 0..1. */
    static float cloudCover(SlayerTimeline tl, long t, long since, boolean win, Ending end) {
        if (since < 0) return 0f;
        if (!win) return 0.85f * ease(since / 700f);
        if (end == Ending.STORM) return ease(since / 1100f) * (1f - 0.3f * clamp01((t - tl.arrive()) / 1200f));
        return 0f;
    }

    /** The soul is a light of its own as it runs (the trees it passes go blue), flaring on each beat; the endings' after. */
    static void lights(SlayerTimeline tl, long t, long since, boolean win, Ending end, int rgb, float[] s) {
        float on = soulAlpha(tl, t, since);
        if (on > 0.02f) SvenRaster.light(s[0], s[1] + 3f, s[2], 18f, SOUL, (0.45f + 0.45f * beatFlash(t)) * on);
        if (since < 0 || !win) return;
        if (end == Ending.STORM) {
            long bolt = since - STORM_BOLT;
            if (bolt >= 0) SvenRaster.light(SPOT_X, SPOT_Y + 1f, SPOT_Z, 26f, VIOLET, clamp01(1.4f * (float) Math.exp(-bolt / 700.0) + 0.35f));
        } else if (end != Ending.MOON) {
            SvenRaster.light(SPOT_X, SPOT_Y + 1f, SPOT_Z, 24f, rgb, clamp01(1.2f * (float) Math.exp(-since / 800.0) + 0.3f));
        }
    }

    // ================================================================== the wolf, the game's model
    /**
     * The game's standing wolf (AdultWolfModel, WolfModel.setupAnim when not sitting) at (ox, oy, oz) - its feet - facing
     * F, {@code ws} scene units a model pixel; its legs swinging as the game walks one ({@code walk} its speed,
     * {@code stride} its distance), its head pitched, its tail raised. The parts come back placed, for a raster.
     */
    static java.util.List<Part> wolf(float ox, float oy, float oz, float[] X, float[] Y, float[] F, float ws, float pitch, float walk,
                                     float stride, float breathe, float tail) {
        java.util.List<Part> parts = new java.util.ArrayList<>();
        parts.add(Part.of(0f, 14f, 2f, (float) (Math.PI / 2) + 0.03f * breathe, -3f, -2f, -3f, 6f, 9f, 6f, 18, 14));
        parts.add(Part.of(-1f, 14f, -3f, (float) (Math.PI / 2) + 0.03f * breathe, -3f, -3f, -3f, 8f, 6f, 7f, 21, 0));
        float swing = (float) Math.cos(stride * 0.6662f) * 1.4f * walk, back = (float) Math.cos(stride * 0.6662f + Math.PI) * 1.4f * walk;
        parts.add(Part.of(-2.5f, 16f, 7f, swing, 0f, 0f, -1f, 2f, 8f, 2f, 0, 18));
        parts.add(Part.of(0.5f, 16f, 7f, back, 0f, 0f, -1f, 2f, 8f, 2f, 0, 18));
        parts.add(Part.of(-2.5f, 16f, -4f, back, 0f, 0f, -1f, 2f, 8f, 2f, 0, 18));
        parts.add(Part.of(0.5f, 16f, -4f, swing, 0f, 0f, -1f, 2f, 8f, 2f, 0, 18));
        parts.add(Part.of(-1f, 12f, 8f, tail, 0f, 0f, -1f, 2f, 8f, 2f, 9, 18));
        float hy = 13.5f + breathe * 0.3f;
        parts.add(Part.of(-1f, hy, -7f, pitch, -2f, -3f, -2f, 6f, 6f, 4f, 0, 0));
        parts.add(Part.of(-1f, hy, -7f, pitch, -2f, -5f, 0f, 2f, 2f, 1f, 16, 14));
        parts.add(Part.of(-1f, hy, -7f, pitch, 2f, -5f, 0f, 2f, 2f, 1f, 16, 14));
        parts.add(Part.of(-1f, hy, -7f, pitch, -0.5f, -0.001f, -5f, 3f, 3f, 4f, 0, 10));
        for (Part p : parts) p.place(ox, oy, oz, X, Y, F, ws);
        return parts;
    }

    /** The head's index in {@link #wolf}'s parts. */
    static final int HEAD = 7;

    /** A wolf's parts into a raster: textured {@code slot}, coloured and lit, {@code glow} towards {@code glowRgb}. */
    static void drawWolf(SvenRaster k, java.util.List<Part> parts, int slot, float r, float g, float b, float glow, int glowRgb) {
        for (Part p : parts) k.box(p.cx, p.cy, p.cz, p.X, p.Y, p.Z, p.hx, p.hy, p.hz, slot, p.rects, r, g, b, glow, glowRgb);
    }

    /**
     * Christmas: the Santa hat ({@link com.butcher.render.model.SantaHatMesh}) on a wolf's head - its boxes on the head's
     * own axes, three-quarters the size of a player's (the wolf's head is 6 across, not 8), sat a little back.
     */
    static void santaHat(SvenRaster k, Part head, float ws, float r, float g, float b) {
        float sc = 0.55f * ws;
        for (float[] bx : com.butcher.render.model.SantaHatMesh.BOXES) {
            float lx = (bx[0] + bx[3] / 2f) * sc, ly = (bx[1] + bx[4] / 2f + 1.4f) * sc, lz = (bx[2] + bx[5] / 2f - 0.8f) * sc;
            float cx = head.cx + head.X[0] * lx + head.Y[0] * ly + head.Z[0] * lz;
            float cy = head.cy + head.X[1] * lx + head.Y[1] * ly + head.Z[1] * lz;
            float cz = head.cz + head.X[2] * lx + head.Y[2] * ly + head.Z[2] * lz;
            int[] rect = {(int) bx[6], (int) bx[7], (int) bx[8], (int) bx[9]};
            k.box(cx, cy, cz, head.X, head.Y, head.Z, bx[3] / 2f * sc, bx[4] / 2f * sc, bx[5] / 2f * sc, S_HAT,
                    new int[][]{rect, rect, rect, rect, rect, rect}, r, g, b, 0f, 0);
        }
    }

    // ================================================================== the chase

    /**
     * Where the soul is at t: {x, y, z, facing angle (0 away from us down the path, pi round to face us), running 0..1,
     * howling 0..1}. It rises out of the body, bolts, weaves down the path, hops up onto the rock and turns.
     */
    static float[] soul(long t) {
        float x = 0f, y = 0f, z = 0f, face = 0f, run = 0f, howl = 0f;
        if (t < BOLT) {
            // Out of the body: up off it, and down onto its feet behind it, facing away.
            float k = clamp01((t - RISE) / (float) (BOLT - RISE));
            y = 2.4f * (float) Math.sin(Math.PI * k);
            z = -2.5f * ease(k);
        } else if (t < ARRIVE) {
            float u = (t - BOLT) / (float) (ARRIVE - BOLT);
            // Quick off the mark, steady, a little easing as it nears the end.
            float f = u - 0.28f * (float) Math.sin(2 * Math.PI * u) / (float) (2 * Math.PI);
            z = -2.5f + (END_Z + 2.5f) * f;
            x = 1.8f * (float) Math.sin(u * Math.PI * 3.2) * (1f - u);
            float dx = 1.8f * (float) (3.2 * Math.PI * Math.cos(u * Math.PI * 3.2)) * (1f - u) / (END_Z + 2.5f);
            face = (float) Math.atan(dx) * 0.6f;
            run = 1f;
            // On the ground: the gallop's own lift is in its pose ({@link #soulPose}).
        } else {
            z = END_Z;
            float k = clamp01((t - ARRIVE) / (float) (UP - ARRIVE));
            y = ROCK_TOP * ease(k) + 1.6f * (float) Math.sin(Math.PI * k);
            run = 1f - k;
            float turn = ease(clamp01((t - UP + 60) / (float) (TURNED - UP + 60)));
            face = (float) Math.PI * turn;
            howl = ease(clamp01((t - HOWL) / 260f));
        }
        return new float[]{x, y, z, face, run, howl};
    }

    /** A flash on each beat, 0..1, fading over a quarter second. */
    static float beatFlash(long t) {
        float f = 0f;
        for (long b : SlayerTimeline.BEATS) {
            long d = t - b;
            if (d >= 0 && d < 260) f = Math.max(f, 1f - d / 260f);
        }
        return f;
    }

    /** How much of the soul there is, without its flicker: in as it rises, out by the ending's (its hat follows this). */
    static float soulPresence(SlayerTimeline tl, long t, long since) {
        if (t < RISE) return 0f;
        float a = ease(clamp01((t - RISE) / 260f));
        if (since < 0) return a;
        if (!tl.drop().win()) return a * (1f - clamp01(since / 260f));
        return tl.ending() == Ending.STORM ? (since < STORM_BOLT ? a : 0f) : a * (1f - clamp01(since / 140f));
    }

    /** How much of the soul there is: in as it rises; flickering on the beats and faster as the reveal nears; out by the ending's. */
    static float soulAlpha(SlayerTimeline tl, long t, long since) {
        if (t < RISE) return 0f;
        float a = 0.8f * ease(clamp01((t - RISE) / 260f));
        // On each beat it comes apart for a moment: two quick drop-outs.
        for (long b : SlayerTimeline.BEATS) {
            long d = t - b;
            if (d >= 0 && d < 260 && (d / 45) % 2 == 1) a *= 0.35f;
        }
        float k = tl.tension(t);
        if (k > 0f && ((t / Math.max(24, Math.round(90 - 60 * k))) % 3) == 0) a *= 1f - 0.6f * k;
        if (since < 0) return a;
        if (!tl.drop().win()) return a * (1f - clamp01(since / 260f));
        return switch (tl.ending()) {
            case STORM -> since < STORM_BOLT ? a : 0f;
            case MOON -> a * (1f - clamp01((since - 1500) / 900f));
            default -> a * (1f - clamp01(since / 140f));
        };
    }

    /** The soul's pose at t: its parts, placed - or null while there is none of it. */
    static java.util.List<Part> soulParts(SlayerTimeline tl, long t, float[] s) {
        CelesteFight.Rig r = CelesteFight.rig(soulPose(t));
        muzzle = r.muzzle();
        return r.parts;
    }

    /** Scene units the soul covers in one gallop stride (its body is about twelve long). */
    static final float STRIDE = 11f;

    /**
     * The soul's pose in the Hunt (0.4.40 - the user: "give it joint movements ... it makes it not look so robotic"): the
     * Celeste fight's jointed wolf ({@link CelesteFight#rig}) - knees, a back that flexes, a tail in two, a head that lags.
     * Its legs go by the ground it covers, so they never slide: a trot off the mark into a gallop, airborne out of the
     * body and up onto the rock, a landing's weight, small steps as it turns about, then the howl the fight opens on. A
     * flinch on each beat; a tremble in the wait for the reveal. Its weave and its speed changing swing the head and tail
     * late. The same for every outcome - nothing here reads the drop.
     */
    static CelesteFight.Pose soulPose(long t) {
        float[] s = soul(t);
        CelesteFight.Pose p = new CelesteFight.Pose();
        p.x = s[0];
        p.y = s[1];
        p.z = s[2];
        p.yaw = s[3];
        float run = s[4], howl = s[5];
        p.tail = 1.2f;
        if (t < BOLT) {
            // Out of the body and down behind it: in the air, legs by where it is going, landing on its feet.
            float vy = (soul(t + 10)[1] - soul(t - 10)[1]) / 20f;
            CelesteFight.air(p, vy, clamp01(s[1] / 0.6f));
            p.head += 0.25f * clamp01(s[1] / 1.5f);
        } else if (t < ARRIVE) {
            float ph = (-2.5f - s[2]) / STRIDE;
            float gal = ease(clamp01((t - BOLT) / 320f));
            CelesteFight.gallop(p, ph, run * gal);
            CelesteFight.trot(p, ph * 1.7f, run * (1f - gal) * clamp01((t - BOLT) / 80f));
            // Into the weave: it leans the way it turns.
            float turn = (soul(t + 25)[3] - soul(t - 25)[3]) / 50f;
            p.roll += Math.max(-0.3f, Math.min(0.3f, -turn * 260f));
            p.tail += 0.35f * gal;
            // The crouch for the leap onto the rock.
            float crouch = ease(clamp01((t - (ARRIVE - 170)) / 150f));
            if (crouch > 0f) {
                p.y -= 1.1f * crouch;
                p.knees(1.1f * crouch, 1.2f * crouch);
                p.legs(-0.25f * crouch, 0.35f * crouch);
                p.head += 0.2f * crouch;
            }
        } else if (t < UP) {
            float vy = (soul(t + 10)[1] - soul(t - 10)[1]) / 20f;
            CelesteFight.air(p, vy, 1f);
            p.stretch *= 1f + 0.12f * (1f - clamp01((t - ARRIVE) / 160f));
        } else {
            // Small steps as it turns about on the rock, then standing for the howl.
            float dface = Math.abs(soul(t + 20)[3] - soul(t - 20)[3]) / 40f;
            CelesteFight.trot(p, s[3] / (float) Math.PI * 1.6f, clamp01(dface * 260f) * 0.8f);
            p.squash *= 1f + 0.015f * (float) Math.sin(t / 260.0);
            // The howl the Celeste Dye's fight opens on (its head, tail and lift), so the cut into it does not jump.
            p.head += -1.0f * howl + 0.05f * howl * (float) Math.sin(t / 70.0);
            p.pitch += 0.08f * howl;
            p.tail += (1.35f - 1.2f) * howl;
            p.spine += 0.12f * howl;
            p.tail2 += 0.15f * howl * (float) Math.sin(t / 300.0);
        }
        // The weight of each landing: out of the body, and onto the rock.
        land(p, t, BOLT - 20, 0.45f);
        land(p, t, UP, 0.8f);
        // On each beat it comes apart for a moment: it flinches, back hunched, head down, tail whipped.
        for (long b : SlayerTimeline.BEATS) {
            float d = (t - b) / 220f;
            if (d < 0f || d > 1f) continue;
            float k = (float) Math.sin(Math.PI * Math.min(1f, d * 2.2f)) * (1f - d);
            p.spine -= 0.22f * k;
            p.head += 0.3f * k;
            p.tail2 += 0.6f * k;
            p.squash *= 1f - 0.06f * k;
        }
        // In the wait for the reveal: a tremble through it, growing.
        if (t > BEATS_LAST && t < SlayerTimeline.REVEAL) {
            float k = clamp01((t - BEATS_LAST) / (float) (SlayerTimeline.REVEAL - BEATS_LAST));
            p.spine += 0.03f * k * (float) Math.sin(t / 23.0);
            p.tail2 += 0.12f * k * (float) Math.sin(t / 31.0);
        }
        // Follow-through: head and tail late behind every change of speed and weave.
        follow(p, t);
        return p;
    }

    static final long BEATS_LAST = SlayerTimeline.BEATS[SlayerTimeline.BEATS.length - 1];

    /** A landing at {@code at}: squashed in a blink, back up past itself, settled (as the fight's). */
    static void land(CelesteFight.Pose p, long t, long at, float hard) {
        float d = t - at;
        if (d < 0f || d > 420f) return;
        float u = d / 420f;
        float sq = hard * (float) (Math.exp(-5.0 * u) * Math.cos(2.2 * Math.PI * u));
        p.squash *= 1f - 0.3f * sq;
        p.stretch *= 1f + 0.12f * sq;
        p.y -= 0.9f * Math.max(0f, sq);
        p.legs(-0.45f * sq, 0.55f * sq);
        p.knees(0.6f * Math.max(0f, sq), 0.8f * Math.max(0f, sq));
        p.spine -= 0.15f * sq;
        p.head += 0.25f * sq;
        p.tail2 -= 0.5f * sq;
    }

    /** The acceleration, in the soul's own frame, bends its neck, back and tail - the tail's tip later and further. */
    static void follow(CelesteFight.Pose p, long t) {
        float[] v0 = soulVel(t - 100), v1 = soulVel(t);
        float ax = (v1[0] - v0[0]) / 100f, ay = (v1[1] - v0[1]) / 100f, az = (v1[2] - v0[2]) / 100f;
        float[][] fr = CelesteFight.frame(p.yaw, p.pitch, p.roll);
        float fwd = Math.max(-1f, Math.min(1f, (ax * fr[2][0] + ay * fr[2][1] + az * fr[2][2]) * 9000f));
        float side = Math.max(-1f, Math.min(1f, (ax * fr[0][0] + ay * fr[0][1] + az * fr[0][2]) * 9000f));
        float up = Math.max(-1f, Math.min(1f, (ax * fr[1][0] + ay * fr[1][1] + az * fr[1][2]) * 9000f));
        p.head += 0.3f * fwd - 0.2f * up;
        p.headYaw -= 0.3f * side;
        p.spine -= 0.12f * up;
        p.spineYaw -= 0.12f * side;
        p.tail -= 0.35f * fwd + 0.25f * up;
        p.tailYaw += 0.4f * side;
        p.tail2 -= 0.35f * fwd + 0.3f * up;
        p.tail2Yaw += 0.45f * side;
    }

    static float[] soulVel(long t) {
        float[] a = soul(t - 20), b = soul(t + 20);
        return new float[]{(b[0] - a[0]) / 40f, (b[1] - a[1]) / 40f, (b[2] - a[2]) / 40f};
    }

    /**
     * The soul: the game's wolf, of blue flame - its own skin made from the wolf's ({@link #flame}), lit from inside -
     * running its legs, or up on the rock howling. Drawn whole into its own raster (so it never shows its inside), behind
     * whatever is nearer. False if nothing of it was drawn.
     */
    static boolean ghost(SvenRaster k, SlayerTimeline tl, long t, long since, float[] s, boolean celesteFight) {
        java.util.List<Part> parts = celesteFight ? CelesteFight.soulParts(tl, t, since) : soulParts(tl, t, s);
        if (parts == null) return false;
        float flash = beatFlash(t);
        float powered = celesteFight ? CelesteFight.powered(since) : 0f;
        int slot = powered > 0.5f ? S_SOUL_CEL : S_SOUL;
        drawWolf(k, parts, slot, 1f, 1f, 1f, 0.55f + 0.3f * flash, powered > 0.5f ? 0xDFFFFF : 0xBFF6FF);
        return true;
    }

    /** The soul's light: a glow behind it, flaring on the beats. */
    static void soulGlow(ChopScene.Canvas c, SlayerTimeline tl, long t, float[] s, float alpha, int h, boolean celesteFight) {
        float[] at = celesteFight ? CelesteFight.soulCentre() : new float[]{s[0], s[1] + 3f, s[2]};
        ChopScene.project(at[0], at[1], at[2]);
        float flash = beatFlash(t);
        int col = celesteFight && CelesteFight.poweredNow > 0.5f ? CELESTE : SOUL_DEEP;
        ChopScene.glow(c, ChopScene.P[0], ChopScene.P[1], h * (0.26f + 0.08f * flash), col, (0.5f + 0.3f * flash) * alpha);
    }

    /**
     * Flames licking up off its back and streaming behind it as it runs - each its own life and size: white and big off
     * its back, quick away and slowing as it thins out behind it, down through the soul's blue to its deep blue. Each
     * spark is hidden where a tree stands nearer. On each beat a burst of embers off it.
     */
    static void flames(ChopScene.Canvas c, SlayerTimeline tl, long t, float[] s, float alpha, int h, boolean celesteFight) {
        long seed = tl.seed();
        float x, y, z, face, run;
        if (celesteFight) {
            float[] cs = CelesteFight.soulCentre();
            x = cs[0];
            y = cs[1] - 3f;
            z = cs[2];
            face = CelesteFight.soulFacing();
            run = 1f;
        } else {
            x = s[0];
            y = s[1];
            z = s[2];
            face = s[3];
            run = s[4];
        }
        float[] F = {(float) Math.sin(face), 0f, -(float) Math.cos(face)};
        float[] X = {-F[2], 0f, F[0]};
        boolean cel = celesteFight && CelesteFight.poweredNow > 0.5f;
        int hot = cel ? 0xFFFFFF : 0xFFFFFF, mid = cel ? CELESTE : SOUL, deep = cel ? CELESTE_DEEP : SOUL_DEEP;
        for (int k = 0; k < 32; k++) {
            float life = 420f + 300f * rnd(seed, k, 74);
            float ph = ((t + rnd(seed, k, 71) * life) % life) / life;
            float along = (rnd(seed, k, 75) - 0.5f) * 7f;
            float behind = (float) Math.sqrt(ph) * (3.5f + 4.5f * rnd(seed, k, 76)) * Math.max(0.25f, run);
            float lift = (1f - (1f - ph) * (1f - ph)) * 2.9f;
            float sway = (float) Math.sin(t / 130.0 + k * 1.3) * 0.55f * ph;
            float fx = x + F[0] * (along - behind) + X[0] * sway + (rnd(seed, k, 72) - 0.5f) * 1.1f;
            float fz = z + F[2] * (along - behind) + X[2] * sway + (rnd(seed, k, 73) - 0.5f) * 1.1f;
            float fy = y + 4.6f + lift;
            ChopScene.project(fx, fy, fz);
            float fd = ChopScene.depth(fx, fy, fz);
            if (SCENE.r.hides(ChopScene.P[0], ChopScene.P[1], fd) || ghostDrawn && GHOST.r.hides(ChopScene.P[0], ChopScene.P[1], fd)) continue;
            float pick = rnd(seed, k, 77);
            int size = ph < 0.25f ? (pick < 0.3f ? 3 : 2) : ph < 0.6f ? (pick < 0.5f ? 2 : 1) : 1;
            int col = ph < 0.2f ? hot : ph < 0.55f ? mid : deep;
            square(c, ChopScene.P[0], ChopScene.P[1], size, a(alpha * (1f - ph) * (1f - 0.3f * ph)) | col);
        }
        if (celesteFight) return;
        ChopScene.project(x, y + 3f, z);
        float gx = ChopScene.P[0], gy = ChopScene.P[1];
        for (int i = 0; i < SlayerTimeline.BEATS.length; i++) {
            long d = t - SlayerTimeline.BEATS[i];
            if (d < 0 || d > 700) continue;
            Polish.burst(c, gx, gy, d, 700, 20, h * 0.2f, seed + 300 + i, new int[]{SOUL, 0xFFFFFF, SOUL_DEEP}, 0.9f, -h * 0.05f);
        }
    }

    /**
     * Christmas: the soul's Santa hat, solid in the woods' raster. It pops on as the soul rises and is knocked off as
     * the soul goes: a bust lets it drop onto the rock, where it stays; a win throws it up and away, turning.
     */
    static void hat(SvenRaster k, SlayerTimeline tl, long t, long since, float[] s) {
        if (!com.butcher.Seasonal.christmas() || t < RISE) return;
        boolean fight = tl.drop().win() && tl.ending() == Ending.MOON && since >= 0;
        k.r.object = 900;
        if (fight) {
            float on = (1f - CelesteFight.soulNow.dissolve) * tl.fadeOut(t);
            if (on <= 0.05f) return;
            java.util.List<Part> parts = CelesteFight.soulParts(tl, t, since);
            if (parts != null) santaHat(k, parts.get(HEAD), WS * on, 1f, 1f, 1f);
            return;
        }
        long knock = hatKnock(tl);
        if (since < knock) {
            java.util.List<Part> parts = soulParts(tl, t, s);
            if (parts != null) santaHat(k, parts.get(HEAD), WS * SlayerTimeline.backOut(clamp01((t - RISE) / 320f)), 1f, 1f, 1f);
            return;
        }
        // Off: from where it sat at the knock, its middle flying and the hat turning about it.
        long at = SlayerTimeline.REVEAL + knock;
        float[] kept = muzzle;
        Part head = soulParts(tl, at, soul(at)).get(HEAD);
        muzzle = kept;
        float sc = 0.55f * WS, lift = 8.5f * sc, back = -1.5f * sc;
        float[] mid = {head.cx + head.Y[0] * lift + head.Z[0] * back, head.cy + head.Y[1] * lift + head.Z[1] * back,
                head.cz + head.Y[2] * lift + head.Z[2] * back};
        float u = (since - knock) / 1000f;
        boolean win = tl.drop().win();
        float[] pos, axis;
        float turn;
        if (win) {
            // Thrown up and out to the side, turning over, straight out of the top of the shot - never back across it.
            if (u > 1.6f) return;
            pos = CelesteFx.fly(mid, new float[]{-7f, 24f, 2f}, 0.3f, 6f, u);
            ChopScene.project(pos[0], pos[1] - 2f, pos[2]);
            if (ChopScene.P[1] < 0f) return;
            axis = new float[]{0.3f, 0.2f, 1f};
            turn = 7.5f * u;
        } else {
            // It drops where the soul stood, bounces once, and tips over onto its side on the rock.
            float floor = ROCK_TOP + 3.3f * sc;
            float fall = (float) Math.sqrt(2f * Math.max(0.01f, mid[1] - floor) / 40f);
            float y;
            if (u < fall) y = mid[1] - 20f * u * u;
            else {
                float b = u - fall, up = 0.18f;
                y = floor + Math.max(0f, 4f * up * (b / up) * (1f - b / up) * (b < up ? 1f : 0f));
            }
            pos = new float[]{mid[0] + 0.6f * Math.min(u, fall + 0.18f), y, mid[2] + 0.4f * Math.min(u, fall + 0.18f)};
            axis = new float[]{head.Z[0], head.Z[1], head.Z[2]};
            turn = -1.25f * ease(clamp01((u - fall) / 0.3f));
        }
        CelesteFx.norm(axis);
        Part h = new Part();
        h.X = rotate(head.X, axis, turn);
        h.Y = rotate(head.Y, axis, turn);
        h.Z = rotate(head.Z, axis, turn);
        h.cx = pos[0] - h.Y[0] * lift - h.Z[0] * back;
        h.cy = pos[1] - h.Y[1] * lift - h.Z[1] * back;
        h.cz = pos[2] - h.Y[2] * lift - h.Z[2] * back;
        santaHat(k, h, WS, 1f, 1f, 1f);
    }

    /** When the hat comes off, after the reveal: as the soul goes (the storm's at its bolt). */
    static long hatKnock(SlayerTimeline tl) {
        return tl.drop().win() && tl.ending() == Ending.STORM ? STORM_BOLT : 0;
    }

    /** {@code v} turned {@code ang} about the unit {@code axis} (Rodrigues). */
    static float[] rotate(float[] v, float[] axis, float ang) {
        float c = (float) Math.cos(ang), sn = (float) Math.sin(ang);
        float d = v[0] * axis[0] + v[1] * axis[1] + v[2] * axis[2];
        float[] x = CelesteFx.cross(axis, v);
        return new float[]{v[0] * c + x[0] * sn + axis[0] * d * (1f - c), v[1] * c + x[1] * sn + axis[1] * d * (1f - c),
                v[2] * c + x[2] * sn + axis[2] * d * (1f - c)};
    }

    /** The body, dead where it fell: the game's wolf on its side, rim-lit by the moon and by the soul over it. */
    static void corpse(SvenRaster k, long t, int id) {
        float[] F = FACING.clone();
        SlayerScene.normalize(F);
        float[] Y = {0f, 1f, 0f};
        float[] X = SlayerScene.cross(Y, F);
        SlayerScene.normalize(X);
        float th = (float) (Math.PI / 2);
        float cs = (float) Math.cos(th), sn = (float) Math.sin(th);
        float[] X2 = {X[0] * cs - Y[0] * sn, X[1] * cs - Y[1] * sn, X[2] * cs - Y[2] * sn};
        float[] Y2 = {Y[0] * cs + X[0] * sn, Y[1] * cs + X[1] * sn, Y[2] * cs + X[2] * sn};
        float near = clamp01(1f - (t - RISE) / 900f) * clamp01((t - RISE) / 200f);
        int lightCount = SvenRaster.lights;
        SvenRaster.light(0f, 6f, 2f, 12f, SOUL, 0.5f * near);
        k.r.object = id;
        java.util.List<Part> parts = wolf(0f, 0.02f + 3.5f * WS, 0f, X2, Y2, F, WS, 0.35f, 0f, 0f, 0f, 1.54f);
        drawWolf(k, parts, S_WOLF, 1.15f, 1.15f, 1.18f, 0f, 0);
        SvenRaster.lights = lightCount;
    }

    /** The death puff off the body at the start, and its nametag going. */
    static void puffs(ChopScene.Canvas c, SlayerTimeline tl, long t, int h, boolean flat) {
        if (t > 1300) return;
        long seed = tl.seed() + 77;
        for (int i = 0; flat && i < 22; i++) {
            float life = 380f + 520f * rnd(seed, i, 1);
            long d = t - (long) (rnd(seed, i, 2) * 80);
            if (d < 0 || d > life) continue;
            float u = d / life;
            ChopScene.project((rnd(seed, i, 3) - 0.5f) * 9f, 1f + rnd(seed, i, 4) * 5f + u * 2.5f, (rnd(seed, i, 5) - 0.5f) * 6f);
            int frame = Math.max(0, 7 - (int) (u * 8));
            float sz = h * (0.035f + 0.03f * rnd(seed, i, 6));
            c.sprite(POOF + frame, ChopScene.P[0], ChopScene.P[1], sz, sz, 0f, ChopScene.alpha(0.95f * ChopScene.sceneAlpha) | 0xD8D8D8);
        }
        float tag = clamp01((1100 - t) / 300f);
        if (tag > 0.02f) {
            ChopScene.project(0f, 6.5f, 0f);
            c.text("§c☠ §fSven Packmaster §e0§f/§a2M§c❤", ChopScene.P[0], ChopScene.P[1], 1f, ChopScene.alpha(tag * ChopScene.sceneAlpha) | 0xFFFFFF);
        }
    }

    /** The muzzle's tip in the world, set by {@link #soulParts} each frame: its howl's rings come off it. */
    static float[] muzzle = {0f, 6f, END_Z};

    /**
     * The path: the clearing's floor and on down between the trees - tiles of podzol and coarse dirt round where the
     * camera is, thinning out to the sides and far off. The far end opens onto the rock.
     */
    static void trail(ChopScene.Canvas c, long seed, float camZ) {
        float b = 4f;
        int z0 = (int) Math.floor((camZ - 46f) / b), z1 = (int) Math.ceil((camZ + 30f) / b);
        for (int zi = z0; zi <= z1; zi++) {
            float z = zi * b;
            if (z < END_Z - 26f) continue;
            for (int xi = -7; xi <= 6; xi++) {
                float x = xi * b;
                float side = Math.abs(x + b / 2f) / 26f;
                float far = clamp01((z - (END_Z - 26f)) / 14f);
                float fade = clamp01((1f - side) / 0.3f) * far;
                fade *= 0.82f + 0.18f * rnd(seed, xi * 31 + zi, 5);
                fade = Math.round(fade * 4f) / 4f;
                if (fade <= 0.02f) continue;
                float k = 0.45f * (0.86f + 0.14f * ChopScene.rnd(xi, zi)) * (0.6f + 0.4f * fade);
                int col = ChopScene.alpha(fade) | ChopScene.channel(k) << 16 | ChopScene.channel(k) << 8 | ChopScene.channel(k);
                String tex = Math.abs(x + b / 2f) < 5f && rnd(seed, xi * 7 + zi, 9) < 0.55f ? SlayerScene.COARSE : SlayerScene.PODZOL;
                ChopScene.worldQuad(tex, new int[]{0, 0, 16, 16}, x, 0f, z, b, 0f, 0f, 0f, 0f, b, col, c);
            }
        }
    }

    /** A block of the woods' spruces: a little under the clearing's, so the path between them stays open. */
    static final float TREE_BLOCK = 1.8f;
    /** The woods along the path: {x, z, height}, both sides, deeper on and on to the rock. */
    static final float[][] TREES;

    static {
        java.util.List<float[]> trees = new java.util.ArrayList<>();
        int i = 0;
        for (float z = -12f; z > END_Z + 15f; z -= 5.6f, i++) {
            float j = (float) Math.sin(i * 12.9898) * 43758.5453f;
            j -= (float) Math.floor(j);
            float j2 = (float) Math.sin(i * 78.233) * 12345.678f;
            j2 -= (float) Math.floor(j2);
            // Near the end the woods open out, the right side most: the last shot looks at the rock from there.
            float open = clamp01((z - (END_Z + 34f)) / -19f);
            // The far side of the path (-x) is the woods proper; the camera runs on the near side (+x), so the trees there
            // stand well back - nearer, they would cross between it and the soul.
            trees.add(new float[]{-(13f + 3f * j + 3f * open), z - 1.5f * j2, 6 + (i % 3)});
            trees.add(new float[]{29f + 4f * j2 + 4f * open, z - 2.8f + 1.5f * j, 6 + ((i + 1) % 3)});
            if (i % 2 == 0) trees.add(new float[]{-(21f + 3f * j2), z - 2f, 7 + (i % 2)});
            if (i % 2 == 1) trees.add(new float[]{37f + 3f * j, z - 1f, 7});
        }
        // Where the woods open out round the rock: a few at the edges, far apart, and the open sky over it.
        trees.add(new float[]{-22f, END_Z + 8f, 8});
        trees.add(new float[]{23f, END_Z + 5f, 8});
        trees.add(new float[]{-27f, END_Z - 8f, 9});
        trees.add(new float[]{28f, END_Z - 10f, 9});
        trees.sort((p, q) -> Float.compare(p[1], q[1]));
        TREES = trees.toArray(new float[0][]);
    }

    /**
     * The woods along the path, each tree one object in the raster, always solid: one that would ever come between the
     * camera and the soul is never there in this run ({@link #plan}), and one off the screen is not drawn.
     */
    static int woods(SvenRaster k, long t, float camZ, int id, int w, int h) {
        boolean snow = com.butcher.Seasonal.christmas();
        for (int i = 0; i < TREES.length; i++) {
            float[] p = TREES[i];
            if (!stands(i) || !onScreen(i, w, h)) continue;
            k.r.object = id++;
            spruce(k, p[0], p[1], (int) p[2], TREE_BLOCK, 0.92f, snow);
        }
        return id;
    }

    /**
     * A spruce as the game grows one: a log trunk and stepped layers of leaves narrowing to the top - one object, so
     * one outline round the whole tree. The trunk stops inside its tip, never through it. At Christmas snow lies on
     * every layer's top and down its sides.
     */
    static void spruce(SvenRaster k, float x, float z, int height, float s, float shade, boolean snow) {
        int[] widths = height >= 9 ? new int[]{5, 3, 4, 2, 3, 1} : new int[]{3, 2, 3, 1};
        float y = s * 2.5f;
        float tip = Math.min(y + widths.length * s, height * s + s);
        float[] X = {1f, 0f, 0f}, Y = {0f, 1f, 0f}, Z = {0f, 0f, 1f};
        // The trunk: log blocks up to the tip, never through it.
        int logs = Math.max(1, Math.round((tip - s / 2f) / s));
        int[] wood = {S_LOG, S_LOG, S_LOG_TOP, S_LOG_TOP, S_LOG, S_LOG};
        k.blocks(x, logs * s / 2f, z, X, Y, Z, s / 2f, logs * s / 2f, s / 2f, s, wood, shade, shade, shade, -1, -1);
        float lr = (McProps.SPRUCE_LEAVES >> 16 & 255) / 255f, lg = (McProps.SPRUCE_LEAVES >> 8 & 255) / 255f, lb = (McProps.SPRUCE_LEAVES & 255) / 255f;
        int[] leaf = {S_LEAVES, S_LEAVES, S_LEAVES, S_LEAVES, S_LEAVES, S_LEAVES};
        for (int i = 0; i < widths.length; i++) {
            float half = widths[i] * s / 2f;
            float layerY = y + i * s;
            if (layerY > height * s + s) break;
            k.blocks(x, layerY, z, X, Y, Z, half, s / 2f, half, s, leaf, lr * shade, lg * shade, lb * shade, snow ? S_SNOW : -1,
                    snow ? S_SNOW_SIDE : -1);
        }
        k.blocks(x, tip, z, X, Y, Z, s / 2f, s / 2f, s / 2f, s, leaf, lr * shade, lg * shade, lb * shade, snow ? S_SNOW : -1, snow ? S_SNOW_SIDE : -1);
    }

    static final int[][] MCTILES = {{0, 0, 16, 16}, {0, 0, 16, 16}, {0, 0, 16, 16}, {0, 0, 16, 16}, {0, 0, 16, 16}, {0, 0, 16, 16}};

    /** A block-sized box of one texture, turned {@code yaw}, its faces at one texel density; snow on it at Christmas. */
    static void block(SvenRaster k, int slot, float x, float y, float z, float hx, float hy, float hz, float yaw, float shade) {
        float cs = (float) Math.cos(yaw), sn = (float) Math.sin(yaw);
        float[] X = {cs, 0f, -sn}, Y = {0f, 1f, 0f}, Z = {sn, 0f, cs};
        boolean snow = com.butcher.Seasonal.christmas();
        int[] slots = {slot, slot, slot, slot, slot, slot};
        k.blocks(x, y, z, X, Y, Z, hx, hy, hz, BLOCK, slots, shade, shade, shade, snow ? S_SNOW : -1, snow ? S_SNOW_SIDE : -1);
    }

    /** The rock at the end of the woods: stone and mossy cobble, one block up, the soul's last stand - one object. */
    static int rock(SvenRaster k, SlayerTimeline tl, long t, long since, float moonOn, int id) {
        float b = BLOCK / 2f;
        k.r.object = id++;
        block(k, S_STONE, 0f, b, END_Z - 0.6f, b * 1.6f, b, b * 1.3f, 0.12f, 0.9f);
        block(k, S_MOSSY, -3.2f, b * 0.6f, END_Z + 0.4f, b * 0.9f, b * 0.6f, b * 0.9f, -0.3f, 0.86f);
        block(k, S_ANDESITE, 3.4f, b * 0.45f, END_Z - 0.2f, b * 0.8f, b * 0.45f, b * 0.8f, 0.4f, 0.84f);
        return id;
    }

    /**
     * What lies on the ground, under everything that stands on it: the moon's light in the clearing round the rock, the
     * soul's own under it as it runs (it flares with the beats), each ending's where it happens, and a soft shadow at
     * the foot of every tree, the ruins, the rock and the body.
     */
    static void ground(ChopScene.Canvas c, SlayerTimeline tl, long t, long since, float[] s, float camZ, float moonOn, boolean win, Ending end,
                       int rgb) {
        Polish.pool(c, 0f, 0.05f, END_Z + 1.5f, 17f, 12f, 0xA9C2E8, 0.2f * moonOn);
        boolean fight = win && end == Ending.MOON && since >= 0;
        float on = fight ? 0f : soulAlpha(tl, t, since) / 0.8f;
        if (on > 0.02f) {
            float flash = beatFlash(t), high = clamp01(s[1] / ROCK_TOP);
            Polish.pool(c, s[0], 0.07f, s[2] + 0.5f, 9.5f + 2.5f * flash, 7f + 2f * flash, SOUL, (0.5f + 0.3f * flash) * on);
            Polish.pool(c, s[0], 0.08f, s[2] + 0.3f, 4.2f, 3.2f, 0xD8FAFF, 0.4f * on * (1f - high));
        }
        if (since >= 0 && win) {
            if (end == Ending.STORM) {
                long b = since - STORM_BOLT;
                if (b >= 0) Polish.pool(c, SPOT_X, 0.08f, SPOT_Z + 1f, 13f, 9f, VIOLET, clamp01(0.9f * (float) Math.exp(-b / 700.0) + 0.3f) * tl.fadeOut(t));
            } else if (end != Ending.MOON) {
                Polish.pool(c, SPOT_X, 0.08f, SPOT_Z + 1f, 13f, 9f, rgb, clamp01(0.8f * (float) Math.exp(-since / 800.0) + 0.25f) * tl.fadeOut(t));
            }
        }
        // Shadows: the body; the clearing's own trees and ruins while they are in sight; the woods' trees; the rock.
        if (t < CORPSE_GONE) Polish.shadow(c, 0.3f, 0.09f, 0.5f, 6.4f, 4.4f, 0.62f);
        if (camZ > -34f) {
            for (float[] p : CLEARING) Polish.shadow(c, p[0], 0.09f, p[1] + 0.3f, p[2], p[2] * 0.85f, 0.58f);
        }
        float focus = ChopScene.depth(ChopScene.fx, ChopScene.fy, ChopScene.fz);
        for (float[] p : TREES) {
            if (p[1] > camZ + 40f || p[1] < camZ - 90f) continue;
            float gone = clamp01((ChopScene.depth(p[0], p[2] * TREE_BLOCK * 0.5f, p[1]) - focus - 20f) / 9f);
            if (gone < 0.999f) Polish.shadow(c, p[0], 0.09f, p[1] + 0.3f, 3.5f, 3f, 0.6f * (1f - gone));
        }
        Polish.shadow(c, 0f, 0.09f, END_Z - 0.2f, 6f, 4.2f, 0.66f);
    }

    /** Where the clearing's trees, ruins and boulders stand ({@link #backdrop}), and how wide a shadow each casts: {x, z, r}. */
    static final float[][] CLEARING = {{-24f, -17f, 3.8f}, {23f, -19f, 3.8f}, {30f, -6f, 3.8f}, {-15f, -10f, 2.6f}, {14f, -12f, 2.6f},
            {17.5f, -7.5f, 2.4f}, {-9.5f, -9f, 3f}, {8.5f, -10.5f, 2.4f}};

    // ================================================================== what is round it

    /**
     * Behind the clearing: spruces, as the Park's and the Hub's woods grow them, and two broken pillars of the Hub's
     * Ruins (where Sven is fought) - stone bricks, mossy and cracked - with a block fallen off one. Each its own object,
     * solid, kept or left out for the whole run as the woods' trees are.
     */
    static int backdrop(SvenRaster k, SlayerTimeline tl, long t, int id, int w, int h) {
        boolean snow = com.butcher.Seasonal.christmas();
        for (int j = 0; j < BACK_TREES; j++) {
            float[] p = BACK_TREE[j];
            int i = TREES.length + j;
            if (!stands(i) || !onScreen(i, w, h)) continue;
            k.r.object = id++;
            spruce(k, p[0], p[1], (int) p[2], BLOCK, 0.95f, snow);
        }
        float b = BLOCK / 2f;
        int r0 = TREES.length + BACK_TREES;
        // The ruins: a pillar of three, its top block knocked askew; a stump of two and a half.
        if (stands(r0) && onScreen(r0, w, h)) {
            k.r.object = id++;
            block(k, S_BRICKS, -15f, b, -10f, b, b, b, 0f, 0.9f);
            block(k, S_MOSSY, -15f, 3 * b, -10f, b, b, b, 0f, 0.88f);
            block(k, S_CRACKED, -14.7f, 5 * b, -10.2f, b, b, b, 0.25f, 0.88f);
        }
        if (stands(r0 + 1) && onScreen(r0 + 1, w, h)) {
            k.r.object = id++;
            block(k, S_CRACKED, 14f, b, -12f, b, b, b, 0f, 0.88f);
            block(k, S_MOSSY, 14f, 3 * b, -12f, b, b, b, 0f, 0.86f);
            block(k, S_BRICKS, 14f, 4.5f * b, -12f, b, b / 2f, b, 0f, 0.86f);
        }
        if (stands(r0 + 2) && onScreen(r0 + 2, w, h)) {
            k.r.object = id++;
            block(k, S_MOSSY, 17.5f, b * 0.9f, -7.5f, b, b * 0.9f, b, 0.5f, 0.88f);
        }
        // A boulder or two of stone at the clearing's back edge.
        if (stands(r0 + 3) && onScreen(r0 + 3, w, h)) {
            k.r.object = id++;
            block(k, S_STONE, -9.5f, b * 0.8f, -9f, b * 1.3f, b * 0.8f, b * 1.1f, 0.3f, 0.82f);
        }
        if (stands(r0 + 4) && onScreen(r0 + 4, w, h)) {
            k.r.object = id++;
            block(k, S_ANDESITE, 8.5f, b * 0.6f, -10.5f, b, b * 0.6f, b * 0.9f, -0.2f, 0.82f);
        }
        return id;
    }

    /** Ferns: at the clearing's back, nearest us, and at the trees' feet along the path - cutout, never outlined. */
    static void ferns(SvenRaster k, long t, float camZ) {
        k.r.object = ModelRaster.INKLESS;
        int grass = McProps.GRASS;
        // Never popping in or out by distance (0.4.40): drawn whenever they are on the screen; a tree's fern goes with it.
        float[][] at = {{-16f, -4f, 2.6f}, {17f, -3f, 2.4f}, {-10f, -12f, 2.2f}, {9f, -13f, 2.3f}, {-4f, -11f, 2f},
                {-14f, 7f, 2.8f}, {-8f, 12f, 2.2f}, {10.5f, 9.5f, 2.6f}, {15f, 5.5f, 3f}, {2f, 13f, 2f}};
        for (float[] f : at) {
            if (!onFloor(f[0], f[1], camZ) || !fernOnScreen(f[0], f[1], f[2])) continue;
            k.cross(S_FERN, f[0], 0f, f[1], f[2], 0.2f * (float) Math.sin(t / 900.0 + f[0]), grass);
        }
        for (int i = 0; i < TREES.length; i += 2) {
            float[] p = TREES[i];
            float fx = p[0] * 0.7f;
            if (!stands(i) || !onFloor(fx, p[1] + 2f, camZ) || !fernOnScreen(fx, p[1] + 2f, 2.4f)) continue;
            k.cross(S_FERN, fx, 0f, p[1] + 2f, 2.4f, 0.2f * (float) Math.sin(t / 900.0 + i), grass);
        }
        k.r.object = 0;
    }

    /**
     * Whether the path's floor ({@link #trail}) lies whole under (x, z) now - its tiles cover only round the camera and
     * thin out to the sides and far off. A fern off it stood on the dimmed game and read as floating (the user, 0.4.42).
     */
    static boolean onFloor(float x, float z, float camZ) {
        float b = 4f;
        if (z < camZ - 46f + b || z > camZ + 30f - b) return false;
        if (z < END_Z - 26f + 14f) return false;
        return Math.abs(x + b / 2f) < 26f * (1f - 0.3f);
    }

    static boolean fernOnScreen(float x, float z, float size) {
        ChopScene.project(x, size / 2f, z);
        float r = size * ChopScene.size;
        return ChopScene.P[0] > -r && ChopScene.P[0] < screenW + r && ChopScene.P[1] > -r && ChopScene.P[1] < screenH + r;
    }

    static int screenW = 640, screenH = 360;

    /** What lies flat on the ground in front: bones (its kills). Under everything that stands. */
    static void foregroundFlat(ChopScene.Canvas c, long t) {
        if (t > 2600) return;
        McProps.flat(c, BONE, -6.5f, 0.06f, 8.5f, 1.8f, 0.6f, 0xE8E2D0, 1f);
        McProps.flat(c, BONE, 7.5f, 0.06f, 9.6f, 1.6f, -0.5f, 0xE8E2D0, 1f);
        McProps.flat(c, BONE, -11f, 0.06f, 10.5f, 1.5f, 1.9f, 0xE8E2D0, 1f);
    }

    /** One box of the game's model, posed: a pivot, a pitch about X, the box's corner and size, its texture offset. */
    static final class Part {
        float px, py, pz, rot, x0, y0, z0, sx, sy, sz;
        int u, v;
        float cx, cy, cz, hx, hy, hz;
        float[] X, Y, Z;
        int[][] rects;

        static Part of(float px, float py, float pz, float rot, float x0, float y0, float z0, float sx, float sy, float sz, int u, int v) {
            Part p = new Part();
            p.px = px;
            p.py = py;
            p.pz = pz;
            p.rot = rot;
            p.x0 = x0;
            p.y0 = y0;
            p.z0 = z0;
            p.sx = sx;
            p.sy = sy;
            p.sz = sz;
            p.u = u;
            p.v = v;
            p.rects = SlayerScene.uv(u, v, (int) sx, (int) sy, (int) sz);
            return p;
        }

        /**
         * Into the scene: the model's +y is down and its front is -z (the game's), so its x, -y, -z go along the
         * scene's X, up and forward F. The box's own axes are the model's turned by its pitch.
         */
        void place(float ox, float oy, float oz, float[] X, float[] Yw, float[] F, float ws) {
            float[] cen = point(px, py, pz, rot, x0 + sx / 2f, y0 + sy / 2f, z0 + sz / 2f, ox, oy, oz, X, Yw, F, ws);
            cx = cen[0];
            cy = cen[1];
            cz = cen[2];
            float cs = (float) Math.cos(rot), sn = (float) Math.sin(rot);
            this.X = X;
            // The box's up is the model's -y turned: cos * up + sin * forward; its front the model's -z turned.
            this.Y = new float[]{cs * Yw[0] + sn * F[0], cs * Yw[1] + sn * F[1], cs * Yw[2] + sn * F[2]};
            this.Z = new float[]{-sn * Yw[0] + cs * F[0], -sn * Yw[1] + cs * F[1], -sn * Yw[2] + cs * F[2]};
            hx = sx / 2f * ws;
            hy = sy / 2f * ws;
            hz = sz / 2f * ws;
        }

        /** A point given in a part's frame (pivot, pitch, local), in the scene. */
        static float[] point(float px, float py, float pz, float rot, float lx, float ly, float lz, float ox, float oy, float oz,
                             float[] X, float[] Yw, float[] F, float ws) {
            float cs = (float) Math.cos(rot), sn = (float) Math.sin(rot);
            float mx = px + lx, my = py + ly * cs - lz * sn, mz = pz + ly * sn + lz * cs;
            // Model to scene: x along X, (24 - y) up, -z along F.
            float up = (24f - my) * ws, fw = -mz * ws, rt = mx * ws;
            return new float[]{ox + rt * X[0] + up * Yw[0] + fw * F[0], oy + rt * X[1] + up * Yw[1] + fw * F[1], oz + rt * X[2] + up * Yw[2] + fw * F[2]};
        }
    }


    /**
     * Rings of sound off the soul's muzzle as it howls on the rock - celeste for the Celeste Dye, whose moon it howls on at.
     */
    static void howlRings(ChopScene.Canvas c, SlayerTimeline tl, long t, long since, Ending end, int w, int h) {
        if (t < HOWL) return;
        boolean moon = since >= 0 && end == Ending.MOON && tl.drop().win();
        if (since >= 0 && !moon && !(end == Ending.STORM && tl.drop().win() && since < STORM_BOLT)) return;
        ChopScene.project(muzzle[0], muzzle[1], muzzle[2]);
        float x = ChopScene.P[0], y = ChopScene.P[1];
        for (int r = 0; r < 12; r++) {
            // The Celeste Dye's fight has howls of its own, in its light: these stop at the reveal.
            if (moon && HOWL + r * 300L > SlayerTimeline.REVEAL) break;
            long d = t - HOWL - r * 300L;
            if (d < 0 || d > 1000) continue;
            float k = d / 1000f;
            float dd = h * (0.04f + 0.3f * easeOut(k));
            int col = moon ? (r % 2 == 0 ? CELESTE : 0xFFFFFF) : (r % 2 == 0 ? SOUL : 0xDCE6F5);
            SlayerFx.ring(c, x - dd * 0.2f, y - dd * 0.35f, dd, dd * 0.75f, a((1f - k) * 0.45f * soulAlpha(tl, t, since) / 0.8f) | col);
        }
    }

    // ================================================================== the outcomes

    static void bust(ChopScene.Canvas c, SlayerTimeline tl, long t, long since, int w, int h) {
        // Gone: it comes apart into blue embers that drift up off the rock and go out.
        long seed = tl.seed();
        // Each its own life and size: flung out quick and slowing, lifting, a short tail under it, shrinking as it dies.
        for (int k = 0; k < 46; k++) {
            float life = 1150f + 650f * rnd(seed, k, 85);
            float pick = rnd(seed, k, 86);
            int big = pick < 0.2f ? 3 : pick < 0.55f ? 2 : 1;
            for (int tr = 0; tr < 3; tr++) {
                float u = (since - rnd(seed, k, 81) * 260 - tr * 45f) / life;
                if (u <= 0f || u >= 1f) continue;
                float e = 1f - (1f - u) * (1f - u);
                ChopScene.project(SPOT_X + (rnd(seed, k, 82) - 0.5f) * 10f * (0.2f + 0.8f * e) + (float) Math.sin(since / 320.0 + k) * 0.5f * u,
                        SPOT_Y + 1f + rnd(seed, k, 83) * 4f + (4f + 4.5f * rnd(seed, k, 87)) * u, SPOT_Z + (rnd(seed, k, 84) - 0.5f) * 3f);
                int size = Math.max(1, (u < 0.45f ? big : big - 1) - tr);
                square(c, ChopScene.P[0], ChopScene.P[1], size, a((1f - u) * (tr == 0 ? 0.95f : 0.45f / tr)) | (tr == 0 && k % 4 == 0 ? 0xFFFFFF : tr == 2 ? SOUL_DEEP : SOUL));
            }
        }
    }

    static void plainWin(ChopScene.Canvas c, SlayerTimeline tl, long t, long since, int w, int h, int rgb) {
        ChopScene.project(SPOT_X, SPOT_Y + 2f, SPOT_Z);
        float x = ChopScene.P[0], y = ChopScene.P[1];
        ChopScene.glow(c, x, y, h * 0.45f, rgb, 0.45f * (float) Math.exp(-since / 900.0) + 0.1f);
        Polish.burst(c, x, y, since, 1000, 34, h * 0.6f, tl.seed() + 3, new int[]{rgb, 0xFFFFFF, 0xD8E4F8}, 1f, h * 0.8f);
    }

    // ---- the Overflux Capacitor

    /** When the bolt lands, after the reveal. */
    static final long STORM_BOLT = 1500;

    static void storm(ChopScene.Canvas c, SlayerTimeline tl, long t, long since, int w, int h) {
        long seed = tl.seed();
        ChopScene.project(SPOT_X, SPOT_Y, SPOT_Z);
        float x = ChopScene.P[0], y = ChopScene.P[1];
        // Before the bolt: the charge gathering in the ground where it fell, a spark here and there.
        if (since > 500 && since < STORM_BOLT) {
            float k = (since - 500) / (float) (STORM_BOLT - 500);
            for (int i = 0; i < 3; i++) {
                long ph = (since + i * 173) % 260;
                if (ph > 70 || rnd(seed, (int) (since / 260) * 7 + i, 11) > k + 0.2f) continue;
                arc(c, x + (rnd(seed, (int) (since / 260) * 7 + i, 12) - 0.5f) * h * 0.22f, y + h * 0.02f, h * 0.05f, seed + since / 70 + i, 0.6f);
            }
        }
        long b = since - STORM_BOLT;
        if (b >= 0) {
            // The bolt: from above the top of the screen down to the spot, in twice, then gone.
            boolean on = b < 70 || (b > 120 && b < 210);
            if (on) {
                // Its halo: the glow laid along it, violet, and near white down its middle.
                float top = -h * 0.05f, bx0 = x - h * 0.16f, len = (float) Math.hypot(x - bx0, y - top);
                float rot = (float) Math.toDegrees(Math.atan2(y - top, x - bx0)), soft = ChopScene.calm ? 0.5f : 1f;
                c.sprite(Polish.GLOW, (bx0 + x) / 2f, (top + y) / 2f, len * 1.2f, h * 0.2f, rot, a(0.5f * soft) | VIOLET);
                c.sprite(Polish.GLOW, (bx0 + x) / 2f, (top + y) / 2f, len * 1.1f, h * 0.07f, rot, a(0.45f * soft) | VIOLET_HOT);
                bolt(c, x, y, h, seed + (b < 100 ? 0 : 1));
            }
            if (b < 260) ChopScene.glow(c, x, y, h * 0.5f, VIOLET, 0.6f * (1f - b / 260f));
            Polish.burst(c, x, y, b, 900, 40, h * 0.7f, seed + 21, new int[]{VIOLET, VIOLET_HOT, 0xFFFFFF}, 1f, h * 0.9f);
            Polish.burst(c, x, y, b, 700, 18, h * 0.35f, seed + 23, new int[]{0x5A5660, 0x8A8690}, 0.8f, h * 1.1f);
            // The ground holds it: a scorch and cracks glowing, arcs crawling over it, now and then to a pup.
            float hold = clamp01(b / 300f) * tl.fadeOut(t);
            scorch(c, x, y, h, seed, hold, t);
            for (int i = 0; i < 4; i++) {
                long ph = (b + i * 211) % 380;
                if (ph > 90) continue;
                float ax = x + (rnd(seed, (int) (b / 380) * 5 + i, 31) - 0.5f) * h * 0.3f;
                arc(c, ax, y - h * 0.01f, h * (0.05f + 0.04f * rnd(seed, i, 32)), seed + b / 60 + i * 9, hold);
            }
            stormItem(c, tl, t, since, h);
        }
    }

    /** The capacitor itself, small on the rock after the bolt, until it rises into the showcase. */
    static void stormItem(ChopScene.Canvas c, SlayerTimeline tl, long t, long since, int h) {
        long b = since - STORM_BOLT;
        if (b < 0 || t >= tl.arrive() - 450) return;
        ChopScene.project(SPOT_X, SPOT_Y, SPOT_Z);
        float x = ChopScene.P[0], y = ChopScene.P[1];
        float in = clamp01((b - 250) / 400f);
        ChopScene.showItem(c, x, y - h * 0.05f, h * 0.07f * in, ChopScene.sceneAlpha * in, 20f + 8f * (float) Math.sin(t / 300.0));
    }

    /** One bolt of cells: jagged, a branch off it, a bright core and a violet edge. */
    static void bolt(ChopScene.Canvas c, float x, float y, int h, long seed) {
        float top = -h * 0.05f;
        int n = 9;
        float px = x - h * 0.16f, py = top;
        for (int i = 1; i <= n; i++) {
            float k = i / (float) n;
            float nx = i == n ? x : x - h * 0.16f * (1f - k) + (rnd(seed, i, 1) - 0.5f) * h * 0.09f;
            float ny = top + (y - top) * k;
            SlayerFx.pline(c, px, py, nx, ny, 3, a(0.55f) | VIOLET, false);
            SlayerFx.pline(c, px, py, nx, ny, 1, a(1f) | 0xFFFFFF, false);
            if (i == 4) {
                float bx = nx - h * 0.09f, by = ny + h * 0.06f;
                SlayerFx.pline(c, nx, ny, bx, by, 1, a(0.8f) | VIOLET_HOT, false);
                SlayerFx.pline(c, bx, by, bx - h * 0.02f, by + h * 0.06f, 1, a(0.6f) | VIOLET_HOT, false);
            }
            px = nx;
            py = ny;
        }
    }

    /** A short arc: a few cells' zigzag up out of the stone. */
    static void arc(ChopScene.Canvas c, float x, float y, float len, long seed, float alpha) {
        if (alpha <= 0.02f) return;
        float ang = (float) (-Math.PI / 2 + (rnd(seed, 0, 41) - 0.5f) * 1.6);
        zig(c, x, y, x + (float) Math.cos(ang) * len, y + (float) Math.sin(ang) * len, seed, 4, len * 0.35f, a(alpha) | VIOLET_HOT, 1);
    }

    /** A zigzag of cells from one point to another: {@code n} kinks, each pushed off the line by up to {@code jag}. */
    static void zig(ChopScene.Canvas c, float x0, float y0, float x1, float y1, long seed, int n, float jag, int argb, int thick) {
        float dx = x1 - x0, dy = y1 - y0, len = (float) Math.sqrt(dx * dx + dy * dy);
        if (len < 1f) return;
        float nx = -dy / len, ny = dx / len;
        float px = x0, py = y0;
        for (int i = 1; i <= n; i++) {
            float k = i / (float) n;
            float off = i == n ? 0f : (rnd(seed, i, 43) - 0.5f) * 2f * jag;
            float qx = x0 + dx * k + nx * off, qy = y0 + dy * k + ny * off;
            SlayerFx.pline(c, px, py, qx, qy, thick, argb, i > 1);
            px = qx;
            py = qy;
        }
    }

    /** The stone where it struck: black, cracked, the cracks glowing violet and pulsing. */
    static void scorch(ChopScene.Canvas c, float x, float y, int h, long seed, float alpha, long t) {
        if (alpha <= 0.02f) return;
        int gx = SlayerFx.g(x), gy = SlayerFx.g(y);
        int r = Math.max(3, Math.round(h * 0.035f / U));
        for (int j = -r / 2; j <= r / 2; j++) {
            for (int i = -r; i <= r; i++) {
                if (i * i / (float) (r * r) + j * j / (float) (r * r / 4f + 1) > 1f) continue;
                SlayerFx.cells(c, gx + i, gy + j, 1, 1, a(alpha * 0.75f) | 0x16131C);
            }
        }
        float pulse = 0.65f + 0.35f * (float) Math.sin(t / 140.0);
        for (int k = 0; k < 5; k++) {
            double ang = rnd(seed, k, 61) * Math.PI * 2;
            float len = h * (0.04f + 0.05f * rnd(seed, k, 62));
            zig(c, x, y, x + (float) Math.cos(ang) * len, y + (float) Math.sin(ang) * len * 0.45f, seed + k, 3, len * 0.2f,
                    a(alpha * pulse) | VIOLET, 1);
        }
    }


    // ================================================================== the Hunt's light, in the world (0.4.39)

    /**
     * Every glow, flame, burst, ring and puff of the Hunt, in the {@link #FX} raster: in the world, added onto what is
     * there, hidden by whatever is nearer - built from the game's own particles, as the Celeste Dye's fight is. Until
     * 0.4.39 these were flat pixel squares and rings laid over the 3D (the user: "no rendering flaws").
     */
    static boolean huntFx(SvenRaster k, SlayerTimeline tl, long t, long since, float[] s, boolean win, Ending end, int rgb) {
        long seed = tl.seed();
        deathPuffs(k, t, seed);
        float alpha = soulAlpha(tl, t, since) / 0.8f;
        if (alpha > 0.02f) {
            float flash = beatFlash(t);
            float[] back = CelesteFx.toCamera();
            float cx = s[0], cy = s[1] + 3f, cz = s[2];
            CelesteFx.glow(k, cx - back[0] * 5f, cy - back[1] * 5f, cz - back[2] * 5f, 8f + 3f * flash, SOUL_DEEP, (0.3f + 0.25f * flash) * alpha);
            soulFlame(k, t, seed, alpha);
        }
        beatBursts(k, t, seed, alpha);
        howlLight(k, tl, t, since, end, win);
        if (since >= 0) {
            if (!win) bustLight(k, since, seed);
            else if (end == Ending.STORM) stormLight(k, tl, t, since, seed);
            else if (end != Ending.MOON) winLight(k, since, seed, rgb);
        }
        return true;
    }

    /** The death puffs off the body at the start: the game's own smoke, grey, hiding rather than glowing. */
    static void deathPuffs(SvenRaster k, long t, long seed0) {
        if (t > 1300) return;
        long seed = seed0 + 77;
        for (int i = 0; i < 22; i++) {
            float life = 380f + 520f * rnd(seed, i, 1);
            long d = t - (long) (rnd(seed, i, 2) * 80);
            if (d < 0 || d > life) continue;
            float u = d / life;
            float sz = (2.2f + 1.6f * rnd(seed, i, 6)) * (0.7f + 0.5f * u);
            int frame = Math.min(CelesteFx.frames(CelesteFx.SMOKE) - 1, (int) (u * CelesteFx.frames(CelesteFx.SMOKE)));
            CelesteFight.dustSprite(k, frame, (rnd(seed, i, 3) - 0.5f) * 9f, 1f + rnd(seed, i, 4) * 5f + u * 2.5f, (rnd(seed, i, 5) - 0.5f) * 6f,
                    sz, sz, rnd(seed, i, 7) * 6f, 0xD8D8D8, 0.9f * (1f - u * u), 0);
        }
    }

    /** Its flame: soul fire off its back, rising and left behind as it runs - white where it starts, down to deep blue. */
    static void soulFlame(SvenRaster k, long t, long seed, float alpha) {
        for (int i = 0; i < 36; i++) {
            float period = 520f + 180f * rnd(seed, i, 74);
            float age = (t + rnd(seed, i, 71) * period) % period;
            long born = t - (long) age;
            if (born < RISE) continue;
            float[] o = soul(born);
            float u = age / period;
            float x = o[0] + (rnd(seed, i, 72) - 0.5f) * 3.6f, z = o[2] + (rnd(seed, i, 73) - 0.5f) * 3.6f;
            float y = o[1] + 3.6f + 1.4f * rnd(seed, i, 75) + (3f + 2.5f * rnd(seed, i, 76)) * age / 1000f;
            float sway = 0.5f * (float) Math.sin(t / 130.0 + i * 1.3) * u;
            float sz = (1.4f - 1.0f * u) * (0.8f + 0.4f * rnd(seed, i, 77));
            int col = u < 0.3f ? ChopScene.mix(0xD8FCFF, SOUL, u / 0.3f) : ChopScene.mix(SOUL, SOUL_DEEP, (u - 0.3f) / 0.7f);
            CelesteFx.sprite(k, CelesteFx.SOUL_FIRE, 0, x + sway, y, z, sz, sz * 1.25f, 0f, col, (float) Math.pow(1f - u, 1.2) * 0.85f * alpha, 0);
        }
    }

    /** On each beat the soul flares: a ring off it and sparks thrown out. */
    static void beatBursts(SvenRaster k, long t, long seed, float alpha) {
        for (int i = 0; i < SlayerTimeline.BEATS.length; i++) {
            long d = t - SlayerTimeline.BEATS[i];
            if (d < 0 || d > 700) continue;
            float[] o = soul(SlayerTimeline.BEATS[i]);
            float[] at = {o[0], o[1] + 3.2f, o[2]};
            float u = d / 700f;
            float on = Math.max(0.4f, alpha);
            CelesteFx.disc(k, CelesteFx.RING, 0, at[0], at[1], at[2], CelesteFx.toCamera(), 1.5f + 6.5f * easeOut(u), i * 0.9f, 0xDCF8FF,
                    0.7f * (1f - u) * (1f - u) * on, 0);
            CelesteFx.glow(k, at[0], at[1], at[2], 4.5f * (1f - u), SOUL, 0.6f * (1f - u) * on);
            CelesteFight.sparks(k, at, d, 14, 16f, seed + 300 + i, SOUL, 520f, 0.3f, new float[]{0f, 0.5f, 0f});
        }
    }

    /** The howl: rings off its muzzle, out along the way it lifts its head - up to the reveal (the storm's to the bolt). */
    static void howlLight(SvenRaster k, SlayerTimeline tl, long t, long since, Ending end, boolean win) {
        if (t < HOWL) return;
        boolean moon = since >= 0 && end == Ending.MOON && win;
        if (since >= 0 && !moon && !(end == Ending.STORM && win && since < STORM_BOLT)) return;
        float[] o = soul(t);
        float face = o[3], howl = o[5];
        float[] n = {(float) Math.sin(face), 1.1f * howl, -(float) Math.cos(face)};
        CelesteFx.norm(n);
        float pres = soulPresence(tl, t, since);
        for (int r = 0; r < 12; r++) {
            if (end == Ending.MOON && win && HOWL + r * 300L > SlayerTimeline.REVEAL) break;
            long d = t - HOWL - r * 300L;
            if (d < 0 || d > 950) continue;
            float u = d / 950f;
            float out = 0.8f + 11f * easeOut(u);
            int col = r % 2 == 0 ? SOUL : 0xE6F4FF;
            CelesteFx.disc(k, CelesteFx.RING, 0, muzzle[0] + n[0] * out, muzzle[1] + n[1] * out, muzzle[2] + n[2] * out, n,
                    0.8f + 4.8f * easeOut(u), r * 0.7f, col, (1f - u) * 0.7f * pres, 0);
        }
    }

    /** A bust: the soul comes apart on the rock - the game's own soul particles drift up off it, and its fire goes out. */
    static void bustLight(SvenRaster k, long since, long seed) {
        if (since > 2400) return;
        float[] at = {SPOT_X, SPOT_Y + 3f, SPOT_Z};
        if (since < 500) {
            float u = since / 500f;
            CelesteFx.glow(k, at[0], at[1], at[2], 6f * (1f - 0.5f * u), SOUL_DEEP, 0.5f * (1f - u));
        }
        for (int i = 0; i < 34; i++) {
            float life = 1000f + 700f * rnd(seed, i, 85);
            float u = (since - rnd(seed, i, 81) * 300f) / life;
            if (u <= 0f || u >= 1f) continue;
            float e = 1f - (1f - u) * (1f - u);
            float x = at[0] + (rnd(seed, i, 82) - 0.5f) * 7f * (0.3f + 0.7f * e) + (float) Math.sin(since / 320.0 + i) * 0.5f * u;
            float y = at[1] - 1.5f + rnd(seed, i, 83) * 3.5f + (3.5f + 4f * rnd(seed, i, 87)) * u;
            float z = at[2] + (rnd(seed, i, 84) - 0.5f) * 4f;
            if (i % 4 == 0) {
                int frames = CelesteFx.frames(CelesteFx.SOUL);
                CelesteFx.sprite(k, CelesteFx.SOUL, Math.min(frames - 1, (int) (u * frames)), x, y, z, 1.5f, 0f, 0xE8FBFF, 0.9f * (1f - u));
            } else {
                float sz = (0.9f - 0.6f * u) * (0.8f + 0.5f * rnd(seed, i, 86));
                CelesteFx.sprite(k, CelesteFx.SOUL_FIRE, 0, x, y, z, sz, sz * 1.25f, 0f, ChopScene.mix(SOUL, SOUL_DEEP, u), 0.8f * (1f - u), 0);
            }
        }
        if (since < 900) {
            for (int i = 0; i < 6; i++) {
                float u = since / 900f;
                float sz = 2.5f + 2f * u;
                int frame = Math.min(CelesteFx.frames(CelesteFx.SMOKE) - 1, (int) (u * CelesteFx.frames(CelesteFx.SMOKE)));
                CelesteFight.dustSprite(k, frame, at[0] + (rnd(seed, i, 91) - 0.5f) * 4f, at[1] - 1f + u * 2f + rnd(seed, i, 92),
                        at[2] + (rnd(seed, i, 93) - 0.5f) * 2f, sz, sz, rnd(seed, i, 94) * 6f, 0x8E98A8, 0.6f * (1f - u), 0);
            }
        }
    }

    /** A win: the soul bursts in the drop's colour - a flash, two rings and sparks thrown up, then glitter settling. */
    /** How much bigger a plain drop stands in its showcase (the user, 0.4.42: it was very small). */
    static final float PLAIN_SIZE = 1.35f;
    /** When the drop comes out of the light: as the showcase starts to raise it (SlayerTimeline.rise, arrive - 450). */
    static final long POOF_AT = 400;

    /**
     * The drop arriving: the game's own puff - the smoke a mob dies in, white - bursting out where it appears, a flash at
     * its heart and a few glints of its colour, so it comes out of something instead of fading in (the user, 0.4.42).
     */
    static void itemPoof(SvenRaster k, long d, long seed, int rgb) {
        if (d < 0 || d > 1100) return;
        float[] at = {SPOT_X, SPOT_Y + 2.5f, SPOT_Z};
        CelesteFx.glow(k, at[0], at[1], at[2], 7f + 6f * easeOut(Math.min(1f, d / 220f)), 0xFFFFFF,
                0.85f * (float) Math.exp(-d / 180.0));
        int frames = CelesteFx.frames(CelesteFx.SMOKE);
        // Wider than the drop stands (its showcase is ~5 units across here), so the puff billows out past its edges.
        for (int i = 0; i < 28; i++) {
            float life = 520f + 420f * rnd(seed, i, 91);
            float u = (d - rnd(seed, i, 92) * 70f) / life;
            if (u <= 0f || u >= 1f) continue;
            double ang = rnd(seed, i, 93) * Math.PI * 2;
            float lift = (rnd(seed, i, 94) - 0.4f) * 1.2f;
            float out = (3.6f + 3.6f * rnd(seed, i, 95)) * easeOut(u);
            float x = at[0] + (float) Math.cos(ang) * out, y = at[1] + lift * out * 0.55f + 1.4f * u,
                    z = at[2] + (float) Math.sin(ang) * out * 0.6f;
            float sz = (2.2f + 1.6f * rnd(seed, i, 96)) * (0.7f + 0.8f * u);
            int frame = Math.min(frames - 1, (int) (u * frames));
            CelesteFight.dustSprite(k, frame, x, y, z, sz, sz, rnd(seed, i, 97) * 6f, i % 4 == 0 ? ChopScene.mix(rgb, 0xFFFFFF, 0.6f)
                    : 0xF2F2F2, 0.95f * (1f - u * u), 0);
        }
        CelesteFight.sparks(k, at, d, 18, 16f, seed + 9, rgb, 650f, 0.25f, new float[]{0f, 0.6f, 0f});
    }

    static void winLight(SvenRaster k, long since, long seed, int rgb) {
        itemPoof(k, since - POOF_AT, seed, rgb);
        float[] at = {SPOT_X, SPOT_Y + 3f, SPOT_Z};
        float u = Math.min(1f, since / 1100f);
        CelesteFx.glow(k, at[0], at[1], at[2], 10f * (1f - 0.4f * u), rgb, 0.65f * (float) Math.exp(-since / 500.0) + 0.08f);
        if (since < 700) {
            float v = since / 700f;
            CelesteFx.disc(k, CelesteFx.RING, 0, at[0], at[1], at[2], CelesteFx.toCamera(), 1.5f + 8f * easeOut(v), 0f, 0xFFFFFF,
                    0.55f * (1f - v) * (1f - v), 0);
            CelesteFx.disc(k, CelesteFx.RING, 0, at[0], SPOT_Y + 0.1f, at[2], new float[]{0f, 1f, 0f}, 2f + 11f * easeOut(v), 0f, rgb,
                    0.7f * (1f - v), 0);
        }
        CelesteFight.sparks(k, at, since, 36, 22f, seed + 3, rgb, 900f, 0.35f, new float[]{0f, 0.8f, 0f});
        for (int i = 0; i < 16; i++) {
            float life = 900f + 600f * rnd(seed, i, 41);
            float v = (since - 120f - rnd(seed, i, 42) * 500f) / life;
            if (v <= 0f || v >= 1f) continue;
            int frames = CelesteFx.frames(CelesteFx.GLITTER);
            CelesteFx.sprite(k, CelesteFx.GLITTER, (int) (v * frames) % frames, at[0] + (rnd(seed, i, 43) - 0.5f) * 9f,
                    at[1] + (rnd(seed, i, 44) - 0.3f) * 6f - 1.5f * v, at[2] + (rnd(seed, i, 45) - 0.5f) * 4f, 0.9f, 0f, rgb,
                    (float) Math.sin(Math.PI * v));
        }
    }

    /** The Overflux Capacitor: the charge crackling where it fell, then the bolt from the sky, and the rock holding it. */
    static void stormLight(SvenRaster k, SlayerTimeline tl, long t, long since, long seed) {
        float[] spot = {SPOT_X, SPOT_Y, SPOT_Z};
        if (since > 500 && since < STORM_BOLT) {
            float kk = (since - 500) / (float) (STORM_BOLT - 500);
            for (int i = 0; i < 3; i++) {
                long ph = (since + i * 173) % 260;
                int gen = (int) (since / 260) * 7 + i;
                if (ph > 70 || rnd(seed, gen, 11) > kk + 0.2f) continue;
                float ax = spot[0] + (rnd(seed, gen, 12) - 0.5f) * 5f, az = spot[2] + (rnd(seed, gen, 13) - 0.5f) * 3f;
                CelesteFx.bolt(k, new float[]{ax, spot[1], az}, new float[]{ax + (rnd(seed, gen, 14) - 0.5f) * 1.5f, spot[1] + 1.2f + 1.5f * rnd(seed, gen, 15), az},
                        seed + gen, since, 4, 0.35f, 0.12f, VIOLET, 0.8f);
            }
        }
        long b = since - STORM_BOLT;
        if (b < 0) return;
        float fade = tl.fadeOut(t);
        if (b < 70 || (b > 120 && b < 210)) {
            float[] top = {spot[0] - 9f, spot[1] + 46f, spot[2] - 3f};
            CelesteFx.bolt(k, top, spot, seed + (b < 100 ? 0 : 1), 0, 10, 2.2f, 0.45f, VIOLET, 1f);
            CelesteFx.glow(k, spot[0], spot[1] + 6f, spot[2], 9f, VIOLET, 0.35f);
        }
        if (b < 400) {
            float u = b / 400f;
            CelesteFx.glow(k, spot[0], spot[1] + 1f, spot[2], 11f * (1f - 0.5f * u), VIOLET, 0.75f * (1f - u));
            CelesteFx.disc(k, CelesteFx.RING, 0, spot[0], spot[1] + 0.1f, spot[2], new float[]{0f, 1f, 0f}, 2f + 14f * easeOut(u), 0f, VIOLET_HOT,
                    0.8f * (1f - u), 0);
        }
        float[] at = {spot[0], spot[1] + 0.6f, spot[2]};
        CelesteFight.sparks(k, at, b, 34, 24f, seed + 21, VIOLET, 900f, 0.35f, new float[]{0f, 1f, 0f});
        if (b < 1000) {
            for (int i = 0; i < 8; i++) {
                float u = b / 1000f;
                float sz = 2.2f + 2.5f * u;
                int frame = Math.min(CelesteFx.frames(CelesteFx.SMOKE) - 1, (int) (u * CelesteFx.frames(CelesteFx.SMOKE)));
                CelesteFight.dustSprite(k, frame, spot[0] + (rnd(seed, i, 31) - 0.5f) * 6f * (0.4f + u), spot[1] + 0.5f + 2.5f * u * rnd(seed, i, 32),
                        spot[2] + (rnd(seed, i, 33) - 0.5f) * 3f, sz, sz, rnd(seed, i, 34) * 6f, 0x6A6670, 0.55f * (1f - u), 0);
            }
        }
        // The rock holds the charge: a scorch on its top, cracks glowing through it, arcs crawling over it.
        float hold = clamp01(b / 300f) * fade;
        if (hold > 0.02f) {
            k.r.additive = false;
            k.r.translucent = true;
            CelesteFx.disc(k, CelesteFx.GLOW, 0, spot[0], spot[1] + 0.06f, spot[2], new float[]{0f, 1f, 0f}, 3.2f, 0f, 0x16131C, 0.75f * hold, 0);
            k.r.translucent = false;
            k.r.additive = true;
            float pulse = 0.65f + 0.35f * (float) Math.sin(t / 140.0);
            for (int i = 0; i < 5; i++) {
                double ang = rnd(seed, i, 61) * Math.PI * 2;
                float len = 1.4f + 1.6f * rnd(seed, i, 62);
                CelesteFx.bolt(k, new float[]{spot[0], spot[1] + 0.08f, spot[2]},
                        new float[]{spot[0] + (float) Math.cos(ang) * len, spot[1] + 0.08f, spot[2] + (float) Math.sin(ang) * len * 0.8f},
                        seed + i * 13, 0, 3, 0.25f, 0.1f, VIOLET, hold * pulse);
            }
            for (int i = 0; i < 4; i++) {
                long ph = (b + i * 211) % 380;
                if (ph > 90) continue;
                int gen = (int) (b / 380) * 5 + i;
                float ax = spot[0] + (rnd(seed, gen, 31) - 0.5f) * 5f, az = spot[2] + (rnd(seed, gen, 35) - 0.5f) * 3f;
                CelesteFx.bolt(k, new float[]{ax, spot[1], az}, new float[]{ax + (rnd(seed, gen, 36) - 0.5f) * 1.2f, spot[1] + 1f + rnd(seed, gen, 37), az},
                        seed + b / 60 + i * 9, b, 4, 0.3f, 0.1f, VIOLET_HOT, hold);
            }
        }
    }

}
