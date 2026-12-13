package com.butcher.detect;

import com.butcher.anim.SlayerTimeline.Boss;
import com.butcher.anim.SlayerTimeline.Drop;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.component.DataComponents;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.component.CustomData;

import java.util.Locale;

/**
 * Necron's Chest: Floor VII's and Master Mode Floor VII's rare chest drops, played once one is really yours.
 *
 * <ul>
 *   <li><b>Seen</b>: a reward chest's own screen ("Bedrock Chest", "Obsidian Chest" - in the boss room or through
 *       Croesus, the same screen either way) showing one of the drops - by its SkyBlock id, else its name.</li>
 *   <li><b>Claimed</b>: that drop's count in the inventory goes up while the chest is open or within
 *       {@link #CLAIM_MS} after it shut. Looking at a chest and not paying for it never plays; nor does a chest you
 *       could not afford.</li>
 *   <li><b>Played</b>: once no screen is open (Croesus can leave its menu up), up to {@link #WAIT_SCREEN_MS}.</li>
 *   <li><b>Chat</b>: a reward line naming you ("... unlocked Necron's Handle!") plays it too, if the chest did not
 *       already.</li>
 * </ul>
 * Written before any real one was recorded: every decision is narrated into the DecisionLog.
 */
public final class DungeonChestWatcher {

    public interface Listener {
        /** A Floor VII drop of yours, claimed. */
        void claimed(Drop drop, String why);
    }

    static final long CLAIM_MS = 4_000, WAIT_SCREEN_MS = 20_000, SAME_MS = 15_000;

    private final DecisionLog log;
    private final Listener listener;

    public DungeonChestWatcher(DecisionLog log, Listener listener) {
        this.log = log;
        this.listener = listener;
    }

    private Drop shown;
    private int baseline = -1;
    private long closedAt = -1;
    private boolean open;
    private Drop ready;
    private String readyWhy;
    private long readyAt = -1;
    private Drop lastPlayed;
    private long lastPlayedAt = -1;
    /** Whether the last run seen was Master Mode's (see {@link #master()}). */
    private static volatile boolean master;

    /**
     * Whether the run whose chest this is was Master Mode's: last told by the run's own "entered MM The Catacombs,
     * Floor VII!" (or a Floor run's "entered The Catacombs"), or by a Croesus screen naming a Master Mode run. Only
     * dresses the cutscene (Master Mode's dragons behind the room), so a wrong guess costs nothing but the look.
     */
    public static boolean master() {
        return master;
    }

    // ------------------------------------------------------------------ the world

    public void tick(Minecraft mc) {
        long now = System.currentTimeMillis();
        LocalPlayer player = mc.player;
        Screen screen = mc.gui.screen();
        if (player == null) {
            shown = null;
            ready = null;
            return;
        }
        String title = screen == null ? null : screen.getTitle().getString();
        Boolean mm = DungeonDrops.masterOfTitle(title);
        if (mm != null) master = mm;
        boolean chest = screen instanceof AbstractContainerScreen<?> && DungeonDrops.isRewardChest(title);
        if (chest) {
            Drop best = null;
            for (Slot slot : ((AbstractContainerScreen<?>) screen).getMenu().slots) {
                if (slot.container instanceof Inventory) continue;
                ItemStack stack = slot.getItem();
                if (stack == null || stack.isEmpty()) continue;
                Drop d = DungeonDrops.of(idOf(stack), stack.getHoverName().getString());
                if (d != null && (best == null || d.ordinal() > best.ordinal())) best = d;
            }
            if (best != null && best != shown) {
                shown = best;
                baseline = count(player, best);
                log.note("§7Necron: a " + DungeonDrops.plain(title) + " with " + best.title + " in it - playing it if it reaches your inventory");
            }
            open = true;
            closedAt = -1;
        } else if (open) {
            open = false;
            closedAt = now;
        }
        if (shown != null) {
            int n = count(player, shown);
            if (n > baseline) {
                fire(shown, "the " + shown.title + " reached your inventory from the chest", now);
                shown = null;
            } else if (!open && closedAt >= 0 && now - closedAt > CLAIM_MS) {
                log.note("§8Necron: the chest with " + shown.title + " shut without it reaching your inventory - not played");
                shown = null;
            }
        }
        // Played once no screen is up.
        if (ready != null) {
            if (screen == null) {
                Drop d = ready;
                ready = null;
                listener.claimed(d, readyWhy);
            } else if (now - readyAt > WAIT_SCREEN_MS) {
                log.note("§8Necron: a screen stayed open " + WAIT_SCREEN_MS / 1000 + " s after the " + ready.title + " - not played");
                ready = null;
            }
        }
    }

