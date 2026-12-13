package com.butcher;

import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import com.butcher.anim.AnimationManager;
import com.butcher.anim.ButcherHudRenderer;
import com.butcher.config.ButcherStats;
import com.butcher.config.PatternConfig;
import com.butcher.config.PatternConfig.AnimationMode;
import com.butcher.detect.DecisionLog;
import com.butcher.detect.DropDetector.DropResult;
import com.butcher.detect.HotbarDropWatcher;
import com.butcher.detect.ScathaWormTracker;
import com.butcher.detect.vanguard.CorpseHaul;
import com.butcher.detect.vanguard.VanguardLoot;
import com.butcher.detect.vanguard.VanguardWatcher;
import com.butcher.gui.ButcherMenuScreen;
import com.butcher.render.TextureBank;
import com.butcher.render.ScathaSkins;
import com.butcher.render.art.CaveArt;
import com.butcher.render.art.PropArt;
import com.butcher.render.art.ScathaArt;
import com.butcher.gui.ScopeMinigameScreen;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.command.v2.ClientCommandRegistrationCallback;
import net.fabricmc.fabric.api.client.command.v2.ClientCommands;
import net.fabricmc.fabric.api.client.command.v2.FabricClientCommandSource;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.message.v1.ClientReceiveMessageEvents;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.ChatScreen;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.nio.file.Files;
import java.nio.file.Path;

public class ButcherClient implements ClientModInitializer {
    public static final String MOD_ID = "butcher";
    public static final Logger LOGGER = LoggerFactory.getLogger("Butcher");

    public static PatternConfig config;
    public static final AnimationManager animationManager = new AnimationManager();
    private static ScopeMinigameScreen currentScope;

    /** The Thaw on screen, if one is. Owned exactly the way currentScope is. */
    private static com.butcher.gui.ThawScreen currentThaw;

    /**
     * Corpses read while a Thaw was already playing.
     *
     * Two corpses can be opened within seconds of each other, and the second one's loot
     * message is hidden just like the first's - so dropping it would lose it entirely. It
     * waits here and plays straight after.
     */
    private record PendingThaw(CorpseHaul haul, int streakBefore) {}
    private static final java.util.ArrayDeque<PendingThaw> thawQueue = new java.util.ArrayDeque<>();

    /** The profit window, while it is up - the next queued corpse waits for it. */
    private static com.butcher.gui.ProfitScreen currentProfit;

    /** A profit window waiting for the player to close whatever menu they have open, and since when. */
    private static com.butcher.gui.ProfitScreen pendingProfit;
    private static long pendingProfitAt;
    /** A profit window still waiting after this long is dropped: the player has moved on. */
    private static final long PROFIT_WAIT_MS = 20_000;

    private static boolean profitShowing() {
        return pendingProfit != null || (currentProfit != null && !currentProfit.isClosed());
    }

    /**
     * The Thaw has ended, finished or skipped: put the corpse's profit window up.
     *
     * Not straight away if the player has a screen open - a chest, their inventory, a menu. Putting
     * ours over a container would close it on the client only, out of step with the server. It waits
     * (see {@link #showPendingProfit}) until nothing is open.
     */
    public static void onThawFinished(CorpseHaul haul) {
        if (config == null || !config.vanguardProfit || !config.livePrices) return;
        pendingProfit = new com.butcher.gui.ProfitScreen(haul);
        pendingProfitAt = System.currentTimeMillis();
    }

    /** Opens the waiting profit window once no screen is open; called every tick. */
    private static void showPendingProfit(Minecraft client) {
        if (pendingProfit == null) return;
        if (client.player == null || System.currentTimeMillis() - pendingProfitAt > PROFIT_WAIT_MS) {
            pendingProfit = null;
            return;
        }
        if (client.gui.screen() != null) return;
        currentProfit = pendingProfit;
        pendingProfit = null;
        client.gui.setScreen(currentProfit);
    }

    /** Diana's cutscene, "The Chopping Block", while it plays. */
    private static com.butcher.gui.ChopScreen currentChop;

    private static boolean chopActive() {
        return currentChop != null && currentChop.isActive();
    }

    /**
     * Opens "The Chopping Block" in the HUD (CutsceneHud).
     *
     * @param creature whose head goes on the block - the kill's; null picks the drop's own
     *                 creature, or any of the four for a bust
     */
    public static void openChop(com.butcher.anim.ChopTimeline.Verdict verdict,
                                com.butcher.anim.ChopTimeline.Creature creature, boolean test) {
        if (!mayOpen("diana", test)) return;
        if (!test) {
            // The menu's Diana switches. Tests always play, whatever they say. Switched off, a kill still counts:
            // a known drop now, a kill once its drop has had time to come (unopenedDiana).
            if (config != null && !dianaPlays(verdict, creature)) {
                if (verdict == null) unopenedDiana.add(new Object[]{creature, System.currentTimeMillis()});
                else ButcherStats.get().onDiana(creature == null ? null : creature.name(),
                        verdict.win() ? com.butcher.render.DianaItems.name(verdict) : null);
                return;
            }
            // Counted before the screen is made, so its "your Nth" line includes this one. A kill
            // (verdict still null) is counted when its drop is known - ChopScreen.resolve.
            if (verdict != null) {
                ButcherStats.get().onDiana(creature == null ? null : creature.name(),
                        verdict.win() ? com.butcher.render.DianaItems.name(verdict) : null);
            }
        }
        com.butcher.gui.ChopScreen screen = new com.butcher.gui.ChopScreen(verdict, creature, test);
        currentChop = screen;
        com.butcher.render.CutsceneHud.show(screen);
    }

    /** The kill waiting for its drop that {@code verdict} belongs to: the one playing, if it waits and its creature can have dropped it. */
    private static com.butcher.gui.ChopScreen pendingChop(com.butcher.anim.ChopTimeline.Verdict verdict) {
        if (!chopActive()) return null;
        com.butcher.gui.ChopScreen s = currentChop;
        return s.pending() && !s.isTest() && s.canGive(verdict) ? s : null;
    }

    /**
     * A drop whose chat line came before its kill's nametag read 0 (it can: 28 ms, and 0 ms on 2026-12-02): {creature, when}
     * - null for the Dye, whose creature can be any. That kill is the drop's own and has had its Chopping Block; a kill
     * that matches it within {@link #DROP_BEAT_KILL_MS} is not opened or counted again. In 0.4.13-0.4.23 it opened a second
     * Chopping Block beside the first, as a bust, and before that it was counted as a bust kill of its own.
     */
    private static Object[] dropBeatKill;
    private static final long DROP_BEAT_KILL_MS = 1_500;

    /**
     * Diana kills of ours that got no screen (busts off, the creature switched off, another cutscene playing):
     * {creature, when}. Their drop line claims them; one that never comes is counted as a bust (tick).
     */
    private static final java.util.ArrayDeque<Object[]> unopenedDiana = new java.util.ArrayDeque<>();
    /** How long a kill's drop line may take - the Chopping Block's own deadline, with room to spare. */
    private static final long DIANA_DROP_WAIT_MS = com.butcher.gui.ChopScreen.RESOLVE_BY + 1_000;

    /** A Chopping Block skipped or cut into while it still waited for its drop: the kill goes back on the list. */
    public static void dianaKillUnshown(com.butcher.anim.ChopTimeline.Creature creature, long killedAt) {
        unopenedDiana.add(new Object[]{creature, killedAt});
    }

    /** Counts the unopened Diana kills whose drop never came, as busts. */
    private static void expireUnopenedDiana() {
        long now = System.currentTimeMillis();
        while (!unopenedDiana.isEmpty() && now - (long) unopenedDiana.peekFirst()[1] > DIANA_DROP_WAIT_MS) {
            com.butcher.anim.ChopTimeline.Creature c = (com.butcher.anim.ChopTimeline.Creature) unopenedDiana.pollFirst()[0];
            ButcherStats.get().onDiana(c == null ? null : c.name(), null);
        }
    }

    /** Whether the menu lets this kill or drop play the Chopping Block. */
    private static boolean dianaPlays(com.butcher.anim.ChopTimeline.Verdict verdict, com.butcher.anim.ChopTimeline.Creature creature) {
        if (!config.dianaAnimation) return false;
        if (verdict == com.butcher.anim.ChopTimeline.Verdict.DYE) return config.dianaDye;
        if (verdict == com.butcher.anim.ChopTimeline.Verdict.RELIC) return config.dianaChampion;
        if (creature == null) return true;
        return switch (creature) {
            case SPHINX -> config.dianaSphinx;
            case INQUISITOR -> config.dianaInquisitor;
            case MANTICORE -> config.dianaManticore;
            case KING_MINOS -> config.dianaKingMinos;
            case CHAMPION -> config.dianaChampion;
            // Their kills never play - only their own drops do, and one switch covers the seven.
            case MINOS_HUNTER, SIAMESE_LYNX, STRANDED_NYMPH, CRETAN_BULL, HARPY, GAIA_CONSTRUCT, MINOTAUR -> config.dianaCommon;
        };
    }

    private static boolean thawActive() {
        return currentThaw != null && currentThaw.isActive();
    }

    /** The kill a cutscene has already been opened for, so one death opens one screen. */
    private static long lastOpenedKill = -1;

    // Real detection, ported from decompiling Scatha-Pro's own jar: there is
    // no chat broadcast for a Scatha kill or its drop at all. Instead we
    // watch nearby armor-stand nametags for a Scatha worm dying, then diff
    // inventory item NBT for a couple of seconds afterward to see what it
    // actually dropped. See ScathaWormTracker / HotbarDropWatcher.
    /**
     * Why each detector did what it did, in plain English, readable in-game with
     * "/butcher log". Neither a Scatha kill nor a pet drop can be summoned on demand,
     * so when something comes out wrong this narration is the only evidence there is.
     */
    public static final DecisionLog decisions = new DecisionLog();

    /** The player's own Great White Sharks: a kill with nothing worth announcing plays Fin's bust. */
    private static final com.butcher.detect.SharkWatcher sharkWatcher = new com.butcher.detect.SharkWatcher(
            decisions, new com.butcher.detect.SharkWatcher.Listener() {
                @Override public void bust() {
                    ButcherStats.get().onSource("shark", null);
                    if (config == null || config.fishingBust) com.butcher.render.FinPopup.showBust();
                    else decisions.note("§8Fishing: bust not shown - turned off in the menu");
                }

                @Override public void tooth() {
                    ButcherStats.get().onSource("shark", com.butcher.detect.SharkDrops.Drop.TOOTH.title);
                    com.butcher.render.FinPopup.show(com.butcher.detect.SharkDrops.Drop.TOOTH);
                }
            });

    /** The colour the first stretch of a chat line containing {@code word} is drawn in, or -1. */
    static int colourOf(Component message, String word) {
        int[] found = {-1};
        message.visit((style, text) -> {
            if (found[0] == -1 && text.contains(word) && style.getColor() != null) found[0] = style.getColor().getValue();
            return java.util.Optional.empty();
        }, net.minecraft.network.chat.Style.EMPTY);
        return found[0];
    }

    private static final int[] LEGACY_RGB = {0x000000, 0x0000AA, 0x00AA00, 0x00AAAA, 0xAA0000, 0xAA00AA, 0xFFAA00, 0xAAAAAA, 0x555555,
            0x5555FF, 0x55FF55, 0x55FFFF, 0xFF5555, 0xFF55FF, 0xFFFF55, 0xFFFFFF};

    /** A line with its colours put back as section codes ("§6Ender Dragon") - a visitor's rarity is only its colour. */
    static String legacy(Component c) {
        StringBuilder out = new StringBuilder();
        c.visit((style, text) -> {
            net.minecraft.network.chat.TextColor col = style.getColor();
            if (col != null) {
                int rgb = col.getValue() & 0xFFFFFF;
                for (int i = 0; i < LEGACY_RGB.length; i++) {
                    if (LEGACY_RGB[i] == rgb) {
                        out.append('§').append("0123456789abcdef".charAt(i));
                        break;
                    }
                }
            }
            out.append(text);
            return java.util.Optional.empty();
        }, net.minecraft.network.chat.Style.EMPTY);
        return out.toString();
    }

    /** Lava fishing's rare creatures: a kill of ours opens Eruption, its drop line fills it in. */
    private static final com.butcher.detect.LavaWatcher lavaWatcher = new com.butcher.detect.LavaWatcher(
            decisions, new com.butcher.detect.LavaWatcher.Listener() {
        @Override
        public void kill(com.butcher.anim.EruptionTimeline.Creature creature, String why) {
            lavaKillScreen = null;
            if (!lavaCreatureOn(creature)) {
                decisions.note("§8Lava: " + creature.title + " is turned off in the menu");
                return;
            }
            if (bustsOff("lava", "Lava: " + creature.title)) return;
            if (isAnimationPlaying()) {
                // A double: a second of ours died while Eruption plays - it plays beside it (the user, 2026-11-13).
                if (eruptionActive() && currentEruption.acceptsSecond()) {
                    lavaKillScreen = openEruptionBeside(creature, null, false);
                    decisions.note(lavaKillScreen != null ? "§aLava: " + creature.title + " - a double, opened beside the one playing"
                            : "§8Lava: " + creature.title + " - not opened beside the one playing (too many at once)");
                    return;
                }
                decisions.note("§8Lava: not opened for the kill - a cutscene is already playing (a win still plays when its drop comes)");
                return;
            }
            openEruption(creature, null, false);
            lavaKillScreen = currentEruption;
        }

        @Override
        public void resolve(com.butcher.anim.EruptionTimeline.Creature creature, com.butcher.anim.EruptionTimeline.Drop drop, String line) {
            if (drop.win() && underFloor(drop.id)) drop = com.butcher.anim.EruptionTimeline.Drop.BUST;
            // The pending screen of this creature's kill (of a double's two, the oldest of its kind).
            com.butcher.gui.EruptionScreen pend = pendingEruption(drop, creature);
            boolean screen = pend != null;
            if (screen && pend.resolve(drop)) {
                decisions.note("§aLava: the kill's drop is " + (drop.win() ? drop.title : "nothing the animation plays - bust"));
                return;
            }
            if (drop.win()) {
                // Its kill never opened (something else was playing, it was skipped, or the line came too late for
                // the screen): the win plays now.
                killKnown(creature, drop, line);
            } else if (!screen && !killCounted(lavaKillScreen)) {
                countUnplayed("lava", null, "Lava: " + creature.title + "'s bust");
            }
            lavaKillScreen = null;
        }

        @Override
        public void killKnown(com.butcher.anim.EruptionTimeline.Creature creature, com.butcher.anim.EruptionTimeline.Drop drop, String line) {
            com.butcher.anim.EruptionTimeline.Drop dr = drop.win() && underFloor(drop.id) ? com.butcher.anim.EruptionTimeline.Drop.BUST : drop;
            if (drop != com.butcher.anim.EruptionTimeline.Drop.CARMINE && !lavaCreatureOn(creature)) {
                countUnplayed("lava", dr.win() ? dr.title : null, "Lava: " + creature.title + " (turned off in the menu)");
                return;
            }
            com.butcher.gui.EruptionScreen pend = pendingEruption(dr, creature);
            if (pend != null && pend.resolve(dr)) return;
            if (!dr.win() && bustStyle("lava") == 2) {
                countUnplayed("lava", null, "Lava: " + creature.title + "'s bust (busts are off)");
                return;
            }
            Runnable open = () -> openEruption(creature, dr, false);
            String what = "Lava: " + (dr.win() ? dr.title : creature.title + "'s bust");
            if (eruptionActive() && currentEruption.acceptsSecond()) {
                // A double: beside the one playing, not after it.
                if (openEruptionBeside(creature, dr, false) != null) return;
            }
            if (isAnimationPlaying()) {
                if (!makeRoom(dr.win(), what)) waitForTurn(open, dr.win(), what, () -> countUnplayed("lava", null, what));
                else open.run();
                return;
            }
            open.run();
        }
    });


    private static boolean lavaCreatureOn(com.butcher.anim.EruptionTimeline.Creature c) {
        if (config == null) return true;
        return switch (c) {
            case JAWBUS -> config.lavaJawbus;
            case THUNDER -> config.lavaThunder;
            case RAGNAROK -> config.lavaRagnarok;
            case SCUTTLER -> config.lavaScuttler;
            case PLHLEGBLAST -> true;
        };
    }


    /** Floor VII's rare chest drops: Necron's Chest, once one of them reaches the inventory from a chest. */
    private static final com.butcher.detect.DungeonChestWatcher dungeonWatcher = new com.butcher.detect.DungeonChestWatcher(decisions, (drop, why) -> {
        if (underFloor(drop.priceId)) {
            countUnplayed("dungeon", drop.title, "Necron: the " + drop.title + " (under your floor)");
            return;
        }
        Runnable open = () -> {
            // Master Mode's chest has Master Mode's dragons behind it.
            com.butcher.render.NecronScene.master = com.butcher.detect.DungeonChestWatcher.master();
            openSlayer(com.butcher.anim.SlayerTimeline.Boss.NECRON, drop, false);
        };
        String what = "Necron: the " + drop.title;
        if (isAnimationPlaying()) {
            if (!makeRoom(true, what)) waitForTurn(open, true, what);
            else open.run();
            return;
        }
        open.run();
    });

    /** The player's own tier IV Voidgloom Seraph: its kill opens the Seraph's Glyph, its drop line fills it in. */
    private static final com.butcher.detect.SeraphWatcher seraphWatcher = new com.butcher.detect.SeraphWatcher(
            decisions, new com.butcher.detect.SeraphWatcher.Listener() {
        @Override
        public void kill() {
            seraphKillScreen = null;
            if (bustsOff("seraph", "Seraph: the kill")) return;
            if (isAnimationPlaying()) {
                decisions.note("§8Seraph: not opened for the kill - a cutscene is already playing");
                return;
            }
            openSeraph(null, false);
            seraphKillScreen = currentSeraph;
        }

        @Override
        public void resolve(com.butcher.anim.SeraphTimeline.Drop drop, String line) {
            drop = seraphFloor(drop);
            boolean screen = currentSeraph != null && currentSeraph.isActive() && currentSeraph.pending() && !currentSeraph.isTest();
            if (screen && currentSeraph.resolve(drop)) {
                decisions.note("§aSeraph: the kill's drop is " + (drop.win() ? drop.title : "nothing the animation plays - bust"));
                return;
            }
            if (drop.win()) killKnown(drop, line);
            else if (!screen && !killCounted(seraphKillScreen)) countUnplayed("seraph", null, "Seraph: the bust");
            seraphKillScreen = null;
        }

        @Override
        public void killKnown(com.butcher.anim.SeraphTimeline.Drop drop, String line) {
            com.butcher.anim.SeraphTimeline.Drop d = seraphFloor(drop);
            if (!d.win() && bustStyle("seraph") == 2) {
                countUnplayed("seraph", null, "Seraph: the bust (busts are off)");
                return;
            }
            Runnable open = () -> openSeraph(d, false);
            String what = "Seraph: " + (d.win() ? d.title : "the bust");
            if (isAnimationPlaying()) {
                if (!makeRoom(d.win(), what)) waitForTurn(open, d.win(), what, () -> countUnplayed("seraph", null, what));
                else open.run();
                return;
            }
            open.run();
        }

        @Override
        public void spawned() {
            // The four small endings play only while their drop is worth 500k or more: have the prices in hand.
            if (config != null && !config.livePrices) return;
            com.butcher.market.Bazaar.request();
            for (com.butcher.anim.SeraphTimeline.Drop d : com.butcher.anim.SeraphTimeline.Drop.values()) {
                if (com.butcher.detect.SeraphDrops.floored(d)) com.butcher.market.LivePrice.request(d.priceId);
            }
        }
    });

    /** The 500k floor (the user's call): a floored drop worth less, or of unknown worth, plays as a bust. */
    private static com.butcher.anim.SeraphTimeline.Drop seraphFloor(com.butcher.anim.SeraphTimeline.Drop d) {
        if (d != null && d.win() && underFloor(d.priceId)) return com.butcher.anim.SeraphTimeline.Drop.BUST;
        if (d == null || !com.butcher.detect.SeraphDrops.floored(d)) return d;
        Double sell = com.butcher.market.Bazaar.sell(d.priceId);
        Long bin = com.butcher.market.LivePrice.cached(d.priceId);
        double worth = sell != null && sell > 0 ? sell : (bin != null ? bin : -1);
        if (worth >= 500_000) return d;
        decisions.note("§8Seraph: " + d.title + " is under the 500k floor (" + (worth < 0 ? "no price" : String.format("%,d", Math.round(worth))) + ") - bust");
        return com.butcher.anim.SeraphTimeline.Drop.BUST;
    }

    /**
     * Which slayer quest is running, read from every game line wherever the player is (each slayer watcher only hears
     * its own island): a slayer cutscene plays only for its own slayer's quest (SlayerQuest).
     */
    static final com.butcher.detect.SlayerQuest slayerQuest = new com.butcher.detect.SlayerQuest();

    /** The player's own tier IV Inferno Demonlord: its kill opens Hellion, its drop line fills it in. */
    private static final com.butcher.detect.HellionWatcher hellionWatcher = new com.butcher.detect.HellionWatcher(
            decisions, new com.butcher.detect.HellionWatcher.Listener() {
        @Override
        public void kill() {
            hellionKillScreen = null;
            if (bustsOff("blaze", "Blaze: the kill")) return;
            if (isAnimationPlaying()) {
                decisions.note("§8Blaze: not opened for the kill - a cutscene is already playing");
                return;
            }
            // Opened the moment it dies, drop unknown; the drop line fills it in before the reveal.
            openHellion(null, false);
            hellionKillScreen = currentHellion;
        }

        @Override
        public void resolve(com.butcher.anim.HellionTimeline.Drop drop, String line) {
            if (drop.win() && underFloor(drop.id)) drop = com.butcher.anim.HellionTimeline.Drop.BUST;
            boolean screen = currentHellion != null && currentHellion.isActive() && currentHellion.pending() && !currentHellion.isTest();
            if (screen && currentHellion.resolve(drop)) {
                decisions.note("§aBlaze: the kill's drop is " + (drop.win() ? drop.title : "nothing the animation plays - bust"));
                return;
            }
            if (drop.win()) killKnown(drop, line);
            else if (!screen && !killCounted(hellionKillScreen)) countUnplayed("blaze", null, "Blaze: the bust");
            hellionKillScreen = null;
        }

        @Override
        public void killKnown(com.butcher.anim.HellionTimeline.Drop drop, String line) {
            com.butcher.anim.HellionTimeline.Drop dr = drop.win() && underFloor(drop.id) ? com.butcher.anim.HellionTimeline.Drop.BUST : drop;
            if (!dr.win() && bustStyle("blaze") == 2) {
                countUnplayed("blaze", null, "Blaze: the bust (busts are off)");
                return;
            }
            Runnable open = () -> openHellion(dr, false);
            String what = "Blaze: " + (dr.win() ? dr.title : "the bust");
            if (isAnimationPlaying()) {
                if (!makeRoom(dr.win(), what)) waitForTurn(open, dr.win(), what, () -> countUnplayed("blaze", null, what));
                else open.run();
                return;
            }
            open.run();
        }
    }, slayerQuest);

