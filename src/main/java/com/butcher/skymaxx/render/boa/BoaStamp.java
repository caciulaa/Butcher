package com.butcher.skymaxx.render.boa;

import com.butcher.skymaxx.audio.BoaAudio;
import com.butcher.skymaxx.boa.BoaPrize;
import com.butcher.skymaxx.config.TikiConfig;

import java.util.Random;

/**
 * The stamp after a Titanoboa Shed, Snake Eyes or an Aquamarine Dye: the item's face pressed onto
 * the screen in ink, with how many of them you have rolling up underneath.
 *
 * <p>The same object the totem's stamp is - slammed down over live gameplay once the screen has
 * been handed back, held, and let go - with its own art and its own counter, and only for the drops
 * that print a number. Free of Minecraft: it composes into a {@link BoaDrawList} like the rest of
 * the run.
 *
 * <p>When it lands and how long it stays are the stamp timings under the Stamps switch on the General
 * tab (2026-09-22) - the same ones the totem's stamp uses, because they are the stamp's and not either
 * creature's. It used to keep its own: a third of a second in, three and a half seconds to fade.
 *
 * <h2>Two at once</h2>
 *
 * <p>Two Titanoboas can each print one (2026-09-21), and since 2026-09-23 they land the way the totem's
 * pair does - as a <b>combo</b> (the user: "wait for after and do a combo like the double tiki does with
 * stamps"): leaned apart so they overlap rather than sit in a row, tilted against each other, the second
 * a fifth of a second after the first so the two slams are heard as two, and their captions stacked. They
 * used to wait in line, the second slamming down in the same place once the first had faded.
 */
public final class BoaStamp {

    private static final float SLAM = 0.15F;
    private static final float ROLL = 0.95F;
    private static final float TARGET_HEIGHT = 0.42F;

    /** Two prints at once, as the totem's combo. A third waits for one of them to go. */
    private static final int SLOTS = 2;

    /** How far apart a combo leans, as a fraction of the screen width, and the beat between them. */
    private static final float COMBO_LEAN = 0.085F;
    private static final float COMBO_BEAT = 0.20F;

    /** How quickly a print already down slides over to make room for the other one of a combo. */
    private static final float LEAN_RATE = 12.0F;

    private static final class Print {
        BoaPrize prize = BoaPrize.NONE;
        int number;
        float time;
        float delayLeft;
        /** How long it takes to fade once it has landed, drawn between the two fade timings. */
        float fade;
        float tilt;
        /** -1, 0 or 1: which way it leans in a combo, and where its lean has got to. */
        float leanTo;
        float lean;
        /** Which print this was, counting up, so the older of two is drawn under the newer one. */
        long order;
        /** The second of a combo: it lands a beat after the other, and a little lighter. */
        boolean answering;
        boolean impacted;
        int ticksPlayed;
        boolean active;
    }

    private final BoaAudio audio;
    private final TikiConfig cfg;
    private final Random rng = new Random();
    private final Print[] prints = new Print[SLOTS];
    private long printed;

    /**
     * Stamps waiting their turn, when both places of a combo are taken - a late drop landing on a pair's,
     * which is rare. One stamp on top of another is neither of them, so it waits for one to fade.
     */
    private final java.util.ArrayDeque<Object[]> waiting = new java.util.ArrayDeque<>();

    /** The gap before a waiting stamp slams down once a place is free. */
    private static final float NEXT_DELAY = 0.12F;

    public BoaStamp(BoaAudio audio, TikiConfig cfg) {
        this.audio = audio;
        this.cfg = cfg;
        for (int i = 0; i < SLOTS; i++) {
            prints[i] = new Print();
        }
    }

    public void trigger(BoaPrize prize, int number) {
        if (BoaTex.stampOf(prize) == null) {
            return;
        }
        Print slot = free();
        if (slot == null) {
            waiting.addLast(new Object[]{prize, number});
            return;
        }
        start(slot, prize, number, cfg.stampDelaySeconds);
    }

