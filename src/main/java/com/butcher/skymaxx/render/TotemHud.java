package com.butcher.skymaxx.render;

import com.butcher.skymaxx.SkyMaxx;
import com.butcher.skymaxx.anim.AnimationDirector;
import com.butcher.skymaxx.anim.Prize;
import com.butcher.skymaxx.anim.Reel;
import com.butcher.skymaxx.anim.ReelProfile;
import com.butcher.skymaxx.audio.AudioDirector;
import com.butcher.skymaxx.config.TikiConfig;
import com.butcher.skymaxx.render.model.ModelProjection;
import com.butcher.skymaxx.render.model.TikiModel;
import net.minecraft.ChatFormatting;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.renderer.RenderPipelines;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import org.joml.Matrix3x2f;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

/**
 * Draws the totem, and owns the animation clock.
 *
 * <p>The four masks are the glTF models from {@code assets/butcher/skymaxx/models}, tiki1 at the bottom
 * to tiki4 at the top. Each one is a real rotating model: the GUI layer only offers a 2D affine
 * transform, but under an axonometric projection every quad of a boxy model is a parallelogram, and
 * a textured quad under a 2D affine <em>is</em> a parallelogram - so each visible face becomes one
 * blit with a hand-built matrix. The corner genuinely swings toward you.
 *
 * <p>The camera sits eight degrees below the totem and stays there. It does not straighten up for a
 * mask that is standing still, which is what stops a resting mask reading as a flat picture that
 * suddenly turns into a rotating skull: at every moment of the animation you are looking up at the
 * same solid object from the same place, and the underside of every mask is in view throughout.
 *
 * <p><b>Every face of every tier is sorted together.</b> That is not a detail: looking up at a stack
 * puts the mask nearest your feet closest to the camera, so drawing the tiers bottom to top is what
 * made the underside of each mask paint over the top of the mask beneath it.
 *
 * <h2>The camera moves</h2>
 *
 * <p>The totem is drawn large enough that one mask fills most of the frame, and the camera holds on
 * whichever mask is turning. When a mask lands the camera cranes up to the next one during the
 * reveal pause, so the mask about to decide something is always the one you are looking at. On a
 * full totem it pulls all the way back at the end and shows you the whole thing at once.
 *
 * <h2>Cel shading</h2>
 *
 * <p>An ink outline, dilated around the silhouette in eight directions so its weight is the same
 * everywhere - sixteen, and a solid band, for a face turned so nearly edge on that eight copies of its
 * squashed texels would not meet; then the faces, each flat-filled at one of six fixed light levels with a warm or cool
 * tint. The steps between levels are visible on purpose - that hard edge between two blocks of tone
 * is the whole look - but the top of each band ramps into the next, so a face rotating away from the
 * light gets darker as a fade rather than snapping down a step at a time.
 *
 * <p>There is no cast shadow behind the totem. It had one, thrown down and to the right, and the
 * trouble with it is that there is nothing behind the totem for a shadow to land on - it fell across
 * empty darkened world and read as a smudge stuck to the masks rather than as light. The outline
 * does the whole job of separating the totem from the background on its own.
 *
 * <h2>The bottom of a mask</h2>
 *
 * <p>Since 2026-09-17 the foot has no underside at all: seen from below it hung under the carved face
 * as a slab in perspective that never lined up with it, and the user asked for it gone.
 *
 * <p>Every tier above it has its own underside drawn again across the footprint. The masks are hollow shells
 * and a Minecraft hat layer has no underside painted on it, so the ring of brim around the head's own
 * bottom face has no floor at all - and standing under the totem, that is a hole you look straight
 * through. It is the model's own bottom texture, not a lid put on afterwards: the surface the model
 * already has, extended to where the model forgot to have one.
 *
 * <p><b>Where the cap goes is different for the foot and for everything above it</b>, and that is the
 * whole of not clipping. The bottom mask has nothing underneath, so its cap sits at the very bottom of
 * the model and closes the hat's brim as well as the head. Every mask above is standing on the one
 * below, and its cap goes in the <em>seam</em>: the plane where its own solid head ends, which is
 * exactly where the crown of the mask below begins. Any lower and the cap hangs down inside the mask
 * underneath and saws through the shell of its hat.
 *
 * <p>It also settles a fight. A mask above the foot has its painted underside in precisely the same
 * plane as the crown of the mask below, and the projection hands both to the sort with the same depth
 * to within rounding - so which one you saw was decided by float error, per tier and per frame, and
 * the crown is an interior face drawn in the deepest band. The frames the crown won were frames where
 * the bottom of that mask went black. The cap is biased toward the viewer, so it wins every time.
 */
public class TotemHud {

    /**
     * Faces are grown a hair before they are drawn so neighbouring ones do not show a hairline of
     * background between them. This stretches the same texels rather than sampling wider, so nothing
     * bleeds in from the next region of the skin.
     */
    private static final float SEAM_BLEED = 1.01F;

    /**
     * The ink outline, as a screen-space dilation.
     *
     * <p>It used to be a swell - the model redrawn a few percent larger - and a swell gives an
     * outline whose thickness depends on how far a face happens to be from the centre it was scaled
     * about. On a stack of four masks that meant a fat line round the crown, a thin one round the
     * middle, and a line that changed width every time the camera moved. Drawing the silhouette
     * once per direction around a small circle instead gives a line of exactly the same weight
     * everywhere, whatever the face is doing, which is what a drawn outline looks like.
     */
    private static final int OUTLINE_STEPS = 8;

    /**
     * The directions a face turned nearly edge on is inked at: twice as many, so its squashed texel
     * columns overlap their neighbours' copies. See {@link #texelPitch}.
     */
    private static final int OUTLINE_FINE = 16;

    /** A face gets the in-between directions once its texels are narrower than this many eight-way gaps. */
    private static final float SQUASHED = 1.25F;

    /**
     * Where the solid band takes over from the copies, in sixteen-way gaps: fully in below the first,
     * gone above the second. See {@link #inkBand}.
     */
    private static final float BAND_FROM = 0.6F;
    private static final float BAND_TO = 1.3F;

    /** Outline weight as a fraction of a mask's on-screen height, and its floor in pixels. */
    private static final float OUTLINE_WEIGHT = 0.020F;
    private static final float OUTLINE_MIN = 2.5F;

    /** The ink itself. Not black: a very dark green, so the outline sits in the jungle palette. */
    private static final int INK = 0xFF060B07;

    /** Size of the halo behind a landed crown, as a multiple of that mask's width. */
    private static final float GLOW_SPREAD = 5.2F;

    /**
     * Gold, as a multiplier on the halo artwork, and the colour of the light unless a prize claims
     * it. A dye claims it - see {@link #light()} - and everything else lets the totem's own gold
     * stand.
     */
    private static final int GOLD = 0xFFFFCC4A;

    /** Warm key and cool shade, mixed into a face by which light band it landed on. */
    private static final int WARM = 0xFFFFE2A8;
    private static final int COOL = 0xFF5E77A8;

    /** How fast the camera cranes between masks. About half a second per tier. */
    private static final float CAMERA_RATE = 4.2F;

    /** How fast it pulls back at the end of a full totem. Slower: this one is a reveal. */
    private static final float PULLBACK_RATE = 1.5F;

    /** How much of the reveal pause is spent looking at the mask that just landed, before panning. */
    private static final float HOLD_BEFORE_PAN = 0.35F;

    /**
     * How far the camera leans in on the third and on the fourth mask by the end of its turn (asked
     * for 2026-09-17, "a slight zoom ... that zooms back out quickly when the reel is finished"), how
     * closely it follows the lean in, and how fast it lets go once the mask lands.
     */
    private static final float THIRD_LEAN = 0.05F;
    private static final float FOURTH_LEAN = 0.09F;
    private static final float LEAN_IN_RATE = 10.0F;
    private static final float LEAN_OUT_RATE = 11.0F;

    /**
     * The landing punch on a mask the camera leaned in on, against the others'. The punch is a zoom in,
     * and at full size it held the camera in for the moment the lean was letting go, so the release
     * never read as one.
     */
    private static final float LEANED_PUNCH = 0.35F;

    /**
     * The fourth mask's landing, which is not the soft push the others get (2026-09-18, the user: "make
     * the last mask's final turn more QUICK and impactful"). Theirs peaks a fifth of a second after the
     * mask stops, which is fine for a mask that eases in and was the wrong shape for one that now comes
     * round in under a tenth of a second: the fourth was getting a third of it, late. This is a jolt
     * instead - in over {@link #SLAM_IN}, gone again at {@link #SLAM_DECAY} - so it lands on the frame the
     * mask stops, and is out of the way before the lean has finished letting go. The third got one too,
     * smaller, the same day ("with a little less impact and speed"). Per tier; the first two keep the push.
     */
    private static final float[] SLAM = {0.0F, 0.0F, 0.045F, 0.07F};
    private static final float SLAM_IN = 0.035F;
    private static final float SLAM_DECAY = 0.07F;

    /** 0 to 1 and back: the shape of a slammed landing, {@code since} seconds after the mask stopped. */
    private static float slam(float since) {
        if (since < 0.0F) {
            return 0.0F;
        }
        if (since < SLAM_IN) {
            float k = since / SLAM_IN;
            return k * k * (3.0F - 2.0F * k);
        }
        return (float) Math.exp(-(since - SLAM_IN) / SLAM_DECAY);
    }

    // A Tiki Mask or a Troubled Bubble landing on the crown used to kick the camera as well, at half
    // the dye's. It does not any more (2026-09-17): the kick is the one thing in the effect that is not
    // a light, and a frame of jitter on a still totem reads as the picture slipping rather than as
    // something landing. The landing's own punch - the camera pushing in and settling straight back
    // out, which every mask gets - is what carries it now. See crownImpactRoom.

    // -------------------------------------------------------------- the turn chain

    /** The light a mask gives off as it turns into a bubble, and the colour of the bubbles round it. */
    private static final int BUBBLE = 0xFFB8F0FF;

    /** The deeper blue of that light, for the far side of the whirl and the tail of each trail. */
    private static final int BUBBLE_DEEP = 0xFF52B8E6;

    /** The same two for a Tiki Mask's turn: the totem's own gold, and a deeper amber under it. */
    private static final int GILT = 0xFFFFE39A;
    private static final int GILT_DEEP = 0xFFE39A2A;

    /**
     * How flat a circle round a mask is drawn. The camera is eight degrees under the totem, which
     * makes it very flat indeed; a little rounder than that, so the whirl reads as going round.
     */
    private static final float ORBIT_FLAT = 0.26F;

    /** Trails in the whirl round a turning mask, and motes in each trail. */
    private static final int WHIRL_TRAILS = 3;
    private static final int WHIRL_MOTES = 18;

    /** Particles caught up in the whirl round each mask, which carry on rising once it has turned. */
    private static final int WHIRL_BUBBLES = 10;

    /** How long those particles keep rising after their mask has settled. */
    private static final float PARTICLES_AFTER_SECONDS = 1.1F;

    // ------------------------------------------------------------------ the scare

    /** The red that floods the totem when the scary tiki lands, instead of the gold of a payout. */
    private static final int SCARE_RED = 0xFFE3261C;

    /** Minecraft's own red and dark red, as the chat colours them. */
    private static final int TEXT_RED = 0xFFFF5555;
    private static final int TEXT_DARK_RED = 0xFFAA0000;

    /** The two lines, each split where the dark red starts. Shown one after the other, in one place. */
    private static final String[][] SCARE_LINES = {
            {"You're getting too ", "greedy."},
            {"Gambling will destroy ", "you."}
    };

    /** How long the first line takes to tear away. */
    private static final float SCARE_TEAR_SECONDS = 0.25F;
    private static final int[][] SCARE_COLOURS = {
            {TEXT_RED, TEXT_DARK_RED},
            {TEXT_RED, TEXT_DARK_RED}
    };

    private final TikiConfig cfg;
    private final AnimationDirector director;
    private final StampOverlay stamp;
    private final ScreenFx fx;
    private final JungleOverlay jungle;
    private final AudioDirector audio;

    private final List<ModelProjection.Face> faces = new ArrayList<>();
    private final ModelProjection.FacePool pool = new ModelProjection.FacePool();

    /** Each face's texel width this frame, for the ink. */
    private float[] texelPitch = new float[64];

    /** Where each skin is painted inside each face rectangle, measured once. See {@link #paintedBox}. */
    private final java.util.Map<java.awt.image.BufferedImage, java.util.Map<Long, float[]>> painted =
            new java.util.IdentityHashMap<>();

    private static final Comparator<ModelProjection.Face> BACK_TO_FRONT =
            Comparator.comparingDouble(f -> f.depth);

    /**
     * Where the camera is on one totem.
     *
     * <p>One of these per run, because two totems can be on screen at once and the camera on each of
     * them is looking at its own mask, at its own framing, at its own moment. It used to be three
     * fields on this class, which is exactly right for one totem and has nothing to say about two.
     */
    private static final class View {
        /** Which tier the camera is looking at, as a continuous value so it cranes rather than cuts. */
        float focus;
        /** 0 held on one mask, 1 pulled back to the whole totem. */
        float pullback;