    /**
     * The player's own Revenant Horror, Tarantula Broodfather and Sven Packmaster: a tier V kill opens The Grave, The
     * Cocoon or The Hunt (the Sven's tier V is the Packmaster Soul; its tier IV plays a win once it drops).
     */
    private static final com.butcher.detect.RevTaraWatcher revTaraWatcher = new com.butcher.detect.RevTaraWatcher(
            decisions, new com.butcher.detect.RevTaraWatcher.Listener() {
        @Override
        public void kill(com.butcher.anim.SlayerTimeline.Boss boss) {
            revTaraKillScreen = null;
            String who = boss.title;
            if (bustsOff(boss.key, who + ": the kill")) return;
            if (isAnimationPlaying()) {
                decisions.note("§8" + who + ": not opened for the kill - a cutscene is already playing");
                return;
            }
            openSlayer(boss, null, false);
            revTaraKillScreen = currentSlayer;
        }

        @Override
        public void resolve(com.butcher.anim.SlayerTimeline.Boss boss, com.butcher.anim.SlayerTimeline.Drop drop, String line) {
            if (drop.win() && underFloor(drop.priceId)) drop = com.butcher.anim.SlayerTimeline.Drop.BUST;
            boolean screen = currentSlayer != null && currentSlayer.isActive() && currentSlayer.pending() && !currentSlayer.isTest()
                    && currentSlayer.boss() == boss;
            if (screen && currentSlayer.resolve(drop)) {
                decisions.note("§a" + boss.title + ": the drop is " + (drop.win() ? drop.title : "nothing the animation plays - bust"));
                return;
            }
            if (drop.win()) killKnown(boss, drop, line);
            else if (!screen && !killCounted(revTaraKillScreen)) countUnplayed(boss.key, null, boss.title + ": the bust");
            revTaraKillScreen = null;
        }

        @Override
        public void killKnown(com.butcher.anim.SlayerTimeline.Boss boss, com.butcher.anim.SlayerTimeline.Drop drop, String line) {
            com.butcher.anim.SlayerTimeline.Drop dr = drop.win() && underFloor(drop.priceId) ? com.butcher.anim.SlayerTimeline.Drop.BUST : drop;
            if (!dr.win() && bustStyle(boss.key) == 2) {
                countUnplayed(boss.key, null, boss.title + ": the bust (busts are off)");
                return;
            }
            Runnable open = () -> openSlayer(boss, dr, false);
            String what = boss.title + ": " + (dr.win() ? dr.title : "the bust");
            if (isAnimationPlaying()) {
                if (!makeRoom(dr.win(), what)) waitForTurn(open, dr.win(), what, () -> countUnplayed(boss.key, null, what));
                else open.run();
                return;
            }
            open.run();
        }
    }, slayerQuest);

    /** The Grave or the Cocoon, while it plays. */
    private static com.butcher.gui.SlayerScreen currentSlayer;

    private static boolean slayerActive() {
        return currentSlayer != null && currentSlayer.isActive();
    }

    /** The Vault (the Crystal Nucleus), while it plays. */
    private static com.butcher.gui.NucleusScreen currentNucleus;

    private static boolean nucleusActive() {
        return currentNucleus != null && currentNucleus.isActive();
    }

    /** "The Egg", the Ender Dragon's cutscene, while it plays. Tests only so far: there is no detection yet. */
    private static com.butcher.gui.EggScreen currentEgg;

    private static boolean eggActive() {
        return currentEgg != null && currentEgg.isActive();
    }

    /** Opens the Egg in the HUD (CutsceneHud). {@code eyes}: the Summoning Eyes placed, for the odds it shows. */
    public static void openEgg(com.butcher.anim.EggTimeline.Drop drop, com.butcher.anim.EggTimeline.Dragon dragon, int eyes, boolean test) {
        if (!mayOpen("dragon", test)) return;
        // One at a time: the scene keeps the drop's skin in one place, and a second egg would take the first one's.
        if (eggActive()) currentEgg.interrupt();
        com.butcher.gui.EggScreen screen = new com.butcher.gui.EggScreen(drop, dragon, eyes, test);
        currentEgg = screen;
        com.butcher.render.CutsceneHud.show(screen);
    }

    /** A test run of the Vault: one of the user's real bundles of that tier, never counted. */
    public static void openNucleus(com.butcher.anim.NucleusTimeline.Tier tier, boolean test) {
        openNucleus(com.butcher.anim.NucleusHaul.test(tier), test, null, false, null);
    }

    private static void openNucleus(com.butcher.anim.NucleusHaul haul, boolean test, String nth, boolean plain,
                                    com.butcher.anim.NucleusTimeline.Crystal[] placed) {
        if (!mayOpen("nucleus", test)) return;
        com.butcher.gui.NucleusScreen screen = new com.butcher.gui.NucleusScreen(haul, test, nth, plain, placed);
        currentNucleus = screen;
        com.butcher.render.CutsceneHud.show(screen);
    }

    /** Crystal Nucleus loot bundles, read off chat (they arrive the tick the fifth crystal goes in). */
    public static final com.butcher.detect.NucleusWatcher nucleusWatcher =
            new com.butcher.detect.NucleusWatcher(decisions, ButcherClient::onNucleusHaul);

    /**
     * A bundle has been read: count it (a win - a drop worth 1.5M and up - by its showcase's name, a plain haul as a
     * run with none), record it, and play the Vault. Its chat lines are being held meanwhile (chatHeld) and come back
     * when the cutscene is over. A plain haul with plain hauls off plays nothing; a win under the price floor plays
     * as a plain haul; a win may cut into a plain cutscene, anything else waits its turn.
     */
    private static void onNucleusHaul(com.butcher.anim.NucleusHaul haul) {
        com.butcher.anim.NucleusTimeline.Tier tier = haul.tier();
        com.butcher.anim.NucleusHaul.Item best = haul.best();
        com.butcher.anim.NucleusTimeline.Crystal[] placed = nucleusWatcher.takePlaced();
        boolean win = tier != com.butcher.anim.NucleusTimeline.Tier.PLAIN && best != null;
        ButcherStats st = ButcherStats.get();
        st.onSource("nucleus", win ? best.name() : null);
        String nth = win ? "your " + com.butcher.gui.ChopScreen.ordinal(st.sourceDropCount("nucleus", best.name())) : null;
        com.google.gson.JsonObject rec = new com.google.gson.JsonObject();
        com.google.gson.JsonArray items = new com.google.gson.JsonArray();
        for (com.butcher.anim.NucleusHaul.Item it : haul.items) {
            com.google.gson.JsonObject o = new com.google.gson.JsonObject();
            o.addProperty("name", it.name());
            o.addProperty("count", it.count());
            if (it.id() != null) o.addProperty("id", it.id());
            items.add(o);
        }
        rec.add("items", items);
        rec.addProperty("tier", tier.name());
        rec.add("chat", com.butcher.detect.DropRecorder.chatSince(5_000));
        rec.add("decisions", com.butcher.detect.DropRecorder.decisions(5));
        com.butcher.detect.DropRecorder.record("nucleus_bundle", rec);
        if (!win && bustStyle("nucleus") == 2) {
            decisions.note("§8Crystal Nucleus: a plain haul - plain hauls are off, nothing played");
            return;
        }
        boolean floored = win && underFloor(best.id());
        if (floored) decisions.note("§8Crystal Nucleus: " + best.name() + " is under the price floor - played as a plain haul");
        Runnable open = () -> openNucleus(haul, false, nth, floored, placed);
        String what = "Crystal Nucleus: " + (win ? best.name() : "a plain haul");
        boolean big = win && !floored;
        if (isAnimationPlaying()) {
            if (!makeRoom(big, what)) waitForTurn(open, big, what);
            else open.run();
            return;
        }
        open.run();
    }

    /** Opens The Grave, The Cocoon or The Hunt in the HUD; {@code drop} null for a real kill whose drop is still to come. */
    public static void openSlayer(com.butcher.anim.SlayerTimeline.Boss boss, com.butcher.anim.SlayerTimeline.Drop drop, boolean test) {
        if (!mayOpen(boss.key, test)) return;
        com.butcher.gui.SlayerScreen screen = new com.butcher.gui.SlayerScreen(boss, drop, test);
        currentSlayer = screen;
        com.butcher.render.CutsceneHud.show(screen);
    }

    /** Diana's kills (nametags) and drops (chat). */
    private static final com.butcher.detect.DianaWatcher dianaWatcher = new com.butcher.detect.DianaWatcher(
            decisions, new com.butcher.detect.DianaWatcher.Listener() {
        @Override
        public void kill(com.butcher.anim.ChopTimeline.Creature creature) {
            Object[] beat = dropBeatKill;
            if (beat != null && System.currentTimeMillis() - (long) beat[1] <= DROP_BEAT_KILL_MS && (beat[0] == null || beat[0] == creature)) {
                dropBeatKill = null;
                decisions.note("§7Diana: this kill's drop came first and has had its Chopping Block - not opened or counted again");
                return;
            }
            // A common creature's kill plays only on "Busts and drops"; on "Only drops" it is not followed at all.
            if (com.butcher.anim.ChopTimeline.common(creature)
                    && !(config != null && config.dianaCommon && config.dianaCommonBusts)) return;
            if (bustsOff("diana", "Diana: the kill")) {
                unopenedDiana.add(new Object[]{creature, System.currentTimeMillis()});
                return;
            }
            if (isAnimationPlaying()) {
                decisions.note("§8Diana: not opened for the kill - a cutscene is already playing");
                unopenedDiana.add(new Object[]{creature, System.currentTimeMillis()});
                return;
            }
            // Opened the moment it dies, drop unknown; the drop's chat line fills it in.
            openChop(null, creature, false);
        }

        @Override
        public void drop(com.butcher.anim.ChopTimeline.Verdict verdict0, String line) {
            // A common creature's drop under the floor plays nothing: its kills never play, so there is no bust to
            // turn it into (a Shelmet under the floor would have played a Sphinx's bust). Counted all the same.
            // (On "Busts and drops" its kill's screen may be waiting for this line: then it resolves as a bust, below.)
            if (com.butcher.anim.ChopTimeline.common(verdict0) && underFloor(com.butcher.render.DianaItems.id(verdict0))
                    && !(currentChop != null && currentChop.pending() && !currentChop.isTest())) {
                decisions.note("§8Diana: " + com.butcher.render.DianaItems.name(verdict0) + " is under your floor - not played");
                com.butcher.anim.ChopTimeline.Creature from = com.butcher.anim.ChopTimeline.Creature.of(verdict0, 0);
                // Its kill, if one is waiting unshown, is this drop's - not a bust to count later.
                unopenedDiana.removeIf(k -> k[0] == from);
                ButcherStats.get().onDiana(from.name(), com.butcher.render.DianaItems.name(verdict0));
                return;
            }
            com.butcher.anim.ChopTimeline.Verdict verdict = verdict0.win() && underFloor(com.butcher.render.DianaItems.id(verdict0))
                    ? com.butcher.anim.ChopTimeline.Verdict.BUST : verdict0;
            // Of a double's two kills, the oldest still waiting whose creature can have dropped it.
            com.butcher.gui.ChopScreen pend = pendingChop(verdict);
            if (pend != null && pend.resolve(verdict)) {
                decisions.note("§aDiana: the kill's drop is " + com.butcher.render.DianaItems.name(verdict));
                return;
            }
            // A kill of ours that got no screen: this is its drop, and the screen it gets now counts it.
            Object[] kill = null;
            while (!unopenedDiana.isEmpty()) {
                Object[] k = unopenedDiana.pollLast();
                if (System.currentTimeMillis() - (long) k[1] <= DIANA_DROP_WAIT_MS) {
                    kill = k;
                    break;
                }
            }
            com.butcher.anim.ChopTimeline.Creature killed = kill == null ? null : (com.butcher.anim.ChopTimeline.Creature) kill[0];
            if (!verdict.win() && bustStyle("diana") == 2) {
                if (killed != null) ButcherStats.get().onDiana(killed.name(), null);
                return;
            }
            // A drop with no kill waiting: the Relic, the Dye, a loot-shared drop, or a drop whose
            // line beat the kill's nametag. The kill's head if there was one, else the drop's own
            // creature's, or any for the Dye.
            com.butcher.anim.ChopTimeline.Creature head = killed != null ? killed
                    : verdict == com.butcher.anim.ChopTimeline.Verdict.DYE ? null : com.butcher.anim.ChopTimeline.Creature.of(verdict, 0);
            Runnable open = () -> openChop(verdict, head, false);
            String what = "Diana: " + com.butcher.render.DianaItems.name(verdict);
            // No kill of ours had died yet: its nametag may read 0 a moment from now. That kill is this drop's.
            if (killed == null && verdict0.win()) {
                dropBeatKill = new Object[]{verdict0 == com.butcher.anim.ChopTimeline.Verdict.DYE ? null
                        : com.butcher.anim.ChopTimeline.Creature.of(verdict0, 0), System.currentTimeMillis()};
            }
            if (isAnimationPlaying()) {
                if (!makeRoom(verdict.win(), what)) waitForTurn(open, verdict.win(), what);
                else open.run();
                return;
            }
            open.run();
        }
    });

    private static final ScathaWormTracker wormTracker = new ScathaWormTracker(decisions);
    private static final HotbarDropWatcher dropWatcher = new HotbarDropWatcher(decisions);

    /**
     * Vanguard Frozen Corpses, which announce themselves in chat and so need none of the
     * machinery above - no tracker, no claim window, no inference.
     */
    public static final VanguardWatcher vanguardWatcher =
            new VanguardWatcher(decisions, ButcherClient::onCorpseHaul);

    // Below this many hearts, a tracked Scatha's death (and therefore its drop)
    // is imminent - that's the cue to start covering the hotbar/chat so the
    // player can't peek at what they got before the cutscene reveals it.
    // Set from the /butcher menu; this is only the floor if the config is
    // somehow unreadable.
    private static final int DEFAULT_HIDE_HP = 3;

    // Since SkyBlock 0.28 (the Pet Luck revamp, 2026-12-08) the Scatha drops its pet only at COMMON, 0.75%. Before
    // that it dropped RARE 0.24%, EPIC 0.12% and LEGENDARY 0.04%; those pets still exist, so the test keeps them.
    private static final String[] RARITIES = {"common", "rare", "epic", "legendary"};

    // The cutscene's cavern art, drawn by CaveArt rather than shipped as PNGs.
    public static final String TEX_CAVE = "cave_backdrop";
    public static final String TEX_GEM_L = "cave_gem_left";
    public static final String TEX_GEM_R = "cave_gem_right";
    public static final String TEX_ROCK_L = "cave_rock_left";
    public static final String TEX_ROCK_R = "cave_rock_right";
    public static final String TEX_GLOW_L = "cave_glow_left";
    public static final String TEX_GLOW_R = "cave_glow_right";
    public static final String TEX_SPARKLE = "cave_sparkle";
    public static final String TEX_BLOOM = "cave_gem_bloom";
    /** Edge darkening that thickens with every chop; see ScopeMinigameScreen. */
    public static final String TEX_VIGNETTE = "vignette";


    /**
     * Moves a config left behind by the old mod id.
     *
     * The mod used to be called "scathabutcher", so its settings lived in
     * config/scathabutcher.json and everything else in config/scathabutcher/. The rename
     * moved both, which would otherwise silently orphan them - and one of them is
     * expensive to lose: skins.json holds the real Scatha texture, and getting that back
     * means going and finding a live worm again.
     *
     * Runs before anything reads config, moves rather than copies, and never touches a
     * new-name file that already exists. Once it has run there is nothing left to find,
     * so it costs two existence checks per launch after that.
     */
    private static void adoptOldConfig() {
        Path dir = FabricLoader.getInstance().getConfigDir();
        moveAside(dir.resolve("scathabutcher.json"), dir.resolve("butcher.json"));
        moveAside(dir.resolve("scathabutcher"), dir.resolve("butcher"));
    }

    private static void moveAside(Path from, Path to) {
        try {
            if (!Files.exists(from) || Files.exists(to)) return;
            Files.move(from, to);
            LOGGER.info("[Butcher] moved {} to {} after the rename", from.getFileName(), to.getFileName());
        } catch (Exception e) {
            // Never worth failing startup over - without it the mod just starts on defaults.
            LOGGER.warn("[Butcher] could not move {} to {}", from, to, e);
        }
    }

