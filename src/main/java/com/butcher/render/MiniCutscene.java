package com.butcher.render;

import com.butcher.ButcherClient;
import net.minecraft.client.gui.GuiGraphicsExtractor;

/**
 * "Animation in the corner" (the user, 2026-12-09): the gameplay window turned round. The game stays the whole screen,
 * undimmed, and the cutscene plays shrunk into the corner the gameplay window would have taken - for a player who would
 * rather see what they are doing than the animation.
 *
 * <p>A cutscene is laid out at the full screen's size as always and drawn through the pose scaled down into the box,
 * clipped to it: everything it draws goes through that pose (fills, blits, text, pixel layers, rasters), so nothing in
 * any scene needs to know. Its own dim fills the box, on an opaque backdrop so the world does not show through it.
 * The gameplay window itself is not drawn while this is on ({@link GameplayView#draw}).
 */
public final class MiniCutscene {
    private MiniCutscene() {}

    /** The box's share of the screen's width at 100% "Window size". */
    private static final float WIDTH = 0.36f;
    private static final int MARGIN = 6;

    /** Whether cutscenes play in the corner. */
    public static boolean on() {
        return ButcherClient.config != null && ButcherClient.config.gameplaySwap;
    }

    /**
     * Starts drawing a cutscene into the corner: the frame now, then the pose and clip for the cutscene's own drawing.
     * Returns false (and does nothing) when the setting is off; every true must be followed by {@link #end}.
     */
    public static boolean begin(GuiGraphicsExtractor g) {
        if (!on()) return false;
        int sw = g.guiWidth(), sh = g.guiHeight();
        int corner = ButcherClient.config.gameplayCorner;
        if (corner < 1 || corner > 4) corner = 1;
        int pct = ButcherClient.config.gameplaySize;
        int w = Math.round(sw * Math.min(0.6f, WIDTH * pct / 100f));
        int h = Math.round(w * sh / (float) Math.max(1, sw));
        boolean right = corner == 1 || corner == 3, top = corner == 1 || corner == 2;
        int x = right ? sw - w - MARGIN : MARGIN;
        int y = top ? MARGIN + 2 : sh - h - MARGIN - 2;
        g.nextStratum();
        g.fill(x - 2, y - 2, x + w + 2, y + h + 2, 0xF0000000);
        g.fill(x - 1, y - 1, x + w + 1, y + h + 1, 0xFFC9A33A);
        g.fill(x, y, x + w, y + h, 0xFF0B0B0E);
        g.enableScissor(x, y, x + w, y + h);
        g.pose().pushMatrix();
        g.pose().translate(x, y);
        g.pose().scale(w / (float) sw, h / (float) sh);
        return true;
    }

    public static void end(GuiGraphicsExtractor g) {
        g.pose().popMatrix();
        g.disableScissor();
    }
}
