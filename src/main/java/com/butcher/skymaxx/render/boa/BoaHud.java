package com.butcher.skymaxx.render.boa;

import com.butcher.skymaxx.SkyMaxx;
import com.butcher.skymaxx.audio.AudioDirector;
import com.butcher.skymaxx.boa.BoaDirector;
import com.butcher.skymaxx.config.TikiConfig;
import com.mojang.blaze3d.pipeline.RenderPipeline;
import com.mojang.blaze3d.textures.GpuSampler;
import com.mojang.blaze3d.textures.GpuTextureView;
import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.navigation.ScreenRectangle;
import net.minecraft.client.gui.render.TextureSetup;
import net.minecraft.client.renderer.RenderPipelines;
import net.minecraft.client.renderer.texture.AbstractTexture;
import net.minecraft.client.renderer.state.gui.GuiElementRenderState;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import org.joml.Matrix3x2f;
import org.joml.Matrix3x2fc;

/**
 * Draws the Titanoboa run, and owns its clock.
 *
 * <p>Called from the head of the HUD pass exactly the way the totem is, and for the same reason:
 * returning true there cancels the rest of the HUD outright, so no scoreboard, timer or drop popup
 * from any mod draws over the run. Every frame it also asks the one question the whole mod asks
 * about silence, so the game stays muted from the pre-roll to the last of the stamp.
 *
 * <p>The picture itself is composed by {@link BoaScene} into a list of quads, fills and text, and
 * this plays the list back through the GUI - the same list {@code tools/RenderBoa.java} plays back
 * into a PNG.
 */
public class BoaHud {

    private final TikiConfig cfg;
    private final BoaDirector director;
    private final BoaStamp stamp;
    private final AudioDirector audio;

    private BoaScene scene;
    /** The second scope's composer, when two Titanoboas are being shot at once. */
    private BoaScene secondScene;
    private final BoaDrawList list = new BoaDrawList();

    /**
     * The shape each of two scopes is composed at, width over height. A run is laid out for a whole
     * screen, and half of a wide screen is nearly square - composed at that, the lens nearly touches
     * both sides and the ammo counter sits on it. This is the shape at which each scope, its strip of
     * segments and its counter all fit in their half with room between the two.
     */
    private static final float HALF_ASPECT = 1.25F;
    private final BoaDrawList stampList = new BoaDrawList();
    private final Matrix3x2f matrix = new Matrix3x2f();

    /** True once this frame's clock has been driven, so it is never driven twice. */
    private boolean drivenThisFrame;

    /** Set when the run held the screen this frame and drew all of itself before the HUD. */
    private boolean ownedAtHead;

    /** True inside a pass, so a re-entrant one cannot tear the draw list. See the totem. */
    private boolean drawing;

    public BoaHud(TikiConfig cfg, BoaDirector director, BoaStamp stamp, AudioDirector audio) {
        this.cfg = cfg;
        this.director = director;
        this.stamp = stamp;
        this.audio = audio;
    }

