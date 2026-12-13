package com.butcher.skymaxx.synth;

import java.util.Arrays;

/**
 * Schroeder reverb: four parallel comb filters into two allpasses.
 *
 * <p>Cheap, and it is most of what makes the gongs sound like they are ringing inside a stone temple
 * rather than in a vacuum. Kept separate from the engine so the sound design can be rendered and
 * auditioned offline.
 */
public final class Reverb {

    private final float[][] combBuf = new float[4][];
    private final int[] combIdx = new int[4];
    private final float[] combFb = new float[4];
    private final float[] combStore = new float[4];

    private final float[][] apBuf = new float[2][];
    private final int[] apIdx = new int[2];

    private static final float DAMP = 0.28F;
    private static final float WET = 0.34F;

    public Reverb(float sampleRate) {
        int[] combLen = {1687, 1801, 2053, 2251};
        int[] apLen = {389, 127};
        for (int i = 0; i < 4; i++) {
            combBuf[i] = new float[Math.max(16, (int) (combLen[i] * sampleRate / 44100.0F))];
            combFb[i] = 0.80F - i * 0.015F;
        }
        for (int i = 0; i < 2; i++) {
            apBuf[i] = new float[Math.max(8, (int) (apLen[i] * sampleRate / 44100.0F))];
        }
    }

    public void reset() {
        for (float[] b : combBuf) {
            Arrays.fill(b, 0.0F);
        }
        for (float[] b : apBuf) {
            Arrays.fill(b, 0.0F);
        }
        Arrays.fill(combStore, 0.0F);
    }

    /** Adds the reverberated {@code send} bus into the dry stereo buffers. */
    public void process(float[] send, float[] left, float[] right, int frames) {
        for (int i = 0; i < frames; i++) {
            float in = send[i] * 0.22F;
            float acc = 0.0F;

            for (int c = 0; c < 4; c++) {
                float[] buf = combBuf[c];
                int idx = combIdx[c];
                float y = buf[idx];
                combStore[c] = y * (1.0F - DAMP) + combStore[c] * DAMP;
                buf[idx] = in + combStore[c] * combFb[c];
                combIdx[c] = (idx + 1) % buf.length;
                acc += y;
            }

            for (int a = 0; a < 2; a++) {
                float[] buf = apBuf[a];
                int idx = apIdx[a];
                float y = buf[idx];
                float v = acc + y * 0.5F;
                buf[idx] = v;
                apIdx[a] = (idx + 1) % buf.length;
                acc = y - v * 0.5F;
            }

            // Slight decorrelation so the tail sits wide rather than dead centre.
            left[i] += acc * WET;
            right[i] += acc * WET * 0.86F;
        }
    }
}
