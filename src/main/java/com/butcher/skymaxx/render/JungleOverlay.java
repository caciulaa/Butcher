package com.butcher.skymaxx.render;

import com.butcher.skymaxx.render.art.LeafArt;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.renderer.RenderPipelines;
import net.minecraft.resources.Identifier;

import java.util.Random;

/**
 * The undergrowth: one bunch of leaves crowding in from the edge of the screen, and the same bunch
 * mirrored onto the other edge.
 *
 * <p>Both sides are the same leaves. Two independently random bunches read as clutter; the same
 * arrangement flipped reads as a frame around the totem, which is what it is for. The two sides run
 * half a cycle apart in the sway so the mirroring is in the composition and not in the motion - a
 * perfectly symmetric rustle looks like a wipe rather than like wind.
 *
 * <p>Nothing across the bottom. The camera cranes up and down the totem, so anything anchored to the
 * bottom edge slid past the masks as it moved and read as a sticker on the lens.
 *
 * <h2>The sway</h2>
 *
 * <p>Each leaf carries an <em>accumulated phase</em> rather than being evaluated as
 * {@code sin(t * hz * agitation)}. That is not a detail. Scaling the time inside a sine means that
 * the moment the agitation changes, the value of the sine jumps - the leaf teleports to a different
 * point in its swing - and since the agitation was being read from a value that climbed continuously
 * through every turn, that was happening on every single frame. It looked like the leaves were
 * shaking at random, and they were. Integrating the phase forward at whatever rate the agitation
 * currently asks for cannot jump, however sharply the rate changes.
 *
 * <p>The agitation itself is now a <b>step per mask</b> rather than a continuous climb, eased over
 * about half a second when it changes, plus a lift through the fight at each corner. So the frame is
 * visibly more restless at every mask reached, and calmest at the bottom of the totem.
 *
 * <h2>The shadows</h2>
 *
 * <p>Every leaf is drawn twice, once offset and near-black. The offset is in screen space, the same
 * direction on both sides, so the light is in one place and the right-hand leaves are not lit from
 * the right just because they are flipped.
 *
 * <h2>The jackpot</h2>
 *
 * <p>An Aquamarine Dye hits the room hard, and the leaves take it (asked for 2026-09-14, "to sell the
 * impact"). Every leaf carries a spring on each side of the screen - how far it is bent and how far
 * it has been blown back toward its own edge - and the dye's biggest moments kick those springs: the
 * landing and the shockwaves on its heels, the key change, the last chord, and each firework on its
 * own side. A kick reaches the leaves near the middle of the screen height first and the corners a
 * moment later, so it arrives as a wave from the totem rather than as the frame twitching. Tips above
 * the middle are flung up and tips below flung down, away from the crown. The bell sets them all
 * shivering while it rings, the sway runs at its most restless throughout, and the leaves catch the
 * dye's light on every hit.
 *
 * <p>The springs sit on top of the sway rather than replacing it, and outside a jackpot they are at
 * rest, so nothing about any other ending moves.
 *
 * <h2>Why the right-hand side is not a negative scale</h2>
 *
 * <p>It was, and nothing rendered there at all. Putting {@code scale(-1, 1)} on the matrix stack
 * gives the transform a negative determinant, which reverses the winding of every quad the GUI layer
 * builds out of a blit - and a reversed quad is culled, so the entire right-hand bunch was being
 * thrown away before it reached the screen. The mirror is baked into a second set of textures
 * instead, and the transform here stays a rotation and a positive scale: a mirrored leaf is the
 * flipped artwork, drawn from the pivot leftward, rotated the other way. Same picture, geometry the
 * renderer will actually accept.
 */
public class JungleOverlay {

    /** How far in from its own edge a leaf tip may reach, as a fraction of the screen width. */
    private static final float MAX_INTRUSION = 0.23F;
    private static final float MIN_INTRUSION = 0.06F;

    /** Leaves in the bunch. Drawn twice - once each side - so the frame carries twice this many. */
    private static final int BUNCH = 11;

    /**
     * How much of a leaf's length always stays behind its own edge of the screen, so the stem is seen
     * growing out of the edge rather than starting somewhere inside the picture. More than the
     * shadow's offset, so the shadow's stem is behind the edge too.
     */
    private static final float STEM_TUCK = 0.06F;

