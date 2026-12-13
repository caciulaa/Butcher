package com.butcher.skymaxx.detect;

import com.butcher.skymaxx.SkyMaxx;
import com.butcher.skymaxx.config.TikiConfig;
import net.minecraft.client.Minecraft;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.Vec3;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.function.Supplier;

/**
 * Works out when a creature <em>of yours</em> died next to you, and what it gave you.
 *
 * <h2>Whose it is</h2>
 *
 * <p>A reveal only ever plays for a creature that was yours, and on the client that means exactly one
 * of two things:
 *
 * <ul>
 *   <li><b>You fished it up.</b> The game tells only the player who caught a sea creature, with a
 *       catch message of its own ({@code quarry.catchMessage}). A matching nametag that appears within
 *       a few seconds of that message is marked as yours, and stays yours until it dies.</li>
 *   <li><b>You loot shared it.</b> Hypixel tells anybody else who did enough damage, on the tick the
 *       creature dies. For a Wiki Tiki or a Titanoboa the line names it - {@code LOOT SHARE You
 *       received 3 Wiki Tiki Shards for assisting <player>!} - and that alone is the kill. The plain
 *       {@code LOOT SHARE You received loot for assisting <player>!} names nothing, so it only counts
 *       alongside a death of one of these next to you. See {@link DropLines#lootShare}. Hypixel only
 *       names the creature when shards came with the share - most of the time it is the plain line.</li>
 *   <li><b>You killed it.</b> The player credited with the kill is told {@code CHARM! You charmed the
 *       Wiki Tiki and received 2 Wiki Tiki Shards!}, which names it and is a kill on its own, like the
 *       named loot share. See {@link DropLines#charm}.</li>
 * </ul>
 *
 * <p>With {@code ownOnly} on (the per-creature "Only My Wiki Tikis" / "Only My Titanoboas" switch,
 * 2026-09-21) only the first of those counts. A loot share or a charm line is then only believed when the
 * nametag that goes out beside it was one you fished up - see {@link #ownOnlyLine} - and nobody else's
 * creature ever claims the screen, holds the sound or plays anything, however much of it you shared.
 * Which creature you fished up is the one that surfaced with your catch message where your hook was;
 * see {@link #CATCH_REACH}.
 *
 * <p>A Wiki Tiki somebody else fished up and killed while you stood nearby is neither, and plays
 * nothing. It used to: the old test was "you swung or used something while one was in range", and
 * holding a fishing rod near somebody else's fight passed it. It can still take the screen for the
 * pre-roll while it is nearly dead, if you have been loot sharing - whether you helped with this one is
 * only said once it has died; see {@link #aboutToDie}.
 *
 * <h2>When it died</h2>
 *
 * <p>There is no client side death event, so a death is inferred from a nametag disappearing, and a
 * disappearance only counts when:
 *
 * <ul>
 *   <li>The nametag matched the creature and not one of the {@code excludeNames} adds. The Wiki Tiki
 *       summons Laser Totems whose names contain its own, and breaking one is not a kill.</li>
 *   <li>It had been in sight for at least {@link #MIN_SIGHTING_TICKS} ticks.</li>
 *   <li>It was comfortably inside {@code killRadius} the last time it was seen - anywhere inside it,
 *       for one of yours.</li>
 *   <li>Its entity actually left the world, within a couple of seconds of its nametag last matching.
 *       A creature is followed for as long as its entity exists, in range or not; see the note on
 *       {@code Sighting}.</li>
 *   <li>Its nameplate was not still showing healthy when it went, if it carried health at all.</li>
 *   <li>The world did not move underneath you: no teleport, no bulk unload, not just after joining.</li>
 * </ul>
 *
 * <p>Two of yours dying in the same tick - one ability through a double hook - are two kills, and the
 * second opens a second totem. There is no cooldown between kills any more: it used to be four
 * seconds, and a double hook killed together or in quick succession lost its second totem to it.
 *
 * <h2>The drop</h2>
 *
 * <p>What it dropped is read from <b>your own inventory</b>, never from chat - see
 * {@link InventoryWatch}. An item only counts if one of these creatures died next to you within
 * moments of it arriving - {@link #DEATH_BEFORE_ITEM_MS} before, or {@link #ITEM_BEFORE_DEATH_MS}
 * after. A sack report arrives late, so it is given {@link #SACK_AFTER_DEATH_MS}.
 *
 * <h2>Gambling switched off</h2>
 *
 * <p>The creature's switch decides whether its kills are <em>shown</em>, not whether they are seen
 * (2026-09-25). Switched off, nothing claims the screen and nothing holds the game's sounds back, but a
 * kill of yours and what it dropped are still found exactly as above and written into the counters -
 * see {@link KillTally}, which also takes a kill that died while the other creature's reveal had the
 * screen. It used to stop looking altogether, and nothing was counted.
 *
 * @param <P> the prize enum for this creature's drop table
 */
public class SeaCreatureDetector<P extends DropLines.Named> {

    /** Ticks a nametag must be visible before its disappearance is allowed to mean anything. */
    private static final int MIN_SIGHTING_TICKS = 6;

    /** A nametag appearing this long after your catch message is the creature you caught. */
    private static final long CATCH_AFTER_MS = 4_000L;

    /** And one that appeared this long before it - the entity can beat its own message in. */
    private static final long CATCH_BEFORE_MS = 2_000L;

    /**
     * How far across the water from where your hook was a creature surfacing with your catch message can
     * be and still be yours (2026-09-22). The game puts a sea creature where the hook was - SkyHanni
     * claims the one within three blocks of the bobber - and this is wider on purpose: it is measured to
     * the nametag, which sits over a big creature rather than at its feet, and to the Titanoboa's, whose
     * body is long. What it is for is somebody else's creature surfacing at the same moment further off.
     */
    private static final double CATCH_REACH = 12.0D;

    /** How long after your hook was last seen its spot still says where a catch came up: it is reeled in as the creature surfaces. */
    private static final long HOOK_MEMORY_MS = 5_000L;

    /**
     * With own catches only: how long a line naming this creature - a loot share or a charm - waits for a
     * nametag to go out and say which creature it was about. The line can arrive a tick ahead of it.
     */
    private static final long LINE_WAIT_MS = 1_000L;

    /** How far apart a line and a nametag going out can be and still be about the same death. */
    private static final long LINE_MATCH_MS = 2_000L;

    /** A loot share message and a death this close together belong to each other. */
    private static final long LOOT_SHARE_WINDOW_MS = 2_000L;

    /**
     * How long after your last loot share - for any creature - one of these in a fight next to you can
     * claim the screen ahead of its death, as your own catches always could. See {@link #aboutToDie}.
     */
    private static final long SHARING_LATELY_MS = 5L * 60_000L;

    /**
     * How far apart a loot share naming this creature and the death behind it can be. Wider than the
     * plain line's window: this one cannot belong to some other creature, so there is nothing to
     * mistake it for.
     */
    private static final long NAMED_SHARE_WINDOW_MS = 8_000L;

    /** An item arriving this long after one of these died next to you is that creature's drop. */
    private static final long DEATH_BEFORE_ITEM_MS = 3_000L;

