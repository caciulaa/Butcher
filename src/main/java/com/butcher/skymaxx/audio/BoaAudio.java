package com.butcher.skymaxx.audio;

import com.butcher.skymaxx.config.TikiConfig;
import com.butcher.skymaxx.synth.NoiseVoice;
import com.butcher.skymaxx.synth.ShepardVoice;
import com.butcher.skymaxx.synth.SynthEngine;
import com.butcher.skymaxx.synth.ToneVoice;

/**
 * The Titanoboa's sound: a chamber filling, a rifle, and a snake being shot down to its prize.
 *
 * <p>It plays through the totem's synthesiser, its limiter and its mute, and through the same classic
 * gambling palette, so the two reveals sound like the same machine - but the arrangement is its own,
 * because the moments are. Nothing in here touches the totem's.
 *
 * <h2>What a slot floor does, pointed at a rifle</h2>
 *
 * <ul>
 *   <li><b>The ladder.</b> Every bullet seating in the chamber is a note higher than the last, and
 *       every segment shot off lands a chord higher than the one before. Five of the same click is
 *       five noises; five clicks that climb are one thing filling up, and the ear follows it.</li>
 *   <li><b>The anticipation spin.</b> A bonus bullet hangs over the gate under a Shepard tone - a
 *       build that climbs for as long as it is given and never arrives - and each tease is longer
 *       than the last.</li>
 *   <li><b>Ducking.</b> Every event that matters pulls the bed down before it speaks, so a gunshot
 *       lands into a hole rather than into a mix.</li>
 *   <li><b>Silence as an instrument.</b> The bed stops for the aim at the head and leaves a heartbeat
 *       on its own. The step clock keeps running underneath, so the music comes back in time.</li>
 *   <li><b>Wins in tiers.</b> A segment, the fourth segment's item and the head are three sizes of
 *       the same resolution, and the payout under a reveal is sized to how rare the item is.</li>
 * </ul>
 *
 * <p>And the thing the research on losses disguised as wins says loudly enough to be worth obeying
 * in reverse: <b>running out of bullets gets a real loss cue</b> - the hammer falling on an empty
 * chamber, twice, and the build running backwards - where a machine would have spent a flourish.
 * Nothing that plays when nothing dropped is a sound that means something good happened.
 */
public class BoaAudio {

    private static final int STEPS = 16;

    /** Tempo per segment, tail to head. Steady within a segment, a gear up at every hit. */
    private static final float[] BPM = {96.0F, 108.0F, 122.0F, 138.0F, 160.0F};

    /** The riff, per segment, as scale degrees with -1 for a rest. Written out so it is a tune. */
    private static final int[][] MOTIF = {
            {0, -1, -1, -1, -1, -1, 2, -1, -1, -1, -1, -1, 1, -1, -1, -1},
            {0, -1, -1, 2, -1, -1, 3, -1, -1, -1, 2, -1, 1, -1, -1, -1},
            {0, -1, 2, -1, 3, -1, 2, -1, 0, -1, 2, -1, 4, -1, 3, -1},
            {0, 2, -1, 3, -1, 4, 3, -1, 0, 2, -1, 3, 5, -1, 4, 3},
            {0, 2, 3, 4, 3, 2, 3, 5, 0, 2, 3, 4, 5, 4, 6, 5}
    };

    private final TikiConfig cfg;
    private final AudioDirector host;
    private final SoundTheme theme = SoundTheme.CLASSIC;

    private boolean bed;
    private boolean scoped;
    private int stage;
    private int step;
    private float stepTimer;
    private float bpm = BPM[0];
    private float heartTimer;
    private float riserLeft;
    private boolean aiming;
    /** The aim with the last round in the chamber: it gets the head's build wherever it is. */
    private boolean lastAim;

    /**
     * True while this run carries the music. Two Titanoboas can be shot at once (2026-09-21), and two
     * drum beds at two tempos is not two pieces of music - so only one of the pair plays the bed, and
     * the other keeps its own shots, hits and misses, which are what its half of the screen is about.
     * When the run carrying it leaves, the other takes it on from wherever its own run has got to.
     */
    private boolean lead = true;

    public BoaAudio(TikiConfig cfg, AudioDirector host) {
        this.cfg = cfg;
        this.host = host;
    }

    /**
     * The sound for a second run beside this one: the same machine and the same mute, its own state,
     * and not carrying the music. Hands its mute to this one, so whatever this one does with the mute
     * - nothing at all, in the offline tools - the twin does too.
     */
    public BoaAudio twin() {
        BoaAudio parent = this;
        BoaAudio twin = new BoaAudio(cfg, host) {
            @Override
            public void setMuted(boolean wanted) {
                parent.setMuted(wanted);
            }
        };
        twin.lead = false;
        return twin;
    }

    /** Whether this run carries the music; see {@link #lead}. */
    public void setLead(boolean value) {
        lead = value;
    }

    public boolean lead() {
        return lead;
    }

    /**
     * How loud the whole mix sits, against one run at 1: pulled down while two snipers are shooting so
     * two of everything does not get too loud (asked for 2026-09-21). Shared with the totem's.
     */
    public void setEnsemble(float value) {
        host.setEnsemble(value);
    }

    private SynthEngine synth() {
        return host.engine();
    }

    private void applyMaster() {
        // The slider, the palette's trim and - while two runs share the screen - the pair's trim.
        host.applyVolume();
    }

    /** Hands the mute through. Overridden to do nothing where there is no game to mute. */
    public void setMuted(boolean wanted) {
        host.setMuted(wanted);
    }

    // ------------------------------------------------------------- the chamber

    public void onRunStart() {
        applyMaster();
        bed = true;
        scoped = false;
        stage = 0;
        step = 0;
        stepTimer = 0.0F;
        bpm = 100.0F;
        heartTimer = 0.0F;
        riserLeft = 0.0F;
        aiming = false;
        lastAim = false;
        if (!cfg.soundsEnabled || !lead) {
            return;
        }
        float root = theme.root();
        synth().playBed(theme.drone(root * 0.5F, 0.24F, 3.2F));
        synth().play(theme.air(0.13F, -0.25F, 2.4F));
    }

    /**
     * Escape during the loading: everything the chamber and the rifle had queued is dropped, and the
     * bed starts again under the scope as if the loading had played out.
     */
    public void onSkipToScope() {
        if (lead) {
            // Only the run carrying the music may clear the mix: the other one's sounds are in it too.
            synth().silence();
        }
        bed = true;
        riserLeft = 0.0F;
        if (!cfg.soundsEnabled) {
            return;
        }
        synth().play(NoiseVoice.whoosh(0.2F, 0.35F));
    }

