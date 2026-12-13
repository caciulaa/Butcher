package com.butcher.skymaxx.render;

import com.butcher.skymaxx.anim.Prize;
import com.butcher.skymaxx.audio.AudioDirector;
import com.butcher.skymaxx.config.TikiConfig;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.renderer.RenderPipelines;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;

import java.util.Random;

/**
 * The stamp that slams onto the screen after a completed totem.
 *
 * <p>The artwork is the print of whatever dropped - the tiki's own face for a Tiki Mask, and the
 * prize's carved face for anything else that prints a number - fitted by height, so it can be any
 * size or shape. Drawn <em>after</em> the animation has released the screen, so it lands over live
 * gameplay like a stamp on paper rather than as another cutscene beat.
 *
 * <p>The number under it rolls up rather than appearing. A counter climbing to its total is the
 * oldest payout display there is, and the reason it works is that it takes time you already know the
 * answer to - the win is not in doubt, only in progress, and watching it arrive is the reward.
 *
 * <h2>Two at once</h2>
 *
 * <p>Two totems can run side by side, and two of them can drop. The stamps then land as a
 * <b>combo</b>: leaned apart so they overlap rather than sit in a row, tilted against each other,
 * and a fifth of a second apart so it reads as two prints going down rather than as one wide
 * picture. Their captions stack instead of leaning, because two item names at that size do not fit
 * beside each other and a name that cannot be read is not a caption.
 */
public class StampOverlay {

    /** Slam duration: short and violent. The hold and fade follow. */
    private static final float SLAM = 0.15F;

    /** How long the counter under the stamp takes to reach the number. */
    private static final float ROLL = 0.95F;

    /** Fraction of the screen height the stamp is fitted to. */
    private static final float TARGET_HEIGHT = 0.42F;

    /** Cast shadow: how far it is thrown, as a fraction of the stamp's own size. */
    private static final float SHADOW_OFFSET = 0.035F;

    /** Two prints at most. A third drop in one reveal is not a thing that can happen. */
    private static final int SLOTS = 2;

    /** How far apart a combo leans, as a fraction of the screen width, and the beat between them. */
    private static final float COMBO_LEAN = 0.085F;
    private static final float COMBO_BEAT = 0.20F;

    /** One print: what dropped, how many of them, and where it landed. */
    private static final class Print {
        Prize prize = Prize.NONE;
        int number;
        float time;
        float fadeDuration;
        float tiltDegrees;
        float delayLeft;
        boolean impacted;
        /** How many counter clicks have already been played, so each one only speaks once. */
        int ticksPlayed;
        /** -1, 0 or 1: which way this one leans when it is part of a combo. */
        float lean;
        boolean active;
    }

    private final AudioDirector audio;
    private final Print[] prints = new Print[SLOTS];

    public StampOverlay(AudioDirector audio) {
        this.audio = audio;
        for (int i = 0; i < SLOTS; i++) {
            prints[i] = new Print();
        }
    }

    /**
     * Queued by the director on a win; appears after {@code cfg.stampDelaySeconds}.
     *
     * <p>A second one queued while the first is still landing turns the pair into a combo: they lean
     * apart, tilt against each other and the newcomer waits a beat so the two slams are heard as two.
     */
    public void trigger(Prize prize, int number, TikiConfig cfg, Random rng) {
        if (prize == null || !prize.stamps() || !cfg.stampsEnabled) {
            // Switched off on the General tab: the drop is counted all the same.
            return;
        }
        Print slot = free();
        if (slot == null) {
            return;
        }
        slot.prize = prize;
        slot.number = Math.max(1, number);
        slot.fadeDuration = cfg.stampFadeMinSeconds
                + rng.nextFloat() * Math.max(0.0F, cfg.stampFadeMaxSeconds - cfg.stampFadeMinSeconds);
        slot.tiltDegrees = -8.0F + rng.nextFloat() * 16.0F;
        slot.delayLeft = cfg.stampDelaySeconds;
        slot.time = 0.0F;
        slot.active = true;
        slot.impacted = false;
        slot.ticksPlayed = 0;
        slot.lean = 0.0F;

        Print other = otherThan(slot);
        if (other != null) {
            // A combo. The one already down keeps its place and leans left; this one leans right,
            // lands a beat later and tilts the other way.
            other.lean = -1.0F;
            slot.lean = 1.0F;
            slot.delayLeft += COMBO_BEAT;
            slot.tiltDegrees = -Math.signum(other.tiltDegrees) * (6.0F + rng.nextFloat() * 8.0F);
        }
    }

    private Print free() {
        for (Print print : prints) {
            if (!print.active) {
                return print;
            }
        }
        return null;
    }

    private Print otherThan(Print slot) {
        for (Print print : prints) {
            if (print != slot && print.active) {
                return print;
            }
        }
        return null;
    }

    public void update(float dt, ScreenFx fx) {
        for (Print print : prints) {
            update(print, dt, fx);
        }
    }

