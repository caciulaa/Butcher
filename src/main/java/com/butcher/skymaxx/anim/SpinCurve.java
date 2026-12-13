package com.butcher.skymaxx.anim;

/**
 * Maps normalised time to normalised rotation for a single reel.
 *
 * <p>The curve is a cubic Hermite spline through hand placed control points with Catmull-Rom
 * tangents. That choice matters: a monotone interpolant would be smoother, but it would also make it
 * impossible to express the thing that sells the whole effect, which is the mask briefly slipping
 * <em>backwards</em> as it fights the last few degrees. Overshoot is a feature here, not a bug.
 *
 * <p>Control points are generated from a {@link ReelProfile} in terms of degrees still to travel,
 * so the deceleration always peaks at the reveal regardless of whether the spin lasts one second or
 * seven.
 */
public final class SpinCurve {

    /**
     * How much the rock between a grind and a slip lingers at each end of it, 0 for a pure swing and 1
     * for a full stop. A little: enough that the mask seems to catch before it gives, not so much that
     * it sticks.
     */
    private static final float ROCK_DWELL = 0.35F;

    /** Where the corner is, as a fraction of the half turn. Nothing before it is allowed to reach it. */
    private static final float CORNER_FRACTION = 0.5F;

    private final float[] times;
    private final float[] values;
    private final float[] tangents;

    /**
     * True for a segment that runs from one turning point of the fight to the next - the top of a
     * grind to the bottom of its slip, or back. See {@link #rock}.
     */
    private final boolean[] rocking;

    private final float totalDegrees;
    private final float judderDegrees;
    private final float judderFrequency;
    private final float judderDecay;

    private SpinCurve(float[] times, float[] values, float totalDegrees,
                      float judderDegrees, float judderFrequency, float judderDecay) {
        this.times = times;
        this.values = values;
        this.totalDegrees = totalDegrees;
        this.judderDegrees = judderDegrees;
        this.judderFrequency = judderFrequency;
        this.judderDecay = judderDecay;
        this.tangents = computeTangents(times, values);
        this.rocking = new boolean[times.length];
        markTurningPoints();
    }

    /**
     * The fight before the corner, rocked rather than jerked.
     *
     * <p>A keyframe where the mask changes direction - the top of a grind, the bottom of a slip - is a
     * turning point, and it is given no speed at all: the mask comes to rest there for an instant the
     * way anything rocking does. And a segment from one turning point to the next is not a spline
     * piece but one swing, a half sine with a touch of a dwell at either end, so its speed rises and
     * falls in one smooth hump.
     *
     * <p>Until 2026-09-17 the whole fight was the Catmull-Rom spline, which kept speed through each
     * turning point and changed how hard it was accelerating at every keyframe: the velocity traced a
     * row of sharp V's, the first slip hit four hundred degrees a second backwards, and the tipping
     * back and forth read as twitching (the user: "a little primitive next to the new animations").
     * The keyframes are the same ones - as many stalls, the same backslip, the corner at the same
     * moment - so the tease is the same tease.
     */
    private void markTurningPoints() {
        int n = times.length;
        boolean[] turning = new boolean[n];
        for (int i = 1; i < n - 1; i++) {
            turning[i] = values[i] < CORNER_FRACTION
                    && (values[i] - values[i - 1]) * (values[i + 1] - values[i]) < 0.0F;
            if (turning[i]) {
                tangents[i] = 0.0F;
            }
        }
        for (int i = 0; i < n - 1; i++) {
            rocking[i] = turning[i] && turning[i + 1];
        }
    }

    /** One swing from {@code from} to {@code to}, {@code s} of the way through it. */
    private static float rock(float from, float to, float s) {
        float swing = 0.5F - 0.5F * (float) Math.cos(Math.PI * s);
        float settle = s * s * s * (s * (6.0F * s - 15.0F) + 10.0F);
        return from + (to - from) * (swing + (settle - swing) * ROCK_DWELL);
    }

    /**
     * @param totalDegrees total sweep; callers keep this at an odd multiple of 180 so the mask
     *                     always comes to rest showing its far face
     */
    public static SpinCurve build(float totalDegrees, ReelProfile profile, float resistanceScale,
                                  float judderDegrees) {
        float[][] tail = profile.tail();

        float tailStartTime = tail[0][0];
        float tailStartRemaining = tail[0][1];
        float tailStartProgress = (totalDegrees - tailStartRemaining) / totalDegrees;

        // Constant velocity cruise preceded by a quadratic spin-up. Requiring the quadratic to hand
        // over with matching velocity gives L = p / (T - s/2), where the quadratic itself covers
        // L*s/2 of progress across its span s.
        float spinUp = Math.min(profile.spinUpFraction(), tailStartTime * 0.5F);
        float slope = tailStartProgress / (tailStartTime - spinUp * 0.5F);
        float spinUpProgress = slope * spinUp * 0.5F;

        int n = 4 + tail.length;
        float[] times = new float[n];
        float[] values = new float[n];

        int i = 0;
        times[i] = 0.0F;
        values[i++] = 0.0F;

        // Two samples of the quadratic, so the spline actually traces the acceleration.
        times[i] = spinUp * 0.5F;
        values[i++] = spinUpProgress * 0.25F;

        times[i] = spinUp;
        values[i++] = spinUpProgress;

        // Midpoint of the cruise stops the spline bowing between its two ends.
        float cruiseMid = (spinUp + tailStartTime) * 0.5F;
        times[i] = cruiseMid;
        values[i++] = spinUpProgress + slope * (cruiseMid - spinUp);

        for (float[] point : tail) {
            float remaining = point[1];
            if (point.length > 2 && point[2] != 0.0F) {
                remaining += point[2] * resistanceScale;
            }
            times[i] = point[0];
            values[i++] = (totalDegrees - remaining) / totalDegrees;
        }

        // The final keyframe must be exact or the mask settles crooked.
        times[n - 1] = 1.0F;
        values[n - 1] = 1.0F;

        separate(times);

        return new SpinCurve(times, values, totalDegrees,
                judderDegrees * profile.judderScale(), profile.judderFrequency(), 7.5F);
    }