    /**
     * How long an item that arrived while the creature was still in sight waits for its nametag to go
     * out. The server gives the item on the tick of the kill; the nametag follows a tick or two later.
     */
    private static final long ITEM_BEFORE_DEATH_MS = 1_500L;

    /** A sack report comes in batches, well after the kill. */
    private static final long SACK_AFTER_DEATH_MS = 40_000L;

    /**
     * How long an item that arrives while a run is already playing and another of these is still in
     * sight waits to see whether that one is about to die.
     *
     * <p>A double hook killed together drops the second creature's item on the tick it dies, a tick
     * or two before its nametag goes out. The first creature died moments before, so the item looked
     * like the first one's and was handed to the totem already turning - which could no longer show
     * it - before the second totem even existed. Waiting this long lets the second kill open its
     * totem first, so the item can go to a totem that can still show it.
     */
    private static final long SECOND_KILL_WAIT_MS = 400L;

    /** The most of one item a single arrival is read as. Two masks in one tick is a double hook. */
    private static final int MOST_AT_ONCE = 4;

    /** Ticks after joining a world before anything is trusted. */
    private static final int SETTLE_TICKS = 60;

    /** Fraction of the kill radius a creature has to be inside; the rest is tracking edge. */
    private static final double CLOSE_ENOUGH = 0.8D;

    /** Health left on the nameplate above which a disappearance is a despawn, not a death. */
    private static final float DEATH_HEALTH_FRACTION = 0.5F;

    /** Player movement in one tick that means a teleport rather than walking. */
    private static final double TELEPORT_DISTANCE_SQ = 64.0D;

    /** Tracked creatures vanishing at once above which this is an unload, not a fight. */
    private static final int BULK_VANISH = 2;

    /** Drop of the world entity count in one tick that means a bulk unload. */
    private static final double BULK_UNLOAD_FRACTION = 0.5D;

    /** How long after a drop-started run a detected kill is still that same kill. */
    private static final long SAME_KILL_MS = 2_000L;

    /**
     * How long after the last sighting game sounds are still held back. Covers the moment the
     * nametag goes out, which is exactly when the sounds that give a drop away are played.
     */
    private static final long ENGAGED_MS = 1_500L;

    /**
     * The facts about one creature, read live out of the config.
     *
     * <p>Suppliers rather than values so that editing {@code config.json} and running
     * {@code /skymaxx reload} takes effect without rebuilding the detector - which matters, because
     * these fields exist to rescue detection by hand if Hypixel ever renames something.
     *
     * <p>{@code manyNametags} is true for a creature whose body may carry more than one nametag - the
     * Titanoboa, which is several segments long. Its nametags going out together are one death rather
     * than an unload; see {@link #PART_OF_SAME_BODY}. Never for the Wiki Tiki, whose double hook really
     * is two deaths in one place.
     */
    public record Quarry(Supplier<Boolean> enabled, Supplier<String> name,
                         Supplier<String> excludeNames, Supplier<Double> muteFromHealth,
                         Supplier<String> catchMessage, Supplier<String> lootShareMessage,
                         boolean manyNametags, Supplier<Boolean> ownOnly) {
    }

    /**
     * How close two nametags going out on the same tick have to be to be one many-part creature dying.
     * The Titanoboa's body "stretches as far as the eye can see", but not further than this.
     */
    private static final double PART_OF_SAME_BODY = 24.0D;

    /**
     * How long a nametag can have stopped matching before its entity is removed and that still counts
     * as it dying. Hypixel can rename a tag a tick or two before it takes it away.
     */
    private static final int NAME_LOST_GRACE_TICKS = 40;

    /** How long an entity whose nametag stopped matching is still remembered, in ticks. */
    private static final int FORGET_NAMELESS_TICKS = 20 * 20;

    /**
     * The animation a kill is handed to.
     *
     * <p>A reveal presents a few moments - claim the screen early, start, take news of the drop, and
     * be busy - and nothing else about it is this class's business.
     */
    public interface Reveal<P> {

        /** True when nothing of this reveal is running or holding the screen. */
        boolean idle();

        /**
         * True when a run is actually under way, as opposed to merely being waited for.
         *
         * <p>{@link #idle()} is false from the moment the pre-roll claims the screen, which happens
         * <b>before</b> the creature dies - so "not idle" must never be read as "already animating".
         */
        boolean running();

        /** Claims the screen and the sound ahead of a kill that has not happened yet. */
        void arm();

        /** The creature died. What it dropped may not be known yet. */
        void begin();

        /** A drop arrived. News can only ever be raised; see the reveal's own notes. */
        void notifyDrop(P prize);

        /**
         * A drop that arrived after this kill's reveal had already played - a sack report, which
         * Hypixel sends in batches. It is too late to show and it still dropped, so the counters get
         * it. Does nothing by default.
         */
        default void lateDrop(P prize) {
        }

        /**
         * True when a second kill landing right now would be shown beside the first rather than
         * thrown away. A reveal that cannot take a second says so, and the animation on screen plays
         * out with everything after it ignored.
         */
        default boolean acceptsSecond() {
            return false;
        }
    }

    /** What this creature's drops are called, and what "nothing" is. */
    public interface DropReader<P> {

        /** Which prize an item is, from its display name and SkyBlock id. */
        P prizeFor(String itemName, String skyblockId);

        /** The value meaning nothing was awarded. */
        P none();
    }

    /**
     * What is known about one of these, from the first tick its nametag was seen until its entity is
     * gone from the world.
     *
     * <p>Kept for as long as the entity exists - out of range, or with its name changed - and not only
     * while it is close. Until 2026-09-18 a creature was forgotten the moment it stepped outside
     * {@code killRadius}, and one that came back was a new sighting with its ownership gone: your own
     * Wiki Tiki, wandering a few blocks too far during a twenty second fight, died as "somebody else's"
     * and played nothing. And a nametag whose text changed a tick before the entity went was dropped
     * from the list on that tick, so its going was never seen at all.
     */
    private static final class Sighting {
        int id;
        int ticksSeen;
        double lastDistanceSq;
        /** Where it was last seen, for telling one creature's nametags from another's. */
        double x;
        double y;
        double z;
        /** The detector's tick on which its nametag last matched. */
        long lastMatchTick;
        /** When its nametag was first seen, for matching it to a catch message. */
        long firstSeenMs;
        /** True once it is known you fished it up. */
        boolean owned;
        /** Health left as a fraction, or -1 when the nameplate did not carry both numbers. */
        float health = -1.0F;
        /** Health left and health at full as absolute numbers, or -1 when the tag did not say. */
        float currentHealth = -1.0F;
        float maxHealth = -1.0F;
    }

    private final TikiConfig cfg;
    private final Quarry quarry;
    private final Reveal<P> reveal;
    /**
     * Where a kill of yours goes when it gets no reveal: gambling switched off for this creature, or the
     * other creature's reveal holding the screen. It is still counted - see {@link KillTally}.
     */
    private final KillTally<P> tally;
    private final DropReader<P> reader;

    /** Whether the other reveal currently owns the screen. The one already up wins. */
    private final Supplier<Boolean> screenClaimedElsewhere;

    private final Map<Integer, Sighting> sightings = new HashMap<>();

    /** This detector's own tick count, for how long ago a nametag last matched. */
    private long tickCount;
    private int ticksInWorld;
    private int lastEntityCount;
    private Vec3 lastPlayerPos;

