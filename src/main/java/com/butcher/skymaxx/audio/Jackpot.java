package com.butcher.skymaxx.audio;

import com.butcher.skymaxx.synth.AlarmBellVoice;
import com.butcher.skymaxx.synth.NoiseVoice;
import com.butcher.skymaxx.synth.ShepardVoice;
import com.butcher.skymaxx.synth.SynthEngine;
import com.butcher.skymaxx.synth.ToneVoice;

/**
 * The Aquamarine Dye's payout: one in fifty thousand, on either creature, and the one sound in the
 * mod that is allowed to be bigger than everything else in it.
 *
 * <p>It is built the way a slot floor announces a max win, in the order a player expects it:
 *
 * <ol>
 *   <li><b>The hit</b> - a slap, a crash that hangs in the room, a gong and a sub falling through the
 *       floor - and, on top of it, <b>the bell</b>: a clapper hammering two domes twenty times a
 *       second. It rings once, in one long wave, a little lower than it first was - a second wave
 *       of ringing on the key change was taken out on 2026-09-14 at the user's request.</li>
 *   <li><b>A glissando</b> straight up two octaves, and a brass fanfare - three short, one long - on a
 *       major chord an octave above everything the reveal has played.</li>
 *   <li><b>The tray</b> filling, for four seconds: coins, far more than any other payout.</li>
 *   <li><b>A key change</b>: a riser, and the whole chord again a whole tone higher, and fireworks
 *       going up and bursting either side.</li>
 *   <li><b>The last chord</b>, with a gong and a long tail, ringing out under the stamp.</li>
 * </ol>
 *
 * <p>Fixed ratios rather than the palette's scale for the harmony, so a max win is always a major chord.
 * The palette still colours it - its root, its landing voice and its sparkle.
 *
 * <p>Gain staged with {@code tools/RenderAudio} ({@code prize=AQUAMARINE} and {@code boa=AQUAMARINE}):
 * it peaks with the rest of the mod's loudest moments and does not clip.
 */
final class Jackpot {

    /** How long it runs before the last chord, for a caller holding the screen open for it. */
    static final float LENGTH = 6.2F;

    private static final float MAJOR_THIRD = 1.2599F;
    private static final float FIFTH = 1.4983F;
    private static final float WHOLE_TONE = 1.1225F;

    /**
     * The bell's lower dome. 1050 Hz, three semitones under the 1250 it started at: the user asked
     * for the ring "a little lower pitched".
     */
    static final float BELL_HZ = 1050.0F;

    private Jackpot() {
    }