    private void update(Print print, float dt, ScreenFx fx) {
        if (!print.active) {
            return;
        }
        if (print.delayLeft > 0.0F) {
            print.delayLeft -= dt;
            return;
        }
        if (!print.impacted) {
            print.impacted = true;
            fx.impact(11.0F);
            audio.onStamp();
        }
        print.time += dt;

        // One click per number the counter passes, capped so a four-figure total does not turn into
        // a machine gun. The clicks climb the scale as it goes, which is the whole trick.
        int ticks = countTicks(print);
        int wanted = Math.min(ticks, (int) (rollProgress(print) * ticks));
        while (print.ticksPlayed < wanted) {
            print.ticksPlayed++;
            audio.onCountTick(print.ticksPlayed / (float) Math.max(1, ticks));
        }

        if (print.time >= SLAM + print.fadeDuration) {
            print.active = false;
        }
    }

    private static int countTicks(Print print) {
        return Math.max(1, Math.min(14, print.number));
    }

    private static float rollProgress(Print print) {
        return RenderUtil.clamp01(print.time / ROLL);
    }

    /** True while any print is on screen, so the HUD keeps drawing it. */
    public boolean visible() {
        for (Print print : prints) {
            if (print.active && print.delayLeft <= 0.0F) {
                return true;
            }
        }
        return false;
    }

    public void render(GuiGraphicsExtractor ctx, int screenW, int screenH) {
        if (!TikiAssets.ready()) {
            return;
        }
        int line = 0;
        for (Print print : prints) {
            if (print.active && print.delayLeft <= 0.0F) {
                render(print, ctx, screenW, screenH, line++);
            }
        }
    }

    /** @param line which row of the caption stack this print's number is printed on */
    private void render(Print print, GuiGraphicsExtractor ctx, int screenW, int screenH, int line) {
        float scale;
        float alpha;
        if (print.time < SLAM) {
            float t = print.time / SLAM;
            scale = 3.2F - 2.2F * RenderUtil.easeOutCubic(t);
            alpha = Math.min(1.0F, t * 3.5F);
        } else {
            float t = (print.time - SLAM) / Math.max(0.05F, print.fadeDuration);
            scale = 1.0F + 0.04F * t;
            // Hold at full for the first third, then fall away.
            alpha = t < 0.33F ? 1.0F : 1.0F - (t - 0.33F) / 0.67F;
        }
        alpha = RenderUtil.clamp01(alpha);
        if (alpha <= 0.004F) {
            return;
        }

        Identifier texture = TikiAssets.stampFor(print.prize);
        if (texture == null) {
            return;
        }
        int texW = TikiAssets.widthOf(texture);
        int texH = TikiAssets.heightOf(texture);

        float target = screenH * TARGET_HEIGHT;
        float base = (target / texH) * scale;

        // The jolt as it lands: the stamp and its caption shaken hard and settling fast, the same kick
        // the Titanoboa's stamps give.
        float kick = print.time < SLAM ? 0.0F : (float) Math.exp(-(print.time - SLAM) * 14.0F);
        float cx = screenW * 0.5F + print.lean * COMBO_LEAN * screenW
                + (float) Math.sin(print.time * 91.0F) * screenH * 0.012F * kick;
        float cy = screenH * 0.44F + (float) Math.cos(print.time * 77.0F) * screenH * 0.012F * kick;

        var pose = ctx.pose();
        pose.pushMatrix();
        pose.translate(cx, cy);
        pose.rotate((float) Math.toRadians(print.tiltDegrees));
        pose.scale(base, base);

        // Hard cast shadow, thrown down and to the right rather than ringed around: a stamp is a
        // physical thing pressed onto the screen, and a soft halo behind it reads as a sticker.
        int drop = Math.max(2, (int) (texH * SHADOW_OFFSET));
        ctx.blit(RenderPipelines.GUI_TEXTURED, texture,
                -texW / 2 + drop, -texH / 2 + drop, 0.0F, 0.0F, texW, texH, texW, texH,
                RenderUtil.argb((int) (alpha * 170), 10, 6, 4));

        ctx.blit(RenderPipelines.GUI_TEXTURED, texture,
                -texW / 2, -texH / 2, 0.0F, 0.0F, texW, texH, texW, texH,
                RenderUtil.withAlpha(0xFFFFFFFF, alpha));

        pose.popMatrix();

        // Caption, drawn unrotated so it stays readable, and stacked rather than leaned: two item
        // names at this size do not fit beside each other. The number rolls up to the real one.
        Minecraft mc = Minecraft.getInstance();
        int shown = Math.max(1, Math.round(print.number * RenderUtil.easeOutCubic(rollProgress(print))));
        Component label = Component.literal(print.prize.title() + " #" + shown);
        pose.pushMatrix();
        pose.translate(screenW * 0.5F, cy + target * 0.62F + line * screenH * 0.055F);
        // A little kick on the counter while it is still climbing.
        float pop = 1.0F + 0.12F * (1.0F - rollProgress(print));
        pose.scale(2.0F * pop, 2.0F * pop);
        ctx.centeredText(mc.font, label, 0, 0, RenderUtil.withAlpha(0xFFF5C23A, alpha));
        pose.popMatrix();
    }

    public void abort() {
        for (Print print : prints) {
            print.active = false;
        }
    }
}