        /**
         * How far the masks above the crown have faded out, 0 to 1.
         *
         * <p>Only ever anything on a prize whose crown is not the fourth mask, and only once that
         * crown has landed and the ending has begun. A Bobbin' Scriptures finishes on the third
         * mask, and the fourth is then a bare stub standing over a totem that is complete without
         * it - a run that ended, drawn as a run that stopped one short. So it goes, over the same
         * beat as the pull back, and the totem visibly ends where the prize ended.
         *
         * <p><b>Nothing above the crown may change before the crown lands.</b> That mask is on
         * screen while the one below it is still turning, and a tier that quietly vanished would say
         * what the answer was going to be a whole turn early - which is the one thing the animation
         * may never do.
         */
        float crownFade;

        /** True once this run's dye landing has kicked the camera, so it only kicks once. */
        boolean jackpotKicked;

        /**
         * How far the camera has leaned in on the third or fourth mask as it turns, as a fraction of
         * the framing: creeping in through the turn, and let go of quickly the moment it lands.
         */
        float spinZoom;
    }

    private final View viewA = new View();
    private final View viewB = new View();

    /** The run being drawn this pass, and the camera looking at it. */
    private AnimationDirector run;
    private View view;

    /**
     * How wide a half has to be against its own height for a totem to stand in it without being
     * squeezed. Anything narrower and the box is made shorter rather than the picture distorted.
     */
    private static final float PANEL_ASPECT = 0.70F;

    /**
     * How far apart the two totems stand, centre to centre, as a multiple of the height they are
     * drawn at.
     *
     * <p>Against the height rather than the screen width, because the totem's width follows its
     * height: a mask held on by the camera is a little over half as wide as the box is tall, and a
     * corner swinging round with the landing punch on it about 0.6. At 0.76 the two sit closer than
     * the old quarter-and-three-quarters of a wide screen and still keep a clear gap of sky between
     * them at their widest. Never further apart than the halves themselves, so a narrow window
     * keeps the layout it had.
     */
    private static final float PAIR_SPACING = 0.76F;

    /** How far in the leaves are allowed to reach while two totems are sharing the screen. */
    private static final float SPLIT_LEAF_REACH = 0.42F;

    /** True once this frame's clock has already been driven, so it is never driven twice. */
    private boolean drivenThisFrame;

    /** Set when the run held the screen this frame and drew all of itself before the HUD. */
    private boolean ownedAtHead;

    /** True while a pass is inside {@link #draw}, so a re-entrant one cannot corrupt the face list. */
    private boolean drawing;

    public TotemHud(TikiConfig cfg, AnimationDirector director, StampOverlay stamp, ScreenFx fx,
                    JungleOverlay jungle, AudioDirector audio) {
        this.cfg = cfg;
        this.director = director;
        this.stamp = stamp;
        this.fx = fx;
        this.jungle = jungle;
        this.audio = audio;
    }

    // ------------------------------------------------------------- the frame

    /**
     * Runs the clock and draws the totem, before anything else in the HUD.
     *
     * <p>Called from the head of the HUD extraction, and returns true when the animation owns the
     * screen - in which case the caller cancels the rest of the HUD outright. That is what makes the
     * hiding total rather than a list of vanilla elements: nothing after this point runs, so a
     * scoreboard, a timer or a damage tracker from another mod has no more chance of drawing over
     * the totem than the vanilla hotbar does.
     *
     * @return true if the rest of the HUD should be skipped entirely
     */
    public boolean renderBeneathHud(GuiGraphicsExtractor ctx, DeltaTracker delta) {
        // Re-entrancy. The face list and its pool belong to one pass through this method, so a second
        // pass starting inside the first - another mod drawing through the HUD registry while this
        // one is mid-frame, a screenshot going up as the totem is painting - would have both of them
        // clearing and refilling the same buffer, and the sort would run over faces that had already
        // been handed out. The second call simply says the screen is ours and draws nothing.
        if (drawing) {
            return director.owningScreen();
        }
        drawing = true;
        try {
            boolean owned = draw(ctx, delta);
            ownedAtHead = owned;
            return owned;
        } finally {
            drawing = false;
        }
    }

    private boolean draw(GuiGraphicsExtractor ctx, DeltaTracker delta) {
        // A hitch or a paused client must not fast-forward the animation.
        float dt = Math.min(delta.getRealtimeDeltaTicks() / 20.0F, 0.1F);
        drivenThisFrame = true;

        director.update(dt);
        AnimationDirector second = director.second();
        fx.update(dt, second == null ? director.anticipation()
                : Math.max(director.anticipation(), second.anticipation()));
        stamp.update(dt, fx);
        // One bunch of leaves round the whole screen, restless enough for whichever totem is busier,
        // there for as long as either totem is - and taking the hits of a dye's max win on either.
        AnimationDirector dyed = jackpotTime(director) >= 0.0F || second == null ? director : second;
        jungle.jackpot(jackpotTime(dyed), dyeLight(dyed));
        AnimationDirector crowned = crownImpactTime(director) >= 0.0F || second == null ? director : second;
        jungle.impact(crownImpactTime(crowned), impactLight(crowned));
        jungle.update(dt, screenTakeover(second), second == null ? director.foliageAgitation()
                : Math.max(director.foliageAgitation(), second.foliageAgitation()),
                second == null ? director.foliageHurry()
                        : Math.max(director.foliageHurry(), second.foliageHurry()));
        look(director, viewA);
        camera(dt);
        if (second != null) {
            look(second, viewB);
            camera(dt);
        } else {
            // Nothing is looking through the second camera, so it is put back where a totem starts.
            // It used to keep the framing its last totem ended on - pulled right back to the whole
            // stack - and the next second totem rose into view zooming in from that, instead of the
            // way every other totem comes up.
            resetView(viewB);
        }

        // One place decides whether the game is silenced, every frame, from the kill until the last
        // of the stamp has faded. Nothing can leave the player muted by taking an early exit.
        //
        // It asks the mod-wide question rather than only its own, so that a second reveal sharing
        // the mute is never run with the game handed back underneath it by this one.
        audio.setMuted(SkyMaxx.gameShouldBeSilent());

        if (!TikiAssets.ready()) {
            TikiAssets.init();
            if (!TikiAssets.ready()) {
                return false;
            }
        }

        if (!director.owningScreen()) {
            return false;
        }

        int w = ctx.guiWidth();
        int h = ctx.guiHeight();

        // Owning the screen and having something to put on it are two different things. Through the
        // pre-roll the HUD is already gone and the game already silent - that is the whole point of
        // it - but there is no animation yet, and that includes the blur: the player is still
        // fighting, and a screen that goes soft a second before the totem arrives announces it just
        // as loudly as a sound would.
        boolean anything = director.takeover() > 0.004F
                || (second != null && second.takeover() > 0.004F);
        if (anything) {
            ctx.nextStratum();
            // One blur per frame, and asking twice is fatal - see GuiRenderStateMixin.
            com.butcher.render.BlurClaim.blur(ctx);
            float anticipation = second == null ? director.anticipation()
                    : Math.max(director.anticipation(), second.anticipation());
            fx.drawScrim(ctx, w, h, Math.max(director.takeover(),
                    second == null ? 0.0F : second.takeover()), anticipation);
            boolean scare = director.scareShown();
            float scareTime = director.scareTime();
            if (scare) {
                scareDark(ctx, w, h, scareTime);
            }
            compose(ctx, second, w, h);
            // The undergrowth frames the screen rather than each half of it, and it is pulled back
            // out of the way while there are two totems standing in the space it used to fill. On the
            // scare it withers away altogether, and the dark is all that is left round the totem.
            float split = sharedScreen(second);
            // On the scare the leaves are gone almost as the face appears - a third of a second.
            float leaves = scare ? 1.0F - RenderUtil.clamp01(scareTime / 0.35F) : 1.0F;
            jungle.render(ctx, w, h, screenTakeover(second) * leaves,
                    RenderUtil.lerp(1.0F, SPLIT_LEAF_REACH, split));
            // A dye lights the whole room, over the leaves as well: it is the light in the room rather
            // than something standing in it.
            jackpotRoom(ctx, w, h, director);
            crownImpactRoom(ctx, w, h, director);
            if (second != null) {
                jackpotRoom(ctx, w, h, second);
                crownImpactRoom(ctx, w, h, second);
            }
            if (scare) {
                scareFailingLight(ctx, w, h, scareTime);
                scareFlash(ctx, w, h, scareTime);
                scareWords(ctx, w, h, scareTime);
                if (scareTime >= AnimationDirector.SCARE_FLASH
                        && scareTime < AnimationDirector.SCARE_FLASH + AnimationDirector.SCARE_FLASH_SECONDS) {
                    ctx.fill(0, 0, w, h, RenderUtil.argb(230, 0, 0, 0));
                    scaryFace(ctx, w, h, 1.0F);
                }
            }
        }

        // The stamp normally lands after the screen has been handed back, but the two overlap while
        // the totem is fading out, and in that window the HUD is cancelled - so it is drawn here too.
        if (stamp.visible()) {
            ctx.nextStratum();
            stamp.render(ctx, w, h);
        }
        return true;
    }

    /**
     * Drawn after the rest of the HUD, for the stamp landing over live gameplay.
     *
     * <p>Only reached when {@link #renderBeneathHud} did not take the screen, so the stamp is never
     * drawn twice in one frame.
     */
    public void renderAboveHud(GuiGraphicsExtractor ctx, DeltaTracker delta) {
        // Everything, the stamp included, was drawn before the HUD when the run held the screen. The rest
        // of the HUD only runs under it now to fade out - see HudFilter.
        boolean alreadyDrawn = ownedAtHead;
        ownedAtHead = false;
        if (!drivenThisFrame) {
            // The head hook did not run - another mod cancelled the whole extraction ahead of us, or
            // the mixin failed to apply. Drive the clock from here instead of stalling. The totem
            // then draws over the HUD rather than instead of it, which is worse than the intended
            // arrangement and much better than an animation that freezes.
            alreadyDrawn = renderBeneathHud(ctx, delta);
        }
        drivenThisFrame = false;
        if (!alreadyDrawn && stamp.visible() && TikiAssets.ready()) {
            ctx.nextStratum();
            stamp.render(ctx, ctx.guiWidth(), ctx.guiHeight());
        }
        if (!alreadyDrawn && director.inAftermath()) {
            // After the scare: the game is back, and it is still silent, and the red has not quite
            // left the edges of the screen. And a long way into it, when it feels over, the face -
            // for a few frames, with no sound at all.
            float k = 1.0F - director.aftermathProgress();
            k *= k;
            int w = ctx.guiWidth();
            int h = ctx.guiHeight();
            ctx.nextStratum();
            ctx.fill(0, 0, w, h, RenderUtil.argb((int) (46 * k), 0, 0, 0));
            ctx.fillGradient(0, 0, w, h / 3, RenderUtil.argb((int) (110 * k), 70, 0, 0),
                    RenderUtil.argb(0, 70, 0, 0));
            ctx.fillGradient(0, h - h / 3, w, h, RenderUtil.argb(0, 70, 0, 0),
                    RenderUtil.argb((int) (110 * k), 70, 0, 0));
            float since = director.aftermathSeconds();
            if (since >= AnimationDirector.SCARE_AFTERMATH_FLASH
                    && since < AnimationDirector.SCARE_AFTERMATH_FLASH + AnimationDirector.SCARE_FLASH_SECONDS
                    && TikiAssets.ready()) {
                ctx.fill(0, 0, w, h, RenderUtil.argb(215, 0, 0, 0));
                scaryFace(ctx, w, h, 0.9F);
            }
        }
    }

    /** A cheap, stable hash of an integer to 0-1, for anything that should look random but not change per frame. */
    private static float hash(int n) {
        int x = n * 0x9E3779B1;
        x ^= x >>> 15;
        x *= 0x85EBCA6B;
        x ^= x >>> 13;
        return (x & 0xFFFF) / 65535.0F;
    }

    // ----------------------------------------------------------------- the scare

    /** How hard the red is beating right now, 0 to 1: a heartbeat, and a jolt as the face lands. */
    private float scarePulse(float time) {
        float in = RenderUtil.clamp01(time / 0.25F);
        float phase = (time * 1.1F) % 1.0F;
        float lub = (float) Math.exp(-phase * 9.0F);
        float dub = phase > 0.19F ? 0.7F * (float) Math.exp(-(phase - 0.19F) * 9.0F) : 0.0F;
        float beat = Math.min(1.0F, lub + dub);
        float shock = (float) Math.exp(-time * 4.0F);
        return RenderUtil.clamp01(in * (0.45F + 0.4F * beat) + 0.6F * shock);
    }

    /** How far the totem has stepped up out of the way of the words, 0 to 1. */
    private float scareTextShift(float time) {
        return RenderUtil.easeOutCubic(RenderUtil.clamp01(
                (time - AnimationDirector.SCARE_LINE_ONE + 0.6F) / 1.2F));
    }

    /** The world goes almost black, and red creeps in from the top and the bottom, beating. */
    private void scareDark(GuiGraphicsExtractor ctx, int w, int h, float time) {
        float take = director.takeover();
        float in = RenderUtil.clamp01(time / 0.5F);
        ctx.fill(0, 0, w, h, RenderUtil.argb((int) (218 * in * take), 3, 0, 0));
        float beat = scarePulse(time);
        int edge = (int) ((60 + 80 * beat) * in * take);
        ctx.fillGradient(0, 0, w, h / 3, RenderUtil.argb(edge, 130, 0, 0), RenderUtil.argb(0, 130, 0, 0));
        ctx.fillGradient(0, h - h / 3, w, h, RenderUtil.argb(0, 130, 0, 0), RenderUtil.argb(edge, 130, 0, 0));
    }

