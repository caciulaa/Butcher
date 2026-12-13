package com.butcher.render;

import com.butcher.anim.SlayerTimeline;
import com.butcher.anim.SlayerTimeline.Drop;
import com.butcher.anim.SlayerTimeline.Ending;

import com.butcher.render.art.ChestArt;

import static com.butcher.anim.SlayerTimeline.backOut;
import static com.butcher.anim.SlayerTimeline.clamp01;
import static com.butcher.anim.SlayerTimeline.ease;
import static com.butcher.anim.SlayerTimeline.easeIn;
import static com.butcher.anim.SlayerTimeline.easeOut;
import static com.butcher.render.SlayerFx.U;
import static com.butcher.render.SlayerFx.a;
import static com.butcher.render.SlayerFx.rnd;
import static com.butcher.render.SlayerFx.square;

/**
 * Necron's Chest - Floor VII's and Master Mode Floor VII's Bedrock Chest, on the slayers' clock ({@link SlayerTimeline})
 * and drawn the same way. The chest stands on a dais between four pillars; on each beat one of the four Wither Lords'
 * fires lights on its pillar - Maxor's, Storm's, Goldor's, Necron's - and its fire runs along the floor to the chest,
 * which jolts on its hinge. The last holds to the reveal with light at the seam; then the lid goes up.
 *
 * <ul>
 *   <li><b>The scrolls</b> ({@link Ending#SCROLL}): Implosion pulls three rings in and bursts; Shadow Warp blinks the
 *       scroll about in puffs of shadow; Wither Shield closes a golden shield round it.</li>
 *   <li><b>Necron's Handle</b> ({@link Ending#LORDS}): the four fires pour off their pillars into the chest, and it
 *       answers with a column of gold the handle rises in.</li>
 *   <li><b>The Dark Claymore</b> ({@link Ending#CLAYMORE}): the lid is blown off, smoke pours up, and the blade comes
 *       down point first into the floor in front of the chest.</li>
 *   <li><b>The Necron Dye</b> ({@link Ending#CRIMSON}): the fires turn Necron's red one by one, the floor cracks red
 *       out from the chest, and the dye rises out of it.</li>
 * </ul>
 * Only a win opens it (a claimed chest's rare item), so the bust is only for Try it.
 */
public final class NecronScene {
    private NecronScene() {}

    // ------------------------------------------------------------------ textures: the game's own, adopted at runtime
    public static final String BEDROCK = "necron_bedrock", BRICKS = "necron_bricks", TILES = "necron_tiles", CHISELED = "necron_chiseled",
            SWORD = "necron_sword", OAK = "necron_oak", GOLD_BLOCK = "necron_gold", DIAMOND_BLOCK = "necron_diamond",
            EMERALD_BLOCK = "necron_emerald", OBSIDIAN = "necron_obsidian", WITHER = "necron_wither", QUARTZ_TOP = "necron_quartz_top",
            QUARTZ_SIDE = "necron_quartz_side", SKELETON = "necron_skeleton", WITHER_BOSS = "necron_wither_boss";
    public static final String[] ADOPT = {BEDROCK, BRICKS, TILES, CHISELED, SWORD, OAK, GOLD_BLOCK, DIAMOND_BLOCK, EMERALD_BLOCK, OBSIDIAN, WITHER,
            QUARTZ_TOP, QUARTZ_SIDE, SKELETON, WITHER_BOSS};
    public static final String[] ADOPT_PATH = {"textures/block/bedrock.png", "textures/block/polished_blackstone_bricks.png",
            "textures/block/deepslate_tiles.png", "textures/block/chiseled_polished_blackstone.png", "textures/item/stone_sword.png",
            "textures/block/oak_planks.png", "textures/block/gold_block.png", "textures/block/diamond_block.png", "textures/block/emerald_block.png",
            "textures/block/obsidian.png", "textures/entity/skeleton/wither_skeleton.png", "textures/block/quartz_block_top.png",
            "textures/block/quartz_block_side.png", "textures/entity/skeleton/skeleton.png", "textures/entity/wither/wither.png"};
    public static final int[][] ADOPT_SIZE = {{16, 16}, {16, 16}, {16, 16}, {16, 16}, {16, 16}, {16, 16}, {16, 16}, {16, 16}, {16, 16},
            {16, 16}, {64, 32}, {16, 16}, {16, 16}, {64, 32}, {64, 64}};
    /**
     * The Bedrock Chest's own skin once a player's game has captured it (HeadCapture, bundled in dungeon_heads.json) and
     * the game has it - the bank name of a 64 x 64 head skin, set by the screen each frame - or null for the one drawn
     * from the wiki's render ({@link ChestArt}).
     */
    public static volatile String realChest;
    /** The Dark Claymore as Hypixel's pack draws it: the blade driven into the floor wears it when the pack is loaded. */
    public static final String CLAYMORE_PACK = "hypixel_skyblock:textures/item/uncategorized/dark_claymore.png";
    /**
     * Master Mode: the chest is Master Mode Floor VII's (the run was entered as "MM The Catacombs, Floor VII", or
     * Croesus showed a Master Mode run), so Master Mode's four dragons fly behind the room in place of the four-headed
     * Wither, and the pillars burn in their colours. Set by the screen before it opens; never from the drop, which the
     * scene may not know before the reveal.
     */
    public static volatile boolean master;

    /** The four Wither Lords' fires, in the order they light. */
    static final int MAXOR = 0x9A5BFF, STORM = 0x4FC3F7, GOLDOR = 0xFFB52E, NECRON = 0xFF3B30;
    static final int[] LORD = {MAXOR, STORM, GOLDOR, NECRON};
    /** Master Mode's dragons, in the order they come: Power (red), Flame (orange), Apex (green), Ice (blue). */
    static final int[] DRAGON = {0xE8352E, 0xFF8A1C, 0x52D63F, 0x45B5FF};
    /** The pillars: {x, z}, back left, back right, front left, front right. */
    static final float[][] PILLAR = {{-11f, -14f}, {12f, -14f}, {-18f, 4.5f}, {18.5f, 3f}};
    /** A pillar's shaft (half its width, its height) and its cap (half its width and height); the fire sits on the cap. */
    static final float PILLAR_H = 14f, SHAFT = 1.6f, CAP = 2.4f, CAP_H = 0.7f, FIRE_Y = PILLAR_H + 2 * CAP_H;

    /**
     * The chest as the boss room shows it (the wiki's render, the user's "picture 2"): a head on four white quartz
     * slabs laid two by two, a bedrock block under them, a skull at their foot. {@code B} is a block; the head is 1.27
     * of one, cut where its skin's lid ends (6 rows of 16).
     */
    static final float B = 5f, SLAB_Y0 = 0.85f * B, SLAB_Y1 = SLAB_Y0 + B / 2f, SKULL = 0.4f * B;
    static final float CHX = 0.635f * B, CHZ = CHX, LID_HY = CHX * ChestArt.LID_ROWS / 16f, CHY = CHX - LID_HY;
    static final float BODY_Y = SLAB_Y1 + CHY, HINGE_Y = SLAB_Y1 + 2 * CHY, HINGE_Z = -CHZ;

    public static void draw(ChopScene.Canvas c, SlayerTimeline tl, SlayerScene.Show show, long t, int w, int h) {
        long seed = tl.seed();
        long R = SlayerTimeline.REVEAL;
        long since = t - R;
        boolean win = tl.drop().win();
        Ending end = tl.ending();
        // Never faded by alpha while the room stands: boxes faded that way show each other through. It comes in solid
        // as the camera settles and the dim comes up, and goes out dark first - the lights die - and only then fades.
        // The boxes go black against the dim (which waits for them, SlayerScene.draw), then are gone in an instant
        // that cannot be seen, black on the dim's near-black; the fires, glows and the showcase go out with the light.
        float out = tl.fadeOut(t);
        ChopScene.sceneDark = clamp01((1f - out) / 0.45f);
        ChopScene.quadAlpha = clamp01((out - 0.4f) / 0.15f);
        ChopScene.sceneAlpha = 1f - ChopScene.sceneDark;
        if (ChopScene.quadAlpha <= 0.01f) return;
        float push = 1f + 0.1f * ease(Math.min(t, R) / (float) R) + 0.05f * tl.tension(t);
        float appear = 0.86f + 0.14f * backOut(clamp01(t / 340f));
        SlayerScene.camera(-16f + 3f * (float) Math.sin(t / 2800.0), -15f, appear * push * 1.5f, 0f, 12f, -2f, tl, t, w, h);

        // ---- the air behind the room, and the light: the fires on the pillars, the seam, the opened chest
        // (the air and the vignette are the dim's, so they wait for it - SlayerScene.draw - not for the room's light)
        float lit = ChopScene.sceneAlpha, air = clamp01(out / 0.45f);
        ChopScene.sceneAlpha = air;
        Polish.backdrop(c, w, h, 0x2C1A44, 0.55f);
        ChopScene.sceneAlpha = lit;
        lights(tl, t, since, win, end);
        // ---- under it all: the room's own shadow, so it stands on something and is not afloat in the dark
        Polish.shadow(c, 0f, -0.1f, -3f, 47f, 32f, 0.85f);
        // ---- behind the room: Floor VII's Wither, four-headed, or Master Mode's dragons
        if (master) dragons(c, tl, t, since, w, h, false);
        else wither(c, tl, t, since, w, h);
        // ---- the floor, the fires' light lying on it, and the shadows where things stand on it
        SlayerScene.plot(c, BRICKS, 4f, 28f, 0.5f, seed);
        cracks(c, tl, t, since, end, w, h);
        floorLight(c, tl, t, since, win);
        contact(c);

        // ---- the pillars and their fires, back ones first
        for (int i = 0; i < 2; i++) pillar(c, tl, t, since, i, w, h);
        trails(c, tl, t, since, w, h);
        // ---- the run's other reward chests round it, as the boss room lays them out: back ones, then the sides
        for (int i = 0; i < OTHERS.length; i++) other(c, tl, t, i);
        // ---- the chest on its slabs
        stand(c, tl, t);
        chest(c, tl, t, since, w, h);
        skulls(c, tl, t, since);
        for (int i = 2; i < 4; i++) pillar(c, tl, t, since, i, w, h);
        // The Claymore's dragons dive past in front of it all.
        if (master) dragons(c, tl, t, since, w, h, true);

        if (since >= 0) {
            if (!win) bust(c, tl, t, since, w, h);
            else switch (end) {
                case SCROLL -> scroll(c, tl, t, since, w, h);
                case LORDS -> lords(c, tl, t, since, w, h);
                case CLAYMORE -> claymore(c, tl, t, since, w, h);
                case CRIMSON -> crimson(c, tl, t, since, w, h);
                default -> plainWin(c, tl, t, since, w, h);
            }
        }
        ChopScene.sceneAlpha = air;
        Polish.vignette(c, w, h, 0x0A0612, 0.66f);
        ChopScene.sceneAlpha = lit;
        if (win && since >= 0) {
            float[] from = showFrom(tl, w, h);
            Polish.Reveal rv = SlayerScene.reveal(tl, show, t);
            rv.handed = end == Ending.SCROLL || end == Ending.LORDS || end == Ending.CRIMSON;
            Polish.showcase(c, rv, from[0], from[1], w, h, colour(tl));
        }
    }

