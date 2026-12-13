package com.butcher.gui;

import com.butcher.ButcherClient;
import com.butcher.anim.EruptionTimeline;
import com.butcher.anim.EruptionTimeline.Creature;
import com.butcher.anim.EruptionTimeline.Drop;
import com.butcher.audio.ButcherAudio;
import com.butcher.audio.EruptionSound;
import com.butcher.render.ChopScene;
import com.butcher.render.EruptionScene;
import com.butcher.render.HeadSkins;
import com.butcher.render.LavaRigs;
import com.butcher.render.PixelLayer;
import com.butcher.render.RasterImage;
import com.butcher.render.TextureBank;
import com.butcher.render.art.LavaArt;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.renderer.RenderPipelines;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import org.joml.Matrix3x2f;
import org.joml.Matrix3x2fStack;

import java.awt.image.BufferedImage;

/**
 * "Eruption" - lava fishing's animation, in the HUD like the other cutscenes. Thin, as HellionScreen is:
 * {@link EruptionScene} draws every frame (the same code as the offline preview); this supplies the GUI
 * primitives, the game's textures, the clock, the sounds and the price.
 *
 * Every model is rasterised on the CPU ({@link EruptionScene#RASTER}), so its textures are pixels, read through
 * the resource manager (a resource pack's are used) or, for the SkyBlock heads, fetched from their skins
 * ({@link HeadSkins#pixels}). The sounds follow the clock and never the drop before {@link EruptionTimeline#REVEAL}.
 */
public class EruptionScreen extends Screen implements ChopScene.Canvas, Cutscene {

    private EruptionTimeline tl;
    private Drop drop;
    private final Creature creature;
    private final long seed;
    /** Opened on a kill with the drop not known yet: the drop line fills it in ({@link #resolve}). */
    private boolean pending;
    private final boolean test;
    /** Short busts apply: every real run, and a test from the menu's "Try it" (not /butcher test). */
    private final boolean followsBusts = com.butcher.ButcherClient.tryingIt;
    /** Not final: the skip key moves it back, so the clock jumps to the showcase. */
    /** The scene's clock, at the player's speed for this animation (the menu's Speed). */
    private final com.butcher.anim.SceneClock clock = new com.butcher.anim.SceneClock(
            com.butcher.ButcherClient.config == null ? 100 : com.butcher.ButcherClient.config.lavaSpeed);
    private boolean active = true;

    private GuiGraphicsExtractor g;
    private final Matrix3x2f matrix = new Matrix3x2f();
    /**
     * Two sets of the textures the scene is uploaded into: a double draws two scenes in one frame, and the GUI draws
     * a frame's blits after all of it is built - two scenes uploading into one texture would both show the last.
     */
    private static final PixelLayer[] BACKS = {new PixelLayer("eruption_back"), new PixelLayer("eruption_back_2")};
    private static final PixelLayer[] FRONTS = {new PixelLayer("eruption_front"), new PixelLayer("eruption_front_2")};
    private static final RasterImage[] IMAGES = {new RasterImage("eruption_models"), new RasterImage("eruption_models_2")};
    private static final RasterImage[] FLOORS = {new RasterImage("eruption_floor"), new RasterImage("eruption_floor_2")};
    /** Which set this one draws into: 0, or 1 while its partner has 0. */
    private int slot;

    // ---- a double: two of ours dead at once, two Eruptions side by side (SkyMaxx's double hook, the user 2026-11-13)
    /** The second of a pair, drawn by this one into its half; null while alone. */
    private EruptionScreen second;
    /** On the second: the one drawing it. Null once it is alone (or the one drawing itself). */
    private EruptionScreen first;
    /** 0 the whole screen, 1 its half; eased in and out as a partner comes and goes. */
    private float split;
    /** Which half it stands in while it has a partner: 0 the left, 1 the right. */
    private int side;
    private long lastFrame = -1;
    /** How long the slide over takes, and how much smaller each scene is in its half. */
    private static final float SPLIT_MS = 550f, PAIR_ZOOM = 0.74f;
    /** Two soundtracks at once is twice the noise: both come down this much while paired. */
    private static final float DUO_TRIM = 0.72f;
    /** The creature's and the drop's pixels, kept here: the pair shares one raster, so each sets its own every frame. */
    private int[] creaturePx, dropPx;
    private int creatureW, creatureH, dropW, dropH;

