package com.butcher.render;

import com.butcher.anim.SeraphTimeline;
import com.butcher.anim.SeraphTimeline.Ending;
import com.butcher.render.SeraphScene.Part;
import com.butcher.render.SeraphScene.Pose;
import com.butcher.render.art.SeraphArt;

import java.util.List;
import java.util.Random;

import static com.butcher.anim.SeraphTimeline.ease;
import static com.butcher.render.SeraphScene.*;

/**
 * The Seraph's big endings, on SeraphScene's machinery (its scene raster, its layers, its camera):
 * <ul>
 *   <li><b>The jackpot</b> (the Upgrade, the Idol): the Seraph blinks out; eight solid endermen blink in round the
 *       beam, stare, scream, and are dragged into it; the shock throws up the end stone, which falls and settles.</li>
 *   <li><b>"The Eye Opens"</b> (the Judgement Core), rebuilt 2026-11-08: the beam is sucked back into the glyph and
 *       time stops; the glass cracks in three steps with light leaking out, bursts, and the core is simply there; its
 *       lids open in three steps; it looks up at the Seraph, at each crystal, then out at you, and blinks; then
 *       it takes everything - the Seraph a part at a time, the crystals, the pillars block by block - into its
 *       pupil, so nothing is left lying about.</li>
 *   <li><b>"The Seraph's Wings"</b> (the Byzantium Dye), the user's pick on 2026-11-08: time stops and the world
 *       greys; he rises off the ground, six wings of Byzantium light unfold a pair at a time under a halo of the
 *       enchanting table's glyphs; he flares white and bursts into paint that rains over everything, and the dye
 *       comes down out of the light.</li>
 * </ul>
 */
final class SeraphEndings {
    private SeraphEndings() {}

    // ================================================================== the jackpot

    /** Where enderman {@code k} stands on its ring round the beam. */
    static float[] jPos(int k) {
        double ang = Math.toRadians(22.5 + k * 45);
        return new float[]{BX + (float) Math.cos(ang) * 30f, BZ - 4f + (float) Math.sin(ang) * 12f};
    }

    static void jackpotModels(SeraphTimeline tl, long t, long pt) {
        float pull = Math.max(0f, tl.jPull(t));
        if (t < SeraphTimeline.J_PULLED) {
            for (int k = 0; k < SeraphTimeline.J_COUNT; k++) {
                long in = SeraphTimeline.jIn(k);
                if (t < in) continue;
                // A blink in: there, gone, there.
                if (t < in + 70 && (t - in) / 25 % 2 == 1) continue;
                float kk = Math.max(0f, Math.min(1f, (pull - k * 0.05f) / 0.65f));
                if (kk >= 1f) continue;
                float[] at = jPos(k);
                Pose p = new Pose();
                p.x = at[0];
                p.z = at[1];
                p.yaw = (float) Math.atan2(BX - at[0], BZ - at[1]);
                p.creepy = t >= SeraphTimeline.J_STARE ? 1f : 0.4f;
                p.carry = false;
                p.armX = new float[]{0f, 0f};
                p.armZ = new float[]{0.05f, -0.05f};
                if (t >= SeraphTimeline.J_STARE) {
                    float s = 0.4f * Math.min(1f, (t - SeraphTimeline.J_STARE) / 200f);
                    p.shakeX = s * (float) Math.sin(t * 1.7 + k);
                    p.shakeZ = s * (float) Math.cos(t * 2.3 + k);
                }
                List<Part> parts = rig(p);
                SeraphScene.SCENE.object = 10 + k;
                SeraphScene.world = false;
                // Dragged into the beam: a tightening spiral, shrinking.
                float[] centre = {BX, FEET + 20f, BZ};
                double ang = ease(kk) * Math.PI * 2.5;
                float shrink = (float) Math.pow(1f - ease(kk), 1.2);
                float[] spin = ry(ang);
                for (Part q : parts) {
                    if (kk > 0f) {
                        float[] o = apply(spin, q.x - centre[0], q.y - centre[1], q.z - centre[2]);
                        q.x = centre[0] + o[0] * shrink;
                        q.y = centre[1] + o[1] * shrink;
                        q.z = centre[2] + o[2] * shrink;
                        q.hx *= shrink;
                        q.hy *= shrink;
                        q.hz *= shrink;
                        q.X = apply(spin, q.X[0], q.X[1], q.X[2]);
                        q.Y = apply(spin, q.Y[0], q.Y[1], q.Y[2]);
                        q.Z = apply(spin, q.Z[0], q.Z[1], q.Z[2]);
                        q.glow = 0.4f * kk;
                    }
                    drawPart(q);
                }
            }
        }
        endStone(tl, t);
    }

    /** The end stone thrown up by the shock: {x, z, half, vx, vz, vy, spin x, spin y} each (the timeline's, placed at the beam). */
    private static float[][] stones(long seed) {
        float[][] out = SeraphTimeline.jStones(seed);
        for (float[] st : out) {
            st[0] += BX;
            st[1] += BZ;
        }
        return out;
    }

    static final float GRAVITY = SeraphTimeline.J_GRAVITY;

    /**
     * A stone's state {x, y, z, rot x, rot y, landed (0/1)} {@code since} seconds after the shock: it flies, lands, bounces
     * once and lies still - the user, 2026-11-08: the end stone used to float about for the whole showcase.
     */
    static float[] stone(float[] s, float since) {
        float half = s[2], y0 = FEET - half, rest = FEET + half;
        float vy = s[5];
        float t1 = (vy + (float) Math.sqrt(vy * vy + 2 * GRAVITY * (y0 - rest))) / GRAVITY;
        float x, y, z, ax, ay;
        if (since < t1) {
            x = s[0] + s[3] * since;
            z = s[1] + s[4] * since;
            y = y0 + vy * since - GRAVITY * since * since / 2f;
            ax = s[6] * since;
            ay = s[7] * since;
            return new float[]{x, y, z, ax, ay, 0f};
        }
        float lx = s[0] + s[3] * t1, lz = s[1] + s[4] * t1;
        float impact = vy - GRAVITY * t1;
        float vb = Math.abs(impact) * 0.28f, t2 = 2f * vb / GRAVITY;
        float b = since - t1;
        // Settling flat: the tumble eases to the nearest quarter turn as it lands.
        float fax = Math.round(s[6] * t1 / (Math.PI / 2)) * (float) (Math.PI / 2), fay = s[7] * t1;
        if (b < t2) {
            x = lx + s[3] * 0.25f * b;
            z = lz + s[4] * 0.25f * b;
            y = rest + vb * b - GRAVITY * b * b / 2f;
            float k = b / t2;
            return new float[]{x, y, z, s[6] * t1 + (fax - s[6] * t1) * k, fay, 1f};
        }
        return new float[]{lx + s[3] * 0.25f * t2, rest, lz + s[4] * 0.25f * t2, fax, fay, 1f};
    }