    /** The drop's light: the Handle gold, the dye Necron's red, a scroll its own. */
    static int colour(SlayerTimeline tl) {
        return switch (tl.ending()) {
            case LORDS -> GOLDOR;
            case CRIMSON -> NECRON;
            case CLAYMORE -> 0xB05CFF;
            case SCROLL -> tl.drop() == Drop.WITHER_SHIELD ? GOLDOR : 0xB05CFF;
            default -> tl.drop().colour;
        };
    }

    static float[] showFrom(SlayerTimeline tl, int w, int h) {
        if (tl.ending() == Ending.CLAYMORE) ChopScene.project(0f, 5f, CHZ + 5f);
        else if (tl.ending() == Ending.SCROLL) ChopScene.project(0f, SCROLL_Y, 0f);
        else if (tl.ending() == Ending.LORDS) {
            // Where the handle has risen to in its column when the showcase takes it.
            ChopScene.project(0f, HINGE_Y + 0.6f, 0f);
            return new float[]{ChopScene.P[0], ChopScene.P[1] - h * 0.18f};
        } else if (tl.ending() == Ending.CRIMSON) {
            ChopScene.project(0f, HINGE_Y + 0.5f, 0f);
            return new float[]{ChopScene.P[0], ChopScene.P[1] - h * 0.15f};
        }
        else ChopScene.project(0f, HINGE_Y + 2f, 0f);
        return new float[]{ChopScene.P[0], ChopScene.P[1]};
    }

    // ================================================================== the fires

    /** How lit a pillar's fire is, 0..1 (its beat), and whether a bust has put it out. */
    static float lit(SlayerTimeline tl, long t, long since, int i) {
        long d = t - SlayerTimeline.BEATS[i];
        float on = clamp01(d / 180f);
        if (since >= 0 && !tl.drop().win()) on *= 1f - clamp01((since - 200 - i * 120) / 260f);
        // The Handle pours them into the chest.
        if (since >= 0 && tl.ending() == Ending.LORDS) on *= 1f - 0.85f * clamp01((since - 300 - i * 150) / 1400f);
        return on;
    }

    /** Its colour: its lord's, or Necron's red once the dye has reached it. */
    static int fireColour(SlayerTimeline tl, long since, int i) {
        if (since >= 0 && tl.ending() == Ending.CRIMSON) {
            float k = clamp01((since - 300 - i * 300) / 250f);
            return ChopScene.mix(fire(i), NECRON, k);
        }
        return fire(i);
    }

    /** A pillar's own fire: its lord's colour, or in Master Mode its dragon's. */
    static int fire(int i) {
        return master ? DRAGON[i] : LORD[i];
    }

    /** A fire's flicker, 0.7..1. */
    static float flicker(long t, int i) {
        return 0.85f + 0.15f * (float) Math.sin(t / 90.0 + i * 2);
    }

    /**
     * The fires' light lying on the floor: a pool of each lit fire's colour by its pillar's foot (the room's side of
     * it: the cap shades the foot itself), the seam's round the dais as it leaks, the open chest's after.
     */
    static void floorLight(ChopScene.Canvas c, SlayerTimeline tl, long t, long since, boolean win) {
        for (int i = 0; i < 4; i++) {
            float on = lit(tl, t, since, i);
            if (on <= 0.02f) continue;
            Polish.pool(c, PILLAR[i][0] * 0.84f, 0.06f, PILLAR[i][1] * 0.84f + 1f, 10f, 7.5f, fireColour(tl, since, i), 0.5f * on * flicker(t, i));
        }
        float k = tl.tension(t);
        if (since < 0 && k > 0f) Polish.pool(c, 0f, 0.07f, 3.5f, 12f, 8f, 0xE8E0FF, 0.3f * k);
        if (since >= 0 && win) {
            float open = clamp01(since / 250f) * (0.55f + 0.45f * (float) Math.exp(-since / 1200.0)) * tl.fadeOut(t);
            Polish.pool(c, 0f, 0.07f, 2.5f, 16f, 10.5f, colour(tl), 0.45f * open);
        }
    }

    /** Where things stand: a soft shadow on the floor under the dais, the other chests, the pillars' feet, the skulls. */
    static void contact(ChopScene.Canvas c) {
        Polish.shadow(c, 0.2f, 0.08f, 0.8f, B * 2.1f, B * 1.8f, 0.8f);
        for (float[] o : OTHERS) Polish.shadow(c, o[0], 0.08f, o[1] + 0.3f, 3.8f, 3.3f, 0.62f);
        for (float[] p : PILLAR) Polish.shadow(c, p[0], 0.08f, p[1] + 0.3f, CAP * 2.2f, CAP * 2f, 0.66f);
        for (int s = -1; s <= 1; s += 2) Polish.shadow(c, s * 7.6f, 0.08f, 6.5f, 2.2f, 2f, 0.58f);
    }

    static void lights(SlayerTimeline tl, long t, long since, boolean win, Ending end) {
        for (int i = 0; i < 4; i++) {
            float on = lit(tl, t, since, i);
            if (on > 0.02f) {
                float fl = flicker(t, i);
                ChopScene.light(PILLAR[i][0], FIRE_Y + 0.5f, PILLAR[i][1], 20f, fireColour(tl, since, i), 0.55f * on * fl);
            }
        }
        float k = tl.tension(t);
        if (since < 0 && k > 0f) ChopScene.light(0f, HINGE_Y, CHZ, 14f, 0xE8E0FF, 0.5f * k);
        if (since >= 0 && win) {
            int col = end == Ending.LORDS ? GOLDOR : end == Ending.CRIMSON ? NECRON : 0xC890FF;
            ChopScene.light(0f, HINGE_Y + 2f, 0f, 34f, col, clamp01(1.2f * (float) Math.exp(-since / 900.0) + 0.55f));
        }
    }

