package com.butcher.skymaxx;

import com.butcher.skymaxx.anim.AnimationDirector;
import com.butcher.skymaxx.anim.Prize;
import com.butcher.skymaxx.audio.AudioDirector;
import com.butcher.skymaxx.audio.BoaAudio;
import com.butcher.skymaxx.boa.BoaDirector;
import com.butcher.skymaxx.boa.BoaPrize;
import com.butcher.skymaxx.config.TikiConfig;
import com.butcher.skymaxx.config.TikiStats;
import com.butcher.skymaxx.detect.DropLines;
import com.butcher.skymaxx.detect.InventoryWatch;
import com.butcher.skymaxx.detect.KillTally;
import com.butcher.skymaxx.detect.SeaCreatureDetector;
import com.butcher.skymaxx.render.JungleOverlay;
import com.butcher.skymaxx.render.ScreenFx;
import com.butcher.skymaxx.render.StampOverlay;
import com.butcher.skymaxx.render.TikiAssets;
import com.butcher.skymaxx.render.TotemHud;
import com.butcher.skymaxx.render.boa.BoaAssets;
import com.butcher.skymaxx.render.boa.BoaHud;
import com.butcher.skymaxx.render.boa.BoaStamp;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.File;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Random;

/**
 * Water fishing: the Wiki Tiki's totem and the Titanoboa's rifle - SkyMaxx, by Rachie, merged into Butcher with their
 * permission (2026-11-13). This class is what SkyMaxx's own entry point was, minus everything Butcher already does for
 * every cutscene: the HUD hiding and fade, the chat hold, the game's mute (with SkyMaxx's sound hold and fade, now
 * Butcher's for every source), the gameplay window, the blur guard, the menu and the commands.
 *
 * <p>Not taken: opening a menu no longer cuts a run short (the user: the skip key does that, as for every other
 * cutscene), and the hotspot text on the water, which is not an animation.
 *
 * <p>Everything is static because ButcherClient asks it the same questions it asks its own watchers, from the sound
 * mixin and the HUD, many times a frame. Off when the standalone SkyMaxx is installed too: both would play.
 */
public final class SkyMaxx {

    public static final Logger LOGGER = LoggerFactory.getLogger("Butcher/SkyMaxx");

    /** The standalone mod's id. With it installed this copy stays off, so nothing plays twice. */
    private static final String STANDALONE = "tikigamble";

    public static TikiConfig config;
    public static TikiStats stats;
    public static AnimationDirector director;
    public static AudioDirector audio;
    public static StampOverlay stamp;
    public static BoaDirector boa;
    public static BoaStamp boaStamp;

    private static SeaCreatureDetector<Prize> tikiWatch;
    private static SeaCreatureDetector<BoaPrize> boaWatch;
    private static TotemHud totem;
    private static JungleOverlay jungle;
    private static BoaHud boaHud;
    private static InventoryWatch inventory;
    private static boolean on;
    private static boolean audioStarted;

    private static final Random PREVIEW_DICE = new Random();

    /** Whether one of Butcher's own cutscenes is up: a kill then gives way to it, counted but not shown. */
    public static java.util.function.BooleanSupplier butcherBusy = () -> false;

    private SkyMaxx() {
    }

    /** True when this copy runs: set up, and the standalone SkyMaxx not installed beside it. */
    public static boolean on() {
        return on;
    }

    /** True when the standalone SkyMaxx is installed, so this copy is off (the menu says so). */
    public static boolean standaloneInstalled() {
        return FabricLoader.getInstance().isModLoaded(STANDALONE);
    }

    /** Sets everything up. {@code dir} is config/butcher/skymaxx. */
    /**
     * Water fishing's numbers for Butcher's Ledger: a source each ("tiki", "boa"), its drops under the game's names, and
     * three counters of their own ("tiki_fourth", "tiki_masks", "boa_head"). Nothing when it is off.
     */
    public static void facts(com.butcher.ledger.Facts f) {
        TikiStats s = stats;
        if (s == null) return;
        f.kills.put("tiki", (long) s.kills);
        f.worstDry.put("tiki", (long) Math.max(s.worstDryStreak, s.dryStreak));
        long masks = 0;
        for (int n : s.reelLandings) masks += n;
        f.kills.put("tiki_masks", masks);
        f.kills.put("tiki_fourth", (long) s.reachedFinalReel);
        java.util.Map<String, Integer> tiki = new java.util.HashMap<>();
        tiki.put("Tiki Mask", s.masksDropped);
        tiki.put("Troubled Bubble", s.bubblesDropped);
        tiki.put("Bobbin' Scriptures", s.scripturesDropped);
        tiki.put("Aquamarine Dye", s.dyesDropped);
        f.drops.put("tiki", tiki);
        f.kills.put("boa", (long) s.boaKills);
        f.worstDry.put("boa", (long) Math.max(s.boaWorstDryStreak, s.boaDryStreak));
        f.kills.put("boa_head", (long) s.segmentsDown[s.segmentsDown.length - 1]);
        java.util.Map<String, Integer> boa = new java.util.HashMap<>();
        boa.put("Condensed Lily Pad", s.lilyPadsDropped);
        boa.put("Titanoboa Shed", s.shedsDropped);
        boa.put("Snake Eyes", s.snakeEyesDropped);
        boa.put("Bobbin' Scriptures", s.boaScripturesDropped);
        boa.put("Aquamarine Dye", s.boaDyesDropped);
        f.drops.put("boa", boa);
    }