    private long lastCreatureNearbyMs;

    /** The same, for one you fished up: all that holds the sounds back with {@code ownOnly} on. */
    private long lastOwnedNearbyMs;

    /** When your catch message for this creature last arrived. */
    private long lastCatchMs;

    /**
     * Where your catch surfaced: the spot your hook was last seen at when the catch message came in, or
     * where you stood if there was no hook to go by. Null when there is neither.
     */
    private Vec3 catchPos;

    /** True once the last catch has been matched to a creature - or given up on. See {@link #resolveCatch}. */
    private boolean catchResolved = true;

    /** Where your fishing hook was last seen, and when. */
    private Vec3 lastHookPos;
    private long lastHookMs;

    /**
     * Nametags of these that went out of the world near you lately, and whether each was yours - for
     * telling which creature a line is about. See {@link #ownOnlyLine}.
     */
    private record Gone(long ms, boolean owned) {
    }

    private final ArrayDeque<Gone> recentlyGone = new ArrayDeque<>();

    /**
     * With own catches only, a loot share or charm line still waiting to find out whose creature it was
     * about: when it came, whether it named this creature, and what to write down if it was yours. Zero
     * when nothing is waiting.
     */
    private long pendingLineMs;
    private boolean pendingLineNamed;
    private String pendingLineWhy;

    /** When a loot share message last arrived and has not been matched to a death yet. */
    private long lastLootShareMs;

    /**
     * When any loot share at all last arrived, whatever creature it was for. See {@link #aboutToDie}.
     * Kept across worlds, unlike the rest: a party that warps together is still sharing.
     */
    private long lastAnyShareMs;

    /** When a loot share naming this creature last started a reveal. */
    private long lastNamedShareMs;

    /** Reveals a named loot share started before the creature was seen going out of sight. */
    private int deathsAlreadyShared;

    /** When one of yours last died, so its loot share message is not handed to somebody else's. */
    private long lastOwnedDeathMs;

    /** Deaths of creatures you did not fish up, waiting briefly for a loot share message. */
    private final ArrayDeque<Long> unclaimedDeaths = new ArrayDeque<>();

    /**
     * When one of these last went out of sight in a way that looks like dying next to you - yours or
     * not. An item arriving in your inventory right then is loot from it either way.
     */
    private long lastDeathMs;

    /** When this detector last started a run, so a late sack report does not start another. */
    private long lastRunStartMs;
    /** True when that last one was only counted, so a late drop for it is counted rather than stamped. */
    private boolean lastRunCounted;

    /** Drops that arrived while the creature was still in sight, waiting for its nametag to go. */
    private final List<P> pending = new ArrayList<>();
    private long pendingSinceMs;
    /**
     * True when what is pending may belong to a kill that has not happened yet, beside a run already
     * playing - so an earlier death does not settle it. See {@link #SECOND_KILL_WAIT_MS}.
     */
    private boolean pendingForNextKill;

    /**
     * Set when a second kill of yours dies while a reveal is still up that cannot show two.
     *
     * <p>Any drop that follows is ignored too: the run on screen belongs to the kill that started it,
     * and an item that came out of a different creature must not be able to change what it says.
     */
    private boolean ignoredKillDuringRun;

    /**
     * When a drop started the animation, so the kill behind it is not read as a second one.
     *
     * <p>The item can arrive before the kill is recognised - the server hands it over on the tick
     * the creature dies - and a moment later the very same death must not be taken for a second
     * creature.
     */
    private long startedFromDropMs;

    /** What was decided about the last few kills and drops, for {@code /skymaxx droplog}. */
    private static final int LOG_LINES = 20;
    private final ArrayDeque<String> decisions = new ArrayDeque<>();

    /**
     * @param counter writes down a kill that gets no reveal; see {@link KillTally}
     */
    public SeaCreatureDetector(TikiConfig cfg, Quarry quarry, Reveal<P> reveal, DropReader<P> reader,
                               Supplier<Boolean> screenClaimedElsewhere, KillTally.Recorder<P> counter) {
        this.cfg = cfg;
        this.quarry = quarry;
        this.reveal = reveal;
        this.reader = reader;
        this.tally = new KillTally<>(counter, reader.none());
        this.screenClaimedElsewhere = screenClaimedElsewhere;
    }

    // ------------------------------------------------------------------ input

    /**
     * A system chat line: your catch message for this creature, or a loot share.
     *
     * <p>Both are read strictly. The catch message has to be the whole line and nothing else, so
     * somebody pasting it into chat - which puts their name and a colon in front of it - cannot make
     * their creature yours (asked for 2026-09-21); a loot share only counts if no colon comes before it.
     */
    public void onChat(Component message, boolean overlay) {
        if (overlay || message == null || !watching()) {
            return;
        }
        String line = DropLines.stripFormatting(message.getString()).trim();
        long now = System.currentTimeMillis();
        if (DropLines.isWholeGameLine(line, quarry.catchMessage().get())) {
            lastCatchMs = now;
            catchPos = catchSpot(now);
            catchResolved = false;
            int marked = 0;
            for (Sighting sighting : sightings.values()) {
                if (!sighting.owned && now - sighting.firstSeenMs <= CATCH_BEFORE_MS && nearCatch(sighting)) {
                    sighting.owned = true;
                    marked++;
                }
            }
            if (marked > 0) {
                catchResolved = true;
            }
            decide("§aYou fished up a " + quarry.name().get()
                    + (marked > 0 ? "" : "§8 (waiting for it to surface)"));
            return;
        }
        if (DropLines.charm(line, quarry.name().get()) == DropLines.Share.THIS_CREATURE) {
            if (ownOnly()) {
                ownOnlyLine(now, true, "§aYou charmed a " + quarry.name().get() + " you fished up");
                return;
            }
            creditedKill(now, "§aYou charmed a " + quarry.name().get(), false);
            return;
        }
        DropLines.Share share = DropLines.lootShare(line, quarry.lootShareMessage().get(), quarry.name().get());
        if (share != DropLines.Share.NONE) {
            // You are fighting other people's catches. See aboutToDie.
            lastAnyShareMs = now;
        }
        if (ownOnly() && (share == DropLines.Share.THIS_CREATURE || share == DropLines.Share.UNNAMED)) {
            // Only a share on one of your own catches - somebody else took the last hit on it. Anybody
            // else's creature is left alone entirely.
            ownOnlyLine(now, share == DropLines.Share.THIS_CREATURE,
                    "§aLoot share on a " + quarry.name().get() + " you fished up");
            return;
        }
        switch (share) {
            case THIS_CREATURE -> creditedKill(now, "§aLoot share on a " + quarry.name().get(), false);
            case UNNAMED -> unnamedShare(now);
            default -> {
                // Not a loot share, or one for a different creature.
            }
        }
    }

