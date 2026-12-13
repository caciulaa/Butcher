package com.butcher;

/**
 * Seasonal themes, switched on and off by the date alone - no setting, no Minecraft, so the menu's offline preview and
 * the scenes' offline tests read it too.
 *
 * <p>Christmas (the user, 2026-12-05: "from now to 17th january, when it switches back to normal"): every cutscene has
 * snow falling behind it, the Scatha wears a Santa hat, the Vanguard's ice block is strung with lights and the menu is
 * snowed on. On from 1 December to 16 January, local time, every year.
 *
 * <p>{@code -Dbutcher.christmas=on|off} forces it either way (previews, tests, a look out of season).
 */
public final class Seasonal {
    private Seasonal() {}

    private static final String FORCE = System.getProperty("butcher.christmas", "");
    private static volatile boolean christmas;
    /** 0, not Long.MIN_VALUE: now minus that overflows negative and the date was never read. */
    private static volatile long checkedAt = 0L;

    /** Whether the Christmas theme is on today. Asked every frame, so the date is read at most once a minute. */
    public static boolean christmas() {
        if ("on".equalsIgnoreCase(FORCE)) return true;
        if ("off".equalsIgnoreCase(FORCE)) return false;
        long now = System.currentTimeMillis();
        if (now - checkedAt > 60_000L || now < checkedAt) {
            christmas = christmasOn(java.time.LocalDate.now());
            checkedAt = now;
        }
        return christmas;
    }

    /** The window itself: 1 December to 16 January inclusive - on the 17th it is back to normal. */
    public static boolean christmasOn(java.time.LocalDate d) {
        int m = d.getMonthValue();
        return m == 12 || (m == 1 && d.getDayOfMonth() < 17);
    }
}