    static void endStone(SeraphTimeline tl, long t) {
        if (t < SeraphTimeline.J_SHOCK) return;
        float since = (t - SeraphTimeline.J_SHOCK) / 1000f;
        float[][] all = stones(tl.seed());
        SeraphScene.world = false;
        int[][] full = {SeraphScene.FULL, SeraphScene.FULL, SeraphScene.FULL, SeraphScene.FULL, SeraphScene.FULL, SeraphScene.FULL};
        for (int i = 0; i < all.length; i++) {
            float[] st = stone(all[i], since);
            float[] r = mul(ry(st[4]), rx(st[3]));
            SeraphScene.SCENE.object = 30 + i;
            float hf = all[i][2];
            box(st[0], st[1], st[2], col(r, 0), col(r, 1), col(r, 2), hf, hf, hf, S_END_STONE, full, 1f, 1f, 0.95f, 0f, true, -1, null);
        }
    }

    static void jackpotEffects(ChopScene.Canvas c, CrystalVeins.Fill layer, SeraphTimeline tl, long t, int w, int h) {
        float g = unitFor(h);
        float a = ChopScene.sceneAlpha;
        // The Seraph blinking out, and each enderman blinking in.
        burst(layer, t - SeraphTimeline.J_VANISH, SeraphTimeline.seraphX(SeraphTimeline.REVEAL), 0f, g, 60);
        for (int k = 0; k < SeraphTimeline.J_COUNT; k++) {
            float[] at = jPos(k);
            burst(layer, t - SeraphTimeline.jIn(k), at[0], at[1], g, 70 + k);
        }
        // Dragged into the beam: a trail of portal particles spiralling in.
        float pull = tl.jPull(t);
        if (pull > 0f && pull < 1f) {
            Random r = new Random(tl.seed() * 37 + 4);
            for (int i = 0; i < 60; i++) {
                double ang = r.nextFloat() * Math.PI * 2 + pull * 9;
                float rr = (1f - pull) * (14f + 26f * r.nextFloat());
                ChopScene.project(BX + (float) Math.cos(ang) * rr, FEET + 4f + r.nextFloat() * 36f, BZ + (float) Math.sin(ang) * rr * 0.6f);
                layer.fill(sn(ChopScene.P[0]), sn(ChopScene.P[1]), g, g,
                        ChopScene.alpha(a * (0.4f + 0.6f * pull)) | (i % 3 == 0 ? 0xFFE0FA : i % 3 == 1 ? 0xC74EBD : 0x8A2BE2));
            }
        }
        // The shock: rings of touching squares racing out along the ground, then dust where each stone lands.
        long sh = t - SeraphTimeline.J_SHOCK;
        if (sh >= 0 && sh < 650) {
            float k = sh / 650f;
            for (int ring = 0; ring < 3; ring++) {
                float rk = k - ring * 0.12f;
                if (rk <= 0f || rk >= 1f) continue;
                float reach = 120f * ease(rk);
                int n = 96;
                for (int i = 0; i < n; i++) {
                    double ang = i / (double) n * Math.PI * 2;
                    ChopScene.project(BX + (float) Math.cos(ang) * reach, FEET + 0.5f, BZ + (float) Math.sin(ang) * reach * 0.6f);
                    layer.fill(sn(ChopScene.P[0]), sn(ChopScene.P[1]), g * 2, g,
                            ChopScene.alpha((1f - rk) * a) | (i % 2 == 0 ? 0xC74EBD : 0xFFE0FA));
                }
            }
        }
        if (sh >= 0) {
            float since = sh / 1000f;
            float[][] all = stones(tl.seed());
            Random r = new Random(tl.seed() * 43 + 7);
            for (float[] s : all) {
                float[] st = stone(s, since);
                if (st[5] < 1f) continue;
                float half = s[2], y0 = FEET - half, rest = FEET + half, vy = s[5];
                float t1 = (vy + (float) Math.sqrt(vy * vy + 2 * GRAVITY * (y0 - rest))) / GRAVITY;
                float d = since - t1;
                if (d < 0f || d > 0.5f) continue;
                float k = d / 0.5f;
                for (int i = 0; i < 8; i++) {
                    double ang = r.nextFloat() * Math.PI * 2;
                    ChopScene.project(st[0] + (float) Math.cos(ang) * (half + 4f * k), FEET + 1f + 3f * k, st[2] + (float) Math.sin(ang) * (half + 4f * k) * 0.6f);
                    layer.fill(sn(ChopScene.P[0]), sn(ChopScene.P[1]), g, g,
                            ChopScene.alpha((1f - k) * 0.85f * a) | (i % 2 == 0 ? 0xE6E2A8 : 0xBDB98A));
                }
            }
        }
    }

    // ================================================================== the Eye (the Judgement Core)

    /** The Seraph's parts come away limbs first: arms, legs, the head, the body. */
    private static final int[] PART_ORDER = {4, 5, 0, 1, 2, 3};
    /** Everything the Eye takes: six of the Seraph's, the two crystals, then each pillar from the top down. */
    static final int PULLED = 6 + 2 + 2 * (SeraphScene.PILLAR_BLOCKS + 1);

    static int crystalIndex(int side) {
        return 6 + (side < 0 ? 0 : 1);
    }

    static int blockIndex(int side, int row) {
        // The plinth goes first, then the blocks from the top down.
        int fromTop = SeraphScene.PILLAR_BLOCKS - row;
        return 8 + (side < 0 ? 0 : SeraphScene.PILLAR_BLOCKS + 1) + fromTop;
    }