    /**
     * With {@code ownOnly} on: a loot share or a charm line, which says something died and never whose it
     * was. It is about the creature whose nametag goes out with it - a moment before, or a moment after -
     * and it plays only if that one was yours.
     *
     * <p>Rebuilt 2026-09-22 (the user: "FIX the feature that stops showing the animation for Lootshared
     * tikis and titanoboas"). It used to be judged by what was in sight, and it was wrong both ways. The
     * plain {@code LOOT SHARE You received loot for assisting} line names no creature at all - a party sends
     * one for every Phantom Fisher - and with your own Wiki Tiki the only one up, every one of them was
     * read as your Wiki Tiki dying: a reveal mid-fight, and the real death after it swallowed. And a line on
     * your own was refused whenever anybody else's was tracked anywhere in the world, because the "which
     * one is nearly dead" test needed the fraction of health a Hypixel nameplate does not carry.
     *
     * <p>Now: a nametag of yours going out beside the line is your kill - even one the death test turned
     * down, which this line now vouches for - and somebody else's is theirs. A line with no nametag going
     * out within {@link #LINE_WAIT_MS} is about a creature out of sight: a line naming this creature is
     * yours only if every one of these near you is yours, and the plain line, which names nothing, is
     * about some other creature entirely.
     *
     * @param named the line names this creature, rather than being the plain loot share
     */
    private void ownOnlyLine(long now, boolean named, String why) {
        if (lastOwnedDeathMs != 0L && now - lastOwnedDeathMs <= LINE_MATCH_MS) {
            // The line for a kill of yours that has already played off its nametag going out.
            return;
        }
        Boolean whose = goneOwner(now - LINE_MATCH_MS);
        if (whose == null) {
            // Nothing has gone out yet: the line can come a tick ahead of the nametag. Wait for it.
            pendingLineMs = now;
            pendingLineNamed = named;
            pendingLineWhy = why;
            return;
        }
        settleLine(now, whose, named, why);
    }

    /** Decides a waiting own-catches-only line, once a nametag has gone out beside it or the wait is over. */
    private void settlePendingLine(long now) {
        if (pendingLineMs == 0L) {
            return;
        }
        if (lastOwnedDeathMs != 0L && lastOwnedDeathMs >= pendingLineMs - LINE_MATCH_MS) {
            // Your creature's nametag went and played as a death of yours: this line was its.
            pendingLineMs = 0L;
            return;
        }
        Boolean whose = goneOwner(pendingLineMs - LINE_MATCH_MS);
        if (whose == null && now - pendingLineMs < LINE_WAIT_MS) {
            return;
        }
        pendingLineMs = 0L;
        settleLine(now, whose, pendingLineNamed, pendingLineWhy);
    }

    /**
     * @param whose true when a nametag of yours went out beside the line, false when only somebody else's
     *              did, null when none did
     */
    private void settleLine(long now, Boolean whose, boolean named, String why) {
        if (Boolean.TRUE.equals(whose)) {
            // Yours went out and was not taken for a death - see whyNotDeath - and the line says it was.
            creditedKill(now, why, true);
            return;
        }
        if (Boolean.FALSE.equals(whose)) {
            decide("§8" + (named ? "A line about a " + quarry.name().get() : "A loot share")
                    + " you did not fish up; own catches only");
            return;
        }
        if (named && onlyYoursNearby()) {
            // Out of sight when it died, but the only ones of these about were yours.
            creditedKill(now, why, false);
            return;
        }
        decide("§8" + (named ? "A line about a " + quarry.name().get() + " out of sight" : "A loot share with no "
                + quarry.name().get() + " of yours dying") + "; own catches only");
    }

    /**
     * Whose nametag went out near you since {@code since}: true if one of yours did, false if only
     * somebody else's did, null if none.
     */
    private Boolean goneOwner(long since) {
        Boolean whose = null;
        for (Gone gone : recentlyGone) {
            if (gone.ms() < since) {
                continue;
            }
            if (gone.owned()) {
                return Boolean.TRUE;
            }
            whose = Boolean.FALSE;
        }
        return whose;
    }

    /** True when there is one of these near you, and every one near you is one you fished up. */
    private boolean onlyYoursNearby() {
        double radiusSq = cfg.killRadius * cfg.killRadius;
        boolean mine = false;
        for (Sighting sighting : sightings.values()) {
            if (sighting.lastDistanceSq > radiusSq) {
                continue;
            }
            if (!sighting.owned) {
                return false;
            }
            mine = true;
        }
        return mine;
    }

    /**
     * Where your catch came up: where your hook was last seen, if that was moments ago, or where you are.
     * Null when neither is known.
     */
    private Vec3 catchSpot(long now) {
        if (lastHookPos != null && now - lastHookMs <= HOOK_MEMORY_MS) {
            return lastHookPos;
        }
        Minecraft mc = Minecraft.getInstance();
        return mc == null || mc.player == null ? null : mc.player.position();
    }

    /** Whether a creature is close enough, across the water, to where your catch came up to be it. */
    private boolean nearCatch(Sighting sighting) {
        if (catchPos == null) {
            return true;
        }
        double dx = sighting.x - catchPos.x;
        double dz = sighting.z - catchPos.z;
        return dx * dx + dz * dz <= CATCH_REACH * CATCH_REACH;
    }

    /**
     * Once the catch window has closed with nothing near the hook made yours, the one that surfaced in it
     * nearest the hook is - with the rest of its body for a creature with many nametags. A creature of
     * yours is never lost to a nametag hung further off it than {@link #CATCH_REACH}.
     */
    private void resolveCatch(long now) {
        if (catchResolved || lastCatchMs == 0L || now - lastCatchMs <= CATCH_AFTER_MS) {
            return;
        }
        catchResolved = true;
        Sighting nearest = null;
        double best = Double.MAX_VALUE;
        for (Sighting sighting : sightings.values()) {
            if (sighting.owned) {
                return;
            }
            if (sighting.firstSeenMs < lastCatchMs - CATCH_BEFORE_MS || sighting.firstSeenMs > lastCatchMs + CATCH_AFTER_MS) {
                continue;
            }
            double d = catchPos == null ? sighting.lastDistanceSq
                    : Math.pow(sighting.x - catchPos.x, 2) + Math.pow(sighting.z - catchPos.z, 2);
            if (d < best) {
                best = d;
                nearest = sighting;
            }
        }
        if (nearest == null) {
            return;
        }
        nearest.owned = true;
        if (quarry.manyNametags()) {
            double reachSq = PART_OF_SAME_BODY * PART_OF_SAME_BODY;
            for (Sighting sighting : sightings.values()) {
                double dx = sighting.x - nearest.x;
                double dy = sighting.y - nearest.y;
                double dz = sighting.z - nearest.z;
                if (sighting.firstSeenMs >= lastCatchMs - CATCH_BEFORE_MS
                        && sighting.firstSeenMs <= lastCatchMs + CATCH_AFTER_MS
                        && dx * dx + dy * dy + dz * dz <= reachSq) {
                    sighting.owned = true;
                }
            }
        }
        decide("§aYour " + quarry.name().get() + " came up further from your hook than usual; it is yours");
    }

