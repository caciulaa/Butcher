package com.butcher.skymaxx.render.boa;

import com.butcher.skymaxx.boa.BoaDirector;
import com.butcher.skymaxx.boa.BoaDirector.Event;
import com.butcher.skymaxx.boa.BoaDirector.Kind;
import com.butcher.skymaxx.boa.BoaDirector.LoadStep;
import com.butcher.skymaxx.boa.BoaDirector.Phase;
import com.butcher.skymaxx.boa.BoaOdds;
import com.butcher.skymaxx.boa.BoaPrize;
import com.butcher.skymaxx.boa.BoaRun;
import com.butcher.skymaxx.render.model.ModelProjection;
import com.butcher.skymaxx.render.model.TikiModel;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

/**
 * Composes one frame of a Titanoboa run into a {@link BoaDrawList}.
 *
 * <p>A pure function of the director's state and its clock: nothing is remembered between frames,
 * and everything that follows from an event - shards, splashes, steam, a shockwave - is worked out
 * from how long ago that event was. So a frame from any moment of a run can be drawn from scratch,
 * which is what lets {@code tools/RenderBoa.java} draw exactly what the game draws.
 *
 * <h2>The look</h2>
 *
 * <p>The totem's. The snake is the two models the run was given, drawn through the same projector,
 * lit by the same three lights and snapped into the same six bands, tinted warm where the key
 * reaches and cool where it does not, and inked in the same dark green. Everything else is flat
 * tone with an ink line. What changes is the place: each run is shot in one of the
 * {@link BoaBackdrop}s - dusk, moonlight, fog, or the rare golden hour - and the warm and the cool
 * come from it.
 *
 * <h2>The scope</h2>
 *
 * <p>The GUI has no stencil, so the round view is made the other way round: the bayou is drawn over
 * a square, and a mask with a clear circle in it and black all round is laid on top. The world sways
 * under a reticle that stays put; the recoil moves the whole scope, reticle and all.
 *
 * <p><b>Every shot is aimed the same way, hit or miss.</b> The sway settles the same, the crosshair
 * stays on the segment, the round flies at it. A miss only shows itself in the last instant of the
 * flight, when the snake lunges forward out of the line and the round goes into the water where it
 * was - so nothing in the aim tells you which it is going to be.
 */
public final class BoaScene {

    /** The camera looks down at the water, not up a totem - a little, so the sky stays in view. */
    private static final float PITCH = -7.0F;

    /** How far out the waterline is drawn, in model units behind the snake. */
    private static final float HORIZON = 8.5F;

    /** Pixels per model unit at the first segment, as a fraction of the screen height. */
    private static final float UNIT = 0.19F;

    /**
     * How tight the scope is on each segment, tail to head.
     *
     * <p>Wide on the tail, so the whole snake - head included - is in the lens while the crosshair
     * sits on the last segment, and then closing in at every hit until the head fills the view. The
     * push is the goal gradient made literal: the nearer the end, the closer you are.
     */
    private static final float[] ZOOM = {0.60F, 0.72F, 0.88F, 1.10F, 1.50F};

    /** The fourth segment and the head, by index. */
    private static final int FOURTH = BoaPrize.SEGMENTS - 2;
    private static final int HEAD = BoaPrize.SEGMENTS - 1;

    /**
     * The snake: spacing between segments, how fast it swims, and its wave. The weave is side to
     * side, which a camera this low barely sees except as the segments turning; the ripple is up and
     * down, running from head to tail, and that is what reads as swimming.
     */
    private static final float SPACING = 0.64F;
    /** How fast it swims. 0.40 since 2026-09-14 (it was 0.30): the user wanted it more intense. */
    private static final float SPEED = 0.40F;
    private static final float AMPLITUDE = 0.30F;
    private static final float WAVE = 2.0F;

    /**
     * How far each segment bobs above and below where it rides, in model units.
     *
     * <p>The bob runs down the snake from head to tail. It used to be followed by the scope, which
     * held the segment it was aimed at perfectly still in the lens and moved the whole bayou up and
     * down round it instead - so the one segment you were watching was the one that never bobbed.
     * The scope follows where the snake rides now, and the snake bobs through the crosshair.
     */
    private static final float BOB = 0.06F;
    /** How fast the bob runs down its length, in radians a second. */
    private static final float RIPPLE_RATE = 4.0F;
    /**
     * Where a segment's middle sits above the water, in model units. Low enough that the bottom of
     * the block is still in the water at the top of the bob, so it never lifts clear of its own wake.
     */
    private static final float RIDE = 0.13F;

    /**
     * How far the head lifts as it rears up over the water, in model units.
     *
     * <p>Small on purpose. A body segment sits about a quarter of its height under the surface and the
     * head no deeper, so anything much past this takes the block clear of the water and leaves it
     * standing on it.
     */
    private static final float REAR_LIFT = 0.055F;

    /**
     * The foam round a body segment, in model units: along the snake and across it. Bigger than the
     * block all round, so the foam lies on the water outside it rather than inside it - the hole in
     * the middle of the ring is wider than the block at any turn (asked for 2026-09-15, after a ring
     * sized to the spacing sank into the segments). Longer than the spacing, so neighbouring rings
     * overlap and the foam runs down the snake as one wake. The head's is scaled up with it. See
     * {@link #wakes}.
     */
    private static final float WAKE_ALONG = 0.95F;
    private static final float WAKE_ACROSS = 1.04F;

    /**
     * How flat anything lying on the water is drawn, against how far it reaches into the scene. The
     * true figure for a camera seven degrees above the water is an eighth, and a ring that flat is a
     * line; this is what the rings round the snake were always drawn at, rounder than the truth, so
     * they read as rings.
     */
    private static final float SURFACE_SQUASH = 0.32F;

    /**
     * A miss, as the snake gets out of the way of it: how long before the round lands it moves, and
     * how far it carries the segment that was aimed at.
     *
     * <p>Five of them, one drawn per shot from the same dice the miss itself carries, because one
     * dodge played over and over stops being the snake reacting and turns into a thing the picture
     * does. They are all <em>the snake</em> moving and none of them is the scope moving: the camera
     * is locked to where the segment would have been, so what you see is the animal leaving the
     * crosshair rather than the crosshair leaving the animal.
     */
    private static final int DODGES = 5;
    private static final int BOLT = 0;
    private static final int DUCK = 1;
    private static final int WHIP = 2;
    private static final int REAR_BACK = 3;
    private static final int COIL = 4;

    /**
     * About how long before the round lands each of them starts - drawn a quarter either way per shot,
     * so the snake does not always flinch on the same frame of the flight. A big movement needs longer
     * to read.
     */
    private static final float[] DODGE_LEAD = {0.11F, 0.14F, 0.12F, 0.15F, 0.13F};

    /**
     * How far it carries the segment, in model units: a near miss only just clear of the crosshair, any
     * other well clear of it. A body segment is half a unit across.
     *
     * <p>0.33 and 0.46 until 2026-09-17, and only 45% of that had happened by the time the round
     * landed, so the crosshair was still on the snake when the round went into the water beside it
     * (the user: "make it actually miss by the boa moving out of the center of the crosshair").
     */
    private static final float DODGE_NEAR = 0.52F;
    private static final float DODGE_FAR = 0.70F;

    /** How much of the dodge has happened as the round lands; the rest follows through the splash. */
    private static final float DODGE_AT_IMPACT = 0.9F;

    /** About how long it holds clear after the round has gone in, and how long it takes to come back. */
    private static final float DODGE_HOLD = 0.14F;
    private static final float DODGE_BACK = 0.95F;

    /** Going under at the end: how long each segment takes, and how far behind the one ahead. */
    private static final float DIVE_TIME = 1.1F;
    private static final float DIVE_LAG = 0.17F;
    private static final float DIVE_DEPTH = 0.95F;
    /**
     * The same dive taken in a hurry: the snake breaking off because there is nothing left in the
     * chamber that could reach it, rather than going down after the last round was spent on it.
     */
    private static final float HASTY_DIVE = 0.5F;
    private static final float HASTY_LAG = 0.55F;

    /** The item's own light. Not the backdrop's: out of the scope it is lit in its own colour. */
    private static final int WARM = 0xFFFFD6A2;
    private static final int COOL = 0xFF4E6C8C;
    private static final int INK = BoaArt.INK;
    private static final int GOLD = 0xFFFFCC4A;
    private static final int BLACK = 0xFF020403;

    /**
     * The colour a segment turns when a round goes into it. It used to flash white; since 2026-09-14
     * it fades to red, which reads as a wound rather than as a camera flash.
     */
    private static final int HIT_RED = 0xFFE2231A;

    /** How long a hit segment stays on screen, red, fading, once it has started to boil away. */
    private static final float RED_TAIL = 0.16F;

    /**
     * When a drop out of the head arrives in the middle of the screen, in seconds of the reveal at a
     * pace of 1. It rises there from the burst on one long ease rather than being thrown there.
     */
    private static final float HEAD_ARRIVE = 1.45F;

    private static final float SEAM_BLEED = 1.01F;
    private static final int OUTLINE_STEPS = 8;

    private final BoaArtSet art;
    private final BoaRifle rifle = new BoaRifle();
    private final BoaRifle.Pose pose = new BoaRifle.Pose();
    private final List<ModelProjection.Face> faces = new ArrayList<>();
    private final ModelProjection.FacePool pool = new ModelProjection.FacePool();
    private static final Comparator<ModelProjection.Face> BACK_TO_FRONT =
            Comparator.comparingDouble(f -> f.depth);

    /** Set by the offline renderer to see one backdrop; null picks one per run. */
    private BoaBackdrop forcedBackdrop;

    // --------------------------------------------------------- frame state
    private BoaDirector d;
    private BoaDrawList out;
    private BoaBackdrop bd;
    private float W;
    private float H;
    private float t;
    private float st;
    private float cx;
    private float cy;
    private float shakeX;
    private float shakeY;

    // the scope camera
    private float lensX;
    private float lensY;
    private float lensR;
    private float camX;
    private float camY;
    private float camZ;
    private float unit;
    private float aimX;
    private float aimY;
    private final float cp = (float) Math.cos(Math.toRadians(PITCH));
    private final float sp = (float) Math.sin(Math.toRadians(PITCH));

    /** Scratch position. */
    private float px;
    private float py;
    private float pz;
    /** How far the scratch segment is below where it rides, in model units. */
    private float under;

    /** How far the head has gone under, once the fourth segment has handed over its item. */
    private float sinkHead;

    /**
     * While set, segments are placed where they would be without the lunge out of a miss: where the
     * scope is looking and where the round was going.
     */
    private boolean steady;

    /** While set, segments are placed where they ride, without their bob: where the scope follows. */
    private boolean level;

    /** The scratch segment's bob, -1 at the bottom of it and 1 at the top. */
    private float bob;

    /**
     * 1 for a run on its own, 0 for one drawn as one of two scopes side by side. Anything that belongs to
     * the edges of the whole screen rather than to the view - the leaves - goes with it: two scopes are
     * two plain scopes, not four bunches of leaves meeting in the middle.
     */
    private float solo = 1.0F;

    public BoaScene(BoaArtSet art) {
        this.art = art;
    }

    /** Shoots every run in one backdrop, for the offline renderer. Null goes back to one per run. */
    public void forceBackdrop(BoaBackdrop backdrop) {
        this.forcedBackdrop = backdrop;
    }

    // ================================================================= frame

    /**
     * @param scrim how far the world behind is darkened, 0 to 1, from the config
     */
    public void build(BoaDirector director, float width, float height, float scrim,
                      BoaDrawList list) {
        build(director, width, height, scrim, list, 0.0F);
    }

    /**
     * @param pair how far this run is being drawn as one of two scopes side by side, 0 to 1. The frame is
     *             composed at {@code width} by {@code height} from its own top left corner, and the caller
     *             places it and cuts it to its half.
     */
    public void build(BoaDirector director, float width, float height, float scrim,
                      BoaDrawList list, float pair) {
        this.solo = 1.0F - clamp01(pair);
        this.d = director;
        this.out = list;
        this.W = width;
        this.H = height;
        this.t = director.clock();
        this.st = director.sceneClock();
        this.cx = width * 0.5F;
        this.cy = height * 0.5F;
        this.sinkHead = 0.0F;
        this.steady = false;
        this.level = false;
        // Nothing on the water is in front of or behind a snake that has not been placed this frame.
        this.surface = IN_FRONT;
        java.util.Arrays.fill(lineN, 0);
        this.bd = forcedBackdrop != null ? forcedBackdrop : BoaBackdrop.forRun(director.backdropSeed());
        list.clear();

        float take = director.takeover();
        if (take <= 0.004F) {
            return;
        }
        shake();
        list.alpha(take);
        if (scrim > 0.0F) {
            list.fill(0, 0, W, H, argb(0.93F * scrim, 6, 12, 12));
        }

        Phase phase = director.phase();
        if (phase == Phase.RELEASING) {
            released();
            return;
        }
        switch (phase) {
            case LOAD -> chamber();
            case SPIN -> spin();
            case RAISE -> rifle();
            case SCOPE, AIM, FIRE, IMPACT, OPEN, EXPLODE, HOLD, FAIL, ESCAPE -> scope(1.0F);
            case REVEAL -> reveal(director.phaseTime());
            default -> {
            }
        }
    }

    /**
     * The screen being handed back: whatever the run ended on, fading.
     *
     * <p>The reveal carries on from where it had got to. Drawing it at some arbitrary later moment
     * instead - which is what a fixed number here did - put the item at a completely different angle
     * for the half second of the fade, so the last thing the reveal did was snap.
     */
    private void released() {
        Phase from = d.releasedFrom();
        if (from == Phase.HOLD) {
            // The lesser drop of a pair, floating over the water as its scope goes: it goes with it, still
            // in the scope, rather than coming up out of it into a reveal it never had.
            scope(1.0F);
            return;
        }
        if (d.shown().dropped()) {
            // However it ended - played out or skipped - what is left on screen is the item.
            float held = from == Phase.REVEAL ? d.releasedTime() : 2.6F / Math.max(0.2F, d.endPace());
            reveal(held + d.phaseTime());
        } else if (from == Phase.FAIL || from == Phase.ESCAPE || from == Phase.AIM
                || from == Phase.FIRE || from == Phase.IMPACT || from == Phase.OPEN
                || from == Phase.SCOPE) {
            scope(1.0F);
        }
    }

    /** The shake, off every recent impact, worked out from the clock so it never needs state. */
    private void shake() {
        float amount = 0.0F;
        for (Event e : d.events()) {
            float since = t - e.time();
            if (since < 0.0F || since > 1.2F) {
                continue;
            }
            float size = switch (e.kind()) {
                // The last round kicks harder.
                case SHOT -> e.near() ? 0.026F : 0.013F;
                case HIT -> 0.008F + 0.004F * e.segment();
                case EXPLODE -> since < burst() ? 0.004F : 0.05F;
                case POP -> 0.012F;
                case DIVE -> 0.006F;
                // Nothing for the fourth segment reading empty: the swing over to the head is the same
                // swing as onto any other segment, and lands without a jolt (2026-09-18).
                default -> 0.0F;
            };
            float from = switch (e.kind()) {
                case EXPLODE -> since - burst();
                default -> since;
            };
            if (from < 0.0F) {
                from = 0.0F;
            }
            amount = Math.max(amount, size * H * (float) Math.exp(-from * 9.0F));
        }
        if (d.phase() == Phase.LOAD && d.loadStep() == LoadStep.SEAT
                && d.loaded() > BoaOdds.MIN_BULLETS) {
            // A round past the fifth going home.
            amount = Math.max(amount, 0.010F * H * (float) Math.exp(-d.loadTime() * 11.0F));
        }
        shakeX = (hash(Float.floatToIntBits(t), 1) - 0.5F) * 2.0F * amount;
        shakeY = (hash(Float.floatToIntBits(t), 2) - 0.5F) * 2.0F * amount;
    }

    // =============================================================== chamber

    private float chamberSize() {
        return 0.44F * H;
    }

    private float chamberX() {
        return cx;
    }

    private float chamberY() {
        return cy + 0.06F * H;
    }

    /** The shot count under the cylinder, centred on a fixed line so a pop grows both ways. */
    private void count(int shown, float size, float ccy, float pop, float alpha) {
        float centre = ccy + size * 0.5F + 0.085F * H;
        float px = 0.11F * H * pop;
        int colour = shown > BoaOdds.MIN_BULLETS ? GOLD : 0xFFF2EEE2;
        label(String.valueOf(shown), cx, centre - px * 0.5F, px, withAlpha(colour, alpha), true);
        label(shown == 1 ? "SHOT" : "SHOTS", cx, centre + 0.07F * H, 0.032F * H,
                withAlpha(0xFFBFC7B8, 0.9F * alpha), true);
    }

    /** Where chamber {@code k} is with the cylinder turned by {@code theta} radians. */
    private float chamberAngle(int k, float theta) {
        return (float) Math.toRadians(-90.0 + 45.0 * k) + theta;
    }

    private void chamber() {
        float size = chamberSize();
        float ccx = chamberX() + shakeX;
        float ccy = chamberY() + shakeY;
        LoadStep step = d.loadStep();
        float lt = d.loadTime();
        float u = clamp01(lt / Math.max(0.001F, d.loadLength()));
        int loaded = d.loaded();
        float pace = d.chamberPace();

        float slide = 0.0F;
        float spinIn = 0.0F;
        if (step == LoadStep.INTRO) {
            float e = easeOutBack(u);
            slide = W * 0.7F * (1.0F - e);
            spinIn = (float) Math.toRadians(150.0) * (1.0F - e);
        }
        float ratchet = step == LoadStep.SEAT
                ? loaded - 1 + easeOutBack(clamp01(lt * pace / 0.12F))
                : loaded;
        float theta = (float) Math.toRadians(-45.0 * ratchet) + spinIn;
        float x = ccx + slide;

        // No title over the start of the run: the user asked for "TITANOBOA" to go (2026-09-15).

        // The halo behind the cylinder, which opens out when the chamber fills.
        float full = step == LoadStep.FULL ? clamp01(1.0F - lt * pace / BoaDirector.LOAD_FULL) : 0.0F;
        float glow = size * (1.9F + (full > 0.0F ? 1.4F * easeOut(1.0F - full) : 0.0F));
        out.sprite(BoaTex.GLOW, art.width(BoaTex.GLOW), art.height(BoaTex.GLOW), x, ccy, glow, glow,
                t * 0.12F, withAlpha(0xFFFFC870, 0.26F + 0.5F * full));

        drawCylinder(x, ccy, size, theta, 0, loaded, 1.0F, true);

        float rc = size * BoaArt.CHAMBER_RING;
        float base = size * (52.0F / 256.0F);
        float gateX = x;
        float gateY = ccy - rc;

        // A round past the fifth is gold, and lands harder: the chamber does not stop for it, but
        // it is not the same as the five that were always going in.
        boolean bonus = loaded > BoaOdds.MIN_BULLETS;
        // Where the round that just went in actually is. The cylinder ratchets it away from the gate
        // while it is still flashing, so a flourish nailed to the gate ends up going off over the
        // empty chamber that has turned up behind it.
        float seatA = chamberAngle((loaded - 1 + BoaOdds.CHAMBERS) % BoaOdds.CHAMBERS, theta);
        float seatX = x + (float) Math.cos(seatA) * rc;
        float seatY = ccy + (float) Math.sin(seatA) * rc;
        switch (step) {
            case FLY -> flyIn(gateX, gateY, base, u, loaded >= BoaOdds.MIN_BULLETS);
            case SEAT -> seated(seatX, seatY, base, lt * pace, bonus, loaded);
            case FULL -> fullChamber(x, ccy, size, theta, lt * pace);
            default -> {
            }
        }
        if (step == LoadStep.FULL) {
            fullChamberTitle(lt * pace);
        } else if (step == LoadStep.END && loaded >= BoaOdds.CHAMBERS) {
            fullChamberTitle(BoaDirector.LOAD_FULL + lt * pace);
        }

        // The count, under the cylinder: how many shots this run gets.
        float since = step == LoadStep.SEAT ? lt * pace : 9.0F;
        float pop = 1.0F + 0.4F * (1.0F - clamp01(since / (bonus ? 0.30F : 0.22F)));
        count(loaded, size, ccy, pop, 1.0F);

        leaves(clamp01(t / 0.7F), chamberAgitation());
    }

    /**
     * The cylinder, with a round seated in the chambers of rounds {@code first} to {@code last}.
     *
     * <p>Only the metal is turned. The light on the rim and the chambers themselves are drawn
     * upright at wherever the turn has put them, so a chamber looks the same at the top of the
     * cylinder as at the bottom - the light has not moved just because the cylinder has.
     *
     * @param first the first round still in the cylinder: rounds already fired leave it empty
     * @param last  one past the last round; a round past the eighth is a reload, back in the first
     */
    private void drawCylinder(float x, float y, float size, float theta, int first, int last,
                              float alpha, boolean shadow) {
        int cw = art.width(BoaTex.CYLINDER);
        int ch = art.height(BoaTex.CYLINDER);
        if (shadow) {
            out.sprite(BoaTex.CYLINDER, cw, ch, x + size * 0.035F, y + size * 0.045F, size, size,
                    theta, argb(0.5F * alpha, 4, 8, 6));
        }
        int white = withAlpha(0xFFFFFFFF, alpha);
        out.sprite(BoaTex.CYLINDER, cw, ch, x, y, size, size, theta, white);
        out.sprite(BoaTex.CYLINDER_SHADE, cw, ch, x, y, size, size, 0.0F, white);
        // The flutes go round with the metal, over the light: a groove does not catch it.
        out.sprite(BoaTex.CYLINDER_FLUTES, cw, ch, x, y, size, size, theta, white);
        float rc = size * BoaArt.CHAMBER_RING;
        float hole = size * BoaArt.CHAMBER_SIZE;
        for (int k = 0; k < BoaOdds.CHAMBERS; k++) {
            float a = chamberAngle(k, theta);
            out.sprite(BoaTex.CHAMBER, 128, 128, x + (float) Math.cos(a) * rc,
                    y + (float) Math.sin(a) * rc, hole, hole, 0.0F, white);
        }
        float base = size * (52.0F / 256.0F);
        int end = Math.min(last, first + BoaOdds.CHAMBERS);
        for (int r = Math.max(0, first); r < end; r++) {
            float a = chamberAngle(r % BoaOdds.CHAMBERS, theta);
            BoaTex tex = r >= BoaOdds.MIN_BULLETS ? BoaTex.BASE_GOLD : BoaTex.BASE;
            out.sprite(tex, 64, 64, x + (float) Math.cos(a) * rc, y + (float) Math.sin(a) * rc,
                    base, base, 0.0F, white);
        }
    }

    /** A bullet thrown into the gate from the bottom right, tip first. Gold past the fifth. */
    private void flyIn(float gx, float gy, float base, float u, boolean gold) {
        float e = 1.0F - (1.0F - u) * (1.0F - u);
        float sx = W * 0.86F;
        float sy = H * 1.12F;
        float kx = W * 0.80F;
        float ky = gy - 0.28F * H;
        float bx = (1 - e) * (1 - e) * sx + 2 * (1 - e) * e * kx + e * e * gx;
        float by = (1 - e) * (1 - e) * sy + 2 * (1 - e) * e * ky + e * e * gy;
        float tx = 2 * (1 - e) * (kx - sx) + 2 * e * (gx - kx);
        float ty = 2 * (1 - e) * (ky - sy) + 2 * e * (gy - ky);
        float rot = (float) Math.atan2(ty, tx) + (float) Math.PI * 0.5F;
        float h = base * 2.3F;
        float w = h * 48.0F / 128.0F;
        float push = clamp01((u - 0.7F) / 0.3F);
        out.sprite(gold ? BoaTex.BULLET_GOLD : BoaTex.BULLET, 48, 128, bx, by, w,
                h * (1.0F - 0.7F * push), rot, withAlpha(0xFFFFFFFF, 1.0F - push * 0.8F));
        if (gold) {
            float glow = base * 2.6F * (1.0F - push * 0.5F);
            out.sprite(BoaTex.GLOW, 256, 256, bx, by, glow, glow, t * 0.5F,
                    withAlpha(0xFFFFD35A, 0.45F * (1.0F - push)));
        }
    }

    /**
     * A bullet just seated: the pop, a ring of light and a spray of sparks.
     *
     * <p>A gold round - anything past the fifth - throws a wider ring, twice as many sparks and a
     * "+1" off the gate. That is the whole of the bonus now: the chamber keeps its rhythm and says
     * what happened as it goes, instead of stopping to ask a question it already knows the answer to.
     */
    private void seated(float gx, float gy, float base, float since, boolean gold, int loaded) {
        float life = gold ? 0.42F : 0.28F;
        float e = clamp01(since / life);
        if (e >= 1.0F) {
            return;
        }
        int tint = gold ? 0xFFFFD35A : 0xFFFFE9B0;
        float ring = base * ((gold ? 0.7F : 0.6F) + (gold ? 2.6F : 1.4F) * easeOut(e));
        out.sprite(BoaTex.RING, 256, 256, gx, gy, ring, ring, 0.0F, withAlpha(tint, 1.0F - e));
        int sparks = gold ? 10 : 5;
        for (int i = 0; i < sparks; i++) {
            float a = (float) (i * Math.PI * 2 / sparks + loaded);
            float r = base * (0.45F + (gold ? 2.1F : 1.3F) * easeOut(e));
            float s = base * (gold ? 0.44F : 0.34F) * (1.0F - e);
            out.sprite(BoaTex.SPARK, 32, 32, gx + (float) Math.cos(a) * r,
                    gy + (float) Math.sin(a) * r, s, s, a, withAlpha(tint, 1.0F - e));
        }
        if (gold) {
            float glow = base * 3.0F * (1.0F - e);
            out.sprite(BoaTex.GLOW, 256, 256, gx, gy, glow, glow, t * 0.4F,
                    withAlpha(0xFFFFD35A, 0.5F * (1.0F - e)));
            label("+1", gx + base * 1.35F, gy - 0.05F * H - 0.09F * H * easeOut(e), 0.075F * H,
                    withAlpha(GOLD, 1.0F - e * e), true);
        }
    }

    /** Eight of eight: a glint runs round the chamber and the halo opens out. */
    private void fullChamber(float x, float y, float size, float theta, float lt) {
        float rc = size * BoaArt.CHAMBER_RING;
        float base = size * (52.0F / 256.0F);
        for (int k = 0; k < BoaOdds.CHAMBERS; k++) {
            float f = clamp01(1.0F - Math.abs(lt - 0.07F * k - 0.06F) / 0.09F);
            if (f <= 0.0F) {
                continue;
            }
            float a = chamberAngle(k, theta);
            float s = base * 1.5F * f;
            out.sprite(BoaTex.SPARK, 32, 32, x + (float) Math.cos(a) * rc,
                    y + (float) Math.sin(a) * rc, s, s, 0.0F, withAlpha(0xFFFFFFFF, f));
        }
    }

    /** How long "FULL CHAMBER!" takes to come up, and to go again. */
    private static final float FULL_TITLE_IN = 0.25F;
    private static final float FULL_TITLE_OUT = 0.5F;

    /**
     * "FULL CHAMBER!", faded up as the eighth round goes home and faded away again through the beat
     * after it and into the spin, rather than cut off when the loading moves on (asked for 2026-09-15).
     *
     * @param since seconds since the chamber filled, at the loading's pace
     */
    private void fullChamberTitle(float since) {
        float end = BoaDirector.LOAD_FULL + BoaDirector.LOAD_END + 0.15F;
        float alpha = easeInOut(clamp01(since / FULL_TITLE_IN))
                * (1.0F - easeInOut(clamp01((since - (end - FULL_TITLE_OUT)) / FULL_TITLE_OUT)));
        if (alpha <= 0.01F) {
            return;
        }
        float e = easeOut(clamp01(since / 0.3F));
        float px = 0.085F * H * (1.0F + 0.35F * (1.0F - e));
        label("FULL CHAMBER!", cx, 0.09F * H - px * 0.5F, px, withAlpha(GOLD, alpha), true);
    }

    // ================================================================== spin

    private float spinTotal(int rolled) {
        int turn = (int) Math.floorMod(-45 * rolled, 360);
        return 720.0F + turn;
    }

