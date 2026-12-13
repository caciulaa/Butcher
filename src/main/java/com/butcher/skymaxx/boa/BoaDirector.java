package com.butcher.skymaxx.boa;

import com.butcher.skymaxx.audio.BoaAudio;
import com.butcher.skymaxx.config.TikiConfig;
import com.butcher.skymaxx.config.TikiStats;
import com.butcher.skymaxx.detect.SeaCreatureDetector;

import java.util.ArrayList;
import java.util.EnumSet;
import java.util.List;
import java.util.Random;

/**
 * The state machine behind one Titanoboa reveal: a chamber loads, a rifle comes up, and the snake is
 * shot down segment by segment for as far as the drop allows.
 *
 * <p>Driven from the render loop with a real time delta, like the totem, and free of Minecraft so the
 * whole run can be stepped through offline - see {@code tools/RenderBoa.java}, which draws frames of
 * it, and {@code tools/RenderAudio.java}, which renders its sound.
 *
 * <h2>What it borrows from the totem, unchanged</h2>
 *
 * <p>Everything about <em>not spoiling the drop</em>. The screen and the sound are claimed while the
 * creature is still alive ({@link #arm}), the HUD and every Minecraft sound are refused for as long
 * as {@link #owningScreen} says so, a drop can only ever raise what the run is heading for, and a
 * stalled clock is aborted by the client tick. A second kill during a run gets a rifle of its own
 * beside this one - see "Two at once" below.
 *
 * <h2>Two at once</h2>
 *
 * <p>Asked for 2026-09-21, after the first double was taken out on 2026-09-13 for looking buggy, and
 * reshaped 2026-09-22. <b>Only one chamber is ever loaded on screen</b>: a second Titanoboa killed while
 * the first is still loading waits, unseen ({@link Phase#JOIN}), and once the first has zoomed into its
 * scope that one scope splits into two - the first sliding into the left half as the second opens its
 * own on the right, with a chamber of its own rolled at that moment and shown in its ammo counter. A
 * second killed later than that simply splits the scope there and then. Each is cut to its own half of
 * the screen so nothing of one - the bayou, the black round the lens - can stand over the other.
 *
 * <p>A run that runs dry or gets away beside one still going leaves in a hurry and the other pans back
 * into one scope in the middle. A run that finds its drop while the other is still shooting holds it
 * floating over the water ({@link Phase#HOLD}), glittering, until the other has finished - a head shot
 * then does not burst, but gives its drop up the way the fourth segment gives up a Lily Pad - and then the
 * better of the two drops is revealed the ordinary way, over the whole screen, and the lesser one's scope
 * goes. Everything else follows the totem's pair: one of them carries the music and the whole mix comes
 * down a little while both are shooting; stamps are held until the pair is done, and two of them land
 * together as a combo. Two is the limit. Escape works in two
 * steps here ({@link #skipStep}): the first cuts past the loading to the scope, the second to the answer,
 * and neither changes it.
 *
 * <h2>The pacing</h2>
 *
 * <p>Every beat gets longer the closer the rifle gets to the head. The aim on the tail is half a
 * second and the aim on the head is nearly two, with the music dropping out under it; the bullet
 * at the head flies in slow motion whether it is going to hit or not, so the slow motion itself
 * never tells you anything. The last round in the chamber gets the same treatment wherever it is
 * aimed. That is the anticipation spin - the last reel running long - and it gives nothing away,
 * because the length of a beat is fixed by where the run is and never by how it ends.
 *
 * <p>The chamber is the exception, and deliberately so: it fills at one steady rhythm from the first
 * round to the last, because what it loads has already been decided and a minute of suspense about
 * a number is a minute spent on nothing. Three multipliers - the loading, the shooting and the
 * ending - sit on top of the master pace, so the parts worth waiting through can be waited through
 * without the rest of it being waited through too.
 */
public class BoaDirector implements SeaCreatureDetector.Reveal<BoaPrize> {

    public enum Phase {
        IDLE,
        /** The cylinder swings in and the chamber loads every round it rolled, five to eight. */
        LOAD,
        /** The cylinder spins, locks, and shrinks away into the corner as the ammo counter. */
        SPIN,
        /** The rifle comes up and the camera goes into the scope. */
        RAISE,
        /** The scope opens on the bayou and finds the snake. */
        SCOPE,
        /** Holding on the next segment. Longer every segment. */
        AIM,
        /** The shot, and the bullet in the air. */
        FIRE,
        /** Where it landed: a segment evaporating, or a splash in the water. */
        IMPACT,
        /** The fourth segment has gone: something falls out of it, or it was empty. */
        OPEN,
        /**
         * The head: it bursts - or, shot beside a run still going, it boils away and its drop comes up out
         * of the water the way a Lily Pad comes out of the fourth segment (see {@link #HEAD_GLINT_AT}).
         */
        EXPLODE,
        /**
         * One of two Titanoboas has found its drop while the other is still shooting: the item floats over
         * the water in its scope until the other has finished (2026-09-22). Then the better of the two
         * drops is revealed the ordinary way, filling the screen.
         */
        HOLD,
        /** The item, out of the scope and filling the screen. */
        REVEAL,
        /** Out of bullets: the dry click, and the snake goes under. */
        FAIL,
        /**
         * Too few rounds left to reach anything: the snake breaks off and goes under in a hurry,
         * and the run says so rather than spending its last bullets on a foregone conclusion.
         */
        ESCAPE,
        /**
         * The second of a pair, killed while the first was still loading its chamber: not drawn, and its
         * chamber not rolled yet, until the first has zoomed into its scope. Then it opens a scope of its
         * own beside it (2026-09-22: one chamber, "and after the sniper zooms in 2 scopes appear").
         */
        JOIN,
        /** Screen handed back. */
        RELEASING
    }

    /** Where the loading is up to. */
    public enum LoadStep { INTRO, FLY, SEAT, BEAT, FULL, END }

    /** Things that happened, for the picture to draw the aftermath of. */
    public enum Kind { SHOT, HIT, MISS, EVAPORATE, EMPTY, GLINT, POP, EXPLODE, RELOAD, DIVE, TOSS }

    /**
     * One thing that happened, stamped with the clock it happened on.
     *
     * <p>The picture draws everything that follows from one of these - shards, splashes, steam - as
     * a function of how long ago it was, so there is no particle state anywhere to get out of step,
     * and a frame at any moment of a run can be drawn from scratch.
     *
     * @param segment which segment, 0 the tail and 4 the head
     * @param seed    the picture's dice for this event; on a miss it also picks which way the snake
     *                got out of the way, and it is drawn at the plan so the round in the air and the
     *                miss it lands in are the same dodge
     * @param side    which way the snake jerked out of the way of a miss, and how hard, -1 to 1
     * @param near    on a miss, one that only just missed; on a shot, the last round in the chamber;
     *                on a dive, one taken in a hurry - the snake breaking off rather than going down
     *                with the last round fired; on an empty fourth segment, that the chamber is empty
     *                too, so the head is out of reach and the run ends there with no build toward it
     */
    public record Event(Kind kind, float time, int segment, int seed, float side, boolean near) {
    }

    /** Chat and the stamp, which live in Minecraft and are handed in from there. */
    public interface Hooks {
        void chat(String message);

        void stamp(BoaPrize prize, int number);
    }

    /** How long the pre-roll holds the screen with nothing drawn, in milliseconds. See the totem. */
    private static final long ARM_WINDOW_MS = 2500L;

    // ------------------------------------------------------------ the timings
    // In seconds at a pace of 1. Each one is divided by the pace of the part of the run it belongs
    // to - the loading, the shooting or the ending - which is the master pace times that part's own.

    /**
     * How much quicker the chamber loads and spins than the numbers below say, at every setting of the
     * sliders (the user, 2026-09-22: "make the base speed of the chamber loading animation quicker"). The
     * picture reads the same pace, so every beat of it stays on its sound. See {@link #chamberPace}.
     */
    public static final float CHAMBER_QUICKEN = 1.35F;

    private static final float LOAD_INTRO = 0.30F;
    private static final float LOAD_FLY = 0.13F;
    /** Each of the first five, flight included. They speed up: a chamber filling, not a queue. */
    private static final float[] LOAD_BEATS = {0.26F, 0.24F, 0.22F, 0.21F, 0.19F};
    /** The pause on five, where the chamber commits to how many it is loading. */
    private static final float LOAD_BEAT = 0.24F;
    /**
     * The sixth, seventh and eighth round, flight included.
     *
     * <p>Slower than the first five and slower each time, so a round past the fifth still lands as
     * something extra - but they are rounds going into a chamber, not an event. The chamber used to
     * stop dead and dangle each one over the gate under a build for a second or more, which is four
     * seconds of suspense about a number that has already been decided, every single kill.
     */
    private static final float[] BONUS_BEATS = {0.34F, 0.38F, 0.44F};
    /** Eight of eight, and the only thing in the loading that stops to say anything. */
    public static final float LOAD_FULL = 0.95F;
    public static final float LOAD_END = 0.22F;

    public static final float SPIN_TIME = 0.80F;
    /** The spun and locked cylinder fading away before the rifle comes up. */
    public static final float FADE_TIME = 0.38F;
    public static final float RISE_TIME = 0.70F;
    /** The rifle at the shoulder, the bolt worked. */
    public static final float HOLD_TIME = 0.22F;
    /** The camera travelling up the rifle and into the eyepiece. */
    public static final float ZOOM_TIME = 0.62F;
    public static final float IRIS_TIME = 0.40F;
    public static final float SEARCH_TIME = 0.75F;