    private boolean texturesSet, creatureSet;
    /** Whether Hypixel's pack has the bust's guaranteed drop (asked once). */
    private Boolean sureIcon;
    private String dropPixelsFor;

    private java.util.List<EruptionSound.Cue> cues;
    private int cueAt;
    private long lastT = -1;
    private boolean priced, landed;
    /** The showcase screenshot has been asked for (config autoScreenshot). */
    private boolean shot;
    private int coinTicks;

    /** {@code drop} null: a real kill whose drop is still to come - it plays as a bust until resolved. */
    public EruptionScreen(Creature creature, Drop drop, boolean test) {
        super(Component.literal("Butcher"));
        this.creature = creature;
        this.pending = drop == null;
        this.drop = drop == null ? Drop.BUST : drop;
        this.test = test;
        this.seed = System.nanoTime() ^ clock.openedAt();
        this.tl = new EruptionTimeline(creature, this.drop, seed);
        this.cues = EruptionSound.schedule(tl);
        requestPrice();
        // Start the skins coming now: the creature's for the sinking, every head drop's for the reveal.
        skinName(creature);
        for (Drop d : Drop.values()) if (d.head && d.from(creature)) HeadSkins.LAVA.pixels(d.art);
        count();
        shortBust();
    }

    /** "your 3rd", once counted; null for tests and busts. */
    private String nth;
    private boolean counted;

    /** Counted once the outcome is known - never for a test. */
    private void count() {
        if (counted || test || pending) return;
        counted = true;
        com.butcher.config.ButcherStats st = com.butcher.config.ButcherStats.get();
        st.onSource(SOURCE, drop.win() ? drop.title : null);
        if (drop.win()) nth = "your " + ChopScreen.ordinal(st.sourceDropCount(SOURCE, drop.title));
        if (drop.win() && creature == Creature.JAWBUS) st.award("lava_jaw_dropping", st.source(SOURCE).kills);
    }

    private static final String SOURCE = "lava";

    public boolean isActive() { return active; }
    public boolean isTest() { return test; }
    public boolean pending() { return pending; }
    /** Whether this run is in the stats already - so a late bust report for its kill is not counted twice. */
    public boolean counted() { return counted; }
    public Creature creature() { return creature; }

    /**
     * The kill's drop, now known: the timeline is rebuilt with the same seed. Nothing drawn or heard before
     * {@link EruptionTimeline#REVEAL} depends on the drop (tools/EruptionTest hashes every frame and sample),
     * so this cannot show - as long as it comes before the reveal.
     */
    public boolean resolve(Drop d) {
        if (!pending) return d == null || d == drop;
        pending = false;
        long t = clock.t();
        if (t >= EruptionTimeline.REVEAL - 250 || d == null || d == drop) {
            // Too late to change what this one shows: it plays as the bust it is. A win that came now still needs
            // a screen of its own - the caller gives it one.
            count();
            shortBust();
            return d == null || d == drop;
        }
        drop = d;
        tl = new EruptionTimeline(creature, drop, seed);
        cues = EruptionSound.schedule(tl);
        cueAt = 0;
        while (cueAt < cues.size() && cues.get(cueAt).at <= lastT) cueAt++;
        requestPrice();
        count();
        shortBust();
        return true;
    }

    private void requestPrice() {
        if (ButcherClient.config != null && !ButcherClient.config.livePrices) return;
        String id = drop.win() ? drop.id : EruptionTimeline.guaranteedId(creature);
        if (id == null) return;
        com.butcher.market.Bazaar.request();
        com.butcher.market.LivePrice.request(id);
    }

    @Override protected void init() { }
    @Override public boolean isPauseScreen() { return false; }
    @Override public void extractBackground(GuiGraphicsExtractor g, int mouseX, int mouseY, float partialTick) { }