    /**
     * The loaded cylinder spun, locked, and faded away.
     *
     * <p>It swells a little as it goes, so it reads as dissolving rather than as being switched off,
     * and the same count fades up in the corner as the ammunition counter while it does - the number
     * the rest of the run is going to be spent against never leaves the screen.
     */
    private void spin() {
        BoaRun run = d.run();
        float pace = d.chamberPace();
        float pt = d.phaseTime() * pace;
        float spin = BoaDirector.SPIN_TIME;
        float fade = BoaDirector.FADE_TIME;
        float su = clamp01(pt / spin);
        float total = spinTotal(run.rolled());
        float turned = total * (1.0F - (1.0F - su) * (1.0F - su) * (1.0F - su));
        float theta = (float) Math.toRadians(-45.0 * run.rolled() - turned);
        float k = easeInOut(clamp01((pt - spin) / fade));
        float size = chamberSize() * (1.0F + 0.16F * k);
        float x = chamberX() + shakeX;
        float y = chamberY() + shakeY;
        float punch = su >= 1.0F ? 1.0F + 0.07F * (1.0F - clamp01((pt - spin) / 0.12F)) : 1.0F;
        float alpha = 1.0F - k;

        leaves(1.0F, chamberAgitation());

        if (su < 0.85F) {
            // Motion blur: the turning metal and its chambers smeared back along the turn.
            float speed = (1.0F - su) * (1.0F - su);
            float rc = size * BoaArt.CHAMBER_RING;
            float hole = size * BoaArt.CHAMBER_SIZE;
            for (int g = 3; g >= 1; g--) {
                float ghost = theta + g * 0.16F * speed;
                int tint = withAlpha(0xFFFFFFFF, 0.16F * speed / g);
                out.sprite(BoaTex.CYLINDER, 256, 256, x, y, size, size, ghost, tint);
                out.sprite(BoaTex.CYLINDER_FLUTES, 256, 256, x, y, size, size, ghost, tint);
                for (int c = 0; c < BoaOdds.CHAMBERS; c++) {
                    float a = chamberAngle(c, ghost);
                    out.sprite(BoaTex.CHAMBER, 128, 128, x + (float) Math.cos(a) * rc,
                            y + (float) Math.sin(a) * rc, hole, hole, 0.0F, tint);
                }
            }
        }
        drawCylinder(x, y, size * punch, theta, 0, run.rolled(), alpha, true);
        if (su >= 1.0F) {
            // The lock: a ring off the cylinder the instant it stops.
            float since = pt - spin;
            float e = clamp01(since / 0.35F);
            float ring = size * (1.0F + 0.9F * easeOut(e));
            out.sprite(BoaTex.RING, 256, 256, x, y, ring, ring, 0.0F, withAlpha(0xFFFFE9B0, 0.8F * (1.0F - e)));
        }
        count(run.rolled(), chamberSize(), chamberY(), 1.0F, alpha);
        ammo(k);
        if (run.rolled() >= BoaOdds.CHAMBERS) {
            // The last of the fade out of "FULL CHAMBER!".
            fullChamberTitle(BoaDirector.LOAD_FULL + BoaDirector.LOAD_END + pt);
        }
    }

    // ================================================================= leaves

    /** Leaves in the bunch, drawn once each side, like the totem's. */
    private static final int LEAVES = 11;

    /** Flat depths a leaf is tinted to: three planes of undergrowth, not a gradient. */
    private static final float[] LEAF_DEPTHS = {0.48F, 0.72F, 1.0F};

    /** How much of a leaf's length stays behind its edge, shadow included, so the stem grows out of it. */
    private static final float LEAF_TUCK = 0.06F;

    /**
     * The totem's jungle, framing the chamber, the rifle and the reveal.
     *
     * <p>The same leaves drawn by the same generator, in the same arrangement: one bunch crowding in
     * from the left and the same bunch mirrored on the right, half a cycle apart in the sway, each
     * with a hard drop shadow thrown the same way on both sides. It is the single most recognisable
     * thing about the totem, and it is what makes the two reveals read as one mod.
     *
     * <p>Laid out once per run from the run's seed, since nothing here may remember anything between
     * frames. The sway runs at a fixed rate and only its reach grows with the agitation, so a change
     * in agitation can never make a leaf jump - see the totem's overlay for why a changing rate would.
     *
     * @param amount    0 to 1, how far in the leaves have swung
     * @param agitation how restless they are
     */
    private void leaves(float amount, float agitation) {
        amount *= solo;
        if (amount <= 0.01F) {
            return;
        }
        int seed = d.runSeed();
        for (int i = 0; i < LEAVES; i++) {
            int k = i * 16;
            float delay = hash(seed, k + 1) * 0.45F;
            float entry = clamp01((amount - delay) / Math.max(0.05F, 1.0F - delay));
            if (entry <= 0.002F) {
                continue;
            }
            entry = easeOut(entry);
            int variant = (int) (hash(seed, k + 2) * BoaTex.LEAF_VARIANTS);
            float anchor = -0.06F + (i + 0.5F) / LEAVES * 1.12F + (hash(seed, k + 3) - 0.5F) * 0.08F;
            float length = 0.24F + hash(seed, k + 4) * 0.24F;
            // How far in they are allowed to reach, pulled back on a narrow frame, where the same
            // bunch would otherwise meet in the middle.
            float reachIn = clamp01(W / (1.5F * H));
            float intrusion = (0.04F + hash(seed, k + 5) * 0.14F) * Math.max(0.45F, reachIn);
            float tilt = (0.5F - anchor) * -1.25F + (hash(seed, k + 6) - 0.5F) * 0.35F;
            float reach = (0.035F + hash(seed, k + 7) * 0.055F) * (1.0F + agitation * 1.6F);
            float hz = 0.22F + hash(seed, k + 8) * 0.30F;
            float phase = hash(seed, k + 9) * 6.2832F + 6.2832F * hz * t;
            float bright = LEAF_DEPTHS[Math.min(2, (int) (hash(seed, k + 10) * 3))];
            float alpha = (0.86F + hash(seed, k + 11) * 0.14F) * amount;
            for (int side = 0; side < 2; side++) {
                boolean mirrored = side == 1;
                BoaTex tex = BoaTex.leaf(variant, mirrored);
                int tw = art.width(tex);
                int th = art.height(tex);
                // Long enough to reach its line from behind the edge, and never moved in past it: a
                // short leaf on a wide screen used to have its stem inside the picture, hanging on
                // nothing. See the totem's overlay, which does the same.
                float len = Math.max(length * H, intrusion * W / (1.0F - LEAF_TUCK));
                float scale = len / tw;
                float x = Math.min(lerp(-len - 8.0F, intrusion * W - len, entry), -LEAF_TUCK * len);
                float angle = tilt + reach * (float) Math.sin(phase + (mirrored ? Math.PI : 0.0));
                float pivotX = mirrored ? W - x : x;
                float pivotY = anchor * H;
                float shadeBy = bright * (mirrored ? 0.88F : 1.0F);
                float drop = len * 0.045F;
                leafQuad(tex, tw, th, pivotX + drop, pivotY + drop, angle, scale, mirrored,
                        argb(0.62F * amount, 4, 10, 5));
                leafQuad(tex, tw, th, pivotX, pivotY, angle, scale, mirrored,
                        withAlpha(shade(0xFFFFFFFF, shadeBy), alpha));
            }
        }
    }

    /**
     * One leaf pivoting on its stem. A mirrored leaf is the flipped artwork drawn leftward from the
     * pivot and turned the other way, so the transform stays a rotation and a positive scale.
     */
    private void leafQuad(BoaTex tex, int tw, int th, float px, float py, float angle, float scale,
                          boolean mirrored, int argb) {
        float a = mirrored ? -angle : angle;
        float cos = (float) Math.cos(a) * scale;
        float sin = (float) Math.sin(a) * scale;
        float x0 = mirrored ? -tw : 0.0F;
        float y0 = -th * 0.5F;
        out.quad(tex, 0, 0, tw, th, cos, sin, -sin, cos,
                px + cos * x0 - sin * y0, py + sin * x0 + cos * y0, argb);
    }

    /**
     * How restless the leaves are while the chamber fills: a step up for every round in it, a stir
     * through every tease that climbs until the bullet goes in or falls, and a gust on a full chamber.
     * Every piece of it starts and ends at zero, so the reach never jumps.
     */
    private float chamberAgitation() {
        float pace = d.chamberPace();
        if (d.phase() == Phase.SPIN) {
            float su = clamp01(d.phaseTime() * pace / BoaDirector.SPIN_TIME);
            return 0.15F + 0.55F * d.run().rolled() / (float) BoaOdds.CHAMBERS
                    + 0.4F * (float) Math.sin(Math.PI * su);
        }
        float a = 0.15F + 0.55F * d.loaded() / (float) BoaOdds.CHAMBERS;
        if (d.phase() != Phase.LOAD) {
            return a;
        }
        float lt = d.loadTime() * pace;
        float u = clamp01(d.loadTime() / Math.max(0.001F, d.loadLength()));
        return a + switch (d.loadStep()) {
            case SEAT -> d.loaded() > BoaOdds.MIN_BULLETS
                    ? 0.45F * (1.0F - clamp01(lt / 0.45F)) : 0.0F;
            case FULL -> 0.6F * (float) Math.sin(Math.PI * u);
            default -> 0.0F;
        };
    }

    // ============================================================ ammo & hud

    private float hudSize() {
        return 0.17F * H;
    }

    private float hudX() {
        return W - 0.13F * H;
    }

    private float hudY() {
        return H - 0.14F * H;
    }

    /**
     * The cylinder in the corner: the rounds that are left, and nothing where the fired ones were.
     *
     * <p>A round leaves the chamber the instant the trigger is pulled, and the cylinder turns the
     * next one up to the top in the same moment - not when the round lands, which is what used to
     * make it jump back a chamber at the shot and snap forward again at the splash.
     */
    private void ammo(float alpha) {
        if (alpha <= 0.01F) {
            return;
        }
        BoaRun run = d.run();
        int fired = d.roundsFired();
        Event shot = last(Kind.SHOT);
        float since = shot == null ? 9.0F : t - shot.time();
        float turn = fired > 0 && since < 0.2F ? fired - 1 + easeOutBack(since / 0.2F) : fired;
        float theta = (float) Math.toRadians(-45.0 * turn);
        float size = hudSize();
        float x = hudX();
        float y = hudY();
        float rc = size * BoaArt.CHAMBER_RING;

        // The last round, glowing red at the top of the cylinder while it is aimed.
        if (d.lastShot() && d.phase() == Phase.AIM) {
            float beat = heartbeat();
            float a = chamberAngle(fired % BoaOdds.CHAMBERS, theta);
            float g = size * (0.55F + 0.25F * beat);
            out.sprite(BoaTex.GLOW, 256, 256, x + (float) Math.cos(a) * rc, y + (float) Math.sin(a) * rc,
                    g, g, 0.0F, withAlpha(0xFFFF4A2A, alpha * (0.35F + 0.5F * beat)));
        }
        drawCylinder(x, y, size, theta, fired, run.bullets(), alpha, true);
        if (shot != null && since < 0.16F) {
            // The flash as a round leaves: from the chamber it was in, which has just turned away.
            float a = chamberAngle((fired - 1 + BoaOdds.CHAMBERS) % BoaOdds.CHAMBERS, theta);
            float k = since / 0.16F;
            float s = size * 0.5F * (1.0F - k);
            out.sprite(BoaTex.SPARK, 32, 32, x + (float) Math.cos(a) * rc, y + (float) Math.sin(a) * rc,
                    s, s, k * 2.0F, withAlpha(0xFFFFF0C0, alpha * (1.0F - k)));
        }
        int left = run.bullets() - fired;
        int colour = left <= 1 ? 0xFFFF5A4A : 0xFFF2EEE2;
        label("x" + left, x - size * 0.95F, y - 0.035F * H, 0.075F * H, withAlpha(colour, alpha),
                true);
        for (Event e : d.events()) {
            float s = t - e.time();
            if (e.kind() == Kind.RELOAD && s >= 0 && s < 1.6F) {
                label("RELOAD +" + e.segment(), x - size * 0.4F, y - size * 0.75F - s * 0.05F * H,
                        0.05F * H, withAlpha(GOLD, alpha * (1.0F - s / 1.6F)), true);
            }
        }
    }

    /**
     * The five segments across the top: the tail first, the head last, the one in the sights framed.
     *
     * <p>The frame round the live one is drawn as four bars that <b>meet</b> rather than four that
     * overlap: the sides run between the top and the bottom instead of the full height. Drawn as
     * four full-length bars the corners are covered twice, and since the frame pulses on an alpha
     * every corner came out brighter than the edge it belonged to - a square with four bright
     * notches in it, flashing. The gap between the segments is wide enough to keep the frame off the
     * plate beside it for the same reason.
     */
    private void tracker(float alpha) {
        if (alpha <= 0.01F) {
            return;
        }
        int hits = d.run().hits();
        float s = 0.066F * H;
        float gap = 0.028F * H;
        float total = 5 * s + 4 * gap;
        float y = 0.052F * H;
        for (int i = 0; i < BoaPrize.SEGMENTS; i++) {
            float x = cx - total * 0.5F + s * 0.5F + i * (s + gap);
            boolean head = i == BoaPrize.SEGMENTS - 1;
            boolean down = i < hits;
            boolean current = i == hits && isShooting();
            float pad = Math.max(1.5F, s * 0.07F);
            out.fill(x - s * 0.5F - pad, y - s * 0.5F - pad, x + s * 0.5F + pad, y + s * 0.5F + pad,
                    withAlpha(INK, alpha));
            BoaTex tex = head ? BoaTex.HEAD : BoaTex.BODY;
            int tint = down ? 0xFF3A3A3A : 0xFFFFFFFF;
            out.region(tex, 8, 8, 8, 8, x, y, s, s, 0.0F, withAlpha(tint, alpha));
            if (head) {
                out.region(tex, 40, 8, 8, 8, x, y, s, s, 0.0F, withAlpha(tint, alpha));
            }
            if (down) {
                out.sprite(BoaTex.CROSS, 32, 32, x, y, s * 0.9F, s * 0.9F, 0.0F,
                        withAlpha(0xFFFFFFFF, alpha));
            }
            if (current) {
                float pulse = 0.6F + 0.4F * (float) Math.sin(t * (head ? 11.0 : 7.0));
                int frame = withAlpha(head ? 0xFFFF5A3A : GOLD, alpha * pulse);
                float th = Math.max(1.5F, s * 0.09F);
                float e = s * 0.5F + pad + th;
                out.fill(x - e, y - e, x + e, y - e + th, frame);
                out.fill(x - e, y + e - th, x + e, y + e, frame);
                out.fill(x - e, y - e + th, x - e + th, y + e - th, frame);
                out.fill(x + e - th, y - e + th, x + e, y + e - th, frame);
            }
            if (head && !down) {
                float tw = 0.5F + 0.5F * (float) Math.sin(t * 4.0);
                float ss = s * 0.45F * (0.6F + 0.4F * tw);
                out.sprite(BoaTex.SPARK, 32, 32, x + s * 0.45F, y - s * 0.45F, ss, ss, t,
                        withAlpha(GOLD, alpha * tw));
            }
        }
    }

    /** True while a segment is in the sights, which is when the strip frames one. */
    private boolean isShooting() {
        Phase phase = d.phase() == Phase.RELEASING ? d.releasedFrom() : d.phase();
        return phase == Phase.AIM || phase == Phase.FIRE || phase == Phase.SCOPE;
    }

    // ================================================================= rifle

    /** The camera's lens during the raise, as a fraction of the screen height: a wide eye. */
    private static final float RIFLE_FOCAL = 0.8F;

    /**
     * The rifle comes up, and the camera goes into the scope.
     *
     * <p>First person, from behind the shoulder: the rifle rises into the frame from below, canted a
     * little and pointing out over the bayou, with your left hand under the forend and your right on
     * the grip. The bolt is worked. Then the camera travels up the rifle to the eyepiece while the
     * rifle straightens to meet it - so the whole view turns, the barrel swinging in behind the scope
     * and the eyepiece opening into a circle - until the glass fills the lens, goes dark, and the
     * scope opens on the snake.
     */
    private void rifle() {
        float pace = d.loadPace();
        float pt = d.phaseTime() * pace;
        float rise = BoaDirector.RISE_TIME;
        float hold = BoaDirector.HOLD_TIME;
        float zoom = BoaDirector.ZOOM_TIME;
        float e = easeOut(clamp01(pt / rise));
        float z = clamp01((pt - rise - hold) / zoom);
        float s = easeInOut(z);
        float breathe = (float) Math.sin(t * 1.9);

        BoaRifle.Pose p = pose;
        p.focal = RIFLE_FOCAL * H;
        // The rifle: up from below and settling, canted, then squared up to the eye.
        p.moveX = 0.0F;
        p.moveY = -3.2F * (1.0F - e) + 0.015F * breathe * (1.0F - s);
        p.moveZ = 0.0F;
        p.pitch = -24.0F * (1.0F - e) + 0.35F * breathe * (1.0F - s);
        p.roll = -14.0F * (1.0F - e) + lerp(-5.0F, 0.0F, s);
        p.yaw = lerp(2.5F, 0.0F, s);
        // The bolt: up and back, forward and down, in time with the two clacks.
        p.boltLift = 62.0F * (ramp(pt, 0.56F, 0.62F) - ramp(pt, 0.80F, 0.86F));
        p.boltBack = 0.42F * (ramp(pt, 0.62F, 0.68F) - ramp(pt, 0.74F, 0.80F));
        // The camera: from above and behind the shoulder, up the rifle to the glass. It ends exactly
        // far enough back for the glass to fill the lens the scope is about to open.
        float end = BoaRifle.EYEPIECE_Z - p.focal * BoaRifle.GLASS_R / lensRadius();
        // Standing off to the left of the rifle, less so on a narrow screen so the eyepiece stays in.
        float aside = 1.6F * Math.max(0.7F, Math.min(1.0F, (W / H) / 1.78F));
        p.camX = lerp(-aside, 0.0F, s);
        p.camY = lerp(0.95F, BoaRifle.SCOPE_Y, s);
        p.camZ = lerp(-3.3F, end, s);
        p.camYaw = 0.0F;
        p.camPitch = lerp(-4.0F, 0.0F, s);
        p.camRoll = 0.0F;
        p.centreX = cx + shakeX;
        p.centreY = lerp(cy, lensCentreY(), s) + shakeY;
        p.ink = Math.max(1.1F, 0.0042F * H * (1.0F + 0.8F * s));
        p.glassDark = clamp01((z - 0.55F) / 0.45F);

        // The bayou, seen with the naked eye, coming up behind the rifle, and the undergrowth round
        // it parting as the rifle goes to the eye. Both behind the rifle: it is in your hands.
        float horizon = p.centreY + p.focal * (float) Math.tan(Math.toRadians(p.camPitch));
        wideBayou(horizon, easeOut(clamp01(pt / 0.5F)));
        leaves(1.0F - easeInOut(clamp01(z * 1.6F)), 0.15F + 0.55F * d.run().rolled() / 8.0F);

        rifle.draw(out, p);

        float dark = clamp01((z - 0.8F) / 0.2F);
        if (dark > 0.0F) {
            out.fill(0, 0, W, H, withAlpha(BLACK, dark));
        }
        // The counter steps aside while the rifle is up - the stock is where it sits - and comes
        // back as the scope opens.
        ammo(1.0F - easeInOut(clamp01(pt / 0.35F)));
    }

    /**
     * The bayou with the naked eye, behind the rifle: the same place the scope is about to find,
     * the snake a dark line out on the water to the right of where the barrel points.
     */
    private void wideBayou(float horizon, float alpha) {
        if (alpha <= 0.01F) {
            return;
        }
        float before = out.alpha();
        out.alpha(before * alpha);
        float skyW = Math.max(W, H * 1.9F) * 1.15F;
        float skyH = skyW * 400.0F / 1024.0F;
        float skyX = cx;
        out.fill(0, 0, W, horizon - skyH + 2, bd.top);
        out.sprite(bd.sky, 1024, 400, skyX, horizon - skyH * 0.5F, skyW, skyH, 0.0F, 0xFFFFFFFF);
        out.fill(0, horizon, W, H, bd.waterDeep);
        out.fill(0, horizon, W, horizon + 0.008F * H, bd.waterFar);
        out.fill(0, horizon + 0.008F * H, W, horizon + 0.02F * H, lerpColor(bd.waterFar, bd.waterDeep, 0.5F));

        // Light on the water: rows bunching toward the horizon, lit under the sun or the moon.
        float glintX = skyX - skyW * 0.5F + bd.glintAt * skyW;
        for (int row = 0; row < 36; row++) {
            float k = (row + 0.5F) / 36.0F;
            float y = horizon + 0.02F * H + (H - horizon) * k * k;
            if (y > H) {
                break;
            }
            float thick = Math.max(1.0F, H * (0.0015F + 0.0045F * k));
            for (int c = 0; c < 10; c++) {
                float h1 = hash(row * 131 + 7, c);
                if (h1 > 0.55F) {
                    continue;
                }
                float x = ((c + h1) / 10.0F) * W * 1.2F - 0.1F * W
                        + (float) Math.sin(t * 0.7 + row) * H * 0.004F;
                float len = (0.02F + 0.05F * hash(row, c + 50)) * W * (0.3F + 0.9F * k);
                boolean lit = Math.abs(x + len * 0.5F - glintX) < 0.05F * W * (0.4F + k);
                out.fill(x, y, x + len, y + thick, withAlpha(lit ? bd.glint : bd.waterLight,
                        lit ? 0.8F : 0.22F + 0.35F * k));
            }
        }

        // The snake, far off, swimming: five dark humps and the wake round them.
        float[] aim = rifle.project(pose, 0.0F, BoaRifle.SCOPE_Y, 400.0F);
        float sx0 = (aim != null ? aim[0] : cx) + 0.07F * H;
        float sy0 = horizon + 0.045F * H;
        float seg = 0.017F * H;
        for (int i = 0; i < BoaPrize.SEGMENTS; i++) {
            float x = sx0 + i * seg * 1.25F + (float) Math.sin(t * 1.8 + i) * seg * 0.1F;
            float y = sy0 + (float) Math.sin(t * 3.0 - i * 0.9) * seg * 0.12F;
            out.sprite(BoaTex.RIPPLE, 128, 128, x, y + seg * 0.35F, seg * 1.2F, seg * 0.42F, 0.0F,
                    withAlpha(0xFFFFFFFF, 0.6F));
            out.fill(x - seg * 0.5F, y - seg * (i == HEAD ? 0.75F : 0.5F), x + seg * 0.5F, y + seg * 0.35F,
                    lerpColor(bd.cool, INK, 0.55F));
        }

        if (bd.haze != 0) {
            // The air lying on the water at the treeline: fog in the mist, and the light itself
            // hanging in it at the golden hour.
            out.fill(0, horizon - 0.03F * H, W, horizon + 0.05F * H, bd.haze);
        }
        if (bd == BoaBackdrop.MOONLIT) {
            // Fireflies over the near water.
            for (int i = 0; i < 12; i++) {
                float blink = firefly(i);
                if (blink <= 0.02F) {
                    continue;
                }
                float fx = hash(i, 71) * W;
                float fy = horizon + (0.05F + 0.35F * hash(i, 72)) * (H - horizon)
                        + (float) Math.sin(t * 0.9 + i) * 0.01F * H;
                float g = 0.03F * H;
                out.sprite(BoaTex.GLOW, 256, 256, fx, fy, g, g, 0.0F, withAlpha(0xFFD2FF6A, 0.7F * blink));
                out.sprite(BoaTex.DISC, 64, 64, fx, fy, g * 0.12F, g * 0.12F, 0.0F,
                        withAlpha(0xFFF6FFD2, blink));
            }
        }
        out.alpha(before);
    }

    /** How lit firefly {@code i} is right now: slow blinks, each at its own rate. */
    private float firefly(int i) {
        float rate = 0.8F + 0.9F * hash(i, 73);
        float v = (float) Math.sin(t * rate * 2.4F + hash(i, 74) * 6.28F);
        return v <= 0.0F ? 0.0F : v * v * v;
    }

    // ================================================================= scope

    private float lensRadius() {
        return 0.425F * H;
    }

    private float lensCentreY() {
        return 0.535F * H;
    }

    /**
     * The view down the scope: water, sky, the snake and everything happening to it, under the
     * mask and the reticle, with the counters round the outside.
     *
     * @param hudAlpha how much of the counters to show
     */
    private void scope(float hudAlpha) {
        camera(lensRadius());
        Phase phase = d.phase() == Phase.RELEASING ? d.releasedFrom() : d.phase();
        if (phase == Phase.SCOPE && d.phase() == Phase.SCOPE) {
            float iris = clamp01(d.phaseTime() * d.loadPace() / BoaDirector.IRIS_TIME);
            lensR = lensRadius() * easeOut(iris);
            hudAlpha *= iris;
        }
        bayou();
        placeSnake();
        effectsBehind();
        snake();
        effectsInFront();
        effects();
        fireflies();
        tracerAndBullet();
        reeds();
        lensSnow();
        if (d.headOpened() && (phase == Phase.EXPLODE || phase == Phase.HOLD)) {
            // Up out of the water where the head was, the way a Lily Pad comes out of the fourth segment.
            poppedItem(true);
        } else if (phase == Phase.HOLD && d.shown().inHead()) {
            floatingItem();
        } else if (phase == Phase.OPEN || phase == Phase.HOLD) {
            poppedItem(false);
        } else {
            tossedItem();
        }
        lensDressing(phase, 1.0F);
        tracker(hudAlpha);
        ammo(hudAlpha);
        callouts(phase);
        if (phase == Phase.FAIL) {
            float into = d.phase() == Phase.FAIL ? d.phaseTime() * d.endPace() : BoaDirector.FAIL_TIME;
            float dark = clamp01((into - 2.0F) / 0.8F) * 0.6F;
            out.fill(0, 0, W, H, withAlpha(BLACK, dark));
        }
        if (phase == Phase.ESCAPE) {
            gotAway();
        }
    }

    /**
     * The snake breaking off, said plainly.
     *
     * <p>It goes under before the shooting is over, which on its own would read as the animation
     * losing its place. The line is there so it reads as what it is: the snake got away.
     */
    private void gotAway() {
        float into = d.phase() == Phase.ESCAPE
                ? d.phaseTime() * d.endPace() : BoaDirector.ESCAPE_TIME;
        float in = clamp01((into - BoaDirector.ESCAPE_DIVE_AT - 0.35F) / 0.3F);
        if (in <= 0.0F) {
            return;
        }
        float dark = clamp01((into - 0.7F) / 1.0F) * 0.55F;
        out.fill(0, 0, W, H, withAlpha(BLACK, dark));
        float drop = 0.02F * H * (1.0F - easeOut(in));
        label("IT GOT AWAY", cx, lensY - 0.0375F * H + drop, 0.075F * H,
                withAlpha(0xFFE8EFD8, in), true);
    }

