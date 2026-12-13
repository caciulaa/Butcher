package com.butcher.skymaxx.synth;

/**
 * An Aztec death whistle: air forced through a clay chamber that cannot settle on a note.
 *
 * <p>Modelled on a recording of a real one the user sent on 2026-09-18 ("make the tiki scare sound more
 * like the mp3"), measured rather than guessed at. That blast is about three and a half seconds long and
 * is two sounds at once, one handing over to the other:
 *
 * <ul>
 *   <li><b>The shriek.</b> A narrow, rough band high up - about 1.85 kHz in the recording - that it leaps
 *       to in a tenth of a second and holds for most of the blast, drooping a few percent. It is not a
 *       clean note: sidebands sixty to eighty hertz either side of it beat against it, which is the
 *       rasp that makes it a scream rather than a whistle, and the whole band is thick with breath.</li>
 *   <li><b>The moan.</b> A lower tone - about 1.15 kHz, with a little of its octave - that sits well
 *       under the shriek while it lasts, takes over two thirds of the way through, and sags about ten
 *       percent before the air runs out, falling further as it goes.</li>
 * </ul>
 *
 * <p>Over both, the level never holds still: it flickers with the turbulence in the chamber, sags to
 * about half by the middle, surges once more just before the end, and cuts off in a fifth of a second.
 * There is almost nothing above the octave of the moan. The whistle this replaced had five harmonics on
 * one sweeping pitch and reached past ten kilohertz, which is the difference between a siren and this.
 *
 * <p>The band-passes are the same state variable filter as {@link NoiseVoice}. The highest cutoff is a
 * few kilohertz at a resonance of 14, far inside the stable range, and the coefficients are worked out
 * every few samples rather than every one.
 */
public final class DeathWhistleVoice implements Voice {

    private static final int COEFFICIENT_EVERY = 16;
    private static final float RESONANCE = 14.0F;

    /** The leap from well under the shriek up to it, as a fraction of the blast. */
    private static final float LEAP = 0.035F;
    /** Where the shriek starts to give way to the moan, and where the moan has the whistle. */
    private static final float HANDOVER_FROM = 0.60F;
    private static final float HANDOVER_TO = 0.74F;
    /** Where the last surge peaks. */
    private static final float SURGE_AT = 0.95F;
    /** The cut-off at the end, in seconds. */
    private static final float RELEASE_SECONDS = 0.20F;
    /** Where the leap starts, against the shriek. */
    private static final float LEAP_FROM = 0.58F;
    /** How far the shriek droops while it holds, and the moan sags after it takes over. */
    private static final float SHRIEK_DROOP = 0.035F;
    private static final float MOAN_SAG = 0.10F;
    /** How far the pitch falls as the air runs out. */
    private static final float RELEASE_FALL = 0.20F;
    /** The rasp: how fast the shriek beats, and how deep. */
    private static final float RASP_HZ = 66.0F;
    private static final float RASP_DEPTH = 0.80F;
    /** The one-pole that darkens the noise the air is made of: about 2.5 kHz. */
    private static final float AIR_DARKEN = 0.30F;
    /**
     * The breath through each resonance, against its tone. Measured: the band-passes ring up to many
     * times their input at resonance, so these are small numbers for an equal share.
     */
    private static final float SHRIEK_AIR_SCALE = 0.010F;
    private static final float MOAN_AIR_SCALE = 0.050F;

    private final float shriekHz;
    private final float moanHz;
    private final float seconds;
    private final float gain;
    private final float pan;
    private final float sendAmount;
    /** How hard the whistle is overblown: 1 clean, above it saturated. See the grit constructor. */
    private final float drive;
    private final float driveNorm;

    private float time;
    private float shriekPhase;
    private float shriekOctave;
    private float moanPhase;
    private float moanOctave;
    private float raspPhase;
    private float pitchDrift;
    private float raspDrift;
    private float flicker;
    private float breathLow;
    private final float[] shriekBand = new float[2];
    private final float[] shriekOuter = new float[2];
    private final float[] moanBand = new float[2];
    private float shriekCoefficient;
    private float moanCoefficient;
    private int sinceCoefficient;
    private int noise;

