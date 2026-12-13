package com.butcher.render;

import com.butcher.anim.SlayerTimeline;

import java.util.ArrayList;
import java.util.List;

import static com.butcher.render.CelesteMotion.Path;
import static com.butcher.render.CelesteMotion.Track;
import static com.butcher.render.CelesteMotion.angleTo;
import static com.butcher.render.CelesteMotion.backOut;
import static com.butcher.render.CelesteMotion.clamp01;
import static com.butcher.render.CelesteMotion.cubicIn;
import static com.butcher.render.CelesteMotion.cubicOut;
import static com.butcher.render.CelesteMotion.elasticOut;
import static com.butcher.render.CelesteMotion.expoIn;
import static com.butcher.render.CelesteMotion.expoOut;
import static com.butcher.render.CelesteMotion.fbm;
import static com.butcher.render.CelesteMotion.hang;
import static com.butcher.render.CelesteMotion.lerp;
import static com.butcher.render.CelesteMotion.lerp3;
import static com.butcher.render.CelesteMotion.smooth;
import static com.butcher.render.CelesteMotion.smoother;
import static com.butcher.render.CelesteMotion.span;
import static com.butcher.render.CelesteMotion.window;
import static com.butcher.render.SlayerFx.U;
import static com.butcher.render.SlayerFx.a;
import static com.butcher.render.SlayerFx.rnd;

/**
 * The Celeste Dye's ending, "Moonfang" - the user asked for a whole gigantic animation, an epic anime battle, ~30 s
 * (2026-12-09), and then for it ten times better: no robotic moves, no pixel effects pasted over the 3D (2026-12-10).
 *
 * The soul howls on its rock and the moon answers: its stars draw a wolf, fall as comets and build it part by part - a
 * wolf cut out of the night - and it lands across the clearing. They circle; the eyes, in cut-ins; they leap, and the
 * first clash stops time while the camera walks round it. Then the fight: a charge and a vault, a grapple tumbling in
 * the air, eight clashes too fast to see, a three-hit combo, up into the sky round each other at the moon, and the
 * slam that drives the soul into the earth. It gets up and howls; the pack's ghosts pour out of the woods, are roared
 * apart and run into the soul. Beam against beam: pushed back and back, until the moon lends it its light and it drives
 * the beam home. The star wolf shatters in slow motion into cubes that go back up to the sky as stars; the soul goes
 * home to its rock, howls once more, and folds into the dye.
 *
 * How it moves: every wolf runs on paths through keys that keep their speed (CelesteMotion), its legs gallop or trot by
 * the ground it covers, it leans into turns, its head looks where it is going and its tail follows late, it crouches
 * before a leap, lands with weight and flips with a hang at the top. Hits stop the world's clock for a moment (hitstop)
 * and the big ones run it slowly (bullet time) - {@link #world(float)} is the fight's clock against the real one.
 *
 * How it looks: every effect is in the world (CelesteFx: the game's own particles, rasterised with the models' depth,
 * added as light); debris is real blocks with weight and bounce; the star wolf shatters into cubes of its own skin.
 *
 * Everything is after the reveal, so the Hunt's honesty is untouched. Pure: the game and the preview draw the same
 * pixels. Times are on the fight's world clock, from the reveal, unless named real.
 */
public final class CelesteFight {
    private CelesteFight() {}

    // ================================================================== the beats (world ms after the reveal)

    public static final long STARS = 1300, LINES = 1900, FLARE = 2450, FALL = 2600, FORMED_FOE = 3330, LAND = 3500,
            TURN = 3600, HOP = 3800, HOP_LAND = 4100, CIRCLE = 4150, CUT1 = 4250, CUT2 = 4550, CUT_OUT = 5000,
            CROUCH = 4950, LEAP = 5180, CLASH = 5420, SKID = 5800,
            LIFTOFF = 6050, ASC1 = 6330, ASC2 = 6580, SKY = 6800, DASH = 7150, BARRAGE = 7300, WINDUP = 8150, BREAK = 8300,
            HOVER = 8950, SLASH = 9200, CLIMB = 9350, TOP = 10500, FLIP = 10700, SLAM = 10900, CRASH = 11700,
            RISE = 12000, HOWL = 12550, PACK = 12700, ROAR = 13500, ABSORB = 13550, CHARGE = 14250, BEAM = 14750,
            BEAM_MEET = 14870, POWER = 16900, DRIVE = 17150, BOOM = 18000, STARRISE = 18300, BACK = 19000, HOP2 = 19350,
            LANDED = 19700, HOWL2 = 19850, CONDENSE = 19950, FORMED = 20350, ARRIVE = 20400;

    /** The lightning: six blows from six sides, each sooner than the last. */
    public static final long[] ZIGS = {8480, 8580, 8670, 8750, 8820, 8880};
    /** The climb's blows, round each other at the moon. */
    public static final long[] BLOWS = {9650, 9880, 10070, 10220, 10340, 10430};
    /** The barrage: paw against paw, faster as it goes - left and right in turn. */
    public static final long[] RUSH_HITS;

    static {
        List<Long> r = new ArrayList<>();
        float t = BARRAGE + 70f;
        while (t < WINDUP - 30f) {
            r.add((long) t);
            t += 84f - 40f * (t - BARRAGE) / (WINDUP - BARRAGE);
        }
        RUSH_HITS = new long[r.size()];
        for (int i = 0; i < RUSH_HITS.length; i++) RUSH_HITS[i] = r.get(i);
    }

    /**
     * The world's clock against the real one: {world start, world length, rate}. A hit stops it for a moment (a
     * hitstop: 4-14 world ms over 40-170 real), the first clash, the break, the crash and the blast run it slowly (bullet
     * time). Sorted by start.
     */
    static final float[][] WARP;

    static {
        List<float[]> w = new ArrayList<>();
        w.add(new float[]{CLASH, 60, 0.055f});
        w.add(new float[]{ASC1, 5, 0.12f});
        w.add(new float[]{ASC2, 5, 0.12f});
        w.add(new float[]{BREAK, 40, 0.08f});
        for (long z : ZIGS) w.add(new float[]{z, 4, 0.1f});
        w.add(new float[]{SLASH, 14, 0.08f});
        for (long b : BLOWS) w.add(new float[]{b, 4, 0.12f});
        w.add(new float[]{SLAM, 10, 0.1f});
        w.add(new float[]{CRASH, 80, 0.2f});
        w.add(new float[]{BEAM_MEET, 20, 0.1f});
        w.add(new float[]{BOOM, 260, 0.1f});
        w.sort((p, q) -> Float.compare(p[0], q[0]));
        WARP = w.toArray(new float[0][]);
    }

    /** Real ms (after the reveal) at world ms {@code w}. */
    public static float real(float w) {
        float r = w;
        for (float[] q : WARP) {
            float o = Math.max(0f, Math.min(w, q[0] + q[1]) - q[0]);
            r += o * (1f / q[2] - 1f);
        }
        return r;
    }

    public static long real(long w) {
        return Math.round(real((float) w));
    }

    /** World ms at real ms {@code r} (after the reveal). */
    public static float world(float r) {
        float extra = 0f;
        for (float[] q : WARP) {
            float rs = q[0] + extra, re = rs + q[1] / q[2];
            if (r < rs) return r - extra;
            if (r < re) return q[0] + (r - rs) * q[2];
            extra += q[1] * (1f / q[2] - 1f);
        }
        return r - extra;
    }

    /** The real length of the fight to the showcase - SlayerTimeline.MOON_ARRIVE must be this (SlayerTest checks). */
    public static final long ARRIVE_REAL = real(ARRIVE);

    /** 0..1 through the slow window (bullet time) that starts at world {@code worldStart}, by the real clock; else -1. */
    static float slowAt(float r, long worldStart) {
        for (float[] q : WARP) {
            if (q[0] != worldStart) continue;
            float rs = real(q[0]), re = real(q[0] + q[1]);
            if (r < rs || r > re) return -1f;
            return (r - rs) / Math.max(1f, re - rs);
        }
        return -1f;
    }

    // ================================================================== places

    /** How far round from facing us it stands to howl: three-quarters on, so it reads as a wolf and not a column. */
    static final float QUARTER = 0.55f;
    static final float WS = SvenScene.WS, Z0 = SvenScene.END_Z, ROCK_Y = SvenScene.ROCK_TOP;
    /** A standing wolf's middle, above its feet. */
    static final float MID = 10f * WS;
    static final int CELESTE = SvenScene.CELESTE, CELESTE_DEEP = SvenScene.CELESTE_DEEP, SOUL = SvenScene.SOUL,
            SOUL_DEEP = SvenScene.SOUL_DEEP, STAR_RIM = 0xBFFBFF, NIGHT = 0x0A1636, PALE = 0xDFFFFF, HOT = 0xF4FFFF;
    /** The star wolf's object id in the woods' raster: outlined in its own light, not black. */
    /** Dust and smoke under the moon: a cold grey-blue, drawn over (it hides what is behind it). */
    static final int DUST = 0x55617C;
    static final int FOE_ID = 50_000;

    static final float[] ROCK = {0f, ROCK_Y, Z0};
    /** The clearing's middle. */
    static final float[] MIDDLE = {5f, 0f, Z0 + 1f};
    static final float[] FOE_FORM = {15f, 7.5f, Z0 - 1f}, FOE_LAND = {15f, 0f, Z0 - 1f}, SOUL_DOWN = {-3f, 0f, Z0 + 3f};
    static final float[] CRATER = {4f, 0f, Z0 + 2f};
    /** Where they stand for the beams: inside the gap between the clearing's trees (leaves to x -17.5 and 18.5). */
    static final float[] SOUL_BEAM = {-11f, 0f, Z0 + 1f}, FOE_BEAM = {12f, 5.5f, Z0 - 5f};
    /** The dye's spot: over the rock, where the showcase stands. */
    static final float[] DYE_AT = {SvenScene.SPOT_X, SvenScene.SPOT_Y + 2.5f, SvenScene.SPOT_Z};

    /** The constellation: a wolf leaping, nose to the left, in moon radii. Its stars fall to make the wolf's parts. */
    public static final float[][] CONSTELLATION = {
            {-6f, -1f}, {-4.2f, -2.6f}, {-3.1f, -4.2f}, {-2f, -2f}, {1f, -2.3f}, {4f, -2f}, {7f, -4f},
            {4.3f, 1f}, {5.6f, 3f}, {-2.9f, 0.8f}, {-4.6f, 2.8f}, {0.5f, 0.1f}};
    static final int[][] LINKS = {{0, 1}, {1, 2}, {2, 3}, {1, 3}, {3, 4}, {4, 5}, {5, 6}, {5, 7}, {7, 8}, {3, 9}, {9, 10}, {9, 11}, {11, 7}};
    /**
     * Which of the wolf's parts each star becomes (-1: the last, its eyes' light). Parts, in {@link #rig}'s order: body,
     * mane, four legs (hind, hind, front, front), tail, head, two ears, snout.
     */
    static final int[] STAR_PART = {10, 7, 8, 1, 0, 6, 9, 4, 5, 2, 3, -1};
    /** When star {@code i} lands as its part. */
    public static float partArrives(int i) {
        return FALL + i * 30f + 380f;
    }

    // ================================================================== this frame (set by camera())

    static float poweredNow, sNow, rNow;
    static Pose soulNow = new Pose(), foeNow = new Pose();
    static Rig soulRig, foeRig;
    private static final float[] soulCentre = new float[3];
    private static float soulFacing;

    // ================================================================== the rig

    /**
     * A wolf's pose: where its feet are when it stands (it turns, flips and squashes about its middle, {@link #MID} above
     * them); its turn (0 away from us, pi/2 to +x), nose up, roll; each leg at the shoulder or hip (+ swings the foot back)
     * and at the knee ({@code flk}.. - a front leg folds its foot back, a hind leg forward); the spine bent at the middle of
     * the back (nose up, to its side, twisted - the front half turns half of it, the back half the rest); the head's nod
     * (+ down) and turn; the tail's lift and swing, and its tip's further bend; squash (its height) and stretch (its length).
     * Every joint is held to what a wolf can do ({@link #rig} clamps them): nothing bends backwards.
     */
    static final class Pose {
        float x, y, z, yaw, pitch, roll, fl, fr, hl, hr, flk, frk, hlk, hrk, spine, spineYaw, spineTwist, head, headYaw,
                tail = 1.3f, tailYaw, tail2, tail2Yaw, squash = 1f, stretch = 1f, ws = WS, dissolve, glow;
        boolean on = true;

        void at(float[] v) {
            x = v[0];
            y = v[1];
            z = v[2];
        }

        void legs(float front, float hind) {
            fl += front;
            fr += front;
            hl += hind;
            hr += hind;
        }

        /** Knees: a front leg's folds its foot back (+), a hind leg's forward (+ here too - it is turned the other way). */
        void knees(float front, float hind) {
            flk += front;
            frk += front;
            hlk -= hind;
            hrk -= hind;
        }

        Pose copy() {
            Pose p = new Pose();
            p.x = x;
            p.y = y;
            p.z = z;
            p.yaw = yaw;
            p.pitch = pitch;
            p.roll = roll;
            p.fl = fl;
            p.fr = fr;
            p.hl = hl;
            p.hr = hr;
            p.flk = flk;
            p.frk = frk;
            p.hlk = hlk;
            p.hrk = hrk;
            p.spine = spine;
            p.spineYaw = spineYaw;
            p.spineTwist = spineTwist;
            p.head = head;
            p.headYaw = headYaw;
            p.tail = tail;
            p.tailYaw = tailYaw;
            p.tail2 = tail2;
            p.tail2Yaw = tail2Yaw;
            p.squash = squash;
            p.stretch = stretch;
            p.ws = ws;
            p.dissolve = dissolve;
            p.glow = glow;
            p.on = on;
            return p;
        }
    }

    /** A posed wolf: its parts, and its frames for points on it. */
    static final class Rig {
        final List<SvenScene.Part> parts = new ArrayList<>();
        float[] o, X, Y, F, ho, hX, hY, hF, c;
        float sX = 1f, sY = 1f, sF = 1f, ws, head;

        /** A point given in a part's frame (pivot, its pitch, a local point), squashed as the body is. */
        float[] point(boolean onHead, float px, float py, float pz, float rot, float lx, float ly, float lz) {
            float[] p = onHead ? SvenScene.Part.point(px, py, pz, rot, lx, ly, lz, ho[0], ho[1], ho[2], hX, hY, hF, ws)
                    : SvenScene.Part.point(px, py, pz, rot, lx, ly, lz, o[0], o[1], o[2], X, Y, F, ws);
            return squashed(p);
        }

        float[] squashed(float[] p) {
            if (sX == 1f && sY == 1f && sF == 1f) return p;
            float dx = p[0] - c[0], dy = p[1] - c[1], dz = p[2] - c[2];
            float ax = (dx * X[0] + dy * X[1] + dz * X[2]) * sX, ay = (dx * Y[0] + dy * Y[1] + dz * Y[2]) * sY,
                    af = (dx * F[0] + dy * F[1] + dz * F[2]) * sF;
            return new float[]{c[0] + X[0] * ax + Y[0] * ay + F[0] * af, c[1] + X[1] * ax + Y[1] * ay + F[1] * af,
                    c[2] + X[2] * ax + Y[2] * ay + F[2] * af};
        }

        float[] muzzle() {
            return point(true, -1f, 13.5f, -7f, head, 1f, 1f, -5.2f);
        }

        /** The middle of the chest: the mane, the front half of the body. */
        float[] chest() {
            SvenScene.Part q = parts.get(1);
            return new float[]{q.cx, q.cy, q.cz};
        }

        /** The tip of a front paw: the bottom of its lower leg. */
        float[] paw(boolean left) {
            SvenScene.Part q = parts.get(left ? 13 : 14);
            return new float[]{q.cx - q.Y[0] * q.hy, q.cy - q.Y[1] * q.hy, q.cz - q.Y[2] * q.hy};
        }

        float[] eye(boolean left) {
            return point(true, -1f, 13.5f, -7f, head, left ? -0.5f : 2.5f, -0.5f, -2.05f);
        }

        /** Where the nose points (unit). */
        float[] nose() {
            float[] m = muzzle(), b = point(true, -1f, 13.5f, -7f, head, 1f, 1f, 0f);
            float[] d = {m[0] - b[0], m[1] - b[1], m[2] - b[2]};
            CelesteFx.norm(d);
            return d;
        }
    }

    /** A pose's frame: {X, Y (its up), F (its front)}, turned by yaw, tilted nose up by pitch, rolled. */
    static float[][] frame(float yaw, float pitch, float roll) {
        float cy0 = (float) Math.cos(yaw), sy0 = (float) Math.sin(yaw);
        float[] F0 = {sy0, 0f, -cy0}, Y0 = {0f, 1f, 0f}, X0 = {F0[2], 0f, -F0[0]};
        float ct = (float) Math.cos(pitch), st = (float) Math.sin(pitch);
        float[] F = {F0[0] * ct + Y0[0] * st, F0[1] * ct + Y0[1] * st, F0[2] * ct + Y0[2] * st};
        float[] Y1 = {Y0[0] * ct - F0[0] * st, Y0[1] * ct - F0[1] * st, Y0[2] * ct - F0[2] * st};
        float cr = (float) Math.cos(roll), sr = (float) Math.sin(roll);
        float[] X = {X0[0] * cr + Y1[0] * sr, X0[1] * cr + Y1[1] * sr, X0[2] * cr + Y1[2] * sr};
        float[] Y = {Y1[0] * cr - X0[0] * sr, Y1[1] * cr - X0[1] * sr, Y1[2] * cr - X0[2] * sr};
        return new float[][]{X, Y, F};
    }

    /** X and F turned about Y by {@code a} (a head or a tail turning sideways). */
    static float[][] turned(float[] X, float[] F, float a) {
        float c = (float) Math.cos(a), s = (float) Math.sin(a);
        return new float[][]{{X[0] * c - F[0] * s, X[1] * c - F[1] * s, X[2] * c - F[2] * s},
                {F[0] * c + X[0] * s, F[1] * c + X[1] * s, F[2] * c + X[2] * s}};
    }

    /** The origin a part frame needs so its pivot lands on {@code pivot}. */
    static float[] originFor(float[] pivot, float px, float py, float pz, float[] X, float[] Y, float[] F, float ws) {
        float[] off = SvenScene.Part.point(px, py, pz, 0f, 0f, 0f, 0f, 0f, 0f, 0f, X, Y, F, ws);
        return new float[]{pivot[0] - off[0], pivot[1] - off[1], pivot[2] - off[2]};
    }

    /** A frame bent nose up by {@code up}, then turned to its side by {@code side}, then twisted by {@code twist}. */
    static float[][] bent(float[] X, float[] Y, float[] F, float up, float side, float twist) {
        float ca = (float) Math.cos(up), sa = (float) Math.sin(up);
        float[] F1 = {F[0] * ca + Y[0] * sa, F[1] * ca + Y[1] * sa, F[2] * ca + Y[2] * sa};
        float[] Y1 = {Y[0] * ca - F[0] * sa, Y[1] * ca - F[1] * sa, Y[2] * ca - F[2] * sa};
        float[][] t = turned(X, F1, side);
        float[] X2 = t[0], F2 = t[1];
        float cc = (float) Math.cos(twist), sc = (float) Math.sin(twist);
        float[] X3 = {X2[0] * cc + Y1[0] * sc, X2[1] * cc + Y1[1] * sc, X2[2] * cc + Y1[2] * sc};
        float[] Y3 = {Y1[0] * cc - X2[0] * sc, Y1[1] * cc - X2[1] * sc, Y1[2] * cc - X2[2] * sc};
        return new float[][]{X3, Y3, F2};
    }

    static float clampf(float v, float lo, float hi) {
        return v < lo ? lo : v > hi ? hi : v;
    }

    /** Where a wolf's joints stop (radians): the shoulders and hips, the knees one way only, the neck, the back, the tail. */
    static final float SHOULDER_FWD = -1.35f, SHOULDER_BACK = 1.1f, HIP_FWD = -1.05f, HIP_BACK = 1.3f, FRONT_KNEE = 1.7f,
            HIND_KNEE = -1.5f, NOD_UP = -1.25f, NOD_DOWN = 0.9f, NECK_TURN = 0.9f, BACK_BEND = 0.42f, BACK_SIDE = 0.38f,
            BACK_TWIST = 0.32f;

    /** A leg in two boxes: the upper from the shoulder or hip, the lower from the knee. Texture rows split at the knee. */
    static SvenScene.Part[] leg(float px, float pz, float upper, float knee, int u, int v) {
        SvenScene.Part a = SvenScene.Part.of(px, 16f, pz, upper, 0f, 0f, -1f, 2f, 4f, 2f, u, v);
        float cs = (float) Math.cos(upper), sn = (float) Math.sin(upper);
        SvenScene.Part b = SvenScene.Part.of(px, 16f + 4f * cs, pz + 4f * sn, upper + knee, 0f, 0f, -1f, 2f, 4f, 2f, u, v + 4);
        // The cut ends show the top of the leg and the pad of the paw, as the whole leg's would.
        b.rects[2] = new int[]{u + 2, v, 2, 2};
        b.rects[3] = new int[]{u + 4, v, 2, 2};
        return new SvenScene.Part[]{a, b};
    }

    /**
     * A wolf in a pose: the game's wolf, posed, placed, squashed - its parts in the game's order (SvenScene.HEAD is the
     * head; 0-10 as the game's model), then the lower legs (11-14) and the tail's tip (15), which the game's wolf has as
     * one box each. The back bends at its middle: the front half (mane, front legs, head) and the back half (body, hind
     * legs, tail) each turn half the bend, about the point where they meet.
     */
    static Rig rig(Pose p) {
        Rig r = new Rig();
        float[][] fr = frame(p.yaw, p.pitch, p.roll);
        float[] X = fr[0], Y = fr[1], F = fr[2];
        float hc = 10f * p.ws;
        float[] o = {p.x - Y[0] * hc, p.y + hc - Y[1] * hc, p.z - Y[2] * hc};
        r.o = o;
        r.X = X;
        r.Y = Y;
        r.F = F;
        r.ws = p.ws;
        float head = clampf(p.head, NOD_UP, NOD_DOWN);
        r.head = head;
        r.c = new float[]{p.x, p.y + hc, p.z};
        float bend = clampf(p.spine, -BACK_BEND, BACK_BEND) / 2f, side = clampf(p.spineYaw, -BACK_SIDE, BACK_SIDE) / 2f,
                twist = clampf(p.spineTwist, -BACK_TWIST, BACK_TWIST) / 2f;
        float[] mid = SvenScene.Part.point(0f, 14f, 0f, 0f, 0f, 0f, 0f, o[0], o[1], o[2], X, Y, F, p.ws);
        float[][] fh = bent(X, Y, F, bend, side, twist), bh = bent(X, Y, F, -bend, -side, -twist);
        float[] fo = originFor(mid, 0f, 14f, 0f, fh[0], fh[1], fh[2], p.ws), bo = originFor(mid, 0f, 14f, 0f, bh[0], bh[1], bh[2], p.ws);
        float half = (float) (Math.PI / 2);
        float fl = clampf(p.fl, SHOULDER_FWD, SHOULDER_BACK), frr = clampf(p.fr, SHOULDER_FWD, SHOULDER_BACK),
                hl = clampf(p.hl, HIP_FWD, HIP_BACK), hr = clampf(p.hr, HIP_FWD, HIP_BACK);
        float flk = clampf(p.flk, -0.08f, FRONT_KNEE), frk = clampf(p.frk, -0.08f, FRONT_KNEE),
                hlk = clampf(p.hlk, HIND_KNEE, 0.08f), hrk = clampf(p.hrk, HIND_KNEE, 0.08f);
        SvenScene.Part[] lhl = leg(-2.5f, 7f, hl, hlk, 0, 18), lhr = leg(0.5f, 7f, hr, hrk, 0, 18),
                lfl = leg(-2.5f, -4f, fl, flk, 0, 18), lfr = leg(0.5f, -4f, frr, frk, 0, 18);
        List<SvenScene.Part> parts = r.parts;
        SvenScene.Part body = SvenScene.Part.of(0f, 14f, 2f, half, -3f, -2f, -3f, 6f, 9f, 6f, 18, 14);
        SvenScene.Part mane = SvenScene.Part.of(-1f, 14f, -3f, half, -3f, -3f, -3f, 8f, 6f, 7f, 21, 0);
        body.place(bo[0], bo[1], bo[2], bh[0], bh[1], bh[2], p.ws);
        mane.place(fo[0], fo[1], fo[2], fh[0], fh[1], fh[2], p.ws);
        parts.add(body);
        parts.add(mane);
        for (SvenScene.Part[] lg : new SvenScene.Part[][]{lhl, lhr}) for (SvenScene.Part q : lg) q.place(bo[0], bo[1], bo[2], bh[0], bh[1], bh[2], p.ws);
        for (SvenScene.Part[] lg : new SvenScene.Part[][]{lfl, lfr}) for (SvenScene.Part q : lg) q.place(fo[0], fo[1], fo[2], fh[0], fh[1], fh[2], p.ws);
        parts.add(lhl[0]);
        parts.add(lhr[0]);
        parts.add(lfl[0]);
        parts.add(lfr[0]);
        // The tail turns sideways about its root on the back half; its tip bends on further, late.
        float tail = clampf(p.tail, 0.15f, 2.7f), tailYaw = clampf(p.tailYaw, -1.1f, 1.1f);
        float[] tp = SvenScene.Part.point(-1f, 12f, 8f, 0f, 0f, 0f, 0f, bo[0], bo[1], bo[2], bh[0], bh[1], bh[2], p.ws);
        float[][] tt = turned(bh[0], bh[2], tailYaw);
        float[] to = originFor(tp, -1f, 12f, 8f, tt[0], bh[1], tt[1], p.ws);
        SvenScene.Part tailBase = SvenScene.Part.of(-1f, 12f, 8f, tail, 0f, 0f, -1f, 2f, 4f, 2f, 9, 18);
        tailBase.place(to[0], to[1], to[2], tt[0], bh[1], tt[1], p.ws);
        parts.add(tailBase);
        // The head turns sideways about its pivot on the front half.
        float[] hp = SvenScene.Part.point(-1f, 13.5f, -7f, 0f, 0f, 0f, 0f, fo[0], fo[1], fo[2], fh[0], fh[1], fh[2], p.ws);
        float[][] ht = turned(fh[0], fh[2], clampf(p.headYaw, -NECK_TURN, NECK_TURN));
        float[] ho = originFor(hp, -1f, 13.5f, -7f, ht[0], fh[1], ht[1], p.ws);
        r.ho = ho;
        r.hX = ht[0];
        r.hY = fh[1];
        r.hF = ht[1];
        SvenScene.Part[] headParts = {
                SvenScene.Part.of(-1f, 13.5f, -7f, head, -2f, -3f, -2f, 6f, 6f, 4f, 0, 0),
                SvenScene.Part.of(-1f, 13.5f, -7f, head, -2f, -5f, 0f, 2f, 2f, 1f, 16, 14),
                SvenScene.Part.of(-1f, 13.5f, -7f, head, 2f, -5f, 0f, 2f, 2f, 1f, 16, 14),
                SvenScene.Part.of(-1f, 13.5f, -7f, head, -0.5f, -0.001f, -5f, 3f, 3f, 4f, 0, 10)};
        for (SvenScene.Part q : headParts) {
            q.place(ho[0], ho[1], ho[2], ht[0], fh[1], ht[1], p.ws);
            parts.add(q);
        }
        parts.add(lhl[1]);
        parts.add(lhr[1]);
        parts.add(lfl[1]);
        parts.add(lfr[1]);
        // The tail's tip, from the end of its base, bent and swung further.
        float tcs = (float) Math.cos(tail), tsn = (float) Math.sin(tail);
        float tipY = 12f + 4f * tcs, tipZ = 8f + 4f * tsn;
        float[] tipAt = SvenScene.Part.point(-1f, tipY, tipZ, 0f, 0f, 0f, 0f, to[0], to[1], to[2], tt[0], bh[1], tt[1], p.ws);
        float[][] t2 = turned(tt[0], tt[1], clampf(p.tail2Yaw, -0.9f, 0.9f));
        float[] t2o = originFor(tipAt, -1f, tipY, tipZ, t2[0], bh[1], t2[1], p.ws);
        SvenScene.Part tip = SvenScene.Part.of(-1f, tipY, tipZ, tail + clampf(p.tail2, -1f, 1f), 0f, 0f, -1f, 2f, 4f, 2f, 9, 22);
        tip.rects[2] = new int[]{11, 18, 2, 2};
        tip.rects[3] = new int[]{13, 18, 2, 2};
        tip.place(t2o[0], t2o[1], t2o[2], t2[0], bh[1], t2[1], p.ws);
        parts.add(tip);
        // Squash and stretch about its middle: its height by squash, its length by stretch, its width so the volume keeps.
        if (Math.abs(p.squash - 1f) > 1e-3f || Math.abs(p.stretch - 1f) > 1e-3f) {
            r.sY = p.squash;
            r.sF = p.stretch;
            r.sX = (float) (1.0 / Math.sqrt(Math.max(0.2f, p.squash * p.stretch)));
            for (SvenScene.Part q : parts) {
                float[] cc = r.squashed(new float[]{q.cx, q.cy, q.cz});
                q.cx = cc[0];
                q.cy = cc[1];
                q.cz = cc[2];
                q.hx *= along(q.X, r);
                q.hy *= along(q.Y, r);
                q.hz *= along(q.Z, r);
            }
        }
        return r;
    }

