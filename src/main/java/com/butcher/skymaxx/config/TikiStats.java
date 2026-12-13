package com.butcher.skymaxx.config;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.butcher.skymaxx.anim.Prize;

import java.io.File;
import java.io.FileReader;
import java.io.FileWriter;
import java.io.Reader;
import java.io.Writer;

/** Lifetime counters, persisted to {@code config/tikigamble/stats.json}. */
public class TikiStats {

    /** Total Tiki Masks ever dropped. This is the number printed on the stamp. */
    public int masksDropped = 0;

    /**
     * Total Troubled Bubbles ever dropped.
     *
     * <p>Counted separately rather than folded into {@link #masksDropped}, because that number is
     * printed on the stamp and the stamp says "Tiki Mask". A bubble reaches the crown and it breaks
     * the dry streak, but it is not one of those.
     */
    public int bubblesDropped = 0;

    /** Total Aquamarine Dyes ever dropped. Counted apart for the same reason as the bubbles. */
    public int dyesDropped = 0;

    /** Total Bobbin' Scriptures ever dropped. */
    public int scripturesDropped = 0;

    /** Wiki Tiki kills the mod has seen. */
    public int kills = 0;

    /** Kills where the animation got all the way to the fourth reel spinning. */
    public int reachedFinalReel = 0;

    /** How many times each reel landed, indexed 0-3. Handy for sanity checking the odds. */
    public int[] reelLandings = new int[4];

    /**
     * Of {@link #kills}, those with no totem: Wiki Tiki gambling switched off, or the Titanoboa's reveal
     * holding the screen (counted since 2026-09-25). They count as kills and their drops count, but they
     * have no masks to land, so how often a run reached the fourth mask is out of the others.
     */
    public int unrevealedKills = 0;

    /** Kills since the last drop. */
    public int dryStreak = 0;

    /** Longest gap between drops. */
    public int worstDryStreak = 0;

    // ------------------------------------------------------------- Titanoboa

    /** Titanoboa kills the mod has seen. */
    public int boaKills = 0;

    /** Of {@link #boaKills}, those with no rifle: see {@link #unrevealedKills}. No chamber, no segments. */
    public int boaUnrevealedKills = 0;

    /**
     * The Titanoboa's drops, every one counted apart from the Wiki Tiki's - the Bobbin' Scriptures
     * and the Aquamarine Dye included, though the two creatures share them. The totem's numbers are
     * the totem's, and a Titanoboa run has no business moving them.
     */
    public int lilyPadsDropped = 0;

    public int boaScripturesDropped = 0;

    public int boaDyesDropped = 0;

    /** Printed on the stamp after a Shed. */
    public int shedsDropped = 0;

    /** Printed on the stamp after Snake Eyes. */
    public int snakeEyesDropped = 0;

    /** How often the chamber loaded five, six, seven and eight. */
    public int[] bulletRolls = new int[4];

    /** How many runs got each segment down, tail first and the head last. */
    public int[] segmentsDown = new int[5];

    /** Titanoboa kills since the last drop, and the worst it has been. */
    public int boaDryStreak = 0;

    public int boaWorstDryStreak = 0;

    private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();
    private transient File file;

    public void bind(File configDir) {
        this.file = new File(configDir, "stats.json");
    }