    public static void init(File dir) {
        if (standaloneInstalled()) {
            LOGGER.warn("[SkyMaxx] the standalone SkyMaxx is installed: Butcher's copy stays off, so nothing plays twice");
            return;
        }
        adoptStandaloneFiles(dir);
        if (!dir.exists() && !dir.mkdirs()) {
            LOGGER.warn("[SkyMaxx] could not create {}", dir);
        }
        config = new TikiConfig();
        config.bind(dir);
        config.load();
        // No SkyMaxx stamps in Butcher (the user, 2026-11-13): Butcher's Ledger stamps the drops instead. The drop is
        // counted all the same - the stamp was only its picture.
        config.stampsEnabled = false;
        stats = new TikiStats();
        stats.bind(dir);
        stats.load();
        TikiAssets.bind(dir);

        audio = new AudioDirector(config);
        ScreenFx fx = new ScreenFx(config);
        jungle = new JungleOverlay();
        stamp = new StampOverlay(audio);
        director = new AnimationDirector(config, stats, audio, stamp);

        tikiWatch = new SeaCreatureDetector<>(config,
                new SeaCreatureDetector.Quarry(() -> config.tikiEnabled, () -> config.creatureName,
                        () -> config.excludeNames, () -> config.muteFromHealth,
                        () -> config.tikiCatchMessage, () -> config.lootShareMessage, false,
                        () -> config.tikiOwnCatchesOnly),
                director,
                new SeaCreatureDetector.DropReader<Prize>() {
                    @Override
                    public Prize prizeFor(String itemName, String skyblockId) {
                        return DropLines.prizeFor(itemName, skyblockId, config);
                    }

                    @Override
                    public Prize none() {
                        return Prize.NONE;
                    }
                },
                () -> (boa != null && boa.owningScreen()) || butcherBusy.getAsBoolean(),
                new KillTally.Recorder<Prize>() {
                    @Override
                    public void kill(Prize best, List<Prize> also) {
                        stats.recordUnrevealedKill(best, also);
                    }

                    @Override
                    public void late(Prize prize) {
                        stats.count(prize);
                        stats.dryStreak = 0;
                        stats.save();
                    }
                });
        totem = new TotemHud(config, director, stamp, fx, jungle, audio);

        BoaAssets.bind(dir);
        BoaAudio boaAudio = new BoaAudio(config, audio);
        boaStamp = new BoaStamp(boaAudio, config);
        boa = new BoaDirector(config, stats, boaAudio, new BoaDirector.Hooks() {
            @Override
            public void chat(String message) {
                SkyMaxx.chat(message);
            }

            @Override
            public void stamp(BoaPrize prize, int number) {
                // No SkyMaxx stamps in Butcher: the Ledger stamps the drops (see config.stampsEnabled above).
            }
        });
        boaWatch = new SeaCreatureDetector<>(config,
                new SeaCreatureDetector.Quarry(() -> config.titanoboaEnabled, () -> config.titanoboaName,
                        () -> config.titanoboaExcludeNames, () -> config.titanoboaMuteFromHealth,
                        () -> config.titanoboaCatchMessage, () -> config.lootShareMessage, true,
                        () -> config.titanoboaOwnCatchesOnly),
                boa,
                new SeaCreatureDetector.DropReader<BoaPrize>() {
                    @Override
                    public BoaPrize prizeFor(String itemName, String skyblockId) {
                        return DropLines.prizeFor(itemName, skyblockId, config, BoaPrize.values(), BoaPrize.NONE);
                    }

                    @Override
                    public BoaPrize none() {
                        return BoaPrize.NONE;
                    }
                },
                () -> director.owningScreen() || butcherBusy.getAsBoolean(),
                new KillTally.Recorder<BoaPrize>() {
                    @Override
                    public void kill(BoaPrize best, List<BoaPrize> also) {
                        stats.recordUnrevealedTitanoboa(best, also);
                    }

                    @Override
                    public void late(BoaPrize prize) {
                        stats.count(prize);
                        stats.boaDryStreak = 0;
                        stats.save();
                    }
                });
        boaHud = new BoaHud(config, boa, boaStamp, audio);

        inventory = new InventoryWatch(config);
        inventory.listen(tikiWatch::onItemGained);
        inventory.listen(boaWatch::onItemGained);
        on = true;
    }