    /** Where the scope is pointing, how tight it is, and how it is swaying. */
    private void camera(float radius) {
        BoaRun run = d.run();
        Phase phase = d.phase() == Phase.RELEASING ? d.releasedFrom() : d.phase();
        int target = Math.min(HEAD, run.hits());
        int from = target;
        float blend = 1.0F;
        // How far through swinging from one segment onto the next the scope is, 0 to 1, or below
        // zero when it is not swinging anywhere.
        float swing = -1.0F;
        Event lastHit = last(Kind.EVAPORATE);
        Event empty = fork();
        BoaPrize shown = d.shown();
        if (shown.dropped() && !shown.inHead()) {
            // The item came out of the fourth segment, and the camera never leaves it.
            target = FOURTH;
            from = FOURTH;
        } else if (run.hits() == FOURTH + 1 && (empty == null || empty.near())
                && phase != Phase.EXPLODE) {
            // The fork. Held on where the fourth segment was until it says what was in it: a camera
            // that set off for the head the moment the segment went would be the answer, early. And
            // held there after it turns out empty with the chamber empty too - there is no shot at
            // the head coming, so swinging over to it would promise one.
            target = FOURTH;
            from = FOURTH;
        } else if (run.hits() == FOURTH + 1 && empty != null) {
            // Nothing in it. On to the head, the way it has moved on after every segment before this one.
            from = FOURTH;
            swing = clamp01((t - empty.time()) / SWING_TIME);
            blend = swingCurve(swing);
        } else if (lastHit != null && lastHit.segment() == target - 1) {
            swing = clamp01((t - lastHit.time()) / SWING_TIME);
            blend = swingCurve(swing);
            from = lastHit.segment();
        }
        // The scope follows where the snake is swimming - not the lunge out of a miss, and not the
        // bob, which it would otherwise hold still in the lens while the water moved instead.
        steady = true;
        level = true;
        segment(from, st);
        float fx = px;
        float fy = py;
        float fz = pz;
        segment(target, st);
        steady = false;
        level = false;
        camX = lerp(fx, px, blend);
        camY = lerp(fy, py, blend);
        camZ = lerp(fz, pz, blend);
        boolean swinging = swing > 0.0F && swing < 1.0F;
        if (swinging) {
            // A rifle swung by hand does not slide along a rail: it rides up a little over the way and
            // settles down onto the next mark, further the further it has to go.
            float reach = (float) Math.hypot(px - fx, pz - fz);
            camY += SWING_LIFT * reach * (float) Math.sin(Math.PI * swing);
        }
        Event burst = last(Kind.EXPLODE);
        if (burst == null) {
            // A head that opened rather than burst holds the scope the same way, on where it was hit.
            burst = headHit();
        }
        if (target == HEAD && burst != null
                && (phase == Phase.EXPLODE || ((phase == Phase.REVEAL || phase == Phase.HOLD) && shown.inHead()))) {
            // The head is gone, and the scope stays where it went. It used to carry on following
            // where the head would have swum to since - a snake that is no longer there - so the
            // burst, and the drop coming up inside it, slid away to the left of the crosshair and
            // the drop rose to the middle from off to one side. Held on the burst, the drop comes
            // up in the middle of the screen and stays there.
            steady = true;
            level = true;
            segmentAt(burst.time(), HEAD);
            steady = false;
            level = false;
            camX = px;
            camY = py;
            camZ = pz;
        }
        // The framing changes on the swing's own ease without its overshoot: a zoom that went past
        // and came back would be the lens hunting, not the hand.
        float zoom = lerp(ZOOM[from], ZOOM[target], swing < 0.0F ? blend : smoother(swing));
        if (swinging) {
            // And the eye comes back off the glass a touch while the rifle moves.
            zoom *= 1.0F - SWING_BREATHE * (float) Math.sin(Math.PI * swing);
        }

        zoom *= 1.0F + aimPush(phase, target);
        if (run.hits() > FOURTH && from == FOURTH) {
            // The held beat over the fourth segment: the scope leans in on the steam, stays in on
            // whatever comes out of it, and lets go again as it swings over to the head.
            float lean;
            if (phase == Phase.IMPACT || (empty != null && !heldOver(empty))) {
                // No beat over the steam, so nothing to lean into: an empty fourth says so as it boils
                // away (2026-09-18). With the last round spent on it the run went straight from the
                // impact to running dry, and the lean came on whole on that one frame - a 16% zoom
                // snap (the user, 2026-09-19: "snapping weirdly if you shoot the 4th segment with your
                // last bullet and dont get anything").
                lean = 0.0F;
            } else if (target == HEAD) {
                // Off the swing's own ease rather than its overshoot: the lean going past nothing and
                // coming back was a wobble in the zoom on top of the one in the pan.
                lean = 1.0F - smoother(swing);
            } else if (phase == Phase.OPEN && empty == null && !shown.dropped()) {
                lean = clamp01(d.phaseTime() * d.endPace() / BoaDirector.GLINT_AT);
            } else {
                lean = 1.0F;
            }
            zoom *= 1.0F + 0.16F * easeInOut(lean);
        }
        if (phase == Phase.SCOPE) {
            float pace = d.loadPace();
            float search = clamp01((d.phaseTime() * pace - BoaDirector.IRIS_TIME)
                    / BoaDirector.SEARCH_TIME);
            float away = 1.0F - easeInOut(search);
            camX -= 2.4F * away;
            camZ += 0.6F * away;
            zoom *= lerp(0.84F, 1.0F, easeInOut(search));
        }
        unit = UNIT * H * zoom;

        // The same sway for every shot, hit or miss: it settles as the hold goes on, and settles
        // further - a breath held - on the last round. How hard it sways never jumps from one beat to
        // the next; see sway().
        float amp = sway(phase, swing) * radius;
        aimX = amp * ((float) Math.sin(t * 1.7) + 0.5F * (float) Math.sin(t * 3.3 + 1.3));
        aimY = amp * 0.8F * ((float) Math.cos(t * 1.3) + 0.5F * (float) Math.sin(t * 2.9 + 0.4));

        // The hands, on the two segments that are worth something.
        float nerve = nerves(phase) * radius;
        if (nerve > 0.0F) {
            aimX += nerve * tremble(11);
            aimY += nerve * 0.85F * tremble(23);
        }

        float recoilX = 0.0F;
        float recoilY = 0.0F;
        Event shot = last(Kind.SHOT);
        if (shot != null) {
            // Up hard in a couple of frames, then settling back through the shot with one overshoot
            // under it, the way a stock does against a shoulder.
            float since = (t - shot.time()) * d.shotPace();
            float rise = 0.022F;
            float kick = since < rise ? easeOut(since / rise)
                    : (float) (Math.exp(-(since - rise) * 6.5) * Math.cos((since - rise) * 19.0));
            float size = shot.near() ? 0.125F : 0.095F;
            recoilY = -size * H * kick;
            recoilX = 0.022F * H * kick * (hash(shot.seed(), 3) - 0.5F) * 2.0F;
        }
        lensX = cx + recoilX + shakeX;
        lensY = lensCentreY() + recoilY + shakeY;
        lensR = radius;
    }

    // ------------------------------------------------------ moving the scope

    /**
     * How long the scope takes to swing onto the next segment - the head included.
     *
     * <p>The swing onto the head had a length and an overshoot of its own from 2026-09-17 ("snap a
     * little harder with more impact"), and a jolt and a thump where it landed. It read as the scope
     * shaking on its way from the fourth segment to the fifth, and on 2026-09-18 the user asked for it
     * to move on the way it does after any other segment. Only when the fourth segment gives up a Lily
     * Pad or a Bobbin' Scriptures does the scope stay where it is.
     */
    private static final float SWING_TIME = 0.5F;

    /**
     * How far past the next segment the swing carries before it settles back onto it, as the strength
     * of the overshoot term in {@link #swingCurve}: about four percent of the way.
     */
    private static final float SWING_OVERSHOOT = 5.0F;

    /** How high the scope rides over the way across, per model unit it travels. */
    private static final float SWING_LIFT = 0.06F;

    /** How far the view widens in the middle of a swing. */
    private static final float SWING_BREATHE = 0.035F;

    /**
     * The swing from one segment onto the next, 0 to 1 over its time: off the mark with no jolt,
     * quickest in the middle, a little past the next one and back onto it, arriving still.
     *
     * <p>Rebuilt 2026-09-17 (the user: "smoother and more realistic, while not taking more time"). It
     * was a plain ease in and out, which is a slide on a rail, and it arrived at the next segment at
     * the exact moment the aim began - where the aim's sway came in all at once, so the crosshair
     * jumped onto the segment as it got there. Same half second; the jump is gone, see {@link #sway}.
     */
    private static float swingCurve(float u) {
        return swingCurve(u, SWING_OVERSHOOT);
    }

    private static float swingCurve(float u, float overshoot) {
        u = clamp01(u);
        float back = 1.0F - u;
        return smoother(u) + overshoot * u * u * u * back * back;
    }

    /** The sway of the hand, as a fraction of the lens, by what the run is doing. */
    private static final float SCOPE_SWAY = 0.05F;
    private static final float AIM_SWAY = 0.045F;
    private static final float FIRE_SWAY = 0.018F;
    private static final float OPEN_SWAY = 0.03F;
    private static final float STILL_SWAY = 0.008F;

    /** How long a change in the sway takes to come in at the start of a beat, in seconds. */
    private static final float SWAY_BLEND = 0.35F;

    /**
     * How hard the scope is swaying.
     *
     * <p>Every beat has its own - loose on the way in, settling through the aim, steady on the burst -
     * and each used to start the instant its beat did. The sway is an amplitude times a slow wobble, so
     * a new amplitude moved the crosshair the moment it arrived: ten pixels when the aim came in after
     * a hit, seven when a Lily Pad's reveal took over from the steam. Now each beat starts from where
     * the last one finished and eases into its own over a third of a second.
     */
    private float sway(Phase phase, float swing) {
        float own = beatSway(phase, swing);
        if (d.phase() == Phase.RELEASING) {
            return own;
        }
        float into = clamp01(d.phaseTime() * paceOf(phase) / SWAY_BLEND);
        if (into >= 1.0F) {
            return own;
        }
        return lerp(entrySway(phase, swing), own, smoother(into));
    }

    /** The pace the part of the run a beat belongs to is played at. */
    private float paceOf(Phase phase) {
        return switch (phase) {
            case LOAD, SPIN -> d.chamberPace();
            case RAISE, SCOPE -> d.loadPace();
            case AIM, FIRE, IMPACT -> d.shotPace();
            default -> d.endPace();
        };
    }

    private float beatSway(Phase phase, float swing) {
        return switch (phase) {
            case SCOPE -> SCOPE_SWAY;
            case AIM -> lerp(AIM_SWAY, d.lastShot() ? 0.0025F : 0.005F, easeInOut(d.aimProgress()));
            case FIRE -> FIRE_SWAY;
            case IMPACT -> {
                Event hit = last(Kind.HIT);
                Event miss = lastMiss();
                if (miss != null && (hit == null || miss.time() >= hit.time())) {
                    // After a miss the hand loosens through the splash, ready for the next aim.
                    yield lerp(FIRE_SWAY, AIM_SWAY, smoother(d.phaseProgress()));
                }
                // After a hit it loosens as it swings to the next segment, if it swings anywhere.
                yield swing >= 0.0F ? lerp(FIRE_SWAY, AIM_SWAY, smoother(swing)) : FIRE_SWAY;
            }
            case EXPLODE, REVEAL -> STILL_SWAY;
            // A drop floating beside the other scope: held as still as the burst it came out of.
            case HOLD -> d.shown().inHead() ? STILL_SWAY : OPEN_SWAY;
            default -> OPEN_SWAY;
        };
    }

    /** How hard the scope was swaying as the beat before this one ended. */
    private float entrySway(Phase phase, float swing) {
        return switch (phase) {
            case AIM -> {
                if (d.run().fired() == 0) {
                    yield SCOPE_SWAY;
                }
                Event landed = lastLanding();
                if (landed != null && isFork(landed) && heldOver(landed)) {
                    yield OPEN_SWAY;
                }
                // Off a miss or a swing, both of which finish at the aim's own; a swing still going at
                // a quick pace hands over from wherever it has got to.
                yield swing >= 0.0F && swing < 1.0F ? lerp(FIRE_SWAY, AIM_SWAY, smoother(swing)) : AIM_SWAY;
            }
            case FIRE -> d.lastShot() ? 0.0025F : 0.005F;
            case IMPACT, EXPLODE -> {
                // Where the flight's own ease had got to: a round on the tail is in the air for less
                // time than the ease takes, and the landing starts from wherever it was.
                Event shot = last(Kind.SHOT);
                Event landed = shot == null ? null : landing(shot);
                if (landed == null) {
                    yield FIRE_SWAY;
                }
                float flight = (landed.time() - shot.time()) * d.shotPace();
                yield lerp(shot.near() ? 0.0025F : 0.005F, FIRE_SWAY, smoother(flight / SWAY_BLEND));
            }
            case OPEN -> FIRE_SWAY;
            case REVEAL -> d.shown().inHead() ? STILL_SWAY : OPEN_SWAY;
            case FAIL, ESCAPE -> {
                Event landed = lastLanding();
                if (landed != null && isFork(landed)) {
                    // Off the held beat, or straight off the hit on the fourth with nothing to swing to.
                    yield heldOver(landed) ? OPEN_SWAY : FIRE_SWAY;
                }
                yield AIM_SWAY;
            }
            default -> beatSway(phase, swing);
        };
    }

    /**
     * True when the fourth segment read empty after a held beat over its steam, rather than as it boiled
     * away - which is how an empty one goes since 2026-09-18, the beat being kept for an item coming out.
     */
    private boolean heldOver(Event empty) {
        Event gone = evaporation(FOURTH);
        return gone != null && empty.time() > gone.time() + 1.0E-4F;
    }

    /**
     * Where the run moved on from the fourth segment to the head: it read empty, or - on a kill that
     * dropped something in the head as well - the Lily Pad or the Scriptures that came out of it was
     * thrown aside. The later of the two, or null.
     */
    private Event fork() {
        Event empty = last(Kind.EMPTY);
        Event toss = last(Kind.TOSS);
        if (toss == null) {
            return empty;
        }
        return empty == null || toss.time() >= empty.time() ? toss : empty;
    }

    private static boolean isFork(Event e) {
        return e.kind() == Kind.EMPTY || e.kind() == Kind.TOSS;
    }

    /** The last shot's landing, or the fourth segment coming up empty, whichever was later. */
    private Event lastLanding() {
        List<Event> events = d.events();
        for (int i = events.size() - 1; i >= 0; i--) {
            Kind kind = events.get(i).kind();
            if (kind == Kind.HIT || kind == Kind.MISS || kind == Kind.EMPTY || kind == Kind.TOSS
                    || kind == Kind.EXPLODE) {
                return events.get(i);
            }
        }
        return null;
    }

    /** How long the aim's push in takes to let go once the round is away. */
    private static final float PUSH_RELEASE = 0.22F;

    /**
     * How far the scope has pushed in on the aim: in through the hold - more at the head, and more
     * again with the last round - and let go over the recoil once the round is away, rather than on
     * the frame the trigger is pulled.
     */
    private float aimPush(Phase phase, int target) {
        if (phase == Phase.AIM) {
            return fullPush(target, d.lastShot()) * easeInOut(d.aimProgress());
        }
        if (phase != Phase.FIRE && phase != Phase.IMPACT && phase != Phase.EXPLODE) {
            return 0.0F;
        }
        Event shot = last(Kind.SHOT);
        if (shot == null) {
            return 0.0F;
        }
        float since = (t - shot.time()) * d.shotPace();
        return fullPush(Math.min(HEAD, shot.segment()), shot.near()) * (1.0F - smoother(since / PUSH_RELEASE));
    }

    private static float fullPush(int target, boolean lastShot) {
        return 0.07F + (target == HEAD ? 0.12F : 0.0F) + (lastShot ? 0.14F : 0.0F);
    }

    /** How long the nerves take to come into the hands on an aim, and to leave them after the round lands. */
    private static final float NERVES_IN = 0.3F;
    private static final float NERVES_OUT = 0.3F;

    /**
     * How badly the rifle is shaking, as a fraction of the lens: nothing for most of a run, a
     * tremble on the segment the common drops live in, and worse on the head.
     *
     * <p>It is the shooter, not the snake. Four segments in there is something to lose, and a hand
     * that has been holding a rifle steady for twenty seconds knows it - so the sway settling right
     * down through the hold and the tremble coming up through it happen at the same time, which is
     * exactly what being nervous feels like.
     *
     * <p>It reads the segment and nothing else. A shot that is going to hit shakes the same as one
     * that is going to miss. It comes into the hands over the start of the aim and goes out of them
     * after the round lands, rather than appearing and vanishing with the beat.
     */
    private float nerves(Phase phase) {
        if (phase == Phase.AIM) {
            int hits = d.run().hits();
            if (hits < FOURTH) {
                return 0.0F;
            }
            float in = d.phase() == Phase.RELEASING ? 1.0F : smoother(d.phaseTime() / NERVES_IN);
            return nerveBase(hits) * (0.3F + 0.7F * easeInOut(d.aimProgress())) * in;
        }
        if (phase != Phase.FIRE && phase != Phase.IMPACT && phase != Phase.EXPLODE) {
            return 0.0F;
        }
        Event shot = last(Kind.SHOT);
        if (shot == null || shot.segment() < FOURTH) {
            return 0.0F;
        }
        Event landed = phase == Phase.FIRE ? null : landing(shot);
        if (landed == null) {
            return nerveBase(shot.segment());
        }
        return nerveBase(shot.segment()) * (1.0F - smoother((t - landed.time()) / NERVES_OUT));
    }

    private static float nerveBase(int segment) {
        return segment >= HEAD ? 0.032F : 0.014F;
    }

    /** A fast, uneven wobble, from three sines so it never repeats on a beat you can hear. */
    private float tremble(int offset) {
        return 0.55F * (float) Math.sin(t * 23.7 + offset)
                + 0.3F * (float) Math.sin(t * 37.1 + offset * 1.7)
                + 0.15F * (float) Math.sin(t * 13.3 + offset * 0.6);
    }

    private float screenX(float x) {
        return lensX + (x - camX) * unit - aimX;
    }

    private float screenY(float y, float z) {
        return lensY - ((y - camY) * cp + (z - camZ) * sp) * unit - aimY;
    }

    /**
     * Christmas (Butcher's): snow falling in the lens, in front of the bayou and the snake, behind the scope's own
     * dressing. Butcher's {@link com.butcher.render.Snow}, on the scene's clock, kept to the round of the glass.
     */
    private void lensSnow() {
        if (!com.butcher.Seasonal.christmas() || lensR < 4.0F) {
            return;
        }
        float x0 = lensX - lensR, y0 = lensY - lensR, size = 2.0F * lensR;
        float r2 = lensR * lensR;
        com.butcher.render.Snow.screen((x, y, w, h, argb) -> {
            float mx = x0 + x + w * 0.5F - lensX, my = y0 + y + h * 0.5F - lensY;
            if (mx * mx + my * my < r2) {
                out.fill(x0 + x, y0 + y, x0 + x + w, y0 + y + h, argb);
            }
        }, Math.round(size), Math.round(size), com.butcher.render.Snow.unitFor(Math.round(H)), (long) (st * 1000.0F), 0.9F);
    }

    /** The sky, the treeline and the water, over the square behind the lens. */
    private void bayou() {
        float left = lensX - lensR - 2;
        float right = lensX + lensR + 2;
        float top = lensY - lensR - 2;
        float bottom = lensY + lensR + 2;
        float horizon = screenY(0.0F, camZ - HORIZON);

        float skyH = 0.46F * H * (0.8F + 0.2F * unit / (UNIT * H));
        float skyW = skyH * 1024.0F / 400.0F;
        float drift = camX * unit * 0.08F;
        float first = lensX - skyW * 0.5F - (float) Math.floorMod((long) drift, (long) Math.max(1, skyW));
        out.fill(left, top, right, horizon - skyH + 2, bd.top);
        float sunX = 0.0F;
        float bestSun = Float.MAX_VALUE;
        for (int i = -2; i <= 2; i++) {
            float x = first + i * skyW;
            if (x + skyW < left || x > right) {
                continue;
            }
            out.sprite(bd.sky, 1024, 400, x + skyW * 0.5F, horizon - skyH * 0.5F, skyW + 1, skyH,
                    0.0F, 0xFFFFFFFF);
            float sx = x + skyW * bd.glintAt;
            if (Math.abs(sx - lensX) < bestSun) {
                bestSun = Math.abs(sx - lensX);
                sunX = sx;
            }
        }
        this.sunX = sunX;

        out.fill(left, horizon, right, bottom, bd.waterDeep);
        out.fill(left, horizon, right, horizon + 0.012F * H, bd.waterFar);
        out.fill(left, horizon + 0.012F * H, right, horizon + 0.03F * H,
                lerpColor(bd.waterFar, bd.waterDeep, 0.5F));
        streaks(left, horizon + 1, right, bottom, horizon, bottom);
        if (bd.haze != 0) {
            out.fill(left, horizon - 0.022F * H, right, horizon + 0.045F * H, bd.haze);
        }
        mist();
    }

    /** Where the sun's or moon's column of light runs down the water, this frame. */
    private float sunX;

    /**
     * Light on the water, fixed to the world so it slides past as the scope follows the snake. The
     * rows are an even grid in depth, so they bunch toward the horizon the way a real surface does,
     * and run on toward the viewer until they fall off the bottom of the lens.
     *
     * <p>Clipped to a rectangle, and to the shape in {@link #clipX} while one is set, so exactly the
     * same streaks can be laid again over something that has gone under the surface: the water closing
     * over it is the same water.
     */
    private void streaks(float x0, float y0, float x1, float y1, float horizon, float bottom) {
        float step = 0.55F;
        float far = camZ - HORIZON;
        int firstRow = (int) Math.floor(far / step);
        int lastRow = firstRow + 90;
        for (int row = firstRow; row <= lastRow; row++) {
            float z = row * step;
            float y = screenY(0.0F, z);
            if (y < horizon + 1) {
                continue;
            }
            if (y > bottom) {
                break;
            }
            float near = clamp01((y - horizon) / Math.max(1.0F, bottom - horizon));
            float thick = Math.max(1.0F, H * (0.002F + 0.005F * near));
            if (y + thick < y0 || y > y1) {
                continue;
            }
            float cell = 1.1F;
            int firstCell = (int) Math.floor((camX - 6.0F) / cell);
            for (int c = firstCell; c < firstCell + 12; c++) {
                float h1 = hash(row * 7919, c);
                if (h1 > 0.5F) {
                    continue;
                }
                float wx = c * cell + h1 * 0.8F + (float) Math.sin(t * 0.8 + row) * 0.05F;
                float len = (0.25F + 0.5F * hash(row, c * 31)) * unit * (0.5F + 0.7F * near);
                float sx = screenX(wx);
                if (sx + len < x0 || sx > x1) {
                    continue;
                }
                boolean sunlit = Math.abs(sx + len * 0.5F - sunX) < 0.07F * W;
                int colour = sunlit ? bd.glint : bd.waterLight;
                float a = sunlit ? 0.75F : 0.30F + 0.35F * near;
                streak(Math.max(x0, sx), Math.max(y0, y), Math.min(x1, sx + len),
                        Math.min(y1, y + thick), withAlpha(colour, a));
            }
        }
    }

    /** Wisps of fog drifting over the water, in the mist, behind the snake. */
    private void mist() {
        if (bd != BoaBackdrop.MIST) {
            return;
        }
        int seed = d.runSeed();
        for (int i = 0; i < 8; i++) {
            float span = 12.0F;
            float base = hash(seed, 200 + i) * span + t * (0.10F + 0.06F * hash(seed, 210 + i));
            float x = camX - span * 0.5F + (float) Math.floorMod((long) ((base - camX) * 100), (long) (span * 100))
                    / 100.0F;
            float z = camZ - 1.2F - hash(seed, 220 + i) * 3.5F;
            float y = 0.05F + 0.25F * hash(seed, 230 + i);
            float w = unit * (1.8F + 1.6F * hash(seed, 240 + i));
            out.sprite(BoaTex.PUFF, 128, 128, screenX(x), screenY(y, z), w, w * 0.3F, 0.0F,
                    withAlpha(0xFFEAF0E8, 0.22F + 0.12F * hash(seed, 250 + i)));
        }
    }

    /** Fireflies over the water by night: fixed in the world, so they drift past as the scope moves. */
    private void fireflies() {
        if (bd != BoaBackdrop.MOONLIT) {
            return;
        }
        int seed = d.runSeed();
        for (int i = 0; i < 14; i++) {
            float blink = firefly(i + 20);
            if (blink <= 0.02F) {
                continue;
            }
            float span = 10.0F;
            float base = hash(seed, 300 + i) * span + (float) Math.sin(t * 0.4 + i) * 0.3F;
            float x = camX - span * 0.5F + (float) Math.floorMod((long) ((base - camX) * 100), (long) (span * 100))
                    / 100.0F;
            float y = 0.35F + 0.9F * hash(seed, 310 + i) + (float) Math.sin(t * 0.7 + i * 1.7) * 0.08F;
            float z = camZ - 2.6F + hash(seed, 320 + i) * 3.4F;
            float g = unit * 0.32F;
            float sx = screenX(x);
            float sy = screenY(y, z);
            out.sprite(BoaTex.GLOW, 256, 256, sx, sy, g, g, 0.0F, withAlpha(0xFFD2FF6A, 0.65F * blink));
            out.sprite(BoaTex.DISC, 64, 64, sx, sy, g * 0.12F, g * 0.12F, 0.0F,
                    withAlpha(0xFFF6FFD2, blink));
        }
    }

    /** Where segment {@code i} is, 0 the tail and 4 the head, into the scratch position. */
    private void segment(int i, float clock) {
        int j = BoaPrize.SEGMENTS - 1 - i;
        float head = -1.2F + SPEED * clock;
        float x = head - j * SPACING;
        float thrash = thrash();
        float amp = AMPLITUDE * (1.0F + 0.9F * thrash);
        float z = amp * (float) Math.sin(WAVE * x);
        bob = (float) Math.sin(WAVE * 1.4F * x - RIPPLE_RATE * clock);
        float y = RIDE + (level ? 0.0F : BOB * (1.0F + 0.8F * thrash) * bob);
        float down = 0.0F;
        if (i == BoaPrize.SEGMENTS - 1) {
            // Squaring up, and still in the water while it does it. It used to lift 0.14, which is
            // more than the head has under the surface to spare: it came out of the water altogether
            // and sat on it (the user, 2026-09-17: "stop the last segment from floating in the air,
            // make him stay in the water a little bit"). What says it has reared is the turn and the
            // weave - see yaw() - not the height.
            float rear = rear();
            y += REAR_LIFT * rear;
            x += 0.22F * rear * (float) Math.sin(1.4 * clock);
            z += 0.15F * rear * (float) Math.cos(1.1 * clock);
        }
        if (!steady) {
            // Going under, which the scope does not follow down: it stays on the surface.
            if (i == BoaPrize.SEGMENTS - 1) {
                down += 0.95F * sinkHead;
                // Clearing off with the item, once the fourth segment has handed it over.
                float flee = fleeing();
                x += 4.6F * flee * flee;
                down += 0.55F * flee * flee;
            }
            down += DIVE_DEPTH * dive(i);

            // Out of the way of a miss.
            float k = dodge();
            if (k != 0.0F) {
                dodgeInto(k);
                x += dodgeX[i];
                z += dodgeZ[i];
                down += dodgeDown[i];
            }
        }
        px = x;
        py = y - down;
        pz = z;
        under = down;
    }

    private float yaw(int i, float clock) {
        int j = BoaPrize.SEGMENTS - 1 - i;
        float head = -1.2F + SPEED * clock;
        float x = head - j * SPACING;
        float amp = AMPLITUDE * (1.0F + 0.9F * thrash());
        float slope = amp * WAVE * (float) Math.cos(WAVE * x);
        float yaw = 90.0F - (float) Math.toDegrees(Math.atan(slope));
        if (i == BoaPrize.SEGMENTS - 1) {
            yaw = lerp(yaw, 16.0F * (float) Math.sin(1.6 * clock), rear());
            // Turning away as it goes, so it leaves rather than slides off the edge of the lens.
            yaw -= 34.0F * fleeing();
        }
        // The dodge turns it as well as moving it: a snake that whips sideways without turning is a
        // model being slid across the water.
        float k = dodge();
        if (k != 0.0F) {
            float w = 1.0F / (1.0F + 0.8F * Math.abs(i - dodgeTarget()));
            float turn = switch (dodgeStyle()) {
                case WHIP -> 40.0F;
                case COIL -> 26.0F;
                case REAR_BACK -> -20.0F;
                case DUCK -> 12.0F;
                default -> 8.0F;
            };
            yaw += Math.signum(dodgeSide()) * turn * w * k;
        }
        return yaw;
    }

    /** How hard the snake is thrashing, off the last hit. */
    private float thrash() {
        float sum = 0.0F;
        for (Event e : d.events()) {
            // Not off the head boiling away (a head that opened, beside the other scope): there is no snake
            // left to thrash, and the wave jumping would jolt the scope held on the place it went.
            if (e.kind() == Kind.EVAPORATE && e.segment() < HEAD) {
                float since = t - e.time();
                if (since >= 0) {
                    sum += (float) Math.exp(-since * 2.2F);
                }
            }
        }
        return Math.min(1.0F, sum);
    }

