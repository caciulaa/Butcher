package com.butcher.skymaxx.render;

import com.butcher.skymaxx.anim.AnimationDirector;
import com.butcher.skymaxx.config.TikiConfig;
import net.minecraft.client.gui.GuiGraphicsExtractor;

import java.util.Random;

/**
 * Screen wide effects: the scrim that hides what is going on behind, and the impact shake.
 *
 * <p>The scrim is one flat fill and nothing else. It had a banded vignette for a while - blocks of
 * shadow marching in from the top and bottom edges - and on a still frame that is a reasonable cel
 * shaded reading of a dark room, but in motion the steps sat rigidly across the picture while the
 * camera craned past them and read as bars laid over the screen rather than as light. A single flat
 * tone leaves the totem as the only thing on screen with any structure to it, which is the point.
 *
 * <p>It still breathes: the whole field warms very slightly as a mask nears its corner and falls
 * back the moment it lands, so the light in the room leans on the reveal along with the sound.
 */
public class ScreenFx {

    private final TikiConfig cfg;
    private final Random rng = new Random();

    private float shake;
    private float shakeX;
    private float shakeY;

    /** Smoothed build, so the light does not step with the frame rate. */
    private float tension;

    public ScreenFx(TikiConfig cfg) {
        this.cfg = cfg;
    }

    /** Kick the camera. Magnitude is in scaled GUI pixels. */
    public void impact(float magnitude) {
        shake = Math.max(shake, magnitude);
    }

    public void update(float dt, AnimationDirector director) {
        update(dt, director == null ? 0.0F : director.anticipation());
    }

    /**
     * The same, with the build passed in as a number.
     *
     * <p>The build is the only thing this class reads off an animation, so it is taken as a number
     * rather than as an animation, and a reveal that is not the totem could drive it too.
     */
    public void update(float dt, float anticipation) {
        if (shake > 0.0F) {
            shake = Math.max(0.0F, shake - dt * 26.0F);
            shakeX = (rng.nextFloat() - 0.5F) * 2.0F * shake;
            shakeY = (rng.nextFloat() - 0.5F) * 2.0F * shake;
        } else {
            shakeX = 0.0F;
            shakeY = 0.0F;
        }

        float target = anticipation;
        // Up quickly, down slowly: the build should feel like it is being wound, and released.
        float rate = target > tension ? 5.5F : 2.4F;
        tension += (target - tension) * Math.min(1.0F, dt * rate);
    }

    public float shakeX() {
        return shakeX;
    }

    public float shakeY() {
        return shakeY;
    }

    /** 0-1 smoothed build. The leaves read this too, so everything leans together. */
    public float tension() {
        return tension;
    }

    /**
     * Darkens and tints the frame. Combined with the HUD blur this is what stops the kill feed,
     * the drop message or a particle effect giving the result away before the totem does.
     *
     * @param strength     the shared takeover fade
     * @param anticipation 0-1 build; the field warms very slightly as a mask nears its corner
     */
    public void drawScrim(GuiGraphicsExtractor ctx, int w, int h, float strength,
                          float anticipation) {
        if (strength <= 0.0F) {
            return;
        }
        float s = RenderUtil.clamp01(strength) * cfg.scrimStrength;
        float build = RenderUtil.clamp01(Math.max(anticipation, tension));

        // One flat fill, warm jungle dusk rather than flat black, edge to edge.
        ctx.fill(0, 0, w, h, RenderUtil.argb((int) (233 * s), 8, 12, 9));

        // A warm wash over the whole field as the build peaks: the room leaning toward the totem.
        // Full width and full height, so there is no edge anywhere for the eye to catch on.
        if (build > 0.01F) {
            ctx.fill(0, 0, w, h, RenderUtil.argb((int) (22 * build * s), 92, 44, 14));
        }
        // Christmas (Butcher's): snow behind the totem.
        com.butcher.render.SnowLayer.screen(ctx, "tiki", w, h, System.currentTimeMillis(), RenderUtil.clamp01(strength));
    }
}