    /** How far the Eye has taken a crystal's beam away, 0..1: it fades as the crystal comes loose. */
    static float crystalTaken(SeraphTimeline tl, long t, int side) {
        return Math.min(1f, tl.eyePull(t, crystalIndex(side), PULLED) * 5f);
    }

    /** The core: where the glyph stood, hovering up a little once it has popped out. */
    static float[] eyeCorePos(SeraphTimeline tl, long t) {
        float hover = ease((t - SeraphTimeline.E_BURST - 150) / 500f);
        float bob = 0.6f * (float) Math.sin(t / 420.0) * hover;
        float y = FEET + 8f + 7f * hover + bob;
        float show = tl.eyeShow(t);
        float[] rest = eyeRest();
        return new float[]{BX + (rest[0] - BX) * show, y + (rest[1] - (FEET + 15f)) * show, BZ + (rest[2] - BZ) * show};
    }

    static float[] eyeRest() {
        return new float[]{BX, FEET + 18f, BZ};
    }

    /** The core's half-size: a beacon's core grown into a full head, popping out a little past it. */
    static float coreHalf(SeraphTimeline tl, long t) {
        return 7f * tl.eyeForm(t);
    }

    /** The pupil: everything is pulled to it - the middle of the core's front face. */
    static float[] pupil(SeraphTimeline tl, long t) {
        float[] cp = eyeCorePos(tl, t);
        float hs = Math.max(1f, coreHalf(tl, t));
        float[] f = coreAxes(tl, t)[2];
        return new float[]{cp[0] + f[0] * hs, cp[1] + f[1] * hs, cp[2] + f[2] * hs};
    }

    /** The core's axes: square to the camera, turned a little with each glance. */
    static float[][] coreAxes(SeraphTimeline tl, long t) {
        float[] turn = tl.eyeTurn(t);
        float[] r = mul(ry(Math.toRadians(-YAW0 + turn[0])), rx(Math.toRadians(-turn[1])));
        return new float[][]{col(r, 0), col(r, 1), col(r, 2)};
    }

    static void eyeLights(SeraphTimeline tl, long t) {
        if (t < SeraphTimeline.E_BURST) return;
        float[] cp = eyeCorePos(tl, t);
        light(cp[0], cp[1], cp[2] + 6f, 60f, 0xD42F2F, 0.35f + 0.4f * tl.eyePulse(t));
    }

    static void eyeCamera(SeraphTimeline tl, long t, int w, int h) {
        // In on the core and the Seraph behind it, his head in the shot; then onto the core as it is shown.
        // From the core's foot to the top of the Seraph's head, inside the letterbox.
        float k = ease((t - SeraphTimeline.E_SUCK) / 900f);
        if (k <= 0f) return;
        ChopScene.size *= 1f + 0.06f * k;
        ChopScene.fy = 2f + (FEET + 25f - 2f) * k;
        ChopScene.fz = BZ * 0.45f * k;
        ChopScene.sy0 = h * (0.54f - 0.04f * k);
        float show = ease((t - tl.arrive() + 900) / 900f);
        if (show > 0f) {
            float ts = Math.min(1.35f, h / 300f);
            float above = showBanner ? 24f * ts : 0f, below = 45f * ts;
            float[] rest = eyeRest();
            ChopScene.fx += (rest[0] - ChopScene.fx) * show;
            ChopScene.fy += (rest[1] - ChopScene.fy) * show;
            ChopScene.fz += (rest[2] - ChopScene.fz) * show;
            ChopScene.sx0 += (w / 2f - ChopScene.sx0) * show;
            ChopScene.sy0 += (h / 2f - (below - above) / 2f - ChopScene.sy0) * show;
        }
    }

    /**
     * Part {@code index} of the Seraph pulled into the pupil (the Eye only): it jolts loose, then swings in on a tightening
     * spiral, turning and shrinking whole - never stretched. False once it is gone.
     */
    static boolean pullPart(SeraphTimeline tl, long t, Part q, int index) {
        if (tl.ending() != Ending.EYE) return true;
        int order = PART_ORDER[Math.max(0, Math.min(5, index))];
        float[] r = pull(tl, t, order, new float[]{q.x, q.y, q.z});
        if (r == null) return false;
        if (r[3] >= 0.999f) return true;
        float[] spin = ry(r[4]);
        q.x = r[0];
        q.y = r[1];
        q.z = r[2];
        q.hx *= r[3];
        q.hy *= r[3];
        q.hz *= r[3];
        q.X = apply(spin, q.X[0], q.X[1], q.X[2]);
        q.Y = apply(spin, q.Y[0], q.Y[1], q.Y[2]);
        q.Z = apply(spin, q.Z[0], q.Z[1], q.Z[2]);
        q.glow = Math.max(q.glow, 0.5f * (1f - r[3]));
        return true;
    }

    /** {x, y, z, scale} of a thing pulled in (or as it was, outside the Eye); null once it is gone. */
    static float[] pullPoint(SeraphTimeline tl, long t, int index, float[] at) {
        if (tl.ending() != Ending.EYE) return new float[]{at[0], at[1], at[2], 1f, 0f};
        return pull(tl, t, index, at);
    }

    private static float[] pull(SeraphTimeline tl, long t, int index, float[] at) {
        float k = tl.eyePull(t, index, PULLED);
        if (k >= 1f) return null;
        if (k <= 0f) return new float[]{at[0], at[1], at[2], 1f, 0f};
        float[] pu = pupil(tl, t);
        // Jolted loose first: a hop towards it.
        float jolt = (float) Math.sin(Math.PI * Math.min(1f, k / 0.18f)) * 1.5f * (k < 0.18f ? 1f : 0f);
        float s = ease(Math.max(0f, (k - 0.12f) / 0.88f));
        double ang = s * Math.PI * 2.2 + index * 0.7;
        float cs = (float) Math.cos(ang), sn = (float) Math.sin(ang);
        float dx = at[0] - pu[0], dy = at[1] - pu[1] + jolt, dz = at[2] - pu[2];
        float shrink = (float) Math.pow(1f - s, 1.25);
        float x = pu[0] + (dx * cs - dz * sn) * shrink, y = pu[1] + dy * shrink, z = pu[2] + (dx * sn + dz * cs) * shrink;
        return new float[]{x, y, z, Math.max(0.02f, 1f - s), (float) ang * 0.6f};
    }

