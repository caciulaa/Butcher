import com.butcher.anim.ChopTimeline;
import com.butcher.render.ChopScene;
import com.butcher.render.DropPopupScene;
import com.butcher.render.DropPopupScene.Pop;

import java.util.ArrayList;
import java.util.List;
import java.util.Random;

/**
 * Offline checks for the Automaton's pop-up when several parts come close together (the user, 2026-11-24: "next to each
 * other so none are missed"). DropPopupScene is pure.
 *
 *   javac -d out -sourcepath src/main/java tools/DropPopupTest.java      (joml, gson and slf4j on the classpath)
 *   java -cp out DropPopupTest
 */
public class DropPopupTest {
    static int pass = 0, fail = 0;

    static void check(String what, boolean ok, String detail) {
        if (ok) pass++;
        else {
            fail++;
            if (fail < 25) System.out.println("FAIL " + what + (detail.isEmpty() ? "" : " - " + detail));
        }
    }

    static final String[] NAMES = {"Synthetic Heart", "Control Switch", "Superlite Motor", "Robotron Reflector", "FTX 3070", "Electron Transmitter"};
    static final String BOLD = "§l";

    /** The default font's advances, near enough: bold is a pixel more a letter. */
    static float width(String s) {
        boolean bold = s.startsWith(BOLD);
        float w = 0;
        for (char ch : (bold ? s.substring(2) : s).toCharArray()) {
            int a = ".,i·".indexOf(ch) >= 0 ? 2 : ch == 'l' ? 3 : "tI ".indexOf(ch) >= 0 ? 4 : "fk()".indexOf(ch) >= 0 ? 5 : 6;
            w += a + (bold ? 1 : 0);
        }
        return w;
    }

    record Word(String text, float x, float y, int alpha) {
    }

    record Item(int which, float x, float y, float alpha) {
    }

    static List<Word> words = new ArrayList<>();
    static List<Item> items = new ArrayList<>();

    static final DropPopupScene.Words WORDS = new DropPopupScene.Words() {
        @Override
        public void line(String text, float cx, float cy, int argb) {
            words.add(new Word(text, cx, cy, argb >>> 24));
        }

        @Override
        public float width(String text) {
            // In game the bold names measured as if plain (the user's screenshot, 2026-12-02): the layout must still
            // keep them apart, so it is also played measuring them that way. What they draw is always width().
            return measureBold || !text.startsWith(BOLD) ? DropPopupTest.width(text) : DropPopupTest.width(text.substring(2));
        }
    };

    static boolean measureBold = true;

    static void frame(Pop p, long t, int w, int h) {
        words = new ArrayList<>();
        items = new ArrayList<>();
        DropPopupScene.draw(new Nothing(), (which, x, y, size, alpha, yaw) -> items.add(new Item(which, x, y, alpha)), WORDS, p, t, w, h);
    }

    static Pop first(String name) {
        Pop p = new Pop();
        p.name = name;
        p.line = "1% · Automaton · your 12th";
        p.brief = "1% · your 12th";
        p.intensity = 0.5f;
        p.seed = 77;
        return p;
    }

    /** Plays a pop-up whose further parts come at {@code joins}, as DropPopup does, checking every frame. */
    static void play(String what, String[] names, long[] joins, int w, int h) {
        Pop p = first(names[0]);
        int next = 0;
        List<Integer> on = new ArrayList<>(List.of(0));
        long[] seen = new long[names.length];
        float[] lastX = new float[names.length];
        java.util.Arrays.fill(lastX, Float.NaN);
        long step = 8;
        for (long t = 0; t < DropPopupScene.end(p); t += step) {
            while (next < joins.length && t >= joins[next]) {
                if (t < DropPopupScene.fadeAt(p) && DropPopupScene.fits(p, names[next + 1], p.brief, WORDS, w)) {
                    DropPopupScene.join(p, names[next + 1], 0x5555FF, p.brief, t);
                    on.add(next + 1);
                }
                next++;
            }
            frame(p, t, w, h);
            for (Item i : items) {
                // Thrown out of the gears a part travels fast; after that it only ever slides.
                if (t > DropPopupScene.landedAt(p, i.which) && !Float.isNaN(lastX[i.which])) {
                    check(what + " part " + i.which + " never jumps", Math.abs(i.x - lastX[i.which]) < 14f, "at " + t + ": " + lastX[i.which] + " -> " + i.x);
                }
                lastX[i.which] = i.x;
            }
            for (int a = 0; a < words.size(); a++) {
                Word one = words.get(a);
                // Every part whose name is up and clear is being read.
                for (int n = 0; n < on.size(); n++) if (one.text.equals(BOLD + names[on.get(n)]) && one.alpha > 230) seen[on.get(n)] += step;
                check(what + " on the screen", one.x - width(one.text) / 2f >= 0 && one.x + width(one.text) / 2f <= w, one.text + " at " + one.x);
                for (int b = a + 1; b < words.size(); b++) {
                    Word two = words.get(b);
                    if (Math.abs(one.y - two.y) > 4 || one.alpha < 60 || two.alpha < 60) continue;
                    float gap = Math.abs(one.x - two.x) - (width(one.text) + width(two.text)) / 2f;
                    check(what + " words clear", gap >= 0, "at " + t + ": " + one.text + " / " + two.text + " " + gap);
                }
            }
        }
        for (int n : on) check(what + ": " + names[n] + " readable a second or more", seen[n] >= 1000, seen[n] + " ms");
    }