    /** How much a squash stretches a box along its own axis {@code A}. */
    static float along(float[] A, Rig r) {
        float ax = (A[0] * r.X[0] + A[1] * r.X[1] + A[2] * r.X[2]) * r.sX, ay = (A[0] * r.Y[0] + A[1] * r.Y[1] + A[2] * r.Y[2]) * r.sY,
                af = (A[0] * r.F[0] + A[1] * r.F[1] + A[2] * r.F[2]) * r.sF;
        return (float) Math.sqrt(ax * ax + ay * ay + af * af);
    }

    static List<SvenScene.Part> parts(Pose p) {
        return rig(p).parts;
    }

    static float[] centre(Pose p) {
        return new float[]{p.x, p.y + 10f * p.ws, p.z};
    }

    // ------------------------------------------------------------------ how a wolf moves its legs

    /**
     * A gallop at phase {@code ph} (strides): the hind legs together and a little apart, the front half a stride on, the
     * spine rocking, the body rising in the stride's flight, the head nodding against it. {@code k} how much of it.
     */
    static void gallop(Pose p, float ph, float k) {
        if (k <= 0.001f) return;
        double t = 2 * Math.PI * ph;
        float amp = 0.95f * k;
        p.hl += amp * (float) Math.sin(t);
        p.hr += amp * (float) Math.sin(t + 0.55);
        p.fl += amp * (float) Math.sin(t + Math.PI);
        p.fr += amp * (float) Math.sin(t + Math.PI + 0.55);
        p.pitch += 0.11f * k * (float) Math.sin(t + 1.3);
        p.y += 0.7f * k * Math.max(0f, (float) Math.sin(t - 0.4));
        p.head += -0.14f * k * (float) Math.sin(t + 1.3);
        p.stretch *= 1f + 0.07f * k * (float) Math.sin(t + 0.4);
        p.tail += 0.15f * k * (float) Math.sin(t + 2.2);
        p.tail2 += 0.3f * k * (float) Math.sin(t + 1.3);
        // The back flexes with the stride - gathered as the legs come under, stretched as they reach - and each leg
        // folds at the knee as it swings through and straightens to land.
        p.spine += -0.26f * k * (float) Math.sin(t + 0.4);
        p.flk += 1.05f * k * Math.max(0f, (float) Math.sin(t + Math.PI + 1.3));
        p.frk += 1.05f * k * Math.max(0f, (float) Math.sin(t + Math.PI + 1.85));
        p.hlk -= 0.85f * k * Math.max(0f, (float) Math.sin(t + 1.3));
        p.hrk -= 0.85f * k * Math.max(0f, (float) Math.sin(t + 1.85));
    }

    /** A trot: diagonal pairs together, a little bounce. */
    static void trot(Pose p, float ph, float k) {
        if (k <= 0.001f) return;
        double t = 2 * Math.PI * ph;
        float amp = 0.6f * k;
        float a1 = amp * (float) Math.sin(t), a2 = amp * (float) Math.sin(t + Math.PI);
        p.fl += a1;
        p.hr += a1;
        p.fr += a2;
        p.hl += a2;
        p.y += 0.18f * k * Math.abs((float) Math.sin(t));
        p.head += 0.04f * k * (float) Math.sin(2 * t);
        p.flk += 0.7f * k * Math.max(0f, (float) Math.sin(t + 1.6));
        p.frk += 0.7f * k * Math.max(0f, (float) Math.sin(t + Math.PI + 1.6));
        p.hlk -= 0.55f * k * Math.max(0f, (float) Math.sin(t + Math.PI + 1.6));
        p.hrk -= 0.55f * k * Math.max(0f, (float) Math.sin(t + 1.6));
        p.spineTwist += 0.06f * k * (float) Math.sin(t);
    }

    /** In the air: going up, front legs reaching and hind legs thrown back; coming down, all four reaching for the ground. */
    static void air(Pose p, float vy, float k) {
        if (k <= 0.001f) return;
        float up = clamp01(vy * 40f), down = clamp01(-vy * 40f);
        float mid = Math.max(0f, 1f - up - down);
        float front = -1.15f * up - 0.55f * down - 0.7f * mid;
        float hind = 1.05f * up - 0.35f * down + 0.5f * mid;
        p.fl += front * k;
        p.fr += (front + 0.14f) * k;
        p.hl += hind * k;
        p.hr += (hind - 0.12f) * k;
        p.tail += (0.35f * up - 0.1f * down) * k;
        p.stretch *= 1f + 0.08f * up * k;
        // Tucked going up, the paws reaching for the ground coming down: the knees fold and open with it.
        p.knees((1.25f * up + 0.2f * down + 0.7f * mid) * k, (0.6f * up + 0.15f * down + 0.9f * mid) * k);
        p.spine += (0.18f * up - 0.1f * down) * k;
        p.tail2 += (0.4f * up - 0.25f * down) * k;
    }

    /** Crouched to spring: belly down, legs folded under, head low. */
    static void crouch(Pose p, float k) {
        if (k <= 0.001f) return;
        p.y -= 1.1f * k;
        p.squash *= 1f - 0.12f * k;
        p.stretch *= 1f + 0.05f * k;
        p.legs(-0.5f * k, 0.65f * k);
        p.knees(0.75f * k, 1.0f * k);
        p.spine -= 0.18f * k;
        p.head += 0.2f * k;
        p.pitch -= 0.08f * k;
    }

    /** The crouch before a spring at {@code at}: down over 170 ms, then the spring itself stretches it out. */
    static void spring(Pose p, float s, float at) {
        float c = span(s, at - 170f, at - 20f);
        if (s >= at - 170f && s < at) crouch(p, smooth(c));
        float d = s - at;
        if (d >= 0f && d < 160f) p.stretch *= 1f + 0.16f * (1f - d / 160f);
    }

    /** The weight of a landing at {@code at} (world ms): squashed flat in a blink, back up past itself, settled. */
    static void land(Pose p, float s, float at, float hard) {
        float d = s - at;
        if (d < 0f || d > 420f) return;
        float u = d / 420f;
        float sq = hard * (1f - elasticOut(u, 2.2f, 5f));
        p.squash *= 1f - 0.3f * sq;
        p.stretch *= 1f + 0.12f * sq;
        p.y -= 0.9f * sq;
        p.legs(-0.45f * sq, 0.55f * sq);
        p.knees(0.6f * sq, 0.8f * sq);
        p.spine -= 0.15f * sq;
        p.head += 0.25f * sq;
        p.tail2 -= 0.5f * sq;
    }

    /** A hit taken at {@code at} rolling it by {@code dir} (radians, + to its right): head thrown, body rolled, wobbling back. */
    static void hit(Pose p, float s, float at, float dir, float hard) {
        float d = s - at;
        if (d < 0f || d > 600f) return;
        float u = d / 600f;
        float k = hard * (float) (Math.exp(-5.5 * u) * Math.cos(9 * u));
        p.head -= 0.55f * k;
        p.roll += dir * 0.6f * k;
        p.pitch += 0.25f * k;
        p.squash *= 1f - 0.12f * Math.abs(k);
        p.stretch *= 1f + 0.1f * Math.abs(k);
        p.tail += 0.4f * k;
        // The blow goes through it: the back folds round it and twists, the legs fly loose, the tail whips after.
        p.spine += 0.3f * k;
        p.spineTwist += dir * 0.45f * k;
        p.spineYaw += dir * 0.25f * k;
        p.knees(0.5f * Math.abs(k), 0.4f * Math.abs(k));
        p.tail2 -= 0.6f * k;
        p.tail2Yaw -= dir * 0.5f * k;
    }

    /** A flip: {@code turns} round between {@code t0} and {@code t1}, quick off, hanging at the top, quick down. */
    static float flip(float s, float t0, float t1, float turns) {
        if (s <= t0) return 0f;
        if (s >= t1) return (float) (2 * Math.PI * turns);
        return (float) (2 * Math.PI * turns * hang(span(s, t0, t1)));
    }

    /** The turn (yaw) towards {@code to} from {@code from}. */
    static float faceTo(float[] from, float[] to) {
        return (float) Math.atan2(to[0] - from[0], -(to[2] - from[2]));
    }

    static float heading(float[] v, float fallback) {
        float h = v[0] * v[0] + v[2] * v[2];
        return h < 1e-6f ? fallback : (float) Math.atan2(v[0], -v[2]);
    }

    /** Something with a turn at every moment. */
    interface Aim {
        float at(float s);
    }

    /** Its turn averaged over the last few moments: a turn is followed through, never snapped to. */
    static float smoothYaw(Aim aim, float s, float lag) {
        float base = aim.at(s), sum = 0f, wsum = 0f;
        for (int k = 0; k < 6; k++) {
            float w = 6 - k;
            sum += w * angleTo(base, aim.at(s - k * lag));
            wsum += w;
        }
        return base + sum / wsum;
    }

    /** How fast it is turning, radians a second (for the lean into a turn and the tail swinging behind). */
    static float turnRate(Aim aim, float s) {
        return angleTo(smoothYaw(aim, s - 40f, 20f), smoothYaw(aim, s, 20f)) / 0.04f;
    }

    // ------------------------------------------------------------------ the ground each has covered, to set its legs by

    /** The ground covered since the fight began, every 10 world ms - so its feet never slide. */
    static float[] strides(Track tr) {
        int n = (int) (ARRIVE / 10) + 2;
        float[] cum = new float[n];
        float[] v = new float[3];
        for (int i = 1; i < n; i++) {
            tr.eval((i - 0.5f) * 10f, null, v);
            cum[i] = cum[i - 1] + (float) Math.sqrt(v[0] * v[0] + v[2] * v[2]) * 10f;
        }
        return cum;
    }

    static float covered(float[] cum, float s) {
        float f = Math.max(0f, s) / 10f;
        int i = Math.min(cum.length - 2, (int) f);
        return cum[i] + (cum[i + 1] - cum[i]) * Math.min(1f, f - i);
    }

    /** Speed along the ground, units a second. */
    static float groundSpeed(float[] v) {
        return (float) Math.sqrt(v[0] * v[0] + v[2] * v[2]) * 1000f;
    }

    // ================================================================== the choreography

    static float[] add(float[] p, float[] d, float k) {
        return new float[]{p[0] + d[0] * k, p[1] + d[1] * k, p[2] + d[2] * k};
    }

    static float[] v3(float x, float y, float z) {
        return new float[]{x, y, z};
    }

    static float[] onCircle(float theta, float r) {
        return new float[]{MIDDLE[0] + r * (float) Math.cos(theta), 0f, MIDDLE[2] + r * (float) Math.sin(theta)};
    }

    /** Where each stands as they circle (they keep to opposite sides, going round by 0.8 rad and closing in). */
    static final float SOUL_THETA = (float) Math.atan2(SOUL_DOWN[2] - MIDDLE[2], SOUL_DOWN[0] - MIDDLE[0]),
            FOE_THETA = (float) Math.atan2(FOE_LAND[2] - MIDDLE[2], FOE_LAND[0] - MIDDLE[0]);
    static final float SOUL_R = (float) Math.hypot(SOUL_DOWN[0] - MIDDLE[0], SOUL_DOWN[2] - MIDDLE[2]),
            FOE_R = (float) Math.hypot(FOE_LAND[0] - MIDDLE[0], FOE_LAND[2] - MIDDLE[2]);

    static float[] circling(float s, boolean soul) {
        float u = smooth(span(s, CIRCLE, CROUCH));
        float th = (soul ? SOUL_THETA : FOE_THETA) + 0.8f * u, r = lerp(soul ? SOUL_R : FOE_R, 8f, u);
        return onCircle(th, r);
    }

    /** The first clash: where they spring from, where they meet (their heads), the line between them. */
    static final float[] S1 = circling(CROUCH, true), F1 = circling(CROUCH, false);
    static final float[] AXIS;
    static final float[] CLASH_AT;
    /** Half the distance between their middles when their heads meet. */
    static final float HALF = 7f;

    static {
        float[] d = {F1[0] - S1[0], 0f, F1[2] - S1[2]};
        CelesteFx.norm(d);
        AXIS = d;
        CLASH_AT = new float[]{(S1[0] + F1[0]) / 2f, 2f, (S1[2] + F1[2]) / 2f};
    }

    // Where the first clash throws them (derived from it, so the choreography holds together).
    static final float[] SOUL_SKID = add(v3(CLASH_AT[0], 0f, CLASH_AT[2]), AXIS, -11.2f),
            FOE_SKID = add(v3(CLASH_AT[0], 0f, CLASH_AT[2]), AXIS, 11.2f);

    // ---- the sky: the middle of the fight is up off the ground, where the camera can hold still and nothing turns

    /** The sky fight's middle (their middles, not their feet), and the line they face each other on there. */
    static final float[] SKYC = {5f, 40f, Z0 - 2f};
    static final float[] AX = {0.98f, 0f, 0.2f};
    /** Square to that line, level: which side each keeps to, face to face, so their heads pass and do not meet. */
    static final float[] SIDE = {-0.2f, 0f, 0.98f};
    /** The barrage: half the gap between their middles, and how far each keeps to its side. */
    static final float HALF_B = 6.4f, LATERAL = 1.5f;
    /** Where they meet in the air going up (middles), and how far apart then. */
    static final float[] A1 = {CLASH_AT[0], 14f, CLASH_AT[2]};
    static final float HALF_A = 6.6f;

    static {
        CelesteFx.norm(AX);
        CelesteFx.norm(SIDE);
    }

    /** Feet under a middle. */
    static float[] feet(float[] mid) {
        return new float[]{mid[0], mid[1] - MID, mid[2]};
    }

    /** Up from the ground: round each other in a rising turn, meeting twice, out to either end of {@link #AX}. */
    static float[] helix(float t, boolean soul) {
        float u = span(t, ASC1, SKY);
        float u2 = (ASC2 - ASC1) / (float) (SKY - ASC1);
        float a0 = (float) Math.atan2(-AXIS[2], -AXIS[0]), a1 = (float) Math.atan2(-AX[2], -AX[0]);
        float turn = angleTo(a0, a1);
        if (turn < 0f) turn += (float) (2 * Math.PI);
        float a = a0 + (turn + (float) (2 * Math.PI)) * smoother(u) + (soul ? 0f : (float) Math.PI);
        float meet = Math.max((float) Math.exp(-sqr((u - 0f) / 0.12f)), (float) Math.exp(-sqr((u - u2) / 0.1f)));
        float r = lerp(lerp(8f, 9f, u), HALF_A, meet);
        float y = lerp(A1[1], SKYC[1], cubicOut(u));
        float cx = lerp(A1[0], SKYC[0], smooth(u)), cz = lerp(A1[2], SKYC[2], smooth(u));
        return feet(new float[]{cx + r * (float) Math.cos(a), y, cz + r * (float) Math.sin(a) * 0.85f});
    }

    static float sqr(float v) {
        return v * v;
    }

    /** Face to face in the air: {@code half} along the line from the middle, each to its own side. */
    static float[] faceOff(float half, float side, boolean soul) {
        float k = soul ? -1f : 1f;
        return feet(new float[]{SKYC[0] + AX[0] * half * k + SIDE[0] * side * k, SKYC[1] - 0.3f * k, SKYC[2] + AX[2] * half * k + SIDE[2] * side * k});
    }

    /** The barrage: where each is, rocking as the blows land, pressed in and back. */
    static float[] barrage(float t, boolean soul) {
        float in = smooth(span(t, DASH, BARRAGE));
        float press = 0.9f * fbm(t / 260f, 151) + 0.35f * (float) Math.sin(t / 70.0);
        float jolt = 0f;
        for (long h : RUSH_HITS) {
            float d = t - h;
            if (d >= 0f && d < 90f) jolt = Math.max(jolt, (float) Math.exp(-d / 30f));
        }
        float half = lerp(9f, HALF_B, in) + 0.45f * jolt + (soul ? -press : press) * 0.4f;
        float back = smooth(span(t, WINDUP, BREAK - 40)) * 1.4f - smooth(span(t, BREAK - 40, BREAK)) * 1.6f;
        float[] q = faceOff(half + back, lerp(0f, LATERAL, in), soul);
        q[1] += 0.25f * fbm(t / 45f, soul ? 152 : 153);
        return q;
    }

    /** Where the star wolf is thrown by the break, and drifts as the lightning knocks it about. */
    static final float[] FB = {SKYC[0] + AX[0] * 15f, SKYC[1] + 2.5f, SKYC[2] + AX[2] * 15f};

    /** The lightning: each dash's way across - unit, square to the line from the star wolf to the camera's side. */
    static final float[][] ZIG_DIR = new float[ZIGS.length][];
    static final float[][] ZIG_P = new float[ZIGS.length + 1][];
    static final float ZIG_R = 10f;
    /** Half a dash, ms: each crosses the circle in twice this - too fast to follow, as lightning is. */
    public static final long ZIG_HALF = 30;

    static {
        // Round a circle in the upright plane through the star wolf, a long way round between corners (115 degrees),
        // so every dash passes it at its side - never through it.
        float[] U = {AX[0], 0f, AX[2]}, V = {0f, 1f, 0f};
        float th = (float) (Math.PI * 0.75);
        for (int i = 0; i <= ZIGS.length; i++) {
            float wob = 0.35f * (rnd(161, i, 1) - 0.5f);
            ZIG_P[i] = feet(new float[]{FB[0] + (U[0] * (float) Math.cos(th) + V[0] * (float) Math.sin(th)) * ZIG_R + SIDE[0] * wob * 6f,
                    FB[1] + (U[1] * (float) Math.cos(th) + V[1] * (float) Math.sin(th)) * ZIG_R,
                    FB[2] + (U[2] * (float) Math.cos(th) + V[2] * (float) Math.sin(th)) * ZIG_R + SIDE[2] * wob * 6f});
            th += 2.0f * (i % 2 == 0 ? 1f : 1.06f);
        }
        for (int i = 0; i < ZIGS.length; i++) {
            float[] d = {ZIG_P[i + 1][0] - ZIG_P[i][0], ZIG_P[i + 1][1] - ZIG_P[i][1], ZIG_P[i + 1][2] - ZIG_P[i][2]};
            CelesteFx.norm(d);
            ZIG_DIR[i] = d;
        }
    }

    /** The star wolf knocked about by the lightning: each blow along the dash that gave it. */
    static float[] reeling(float t) {
        float[] q = feet(FB.clone());
        for (int i = 0; i < ZIGS.length; i++) {
            float k = expoOut(span(t, ZIGS[i], ZIGS[i] + 140));
            q[0] += ZIG_DIR[i][0] * 0.9f * k;
            q[1] += ZIG_DIR[i][1] * 0.9f * k;
            q[2] += ZIG_DIR[i][2] * 0.9f * k;
        }
        q[1] += 0.3f * (float) Math.sin(t / 300.0);
        return q;
    }

    /**
     * The crescent: from over the star wolf, round the front of it and down past it - a circle in the upright plane
     * across the screen, a little nearer the camera than the star wolf, so it passes in front and never through.
     */
    static float[] crescent(float t) {
        float[] f = reeling(HOVER);
        float cx = f[0], cy = f[1] + MID, cz = f[2] + 3.4f;
        float u = span(t, HOVER, SLASH + 110);
        float a = (float) (Math.PI * 0.55 - Math.PI * 1.25 * smoother(u));
        float r = 9f, c = (float) Math.cos(a) * r, sn = (float) Math.sin(a) * r;
        return feet(new float[]{cx - AX[0] * c, cy + sn, cz - AX[2] * c});
    }

    /** The climb: round each other up a spiral at the moon, swapping over on every blow. */
    static final float[] SPIRAL = {FB[0] - 4f, 0f, FB[2] - 1f};

    static float blowBump(float s) {
        float b = 0f;
        for (long t : BLOWS) {
            float d = Math.abs(s - t);
            if (d < 120f) b = Math.max(b, (float) Math.pow(Math.cos(d / 120f * Math.PI / 2), 2));
        }
        return b;
    }

    static float swapped(float s) {
        float k = 0f;
        for (long t : BLOWS) k += smooth((s - t + 140f) / 280f);
        return k;
    }

    static float[] spiral(float s, boolean soul) {
        float u = span(s, CLIMB, TOP);
        float yb = 38f + 30f * (1f - (float) Math.pow(1f - u, 1.6));
        float ph = 0.3f + (float) (3.4 * Math.PI) * u * (1f - 0.25f * u);
        float r = (7.2f - 1.8f * u) * (1f - 0.45f * blowBump(s));
        float a = ph + (soul ? (float) Math.PI : 0f);
        float over = 2.6f * (float) Math.cos(Math.PI * swapped(s)) * (soul ? -1f : 1f);
        return new float[]{SPIRAL[0] + r * (float) Math.cos(a), yb + over, SPIRAL[2] + r * (float) Math.sin(a) * 0.8f};
    }

    static final float[] TOP_SOUL = {SPIRAL[0] + 0.5f, 69f, SPIRAL[2] + 1f}, SLAMMED = {SPIRAL[0], 68.5f, SPIRAL[2] + 0.5f},
            TOP_FOE = {SPIRAL[0], 75.5f, SPIRAL[2] - 0.5f}, SLAM_FOE = {SPIRAL[0], 72.5f, SPIRAL[2] + 0.4f},
            IN_CRATER = {CRATER[0], -0.45f, CRATER[2]}, FOE_WATCH = {16f, 0f, Z0 - 3f};

    static final Track SOUL_PATH, FOE_PATH;
    static final float[] SOUL_STRIDES, FOE_STRIDES;

