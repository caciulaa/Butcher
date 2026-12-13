import com.butcher.anim.EggTimeline;
import com.butcher.anim.EggTimeline.Dragon;
import com.butcher.anim.EggTimeline.Drop;
import com.butcher.anim.EggTimeline.Ending;
import com.butcher.audio.EggSound;
import com.butcher.audio.SeraphSound;
import com.butcher.render.EggScene;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

/**
 * "The Egg" (the Ender Dragon), checked offline: nothing seen or heard before the hit depends on the drop, the knocks
 * race, the clocks never run backwards or jump, every ending's beats are in order and fade out, nothing clips.
 *
 *   java [-Dvanilla=<dir with the game's textures>] -cp "out" EggTest
 */
public final class EggTest {
    static int passed, failed;

    static void check(String what, boolean ok) {
        if (ok) passed++;
        else {
            failed++;
            System.out.println("FAIL  " + what);
        }
    }

    static long frames(Drop d, Dragon dragon, long seed, long from, long to) {
        EggTimeline tl = new EggTimeline(d, dragon, 8, seed);
        SeraphTest.Hash hash = new SeraphTest.Hash();
        for (long t = from; t < to; t += 16) EggScene.draw(hash, hash::fill, tl, t, 640, 360);
        return hash.h;
    }

    /** Everything heard before the hit, as samples. */
    static float[] before(Drop d, long seed) {
        EggTimeline tl = new EggTimeline(d, Dragon.SUPERIOR, 8, seed);
        List<SeraphSound.Cue> early = new ArrayList<>();
        for (SeraphSound.Cue c : EggSound.schedule(tl)) if (c.at < EggTimeline.HIT) early.add(c);
        return SeraphSoundtrack.render(early, EggTimeline.HIT / 1000f);
    }

    static EggTimeline leg0() {
        return new EggTimeline(Drop.PET_LEGENDARY, Dragon.SUPERIOR, 8, 5);
    }

