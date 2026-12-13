package com.butcher.skymaxx.anim;

import com.butcher.skymaxx.config.TikiConfig;
import com.butcher.skymaxx.detect.DropLines;

/**
 * What the kill actually gave you, which is the only thing the top of the totem is allowed to say.
 *
 * <p>The masks below the crown are rolls. The crown is not: it lands if and only if the game handed
 * you something, so reaching it is the real thing being decided and what it shows is a statement of
 * fact rather than a flourish. This enum is that fact, carried from the item arriving in your
 * inventory all the way to the model the crown of the totem is carved from.
 *
 * <p>Three things vary between one prize and the next, and nothing else does:
 *
 * <ul>
 *   <li><b>Which mask is the crown.</b> Usually the fourth, and for a Bobbin' Scriptures the third -
 *       see {@link #crownTier()}. Every mask up to it is forced to land, and the run ends there.</li>
 *   <li><b>What is carved into it.</b> {@link #faceAsset()} names the model whose carved face the
 *       crown reads instead of its own. Null for a Tiki Mask, which is the tiki it always was.</li>
 *   <li><b>How big the ending is.</b> {@link #celebration()} scales the halo, the pulse of light up
 *       the totem, the payout and how long the whole thing lingers.</li>
 * </ul>
 *
 * <p>The stamp is separate from all of it, and it belongs to whichever prize it names: it prints a
 * count of <em>that</em> item, so it can only be printed for a prize the mod keeps a lifetime count
 * of, and the number under it has to be that count rather than a decoration.
 */
public enum Prize implements DropLines.Named {

    /** Nothing dropped. The crown cannot land, and the run ends on bare timber however far it got. */
    NONE(3, null, false, 0.0F, null),

    /**
     * A Bobbin' Scriptures, and the only prize whose crown is not the fourth mask.
     *
     * <p>Two masks, and then the <em>third</em> turns to show the scriptures and the run is over -
     * the fourth is never asked. Up to that moment it is indistinguishable from the near miss, which
     * is the whole point: a run that ends early must not be readable as one until it ends.
     *
     * <p>The ending is deliberately smaller than the others. It is a rare drop and it gets a halo, a
     * pulse and a payout like anything else that reaches a crown - just less of each.
     */
    BOBBIN(2, "bobbin", false, 0.6F, "§9Bobbin' Scriptures§1!"),

    /**
     * A Troubled Bubble. Three masks and then the bubble's face on the crown, with the same halo,
     * the same pulse and the same pull back to show the whole totem - and no stamp.
     */
    BUBBLE(3, "bubble", false, 1.0F, "§bTroubled Bubble§3!"),

    /** A Tiki Mask. The full totem, the golden halo, and the stamp with the number rolling up. */
    MASK(3, null, false, 1.0F, null),

    /**
     * An Aquamarine Dye. The Troubled Bubble's ending exactly, with one difference: the light is the
     * dye's own colour rather than the totem's gold. See {@link #tintedHalo()}.
     *
     * <p>Last, and therefore the best of them by {@link #rank()}, because it is the rarest thing a
     * Wiki Tiki can hand you by a very wide margin.
     */
    AQUAMARINE(3, "aquamarine", true, 1.0F, "§bAquamarine Dye§3!");

    private final int crownTier;
    private final String faceAsset;
    private final boolean tintedHalo;
    private final float celebration;
    private final String announcement;

    Prize(int crownTier, String faceAsset, boolean tintedHalo, float celebration,
          String announcement) {
        this.crownTier = crownTier;
        this.faceAsset = faceAsset;
        this.tintedHalo = tintedHalo;
        this.celebration = celebration;
        this.announcement = announcement;
    }

    /**
     * The names this prize is recognised by in chat, from the config.
     *
     * <p>{@link DropLines.Named}, so the one chat matcher in the mod can read a line for these
     * prizes without knowing whose they are.
     */
    @Override
    public String configuredNames(TikiConfig cfg) {
        return switch (this) {
            case MASK -> cfg.dropItemName;
            case BUBBLE -> cfg.bubbleItemName;
            case AQUAMARINE -> cfg.aquamarineItemName;
            case BOBBIN -> cfg.bobbinItemName;
            default -> null;
        };
    }

    /** True when the game gave you something, whatever it was: the crown is forced to land. */
    public boolean dropped() {
        return this != NONE;
    }

