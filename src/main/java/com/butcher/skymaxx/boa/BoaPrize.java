package com.butcher.skymaxx.boa;

import com.butcher.skymaxx.config.TikiConfig;
import com.butcher.skymaxx.detect.DropLines;

/**
 * What a Titanoboa actually gave you, and so how far down the snake the rifle is allowed to shoot.
 *
 * <p>The snake is five segments long - four of body and then the head - and it is shot from the tail
 * forward. <b>How many of those segments can go is the prize's business and nothing else's</b>:
 *
 * <ul>
 *   <li><b>Nothing</b> - up to all four body segments, and never the head. The fourth one goes empty
 *       and the head is left standing, which is the near miss.</li>
 *   <li><b>A Condensed Lily Pad or a Bobbin' Scriptures</b> - exactly four. The item is inside the
 *       fourth segment, the one right behind the head, and the run ends when it falls out.</li>
 *   <li><b>A Titanoboa Shed, Snake Eyes or an Aquamarine Dye</b> - all five. The fourth segment
 *       goes empty like any other, and then the head explodes with the item inside it.</li>
 * </ul>
 *
 * <p>So the fourth segment going empty is a real fork in the road rather than a tease: from that
 * moment the run is either going nowhere or going all the way, and only the head knows which.
 *
 * <p>{@link #rank} is the order the reveal shows two drops from one kill in, best last - and it is the
 * user's order (2026-09-21), not the rarest-last of the declarations: Aquamarine Dye, then Titanoboa
 * Shed, then Snake Eyes, then Condensed Lily Pad, then Bobbin' Scriptures. {@link #best} keeps the
 * better of two whichever arrives first.
 */
public enum BoaPrize implements DropLines.Named {

    /** Nothing dropped. The head cannot be shot. */
    NONE(0, null, null, 0.0F, 0),

    /** A Condensed Lily Pad. About one percent, and it lives in the fourth segment. */
    LILY_PAD(4, "condensedlilypad", "§aCondensed Lily Pad§2!", 0.55F, 2),

    /** A Bobbin' Scriptures. The other one-percent drop, and the same place; below the Lily Pad. */
    BOBBIN(4, "bobbinscriptures", "§9Bobbin' Scriptures§1!", 0.60F, 1),

    /**
     * A Titanoboa Shed. About one in five hundred, and the first of the three the head can hold - and
     * shown over Snake Eyes when both come out of one kill.
     */
    SHED(5, "titanoboashed", "§5Titanoboa Shed§8!", 0.90F, 4),

    /** Snake Eyes. About one in nine hundred. */
    SNAKE_EYES(5, "snakeeyes", "§dSnake Eyes§5!", 0.95F, 3),

    /**
     * An Aquamarine Dye. One in fifty thousand, by a very wide margin the rarest thing a Titanoboa
     * can hand you, and over everything else.
     */
    AQUAMARINE(5, "aquamarinedye", "§bAquamarine Dye§3!", 1.0F, 5);

    /** Segments in the snake: four of body and the head. */
    public static final int SEGMENTS = 5;

    private final int segments;
    private final String model;
    private final String announcement;
    private final float celebration;
    private final int rank;

    BoaPrize(int segments, String model, String announcement, float celebration, int rank) {
        this.segments = segments;
        this.model = model;
        this.announcement = announcement;
        this.celebration = celebration;
        this.rank = rank;
    }

    /** True when the game gave you something. */
    public boolean dropped() {
        return this != NONE;
    }

    /**
     * How often a Titanoboa drops this, before magic find - the same figures {@code BoaOdds} balances the
     * chamber against: Lily Pad and Bobbin' Scriptures 1% each, Shed 0.2%, Snake Eyes 0.11%, Aquamarine
     * Dye one in fifty thousand. Only {@code /boapreview} reads it, rolling each one on its own.
     */
    public double dropRate() {
        return switch (this) {
            case LILY_PAD, BOBBIN -> 0.01;
            case SHED -> 0.002;
            case SNAKE_EYES -> 0.0011;
            case AQUAMARINE -> 1.0 / 50_000.0;
            default -> 0.0;
        };
    }