    static {
        // ---- the soul
        Path p = new Path();
        p.stop(0, ROCK).rest(HOP);
        p.arc(HOP_LAND, SOUL_DOWN, 2.4f);
        p.curve(CIRCLE, CROUCH, 40, t -> circling(t, true));
        p.rest(LEAP);
        p.arc(CLASH, add(CLASH_AT, AXIS, -HALF), 0.5f);
        p.hold(CLASH + 60);
        p.arc(SKID, add(v3(CLASH_AT[0], 0f, CLASH_AT[2]), AXIS, -9f), 1.6f);
        p.stop(SKID + 150, SOUL_SKID).rest(LIFTOFF);
        // Up: a leap at the other, meeting it in the air; round each other higher; apart, face to face in the sky.
        p.to(ASC1, helix(ASC1, true));
        p.hold(ASC1 + 5);
        p.curve(ASC1 + 25, SKY, 20, t -> helix(t, true));
        p.curve(SKY + 40, DASH, 50, t -> {
            float[] q = faceOff(9f, 0f, true);
            q[1] += 0.4f * (float) Math.sin((t - SKY) / 260.0);
            return q;
        });
        p.curve(DASH + 15, BREAK, 15, t -> barrage(t, true));
        p.hold(BREAK + 40);
        // The lightning: straight dashes past it, corner to corner, a beat's stop at each corner, shorter each time.
        p.to(ZIGS[0] - ZIG_HALF, ZIG_P[0]);
        for (int i = 0; i < ZIGS.length; i++) {
            float[] m = lerp3(ZIG_P[i], ZIG_P[i + 1], 0.5f);
            if (i > 0 && p.lastT() < ZIGS[i] - ZIG_HALF) p.hold(ZIGS[i] - ZIG_HALF);
            p.arc(ZIGS[i], m, 0f);
            p.hold(ZIGS[i] + 4);
            p.arc(ZIGS[i] + ZIG_HALF, ZIG_P[i + 1], 0f);
        }
        // Over it; the crescent, flipping down past it; then the climb.
        p.to(HOVER, crescent(HOVER));
        p.rest(HOVER + 80);
        p.curve(HOVER + 100, SLASH + 110, 15, CelesteFight::crescent);
        p.to(CLIMB + 60, spiral(CLIMB + 60, true));
        p.curve(CLIMB + 90, TOP, 25, t -> spiral(t, true));
        p.to(FLIP, TOP_SOUL);
        p.to(SLAM, SLAMMED);
        p.hold(SLAM + 10);
        p.curve(SLAM + 40, CRASH - 20, 20, t -> {
            float u = span(t, SLAM + 10, CRASH);
            float[] q = lerp3(SLAMMED, IN_CRATER, smooth(u));
            q[1] = lerp(SLAMMED[1], IN_CRATER[1], (float) Math.pow(u, 1.7));
            return q;
        });
        p.to(CRASH, IN_CRATER).settle(RISE);
        p.stop(12500, CRATER).rest(13650);
        p.to(13800, v3(1f, 0f, Z0 + 2f));
        p.to(14000, v3(-6f, 0f, Z0 + 1.5f));
        p.stop(14200, SOUL_BEAM).rest(BEAM_MEET);
        p.to(POWER, add(SOUL_BEAM, v3(1f, 0f, 0f), -2.5f));
        p.stop(POWER + 40, add(SOUL_BEAM, v3(1f, 0f, 0f), -2.5f)).rest(DRIVE);
        p.to(17800, add(SOUL_BEAM, v3(1f, 0f, 0f), 1f));
        p.stop(BOOM, add(SOUL_BEAM, v3(1f, 0f, 0f), 1.3f)).rest(BACK);
        p.arc(HOP2, v3(-4.5f, 0f, Z0 + 1f), 3f);
        p.arc(LANDED, ROCK, 3.2f);
        p.stop(LANDED + 20, ROCK).rest(ARRIVE + 4000);
        SOUL_PATH = p.build();

        // ---- the star wolf
        Path f = new Path();
        f.stop(0, FOE_FORM).rest(FORMED_FOE);
        f.curve(FORMED_FOE + 17, LAND - 17, 17, t -> new float[]{FOE_FORM[0], FOE_FORM[1] * (1f - cubicIn(span(t, FORMED_FOE, LAND))), FOE_FORM[2]});
        f.to(LAND, FOE_LAND).settle(CIRCLE);
        f.curve(CIRCLE + 40, CROUCH, 40, t -> circling(t, false));
        f.rest(LEAP);
        f.arc(CLASH, add(CLASH_AT, AXIS, HALF), 0.5f);
        f.hold(CLASH + 60);
        f.arc(SKID, add(v3(CLASH_AT[0], 0f, CLASH_AT[2]), AXIS, 9f), 1.6f);
        f.stop(SKID + 150, FOE_SKID).rest(LIFTOFF);
        f.to(ASC1, helix(ASC1, false));
        f.hold(ASC1 + 5);
        f.curve(ASC1 + 25, SKY, 20, t -> helix(t, false));
        f.curve(SKY + 40, DASH, 50, t -> {
            float[] q = faceOff(9f, 0f, false);
            q[1] += 0.4f * (float) Math.sin((t - SKY) / 240.0 + 1.0);
            return q;
        });
        f.curve(DASH + 15, BREAK, 15, t -> barrage(t, false));
        f.hold(BREAK + 40);
        // Thrown by the break - it lost the barrage - and knocked about by the lightning; reeling, then the crescent.
        f.to(BREAK + 150, add(feet(FB), AX, -2.5f));
        f.curve(BREAK + 220, SLASH, 20, CelesteFight::reeling);
        f.hold(SLASH + 14);
        f.to(CLIMB + 60, spiral(CLIMB + 60, false));
        f.curve(CLIMB + 90, TOP, 25, t -> spiral(t, false));
        f.to(FLIP, TOP_FOE);
        f.to(SLAM, SLAM_FOE);
        f.hold(SLAM + 10);
        f.to(11300, v3(SLAM_FOE[0] + 1.5f, 71f, SLAM_FOE[2] - 0.5f));
        f.to(11700, v3(12f, 52f, Z0 - 3f));
        f.to(12000, v3(14f, 26f, Z0 - 3f));
        f.to(12300, v3(15.5f, 6f, Z0 - 3f));
        f.stop(12500, FOE_WATCH).rest(13700);
        f.arc(14000, FOE_BEAM, 3f);
        f.stop(14000 + 20, FOE_BEAM).rest(ARRIVE + 4000);
        FOE_PATH = f.build();

        SOUL_STRIDES = strides(SOUL_PATH);
        FOE_STRIDES = strides(FOE_PATH);
    }

    /** Where the soul lands with weight, and how hard; where it springs from. */
    static final float[][] SOUL_LANDS = {{HOP_LAND, 0.7f}, {SKID, 0.8f}, {12500, 0.3f}, {HOP2, 0.6f}, {LANDED, 0.85f}};
    static final float[] SOUL_SPRINGS = {HOP, LEAP, LIFTOFF, BACK, HOP2 + 10};
    static final float[][] FOE_LANDS = {{LAND, 1.1f}, {SKID, 0.8f}, {12500, 1.0f}, {14000, 0.35f}};
    static final float[] FOE_SPRINGS = {LEAP, LIFTOFF, 13700};

    /** In the sky: the stretch from leaving the ground to the fall. */
    static boolean aloft(float s) {
        return s >= LIFTOFF + 150 && s < SLAM + 200;
    }

    // ------------------------------------------------------------------ the soul's pose

    static final float YAW_AXIS = (float) Math.atan2(AXIS[0], -AXIS[2]);

    /** Which lightning dash is under way at {@code s} (-1: none) - from leaving a corner to reaching the next. */
    static int dashing(float s) {
        for (int i = 0; i < ZIGS.length; i++) if (s >= ZIGS[i] - ZIG_HALF - 1 && s < ZIGS[i] + ZIG_HALF + 5) return i;
        return -1;
    }

    static float soulAim(float s) {
        float[] me = SOUL_PATH.at(s), foe = FOE_PATH.at(s);
        float toFoe = faceTo(me, foe);
        if (s < TURN) return (float) Math.PI + QUARTER * smooth(span(s, 200, 1200));
        if (s < HOP) return lerpYaw((float) Math.PI + QUARTER, toFoe, smooth(span(s, TURN, TURN + 380)));
        int z = dashing(s);
        if (z >= 0) return heading(ZIG_DIR[z], toFoe);
        if (s >= 13650 && s < 14150) return heading(SOUL_PATH.vel(s), toFoe);
        if (s >= BACK - 150) {
            float home = (float) Math.PI + QUARTER;
            if (s < LANDED) return heading(SOUL_PATH.vel(s), home);
            return home;
        }
        return toFoe;
    }

    static float lerpYaw(float a, float b, float k) {
        return a + angleTo(a, b) * k;
    }

    // ------------------------------------------------------------------ keeping them out of each other

    /**
     * Their poses as they will be drawn: each as its own choreography has it, then pushed apart along the line between
     * their middles by as little as stops any box of one going into any box of the other. A few frames are kept, as the
     * same moments are asked for over and over (afterimages, hits, the camera).
     */
    static final int CACHE = 12;
    static final float[] cacheAt = new float[CACHE];
    static final Pose[][] cachePose = new Pose[CACHE][];
    static int cacheNext;

    static {
        java.util.Arrays.fill(cacheAt, Float.NaN);
    }

    static Pose[] resolved(float s) {
        for (int i = 0; i < CACHE; i++) if (cacheAt[i] == s && cachePose[i] != null) return cachePose[i];
        Pose sp = soulRaw(s), fp = foeRaw(s);
        separate(sp, fp);
        int i = cacheNext;
        cacheNext = (cacheNext + 1) % CACHE;
        cacheAt[i] = s;
        cachePose[i] = new Pose[]{sp, fp};
        return cachePose[i];
    }

    static Pose soul(float s) {
        return resolved(s)[0].copy();
    }

    static Pose foe(float s) {
        return resolved(s)[1].copy();
    }

    /** How far into each other two boxes may go before they count as touching: a paw on a paw, fur on fur. */
    static final float CONTACT = 0.12f;

    static void separate(Pose sp, Pose fp) {
        if (!fp.on || sp.dissolve > 0.5f) return;
        float[] a = centre(sp), b = centre(fp);
        float[] d = {b[0] - a[0], b[1] - a[1], b[2] - a[2]};
        float dist = (float) Math.sqrt(d[0] * d[0] + d[1] * d[1] + d[2] * d[2]);
        if (dist > 24f * Math.max(sp.ws, fp.ws) / WS) return;
        if (!touching(rig(sp), rig(fp))) return;
        // On the ground they are pushed along it, never into it.
        if (sp.y < 0.6f && fp.y < 0.6f) d[1] = 0f;
        if (d[0] * d[0] + d[1] * d[1] + d[2] * d[2] < 1e-6f) d = AX.clone();
        CelesteFx.norm(d);
        float lo = 0f, hi = 1f;
        while (hi < 16f && touching(moved(sp, d, -hi / 2f), moved(fp, d, hi / 2f))) hi *= 2f;
        for (int it = 0; it < 7; it++) {
            float mid = (lo + hi) / 2f;
            if (touching(moved(sp, d, -mid / 2f), moved(fp, d, mid / 2f))) lo = mid;
            else hi = mid;
        }
        sp.x -= d[0] * hi / 2f;
        sp.y -= d[1] * hi / 2f;
        sp.z -= d[2] * hi / 2f;
        fp.x += d[0] * hi / 2f;
        fp.y += d[1] * hi / 2f;
        fp.z += d[2] * hi / 2f;
    }

    static Rig moved(Pose p, float[] d, float k) {
        Pose q = p.copy();
        q.x += d[0] * k;
        q.y += d[1] * k;
        q.z += d[2] * k;
        return rig(q);
    }

    static boolean touching(Rig ra, Rig rb) {
        for (SvenScene.Part a : ra.parts) {
            float rA = (float) Math.sqrt(a.hx * a.hx + a.hy * a.hy + a.hz * a.hz);
            for (SvenScene.Part b : rb.parts) {
                float dx = b.cx - a.cx, dy = b.cy - a.cy, dz = b.cz - a.cz;
                float rB = (float) Math.sqrt(b.hx * b.hx + b.hy * b.hy + b.hz * b.hz);
                if (dx * dx + dy * dy + dz * dz > (rA + rB) * (rA + rB)) continue;
                if (boxesOverlap(a, b)) return true;
            }
        }
        return false;
    }

    /** Two boxes in each other (separating axes), each a little smaller by {@link #CONTACT}. */
    static boolean boxesOverlap(SvenScene.Part a, SvenScene.Part b) {
        float[][] A = {a.X, a.Y, a.Z}, B = {b.X, b.Y, b.Z};
        float[] ea = {Math.max(0.05f, a.hx - CONTACT), Math.max(0.05f, a.hy - CONTACT), Math.max(0.05f, a.hz - CONTACT)};
        float[] eb = {Math.max(0.05f, b.hx - CONTACT), Math.max(0.05f, b.hy - CONTACT), Math.max(0.05f, b.hz - CONTACT)};
        float[] T = {b.cx - a.cx, b.cy - a.cy, b.cz - a.cz};
        float[][] R = new float[3][3], AR = new float[3][3];
        for (int i = 0; i < 3; i++) {
            for (int j = 0; j < 3; j++) {
                R[i][j] = dot(A[i], B[j]);
                AR[i][j] = Math.abs(R[i][j]) + 1e-5f;
            }
        }
        float[] t = {dot(T, A[0]), dot(T, A[1]), dot(T, A[2])};
        for (int i = 0; i < 3; i++) {
            if (Math.abs(t[i]) > ea[i] + eb[0] * AR[i][0] + eb[1] * AR[i][1] + eb[2] * AR[i][2]) return false;
        }
        for (int j = 0; j < 3; j++) {
            float tb = t[0] * R[0][j] + t[1] * R[1][j] + t[2] * R[2][j];
            if (Math.abs(tb) > ea[0] * AR[0][j] + ea[1] * AR[1][j] + ea[2] * AR[2][j] + eb[j]) return false;
        }
        for (int i = 0; i < 3; i++) {
            int i1 = (i + 1) % 3, i2 = (i + 2) % 3;
            for (int j = 0; j < 3; j++) {
                int j1 = (j + 1) % 3, j2 = (j + 2) % 3;
                float ra = ea[i1] * AR[i2][j] + ea[i2] * AR[i1][j];
                float rb = eb[j1] * AR[i][j2] + eb[j2] * AR[i][j1];
                float tt = Math.abs(t[i2] * R[i1][j] - t[i1] * R[i2][j]);
                if (tt > ra + rb) return false;
            }
        }
        return true;
    }

    static float dot(float[] a, float[] b) {
        return a[0] * b[0] + a[1] * b[1] + a[2] * b[2];
    }

    // ------------------------------------------------------------------ what moves through them

    /**
     * Follow-through: a body that speeds up leaves its head and tail behind, one that stops throws them on. The
     * acceleration, in the body's own frame, bends the neck, the back and the tail - its tip later and further.
     */
    static void secondary(Pose p, Track tr, float s) {
        float[] v0 = tr.vel(s - 40f), v1 = tr.vel(s);
        float ax = (v1[0] - v0[0]) / 40f, ay = (v1[1] - v0[1]) / 40f, az = (v1[2] - v0[2]) / 40f;
        float[][] fr = frame(p.yaw, p.pitch, p.roll);
        float fwd = (ax * fr[2][0] + ay * fr[2][1] + az * fr[2][2]) * 9000f, side = (ax * fr[0][0] + ay * fr[0][1] + az * fr[0][2]) * 9000f,
                up = (ax * fr[1][0] + ay * fr[1][1] + az * fr[1][2]) * 9000f;
        fwd = clampf(fwd, -1f, 1f);
        side = clampf(side, -1f, 1f);
        up = clampf(up, -1f, 1f);
        p.head += 0.3f * fwd - 0.2f * up;
        p.headYaw -= 0.3f * side;
        p.spine -= 0.12f * up;
        p.spineYaw -= 0.12f * side;
        p.tail -= 0.35f * fwd + 0.25f * up;
        p.tailYaw += 0.4f * side;
        p.tail2 -= 0.35f * fwd + 0.3f * up;
        p.tail2Yaw += 0.45f * side;
    }

    /** Floating in the sky: legs hanging loose and paddling slowly, the tail streaming, the back easy. */
    static void hover(Pose p, float s, float k, float seed) {
        if (k <= 0.001f) return;
        float t = s / 380f + seed;
        p.fl += (0.25f + 0.25f * (float) Math.sin(t)) * k;
        p.fr += (0.25f + 0.25f * (float) Math.sin(t + 1.9)) * k;
        p.hl += (-0.15f + 0.2f * (float) Math.sin(t + 0.8)) * k;
        p.hr += (-0.15f + 0.2f * (float) Math.sin(t + 2.7)) * k;
        p.knees((0.5f + 0.3f * (float) Math.sin(t + 0.5)) * k, (0.6f + 0.25f * (float) Math.sin(t + 1.4)) * k);
        p.tail -= 0.25f * k;
        p.tail2 += 0.25f * (float) Math.sin(t * 1.3) * k;
        p.tailYaw += 0.3f * (float) Math.sin(t * 0.7) * k;
        p.spine += 0.06f * (float) Math.sin(t * 0.9) * k;
    }

    /** A blow's push, 0..1: a short pulse peaking at the blow. */
    static float pulse(float s, float at, float width) {
        float d = (s - at) / width;
        return (float) Math.exp(-d * d);
    }

    /**
     * The barrage: reared up face to face, the front paws hammering in turns (left on the even blows for the soul, right
     * for the star wolf, so they meet paw on paw), each blow driven by the shoulders - the back twists into it, the head
     * slips the other way. {@code soul} picks the side.
     */
    static void rush(Pose p, float s, boolean soul) {
        float k = window(s, DASH + 40, BREAK + 60, 110, 90);
        if (k <= 0f) return;
        float l = 0f, r = 0f;
        for (int j = 0; j < RUSH_HITS.length; j++) {
            float e = pulse(s, RUSH_HITS[j], 26f);
            if ((j % 2 == 0) == soul) l = Math.max(l, e);
            else r = Math.max(r, e);
        }
        float cock = smooth(span(s, WINDUP, BREAK - 30)) * (1f - smooth(span(s, BREAK - 30, BREAK)));
        float both = pulse(s, BREAK, 60f);
        l = Math.max(l, both) * (1f - cock);
        r = Math.max(r, both) * (1f - cock);
        // Reared up as fighting wolves rear, so their heads go past each other and their paws meet between them.
        p.pitch += (0.8f + 0.12f * cock) * k;
        p.fl += (-0.15f - 0.65f * l + 0.3f * cock) * k;
        p.fr += (-0.15f - 0.65f * r + 0.3f * cock) * k;
        p.flk += (1.4f * (1f - l) + 0.25f * cock) * k;
        p.frk += (1.4f * (1f - r) + 0.25f * cock) * k;
        p.hl += -0.75f * k;
        p.hr += -0.6f * k;
        p.knees(0f, 1.1f * k);
        p.spineTwist += 0.35f * (l - r) * k;
        p.spineYaw += 0.18f * (l - r) * k;
        p.spine -= 0.25f * cock * k;
        p.headYaw -= 0.3f * (l - r) * k;
        p.head += (-0.15f + 0.15f * (l + r) - 0.2f * cock) * k;
        p.stretch *= 1f + (0.05f * (l + r) + 0.12f * both) * k;
        p.tail = lerp(p.tail, 1.9f, k);
        p.tail2 += 0.25f * fbm(s / 60f, soul ? 171 : 172) * k;
    }

    static Pose soulRaw(float s) {
        Pose p = new Pose();
        float[] v = SOUL_PATH.vel(s);
        p.at(SOUL_PATH.at(s));
        float[] foe = FOE_PATH.at(s);
        p.yaw = smoothYaw(CelesteFight::soulAim, s, 20f);
        float speed = groundSpeed(v);
        boolean onRock = Math.abs(p.y - ROCK_Y) < 0.35f && Math.abs(p.x) < 3.5f && Math.abs(p.z - Z0) < 3.5f && Math.abs(v[1]) < 0.003f;
        float airK = onRock ? 0f : clamp01((p.y - 0.25f) / 0.9f);
        // Legs: a gallop or a trot by its speed, its stride by the ground it covers; in the air, by where it is going.
        float ph = covered(SOUL_STRIDES, s);
        float run = clamp01(speed / 8f) * (1f - airK);
        float gal = clamp01((speed - 14f) / 10f);
        gallop(p, ph / 9f, run * gal);
        trot(p, ph / 5f, run * (1f - gal));
        float sky = window(s, LIFTOFF + 150, SLAM, 250, 150);
        air(p, v[1], airK * (1f - 0.6f * sky));
        // The nose follows its flight a little; it leans into a turn.
        if (airK > 0f) p.pitch += airK * 0.5f * (1f - sky) * (float) Math.atan2(v[1] * 1000f, Math.max(4f, speed));
        float lean = Math.max(-0.45f, Math.min(0.45f, -turnRate(CelesteFight::soulAim, s) * speed * 0.0016f));
        p.roll += lean * (1f - airK * 0.5f);
        // The head looks at the star wolf; the tail swings late behind the turn and streams when fast.
        float look = -angleTo(p.yaw, faceTo(v3(p.x, p.y, p.z), foe));
        p.headYaw = Math.max(-0.7f, Math.min(0.7f, look)) * 0.8f;
        p.tailYaw = Math.max(-0.8f, Math.min(0.8f, turnRate(CelesteFight::soulAim, s - 60f) * 0.1f));
        p.tail = 1.25f + 0.4f * clamp01(speed / 30f) + 0.08f * fbm(s / 400f, 11);
        p.tail2 = 0.2f * fbm(s / 330f, 13);
        p.head += 0.03f * fbm(s / 300f, 12);
        // Breathing while it stands.
        p.squash *= 1f + 0.015f * (float) Math.sin(s / 260.0) * (1f - run) * (1f - airK);
        for (float sp : SOUL_SPRINGS) spring(p, s, sp);
        for (float[] l : SOUL_LANDS) land(p, s, l[0], l[1]);
        actSoul(p, s, v, foe);
        secondary(p, SOUL_PATH, s);
        return p;
    }

    /** What the soul does beyond moving: howls, the sky fight, the crater, the beam. */
    static void actSoul(Pose p, float s, float[] v, float[] foe) {
        // The opening howl, then watching the sky answer, then the star wolf.
        if (s < LAND) {
            float howl = 1f - smooth(span(s, 900, 1500));
            p.head += -1.0f * howl + 0.05f * howl * (float) Math.sin(s / 70.0) - 0.45f * (1f - howl) * (1f - smooth(span(s, LAND - 200, LAND + 200)));
            p.tail = 1.35f;
            p.pitch += 0.08f * howl;
        }
        // The first clash: thrown back, head first.
        hit(p, s, CLASH + 60, 0.6f, 0.9f);
        // In the sky: it hangs there facing the star wolf, nose at it, legs loose.
        if (aloft(s)) {
            float k = window(s, LIFTOFF + 150, SLAM, 250, 120);
            float dy = foe[1] - p.y, dh = (float) Math.hypot(foe[0] - p.x, foe[2] - p.z);
            p.pitch += 0.55f * (float) Math.atan2(dy, Math.max(1f, dh)) * k;
            float still = window(s, SKY - 100, DASH, 200, 60) + window(s, ZIGS[ZIGS.length - 1] + 40, HOVER + 90, 40, 20);
            hover(p, s, Math.min(1f, still), 0.3f);
        }
        hit(p, s, ASC1 + 5, 0.5f, 0.55f);
        hit(p, s, ASC2, -0.4f, 0.4f);
        // The stare-down in the sky: head low, hackles up.
        float glare = window(s, SKY, DASH, 250, 60);
        p.head += 0.3f * glare;
        p.squash *= 1f - 0.04f * glare;
        spring(p, s, DASH);
        rush(p, s, true);
        hit(p, s, BREAK + 40, -0.3f, 0.5f);
        // The lightning: each dash flat out - stretched, legs swept back, nose along the dash; braced at each corner,
        // paws against the air as if against a wall, then gone again.
        int z = dashing(s);
        if (z >= 0) {
            float[] d = ZIG_DIR[z];
            float k = 1f - smooth(Math.abs(s - ZIGS[z]) / 31f) * 0.3f;
            p.pitch = (float) Math.atan2(d[1], Math.hypot(d[0], d[2])) * k + p.pitch * (1f - k);
            p.roll *= 1f - k;
            p.stretch *= 1f + 0.35f * k;
            p.squash *= 1f - 0.15f * k;
            p.fl += 0.9f * k;
            p.fr += 0.8f * k;
            p.hl += 1.0f * k;
            p.hr += 0.9f * k;
            p.knees(0.4f * k, 0.3f * k);
            p.head -= 0.35f * k;
            p.tail = lerp(p.tail, 2.6f, k);
            p.tail2 = lerp(p.tail2, 0.3f, k);
            // A swipe at its side as it passes: the near front paw raked through.
            float sw = pulse(s, ZIGS[z], 14f);
            p.fl -= 1.6f * sw;
            p.flk -= 0.5f * sw;
        } else if (s >= ZIGS[0] - 60 && s < ZIGS[ZIGS.length - 1] + 60) {
            crouch(p, 0.7f);
            p.legs(-0.4f, -0.5f);
        }
        // The crescent: a whole front flip round over the star wolf, claws out at the bottom of it - Moon Breathing.
        if (s >= HOVER + 100 && s < SLASH + 180) {
            float u = span(s, HOVER + 100, SLASH + 110);
            p.pitch -= (float) (2 * Math.PI) * smoother(u);
            float claw = window(s, SLASH - 90, SLASH + 60, 40, 60);
            p.legs(-1.0f * claw, 0.6f * claw);
            p.knees(-0.6f * claw + 0.8f * (1f - claw), 1.0f * (1f - claw));
            p.stretch *= 1f + 0.18f * claw;
            p.tail = lerp(p.tail, 2.4f, 0.7f);
        }
        // The climb: facing up at the star wolf on every blow.
        if (s >= CLIMB && s < SLAM) {
            p.roll += 0.2f * (float) Math.sin(s / 180.0);
            for (long b : BLOWS) hit(p, s, b + 4, 0.5f, 0.45f);
            for (int j = 0; j < BLOWS.length; j++) {
                float sw = pulse(s, BLOWS[j], 40f);
                if (j % 2 == 0) {
                    p.fl -= 1.1f * sw;
                    p.flk -= 0.8f * sw;
                } else {
                    p.fr -= 1.1f * sw;
                    p.frk -= 0.8f * sw;
                }
                p.spineTwist += (j % 2 == 0 ? 0.3f : -0.3f) * sw;
            }
        }
        // The slam: knocked over onto its back, falling like a stone; it lies in the crater; it rolls up onto its feet.
        hit(p, s, SLAM + 10, -1f, 1.3f);
        if (s >= SLAM && s < RISE + 400) {
            float over = (float) Math.PI * smooth(span(s, SLAM, SLAM + 220));
            float up = (float) Math.PI * backOut(span(s, RISE + 50, RISE + 380), 1.3f);
            p.roll += over + up;
            p.pitch -= 0.35f * (1f - smooth(span(s, CRASH, CRASH + 200)));
            if (s < RISE + 50) {
                float flail = s < CRASH ? 0.5f : 0.15f * (1f - span(s, CRASH, RISE));
                p.fl += flail * (float) Math.sin(s / 45.0);
                p.fr += flail * (float) Math.sin(s / 45.0 + 1.2);
                p.hl += flail * (float) Math.sin(s / 50.0 + 2.1);
                p.hr += flail * (float) Math.sin(s / 50.0 + 0.4);
                p.knees(flail * (1f + (float) Math.sin(s / 60.0)), flail * (1f + (float) Math.sin(s / 55.0 + 1)));
                p.head -= 0.4f;
            }
        }
        // Getting up: a shake from nose to tail.
        if (s >= RISE + 300 && s < 12540) {
            float u = span(s, RISE + 300, 12540);
            float sh = (float) Math.sin(u * Math.PI * 7) * (1f - u);
            p.headYaw += 0.6f * sh;
            p.roll += 0.12f * sh;
            p.spineTwist += 0.3f * sh;
            p.tailYaw -= 0.5f * sh;
            p.tail2Yaw -= 0.6f * sh;
        }
        // The howl that calls the pack.
        float howl = window(s, HOWL, 13300, 140, 220);
        if (howl > 0f) {
            p.head += -1.1f * howl + 0.04f * howl * (float) Math.sin(s / 60.0);
            p.pitch += 0.16f * howl;
            p.spine += 0.15f * howl;
            p.legs(-0.18f * howl, 0f);
            p.tail = lerp(p.tail, 1.9f, howl);
            p.headYaw *= 1f - howl;
        }
        // Bracing for the beam: crouched, front legs dug in, nose at the star wolf; pushed back, then the moon's power.
        if (s >= CHARGE && s < BOOM + 700) {
            float k = smooth(span(s, CHARGE, CHARGE + 250)) * (1f - smooth(span(s, BOOM + 300, BOOM + 700)));
            crouch(p, 0.55f * k);
            p.legs(-0.35f * k, 0.25f * k);
            p.knees(0.3f * k, 0.5f * k);
            float[] m = {p.x, p.y + MID, p.z};
            float dy = foe[1] + MID - m[1], dh = (float) Math.hypot(foe[0] - m[0], foe[2] - m[2]);
            p.head += -(float) Math.atan2(dy, dh) * k - 0.15f * k;
            p.headYaw *= 1f - k;
            float grind = window(s, BEAM_MEET, BOOM, 200, 100);
            p.x += 0.08f * grind * fbm(s / 25f, 21);
            p.y += 0.05f * grind * fbm(s / 25f, 22);
            p.spineTwist += 0.08f * grind * fbm(s / 30f, 23);
            float pw = window(s, POWER, POWER + 700, 120, 500);
            p.pitch += 0.15f * pw;
            p.squash *= 1f + 0.08f * pw;
            p.tail = lerp(p.tail, 2.0f, Math.max(pw, grind * 0.5f));
        }
        // Home: the last howl, and the turn that folds it into the dye.
        float h2 = window(s, HOWL2, ARRIVE + 5000, 150, 100);
        if (h2 > 0f) {
            p.head += -1.0f * h2;
            p.pitch += 0.1f * h2;
            p.tail = lerp(p.tail, 1.8f, h2);
            p.headYaw *= 1f - h2;
        }
        if (s > CONDENSE) {
            float c = span(s, CONDENSE, FORMED);
            p.yaw += 9f * c * c;
            p.dissolve = c;
            p.y += 1.5f * smooth(c);
            p.squash *= 1f - 0.4f * c * c;
        }
    }

