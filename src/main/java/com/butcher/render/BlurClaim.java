package com.butcher.render;

import net.minecraft.client.gui.GuiGraphicsExtractor;

/**
 * One HUD blur a frame, whoever asks (mixin/GuiRenderStateBlurMixin). From SkyMaxx (Rachie), with permission.
 *
 * <p>The claim is taken <b>after</b> the blur, not before: the mixin cancels any blur made while it is held, so
 * setting it first would cancel this one.
 */
public final class BlurClaim {

    private static boolean claimed;

    private BlurClaim() {
    }

    /** Blurs the HUD behind this stratum, once a frame. */
    public static void blur(GuiGraphicsExtractor ctx) {
        if (claimed) return;
        try {
            ctx.blurBeforeThisStratum();
        } catch (Throwable ignored) {
            // Something else got there first: a background not quite soft for one frame.
        }
        claimed = true;
    }

    public static boolean claimed() {
        return claimed;
    }

    /** The frame boundary (GuiRenderState.reset). */
    public static void release() {
        claimed = false;
    }
}
