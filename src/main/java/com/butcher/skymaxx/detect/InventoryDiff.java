package com.butcher.skymaxx.detect;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Turns snapshots of the player's own inventory into "these items just arrived".
 *
 * <p>Free of Minecraft so it can be run offline against the situations that fool a naive diff - see
 * {@code tools/TestDrops}. {@link InventoryWatch} counts the items; this decides what counts as new.
 *
 * <h2>How it avoids lying</h2>
 *
 * <p>It is the idea the established SkyBlock mods track items with (SkyHanni's inventory tracking is
 * built on it): compare <b>totals per item</b>, not slots, and refuse to believe changes made while
 * something else is moving items around. Three things follow from that.
 *
 * <ul>
 *   <li><b>Totals, not slots.</b> Moving a stack to another slot, splitting it, putting it on the
 *       cursor or into the crafting grid changes nothing, because the watcher counts all of those
 *       places together.</li>
 *   <li><b>Quiet periods are baselines.</b> While a chest, a trade, the auction house or any other
 *       container is open, and for a moment after a world switch, whatever the inventory does is
 *       taken as the new starting point and never reported. Taking a Tiki Mask out of a chest is not
 *       being given one.</li>
 *   <li><b>A recent high is remembered.</b> Throwing an item on the floor and picking it back up
 *       takes the count down and back up again. An item only counts as arriving if the total goes
 *       above the highest it has been in the last {@link #PEAK_MEMORY_MS} milliseconds.</li>
 * </ul>
 */
public final class InventoryDiff {

    /** How long a count that went down is still remembered as what the player already had. */
    public static final long PEAK_MEMORY_MS = 20_000L;

    /**
     * One kind of item: what it is called and its SkyBlock id, which may be empty.
     *
     * <p>Two stacks are the same item when they share an id, whatever their names say - SkyBlock
     * rewrites names on some items as they change, and a new name on an item you already had must
     * not read as one arriving. Only an item without an id is told apart by its name.
     */
    public record Item(String name, String id) {

        private String key() {
            return id == null || id.isEmpty() ? "name:" + name : "id:" + id;
        }

        @Override
        public boolean equals(Object other) {
            return other instanceof Item item && key().equals(item.key());
        }

        @Override
        public int hashCode() {
            return key().hashCode();
        }
    }

    /** Some of one item that arrived. */
    public record Gain(Item item, int count) {
    }

    private record Peak(int count, long atMs) {
    }

    private final Map<Item, Integer> last = new HashMap<>();
    private final Map<Item, Peak> peaks = new HashMap<>();
    private boolean primed;

    /** Forgets everything. The next snapshot is a baseline and reports nothing. */
    public void reset() {
        last.clear();
        peaks.clear();
        primed = false;
    }

    /**
     * Takes a snapshot and says what arrived since the last one.
     *
     * @param counts every item in the player's own inventory, with how many of it there are
     * @param nowMs  the clock, for how long a high is remembered
     * @param quiet  true while changes cannot be trusted; the snapshot becomes the baseline
     * @return what arrived, empty when nothing did or when this snapshot could not be trusted
     */
    public List<Gain> update(Map<Item, Integer> counts, long nowMs, boolean quiet) {
        List<Gain> gains = new ArrayList<>();
        if (!primed || quiet) {
            last.clear();
            last.putAll(counts);
            peaks.clear();
            for (Map.Entry<Item, Integer> entry : counts.entrySet()) {
                peaks.put(entry.getKey(), new Peak(entry.getValue(), nowMs));
            }
            primed = true;
            return gains;
        }

        Set<Item> seen = new HashSet<>(counts.keySet());
        seen.addAll(last.keySet());
        seen.addAll(peaks.keySet());
        for (Item item : seen) {
            int now = counts.getOrDefault(item, 0);
            int before = last.getOrDefault(item, 0);
            Peak peak = peaks.get(item);
            if (peak != null && nowMs - peak.atMs() > PEAK_MEMORY_MS) {
                peak = null;
            }
            int high = Math.max(before, peak == null ? 0 : peak.count());
            if (now > high) {
                gains.add(new Gain(item, now - high));
            }
            if (peak == null || now >= peak.count()) {
                if (now > 0) {
                    peaks.put(item, new Peak(now, nowMs));
                } else {
                    peaks.remove(item);
                }
            } else {
                peaks.put(item, peak);
            }
        }
        last.clear();
        last.putAll(counts);
        return gains;
    }
}