    public void load() {
        if (file == null || !file.exists()) {
            return;
        }
        try (Reader reader = new FileReader(file)) {
            TikiStats loaded = GSON.fromJson(reader, TikiStats.class);
            if (loaded != null) {
                masksDropped = loaded.masksDropped;
                bubblesDropped = loaded.bubblesDropped;
                dyesDropped = loaded.dyesDropped;
                scripturesDropped = loaded.scripturesDropped;
                kills = loaded.kills;
                unrevealedKills = loaded.unrevealedKills;
                reachedFinalReel = loaded.reachedFinalReel;
                dryStreak = loaded.dryStreak;
                worstDryStreak = loaded.worstDryStreak;
                if (loaded.reelLandings != null && loaded.reelLandings.length == 4) {
                    reelLandings = loaded.reelLandings;
                }
                boaKills = loaded.boaKills;
                boaUnrevealedKills = loaded.boaUnrevealedKills;
                lilyPadsDropped = loaded.lilyPadsDropped;
                boaScripturesDropped = loaded.boaScripturesDropped;
                boaDyesDropped = loaded.boaDyesDropped;
                shedsDropped = loaded.shedsDropped;
                snakeEyesDropped = loaded.snakeEyesDropped;
                boaDryStreak = loaded.boaDryStreak;
                boaWorstDryStreak = loaded.boaWorstDryStreak;
                if (loaded.bulletRolls != null && loaded.bulletRolls.length == 4) {
                    bulletRolls = loaded.bulletRolls;
                }
                if (loaded.segmentsDown != null && loaded.segmentsDown.length == 5) {
                    segmentsDown = loaded.segmentsDown;
                }
            }
        } catch (Exception ignored) {
        }
    }

    public void save() {
        if (file == null) {
            return;
        }
        try {
            File parent = file.getParentFile();
            if (parent != null && !parent.exists() && !parent.mkdirs()) {
                return;
            }
            try (Writer writer = new FileWriter(file)) {
                GSON.toJson(this, writer);
            }
        } catch (Exception ignored) {
        }
        Runnable after = onSaved;
        if (after != null) after.run();
    }

    /** Told after every save: Butcher's Ledger reads these numbers (ButcherClient sets it). */
    public static Runnable onSaved;

    /**
     * One finished run.
     *
     * <p>The prizes are counted apart and share a dry streak. Nothing but a Tiki Mask moves the
     * number the stamp prints - but every one of them reached a crown and the game did hand you
     * something, so any of them ends the drought.
     *
     * @param reachedFinalReel whether the fourth mask was actually asked. A prize whose crown is
     *                         lower down ends the run before that, however well it went.
     */
    public void recordKill(int masksLanded, boolean reachedFinalReel, Prize prize) {
        kills++;
        for (int i = 0; i < masksLanded && i < 4; i++) {
            reelLandings[i]++;
        }
        if (reachedFinalReel) {
            this.reachedFinalReel++;
        }
        count(prize);
        if (prize != null && prize.dropped()) {
            dryStreak = 0;
        } else {
            dryStreak++;
            if (dryStreak > worstDryStreak) {
                worstDryStreak = dryStreak;
            }
        }
        save();
    }

    /**
     * Adds one to whichever lifetime counter this prize belongs to, and nothing else.
     *
     * <p>Split out of {@link #recordKill} for a drop that is reported after its run was already
     * written down - a sack report, or an item that arrived after the animation was skipped. A
     * preview does not come through here any more: since 2026-09-14 {@code /tikitest} writes nothing
     * down at all, the way {@code /boatest} never did.
     */
    public void count(Prize prize) {
        if (prize == null) {
            return;
        }
        switch (prize) {
            case MASK -> masksDropped++;
            case BUBBLE -> bubblesDropped++;
            case AQUAMARINE -> dyesDropped++;
            case BOBBIN -> scripturesDropped++;
            default -> {
            }
        }
    }

    /**
     * One finished Titanoboa run.
     *
     * <p>Its dry streak is its own: a different creature with a different drop table, and a drought on
     * one is not broken by a drop from the other.
     *
     * @param bullets what the chamber loaded, before any reload
     * @param down    segments shot off, 0 to 5
     */
    public void recordTitanoboa(int bullets, int down, com.butcher.skymaxx.boa.BoaPrize prize) {
        boaKills++;
        int roll = bullets - 5;
        if (roll >= 0 && roll < bulletRolls.length) {
            bulletRolls[roll]++;
        }
        for (int i = 0; i < down && i < segmentsDown.length; i++) {
            segmentsDown[i]++;
        }
        count(prize);
        if (prize != null && prize.dropped()) {
            boaDryStreak = 0;
        } else {
            boaDryStreak++;
            if (boaDryStreak > boaWorstDryStreak) {
                boaWorstDryStreak = boaDryStreak;
            }
        }
        save();
    }