    /**
     * The cylinder swinging in and locking.
     *
     * @param intro how long the swing in takes: the lock lands just after it, whatever the pace
     */
    public void onCylinderIn(float intro) {
        if (!cfg.soundsEnabled) {
            return;
        }
        float lands = intro + 0.06F;
        synth().play(NoiseVoice.whoosh(0.22F, Math.max(0.2F, intro * 1.5F)));
        schedule(lands, () -> synth().play(NoiseVoice.detent(0.34F, 0.0F)));
        schedule(lands, () -> synth().play(theme.hit(62.0F, 0.34F, 0.0F)));
    }

    /**
     * One bullet seating. A note higher every time, so the chamber is heard filling up.
     *
     * <p>A round past the fifth is the same click with a chord and a little run of sparkle on top of
     * it, rather than a minute of its own. The chamber keeps its rhythm and says what went in as it
     * goes: five rounds climbing and then three louder ones is a thing filling past where it was
     * meant to stop, which is the whole of what the tease was there to say.
     *
     * @param bonus a round past the fifth
     */
    public void onBulletLoad(int index, boolean bonus) {
        if (!cfg.soundsEnabled) {
            return;
        }
        float[] scale = theme.scale();
        float hz = theme.root() * scale[Math.min(scale.length - 1, 5 + index)];
        float pan = (index % 2 == 0) ? -0.18F : 0.18F;
        if (bonus) {
            bonusRound(index, hz);
            return;
        }
        synth().play(NoiseVoice.detent(0.36F, pan));
        synth().play(ToneVoice.coin(hz * 2.0F, 0.15F, pan));
        synth().play(theme.tick(hz, 0.07F));
        synth().play(theme.hit(70.0F + index * 6.0F, 0.20F, 0.0F));
    }

    /** The sixth, seventh or eighth round going home: the same beat, hit harder. */
    private void bonusRound(int index, float hz) {
        synth().duck(0.45F);
        float[] scale = theme.scale();
        int[] chord = theme.chordDegrees();
        synth().play(NoiseVoice.detent(0.48F, 0.0F));
        synth().play(NoiseVoice.slap(0.24F));
        synth().play(theme.hit(56.0F, 0.50F, 0.0F));
        for (int i = 0; i < 3; i++) {
            float degree = scale[Math.min(scale.length - 1, chord[i])];
            synth().play(theme.land(hz * degree * 0.5F, 0.22F - 0.05F * i,
                    (i % 2 == 0) ? -0.3F : 0.3F));
        }
        for (int i = 0; i < 4; i++) {
            float pitch = hz * scale[Math.min(scale.length - 1, 5 + i)];
            schedule(0.04F + i * 0.05F, () -> synth().play(theme.sparkle(pitch, 0.12F, 0.2F)));
        }
    }

    /** Eight of eight. */
    public void onChamberFull() {
        if (!cfg.soundsEnabled) {
            return;
        }
        synth().duck(0.7F);
        float root = theme.root();
        float[] scale = theme.scale();
        int[] chord = theme.chordDegrees();
        synth().play(ShepardVoice.riser(root * 2.0F, 0.12F, 0.5F));
        for (int i = 0; i < chord.length; i++) {
            float degree = scale[Math.min(scale.length - 1, chord[i])];
            synth().play(theme.pad(root * degree * 2.0F, 0.13F - 0.015F * i,
                    (i % 2 == 0) ? -0.4F : 0.4F, 2.2F));
        }
        for (int i = 0; i < 8; i++) {
            float pitch = root * scale[Math.min(scale.length - 1, 5 + i)] * 2.0F;
            float pan = (i % 2 == 0) ? -0.25F : 0.25F;
            schedule(0.06F * i, () -> synth().play(theme.land(pitch, 0.18F, pan)));
        }
        schedule(0.5F, () -> synth().play(NoiseVoice.crash(0.18F, 1.4F)));
    }

    /** The cylinder spun, slowing into its detents and locking. */
    public void onCylinderSpin(float seconds) {
        if (!cfg.soundsEnabled) {
            return;
        }
        synth().play(NoiseVoice.whoosh(0.28F, seconds));
        float at = 0.0F;
        float gap = 0.028F;
        int guard = 0;
        while (at < seconds - 0.05F && guard++ < 40) {
            float gain = 0.16F + 0.12F * (at / seconds);
            float when = at;
            schedule(when, () -> synth().play(NoiseVoice.detent(gain, 0.0F)));
            at += gap;
            gap *= 1.16F;
        }
        schedule(seconds, () -> {
            synth().play(NoiseVoice.slap(0.40F));
            synth().play(NoiseVoice.detent(0.55F, 0.0F));
            synth().play(theme.hit(56.0F, 0.52F, 0.0F));
        });
    }

    /** The rifle up, and the bolt worked: clack, clack. */
    public void onRifleRaise() {
        if (!cfg.soundsEnabled) {
            return;
        }
        synth().play(NoiseVoice.whoosh(0.22F, 0.7F));
        schedule(0.66F, () -> {
            synth().play(NoiseVoice.detent(0.55F, 0.2F));
            synth().play(ToneVoice.woodBlock(820.0F, 0.26F));
        });
        schedule(0.80F, () -> {
            synth().play(NoiseVoice.detent(0.50F, 0.2F));
            synth().play(NoiseVoice.slap(0.18F));
        });
        schedule(1.05F, () -> synth().play(NoiseVoice.whoosh(0.16F, 0.6F)));
    }

    /** Into the scope: the room goes quiet and the bed comes in underneath the bayou. */
    public void onScopeIn() {
        scoped = true;
        stage = 0;
        if (!cfg.soundsEnabled) {
            return;
        }
        float root = theme.root();
        synth().play(theme.air(0.16F, 0.0F, 2.8F));
        if (lead) {
            synth().playBed(theme.drone(root * 0.5F, 0.22F, 3.0F));
        }
        for (int i = 0; i < 3; i++) {
            float hz = root * theme.scale()[5 + i] * 2.0F;
            schedule(0.2F + i * 0.09F, () -> synth().play(theme.tick(hz, 0.05F)));
        }
    }

    // --------------------------------------------------------------- the shots

