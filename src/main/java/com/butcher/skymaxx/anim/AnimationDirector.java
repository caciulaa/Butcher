package com.butcher.skymaxx.anim;

import com.butcher.skymaxx.audio.AudioDirector;
import com.butcher.skymaxx.config.TikiConfig;
import com.butcher.skymaxx.config.TikiStats;
import com.butcher.skymaxx.render.StampOverlay;

import java.util.EnumSet;
import java.util.Random;

/**
 * The state machine behind a single Wiki Tiki reveal.
 *
 * <p>Driven from the render loop with a real time delta rather than from client ticks, so the fight
 * at the corner of a turn is as smooth as the player framerate allows instead of stepping at 20Hz.
 */
public class AnimationDirector implements com.butcher.skymaxx.detect.SeaCreatureDetector.Reveal<Prize> {

    public enum Phase {
        IDLE,
        /** Totem rises. Also the window in which news of the drop can still arrive. */
        INTRO,
        SPINNING,
        /** Beat held on a freshly landed mask. */
        REVEAL,
        /** A mask came up bare. Wind down. */
        FAIL_OUTRO,
        /** The crown landed. Celebrate, by as much as the prize is worth. */
        WIN_OUTRO,
        /**
         * The fourth mask was not a mask. One kill in five hundred that dropped nothing: the crown
         * turns into the scary tiki, the totem floods red, and two lines are written across the
         * dark. No payout, no stamp - it never says you got anything.
         */
        SCARE,
        /** Screen handed back to the player, waiting to slam the stamp down. */
        RELEASING
    }

    /**
     * The odds, and they are not adjustable: 70% for the first mask, 50% for the second, 23% for the
     * third (the user, 2026-09-22; the third was 25%). The fourth only ever lands on a real drop.
     *
     * <p>Each is conditional on the mask below it having landed, so on a kill that did not drop, the
     * chance of reaching the fourth mask is the product: {@code 0.70 * 0.50 * 0.23}, about one kill
     * in twelve. The crown is not a roll at all - see {@link #rollOutcomes}.
     */
    private static final float[] CHANCES = {0.70F, 0.50F, 0.23F};

    // ------------------------------------------------------------------ the scare
    // A kill that dropped nothing climbs all four masks one time in five hundred, and the fourth is
    // the scary tiki. Every number below is seconds after its face swings into view - the corner of
    // the turn, not the landing - shared by the picture and the sound so the two cannot drift apart.

    /** One no-drop kill in this many plays the scare. 1000 until 2026-09-17, when the user asked for 500. */
    public static final int SCARE_ODDS = 500;

    /**
     * How long before the face appears the scream is started.
     *
     * <p>The synth writes into a sound card buffer about a fifth of a second deep, so a sound started
     * on the frame something happens is heard a fifth of a second after it. The scream is started
     * this far ahead - read off the turn's own curve, so it is not a guess - and lands with the face
     * rather than after it. A little less than the whole buffer, so it can never arrive early.
     */
    public static final float SCARE_AUDIO_LEAD = 0.14F;

    /** When the first line starts being written. */
    public static final float SCARE_LINE_ONE = 1.8F;

    /** When the first line tears away. The second takes its place straight after. */
    public static final float SCARE_LINE_ONE_OUT = 5.3F;

    /** The face, for a few frames, filling the screen, as one line gives way to the other. */
    public static final float SCARE_FLASH = 5.55F;
    public static final float SCARE_FLASH_SECONDS = 0.07F;

    /** When the second line starts being written, where the first one was. */
    public static final float SCARE_LINE_TWO = 5.6F;

    /** How long a line takes to write itself out. */
    public static final float SCARE_TYPE_SECONDS = 1.1F;

    /** When the words have been read and the whole thing starts to fade. */
    public static final float SCARE_HOLD_UNTIL = 10.8F;

    /** How long the fade takes. Slow, on purpose: it leaves rather than ends. */
    public static final float SCARE_FADE_SECONDS = 2.6F;

    /** How long the room stays silent after it has gone. */
    private static final long SCARE_AFTERMATH_MS = 6_000L;

    /** A long way into the quiet, when it feels over: the face, once more, for a few frames. */
    public static final float SCARE_AFTERMATH_FLASH = 3.2F;

    // ---------------------------------------------------------------- the jackpot
    // The Aquamarine Dye: one kill in fifty thousand. Its crown turns exactly like every other mask -
    // the slow motion it used to get from its corner was taken out on 2026-09-14 - and lands into the
    // max win, with the light show TotemHud puts round it.

    /** How long after the dye lands the screen is held, so the max win plays out before the stamp. */
    private static final float JACKPOT_HOLD = 7.2F;

    // ------------------------------------------------------------- the turn chain
    // Three crowns end with the whole totem turning, crown first and then each mask under it, top to
    // bottom, a beat apart - each one a turn on its own axis, winding back first and settling square
    // after:
    //
    //   - A Troubled Bubble turns every mask into a bubble, a whole turn each (2026-09-14).
    //   - A Tiki Mask turns every mask a whole turn in a swirl of gold, and they stay masks.
    //   - An Aquamarine Dye turns every mask twice round, and each one comes out of it a dye.
    //
    // All of it inside the outro the prize always had, so it takes no longer than it did.

    /** When the chain starts, after the reveal pause, so the camera has begun pulling back to see it. */
    public static final float CHAIN_AFTER_PAUSE = 0.10F;

    /** The beat between one mask starting its turn and the one under it. */
    public static final float CHAIN_STEP = 0.22F;

    /**
     * The beat on a dye, a little longer: each mask turns twice, and the max win is ringing under it,
     * so every one of them is given room to be seen going round.
     */
    public static final float DYE_CHAIN_STEP = 0.30F;

    /** How long one whole turn takes, from winding back to settling square. */
    public static final float TURN_SECONDS = 0.70F;

    /** How long the dye's double turn takes: faster round than a single one, but not twice as fast. */
    public static final float DOUBLE_TURN_SECONDS = 1.00F;

    /**
     * The turn, as degrees past where the mask rests at each fraction of it: a wind back, the turn at
     * speed, an overshoot and a small settle. Keyframes with the speed at each (degrees per whole
     * turn), joined by Hermite curves so the speed never jumps. Everything past the wind back is
     * scaled by how many times round the mask goes.
     */
    private static final float[] TURN_AT = {0.00F, 0.14F, 0.46F, 0.80F, 0.91F, 1.00F};
    private static final float[] TURN_DEGREES = {0.0F, -14.0F, 180.0F, 372.0F, 357.5F, 360.0F};
    private static final float[] TURN_SPEED = {0.0F, 0.0F, 1100.0F, 0.0F, 0.0F, 0.0F};

    /**
     * Where in a bubble's turn the skin changes: from this many degrees round to that many. The front
     * of the mask faces away the whole time - the carving is never seen melting - and it is the
     * fastest part of the turn, under the brightest part of its light.
     */
    public static final float BUBBLE_MORPH_FROM_DEGREES = 100.0F;
    public static final float BUBBLE_MORPH_TO_DEGREES = 260.0F;

    /**
     * The same for a dye, on the second time its back goes past: once round as a mask, and it comes
     * round the second time a dye.
     */
    public static final float DYE_MORPH_FROM_DEGREES = 460.0F;
    public static final float DYE_MORPH_TO_DEGREES = 620.0F;

    /**
     * How long before a mask starts turning its sound is started. The synth writes into a buffer
     * about a fifth of a second deep - see {@link #SCARE_AUDIO_LEAD} - and the turn's sounds are
     * locked to the picture, so they are started this far ahead.
     */
    public static final float CHAIN_AUDIO_LEAD = 0.14F;

    /**
     * How far ahead of a mask hitting its stop the sound of it breaking is started, at the latest.
     *
     * <p>The break is sounded as the mask passes the corner, and heard a buffer later - which on a mask
     * that takes a fifth of a second to come round lands the crash as it hits its stop. The fourth mask
     * now comes round in under a tenth (see {@code ReelProfile.BREAK_SECONDS}), so sounding it at the
     * corner would put the crash a tenth of a second after the slam instead of on it. So the break is
     * started this long before the landing, or at the corner, whichever comes first.
     */
    public static final float BREAK_AUDIO_LEAD = 0.14F;

    /** Degrees remaining at which the build starts, shared by the sound and the picture. */
    public static final float BUILD_FROM_DEGREES = 135.0F;

    /**
     * How long the screen stays claimed once the detector says a kill is coming, in milliseconds.
     *
     * <p>Long enough to cover a creature going from nearly dead to dead, short enough that a tiki
     * that survives gets its HUD back before the player notices it went. Every tick that a kill still
     * looks likely pushes this out again, so the window is a deadline rather than a duration.
     */
    private static final long ARM_WINDOW_MS = 2500L;

    private final TikiConfig cfg;
    private final TikiStats stats;
    private final AudioDirector audio;
    private final StampOverlay stamp;

    /**
     * This run's dice. Every totem has its own, and it is seeded afresh from {@link #SEEDS} each time a
     * run begins - so the two totems of a double hook, which begin on the same tick, can never be rolling
     * the same numbers, however close together they were made (asked for 2026-09-22: "make sure they roll
     * independently of each other all the time"). {@code tools/TestTotem} measures it.
     */
    private final Random rng = new Random();