    /**
     * How often a Wiki Tiki drops this, per the SkyBlock wiki, before magic find: Bobbin' Scriptures 1%,
     * Troubled Bubble 0.2%, Tiki Mask 0.1%, Aquamarine Dye one in fifty thousand. Only
     * {@code /tikipreview} reads it - it rolls each one on its own, the way the game does - and nothing
     * about a real reveal depends on it.
     */
    public double dropRate() {
        return switch (this) {
            case BOBBIN -> 0.01;
            case BUBBLE -> 0.002;
            case MASK -> 0.001;
            case AQUAMARINE -> 1.0 / 50_000.0;
            default -> 0.0;
        };
    }

    /**
     * How this prize ranks against another, for a kill that dropped more than one thing.
     *
     * <p>A Wiki Tiki rolls its rare drops independently, so one kill can announce two of these, and
     * the totem can only say one thing. It says the best of them: declaration order, rarest last, so
     * a kill that gave you a Bobbin' Scriptures <em>and</em> an Aquamarine Dye is a dye - and the news
     * can only ever be raised, never walked back, whichever order the lines arrive in.
     */
    @Override
    public int rank() {
        return ordinal();
    }

    /** The better of two prizes, treating null as nothing. */
    public static Prize best(Prize a, Prize b) {
        if (a == null) {
            return b == null ? NONE : b;
        }
        if (b == null) {
            return a;
        }
        return b.rank() > a.rank() ? b : a;
    }

    /**
     * Whether this prize prints a stamp afterwards, with how many of them you have under it.
     *
     * <p>Three of the four do. A stamp is a count of <em>that item</em> - the caption says which -
     * so every prize the mod keeps its own lifetime counter for can have one, and the three that
     * finish on the totem's full ending are the three that get one.
     *
     * <p>A Bobbin' Scriptures does not. Its crown is the third mask and its whole ending is written
     * smaller on purpose; a stamp on it would be the largest thing in the smallest ending.
     */
    public boolean stamps() {
        return this == MASK || this == BUBBLE || this == AQUAMARINE;
    }

    /** The item's name, as the stamp's caption prints it. */
    public String title() {
        return switch (this) {
            case MASK -> "Tiki Mask";
            case BUBBLE -> "Troubled Bubble";
            case AQUAMARINE -> "Aquamarine Dye";
            case BOBBIN -> "Bobbin' Scriptures";
            default -> "";
        };
    }

    /**
     * Which mask carries the answer, counting from the foot of the totem.
     *
     * <p>Every mask up to and including this one lands on a drop, the animation ends the moment this
     * one has landed, and this is the mask {@link #faceAsset()} is carved into. {@link #NONE} names
     * the fourth like everything else, because a run that is not going anywhere still has to climb
     * as far as it can before it stops.
     */
    public int crownTier() {
        return crownTier;
    }

    /** How tall the totem gets on this prize: the crown and everything under it. */
    public int tiers() {
        return crownTier + 1;
    }

    /**
     * The model whose carved face the crown reads instead of its own, or null to leave it a tiki.
     *
     * <p>Names a {@code .gltf} beside the tiers - see {@code TikiAssets} - and it is the <em>face</em>
     * that is borrowed, never the geometry. Drawing the prize itself up there looks better as an
     * object and gives the game away: the crown is on screen while the mask below it is still
     * turning, and a shape that is not a mask is legible from across the room.
     */
    public String faceAsset() {
        return faceAsset;
    }

    /**
     * Whether the light takes its colour from the prize rather than from the totem's gold.
     *
     * <p>The halo behind the crown, the gilding on the crown itself and the pulse that runs up the
     * totem all read one tint, and for a dye that tint is the dye. The colour is taken from the
     * carved face of the prize's own model rather than written down here, so repainting the art
     * repaints the light with it.
     */
    public boolean tintedHalo() {
        return tintedHalo;
    }

    /**
     * How big the ending is, 1 for the full payout.
     *
     * <p>Scales the halo, the pulse, the fanfare and how long the outro holds. Not a measure of how
     * good the drop is - it is how much room the animation takes to say so.
     */
    public float celebration() {
        return celebration;
    }

    /**
     * The chat line for this prize, already coloured, or null when there is nothing to say that the
     * caller does not say better - a Tiki Mask carries its number, and nothing dropped is not news.
     */
    public String announcement() {
        return announcement;
    }
}