    /**
     * Where the dodge has put every segment, in model units. Worked out by {@link #dodgeInto}.
     *
     * <p>There is no upward one. A dodge moves the snake along the water, across it or under it, and
     * that is all it can do: three of the five used to lift the segment clear of the surface - the rear
     * back threw it most of its own height into the air - and a snake in the air is a snake that jumped
     * (the user, 2026-09-17: "stop the boa from dodging in the air, it cant jump").
     */
    private final float[] dodgeX = new float[BoaPrize.SEGMENTS];
    private final float[] dodgeZ = new float[BoaPrize.SEGMENTS];
    private final float[] dodgeDown = new float[BoaPrize.SEGMENTS];

    /**
     * How far two segments either side of each other may be driven together, and apart, by a dodge,
     * in model units off their {@link #SPACING}.
     *
     * <p>A snake is one animal. Whatever the rest of a dodge does, the length of it between one block
     * and the next can only give so far, and until 2026-09-17 nothing said so: the styles were written
     * as a shape per segment, two of them sent neighbours in opposite directions, and on a coil the
     * segment in the sights was carried straight through the one in front of it - the two of them
     * stood in the same place as a single lump for the tenth of a second the round was landing (the
     * user: "stop the boa from dodging super weirdly like going together into one piece for a split
     * second"). Squeezing is what shows; a stretch is a tail snapping back, so it is given far more
     * room.
     */
    private static final float DODGE_SQUEEZE = 0.10F;
    private static final float DODGE_STRETCH = 0.55F;

    /**
     * Where a dodge {@code k} of the way through puts every segment.
     *
     * <p>Each style moves the segment that was aimed at clear of the crosshair and carries the rest of
     * the snake with it - less and less the further down the body it is, so the movement travels away
     * from the shot rather than the whole animal sliding at once. Which way it carries them is the
     * whole difference between a dodge that reads and one that does not: going <em>forward</em> the
     * body follows closely, because the tail is moving into the space the body is in and the body has
     * to leave it; going <em>backward</em> the tail comes away on its own and the body barely follows,
     * because anything that followed it would be moving into the crosshair the round is about to
     * arrive at.
     */
    private void dodgeInto(float k) {
        int target = Math.max(0, dodgeTarget());
        int style = dodgeStyle();
        float side = Math.signum(dodgeSide());
        float reach = dodgeReach() * k;
        // Forward along the snake is where the rest of the body is, so a move that way is one the body
        // has to give room for, and a move the other way is the tail leaving on its own.
        float follow = side >= 0.0F ? 0.18F : 2.4F;
        for (int i = 0; i < BoaPrize.SEGMENTS; i++) {
            float dist = Math.abs(i - target);
            float x = 0.0F;
            float z = 0.0F;
            float down = 0.0F;
            switch (style) {
                case DUCK -> {
                    // It drops under the round and comes back up behind it: the segment in the sights
                    // and very little of the rest, so what goes under is one part of the snake rather
                    // than the whole animal. It goes just under - deep enough that the round passes
                    // over it, not so deep that the foam round it has gone by the time it is down.
                    float w = 1.0F / (1.0F + 3.0F * dist);
                    down = 0.72F * reach * w;
                    x = 0.25F * reach * w;
                }
                case WHIP -> {
                    // It snaps across the line of the shot and bends out of the scene with it, the
                    // body swinging after it.
                    float w = 1.0F / (1.0F + follow * dist);
                    float bend = 1.0F / (1.0F + 0.5F * dist);
                    x = side * 1.0F * reach * w;
                    z = side * 1.2F * reach * bend;
                }
                case REAR_BACK -> {
                    // It hauls itself backwards out from under the round, and drops as it goes - the
                    // recoil of something heavy pulling itself back through water, not a jump. The
                    // body hardly moves back at all: backing the rest of the snake up would carry the
                    // next segment into the crosshair the round is arriving at, which is a hit however
                    // the shot was meant.
                    float w = 1.0F / (1.0F + 2.4F * dist);
                    float bend = 1.0F / (1.0F + 0.8F * dist);
                    x = -1.0F * reach * w;
                    down = 0.30F * reach * w;
                    z = side * 0.35F * reach * bend;
                }
                case COIL -> {
                    // A hard S runs down the length of it, in depth and in the way each block is
                    // turned, and it throws the segment in the sights aside and down into the water.
                    float w = 1.0F / (1.0F + follow * dist);
                    float bend = 1.0F / (1.0F + 0.45F * dist);
                    float wave = (float) Math.cos((i - target) * 1.7F);
                    x = side * 0.95F * reach * w;
                    z = side * 1.1F * reach * bend * wave;
                    down = 0.22F * reach * bend * (i == target ? 1.0F : 0.3F);
                }
                default -> {
                    // It bolts forward, and the segment that was aimed at dips as it goes.
                    float w = Math.max(0.45F, 1.0F - 0.11F * dist);
                    x = 1.05F * reach * w;
                    z = side * 0.12F * reach * w;
                    if (i == target) {
                        down = 0.12F * reach / DODGE_FAR;
                    }
                }
            }
            dodgeX[i] = x;
            dodgeZ[i] = z;
            dodgeDown[i] = down;
        }

        // And then the length of the snake, from the segment that moved outward: however the style is
        // written, no two neighbours end up on top of each other.
        for (int i = target + 1; i < BoaPrize.SEGMENTS; i++) {
            dodgeX[i] = dodgeX[i - 1] + gap(dodgeX[i] - dodgeX[i - 1]);
        }
        for (int i = target - 1; i >= 0; i--) {
            dodgeX[i] = dodgeX[i + 1] - gap(dodgeX[i + 1] - dodgeX[i]);
        }
    }

    /**
     * How much of a wanted change in the distance between two neighbouring segments they can actually
     * take: all of a small one, and never more than the limits either way. Eased rather than clamped,
     * so a dodge that asks for more than the body has does not change direction on a single frame.
     */
    private static float gap(float wanted) {
        float limit = wanted >= 0.0F ? DODGE_STRETCH : DODGE_SQUEEZE;
        return limit * (float) Math.tanh(wanted / limit);
    }

    /**
     * How far into the dodge the snake is, 0 to 1: nothing all through the aim and most of the
     * flight, then in the last instant before the round lands it moves, and afterwards it settles
     * back into its line.
     *
     * <p>The shape of the move is {@link #dodgeStyle}; this is only the timing of it, and the timing
     * is the same for every shot that is going to miss, so nothing about the aim says which it is.
     */
    private float dodge() {
        if (d.phase() == Phase.FIRE) {
            if (d.plannedHit()) {
                return 0.0F;
            }
            int seed = d.plannedSeed();
            // Never longer than most of the flight: on the short ones it goes almost as the trigger does.
            float lead = Math.min(DODGE_LEAD[dodgeStyle()] * (0.75F + 0.5F * hash(seed, 37)) / d.shotPace(),
                    0.85F * d.phaseLength());
            float until = d.phaseLength() - d.phaseTime();
            if (until >= lead || lead <= 0.0F) {
                return 0.0F;
            }
            // A flinch: it goes hard the instant it goes, and is nearly all the way out of the line when
            // the round arrives.
            return DODGE_AT_IMPACT * easeOut(1.0F - until / lead);
        }
        Event miss = lastMiss();
        if (miss == null) {
            return 0.0F;
        }
        float since = (t - miss.time()) * d.shotPace();
        float hold = DODGE_HOLD * (0.7F + 0.6F * hash(miss.seed(), 41));
        float back = DODGE_BACK * (0.8F + 0.4F * hash(miss.seed(), 43));
        if (since < 0.0F || since > hold + back) {
            return 0.0F;
        }
        return since < hold ? lerp(DODGE_AT_IMPACT, 1.0F, easeOut(since / hold))
                : 1.0F - easeInOut((since - hold) / back);
    }

    /**
     * Which dodge this one is.
     *
     * <p>Drawn from the dice the director rolls at the plan, so the round still in the air and the
     * miss it turns into agree about what the snake did - and so one shot is not the same movement
     * as the shot before it.
     */
    private int dodgeStyle() {
        int seed = d.phase() == Phase.FIRE ? d.plannedSeed()
                : (lastMiss() == null ? 0 : lastMiss().seed());
        // Mixed rather than taken straight off the bottom of the seed. The director's seeds are one
        // multiplication apart and the shots take them a fixed number at a time, so the bottom bits
        // of the ones a miss ever sees run in a short cycle: over 266 misses the styles came out
        // 22/96/106/0/42, and the snake never once reared back (2026-09-17).
        return Math.min(DODGES - 1, (int) (hash(seed, 91) * DODGES));
    }

    private float dodgeSide() {
        Event miss = lastMiss();
        return d.phase() == Phase.FIRE ? d.plannedSide() : (miss == null ? 1.0F : miss.side());
    }

    /** How far it carries the segment: always clear of the round, only just clear if near. */
    private float dodgeReach() {
        Event miss = lastMiss();
        boolean near = d.phase() == Phase.FIRE ? d.plannedNear() : miss != null && miss.near();
        float side = dodgeSide();
        float k = (Math.abs(side) - 0.55F) / 0.45F;
        return near ? DODGE_NEAR + 0.04F * k : DODGE_FAR + 0.08F * k;
    }

    /** The segment the dodge is getting out of the way for. */
    private int dodgeTarget() {
        if (d.phase() == Phase.FIRE) {
            return Math.min(HEAD, d.run().hits());
        }
        Event miss = lastMiss();
        return miss == null ? -1 : miss.segment();
    }

    /**
     * The head clearing off, once the fourth segment has handed over what was in it.
     *
     * <p>The run is over at that point and there is nothing left to shoot at, so the snake does what
     * an animal that has just been shot four times would do: it goes. Leaving it swimming placidly
     * through the reveal made the ending look like the picture had simply stopped.
     */
    private float fleeing() {
        Event pop = last(Kind.POP);
        BoaPrize shown = d.shown();
        if (pop == null || !shown.dropped() || shown.inHead()) {
            // Only when the fourth segment's item is where the run ends. One thrown aside on the way to
            // the head leaves the head exactly where it is: it is about to be shot.
            return 0.0F;
        }
        return clamp01((t - pop.time()) * d.endPace() / 0.9F);
    }

    /**
     * The head rearing up out of the water once it is the only thing left.
     *
     * <p>From the moment the fourth segment is shown to have been empty, and not before. Rearing as
     * soon as the segment went would say "only the head is left" through the held beat, which is
     * exactly the half second a Lily Pad has to be a surprise in. And never when the chamber is
     * empty too: a head squaring up for a shot nobody can take is hype for nothing.
     */
    private float rear() {
        if (d.run().hits() < BoaPrize.SEGMENTS - 1) {
            return 0.0F;
        }
        Event empty = fork();
        return empty == null || empty.near()
                ? 0.0F : easeInOut(clamp01((t - empty.time() - 0.08F) / 0.6F));
    }

    /**
     * How far segment {@code i} has gone under at the end of a run with no rounds left, 0 to 1: the
     * head first, and each segment behind it following it down.
     */
    private float dive(int i) {
        Event dive = last(Kind.DIVE);
        if (dive == null) {
            return 0.0F;
        }
        return easeInOut(clamp01((t - dive.time() - diveLag(dive, i)) / diveTime(dive)));
    }

    /** How long one segment takes to go under, and how far it is behind the one ahead of it. */
    private float diveTime(Event dive) {
        return (dive.near() ? DIVE_TIME * HASTY_DIVE : DIVE_TIME) / d.endPace();
    }

    private float diveLag(Event dive, int i) {
        float lag = dive.near() ? DIVE_LAG * HASTY_LAG : DIVE_LAG;
        return (BoaPrize.SEGMENTS - 1 - i) * lag / d.endPace();
    }

    private float burst() {
        return BoaDirector.BURST_AT / d.endPace();
    }

    // ============================================================= the snake

    // Where every segment is this frame and how it sits in the water, worked out once by placeSnake().
    private final boolean[] segDrawn = new boolean[BoaPrize.SEGMENTS];
    private final float[] segFlash = new float[BoaPrize.SEGMENTS];
    private final float[] segSwell = new float[BoaPrize.SEGMENTS];
    private final float[] segFade = new float[BoaPrize.SEGMENTS];
    private final float[] segX = new float[BoaPrize.SEGMENTS];
    private final float[] segY = new float[BoaPrize.SEGMENTS];
    private final float[] segZ = new float[BoaPrize.SEGMENTS];
    private final float[] segYaw = new float[BoaPrize.SEGMENTS];
    /** 1 at the bottom of the segment's bob, pressed into the water; 0 at the top of it. */
    private final float[] segSink = new float[BoaPrize.SEGMENTS];
    /** How much of the segment's ring of foam is left: all of it, fading as it goes under or boils away. */
    private final float[] segRing = new float[BoaPrize.SEGMENTS];
    /**
     * How much of the block itself is drawn: all of it until its top comes down to the water, and none
     * once it is under.
     *
     * <p>Every face is cut at the block's waterline, which is the lower edge of its footprint on the
     * surface - and once the whole block was under, that line was taken at the height of its top, so the
     * top face itself was still drawn, sliding down the screen beneath the rings as the snake dived: a
     * flat green slab in the deep water (the user, 2026-09-18: "when you dont have any shots left fix the
     * boa submerge animation so that it doesnt clip through the deeper waters"). Nothing under the
     * surface is drawn now; the water is opaque.
     */
    private final float[] segShow = new float[BoaPrize.SEGMENTS];

    /** How far above the water a block's top is when it starts to fade into it. */
    private static final float SURFACE_FADE = 0.035F;

    /** The width of the snake's ink line this frame, in pixels. */
    private float outline;

    /**
     * Where the snake is, before anything on the water is drawn: every segment, and where each block
     * goes into the water on screen, so the foam and the ripples round it can be put in front of it
     * or behind it.
     */
    private void placeSnake() {
        BoaRun run = d.run();
        outline = Math.max(1.1F, unit * 0.035F);
        for (int i = 0; i < BoaPrize.SEGMENTS; i++) {
            segDrawn[i] = i >= run.hits();
            segFlash[i] = 0.0F;
            segSwell[i] = 1.0F;
            segFade[i] = 1.0F;
            lineN[i] = 0;
        }
        for (Event e : d.events()) {
            int i = e.segment();
            if (i < 0 || i >= BoaPrize.SEGMENTS) {
                continue;
            }
            if (e.kind() == Kind.HIT) {
                // Red coming up through it over the freeze, then the red shape going as the pieces
                // fly off it - so the hit is seen to land before the segment boils away.
                Event gone = evaporation(i);
                float since = t - e.time();
                if (gone == null || t < gone.time()) {
                    segDrawn[i] = true;
                    float stop = gone == null ? 0.08F : Math.max(0.04F, gone.time() - e.time());
                    segFlash[i] = 0.40F + 0.55F * easeOut(clamp01(since / stop));
                } else if (t < gone.time() + RED_TAIL) {
                    segDrawn[i] = true;
                    float k = clamp01((t - gone.time()) / RED_TAIL);
                    segFlash[i] = 0.95F;
                    segFade[i] = 1.0F - k;
                    segSwell[i] = 1.0F + 0.10F * easeOut(k);
                }
            } else if (e.kind() == Kind.EXPLODE) {
                float since = t - e.time();
                if (since < burst()) {
                    segDrawn[i] = true;
                    float k = clamp01(since / burst());
                    segFlash[i] = 0.35F + 0.6F * k;
                    segSwell[i] = 1.0F + 0.38F * k;
                } else {
                    segDrawn[i] = false;
                }
            }
        }

        for (int i = 0; i < BoaPrize.SEGMENTS; i++) {
            if (!segDrawn[i]) {
                continue;
            }
            segment(i, st);
            if (under > DIVE_DEPTH * 0.92F) {
                // All the way under: nothing of it left to draw.
                segDrawn[i] = false;
                continue;
            }
            segX[i] = px;
            segY[i] = py;
            segZ[i] = pz;
            TikiModel block = i == HEAD ? art.head() : art.body();
            float top = py + (block.bottomY() - block.centreY() + block.height()) * segSwell[i];
            segShow[i] = clamp01(top / SURFACE_FADE);
            segYaw[i] = yaw(i, st);
            segSink[i] = 0.5F - 0.5F * bob;
            segRing[i] = (1.0F - clamp01(under / 0.6F)) * segFade[i];
        }

        for (int i = 0; i < BoaPrize.SEGMENTS; i++) {
            if (segDrawn[i]) {
                waterline(i);
            }
            hole(i);
        }
    }

    /** The snake, and the item if one has fallen out of it. Reads what {@link #placeSnake} left. */
    private void snake() {
        faces.clear();
        pool.reset();
        float dx = lensX - aimX;
        float dy = lensY - aimY;

        // Whatever of the foam is behind a block goes down before any block does, so the blocks cover
        // it exactly where they stand in front of it.
        surface = BEHIND;
        wakes();
        surface = IN_FRONT;

        for (int i = 0; i < BoaPrize.SEGMENTS; i++) {
            if (!segDrawn[i] || segShow[i] <= 0.004F) {
                continue;
            }
            TikiModel model = i == BoaPrize.SEGMENTS - 1 ? art.head() : art.body();
            float s = segSwell[i];
            float lift = (segY[i] - camY) / s - model.centreY();
            ModelProjection.project(model, false, segYaw[i], PITCH, unit * s,
                    (segX[i] - camX) / s, lift, (segZ[i] - camZ) / s, i, faces, pool);
        }

        // An item out of the fourth segment is not in here any more: it is drawn on its own over the
        // water, by poppedItem(), so it is the same drawing from the pop right through the reveal.

        faces.sort(BACK_TO_FRONT);
        inkFaces(outline, dx, dy, null);
        for (ModelProjection.Face f : faces) {
            if (culled(f)) {
                continue;
            }
            int colour = lerpColor(bd.cool, bd.warm, f.tone * f.tone);
            if (f.interior) {
                colour = lerpColor(colour, bd.cool, 0.5F);
            }
            float faded = f.tier < BoaPrize.SEGMENTS ? segFade[f.tier] * segShow[f.tier] : 1.0F;
            float flash = f.tier < BoaPrize.SEGMENTS ? segFlash[f.tier] : 0.0F;
            float bright = f.brightness;
            if (flash > 0.0F) {
                // A hit going red. Mixed into the colour the face is already drawn in rather than laid
                // over it: it used to be a second quad per face in flat red, and a quad is the whole
                // texture rectangle whether the skin fills it or not - so the red stood out past the
                // block wherever the skin was see-through, and the rectangles of neighbouring faces
                // crossed each other where the block turned (the user, 2026-09-17: "make the red flash
                // around it better so it doesnt looks like pngs clipping through eachother"). Mixed in,
                // it is the same shape as the segment, exactly, at every angle.
                colour = lerpColor(colour, HIT_RED, Math.min(1.0F, flash * 1.15F));
                bright *= 1.0F + 0.55F * flash;
            }
            face(f, texFor(f), withAlpha(shade(colour, bright), faded), dx, dy);
        }
        // And then whatever of the foam is in front of the blocks. Nothing has to be drawn over their
        // undersides: every face was cut off at its own segment's waterline on the way in.
        wakes();
    }

    private BoaTex texFor(ModelProjection.Face f) {
        if (f.tier >= 10) {
            return BoaTex.skinOf(d.shown());
        }
        return f.tier == BoaPrize.SEGMENTS - 1 ? BoaTex.HEAD : BoaTex.BODY;
    }

    private Event evaporation(int segment) {
        for (Event e : d.events()) {
            if (e.kind() == Kind.EVAPORATE && e.segment() == segment) {
                return e;
            }
        }
        return null;
    }

    // ============================================================ the water

    /** The most corners the near edge of a block can have, seen from above the water. */
    private static final int LINE_MAX = 4;

    /**
     * Where each segment's block goes into the water, on screen: the lower edge of its outline at the
     * surface, left to right, run out at either end by the width of its ink. It is the whole question
     * of in front and behind for anything lying on the water. Below this line and between its ends is
     * the surface in front of the block; above it, the surface behind it, which the block covers.
     * Nothing at all for a segment not drawn, or gone right under.
     */
    private final float[][] lineX = new float[BoaPrize.SEGMENTS][LINE_MAX];
    private final float[][] lineY = new float[BoaPrize.SEGMENTS][LINE_MAX];
    private final int[] lineN = new int[BoaPrize.SEGMENTS];
    /** Set for a segment right under the surface: in front of nothing on it. */
    private final boolean[] lineUnder = new boolean[BoaPrize.SEGMENTS];
    /**
     * The half planes a segment's own faces are cut down to: above its waterline, and nothing below
     * it. One per straight run of the waterline, as {@code a*x + b*y + c >= 0} on the side above the
     * water - and because the waterline is the lower edge of a convex footprint, being above every
     * one of those lines is exactly the same thing as being above the waterline.
     */
    private final float[][] clipA = new float[BoaPrize.SEGMENTS][LINE_MAX];
    private final float[][] clipB = new float[BoaPrize.SEGMENTS][LINE_MAX];
    private final float[][] clipC = new float[BoaPrize.SEGMENTS][LINE_MAX];
    private final int[] clipCount = new int[BoaPrize.SEGMENTS];

    private final float[] cornerX = new float[8];
    private final float[] cornerY = new float[8];
    private final int[] cornerOrder = new int[8];

    /**
     * Works out segment {@code i}'s waterline from its block: the four corners where the block's sides
     * meet the surface, projected exactly the way the model is. Reads what {@link #placeSnake} left.
     */
    private void waterline(int i) {
        TikiModel model = i == HEAD ? art.head() : art.body();
        float s = segSwell[i];
        float hx = model.halfX() * s;
        float hz = model.halfZ() * s;
        float bottom = segY[i] + (model.bottomY() - model.centreY()) * s;
        float top = bottom + model.height() * s;
        // Where the outline is cut: at the surface, or at the block's own bottom if it has reared clear
        // of the water, or at its top if it has gone right under.
        float level = Math.max(bottom, Math.min(0.0F, top));
        double yaw = Math.toRadians(segYaw[i]);
        float c = (float) Math.cos(yaw);
        float sn = (float) Math.sin(yaw);
        for (int k = 0; k < 4; k++) {
            float ma = k == 0 || k == 3 ? -hx : hx;
            float mb = k < 2 ? -hz : hz;
            cornerX[k] = screenX(segX[i] + ma * c + mb * sn);
            cornerY[k] = screenY(level, segZ[i] - ma * sn + mb * c);
        }
        int n = lowerEdge(cornerX, cornerY, 4, lineX[i], lineY[i]);
        if (n < 2) {
            lineN[i] = 0;
            return;
        }
        lineX[i][0] -= outline;
        lineX[i][n - 1] += outline;
        if (bottom >= 0.0F) {
            // Reared clear of the water: its own ink hangs below it, and the surface is in front of the
            // block only from under that.
            for (int k = 0; k < n; k++) {
                lineY[i][k] += outline;
            }
        }
        lineN[i] = n;
        lineUnder[i] = top < 0.0F;
        float drop = (level - bottom) * cp * unit;

        // The lines its own faces are cut at. Only while some of it is under: a segment reared clear
        // of the water is drawn whole.
        clipCount[i] = 0;
        if (drop > 0.0F) {
            int m = 0;
            for (int k = 0; k + 1 < n; k++) {
                float x0 = lineX[i][k];
                float y0 = lineY[i][k];
                float x1 = lineX[i][k + 1];
                float y1 = lineY[i][k + 1];
                if (x1 - x0 < 0.001F) {
                    continue;
                }
                // Above the line is further up the screen, which is the smaller y.
                clipA[i][m] = y1 - y0;
                clipB[i][m] = x0 - x1;
                clipC[i][m] = -(clipA[i][m] * x0 + clipB[i][m] * y0);
                m++;
            }
            clipCount[i] = m;
        }
    }

    /**
     * The lower edge of the outline round some points on screen - the edge nearest the camera - left
     * to right, into {@code outX}/{@code outY}. Returns how many corners it has.
     */
    private int lowerEdge(float[] xs, float[] ys, int n, float[] outX, float[] outY) {
        sortCorners(xs, ys, n);
        int m = 0;
        for (int k = 0; k < n; k++) {
            int p = cornerOrder[k];
            if (m > 0 && xs[p] - outX[m - 1] < 0.001F) {
                // The same column as the last corner, which was the lower of the two.
                continue;
            }
            while (m >= 2) {
                float x0 = outX[m - 2];
                float y0 = outY[m - 2];
                float onLine = y0 + (ys[p] - y0) * (outX[m - 1] - x0) / (xs[p] - x0);
                if (outY[m - 1] > onLine + 0.001F) {
                    break;
                }
                m--;
            }
            outX[m] = xs[p];
            outY[m] = ys[p];
            m++;
        }
        return m;
    }

    /** Orders corners left to right into {@link #cornerOrder}; at the same x, the lower one first. */
    private void sortCorners(float[] xs, float[] ys, int n) {
        for (int k = 0; k < n; k++) {
            int p = k;
            int j = k - 1;
            while (j >= 0) {
                int q = cornerOrder[j];
                boolean after = xs[q] > xs[p]
                        || (xs[q] == xs[p] && ys[q] < ys[p]);
                if (!after) {
                    break;
                }
                cornerOrder[j + 1] = q;
                j--;
            }
            cornerOrder[j + 1] = p;
        }
    }

    // ------------------------------------------------------- on the surface

    /** Drawn before the snake: whatever of something on the water is behind a block. */
    private static final int BEHIND = 0;
    /** Drawn after the snake and the water over it: everything else. */
    private static final int IN_FRONT = 1;

    /**
     * Which of the two goes anything lying on the water is being drawn in.
     *
     * <p>Foam and ripples are laid on the water in pieces, and each piece is cut along the waterline of
     * every block it crosses: what is above a waterline goes down in the go before the snake, so the
     * block covers it; what is below goes down in the go after the snake and the water over it. So a
     * ring round a block passes behind it and comes out in front of it along the block's real edge,
     * wherever the block is turned - no seam across the middle of the ring, and no box of water
     * cutting a corner out of it.
     */
    private int surface = IN_FRONT;

    /** The most corners a piece can have once it has been cut; every cut adds at most one. */
    private static final int CUT = 24;
    private final float[] pieceX = new float[CUT];
    private final float[] pieceY = new float[CUT];
    private final float[] localX = new float[CUT];
    private final float[] localY = new float[CUT];
    /** Four pieces of scratch per block, for cutting along its waterline. */
    private final float[][] cutX = new float[BoaPrize.SEGMENTS * 4][CUT];
    private final float[][] cutY = new float[BoaPrize.SEGMENTS * 4][CUT];

    /**
     * One convex piece of something lying on the water, in screen pixels: the parts of it that belong to
     * the current go are drawn. Blocks are taken in turn from {@code from}.
     */
    private void onSurface(float[] xs, float[] ys, int n, int argb, int from) {
        if (n < 3) {
            return;
        }
        float minX = Float.MAX_VALUE;
        float maxX = -Float.MAX_VALUE;
        for (int k = 0; k < n; k++) {
            minX = Math.min(minX, xs[k]);
            maxX = Math.max(maxX, xs[k]);
        }
        for (int i = from; i < BoaPrize.SEGMENTS; i++) {
            int m = lineN[i];
            if (m < 2 || lineUnder[i] || maxX <= lineX[i][0] || minX >= lineX[i][m - 1]) {
                continue;
            }
            float[] lx = lineX[i];
            float[] ly = lineY[i];
            int base = i * 4;
            // Off either end of the block: nothing to do with this one.
            int k = cut(xs, ys, n, -1.0F, 0.0F, lx[0], cutX[base], cutY[base]);
            onSurface(cutX[base], cutY[base], k, argb, i + 1);
            k = cut(xs, ys, n, 1.0F, 0.0F, -lx[m - 1], cutX[base], cutY[base]);
            onSurface(cutX[base], cutY[base], k, argb, i + 1);
            for (int e = 0; e + 1 < m; e++) {
                float x0 = lx[e];
                float y0 = ly[e];
                float x1 = lx[e + 1];
                float y1 = ly[e + 1];
                if (x1 - x0 < 0.001F) {
                    continue;
                }
                k = cut(xs, ys, n, 1.0F, 0.0F, -x0, cutX[base + 1], cutY[base + 1]);
                k = cut(cutX[base + 1], cutY[base + 1], k, -1.0F, 0.0F, x1, cutX[base + 2], cutY[base + 2]);
                if (k == 0) {
                    continue;
                }
                // Below the edge, further down the screen, is in front of the block.
                float a = y0 - y1;
                float b = x1 - x0;
                float c = -(a * x0 + b * y0);
                int front = cut(cutX[base + 2], cutY[base + 2], k, a, b, c, cutX[base + 3], cutY[base + 3]);
                onSurface(cutX[base + 3], cutY[base + 3], front, argb, i + 1);
                if (surface == BEHIND) {
                    int back = cut(cutX[base + 2], cutY[base + 2], k, -a, -b, -c, cutX[base + 3],
                            cutY[base + 3]);
                    shape(cutX[base + 3], cutY[base + 3], back, argb);
                }
            }
            return;
        }
        if (surface == IN_FRONT) {
            shape(xs, ys, n, argb);
        }
    }