    public static void main(String[] args) {
        EggScene.loadTextures(SeraphTest::texture);
        EggScene.dropSkin(null);

        // ---- honesty: frames and sound before the hit are the same whatever drops
        for (long seed : new long[]{1, 7, 42}) {
            for (Dragon dragon : new Dragon[]{Dragon.SUPERIOR, Dragon.YOUNG}) {
                long ref = frames(Drop.BUST, dragon, seed, 0, EggTimeline.HIT);
                for (Drop d : Drop.values()) {
                    check("frames before the hit do not depend on the drop: " + d + " / " + dragon + " / seed " + seed,
                            frames(d, dragon, seed, 0, EggTimeline.HIT) == ref);
                }
            }
            float[] ref = before(Drop.BUST, seed);
            for (Drop d : Drop.values()) check("sound before the hit does not depend on the drop: " + d + " / seed " + seed, Arrays.equals(before(d, seed), ref));
        }
        check("the frames after the hit do differ (a win is not a bust)",
                frames(Drop.BUST, Dragon.SUPERIOR, 1, EggTimeline.HIT, EggTimeline.HIT + 600) != frames(Drop.DRAGON_HORN, Dragon.SUPERIOR, 1, EggTimeline.HIT, EggTimeline.HIT + 600));

        // ---- the knocks: a heart speeding up, then a held breath
        long[] k = EggTimeline.KNOCKS;
        boolean racing = k.length >= 8 && k[0] > EggTimeline.APPEAR && k[k.length - 1] == EggTimeline.HOLD && EggTimeline.HOLD < EggTimeline.HIT;
        for (int i = 2; i < k.length; i++) racing &= k[i] - k[i - 1] < k[i - 1] - k[i - 2];
        check("the knocks race, every gap shorter than the last, the last where the held breath starts " + Arrays.toString(k), racing);
        check("the build-up is 3.5 to 4.5 s (" + EggTimeline.HIT + ")", EggTimeline.HIT >= 3500 && EggTimeline.HIT <= 4500);
        boolean grows = true;
        float last = 0f;
        for (long t = 0; t <= EggTimeline.HIT; t += 10) {
            float c = EggTimeline.cracked(t);
            grows &= c >= last - 1e-6f;
            last = c;
        }
        check("the shell only ever cracks further, and is wholly cracked at the hit", grows && EggTimeline.cracked(EggTimeline.HIT) == 1f);
        EggTimeline any = new EggTimeline(Drop.BUST, Dragon.SUPERIOR, 8, 3);
        boolean cycle = true;
        for (int i = 0; i < k.length; i++) cycle &= any.lightRgb(k[i] + 1) == EggTimeline.CYCLE[i % EggTimeline.CYCLE.length].rgb;
        check("each knock lights the next colour of the cycle", cycle);

        // ---- every drop
        for (Drop d : Drop.values()) {
            EggTimeline tl = new EggTimeline(d, Dragon.SUPERIOR, 8, 5);
            check(d + " lands on its own colour at the hit", tl.lightRgb(EggTimeline.HIT) == d.lands.rgb);
            check(d + " fades out at its end", tl.master(tl.total() - 1) < 0.05f && tl.master(tl.total()) == 0f);
            boolean forward = true, smooth = true;
            long prev = 0;
            for (long t = 0; t < tl.total(); t += 16) {
                long p = tl.phys(t);
                forward &= p >= prev;
                smooth &= p - prev <= 17;
                prev = p;
            }
            check(d + ": its clock never runs backwards and never jumps", forward && smooth);
            List<SeraphSound.Cue> cues = EggSound.schedule(tl);
            boolean noLaterCut = true;
            for (SeraphSound.Cue c : cues) if (c.cut && c.at != EggTimeline.HIT) noLaterCut = false;
            check(d + ": only the hit cuts the sound", noLaterCut);
            // The pieces' ringing is seeded, so the loudest moment differs run to run: several seeds.
            float peak = 0f;
            for (long seed : new long[]{1, 5, 7, 42, 99, 1234}) {
                EggTimeline one = new EggTimeline(d, Dragon.SUPERIOR, 8, seed);
                for (float v : SeraphSoundtrack.render(EggSound.schedule(one), one.total() / 1000f + 2f)) peak = Math.max(peak, Math.abs(v));
            }
            check(d + ": its soundtrack does not clip (" + peak + ")", peak <= 1f);
            if (!d.win()) {
                check("a bust is over within a second of the hit, under 5 s in all (" + tl.total() + ")", tl.total() - EggTimeline.HIT <= 1000 && tl.total() < 5000);
                check("a bust never bursts and shows nothing", tl.whole(tl.total() - 1) && tl.dropPop(tl.total() - 1) == 0f && tl.letters(tl.total() - 1) == 0);
                continue;
            }
            check(d + ": burst, the name, the price, the end - in that order",
                    tl.burst() >= EggTimeline.HIT && tl.burst() <= tl.arrive() && tl.arrive() < tl.named() && tl.named() < tl.countStart()
                            && tl.countStart() + EggTimeline.COUNT_MS < tl.total() - EggTimeline.FADE);
            check(d + ": the whole name is stamped and has its odds", tl.letters(tl.named() + 1) == tl.title().length() && tl.odds() != null);
            check(d + ": the egg is whole until it bursts, then the drop shows", tl.whole(tl.burst() - 1) && !tl.whole(tl.burst()) && tl.dropPop(tl.burst() + 600) >= 0.99f);
            check(d + ": the block is gone before the words", tl.blockFall(tl.named()) == 1f && tl.blockFall(tl.burst()) == 0f);
            boolean bars = d.ending == Ending.PET || d.ending == Ending.DYE;
            check(d + (bars ? ": the black bars are up for the name" : ": no black bars"), bars ? tl.bars(tl.named()) > 0.95f : tl.bars(tl.named()) == 0f);
            check(d + (bars ? ": the hit is in slow motion" : ": bursts at full speed"), bars == (tl.slow() > 0));
        }
        EggTimeline dye = new EggTimeline(Drop.PEARLESCENT_DYE, Dragon.SUPERIOR, 8, 5);
        check("the dye: hit, the pearl climbs, then the burst",
                EggTimeline.HIT < EggTimeline.D_PEARL && EggTimeline.D_PEARL < EggTimeline.D_PEARLED && EggTimeline.D_PEARLED <= EggTimeline.D_BURST
                        && dye.pearl(EggTimeline.D_PEARL) == 0f && dye.pearl(EggTimeline.D_PEARLED) == 1f);
        check("the dye's hit stops the clock until its shell bursts",
                dye.phys(EggTimeline.HIT + 1) == EggTimeline.HIT && dye.phys(EggTimeline.D_BURST) == EggTimeline.HIT && dye.phys(EggTimeline.D_BURST + 400) > EggTimeline.HIT);
        // The dye is the one ending in which the egg does not break: it turns to pearl, mends, lifts, spins and becomes the dye.
        check("the dye's shell never bursts into pieces; every other win's does",
                !dye.shatters() && new EggTimeline(Drop.DRAGON_HORN, Dragon.SUPERIOR, 8, 5).shatters()
                        && new EggTimeline(Drop.PET_LEGENDARY, Dragon.SUPERIOR, 8, 5).shatters());
        check("the dye's cracks close again once the shell is pearl, before it winds up to the end",
                dye.cracks(EggTimeline.D_PEARLED) == 1f && dye.cracks(EggTimeline.D_SEALED) == 0f && EggTimeline.D_SEALED < EggTimeline.D_BURST);
        check("the dye's pearl goes on over the block and the spikes before the egg becomes the dye",
                dye.pearlWorld(EggTimeline.D_PEARLED) == 0f && dye.pearlWorld(EggTimeline.D_WORLD) == 1f && EggTimeline.D_WORLD < EggTimeline.D_BURST);
        boolean winds = dye.lift(EggTimeline.D_RISE) == 0f && dye.lift(EggTimeline.D_BURST) == EggTimeline.D_LIFT;
        float turn = 0f, step = 0f;
        for (long t = EggTimeline.D_RISE; t <= EggTimeline.D_BURST; t += 50) {
            float now = dye.spin(t);
            winds &= now >= turn && now - turn >= step - 1e-4f;
            step = now - turn;
            turn = now;
        }
        check("the dye's egg lifts off its block and spins faster and faster", winds && turn > 6.28f * 3);
        check("the dye's egg draws in on itself only at the very end",
                dye.eggScale(EggTimeline.D_BURST - EggTimeline.D_SHRINK) == 1f && dye.eggScale(EggTimeline.D_BURST) < 0.2f);
        check("no other ending lifts, spins or shrinks its egg", leg0().lift(9000) == 0f && leg0().spin(9000) == 0f && leg0().eggScale(9000) == 1f);
        EggTimeline leg = new EggTimeline(Drop.PET_LEGENDARY, Dragon.SUPERIOR, 8, 5), epic = new EggTimeline(Drop.PET_EPIC, Dragon.SUPERIOR, 8, 5);
        check("the Legendary pet's slow motion is longer than the Epic's, and its ending too", leg.slow() > epic.slow() && leg.total() > epic.total());
        check("more eyes placed, better odds shown",
                !new EggTimeline(Drop.PET_LEGENDARY, Dragon.SUPERIOR, 8, 5).odds().equals(new EggTimeline(Drop.PET_LEGENDARY, Dragon.SUPERIOR, 2, 5).odds()));
        check("an armour piece takes its dragon's name", new EggTimeline(Drop.DRAGON_ARMOR, Dragon.WISE, 8, 5).title().startsWith("Wise "));

        System.out.println(passed + " passed, " + failed + " failed");
        if (failed > 0) System.exit(1);
    }
}
