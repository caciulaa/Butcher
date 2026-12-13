package com.butcher.skymaxx.anim;

import com.butcher.skymaxx.config.TikiConfig;

import java.util.Random;

/**
 * One mask of the totem.
 *
 * <p>Every mask turns exactly half a revolution. It starts with its bare back to you and finishes
 * showing whichever face is carved on the front - the tiki if it landed, plain timber if it did not.
 * The sides of the model are the same either way, so nothing about the outcome is readable until the
 * mask passes the corner at {@link ReelProfile#CORNER_DEGREES} remaining.
 */
public class Reel {

    public enum State {
        /** Not its turn yet. Bare back to the player, dead still. */
        WAITING,
        SPINNING,
        LANDED
    }

    public final int index;
    private final ReelProfile profile;

    private State state = State.WAITING;
    private boolean won;
    private float duration;
    private float elapsed;
    private SpinCurve curve;

    /** Runs 0 -> 1 over the moments after landing; drives the flash and the glow. */
    private float landFlash;

    /** Seconds since the mask hit its stop, for the recoil. Negative once it has settled. */
    private float sinceLanded = -1.0F;

    /** How long the shudder lasts, and how fast and how hard it shakes. */
    private static final float RECOIL_SECONDS = 0.40F;
    private static final float RECOIL_HZ = 7.0F;
    private static final float RECOIL_DECAY = 9.0F;

    public Reel(int index) {
        this.index = index;
        this.profile = ReelProfile.forTier(index);
    }

    /**
     * Fixes what this mask will show without starting it. The director decides all four outcomes up
     * front so the animation can never contradict what the game actually gave you.
     */
    public void setOutcome(boolean willWin) {
        this.won = willWin;
        this.state = State.WAITING;
        this.elapsed = 0.0F;
        this.landFlash = 0.0F;
        this.sinceLanded = -1.0F;
        this.curve = null;
    }

    /**
     * Changes what this mask will show without disturbing a turn already under way.
     *
     * <p>{@link #setOutcome} puts the mask back to the start, which is right when the outcomes are
     * being decided and wrong once one is turning. This is for the second case: a drop that
     * arrives after the animation has begun, where the mask has to be told it is going to land after
     * all. Only safe while the carved face is still hidden - see {@code AnimationDirector.revisable}.
     */
    public void reviseOutcome(boolean willWin) {
        if (state == State.WAITING) {
            setOutcome(willWin);
        } else {
            this.won = willWin;
        }
    }

    public void start(float durationSeconds, TikiConfig cfg, Random rng) {
        this.duration = Math.max(0.2F, durationSeconds);
        this.elapsed = 0.0F;
        this.state = State.SPINNING;
        this.sinceLanded = -1.0F;
        // Slight variance so back-to-back turns never trace an identical path.
        float judder = TikiConfig.JUDDER_DEGREES * (0.8F + rng.nextFloat() * 0.4F);
        this.curve = SpinCurve.build(ReelProfile.TOTAL_DEGREES, ReelProfile.forTier(index, duration),
                TikiConfig.RESISTANCE_SCALE, judder);
    }

    public void tick(float deltaSeconds) {
        if (state == State.WAITING) {
            // Dead still until it is this mask's turn. Nothing moves, and nothing about a mask that
            // has not been asked a question yet should suggest it is about to answer one.
            return;
        }
        if (state == State.SPINNING) {
            elapsed += deltaSeconds;
            if (elapsed >= duration) {
                elapsed = duration;
                state = State.LANDED;
                landFlash = 0.0F;
                sinceLanded = 0.0F;
            }
        } else if (state == State.LANDED) {
            if (landFlash < 1.0F) {
                landFlash = Math.min(1.0F, landFlash + deltaSeconds * 2.4F);
            }
            if (sinceLanded >= 0.0F) {
                sinceLanded += deltaSeconds;
                if (sinceLanded > RECOIL_SECONDS) {
                    sinceLanded = -1.0F;
                }
            }
        }
    }

    /** Drops the mask straight onto its resting angle. Used when the player skips the animation. */
    public void forceLanded() {
        state = State.LANDED;
        elapsed = duration;
        landFlash = 1.0F;
        sinceLanded = -1.0F;
    }

    /** How far through its half turn the mask is, in degrees (0 to 180, plus any recoil). */
    public float angle() {
        if (state == State.WAITING) {
            return 0.0F;
        }
        if (state == State.LANDED || curve == null) {
            return ReelProfile.TOTAL_DEGREES + recoil();
        }
        return curve.degrees(elapsed / duration);
    }

    /**
     * The shudder as the mask hits its stop: a damped oscillation that dies to nothing well inside
     * half a second, so the carving always comes to rest exactly square to you.
     */
    private float recoil() {
        if (sinceLanded < 0.0F) {
            return 0.0F;
        }
        float envelope = (float) Math.exp(-RECOIL_DECAY * sinceLanded);
        return ReelProfile.recoilFor(index) * envelope
                * (float) Math.sin(2.0 * Math.PI * RECOIL_HZ * sinceLanded);
    }

    /**
     * Seconds until this mask reaches the corner and its carved face starts to swing into view: zero
     * once it has, and effectively forever before it has started turning.
     *
     * <p>Read ahead off the turn's own curve rather than estimated, because the fight before the
     * corner stalls and slips back and no fixed fraction of the turn says where it breaks. For a sound
     * that has to be started early to be heard at the moment the face appears.
     */
    public float secondsToCorner() {
        if (state == State.LANDED) {
            return 0.0F;
        }
        if (state != State.SPINNING || curve == null) {
            return Float.MAX_VALUE;
        }
        float corner = ReelProfile.TOTAL_DEGREES - ReelProfile.CORNER_DEGREES;
        float now = elapsed / duration;
        if (curve.degrees(now) >= corner) {
            return 0.0F;
        }
        for (int i = 1; i <= 200; i++) {
            float f = now + (1.0F - now) * i / 200.0F;
            if (curve.degrees(f) >= corner) {
                return (f - now) * duration;
            }
        }
        return (1.0F - now) * duration;
    }

    /** Seconds until this mask hits its stop: zero once it has, and forever before it starts turning. */
    public float secondsToLanding() {
        if (state == State.LANDED) {
            return 0.0F;
        }
        return state == State.SPINNING ? duration - elapsed : Float.MAX_VALUE;
    }

    /** Seconds since this mask hit its stop, while it is still shuddering from it; below zero otherwise. */
    public float sinceLanded() {
        return sinceLanded;
    }

    /** Yaw to hand the projector: 180 shows the bare back, 360 shows the carved face. */
    public float yaw() {
        return 180.0F + angle();
    }

    public float angularVelocity() {
        if (state != State.SPINNING || curve == null) {
            return 0.0F;
        }
        return curve.velocity(elapsed / duration, duration);
    }

    public float progress() {
        if (state == State.WAITING) {
            return 0.0F;
        }
        if (state == State.LANDED) {
            return 1.0F;
        }
        return elapsed / duration;
    }

    public State state() {
        return state;
    }

    public boolean won() {
        return won;
    }

    public boolean landed() {
        return state == State.LANDED;
    }

    /** True once the mask has settled showing a carving. */
    public boolean showsMask() {
        return state == State.LANDED && won;
    }

    /** True while this mask should be drawn with bare timber where the carving would be. */
    public boolean blanked() {
        return !won;
    }

    public float landFlash() {
        return landFlash;
    }
}