    /**
     * A Wiki Tiki kill of yours that no totem played for: a kill, and what it dropped, and nothing about
     * masks - there were none. See {@code detect.KillTally}.
     *
     * @param also anything else the kill dropped beside {@code prize}, each counted as an item
     */
    public void recordUnrevealedKill(Prize prize, java.util.List<Prize> also) {
        unrevealedKills++;
        for (Prize item : also) {
            count(item);
        }
        recordKill(0, false, prize);
    }

    /** A Titanoboa kill of yours that no rifle played for: see {@link #recordUnrevealedKill}. */
    public void recordUnrevealedTitanoboa(com.butcher.skymaxx.boa.BoaPrize prize,
                                          java.util.List<com.butcher.skymaxx.boa.BoaPrize> also) {
        boaUnrevealedKills++;
        for (com.butcher.skymaxx.boa.BoaPrize item : also) {
            count(item);
        }
        // No chamber was loaded and no segment was shot: nothing goes into either of those.
        recordTitanoboa(0, 0, prize);
    }

    /** Wiki Tiki kills that had a totem: what "reached mask 4" is a share of. */
    public int revealedKills() {
        return Math.max(0, kills - unrevealedKills);
    }

    /** Titanoboa kills that had a rifle: what "reached the head" is a share of. */
    public int revealedBoaKills() {
        return Math.max(0, boaKills - boaUnrevealedKills);
    }

    /** What one of the Wiki Tiki's drop counters says now. */
    public int counted(Prize prize) {
        if (prize == null) {
            return 0;
        }
        return switch (prize) {
            case MASK -> masksDropped;
            case BUBBLE -> bubblesDropped;
            case AQUAMARINE -> dyesDropped;
            case BOBBIN -> scripturesDropped;
            default -> 0;
        };
    }

    /**
     * Every Aquamarine Dye you have, whichever creature it came out of.
     *
     * <p>The two counters stay apart - each creature's page shows its own - but it is the same item,
     * so the number printed on a dye's stamp is the two of them together (asked for 2026-09-14).
     */
    public int dyesTotal() {
        return dyesDropped + boaDyesDropped;
    }

    /** The number a Wiki Tiki drop's stamp prints: its own counter, or both creatures' for a dye. */
    public int stampCount(Prize prize) {
        return prize == Prize.AQUAMARINE ? dyesTotal() : counted(prize);
    }

    /** The number a Titanoboa drop's stamp prints: its own counter, or both creatures' for a dye. */
    public int stampCount(com.butcher.skymaxx.boa.BoaPrize prize) {
        return prize == com.butcher.skymaxx.boa.BoaPrize.AQUAMARINE ? dyesTotal() : counted(prize);
    }

    /** Adds one to whichever lifetime counter a Titanoboa prize belongs to, and nothing else. */
    public void count(com.butcher.skymaxx.boa.BoaPrize prize) {
        if (prize == null) {
            return;
        }
        switch (prize) {
            case LILY_PAD -> lilyPadsDropped++;
            case BOBBIN -> boaScripturesDropped++;
            case SHED -> shedsDropped++;
            case SNAKE_EYES -> snakeEyesDropped++;
            case AQUAMARINE -> boaDyesDropped++;
            default -> {
            }
        }
    }

    /** What one of the Titanoboa's drop counters says now. */
    public int counted(com.butcher.skymaxx.boa.BoaPrize prize) {
        if (prize == null) {
            return 0;
        }
        return switch (prize) {
            case LILY_PAD -> lilyPadsDropped;
            case BOBBIN -> boaScripturesDropped;
            case SHED -> shedsDropped;
            case SNAKE_EYES -> snakeEyesDropped;
            case AQUAMARINE -> boaDyesDropped;
            default -> 0;
        };
    }