    /**
     * Holding on a segment. From the fourth one on, a build runs under the aim, and the last round
     * gets it wherever it is aimed.
     *
     * @param cycleBolt a round has been fired, so the bolt is worked before this one: up, back,
     *                  forward, down, and the empty case landing somewhere below
     */
    public void onAim(int segment, float seconds, boolean lastShot, boolean cycleBolt) {
        stage = Math.max(0, Math.min(4, segment));
        aiming = true;
        riserLeft = 0.0F;
        lastAim = lastShot;
        // A run that had broken off and was handed a late drop comes back to here with its bed
        // stopped. Anything still being aimed at has music under it.
        bed = true;
        if (!cfg.soundsEnabled) {
            return;
        }
        if (cycleBolt) {
            bolt();
        }
        if (lastShot) {
            // The last round: a low bell tolls once, and everybody knows what it means. Then a breath
            // drawn in and held, and the build starts under it.
            synth().duck(0.7F);
            synth().play(theme.land(theme.root() * 0.5F, 0.34F, 0.0F));
            synth().play(theme.hit(40.0F, 0.5F, 0.0F));
            synth().play(theme.air(0.12F, 0.0F, seconds));
            schedule(0.25F, () -> synth().play(NoiseVoice.breath(0.16F, 0.0F, 0.9F)));
        }
    }

    /** The bolt worked between shots: lift, draw, drive, lock, and the brass going over the side. */
    private void bolt() {
        float pan = 0.3F;
        synth().play(new NoiseVoice(4200.0F, 2600.0F, 2.2F, true, 0.0004F, 0.018F, 0.30F, pan, 0.12F));
        schedule(0.07F, () -> synth().play(new NoiseVoice(2600.0F, 1500.0F, 1.4F, true, 0.004F, 0.045F,
                0.16F, pan, 0.15F)));
        schedule(0.12F, () -> synth().play(NoiseVoice.detent(0.34F, pan)));
        schedule(0.24F, () -> synth().play(new NoiseVoice(2200.0F, 3000.0F, 1.4F, true, 0.004F, 0.04F,
                0.16F, pan, 0.15F)));
        schedule(0.30F, () -> {
            synth().play(NoiseVoice.detent(0.42F, pan));
            synth().play(ToneVoice.woodBlock(1250.0F, 0.08F));
        });
        // The case: two small bright rings as it lands and bounces.
        schedule(0.52F, () -> synth().play(casing(0.085F, 0.45F)));
        schedule(0.64F, () -> synth().play(casing(0.045F, 0.5F)));
    }

    /** A brass case landing: inharmonic, bright and gone in a moment. */
    private static ToneVoice casing(float gain, float pan) {
        return new ToneVoice(2950.0F, new float[]{1.0F, 1.63F, 2.41F, 3.2F},
                new float[]{1.0F, 0.6F, 0.42F, 0.2F}, new float[]{0.16F, 0.1F, 0.07F, 0.05F},
                0.0004F, gain, pan, 0.3F, 0, 0, 0, 0);
    }

    /**
     * The shot.
     *
     * <p>Built the way a rifle shot actually arrives at the ear of the one firing it: a hard broadband
     * crack a few milliseconds long, a body of air that falls from bright to dull in a tenth of a
     * second, a thump in the chest, and then the report rolling back off the treeline - several
     * repeats, each later, darker and quieter than the last and from a different side, which is what
     * makes a shot outdoors sound like a shot outdoors rather than a drum.
     *
     * <p>Identical whether the round is going to hit or not: it is fired before anyone knows.
     */
    public void onFire(int segment, boolean slowMotion, boolean lastShot) {
        aiming = false;
        lastAim = false;
        if (!cfg.soundsEnabled) {
            return;
        }
        synth().duck(0.78F + 0.05F * segment);
        float weight = lastShot ? 1.15F : 1.0F;
        report(weight, lastShot ? 7 : 5);
        if (slowMotion) {
            // Bullet time: the air bending, a pitch falling out from under everything.
            synth().play(new NoiseVoice(1400.0F, 160.0F, 2.2F, true, 0.05F, 0.55F, 0.20F, 0.0F, 0.6F));
            synth().play(ToneVoice.sweepDown(220.0F, 0.18F, 0.9F));
        }
    }

    /**
     * The rifle report, and the treeline answering it {@code echoes} times.
     *
     * <p><b>The weight of it is underneath, not on top.</b> A gunshot that is only bright is a
     * firework; what makes a big rifle sound like a big rifle at the shooter's own ear is the part
     * you feel - a sine dropping through the floor a few milliseconds after the crack, and a long
     * dark wash of air behind it that is still there when the treeline starts answering. So there
     * are three low layers under the crack rather than one, they last longer than they used to, and
     * the bright edge on the front is no louder than it was: the shot got heavier, not louder.
     *
     * <p>Every filter here keeps its cutoff under what its damping allows - the synth's filter runs
     * away above roughly {@code 2 sin(pi fc / fs) = 2 - 1 / resonance} - so the brightest layers use
     * the lighter damping of the stock presets rather than a heavily damped low-pass.
     */
    private void report(float weight, int echoes) {
        // The leading edge: a few milliseconds of everything.
        synth().play(new NoiseVoice(7800.0F, 4200.0F, 1.2F, false, 0.0001F, 0.0035F, 0.78F * weight,
                0.0F, 0.25F));
        // The blast: low-passed air falling from bright to dull, and taking longer about it.
        synth().play(new NoiseVoice(4500.0F, 180.0F, 1.1F, false, 0.0004F, 0.085F, 0.95F * weight,
                0.0F, 0.55F));
        // The punch in the chest.
        synth().play(new ToneVoice(128.0F, new float[]{1.0F, 1.52F}, new float[]{1.0F, 0.32F},
                new float[]{0.11F, 0.05F}, 0.0005F, 0.95F * weight, 0.0F, 0.12F, 40.0F, 0.09F, 0, 0));
        // And under that, the floor going out from under it.
        schedule(0.006F, () -> synth().play(ToneVoice.sweepDown(62.0F, 0.52F * weight, 0.42F)));
        // The round cracking away downrange, a hair behind the blast.
        schedule(0.012F, () -> synth().play(new NoiseVoice(4400.0F, 2500.0F, 1.6F, true, 0.0003F,
                0.018F, 0.48F * weight, 0.08F, 0.3F)));
        // A long, dark wash of air under the whole report.
        synth().play(new NoiseVoice(900.0F, 90.0F, 0.7F, false, 0.02F, 0.75F, 0.18F * weight, 0.0F,
                0.8F));
        // The treeline: each echo later, darker, quieter and from the other side.
        float at = 0.17F;
        for (int i = 0; i < echoes; i++) {
            float gain = 0.36F * (float) Math.pow(0.64, i) * weight;
            float cut = 1500.0F * (float) Math.pow(0.74, i);
            float pan = (i % 2 == 0 ? -0.5F : 0.5F) * (1.0F - 0.08F * i);
            float decay = 0.13F + 0.055F * i;
            schedule(at, () -> synth().play(new NoiseVoice(cut, cut * 0.35F, 0.8F, false, 0.004F, decay,
                    gain, pan, 0.7F)));
            at += 0.16F + 0.09F * i;
        }
        // The last of it rolling back off the far bank, long after the rest has gone.
        schedule(at + 0.1F, () -> synth().play(new NoiseVoice(420.0F, 130.0F, 0.7F, false, 0.02F,
                0.5F, 0.10F * weight, 0.0F, 0.85F)));
    }