    @Override
    public void onInitializeClient() {
        adoptOldConfig();
        config = PatternConfig.loadOrCreate();
        LOGGER.info("Butcher loaded, animation mode: {}", config.animationMode);
        // The Ledger: read the stats into it once (the pre-ledger stamps), and hear about stamps as they are earned.
        ButcherStats.get().ledger();
        ButcherStats.dianaShareAt = dianaWatcher::lastShareAt;
        ButcherStats.stamped = com.butcher.render.StampPopup::queue;
        // Water fishing: the Wiki Tiki's totem and the Titanoboa's rifle (SkyMaxx, by Rachie, merged with permission).
        // Its kills give way to one of ours already playing, as they did to each other.
        // Its own setup failing (an unreadable file, no audio device) leaves it off - never the whole mod unstarted.
        try {
            com.butcher.skymaxx.SkyMaxx.init(net.fabricmc.loader.api.FabricLoader.getInstance().getConfigDir()
                    .resolve("butcher").resolve("skymaxx").toFile());
        } catch (Throwable t) {
            LOGGER.error("Water fishing (SkyMaxx) could not start; it stays off", t);
        }
        com.butcher.skymaxx.SkyMaxx.butcherBusy = ButcherClient::ownCutscenePlaying;
        // Its stats are its own file; the Ledger reads them in (silently the first time) and stamps on every save.
        if (com.butcher.skymaxx.SkyMaxx.stats != null) {
            ButcherStats.extraFacts = com.butcher.skymaxx.SkyMaxx::facts;
            try {
                ButcherStats.get().waterChanged();
            } catch (RuntimeException e) {
                LOGGER.warn("The Ledger could not read water fishing's stats", e);
            }
            com.butcher.skymaxx.config.TikiStats.onSaved = () -> Safety.run("ledger", () -> ButcherStats.get().waterChanged());
        }
        skipKey = net.fabricmc.fabric.api.client.keymapping.v1.KeyMappingHelper.registerKeyMapping(new net.minecraft.client.KeyMapping(
                "key.butcher.skip", com.mojang.blaze3d.platform.InputConstants.Type.KEYSYM, org.lwjgl.glfw.GLFW.GLFW_KEY_BACKSPACE,
                net.minecraft.client.KeyMapping.Category.register(net.minecraft.resources.Identifier.fromNamespaceAndPath(MOD_ID, "main"))));

        // Placeholders only. The Scatha's real texture belongs to Hypixel and lives on the
        // mob itself, so ScathaSkins lifts it off a live worm the first time one is seen and
        // keeps it; these are what gets drawn until then. Registering only declares them -
        // each is drawn and uploaded the first time it is actually blitted.
        TextureBank.register(ScathaSkins.PLACEHOLDER_BODY, ScathaArt::placeholderBody);
        TextureBank.register(ScathaSkins.PLACEHOLDER_HEAD, ScathaArt::placeholderHead);
        TextureBank.register(com.butcher.render.art.ChristmasArt.TEX_SANTA_HAT, com.butcher.render.art.ChristmasArt::santaHat);
        TextureBank.register(com.butcher.render.art.ChristmasArt.TEX_CANDY, com.butcher.render.art.ChristmasArt::candyCane);
        TextureBank.register(com.butcher.render.art.ChristmasArt.TEX_COAL, com.butcher.render.art.ChristmasArt::coal);
        TextureBank.register(com.butcher.render.art.ChristmasArt.TEX_SNOW, com.butcher.render.art.ChristmasArt::snow);
        TextureBank.register(com.butcher.render.art.ChristmasArt.TEX_BULB, com.butcher.render.art.ChristmasArt::bulbSheet);

        // Props for the cutscene, all drawn in Java for the same reason as the skins.
        // The crystals share one greyscale facet sheet and get their colour from the
        // per-model tint, so a new gem costs a constant rather than an image.
        // The cavern and the two gemstone outcrops. These replace the PNGs that
        // tools/gen_cave.py and gen_gems.py used to produce - see CaveArt for why.
        TextureBank.register(TEX_CAVE, CaveArt::backdrop);
        TextureBank.register(TEX_GEM_L, () -> CaveArt.gems(false));
        TextureBank.register(TEX_GEM_R, () -> CaveArt.gems(true));
        TextureBank.register(TEX_ROCK_L, () -> CaveArt.rock(false));
        TextureBank.register(TEX_ROCK_R, () -> CaveArt.rock(true));
        TextureBank.register(TEX_GLOW_L, () -> CaveArt.rockGlow(false));
        TextureBank.register(TEX_GLOW_R, () -> CaveArt.rockGlow(true));
        TextureBank.register(TEX_SPARKLE, CaveArt::sparkle);
        TextureBank.register(TEX_BLOOM, CaveArt::gemBloom);
        TextureBank.register(TEX_VIGNETTE, CaveArt::vignette);

        // The menu's title icon: the mod's own icon at its native 32 x 32 (it is 8x pixel art; halving is exact).
        TextureBank.register(ButcherMenuScreen.TEX_ICON, () -> {
            try (java.io.InputStream in = ButcherClient.class.getResourceAsStream("/assets/butcher/icon.png")) {
                return com.butcher.gui.menu.MenuIcon.scaled(in == null ? null : javax.imageio.ImageIO.read(in), com.butcher.gui.menu.MenuView.ICON_SIZE);
            } catch (Exception e) {
                return com.butcher.gui.menu.MenuIcon.scaled(null, com.butcher.gui.menu.MenuView.ICON_SIZE);
            }
        });
        TextureBank.register(PropArt.TEX_CRYSTAL, PropArt::crystalFacets);
        TextureBank.register(PropArt.TEX_GEM_GLOW, PropArt::gemGlow);
        TextureBank.register(PropArt.TEX_CLEAVER, PropArt::cleaver);
        TextureBank.register(PropArt.TEX_STONE, PropArt::stone);
        TextureBank.register(com.butcher.render.art.ChestArt.TEX_BEDROCK_CHEST, com.butcher.render.art.ChestArt::bedrockChest);
        // Master Mode's dragons: the game's own dragon (a pack's too), paled to take their colours.
        TextureBank.register(com.butcher.render.art.NecronArt.TEX_SHAFT, com.butcher.render.art.NecronArt::shaft);
        TextureBank.register(com.butcher.render.art.NecronArt.TEX_DRAGON_PALE,
                () -> com.butcher.render.art.NecronArt.pale(readGameTexture("textures/entity/enderdragon/dragon.png")));

        // The Thaw. One ice sheet per crack pattern per stage - drawn lazily like everything
        // else here, so the twenty-four of them cost nothing until a corpse is opened.
        for (int v = 0; v < com.butcher.render.art.ThawArt.VARIANTS; v++) {
            for (int st = 0; st < com.butcher.render.art.ThawArt.STAGES; st++) {
                final int variant = v, stage = st;
                TextureBank.register(com.butcher.render.art.ThawArt.iceName(variant, stage),
                        () -> com.butcher.render.art.ThawArt.ice(variant, stage));
            }
        }
        TextureBank.register(com.butcher.render.art.ThawArt.TEX_CORPSE, com.butcher.render.art.ThawArt::corpse);
        TextureBank.register(com.butcher.render.art.ThawArt.TEX_PICK, com.butcher.render.art.ThawArt::pick);
        TextureBank.register(com.butcher.render.art.ThawArt.TEX_RAY, com.butcher.render.art.ThawArt::ray);
        TextureBank.register(com.butcher.render.art.ThawArt.TEX_SHARD, com.butcher.render.art.ThawArt::shard);
        TextureBank.register(com.butcher.render.art.ThawArt.TEX_AURA, com.butcher.render.art.ThawArt::aura);
        TextureBank.register(com.butcher.render.art.ChopArt.TEX_SHEET, com.butcher.render.art.ChopArt::sheet);
        TextureBank.register(com.butcher.render.art.ChopArt.TEX_GLOW, com.butcher.render.art.ChopArt::glow);
        TextureBank.register(com.butcher.render.art.ChopArt.TEX_RAYS, com.butcher.render.art.ChopArt::rays);
        TextureBank.register(com.butcher.render.art.ChopArt.TEX_RING, com.butcher.render.art.ChopArt::ring);
        TextureBank.register(com.butcher.render.art.ChopArt.TEX_SPLAT, com.butcher.render.art.ChopArt::splat);
        TextureBank.register(com.butcher.render.art.ChopArt.TEX_DROP, com.butcher.render.art.ChopArt::drop);
        TextureBank.register(com.butcher.render.art.ChopArt.TEX_VIGNETTE, com.butcher.render.art.ChopArt::vignette);
        TextureBank.register(com.butcher.render.art.ChopArt.TEX_YARN, com.butcher.render.art.ChopArt::yarn);
        TextureBank.register(com.butcher.render.art.ChopArt.TEX_WING, com.butcher.render.art.ChopArt::wing);
        TextureBank.register(com.butcher.render.art.ChopArt.TEX_PIXDROP, com.butcher.render.art.ChopArt::pixDrop);
        TextureBank.register(com.butcher.render.art.ChopArt.TEX_PIXSPLAT, com.butcher.render.art.ChopArt::pixSplat);
        TextureBank.register(com.butcher.render.art.ChopArt.TEX_PAGE, com.butcher.render.art.ChopArt::page);
        // The glint, from the game's own texture, read here at runtime - never bundled.
        TextureBank.register(com.butcher.render.art.ChopArt.TEX_GLINT, () -> {
            try (java.io.InputStream in = Minecraft.getInstance().getResourceManager()
                    .open(net.minecraft.resources.Identifier.withDefaultNamespace("textures/misc/enchanted_glint_item.png"))) {
                return com.butcher.render.art.ChopArt.glint(javax.imageio.ImageIO.read(in));
            } catch (Exception e) {
                LOGGER.warn("[Butcher] could not read the game's glint texture; drawing one instead", e);
                return com.butcher.render.art.ChopArt.glint(null);
            }
        });
        // Hellion's fire: the game's own animated strip, read at runtime (a resource pack's if there is
        // one) - adopting it by name gives only its first frame. Never bundled.
        // Eruption's lava: the game's animated strip, read at runtime (a pack's too), normalised to 20 frames of 16.
        TextureBank.register(com.butcher.render.EruptionScene.TEX_MAGMA, () -> com.butcher.render.art.LavaArt.strip(readGameTexture("textures/block/magma.png"), 3));
        TextureBank.register(com.butcher.render.EruptionScene.TEX_CRACKS, () -> com.butcher.render.art.LavaArt.crackMask(
                com.butcher.render.art.LavaArt.strip(readGameTexture("textures/block/magma.png"), 3)));
        TextureBank.register(com.butcher.render.EruptionScene.TEX_LAVA_GREY, () -> com.butcher.render.art.LavaArt.greyLava(
                com.butcher.render.art.LavaArt.strip(readGameTexture("textures/block/lava_still.png"), 20)));
        TextureBank.register(com.butcher.render.EruptionScene.TEX_LAVA, () -> com.butcher.render.art.LavaArt.strip(readGameTexture("textures/block/lava_still.png"), 20));
        TextureBank.register(com.butcher.render.HellionScene.TEX_FIRE, () -> com.butcher.render.art.HellionArt.fireStrip(readGameTexture("textures/block/fire_0.png")));
        TextureBank.register(com.butcher.render.HellionScene.TEX_FIRE_GREY, () -> com.butcher.render.art.HellionArt.greyFire(
                com.butcher.render.art.HellionArt.fireStrip(readGameTexture("textures/block/fire_0.png"))));
        TextureBank.register(com.butcher.render.SeraphScene.TEX_WHITE, () -> {
            java.awt.image.BufferedImage white = new java.awt.image.BufferedImage(4, 4, java.awt.image.BufferedImage.TYPE_INT_ARGB);
            for (int y = 0; y < 4; y++) for (int x = 0; x < 4; x++) white.setRGB(x, y, 0xFFFFFFFF);
            return white;
        });
        TextureBank.register(com.butcher.render.VanguardItems.TEX_GLACITE_POWDER,
                com.butcher.render.art.ThawArt::glacitePowder);
        TextureBank.register(com.butcher.render.art.ThawArt.TEX_COIN, com.butcher.render.art.ThawArt::coin);
        TextureBank.register(com.butcher.render.art.ThawArt.TEX_DRIP, com.butcher.render.art.ThawArt::drip);
        for (int v = 0; v < com.butcher.render.art.ThawArt.SPLATS; v++) {
            final int variant = v;
            TextureBank.register(com.butcher.render.art.ThawArt.splatName(variant),
                    () -> com.butcher.render.art.ThawArt.splat(variant));
        }

        // The cutscenes are not HUD elements any more: mixin/GuiFadeMixin draws them itself, on
        // a stratum of their own, once the HUD pass and its fade are over (drawOwnHud). Inside
        // the pass, 0.2.37 played the sounds and drew nothing.

        // Advance the animation clock, and boot the player out of the chat
        // input box if they try to open it mid-animation. Also true for the
        // scope minigame's own Screen: pressing "t" would otherwise replace
        // it with the vanilla ChatScreen, so re-assert it while it's active.
        // This is also where the real (non-chat-based) drop detection runs:
        // both watchers are cheap per-tick scans (nearby armor stands, and
        // inventory item NBT), so they just tick alongside everything else.
        ClientTickEvents.END_CLIENT_TICK.register(client -> {
            animationManager.tick();
            if (animationManager.isPlaying() && client.gui.screen() instanceof ChatScreen) {
                client.gui.setScreen(null);
            }
            // Only the bookkeeping is left here. Putting the cutscene BACK when
            // something had replaced it used to live on this line, and it is now
            // GuiScreenMixin's job to stop the replacement happening at all - which is
            // better by a whole tick, since re-asserting afterwards means the pause menu
            // really did open and the player really did see it flash past.
            if (currentScope != null && !currentScope.isActive()) {
                currentScope = null;
            }

            // Detection runs on Hypixel only (Safety.onHypixel), and each source stops for the session after
            // repeated errors (Safety.on). Every watcher runs inside Safety.run: one that throws is logged and
            // stopped, and the tick goes on for the rest.
            boolean live = client.player != null && Safety.onHypixel();
            takePendingShot(client);
            if (live) welcomeOnce(client);
            // Which island this is (detect/Location): each nametag scan runs only where its creatures live, and an
            // island it cannot read runs them all, as before.
            if (live) com.butcher.detect.Location.tick();
            com.butcher.detect.DecisionLog.verbose = config.recordDrops;
            // Not on Hypixel (or out of the world): nothing followed, so no Scatha keeps the game's sounds held back.
            if (!live) wormTracker.reset();
            if (config.animationMode != AnimationMode.NONE && live
                    && !com.butcher.detect.Location.maybeIn(com.butcher.detect.Location.CRYSTAL_HOLLOWS)) {
                // Off the Hollows: nothing to follow, and a fresh inventory baseline when we come back.
                Safety.run("scatha", () -> {
                    wormTracker.tick(null);
                    dropWatcher.reset();
                });
            } else if (config.animationMode != AnimationMode.NONE && live) Safety.run("scatha", () -> {
                wormTracker.tick(client.player);
                openCutsceneOnKill(client);
                // The watcher spots a drop by comparing this tick's inventory against
                // last tick's, so it has to run on *every* tick without exception -
                // skip one and the change that happened across the gap is invisible,
                // because the baseline it would have been measured against is already
                // gone. Only announcing the result is conditional: a cutscene that is
                // still waiting to be told what fell must be fed (that is the whole
                // point of opening early), but one that already knows must not be
                // played over the top of.
                dropWatcher.tick(client.player, wormTracker, !isAnimationPlaying() || awaitingDrop());
            });
            // Every animation's sound, not only the Scatha's: inside the check above, switching the
            // cleaver off left the synth unstarted and every other cutscene silent.
            com.butcher.audio.ButcherAudio.tick();
            // Outside the player check: a half-read loot message has to be able to time
            // out even if the player went away mid-message.
            Safety.run("vanguard", vanguardWatcher::tick);
            Safety.run("nucleus", nucleusWatcher::tick);

            // Off their island a watcher is ticked with no player: it forgets what it followed and scans nothing.
            // The seven common creatures' kills are followed only on the menu's "Busts and drops".
            dianaWatcher.common = config.dianaCommon && config.dianaCommonBusts;
            if (live && config.dianaAnimation) Safety.run("diana", () -> dianaWatcher.tick(
                    island(com.butcher.detect.Location.HUB) ? client.player : null, config.dianaHidePct));
            if (live && config.fishingAnnounce) Safety.run("shark", () -> sharkWatcher.tick(client.player));
            if (live && config.blazeAnimation) Safety.run("blaze", () -> hellionWatcher.tick(
                    island(com.butcher.detect.Location.CRIMSON_ISLE) ? client.player : null, config.blazeHidePct));
            if (live && (config.revAnimation || config.taraAnimation || config.svenAnimation)) Safety.run("revenant", () -> {
                revTaraWatcher.revenant = config.revAnimation;
                revTaraWatcher.tarantula = config.taraAnimation;
                revTaraWatcher.sven = config.svenAnimation;
                // Sven is fought in the Hub's Ruins and Castle and The Park's Howling Cave.
                boolean there = island(com.butcher.detect.Location.HUB) || island(com.butcher.detect.Location.SPIDERS_DEN)
                        || island(com.butcher.detect.Location.CRIMSON_ISLE) || island(com.butcher.detect.Location.THE_PARK);
                revTaraWatcher.tick(there ? client.player : null, Math.max(config.svenHidePct, Math.max(config.revHidePct, config.taraHidePct)));
            });
            if (live && seraphOn()) Safety.run("seraph", () -> seraphWatcher.tick(
                    island(com.butcher.detect.Location.THE_END) ? client.player : null, config.seraphHidePct));
            if (live && config.lavaAnimation) Safety.run("lava", () -> {
                lavaWatcher.lootShare = config.lavaLootShare;
                lavaWatcher.self = client.player == null ? null : client.player.getGameProfile().name();
                lavaWatcher.tick(island(com.butcher.detect.Location.CRIMSON_ISLE) ? client.player : null, config.lavaHidePct);
            });
            // Necron's Chest: a reward chest's screen and the inventory, wherever they are (the boss room, Croesus).
            if (live && config.dungeonAnimation) Safety.run("dungeon", () -> dungeonWatcher.tick(client));
            // The Automaton's and the Summoning Eye's pop-ups, and the Garden.
            Popups.tick(client, live);
            // Water fishing (SkyMaxx): its clocks run in the render loop, its detectors here.
            Safety.run("water", () -> com.butcher.skymaxx.SkyMaxx.tick(client, live && Safety.on("water")));
            // Slayer bosses' nametags, recorded for detection to be written against (no animation yet).
            if (client.player != null && config.recordDrops) com.butcher.detect.SlayerRecorder.tick(client.player);
            if (client.player != null) {
                // Start every Vanguard item's skin download the first time there is a player,
                // so the heads are ready long before anyone opens a corpse.
                com.butcher.render.VanguardItems.prewarm();
                com.butcher.render.HeadSkins.FISHING.prewarm();
                com.butcher.render.HeadSkins.SLAYER.prewarm();
                com.butcher.render.HeadSkins.SCATHA.prewarm();
                com.butcher.render.HeadSkins.REVTARA.prewarm();
                com.butcher.render.HeadSkins.GARDEN.prewarm();
                com.butcher.render.HeadSkins.LAVA.prewarmPixels();
                // A head we could not find in any repo, taken from whatever menu shows it (the bazaar).
                com.butcher.detect.HeadCapture.tick(client);
            }
            // Out of the world (disconnected, or back at the title screen): nothing waiting from the old
            // server may play or pour its chat into the next one.
            if (client.player == null) com.butcher.audio.SoundHold.clear();
            if (client.player == null && (!ChatHold.isEmpty() || !waiting.isEmpty() || !thawQueue.isEmpty())) {
                ChatHold.clear();
                waiting.clear();
                thawQueue.clear();
            }
            showPendingProfit(client);
            expireUnopenedDiana();
            skipTick();
            watchdog();
            ledgerWorthTick();
            floorPrices();
            if (currentThaw != null && !currentThaw.isActive()) currentThaw = null;
            clearFinished();
            runWaiting();
            if (!ChatHold.isEmpty() && !chatHeld()) ChatHold.release();
            if (currentThaw == null && !thawQueue.isEmpty() && !isAnimationPlaying() && !profitShowing()) {
                PendingThaw next = thawQueue.poll();
                openThaw(client, next.haul(), next.streakBefore());
            }
            // Last, after anything this tick could have opened: a sound held from the tick of a kill is dropped
            // once the silence is on, and what was already playing fades and stops (SkyMaxx's way).
            com.butcher.audio.SoundHold.tick(gameShouldBeSilent());
            com.butcher.audio.GameMute.set(gameShouldBeSilent() && !gameQuieterInstead());
            // A chat that was already open when a cutscene or the pre-kill hide began would draw the drop's line
            // over it: it is shut (what was typed comes back the next time it opens).
            if (chatShut() && client.gui.screen() instanceof ChatScreen) client.gui.setScreen(null);
        });

        // Chat still gets hidden while an animation is playing (that's the
        // whole point of the cutscene), even though it's no longer what
        // triggers the animation in the first place.
        // In a phase of our own, ahead of every other mod's: Fabric stops at the first listener that vetoes a
        // line, and Feesh vetoes Hypixel's sea creature catch lines (replacing them with its own local line),
        // so after it we never saw them. Our listener only hides what it always hid.
        net.minecraft.resources.Identifier first = net.minecraft.resources.Identifier.fromNamespaceAndPath(MOD_ID, "first");
        ClientReceiveMessageEvents.ALLOW_CHAT.addPhaseOrdering(first, net.fabricmc.fabric.api.event.Event.DEFAULT_PHASE);
        ClientReceiveMessageEvents.ALLOW_GAME.addPhaseOrdering(first, net.fabricmc.fabric.api.event.Event.DEFAULT_PHASE);
        ClientReceiveMessageEvents.ALLOW_CHAT.register(first, (message, signedMessage, sender, params, receptionTimestamp) ->
                allowChatLine(message, true, false));
        ClientReceiveMessageEvents.ALLOW_GAME.register(first, (message, overlay) -> allowChatLine(message, false, overlay));

        ClientCommandRegistrationCallback.EVENT.register((dispatcher, registryAccess) -> {
            // Two branches, one per drop source, and every level on its own lists what is
            // under it - "/butcher test", "/butcher test scatha" and so on each print their
            // options, clickable, instead of failing with an unhelpful "incomplete command".
            LiteralArgumentBuilder<FabricClientCommandSource> petNode = ClientCommands.literal("pet")
                    .executes(ctx -> options(ctx, "test scatha pet",
                            "common", "a common pet (the only one that drops since 0.28)",
                            "rare", "a rare pet", "epic", "an epic pet", "legendary", "a legendary pet"));
            for (String rarity : RARITIES) {
                petNode.then(ClientCommands.literal(rarity).executes(ctx -> {
                    triggerTest(DropResult.pet(rarity));
                    return 1;
                }));
            }

            LiteralArgumentBuilder<FabricClientCommandSource> scathaNode = ClientCommands.literal("scatha")
                    .executes(ctx -> options(ctx, "test scatha",
                            "random", "a drop rolled against the real odds",
                            "gemstone", "the gemstone ending",
                            "block", "the Dwarven O's ending",
                            "pet", "the pet ending - pick a rarity",
                            "hide", "the pre-kill HUD hide, for four seconds",
                            "firework", "the pet-drop firework on its own"))
                    .then(ClientCommands.literal("random").executes(ctx -> {
                        triggerTest(randomDrop());
                        return 1;
                    }))
                    .then(ClientCommands.literal("gemstone").executes(ctx -> {
                        triggerTest(DropResult.gemstone());
                        return 1;
                    }))
                    .then(ClientCommands.literal("block").executes(ctx -> {
                        triggerTest(DropResult.blocked());
                        return 1;
                    }))
                    .then(petNode)
                    .then(ClientCommands.literal("hide").executes(ctx -> {
                        testPreKillHide(4000);
                        ctx.getSource().sendFeedback(tagged(
                                "§6§7running the pre-kill hide for 4 seconds"
                                        + (config.hideHud
                                        ? " §8(the HUD goes)" : " §8(HUD hiding is off)")));
                        return 1;
                    }))
                    .then(ClientCommands.literal("firework").executes(ctx -> {
                        // The firework is the one payoff that cannot be checked without a
                        // pet, which is a one-in-two-thousand drop - so it gets its own
                        // command rather than being untestable in practice.
                        com.butcher.anim.PetDropFirework.burst("legendary");
                        ctx.getSource().sendFeedback(tagged(
                                "§6§7firework fired §8- look straight ahead"));
                        return 1;
                    }));

            LiteralArgumentBuilder<FabricClientCommandSource> vanguardNode = ClientCommands.literal("vanguard")
                    .executes(ctx -> options(ctx, "test vanguard",
                            "random", "a corpse rolled against the real loot table",
                            "crash", "all commons",
                            "reveal", "ends on a random uncommon",
                            "explode", "ends on a random legendary",
                            "locket", "ends on the Shattered Locket, with its own ending",
                            "dye", "ends on the Frostbitten Dye",
                            "doublelocket", "two Shattered Lockets - the double",
                            "locketx2", "\"Shattered Locket x2\" on one line - the double",
                            "locketdye", "a Shattered Locket and the Frostbitten Dye - the double"))
                    .then(ClientCommands.literal("random").executes(ctx -> {
                        CorpseHaul haul = randomCorpse();
                        ctx.getSource().sendFeedback(tagged(
                                "§6§7rolled a corpse: §f" + haul.describe()));
                        injectTest(haul);
                        return 1;
                    }))
                    // Each ending on demand. A legendary is one corpse in fifteen and the Dye
                    // one in several thousand, so without these most of the Thaw could only
                    // ever be seen by luck.
                    .then(ClientCommands.literal("crash").executes(ctx -> testThaw(ctx, VanguardLoot.Tier.COMMON)))
                    .then(ClientCommands.literal("reveal").executes(ctx -> testThaw(ctx, VanguardLoot.Tier.UNCOMMON)))
                    .then(ClientCommands.literal("explode").executes(ctx -> testThaw(ctx, VanguardLoot.Tier.LEGENDARY)))
                    .then(ClientCommands.literal("locket").executes(ctx -> testThaw(ctx, VanguardLoot.Tier.LEGENDARY, "Shattered Locket")))
                    .then(ClientCommands.literal("dye").executes(ctx -> testThaw(ctx, VanguardLoot.Tier.SPECIAL)))
                    // The double (ThawTimeline.MID_LENGTH): two jackpots in one corpse.
                    .then(ClientCommands.literal("doublelocket").executes(ctx -> testDouble(ctx,
                            new String[]{"Shattered Locket", "Shattered Locket"}, new int[]{1, 1})))
                    .then(ClientCommands.literal("locketx2").executes(ctx -> testDouble(ctx,
                            new String[]{"Shattered Locket"}, new int[]{2})))
                    .then(ClientCommands.literal("locketdye").executes(ctx -> testDouble(ctx,
                            new String[]{"Shattered Locket", "Frostbitten Dye"}, new int[]{1, 1})));

            LiteralArgumentBuilder<FabricClientCommandSource> dianaNode = ClientCommands.literal("diana")
                    .executes(ctx -> options(ctx, "test diana",
                            "bust", "nothing inside",
                            "relic", "Minos Relic (moonstone)",
                            "brainfood", "Brain Food (wisteria)",
                            "looting", "Looting VII (Egyptian blue)",
                            "chimera", "Chimera I (thulian pink)",
                            "dye", "Mythological Dye (olive)",
                            "stinger", "Fateful Stinger (viridian)",
                            "manticore", "Manti-core (viridian)",
                            "crown", "Crown of Greed (carmine)",
                            "wool", "Shimmering Wool (carmine)",
                            "hilt", "Hilt of Revelations (Minos Hunter)",
                            "plushie", "Crochet Tiger Plushie (Siamese Lynxes)",
                            "souvenir", "Washed-up Souvenir (Stranded Nymph)",
                            "urn", "Cretan Urn (Cretan Bull)",
                            "remedies", "Antique Remedies (Harpy)",
                            "shelmet", "Dwarf Turtle Shelmet (Gaia Construct)",
                            "stick", "Daedalus Stick (Minotaur)",
                            "looting", "Looting VII (the Sphinx's book)",
                            "mob <name>", "any of the twelve creatures' own animation, with no drop",
                            "unknown", "the neutral ending, when a drop cannot be identified"));
            // Each creature's own animation on the block, ending in a bust: /butcher test diana mob harpy
            String[] mobWords = new String[com.butcher.anim.ChopTimeline.Creature.values().length * 2];
            for (com.butcher.anim.ChopTimeline.Creature k : com.butcher.anim.ChopTimeline.Creature.values()) {
                mobWords[k.ordinal() * 2] = k.name().toLowerCase(java.util.Locale.ROOT);
                mobWords[k.ordinal() * 2 + 1] = k.title() + ", with no drop";
            }
            LiteralArgumentBuilder<FabricClientCommandSource> mobNode = ClientCommands.literal("mob")
                    .executes(ctx -> options(ctx, "test diana mob", mobWords));
            for (com.butcher.anim.ChopTimeline.Creature k : com.butcher.anim.ChopTimeline.Creature.values()) {
                mobNode.then(ClientCommands.literal(k.name().toLowerCase(java.util.Locale.ROOT)).executes(ctx -> {
                    openChop(com.butcher.anim.ChopTimeline.Verdict.BUST, k, true);
                    return 1;
                }));
            }
            dianaNode.then(mobNode);
            for (com.butcher.anim.ChopTimeline.Verdict v : com.butcher.anim.ChopTimeline.Verdict.values()) {
                String word = switch (v) {
                    case BRAIN_FOOD -> "brainfood";
                    case LOOTING_VII -> "looting";
                    case FATEFUL_STINGER -> "stinger";
                    case MANTI_CORE -> "manticore";
                    case CROWN_OF_GREED -> "crown";
                    case SHIMMERING_WOOL -> "wool";
                    case HILT_OF_REVELATIONS -> "hilt";
                    case CROCHET_TIGER_PLUSHIE -> "plushie";
                    case WASHED_UP_SOUVENIR -> "souvenir";
                    case CRETAN_URN -> "urn";
                    case ANTIQUE_REMEDIES -> "remedies";
                    case DWARF_TURTLE_SHELMET -> "shelmet";
                    case DAEDALUS_STICK -> "stick";
                    default -> v.name().toLowerCase(java.util.Locale.ROOT);
                };
                dianaNode.then(ClientCommands.literal(word).executes(ctx -> {
                    testChop(v);
                    return 1;
                }));
            }

            LiteralArgumentBuilder<FabricClientCommandSource> blazeNode = ClientCommands.literal("blaze")
                    .executes(ctx -> options(ctx, "test slayer blaze",
                            "bust", "burns out to ash",
                            "duplex", "Duplex I (Spirit)",
                            "crystal", "Scorched Power Crystal (Spirit)",
                            "subzero", "Subzero Inverter (Spirit)",
                            "wilsons", "Wilson's Engineering Plans (Spirit)",
                            "paragon", "Paragon Shard (Crystal)",
                            "dice", "Archfiend Dice (Auric)",
                            "highclass", "High Class Archfiend Dice (Auric)",
                            "flamedye", "Flame Dye (Auric)"));
            for (com.butcher.anim.HellionTimeline.Drop d : com.butcher.anim.HellionTimeline.Drop.values()) {
                String word = switch (d) {
                    case SCORCHED_CRYSTAL -> "crystal";
                    case ARCHFIEND_DICE -> "dice";
                    case HIGH_CLASS_DICE -> "highclass";
                    case FLAME_DYE -> "flamedye";
                    default -> d.name().toLowerCase(java.util.Locale.ROOT);
                };
                blazeNode.then(ClientCommands.literal(word).executes(ctx -> {
                    Minecraft.getInstance().execute(() -> openHellion(d, true));
                    return 1;
                }));
            }
            LiteralArgumentBuilder<FabricClientCommandSource> endermanNode = ClientCommands.literal("enderman")
                    .executes(ctx -> options(ctx, "test slayer enderman",
                            "bust", "a black beam - nothing worth it",
                            "merger", "Etherwarp Merger (white)",
                            "eye", "Summoning Eye (light blue)",
                            "paragon", "Paragon Shard (light blue)",
                            "rune", "Enchant Rune I (light blue)",
                            "chalice", "Handy Blood Chalice (its own ending)",
                            "espresso", "Pocket Espresso Machine (its own ending)",
                            "dice", "Sinful Dice (its own ending)",
                            "skin", "Void Conqueror Enderman Skin (its own ending)",
                            "upgrade", "Exceedingly Rare Ender Artifact Upgrade (the jackpot)",
                            "idol", "End Stone Idol (the jackpot)",
                            "core", "Judgement Core (the judgement)",
                            "dye", "Byzantium Dye (the judgement)"));
            for (com.butcher.anim.SeraphTimeline.Drop d : com.butcher.anim.SeraphTimeline.Drop.values()) {
                String word = switch (d) {
                    case ETHERWARP_MERGER -> "merger";
                    case SUMMONING_EYE -> "eye";
                    case ENCHANT_RUNE -> "rune";
                    case BLOOD_CHALICE -> "chalice";
                    case SINFUL_DICE -> "dice";
                    case VOID_SKIN -> "skin";
                    case ARTIFACT_UPGRADE -> "upgrade";
                    case END_STONE_IDOL -> "idol";
                    case JUDGEMENT_CORE -> "core";
                    case BYZANTIUM_DYE -> "dye";
                    default -> d.name().toLowerCase(java.util.Locale.ROOT);
                };
                endermanNode.then(ClientCommands.literal(word).executes(ctx -> {
                    Minecraft.getInstance().execute(() -> openSeraph(d, true));
                    return 1;
                }));
            }
            LiteralArgumentBuilder<FabricClientCommandSource> slayerNode = ClientCommands.literal("slayer")
                    .executes(ctx -> options(ctx, "test slayer",
                            "revenant", "The Grave - the Revenant Horror",
                            "tarantula", "The Cocoon - the Tarantula Broodfather",
                            "sven", "The Hunt - the Sven Packmaster",
                            "blaze", "Hellion - the Inferno Demonlord",
                            "enderman", "The Seraph's Glyph - the Voidgloom Seraph"))
                    .then(slayerTestNode("revenant", "test slayer revenant", com.butcher.anim.SlayerTimeline.Boss.REVENANT))
                    .then(slayerTestNode("tarantula", "test slayer tarantula", com.butcher.anim.SlayerTimeline.Boss.TARANTULA))
                    .then(slayerTestNode("sven", "test slayer sven", com.butcher.anim.SlayerTimeline.Boss.SVEN))
                    .then(blazeNode)
                    .then(endermanNode);

            // Necron's Chest and the two fishing pop-ups: each word plays what the menu's Try it plays.
            java.util.List<String> fishing = new java.util.ArrayList<>();
            for (com.butcher.detect.FishingPopupDrops.Drop d : com.butcher.detect.FishingPopupDrops.Drop.values()) {
                java.util.Collections.addAll(fishing, d.name().toLowerCase(java.util.Locale.ROOT), d.name(), d.title + " (" + d.creature + ")");
            }

            LiteralArgumentBuilder<FabricClientCommandSource> sharkNode = ClientCommands.literal("shark")
                    .executes(ctx -> options(ctx, "test shark",
                            "megalodon", "a common Megalodon pet (what drops since 0.28)",
                            "epic", "an epic Megalodon pet",
                            "legendary", "a legendary Megalodon pet",
                            "tooth", "a Great White Shark Tooth",
                            "bust", "a Great White Shark that dropped neither"))
                    .then(ClientCommands.literal("megalodon").executes(ctx -> {
                        com.butcher.render.FinPopup.show(com.butcher.detect.SharkDrops.Drop.MEGALODON_COMMON);
                        return 1;
                    }))
                    .then(ClientCommands.literal("epic").executes(ctx -> {
                        com.butcher.render.FinPopup.show(com.butcher.detect.SharkDrops.Drop.MEGALODON_EPIC);
                        return 1;
                    }))
                    .then(ClientCommands.literal("legendary").executes(ctx -> {
                        com.butcher.render.FinPopup.show(com.butcher.detect.SharkDrops.Drop.MEGALODON_LEGENDARY);
                        return 1;
                    }))
                    .then(ClientCommands.literal("tooth").executes(ctx -> {
                        com.butcher.render.FinPopup.show(com.butcher.detect.SharkDrops.Drop.TOOTH);
                        return 1;
                    }))
                    .then(ClientCommands.literal("bust").executes(ctx -> {
                        com.butcher.render.FinPopup.showBust();
                        return 1;
                    }));

            LiteralArgumentBuilder<FabricClientCommandSource> ghostNode = ClientCommands.literal("ghost")
                    .executes(ctx -> options(ctx, "test ghost",
                            "sorrow", "a Ghost drops Sorrow",
                            "plasma", "a Ghost drops Plasma"))
                    .then(ClientCommands.literal("sorrow").executes(ctx -> {
                        com.butcher.render.GhostPopup.show(com.butcher.detect.GhostDrops.Drop.SORROW);
                        return 1;
                    }))
                    .then(ClientCommands.literal("plasma").executes(ctx -> {
                        com.butcher.render.GhostPopup.show(com.butcher.detect.GhostDrops.Drop.PLASMA);
                        return 1;
                    }));

            LiteralArgumentBuilder<FabricClientCommandSource> automatonNode = ClientCommands.literal("automaton")
                    .executes(ctx -> {
                        Minecraft.getInstance().execute(() -> Popups.testAutomaton(null));
                        return 1;
                    });
            automatonNode.then(ClientCommands.literal("several").executes(ctx -> {
                Minecraft.getInstance().execute(() -> Popups.testAutomaton("SEVERAL"));
                return 1;
            }));
            for (com.butcher.detect.AutomatonDrops.Part part : com.butcher.detect.AutomatonDrops.PARTS) {
                automatonNode.then(ClientCommands.literal(part.id().toLowerCase(java.util.Locale.ROOT)).executes(ctx -> {
                    Minecraft.getInstance().execute(() -> Popups.testAutomaton(part.id()));
                    return 1;
                }));
            }
            LiteralArgumentBuilder<FabricClientCommandSource> eyeNode = ClientCommands.literal("eye")
                    .executes(ctx -> {
                        Minecraft.getInstance().execute(() -> Popups.showEye(false, true));
                        return 1;
                    })
                    .then(ClientCommands.literal("awakened").executes(ctx -> {
                        Minecraft.getInstance().execute(() -> Popups.showEye(true, true));
                        return 1;
                    }));
            LiteralArgumentBuilder<FabricClientCommandSource> gardenNode = ClientCommands.literal("garden")
                    .executes(ctx -> options(ctx, "test garden",
                            "fever", "Crop Fever's glow (again to cure it)",
                            "crop", "a Crop Fever drop (uncommon, rare, crazyrare, rngesus)",
                            "gift", "a visitor's gift (or name the item: Copper Dye, Dedication IV ...)"))
                    .then(ClientCommands.literal("fever").executes(ctx -> {
                        Minecraft.getInstance().execute(() -> {
                            if (com.butcher.render.CropFeverOverlay.feverOn()) com.butcher.render.CropFeverOverlay.cure();
                            else com.butcher.render.CropFeverOverlay.start(60);
                        });
                        return 1;
                    }))
                    .then(ClientCommands.literal("gift").executes(ctx -> {
                        Minecraft.getInstance().execute(() -> Popups.testGift(null));
                        return 1;
                    }).then(ClientCommands.argument("item", com.mojang.brigadier.arguments.StringArgumentType.greedyString()).executes(ctx -> {
                        String n = com.mojang.brigadier.arguments.StringArgumentType.getString(ctx, "item");
                        Minecraft.getInstance().execute(() -> Popups.testGift(n));
                        return 1;
                    })));
            LiteralArgumentBuilder<FabricClientCommandSource> cropNode = ClientCommands.literal("crop").executes(ctx -> {
                Minecraft.getInstance().execute(() -> Popups.testCrop(null));
                return 1;
            });
            for (com.butcher.detect.CropFever.Tier tier : com.butcher.detect.CropFever.Tier.values()) {
                cropNode.then(ClientCommands.literal(tier.name().toLowerCase(java.util.Locale.ROOT).replace("_", "")).executes(ctx -> {
                    Minecraft.getInstance().execute(() -> Popups.testCrop(tier));
                    return 1;
                }));
            }
            gardenNode.then(cropNode);

            LiteralArgumentBuilder<FabricClientCommandSource> lavaNode = ClientCommands.literal("lava")
                    .executes(ctx -> options(ctx, "test lava",
                            "bust", "it cools to black (add a creature: jawbus, thunder, ragnarok, scuttler)",
                            "chain", "Chain of the End Times (red, Ragnarok)",
                            "pincer", "Severed Pincer (red, Fiery Scuttler)",
                            "flash", "Flash I (orange, Thunder)",
                            "brimstone", "Brimstone Handle (orange, Ragnarok)",
                            "vial", "Radioactive Vial (yellow, Lord Jawbus)",
                            "shell", "Scuttler Shell (yellow, Fiery Scuttler)",
                            "texts", "Burnt Texts (white, Ragnarok - the End Times)",
                            "carmine", "Carmine Dye (white - Kuudra; add a creature)"));
            for (com.butcher.anim.EruptionTimeline.Drop d : com.butcher.anim.EruptionTimeline.Drop.values()) {
                String word = d == com.butcher.anim.EruptionTimeline.Drop.BURNT_TEXTS ? "texts" : d.name().toLowerCase(java.util.Locale.ROOT);
                com.butcher.anim.EruptionTimeline.Creature own = d.from != null ? d.from
                        : (d == com.butcher.anim.EruptionTimeline.Drop.CARMINE ? com.butcher.anim.EruptionTimeline.Creature.THUNDER
                        : com.butcher.anim.EruptionTimeline.Creature.JAWBUS);
                LiteralArgumentBuilder<FabricClientCommandSource> dropNode = ClientCommands.literal(word).executes(ctx -> {
                    Minecraft.getInstance().execute(() -> openEruption(own, d, true));
                    return 1;
                });
                if (d.from == null) {
                    for (com.butcher.anim.EruptionTimeline.Creature c : com.butcher.anim.EruptionTimeline.Creature.values()) {
                        if (d == com.butcher.anim.EruptionTimeline.Drop.BUST && c == com.butcher.anim.EruptionTimeline.Creature.PLHLEGBLAST) continue;
                        dropNode.then(ClientCommands.literal(c.name().toLowerCase(java.util.Locale.ROOT)).executes(ctx -> {
                            Minecraft.getInstance().execute(() -> openEruption(c, d, true));
                            return 1;
                        }));
                    }
                }
                lavaNode.then(dropNode);
            }
            lavaNode.then(ClientCommands.literal("double").executes(ctx -> {
                Minecraft.getInstance().execute(ButcherClient::tryEruptionDouble);
                return 1;
            }));

            // The developer commands (test, debug) exist only where Dev allows them - for everyone else
            // they are not there at all, not even in tab completion. Players use the menu's "Try it".
            // /butcher test dragon <drop> [dragon]: the Egg. The dragon defaults to one that can give the drop.
            LiteralArgumentBuilder<FabricClientCommandSource> dragonNode = ClientCommands.literal("dragon")
                    .executes(ctx -> options(ctx, "test dragon", "bust", "no rare drop", "claw", "Dragon Claw", "aotd", "Aspect of the Dragons",
                            "horn", "Dragon Horn", "armor", "an armour piece", "epic", "Epic Ender Dragon pet",
                            "legendary", "Legendary Ender Dragon pet", "dye", "Pearlescent Dye"));
            for (com.butcher.anim.EggTimeline.Drop d : com.butcher.anim.EggTimeline.Drop.values()) {
                String word = switch (d) {
                    case DRAGON_CLAW -> "claw";
                    case ASPECT_OF_THE_DRAGONS -> "aotd";
                    case DRAGON_HORN -> "horn";
                    case DRAGON_ARMOR -> "armor";
                    case PET_EPIC -> "epic";
                    case PET_LEGENDARY -> "legendary";
                    case PEARLESCENT_DYE -> "dye";
                    default -> d.name().toLowerCase(java.util.Locale.ROOT);
                };
                com.butcher.anim.EggTimeline.Dragon usual = d == com.butcher.anim.EggTimeline.Drop.ASPECT_OF_THE_DRAGONS
                        ? com.butcher.anim.EggTimeline.Dragon.STRONG : com.butcher.anim.EggTimeline.Dragon.SUPERIOR;
                LiteralArgumentBuilder<FabricClientCommandSource> dropNode = ClientCommands.literal(word).executes(ctx -> {
                    Minecraft.getInstance().execute(() -> openEgg(d, usual, 8, true));
                    return 1;
                });
                for (com.butcher.anim.EggTimeline.Dragon dr : com.butcher.anim.EggTimeline.Dragon.values()) {
                    dropNode.then(ClientCommands.literal(dr.name().toLowerCase(java.util.Locale.ROOT)).executes(ctx -> {
                        Minecraft.getInstance().execute(() -> openEgg(d, dr, 8, true));
                        return 1;
                    }));
                }
                dragonNode.then(dropNode);
            }
            LiteralArgumentBuilder<FabricClientCommandSource> testNode = ClientCommands.literal("test")
                    .requires(src -> Dev.allowed())
                    .executes(ctx -> options(ctx, "test",
                            "scatha", "the cleaver cutscene",
                            "vanguard", "the Thaw",
                            "diana", "the Chopping Block",
                            "shark", "Fin, the Fishing Festival pop-up",
                            "ghost", "Wisp, a Ghost's Sorrow or Plasma",
                            "automaton", "the Automaton's pop-up (or name a part)",
                            "eye", "the Summoning Eye's pop-up (or eye awakened)",
                            "garden", "the Garden: Crop Fever, its drops, a visitor's gift",
                            "slayer", "the slayer bosses",
                            "necron", "Necron's Chest, Floor VII",
                            "lava", "Eruption, lava fishing",
                            "tiki", "the Wiki Tiki's totem (water fishing)",
                            "boa", "the Titanoboa's rifle (water fishing)",
                            "fishing", "the Lucky Clover Core pop-up",
                            "nucleus", "the Vault: plain, win, alloy, jadedye or quickclaw",
                            "ledger", "the Ledger: pop-ups, stamps, the book",
                            "chat", "Butcher's chat lines, badge and text tag side by side"))
                    .then(scathaNode)
                    .then(vanguardNode)
                    .then(dianaNode)
                    .then(sharkNode)
                    .then(ghostNode)
                    .then(automatonNode)
                    .then(eyeNode)
                    .then(gardenNode)
                    .then(slayerNode)
                    .then(slayerTestNode("necron", "test necron", com.butcher.anim.SlayerTimeline.Boss.NECRON))
                    .then(lavaNode)
                    .then(waterNode("tiki"))
                    .then(waterNode("boa"))
                    .then(dragonNode)
                    .then(tryNode("fishing", "test fishing", "fishing_pops", fishing.toArray(new String[0])))
                    .then(ClientCommands.literal("nucleus")
                            .executes(ctx -> {
                                openNucleus(com.butcher.anim.NucleusTimeline.Tier.PLAIN, true);
                                return 1;
                            })
                            .then(ClientCommands.literal("plain").executes(ctx -> {
                                openNucleus(com.butcher.anim.NucleusTimeline.Tier.PLAIN, true);
                                return 1;
                            }))
                            .then(ClientCommands.literal("win").executes(ctx -> {
                                openNucleus(com.butcher.anim.NucleusTimeline.Tier.WIN, true);
                                return 1;
                            }))
                            .then(ClientCommands.literal("alloy").executes(ctx -> {
                                openNucleus(com.butcher.anim.NucleusTimeline.Tier.ALLOY, true);
                                return 1;
                            }))
                            .then(ClientCommands.literal("jadedye").executes(ctx -> {
                                openNucleus(com.butcher.anim.NucleusTimeline.Tier.JADE, true);
                                return 1;
                            }))
                            .then(ClientCommands.literal("quickclaw").executes(ctx -> {
                                openNucleus(com.butcher.anim.NucleusTimeline.Tier.CLAW, true);
                                return 1;
                            })))
                    .then(ledgerTestNode())
                    .then(ClientCommands.literal("chat").executes(ctx -> chatSamples(ctx.getSource())));

            dispatcher.register(ClientCommands.literal("butcher")
                    .executes(ctx -> {
                        // Deferred to next tick: vanilla closes the chat
                        // screen (setScreen(null)) as part of the same
                        // "send chat message" call that runs this command,
                        // right after it - opening our menu here inline
                        // would just get immediately stomped back to null
                        // by that. Queuing it with execute() lets our
                        // setScreen happen after that closes, so the menu
                        // actually stays open.
                        Minecraft client = Minecraft.getInstance();
                        client.execute(() -> client.gui.setScreen(new ButcherMenuScreen()));
                        return 1;
                    })
                    .then(testNode)
                    .then(ClientCommands.literal("feedback").executes(ctx -> {
                        Feedback.tell(writeReport());
                        return 1;
                    }))
                    .then(ClientCommands.literal("help").executes(ctx -> {
                        String[][] lines = {
                                {"", "opens the settings"},
                                {" feedback", "report a bug or suggest something"},
                                {" stop", "ends whatever is playing and gives your screen back"},
                                {" undo", "takes a drop that wasn't yours out of your stats"},
                                {" report", "copies a bug report and links the bug form"},
                                {" log", "the last detection decisions, and why"},
                                {" ledger recheck", "stamps anything your stats prove that the Ledger is missing"},
                                {" reload", "re-reads the settings and redraws the art"},
                                {" skins", "the Scatha's captured skin"},
                                {" records", "how many drop records are saved"},
                        };
                        ctx.getSource().sendFeedback(tagged("§7Commands:"));
                        for (String[] l : lines) {
                            ctx.getSource().sendFeedback(net.minecraft.network.chat.Component.literal(
                                    "  §f/butcher" + l[0] + " §8- §7" + l[1]));
                        }
                        ctx.getSource().sendFeedback(net.minecraft.network.chat.Component.literal(
                                "  §7Hold §f" + skipKeyName() + " §7to skip a cutscene."));
                        return 1;
                    }))
                    // Neither a kill nor a drop can be summoned on demand, so when
                    // the cutscene shows the wrong thing this narration is the only
                    // record of why. Printed to chat rather than only the log file so
                    // it can be read the moment it goes wrong, without alt-tabbing.
                    .then(ClientCommands.literal("records").executes(ctx -> {
                        int[] n = com.butcher.detect.DropRecorder.counts();
                        ctx.getSource().sendFeedback(tagged("§6§7" + n[0]
                                + " record(s) in §f" + com.butcher.detect.DropRecorder.file()
                                + (config.recordDrops ? "" : " §8(recording is off - General tab, Drop records)")));
                        return 1;
                    }))
                    .then(ClientCommands.literal("log").executes(ctx -> {
                        java.util.List<String> lines = decisions.last(com.butcher.detect.DecisionLog.SHOWN);
                        if (lines.isEmpty()) {
                            ctx.getSource().sendFeedback(tagged(
                                    "§7nothing decided yet - nothing has been seen to die or drop since the game started."));
                        } else {
                            ctx.getSource().sendFeedback(tagged(
                                    "§6last " + lines.size() + " decision(s), oldest first:"));
                            for (String line : lines) {
                                ctx.getSource().sendFeedback(Component.literal("  " + line));
                            }
                        }
                        for (String line : com.butcher.skymaxx.SkyMaxx.dropLog()) ctx.getSource().sendFeedback(Component.literal(line));
                        ctx.getSource().sendFeedback(Component.literal("§7  Switched off after errors: §f"
                                + Safety.offReport() + "§7. Hooks: " + Safety.hookReport()
                                + (Safety.onHypixel() ? "" : ". §eNot on Hypixel - nothing is detected here.")));
                        return 1;
                    }))
                    // A drop counted that was not the player's (someone else's Carmine Dye before 0.3.18): taken back
                    // out, with the stamps only it had earned.
                    .then(undoNode())
                    // Everything a bug report needs, in one file the player can send.
                    // Saves the report, copies it, and links the GitHub bug form to paste it into (Feedback).
                    .then(ClientCommands.literal("report").executes(ctx -> {
                        Feedback.tell(writeReport());
                        return 1;
                    }))
                    // Everything off the screen at once, for anyone: a cutscene or a hide that will not go is never
                    // something to wait out.
                    .then(ClientCommands.literal("stop").executes(ctx -> {
                        stopAll(true);
                        decisions.note("§7/butcher stop - everything stopped");
                        ctx.getSource().sendFeedback(tagged(
                                "§6§7Stopped. Any held chat is back, and the pre-kill hide is off for 15 s."));
                        return 1;
                    }))
                    // The Ledger checks itself against the stats again: anything the stats prove and the book lacks is
                    // stamped, quietly. It never takes a stamp away.
                    .then(ClientCommands.literal("ledger")
                            .executes(ctx -> options(ctx, "ledger",
                                    "recheck", "stamps anything your stats prove that the Ledger is missing"))
                            .then(ClientCommands.literal("recheck").executes(ctx -> {
                        int n = ButcherStats.get().recheck();
                        ctx.getSource().sendFeedback(tagged("§6§7The Ledger was checked against "
                                + "your stats: " + (n == 0 ? "nothing was missing." : n + " stamp" + (n == 1 ? "" : "s")
                                + " or grade" + (n == 1 ? "" : "s") + " added.")));
                        return 1;
                    })))
                    // What the mod knows about the worm's real texture, and a way to make
                    // it forget - useful if it ever latches onto the wrong nearby head.
                    .then(ClientCommands.literal("skins")
                            .executes(ctx -> {
                                ctx.getSource().sendFeedback(tagged("§6" + ScathaSkins.status()));
                                ctx.getSource().sendFeedback(Component.literal(
                                        "§7Drop head.png / body.png in §f" + ScathaSkins.overrideDir() + "§7 to supply them yourself."));
                                return 1;
                            })
                            .then(ClientCommands.literal("forget").executes(ctx -> {
                                ScathaSkins.forget();
                                ctx.getSource().sendFeedback(tagged(
                                        "§6forgot the captured Scatha textures; they will be re-learned from the next worm."));
                                return 1;
                            })))
                    .then(ClientCommands.literal("debug")
                            .requires(src -> Dev.allowed())
                            .then(ClientCommands.literal("solid").executes(ctx -> {
                                com.butcher.render.MeshRenderer.debugSolid =
                                        !com.butcher.render.MeshRenderer.debugSolid;
                                ctx.getSource().sendFeedback(tagged(
                                        "§6§7flat-colour faces: §f"
                                                + (com.butcher.render.MeshRenderer.debugSolid
                                                ? "ON §8- run a cutscene; if the blade fills in, the blit is at fault"
                                                : "OFF")));
                                return 1;
                            }))
                            .executes(ctx -> {
                        for (String line : cleaverDiagnostic()) {
                            ctx.getSource().sendFeedback(Component.literal(line));
                        }
                        return 1;
                    }))
                    .then(ClientCommands.literal("reload").executes(ctx -> {
                        config = PatternConfig.loadOrCreate();
                        // Redraw the generated art too, so tweaking ScathaArt can be seen
                        // without restarting the game, and drop the cached meshes so a
                        // model newly dropped into config/butcher/models is picked up.
                        TextureBank.invalidate();
                        com.butcher.render.ArtOverrides.reload();
                        com.butcher.render.model.ScathaModels.reload();
                        com.butcher.render.scene.CutsceneScene.reload();
                        ctx.getSource().sendFeedback(tagged("§6§7settings reloaded from §fconfig/butcher.json"));
                        return 1;
                    })));
        });
    }