    private static final java.util.concurrent.atomic.AtomicInteger SEED =
            new java.util.concurrent.atomic.AtomicInteger(0x2545F491);

    /**
     * @param shriekHz where the high band screams; the recording's is about 1850
     * @param moanHz   the lower tone under it, which takes over; the recording's is about 1150
     * @param seconds  how long the blast lasts before the cut-off; the recording's is about 3.5
     * @param gain     level against the rest of the mix
     * @param pan      -1 left to 1 right
     * @param send     how much goes to the reverb - a lot, for a scream down a corridor
     */
    public DeathWhistleVoice(float shriekHz, float moanHz, float seconds, float gain, float pan, float send) {
        this(shriekHz, moanHz, seconds, gain, pan, send, 0.0F);
    }

    /**
     * The same whistle, overblown.
     *
     * @param grit 0 for the whistle as recorded; up to 1 for one blown so hard it breaks up - saturated,
     *             so it gains harsh overtones and loses its dynamics, which is most of what makes a scream
     *             sound louder than it measures (asked for 2026-09-18: "louder and scarier")
     */
    public DeathWhistleVoice(float shriekHz, float moanHz, float seconds, float gain, float pan, float send,
                             float grit) {
        this.shriekHz = shriekHz;
        this.moanHz = moanHz;
        this.seconds = Math.max(0.1F, seconds);
        this.gain = gain;
        this.pan = pan;
        this.sendAmount = send;
        this.drive = 1.0F + 3.0F * Math.max(0.0F, Math.min(1.0F, grit));
        this.driveNorm = (float) Math.tanh(drive);
        this.noise = SEED.addAndGet(0x6D2B79F5) | 1;
    }

