import com.butcher.anim.ChopTimeline;
import com.butcher.anim.SlayerTimeline;
import com.butcher.anim.SlayerTimeline.Boss;
import com.butcher.anim.SlayerTimeline.Drop;
import com.butcher.anim.SlayerTimeline.Ending;
import com.butcher.audio.HellionSound;
import com.butcher.audio.SlayerSound;
import com.butcher.detect.RevTaraDrops;
import com.butcher.render.ChopScene;
import com.butcher.render.SlayerScene;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

/**
 * Offline checks for the Revenant's Grave and the Tarantula's Cocoon. The one that matters, as for Hellion: nothing
 * drawn or heard before the reveal depends on the drop - every draw call of every frame is hashed, and every cue before
 * it rendered to samples, for every drop of each boss on several seeds, and they must agree. Also the drop lines.
 *
 *   javac -d out -cp slf4j.jar -sourcepath "src/main/java;tools" tools/SlayerTest.java && java -cp "out;slf4j.jar" SlayerTest
 */
public final class SlayerTest {
    static int passed, failed;

    /** {@code real} never runs backwards and {@code world} undoes it, through every hitstop and slow motion. */
    static boolean fightClock() {
        float last = -1f;
        for (float w = 0f; w <= com.butcher.render.CelesteFight.ARRIVE + 2000; w += 3f) {
            float r = com.butcher.render.CelesteFight.real(w);
            if (r < last) return false;
            if (Math.abs(com.butcher.render.CelesteFight.world(r) - w) > 0.5f) return false;
            last = r;
        }
        return true;
    }

    static void check(String what, boolean ok) {
        if (ok) passed++;
        else {
            failed++;
            System.out.println("FAIL " + what);
        }
    }

    /** Hashes every primitive drawn, the rasterised models' pixels included. */
    static final class Hash implements ChopScene.Canvas {
        long h = 1125899906842597L;

        void mix(float... v) {
            for (float f : v) h = 31 * h + Float.floatToIntBits(Math.round(f * 100f) / 100f);
        }

        void mix(String s) { h = 31 * h + (s == null ? 0 : s.hashCode()); }

        public void quad(String tex, float ox, float oy, float ux, float uy, float vx, float vy, int u0, int v0, int uw, int vh, int argb) {
            mix(tex); mix(ox, oy, ux, uy, vx, vy, u0, v0, uw, vh, argb);
        }
        public void sprite(String tex, float cx, float cy, float w, float h2, float rot, int argb) { mix(tex); mix(cx, cy, w, h2, rot, argb); }
        public void line(float x0, float y0, float x1, float y1, float width, int argb) { mix(x0, y0, x1, y1, width, argb); }
        public void fill(float x, float y, float w, float h2, int argb) { mix(x, y, w, h2, argb); }
        public void item(float cx, float cy, float size, float alpha, float yaw) { mix(cx, cy, size, alpha, yaw); mix("item"); }
        public void name(float cx, float cy, float scale, int argb, int letters) { mix(cx, cy, scale, argb, letters); mix("name"); }
        public void text(String text, float cx, float cy, float scale, int argb) { mix(text); mix(cx, cy, scale, argb); }
        public String creatureSkin(ChopTimeline.Creature creature) { return null; }
        public String dropSkin() { return null; }
        @Override public void image(String key, int[] argb, int iw, int ih, float x, float y, float w, float hh) {
            mix(key); mix(iw, ih, x, y, w, hh);
            for (int i = 0; i < iw * ih; i++) h = 31 * h + argb[i];
        }
        @Override public void imageAffine(String key, int[] argb, int iw, int ih, float ox, float oy, float ux, float uy, float vx, float vy) {
            mix(key); mix(iw, ih, ox, oy, ux, uy, vx, vy);
            for (int i = 0; i < iw * ih; i++) h = 31 * h + argb[i];
        }
    }

    static long frames(Boss boss, Drop d, long seed, boolean own, long from, long to) {
        SlayerTimeline tl = new SlayerTimeline(boss, d, seed, own);
        SlayerScene.Show show = new SlayerScene.Show();
        show.line = "1 in 100";
        Hash hash = new Hash();
        for (long t = from; t < to; t += 16) SlayerScene.draw(hash, tl, show, t, 640, 360);
        return hash.h;
    }