    /**
     * The aim, per segment, tail to head.
     *
     * <p>The head's was 1.95 until 2026-09-17. It is the longest hold in the run and it is meant to
     * be, but it came directly after the beat over the empty fourth segment, and the two together
     * were most of three seconds in which nothing happened.
     */
    private static final float[] AIM = {0.62F, 0.72F, 0.92F, 1.35F, 1.55F};
    /** The bullet in the air. The head's is slow motion, whichever way it goes. */
    private static final float[] FLIGHT = {0.16F, 0.16F, 0.18F, 0.30F, 0.85F};
    /** The last round in the chamber: a longer hold, and slow motion wherever it is aimed. */
    private static final float LAST_AIM = 0.85F;
    private static final float LAST_FLIGHT = 0.72F;
    /** The freeze on a hit: a beat of nothing that says the hit mattered. */
    private static final float[] HIT_STOP = {0.06F, 0.07F, 0.09F, 0.14F, 0.22F};
    private static final float EVAPORATE = 0.52F;
    private static final float SPLASH = 0.52F;

    public static final float OPEN_TIME = 1.15F;
    /**
     * When in the opening the answer arrives: the item glints in the steam, or the steam clears on
     * nothing. Up to this moment the two look and sound exactly alike - a held breath over the place
     * the segment was - which is what makes a Lily Pad or a Bobbin' Scriptures a surprise rather
     * than something the camera already knew.
     */
    public static final float GLINT_AT = 0.48F;
    public static final float POP_AT = 0.74F;
    public static final float EXPLODE_TIME = 1.0F;
    /** How long into the explosion the head actually bursts. */
    public static final float BURST_AT = 0.16F;

    /**
     * On a pair, a head shot beside a run still going gives its drop up the way the fourth segment gives
     * up a Lily Pad (2026-09-23: "make the items dropped from the 5th segment appear cleaner, more like
     * bobbin and lily pad"): no burst, the head boils away like any segment, and the item glints and comes
     * up out of the water where it was. This is when it glints, after the head has gone. Sooner than the
     * fourth segment's {@link #GLINT_AT}: that wait is the question of whether the fourth held anything,
     * and a head that was hit always does. The pop and the end of the beat follow at the fourth's spacing.
     */
    public static final float HEAD_GLINT_AT = 0.22F;
    /** Out of rounds: the dry click, then the snake turns and goes under, head first. */
    public static final float FAIL_TIME = 2.8F;
    public static final float DIVE_AT = 0.45F;

    /**
     * The snake breaking off, because what is left in the chamber cannot reach the fourth segment.
     *
     * <p>Faster than running out: it is not a hammer falling on an empty chamber, it is a snake that
     * has had enough and goes under before the next round is even chambered.
     */
    public static final float ESCAPE_TIME = 2.35F;
    public static final float ESCAPE_DIVE_AT = 0.20F;

    /**
     * The fourth segment shown empty with the chamber empty too: how long the steam hangs on nothing
     * before the snake goes. There is no head left to hope for, so there is nothing to build - just
     * the beat it takes to read the disappointment.
     */
    public static final float SPENT_BEAT = 0.30F;

    /**
     * The fourth segment shown empty with rounds still in the chamber: how long before the rifle goes
     * to the head.
     *
     * <p>The opening is a second and a sixth long and the answer arrives half way through it, so the
     * empty fourth segment used to be followed by two thirds of a second of steam over nothing and
     * then the head's own long hold - a wait, on the one fork of the run where nothing has happened
     * (the user, 2026-09-17: "stop the big pause between the 4th and the 5th segment when you dont
     * get a bobbin or a lilypad"). The scope is already on its way over by then: the swing runs off
     * the moment the segment reads empty, not off this phase, so cutting the beat short moves the aim
     * up underneath a swing that is already happening.
     */
    public static final float EMPTY_TO_HEAD = 0.34F;

    /**
     * How long a Lily Pad or a Bobbin' Scriptures that came out of the fourth segment takes to be thrown
     * off to the left, on a kill that also dropped something in the head (2026-09-21). Quick: it is the
     * lesser find, and the rifle is already swinging over to the head.
     */
    public static final float TOSS_TIME = 0.42F;

    // ---------------------------------------------------------------- the pair

    /** How long the first run takes to slide over and make room for a second. */
    public static final float SPLIT_TIME = 0.55F;

    /** How long the run still going takes to slide back to the middle once the other has left. */
    public static final float RECENTRE_TIME = 0.85F;

    /** How fast a run that has finished beside one still going fades off its half. */
    private static final float PAIR_LEAVE_RATE = 4.5F;

    /**
     * Running dry or getting away beside a run still going: the whole ending, cut to this. The dive is
     * seen and it is gone - it does not hold its half of the screen for nothing.
     */
    private static final float PAIR_FAIL_TIME = 1.35F;

    /** How far the whole mix comes down while two snipers are shooting. */
    private static final float DUO_TRIM = 0.62F;

    /**
     * Both of a pair dropped something, and this one finished second with the lesser drop: how long its
     * item floats over the water, so it is seen, before its scope goes and the better one is revealed.
     */
    public static final float PAIR_SEEN = 1.1F;

    private final TikiConfig cfg;
    private final TikiStats stats;
    private final BoaAudio audio;
    private final Hooks hooks;
    private Random rng = new Random();

    /**
     * Every item the game gave this kill, the best one ({@link #confirmed}) included. All of them are
     * counted; the run shows the best, and a Lily Pad or a Bobbin' Scriptures on the way to it.
     */
    private final EnumSet<BoaPrize> drops = EnumSet.noneOf(BoaPrize.class);

    /**
     * A Lily Pad or a Bobbin' Scriptures that dropped beside something in the head: it comes out of the
     * fourth segment like it always does, is thrown off to the left, and the rifle carries on to the
     * head (asked for 2026-09-21). {@link BoaPrize#NONE} when there is none. Only set while the fourth
     * segment has said nothing yet, and only for an item that really dropped.
     */
    private BoaPrize extra = BoaPrize.NONE;
    /** True once {@link #extra} has come out of the fourth segment. */
    private boolean extraOut;

    // the pair - see "Two at once"
    /** The other run, on the first only. Null while there is only one. */
    private BoaDirector second;
    /** The run that opened this one, on the second. */
    private BoaDirector first;
    private boolean isSecond;
    /**
     * Where this run is drawn, 0 over the whole screen and 1 in its own half - the left for the first,
     * the right for the second - eased across for the slide between.
     */
    private float split;
    /** True on a run that ended beside one still going, so its fade out is quick. */
    private boolean hurried;
    /** A skip settles both runs at once, and nothing waits for anything. */
    private boolean forced;
    /** Whether the mix has been brought back up for a run left on its own. */
    private boolean untrimmed;
    /** True when the second run was opened by a preview rather than by a kill. */
    private boolean secondIsTest;
    /**
     * A second Titanoboa a preview is going to kill part way through the first:
     * {@code /boatest double <first> <second> <seconds>} (2026-09-22). What it dropped, and how long until
     * it dies - below zero when nothing is waiting.
     */
    private BoaPrize pendingSecond = BoaPrize.NONE;
    private float pendingSecondIn = -1.0F;
    /**
     * How long this run's drop floated over the water in {@link Phase#HOLD}, in seconds at the ending's
     * pace; 0 when it never did. The reveal carries on turning it from there.
     */
    private float holdTime;
    /**
     * In {@link Phase#HOLD}: below zero while the drop waits for the other run to finish, or how long is
     * left of the moment a lesser drop floats before its scope goes. See {@link #PAIR_SEEN}.
     */
    private float holdLeft = -1.0F;
    /** Stamps held on the first while a run of the pair is still shooting, printed once it has done. */
    private final List<BoaPrize> heldStamps = new ArrayList<>();
    private final List<Integer> heldNumbers = new ArrayList<>();

    private Phase phase = Phase.IDLE;
    /** The phase before RELEASING, so the picture knows what it is fading out of. */
    private Phase releasedFrom = Phase.IDLE;
    private float phaseTime;
    private float phaseLength;
    /** Seconds since the run began. */
    private float clock;
    /** The same, stopped during a hit-stop: what the snake and the water move on. */
    private float sceneClock;
    private float hitStop;

    private final BoaRun run = new BoaRun();
    /** What the game really dropped, whenever the line arrived. Recorded even if it cannot be shown. */
    private BoaPrize confirmed = BoaPrize.NONE;
    /** What this run ended up showing. */
    private BoaPrize shown = BoaPrize.NONE;

    private boolean forcedTest;
    private int forcedBullets;
    private boolean recorded;

    private float takeover;
    private long lastUpdateNanos;
    private long armedUntilMs;
    /** How far into the phase the run was when the screen started being handed back. */
    private float releasedTime;

    // loading
    private LoadStep loadStep = LoadStep.INTRO;
    private float loadTime;
    private float loadLength;
    private int loaded;

    // shooting
    private boolean plannedHit;
    private float plannedSide;
    private boolean plannedNear;
    /** The miss this shot would be, drawn at the plan so the flight and the miss agree on it. */
    private int plannedSeed;
    private boolean lastShot;
    private int headAttempts;
    private float aimLength;
    private float flightLength;

    // the fourth segment opening, so each beat of it speaks once
    private boolean glinted;
    private boolean popped;
    private boolean emptied;
    /** How far into the opening the fourth segment was shown empty. */
    private float emptiedAt;

    // the head opening like the fourth segment, beside a run still going - see HEAD_GLINT_AT
    private boolean headOpened;
    /** How far into {@link Phase#EXPLODE} the head has boiled away and its beat begins. */
    private float headOpenAt;
    private boolean headGlinted;
    private boolean headPopped;

    private final List<Event> events = new ArrayList<>();
    /**
     * Every hit-stop this run, as {start on the run clock, how long}, for {@link #sceneClockAt}. Picture
     * only: nothing the run decides reads it.
     */
    private final List<float[]> stops = new ArrayList<>();
    private int seeds;
    /** Fixed for a run, so anything the picture lays out at random is laid out once. */
    private int runSeed;

    public BoaDirector(TikiConfig cfg, TikiStats stats, BoaAudio audio, Hooks hooks) {
        this.cfg = cfg;
        this.stats = stats;
        this.audio = audio;
        this.hooks = hooks;
    }