    /** The landed glyph's cracks, the core, its eye. */
    static void eyeModels(SeraphTimeline tl, long t, long pt, int h) {
        if (t < SeraphTimeline.E_BURST || !has(S_DROP)) return;
        float hs = coreHalf(tl, t);
        if (hs < 0.2f) return;
        float pulse = tl.eyePulse(t);
        float[] cp = eyeCorePos(tl, t);
        float[][] ax = coreAxes(tl, t);
        int lids = tl.eyeLids(t);
        int[] look = tl.eyeLook(t);
        world = false;
        SCENE.object = 50;
        float tf = tl.eyeTransform(t);
        // The transform: a flash of light through it as it turns, and from halfway round it is the real head.
        float glow = 0.1f * pulse + 0.85f * (float) Math.sin(Math.PI * tf);
        if (tf >= 0.5f) {
            box(cp[0], cp[1], cp[2], ax[0], ax[1], ax[2], hs, hs, hs, S_DROP, SKULL, 1, 1, 1, glow, true, -1, null);
            box(cp[0], cp[1], cp[2], ax[0], ax[1], ax[2], hs * 1.0625f, hs * 1.0625f, hs * 1.0625f, S_DROP, SKULL_HAT, 1, 1, 1, glow, true, -1, null);
            return;
        }
        texture(S_EYE, SeraphArt.eye(lids, look[0], look[1], pulse), 8, 8);
        int[][] base = {SKULL[0], SKULL[1], SKULL[2], SKULL[3], null, SKULL[5]};
        int[][] hat = {SKULL_HAT[0], SKULL_HAT[1], SKULL_HAT[2], SKULL_HAT[3], null, SKULL_HAT[5]};
        box(cp[0], cp[1], cp[2], ax[0], ax[1], ax[2], hs, hs, hs, S_DROP, base, 1, 1, 1, glow, true, -1, null);
        // The front is the eye: its own texture, the lids and the look drawn texel by texel.
        int[][] front = {null, null, null, null, {0, 0, 8, 8}, null};
        box(cp[0], cp[1], cp[2], ax[0], ax[1], ax[2], hs, hs, hs, S_EYE, front, 1, 1, 1, Math.max(glow, 0.06f), true, -1, null);
        box(cp[0], cp[1], cp[2], ax[0], ax[1], ax[2], hs * 1.0625f, hs * 1.0625f, hs * 1.0625f, S_DROP, hat, 1, 1, 1, glow, true, -1, null);
    }

    /** Behind the models: the red rays round the core in its showcase. */
    static void eyeBehind(CrystalVeins.Fill back, SeraphTimeline tl, long t, int h) {
        float show = ease((t - tl.arrive() + 300) / 500f);
        if (show <= 0f) return;
        float[] cp = eyeCorePos(tl, t);
        ChopScene.project(cp[0], cp[1], cp[2]);
        float x = ChopScene.P[0], y = ChopScene.P[1];
        float u = unitFor(h);
        int n = 12;
        float turn = t / 2600f, len = h * 0.45f;
        for (int i = 0; i < n; i++) {
            float ang = turn + i * (float) Math.PI * 2f / n;
            float cs = (float) Math.cos(ang), sn = (float) Math.sin(ang);
            for (float r = h * 0.1f; r < len; r += u * 1.5f) {
                float fall = 1f - r / len;
                int col = i % 2 == 0 ? 0xD42F2F : 0x8C0000;
                float a = show * ChopScene.sceneAlpha * fall * fall * 0.75f;
                back.fill(Math.round((x + cs * r) / u) * u, Math.round((y + sn * r * 0.8f) / u) * u, u * (fall > 0.6f ? 2 : 1), u,
                        ChopScene.alpha(a) | col);
            }
        }
    }

    static void eyeEffects(ChopScene.Canvas c, CrystalVeins.Fill layer, SeraphTimeline tl, long t, int w, int h) {
        float g = unitFor(h);
        float a = ChopScene.sceneAlpha;
        // Light leaking out of each new crack: a puff of purple specks off the glass.
        for (int i = 0; i < SeraphTimeline.E_CRACK.length; i++) {
            long since = t - SeraphTimeline.E_CRACK[i];
            if (since < 0 || since > 380 || t >= SeraphTimeline.E_BURST) continue;
            float k = since / 380f;
            Random r = new Random(tl.seed() * 19 + i);
            for (int j = 0; j < 14 + i * 6; j++) {
                double ang = r.nextFloat() * Math.PI * 2;
                float rr = (6f + 12f * r.nextFloat()) * ease(k);
                ChopScene.project(BX + (float) Math.cos(ang) * rr, FEET + 8f + (float) Math.sin(ang) * rr * 0.8f, BZ + 6f);
                layer.fill(sn(ChopScene.P[0]), sn(ChopScene.P[1]), g, g,
                        ChopScene.alpha((1f - k) * a) | (j % 3 == 0 ? 0xFFFFFF : 0xC060FF));
            }
        }
        // The burst: the glass in slivers, and a ring.
        long burst = t - SeraphTimeline.E_BURST;
        if (burst >= 0 && burst < 900) {
            shards(layer, tl, burst, 0xC060FF, g, h);
            float k = burst / 500f;
            if (k < 1f) {
                for (int i = 0; i < 56; i++) {
                    double ang = i / 56.0 * Math.PI * 2;
                    float rr = h * 0.22f * ease(k);
                    ChopScene.project(BX, FEET + 10f, BZ);
                    layer.fill(sn((ChopScene.P[0] + (float) Math.cos(ang) * rr)), sn((ChopScene.P[1] + (float) Math.sin(ang) * rr * 0.8f)),
                            g * 2, g, ChopScene.alpha((1f - k) * a) | (i % 2 == 0 ? 0xD42F2F : 0xFFFFFF));
                }
            }
        }
        // The heavy pulse as it stares (and again in the showcase): rings of dark red racing out from the pupil.
        long[] pulses = {SeraphTimeline.E_PULSE};
        for (long at : pulses) pulseRing(layer, tl, t, t - at, g, h);
        if (t >= SeraphTimeline.E_SHOW) pulseRing(layer, tl, t, (t - SeraphTimeline.E_SHOW) % 1600, g, h);
        // Pulled in: specks of everything it takes, spiralling into the pupil.
        if (t >= SeraphTimeline.E_PULL && t < SeraphTimeline.E_PULLED + 200) {
            float[] pu = pupil(tl, t);
            ChopScene.project(pu[0], pu[1], pu[2]);
            float px = ChopScene.P[0], py = ChopScene.P[1];
            Random r = new Random(tl.seed() * 53 + 1);
            float sec = (t - SeraphTimeline.E_PULL) / 1000f;
            for (int i = 0; i < 70; i++) {
                float life = (sec * (0.8f + r.nextFloat()) + r.nextFloat()) % 1f;
                double ang = r.nextFloat() * Math.PI * 2 + life * 4;
                float rr = h * 0.45f * (1f - life) * (0.4f + 0.6f * r.nextFloat());
                layer.fill(sn((px + (float) Math.cos(ang) * rr)), sn((py + (float) Math.sin(ang) * rr * 0.7f)), g, g,
                        ChopScene.alpha(a * life) | (i % 3 == 0 ? 0x1A0A24 : i % 3 == 1 ? 0x8C0000 : 0x8A2BE2));
            }
        }
    }

