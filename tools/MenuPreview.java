import com.butcher.config.ButcherStats;
import com.butcher.config.PatternConfig;
import com.butcher.gui.menu.Draw;
import com.butcher.gui.menu.MenuView;

import javax.imageio.ImageIO;
import java.awt.Color;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.Shape;
import java.awt.geom.AffineTransform;
import java.awt.image.BufferedImage;
import java.io.File;
import java.io.InputStream;
import java.lang.reflect.Field;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;

/**
 * The "/butcher" menu, drawn offline: the very {@link MenuView} the game shows, through a Java2D {@link Draw} - what
 * {@code Draw}'s own note says a preview tool can do. Each tab, and each card of the Animations tab opened on its
 * own, scrolled a screen at a time so nothing below the fold goes unseen.
 *
 * <pre>
 *   java -Dmcfont=&lt;dir&gt; -cp out;minecraft.jar;... MenuPreview &lt;outdir&gt; [width height [scale [only]]]
 * </pre>
 * {@code width} x {@code height} is the GUI's size (640 x 360 is a 1080p screen at GUI scale 3), {@code scale} how
 * many image pixels a GUI pixel is, {@code only} a word a shot's name must contain. The font is the game's (-Dmcfont,
 * as ChopPreview, whose McFont this uses: compile the two together); a vanilla item's icon is its texture out of the client jar on the class path - flat, where the
 * game draws a block as a block - and a SkyBlock head is a plain tile: the layout is what this is for.
 *
 * Also the menu's two checks, with every card of every tab open (exits 1 if either fails):
 * <ul>
 *   <li>every vanilla icon the menu asks for is one {@code GuiDraw} knows - else the game draws paper in its place
 *   (the Wiki Tiki's jungle log did, 2026-11);</li>
 *   <li>at the panel's full width no line is cut short with "...": a card's name or the line under it that no longer
 *   fits says less than it was written to.</li>
 * </ul>
 */
public final class MenuPreview {

    /** {@link Draw} over Java2D, a GUI pixel {@code s} image pixels. */
    static final class J2D implements Draw {
        final Graphics2D g;
        final Deque<AffineTransform> saved = new ArrayDeque<>();
        final Deque<Shape> clips = new ArrayDeque<>();
        final Set<String> icons = new TreeSet<>();
        /** Lines the menu shortened to fit ("..." at their end). */
        final Set<String> cut = new TreeSet<>();
        final Map<String, BufferedImage> cache = new HashMap<>();
        BufferedImage modIcon;

        J2D(Graphics2D g, int s) {
            this.g = g;
            g.scale(s, s);
            g.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_NEAREST_NEIGHBOR);
        }

        @Override
        public void fill(int x0, int y0, int x1, int y1, int argb) {
            if (x1 <= x0 || y1 <= y0 || (argb >>> 24) == 0) return;
            g.setColor(new Color(argb, true));
            g.fillRect(x0, y0, x1 - x0, y1 - y0);
        }

        @Override
        public void text(String s, int x, int y, int argb, boolean bold, boolean shadow) {
            if ((argb >>> 24) == 0) argb |= 0xFF000000;
            if (s.endsWith("...") && s.length() > 3) cut.add(s);
            // The game's shadow: a quarter of the colour, one pixel down and right.
            if (shadow) run(s, x + 1, y + 1, (argb & 0xFF000000) | ((argb & 0xFCFCFC) >> 2), bold, false);
            run(s, x, y, argb, bold, true);
        }

        private void run(String s, int x, int y, int argb, boolean bold, boolean colours) {
            int col = argb;
            boolean b = bold;
            float px = x;
            for (int i = 0; i < s.length(); ) {
                int cp = s.codePointAt(i);
                i += Character.charCount(cp);
                if (cp == '§' && i < s.length()) {
                    char k = Character.toLowerCase(s.charAt(i++));
                    int ci = "0123456789abcdef".indexOf(k);
                    if (ci >= 0) {
                        if (colours) col = (argb & 0xFF000000) | MC[ci];
                        else col = (argb & 0xFF000000) | ((MC[ci] & 0xFCFCFC) >> 2);
                        b = bold;
                    } else if (k == 'l') b = true;
                    else if (k == 'r') {
                        col = argb;
                        b = bold;
                    }
                    continue;
                }
                McFont.Glyph gl = McFont.glyph(cp);
                if (gl != null) {
                    g.setColor(new Color(col, true));
                    for (int pass = 0; pass < (b ? 2 : 1); pass++) {
                        for (int yy = 0; yy < gl.rows.length; yy++) {
                            long row = gl.rows[yy];
                            for (int xx = 0; row != 0 && xx < 32; xx++) {
                                if ((row >> xx & 1) == 0) continue;
                                g.fill(new java.awt.geom.Rectangle2D.Float(px + pass + xx * gl.px, y + (yy - gl.lift) * gl.px, gl.px, gl.px));
                            }
                        }
                    }
                }
                px += McFont.advance(cp, b);
            }
        }