    // ------------------------------------------------------------- per item

    /**
     * How many of an item you have from every reveal together: the Stats tab's number and the one
     * {@code /skymaxxdrops} talks about.
     */
    public int counted(DropItem item) {
        return switch (item) {
            case TIKI_MASK -> masksDropped;
            case TROUBLED_BUBBLE -> bubblesDropped;
            case CONDENSED_LILY_PAD -> lilyPadsDropped;
            case TITANOBOA_SHED -> shedsDropped;
            case SNAKE_EYES -> snakeEyesDropped;
            case BOBBIN_SCRIPTURES -> scripturesDropped + boaScripturesDropped;
            case AQUAMARINE_DYE -> dyesTotal();
        };
    }

    /**
     * Moves an item's count by hand, and saves.
     *
     * <p>What {@code /skymaxxdrops add} and {@code remove} are for. The counters only ever grow by
     * themselves, from kills the mod actually saw, and it does not see everything: drops from before
     * the mod was installed, a kill during a disconnect, a preview that used to be counted.
     *
     * <p>An item both creatures drop has a counter on each, and a number typed in did not come out of
     * either. Adding goes on the Wiki Tiki's; removing takes from the Wiki Tiki's first and then the
     * Titanoboa's - so the total always moves by exactly what was asked, and never below zero.
     *
     * @return the item's new total
     */
    public int adjust(DropItem item, int delta) {
        switch (item) {
            case TIKI_MASK -> masksDropped = Math.max(0, masksDropped + delta);
            case TROUBLED_BUBBLE -> bubblesDropped = Math.max(0, bubblesDropped + delta);
            case CONDENSED_LILY_PAD -> lilyPadsDropped = Math.max(0, lilyPadsDropped + delta);
            case TITANOBOA_SHED -> shedsDropped = Math.max(0, shedsDropped + delta);
            case SNAKE_EYES -> snakeEyesDropped = Math.max(0, snakeEyesDropped + delta);
            case BOBBIN_SCRIPTURES -> {
                int[] split = moveShared(scripturesDropped, boaScripturesDropped, delta);
                scripturesDropped = split[0];
                boaScripturesDropped = split[1];
            }
            case AQUAMARINE_DYE -> {
                int[] split = moveShared(dyesDropped, boaDyesDropped, delta);
                dyesDropped = split[0];
                boaDyesDropped = split[1];
            }
        }
        save();
        return counted(item);
    }

    /** A hand edit of an item two counters share: added to the first, taken from the first first. */
    private static int[] moveShared(int tiki, int boa, int delta) {
        if (delta >= 0) {
            return new int[]{tiki + delta, boa};
        }
        int take = -delta;
        int fromTiki = Math.min(tiki, take);
        int fromBoa = Math.min(boa, take - fromTiki);
        return new int[]{tiki - fromTiki, boa - fromBoa};
    }

    /** The Titanoboa's counters, and none of the totem's. */
    public void resetTitanoboa() {
        boaKills = 0;
        boaUnrevealedKills = 0;
        lilyPadsDropped = 0;
        boaScripturesDropped = 0;
        boaDyesDropped = 0;
        shedsDropped = 0;
        snakeEyesDropped = 0;
        bulletRolls = new int[4];
        segmentsDown = new int[5];
        boaDryStreak = 0;
        boaWorstDryStreak = 0;
        save();
    }

    /** The Wiki Tiki's counters, and none of the Titanoboa's. */
    public void reset() {
        masksDropped = 0;
        bubblesDropped = 0;
        dyesDropped = 0;
        scripturesDropped = 0;
        kills = 0;
        unrevealedKills = 0;
        reachedFinalReel = 0;
        reelLandings = new int[4];
        dryStreak = 0;
        worstDryStreak = 0;
        save();
    }
}