    /**
     * A line that names this creature and says you had a hand in killing it: a loot share naming it, or
     * the charm line the game sends the player credited with the kill.
     *
     * <p>That is the whole of the proof, so it starts the reveal on its own - it does not wait for a
     * nametag to be seen going out. The nametag can be out of range, or go a moment later, and neither
     * says anything the game has not already said. A death that does turn up just after is this same
     * kill, and is let go rather than taken for another - see {@link #onDeath}.
     *
     * @param alreadyGone the creature's nametag has already gone out, so there is no later one to let go:
     *                    one of yours that the death test turned down, which this line vouches for
     */
    private void creditedKill(long now, String why, boolean alreadyGone) {
        if (lastOwnedDeathMs != 0L && now - lastOwnedDeathMs <= LOOT_SHARE_WINDOW_MS) {
            // The line for a kill of yours that has already played off its nametag going out.
            return;
        }
        while (!unclaimedDeaths.isEmpty() && now - unclaimedDeaths.peekFirst() > NAMED_SHARE_WINDOW_MS) {
            unclaimedDeaths.removeFirst();
        }
        if (alreadyGone) {
            // Yours, and gone: a loot share or a plain one straight after is for this same kill.
            lastOwnedDeathMs = now;
        } else if (!unclaimedDeaths.isEmpty()) {
            unclaimedDeaths.removeLast();
        } else {
            deathsAlreadyShared++;
        }
        lastNamedShareMs = now;
        lastDeathMs = Math.max(lastDeathMs, now);
        decide(why);
        kill(now);
        settlePending(now);
    }

    /** The plain loot share line, which names no creature, so it needs a death of one of these beside it. */
    private void unnamedShare(long now) {
        if (lastOwnedDeathMs != 0L && now - lastOwnedDeathMs <= LOOT_SHARE_WINDOW_MS) {
            // The share for a kill of yours that has already played. Not somebody else's.
            return;
        }
        if (lastNamedShareMs != 0L && now - lastNamedShareMs <= LOOT_SHARE_WINDOW_MS) {
            // The game sometimes sends both lines for one kill; the named one already started it.
            return;
        }
        while (!unclaimedDeaths.isEmpty() && now - unclaimedDeaths.peekFirst() > LOOT_SHARE_WINDOW_MS) {
            unclaimedDeaths.removeFirst();
        }
        if (!unclaimedDeaths.isEmpty()) {
            unclaimedDeaths.removeLast();
            decide("§aLoot share on a " + quarry.name().get() + " that died next to you");
            kill(now);
            settlePending(now);
            return;
        }
        lastLootShareMs = now;
    }

    /**
     * True while one of these is close enough that its death could be moments away, and for a
     * moment after the last one went out of sight.
     *
     * <p>The mod holds Minecraft's sounds back for a fraction of a second while this is true, so the
     * drop sound played on the tick of the kill can still be thrown away once the kill is noticed.
     */
    public boolean engaged() {
        long last = ownOnly() ? lastOwnedNearbyMs : lastCreatureNearbyMs;
        return revealing() && System.currentTimeMillis() - last < ENGAGED_MS;
    }

    // ------------------------------------------------------------------ drops

    /**
     * Something arrived in the player's inventory, or in one of their sacks.
     *
     * <p>Only items that are one of this creature's prizes are looked at, and only if one of these
     * creatures died next to you just now. See the class note.
     */
    public void onItemGained(String name, String id, int count, boolean viaSack) {
        if (!watching()) {
            return;
        }
        P prize = reader.prizeFor(name, id);
        if (prize == reader.none()) {
            return;
        }
        // Each one that arrived. Two Tiki Masks landing in the same tick are one gain of two - which
        // is what a double hook that dropped twice looks like - and reading it as one used to leave
        // the second totem with nothing to show and no stamp.
        int copies = Math.max(1, Math.min(MOST_AT_ONCE, count));
        for (int i = 0; i < copies; i++) {
            gained(prize, viaSack);
        }
    }

    private void gained(P prize, boolean viaSack) {
        long now = System.currentTimeMillis();
        if (ticksInWorld < SETTLE_TICKS) {
            decide("§c" + prize + "§8 arrived while the world was still loading; ignored");
            return;
        }
        if (viaSack) {
            if (lastDeathMs == 0L || now - lastDeathMs > SACK_AFTER_DEATH_MS) {
                decide("§c" + prize + "§8 went into a sack, but no " + quarry.name().get()
                        + " had died near you; ignored");
                return;
            }
            accept(prize, true, now);
            return;
        }
        boolean anotherInSight = !sightings.isEmpty();
        Reveal<P> to = target();
        if (anotherInSight && to.running() && to.acceptsSecond()) {
            // A run is playing and another of these is still up: this may be that one's drop, a tick
            // ahead of its death. Held a moment so the second totem can open first.
            if (pending.isEmpty()) {
                pendingSinceMs = now;
                pendingForNextKill = true;
            }
            pending.add(prize);
            return;
        }
        if (lastDeathMs != 0L && now - lastDeathMs <= DEATH_BEFORE_ITEM_MS) {
            accept(prize, false, now);
            return;
        }
        // No death yet. The item came in on the tick of the kill, and the nametag going out or the loot
        // share naming the creature is a moment behind it - or it is not a drop from one of these at
        // all. It waits for that, briefly - see settlePending. It used to wait only while one of these
        // was in sight, and a loot shared kill out of range lost its drop.
        if (pending.isEmpty()) {
            pendingSinceMs = now;
            pendingForNextKill = false;
        }
        pending.add(prize);
    }

    /** Delivers drops that were waiting for the nametag, or lets them go. */
    private void settlePending(long now) {
        if (pending.isEmpty()) {
            return;
        }
        boolean deathFits = pendingForNextKill
                // Waiting on the next kill: only a death after the item arrived settles it - or, once
                // the wait is over, the death that was already there, whose run it then joins.
                ? lastDeathMs >= pendingSinceMs
                        || (now - pendingSinceMs > SECOND_KILL_WAIT_MS && lastDeathMs != 0L
                                && pendingSinceMs - lastDeathMs <= DEATH_BEFORE_ITEM_MS)
                : lastDeathMs != 0L && lastDeathMs >= pendingSinceMs - DEATH_BEFORE_ITEM_MS;
        if (deathFits) {
            List<P> ready = new ArrayList<>(pending);
            pending.clear();
            pendingForNextKill = false;
            for (P prize : ready) {
                accept(prize, false, now);
            }
        } else if (now - pendingSinceMs > ITEM_BEFORE_DEATH_MS && pendingLineMs == 0L) {
            // Not while a line is still waiting to say whose creature died: that may yet be the death.
            for (P prize : pending) {
                decide("§c" + prize + "§8 arrived with no " + quarry.name().get()
                        + " dying near you; ignored");
            }
            pending.clear();
            pendingForNextKill = false;
        }
    }