    /** Fixes the dice, so an offline render or a test sees the same run every time. */
    public void seed(long seed) {
        rng = new Random(seed);
    }

    // ------------------------------------------------------------------ entry

    /** Claims the screen and the sound ahead of a kill. See the totem's arm for the whole of it. */
    @Override
    public void arm() {
        if (phase != Phase.IDLE) {
            return;
        }
        boolean wasArmed = armed();
        armedUntilMs = System.currentTimeMillis() + ARM_WINDOW_MS;
        if (!wasArmed) {
            audio.setMuted(true);
        }
    }

    public boolean armed() {
        return armedUntilMs != 0L && System.currentTimeMillis() < armedUntilMs;
    }

    @Override
    public boolean idle() {
        return phase == Phase.IDLE && !armed();
    }

    @Override
    public void begin() {
        begin(BoaPrize.NONE);
    }

    public void begin(BoaPrize known) {
        if (phase == Phase.RELEASING && !isSecond && (second == null || !second.owningScreen())) {
            // The last run is written down and only has its fade left: a new kill is a new run, not a
            // second one standing beside a scope that is leaving.
            phase = Phase.IDLE;
        }
        if (phase != Phase.IDLE) {
            // A second Titanoboa going down while this one is playing: a rifle of its own, beside this
            // one. See "Two at once".
            openSecond(known);
            return;
        }
        resetRun(known);
        if (second == null || !second.owningScreen()) {
            // On its own: in the middle, carrying the music, at the level one run is heard at.
            split = 0.0F;
            audio.setLead(true);
            audio.setEnsemble(1.0F);
        }
        enter(Phase.LOAD, 0.0F);
        float intro = secChamber(LOAD_INTRO);
        loadStep(LoadStep.INTRO, intro);
        // On this tick, before a note of it plays: this may be the first the mod has heard of the kill.
        audio.setMuted(true);
        audio.onRunStart();
        audio.onCylinderIn(intro);
    }

    /** Everything a run starts from, whichever way it starts. */
    private void resetRun(BoaPrize known) {
        run.reset();
        run.know(known);
        confirmed = run.prize();
        drops.clear();
        if (confirmed.dropped()) {
            drops.add(confirmed);
        }
        extra = BoaPrize.NONE;
        extraOut = false;
        hurried = false;
        forced = false;
        stamped = BoaPrize.NONE;
        shown = BoaPrize.NONE;
        forcedTest = false;
        forcedBullets = 0;
        recorded = false;
        events.clear();
        stops.clear();
        seeds = 0;
        runSeed = rng.nextInt();
        clock = 0.0F;
        sceneClock = 0.0F;
        hitStop = 0.0F;
        headAttempts = 0;
        loaded = 0;
        glinted = false;
        popped = false;
        emptied = false;
        headOpened = false;
        headOpenAt = 0.0F;
        headGlinted = false;
        headPopped = false;
        armedUntilMs = 0L;
        releasedTime = 0.0F;
        plannedSeed = 0;
        holdTime = 0.0F;
        holdLeft = -1.0F;
        if (!isSecond) {
            // A real kill, or a preview starting over, is not the second one an earlier preview was still
            // waiting to kill. beginTestPair sets its own after this.
            pendingSecondIn = -1.0F;
        }
    }

    /** True while the chamber, the spin or the rifle is on screen - or a second run waits for the scope. */
    private boolean loading() {
        return phase == Phase.LOAD || phase == Phase.SPIN || phase == Phase.RAISE || phase == Phase.JOIN;
    }

    // ---------------------------------------------------------------- the pair

    /**
     * A second Titanoboa died while this run is playing: its own bullets, its own rolls, in its own half
     * of the screen. Nothing is shared but the screen and the music - and the chamber, which is only ever
     * loaded once on screen: see {@link #beginJoined}.
     */
    private void openSecond(BoaPrize known) {
        if (isSecond || phase == Phase.RELEASING || (second != null && second.owningScreen())) {
            return;
        }
        if (second == null) {
            second = new BoaDirector(cfg, stats, audio.twin(), hooks);
            second.isSecond = true;
            second.first = this;
        }
        second.rng = new Random(rng.nextLong());
        second.audio.setLead(false);
        untrimmed = false;
        boolean test = secondIsTest;
        secondIsTest = false;
        second.beginJoined(known, test);
    }

    /**
     * The second run of a pair starts: no chamber of its own on screen (2026-09-22, "only play the normal
     * chamber loading animation"). While the first is still loading it waits, unseen and with its bullets
     * not rolled yet, so a drop arriving meanwhile loads its chamber exactly as it would during a loading;
     * once the first has zoomed into its scope - at once, if it already has - it opens a scope beside it.
     */
    private void beginJoined(BoaPrize known, boolean test) {
        resetRun(known);
        forcedTest = test;
        // Born standing in its own half.
        split = 1.0F;
        enter(Phase.JOIN, 0.0F);
        audio.setMuted(true);
        audio.onRunStart();
        if (first == null || !first.playing() || first.scopeOpen()) {
            joinScope();
        }
    }

    /**
     * Past the zoom into the eyepiece, with the scope open: where a second run can come up beside this
     * one. Anything later than that - the shooting, the ending - counts too.
     */
    private boolean scopeOpen() {
        return switch (phase) {
            case IDLE, LOAD, SPIN, RAISE, JOIN, RELEASING -> false;
            case SCOPE -> phaseTime >= secLoad(IRIS_TIME);
            default -> true;
        };
    }

    /**
     * The waiting second run opens its scope beside the first: its chamber is rolled from whatever is
     * known by now, straight into the counter, and the first slides over to make room as it comes up.
     */
    private void joinScope() {
        lockChamber();
        loaded = run.rolled();
        enter(Phase.SCOPE, secLoad(IRIS_TIME + SEARCH_TIME));
        audio.onScopeIn();
        if (first != null && first.playing()) {
            // Two snipers at once is two of everything, so the whole mix comes down (asked for 2026-09-21).
            first.untrimmed = false;
            audio.setEnsemble(DUO_TRIM);
        }
    }

    /** True once the second of a pair is on screen in a scope of its own, rather than waiting for one. */
    private boolean joined() {
        return phase != Phase.JOIN;
    }

    /** The other run of the pair, from either side of it, while it is on screen. Null when alone. */
    private BoaDirector other() {
        BoaDirector twin = isSecond ? first : second;
        return twin != null && twin.owningScreen() ? twin : null;
    }

    /** True while this run is on screen doing something, rather than leaving it. */
    private boolean playing() {
        return phase != Phase.IDLE && phase != Phase.RELEASING;
    }

    /** True while the other run of the pair is on screen and still doing something. */
    private boolean twinPlaying() {
        BoaDirector twin = other();
        return twin != null && twin.playing();
    }

    /** True from the moment this run runs dry or the snake breaks off until it has gone. */
    private boolean failing() {
        return phase == Phase.FAIL || phase == Phase.ESCAPE;
    }

    /** The first run of the pair: the one that holds the pair's stamps. */
    private BoaDirector owner() {
        return isSecond && first != null ? first : this;
    }

    /**
     * This run is ending beside one still shooting: the music goes to that one, from wherever its own run
     * has got to, so the drums do not stop under a rifle that is still being aimed.
     */
    private void handOverLead() {
        BoaDirector twin = other();
        if (twin == null || !twin.playing() || !audio.lead()) {
            return;
        }
        audio.setLead(false);
        twin.audio.setLead(true);
    }

    /** Prints a stamp now, or holds it while the other run is still shooting so it does not land on it. */
    private void printStamp(BoaPrize printed, int number) {
        if (hooks == null) {
            return;
        }
        BoaDirector twin = isSecond ? first : second;
        if (!forced && twin != null && twin.owningScreen() && twin.playing()) {
            owner().heldStamps.add(printed);
            owner().heldNumbers.add(number);
            return;
        }
        owner().releaseHeldStamps();
        hooks.stamp(printed, number);
    }

    private void releaseHeldStamps() {
        if (heldStamps.isEmpty() || hooks == null) {
            return;
        }
        for (int i = 0; i < heldStamps.size(); i++) {
            hooks.stamp(heldStamps.get(i), heldNumbers.get(i));
        }
        heldStamps.clear();
        heldNumbers.clear();
    }

    /**
     * True when a kill landing right now would get a rifle of its own beside this one rather than be
     * thrown away. Read by the detector. Two is the limit.
     */
    @Override
    public boolean acceptsSecond() {
        return !isSecond && playing() && (second == null || !second.owningScreen());
    }

    /**
     * Whether this drop belongs to the other run of the pair instead.
     *
     * <p>Two kills and one item, and nothing about the item says which of them it came out of. It goes
     * to a run that has not been given anything yet, the way the totem's pair shares them out - so two
     * drops are shown as two, and whichever way it is assigned the pair never shows more than dropped.
     */
    private boolean giveToSecond(BoaPrize dropped) {
        if (second == null || !second.owningScreen() || !second.playing()) {
            return false;
        }
        if (!confirmed.dropped() && canStillShow(dropped)) {
            return false;
        }
        if (!second.confirmed.dropped()) {
            second.notifyDrop(dropped);
            return true;
        }
        if (!confirmed.dropped()) {
            return false;
        }
        if (second.canStillShow(dropped)) {
            second.notifyDrop(dropped);
            return true;
        }
        return false;
    }

    /** Whether this run could still show {@code candidate} if it were told now. */
    private boolean canStillShow(BoaPrize candidate) {
        if (!playing() || recorded) {
            return false;
        }
        return !run.locked() || (revisable(candidate) && run.canShow(candidate, fourthUnseen()));
    }

    /** The other run, for the picture. Null while there is only one on screen. */
    public BoaDirector second() {
        return second != null && second.owningScreen() ? second : null;
    }

    /** True on the second run of a pair. */
    public boolean isSecond() {
        return isSecond;
    }