    // ------------------------------------------------------------------ the star wolf's pose

    static float foeAim(float s) {
        float[] me = FOE_PATH.at(s), soul = SOUL_PATH.at(s);
        return faceTo(me, soul);
    }

    static Pose foeRaw(float s) {
        Pose p = new Pose();
        float[] v = FOE_PATH.vel(s);
        p.at(FOE_PATH.at(s));
        float[] soul = SOUL_PATH.at(s);
        p.yaw = smoothYaw(CelesteFight::foeAim, s, 20f);
        if (s < LAND) p.yaw = faceTo(FOE_FORM, ROCK);
        // Reeling from the lightning it cannot see coming, it does not turn to each dash - only after.
        if (s >= ZIGS[0] && s < HOVER) p.yaw = smoothYaw(CelesteFight::foeAim, Math.min(s, ZIGS[0]), 20f) + 0.5f * fbm(s / 200f, 33);
        float speed = groundSpeed(v);
        float airK = clamp01((p.y - 0.25f) / 0.9f);
        float ph = covered(FOE_STRIDES, s);
        float run = clamp01(speed / 8f) * (1f - airK);
        float gal = clamp01((speed - 14f) / 10f);
        gallop(p, ph / 9f + 0.3f, run * gal);
        trot(p, ph / 5f, run * (1f - gal));
        float sky = window(s, LIFTOFF + 150, SLAM, 250, 150);
        air(p, v[1], airK * (s < LAND ? 0.4f : 1f) * (1f - 0.6f * sky));
        if (airK > 0f && s >= LAND) p.pitch += airK * 0.5f * (1f - sky) * (float) Math.atan2(v[1] * 1000f, Math.max(4f, speed));
        float lean = Math.max(-0.45f, Math.min(0.45f, -turnRate(CelesteFight::foeAim, s) * speed * 0.0016f));
        p.roll += lean * (1f - airK * 0.5f);
        float look = -angleTo(p.yaw, faceTo(v3(p.x, p.y, p.z), soul));
        p.headYaw = Math.max(-0.7f, Math.min(0.7f, look)) * 0.8f;
        p.tailYaw = Math.max(-0.8f, Math.min(0.8f, turnRate(CelesteFight::foeAim, s - 60f) * 0.1f));
        p.tail = 1.45f + 0.4f * clamp01(speed / 30f) + 0.1f * fbm(s / 350f, 31);
        p.tail2 = 0.2f * fbm(s / 300f, 32);
        p.squash *= 1f + 0.015f * (float) Math.sin(s / 240.0 + 1) * (1f - run) * (1f - airK);
        for (float sp : FOE_SPRINGS) spring(p, s, sp);
        for (float[] l : FOE_LANDS) land(p, s, l[0], l[1]);
        actFoe(p, s, v, soul);
        secondary(p, FOE_PATH, s);
        return p;
    }

    static void actFoe(Pose p, float s, float[] v, float[] soul) {
        // Formed in the air, it drops - legs reaching, head down at the soul - and lands like a hammer. A growl after.
        if (s < LAND) {
            p.legs(-0.4f, -0.2f);
            p.knees(0.2f, 0.3f);
            p.head += 0.35f;
        }
        float growl = window(s, LAND + 300, CIRCLE, 100, 200);
        p.head += 0.25f * growl;
        p.pitch -= 0.06f * growl;
        p.y -= 0.3f * growl;
        p.spine -= 0.12f * growl;
        hit(p, s, CLASH + 60, -0.6f, 0.9f);
        if (aloft(s)) {
            float k = window(s, LIFTOFF + 150, SLAM, 250, 120);
            float dy = soul[1] - p.y, dh = (float) Math.hypot(soul[0] - p.x, soul[2] - p.z);
            p.pitch += 0.55f * (float) Math.atan2(dy, Math.max(1f, dh)) * k;
            hover(p, s, window(s, SKY - 100, DASH, 200, 60), 1.7f);
        }
        hit(p, s, ASC1 + 5, -0.5f, 0.55f);
        hit(p, s, ASC2, 0.4f, 0.4f);
        float glare = window(s, SKY, DASH, 250, 60);
        p.head += 0.35f * glare;
        p.spine -= 0.1f * glare;
        spring(p, s, DASH);
        rush(p, s, false);
        // It loses the barrage: thrown back end over end.
        hit(p, s, BREAK + 40, 0f, 1.3f);
        p.pitch += flip(s, BREAK + 40, BREAK + 520, 1f);
        // The lightning knocks it about - every blow from a side it is not facing.
        for (int i = 0; i < ZIGS.length; i++) {
            hit(p, s, ZIGS[i] + 4, i % 2 == 0 ? 0.7f : -0.7f, 0.55f);
            float k = expoOut(span(s, ZIGS[i], ZIGS[i] + 220));
            p.roll += (i % 2 == 0 ? 0.35f : -0.25f) * k;
            p.pitch += 0.12f * k;
        }
        if (s >= ZIGS[0] && s < SLASH) {
            float flail = 0.35f * (1f - span(s, ZIGS[0], SLASH));
            p.fl += flail * (float) Math.sin(s / 50.0);
            p.fr += flail * (float) Math.sin(s / 50.0 + 1.7);
            p.hl += flail * (float) Math.sin(s / 55.0 + 0.6);
            p.hr += flail * (float) Math.sin(s / 55.0 + 2.3);
            p.knees(0.5f, 0.5f);
        }
        // The crescent catches it: flung up into the climb, spinning.
        hit(p, s, SLASH + 14, 1f, 1.2f);
        p.roll += flip(s, SLASH + 14, CLIMB + 200, 1f);
        if (s >= CLIMB && s < SLAM) {
            p.roll += 0.2f * (float) Math.sin(s / 170.0 + 2);
            for (long b : BLOWS) hit(p, s, b + 4, -0.5f, 0.45f);
            for (int j = 0; j < BLOWS.length; j++) {
                float sw = pulse(s, BLOWS[j], 40f);
                if (j % 2 == 1) {
                    p.fl -= 1.0f * sw;
                    p.flk -= 0.8f * sw;
                } else {
                    p.fr -= 1.0f * sw;
                    p.frk -= 0.8f * sw;
                }
            }
        }
        // Over the top in a front flip and down onto the soul.
        p.pitch -= flip(s, FLIP, SLAM, 1f);
        if (s >= FLIP && s < SLAM + 200) {
            p.legs(-0.6f, -0.4f);
            p.knees(0.3f, 0.6f);
        }
        // Watching from the clearing's edge; then the roar that blows the pack apart.
        float rear = window(s, ROAR - 220, ROAR + 20, 180, 20);
        p.pitch += 0.45f * rear;
        p.head -= 0.6f * rear;
        p.legs(-0.45f * rear, 0f);
        p.knees(0.4f * rear, 0.3f * rear);
        float roar = s >= ROAR ? (float) Math.exp(-(s - ROAR) / 260.0) * (s < ROAR + 900 ? 1f : 0f) : 0f;
        p.pitch -= 0.18f * roar;
        p.head += 0.2f * roar;
        p.spine += 0.2f * roar;
        p.stretch *= 1f + 0.15f * roar;
        p.squash *= 1f - 0.08f * roar;
        p.x += 0.15f * roar * fbm(s / 20f, 41);
        // Hanging over the clearing for the beam: legs loose, bobbing, head down at the soul; shaking as it is driven back.
        if (s >= 14000) {
            float k = smooth(span(s, 14000, 14300));
            p.y += 0.35f * (float) Math.sin(s / 330.0) * k;
            p.legs(-0.25f * k, 0.35f * k);
            hover(p, s, 0.6f * k, 0.9f);
            float dy = soul[1] + MID - (p.y + MID), dh = (float) Math.hypot(soul[0] - p.x, soul[2] - p.z);
            p.head += -(float) Math.atan2(dy, dh) * k * 0.8f;
            p.headYaw *= 1f - k;
            float drive = span(s, DRIVE, BOOM);
            p.x += 0.12f * drive * fbm(s / 22f, 42);
            p.y += 0.1f * drive * fbm(s / 22f, 43);
            p.pitch += 0.2f * drive * drive;
            p.spineTwist += 0.2f * drive * fbm(s / 30f, 44);
        }
        p.on = s >= FORMED_FOE && s < BOOM;
    }

    // ------------------------------------------------------------------ the pack's ghosts

    static final int PACK_N = 6;

    static float ghostStart(int i) {
        return PACK + i * 70f;
    }

    static float ghostLeap(int i) {
        return 13180f + i * 20f;
    }

    static float ghostHit(int i) {
        return ROAR + 20f + i * 25f;
    }

    static float[] ghostFrom(int i) {
        return v3(-26f - (i % 3) * 2f, 0f, Z0 + 12f - i * 5f);
    }

    static float[] ghostSpring(int i) {
        return v3(4f + (i % 2) * 1.5f, 0f, Z0 - 3f + (i - 2.5f) * 1.2f);
    }

    static float[] ghostTo(int i) {
        return v3(FOE_WATCH[0] - 4.5f + (i % 2) * 1.5f, 2.5f + (i % 3) * 2.2f, FOE_WATCH[2] + (i - 2.5f) * 1.6f);
    }

    /** A ghost of the pack: galloping out of the woods, then the leap at the star wolf. Null when it is not there. */
    static Pose ghost(int i, float s) {
        float t0 = ghostStart(i), tl = ghostLeap(i), th = ghostHit(i);
        if (s < t0 || s >= th) return null;
        Pose p = new Pose();
        p.ws = 0.4f;
        float[] from = ghostFrom(i), at = ghostSpring(i), to = ghostTo(i);
        float vy;
        float[] dir;
        if (s < tl) {
            float u = span(s, t0, tl);
            float[] q = lerp3(from, at, u);
            p.at(q);
            dir = new float[]{at[0] - from[0], 0f, at[2] - from[2]};
            float dist = (float) Math.hypot(dir[0], dir[2]) * u;
            gallop(p, dist / 6f + i * 0.3f, 1f);
            vy = 0f;
        } else {
            float u = span(s, tl, th);
            float[] q = lerp3(at, to, u);
            q[1] += 4f * 3f * u * (1f - u);
            p.at(q);
            dir = new float[]{to[0] - at[0], to[1] - at[1], to[2] - at[2]};
            vy = ((to[1] - at[1]) + 12f * (1f - 2f * u)) / (th - tl);
            air(p, vy, 1f);
            p.pitch += 0.4f * (1f - 2f * u);
        }
        p.yaw = (float) Math.atan2(dir[0], -dir[2]);
        p.tail = 1.7f;
        p.dissolve = 1f - smooth(span(s, t0, t0 + 220));
        return p;
    }

    // ================================================================== the camera

    /**
     * The shots: {world ms, yaw, pitch, zoom, focus x, y, z, roll (degrees), follow}. Between them the camera runs on
     * splines, so it never starts or stops dead; {@code follow} hands the focus (and some of the framing) to the two of
     * them as they move.
     */
    static final float[][] SHOTS = {
            {0, -18f, -10f, 1.85f, 0f, 5.8f, Z0 - 1.5f, 0f, 0f},
            {1000, -15f, -6f, 1.55f, 1f, 7.5f, Z0 - 1f, 0f, 0f},
            {2100, -6f, 5f, 0.95f, 8f, 12.5f, Z0 - 4f, 0f, 0f},
            {2800, 2f, 1f, 0.92f, 12f, 10f, Z0 - 3f, 0f, 0f},
            {3330, 6f, -5f, 1.15f, 13.5f, 5.5f, Z0 - 1.5f, 0f, 0f},
            {3650, 2f, -7f, 1.02f, 8f, 4.5f, Z0, 0f, 0f},
            {4150, -6f, -6f, 1.1f, 5f, 4.5f, Z0 + 0.5f, 0f, 0f},
            {4950, 10f, -4f, 1.25f, 5f, 4.5f, Z0 + 1f, 0f, 0f},
            {LEAP, 8f, -3f, 1.38f, CLASH_AT[0], 6.5f, CLASH_AT[2], 0f, 0f},
            {CLASH, 6f, -2f, 1.55f, CLASH_AT[0], 7.6f, CLASH_AT[2], 0f, 0f},
            {5700, 2f, -6f, 1.0f, CLASH_AT[0], 5f, CLASH_AT[2], 0f, 0.4f},
            {LIFTOFF, 0f, -4f, 1.0f, CLASH_AT[0], 6f, CLASH_AT[2], 0f, 0.8f},
            // Up off the ground: the camera rises with them and tips up until the ground is gone below the frame.
            {ASC1, 0f, 2f, 1.05f, A1[0], A1[1], A1[2], 0f, 1f},
            {ASC2, 1f, 7f, 1.0f, SKYC[0], 28f, SKYC[2], 0f, 1f},
            {SKY, 0f, 9f, 1.28f, SKYC[0], SKYC[1], SKYC[2], 0f, 1f},
            {DASH, -1f, 8f, 1.28f, SKYC[0], SKYC[1], SKYC[2], 0f, 1f},
            {BARRAGE, 0f, 7f, 1.55f, SKYC[0], SKYC[1], SKYC[2], 0f, 1f},
            {WINDUP, 1f, 7f, 1.58f, SKYC[0], SKYC[1], SKYC[2], 0f, 1f},
            {BREAK + 120, 0f, 7f, 1.2f, SKYC[0], SKYC[1], SKYC[2], 0f, 1f},
            {ZIGS[0], -1f, 8f, 1.0f, FB[0], FB[1], FB[2], 0f, 0.6f},
            {ZIGS[ZIGS.length - 1], 1f, 8f, 1.02f, FB[0], FB[1], FB[2], 0f, 0.6f},
            {HOVER, 0f, 9f, 1.12f, FB[0], FB[1] + 2f, FB[2], 0f, 0.8f},
            {SLASH, 2f, 8f, 1.18f, FB[0], FB[1], FB[2], 0f, 0.8f},
            {CLIMB, 0f, 12f, 1.0f, SPIRAL[0], 42f, SPIRAL[2], 0f, 1f},
            {10200, 3f, 15f, 1.0f, SPIRAL[0], 58f, SPIRAL[2], 0f, 1f},
            {TOP, 4f, 17f, 0.95f, SPIRAL[0], 70f, SPIRAL[2], 0f, 1f},
            {FLIP, 3f, 18f, 0.9f, SPIRAL[0], 73f, SPIRAL[2], 0f, 1f},
            {SLAM, 2f, 16f, 1.0f, SPIRAL[0], 72f, SPIRAL[2], 0f, 1f},
            // The fall: after the soul, tipping down until the ground comes back up at it.
            {11200, 0f, 4f, 1.0f, SPIRAL[0], 55f, SPIRAL[2], 0f, 1f},
            {11500, -4f, -4f, 1.05f, CRATER[0], 20f, CRATER[2], 0f, 1f},
            {CRASH, -8f, -8f, 1.25f, CRATER[0], 3.5f, CRATER[2], 0f, 0f},
            {RISE, -10f, -5f, 1.4f, CRATER[0], 3.8f, CRATER[2], 0f, 0f},
            {12500, -12f, -6f, 1.3f, CRATER[0] + 1f, 4.5f, CRATER[2] - 1f, 0f, 0f},
            {12800, -16f, -8f, 0.92f, 2f, 5f, Z0, 0f, 0f},
            {13400, -6f, -6f, 1.05f, 11f, 6f, Z0 - 2f, 0f, 0f},
            {13620, -4f, -5f, 1.2f, 15f, 6.5f, Z0 - 3f, 0f, 0f},
            {14000, -10f, -6f, 0.98f, 3f, 5f, Z0 - 1f, 0f, 0f},
            {14700, 0f, -3f, 1.08f, 0.5f, 5f, Z0 - 2f, 0f, 0f},
            {16800, -8f, -2f, 1.22f, -3f, 4.8f, Z0 - 1f, 0f, 0f},
            {17100, -12f, 4f, 1.55f, SOUL_BEAM[0] - 2.5f, 4.5f, SOUL_BEAM[2], 0f, 0f},
            {17500, -6f, -1f, 1.15f, -3f, 5f, Z0 - 1f, 0f, 0f},
            {BOOM, 0f, -3f, 1.3f, FOE_BEAM[0], FOE_BEAM[1] + 6f, FOE_BEAM[2], 0f, 0f},
            {18500, 0f, -2f, 1.05f, 2f, 9f, Z0 - 3f, 0f, 0f},
            {BACK, -6f, 4f, 0.95f, 0f, 10f, Z0 - 3f, 0f, 0f},
            {LANDED, -12f, -6f, 1.3f, -1f, 5f, Z0, 0f, 0f},
            {ARRIVE, -18f, -10f, 1.85f, 0f, 5.8f, Z0 - 1.5f, 0f, 0f},
            {ARRIVE + 6000, -18f, -10f, 1.85f, 0f, 5.8f, Z0 - 1.5f, 0f, 0f},
    };
    static final Track CAM_A, CAM_F, CAM_R;

    static {
        Path a = new Path(), f = new Path(), r = new Path();
        for (float[] k : SHOTS) {
            a.to(k[0], k[1], k[2], k[3]);
            f.to(k[0], k[4], k[5], k[6]);
            r.to(k[0], k[7], k[8], 0f);
        }
        CAM_A = a.build();
        CAM_F = f.build();
        CAM_R = r.build();
    }

    /** What the camera follows: their middles, or the soul's alone when the star wolf is not there or it falls. */
    static float[] subject(Pose sp, Pose fp, float s) {
        float[] a = centre(sp);
        if (!fp.on) return a;
        float[] b = centre(fp);
        float w = 0.5f * (1f - smooth(span(s, SLAM, SLAM + 250)));
        return new float[]{lerp(a[0], b[0], w), lerp(a[1], b[1], w) + 0.5f, lerp(a[2], b[2], w)};
    }

    /** {yaw, pitch, zoom, fx, fy, fz, roll} at world {@code s}, real {@code r}. The camera never spins: it eases. */
    static float[] cam(float s, float r, Pose sp, Pose fp) {
        float[] A = CAM_A.at(s), F = CAM_F.at(s), R = CAM_R.at(s);
        float follow = clamp01(R[1]);
        float yaw = A[0], pitch = A[1], zoom = A[2], roll = R[0];
        float fx = F[0], fy = F[1], fz = F[2];
        if (follow > 0f) {
            float[] sub = subject(sp, fp, s);
            fx = lerp(fx, sub[0], follow);
            fy = lerp(fy, sub[1], follow);
            fz = lerp(fz, sub[2], follow);
            if (fp.on && s < SLAM) {
                float sep = (float) Math.sqrt(sq(centre(sp), centre(fp)));
                zoom *= lerp(1f, Math.max(0.72f, Math.min(1.3f, 22f / (sep + 12f))), follow);
            }
        }
        // Bullet time: the camera eases a little way round the frozen clash, and back; at the blast it pushes in.
        float c = slowAt(r, CLASH);
        if (c >= 0f) yaw += 28f * smoother(c);
        else if (s > CLASH + 60 && s < CLASH + 400) yaw += 28f * (1f - smoother(span(s, CLASH + 60, CLASH + 400)));
        float b = slowAt(r, BOOM);
        if (b >= 0f) zoom *= 1f + 0.22f * (float) Math.sin(Math.PI * 0.5 * Math.min(1f, b * 1.4f));
        else if (s > BOOM + 260 && s < BOOM + 700) zoom *= 1f + 0.22f * (1f - smoother(span(s, BOOM + 260, BOOM + 700)));
        float k = slowAt(r, BREAK);
        if (k >= 0f) zoom *= 1f + 0.1f * (float) Math.sin(Math.PI * k);
        // Every hit kicks it in.
        zoom *= 1f + punch(s);
        // Held by a hand: a drift that never repeats.
        if (!ChopScene.calm) {
            yaw += 0.7f * fbm(s / 900f, 71);
            pitch += 0.5f * fbm(s / 1100f, 72);
        }
        return new float[]{yaw, pitch, zoom, fx, fy, fz, roll};
    }

    static float sq(float[] a, float[] b) {
        float dx = a[0] - b[0], dy = a[1] - b[1], dz = a[2] - b[2];
        return dx * dx + dy * dy + dz * dz;
    }

    /** Every hit: {world ms, how hard}. */
    static final float[][] HITS;

    static {
        List<float[]> h = new ArrayList<>();
        h.add(new float[]{LAND, 0.8f});
        h.add(new float[]{CLASH, 1.4f});
        h.add(new float[]{ASC1, 0.8f});
        h.add(new float[]{ASC2, 0.6f});
        for (long t : RUSH_HITS) h.add(new float[]{t, 0.22f});
        h.add(new float[]{BREAK, 1.5f});
        for (long t : ZIGS) h.add(new float[]{t, 0.6f});
        h.add(new float[]{SLASH, 1.3f});
        for (long t : BLOWS) h.add(new float[]{t, 0.5f});
        h.add(new float[]{SLAM, 1.1f});
        h.add(new float[]{CRASH, 1.6f});
        h.add(new float[]{ROAR, 0.9f});
        h.add(new float[]{BEAM_MEET, 1.0f});
        h.add(new float[]{POWER, 0.9f});
        h.add(new float[]{BOOM, 1.8f});
        h.add(new float[]{FORMED, 0.5f});
        h.sort((p, q) -> Float.compare(p[0], q[0]));
        HITS = h.toArray(new float[0][]);
    }

    static float punch(float s) {
        float z = 0f;
        for (float[] h : HITS) {
            float d = s - h[0];
            if (d < 0f || d > 400f) continue;
            z = Math.max(z, 0.07f * h[1] * (float) Math.exp(-d / 90f));
        }
        return z;
    }

    /** How hard the screen shakes, by the frame: every hit, the beam's grind growing, the blast. */
    static float shakeAmp(float s) {
        float amp = 0f;
        for (float[] h : HITS) {
            float d = s - h[0];
            if (d < 0f || d > 600f) continue;
            amp = Math.max(amp, 0.011f * h[1] * (float) Math.exp(-d / 160f));
        }
        if (s >= BEAM_MEET && s < BOOM) amp = Math.max(amp, 0.0025f + 0.004f * span(s, BEAM_MEET, BOOM));
        return amp;
    }

    /** The fight's camera, this frame's poses, and the light the soul gives off. */
    static void camera(SlayerTimeline tl, long t, long since, int w, int h) {
        rNow = since;
        float s = world(since);
        sNow = s;
        soulNow = soul(s);
        foeNow = foe(s);
        soulRig = rig(soulNow);
        foeRig = foeNow.on ? rig(foeNow) : null;
        poweredNow = powered(s);
        float[] cm = cam(s, since, soulNow, foeNow);
        // The first frame is where the Hunt's camera was, its slow sway included, so nothing jumps.
        cm[0] += 2f * (float) Math.sin(t / 2600.0) * (1f - smooth(span(s, 0, 1300)) + smooth(span(s, CONDENSE, ARRIVE)));
        SlayerScene.camera(cm[0], cm[1], cm[2], cm[3], cm[4], cm[5], tl, t, w, h);
        ChopScene.roll((float) Math.toRadians(cm[6]));
        if (!ChopScene.calm) {
            float amp = shakeAmp(s) * h * SlayerScene.shake;
            ChopScene.sx0 += amp * fbm(since / 18f, 81);
            ChopScene.sy0 += amp * fbm(since / 18f, 82);
        }
        float[] c = centre(soulNow);
        soulCentre[0] = c[0];
        soulCentre[1] = c[1];
        soulCentre[2] = c[2];
        soulFacing = soulNow.yaw;
    }

    // ================================================================== the sky (2D, behind everything, as the Hunt's)