    /** A drop that belongs to a death next to you. What happens to it depends on what is on screen. */
    private void accept(P prize, boolean viaSack, long now) {
        Reveal<P> to = target();
        boolean animating = !to.idle();
        if (animating && ignoredKillDuringRun) {
            decide("§c" + prize + "§8 ignored; a second kill happened this run");
            return;
        }
        if (!animating && lastRunStartMs != 0L && lastRunStartMs >= lastDeathMs - DEATH_BEFORE_ITEM_MS) {
            // The reveal for this kill has already played - a sack report that came in after it, or
            // an item that arrived after the animation was skipped. Too late to show, and it still
            // dropped: counted, and stamped. Starting a second reveal for the same kill would be the
            // animation playing twice. A kill that was only counted has its late drop only counted.
            decide("§e" + prize + "§8 " + (viaSack ? "reported by the sack" : "arrived")
                    + " after the " + (lastRunCounted ? "kill was counted" : "reveal") + "; counted");
            SkyMaxx.LOGGER.info("[SkyMaxx] {} arrived after the reveal; counted", prize);
            (lastRunCounted ? tally : reveal).lateDrop(prize);
            return;
        }
        String unshown = animating ? null : whyNotShown();
        if (unshown != null) {
            // No reveal for it - but it dropped, and it is counted (2026-09-25). It used to be thrown away.
            to = tally;
        }

        // Logged at info rather than under debug. This is the one line that says the reveal was going
        // to be right, and it costs one line per drop, which is a handful in an evening.
        SkyMaxx.LOGGER.info("[SkyMaxx] drop recognised as {} ({})", prize,
                viaSack ? "sack" : "inventory");
        decide("§a" + prize + "§8 from your " + (viaSack ? "sack" : "inventory")
                + (to == tally ? "; counted, " + (unshown != null ? unshown : "not shown") : ""));
        if (!to.running()) {
            // Ours, and about to become the run. Remembered so that the kill this same creature is
            // about to be recognised by is not then taken for a second one.
            startedFromDropMs = now;
            lastRunStartMs = now;
            lastRunCounted = to == tally;
        }
        to.notifyDrop(prize);
    }

    /**
     * Why a kill starting now would get no reveal - this creature's gambling is switched off, or the other
     * creature's reveal has the screen - or null when it would be shown. Either way it is counted.
     */
    private String whyNotShown() {
        if (!revealing()) {
            return quarry.name().get() + " gambling is off";
        }
        if (screenClaimedElsewhere.get()) {
            return "the other reveal owns the screen";
        }
        return null;
    }

    private void decide(String line) {
        decisions.addLast(line);
        while (decisions.size() > LOG_LINES) {
            decisions.removeFirst();
        }
        if (cfg.debug) {
            SkyMaxx.LOGGER.info("[SkyMaxx] {}", DropLines.stripFormatting(line));
        }
    }

    /** What was decided about the last few kills and drops, oldest first. */
    public List<String> recentDecisions() {
        return new ArrayList<>(decisions);
    }

    // ------------------------------------------------------------------ tick

    public void onTick() {
        Minecraft mc = Minecraft.getInstance();
        if (!watching() || mc.level == null || mc.player == null) {
            reset();
            return;
        }

        ticksInWorld++;
        if (target().idle()) {
            ignoredKillDuringRun = false;
            startedFromDropMs = 0L;
        }

        Vec3 playerPos = mc.player.position();
        boolean teleported = lastPlayerPos != null
                && playerPos.distanceToSqr(lastPlayerPos) > TELEPORT_DISTANCE_SQ;
        lastPlayerPos = playerPos;

        int entityCount = mc.level.getEntityCount();
        boolean bulkUnload = lastEntityCount > 20
                && entityCount < lastEntityCount * BULK_UNLOAD_FRACTION;
        lastEntityCount = entityCount;

        long now = System.currentTimeMillis();
        // Kills counted with no reveal, written down once their drops have had time to arrive.
        tally.tick(now);
        if (mc.player.fishing != null) {
            // Where a catch of yours is going to come up. See CATCH_REACH.
            lastHookPos = mc.player.fishing.position();
            lastHookMs = now;
        }
        long tick = ++tickCount;
        double radiusSq = cfg.killRadius * cfg.killRadius;
        // In range: what can arm the pre-roll and hold the game's sounds back. Everything that matches
        // is tracked, wherever it is - see Sighting.
        Map<Integer, Sighting> current = new HashMap<>();
        Set<Integer> matched = new HashSet<>();

        for (Entity entity : mc.level.entitiesForRendering()) {
            if (!matchesName(entity)) {
                continue;
            }
            double distanceSq = entity.distanceToSqr(mc.player);
            Sighting sighting = sightings.get(entity.getId());
            if (sighting == null) {
                sighting = new Sighting();
                sighting.id = entity.getId();
                sighting.firstSeenMs = now;
                sighting.x = entity.getX();
                sighting.y = entity.getY();
                sighting.z = entity.getZ();
                // Surfaced just after your catch message, where your hook was: this is the one you
                // caught. A double hook brings up two, and both are yours. Somebody else's surfacing at
                // the same moment further off is not - see CATCH_REACH and resolveCatch.
                if (lastCatchMs != 0L && now - lastCatchMs <= CATCH_AFTER_MS && nearCatch(sighting)) {
                    sighting.owned = true;
                    catchResolved = true;
                }
                sightings.put(entity.getId(), sighting);
            }
            sighting.ticksSeen++;
            sighting.lastMatchTick = tick;
            sighting.lastDistanceSq = distanceSq;
            sighting.x = entity.getX();
            sighting.y = entity.getY();
            sighting.z = entity.getZ();
            String tag = nameOf(entity);
            sighting.health = NameplateHealth.fraction(tag);
            sighting.currentHealth = NameplateHealth.current(tag);
            sighting.maxHealth = NameplateHealth.max(tag);
            matched.add(entity.getId());
            if (distanceSq <= radiusSq) {
                current.put(entity.getId(), sighting);
            }
        }

        if (!current.isEmpty()) {
            lastCreatureNearbyMs = now;
            for (Sighting sighting : current.values()) {
                if (sighting.owned) {
                    lastOwnedNearbyMs = now;
                    break;
                }
            }
        }

        // Claim the screen before the creature dies rather than after - for one of yours, or one you are
        // helping to kill. See aboutToDie.
        if (revealing() && !screenClaimedElsewhere.get() && aboutToDie(current, now)) {
            reveal.arm();
        }

        // Gone from the world. One whose entity is still there is kept, however far away it has got and
        // whatever its nametag says now, until it goes too - or until it has not been itself for a long
        // while, when it is let go.
        List<Sighting> gone = new ArrayList<>();
        for (var it = sightings.entrySet().iterator(); it.hasNext(); ) {
            Sighting sighting = it.next().getValue();
            if (matched.contains(sighting.id)) {
                continue;
            }
            Entity still = mc.level.getEntity(sighting.id);
            if (still != null) {
                sighting.lastDistanceSq = still.distanceToSqr(mc.player);
                if (tick - sighting.lastMatchTick > FORGET_NAMELESS_TICKS) {
                    it.remove();
                }
                continue;
            }
            it.remove();
            gone.add(sighting);
        }

        while (!unclaimedDeaths.isEmpty() && now - unclaimedDeaths.peekFirst() > LOOT_SHARE_WINDOW_MS) {
            unclaimedDeaths.removeFirst();
        }

        // A catch whose creature surfaced further from the hook than CATCH_REACH is still yours.
        resolveCatch(now);
        while (!recentlyGone.isEmpty() && now - recentlyGone.peekFirst().ms() > LINE_MATCH_MS * 2) {
            recentlyGone.removeFirst();
        }

        if (!gone.isEmpty()) {
            gone.sort(Comparator.comparingDouble(s -> s.lastDistanceSq));
            List<Sighting> deaths = bodies(gone);
            for (Sighting sighting : deaths) {
                if (!teleported && sighting.lastDistanceSq <= radiusSq * 2.25D) {
                    // Whose went out near you, whether or not it passes for a death below: a loot share or
                    // a charm line beside it says it was one. See ownOnlyLine.
                    recentlyGone.addLast(new Gone(now, sighting.owned));
                }
                String refused = whyNotDeath(sighting, deaths.size(), teleported, bulkUnload, radiusSq, tick);
                if (cfg.debug) {
                    SkyMaxx.LOGGER.info("[SkyMaxx] {} {} vanished; {}; {}", deaths.size(),
                            quarry.name().get(), describe(sighting, deaths.size(), teleported, bulkUnload),
                            refused == null ? "a death" : refused);
                }
                if (refused != null) {
                    // Said in the drop log too, when it was close enough to have mattered: a kill that
                    // did not play should be answerable from /skymaxx droplog without a debug build.
                    if (sighting.lastDistanceSq <= radiusSq * 2.25D && sighting.ticksSeen >= MIN_SIGHTING_TICKS) {
                        decide("§8A " + quarry.name().get() + (sighting.owned ? " of yours" : "")
                                + " went out of sight, not counted: " + refused);
                    }
                    continue;
                }
                onDeath(sighting, now);
            }
        }
        // A line waiting to find out whose creature it was about, now the nametags have had their say.
        settlePendingLine(now);
        // After the kill has had its chance to start the run, so a drop waiting on this death raises
        // the run it belongs to rather than starting one of its own.
        settlePending(now);
    }