    /** Where this run is drawn, 0 over the whole screen and 1 in its own half. See {@link #split}. */
    public float split() {
        return split;
    }

    /**
     * The dice the backdrop is picked from. The pair shares one - two scopes on two different skies side
     * by side is two pictures, not one bayou with two snakes in it.
     */
    public int backdropSeed() {
        return isSecond && first != null ? first.runSeed : runSeed;
    }

    /**
     * A drop arrived.
     *
     * <p><b>News can only ever be raised</b>, and it is honoured for as long as the run has not shown
     * anything it would contradict: before the chamber locks it simply decides the bullet count,
     * after it the rest of the shots are drawn again for the new ending - with a reload if there are
     * not enough bullets left to get there. Once the fourth segment has gone empty a drop that lives
     * there cannot be shown, and once the run has ended nothing can; the counters still record it.
     */
    @Override
    public void notifyDrop(BoaPrize dropped) {
        if (dropped == null || !dropped.dropped()) {
            return;
        }
        if (!isSecond && giveToSecond(dropped)) {
            return;
        }
        if (phase == Phase.IDLE) {
            begin(dropped);
            return;
        }
        if (recorded) {
            // The run has already ended and been written down - skipped before the item arrived,
            // most likely. Too late to show; counted, and stamped if it prints one. Unless it is an
            // item the run already wrote down: that is one drop reported twice, not two.
            if (drops.add(dropped)) {
                confirmed = BoaPrize.best(confirmed, dropped);
                lateDrop(dropped);
            }
            return;
        }
        if (!drops.add(dropped)) {
            // The same item reported twice.
            return;
        }
        confirmed = BoaPrize.best(confirmed, dropped);
        if (!run.locked()) {
            run.know(dropped);
            considerExtra();
            return;
        }
        boolean unopened = fourthUnseen();
        BoaPrize before = run.prize();
        if (dropped.rank() <= before.rank()) {
            // Lesser than what the run is heading for. Counted either way; and a Lily Pad or a Bobbin'
            // Scriptures beside something in the head still comes out of the fourth segment on the way.
            considerExtra();
            return;
        }
        if (!revisable(dropped) || !run.canShow(dropped, unopened)) {
            return;
        }
        int added = run.raise(dropped, unopened);
        if (before.dropped() && !before.inHead() && dropped.inHead()) {
            // The run was going to end on a Lily Pad or a Bobbin' Scriptures and there is something in
            // the head as well. The fourth segment still gives up what it was going to - and if it
            // already has, that one is thrown off to the left and the rifle carries on to the head.
            extra = before;
            if (shown == before) {
                shown = BoaPrize.NONE;
                extraOut = true;
            }
        }
        considerExtra();
        if (added > 0) {
            // The segment field carries how many were loaded; a reload has no segment of its own.
            events.add(new Event(Kind.RELOAD, clock, added, nextSeed(), 0.0F, false));
            audio.onReload(added);
        }
        if (!run.over()) {
            // An empty fourth segment that had been read as the end of the run - no rounds left for
            // the head - is not the end any more: the reload is for the head.
            events.replaceAll(e -> e.kind() == Kind.EMPTY && e.near()
                    ? new Event(Kind.EMPTY, e.time(), e.segment(), e.seed(), e.side(), false) : e);
        }
        // A shot already being aimed is drawn again for the new ending. Anything later picks the new
        // ending up on its own: an impact or an empty fourth segment that would have run out of
        // bullets now finds the reload and goes back to aiming.
        if (phase == Phase.AIM) {
            plan();
        } else if (phase == Phase.ESCAPE) {
            // The snake had broken off because there was nothing left to shoot for. There is now:
            // the dive has not been drawn yet, so it never happened, and the rifle goes back up.
            events.removeIf(e -> e.kind() == Kind.DIVE);
            startAim();
        }
    }


    /**
     * A drop reported after this kill's run had already played - most likely a Condensed Lily Pad
     * that went into a sack, which Hypixel reports in batches, or an item that arrived after the run
     * was skipped. Too late to show; the counters still get it, and a drop that prints a stamp prints
     * it.
     */
    @Override
    public void lateDrop(BoaPrize dropped) {
        if (dropped == null || !dropped.dropped() || forcedTest) {
            return;
        }
        stats.count(dropped);
        stats.boaDryStreak = 0;
        stats.save();
        if (dropped.stamps()) {
            // Held like any other stamp while the other run of a pair is still shooting.
            printStamp(dropped, stats.stampCount(dropped));
        }
    }

    /**
     * Shows a Lily Pad or a Bobbin' Scriptures that dropped beside something in the head: it comes out of
     * the fourth segment, and the rifle carries on to the head. Only while the fourth segment has not
     * said anything yet, and - like the totem's Scriptures on the third mask - only on a run of its own:
     * on a pair the two items are the two runs' to share out.
     */
    private void considerExtra() {
        if (extra.dropped() || !run.prize().inHead() || isSecond || second() != null) {
            return;
        }
        if (run.locked() && run.hits() >= BoaPrize.SEGMENTS - 1 && !fourthUnseen()) {
            return;
        }
        BoaPrize best = BoaPrize.NONE;
        for (BoaPrize drop : drops) {
            if (drop.dropped() && !drop.inHead() && drop.rank() > best.rank()) {
                best = drop;
            }
        }
        extra = best;
    }

    /** True while nothing has ended: a raise can still be shown without contradicting anything. */
    private boolean revisable() {
        return revisable(BoaPrize.NONE);
    }

    /**
     * @param raisingTo what the run would be raised to. Something in the head can still be shown after
     *                  the fourth segment gave up a Lily Pad or a Bobbin' Scriptures, right up until the
     *                  reveal of it begins: the head is still there to shoot.
     */
    private boolean revisable(BoaPrize raisingTo) {
        return switch (phase) {
            case LOAD, SPIN, RAISE, JOIN, SCOPE, AIM, FIRE, IMPACT -> true;
            case OPEN -> fourthUnseen() || run.prize() == BoaPrize.NONE || run.prize().inHead()
                    || (raisingTo != null && raisingTo.inHead());
            // Only while the snake has not actually started going under: nothing has been shown yet.
            case ESCAPE -> phaseTime < secEnd(ESCAPE_DIVE_AT);
            default -> false;
        };
    }

    /**
     * True while the fourth segment has been shot off and nothing has been said about what was in it:
     * it is boiling away, or the steam is hanging where it was. Whatever the game says now can still
     * be what was inside, or the reason it was empty.
     */
    private boolean fourthUnseen() {
        return (phase == Phase.IMPACT || phase == Phase.OPEN)
                && run.hits() == BoaPrize.SEGMENTS - 1 && !glinted && !emptied;
    }

    /** A preview of one prize, played exactly as it would be if it had dropped. */
    public void beginTest(BoaPrize forced) {
        beginTest(forced, 0);
    }

    /** A preview with a named bullet count, 5 to 8, or 0 to roll one as a real kill would. */
    public void beginTest(BoaPrize forced, int bullets) {
        dropPair();
        phase = Phase.IDLE;
        split = 0.0F;
        begin(forced == null ? BoaPrize.NONE : forced);
        forcedTest = true;
        forcedBullets = bullets;
    }

    /**
     * {@code /boapreview}: a kill played exactly as a real one is, with whatever it dropped rolled at the
     * real drop rates by the caller - so almost always nothing, and the chamber loads the way it would for
     * a real kill of that kind. Nothing can be chosen, and nothing is written down. Never two at once.
     *
     * @param rolled what the dice said this kill dropped; empty for nothing
     */
    public void beginPreview(List<BoaPrize> rolled) {
        beginTest(BoaPrize.NONE, 0);
        // Still loading, so every item is taken exactly as a real drop landing with the kill.
        for (BoaPrize drop : rolled) {
            notifyDrop(drop);
        }
    }

    /** Two at once, for the one account that may preview a chosen outcome: what a double looks like. */
    public void beginTestPair(BoaPrize firstPrize, BoaPrize secondPrize) {
        beginTestPair(firstPrize, secondPrize, 0.0F);
    }

    /**
     * {@code /boatest double <first> <second> [seconds]}: two Titanoboas, the second killed that many
     * seconds after the first (2026-09-22) - 0 is both at once. The second is taken exactly as a second
     * kill is: it waits for the first's scope, opens beside it, or - once the first has finished - is a
     * run of its own.
     */
    public void beginTestPair(BoaPrize firstPrize, BoaPrize secondPrize, float delaySeconds) {
        beginTest(firstPrize, 0);
        pendingSecond = secondPrize == null ? BoaPrize.NONE : secondPrize;
        pendingSecondIn = Math.max(0.0F, delaySeconds);
        if (pendingSecondIn <= 0.0F) {
            openPendingSecond();
        }
    }

    /**
     * {@code /boatest <drop> <drop> [bullets]}: one Titanoboa that dropped both (2026-09-22, "let me also
     * test an animation with 2 drops"). Played as a real kill with the two items is: the better one is
     * where the run ends, and a Lily Pad or a Bobbin' Scriptures beside something in the head comes out of
     * the fourth segment on the way and is thrown off to the left.
     */
    public void beginTestDrops(BoaPrize a, BoaPrize b, int bullets) {
        BoaPrize best = BoaPrize.best(a, b);
        BoaPrize other = best == a ? b : a;
        beginTest(best, bullets);
        // Still loading, so it is taken exactly as a second item landing with the kill.
        notifyDrop(other);
    }

    /** The second kill of a delayed preview pair, now - or, if the first is past taking one, a run of its own. */
    private void openPendingSecond() {
        BoaPrize next = pendingSecond;
        if (acceptsSecond()) {
            pendingSecondIn = -1.0F;
            pendingSecond = BoaPrize.NONE;
            secondIsTest = true;
            openSecond(next);
            return;
        }
        boolean free = !owningScreen()
                || (phase == Phase.RELEASING && (second == null || !second.owningScreen()));
        if (free) {
            // As a real kill during the fade would be: a fresh run, not one beside a scope that is leaving.
            pendingSecondIn = -1.0F;
            pendingSecond = BoaPrize.NONE;
            beginTest(next, 0);
        }
        // Otherwise the first is still leaving the screen: asked again next frame.
    }