    @Override
    public void extractRenderState(GuiGraphicsExtractor g, int mouseX, int mouseY, float partialTick) {
        super.extractRenderState(g, mouseX, mouseY, partialTick);
        if (second != null && !second.active) second = null;
        long now = System.currentTimeMillis();
        float dt = lastFrame < 0 ? 0f : Math.min(100f, now - lastFrame);
        lastFrame = now;
        split = second != null ? Math.min(1f, split + dt / SPLIT_MS) : Math.max(0f, split - dt / SPLIT_MS);
        float e = split * split * (3f - 2f * split);
        int w = width, h = height;
        // Ours: the whole screen alone; while paired, its half (or coming from it). The partner has the rest.
        float x0 = side == 0 ? 0f : w / 2f * e, x1 = side == 0 ? w - w / 2f * e : w;
        if (!drawIn(g, Math.round(x0), Math.round(x1), h, e)) {
            // Ended this frame. A partner still going has the screen now, and is drawn at once - not a frame late.
            EruptionScreen next = handedTo;
            handedTo = null;
            if (next != null) next.extractRenderState(g, mouseX, mouseY, partialTick);
            return;
        }
        if (second != null) {
            second.width = w;
            second.height = h;
            int s0 = side == 0 ? Math.round(x1) : 0, s1 = side == 0 ? w : Math.round(x0);
            // Our dim carries on under the second's half until its own has come up (as one dim, not two over each other).
            float mine = dimNow(), theirs = second.dimNow();
            if (mine > theirs && theirs < 0.999f) {
                float a = 1f - (1f - mine) / (1f - theirs);
                g.fill(s0, 0, s1, h, Math.round(a * 255f) << 24 | 0x0A0606);
            }
            if (s1 - s0 > 2) second.drawIn(g, s0, s1, h, 1f);
            // A dark seam between the two.
            int seam = side == 0 ? Math.round(x1) : Math.round(x0);
            g.fill(seam - 1, 0, seam + 1, h, 0xC0000000);
        }
        // The game itself, live, in a corner (SkyMaxx's gameplay view) - drawn last, over everything, once.
        com.butcher.render.GameplayView.draw(g, pipFade(), 0xFFE2620F);
    }

    /** Set by {@link #close} when this one ended with its partner still going: the one to draw this frame instead. */
    private EruptionScreen handedTo;

    /**
     * Draws this one's scene into the screen's columns {@code x0..x1}, cut to them, the scene laid out for that width
     * and, by {@code pair} (0 alone .. 1 in a half), smaller. False when it ended instead.
     */
    private boolean drawIn(GuiGraphicsExtractor g, int x0, int x1, int h, float pair) {
        long t = clock.t();
        if (t >= tl.total()) {
            summary();
            close();
            return false;
        }
        if (pending && t >= EruptionTimeline.REVEAL - 250) {
            pending = false;
            count();
            shortBust();
        }
        // Heard on its frame (ButcherAudio.LEAD_MS ahead); while the drop is unknown, never as far as the reveal.
        long heard = ButcherAudio.ahead(t, clock.speed());
        sounds(pending ? Math.min(heard, EruptionTimeline.REVEAL - 1) : heard);
        textures();
        EruptionScene.nthNote = nth;
        ChopScene.calm = (ButcherClient.config != null && ButcherClient.config.calmEffects) || com.butcher.Safety.slow();
        ChopScene.shakeK = ButcherClient.config == null ? 1f : ButcherClient.config.lavaShake / 100f;
        EruptionScene.showBanner = ButcherClient.config == null || ButcherClient.config.lavaBanner;
        EruptionScene.rasterScale = Math.max(1, Math.min(2, Minecraft.getInstance().getWindow().getGuiScale()));
        this.g = g;
        int vw = Math.max(1, x1 - x0);
        int unit = EruptionScene.unitFor(h);
        PixelLayer back = BACKS[slot], front = FRONTS[slot];
        back.begin(vw, h, unit);
        front.begin(vw, h, unit);
        EruptionScene.flushBack = () -> back.end(g);
        EruptionScene.flushFront = () -> front.end(g);
        EruptionScene.zoom = 1f - (1f - PAIR_ZOOM) * pair;
        boolean cut = x0 > 0 || x1 < width;
        if (cut) g.enableScissor(x0, 0, x1, h);
        g.pose().pushMatrix();
        g.pose().translate(x0, 0);
        try {
            EruptionScene.draw(this, back, front, tl, t, vw, h);
        } finally {
            g.pose().popMatrix();
            if (cut) g.disableScissor();
            EruptionScene.flushBack = null;
            EruptionScene.flushFront = null;
            EruptionScene.zoom = 1f;
        }
        this.g = null;
        return true;
    }