    /** The steepest a leaf may lean, either way, in radians: well short of lying along the edge. */
    private static final float MAX_ANGLE = 1.2F;

    /** Shadow offset as a fraction of the leaf's own on-screen length, and how dark it is. */
    private static final float SHADOW_OFFSET = 0.045F;
    private static final float SHADOW_ALPHA = 0.62F;

    /** How much dimmer the mirrored side is, since it faces away from the key light. */
    private static final float MIRRORED_SHADE = 0.88F;

    /** How much faster and how much wider a leaf swings at full agitation. */
    private static final float SWAY_SPEEDUP = 1.10F;
    private static final float SWAY_GAIN = 1.60F;

    /** How quickly a change in agitation is taken up. About half a second. */
    private static final float AGITATION_RATE = 2.2F;

    /**
     * How much faster still every leaf swings while the fourth mask is turning (asked for 2026-09-17,
     * "make the leaves move a little quicker on the 4th reel spin"). The speed only: how far they
     * swing is the agitation's.
     */
    private static final float FINAL_SPEEDUP = 0.5F;

    /**
     * Flat levels a leaf is allowed to be tinted to.
     *
     * <p>Quantised for the same reason the leaf artwork itself is: a continuous random brightness per
     * leaf puts every intermediate tone back on the screen and undoes the banding inside the
     * texture. Three depths reads as three planes of undergrowth, which is what is wanted anyway.
     */
    private static final float[] DEPTHS = {0.48F, 0.72F, 1.0F};

    // ------------------------------------------------------------------ the jackpot

    /** How long the jackpot's sound takes to reach the speakers after it is started: see the synth's buffer. */
    private static final float SOUND_LATE = 0.15F;

    /**
     * The hits the leaves take, in seconds after the dye lands: when, how hard, and which side (-1 left,
     * 1 right, 0 both). The first three are the shockwaves {@code TotemHud} draws off the crown; the rest
     * are the max win's own hits ({@code audio/Jackpot}) - the fanfare's chord, the key change, the
     * fireworks either side and the last chord - put back by the buffer so the leaves move with the
     * sound, plus the slower shockwave the totem sends out every bar.
     */
    private static final float[][] GUSTS = {
            {0.00F, 1.00F, 0}, {0.15F, 0.50F, 0}, {0.30F, 0.35F, 0},
            {0.86F + SOUND_LATE, 0.40F, 0},
            {1.30F, 0.24F, 0}, {2.40F, 0.24F, 0},
            {3.00F + SOUND_LATE, 0.85F, 0},
            {3.59F + SOUND_LATE, 0.50F, -1}, {4.04F + SOUND_LATE, 0.50F, 1},
            {4.49F + SOUND_LATE, 0.50F, -1}, {4.89F + SOUND_LATE, 0.50F, 1},
            {5.34F + SOUND_LATE, 0.50F, -1}, {5.69F + SOUND_LATE, 0.50F, 1},
            {6.20F + SOUND_LATE, 0.75F, 0}
    };

    /**
     * The hit a Tiki Mask or a Troubled Bubble landing on the crown gives the leaves: one, on the
     * landing, and nothing after.
     *
     * <p>A third of the dye's first hit. It was two thirds until 2026-09-17, which threw the fronds
     * about as hard as a max win does and made the reveal that follows look like the tail of something
     * bigger that had already happened.
     */
    private static final float[][] IMPACT_GUSTS = {
            {0.00F, 0.30F, 0}
    };

    /** How long the bell rings, which is how long the leaves shiver with it. */
    private static final float BELL_SECONDS = 2.8F;

    /** Springs: stiffness and damping for the bend (radians) and for being blown back (leaf lengths). */
    private static final float BEND_K = 70.0F;
    private static final float BEND_C = 4.2F;
    private static final float PUSH_K = 55.0F;
    private static final float PUSH_C = 5.5F;

    /** How hard a full-strength hit throws the springs. */
    private static final float BEND_KICK = 2.7F;
    private static final float PUSH_KICK = 1.8F;