    static List<Drop> drops(Boss b) {
        List<Drop> out = new ArrayList<>();
        for (Drop d : Drop.values()) if (d.from(b)) out.add(d);
        return out;
    }

    public static void main(String[] a) {
        long[] seeds = {1, 7, 42, 99_991, 123_456_789};
        for (Boss b : Boss.values()) {
            for (long seed : seeds) {
                long ref = frames(b, Drop.BUST, seed, true, 0, SlayerTimeline.REVEAL);
                for (Drop d : drops(b)) {
                    for (boolean own : new boolean[]{true, false}) {
                        check(b + ": before the reveal, " + d + (own ? "" : " (plain endings)") + " draws as a bust (seed " + seed + ")",
                                frames(b, d, seed, own, 0, SlayerTimeline.REVEAL) == ref);
                    }
                }
            }
            for (Drop d : drops(b)) {
                if (!d.win()) continue;
                check(b + ": " + d + " draws differently from a bust after the reveal",
                        frames(b, d, 7, true, SlayerTimeline.REVEAL, SlayerTimeline.REVEAL + 600)
                                != frames(b, Drop.BUST, 7, true, SlayerTimeline.REVEAL, SlayerTimeline.REVEAL + 600));
            }

            // The sound: everything before the reveal renders to the very same samples.
            for (long seed : new long[]{3, 77}) {
                float[] base = null;
                for (Drop d : drops(b)) {
                    List<HellionSound.Cue> before = new ArrayList<>();
                    for (HellionSound.Cue c : SlayerSound.schedule(new SlayerTimeline(b, d, seed))) if (c.at < SlayerTimeline.REVEAL) before.add(c);
                    float[] pcm = HellionSoundtrack.render(before, SlayerTimeline.REVEAL / 1000f);
                    if (base == null) base = pcm;
                    else check(b + ": before the reveal, " + d + " sounds as a bust (seed " + seed + ")", Arrays.equals(base, pcm));
                }
            }

            for (Drop d : drops(b)) {
                SlayerTimeline tl = new SlayerTimeline(b, d, 5);
                List<HellionSound.Cue> cues = SlayerSound.schedule(tl);
                boolean cut = false, ordered = true, inside = true;
                for (int i = 0; i < cues.size(); i++) {
                    HellionSound.Cue c = cues.get(i);
                    if (c.at == SlayerTimeline.REVEAL && c.cut) cut = true;
                    if (i > 0 && c.at < cues.get(i - 1).at) ordered = false;
                    if (c.at < 0 || c.at > tl.total()) inside = false;
                }
                check(b + " " + d + ": the reveal cuts the build-up dead", cut);
                check(b + " " + d + ": its cues are in order", ordered);
                check(b + " " + d + ": every cue within the cutscene", inside);
                check(b + " " + d + ": fades out by its end", tl.master(tl.total() - 1) < 0.02f);
                check(b + " " + d + ": the drop arrives before the end", !d.win() || tl.arrive() < tl.total() - 1500);
                check(b + " " + d + ": the own ending off is the plain one", new SlayerTimeline(b, d, 5, false).ending()
                        == (d.win() ? Ending.PLAIN : Ending.BUST));
            }
            SlayerTimeline bust = new SlayerTimeline(b, Drop.BUST, 7);
            check(b + ": a bust is over within 1.3 s of the reveal (" + (bust.total() - SlayerTimeline.REVEAL) + ")",
                    bust.total() - SlayerTimeline.REVEAL <= 1300);
        }
        // The user's ask: short build-ups, no colour cycle - under 4 s to the reveal.
        check("the build-up is under 4 s (" + SlayerTimeline.REVEAL + ")", SlayerTimeline.REVEAL < 4000);
        check("the Celeste Dye's arrive is the fight's own, in real time (" + SlayerTimeline.MOON_ARRIVE + " = "
                + com.butcher.render.CelesteFight.ARRIVE_REAL + ")", SlayerTimeline.MOON_ARRIVE == com.butcher.render.CelesteFight.ARRIVE_REAL);
        check("the fight's clock runs one way: world and real agree both ways", fightClock());
        long prev = SlayerTimeline.APPEAR;
        boolean beats = true;
        for (long t : SlayerTimeline.BEATS) {
            beats &= t > prev && t < SlayerTimeline.REVEAL;
            prev = t;
        }
        check("the blows are in order, all before the reveal", beats);
        // The dyes have the grandest endings: the longest of their boss's.
        for (Boss b : Boss.values()) {
            long dye = 0, best = 0;
            for (Drop d : drops(b)) {
                long len = new SlayerTimeline(b, d, 1).arrive();
                if (d.dye()) dye = len;
                else best = Math.max(best, len);
            }
            check(b + ": the dye's ending is the longest", dye >= best);
        }

        // ---- the drop lines (RevTaraDrops)
        check("a Scythe Blade line", RevTaraDrops.of("RARE DROP! (Scythe Blade) (+116% ✯ Magic Find)", Boss.REVENANT) == Drop.SCYTHE_BLADE);
        check("a counted drop", RevTaraDrops.of("VERY RARE DROP! (2x Severed Hand) (+116% ✯ Magic Find)", Boss.REVENANT) == Drop.SEVERED_HAND);
        // Real lines from the records (guild chat quoting them, 2026-10): the name is "Shredded Sinew" now.
        check("Shredded Sinew", RevTaraDrops.of("CRAZY RARE DROP! (Shredded Sinew) (+191% ✯ Magic Find)", Boss.REVENANT)
                == Drop.SHARD_OF_THE_SHREDDED);
        check("the Warden Heart", RevTaraDrops.of("CRAZY RARE DROP! (Warden Heart)", null) == Drop.WARDEN_HEART);
        // "INSANE DROP!" is the top tier now (a real Judgement Core line, 2026-10-24); the Warden Heart's kill played
        // as a bust while it was not read (a follower, 2026-11-13).
        check("an INSANE Warden Heart", RevTaraDrops.of("INSANE DROP! (Warden Heart) (+145% ✯ Magic Find)", Boss.REVENANT)
                == Drop.WARDEN_HEART);
        check("an INSANE Digested Mosquito", RevTaraDrops.of("INSANE DROP! (Digested Mosquito) (+145% ✯ Magic Find)",
                Boss.TARANTULA) == Drop.DIGESTED_MOSQUITO);
        check("a Revenant drop from a Tarantula's quest is a bust", RevTaraDrops.of("RARE DROP! (Scythe Blade)", Boss.TARANTULA) == Drop.BUST);
        check("any other slayer drop is a bust", RevTaraDrops.of("RARE DROP! (4x Foul Flesh) (+116% ✯ Magic Find)", Boss.REVENANT) == Drop.BUST);
        check("the Paragon Shard is either boss's", RevTaraDrops.of("RARE DROP! (Paragon Shard)", Boss.TARANTULA) == Drop.PARAGON);
        check("the Primordial Eye", RevTaraDrops.of("PRAY TO RNGESUS DROP! (Primordial Eye) (+50% ✯ Magic Find)", Boss.TARANTULA)
                == Drop.PRIMORDIAL_EYE);
        check("the Matcha Dye, WOW! way", RevTaraDrops.of("WOW! You found a Matcha Dye!", Boss.REVENANT) == Drop.MATCHA_DYE);
        check("the Brick Red Dye, bracketed", RevTaraDrops.of("PRAY TO RNGESUS DROP! (Brick Red Dye)", Boss.TARANTULA) == Drop.BRICK_RED_DYE);
        check("Diana's unbracketed RARE DROP! is no slayer line", RevTaraDrops.of("RARE DROP! Antique Remedies (+277 Magic Find)", null) == null);
        check("chat is no drop line", RevTaraDrops.of("Friend_A: Scythe Blade when", Boss.REVENANT) == null);
        check("the quest names zombies", RevTaraDrops.questBoss("» Slay 7,200 Combat XP worth of Zombies.") == Boss.REVENANT);
        check("the quest names spiders", RevTaraDrops.questBoss("  » Slay 2,400 Combat XP worth of Spiders.") == Boss.TARANTULA);
        check("other quests name neither", RevTaraDrops.questBoss("» Slay 2,400 Combat XP worth of Blazes.") == null);
        check("the Atoned Horror is the Revenant", RevTaraDrops.bossOf("☠ Atoned Horror 8.5M❤") == Boss.REVENANT);
        check("the Broodfather is the Tarantula", RevTaraDrops.bossOf("☠ Tarantula Broodfather V 2M❤") == Boss.TARANTULA);
        check("tier V", RevTaraDrops.tierOf("☠ Revenant Horror V 8M❤") == 5);
        check("tier IV", RevTaraDrops.tierOf("☠ Revenant Horror IV 400k❤") == 4);
        check("tier V by its own name", RevTaraDrops.tierOf("☠ Primordial Broodfather 2M❤") == 5);
        check("colour codes ignored", RevTaraDrops.tierOf("§c☠ §bTarantula Broodfather §cIV §a740k§c❤") == 4);

        // ---- The Hunt (the Sven Packmaster): written before any real Sven kill was recorded - check against the first.
        check("the Overflux Capacitor", RevTaraDrops.of("CRAZY RARE DROP! (Overflux Capacitor) (+116% ✯ Magic Find)", Boss.SVEN) == Drop.OVERFLUX_CAPACITOR);
        check("the Red Claw Egg", RevTaraDrops.of("VERY RARE DROP! (Red Claw Egg) (+116% ✯ Magic Find)", Boss.SVEN) == Drop.RED_CLAW_EGG);
        check("the Grizzly Salmon", RevTaraDrops.of("RARE DROP! (Grizzly Salmon) (+116% ✯ Magic Find)", Boss.SVEN) == Drop.GRIZZLY_SALMON);
        check("the Celeste Dye, WOW! way", RevTaraDrops.of("WOW! [MVP+] caciula found a Celeste Dye!", Boss.SVEN) == Drop.CELESTE_DYE);
        check("the Celeste Dye, bracketed", RevTaraDrops.of("PRAY TO RNGESUS DROP! (Celeste Dye)", Boss.SVEN) == Drop.CELESTE_DYE);
        check("a Sven drop from a Revenant's quest is a bust", RevTaraDrops.of("RARE DROP! (Overflux Capacitor)", Boss.REVENANT) == Drop.BUST);
        check("Hamster Wheels are a bust", RevTaraDrops.of("RARE DROP! (4x Hamster Wheel) (+116% ✯ Magic Find)", Boss.SVEN) == Drop.BUST);
        check("the Paragon Shard is Sven's too", RevTaraDrops.of("RARE DROP! (Paragon Shard)", Boss.SVEN) == Drop.PARAGON);
        check("the quest names wolves", RevTaraDrops.questBoss("» Slay 2,000 Combat XP worth of Wolves.") == Boss.SVEN);
        check("the Packmaster is Sven", RevTaraDrops.bossOf("☠ Sven Packmaster 1.2M❤") == Boss.SVEN);
        check("its pups are not", RevTaraDrops.bossOf("Sven Pup 45k❤") == null);
        check("Sven tier IV", RevTaraDrops.tierOf("☠ Sven Packmaster IV 2M❤") == 4);
        check("Sven tier III", RevTaraDrops.tierOf("☠ Sven Packmaster III 750k❤") == 3);
        // Tier V (SkyBlock 0.28, 2026-12-08): the Packmaster Soul. No real nametag recorded yet - check the first.
        check("the Packmaster Soul is Sven", RevTaraDrops.bossOf("☠ Packmaster Soul 60M❤") == Boss.SVEN);
        check("the Packmaster Soul is tier V", RevTaraDrops.tierOf("§c☠ §bPackmaster Soul §a60M§c❤") == 5);
        check("its Alpha Chiefs are not the boss", RevTaraDrops.bossOf("Packmaster Soul's Alpha Chief 8M❤") == null
                && RevTaraDrops.bossOf("☠ Possessed Alpha Chief 8M❤") == null);
        check("the soul's spawn line is a wolf quest", com.butcher.detect.SlayerQuest.bossOf("SLAYER BOSS! The Packmaster Soul spawned!")
                == com.butcher.detect.SlayerQuest.Type.WOLF);
        check("Sven's top tier is V, its wins play from IV", Boss.SVEN.top == 5 && Boss.SVEN.winsFrom == 4
                && Boss.REVENANT.top == 5 && Boss.REVENANT.winsFrom == 5);
        check("below the top: the dye always, a Sven tier IV win, never a Revenant tier IV win",
                Boss.SVEN.playsBelowTop(3, Drop.CELESTE_DYE) && Boss.SVEN.playsBelowTop(4, Drop.OVERFLUX_CAPACITOR)
                        && !Boss.SVEN.playsBelowTop(3, Drop.OVERFLUX_CAPACITOR) && !Boss.SVEN.playsBelowTop(4, Drop.BUST)
                        && !Boss.REVENANT.playsBelowTop(4, Drop.SCYTHE_BLADE) && Boss.REVENANT.playsBelowTop(4, Drop.MATCHA_DYE));
        for (String[] t : new String[][]{{"Soul of the Omega", "SOUL_OF_THE_OMEGA"}, {"Plasma Nucleus", "PLASMA_NUCLEUS"},
                {"Pointy Eye", "POINTY_EYE"}, {"Slayen't Ring", "SLAYENT_RING"}, {"Nature Spirit", "NATURE_SPIRIT"},
                {"Ever Regenerating Heart", "EVER_REGENERATING_HEART"}, {"Bowl of Fresh Air", "BOWL_OF_FRESH_AIR"}}) {
            check("tier V's " + t[0], RevTaraDrops.of("CRAZY RARE DROP! (" + t[0] + ") (+212% ✯ Magic Find)", Boss.SVEN) == Drop.valueOf(t[1]));
        }
        check("Golden Teeth are a bust", RevTaraDrops.of("RARE DROP! (Golden Tooth) (+212% ✯ Magic Find)", Boss.SVEN) == Drop.BUST);
        check("a Packmaster Shard is no Paragon", RevTaraDrops.of("RARE DROP! (Packmaster Shard)", Boss.SVEN) == Drop.BUST);
        {
            // Sven's drops stay in worth order, cheapest first (the better of two lines in one kill wins).
            Drop last = null;
            boolean ordered = true;
            for (Drop d : Drop.values()) {
                if (d.boss != Boss.SVEN) continue;
                if (last != null && d.ordinal() < last.ordinal()) ordered = false;
                last = d;
            }
            check("the Celeste Dye is the Sven's last", ordered && last == Drop.CELESTE_DYE);
        }
        {
            java.util.List<String> got = new java.util.ArrayList<>();
            com.butcher.detect.RevTaraWatcher w = new com.butcher.detect.RevTaraWatcher(new com.butcher.detect.DecisionLog(),
                    new com.butcher.detect.RevTaraWatcher.Listener() {
                        public void kill(Boss b) { got.add("kill " + b); }
                        public void resolve(Boss b, Drop d, String line) { got.add("resolve " + d); }
                        public void killKnown(Boss b, Drop d, String line) { got.add("known " + d); }
                    });
            w.self = "caciula";
            long t0 = 5_000_000;
            w.onChatLine("SLAYER QUEST STARTED!", t0);
            w.onChatLine("» Slay 2,000 Combat XP worth of Wolves.", t0 + 5);
            String full = "☠ Packmaster Soul 60M❤", low = "☠ Packmaster Soul 0❤";
            com.butcher.detect.RevTaraWatcher.Tag owner = new com.butcher.detect.RevTaraWatcher.Tag(42, "Spawned by: caciula", 25);
            w.observe(java.util.List.of(new com.butcher.detect.RevTaraWatcher.Tag(40, full, 25), owner), false, t0 + 20_000);
            // It turns invisible to possess an Alpha Chief: say its nametag goes at 40M and comes back as the same entity.
            w.observe(java.util.List.of(new com.butcher.detect.RevTaraWatcher.Tag(40, "☠ Packmaster Soul 40M❤", 25), owner), false, t0 + 30_000);
            w.observe(java.util.List.of(owner), false, t0 + 30_050);
            w.observe(java.util.List.of(new com.butcher.detect.RevTaraWatcher.Tag(40, "☠ Packmaster Soul 38M❤", 25), owner), false, t0 + 36_000);
            // A Chief it possesses dies: not the boss.
            w.observe(java.util.List.of(new com.butcher.detect.RevTaraWatcher.Tag(40, "☠ Packmaster Soul 38M❤", 25), owner,
                    new com.butcher.detect.RevTaraWatcher.Tag(60, "☠ Possessed Alpha Chief 0❤", 9)), false, t0 + 40_000);
            check("a possession and a Chief's death open nothing", got.isEmpty());
            w.observe(java.util.List.of(new com.butcher.detect.RevTaraWatcher.Tag(40, low, 25), owner), false, t0 + 60_000);
            check("a tier V Sven kill opens The Hunt, after its nametag came back", got.equals(java.util.List.of("kill SVEN")));
            w.onChatLine("CRAZY RARE DROP! (Soul of the Omega) (+212% ✯ Magic Find)", t0 + 60_800);
            check("its Soul of the Omega fills it in", got.equals(java.util.List.of("kill SVEN", "resolve SOUL_OF_THE_OMEGA")));
            // Back as a new entity with no "Spawned by" tag near it: still ours, close by.
            got.clear();
            long t2 = t0 + 200_000;
            w.onChatLine("SLAYER QUEST COMPLETE!", t0 + 61_000);
            w.onChatLine("SLAYER QUEST STARTED!", t2);
            w.onChatLine("» Slay 20,000 Combat XP worth of Wolves.", t2 + 5);
            com.butcher.detect.RevTaraWatcher.Tag owner2 = new com.butcher.detect.RevTaraWatcher.Tag(72, "Spawned by: caciula", 25);
            w.observe(java.util.List.of(new com.butcher.detect.RevTaraWatcher.Tag(70, full, 25), owner2), false, t2 + 10_000);
            w.observe(java.util.List.of(new com.butcher.detect.RevTaraWatcher.Tag(70, "☠ Packmaster Soul 40M❤", 25), owner2), false, t2 + 20_000);
            w.observe(java.util.List.of(), false, t2 + 20_050);
            w.observe(java.util.List.of(new com.butcher.detect.RevTaraWatcher.Tag(90, "☠ Packmaster Soul 39M❤", 36)), false, t2 + 25_000);
            w.observe(java.util.List.of(new com.butcher.detect.RevTaraWatcher.Tag(90, "☠ Packmaster Soul 39M❤", 36)), false, t2 + 26_100);
            w.observe(java.util.List.of(new com.butcher.detect.RevTaraWatcher.Tag(90, low, 36)), false, t2 + 50_000);
            check("a soul back as a new entity is still yours", got.equals(java.util.List.of("kill SVEN")));
            w.onChatLine("SLAYER QUEST COMPLETE!", t2 + 51_000);
            check("and a bust at quest complete", got.equals(java.util.List.of("kill SVEN", "resolve BUST")));
            // Someone else's soul turning up while yours is gone is not yours.
            got.clear();
            long t3 = t2 + 200_000;
            w.onChatLine("SLAYER QUEST STARTED!", t3);
            w.onChatLine("» Slay 20,000 Combat XP worth of Wolves.", t3 + 5);
            com.butcher.detect.RevTaraWatcher.Tag owner3 = new com.butcher.detect.RevTaraWatcher.Tag(102, "Spawned by: caciula", 25);
            w.observe(java.util.List.of(new com.butcher.detect.RevTaraWatcher.Tag(100, full, 25), owner3), false, t3 + 10_000);
            w.observe(java.util.List.of(), false, t3 + 20_000);
            com.butcher.detect.RevTaraWatcher.Tag theirs = new com.butcher.detect.RevTaraWatcher.Tag(112, "Spawned by: Friend_A", 25);
            w.observe(java.util.List.of(new com.butcher.detect.RevTaraWatcher.Tag(110, "☠ Packmaster Soul 20M❤", 25), theirs), false, t3 + 21_000);
            w.observe(java.util.List.of(new com.butcher.detect.RevTaraWatcher.Tag(110, "☠ Packmaster Soul 20M❤", 25), theirs), false, t3 + 23_000);
            w.observe(java.util.List.of(new com.butcher.detect.RevTaraWatcher.Tag(110, low, 25), theirs), false, t3 + 30_000);
            check("someone else's soul is not yours", got.isEmpty());
            // A soul with no tag already in view before yours went is not yours either.
            w.onChatLine("SLAYER QUEST FAILED!", t3 + 31_000);
            w.onChatLine("SLAYER QUEST STARTED!", t3 + 50_000);
            w.onChatLine("» Slay 20,000 Combat XP worth of Wolves.", t3 + 50_005);
            com.butcher.detect.RevTaraWatcher.Tag mine = new com.butcher.detect.RevTaraWatcher.Tag(140, full, 25);
            com.butcher.detect.RevTaraWatcher.Tag owner6 = new com.butcher.detect.RevTaraWatcher.Tag(142, "Spawned by: caciula", 25);
            com.butcher.detect.RevTaraWatcher.Tag near = new com.butcher.detect.RevTaraWatcher.Tag(150, "☠ Packmaster Soul 30M❤", 64);
            w.observe(java.util.List.of(mine, owner6, near), false, t3 + 60_000);
            w.observe(java.util.List.of(mine, owner6, near), false, t3 + 62_000);
            w.observe(java.util.List.of(near), false, t3 + 63_000);
            w.observe(java.util.List.of(near), false, t3 + 65_000);
            w.observe(java.util.List.of(new com.butcher.detect.RevTaraWatcher.Tag(150, low, 64)), false, t3 + 70_000);
            check("a soul in view before yours went is not yours", got.isEmpty());
            w.onChatLine("SLAYER QUEST FAILED!", t3 + 40_000);
            // Tier IV now plays its wins known, never a bust.
            got.clear();
            long t4 = t3 + 200_000;
            w.onChatLine("SLAYER QUEST STARTED!", t4);
            w.onChatLine("» Slay 10,000 Combat XP worth of Wolves.", t4 + 5);
            com.butcher.detect.RevTaraWatcher.Tag owner4 = new com.butcher.detect.RevTaraWatcher.Tag(122, "Spawned by: caciula", 25);
            w.observe(java.util.List.of(new com.butcher.detect.RevTaraWatcher.Tag(120, "☠ Sven Packmaster IV 10M❤", 25), owner4), false, t4 + 10_000);
            w.observe(java.util.List.of(new com.butcher.detect.RevTaraWatcher.Tag(120, "☠ Sven Packmaster IV 0❤", 25), owner4), false, t4 + 30_000);
            check("a tier IV Sven kill opens nothing", got.isEmpty());
            w.onChatLine("CRAZY RARE DROP! (Overflux Capacitor) (+116% ✯ Magic Find)", t4 + 31_200);
            w.onChatLine("SLAYER QUEST COMPLETE!", t4 + 31_500);
            w.onChatLine("   Wolf Slayer LVL 7 - Next LVL in 10,000 XP!", t4 + 31_510);
            check("its Overflux plays, known", got.equals(java.util.List.of("known OVERFLUX_CAPACITOR")));
            got.clear();
            long t5 = t4 + 200_000;
            w.onChatLine("SLAYER QUEST STARTED!", t5);
            w.onChatLine("» Slay 10,000 Combat XP worth of Wolves.", t5 + 5);
            com.butcher.detect.RevTaraWatcher.Tag owner5 = new com.butcher.detect.RevTaraWatcher.Tag(132, "Spawned by: caciula", 25);
            w.observe(java.util.List.of(new com.butcher.detect.RevTaraWatcher.Tag(130, "☠ Sven Packmaster IV 10M❤", 25), owner5), false, t5 + 10_000);
            w.observe(java.util.List.of(new com.butcher.detect.RevTaraWatcher.Tag(130, "☠ Sven Packmaster IV 0❤", 25), owner5), false, t5 + 30_000);
            w.onChatLine("RARE DROP! (4x Hamster Wheel) (+116% ✯ Magic Find)", t5 + 31_200);
            w.onChatLine("SLAYER QUEST COMPLETE!", t5 + 31_500);
            w.onChatLine("   Wolf Slayer LVL 7 - Next LVL in 9,500 XP!", t5 + 31_510);
            w.afterTick(t5 + 40_000);
            check("a tier IV with nothing plays nothing", got.isEmpty());
            // A tier III: nothing opens on the kill.
            got.clear();
            long t1 = t0 + 500_000;
            w.onChatLine("SLAYER QUEST COMPLETE!", t0 + 61_000);
            w.onChatLine("SLAYER QUEST STARTED!", t1);
            w.onChatLine("» Slay 750 Combat XP worth of Wolves.", t1 + 5);
            w.observe(java.util.List.of(new com.butcher.detect.RevTaraWatcher.Tag(50, "☠ Sven Packmaster III 750k❤", 25), new com.butcher.detect.RevTaraWatcher.Tag(52, "Spawned by: caciula", 25)), false, t1 + 10_000);
            w.observe(java.util.List.of(new com.butcher.detect.RevTaraWatcher.Tag(50, "☠ Sven Packmaster III 0❤", 25), new com.butcher.detect.RevTaraWatcher.Tag(52, "Spawned by: caciula", 25)), false, t1 + 30_000);
            check("a tier III Sven kill does not open", got.isEmpty());
        }

        // ---- Necron's Chest: the pure readers (the screen and the inventory are checked in game).
        {
            check("a Bedrock Chest screen", com.butcher.detect.DungeonChestWatcher.DungeonDrops.isRewardChest("Bedrock Chest"));
            check("an Obsidian screen, bare", com.butcher.detect.DungeonChestWatcher.DungeonDrops.isRewardChest("Obsidian"));
            check("not Croesus", !com.butcher.detect.DungeonChestWatcher.DungeonDrops.isRewardChest("Croesus"));
            check("not a Gold Chest", !com.butcher.detect.DungeonChestWatcher.DungeonDrops.isRewardChest("Gold Chest"));
            check("an MM entry is Master Mode", Boolean.TRUE.equals(com.butcher.detect.DungeonChestWatcher.DungeonDrops.masterOfEntry("§aRicky §eentered §cMM §eThe Catacombs, §eFloor VII§e!")));
            check("a Floor entry is not", Boolean.FALSE.equals(com.butcher.detect.DungeonChestWatcher.DungeonDrops.masterOfEntry("Ricky entered The Catacombs, Floor VII!")));
            check("other chat says nothing", com.butcher.detect.DungeonChestWatcher.DungeonDrops.masterOfEntry("Ricky joined the dungeon group!") == null);
            check("a Master Mode Croesus screen", Boolean.TRUE.equals(com.butcher.detect.DungeonChestWatcher.DungeonDrops.masterOfTitle("Master Mode The Catacombs - Floor VII")));
            check("a Floor Croesus screen", Boolean.FALSE.equals(com.butcher.detect.DungeonChestWatcher.DungeonDrops.masterOfTitle("The Catacombs - Floor VII")));
            check("a chest screen says nothing", com.butcher.detect.DungeonChestWatcher.DungeonDrops.masterOfTitle("Bedrock Chest") == null);
            check("the Handle by id", com.butcher.detect.DungeonChestWatcher.DungeonDrops.of("NECRON_HANDLE", "x") == Drop.NECRONS_HANDLE);
            check("a shiny Handle by name", com.butcher.detect.DungeonChestWatcher.DungeonDrops.of(null, "§6Shiny Necron's Handle") == Drop.NECRONS_HANDLE);
            check("a scroll by id", com.butcher.detect.DungeonChestWatcher.DungeonDrops.of("IMPLOSION_SCROLL", null) == Drop.IMPLOSION);
            check("a scroll by exact name", com.butcher.detect.DungeonChestWatcher.DungeonDrops.of(null, "§5Shadow Warp") == Drop.SHADOW_WARP);
            check("not a word in some other name", com.butcher.detect.DungeonChestWatcher.DungeonDrops.of(null, "Implosion Belt") == null);
            check("the dye by id", com.butcher.detect.DungeonChestWatcher.DungeonDrops.of("DYE_NECRON", "Necron Dye") == Drop.NECRON_DYE);
            check("Wither Essence is none", com.butcher.detect.DungeonChestWatcher.DungeonDrops.of("ESSENCE_WITHER", "Wither Essence x40") == null);
            check("a reward line naming you", com.butcher.detect.DungeonChestWatcher.DungeonDrops.ofChat("RARE REWARD! [MVP+] caciula unlocked Necron's Handle!", "caciula") == Drop.NECRONS_HANDLE);
            check("the found-in-chest way", com.butcher.detect.DungeonChestWatcher.DungeonDrops.ofChat("INSANE REWARD! [VIP] caciula found a Necron Dye in their Bedrock Chest!", "caciula") == Drop.NECRON_DYE);
            check("someone else's reward", com.butcher.detect.DungeonChestWatcher.DungeonDrops.ofChat("RARE REWARD! [VIP] FlareGrinder unlocked Necron's Handle!", "caciula") == null);
            check("party chat never", com.butcher.detect.DungeonChestWatcher.DungeonDrops.ofChat("Party > [MVP+] caciula: RARE REWARD! caciula unlocked Necron's Handle!", "caciula") == null);
            check("Paragon is no Necron outcome", !Drop.PARAGON.from(Boss.NECRON) && Drop.PARAGON.from(Boss.SVEN));
        }

        System.out.println(passed + " passed, " + failed + " failed");
        if (failed > 0) System.exit(1);
    }
}