    static void pillar(ChopScene.Canvas c, SlayerTimeline tl, long t, long since, int i, int w, int h) {
        float x = PILLAR[i][0], z = PILLAR[i][1];
        int[][] shaft = SlayerScene.scaled(SHAFT, PILLAR_H / 2f, SHAFT, 7 + i), cap = SlayerScene.scaled(CAP, CAP_H, CAP, 11 + i),
                foot = SlayerScene.scaled(CAP * 0.85f, CAP_H, CAP * 0.85f, 15 + i);
        SlayerScene.inkOnly(x, PILLAR_H / 2f, z, 0f, 0f, 0f, SHAFT, PILLAR_H / 2f, SHAFT, CHISELED, shaft, 1f, c);
        SlayerScene.inkOnly(x, CAP_H, z, 0f, 0f, 0f, CAP * 0.85f, CAP_H, CAP * 0.85f, BRICKS, foot, 1f, c);
        SlayerScene.inkOnly(x, PILLAR_H + CAP_H, z, 0f, 0f, 0f, CAP, CAP_H, CAP, BRICKS, cap, 1f, c);
        SlayerScene.plain(x, PILLAR_H / 2f, z, 0f, 0f, 0f, SHAFT, PILLAR_H / 2f, SHAFT, CHISELED, shaft, 0.5f, 0.47f, 0.55f, 1f, c);
        SlayerScene.plain(x, CAP_H, z, 0f, 0f, 0f, CAP * 0.85f, CAP_H, CAP * 0.85f, BRICKS, foot, 0.5f, 0.47f, 0.55f, 1f, c);
        SlayerScene.plain(x, PILLAR_H + CAP_H, z, 0f, 0f, 0f, CAP, CAP_H, CAP, BRICKS, cap, 0.5f, 0.47f, 0.55f, 1f, c);
        // Christmas: snow on the cap, round the fire.
        if (com.butcher.Seasonal.christmas()) SlayerScene.snowOn(c, x, PILLAR_H + 2 * CAP_H, z, 0f, CAP, CAP);
        // The fire: the game's own floor fire (as the Inferno Demonlord's pillars burn - 0.4.40, the user: "like the ones
        // from blaze, not pixel art"), its grey copy in the lord's colour with a white-hot foot, leaning to the chest as
        // the reveal nears. Unlit, the cap stands dark.
        float on = lit(tl, t, since, i);
        if (on <= 0.02f) return;
        int col = fireColour(tl, since, i);
        float fl = flicker(t, i), reach = 8.5f, e = 0.03f;
        int warm = ChopScene.mix(col, 0xFFFFFF, 0.3f);
        // Its light on its own pillar: bright on the cap's top, running down the two faces of the shaft we see.
        Polish.pool(c, x, FIRE_Y + e, z, CAP * 1.3f, CAP * 1.3f, warm, 0.85f * on * fl);
        Polish.wash(c, x - SHAFT, PILLAR_H, z + SHAFT + e, 2 * SHAFT, 0f, 0f, 0f, -reach, 0f, col, 0.7f * on * fl);
        if (ChopScene.sy < 0f) Polish.wash(c, x + SHAFT + e, PILLAR_H, z + SHAFT, 0f, 0f, -2 * SHAFT, 0f, -reach, 0f, col, 0.5f * on * fl);
        else Polish.wash(c, x - SHAFT - e, PILLAR_H, z - SHAFT, 0f, 0f, 2 * SHAFT, 0f, -reach, 0f, col, 0.5f * on * fl);
        ChopScene.project(x, FIRE_Y + 2.5f, z);
        float gx = ChopScene.P[0], gy = ChopScene.P[1];
        long d = t - SlayerTimeline.BEATS[i];
        // As it lights it roars up and settles back to the game's own size.
        float flare = d >= 0 ? (float) Math.exp(-d / 240.0) * clamp01(d / 60f) : 0f;
        ChopScene.glow(c, gx, gy, h * (0.2f + 0.12f * flare), col, (0.3f + 0.3f * flare) * on * fl);
        ChopScene.glow(c, gx, gy + h * 0.01f, h * 0.085f, warm, 0.45f * on);
        float lean = 0.25f * tl.tension(t) + (since >= 0 && tl.drop().win() ? 0.35f : 0f);
        float dl = (float) Math.hypot(x, z);
        float lx = -x / dl * lean * 4f, lz = -z / dl * lean * 4f;
        float grow = (0.4f + 0.6f * easeOut(on)) * (1f + 0.6f * flare), wide = 1f + 0.15f * flare;
        int frame = (int) (((t + i * 370L) / 50) % 32);
        HellionScene.fire(c, HellionScene.TEX_FIRE_GREY, new int[]{0, frame * 16, 16, 16}, x, z, FIRE_Y, grow, wide,
                ChopScene.alpha(on) | ChopScene.mix(col, 0xFFFFFF, 0.12f), CAP * 0.92f, lx, lz);
        // A white-hot foot whatever the colour: the same fire's bottom five rows at their own size, so its tongues lick
        // up into the coloured flame (tinted fire alone reads as smoke).
        HellionScene.fire(c, HellionScene.TEX_FIRE_GREY, new int[]{0, frame * 16 + 11, 16, 5}, x, z, FIRE_Y, grow * 5f / 16f, wide * 0.92f,
                ChopScene.alpha(0.7f * on) | ChopScene.mix(col, 0xFFFFFF, 0.72f), CAP * 0.92f, lx * 5f / 16f, lz * 5f / 16f);
    }

    /**
     * Each lord's fire runs along the floor to the dais when its pillar lights: a line of small fires of the game's own,
     * catching one after the other like a fuse - quick off the pillar, easing in to the dais's foot - each flaring as it
     * catches and dying down behind the head, the head's light on the floor under it.
     */
    static void trails(ChopScene.Canvas c, SlayerTimeline tl, long t, long since, int w, int h) {
        final int n = 9;
        for (int i = 0; i < 4; i++) {
            long d = t - SlayerTimeline.BEATS[i] - 80;
            if (d < 0 || d > 1000) continue;
            float run = easeOut(clamp01(d / 340f));
            float ex = PILLAR[i][0] * 0.14f, ez = PILLAR[i][1] * 0.14f + 1.5f;
            float hx = PILLAR[i][0] + (ex - PILLAR[i][0]) * run, hz = PILLAR[i][1] + (ez - PILLAR[i][1]) * run;
            Polish.pool(c, hx, 0.09f, hz, 4.2f, 3.3f, fire(i), 0.6f * (1f - clamp01((d - 340) / 360f)));
            int col = fire(i);
            // Far ones first, so the nearer draw over them.
            Integer[] order = new Integer[n];
            for (int j = 0; j < n; j++) order[j] = j;
            float[] dep = new float[n];
            for (int j = 0; j < n; j++) {
                float f = (j + 0.6f) / n;
                dep[j] = ChopScene.depth(PILLAR[i][0] + (ex - PILLAR[i][0]) * f, 0.5f, PILLAR[i][1] + (ez - PILLAR[i][1]) * f);
            }
            java.util.Arrays.sort(order, (p, q) -> Float.compare(dep[p], dep[q]));
            for (int j : order) {
                float f = (j + 0.6f) / n;
                // When the running head reached it (the inverse of the ease-out), and how long it has burned since.
                float caughtAt = 340f * (1f - (float) Math.cbrt(Math.max(0f, 1f - f)));
                float age = d - caughtAt;
                if (age < 0f || age > 520f) continue;
                float size = age < 70f ? easeOut(age / 70f) * 1.25f : 1.25f - 0.25f * clamp01((age - 70f) / 120f);
                size *= 1f - easeIn(clamp01((age - 240f) / 280f));
                if (size < 0.05f) continue;
                float fx = PILLAR[i][0] + (ex - PILLAR[i][0]) * f, fz = PILLAR[i][1] + (ez - PILLAR[i][1]) * f;
                int frame = (int) (((t + j * 130L + i * 70L) / 50) % 32);
                HellionScene.fire(c, HellionScene.TEX_FIRE_GREY, new int[]{0, frame * 16, 16, 16}, fx, fz, 0.02f, size, 0.8f + 0.2f * size,
                        ChopScene.alpha(Math.min(1f, size)) | ChopScene.mix(col, 0xFFFFFF, 0.25f), 0.85f, 0f, 0f);
            }
        }
    }

    // ================================================================== behind the room

    /**
     * Floor VII: the Wither looming out of the dark behind the room, four heads on its shoulders - one for each of the
     * Wither Lords: Maxor and Storm the small outer ones, Goldor and Necron the big inner ones ({@link #HEAD}), so they
     * light left, right, left, right as the pillars do. A head's eyes light in
     * its lord's colour on its beat and it bows to look down at the chest; a win and all four rear up blazing, a bust
     * and they go out and it sinks back into the dark.
     */
    static void wither(ChopScene.Canvas c, SlayerTimeline tl, long t, long since, int w, int h) {
        boolean win = tl.drop().win();
        float rear = since >= 0 && win ? easeOut(clamp01(since / 450f)) * (1f - 0.7f * ease(clamp01((since - 1400) / 1200f))) : 0f;
        float sink = since >= 0 && !win ? ease(clamp01((since - 350) / 700f)) : 0f;
        float shade = (0.35f + 0.65f * ease(clamp01(t / (float) SlayerTimeline.APPEAR))) * (1f - 0.75f * sink);
        float bob = 0.5f * (float) Math.sin(t / 850.0);
        float[][] look = new float[4][2];
        for (int i = 0; i < 4; i++) {
            float on = lit(tl, t, since, i);
            // Unlit, a head hangs looking out over the room; lit, it bows to the chest, and turns in a little.
            int at = HEAD[i];
            float hx = McModel.HEAD_X[at];
            look[at][0] = 0.12f + 0.32f * on - 0.75f * rear + 0.04f * (float) Math.sin(t / 640.0 + i * 1.7);
            look[at][1] = -hx * 0.035f * on + 0.06f * (float) Math.sin(t / 900.0 + i * 2.3) * (1f - on);
        }
        // A jolt through the whole of it on each beat.
        float jolt = 0f;
        for (long b : SlayerTimeline.BEATS) {
            long d = t - b;
            if (d >= 0 && d < 300) jolt = Math.max(jolt, (float) Math.sin(Math.PI * d / 300.0));
        }
        // A haze behind it, so its dark shape stands off the dark.
        ChopScene.project(WITHER_X, WITHER_Y - 2f, WITHER_Z);
        ChopScene.glow(c, ChopScene.P[0], ChopScene.P[1], h * 0.42f, 0x3A2258, 0.55f * shade * (1f + 0.4f * rear));
        McModel m = new McModel();
        m.tex = WITHER_BOSS;
        m.at(WITHER_X, WITHER_Y + bob - 5f * sink + 0.6f * jolt, WITHER_Z, 0f, 0.05f + 0.12f * rear, 0f, WITHER_S)
                .tint(0.6f * shade, 0.57f * shade, 0.68f * shade, 0f, 1f);
        m.wither(t / 50f, look);
        // Rim light: a cold edge off the haze behind it; its left edge takes the left pillars' fires as they light
        // (Maxor's, Goldor's), its right the right ones' (Storm's, Necron's), and every beat kicks it.
        float ink = SlayerScene.ink();
        for (int s = 0; s < 2; s++) {
            float a0 = lit(tl, t, since, s), a1 = lit(tl, t, since, s + 2), sum = a0 + a1;
            int col = RIM;
            if (sum > 0.02f) col = ChopScene.mix(RIM, ChopScene.mix(fireColour(tl, since, s), fireColour(tl, since, s + 2), a1 / sum), 0.8f * Math.min(1f, sum));
            float al = (0.4f + 0.3f * Math.min(1f, sum) + 0.25f * jolt + 0.2f * rear) * shade;
            m.rim((s == 0 ? -0.62f : 0.62f) * ink, -0.5f * ink, col, al);
        }
        m.flush(c, true, true);
        for (int i = 0; i < 4; i++) {
            float on = lit(tl, t, since, i) * Math.max(0.35f, 1f - sink);
            if (on <= 0.02f) continue;
            int at = HEAD[i];
            boolean big = at == 1 || at == 2;
            float flare = 1f + 0.6f * rear;
            // They pulse, each on its own beat, quicker as the reveal nears.
            float pulse = 0.5f + 0.5f * (float) Math.sin(t / (210.0 - 110.0 * tl.tension(t)) + i * 1.6);
            eyes(c, m, m.heads[at], -3f, 2f, big ? 0f : -1f, 1f, big ? -4f : -3f, fireColour(tl, since, i), on, flare * (big ? 1f : 0.8f), pulse, h);
        }
    }