    private static final class Leaf {
        int variant;
        /** Height of the stem on screen, as a fraction. */
        float anchor;
        /** Leaf length as a fraction of screen height. */
        float length;
        /** Where the tip comes to rest, as a fraction of the screen width. */
        float intrusion;
        /** Resting angle in radians, measured from pointing straight across the screen. */
        float tilt;
        float swayAmplitude;
        float swayHz;
        /** Integrated, never evaluated from the clock. See the class note. */
        float phase;
        /** Fraction of the takeover that has to be underway before this leaf starts to move. */
        float delay;
        float brightness;
        float alpha;

        /** How this leaf takes a hit, against the others: 0.8 to 1.2. */
        float response;
        /** Per side, left then right: the bend and how fast it is changing. */
        final float[] bend = new float[2];
        final float[] bendVelocity = new float[2];
        /** Per side: blown back toward the edge, in leaf lengths, and how fast. */
        final float[] push = new float[2];
        final float[] pushVelocity = new float[2];
        /** Per side: the dye's light on it, 0 to 1, flaring on a hit and dying away. */
        final float[] flare = new float[2];
        /** The shiver, integrated like the sway. */
        float shiverPhase;
    }

    private final Leaf[] leaves = new Leaf[BUNCH];
    private final Random rng = new Random();

    /** Smoothed agitation, so a step between masks is taken up rather than snapped to. */
    private float agitation;
    private boolean laidOut;

    /** Seconds since a dye landed, or below zero when none is playing. Set every frame. */
    private float jackpotTime = -1.0F;
    /** The same, last frame, so a hit is taken once as the clock passes it. */
    private float lastJackpotTime = -1.0F;
    /** The dye's colour, for the light the leaves catch. */
    private int jackpotLight = 0xFF6FF2E0;
    /** How hard the leaves are shivering, per side. */
    private final float[] shiver = new float[2];

    /** Seconds since a Tiki Mask or a Troubled Bubble landed on a crown, or below zero. Set every frame. */
    private float impactTime = -1.0F;
    private float lastImpactTime = -1.0F;
    private int impactLight = 0xFFFFE39A;
    /** The colour of the light the leaves last caught, the dye's or the crown's. */
    private int flareLight = 0xFF6FF2E0;

    /** Smoothed extra speed for the fourth mask's turn, so it is taken up rather than snapped to. */
    private float hurry;

    public JungleOverlay() {
        for (int i = 0; i < leaves.length; i++) {
            leaves[i] = new Leaf();
        }
    }

    /** New foliage for every animation, so no two reveals are framed identically. */
    private void layout() {
        for (int i = 0; i < leaves.length; i++) {
            Leaf leaf = leaves[i];
            leaf.variant = rng.nextInt(LeafArt.VARIANTS);
            // One leaf per band down the side, jittered, so they never bunch up or leave a hole.
            // The bands run a little past both ends of the screen, so the corners are covered too.
            leaf.anchor = -0.06F + (i + 0.5F) / BUNCH * 1.12F + (rng.nextFloat() - 0.5F) * 0.08F;
            leaf.length = 0.28F + rng.nextFloat() * 0.30F;
            leaf.intrusion = MIN_INTRUSION + rng.nextFloat() * (MAX_INTRUSION - MIN_INTRUSION);
            // Leaves near the top hang down and leaves near the bottom reach up.
            leaf.tilt = (0.5F - leaf.anchor) * -1.25F + (rng.nextFloat() - 0.5F) * 0.35F;
            leaf.swayAmplitude = 0.035F + rng.nextFloat() * 0.055F;
            leaf.swayHz = 0.22F + rng.nextFloat() * 0.30F;
            leaf.phase = rng.nextFloat() * 6.2832F;
            leaf.delay = rng.nextFloat() * 0.45F;
            leaf.brightness = DEPTHS[rng.nextInt(DEPTHS.length)];
            leaf.alpha = 0.86F + rng.nextFloat() * 0.14F;
            leaf.response = 0.8F + rng.nextFloat() * 0.4F;
            leaf.shiverPhase = rng.nextFloat() * 6.2832F;
            for (int side = 0; side < 2; side++) {
                leaf.bend[side] = 0.0F;
                leaf.bendVelocity[side] = 0.0F;
                leaf.push[side] = 0.0F;
                leaf.pushVelocity[side] = 0.0F;
                leaf.flare[side] = 0.0F;
            }
        }
        shiver[0] = 0.0F;
        shiver[1] = 0.0F;
        laidOut = true;
    }