    /** A segment going. A chord higher every segment. */
    public void onHit(int segment) {
        if (!cfg.soundsEnabled) {
            return;
        }
        int t = Math.max(0, Math.min(3, segment));
        synth().duck(0.45F + 0.10F * t);
        synth().play(theme.hit(48.0F, 0.72F + 0.06F * t, 0.0F));
        synth().play(NoiseVoice.slap(0.42F));
        synth().play(NoiseVoice.crash(0.18F + 0.05F * t, 0.8F + 0.2F * t));
        synth().play(ToneVoice.sweepDown(72.0F, 0.42F + 0.06F * t, 0.5F));
        // The segment boiling away.
        schedule(0.08F, () -> synth().play(NoiseVoice.sizzle(0.20F + 0.04F * t, 1.0F)));

        float hz = theme.tierHz(t);
        float[] scale = theme.scale();
        int[] chord = theme.chordDegrees();
        synth().play(theme.land(hz, 0.42F + 0.05F * t, 0.0F));
        for (int voice = 1; voice <= t; voice++) {
            float degree = scale[Math.min(scale.length - 1, chord[Math.min(chord.length - 1, voice)])];
            synth().play(theme.land(hz * degree, 0.16F + 0.03F * t, (voice % 2 == 0) ? 0.28F : -0.28F));
        }
        int grains = 3 + t * 2;
        for (int i = 0; i < grains; i++) {
            float pitch = hz * scale[Math.min(scale.length - 1, 5 + t + i)];
            float gain = 0.14F - 0.007F * i;
            float pan = (i % 2 == 0) ? -0.22F : 0.22F;
            schedule(0.08F + i * (0.07F - 0.008F * t),
                    () -> synth().play(theme.sparkle(pitch, gain, pan)));
        }
    }

    /**
     * Into the water: the snake jerked out of the line at the last instant. Nothing about it sounds
     * like a reward, near or not.
     *
     * <p>The round has to be heard <em>going into water</em>, not landing on something, so it is built
     * from what that actually sounds like: the crack of it hitting the surface, the bloop of the
     * cavity it punches closing - a pitch that rises, which is what makes a drop sound wet - the spray
     * thrown up and hissing back down, a thud under it, and a few drops falling back after. The snake
     * hisses as it twists away on top.
     */
    public void onMiss(int segment, boolean near) {
        if (!cfg.soundsEnabled) {
            return;
        }
        float pan = (segment % 2 == 0) ? 0.25F : -0.25F;
        // Room made for it, so the water is heard over the bed and the last of the report.
        synth().duck(0.4F);
        waterImpact(pan, near ? 1.1F : 1.0F);
        synth().play(new NoiseVoice(3200.0F, 5400.0F, 2.2F, true, 0.01F, 0.14F, 0.08F, -pan, 0.25F));
        if (near) {
            synth().play(ToneVoice.sag(theme.tierHz(Math.min(3, segment)), 0.20F, 0.6F));
        } else {
            synth().play(theme.deadWood(theme.tierHz(Math.min(3, segment)) * 0.75F, 0.30F));
        }
    }

    /**
     * A round going into the water.
     *
     * <p>Every filter stays under the cutoff its damping allows - see {@link #report} - so none of it
     * can run away however loud the miss is played.
     *
     * @param size 1 for an ordinary miss, a little more for one that only just missed
     */
    private void waterImpact(float pan, float size) {
        // The crack of it meeting the surface.
        synth().play(new NoiseVoice(5200.0F, 2600.0F, 1.4F, true, 0.0004F, 0.012F, 0.44F * size,
                pan, 0.2F));
        // A thud under it.
        synth().play(new ToneVoice(150.0F, new float[]{1.0F}, new float[]{1.0F}, new float[]{0.07F},
                0.001F, 0.34F * size, pan, 0.15F, 62.0F, 0.07F, 0, 0));
        // The bloop: the hole it punched closing, the pitch rising as it does.
        synth().play(new ToneVoice(560.0F, new float[]{1.0F, 2.02F}, new float[]{1.0F, 0.18F},
                new float[]{0.06F, 0.03F}, 0.002F, 0.36F * size, pan, 0.3F, 1480.0F, 0.05F, 0, 0));
        // The spray thrown up, bright and falling dull as it comes down, and its hiss settling.
        synth().play(new NoiseVoice(6800.0F, 900.0F, 1.2F, false, 0.003F, 0.16F, 0.48F * size, pan,
                0.4F));
        schedule(0.05F, () -> synth().play(new NoiseVoice(7000.0F, 4200.0F, 2.0F, true, 0.02F, 0.22F,
                0.07F * size, -pan * 0.5F, 0.35F)));
        // Drops falling back into it.
        for (int i = 0; i < 6; i++) {
            float when = 0.16F + i * 0.075F + (i % 2) * 0.03F;
            float hz = 1100.0F + (i * 347) % 1300;
            float gain = (0.075F - 0.008F * i) * size;
            float dropPan = pan + ((i * 5) % 7 - 3) * 0.12F;
            schedule(when, () -> synth().play(new ToneVoice(hz, new float[]{1.0F}, new float[]{1.0F},
                    new float[]{0.03F}, 0.001F, gain, dropPan, 0.3F, hz * 1.8F, 0.025F, 0, 0)));
        }
    }

    /**
     * The fourth segment has gone and nothing has been said about what was in it. The bed drops out
     * from under a held breath, and whatever comes next - a glint or the head rearing - lands into
     * that hole. Identical either way, because it is played before the answer is.
     */
    public void onOpenHold() {
        if (!cfg.soundsEnabled) {
            return;
        }
        synth().duck(0.95F);
        synth().play(NoiseVoice.breath(0.20F, 0.0F, 0.7F));
        synth().playBed(ShepardVoice.riser(theme.tierHz(3), 0.07F, 0.6F));
    }