    /**
     * Cuts a convex shape down to where {@code a*x + b*y + c >= 0}, from {@code inX}/{@code inY} into
     * {@code outX}/{@code outY}. Returns how many corners are left, or 0 if too little is.
     */
    private static int cut(float[] inX, float[] inY, int n, float a, float b, float c,
                           float[] outX, float[] outY) {
        int m = 0;
        for (int k = 0; k < n && m < CUT - 1; k++) {
            int j = (k + 1) % n;
            float dk = a * inX[k] + b * inY[k] + c;
            float dj = a * inX[j] + b * inY[j] + c;
            if (dk >= 0.0F) {
                outX[m] = inX[k];
                outY[m] = inY[k];
                m++;
            }
            if ((dk >= 0.0F) != (dj >= 0.0F)) {
                float f = dk / (dk - dj);
                outX[m] = inX[k] + (inX[j] - inX[k]) * f;
                outY[m] = inY[k] + (inY[j] - inY[k]) * f;
                m++;
            }
        }
        return m < 3 ? 0 : m;
    }

    /** A convex shape in one colour, as the fewest four-cornered pieces. */
    private void shape(float[] xs, float[] ys, int n, int argb) {
        for (int k = 1; k + 1 < n; k += 2) {
            int last = Math.min(k + 2, n - 1);
            out.poly(xs[0], ys[0], xs[k], ys[k], xs[k + 1], ys[k + 1], xs[last], ys[last], argb);
        }
    }

    /** One of the bayou's streaks of light. */
    private void streak(float x0, float y0, float x1, float y1, int argb) {
        out.fill(x0, y0, x1, y1, argb);
    }

    // ----------------------------------------------------------------- foam

    /** Pieces round a ring of foam or a ripple: enough that its edge reads as a curve. */
    private static final int RING_SIDES = 56;

    /** The bands of a ring of foam, from the outside in: the order every segment's are laid down in. */
    private static final int RIM = 0;
    private static final int FOAM = 1;
    private static final int LIP = 2;

    /** The open water in the middle of a ring, as a fraction of how far its squarish inside reaches. */
    private static final float HOLE = 0.635F;
    /** Where the white lip round that water ends, on the same scale. */
    private static final float LIP_EDGE = 0.705F;
    /**
     * How far toward a neighbour a ring's open water reaches, as a fraction of the distance to it. Past
     * half way, so the water inside two neighbouring rings is one stretch of water.
     */
    private static final float HOLE_REACH = 0.6F;
    /** The most a ring's open water is drawn out toward a neighbour, over its own length. */
    private static final float HOLE_STRETCH = 0.45F;
    /**
     * How square the open water is, as a superellipse power: squarish round a block on its own, and
     * rounder where it reaches toward a neighbour. Two segments at different depths leave their lips on
     * two different lines, and a square end meets the other line in a sharp point where a round one
     * eases across to it.
     */
    private static final double HOLE_SQUARE = 6.0;
    private static final double HOLE_JOINED = 3.0;

    /** How far each ring's open water reaches along its segment, toward the head and toward the tail. */
    private final float[] holeFront = new float[BoaPrize.SEGMENTS];
    private final float[] holeBack = new float[BoaPrize.SEGMENTS];
    /** And how square it is each way. */
    private final double[] holeFrontPower = new double[BoaPrize.SEGMENTS];
    private final double[] holeBackPower = new double[BoaPrize.SEGMENTS];
    /**
     * The open water in each ring on screen, one corner per piece of the ring so the two share their
     * edges exactly, and each edge as a line {@code a*x + b*y + c}, positive inside. Other rings' foam
     * is cleared out of it. Shrinks away as its ring goes.
     */
    private final float[][] holeX = new float[BoaPrize.SEGMENTS][RING_SIDES];
    private final float[][] holeY = new float[BoaPrize.SEGMENTS][RING_SIDES];
    private final float[][] holeA = new float[BoaPrize.SEGMENTS][RING_SIDES];
    private final float[][] holeB = new float[BoaPrize.SEGMENTS][RING_SIDES];
    private final float[][] holeC = new float[BoaPrize.SEGMENTS][RING_SIDES];
    private final boolean[] holeOpen = new boolean[BoaPrize.SEGMENTS];
    private final float[] holeLeft = new float[BoaPrize.SEGMENTS];
    private final float[] holeRight = new float[BoaPrize.SEGMENTS];
    private final float[] holeTop = new float[BoaPrize.SEGMENTS];
    private final float[] holeBottom = new float[BoaPrize.SEGMENTS];
    /** Scratch for clearing foam out of each hole in turn: what is left to look at, and what is kept. */
    private final float[][] clearX = new float[BoaPrize.SEGMENTS][CUT];
    private final float[][] clearY = new float[BoaPrize.SEGMENTS][CUT];
    private final float[][] keptX = new float[BoaPrize.SEGMENTS][CUT];
    private final float[][] keptY = new float[BoaPrize.SEGMENTS][CUT];

    /**
     * Works out the open water in the middle of segment {@code i}'s ring: how far it reaches toward the
     * segments either side, and its outline on screen. Reads what {@link #placeSnake} left.
     */
    private void hole(int i) {
        holeOpen[i] = false;
        if (!segDrawn[i] || segRing[i] <= 0.01F) {
            return;
        }
        float grow = wakeScale(i) * (0.96F + 0.04F * segSink[i]);
        float across = 0.5F * WAKE_ACROSS * grow;
        float along = 0.5F * WAKE_ALONG * grow;
        double yaw = Math.toRadians(segYaw[i]);
        float c = (float) Math.cos(yaw);
        float sn = (float) Math.sin(yaw);
        float front = along;
        float back = along;
        for (int j = i - 1; j <= i + 1; j += 2) {
            if (j < 0 || j >= BoaPrize.SEGMENTS || !segDrawn[j] || segRing[j] <= 0.01F) {
                continue;
            }
            // How far ahead of this segment, along its own length, the neighbour is.
            float ahead = (segX[j] - segX[i]) * sn + (segZ[j] - segZ[i]) * c;
            float reach = along + (holeReach(along, Math.abs(ahead)) - along) * segRing[j];
            if (ahead > 0.0F) {
                front = Math.max(front, reach);
            } else {
                back = Math.max(back, reach);
            }
        }
        holeFront[i] = front;
        holeBack[i] = back;
        holeFrontPower[i] = holePower(front, along);
        holeBackPower[i] = holePower(back, along);

        float shrink = HOLE * segRing[i];
        float ox = screenX(segX[i]);
        float oy = screenY(0.0F, segZ[i]);
        float[] xs = holeX[i];
        float[] ys = holeY[i];
        float left = Float.MAX_VALUE;
        float right = -Float.MAX_VALUE;
        float top = Float.MAX_VALUE;
        float bottom = -Float.MAX_VALUE;
        float gx = 0.0F;
        float gy = 0.0F;
        for (int k = 0; k < RING_SIDES; k++) {
            double a = k * 2.0 * Math.PI / RING_SIDES;
            float r = shrink * holeRadius(i, a, across);
            float lx = (float) Math.cos(a) * r;
            float ly = (float) Math.sin(a) * r;
            xs[k] = ox + unit * (lx * c + ly * sn);
            ys[k] = oy + SURFACE_SQUASH * unit * (-lx * sn + ly * c);
            left = Math.min(left, xs[k]);
            right = Math.max(right, xs[k]);
            top = Math.min(top, ys[k]);
            bottom = Math.max(bottom, ys[k]);
            gx += xs[k];
            gy += ys[k];
        }
        gx /= RING_SIDES;
        gy /= RING_SIDES;
        for (int k = 0; k < RING_SIDES; k++) {
            int j = (k + 1) % RING_SIDES;
            float a = ys[k] - ys[j];
            float b = xs[j] - xs[k];
            float cc = -(a * xs[k] + b * ys[k]);
            if (a * gx + b * gy + cc < 0.0F) {
                a = -a;
                b = -b;
                cc = -cc;
            }
            holeA[i][k] = a;
            holeB[i][k] = b;
            holeC[i][k] = cc;
        }
        holeLeft[i] = left;
        holeRight[i] = right;
        holeTop[i] = top;
        holeBottom[i] = bottom;
        holeOpen[i] = right - left > 0.5F;
    }

    /**
     * How far out along {@code angle} the edge of ring {@code i}'s open water is, over the fraction
     * {@link #HOLE}, for a ring {@code across} wide. Reads what {@link #hole} left.
     */
    private float holeRadius(int i, double angle, float across) {
        boolean ahead = Math.sin(angle) >= 0.0;
        return superRadius(angle, across, ahead ? holeFront[i] : holeBack[i],
                ahead ? holeFrontPower[i] : holeBackPower[i]);
    }

    /** Rounder the further the open water is drawn out toward a neighbour, easing in and out with it. */
    private static double holePower(float reach, float along) {
        float joined = clamp01((reach / along - 1.0F) / 0.2F);
        return HOLE_SQUARE + (HOLE_JOINED - HOLE_SQUARE) * joined;
    }

    /**
     * How far along its length a ring's open water reaches toward a neighbour {@code ahead} away:
     * {@link #HOLE_REACH} of the way there, drawn out no more than {@link #HOLE_STRETCH} - and a
     * neighbour pulled further away than that, dodging or fleeing, lets go of it gradually rather than
     * dragging a tongue of water after it.
     */
    private static float holeReach(float along, float ahead) {
        float wanted = HOLE_REACH * ahead / HOLE;
        float stretch = wanted / along - 1.0F;
        if (stretch <= 0.0F) {
            return along;
        }
        if (stretch <= HOLE_STRETCH) {
            return wanted;
        }
        return along * (1.0F + HOLE_STRETCH * Math.max(0.0F, 2.0F - stretch / HOLE_STRETCH));
    }

    /**
     * The foam round every segment, lying on the water and turned with it, cut into what is behind the
     * blocks and what is in front of them - see {@link #surface}. Drawn in both goes.
     *
     * <p>Neighbouring rings overlap, and they are laid down band by band rather than ring by ring: every
     * segment's rim, then every segment's foam over those, then every segment's lip. Where two rings
     * cross, each one's foam covers the other's rim, so the outside of the wake is one edge that narrows
     * a little between segments, the way water pushed aside by two bodies would be. The open water in
     * the middle of each ring reaches past half way to the next and nobody's foam is drawn inside it -
     * see {@link #hole} - so the water round the blocks is one stretch too, and the lip runs down each
     * side of the snake as one line rather than closing into a loop round every block.
     *
     * <p>Until 2026-09-16 each ring was cut off on a line half way to its neighbour. Two segments at
     * different turns and depths never met cleanly along that line, so the wake came out stepped and
     * notched at every join.
     */
    private void wakes() {
        for (int band = RIM; band <= LIP; band++) {
            for (int i = 0; i < BoaPrize.SEGMENTS; i++) {
                if (segDrawn[i]) {
                    wake(i, band);
                }
            }
        }
    }

    /**
     * One band of the foam round segment {@code i}.
     *
     * <p>Squarish on the inside, hugging the block with water showing between the two, and rounder on
     * the outside where the water spreads away from it: a white lip, the foam, and a darker rim. It
     * breathes with the bob - pressed down into the water it spreads and brightens, and as the segment
     * lifts it draws in.
     *
     * <p>Solid colours mixed with the water, not see-through ones laid over it. Two see-through rings
     * would be twice as thick wherever they overlap, and every overlap would show as a brighter lens.
     * Only a ring that is going, under the water or boiling away, fades.
     *
     * <p>Geometry rather than a texture since 2026-09-15: the old texture's rippling, broken edge came
     * out ragged when blown up, and a texture can only be cut along its own rows, so the ring could not
     * pass behind a turned block along the block's edge.
     */
    private void wake(int i, int band) {
        float alpha = segRing[i];
        if (alpha <= 0.01F) {
            return;
        }
        float sink = segSink[i];
        // Spreading as the segment presses down and drawing in as it lifts - only a little, so the
        // middle of the ring is always wider than the block it is round.
        float grow = wakeScale(i) * (0.96F + 0.04F * sink);
        float across = 0.5F * WAKE_ACROSS * grow;
        float along = 0.5F * WAKE_ALONG * grow;
        double yaw = Math.toRadians(segYaw[i]);
        float c = (float) Math.cos(yaw);
        float sn = (float) Math.sin(yaw);
        float ox = screenX(segX[i]);
        float oy = screenY(0.0F, segZ[i]);

        int argb = switch (band) {
            case LIP -> lerpColor(bd.waterDeep, 0xFFFFFFFF, 0.9F + 0.1F * sink);
            case FOAM -> lerpColor(bd.waterDeep, lerpColor(0xFFD5ECEA, 0xFFEAF6F5, sink), 0.8F + 0.15F * sink);
            default -> lerpColor(bd.waterDeep, 0xFF9FCBC8, 0.8F);
        };
        argb = withAlpha(argb, alpha);
        float swirl = t * 0.9F + i * 1.7F;
        for (int k = 0; k < RING_SIDES; k++) {
            double a0 = k * 2.0 * Math.PI / RING_SIDES;
            double a1 = (k + 1) * 2.0 * Math.PI / RING_SIDES;
            // The open water reaches toward the neighbours; the outside of the ring does not need to,
            // because the neighbour's own foam carries on from it.
            float hole0 = holeRadius(i, a0, across);
            float hole1 = holeRadius(i, a1, across);
            float round0 = superRadius(a0, across, along, 2.8);
            float round1 = superRadius(a1, across, along, 2.8);
            float out0 = round0 * (0.955F + wave(a0, swirl));
            float out1 = round1 * (0.955F + wave(a1, swirl));
            float l0 = LIP_EDGE * hole0;
            float l1 = LIP_EDGE * hole1;
            float f0 = Math.max(l0, out0 - 0.07F * round0);
            float f1 = Math.max(l1, out1 - 0.07F * round1);
            switch (band) {
                case LIP -> foamPiece(a0, a1, HOLE * hole0, HOLE * hole1, l0, l1, i, c, sn, ox, oy, argb);
                case FOAM -> foamPiece(a0, a1, l0, l1, f0, f1, i, c, sn, ox, oy, argb);
                default -> foamPiece(a0, a1, f0, f1, out0, out1, i, c, sn, ox, oy, argb);
            }
        }
    }

    /** A slow, gentle swell along the outside of the foam, in fractions of its size. */
    private static float wave(double angle, float swirl) {
        return 0.018F * (float) Math.sin(angle * 7.0 + swirl) + 0.010F * (float) Math.sin(angle * 4.0 - swirl * 0.7);
    }

    /**
     * One piece of segment {@code i}'s foam between two angles and two distances out from its middle,
     * laid on the water, kept out of the other rings' open water, and put in front or behind.
     */
    private void foamPiece(double a0, double a1, float in0, float in1, float out0, float out1, int i,
                           float c, float sn, float ox, float oy, int argb) {
        if (out0 <= in0 && out1 <= in1) {
            return;
        }
        float ca0 = (float) Math.cos(a0);
        float sa0 = (float) Math.sin(a0);
        float ca1 = (float) Math.cos(a1);
        float sa1 = (float) Math.sin(a1);
        // Across the segment and along it.
        localX[0] = ca0 * in0;
        localY[0] = sa0 * in0;
        localX[1] = ca0 * out0;
        localY[1] = sa0 * out0;
        localX[2] = ca1 * out1;
        localY[2] = sa1 * out1;
        localX[3] = ca1 * in1;
        localY[3] = sa1 * in1;
        int n = 4;
        for (int k = 0; k < n; k++) {
            float across = localX[k];
            float along = localY[k];
            // The world x of across is cos and of along is sin; their depth into the scene, -sin and cos.
            pieceX[k] = ox + unit * (across * c + along * sn);
            pieceY[k] = oy + SURFACE_SQUASH * unit * (-across * sn + along * c);
        }
        outsideHoles(pieceX, pieceY, n, argb, i, 0);
    }

    /**
     * Lays down whatever of a convex piece of ring {@code owner}'s foam is outside the open water of
     * every other ring, from ring {@code from} on.
     *
     * <p>A convex shape less a convex hole is, edge by edge round the hole, the part of the shape
     * outside that edge and inside every edge before it. Those parts do not overlap, so nothing is drawn
     * twice, and each is convex again for the next hole and for {@link #onSurface}.
     */
    private void outsideHoles(float[] xs, float[] ys, int n, int argb, int owner, int from) {
        for (int h = from; h < BoaPrize.SEGMENTS; h++) {
            if (h == owner || !holeOpen[h]) {
                continue;
            }
            float left = Float.MAX_VALUE;
            float right = -Float.MAX_VALUE;
            float top = Float.MAX_VALUE;
            float bottom = -Float.MAX_VALUE;
            for (int k = 0; k < n; k++) {
                left = Math.min(left, xs[k]);
                right = Math.max(right, xs[k]);
                top = Math.min(top, ys[k]);
                bottom = Math.max(bottom, ys[k]);
            }
            if (right <= holeLeft[h] || left >= holeRight[h] || bottom <= holeTop[h] || top >= holeBottom[h]) {
                continue;
            }
            float[] restX = clearX[h];
            float[] restY = clearY[h];
            System.arraycopy(xs, 0, restX, 0, n);
            System.arraycopy(ys, 0, restY, 0, n);
            int rest = n;
            for (int e = 0; e < RING_SIDES && rest >= 3; e++) {
                float a = holeA[h][e];
                float b = holeB[h][e];
                float c = holeC[h][e];
                boolean anyOut = false;
                boolean anyIn = false;
                for (int k = 0; k < rest; k++) {
                    if (a * restX[k] + b * restY[k] + c < 0.0F) {
                        anyOut = true;
                    } else {
                        anyIn = true;
                    }
                }
                if (!anyOut) {
                    continue;
                }
                if (!anyIn) {
                    // All of what is left is outside this edge, so outside the hole.
                    outsideHoles(restX, restY, rest, argb, owner, h + 1);
                    return;
                }
                int kept = cut(restX, restY, rest, -a, -b, -c, keptX[h], keptY[h]);
                outsideHoles(keptX[h], keptY[h], kept, argb, owner, h + 1);
                rest = cut(restX, restY, rest, a, b, c, keptX[h], keptY[h]);
                System.arraycopy(keptX[h], 0, restX, 0, rest);
                System.arraycopy(keptY[h], 0, restY, 0, rest);
            }
            // Whatever is still left is inside the hole.
            return;
        }
        onSurface(xs, ys, n, argb, 0);
    }

    /** How far out along {@code angle} a superellipse with these half-widths reaches. */
    private static float superRadius(double angle, float across, float along, double power) {
        double x = Math.abs(Math.cos(angle)) / across;
        double y = Math.abs(Math.sin(angle)) / along;
        return (float) (1.0 / Math.pow(Math.pow(x, power) + Math.pow(y, power), 1.0 / power));
    }

    /** How much bigger segment {@code i}'s ring is than a body segment's: the head is the bigger block. */
    private float wakeScale(int i) {
        return i == HEAD ? art.head().radius() / Math.max(0.01F, art.body().radius()) : 1.0F;
    }

    /**
     * True for a face the GUI will not draw: its texture rectangle lands on the screen mirror image,
     * and {@code GUI_TEXTURED} culls a quad whose winding a mirror has reversed.
     *
     * <p>Every inside wall of a model is one of these, and there are as many of them as there are
     * faces you can see. They used to be drawn anyway - projected, sorted, inked eight or sixteen times
     * over and handed to the GUI, which culled every copy on the graphics card. Nothing about the
     * picture depends on them, and the offline renderer culls them the same way, so the frame it draws
     * is the same frame to the pixel; there is simply a third less of it to build and to send.
     */
    private static boolean culled(ModelProjection.Face f) {
        return f.ux * f.vy - f.uy * f.vx < 0.0F;
    }

    /** One model face, one quad, with the affine that maps its texture rectangle onto the screen. */
    private void face(ModelProjection.Face f, BoaTex tex, int argb, float dx, float dy) {
        float ux = f.ux * SEAM_BLEED;
        float uy = f.uy * SEAM_BLEED;
        float vx = f.vx * SEAM_BLEED;
        float vy = f.vy * SEAM_BLEED;
        float ox = f.ox - (ux - f.ux) * 0.5F - (vx - f.vx) * 0.5F + dx;
        float oy = f.oy - (uy - f.uy) * 0.5F - (vy - f.vy) * 0.5F + dy;
        quad(f.tier, tex, f.u0, f.v0, f.uw, f.vh, ux / f.uw, uy / f.uw, vx / f.vh, vy / f.vh, ox, oy,
                argb);
    }

    // -------------------------------------------------------- cut at the water

    /** Corners of the piece being cut, and the room to cut it in. */
    private final float[] cutPX = new float[CUT];
    private final float[] cutPY = new float[CUT];
    private final float[] cutQX = new float[CUT];
    private final float[] cutQY = new float[CUT];

    /**
     * One quad belonging to segment {@code tier}, with nothing below that segment's waterline.
     *
     * <p>A body under water is not drawn at all. Until 2026-09-17 it was drawn and then painted over
     * with a guess at the water in front of it - deep colour and streaks - which is only ever as good
     * as the guess: it missed the mist and anything else already lying on the water, the block's own
     * ink line showed through the murk, and where one segment's patch reached over a neighbour the
     * two levels of water crossed in plain sight (the user, 2026-09-17: "fix the water levels of each
     * boa segments overlapping with eachother").
     *
     * <p>The quad is a parallelogram on screen, so cutting it at a line leaves a convex piece of four
     * or five corners carrying the same texels - see {@link BoaDrawList#texPoly}.
     */
    private void quad(int tier, BoaTex tex, int u0, int v0, int uw, int vh,
                      float m00, float m01, float m10, float m11, float m20, float m21, int argb) {
        int lines = tier >= 0 && tier < BoaPrize.SEGMENTS ? clipCount[tier] : 0;
        if (lines == 0) {
            out.quad(tex, u0, v0, uw, vh, m00, m01, m10, m11, m20, m21, argb);
            return;
        }
        float ux = m00 * uw;
        float uy = m01 * uw;
        float vx = m10 * vh;
        float vy = m11 * vh;
        cutPX[0] = m20;
        cutPY[0] = m21;
        cutPX[1] = m20 + ux;
        cutPY[1] = m21 + uy;
        cutPX[2] = m20 + ux + vx;
        cutPY[2] = m21 + uy + vy;
        cutPX[3] = m20 + vx;
        cutPY[3] = m21 + vy;
        if (above(tier, lines, cutPX, cutPY, 4)) {
            // All of it is above the water: the quad the GUI knows how to draw, mirror image or not.
            out.quad(tex, u0, v0, uw, vh, m00, m01, m10, m11, m20, m21, argb);
            return;
        }
        if (ux * vy - uy * vx < 0.0F) {
            // A mirror-image quad, which the GUI culls: it is not drawn here either, and it cannot be
            // left to the cull, because a cut piece is wound the way the GUI wants whichever way the
            // quad it came from was.
            return;
        }
        int n = 4;
        float[] inX = cutPX;
        float[] inY = cutPY;
        float[] toX = cutQX;
        float[] toY = cutQY;
        for (int k = 0; k < lines && n >= 3; k++) {
            n = cut(inX, inY, n, clipA[tier][k], clipB[tier][k], clipC[tier][k], toX, toY);
            float[] swapX = inX;
            float[] swapY = inY;
            inX = toX;
            inY = toY;
            toX = swapX;
            toY = swapY;
        }
        for (int k = 1; k + 1 < n; k += 2) {
            int last = Math.min(k + 2, n - 1);
            out.texPoly(tex, u0, v0, uw, vh, m00, m01, m10, m11, m20, m21,
                    inX[0], inY[0], inX[k], inY[k], inX[k + 1], inY[k + 1], inX[last], inY[last], argb);
        }
    }

    /** True when every one of {@code n} corners is above segment {@code tier}'s waterline. */
    private boolean above(int tier, int lines, float[] xs, float[] ys, int n) {
        for (int k = 0; k < lines; k++) {
            float a = clipA[tier][k];
            float b = clipB[tier][k];
            float c = clipC[tier][k];
            for (int i = 0; i < n; i++) {
                if (a * xs[i] + b * ys[i] + c < 0.0F) {
                    return false;
                }
            }
        }
        return true;
    }

    /** A flat shape belonging to segment {@code tier}, with nothing below that segment's waterline. */
    private void poly(int tier, float ax, float ay, float bx, float by, float cx, float cy,
                      float dx, float dy, int argb) {
        int lines = tier >= 0 && tier < BoaPrize.SEGMENTS ? clipCount[tier] : 0;
        if (lines == 0) {
            out.poly(ax, ay, bx, by, cx, cy, dx, dy, argb);
            return;
        }
        cutPX[0] = ax;
        cutPY[0] = ay;
        cutPX[1] = bx;
        cutPY[1] = by;
        cutPX[2] = cx;
        cutPY[2] = cy;
        cutPX[3] = dx;
        cutPY[3] = dy;
        int n = 4;
        float[] inX = cutPX;
        float[] inY = cutPY;
        float[] toX = cutQX;
        float[] toY = cutQY;
        for (int k = 0; k < lines && n >= 3; k++) {
            n = cut(inX, inY, n, clipA[tier][k], clipB[tier][k], clipC[tier][k], toX, toY);
            float[] swapX = inX;
            float[] swapY = inY;
            inX = toX;
            inY = toY;
            toX = swapX;
            toY = swapY;
        }
        shape(inX, inY, n, argb);
    }

    // ================================================================= the ink

    /**
     * The directions a face turned nearly edge on is inked at: twice the eight every face gets, so its
     * squashed texel columns overlap their neighbours' copies.
     */
    private static final int OUTLINE_FINE = 16;

    /** A face gets the in-between directions once its texels are narrower than this many eight-way gaps. */
    private static final float SQUASHED = 1.25F;

    /** Where the solid band takes over from the copies, in sixteen-way gaps: all of it below, none above. */
    private static final float BAND_FROM = 0.6F;
    private static final float BAND_TO = 1.3F;

    /** Each face's texel width this frame. */
    private float[] texelPitch = new float[64];

    /** Where each skin is painted inside each face rectangle, measured once. */
    private final java.util.Map<BoaTex, java.util.Map<Long, float[]>> painted =
            new java.util.EnumMap<>(BoaTex.class);