    /**
     * Where the dye's max win is, for the leaves to take its hits. Called every frame before
     * {@link #update}.
     *
     * @param time  seconds since a dye landed on the crown, or below zero when none has
     * @param light the dye's colour
     */
    public void jackpot(float time, int light) {
        jackpotTime = time;
        if (light != 0) {
            jackpotLight = light;
        }
    }

    /**
     * Where a Tiki Mask or a Troubled Bubble landing on the crown is, for the leaves to take its hit.
     * Called every frame before {@link #update}.
     *
     * @param time  seconds since it landed, or below zero when nothing has
     * @param light its colour
     */
    public void impact(float time, int light) {
        impactTime = time;
        if (light != 0) {
            impactLight = light;
        }
    }

    /** One hit, arriving at every leaf on the sides it reaches, a moment later the further out it is. */
    private void gusts(float now, float before) {
        gusts(GUSTS, now, before);
    }

    private void gusts(float[][] table, float now, float before) {
        for (float[] gust : table) {
            for (Leaf leaf : leaves) {
                // From the middle of the screen height outward, like the shockwave it is.
                float arrive = gust[0] + 0.03F + Math.abs(leaf.anchor - 0.5F) * 0.22F;
                // A clock that jumped - the HUD hidden for a while - takes nothing it missed long ago.
                if (arrive > before && arrive <= now && now - arrive < 0.5F) {
                    kick(leaf, gust[1], (int) gust[2]);
                }
            }
        }
    }

    private void kick(Leaf leaf, float strength, int sides) {
        // Flung away from the crown: tips above the middle up, tips below it down.
        float away = leaf.anchor < 0.5F ? -1.0F : 1.0F;
        float reach = 0.55F + 0.9F * Math.abs(leaf.anchor - 0.5F);
        for (int side = 0; side < 2; side++) {
            if ((sides < 0 && side != 0) || (sides > 0 && side != 1)) {
                continue;
            }
            leaf.bendVelocity[side] += away * strength * BEND_KICK * reach * leaf.response;
            leaf.pushVelocity[side] += strength * PUSH_KICK * leaf.response;
            leaf.flare[side] = Math.min(1.0F, leaf.flare[side] + strength * 0.85F);
            shiver[side] = Math.max(shiver[side], strength * 0.07F);
        }
    }

    /** The springs, the light and the shiver, stepped finely enough to stay steady at any frame rate. */
    private void settle(float dt) {
        int steps = Math.max(1, (int) Math.ceil(dt / (1.0F / 120.0F)));
        float h = dt / steps;
        for (int s = 0; s < steps; s++) {
            for (Leaf leaf : leaves) {
                for (int side = 0; side < 2; side++) {
                    leaf.bendVelocity[side] += (-BEND_K * leaf.bend[side]
                            - BEND_C * leaf.bendVelocity[side]) * h;
                    leaf.bend[side] = Math.max(-0.7F, Math.min(0.7F,
                            leaf.bend[side] + leaf.bendVelocity[side] * h));
                    leaf.pushVelocity[side] += (-PUSH_K * leaf.push[side]
                            - PUSH_C * leaf.pushVelocity[side]) * h;
                    leaf.push[side] = Math.max(-0.12F, Math.min(0.45F,
                            leaf.push[side] + leaf.pushVelocity[side] * h));
                }
            }
        }
        float flareFade = (float) Math.exp(-3.2F * dt);
        float bell = jackpotTime >= 0.0F && jackpotTime < BELL_SECONDS
                ? 0.035F * (1.0F - jackpotTime / BELL_SECONDS) : 0.0F;
        float shiverFade = (float) Math.exp(-2.8F * dt);
        for (int side = 0; side < 2; side++) {
            shiver[side] = Math.max(bell, shiver[side] * shiverFade);
        }
        for (Leaf leaf : leaves) {
            leaf.flare[0] *= flareFade;
            leaf.flare[1] *= flareFade;
            leaf.shiverPhase += 6.2832F * 13.0F * leaf.response * dt;
            if (leaf.shiverPhase > 6.2832F) {
                leaf.shiverPhase -= 6.2832F;
            }
        }
    }

    /**
     * @param takeover the shared 0-1 fade every screen effect rides
     * @param wanted   how restless the foliage should be: a step per mask reached, plus the build
     */
    public void update(float dt, float takeover, float wanted) {
        update(dt, takeover, wanted, 0.0F);
    }