    /**
     * How many segments this prize shoots off: 0 for nothing (as many as the bullets manage, short of
     * the head), 4 for the two common drops and 5 for the three rare ones.
     */
    public int segments() {
        return segments;
    }

    /** True for the three that live in the head. */
    public boolean inHead() {
        return segments == SEGMENTS;
    }

    /** The model this prize is revealed as, under {@code assets/butcher/skymaxx/models/boa/}. */
    public String model() {
        return model;
    }

    /** The chat line for this prize, already coloured, or null when there is nothing to say. */
    public String announcement() {
        return announcement;
    }

    /**
     * How big the ending is, 0 to 1. The two common drops get a real ending and a smaller one; the
     * three in the head get the explosion and a payout sized to how rare they are.
     */
    public float celebration() {
        return celebration;
    }

    /**
     * Whether this prize prints a stamp afterwards, with how many of them you have under it.
     *
     * <p>The three that live in the head. A stamp is a count of <em>that item</em> - the caption
     * says which - so anything the mod keeps a lifetime count of can have one, and the three the
     * head can hold are the three whose ending is big enough to carry it.
     *
     * <p>The two in the fourth segment do not. Their ending is the item coming out of the steam and
     * that is the whole of it; a stamp on top would be a second, louder ending after the real one.
     */
    public boolean stamps() {
        return this == SHED || this == SNAKE_EYES || this == AQUAMARINE;
    }

    /** The item's name as the reveal prints it. */
    public String title() {
        return switch (this) {
            case LILY_PAD -> "Condensed Lily Pad";
            case BOBBIN -> "Bobbin' Scriptures";
            case SHED -> "Titanoboa Shed";
            case SNAKE_EYES -> "Snake Eyes";
            case AQUAMARINE -> "Aquamarine Dye";
            default -> "";
        };
    }

    /**
     * The names this prize is recognised by in chat.
     *
     * <p>A Bobbin' Scriptures and an Aquamarine Dye read the same fields the totem does: an item is the
     * same item whatever killed it, and two spellings of one name in one config file is a config file
     * where one of them is wrong.
     *
     * <p><b>{@code Condensed Lily Pad} is not {@code Enchanted Lily Pad}</b>, which a Titanoboa drops
     * several of on every kill. Matching is on the whole name, so the common one cannot fire the rare
     * one's reveal - but it is the near miss to watch for if this field is ever edited.
     */
    @Override
    public String configuredNames(TikiConfig cfg) {
        return switch (this) {
            case LILY_PAD -> cfg.lilyPadItemName;
            case BOBBIN -> cfg.bobbinItemName;
            case SHED -> cfg.shedItemName;
            case SNAKE_EYES -> cfg.snakeEyesItemName;
            case AQUAMARINE -> cfg.aquamarineItemName;
            default -> null;
        };
    }

    /**
     * Which of two drops from one kill is shown: the higher. Dye 5, Shed 4, Snake Eyes 3, Lily Pad 2,
     * Bobbin' Scriptures 1 - the user's order, 2026-09-21.
     */
    @Override
    public int rank() {
        return rank;
    }

    /** The better of two prizes, treating null as nothing. */
    public static BoaPrize best(BoaPrize a, BoaPrize b) {
        if (a == null) {
            return b == null ? NONE : b;
        }
        if (b == null) {
            return a;
        }
        return b.rank() > a.rank() ? b : a;
    }

    /** Looks a prize up by its model name or its enum name, for the preview command. */
    public static BoaPrize byName(String name) {
        if (name == null) {
            return null;
        }
        String key = name.trim().toLowerCase(java.util.Locale.ROOT).replace("_", "");
        for (BoaPrize prize : values()) {
            if (prize.name().toLowerCase(java.util.Locale.ROOT).replace("_", "").equals(key)
                    || (prize.model != null && prize.model.equals(key))) {
                return prize;
            }
        }
        return switch (key) {
            case "lilypad" -> LILY_PAD;
            case "bobbin" -> BOBBIN;
            case "shed" -> SHED;
            case "aquamarine", "dye" -> AQUAMARINE;
            default -> null;
        };
    }
}
