package com.butcher.skymaxx.detect;

/**
 * Reads how much health is left out of a SkyBlock nameplate.
 *
 * <p>Mob tags come in two shapes, and both matter. Some carry the whole bar -
 * {@code Wiki Tiki 12,500/50,000❤} or {@code [Lv100] Wiki Tiki 5.2M/8M❤} - and some carry only what
 * is left, {@code Wiki Tiki 9.4M❤}. Knowing whether the thing was nearly dead when it disappeared is
 * one of the cheapest ways to tell a kill from a despawn, and knowing the number on its own is what
 * lets the mod get in front of a kill before it happens.
 *
 * <p><b>The second shape used to read as nothing at all.</b> The parser wanted a slash and returned
 * {@link #UNKNOWN} without one, so on a tag that only ever shows what is left there was no health to
 * be had - which is exactly the tag the creature this mod is written for wears. Everything downstream
 * that depended on health quietly did nothing.
 *
 * <p>Tags that genuinely say nothing about health still return {@link #UNKNOWN}, and the caller skips
 * the check rather than guessing.
 *
 * <p>Kept free of Minecraft imports so the parsing can be exercised on its own.
 */
public final class NameplateHealth {

    /** Returned when the tag says nothing about health. */
    public static final float UNKNOWN = -1.0F;

    /** The glyph SkyBlock puts after a health figure. */
    private static final char HEART = '\u2764';

    private NameplateHealth() {
    }

    /**
     * How much of the bar is left, 0 to 1, or {@link #UNKNOWN} when the tag does not carry both
     * numbers.
     *
     * @param text a nameplate with the colour codes already stripped
     */
    public static float fraction(String text) {
        float current = current(text);
        float max = max(text);
        if (current < 0.0F || max <= 0.0F) {
            return UNKNOWN;
        }
        return Math.min(1.0F, current / max);
    }

    /**
     * Health left, as an absolute number, or {@link #UNKNOWN}.
     *
     * <p>Works on both shapes of tag: the number before the slash where there is one, and the number
     * before the heart where there is not.
     */
    public static float current(String text) {
        if (text == null) {
            return UNKNOWN;
        }
        int heart = text.lastIndexOf(HEART);
        int end = heart >= 0 ? heart : text.length();
        int slash = text.lastIndexOf('/', end - 1);
        if (slash > 0) {
            return before(text, slash);
        }
        return end > 0 ? before(text, end) : UNKNOWN;
    }

    /** Health at full, as an absolute number, or {@link #UNKNOWN} when the tag does not say. */
    public static float max(String text) {
        if (text == null) {
            return UNKNOWN;
        }
        int heart = text.lastIndexOf(HEART);
        int end = heart >= 0 ? heart : text.length();
        int slash = text.lastIndexOf('/', end - 1);
        if (slash <= 0 || slash + 1 >= text.length()) {
            return UNKNOWN;
        }
        return after(text, slash);
    }

    /** The number running backwards from just before the given position. */
    private static float before(String text, int at) {
        int end = at - 1;
        float multiplier = 1.0F;
        if (end >= 0 && suffix(text.charAt(end)) != 1.0F) {
            multiplier = suffix(text.charAt(end));
            end--;
        }
        int start = end;
        while (start >= 0 && isAmountChar(text.charAt(start))) {
            start--;
        }
        return value(text, start + 1, end, multiplier);
    }

    /** The number running forwards from just after the slash. */
    private static float after(String text, int slash) {
        int start = slash + 1;
        int end = start;
        while (end < text.length() && isAmountChar(text.charAt(end))) {
            end++;
        }
        float multiplier = end < text.length() ? suffix(text.charAt(end)) : 1.0F;
        return value(text, start, end - 1, multiplier);
    }

    private static float value(String text, int start, int end, float multiplier) {
        if (start > end || start < 0 || end >= text.length()) {
            return UNKNOWN;
        }
        StringBuilder digits = new StringBuilder(end - start + 1);
        for (int i = start; i <= end; i++) {
            char c = text.charAt(i);
            if (c != ',') {
                digits.append(c);
            }
        }
        try {
            return Float.parseFloat(digits.toString()) * multiplier;
        } catch (NumberFormatException e) {
            return UNKNOWN;
        }
    }

    private static boolean isAmountChar(char c) {
        return (c >= '0' && c <= '9') || c == ',' || c == '.';
    }

    private static float suffix(char c) {
        return switch (c) {
            case 'k', 'K' -> 1_000.0F;
            case 'm', 'M' -> 1_000_000.0F;
            case 'b', 'B' -> 1_000_000_000.0F;
            default -> 1.0F;
        };
    }
}
