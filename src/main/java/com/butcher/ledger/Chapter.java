package com.butcher.ledger;

/**
 * The Ledger's chapters, one per animation and one for the House (what crosses them), in the book's order.
 * {@code colour} is the animation's own menu colour (the divider tab); {@code ink} a darker one that reads on the
 * cream page (the stamps). {@code icon} is a vanilla item's registry path.
 */
public enum Chapter {
    HOUSE("The House", "Every animation", 0xFFE8B04A, 0xFF9A6A18, "gold_nugget"),
    SCATHA("Scatha", "The Cleaver", 0xFFB27BE6, 0xFF6A3FA0, "amethyst_shard"),
    VANGUARD("Vanguard", "The Thaw", 0xFF72C6F2, 0xFF2F7FB0, "blue_ice"),
    DIANA("Diana", "The Chopping Block", 0xFFE4573F, 0xFFA8301E, "golden_shovel"),
    HELLION("Hellion", "Inferno Demonlord IV", 0xFFFFA238, 0xFFB8601A, "blaze_rod"),
    ERUPTION("Eruption", "Lava fishing", 0xFFFF8C2E, 0xFFA8381A, "magma_cream"),
    FIN("Fin", "Fishing Festival", 0xFF3FB0D0, 0xFF1F7896, "tropical_fish"),
    WISP("Wisp", "Dwarven Mines Ghosts", 0xFFA9E4EE, 0xFF3E8C9A, "ghast_tear"),
    SERAPH("The Seraph", "Voidgloom Seraph IV", 0xFFA36BF5, 0xFF6A3CB0, "ender_pearl"),
    // Added 2026-10-26, after the rest so no older chapter's stamps change shape (StampArt.shape reads the ordinal).
    REVENANT("The Grave", "Revenant Horror V", 0xFF7FA05A, 0xFF46682A, "zombie_head"),
    TARANTULA("The Cocoon", "Tarantula Broodfather V", 0xFFB0283C, 0xFF7A1424, "string"),
    GARDEN("The Garden", "Crop Fever and visitors", 0xFF7CCB4A, 0xFF3E7A1E, "wheat"),
    AUTOMATON("The Automaton", "Precursor Remnants", 0xFFC9A43A, 0xFF85661A, "comparator"),
    EYE("Summoning Eye", "Special Zealots", 0xFFC35BFF, 0xFF7A2CB0, "ender_eye"),
    // Added 2026-11-01 for the launch, last for the same reason; its tab goes on the right with the 2026-10-26 five.
    NUCLEUS("Crystal Nucleus", "The Vault and the Gauntlet", 0xFFE86FB4, 0xFF9A3A72, "head:nucleus:AMETHYST_CRYSTAL"),
    // Added 2026-11-13 (the user), last again: water fishing's two (SkyMaxx's, merged) and the Ender Dragons.
    TIKI("Wiki Tiki", "The Totem", 0xFFD9923A, 0xFF8F5A1A, "jungle_log"),
    TITANOBOA("Titanoboa", "The Rifle", 0xFF3FA36B, 0xFF1F6A3E, "mangrove_roots"),
    DRAGON("Ender Dragons", "The Egg", 0xFF8A6CFF, 0xFF4A2CB0, "dragon_egg"),
    // Added 2026-12-13 (the user), last again: the Hunt (Sven Packmaster V) and Necron's Chest.
    SVEN("The Hunt", "Sven Packmaster V", 0xFFB8C8E8, 0xFF3E5482, "bone"),
    NECRON("Necron's Chest", "Floor VII", 0xFFB05CFF, 0xFF6A2AA8, "chest");

    /**
     * The book's order: the first nine down the left edge, the ones added since (2026-10-26 on) down the right. A
     * chapter whose animation is not shown to players ({@link #shown()}) is left out.
     */
    public static final java.util.List<Chapter> BOOK = java.util.Arrays.stream(values()).filter(Chapter::shown).toList();

    /** Whether players see this chapter at all: the Ender Dragons' waits for its detection ({@link com.butcher.Maintenance#DRAGON}). */
    public boolean shown() {
        return !(this == DRAGON && com.butcher.Maintenance.DRAGON);
    }

    /** This chapter's place in {@link #BOOK}. */
    public int place() {
        return BOOK.indexOf(this);
    }

    /** Whether its divider tab is on the book's left edge (the user: the old ones there, the new ones on the right). */
    public boolean leftTab() {
        return ordinal() <= SERAPH.ordinal();
    }

    public final String title, subtitle, icon;
    public final int colour, ink;

    Chapter(String title, String subtitle, int colour, int ink, String icon) {
        this.title = title;
        this.subtitle = subtitle;
        this.colour = colour;
        this.ink = ink;
        this.icon = icon;
    }
}