    /** The moon on the screen: {world ms, x (of w), y (of h), scale}. Low and huge as they climb at it. */
    static final float[][] MOON_KEYS = {
            {0, 0.52f, 0.15f, 1f}, {1000, 0.52f, 0.13f, 1.1f}, {2100, 0.6f, 0.17f, 1.35f}, {2800, 0.66f, 0.12f, 1.2f},
            {3650, 0.72f, 0.12f, 1.1f}, {CLASH, 0.6f, 0.1f, 1.1f}, {LIFTOFF, 0.62f, 0.12f, 1.15f}, {SKY, 0.74f, 0.2f, 1.5f},
            {BREAK, 0.72f, 0.2f, 1.55f}, {SLASH, 0.68f, 0.2f, 1.6f}, {CLIMB, 0.6f, 0.18f, 1.65f}, {10200, 0.52f, 0.25f, 1.95f},
            {FLIP, 0.5f, 0.38f, 2.6f}, {SLAM, 0.5f, 0.36f, 2.5f}, {11300, 0.55f, 0.18f, 1.6f}, {CRASH, 0.58f, 0.08f, 1.2f},
            {14700, 0.62f, 0.1f, 1.15f}, {POWER, 0.6f, 0.12f, 1.3f}, {BOOM, 0.58f, 0.12f, 1.15f}, {BACK, 0.55f, 0.2f, 1.3f},
            {LANDED, 0.53f, 0.15f, 1.05f}, {ARRIVE, 0.52f, 0.15f, 1f}, {ARRIVE + 6000, 0.52f, 0.15f, 1f}};
    static final Track MOON;

    static {
        Path m = new Path();
        for (float[] k : MOON_KEYS) m.to(k[0], k[1], k[2], k[3]);
        MOON = m.build();
    }

    static float[] moonAt(SlayerTimeline tl, long t, long since, int w, int h) {
        float[] m = MOON.at(world(since));
        return new float[]{w * m[0], h * m[1]};
    }

    static float moonScale(long since) {
        return MOON.at(world(since))[2];
    }

    /**
     * The moon (0.4.40 - the user: no pixel art, the Hunt's sky gone): a smooth full moon ({@link CelesteFx#moonTexture}),
     * added to what is behind it as the game draws its moon, far behind everything in the world where the 2D one hung,
     * with its light round it - the more as it answers, flaring when it lends the soul its power - turning celeste from
     * the power-up.
     */
    static void moon(SvenRaster k, SlayerTimeline tl, long t, long since, int w, int h, float s, float fade) {
        float[] m = moonAt(tl, t, since, w, h);
        float r = moonRadiusPx(since, h);
        float[] at = unproject(m[0], m[1], -45f);
        float size = 2f * r / ChopScene.size;
        float turned = clamp01((s - POWER + 600) / 900f);
        int tint = ChopScene.mix(0xE8EEFF, CELESTE, 0.6f * turned);
        float glow = 0.25f + 0.2f * clamp01((s - 1000) / 1500f) + 0.35f * window(s, POWER - 300, POWER + 900, 200, 600);
        CelesteFx.glow(k, at[0], at[1], at[2], size * 2.2f, ChopScene.mix(0x9FB6E0, CELESTE, 0.5f + 0.5f * turned), glow * 0.55f * fade);
        // The disc is 0.92 of its texture across.
        CelesteFx.sprite(k, CelesteFx.MOON, 0, at[0], at[1], at[2], size / 0.92f, 0f, tint, fade);
    }


    // ================================================================== the ground (2D, laid on the ground's plane)

    /** What lies on the ground: each wolf's light under it, the crater's shadow, the beam's light. */
    static void ground(ChopScene.Canvas c, SlayerTimeline tl, long t, long since, int w, int h) {
        float s = sNow, fade = tl.fadeOut(t);
        if (foeNow.on) {
            float near = clamp01(1f - foeNow.y / 14f);
            Polish.pool(c, foeNow.x, 0.07f, foeNow.z, 9f, 7f, CELESTE, 0.4f * near * fade);
        }
        float sn = clamp01(1f - soulNow.y / 14f);
        Polish.pool(c, soulNow.x, 0.07f, soulNow.z + 0.5f, 9f, 7f, poweredNow > 0.5f ? CELESTE : SOUL, 0.45f * sn * fade * (1f - soulNow.dissolve));
        float land = window(s, LAND, LAND + 1400, 30, 1200);
        if (land > 0f) Polish.pool(c, FOE_LAND[0], 0.08f, FOE_LAND[2], 13f, 9f, PALE, 0.5f * land);
        if (s >= CRASH) {
            float k = clamp01((s - CRASH) / 120f) * fade;
            Polish.shadow(c, CRATER[0], 0.09f, CRATER[2], 8f, 6f, 0.75f * k);
            Polish.pool(c, CRATER[0], 0.1f, CRATER[2], 7f, 5f, SOUL, 0.45f * k * (1f - span(s, CRASH + 600, HOWL + 600)));
        }
        if (s >= BEAM_MEET && s < BOOM + 900) {
            float k = clamp01((s - BEAM_MEET) / 200f) * (1f - span(s, BOOM, BOOM + 900));
            float[] mp = meetPoint(s);
            Polish.pool(c, mp[0], 0.09f, mp[2], 12f, 7f, poweredNow > 0.5f ? PALE : CELESTE, 0.55f * k);
        }
        float pw = window(s, POWER, POWER + 1500, 60, 1200);
        if (pw > 0f) Polish.pool(c, soulNow.x, 0.1f, soulNow.z, 14f, 9f, PALE, 0.6f * pw);
    }

    // ================================================================== the light

    static void lights(SlayerTimeline tl, long t, long since) {
        float s = sNow;
        if (foeNow.on) {
            float[] fc = centre(foeNow);
            SvenRaster.light(fc[0], fc[1], fc[2], 22f, CELESTE, 0.5f);
        }
        SvenRaster.light(soulCentre[0], soulCentre[1], soulCentre[2], 20f, poweredNow > 0.5f ? CELESTE : SOUL, 0.55f * (1f - soulNow.dissolve));
        for (int i = 0; i < HITS.length; i++) {
            float[] hh = HITS[i];
            float d = s - hh[0];
            if (d < 0f || d > 500f || hh[1] < 0.3f && d > 150f) continue;
            float[] at = hitAtIndex(i);
            SvenRaster.light(at[0], at[1], at[2], 18f + 10f * hh[1], PALE, 0.8f * hh[1] * (1f - d / 500f));
        }
        if (s >= BEAM && s < BOOM + 200) {
            float[] mp = meetPoint(s);
            SvenRaster.light(mp[0], mp[1], mp[2], 28f, PALE, 0.65f);
        }
        float boom = window(s, BOOM, BOOM + 1500, 10, 1300);
        if (boom > 0f) SvenRaster.light(FOE_BEAM[0], FOE_BEAM[1] + MID, FOE_BEAM[2], 45f, PALE, 0.95f * boom);
    }

    /** Where a hit at {@code at} lands: between their heads. */
    static float[] hitPoint(float at) {
        Pose sp = soul(at), fp = foe(at);
        if (at >= BOOM - 1) return new float[]{FOE_BEAM[0], FOE_BEAM[1] + MID, FOE_BEAM[2]};
        if (at == CRASH) return new float[]{CRATER[0], 1f, CRATER[2]};
        if (at == LAND) return new float[]{FOE_LAND[0], 1f, FOE_LAND[2]};
        if (at == FORMED) return DYE_AT.clone();
        if (at == POWER) return centre(sp);
        if (at == ROAR) return rig(fp).muzzle();
        if (at == BEAM_MEET) return meetPoint(at);
        Rig rs = rig(sp), rf = fp.on ? rig(fp) : null;
        // The barrage and the break: paw on paw, between their front paws.
        if (rf != null && at >= BARRAGE && at <= BREAK) return lerp3(lerp3(rs.paw(true), rs.paw(false), 0.5f), lerp3(rf.paw(true), rf.paw(false), 0.5f), 0.5f);
        // A dash or the crescent: on the star wolf's side, where the claws went by.
        if (rf != null && (isZig(at) || at == SLASH)) return lerp3(rs.c, rf.c, 0.62f);
        float[] a = rs.muzzle(), b = rf != null ? rf.muzzle() : a;
        return lerp3(a, b, 0.5f);
    }

    static boolean isZig(float at) {
        for (long z : ZIGS) if (z == at) return true;
        return false;
    }

    static boolean isRush(float at) {
        for (long z : RUSH_HITS) if (z == at) return true;
        return false;
    }

    // ================================================================== the beams' meeting point

    /** How far from the soul's muzzle to the star wolf's the beams meet, 0..1. */
    static float meetK(float s) {
        if (s < BEAM_MEET) return 0.5f;
        if (s < POWER) return 0.5f - 0.32f * smoother(span(s, BEAM_MEET + 250, POWER - 150)) + 0.015f * fbm(s / 120f, 51);
        if (s < DRIVE) return 0.18f + 0.01f * fbm(s / 90f, 52);
        return lerp(0.18f, 1f, (float) Math.pow(span(s, DRIVE, BOOM), 1.7));
    }

    static float[] soulMuzzle(float s) {
        return s == sNow && soulRig != null ? soulRig.muzzle() : rig(soul(s)).muzzle();
    }

    static float[] foeMuzzle(float s) {
        float at = Math.min(s, BOOM - 1);
        return at == sNow && foeRig != null ? foeRig.muzzle() : rig(foe(at)).muzzle();
    }

    static float[] foeChest(float s) {
        float at = Math.min(s, BOOM - 1);
        return at == sNow && foeRig != null ? foeRig.chest() : rig(foe(at)).chest();
    }

    /**
     * Where the soul's beam is aimed: the star wolf's muzzle while the two beams push, sliding down to its chest over the
     * last of the drive, so the beam that goes through goes through its chest (the user), not its snout.
     */
    static float[] beamAim(float s) {
        float k = smoother(span(s, BOOM - 450, BOOM));
        return k <= 0f ? foeMuzzle(s) : lerp3(foeMuzzle(s), foeChest(s), k);
    }

    static float[] meetPoint(float s) {
        return lerp3(soulMuzzle(s), beamAim(s), meetK(s));
    }

    /** How far the soul has taken the moon's colour, 0..1 (from the power-up on). */
    static float powered(float s) {
        return smooth(span(s, POWER, POWER + 220)) * (1f - smooth(span(s, BOOM + 1500, BACK + 300)));
    }

    public static float powered(long since) {
        return powered(world(since));
    }

    // ================================================================== the models (the woods' raster)

    /**
     * The star wolf in the woods' raster (one object, outlined in its own light): its parts arriving one by one as its
     * stars land; then whole, with afterimages when it moves too fast to see; then its cubes as it shatters. And the
     * dirt and stone the fight throws up.
     */
    static int models(SvenRaster k, SlayerTimeline tl, long t, long since, int id) {
        if (impact(since)) return id;
        float s = sNow;
        if (s >= FALL && s < FORMED_FOE + 40) assembling(k, s);
        else if (foeNow.on) {
            k.r.object = FOE_ID;
            SvenScene.drawWolf(k, foeRig.parts, SvenScene.S_STAR, 1f, 1f, 1f, 0.2f + 0.12f * (float) Math.sin(t / 160.0) + flashOn(s) * 0.6f, CELESTE);
        } else if (s >= BOOM && s < BACK + 600) {
            voxels(k, tl, s);
        }
        k.r.object = 0;
        k.r.dissolve = 0f;
        debris(k, tl, s);
        k.r.object = 0;
        return id;
    }

    /** A flash of the wolves' own light on every hit. */
    static float flashOn(float s) {
        float f = 0f;
        for (float[] hh : HITS) {
            float d = s - hh[0];
            if (d >= 0f && d < 160f) f = Math.max(f, 1f - d / 160f);
        }
        return f;
    }

    /** The star wolf coming together: each part where its star lands, growing out of the flash. */
    static void assembling(SvenRaster k, float s) {
        Pose p = foe(FORMED_FOE);
        List<SvenScene.Part> parts = rig(p).parts;
        k.r.object = FOE_ID;
        for (int j = 0; j < parts.size(); j++) {
            // A lower leg comes with its upper, the tail's tip with its root.
            int parent = j >= 11 && j <= 14 ? j - 9 : j == 15 ? 6 : j;
            int i = -1;
            for (int st = 0; st < STAR_PART.length; st++) if (STAR_PART[st] == parent) i = st;
            if (i < 0) continue;
            float d = s - partArrives(i);
            if (d < 0f) continue;
            SvenScene.Part q = parts.get(j);
            float g = backOut(clamp01(d / 140f), 2.2f);
            float sc = 0.25f + 0.75f * g;
            k.box(q.cx, q.cy, q.cz, q.X, q.Y, q.Z, q.hx * sc, q.hy * sc, q.hz * sc, SvenScene.S_STAR, q.rects, 1f, 1f, 1f,
                    0.25f + 0.75f * (float) Math.exp(-d / 110f), PALE);
        }
    }

    /**
     * Ghosts of where it just was while it moves too fast to see: three copies of it, each further back and fainter, as
     * light added onto the scene - never a dither.
     */
    static void afterimages(SvenRaster k, float s, boolean soul) {
        Track tr = soul ? SOUL_PATH : FOE_PATH;
        float sp = speedOf(tr, s);
        if (sp < 24f) return;
        float k0 = clamp01((sp - 24f) / 22f);
        for (int g = 1; g <= 3; g++) {
            float at = s - g * 24f;
            Pose past = soul ? soul(at) : foe(at);
            if (!soul && !past.on) continue;
            k.r.faceAlpha = Math.round(255 * k0 * (0.42f - 0.11f * g));
            SvenScene.drawWolf(k, parts(past), soul ? slotSoul() : SvenScene.S_STAR, 1f, 1f, 1f, 0.85f, soul ? (poweredNow > 0.5f ? CELESTE : SOUL) : CELESTE);
        }
        k.r.faceAlpha = 255;
    }

    /** The pack: ghosts of wolves, light and nothing else - bright where two of their parts overlap, as a spirit would be. */
    static void packGhosts(SvenRaster k, float s) {
        for (int i = 0; i < PACK_N; i++) {
            Pose g = ghost(i, s);
            if (g == null) continue;
            k.r.faceAlpha = Math.round(170 * (1f - g.dissolve));
            SvenScene.drawWolf(k, parts(g), SvenScene.S_SOUL, 1f, 1f, 1f, 0.7f, SOUL);
        }
        k.r.faceAlpha = 255;
    }

    static int slotSoul() {
        return poweredNow > 0.5f ? SvenScene.S_SOUL_CEL : SvenScene.S_SOUL;
    }

    // ------------------------------------------------------------------ the shatter: cubes of its own skin

    /** One cube: where it starts, its size along the part's axes, its part, its texel corner on each face, its kick. */
    static final class Voxel {
        float[] p0, v0, X, Y, Z, spin;
        float hx, hy, hz, w, delay;
        int[][] rects;
    }

    static List<Voxel> voxels;

    /** The star wolf as it was hit, cut into cubes of two of its pixels each, the surface ones only. Made once. */
    static List<Voxel> voxelsOf() {
        if (voxels != null) return voxels;
        List<Voxel> out = new ArrayList<>();
        Pose at = foe(BOOM - 1);
        Rig r = rig(at);
        float[] c = r.c;
        float[] from = soulMuzzle(BOOM - 1);
        float[] push = {c[0] - from[0], c[1] - from[1], c[2] - from[2]};
        CelesteFx.norm(push);
        int n = 0;
        for (SvenScene.Part q : r.parts) {
            int nx = Math.max(1, Math.round(q.hx * 2f / (2f * WS))), ny = Math.max(1, Math.round(q.hy * 2f / (2f * WS))),
                    nz = Math.max(1, Math.round(q.hz * 2f / (2f * WS)));
            for (int ix = 0; ix < nx; ix++) {
                for (int iy = 0; iy < ny; iy++) {
                    for (int iz = 0; iz < nz; iz++) {
                        boolean surface = ix == 0 || iy == 0 || iz == 0 || ix == nx - 1 || iy == ny - 1 || iz == nz - 1;
                        if (!surface) continue;
                        Voxel v = new Voxel();
                        float ox = (ix + 0.5f - nx / 2f) * q.hx * 2f / nx, oy = (iy + 0.5f - ny / 2f) * q.hy * 2f / ny, oz = (iz + 0.5f - nz / 2f) * q.hz * 2f / nz;
                        v.p0 = new float[]{q.cx + q.X[0] * ox + q.Y[0] * oy + q.Z[0] * oz, q.cy + q.X[1] * ox + q.Y[1] * oy + q.Z[1] * oz,
                                q.cz + q.X[2] * ox + q.Y[2] * oy + q.Z[2] * oz};
                        v.X = q.X;
                        v.Y = q.Y;
                        v.Z = q.Z;
                        v.hx = q.hx / nx;
                        v.hy = q.hy / ny;
                        v.hz = q.hz / nz;
                        float[] out0 = {v.p0[0] - c[0], v.p0[1] - c[1], v.p0[2] - c[2]};
                        CelesteFx.norm(out0);
                        float sp = 10f + 22f * rnd(77, n, 1);
                        v.v0 = new float[]{(out0[0] * 0.8f + push[0] * 1.1f + (rnd(77, n, 2) - 0.5f)) * sp,
                                (out0[1] * 0.8f + push[1] * 1.1f + 0.35f + (rnd(77, n, 3) - 0.3f)) * sp,
                                (out0[2] * 0.8f + push[2] * 1.1f + (rnd(77, n, 4) - 0.5f)) * sp};
                        v.spin = new float[]{rnd(77, n, 5) - 0.5f, rnd(77, n, 6) - 0.5f, rnd(77, n, 7) - 0.5f};
                        CelesteFx.norm(v.spin);
                        v.w = 4f + 10f * rnd(77, n, 8);
                        v.delay = 260f * rnd(77, n, 9);
                        // Its texels: two of the part's on each face, where it sat.
                        int[] idx = {ix, iy, iz};
                        int[][] rects = new int[6][];
                        for (int fi = 0; fi < 6; fi++) {
                            int[] fr = q.rects[fi];
                            if (fr == null) continue;
                            int axis = fi / 2, ua = axis == 1 ? 0 : (axis == 0 ? 2 : 0), va = axis == 1 ? 2 : 1;
                            int tu = Math.min(Math.max(0, Math.abs(fr[2]) - 2), idx[ua] * 2), tv = Math.min(Math.max(0, Math.abs(fr[3]) - 2), idx[va] * 2);
                            rects[fi] = new int[]{fr[0] + tu, fr[1] + tv, Math.min(2, Math.abs(fr[2])), Math.min(2, Math.abs(fr[3]))};
                        }
                        v.rects = rects;
                        out.add(v);
                        n++;
                    }
                }
            }
        }
        voxels = out;
        return out;
    }

    /** Where a cube of the shattered wolf is: blown out, slowing, then pulled up to the sky as a star. */
    static float[] voxelAt(Voxel v, float s) {
        float d = Math.max(0f, s - BOOM) / 1000f;
        float[] p = CelesteFx.fly(v.p0, v.v0, 3.2f, 3f, d);
        float rise = span(s, STARRISE + v.delay, STARRISE + v.delay + 900f);
        p[1] += 60f * cubicIn(rise);
        p[0] += 6f * cubicIn(rise) * (v.spin[0]);
        return p;
    }

    static void voxels(SvenRaster k, SlayerTimeline tl, float s) {
        k.r.object = FOE_ID;
        for (Voxel v : voxelsOf()) {
            float rise = span(s, STARRISE + v.delay, STARRISE + v.delay + 500f);
            if (rise >= 1f) continue;
            float[] p = voxelAt(v, s);
            float d = Math.max(0f, s - BOOM) / 1000f;
            float ang = v.w * (1f - (float) Math.exp(-2.2f * d)) / 2.2f;
            float[][] ax = rotate(new float[][]{v.X, v.Y, v.Z}, v.spin, ang);
            float sc = 1f - 0.7f * rise;
            float hot = (float) Math.exp(-(s - BOOM) / 180.0) + rise;
            k.box(p[0], p[1], p[2], ax[0], ax[1], ax[2], v.hx * sc, v.hy * sc, v.hz * sc, SvenScene.S_STAR, v.rects, 1f, 1f, 1f,
                    Math.min(1f, 0.3f + hot), PALE);
        }
    }

    /** Axes turned about a unit axis by an angle (Rodrigues). */
    static float[][] rotate(float[][] axes, float[] n, float ang) {
        float c = (float) Math.cos(ang), sn = (float) Math.sin(ang), t1 = 1f - c;
        float[][] out = new float[3][];
        for (int i = 0; i < 3; i++) {
            float[] a = axes[i];
            float d = a[0] * n[0] + a[1] * n[1] + a[2] * n[2];
            float[] cr = CelesteFx.cross(n, a);
            out[i] = new float[]{a[0] * c + cr[0] * sn + n[0] * d * t1, a[1] * c + cr[1] * sn + n[1] * d * t1, a[2] * c + cr[2] * sn + n[2] * d * t1};
        }
        return out;
    }

    // ------------------------------------------------------------------ debris: real blocks, with weight and a bounce

    /** {world ms thrown, x, y, z, how many, how hard, how far round (spread)}. */
    static final float[][] THROWS = {
            {LAND, FOE_LAND[0], 0.4f, FOE_LAND[2], 12, 1.0f},
            {SKID + 140, SOUL_SKID[0], 0.4f, SOUL_SKID[2], 4, 0.5f},
            {SKID + 140, FOE_SKID[0], 0.4f, FOE_SKID[2], 4, 0.5f},
            {LIFTOFF, SOUL_SKID[0], 0.4f, SOUL_SKID[2], 7, 0.85f},
            {LIFTOFF, FOE_SKID[0], 0.4f, FOE_SKID[2], 7, 0.85f},
            {CRASH, CRATER[0], 0.3f, CRATER[2], 30, 1.5f},
            {12500, FOE_WATCH[0], 0.4f, FOE_WATCH[2], 8, 0.8f},
    };

    static final float GRAVITY = 42f;

    /** A thrown block's state at world {@code s}: {x, y, z, spin angle, gone 0..1}, stepped from its throw. */
    static float[] block(int th, int i, float s) {
        float[] T = THROWS[th];
        long seed = 9100 + th * 101L;
        double ang = rnd(seed, i, 1) * Math.PI * 2;
        float hard = T[5], size = 0.45f + 0.35f * rnd(seed, i, 2);
        float out = (5f + 9f * rnd(seed, i, 3)) * hard, up = (9f + 14f * rnd(seed, i, 4)) * hard;
        float x = T[1] + (float) Math.cos(ang) * 0.8f, y = T[2] + size, z = T[3] + (float) Math.sin(ang) * 0.8f;
        float vx = (float) Math.cos(ang) * out, vy = up, vz = (float) Math.sin(ang) * out * 0.8f;
        float spin = 0f, w = (rnd(seed, i, 5) - 0.5f) * 18f;
        float dt = 0.01f, left = (s - T[0]) / 1000f, rest = -1f;
        int steps = (int) Math.min(400, left / dt);
        for (int k = 0; k < steps; k++) {
            vy -= GRAVITY * dt;
            x += vx * dt;
            y += vy * dt;
            z += vz * dt;
            spin += w * dt;
            if (y < size) {
                y = size;
                if (vy < -3f) {
                    vy = -vy * 0.3f;
                    vx *= 0.6f;
                    vz *= 0.6f;
                    w *= 0.5f;
                } else {
                    vy = 0f;
                    vx *= 0.85f;
                    vz *= 0.85f;
                    w *= 0.8f;
                    if (rest < 0f && Math.abs(vx) + Math.abs(vz) < 0.4f) rest = k * dt;
                }
            }
        }
        float gone = rest < 0f ? 0f : clamp01((left - rest - 1.2f) / 0.6f);
        return new float[]{x, y, z, spin, gone, size};
    }

    static void debris(SvenRaster k, SlayerTimeline tl, float s) {
        boolean snow = com.butcher.Seasonal.christmas();
        int[] slots = {CelesteFx.COARSE, CelesteFx.COARSE, CelesteFx.PODZOL, CelesteFx.DIRT, CelesteFx.COARSE, CelesteFx.COARSE};
        int[][] rects = {{0, 0, 16, 16}, {0, 0, 16, 16}, {0, 0, 16, 16}, {0, 0, 16, 16}, {0, 0, 16, 16}, {0, 0, 16, 16}};
        int obj = 61_000;
        for (int th = 0; th < THROWS.length; th++) {
            float[] T = THROWS[th];
            if (s < T[0] || s > T[0] + 4000f) continue;
            for (int i = 0; i < (int) T[4]; i++) {
                float[] b = block(th, i, s);
                if (b[4] >= 1f) continue;
                k.r.object = obj++;
                float size = b[5] * (1f - smooth(b[4]));
                if (size < 0.03f) continue;
                long seed = 9100 + th * 101L;
                float[] n = {rnd(seed, i, 6) - 0.5f, rnd(seed, i, 7) - 0.5f, rnd(seed, i, 8) - 0.5f};
                CelesteFx.norm(n);
                float[][] ax = rotate(new float[][]{{1f, 0f, 0f}, {0f, 1f, 0f}, {0f, 0f, 1f}}, n, b[3]);
                k.box(b[0], b[1] - (b[5] - size), b[2], ax[0], ax[1], ax[2], size, size, size, slots, rects, 0.8f, 0.85f, 1f, 0f, 0,
                        snow ? SvenScene.S_SNOW : -1, -1);
            }
        }
        levitating(k, s, obj, slots, rects, snow);
        k.r.dissolve = 0f;
    }

    /** The moon's power lifts the ground round the soul: blocks rise, turn slowly, and are blown away as it drives. */
    static final int LIFTED = 10;

    static float[] lifted(int i, float s) {
        float[] base = add(SOUL_BEAM, v3(1f, 0f, 0f), -2.5f);
        double ang = i * 2.399 + 0.5;
        float r = 3.5f + 3f * rnd(5500, i, 1);
        float rise = smooth(span(s, POWER + i * 25f, POWER + 500f + i * 25f));
        float y = 0.5f + (1.5f + 4f * rnd(5500, i, 2)) * rise + 0.3f * (float) Math.sin(s / 300.0 + i);
        float a = (float) ang + 0.0004f * (s - POWER);
        float[] p = {base[0] + (float) Math.cos(a) * r, y, base[2] + (float) Math.sin(a) * r * 0.7f};
        float blow = (s - 17900f) / 1000f;
        if (blow > 0f) {
            float[] v = {(float) Math.cos(a) * 14f + 10f, 6f, (float) Math.sin(a) * 8f};
            p = CelesteFx.fly(p, v, 0.4f, GRAVITY, blow);
        }
        return p;
    }