    /**
     * Someone who ran the standalone SkyMaxx keeps their counts and settings: its folder is copied over the first time,
     * if this one does not exist yet.
     */
    private static void adoptStandaloneFiles(File dir) {
        if (dir.exists()) return;
        Path old = FabricLoader.getInstance().getConfigDir().resolve("skymaxx");
        if (!Files.isDirectory(old)) return;
        try {
            Files.createDirectories(dir.toPath());
            for (String name : new String[]{"config.json", "stats.json"}) {
                Path from = old.resolve(name);
                if (Files.isRegularFile(from)) Files.copy(from, dir.toPath().resolve(name));
            }
            LOGGER.info("[SkyMaxx] took the standalone SkyMaxx's settings and counts from {}", old);
        } catch (IOException e) {
            LOGGER.warn("[SkyMaxx] could not copy the standalone SkyMaxx's files", e);
        }
    }

    /** Every client tick. {@code live}: in a world on Hypixel, so the detectors may look. */
    public static void tick(Minecraft client, boolean live) {
        if (!on) return;
        if (!audioStarted) {
            audioStarted = true;
            audio.init();
        }
        if (client.level == null) {
            standDown();
            return;
        }
        // The reveal drives itself from the render loop; one that stopped being drawn (F1, a loading screen) is ended
        // rather than left holding the screen.
        if (director.stalled()) {
            LOGGER.warn("[SkyMaxx] the totem stopped being drawn; ending it");
            director.abort();
            stamp.abort();
            jungle.abort();
        }
        if (boa.stalled()) {
            LOGGER.warn("[SkyMaxx] the Titanoboa stopped being drawn; ending it");
            boa.abort();
            boaStamp.abort();
        }
        audio.tick();
        if (!live) return;
        // The inventory first, so an item that came in with the kill is waiting when the detectors see it go.
        inventory.tick(client);
        tikiWatch.onTick();
        boaWatch.onTick();
    }

    /** A game chat line, read before any other mod can hide it (ButcherClient's early phase). */
    public static void onChat(Component message, boolean overlay) {
        if (!on) return;
        inventory.onChat(message, overlay);
        tikiWatch.onChat(message, overlay);
        boaWatch.onChat(message, overlay);
    }

    /** Every frame, from ButcherClient.drawOwnHud: drives both reveals' clocks and draws whatever is up. */
    public static void draw(GuiGraphicsExtractor ctx, DeltaTracker delta) {
        if (!on) return;
        try {
            totem.renderBeneathHud(ctx, delta);
        } catch (Throwable t) {
            LOGGER.error("[SkyMaxx] the totem failed to draw", t);
            recoverPose(ctx);
        }
        try {
            boaHud.renderBeneathHud(ctx, delta);
        } catch (Throwable t) {
            LOGGER.error("[SkyMaxx] the Titanoboa failed to draw", t);
            recoverPose(ctx);
        }
        try {
            totem.renderAboveHud(ctx, delta);
            boaHud.renderAboveHud(ctx, delta);
        } catch (Throwable t) {
            LOGGER.error("[SkyMaxx] a stamp failed to draw", t);
            recoverPose(ctx);
        }
    }

    /** An exception mid-draw leaves the pose stack a level deep; repeated every frame it overflows. */
    private static void recoverPose(GuiGraphicsExtractor ctx) {
        try {
            ctx.pose().clear();
        } catch (Throwable ignored) {
            // The frame is already lost.
        }
    }

    /** Everything running stops and everything watching forgets: leaving a world, /butcher stop, an error. */
    public static void standDown() {
        if (!on) return;
        if (director.owningScreen()) director.abort();
        if (boa.owningScreen()) boa.abort();
        audio.forceRestore();
        stamp.abort();
        jungle.abort();
        tikiWatch.reset();
        boaStamp.abort();
        boaWatch.reset();
        inventory.reset();
    }

    // ------------------------------------------------------------------ what ButcherClient asks