    /**
     * The fourth segment went and there was nothing in it - said as it boils away, under the segment's
     * own hit, so there is no second drum here: only what comes next.
     *
     * @param headNext true when there are rounds left for the head; false when the chamber is empty
     *                 too, and the run is about to end with nothing - no hiss, no build, just the
     *                 breath let out before the snake goes under
     * @param delay    seconds until the segment boils away, where this belongs
     */
    public void onEmpty(boolean headNext, float delay) {
        if (!cfg.soundsEnabled) {
            return;
        }
        if (!headNext) {
            schedule(delay, () -> synth().play(NoiseVoice.breath(0.16F, 0.0F, 0.9F)));
            return;
        }
        // The head, rearing up with a hiss as the scope swings over to it.
        schedule(delay + 0.10F, () -> synth().play(new NoiseVoice(2600.0F, 5200.0F, 2.6F, true, 0.08F,
                0.35F, 0.20F, 0.0F, 0.3F)));
        schedule(delay + 0.18F, () -> synth().playBed(ShepardVoice.riser(theme.tierHz(3), 0.10F, 1.2F)));
    }

    /**
     * Something catching the light in the steam.
     *
     * <p><b>The machine stops here.</b> This is the moment the run is over - whatever is left in the
     * chamber, nothing else is going to be shot at - and the drums, the riff and the build that have
     * been climbing under the shooting all go, at once, leaving the glint on its own in a room that
     * has just gone quiet. Carrying on underneath said the opposite: that there was another segment
     * coming, and that the reveal about to play was an interruption rather than the end.
     */
    public void onGlint() {
        bed = false;
        if (!cfg.soundsEnabled) {
            return;
        }
        if (lead) {
            synth().silenceBed();
        }
        float hz = theme.root() * theme.scale()[12] * 2.0F;
        synth().play(theme.sparkle(hz, 0.22F, 0.0F));
        schedule(0.09F, () -> synth().play(theme.sparkle(hz * 1.5F, 0.16F, 0.1F)));
    }

    /** It falls out of the segment. */
    public void onPop(float celebration) {
        if (!cfg.soundsEnabled) {
            return;
        }
        synth().duck(0.8F);
        float root = theme.root();
        synth().play(NoiseVoice.slap(0.42F));
        synth().play(NoiseVoice.crash(0.26F, 1.4F));
        synth().play(theme.hit(46.0F, 0.72F, 0.0F));
        synth().play(ShepardVoice.riser(root * 2.0F, 0.12F, 0.45F));
    }

    /**
     * The Lily Pad or the Scriptures that came out of the fourth segment on the way to something in the
     * head, thrown off to the left (2026-09-21): a quick swish going left and a little tick as it goes,
     * and the bed comes back in under the aim at the head.
     *
     * @param seconds how long it takes to go
     */
    public void onToss(float seconds) {
        if (!cfg.soundsEnabled) {
            return;
        }
        synth().play(new NoiseVoice(1800.0F, 5200.0F, 1.6F, true, 0.01F, Math.max(0.12F, seconds * 0.7F),
                0.22F, -0.6F, 0.15F));
        synth().play(NoiseVoice.detent(0.18F, -0.4F));
        float hz = theme.root() * theme.scale()[9] * 2.0F;
        schedule(0.05F, () -> synth().play(theme.sparkle(hz, 0.10F, -0.7F)));
    }

    /**
     * The head.
     *
     * <p>Two sounds, a held breath apart, because they are two things. The round going in is a hard,
     * wet smack right on the frame the head flashes, with the air sucked out of the mix behind it
     * while the head swells. Then it goes: a crack, a blast of low-passed air that takes a second to
     * burn down, a sine falling two octaves through the floor, the report thrown back off the
     * treeline, pieces of it landing in the water all round, and the ringing in your ears that
     * something that loud leaves behind.
     *
     * @param burst how long after the impact the head bursts, so the blast lands on the frame
     */
    public void onExplode(float celebration, float burst) {
        if (!cfg.soundsEnabled) {
            return;
        }
        synth().duck(1.0F);
        synth().play(new NoiseVoice(6000.0F, 2000.0F, 1.2F, true, 0.0002F, 0.012F, 0.85F, 0.0F, 0.2F));
        synth().play(new NoiseVoice(1500.0F, 480.0F, 1.4F, true, 0.001F, 0.05F, 0.62F, 0.0F, 0.25F));
        synth().play(new ToneVoice(190.0F, new float[]{1.0F, 1.48F}, new float[]{1.0F, 0.4F},
                new float[]{0.07F, 0.035F}, 0.0005F, 0.8F, 0.0F, 0.1F, 62.0F, 0.05F, 0, 0));
        // The pressure building in the swell: a thin whine climbing into the burst.
        synth().play(new ToneVoice(380.0F, new float[]{1.0F, 2.0F}, new float[]{1.0F, 0.3F},
                new float[]{burst, burst}, burst * 0.8F, 0.07F, 0.0F, 0.3F, 1500.0F, burst, 0, 0));
        schedule(burst, () -> {
            synth().duck(1.0F);
            // The crack on the front of it, and the blast burning down behind.
            synth().play(new NoiseVoice(7500.0F, 3000.0F, 1.2F, false, 0.0001F, 0.006F, 0.8F, 0.0F,
                    0.3F));
            synth().play(new NoiseVoice(4500.0F, 90.0F, 1.1F, false, 0.0006F, 0.45F, 0.75F, 0.0F, 0.6F));
            // The weight: a sine falling through the floor, and the theme's own drum under it.
            synth().play(ToneVoice.sweepDown(80.0F, 0.95F, 1.5F));
            synth().play(theme.hit(34.0F, 1.0F, 0.0F));
            synth().play(NoiseVoice.crash(0.40F, 3.0F));
            synth().play(theme.accent(0.28F, 0.0F));
            // Pieces of it coming down in the water, all round, for a second.
            for (int i = 0; i < 14; i++) {
                float when = 0.22F + i * 0.065F + (i % 3) * 0.021F;
                float gain = 0.12F * (1.0F - i / 16.0F);
                float pan = ((i * 7) % 11 - 5) / 6.0F;
                float hz = 1500.0F + (i * 389) % 1400;
                schedule(when, () -> synth().play(new NoiseVoice(hz, hz * 0.6F, 1.3F, true, 0.001F,
                        0.045F, gain, pan, 0.3F)));
            }
            // The treeline throwing it back, twice.
            schedule(0.38F, () -> synth().play(new NoiseVoice(1300.0F, 300.0F, 0.8F, false, 0.004F,
                    0.3F, 0.26F, -0.5F, 0.75F)));
            schedule(0.78F, () -> synth().play(new NoiseVoice(900.0F, 220.0F, 0.8F, false, 0.004F,
                    0.4F, 0.14F, 0.5F, 0.8F)));
            // And the ringing in your ears.
            synth().play(new ToneVoice(3950.0F, new float[]{1.0F, 1.004F}, new float[]{1.0F, 0.8F},
                    new float[]{1.2F, 1.2F}, 0.05F, 0.03F, 0.0F, 0.05F, 0, 0, 0, 0));
        });
    }

