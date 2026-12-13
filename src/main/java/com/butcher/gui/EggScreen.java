package com.butcher.gui;

import com.butcher.ButcherClient;
import com.butcher.anim.EggTimeline;
import com.butcher.anim.EggTimeline.Dragon;
import com.butcher.anim.EggTimeline.Drop;
import com.butcher.audio.ButcherAudio;
import com.butcher.audio.EggSound;
import com.butcher.audio.SeraphSound;
import com.butcher.render.ChopScene;
import com.butcher.render.DropArt;
import com.butcher.render.DropIcon;
import com.butcher.render.EggScene;
import com.butcher.render.HeadSkins;
import com.butcher.render.PixelLayer;
import com.butcher.render.RasterImage;
import com.butcher.render.SeraphScene;
import com.butcher.render.TextureBank;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.renderer.RenderPipelines;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import org.joml.Matrix3x2f;
import org.joml.Matrix3x2fStack;

/**
 * "The Egg" - the Ender Dragon's cutscene, in the HUD like the others. Thin, as SeraphScreen is: {@link EggScene} draws
 * every frame (the same code as the offline preview); this supplies the GUI primitives, the clock, the sounds and the
 * price.
 *
 * Tests only for now - the menu's "Try it" card (which says it is a preview) and {@code /butcher test dragon}: how a
 * dragon's loot is told is not known yet, so there is no detection, no settings and no stats.
 */
public class EggScreen extends Screen implements ChopScene.Canvas, Cutscene {

    private final EggTimeline tl;
    private final Drop drop;
    private final boolean test;
    /** The scene's clock, at the player's speed for the Egg (the menu's Speed). */
    private final com.butcher.anim.SceneClock clock = new com.butcher.anim.SceneClock(
            ButcherClient.config == null ? 100 : ButcherClient.config.dragonSpeed);
    /** Short busts apply: a real run, and a test from the menu's "Try it" (not /butcher test). */
    private final boolean followsBusts = ButcherClient.tryingIt;
    private boolean active = true;

    private GuiGraphicsExtractor g;
    private final Matrix3x2f matrix = new Matrix3x2f();
    private final DropIcon icons = new DropIcon();
    private final DropArt art;
    /** The pixel effects in front of the models and behind them, each drawn as one image (PixelLayer). */
    private static final PixelLayer PIXELS = new PixelLayer("egg_pixels"), BEHIND = new PixelLayer("egg_behind");
    private static final java.util.Map<String, RasterImage> IMAGES = new java.util.HashMap<>();
    private boolean textures, skinned, frontDrawn;

    private final java.util.List<SeraphSound.Cue> cues;
    private int cueAt;
    private boolean priced, landed, shot;
    private int coinTicks;

    public EggScreen(Drop drop, Dragon dragon, int eyes, boolean test) {
        super(Component.literal("Butcher"));
        this.drop = drop;
        this.test = test;
        this.tl = new EggTimeline(drop, dragon, eyes, System.nanoTime() ^ clock.openedAt());
        this.cues = EggSound.schedule(tl);
        this.art = art(drop);
        // A head stands in the scene once its skin is in as pixels; until then, and for anything else, the canvas draws it.
        EggScene.dropSkin(null);
        if (art != null && art.isHead()) HeadSkins.DRAGON.pixels(art.head());
        if (drop.win() && drop.id != null && (ButcherClient.config == null || ButcherClient.config.livePrices)) {
            com.butcher.market.Bazaar.request();
            com.butcher.market.LivePrice.request(drop.id);
        }
        count();
        shortBust();
    }

    /**
     * A real run counted once - the outcome is known from the start. Never a test; and since real dragons are not
     * detected yet, nothing reaches this but them once they are. The Legendary pet is its own stamp (Legend).
     */
    private void count() {
        if (test) return;
        com.butcher.config.ButcherStats st = com.butcher.config.ButcherStats.get();
        st.onSource("dragon", drop.win() ? drop.title : null);
        if (drop == Drop.PET_LEGENDARY) st.award("dragon_legend", st.source("dragon").kills);
    }

    /** "Busts: short" (the menu): a bust jumps to just before its hit, silently. Wins are never touched. */
    private void shortBust() {
        if (drop.win() || (test && !followsBusts) || ButcherClient.bustStyle("dragon") != 1) return;
        long target = EggTimeline.HIT - 450;
        clock.jump(target);
        ButcherAudio.muted(() -> sounds(target));
    }