    /** Lets go of a pair's second run, for a preview that takes the screen over from scratch. */
    private void dropPair() {
        if (second != null) {
            second.abort();
            second = null;
        }
        heldStamps.clear();
        heldNumbers.clear();
        audio.setEnsemble(1.0F);
        audio.setLead(true);
    }

    /**
     * Escape, or the inventory key: the first press cuts past the loading to the scope, and a press
     * once the shooting has started cuts to the answer.
     */
    public void skipStep() {
        if (second != null) {
            second.skipStep();
        }
        if (loading()) {
            skipToShooting();
        } else {
            skipOnly();
        }
    }

    /**
     * Cut to the scope.
     *
     * <p>The chamber locks on whatever is known by now, exactly as it would have at the end of the
     * fifth round, and the scope opens on the snake with every round in it. Nothing has been fired,
     * so nothing about the answer has been decided that the loading would not have decided anyway.
     */
    public void skipToShooting() {
        if (phase == Phase.JOIN) {
            // A second run waiting on the first's scope: the first is cutting to it, so this one comes up
            // beside it now.
            joinScope();
            return;
        }
        if (phase != Phase.LOAD && phase != Phase.SPIN && phase != Phase.RAISE) {
            return;
        }
        lockChamber();
        loaded = run.rolled();
        audio.onSkipToScope();
        enter(Phase.SCOPE, secLoad(IRIS_TIME + SEARCH_TIME));
        audio.onScopeIn();
    }

    /**
     * Cut to the answer.
     *
     * <p>Every shot left is taken at once and the run ends where it was always going to. Skipping
     * cannot change what it says, and the kill still counts.
     */
    public void skip() {
        if (second != null) {
            second.skip();
        }
        skipOnly();
    }

    /** {@link #skip} for this run alone. */
    private void skipOnly() {
        if (phase == Phase.IDLE || phase == Phase.RELEASING) {
            return;
        }
        // A skip settles both runs of a pair at once, so neither waits on the other for its stamp.
        forced = true;
        if (phase == Phase.REVEAL && shown == BoaPrize.AQUAMARINE) {
            // The max win stops with the skip, like the rest of a run's sound does.
            audio.onJackpotSkipped();
        }
        if (!run.locked()) {
            lockChamber();
        }
        run.finish(rng);
        finish();
    }

    // ------------------------------------------------------------------ clock

    public void update(float dt) {
        lastUpdateNanos = System.nanoTime();
        if (!isSecond && pendingSecondIn >= 0.0F) {
            // A delayed preview pair: the second Titanoboa dies on time.
            pendingSecondIn = Math.max(0.0F, pendingSecondIn - dt);
            if (pendingSecondIn <= 0.0F) {
                openPendingSecond();
            }
        }
        step(dt);
        if (second != null) {
            second.update(dt);
            if (phase == Phase.IDLE && !second.owningScreen()) {
                // Both runs are done with the screen. The pair goes back to being one run.
                second = null;
                audio.setEnsemble(1.0F);
                audio.setLead(true);
            }
        }
        if (isSecond) {
            // Where the pair stands is the first's to decide, for both of them.
            return;
        }
        BoaDirector pair = second();
        if (pair != null) {
            boolean mine = playing();
            // A second run still waiting for this one's scope is not on the screen yet: nothing splits
            // until it opens one - one chamber, one rifle, one scope in the middle, and then two.
            boolean theirs = pair.playing() && pair.joined();
            // A run that has finished is never moved while it fades - and one that has just run dry
            // stays where it is too: it is about to leave. The one still going takes the middle.
            if (mine && theirs) {
                split = approach(split, 1.0F, dt / SPLIT_TIME);
            } else if (mine && !failing()) {
                split = approach(split, 0.0F, dt / RECENTRE_TIME);
            } else if (theirs && !pair.failing()) {
                pair.split = approach(pair.split, 0.0F, dt / RECENTRE_TIME);
            }
            if (mine != theirs && !untrimmed && (mine ? pair.takeover : takeover) <= 0.02F) {
                // One run on its own again: the mix comes back up to where one is heard at.
                untrimmed = true;
                audio.setEnsemble(1.0F);
            }
            if (!mine && !theirs) {
                releaseHeldStamps();
            }
        } else {
            if (!playing()) {
                // Only once this run is done too. The second of a pair leaving with the lesser drop has
                // gone from the screen well before the first's reveal is over, and its stamp used to go
                // down the moment it had faded - over the reveal still playing (the user, 2026-09-23: "if
                // you get shed and snake eyes ... don't play the stamp for snake eyes during the
                // animation, wait for after"). Held to the end, it lands with this one's as a combo.
                releaseHeldStamps();
            }
            if (phase == Phase.IDLE && takeover <= 0.001F) {
                split = 0.0F;
            } else if (playing() && !failing()) {
                // Still going after the other has gone: finish the slide back to the middle.
                split = approach(split, 0.0F, dt / RECENTRE_TIME);
            }
        }
    }

    private void step(float dt) {
        if (phase == Phase.IDLE) {
            takeover = approach(takeover, 0.0F, dt * 4.0F);
            if (armedUntilMs != 0L && !armed()) {
                armedUntilMs = 0L;
            }
            return;
        }

        clock += dt;
        if (hitStop > 0.0F) {
            hitStop -= dt;
        } else {
            sceneClock += dt;
        }
        phaseTime += dt;
        // A second run waiting on the first's scope is not drawn at all.
        float target = phase == Phase.RELEASING || phase == Phase.JOIN ? 0.0F : 1.0F;
        float rate = phase == Phase.RELEASING ? (hurried || twinPlaying() ? PAIR_LEAVE_RATE : 2.2F) : 3.0F;
        takeover = approach(takeover, target, dt * rate);

        audio.update(dt, run.hits(), phase == Phase.AIM, aimProgress(), holdingBreath());

        switch (phase) {
            case LOAD -> updateLoad(dt);
            case SPIN -> {
                if (phaseTime >= phaseLength) {
                    enter(Phase.RAISE, secLoad(RISE_TIME + HOLD_TIME + ZOOM_TIME));
                    audio.onRifleRaise();
                }
            }
            case RAISE -> {
                if (phaseTime >= phaseLength) {
                    enter(Phase.SCOPE, secLoad(IRIS_TIME + SEARCH_TIME));
                    audio.onScopeIn();
                }
            }
            case SCOPE -> {
                if (phaseTime >= phaseLength) {
                    startAim();
                }
            }
            case AIM -> {
                if (phaseTime >= phaseLength) {
                    fire();
                }
            }
            case FIRE -> {
                if (phaseTime >= phaseLength) {
                    land();
                }
            }
            case IMPACT -> {
                if (phaseTime >= phaseLength) {
                    afterImpact();
                }
            }
            case OPEN -> updateOpen();
            case EXPLODE -> {
                if (headOpened) {
                    updateHeadOpen();
                } else if (phaseTime >= phaseLength) {
                    reveal();
                }
            }
            case JOIN -> {
                if (first == null || !first.playing() || first.scopeOpen()) {
                    joinScope();
                }
            }
            case HOLD -> updateHold(dt);
            case REVEAL, FAIL, ESCAPE -> {
                if (phaseTime >= phaseLength) {
                    finish();
                }
            }
            case RELEASING -> {
                // The first of a pair that has left the second still going stays here, gone from the
                // screen, until the second has finished too: the pair is one reveal to everything
                // outside it, and a kill in the meantime must not start a third run.
                boolean waiting = !isSecond && second != null && second.owningScreen();
                if (takeover <= 0.02F && phaseTime >= 0.3F && !waiting) {
                    phase = Phase.IDLE;
                    phaseTime = 0.0F;
                }
            }
            default -> {
            }
        }
    }

    // ---------------------------------------------------------------- loading

    /**
     * The chamber filling.
     *
     * <p>One rhythm from the first round to the last: five go in, the chamber pauses for as long as
     * it takes to commit to a number, and then every round it rolled past the fifth goes in after
     * them, gold and a little slower each time. The count under the cylinder is the whole story, and
     * a full chamber is the one thing that stops to be celebrated.
     */
    private void updateLoad(float dt) {
        loadTime += dt;
        if (loadTime < loadLength) {
            return;
        }
        switch (loadStep) {
            case INTRO -> flyNext();
            case FLY -> {
                loaded++;
                boolean bonus = loaded > BoaOdds.MIN_BULLETS;
                audio.onBulletLoad(loaded - 1, bonus);
                float beat = bonus
                        ? BONUS_BEATS[Math.min(BONUS_BEATS.length - 1, loaded - BoaOdds.MIN_BULLETS - 1)]
                        : LOAD_BEATS[Math.min(LOAD_BEATS.length - 1, loaded - 1)];
                loadStep(LoadStep.SEAT, secChamber(beat - LOAD_FLY));
            }
            case SEAT -> {
                if (loaded < BoaOdds.MIN_BULLETS) {
                    flyNext();
                } else if (!run.locked()) {
                    loadStep(LoadStep.BEAT, secChamber(LOAD_BEAT));
                } else {
                    afterRound();
                }
            }
            case BEAT -> {
                lockChamber();
                afterRound();
            }
            case FULL -> loadStep(LoadStep.END, secChamber(LOAD_END));
            case END -> {
                enter(Phase.SPIN, secChamber(SPIN_TIME + FADE_TIME));
                audio.onCylinderSpin(secChamber(SPIN_TIME));
            }
        }
    }