    // ================================================================== a double

    /** How dark this one's own dim is now, 0..1, as the scene fills it. */
    private float dimNow() {
        return Math.min(1f, tl.dim(clock.t()) * ChopScene.dimScale);
    }

    /** Whether a second kill may stand beside this one: alone, the one drawing, and with time left to share. */
    public boolean acceptsSecond() {
        return active && first == null && (second == null || !second.active) && clock.t() < tl.total() - 1500;
    }

    /** A second of ours died while this plays: it opens beside this one, each in its half (the user, 2026-11-13). */
    public void addSecond(EruptionScreen other) {
        if (split <= 0.001f) side = 0;
        other.first = this;
        other.slot = 1 - slot;
        other.side = 1 - side;
        other.split = 1f;
        second = other;
    }

    /** This one and its partner, if it has one still going. */
    public EruptionScreen partner() {
        return second != null && second.active ? second : null;
    }

    /** Paired with another (either way round): the sound of both comes down, and neither cuts the other off. */
    private boolean paired() {
        return (second != null && second.active) || (first != null && first.active);
    }

    /** The second of a pair, while its first still has the screen: its build-up is not heard - only its ending. */
    private boolean following() {
        return first != null && first.active;
    }

    /** The gameplay window's fade-in as the cutscene opens. */
    private float pipFade() {
        return Math.min(1f, (System.currentTimeMillis() - clock.openedAt()) / 400f);
    }


    // ================================================================== textures

    /** The game's own, read once per cutscene; the heads as their skins arrive. */
    private void textures() {
        // Static block textures adopted by name (free once there; /butcher reload forgets them).
        TextureBank.adopt(EruptionScene.TEX_BLACKSTONE, Identifier.withDefaultNamespace("textures/block/blackstone.png"), 16, 16);
        TextureBank.adopt(EruptionScene.TEX_BASALT_SIDE, Identifier.withDefaultNamespace("textures/block/basalt_side.png"), 16, 16);
        TextureBank.adopt(EruptionScene.TEX_BASALT_TOP, Identifier.withDefaultNamespace("textures/block/basalt_top.png"), 16, 16);
        TextureBank.adopt(EruptionScene.TEX_CUBE, Identifier.withDefaultNamespace("textures/entity/slime/magmacube.png"), 64, 64);
        String sure = EruptionTimeline.guaranteedIcon(creature);
        if (sure != null && !drop.win()) {
            Identifier icon = Identifier.fromNamespaceAndPath("hypixel_skyblock", sure);
            // Only from Hypixel's pack when it is loaded: adopting a missing texture would draw the purple-black square.
            if (sureIcon == null) sureIcon = Minecraft.getInstance().getResourceManager().getResource(icon).isPresent();
            if (sureIcon) TextureBank.adopt(EruptionScene.TEX_SURE + creature.name().toLowerCase(java.util.Locale.ROOT), icon, 16, 16);
        }
        if (!texturesSet) {
            texturesSet = true;
            if (EruptionScene.rigs == null) EruptionScene.rigs = new LavaRigs();
            BufferedImage magma = LavaArt.strip(ButcherClient.readGameTexture("textures/block/magma.png"), 3);
            BufferedImage lava = LavaArt.strip(ButcherClient.readGameTexture("textures/block/lava_still.png"), 20);
            EruptionScene.RASTER.texture(EruptionScene.SLOT_MAGMA, magma);
            EruptionScene.RASTER.texture(EruptionScene.SLOT_CRACKS, LavaArt.crackMask(magma));
            EruptionScene.RASTER.texture(EruptionScene.SLOT_LAVA_GREY, LavaArt.greyLava(lava));
            EruptionScene.lavaPixels = LavaArt.pixels(lava);
            set(EruptionScene.SLOT_CUBE, "textures/entity/slime/magmacube.png");
            set(EruptionScene.SLOT_HORSE, "textures/entity/horse/horse_skeleton.png");
            set(EruptionScene.SLOT_SADDLE, "textures/entity/equipment/skeleton_horse_saddle/saddle.png");
            switch (creature) {
                case JAWBUS -> creature(ButcherClient.readGameTexture("textures/entity/iron_golem/iron_golem.png"));
                case THUNDER -> creature(ButcherClient.readGameTexture("textures/entity/guardian/guardian_elder.png"));
                case PLHLEGBLAST -> creature(ButcherClient.readGameTexture("textures/entity/squid/squid.png"));
                default -> { }
            }
        }
        if (!creatureSet) {
            String skin = skinName(creature);
            if (skin == null) {
                creatureSet = true;
            } else {
                BufferedImage img = HeadSkins.LAVA.pixels(skin);
                if (img != null) {
                    creature(img);
                    creatureSet = true;
                }
            }
        }
        if (creaturePx != null) EruptionScene.RASTER.texture(EruptionScene.SLOT_CREATURE, creaturePx, creatureW, creatureH);
        // The drop's pixels: its head skin when it is here, else its vanilla icon.
        if (!drop.win()) {
            dropPx = null;
        } else if (!drop.art.equals(dropPixelsFor)) {
            BufferedImage img = drop.head ? HeadSkins.LAVA.pixels(drop.art) : ButcherClient.readGameTexture("textures/item/" + drop.art + ".png");
            dropPx = null;
            if (img != null) {
                dropPx = LavaArt.pixels(img);
                dropW = img.getWidth();
                dropH = img.getHeight();
                dropPixelsFor = drop.art;
            }
        }
        EruptionScene.dropPixels = dropPx;
        EruptionScene.dropW = dropW;
        EruptionScene.dropH = dropH;
    }