    private static void pulseRing(CrystalVeins.Fill layer, SeraphTimeline tl, long t, long since, float g, int h) {
        if (since < 0 || since >= 700) return;
        float k = since / 700f;
        float[] pu = pupil(tl, t);
        ChopScene.project(pu[0], pu[1], pu[2]);
        float px = ChopScene.P[0], py = ChopScene.P[1], reach = h * 0.55f * ease(k);
        for (int i = 0; i < 72; i++) {
            double an = i / 72.0 * Math.PI * 2;
            layer.fill(sn((px + (float) Math.cos(an) * reach)), sn((py + (float) Math.sin(an) * reach * 0.7f)),
                    g * 2, g, (Math.round(255 * (1f - k) * ChopScene.sceneAlpha) << 24) | (i % 2 == 0 ? 0x8C0000 : 0x1A0505));
        }
    }

    /** The core's banner and words: above and below it, as every showcase. */
    static void eyeWords(ChopScene.Canvas c, SeraphTimeline tl, long t, int w, int h) {
        if (t < tl.arrive() - 200) return;
        float[] cp = eyeCorePos(tl, t);
        ChopScene.project(cp[0], cp[1], cp[2]);
        float ts = Math.min(1.35f, h / 300f);
        float half = coreHalf(tl, t) * 1.1f * ChopScene.size;
        banner(c, tl, t, ChopScene.P[0], ChopScene.P[1] - half - 14f * ts, h);
        labels(c, tl, t, ChopScene.P[0], ChopScene.P[1] + half + 4f * ts, h);
    }

    // ================================================================== the Wings (the Byzantium Dye)

    /** He rises off the ground and hangs there, arms a little out, legs loose; he flares and trembles before he bursts. */
    static void wingPose(SeraphTimeline tl, long t, Pose p) {
        float rise = tl.rise(t);
        if (rise <= 0f && tl.grey(t) <= 0f) return;
        p.lift = 20f * rise + 0.8f * (float) Math.sin(t / 380.0) * rise;
        p.armX = new float[]{-0.1f * rise, -0.1f * rise};
        p.armZ = new float[]{0.05f + 0.22f * rise, -0.05f - 0.22f * rise};
        p.legX = new float[]{0.12f * rise * (float) Math.sin(t / 500.0), -0.12f * rise * (float) Math.sin(t / 500.0)};
        p.creepy = 0.6f * (1f - rise);
        float flare = tl.flare(t);
        p.headX = -0.3f * ease(flare / 0.6f);
        // White-hot in his own colour, not grey: the glow is Byzantium's light.
        p.glow = 0.7f * flare;
        SeraphScene.glowRgb = 0xFF8AE0;
        if (flare > 0.4f && !ChopScene.calm) {
            float k = (flare - 0.4f) / 0.6f;
            p.shakeX = 0.45f * k * (float) Math.sin(t * 1.9);
            p.shakeZ = 0.45f * k * (float) Math.cos(t * 2.7);
        }
    }

    static void wingCamera(SeraphTimeline tl, long t, int w, int h) {
        // Out a little and up with him, so all six wings fit; then onto the dye as it comes down.
        float k = ease((t - SeraphTimeline.W_RISE) / 1300f);
        float back = ease((t - SeraphTimeline.W_BURST - 200) / 900f);
        if (k > 0f) {
            ChopScene.size *= 1f - 0.2f * k * (1f - back);
            ChopScene.fy = 2f + 24f * k;
        }
        float show = ease((t - tl.arrive() + 900) / 900f);
        if (show > 0f) {
            float ts = Math.min(1.35f, h / 300f);
            float above = showBanner ? 24f * ts : 0f, below = 45f * ts;
            float[] rest = dyeRest();
            ChopScene.fx += (rest[0] - ChopScene.fx) * show;
            ChopScene.fy += (rest[1] - ChopScene.fy) * show;
            ChopScene.fz += (rest[2] - ChopScene.fz) * show;
            ChopScene.sx0 += (w / 2f - ChopScene.sx0) * show;
            ChopScene.sy0 += (h / 2f - (below - above) / 2f - ChopScene.sy0) * show;
        }
        // The flare trembles the whole shot; the burst kicks it.
        long b = t - SeraphTimeline.W_BURST;
        if (!ChopScene.calm && b >= 0 && b < 500) {
            float amp = h * 0.016f * (1f - b / 500f) * ChopScene.shakeK;
            ChopScene.sx0 += amp * (float) Math.sin(b * 0.15);
            ChopScene.sy0 += amp * (float) Math.cos(b * 0.19);
        }
    }