        @Override
        public int width(String s, boolean bold) {
            float w = 0f;
            boolean b = bold;
            for (int i = 0; i < s.length(); ) {
                int cp = s.codePointAt(i);
                i += Character.charCount(cp);
                if (cp == '§' && i < s.length()) {
                    char k = Character.toLowerCase(s.charAt(i++));
                    if (k == 'l') b = true;
                    else if ("0123456789abcdefr".indexOf(k) >= 0) b = bold;
                    continue;
                }
                w += McFont.advance(cp, b);
            }
            return Math.round(w);
        }

        @Override
        public void item(String id, int x, int y) {
            icons.add(id);
            String vanilla = id.startsWith("model:") ? (id.indexOf('|') < 0 ? "paper" : id.substring(id.indexOf('|') + 1)) : id;
            if (vanilla.startsWith("head:")) {
                // A SkyBlock head: a tile in a colour of its own, so two of them never look the same.
                int h = vanilla.hashCode();
                fill(x + 2, y + 2, x + 14, y + 14, 0xFF000000 | (h & 0x7F7F7F) + 0x505050);
                fill(x + 4, y + 6, x + 6, y + 8, 0xFF101010);
                fill(x + 10, y + 6, x + 12, y + 8, 0xFF101010);
                return;
            }
            // What GuiDraw has no case for, the game draws as paper: so does this.
            if (KNOWN != null && !KNOWN.contains("case \"" + vanilla + "\" ->")) vanilla = "paper";
            BufferedImage img = cache.computeIfAbsent(vanilla, MenuPreview::itemTexture);
            if (img == null) {
                fill(x + 2, y + 2, x + 14, y + 14, 0xFFFF00FF);
                return;
            }
            g.drawImage(img, x, y, x + 16, y + 16, 0, 0, img.getWidth(), Math.min(img.getHeight(), img.getWidth()), null);
        }

        @Override
        public void modIcon(int x, int y, int size) {
            if (modIcon == null) {
                try (InputStream in = MenuView.class.getResourceAsStream("/assets/butcher/icon.png")) {
                    modIcon = in == null ? new BufferedImage(1, 1, BufferedImage.TYPE_INT_ARGB) : ImageIO.read(in);
                } catch (Exception e) {
                    modIcon = new BufferedImage(1, 1, BufferedImage.TYPE_INT_ARGB);
                }
            }
            g.drawImage(modIcon, x, y, x + size, y + size, 0, 0, modIcon.getWidth(), modIcon.getHeight(), null);
        }

        @Override
        public void clip(int x0, int y0, int x1, int y1) {
            clips.push(g.getClip() == null ? new java.awt.Rectangle(-1 << 20, -1 << 20, 1 << 21, 1 << 21) : g.getClip());
            g.clipRect(x0, y0, x1 - x0, y1 - y0);
        }

        @Override public void endClip() { if (!clips.isEmpty()) g.setClip(clips.pop()); }
        @Override public void push() { saved.push(g.getTransform()); }
        @Override public void translate(float x, float y) { g.translate(x, y); }
        @Override public void scale(float s) { g.scale(s, s); }
        @Override public void scale(float sx, float sy) { g.scale(sx, sy); }
        @Override public void rotate(float radians) { g.rotate(radians); }
        @Override public void pop() { if (!saved.isEmpty()) g.setTransform(saved.pop()); }