    /**
     * The light failing: now and then, for a twentieth of a second, the whole room drops to black -
     * never in the first second, where the face must be seen.
     */
    private void scareFailingLight(GuiGraphicsExtractor ctx, int w, int h, float time) {
        float take = director.takeover();
        float dark = 0.0F;
        if (time > 1.0F && time < AnimationDirector.SCARE_HOLD_UNTIL
                && hash((int) (time * 20.0F) + 7919) < 0.045F) {
            dark = 0.80F;
        }
        if (dark > 0.01F) {
            ctx.fill(0, 0, w, h, RenderUtil.argb((int) (255 * dark * take), 0, 0, 0));
        }
    }

    /**
     * The scary tiki's own face, filling the screen, for the few frames of a flash. Read straight off
     * its skin - the head's front and the hat's front laid over it - so it is the face that was on the
     * totem, not a picture of it.
     */
    private void scaryFace(GuiGraphicsExtractor ctx, int w, int h, float alpha) {
        Identifier skin = TikiAssets.scarySkin();
        if (skin == null) {
            return;
        }
        int tw = TikiAssets.widthOf(skin);
        int th = TikiAssets.heightOf(skin);
        float texel = tw / 64.0F;
        int region = Math.max(1, Math.round(8.0F * texel));
        float size = h * 0.95F;
        double seconds = System.nanoTime() / 1.0E9;
        var pose = ctx.pose();
        pose.pushMatrix();
        pose.translate(w * 0.5F + (float) Math.sin(seconds * 71.0) * h * 0.01F, h * 0.5F);
        pose.scale(size / region, size / region);
        int tint = RenderUtil.withAlpha(0xFFFF9A90, alpha);
        ctx.blit(RenderPipelines.GUI_TEXTURED, skin, -region / 2, -region / 2, 8.0F * texel, 8.0F * texel,
                region, region, tw, th, tint);
        ctx.blit(RenderPipelines.GUI_TEXTURED, skin, -region / 2, -region / 2, 40.0F * texel, 8.0F * texel,
                region, region, tw, th, tint);
        pose.popMatrix();
    }

    /** The instant it lands: the whole screen goes red-white and bleeds back out. */
    private void scareFlash(GuiGraphicsExtractor ctx, int w, int h, float time) {
        if (time < 0.06F) {
            ctx.fill(0, 0, w, h, RenderUtil.argb(235, 255, 215, 205));
            return;
        }
        float flash = 1.0F - RenderUtil.clamp01((time - 0.06F) / 0.45F);
        if (flash > 0.01F) {
            ctx.fill(0, 0, w, h, RenderUtil.argb((int) (215 * flash * flash), 255, 30, 20));
        }
    }

    /**
     * The words, in bold, typed out a letter at a time under the face - one line, then the other in
     * its place. Red with the last word in dark red, each letter ringed in black over a dark band and
     * a faint red glow so it reads against anything, and all but still.
     */
    private void scareWords(GuiGraphicsExtractor ctx, int w, int h, float time) {
        Font font = Minecraft.getInstance().font;
        float alpha = director.takeover();
        if (alpha <= 0.01F) {
            return;
        }
        int line;
        float since;
        float tear = 0.0F;
        float outAt = AnimationDirector.SCARE_LINE_ONE_OUT;
        if (time >= AnimationDirector.SCARE_LINE_TWO) {
            line = 1;
            since = time - AnimationDirector.SCARE_LINE_TWO;
        } else if (time >= AnimationDirector.SCARE_LINE_ONE && time < outAt + SCARE_TEAR_SECONDS) {
            line = 0;
            since = time - AnimationDirector.SCARE_LINE_ONE;
            tear = RenderUtil.clamp01((time - outAt) / SCARE_TEAR_SECONDS);
        } else {
            return;
        }
        if (tear > 0.0F) {
            // Tearing away: flickering out, more off than on, and gone.
            if (hash((int) (time * 40.0F)) < tear) {
                return;
            }
            alpha *= 1.0F - tear * 0.5F;
        }

        // One size for both, set by the wider line.
        int widest = 0;
        for (String[] parts : SCARE_LINES) {
            widest = Math.max(widest, boldWidth(font, parts));
        }
        float scale = Math.min(w * 0.90F / Math.max(1, widest), h * 0.105F / 9.0F);
        float centreY = h * 0.745F;
        String[] parts = SCARE_LINES[line];
        int total = 0;
        for (String part : parts) {
            total += part.length();
        }
        int shown = Math.min(total, 1 + (int) (since / AnimationDirector.SCARE_TYPE_SECONDS * total));
        float lineWidth = boldWidth(font, parts) * scale;
        float appear = RenderUtil.clamp01(since / 0.25F) * alpha;

        // A dark band to write on, and a low red glow in it.
        int band = Math.round(15.0F * scale);
        int mid = Math.round(centreY);
        ctx.fillGradient(0, mid - band, w, mid, RenderUtil.argb(0, 0, 0, 0),
                RenderUtil.argb((int) (190 * appear), 0, 0, 0));
        ctx.fillGradient(0, mid, w, mid + band, RenderUtil.argb((int) (190 * appear), 0, 0, 0),
                RenderUtil.argb(0, 0, 0, 0));
        Identifier glow = TikiAssets.glow();
        int gw = TikiAssets.widthOf(glow);
        int gh = TikiAssets.heightOf(glow);
        var pose = ctx.pose();
        pose.pushMatrix();
        pose.translate(w * 0.5F, centreY);
        pose.scale(lineWidth * 1.5F / gw, 24.0F * scale / gh);
        ctx.blit(RenderPipelines.GUI_TEXTURED, glow, -gw / 2, -gh / 2, 0.0F, 0.0F, gw, gh, gw, gh,
                RenderUtil.withAlpha(SCARE_RED, 0.32F * appear * (0.75F + 0.25F * scarePulse(time))));
        pose.popMatrix();

        // Barely moving. It is the stillness that is wrong, not a shake.
        double seconds = System.nanoTime() / 1.0E9;
        float jx = (float) Math.sin(seconds * 13.0 + line) * 0.10F * scale
                + (tear > 0.0F ? (hash((int) (time * 40.0F) + 31) - 0.5F) * 4.0F * scale * tear : 0.0F);
        float jy = (float) Math.cos(seconds * 11.0 + line) * 0.10F * scale;

        pose.pushMatrix();
        pose.translate(w * 0.5F - lineWidth * 0.5F + jx, centreY - 4.0F * scale + jy);
        pose.scale(scale, scale);
        int ink = RenderUtil.withAlpha(0xFF000000, 0.92F * alpha);
        int x = 0;
        int left = shown;
        for (int p = 0; p < parts.length && left > 0; p++) {
            String typed = parts[p].substring(0, Math.min(parts[p].length(), left));
            left -= typed.length();
            Component text = Component.literal(typed).withStyle(ChatFormatting.BOLD);
            for (int dx = -1; dx <= 1; dx++) {
                for (int dy = -1; dy <= 1; dy++) {
                    if (dx != 0 || dy != 0) {
                        ctx.text(font, text, x + dx, dy, ink, false);
                    }
                }
            }
            ctx.text(font, text, x, 0, RenderUtil.withAlpha(SCARE_COLOURS[line][p], alpha), false);
            x += font.width(text);
        }
        pose.popMatrix();
    }

    private static int boldWidth(Font font, String[] parts) {
        int width = 0;
        for (String part : parts) {
            width += font.width(Component.literal(part).withStyle(ChatFormatting.BOLD));
        }
        return width;
    }

    /** Points the drawing at one run and the camera that belongs to it. */
    private void look(AnimationDirector which, View camera) {
        this.run = which;
        this.view = camera;
    }

    /**
     * One totem, or two side by side.
     *
     * <p>A totem is drawn into a box and knows nothing about where that box is, so two of them are
     * two draws into half-width boxes. <b>Nothing is stretched.</b> The box is as tall as it can be
     * and still leave a totem room to stand across half the screen, and it is centred in what is
     * left - the picture in each half is the picture it always was, smaller.
     *
     * <p><b>Every totem fades in where it stands.</b> The second one rises straight up in its own
     * half. The first is either already there - when the pair arrived together, see
     * {@code AnimationDirector.openSecond} - or, if it was up on its own first, it slides across to
     * make room. It is never drawn in two places at once: this used to be a dissolve, and a dissolve
     * showed the totem fading in in the middle of the screen before it reappeared in its half.
     */
    private void compose(GuiGraphicsExtractor ctx, AnimationDirector second, int w, int h) {
        float panelW = w * 0.5F;
        float panelH = Math.min(h, panelW / PANEL_ASPECT);
        float top = (h - panelH) * 0.5F;
        // The distance from the middle of the screen to the middle of each totem.
        float offset = Math.min(panelW * 0.5F, panelH * PAIR_SPACING * 0.5F);

        // The one still going is drawn last, so as it glides back to the middle it passes over the
        // one fading out rather than under it.
        boolean secondLast = second == null || !second.leaving() || director.leaving();
        if (secondLast) {
            drawInBox(ctx, director, viewA, w * 0.5F - offset - panelW * 0.5F, top, panelW, panelH, w, h);
        }
        if (second != null) {
            drawInBox(ctx, second, viewB, w * 0.5F + offset - panelW * 0.5F, top, panelW, panelH, w, h);
        }
        if (!secondLast) {
            drawInBox(ctx, director, viewA, w * 0.5F - offset - panelW * 0.5F, top, panelW, panelH, w, h);
        }
    }

    /**
     * One totem, somewhere between the whole screen and its own half of it - see
     * {@link AnimationDirector#split()} - eased so it glides rather than slides.
     */
    private void drawInBox(GuiGraphicsExtractor ctx, AnimationDirector which, View camera,
                           float halfX, float halfY, float halfW, float halfH, int w, int h) {
        float slide = RenderUtil.easeInOutCubic(which.split());
        look(which, camera);
        drawTotem(ctx,
                RenderUtil.lerp(0.0F, halfX, slide),
                RenderUtil.lerp(0.0F, halfY, slide),
                RenderUtil.lerp(w, halfW, slide),
                RenderUtil.lerp(h, halfH, slide), 1.0F);
    }

    /** The takeover of whichever totem is showing more, for everything that frames the whole screen. */
    private float screenTakeover(AnimationDirector second) {
        return second == null ? director.takeover() : Math.max(director.takeover(), second.takeover());
    }

    /**
     * How much of the screen is shared, 0 to 1, for how far the leaves may reach in: the slide of the
     * totems still standing, and while both are, the one that has slid the least.
     */
    private float sharedScreen(AnimationDirector second) {
        if (second == null) {
            return director.split();
        }
        boolean firstGoing = !director.leaving();
        boolean secondGoing = !second.leaving();
        if (firstGoing && secondGoing) {
            return Math.min(director.split(), second.split());
        }
        if (firstGoing) {
            return director.split();
        }
        if (secondGoing) {
            return second.split();
        }
        return Math.max(director.split(), second.split());
    }

    private static void resetView(View camera) {
        camera.focus = 0.0F;
        camera.pullback = 0.0F;
        camera.crownFade = 0.0F;
        camera.jackpotKicked = false;
        camera.spinZoom = 0.0F;
    }

    // ------------------------------------------------------------------ camera

    /**
     * Cranes the camera up the totem.
     *
     * <p>It holds on the mask that is turning. When one lands it stays on it for a beat - long
     * enough to read the carving - and then cranes to the one above, so the pan happens inside the
     * reveal pause and the next mask is already framed by the time it starts to move. At the end the
     * target becomes the middle of the stack and the framing widens at the same time, so the last
     * thing the animation does is step back and show you the whole thing.
     *
     * <p><b>The whole thing is however tall this run's totem is</b>, which is the crown and
     * everything under it. A prize that ends on the third mask is framed as three, and the bare
     * fourth fades out of it - see {@link View#crownFade}.
     */
    private void camera(float dt) {
        AnimationDirector.Phase phase = run.phase();
        // The scare does not pull back to show the totem: it stays on the face.
        boolean wide = (phase == AnimationDirector.Phase.WIN_OUTRO
                || phase == AnimationDirector.Phase.RELEASING) && !run.scareShown();

        if (phase == AnimationDirector.Phase.IDLE) {
            resetView(view);
            return;
        }
        if (!view.jackpotKicked && jackpotTime(run) >= 0.0F && jackpotTime(run) < 1.0F) {
            // The dye slamming home: the hardest kick the camera takes anywhere in the totem.
            view.jackpotKicked = true;
            fx.impact(18.0F);
        }

        int active = run.activeIndex();

        // The third and fourth masks: the camera creeps in on them as they fight toward the corner,
        // and lets go quickly the moment they land. Held through the scare, which pushes in on its own.
        float lean = 0.0F;
        if (phase == AnimationDirector.Phase.SPINNING && active >= 2) {
            lean = spinLean(active, run.activeReel().progress());
        }
        if (phase != AnimationDirector.Phase.SCARE) {
            float rate = lean >= view.spinZoom ? LEAN_IN_RATE : LEAN_OUT_RATE;
            view.spinZoom += (lean - view.spinZoom) * Math.min(1.0F, dt * rate);
        }
        int crown = run.prize().crownTier();
        float target;
        if (wide) {
            target = crown * 0.5F;
        } else if (phase == AnimationDirector.Phase.REVEAL
                && run.activeReel().won()
                && active < crown
                && run.phaseTime() > cfg.revealPauseSeconds * HOLD_BEFORE_PAN) {
            // The mask has been shown; move on to the one that decides the next thing. Up to the
            // crown and no further: past it there is nothing left to decide, and craning toward a
            // mask that is never going to turn would be the camera promising another turn.
            target = active + 1;
        } else {
            target = active;
        }

        view.focus += (target - view.focus) * Math.min(1.0F, dt * CAMERA_RATE);
        float pullTarget = wide ? 1.0F : 0.0F;
        view.pullback += (pullTarget - view.pullback) * Math.min(1.0F, dt * PULLBACK_RATE);

        // Only once the crown has landed, and only for what is standing above it.
        float fadeTarget = (wide && run.crowned() && crown < TikiAssets.TIERS - 1)
                ? 1.0F : 0.0F;
        view.crownFade += (fadeTarget - view.crownFade) * Math.min(1.0F, dt * 2.4F);
    }