    /** The Wither's rim before any fire is lit: the haze's cold violet. */
    static final int RIM = 0x8C7AE0;

    /** Where the Wither hangs: behind the back pillars, between them as the camera sees it, its heads above the chest. */
    static final float WITHER_X = -5.3f, WITHER_Y = 11f, WITHER_Z = -34f, WITHER_S = 0.72f;
    /** Which head is each lord's, left to right across the bar: Maxor outer left, Goldor inner left, Necron inner right, Storm outer right. */
    static final int[] HEAD = {0, 3, 1, 2};

    /**
     * A head's two eyes, burning: cells of {@code col} over the eye holes of its front (model x {@code x0}..x0+ew and
     * its mirror, y {@code y0}..y0+eh, on the face at {@code z}), and their glow - only while the face is towards us.
     */
    static void eyes(ChopScene.Canvas c, McModel m, McModel.Pose p, float x0, float ew, float y0, float eh, float z, int col, float on, float size,
                     float pulse, int h) {
        float[] f0 = m.scene(McModel.point(p, 0f, y0, z)), f1 = m.scene(McModel.point(p, 0f, y0, z - 1f));
        float facing = ChopScene.depth(f1[0], f1[1], f1[2]) - ChopScene.depth(f0[0], f0[1], f0[2]);
        if (facing <= 0f) return;
        float k = clamp01(facing / (0.6f * m.ws)) * on;
        for (int s = 0; s < 2; s++) {
            float ex = s == 0 ? x0 : -x0 - ew;
            float[] o = m.scene(McModel.point(p, ex, y0, z - 0.05f)), u = m.scene(McModel.point(p, ex + ew, y0, z - 0.05f)),
                    v = m.scene(McModel.point(p, ex, y0 + eh, z - 0.05f));
            ChopScene.worldQuad(SlayerScene.WHITE, new int[]{0, 0, 4, 4}, o[0], o[1], o[2], u[0] - o[0], u[1] - o[1], u[2] - o[2],
                    v[0] - o[0], v[1] - o[1], v[2] - o[2], a(Math.min(1f, k * 1.1f)) | ChopScene.mix(col, 0xFFFFFF, 0.35f), c);
            float[] mid = m.scene(McModel.point(p, ex + ew / 2f, y0 + eh / 2f, z));
            ChopScene.project(mid[0], mid[1], mid[2]);
            // Their glow breathes with the pulse: a tight one that stays, a wide one that swells and fades.
            ChopScene.glow(c, ChopScene.P[0], ChopScene.P[1], h * 0.03f * size, col, 0.5f * k);
            ChopScene.glow(c, ChopScene.P[0], ChopScene.P[1], h * (0.05f + 0.045f * pulse) * size, col, (0.12f + 0.3f * pulse) * k);
        }
    }

    /**
     * Where each dragon hangs once it has come, {x, y, z}: spread across the sky behind the room as the camera sees it,
     * on its own pillar's side - the front left's outermost, then the back left's, the back right's, the front right's.
     * It comes in from above and out on that side.
     */
    static final float[][] PERCH = {{-12.6f, 17f, -24f}, {-0.1f, 17f, -24f}, {-24f, 15f, -24f}, {11.4f, 15f, -24f}};
    static final float DRAGON_S = 0.046f;

    /**
     * Master Mode: the four dragons, one on each beat - it dives in from the dark above, pulls up and hangs beating
     * behind the room, eyes and the pillar under it burning its colour. A win and they roar; the Dark Claymore and
     * they dive past the chest one after another; a bust and they climb away into the dark.
     */
    static void dragons(ChopScene.Canvas c, SlayerTimeline tl, long t, long since, int w, int h, boolean late) {
        boolean win = tl.drop().win();
        boolean dive = since >= 0 && win && tl.ending() == Ending.CLAYMORE;
        Integer[] order = {0, 1, 2, 3};
        // The far ones first.
        java.util.Arrays.sort(order, (p, q) -> Float.compare(ChopScene.depth(PERCH[p][0], PERCH[p][1], PERCH[p][2]),
                ChopScene.depth(PERCH[q][0], PERCH[q][1], PERCH[q][2])));
        for (int i : order) {
            long d = t - SlayerTimeline.BEATS[i] + 520;
            if (d < 0) continue;
            // A diving one is drawn last, over the room it dives through.
            if ((dive && since >= 80 + i * 140L) != late) continue;
            float in = ease(clamp01(d / 700f));
            float side = i % 2 == 0 ? -1f : 1f;
            float px = PERCH[i][0], py = PERCH[i][1], pz = PERCH[i][2];
            // In: down an arc from above and outside, nose down, levelling as it arrives.
            float x = px + side * 16f * (1f - in), y = py + 24f * (1f - in) * (1f - in), z = pz - 6f * (1f - in);
            float pitch = -0.75f * (1f - in) * (1f - in) + 0.08f;
            float yaw = -side * (0.55f + 0.25f * (1f - in));
            float roll = side * 0.35f * (1f - in) + 0.06f * (float) Math.sin(t / 700.0 + i);
            float s = DRAGON_S, flapSpeed = in < 1f ? 520f : 820f;
            float bob = 0.8f * (float) Math.sin(t / 820.0 + i * 1.3) * in;
            y += bob;
            float jaw = 0.12f, rise = 0.1f;
            if (since >= 0 && !win) {
                // Bust: they climb away.
                float k = easeIn(clamp01((since - 150 - i * 90) / 800f));
                y += 34f * k;
                z -= 10f * k;
                pitch += 0.7f * k;
                if (k >= 1f) continue;
            } else if (since >= 0 && win && !dive) {
                // They roar.
                float k = clamp01(since / 300f) * (1f - clamp01((since - 1600) / 600f));
                jaw = 0.12f + 0.5f * k;
                rise = 0.1f + 0.35f * k;
            } else if (dive) {
                float k = clamp01((since - 80 - i * 140) / 760f);
                if (k >= 1f) continue;
                // Past the chest, low and fast, out towards us on its own side.
                float u = easeIn(k);
                float ex = side * 30f, ey = -2f, ez = 22f, mx = side * 4f, my = HINGE_Y + 5f, mz = 2f;
                float a0 = (1 - u) * (1 - u), a1 = 2 * u * (1 - u), a2 = u * u;
                x = a0 * x + a1 * mx + a2 * ex;
                y = a0 * y + a1 * my + a2 * ey;
                z = a0 * z + a1 * mz + a2 * ez;
                pitch = -0.6f + 0.4f * u;
                yaw = (float) Math.atan2(ex - mx, ez - mz) * u + (float) Math.atan2(mx - px, mz - pz) * (1f - u);
                s = DRAGON_S * (1f + 1.6f * u);
                jaw = 0.5f;
                flapSpeed = 380f;
            }
            float flap = (t + i * 190) / flapSpeed;
            int col = DRAGON[i];
            float cr = (col >> 16 & 255) / 255f, cg = (col >> 8 & 255) / 255f, cb = (col & 255) / 255f;
            McModel m = new McModel();
            m.tex = com.butcher.render.art.NecronArt.TEX_DRAGON_PALE;
            m.at(x, y, z, yaw, pitch, roll, s).tint(cr * 0.85f, cg * 0.85f, cb * 0.85f, 0.04f, 1f);
            m.dragon(flap, t / 600f + i, jaw, rise);
            m.flush(c, true, true);
            // Its eyes, on the upper head's front, burning its colour.
            eyes(c, m, m.headPose, -6f, 4f, -4f, 2f, -10f, col, in, 1.4f + (dive ? 0.8f : 0f), 0.5f + 0.5f * (float) Math.sin(t / 190.0 + i * 1.6), h);
            // Where it arrives: a burst of its colour.
            float[] hp = m.scene(McModel.point(m.headPose, 0f, 0f, -16f));
            ChopScene.project(hp[0], hp[1], hp[2]);
            Polish.burst(c, ChopScene.P[0], ChopScene.P[1], d - 600, 700, 16, h * 0.16f, tl.seed() + 140 + i, new int[]{col, 0xFFFFFF}, 0.85f, h * 0.1f);
        }
    }

    // ================================================================== the chest

    /** The lid's angle, degrees: shut, a jolt on each beat, then up at the reveal (the bust only a little). */
    static float lidAngle(SlayerTimeline tl, long t, long since) {
        float ang = 0f;
        for (long b : SlayerTimeline.BEATS) {
            long d = t - b - 60;
            if (d >= 0 && d < 260) ang = Math.max(ang, 9f * (float) Math.sin(Math.PI * d / 260.0));
        }
        if (since < 0) {
            // The last stretch: it rattles.
            float k = tl.tension(t);
            return ang + k * (2f + 2f * (float) Math.sin(t / 35.0));
        }
        if (!tl.drop().win()) return 34f * easeOut(clamp01(since / 500f)) - 26f * easeIn(clamp01((since - 650) / 250f));
        return 108f * backOut(clamp01(since / 420f));
    }