    /** One of these died next to you. Whether it plays depends on whose it was. */
    private void onDeath(Sighting sighting, long now) {
        if (ownOnly() && !sighting.owned) {
            // Somebody else's. With own catches only it is not a death that concerns you at all: no
            // reveal, and nothing that arrives in your inventory beside it is read as its drop.
            decide("§8A " + quarry.name().get() + " you did not fish up died near you; own catches only");
            return;
        }
        lastDeathMs = now;
        if (deathsAlreadyShared > 0 && now - lastNamedShareMs <= NAMED_SHARE_WINDOW_MS) {
            // The creature a loot share or a charm line already started the reveal for, going out after
            // it. Checked before whose it was: the charm line comes for your own kills too, a tick ahead
            // of the nametag, and taking the nametag for a second kill would stand a second totem up.
            deathsAlreadyShared--;
            if (sighting.owned) {
                lastOwnedDeathMs = now;
            }
            decide("§8The " + quarry.name().get() + " from that line went out of sight");
            return;
        }
        if (sighting.owned) {
            lastOwnedDeathMs = now;
            if (now - lastLootShareMs <= LOOT_SHARE_WINDOW_MS) {
                // Its own loot share, if another player took the last hit. Not for anybody else.
                lastLootShareMs = 0L;
            }
            decide("§aYour " + quarry.name().get() + " died");
            kill(now);
            return;
        }
        if (lastLootShareMs != 0L && now - lastLootShareMs <= LOOT_SHARE_WINDOW_MS) {
            lastLootShareMs = 0L;
            decide("§aLoot share on a " + quarry.name().get() + " that died next to you");
            kill(now);
            return;
        }
        // Not yours - unless the loot share message is a moment behind it.
        unclaimedDeaths.addLast(now);
        decide("§8A " + quarry.name().get() + " you did not fish up died near you; no loot share yet");
    }

    /**
     * A kill of yours. Starts the reveal, opens a second one beside it, is counted with no reveal, or is
     * dropped.
     */
    private void kill(long now) {
        Reveal<P> to = target();
        if (to.running()) {
            if (startedFromDropMs != 0L && now - startedFromDropMs < SAME_KILL_MS) {
                // Not a second creature: the death whose drop started the run a moment ago.
                startedFromDropMs = 0L;
                if (cfg.debug) {
                    SkyMaxx.LOGGER.info("[SkyMaxx] the kill behind the drop that started this run");
                }
                return;
            }
            if (to == reveal && !revealing()) {
                // Gambling switched off with a run still playing: that one plays out, and this one is counted.
                countOnly(now, quarry.name().get() + " gambling is off");
                return;
            }
            if (to.acceptsSecond()) {
                lastRunStartMs = now;
                lastRunCounted = to == tally;
                decide(to == tally ? "§eA second " + quarry.name().get() + " of yours died; counted, not shown"
                        : "§aA second " + quarry.name().get() + " died mid-animation; showing it alongside");
                to.begin();
                return;
            }
            // A second one went down while the run from the first is still playing, and this reveal
            // cannot show two. It is not queued and it does not interrupt: the animation plays out.
            ignoredKillDuringRun = true;
            decide("§8A second " + quarry.name().get() + " died mid-animation; this reveal shows one");
            return;
        }
        String unshown = whyNotShown();
        if (unshown != null) {
            // It used to be dropped here, uncounted - and with the gambling switched off, never even seen.
            ignoredKillDuringRun = false;
            countOnly(now, unshown);
            return;
        }
        lastRunCounted = false;
        lastRunStartMs = now;
        ignoredKillDuringRun = false;
        reveal.begin();
    }

    /** A kill of yours with no reveal: written down all the same. See {@link KillTally}. */
    private void countOnly(long now, String why) {
        lastRunStartMs = now;
        lastRunCounted = true;
        decide("§eA " + quarry.name().get() + " of yours died; counted, " + why);
        tally.begin();
    }

    /**
     * Whether one of these in sight, that is yours or that you are helping to kill, is close enough to
     * death, and close enough to you, that the kill is worth getting in front of.
     *
     * <p>Measured against {@code muteFromHealth} as an <b>absolute</b> number rather than a fraction,
     * because a SkyBlock boss tag often shows only what is left and there is no maximum to divide by.
     *
     * <p><b>Whose.</b> Until 2026-09-19 only a creature you fished up could arm it. But most of these
     * are killed in parties, where the catch is somebody else's and yours is the loot share - and the
     * share is only said once the creature is dead, which is too late to get in front of anything. So
     * none of those kills ever lost the HUD or the sound before the kill (the user, 2026-09-19: "fix the
     * gui and sounds not getting removed before the kill of a tiki/boa at the hp threshold"; that day's
     * chat log is loot shares from start to end). Now anybody's counts too while you have had a loot
     * share on anything in the last {@link #SHARING_LATELY_MS}: you are fighting other people's catches,
     * so this one is very likely yours to share. Somebody else's fight next to you, when you have not been
     * sharing, is still left alone - and a pre-roll that turns out not to have been yours lifts on its
     * own a moment after the death, without a reveal.
     */
    private boolean aboutToDie(Map<Integer, Sighting> current, long now) {
        double threshold = quarry.muteFromHealth().get();
        double radiusSq = cfg.killRadius * cfg.killRadius * CLOSE_ENOUGH * CLOSE_ENOUGH;
        // With own catches only, loot sharing lately counts for nothing: only yours claim the screen.
        boolean sharing = !ownOnly() && lastAnyShareMs != 0L && now - lastAnyShareMs <= SHARING_LATELY_MS;
        for (Sighting sighting : current.values()) {
            if (!(sighting.owned || sharing)
                    || sighting.ticksSeen < MIN_SIGHTING_TICKS
                    || sighting.lastDistanceSq > radiusSq
                    || sighting.currentHealth < 0.0F
                    || sighting.currentHealth > threshold) {
                continue;
            }
            // A creature that could never have had more than the threshold is not the one this is
            // for - a second lock on the door the name exclusions already close.
            if (sighting.maxHealth >= 0.0F && sighting.maxHealth <= threshold) {
                continue;
            }
            return true;
        }
        return false;
    }