    /**
     * @param quicken 1 while the fourth mask is turning and 0 otherwise: how much of
     *                {@link #FINAL_SPEEDUP} the sway runs at
     */
    public void update(float dt, float takeover, float wanted, float quicken) {
        if (takeover <= 0.001F) {
            laidOut = false;
            agitation = 0.0F;
            hurry = 0.0F;
            lastJackpotTime = jackpotTime;
            lastImpactTime = impactTime;
            return;
        }
        if (!laidOut) {
            layout();
            agitation = 0.0F;
            hurry = 0.0F;
        }
        if (jackpotTime >= 0.0F) {
            // The whole of the max win, the leaves at their most restless.
            wanted = Math.max(wanted, 1.35F);
            flareLight = jackpotLight;
            // A clock that went backwards is a new dye, and nothing of it has been taken yet.
            gusts(jackpotTime, lastJackpotTime < 0.0F || lastJackpotTime > jackpotTime
                    ? -1.0F : lastJackpotTime);
        } else if (impactTime >= 0.0F) {
            flareLight = impactLight;
            gusts(IMPACT_GUSTS, impactTime, lastImpactTime < 0.0F || lastImpactTime > impactTime
                    ? -1.0F : lastImpactTime);
        }
        lastJackpotTime = jackpotTime;
        lastImpactTime = impactTime;
        settle(dt);
        agitation += (wanted - agitation) * Math.min(1.0F, dt * AGITATION_RATE);
        hurry += (Math.max(0.0F, Math.min(1.0F, quicken)) - hurry) * Math.min(1.0F, dt * AGITATION_RATE);

        // The phase is carried forward, never recomputed from the clock, so changing the rate speeds
        // the swing up from wherever it currently is instead of jumping it somewhere else.
        float rate = 6.2832F * (1.0F + agitation * SWAY_SPEEDUP) * (1.0F + hurry * FINAL_SPEEDUP) * dt;
        for (Leaf leaf : leaves) {
            leaf.phase += leaf.swayHz * rate;
            if (leaf.phase > 6.2832F) {
                leaf.phase -= 6.2832F;
            }
        }
    }

    public void render(GuiGraphicsExtractor ctx, int w, int h, float takeover) {
        render(ctx, w, h, takeover, 1.0F);
    }

    /**
     * @param reach how far in the leaves may come, against how far they normally would
     *
     * <p>Pulled back to well under half while two totems share the screen. The bunch is one frame
     * around the whole picture rather than one around each half - two of them would put a hedge down
     * the middle - and at its usual reach the outer leaves hang over the totems standing where there
     * used to be empty darkness. The frame is supposed to be the edge of the picture, not in it.
     */
    public void render(GuiGraphicsExtractor ctx, int w, int h, float takeover, float reach) {
        if (takeover <= 0.01F || !laidOut || !TikiAssets.ready()) {
            return;
        }
        for (Leaf leaf : leaves) {
            // Staggered arrival: each leaf only starts once the takeover has passed its delay.
            float entry = RenderUtil.clamp01(
                    (takeover - leaf.delay) / Math.max(0.05F, 1.0F - leaf.delay));
            if (entry <= 0.002F) {
                continue;
            }
            entry = RenderUtil.easeOutCubic(entry);
            draw(ctx, leaf, w, h, takeover, entry, false, reach);
            draw(ctx, leaf, w, h, takeover, entry, true, reach);
        }
    }