    public static void main(String[] args) {
        // One alone is what it always was.
        Pop alone = first("FTX 3070");
        check("one part lasts as before", DropPopupScene.end(alone) == DropPopupScene.BOT_END, "" + DropPopupScene.end(alone));
        frame(alone, 2000, 480, 270);
        check("one part, its whole line", words.size() == 2 && words.get(1).text.equals(alone.line) && items.size() == 1, words.toString());

        // The gaps the user's own logs have (0 to 4 s), at every GUI width they could play at - with the font measuring
        // bold names as it should, and as the game did.
        for (int[] size : new int[][]{{960, 540}, {640, 360}, {480, 270}, {427, 240}, {-960, 540}, {-427, 240}}) {
            measureBold = size[0] > 0;
            size = new int[]{Math.abs(size[0]), size[1]};
            String at = size[0] + " wide" + (measureBold ? "" : " (bold measured plain)") + ", ";
            play(at + "two at once", new String[]{"Robotron Reflector", "Electron Transmitter"}, new long[]{0}, size[0], size[1]);
            play(at + "before the burst", new String[]{"FTX 3070", "Synthetic Heart"}, new long[]{1000}, size[0], size[1]);
            play(at + "after the burst", new String[]{"Superlite Motor", "FTX 3070"}, new long[]{2000}, size[0], size[1]);
            play(at + "late", new String[]{"Electron Transmitter", "Robotron Reflector"}, new long[]{2740}, size[0], size[1]);
            play(at + "three", new String[]{"Electron Transmitter", "Robotron Reflector", "Synthetic Heart"}, new long[]{400, 2200}, size[0], size[1]);
            Random rng = new Random(5);
            for (int k = 0; k < 40; k++) {
                int n = 2 + rng.nextInt(5);
                List<String> pick = new ArrayList<>(List.of(NAMES));
                java.util.Collections.shuffle(pick, rng);
                long[] joins = new long[n - 1];
                long t = 0;
                for (int j = 0; j < joins.length; j++) joins[j] = t += rng.nextInt(1800);
                play(at + "random " + k, pick.subList(0, n).toArray(new String[0]), joins, size[0], size[1]);
            }
        }

        measureBold = true;
        // Two always fit, on the narrowest screen the game has.
        Pop wide = first("Electron Transmitter");
        check("two fit at 320", DropPopupScene.fits(wide, "Robotron Reflector", wide.brief, WORDS, 320), "");
        // A full row says so, rather than running off the screen.
        for (int i = 0; i < 5; i++) {
            if (DropPopupScene.fits(wide, NAMES[i], wide.brief, WORDS, 427)) DropPopupScene.join(wide, NAMES[i], 0x5555FF, wide.brief, 0);
        }
        check("a 427 px row fills up", DropPopupScene.count(wide) >= 3 && DropPopupScene.count(wide) < 6, "" + DropPopupScene.count(wide));

        System.out.println(pass + " passed, " + fail + " failed");
        if (fail > 0) System.exit(1);
    }

    /** A canvas that draws nothing. */
    static final class Nothing implements ChopScene.Canvas {
        @Override public void quad(String tex, float ox, float oy, float ux, float uy, float vx, float vy, int u0, int v0, int uw, int vh, int argb) { }
        @Override public void sprite(String tex, float cx, float cy, float w, float h, float rot, int argb) { }
        @Override public void line(float x0, float y0, float x1, float y1, float width, int argb) { }
        @Override public void fill(float x, float y, float w, float h, int argb) { }
        @Override public void item(float cx, float cy, float size, float alpha, float yaw) { }
        @Override public void name(float cx, float cy, float scale, int argb, int letters) { }
        @Override public void text(String text, float cx, float cy, float scale, int argb) { }
        @Override public String creatureSkin(ChopTimeline.Creature creature) { return null; }
        @Override public String dropSkin() { return null; }
    }
}