    /**
     * Everything the cleaver needs in order to appear, checked one item at a time.
     *
     * The blade renders correctly in an offline harness at the game's own camera
     * settings, and every input to it - mesh, texture, UV rects, depth sort, anchor
     * arithmetic, draw order - has been verified away from the game. It still does not
     * appear in a real cutscene, so one of these values must differ at runtime from what
     * it is on a workstation, and this prints all of them rather than guessing which.
     *
     * Deliberately reports the actual screen size too: every size in the cutscene is
     * derived from the GUI-scaled width, so a surprising value there would explain a
     * blade that is technically on screen and a few pixels tall.
     */
    private static java.util.List<String> cleaverDiagnostic() {
        java.util.List<String> out = new java.util.ArrayList<>();
        out.add("§6[Butcher] cleaver check");
        out.add("§7last real draw: §f" + ScopeMinigameScreen.lastCleaverReport);
        try {
            Minecraft mc = Minecraft.getInstance();
            int sw = mc.getWindow().getGuiScaledWidth();
            int sh = mc.getWindow().getGuiScaledHeight();
            // getGuiScale() is an int on 26.2 - a %f here is an IllegalFormatConversion.
            out.add("§7screen §f" + sw + "x" + sh + " §7gui px (scale "
                    + mc.getWindow().getGuiScale() + ")");

            var mesh = com.butcher.render.scene.CutsceneScene.cleaverMesh();
            out.add(mesh == null
                    ? "§cmesh: NULL"
                    : String.format(java.util.Locale.ROOT,
                            "§7mesh: §f%d quads, %.1f x %.1f x %.1f units",
                            mesh.quads().size(), mesh.width(), mesh.height(), mesh.depth()));

            Identifier tex = TextureBank.id(PropArt.TEX_CLEAVER);
            out.add(tex == null
                    ? "§ctexture: NULL - nothing will draw at all"
                    : "§7texture: §f" + tex + " " + TextureBank.width(PropArt.TEX_CLEAVER)
                            + "x" + TextureBank.height(PropArt.TEX_CLEAVER));

            // The same numbers ScopeMinigameScreen works out for itself.
            float pitch = com.butcher.render.model.ScathaModels.segmentPitch();
            float halfLen = com.butcher.render.scene.CutsceneScene.wormHalfLength(6);
            float sceneScale = sw * 0.52f / Math.max(1f, halfLen * 2f);
            float size = sceneScale * com.butcher.render.scene.CutsceneScene.CLEAVER_SCALE;
            out.add(String.format(java.util.Locale.ROOT,
                    "§7pitch §f%.2f §7halfLen §f%.2f §7sceneScale §f%.2f §7cleaver size §f%.2f px/unit",
                    pitch, halfLen, sceneScale, size));

            if (mesh != null) {
                var pool = new com.butcher.render.model.ModelProjection.FacePool();
                var faces = new java.util.ArrayList<com.butcher.render.model.ModelProjection.Face>();
                var cam = com.butcher.render.model.ModelProjection.Camera
                        .of(0f, 17f, size).roll(-40f);
                com.butcher.render.model.ModelProjection.project(
                        mesh, cam, 0f, 0f, 0f, 0f, false, true, faces, pool);
                float w = 0, h = 0;
                for (var f : faces) {
                    w = Math.max(w, Math.abs(f.ux) + Math.abs(f.vx));
                    h = Math.max(h, Math.abs(f.uy) + Math.abs(f.vy));
                }
                out.add(String.format(java.util.Locale.ROOT,
                        "§7projected: §f%d faces, widest quad %.1f x %.1f px", faces.size(), w, h));
                if (faces.isEmpty()) out.add("§cno faces survive projection");
                else if (h < 2f || w < 2f) out.add("§cquads are collapsing to a line");
                else out.add("§athe geometry is fine at this size");
            }
        } catch (Throwable t) {
            out.add("§cdiagnostic failed: " + t);
        }
        return out;
    }