    /** How each drop is drawn: the two heads with their own skins, Hypixel's pack's claw and horn, the game's own sword. */
    private static DropArt art(Drop d) {
        return switch (d) {
            case PET_EPIC, PET_LEGENDARY -> DropArt.head("dragon", "Ender Dragon");
            case PEARLESCENT_DYE -> DropArt.head("dragon", "Pearlescent Dye");
            case DRAGON_CLAW -> DropArt.model("hypixel_skyblock:item/reforge_stones/dragon_claw");
            case DRAGON_HORN -> DropArt.model("hypixel_skyblock:item/reforge_stones/dragon_horn");
            case ASPECT_OF_THE_DRAGONS -> DropArt.model("minecraft:diamond_sword");
            // Which piece and which dragon's is only known from a real drop: a chestplate until there is detection.
            case DRAGON_ARMOR -> DropArt.model("minecraft:leather_chestplate");
            default -> null;
        };
    }

    public boolean isActive() { return active; }
    public boolean isTest() { return test; }
    /** Never waiting on its drop: there is no detection yet, so every run knows its outcome. */
    @Override public boolean pending() { return false; }

    @Override protected void init() { }
    @Override public boolean isPauseScreen() { return false; }
    @Override public void extractBackground(GuiGraphicsExtractor g, int mouseX, int mouseY, float partialTick) { }

    @Override
    public void extractRenderState(GuiGraphicsExtractor g, int mouseX, int mouseY, float partialTick) {
        super.extractRenderState(g, mouseX, mouseY, partialTick);
        long t = clock.t();
        if (t >= tl.total()) {
            summary();
            close();
            return;
        }
        // Heard on its frame: the cues run ButcherAudio.LEAD_MS of picture ahead.
        sounds(ButcherAudio.ahead(t, clock.speed()));
        // The models are rasterised on the CPU (EggScene.SCENE), so their textures are read as pixels - the game's own,
        // through the resource manager, so a resource pack's are the ones drawn. Once a cutscene.
        if (!textures) {
            EggScene.loadTextures(ButcherClient::readGameTexture);
            textures = true;
        }
        if (!skinned && art != null && art.isHead()) {
            java.awt.image.BufferedImage skin = HeadSkins.DRAGON.pixels(art.head());
            if (skin != null) {
                EggScene.dropSkin(skin);
                skinned = true;
            }
        }
        EggScene.rasterScale = Math.max(1, Math.min(2, Minecraft.getInstance().getWindow().getGuiScale()));
        EggScene.nthNote = null;
        ChopScene.calm = (ButcherClient.config != null && ButcherClient.config.calmEffects) || com.butcher.Safety.slow();
        ChopScene.shakeK = ButcherClient.config == null ? 1f : ButcherClient.config.dragonShake / 100f;
        this.g = g;
        BEHIND.begin(width, height, SeraphScene.fineUnit(height));
        EggScene.under = BEHIND;
        EggScene.flushUnder = () -> BEHIND.end(g);
        PIXELS.begin(width, height, SeraphScene.fineUnit(height));
        frontDrawn = false;
        EggScene.flushFront = () -> {
            if (frontDrawn) return;
            frontDrawn = true;
            PIXELS.end(g);
        };
        try {
            EggScene.draw(this, PIXELS, tl, t, width, height);
        } finally {
            EggScene.under = null;
            EggScene.flushUnder = null;
            EggScene.flushFront = null;
        }
        if (!frontDrawn) PIXELS.end(g);
        this.g = null;
        // The game itself, live, in a corner (SkyMaxx's gameplay view) - drawn last, over everything.
        com.butcher.render.GameplayView.draw(g, Math.min(1f, (System.currentTimeMillis() - clock.openedAt()) / 400f), 0xFFB45CFF);
    }

    // ================================================================== sound

    /** How late a sound cue may still play. */
    private static final long STALE_CUE_MS = 1_000;