    /**
     * The payout under the reveal: sweep, chord, the bell run and the tray filling, sized to the
     * prize. The same shape the totem's payout has, because a payout is a payout.
     */
    public void onReveal(float celebration) {
        bed = false;
        if (!cfg.soundsEnabled) {
            return;
        }
        float size = Math.max(0.15F, Math.min(1.0F, celebration));
        synth().duck(0.55F + 0.35F * size);
        float root = theme.root();
        float[] scale = theme.scale();
        int[] chord = theme.chordDegrees();

        synth().play(ShepardVoice.riser(root * 2.0F, 0.15F * size, 0.5F));
        float chordGain = 0.75F + 0.25F * size;
        schedule(0.24F, () -> {
            synth().play(theme.land(root, 0.52F * chordGain, 0.0F));
            synth().play(theme.land(root * 2.0F, 0.28F * chordGain, 0.0F));
            for (int i = 0; i < chord.length; i++) {
                float degree = scale[Math.min(scale.length - 1, chord[i])];
                synth().play(theme.pad(root * degree * 2.0F, (0.19F - 0.02F * i) * chordGain,
                        (i % 2 == 0) ? -0.4F : 0.4F, 2.0F + 1.4F * size));
            }
            synth().play(theme.bass(root * 0.5F, 0.46F * chordGain, 1.8F + 0.8F * size));
            synth().play(theme.air(0.18F * size, 0.0F, 3.0F));
        });

        int strikes = Math.max(2, Math.round(6.0F * size));
        for (int i = 0; i < strikes; i++) {
            float pitch = root * scale[10] * (i % 2 == 0 ? 1.0F : 1.5F);
            float gain = (i == strikes - 1 ? 0.32F : 0.24F) * size;
            schedule(0.30F + i * 0.135F, () -> synth().play(theme.land(pitch, gain, 0.0F)));
        }

        int grains = Math.max(8, Math.round(32.0F * size));
        float span = 1.8F * (0.55F + 0.45F * size);
        for (int i = 0; i < grains; i++) {
            float t = i / (float) (grains - 1);
            float delay = 0.46F + t * span - 0.30F * t * t * size;
            float pitch = root * scale[Math.max(0, 13 - (int) (t * 7.0F))] * 2.0F;
            float gain = 0.16F * (1.0F - 0.5F * t) * (0.7F + 0.3F * size);
            float pan = (i % 3 - 1) * 0.38F;
            schedule(delay, () -> synth().play(theme.sparkle(pitch, gain, pan)));
        }
    }

    /**
     * The Aquamarine Dye out of the head: the max win, in place of the ordinary payout. One in fifty
     * thousand, and the same score the totem plays for it - see {@code Jackpot}.
     */
    public void onJackpot() {
        bed = false;
        if (!cfg.soundsEnabled) {
            return;
        }
        host.markJackpot();
        Jackpot.play(synth(), theme);
    }

    /** The run was skipped: a max win still ringing stops with it. */
    public void onJackpotSkipped() {
        host.onJackpotSkipped();
    }

    /** A late drop loaded more bullets. */
    public void onReload(int added) {
        if (!cfg.soundsEnabled) {
            return;
        }
        for (int i = 0; i < Math.min(4, added); i++) {
            float hz = theme.root() * theme.scale()[8 + i] * 2.0F;
            schedule(i * 0.12F, () -> {
                synth().play(NoiseVoice.detent(0.45F, 0.0F));
                synth().play(ToneVoice.coin(hz, 0.16F, 0.0F));
            });
        }
    }

    /**
     * Out of bullets: the hammer on an empty chamber, twice, and the snake going under - the water
     * closing over it segment by segment, and its breath coming up after it.
     *
     * @param dive how long after the click the head goes under
     */
    public void onFail(float dive) {
        bed = false;
        aiming = false;
        lastAim = false;
        if (!cfg.soundsEnabled) {
            return;
        }
        float root = theme.root();
        synth().play(NoiseVoice.detent(0.52F, 0.1F));
        schedule(0.42F, () -> synth().play(NoiseVoice.detent(0.46F, 0.1F)));
        schedule(dive + 0.1F, () -> {
            synth().play(ShepardVoice.faller(root, 0.18F, 1.6F));
            synth().play(ToneVoice.sag(root, 0.30F, 0.9F));
            synth().play(ToneVoice.sag(root * 1.5F, 0.14F, 0.75F));
        });
        // The water taking it: a surge as the head goes, and a swirl for each segment after it.
        schedule(dive + 0.3F, () -> synth().play(new NoiseVoice(1400.0F, 220.0F, 1.1F, false, 0.01F,
                0.5F, 0.30F, 0.0F, 0.4F)));
        for (int i = 1; i < 5; i++) {
            float pan = (i % 2 == 0 ? 0.2F : -0.2F);
            schedule(dive + 0.33F + i * 0.17F, () -> synth().play(new NoiseVoice(900.0F, 260.0F, 1.0F,
                    false, 0.03F, 0.18F, 0.12F, pan, 0.45F)));
        }
        // Bubbles coming up where it went.
        for (int i = 0; i < 5; i++) {
            float when = dive + 1.2F + i * 0.17F;
            float hz = 260.0F + i * 55.0F;
            schedule(when, () -> synth().play(new ToneVoice(hz, new float[]{1.0F}, new float[]{1.0F},
                    new float[]{0.05F}, 0.004F, 0.07F, 0.0F, 0.3F, hz * 2.6F, 0.06F, 0, 0)));
        }
        schedule(dive + 0.45F, () -> synth().play(theme.drone(root * 0.5F, 0.14F, 1.2F)));
    }