    static void levitating(SvenRaster k, float s, int obj, int[] slots, int[][] rects, boolean snow) {
        if (s < POWER || s > 17900f + 1500f) return;
        for (int i = 0; i < LIFTED; i++) {
            float[] p = lifted(i, s);
            if (p[1] < -1f) continue;
            float size = 0.5f + 0.3f * rnd(5500, i, 3);
            float[] n = {rnd(5500, i, 4) - 0.5f, 1f, rnd(5500, i, 5) - 0.5f};
            CelesteFx.norm(n);
            float[][] ax = rotate(new float[][]{{1f, 0f, 0f}, {0f, 1f, 0f}, {0f, 0f, 1f}}, n, 0.002f * (s - POWER) * (1f + i % 3));
            k.r.object = obj++;
            size *= 1f - smooth(clamp01((s - 18900f) / 500f));
            if (size < 0.03f) continue;
            k.box(p[0], Math.max(size, p[1]), p[2], ax[0], ax[1], ax[2], size, size, size, slots, rects, 0.8f, 0.9f, 1f, 0.25f, CELESTE,
                    snow ? SvenScene.S_SNOW : -1, -1);
        }
    }

    // ================================================================== the soul's raster

    /** The soul; in an impact frame both wolves, white. (Its afterimages and the pack are light: see {@link #fx}.) */
    static boolean ghostModels(SvenRaster k, SlayerTimeline tl, long t, long since) {
        boolean any = false;
        boolean imp = impact(since);
        // The negative: both black, outlined white, on the blue.
        float ink = impactPhase(since) == 2 ? 0f : 1f;
        float s = sNow;
        if (soulNow.dissolve < 0.999f) {
            k.r.object = 1;
            float glow = imp ? ink : 0.55f + 0.25f * poweredNow + 0.35f * flashOn(s) + 0.2f * window(s, POWER, POWER + 600, 50, 450);
            SvenScene.drawWolf(k, soulRig.parts, slotSoul(), ink, ink, ink, Math.min(1f, glow), imp ? 0xFFFFFF : poweredNow > 0.5f ? PALE : 0xBFF6FF);
            any = true;
        }
        if (imp) {
            // The blow that lands it: the star wolf as it was hit, whatever comes after.
            Pose f = foeNow.on ? foeNow : s >= BOOM - 1 && s < BOOM + 60 ? foe(BOOM - 1) : null;
            if (f != null) {
                k.r.object = 2;
                SvenScene.drawWolf(k, f == foeNow ? foeRig.parts : parts(f), SvenScene.S_STAR, ink, ink, ink, ink, 0xFFFFFF);
                any = true;
            }
        }
        k.r.object = 1;
        return any;
    }

    // ================================================================== what SvenScene asks

    /** The fight's soul, how much of it: nearly solid; fully in an impact frame; gone into the dye at the end. */
    static float soulAlpha(SlayerTimeline tl, long t, long since) {
        if (impact(since)) return 1f;
        return (0.9f + 0.08f * poweredNow) * tl.fadeOut(t) * (1f - soulNow.dissolve);
    }

    static List<SvenScene.Part> soulParts(SlayerTimeline tl, long t, long since) {
        if (soulNow.dissolve >= 0.999f || soulRig == null) return null;
        SvenScene.muzzle = soulRig.muzzle();
        return soulRig.parts;
    }

    static float[] soulCentre() {
        return soulCentre;
    }

    static float soulFacing() {
        return soulFacing;
    }

    /** The impact frames: the world black, the two of them white - the first clash, the crash, the blast. */
    /**
     * The impact frames: on the biggest blows the world goes for a few frames - first black with the two of them white,
     * then (the hardest) the negative, the two of them black on the moon's blue. {world ms, white to, negative to} in real ms.
     */
    static final float[][] IMPACTS = {{CLASH, 70, 130}, {BREAK, 60, 120}, {SLASH, 0, 90}, {CRASH, 70, 70}, {BOOM, 80, 150}};

    static boolean impact(long since) {
        return impactPhase(since) != 0;
    }

    /** 0 none, 1 white on black, 2 black on blue. */
    static int impactPhase(long since) {
        float r = since;
        for (float[] q : IMPACTS) {
            float at = real(q[0]);
            if (r < at || r >= at + Math.max(q[1], q[2])) continue;
            return r < at + q[1] ? 1 : 2;
        }
        return 0;
    }

    /** The blow an impact frame is for. */
    static float impactOf(long since) {
        float r = since;
        for (float[] q : IMPACTS) {
            float at = real(q[0]);
            if (r >= at && r < at + Math.max(q[1], q[2])) return q[0];
        }
        return CLASH;
    }

    static boolean inReal(float r, long worldAt, float from, float to) {
        float at = real((float) worldAt);
        return r >= at + from && r < at + to;
    }

    /** Where the showcase stands: over the rock, as the Hunt's other endings. */
    static float[] showAt(SlayerTimeline tl, long t, long since) {
        return DYE_AT.clone();
    }

    // ================================================================== the light: every effect, in the world

    /** GUI pixels as world units at the camera's zoom. */
    static float px(float pixels) {
        return pixels / Math.max(1e-3f, ChopScene.size);
    }

    /** The world point under a screen point, at a depth (larger nearer) - the camera's projection run backwards. */
    static float[] unproject(float x, float y, float d) {
        float X = x - ChopScene.sx0, Y = ChopScene.sy0 - y;
        float ux = X * ChopScene.rollC + Y * ChopScene.rollS, uy = -X * ChopScene.rollS + Y * ChopScene.rollC;
        float rx = ux / ChopScene.size, ry = uy / ChopScene.size;
        float wy = ChopScene.cp * ry - ChopScene.sp * d, rz = ChopScene.sp * ry + ChopScene.cp * d;
        float wx = rx * ChopScene.cy - rz * ChopScene.sy, wz = rx * ChopScene.sy + rz * ChopScene.cy;
        return new float[]{ChopScene.fx + wx, ChopScene.fy + wy, ChopScene.fz + wz};
    }

    static float[][] hitAt;

    static float[] hitAtIndex(int i) {
        if (hitAt == null) {
            float[][] h = new float[HITS.length][];
            for (int j = 0; j < HITS.length; j++) h[j] = hitPoint(HITS[j][0]);
            hitAt = h;
        }
        return hitAt[i];
    }

    /** A hit's point by its time, from the same table. */
    static float[] hitAtTime(float at) {
        for (int i = 0; i < HITS.length; i++) if (HITS[i][0] == at) return hitAtIndex(i);
        return hitPoint(at);
    }

    static int frame(int slot, float age, float life) {
        int n = CelesteFx.frames(slot);
        return Math.max(0, Math.min(n - 1, (int) (clamp01(age / life) * n)));
    }

    /** Everything that glows, burns, rings and sparks - drawn into the light raster, behind whatever is nearer. */
    static boolean fx(SvenRaster k, SlayerTimeline tl, long t, long since, int w, int h) {
        float s = sNow;
        long seed = tl.seed();
        float fade = tl.fadeOut(t);
        if (fade <= 0.01f) return false;
        moon(k, tl, t, since, w, h, s, fade);
        sky(k, tl, t, since, w, h, s);
        if (soulNow.dissolve < 0.9f) afterimages(k, s, true);
        if (s < BOOM) afterimages(k, s, false);
        if (s >= PACK - 100 && s < ROAR + 200) packGhosts(k, s);
        howls(k, s);
        soulLight(k, s, fade);
        foeLight(k, s, seed);
        hits(k, s, seed);
        trails(k, s);
        dust(k, s, seed);
        if (s >= LIFTOFF && s < CRASH + 200) clouds(k, s, seed);
        if (s >= DASH && s < BREAK + 900) barrageLight(k, s, seed);
        if (s >= ZIGS[0] - 60 && s < HOVER + 400) lightning(k, s, seed);
        if (s >= HOVER + 60 && s < SLASH + 700) crescentSlash(k, s, seed);
        if (s >= CLIMB - 200 && s < SLAM + 300) climbStars(k, tl, t, since, w, h, s, seed);
        if (s >= SLAM && s < CRASH) meteor(k, s);
        if (s >= CRASH && s < CRASH + 3200) crash(k, s, seed);
        if (s >= PACK && s < 14400) pack(k, s, seed);
        if (s >= ROAR && s < ROAR + 1000) roar(k, s, seed);
        if (s >= CHARGE && s < BOOM + 700) beams(k, s, seed);
        if (s >= POWER - 150 && s < POWER + 1300) power(k, s, seed);
        if (s >= BOOM && s < BOOM + 1600) boom(k, s, seed);
        if (s >= STARRISE && s < BACK + 1400) starsRise(k, s);
        if (s >= CONDENSE - 150 && s < ARRIVE + 900) condense(k, s, seed, fade);
        return true;
    }

    // ------------------------------------------------------------------ the sky answers

    static float moonRadiusPx(long since, int h) {
        return Math.max(5, Math.round(h * 0.085f / U * moonScale(since))) * U;
    }

    /** Star {@code i} of the constellation, in the world, far behind everything (it rides with the moon). */
    static float[] starWorld(int i, SlayerTimeline tl, long t, long since, int w, int h) {
        float[] m = moonAt(tl, t, since, w, h);
        float scale = moonRadiusPx(since, h) * 0.62f;
        float cx = m[0] - scale, cy = m[1] + scale * 1.4f;
        return unproject(cx + CONSTELLATION[i][0] * scale, cy + CONSTELLATION[i][1] * scale, -45f);
    }

    static float[][] targets;

    /** Where each star lands: the middle of the part it becomes (the last, the eyes). */
    static float[] target(int i) {
        if (targets == null) {
            Rig r = rig(foe(FORMED_FOE));
            float[][] tg = new float[STAR_PART.length][];
            for (int j = 0; j < STAR_PART.length; j++) {
                int p = STAR_PART[j];
                tg[j] = p < 0 ? lerp3(r.eye(true), r.eye(false), 0.5f) : new float[]{r.parts.get(p).cx, r.parts.get(p).cy, r.parts.get(p).cz};
            }
            targets = tg;
        }
        return targets[i];
    }

    static float[] comet(int i, float s, float[] from) {
        float u = span(s, FALL + i * 30f, partArrives(i));
        float[] to = target(i);
        float e = u * u * (0.6f + 0.4f * u);
        float[] p = lerp3(from, to, e);
        p[0] += 4f * (float) Math.sin(Math.PI * u) * (i % 2 == 0 ? 1f : -1f);
        return p;
    }

    static void sky(SvenRaster k, SlayerTimeline tl, long t, long since, int w, int h, float s) {
        if (s < STARS || s > FORMED_FOE + 700) return;
        float out = 1f - span(s, FALL, FALL + 160);
        float flare = window(s, FLARE - 40, FALL + 80, 60, 140);
        float starW = px(h * 0.028f);
        float[][] at = new float[CONSTELLATION.length][];
        for (int i = 0; i < at.length; i++) at[i] = starWorld(i, tl, t, since, w, h);
        if (out > 0f) {
            for (int idx = 0; idx < LINKS.length; idx++) {
                int[] l = LINKS[idx];
                float kk = span(s, LINES + idx * 40f, LINES + idx * 40f + 160f);
                if (kk <= 0f) continue;
                float[] a = at[l[0]], b = lerp3(at[l[0]], at[l[1]], smooth(kk));
                CelesteFx.streak(k, CelesteFx.BAND, 0, a[0], a[1], a[2], b[0], b[1], b[2], px(U * 1.2f), CELESTE, 0.55f * out * (1f + flare), 0);
            }
            for (int i = 0; i < at.length; i++) {
                float k1 = span(s, STARS + i * 55f, STARS + i * 55f + 150f);
                if (k1 <= 0f) continue;
                float tw = 0.75f + 0.25f * (float) Math.sin(s / 90.0 + i * 2.1);
                int fr = (int) ((s / 70f + i * 3) % 8);
                float sz = starW * (0.7f + 0.5f * backOut(k1, 2f)) * (1f + 1.4f * flare);
                CelesteFx.sprite(k, CelesteFx.GLITTER, fr, at[i][0], at[i][1], at[i][2], sz, 0f, i % 3 == 0 ? CELESTE : 0xFFFFFF, k1 * tw * out);
                CelesteFx.glow(k, at[i][0], at[i][1], at[i][2], starW * (1.6f + 2f * flare), CELESTE, 0.45f * k1 * out);
            }
        }
        // The stars fall: comets, each to the part it becomes - a flash, sparks and a ring as it lands.
        for (int i = 0; i < at.length; i++) {
            float l0 = FALL + i * 30f, a0 = partArrives(i);
            if (s >= l0 && s < a0) {
                float[] p = comet(i, s, at[i]);
                int n = 9;
                float[][] pts = new float[n][];
                float[] half = new float[n], al = new float[n];
                for (int j = 0; j < n; j++) {
                    float sj = Math.max(l0, s - j * 16f);
                    pts[j] = comet(i, sj, at[i]);
                    half[j] = 0.9f * (1f - j / (float) n);
                    al[j] = 0.8f * (1f - j / (float) n);
                }
                CelesteFx.ribbon(k, pts, half, al, CELESTE, 0);
                CelesteFx.sprite(k, CelesteFx.GLITTER, (int) (s / 50 + i) % 8, p[0], p[1], p[2], 2.2f, 0f, 0xFFFFFF, 1f);
                CelesteFx.glow(k, p[0], p[1], p[2], 3f, CELESTE, 0.7f);
            }
            float d = s - a0;
            if (d >= 0f && d < 420f) {
                float[] p = target(i);
                float u = d / 420f;
                CelesteFx.glow(k, p[0], p[1], p[2], 2.5f + 3f * expoOut(u), i == 11 ? 0xFFFFFF : PALE, (1f - u) * 0.9f);
                CelesteFx.disc(k, CelesteFx.RING, 0, p[0], p[1], p[2], CelesteFx.toCamera(),
                        1f + 4f * expoOut(u), 0f, PALE, (1f - u) * 0.8f, 0);
                sparks(k, p, d, 8, 22f, 9300 + i, PALE, 380f, 0.16f, null);
            }
        }
    }

    // ------------------------------------------------------------------ howls: rings of sound off the muzzle

    static void howls(SvenRaster k, float s) {
        howlRings(k, s, 0f, 900f, 300f, 0);
        howlRings(k, s, HOWL, 13250f, 170f, 1);
        howlRings(k, s, HOWL2, CONDENSE + 120f, 210f, 2);
    }

    static void howlRings(SvenRaster k, float s, float from, float to, float every, int which) {
        if (s < from || s > to + 900f) return;
        for (float b = from; b < Math.min(s, to); b += every) {
            float d = s - b;
            if (d > 850f) continue;
            Rig r = rig(soul(b));
            float[] m = r.muzzle(), n = r.nose();
            float u = d / 850f;
            float[] p = add(m, n, 1f + 13f * expoOut(u));
            int i = Math.round((b - from) / every);
            int col = which == 1 ? (i % 2 == 0 ? SOUL : 0xFFFFFF) : (i % 2 == 0 ? CELESTE : 0xFFFFFF);
            CelesteFx.disc(k, CelesteFx.RING, 0, p[0], p[1], p[2], n, 1f + 5.5f * expoOut(u), i * 0.7f, col, (1f - u) * 0.75f, 0);
        }
    }

    // ------------------------------------------------------------------ the soul's flame and light; the star wolf's

    static void soulLight(SvenRaster k, float s, float fade) {
        if (soulNow.dissolve >= 0.999f) return;
        float on = (1f - soulNow.dissolve) * fade;
        float[] back = CelesteFx.toCamera();
        float[] c = soulCentre;
        float pw = poweredNow;
        int col = pw > 0.5f ? CELESTE : SOUL_DEEP;
        CelesteFx.glow(k, c[0] - back[0] * 6f, c[1] - back[1] * 6f, c[2] - back[2] * 6f, 9f + 3f * flashOn(s) + 4f * pw, col,
                (0.32f + 0.2f * flashOn(s) + 0.15f * pw) * on);
        // Its flame: off its back, rising, left behind as it runs - white where it starts, down through blue.
        int n = 44;
        for (int i = 0; i < n; i++) {
            float period = 560f + 140f * rnd(31, i, 1);
            float age = (s + rnd(31, i, 2) * period) % period;
            float b = s - age;
            if (b < -300f) continue;
            float[] o = SOUL_PATH.at(Math.max(0f, b));
            float u = age / period;
            float ox = (rnd(31, i, 3) - 0.5f) * 4.4f, oz = (rnd(31, i, 4) - 0.5f) * 4.4f, oy = MID - 1f + 2.2f * rnd(31, i, 5);
            float rise = (3.5f + 3f * rnd(31, i, 6)) * age / 1000f;
            float sway = 0.6f * fbm(b / 200f + i, 33);
            float x = o[0] + ox + sway, y = o[1] + oy + rise, z = o[2] + oz;
            float sz = (1.5f - 1.1f * u) * (0.8f + 0.4f * rnd(31, i, 7));
            int hot = pw > 0.5f ? 0xFFFFFF : 0xC8FAFF, mid = pw > 0.5f ? CELESTE : SOUL, cold = pw > 0.5f ? CELESTE_DEEP : SOUL_DEEP;
            int col2 = u < 0.3f ? ChopScene.mix(hot, mid, u / 0.3f) : ChopScene.mix(mid, cold, (u - 0.3f) / 0.7f);
            float al = (float) Math.pow(1f - u, 1.2) * 0.85f * on;
            CelesteFx.sprite(k, CelesteFx.SOUL_FIRE, 0, x, y, z, sz, sz * 1.25f, 0f, col2, al, 0);
        }
    }

    static void foeLight(SvenRaster k, float s, long seed) {
        if (!foeNow.on || foeRig == null) return;
        float[] back = CelesteFx.toCamera();
        float[] c = foeRig.c;
        CelesteFx.glow(k, c[0] - back[0] * 6f, c[1] - back[1] * 6f, c[2] - back[2] * 6f, 8f + 3f * flashOn(s), CELESTE, 0.22f + 0.2f * flashOn(s));
        // A wolf cut out of the night: stars twinkle on its body.
        for (int j = 0; j < 16; j++) {
            float cyc = 380f + 160f * rnd(seed + 7, j, 1);
            float off = rnd(seed + 7, j, 2) * cyc;
            long gen = (long) Math.floor((s + off) / cyc);
            float u = ((s + off) % cyc) / cyc;
            SvenScene.Part q = foeRig.parts.get((int) ((j + gen * 3) % foeRig.parts.size()));
            float a1 = rnd(seed + gen, j, 3) - 0.5f, a2 = rnd(seed + gen, j, 4) - 0.5f, a3 = rnd(seed + gen, j, 5) > 0.5f ? 0.55f : -0.55f;
            float lx = a1 * 2f * q.hx, ly = a2 * 2f * q.hy, lz = a3 * 2f * q.hz;
            float x = q.cx + q.X[0] * lx + q.Y[0] * ly + q.Z[0] * lz, y = q.cy + q.X[1] * lx + q.Y[1] * ly + q.Z[1] * lz,
                    z = q.cz + q.X[2] * lx + q.Y[2] * ly + q.Z[2] * lz;
            float tw = (float) Math.sin(Math.PI * u);
            CelesteFx.sprite(k, CelesteFx.GLITTER, (int) (u * 8) % 8, x, y, z, 1.1f, 0f, j % 3 == 0 ? CELESTE : 0xFFFFFF, tw * 0.9f);
        }
    }

    // ------------------------------------------------------------------ hits

    /** Sparks out of a point, {@code d} ms after: each a streak along its flight, slowing and falling. */
    static void sparks(SvenRaster k, float[] at, float d, int n, float speed, long seed, int col, float life, float width, float[] bias) {
        if (d < 0f) return;
        for (int i = 0; i < n; i++) {
            float li = life * (0.6f + 0.4f * rnd(seed, i, 1));
            if (d >= li) continue;
            float[] v = {rnd(seed, i, 2) - 0.5f, rnd(seed, i, 3) - 0.35f, rnd(seed, i, 4) - 0.5f};
            CelesteFx.norm(v);
            if (bias != null) {
                v[0] += bias[0];
                v[1] += bias[1];
                v[2] += bias[2];
                CelesteFx.norm(v);
            }
            float sp = speed * (0.5f + 0.8f * rnd(seed, i, 5));
            float[] v0 = {v[0] * sp, v[1] * sp, v[2] * sp};
            float[] a = CelesteFx.fly(at, v0, 4f, 14f, d / 1000f), b = CelesteFx.fly(at, v0, 4f, 14f, Math.max(0f, d - 28f) / 1000f);
            float u = d / li;
            int c = ChopScene.mix(0xFFFFFF, col, u);
            CelesteFx.streak(k, SvenScene.S_WHITE, 0, b[0], b[1], b[2], a[0], a[1], a[2], width * (1f - 0.5f * u), c, (1f - u * u), 0);
        }
    }

    static boolean isClash(float at) {
        if (at == CLASH || at == ASC1 || at == ASC2 || at == BREAK || at == SLASH || at == SLAM) return true;
        if (isZig(at) || isRush(at)) return true;
        for (long b : BLOWS) if (b == at) return true;
        return false;
    }

    static void hits(SvenRaster k, float s, long seed) {
        for (int i = 0; i < HITS.length; i++) {
            float at = HITS[i][0], hard = HITS[i][1];
            float d = s - at;
            if (d < 0f || d > 900f) continue;
            float[] p = hitAtIndex(i);
            if (at == LAND) {
                landRing(k, p, d, seed);
                continue;
            }
            if (!isClash(at)) continue;
            if (isRush(at)) {
                // Paw on paw: a pop of light, a small ring along the line they face on, a few sparks.
                if (d > 260f) continue;
                CelesteFx.glow(k, p[0], p[1], p[2], 2.2f * (1f + 0.5f * expoOut(d / 80f)), d < 40f ? 0xFFFFFF : PALE, 0.85f * (float) Math.exp(-d / 70f));
                CelesteFx.disc(k, CelesteFx.RING, 0, p[0], p[1], p[2], AX, 0.6f + 3.5f * expoOut(d / 200f), i, PALE, 0.7f * (1f - d / 260f), 0);
                sparks(k, p, d, 5, 22f, seed + i * 31L, CELESTE, 240f, 0.14f, new float[]{SIDE[0] * 0.5f, 0.5f, SIDE[2] * 0.5f});
                continue;
            }
            float u = d / 520f;
            float[] cam = CelesteFx.toCamera();
            CelesteFx.glow(k, p[0], p[1], p[2], (2.5f + 3.5f * hard) * (1f + 0.4f * expoOut(d / 150f)), d < 60f ? 0xFFFFFF : PALE,
                    hard * (float) Math.exp(-d / 110f));
            if (u < 1f) {
                CelesteFx.disc(k, CelesteFx.RING, 0, p[0], p[1], p[2], cam, 1.5f + 8f * hard * expoOut(u),
                        i * 1.3f, PALE, (1f - u) * 0.9f, 0);
                if (d < 420f) CelesteFx.sprite(k, CelesteFx.EXPLOSION, frame(CelesteFx.EXPLOSION, d, 420f), p[0], p[1], p[2], 2.2f * hard + 1f,
                        2.2f * hard + 1f, i * 0.9f, PALE, 0.8f * (1f - d / 420f) * (1f - d / 420f), 0);
            }
            float[] axis = {foeNow.x - soulNow.x, 0f, foeNow.z - soulNow.z};
            if (axis[0] * axis[0] + axis[2] * axis[2] < 1e-4f) axis = new float[]{1f, 0f, 0f};
            CelesteFx.norm(axis);
            // The ring along the line they meet on, and the slashes across it.
            if (hard >= 0.9f && d < 600f) {
                CelesteFx.disc(k, CelesteFx.RING, 0, p[0], p[1], p[2], axis, 2f + 12f * hard * expoOut(d / 600f),
                        0f, CELESTE, (1f - d / 600f) * 0.7f, 0);
            }
            if (d < 260f) {
                float su = d / 260f;
                float rot = rnd(seed, i, 7) * 6.28f;
                CelesteFx.sprite(k, CelesteFx.SWEEP, frame(CelesteFx.SWEEP, d, 260f), p[0], p[1], p[2], 6f * hard, 3f * hard, rot, 0xFFFFFF,
                        1f - su, 0);
                CelesteFx.sprite(k, CelesteFx.SWEEP, frame(CelesteFx.SWEEP, d, 260f), p[0], p[1], p[2], 6f * hard, 3f * hard, rot + 1.9f,
                        CELESTE, 0.8f * (1f - su), 0);
            }
            float[] perp = {-axis[2] * 0.6f, 0.2f, axis[0] * 0.6f};
            sparks(k, p, d, 10 + Math.round(16 * hard), 26f * hard + 8f, seed + i * 31L, CELESTE, 520f, 0.2f, perp);
        }
    }

    /** The landing: a ring along the ground, the dust thrown up round it. */
    static void landRing(SvenRaster k, float[] p, float d, long seed) {
        float[] up = {0f, 1f, 0f};
        if (d < 650f) {
            float u = d / 650f;
            CelesteFx.disc(k, CelesteFx.RING, 0, p[0], 0.25f, p[2], up, 2f + 14f * expoOut(u), 0.4f, PALE, (1f - u) * 0.8f, 0);
            CelesteFx.disc(k, CelesteFx.GUST, frame(CelesteFx.GUST, d, 650f), p[0], 0.3f, p[2], up, 1.5f + 9f * expoOut(u), 1.4f, 0xFFFFFF, (1f - u) * 0.6f, 0);
        }
        puffs(k, p, d, 10, 9f, 1400f, seed + 5, DUST, 0.42f);
    }

    /** Dust: big smoke rolling out along the ground from a point, rising a little, spreading and thinning. */
    static void puffs(SvenRaster k, float[] p, float d, int n, float out, float life, long seed, int col, float alpha) {
        if (d < 0f || d >= life) return;
        for (int i = 0; i < n; i++) {
            double a = i * 2 * Math.PI / n + rnd(seed, i, 1);
            float u = d / (life * (0.7f + 0.3f * rnd(seed, i, 2)));
            if (u >= 1f) continue;
            float r = out * (0.4f + 0.6f * rnd(seed, i, 3)) * expoOut(u);
            float x = p[0] + (float) Math.cos(a) * r, z = p[2] + (float) Math.sin(a) * r * 0.8f, y = 0.6f + 1.8f * u + rnd(seed, i, 4);
            float sz = 1.8f + 3.5f * u;
            dustSprite(k, frame(CelesteFx.SMOKE, u, 1f), x, y, z, sz, sz, rnd(seed, i, 5) * 6f, col,
                    alpha * (1f - u) * Math.min(1f, u * 6f), 0);
        }
    }