    /** A reveal is up, or its pre-roll is holding the screen: the HUD goes, as for any cutscene. */
    public static boolean animationOwnsScreen() {
        return on && (director.owningScreen() || boa.owningScreen());
    }

    /** A reveal is actually playing (not only armed, not only fading out). */
    public static boolean running() {
        return on && (director.running() || boa.running());
    }

    /** True while no game sound may play: from the pre-roll through the reveal to the last of the stamp. */
    public static boolean gameShouldBeSilent() {
        return on && (director.owningScreen() || director.inAftermath() || stamp.visible()
                || boa.owningScreen() || boaStamp.visible());
    }

    /** One of the two is close by, so the next game sound could be its drop's (audio/SoundHold). */
    public static boolean holdGameSounds() {
        return on && (tikiWatch.engaged() || boaWatch.engaged());
    }

    /** The skip key (held Backspace): both reveals settle at once. */
    public static void skip() {
        if (!on) return;
        if (director.running()) director.skip();
        if (boa.running()) boa.skip();
    }

    // ------------------------------------------------------------------ trying it

    /** What "Try it" offers (WaterTries, pure so the menu can use it). */
    public static final List<String> TIKI_TRIES = WaterTries.TIKI;
    public static final List<String> BOA_TRIES = WaterTries.BOA;

    /** Plays a "Try it" or a developer test: never counted. False (and nothing played) when a reveal has the screen. */
    public static boolean tryTiki(String outcome) {
        if (!on || director.owningScreen() || boa.owningScreen()) return false;
        switch (outcome) {
            case "RANDOM" -> {
                List<Prize> rolled = new ArrayList<>();
                for (Prize p : Prize.values()) {
                    if (p.dropped() && PREVIEW_DICE.nextDouble() < p.dropRate()) rolled.add(p);
                }
                director.beginPreview(rolled);
            }
            case "SCARE" -> director.beginTestScare();
            case "DOUBLE" -> director.beginTestPair(Prize.MASK, rollTiki(), 2.5F);
            default -> director.beginTest(Prize.valueOf(outcome));
        }
        return true;
    }

    public static boolean tryBoa(String outcome) {
        if (!on || director.owningScreen() || boa.owningScreen()) return false;
        switch (outcome) {
            case "RANDOM" -> {
                List<BoaPrize> rolled = new ArrayList<>();
                for (BoaPrize p : BoaPrize.values()) {
                    if (p.dropped() && PREVIEW_DICE.nextDouble() < p.dropRate()) rolled.add(p);
                }
                boa.beginPreview(rolled);
            }
            case "DOUBLE" -> boa.beginTestPair(BoaPrize.SHED, BoaPrize.NONE, 2.0F);
            default -> boa.beginTest(BoaPrize.valueOf(outcome));
        }
        return true;
    }

    /** Developer test: two totems, the second killed {@code seconds} after the first. */
    public static boolean testTikiPair(Prize a, Prize b, float seconds) {
        if (!on || director.owningScreen() || boa.owningScreen()) return false;
        director.beginTestPair(a, b, seconds);
        return true;
    }

    public static boolean testBoaPair(BoaPrize a, BoaPrize b, float seconds) {
        if (!on || director.owningScreen() || boa.owningScreen()) return false;
        boa.beginTestPair(a, b, seconds);
        return true;
    }

    private static Prize rollTiki() {
        Prize[] wins = {Prize.NONE, Prize.BOBBIN, Prize.BUBBLE};
        return wins[PREVIEW_DICE.nextInt(wins.length)];
    }

    // ------------------------------------------------------------------ plumbing the copied code uses

    /** What /butcher log shows for the water: what arrived in the inventory and what each detector made of it. */
    public static List<String> dropLog() {
        List<String> out = new ArrayList<>();
        if (!on) return out;
        out.add("§6Water fishing - arrived:");
        List<String> gains = inventory.recentGains();
        if (gains.isEmpty()) out.add("§8  nothing yet");
        for (String line : gains) out.add("  " + line);
        out.add("§6Wiki Tiki:");
        for (String line : tikiWatch.recentDecisions()) out.add("  " + line);
        out.add("§6Titanoboa:");
        for (String line : boaWatch.recentDecisions()) out.add("  " + line);
        return out;
    }

    /** A texture SkyMaxx's art registers: butcher:skymaxx_<path>. */
    public static Identifier id(String path) {
        return Identifier.fromNamespaceAndPath("butcher", "skymaxx_" + path);
    }

    /** A chat line of the reveals' own, in Butcher's style. */
    public static void chat(String message) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.gui != null) mc.gui.hud.getChat().addClientSystemMessage(com.butcher.ButcherClient.tagged(message));
    }
}