    /**
     * The ink line round everything in {@link #faces}: the silhouette drawn flat dark, pushed out
     * round a circle of {@code radius} pixels, at {@code (dx, dy)}.
     *
     * <p>A face turned nearly edge on has its texels squashed into columns a pixel or two wide, and
     * eight copies of a column that thin do not reach each other: the line round a segment or a drop
     * turning away came apart into a comb of loose dark strokes at its edges and corners (the user,
     * 2026-09-17: "the cel shading effect is a little buggy at some corners and edges ... such as the
     * displayed drops from the titanoboa animation"). Those faces are inked at sixteen directions, and
     * past a certain squash as a solid band over where they are painted. The totem's ink does the same,
     * in its own code.
     *
     * @param itemSkin the skin every face reads, or null for each face's own
     */
    private void inkFaces(float radius, float dx, float dy, BoaTex itemSkin) {
        float coarse = 2.0F * radius * (float) Math.sin(Math.PI / OUTLINE_STEPS);
        float fine = 2.0F * radius * (float) Math.sin(Math.PI / OUTLINE_FINE);
        int n = faces.size();
        if (texelPitch.length < n) {
            texelPitch = new float[n * 2];
        }
        for (int k = 0; k < n; k++) {
            texelPitch[k] = culled(faces.get(k)) ? -1.0F : texelPitch(faces.get(k));
        }
        for (int i = 0; i < OUTLINE_FINE; i++) {
            boolean between = i % 2 == 1;
            double a = i * 2.0 * Math.PI / OUTLINE_FINE;
            float ox = dx + (float) Math.cos(a) * radius;
            float oy = dy + (float) Math.sin(a) * radius;
            for (int k = 0; k < n; k++) {
                ModelProjection.Face f = faces.get(k);
                float pitch = texelPitch[k];
                if (pitch < 0.0F || (between && pitch >= coarse * SQUASHED)) {
                    continue;
                }
                float faded = f.tier < BoaPrize.SEGMENTS ? segFade[f.tier] * segShow[f.tier] : 1.0F;
                BoaTex tex = itemSkin != null ? itemSkin : texFor(f);
                face(f, tex, withAlpha(INK, faded), ox, oy);
                float band = 1.0F - smoothstep(fine * BAND_FROM, fine * BAND_TO, pitch);
                if (band > 0.004F) {
                    inkBand(f, tex, fine * 1.1F, faded * band, ox, oy);
                }
            }
        }
    }

    /** How wide one texel of a face comes out on the screen, across whichever way it is narrower. */
    private static float texelPitch(ModelProjection.Face f) {
        float det = Math.abs(f.ux * f.vy - f.uy * f.vx);
        float u = (float) Math.hypot(f.ux, f.uy);
        float v = (float) Math.hypot(f.vx, f.vy);
        return Math.min(det / Math.max(1.0E-4F, v) / Math.max(1, f.uw),
                det / Math.max(1.0E-4F, u) / Math.max(1, f.vh));
    }

    private static float smoothstep(float from, float to, float value) {
        float k = clamp01((value - from) / Math.max(1.0E-4F, to - from));
        return k * k * (3.0F - 2.0F * k);
    }

    /**
     * Solid ink over the painted part of a face that is all but edge on, grown straight out from its
     * long edges to at least {@code thickness} pixels - never along them, which would stretch a spike
     * off a corner.
     */
    private void inkBand(ModelProjection.Face f, BoaTex tex, float thickness, float alpha, float dx, float dy) {
        if (f.ux * f.vy - f.uy * f.vx < 0.0F) {
            // A mirror-image face, which the GUI culls: it never had a line of its own.
            return;
        }
        float[] box = paintedBox(tex, f);
        if (box == null) {
            return;
        }
        float ux = f.ux * SEAM_BLEED;
        float uy = f.uy * SEAM_BLEED;
        float vx = f.vx * SEAM_BLEED;
        float vy = f.vy * SEAM_BLEED;
        float ox = f.ox - (ux - f.ux) * 0.5F - (vx - f.vx) * 0.5F + dx;
        float oy = f.oy - (uy - f.uy) * 0.5F - (vy - f.vy) * 0.5F + dy;
        float bx = ox + ux * box[0] + vx * box[1];
        float by = oy + uy * box[0] + vy * box[1];
        float ax = ux * (box[2] - box[0]);
        float ay = uy * (box[2] - box[0]);
        float cx = vx * (box[3] - box[1]);
        float cy = vy * (box[3] - box[1]);

        float det = ax * cy - ay * cx;
        float lc = (float) Math.hypot(cx, cy);
        float across = Math.abs(det) / Math.max(1.0E-4F, lc);
        if (across < thickness && lc > 1.0E-4F) {
            float nx = -cy / lc;
            float ny = cx / lc;
            if (nx * ax + ny * ay < 0.0F) {
                nx = -nx;
                ny = -ny;
            }
            float grow = thickness - across;
            ax += nx * grow;
            ay += ny * grow;
            bx -= nx * grow * 0.5F;
            by -= ny * grow * 0.5F;
        }
        det = ax * cy - ay * cx;
        float la = (float) Math.hypot(ax, ay);
        float along = Math.abs(det) / Math.max(1.0E-4F, la);
        if (along < thickness && la > 1.0E-4F) {
            float nx = -ay / la;
            float ny = ax / la;
            if (nx * cx + ny * cy < 0.0F) {
                nx = -nx;
                ny = -ny;
            }
            float grow = thickness - along;
            cx += nx * grow;
            cy += ny * grow;
            bx -= nx * grow * 0.5F;
            by -= ny * grow * 0.5F;
        }
        poly(f.tier, bx, by, bx + ax, by + ay, bx + ax + cx, by + ay + cy, bx + cx, by + cy,
                withAlpha(INK, alpha * box[4]));
    }

    /**
     * Where a skin is painted inside a face's rectangle: {u0, v0, u1, v1} as fractions of it and the
     * most opaque texel in it, or null when nothing is.
     */
    private float[] paintedBox(BoaTex tex, ModelProjection.Face f) {
        java.awt.image.BufferedImage image = art.image(tex);
        if (image == null) {
            return null;
        }
        java.util.Map<Long, float[]> boxes = painted.computeIfAbsent(tex, k -> new java.util.HashMap<>());
        long key = ((long) (f.u0 & 0xFFFF) << 48) | ((long) (f.v0 & 0xFFFF) << 32)
                | ((long) (f.uw & 0xFFFF) << 16) | (f.vh & 0xFFFF);
        float[] box = boxes.get(key);
        if (box == null) {
            box = measurePainted(image, f.u0, f.v0, f.uw, f.vh);
            boxes.put(key, box);
        }
        return box.length == 0 ? null : box;
    }

    private static float[] measurePainted(java.awt.image.BufferedImage image, int u0, int v0, int uw, int vh) {
        int minU = Integer.MAX_VALUE;
        int minV = Integer.MAX_VALUE;
        int maxU = -1;
        int maxV = -1;
        int most = 0;
        for (int y = Math.max(0, v0); y < Math.min(image.getHeight(), v0 + vh); y++) {
            for (int x = Math.max(0, u0); x < Math.min(image.getWidth(), u0 + uw); x++) {
                int a = (image.getRGB(x, y) >>> 24) & 0xFF;
                if (a <= 12) {
                    continue;
                }
                minU = Math.min(minU, x);
                maxU = Math.max(maxU, x);
                minV = Math.min(minV, y);
                maxV = Math.max(maxV, y);
                most = Math.max(most, a);
            }
        }
        if (maxU < 0 || uw <= 0 || vh <= 0) {
            return new float[0];
        }
        return new float[]{(minU - u0) / (float) uw, (minV - v0) / (float) vh,
                (maxU + 1 - u0) / (float) uw, (maxV + 1 - v0) / (float) vh, most / 255.0F};
    }

    // =============================================================== effects

    /**
     * What happens on the water, before the snake: a miss going in, and the snake going under. The
     * round lands further along the line of sight than the segment it was aimed at, so its splash is
     * drawn here with the snake in front of it - and so is whatever of the ripples is behind a block.
     * The rest of the ripples come after the snake, in {@link #effectsInFront}.
     */
    private void effectsBehind() {
        surface = BEHIND;
        surfaceEffects();
        surface = IN_FRONT;
    }

    /** Whatever of the ripples on the water is in front of the snake. Drawn straight after it. */
    private void effectsInFront() {
        surface = IN_FRONT;
        surfaceEffects();
    }

    private void surfaceEffects() {
        for (Event e : d.events()) {
            float since = t - e.time();
            if (since < 0.0F) {
                continue;
            }
            if (e.kind() == Kind.MISS) {
                splash(e, since);
            } else if (e.kind() == Kind.DIVE) {
                diveRipples(e, since);
            }
        }
    }

    /** Everything that follows from something that happened, as a function of how long ago. */
    private void effects() {
        for (Event e : d.events()) {
            float since = t - e.time();
            if (since < 0.0F) {
                continue;
            }
            switch (e.kind()) {
                case SHOT -> {
                    float flash = e.near() ? 0.16F : 0.1F;
                    if (since < flash) {
                        out.fill(lensX - lensR, lensY - lensR, lensX + lensR, lensY + lensR,
                                withAlpha(0xFFFFF4D8, (e.near() ? 0.7F : 0.5F) * (1.0F - since / flash)));
                    }
                }
                case HIT -> impact(e, since);
                case EVAPORATE -> evaporate(e, since);
                case EMPTY -> {
                    if (since < 1.9F) {
                        segmentAt(e.time(), e.segment());
                        smoke(px, py, pz, e.seed(), since, 0, 6, 1.7F, 0xFFB9C2C0, 0.0F);
                    }
                }
                case GLINT -> {
                    if (since < 0.45F) {
                        itemSpot(e);
                        float tw = (float) Math.sin(since / 0.45F * Math.PI);
                        float s = unit * 0.7F * tw;
                        out.sprite(BoaTex.SPARK, 32, 32, screenX(px), screenY(py + 0.1F, pz), s, s,
                                since * 3.0F, withAlpha(0xFFFFFFFF, tw));
                    }
                }
                case POP -> {
                    if (since < 0.6F) {
                        itemSpot(e);
                        float k = since / 0.6F;
                        float ring = unit * (0.4F + 2.6F * easeOut(k));
                        int tint = art.tint(e.segment() == HEAD ? d.headItem() : d.fourthItem());
                        out.sprite(BoaTex.RING, 256, 256, screenX(px), screenY(py, pz), ring, ring,
                                0.0F, withAlpha(tint, 1.0F - k));
                        sparks(screenX(px), screenY(py, pz), e.seed(), 10, unit * 2.2F, since, 0.6F,
                                tint);
                    }
                }
                case EXPLODE -> explode(e, since);
                default -> {
                }
            }
        }
    }

    /**
     * The water closing over the snake as it goes: where each segment breaks the surface, a swirl of
     * foam that spreads and fades, the head's with a little water thrown up.
     */
    private void diveRipples(Event e, float since) {
        for (int i = d.run().hits(); i < BoaPrize.SEGMENTS; i++) {
            float at = diveLag(e, i) + 0.3F * diveTime(e);
            float s = since - at;
            if (s < 0.0F || s > 1.8F) {
                continue;
            }
            segmentAt(e.time() + at, i);
            float x = px;
            float z = pz;
            if (i == HEAD) {
                waterSplash(x, z, e.seed() + i, s, e.near() ? 0.85F : 0.55F, IN_FRONT);
            }
            for (int ring = 0; ring < 2; ring++) {
                float k = clamp01((s - ring * 0.3F) / 1.5F);
                if (k <= 0.0F || k >= 1.0F) {
                    continue;
                }
                float rw = (0.5F + 1.3F * easeOut(k)) * (i == HEAD ? 1.0F : 0.8F);
                float a = (1.0F - k) * (1.0F - k) * (ring == 0 ? 0.6F : 0.38F);
                ripple(x, z, rw, withAlpha(0xFFFFFFFF, a));
            }
        }
    }

    /**
     * A round ripple lying on the water, {@code width} model units across: a wavy ring of foam,
     * brighter along its inner edge. Laid in pieces and put in front of the snake or behind it like
     * the foam round the segments - see {@link #surface} - so a splash spreading past a block goes
     * behind it and comes out in front of it along the block's edge.
     */
    private void ripple(float x, float z, float width, int argb) {
        float r = 0.5F * width * unit;
        if (r < 0.5F || (argb >>> 24) < 2) {
            return;
        }
        float ox = screenX(x);
        float oy = screenY(0.0F, z);
        int bright = argb;
        int soft = (argb & 0xFF000000) | 0x00BFE0DE;
        for (int k = 0; k < RING_SIDES; k++) {
            double a0 = k * 2.0 * Math.PI / RING_SIDES;
            double a1 = (k + 1) * 2.0 * Math.PI / RING_SIDES;
            float in0 = r * (0.817F + 0.030F * (float) Math.sin(a0 * 8.0 + 1.1));
            float in1 = r * (0.817F + 0.030F * (float) Math.sin(a1 * 8.0 + 1.1));
            float mid0 = in0 + r * 0.075F;
            float mid1 = in1 + r * 0.075F;
            float out0 = r * (0.965F + 0.035F * (float) Math.sin(a0 * 11.0));
            float out1 = r * (0.965F + 0.035F * (float) Math.sin(a1 * 11.0));
            ripplePiece(ox, oy, a0, a1, in0, in1, mid0, mid1, bright);
            ripplePiece(ox, oy, a0, a1, mid0, mid1, out0, out1, soft);
        }
    }

    private void ripplePiece(float ox, float oy, double a0, double a1, float in0, float in1,
                             float out0, float out1, int argb) {
        float ca0 = (float) Math.cos(a0);
        float sa0 = (float) Math.sin(a0) * SURFACE_SQUASH;
        float ca1 = (float) Math.cos(a1);
        float sa1 = (float) Math.sin(a1) * SURFACE_SQUASH;
        pieceX[0] = ox + ca0 * in0;
        pieceY[0] = oy + sa0 * in0;
        pieceX[1] = ox + ca0 * out0;
        pieceY[1] = oy + sa0 * out0;
        pieceX[2] = ox + ca1 * out1;
        pieceY[2] = oy + sa1 * out1;
        pieceX[3] = ox + ca1 * in1;
        pieceY[3] = oy + sa1 * in1;
        onSurface(pieceX, pieceY, 4, argb, 0);
    }

    /** Where a segment was at a given moment of the run. */
    private void segmentAt(float when, int segment) {
        float sceneWhen = d.sceneClockAt(when);
        segment(Math.max(0, Math.min(BoaPrize.SEGMENTS - 1, segment)), sceneWhen);
    }

    /**
     * The instant a round goes into a segment: a flash of heat at the spot, streaks of it thrown out,
     * and a shockwave that grows with every segment.
     */
    private void impact(Event e, float since) {
        if (since >= 0.3F) {
            return;
        }
        segmentAt(e.time(), e.segment());
        float sx = screenX(px);
        float sy = screenY(py, pz);
        float k = since / 0.3F;
        float stage = Math.min(3, e.segment()) / 3.0F;
        float ring = unit * (0.3F + 1.6F * easeOut(k)) * (1.0F + 0.25F * e.segment());
        out.sprite(BoaTex.RING, 256, 256, sx, sy, ring, ring, 0.0F, withAlpha(0xFFFF8A6A, 1.0F - k));
        if (since < 0.16F) {
            float f = since / 0.16F;
            float glow = unit * (0.9F + 0.7F * f) * (1.0F + 0.3F * stage);
            out.sprite(BoaTex.GLOW, 256, 256, sx, sy, glow, glow, 0.0F,
                    withAlpha(0xFFFFE2B0, 0.9F * (1.0F - f) * (1.0F - f)));
        }
        if (since < 0.2F) {
            float f = since / 0.2F;
            int streaks = 8 + 2 * Math.round(3 * stage);
            for (int i = 0; i < streaks; i++) {
                double a = (i + 0.5F * hash(e.seed(), i + 300)) * Math.PI * 2.0 / streaks;
                float reach = unit * (0.55F + 0.35F * hash(e.seed(), i + 320)) * (1.0F + 0.4F * stage);
                float r0 = reach * (0.15F + 0.85F * easeOut(f));
                float r1 = r0 + unit * 0.30F * (1.0F - f);
                float ca = (float) Math.cos(a);
                float sa = (float) Math.sin(a);
                out.line(sx + ca * r0, sy + sa * r0, sx + ca * r1, sy + sa * r1,
                        Math.max(1.0F, unit * 0.04F * (1.0F - f)),
                        withAlpha(lerpColor(0xFFFFF4D0, 0xFFFF7A3A, f), 1.0F - f * f));
            }
        }
    }

    /** A segment boiling away: chunks of it thrown out, and smoke off where it was. */
    private void evaporate(Event e, float since) {
        if (since > 2.0F) {
            return;
        }
        segmentAt(e.time(), e.segment());
        float ox = px;
        float oy = py;
        float oz = pz;
        BoaTex tex = e.segment() == BoaPrize.SEGMENTS - 1 ? BoaTex.HEAD : BoaTex.BODY;
        // Every segment goes harder than the one before it: more of it, flung further, more smoke.
        int stage = Math.min(3, e.segment());
        smoke(ox, oy, oz, e.seed(), since, 5 + stage, 3 + stage, 1.4F, 0xFFE4EAEA, 0.75F);
        debris(tex, ox, oy, oz, e.seed(), 16 + 5 * stage, 1.5F + 0.25F * stage, since, 1.0F);
    }

    /**
     * Chunks of a segment, thrown out of it: little blocks of its own skin, inked like the snake is,
     * tumbling end over end - each one thinning as it turns edge on and catching the light as it
     * comes face on - glowing from the hit for a moment, falling, and dropping into the water with a
     * ripple where each goes in.
     *
     * @param life how long a chunk still in the air is kept for at most
     */
    private void debris(BoaTex tex, float ox, float oy, float oz, int seed, int count, float speed,
                        float since, float life) {
        final float gravity = 5.2F;
        for (int s = 0; s < count; s++) {
            float h0 = hash(seed, s * 5);
            float a = hash(seed, s * 5 + 1) * (float) Math.PI * 2;
            float vy = speed * (0.55F + 1.0F * hash(seed, s * 5 + 2));
            float vh = speed * (0.30F + 0.70F * hash(seed, s * 5 + 3));
            float spin = (hash(seed, s * 5 + 4) - 0.5F) * 16.0F;
            float height = Math.max(0.02F, oy + 0.1F);
            // When it reaches the water, and where.
            float landAt = (vy + (float) Math.sqrt(vy * vy + 2.0F * gravity * height)) / gravity;
            float lifeS = life * (0.85F + 0.3F * h0);
            float x = ox + (float) Math.cos(a) * vh * Math.min(since, landAt);
            float z = oz + (float) Math.sin(a) * vh * 0.55F * Math.min(since, landAt);
            if (since < landAt) {
                if (since > lifeS) {
                    continue;
                }
                float y = oy + vy * since - 0.5F * gravity * since * since;
                float size = unit * (0.07F + 0.07F * h0);
                // Tumbling on two axes: thin when edge on, full when face on.
                float flip = h0 * 6.0F + since * (7.0F + 8.0F * hash(seed, s * 5 + 6));
                float roll = hash(seed, s * 5 + 7) * 6.0F + since * (5.0F + 6.0F * h0);
                float faceOn = Math.abs((float) Math.cos(flip));
                float w = size * Math.max(0.22F, faceOn);
                float h = size * Math.max(0.35F, Math.abs((float) Math.cos(roll)));
                float fade = 1.0F - clamp01((since - lifeS * 0.8F) / (lifeS * 0.2F));
                float rot = spin * since + a;
                float sx = screenX(x);
                float sy = screenY(y, z);
                float ink = Math.max(1.0F, size * 0.22F);
                out.region(BoaTex.WHITE, 0, 0, 4, 4, sx, sy, w + ink, h + ink, rot, withAlpha(INK, fade));
                int lit = shade(lerpColor(bd.cool, bd.warm, 0.35F + 0.65F * faceOn), 0.75F + 0.45F * faceOn);
                // Still hot from the hit for the first moment of the flight.
                float hot = 1.0F - clamp01(since / 0.2F);
                lit = lerpColor(lit, 0xFFFF6A3A, 0.75F * hot);
                int u0 = 8 + (s * 3) % 6;
                int v0 = 8 + (s * 5) % 6;
                out.region(tex, u0, v0, 2, 2, sx, sy, w, h, rot, withAlpha(lit, fade));
            } else {
                float after = since - landAt;
                if (after > 0.55F || landAt > lifeS) {
                    continue;
                }
                // Into the water: a ring spreading from where it went in, and a drop thrown up.
                float k = after / 0.55F;
                ripple(x, z, 0.10F + 0.34F * easeOut(k), withAlpha(0xFFFFFFFF, 0.75F * (1.0F - k) * (1.0F - k)));
                if (after < 0.22F) {
                    float up = 0.16F * (after / 0.22F) * (1.0F - after / 0.22F) * 4.0F;
                    float drop = unit * 0.035F;
                    out.sprite(BoaTex.DISC, 64, 64, screenX(x), screenY(up, z), drop, drop, 0.0F,
                            withAlpha(0xFFEAF6F5, 1.0F - after / 0.22F));
                }
            }
        }
    }

    /**
     * Smoke off something that has just gone: a burst of puffs thrown out from the spot, then a column
     * of them rising after it - each one swelling as it climbs, turning slowly, drifting on the air,
     * going from the colour of the heat to grey and shrinking into itself as it thins away.
     *
     * @param burst  puffs in the burst, thrown out round the spot at once
     * @param column puffs in the column, one after another
     * @param life   how long a puff in the column lasts
     * @param heat   how much of the heat it starts out lit by, 0 to 1
     */
    private void smoke(float x, float y, float z, int seed, float since, int burst, int column,
                       float life, int tint, float heat) {
        // The column first, oldest first, so every newer puff is drawn over the one above it.
        for (int i = 0; i < column; i++) {
            float start = 0.05F + i * 0.085F;
            float lifeI = life * (0.8F + 0.35F * hash(seed, i + 40));
            float k = (since - start) / lifeI;
            if (k <= 0.0F || k >= 1.0F) {
                continue;
            }
            float drift = (hash(seed, i + 41) - 0.5F) * 0.40F - 0.30F * k;
            float wx = x + drift;
            float wy = y + 0.12F + 1.05F * easeOut(k) + 0.1F * i / Math.max(1, column);
            float grow = 0.30F + 0.72F * easeOut(k) * (0.85F + 0.3F * hash(seed, i + 42));
            // Shrinking into itself over the last of it, rather than only going transparent.
            float size = unit * grow * (1.0F - 0.3F * clamp01((k - 0.65F) / 0.35F));
            float rot = hash(seed, i + 43) * 6.2832F + (hash(seed, i + 44) - 0.5F) * 1.4F * k;
            float alpha = clamp01(k * 7.0F) * (1.0F - easeInOut(clamp01((k - 0.5F) / 0.5F))) * 0.9F;
            int colour = puffColour(tint, heat, k);
            out.sprite(BoaTex.smoke(i + seed), 128, 128, screenX(wx), screenY(wy, z), size, size, rot,
                    withAlpha(colour, alpha));
        }
        // The burst over it: a ring of puffs thrown out from the spot, hardest first.
        for (int i = 0; i < burst; i++) {
            float lifeI = 0.6F + 0.3F * hash(seed, i + 60);
            float k = since / lifeI;
            if (k >= 1.0F) {
                continue;
            }
            // Out and up, never down: a puff thrown below the spot would be smoke under the water.
            double a = Math.PI * (-0.12 + 1.24 * (i + 0.6F * hash(seed, i + 61)) / burst);
            float reach = (0.42F + 0.28F * hash(seed, i + 62)) * easeOut(k);
            float wx = x + (float) Math.cos(a) * reach;
            float wy = Math.max(0.08F, y + (float) Math.sin(a) * reach * 0.7F) + 0.25F * k;
            float size = unit * (0.18F + 0.36F * easeOut(k)) * (1.0F - 0.35F * clamp01((k - 0.6F) / 0.4F));
            float rot = (float) a + k * 0.8F;
            float alpha = clamp01(k * 12.0F) * (1.0F - easeInOut(clamp01((k - 0.35F) / 0.65F)));
            int colour = puffColour(tint, heat, k * 0.7F);
            out.sprite(BoaTex.smoke(i * 3 + seed + 1), 128, 128, screenX(wx), screenY(wy, z), size, size,
                    rot, withAlpha(colour, alpha));
        }
    }

    /** A puff's colour {@code k} of the way through its life: lit by the heat, cooling to its own grey. */
    private static int puffColour(int tint, float heat, float k) {
        int hot = lerpColor(tint, 0xFFFFB27A, heat);
        int cooled = lerpColor(hot, tint, clamp01(k * 3.0F));
        return shade(cooled, 1.0F - 0.22F * clamp01((k - 0.4F) / 0.6F));
    }

    private void sparks(float sx, float sy, int seed, int count, float reach, float since,
                        float life, int tint) {
        float k = clamp01(since / life);
        for (int i = 0; i < count; i++) {
            float a = hash(seed, i + 70) * (float) Math.PI * 2;
            float r = reach * (0.3F + 0.7F * hash(seed, i + 90)) * easeOut(k);
            float s = unit * 0.28F * (1.0F - k);
            out.sprite(BoaTex.SPARK, 32, 32, sx + (float) Math.cos(a) * r, sy + (float) Math.sin(a) * r,
                    s, s, a, withAlpha(tint, 1.0F - k));
        }
    }

    /**
     * A miss: the round going into the water exactly where the crosshair had the segment - down the
     * line of sight to the surface, just behind where the snake was before it got out of the way.
     */
    private void splash(Event e, float since) {
        if (since > SPLASH_LIFE) {
            return;
        }
        steady = true;
        segmentAt(e.time(), e.segment());
        steady = false;
        float x = px + (hash(e.seed(), 5) - 0.5F) * 0.06F;
        float z = pz + py * cp / sp;
        waterSplash(x, z, e.seed(), since, 1.0F, BEHIND);
    }

    /** How long anything of a splash is left, the last of its rings included. */
    private static final float SPLASH_LIFE = 1.45F;

    /** How hard thrown water falls back, in model units a second a second. Snappier than the debris. */
    private static final float SPLASH_GRAVITY = 9.0F;

    /** How tall the column thrown up out of a full-size splash gets, and how wide it is at the water. */
    private static final float COLUMN_HEIGHT = 0.72F;
    private static final float COLUMN_WIDTH = 0.11F;

    /** Jets in the crown round the hole the round punched, and drops of spray thrown out of it. */
    private static final int CROWN_JETS = 18;
    private static final int SPRAY_DROPS = 22;

    /**
     * Water thrown up where something went in, falling back, and rings spreading from it.
     *
     * <p>Rebuilt 2026-09-17 (the user: "don't make it a still png rather effects that make it look like
     * realistic water"). It was one splash picture that grew and faded with a few dots over it. Now it
     * is the water itself, all of it worked out from how long ago the round went in:
     *
     * <ul>
     *   <li>a flash where it breaks the surface;</li>
     *   <li>a <b>crown</b> - a ring of thin jets thrown up and outward round the hole, joined by a thin
     *       sheet while it stands, each jet's tip carrying on as a drop once the sheet breaks - the far
     *       half behind the column and the near half in front of it;</li>
     *   <li>the <b>column</b> the hole closes into, shooting up, thinning, and falling back in on
     *       itself with a drop on top;</li>
     *   <li><b>spray</b>, flung in arcs and streaked along the way it is going, each drop putting a
     *       ring of its own on the water where it comes down;</li>
     *   <li>a breath of <b>mist</b> hanging over it, a <b>patch of foam</b> spreading on the surface,
     *       and the rings going out from it.</li>
     * </ul>
     *
     * <p>Everything thrown up is lit with the backdrop's own water colours, so it is the same water in
     * the moonlight as in the fog.
     *
     * @param thrownIn the go the water thrown up is drawn in: behind the snake for a miss landing past
     *                 it, in front of it for the snake's own head going under. Everything lying on the
     *                 water is laid in both, like the rest of the surface.
     */
    private void waterSplash(float x, float z, int seed, float since, float size, int thrownIn) {
        boolean thrown = surface == thrownIn;
        int water = lerpColor(bd.waterLight, 0xFFFFFFFF, 0.55F);
        int bright = lerpColor(bd.glint, 0xFFFFFFFF, 0.6F);

        // On the water: foam spreading from the hole, rings going out, and a ring where each drop falls.
        float patch = clamp01(since / 0.35F);
        float patchFade = 1.0F - clamp01((since - 0.15F) / 0.9F);
        if (patchFade > 0.0F) {
            foamPatch(x, z, size * (0.10F + 0.26F * easeOut(patch)),
                    withAlpha(lerpColor(water, 0xFFFFFFFF, 0.5F), 0.75F * patchFade * patchFade));
        }
        for (int ring = 0; ring < 3; ring++) {
            float k = clamp01((since - ring * 0.13F) / 1.1F);
            if (k <= 0.0F || k >= 1.0F) {
                continue;
            }
            float a = (1.0F - k) * (ring == 0 ? 1.0F : ring == 1 ? 0.65F : 0.4F);
            ripple(x, z, size * (0.35F + (1.5F - 0.25F * ring) * easeOut(k)), withAlpha(0xFFFFFFFF, a));
        }
        sprayRipples(x, z, seed, since, size);

        if (!thrown) {
            return;
        }
        // The flash where it breaks the surface.
        if (since < 0.10F) {
            float k = since / 0.10F;
            float s = unit * size * (0.35F + 0.5F * k);
            out.sprite(BoaTex.GLOW, 256, 256, screenX(x), screenY(0.02F, z), s * 1.6F, s * 0.6F, 0.0F,
                    withAlpha(bright, 0.85F * (1.0F - k)));
        }
        crown(x, z, seed, since, size, water, bright, false);
        column(x, z, seed, since, size, water, bright);
        crown(x, z, seed, since, size, water, bright, true);
        spray(x, z, seed, since, size, water, bright);
        splashMist(x, z, seed, since, size, water);
    }