    private void fire(Drop d, String why, long now) {
        if (lastPlayed == d && now - lastPlayedAt < SAME_MS) return;
        lastPlayed = d;
        lastPlayedAt = now;
        log.note("§aNecron: " + why);
        ready = d;
        readyWhy = why;
        readyAt = now;
    }

    // ------------------------------------------------------------------ chat

    public void onChatLine(String text, String self) {
        onChatLine(text, self, System.currentTimeMillis());
    }

    public void onChatLine(String text, String self, long now) {
        Boolean mm = DungeonDrops.masterOfEntry(text);
        if (mm != null) master = mm;
        Drop d = DungeonDrops.ofChat(text, self);
        if (d == null) return;
        fire(d, "a reward line names you with the " + d.title, now);
    }

    /** The pending play (tests): what will open once no screen is up. */
    Drop ready() {
        return ready;
    }

    // ------------------------------------------------------------------ helpers

    private static String idOf(ItemStack stack) {
        CustomData custom = stack.getComponents().get(DataComponents.CUSTOM_DATA);
        if (custom == null) return null;
        CompoundTag tag = custom.copyTag();
        return tag.getString("id").orElse(null);
    }

    private static int count(LocalPlayer player, Drop d) {
        int n = 0;
        var items = player.getInventory().getNonEquipmentItems();
        for (ItemStack stack : items) {
            if (stack == null || stack.isEmpty()) continue;
            if (DungeonDrops.of(idOf(stack), stack.getHoverName().getString()) == d) n += stack.getCount();
        }
        return n;
    }

    /** The pure part: titles, ids, names, chat lines. tools/SlayerTest. */
    public static final class DungeonDrops {
        private DungeonDrops() {}

        public static String plain(String s) {
            return s == null ? "" : s.replaceAll("§.", "").trim();
        }

        /** A reward chest's own screen: "Bedrock Chest", "Obsidian Chest" (or the bare word). */
        public static boolean isRewardChest(String title) {
            return plain(title).matches("^(Bedrock|Obsidian)( Chest)?$");
        }

        /** A run's entry line: "Ricky entered MM The Catacombs, Floor VII!" is Master Mode, without the MM a Floor; else null. */
        public static Boolean masterOfEntry(String text) {
            if (text == null) return null;
            java.util.regex.Matcher m = java.util.regex.Pattern.compile("entered (MM )?The Catacombs, (Floor|Entrance)").matcher(plain(text));
            return m.find() ? m.group(1) != null : null;
        }

        /** A Croesus screen naming a run: "Master Mode The Catacombs" (or "Master Catacombs") is Master Mode, other Catacombs ones not; else null. */
        public static Boolean masterOfTitle(String title) {
            if (title == null) return null;
            String t = plain(title);
            if (!t.contains("Catacombs")) return null;
            return t.contains("Master");
        }

        /** A Floor VII drop by its SkyBlock id, else by its name ("Shiny Necron's Handle" too), or null. */
        public static Drop of(String id, String name) {
            if (id != null) {
                for (Drop d : Drop.values()) {
                    if (d.boss == Boss.NECRON && id.equals(d.priceId)) return d;
                }
            }
            if (name == null) return null;
            String n = plain(name);
            for (Drop d : Drop.values()) {
                if (d.boss != Boss.NECRON) continue;
                // Scrolls are named for their ability alone: only an exact name (a stray "Implosion" in a lore never).
                boolean scroll = d.priceId != null && d.priceId.endsWith("_SCROLL");
                if (scroll ? n.equals(d.title) : n.contains(d.title)) return d;
            }
            return null;
        }

        /**
         * A reward line naming {@code self} with one of the drops ("RARE REWARD! [MVP+] caciula unlocked Necron's
         * Handle!", "... caciula found a Necron Dye in their Bedrock Chest!"), or null - never a line naming someone
         * else, nor one that names nobody.
         */
        public static Drop ofChat(String text, String self) {
            if (text == null || self == null || self.isEmpty()) return null;
            String s = plain(text);
            String l = s.toLowerCase(Locale.ROOT);
            if (!(l.contains("reward") || l.contains("drop!"))) return null;
            if (s.startsWith("Party >") || s.startsWith("Guild >") || s.startsWith("From ") || s.startsWith("To ")) return null;
            int verb = s.indexOf(" unlocked ");
            if (verb < 0) verb = s.indexOf(" found ");
            if (verb < 0) return null;
            String who = s.substring(0, verb).replaceAll("^.*!\\s*", "").replaceAll("\\[[^\\]]*\\]\\s*", "").trim();
            if (!who.equalsIgnoreCase(self)) return null;
            String what = s.substring(verb);
            Drop best = null;
            for (Drop d : Drop.values()) {
                if (d.boss != Boss.NECRON) continue;
                if (what.contains(d.title) && (best == null || d.ordinal() > best.ordinal())) best = d;
            }
            return best;
        }
    }
}
