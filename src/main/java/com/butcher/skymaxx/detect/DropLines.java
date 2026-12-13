package com.butcher.skymaxx.detect;

import com.butcher.skymaxx.anim.Prize;
import com.butcher.skymaxx.config.TikiConfig;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Decides which prize an item is, from the item itself.
 *
 * <p>Deliberately free of Minecraft imports, like the model and projection code, so the whole of it
 * can be run against a table of real item names outside the game - see {@code tools/TestDrops}. The
 * drops it has to recognise are things you see a handful of times a year, so it <b>cannot be tested
 * by playing</b>.
 *
 * <h2>Why items, and not chat</h2>
 *
 * <p>This used to read chat lines, and a chat line says nothing about <em>whose</em> drop it is.
 * Hypixel sends other players' messages through the same channel as its own, and a line that names
 * a Titanoboa Shed started a reveal whether it was the game telling you, somebody announcing theirs,
 * or a mod relaying a party member's drop. No list of wordings closes that hole. An item arriving in
 * <b>your own inventory</b> does: nobody else's drop can put anything there. The detector then asks
 * the same question the chat reader always had to - did one of these creatures just die next to you -
 * and nothing else can start a reveal. See {@link InventoryWatch} for where the items come from.
 *
 * <h2>Matching ignores punctuation</h2>
 *
 * <p>The item really is a <b>Bobbin' Scriptures</b>, with an apostrophe. The first build of this
 * looked for "Bobbin Scriptures" without one and therefore never fired, ever, silently. An
 * apostrophe is exactly the character that arrives as a different codepoint from the one somebody
 * typed - a straight quote, a curly quote, or nothing - so both sides are reduced to their letters
 * and digits before they are compared, which makes that entire class of mistake impossible in either
 * direction. It costs nothing: no two of these item names differ only by their punctuation.
 *
 * <p>The SkyBlock item id is tried as well, squashed the same way, so {@code TITANOBOA_SHED} is a
 * Titanoboa Shed even if its display name ever grows a prefix. An id can only ever match exactly.
 */
public final class DropLines {

    private DropLines() {
    }

    /**
     * Implemented by a prize enum so this class can read items for it.
     *
     * <p>Generic so that a second creature's drop table is read by this same matcher rather than by
     * a copy of it. All a prize has to supply is what it is called and how rare it is.
     */
    public interface Named {

        /**
         * The comma separated names configured for this prize, or null when it has none.
         *
         * <p>Taken from the config rather than from the enum so an item that gets renamed can be
         * caught by editing a file rather than by waiting for a build.
         */
        String configuredNames(TikiConfig cfg);

        /** How rare this is. When one item names two prizes, the higher number wins. */
        int rank();
    }

    /**
     * Which prize an item is, or {@code none}.
     *
     * <p>Every prize is tried and <b>the best one named wins</b> - the same rule an animation uses
     * when two drops arrive for one kill.
     *
     * @param itemName   the item's display name, formatting codes already stripped
     * @param skyblockId the SkyBlock item id from the item's custom data, or empty when it has none
     * @param values     every prize the caller is interested in
     * @param none       what to return when the item is none of them
     */
    public static <P extends Named> P prizeFor(String itemName, String skyblockId, TikiConfig cfg,
                                               P[] values, P none) {
        String squashedName = squash(itemName == null ? "" : itemName);
        String squashedId = squash(skyblockId == null ? "" : skyblockId);
        P best = none;
        for (P prize : values) {
            for (String name : namesFor(prize, cfg)) {
                String needle = squash(name);
                if (needle.isEmpty()) {
                    continue;
                }
                if (squashedName.contains(needle) || squashedId.equals(needle)) {
                    if (best == none || prize.rank() > best.rank()) {
                        best = prize;
                    }
                    break;
                }
            }
        }
        return best;
    }

    /** Which of the totem's prizes an item is, or {@link Prize#NONE}. */
    public static Prize prizeFor(String itemName, String skyblockId, TikiConfig cfg) {
        return prizeFor(itemName, skyblockId, cfg, Prize.values(), Prize.NONE);
    }

    /** The configured names for one prize, split on commas. */
    public static String[] namesFor(Named prize, TikiConfig cfg) {
        String configured = prize.configuredNames(cfg);
        return configured == null || configured.isBlank() ? NO_NAMES : configured.split(",");
    }

    private static final String[] NO_NAMES = new String[0];