    private void creature(BufferedImage img) {
        if (img == null) return;
        creatureW = img.getWidth();
        creatureH = img.getHeight();
        creaturePx = img.getRGB(0, 0, creatureW, creatureH, null, 0, creatureW);
    }

    private void set(int slot, String path) {
        BufferedImage img = ButcherClient.readGameTexture(path);
        if (img != null) EruptionScene.RASTER.texture(slot, img);
    }

    /** The NEU bestiary head a creature is drawn with, or null for the vanilla models. */
    private static String skinName(Creature c) {
        String name = switch (c) {
            case RAGNAROK -> "Ragnarok";
            case SCUTTLER -> "Fiery Scuttler";
            default -> null;
        };
        if (name != null) HeadSkins.LAVA.pixels(name);
        return name;
    }

    // ================================================================== sound

    /** How late a sound cue may still play. */
    private static final long STALE_CUE_MS = 1_000;

    private void sounds(long t) {
        boolean paired = paired(), following = following();
        while (cueAt < cues.size() && t >= cues.get(cueAt).at) {
            EruptionSound.Cue cue = cues.get(cueAt++);
            // In a pair a cut would silence the other one too.
            if (cue.cut && !paired) ButcherAudio.silence();
            // Frames stopped for a while (the window minimised, a long hitch): a cue that old would only land on top
            // of every other one due at once.
            if (t - cue.at > STALE_CUE_MS) continue;
            // Two build-ups at once are noise: the second's is not heard while the first has the screen.
            if (following && cue.at < EruptionTimeline.REVEAL) continue;
            ButcherAudio.playEruption(cue.voices, paired ? DUO_TRIM : 1f);
        }
        lastT = t;
        if (!priced && t >= tl.countStart()) {
            priced = true;
            fixPrice();
        }
        // A bust's price is only shown: the coins and their landing are a win's.
        if (!drop.win()) return;
        if (tl.price() > 0 && t >= tl.countStart() && t < tl.countStart() + EruptionTimeline.COUNT_MS) {
            int due = (int) ((t - tl.countStart()) / 70);
            while (coinTicks <= due) ButcherAudio.onThawCoin(coinTicks++);
        }
        if (!landed && tl.price() > 0 && t >= tl.countStart() + EruptionTimeline.COUNT_MS) {
            landed = true;
            ButcherAudio.onThawCoinLand();
        }
        // "Screenshot big drops": once the showcase is up - drop, name and price.
        if (!shot && drop.win() && !pending && t >= Math.max(tl.arrive(), tl.countStart() + EruptionTimeline.COUNT_MS) + 350) {
            shot = true;
            ButcherClient.showcaseShot(drop.title);
        }
    }