    /**
     * How far in the camera wants to be on the third or fourth mask {@code progress} of the way through
     * its turn: a creep that tightens toward the corner, and all of it by the break.
     */
    private static float spinLean(int active, float progress) {
        float e = smoothstep(0.08F, 0.96F, progress);
        return (active >= 3 ? FOURTH_LEAN : THIRD_LEAN) * (0.25F * e + 0.75F * e * e);
    }

    /**
     * Seconds since a Tiki Mask or a Troubled Bubble landed on this run's crown, or below zero when it
     * has not. Only ever a real drop: the crown cannot land without one.
     */
    private static float crownImpactTime(AnimationDirector which) {
        Prize prize = which.prize();
        if ((prize != Prize.MASK && prize != Prize.BUBBLE) || !which.crowned() || which.scare()) {
            return -1.0F;
        }
        float time = which.crownTime();
        return time > 50.0F ? -1.0F : time;
    }

    /**
     * How solid one tier is right now: everything up to the crown, and whatever is left of a mask
     * above it that the ending is fading away.
     */
    private float tierAlpha(int tier) {
        return tier <= run.prize().crownTier() ? 1.0F : 1.0F - view.crownFade;
    }

    // The bottom mask is drawn like every other: seen from eight degrees below, with its bottom, at all
    // times. It has been tilted with a bottom, tilted with one only while turning, and square to the
    // camera with none (2026-09-17); on 2026-09-18 the user had it tilted again with the bottom only while
    // turning, and the same day asked for the bottom at all times ("render the bottom of the bottom mask
    // at all times at the 8 degree angle so it doesnt just disappear, it looks really bad").

    /**
     * A face fading in as it turns into view, and out as it turns away: nothing edge on, all of it once
     * it faces the camera by {@link #EDGE_FADE_TO}.
     *
     * <p>A face a degree or two from edge on is a sliver a texel or two wide, and it used to be drawn in
     * full, with a full ink line round it and the solid band a face that thin gets: a black bar with a
     * comb of ink along its top, appearing at the edge of the mask as the carving came round and on the
     * far side as the back went (the user, 2026-09-18: "when rolling, fix the masks rendering weirdly, it
     * looks cheap and buggy"). Faded in, the sliver grows out of the mask's own outline instead. The
     * undersides are always eight degrees from edge on, well past the fade.
     */
    private static float edgeFade(ModelProjection.Face face) {
        return smoothstep(EDGE_FADE_FROM, EDGE_FADE_TO, face.facing);
    }

    /** See {@link #edgeFade}: the facing below which a face is not drawn, and the one it is whole from. */
    private static final float EDGE_FADE_FROM = 0.03F;
    private static final float EDGE_FADE_TO = 0.12F;

    /**
     * The colour of the light: the halo, the gilding on the crown and the pulse up the totem.
     *
     * <p>The totem's gold, unless the prize claims it - a dye lights the room in its own colour, read
     * off the face the crown is showing, so the halo is the colour of the thing you were handed.
     */
    private int light() {
        if (run.scare()) {
            return SCARE_RED;
        }
        int tint = TikiAssets.prizeTint(run.prize());
        return tint == 0 ? GOLD : tint;
    }

    // ----------------------------------------------------------------- totem

    /**
     * @param x0 where this totem's box starts on the screen, and how big it is; one totem fills the
     *           screen and two share it half each
     * @param fade how much of it to draw
     */
    private void drawTotem(GuiGraphicsExtractor ctx, float x0, float y0, float w, float h,
                           float fade) {
        float takeover = run.takeover() * fade;
        if (takeover <= 0.004F) {
            return;
        }

        float pitch = TikiConfig.CAMERA_PITCH;
        float cp = (float) Math.cos(Math.toRadians(pitch));
        float sp = (float) Math.sin(Math.toRadians(pitch));

        // Tier metrics come from the models themselves, so a replacement of a different shape still
        // stacks and still fits the screen.
        float tallest = 0.0F;
        float widest = 0.0F;
        float core = 0.0F;
        for (int i = 0; i < TikiAssets.TIERS; i++) {
            TikiModel model = TikiAssets.model(i);
            tallest = Math.max(tallest, model.height());
            widest = Math.max(widest, model.radius());
            core = Math.max(core, model.coreHeight());
        }
        if (tallest <= 0.0F || core <= 0.0F) {
            return;
        }

        // Spaced by the head, not by the bounding box: a Minecraft head sits inside a hat layer half
        // a pixel larger all round, and stacking on the outer box left an eighth of a mask of
        // daylight between one skull and the next that the hat could not cover, because a hat layer
        // is mostly holes. On the head they sit flush and the fronds overhang, which is what a totem
        // carved out of one trunk actually looks like.
        float step = core * (1.0F + TikiConfig.MASK_GAP);

        // Two framings, blended by the view.pullback: one mask filling the frame, and the whole stack -
        // which is as tall as this run's totem, the crown and everything under it.
        int shown = run.prize().tiers();
        float oneMask = tallest * cp + 2.0F * widest * sp;
        float wholeStack = (step * (shown - 1) + tallest) * cp + 2.0F * widest * sp;
        float near = (h * TikiConfig.MASK_SCREEN_FRACTION) / Math.max(0.001F, oneMask);
        float far = (h * TikiConfig.TOTEM_SCREEN_FRACTION) / Math.max(0.001F, wholeStack);
        float unit = RenderUtil.lerp(near, far, RenderUtil.easeOutCubic(view.pullback));

        // Leaning in on the third or fourth mask as it turns, and letting go as it lands.
        unit *= 1.0F + view.spinZoom;

        // A landing punches the camera in and it settles straight back out - less of one where the
        // camera had leaned in, so letting go of the lean is what the landing feels like.
        Reel landing = run.reels()[run.activeIndex()];
        float flash = landing.landFlash();
        int landingTier = run.activeIndex();
        if (landingTier >= 2 && jackpotTime(run) < 0.0F && !run.scareShown()) {
            // The third and fourth masks slam: a jolt in on the frame they stop, gone again as the lean
            // lets go - the third a little softer than the fourth.
            unit *= 1.0F + SLAM[landingTier] * slam(landing.sinceLanded());
        } else {
            // The dye keeps all of its slam.
            float punch = run.activeIndex() >= 2 && jackpotTime(run) < 0.0F ? 0.38F * LEANED_PUNCH : 0.38F;
            unit *= 1.0F + punch * flash * (1.0F - flash);
        }

        // The scare: the face lunges at you as it appears, and from then until it has gone the camera
        // keeps pushing in on it - slowly, steadily, and never stopping.
        float scareTime = run.scareShown() ? run.scareTime() : -1.0F;
        float shock = scareTime < 0.0F ? 0.0F : (float) Math.exp(-scareTime * 5.5F);
        if (scareTime >= 0.0F) {
            float whole = AnimationDirector.SCARE_HOLD_UNTIL + AnimationDirector.SCARE_FADE_SECONDS;
            unit *= 1.0F + 0.32F * shock + 0.13F * RenderUtil.clamp01(scareTime / whole);
        }

        // Rise out of the dark during the intro.
        float rise = 1.0F;
        if (run.phase() == AnimationDirector.Phase.INTRO) {
            rise = RenderUtil.easeOutCubic(
                    Math.min(1.0F, run.phaseTime() / Math.max(0.05F, cfg.introSeconds)));
        }

        faces.clear();
        pool.reset();
        for (int i = 0; i < TikiAssets.TIERS; i++) {
            Reel reel = run.reels()[i];
            TikiModel model = TikiAssets.model(i);
            // Each tier is centred on its own slot, whatever the model author put in the file.
            float lift = (i - (TikiAssets.TIERS - 1) * 0.5F) * step - model.centreY();

            // The bottom of the mask, on every tier, in the plane where its own solid head ends - the
            // inner layer's bottom, and the seam with the mask below. The foot's used to go at the very
            // bottom of the model, the hat layer's bottom, a little under the head's own: from below that
            // was a second bottom drawn under the real one (the user, 2026-09-15: "rendering an outer
            // layer for no reason").
            float capY = model.centreY() + lift - model.coreHeight() * 0.5F;

            // A mask in a turn chain turns on its own axis, on top of where it rests.
            float yaw = reel.yaw() + run.chainSpin(i);
            ModelProjection.project(model, reel.blanked(), yaw, pitch, unit, lift, i, faces, pool);
            ModelProjection.projectUnderside(model, yaw, pitch, unit, capY, i, faces, pool);
            if (i == TikiAssets.TIERS - 1 && com.butcher.Seasonal.christmas()) {
                santaHat(model, yaw, pitch, unit, (i - (TikiAssets.TIERS - 1) * 0.5F) * step + model.coreHeight() * 0.5F, i);
            }
        }
        faces.sort(BACK_TO_FRONT);

        float cx = x0 + w * 0.5F;
        float cy = y0 + h * 0.5F;
        float alpha = takeover * rise;

        // The camera holds on whichever mask is turning: shift the whole stack so that tier's centre
        // lands in the middle of the screen.
        float pan = (view.focus - (TikiAssets.TIERS - 1) * 0.5F) * step * unit * cp;

        float scareX = 0.0F;
        float scareY = 0.0F;
        if (scareTime >= 0.0F) {
            // A violent shake as it lands, a tremble after, and the totem stepping up to make room for
            // the words under it.
            double seconds = System.nanoTime() / 1.0E9;
            float amount = h * (0.050F * shock + 0.0012F);
            scareX = (float) (Math.sin(seconds * 91.0) * 0.6 + Math.sin(seconds * 57.0) * 0.4) * amount;
            scareY = (float) (Math.cos(seconds * 83.0) * 0.6 + Math.sin(seconds * 47.0) * 0.4) * amount
                    - h * 0.14F * scareTextShift(scareTime);
        }

        var pose = ctx.pose();
        pose.pushMatrix();
        pose.translate(fx.shakeX() + cx + scareX,
                fx.shakeY() + cy + pan + (1.0F - rise) * h * 0.4F + scareY);

        // Behind the masks, so the crown is lit from within rather than washed over.
        drawWinGlow(ctx, step, unit, cp, widest, alpha);
        jackpotBehind(ctx, step, unit, cp, widest, alpha);
        crownImpactBehind(ctx, step, unit, cp, widest, alpha);
        chainWhirl(ctx, step, unit, cp, widest, alpha, false);


        // The ink line, dilated around the silhouette in every direction.
        drawOutline(ctx, alpha, Math.max(OUTLINE_MIN, tallest * unit * OUTLINE_WEIGHT));

        for (ModelProjection.Face face : faces) {
            draw(ctx, face, alpha);
        }

        jackpotFront(ctx, step, unit, cp, widest, alpha);
        chainWhirl(ctx, step, unit, cp, widest, alpha, true);

        pose.popMatrix();

        jackpotShower(ctx, x0, y0, w, h, alpha);
    }

    // --------------------------------------------------------- Christmas (Butcher's)

    private TikiModel hatModel;
    private float hatScale = -1.0F;

    /**
     * A Santa hat on the top mask, turning with it: the Scatha's hat ({@link com.butcher.render.model.SantaHatMesh},
     * made for a head 8 across) at this mask's size, its band over the top edge of the head. Its faces go into the
     * same sort as the masks', so the fronds and the hat pass in front of each other properly.
     */
    private void santaHat(TikiModel mask, float yaw, float pitch, float unit, float headTop, int tier) {
        float s = mask.coreHalfX() / 4.0F;
        if (hatModel == null || hatScale != s) {
            hatModel = TikiModel.ofBoxes(com.butcher.render.model.SantaHatMesh.BOXES, s);
            hatScale = s;
        }
        int from = faces.size();
        ModelProjection.project(hatModel, false, yaw, pitch, unit, headTop - 4.0F * s, tier, faces, pool);
        for (int k = from; k < faces.size(); k++) {
            faces.get(k).hat = true;
        }
    }