    /** Where every run's dice are seeded from. Only ever touched from the client thread. */
    private static final java.util.SplittableRandom SEEDS = new java.util.SplittableRandom();

    private Phase phase = Phase.IDLE;
    private float phaseTime;
    private final Reel[] reels = new Reel[4];
    private int active;

    /**
     * What the game has confirmed came out of this kill, so far.
     *
     * <p>Starts at {@link Prize#NONE} and can only be raised, and only until the outcomes lock at the
     * end of the intro. The crown lands if and only if this is not {@code NONE}, and what it is
     * decides <em>which</em> mask the crown is, what it is carved into, how big the ending gets and
     * whether a stamp follows.
     */
    private Prize prize = Prize.NONE;
    /** True once outcomes have been rolled; later drop news is ignored. */
    /**
     * What the game really dropped, whenever the news arrived.
     *
     * <p>Deliberately separate from {@link #prize}, and it is the difference between what the totem
     * is allowed to <em>show</em> and what the mod is allowed to <em>know</em>. See {@link #record}.
     */
    private Prize confirmed = Prize.NONE;

    /**
     * Every item the game gave this kill, the best one ({@link #confirmed}) included. A Wiki Tiki rolls
     * its drops separately, so one kill can hand over two - and both are counted, not only the one the
     * totem shows.
     */
    private final EnumSet<Prize> drops = EnumSet.noneOf(Prize.class);

    /**
     * A second, lesser drop the totem shows on the way up: a Bobbin' Scriptures carved into the third
     * mask, its own crown, on a kill whose real crown is the fourth (asked for 2026-09-21: "roll a
     * bobbin on the third one and then roll the actual drop like normal"). {@link Prize#NONE} when
     * there is none. Only ever set while that mask's face has not been seen, and only ever for an item
     * that really dropped - so it says nothing the game did not.
     */
    private Prize extra = Prize.NONE;

    private boolean outcomesLocked;
    private boolean forcedTest;

    /** So a run cannot be written into the counters twice - once by finishing and once by aborting. */
    private boolean recorded;

    /** Smoothed 0-1 value every screen effect fades with, so they arrive and leave together. */
    private float takeover;

    /** Latest summary, for the stats tab and the chat line. */
    private int lastMasksLanded;

    /** When the render loop last drove the clock, for {@link #stalled()}. */
    private long lastUpdateNanos;

    /**
     * When the pre-roll expires: the screen and the sound are claimed until then even with no
     * animation running. Zero when nothing is armed.
     *
     * <p>This exists because <b>the animation cannot start early enough on its own</b>. A kill is
     * inferred from a nametag disappearing, which is at best a tick after the creature actually died
     * - and the death rattle, the drop, the pickup and every other mod's popup all begin on the tick
     * it died. By the time anything can be known, the sounds are in the air and the overlays are on
     * the screen. Muting then is muting late, and a fifth of a second of a drop sound tells the
     * player what the top of the totem is going to say ten seconds before the totem says it.
     *
     * <p>So the detector arms this while a Wiki Tiki you are fighting is below the health the config
     * names, and from that moment the game is silent and the HUD is gone. Nothing is drawn yet -
     * there is no animation to draw - and if the creature lives, it lifts again on its own.
     *
     * <p><b>There is deliberately no ceiling on how long this may run.</b> It had one, and it was
     * wrong: the pre-roll is meant to cover the closing stretch of the fight, however long the player
     * takes over it, and a ceiling expiring mid-fight would hand the sound and the HUD back at the
     * worst possible moment - the exact failure it exists to prevent. What bounds it is the reason
     * rather than a clock. The detector has to keep seeing a Wiki Tiki below the threshold, close by,
     * and in combat with you; stop fighting, walk away, or let it despawn, and this deadline lapses
     * {@value #ARM_WINDOW_MS} milliseconds later with everything coming back on its own.
     */
    private long armedUntilMs;

    // -------------------------------------------------------- the second totem
    // Two Wiki Tikis can be hooked at once. The second one is not thrown away: it gets its own totem
    // beside the first, with its own reels, its own dice and its own kill in the counters. Three
    // agreements hold the pair together and nothing else does:
    //
    //   1. Two endings that land together stay together: a totem that has finished waits for the
    //      other to finish winding down its own ending, and the pair hands the screen back at once.
    //   2. A totem that has finished while the other still has masks to turn does not wait. It fades
    //      where it stands, and the one still going glides back to the middle and grows to the size a
    //      totem on its own is drawn at (asked for 2026-09-15). Its stamp is held until the one still
    //      going has finished, so a stamp never lands on top of a totem that is still turning.
    //   3. One totem carries the music - the first, until it leaves the other still going, and then
    //      that one. The other keeps the sound of its own masks landing, which is the part that says
    //      what its half of the screen is doing.

    /** How long the first totem takes to slide over and make room for a second. */
    public static final float SPLIT_TIME = 0.55F;

    /** How long the totem still going takes to glide back to the middle once the other has finished. */
    public static final float RECENTRE_TIME = 0.85F;

    /**
     * A totem that comes up bare beside one still going: how long its bare mask is held, how long its
     * outro lasts, and how fast it fades - so it is gone in well under a second.
     */
    public static final float PAIR_FAIL_PAUSE = 0.40F;
    public static final float PAIR_FAIL_OUTRO = 0.15F;
    private static final float PAIR_LEAVE_RATE = 4.5F;

    /**
     * How much of the first totem has to be showing before it slides to its half rather than simply
     * being there already. Below this it is still coming up out of the dark, and it finishes coming
     * up where it is going to stand - a totem that fades in in the middle of the screen and then
     * travels is a totem that appeared in the wrong place.
     */
    private static final float SLIDE_ONCE_VISIBLE = 0.35F;

    /** How far the whole mix comes down while two runs are on screen. */
    private static final float DUO_TRIM = 0.68F;

    /** The other run, or null. Only ever set on the first: two totems is the limit. */
    private AnimationDirector second;
    /** The run that opened this one, on the second. The two point at each other. */
    private AnimationDirector first;
    private boolean isSecond;
    /**
     * Where this totem stands, 0 in the middle of the screen at full size and 1 in its own half; eased
     * across, for the slide between. The first's half is the left, the second's the right.
     */
    private float split;
    /** True on the first once it has finished and left the second still going, with the music. */
    private boolean handedOver;
    /** True once this run came up bare beside another totem still going, so it leaves in a hurry. */
    private boolean hurried;
    /** Whether the mix has been brought back up for a totem left on its own. */
    private boolean untrimmed;
    /** Stamps held back on the first while a totem of the pair is still turning. Two at most. */
    private final Prize[] heldStamps = {Prize.NONE, Prize.NONE};
    private final int[] heldNumbers = new int[2];
    /** True once this run has played its ending and is only waiting to hand the screen back. */
    private boolean spent;
    /** A skip settles both runs at once, and no gate may stand in the way of it. */
    private boolean forced;
    /** True when the second totem was opened by the preview command rather than by a kill. */
    private boolean secondIsTest;

    /**
     * A second totem a preview is going to open part way through the first:
     * {@code /tikitest double <first> <second> <seconds>} (2026-09-22). What it dropped, and how long until
     * it is killed - below zero when nothing is waiting.
     */
    private Prize pendingSecond = Prize.NONE;
    private float pendingSecondIn = -1.0F;

    /** True when this run's crown is the scary tiki. Decided with the outcomes, never with a drop. */
    private boolean scare;
    /** True once the scary tiki has landed and the scare is playing out. */
    private boolean scareShown;
    /** True once the scream has been started, a moment ahead of the face. */
    private boolean scareCued;

    /** Set once this mask's break has been sounded ahead of the picture; see {@link #BREAK_AUDIO_LEAD}. */
    private boolean breakCued;
    /** Seconds since the crown landed showing a prize; below zero until it has. */
    private float crownTime = -1.0F;
    /** How many masks of a turn chain have had their turn's sound started. */
    private int chainTurnsHeard;
    /** What this run's stamp printed, if anything - so a preview pair does not print one number twice. */
    private Prize stamped = Prize.NONE;
    /** True for a preview that asked for the scare, so the dice are not rolled for it. */
    private boolean scareForced;
    /** Until when the room stays silent after a scare has gone. Zero when it is not. */
    private long aftermathUntilMs;

    public AnimationDirector(TikiConfig cfg, TikiStats stats, AudioDirector audio, StampOverlay stamp) {
        this.cfg = cfg;
        this.stats = stats;
        this.audio = audio;
        this.stamp = stamp;
        for (int i = 0; i < 4; i++) {
            reels[i] = new Reel(i);
        }
    }

    // ------------------------------------------------------------------ entry

    /**
     * Claims the screen and the sound ahead of a kill that has not happened yet.
     *
     * <p>Called every tick that a Wiki Tiki you are fighting looks close to death. Cheap and
     * idempotent: it pushes a deadline out and, the first time, mutes the game on the spot rather
     * than waiting for the next frame to notice.
     *
     * <p>Does nothing while an animation is already running - that one has the screen anyway.
     */
    @Override
    public void arm() {
        if (phase != Phase.IDLE) {
            return;
        }
        long now = System.currentTimeMillis();
        boolean wasArmed = armed();
        armedUntilMs = now + ARM_WINDOW_MS;
        if (!wasArmed) {
            audio.setMuted(true);
        }
    }