    /** The bazaar's instant sell, else the lowest BIN - fixed when the count starts. A bust prices what it always drops. */
    private void fixPrice() {
        String id = drop.win() ? drop.id : EruptionTimeline.guaranteedId(creature);
        if (id == null) return;
        if (ButcherClient.config != null && (!ButcherClient.config.lavaPrice || !ButcherClient.config.livePrices)) return;
        Double sell = com.butcher.market.Bazaar.sell(id);
        if (sell != null && sell > 0) {
            tl.price(Math.round(sell), "bazaar instant sell");
            return;
        }
        Long bin = com.butcher.market.LivePrice.cached(id);
        if (bin != null && bin > 0) tl.price(bin, "lowest BIN on the auction house");
    }

    // ================================================================== the canvas

    @Override
    public void quad(String tex, float ox, float oy, float ux, float uy, float vx, float vy, int u0, int v0, int uw, int vh, int argb) {
        Identifier id = TextureBank.id(tex);
        if (id == null || uw <= 0 || vh <= 0) return;
        matrix.set(ux / uw, uy / uw, vx / vh, vy / vh, ox, oy);
        Matrix3x2fStack pose = g.pose();
        pose.pushMatrix();
        pose.mul(matrix);
        g.blit(RenderPipelines.GUI_TEXTURED, id, 0, 0, u0, v0, uw, vh, TextureBank.width(tex), TextureBank.height(tex), argb);
        pose.popMatrix();
    }

    @Override
    public void image(String key, int[] argb, int iw, int ih, float x, float y, float w, float h) {
        IMAGES[slot].draw(g, argb, iw, ih, x, y, w, h);
    }

    @Override
    public void imageAffine(String key, int[] argb, int iw, int ih, float ox, float oy, float ux, float uy, float vx, float vy) {
        FLOORS[slot].drawAffine(g, argb, iw, ih, ox, oy, ux, uy, vx, vy);
    }

    @Override
    public void sprite(String tex, float cx, float cy, float w, float h, float rot, int argb) {
        if ((argb >>> 24) < 2 || w < 0.5f || h < 0.5f) return;
        Identifier id = TextureBank.id(tex);
        if (id == null) return;
        int tw = TextureBank.width(tex), th = TextureBank.height(tex);
        Matrix3x2fStack pose = g.pose();
        pose.pushMatrix();
        pose.translate(cx, cy);
        if (rot != 0f) pose.rotate((float) Math.toRadians(rot));
        pose.scale(w / tw, h / th);
        pose.translate(-tw / 2f, -th / 2f);
        g.blit(RenderPipelines.GUI_TEXTURED, id, 0, 0, 0, 0, tw, th, tw, th, argb);
        pose.popMatrix();
    }

    @Override
    public void line(float x0, float y0, float x1, float y1, float width, int argb) {
        float dx = x1 - x0, dy = y1 - y0;
        float len = (float) Math.sqrt(dx * dx + dy * dy);
        if (len < 0.05f || (argb >>> 24) < 3) return;
        Matrix3x2fStack pose = g.pose();
        pose.pushMatrix();
        pose.translate(x0, y0);
        pose.rotate((float) Math.atan2(dy, dx));
        pose.translate(-width / 2f, -width / 2f);
        pose.scale(len + width, width);
        g.fill(0, 0, 1, 1, argb);
        pose.popMatrix();
    }

    @Override
    public void fill(float x, float y, float w, float h, int argb) {
        if ((argb >>> 24) < 3) return;
        Matrix3x2fStack pose = g.pose();
        pose.pushMatrix();
        pose.translate(x, y);
        pose.scale(w, h);
        g.fill(0, 0, 1, 1, argb);
        pose.popMatrix();
    }

    @Override public String creatureSkin(com.butcher.anim.ChopTimeline.Creature creature) { return null; }
    @Override public String dropSkin() { return null; }
    /** Unused: the drop is a model in the 3D layer. */
    @Override public void item(float cx, float cy, float size, float alpha, float yaw) { }

    @Override
    public void name(float cx, float cy, float scale, int argb, int letters) {
        String full = drop.title;
        int n = Math.min(letters, full.length());
        if (n <= 0) return;
        plate(cx, cy, scale, font.width(full), argb);
        if (n >= full.length()) {
            outlined(Component.literal(full), cx, cy, scale, argb);
            return;
        }
        Component part = Component.literal(full.substring(0, n));
        float shift = (font.width(part) - font.width(full)) / 2f * scale;
        outlined(part, cx + shift, cy, scale, argb);
    }