    private void start(Print print, BoaPrize prize, int number, float delay) {
        print.prize = prize;
        print.number = Math.max(1, number);
        print.time = 0.0F;
        print.delayLeft = delay;
        print.fade = cfg.stampFadeMinSeconds
                + rng.nextFloat() * Math.max(0.0F, cfg.stampFadeMaxSeconds - cfg.stampFadeMinSeconds);
        print.tilt = -8.0F + rng.nextFloat() * 16.0F;
        print.leanTo = 0.0F;
        print.lean = 0.0F;
        print.order = printed++;
        print.answering = false;
        print.active = true;
        print.impacted = false;
        print.ticksPlayed = 0;

        Print other = otherThan(print);
        if (other != null) {
            print.answering = true;
            // A combo. The one already there keeps its place and leans left; this one leans right, lands a
            // beat later and tilts the other way.
            other.leanTo = -1.0F;
            print.leanTo = 1.0F;
            print.lean = 1.0F;
            print.delayLeft += COMBO_BEAT;
            print.tilt = -Math.signum(other.tilt) * (6.0F + rng.nextFloat() * 8.0F);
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

    public void update(float dt) {
        for (Print print : prints) {
            update(print, dt);
        }
        Print slot = waiting.isEmpty() ? null : free();
        if (slot != null) {
            Object[] next = waiting.removeFirst();
            start(slot, (BoaPrize) next[0], (Integer) next[1], NEXT_DELAY);
        }
    }

    private void update(Print print, float dt) {
        if (!print.active) {
            return;
        }
        print.lean += (print.leanTo - print.lean) * Math.min(1.0F, dt * LEAN_RATE);
        if (print.delayLeft > 0.0F) {
            print.delayLeft -= dt;
            return;
        }
        if (!print.impacted) {
            print.impacted = true;
            audio.onStamp(print.answering);
        }
        print.time += dt;
        int ticks = Math.max(1, Math.min(14, print.number));
        int wanted = Math.min(ticks, (int) (Math.min(1.0F, print.time / ROLL) * ticks));
        while (print.ticksPlayed < wanted) {
            print.ticksPlayed++;
            audio.onCountTick(print.ticksPlayed / (float) ticks);
        }
        if (print.time >= SLAM + print.fade) {
            print.active = false;
        }
    }

    public boolean visible() {
        // A stamp waiting its turn keeps the screen, so the game does not come back for the moment
        // between one stamp going and the next one landing.
        for (Print print : prints) {
            if (print.active && print.delayLeft <= 0.0F) {
                return true;
            }
        }
        return !waiting.isEmpty();
    }

    public void abort() {
        for (Print print : prints) {
            print.active = false;
        }
        waiting.clear();
    }

    /** The stamps and their captions, into a list of their own: the older of a combo under the newer. */
    public void build(BoaDrawList out, BoaArtSet art, float w, float h) {
        out.clear();
        if (art == null) {
            return;
        }
        Print first = prints[0];
        Print second = prints[1];
        if (second.order < first.order) {
            first = prints[1];
            second = prints[0];
        }
        int line = 0;
        for (Print print : new Print[]{first, second}) {
            if (print.active && print.delayLeft <= 0.0F) {
                build(print, out, art, w, h, line++);
            }
        }
    }

    /** @param line which row of the caption stack this print's number is printed on */
    private void build(Print print, BoaDrawList out, BoaArtSet art, float w, float h, int line) {
        BoaTex tex = BoaTex.stampOf(print.prize);
        float scale;
        float alpha;
        if (print.time < SLAM) {
            float t = print.time / SLAM;
            float u = 1.0F - t;
            scale = 3.2F - 2.2F * (1.0F - u * u * u);
            alpha = Math.min(1.0F, t * 3.5F);
        } else {
            float t = (print.time - SLAM) / Math.max(0.05F, print.fade);
            scale = 1.0F + 0.04F * t;
            alpha = t < 0.33F ? 1.0F : 1.0F - (t - 0.33F) / 0.67F;
        }
        alpha = Math.max(0.0F, Math.min(1.0F, alpha));
        if (alpha <= 0.004F) {
            return;
        }
        int tw = art.width(tex);
        int th = art.height(tex);
        float size = h * TARGET_HEIGHT * scale;
        // The jolt as it lands, the way the totem's stamp kicks the screen.
        float kick = print.time < SLAM ? 0.0F : (float) Math.exp(-(print.time - SLAM) * 14.0F);
        float cx = w * 0.5F + print.lean * COMBO_LEAN * w + (float) Math.sin(print.time * 91.0F) * h * 0.012F * kick;
        float cy = h * 0.44F + (float) Math.cos(print.time * 77.0F) * h * 0.012F * kick;
        float rot = (float) Math.toRadians(print.tilt);
        float drop = size * 0.035F;
        out.sprite(tex, tw, th, cx + drop, cy + drop, size, size, rot,
                ((int) (alpha * 170) << 24) | 0x0A0604);
        out.sprite(tex, tw, th, cx, cy, size, size, rot, ((int) (alpha * 255) << 24) | 0xFFFFFF);

        float roll = Math.min(1.0F, print.time / ROLL);
        float eased = 1.0F - (1.0F - roll) * (1.0F - roll) * (1.0F - roll);
        int shown = Math.max(1, Math.round(print.number * eased));
        // The totem's caption, at the totem's size: twice the game font, kicking while it climbs. Stacked
        // rather than leaned in a combo, as the totem's are: two item names at this size do not fit side by
        // side, and a name that cannot be read is not a caption.
        float textScale = 2.0F * (1.0F + 0.12F * (1.0F - roll));
        String caption = print.prize.title() + " #" + shown;
        float ty = cy + h * TARGET_HEIGHT * 0.62F + line * h * 0.055F;
        int ink = ((int) (alpha * 255) << 24) | 0x070C09;
        out.text(caption, w * 0.5F + textScale, ty + textScale, textScale, ink, true);
        out.text(caption, w * 0.5F, ty, textScale,
                ((int) (alpha * 255) << 24) | 0xF5C23A, true);
    }
}