    /** A string reduced to the letters and digits in it, lowercased. See the class note. */
    public static String squash(String in) {
        StringBuilder sb = new StringBuilder(in.length());
        for (int i = 0; i < in.length(); i++) {
            char c = Character.toLowerCase(in.charAt(i));
            if (Character.isLetterOrDigit(c)) {
                sb.append(c);
            }
        }
        return sb.toString();
    }

    // ------------------------------------------------------------- game lines

    /**
     * Whether a whole chat line is the game saying this phrase, rather than a player repeating it.
     *
     * <p>Used for the catch message that says a sea creature is yours and for the loot share message.
     * Hypixel sends player chat through the same channel as its own lines, and every player message
     * has a name and a colon in front of what they typed - so a phrase counts only when no colon comes
     * before it. A mod that prefixes the line with something of its own, without a colon, still reads.
     * Case and spacing are ignored; if punctuation arrived differently the letters are compared, and
     * then a colon anywhere in the line is refused.
     */
    public static boolean isGameLine(String strippedLine, String phrase) {
        if (strippedLine == null || phrase == null || phrase.isBlank()) {
            return false;
        }
        String line = collapse(strippedLine);
        String want = collapse(phrase);
        int at = line.indexOf(want);
        if (at >= 0) {
            return at == 0 || line.lastIndexOf(':', at - 1) < 0;
        }
        String needle = squash(phrase);
        return !needle.isEmpty() && strippedLine.indexOf(':') < 0 && squash(strippedLine).contains(needle);
    }

    /**
     * Whether a whole chat line is exactly this phrase: the game's catch message, and nothing else.
     *
     * <p>Stricter than {@link #isGameLine}, which lets another mod's prefix through. The catch message
     * is what makes a creature yours, and the user asked on 2026-09-21 that "copy pasted versions by
     * other people" never count. Anything anybody else sends arrives with at least their name in front
     * of it - in all chat, party, guild or a private message - so a line that is the phrase and not one
     * letter or digit more cannot be somebody else's. Case, spacing and punctuation are ignored, so a
     * curly apostrophe or a doubled space from the server does not lose it.
     */
    public static boolean isWholeGameLine(String strippedLine, String phrase) {
        if (strippedLine == null || phrase == null || phrase.isBlank() || strippedLine.indexOf(':') >= 0) {
            return false;
        }
        String want = squash(phrase);
        return !want.isEmpty() && squash(strippedLine).equals(want);
    }

    /** What a chat line says about loot share, for one creature. */
    public enum Share {
        /** Not a loot share line at all, or somebody typing one. */
        NONE,
        /** The plain "You received loot for assisting" line, which does not say which creature. */
        UNNAMED,
        /** A loot share that names this creature: it died, and you helped kill it. */
        THIS_CREATURE,
        /** A loot share that names a different creature. */
        OTHER_CREATURE
    }

    /**
     * {@code LOOT SHARE You received <what> for assisting <player>!}, read after the word "LOOT SHARE"
     * with nothing but the game's own text in front of it - see {@link #isGameLine}.
     */
    private static final Pattern LOOT_SHARE =
            Pattern.compile("loot share you received (.+?) for assisting ");

    /**
     * Whether a whole chat line is a loot share, and for which creature.
     *
     * <p>Hypixel words it two ways. The plain line, {@code LOOT SHARE You received loot for assisting
     * <player>!}, names nobody. The other names what you got - {@code LOOT SHARE You received 3 Wiki Tiki
     * Shards for assisting <player>!} - and for a Wiki Tiki or a Titanoboa that is now <b>the only line
     * the game sends</b>. Only the plain one used to be read, so a loot shared kill of either never
     * counted as yours and neither reveal ever played for one (found 2026-09-16 in SkyHanni's chat log:
     * three Wiki Tikis and a Titanoboa, each with only the named line).
     *
     * @param strippedLine the line with its formatting codes removed
     * @param plainPhrase  the configured plain wording, {@code lootShareMessage}
     * @param creature     this creature's name, {@code Wiki Tiki} or {@code Titanoboa}
     */
    public static Share lootShare(String strippedLine, String plainPhrase, String creature) {
        if (strippedLine == null || strippedLine.isBlank()) {
            return Share.NONE;
        }
        if (isGameLine(strippedLine, plainPhrase)) {
            return Share.UNNAMED;
        }
        String line = collapse(strippedLine) + " ";
        Matcher m = LOOT_SHARE.matcher(line);
        if (!m.find() || line.lastIndexOf(':', m.start()) >= 0) {
            return Share.NONE;
        }
        String what = squash(m.group(1));
        if (what.equals("loot")) {
            return Share.UNNAMED;
        }
        String name = squash(creature == null ? "" : creature);
        return !name.isEmpty() && what.contains(name) ? Share.THIS_CREATURE : Share.OTHER_CREATURE;
    }