    /**
     * Too few rounds left to reach anything: the snake breaks off.
     *
     * <p>Not the dry click, which is the sound of having spent everything; this is the sound of the
     * animal deciding. The bed goes at once - there is nothing left to build toward - and what is
     * left is a heave of water and the pitch of the whole thing sliding away under it.
     */
    public void onEscape(float dive) {
        bed = false;
        aiming = false;
        lastAim = false;
        if (!cfg.soundsEnabled) {
            return;
        }
        if (lead) {
            synth().silenceBed();
        }
        synth().duck(1.0F);
        float root = theme.root();
        // The turn: a hard sweep of water as it puts its whole length into getting away.
        synth().play(new NoiseVoice(2400.0F, 320.0F, 1.2F, false, 0.01F, 0.45F, 0.44F, -0.2F, 0.4F));
        schedule(dive, () -> {
            synth().play(new NoiseVoice(1600.0F, 180.0F, 1.1F, false, 0.004F, 0.55F, 0.52F, 0.1F,
                    0.45F));
            synth().play(NoiseVoice.slap(0.26F));
            synth().play(theme.hit(42.0F, 0.48F, 0.0F));
        });
        // Gone: the build running backwards, and the water closing over the top of it.
        schedule(dive + 0.12F, () -> {
            synth().play(ShepardVoice.faller(root, 0.16F, 1.3F));
            synth().play(ToneVoice.sag(root, 0.26F, 0.8F));
        });
        for (int i = 1; i < 4; i++) {
            float pan = (i % 2 == 0 ? 0.22F : -0.22F);
            schedule(dive + 0.18F + i * 0.11F, () -> synth().play(new NoiseVoice(1000.0F, 260.0F,
                    1.0F, false, 0.02F, 0.2F, 0.14F, pan, 0.45F)));
        }
        // Bubbles where it went, and then the bayou as it was before any of this.
        for (int i = 0; i < 4; i++) {
            float when = dive + 0.8F + i * 0.15F;
            float hz = 250.0F + i * 60.0F;
            schedule(when, () -> synth().play(new ToneVoice(hz, new float[]{1.0F}, new float[]{1.0F},
                    new float[]{0.05F}, 0.004F, 0.07F, 0.0F, 0.3F, hz * 2.6F, 0.06F, 0, 0)));
        }
        schedule(dive + 0.4F, () -> synth().play(theme.drone(root * 0.5F, 0.13F, 1.1F)));
    }

    public void onEnd() {
        bed = false;
        scoped = false;
        aiming = false;
        lastAim = false;
    }

    // -------------------------------------------------------------- the float

    /**
     * The glimmer's walk over the top of the scale, as degrees: up and back in small steps, so it
     * sparkles without ever turning into a tune that would pull the ear off the other rifle.
     */
    private static final int[] GLIMMER = {10, 12, 11, 13, 12, 14, 11, 13};

    /** Seconds until the next note of the glimmer, and which note of the walk it is. */
    private float glimmerIn;
    private int glimmerNote;
    /** Seconds until the next breath of high shimmer under the notes. */
    private float shimmerIn;

    /** A drop has started floating over the water beside the other scope: the glimmer starts over. */
    public void onFloat() {
        // A moment after the pop's own ring has had its say.
        glimmerIn = 0.3F;
        glimmerNote = 0;
        shimmerIn = 0.1F;
    }

    /**
     * A drop floating over the water, waiting for the other scope of a pair to finish (the user,
     * 2026-09-23: "play a shining/glimmer sound while a drop is floating and waiting for the other
     * animation to end so it doesn't float silently"). Glass chimes stepping up and down the top of the
     * scale at an uneven pace, every fourth one answered an octave up, over a slow breath of high air that
     * swells and dies away. Quiet: it is the sound of the thing hanging there, under the other rifle's
     * shooting, not a payout. A rarer drop glitters a little brighter.
     *
     * @param celebration how much the drop is worth celebrating, as {@code BoaPrize.celebration()}
     */
    public void floating(float dt, float celebration) {
        if (!cfg.soundsEnabled) {
            return;
        }
        float size = Math.max(0.0F, Math.min(1.0F, celebration));
        shimmerIn -= dt;
        if (shimmerIn <= 0.0F) {
            shimmerIn = 1.9F;
            float pan = glimmerNote % 2 == 0 ? 0.25F : -0.25F;
            synth().play(new NoiseVoice(6200.0F, 7000.0F, 1.6F, true, 0.55F, 0.8F, 0.045F + 0.02F * size,
                    pan, 0.6F));
        }
        glimmerIn -= dt;
        if (glimmerIn > 0.0F) {
            return;
        }
        float[] scale = theme.scale();
        float hz = theme.root() * scale[Math.min(scale.length - 1, GLIMMER[glimmerNote % GLIMMER.length])] * 2.0F;
        float gain = 0.075F + 0.035F * size;
        float pan = glimmerNote % 2 == 0 ? -0.3F : 0.3F;
        synth().play(glassChime(hz, gain, pan));
        if (glimmerNote % 4 == 3) {
            schedule(0.06F, () -> synth().play(glassChime(hz * 2.0F, gain * 0.45F, -pan)));
        }
        glimmerNote++;
        // Uneven, so it glitters rather than ticks.
        glimmerIn = 0.30F + 0.06F * (glimmerNote % 3);
    }

    /** A soft glass chime: a light strike, a few inharmonic partials, and a tail rung into the reverb. */
    private static ToneVoice glassChime(float hz, float gain, float pan) {
        return new ToneVoice(hz, new float[]{1.0F, 2.76F, 5.40F}, new float[]{1.0F, 0.30F, 0.10F},
                new float[]{0.45F, 0.22F, 0.10F}, 0.003F, gain, pan, 0.55F, 0, 0, 0, 0);
    }

    // ------------------------------------------------------------------ stamp

    /** One click of the counter under the stamp. The totem's, played on this run's theme. */
    public void onCountTick(float progress) {
        if (!cfg.soundsEnabled) {
            return;
        }
        float[] scale = theme.scale();
        int degree = Math.min(scale.length - 1, 8 + (int) (progress * 6.0F));
        float hz = theme.root() * scale[degree] * 2.0F;
        synth().play(theme.sparkle(hz, 0.10F, 0.0F));
    }