    static void wingLights(SeraphTimeline tl, long t) {
        float w = 0f;
        for (int p = 0; p < 3; p++) w += tl.wing(t, p) / 3f;
        if (w <= 0f || t >= SeraphTimeline.W_BURST) return;
        float x = SeraphTimeline.seraphX(SeraphTimeline.REVEAL);
        light(x, FEET + 34f + 20f * tl.rise(t), -4f, 70f, 0xE070D0, 0.35f * w + 0.4f * tl.flare(t));
    }

    /** Each pair's leading edge, three panels out from the root: its angle (degrees above the outward horizontal) per panel. */
    private static final float[][] WING_ANGLE = {{-30f, -46f, -60f}, {16f, 6f, -6f}, {58f, 44f, 30f}};
    /** Each panel's length along the leading edge, and the feathers' length off it at the root (they taper outwards). */
    private static final float[][] WING_LEN = {{7f, 6.5f, 6f}, {10f, 9.5f, 9f}, {9f, 9f, 8.5f}};
    private static final float[] WING_CHORD = {10f, 16f, 13f};

    /**
     * The six wings: each three jointed panels of feathers off a leading edge, from his back, unfolding from folded
     * down along it (each panel a little behind the one before) and breathing once open. Light, not flesh: full bright,
     * no outline, a Byzantium glow that rises as he flares.
     */
    static void wingModels(SeraphTimeline tl, long t, long pt) {
        if (!tl.seraphShown(t)) return;
        float rise = tl.rise(t);
        float x0 = SeraphTimeline.seraphX(SeraphTimeline.REVEAL), lift = 20f * rise + 0.8f * (float) Math.sin(t / 380.0) * rise;
        float flare = tl.flare(t);
        float[] rootY = {FEET + 28f, FEET + 33f, FEET + 37.5f};
        SCENE.object = ModelRaster.INKLESS + 20;
        world = false;
        int add = Math.round(255 * Math.min(1f, 0.06f + 0.55f * flare)) << 24 | 0xFF8AE0;
        for (int p = 0; p < 3; p++) {
            float k = tl.wing(t, p);
            if (k <= 0f) continue;
            for (int side = -1; side <= 1; side += 2) {
                float jx = x0 + side * (2.2f + 0.4f * p), jy = rootY[p] + lift, jz = -3.0f - 0.5f * p;
                float breathe = 4f * (float) Math.sin(t / 340.0 + p * 1.3) * ease(k);
                for (int seg = 0; seg < 3; seg++) {
                    // Each panel lags the one before it as the wing opens; folded, it hangs straight down his back.
                    float ks = Math.max(0f, Math.min(1.12f, (k - 0.12f * seg) / (1f - 0.12f * seg)));
                    float ang = -92f + (WING_ANGLE[p][seg] + 92f) * ks + breathe * (seg + 1) * 0.4f;
                    double ar = Math.toRadians(ang);
                    float dx = side * (float) Math.cos(ar), dy = (float) Math.sin(ar);
                    float open = Math.min(1f, ks);
                    float l = WING_LEN[p][seg] * (0.4f + 0.6f * open);
                    // The feathers hang from the leading edge on its lower side, square to it.
                    float fx = dy * side, fy = -Math.abs(dx);
                    if (fy > -0.2f) {
                        fx = -side * 0.3f;
                        fy = -0.95f;
                    }
                    float fl = (float) Math.sqrt(fx * fx + fy * fy);
                    fx /= fl;
                    fy /= fl;
                    float chord = WING_CHORD[p] * (1f - 0.24f * seg) * (0.3f + 0.7f * open);
                    float ex = dx * l, ey = dy * l, ez = -0.9f - 0.3f * seg;
                    int uw = Math.round(SeraphArt.WING_W / 3f), u0 = Math.round(seg * SeraphArt.WING_W / 3f);
                    if (side < 0) u0 = SeraphArt.WING_W - u0 - uw;
                    face(jx, jy, jz, ex, ey, ez, fx * chord, fy * chord, -1.2f, S_WING, u0, 0, uw, SeraphArt.WING_H, 0xFFFFFF, add, false);
                    jx += ex;
                    jy += ey;
                    jz += ez;
                }
            }
        }
    }

    /** The halo's ring: a band of light round the top of his head, hidden behind it where it passes behind. */
    static void haloRing(SeraphTimeline tl, long t) {
        float n = tl.halo(t);
        if (n <= 0f || t >= SeraphTimeline.W_BURST) return;
        float x0 = SeraphTimeline.seraphX(SeraphTimeline.REVEAL);
        float lift = 20f * tl.rise(t) + 0.8f * (float) Math.sin(t / 380.0) * tl.rise(t);
        float cy = FEET + 54f + lift;
        float on = Math.min(1f, n / 3f) * ChopScene.sceneAlpha;
        int rgb = SeraphScene.mix(0xF4B0E8, 0xFFFFFF, tl.flare(t));
        for (int i = 0; i < 40; i++) {
            double a = i / 40.0 * Math.PI * 2;
            float x = x0 + (float) Math.cos(a) * 8f, z = (float) Math.sin(a) * 5f;
            seeWorld(x - 0.6f, cy + 0.6f, z, 1.2f, 0f, 0f, 0f, -1.2f, 0f, S_WHITE, 0, 0, 4, 4, rgb, on, 0x60FFFFFF);
        }
    }

    /** The halo: the enchanting table's glyphs on a ring over his head, turning, lit; behind his head where they pass it. */
    static void halo(SeraphTimeline tl, long t) {
        float n = tl.halo(t);
        if (n <= 0f || t >= SeraphTimeline.W_BURST || !has(S_GLYPHS)) return;
        float x0 = SeraphTimeline.seraphX(SeraphTimeline.REVEAL);
        float lift = 20f * tl.rise(t) + 0.8f * (float) Math.sin(t / 380.0) * tl.rise(t);
        float cy = FEET + 58f + lift;
        double turn = (t - SeraphTimeline.W_HALO) / 900.0;
        float flare = tl.flare(t);
        // Square to the camera: its own sideways and up.
        float rxw = ChopScene.cy, rzw = ChopScene.sy;
        for (int i = 0; i < 8; i++) {
            float on = Math.max(0f, Math.min(1f, n - i));
            if (on <= 0f) continue;
            double a = turn + i * Math.PI / 4;
            float gx = x0 + (float) Math.cos(a) * 12f, gz = (float) Math.sin(a) * 7f, gy = cy + 1.2f * (float) Math.sin(a * 2 + t / 300.0);
            float s = 3.2f * (0.6f + 0.4f * on);
            int rgb = SeraphScene.mix(0xE070D0, 0xFFC0F0, flare);
            seeWorld(gx - rxw * s, gy + s, gz - rzw * s, rxw * 2 * s, 0f, rzw * 2 * s, 0f, -2 * s, 0f, S_GLYPHS, i * 8, 0, 8, 8,
                    rgb, on * ChopScene.sceneAlpha, 0x30FF8AE0);
        }
    }