    /**
     * True when nothing of this reveal is running or holding the screen.
     *
     * <p>The pre-roll counts as holding it. A detector that only asked about the animation would
     * arm a second time over its own pre-roll, and the other creature's detector would think the
     * screen was free right up until the totem appeared on it.
     */
    @Override
    public boolean idle() {
        return phase == Phase.IDLE && !armed();
    }

    /** True while the pre-roll is holding the screen for a kill that has not landed yet. */
    public boolean armed() {
        return armedUntilMs != 0L && System.currentTimeMillis() < armedUntilMs;
    }

    /** Lets the HUD and the sound back, when a tiki that looked dead turns out not to be. */
    private void disarm() {
        armedUntilMs = 0L;
    }

    /**
     * Called when a Wiki Tiki dies. What it dropped, if anything, may not be known yet - pass
     * {@link Prize#NONE} and let {@link #notifyDrop} correct it before the outcomes lock.
     *
     * <p>A kill that arrives while a totem is already up is <b>dropped on the floor</b>. It is not
     * queued and it does not touch the run in progress - the animation that is playing belongs to
     * the kill that started it and finishes on its own terms. Killing a second Wiki Tiki used to be
     * read as news about the first one, which on a fast rotation could turn a run that was going to
     * stop at two masks into a full totem for a mask you had not been given yet.
     */
    @Override
    public void begin() {
        begin(Prize.NONE);
    }

    public void begin(Prize known) {
        if (phase == Phase.RELEASING && !isSecond && (second == null || !second.owningScreen())) {
            // The last run is written down and only has its fade left: a new kill is a new totem,
            // not a second one standing beside a totem that is leaving.
            phase = Phase.IDLE;
        }
        if (phase != Phase.IDLE) {
            // Double hooked. A second Wiki Tiki going down while this one is playing used to be
            // dropped on the floor; it raises a totem of its own beside this one instead.
            openSecond(known);
            return;
        }
        for (int i = 0; i < 4; i++) {
            reels[i] = new Reel(i);
        }
        // Fresh dice for every run - see rng.
        rng.setSeed(SEEDS.nextLong());
        if (!isSecond) {
            // A real kill, or a preview starting over, is not the second totem some earlier preview was
            // still waiting to open. beginTestPair sets its own after this.
            pendingSecondIn = -1.0F;
        }
        prize = (known != null && known.dropped()) ? known : Prize.NONE;
        confirmed = prize;
        drops.clear();
        if (prize.dropped()) {
            drops.add(prize);
        }
        extra = Prize.NONE;
        outcomesLocked = false;
        forcedTest = false;
        recorded = false;
        spent = false;
        forced = false;
        scare = false;
        scareShown = false;
        scareCued = false;
        crownTime = -1.0F;
        chainTurnsHeard = 0;
        stamped = Prize.NONE;
        scareForced = false;
        aftermathUntilMs = 0L;
        active = 0;
        handedOver = false;
        hurried = false;
        if (isSecond) {
            // A second totem is born standing in its own half.
            split = 1.0F;
        } else if (second == null) {
            // A fresh run on its own starts in the middle, whatever the last pair left behind.
            split = 0.0F;
        }
        phase = Phase.INTRO;
        phaseTime = 0.0F;
        disarm();
        // Before a note of the arrangement, and on this tick rather than on the next frame. If the
        // pre-roll already armed there is nothing to do here; if it did not - an unusual kill, a
        // nameplate with no health on it - this is the last chance to get in front of the sound.
        audio.setMuted(true);
        if (!isSecond) {
            audio.onAnimationStart();
        }
    }

    // -------------------------------------------------------- the second totem

    /**
     * A second Wiki Tiki died while this run is playing.
     *
     * <p>It raises a totem of its own, from its own intro, with its own rolls - nothing about it is
     * shared with this one except the screen it is drawn on and the music it lands into. Two is the
     * limit; a third kill is dropped the way a second one used to be.
     */
    private void openSecond(Prize known) {
        if (isSecond || !scareMayGiveWay() || (second != null && second.owningScreen())) {
            return;
        }
        if (scare) {
            // The dice had this kill down for the scare, and none of it has shown yet. The scare is only
            // ever played alone, and a second kill is worth more than it: the fourth mask simply comes
            // up bare, the way a scare skipped before it lands does, and the second totem rises.
            scare = false;
            reels[reels.length - 1].reviseOutcome(false);
        }
        if (second == null) {
            second = new AnimationDirector(cfg, stats, audio, stamp);
            second.isSecond = true;
            second.first = this;
        }
        if (visibility() < SLIDE_ONCE_VISIBLE) {
            // Nothing much of this totem is on screen yet - a preview of two, or two kills landing
            // together - so it does not start in the middle and move: both come up out of the dark
            // already standing in their own halves. And both come up the same way, together: this
            // one starts its rise again beside the new one rather than finishing it from wherever it
            // had got to, which put the two totems at different points of the same fade.
            split = 1.0F;
            if (phase == Phase.INTRO) {
                phaseTime = 0.0F;
                takeover = 0.0F;
            }
        }
        untrimmed = false;
        second.begin(known);
        if (secondIsTest) {
            // A preview's second totem is a preview too, and writes down no more than the first.
            second.forcedTest = true;
            second.rollOutcomes(-1, second.prize.dropped());
            second.outcomesLocked = true;
            secondIsTest = false;
        }
        // Two arrangements at once is twice the noise, so the whole mix comes down a little.
        audio.setEnsemble(DUO_TRIM);
    }

    /** The other totem, from either side of the pair. Null when this run is alone. */
    private AnimationDirector other() {
        AnimationDirector twin = isSecond ? first : second;
        return twin != null && twin.owningScreen() ? twin : null;
    }

    /**
     * True when this run, which has finished its ending, may hand its half of the screen back now.
     *
     * <p>Now when it is alone, when the other has finished too, and when the other still has masks to
     * turn - then this one goes on its own and the other has the screen. It only waits while the other
     * is winding down an ending of its own, so two endings that land together leave together.
     */
    private boolean maySettle() {
        if (forced) {
            return true;
        }
        AnimationDirector twin = other();
        return twin == null || !twin.playing() || twin.spent || !twin.inEnding();
    }

    /** True while this run is still on the screen doing something, rather than leaving it. */
    private boolean playing() {
        return phase != Phase.IDLE && phase != Phase.RELEASING;
    }

    /** True while the other totem of a pair is on the screen and still doing something. */
    private boolean twinPlaying() {
        AnimationDirector twin = other();
        return twin != null && twin.playing();
    }

    /**
     * How long a mask that came up bare is held before the run winds down. On its own, the reveal
     * pause every mask gets. Beside another totem still going, a beat - long enough to see it came up
     * bare, and then it is out of the way (asked for 2026-09-15: the failed totem "staying there and
     * doing nothing for too long").
     */
    private float failPauseSeconds() {
        return hurried ? Math.min(cfg.revealPauseSeconds, PAIR_FAIL_PAUSE) : cfg.revealPauseSeconds;
    }

    /** How long the fail outro holds: its own length alone, next to nothing beside a totem still going. */
    private float failOutroSeconds() {
        return hurried ? Math.min(cfg.failOutroSeconds, PAIR_FAIL_OUTRO) : cfg.failOutroSeconds;
    }

    /** True from the moment this run's mask comes up bare until it has finished. */
    private boolean failing() {
        return phase == Phase.FAIL_OUTRO || (phase == Phase.REVEAL && !reels[active].won());
    }

    /** True once this run's answer is showing and it is only winding down to its ending. */
    private boolean inEnding() {
        if (phase == Phase.FAIL_OUTRO || phase == Phase.WIN_OUTRO || phase == Phase.SCARE) {
            return true;
        }
        return phase == Phase.REVEAL && (!reels[active].won() || active >= prize.crownTier());
    }

    /** True while this run carries the music: see the note on the second totem. */
    private boolean leads() {
        return isSecond ? first != null && first.handedOver : !handedOver;
    }

    /** The first totem of the pair this run is part of: the one that keeps the pair's held stamps. */
    private AnimationDirector owner() {
        return isSecond && first != null ? first : this;
    }

    /**
     * Prints a stamp now, or holds it while the other totem is still turning so it does not land over
     * that one. Anything already held is printed first, so a held stamp and this one land as a combo.
     */
    private void printStamp(Prize printed, int number) {
        AnimationDirector twin = isSecond ? first : second;
        if (!forced && twin != null && twin.owningScreen() && twin.playing() && !twin.spent) {
            owner().hold(printed, number);
            return;
        }
        owner().releaseHeldStamps();
        stamp.trigger(printed, number, cfg, rng);
    }

    private void hold(Prize printed, int number) {
        for (int i = 0; i < heldStamps.length; i++) {
            if (!heldStamps[i].dropped()) {
                heldStamps[i] = printed;
                heldNumbers[i] = number;
                return;
            }
        }
    }

    private void releaseHeldStamps() {
        for (int i = 0; i < heldStamps.length; i++) {
            if (heldStamps[i].dropped()) {
                stamp.trigger(heldStamps[i], heldNumbers[i], cfg, rng);
                heldStamps[i] = Prize.NONE;
            }
        }
    }