    // ================================================================== the creature's nametag

    /** The creature's real nametag, its health set to 1 (ButcherClient, from the lava watcher), or null. */
    private Component nametag;

    /** Takes the creature's nametag as the game showed it, with its health set to 1 - it is about to die. */
    public void nametag(Component real) {
        this.nametag = real == null ? null : atOneHp(real);
    }

    /** "28.9M/35M❤" -> "1/35M❤", every style, icon and colour kept. */
    public static Component atOneHp(Component real) {
        String plain = real.getString();
        java.util.regex.Matcher m = java.util.regex.Pattern.compile("(\\d[\\d.,]*[kKmMbB]?)/").matcher(plain);
        int a = -1, b = -1;
        while (m.find()) {
            a = m.start(1);
            b = m.end(1);
        }
        if (a < 0) return real;
        int from = a, to = b;
        net.minecraft.network.chat.MutableComponent out = Component.empty();
        int[] at = {0};
        real.visit((style, text) -> {
            int p0 = at[0], p1 = p0 + text.length();
            if (p0 < from) out.append(Component.literal(text.substring(0, Math.min(text.length(), from - p0))).setStyle(style));
            if (from >= p0 && from < p1) out.append(Component.literal("1").setStyle(style));
            if (p1 > to) out.append(Component.literal(text.substring(Math.max(0, to - p0))).setStyle(style));
            at[0] = p1;
            return java.util.Optional.empty();
        }, net.minecraft.network.chat.Style.EMPTY);
        return out;
    }

    /**
     * For a test, or a kill whose nametag was never seen: the creature's nametag as the records show Hypixel writes
     * it ("[Lv400] (icons) Thunder 28.9M/35M❤"), at 1 health. The icons are Hypixel's pack's glyphs, so only with
     * that pack loaded; Plhlegblast's has never been recorded, so it gets its name alone.
     */
    private static Component fallbackTag(Creature c) {
        String level, icons, max;
        switch (c) {
            case THUNDER -> { level = "400"; icons = "\ue07d\ue073\ue077"; max = "35M"; }
            case JAWBUS -> { level = "600"; icons = "\ue07d\ue075\ue077"; max = "100M"; }
            case RAGNAROK -> { level = "666"; icons = "\ue07d\ue081\ue077"; max = "125M"; }
            case SCUTTLER -> { level = "475"; icons = "\ue07d\ue071\ue077"; max = "10M"; }
            default -> { return Component.literal("\u00a7c" + c.title); }
        }
        boolean pack = net.minecraft.client.Minecraft.getInstance().getResourceManager().getNamespaces().contains("hypixel_skyblock");
        return Component.literal("\u00a78[\u00a77Lv" + level + "\u00a78] " + (pack ? "\u00a7f" + icons + " " : "")
                + "\u00a7c" + c.title + " \u00a7e1\u00a7f/\u00a7a" + max + "\u00a7c\u2764");
    }

    @Override
    public void nametag(String fallback, float cx, float cy, float scale, int argb) {
        Component tag = nametag != null ? nametag : fallbackTag(creature);
        int alpha = argb >>> 24;
        if (alpha < 6) return;
        // As the game draws a nametag: its own colours on a see-through dark plate.
        float w = font.width(tag);
        Matrix3x2fStack pose = g.pose();
        pose.pushMatrix();
        pose.translate(cx, cy);
        pose.scale(scale, scale);
        g.fill(Math.round(-w / 2f) - 2, -6, Math.round(w / 2f) + 2, 5, Math.round(alpha * 0.30f) << 24);
        g.text(font, tag, Math.round(-w / 2f), -4, alpha << 24 | 0xFFFFFF, false);
        pose.popMatrix();
    }

    @Override
    public void text(String text, float cx, float cy, float scale, int argb) {
        plate(cx, cy, scale, font.width(text), argb);
        outlined(Component.literal(text), cx, cy, scale, argb);
    }

    /**
     * A dark plate behind a line of text, the way vanilla backs a nametag: outlines alone were lost over bright lava
     * and beams (the review, A3). {@code textW} is the whole line's width, so a name being typed does not grow one.
     */
    private void plate(float cx, float cy, float scale, int textW, int argb) {
        int a = Math.round((argb >>> 24) * 0.42f);
        if (a < 4) return;
        float w = (textW + 8) * scale, h = 12f * scale;
        fill(Math.round(cx - w / 2f), Math.round(cy - h / 2f), Math.round(w), Math.round(h), a << 24 | 0x0B0709);
    }

