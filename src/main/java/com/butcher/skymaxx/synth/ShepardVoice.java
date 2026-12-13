package com.butcher.skymaxx.synth;

/**
 * A Shepard tone: a stack of octaves sliding through a fixed spectral window, which reads as a pitch
 * that rises (or falls) for as long as you let it and never arrives anywhere.
 *
 * <p>This is the anticipation instrument, and it is here because a plain glide is not one. A tone
 * that slides up a fifth has a top: you hear it approach its ceiling, and from that moment the build
 * is over even though the mask is still fighting. The fight at the corner of a turn is
 * <em>indefinite</em> by design - the mask stalls, slips backwards, stalls again - so the sound over
 * it has to be able to climb for as long as that lasts without ever promising an arrival. A Shepard
 * tone does exactly that, and it is the reason the last mask can be given four seconds of build
 * without the build running out.
 *
 * <h2>How it works</h2>
 *
 * <p>Several partials an octave apart all glide upward together. Each one's loudness comes from a
 * bell curve fixed in <em>frequency</em>, not attached to the partial: a partial is silent at the
 * bottom of the range, swells as it climbs through the middle, and fades out again at the top, at
 * which point it wraps round to the bottom and starts again. Because it wraps where it is already
 * inaudible, nothing clicks, and because the loudest part of the spectrum never moves, the ear has
 * nothing to measure the climb against and simply hears "up".
 *
 * <p>A low-pass whose cutoff tracks the sweep sits over the top of it. Without one the illusion is
 * still there but sounds synthetic; with one the tone opens as it rises, which is what makes it read
 * as something approaching rather than as an oscillator.
 *
 * <h2>Cost</h2>
 *
 * <p>Frequencies and window amplitudes need a power of two per partial, which is exactly the kind of
 * per-sample transcendental that used to make the output line run dry - so they are worked out once
 * per block and the amplitudes are interpolated across it. Phase is continuous across the boundary,
 * so stepping the frequency 86 times a second is inaudible on a glide this slow. The inner loop is
 * a table lookup and two multiplies per partial, same as {@link ToneVoice}.
 */
public final class ShepardVoice implements Voice {

    /** Octaves in the stack. Six spans most of what a small speaker can reproduce. */
    private static final int PARTIALS = 6;

    /**
     * Width of the loudness window, in octaves.
     *
     * <p>Exactly half the span of the stack, which is not a round number chosen for tidiness: it is
     * the value that puts the zeroes of the curve on the two ends of the stack. A partial therefore
     * reaches silence precisely as it runs off the top, and comes back on at the bottom from silence,
     * so the wrap that makes the illusion work has nothing audible at it. Any wider and a partial is
     * still sounding when its frequency jumps down six octaves, which is a click.
     */
    private static final float WINDOW = PARTIALS * 0.25F;

    private final float baseHz;
    private final float octavesPerSecond;
    private final float gain;
    private final float pan;
    private final float sendAmount;
    private final float attack;
    private final float sustain;
    private final float release;

    /** Filter cutoff at the start and at the end of the voice, in Hz. */
    private final float cutoffFrom;
    private final float cutoffTo;

    private final float[] phase = new float[PARTIALS];
    private final float[] hz = new float[PARTIALS];
    /** Window amplitude at the start and at the end of the block, interpolated between. */
    private final float[] amp = new float[PARTIALS];
    private final float[] ampAtEnd = new float[PARTIALS];

    private float low;
    private float band;

    private float time;
    private final float lifetime;

    /**
     * @param baseHz           bottom of the octave stack
     * @param octavesPerSecond how fast it climbs; negative falls
     * @param seconds          attack, then hold, then release, in that order
     */
    public ShepardVoice(float baseHz, float octavesPerSecond, float gain, float pan, float send,
                        float attack, float sustain, float release,
                        float cutoffFrom, float cutoffTo) {
        this.baseHz = Math.max(8.0F, baseHz);
        this.octavesPerSecond = octavesPerSecond;
        this.gain = gain;
        this.pan = pan;
        this.sendAmount = send;
        this.attack = Math.max(0.001F, attack);
        this.sustain = Math.max(0.0F, sustain);
        this.release = Math.max(0.01F, release);
        this.cutoffFrom = cutoffFrom;
        this.cutoffTo = cutoffTo;
        this.lifetime = this.attack + this.sustain + this.release;
        // Spread the starting phases so the stack does not begin as one loud in-phase spike.
        for (int p = 0; p < PARTIALS; p++) {
            phase[p] = p * 0.137F;
        }
    }