    /**
     * A drop drawn from the real table, for {@code /butcher test scatha random}.
     *
     * Weighted the way Hypixel's actually is, near enough: the pet is a common one, the only
     * rarity that drops since SkyBlock 0.28 (0.75%), and everything else is the common case.
     * Testing against a uniform pick would mean seeing a pet every other run, which tells you
     * nothing about how the cutscene reads when it is doing what it does 99% of the time.
     *
     * Scaled up so a pet is worth waiting for but not unreachable - roughly one run in
     * forty rather than one in two thousand.
     */
    private static DropResult randomDrop() {
        int roll = (int) (Math.random() * 1000);
        if (roll < 25) return DropResult.pet("common");
        if (roll < 300) return DropResult.blocked();
        return DropResult.gemstone();
    }

    /** A source's busts setting: 0 the whole cutscene, 1 short, 2 none. */
    public static int bustStyle(String source) {
        if (config == null) return 0;
        return switch (source) {
            case "diana" -> config.dianaBusts;
            case "blaze" -> config.blazeBusts;
            case "seraph" -> config.seraphBusts;
            case "lava" -> config.lavaBusts;
            case "dragon" -> config.dragonBusts;
            case "revenant" -> config.revBusts;
            case "tarantula" -> config.taraBusts;
            case "sven" -> config.svenBusts;
            case "nucleus" -> config.nucleusPlain;
            default -> 0;
        };
    }

    /** "Busts: none": a kill opens nothing, and only its win (its drop line) plays. */
    private static boolean bustsOff(String source, String what) {
        if (bustStyle(source) != 2) return false;
        decisions.note("§8" + what + " - busts are off; it plays only if its drop is a win");
        // "The animation doesn't work any more" was this setting (the user, 2026-10-23): said in chat, once a session.
        if (bustsTold.add(source) && Minecraft.getInstance().player != null) {
            String name = switch (source) {
                case "diana" -> "Diana";
                case "blaze" -> "Inferno Demonlord";
                case "seraph" -> "Voidgloom Seraph";
                case "lava" -> "Lava fishing";
                case "sven" -> "Sven Packmaster";
                default -> source;
            };
            Minecraft.getInstance().player.sendSystemMessage(tagged("§7That kill had no cutscene: " + name
                    + "'s Busts is set to §fNone§7, so only wins play. Change it in §f/butcher§7 > Animations."));
        }
        return true;
    }

    /** The sources whose "busts are off" has been said in chat this session. */
    private static final java.util.Set<String> bustsTold = new java.util.HashSet<>();

    /**
     * "Only play drops worth at least" (the menu): a win whose known price is under it plays as a bust. A price not
     * fetched yet lets the win play - a missing price never costs anyone a reveal.
     */
    public static boolean underFloor(String priceId) {
        if (config == null || config.minWorth <= 0 || priceId == null) return false;
        long floor = PatternConfig.MIN_WORTH[Math.min(config.minWorth, PatternConfig.MIN_WORTH.length - 1)];
        Double sell = com.butcher.market.Bazaar.sell(priceId);
        Long bin = com.butcher.market.LivePrice.cached(priceId);
        double worth = sell != null && sell > 0 ? sell : (bin != null && bin > 0 ? bin : -1);
        if (worth < 0 || worth >= floor) return false;
        decisions.note("§8" + priceId + " is worth " + String.format("%,d", Math.round(worth)) + ", under your floor - played as a bust");
        return true;
    }

    /** Asks for every animated drop's price, so the floor can judge a win the moment it lands. */
    private static long floorPricesAt;

    private static void floorPrices() {
        if (config == null || config.minWorth <= 0 || !config.livePrices) return;
        long now = System.currentTimeMillis();
        if (now - floorPricesAt < 10 * 60_000) return;
        floorPricesAt = now;
        com.butcher.market.Bazaar.request();
        for (var d : com.butcher.anim.HellionTimeline.Drop.values()) if (d.id != null) com.butcher.market.LivePrice.request(d.id);
        for (var d : com.butcher.anim.SeraphTimeline.Drop.values()) if (d.priceId != null) com.butcher.market.LivePrice.request(d.priceId);
        for (var d : com.butcher.anim.EruptionTimeline.Drop.values()) if (d.id != null) com.butcher.market.LivePrice.request(d.id);
        for (var v : com.butcher.anim.ChopTimeline.Verdict.values()) {
            String id = com.butcher.render.DianaItems.id(v);
            if (id != null) com.butcher.market.LivePrice.request(id);
        }
    }

    /**
     * /butcher report: one text file with what a bug report needs - the version, the game and loader, the mods, the
     * settings, what is switched off after errors, and the last few hundred decisions. Nothing leaves the computer;
     * the player sends the file if they choose to.
     */
    static java.nio.file.Path writeReport() {
        try {
            FabricLoader fl = FabricLoader.getInstance();
            java.nio.file.Path dir = fl.getConfigDir().resolve("butcher").resolve("reports");
            Files.createDirectories(dir);
            java.time.LocalDateTime now = java.time.LocalDateTime.now().withNano(0);
            java.nio.file.Path file = dir.resolve("report-" + now.format(
                    java.time.format.DateTimeFormatter.ofPattern("yyyy-MM-dd_HH-mm-ss")) + ".txt");
            StringBuilder out = new StringBuilder();
            out.append("Butcher report, ").append(now).append('\n');
            out.append("Butcher ").append(modVersion(fl, MOD_ID)).append(" | Minecraft ").append(modVersion(fl, "minecraft"))
                    .append(" | Fabric Loader ").append(modVersion(fl, "fabricloader"))
                    .append(" | Java ").append(System.getProperty("java.version")).append('\n');
            out.append("On Hypixel: ").append(Safety.onHypixel())
                    .append(" | Island: ").append(com.butcher.detect.Location.describe()).append('\n');
            out.append("Switched off after errors: ").append(com.butcher.detect.DecisionLog.strip(Safety.offReport()))
                    .append(" | Hooks: ").append(com.butcher.detect.DecisionLog.strip(Safety.hookReport())).append("\n\n");
            out.append("Settings (config/butcher.json):\n");
            java.nio.file.Path cfg = fl.getConfigDir().resolve("butcher.json");
            out.append(Files.exists(cfg) ? Files.readString(cfg) : "(no file)").append("\n\n");
            java.util.List<net.fabricmc.loader.api.ModContainer> mods = new java.util.ArrayList<>(fl.getAllMods());
            mods.sort(java.util.Comparator.comparing(m -> m.getMetadata().getId()));
            out.append("Mods:\n");
            for (net.fabricmc.loader.api.ModContainer m : mods) {
                String id = m.getMetadata().getId();
                // The loader lists every Fabric API module and library too; the mods are what matter.
                if (id.startsWith("fabric-") && !id.equals("fabric-api")) continue;
                if (m.getContainingMod().isPresent()) continue;
                out.append("  ").append(id).append(' ').append(m.getMetadata().getVersion().getFriendlyString()).append('\n');
            }
            out.append("\nLast decisions, oldest first:\n");
            for (String line : decisions.recent()) out.append("  ").append(com.butcher.detect.DecisionLog.strip(line)).append('\n');
            Files.writeString(file, out.toString());
            decisions.note("\u00a77/butcher report - saved " + file.getFileName());
            return file;
        } catch (Exception e) {
            LOGGER.warn("[Butcher] could not write the report", e);
            return null;
        }
    }

    private static String modVersion(FabricLoader fl, String id) {
        return fl.getModContainer(id).map(m -> m.getMetadata().getVersion().getFriendlyString()).orElse("?");
    }

    /** "/butcher undo" lists the last drops it can take back; "/butcher undo <n>" takes that one out of the stats. */
    private static LiteralArgumentBuilder<FabricClientCommandSource> undoNode() {
        LiteralArgumentBuilder<FabricClientCommandSource> node = ClientCommands.literal("undo").executes(ctx -> {
            java.util.List<com.butcher.ledger.LedgerData.Drop> list = ButcherStats.get().undoable();
            if (list.isEmpty()) {
                ctx.getSource().sendFeedback(tagged("§7No recent drop to take back."));
                return 1;
            }
            ctx.getSource().sendFeedback(tagged("§7A drop that was not yours? §f/butcher undo <n> §7takes it out of your stats:"));
            java.time.format.DateTimeFormatter when = java.time.format.DateTimeFormatter.ofPattern("d MMM HH:mm");
            for (int i = 0; i < list.size(); i++) {
                com.butcher.ledger.LedgerData.Drop d = list.get(i);
                String at = java.time.Instant.ofEpochMilli(d.at).atZone(java.time.ZoneId.systemDefault()).format(when);
                ctx.getSource().sendFeedback(Component.literal("  §6" + (i + 1) + ". §f" + d.title + " §8(" + d.source + ", " + at + ")"));
            }
            return 1;
        });
        for (int n = 1; n <= 5; n++) {
            final int index = n - 1;
            node.then(ClientCommands.literal(String.valueOf(n)).executes(ctx -> {
                java.util.List<com.butcher.ledger.LedgerData.Drop> list = ButcherStats.get().undoable();
                if (index >= list.size()) {
                    ctx.getSource().sendFeedback(tagged("§7There is no drop " + (index + 1) + " - see §f/butcher undo§7."));
                    return 1;
                }
                com.butcher.ledger.LedgerData.Drop d = list.get(index);
                java.util.List<String> lowered = ButcherStats.get().undo(d);
                decisions.note("§7/butcher undo - took back " + d.title + " (" + d.source + ")");
                ctx.getSource().sendFeedback(tagged("§7Took back §f" + d.title + "§7."
                        + (lowered.isEmpty() ? "" : " Stamps taken out or lowered: §f" + String.join(", ", lowered) + "§7.")));
                return 1;
            }));
        }
        return node;
    }

    /**
     * "Screenshot big drops" (config autoScreenshot): a cutscene whose showcase is up - the drop, its name and price
     * all on screen - asks for one, and it is taken on the next client tick, between frames, where vanilla's own F2
     * takes it: the frame just drawn, cutscene and all. Saved in the Screenshots folder with the drop in its name.
     */
    public static void showcaseShot(String drop) {
        if (config == null || !config.autoScreenshot || drop == null) return;
        pendingShot = drop;
    }

    private static volatile String pendingShot;

    private static void takePendingShot(Minecraft client) {
        String drop = pendingShot;
        if (drop == null) return;
        pendingShot = null;
        try {
            String name = "butcher_" + drop.replaceAll("[^A-Za-z0-9]+", "_") + "_"
                    + java.time.LocalDateTime.now().format(java.time.format.DateTimeFormatter.ofPattern("yyyy-MM-dd_HH.mm.ss")) + ".png";
            net.minecraft.client.Screenshot.grab(client.gameDirectory, name, client.gameRenderer.mainRenderTarget(), 1,
                    msg -> client.execute(() -> {
                        if (client.player != null) client.player.sendSystemMessage(tagged("§7" + drop + ": ").append(msg));
                    }));
            decisions.note("§7Screenshot of " + drop + " taken (" + name + ")");
        } catch (RuntimeException e) {
            LOGGER.warn("[Butcher] could not take the screenshot", e);
        }
    }

    /** The first time on Hypixel with the mod: one line on where the settings are and how to skip. */
    /** Said once a session: the standalone SkyMaxx is installed, so Butcher's own copy of it stays off. */
    private static boolean toldAboutSkyMaxx;

    private static void welcomeOnce(Minecraft client) {
        if (!toldAboutSkyMaxx && client.player != null && com.butcher.skymaxx.SkyMaxx.standaloneInstalled()) {
            toldAboutSkyMaxx = true;
            client.player.sendSystemMessage(tagged("§7SkyMaxx is installed too. Butcher has it built in now, so its Wiki "
                    + "Tiki and Titanoboa stay off in Butcher until you remove the SkyMaxx jar."));
        }
        if (config == null || config.welcomed || client.player == null) return;
        config.welcomed = true;
        config.save();
        client.player.sendSystemMessage(tagged("§7Butcher is on. §f/butcher§7 opens the settings; hold §f"
                + skipKeyName() + "§7 to skip a cutscene."));
    }

    /** The skip key as the player has it bound (Backspace unless changed). */
    static String skipKeyName() {
        return skipKey == null ? "Backspace" : skipKey.getTranslatedKeyMessage().getString();
    }

    /** Whether the player may be on {@code name} (detect/Location: an island it cannot read counts as any). */
    private static boolean island(String name) {
        return com.butcher.detect.Location.maybeIn(name);
    }

    /** The player's own name, or null without one. */
    static String selfName() {
        net.minecraft.client.player.LocalPlayer p = Minecraft.getInstance().player;
        return p == null ? null : p.getGameProfile().name();
    }

    /** The badge glyph: one character of the mod's own bitmap font, {@code assets/butcher/font/chat_icon.json}. */
    public static final String CHAT_GLYPH = "\uE000";
    private static final net.minecraft.network.chat.FontDescription CHAT_ICON_FONT =
            new net.minecraft.network.chat.FontDescription.Resource(net.minecraft.resources.Identifier.fromNamespaceAndPath(MOD_ID, "chat_icon"));

    /** A chat line of ours, tagged in the player's Chat style: 0 the "[Butcher]" text, 1 the badge glyph. */
    public static net.minecraft.network.chat.MutableComponent tagged(String rest) {
        return tagged(rest, config == null ? 1 : config.chatStyle);
    }

    public static net.minecraft.network.chat.MutableComponent tagged(String rest, int style) {
        if (style == 1) {
            // Siblings, not children: text appended to the glyph inherits its font, and the badge font has no
            // letters - every character after it came out as a box (the user's screenshot).
            // In gold brackets, as the "[Butcher]" tag was (the user).
            return Component.empty()
                    .append(Component.literal("§6["))
                    .append(Component.literal(CHAT_GLYPH).withStyle(st -> st.withFont(CHAT_ICON_FONT)))
                    .append(Component.literal("§6] " + rest));
        }
        return Component.literal("§6[Butcher] " + rest);
    }

    /** "/butcher test chat": a few of the mod's real lines in both styles, to see how the badge sits in chat. */
    private static int chatSamples(FabricClientCommandSource src) {
        String[] lines = {
                "§fChimera I §7from a Minos Inquisitor §8· §6§l28.8M §8· §7your 1st",
                "§7Inferno Demonlord IV: bust §8· §7dry for 7",
                "§7Vanguard corpse §8(4 rolls)§7:\n  §6Shattered Locket\n  §fSkeleton Key",
                "§7Stopped. Any held chat is back, and the pre-kill hide is off for 15 s.",
                "§7A long line, to see how a wrapped line lines up under the badge: Shimmering Wool from King Minos, 38,000,000 coins, your 2nd, 1 in ~500 kills"};
        src.sendFeedback(Component.literal("§8--- §7Badge §8---"));
        for (String l : lines) src.sendFeedback(tagged(l, 1));
        src.sendFeedback(Component.literal("§8--- §7Text tag §8---"));
        for (String l : lines) src.sendFeedback(tagged(l, 0));
        src.sendFeedback(Component.literal("§8Switch with Chat style under General > Effects."));
        return 1;
    }

    /** "Chat summary": one line in chat when a cutscene ends (held with the rest of chat until it is gone). */
    public static void summary(String line) {
        if (config != null && !config.chatSummary) return;
        Minecraft mc = Minecraft.getInstance();
        if (mc.player == null) return;
        mc.player.sendSystemMessage(tagged("§6§f" + line));
    }

    /** The menu's "Try it": plays an outcome as /butcher test does (never counted), over whatever was playing. */
    /**
     * {@code /butcher test tiki|boa <outcome>}, and {@code ... double <first> <second> [seconds]}: two at once, the
     * second killed that many seconds after the first (SkyMaxx's own previews).
     */
    private static LiteralArgumentBuilder<FabricClientCommandSource> waterNode(String kind) {
        boolean tiki = kind.equals("tiki");
        java.util.List<String> tries = tiki ? com.butcher.skymaxx.SkyMaxx.TIKI_TRIES : com.butcher.skymaxx.SkyMaxx.BOA_TRIES;
        LiteralArgumentBuilder<FabricClientCommandSource> node = ClientCommands.literal(kind);
        for (String t : tries) {
            if (t.equals("DOUBLE")) continue;
            node.then(ClientCommands.literal(t.toLowerCase(java.util.Locale.ROOT)).executes(ctx -> {
                boolean ok = tiki ? com.butcher.skymaxx.SkyMaxx.tryTiki(t) : com.butcher.skymaxx.SkyMaxx.tryBoa(t);
                if (!ok) Safety.say("A Wiki Tiki or Titanoboa reveal is already on screen.");
                return 1;
            }));
        }
        LiteralArgumentBuilder<FabricClientCommandSource> pair = ClientCommands.literal("double");
        for (String a : tries) {
            if (a.equals("DOUBLE") || a.equals("RANDOM") || a.equals("SCARE")) continue;
            LiteralArgumentBuilder<FabricClientCommandSource> first = ClientCommands.literal(a.toLowerCase(java.util.Locale.ROOT));
            for (String b : tries) {
                if (b.equals("DOUBLE") || b.equals("RANDOM") || b.equals("SCARE")) continue;
                com.mojang.brigadier.Command<FabricClientCommandSource> run = ctx -> {
                    float secs = 0f;
                    try {
                        secs = com.mojang.brigadier.arguments.FloatArgumentType.getFloat(ctx, "seconds");
                    } catch (IllegalArgumentException none) {
                        // No delay given: both at once.
                    }
                    boolean ok = tiki
                            ? com.butcher.skymaxx.SkyMaxx.testTikiPair(com.butcher.skymaxx.anim.Prize.valueOf(a), com.butcher.skymaxx.anim.Prize.valueOf(b), secs)
                            : com.butcher.skymaxx.SkyMaxx.testBoaPair(com.butcher.skymaxx.boa.BoaPrize.valueOf(a), com.butcher.skymaxx.boa.BoaPrize.valueOf(b), secs);
                    if (!ok) Safety.say("A Wiki Tiki or Titanoboa reveal is already on screen.");
                    return 1;
                };
                first.then(ClientCommands.literal(b.toLowerCase(java.util.Locale.ROOT)).executes(run)
                        .then(ClientCommands.argument("seconds", com.mojang.brigadier.arguments.FloatArgumentType.floatArg(0f, 20f))
                                .executes(run)));
            }
            pair.then(first);
        }
        return node.then(pair);
    }

    public static void playTest(String group, String name) {
        // The Scatha and the Thaw cannot be cut into: the try waits until they are over.
        if ((currentScope != null && currentScope.isActive()) || thawActive()) {
            waitForTurn(() -> playTest(group, name), true, "Try it");
            return;
        }
        com.butcher.gui.Cutscene c = currentCutscene();
        if (c != null) c.interrupt();
        clearFinished();
        // "Try it" shows what the player will get, so it follows the bust setting (the user, 2026-10-16): short busts
        // play short, and with busts off a bust plays nothing - said in chat, so the button does not look broken.
        // /butcher test still plays everything in full.
        if (bustStyle(group) == 2 && !testWins(group, name)) {
            Safety.say("Busts are set to §fNone§r for this animation, so a bust plays nothing. Change it under Busts.");
            return;
        }
        tryingIt = true;
        try {
            playTry(group, name);
        } finally {
            tryingIt = false;
        }
    }

    /** True while "Try it" is opening a screen: that screen follows the bust setting (ShortBust), as a real run does. */
    public static boolean tryingIt;

    /** A Diana "Try it" row that names a creature, not a drop: its animation, ending in a bust. */
    public static final String DIANA_MOB = "MOB:";

    /** Whether the drop a Try it row names is a win. */
    private static boolean testWins(String group, String name) {
        try {
            return switch (group) {
                case "diana" -> !name.startsWith(DIANA_MOB) && com.butcher.anim.ChopTimeline.Verdict.valueOf(name).win();
                case "blaze" -> com.butcher.anim.HellionTimeline.Drop.valueOf(name).win();
                case "seraph" -> com.butcher.anim.SeraphTimeline.Drop.valueOf(name).win();
                case "lava" -> name.equals("DOUBLE") || com.butcher.anim.EruptionTimeline.Drop.valueOf(name).win();
                case "revenant", "tarantula", "sven", "dungeon" -> com.butcher.anim.SlayerTimeline.Drop.valueOf(name).win();
                case "nucleus" -> !name.equals("PLAIN");
                case "dragon" -> com.butcher.anim.EggTimeline.Drop.valueOf(name).win();
                default -> true;
            };
        } catch (IllegalArgumentException e) {
            return true;
        }
    }