        static final int[] MC = {0x000000, 0x0000AA, 0x00AA00, 0x00AAAA, 0xAA0000, 0xAA00AA, 0xFFAA00, 0xAAAAAA, 0x555555, 0x5555FF,
                0x55FF55, 0x55FFFF, 0xFF5555, 0xFF55FF, 0xFFFF55, 0xFFFFFF};
    }

    /** A vanilla item's flat texture out of the client jar: the item's, or the block's face. */
    static BufferedImage itemTexture(String id) {
        // Drawn by the game as models, with no flat picture of their own: a face of theirs.
        if (id.equals("zombie_head")) return crop("entity/zombie/zombie", 8, 8, 8, 8);
        if (id.equals("chest")) return crop("entity/chest/normal", 14, 14, 14, 14);
        if (id.equals("ender_chest")) return crop("entity/chest/ender", 14, 14, 14, 14);
        String[] tries = {"item/" + id, "block/" + id, "block/" + id + "_front", "block/" + id + "_side", "block/" + id + "_top",
                "item/" + id + "_00", "block/" + id.replace("_block", "")};
        for (String t : tries) {
            try (InputStream in = MenuPreview.class.getResourceAsStream("/assets/minecraft/textures/" + t + ".png")) {
                if (in != null) return ImageIO.read(in);
            } catch (Exception ignored) {
            }
        }
        return null;
    }

    /** A source's numbers for the Stats tab: its runs, how many since a drop, and the drops. */
    static void seed(ButcherStats st, String key, int kills, int dry, String... drops) {
        ButcherStats.Source s = st.source(key);
        s.kills = kills;
        s.dry = dry;
        s.worstDry = Math.max(dry, kills / 2);
        for (String d : drops) s.drops.merge(d, 1, Integer::sum);
    }

    static BufferedImage crop(String texture, int x, int y, int w, int h) {
        try (InputStream in = MenuPreview.class.getResourceAsStream("/assets/minecraft/textures/" + texture + ".png")) {
            return in == null ? null : ImageIO.read(in).getSubimage(x, y, w, h);
        } catch (Exception e) {
            return null;
        }
    }

    static void set(Class<?> c, Object on, String field, Object value) throws Exception {
        Field f = c.getDeclaredField(field);
        f.setAccessible(true);
        f.set(on, value);
    }

    static Object get(Class<?> c, Object on, String field) throws Exception {
        Field f = c.getDeclaredField(field);
        f.setAccessible(true);
        return f.get(on);
    }

    static final Set<String> ICONS = new TreeSet<>(), CUT = new TreeSet<>();
    /** GuiDraw's source (its cases are the icons the game can draw), or null if it was not found. */
    static String KNOWN;
    static int W = 640, H = 360, S = 2;

    static BufferedImage frame(MenuView view, int mx, int my) {
        BufferedImage img = new BufferedImage(W * S, H * S, BufferedImage.TYPE_INT_RGB);
        Graphics2D g = img.createGraphics();
        // What the menu lies over: the game, here a dull evening.
        g.setPaint(new java.awt.GradientPaint(0, 0, new Color(0x4A6078), 0, H * S, new Color(0x2C3A2A)));
        g.fillRect(0, 0, W * S, H * S);
        J2D d = new J2D(g, S);
        view.render(d, W, H, mx, my);
        ICONS.addAll(d.icons);
        CUT.addAll(d.cut);
        g.dispose();
        return img;
    }

    /** One menu, with these cards open, a screen at a time to the bottom: name-1.png, name-2.png ... */
    @SuppressWarnings("unchecked")
    static void shoot(File out, String name, MenuView.Host host, int tab, String... open) throws Exception {
        set(MenuView.class, null, "tab", tab);
        set(MenuView.class, null, "ledgerMode", false);
        Set<String> groups = (Set<String>) get(MenuView.class, null, "openGroups");
        groups.clear();
        groups.addAll(List.of(open));
        MenuView view = new MenuView(host);
        frame(view, -100, -100);
        Thread.sleep(260);                       // its opening fade
        frame(view, -100, -100);
        // A screen at a time to the bottom, each a little short of the list's height so a row is never lost between two.
        int most = Math.max(0, content(view) - listHeight(view)), step = Math.max(40, listHeight(view) - 36);
        for (int page = 1, y = 0; page <= 20; page++, y += step) {
            scrollTo(view, Math.min(y, most));
            ImageIO.write(frame(view, -100, -100), "png", new File(out, name + (page == 1 ? "" : "-" + page) + ".png"));
            if (y >= most) break;
        }
    }

    static int content(MenuView view) throws Exception {
        return (int) get(MenuView.class, view, "contentHeight");
    }

    static int listHeight(MenuView view) throws Exception {
        java.lang.reflect.Method m = MenuView.class.getDeclaredMethod("viewH");
        m.setAccessible(true);
        return (int) m.invoke(view);
    }

    /** Puts the list at {@code y}, without the wheel's easing. */
    static void scrollTo(MenuView view, float y) throws Exception {
        set(MenuView.class, view, "scrollTarget", y);
        set(MenuView.class, view, "scroll", y);
    }

    public static void main(String[] a) throws Exception {
        File out = new File(a.length > 0 ? a[0] : "menu-preview");
        out.mkdirs();
        if (a.length > 2) {
            W = Integer.parseInt(a[1]);
            H = Integer.parseInt(a[2]);
        }
        if (a.length > 3) S = Integer.parseInt(a[3]);
        String only = a.length > 4 ? a[4] : "";

        String src = System.getProperty("guidraw", "src/main/java/com/butcher/gui/GuiDraw.java");
        File guiDraw = new File(src);
        if (guiDraw.isFile()) KNOWN = Files.readString(guiDraw.toPath());

        // The settings and the stats live in the game's config folder: an empty one of our own.
        Path game = Files.createTempDirectory("butcher-menu-preview");
        Object loader = net.fabricmc.loader.api.FabricLoader.getInstance();
        set(loader.getClass(), loader, "gameDir", game);
        set(loader.getClass(), loader, "configDir", game.resolve("config"));
        Files.createDirectories(game.resolve("config"));

        PatternConfig cfg = new PatternConfig();
        // A little of everything in the stats, so its tab is not a page of "nothing yet".
        ButcherStats st = ButcherStats.get();
        // (Straight into the sources: the stats' own doors refuse a flood of runs in one second, as they should.)
        seed(st, "tiki", 61, 9, "Tiki Mask", "Bobbin' Scriptures", "Bobbin' Scriptures", "Troubled Bubble");
        seed(st, "sven", 148, 12, "Overflux Capacitor", "Red Claw Egg", "Red Claw Egg", "Grizzly Salmon");
        seed(st, "revenant", 37, 37);
        seed(st, "dungeon", 3, 0, "Necron's Handle", "Implosion", "Implosion");
        seed(st, "fishing_pops", 0, 0, "Lucky Clover Core");

        MenuView.Host host = new MenuView.Host() {
            @Override public PatternConfig config() { return cfg; }
            @Override public void playTest(String group, String name) { }
            @Override public void resetSettings() { }
            @Override public String dianaName(String verdict) {
                try {
                    return com.butcher.render.DianaItems.name(com.butcher.anim.ChopTimeline.Verdict.valueOf(verdict));
                } catch (Throwable t) {
                    return "";
                }
            }
            @Override public String version() { return "preview"; }
        };

        String[][] shots = {
                {"anim-closed", "0"}, {"anim-tiki", "0", "tiki"}, {"anim-necron", "0", "dungeon"},
                {"anim-slayers", "0", "slayers"}, {"anim-sven", "0", "slayers", "sven"},
                {"anim-popups", "0", "popups"}, {"anim-fishing-drops", "0", "popups", "fishing_pops"},
                {"sound", "1"}, {"general", "2"}, {"stats", "3"},
                {"stats-tiki", "3", "stats-tiki"}, {"stats-necron", "3", "stats-dungeon"}, {"stats-fishing-drops", "3", "stats-fishing_pops"},
        };
        for (String[] s : shots) {
            if (!s[0].contains(only)) continue;
            String[] open = new String[s.length - 2];
            System.arraycopy(s, 2, open, 0, open.length);
            shoot(out, s[0], host, Integer.parseInt(s[1]), open);
        }

        // Every card of every tab open at once, never saved: only so every icon the menu can ask for has been asked for.
        Set<String> all = new TreeSet<>();
        for (String k : List.of("scatha", "vanguard", "nucleus", "diana", "lava", "tiki", "dungeon", "slayers", "revenant", "tarantula", "sven",
                "blaze", "seraph", "garden", "popups", "fishing", "fin", "ghost", "wisp", "automaton", "eye", "fishing_pops", "shark")) {
            all.add(k);
            all.add("stats-" + k);
        }
        CUT.clear();
        for (int tab = 0; tab <= 3; tab++) {
            set(MenuView.class, null, "tab", tab);
            @SuppressWarnings("unchecked") Set<String> groups = (Set<String>) get(MenuView.class, null, "openGroups");
            groups.clear();
            groups.addAll(all);
            MenuView view = new MenuView(host);
            frame(view, -100, -100);
            int most = Math.max(0, content(view) - listHeight(view));
            for (int y = 0; ; y += 120) {
                scrollTo(view, Math.min(y, most));
                frame(view, -100, -100);
                if (y >= most) break;
            }
        }

        // The icon check: a vanilla icon GuiDraw has no case for is drawn as paper in the game.
        List<String> missing = new ArrayList<>();
        if (KNOWN != null) {
            String code = KNOWN;
            for (String id : ICONS) {
                String vanilla = id.startsWith("model:") ? (id.indexOf('|') < 0 ? "paper" : id.substring(id.indexOf('|') + 1)) : id;
                if (vanilla.startsWith("head:") || vanilla.equals("paper")) continue;
                if (!code.contains("case \"" + vanilla + "\" ->")) missing.add(vanilla);
            }
        } else {
            System.out.println("(GuiDraw.java not found at " + src + " - the icon check was skipped; -Dguidraw=<path>)");
        }
        System.out.println(ICONS.size() + " icons asked for; in " + out);
        for (String m : missing) System.out.println("FAIL the menu asks for the icon \"" + m + "\" and GuiDraw has no case for it: the game draws paper");
        // Narrower than the panel's full width, lines are cut short by design.
        boolean full = W >= 456;
        if (full) for (String c : CUT) System.out.println("FAIL cut short in the menu: \"" + c + "\"");
        if (!missing.isEmpty() || (full && !CUT.isEmpty())) System.exit(1);
    }
}