    /**
     * The nametags that went out this tick, as creatures: one each, unless this creature carries several
     * - see {@link Quarry#manyNametags()} - when every tag within {@link #PART_OF_SAME_BODY} of another
     * is the same body going out, and the one nearest you stands for it. Nearest first.
     */
    private List<Sighting> bodies(List<Sighting> gone) {
        if (!quarry.manyNametags() || gone.size() < 2) {
            return gone;
        }
        List<Sighting> out = new ArrayList<>();
        double reachSq = PART_OF_SAME_BODY * PART_OF_SAME_BODY;
        for (Sighting sighting : gone) {
            Sighting body = null;
            for (Sighting kept : out) {
                double dx = kept.x - sighting.x;
                double dy = kept.y - sighting.y;
                double dz = kept.z - sighting.z;
                if (dx * dx + dy * dy + dz * dz <= reachSq) {
                    body = kept;
                    break;
                }
            }
            if (body == null) {
                out.add(sighting);
            } else {
                // One of your segments makes the body yours; the most of it seen is how long it was seen.
                body.owned |= sighting.owned;
                body.ticksSeen = Math.max(body.ticksSeen, sighting.ticksSeen);
                body.lastMatchTick = Math.max(body.lastMatchTick, sighting.lastMatchTick);
                if (sighting.health >= 0.0F && (body.health < 0.0F || sighting.health < body.health)) {
                    body.health = sighting.health;
                }
            }
        }
        return out;
    }

    /**
     * Why a disappearance does not look like the creature dying next to you - the world moving under
     * you, a despawn, a creature too far off to be yours to see - or null when it does.
     */
    private String whyNotDeath(Sighting sighting, int vanished, boolean teleported, boolean bulkUnload,
                               double radiusSq, long tick) {
        if (sighting == null) {
            return "nothing tracked";
        }
        if (teleported) {
            return "you moved too far in one tick";
        }
        if (bulkUnload || vanished > BULK_VANISH) {
            return "the world unloaded around it";
        }
        if (ticksInWorld < SETTLE_TICKS) {
            return "the world was still loading";
        }
        if (sighting.ticksSeen < MIN_SIGHTING_TICKS) {
            return "seen for only " + sighting.ticksSeen + " ticks";
        }
        if (tick - sighting.lastMatchTick > NAME_LOST_GRACE_TICKS) {
            return "its nametag had changed long before";
        }
        // Your own is followed out to the whole radius; anybody else's only well inside it, where the
        // edge of what the server sends you cannot unload it.
        double reach = sighting.owned ? 1.0D : CLOSE_ENOUGH;
        if (sighting.lastDistanceSq > radiusSq * reach * reach) {
            return String.format(Locale.ROOT, "%.0f blocks away", Math.sqrt(sighting.lastDistanceSq));
        }
        if (sighting.health >= 0.0F && sighting.health > DEATH_HEALTH_FRACTION) {
            return String.format(Locale.ROOT, "still at %.0f%% health", sighting.health * 100.0F);
        }
        return null;
    }

    private String describe(Sighting sighting, int vanished, boolean teleported, boolean bulkUnload) {
        if (sighting == null) {
            return "nothing tracked";
        }
        return String.format(
                "seen=%dt dist=%.1f health=%s yours=%b vanished=%d teleport=%b unload=%b",
                sighting.ticksSeen, Math.sqrt(sighting.lastDistanceSq),
                sighting.health < 0 ? "unknown" : String.format("%.0f%%", sighting.health * 100),
                sighting.owned, vanished, teleported, bulkUnload);
    }

    /**
     * The Wiki Tiki summons "Wiki Tiki Laser Totem" adds. Their names contain the creature name, so
     * a plain substring test fires the animation every time you break one - the exclusion list is
     * what keeps the reveal for the creature itself.
     */
    private boolean matchesName(Entity entity) {
        Component name = entity.getCustomName();
        if (name == null) {
            return false;
        }
        String clean = DropLines.stripFormatting(name.getString());
        String wanted = quarry.name().get();
        if (wanted == null || wanted.isBlank() || !clean.contains(wanted)) {
            return false;
        }
        String excludes = quarry.excludeNames().get();
        if (excludes == null || excludes.isBlank()) {
            return true;
        }
        String lower = clean.toLowerCase(Locale.ROOT);
        for (String exclude : excludes.split(",")) {
            String trimmed = exclude.trim().toLowerCase(Locale.ROOT);
            if (!trimmed.isEmpty() && lower.contains(trimmed)) {
                return false;
            }
        }
        return true;
    }

    /** The nameplate with its colour codes stripped, or an empty string when it has none. */
    private static String nameOf(Entity entity) {
        Component name = entity.getCustomName();
        return name == null ? "" : DropLines.stripFormatting(name.getString());
    }

    // ------------------------------------------------------------- lifecycle

    public void reset() {
        // A kill still waiting for its drops happened all the same: written down with what it has.
        tally.flush();
        lastRunCounted = false;
        sightings.clear();
        pending.clear();
        pendingForNextKill = false;
        unclaimedDeaths.clear();
        ignoredKillDuringRun = false;
        startedFromDropMs = 0L;
        ticksInWorld = 0;
        lastEntityCount = 0;
        lastPlayerPos = null;
        lastDeathMs = 0L;
        lastCatchMs = 0L;
        lastLootShareMs = 0L;
        lastNamedShareMs = 0L;
        deathsAlreadyShared = 0;
        lastOwnedDeathMs = 0L;
        catchPos = null;
        catchResolved = true;
        lastHookPos = null;
        lastHookMs = 0L;
        recentlyGone.clear();
        pendingLineMs = 0L;
    }

    /** Whether only creatures you fished up yourself count: the per-creature switch. */
    private boolean ownOnly() {
        return Boolean.TRUE.equals(quarry.ownOnly().get());
    }

    /**
     * Whether this detector is looking at all: anywhere it may, whatever the creature's gambling switch
     * says. With the switch off it still has to see the kills to count them (2026-09-25) - it only stops
     * showing them. See {@link #revealing}.
     */
    private boolean watching() {
        return !cfg.requireSkyblock || onHypixel();
    }

    /**
     * Whether this creature's kills are shown: its gambling switched on. Everything a reveal does ahead of
     * the kill - claiming the screen, holding the game's sounds back - is for this alone.
     */
    private boolean revealing() {
        return Boolean.TRUE.equals(quarry.enabled().get()) && watching();
    }

    /**
     * Where the next kill or drop goes: the reveal, or - with this creature's gambling switched off - the
     * tally that only counts it. Either one already busy with a kill keeps it, so a switch flipped part way
     * through a run neither cuts the run short nor counts its kill twice.
     */
    private Reveal<P> target() {
        if (!reveal.idle()) {
            return reveal;
        }
        if (!tally.idle()) {
            return tally;
        }
        return revealing() ? reveal : tally;
    }

    /** Cheap server check so an animation cannot fire on an unrelated server or in singleplayer. */
    public static boolean onHypixel() {
        // Butcher's own check: the same test, and a development run always passes.
        return com.butcher.Safety.onHypixel();
    }
}
