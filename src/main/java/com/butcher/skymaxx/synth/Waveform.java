package com.butcher.skymaxx.synth;

/**
 * A sine table, and the reason the sound stopped cutting out.
 *
 * <p>Every voice used to call {@link Math#sin} and {@link Math#exp} once per partial per sample. A
 * busy moment - the drum bed, the rotation ticks, a gong and its reverb tail - is comfortably thirty
 * voices of five partials each, which is over six million transcendental calls a second on the audio
 * thread. Miss the deadline once and the output line runs dry, which is heard as a click or a gap.
 *
 * <p>A 4096 entry table with linear interpolation is inaudible against 16 bit output and roughly
 * twenty times cheaper. Decay envelopes get the same treatment from the other direction: an
 * exponential decay is a constant multiply per sample, so it only needs one {@code exp} per voice.
 */
public final class Waveform {

    private static final int BITS = 12;
    private static final int SIZE = 1 << BITS;
    private static final int MASK = SIZE - 1;

    /** One extra entry so interpolation never has to wrap the index. */
    private static final float[] SINE = new float[SIZE + 1];

    static {
        for (int i = 0; i <= SIZE; i++) {
            SINE[i] = (float) Math.sin(2.0 * Math.PI * i / SIZE);
        }
    }

    private Waveform() {
    }

    /**
     * Sine of a phase measured in turns rather than radians. Any finite value is accepted; the
     * fractional part is what matters.
     */
    public static float sine(float turns) {
        float wrapped = turns - (float) Math.floor(turns);
        float scaled = wrapped * SIZE;
        int index = (int) scaled;
        float frac = scaled - index;
        index &= MASK;
        return SINE[index] + (SINE[index + 1] - SINE[index]) * frac;
    }

    /**
     * Per sample multiplier for an exponential decay with the given time constant, so a voice can
     * fall away with one multiply instead of an {@code exp} per sample.
     */
    public static float decayPerSample(float seconds, float sampleRate) {
        return (float) Math.exp(-1.0 / (Math.max(0.005F, seconds) * sampleRate));
    }
}