    /**
     * Forces the knots strictly apart, working backwards from the fixed end.
     *
     * <p>Two keyframes landing on the same instant is the one thing a Catmull-Rom spline cannot
     * survive: the centred difference at that knot divides by nothing, the tangent explodes, and the
     * mask snaps through a whole revolution in a single frame. A profile that asks for it gets the
     * knots nudged apart instead, which costs a few thousandths of the turn and nothing else.
     */
    private static void separate(float[] times) {
        float minimum = 1.0E-3F;
        for (int i = times.length - 2; i >= 0; i--) {
            if (times[i] > times[i + 1] - minimum) {
                times[i] = times[i + 1] - minimum;
            }
        }
        // A pathological table could have pushed the front below zero; slide the whole thing back.
        if (times[0] < 0.0F) {
            float shift = -times[0];
            float scale = 1.0F / (1.0F + shift);
            for (int i = 0; i < times.length; i++) {
                times[i] = (times[i] + shift) * scale;
            }
        }
    }

    /** Absolute rotation in degrees at normalised time {@code t}. */
    public float degrees(float t) {
        if (t <= 0.0F) {
            return 0.0F;
        }
        if (t >= 1.0F) {
            return totalDegrees;
        }
        return totalDegrees * evaluate(t) + judder(t);
    }

    /** Angular velocity in degrees per second; drives the motion blur on the faces. */
    public float velocity(float t, float durationSeconds) {
        float h = 0.004F;
        float lo = Math.max(0.0F, t - h);
        float hi = Math.min(1.0F, t + h);
        float dt = (hi - lo) * durationSeconds;
        return dt <= 0.0F ? 0.0F : (degrees(hi) - degrees(lo)) / dt;
    }

    private float evaluate(float t) {
        int seg = segmentFor(t);
        float t0 = times[seg];
        float t1 = times[seg + 1];
        float h = t1 - t0;
        if (h <= 0.0F) {
            return values[seg];
        }
        float s = (t - t0) / h;
        if (rocking[seg]) {
            return rock(values[seg], values[seg + 1], s);
        }
        float s2 = s * s;
        float s3 = s2 * s;

        float h00 = 2.0F * s3 - 3.0F * s2 + 1.0F;
        float h10 = s3 - 2.0F * s2 + s;
        float h01 = -2.0F * s3 + 3.0F * s2;
        float h11 = s3 - s2;

        return h00 * values[seg]
                + h10 * h * tangents[seg]
                + h01 * values[seg + 1]
                + h11 * h * tangents[seg + 1];
    }

    /**
     * A decaying oscillation that peaks near the end of the spin and is forced to zero at t=1 so the
     * resting angle stays exact. This is the buzz of a heavy thing grinding to a halt; it is layered
     * on top of the spline rather than baked into it so it can be dialled independently.
     */
    private float judder(float t) {
        if (judderDegrees <= 0.0F) {
            return 0.0F;
        }
        float remaining = 1.0F - t;
        float envelope = (float) Math.exp(-judderDecay * remaining) * remaining;
        // exp(-d*r)*r peaks at r = 1/d; normalise so judderDegrees means what it says.
        float peak = (float) (Math.exp(-1.0) / judderDecay);
        return judderDegrees * (envelope / peak)
                * (float) Math.sin(2.0 * Math.PI * judderFrequency * t * t);
    }

    private int segmentFor(float t) {
        int lo = 0;
        int hi = times.length - 1;
        while (lo < hi - 1) {
            int mid = (lo + hi) >>> 1;
            if (times[mid] <= t) {
                lo = mid;
            } else {
                hi = mid;
            }
        }
        return lo;
    }

    private static float[] computeTangents(float[] t, float[] v) {
        int n = t.length;
        float[] m = new float[n];
        for (int i = 0; i < n; i++) {
            if (i == 0) {
                m[i] = (v[1] - v[0]) / Math.max(1.0E-5F, t[1] - t[0]);
            } else if (i == n - 1) {
                m[i] = (v[n - 1] - v[n - 2]) / Math.max(1.0E-5F, t[n - 1] - t[n - 2]);
            } else {
                m[i] = (v[i + 1] - v[i - 1]) / Math.max(1.0E-5F, t[i + 1] - t[i - 1]);
            }
        }
        // Land flat. Without this the mask arrives with residual speed and looks like it clipped.
        m[n - 1] *= 0.15F;
        return m;
    }
}