    private static Identifier hatTexture() {
        return com.butcher.render.TextureBank.id(com.butcher.render.art.ChristmasArt.TEX_SANTA_HAT);
    }

    /** A face of the hat: its own texture, lit as the masks are, fading with the mask it sits on. */
    private void drawHat(GuiGraphicsExtractor ctx, ModelProjection.Face face, float alpha) {
        float faded = alpha * tierAlpha(face.tier) * edgeFade(face);
        if (faded <= 0.004F) {
            return;
        }
        int colour = RenderUtil.lerpColor(COOL, WARM, face.tone * face.tone);
        if (face.interior) {
            colour = RenderUtil.lerpColor(colour, COOL, 0.5F);
        }
        if (run.scareShown()) {
            colour = RenderUtil.lerpColor(colour, SCARE_RED, 0.35F + 0.5F * scarePulse(run.scareTime()));
        }
        blit(ctx, face, hatTexture(), RenderUtil.withAlpha(RenderUtil.shade(colour, face.brightness), faded));
    }

    // --------------------------------------------------------- the turn chain

    /** The light of this run's chain: a bubble's blue, a mask's gold, or a dye's own colour. */
    private int chainLight() {
        return switch (run.prize()) {
            case MASK -> GILT;
            case AQUAMARINE -> RenderUtil.lerpColor(dyeLight(run), 0xFFFFFFFF, 0.35F);
            default -> BUBBLE;
        };
    }

    /** The deeper side of that light, for the far side of the whirl and the tail of each trail. */
    private int chainDeep() {
        return switch (run.prize()) {
            case MASK -> GILT_DEEP;
            case AQUAMARINE -> dyeLight(run);
            default -> BUBBLE_DEEP;
        };
    }

    /**
     * How bright the change is on mask {@code tier} right now, 0 to 1: it peaks as the back of the
     * mask goes past you where the skin changes - at the fastest part of a bubble's turn, and the
     * second time round on a dye. A Tiki Mask's gleams at the same moment a bubble's would.
     */
    private float chainFlash(int tier) {
        float turn = run.chainTurn(tier);
        if (turn <= 0.0F || turn >= 1.0F) {
            return 0.0F;
        }
        float degrees = AnimationDirector.turnDegrees(turn, AnimationDirector.chainTurns(run.prize()));
        float d = (degrees - run.chainChangeDegrees()) / 130.0F;
        return (float) Math.exp(-d * d);
    }

    /**
     * Everything round a mask taking its turn in a chain, drawn twice a frame: once behind the totem
     * for the far side of it and once in front for the near side, so it goes <em>round</em> the mask
     * rather than across it.
     *
     * <ul>
     *   <li><b>The whirl</b>: trails of light going round the mask with the turn and a little ahead of
     *       it, longer the faster it turns and gone when it stops - what turns a spin on the screen
     *       into a spin in the room.</li>
     *   <li><b>The light</b> behind it, turning with it, flaring as its back goes past, and fading
     *       after.</li>
     *   <li><b>Particles</b> dragged round with it - behind the mask, the way water lags a stirred spoon -
     *       spiralling out as it turns and rising away once it has settled: bubbles for a Troubled
     *       Bubble, glints of gold for a Tiki Mask, and drops of dye with glints among them for an
     *       Aquamarine Dye.</li>
     *   <li><b>A ripple</b> spreading flat out from its foot as it comes square.</li>
     * </ul>
     *
     * <p>The bubble's used to be a pop: the mask swelled, flashed and threw a ring and a spray straight
     * out. The user asked for the masks to rotate into bubbles instead (2026-09-14), and then for the
     * same turn on a Tiki Mask and on a dye (2026-09-15).
     */
    private void chainWhirl(GuiGraphicsExtractor ctx, float step, float unit, float cp, float widest,
                            float alpha, boolean near) {
        Prize prize = run.prize();
        int turns = AnimationDirector.chainTurns(prize);
        if (turns == 0 || run.crownTime() < 0.0F || run.crownTime() > 50.0F) {
            return;
        }
        Identifier mote = TikiAssets.mote();
        Identifier bubble = TikiAssets.bubbleFx();
        Identifier spark = TikiAssets.spark();
        Identifier glow = TikiAssets.glow();
        Identifier ring = TikiAssets.ring();
        if (mote == null || bubble == null || spark == null || glow == null || ring == null) {
            return;
        }
        int light = chainLight();
        int deep = chainDeep();
        float mask = widest * 2.0F * unit;
        float turnSeconds = AnimationDirector.chainSeconds(prize);
        for (int tier = 0; tier <= prize.crownTier(); tier++) {
            float since = run.chainSince(tier);
            if (since < 0.0F || since > turnSeconds + PARTICLES_AFTER_SECONDS) {
                continue;
            }
            float turn = Math.min(1.0F, since / turnSeconds);
            float after = Math.max(0.0F, since - turnSeconds);
            float speed = AnimationDirector.turnSpeed(turn);
            float flash = chainFlash(tier);
            float degrees = AnimationDirector.turnDegrees(turn, turns);
            float y = -(tier - (TikiAssets.TIERS - 1) * 0.5F) * step * unit * cp;
            float base = y + step * unit * cp * 0.5F;

            if (!near) {
                whirlLight(ctx, glow, mask, y, degrees, speed, flash, turn, after, alpha, light, deep);
                settleRipple(ctx, ring, mask, base, since, turnSeconds, alpha, light);
            } else if (flash > 0.02F) {
                // The flare at the change, over the mask: the brightest moment hides the skin swapping.
                // A mask that is not changing only gleams.
                float strength = AnimationDirector.chainChangesSkin(prize) ? 0.40F : 0.22F;
                sprite(ctx, glow, 0.0F, y, mask * (0.9F + 0.5F * flash), mask * (0.9F + 0.5F * flash),
                        0.0F, RenderUtil.withAlpha(RenderUtil.lerpColor(light, 0xFFFFFFFF, 0.5F),
                                strength * flash * alpha));
            }
            whirlTrails(ctx, mote, mask, y, degrees, speed, flash, tier, alpha, near, deep);
            whirlParticles(ctx, prize, bubble, spark, mask, y, since, turn, turnSeconds, after, tier,
                    alpha, near, light);
        }
    }

    /** The light behind a turning mask: turning with it, flaring at the change and fading after. */
    private void whirlLight(GuiGraphicsExtractor ctx, Identifier glow, float mask, float y,
                            float degrees, float speed, float flash, float turn, float after,
                            float alpha, int light, int deep) {
        float settled = turn >= 1.0F ? (float) Math.exp(-after * 3.0F) : 0.0F;
        float strength = 0.22F * RenderUtil.clamp01(turn * 5.0F) * (turn < 1.0F ? 1.0F : 0.0F)
                + 0.30F * speed + 0.55F * flash + 0.25F * settled;
        if (strength <= 0.01F) {
            return;
        }
        float size = mask * (1.5F + 1.0F * flash + 0.4F * speed);
        int colour = RenderUtil.lerpColor(deep, light, 0.4F + 0.6F * flash);
        sprite(ctx, glow, 0.0F, y, size, size, (float) Math.toRadians(degrees) * 0.5F,
                RenderUtil.withAlpha(colour, Math.min(0.9F, strength) * alpha));
    }

    /**
     * The whirl: trails of light going round the mask, each a head of light and a tail fading behind
     * it along the circle. Only the half of each trail on this side of the mask is drawn this pass.
     */
    private void whirlTrails(GuiGraphicsExtractor ctx, Identifier mote, float mask, float y,
                             float degrees, float speed, float flash, int tier, float alpha,
                             boolean near, int deep) {
        float strength = Math.min(1.0F, speed * 1.4F + 0.35F * flash);
        if (strength <= 0.02F) {
            return;
        }
        // A little ahead of the mask, the way the air round something spun hard is.
        double head = Math.toRadians(degrees * 1.2F) + tier * 0.7;
        double length = Math.toRadians(35.0F + 120.0F * speed);
        float radius = mask * (0.56F + 0.10F * speed);
        for (int trail = 0; trail < WHIRL_TRAILS; trail++) {
            double start = head + trail * Math.PI * 2.0 / WHIRL_TRAILS;
            // Each trail at its own height on the mask, so the three read as a spiral, not a hoop.
            float lift = mask * 0.16F * (trail - 1);
            for (int m = 0; m < WHIRL_MOTES; m++) {
                float u = m / (float) (WHIRL_MOTES - 1);
                double angle = start - length * u;
                float depth = (float) Math.cos(angle);
                if ((depth > 0.0F) != near) {
                    continue;
                }
                float x = (float) Math.sin(angle) * radius;
                // Seen from under the totem, the near side of a circle round it sits higher.
                float my = y + lift - depth * radius * ORBIT_FLAT;
                float size = mask * 0.12F * (1.0F - 0.65F * u) * (0.7F + 0.3F * speed)
                        * (near ? 1.0F : 0.8F);
                float fade = (float) Math.pow(1.0F - u, 1.6F) * strength * (near ? 1.0F : 0.6F);
                int colour = RenderUtil.lerpColor(0xFFFFFFFF, deep, u);
                sprite(ctx, mote, x, my, size, size, 0.0F, RenderUtil.withAlpha(colour, fade * alpha));
            }
        }
    }

    /**
     * Particles dragged round by a mask as it turns, lagging behind it, spiralling out as it turns and
     * rising away once it has settled - the last of them drifting up past the totem after the whole
     * chain has run. Bubbles on a bubble, glints of gold on a mask, and on a dye drops of it with a
     * glint for every third, which catch the light turning as they go.
     */
    private void whirlParticles(GuiGraphicsExtractor ctx, Prize prize, Identifier bubble,
                                Identifier spark, float mask, float y, float since, float turn,
                                float turnSeconds, float after, int tier, float alpha, boolean near,
                                int light) {
        // Their own slower turn, easing in and out over most of the mask's and drifting on after it.
        float carried = RenderUtil.clamp01(since / (turnSeconds * 1.6F));
        double orbit = Math.toRadians(520.0 * AnimationDirector.chainTurns(prize)
                * (1.0 - Math.cos(Math.PI * carried)) * 0.5) + after * 1.3;
        for (int b = 0; b < WHIRL_BUBBLES; b++) {
            float h1 = hash(b * 17 + tier * 5 + 3);
            float h2 = hash(b * 29 + tier * 11 + 7);
            float h3 = hash(b * 41 + tier * 13 + 1);
            float appear = RenderUtil.easeOutCubic(RenderUtil.clamp01((turn - 0.10F - 0.25F * h1) / 0.20F));
            if (appear <= 0.0F) {
                continue;
            }
            float gone = RenderUtil.clamp01((after - 0.30F - 0.45F * h2) / 0.35F);
            if (gone >= 1.0F) {
                continue;
            }
            double angle = h1 * Math.PI * 2.0 + orbit * (0.85F + 0.3F * h3);
            float depth = (float) Math.cos(angle);
            if ((depth > 0.0F) != near) {
                continue;
            }
            float radius = mask * (0.46F + 0.18F * h2 + 0.22F * RenderUtil.easeOutCubic(turn)
                    + 0.30F * RenderUtil.easeOutCubic(RenderUtil.clamp01(after / PARTICLES_AFTER_SECONDS)));
            float x = (float) Math.sin(angle) * radius
                    + (float) Math.sin(since * (5.0F + 3.0F * h3) + b) * mask * 0.012F;
            float rise = mask * ((h3 - 0.5F) * 0.55F + 0.10F * turn + (0.45F + 0.5F * h1) * after * after);
            float by = y - rise - depth * radius * ORBIT_FLAT;
            float wobble = 1.0F + 0.07F * (float) Math.sin(since * 17.0F + b * 2.1F);
            boolean glint = prize == Prize.MASK || (prize == Prize.AQUAMARINE && b % 3 == 0);
            // A bubble that goes swells a touch as it thins out, rather than shrinking to a point; a
            // glint twinkles and turns.
            float size = mask * (0.055F + 0.075F * h2) * appear * wobble * (1.0F + 0.35F * gone)
                    * (near ? 1.0F : 0.85F);
            float fade = appear * (1.0F - gone) * (near ? 0.95F : 0.6F);
            float rotation = 0.0F;
            if (glint) {
                float twinkle = 0.55F + 0.45F * (float) Math.sin(since * (9.0F + 5.0F * h3) + b * 1.7F);
                size *= 1.5F * twinkle;
                rotation = since * (2.0F + 2.0F * h2) + b;
            }
            int colour = RenderUtil.lerpColor(0xFFFFFFFF, light, 0.35F + 0.3F * h1);
            sprite(ctx, glint ? spark : bubble, x, by, size, size, rotation,
                    RenderUtil.withAlpha(colour, fade * alpha));
        }
    }

    /** A ripple going out flat from a mask's foot as it comes square. */
    private void settleRipple(GuiGraphicsExtractor ctx, Identifier ring, float mask, float base,
                              float since, float turnSeconds, float alpha, int light) {
        float settleAt = 0.80F * turnSeconds;
        float k = (since - settleAt) / 0.65F;
        if (k <= 0.0F || k >= 1.0F) {
            return;
        }
        float e = RenderUtil.easeOutCubic(k);
        float width = mask * (0.7F + 1.5F * e);
        float fade = (1.0F - k) * (1.0F - k);
        sprite(ctx, ring, 0.0F, base, width, width * ORBIT_FLAT * 1.3F, 0.0F,
                RenderUtil.withAlpha(light, 0.65F * fade * alpha));
    }