    static void chest(ChopScene.Canvas c, SlayerTimeline tl, long t, long since, int w, int h) {
        float bump = 0f;
        for (long b : SlayerTimeline.BEATS) {
            long d = t - b;
            if (d >= 0 && d < 220) bump = Math.max(bump, 0.25f * (float) Math.sin(Math.PI * d / 220.0));
        }
        String skin = chestSkin();
        boolean real = skin.equals(realChest);
        boolean blown = since >= 0 && tl.drop().win() && tl.ending() == Ending.CLAYMORE;
        float th = (float) Math.toRadians(lidAngle(tl, t, since));
        // The outlines of body and lid first, then the two: one head, cut, with no line drawn across its seam.
        SlayerScene.inkOnly(0f, BODY_Y + bump, 0f, 0f, 0f, 0f, CHX, CHY, CHZ, skin, chestRects(real, false, 0), 1f, c);
        if (!blown) lidAt(c, 0f, HINGE_Y + bump, HINGE_Z, th, 1f, true);
        SlayerScene.plain(0f, BODY_Y + bump, 0f, 0f, 0f, 0f, CHX, CHY, CHZ, skin, chestRects(real, false, 0), 1f, 1f, 1.04f, 1f, c);
        if (real) {
            // The skin's outer layer, a quarter texel proud of the head all round.
            float o = CHX / 16f;
            SlayerScene.plain(0f, BODY_Y + bump - o / 2f, 0f, 0f, 0f, 0f, CHX + o, CHY + o / 2f, CHZ + o, skin, chestRects(true, false, 32),
                    1f, 1f, 1.04f, 1f, c);
        }
        // The lid: about its hinge at the back, unless the Claymore has blown it off.
        if (blown) thrownLid(c, since);
        else lidAt(c, 0f, HINGE_Y + bump, HINGE_Z, th, 1f, false);
        // The seam: light leaking out along the front from the last beat.
        long last = SlayerTimeline.BEATS[3];
        float leak = t >= last && since < 0 ? (0.4f + 0.6f * tl.tension(t)) * (0.8f + 0.2f * (float) Math.sin(t / 60.0)) : 0f;
        if (leak > 0.02f) {
            // A thin bright line along the seam, a glow round it, and light leaking out of it in a fan of short shafts
            // that lengthen as the reveal nears - the same for every outcome.
            ChopScene.project(-CHX + 0.3f, HINGE_Y + bump, CHZ + 0.05f);
            float x0 = ChopScene.P[0], y0 = ChopScene.P[1];
            ChopScene.project(CHX - 0.3f, HINGE_Y + bump, CHZ + 0.05f);
            float x1 = ChopScene.P[0], y1 = ChopScene.P[1];
            c.line(x0, y0, x1, y1, Math.max(1f, h / 300f), a(leak) | 0xF4ECFF);
            ChopScene.glow(c, (x0 + x1) / 2f, y0, h * 0.15f, 0xD8C8FF, 0.35f * leak);
            float k = tl.tension(t);
            for (int r = 0; r < 7; r++) {
                float f = (r + 0.5f) / 7f;
                float bx = x0 + (x1 - x0) * f, by = y0 + (y1 - y0) * f;
                float ang = (f - 0.5f) * 1.3f + 0.06f * (float) Math.sin(t / 240.0 + r * 1.7);
                float len = h * (0.05f + 0.12f * k) * (0.75f + 0.25f * (float) Math.sin(t / 170.0 + r * 2.3));
                shaft(c, bx, by - 1f, len, h * 0.03f, ang, a(0.5f * leak) | 0xE8DEFF);
            }
        }
        // Out of the open chest: its light, a cone up out of the opening.
        if (since >= 0 && tl.drop().win()) {
            ChopScene.project(-CHX + 0.4f, HINGE_Y, CHZ - 0.4f);
            float nx0 = ChopScene.P[0], ny0 = ChopScene.P[1];
            ChopScene.project(CHX - 0.4f, HINGE_Y, CHZ - 0.4f);
            float nx1 = ChopScene.P[0], ny1 = ChopScene.P[1];
            ChopScene.project(-CHX + 0.4f, HINGE_Y, -CHZ + 0.4f);
            float fx0 = ChopScene.P[0], fy0 = ChopScene.P[1];
            ChopScene.project(CHX - 0.4f, HINGE_Y, -CHZ + 0.4f);
            float fx1 = ChopScene.P[0], fy1 = ChopScene.P[1];
            float on = clamp01(since / 200f) * (0.55f + 0.45f * (float) Math.exp(-since / 1200.0)) * tl.fadeOut(t);
            if (tl.ending() == Ending.CLAYMORE) on *= 0.4f;
            // Inside it: the glow itself, lying in the opening - its colour out to the rim, near white in the middle.
            int col = colour(tl);
            float in = Math.min(1f, on * 1.6f) * (0.85f + 0.15f * (float) Math.sin(t / 140.0));
            Polish.pool(c, 0f, HINGE_Y - 0.12f, 0f, CHX * 1.3f, CHZ * 1.3f, ChopScene.mix(col, 0xFFFFFF, 0.35f), in);
            Polish.pool(c, 0f, HINGE_Y - 0.1f, 0f, CHX * 0.8f, CHZ * 0.8f, 0xFFFFFF, 0.9f * in);
            // Out of it: a soft plume over the cone, so it is light and not a flat shape.
            float mx = (nx0 + nx1 + fx0 + fx1) / 4f, my = (ny0 + ny1 + fy0 + fy1) / 4f, ow = Math.max(nx1, fx1) - Math.min(nx0, fx0);
            float soft = ChopScene.calm ? 0.6f : 1f;
            c.sprite(Polish.GLOW, mx, my - h * 0.1f, ow * 2.3f, h * 0.5f, 0f, a(0.42f * on * soft) | col);
            c.sprite(Polish.GLOW, mx, my - h * 0.03f, ow * 1.5f, h * 0.2f, 0f, a(0.5f * on * soft) | ChopScene.mix(col, 0xFFFFFF, 0.6f));
            // Light pouring up out of it (0.4.40, the user: "make the chest have a light shine from it"): smooth shafts
            // from all over the opening, fanned out, each breathing and turning a little on its own - wide and the drop's
            // colour behind, narrow and near white in front. A burst of long ones as the lid flies up, settling.
            float burst = (float) Math.exp(-since / 520.0);
            long seed = tl.seed();
            for (int pass = 0; pass < 2; pass++) {
                int count = pass == 0 ? 9 : 7;
                for (int r = 0; r < count; r++) {
                    float f = (r + 0.5f) / count;
                    float depthF = rnd(seed, r + pass * 20, 41);
                    float bx = (nx0 + (nx1 - nx0) * f) * (1f - depthF) + (fx0 + (fx1 - fx0) * f) * depthF;
                    float by = (ny0 + (ny1 - ny0) * f) * (1f - depthF) + (fy0 + (fy1 - fy0) * f) * depthF;
                    float ang = (f - 0.5f) * (pass == 0 ? 1.1f : 0.75f) + 0.08f * (float) Math.sin(t / 900.0 + r * 1.9 + pass);
                    float breath = 0.8f + 0.2f * (float) Math.sin(t / 330.0 + r * 2.1 + pass * 0.7);
                    float len = h * (pass == 0 ? 0.42f : 0.3f) * (0.7f + 0.3f * rnd(seed, r + pass * 20, 42)) * breath * (1f + 0.6f * burst);
                    float wid = ow * (pass == 0 ? 0.5f : 0.28f);
                    int tint = pass == 0 ? col : ChopScene.mix(col, 0xFFFFFF, 0.65f);
                    shaft(c, bx, by, len * Math.min(1f, on * 1.4f), wid, ang, a((pass == 0 ? 0.34f : 0.42f) * on * soft) | tint);
                }
            }
        }
    }

    /**
     * A shaft of light on the screen: its foot at (bx, by), {@code len} long, {@code ang} radians off straight up,
     * {@code wid} across - the smooth shaft texture, brightest at its foot.
     */
    static void shaft(ChopScene.Canvas c, float bx, float by, float len, float wid, float ang, int argb) {
        if (len < 0.5f || wid < 0.5f || (argb >>> 24) < 2) return;
        float dx = (float) Math.sin(ang), dy = -(float) Math.cos(ang);
        float nx = -dy, ny = dx;
        float ox = bx + dx * len - nx * wid / 2f, oy = by + dy * len - ny * wid / 2f;
        ChopScene.emit(c, com.butcher.render.art.NecronArt.TEX_SHAFT, ox, oy, nx * wid, ny * wid, -dx * len, -dy * len,
                new int[]{0, 0, 32, 128}, argb);
    }

    // ================================================================== the room

    /** The run's other five chests, back to front: {x, z, yaw}, each the block it is named for (Wood is oak planks). */
    static final float[][] OTHERS = {{5.5f, -10.5f, -0.1f}, {-11.5f, -6.5f, 0.35f}, {11.5f, -6.5f, -0.35f}, {-12.5f, -0.5f, 0.15f}, {12.5f, -0.5f, -0.15f}};
    static final String[] OTHER_TEX = {OBSIDIAN, OAK, DIAMOND_BLOCK, GOLD_BLOCK, EMERALD_BLOCK};
    static final float[] OTHER_SHADE = {0.75f, 0.62f, 0.55f, 0.58f, 0.55f};

