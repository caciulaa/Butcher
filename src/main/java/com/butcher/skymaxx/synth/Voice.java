package com.butcher.skymaxx.synth;

/** One sounding note. The engine calls {@link #render} until it returns false. */
public interface Voice {

    /**
     * Global headroom every voice is gain-staged against.
     *
     * <p>A busy moment - the drum bed at full tempo, rotation ticks, a landing gong with its choir
     * and the reverb tail, fifty-odd voices at once - stacks up to several times unity, so the mix is
     * scaled to sit under the limiter rather than being squashed by it.
     *
     * <p><b>Measured, not guessed.</b> {@code tools/RenderAudio.java} renders a whole four mask run
     * through the real mixer and reports what came out. At this setting, with the volume slider at
     * 100%, all three themes peak within a decibel of each other - 1.21, 1.21 and 1.11 before the
     * soft clip, 0.908, 0.909 and 0.878 after it - so the limiter takes about 2.5 dB off exactly one
     * transient in a twenty four second run, which is the shape a limiter is supposed to have.
     * Nothing hard clips on any theme or any outcome, and the long term level runs from -22 dBFS RMS
     * for a single mask coming up bare to -14.6 for a full totem: loud for something playing over a
     * game, and still leaving the payout room to be the loudest thing in it.
     *
     * <p>Rerun that tool after any change to the arrangement. Gain staging is the one part of a sound
     * design that cannot be checked by listening, because a mix that is clipping the odd transient
     * sounds like a mix with slightly less punch rather than like a mix with a problem.
     *
     * <p>Lives here rather than on the engine so the sound design can be rendered and measured
     * offline without dragging in Minecraft.
     */
    float HEADROOM = 0.280F;

    /**
     * Adds this voice's output into the dry buffers, and its reverb send into {@code send}.
     *
     * @return false once the voice has finished and can be discarded
     */
    boolean render(float[] left, float[] right, float[] send, int frames, float sampleRate);
}
