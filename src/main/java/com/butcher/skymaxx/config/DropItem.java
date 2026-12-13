package com.butcher.skymaxx.config;

/**
 * Every item any of the mod's reveals can hand you, once each.
 *
 * <p>Two of them drop from both creatures - a Bobbin' Scriptures and an Aquamarine Dye come out of a
 * Wiki Tiki and a Titanoboa alike - and each creature still keeps its own count of those, because its
 * reset button only clears its own numbers. This is the list the player sees: one line per item on
 * the Stats tab, and one word per item after {@code /skymaxxdrops add} and {@code remove}.
 */
public enum DropItem {

    TIKI_MASK("mask", "Tiki Mask", "Tiki Masks"),
    TROUBLED_BUBBLE("bubble", "Troubled Bubble", "Troubled Bubbles"),
    CONDENSED_LILY_PAD("lilypad", "Condensed Lily Pad", "Condensed Lily Pads"),
    TITANOBOA_SHED("shed", "Titanoboa Shed", "Titanoboa Sheds"),
    SNAKE_EYES("snakeeyes", "Snake Eyes", "Snake Eyes"),
    BOBBIN_SCRIPTURES("bobbin", "Bobbin' Scriptures", "Bobbin' Scriptures"),
    AQUAMARINE_DYE("aquamarine", "Aquamarine Dye", "Aquamarine Dyes");

    private final String word;
    private final String title;
    private final String plural;

    DropItem(String word, String title, String plural) {
        this.word = word;
        this.title = title;
        this.plural = plural;
    }

    /** What the command calls it: the same word {@code /tikitest} and {@code /boatest} use. */
    public String word() {
        return word;
    }

    /** The item's name, as the game spells it. */
    public String title() {
        return title;
    }

    /** The name for a count of them, as the Stats tab lists it. */
    public String plural() {
        return plural;
    }
}