    /** @return true when the run owns the screen and the rest of the HUD should be skipped */
    public boolean renderBeneathHud(GuiGraphicsExtractor ctx, DeltaTracker delta) {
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
        // A hitch or a paused client must not fast-forward the run.
        float dt = Math.min(delta.getRealtimeDeltaTicks() / 20.0F, 0.1F);
        drivenThisFrame = true;
        director.update(dt);
        stamp.update(dt);
        audio.setMuted(SkyMaxx.gameShouldBeSilent());

        // Built on the first frame in a world rather than on the first kill, like the totem's: the
        // models and every generated image take a moment, and the one moment that must not stutter
        // is the chamber swinging in.
        if (!BoaAssets.ready()) {
            BoaAssets.init();
            if (!BoaAssets.ready()) {
                return false;
            }
        }
        if (!director.owningScreen()) {
            // Nothing of the run is up: the corner view is let go by whichever cutscene closes (ButcherClient).
            return false;
        }
        BoaDirector second = director.second();
        float shown = Math.max(director.takeover(), second != null ? second.takeover() : 0.0F);
        if (shown > 0.004F) {
            if (scene == null) {
                scene = new BoaScene(BoaAssets.art());
            }
            ctx.nextStratum();
            // One blur per frame, and asking twice is fatal - see GuiRenderStateMixin.
            com.butcher.render.BlurClaim.blur(ctx);
            // One run on screen - including while a second one waits, unseen, for the first's scope: one
            // chamber is ever loaded (2026-09-22) - is drawn the ordinary way.
            boolean pairOnScreen = second != null && second.takeover() > 0.004F;
            if (!pairOnScreen && director.split() <= 0.001F) {
                scene.build(director, ctx.guiWidth(), ctx.guiHeight(), cfg.boaScrimStrength, list);
                replay(ctx, list);
            } else {
                drawPair(ctx, second);
            }
            // The game, small, in its corner (Butcher's gameplay window, on its own setting): grows out of it with
            // the run and shrinks back into it as the run hands the screen back.
            com.butcher.render.GameplayView.draw(ctx, shown, 0xFF3FA36B);
        }
        if (stamp.visible() && BoaAssets.ready()) {
            ctx.nextStratum();
            stamp.build(stampList, BoaAssets.art(), ctx.guiWidth(), ctx.guiHeight());
            replay(ctx, stampList);
        }
        return true;
    }

    /** After the HUD: the stamp over live gameplay, and the clock if the head hook never ran. */
    public void renderAboveHud(GuiGraphicsExtractor ctx, DeltaTracker delta) {
        // Everything, the stamp included, was drawn before the HUD when the run held the screen. The rest
        // of the HUD only runs under it now to fade out - see HudFilter.
        boolean alreadyDrawn = ownedAtHead;
        ownedAtHead = false;
        if (!drivenThisFrame) {
            alreadyDrawn = renderBeneathHud(ctx, delta);
        }
        drivenThisFrame = false;
        if (!alreadyDrawn && stamp.visible() && BoaAssets.ready()) {
            ctx.nextStratum();
            stamp.build(stampList, BoaAssets.art(), ctx.guiWidth(), ctx.guiHeight());
            replay(ctx, stampList);
        }
    }