    private static void playTry(String group, String name) {
        switch (group) {
            case "diana" -> {
                // "MOB:HARPY": that creature's own animation, with no drop.
                if (name.startsWith(DIANA_MOB)) {
                    openChop(com.butcher.anim.ChopTimeline.Verdict.BUST,
                            com.butcher.anim.ChopTimeline.Creature.valueOf(name.substring(DIANA_MOB.length())), true);
                } else {
                    openChop(com.butcher.anim.ChopTimeline.Verdict.valueOf(name), null, true);
                }
            }
            case "blaze" -> openHellion(com.butcher.anim.HellionTimeline.Drop.valueOf(name), true);
            case "seraph" -> {
                // Under maintenance: only the developers may see it, from the menu or the commands.
                if (!Maintenance.SERAPH || Dev.allowed()) openSeraph(com.butcher.anim.SeraphTimeline.Drop.valueOf(name), true);
            }
            case "lava" -> {
                if (name.equals("DOUBLE")) {
                    tryEruptionDouble();
                    return;
                }
                com.butcher.anim.EruptionTimeline.Drop d = com.butcher.anim.EruptionTimeline.Drop.valueOf(name);
                com.butcher.anim.EruptionTimeline.Creature who = com.butcher.anim.EruptionTimeline.Creature.JAWBUS;
                for (var k : com.butcher.anim.EruptionTimeline.Creature.values()) {
                    if (k != com.butcher.anim.EruptionTimeline.Creature.PLHLEGBLAST && d.from(k)) {
                        who = k;
                        break;
                    }
                }
                openEruption(who, d, true);
            }
            case "scatha" -> triggerTest(switch (name) {
                case "PET_COMMON" -> DropResult.pet("common");
                case "DWARVEN_OS" -> DropResult.blocked();
                case "RANDOM" -> randomDrop();
                default -> DropResult.gemstone();
            });
            case "vanguard" -> injectTest(switch (name) {
                case "RANDOM" -> randomCorpse();
                case "UNCOMMON" -> endingCorpse(VanguardLoot.Tier.UNCOMMON, null);
                case "LEGENDARY" -> endingCorpse(VanguardLoot.Tier.LEGENDARY, null);
                case "LOCKET" -> endingCorpse(VanguardLoot.Tier.LEGENDARY, "Shattered Locket");
                case "DYE" -> endingCorpse(VanguardLoot.Tier.SPECIAL, null);
                case "DOUBLE" -> doubleCorpse(new String[]{"Shattered Locket", "Shattered Locket"}, new int[]{1, 1});
                case "LOCKET_DYE" -> doubleCorpse(new String[]{"Shattered Locket", "Frostbitten Dye"}, new int[]{1, 1});
                default -> endingCorpse(VanguardLoot.Tier.COMMON, null);
            });
            case "ghost" -> com.butcher.render.GhostPopup.show(com.butcher.detect.GhostDrops.Drop.valueOf(name));
            case "nucleus" -> openNucleus(com.butcher.anim.NucleusTimeline.Tier.valueOf(name), true);
            case "revenant" -> openSlayer(com.butcher.anim.SlayerTimeline.Boss.REVENANT, com.butcher.anim.SlayerTimeline.Drop.valueOf(name), true);
            case "tarantula" -> openSlayer(com.butcher.anim.SlayerTimeline.Boss.TARANTULA, com.butcher.anim.SlayerTimeline.Drop.valueOf(name), true);
            case "sven" -> openSlayer(com.butcher.anim.SlayerTimeline.Boss.SVEN, com.butcher.anim.SlayerTimeline.Drop.valueOf(name), true);
            case "dungeon" -> {
                // Try it: the Dark Claymore is Master Mode's only, so its chest is Master Mode's; the rest are shown on Floor VII.
                com.butcher.anim.SlayerTimeline.Drop d = com.butcher.anim.SlayerTimeline.Drop.valueOf(name);
                com.butcher.render.NecronScene.master = d == com.butcher.anim.SlayerTimeline.Drop.DARK_CLAYMORE;
                openSlayer(com.butcher.anim.SlayerTimeline.Boss.NECRON, d, true);
            }
            case "automaton" -> Popups.testAutomaton(name);
            case "tiki" -> {
                if (!com.butcher.skymaxx.SkyMaxx.tryTiki(name)) Safety.say("A Wiki Tiki or Titanoboa reveal is already on screen.");
            }
            case "boa" -> {
                if (!com.butcher.skymaxx.SkyMaxx.tryBoa(name)) Safety.say("A Wiki Tiki or Titanoboa reveal is already on screen.");
            }
            case "dragon" -> {
                // A dragon that can give the drop: the sword never comes from a Superior.
                com.butcher.anim.EggTimeline.Drop d = com.butcher.anim.EggTimeline.Drop.valueOf(name);
                openEgg(d, d == com.butcher.anim.EggTimeline.Drop.ASPECT_OF_THE_DRAGONS
                        ? com.butcher.anim.EggTimeline.Dragon.STRONG : com.butcher.anim.EggTimeline.Dragon.SUPERIOR, 8, true);
            }
            case "eye" -> Popups.showEye(name.equals("AWAKENED"), true);
            case "fishing_pops" -> Popups.showFishing(com.butcher.detect.FishingPopupDrops.Drop.valueOf(name), true);
            case "garden" -> {
                switch (name) {
                    case "FEVER" -> {
                        if (com.butcher.render.CropFeverOverlay.feverOn()) com.butcher.render.CropFeverOverlay.cure();
                        else com.butcher.render.CropFeverOverlay.start(60);
                    }
                    case "GIFT" -> Popups.testGift(null);
                    default -> Popups.testCrop(com.butcher.detect.CropFever.Tier.valueOf(name));
                }
            }
            case "shark" -> {
                if (name.equals("BUST")) com.butcher.render.FinPopup.showBust();
                else com.butcher.render.FinPopup.show(com.butcher.detect.SharkDrops.Drop.valueOf(name));
            }
            default -> { }
        }
    }

    /** "Reset all settings": the defaults back, stats untouched. */
    public static void resetSettings() {
        config = PatternConfig.fresh();
        decisions.note("§7Settings reset to the defaults");
    }

    /** The newer cutscene playing now, if one is: the ones that can be skipped and cut into. */
    private static com.butcher.gui.Cutscene currentCutscene() {
        if (chopActive()) return currentChop;
        if (hellionActive()) return currentHellion;
        if (seraphActive()) return currentSeraph;
        if (eruptionActive()) return currentEruption;
        if (slayerActive()) return currentSlayer;
        if (nucleusActive()) return currentNucleus;
        if (eggActive()) return currentEgg;
        return null;
    }

    /**
     * A known outcome wants the screen while something plays. A win cuts in over a bust, or over a kill still waiting
     * for its drop (nearly always a bust): that one ends now. Nothing cuts into a win, a Thaw or the Scatha.
     *
     * @return whether the screen is free now
     */
    private static boolean makeRoom(boolean win, String what) {
        if (!isAnimationPlaying()) return true;
        com.butcher.gui.Cutscene c = currentCutscene();
        if (!win || c == null || c.showsWin()) return false;
        decisions.note("§a" + what + " - cutting in over the cutscene playing");
        c.interrupt();
        clearFinished();
        return !isAnimationPlaying();
    }

    /** Known outcomes that came while another cutscene played: run, oldest first, when the screen is free. */
    private static final java.util.ArrayDeque<Object[]> waiting = new java.util.ArrayDeque<>();
    /** A bust that waits longer than this is no longer worth showing; a win always waits its turn. */
    private static final long BUST_WAIT_MS = 5_000;

    private static void waitForTurn(Runnable open, boolean win, String what) {
        waitForTurn(open, win, what, null);
    }

    /** @param dropped run if it waits too long and is dropped (a bust's stats, which no screen will count now) */
    private static void waitForTurn(Runnable open, boolean win, String what, Runnable dropped) {
        waiting.add(new Object[]{open, System.currentTimeMillis(), win, what, dropped});
        decisions.note("§7" + what + " - waiting for the cutscene playing to end");
    }

    /**
     * A real kill whose outcome is known but which no screen will show - busts switched off, its creature switched
     * off, or no room - still goes into the stats: a screen counts its own kill, and without this the dry streak of
     * someone with "Busts: none" never moved.
     */
    /** The screen each source opened for its latest kill, until that kill's outcome is in. */
    private static com.butcher.gui.Cutscene hellionKillScreen, seraphKillScreen, lavaKillScreen, revTaraKillScreen;

    /** Whether the screen opened for a kill has already put it in the stats (it gave up waiting and counted a bust). */
    private static boolean killCounted(com.butcher.gui.Cutscene screen) {
        if (screen instanceof com.butcher.gui.HellionScreen h) return h.counted();
        if (screen instanceof com.butcher.gui.SeraphScreen sc) return sc.counted();
        if (screen instanceof com.butcher.gui.EruptionScreen e) return e.counted();
        if (screen instanceof com.butcher.gui.SlayerScreen sl) return sl.counted();
        return false;
    }

    private static void countUnplayed(String source, String drop, String what) {
        ButcherStats.get().onSource(source, drop);
        decisions.note("§8" + what + " - not played, counted in the stats");
    }

    private static void runWaiting() {
        while (!waiting.isEmpty() && !isAnimationPlaying() && !profitShowing()) {
            Object[] w = waiting.poll();
            if (!(boolean) w[2] && System.currentTimeMillis() - (long) w[1] > BUST_WAIT_MS) {
                decisions.note("§8" + w[3] + " - waited too long, dropped");
                if (w[4] != null) ((Runnable) w[4]).run();
                continue;
            }
            ((Runnable) w[0]).run();
        }
    }

    private static void clearFinished() {
        if (currentChop != null && !currentChop.isActive()) currentChop = null;
        if (currentHellion != null && !currentHellion.isActive()) currentHellion = null;
        if (currentSeraph != null && !currentSeraph.isActive()) currentSeraph = null;
        if (currentEruption != null && !currentEruption.isActive()) currentEruption = null;
        if (currentSlayer != null && !currentSlayer.isActive()) currentSlayer = null;
        if (currentNucleus != null && !currentNucleus.isActive()) currentNucleus = null;
        if (currentEgg != null && !currentEgg.isActive()) currentEgg = null;
    }

    /** The skip key (default Backspace): held this long, so a stray press cannot eat a reveal. */
    private static final long SKIP_HOLD_MS = 400;
    private static net.minecraft.client.KeyMapping skipKey;
    private static long skipHeldSince = -1;
    private static boolean skipFired;

    /** The last real corpse, until its worth is known (the Ledger's In the Black and Negative Equity). */
    private static CorpseHaul worthHaul;
    private static long worthSince;
    /** How long a corpse's prices may take before the Ledger stops waiting for them. */
    private static final long WORTH_WAIT_MS = 60_000;

    /** Every tick: once the last corpse's prices are all in, its worth goes to the Ledger. */
    private static void ledgerWorthTick() {
        CorpseHaul haul = worthHaul;
        if (haul == null) return;
        if (config == null || !config.livePrices || System.currentTimeMillis() - worthSince > WORTH_WAIT_MS) {
            worthHaul = null;
            return;
        }
        com.butcher.market.CorpseValue.Result r = com.butcher.market.CorpseValue.of(haul);
        if (!r.complete() || r.key() < 0) return;
        worthHaul = null;
        ButcherStats.get().onCorpseWorth(r.net(), r.items());
    }

    private static void skipTick() {
        if (skipKey == null || !skipKey.isDown()) {
            skipHeldSince = -1;
            skipFired = false;
            return;
        }
        long now = System.currentTimeMillis();
        if (skipHeldSince < 0) skipHeldSince = now;
        if (skipFired || now - skipHeldSince < SKIP_HOLD_MS) return;
        skipFired = true;
        if (com.butcher.skymaxx.SkyMaxx.running()) {
            com.butcher.skymaxx.SkyMaxx.skip();
            return;
        }
        com.butcher.gui.Cutscene c = currentCutscene();
        if (c != null) {
            if (!c.isTest()) ButcherStats.get().onSkip();
            c.skip();
        } else if (currentScope != null && currentScope.isActive()) {
            if (!currentScope.isTest()) ButcherStats.get().onSkip();
            // Skipped before its drop was known: the drop, when it comes, is counted for this run and opens nothing.
            if (!currentScope.isResolved()) {
                skippedScope = currentScope;
                skippedScopeAt = System.currentTimeMillis();
            }
            currentScope.onClose();
        } else if (thawActive()) {
            currentThaw.onClose();
        }
    }

    private static boolean isAnimationPlaying() {
        return ownCutscenePlaying() || com.butcher.skymaxx.SkyMaxx.animationOwnsScreen();
    }

    /** One of Butcher's own cutscenes is up (not the water's, which SkyMaxx runs itself). */
    private static boolean ownCutscenePlaying() {
        return animationManager.isPlaying() || (currentScope != null && currentScope.isActive()) || thawActive()
                || chopActive() || hellionActive() || seraphActive() || eruptionActive() || slayerActive() || nucleusActive()
                || eggActive();
    }

    /** "Eruption", lava fishing's animation, while it plays. */
    private static com.butcher.gui.EruptionScreen currentEruption;

    private static boolean eruptionActive() {
        return currentEruption != null && currentEruption.isActive();
    }

    /** A double's second: opened beside the one playing, each in its half. Null if it may not open (a burst of them). */
    private static com.butcher.gui.EruptionScreen openEruptionBeside(com.butcher.anim.EruptionTimeline.Creature creature, com.butcher.anim.EruptionTimeline.Drop drop, boolean test) {
        if (!mayOpen("lava", test)) return null;
        com.butcher.gui.EruptionScreen screen = new com.butcher.gui.EruptionScreen(creature, drop, test);
        if (!test) screen.nametag(lavaWatcher.nametagFor(creature));
        currentEruption.addSecond(screen);
        return screen;
    }

    /** The first of a double ended with the second still going: the second has the screen now. */
    public static void eruptionHandOver(com.butcher.gui.EruptionScreen next) {
        currentEruption = next;
        com.butcher.render.CutsceneHud.show(next);
    }

    /**
     * The real kill waiting for its drop that {@code drop} belongs to: of the one playing and its partner (a double),
     * the oldest that is still pending and whose creature can give it - {@code creature} too, when it is known.
     */
    private static com.butcher.gui.EruptionScreen pendingEruption(com.butcher.anim.EruptionTimeline.Drop drop, com.butcher.anim.EruptionTimeline.Creature creature) {
        if (!eruptionActive()) return null;
        for (com.butcher.gui.EruptionScreen s : new com.butcher.gui.EruptionScreen[]{currentEruption, currentEruption.partner()}) {
            if (s == null || !s.isActive() || !s.pending() || s.isTest()) continue;
            if (creature != null && s.creature() != creature) continue;
            if (drop != null && !drop.from(s.creature())) continue;
            return s;
        }
        return null;
    }

    /** "Try it" and /butcher test: a double - Thunder's Flash I, and a Ragnarok killed two seconds later beside it. */
    private static void tryEruptionDouble() {
        openEruption(com.butcher.anim.EruptionTimeline.Creature.THUNDER, com.butcher.anim.EruptionTimeline.Drop.FLASH, true);
        java.util.concurrent.CompletableFuture.delayedExecutor(2000, java.util.concurrent.TimeUnit.MILLISECONDS).execute(() ->
                Minecraft.getInstance().execute(() -> {
                    if (eruptionActive() && currentEruption.isTest() && currentEruption.acceptsSecond()) {
                        openEruptionBeside(com.butcher.anim.EruptionTimeline.Creature.RAGNAROK, com.butcher.anim.EruptionTimeline.Drop.BUST, true);
                    }
                }));
    }

    /** Opens Eruption in the HUD (CutsceneHud); {@code drop} null for a real kill whose drop is still to come. */
    public static void openEruption(com.butcher.anim.EruptionTimeline.Creature creature, com.butcher.anim.EruptionTimeline.Drop drop, boolean test) {
        if (!mayOpen("lava", test)) return;
        com.butcher.gui.EruptionScreen screen = new com.butcher.gui.EruptionScreen(creature, drop, test);
        // The creature's own nametag, as it floated over it in the game.
        if (!test) screen.nametag(lavaWatcher.nametagFor(creature));
        currentEruption = screen;
        com.butcher.render.CutsceneHud.show(screen);
    }

    /** "Hellion", the Inferno Demonlord's animation (tier IV), while it plays. */
    private static com.butcher.gui.HellionScreen currentHellion;

    private static boolean hellionActive() {
        return currentHellion != null && currentHellion.isActive();
    }

    /** "The Seraph's Glyph", the Voidgloom Seraph's animation (tier IV), while it plays. */
    private static com.butcher.gui.SeraphScreen currentSeraph;

    private static boolean seraphActive() {
        return currentSeraph != null && currentSeraph.isActive();
    }

    /** Opens the Seraph's Glyph in the HUD (CutsceneHud); {@code drop} null for a real kill whose drop is still to come. */
    public static void openSeraph(com.butcher.anim.SeraphTimeline.Drop drop, boolean test) {
        if (!mayOpen("seraph", test)) return;
        com.butcher.gui.SeraphScreen screen = new com.butcher.gui.SeraphScreen(drop, test);
        currentSeraph = screen;
        com.butcher.render.CutsceneHud.show(screen);
    }

    /** Opens Hellion in the HUD (CutsceneHud); {@code drop} null for a real kill whose drop is still to come. */
    public static void openHellion(com.butcher.anim.HellionTimeline.Drop drop, boolean test) {
        if (!mayOpen("blaze", test)) return;
        com.butcher.gui.HellionScreen screen = new com.butcher.gui.HellionScreen(drop, test);
        currentHellion = screen;
        com.butcher.render.CutsceneHud.show(screen);
    }

    /**
     * Whether the game's own sounds should be refused right now.
     *
     * Read from {@link com.butcher.mixin.SoundEngineMixin} on every sound the game
     * submits, so it must stay cheap and must never throw - a mixin at the head of
     * SoundEngine.play is on the hot path for the whole game, not just for us.
     *
     * Covers the pre-kill hide as well as the cutscene proper. The hide exists precisely
     * because the seconds before the kill are when a drop can be spoiled, and a sound cue
     * gives it away exactly the same way a chat line does.
     */
    public static boolean gameShouldBeSilent() {
        PatternConfig c = config;
        if (c == null || !c.silenceGameAudio) return false;
        return isAnimationPlaying() || shouldHidePreKill() || com.butcher.skymaxx.SkyMaxx.gameShouldBeSilent();
    }

    /**
     * Whether the game's sounds should wait a moment before playing (audio/SoundHold): one of our creatures is close
     * and low, so the next sound could be its drop's. Cheap: every watcher only reads a time or a flag here.
     */
    public static boolean holdGameSounds() {
        PatternConfig c = config;
        if (c == null || !c.silenceGameAudio) return false;
        if (c.dianaAnimation && dianaWatcher.holding()) return true;
        if (c.lavaAnimation && lavaWatcher.holding()) return true;
        if (com.butcher.skymaxx.SkyMaxx.holdGameSounds()) return true;
        return c.animationMode != AnimationMode.NONE && wormTracker.engaged();
    }

    /** "Game sound in cutscenes: quieter" - turned down to {@link #QUIETER} rather than refused (mixin/SoundEngineMixin). */
    public static boolean gameQuieterInstead() {
        PatternConfig c = config;
        return c != null && c.gameAudioQuieter;
    }

    /** How loud the game is under a cutscene with "quieter" on. */
    public static final float QUIETER = 0.15f;

    /**
     * The cleaver cutscene, if one is on screen. Null otherwise.
     *
     * Exposed for {@link com.butcher.mixin.GuiScreenMixin}, which has to tell
     * "something else is trying to take the screen" from "the cutscene is being set
     * again", and cannot do that without knowing which screen is ours.
     */
    public static Screen activeCutscene() {
        if (currentScope != null && currentScope.isActive()) return currentScope;
        if (chopActive()) return currentChop;
        if (hellionActive()) return currentHellion;
        if (seraphActive()) return currentSeraph;
        if (eruptionActive()) return currentEruption;
        if (slayerActive()) return currentSlayer;
        if (nucleusActive()) return currentNucleus;
        if (eggActive()) return currentEgg;
        return thawActive() ? currentThaw : null;
    }

    /**
     * Whether a cutscene currently owns the screen and should not be replaced.
     *
     * Deliberately derived from the cutscene's own {@code isActive()} rather than from a
     * flag this class sets and clears. A flag that got stuck on would lock the player
     * out of the pause menu with no way back, and there is no worse bug this mod could
     * ship - so the only thing that can keep the screen is a cutscene that is genuinely
     * still running.
     */
    public static boolean cutsceneOwnsScreen() {
        return (currentScope != null && currentScope.isActive()) || thawActive() || chopActive() || hellionActive() || seraphActive() || eruptionActive()
                || slayerActive();
    }

    /**
     * Whether the vanilla HUD should be off the screen this frame.
     *
     * Read by {@code mixin/HudFadeMixin} for the whole HUD pass - every mod's elements, not only
     * vanilla's. Returns false unless the feature is on AND something is actually happening, so it
     * costs one comparison in ordinary play.
     *
     * During the cutscene the answer is simply yes: the cutscene is drawn over the HUD, and
     * its backdrop can be a dim rather than a blackout, so the hotbar would read through it.
     *
     * Before a Scatha's kill it is yes the moment the pre-kill hide is up - the HUD just goes,
     * as it does for Diana. There used to be a dark veil growing over the screen first
     * ({@code PreKillHider}); the user asked for it gone.
     */
    public static boolean shouldHideHud() {
        PatternConfig c = config;
        if (c == null || !c.hideHud) return false;
        return isAnimationPlaying() || shouldHidePreKill();
    }

    /** What {@link #noteCanvas} has said, so each thing is said once. */
    private static int canvasNoted;

    /**
     * Says once, in the decision log, when a cutscene is not being drawn on the very extractor the game made for the
     * frame - so a report shows what this client does with its HUD. {@code how} is HudFade.canvasHow; {@code hud} the
     * extractor the HUD pass was handed this frame, or null. Only while a cutscene is on: nobody needs it otherwise.
     */
    public static void noteCanvas(int how, Object hud) {
        if (com.butcher.render.CutsceneHud.shown() == null) return;
        // The plain game: the Gui's own, and the HUD pass was handed the same one.
        int what = how == com.butcher.render.HudFade.OWN && hud == com.butcher.render.HudFade.own() ? 0
                : how == com.butcher.render.HudFade.OWN ? (hud == null ? 5 : 6)
                : how == com.butcher.render.HudFade.HUDS_UNCHECKED ? 7 : how + 1;
        if (what == 0 || (canvasNoted & 1 << what) != 0) return;
        canvasNoted |= 1 << what;
        decisions.note(switch (what) {
            case 2 -> "§7HUD: the screen's own canvas was not taken - the cutscene is drawn on the HUD's, which is on the screen";
            case 3 -> "§7HUD: neither canvas this frame was the screen's - the cutscene is drawn on one made for it";
            case 4 -> "§7HUD: the screen's render state could not be read - the cutscene is drawn on the canvas the game made";
            case 5 -> "§7HUD: the HUD pass did not run this frame - the cutscene is drawn on the screen's own canvas";
            case 6 -> "§7HUD: something draws the HUD on a canvas of its own (" + hud.getClass().getName()
                    + ") - the cutscene is drawn on the screen's";
            default -> "§7HUD: the screen's render state could not be read - the cutscene is drawn on the HUD's canvas";
        });
    }

    /**
     * Our cutscenes, drawn by mixin/GuiFadeMixin after the HUD pass and its fade - never inside
     * it - on a fresh stratum, so nothing the HUD did can cover or fade them. Before screens, so a
     * menu still opens over a cutscene that keeps playing underneath.
     */
    public static void drawOwnHud(net.minecraft.client.gui.GuiGraphicsExtractor graphics,
                                  net.minecraft.client.DeltaTracker delta) {
        net.minecraft.client.gui.screens.Screen cutscene = com.butcher.render.CutsceneHud.shown();
        com.butcher.render.ChopScene.dimScale = config == null ? 1f : config.backgroundDim / 100f;
        // Every frame as well as every tick, so the game's fade-out is smooth (audio/GameMute).
        com.butcher.audio.GameMute.set(gameShouldBeSilent() && !gameQuieterInstead());
        // Water fishing drives its clocks from here, every frame, and draws whatever of it is up (it takes its own
        // strata).
        Safety.run("water", () -> {
            // The Wiki Tiki and the Titanoboa go into the corner too while one plays ("Animation in the corner").
            boolean mini = com.butcher.skymaxx.SkyMaxx.running() && com.butcher.render.MiniCutscene.begin(graphics);
            try {
                com.butcher.skymaxx.SkyMaxx.draw(graphics, delta);
            } finally {
                if (mini) com.butcher.render.MiniCutscene.end(graphics);
            }
        });
        boolean fin = com.butcher.render.FinPopup.active() || com.butcher.render.GhostPopup.active() || Popups.showing();
        boolean vitals = keepVitals();
        // A Ledger stamp waits for the screen to be the game's again: no cutscene, no pre-kill hide, no pop-up.
        com.butcher.render.StampPopup.tick(cutscene == null && !animationManager.isPlaying() && !fin
                && !isAnimationPlaying() && !shouldHidePreKill() && Minecraft.getInstance().player != null);
        boolean stamp = com.butcher.render.StampPopup.active();
        if (cutscene == null && !animationManager.isPlaying() && !fin && !stamp) {
            if (vitals) drawVitals(graphics, delta);
            return;
        }
        graphics.nextStratum();
        // Every animation draws inside Safety.run: one that throws is stopped and the screen handed back, never
        // the game's frame taken down with it.
        if (stamp) Safety.run("ledger", () -> com.butcher.render.StampPopup.draw(graphics));
        if (fin) {
            Safety.run("shark", () -> com.butcher.render.FinPopup.draw(graphics));
            Safety.run("ghost", () -> com.butcher.render.GhostPopup.draw(graphics));
            Popups.draw(graphics);
        }
        int before = com.butcher.render.HudFade.added;
        if (animationManager.isPlaying()) Safety.run("scatha", () -> ButcherHudRenderer.render(graphics, 0f));
        if (cutscene != null) {
            long t0 = System.nanoTime();
            Safety.run(safetyKey(cutscene), () -> com.butcher.render.CutsceneHud.draw(graphics, delta));
            Safety.frame(cutscene, System.nanoTime() - t0);
        }
        // Sounds without a picture was the 0.2.37 bug: say so if it ever happens again. Not for a frame or two - every
        // cutscene has an empty one as it fades in or out, and up to 0.3.19 nearly every Diana kill logged this.
        if (cutscene != null && com.butcher.render.HudFade.added == before) {
            if (cutscene != blankCutscene) {
                blankCutscene = cutscene;
                blankSince = System.currentTimeMillis();
            } else if (cutscene != silentCutscene && System.currentTimeMillis() - blankSince > BLANK_MS) {
                silentCutscene = cutscene;
                decisions.note("§cA cutscene has drawn nothing for " + BLANK_MS / 1000.0 + " s - please send /butcher report");
            }
        } else {
            blankCutscene = null;
        }
        if (cutscene != null) skipHint(graphics, cutscene);
        if (vitals) drawVitals(graphics, delta);
    }