    /** One of the other chests: a body and a shut lid of its block, a latch; it jolts a little with the bedrock one. */
    static void other(ChopScene.Canvas c, SlayerTimeline tl, long t, int i) {
        float x = OTHERS[i][0], z = OTHERS[i][1], yaw = OTHERS[i][2];
        float bump = 0f;
        for (long b : SlayerTimeline.BEATS) {
            long d = t - b - 40 - i * 25L;
            if (d >= 0 && d < 180) bump = Math.max(bump, 0.12f * (float) Math.sin(Math.PI * d / 180.0));
        }
        String tex = OTHER_TEX[i];
        float k = OTHER_SHADE[i];
        float hx = 1.7f, hy = 1.25f, hz = 1.7f, lid = 0.6f;
        McProps.block(c, tex, x, hy, z, hx, hy, hz, yaw, 0xFFFFFF, k, 1f);
        McProps.block(c, tex, x, 2 * hy + lid + bump, z, hx * 1.03f, lid, hz * 1.03f, yaw, 0xFFFFFF, k * 1.08f, 1f);
        // The latch on its front, turned with it.
        float fx = x + (float) Math.sin(yaw) * (hz + 0.15f), fz = z + (float) Math.cos(yaw) * (hz + 0.15f);
        int[][] r = {{0, 0, 4, 4}, {0, 0, 4, 4}, {0, 0, 4, 4}, {0, 0, 4, 4}, {0, 0, 4, 4}, {0, 0, 4, 4}};
        SlayerScene.inked(fx, 2 * hy + bump, fz, 0f, yaw, 0f, 0.3f, 0.5f, 0.15f, SlayerScene.WHITE, r, 0.8f, 0.78f, 0.74f, 1f, c);
    }

    /**
     * Two wither skeleton skulls on the floor before the chest's corners, looking out - the Wither Lords' room. Their eyes take each
     * lord's fire as it lights, and Necron's red for the dye.
     */
    static void skulls(ChopScene.Canvas c, SlayerTimeline tl, long t, long since) {
        int[][] head = SlayerScene.uv(0, 0, 8, 8, 8);
        float hs = 0.95f;
        for (int s = -1; s <= 1; s += 2) {
            float x = s * 7.6f, z = 6.2f, y = hs;
            float yaw = s * -0.25f;
            ChopScene.inkWidth = SlayerScene.ink();
            ChopScene.box(x, y, z, 0f, yaw, 0f, hs * 1.04f, hs * 1.04f, hs * 1.04f, SlayerScene.six(WITHER), head, 1f, 1f, 1f, 0f, 1f, c);
            ChopScene.inkWidth = 0f;
            ChopScene.box(x, y, z, 0f, yaw, 0f, hs, hs, hs, SlayerScene.six(WITHER), head, 0.7f, 0.7f, 0.74f, 0f, 1f, c);
        }
    }

    /** The lid at angle {@code th} (radians, opening backwards) about its hinge at (x, y, z): the top rows of the head. */
    static void lidAt(ChopScene.Canvas c, float x, float y, float z, float th, float alpha) {
        lidAt(c, x, y, z, th, alpha, true);
        lidAt(c, x, y, z, th, alpha, false);
    }

    /** The lid's outline only ({@code ink}), or the lid itself. */
    static void lidAt(ChopScene.Canvas c, float x, float y, float z, float th, float alpha, boolean ink) {
        float cs = (float) Math.cos(th), sn = (float) Math.sin(th);
        float[] X = {1f, 0f, 0f}, Y = {0f, cs, -sn}, Z = {0f, sn, cs};
        float cx = x + Y[0] * LID_HY + Z[0] * CHZ, cy = y + Y[1] * LID_HY + Z[1] * CHZ, cz = z + Y[2] * LID_HY + Z[2] * CHZ;
        String skin = chestSkin();
        boolean real = skin.equals(realChest);
        String[] six = SlayerScene.six(skin);
        int[][] lid = chestRects(real, true, 0);
        if (ink) {
            ChopScene.inkWidth = SlayerScene.ink();
            ChopScene.boxAxes(cx, cy, cz, X, Y, Z, CHX * 1.02f, LID_HY * 1.04f, CHZ * 1.02f, six, lid, 1f, 1f, 1f, 0f, alpha, c);
            ChopScene.inkWidth = 0f;
            return;
        }
        ChopScene.boxAxes(cx, cy, cz, X, Y, Z, CHX, LID_HY, CHZ, six, lid, 1f, 1f, 1.04f, 0f, alpha, c);
        if (real) {
            float o = CHX / 16f;
            ChopScene.boxAxes(cx + Y[0] * o / 2f, cy + Y[1] * o / 2f, cz + Y[2] * o / 2f, X, Y, Z, CHX + o, LID_HY + o / 2f, CHZ + o, six,
                    chestRects(true, true, 32), 1f, 1f, 1.04f, 0f, alpha, c);
        }
    }

    /** The chest's texture: its captured skin when the game has it, else the one drawn from the wiki's render. */
    static String chestSkin() {
        String real = realChest;
        return real != null ? real : ChestArt.TEX_BEDROCK_CHEST;
    }

    /**
     * The chest's face rects in {+X, -X, +Y, -Y, +Z, -Z} order, for its lid (the skin's top rows) or its body (the rest),
     * on the captured 64 x 64 skin ({@code real}: 8 texels a face, its outer layer at {@code du} 32) or on ChestArt's
     * sheet (16 a face). Where the box is cut, the inside shows: the skin's bottom, or the sheet's dark inside.
     */
    static int[][] chestRects(boolean real, boolean lid, int du) {
        int s = real ? 8 : 16, lidRows = real ? 3 : ChestArt.LID_ROWS;
        int r0 = lid ? 0 : lidRows, rh = lid ? lidRows : s - lidRows;
        int[] inside = du > 0 ? null : real ? new int[]{2 * s, 0, s, s} : new int[]{0, 0, s, s};
        int[] top = lid ? new int[]{du + s, 0, s, s} : inside, bottom = lid ? inside : new int[]{du + 2 * s, 0, s, s};
        return new int[][]{{du + 2 * s, s + r0, s, rh}, {du, s + r0, s, rh}, top, bottom, {du + s, s + r0, s, rh}, {du + 3 * s, s + r0, s, rh}};
    }

    /**
     * What the chest stands on, as the wiki's render has it: four quartz slabs two by two under the head, a bedrock block
     * under them, and a skeleton's skull at their front. The slabs jolt a little with the chest.
     */
    static void stand(ChopScene.Canvas c, SlayerTimeline tl, long t) {
        // The bedrock block, sunk a little into the floor, under the slabs' right half.
        float bx = 0.35f * B, bz = -0.1f * B, bh = B / 2f;
        ChopScene.inkWidth = SlayerScene.ink();
        ChopScene.box(bx, SLAB_Y0 - bh, bz, 0f, 0f, 0f, bh * 1.01f, bh, bh * 1.01f, SlayerScene.six(BEDROCK), McProps.TILES, 1f, 1f, 1f, 0f, 1f, c);
        ChopScene.inkWidth = 0f;
        ChopScene.box(bx, SLAB_Y0 - bh, bz, 0f, 0f, 0f, bh, bh, bh, SlayerScene.six(BEDROCK), McProps.TILES, 0.62f, 0.6f, 0.66f, 0f, 1f, c);
        // The skull at their foot, looking out, its face under the slabs' front edge.
        int[][] head = SlayerScene.uv(0, 0, 8, 8, 8);
        float sx = -0.18f * B, sz = B - SKULL * 0.9f;
        ChopScene.inkWidth = SlayerScene.ink();
        ChopScene.box(sx, SKULL, sz, 0f, 0.12f, 0f, SKULL * 1.03f, SKULL * 1.03f, SKULL * 1.03f, SlayerScene.six(SKELETON), head, 1f, 1f, 1f, 0f, 1f, c);
        ChopScene.inkWidth = 0f;
        ChopScene.box(sx, SKULL, sz, 0f, 0.12f, 0f, SKULL, SKULL, SKULL, SlayerScene.six(SKELETON), head, 0.46f, 0.46f, 0.5f, 0f, 1f, c);
        // The slabs: one outline round all four, then each, so only the quartz's own edges part them.
        float y = SLAB_Y0 + B / 4f;
        ChopScene.inkWidth = SlayerScene.ink();
        ChopScene.box(0f, y, 0f, 0f, 0f, 0f, B * 1.01f, B / 4f * 1.02f, B * 1.01f, SlayerScene.six(QUARTZ_SIDE), McProps.TILES, 1f, 1f, 1f, 0f, 1f, c);
        ChopScene.inkWidth = 0f;
        String[] tex = {QUARTZ_SIDE, QUARTZ_SIDE, QUARTZ_TOP, QUARTZ_TOP, QUARTZ_SIDE, QUARTZ_SIDE};
        int[] side = {0, 8, 16, 8}, full = {0, 0, 16, 16};
        int[][] rects = {side, side, full, full, side, side};
        float[][] at = {{-1, -1}, {1, -1}, {-1, 1}, {1, 1}};
        for (float[] p : at) {
            ChopScene.box(p[0] * B / 2f, y, p[1] * B / 2f, 0f, 0f, 0f, B / 2f, B / 4f, B / 2f, tex, rects, 0.9f, 0.88f, 0.86f, 0f, 1f, c);
        }
    }

    /** The Claymore's lid: blown up and back, tumbling, and gone off the top. */
    static void thrownLid(ChopScene.Canvas c, long s) {
        float k = clamp01(s / 900f);
        if (k >= 1f) return;
        float y = HINGE_Y + 22f * easeOut(k) - 6f * k * k, z = HINGE_Z - 9f * k, x = 2f * k;
        lidAt(c, x - 0f, y, z, (float) Math.toRadians(108f + 520f * k), 1f - clamp01((k - 0.7f) / 0.3f));
    }

    // ================================================================== the outcomes

    static void bust(ChopScene.Canvas c, SlayerTimeline tl, long t, long since, int w, int h) {
        ChopScene.project(0f, HINGE_Y + 0.3f, 0f);
        Polish.burst(c, ChopScene.P[0], ChopScene.P[1], since - 150, 900, 18, h * 0.22f, tl.seed() + 7, new int[]{0x5A5660, 0x3A3640, 0x7A7480}, 0.7f, -h * 0.05f);
        // Christmas: coal out of the empty chest.
        Coal.burst(c::fill, ChopScene.P[0], ChopScene.P[1], h * 1.1f, SlayerFx.gridFor(h), since - 150, tl.seed() + 13, ChopScene.sceneAlpha);
    }

