package com.butcher.skymaxx.anim;

import java.util.ArrayList;
import java.util.List;

/**
 * The shape of one mask turning half a revolution, as keyframes of
 * {@code {timeFraction, degreesRemaining}} with an optional third slot for backslip.
 *
 * <p>Every mask rotates exactly 180 degrees: it starts with its bare back to you and finishes
 * showing whatever is carved on the front. The landmark that matters is {@link #CORNER_DEGREES}
 * remaining, where the model is corner on and the carved face begins to swing into view.
 *
 * <p>The turn is in three acts:
 *
 * <ol>
 *   <li><b>The sweep.</b> The first fifty degrees go by fast, and nothing is decided.</li>
 *   <li><b>The fight.</b> From there to the corner the mask resists <em>more and more</em>: a run of
 *       stalls, each slower and each losing more ground than the last, where the third column pushes
 *       {@code remaining} back up and the mask genuinely rotates backwards.</li>
 *   <li><b>The break.</b> At the corner it gives, and the last ninety degrees are torn through in
 *       under a tenth of the turn - the carved face slams into view rather than drifting in.</li>
 * </ol>
 *
 * <p>Keyframes are written in degrees remaining rather than time fractions, so the fight always
 * happens at the corner whether the turn lasts one second or seven.
 */
public final class ReelProfile {

    /** Every mask turns exactly half a revolution. */
    public static final float TOTAL_DEGREES = 180.0F;

    /** Corner on. The carved face starts to appear here and not one degree before. */
    public static final float CORNER_DEGREES = 90.0F;

    /** Where the fight starts; everything above this is the opening sweep. */
    private static final float GRIND_START = 133.0F;

    /** Where the stalls hand over to the breakthrough, a few degrees short of the corner. */
    private static final float GRIND_END = 94.0F;

    /** Time fraction at which the opening sweep is over. */
    private static final float GRIND_START_TIME = 0.22F;

    /**
     * Time held back between the last stall and the corner. The mask has to get from where the final
     * slip left it down to corner-on somewhere, and running the stalls right up to the break would
     * also stack two keyframes on the same instant, which a spline through them cannot make sense of.
     */
    private static final float APPROACH_TIME = 0.035F;

    /**
     * How the fight's time is shared between the stalls: each gets {@code k + this} parts of it. At 1.2
     * the first stall was so short its slip snapped back at four hundred degrees a second; at 1.9 the
     * stalls still lengthen one after another, just less steeply (2026-09-17).
     */
    private static final float STALL_TIME_BASE = 1.9F;

    /**
     * How much of each stall is the grind forward; the rest is the slip back. 0.62 until 2026-09-17,
     * when the slips were given a little longer so the mask rocks back rather than jerking back.
     */
    private static final float GRIND_SHARE = 0.56F;

    /**
     * The break, as {@code {fraction of the time left after the corner, degrees remaining}}.
     *
     * <p>No wind-up: the moment the corner is passed the mask is already at full speed, and it
     * spends the whole of the break slowing down into the landing. Anything gentler at the front
     * gives you a look at the answer while it is still arriving, which is the one thing the reveal
     * cannot afford.
     */
    private static final float[][] BREAK = {
            {0.00F, 90.0F},
            {0.20F, 58.0F},
            {0.42F, 30.0F},
            {0.64F, 13.0F},
            {0.84F, 4.0F},
            {1.00F, 0.0F}
    };

    /**
     * One profile per tier, bottom to top.
     *
     * <p>Each mask up the totem is heavier than the one below it - more stalls, deeper backslip -
     * and breaks <em>later</em>, which is what makes the snap sharper the higher you get. The bottom
     * mask spends 7% of its turn past the corner; the top one spends 3.2%, about a sixteenth of a
     * second at the default length. By then you are not watching it arrive, you are being shown it.
     */
    public static final ReelProfile[] BY_TIER = {
            build(2, 1.5F, 0.930F, 0.055F, 0.55F, 9.0F, APPROACH_TIME),
            build(3, 2.2F, 0.945F, 0.050F, 0.80F, 10.0F, APPROACH_TIME),
            build(4, 3.0F, 0.958F, 0.045F, 1.05F, 11.0F, APPROACH_TIME),
            build(5, 3.8F, 0.968F, 0.040F, 1.35F, 12.0F, APPROACH_TIME)
    };

    /**
     * The longest the break may take on each tier, in seconds, and the longest the last creep into the
     * corner may: no cap on the bottom two, a short one on the third and a shorter one on the fourth.
     *
     * <p>Everything else about a turn is a share of however long the turn is, and so were these - so the
     * slower the fourth mask was set, the slower it actually came round once it broke. At the user's own
     * lengths (2.0 s for the first mask, 6.0 s for the fourth) the crown took 0.19 s to come round and
     * crept 0.21 s into the corner before that, against 0.14 s and 0.07 s for the first mask: the one
     * turn that decides anything was the softest of the four (the user, 2026-09-18: "make the last mask's
     * final turn more QUICK and impactful, right now the first one feels better than the last one"). Now
     * however long the fourth mask fights, it tears round in under a tenth of a second. The fight takes
     * up the time it gives back. The third was given the same later that day, a little slower ("apply
     * what you did to the 4th masks but also to the third mask, but with a little less impact and speed").
     */
    private static final float[] BREAK_SECONDS = {Float.MAX_VALUE, Float.MAX_VALUE, 0.12F, 0.095F};
    private static final float[] APPROACH_SECONDS = {Float.MAX_VALUE, Float.MAX_VALUE, 0.065F, 0.055F};