    /** Behind the models: the light round him as the wings open - rays of Byzantium from his back. */
    static void wingBehind(CrystalVeins.Fill back, SeraphTimeline tl, long t, int h) {
        float w = 0f;
        for (int p = 0; p < 3; p++) w += tl.wing(t, p) / 3f;
        if (w <= 0f || t >= SeraphTimeline.W_BURST) return;
        float x0 = SeraphTimeline.seraphX(SeraphTimeline.REVEAL);
        ChopScene.project(x0, FEET + 34f + 20f * tl.rise(t), -6f);
        float x = ChopScene.P[0], y = ChopScene.P[1];
        float u = unitFor(h);
        float flare = tl.flare(t);
        int n = 16;
        float turn = t / 3600f, len = h * (0.35f + 0.25f * flare);
        for (int i = 0; i < n; i++) {
            float ang = turn + i * (float) Math.PI * 2f / n;
            float cs = (float) Math.cos(ang), sn = (float) Math.sin(ang);
            for (float r = h * 0.06f; r < len; r += u * 1.5f) {
                float fall = 1f - r / len;
                int col = i % 2 == 0 ? SeraphTimeline.BYZANTIUM : 0xB65AA6;
                float a = w * ChopScene.sceneAlpha * fall * fall * (0.55f + 0.45f * flare);
                back.fill(Math.round((x + cs * r) / u) * u, Math.round((y + sn * r) / u) * u, u * (fall > 0.6f ? 2 : 1), u, ChopScene.alpha(a) | col);
            }
        }
    }

    static void wingEffects(ChopScene.Canvas c, CrystalVeins.Fill layer, SeraphTimeline tl, long t, int w, int h) {
        float g = unitFor(h);
        float a = ChopScene.sceneAlpha;
        float x0 = SeraphTimeline.seraphX(SeraphTimeline.REVEAL);
        // Each pair opening: a puff of light off the wings.
        for (int p = 0; p < 3; p++) {
            long since = t - SeraphTimeline.W_PAIR[p];
            if (since < 0 || since > 450) continue;
            float k = since / 450f;
            Random r = new Random(tl.seed() * 31 + p);
            ChopScene.project(x0, FEET + 30f + 4f * p + 20f * tl.rise(t), -4f);
            float ox = ChopScene.P[0], oy = ChopScene.P[1];
            for (int i = 0; i < 26; i++) {
                double ang = r.nextFloat() * Math.PI * 2;
                float rr = h * (0.05f + 0.18f * r.nextFloat()) * ease(k);
                layer.fill(sn((ox + (float) Math.cos(ang) * rr)), sn((oy + (float) Math.sin(ang) * rr * 0.7f)), g, g,
                        ChopScene.alpha((1f - k) * a) | (i % 3 == 0 ? 0xFFFFFF : i % 3 == 1 ? 0xE4A6DA : 0xB65AA6));
            }
        }
        // The burst: he goes off in paint - blots thrown out every way, arcing and falling.
        long b = t - SeraphTimeline.W_BURST;
        if (b >= 0 && b < 1600) {
            float k = b / 1600f;
            Random r = new Random(tl.seed() * 47 + 3);
            ChopScene.project(x0, FEET + 34f + 20f, -2f);
            float ox = ChopScene.P[0], oy = ChopScene.P[1];
            for (int i = 0; i < 140; i++) {
                double ang = r.nextFloat() * Math.PI * 2;
                float sp = h * (0.15f + 0.55f * r.nextFloat());
                float x = ox + (float) Math.cos(ang) * sp * k, y = oy + (float) Math.sin(ang) * sp * k * 0.8f + h * 0.9f * k * k;
                float s = g * (1 + (i % 4 == 0 ? 1 : 0) + (i % 9 == 0 ? 1 : 0));
                int col = i % 5 == 0 ? 0xB65AA6 : i % 5 == 1 ? 0x4A1A42 : SeraphTimeline.BYZANTIUM;
                layer.fill(sn(x), sn(y), s, s, ChopScene.alpha((1f - ease((k - 0.6f) / 0.4f)) * a) | col);
            }
            // A ring of light where he was.
            float rk = b / 450f;
            if (rk < 1f) {
                for (int i = 0; i < 64; i++) {
                    double an = i / 64.0 * Math.PI * 2;
                    float rr = h * 0.35f * ease(rk);
                    layer.fill(sn((ox + (float) Math.cos(an) * rr)), sn((oy + (float) Math.sin(an) * rr * 0.8f)), g * 2, g,
                            ChopScene.alpha((1f - rk) * a) | (i % 2 == 0 ? 0xFFFFFF : 0xE4A6DA));
                }
            }
        }
        dyeArrival(layer, tl, t, w, h, g);
        // The paint rain: drops coming down over the whole screen while the world takes the colour.
        if (b >= 100 && b < 2600) {
            float sec = (b - 100) / 1000f;
            float on = Math.min(1f, sec * 3f) * (1f - ease((b - 1800) / 800f));
            Random r = new Random(tl.seed() * 59 + 7);
            for (int i = 0; i < 120; i++) {
                float x = r.nextFloat() * w, speed = 0.5f + 0.5f * r.nextFloat(), ph = r.nextFloat();
                float life = (sec * speed + ph) % 1f;
                float y = -g + life * (h + 2 * g);
                int col = i % 4 == 0 ? 0xE4A6DA : i % 4 == 1 ? 0xB65AA6 : SeraphTimeline.BYZANTIUM;
                layer.fill(sn(x), sn(y), g, g * 2, (Math.round(255 * on * a) << 24) | col);
            }
        }
    }