    /** The cutscene the skip hint is showing over, and since when. */
    private static net.minecraft.client.gui.screens.Screen hintCutscene;
    private static long hintSince;
    private static boolean hintShowing;
    private static final long HINT_MS = 4_000;

    /** "Hold Backspace to skip", small, along the bottom of the first three cutscenes a player sees. */
    private static void skipHint(net.minecraft.client.gui.GuiGraphicsExtractor g, net.minecraft.client.gui.screens.Screen cutscene) {
        if (config == null) return;
        long now = System.currentTimeMillis();
        if (cutscene != hintCutscene) {
            hintCutscene = cutscene;
            hintSince = now;
            hintShowing = config.skipHints < 3;
            if (hintShowing) {
                config.skipHints++;
                config.save();
            }
        }
        long u = now - hintSince;
        if (!hintShowing || u > HINT_MS) return;
        float a = Math.min(1f, u / 300f) * Math.min(1f, (HINT_MS - u) / 400f);
        int alpha = Math.round(255 * a);
        if (alpha < 8) return;
        Minecraft mc = Minecraft.getInstance();
        String text = "Hold " + skipKeyName() + " to skip";
        int w = mc.font.width(text), sw = mc.getWindow().getGuiScaledWidth(), sh = mc.getWindow().getGuiScaledHeight();
        int x = sw / 2 - w / 2, y = sh - 30;
        g.fill(x - 4, y - 3, x + w + 4, y + 11, Math.round(alpha * 0.5f) << 24);
        g.text(mc.font, net.minecraft.network.chat.Component.literal(text), x, y, alpha << 24 | 0xD8D8D8, false);
    }

    /** Whether the hotbar and the health bars are drawn again, over whatever hides them (config "Keep health and hotbar"). */
    private static boolean keepVitals() {
        Minecraft mc = Minecraft.getInstance();
        if (config == null || !config.keepVitals || mc.player == null
                || ((com.butcher.mixin.HudInvoker) mc.gui.hud).butcher$f1()) return false;
        return shouldHideHud() && hudAlpha() < 1f;
    }

    /** Vanilla's own hotbar and decorations, on a stratum over the cutscene, unfaded. */
    private static void drawVitals(net.minecraft.client.gui.GuiGraphicsExtractor graphics, net.minecraft.client.DeltaTracker delta) {
        graphics.nextStratum();
        ((com.butcher.mixin.HudInvoker) Minecraft.getInstance().gui.hud).butcher$hotbarAndDecorations(graphics, delta);
    }

    /** The last cutscene reported as drawing nothing, so it is reported once. */
    private static net.minecraft.client.gui.screens.Screen silentCutscene;
    /** The cutscene drawing nothing right now, and since when: only a long blank is reported. */
    private static net.minecraft.client.gui.screens.Screen blankCutscene;
    private static long blankSince;
    private static final long BLANK_MS = 1_500;

    /** How long the HUD takes to fade out (SkyMaxx: 0.35 s). */
    private static final float HUD_FADE_SECONDS = 0.35f;
    /** When the HUD started going, or 0 while it is shown. */
    private static long hudHiddenSince = 0;

    /**
     * How much of the vanilla HUD is drawn, 1 to 0: faded out over {@link #HUD_FADE_SECONDS} once
     * {@link #shouldHideHud()} holds, eased - SkyMaxx's {@code hudAlphaWhileOwned}. It comes back
     * at once when the hide ends; the cutscene has already faded out by then.
     */
    public static float hudAlpha() {
        if (!shouldHideHud()) {
            hudHiddenSince = 0;
            return 1f;
        }
        long now = System.nanoTime();
        if (hudHiddenSince == 0) hudHiddenSince = now;
        float t = Math.min(1f, (now - hudHiddenSince) / 1e9f / HUD_FADE_SECONDS);
        return 1f - t * t * (3f - 2f * t);
    }

    /**
     * Whether the chat box must stay shut: a cutscene playing, or the Scatha's pre-kill hide up.
     * Opening chat would show its history, which is where a drop gives itself away.
     */
    public static boolean chatShut() {
        return isAnimationPlaying() || shouldHidePreKill();
    }

    // ------------------------------------------------------------------ Vanguard

    /** One of the game's own textures as an image, through the resource manager; null if it cannot be read. */
    public static java.awt.image.BufferedImage readGameTexture(String path) {
        try (java.io.InputStream in = Minecraft.getInstance().getResourceManager()
                .open(net.minecraft.resources.Identifier.withDefaultNamespace(path))) {
            return javax.imageio.ImageIO.read(in);
        } catch (Exception e) {
            LOGGER.warn("[Butcher] could not read the game's {}", path, e);
            return null;
        }
    }

    /**
     * Whether one incoming chat line should reach the chat box.
     *
     * Offered to the Vanguard watcher first, and <b>exactly once per line</b>: it is a
     * state machine, and handing it the same line twice would count a drop twice. The two
     * message events it is wired to carry different kinds of message, so no line reaches
     * both.
     *
     * A line that belongs to a corpse's loot message is hidden because that message IS the
     * reveal - it lists the whole haul before the animation has drawn anything, so leaving
     * it in chat is handing over the answer.
     */
    private static boolean allowChatLine(Component message, boolean player, boolean overlay) {
        // Our own lines (the chat summary, test notes) are never evidence of anything: not recorded, not detected.
        String own = message.getString().replaceAll("§.", "");
        if (own.startsWith("[Butcher]") || own.startsWith(CHAT_GLYPH) || own.startsWith("[" + CHAT_GLYPH)) return true;
        if (!overlay) com.butcher.detect.DropRecorder.chatLine(message.getString());
        // Water fishing reads its catch, loot share and sack lines here, ahead of any mod that hides them (Feesh).
        if (!player && Safety.on("water")) Safety.run("water", () -> com.butcher.skymaxx.SkyMaxx.onChat(message, overlay));
        // Another mod's /locraw answer says which island this is, sooner than the tab list.
        if (!overlay && !player) com.butcher.detect.Location.onChatLine(message.getString());
        // Game lines only: a player typing "RARE DROP! Chimera" is not a drop. And on Hypixel only - another
        // server's lookalike line is not one either (Safety.onHypixel).
        boolean game = !overlay && !player && config != null && Safety.onHypixel();
        String text = message.getString();
        // Hypixel tells everyone nearby about the big drops ("WOW! [MVP+] Friend_A found a Carmine Dye!"): a line naming
        // another player as the finder is theirs, and no drop watcher hears it (0.3.16 played a friend's Carmine Dye,
        // and stamped it, for everyone near them).
        if (game) slayerQuest.onChatLine(text, System.currentTimeMillis());
        if (game && com.butcher.detect.Finder.someoneElses(text, selfName())) {
            decisions.note("§8Someone else's drop, not played - \"" + text.replaceAll("§.", "") + "\"");
            game = false;
        }
        if (game && config.dianaAnimation) Safety.run("diana", () -> dianaWatcher.onChatLine(text));
        if (game && config.lavaAnimation) Safety.run("lava", () -> lavaWatcher.onChatLine(text));
        if (game && config.dungeonAnimation) Safety.run("dungeon", () -> dungeonWatcher.onChatLine(text, selfName()));
        if (game && seraphOn()) Safety.run("seraph", () -> seraphWatcher.onChatLine(text));
        // Blaze slayers are on the Crimson Isle: its quest and drop lines anywhere else are another slayer's (an island
        // not read yet still lets them through).
        if (game && config.blazeAnimation && island(com.butcher.detect.Location.CRIMSON_ISLE))
            Safety.run("blaze", () -> hellionWatcher.onChatLine(text));
        if (game && (config.revAnimation || config.taraAnimation || config.svenAnimation)) Safety.run("revenant", () -> revTaraWatcher.onChatLine(text));
        if (game && config.fishingAnnounce && Safety.on("shark")) {
            Safety.run("shark", () -> sharkWatcher.onChatLine(text));
            com.butcher.detect.SharkDrops.Drop shark = com.butcher.detect.SharkDrops.of(message.getString(), colourOf(message, "Megalodon"));
            if (shark != null) {
                decisions.note("§7Fishing: " + shark.title + " - \"" + message.getString() + "\"");
                ButcherStats.get().onSource("shark", shark.title);
                // Bigger Fish: an epic or better (no legendary has dropped since SkyBlock 0.28).
                if (shark == com.butcher.detect.SharkDrops.Drop.MEGALODON_EPIC || shark == com.butcher.detect.SharkDrops.Drop.MEGALODON_LEGENDARY) {
                    ButcherStats.get().award("fin_bigger_fish", ButcherStats.get().source("shark").kills);
                }
                com.butcher.render.FinPopup.show(shark);
            }
        }
        if (game) Popups.onChatLine(message, text);
        if (game && config.ghostAnnounce && Safety.on("ghost")) {
            com.butcher.detect.GhostDrops.Drop ghost = com.butcher.detect.GhostDrops.of(message.getString());
            if (ghost != null) {
                decisions.note("§7Ghost: " + ghost.title + " - \"" + message.getString() + "\"");
                ButcherStats.get().onSourceDrop("ghost", ghost.title);
                com.butcher.render.GhostPopup.show(ghost);
            }
        }
        if (config != null && config.vanguardAnimation && Safety.onHypixel() && Safety.on("vanguard")) {
            boolean corpse;
            try {
                corpse = vanguardWatcher.onChatLine(text);
            } catch (Throwable t) {
                Safety.failed("vanguard", t);
                corpse = false;
            }
            if (corpse) return !config.vanguardHideChat;
        }
        // A Crystal Nucleus loot bundle: read, and held at the chat box with the rest of chat (chatHeld) until the
        // Vault that opens on its closing rule is over - so it is not hidden, it waits.
        if (config != null && config.nucleusAnimation && Safety.onHypixel() && Safety.on("nucleus")) {
            try {
                nucleusWatcher.onChatLine(text);
            } catch (Throwable t) {
                Safety.failed("nucleus", t);
            }
        }
        // The action bar never reaches the chat box, so ChatHold cannot hold it; it is kept
        // off during a cutscene here, as everything used to be. It replaces itself every
        // second, so nothing is lost by not putting it back.
        if (overlay && (isAnimationPlaying() || shouldHidePreKill())) return false;
        // Everything else goes on towards the chat box. While a cutscene or the profit window
        // covers it, it is held there rather than here - see ChatHold for why.
        return true;
    }

    /**
     * Whether chat is covered right now, so new lines should wait: a cutscene, the Scatha's
     * pre-kill hide, or the profit window.
     */
    public static boolean chatHeld() {
        return isAnimationPlaying() || shouldHidePreKill() || profitShowing() || nucleusWatcher.parsing();
    }

    /** The Shattered Locket's item ID on the auction house - it is still called a pendant there. */
    public static final String LOCKET_ID = "SHATTERED_PENDANT";

    /** Set while a /butcher test corpse is being fed in, so it plays but is not counted. */
    private static boolean testingCorpse;

    /** Feeds a test corpse through the real path - Thaw, profit window and all - uncounted. */
    private static void injectTest(CorpseHaul haul) {
        haul.asTest();
        testingCorpse = true;
        try {
            vanguardWatcher.inject(haul);
        } finally {
            testingCorpse = false;
        }
    }

    /** A Vanguard corpse has been read: count it, record it, and play the Thaw (or queue it, or just announce it). */
    private static void onCorpseHaul(CorpseHaul haul) {
        int commons = 0, uncommons = 0, legendaries = 0, specials = 0;
        for (CorpseHaul.Drop drop : haul.drops()) {
            switch (drop.tier()) {
                case SPECIAL -> specials++;
                case LEGENDARY -> legendaries++;
                case UNCOMMON -> uncommons++;
                default -> commons++;
            }
        }
        // Read before counting this corpse: the Thaw's closing line is about the streak this
        // corpse either extended or ended, and after onCorpse that number has moved on.
        com.butcher.config.ButcherStats stats = com.butcher.config.ButcherStats.get();
        int streakBefore = stats.corpseDryStreak;
        // A test corpse plays exactly like a real one but leaves the stats alone: the
        // numbers are the player's real grind, and a conjured Dye is not a Dye.
        if (!testingCorpse) {
            java.util.List<String> names = new java.util.ArrayList<>();
            for (CorpseHaul.Drop drop : haul.drops()) names.add(drop.name());
            stats.countItems(names);
            stats.onCorpse(commons, uncommons, legendaries, specials);
            // Its worth, for the Ledger, once every price is in (ledgerWorthTick).
            worthHaul = haul;
            worthSince = System.currentTimeMillis();
        }
        // Every price asked for now, while the strikes are still to play: the profit window
        // and the Locket's counter need them in ten seconds or so, and by then they are back.
        com.butcher.market.CorpseValue.request(haul);
        if (!testingCorpse) {
            com.google.gson.JsonObject rec = new com.google.gson.JsonObject();
            com.google.gson.JsonArray drops = new com.google.gson.JsonArray();
            for (CorpseHaul.Drop drop : haul.drops()) {
                com.google.gson.JsonObject d = new com.google.gson.JsonObject();
                d.addProperty("name", drop.name());
                d.addProperty("amount", drop.amount());
                d.addProperty("tier", drop.tier().name());
                if (drop.unknown()) d.addProperty("unknown", true);
                drops.add(d);
            }
            rec.add("drops", drops);
            rec.add("chat", com.butcher.detect.DropRecorder.chatSince(10_000));
            rec.add("decisions", com.butcher.detect.DropRecorder.decisions(10));
            com.butcher.detect.DropRecorder.record("vanguard_corpse", rec);
        }

        Minecraft client = Minecraft.getInstance();
        if (config == null || (!config.vanguardAnimation && !testingCorpse)) {
            announceHaul(haul);
            return;
        }
        if (isAnimationPlaying() || profitShowing()) {
            thawQueue.add(new PendingThaw(haul, streakBefore));
            return;
        }
        openThaw(client, haul, streakBefore);
    }

    /**
     * Opens the Thaw.
     *
     * Claimed as {@link #currentThaw} here, synchronously, and only the setScreen deferred -
     * the same split openScope makes, for the same reason: from a command, vanilla closes the
     * chat screen straight after running it, which would stomp a setScreen made now.
     */
    private static void openThaw(Minecraft client, CorpseHaul haul, int streakBefore) {
        if (!mayOpen("vanguard", true)) return;
        com.butcher.gui.ThawScreen screen = new com.butcher.gui.ThawScreen(haul, streakBefore);
        currentThaw = screen;
        com.butcher.render.CutsceneHud.show(screen);
    }

    /**
     * Puts a corpse's haul into chat.
     *
     * The loot message is hidden while the Thaw plays, because it IS the reveal. But the
     * player still wants the record of what they got, so it comes back here - after the
     * animation, or straight away when the animation is switched off. The Thaw calls this
     * when it closes, whether it finished or was skipped.
     */
    public static void announceHaul(CorpseHaul haul) {
        Minecraft client = Minecraft.getInstance();
        if (client.player == null) return;
        // Held lines first, so the summary is the newest. When the profit window is about
        // to open, nothing is released yet and the summary itself is held with the rest -
        // everything then arrives together when the window closes, fresh enough to read.
        if (!chatHeld()) ChatHold.release();
        StringBuilder line = new StringBuilder("§7Vanguard corpse §8(" + haul.rolls() + " rolls)§7:");
        for (CorpseHaul.Drop drop : haul.revealOrder()) {
            line.append("\n  ").append(switch (drop.tier()) {
                case SPECIAL -> "§d";
                case LEGENDARY -> "§6";
                case UNCOMMON -> "§b";
                default -> "§f";
            }).append(drop.name()).append(drop.amount() > 1 ? " §8x" + drop.amount() : "");
        }
        client.player.sendSystemMessage(tagged(line.toString()));
    }

    /**
     * Lists the options under a test command, one per line, each clickable.
     *
     * Clicking puts the full command in the chat box rather than running it, so a branch
     * like "pet" can be completed and nothing plays by accident. Hovering shows what it does.
     *
     * @param pairs option, description, option, description...
     */
    /**
     * /butcher test ledger - developers only (it hangs off "test", which carries Dev.allowed()). A stamp's id is a
     * word of its own under each verb, so tab completes every one.
     * <ul>
     *   <li>{@code popup <id> [grade]} - its pop-up, nothing saved; {@code popup burst} six at once (the cap).</li>
     *   <li>{@code give <id> [grade]} - in the book as if earned now, with its pop-up; {@code take <id>} out again.</li>
     *   <li>{@code info <id>} - what it counts, the number now, the grade that earns and the next one's need.</li>
     *   <li>{@code fill} - every stamp at its top grade; {@code unseen} - all fresh ink;
     *   {@code wipe confirm} - empty, then backfilled from the stats as on the first launch.</li>
     * </ul>
     * Everything but popup and info changes the real Ledger.
     */
    private static LiteralArgumentBuilder<FabricClientCommandSource> ledgerTestNode() {
        LiteralArgumentBuilder<FabricClientCommandSource> node = ClientCommands.literal("ledger")
                .executes(ctx -> options(ctx, "test ledger",
                        "popup", "<stamp> [grade] - its pop-up only, nothing saved; \"burst\" for six at once",
                        "give", "<stamp> [grade] - stamp it in the book now, with its pop-up",
                        "take", "<stamp> - take it out of the book",
                        "info", "<stamp> - what it counts and how far along it is",
                        "fill", "every stamp at its top grade",
                        "unseen", "every stamp back to fresh ink",
                        "wipe", "confirm - empty the Ledger and backfill it from the stats again"));
        LiteralArgumentBuilder<FabricClientCommandSource> popup = ClientCommands.literal("popup")
                .executes(ctx -> usage(ctx, "test ledger popup <stamp> [grade]"));
        LiteralArgumentBuilder<FabricClientCommandSource> give = ClientCommands.literal("give")
                .executes(ctx -> usage(ctx, "test ledger give <stamp> [grade]"));
        LiteralArgumentBuilder<FabricClientCommandSource> take = ClientCommands.literal("take")
                .executes(ctx -> usage(ctx, "test ledger take <stamp>"));
        LiteralArgumentBuilder<FabricClientCommandSource> info = ClientCommands.literal("info")
                .executes(ctx -> usage(ctx, "test ledger info <stamp>"));
        for (com.butcher.ledger.Stamp s : com.butcher.ledger.Ledger.STAMPS) {
            LiteralArgumentBuilder<FabricClientCommandSource> p = ClientCommands.literal(s.id())
                    .executes(ctx -> ledgerPopup(ctx, s, s.grades()));
            LiteralArgumentBuilder<FabricClientCommandSource> g = ClientCommands.literal(s.id())
                    .executes(ctx -> ledgerGive(ctx, s, s.grades()));
            if (s.tiered()) {
                for (int i = 1; i <= s.grades(); i++) {
                    int grade = i;
                    p.then(ClientCommands.literal(Integer.toString(i)).executes(ctx -> ledgerPopup(ctx, s, grade)));
                    g.then(ClientCommands.literal(Integer.toString(i)).executes(ctx -> ledgerGive(ctx, s, grade)));
                }
            }
            popup.then(p);
            give.then(g);
            take.then(ClientCommands.literal(s.id()).executes(ctx -> {
                boolean had = ButcherStats.get().testTake(s.id());
                ctx.getSource().sendFeedback(tagged("§6§7" + (had
                        ? "Took §f" + s.name() + "§7 out of the Ledger. If your stats prove it, the next kill stamps it again."
                        : "§f" + s.name() + "§7 was not in the Ledger.")));
                return 1;
            }));
            info.then(ClientCommands.literal(s.id()).executes(ctx -> {
                ButcherStats st = ButcherStats.get();
                com.butcher.ledger.LedgerData l = st.ledger();
                long v = com.butcher.ledger.Ledger.value(s, st.facts(), l);
                int have = com.butcher.ledger.Ledger.grade(s, l), earns = com.butcher.ledger.Ledger.gradeFor(s, v);
                com.butcher.ledger.LedgerData.Entry e = l.stamps.get(s.id());
                ctx.getSource().sendFeedback(tagged("§6§f" + s.name() + " §8(" + s.id() + ", "
                        + s.chapter().title + (s.hidden() ? ", hidden" : "") + ")"));
                ctx.getSource().sendFeedback(Component.literal("  §7" + s.desc()));
                ctx.getSource().sendFeedback(Component.literal("  §7Counts now: §f" + v
                        + (s.tiered() ? "§7, tiers §f" + java.util.Arrays.toString(s.tiers()) : "")
                        + "§7 - earns grade §f" + earns + "§7 of §f" + s.grades()));
                ctx.getSource().sendFeedback(Component.literal("  §7In the book: " + (e == null ? "§8not yet"
                        : "§fgrade " + have + (e.at > 0 ? "§7, " + new java.util.Date(e.at) : "§7, pre-ledger")
                        + (e.value > 0 ? "§7, on §f" + e.value : "")
                        + (l.flags.containsKey(s.id()) ? "§7, event at kill §f" + l.flags.get(s.id()) : ""))));
                return 1;
            }));
        }
        popup.then(ClientCommands.literal("burst").executes(ctx -> {
            java.util.List<com.butcher.ledger.Stamp> all = new java.util.ArrayList<>(com.butcher.ledger.Ledger.STAMPS);
            java.util.Collections.shuffle(all);
            for (int i = 0; i < 6; i++) com.butcher.render.StampPopup.queueTest(all.get(i), all.get(i).grades());
            ctx.getSource().sendFeedback(tagged("§6§7Six pop-ups queued: three, then \"+3 more\"."));
            return 1;
        }));
        return node.then(popup).then(give).then(take).then(info)
                .then(ClientCommands.literal("fill").executes(ctx -> {
                    int n = ButcherStats.get().testFill();
                    ctx.getSource().sendFeedback(tagged("§6§7" + n
                            + " stamps at their top grade. §8/butcher test ledger wipe confirm§7 to undo."));
                    return 1;
                }))
                .then(ClientCommands.literal("unseen").executes(ctx -> {
                    ButcherStats.get().testUnseen();
                    ctx.getSource().sendFeedback(tagged("§6§7Every stamp shows fresh ink again."));
                    return 1;
                }))
                .then(ClientCommands.literal("wipe")
                        .executes(ctx -> {
                            ctx.getSource().sendFeedback(tagged("§6§7This empties the Ledger and "
                                    + "backfills it from your stats: skips, coins and luck history are lost. "
                                    + "§f/butcher test ledger wipe confirm§7 to do it."));
                            return 1;
                        })
                        .then(ClientCommands.literal("confirm").executes(ctx -> {
                            ButcherStats.get().testWipe();
                            int earned = com.butcher.ledger.Ledger.earnedGrades(ButcherStats.get().ledger());
                            ctx.getSource().sendFeedback(tagged("§6§7Ledger wiped and backfilled: §f"
                                    + earned + "§7 grade(s) from your stats."));
                            return 1;
                        })));
    }

    private static int ledgerPopup(com.mojang.brigadier.context.CommandContext<FabricClientCommandSource> ctx,
                                   com.butcher.ledger.Stamp s, int grade) {
        com.butcher.render.StampPopup.queueTest(s, grade);
        ctx.getSource().sendFeedback(tagged("§6§7Pop-up for §f" + s.name()
                + (s.tiered() ? "§7 at " + com.butcher.ledger.Grade.of(grade).title : "") + "§7 - close chat to see it."));
        return 1;
    }

    private static int ledgerGive(com.mojang.brigadier.context.CommandContext<FabricClientCommandSource> ctx,
                                  com.butcher.ledger.Stamp s, int grade) {
        ButcherStats.get().testGive(s, grade);
        com.butcher.render.StampPopup.queueTest(s, grade);
        ctx.getSource().sendFeedback(tagged("§6§7Stamped §f" + s.name()
                + (s.tiered() ? "§7 at " + com.butcher.ledger.Grade.of(grade).title : "")
                + "§7. §8/butcher test ledger take " + s.id() + "§7 to undo."));
        return 1;
    }