    /** After a round is seated and the count is committed: the next one, the fanfare, or done. */
    private void afterRound() {
        if (loaded < loadTarget()) {
            flyNext();
        } else if (loaded >= BoaOdds.CHAMBERS) {
            audio.onChamberFull();
            loadStep(LoadStep.FULL, secChamber(LOAD_FULL));
        } else {
            loadStep(LoadStep.END, secChamber(LOAD_END));
        }
    }

    /**
     * How many rounds the chamber is filling with. What it rolled, and any a drop that arrived
     * during the loading added on top of it - a chamber cannot go past its eight slots.
     */
    private int loadTarget() {
        return Math.max(BoaOdds.MIN_BULLETS, Math.min(BoaOdds.CHAMBERS, run.bullets()));
    }

    private void flyNext() {
        loadStep(LoadStep.FLY, secChamber(LOAD_FLY));
    }

    private void loadStep(LoadStep step, float length) {
        loadStep = step;
        loadTime = 0.0F;
        loadLength = length;
    }

    /** Commits to the bullet count, from whatever is known by now. */
    private void lockChamber() {
        if (run.locked()) {
            return;
        }
        if (forcedBullets >= BoaOdds.MIN_BULLETS) {
            run.lock(forcedBullets);
        } else {
            run.lock(rng);
        }
    }

    // --------------------------------------------------------------- shooting

    private void startAim() {
        int stage = run.hits();
        lastShot = run.left() == 1;
        float length = AIM[Math.min(AIM.length - 1, stage)];
        if (stage >= BoaPrize.SEGMENTS - 1) {
            // The head, again: still the longest hold, a little less each time so a run of misses
            // at it does not turn into a wait.
            length = Math.max(1.35F, length - 0.2F * headAttempts);
        }
        if (lastShot) {
            length += LAST_AIM;
        }
        aimLength = secShot(length);
        plan();
        enter(Phase.AIM, aimLength);
        audio.onAim(stage, aimLength, lastShot, run.fired() > 0);
    }

    /**
     * Decides the shot before the trigger. The picture aims every shot the same way whatever was
     * decided; only in the last instant of the flight does a miss show itself, as the snake jerks out
     * of the line of it.
     */
    private void plan() {
        plannedHit = run.decide(rng);
        plannedSide = (rng.nextBoolean() ? 1.0F : -1.0F) * (0.55F + rng.nextFloat() * 0.45F);
        plannedNear = !plannedHit && run.hits() >= BoaPrize.SEGMENTS - 2 && rng.nextFloat() < 0.6F;
        plannedSeed = nextSeed();
    }

    private void fire() {
        int stage = run.hits();
        if (stage >= BoaPrize.SEGMENTS - 1) {
            headAttempts++;
        }
        boolean last = lastShot();
        float flight = FLIGHT[Math.min(FLIGHT.length - 1, stage)];
        flightLength = secShot(last ? Math.max(flight, LAST_FLIGHT) : flight);
        events.add(new Event(Kind.SHOT, clock, stage, nextSeed(), 0.0F, last));
        enter(Phase.FIRE, flightLength);
        audio.onFire(stage, slowMotion(), last);
    }

    private void land() {
        int stage = run.hits();
        boolean hit = run.fire(rng);
        if (hit != plannedHit) {
            // A late raise between the plan and the trigger re-planned it; the picture follows the
            // run, never the other way round.
            plannedHit = hit;
        }
        if (hit) {
            if (stage >= BoaPrize.SEGMENTS - 1 && twinPlaying()) {
                openHead(stage);
                return;
            }
            if (stage >= BoaPrize.SEGMENTS - 1) {
                events.add(new Event(Kind.EXPLODE, clock, stage, nextSeed(), 0.0F, false));
                hitStop = secShot(HIT_STOP[stage]);
                stops.add(new float[]{clock, hitStop});
                enter(Phase.EXPLODE, secEnd(EXPLODE_TIME));
                audio.onExplode(run.prize().celebration(), secEnd(BURST_AT));
                return;
            }
            events.add(new Event(Kind.HIT, clock, stage, nextSeed(), 0.0F, false));
            float stop = secShot(HIT_STOP[stage]);
            hitStop = stop;
            stops.add(new float[]{clock, stop});
            float evaporate = secShot(EVAPORATE + (stage >= 3 ? 0.15F : 0.0F));
            events.add(new Event(Kind.EVAPORATE, clock + stop, stage, nextSeed(), 0.0F, false));
            enter(Phase.IMPACT, stop + evaporate);
            audio.onHit(stage);
            if (stage == BoaPrize.SEGMENTS - 2 && !fourthHolds()) {
                // Nothing in the fourth: it says so as it boils away, and the scope sets off for the
                // head at that same moment - the way it sets off after every other segment. There used
                // to be a held beat over the steam first (the user, 2026-09-18: "after shooting the 4th
                // boa segment make it instantly move on to the 5th one without a pause like any other
                // segment"). Only a Lily Pad or a Bobbin' Scriptures coming out of it still holds it.
                emptied = true;
                boolean spentOut = run.over();
                events.add(new Event(Kind.EMPTY, clock + stop, BoaPrize.SEGMENTS - 2, nextSeed(), 0.0F,
                        spentOut));
                audio.onEmpty(!spentOut, stop);
            }
        } else {
            events.add(new Event(Kind.MISS, clock, stage, plannedSeed, plannedSide, plannedNear));
            enter(Phase.IMPACT, secShot(SPLASH + (plannedNear ? 0.18F : 0.0F)));
            audio.onMiss(stage, plannedNear);
        }
    }

    /**
     * The head, hit beside a run still shooting: it goes the way every other segment goes - red, and
     * boiling away - and its drop comes up out of the water where it was the way a Lily Pad comes out of
     * the fourth segment, with the same glint and the same pop (2026-09-23). The burst and the drop rising
     * in its light were a lot to put in half a screen beside a rifle that is still being aimed, and the
     * drop was already alight before it had anywhere to go. Whatever happens next is what happens to any
     * drop of a pair: it floats until the other has finished, and the better of the two is revealed over
     * the whole screen - from where this one floated. See {@link #updateHeadOpen}.
     */
    private void openHead(int stage) {
        headOpened = true;
        headGlinted = false;
        headPopped = false;
        events.add(new Event(Kind.HIT, clock, stage, nextSeed(), 0.0F, false));
        float stop = secShot(HIT_STOP[stage]);
        hitStop = stop;
        stops.add(new float[]{clock, stop});
        events.add(new Event(Kind.EVAPORATE, clock + stop, stage, nextSeed(), 0.0F, false));
        headOpenAt = stop + secShot(EVAPORATE + 0.15F);
        enter(Phase.EXPLODE, headOpenAt + secEnd(HEAD_GLINT_AT + OPEN_TIME - GLINT_AT));
        audio.onHit(stage);
    }

    /** The head's drop glinting where the head was, and coming up out of the water. See {@link #openHead}. */
    private void updateHeadOpen() {
        float into = phaseTime - headOpenAt;
        if (!headGlinted && into >= secEnd(HEAD_GLINT_AT)) {
            headGlinted = true;
            // The run ends here. Beside a run still shooting, the music goes to that one.
            handOverLead();
            events.add(new Event(Kind.GLINT, clock, BoaPrize.SEGMENTS - 1, nextSeed(), 0.0F, false));
            audio.onGlint();
        }
        if (headGlinted && !headPopped && into >= secEnd(HEAD_GLINT_AT + POP_AT - GLINT_AT)) {
            headPopped = true;
            events.add(new Event(Kind.POP, clock, BoaPrize.SEGMENTS - 1, nextSeed(), 0.0F, false));
            audio.onPop(run.prize().celebration());
        }
        if (phaseTime >= phaseLength) {
            reveal();
        }
    }

    private void afterImpact() {
        if (run.hits() == BoaPrize.SEGMENTS - 1 && lastEventWasHit() && !emptied) {
            // Something is coming out of the fourth segment: the steam hangs where it was, and the
            // item glints in it at GLINT_AT - see updateOpen. An empty one has already moved on; see land.
            enter(Phase.OPEN, secEnd(OPEN_TIME));
            audio.onOpenHold();
            return;
        }
        if (run.over()) {
            fail();
        } else if (hopeless()) {
            escape();
        } else {
            startAim();
        }
    }

    /**
     * True when what is left in the chamber cannot reach the fourth segment - the nearest thing the
     * snake has to give - so every remaining round is a formality.
     *
     * <p>It can only ever be true of a run heading for nothing. A run that has been told something
     * dropped is drawn from the odds <em>conditioned on reaching that ending</em>, so it always
     * arrives; and a drop that arrives while the snake is breaking off is still honoured, because
     * the news reloads the chamber and the run goes back to aiming. See {@link #notifyDrop}.
     */
    private boolean hopeless() {
        return run.target() <= 0 && run.hits() + run.left() < BoaPrize.SEGMENTS - 1;
    }

    /**
     * True when the fourth segment has an item in it to show: a Lily Pad or a Bobbin' Scriptures - the
     * run's own ending, or one on the way to something in the head.
     */
    private boolean fourthHolds() {
        return (run.prize().dropped() && !run.prize().inHead()) || (extra.dropped() && run.prize().inHead());
    }

    private boolean lastEventWasHit() {
        for (int i = events.size() - 1; i >= 0; i--) {
            Kind kind = events.get(i).kind();
            if (kind == Kind.HIT || kind == Kind.EVAPORATE) {
                return true;
            }
            if (kind == Kind.MISS) {
                return false;
            }
        }
        return false;
    }