    @Override
    public boolean render(float[] left, float[] right, float[] send, int frames, float sampleRate) {
        if (time >= lifetime) {
            return false;
        }

        // Once per block: where every partial sits, and how loud the window makes it there.
        float climb = time * octavesPerSecond;
        float blockSeconds = frames / sampleRate;
        for (int p = 0; p < PARTIALS; p++) {
            float octave = wrap(p + climb);
            hz[p] = baseHz * exp2(octave);
            amp[p] = window(octave);
            ampAtEnd[p] = window(wrap(p + (time + blockSeconds) * octavesPerSecond));
        }

        float dt = 1.0F / sampleRate;
        float lGain = gain * (1.0F - Math.max(0.0F, pan));
        float rGain = gain * (1.0F + Math.min(0.0F, pan));
        float step = 1.0F / frames;

        // The cutoff opens with the climb, which is what turns the illusion into a sound. Worked out
        // at both ends of the block and interpolated, like the amplitudes, rather than per sample.
        float fStart = coefficient(cutoffAt(time), sampleRate);
        float fEnd = coefficient(cutoffAt(time + blockSeconds), sampleRate);

        for (int i = 0; i < frames; i++) {
            if (time >= lifetime) {
                return false;
            }
            float env = envelope();
            float k = i * step;

            float sample = 0.0F;
            for (int p = 0; p < PARTIALS; p++) {
                float a = amp[p] + (ampAtEnd[p] - amp[p]) * k;
                if (a < 1.0E-4F) {
                    continue;
                }
                phase[p] += hz[p] * dt;
                if (phase[p] > 1.0F) {
                    phase[p] -= (float) Math.floor(phase[p]);
                }
                sample += Waveform.sine(phase[p]) * a;
            }

            float f = fStart + (fEnd - fStart) * k;
            float high = sample - low - 0.9F * band;
            band += f * high;
            low += f * band;

            float out = low * env;
            left[i] += out * lGain;
            right[i] += out * rGain;
            send[i] += out * sendAmount;

            time += dt;
        }
        return true;
    }

    /** Attack, hold, release. Nothing about it resolves; the mask breaking does that. */
    private float envelope() {
        if (time < attack) {
            float t = time / attack;
            return t * t;
        }
        if (time < attack + sustain) {
            return 1.0F;
        }
        float t = (time - attack - sustain) / release;
        return t >= 1.0F ? 0.0F : (1.0F - t) * (1.0F - t);
    }

    private float cutoffAt(float t) {
        float progress = Math.min(1.0F, Math.max(0.0F, t / lifetime));
        return cutoffFrom + (cutoffTo - cutoffFrom) * progress;
    }

    private static float coefficient(float cutoff, float sampleRate) {
        return 2.0F * Waveform.sine(Math.min(0.45F, cutoff / sampleRate) * 0.5F);
    }

    /** Bell curve in octaves, centred on the middle of the stack and zero at both ends. */
    private static float window(float octave) {
        float d = (octave - PARTIALS * 0.5F) / WINDOW;
        float g = 1.0F - d * d * 0.25F;
        return g <= 0.0F ? 0.0F : g * g;
    }

    private static float wrap(float octave) {
        float w = octave % PARTIALS;
        return w < 0.0F ? w + PARTIALS : w;
    }

    /** Two to the power of, without a library call: an integer shift and a cubic over the fraction. */
    private static float exp2(float x) {
        int whole = (int) Math.floor(x);
        float frac = x - whole;
        // Max error under 0.1% across [0,1), which is a fifth of a cent - inaudible on a glide.
        float f = 1.0F + frac * (0.6934F + frac * (0.2416F + frac * 0.0650F));
        return f * (whole >= 0 ? (1 << whole) : 1.0F / (1 << -whole));
    }

    // -------------------------------------------------------------- presets

    /**
     * The build under a mask fighting at the corner.
     *
     * <p>Climbs for as long as it is given and never lands, so the same voice covers a bottom mask
     * that gives quickly and a top mask that stalls for four seconds.
     */
    public static ShepardVoice riser(float baseHz, float gain, float seconds) {
        return new ShepardVoice(baseHz * 0.25F, 0.62F, gain, 0.0F, 0.42F,
                seconds * 0.45F, seconds * 0.4F, seconds * 0.5F, 420.0F, 5200.0F);
    }

    /**
     * The mirror of it, for reaching the top of the totem and being told no.
     *
     * <p>Falling rather than rising, and dark rather than opening. The near miss is the one moment
     * the machine is built around, and it does not get a wooden knock - it gets the build running
     * backwards.
     */
    public static ShepardVoice faller(float baseHz, float gain, float seconds) {
        return new ShepardVoice(baseHz * 0.25F, -0.75F, gain, 0.0F, 0.5F,
                0.02F, seconds * 0.5F, seconds * 0.6F, 3200.0F, 380.0F);
    }
}
