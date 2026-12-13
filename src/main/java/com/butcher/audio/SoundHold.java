package com.butcher.audio;

import net.minecraft.client.Minecraft;
import net.minecraft.client.resources.sounds.SoundInstance;
import net.minecraft.sounds.SoundSource;

import java.util.ArrayDeque;

/**
 * Holds the game's sounds back for a moment while one of our creatures is close and low, so the one that gives a
 * drop away can be thrown out before anybody hears it. From SkyMaxx (Rachie), with permission.
 *
 * <p>The mute itself is total once a cutscene or the pre-kill hide is on (mixin/SoundEngineMixin). The trouble was
 * <em>when</em> it starts: Hypixel plays the rare drop's chime on the tick the creature dies, in the same burst of
 * packets as the death, and the kill can only be noticed afterwards. A big last hit from above the hide's threshold,
 * and the chime was out of the speakers before anything knew. So while one of ours is close and low, every game
 * sound waits {@link #HOLD_MS} first: if the silence has started by then it is dropped with the rest, otherwise it
 * plays, a moment late. Music and interface clicks are never held.
 */
public final class SoundHold {

    /** How long a sound waits: detection takes a tick or two, and the fight should still sound like the fight. */
    public static final long HOLD_MS = 300;

    /** More than this waiting at once is a flood, and the oldest are let go. */
    private static final int CAPACITY = 256;

    private record Held(SoundInstance sound, long releaseAtMs) {
    }

    private static final ArrayDeque<Held> QUEUE = new ArrayDeque<>();

    /** True while a held sound is being played, so it is not held a second time. */
    private static boolean releasing;

    private SoundHold() {
    }

    /** Takes a sound the game is about to play. True when it was taken and must not play now. */
    public static boolean intercept(SoundInstance sound) {
        if (releasing || sound == null) return false;
        SoundSource source = sound.getSource();
        if (source == SoundSource.MUSIC || source == SoundSource.UI) return false;
        while (QUEUE.size() >= CAPACITY) QUEUE.removeFirst();
        QUEUE.addLast(new Held(sound, System.currentTimeMillis() + HOLD_MS));
        return true;
    }

    /** Plays whatever has waited long enough - or, once the game has gone silent, drops all of it. Every client tick. */
    public static void tick(boolean silent) {
        if (silent) {
            // Everything still waiting was played before the silence started: every one of them a sound of the kill.
            QUEUE.clear();
            return;
        }
        long now = System.currentTimeMillis();
        Minecraft mc = Minecraft.getInstance();
        while (!QUEUE.isEmpty() && QUEUE.peekFirst().releaseAtMs() <= now) {
            Held held = QUEUE.removeFirst();
            releasing = true;
            try {
                mc.getSoundManager().play(held.sound());
            } catch (Throwable ignored) {
                // A sound that cannot be played late is not worth a crash.
            } finally {
                releasing = false;
            }
        }
    }

    /** Everything waiting is thrown away: the world has gone, or everything was stopped. */
    public static void clear() {
        QUEUE.clear();
    }
}