    /** One texture, centred, scaled to a size and turned. The GUI blit, with the matrix done for you. */
    private void sprite(GuiGraphicsExtractor ctx, Identifier texture, float x, float y, float width,
                        float height, float rotation, int tint) {
        if ((tint >>> 24) < 2 || width <= 0.01F || height <= 0.01F) {
            return;
        }
        int tw = TikiAssets.widthOf(texture);
        int th = TikiAssets.heightOf(texture);
        var pose = ctx.pose();
        pose.pushMatrix();
        pose.translate(x, y);
        if (rotation != 0.0F) {
            pose.rotate(rotation);
        }
        pose.scale(width / tw, height / th);
        ctx.blit(RenderPipelines.GUI_TEXTURED, texture, -tw / 2, -th / 2, 0.0F, 0.0F, tw, th, tw, th,
                tint);
        pose.popMatrix();
    }

    // ------------------------------------------------------- the crown's impact

    /** The colour a Tiki Mask or a Troubled Bubble lands in: the totem's gold, or the bubble's blue. */
    private static int impactLight(AnimationDirector which) {
        return which.prize() == Prize.BUBBLE ? BUBBLE : GILT;
    }

    /**
     * The room, when a Tiki Mask or a Troubled Bubble lands on the fourth mask: the light in it leans
     * toward the totem for a moment and lets go.
     *
     * <p>Asked for 2026-09-17 ("a little bit of impact ... so it feels grand, not as big as the
     * aquamarine dye") and reworked the same day, because the first version was the dye's effect at
     * half size and half size was still far too much: a white flash over the whole screen, light up
     * both edges of the room, shockwaves and a ring of glints thrown off the crown. That is a jackpot,
     * and this is not one - it is a mask landing, and it happens on the great majority of the runs
     * that end in a drop at all.
     *
     * <p>What is left is a wash of the prize's own colour over the room, no white in it and never
     * near solid, up in a tenth of a second and gone inside one. The user: "more subtle ... it should
     * just look clean."
     */
    private void crownImpactRoom(GuiGraphicsExtractor ctx, int w, int h, AnimationDirector which) {
        float time = crownImpactTime(which);
        if (time < 0.0F || time > 1.2F) {
            return;
        }
        float wash = RenderUtil.clamp01(time / 0.09F) * (1.0F - smoothstep(0.12F, 0.95F, time));
        if (wash > 0.01F) {
            ctx.fill(0, 0, w, h,
                    RenderUtil.withAlpha(impactLight(which), 0.10F * wash * which.takeover()));
        }
    }

    /**
     * Behind the crown as a Tiki Mask or a Troubled Bubble lands: its light swelling behind the mask,
     * and a single ring going out of it. The dye sends three, twice as far, and keeps sending them.
     *
     * <p>The ring is thin, stays inside the frame and is gone in half a second. Two of them, reaching
     * six mask widths at nearly full alpha, read as a blast - which is the dye's job.
     */
    private void crownImpactBehind(GuiGraphicsExtractor ctx, float step, float unit, float cp,
                                   float widest, float alpha) {
        float time = crownImpactTime(run);
        Identifier glow = TikiAssets.glow();
        Identifier ring = TikiAssets.ring();
        if (time < 0.0F || time > 0.9F || glow == null || ring == null) {
            return;
        }
        int light = impactLight(run);
        float mask = widest * 2.0F * unit;
        float crownY = -(run.prize().crownTier() - (TikiAssets.TIERS - 1) * 0.5F) * step * unit * cp;
        float burst = 1.0F - RenderUtil.clamp01(time / 0.85F);
        if (burst > 0.01F) {
            float size = mask * (2.4F + 1.6F * RenderUtil.easeOutCubic(RenderUtil.clamp01(time / 0.7F)));
            sprite(ctx, glow, 0.0F, crownY, size, size, time * 0.5F,
                    RenderUtil.withAlpha(light, 0.30F * burst * burst * alpha));
        }
        float life = 0.5F;
        if (time < life) {
            float e = RenderUtil.easeOutCubic(time / life);
            float fade = 1.0F - time / life;
            float size = mask * (0.9F + 2.1F * e);
            sprite(ctx, ring, 0.0F, crownY, size, size * 0.82F, 0.0F,
                    RenderUtil.withAlpha(light, 0.40F * fade * fade * alpha));
        }
    }

    // Nothing is drawn in front of the crown as it lands. There was a ring of fourteen glints thrown
    // out off it, turning as they went; it is the dye's shower in miniature, and a shower of sparks
    // over the carving at the moment the carving is the thing to look at is exactly what "clean" is
    // not (2026-09-17).

    // ------------------------------------------------------------ the jackpot

    /** Seconds since this run's dye landed on its crown, or below zero when it has not. */
    private static float jackpotTime(AnimationDirector which) {
        if (which.prize() != Prize.AQUAMARINE || !which.crowned()) {
            return -1.0F;
        }
        float time = which.crownTime();
        // A skipped run has its clock thrown to the end: nothing of the show is left to draw.
        return time > 50.0F ? -1.0F : time;
    }

    /** The dye's own colour, as a light. */
    private static int dyeLight(AnimationDirector which) {
        int tint = TikiAssets.prizeTint(which.prize());
        return tint == 0 ? 0xFF6FF2E0 : tint;
    }

    /**
     * The room, when the dye lands: the screen goes white-hot and bleeds out through the dye's colour,
     * and the top and bottom of the room glow in it, breathing, for as long as the max win plays.
     */
    private void jackpotRoom(GuiGraphicsExtractor ctx, int w, int h, AnimationDirector which) {
        float time = jackpotTime(which);
        if (time < 0.0F) {
            return;
        }
        float take = which.takeover();
        int dye = dyeLight(which);
        float flash = 1.0F - RenderUtil.clamp01(time / 0.6F);
        if (flash > 0.01F) {
            int colour = RenderUtil.lerpColor(dye, 0xFFFFFFFF, 0.6F * flash);
            ctx.fill(0, 0, w, h, RenderUtil.withAlpha(colour, 0.82F * flash * flash * take));
        }
        float in = RenderUtil.clamp01(time / 0.5F);
        float breathe = 0.72F + 0.28F * (float) Math.sin(time * 3.2F);
        int edge = RenderUtil.withAlpha(dye, 0.36F * in * breathe * take);
        int clear = RenderUtil.withAlpha(dye, 0.0F);
        ctx.fillGradient(0, 0, w, h / 4, edge, clear);
        ctx.fillGradient(0, h - h / 4, w, h, clear, edge);
    }

    /**
     * Behind the totem, on a dye: rays of its light sweeping the room - the halo twice more, far larger
     * and turning against each other - shockwaves off the crown as it lands and a slower one on every
     * bar after, and the far half of the glints circling it.
     */
    private void jackpotBehind(GuiGraphicsExtractor ctx, float step, float unit, float cp,
                               float widest, float alpha) {
        float time = jackpotTime(run);
        if (time < 0.0F) {
            return;
        }
        int dye = dyeLight(run);
        float mask = widest * 2.0F * unit;
        float crownY = -(run.prize().crownTier() - (TikiAssets.TIERS - 1) * 0.5F) * step * unit * cp;
        float in = RenderUtil.easeOutCubic(RenderUtil.clamp01(time / 0.7F));
        var pose = ctx.pose();

        Identifier glow = TikiAssets.glow();
        int gw = TikiAssets.widthOf(glow);
        int gh = TikiAssets.heightOf(glow);
        float rays = mask * (10.5F + 1.2F * (float) Math.sin(time * 1.6F)) * in;
        for (int layer = 0; layer < 2; layer++) {
            float size = layer == 0 ? rays : rays * 0.7F;
            pose.pushMatrix();
            pose.translate(0.0F, crownY);
            pose.rotate(layer == 0 ? -time * 0.33F : time * 0.21F + 0.26F);
            pose.scale(size / gw, size / gh);
            int colour = layer == 0 ? dye : RenderUtil.lerpColor(dye, 0xFFFFFFFF, 0.5F);
            ctx.blit(RenderPipelines.GUI_TEXTURED, glow, -gw / 2, -gh / 2, 0.0F, 0.0F, gw, gh, gw, gh,
                    RenderUtil.withAlpha(colour, (layer == 0 ? 0.42F : 0.30F) * alpha));
            pose.popMatrix();
        }

        Identifier ring = TikiAssets.ring();
        if (ring != null) {
            int rw = TikiAssets.widthOf(ring);
            int rh = TikiAssets.heightOf(ring);
            int ringColour = RenderUtil.lerpColor(dye, 0xFFFFFFFF, 0.35F);
            for (int k = 0; k < 4; k++) {
                float t;
                float life;
                float reach;
                float strength;
                if (k < 3) {
                    // Three off the landing itself, one on the heels of the other.
                    t = time - k * 0.15F;
                    life = 1.15F;
                    reach = 8.0F;
                    strength = 0.95F;
                } else {
                    // Then a slower one every bar while the max win plays.
                    if (time < 1.3F) {
                        continue;
                    }
                    t = (time - 1.3F) % 1.1F;
                    life = 1.1F;
                    reach = 4.8F;
                    strength = 0.45F;
                }
                if (t < 0.0F || t > life) {
                    continue;
                }
                float e = RenderUtil.easeOutCubic(t / life);
                float fade = 1.0F - t / life;
                float size = mask * (0.8F + reach * e);
                pose.pushMatrix();
                pose.translate(0.0F, crownY);
                pose.scale(size / rw, size * 0.82F / rh);
                ctx.blit(RenderPipelines.GUI_TEXTURED, ring, -rw / 2, -rh / 2, 0.0F, 0.0F, rw, rh, rw, rh,
                        RenderUtil.withAlpha(ringColour, strength * fade * fade * alpha));
                pose.popMatrix();
            }
        }
        orbit(ctx, mask, crownY, time, dye, alpha, false);
    }

    /** In front of the totem, on a dye: the near half of the glints circling the crown. */
    private void jackpotFront(GuiGraphicsExtractor ctx, float step, float unit, float cp,
                              float widest, float alpha) {
        float time = jackpotTime(run);
        if (time < 0.0F) {
            return;
        }
        float mask = widest * 2.0F * unit;
        float crownY = -(run.prize().crownTier() - (TikiAssets.TIERS - 1) * 0.5F) * step * unit * cp;
        orbit(ctx, mask, crownY, time, dyeLight(run), alpha, true);
    }

    /**
     * Glints going round the crown in a ring, like light caught in the dye. Seen from below, so the ring
     * is an ellipse: the half nearer the camera is drawn over the mask and the far half behind it.
     */
    private void orbit(GuiGraphicsExtractor ctx, float mask, float crownY, float time, int dye,
                       float alpha, boolean near) {
        Identifier spark = TikiAssets.spark();
        if (spark == null) {
            return;
        }
        int sw = TikiAssets.widthOf(spark);
        int sh = TikiAssets.heightOf(spark);
        float in = RenderUtil.easeOutCubic(RenderUtil.clamp01((time - 0.1F) / 0.6F));
        if (in <= 0.0F) {
            return;
        }
        var pose = ctx.pose();
        int count = 16;
        for (int i = 0; i < count; i++) {
            double angle = i * Math.PI * 2.0 / count + time * 1.05;
            float depth = (float) Math.sin(angle);
            if ((depth > 0.0F) != near) {
                continue;
            }
            float radius = mask * (0.62F + 0.5F * in) * (1.0F + 0.06F * (float) Math.sin(time * 2.3F + i));
            float x = (float) Math.cos(angle) * radius;
            float y = crownY + depth * radius * 0.34F;
            float twinkle = 0.5F + 0.5F * (float) Math.sin(time * 8.0F + i * 1.9F);
            float size = mask * 0.17F * (0.55F + 0.45F * twinkle) * in;
            pose.pushMatrix();
            pose.translate(x, y);
            pose.rotate(time * 2.0F + i);
            pose.scale(size / sw, size / sh);
            int colour = i % 2 == 0 ? 0xFFFFFFFF : RenderUtil.lerpColor(dye, 0xFFFFFFFF, 0.25F);
            ctx.blit(RenderPipelines.GUI_TEXTURED, spark, -sw / 2, -sh / 2, 0.0F, 0.0F, sw, sh, sw, sh,
                    RenderUtil.withAlpha(colour, (0.45F + 0.55F * twinkle) * alpha));
            pose.popMatrix();
        }
    }

