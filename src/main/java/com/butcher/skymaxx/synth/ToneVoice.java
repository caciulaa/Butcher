package com.butcher.skymaxx.synth;

/**
 * Additive voice: a stack of sine partials sharing one amplitude envelope, with an optional pitch
 * glide and vibrato.
 *
 * <p>Partials are given as explicit frequency ratios rather than a harmonic series, because that is
 * what separates a struck bronze gong from a musical note - real bells and gongs are inharmonic, and
 * that inharmonicity is most of the ancient temple character. The pitched instruments that carry the
 * tune are the other way round: near enough to a harmonic series to sit in a chord.
 *
 * <p>Rendering goes through {@link Waveform} rather than {@link Math}, and each partial decays by a
 * constant multiply per sample. Both matter: this is the hot loop on the audio thread, and missing
 * its deadline is what a dropout is.
 */
public class ToneVoice implements Voice {

    /** Frequency ratios relative to the base pitch. */
    private final float[] ratios;
    /** Starting amplitude of each partial. */
    private final float[] amps;
    /** Per-partial decay in seconds; higher partials usually die first. */
    private final float[] decays;

    /** Phase per partial, measured in turns. */
    private final float[] phase;
    /** Running amplitude per partial, scaled down every sample. */
    private final float[] level;
    /** Per-sample decay multiplier, worked out once the sample rate is known. */
    private final float[] falloff;

    private final float baseHz;
    private final float glideToHz;
    private final float glideSeconds;

    private final float attack;
    private final float gain;

    private final float pan;
    private final float sendAmount;

    private final float vibratoHz;
    private final float vibratoDepth;

    private float time;
    private final float lifetime;
    private boolean prepared;

    public ToneVoice(float baseHz, float[] ratios, float[] amps, float[] decays,
                     float attack, float gain, float pan, float send,
                     float glideToHz, float glideSeconds,
                     float vibratoHz, float vibratoDepth) {
        this.baseHz = baseHz;
        this.ratios = ratios;
        this.amps = amps;
        this.decays = decays;
        this.phase = new float[ratios.length];
        this.level = new float[ratios.length];
        this.falloff = new float[ratios.length];
        this.attack = Math.max(0.0005F, attack);
        this.gain = gain;
        this.pan = pan;
        this.sendAmount = send;
        this.glideToHz = glideToHz;
        this.glideSeconds = glideSeconds;
        this.vibratoHz = vibratoHz;
        this.vibratoDepth = vibratoDepth;

        float longest = 0.0F;
        for (float d : decays) {
            longest = Math.max(longest, d);
        }
        this.lifetime = this.attack + longest * 3.2F;
    }

    @Override
    public boolean render(float[] left, float[] right, float[] send, int frames, float sampleRate) {
        if (!prepared) {
            prepared = true;
            for (int p = 0; p < ratios.length; p++) {
                level[p] = amps[p];
                falloff[p] = Waveform.decayPerSample(decays[p], sampleRate);
            }
        }

        float dt = 1.0F / sampleRate;
        float lGain = gain * (1.0F - Math.max(0.0F, pan));
        float rGain = gain * (1.0F + Math.min(0.0F, pan));

        for (int i = 0; i < frames; i++) {
            if (time >= lifetime) {
                return false;
            }

            float env = time < attack ? (time / attack) : 1.0F;

            float hz = baseHz;
            if (glideSeconds > 0.0F) {
                if (time < glideSeconds) {
                    float k = time / glideSeconds;
                    hz = baseHz + (glideToHz - baseHz) * (k * k);
                } else {
                    hz = glideToHz;
                }
            }
            if (vibratoDepth > 0.0F) {
                hz *= 1.0F + vibratoDepth * Waveform.sine(vibratoHz * time);
            }

            float sample = 0.0F;
            for (int p = 0; p < ratios.length; p++) {
                float amplitude = level[p];
                level[p] = amplitude * falloff[p];
                if (amplitude < 1.0E-4F) {
                    continue;
                }
                phase[p] += hz * ratios[p] * dt;
                if (phase[p] > 1.0F) {
                    phase[p] -= (float) Math.floor(phase[p]);
                }
                sample += Waveform.sine(phase[p]) * amplitude;
            }
            sample *= env;

            left[i] += sample * lGain;
            right[i] += sample * rGain;
            send[i] += sample * sendAmount;

            time += dt;
        }
        return true;
    }

    // -------------------------------------------------------------- presets

    /** A struck bronze gong. Inharmonic, long tail, heavy reverb. Success and reveals. */
    public static ToneVoice gong(float hz, float gain, float pan) {
        return new ToneVoice(hz,
                new float[]{1.0F, 2.76F, 5.40F, 8.93F, 13.34F},
                new float[]{1.0F, 0.62F, 0.38F, 0.22F, 0.12F},
                new float[]{2.6F, 1.7F, 1.1F, 0.7F, 0.45F},
                0.004F, gain, pan, 0.62F, 0, 0, 0, 0);
    }