    static void plainWin(ChopScene.Canvas c, SlayerTimeline tl, long t, long since, int w, int h) {
        // A flash out of the opening as the lid goes, and a ring of its light running out across the floor.
        int col = colour(tl);
        ChopScene.project(0f, HINGE_Y + 0.5f, 0f);
        float fl = (float) Math.exp(-since / 260.0) * clamp01(since / 40f);
        if (fl > 0.02f) {
            ChopScene.glow(c, ChopScene.P[0], ChopScene.P[1], h * (0.25f + 0.2f * fl), col, 0.55f * fl);
            ChopScene.glow(c, ChopScene.P[0], ChopScene.P[1], h * 0.12f, 0xFFFFFF, 0.7f * fl);
        }
        if (since < 900) {
            float k = easeOut(since / 900f);
            ringWorld(c, 0f, 0.12f, 0f, 4f + 26f * k, Math.max(1f, h / 260f) * (1.6f - k), a(0.75f * (1f - k)) | ChopScene.mix(col, 0xFFFFFF, 0.3f));
        }
    }

    /** A smooth ring on the floor (or any level) round (x, y, z), radius {@code r}: short straight lines, not cells. */
    static void ringWorld(ChopScene.Canvas c, float x, float y, float z, float r, float width, int argb) {
        if ((argb >>> 24) < 3 || r <= 0f) return;
        final int n = 48;
        ChopScene.project(x + r, y, z);
        float px = ChopScene.P[0], py = ChopScene.P[1];
        for (int i = 1; i <= n; i++) {
            double ang = i * Math.PI * 2 / n;
            ChopScene.project(x + r * (float) Math.cos(ang), y, z + r * (float) Math.sin(ang));
            c.line(px, py, ChopScene.P[0], ChopScene.P[1], width, argb);
            px = ChopScene.P[0];
            py = ChopScene.P[1];
        }
    }

    /** A smooth ellipse on the screen round (x, y). */
    static void ellipse(ChopScene.Canvas c, float x, float y, float rx, float ry, float width, int argb) {
        if ((argb >>> 24) < 3 || rx <= 0f) return;
        final int n = 40;
        float px = x + rx, py = y;
        for (int i = 1; i <= n; i++) {
            double ang = i * Math.PI * 2 / n;
            float qx = x + rx * (float) Math.cos(ang), qy = y + ry * (float) Math.sin(ang);
            c.line(px, py, qx, qy, width, argb);
            px = qx;
            py = qy;
        }
    }

    // ---- the scrolls

    /** Where a scroll hovers over the open chest, and where the showcase takes it from. */
    static final float SCROLL_Y = HINGE_Y + 3.2f;

    /**
     * The scrolls (0.4.40, the user: they "just appear and disappear across the screen"): the scroll - a solid 3D item,
     * turning - rises out of the open chest, does its own thing over it and never leaves it, and is handed to the showcase
     * where it is and at the showcase's own first size, so it carries straight on into it. Implosion: three rings pulled
     * in, the scroll shrinking and trembling as they close, then it bursts out to full size. Shadow Warp: it warps about
     * the chest - a dash with afterimages, a puff of shadow where it left and where it lands - and back. Wither Shield: a
     * shield of gold closing round it, breathing.
     */
    static void scroll(ChopScene.Canvas c, SlayerTimeline tl, long t, long since, int w, int h) {
        plainWin(c, tl, t, since, w, h);
        long hand = tl.arrive() - 450 - SlayerTimeline.REVEAL;
        if (since > hand) return;
        ChopScene.project(0f, SCROLL_Y, 0f);
        float hx = ChopScene.P[0], hy = ChopScene.P[1];
        ChopScene.project(0f, HINGE_Y - 0.6f, 0f);
        float ix = ChopScene.P[0], iy = ChopScene.P[1];
        float full = h * (0.215f + 0.055f * tl.intensity()) * 0.35f;
        // Out of the chest: up past where it hovers and back (an ease with a little overshoot), growing as it comes out.
        float up = backOut(clamp01((since - 180) / 620f));
        if (since < 180) return;
        float x = ix + (hx - ix) * up, y = iy + (hy - iy) * up;
        float size = full * (0.45f + 0.55f * clamp01((since - 180) / 520f));
        // A gentle bob while it hovers, gone by the hand-over.
        float settle = 1f - clamp01((since - (hand - 300)) / 300f);
        y += h * 0.008f * (float) Math.sin(since / 260.0) * clamp01((since - 800) / 300f) * settle;
        long seed = tl.seed();
        float alpha = ChopScene.sceneAlpha;
        switch (tl.drop()) {
            case IMPLOSION -> {
                // Three rings pulled in to it, one after the other; it shrinks and trembles as they close, and bursts.
                long burstAt = 1450;
                float charge = 0f;
                for (int r = 0; r < 3; r++) {
                    long d = since - 450 - r * 220L;
                    if (d < 0 || d > 560) continue;
                    float k = easeIn(d / 560f);
                    float dd = h * (0.55f - 0.5f * k);
                    int col = r % 2 == 0 ? 0xB05CFF : 0xF0E0FF;
                    ellipse(c, hx, hy, dd, dd * 0.8f, Math.max(1.5f, h / 200f), a(0.2f + 0.65f * k) | col);
                    ChopScene.glow(c, hx, hy, dd * 0.9f, 0x7A3CC8, 0.12f * k);
                    charge = Math.max(charge, k);
                }
                if (since < burstAt) {
                    float pull = clamp01((since - 450) / (float) (burstAt - 450));
                    size *= 1f - 0.22f * pull;
                    x += (h * 0.004f * pull) * (float) Math.sin(since / 17.0);
                    y += (h * 0.003f * pull) * (float) Math.cos(since / 13.0);
                }
                long b = since - burstAt;
                if (b >= 0) {
                    size *= 1f + 0.3f * (float) Math.exp(-b / 140.0) * clamp01(b / 30f);
                    float fl = (float) Math.exp(-b / 220.0);
                    ChopScene.glow(c, hx, hy, h * (0.3f + 0.25f * (1f - fl)), 0xC890FF, 0.6f * fl);
                    ChopScene.glow(c, hx, hy, h * 0.12f, 0xFFFFFF, 0.6f * fl);
                    if (b < 500) {
                        float k = easeOut(b / 500f);
                        ellipse(c, hx, hy, h * (0.06f + 0.5f * k), h * (0.05f + 0.4f * k), Math.max(1.5f, h / 180f) * (1.4f - k), a(0.8f * (1f - k)) | 0xE6CCFF);
                    }
                }
            }
            case SHADOW_WARP -> {
                // It warps about the chest and back: each a dash with its afterimages, shadow where it left and landed.
                float[][] spots = {{0f, 0f}, {-0.17f, -0.05f}, {0.16f, -0.11f}, {-0.06f, 0.05f}, {0f, 0f}};
                long first = 820, every = 230, dash = 110;
                float[] at = warpAt(spots, since, first, every, dash, h);
                x += at[0];
                y += at[1];
                for (int k = 1; k < spots.length; k++) {
                    long d = since - (first + (k - 1) * every);
                    if (d < -40 || d > 520) continue;
                    float pf = clamp01(1f - Math.abs(d) / 520f);
                    // The shadow it leaves and the one it lands in: soft dark puffs swelling and thinning.
                    for (int end = 0; end < 2; end++) {
                        long dd = d - end * dash;
                        if (dd < 0 || dd > 450) continue;
                        float k2 = dd / 450f;
                        float[] sp = spots[end == 0 ? k - 1 : k];
                        c.sprite(Polish.GLOW, hx + sp[0] * h, hy + sp[1] * h, h * (0.08f + 0.14f * k2), h * (0.07f + 0.12f * k2), 0f,
                                a(0.75f * (1f - k2) * alpha) | 0x1A0E26);
                        ChopScene.glow(c, hx + sp[0] * h, hy + sp[1] * h, h * (0.05f + 0.06f * k2), 0x7A3CC8, 0.35f * (1f - k2));
                    }
                    // Afterimages along the dash.
                    if (d >= 0 && d < dash + 140) {
                        for (int g = 1; g <= 4; g++) {
                            float[] ga = warpAt(spots, since - g * 28L, first, every, dash, h);
                            ChopScene.showItem(c, hx + ga[0], hy + ga[1], size, alpha * (0.42f - g * 0.09f) * pf, 30f);
                        }
                    }
                }
            }
            default -> {
                // Wither Shield: a shield of gold closing round it, then breathing.
                float k = easeOut(clamp01((since - 700) / 700f));
                float r = h * (0.24f - 0.1f * k);
                float pulse = 0.75f + 0.25f * (float) Math.sin(since / 160.0);
                int sides = 6;
                for (int sd = 0; sd < sides; sd++) {
                    double a0 = sd * Math.PI * 2 / sides + since / 2200.0, a1 = (sd + 1) * Math.PI * 2 / sides + since / 2200.0;
                    float x0 = hx + (float) Math.cos(a0) * r, y0 = hy + (float) Math.sin(a0) * r * 0.85f;
                    float x1 = hx + (float) Math.cos(a1) * r, y1 = hy + (float) Math.sin(a1) * r * 0.85f;
                    c.line(x0, y0, x1, y1, Math.max(1.5f, h / 180f), a(k * pulse * 0.85f) | GOLDOR);
                    c.line(hx, hy, x0, y0, Math.max(1f, h / 360f), a(k * pulse * 0.25f) | 0xFFE7A0);
                }
                if (k > 0.02f) ChopScene.glow(c, hx, hy, r * 1.6f, GOLDOR, 0.3f * k * pulse);
            }
        }
        ChopScene.glow(c, x, y, size * 2.2f, colour(tl), 0.35f * clamp01((since - 180) / 300f));
        ChopScene.showItem(c, x, y, size, alpha, 30f);
    }