    /**
     * How much of this totem is showing: the takeover, times how far it has risen out of the dark.
     * The same product the picture draws it at.
     */
    private float visibility() {
        if (phase != Phase.INTRO) {
            return takeover;
        }
        float t = Math.min(1.0F, phaseTime / Math.max(0.05F, cfg.introSeconds));
        float rise = 1.0F - (1.0F - t) * (1.0F - t) * (1.0F - t);
        return takeover * rise;
    }

    /** The other totem, for the picture. Null while there is only one run. */
    public AnimationDirector second() {
        return second != null && second.owningScreen() ? second : null;
    }

    /**
     * Where this totem stands between the middle of the screen and its own half, 0 to 1 - the left
     * half for the first, the right for the second.
     *
     * <p>Held where it is while a totem fades out, so neither totem moves while it disappears.
     */
    public float split() {
        return split;
    }

    /** True once this run has finished and is only fading off the screen, or has gone from it. */
    public boolean leaving() {
        return !playing();
    }

    /**
     * True when a kill landing right now would raise a second totem rather than be thrown away.
     *
     * <p>Read by the detector. Two is the limit, and a run that has already played its ending has
     * nothing to put a second totem beside.
     */
    @Override
    public boolean acceptsSecond() {
        // Never beside the scare: its words are written across the whole screen.
        return !isSecond && !spent && scareMayGiveWay() && (second == null || !second.owningScreen());
    }

    /**
     * True unless this run is the scare and it can no longer be taken back: the face is showing, its
     * scream has been started, or it is the preview of the scare, which is asked for by name. A scare
     * that is only rolled and not yet shown gives way to a second kill - see {@link #openSecond}.
     */
    private boolean scareMayGiveWay() {
        return !scare || (!scareShown && !scareCued && !scareForced);
    }

    /**
     * A drop arrived in the inventory.
     *
     * <p><b>News can only ever be raised.</b> A Wiki Tiki rolls its rare drops independently, so one
     * kill can announce two of them in either order, and the totem can only say one thing - so it
     * says the better one, whichever arrived first. See {@link Prize#best}.
     *
     * <p>The intro exists largely to hold a window open for this, and the window is a little wider
     * than that. Outcomes lock when the first mask starts turning, but a mask keeps its carved face
     * hidden until the corner, so up to that moment nothing has been shown and there is still nothing
     * to contradict: late news is taken and the outcomes are simply decided again. After it, the
     * animation is committed, and a message that arrives then is one the run cannot honour without
     * lying about what it has already shown you.
     *
     * @param dropped what arrived; {@link Prize#NONE} is ignored
     */
    @Override
    public void notifyDrop(Prize dropped) {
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
            // This run has already played its ending and been written down - it was skipped before
            // the item arrived, most likely. Too late to show, and it still dropped: counted, and
            // stamped. Unless it is an item the run already wrote down, which is the same drop
            // reported twice rather than a second one.
            if (drops.add(dropped)) {
                confirmed = Prize.best(confirmed, dropped);
                lateDrop(dropped);
            }
            return;
        }
        if (!drops.add(dropped)) {
            // The same item reported twice.
            return;
        }
        // What really came out of the kill, whenever the line turned up. Kept apart from what the
        // totem is allowed to show: a mask that has already turned cannot be rewritten without the
        // animation lying about a carving the player has read, but the item did drop, and a counter
        // that quietly forgets it is not being honest, it is being broken.
        confirmed = Prize.best(confirmed, dropped);