    /**
     * Sparkle rising through the whole of this totem's half of the screen on a dye, twinkling, for as
     * long as the max win plays: the air itself full of it. Screen space, so it does not ride the
     * camera as it cranes.
     */
    private void jackpotShower(GuiGraphicsExtractor ctx, float x0, float y0, float w, float h,
                               float alpha) {
        float time = jackpotTime(run);
        Identifier spark = TikiAssets.spark();
        if (time < 0.0F || spark == null) {
            return;
        }
        int sw = TikiAssets.widthOf(spark);
        int sh = TikiAssets.heightOf(spark);
        int dye = dyeLight(run);
        float in = RenderUtil.clamp01((time - 0.15F) / 0.5F);
        if (in <= 0.0F) {
            return;
        }
        var pose = ctx.pose();
        for (int i = 0; i < 46; i++) {
            float speed = h * (0.09F + 0.16F * hash(i * 3 + 101));
            float span = h * 1.15F;
            float travelled = (time * speed + hash(i * 7 + 211) * span) % span;
            float y = y0 + h * 1.05F - travelled;
            float x = x0 + w * (0.04F + 0.92F * hash(i * 11 + 307))
                    + (float) Math.sin(time * 1.4F + i) * w * 0.018F;
            float twinkle = 0.5F + 0.5F * (float) Math.sin(time * (5.0F + 4.0F * hash(i + 401)) + i);
            float size = h * (0.010F + 0.020F * hash(i * 13 + 503)) * (0.6F + 0.4F * twinkle);
            pose.pushMatrix();
            pose.translate(x, y);
            pose.rotate(time * (1.0F + hash(i + 601)) + i);
            pose.scale(size / sw, size / sh);
            int colour = i % 3 == 0 ? 0xFFFFFFFF : RenderUtil.lerpColor(dye, 0xFFFFFFFF, 0.2F);
            ctx.blit(RenderPipelines.GUI_TEXTURED, spark, -sw / 2, -sh / 2, 0.0F, 0.0F, sw, sh, sw, sh,
                    RenderUtil.withAlpha(colour, in * (0.35F + 0.65F * twinkle) * alpha));
            pose.popMatrix();
        }
    }

    /**
     * The ink line: the whole silhouette drawn flat dark, once per direction around a small circle.
     *
     * <p>Texture alpha still applies on every pass, so the line follows the actual painted silhouette
     * - round the outside of the mask, and through every gap between the fronds of a hat layer - and
     * it comes out the same weight on all of them because the offset is in screen space rather than
     * a scale about some centre.
     */
    private void drawOutline(GuiGraphicsExtractor ctx, float alpha, float radius) {
        if (alpha <= 0.004F) {
            return;
        }
        // How far apart two neighbouring copies of the silhouette are, at eight directions and at
        // sixteen. A face whose texels come out narrower than the gap cannot close its own line.
        float coarse = 2.0F * radius * (float) Math.sin(Math.PI / OUTLINE_STEPS);
        float fine = 2.0F * radius * (float) Math.sin(Math.PI / OUTLINE_FINE);
        if (texelPitch.length < faces.size()) {
            texelPitch = new float[faces.size() * 2];
        }
        for (int k = 0; k < faces.size(); k++) {
            texelPitch[k] = texelPitch(faces.get(k));
        }
        var pose = ctx.pose();
        for (int i = 0; i < OUTLINE_FINE; i++) {
            // The even directions are the eight every face is drawn at; the odd ones fill in between
            // for a face turned so far edge on that its texel columns are thinner than the gap.
            boolean between = i % 2 == 1;
            double angle = i * 2.0 * Math.PI / OUTLINE_FINE;
            pose.pushMatrix();
            pose.translate((float) Math.cos(angle) * radius, (float) Math.sin(angle) * radius);
            for (int k = 0; k < faces.size(); k++) {
                ModelProjection.Face face = faces.get(k);
                float pitch = texelPitch[k];
                if (between && pitch >= coarse * SQUASHED) {
                    continue;
                }
                // Per face rather than once for the whole silhouette, because a tier the ending is
                // fading out has to take its outline with it - an ink line left standing round a
                // mask that is no longer there is the shape of the mask, drawn in the dark.
                float faded = alpha * tierAlpha(face.tier) * edgeFade(face);
                if (faded <= 0.004F) {
                    continue;
                }
                blit(ctx, face, RenderUtil.withAlpha(INK, faded));
                float band = 1.0F - smoothstep(fine * BAND_FROM, fine * BAND_TO, pitch);
                if (band > 0.004F) {
                    inkBand(ctx, face, fine * 1.1F, faded * band);
                }
            }
            pose.popMatrix();
        }
    }

    /**
     * How wide one texel of a face comes out on the screen, across whichever way it is narrower.
     *
     * <p>Turning edge on squashes a face across one axis, and every column of its texels with it. The
     * ink is copies of the face pushed out round a circle, and a copy of a column two pixels wide
     * does not reach the copy beside it: the line round a mask side swinging away from you came apart
     * into a comb of loose dark strokes, worst on the hat layer, whose columns have gaps between them
     * (the user, 2026-09-17: "buggy at some corners and edges").
     */
    private static float texelPitch(ModelProjection.Face face) {
        float det = Math.abs(face.ux * face.vy - face.uy * face.vx);
        float u = (float) Math.hypot(face.ux, face.uy);
        float v = (float) Math.hypot(face.vx, face.vy);
        float acrossU = det / Math.max(1.0E-4F, v) / Math.max(1, face.uw);
        float acrossV = det / Math.max(1.0E-4F, u) / Math.max(1, face.vh);
        return Math.min(acrossU, acrossV);
    }

    private static float smoothstep(float from, float to, float value) {
        float t = RenderUtil.clamp01((value - from) / Math.max(1.0E-4F, to - from));
        return t * t * (3.0F - 2.0F * t);
    }

    /**
     * Solid ink over the painted part of a face that is all but edge on, grown across its thin side
     * to at least {@code thickness} pixels, at this pass's offset.
     *
     * <p>Past a certain squash no number of copies closes the line - a face a pixel wide would need a
     * copy every pixel round the circle - so the face's ink stops following its texels and becomes
     * the band they make together. It is what a line drawn round something that thin is anyway, and
     * it fades in as the face turns away rather than switching on.
     */
    private void inkBand(GuiGraphicsExtractor ctx, ModelProjection.Face face, float thickness, float alpha) {
        if (!face.underside && face.ux * face.vy - face.uy * face.vx < 0.0F) {
            // A mirror-image face the GUI culls, so it has never had a line of its own: see blit.
            return;
        }
        float[] box = paintedBox(face);
        if (box == null) {
            return;
        }
        float ux = face.ux * SEAM_BLEED;
        float uy = face.uy * SEAM_BLEED;
        float vx = face.vx * SEAM_BLEED;
        float vy = face.vy * SEAM_BLEED;
        float ox = face.ox - (ux - face.ux) * 0.5F - (vx - face.vx) * 0.5F;
        float oy = face.oy - (uy - face.uy) * 0.5F - (vy - face.vy) * 0.5F;

        // The painted rectangle, in the face's own frame.
        float bx = ox + ux * box[0] + vx * box[1];
        float by = oy + uy * box[0] + vy * box[1];
        float ax = ux * (box[2] - box[0]);
        float ay = uy * (box[2] - box[0]);
        float cx = vx * (box[3] - box[1]);
        float cy = vy * (box[3] - box[1]);

        // Grown straight out from each long edge, never along it: pushing a sliver out along its own
        // u edge would stretch a spike off its corner.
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
        det = ax * cy - ay * cx;
        if (Math.abs(det) < 1.0E-4F) {
            return;
        }
        if (det < 0.0F) {
            // Wound the way the GUI culls: the same rectangle from its other end.
            bx += ax;
            by += ay;
            ax = -ax;
            ay = -ay;
        }
        var pose = ctx.pose();
        pose.pushMatrix();
        pose.mul(new Matrix3x2f().set(ax, ay, cx, cy, bx, by));
        ctx.fill(0, 0, 1, 1, RenderUtil.withAlpha(INK, alpha * box[4]));
        pose.popMatrix();
    }

    /** The Santa hat's texture is 32 x 32 ({@link com.butcher.render.model.SantaHatMesh}). */
    private static final int HAT_TEX = 32;
    private static java.awt.image.BufferedImage hatImage;