    static void play(SynthEngine synth, SoundTheme theme) {
        synth.duck(1.0F);
        float root = theme.root();
        float[] scale = theme.scale();

        // The hit, and the bell on top of it.
        synth.play(NoiseVoice.slap(0.55F));
        synth.play(NoiseVoice.crash(0.30F, 4.0F));
        synth.play(ToneVoice.sweepDown(78.0F, 0.55F, 1.8F));
        synth.play(ToneVoice.gong(55.0F, 0.35F, 0.0F));
        synth.play(theme.hit(40.0F, 0.50F, 0.0F));
        synth.after(0.02F, () -> synth.play(new AlarmBellVoice(BELL_HZ, 2.8F, 20.0F, 1.30F, 0.30F)));

        // Straight up two octaves.
        for (int i = 0; i < 16; i++) {
            float pitch = root * 2.0F * scale[Math.min(scale.length - 1, i)];
            float pan = (i % 2 == 0) ? -0.3F : 0.3F;
            synth.after(0.08F + i * 0.028F, () -> synth.play(theme.sparkle(pitch, 0.12F, pan)));
        }

        // The fanfare: three short, one long.
        float f = root * 2.0F;
        for (int i = 0; i < 3; i++) {
            synth.after(0.36F + i * 0.15F, () -> {
                synth.play(ToneVoice.horn(f * FIFTH, 0.22F, -0.2F, 0.13F));
                synth.play(ToneVoice.horn(f, 0.20F, 0.2F, 0.13F));
            });
        }
        synth.after(0.86F, () -> chord(synth, theme, f, 1.0F, 2.4F));

        // The tray, for four seconds.
        int coins = 72;
        for (int i = 0; i < coins; i++) {
            float t = i / (float) (coins - 1);
            float delay = 0.45F + t * 4.2F;
            float pitch = root * scale[Math.max(0, 13 - (int) ((i * 7919 % 97) / 97.0F * 8.0F))] * 2.0F;
            float gain = 0.20F * (1.0F - 0.45F * t);
            float pan = ((i * 5) % 9 - 4) / 5.0F;
            synth.after(delay, () -> synth.play(ToneVoice.coin(pitch * 2.0F, gain, pan)));
        }
        synth.after(0.5F, () -> synth.play(NoiseVoice.sizzle(0.08F, 4.0F)));

        // Up a whole tone. The bell does not ring a second time.
        synth.after(1.9F, () -> synth.play(ShepardVoice.riser(root * 2.0F, 0.13F, 1.1F)));
        synth.after(3.0F, () -> {
            synth.play(NoiseVoice.crash(0.24F, 3.0F));
            synth.play(ToneVoice.gong(61.7F, 0.40F, 0.0F));
            synth.play(theme.hit(44.0F, 0.6F, 0.0F));
            chord(synth, theme, f * WHOLE_TONE, 1.0F, 2.6F);
        });

        // Fireworks, either side.
        float[] up = {3.25F, 3.7F, 4.15F, 4.55F, 5.0F, 5.35F};
        for (int k = 0; k < up.length; k++) {
            float pan = (k % 2 == 0) ? -0.6F : 0.6F;
            float at = up[k];
            synth.after(at, () -> synth.play(new NoiseVoice(600.0F, 5200.0F, 1.6F, true, 0.28F, 0.05F,
                    0.07F, pan, 0.3F)));
            synth.after(at + 0.34F, () -> {
                synth.play(NoiseVoice.crack(0.26F, pan));
                synth.play(ToneVoice.drum(58.0F, 0.34F));
            });
            for (int s = 0; s < 6; s++) {
                float pitch = root * 4.0F * scale[(k + s * 3) % scale.length];
                float spark = pan + (s % 2 == 0 ? 0.15F : -0.15F);
                synth.after(at + 0.40F + s * 0.045F, () -> synth.play(theme.sparkle(pitch, 0.07F, spark)));
            }
        }

        // The last chord, under the stamp.
        synth.after(LENGTH - 0.6F, () -> synth.play(ShepardVoice.riser(root * 2.0F * WHOLE_TONE, 0.10F, 0.6F)));
        synth.after(LENGTH, () -> {
            synth.play(NoiseVoice.crash(0.20F, 3.6F));
            synth.play(ToneVoice.gong(49.0F, 0.42F, 0.0F));
            synth.play(ToneVoice.sweepDown(70.0F, 0.45F, 1.6F));
            chord(synth, theme, f * WHOLE_TONE, 0.9F, 3.6F);
        });
    }

    /** A major chord in brass, bells and choir, with the bass an octave and a half under it. */
    private static void chord(SynthEngine synth, SoundTheme theme, float hz, float size, float seconds) {
        float[] ratios = {1.0F, MAJOR_THIRD, FIFTH, 2.0F};
        for (int i = 0; i < ratios.length; i++) {
            float pan = (i % 2 == 0) ? -0.35F : 0.35F;
            synth.play(ToneVoice.horn(hz * ratios[i], (0.24F - 0.03F * i) * size, pan, seconds));
            synth.play(theme.land(hz * ratios[i], (0.28F - 0.04F * i) * size, -pan));
            synth.play(ToneVoice.choir(hz * ratios[i] * 0.5F, 0.09F * size, pan, seconds));
        }
        synth.play(ToneVoice.bass(hz * 0.25F, 0.40F * size, seconds));
        synth.play(theme.air(0.14F * size, 0.0F, seconds));
    }
}