    private void outlined(Component text, float cx, float cy, float scale, int argb) {
        if ((argb >>> 24) < 6) return;
        int alpha = argb >>> 24;
        Matrix3x2fStack pose = g.pose();
        pose.pushMatrix();
        pose.translate(cx, cy);
        pose.scale(scale, scale);
        int x = Math.round(-font.width(text) / 2f), y = -4;
        for (int ox = -1; ox <= 1; ox++) {
            for (int oy = -1; oy <= 1; oy++) {
                if (ox != 0 || oy != 0) g.text(font, text, x + ox, y + oy, alpha << 24, false);
            }
        }
        g.text(font, text, x, y, argb, false);
        pose.popMatrix();
    }

    // ================================================================== busts, short; the summary

    /** "Busts: short" (the menu): a bust known in time jumps to its own ending, silently. Wins are never touched. */
    private boolean shortened;

    private void shortBust() {
        if (shortened || (test && !followsBusts) || pending || drop.win() || ButcherClient.bustStyle("lava") != 1) return;
        shortened = true;
        long t = clock.t(), target = EruptionTimeline.REVEAL - 450;
        if (t >= target) return;
        clock.jump(target);
        ButcherAudio.silence();
        ButcherAudio.muted(() -> sounds(target));
    }

    /** "Chat summary" (the menu): one line when it ends - what dropped, its price, which one of yours. */
    private boolean summarised;

    private void summary() {
        if (summarised || pending) return;
        summarised = true;
        // The Ledger's Tycoon: what this drop was worth, once.
        if (!test && drop.win() && tl.price() > 0) com.butcher.config.ButcherStats.get().onCoins(tl.price());
        String what = drop.win() ? drop.title : "no rare drop";
        String price = drop.win() && tl.price() > 0 ? " - " + String.format("%,d", tl.price()) + " coins" : "";
        String extra = test ? " (test)" : nth != null ? " (" + nth + ")" : "";
        ButcherClient.summary(creature.title + ": " + what + price + extra);
    }

    // ================================================================== skipping

    @Override
    public boolean showsWin() {
        return (active && !pending && drop.win()) || (partner() != null && partner().showsWin());
    }

    @Override
    public void skip() {
        if (!active) return;
        // Both of a pair at once.
        if (partner() != null) partner().skip();
        long t = clock.t();
        long target = Math.max(tl.arrive(), tl.countStart() + EruptionTimeline.COUNT_MS);
        if (pending || !drop.win() || t >= target || target >= tl.total()) {
            summary();
            if (partner() != null) {
                // A bust skipped beside a win still going: this one goes, the other has the screen.
                ButcherAudio.onSkip();
                close();
            } else {
                interrupt();
            }
            return;
        }
        // The clock jumps; every cue on the way is run silently, so flags, counters and the price are where the
        // showcase expects them and nothing skipped fires at once.
        clock.jump(target);
        ButcherAudio.silence();
        ButcherAudio.muted(() -> sounds(target));
        ButcherAudio.onSkip();
        summary();
    }

    @Override
    public void interrupt() {
        if (!active) return;
        // Cut short from outside (a win cutting in, /butcher stop): both of a pair go.
        if (second != null) {
            EruptionScreen s = second;
            second = null;
            s.first = null;
            s.interrupt();
        }
        ButcherAudio.silence();
        ButcherAudio.onSkip();
        close();
    }

    // ================================================================== leaving

    private void close() {
        if (!active) return;
        active = false;
        EruptionScreen next = partner();
        if (next != null) {
            // Its partner is still going: it takes the screen and glides back to the whole of it from its half.
            second = null;
            next.first = null;
            next.split = split;
            handedTo = next;
            ButcherClient.eruptionHandOver(next);
            return;
        }
        if (first != null) {
            // The second of a pair, done first: the one drawing it lets go and grows back.
            first = null;
            return;
        }
        com.butcher.render.GameplayView.release();
        ButcherAudio.letRing();
        com.butcher.render.CutsceneHud.hide(this);
    }

    @Override
    public void onClose() {
        close();
    }
}