    /** Softer temple bell, for lighter accents. */
    public static ToneVoice bell(float hz, float gain, float pan) {
        return new ToneVoice(hz,
                new float[]{1.0F, 2.0F, 3.01F, 4.17F, 5.43F},
                new float[]{1.0F, 0.45F, 0.28F, 0.16F, 0.09F},
                new float[]{1.5F, 1.0F, 0.7F, 0.5F, 0.35F},
                0.003F, gain, pan, 0.5F, 0, 0, 0, 0);
    }

    /** Breathy sustained chant. Slow attack, gentle vibrato. The holy layer. */
    public static ToneVoice choir(float hz, float gain, float pan, float seconds) {
        return new ToneVoice(hz,
                new float[]{1.0F, 2.0F, 3.0F, 4.0F, 5.0F, 6.0F},
                new float[]{1.0F, 0.50F, 0.33F, 0.20F, 0.12F, 0.07F},
                new float[]{seconds, seconds, seconds * 0.9F, seconds * 0.8F,
                        seconds * 0.7F, seconds * 0.6F},
                0.35F, gain, pan, 0.55F, 0, 0, 5.2F, 0.004F);
    }

    /** Deep tribal drum: a sine with a fast downward pitch sweep. */
    public static ToneVoice drum(float hz, float gain) {
        return new ToneVoice(hz * 2.2F,
                new float[]{1.0F, 1.6F},
                new float[]{1.0F, 0.18F},
                new float[]{0.30F, 0.07F},
                0.001F, gain, 0.0F, 0.16F, hz, 0.045F, 0, 0);
    }

    /**
     * The big one. Same idea as {@link #drum} but with a longer body and a harder knock on the front,
     * so it carries over a full mix instead of sitting politely underneath it.
     */
    public static ToneVoice taiko(float hz, float gain, float pan) {
        return new ToneVoice(hz * 2.6F,
                new float[]{1.0F, 1.5F, 2.9F},
                new float[]{1.0F, 0.34F, 0.14F},
                new float[]{0.46F, 0.12F, 0.045F},
                0.0008F, gain, pan, 0.22F, hz, 0.055F, 0, 0);
    }

    /**
     * A carved log drum. Pitched and woody, with just enough inharmonicity to sound struck - this is
     * what plays the tune under the totem, so it has to hold a note without sounding like a synth.
     */
    public static ToneVoice logDrum(float hz, float gain, float pan) {
        return new ToneVoice(hz,
                new float[]{1.0F, 2.01F, 3.02F, 4.94F},
                new float[]{1.0F, 0.34F, 0.16F, 0.06F},
                new float[]{0.62F, 0.30F, 0.18F, 0.09F},
                0.002F, gain, pan, 0.34F, 0, 0, 0, 0);
    }

    /** Round low note for the bass line. Nearly a pure sine, so it never fights the drums. */
    public static ToneVoice bass(float hz, float gain, float seconds) {
        return new ToneVoice(hz,
                new float[]{1.0F, 2.0F, 3.0F},
                new float[]{1.0F, 0.22F, 0.07F},
                new float[]{seconds, seconds * 0.5F, seconds * 0.3F},
                0.006F, gain, 0.0F, 0.12F, 0, 0, 0, 0);
    }

    /** Hollow wooden knock. Short, dead, no shimmer - the sound of nothing. */
    public static ToneVoice woodBlock(float hz, float gain) {
        return new ToneVoice(hz,
                new float[]{1.0F, 1.58F, 2.31F, 3.05F},
                new float[]{1.0F, 0.55F, 0.30F, 0.15F},
                new float[]{0.11F, 0.08F, 0.055F, 0.04F},
                0.0008F, gain, 0.0F, 0.14F, 0, 0, 0, 0);
    }

    /** Low sustained drone under the whole animation. */
    public static ToneVoice drone(float hz, float gain, float seconds) {
        return new ToneVoice(hz,
                new float[]{1.0F, 2.0F, 2.99F, 4.02F},
                new float[]{1.0F, 0.34F, 0.16F, 0.07F},
                new float[]{seconds, seconds * 0.8F, seconds * 0.6F, seconds * 0.5F},
                0.5F, gain, 0.0F, 0.45F, 0, 0, 3.1F, 0.003F);
    }

    // ------------------------------------------------- the casino end of town

