package com.butcher.detect;

import com.butcher.render.DropArt;

import java.util.Locale;

/**
 * The fishing drop worth a small pop-up rather than a cutscene (tools/TikiDetectTest). Pure. Sea creature drops come as
 * lava fishing's and the Wiki Tiki's do: {@code RARE DROP! Lucky Clover Core (+157 ✯ Magic Find)} - the item not in
 * brackets. The Titanoboa Shed had one too until 0.4.40 (the user: remove it).
 */
public final class FishingPopupDrops {
    private FishingPopupDrops() {}

    public enum Drop {
        /** Off the Carrot King. Epic. */
        CLOVER("Lucky Clover Core", "PET_ITEM_LUCKY_CLOVER_DROP", "Carrot King", 0xAA00AA, DropArt.model("minecraft:lime_dye"), 0.75f);

        public final String title, id, creature;
        public final int colour;
        public final DropArt art;
        public final float intensity;

        Drop(String title, String id, String creature, int colour, DropArt art, float intensity) {
            this.title = title;
            this.id = id;
            this.creature = creature;
            this.colour = colour;
            this.art = art;
            this.intensity = intensity;
        }
    }

    /** The drop a game line names, or null: any "... DROP!" prefix close to the start, never chat. */
    public static Drop of(String raw) {
        if (raw == null) return null;
        String s = raw.replaceAll("§.", "").trim();
        if (s.contains(": ")) return null;
        int at = s.indexOf("DROP! ");
        if (at < 0 || at > 24) return null;
        String rest = s.substring(at + 6).toLowerCase(Locale.ROOT);
        for (Drop d : Drop.values()) if (rest.startsWith(d.title.toLowerCase(Locale.ROOT))) return d;
        return null;
    }
}