    /**
     * {@code CHARM! You charmed the <creature> and received <n> <creature> Shards!}, read with nothing
     * but the game's own text in front of it.
     */
    private static final Pattern CHARM = Pattern.compile("charm! you charmed the (.+?) and received ");

    /**
     * Whether a whole chat line is the game saying you charmed one of these - which it only ever says to
     * the player credited with the kill, on the tick the creature dies.
     *
     * <p>It was never read until 2026-09-18 (the user: "fix killing and lootsharing a tiki or titanboa
     * not displaying a gambling animation"). Every one of the user's own Wiki Tiki and Titanoboa kills in
     * SkyHanni's logs has this line about twenty seconds after the catch message, and it names the
     * creature - so it is a kill of yours that does not depend on a nametag being seen to go out.
     *
     * @return {@link Share#THIS_CREATURE} when it names this creature, {@link Share#OTHER_CREATURE} when it
     *         names another, and {@link Share#NONE} when the line is not the game's charm line at all
     */
    public static Share charm(String strippedLine, String creature) {
        if (strippedLine == null || strippedLine.isBlank()) {
            return Share.NONE;
        }
        String line = collapse(strippedLine) + " ";
        Matcher m = CHARM.matcher(line);
        if (!m.find() || line.lastIndexOf(':', m.start()) >= 0) {
            return Share.NONE;
        }
        String name = squash(creature == null ? "" : creature);
        return !name.isEmpty() && squash(m.group(1)).equals(name) ? Share.THIS_CREATURE : Share.OTHER_CREATURE;
    }

    /** Lowercased, with every run of whitespace reduced to one space. */
    private static String collapse(String in) {
        return in.trim().toLowerCase(Locale.ROOT).replaceAll("\\s+", " ");
    }

    // ------------------------------------------------------------------ sacks

    /** One stack that went into storage: how many, and what. */
    public record Added(int count, String name) {
    }

    /** {@code +1 Condensed Lily Pad (Large Enchanted Fishing Sack)}, one per line of the tooltip. */
    private static final Pattern SACK_LINE = Pattern.compile("^\\s*\\+([\\d,]+)\\s+(.+?)\\s*\\((.+)\\)\\s*$");

    /**
     * Whether a whole chat line is the game's sack report rather than anything anybody typed.
     *
     * <p>Some drops never touch the inventory: a Condensed Lily Pad goes straight into a Large
     * Enchanted Fishing Sack when you own one, and Hypixel reports it with a {@code [Sacks]} line
     * whose item list is in the <b>hover text</b>. A player cannot put hover text into chat, and a
     * player's message never starts with {@code [Sacks]} - it starts with their name - so this is still
     * the game talking about your own storage.
     */
    public static boolean isSackReport(String strippedLine) {
        return strippedLine != null && strippedLine.startsWith("[Sacks]");
    }

    /**
     * What a sack report's tooltip says was added.
     *
     * <p>Only the "Added" tooltip is read; what came <em>out</em> of a sack is not a drop.
     *
     * @param tooltip one hover text from the report, formatting codes already stripped
     */
    public static List<Added> sackAdditions(String tooltip) {
        List<Added> out = new ArrayList<>();
        if (tooltip == null || !tooltip.trim().toLowerCase(Locale.ROOT).startsWith("added")) {
            return out;
        }
        for (String line : tooltip.split("\\R")) {
            Matcher m = SACK_LINE.matcher(line);
            if (!m.matches()) {
                continue;
            }
            try {
                int count = Integer.parseInt(m.group(1).replace(",", ""));
                if (count > 0) {
                    out.add(new Added(count, m.group(2).trim()));
                }
            } catch (NumberFormatException ignored) {
                // A count too big for an int is not a drop anyway.
            }
        }
        return out;
    }

    /** Removes section-sign colour codes, including the paired hex form Hypixel uses. */
    public static String stripFormatting(String in) {
        StringBuilder sb = new StringBuilder(in.length());
        for (int i = 0; i < in.length(); i++) {
            char c = in.charAt(i);
            if (c == '§' && i + 1 < in.length()) {
                i++;
            } else {
                sb.append(c);
            }
        }
        return sb.toString();
    }
}