    /** A level that needs one more word that is not a short list (a stamp's id): what to type, instead of "incomplete command". */
    private static int usage(com.mojang.brigadier.context.CommandContext<FabricClientCommandSource> ctx, String form) {
        ctx.getSource().sendFeedback(tagged("§6§7/butcher " + form + " §8- Tab lists the stamps"));
        return 1;
    }

    /**
     * A "/butcher test" level made from one of the menu's Try it groups: a word per outcome, each playing what Try it
     * plays (in full, whatever the bust setting - {@link #playTry}), and the level on its own listing them.
     *
     * @param triples for each outcome: its word, its name in {@link #playTry}, what the list says of it
     */
    private static LiteralArgumentBuilder<FabricClientCommandSource> tryNode(String word, String path, String group, String... triples) {
        LiteralArgumentBuilder<FabricClientCommandSource> node = ClientCommands.literal(word);
        String[] pairs = new String[triples.length / 3 * 2];
        for (int i = 0; i + 2 < triples.length; i += 3) {
            String name = triples[i + 1];
            pairs[i / 3 * 2] = triples[i];
            pairs[i / 3 * 2 + 1] = triples[i + 2];
            node.then(ClientCommands.literal(triples[i]).executes(ctx -> {
                Minecraft.getInstance().execute(() -> playTry(group, name));
                return 1;
            }));
        }
        return node.executes(ctx -> options(ctx, path, pairs));
    }

    /** {@link #tryNode} for a boss of the slayers' scene (the Grave, the Cocoon, the Hunt, Necron's Chest): its table, a word a drop. */
    private static LiteralArgumentBuilder<FabricClientCommandSource> slayerTestNode(String word, String path, com.butcher.anim.SlayerTimeline.Boss boss) {
        boolean chest = boss == com.butcher.anim.SlayerTimeline.Boss.NECRON;
        java.util.List<String> triples = new java.util.ArrayList<>();
        for (com.butcher.anim.SlayerTimeline.Drop d : com.butcher.anim.SlayerTimeline.Drop.values()) {
            // A chest has no bust: it plays only for a drop that reached the inventory.
            if (!d.from(boss) || (chest && !d.win())) continue;
            String says = !d.win() ? "nothing worth it"
                    : d.title + (chest || d.ending == com.butcher.anim.SlayerTimeline.Ending.PLAIN ? "" : " (its own ending)");
            java.util.Collections.addAll(triples, slayerWord(d), d.name(), says);
        }
        return tryNode(word, path, boss.key, triples.toArray(new String[0]));
    }

    /** A slayer or chest drop's word under "/butcher test": the one word it goes by. */
    private static String slayerWord(com.butcher.anim.SlayerTimeline.Drop d) {
        return switch (d) {
            case BEHEADED_HORROR -> "horror";
            case FESTERING_MAGGOT -> "maggot";
            case SMITE_VII -> "smite";
            case SEVERED_HAND -> "hand";
            case SCYTHE_BLADE -> "scythe";
            case SHARD_OF_THE_SHREDDED -> "shard";
            case WARDEN_HEART -> "heart";
            case TARANTULA_TALISMAN -> "talisman";
            case VIAL_OF_VENOM -> "vial";
            case FLY_SWATTER -> "swatter";
            case ENSNARED_SNAIL -> "snail";
            case SHRIVELED_WASP -> "wasp";
            case DIGESTED_MOSQUITO -> "mosquito";
            case PRIMORDIAL_EYE -> "eye";
            case GRIZZLY_SALMON -> "salmon";
            case RED_CLAW_EGG -> "egg";
            case OVERFLUX_CAPACITOR -> "overflux";
            case BOWL_OF_FRESH_AIR -> "bowl";
            case EVER_REGENERATING_HEART -> "heart";
            case NATURE_SPIRIT -> "spirit";
            case SLAYENT_RING -> "ring";
            case POINTY_EYE -> "eye";
            case PLASMA_NUCLEUS -> "nucleus";
            case SOUL_OF_THE_OMEGA -> "omega";
            case MATCHA_DYE, BRICK_RED_DYE, CELESTE_DYE, NECRON_DYE -> "dye";
            case WITHER_SHIELD -> "shield";
            case SHADOW_WARP -> "warp";
            case NECRONS_HANDLE -> "handle";
            case DARK_CLAYMORE -> "claymore";
            default -> d.name().toLowerCase(java.util.Locale.ROOT);
        };
    }

    private static int options(com.mojang.brigadier.context.CommandContext<FabricClientCommandSource> ctx,
                               String path, String... pairs) {
        ctx.getSource().sendFeedback(tagged("§6§7/butcher " + path + " §8- pick one:"));
        for (int i = 0; i + 1 < pairs.length; i += 2) {
            String full = "/butcher " + path + " " + pairs[i];
            Component line = Component.literal("  §e" + pairs[i] + " §8- §7" + pairs[i + 1])
                    .withStyle(st -> st
                            .withClickEvent(new net.minecraft.network.chat.ClickEvent.SuggestCommand(full))
                            .withHoverEvent(new net.minecraft.network.chat.HoverEvent.ShowText(
                                    Component.literal("§7Click to type §f" + full))));
            ctx.getSource().sendFeedback(line);
        }
        return 1;
    }

    /**
     * /butcher test diana: the cutscene alone. The drop is drawn as its real SkyBlock item (see
     * DianaItems), so a test looks exactly as the real thing will.
     */
    private static void testChop(com.butcher.anim.ChopTimeline.Verdict v) {
        openChop(v, null, true);
    }

    private static int testThaw(com.mojang.brigadier.context.CommandContext<FabricClientCommandSource> ctx,
                                VanguardLoot.Tier tier) {
        return testThaw(ctx, tier, null);
    }

    /** As above, but ending on {@code forced} rather than a random item of the tier. */
    private static int testThaw(com.mojang.brigadier.context.CommandContext<FabricClientCommandSource> ctx,
                                VanguardLoot.Tier tier, String forced) {
        CorpseHaul haul = endingCorpse(tier, forced);
        ctx.getSource().sendFeedback(tagged("§6§7test corpse: §f" + haul.describe()));
        injectTest(haul);
        return 1;
    }

    /**
     * A corpse that ends a particular way: commons, then one drop of {@code tier} to finish.
     *
     * The finishing drop is picked at random from everything in that tier, evenly rather than
     * by weight - the point is to see each item the ending can show off, and weighted the
     * Shattered Locket would turn up half as often as the others.
     *
     * @param tier the ending to show; COMMON for an all-commons corpse
     * @param forced the finishing drop, or null for a random one of the tier
     */
    private static CorpseHaul endingCorpse(VanguardLoot.Tier tier, String forced) {
        String best = forced;
        if (best == null && tier != VanguardLoot.Tier.COMMON) {
            java.util.List<VanguardLoot.Entry> pool = new java.util.ArrayList<>();
            for (VanguardLoot.Entry e : VanguardLoot.all()) if (e.tier() == tier) pool.add(e);
            best = pool.get((int) (Math.random() * pool.size())).name();
        }
        java.util.List<CorpseHaul.Drop> drops = new java.util.ArrayList<>();
        String[] commons = {"Glacite Amalgamation", "Suspicious Scrap", "Refined Umber",
                "Blue Goblin Egg", "Flawless Onyx Gemstone", "Refined Tungsten"};
        int rolls = best == null ? 6 : 5;
        for (int i = 0; i < rolls; i++) {
            VanguardLoot.Entry e = VanguardLoot.find(commons[i % commons.length]);
            drops.add(new CorpseHaul.Drop(e, i == 0 ? 4 : (i == 1 ? 16 : 1)));
        }
        if (best != null) drops.add(new CorpseHaul.Drop(VanguardLoot.find(best), 1));
        return new CorpseHaul(drops);
    }

    /** /butcher test vanguard doublelocket / locketx2 / locketdye: commons, then the two jackpots. */
    private static int testDouble(com.mojang.brigadier.context.CommandContext<FabricClientCommandSource> ctx,
                                  String[] jackpots, int[] amounts) {
        CorpseHaul haul = doubleCorpse(jackpots, amounts);
        ctx.getSource().sendFeedback(tagged("§6§7test corpse: §f" + haul.describe() + " §8- the double"));
        injectTest(haul);
        return 1;
    }

    /** A corpse of commons with two jackpots in it, for the double ("Try it" and /butcher test vanguard). */
    private static CorpseHaul doubleCorpse(String[] jackpots, int[] amounts) {
        java.util.List<CorpseHaul.Drop> drops = new java.util.ArrayList<>();
        String[] commons = {"Glacite Amalgamation", "Suspicious Scrap", "Refined Umber", "Flawless Onyx Gemstone"};
        for (int i = 0; i < 6 - jackpots.length; i++) {
            drops.add(new CorpseHaul.Drop(VanguardLoot.find(commons[i % commons.length]), i == 0 ? 4 : 1));
        }
        for (int i = 0; i < jackpots.length; i++) drops.add(new CorpseHaul.Drop(VanguardLoot.find(jackpots[i]), amounts[i]));
        return new CorpseHaul(drops);
    }

    /**
     * A corpse rolled against the real table, for {@code /butcher test vanguard random}.
     *
     * Rolls properly rather than picking a pleasing set: the point of the test command is
     * to see what the animation will actually look like most of the time, and most of the
     * time that is a pile of commons. A version that dealt a legendary every run would
     * make the pacing impossible to judge.
     */
    private static CorpseHaul randomCorpse() {
        int rolls = VanguardLoot.MIN_ROLLS
                + (int) (Math.random() * (VanguardLoot.MAX_ROLLS - VanguardLoot.MIN_ROLLS + 1));
        java.util.List<CorpseHaul.Drop> drops = new java.util.ArrayList<>();
        for (int i = 0; i < rolls; i++) {
            int pick = (int) (Math.random() * VanguardLoot.TOTAL_WEIGHT);
            for (VanguardLoot.Entry entry : VanguardLoot.all()) {
                pick -= entry.weight();
                if (pick < 0) {
                    drops.add(new CorpseHaul.Drop(entry, 1));
                    break;
                }
            }
        }
        return new CorpseHaul(drops);
    }

    /** True while a cleaver cutscene is on screen but still doesn't know what dropped. */
    private static boolean awaitingDrop() {
        return currentScope != null && currentScope.isActive() && !currentScope.isResolved();
    }

    /**
     * Opens the cleaver cutscene the moment a Scatha dies, before anyone knows what
     * it gave up.
     *
     * The drop itself can't be identified that fast. A gemstone - the commonest
     * outcome by far - is only ever inferred from the kill window closing with
     * neither a pet nor a Dwarven O's in the inventory, so waiting for the answer
     * put the cutscene a full two seconds behind the kill. The opening beats are
     * identical whatever dropped, so the screen plays them while the watcher works,
     * and {@link ScopeMinigameScreen#resolve} fills in the outcome before the first
     * cut - the first moment it actually matters.
     */
    private static void openCutsceneOnKill(Minecraft client) {
        if (config.animationMode != AnimationMode.SCOPE) return;   // the guillotine still waits for its result
        long killTime = wormTracker.getLastKillTime();
        if (killTime <= 0 || killTime == lastOpenedKill) return;
        // Claimed even when it can't be shown, so a Scatha that dies while a
        // cutscene is still running is dropped outright rather than queued up and
        // played back once the screen clears.
        lastOpenedKill = killTime;
        if (isAnimationPlaying()) return;
        openScope(client, null, false);
    }

    /**
     * @param deferSetScreen put the screen up on the next tick instead of right now. Needed
     *     only for /butcher test: vanilla closes the chat screen (setScreen(null)) as part of
     *     the same "send chat message" call that runs the command, immediately afterwards,
     *     so a setScreen here would just get stomped back to null by it.
     *     <p>
     *     The kill path must NOT defer: it is already inside the client tick (which does its
     *     own setScreen calls a few lines up), and deferring would leave one frame where the
     *     pre-kill hide has let go - it keys off {@link #isAnimationPlaying()} - but the
     *     cutscene is not on screen yet, flashing the hotbar at the worst possible moment.
     *     <p>
     *     Either way the screen is constructed and claimed as {@link #currentScope} right
     *     here rather than inside the deferred task. A drop can already be sitting in the
     *     watcher's cache when the kill lands (Hypixel hands over the loot before the armor
     *     stand disappears), in which case it resolves later in this very same tick, and
     *     {@link #trigger} has to find this screen waiting for an answer instead of starting
     *     a second cutscene on top of it.
     */
    private static void openScope(Minecraft client, DropResult result, boolean deferSetScreen) {
        openScope(client, result, deferSetScreen, false);
    }

    private static void openScope(Minecraft client, DropResult result, boolean deferSetScreen, boolean test) {
        if (!mayOpen("scatha", test)) return;
        ScopeMinigameScreen screen = new ScopeMinigameScreen(result, test);
        currentScope = screen;
        // Drawn in the HUD (CutsceneHud), never opened as a screen, so the player keeps
        // control - and so nothing can stomp it either, which is what deferring was for.
        com.butcher.render.CutsceneHud.show(screen);
    }

    /**
     * Forces the pre-kill hide on until this time, for {@code /butcher test scatha hide}.
     *
     * The hide only ever fires when a real Scatha is nearby and nearly dead, which makes
     * it the one feature here that cannot be tried out - "/butcher test" conjures a drop,
     * not a worm. So it looked broken to anyone who switched it on and watched nothing
     * happen.
     */
    private static long forceHideUntil = -1;

    /** The pre-kill hide is held off until this time: the watchdog found it stuck, or /butcher stop was used. */
    private static long hideSuppressedUntil = -1;

    // ------------------------------------------------------------------ the fail-safes (see Safety)

    /** A cutscene still up after this long is stuck: the longest ending (the Thaw's Dye, ~20 s) at half speed is 40. */
    static final long WATCHDOG_MS = 90_000;
    /** The pre-kill hide on this long with nothing playing is stuck (a boss parked at low health can do it)... */
    static final long HIDE_STUCK_MS = 45_000;
    /** ...and is then held off this long, the HUD the player's again. */
    static final long HIDE_PAUSE_MS = 60_000;
    private static Object watchedPlay;
    private static long watchedSince = -1, hidingSince = -1;

    /** Whether a cutscene of {@code key} may open: not switched off after errors, and (a real one) not a burst. */
    private static boolean mayOpen(String key, boolean test) {
        if (!Safety.on(key)) {
            decisions.note("§8" + Safety.name(key) + " is switched off after repeated errors - not opened");
            if (test) Safety.say("§c" + Safety.name(key) + " is switched off until you restart the game, after repeated errors.");
            return false;
        }
        return test || Safety.allowOpen(key);
    }

    /** Which animation a cutscene screen belongs to, by the stats' keys. */
    private static String safetyKey(net.minecraft.client.gui.screens.Screen s) {
        if (s instanceof com.butcher.gui.ChopScreen) return "diana";
        if (s instanceof com.butcher.gui.HellionScreen) return "blaze";
        if (s instanceof com.butcher.gui.SeraphScreen) return "seraph";
        if (s instanceof com.butcher.gui.EruptionScreen) return "lava";
        if (s instanceof com.butcher.gui.SlayerScreen sl) return sl.boss().key;
        if (s instanceof com.butcher.gui.ThawScreen) return "vanguard";
        if (s instanceof com.butcher.gui.NucleusScreen) return "nucleus";
        if (s instanceof com.butcher.gui.EggScreen) return "dragon";
        return "scatha";
    }

    /** Every tick: a cutscene that never ends, or a pre-kill hide that never lets go, is ended here. */
    private static void watchdog() {
        long now = System.currentTimeMillis();
        Object playing = com.butcher.render.CutsceneHud.shown();
        if (playing == null && animationManager.isPlaying()) playing = animationManager.getCurrent();
        if (playing == null && isAnimationPlaying()) playing = "a screen that is not drawn";
        if (playing != watchedPlay) {
            watchedPlay = playing;
            watchedSince = now;
        } else if (playing != null && now - watchedSince > WATCHDOG_MS) {
            decisions.note("§cSafety: a cutscene was still up after " + WATCHDOG_MS / 1000 + " s - stopped");
            stopAll(false);
            Safety.say("A cutscene ran for over " + WATCHDOG_MS / 1000 + " s and was stopped. /butcher log has the details.");
            watchedPlay = null;
        }
        if (playing != null || !shouldHidePreKill()) {
            hidingSince = -1;
        } else if (hidingSince < 0) {
            hidingSince = now;
        } else if (now - hidingSince > HIDE_STUCK_MS) {
            hidingSince = -1;
            hideSuppressedUntil = now + HIDE_PAUSE_MS;
            forceHideUntil = -1;
            decisions.note("§eSafety: the pre-kill hide was on for " + HIDE_STUCK_MS / 1000
                    + " s with nothing playing - HUD back for " + HIDE_PAUSE_MS / 1000 + " s");
        }
    }

    /**
     * Ends everything at once and hands the screen back: every cutscene and pop-up, the sound, the hide. Held chat
     * comes back on the next tick by itself (nothing covers it). /butcher stop, the watchdog and Safety.failed.
     * Each step on its own, so one that throws cannot keep the rest up.
     *
     * @param byPlayer /butcher stop: also forgets the corpses waiting their turn
     */
    public static void stopAll(boolean byPlayer) {
        com.butcher.gui.Cutscene c = currentCutscene();
        // The Ledger's secret Health Inspector: the player shut a cutscene down themselves.
        boolean playing = c != null || (currentScope != null && currentScope.isActive()) || thawActive();
        if (byPlayer && playing) quietly(() -> ButcherStats.get().award("house_health_inspector", 0));
        quietly(() -> { if (c != null) c.interrupt(); });
        quietly(() -> {
            if (currentScope != null && currentScope.isActive()) {
                if (!currentScope.isResolved()) {
                    skippedScope = currentScope;
                    skippedScopeAt = System.currentTimeMillis();
                }
                currentScope.onClose();
            }
        });
        quietly(() -> { if (thawActive()) currentThaw.onClose(); });
        quietly(animationManager::stop);
        quietly(com.butcher.render.FinPopup::stop);
        quietly(com.butcher.render.GhostPopup::stop);
        quietly(Popups::stop);
        quietly(com.butcher.render.StampPopup::stop);
        quietly(com.butcher.audio.ButcherAudio::silence);
        quietly(com.butcher.audio.SoundHold::clear);
        quietly(com.butcher.skymaxx.SkyMaxx::standDown);
        quietly(com.butcher.audio.GameMute::restore);
        com.butcher.render.CutsceneHud.clear();
        currentChop = null;
        currentHellion = null;
        currentSeraph = null;
        currentEruption = null;
        currentSlayer = null;
        currentNucleus = null;
        currentEgg = null;
        currentScope = null;
        currentThaw = null;
        hellionKillScreen = seraphKillScreen = lavaKillScreen = null;
        waiting.clear();
        if (byPlayer) thawQueue.clear();
        forceHideUntil = -1;
        hideSuppressedUntil = System.currentTimeMillis() + (byPlayer ? 15_000 : 5_000);
    }

    private static void quietly(Runnable r) {
        try {
            r.run();
        } catch (Throwable t) {
            LOGGER.warn("[Butcher] while stopping", t);
        }
    }

    public static void testPreKillHide(long ms) {
        forceHideUntil = System.currentTimeMillis() + ms;
    }

    /** Whether the Seraph's Glyph runs at all: its own switch, and not while it is under maintenance
     *  ({@link Maintenance#SERAPH}) - then nothing of it is detected, hidden or played for players. */
    static boolean seraphOn() {
        PatternConfig c = config;
        return c != null && c.seraphAnimation && !Maintenance.SERAPH;
    }

    /**
     * Whether dropped items go undrawn (mixin/DroppedItemHideMixin): from a slayer boss's pre-kill hide to the end of
     * its cutscene, so its drop on the floor cannot give the reveal away. Asked per item per frame, so it only reads.
     */
    public static boolean hideDroppedItems() {
        PatternConfig c = config;
        if (c == null) return false;
        if (c.blazeAnimation && (hellionActive() || hellionWatcher.armed())) return true;
        if ((c.revAnimation || c.taraAnimation || c.svenAnimation) && (slayerActive() || revTaraWatcher.armed())) return true;
        return seraphOn() && (seraphActive() || seraphWatcher.armed());
    }

    /** True while the HUD and chat should be hidden: a tracked creature is nearly dead, or the Scatha's
     *  drop-detection window is still open, and the real cutscene hasn't started yet. The hand is never hidden
     *  (the user, 2026-10-27). */
    public static boolean shouldHidePreKill() {
        if (isAnimationPlaying()) return false;
        // The watchdog found it stuck on, or /butcher stop was used: the HUD stays the player's for a while.
        if (System.currentTimeMillis() < hideSuppressedUntil) return false;
        // Diana: a creature that may be ours is nearly dead (DianaWatcher.armed, SkyMaxx's way).
        if (config.dianaAnimation && dianaWatcher.armed()) return true;
        // Hellion: your Demonlord is nearly dead (HellionWatcher.armed, the same rule).
        if (config.blazeAnimation && hellionWatcher.armed()) return true;
        if (seraphOn() && seraphWatcher.armed()) return true;
        if ((config.revAnimation || config.taraAnimation || config.svenAnimation) && revTaraWatcher.armed()) return true;
        // Eruption: a lava creature of yours is nearly dead.
        if (config.lavaAnimation && lavaWatcher.armed()) return true;
        if (System.currentTimeMillis() < forceHideUntil) return true;
        if (config.animationMode == AnimationMode.NONE) return false;
        int threshold = config.hideBelowHp > 0 ? config.hideBelowHp : DEFAULT_HIDE_HP;
        return wormTracker.lowHealthScathaNearby(threshold) || wormTracker.killedRecently(HotbarDropWatcher.KILL_WINDOW_MS);
    }

    /** Plays whichever drop animation is currently active in the /butcher menu (or none). Called both
     *  by the real detectors (worm/hotbar watching) and by the /butcher test commands. */
    public static void trigger(DropResult result) {
        trigger(result, false);
    }

    /**
     * As {@link #trigger}, for {@code /butcher test scatha}: the same cutscene, but nothing it
     * does is counted in the stats. A test is not a kill, and a pet conjured by command used
     * to count towards the real pet total and reset the real dry streak.
     */
    public static void triggerTest(DropResult result) {
        trigger(result, true);
    }

    /** A Scatha run skipped before its drop was known, and when: its drop goes to it, not to a new cutscene. */
    private static ScopeMinigameScreen skippedScope;
    private static long skippedScopeAt;

    private static void trigger(DropResult result, boolean test) {
        Minecraft client = Minecraft.getInstance();
        if (!test && skippedScope != null) {
            ScopeMinigameScreen skipped = skippedScope;
            skippedScope = null;
            if (!skipped.isResolved() && System.currentTimeMillis() - skippedScopeAt < HotbarDropWatcher.KILL_WINDOW_MS + 2_000) {
                skipped.resolveSkipped(result);
                decisions.note("§7Scatha: the skipped run's drop came in - counted, not played");
                if (result != null) {
                    com.google.gson.JsonObject rec = new com.google.gson.JsonObject();
                    rec.addProperty("outcome", result.outcome.name());
                    if (result.rarity != null) rec.addProperty("rarity", result.rarity);
                    rec.addProperty("skipped", true);
                    com.butcher.detect.DropRecorder.record("scatha_kill", rec);
                }
                return;
            }
        }
        if (!test && result != null) {
            com.google.gson.JsonObject rec = new com.google.gson.JsonObject();
            rec.addProperty("outcome", result.outcome.name());
            if (result.rarity != null) rec.addProperty("rarity", result.rarity);
            rec.add("chat", com.butcher.detect.DropRecorder.chatSince(15_000));
            rec.add("decisions", com.butcher.detect.DropRecorder.decisions(25));
            com.butcher.detect.DropRecorder.record("scatha_kill", rec);
        }
        // A cutscene opened by the kill is already on screen waiting to be told what
        // fell - hand it the answer rather than starting a second one over the top.
        // Never a test's: a conjured drop must not become the real kill's outcome.
        if (awaitingDrop()) {
            if (test) return;
            ScopeMinigameScreen waiting = currentScope;
            client.execute(() -> waiting.resolve(result));
            return;
        }
        // A test plays whatever the menu says, even with the cutscene switched off.
        if (test) {
            if (config.animationMode == AnimationMode.GUILLOTINE) animationManager.start(result);
            else openScope(client, result, true, true);
            return;
        }
        switch (config.animationMode) {
            case GUILLOTINE -> animationManager.start(result);
            case SCOPE -> openScope(client, result, true, test);
            case NONE -> { }
        }
    }
}