    /** Dust and smoke: drawn over what is behind them (depth-tested), not added - dust hides, it does not glow. */
    static void dustSprite(SvenRaster k, int frame, float x, float y, float z, float w, float h, float rot, int rgb, float alpha, int add) {
        k.r.additive = false;
        k.r.translucent = true;
        CelesteFx.sprite(k, CelesteFx.SMOKE, frame, x, y, z, w, h, rot, rgb, alpha, add);
        k.r.translucent = false;
        k.r.additive = true;
    }

    // ------------------------------------------------------------------ speed

    static float speedOf(Track tr, float s) {
        float[] v = tr.vel(s);
        return (float) Math.sqrt(v[0] * v[0] + v[1] * v[1] + v[2] * v[2]) * 1000f;
    }

    /** Ribbons behind them when they move faster than the eye; and lines of wind past them in the streak. */
    static void trails(SvenRaster k, float s) {
        trail(k, SOUL_PATH, s, poweredNow > 0.5f ? CELESTE : SOUL, soulNow.dissolve < 0.9f);
        trail(k, FOE_PATH, s, CELESTE, foeNow.on);
    }

    static void trail(SvenRaster k, Track tr, float s, int col, boolean on) {
        if (!on) return;
        float sp = speedOf(tr, s);
        float kk = clamp01((sp - 22f) / 30f);
        if (kk <= 0.02f) return;
        int n = 12;
        float[][] pts = new float[n][];
        float[] half = new float[n], al = new float[n];
        for (int j = 0; j < n; j++) {
            float[] q = tr.at(s - j * 14f);
            pts[j] = new float[]{q[0], q[1] + MID, q[2]};
            float f = 1f - j / (float) (n - 1);
            half[j] = 2.2f * f;
            al[j] = 0.45f * kk * f;
        }
        CelesteFx.ribbon(k, pts, half, al, col, 0);
        // Wind lines past it, along its flight.
        if (sp > 45f) {
            float[] v = tr.vel(s);
            CelesteFx.norm(v);
            float[] c = pts[0];
            for (int i = 0; i < 6; i++) {
                float ph = ((s / 60f + i * 0.37f) % 1f);
                float ox = (rnd(55, i, 1) - 0.5f) * 7f, oy = (rnd(55, i, 2) - 0.5f) * 6f, oz = (rnd(55, i, 3) - 0.5f) * 5f;
                float along = 8f - 16f * ph;
                float[] a = {c[0] + ox + v[0] * along, c[1] + oy + v[1] * along, c[2] + oz + v[2] * along};
                float len = 5f + 4f * rnd(55, i, 4);
                CelesteFx.streak(k, SvenScene.S_WHITE, 0, a[0], a[1], a[2], a[0] - v[0] * len, a[1] - v[1] * len, a[2] - v[2] * len, 0.12f,
                        0xFFFFFF, 0.35f * kk * (float) Math.sin(Math.PI * ph), 0);
            }
        }
    }

    /** Dust kicked up by running feet and skids. */
    static void dust(SvenRaster k, float s, long seed) {
        kicked(k, SOUL_PATH, s, seed + 1);
        if (s < BOOM) kicked(k, FOE_PATH, s, seed + 2);
    }

    static void kicked(SvenRaster k, Track tr, float s, long seed) {
        int n = 18;
        for (int i = 0; i < n; i++) {
            float period = 620f;
            float age = (s + rnd(seed, i, 1) * period) % period;
            float b = s - age;
            if (b < 0f) continue;
            float[] p = tr.at(b), v = tr.vel(b);
            float sp = groundSpeed(v);
            if (p[1] > 0.35f || sp < 9f) continue;
            float u = age / period;
            float x = p[0] + (rnd(seed, i, 2) - 0.5f) * 3f - v[0] * 120f * u, z = p[2] + (rnd(seed, i, 3) - 0.5f) * 3f - v[2] * 120f * u;
            float sz = 1.2f + 2.6f * u;
            dustSprite(k, frame(CelesteFx.SMOKE, u, 1f), x, 0.5f + 1.2f * u, z, sz, sz, rnd(seed, i, 4) * 6f, DUST,
                    0.22f * (1f - u) * clamp01((sp - 9f) / 12f), 0);
        }
    }

    // ------------------------------------------------------------------ the sky: clouds they rise through

    /**
     * Clouds, lit by the moon: still in the world, so climbing through them is what shows the climb - they stream down
     * past the camera as it rises, and hang about the two of them once they stop. Smoke that hides, not light.
     */
    static void clouds(SvenRaster k, float s, long seed) {
        float on = window(s, LIFTOFF + 100, CRASH, 300, 250);
        if (on <= 0f) return;
        float drift = (s - LIFTOFF) / 1000f;
        for (int i = 0; i < 46; i++) {
            float x = SKYC[0] + (rnd(seed + 300, i, 1) - 0.5f) * 80f + drift * (1.5f + 2.5f * rnd(seed + 300, i, 4));
            float y = 12f + 72f * rnd(seed + 300, i, 2);
            float z = Z0 - 4f + (rnd(seed + 300, i, 3) - 0.6f) * 46f;
            float size = 9f + 14f * rnd(seed + 300, i, 5);
            ChopScene.project(x, y, z);
            float r = size * ChopScene.size * 0.5f;
            if (ChopScene.P[0] < -r || ChopScene.P[1] < -r || ChopScene.P[0] > k.r.x + k.r.w / (float) k.r.scale + r
                    || ChopScene.P[1] > k.r.y + k.r.h / (float) k.r.scale + r) continue;
            float al = 0.2f * on * clamp01((y - 12f) / 12f) * (0.6f + 0.4f * rnd(seed + 300, i, 6));
            dustSprite(k, (int) (rnd(seed + 300, i, 7) * 11.99f), x, y, z, size * 1.6f, size, rnd(seed + 300, i, 8) * 6.28f, 0x9DB2D6, al, 0);
        }
    }

    // ------------------------------------------------------------------ the barrage

    /**
     * The barrage's light: every paw that just struck left behind as light (the blur of a hundred blows), a ring off the
     * meeting point now and then, and at the break the shockwave that throws them apart.
     */
    static void barrageLight(SvenRaster k, float s, long seed) {
        float on = window(s, BARRAGE - 60, BREAK + 40, 60, 40);
        if (on > 0f) {
            for (boolean soul : new boolean[]{true, false}) {
                for (int g = 1; g <= 4; g++) {
                    // As choreographed, not pushed apart: a blur needs no more, and it is four poses a frame.
                    Pose past = soul ? soulRaw(s - g * 11f) : foeRaw(s - g * 11f);
                    Rig r = rig(past);
                    List<SvenScene.Part> paws = new ArrayList<>(4);
                    for (int j : new int[]{4, 5, 13, 14}) paws.add(r.parts.get(j));
                    k.r.faceAlpha = Math.round(255 * on * (0.5f - 0.1f * g));
                    SvenScene.drawWolf(k, paws, soul ? slotSoul() : SvenScene.S_STAR, 1f, 1f, 1f, 0.9f, soul ? SOUL : CELESTE);
                }
            }
            k.r.faceAlpha = 255;
            // Air pushed out between them on every fourth blow.
            for (int j = 0; j < RUSH_HITS.length; j += 4) {
                float d = s - RUSH_HITS[j];
                if (d < 0f || d > 320f) continue;
                float[] p = hitAtTime(RUSH_HITS[j]);
                float u = d / 320f;
                CelesteFx.disc(k, CelesteFx.GUST, frame(CelesteFx.GUST, d, 320f), p[0], p[1], p[2], AX, 1.5f + 6f * expoOut(u), j, 0xFFFFFF, 0.45f * (1f - u), 0);
            }
        }
        // The break: a wall of air both ways along the line, and a ring the size of the sky.
        float d = s - BREAK;
        if (d >= 0f && d < 550f) {
            float[] p = hitAtTime(BREAK);
            float u = d / 550f;
            CelesteFx.disc(k, CelesteFx.RING, 0, p[0], p[1], p[2], AX, 2f + 13f * expoOut(u), 0.2f, PALE, 0.85f * (1f - u) * (1f - u), 0);
            CelesteFx.disc(k, CelesteFx.RING, 0, p[0], p[1], p[2], CelesteFx.toCamera(), 2.5f + 9f * expoOut(u * 1.3f), 1.1f, CELESTE, 0.6f * (1f - u) * (1f - u), 0);
            if (d < 500f) {
                float v = d / 500f;
                CelesteFx.disc(k, CelesteFx.SONIC, frame(CelesteFx.SONIC, d, 500f), p[0], p[1], p[2], AX, 4f + 9f * expoOut(v), 0f, 0xFFFFFF, 0.8f * (1f - v), 0);
            }
        }
    }

    // ------------------------------------------------------------------ the lightning

    static float[] mid(float[] feet) {
        return new float[]{feet[0], feet[1] + MID, feet[2]};
    }

    /**
     * The lightning the soul turns into: each dash leaves a jagged bolt from corner to corner that flickers and goes out,
     * the one under way reaching from its corner to where the soul is; a ring off every corner it pushes off.
     */
    static void lightning(SvenRaster k, float s, long seed) {
        for (int i = 0; i < ZIGS.length; i++) {
            float t0 = ZIGS[i] - ZIG_HALF, t1 = ZIGS[i] + ZIG_HALF + 4;
            if (s < t0) break;
            float[] a = mid(ZIG_P[i]), b = mid(ZIG_P[i + 1]);
            if (s < t1) {
                b = soulCentre.clone();
                CelesteFx.bolt(k, a, b, seed + 400 + i, (long) s, 6, 0.8f, 0.3f, CELESTE, 1f);
            } else {
                float age = s - t1;
                if (age > 520f) continue;
                float al = (float) Math.exp(-age / 160f);
                CelesteFx.bolt(k, a, b, seed + 400 + i, (long) (s * (age < 200f ? 1f : 0f)), 7, 0.9f, 0.3f, CELESTE, al);
                CelesteFx.bolt(k, a, b, seed + 450 + i, (long) s, 5, 1.3f, 0.12f, PALE, al * 0.6f);
            }
            // The corner it pushed off: a ring square to the dash.
            float dc = s - t0;
            if (dc >= 0f && dc < 220f) {
                float u = dc / 220f;
                CelesteFx.disc(k, CelesteFx.RING, 0, a[0], a[1], a[2], ZIG_DIR[i], 0.8f + 2.6f * expoOut(u), i, PALE, 0.6f * (1f - u), 0);
                CelesteFx.glow(k, a[0], a[1], a[2], 2.2f, CELESTE, 0.6f * (1f - u));
            }
        }
        // It crackles while it waits over the star wolf.
        float wait = window(s, ZIGS[ZIGS.length - 1] + ZIG_HALF, HOVER + 300, 60, 200);
        if (wait > 0f) {
            for (int j = 0; j < 3; j++) {
                float[] a = soulCentre;
                float ang = rnd(seed + 470, (int) (s / 50) * 3 + j, 1) * 6.28f;
                float[] b = {a[0] + (float) Math.cos(ang) * 4f, a[1] + (rnd(seed + 470, (int) (s / 50) * 3 + j, 2) - 0.5f) * 5f, a[2] + (float) Math.sin(ang) * 3f};
                CelesteFx.bolt(k, a, b, seed + 480 + j, (long) s, 4, 0.6f, 0.1f, CELESTE, 0.7f * wait);
            }
        }
    }

    // ------------------------------------------------------------------ the crescent

    /** Where the crescent of light is at angle {@code a} on its circle - inside the soul's own, through the star wolf. */
    static float[] arcPoint(float a, float r) {
        float[] f = reeling(HOVER);
        float cx = f[0], cy = f[1] + MID, cz = f[2] + 3.4f;
        float c = (float) Math.cos(a) * r, sn = (float) Math.sin(a) * r;
        return new float[]{cx - AX[0] * c, cy + sn, cz - AX[2] * c - 1.6f};
    }

    static float arcAngle(float t) {
        float u = span(t, HOVER, SLASH + 110);
        return (float) (Math.PI * 0.55 - Math.PI * 1.25 * smoother(u));
    }

    /**
     * Moon Breathing: the claws' sweep left in the air as a blade of light - a crescent, thin at both ends - with small
     * crescent moons shed along it, turning as they drift off and go out.
     */
    static void crescentSlash(SvenRaster k, float s, long seed) {
        float from = SLASH - 230f, to = SLASH + 110f;
        if (s < from) return;
        float head = Math.min(s, to);
        float tail = Math.max(from, s - 260f);
        if (s >= to) tail = from;
        float fade = s < to ? 1f : (float) Math.exp(-(s - to) / 220f);
        int n = 22;
        float[][] pts = new float[n][];
        float[] half = new float[n], al = new float[n], core = new float[n], wide = new float[n];
        for (int j = 0; j < n; j++) {
            float u = j / (float) (n - 1);
            float t = tail + (head - tail) * u;
            pts[j] = arcPoint(arcAngle(t), 7.2f);
            float shape = (float) Math.sin(Math.PI * u);
            half[j] = 1.5f * shape;
            core[j] = 0.45f * shape;
            wide[j] = 2.8f * shape;
            al[j] = fade;
        }
        CelesteFx.ribbon(k, pts, wide, scale(al, 0.35f), CELESTE, 0);
        CelesteFx.ribbon(k, pts, half, scale(al, 0.9f), PALE, 0);
        CelesteFx.ribbon(k, pts, core, al, 0xFFFFFF, 0);
        // The little moons, shed along the arc as it is drawn.
        for (int i = 0; i < 12; i++) {
            float born = from + (to - from) * (i + 0.5f) / 12f;
            float d = s - born;
            if (d < 0f || d > 900f) continue;
            float u = d / 900f;
            float[] p = arcPoint(arcAngle(born) + (rnd(seed + 500, i, 1) - 0.5f) * 0.2f, 7.2f + (rnd(seed + 500, i, 2) - 0.3f) * 4f);
            float[] out = {p[0] - arcPoint(arcAngle(born), 0f)[0], p[1] - arcPoint(arcAngle(born), 0f)[1], 0f};
            CelesteFx.norm(out);
            float dist = 3f * expoOut(u);
            float sz = (0.9f + 1.3f * rnd(seed + 500, i, 3)) * (1f - 0.4f * u);
            float rot = rnd(seed + 500, i, 4) * 6.28f + u * 3f * (i % 2 == 0 ? 1f : -1f);
            float a = (1f - u) * (1f - u) * Math.min(1f, d / 40f);
            CelesteFx.sprite(k, CelesteFx.CRESCENT, 0, p[0] + out[0] * dist, p[1] + out[1] * dist - 1.5f * u * u, p[2], sz, sz, rot, PALE, a, 0);
            CelesteFx.glow(k, p[0] + out[0] * dist, p[1] + out[1] * dist - 1.5f * u * u, p[2], sz * 1.4f, CELESTE, 0.35f * a);
        }
    }

    static float[] scale(float[] a, float k) {
        float[] o = new float[a.length];
        for (int i = 0; i < a.length; i++) o[i] = a[i] * k;
        return o;
    }

    // ------------------------------------------------------------------ the climb and the fall

    /**
     * Climbing at the moon: the stars stream out from it past the edges of the screen, each a soft streak with a twinkle
     * at its head - flying into the sky, not rain falling.
     */
    static void climbStars(SvenRaster k, SlayerTimeline tl, long t, long since, int w, int h, float s, long seed) {
        float on = span(s, CLIMB - 200, CLIMB + 300) * (1f - span(s, SLAM, SLAM + 250));
        if (on <= 0f) return;
        float[] m = moonAt(tl, t, since, w, h);
        float reach = (float) Math.hypot(w, h) * 0.6f;
        float rate = 0.9f + 1.6f * span(s, CLIMB, TOP);
        for (int i = 0; i < 40; i++) {
            float ang = rnd(seed, i, 1) * 6.283f;
            float cs = (float) Math.cos(ang), sn = (float) Math.sin(ang);
            float life = 1000f / rate * (0.7f + 0.6f * rnd(seed, i, 2));
            float u = ((s - CLIMB + rnd(seed, i, 3) * life) % life + life) % life / life;
            float r0 = h * 0.06f, r = r0 + reach * u * u, tail = reach * 0.25f * u * u * (0.5f + rate * 0.3f);
            float[] a = unproject(m[0] + cs * r, m[1] + sn * r, -40f), b = unproject(m[0] + cs * Math.max(r0, r - tail), m[1] + sn * Math.max(r0, r - tail), -40f);
            int col = i % 3 == 0 ? CELESTE : i % 3 == 1 ? PALE : 0xFFFFFF;
            float al = on * Math.min(1f, u * 4f);
            CelesteFx.streak(k, CelesteFx.BAND, 0, b[0], b[1], b[2], a[0], a[1], a[2], px(1.6f + 2.5f * u), col, 0.55f * al, 0);
            CelesteFx.sprite(k, CelesteFx.GLITTER, (int) (s / 70 + i) % 8, a[0], a[1], a[2], px(4f + 6f * u), 0f, col, al);
        }
    }

    /** Falling like a stone: a cone of air torn in front of it. */
    static void meteor(SvenRaster k, float s) {
        float[] v = SOUL_PATH.vel(s);
        float[] dir = v.clone();
        CelesteFx.norm(dir);
        float on = span(s, SLAM + 80, SLAM + 200);
        float[] c = soulCentre;
        for (int j = 0; j < 3; j++) {
            float ph = ((s / 90f + j / 3f) % 1f);
            float[] p = add(c, dir, 3f + 3f * ph);
            CelesteFx.disc(k, CelesteFx.RING, 0, p[0], p[1], p[2], dir, 2.2f + 2.5f * ph, j, PALE, 0.55f * on * (1f - ph), 0);
        }
        CelesteFx.glow(k, c[0], c[1], c[2], 7f, PALE, 0.35f * on);
    }

    /** The crash: fire out of the crater, a ring along the ground, a column of dust going up and spreading. */
    static void crash(SvenRaster k, float s, long seed) {
        float d = s - CRASH;
        float[] c = CRATER, up = {0f, 1f, 0f};
        CelesteFx.glow(k, c[0], 2f, c[2], 9f + 6f * expoOut(d / 300f), 0xFFFFFF, (float) Math.exp(-d / 220.0));
        for (int i = 0; i < 9; i++) {
            float di = d - i * 25f;
            if (di < 0f || di > 560f) continue;
            double a = i * 2.4;
            float r = 1.5f + 3f * rnd(seed + 40, i, 1);
            CelesteFx.sprite(k, CelesteFx.EXPLOSION, frame(CelesteFx.EXPLOSION, di, 560f), c[0] + (float) Math.cos(a) * r, 1.5f + 2.5f * rnd(seed + 40, i, 2),
                    c[2] + (float) Math.sin(a) * r * 0.8f, 3.5f, 3.5f, i, i % 2 == 0 ? 0xFFFFFF : PALE, 0.85f * (1f - di / 560f) * (1f - di / 560f), 0);
        }
        if (d < 800f) {
            float u = d / 800f;
            CelesteFx.disc(k, CelesteFx.RING, 0, c[0], 0.3f, c[2], up, 3f + 24f * expoOut(u), 0.3f, PALE, (1f - u) * 0.85f, 0);
            CelesteFx.disc(k, CelesteFx.GUST, frame(CelesteFx.GUST, d, 800f), c[0], 0.4f, c[2], up, 2f + 15f * expoOut(u), 2.1f, 0xFFFFFF, (1f - u) * 0.6f, 0);
        }
        sparks(k, new float[]{c[0], 1f, c[2]}, d, 34, 36f, seed + 41, CELESTE, 900f, 0.24f, new float[]{0f, 0.9f, 0f});
        // The column.
        for (int i = 0; i < 20; i++) {
            float li = 1500f + 400f * rnd(seed + 42, i, 1);
            float di = d - i * 30f;
            if (di < 0f || di > li) continue;
            float u = di / li;
            double a = rnd(seed + 42, i, 2) * 6.28;
            float r = 4f * expoOut(u) * rnd(seed + 42, i, 3) + 1f;
            float y = 1f + 18f * expoOut(u) * (0.4f + 0.6f * rnd(seed + 42, i, 4)) + 6f * u * u;
            float sz = 3f + 8f * expoOut(u);
            dustSprite(k, frame(CelesteFx.SMOKE, u, 1f), c[0] + (float) Math.cos(a) * r, y, c[2] + (float) Math.sin(a) * r * 0.8f,
                    sz, sz, i, DUST, 0.5f * (1f - u) * Math.min(1f, u * 8f), 0);
        }
        puffs(k, c, d, 16, 16f, 1900f, seed + 43, DUST, 0.45f);
        // Its eyes in the dust, before it gets up.
        float eyes = window(s, RISE + 150, RISE + 550, 80, 200);
        if (eyes > 0f && soulRig != null) {
            for (boolean l : new boolean[]{true, false}) {
                float[] e = soulRig.eye(l);
                CelesteFx.glow(k, e[0], e[1], e[2], 1.4f, 0xFFFFFF, eyes);
                CelesteFx.glow(k, e[0], e[1], e[2], 3.5f, SOUL, 0.6f * eyes);
            }
        }
    }

    // ------------------------------------------------------------------ the pack

    static float absorbAt(int i, int j) {
        return ABSORB + 260f + i * 70f + j * 22f;
    }

    static void pack(SvenRaster k, float s, long seed) {
        for (int i = 0; i < PACK_N; i++) {
            Pose g = ghost(i, s);
            if (g != null) {
                float[] c = centre(g);
                for (int j = 0; j < 7; j++) {
                    float period = 420f;
                    float age = (s + rnd(seed + 60 + i, j, 1) * period) % period;
                    float u = age / period;
                    Pose gb = ghost(i, s - age);
                    if (gb == null) continue;
                    float[] o = centre(gb);
                    CelesteFx.sprite(k, CelesteFx.SOUL_FIRE, 0, o[0] + (rnd(seed + 60 + i, j, 2) - 0.5f) * 2f, o[1] + 0.5f + 2.5f * u,
                            o[2] + (rnd(seed + 60 + i, j, 3) - 0.5f) * 2f, 0.9f - 0.6f * u, 1.1f - 0.7f * u, 0f, ChopScene.mix(0xC8FAFF, SOUL_DEEP, u),
                            0.7f * (1f - u) * (1f - g.dissolve), 0);
                }
                CelesteFx.glow(k, c[0], c[1], c[2], 3.5f, SOUL, 0.3f * (1f - g.dissolve));
            }
            // Roared apart: a burst of souls, which then run into the soul.
            float hitT = ghostHit(i);
            float d = s - hitT;
            if (d < 0f) continue;
            float[] to = ghostTo(i);
            float[] at = {to[0], to[1] + 4f, to[2]};
            if (d < 500f) {
                float u = d / 500f;
                CelesteFx.glow(k, at[0], at[1], at[2], 3f + 3f * expoOut(u), 0xFFFFFF, 1f - u);
                CelesteFx.disc(k, CelesteFx.RING, 0, at[0], at[1], at[2], CelesteFx.toCamera(), 1f + 5f * expoOut(u), i,
                        SOUL, (1f - u) * 0.8f, 0);
            }
            for (int j = 0; j < 8; j++) {
                float arrive = absorbAt(i, j);
                if (s > arrive + 60f) continue;
                float[] v = {rnd(seed + 70 + i, j, 1) - 0.5f, rnd(seed + 70 + i, j, 2) - 0.2f, rnd(seed + 70 + i, j, 3) - 0.5f};
                CelesteFx.norm(v);
                float[] out = add(at, v, 4f + 3f * rnd(seed + 70 + i, j, 4));
                float[] p;
                if (s < ABSORB + 120f) {
                    p = lerp3(at, out, expoOut(span(s, hitT, ABSORB + 120f)));
                } else {
                    float u = span(s, ABSORB + 120f, arrive);
                    float[] dest = soulCentre;
                    float[] ctrl = {(out[0] + dest[0]) / 2f, Math.max(out[1], dest[1]) + 8f, (out[2] + dest[2]) / 2f};
                    float e = cubicIn(u);
                    float[] a1 = lerp3(out, ctrl, e), a2 = lerp3(ctrl, dest, e);
                    p = lerp3(a1, a2, e);
                }
                if (s <= arrive) {
                    int fr = (int) ((s - hitT) / 45f + j) % CelesteFx.frames(CelesteFx.SOUL);
                    CelesteFx.sprite(k, CelesteFx.SOUL, fr, p[0], p[1], p[2], 1.6f, 0f, 0xFFFFFF, 0.95f);
                    CelesteFx.glow(k, p[0], p[1], p[2], 1.6f, SOUL, 0.5f);
                }
                float da = s - arrive;
                if (da >= 0f && da < 60f) CelesteFx.glow(k, soulCentre[0], soulCentre[1], soulCentre[2], 6f, 0xFFFFFF, 0.5f * (1f - da / 60f));
            }
        }
    }

    /** The roar: rings thrown off its jaws, a starburst. */
    static void roar(SvenRaster k, float s, long seed) {
        float d = s - ROAR;
        if (foeRig == null) return;
        float[] m = foeRig.muzzle(), n = foeRig.nose();
        for (int j = 0; j < 3; j++) {
            float dj = d - j * 110f;
            if (dj < 0f || dj > 700f) continue;
            float u = dj / 700f;
            float[] p = add(m, n, 2f + 16f * expoOut(u));
            CelesteFx.disc(k, CelesteFx.RING, 0, p[0], p[1], p[2], n, 2f + 9f * expoOut(u), j, PALE, (1f - u) * 0.85f, 0);
        }
        for (int i = 0; i < 26; i++) {
            float[] v = {rnd(seed + 90, i, 1) - 0.5f, rnd(seed + 90, i, 2) - 0.4f, rnd(seed + 90, i, 3) - 0.5f};
            CelesteFx.norm(v);
            v = add(v, n, 0.9f);
            CelesteFx.norm(v);
            float u = clamp01(d / 650f);
            float a = 2f + 22f * expoOut(u), b = Math.max(1f, a - 5f - 6f * (1f - u));
            float[] p0 = add(m, v, b), p1 = add(m, v, a);
            CelesteFx.streak(k, SvenScene.S_WHITE, 0, p0[0], p0[1], p0[2], p1[0], p1[1], p1[2], 0.25f, i % 2 == 0 ? CELESTE : 0xFFFFFF, 0.9f * (1f - u), 0);
        }
        CelesteFx.glow(k, m[0], m[1], m[2], 5f, PALE, (float) Math.exp(-d / 200.0));
    }