    /**
     * The stamp hitting the screen: transient, sub, crash, chord, shimmer.
     *
     * @param second the second print of a combo, landing a fifth of a second after the first
     *               (2026-09-23): the crack, the chord and the shimmer, a little lighter, and none of the
     *               low end - the first one's drum and sweep are still sounding under it, and doubled they
     *               drove the limiter past what the mix can take (measured with RenderAudio pair=)
     */
    public void onStamp(boolean second) {
        if (!cfg.soundsEnabled) {
            return;
        }
        float root = theme.root();
        float[] scale = theme.scale();
        int[] chord = theme.chordDegrees();
        float weight = second ? 0.7F : 1.0F;
        synth().play(NoiseVoice.slap(0.60F * weight));
        synth().play(NoiseVoice.crash(0.30F * weight, 2.4F));
        if (!second) {
            synth().play(theme.hit(46.0F, 1.00F, 0.0F));
            synth().play(ToneVoice.sweepDown(76.0F, 0.50F, 0.75F));
        }
        synth().play(theme.accent(0.24F * weight, 0.0F));
        for (int i = 0; i < chord.length; i++) {
            float degree = scale[Math.min(scale.length - 1, chord[i])];
            synth().play(theme.land(root * degree * 2.0F, (0.30F - 0.05F * i) * weight,
                    (i % 2 == 0) ? -0.3F : 0.3F));
        }
        synth().play(theme.pad(root * 2.0F, 0.16F, 0.0F, 2.4F));
        for (int i = 0; i < 5; i++) {
            float pitch = root * scale[Math.min(scale.length - 1, 9 + i)] * 2.0F;
            float pan = (i % 2 == 0) ? 0.28F : -0.28F;
            schedule(0.05F + i * 0.045F, () -> synth().play(theme.sparkle(pitch, 0.17F, pan)));
        }
    }

    // ------------------------------------------------------------------ clock

    /**
     * Drives the bed.
     *
     * @param segment the one being aimed at, 0 the tail and 4 the head
     * @param hold    the aim at the head, when the bed stops and a heartbeat is left on its own
     */
    public void update(float dt, int segment, boolean aimingNow, float aimProgress, boolean hold) {
        stage = Math.max(0, Math.min(4, segment));
        if (!bed || !lead || !cfg.soundsEnabled) {
            return;
        }
        float target = scoped ? BPM[stage] : 100.0F;
        bpm += (target - bpm) * Math.min(1.0F, dt * 2.2F);
        float stepSeconds = 60.0F / bpm / 4.0F;
        stepTimer += dt;
        int guard = 0;
        while (stepTimer >= stepSeconds && guard++ < 8) {
            stepTimer -= stepSeconds;
            if (!hold) {
                if (scoped) {
                    playStep(step);
                } else {
                    loaderStep(step);
                }
            }
            step = (step + 1) % STEPS;
        }

        if (hold) {
            // A heartbeat under nothing at all, quickening across the aim.
            float rate = 72.0F + 70.0F * aimProgress;
            heartTimer -= dt;
            if (heartTimer <= 0.0F) {
                heartTimer = 60.0F / rate;
                float gain = 0.40F + 0.30F * aimProgress;
                synth().play(theme.hit(40.0F, gain, 0.0F));
                schedule(0.15F, () -> synth().play(theme.hit(36.0F, gain * 0.7F, 0.0F)));
            }
        } else {
            heartTimer = 0.0F;
        }

        // From the fourth segment on, and under the last round wherever it is aimed, a build runs
        // under the aim, laid again before the last runs out so it climbs for as long as it lasts.
        if (aimingNow && (stage >= 3 || lastAim)) {
            riserLeft -= dt;
            if (riserLeft <= 0.0F) {
                float length = 1.5F;
                riserLeft = length * 0.62F;
                float gain = (0.10F + 0.05F * Math.max(0, stage - 3) + (lastAim ? 0.04F : 0.0F))
                        * (0.5F + 0.5F * aimProgress);
                synth().playBed(ShepardVoice.riser(theme.tierHz(3), gain, length));
                synth().playBed(NoiseVoice.riser(gain * 0.5F, length * 0.8F));
            }
        }
    }

    /** Under the chamber: a quiet clock, so the loading has a pulse to land on. */
    private void loaderStep(int s) {
        float vol = cfg.drumVolume * 0.55F;
        if (s == 0 || s == 8) {
            synth().playBed(theme.hit(54.0F, 0.55F * vol, 0.0F));
        }
        if (s == 4 || s == 12) {
            synth().playBed(theme.hat(0.08F * vol, s == 4 ? -0.3F : 0.3F));
        }
    }

    /** The bed in the scope. Busier, louder and faster at every segment. */
    private void playStep(int s) {
        int row = stage;
        float vol = cfg.drumVolume * (0.62F + 0.08F * row);
        float root = theme.tierHz(Math.min(3, row)) * 0.5F;
        float[] scale = theme.scale();

        boolean kick = switch (row) {
            case 0 -> s == 0 || s == 8;
            case 1 -> s == 0 || s == 6 || s == 8;
            case 2 -> s == 0 || s == 3 || s == 8 || s == 11;
            case 3 -> s == 0 || s == 3 || s == 6 || s == 8 || s == 11 || s == 14;
            default -> s % 2 == 0;
        };
        if (kick) {
            boolean down = s == 0;
            synth().playBed(theme.hit(down ? 48.0F : 58.0F, (down ? 0.85F : 0.55F) * vol, 0.0F));
        }
        if (row >= 1 && (s == 4 || s == 12)) {
            synth().playBed(theme.tom(104.0F, 0.42F * vol));
            synth().playBed(theme.accent(0.11F * vol, s == 4 ? -0.25F : 0.25F));
        }
        if (row >= 2 && s % 2 == 1) {
            synth().playBed(theme.hat(0.09F * vol, (s % 4 == 1) ? -0.35F : 0.35F));
        }
        if (s == 0 || s == 6 || s == 10) {
            float degree = s == 6 ? scale[3] : 1.0F;
            synth().playBed(theme.bass(root * degree, (s == 0 ? 0.42F : 0.28F) * vol, 0.5F));
        }
        int degree = MOTIF[row][s];
        if (degree >= 0) {
            synth().playBed(theme.lead(theme.tierHz(Math.min(3, row)) * scale[degree],
                    (0.10F + 0.025F * row) * vol, (s % 8 < 4) ? -0.3F : 0.3F));
        }
    }

    // ---------------------------------------------------------------- helpers

    private void schedule(float delay, Runnable action) {
        synth().after(delay, action);
    }
}
