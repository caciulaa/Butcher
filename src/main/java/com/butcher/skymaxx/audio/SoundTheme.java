package com.butcher.skymaxx.audio;

import com.butcher.skymaxx.synth.NoiseVoice;
import com.butcher.skymaxx.synth.ToneVoice;
import com.butcher.skymaxx.synth.Voice;

/**
 * The palette of instruments: the classic gambling one, and only that one.
 *
 * <p>There used to be three - a jungle, a temple and this slot floor - and a button that cycled them.
 * On 2026-09-14 the other two and the button went: the classic cabinet is the sound of the mod.
 *
 * <p>What a theme decides is <em>which instrument plays each role</em> and <em>what notes exist</em>
 * - the scale, the root, and which degree each mask of the totem centres on. What it deliberately
 * does not decide is the arrangement: the tempo ramp, the riff, the anticipation build, the payout
 * cascade and every decision about when a thing happens all live in {@link AudioDirector} and in
 * {@link BoaAudio}. Kept as its own type rather than folded into them, so the arrangement keeps
 * asking for "the landing" or "a coin" rather than naming a synth preset in two hundred places.
 *
 * <p>{@link #CLASSIC} - a slot floor. Mechanical detents instead of wooden ticks, plucked bells for
 * the riff, the bell on top of the cabinet when a mask lands, coins for the payout, and a
 * <em>major</em> pentatonic underneath so everything reads as good news.
 */
public enum SoundTheme {

    /** The slot floor: detents, bells, coins, and a major pentatonic so nothing sounds like bad news. */
    CLASSIC {
        /** Major pentatonic in just ratios. Every interval in it is consonant, which is the point. */
        private static final float[] SCALE = {
                1.0F, 1.125F, 1.25F, 1.5F, 1.6667F,
                2.0F, 2.25F, 2.5F, 3.0F, 3.3333F,
                4.0F, 4.5F, 5.0F, 6.0F, 6.6667F
        };

        @Override
        public float root() {
            return 146.83F;
        }

        @Override
        public float[] scale() {
            return SCALE;
        }

        @Override
        public int[] tierDegrees() {
            return new int[]{0, 2, 3, 5};
        }

        @Override
        public Voice hit(float hz, float gain, float pan) {
            return ToneVoice.drum(hz * 0.82F, gain * 0.92F);
        }

        @Override
        public Voice tom(float hz, float gain) {
            return ToneVoice.drum(hz, gain * 0.85F);
        }

        @Override
        public Voice accent(float gain, float pan) {
            return NoiseVoice.detent(gain * 1.25F, pan);
        }

        @Override
        public Voice hat(float gain, float pan) {
            return NoiseVoice.detent(gain * 0.85F, pan);
        }

        @Override
        public Voice lead(float hz, float gain, float pan) {
            return ToneVoice.pluck(hz * 2.0F, gain * 1.15F, pan);
        }

        @Override
        public Voice bass(float hz, float gain, float seconds) {
            return ToneVoice.bass(hz, gain, seconds);
        }

        @Override
        public Voice land(float hz, float gain, float pan) {
            return ToneVoice.ring(hz * 2.0F, gain, pan);
        }

        @Override
        public Voice tick(float hz, float gain) {
            return NoiseVoice.detent(gain * 1.6F, 0.0F);
        }

        @Override
        public Voice deadWood(float hz, float gain) {
            return ToneVoice.sag(hz * 1.4F, gain * 0.85F, 0.5F);
        }

        @Override
        public Voice pad(float hz, float gain, float pan, float seconds) {
            return ToneVoice.horn(hz, gain * 0.9F, pan, seconds);
        }

        @Override
        public Voice sparkle(float hz, float gain, float pan) {
            return ToneVoice.coin(hz, gain * 1.2F, pan);
        }

        @Override
        public Voice drone(float hz, float gain, float seconds) {
            return ToneVoice.sub(hz, gain * 0.85F, seconds);
        }

        @Override
        public Voice air(float gain, float pan, float seconds) {
            return NoiseVoice.sizzle(gain * 0.55F, seconds);
        }
    };

    // ------------------------------------------------------------------ notes

    /**
     * Output trim against the mix.
     *
     * <p>1: the slot floor was the light palette the others used to be trimmed down to, and it is
     * what {@code Voice.HEADROOM} was measured against. See {@code tools/RenderAudio.java}.
     */
    public float trim() {
        return 1.0F;
    }

    /** Base pitch everything is derived from. */
    public abstract float root();

    /** Frequency ratios above the root, three octaves of whatever mode the theme is in. */
    public abstract float[] scale();

    /** Scale degree each mask of the totem centres on, bottom to top. */
    public abstract int[] tierDegrees();

    /**
     * The degrees a celebration is built out of: a landing chord, and the chord under the payout.
     *
     * <p>Separate from {@link #scale()} because a scale is a set of notes and a chord is a choice
     * among them. Almost everything positive on a slot floor is written in a major key for the
     * obvious reason, and the major pentatonic here simply takes the triad.
     *
     * <p>Four degrees, root first, and callers may use as many of them as the moment deserves.
     */
    public int[] chordDegrees() {
        return new int[]{0, 2, 3, 5};
    }

    /** Pitch of one tier: the totem climbs the scale as it is built. */
    public float tierHz(int tier) {
        int[] degrees = tierDegrees();
        return root() * scale()[degrees[Math.max(0, Math.min(degrees.length - 1, tier))]];
    }

    // ------------------------------------------------------------------ roles

    /** The downbeat. Whatever this theme hits hardest. */
    public abstract Voice hit(float hz, float gain, float pan);

    /** Lighter drum for the backbeat and the fills. */
    public abstract Voice tom(float hz, float gain);

    /** Transient on top of a drum hit, to give it an edge. */
    public abstract Voice accent(float gain, float pan);

    /** Offbeat ticker: shaker, hat, detent. */
    public abstract Voice hat(float gain, float pan);

    /** The instrument that plays the riff. */
    public abstract Voice lead(float hz, float gain, float pan);

    /** The bass line. */
    public abstract Voice bass(float hz, float gain, float seconds);

    /** A mask landing carved side up. The single most important sound in the animation. */
    public abstract Voice land(float hz, float gain, float pan);

    /** One click of rotation. Tied to the motion, so these arrive in bursts and then stop. */
    public abstract Voice tick(float hz, float gain);

    /** A mask landing bare. No tail and no shimmer: the sound of nothing. */
    public abstract Voice deadWood(float hz, float gain);

    /** Sustained harmony under a reveal. */
    public abstract Voice pad(float hz, float gain, float pan, float seconds);

    /** One grain of a payout cascade: a coin, a bell, a chime. */
    public abstract Voice sparkle(float hz, float gain, float pan);

    /** The low bed under the whole animation. */
    public abstract Voice drone(float hz, float gain, float seconds);

    /** Wide noise wash: breath, air, sizzle. */
    public abstract Voice air(float gain, float pan, float seconds);
}