    /**
     * Two Titanoboas at once (2026-09-21): two plain scopes side by side, each composed on its own and
     * cut to its own half of the screen, so nothing of one - its bayou, the black round its lens, its
     * reveal - can ever stand over the other.
     *
     * <p>The first slides from the whole screen into the left half as the second comes up in the right,
     * and the one left going slides back to the middle when the other leaves. Behind both is one ground:
     * the usual darkening while the first still has the screen to itself, going to black as it splits,
     * so the two scopes stand on nothing rather than on two boxes over a dim world.
     *
     * <h2>Why each scope is a stratum of its own</h2>
     *
     * <p>The double used to drop the frame rate through the floor (the user, 2026-09-22: "remove the insane
     * fps lag"). Minecraft files every GUI element it is handed into a layer, and to find the layer it
     * walks down from the top one testing the new element against every element already there until one
     * overlaps it ({@code GuiRenderState.navigateToAboveHighestElementWithIntersectingBounds}). Inside one
     * scope that search stops almost at once - everything in a lens overlaps the thing drawn just before
     * it - but the second scope's elements overlap nothing of the first's, so each of its several hundred
     * was tested against every one of the first's: hundreds of thousands of rectangle tests a frame, on
     * top of drawing two scenes. A new stratum is a new stack of layers that the search never leaves, so
     * each scope is now only ever tested against itself. Strata are drawn in order and the two halves do
     * not overlap, so the picture is the same.
     *
     * @param second the second run, or null once it has gone and the first is still sliding back
     */
    private void drawPair(GuiGraphicsExtractor ctx, BoaDirector second) {
        if (secondScene == null) {
            secondScene = new BoaScene(BoaAssets.art());
        }
        int w = ctx.guiWidth();
        int h = ctx.guiHeight();
        float firstSplit = smooth(director.split());
        float secondSplit = second != null ? smooth(second.split()) : 0.0F;
        // The ground goes to black well before the slide is over: while it is still half the scrim, the
        // edges of the black round each lens stand out against it as boxes.
        float pair = Math.min(1.0F, 2.5F * Math.max(firstSplit, secondSplit));
        float take = Math.max(director.takeover(), second != null ? second.takeover() : 0.0F);
        float ground = (0.93F * cfg.boaScrimStrength) + (1.0F - 0.93F * cfg.boaScrimStrength) * pair;
        int alpha = (int) (Math.max(0.0F, Math.min(1.0F, ground * take)) * 255.0F);
        int shade = (int) (12 * (1.0F - pair));
        ctx.fill(0, 0, w, h, (alpha << 24) | ((shade / 2) << 16) | (shade << 8) | shade);
        // Christmas (Butcher's): snow behind the scopes.
        com.butcher.render.SnowLayer.screen(ctx, "boa", w, h, System.currentTimeMillis(), Math.min(1.0F, take));

        // The one leaving first, the one still going over it.
        BoaDirector[] order = second != null && playing(director) && !playing(second)
                ? new BoaDirector[]{second, director} : new BoaDirector[]{director, second};
        for (BoaDirector run : order) {
            if (run == null || run.takeover() <= 0.004F) {
                continue;
            }
            float e = run == director ? firstSplit : secondSplit;
            float halfW = w * 0.5F;
            float halfH = Math.min(h, halfW / HALF_ASPECT);
            float x = lerp(0.0F, run.isSecond() ? halfW : 0.0F, e);
            float y = lerp(0.0F, (h - halfH) * 0.5F, e);
            float vw = lerp(w, halfW, e);
            float vh = lerp(h, halfH, e);
            // The second comes up as the first makes room for it - once the first has mostly slid out of the
            // way, so the second's black surround is never laid half-seen over the first's lens.
            float fade = run.isSecond() && playing(director) ? secondFade(firstSplit) : 1.0F;
            BoaScene composer = run == director ? scene : secondScene;
            composer.build(run, vw, vh, 0.0F, list, e);
            if (fade < 0.999F) {
                list.alpha(1.0F);
                fadeList(list, fade);
            }
            int x0 = Math.round(x);
            int y0 = Math.round(y);
            // A stratum of its own for each scope: see the note above. Without it the frame rate fell apart.
            ctx.nextStratum();
            ctx.enableScissor(x0, y0, Math.round(x + vw), Math.round(y + vh));
            var pose = ctx.pose();
            pose.pushMatrix();
            pose.translate(x, y);
            try {
                replay(ctx, list);
            } finally {
                pose.popMatrix();
                ctx.disableScissor();
            }
        }
    }

    /** Multiplies the alpha of everything already in a composed frame. */
    private static void fadeList(BoaDrawList frame, float mul) {
        for (int i = 0; i < frame.size(); i++) {
            BoaDrawList.Op op = frame.get(i);
            int a = (int) (((op.argb >>> 24) & 0xFF) * Math.max(0.0F, Math.min(1.0F, mul)));
            op.argb = (a << 24) | (op.argb & 0x00FFFFFF);
        }
    }

    /** True while a run is on screen doing something, rather than leaving it. */
    private static boolean playing(BoaDirector run) {
        return run.phase() != BoaDirector.Phase.IDLE && run.phase() != BoaDirector.Phase.RELEASING;
    }

    /** How much of the second scope shows as the first slides over: none until it is half way, then all of it. */
    public static float secondFade(float firstSplit) {
        return smooth((firstSplit - 0.45F) / 0.55F);
    }

    private static float smooth(float t) {
        t = Math.max(0.0F, Math.min(1.0F, t));
        return t * t * (3.0F - 2.0F * t);
    }

    private static float lerp(float a, float b, float t) {
        return a + (b - a) * t;
    }