        Prize raised = Prize.best(prize, dropped);
        if (raised == prize) {
            // Something lesser than what the totem is already climbing to - a Bobbin' Scriptures under
            // a Tiki Mask, say. Counted either way; carved into the third mask if that is still unseen.
            considerExtra();
            return;
        }
        if (!outcomesLocked) {
            prize = raised;
            considerExtra();
            return;
        }
        // A run on its way to a Bobbin' Scriptures on the third mask forces every mask up to it to land,
        // so as long as the third has not shown its face, going on to a fourth mask after it
        // contradicts nothing already seen - the Scriptures are still carved into the third.
        boolean overBobbin = prize == Prize.BOBBIN && raised.crownTier() > prize.crownTier()
                && faceUnseen(Prize.BOBBIN.crownTier());
        if (revisable() || overBobbin) {
            prize = raised;
            rollOutcomes(-1, true);
            considerExtra();
        }
    }

    /**
     * Carves a Bobbin' Scriptures that dropped alongside something better into the third mask - its own
     * crown - while that mask has not shown its face yet. The fourth then turns for the real drop.
     *
     * <p>Only on a totem of its own: on a double hook the two items are two totems' business, and the
     * pair shares them out one each. Never on the scare, which is a kill that dropped nothing.
     */
    private void considerExtra() {
        if (extra.dropped() || scare || isSecond || (second != null && second.owningScreen())) {
            return;
        }
        Prize lesser = Prize.BOBBIN;
        if (drops.contains(lesser) && prize.crownTier() > lesser.crownTier() && faceUnseen(lesser.crownTier())) {
            extra = lesser;
        }
    }

    /**
     * True while nothing of mask {@code tier}'s carving has been seen: it has not started turning, or
     * it is turning and has not reached the corner where its face swings into view.
     */
    private boolean faceUnseen(int tier) {
        if (phase == Phase.IDLE || phase == Phase.INTRO) {
            return true;
        }
        if (active < tier) {
            return true;
        }
        return active == tier && phase == Phase.SPINNING
                && reels[tier].angle() < ReelProfile.TOTAL_DEGREES - ReelProfile.CORNER_DEGREES;
    }

    /**
     * A drop reported after this kill's totem had already played - a sack report, which Hypixel
     * sends in batches, or an item that arrived after the animation was skipped. Too late to show;
     * the counters still get it, and so does the stamp: a drop always leaves its sticker.
     */
    @Override
    public void lateDrop(Prize dropped) {
        if (dropped == null || !dropped.dropped()) {
            return;
        }
        stats.count(dropped);
        stats.dryStreak = 0;
        stats.save();
        if (dropped.stamps()) {
            printStamp(dropped, stats.stampCount(dropped));
        }
    }

    /**
     * Whether this line belongs to the other totem instead.
     *
     * <p>Two kills and one line, and nothing in the line says which of them it came out of. It goes
     * to a totem that has not been given anything yet, because two drops shown as two is right far
     * more often than two drops shown as one - and whichever way it is assigned, one line is
     * honoured once, so the pair never shows more than the game handed over.
     *
     * <p>"Given" means handed an item, not "showing one". It used to ask what each totem was showing,
     * so on a double hook where the first totem was already past its first corner both masks went to
     * the second - which already had one - and the first was left with nothing: one stamp for two
     * drops. A totem that cannot show an item any more still counts it and still prints its stamp.
     */
    private boolean giveToSecond(Prize dropped) {
        if (second == null || !second.owningScreen()) {
            return false;
        }
        if (!confirmed.dropped() && revisable()) {
            // Nothing on this totem yet and it can still change its mind: it keeps it.
            return false;
        }
        if (!second.confirmed.dropped()) {
            // The second has been given nothing: it takes it.
            second.notifyDrop(dropped);
            return true;
        }
        if (!confirmed.dropped()) {
            // Both would have to hold two otherwise. This one has had nothing, so it keeps it - shown
            // if it still can be, and stamped either way.
            return false;
        }
        if (second.revisable()) {
            second.notifyDrop(dropped);
            return true;
        }
        return false;
    }

    /**
     * Whether the animation can still change its mind about what it is playing for.
     *
     * <p>True while nothing has been revealed: through the intro, and through the first mask's turn
     * until it reaches the corner where its carved face swings into view. Deliberately not extended
     * past the first mask - later than that the totem is standing on carvings it has already shown
     * you, and rewriting the run under them is how an animation starts telling lies.
     */
    private boolean revisable() {
        if (phase == Phase.INTRO) {
            return true;
        }
        return phase == Phase.SPINNING && active == 0
                && reels[0].angle() < ReelProfile.TOTAL_DEGREES - ReelProfile.CORNER_DEGREES;
    }

    /**
     * {@code /tikipreview}: a kill played exactly as a real one is, with whatever it dropped rolled at
     * the real drop rates by the caller - so almost always nothing, the masks rolled at their own odds,
     * and the one in five hundred scare as likely as it ever is. Nothing about it can be chosen, and
     * like every preview it writes nothing down. Never two at once.
     *
     * @param rolled what the dice said this kill dropped; empty for nothing
     */
    public void beginPreview(java.util.List<Prize> rolled) {
        phase = Phase.IDLE;
        second = null;
        split = 0.0F;
        begin(Prize.NONE);
        forcedTest = true;
        // Still in the intro, so every item is taken exactly as a real drop landing with the kill.
        for (Prize drop : rolled) {
            notifyDrop(drop);
        }
    }

    /**
     * Preview of one prize, played exactly as it would be if it had dropped - which is the only way
     * to see it without one actually dropping.
     */
    public void beginTest(Prize forced) {
        beginTest(forced == null || !forced.dropped() ? 0 : forced.tiers(), forced);
    }

    /**
     * Preview with a forced number of masks and a forced prize.
     *
     * <p>Used for the near miss and the runs that stop early, where the number is the point. For a
     * prize, prefer {@link #beginTest(Prize)}: how far up the totem a prize climbs is the prize's
     * own business and not a number a caller should have to know.
     */
    public void beginTest(int masksToLand, Prize forced) {
        phase = Phase.IDLE;
        second = null;
        split = 0.0F;
        begin(forced);
        forcedTest = true;
        rollOutcomes(masksToLand, prize.dropped());
        outcomesLocked = true;
    }

    /**
     * A preview of two totems at once: what a double hook looks like.
     *
     * <p>The second one is raised exactly as a second kill raises it - its own intro, its own rolls,
     * its own ending - so what it shows is what happens.
     */
    /**
     * The scare, on demand: four masks, the scary tiki, the words. Exactly what one kill in five hundred
     * with nothing in it plays - nothing about it is different for being a preview except that nothing
     * is written down.
     */
    public void beginTestScare() {
        phase = Phase.IDLE;
        second = null;
        split = 0.0F;
        begin(Prize.NONE);
        forcedTest = true;
        scareForced = true;
        rollOutcomes(-1, false);
        outcomesLocked = true;
    }

    public void beginTestPair(Prize firstPrize, Prize secondPrize) {
        beginTestPair(firstPrize, secondPrize, 0.0F);
    }

    /**
     * {@code /tikitest double <first> <second> [seconds]}: a double hook, the second Wiki Tiki killed that
     * many seconds after the first (2026-09-22) - 0 is both at once. The second is opened exactly as a
     * second kill opens it, so what it shows is what happens: beside the first while that one is still
     * going, or as a totem of its own once the first has finished.
     *
     * <p>A totem of the pair that dropped nothing rolls its masks at the real odds, as a real kill would -
     * not forced to come up bare on the first - so the two are never made to follow each other.
     */
    public void beginTestPair(Prize firstPrize, Prize secondPrize, float delaySeconds) {
        if (firstPrize != null && firstPrize.dropped()) {
            beginTest(firstPrize);
        } else {
            beginRolledTest();
        }
        pendingSecond = secondPrize == null ? Prize.NONE : secondPrize;
        pendingSecondIn = Math.max(0.0F, delaySeconds);
        if (pendingSecondIn <= 0.0F) {
            openPendingSecond();
        }
    }

    /**
     * {@code /tikitest <drop> <drop>}: one Wiki Tiki that dropped both (2026-09-22, "let me also test an
     * animation with 2 drops"). Played exactly as a real kill with the two items is: the better one is the
     * crown, and a Bobbin' Scriptures beside something better is carved into the third mask on the way.
     */
    public void beginTestDrops(Prize a, Prize b) {
        Prize best = Prize.best(a, b);
        Prize other = best == a ? b : a;
        if (best.dropped()) {
            beginTest(best);
        } else {
            beginRolledTest();
        }
        // Still in the intro, so it is taken exactly as a second item landing with the kill.
        notifyDrop(other);
    }

    /** A preview kill that dropped nothing, its masks rolled at the real odds. Nothing is written down. */
    private void beginRolledTest() {
        phase = Phase.IDLE;
        second = null;
        split = 0.0F;
        begin(Prize.NONE);
        forcedTest = true;
    }

    /**
     * The second kill of a delayed preview pair, now. Beside the first if it can still take one; if the
     * first has already finished, the moment the screen is free it rises as a totem of its own - which is
     * what a real kill that late would do.
     */
    private void openPendingSecond() {
        if (acceptsSecond()) {
            Prize next = pendingSecond;
            pendingSecondIn = -1.0F;
            pendingSecond = Prize.NONE;
            secondIsTest = true;
            openSecond(next);
            return;
        }
        boolean free = !owningScreen()
                || (phase == Phase.RELEASING && (second == null || !second.owningScreen()));
        if (free) {
            // As a real kill during the fade would: a fresh totem, not one beside a totem that is leaving.
            Prize next = pendingSecond;
            pendingSecondIn = -1.0F;
            pendingSecond = Prize.NONE;
            if (next.dropped()) {
                beginTest(next);
            } else {
                beginRolledTest();
            }
        }
        // Otherwise the first is still leaving the screen: asked again next frame.
    }

    /**
     * Cut to the end.
     *
     * <p>Reaching for a menu mid-animation used to leave the totem drawing over an open inventory,
     * so Escape and the inventory key land here instead: every mask that was going to land is
     * dropped straight onto its resting angle and the result is settled immediately. The outcome is
     * whatever it already was - skipping cannot change what the totem was going to say, and the kill
     * still counts.
     */
    public void skip() {
        if (second != null) {
            second.skip();
        }
        if (phase == Phase.IDLE || phase == Phase.RELEASING) {
            return;
        }
        // A skip settles both totems at once, so neither of them waits for the other.
        forced = true;
        if (prize == Prize.AQUAMARINE && crownTime >= 0.0F) {
            // The max win stops with the skip, like the rest of a run's sound does.
            audio.onJackpotSkipped();
        }
        if (!outcomesLocked) {
            rollOutcomes(-1, prize.dropped());
            outcomesLocked = true;
        }
        if (scare && !scareShown) {
            // Skipped before it could happen. The scare is not shown half-played: the fourth mask
            // simply comes up bare, the way any other kill with nothing in it ends.
            if (scareCued) {
                audio.onScareSkipped();
            }
            scare = false;
            reels[reels.length - 1].reviseOutcome(false);
        } else if (scareShown && phase == Phase.SCARE) {
            audio.onScareSkipped();
            scareShown = false;
        }
        // Only as far as the crown. On a prize whose crown is not the fourth mask the masks above it
        // are never asked anything, and landing them here - blank, because they were never going to
        // land - would turn a drop into a run that stopped one short of the top.
        for (int i = 0; i <= prize.crownTier(); i++) {
            reels[i].forceLanded();
            active = i;
            if (!reels[i].won()) {
                break;
            }
        }
        if (!scare && crowned()) {
            // Everything the ending does over time is simply done: a turn chain has run its course
            // without a sound, and a dye's light show is over.
            crownTime = 99.0F;
            chainTurnsHeard = prize.crownTier() + 1;
        }
        finish(scare ? false : crowned());
    }

    // ------------------------------------------------------------------ clock

    public void update(float dt) {
        lastUpdateNanos = System.nanoTime();
        if (!isSecond && pendingSecondIn >= 0.0F) {
            // A delayed preview pair: the second Wiki Tiki is killed on time.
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
            }
        }
        if (isSecond) {
            // Where the pair stands is the first's to decide, for both of them.
            return;
        }
        AnimationDirector pair = second != null && second.owningScreen() ? second : null;
        if (pair != null) {
            boolean mine = playing();
            boolean theirs = pair.playing();
            // A totem that has finished is never moved while it disappears - a totem that drifts as it
            // fades is moving for nothing - and the one still going takes the middle.
            // A totem that has itself just come up bare stays where it is too: it is about to leave.
            if (mine && theirs) {
                // Making room for the second totem.
                split = approach(split, 1.0F, dt / SPLIT_TIME);
            } else if (mine && !failing()) {
                split = approach(split, 0.0F, dt / RECENTRE_TIME);
            } else if (theirs && !pair.failing()) {
                pair.split = approach(pair.split, 0.0F, dt / RECENTRE_TIME);
            }
            if (mine != theirs && !untrimmed && (mine ? pair.takeover : takeover) <= 0.02F) {
                // One totem on its own again: the mix comes back up to where one is heard at.
                untrimmed = true;
                audio.setEnsemble(1.0F);
            }
        } else if (phase == Phase.IDLE && takeover <= 0.001F) {
            // Gone from the screen; the next run starts in the middle.
            split = 0.0F;
        } else if (playing() && !failing()) {
            // Still going after the second has gone: finish the glide back to the middle.
            split = approach(split, 0.0F, dt / RECENTRE_TIME);
        }
    }

    private void step(float dt) {
        if (phase == Phase.IDLE) {
            takeover = approach(takeover, 0.0F, dt * 4.0F);
            if (armedUntilMs != 0L && !armed()) {
                disarm();
            }
            return;
        }

        phaseTime += dt;
        float target = (phase == Phase.RELEASING) ? 0.0F : 1.0F;
        float rate = (phase == Phase.INTRO) ? 3.2F : 2.6F;
        if (phase == Phase.RELEASING && twinPlaying()) {
            // Leaving the other totem still going: out of its way quickly.
            rate = PAIR_LEAVE_RATE;
        }
        if (phase == Phase.RELEASING && scareShown) {
            // The scare leaves slowly.
            rate = 1.0F / SCARE_FADE_SECONDS;
        }
        takeover = approach(takeover, target, dt * rate);

        for (Reel reel : reels) {
            reel.tick(dt);
        }
        if (crownTime >= 0.0F) {
            crownTime += dt;
            chainSounds();
        }
        // The sound is handed the few numbers it reads rather than the whole state machine, so the
        // arrangement can be rendered and measured offline without this class coming with it.
        // Only the totem carrying the music drives it: see the note on the second totem above.
        if (leads()) {
            audio.update(dt, phase == Phase.SPINNING, active, reels[active].angle(), climb());
        }

        switch (phase) {
            case INTRO -> {
                if (phaseTime >= cfg.introSeconds) {
                    if (!outcomesLocked) {
                        rollOutcomes(-1, prize.dropped());
                        outcomesLocked = true;
                    }
                    startReel(0);
                }
            }
            case SPINNING -> {
                if (scare && active == reels.length - 1) {
                    // Not a mask. It happens the instant the face swings into view - not when the
                    // mask has settled - and the scream is started a moment ahead so it is heard then.
                    Reel reel = reels[active];
                    float toCorner = reel.secondsToCorner();
                    if (!scareCued && toCorner <= SCARE_AUDIO_LEAD) {
                        scareCued = true;
                        audio.onScareRevealed(toCorner);
                    }
                    if (toCorner <= 0.0F) {
                        if (!scareCued) {
                            scareCued = true;
                            audio.onScareRevealed(0.0F);
                        }
                        // The mask carries on turning into place underneath the scare.
                        phase = Phase.SCARE;
                        phaseTime = 0.0F;
                        scareShown = true;
                    }
                } else if (!reels[active].landed()) {
                    Reel reel = reels[active];
                    if (!breakCued && leads() && reel.secondsToLanding() <= BREAK_AUDIO_LEAD) {
                        breakCued = true;
                        audio.onBreakAhead();
                    }
                } else {
                    breakCued = false;
                    phase = Phase.REVEAL;
                    phaseTime = 0.0F;
                    if (active == prize.crownTier() && reels[active].won() && prize.dropped()) {
                        crownTime = 0.0F;
                    }
                    if (prize == Prize.AQUAMARINE && active == prize.crownTier() && reels[active].won()) {
                        // One in fifty thousand: the max win, from the moment it lands.
                        audio.onJackpotLanded();
                    } else if (leads()) {
                        audio.onReelLanded(active, reels[active].won());
                        if (active == extraTier() && reels[active].won()) {
                            // The Scriptures on the way up: a small flourish of their own, and on.
                            audio.onExtraLanded();
                        }
                    } else {
                        audio.onSecondLanded(active, reels[active].won());
                    }
                }
            }
            case REVEAL -> {
                boolean bare = !reels[active].won();
                if (bare && twinPlaying()) {
                    hurried = true;
                }
                if (phaseTime >= (bare ? failPauseSeconds() : cfg.revealPauseSeconds)) {
                    if (bare) {
                        phase = Phase.FAIL_OUTRO;
                        phaseTime = 0.0F;
                        if (leads() && !twinPlaying()) {
                            // The bed winds down with the run carrying it. Not while the other totem is
                            // still going: it takes the music on a moment from now, and the drums
                            // stopping under it for that moment would be a hole in the music.
                            audio.onFailOutro();
                        }
                    } else if (active < prize.crownTier()) {
                        startReel(active + 1);
                    } else {
                        // The crown has landed and there is nothing above it to ask.
                        phase = Phase.WIN_OUTRO;
                        phaseTime = 0.0F;
                        // The dye's payout has been playing since it landed.
                        if (prize != Prize.AQUAMARINE && leads()) {
                            audio.onWin(prize.celebration());
                        } else if (prize != Prize.AQUAMARINE) {
                            audio.onSecondWin(prize.celebration());
                        }
                    }
                }
            }
            case FAIL_OUTRO -> {
                if (phaseTime >= failOutroSeconds()) {
                    finish(false);
                }
            }
            case WIN_OUTRO -> {
                if (phaseTime >= winOutroSeconds()) {
                    finish(true);
                }
            }
            case SCARE -> {
                if (phaseTime >= SCARE_HOLD_UNTIL) {
                    finish(false);
                }
            }
            case RELEASING -> {
                // The first of a pair that has left the second still going stays here, gone from the
                // screen, until the second has finished too: the pair is one reveal to everything
                // outside it, and a kill in the meantime must not start a third totem.
                boolean waiting = !isSecond && second != null && second.owningScreen();
                if (takeover <= 0.02F && phaseTime >= cfg.stampDelaySeconds && !waiting) {
                    if (scareShown) {
                        // Gone, and the room stays quiet for a while. Nothing is drawn; nothing
                        // plays but the last of the heartbeat.
                        aftermathUntilMs = System.currentTimeMillis() + SCARE_AFTERMATH_MS;
                    }
                    phase = Phase.IDLE;
                    phaseTime = 0.0F;
                }
            }
            default -> {
            }
        }
    }

    private void startReel(int i) {
        active = i;
        phase = Phase.SPINNING;
        phaseTime = 0.0F;
        breakCued = false;

        // One slider per mask, and they escalate by default. The length of a turn is fixed for that
        // mask and has nothing to do with what it is about to show, so a longer final turn gives
        // nothing away - it is the anticipation spin every slot floor has run for fifty years.
        float duration = cfg.spinSecondsFor(i);

        reels[i].start(duration, cfg, rng);
        if (leads()) {
            audio.onReelStart(i, duration);
        } else {
            audio.onSecondReelStart(i, duration);
        }
    }

    /**
     * Decides the whole animation up front.
     *
     * <p>Two rules keep it honest. If something really dropped, every mask up to the crown is forced
     * to land, so the animation can never say no and then hand you a Tiki Mask. And if it did not
     * drop, the crown <em>cannot</em> land - it is not a roll at all, it is the game telling you what
     * happened. Reaching the crown is therefore the real thing being decided, and the masks below it
     * are independent rolls at {@link #CHANCES}.
     *
     * <p>Nothing above the crown ever lands. On a Bobbin' Scriptures that is the fourth mask, which is
     * simply never asked - and until the third one turns, a run on its way to a crown at the third
     * mask is indistinguishable from one climbing toward the fourth.
     */
    private void rollOutcomes(int forceMasks, boolean dropped) {
        boolean[] win = new boolean[4];
        scare = false;

        if (forceMasks >= 0) {
            for (int i = 0; i < 4; i++) {
                win[i] = i < forceMasks;
            }
        } else if (dropped) {
            // A drop always wins, and a drop is never the scare.
            for (int i = 0; i < 4; i++) {
                win[i] = i <= prize.crownTier();
            }
        } else if (scareForced || (!isSecond && second == null && rng.nextInt(SCARE_ODDS) == 0)) {
            // Nothing dropped, and the dice say the scare. It climbs all four like a jackpot would -
            // and the fourth is not a mask. Never on a totem sharing the screen with another.
            scare = true;
            for (int i = 0; i < 4; i++) {
                win[i] = true;
            }
        } else {
            win[0] = rng.nextFloat() < CHANCES[0];
            win[1] = win[0] && rng.nextFloat() < CHANCES[1];
            win[2] = win[1] && rng.nextFloat() < CHANCES[2];
            win[3] = false;
        }

        // Revised rather than set, because this can run a second time on a drop that arrived
        // late - and by then the first mask is turning and must not be put back to its start.
        for (int i = 0; i < 4; i++) {
            reels[i].reviseOutcome(win[i]);
        }
    }

    private void finish(boolean won) {
        // Two endings that land together hand the screen back together; see maySettle. Called again
        // every frame from the outro until the other one has caught up. A totem that came up bare
        // does not wait for anybody: there is nothing of it left to see.
        spent = true;
        if (won && !maySettle()) {
            return;
        }
        // Leaving the other totem still going: it takes the middle of the screen, and the music.
        AnimationDirector twin = other();
        boolean early = !forced && twin != null && twin.playing() && !twin.spent;
        // The scary tiki is not a mask landing. As far as the counters are concerned the run got to
        // the fourth mask and stopped at three, which is exactly what happened in the game.
        int landed = scare ? reels.length - 1 : masksLanded();
        lastMasksLanded = landed;

        // The fourth mask only ever spins on a run whose crown is the fourth mask, so a prize that
        // ends lower did not reach it however well the run went.
        boolean reachedFinalReel = scare || (landed >= 3 && prize.crownTier() == reels.length - 1);

        record(landed, reachedFinalReel);

        // The stamp prints what really dropped, with that item's lifetime count under it - written
        // down just above, so the number is the one this kill made it, and for a dye the count off
        // both creatures, since it is one item. It prints what the game gave you rather than what the
        // totem got to show: a skip before the item arrived, or news too late for a mask that had
        // already turned, still leaves the sticker. A drop always does.
        if (confirmed.stamps()) {
            int number = stats.stampCount(confirmed);
            if (forcedTest) {
                // A preview writes nothing down, so it prints the number it would have been - and a
                // preview pair of the same item prints the two numbers in a row.
                number += 1 + (previewStampedBeside(confirmed) ? 1 : 0);
            }
            stamped = confirmed;
            printStamp(confirmed, number);
        } else if (!early) {
            // Nothing of its own to print, but the pair is done: anything held back goes down now.
            owner().releaseHeldStamps();
        }

        if (cfg.chatSummary) {
            // The summary reports what really dropped rather than what the totem got to show: a line
            // in chat is a record, and a record that leaves out a Tiki Mask is simply wrong.
            String line = confirmed == Prize.MASK
                    ? "§6Tiki Mask §e#" + (stats.masksDropped + (forcedTest ? 1 : 0)) + "§6!"
                    : confirmed.announcement();
            StringBuilder also = new StringBuilder();
            for (Prize drop : drops) {
                if (drop != confirmed) {
                    also.append(" §7+ ").append(drop.title());
                }
            }
            com.butcher.skymaxx.SkyMaxx.chat(line != null
                    ? line + also
                    : "§8Totem stopped at §7" + landed + "§8/4.");
        }

        if (early && leads()) {
            handedOver = true;
            if (twin.leads() && !twin.failing()) {
                twin.takeLead();
            }
        } else if (leads()) {
            audio.onAnimationEnd(won);
        }
        phase = Phase.RELEASING;
        phaseTime = 0.0F;
    }

    /** This totem carries on the music the other was carrying, from wherever it has got to. */
    private void takeLead() {
        audio.resumeBed(active, phase == Phase.SPINNING ? reels[active].angle() : 0.0F, climb());
    }

    /** True when the other totem of a preview pair has already printed this item. */
    private boolean previewStampedBeside(Prize printed) {
        AnimationDirector twin = isSecond ? first : second;
        return twin != null && twin.forcedTest && twin.stamped == printed;
    }

    /**
     * Writes the run into the lifetime counters, exactly once.
     *
     * <p>It counts {@link #confirmed} rather than whatever the totem managed to show. A drop can
     * land after the outcomes have locked and after the first mask has passed its corner, and the
     * animation cannot honour that without contradicting a carving already on screen - so the reveal
     * ignores it, correctly. The counters ignoring it as well meant a real Tiki Mask could leave no
     * trace anywhere in the mod, which is not honesty, it is amnesia.
     *
     * <p><b>A preview writes down nothing at all</b> - not the kill, not the masks, and not the item.
     * It used to count the item so the stamp's number would move, and that put a Tiki Mask into the
     * statistics every time {@code /tikitest} was run. The stamp prints the number it would have been
     * instead; see {@link #finish}.
     */
    private void record(int landed, boolean reachedFinalReel) {
        if (recorded) {
            return;
        }
        recorded = true;
        if (!forcedTest) {
            stats.recordKill(landed, reachedFinalReel, confirmed);
            // And anything lesser that came with it: a kill that gave you a Tiki Mask and a Bobbin'
            // Scriptures gave you two items, whichever of them the totem was about.
            boolean more = false;
            for (Prize drop : drops) {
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

    /**
     * How long the animation holds after the crown, which is how much room the prize is given to be
     * celebrated in.
     *
     * <p>Scaled off {@link Prize#celebration()} rather than taken straight from the config, but not
     * scaled all the way: a smaller ending should be shorter and should still land, and an outro cut
     * to a fraction of itself reads as the animation being cut off rather than as it finishing.
     */
    private float winOutroSeconds() {
        float seconds = cfg.winOutroSeconds * (0.6F + 0.4F * prize.celebration());
        if (prize == Prize.AQUAMARINE) {
            // Long enough for the whole max win before the stamp comes down on the end of it.
            seconds = Math.max(seconds, JACKPOT_HOLD - cfg.revealPauseSeconds);
        }
        return seconds;
    }

    // --------------------------------------------------------- the turn chain

    /**
     * How many times round each mask goes when this prize is on the crown: once for a Troubled Bubble
     * and a Tiki Mask, twice for an Aquamarine Dye, and not at all for anything else.
     */
    public static int chainTurns(Prize prize) {
        return switch (prize) {
            case BUBBLE, MASK -> 1;
            case AQUAMARINE -> 2;
            default -> 0;
        };
    }

    /** How long one mask's part of this prize's chain takes, from winding back to settling square. */
    public static float chainSeconds(Prize prize) {
        return chainTurns(prize) >= 2 ? DOUBLE_TURN_SECONDS : TURN_SECONDS;
    }

    /** The beat between one mask of this prize's chain and the one under it. */
    public static float chainStep(Prize prize) {
        return prize == Prize.AQUAMARINE ? DYE_CHAIN_STEP : CHAIN_STEP;
    }

    /** True when this prize turns the masks into itself on the way round, rather than only turning them. */
    public static boolean chainChangesSkin(Prize prize) {
        return prize == Prize.BUBBLE || prize == Prize.AQUAMARINE;
    }

    /** When mask {@code tier} starts its turn, in seconds after the crown landed. */
    private float chainStart(int tier) {
        return cfg.revealPauseSeconds + CHAIN_AFTER_PAUSE + (prize.crownTier() - tier) * chainStep(prize);
    }

    /**
     * The sound of each mask's turn as the chain reaches it, crown first - started a moment ahead so
     * it is heard with the turn rather than a buffer behind it.
     */
    private void chainSounds() {
        if (chainTurns(prize) == 0 || !crowned()) {
            return;
        }
        int crown = prize.crownTier();
        while (chainTurnsHeard <= crown
                && crownTime >= chainStart(crown - chainTurnsHeard) - CHAIN_AUDIO_LEAD) {
            float lead = Math.max(0.0F, chainStart(crown - chainTurnsHeard) - crownTime);
            audio.onChainTurn(prize, chainTurnsHeard, lead, chainTurnsHeard == crown);
            chainTurnsHeard++;
        }
    }

    /**
     * Seconds since mask {@code tier} started its turn, or below zero when it has not - which is
     * always, unless a prize with a chain is on the crown and the chain has reached this mask.
     */
    public float chainSince(int tier) {
        if (chainTurns(prize) == 0 || crownTime < 0.0F || tier < 0 || tier > prize.crownTier()) {
            return -1.0F;
        }
        return crownTime - chainStart(tier);
    }

    /** How far mask {@code tier} is through its turn, 0 to 1, or below zero before it starts. */
    public float chainTurn(int tier) {
        float since = chainSince(tier);
        return since < 0.0F ? -1.0F : Math.min(1.0F, since / chainSeconds(prize));
    }

    /** Degrees mask {@code tier} is turned past where it rests: 0 unless it is in its turn. */
    public float chainSpin(int tier) {
        float turn = chainTurn(tier);
        return turn <= 0.0F || turn >= 1.0F ? 0.0F : turnDegrees(turn, chainTurns(prize));
    }

    /**
     * How far mask {@code tier} has changed from carved wood into the prize, 0 to 1 - always 0 on a
     * chain that only turns the masks. It follows the angle rather than the clock, so it happens
     * exactly while the front is turned away.
     */
    public float chainMorph(int tier) {
        if (!chainChangesSkin(prize)) {
            return 0.0F;
        }
        float turn = chainTurn(tier);
        if (turn < 0.0F) {
            return 0.0F;
        }
        if (turn >= TURN_AT[3]) {
            // Past the overshoot: the settle never swings back as far as the change.
            return 1.0F;
        }
        float from = prize == Prize.AQUAMARINE ? DYE_MORPH_FROM_DEGREES : BUBBLE_MORPH_FROM_DEGREES;
        float to = prize == Prize.AQUAMARINE ? DYE_MORPH_TO_DEGREES : BUBBLE_MORPH_TO_DEGREES;
        float k = (turnDegrees(turn, chainTurns(prize)) - from) / (to - from);
        return k < 0.0F ? 0.0F : (k > 1.0F ? 1.0F : k);
    }

    /** True once mask {@code tier} is more the prize than a mask. */
    public boolean chainChanged(int tier) {
        return chainMorph(tier) >= 0.5F;
    }

    /**
     * The degrees the skin changes at the middle of, on this run's chain: where its light is
     * brightest. On a chain that does not change the skin, the first time the back goes past.
     */
    public float chainChangeDegrees() {
        return prize == Prize.AQUAMARINE
                ? (DYE_MORPH_FROM_DEGREES + DYE_MORPH_TO_DEGREES) * 0.5F
                : (BUBBLE_MORPH_FROM_DEGREES + BUBBLE_MORPH_TO_DEGREES) * 0.5F;
    }

    /** One whole turn's curve: degrees past rest at {@code turn}, 0 to 1 of the way through it. */
    public static float turnDegrees(float turn) {
        return turnDegrees(turn, 1);
    }

    /**
     * The turn's curve for a mask going {@code turns} times round: the same wind back, the same
     * shape, and everything after the wind back that many times as far.
     */
    public static float turnDegrees(float turn, int turns) {
        if (turn <= 0.0F) {
            return TURN_DEGREES[0];
        }
        float times = Math.max(1, turns);
        for (int i = 1; i < TURN_AT.length; i++) {
            if (turn <= TURN_AT[i]) {
                float span = TURN_AT[i] - TURN_AT[i - 1];
                float t = (turn - TURN_AT[i - 1]) / span;
                float t2 = t * t;
                float t3 = t2 * t;
                return (2 * t3 - 3 * t2 + 1) * keyDegrees(i - 1, times)
                        + (t3 - 2 * t2 + t) * span * TURN_SPEED[i - 1] * times
                        + (-2 * t3 + 3 * t2) * keyDegrees(i, times)
                        + (t3 - t2) * span * TURN_SPEED[i] * times;
            }
        }
        return TURN_DEGREES[TURN_DEGREES.length - 1] * times;
    }

    /**
     * A keyframe's degrees on a turn that goes round {@code times} times. The turn itself is scaled;
     * the wind back before it and the overshoot and settle after it are not, so two turns end with the
     * same small swing past square that one does.
     */
    private static float keyDegrees(int key, float times) {
        float whole = 360.0F * times;
        return switch (key) {
            case 0, 1 -> TURN_DEGREES[key];
            case 2 -> TURN_DEGREES[key] * times;
            default -> whole + (TURN_DEGREES[key] - 360.0F);
        };
    }

    /** How fast the turn is going at {@code turn}: 0 standing still, 1 at its fastest. */
    public static float turnSpeed(float turn) {
        if (turn <= 0.0F || turn >= 1.0F) {
            return 0.0F;
        }
        float a = Math.max(0.0F, turn - 0.004F);
        float b = Math.min(1.0F, turn + 0.004F);
        float perTurn = (turnDegrees(b) - turnDegrees(a)) / (b - a);
        return Math.min(1.0F, Math.abs(perTurn) / TURN_SPEED[2]);
    }

    /** Seconds since the crown landed showing a prize, or below zero before it has. */
    public float crownTime() {
        return crownTime;
    }

    /**
     * True when the animation still holds the screen but the clock has stopped being driven.
     *
     * <p>The whole thing runs off the render loop, and the render loop is not guaranteed: hiding the
     * HUD with F1 or a level load will stop the totem being drawn, and a frozen animation would then
     * hold the mute and the hidden HUD indefinitely. The client tick watches for that and aborts.
     */
    public boolean stalled() {
        return owningScreen() && lastUpdateNanos != 0L
                && System.nanoTime() - lastUpdateNanos > 1_500_000_000L;
    }

    /** Bail out cleanly, e.g. on disconnect. Nothing is recorded and nothing is shown. */
    /**
     * Bail out cleanly, e.g. on disconnect or when the totem stops being drawn.
     *
     * <p>Nothing more is shown, and a run that had already been told what dropped is still written
     * down. It used to be thrown away wholesale, so a Wiki Tiki killed a second before a disconnect -
     * or one whose animation stalled because the HUD was not being drawn - vanished from the
     * statistics as though it had never happened, and the stamp missed a number.
     */
    public void abort() {
        if (second != null) {
            second.abort();
            second = null;
        }
        pendingSecondIn = -1.0F;
        if (scareShown) {
            audio.onScareSkipped();
            scareShown = false;
        }
        aftermathUntilMs = 0L;
        if (phase != Phase.IDLE && phase != Phase.RELEASING) {
            record(masksLanded(), false);
        }
        phase = Phase.IDLE;
        phaseTime = 0.0F;
        takeover = 0.0F;
        split = 0.0F;
        handedOver = false;
        heldStamps[0] = Prize.NONE;
        heldStamps[1] = Prize.NONE;
        lastUpdateNanos = 0L;
        disarm();
        if (!isSecond) {
            audio.setEnsemble(1.0F);
            audio.onAnimationEnd(false);
        }
    }

    private static float approach(float current, float target, float step) {
        return current < target ? Math.min(target, current + step) : Math.max(target, current - step);
    }

    // ----------------------------------------------------------------- access

    public Phase phase() {
        return phase;
    }

    public float phaseTime() {
        return phaseTime;
    }

    public Reel[] reels() {
        return reels;
    }

    public int activeIndex() {
        return active;
    }

    public Reel activeReel() {
        return reels[active];
    }

    /**
     * What this run is playing for.
     *
     * <p>The renderer reads it for everything that differs between one ending and another: which
     * tier is the crown, what is carved into it, what colour the light is and how big the ending
     * gets. Everything else about the animation is the same whatever this says.
     */
    public Prize prize() {
        return prize;
    }

    /**
     * The lesser drop carved into a mask on the way up to the crown - a Bobbin' Scriptures on the third
     * - or {@link Prize#NONE}. See {@link #extra}.
     */
    public Prize extra() {
        return extra;
    }

    /** Which mask {@link #extra()} is carved into, or -1 when there is none. */
    public int extraTier() {
        return extra.dropped() ? extra.crownTier() : -1;
    }

    /** True once the crown has landed: the run got where it was going. */
    public boolean crowned() {
        return reels[prize.crownTier()].showsMask();
    }

    /**
     * Owns the screen: muted audio and hidden HUD, and once there is an animation to show, the scrim
     * and the blur too.
     *
     * <p>True through the pre-roll as well, which is the point of the pre-roll: the screen is claimed
     * from before the creature dies, so nothing of the kill - not a sound, not another mod's popup -
     * ever reaches the player. Nothing is drawn until {@link #takeover()} comes off zero.
     */
    public boolean owningScreen() {
        return phase != Phase.IDLE || takeover > 0.001F || armed()
                || (second != null && second.owningScreen());
    }

    /** True while the animation is still deciding something, which is when input is intercepted. */
    public boolean running() {
        if (phase != Phase.IDLE && phase != Phase.RELEASING) {
            return true;
        }
        return second != null && second.running();
    }

    /** 0-1 fade shared by every screen effect. */
    public float takeover() {
        return takeover;
    }

    /** True when this run's crown is the scary tiki. The picture reads its face off this. */
    public boolean scare() {
        return scare;
    }

    /** True once the scary tiki has landed and the scare is playing out, through its fade. */
    public boolean scareShown() {
        return scareShown && (phase == Phase.SCARE || phase == Phase.RELEASING);
    }

    /** Seconds since the scary tiki's face swung into view, carried on through the fade. */
    public float scareTime() {
        if (phase == Phase.SCARE) {
            return phaseTime;
        }
        return phase == Phase.RELEASING && scareShown ? SCARE_HOLD_UNTIL + phaseTime : 0.0F;
    }

    /** Seconds since the quiet after a scare began. */
    public float aftermathSeconds() {
        if (!inAftermath()) {
            return -1.0F;
        }
        return SCARE_AFTERMATH_MS / 1000.0F - (aftermathUntilMs - System.currentTimeMillis()) / 1000.0F;
    }

    /** True for the quiet after a scare has gone: the game stays silent. */
    public boolean inAftermath() {
        return aftermathUntilMs != 0L && System.currentTimeMillis() < aftermathUntilMs;
    }

    /** 0 as the aftermath starts, 1 when it is over. */
    public float aftermathProgress() {
        if (!inAftermath()) {
            return 1.0F;
        }
        return 1.0F - (aftermathUntilMs - System.currentTimeMillis()) / (float) SCARE_AFTERMATH_MS;
    }

    /** Masks standing on the totem right now. */
    public int masksLanded() {
        int n = 0;
        for (Reel reel : reels) {
            if (reel.showsMask()) {
                n++;
            }
        }
        return n;
    }

    public int lastMasksLanded() {
        return lastMasksLanded;
    }

    public boolean testRun() {
        return forcedTest;
    }

    /**
     * How hard the animation is currently leaning on you: 0 through the opening sweep, 1 from the
     * corner onward, and it climbs across the stretch the mask spends fighting.
     *
     * <p>Everything that builds reads this - the riser and the heartbeat in the sound, the light
     * closing in on the totem, the leaves. It is the same curve in the sound and in the picture on
     * purpose; two builds that disagree read as noise.
     */
    public float anticipation() {
        if (phase != Phase.SPINNING) {
            // Released the instant a mask lands. The build is only worth anything if it stops.
            return 0.0F;
        }
        float remaining = ReelProfile.TOTAL_DEGREES - reels[active].angle();
        if (remaining <= ReelProfile.CORNER_DEGREES) {
            return 1.0F;
        }
        float span = BUILD_FROM_DEGREES - ReelProfile.CORNER_DEGREES;
        float t = (BUILD_FROM_DEGREES - remaining) / Math.max(1.0F, span);
        return t < 0.0F ? 0.0F : (t > 1.0F ? 1.0F : t);
    }

    /**
     * How restless the foliage should be.
     *
     * <p>A <b>step per mask reached</b>, not a continuous climb. {@link #climb()} rises smoothly all
     * the way through every turn, and driving the leaves off it meant they were being asked to move
     * at a slightly different speed on every frame of the animation - which is most of what made
     * them look like they were shaking at random. A value that only changes when a mask lands can be
     * eased into over half a second and is then rock steady until the next one, so the frame is
     * visibly more agitated at each mask and calm in between. The build at each corner is added on
     * top, because that one is supposed to be felt.
     */
    public float foliageAgitation() {
        if (phase == Phase.IDLE || phase == Phase.INTRO) {
            return 0.0F;
        }
        float perMask = active / (float) (reels.length - 1);
        return Math.min(1.35F, perMask + anticipation() * 0.45F);
    }

    /**
     * 1 while the fourth mask is turning and 0 otherwise: the leaves swing quicker through the last
     * turn (asked for 2026-09-17). Picture only - nothing about the run reads it.
     */
    public float foliageHurry() {
        return phase == Phase.SPINNING && active >= reels.length - 1 ? 1.0F : 0.0F;
    }

    /**
     * How far along the whole four mask climb the animation is, 0 to 1, and it never goes backwards
     * within a run. The drums ride this: it is what keeps them accelerating straight through the
     * reveals instead of easing off at every one.
     */
    public float climb() {
        if (phase == Phase.IDLE || phase == Phase.INTRO) {
            return 0.0F;
        }
        float reelProgress = (phase == Phase.SPINNING) ? reels[active].progress() : 1.0F;
        return Math.min(1.0F, (active + reelProgress) / 4.0F);
    }
}
