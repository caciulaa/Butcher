package com.butcher.skymaxx.detect;

import com.butcher.skymaxx.SkyMaxx;
import com.butcher.skymaxx.config.TikiConfig;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.component.DataComponents;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.HoverEvent;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.inventory.CraftingContainer;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.component.CustomData;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Watches the player's own inventory - and their sacks - for items arriving.
 *
 * <p>This is where every drop the mod believes comes from. A reveal used to be started by a chat line
 * naming the item, and a chat line has no owner: a party member's drop relayed by a mod, someone else
 * announcing theirs, or a player typing the name all looked the same as the game telling you. An item
 * landing in your own inventory cannot be anybody else's. So the count of every item you carry is
 * taken each tick and compared with the last one ({@link InventoryDiff}), and what went up is handed
 * to the two creature detectors - which then decide whether a Wiki Tiki or a Titanoboa had just died
 * next to you. Nothing here starts a reveal on its own.
 *
 * <h2>What is counted</h2>
 *
 * <p>Everything the player is holding onto: the inventory with the armour and off hand, the stack on
 * the cursor, and the crafting grid in the inventory screen. Counting those together is what makes
 * sorting your own inventory invisible - an item moved from a slot to the cursor to another slot
 * never changed the total.
 *
 * <h2>When nothing is believed</h2>
 *
 * <ul>
 *   <li>While any container other than your own inventory is open - a chest, the auction house, a
 *       trade, a SkyBlock menu - and for {@link #AFTER_CONTAINER_MS} after it closes. Items move
 *       between that container and your inventory, and none of that is a drop.</li>
 *   <li>For {@link #AFTER_WORLD_SWITCH_MS} after joining, warping or changing islands, while the
 *       server sends the whole inventory again.</li>
 * </ul>
 *
 * <h2>Sacks</h2>
 *
 * <p>A few drops skip the inventory: a Condensed Lily Pad goes straight into a Large Enchanted
 * Fishing Sack when you own one. Hypixel reports that with a {@code [Sacks]} line whose item list is
 * in the hover text, which a player cannot fake, so those are read too - flagged as coming from a
 * sack, because the report can arrive many seconds after the kill.
 */
public final class InventoryWatch {

    /** After a container closes, how long the inventory is still settling. */
    public static final long AFTER_CONTAINER_MS = 1_500L;

    /** After a world switch, how long the server may still be resending the inventory. */
    public static final long AFTER_WORLD_SWITCH_MS = 3_000L;

    /** How many recent arrivals {@code /skymaxx droplog} can print. */
    private static final int LOG_LINES = 30;

    /** An item arrived. */
    public interface Listener {
        /**
         * @param name   the item's display name, formatting stripped
         * @param id     its SkyBlock id, or empty when it has none
         * @param count  how many arrived
         * @param viaSack true when it went into a sack rather than the inventory, reported late
         */
        void onItemGained(String name, String id, int count, boolean viaSack);
    }

    private final TikiConfig cfg;
    private final List<Listener> listeners = new ArrayList<>();
    private final InventoryDiff diff = new InventoryDiff();
    private final Map<InventoryDiff.Item, Integer> counts = new HashMap<>();
    private final ArrayDeque<String> recent = new ArrayDeque<>();

    private Object lastLevel;
    private Object lastPlayer;
    private long quietUntilMs;

    public InventoryWatch(TikiConfig cfg) {
        this.cfg = cfg;
    }

    public void listen(Listener listener) {
        listeners.add(listener);
    }

    /** Called every client tick, before the detectors tick. */
    public void tick(Minecraft mc) {
        LocalPlayer player = mc.player;
        if (mc.level == null || player == null) {
            reset();
            return;
        }
        long now = System.currentTimeMillis();
        if (mc.level != lastLevel || player != lastPlayer) {
            lastLevel = mc.level;
            lastPlayer = player;
            quietUntilMs = Math.max(quietUntilMs, now + AFTER_WORLD_SWITCH_MS);
        }
        boolean ownInventory = player.containerMenu == player.inventoryMenu;
        if (!ownInventory) {
            quietUntilMs = Math.max(quietUntilMs, now + AFTER_CONTAINER_MS);
        }

        counts.clear();
        Inventory inventory = player.getInventory();
        for (int i = 0; i < inventory.getContainerSize(); i++) {
            add(inventory.getItem(i));
        }
        if (ownInventory) {
            add(player.inventoryMenu.getCarried());
            CraftingContainer grid = player.inventoryMenu.getCraftSlots();
            for (int i = 0; i < grid.getContainerSize(); i++) {
                add(grid.getItem(i));
            }
        }

        for (InventoryDiff.Gain gain : diff.update(counts, now, now < quietUntilMs)) {
            report(gain.item().name(), gain.item().id(), gain.count(), false);
        }
    }

    private void add(ItemStack stack) {
        if (stack == null || stack.isEmpty()) {
            return;
        }
        String name = DropLines.stripFormatting(stack.getHoverName().getString()).trim();
        String id = "";
        CustomData data = stack.get(DataComponents.CUSTOM_DATA);
        if (data != null) {
            id = data.copyTag().getStringOr("id", "");
        }
        counts.merge(new InventoryDiff.Item(name, id), stack.getCount(), Integer::sum);
    }

    /**
     * A system chat line. Only a {@code [Sacks]} report is read, and only its hover text.
     *
     * @param overlay true for the action bar, which never carries one
     */
    public void onChat(Component message, boolean overlay) {
        if (overlay || message == null) {
            return;
        }
        String line = DropLines.stripFormatting(message.getString()).trim();
        if (!DropLines.isSackReport(line)) {
            return;
        }
        // One tooltip can hang off several styled pieces of the same words; each is read once.
        Set<String> tooltips = new LinkedHashSet<>();
        for (Component part : message.toFlatList()) {
            if (part.getStyle().getHoverEvent() instanceof HoverEvent.ShowText text) {
                tooltips.add(DropLines.stripFormatting(text.value().getString()));
            }
        }
        for (String tooltip : tooltips) {
            for (DropLines.Added added : DropLines.sackAdditions(tooltip)) {
                report(added.name(), "", added.count(), true);
            }
        }
    }

    private void report(String name, String id, int count, boolean viaSack) {
        remember("§a+" + count + " §f" + name + (id.isEmpty() ? "" : " §8" + id)
                + (viaSack ? " §7(sack)" : ""));
        if (cfg.debug) {
            SkyMaxx.LOGGER.info("[SkyMaxx] +{} {} {}{}", count, name, id,
                    viaSack ? " (sack)" : "");
        }
        for (Listener listener : listeners) {
            listener.onItemGained(name, id, count, viaSack);
        }
    }

    private void remember(String line) {
        recent.addLast(line);
        while (recent.size() > LOG_LINES) {
            recent.removeFirst();
        }
    }

    /** The last few arrivals, oldest first, for {@code /skymaxx droplog}. */
    public List<String> recentGains() {
        return new ArrayList<>(recent);
    }

    /** Leaving the world: the next inventory seen is a baseline. */
    public void reset() {
        diff.reset();
        counts.clear();
        lastLevel = null;
        lastPlayer = null;
        quietUntilMs = 0L;
    }
}