    /**
     * Where a face's skin is painted inside its rectangle: {u0, v0, u1, v1} as fractions of it, and
     * the most opaque texel in it - or null when nothing is. Worked out once per skin and rectangle.
     */
    private float[] paintedBox(ModelProjection.Face face) {
        if (face.hat && hatImage == null) {
            hatImage = com.butcher.render.art.ChristmasArt.santaHat();
        }
        java.awt.image.BufferedImage image = face.hat ? hatImage : TikiAssets.imageOf(skinFor(face));
        if (image == null) {
            image = TikiAssets.model(face.tier).skin();
        }
        if (image == null) {
            return null;
        }
        if (painted.size() > 32) {
            // Only ever a handful of skins; a reload of the art leaves the old ones behind.
            painted.clear();
        }
        java.util.Map<Long, float[]> boxes = painted.computeIfAbsent(image, k -> new java.util.HashMap<>());
        long key = ((long) (face.u0 & 0xFFFF) << 48) | ((long) (face.v0 & 0xFFFF) << 32)
                | ((long) (face.uw & 0xFFFF) << 16) | (face.vh & 0xFFFF);
        float[] box = boxes.get(key);
        if (box == null) {
            box = measurePainted(image, face.u0, face.v0, face.uw, face.vh);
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

    /**
     * The halo behind the crown once it has landed.
     *
     * <p>Only ever drawn on a real drop, because the crown cannot land without one. It fades up with
     * the mask, breathes, and turns slowly so the rays sweep.
     *
     * <p>Two things about it belong to the prize rather than to the totem: how big it opens, which is
     * how much the ending is worth, and what colour it is - a dye lights the room in its own colour
     * and everything else is lit gold.
     */
    private void drawWinGlow(GuiGraphicsExtractor ctx, float step, float unit, float cp,
                             float widest, float alpha) {
        int crown = run.prize().crownTier();
        if (run.scareShown()) {
            // From the moment the face appears, not from when the mask settles.
            scareGlow(ctx, step, unit, cp, widest, alpha, crown);
            return;
        }
        Reel top = run.reels()[crown];
        if (!top.showsMask()) {
            return;
        }
        float celebration = run.prize().celebration();
        float strength = top.landFlash() * alpha * celebration;
        if (strength <= 0.01F) {
            return;
        }

        double seconds = System.currentTimeMillis() / 1000.0;
        float breathe = 0.88F + 0.12F * (float) Math.sin(seconds * 2.1);

        Identifier texture = TikiAssets.glow();
        int tw = TikiAssets.widthOf(texture);
        int th = TikiAssets.heightOf(texture);

        // Smaller as well as dimmer on a lesser prize: a halo the size of the full one at half the
        // brightness reads as a payout that failed to arrive rather than as a smaller payout.
        float spread = GLOW_SPREAD * (0.62F + 0.38F * celebration);
        float size = widest * 2.0F * unit * spread * breathe;
        // The crown's centre, in the same space the faces are drawn in.
        float topY = -(crown - (TikiAssets.TIERS - 1) * 0.5F) * step * unit * cp;

        var pose = ctx.pose();
        pose.pushMatrix();
        pose.translate(0.0F, topY);
        pose.rotate((float) (seconds * 0.15));
        pose.scale(size / tw, size / th);
        ctx.blit(RenderPipelines.GUI_TEXTURED, texture, -tw / 2, -th / 2, 0.0F, 0.0F,
                tw, th, tw, th, RenderUtil.withAlpha(light(), strength * 0.85F));
        pose.popMatrix();
    }

    /**
     * Red light behind the whole totem instead of a golden halo: one at the face, one behind the
     * middle of the stack, big enough between them that nothing of the totem is out of it.
     */
    private void scareGlow(GuiGraphicsExtractor ctx, float step, float unit, float cp, float widest,
                           float alpha, int crown) {
        float strength = alpha * scarePulse(run.scareTime());
        if (strength <= 0.01F) {
            return;
        }
        Identifier texture = TikiAssets.glow();
        int tw = TikiAssets.widthOf(texture);
        int th = TikiAssets.heightOf(texture);
        float faceY = -(crown - (TikiAssets.TIERS - 1) * 0.5F) * step * unit * cp;
        float faceSize = widest * 2.0F * unit * GLOW_SPREAD * 1.25F;
        float stackSize = step * TikiAssets.TIERS * unit * cp * 2.2F;
        var pose = ctx.pose();
        for (int i = 0; i < 2; i++) {
            float size = i == 0 ? stackSize : faceSize;
            pose.pushMatrix();
            pose.translate(0.0F, i == 0 ? 0.0F : faceY);
            pose.scale(size / tw, size / th);
            ctx.blit(RenderPipelines.GUI_TEXTURED, texture, -tw / 2, -th / 2, 0.0F, 0.0F,
                    tw, th, tw, th, RenderUtil.withAlpha(SCARE_RED, strength * (i == 0 ? 0.55F : 0.9F)));
            pose.popMatrix();
        }
    }

    private void draw(GuiGraphicsExtractor ctx, ModelProjection.Face face, float alpha) {
        if (face.hat) {
            drawHat(ctx, face, alpha);
            return;
        }
        Reel reel = run.reels()[face.tier];
        float faded = alpha * tierAlpha(face.tier) * edgeFade(face);
        if (faded <= 0.004F) {
            return;
        }
        int lit = light();
        float bright = face.brightness;

        // Cel shading with only a light level is flat grey paint. Tinting warm where the key reaches
        // and cool where it does not is what puts the light back in it. The tint reads the
        // *unquantised* light: the level it is drawn at steps, but the colour a face turns as it
        // rotates away should not, or the mask changes hue in jumps on the way round.
        float warmth = face.tone;
        int colour = RenderUtil.lerpColor(COOL, WARM, warmth * warmth);
        if (face.interior) {
            colour = RenderUtil.lerpColor(colour, COOL, 0.5F);
        }

        if (face.front && reel.showsMask()) {
            // A landed mask breathes a warm glow.
            float pulse = 0.6F + 0.4F * (float) Math.sin(System.currentTimeMillis() / 300.0);
            bright *= 1.0F + 0.25F * reel.landFlash() * pulse;
            if (face.tier == run.prize().crownTier()) {
                // The one that means you actually got it. Gilded, not just lit - and gilded in the
                // prize's own colour when it has one, so the crown and the halo behind it agree.
                colour = RenderUtil.lerpColor(colour, lit, 0.45F * reel.landFlash());
                bright *= 1.0F + 0.22F * reel.landFlash() * pulse;
            } else if (face.tier == run.extraTier()) {
                // A Bobbin' Scriptures on the way up to the real crown: gilded too, a little less.
                colour = RenderUtil.lerpColor(colour, lit, 0.30F * reel.landFlash());
                bright *= 1.0F + 0.15F * reel.landFlash() * pulse;
            }
        }

        // The holy pulse: a band of light sweeping up the whole totem once the top mask has landed,
        // over and over. Every tier is lit by it in turn, so it reads as one thing running through
        // the totem rather than four masks flashing - and it carries the gold with it, so the
        // carving is gilded as the light passes rather than just being brightened.
        float pulse = holyPulse(face.tier);
        if (pulse > 0.0F) {
            colour = RenderUtil.lerpColor(colour, lit, Math.min(0.75F, pulse));
            bright *= 1.0F + pulse;
        }

        // The turn chain: its light catching the mask as it turns - more the faster it goes, and most
        // as its back goes past and the skin changes - and once it has changed a faint shimmer running
        // over it, so the whole stack reads as bubbles or dye rather than as masks painted over. A
        // Tiki Mask's turn is lit gold, and is still a mask when it settles.
        float turn = run.chainTurn(face.tier);
        if (turn > 0.0F && turn < 1.0F) {
            float changeFlash = chainFlash(face.tier);
            float sheen = AnimationDirector.turnSpeed(turn);
            float reach = AnimationDirector.chainChangesSkin(run.prize()) ? 1.0F : 0.6F;
            colour = RenderUtil.lerpColor(colour, chainLight(),
                    Math.min(0.9F, (0.30F * sheen + 0.75F * changeFlash) * reach));
            bright *= 1.0F + (0.25F * sheen + 0.85F * changeFlash) * reach;
        }
        if (run.chainChanged(face.tier)) {
            float shimmer = 0.5F + 0.5F * (float) Math.sin(run.crownTime() * 3.0F + face.tier * 1.3F);
            float settle = turn >= 1.0F ? 1.0F : RenderUtil.clamp01((turn - 0.8F) / 0.2F);
            colour = RenderUtil.lerpColor(colour, chainLight(), (0.10F + 0.10F * shimmer) * settle);
        }

        // The scare's pulse is not a band climbing the totem. It is the whole of it, every tier at
        // once, flooding red on the heartbeat - and dimmed back a little once the words are up.
        if (run.scareShown()) {
            float time = run.scareTime();
            float red = scarePulse(time);
            colour = RenderUtil.lerpColor(colour, SCARE_RED, Math.min(0.85F, 0.35F + 0.5F * red));
            bright *= (0.80F + 0.75F * red) * (1.0F - 0.30F * scareTextShift(time));
            if (face.tier < run.prize().crownTier()) {
                // The masks under it sink into the dark, until only the face is lit.
                bright *= 1.0F - 0.62F * RenderUtil.clamp01((time - 0.6F) / 1.6F);
            }
        }

        int tint = RenderUtil.withAlpha(RenderUtil.shade(colour, bright), faded);
        float morph = run.chainMorph(face.tier);
        Identifier changedSkin = morph > 0.0F && morph < 1.0F ? TikiAssets.prizeSkin(run.prize()) : null;
        if (changedSkin != null) {
            // Wood into the prize, while the mask's back is to you and it is turning its fastest. Each
            // skin holds full strength through the middle of the change, so the mask is never half
            // see-through as it goes.
            blit(ctx, face, carvedSkin(face), RenderUtil.withAlpha(tint, Math.min(1.0F, 2.0F * (1.0F - morph))));
            blit(ctx, face, changedSkin, RenderUtil.withAlpha(tint, Math.min(1.0F, 2.0F * morph)));
            return;
        }
        float bare = face.underside ? bareBottom(face.tier) : 0.0F;
        Identifier plain = bare > 0.0F ? TikiAssets.bareBottomSkin(face.tier) : null;
        if (plain != null) {
            // The lip round the front of the bottom going to plain wood under a bare face: over the lip
            // while it goes, and on its own once it has.
            if (bare < 1.0F) {
                blit(ctx, face, tint);
            }
            blit(ctx, face, plain, RenderUtil.withAlpha(tint, bare));
            return;
        }
        blit(ctx, face, tint);
    }

    /**
     * How far past the corner a bare mask's turn has to be before its bottom has lost the lip, in degrees.
     *
     * <p>Every skin runs its carving's lip one row round the front of its bottom, and on a mask that came
     * up bare that row was a stripe of colour under plain wood (the user, 2026-09-19: "remove the orange
     * stripe from the bottom of the purple mask when it has failed, replace it with the normal wooden
     * bottom"). It cannot simply be left off a mask that is going to come up bare: the outcome is rolled
     * before the mask turns, and the foot's bottom - with that front edge along the far side of it - is on
     * screen the whole time, so a missing stripe would say "bare" before the mask did. It goes once the
     * bare face is coming round the corner, which is the moment the mask says so itself.
     */
    private static final float BARE_BOTTOM_DEGREES = 30.0F;

    /** 0 while a mask's bottom still carries its lip, 1 once it is plain wood; only ever for a bare mask. */
    private float bareBottom(int tier) {
        Reel reel = run.reels()[tier];
        if (!reel.blanked() || reel.state() == Reel.State.WAITING) {
            return 0.0F;
        }
        float corner = ReelProfile.TOTAL_DEGREES - ReelProfile.CORNER_DEGREES;
        return smoothstep(corner, corner + BARE_BOTTOM_DEGREES, reel.angle());
    }

    /**
     * How hard the holy pulse is lighting one tier right now.
     *
     * <p>Runs only once the crown is up, which is only ever on a real drop. A narrow band travels
     * from the foot of the totem to the crown roughly twice a second and each tier catches it as it
     * passes, so the light is seen to climb - a bright flash on every tier at once would read as the
     * screen blinking rather than as something moving through the carving.
     *
     * <p>It runs the height of the totem the prize built rather than the height of four masks, so on
     * a crown lower down the band arrives sooner and stops there. And it is dimmer for a smaller
     * ending, along with everything else the ending is made of.
     */
    private float holyPulse(int tier) {
        int crown = run.prize().crownTier();
        if (tier > crown || !run.reels()[crown].showsMask()) {
            return 0.0F;
        }
        float strength = run.reels()[crown].landFlash() * run.prize().celebration();
        if (strength <= 0.01F) {
            return 0.0F;
        }
        float t = (System.currentTimeMillis() % 1600L) / 1600.0F;
        // The band starts below the totem and finishes above it, so no tier is missed at either end.
        float head = t * (crown + 2.4F) - 0.7F;
        float distance = Math.abs(tier - head);
        if (distance > 0.9F) {
            return 0.0F;
        }
        float band = 1.0F - distance / 0.9F;
        return 0.85F * strength * band * band;
    }

    /**
     * The skin one face samples.
     *
     * <p>The tier's own, with one exception: on a drop that is not a Tiki Mask the <em>carved face</em>
     * of the crown - and only that face - reads the prize's skin instead. Every one of these models is
     * the same geometry, so the same texture rectangle in the prize's skin is the prize's own front,
     * and swapping the texture is the whole of it. A Troubled Bubble and an Aquamarine Dye are carved
     * into the fourth mask, a Bobbin' Scriptures into the third, and nothing else about the totem
     * changes for any of them.
     *
     * <p><b>It has to be the face and not the model.</b> Standing the prize itself up there looks
     * better as an object and gives the game away: the crown is on screen while the mask below it is
     * still turning, and a shape that is not a mask where carved wood should be is legible from
     * across the room. The one rule the animation has is that nothing tells you the answer before the
     * mask does, and a prize that could be read off the crown a turn early breaks it worse than a
     * blank face ever could.
     *
     * <p>Which is also how a mask that did not land already works - it borrows the rectangle from the
     * back of its own skull - so this is the same mechanism pointed at a different file.
     */
    private Identifier skinFor(ModelProjection.Face face) {
        if (face.hat) {
            return hatTexture();
        }
        if (run.scare() && face.front && face.tier == run.prize().crownTier()) {
            // The fourth mask was never a mask.
            Identifier scary = TikiAssets.scarySkin();
            if (scary != null) {
                return scary;
            }
        }
        if (run.chainChanged(face.tier)) {
            // The chain has changed this mask: it is the prize all over, not just a face.
            Identifier changed = TikiAssets.prizeSkin(run.prize());
            if (changed != null) {
                return changed;
            }
        }
        return carvedSkin(face);
    }

    /**
     * The skin a face reads before a turn chain changes it: the tier's own, or the prize's carved face.
     *
     * <p>On a Troubled Bubble or an Aquamarine Dye the crown is the prize all over once it has landed -
     * its sides, back, top and bottom as well as its face - so when it turns in the chain it is the
     * bubble or the dye going round, not a tiki with a new face on it (asked for 2026-09-15). Not a
     * moment before it lands: until then only the carving may say what it is, and a landed mask is
     * square to the camera, so nothing but its face and its underside is in view as the rest changes.
     */
    private Identifier carvedSkin(ModelProjection.Face face) {
        Prize prize = run.prize();
        if (face.tier == prize.crownTier() && AnimationDirector.chainChangesSkin(prize)
                && run.reels()[face.tier].showsMask()) {
            Identifier whole = TikiAssets.prizeSkin(prize);
            if (whole != null) {
                return whole;
            }
        }
        if (face.front && face.tier == prize.crownTier()) {
            Identifier carved = TikiAssets.prizeSkin(prize);
            if (carved != null) {
                return carved;
            }
        }
        if (face.front && face.tier == run.extraTier()) {
            // A Bobbin' Scriptures that dropped with something better is carved into its own crown - the
            // third mask - on the way up, and the fourth turns for the real one (2026-09-21).
            Identifier carved = TikiAssets.prizeSkin(run.extra());
            if (carved != null) {
                return carved;
            }
        }
        return TikiAssets.skin(face.tier);
    }

    /** One face, one blit, with the affine that maps its texture rectangle onto the screen. */
    private void blit(GuiGraphicsExtractor ctx, ModelProjection.Face face, int tint) {
        blit(ctx, face, skinFor(face), tint);
    }

    /**
     * Scratch for {@link #blit}. The pose stack reads the matrix and keeps nothing, so one is enough
     * for the whole frame - and a frame is several hundred blits, most of them the ink.
     */
    private final Matrix3x2f blitMatrix = new Matrix3x2f();

    /** One face from a given skin. */
    private void blit(GuiGraphicsExtractor ctx, ModelProjection.Face face, Identifier texture, int tint) {
        int texW = face.hat ? HAT_TEX : TikiAssets.widthOf(texture);
        int texH = face.hat ? HAT_TEX : TikiAssets.heightOf(texture);

        float ux = face.ux * SEAM_BLEED;
        float uy = face.uy * SEAM_BLEED;
        float vx = face.vx * SEAM_BLEED;
        float vy = face.vy * SEAM_BLEED;
        float ox = face.ox - (ux - face.ux) * 0.5F - (vx - face.vx) * 0.5F;
        float oy = face.oy - (uy - face.uy) * 0.5F - (vy - face.vy) * 0.5F;

        var pose = ctx.pose();
        pose.pushMatrix();
        if (face.underside && ux * vy - uy * vx < 0.0F) {
            // The bottom of a mask - the head's own underside, and the cap across it - lands on the
            // screen mirror-image from below, and the GUI culls a quad whose winding a mirror has
            // reversed, so it was never drawn in the game, only in the offline renders. Drawn the
            // other way round instead: the matrix starts from the far end of the face's u edge and
            // runs back, and the texture is read back from the other end with it, so the picture is
            // the same and the winding is not reversed. Only the bottom: every other mirror-image
            // face - the inside walls of the hat - stays culled, as it always was in game.
            pose.mul(blitMatrix.set(
                    -ux / face.uw, -uy / face.uw,
                    vx / face.vh, vy / face.vh,
                    ox + ux, oy + uy));
            ctx.blit(RenderPipelines.GUI_TEXTURED, texture, 0, 0, face.u0 + face.uw, face.v0,
                    face.uw, face.vh, -face.uw, face.vh, texW, texH, tint);
        } else {
            // Columns of the affine are the screen images of the source rectangle edge vectors.
            pose.mul(blitMatrix.set(
                    ux / face.uw, uy / face.uw,
                    vx / face.vh, vy / face.vh,
                    ox, oy));
            ctx.blit(RenderPipelines.GUI_TEXTURED, texture, 0, 0,
                    face.u0, face.v0, face.uw, face.vh, texW, texH, tint);
        }
        pose.popMatrix();
    }
}
