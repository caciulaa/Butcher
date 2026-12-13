package com.butcher.skymaxx.synth;

/**
 * The jackpot bell: a clapper hammering a pair of metal gongs twenty times a second - the ring a
 * cabinet makes when it pays the top prize, that goes on and on until somebody comes to reset it.
 *
 * <p>Two bells a minor third apart, one either side, because the real thing is two domes and the
 * beating between them is half of what makes it a ring rather than a tone. Their partials are the
 * inharmonic ratios of a struck bronze plate. Every strike kicks each partial back up to full and it
 * dies away in under a tenth of a second, so the level is a fast saw-tooth of hits riding on a tone
 * that never quite stops - which is exactly what "rrrrring" is. The clapper wanders a little in
 * speed, the way a mechanical one does. When the ringing stops the domes are left to ring out.
 */
public final class AlarmBellVoice implements Voice {

    private static final float[] RATIOS = {1.0F, 2.76F, 5.40F, 8.93F};
    private static final float[] AMPS = {1.0F, 0.62F, 0.34F, 0.18F};
    private static final float AMP_SUM = 2.14F;

    private final float hz;
    private final float seconds;
    private final float strikesPerSecond;
    private final float gain;
    private final float send;

    private final float[] phaseA = new float[RATIOS.length];
    private final float[] phaseB = new float[RATIOS.length];
    private final float[] levelA = new float[RATIOS.length];
    private final float[] levelB = new float[RATIOS.length];
    private float time;
    private float untilStrike;
    private boolean strikeA = true;
    private float click;
    private int noise = 0x3C6EF372;

    /**
     * @param hz               the lower bell's pitch; the other is a minor third above it
     * @param seconds          how long the clapper hammers before the bells are left to ring out
     * @param strikesPerSecond how fast it hammers
     * @param gain             level against the rest of the mix
     * @param send             reverb
     */
    public AlarmBellVoice(float hz, float seconds, float strikesPerSecond, float gain, float send) {
        this.hz = hz;
        this.seconds = seconds;
        this.strikesPerSecond = strikesPerSecond;
        this.gain = gain;
        this.send = send;
    }

    @Override
    public boolean render(float[] left, float[] right, float[] sendBus, int frames, float sampleRate) {
        float dt = 1.0F / sampleRate;
        float hitDecay = Waveform.decayPerSample(0.085F, sampleRate);
        float tailDecay = Waveform.decayPerSample(0.9F, sampleRate);
        float clickDecay = Waveform.decayPerSample(0.004F, sampleRate);
        float lifetime = seconds + 3.0F;

        for (int i = 0; i < frames; i++) {
            if (time >= lifetime) {
                return false;
            }
            boolean ringing = time < seconds;
            if (ringing) {
                untilStrike -= dt;
                if (untilStrike <= 0.0F) {
                    // The clapper alternates between the two domes, and drifts a little in speed.
                    float wobble = 1.0F + 0.08F * Waveform.sine(1.7F * time);
                    untilStrike += 1.0F / (strikesPerSecond * wobble);
                    float[] level = strikeA ? levelA : levelB;
                    for (int p = 0; p < RATIOS.length; p++) {
                        level[p] = AMPS[p];
                    }
                    strikeA = !strikeA;
                    click = 1.0F;
                }
            }
            float decay = ringing ? hitDecay : tailDecay;

            float a = 0.0F;
            float b = 0.0F;
            for (int p = 0; p < RATIOS.length; p++) {
                phaseA[p] += hz * RATIOS[p] * dt;
                if (phaseA[p] > 1.0F) {
                    phaseA[p] -= (float) Math.floor(phaseA[p]);
                }
                phaseB[p] += hz * 1.189F * RATIOS[p] * dt;
                if (phaseB[p] > 1.0F) {
                    phaseB[p] -= (float) Math.floor(phaseB[p]);
                }
                a += Waveform.sine(phaseA[p]) * levelA[p];
                b += Waveform.sine(phaseB[p]) * levelB[p];
                // A struck dome keeps a floor of ring under the hits while the clapper is going.
                levelA[p] = Math.max(levelA[p] * decay, ringing ? AMPS[p] * 0.22F : 0.0F);
                levelB[p] = Math.max(levelB[p] * decay, ringing ? AMPS[p] * 0.22F : 0.0F);
            }
            a /= AMP_SUM;
            b /= AMP_SUM;

            noise ^= noise << 13;
            noise ^= noise >>> 17;
            noise ^= noise << 5;
            float tick = noise * 4.6566129E-10F * click * 0.35F;
            click *= clickDecay;

            float fadeIn = Math.min(1.0F, time / 0.01F);
            float l = (a * 0.85F + b * 0.45F + tick) * fadeIn;
            float r = (b * 0.85F + a * 0.45F + tick) * fadeIn;
            left[i] += l * gain;
            right[i] += r * gain;
            sendBus[i] += (l + r) * 0.5F * send;

            time += dt;
        }
        return true;
    }
}