    /**
     * The crown: a ring of jets thrown up and outward round the hole. The half further from the camera
     * is drawn before the column and the nearer half after it, so the column stands inside the ring.
     */
    private void crown(float x, float z, int seed, float since, float size, int water, int bright,
                       boolean near) {
        if (since > 0.75F) {
            return;
        }
        float spread = size * (0.06F + 0.26F * easeOut(clamp01(since / 0.32F)));
        // The sheet between the jets holds for the first moment and tears.
        float sheet = 1.0F - clamp01((since - 0.05F) / 0.16F);
        for (int j = 0; j < CROWN_JETS; j++) {
            double a0 = (j + 0.4F * hash(seed, 600 + j)) * Math.PI * 2.0 / CROWN_JETS;
            float depth = (float) Math.sin(a0);
            if ((depth > 0.0F) != near) {
                continue;
            }
            float tall = size * (0.20F + 0.20F * hash(seed, 620 + j));
            float launch = (float) Math.sqrt(2.0F * SPLASH_GRAVITY * tall);
            float rise = launch * since - 0.5F * SPLASH_GRAVITY * since * since;
            float lean = size * (0.10F + 0.10F * hash(seed, 640 + j)) * since;
            float bx = x + (float) Math.cos(a0) * spread;
            float bz = z + (float) Math.sin(a0) * spread;
            float tx = x + (float) Math.cos(a0) * (spread + lean);
            float tz = z + (float) Math.sin(a0) * (spread + lean);
            // Until its top turns over it is a jet standing on the water; after, it is a drop falling.
            float peak = launch / SPLASH_GRAVITY;
            float fade = near ? 1.0F : 0.8F;
            if (since < peak * 1.1F && rise > 0.0F) {
                float width = unit * size * 0.045F * (1.0F - 0.6F * since / (peak * 1.1F));
                taper(screenX(bx), screenY(0.0F, bz), screenX(tx), screenY(rise, tz), width,
                        withAlpha(lerpColor(water, bright, 0.3F * (1.0F - depth)), 0.85F * fade));
                if (sheet > 0.0F) {
                    // A thin sheet to the next jet round, while it lasts.
                    double a1 = (j + 1 + 0.4F * hash(seed, 600 + (j + 1) % CROWN_JETS)) * Math.PI * 2.0 / CROWN_JETS;
                    if (((float) Math.sin(a1) > 0.0F) == near) {
                        float tall1 = size * (0.20F + 0.20F * hash(seed, 620 + (j + 1) % CROWN_JETS));
                        float launch1 = (float) Math.sqrt(2.0F * SPLASH_GRAVITY * tall1);
                        float rise1 = Math.max(0.0F, launch1 * since - 0.5F * SPLASH_GRAVITY * since * since);
                        float lean1 = size * (0.10F + 0.10F * hash(seed, 640 + (j + 1) % CROWN_JETS)) * since;
                        float bx1 = x + (float) Math.cos(a1) * spread;
                        float bz1 = z + (float) Math.sin(a1) * spread;
                        float tx1 = x + (float) Math.cos(a1) * (spread + lean1);
                        float tz1 = z + (float) Math.sin(a1) * (spread + lean1);
                        out.poly(screenX(bx), screenY(0.0F, bz), screenX(bx1), screenY(0.0F, bz1),
                                screenX(tx1), screenY(rise1 * 0.8F, tz1), screenX(tx), screenY(rise * 0.8F, tz),
                                withAlpha(water, 0.32F * sheet * fade));
                    }
                }
            } else {
                // Broken off: the tip carrying on as a drop, out and down into the water.
                float fall = Math.max(0.0F, rise);
                if (rise <= -0.02F) {
                    continue;
                }
                float s = unit * size * (0.030F + 0.018F * hash(seed, 660 + j));
                float sx = screenX(tx);
                float sy = screenY(fall, tz);
                float prevRise = launch * (since - 0.03F) - 0.5F * SPLASH_GRAVITY * (since - 0.03F) * (since - 0.03F);
                float lean0 = size * (0.10F + 0.10F * hash(seed, 640 + j)) * (since - 0.03F);
                out.line(screenX(x + (float) Math.cos(a0) * (spread + lean0)),
                        screenY(Math.max(0.0F, prevRise), z + (float) Math.sin(a0) * (spread + lean0)), sx, sy,
                        s * 0.7F, withAlpha(water, 0.55F * fade));
                out.sprite(BoaTex.DISC, 64, 64, sx, sy, s, s, 0.0F, withAlpha(bright, 0.9F * fade));
            }
        }
    }

    /**
     * The column the hole closes into: shooting up out of the middle of the crown, thinning as it
     * goes, and falling back in on itself with a drop riding its top.
     */
    private void column(float x, float z, int seed, float since, float size, int water, int bright) {
        float start = 0.05F;
        float s = since - start;
        if (s <= 0.0F) {
            return;
        }
        float tall = size * COLUMN_HEIGHT * (0.85F + 0.3F * hash(seed, 700));
        float launch = (float) Math.sqrt(2.0F * SPLASH_GRAVITY * tall);
        float top = launch * s - 0.5F * SPLASH_GRAVITY * s * s;
        float peak = launch / SPLASH_GRAVITY;
        if (top <= 0.0F && s > peak) {
            return;
        }
        top = Math.max(0.0F, top);
        // It stands on the water while it rises; once it turns over, its foot drains back into the
        // water after its top, so it comes down as a shrinking stub rather than a post sinking.
        float fallen = s > peak ? clamp01((s - peak) / peak) : 0.0F;
        float foot = top * 0.85F * easeIn(fallen);
        float lean = (hash(seed, 701) - 0.5F) * 0.20F * size * Math.min(1.0F, s / peak);
        float baseW = unit * size * COLUMN_WIDTH * (1.0F - 0.45F * clamp01(s / (peak * 1.6F)));
        float tipW = baseW * 0.35F;
        float alpha = 1.0F - clamp01((fallen - 0.55F) / 0.45F);
        float bx = screenX(x);
        float by = screenY(foot, z);
        float tx = screenX(x + lean);
        float ty = screenY(top, z);
        if (ty < by - 0.5F) {
            out.poly(bx - baseW, by, bx + baseW, by, tx + tipW, ty, tx - tipW, ty, withAlpha(water, 0.92F * alpha));
            // The light running up one side of it.
            out.poly(bx - baseW * 0.15F, by, bx + baseW * 0.55F, by, tx + tipW * 0.5F, ty, tx, ty,
                    withAlpha(bright, 0.55F * alpha));
        }
        // The drop on top, and the ones shed off it as it thins.
        float drop = unit * size * 0.05F * (1.0F - 0.3F * fallen);
        out.sprite(BoaTex.DISC, 64, 64, tx, ty, drop, drop * 1.15F, 0.0F, withAlpha(bright, alpha));
        for (int k = 0; k < 3; k++) {
            float shed = peak * (0.55F + 0.25F * k);
            float after = s - shed;
            if (after <= 0.0F) {
                continue;
            }
            float t0 = shed;
            float from = Math.max(0.0F, launch * t0 - 0.5F * SPLASH_GRAVITY * t0 * t0);
            float side = (hash(seed, 710 + k) - 0.5F) * 0.6F * size;
            float dy = from + (launch - SPLASH_GRAVITY * t0) * 0.3F * after - 0.5F * SPLASH_GRAVITY * after * after;
            if (dy <= 0.0F) {
                continue;
            }
            float dsz = unit * size * 0.028F;
            out.sprite(BoaTex.DISC, 64, 64, screenX(x + lean + side * after), screenY(dy, z), dsz, dsz, 0.0F,
                    withAlpha(bright, 0.85F));
        }
    }

    /** Drops flung out of it in arcs, streaked the way they are going. */
    private void spray(float x, float z, int seed, float since, float size, int water, int bright) {
        for (int i = 0; i < SPRAY_DROPS; i++) {
            float at = 0.01F + 0.09F * hash(seed, 800 + i);
            float s = since - at;
            if (s <= 0.0F) {
                continue;
            }
            double a = hash(seed, 810 + i) * Math.PI * 2.0;
            float reach = size * (0.35F + 0.95F * hash(seed, 820 + i));
            float up = size * (1.4F + 2.2F * hash(seed, 830 + i));
            float y = up * s - 0.5F * SPLASH_GRAVITY * s * s;
            if (y <= 0.0F) {
                continue;
            }
            float wx = x + (float) Math.cos(a) * reach * s;
            float wz = z + (float) Math.sin(a) * reach * s * 0.6F;
            float p = s - 0.035F;
            float py0 = Math.max(0.0F, up * p - 0.5F * SPLASH_GRAVITY * p * p);
            float px0 = x + (float) Math.cos(a) * reach * Math.max(0.0F, p);
            float pz0 = z + (float) Math.sin(a) * reach * Math.max(0.0F, p) * 0.6F;
            float sz = unit * size * (0.026F + 0.026F * hash(seed, 840 + i));
            float sx = screenX(wx);
            float sy = screenY(y, wz);
            float nearer = (float) Math.sin(a) > 0.0F ? 1.0F : 0.8F;
            out.line(screenX(px0), screenY(py0, pz0), sx, sy, sz * 0.75F, withAlpha(water, 0.5F * nearer));
            out.sprite(BoaTex.DISC, 64, 64, sx, sy, sz, sz, 0.0F, withAlpha(bright, 0.95F * nearer));
        }
    }

    /** Where each drop of spray comes down, a small ring of its own. Laid on the water in both goes. */
    private void sprayRipples(float x, float z, int seed, float since, float size) {
        for (int i = 0; i < SPRAY_DROPS; i += 2) {
            float at = 0.01F + 0.09F * hash(seed, 800 + i);
            float up = size * (1.4F + 2.2F * hash(seed, 830 + i));
            float land = at + 2.0F * up / SPLASH_GRAVITY;
            float after = since - land;
            if (after <= 0.0F || after > 0.5F) {
                continue;
            }
            double a = hash(seed, 810 + i) * Math.PI * 2.0;
            float reach = size * (0.35F + 0.95F * hash(seed, 820 + i));
            float flight = land - at;
            float wx = x + (float) Math.cos(a) * reach * flight;
            float wz = z + (float) Math.sin(a) * reach * flight * 0.6F;
            float k = after / 0.5F;
            ripple(wx, wz, size * (0.06F + 0.22F * easeOut(k)), withAlpha(0xFFFFFFFF, 0.6F * (1.0F - k) * (1.0F - k)));
        }
    }

    /** A breath of fine spray hanging over the splash, rising a little and thinning. */
    private void splashMist(float x, float z, int seed, float since, float size, int water) {
        for (int i = 0; i < 4; i++) {
            float s = since - 0.04F * i;
            float life = 0.8F + 0.3F * hash(seed, 900 + i);
            if (s <= 0.0F || s >= life) {
                continue;
            }
            float k = s / life;
            float wy = size * (0.12F + 0.35F * easeOut(k) + 0.1F * i);
            float wx = x + (hash(seed, 910 + i) - 0.5F) * 0.3F * size * (0.3F + k);
            float w = unit * size * (0.3F + 0.55F * easeOut(k));
            float alpha = clamp01(k * 8.0F) * (1.0F - k) * (1.0F - k) * 0.38F;
            out.sprite(BoaTex.PUFF, 128, 128, screenX(wx), screenY(wy, z), w, w * 0.7F,
                    hash(seed, 920 + i) * 6.2832F + k * 0.6F, withAlpha(water, alpha));
        }
    }

    /**
     * A tapered streak from one point on screen to another, {@code width} across at its foot and a
     * point at its tip.
     */
    private void taper(float x0, float y0, float x1, float y1, float width, int argb) {
        float dx = x1 - x0;
        float dy = y1 - y0;
        float len = (float) Math.sqrt(dx * dx + dy * dy);
        if (len < 0.5F) {
            return;
        }
        float nx = -dy / len * width * 0.5F;
        float ny = dx / len * width * 0.5F;
        out.poly(x0 - nx, y0 - ny, x0 + nx, y0 + ny, x1 + nx * 0.2F, y1 + ny * 0.2F, x1 - nx * 0.2F, y1 - ny * 0.2F,
                argb);
    }

    /**
     * A round patch of foam lying on the water, {@code radius} model units across the middle, laid in
     * wedges and put in front of the snake or behind it like everything else on the surface.
     */
    private void foamPatch(float x, float z, float radius, int argb) {
        float r = radius * unit;
        if (r < 0.5F || (argb >>> 24) < 2) {
            return;
        }
        float ox = screenX(x);
        float oy = screenY(0.0F, z);
        int sides = RING_SIDES / 2;
        for (int k = 0; k < sides; k++) {
            double a0 = k * 2.0 * Math.PI / sides;
            double a1 = (k + 1) * 2.0 * Math.PI / sides;
            float w0 = 1.0F + 0.08F * (float) Math.sin(a0 * 5.0 + 0.7);
            float w1 = 1.0F + 0.08F * (float) Math.sin(a1 * 5.0 + 0.7);
            pieceX[0] = ox;
            pieceY[0] = oy;
            pieceX[1] = ox + (float) Math.cos(a0) * r * w0;
            pieceY[1] = oy + (float) Math.sin(a0) * r * w0 * SURFACE_SQUASH;
            pieceX[2] = ox + (float) Math.cos(a1) * r * w1;
            pieceY[2] = oy + (float) Math.sin(a1) * r * w1 * SURFACE_SQUASH;
            onSurface(pieceX, pieceY, 3, argb, 0);
        }
    }

    /** The head: swelling white-hot, then fire, smoke, pieces of it and a ring of air. */
    private void explode(Event e, float since) {
        float burst = burst();
        float after = since - burst;
        if (after < 0.0F || after > 2.0F) {
            return;
        }
        segmentAt(e.time(), e.segment());
        float ox = px;
        float oy = py;
        float oz = pz;
        float sx = screenX(ox);
        float sy = screenY(oy, oz);
        if (after < 0.30F) {
            float k = 1.0F - after / 0.30F;
            out.fill(0, 0, W, H, withAlpha(0xFFFFFBEA, 0.80F * k * k));
        }

        // The drop, inside it. It is there from just after the burst, drawn under the fire, so it is
        // uncovered as the fireball burns off rather than appearing after it - and it arrives at the
        // size, place and turn the reveal starts from, so the hand-over is not a cut.
        BoaPrize prize = d.prize();
        float end = BoaDirector.EXPLODE_TIME / d.endPace() - burst();
        // Finished by the end of the burst whatever the pace, so the reveal takes over a drop that
        // has stopped growing.
        float inside = clamp01((after - 0.06F) / Math.max(0.12F, Math.min(0.62F, end - 0.1F)));
        if (d.phase() == Phase.EXPLODE && prize.inHead() && inside > 0.0F && art.item(prize) != null) {
            // Out of the light rather than thrown out of it: the glow gathers first, and the drop
            // comes up inside it on a long ease with no overshoot, at exactly the size, place, turn
            // and light the reveal carries on from.
            float grow = easeOut(inside);
            float size = unit * 0.5F * (0.3F + 0.7F * grow);
            int tint = lerpColor(art.tint(prize), 0xFFFFFFFF, 0.3F);
            itemLight(sx, sy, unit * 0.5F, easeOut(clamp01(after / 0.35F)), tint, prize.celebration());
            float before = out.alpha();
            out.alpha(before * clamp01(inside * 2.2F));
            drawItem(prize, sx, sy, size, 20.0F + (after - end) * 70.0F, tint);
            out.alpha(before);
        }

        float wave = clamp01(after / 0.55F);
        float ring = unit * (0.4F + 5.0F * easeOut(wave));
        out.sprite(BoaTex.RING, 256, 256, sx, sy, ring, ring * 0.8F, 0.0F,
                withAlpha(0xFFFFB45A, 1.0F - wave));
        for (int i = 0; i < 6; i++) {
            float k = clamp01((after - i * 0.03F) / 0.75F);
            if (k <= 0.0F || k >= 1.0F) {
                continue;
            }
            float a = hash(e.seed(), i + 11) * (float) Math.PI * 2;
            float r = unit * 0.55F * easeOut(k) * (0.4F + hash(e.seed(), i + 12));
            float s = unit * (0.5F + 1.2F * easeOut(k));
            out.sprite(BoaTex.FIRE, 128, 128, sx + (float) Math.cos(a) * r,
                    sy + (float) Math.sin(a) * r * 0.7F - k * unit * 0.4F, s, s, a,
                    withAlpha(0xFFFFFFFF, 1.0F - k * k));
        }
        smoke(ox, oy, oz, e.seed(), after, 8, 7, 1.9F, 0xFF4A443E, 1.0F);
        debris(BoaTex.HEAD, ox, oy, oz, e.seed(), 36, 3.0F, after, 1.5F);
        sparks(sx, sy, e.seed(), 14, unit * 3.2F, after, 0.9F, 0xFFFFD27A);
    }

    /**
     * The round in the air: a streak from the muzzle to where the crosshair had the segment, and in
     * slow motion - at the head, and with the last round - the round itself, seen from behind.
     *
     * <p>From behind, because that is where the camera is. It used to be drawn side on, tip up,
     * which is the picture of a round going <em>past</em> you rather than away from you; the base of
     * it is all there is to see from down a scope, so it is that, drawn several times larger to make
     * up for the length it lost, shrinking as it goes out. Hit or miss, it flies at the same place;
     * see {@link #dodge}.
     */
    private void tracerAndBullet() {
        if (d.phase() != Phase.FIRE) {
            return;
        }
        float p = d.phaseProgress();
        int stage = d.run().hits();
        steady = true;
        segment(Math.min(BoaPrize.SEGMENTS - 1, stage), st);
        steady = false;
        float ex = screenX(px);
        float ey = screenY(py, pz);
        float bx = lensX;
        float by = lensY + lensR * 0.14F;
        float head = p;
        float tail = Math.max(0.0F, p - 0.35F);
        out.line(lerp(bx, ex, tail), lerp(by, ey, tail), lerp(bx, ex, head), lerp(by, ey, head),
                Math.max(1.0F, H * 0.006F * (1.0F - p * 0.6F)), withAlpha(0xFFFFF0B0, 0.9F));
        if (d.slowMotion()) {
            float bxNow = lerp(bx, ex, p);
            float byNow = lerp(by, ey, p);
            float size = H * 0.105F * (1.0F - 0.55F * p);
            // Turning, because it is spinning down the barrel's rifling and away from you.
            out.sprite(BoaTex.BULLET_BACK, 96, 96, bxNow, byNow, size, size, p * 7.0F, 0xFFFFFFFF);
            float ring = lensR * 2.1F;
            out.sprite(BoaTex.RING, 256, 256, lensX, lensY, ring, ring, 0.0F,
                    withAlpha(0xFFFFFFFF, 0.14F));
        }
    }

    /** Reeds along the near edge of the lens, so the water has a foreground. */
    private void reeds() {
        float h = 0.24F * H;
        float w = h * 2.0F;
        float drift = camX * unit * 1.5F;
        float first = lensX - w * 1.5F - (float) Math.floorMod((long) drift, (long) Math.max(1, w));
        float y = lensY + lensR - h * 0.42F;
        for (int i = 0; i < 5; i++) {
            float x = first + i * w;
            if (x > lensX + lensR || x + w < lensX - lensR) {
                continue;
            }
            out.sprite(BoaTex.REEDS, 512, 256, x + w * 0.5F, y, w + 1, h, 0.0F, bd.reeds);
        }
    }

    /**
     * How hard the last round is bearing down, 0 to 1: climbing through its aim, held through the
     * slow flight, and let go as it lands.
     */
    private float lastTension(Phase phase) {
        if (phase == Phase.AIM && d.lastShot()) {
            return easeInOut(d.aimProgress());
        }
        if (phase == Phase.FIRE && d.lastShot()) {
            return 1.0F;
        }
        Event shot = last(Kind.SHOT);
        if (shot == null || !shot.near()) {
            return 0.0F;
        }
        Event landed = landing(shot);
        return landed == null ? 0.0F : 1.0F - clamp01((t - landed.time()) * d.shotPace() / 0.45F);
    }

    /** The hit, miss or burst a shot ended in, or null while it is still in the air. */
    private Event landing(Event shot) {
        for (Event e : d.events()) {
            if (e.time() >= shot.time()
                    && (e.kind() == Kind.HIT || e.kind() == Kind.MISS || e.kind() == Kind.EXPLODE)) {
                return e;
            }
        }
        return null;
    }

    /** A heartbeat through the last round's aim, quickening, 0 to 1 on each beat. */
    private float heartbeat() {
        float tau = d.phaseTime() * d.shotPace();
        float len = Math.max(0.3F, d.phaseLength() * d.shotPace());
        float beats = 1.2F * tau + 0.583F * tau * tau / len;
        float frac = beats - (float) Math.floor(beats);
        return (float) Math.exp(-frac * 7.0F);
    }

    /**
     * The reticle, the edge of the lens, the black round it, and the red at the head.
     *
     * @param sights how much of the reticle to draw; the reveal fades it as the lens opens out
     */
    private void lensDressing(Phase phase, float sights) {
        int hits = d.run().hits();
        // The heat in the lens: nothing on the body, amber on the segment behind the head - the one
        // the Lily Pad and the Scriptures live in - and red on the head, beating with the aim.
        // Carried into the reveal of a drop out of the head, fading with the reticle, rather than
        // switching off on the frame the reveal starts.
        // Not over a drop floating beside the other scope: the head is gone, and the drop is found. Nor once
        // a head that opens like the fourth segment has been hit: the fourth's amber goes with it too.
        boolean head = hits >= HEAD && phase != Phase.HOLD && (phase != Phase.REVEAL || d.shown().inHead())
                && rear() > 0.0F && !(d.headOpened() && hits > HEAD);
        boolean fourth = hits == FOURTH && phase != Phase.REVEAL;
        float tension = phase == Phase.REVEAL ? 0.0F : lastTension(phase);
        float beat = 0.5F + 0.5F * (float) Math.sin(t * (6.0 + 6.0 * d.aimProgress()));

        if (tension > 0.0F) {
            // The last round: the world drains and the edge of the lens closes in on the target.
            out.fill(lensX - lensR, lensY - lensR, lensX + lensR, lensY + lensR,
                    withAlpha(BLACK, 0.22F * tension));
            tunnel(tension);
        }

        int reticle = head ? lerpColor(0xFF1A0605, 0xFFE03A2A, 0.35F + 0.5F * beat) : 0xFF0C110D;
        if (tension > 0.0F) {
            float pulse = d.phase() == Phase.AIM ? heartbeat() : 1.0F;
            reticle = lerpColor(reticle, 0xFFE8321E, tension * (0.45F + 0.55F * pulse));
        }
        out.sprite(BoaTex.RETICLE, 512, 512, lensX, lensY, lensR * 2, lensR * 2, 0.0F,
                withAlpha(reticle, sights));
        if (fourth) {
            float slow = 0.5F + 0.5F * (float) Math.sin(t * (3.0 + 4.0 * d.aimProgress()));
            float ring = lensR * 2.04F;
            out.sprite(BoaTex.RING, 256, 256, lensX, lensY, ring, ring, 0.0F,
                    withAlpha(0xFFFFB03A, sights * (0.08F + 0.14F * slow * (0.4F + 0.6F * d.aimProgress()))));
        }

        Event hit = last(Kind.HIT);
        Event boom = last(Kind.EXPLODE);
        float sinceHit = Math.min(hit == null ? 9 : t - hit.time(), boom == null ? 9 : t - boom.time());
        if (sinceHit < 0.3F) {
            float s = 0.075F * H * (1.0F + 0.4F * (1.0F - sinceHit / 0.3F));
            out.sprite(BoaTex.CROSS, 32, 32, lensX, lensY, s, s, 0.0F,
                    withAlpha(0xFFFFFFFF, 1.0F - sinceHit / 0.3F));
        }
        if (head) {
            float ring = lensR * 2.04F;
            out.sprite(BoaTex.RING, 256, 256, lensX, lensY, ring, ring, 0.0F,
                    withAlpha(0xFFE0301E, sights * (0.12F + 0.18F * beat * (d.holdingBreath() ? 1.0F : 0.5F))));
        }
        if (tension > 0.0F) {
            float pulse = d.phase() == Phase.AIM ? heartbeat() : 0.6F;
            float ring = lensR * 2.04F;
            out.sprite(BoaTex.RING, 256, 256, lensX, lensY, ring, ring, 0.0F,
                    withAlpha(0xFFE0301E, tension * (0.18F + 0.4F * pulse)));
        }

        out.sprite(BoaTex.SCOPE_MASK, 512, 512, lensX, lensY, lensR * 2, lensR * 2, 0.0F, 0xFFFFFFFF);
        float l = lensX - lensR + 0.5F;
        float r = lensX + lensR - 0.5F;
        float top = lensY - lensR + 0.5F;
        float bottom = lensY + lensR - 0.5F;
        out.fill(0, 0, W, top, BLACK);
        out.fill(0, bottom, W, H, BLACK);
        out.fill(0, top, l, bottom, BLACK);
        out.fill(r, top, W, bottom, BLACK);
    }

    /** The edge of the lens closing in: the mask again, smaller, and black round it to the lens. */
    private void tunnel(float tension) {
        float r = lensR * (1.0F - 0.22F * tension);
        float a = 0.8F * tension;
        out.sprite(BoaTex.SCOPE_MASK, 512, 512, lensX, lensY, r * 2, r * 2, 0.0F, withAlpha(0xFFFFFFFF, a));
        int black = withAlpha(BLACK, a);
        float l = lensX - lensR;
        float rr = lensX + lensR;
        float top = lensY - lensR;
        float bottom = lensY + lensR;
        out.fill(l, top, rr, lensY - r, black);
        out.fill(l, lensY + r, rr, bottom, black);
        out.fill(l, lensY - r, lensX - r, lensY + r, black);
        out.fill(lensX + r, lensY - r, rr, lensY + r, black);
    }

    /** HIT, MISS, LAST SHOT: said plainly and briefly, up and to the right of the crosshair. */
    private void callouts(Phase phase) {
        float px0 = lensX + lensR * 0.30F;
        float py0 = lensY - lensR * 0.34F;
        Event hit = last(Kind.HIT);
        Event miss = lastMiss();
        if (hit != null && t - hit.time() < 0.7F && (miss == null || hit.time() > miss.time())) {
            // Bigger and hotter at every segment: the same word, louder each time it is said.
            float k = (t - hit.time()) / 0.7F;
            float stage = Math.min(3, hit.segment()) / 3.0F;
            label("HIT!", px0, py0 - k * 0.03F * H,
                    0.06F * H * (1.0F + 0.55F * stage) * (1.0F + 0.3F * (1 - k)),
                    withAlpha(lerpColor(0xFFFFE07A, 0xFFFF7A36, stage), 1.0F - k * k), false);
        } else if (miss != null && t - miss.time() < 0.7F) {
            float k = (t - miss.time()) / 0.7F;
            label("MISS", px0, py0, 0.045F * H, withAlpha(0xFF9AA39C, 1.0F - k), false);
        }
        if (phase == Phase.AIM && d.lastShot()) {
            // Slammed in at the top of the lens, then beating with the heart, and gone before the
            // trigger so the shot itself is clean.
            float in = d.phaseTime() * d.shotPace();
            float slam = clamp01(in / 0.22F);
            float size = 0.07F * H * (1.0F + 1.4F * (1.0F - easeOut(slam))) * (1.0F + 0.08F * heartbeat());
            float gone = 1.0F - clamp01((d.aimProgress() - 0.72F) / 0.16F);
            float jolt = (1.0F - slam) * 0.012F * H;
            float jx = (hash(Float.floatToIntBits(t), 7) - 0.5F) * 2.0F * jolt;
            float jy = (hash(Float.floatToIntBits(t), 8) - 0.5F) * 2.0F * jolt;
            label("LAST SHOT", lensX + jx, lensY - lensR * 0.8F - size * 0.5F + jy, size,
                    withAlpha(0xFFFF4A3A, clamp01(slam * 3.0F) * gone), true);
        }
    }