    /** Where the dye stands once it has come down: above the glyph, in the middle. */
    static float[] dyeRest() {
        return new float[]{BX, FEET + 34f, BZ};
    }

    /** Where the orb forms: high in the beam. */
    static float[] orbPoint() {
        return new float[]{BX, FEET + 66f, BZ};
    }

    /** The dye: in its orb as it bursts out, then coming down the beam; null before. */
    static float[] dyePoint(SeraphTimeline tl, long t) {
        if (t < SeraphTimeline.W_FORM) return null;
        float k = tl.dyeDrop(t);
        float[] rest = dyeRest(), top = orbPoint();
        return new float[]{rest[0], top[1] + (rest[1] - top[1]) * k, rest[2]};
    }

    /**
     * The dye's coming, in front of the models: the paint streaming back in on spirals from all round to the orb's spot,
     * the orb of it - a disc of pixel paint that swells and beats, shedding a ring each beat - its burst as the dye spins
     * out of it, and rings of light it leaves as it comes down the beam.
     */
    static void dyeArrival(CrystalVeins.Fill layer, SeraphTimeline tl, long t, int w, int h, float g) {
        float a = ChopScene.sceneAlpha;
        float[] op = orbPoint();
        ChopScene.project(op[0], op[1], op[2]);
        float ox = ChopScene.P[0], oy = ChopScene.P[1];
        int[] cols = {0x702963, 0xB65AA6, 0xE4A6DA, 0x4A1A42};
        float gather = tl.gather(t);
        if (gather > 0f && t < SeraphTimeline.W_FORM) {
            Random r = new Random(tl.seed() * 67 + 1);
            for (int i = 0; i < 150; i++) {
                double ang0 = r.nextFloat() * Math.PI * 2;
                float dist0 = (float) Math.hypot(w, h) * (0.25f + 0.4f * r.nextFloat());
                float delay = r.nextFloat() * 0.45f;
                float k = Math.max(0f, Math.min(1f, (gather - delay) / (1f - delay)));
                if (k <= 0f) continue;
                float kk = k * k;
                double ang = ang0 + kk * 4.2;
                float rr = dist0 * (1f - kk);
                float x = ox + (float) Math.cos(ang) * rr, y = oy + (float) Math.sin(ang) * rr * 0.75f;
                float s = g * (1 + (i % 5 == 0 ? 1 : 0));
                layer.fill(sn(x), sn(y), s, s, ChopScene.alpha(a * Math.min(1f, k * 3f)) | cols[i % cols.length]);
                // A short trail behind each.
                double ta = ang - 0.25;
                float tr = rr * 1.06f + g;
                layer.fill(sn((ox + (float) Math.cos(ta) * tr)), sn((oy + (float) Math.sin(ta) * tr * 0.75f)), g, g,
                        ChopScene.alpha(a * 0.5f * Math.min(1f, k * 3f)) | cols[(i + 1) % cols.length]);
            }
        }
        float orb = tl.orb(t);
        if (orb > 0f) {
            float rad = h * 0.08f * orb;
            int n = Math.max(2, Math.round(rad / g));
            for (int dy = -n; dy <= n; dy++) {
                for (int dx = -n; dx <= n; dx++) {
                    float d = (float) Math.sqrt(dx * dx + dy * dy) / n;
                    if (d > 1f) continue;
                    int col = d < 0.35f ? 0xFFE6FA : d < 0.6f ? 0xE4A6DA : d < 0.85f ? 0xB65AA6 : 0x702963;
                    layer.fill(sn(ox) + dx * g, sn(oy) + dy * g, g, g, ChopScene.alpha(a * 0.95f) | col);
                }
            }
            for (long beat : SeraphTimeline.W_BEATS) ring(layer, ox, oy, t - beat, h * 0.28f, 520, g, a, 0xB65AA6, 0xFFE6FA);
        }
        // The burst out of the orb: a ring and specks flung off.
        long form = t - SeraphTimeline.W_FORM;
        if (form >= 0 && form < 700) {
            ring(layer, ox, oy, form, h * 0.45f, 600, g, a, 0xFFFFFF, 0xE4A6DA);
            Random r = new Random(tl.seed() * 73 + 5);
            float k = form / 700f;
            for (int i = 0; i < 46; i++) {
                double ang = r.nextFloat() * Math.PI * 2;
                float rr = h * (0.05f + 0.25f * r.nextFloat()) * ease(k);
                layer.fill(sn((ox + (float) Math.cos(ang) * rr)), sn((oy + (float) Math.sin(ang) * rr + h * 0.2f * k * k)), g, g,
                        ChopScene.alpha((1f - k) * a) | cols[i % cols.length]);
            }
        }
        // Coming down: a ring of light left behind every so often, drifting and fading.
        if (t >= SeraphTimeline.W_DROP && t < tl.arrive() + 600) {
            for (long at = SeraphTimeline.W_DROP; at < tl.arrive(); at += 280) {
                long since = t - at;
                if (since < 0 || since > 700) continue;
                float k = (at - SeraphTimeline.W_DROP) / (float) (tl.arrive() - SeraphTimeline.W_DROP);
                float[] p = dyePoint(tl, at);
                ChopScene.project(p[0], p[1], p[2]);
                ring(layer, ChopScene.P[0], ChopScene.P[1], since, h * (0.12f + 0.05f * k), 700, g, a * 0.8f, 0xB65AA6, 0xE4A6DA);
            }
        }
    }

    /** A ring of touching squares racing out from (x, y), {@code since} ms into its {@code life}. */
    static void ring(CrystalVeins.Fill layer, float x, float y, long since, float reach, long life, float g, float a, int c1, int c2) {
        if (since < 0 || since >= life) return;
        float k = since / (float) life;
        float rr = reach * ease(k);
        int n = Math.max(24, Math.round(rr * 6.3f / (g * 1.6f)));
        for (int i = 0; i < n; i++) {
            double an = i / (double) n * Math.PI * 2;
            layer.fill(sn((x + (float) Math.cos(an) * rr)), sn((y + (float) Math.sin(an) * rr * 0.75f)), g, g,
                    ChopScene.alpha((1f - k) * a) | (i % 2 == 0 ? c1 : c2));
        }
    }
}