    /** Where Shadow Warp's scroll is, off its hover point, in GUI pixels: still at a spot, or dashing to the next. */
    static float[] warpAt(float[][] spots, long since, long first, long every, long dash, int h) {
        float[] p = spots[0];
        for (int k = 1; k < spots.length; k++) {
            long d = since - (first + (k - 1) * every);
            if (d < 0) break;
            float u = ease(clamp01(d / (float) dash));
            p = new float[]{spots[k - 1][0] + (spots[k][0] - spots[k - 1][0]) * u, spots[k - 1][1] + (spots[k][1] - spots[k - 1][1]) * u};
        }
        return new float[]{p[0] * h, p[1] * h};
    }

    // ---- Necron's Handle

    static void lords(ChopScene.Canvas c, SlayerTimeline tl, long t, long since, int w, int h) {
        long seed = tl.seed();
        ChopScene.project(0f, HINGE_Y + 0.6f, 0f);
        float cx = ChopScene.P[0], cy = ChopScene.P[1];
        // Each fire pours off its pillar into the chest: a stream of cells along an arc, its colour.
        for (int i = 0; i < 4; i++) {
            long d = since - 300 - i * 150L;
            if (d < 0 || d > 2000) continue;
            ChopScene.project(PILLAR[i][0], FIRE_Y + 0.5f, PILLAR[i][1]);
            float px = ChopScene.P[0], py = ChopScene.P[1];
            float fade = 1f - clamp01((d - 1400) / 600f);
            Polish.stream(c, px, py, cx, cy, h * 0.12f, d, 900f, 24, fire(i), fade, seed + 400 + i * 31L);
        }
        // The chest answers: a column of gold, rising from 1.9 s, the handle turning slowly in it.
        float col = clamp01((since - 1900) / 500f) * tl.fadeOut(t);
        if (col > 0.01f) {
            Polish.beam(c, cx, cy, h * 0.72f, h * 0.07f, t, GOLDOR, col, seed + 500);
        }
        if (since >= 1900 && since < 2400) SlayerFx.ring(c, cx, cy, h * (0.1f + 0.8f * (since - 1900) / 500f), h * (0.08f + 0.5f * (since - 1900) / 500f),
                a(1f - (since - 1900) / 500f) | GOLDOR);
        if (t < tl.arrive() - 450 && since > 2100) {
            float k = easeOut(clamp01((since - 2100) / 1600f));
            ChopScene.showItem(c, cx, cy - h * (0.04f + 0.14f * k), h * (0.215f + 0.055f * tl.intensity()) * 0.35f,
                    ChopScene.sceneAlpha * clamp01((since - 2100) / 300f), 20f + since / 12f);
        }
        Polish.burst(c, cx, cy, since - 1900, 1000, 30, h * 0.6f, seed + 61, new int[]{GOLDOR, 0xFFFFFF, 0xFFE7A0}, 1f, h * 0.7f);
    }

    // ---- the Dark Claymore

    static void claymore(ChopScene.Canvas c, SlayerTimeline tl, long t, long since, int w, int h) {
        long seed = tl.seed();
        ChopScene.project(0f, HINGE_Y, 0f);
        float cx = ChopScene.P[0], cy = ChopScene.P[1];
        // The lid goes with a blast of shadow, and smoke keeps pouring up out of it.
        Polish.burst(c, cx, cy, since, 800, 30, h * 0.6f, seed + 71, new int[]{0x2A1438, 0x4A2668, 0xB05CFF}, 1f, h * 0.3f);
        for (int i = 0; i < 26; i++) {
            float life = 1400f + 700f * rnd(seed, i, 72);
            float ph = ((since + rnd(seed, i, 73) * life) % life) / life;
            if (since < ph * life) continue;
            float sx = cx + (rnd(seed, i, 74) - 0.5f) * h * (0.1f + 0.25f * ph), sy = cy - ph * h * 0.55f;
            float al = (1f - ph) * 0.75f * tl.fadeOut(t);
            square(c, sx, sy, ph < 0.4f ? 2 : 3, a(al) | (i % 3 == 0 ? 0x5A2C82 : 0x1E1228));
        }
        // The blade: from above, point down, into the floor in front of the chest at 2 s.
        long fall0 = 1500, hit = 2000;
        float bx = 0f, bz = CHZ + 5f;
        ChopScene.project(bx, 0f, bz);
        float gx = ChopScene.P[0], gy = ChopScene.P[1];
        float half = 4.2f;
        if (since >= fall0 && t < tl.arrive() - 450) {
            float k = easeIn(clamp01((since - fall0) / (float) (hit - fall0)));
            // Point down (an item's point is its top right: three eighths of a turn), its tip just into the floor.
            float planted = half * 1.24f - 0.2f;
            float yc = planted + 34f * (1f - k);
            SlayerScene.item(c, SWORD, bx, yc, bz, half, -0.15f, 2.356f, 1f);
            if (k < 1f) {
                for (int s = 1; s <= 6; s++) {
                    ChopScene.project(bx, yc + half * 1.4f + s * 1.6f, bz);
                    square(c, ChopScene.P[0], ChopScene.P[1], 1, a(0.55f - s * 0.08f) | 0xB05CFF);
                }
            }
        }
        long d = since - hit;
        if (d >= 0) {
            Polish.burst(c, gx, gy, d, 900, 30, h * 0.45f, seed + 81, new int[]{0x5A5660, 0x3A3640, 0xB05CFF}, 1f, h * 0.9f);
            float k = clamp01(d / 250f) * tl.fadeOut(t);
            for (int r = 0; r < 6; r++) {
                double ang = rnd(seed, r, 82) * Math.PI * 2;
                float len = h * (0.06f + 0.08f * rnd(seed, r, 83)) * k;
                SvenScene.zig(c, gx, gy, gx + (float) Math.cos(ang) * len, gy + (float) Math.sin(ang) * len * 0.35f, seed + r, 3, len * 0.2f, a(0.9f * k) | 0x0E0A12, 1);
            }
            if (d < 300) ChopScene.glow(c, gx, gy, h * 0.3f, 0xB05CFF, 0.5f * (1f - d / 300f));
        }
    }

    // ---- the Necron Dye

    static void crimson(ChopScene.Canvas c, SlayerTimeline tl, long t, long since, int w, int h) {
        long seed = tl.seed();
        ChopScene.project(0f, HINGE_Y + 0.5f, 0f);
        float cx = ChopScene.P[0], cy = ChopScene.P[1];
        // Each fire turning red: a ring off its pillar as it does.
        for (int i = 0; i < 4; i++) {
            long d = since - 300 - i * 300L;
            if (d < 0 || d > 600) continue;
            ChopScene.project(PILLAR[i][0], FIRE_Y + 0.5f, PILLAR[i][1]);
            float dd = h * (0.04f + 0.18f * easeOut(d / 600f));
            SlayerFx.ring(c, ChopScene.P[0], ChopScene.P[1], dd, dd * 0.8f, a(1f - d / 600f) | NECRON);
        }
        // From 1.6 s: red rays out of the chest, slowly turning; the dye rising out of it from 3.2 s.
        float on = clamp01((since - 1600) / 600f) * tl.fadeOut(t);
        if (on > 0.01f) {
            // Two layers turning against each other: long thin ones behind, short thick ones in front.
            Polish.rays(c, cx, cy, since / 5200f, on * 0.42f, NECRON, 0xFF8A80, 14, h * 0.06f, h * 0.46f, 1);
            Polish.rays(c, cx, cy, -since / 3300f + 0.3f, on * 0.6f, 0xFF8A80, NECRON, 8, h * 0.05f, h * 0.3f, 2);
        }
        if (t < tl.arrive() - 450 && since > 3200) {
            float k = easeOut(clamp01((since - 3200) / 1700f));
            ChopScene.glow(c, cx, cy - h * 0.1f * k, h * 0.2f, NECRON, 0.5f);
            ChopScene.showItem(c, cx, cy - h * (0.05f + 0.1f * k), h * (0.215f + 0.055f * tl.intensity()) * 0.35f,
                    ChopScene.sceneAlpha * clamp01((since - 3200) / 300f), 25f);
        }
        Polish.burst(c, cx, cy, since - 1600, 1100, 36, h * 0.7f, seed + 91, new int[]{NECRON, 0xFFFFFF, 0x8A0E0E}, 1f, h * 0.8f);
    }

    /** The floor cracking red out from the dais (the Necron Dye): jagged lines of cells, spreading, pulsing. */
    static void cracks(ChopScene.Canvas c, SlayerTimeline tl, long t, long since, Ending end, int w, int h) {
        if (since < 0 || end != Ending.CRIMSON || !tl.drop().win()) return;
        float grow = clamp01((since - 1200) / 1800f);
        if (grow <= 0f) return;
        long seed = tl.seed();
        float pulse = (0.7f + 0.3f * (float) Math.sin(t / 150.0)) * tl.fadeOut(t);
        for (int k = 0; k < 9; k++) {
            double ang = (k + rnd(seed, k, 21) * 0.6) * Math.PI * 2 / 9;
            float len = (10f + 12f * rnd(seed, k, 22)) * grow;
            float px = (float) Math.cos(ang) * 6f, pz = (float) Math.sin(ang) * 5f;
            ChopScene.project(px, 0.05f, pz);
            float x0 = ChopScene.P[0], y0 = ChopScene.P[1];
            ChopScene.project(px + (float) Math.cos(ang) * len, 0.05f, pz + (float) Math.sin(ang) * len);
            SvenScene.zig(c, x0, y0, ChopScene.P[0], ChopScene.P[1], seed + k * 7, 5, h * 0.012f, a(0.85f * pulse) | NECRON, 1);
        }
    }
}
