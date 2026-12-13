import com.butcher.anim.ChopTimeline;
import com.butcher.anim.SeraphTimeline;
import com.butcher.anim.SeraphTimeline.Drop;
import com.butcher.anim.SeraphTimeline.Ending;
import com.butcher.anim.SeraphTimeline.Glass;
import com.butcher.audio.SeraphSound;
import com.butcher.render.ChopScene;
import com.butcher.render.SeraphScene;

import javax.imageio.ImageIO;
import java.awt.image.BufferedImage;
import java.io.File;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

/**
 * Offline checks for "The Seraph's Glyph". The one that matters: nothing drawn or heard before the reveal depends on
 * the drop - every draw call of every frame is hashed (the scene's rasterised image pixel by pixel) and the audio
 * rendered, for every drop, on several seeds, and they must agree.
 *
 * The models are rasterised, so they need textures: with -Dvanilla (a folder of the game's own PNGs, as the preview
 * takes) the real ones, else made-up ones of the right sizes - the honesty check does not care what they look like.
 *
 *   javac -d out -cp slf4j.jar -sourcepath "src/main/java;tools" tools/SeraphTest.java tools/SeraphSoundtrack.java
 *   java -cp "out;slf4j.jar;src/main/resources" SeraphTest
 */
public final class SeraphTest {
    static int passed, failed;

    static void check(String what, boolean ok) {
        if (ok) passed++;
        else {
            failed++;
            System.out.println("FAIL " + what);
        }
    }