    /** Plays a composed frame back through the GUI, in order. */
    private void replay(GuiGraphicsExtractor ctx, BoaDrawList frame) {
        BoaArtSet art = BoaAssets.art();
        Font font = Minecraft.getInstance().font;
        var pose = ctx.pose();
        // One copy of the pose for every shape in the frame. They are handed to the GUI to keep until
        // it renders, so it has to be a copy and it has to stay untouched - but it is the same pose for
        // all of them, and there are several hundred a frame.
        Matrix3x2fc shared = null;
        for (int i = 0; i < frame.size(); i++) {
            BoaDrawList.Op op = frame.get(i);
            switch (op.kind) {
                case QUAD -> {
                    Identifier id = BoaAssets.id(op.tex);
                    if (id == null) {
                        continue;
                    }
                    matrix.set(op.m00, op.m01, op.m10, op.m11, op.m20, op.m21);
                    pose.pushMatrix();
                    pose.mul(matrix);
                    ctx.blit(RenderPipelines.GUI_TEXTURED, id, 0, 0, op.u0, op.v0, op.uw, op.vh,
                            art.width(op.tex), art.height(op.tex), op.argb);
                    pose.popMatrix();
                }
                case FILL -> ctx.fill(Math.round(op.x0), Math.round(op.y0), Math.round(op.x1),
                        Math.round(op.y1), op.argb);
                case TEX_POLY -> {
                    Identifier id = BoaAssets.id(op.tex);
                    if (id == null) {
                        continue;
                    }
                    if (shared == null) {
                        shared = new Matrix3x2f(pose);
                    }
                    AbstractTexture texture = Minecraft.getInstance().getTextureManager().getTexture(id);
                    ctx.guiRenderState.addGuiElement(TexturedShape.of(shared, op,
                            art.width(op.tex), art.height(op.tex), texture, ctx.scissorStack.peek()));
                }
                case POLY -> {
                    if (shared == null) {
                        shared = new Matrix3x2f(pose);
                    }
                    ctx.guiRenderState.addGuiElement(FlatShape.of(shared, op, ctx.scissorStack.peek()));
                }
                case TEXT -> {
                    pose.pushMatrix();
                    pose.translate(op.x0, op.y0);
                    pose.scale(op.scale, op.scale);
                    Component text = Component.literal(op.text);
                    // No vanilla drop shadow. The scene lays its own ink shadow under every label,
                    // and the game's shadow on top of it put two dark copies a fraction of a pixel
                    // apart round each letter - which at a scale like 2.3 is a ragged fringe of black
                    // pixels rather than a shadow.
                    int x = op.centered ? -font.width(text) / 2 : 0;
                    ctx.text(font, text, x, 0, op.argb, false);
                    pose.popMatrix();
                }
            }
        }
    }

