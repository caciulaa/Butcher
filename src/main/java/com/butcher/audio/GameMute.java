package com.butcher.audio;

import net.minecraft.client.Minecraft;
import net.minecraft.sounds.SoundSource;

/**
 * Stops the game's sounds that are already playing when the silence starts, after a quick fade. From SkyMaxx
 * (Rachie), with permission.
 *
 * <p>mixin/SoundEngineMixin refuses every sound that starts while a cutscene or the pre-kill hide is on, but a sound
 * already in the air carries on - and the ones that matter most (the death, the drop, the pickup) begin at the kill
 * and are already playing by the time it is known. So the master volume comes down over {@link #FADE_SECONDS}, then
 * whatever is still sounding is stopped and every category put back to the player's own setting: nothing new can
 * start while the silence lasts anyway, and nothing is left turned down if the game goes away mid-cutscene, since
 * these volumes are the engine's, not the options file's.
 *
 * <p>Only for "Muted": with "Quieter" the game's sound is meant to carry on underneath.
 */
public final class GameMute {

    /** How long what was playing takes to fade away once the silence starts. */
    public static final float FADE_SECONDS = 0.35F;

    private static boolean fading;
    private static boolean stopped;
    private static long fadeStartNanos;

    private GameMute() {
    }

    /** Asked every client tick and every frame: true carries the fade on, false hands the sound back. */
    public static void set(boolean wanted) {
        if (!wanted) {
            if (fading) restore();
            stopped = false;
            return;
        }
        if (stopped) return;
        Minecraft mc = Minecraft.getInstance();
        if (mc.options == null) return;
        long now = System.nanoTime();
        if (!fading) {
            fading = true;
            fadeStartNanos = now;
        }
        float k = Math.min(1.0F, (now - fadeStartNanos) / 1.0E9F / FADE_SECONDS);
        try {
            if (k < 1.0F) {
                float left = (1.0F - k) * (1.0F - k);
                mc.getSoundManager().updateCategoryVolume(SoundSource.MASTER,
                        mc.options.getSoundSourceVolume(SoundSource.MASTER) * left);
                return;
            }
            mc.getSoundManager().stop();
        } catch (Throwable ignored) {
            // A sound engine mid-reload is not worth a crash.
        }
        restore();
        stopped = true;
    }

    /** The master volume back to the player's own setting. Safe to call when nothing is fading. */
    public static void restore() {
        fading = false;
        Minecraft mc = Minecraft.getInstance();
        if (mc.options == null) return;
        try {
            mc.getSoundManager().updateCategoryVolume(SoundSource.MASTER, mc.options.getSoundSourceVolume(SoundSource.MASTER));
        } catch (Throwable ignored) {
            // As above.
        }
    }
}