    /** Hashes every primitive drawn, and every image's pixels. */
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
        public void image(String key, int[] argb, int iw, int ih, float x, float y, float w, float h2) {
            mix(key);
            mix(iw, ih, x, y, w, h2);
            for (int i = 0; i < iw * ih; i += 3) h = 31 * h + argb[i];
        }
    }

    static long frames(Drop d, long seed, long from, long to) {
        SeraphTimeline tl = new SeraphTimeline(d, seed);
        Hash hash = new Hash();
        for (long t = from; t < to; t += 16) SeraphScene.draw(hash, hash::fill, tl, t, 640, 360);
        return hash.h;
    }

    /** A texture of the game's size for {@code path}: the real one from -Dvanilla, else made up (some holes, for cutout). */
    static BufferedImage texture(String path) {
        String name = path.substring(path.lastIndexOf('/') + 1);
        String van = System.getProperty("vanilla");
        if (van != null) {
            try {
                File f = new File(van, name);
                if (f.exists()) return ImageIO.read(f);
            } catch (Exception ignored) { }
        }
        int w = 16, h = 16;
        if (name.startsWith("enderman")) { w = 64; h = 32; }
        if (name.equals("end_crystal.png")) { w = 128; h = 64; }
        if (name.equals("end_crystal_beam.png")) h = 256;
        if (name.startsWith("sga_")) { w = 8; h = 8; }
        BufferedImage img = new BufferedImage(w, h, BufferedImage.TYPE_INT_ARGB);
        int seed = name.hashCode();
        for (int y = 0; y < h; y++) {
            for (int x = 0; x < w; x++) {
                int v = (x * 73856093) ^ (y * 19349663) ^ seed;
                boolean hole = (name.equals("glass.png") || name.contains("eyes") || name.equals("end_crystal.png")) && (v & 3) == 0;
                img.setRGB(x, y, hole ? 0 : 0xFF000000 | (v & 0xFFFFFF));
            }
        }
        return img;
    }

    public static void main(String[] a) {
        SeraphScene.loadTextures(SeraphTest::texture);
        BufferedImage skin = new BufferedImage(64, 64, BufferedImage.TYPE_INT_ARGB);
        for (int y = 0; y < 64; y++) for (int x = 0; x < 64; x++) skin.setRGB(x, y, 0xFF000000 | ((x * 31 + y * 17) * 2654435761L > 0 ? 0x808080 : 0x404040) ^ (x * y));
        SeraphScene.dropSkin(skin);
        SeraphScene.rasterScale = 1f;

        long[] seeds = {1, 7, 42, 99_991, 123_456_789};
        for (long seed : seeds) {
            long ref = frames(Drop.BUST, seed, 0, SeraphTimeline.REVEAL);
            for (Drop d : Drop.values()) {
                check("before the reveal, " + d + " draws the same as a bust (seed " + seed + ")",
                        frames(d, seed, 0, SeraphTimeline.REVEAL) == ref);
            }
        }
        check("a win draws differently from a bust after the reveal",
                frames(Drop.ETHERWARP_MERGER, 7, SeraphTimeline.REVEAL, SeraphTimeline.REVEAL + 600)
                        != frames(Drop.BUST, 7, SeraphTimeline.REVEAL, SeraphTimeline.REVEAL + 600));

        // The sound: everything before the reveal renders to the very same samples for every drop.
        for (long seed : new long[]{3, 77}) {
            float[] base = null;
            for (Drop d : Drop.values()) {
                List<SeraphSound.Cue> before = new ArrayList<>();
                for (SeraphSound.Cue c : SeraphSound.schedule(new SeraphTimeline(d, seed))) if (c.at < SeraphTimeline.REVEAL) before.add(c);
                float[] pcm = SeraphSoundtrack.render(before, SeraphTimeline.REVEAL / 1000f);
                if (base == null) base = pcm;
                else check("before the reveal, " + d + " sounds the same as a bust (seed " + seed + ")", Arrays.equals(base, pcm));
            }
        }

        // The timing (the user, 2026-11-08: a bust about 4 s in all).
        SeraphTimeline bust = new SeraphTimeline(Drop.BUST, 1);
        check("a bust is over within 1 s of the reveal (" + bust.total() + ")", bust.total() - SeraphTimeline.REVEAL <= 1000);
        check("a bust is about 4 s in all (" + bust.total() + ")", bust.total() >= 3600 && bust.total() <= 4500);
        check("the build-up is 3-4 s (" + SeraphTimeline.REVEAL + ")", SeraphTimeline.REVEAL >= 3000 && SeraphTimeline.REVEAL <= 4000);
        // The adrenaline (the user, 2026-11-09): a heartbeat that races to the throw, then a held breath to the landing.
        long[] hearts = SeraphTimeline.HEARTS;
        boolean racing = hearts.length >= 6 && hearts[hearts.length - 1] == SeraphTimeline.RELEASE;
        for (int i = 2; i < hearts.length; i++) racing &= hearts[i] - hearts[i - 1] < hearts[i - 1] - hearts[i - 2];
        check("the heartbeat races, every gap shorter than the last, the last beat the throw (" + java.util.Arrays.toString(hearts) + ")", racing);
        check("no heartbeat while the glyph flies", SeraphTimeline.pulse(SeraphTimeline.REVEAL - 1) < 0.01f);
        // The jackpot's end stone thuds when each stone lands, not on a fixed beat.
        SeraphTimeline idol = new SeraphTimeline(Drop.END_STONE_IDOL, 5);
        java.util.Set<Long> cueTimes = new java.util.HashSet<>();
        for (SeraphSound.Cue c : SeraphSound.schedule(idol)) cueTimes.add(c.at);
        boolean thuds = true;
        for (float[] s : SeraphTimeline.jStones(5)) {
            long land = SeraphTimeline.J_SHOCK + Math.round(SeraphTimeline.jStoneLands(s) * 1000f);
            boolean near = false;
            for (long c : cueTimes) near |= Math.abs(c - land) < 60;
            thuds &= near;
        }
        check("every end stone is heard landing", thuds);
        check("the throw can be followed: held and charged for 0.5 s, in the air for 0.45 s or more",
                SeraphTimeline.RELEASE - SeraphTimeline.THROW >= 500 && SeraphTimeline.REVEAL - SeraphTimeline.RELEASE >= 450);
        check("the glyph is thrown when the shield is gone and lands at the reveal",
                SeraphTimeline.THROW >= SeraphTimeline.HANG && SeraphTimeline.throwK(SeraphTimeline.REVEAL) == 1f
                        && SeraphTimeline.throwK(SeraphTimeline.REVEAL - 1) < 1f);
        check("the shield counts 100 hits down to 0", SeraphTimeline.hitsLeft(SeraphTimeline.APPEAR - 1) == 100
                && SeraphTimeline.hitsLeft(SeraphTimeline.HANG) == 0);
        boolean cycle = true;
        for (int i = 0; i < SeraphTimeline.STEPS.length; i++) {
            Glass g = bust.glass(SeraphTimeline.STEPS[i] + 1);
            if (g != SeraphTimeline.CYCLE[i % SeraphTimeline.CYCLE.length]) cycle = false;
        }
        check("every hit ticks the glass one step round the fixed cycle", cycle);
        boolean race = true, shorter = true;
        long[] fl = SeraphTimeline.FLICKS;
        for (int i = 0; i < fl.length; i++) {
            if (bust.glass(fl[i] + 1) != SeraphTimeline.CYCLE[(SeraphTimeline.HITS + i) % SeraphTimeline.CYCLE.length]) race = false;
            if (i > 1 && fl[i] - fl[i - 1] > fl[i - 1] - fl[i - 2]) shorter = false;
            if (i > 0 && fl[i] - fl[i - 1] < SeraphTimeline.FLICK_MIN - 1) shorter = false;
        }
        check("the race carries on round the same cycle", race && fl.length >= 6);
        check("the race's steps only get shorter, never below " + SeraphTimeline.FLICK_MIN + " ms", shorter);
        check("the hits get faster too", SeraphTimeline.STEPS[2] - SeraphTimeline.STEPS[1] < SeraphTimeline.STEPS[1] - SeraphTimeline.STEPS[0]);
        check("black is in the cycle, so landing on it is believable", Arrays.asList(SeraphTimeline.CYCLE).contains(Glass.BLACK));
        check("the void creeps in step by step and stops short of full before the landing",
                SeraphTimeline.creep(SeraphTimeline.APPEAR) < SeraphTimeline.creep(SeraphTimeline.HANG)
                        && SeraphTimeline.creep(SeraphTimeline.REVEAL - 1) <= 1f);
        for (Drop d : Drop.values()) {
            SeraphTimeline tl = new SeraphTimeline(d, 1);
            check(d + " fades out by its end", tl.master(tl.total() - 1) < 0.02f);
            check(d + " lands on its own glass", tl.glass(SeraphTimeline.REVEAL) == d.lands && tl.glassRgb(SeraphTimeline.REVEAL) == d.lands.rgb);
            check(d + ": only a bust lands on black", (d.lands == Glass.BLACK) == !d.win());
            check(d + ": its name comes after the reveal", !d.win() || tl.arrive() > SeraphTimeline.REVEAL);
        }
        check("the four cheap drops play the plain ending (the user, 2026-11-08)",
                Drop.BLOOD_CHALICE.ending == Ending.PLAIN && Drop.ESPRESSO.ending == Ending.PLAIN
                        && Drop.SINFUL_DICE.ending == Ending.PLAIN && Drop.VOID_SKIN.ending == Ending.PLAIN);
        boolean stands = true;
        for (Drop d : Drop.values()) {
            SeraphTimeline tl = new SeraphTimeline(d, 1);
            if (d.ending != Ending.EYE && !tl.beaconStands(tl.total() - 1)) stands = false;
        }
        check("the beam always rises out of its glyph - only the Eye's bursts, into the core", stands);
        check("every drop is shown as its own head (the Summoning Eye too)", Drop.SUMMONING_EYE.head);
        check("no sound is cut off after the reveal: the reveal's is the only cut", noLaterCut());
        check("a bust's beam sputters out and its Seraph blinks away before it ends",
                bust.beam(SeraphTimeline.REVEAL + 100) > 0.3f && bust.beam(SeraphTimeline.B_DEAD + 1) == 0f
                        && !bust.seraphShown(SeraphTimeline.B_BLINK) && SeraphTimeline.B_BLINK < bust.total());

        // The jackpot.
        SeraphTimeline jp = new SeraphTimeline(Drop.ARTIFACT_UPGRADE, 1);
        check("the jackpot: the Seraph out, eight in, the stare, the pull, the shock, the drop",
                SeraphTimeline.J_VANISH < SeraphTimeline.jIn(0) && SeraphTimeline.jIn(SeraphTimeline.J_COUNT - 1) < SeraphTimeline.J_STARE
                        && SeraphTimeline.J_STARE < SeraphTimeline.J_PULL && SeraphTimeline.J_PULL < SeraphTimeline.J_PULLED
                        && SeraphTimeline.J_PULLED <= SeraphTimeline.J_SHOCK && SeraphTimeline.J_SHOCK < jp.arrive());

        // The Eye.
        SeraphTimeline ey = new SeraphTimeline(Drop.JUDGEMENT_CORE, 1);
        long[] eyeBeats = {SeraphTimeline.REVEAL, SeraphTimeline.E_SUCK, SeraphTimeline.E_CRACK[0], SeraphTimeline.E_CRACK[1], SeraphTimeline.E_CRACK[2],
                SeraphTimeline.E_BURST, SeraphTimeline.E_OPEN[0], SeraphTimeline.E_OPEN[1], SeraphTimeline.E_OPEN[2], SeraphTimeline.E_UP,
                SeraphTimeline.E_LEFT, SeraphTimeline.E_RIGHT, SeraphTimeline.E_CENTRE, SeraphTimeline.E_BLINK, SeraphTimeline.E_PULSE,
                SeraphTimeline.E_PULL, SeraphTimeline.E_PULLED, SeraphTimeline.E_TRANSFORM, SeraphTimeline.E_TRANSFORM + SeraphTimeline.E_TURN,
                SeraphTimeline.E_SHOW, ey.arrive()};
        check("the eye: the beam sucked in, three cracks, the burst, three lid steps, up, left, right, out, a blink, the pulse, the pull, "
                + "the turn into the real head, the showcase", increasing(eyeBeats));
        check("the core turns a whole turn into the real head, and swings well round in its showcase",
                Math.abs(ey.eyeTurn(SeraphTimeline.E_TRANSFORM + SeraphTimeline.E_TURN)[0] - 360f) < 1f
                        && Math.abs(ey.eyeTurn(SeraphTimeline.E_SHOW + 2000)[0] - 360f) > 25f);
        check("the eye's beam is gone before the glass cracks", ey.beam(SeraphTimeline.E_CRACK[0]) < 0.01f);
        check("the eye is shut until it opens, a slit, half, then open",
                ey.eyeLids(SeraphTimeline.E_OPEN[0] - 1) == 0 && ey.eyeLids(SeraphTimeline.E_OPEN[0]) == 1
                        && ey.eyeLids(SeraphTimeline.E_OPEN[1]) == 2 && ey.eyeLids(SeraphTimeline.E_OPEN[2]) == 3);
        check("the eye blinks", ey.eyeLids(SeraphTimeline.E_BLINK + 80) == 0 && ey.eyeLids(SeraphTimeline.E_BLINK + 200) == 3);
        check("the eye looks up at the Seraph, then at each crystal, then straight out",
                ey.eyeLook(SeraphTimeline.E_UP + 50)[1] < 0 && ey.eyeLook(SeraphTimeline.E_LEFT + 50)[0] < 0
                        && ey.eyeLook(SeraphTimeline.E_RIGHT + 50)[0] > 0 && ey.eyeLook(SeraphTimeline.E_CENTRE + 50)[0] == 0
                        && ey.eyeLook(SeraphTimeline.E_CENTRE + 50)[1] == 0);
        boolean allGone = true;
        for (int n : new int[]{1, 6, 14, 20}) {
            for (int i = 0; i < n; i++) {
                if (ey.eyePull(SeraphTimeline.E_PULL, i, n) > 0.01f && i > 0) allGone = false;
                if (ey.eyePull(SeraphTimeline.E_PULLED, i, n) < 0.999f) allGone = false;
            }
        }
        check("everything the eye takes is still before the pull and gone by its end - nothing left lying about", allGone);

        // The Wings.
        SeraphTimeline wg = new SeraphTimeline(Drop.BYZANTIUM_DYE, 1);
        long[] wingBeats = {SeraphTimeline.REVEAL, SeraphTimeline.W_DEEPEN, SeraphTimeline.W_FREEZE, SeraphTimeline.W_RISE, SeraphTimeline.W_RISEN,
                SeraphTimeline.W_PAIR[0], SeraphTimeline.W_PAIR[1], SeraphTimeline.W_PAIR[2], SeraphTimeline.W_HALO, SeraphTimeline.W_FLARE,
                SeraphTimeline.W_HUSH, SeraphTimeline.W_BURST, SeraphTimeline.W_GATHER, SeraphTimeline.W_ORB, SeraphTimeline.W_BEATS[0],
                SeraphTimeline.W_BEATS[1], SeraphTimeline.W_BEATS[2], SeraphTimeline.W_FORM, SeraphTimeline.W_DROP, wg.arrive()};
        check("the wings: deepen, freeze, he rises, three pairs open, the halo, the flare, the hush, the burst, the paint drawn in, "
                + "the orb and its three beats, the dye bursting out of it and coming down", increasing(wingBeats));
        check("the dye is not there until it bursts out of the orb, then whole",
                wg.dyeForm(SeraphTimeline.W_FORM - 1) == 0f && wg.dyeForm(SeraphTimeline.W_FORM + 400) > 0.99f
                        && wg.orb(SeraphTimeline.W_FORM + 200) == 0f && wg.orb(SeraphTimeline.W_ORB + 500) > 0.9f);
        check("each pair is open before the next starts",
                wg.wing(SeraphTimeline.W_PAIR[1], 0) > 0.95f && wg.wing(SeraphTimeline.W_PAIR[2], 1) > 0.95f && wg.wing(SeraphTimeline.W_HALO, 2) > 0.95f);
        check("the world greys when time stops and is painted by the time the dye is shown",
                wg.grey(SeraphTimeline.W_FREEZE - 1) < 0.01f && wg.grey(SeraphTimeline.W_RISE) > 0.5f && wg.paint(wg.arrive()) > 0.7f
                        && wg.paint(SeraphTimeline.W_BURST - 1) == 0f);
        check("the beam is out of his way while he rises, and back for the dye",
                wg.beam(SeraphTimeline.W_PAIR[0]) < 0.01f && wg.beam(wg.arrive()) > 0.99f);
        check("he is gone once he bursts", wg.seraphShown(SeraphTimeline.W_BURST - 1) && !wg.seraphShown(SeraphTimeline.W_BURST));
        check("the dye holds longest of any ending", wg.total() - wg.arrive() >= ey.total() - ey.arrive()
                && wg.total() - wg.arrive() >= jp.total() - jp.arrive());
        check("the core and the dye have their own endings", Drop.JUDGEMENT_CORE.ending == Ending.EYE && Drop.BYZANTIUM_DYE.ending == Ending.WINGS);
        check("the upgrade and the idol get the jackpot", Drop.ARTIFACT_UPGRADE.ending == Ending.JACKPOT && Drop.END_STONE_IDOL.ending == Ending.JACKPOT);
        for (SeraphTimeline st : new SeraphTimeline[]{ey, wg, jp}) {
            boolean phys = true;
            for (long t = 0; t < st.total(); t += 7) if (st.phys(t + 7) < st.phys(t)) phys = false;
            check(st.drop() + ": the stopped clock never runs backwards", phys);
        }
        for (Drop d : Drop.values()) {
            List<SeraphSound.Cue> cues = SeraphSound.schedule(new SeraphTimeline(d, 5));
            boolean cutAtReveal = false, inOrder = true;
            for (int i = 0; i < cues.size(); i++) {
                if (cues.get(i).at == SeraphTimeline.REVEAL && cues.get(i).cut) cutAtReveal = true;
                if (i > 0 && cues.get(i).at < cues.get(i - 1).at) inOrder = false;
            }
            check(d + ": the reveal cuts the build-up dead", cutAtReveal);
            check(d + ": its cues are in order", inOrder);
        }
        for (Drop d : new Drop[]{Drop.BUST, Drop.ETHERWARP_MERGER, Drop.END_STONE_IDOL, Drop.JUDGEMENT_CORE, Drop.BYZANTIUM_DYE}) {
            SeraphTimeline tl = new SeraphTimeline(d, 9);
            float[] pcm = SeraphSoundtrack.render(SeraphSound.schedule(tl), tl.total() / 1000f + 1.5f);
            float peak = 0f;
            for (float v : pcm) peak = Math.max(peak, Math.abs(v));
            check(d + ": its soundtrack does not clip (peak " + peak + ")", peak <= 1.0f);
        }
        System.out.println(passed + " passed, " + failed + " failed");
        if (failed > 0) System.exit(1);
    }

    static boolean noLaterCut() {
        for (Drop d : Drop.values()) {
            for (SeraphSound.Cue c : SeraphSound.schedule(new SeraphTimeline(d, 5))) if (c.cut && c.at != SeraphTimeline.REVEAL) return false;
        }
        return true;
    }

    static boolean increasing(long[] t) {
        for (int i = 1; i < t.length; i++) if (t[i] <= t[i - 1]) return false;
        return true;
    }
}