    private void updateOpen() {
        // Read at the fork rather than when the segment went, so a drop that lands in the held
        // beat and still fits is the one that is shown.
        boolean common = run.prize().dropped() && !run.prize().inHead();
        // Something coming out of the fourth segment on the way to the head: see extra.
        boolean onTheWay = !common && extra.dropped() && run.prize().inHead();
        boolean holds = common || onTheWay;
        if (phaseTime >= secEnd(GLINT_AT)) {
            if (holds && !glinted) {
                glinted = true;
                if (common) {
                    shown = run.prize();
                    // The run ends here. Beside a run still shooting, the music goes to that one.
                    handOverLead();
                } else {
                    extraOut = true;
                }
                events.add(new Event(Kind.GLINT, clock, BoaPrize.SEGMENTS - 2, nextSeed(), 0.0F,
                        false));
                audio.onGlint();
            } else if (!holds && !emptied) {
                emptied = true;
                emptiedAt = phaseTime;
                // Nothing in it - and if nothing is left in the chamber either, the head is out of
                // reach. The event says so, so the picture does not swing over to a head that is
                // never going to be shot at, and the sound does not build toward one.
                boolean spentOut = run.over();
                events.add(new Event(Kind.EMPTY, clock, BoaPrize.SEGMENTS - 2, nextSeed(), 0.0F,
                        spentOut));
                audio.onEmpty(!spentOut, 0.0F);
            }
        }
        if (!holds && emptied && run.over() && phaseTime >= emptiedAt + secEnd(SPENT_BEAT)) {
            // Out of rounds with only the head left: no hype for a shot that cannot be taken. The
            // run ends the way any run that runs dry does.
            fail();
            return;
        }
        if (!holds && emptied && !run.over() && phaseTime >= emptiedAt + secEnd(EMPTY_TO_HEAD)) {
            // Nothing in it, and rounds left: straight on to the head, under the swing already going.
            startAim();
            return;
        }
        if (holds && glinted && !popped && phaseTime >= secEnd(POP_AT)) {
            popped = true;
            events.add(new Event(Kind.POP, clock, BoaPrize.SEGMENTS - 2, nextSeed(), 0.0F, false));
            audio.onPop(fourthItem().celebration());
        }
        if (phaseTime < phaseLength) {
            return;
        }
        if (common) {
            revealCommon();
        } else if (onTheWay) {
            toss();
        } else if (run.over()) {
            fail();
        } else {
            startAim();
        }
    }

    /**
     * The Lily Pad or the Scriptures that came out on the way is thrown off the screen to the left, and
     * the rifle swings on to the head - where the better drop is. Only the better one is revealed and
     * stamped; both are counted.
     */
    private void toss() {
        events.add(new Event(Kind.TOSS, clock, BoaPrize.SEGMENTS - 2, nextSeed(), 0.0F, false));
        audio.onToss(secEnd(TOSS_TIME));
        if (run.over()) {
            fail();
        } else {
            startAim();
        }
    }

    /** The item out of the fourth segment. */
    private void revealCommon() {
        settle();
    }

    /** The item out of the head. */
    private void reveal() {
        shown = run.prize();
        settle();
    }

    /**
     * This run's drop is showing in its scope. On its own - or beside a run that has finished - it is
     * revealed the ordinary way, over the whole screen. Beside a run still shooting it floats over the
     * water until that one is done (2026-09-22), and if that one had already found a drop of its own and
     * is floating it, the pair is settled now: the better drop is revealed, and the lesser one's scope
     * goes - after a moment, if it is this one, so it is seen.
     */
    private void settle() {
        BoaDirector twin = other();
        if (forced || twin == null || !twin.playing()) {
            startReveal();
            return;
        }
        if (twin.phase == Phase.HOLD && twin.holdLeft < 0.0F) {
            if (shown.rank() > twin.shown.rank()) {
                // Better than the one waiting over the water: that one goes, this one is revealed.
                twin.leaveHold();
                startReveal();
            } else {
                enterHold(PAIR_SEEN);
            }
            return;
        }
        // The other is still shooting: the music goes to it, and this drop waits over the water.
        enterHold(-1.0F);
    }

    /** Floats the drop over the water: until the other run has finished, or for {@code seen} seconds. */
    private void enterHold(float seen) {
        handOverLead();
        holdLeft = seen;
        enter(Phase.HOLD, 0.0F);
        audio.onFloat();
    }

    private void updateHold(float dt) {
        holdTime += dt * endPace();
        // Glittering while it waits, so it does not float there in silence (2026-09-23).
        audio.floating(dt, shown.celebration());
        BoaDirector twin = other();
        boolean twinDone = twin == null || !twin.playing();
        if (holdLeft >= 0.0F) {
            // The lesser of two drops: seen, and then its scope goes and the better one is revealed.
            holdLeft -= dt;
            if (holdLeft <= 0.0F || twinDone) {
                leaveHold();
            }
        } else if (twinDone) {
            // The other has run dry, got away, or gone with the lesser drop: this one is the answer, and
            // pans back into one scope in the middle as it is revealed.
            startReveal();
        }
    }

    /** This run's drop was the lesser of the pair's: counted and stamped, and its scope goes. */
    private void leaveHold() {
        hurried = true;
        holdLeft = -1.0F;
        finish();
    }

    /** The reveal proper: the item out of the scope, filling the screen, and the payout under it. */
    private void startReveal() {
        holdLeft = -1.0F;
        // The run ends here. Beside a run still shooting - only ever after a skip - the music goes to that one.
        handOverLead();
        if (shown.inHead() && shown == BoaPrize.AQUAMARINE) {
            // One in fifty thousand: the max win, and the reveal held open long enough for all of it.
            enter(Phase.REVEAL, secEnd(8.6F));
            audio.onJackpot();
            return;
        }
        enter(Phase.REVEAL, secEnd(shown.inHead() ? 5.4F : 5.0F));
        audio.onReveal(shown.celebration());
    }

    private void fail() {
        // Beside a run still going, this one gets out of the way: the music goes over to the other, and
        // the ending is cut short so the other can have the middle of the screen (2026-09-21: "if one
        // misses and loses, make it center back to one sniper like the tiki mod does it").
        hurried = twinPlaying();
        handOverLead();
        events.add(new Event(Kind.DIVE, clock + secEnd(DIVE_AT), 0, nextSeed(), 0.0F, false));
        enter(Phase.FAIL, secEnd(hurried ? PAIR_FAIL_TIME : FAIL_TIME));
        audio.onFail(secEnd(DIVE_AT));
    }

    /** The snake breaking off, with rounds still in the chamber. See {@link #hopeless}. */
    private void escape() {
        hurried = twinPlaying();
        handOverLead();
        events.add(new Event(Kind.DIVE, clock + secEnd(ESCAPE_DIVE_AT), 0, nextSeed(), 0.0F, true));
        enter(Phase.ESCAPE, secEnd(hurried ? PAIR_FAIL_TIME : ESCAPE_TIME));
        audio.onEscape(secEnd(ESCAPE_DIVE_AT));
    }

    /** Settles the run, writes it down, and hands the screen back. */
    private void finish() {
        if (phase == Phase.RELEASING || phase == Phase.IDLE) {
            return;
        }
        int target = run.target();
        if (target > 0 && run.hits() >= target) {
            shown = run.prize();
        }
        record();

        // The stamp prints what really dropped, which is what was shown unless the news came too late
        // to show - a drop always leaves its sticker. Whichever counter belongs to the item, after the
        // run has been written down, and for a dye both creatures' together: it is one item. A
        // preview is not written down, so it prints the number it would have been.
        if (confirmed.stamps() && hooks != null) {
            int number = stats.stampCount(confirmed);
            if (forcedTest) {
                // A preview writes nothing down, so it prints the number it would have been - and a
                // preview pair of the same item prints the two numbers in a row.
                number += 1 + (previewStampedBeside(confirmed) ? 1 : 0);
            }
            stamped = confirmed;
            printStamp(confirmed, number);
        } else {
            BoaDirector twin = other();
            if (forced || twin == null || !twin.playing()) {
                // Nothing of its own to print, and the pair is done: anything held back goes down now.
                owner().releaseHeldStamps();
            }
        }
        if (cfg.chatSummary && hooks != null) {
            String line = confirmed.announcement();
            StringBuilder also = new StringBuilder();
            for (BoaPrize drop : drops) {
                if (drop != confirmed) {
                    also.append(" §7+ ").append(drop.title());
                }
            }
            hooks.chat(line != null ? line + also
                    : "§8The Titanoboa got away with §7" + run.hits() + "§8/5 segments shot.");
        }
        // Ending beside a run still going: that one takes the music on from here.
        handOverLead();
        audio.onEnd();
        releasedFrom = phase;
        releasedTime = phaseTime;
        enter(Phase.RELEASING, 0.0F);
    }

    /**
     * Writes the run into the counters, exactly once.
     *
     * <p>Counts {@link #confirmed} rather than what the run managed to show, for the reason the totem
     * does: a line that arrived too late to be shown still dropped.
     *
     * <p><b>A preview writes down nothing at all.</b> It did not happen: no kill, no bullet roll, no
     * segments and no item. The counters are a record of what the game handed over, and a command
     * that can hand you an Aquamarine Dye on demand has no business touching them - see
     * {@code /skymaxxdrops} for putting a real drop in by hand.
     */
    private void record() {
        if (recorded) {
            return;
        }
        recorded = true;
        if (!forcedTest) {
            stats.recordTitanoboa(run.rolled(), run.hits(), confirmed);
            // And anything lesser that came with it: a Shed and a Lily Pad from one kill are two items.
            boolean more = false;
            for (BoaPrize drop : drops) {
                if (drop != confirmed) {
                    stats.count(drop);
                    more = true;
                }
            }
            if (more) {
                stats.save();
            }
        }
    }

    /** What this run's stamp printed, so a preview pair of one item does not print one number twice. */
    private BoaPrize stamped = BoaPrize.NONE;

    /** True when the other run of a preview pair has already printed this item. */
    private boolean previewStampedBeside(BoaPrize printed) {
        BoaDirector twin = isSecond ? first : second;
        return twin != null && twin.forcedTest && twin.stamped == printed;
    }

    public boolean stalled() {
        return owningScreen() && lastUpdateNanos != 0L
                && System.nanoTime() - lastUpdateNanos > 1_500_000_000L;
    }