    /**
     * A coin landing on a tray. Bright, metallic, gone in a tenth of a second.
     *
     * <p>The single most recognisable sound on a slot floor, and the reason the cascade after a win
     * works: one of these is a coin, forty of them at falling intervals is a payout.
     */
    public static ToneVoice coin(float hz, float gain, float pan) {
        return new ToneVoice(hz,
                new float[]{1.0F, 2.41F, 3.86F, 6.11F},
                new float[]{1.0F, 0.72F, 0.44F, 0.22F},
                new float[]{0.10F, 0.075F, 0.05F, 0.035F},
                0.0006F, gain, pan, 0.34F, 0, 0, 0, 0);
    }

    /**
     * The bell on top of the machine. Hard strike, metallic partials, a long shimmering tail.
     *
     * <p>Struck in a fast run rather than held: "ding ding ding" is the win, one ding is a noise.
     */
    public static ToneVoice ring(float hz, float gain, float pan) {
        return new ToneVoice(hz,
                new float[]{1.0F, 2.05F, 3.42F, 4.81F, 6.63F},
                new float[]{1.0F, 0.66F, 0.42F, 0.26F, 0.14F},
                new float[]{0.85F, 0.55F, 0.38F, 0.26F, 0.16F},
                0.0015F, gain, pan, 0.55F, 0, 0, 0, 0);
    }

    /** Fanfare horn: a full harmonic stack that swells rather than being struck. */
    public static ToneVoice horn(float hz, float gain, float pan, float seconds) {
        return new ToneVoice(hz,
                new float[]{1.0F, 2.0F, 3.0F, 4.0F, 5.0F, 6.0F, 7.0F},
                new float[]{1.0F, 0.78F, 0.52F, 0.34F, 0.21F, 0.12F, 0.07F},
                new float[]{seconds, seconds * 0.9F, seconds * 0.8F, seconds * 0.7F,
                        seconds * 0.6F, seconds * 0.5F, seconds * 0.4F},
                0.07F, gain, pan, 0.38F, 0, 0, 5.6F, 0.0035F);
    }

    /** Bright plucked string, for a theme that wants a tune rather than a drum to carry the riff. */
    public static ToneVoice pluck(float hz, float gain, float pan) {
        return new ToneVoice(hz,
                new float[]{1.0F, 2.0F, 3.0F, 4.0F, 5.0F},
                new float[]{1.0F, 0.42F, 0.24F, 0.11F, 0.05F},
                new float[]{0.42F, 0.24F, 0.16F, 0.10F, 0.06F},
                0.0012F, gain, pan, 0.30F, 0, 0, 0, 0);
    }

    /**
     * A rising tone under an anticipation spin.
     *
     * <p>Glides up a fifth over its life and never resolves on its own - the mask breaking is what
     * resolves it. Ascending pitch is the oldest trick in the book for "something is about to
     * happen", and it works because it does not tell you what.
     */
    public static ToneVoice riser(float hz, float gain, float seconds) {
        return new ToneVoice(hz,
                new float[]{1.0F, 2.0F, 3.0F},
                new float[]{1.0F, 0.34F, 0.14F},
                new float[]{seconds * 1.6F, seconds * 1.3F, seconds},
                seconds * 0.55F, gain, 0.0F, 0.45F, hz * 1.5F, seconds, 6.5F, 0.006F);
    }

    /**
     * Sub-bass swell. Felt more than heard, which is exactly what a low rumble under a build is for.
     */
    public static ToneVoice sub(float hz, float gain, float seconds) {
        return new ToneVoice(hz,
                new float[]{1.0F, 2.0F},
                new float[]{1.0F, 0.12F},
                new float[]{seconds, seconds * 0.4F},
                seconds * 0.35F, gain, 0.0F, 0.10F, 0, 0, 0, 0);
    }

    /**
     * The sub under an impact: a sine falling through the floor.
     *
     * <p>Felt more than heard, and the half of a drop that a small speaker cannot reproduce but a
     * pair of headphones can. Two octaves of glide downward in half a second, which is far enough
     * that the ear stops tracking it as a note and starts reading it as weight.
     */
    public static ToneVoice sweepDown(float hz, float gain, float seconds) {
        return new ToneVoice(hz,
                new float[]{1.0F, 2.0F},
                new float[]{1.0F, 0.10F},
                new float[]{seconds, seconds * 0.35F},
                0.0015F, gain, 0.0F, 0.08F, hz * 0.25F, seconds * 0.85F, 0, 0);
    }

    /** Deflating tone: glides <em>down</em> a fourth. The sound of not getting it. */
    public static ToneVoice sag(float hz, float gain, float seconds) {
        return new ToneVoice(hz,
                new float[]{1.0F, 2.0F, 3.01F},
                new float[]{1.0F, 0.30F, 0.12F},
                new float[]{seconds, seconds * 0.7F, seconds * 0.5F},
                0.02F, gain, 0.0F, 0.40F, hz * 0.75F, seconds * 0.8F, 0, 0);
    }
}
