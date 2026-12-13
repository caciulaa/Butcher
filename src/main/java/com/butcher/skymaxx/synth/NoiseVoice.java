package com.butcher.skymaxx.synth;

/**
 * Filtered noise: shakers, rainsticks, breath and whooshes.
 *
 * <p>Uses a state variable filter whose cutoff sweeps across the life of the voice, which is what
 * turns flat static into something that sounds like air moving.
 *
 * <p>Like {@link ToneVoice} this avoids per-sample transcendentals on the audio thread: the filter
 * coefficient is worked out at both ends of the sweep and interpolated between, the envelope is a
 * constant multiply, and the noise comes from an inline xorshift rather than a shared generator.
 */
public class NoiseVoice implements Voice {

    private final float cutoffStart;
    private final float cutoffEnd;
    private final float resonance;
    private final boolean bandpass;

    private final float attack;
    private final float decay;
    private final float gain;
    private final float pan;
    private final float sendAmount;

    private float low;
    private float band;
    private float time;

    /** Per-voice xorshift state, seeded so two shakers on the same step are not identical. */
    private int noise;

    private static final java.util.concurrent.atomic.AtomicInteger SEED =
            new java.util.concurrent.atomic.AtomicInteger(0x9E3779B9);

    private boolean prepared;
    private float coefficientStart;
    private float coefficientEnd;
    private float envelopeFalloff;
    private float envelope = 1.0F;

    public NoiseVoice(float cutoffStart, float cutoffEnd, float resonance, boolean bandpass,
                      float attack, float decay, float gain, float pan, float send) {
        this.cutoffStart = cutoffStart;
        this.cutoffEnd = cutoffEnd;
        this.resonance = resonance;
        this.bandpass = bandpass;
        this.attack = Math.max(0.0005F, attack);
        this.decay = decay;
        this.gain = gain;
        this.pan = pan;
        this.sendAmount = send;
        this.noise = SEED.addAndGet(0x6D2B79F5) | 1;
    }

    @Override
    public boolean render(float[] left, float[] right, float[] send, int frames, float sampleRate) {
        if (!prepared) {
            prepared = true;
            coefficientStart = coefficient(cutoffStart, sampleRate);
            coefficientEnd = coefficient(cutoffEnd, sampleRate);
            envelopeFalloff = Waveform.decayPerSample(decay, sampleRate);
        }

        float dt = 1.0F / sampleRate;
        float lifetime = attack + decay * 3.0F;
        float lGain = gain * (1.0F - Math.max(0.0F, pan));
        float rGain = gain * (1.0F + Math.min(0.0F, pan));
        float q = 1.0F / Math.max(0.5F, resonance);

        for (int i = 0; i < frames; i++) {
            if (time >= lifetime) {
                return false;
            }
            float env;
            if (time < attack) {
                env = time / attack;
            } else {
                envelope *= envelopeFalloff;
                env = envelope;
                if (env < 1.0E-4F) {
                    return false;
                }
            }

            float k = Math.min(1.0F, time / Math.max(0.01F, lifetime));
            float f = coefficientStart + (coefficientEnd - coefficientStart) * k;

            // xorshift32: plenty random for noise and free compared to a shared generator.
            noise ^= noise << 13;
            noise ^= noise >>> 17;
            noise ^= noise << 5;
            float input = noise * 4.6566129E-10F;

            float high = input - low - q * band;
            band += f * high;
            low += f * band;

            float sample = (bandpass ? band : low) * env;

            left[i] += sample * lGain;
            right[i] += sample * rGain;
            send[i] += sample * sendAmount;

            time += dt;
        }
        return true;
    }

    private static float coefficient(float cutoff, float sampleRate) {
        return 2.0F * (float) Math.sin(Math.PI * Math.min(0.45F, cutoff / sampleRate));
    }

    // -------------------------------------------------------------- presets

    /** Dry seed shaker. */
    public static NoiseVoice shaker(float gain, float pan) {
        return new NoiseVoice(5200F, 7400F, 1.1F, true, 0.001F, 0.035F, gain, pan, 0.2F);
    }

    /** Air moving past you as a mask begins to turn. */
    public static NoiseVoice whoosh(float gain, float seconds) {
        return new NoiseVoice(380F, 1900F, 2.4F, true, seconds * 0.35F, seconds * 0.4F,
                gain, 0.0F, 0.5F);
    }

    /** Long breathy wash, the spirit layer under reveals. */
    public static NoiseVoice breath(float gain, float pan, float seconds) {
        return new NoiseVoice(900F, 320F, 1.6F, true, seconds * 0.4F, seconds * 0.6F,
                gain, pan, 0.7F);
    }

    /** Sharp transient for the stamp impact. */
    public static NoiseVoice slap(float gain) {
        return new NoiseVoice(2600F, 900F, 1.2F, true, 0.0006F, 0.05F, gain, 0.0F, 0.3F);
    }

    /** Snare-ish crack that sits on top of a drum hit and gives it an edge. */
    public static NoiseVoice crack(float gain, float pan) {
        return new NoiseVoice(3400F, 1400F, 1.4F, true, 0.0006F, 0.075F, gain, pan, 0.24F);
    }

    /**
     * The build under an anticipation spin: noise opening upward for the whole life of the voice.
     *
     * <p>Slow attack and a bright end, so it is barely there when it starts and unmissable by the
     * time the mask reaches the corner. Nothing about it resolves - the break does that.
     */
    public static NoiseVoice riser(float gain, float seconds) {
        return new NoiseVoice(260F, 6400F, 2.8F, true, seconds * 0.8F, seconds * 0.30F,
                gain, 0.0F, 0.45F);
    }

    /** Hard mechanical click: a reel dropping into its detent. */
    public static NoiseVoice detent(float gain, float pan) {
        return new NoiseVoice(5600F, 2200F, 1.8F, true, 0.0004F, 0.022F, gain, pan, 0.16F);
    }

    /**
     * The crash under an impact: bright at the front, falling away into a long dark tail.
     *
     * <p>A whoosh is air moving past you and a slap is something hitting something. This is neither:
     * it is the room answering, and it is what makes the break at the corner feel like the mask gave
     * rather than like a click. The sweep runs downward and the tail is long enough to still be there
     * when the landing arrives.
     */
    public static NoiseVoice crash(float gain, float seconds) {
        return new NoiseVoice(8200F, 700F, 1.5F, true, 0.0008F, seconds * 0.42F,
                gain, 0.0F, 0.62F);
    }

    /** Bright metallic wash under a coin cascade. */
    public static NoiseVoice sizzle(float gain, float seconds) {
        return new NoiseVoice(6800F, 4200F, 1.2F, true, seconds * 0.15F, seconds * 0.5F,
                gain, 0.0F, 0.4F);
    }
}