    /** Bail out: nothing more is shown, and a kill that had already been told its drop is kept. */
    public void abort() {
        if (second != null) {
            second.abort();
            second = null;
        }
        pendingSecondIn = -1.0F;
        if (phase != Phase.IDLE && phase != Phase.RELEASING && run.locked()) {
            record();
        }
        phase = Phase.IDLE;
        phaseTime = 0.0F;
        takeover = 0.0F;
        split = 0.0F;
        lastUpdateNanos = 0L;
        armedUntilMs = 0L;
        heldStamps.clear();
        heldNumbers.clear();
        audio.onEnd();
        if (!isSecond) {
            audio.setEnsemble(1.0F);
            audio.setLead(true);
        }
    }

    private void enter(Phase next, float length) {
        phase = next;
        phaseTime = 0.0F;
        phaseLength = length;
        if (next == Phase.OPEN) {
            glinted = false;
            popped = false;
            emptied = false;
        }
    }

    /**
     * The pacing, in three parts.
     *
     * <p>One speed for the whole run was the wrong knob: the parts of it are not all worth the same
     * amount of time, and somebody who wants through the chamber quickly almost never wants through
     * the reveal quickly as well. So each part has its own multiplier on top of the master, and every
     * beat in this file is divided by the one belonging to where it happens.
     */
    private float sec(float seconds) {
        return seconds / pace();
    }

    /** The rifle and the scope opening. */
    private float secLoad(float seconds) {
        return seconds / loadPace();
    }

    /** The chamber filling and spinning: the loading's pace, and quicker at every setting of it. */
    private float secChamber(float seconds) {
        return seconds / chamberPace();
    }

    /** The aim, the shot, and where it landed. */
    private float secShot(float seconds) {
        return seconds / shotPace();
    }

    /** The fourth segment opening, the head, the item, and the two ways it can end badly. */
    private float secEnd(float seconds) {
        return seconds / endPace();
    }

    /**
     * A number for the picture to lay one thing out at random: which way a segment dodges, which way a
     * splash throws its drops, and so on.
     *
     * <p>Mixed with {@link #runSeed}, which is drawn from this run's dice. Until 2026-09-17 it was not,
     * and the counter starts at zero for every run - so the fourth shot of every Titanoboa run in the
     * world got the same seed as the fourth shot of every other one, and the snake dodged the same way
     * in the same order every time. Sixty misses had twelve distinct seeds between them, and two of the
     * five dodges never played at all.
     */
    private int nextSeed() {
        return (int) (0x9E3779B9L * ++seeds) ^ 0x5bd1e995 ^ (runSeed * 0x85EBCA6B);
    }

    private static float approach(float current, float target, float step) {
        return current < target ? Math.min(target, current + step) : Math.max(target, current - step);
    }

    // ----------------------------------------------------------------- access

    public Phase phase() {
        return phase;
    }

    /**
     * How far into its last phase the run was when the screen started being handed back.
     *
     * <p>The picture keeps drawing that phase through the fade, and it has to carry on from where it
     * was: an item that had been turning for four seconds and is suddenly drawn as if it had been
     * turning for nine snaps to a different angle in the last half second of the reveal.
     */
    public float releasedTime() {
        return releasedTime;
    }

    public Phase releasedFrom() {
        return releasedFrom;
    }

    /**
     * How long this run's drop floated over the water beside the other run before it was revealed, in
     * seconds at the ending's pace, or 0 when it never did. See {@link Phase#HOLD}.
     */
    public float heldFor() {
        return holdTime;
    }

    public float phaseTime() {
        return phaseTime;
    }

    public float phaseLength() {
        return phaseLength;
    }

    /** 0 to 1 through the current phase. */
    public float phaseProgress() {
        return phaseLength <= 0.0F ? 1.0F : Math.min(1.0F, phaseTime / phaseLength);
    }

    public float clock() {
        return clock;
    }

    public float sceneClock() {
        return sceneClock;
    }

    /**
     * What the scene clock read at an earlier moment of the run clock.
     *
     * <p>The scene clock stands still through a hit-stop, so it cannot be had by counting back from now
     * the way the run clock can: counted back across a freeze, a moment inside it drifted backwards
     * while the freeze lasted, and anything held on the moment of a burst - the scope, and the drop
     * coming up in it - slid off to the left through the head's hit-stop.
     */
    public float sceneClockAt(float when) {
        float scene = sceneClock - (clock - when);
        for (float[] stop : stops) {
            float from = Math.max(when, stop[0]);
            float to = Math.min(clock, stop[0] + stop[1]);
            if (to > from) {
                scene += to - from;
            }
        }
        return Math.min(sceneClock, scene);
    }

    public boolean hitStopping() {
        return hitStop > 0.0F;
    }

    /** The master pace. Anything not obviously part of one beat is drawn at this. */
    public float pace() {
        return clampPace(cfg.boaPace);
    }

    /** The pace of the rifle coming up and the scope opening: the loading slider times the master. */
    public float loadPace() {
        return clampPace(cfg.boaPace * cfg.boaLoadPace);
    }

    /**
     * The pace of the chamber filling and spinning: the same sliders, {@link #CHAMBER_QUICKEN} quicker.
     * Anything the picture draws of the chamber and the spin is timed on this.
     */
    public float chamberPace() {
        return loadPace() * CHAMBER_QUICKEN;
    }

    /** The pace of the aim, the shot and the impact. */
    public float shotPace() {
        return clampPace(cfg.boaPace * cfg.boaShotPace);
    }

    /** The pace of the opening, the head, the reveal and the endings. */
    public float endPace() {
        return clampPace(cfg.boaPace * cfg.boaRevealPace);
    }

    private static float clampPace(float value) {
        return Float.isNaN(value) ? 1.0F : Math.max(0.2F, Math.min(4.0F, value));
    }

    public LoadStep loadStep() {
        return loadStep;
    }

    public float loadTime() {
        return loadTime;
    }

    public float loadLength() {
        return loadLength;
    }

    /** Bullets in the chamber right now. */
    public int loaded() {
        return loaded;
    }

    /**
     * Rounds that have left the chamber, the one in the air included: a round is gone the moment
     * the trigger is pulled, not when it lands.
     */
    public int roundsFired() {
        return Math.min(run.bullets(), run.fired() + (phase == Phase.FIRE ? 1 : 0));
    }

    public BoaRun run() {
        return run;
    }

    /** What the run is heading for. */
    public BoaPrize prize() {
        return run.prize();
    }

    /** What the run has shown: set the moment an item is revealed, and NONE otherwise. */
    public BoaPrize shown() {
        return shown;
    }

    /**
     * What came out of the fourth segment: the run's own Lily Pad or Bobbin' Scriptures, or one on the
     * way to the head (see {@link #extra}) once it is out. NONE otherwise.
     */
    public BoaPrize fourthItem() {
        if (shown.dropped() && !shown.inHead()) {
            return shown;
        }
        return extraOut ? extra : BoaPrize.NONE;
    }

    /**
     * True when the head gave its drop up the way the fourth segment gives up a Lily Pad, rather than
     * bursting: it was shot beside a run still going. See {@link #HEAD_GLINT_AT}.
     */
    public boolean headOpened() {
        return headOpened;
    }

    /** What came up out of a head that opened (see {@link #headOpened}), or NONE. */
    public BoaPrize headItem() {
        return headOpened ? run.prize() : BoaPrize.NONE;
    }

    /** The Lily Pad or Scriptures shown on the way to the head, or NONE. */
    public BoaPrize extra() {
        return extra;
    }

    public BoaPrize confirmed() {
        return confirmed;
    }

    public boolean plannedHit() {
        return plannedHit;
    }

    public float plannedSide() {
        return plannedSide;
    }

    public boolean plannedNear() {
        return plannedNear;
    }

    /** The dice for the miss this shot would be, so the flight and the splash dodge the same way. */
    public int plannedSeed() {
        return plannedSeed;
    }

    /** True while the round being aimed or fired is the last one there is. A reload undoes it. */
    public boolean lastShot() {
        return lastShot && run.left() <= 1;
    }

    /** The round in the air is flying in slow motion: every one at the head, and the last one. */
    public boolean slowMotion() {
        return run.hits() >= BoaPrize.SEGMENTS - 1 || lastShot();
    }

    public float aimProgress() {
        return phase == Phase.AIM ? phaseProgress() : 0.0F;
    }

    /**
     * The music holds its breath through the last stretch of an aim at the head, and through most of
     * the aim with the last round.
     */
    public boolean holdingBreath() {
        if (phase != Phase.AIM) {
            return false;
        }
        return (run.hits() >= BoaPrize.SEGMENTS - 1 && aimProgress() > 0.35F)
                || (lastShot() && aimProgress() > 0.2F);
    }

    public List<Event> events() {
        return events;
    }

    /** A number fixed for the whole run, for anything the picture lays out at random. */
    public int runSeed() {
        return runSeed;
    }

    public boolean testRun() {
        return forcedTest;
    }

    public float takeover() {
        return takeover;
    }

    /** Owns the screen: the pre-roll, the run, and the fade out - either run of a pair. See the totem. */
    public boolean owningScreen() {
        return phase != Phase.IDLE || takeover > 0.001F || armed()
                || (second != null && second.owningScreen());
    }

    /** True while either run is still deciding something, which is when a menu key skips it. */
    @Override
    public boolean running() {
        return playing() || (second != null && second.running());
    }

    /**
     * How hard the run is leaning on you, 0 to 1: the aim closing in, heavier every segment. The
     * scrim and the shake read it, the way the totem's corner is read.
     */
    public float anticipation() {
        if (phase != Phase.AIM) {
            return 0.0F;
        }
        float weight = 0.25F + 0.75F * run.hits() / (float) (BoaPrize.SEGMENTS - 1);
        if (lastShot()) {
            weight = Math.max(weight, 0.85F);
        }
        return weight * aimProgress();
    }
}