    /**
     * Recoil after the mask slams to a stop, in degrees, per tier.
     *
     * <p>Slight on purpose. It is not a bounce, it is the shudder of something heavy hitting its
     * stop, and it exists because the break is now abrupt enough that landing dead still looks like
     * a dropped frame. The third's and the fourth's are the hardest, and harder since their breaks got
     * quicker (2026-09-18): they arrive at speed and have to be seen to hit something.
     */
    private static final float[] RECOIL = {1.6F, 2.1F, 3.3F, 4.2F};

    public static float recoilFor(int tier) {
        return RECOIL[Math.max(0, Math.min(RECOIL.length - 1, tier))];
    }

    private final float spinUpFraction;
    private final float judderScale;
    private final float judderFrequency;
    private final float[][] tail;

    // What it was built from, so a turn of a given length can be built again with its break capped.
    private final int stalls;
    private final float slip;
    private final float breakTime;

    private ReelProfile(float spinUpFraction, float judderScale, float judderFrequency,
                        float[][] tail, int stalls, float slip, float breakTime) {
        this.spinUpFraction = spinUpFraction;
        this.judderScale = judderScale;
        this.judderFrequency = judderFrequency;
        this.tail = tail;
        this.stalls = stalls;
        this.slip = slip;
        this.breakTime = breakTime;
    }

    public static ReelProfile forTier(int tier) {
        return BY_TIER[Math.max(0, Math.min(BY_TIER.length - 1, tier))];
    }

    /**
     * This tier's turn at a given length: the same, unless the length would make its break or the
     * creep into the corner longer than {@link #BREAK_SECONDS} allows, in which case the break comes
     * later and the fight gets the difference.
     */
    public static ReelProfile forTier(int tier, float durationSeconds) {
        int t = Math.max(0, Math.min(BY_TIER.length - 1, tier));
        ReelProfile base = BY_TIER[t];
        float duration = Math.max(0.2F, durationSeconds);
        float breakAt = Math.max(base.breakTime, 1.0F - BREAK_SECONDS[t] / duration);
        float approach = Math.min(APPROACH_TIME, APPROACH_SECONDS[t] / duration);
        if (breakAt == base.breakTime && approach == APPROACH_TIME) {
            return base;
        }
        return build(base.stalls, base.slip, breakAt, base.spinUpFraction, base.judderScale,
                base.judderFrequency, approach);
    }

    /**
     * @param stalls    how many times the mask grabs and slips on its way to the corner
     * @param slip      backslip of the last stall in degrees; earlier ones are proportionally less
     * @param breakTime time fraction at which the mask reaches the corner and lets go
     * @param spinUp    length of the quadratic spin up at the very start
     * @param approach  time fraction between the last stall and the corner; see {@link #APPROACH_TIME}
     */
    private static ReelProfile build(int stalls, float slip, float breakTime, float spinUp,
                                     float judderScale, float judderFrequency, float approach) {
        List<float[]> rows = new ArrayList<>();
        rows.add(new float[]{GRIND_START_TIME, GRIND_START});

        // Degrees are handed out front loaded and time back loaded, which is the whole trick: each
        // stall covers less ground than the one before it and takes longer doing it.
        float degreeWeight = 0.0F;
        float timeWeight = 0.0F;
        for (int k = 0; k < stalls; k++) {
            degreeWeight += stalls - k + 0.6F;
            timeWeight += k + STALL_TIME_BASE;
        }

        float degreesSpan = GRIND_START - GRIND_END;
        float timeSpan = breakTime - approach - GRIND_START_TIME;

        float degreesDone = 0.0F;
        float timeDone = 0.0F;
        for (int k = 0; k < stalls; k++) {
            degreesDone += (stalls - k + 0.6F) / degreeWeight;
            float segmentTime = (k + STALL_TIME_BASE) / timeWeight;

            float remaining = GRIND_START - degreesSpan * degreesDone;
            // Most of a stall is the grind; the slip is the shorter part at the end of it.
            float grindEnd = timeDone + segmentTime * GRIND_SHARE;
            float slipEnd = timeDone + segmentTime;
            timeDone = slipEnd;

            float depth = slip * (stalls == 1 ? 1.0F : 0.45F + 0.55F * k / (stalls - 1));

            rows.add(new float[]{GRIND_START_TIME + timeSpan * grindEnd, remaining});
            rows.add(new float[]{GRIND_START_TIME + timeSpan * slipEnd, remaining, depth});
        }

        rows.add(new float[]{breakTime, CORNER_DEGREES});
        for (int i = 1; i < BREAK.length; i++) {
            float t = breakTime + (1.0F - breakTime) * BREAK[i][0];
            rows.add(new float[]{Math.min(1.0F, t), BREAK[i][1]});
        }

        return new ReelProfile(spinUp, judderScale, judderFrequency, rows.toArray(new float[0][]),
                stalls, slip, breakTime);
    }

    public float spinUpFraction() {
        return spinUpFraction;
    }

    public float judderScale() {
        return judderScale;
    }

    public float judderFrequency() {
        return judderFrequency;
    }

    public float[][] tail() {
        return tail;
    }
}