    @Override
    public boolean render(float[] left, float[] right, float[] send, int frames, float sampleRate) {
        float dt = 1.0F / sampleRate;
        float lifetime = seconds + RELEASE_SECONDS;
        float lGain = gain * (1.0F - Math.max(0.0F, pan));
        float rGain = gain * (1.0F + Math.min(0.0F, pan));
        float q = 1.0F / RESONANCE;

        for (int i = 0; i < frames; i++) {
            if (time >= lifetime) {
                return false;
            }
            float u = Math.min(1.0F, time / seconds);
            float out = time > seconds ? (time - seconds) / RELEASE_SECONDS : 0.0F;

            noise ^= noise << 13;
            noise ^= noise >>> 17;
            noise ^= noise << 5;
            float white = noise * 4.6566129E-10F;
            // Three slow random walks: where the pitch is drifting, how fast the rasp beats, and the
            // flicker of the turbulence on the level.
            pitchDrift += (white - pitchDrift) * 0.0016F;
            raspDrift += (white - raspDrift) * 0.0009F;
            flicker += (white - flicker) * 0.0045F;

            // The shriek: a leap up to it, then a slow droop, both wandering a percent or two.
            float leap = u < LEAP ? 1.0F - (1.0F - u / LEAP) * (1.0F - u / LEAP) : 1.0F;
            float droop = smooth((u - LEAP) / (HANDOVER_TO - LEAP));
            float fall = 1.0F - RELEASE_FALL * out;
            float drift = 1.0F + 0.7F * pitchDrift;
            float hiHz = shriekHz * (LEAP_FROM + (1.0F - LEAP_FROM) * leap) * (1.0F - SHRIEK_DROOP * droop)
                    * drift * fall;
            float loHz = moanHz * (1.0F - MOAN_SAG * smooth((u - HANDOVER_FROM) / (1.0F - HANDOVER_FROM)))
                    * (1.0F + 0.5F * pitchDrift) * fall;

            // Which of the two has the whistle.
            float handover = smooth((u - HANDOVER_FROM) / (HANDOVER_TO - HANDOVER_FROM));
            float shriekLevel = Math.min(1.0F, u / LEAP) * (1.0F - 0.84F * handover);
            float moanLevel = u < LEAP ? 0.85F - 0.69F * (u / LEAP) : 0.16F + 0.84F * handover;

            // The breath running out: full at the leap, about half by the middle, one more surge just
            // before the end, and then gone in a fifth of a second.
            float body = 1.0F - 0.38F * smooth(u / 0.55F);
            float surge = 0.30F * bump((u - SURGE_AT) / 0.07F);
            float attack = Math.min(1.0F, time / 0.045F);
            float release = out > 0.0F ? (1.0F - out) * (1.0F - out) : 1.0F;
            float turbulence = Math.max(0.35F, 1.0F + 9.0F * flicker);
            float env = attack * (body + surge) * release * turbulence;

            // The shriek's tone, rasped: beaten sixty-odd times a second, which puts the sidebands
            // either side of it that the recording has.
            shriekPhase = wrap(shriekPhase + hiHz * dt);
            shriekOctave = wrap(shriekOctave + 2.0F * hiHz * dt);
            raspPhase = wrap(raspPhase + RASP_HZ * (1.0F + 14.0F * raspDrift) * dt);
            float rasp = 1.0F - RASP_DEPTH * (0.5F + 0.5F * Waveform.sine(raspPhase));
            float shriekTone = (Waveform.sine(shriekPhase) + 0.08F * Waveform.sine(shriekOctave)) * rasp;

            moanPhase = wrap(moanPhase + loHz * dt);
            moanOctave = wrap(moanOctave + 2.0F * loHz * dt);
            float moanTone = Waveform.sine(moanPhase) + 0.22F * Waveform.sine(moanOctave);

            // The air in the chamber, screaming along at each pitch. The noise is darkened first and the
            // shriek's goes through its resonance twice: a single two-pole band-pass fed white noise
            // leaks enough through its skirts to put the brightness of the whole blast up past five
            // kilohertz, where the recording has next to nothing.
            if (sinceCoefficient-- <= 0) {
                sinceCoefficient = COEFFICIENT_EVERY;
                shriekCoefficient = 2.0F * (float) Math.sin(Math.PI * Math.min(0.11F, hiHz / sampleRate));
                moanCoefficient = 2.0F * (float) Math.sin(Math.PI * Math.min(0.11F, loHz / sampleRate));
            }
            breathLow += (white - breathLow) * AIR_DARKEN;
            float shriekAir = band(shriekOuter, band(shriekBand, breathLow, shriekCoefficient, q),
                    shriekCoefficient, q) * SHRIEK_AIR_SCALE;
            float moanAir = band(moanBand, breathLow, moanCoefficient, q) * MOAN_AIR_SCALE;

            float sample = env * (shriekLevel * (0.62F * shriekTone + shriekAir)
                    + moanLevel * (0.55F * moanTone + moanAir));
            if (drive > 1.0F) {
                sample = (float) Math.tanh(sample * drive) / driveNorm;
            }

            left[i] += sample * lGain;
            right[i] += sample * rGain;
            send[i] += sample * sendAmount;

            time += dt;
        }
        return true;
    }

    /** One step of a band-pass on {@code state} = {low, band}; returns the band. */
    private static float band(float[] state, float in, float coefficient, float q) {
        float high = in - state[0] - q * state[1];
        state[1] += coefficient * high;
        state[0] += coefficient * state[1];
        return state[1];
    }

    private static float smooth(float x) {
        x = x < 0.0F ? 0.0F : (x > 1.0F ? 1.0F : x);
        return x * x * (3.0F - 2.0F * x);
    }

    /** 1 at zero, easing to nothing at plus or minus one. */
    private static float bump(float x) {
        float a = Math.abs(x);
        return a >= 1.0F ? 0.0F : 1.0F - smooth(a);
    }

    private static float wrap(float phase) {
        return phase >= 1.0F ? phase - (float) Math.floor(phase) : phase;
    }
}