    // ================================================================ reveal

    /**
     * The item, out of the scope: the lens opens out past the edges of the screen and the prize
     * comes up to the middle of it, turning, lit in its own colour, with its name under it.
     *
     * <p>A drop out of the head gets the grand version (reworked 2026-09-14, the user wanted it
     * "smoother, grand reveal type"): it carries straight on from the burst - same place, size, turn
     * and light - and rises to the middle of the screen on one long ease while the lens opens with it.
     * When it arrives the room flares in its colour, rings of light go out off it, the air fills with
     * sparkle, and its name comes up under it.
     */
    private void reveal(float into) {
        BoaPrize prize = d.shown();
        if (!prize.dropped()) {
            return;
        }
        float pace = d.endPace();
        float pt = into * pace;
        boolean grand = prize.inHead();
        // A drop out of a head that opened beside the other scope came up out of the water the way a Lily
        // Pad does (2026-09-23), and it rises from there the way a Lily Pad does - with all of the head's
        // grandeur once it arrives.
        boolean opened = grand && d.headOpened();
        // The lens opens out slowly. It is the moment the whole run was for. From the head it opens
        // on the same curve the drop rises on, so the two arrive together.
        float open = grand ? smoother(clamp01(pt / HEAD_ARRIVE)) : easeInOut(clamp01(pt / 1.25F));

        camera(lensRadius());
        float startR = lensRadius();
        Event burst = last(Kind.EXPLODE);
        if (grand && burst != null) {
            // Where the head was when it burst - not where it would have swum to since, which is
            // where the drop used to jump to on the first frame of the reveal.
            segmentAt(burst.time(), HEAD);
        } else if (opened) {
            popAnchor(true);
        } else {
            segment(FOURTH, st);
        }
        float fromX = screenX(px);
        float fromY = screenY(py, pz);
        lensR = lerp(startR, (float) Math.hypot(W, H) * 0.8F, open);
        bayou();
        if (!grand) {
            // The head, left without its fourth segment, goes under as the item comes up.
            sinkHead = easeInOut(clamp01(pt / 1.2F));
            placeSnake();
        }
        effectsBehind();
        if (!grand) {
            float before = out.alpha();
            out.alpha(before * (1.0F - open));
            snake();
            out.alpha(before);
        }
        effectsInFront();
        effects();
        reeds();
        // The room darkening round the prize and the jungle closing back in round it, as it frames the
        // totem's crown - both under the prize, and under the reticle still fading off the lens.
        out.fill(0, 0, W, H, argb((grand ? 0.52F : 0.45F) * open, 4, 10, 10));

        TikiModel model = art.item(prize);
        if (model == null) {
            lensDressing(Phase.REVEAL, 1.0F - open);
            tracker(1.0F - open);
            ammo(1.0F - open);
            return;
        }
        // Opened toward white: a deep colour multiplied over the halo reads as a shadow, not a light.
        int tint = lerpColor(art.tint(prize), 0xFFFFFFFF, 0.3F);
        float celebration = prize.celebration();
        leaves(open, 0.3F + 0.9F * celebration);

        float x;
        float y;
        float size;
        float spinYaw;
        if (grand && !opened) {
            size = lerp(unit * 0.5F, 0.34F * H, open);
            // Out of the head it is already in the middle - the scope held on the burst - so it only
            // rises; the last pixel or two of sway is taken out so it cannot drift sideways as it goes.
            x = lerp(fromX, cx, easeOut(clamp01(open * 3.0F)));
            // From the head it floats up in a shallow arc rather than sliding in a straight line. A drop
            // that floated over the water beside the other scope first carries on from its float: the
            // same bob, and the same turn - see floatingItem.
            float held = d.heldFor();
            float arc = -0.05F * H * (float) Math.sin(Math.PI * open);
            float bob = Math.max(open, smoother(clamp01(held / 0.6F)));
            y = lerp(fromY, cy - 0.04F * H, open) + arc + (float) Math.sin(t * 2.0) * H * 0.008F * bob;
            spinYaw = 20.0F + (pt + held) * SHOWN_SPIN + 14.0F * (float) Math.sin(pt * 2.2);
            godRays(x, y, size, open, tint, celebration);
        } else {
            // Out of the fourth segment - or a head that opened like it - it carries straight on from the
            // pop: see poppedPose.
            poppedPose(opened, popSeconds(opened, pt), open);
            x = itemX;
            y = itemY;
            size = itemSize;
            spinYaw = itemYaw;
            if (grand) {
                godRays(x, y, size, open, tint, celebration);
            }
        }
        // Out of the head it arrives already alight - the explosion lit it - so its light carries
        // straight on rather than starting again from nothing. One that came up out of the water was
        // lit like the water, and comes into its light as it rises.
        boolean burstLit = grand && !opened;
        float lit = burstLit ? 1.0F : open;
        itemLight(x, y, size, lit, tint, celebration);

        // A stream of sparks off it, heavier for a rarer drop.
        int count = 6 + Math.round(10 * celebration);
        for (int i = 0; i < count; i++) {
            float period = 1.1F;
            float phase = (pt + i * period / count) % period;
            float k = phase / period;
            float a = hash(i * 131, (int) ((pt + i * period / count) / period)) * (float) Math.PI * 2;
            float r = size * (0.8F + 2.4F * easeOut(k));
            float s = size * 0.22F * (1.0F - k);
            out.sprite(BoaTex.SPARK, 32, 32, x + (float) Math.cos(a) * r, y + (float) Math.sin(a) * r,
                    s, s, a, withAlpha(i % 2 == 0 ? tint : GOLD, (1.0F - k) * open));
        }

        drawItem(prize, x, y, size, spinYaw, tint, burstLit ? 1.0F : open);

        // The reticle and the counters go last, fading as the lens opens, so the prize comes up under
        // the crosshair it was shot through - as it was in the scope a frame before - rather than
        // jumping out in front of it the moment the reveal began.
        lensDressing(Phase.REVEAL, 1.0F - open);
        tracker(1.0F - open);
        ammo(1.0F - open);

        float titleAt = 0.95F;
        if (grand) {
            arrival(x, y, size, pt - HEAD_ARRIVE, tint);
            sparkleShower(pt - HEAD_ARRIVE + 0.3F, tint, celebration);
            titleAt = HEAD_ARRIVE - 0.05F;
        }
        float titleIn = clamp01((pt - titleAt) / 0.35F);
        if (titleIn > 0.0F) {
            float pop = 1.0F + (grand ? 0.5F : 0.35F) * (1.0F - easeOut(titleIn));
            String name = prize.title().toUpperCase(java.util.Locale.ROOT);
            // Sized to the height, but never wider than there is room for: on half a screen the
            // longer names run past both edges and into the other scope's reveal.
            float px = Math.min(0.085F * H, W * 0.88F / Math.max(1.0F, 0.86F * name.length()));
            float ty = y + size * 0.95F;
            // No line under it: the user found the underline weird (2026-09-14). The name on its own.
            label(name, cx, ty, px * pop, withAlpha(lerpColor(tint, 0xFFFFFFFF, 0.35F), titleIn), true);
        }
    }

    // ------------------------------------------------- out of the fourth segment

    /** How long the item takes to grow to its size coming out of the water, and how far it rises. */
    private static final float POP_GROW = 0.3F;
    private static final float POP_RISE = 0.3F;

    /** The item's size coming out of the water, as half its height against the scope's unit. */
    private static final float POP_SIZE = 0.6F;

    /** How fast it is spinning as it comes out, how fast it turns once it is shown, and how quickly it slows. */
    private static final float POP_SPIN = 240.0F;
    private static final float SHOWN_SPIN = 54.0F;
    private static final float SPIN_SETTLE = 0.35F;

    /** Where the popped item is, how big and how turned: left here by {@link #poppedPose}. */
    private float itemX;
    private float itemY;
    private float itemSize;
    private float itemYaw;

    /**
     * Seconds since the item came out of the fourth segment, at the ending's pace - or, when there was
     * no pop to measure from (a skip), the reveal's own time counted on from where the pop would have
     * been.
     */
    private float popSeconds(boolean head, float revealSeconds) {
        Event pop = pop(head ? HEAD : FOURTH);
        if (pop != null) {
            return Math.max(0.0F, (t - pop.time()) * d.endPace());
        }
        return revealSeconds + BoaDirector.OPEN_TIME - BoaDirector.POP_AT;
    }

    /** The item coming out of segment {@code segment}, or null. */
    private Event pop(int segment) {
        List<Event> events = d.events();
        for (int i = events.size() - 1; i >= 0; i--) {
            Event e = events.get(i);
            if (e.kind() == Kind.POP && e.segment() == segment) {
                return e;
            }
        }
        return null;
    }

    /** The shot into a head that opened rather than burst (see {@link BoaDirector#headOpened}), or null. */
    private Event headHit() {
        if (!d.headOpened()) {
            return null;
        }
        for (Event e : d.events()) {
            if (e.kind() == Kind.HIT && e.segment() == HEAD) {
                return e;
            }
        }
        return null;
    }

    /**
     * Where an item comes out, into the scratch position: the fourth segment, swimming on, as it always
     * has - or a head that opened, held where it was hit, as the scope is, riding the swell there.
     */
    private void popAnchor(boolean head) {
        Event hit = head ? headHit() : null;
        if (hit == null) {
            segment(FOURTH, st);
            return;
        }
        steady = true;
        level = true;
        segmentAt(hit.time(), HEAD);
        steady = false;
        level = false;
        py += BOB * (float) Math.sin(WAVE * 1.4F * px - RIPPLE_RATE * st);
    }

    /** Where a glint or a pop happened: on the item's own anchor for a head that opened. */
    private void itemSpot(Event e) {
        if (e.segment() == HEAD && d.headOpened()) {
            popAnchor(true);
        } else {
            segmentAt(e.time(), e.segment());
        }
    }

    /**
     * The item out of the fourth segment, {@code since} seconds after it popped, {@code open} of the way
     * into the reveal: one pose for the whole of it.
     *
     * <p>Until 2026-09-17 the pop and the reveal were two different drawings. The pop grew the item to
     * 1.2 times a segment, lifted it and spun it at 240 degrees a second in with the snake; the reveal
     * started again at half a segment's size, lower, turned to 20 degrees and at 54 degrees a second,
     * tilted differently and lit differently - so on the frame the reveal began the Lily Pad or the
     * Scriptures shrank, dropped, snapped round and changed colour, and then grew again (the user:
     * "looks a little funky with how the drop moves onto the display animation"). Now the size, the
     * height, the spin slowing from one speed to the other, the tilt, the light and the ink all carry on
     * from wherever the pop had got to.
     *
     * @param head the item came up out of a head that opened beside the other scope, rather than out of
     *             the fourth segment (2026-09-23): the same pose, from where the head was hit
     */
    private void poppedPose(boolean head, float since, float open) {
        float grow = Math.max(0.05F, easeOutBack(clamp01(since / POP_GROW)));
        float lift = POP_RISE * easeOut(clamp01(since / 0.6F));
        popAnchor(head);
        float fromX = screenX(px);
        float fromY = screenY(py + lift, pz);
        itemSize = lerp(unit * POP_SIZE * grow, 0.34F * H, open);
        itemX = lerp(fromX, cx, open);
        itemY = lerp(fromY, cy - 0.04F * H, open) + (float) Math.sin(t * 2.0) * H * 0.008F * open;
        itemYaw = 20.0F + SHOWN_SPIN * since
                + (POP_SPIN - SHOWN_SPIN) * SPIN_SETTLE * (1.0F - (float) Math.exp(-since / SPIN_SETTLE))
                + 14.0F * (float) Math.sin(since * 2.2F) * open;
    }

    /**
     * A drop out of the head floating over the water where the head burst, while the other scope of a pair
     * is still shooting (2026-09-22: "make the first drop float over the water while it finishes for the
     * other one"). It carries straight on from the burst - the size, the place, the light and the turn the
     * explosion left it at - bobbing gently and turning slowly, and the reveal carries on from it in turn.
     *
     * <p>Only for a head that burst because it was shot alone and a second Titanoboa came up beside it
     * during the burst. A head shot beside the other scope opens instead: see {@code poppedItem(true)}.
     */
    private void floatingItem() {
        Event burst = last(Kind.EXPLODE);
        BoaPrize prize = d.shown();
        if (burst == null || !prize.inHead() || art.item(prize) == null) {
            return;
        }
        segmentAt(burst.time(), HEAD);
        float held = d.heldFor();
        float x = screenX(px);
        float y = screenY(py, pz) + floatBob(held);
        float size = unit * 0.5F;
        int tint = lerpColor(art.tint(prize), 0xFFFFFFFF, 0.3F);
        itemLight(x, y, size, 1.0F, tint, prize.celebration());
        drawItem(prize, x, y, size, 20.0F + held * SHOWN_SPIN, tint);
    }

    /** How far a floating drop has bobbed: eased in as it starts to float, so it never jumps. */
    private float floatBob(float held) {
        return (float) Math.sin(t * 2.0) * H * 0.008F * smoother(clamp01(held / 0.6F));
    }

    /**
     * The item rising out of the fourth segment, in the scope, before the reveal takes it on - or out of a
     * head that opened beside the other scope, the same drawing (2026-09-23).
     */
    private void poppedItem(boolean head) {
        Event pop = pop(head ? HEAD : FOURTH);
        BoaPrize prize = head ? d.headItem() : d.fourthItem();
        if (pop == null || t < pop.time() || !prize.dropped() || art.item(prize) == null) {
            return;
        }
        poppedPose(head, popSeconds(head, 0.0F), 0.0F);
        drawItem(prize, itemX, itemY, itemSize, itemYaw, lerpColor(art.tint(prize), 0xFFFFFFFF, 0.3F), 0.0F);
    }

    /**
     * A Lily Pad or a Scriptures out of the fourth segment on a kill that dropped something in the head
     * too, thrown off to the left of the lens while the scope swings over to the head (2026-09-21: "make
     * the lily pad/bobbin go of the screen by quickly going to the left side"). It carries on from the
     * pose it popped out in, gathers speed, spins up and is gone past the edge of the glass.
     */
    private void tossedItem() {
        Event toss = last(Kind.TOSS);
        BoaPrize prize = d.extra();
        if (toss == null || !prize.dropped() || art.item(prize) == null || pop(FOURTH) == null) {
            return;
        }
        float k = (t - toss.time()) * d.endPace() / BoaDirector.TOSS_TIME;
        if (k < 0.0F || k >= 1.0F) {
            return;
        }
        poppedPose(false, popSeconds(false, 0.0F), 0.0F);
        float throwK = easeIn(k);
        float exit = lensX - lensR - itemSize * 2.5F;
        float x = lerp(itemX, exit, throwK);
        float y = itemY - lensR * 0.12F * (float) Math.sin(Math.PI * Math.min(1.0F, k * 1.2F));
        float yaw = itemYaw + 540.0F * k * k;
        int tint = lerpColor(art.tint(prize), 0xFFFFFFFF, 0.3F);
        // A streak of its light where it has just been, thinning as it goes.
        for (int i = 1; i <= 4; i++) {
            float back = Math.max(0.0F, throwK - i * 0.07F);
            float tx = lerp(itemX, exit, back);
            float s = itemSize * (0.9F - 0.15F * i);
            out.sprite(BoaTex.GLOW, 256, 256, tx, y, s * 2.2F, s * 1.2F, 0.0F,
                    withAlpha(tint, 0.35F * (1.0F - k) * (1.0F - i * 0.2F)));
        }
        drawItem(prize, x, y, itemSize, yaw, tint, 0.0F);
    }

    /**
     * The light round a revealed drop.
     *
     * <p>Rebuilt 2026-09-14 ("improve the light circle around the drop"): it was the halo and a hard,
     * stepped ring, and held still the steps read as a painted hoop. Now it is a wide faint wash of the
     * drop's colour, rays turning one way over a white core turning the other, a soft circle of light
     * breathing round it with a second, fainter one just outside so the edge shimmers, and motes of
     * light running round the circle.
     *
     * @param size half the drop's height on screen, as the reveal measures it
     * @param lit  how much of the light is on, 0 to 1
     */
    private void itemLight(float x, float y, float size, float lit, int tint, float celebration) {
        if (lit <= 0.01F) {
            return;
        }
        float breathe = 1.0F + 0.05F * (float) Math.sin(t * 2.1);
        float wash = size * 7.5F * breathe;
        out.sprite(BoaTex.GLOW, 256, 256, x, y, wash, wash, t * 0.06F, withAlpha(tint, 0.26F * lit));
        float rays = size * 4.2F * breathe * (0.75F + 0.25F * celebration);
        out.sprite(BoaTex.GLOW, 256, 256, x, y, rays, rays, t * 0.22F, withAlpha(tint, 0.78F * lit));
        out.sprite(BoaTex.GLOW, 256, 256, x, y, rays * 0.62F, rays * 0.62F, -t * 0.35F,
                withAlpha(0xFFFFFFFF, 0.36F * lit));

        float pulse = 0.5F + 0.5F * (float) Math.sin(t * 2.6);
        float circle = size * 2.7F * (1.0F + 0.035F * pulse);
        out.sprite(BoaTex.SOFT_RING, 256, 256, x, y, circle, circle, 0.0F,
                withAlpha(lerpColor(tint, 0xFFFFFFFF, 0.45F), (0.55F + 0.25F * pulse) * lit));
        float outer = circle * 1.16F;
        out.sprite(BoaTex.SOFT_RING, 256, 256, x, y, outer, outer, 0.0F,
                withAlpha(tint, (0.22F + 0.18F * (1.0F - pulse)) * lit));

        // The motes sit on the brightest line of the circle: the soft ring peaks at 0.8 of its radius.
        float radius = circle * 0.5F * 0.8F;
        int motes = 12 + Math.round(10 * celebration);
        for (int i = 0; i < motes; i++) {
            double a = i * Math.PI * 2.0 / motes + t * (i % 2 == 0 ? 0.6 : -0.45);
            float wobble = 1.0F + 0.05F * (float) Math.sin(t * 3.0 + i * 1.7);
            float mx = x + (float) Math.cos(a) * radius * wobble;
            float my = y + (float) Math.sin(a) * radius * wobble;
            float twinkle = 0.5F + 0.5F * (float) Math.sin(t * 6.0 + i * 2.3);
            float s = size * (0.10F + 0.10F * twinkle);
            out.sprite(BoaTex.SPARK, 32, 32, mx, my, s, s, t * 1.5F + i,
                    withAlpha(i % 3 == 0 ? 0xFFFFFFFF : lerpColor(tint, 0xFFFFFFFF, 0.3F),
                            (0.35F + 0.65F * twinkle) * lit));
        }
    }

    /** Long rays of the drop's light sweeping the whole screen behind it, as the lens opens. */
    private void godRays(float x, float y, float size, float open, int tint, float celebration) {
        float reach = Math.max(W, H) * (1.1F + 0.3F * celebration);
        float in = easeInOut(clamp01((open - 0.25F) / 0.75F));
        if (in <= 0.0F) {
            return;
        }
        out.sprite(BoaTex.GLOW, 256, 256, x, y, reach, reach, -t * 0.12F, withAlpha(tint, 0.30F * in));
        out.sprite(BoaTex.GLOW, 256, 256, x, y, reach * 0.75F, reach * 0.75F, t * 0.09F + 0.26F,
                withAlpha(lerpColor(tint, 0xFFFFFFFF, 0.5F), 0.22F * in));
    }

    /**
     * The drop arriving in the middle of the screen: the room flares in its colour, two rings of light
     * go out off it and a burst of sparks with them.
     *
     * @param since seconds since it arrived; nothing is drawn before
     */
    private void arrival(float x, float y, float size, float since, int tint) {
        if (since < 0.0F || since > 1.2F) {
            return;
        }
        if (since < 0.45F) {
            float k = 1.0F - since / 0.45F;
            out.fill(0, 0, W, H, withAlpha(lerpColor(tint, 0xFFFFFFFF, 0.65F), 0.34F * k * k));
        }
        for (int ring = 0; ring < 2; ring++) {
            float k = clamp01((since - ring * 0.14F) / 0.9F);
            if (k <= 0.0F || k >= 1.0F) {
                continue;
            }
            float r = size * (2.2F + 9.0F * easeOut(k));
            out.sprite(BoaTex.SOFT_RING, 256, 256, x, y, r, r, 0.0F,
                    withAlpha(lerpColor(tint, 0xFFFFFFFF, 0.4F), 0.9F * (1.0F - k) * (1.0F - k)));
        }
        float k = clamp01(since / 0.8F);
        for (int i = 0; i < 18; i++) {
            float a = i * (float) Math.PI * 2.0F / 18.0F + 0.17F;
            float r = size * (1.2F + 4.2F * easeOut(k)) * (0.8F + 0.4F * hash(i, 911));
            float s = size * 0.30F * (1.0F - k);
            out.sprite(BoaTex.SPARK, 32, 32, x + (float) Math.cos(a) * r, y + (float) Math.sin(a) * r,
                    s, s, a, withAlpha(i % 2 == 0 ? 0xFFFFFFFF : tint, 1.0F - k));
        }
    }

    /** Sparkle rising through the whole screen once a drop out of the head has arrived. */
    private void sparkleShower(float since, int tint, float celebration) {
        float in = clamp01(since / 0.6F);
        if (in <= 0.0F) {
            return;
        }
        int count = 18 + Math.round(26 * celebration);
        for (int i = 0; i < count; i++) {
            float speed = H * (0.08F + 0.14F * hash(i, 1201));
            float span = H * 1.15F;
            float travelled = (since * speed + hash(i, 1202) * span) % span;
            float y = H * 1.05F - travelled;
            float x = W * (0.03F + 0.94F * hash(i, 1203)) + (float) Math.sin(t * 1.3 + i) * W * 0.012F;
            float twinkle = 0.5F + 0.5F * (float) Math.sin(t * (5.0F + 4.0F * hash(i, 1204)) + i);
            float s = H * (0.010F + 0.018F * hash(i, 1205)) * (0.6F + 0.4F * twinkle);
            out.sprite(BoaTex.SPARK, 32, 32, x, y, s, s, t + i,
                    withAlpha(i % 3 == 0 ? 0xFFFFFFFF : tint, in * (0.3F + 0.7F * twinkle)));
        }
    }

    /**
     * An item on its own, turning: the model through the snake's projector, inked, and lit a little
     * toward its own colour.
     *
     * @param size half the item's height on screen, as the reveal measures it
     */
    private void drawItem(BoaPrize prize, float x, float y, float size, float yaw, int tint) {
        drawItem(prize, x, y, size, yaw, tint, 1.0F);
    }

    /**
     * @param look 0 lit and tilted like the snake it came out of, 1 like a revealed drop: the item out
     *             of the fourth segment goes from one to the other as the lens opens
     */
    private void drawItem(BoaPrize prize, float x, float y, float size, float yaw, int tint, float look) {
        TikiModel model = art.item(prize);
        if (model == null) {
            return;
        }
        faces.clear();
        pool.reset();
        ModelProjection.project(model, false, yaw, lerp(PITCH, -9.0F, look), size / 0.5F, 0.0F,
                -model.centreY(), 0.0F, 10, faces, pool);
        faces.sort(BACK_TO_FRONT);
        BoaTex skin = BoaTex.skinOf(prize);
        float ink = lerp(outline, Math.max(1.5F, size * 0.03F), look);
        inkFaces(ink, x, y, skin);
        for (ModelProjection.Face f : faces) {
            int scene = lerpColor(bd.cool, bd.warm, f.tone * f.tone);
            if (f.interior) {
                scene = lerpColor(scene, bd.cool, 0.5F);
            }
            int shown = lerpColor(lerpColor(COOL, WARM, f.tone * f.tone), tint, 0.25F);
            int colour = lerpColor(shade(scene, f.brightness), shade(shown, f.brightness * 1.08F), look);
            face(f, skin, colour, x, y);
        }
    }

    // ================================================================ helpers

    private Event last(Kind kind) {
        List<Event> events = d.events();
        for (int i = events.size() - 1; i >= 0; i--) {
            if (events.get(i).kind() == kind) {
                return events.get(i);
            }
        }
        return null;
    }

    private Event lastMiss() {
        return last(Kind.MISS);
    }

    /**
     * Text with an ink shadow under it. {@code px} is the height of the capitals in screen pixels.
     *
     * <p>The shadow is exactly one of the font's own pixels down and to the right, so it lands on the
     * same grid as the letters. It used to be nine tenths of one, and a shadow a fraction of a pixel
     * off the letter it belongs to breaks up into slivers of black along every edge.
     */
    private void label(String text, float x, float y, float px, int argb, boolean centred) {
        float scale = px / 7.0F;
        out.text(text, x + scale, y + scale, scale, withAlpha(INK, ((argb >>> 24) & 0xFF) / 255.0F),
                centred);
        out.text(text, x, y, scale, argb, centred);
    }

    private static int argb(float a, int r, int g, int b) {
        int alpha = (int) (Math.max(0.0F, Math.min(1.0F, a)) * 255);
        return (alpha << 24) | (r << 16) | (g << 8) | b;
    }

    private static int withAlpha(int argb, float mul) {
        int a = (int) (((argb >>> 24) & 0xFF) * Math.max(0.0F, Math.min(1.0F, mul)));
        return (a << 24) | (argb & 0x00FFFFFF);
    }

    private static int shade(int argb, float mul) {
        int r = Math.min(255, (int) (((argb >> 16) & 0xFF) * mul));
        int g = Math.min(255, (int) (((argb >> 8) & 0xFF) * mul));
        int b = Math.min(255, (int) ((argb & 0xFF) * mul));
        return (argb & 0xFF000000) | (r << 16) | (g << 8) | b;
    }

    private static int lerpColor(int a, int b, float t) {
        t = clamp01(t);
        int aa = (a >>> 24) & 0xFF;
        int ar = (a >> 16) & 0xFF;
        int ag = (a >> 8) & 0xFF;
        int ab = a & 0xFF;
        return ((int) (aa + (((b >>> 24) & 0xFF) - aa) * t) << 24)
                | ((int) (ar + (((b >> 16) & 0xFF) - ar) * t) << 16)
                | ((int) (ag + (((b >> 8) & 0xFF) - ag) * t) << 8)
                | (int) (ab + ((b & 0xFF) - ab) * t);
    }

    private static float clamp01(float v) {
        return v < 0.0F ? 0.0F : (v > 1.0F ? 1.0F : v);
    }

    private static float lerp(float a, float b, float t) {
        return a + (b - a) * t;
    }

    /** 0 before {@code a}, 1 after {@code b}, eased between. */
    private static float ramp(float v, float a, float b) {
        return easeInOut((v - a) / (b - a));
    }

    private static float easeOut(float t) {
        float u = 1.0F - clamp01(t);
        return 1.0F - u * u * u;
    }

    private static float easeIn(float t) {
        t = clamp01(t);
        return t * t * t;
    }

    private static float easeInOut(float t) {
        t = clamp01(t);
        return t * t * (3.0F - 2.0F * t);
    }

    /** An ease with no jolt at either end: it starts and stops with no speed and no acceleration. */
    private static float smoother(float t) {
        t = clamp01(t);
        return t * t * t * (t * (6.0F * t - 15.0F) + 10.0F);
    }

    private static float easeOutBack(float t) {
        t = clamp01(t);
        float c1 = 1.70158F;
        float c3 = c1 + 1.0F;
        float u = t - 1.0F;
        return 1.0F + c3 * u * u * u + c1 * u * u;
    }

    /** A repeatable number in [0, 1) from two integers. */
    private static float hash(int a, int b) {
        int h = a * 0x27d4eb2d ^ b * 0x165667b1;
        h ^= h >>> 15;
        h *= 0x2c1b3c6d;
        h ^= h >>> 12;
        h *= 0x297a2d39;
        h ^= h >>> 15;
        return (h & 0xFFFFFF) / (float) 0x1000000;
    }
}