    private void sounds(long t) {
        while (cueAt < cues.size() && t >= cues.get(cueAt).at) {
            SeraphSound.Cue cue = cues.get(cueAt++);
            if (cue.cut) ButcherAudio.silence();
            if (t - cue.at > STALE_CUE_MS) continue;
            ButcherAudio.playEgg(cue.voices);
        }
        if (!drop.win()) return;
        if (!priced && t >= tl.countStart()) {
            priced = true;
            fixPrice();
        }
        if (tl.price() > 0 && t >= tl.countStart() && t < tl.countStart() + EggTimeline.COUNT_MS) {
            int due = (int) ((t - tl.countStart()) / 70);
            while (coinTicks <= due) ButcherAudio.onThawCoin(coinTicks++);
        }
        if (!landed && tl.price() > 0 && t >= tl.countStart() + EggTimeline.COUNT_MS) {
            landed = true;
            ButcherAudio.onThawCoinLand();
        }
        // "Screenshot big drops": once the showcase is up - drop, name and price.
        if (!shot && t >= tl.countStart() + EggTimeline.COUNT_MS + 350) {
            shot = true;
            ButcherClient.showcaseShot(tl.title());
        }
    }

    /** The bazaar's instant sell, else the lowest BIN - fixed when the count starts. */
    private void fixPrice() {
        if (drop.id == null) return;
        if (ButcherClient.config != null && (!ButcherClient.config.livePrices || !ButcherClient.config.dragonPrice)) return;
        Double sell = com.butcher.market.Bazaar.sell(drop.id);
        if (sell != null && sell > 0) {
            tl.price(Math.round(sell), "bazaar instant sell");
            return;
        }
        Long bin = com.butcher.market.LivePrice.cached(drop.id);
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
        IMAGES.computeIfAbsent(key, RasterImage::new).draw(g, argb, iw, ih, x, y, w, h);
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

    /** The drop as SkyBlock shows it (DropIcon): a head until its skin is in the scene, a pack item, the game's own. */
    @Override
    public void item(float cx, float cy, float size, float alpha, float yaw) {
        if (art != null) icons.draw(g, this, art, cx, cy, size, alpha, yaw);
    }

    @Override
    public void name(float cx, float cy, float scale, int argb, int letters) {
        String full = tl.title();
        int n = Math.min(letters, full.length());
        if (n <= 0) return;
        plate(cx, cy, scale, font.width(full), argb);
        if (n >= full.length()) {
            outlined(Component.literal(full), cx, cy, scale, argb);
            return;
        }
        // Letter by letter: the first n, standing where they will in the whole name.
        Component part = Component.literal(full.substring(0, n));
        float shift = (font.width(part) - font.width(full)) / 2f * scale;
        outlined(part, cx + shift, cy, scale, argb);
    }

    @Override
    public void text(String text, float cx, float cy, float scale, int argb) {
        plate(cx, cy, scale, font.width(text), argb);
        outlined(Component.literal(text), cx, cy, scale, argb);
    }

    @Override
    public float textWidth(String text, float scale) {
        return font.width(text) * scale;
    }

    /** A dark plate behind a line of text, the way vanilla backs a nametag. */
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

    // ================================================================== the summary, skipping, leaving

    private boolean summarised;

    private void summary() {
        if (summarised) return;
        summarised = true;
        String what = drop.win() ? tl.title() : "no rare drop";
        String price = drop.win() && tl.price() > 0 ? " - " + String.format("%,d", tl.price()) + " coins" : "";
        ButcherClient.summary(tl.dragon().title + " Dragon: " + what + price + (test ? " (test)" : ""));
    }

    @Override
    public boolean showsWin() {
        return active && drop.win();
    }

    @Override
    public void skip() {
        if (!active) return;
        long t = clock.t();
        long target = tl.countStart() + EggTimeline.COUNT_MS;
        if (!drop.win() || t >= target || target >= tl.total()) {
            summary();
            interrupt();
            return;
        }
        // The clock jumps; every cue on the way is run silently, so the price is where the showcase expects it.
        clock.jump(target);
        ButcherAudio.silence();
        ButcherAudio.muted(() -> sounds(target));
        ButcherAudio.onSkip();
        summary();
    }

    @Override
    public void interrupt() {
        if (!active) return;
        ButcherAudio.silence();
        ButcherAudio.onSkip();
        close();
    }

    private void close() {
        com.butcher.render.GameplayView.release();
        if (!active) return;
        active = false;
        ButcherAudio.letRing();
        com.butcher.render.CutsceneHud.hide(this);
    }

    @Override
    public void onClose() {
        close();
    }
}