    /**
     * A four-cornered piece of a textured quad: a segment's face cut off at the waterline.
     *
     * <p>The GUI's own blit is an axis-aligned rectangle under a pose, which cannot be a piece of a
     * turned face, so this hands it the four corners and the texel under each of them. The texel is
     * found by running the face's own affine backwards, so a piece carries exactly the texels it
     * carried whole - see {@link BoaScene}.
     */
    private record TexturedShape(Matrix3x2fc pose, float[] xs, float[] ys, float[] us, float[] vs,
                                 int argb, GpuTextureView view, GpuSampler sampler,
                                 ScreenRectangle scissorArea, ScreenRectangle bounds)
            implements GuiElementRenderState {

        static TexturedShape of(Matrix3x2fc pose, BoaDrawList.Op op, int texW, int texH,
                                AbstractTexture texture, ScreenRectangle scissor) {
            float[] xs = op.px.clone();
            float[] ys = op.py.clone();
            float[] us = new float[4];
            float[] vs = new float[4];
            float det = op.m00 * op.m11 - op.m01 * op.m10;
            float inv = Math.abs(det) < 1.0E-9F ? 0.0F : 1.0F / det;
            for (int i = 0; i < 4; i++) {
                float px = xs[i] - op.m20;
                float py = ys[i] - op.m21;
                // Where the corner sits in the source rectangle, in texels from its own corner.
                float a = (px * op.m11 - py * op.m10) * inv;
                float b = (op.m00 * py - op.m01 * px) * inv;
                a = Math.max(0.0F, Math.min(op.uw, a));
                b = Math.max(0.0F, Math.min(op.vh, b));
                us[i] = (op.u0 + a) / texW;
                vs[i] = (op.v0 + b) / texH;
            }
            float minX = Math.min(Math.min(xs[0], xs[1]), Math.min(xs[2], xs[3]));
            float maxX = Math.max(Math.max(xs[0], xs[1]), Math.max(xs[2], xs[3]));
            float minY = Math.min(Math.min(ys[0], ys[1]), Math.min(ys[2], ys[3]));
            float maxY = Math.max(Math.max(ys[0], ys[1]), Math.max(ys[2], ys[3]));
            int x0 = (int) Math.floor(minX);
            int y0 = (int) Math.floor(minY);
            ScreenRectangle box = new ScreenRectangle(x0, y0, Math.max(1, (int) Math.ceil(maxX) - x0),
                    Math.max(1, (int) Math.ceil(maxY) - y0)).transformMaxBounds(pose);
            return new TexturedShape(pose, xs, ys, us, vs, op.argb, texture.getTextureView(),
                    texture.getSampler(), scissor, scissor != null ? box.intersection(scissor) : box);
        }

        @Override
        public void buildVertices(VertexConsumer consumer) {
            for (int i = 0; i < 4; i++) {
                consumer.addVertexWith2DPose(pose, xs[i], ys[i]).setUv(us[i], vs[i]).setColor(argb);
            }
        }

        @Override
        public RenderPipeline pipeline() {
            return RenderPipelines.GUI_TEXTURED;
        }

        @Override
        public TextureSetup textureSetup() {
            return TextureSetup.singleTexture(view, sampler);
        }
    }

    /**
     * One flat shape in one colour, handed to the GUI the way its own filled rectangles are - so it
     * is ordered against the quads and fills round it exactly as a fill would be - but with four
     * corners of its own instead of an axis-aligned box.
     */
    private record FlatShape(Matrix3x2fc pose, float[] xs, float[] ys, int argb, ScreenRectangle scissorArea,
                             ScreenRectangle bounds) implements GuiElementRenderState {

        static FlatShape of(Matrix3x2fc pose, BoaDrawList.Op op, ScreenRectangle scissor) {
            float[] xs = op.px.clone();
            float[] ys = op.py.clone();
            float minX = Math.min(Math.min(xs[0], xs[1]), Math.min(xs[2], xs[3]));
            float maxX = Math.max(Math.max(xs[0], xs[1]), Math.max(xs[2], xs[3]));
            float minY = Math.min(Math.min(ys[0], ys[1]), Math.min(ys[2], ys[3]));
            float maxY = Math.max(Math.max(ys[0], ys[1]), Math.max(ys[2], ys[3]));
            int x0 = (int) Math.floor(minX);
            int y0 = (int) Math.floor(minY);
            ScreenRectangle box = new ScreenRectangle(x0, y0, Math.max(1, (int) Math.ceil(maxX) - x0),
                    Math.max(1, (int) Math.ceil(maxY) - y0)).transformMaxBounds(pose);
            return new FlatShape(pose, xs, ys, op.argb, scissor,
                    scissor != null ? box.intersection(scissor) : box);
        }

        @Override
        public void buildVertices(VertexConsumer consumer) {
            for (int i = 0; i < 4; i++) {
                consumer.addVertexWith2DPose(pose, xs[i], ys[i]).setColor(argb);
            }
        }

        @Override
        public RenderPipeline pipeline() {
            return RenderPipelines.GUI;
        }

        @Override
        public TextureSetup textureSetup() {
            return TextureSetup.noTexture();
        }
    }
}