    /**
     * One leaf, on one side.
     *
     * <p>The mirrored copy is the same leaf flipped, half a cycle out of phase, and a shade darker
     * because it is the side facing away from the key light.
     */
    private void draw(GuiGraphicsExtractor ctx, Leaf leaf, int w, int h, float takeover,
                      float entry, boolean mirrored, float reach) {
        Identifier texture = mirrored
                ? TikiAssets.leafMirrored(leaf.variant)
                : TikiAssets.leaf(leaf.variant);
        int tw = TikiAssets.widthOf(texture);
        int th = TikiAssets.heightOf(texture);

        // Resting stem position: far enough out that the tip lands on the intrusion line. A leaf too
        // short to reach that line from behind the edge is drawn longer rather than moved in: moved
        // in, its stem stood inside the screen and the whole leaf hung in mid air with nothing
        // holding it, which on a wide window happened to one leaf in a handful of reveals.
        float reachPx = leaf.intrusion * reach * w;
        float length = Math.max(leaf.length * h, reachPx / (1.0F - STEM_TUCK));
        float scale = length / tw;
        float rest = reachPx - length;
        float out = -length - 8.0F;
        int side = mirrored ? 1 : 0;
        // Blown back toward its own edge by a hit, and springing in again - but never so far in that
        // the stem comes off the edge it grows from.
        float x = Math.min(RenderUtil.lerp(out, rest, entry) - leaf.push[side] * length * entry,
                -STEM_TUCK * length);

        float phase = leaf.phase + (mirrored ? 3.1416F : 0.0F);
        float sway = leaf.swayAmplitude * (1.0F + agitation * SWAY_GAIN) * (float) Math.sin(phase);
        float tremble = shiver[side] * leaf.response * (float) Math.sin(leaf.shiverPhase + side * 1.7F);
        // Never swung round to lie along the edge, where the stem would run up the side of the
        // screen and leave the blade hanging off nothing.
        float angle = Math.max(-MAX_ANGLE, Math.min(MAX_ANGLE,
                leaf.tilt + sway + leaf.bend[side] + tremble));

        float pivotX = mirrored ? w - x : x;
        float pivotY = leaf.anchor * h;

        float bright = leaf.brightness * (mirrored ? MIRRORED_SHADE : 1.0F);
        int colour = RenderUtil.shade(0xFFFFFFFF, bright);
        if (jackpotTime >= 0.0F || leaf.flare[side] > 0.01F) {
            // The dye's light on the leaves: a glow that breathes with the room's while it plays, and
            // a flare on every hit.
            float breathe = jackpotTime >= 0.0F
                    ? RenderUtil.clamp01(jackpotTime / 0.5F) * (0.72F + 0.28F * (float) Math.sin(jackpotTime * 3.2F))
                    : 0.0F;
            float lit = Math.min(0.75F, 0.16F * breathe + 0.65F * leaf.flare[side]);
            int light = jackpotTime >= 0.0F ? jackpotLight : flareLight;
            colour = RenderUtil.lerpColor(colour, RenderUtil.lerpColor(light, 0xFFFFFFFF, 0.3F), lit);
            colour = RenderUtil.shade(colour, 1.0F + 0.45F * leaf.flare[side]);
        }
        int tint = RenderUtil.withAlpha(colour, leaf.alpha * takeover);
        int shadow = RenderUtil.argb((int) (SHADOW_ALPHA * 255 * takeover), 4, 10, 5);

        // The shadow offset is applied here, outside the mirror and outside the rotation, so it is a
        // fixed direction on the screen. Doing it inside the leaf's own space - which is what
        // offsetting the blit did - flipped it with the leaf, and the two sides ended up lit from
        // opposite directions.
        float drop = length * SHADOW_OFFSET;
        drawOne(ctx, texture, tw, th, pivotX + drop, pivotY + drop, angle, scale, mirrored, shadow);
        drawOne(ctx, texture, tw, th, pivotX, pivotY, angle, scale, mirrored, tint);
    }

    /**
     * One blit, with no reflection anywhere in the matrix.
     *
     * <p>The mirrored case is the flipped artwork drawn from {@code -tw} to {@code 0} - so the stem
     * still lands on the pivot and the blade still points away from its own edge - turned by the
     * negated angle. Working it through, that is exactly the reflection of the left-hand leaf about
     * the middle of the screen, which is what the reflected matrix was drawing before it was culled.
     */
    private void drawOne(GuiGraphicsExtractor ctx, Identifier texture, int tw, int th,
                         float px, float py, float angle, float scale, boolean mirrored, int tint) {
        var pose = ctx.pose();
        pose.pushMatrix();
        // Pivot on the stem, which is where a real frond bends.
        pose.translate(px, py);
        pose.rotate(mirrored ? -angle : angle);
        pose.scale(scale, scale);
        ctx.blit(RenderPipelines.GUI_TEXTURED, texture, mirrored ? -tw : 0, -th / 2, 0.0F, 0.0F,
                tw, th, tw, th, tint);
        pose.popMatrix();
    }

    public void abort() {
        laidOut = false;
    }
}