    // ------------------------------------------------------------------ the beams

    static void beams(SvenRaster k, float s, long seed) {
        if (soulRig == null) return;
        float[] sm = soulRig.muzzle();
        float[] fm = foeMuzzle(s);
        float pw = poweredNow;
        // Gathering: light pulled into both mouths, the glow there growing.
        if (s < BEAM + 100f) {
            float g = span(s, CHARGE, BEAM);
            gather(k, s, sm, pw > 0.5f ? CELESTE : SOUL, seed + 1, g);
            if (foeNow.on) gather(k, s, fm, CELESTE, seed + 2, g);
        }
        if (s < BEAM) return;
        float[] meet = s < BEAM_MEET ? null : meetPoint(s);
        float travel = expoOut(span(s, BEAM, BEAM_MEET));
        float[] soulEnd = meet != null ? meet : lerp3(sm, fm, 0.5f * travel);
        float[] foeEnd = meet != null ? meet : lerp3(fm, sm, 0.5f * travel);
        boolean through = s >= BOOM;
        if (through) {
            // Driven home: the soul's beam through its chest and on, then gone.
            float[] fc = foeChest(s);
            float[] dir = {fc[0] - sm[0], fc[1] - sm[1], fc[2] - sm[2]};
            CelesteFx.norm(dir);
            soulEnd = add(fc, dir, 30f * expoOut(span(s, BOOM, BOOM + 160)));
        }
        float out = 1f - smooth(span(s, BOOM + 260, BOOM + 600));
        float sr = (0.55f + 0.75f * pw) * (1f + 0.08f * (float) Math.sin(s / 35.0)) * (0.3f + 0.7f * clamp01((s - BEAM) / 80f));
        int sc = pw > 0.5f ? CELESTE : SOUL, sd = pw > 0.5f ? CELESTE_DEEP : SOUL_DEEP;
        beam(k, sm, soulEnd, sr, sc, sd, s, out);
        if (foeNow.on && !through) {
            float fr = 0.6f * (1f + 0.08f * (float) Math.sin(s / 31.0 + 1)) * (0.3f + 0.7f * clamp01((s - BEAM) / 80f));
            beam(k, fm, foeEnd, fr, CELESTE, NIGHT, s, 1f);
        }
        // Where they meet: a ball of light grinding, throwing sparks and lightning down to the ground.
        if (meet != null && !through) {
            float d = s - BEAM_MEET;
            CelesteFx.glow(k, meet[0], meet[1], meet[2], 6f + 1.5f * (float) Math.sin(s / 45.0) + 2f * pw, 0xFFFFFF, 0.85f);
            CelesteFx.glow(k, meet[0], meet[1], meet[2], 11f, pw > 0.5f ? CELESTE : PALE, 0.4f);
            int f1 = (int) (s / 32f) % 16, f2 = (int) (s / 32f + 8) % 16;
            CelesteFx.sprite(k, CelesteFx.EXPLOSION, f1, meet[0], meet[1], meet[2], 3.2f, 3.2f, s / 300f, PALE, 0.5f * (1f - f1 / 16f), 0);
            CelesteFx.sprite(k, CelesteFx.EXPLOSION, f2, meet[0], meet[1], meet[2], 2.6f, 2.6f, -s / 260f, pw > 0.5f ? CELESTE : PALE, 0.5f * (1f - f2 / 16f), 0);
            if (d < 500f) {
                float u = d / 500f;
                CelesteFx.disc(k, CelesteFx.RING, 0, meet[0], meet[1], meet[2], CelesteFx.toCamera(), 2f + 14f * expoOut(u),
                        0f, 0xFFFFFF, 1f - u, 0);
            }
            long gen = (long) (s / 300f);
            for (long g = gen - 1; g <= gen; g++) {
                sparks(k, meet, s - g * 300f, 12, 30f, seed + 500 + g, pw > 0.5f ? CELESTE : PALE, 600f, 0.18f, null);
            }
            long bolt = (long) (s / 90f);
            for (int b = 0; b < 2; b++) {
                if (rnd(seed + 600 + bolt, b, 1) < 0.35f) continue;
                float[] to = {meet[0] + (rnd(seed + 600 + bolt, b, 2) - 0.5f) * 14f, 0f, meet[2] + (rnd(seed + 600 + bolt, b, 3) - 0.5f) * 8f};
                CelesteFx.bolt(k, meet, to, seed + 700 + bolt * 7 + b, (long) s, 8, 1.6f, 0.22f, pw > 0.5f ? CELESTE : PALE, 0.9f);
            }
        }
    }

    /** One beam: the beacon's own beam texture in a prism round it, an outer haze, a white core, rings running down it. */
    static void beam(SvenRaster k, float[] a, float[] b, float r, int col, int deep, float s, float alpha) {
        if (alpha <= 0.01f) return;
        CelesteFx.prism(k, CelesteFx.BEAM, a, b, r * 2.3f, 6, 5f, -s / 110f, s / 400f, deep, 0.35f * alpha, 0);
        CelesteFx.prism(k, CelesteFx.BEAM, a, b, r, 6, 3f, -s / 70f, -s / 300f, col, 0.9f * alpha, 0);
        CelesteFx.prism(k, SvenScene.S_WHITE, a, b, r * 0.42f, 5, 3f, 0f, 0f, 0xFFFFFF, 0.9f * alpha, 0);
        float[] d = {b[0] - a[0], b[1] - a[1], b[2] - a[2]};
        float len = CelesteFx.len(d);
        if (len < 0.5f) return;
        CelesteFx.norm(d);
        for (int i = 0; i < 6; i++) {
            float ph = ((s / 420f + i / 6f) % 1f);
            float[] p = add(a, d, len * ph);
            CelesteFx.disc(k, CelesteFx.RING, 0, p[0], p[1], p[2], d, r * 2.6f, i, 0xFFFFFF, 0.5f * alpha * (float) Math.sin(Math.PI * ph), 0);
        }
        CelesteFx.glow(k, a[0], a[1], a[2], r * 4f, col, 0.7f * alpha);
    }

    static void gather(SvenRaster k, float s, float[] at, int col, long seed, float g) {
        for (int i = 0; i < 22; i++) {
            float period = 460f;
            float u = ((s + rnd(seed, i, 1) * period) % period) / period;
            double a = rnd(seed, i, 2) * 6.28 + u * 3.0;
            double b = (rnd(seed, i, 3) - 0.5) * 2.4;
            float r = 7f * (float) Math.pow(1f - u, 1.4);
            float x = at[0] + (float) (Math.cos(a) * Math.cos(b)) * r, y = at[1] + (float) Math.sin(b) * r, z = at[2] + (float) (Math.sin(a) * Math.cos(b)) * r;
            CelesteFx.sprite(k, i % 2 == 0 ? CelesteFx.GLITTER : CelesteFx.ENCHANT, (int) (u * 8) % 8, x, y, z, 0.9f, 0f, i % 3 == 0 ? 0xFFFFFF : col,
                    g * (float) Math.sin(Math.PI * u));
        }
        CelesteFx.glow(k, at[0], at[1], at[2], 1f + 3f * g, col, 0.4f + 0.5f * g);
        CelesteFx.glow(k, at[0], at[1], at[2], 0.6f + 1.2f * g, 0xFFFFFF, 0.6f * g);
    }

    /** The moon lends its light: a beam straight down onto the soul, rings coming down it, a ring along the ground. */
    static void power(SvenRaster k, float s, long seed) {
        float[] c = {soulNow.x, 0f, soulNow.z};
        float r = 2.8f * expoOut(span(s, POWER - 140, POWER)) * (1f - smooth(span(s, POWER + 250, POWER + 1150)));
        if (r > 0.05f) {
            float[] top = {c[0], c[1] + 80f, c[2]};
            CelesteFx.prism(k, CelesteFx.BEAM, top, c, r * 1.8f, 6, 6f, s / 80f, s / 500f, CELESTE_DEEP, 0.4f, 0);
            CelesteFx.prism(k, CelesteFx.BEAM, top, c, r, 6, 4f, s / 60f, -s / 400f, CELESTE, 0.9f, 0);
            CelesteFx.prism(k, SvenScene.S_WHITE, top, c, r * 0.45f, 5, 4f, 0f, 0f, 0xFFFFFF, 0.95f, 0);
            for (int i = 0; i < 5; i++) {
                float ph = ((s / 300f + i / 5f) % 1f);
                CelesteFx.disc(k, CelesteFx.RING, 0, c[0], 30f * (1f - ph), c[2], new float[]{0f, 1f, 0f}, r * 2.5f, i, 0xFFFFFF,
                        0.6f * (float) Math.sin(Math.PI * ph), 0);
            }
        }
        float d = s - POWER;
        if (d >= 0f && d < 900f) {
            float u = d / 900f;
            CelesteFx.disc(k, CelesteFx.RING, 0, c[0], 0.3f, c[2], new float[]{0f, 1f, 0f}, 2f + 16f * expoOut(u), 0f,
                    CELESTE, (1f - u) * 0.9f, 0);
            sparks(k, new float[]{c[0], 1f, c[2]}, d, 24, 26f, seed + 800, CELESTE, 800f, 0.2f, new float[]{0f, 1.2f, 0f});
        }
    }

    // ------------------------------------------------------------------ the blast, and the stars going home

    static float[] boomCentre;

    static void boom(SvenRaster k, float s, long seed) {
        float d = s - BOOM;
        if (boomCentre == null) boomCentre = rig(foe(BOOM - 1)).c;
        float[] c = boomCentre, cam = CelesteFx.toCamera();
        CelesteFx.glow(k, c[0], c[1], c[2], 16f * (0.6f + 0.4f * expoOut(d / 120f)), 0xFFFFFF, (float) Math.exp(-d / 260.0));
        CelesteFx.glow(k, c[0], c[1], c[2], 24f, CELESTE, 0.5f * (float) Math.exp(-d / 500.0));
        for (int i = 0; i < 12; i++) {
            float di = d - i * 12f;
            if (di < 0f || di > 520f) continue;
            float[] o = {rnd(seed + 900, i, 1) - 0.5f, rnd(seed + 900, i, 2) - 0.5f, rnd(seed + 900, i, 3) - 0.5f};
            float[] p = add(c, o, 8f);
            float sz = 3.5f + 2.5f * rnd(seed + 900, i, 4);
            float fu = di / 520f;
            CelesteFx.sprite(k, CelesteFx.EXPLOSION, frame(CelesteFx.EXPLOSION, di, 520f), p[0], p[1], p[2], sz, sz, i, i % 3 == 0 ? CELESTE : PALE,
                    0.8f * (1f - fu) * (1f - fu), 0);
        }
        float[][] normals = {cam, {0f, 1f, 0f}, {1f, 0.3f, 0.2f}};
        for (int j = 0; j < normals.length; j++) {
            float dj = d - j * 40f;
            if (dj < 0f || dj > 900f) continue;
            float u = dj / 900f;
            CelesteFx.disc(k, CelesteFx.RING, 0, c[0], c[1], c[2], normals[j], 3f + 30f * expoOut(u), j, j == 0 ? 0xFFFFFF : PALE,
                    (1f - u) * 0.9f, 0);
        }
        sparks(k, c, d, 60, 55f, seed + 950, CELESTE, 1400f, 0.3f, null);
    }

    static void starsRise(SvenRaster k, float s) {
        int i = 0;
        for (Voxel v : voxelsOf()) {
            float on = span(s, STARRISE + v.delay + 200f, STARRISE + v.delay + 500f) * (1f - span(s, STARRISE + v.delay + 1500f, STARRISE + v.delay + 2300f));
            if (on > 0f) {
                float[] p = voxelAt(v, s), q = voxelAt(v, s - 45f);
                float tw = 0.7f + 0.3f * (float) Math.sin(s / 80.0 + i);
                CelesteFx.streak(k, CelesteFx.BAND, 0, q[0], q[1], q[2], p[0], p[1], p[2], 0.5f, CELESTE, 0.5f * on, 0);
                CelesteFx.sprite(k, CelesteFx.GLITTER, (int) (s / 70 + i) % 8, p[0], p[1], p[2], 1.4f, 0f, i % 3 == 0 ? CELESTE : 0xFFFFFF, on * tw);
            }
            i++;
        }
    }

    /** The soul's flame spiralling down into the point over the rock; the dye made with a flash. */
    static void condense(SvenRaster k, float s, long seed, float fade) {
        float[] at = DYE_AT;
        float kk = span(s, CONDENSE, FORMED);
        if (s < FORMED + 40f) {
            for (int i = 0; i < 48; i++) {
                float r0 = 3f + 6f * rnd(seed + 1000, i, 1);
                float ang = rnd(seed + 1000, i, 2) * 6.283f + kk * 8f;
                float r = r0 * (1f - cubicIn(clamp01(kk * 1.15f - 0.15f * rnd(seed + 1000, i, 3))));
                float y = at[1] + (rnd(seed + 1000, i, 4) - 0.3f) * 4f * (1f - kk);
                CelesteFx.sprite(k, CelesteFx.SOUL_FIRE, 0, at[0] + (float) Math.cos(ang) * r, y, at[2] + (float) Math.sin(ang) * r * 0.7f, 0.8f, 1f, 0f,
                        i % 3 == 0 ? 0xFFFFFF : CELESTE, clamp01(kk * 3f) * 0.9f, 0);
            }
        }
        CelesteFx.glow(k, at[0], at[1], at[2], 2f + 5f * kk, CELESTE, 0.6f * kk * (1f - span(s, FORMED + 100, ARRIVE + 600)) * fade);
        float d = s - FORMED;
        if (d >= 0f && d < 800f) {
            float u = d / 800f;
            CelesteFx.disc(k, CelesteFx.RING, 0, at[0], at[1], at[2], CelesteFx.toCamera(), 1f + 10f * expoOut(u), 0f,
                    0xFFFFFF, 1f - u, 0);
            for (int i = 0; i < 24; i++) {
                double a = i * 2 * Math.PI / 24;
                float rr = 1f + 9f * expoOut(u);
                CelesteFx.sprite(k, CelesteFx.GLITTER, (int) (d / 60 + i) % 8, at[0] + (float) Math.cos(a) * rr, at[1] + (float) Math.sin(a) * rr * 0.8f,
                        at[2], 1.3f, 0f, i % 2 == 0 ? CELESTE : 0xFFFFFF, 1f - u);
            }
            CelesteFx.glow(k, at[0], at[1], at[2], 6f, 0xFFFFFF, (1f - u) * 0.8f);
        }
    }

    // ================================================================== over everything: the panels of the anime

    /** The impact frame's black, laid over the sky before the two of them are drawn white. */
    static void impactBack(ChopScene.Canvas c, int w, int h) {
        c.fill(0, 0, w, h, impactPhase((long) rNow) == 2 ? 0xFF1B5FA8 : 0xFF000000);
    }

    /** Where on the screen the impact frame's blow lands. */
    static float[] impactAt(long since) {
        float at = impactOf(since);
        float[] p = at == BOOM ? rig(foe(BOOM - 1)).c : hitPoint(at);
        ChopScene.project(p[0], p[1], p[2]);
        return new float[]{ChopScene.P[0], ChopScene.P[1]};
    }

    /** The letterbox for the beam and after, the impact frames' focus lines, the cut-ins. */
    static void overlay(ChopScene.Canvas c, SlayerTimeline tl, long t, long since, int w, int h) {
        float s = sNow;
        float bars = smoother(span(s, BEAM - 450, BEAM - 50)) * (1f - smoother(span(s, BACK + 200, LANDED + 400)));
        if (bars > 0.005f) {
            float bh = h * 0.075f * bars;
            c.fill(0, 0, w, bh, 0xFF000000);
            c.fill(0, h - bh, w, bh, 0xFF000000);
        }
        if (impact(since)) {
            float[] p = impactAt(since);
            focusLines(c, w, h, p[0], p[1], since, tl.seed() + 9, 1f, impactPhase(since) == 2 ? 0x000000 : 0xFFFFFF);
        } else if (s >= BARRAGE && s < BREAK) {
            // Rushing lines into the barrage, faint.
            float[] p = hitPointNow();
            focusLines(c, w, h, p[0], p[1], since, tl.seed() + 19, 0.22f * window(s, BARRAGE, BREAK, 150, 40), 0xFFFFFF);
        }
        cutIns(c, tl, s, w, h);
        Manga.sfx(c, tl, since, s, w, h);
    }

    /** Between their paws on the screen, now. */
    static float[] hitPointNow() {
        Rig a = soulRig, b = foeRig;
        float[] p = b == null ? a.c : lerp3(lerp3(a.paw(true), a.paw(false), 0.5f), lerp3(b.paw(true), b.paw(false), 0.5f), 0.5f);
        ChopScene.project(p[0], p[1], p[2]);
        return new float[]{ChopScene.P[0], ChopScene.P[1]};
    }

    /** Anime focus lines: thin spears from past the screen's edges towards a point, sharp at the inner end. */
    static void focusLines(ChopScene.Canvas c, int w, int h, float cx, float cy, long since, long seed, float alpha, int rgb) {
        int n = 44;
        long frame = since / 40;
        float reach = (float) Math.hypot(w, h);
        for (int i = 0; i < n; i++) {
            float ang = (i + rnd(seed, i + (int) frame * 37, 61)) * 6.283f / n;
            float cs = (float) Math.cos(ang), sn = (float) Math.sin(ang);
            float r0 = h * (0.22f + 0.18f * rnd(seed, i + (int) frame * 13, 62)), r1 = reach;
            float wide = 1.5f + 4f * rnd(seed, i + (int) frame * 7, 64);
            int col = a(alpha * (0.55f + 0.45f * rnd(seed, i, 63))) | rgb;
            // A spear: three lengths, each narrower towards the point.
            float m1 = r0 + (r1 - r0) * 0.12f, m2 = r0 + (r1 - r0) * 0.35f;
            c.line(cx + cs * r0, cy + sn * r0, cx + cs * m1, cy + sn * m1, wide * 0.25f, col);
            c.line(cx + cs * m1, cy + sn * m1, cx + cs * m2, cy + sn * m2, wide * 0.55f, col);
            c.line(cx + cs * m2, cy + sn * m2, cx + cs * r1, cy + sn * r1, wide, col);
        }
    }

    /** A star of light: four long spikes and four short, each in two widths so it tapers. */
    static void glint(ChopScene.Canvas c, float x, float y, float r, float turn, int argb) {
        if ((argb >>> 24) < 4 || r < 1f) return;
        for (int i = 0; i < 8; i++) {
            float ang = turn + i * (float) Math.PI / 4f;
            float len = i % 2 == 0 ? r : r * 0.38f;
            float cs = (float) Math.cos(ang), sn = (float) Math.sin(ang);
            c.line(x, y, x + cs * len * 0.4f, y + sn * len * 0.4f, Math.max(1.5f, r * 0.07f), argb);
            c.line(x, y, x + cs * len, y + sn * len, Math.max(0.75f, r * 0.025f), argb);
        }
    }

    // ------------------------------------------------------------------ the cut-ins: the eyes, each in a band across the screen

    static final SvenRaster CUT_A = new SvenRaster(160_000), CUT_B = new SvenRaster(160_000);
    static final String KEY_CUT_A = "sven_cut_a", KEY_CUT_B = "sven_cut_b";

    static void cutIns(ChopScene.Canvas c, SlayerTimeline tl, float s, int w, int h) {
        if (s < CUT1 || s > CUT_OUT + 250) return;
        float bandH = h * 0.2f;
        // The soul's, across the top, sliding in from the left; the star wolf's, across the bottom, from the right.
        float inA = expoOut(span(s, CUT1, CUT1 + 220)), inB = expoOut(span(s, CUT2, CUT2 + 220));
        float out = cubicIn(span(s, CUT_OUT - 120, CUT_OUT + 160));
        float topY = h * 0.13f, botY = h * 0.67f;
        float ax = -w * (1f - inA) - w * 1.1f * out, bx = w * (1f - inB) + w * 1.1f * out;
        cutIn(c, CUT_A, KEY_CUT_A, tl, s, ax, topY, w, bandH, true);
        if (s >= CUT2) cutIn(c, CUT_B, KEY_CUT_B, tl, s, bx, botY, w, bandH, false);
    }

    /** One band at (x, y), {@code w x bh}, slanted: dark, wind streaming through it, the wolf's eyes close up, a glint. */
    static void cutIn(ChopScene.Canvas c, SvenRaster k, String key, SlayerTimeline tl, float s, float x, float y, int w, float bh, boolean soul) {
        if (x >= w || x + w <= 0) return;
        Rig r = soul ? soulRig : foeRig;
        if (r == null) return;
        long seed = tl.seed() + (soul ? 1 : 2);
        int col = soul ? SOUL : CELESTE;
        float slant = bh * 0.35f * (soul ? 1f : -1f);
        // The band: a parallelogram, white-edged, dark.
        c.quad(SeraphScene.TEX_WHITE, x - Math.abs(slant), y - 2f, w + 2f * Math.abs(slant), 0f, slant, bh + 4f, 0, 0, 4, 4, 0xFFFFFFFF);
        c.quad(SeraphScene.TEX_WHITE, x - Math.abs(slant), y, w + 2f * Math.abs(slant), 0f, slant, bh, 0, 0, 4, 4, 0xFF05070E);
        for (int i = 0; i < 16; i++) {
            float life = 260f + 180f * rnd(seed, i, 1);
            float ph = ((s + rnd(seed, i, 2) * life) % life) / life;
            float v = 0.08f + 0.84f * rnd(seed, i, 3);
            float lx = x + (soul ? ph : 1f - ph) * w * 1.3f - w * 0.15f + slant * v, ly = y + bh * v;
            float len = w * (0.08f + 0.1f * rnd(seed, i, 4));
            c.line(lx, ly, lx + len * (soul ? -1 : 1), ly, 1f, a(0.25f + 0.3f * rnd(seed, i, 5)) | (i % 3 == 0 ? 0xFFFFFF : col));
        }
        // The head, a close camera on its eyes, three-quarters on, rendered into the band.
        float[] save = {ChopScene.cy, ChopScene.sy, ChopScene.cp, ChopScene.sp, ChopScene.size, ChopScene.fx, ChopScene.fy, ChopScene.fz,
                ChopScene.sx0, ChopScene.sy0, ChopScene.rollC, ChopScene.rollS};
        try {
            float[] eL = r.eye(true), eR = r.eye(false);
            float[] eye = lerp3(eL, eR, 0.5f);
            Pose p = soul ? soulNow : foeNow;
            // Turned to look it in the face, three-quarters on: the camera's way to us along its nose, then off to a side.
            float[] nose = r.nose();
            double yaw = Math.atan2(-nose[0], nose[2]) + Math.toRadians(soul ? -26 : 26), pitch = Math.toRadians(-4);
            ChopScene.cy = (float) Math.cos(yaw);
            ChopScene.sy = (float) Math.sin(yaw);
            ChopScene.cp = (float) Math.cos(pitch);
            ChopScene.sp = (float) Math.sin(pitch);
            ChopScene.roll(0f);
            SvenScene.Part head = r.parts.get(SvenScene.HEAD);
            ChopScene.size = bh / (head.hy * 2f * 1.3f);
            ChopScene.fx = eye[0];
            ChopScene.fy = eye[1];
            ChopScene.fz = eye[2];
            float since = s - (soul ? CUT1 : CUT2);
            ChopScene.sx0 = x + w * (soul ? 0.62f : 0.38f) + (soul ? 1 : -1) * w * 0.03f * span(s, soul ? CUT1 : CUT2, CUT_OUT);
            ChopScene.sy0 = y + bh * 0.5f;
            k.bind();
            int scale = GraveEndings.rasterScale;
            if (k.r.begin(Math.max(0f, x - Math.abs(slant)), y, Math.min(w, x + w + Math.abs(slant)), y + bh, scale)) {
                k.r.object = 1;
                SvenRaster.lights = 0;
                if (soul) SvenScene.drawWolf(k, r.parts, slotSoul(), 1f, 1f, 1f, 0.6f, 0xBFF6FF);
                else SvenScene.drawWolf(k, r.parts, SvenScene.S_STAR, 1f, 1f, 1f, 0.25f, CELESTE);
                k.r.inkRgb = soul ? 0xA8F4FF : STAR_RIM;
                k.r.inkObjects(Math.max(1, Math.round(SvenScene.inkPx(k.r.scale) * 0.6f)));
                c.image(key, k.r.px, k.r.w, k.r.h, k.r.x, k.r.y, k.r.w / k.r.scale, k.r.h / k.r.scale);
            }
            // Its eyes light: a soft glow, then a slit of white in each, edged in the colour it burns.
            float lit = smooth(span(since, 120f, 260f));
            for (float[] e : new float[][]{eL, eR}) {
                ChopScene.project(e[0], e[1], e[2]);
                float ew = bh * 0.1f, eh = Math.max(1.5f, bh * 0.03f);
                ChopScene.glow(c, ChopScene.P[0], ChopScene.P[1], bh * 0.32f, col, 0.45f * lit);
                c.fill(ChopScene.P[0] - ew / 2f - 1.5f, ChopScene.P[1] - eh / 2f - 1f, ew + 3f, eh + 2f, a(lit) | col);
                c.fill(ChopScene.P[0] - ew / 2f, ChopScene.P[1] - eh / 2f, ew, eh, a(lit) | 0xFFFFFF);
            }
            // The glint in its eye.
            float g = since - 240f;
            if (g >= 0f && g < 420f) {
                float u = 1f - g / 420f;
                ChopScene.project(eL[0], eL[1], eL[2]);
                glint(c, ChopScene.P[0], ChopScene.P[1], bh * (0.2f + 0.3f * expoOut(1f - u)) * u + 1f, 0.3f * (1f - u), a(u) | 0xFFFFFF);
            }
        } finally {
            ChopScene.cy = save[0];
            ChopScene.sy = save[1];
            ChopScene.cp = save[2];
            ChopScene.sp = save[3];
            ChopScene.size = save[4];
            ChopScene.fx = save[5];
            ChopScene.fy = save[6];
            ChopScene.fz = save[7];
            ChopScene.sx0 = save[8];
            ChopScene.sy0 = save[9];
            ChopScene.rollC = save[10];
            ChopScene.rollS = save[11];
        }
    }
}
