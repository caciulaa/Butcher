package com.butcher.skymaxx.render;

import com.mojang.blaze3d.platform.NativeImage;
import com.butcher.skymaxx.SkyMaxx;
import com.butcher.skymaxx.anim.Prize;
import com.butcher.skymaxx.render.art.GlowArt;
import com.butcher.skymaxx.render.art.LeafArt;
import com.butcher.skymaxx.render.model.GltfLoader;
import com.butcher.skymaxx.render.model.TikiModel;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.texture.DynamicTexture;
import net.minecraft.resources.Identifier;

import javax.imageio.ImageIO;
import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.Properties;
import java.util.function.Supplier;
import java.util.zip.CRC32;

/**
 * Everything the animation draws: the four tiki models and their skins, the prize faces, the stamp,
 * the halo and the leaves.
 *
 * <p>The masks are the four glTF models shipped in the jar, bottom of the totem to top. Each one
 * carries its own skin embedded in the file, and that skin is what gets uploaded as a texture. The
 * prizes are loaded the same way and are not tiers - only their skins are ever used, on the carved
 * face of the crown. The foliage and the halo are generated rather than shipped.
 *
 * <p>All of it can be replaced without rebuilding. On first run every generated and shipped image is
 * written out as a PNG into {@code config/skymaxx/textures/}, and from then on any PNG found there
 * is used instead. Drop a {@code tiki1.gltf} into {@code config/skymaxx/models/} and the geometry is
 * replaced too. Delete a file to get the built-in one back.
 *
 * <h2>Keeping the built-in art current without eating anybody's replacements</h2>
 *
 * <p>Writing the art out once and then always preferring what is on disk has one bad consequence: a
 * build that redraws the leaves ships art nobody who has ever run the mod will see, because their
 * folder already has the old ones. So the mod records a checksum of every file it wrote itself, in
 * {@code generated.properties}. On the next run a file whose checksum still matches is one nobody
 * has touched, and it is quietly refreshed from the new built-in art; a file whose checksum does not
 * match has been edited, and it is left exactly alone forever.
 *
 * <p>The one exception is {@code title.png}, which has no generated fallback - a procedural
 * imitation of a hand-drawn logo would be worse than the plain text the settings screen falls back
 * to, so if there is no artwork for it there is simply no image.
 */
public final class TikiAssets {

    /** Tiers of the totem, bottom to top. */
    public static final int TIERS = 4;

    private static final String MODEL_RESOURCE = "/assets/butcher/skymaxx/models/tiki%d.gltf";

    /**
     * The prizes, whose faces are carved into the crown of the totem when that is what dropped.
     *
     * <p>Each is loaded exactly like a tier - same loader, same override rules, its own skin embedded
     * in the file - but none of them is one, and their geometry is never drawn. Only the <em>skin</em>
     * is used, on the carved face of the crown and nowhere else, so nothing about the top of the
     * totem differs until that mask turns. See {@code TotemHud.skinFor}.
     *
     * <p>Which files exist is {@link Prize}'s business rather than a list here: a prize that names a
     * face asset gets one loaded, and adding a prize is one edit rather than two.
     */
    private static final String PRIZE_RESOURCE = "/assets/butcher/skymaxx/models/%s.gltf";

    /**
     * The scary tiki: the face the fourth mask turns into on the one-in-five-hundred scare. Loaded like
     * a prize face - the same geometry, only the carved front is ever used - and never printed.
     */
    public static final String SCARY_FACE = "scarytiki";
    private static final String STAMP_RESOURCE = "/assets/butcher/skymaxx/textures/stamp.png";

    private static final String TITLE_RESOURCE = "/assets/butcher/skymaxx/textures/title.png";

    /** Where the checksums of the files the mod wrote itself are kept. */
    private static final String MANIFEST = "generated.properties";

    /** Generated art from builds that predate the manifest, moved aside once rather than deleted. */
    private static final String[] LEGACY = {
            "stamp", "glow",
            "leaf0", "leaf1", "leaf2", "leaf3", "leaf4", "leaf5",
            "bush0", "bush1", "bush2"
    };

    private static final TikiModel[] MODELS = new TikiModel[TIERS];
    private static final Identifier[] SKINS = new Identifier[TIERS];
    /** Each tier's skin with its bottom plain wood right across, for a mask that came up bare. */
    private static final Identifier[] BARE_BOTTOMS = new Identifier[TIERS];
    private static final Identifier[] LEAVES = new Identifier[LeafArt.VARIANTS];

    /**
     * The same leaves, flipped left to right at load.
     *
     * <p>Not a convenience. The right-hand side used to be drawn by putting a {@code scale(-1, 1)}
     * on the matrix stack, and nothing came out of it at all: a negative determinant reverses the
     * winding of every quad the GUI layer builds, and reversed quads are culled. So the mirror is
     * baked into the texture instead and the matrix keeps a positive determinant.
     */
    private static final Identifier[] LEAVES_MIRRORED = new Identifier[LeafArt.VARIANTS];

    /** The prize faces and the light they throw, keyed by {@code faceAsset()}. */
    private static final java.util.Map<String, Identifier> PRIZE_SKINS = new java.util.HashMap<>();
    private static final java.util.Map<String, Integer> PRIZE_TINTS = new java.util.HashMap<>();
    /** A print of each prize's carved face, for the stamp its own drop leaves behind. */
    private static final java.util.Map<String, Identifier> PRIZE_STAMPS = new java.util.HashMap<>();

    private static Identifier stamp;
    private static Identifier glow;
    private static Identifier ring;
    private static Identifier spark;
    private static Identifier bubbleFx;
    private static Identifier mote;
    private static Identifier title;

    /** Pixel size of every uploaded texture, so art of any resolution can be dropped in. */
    private static final java.util.Map<Identifier, int[]> SIZES = new java.util.HashMap<>();

    /** The picture behind every uploaded texture, for anything that has to know where a skin is painted. */
    private static final java.util.Map<Identifier, BufferedImage> IMAGES = new java.util.HashMap<>();

    /** Checksums of the generated files, read at the start of a load and written back at the end. */
    private static final Properties manifest = new Properties();
    private static boolean manifestDirty;

    /** Names this run actually generated, so the ones it did not can be cleared out afterwards. */
    private static final java.util.Set<String> written = new java.util.HashSet<>();

    private static File textureDir;
    private static File modelDir;
    private static boolean ready;
    private static boolean failed;

    private TikiAssets() {
    }

    /** Called during client init, before anything renders. */
    public static void bind(File configDir) {
        textureDir = new File(configDir, "textures");
        modelDir = new File(configDir, "models");
    }

    public static File textureDir() {
        return textureDir;
    }

    public static File modelDir() {
        return modelDir;
    }

    public static boolean ready() {
        return ready;
    }

    public static TikiModel model(int tier) {
        return MODELS[Math.floorMod(tier, TIERS)];
    }

    public static Identifier skin(int tier) {
        return SKINS[Math.floorMod(tier, TIERS)];
    }

    /** The tier's skin with no lip painted round the front of its bottom. See {@code TikiModel.bareBottomSkin}. */
    public static Identifier bareBottomSkin(int tier) {
        return BARE_BOTTOMS[Math.floorMod(tier, TIERS)];
    }

    /**
     * The skin the crown reads on this prize, or null when there is nothing to read - a Tiki Mask,
     * which is the tiki it always was, or a prize model that could not be loaded, in which case that
     * face falls back to the same thing.
     */
    public static Identifier prizeSkin(Prize prize) {
        return prize == null || prize.faceAsset() == null
                ? null : PRIZE_SKINS.get(prize.faceAsset());
    }

    /** The scary tiki's skin, or null when its model could not be loaded. */
    public static Identifier scarySkin() {
        return PRIZE_SKINS.get(SCARY_FACE);
    }

    /**
     * The colour of the light this prize throws: the halo behind the crown, the gilding on the crown
     * and the pulse up the totem.
     *
     * <p>Taken from the prize's own carved face rather than written down, so repainting the art
     * repaints the light. Zero when the prize does not claim the light, and the totem's gold stands.
     */
    public static int prizeTint(Prize prize) {
        if (prize == null || !prize.tintedHalo() || prize.faceAsset() == null) {
            return 0;
        }
        Integer tint = PRIZE_TINTS.get(prize.faceAsset());
        return tint == null ? 0 : tint;
    }

    public static Identifier leaf(int variant) {
        return LEAVES[Math.floorMod(variant, LEAVES.length)];
    }

    /** The same leaf flipped left to right, for the mirrored side of the screen. */
    public static Identifier leafMirrored(int variant) {
        return LEAVES_MIRRORED[Math.floorMod(variant, LEAVES_MIRRORED.length)];
    }

    public static Identifier stamp() {
        return stamp;
    }

    /**
     * The print a prize leaves: the tiki's own face for a Tiki Mask, and the prize's carved face for
     * anything else that prints a number. Null for one that does not.
     */
    public static Identifier stampFor(Prize prize) {
        if (prize == null || !prize.stamps()) {
            return null;
        }
        if (prize.faceAsset() == null) {
            return stamp;
        }
        Identifier own = PRIZE_STAMPS.get(prize.faceAsset());
        return own != null ? own : stamp;
    }

    /** The halo behind the top mask when the fourth one lands. */
    public static Identifier glow() {
        return glow;
    }

    /** A soft ring of light, white to be tinted: shockwaves off a dye, and the skin of a bubble. */
    public static Identifier ring() {
        return ring;
    }

    /** A four-pointed glint, white to be tinted. */
    public static Identifier spark() {
        return spark;
    }

    /** A soap bubble with a highlight on it, white to be tinted: the air round a mask turning into one. */
    public static Identifier bubbleFx() {
        return bubbleFx;
    }

    /** A small soft mote of light, white to be tinted: the trails of the whirl round a turning mask. */
    public static Identifier mote() {
        return mote;
    }

    /**
     * The SkyMaxx wordmark for the top of the settings screen, or null if there is no artwork for
     * it - in which case the screen falls back to drawing the name as text. Drop a
     * {@code title.png} into the textures folder and it appears without a rebuild.
     */
    public static Identifier title() {
        return title;
    }

    public static int widthOf(Identifier id) {
        int[] size = SIZES.get(id);
        return size == null ? 64 : size[0];
    }

    public static int heightOf(Identifier id) {
        int[] size = SIZES.get(id);
        return size == null ? 64 : size[1];
    }

    /**
     * The image an uploaded texture was made from, or null. Read only: the totem's ink reads which
     * texels of a skin are painted, for a face turned too far edge on for its own outline to close.
     */
    public static BufferedImage imageOf(Identifier id) {
        return id == null ? null : IMAGES.get(id);
    }

    // ------------------------------------------------------------------ load

    /** Safe to call repeatedly; only the first successful call does work. */
    public static void init() {
        if (ready || failed) {
            return;
        }
        try {
            written.clear();
            mkdirs(textureDir);
            mkdirs(modelDir);
            if (!readManifest()) {
                retireLegacyArt();
            }

            for (int i = 0; i < TIERS; i++) {
                MODELS[i] = loadModel(i);
                SKINS[i] = upload("tiki" + (i + 1), MODELS[i].skin());
                // Made from whatever skin the tier ended up with, so a repainted one gets its own.
                // Never written to disk: it is not art anybody paints.
                BARE_BOTTOMS[i] = upload("tiki" + (i + 1) + "_bare_bottom", MODELS[i].bareBottomSkin());
            }
            PRIZE_SKINS.clear();
            PRIZE_TINTS.clear();
            PRIZE_STAMPS.clear();
            // Which prizes exist is the enum's business rather than a list here, so adding one is
            // one edit and not two.
            for (Prize prize : Prize.values()) {
                if (prize.faceAsset() != null) {
                    loadPrize(prize.faceAsset(), true);
                }
            }
            loadPrize(SCARY_FACE, false);

            for (int i = 0; i < LeafArt.VARIANTS; i++) {
                final int v = i;
                BufferedImage art = orGenerate("leaf" + i, () -> LeafArt.leaf(v));
                LEAVES[i] = upload("leaf" + i, art);
                // Flipped here rather than on the matrix; see LEAVES_MIRRORED.
                LEAVES_MIRRORED[i] = upload("leaf" + i + "_mirrored", flipHorizontally(art));
            }
            stamp = upload("stamp", orGenerate("stamp", () -> resourceImage(STAMP_RESOURCE)));
            glow = upload("glow", orGenerate("glow", GlowArt::halo));
            // The Titanoboa's generators, read only - the same shapes, uploaded as the totem's own.
            ring = upload("ring", orGenerate("ring", com.butcher.skymaxx.render.boa.BoaArt::softRing));
            spark = upload("spark", orGenerate("spark", com.butcher.skymaxx.render.boa.BoaArt::spark));
            bubbleFx = upload("bubblefx", orGenerate("bubblefx", GlowArt::bubble));
            mote = upload("mote", orGenerate("mote", GlowArt::mote));
            title = loadTitle();

            sweepUnusedArt();
            writeManifest();
            ready = true;
        } catch (Throwable t) {
            SkyMaxx.LOGGER.error("[SkyMaxx] could not build the totem", t);
            failed = true;
        }
    }

    /** Throws away the uploaded textures so the next frame rebuilds everything from disk. */
    public static void reload() {
        Minecraft mc = Minecraft.getInstance();
        for (Identifier id : new ArrayList<>(SIZES.keySet())) {
            try {
                mc.getTextureManager().release(id);
            } catch (Throwable ignored) {
                // A texture that was never registered is not worth a crash on a reload button.
            }
        }
        SIZES.clear();
        IMAGES.clear();
        ready = false;
        failed = false;
        init();
    }

    /**
     * One tier. Geometry comes from {@code config/skymaxx/models/} if a file is there and from the
     * jar otherwise; the skin from {@code config/skymaxx/textures/} if a PNG is there and from
     * inside the model otherwise.
     */
    private static TikiModel loadModel(int tier) throws IOException {
        String name = "tiki" + (tier + 1);
        BufferedImage override = readIfPresent(new File(textureDir, name + ".png"));

        File custom = new File(modelDir, name + ".gltf");
        if (custom.isFile()) {
            try (InputStream in = new FileInputStream(custom)) {
                TikiModel model = GltfLoader.load(in, override, false);
                SkyMaxx.LOGGER.info("[SkyMaxx] using custom model {}", custom.getName());
                writeIfAbsent(new File(textureDir, name + ".png"), model.skin());
                return model;
            } catch (Exception e) {
                SkyMaxx.LOGGER.warn("[SkyMaxx] could not read {}, using the built-in model",
                        custom.getName(), e);
            }
        }

        String path = String.format(MODEL_RESOURCE, tier + 1);
        try (InputStream in = TikiAssets.class.getResourceAsStream(path)) {
            if (in == null) {
                throw new IOException("missing model resource " + path);
            }
            TikiModel model = GltfLoader.load(in, override, false);
            // So the skin can be repainted without unpacking the jar.
            writeIfAbsent(new File(textureDir, name + ".png"), model.skin());
            return model;
        }
    }

    /**
     * One prize face.
     *
     * <p>Loaded on its own rather than as a fifth tier, and failure here is not fatal: if the model
     * is missing or unreadable the totem still runs and that drop simply shows the tiki whose place
     * it would have taken. A missing prize model is not worth losing the whole animation over.
     */
    private static void loadPrize(String name, boolean stamps) {
        try {
            BufferedImage override = readIfPresent(new File(textureDir, name + ".png"));
            File custom = new File(modelDir, name + ".gltf");
            TikiModel model;
            if (custom.isFile()) {
                try (InputStream in = new FileInputStream(custom)) {
                    model = GltfLoader.load(in, override, false);
                }
            } else {
                String path = String.format(PRIZE_RESOURCE, name);
                try (InputStream in = TikiAssets.class.getResourceAsStream(path)) {
                    if (in == null) {
                        throw new IOException("missing model resource " + path);
                    }
                    model = GltfLoader.load(in, override, false);
                }
            }
            writeIfAbsent(new File(textureDir, name + ".png"), model.skin());
            PRIZE_SKINS.put(name, upload(name, model.skin()));
            PRIZE_TINTS.put(name, faceTint(model));
            if (!stamps) {
                return;
            }
            // A stamp of its own, off the same carved face, by the recipe the shipped one was made
            // with - so a prize that prints a number has a print to go with it without anybody
            // having to draw one.
            PRIZE_STAMPS.put(name, upload("stamp_" + name,
                    orGenerate("stamp_" + name,
                            () -> com.butcher.skymaxx.render.boa.BoaArt.stamp(model.skin(),
                                    name.hashCode() * 0x9E3779B1L))));
        } catch (Exception e) {
            SkyMaxx.LOGGER.warn("[SkyMaxx] could not load the {} prize model", name, e);
            PRIZE_SKINS.remove(name);
            PRIZE_TINTS.remove(name);
            PRIZE_STAMPS.remove(name);
        }
    }

    /**
     * The colour of a prize, read off the face the crown of the totem will show.
     *
     * <p>A saturation-weighted average, which matters: the carved faces are pigment with an inked
     * border and a highlight or two on them, and a flat average of the lot comes out a muddy grey
     * that is nobody's idea of the colour of the thing. Weighting each texel by how much colour it
     * actually carries lets the pigment decide and leaves the ink and the highlights out of it.
     *
     * <p>Then it is opened out to a light rather than a paint: value taken to full and saturation
     * held inside the range the gold halo lives in, because this is multiplied over white artwork
     * laid on a darkened world, and a colour as dark as the paint would put out the halo instead of
     * colouring it.
     */
    private static int faceTint(TikiModel model) {
        BufferedImage skin = model.skin();
        double r = 0.0;
        double g = 0.0;
        double b = 0.0;
        double weight = 0.0;
        for (TikiModel.Quad quad : model.quads()) {
            if (!quad.isFront()) {
                continue;
            }
            for (int y = quad.v0; y < quad.v0 + quad.vh && y < skin.getHeight(); y++) {
                for (int x = quad.u0; x < quad.u0 + quad.uw && x < skin.getWidth(); x++) {
                    int argb = skin.getRGB(x, y);
                    if ((argb >>> 24) <= 12) {
                        continue;
                    }
                    int pr = (argb >> 16) & 0xFF;
                    int pg = (argb >> 8) & 0xFF;
                    int pb = argb & 0xFF;
                    int max = Math.max(pr, Math.max(pg, pb));
                    int min = Math.min(pr, Math.min(pg, pb));
                    if (max == 0) {
                        continue;
                    }
                    // Squared, so a texel that is twice as colourful counts four times as much and a
                    // near-grey counts for almost nothing at all.
                    float saturation = (max - min) / (float) max;
                    double w = saturation * saturation;
                    r += pr * w;
                    g += pg * w;
                    b += pb * w;
                    weight += w;
                }
            }
        }
        if (weight <= 0.0001) {
            // A face with no colour in it has no colour to lend; the gold stands.
            return 0;
        }
        float[] hsb = java.awt.Color.RGBtoHSB((int) (r / weight), (int) (g / weight),
                (int) (b / weight), null);
        float saturation = Math.max(0.45F, Math.min(0.80F, hsb[1]));
        return 0xFF000000 | (java.awt.Color.HSBtoRGB(hsb[0], saturation, 1.0F) & 0xFFFFFF);
    }

    /**
     * The wordmark. Unlike everything else it has no generated fallback - a procedural imitation of
     * a hand-drawn logo would be worse than the plain text the screen falls back to - so this
     * returns null when there is no artwork to load.
     */
    private static Identifier loadTitle() {
        BufferedImage custom = readIfPresent(new File(textureDir, "title.png"));
        if (custom != null) {
            return upload("title", custom);
        }
        try (InputStream in = TikiAssets.class.getResourceAsStream(TITLE_RESOURCE)) {
            if (in == null) {
                return null;
            }
            BufferedImage shipped = ImageIO.read(in);
            if (shipped == null) {
                return null;
            }
            writeIfAbsent(new File(textureDir, "title.png"), shipped);
            return upload("title", shipped);
        } catch (Exception e) {
            SkyMaxx.LOGGER.warn("[SkyMaxx] could not read the title artwork", e);
            return null;
        }
    }

    /**
     * A PNG from the textures folder if the player put one there, and the built-in art otherwise.
     *
     * <p>The middle case is the interesting one. A file the mod wrote itself last time, still
     * byte-for-byte as it left it, is not a player's choice of artwork - it is a stale copy of
     * something this build has since redrawn, so it is refreshed. Anything else on disk is treated
     * as deliberate and used as it is.
     */
    private static BufferedImage orGenerate(String name, Supplier<BufferedImage> builtIn) {
        File file = new File(textureDir, name + ".png");
        byte[] onDisk = readBytes(file);

        if (onDisk != null && !isOurs(name, onDisk)) {
            BufferedImage custom = decode(onDisk, file);
            if (custom != null) {
                return custom;
            }
        }

        BufferedImage image = builtIn.get();
        byte[] encoded = encode(image);
        if (encoded != null && (onDisk == null || !sameBytes(onDisk, encoded))) {
            write(file, encoded);
            remember(name, encoded);
        } else if (encoded != null) {
            remember(name, encoded);
        }
        return image;
    }

    private static BufferedImage resourceImage(String path) {
        try (InputStream in = TikiAssets.class.getResourceAsStream(path)) {
            if (in == null) {
                throw new IOException("missing resource " + path);
            }
            return ImageIO.read(in);
        } catch (Exception e) {
            throw new IllegalStateException("could not read " + path, e);
        }
    }

    private static BufferedImage readIfPresent(File file) {
        if (file == null || !file.isFile()) {
            return null;
        }
        try {
            BufferedImage image = ImageIO.read(file);
            if (image != null && SkyMaxx.config != null && SkyMaxx.config.debug) {
                SkyMaxx.LOGGER.info("[SkyMaxx] using custom texture {}", file.getName());
            }
            return image;
        } catch (Exception e) {
            SkyMaxx.LOGGER.warn("[SkyMaxx] could not read {}, using the built-in art",
                    file.getName(), e);
            return null;
        }
    }

    private static void writeIfAbsent(File file, BufferedImage image) {
        if (file == null || file.exists() || image == null) {
            return;
        }
        byte[] encoded = encode(image);
        if (encoded != null) {
            write(file, encoded);
        }
    }

    private static void mkdirs(File dir) {
        if (dir != null && !dir.exists() && !dir.mkdirs()) {
            SkyMaxx.LOGGER.warn("[SkyMaxx] could not create {}", dir);
        }
    }

    // -------------------------------------------------------------- manifest

    /** @return false when there was no manifest, i.e. this folder predates checksum tracking */
    private static boolean readManifest() {
        manifest.clear();
        manifestDirty = false;
        File file = new File(textureDir, MANIFEST);
        if (!file.isFile()) {
            return false;
        }
        try (InputStream in = new FileInputStream(file)) {
            manifest.load(in);
        } catch (Exception e) {
            SkyMaxx.LOGGER.warn("[SkyMaxx] could not read {}", MANIFEST, e);
        }
        return true;
    }

    /**
     * Clears out generated art from a build that kept no checksums.
     *
     * <p>Those folders are indistinguishable from a folder full of hand-made replacements, and
     * leaving them alone would mean every existing install kept the old leaves and the old stamp
     * forever. So they are moved into {@code textures/replaced/} rather than deleted: the new art
     * lands, and anything that really was somebody's own work is still sitting there to be put back.
     * Runs exactly once, because after it the manifest exists.
     */
    private static void retireLegacyArt() {
        File attic = new File(textureDir, "replaced");
        boolean moved = false;
        for (String name : LEGACY) {
            File file = new File(textureDir, name + ".png");
            if (!file.isFile()) {
                continue;
            }
            mkdirs(attic);
            File target = new File(attic, name + ".png");
            try {
                Files.move(file.toPath(), target.toPath(),
                        java.nio.file.StandardCopyOption.REPLACE_EXISTING);
                moved = true;
            } catch (Exception e) {
                SkyMaxx.LOGGER.warn("[SkyMaxx] could not move aside {}", file, e);
            }
        }
        if (moved) {
            SkyMaxx.LOGGER.info("[SkyMaxx] older generated art moved to {} and redrawn;"
                    + " put a file back in textures/ to keep using it", attic);
        }
        manifestDirty = true;
    }

    private static void writeManifest() {
        if (!manifestDirty || textureDir == null) {
            return;
        }
        File file = new File(textureDir, MANIFEST);
        try (java.io.OutputStream out = Files.newOutputStream(file.toPath())) {
            manifest.store(out, "Checksums of the art SkyMaxx generated. Edit a PNG and it is yours;"
                    + " this file is how the mod knows not to overwrite it.");
            manifestDirty = false;
        } catch (Exception e) {
            SkyMaxx.LOGGER.warn("[SkyMaxx] could not write {}", MANIFEST, e);
        }
    }

    /** Whether the bytes on disk are exactly what this mod last wrote for that name. */
    private static boolean isOurs(String name, byte[] bytes) {
        String recorded = manifest.getProperty(name);
        return recorded != null && recorded.equals(Long.toString(crc(bytes)));
    }

    /**
     * Clears out art this build no longer draws.
     *
     * <p>A build that stops generating something used to leave it in the folder forever, and every
     * existing install would keep dead PNGs in its textures folder that nothing loads and nobody
     * could tell were dead.
     *
     * <p>It only ever deletes a file whose checksum still matches what this mod last wrote for it -
     * which is exactly the same test that decides whether generated art may be refreshed. A file
     * somebody has edited is theirs, is not ours to delete, and is left alone along with its entry.
     */
    private static void sweepUnusedArt() {
        for (String name : new ArrayList<>(manifest.stringPropertyNames())) {
            if (written.contains(name)) {
                continue;
            }
            File file = new File(textureDir, name + ".png");
            byte[] onDisk = readBytes(file);
            if (onDisk != null && !isOurs(name, onDisk)) {
                // Edited by hand. Not ours, so neither the file nor its record is touched.
                continue;
            }
            if (onDisk != null && !file.delete()) {
                SkyMaxx.LOGGER.warn("[SkyMaxx] could not remove unused art {}", file);
                continue;
            }
            manifest.remove(name);
            manifestDirty = true;
        }
    }

    private static void remember(String name, byte[] bytes) {
        written.add(name);
        String value = Long.toString(crc(bytes));
        if (!value.equals(manifest.getProperty(name))) {
            manifest.setProperty(name, value);
            manifestDirty = true;
        }
    }

    private static long crc(byte[] bytes) {
        CRC32 crc = new CRC32();
        crc.update(bytes);
        return crc.getValue();
    }

    private static boolean sameBytes(byte[] a, byte[] b) {
        return java.util.Arrays.equals(a, b);
    }

    // ----------------------------------------------------------------- files

    private static byte[] readBytes(File file) {
        if (file == null || !file.isFile()) {
            return null;
        }
        try {
            return Files.readAllBytes(file.toPath());
        } catch (Exception e) {
            return null;
        }
    }

    private static BufferedImage decode(byte[] bytes, File from) {
        try {
            BufferedImage image = ImageIO.read(new java.io.ByteArrayInputStream(bytes));
            if (image == null) {
                throw new IOException("not an image");
            }
            if (SkyMaxx.config != null && SkyMaxx.config.debug) {
                SkyMaxx.LOGGER.info("[SkyMaxx] using custom texture {}", from.getName());
            }
            return image;
        } catch (Exception e) {
            SkyMaxx.LOGGER.warn("[SkyMaxx] could not read {}, using the built-in art",
                    from.getName(), e);
            return null;
        }
    }

    private static byte[] encode(BufferedImage image) {
        if (image == null) {
            return null;
        }
        try {
            ByteArrayOutputStream out = new ByteArrayOutputStream();
            ImageIO.write(image, "png", out);
            return out.toByteArray();
        } catch (Exception e) {
            SkyMaxx.LOGGER.warn("[SkyMaxx] could not encode a texture", e);
            return null;
        }
    }

    private static void write(File file, byte[] bytes) {
        try {
            Files.write(file.toPath(), bytes);
        } catch (Exception e) {
            SkyMaxx.LOGGER.warn("[SkyMaxx] could not write {}", file, e);
        }
    }

    /** A left-to-right mirror of an image, in memory only - nothing is written for these. */
    private static BufferedImage flipHorizontally(BufferedImage src) {
        int w = src.getWidth();
        int h = src.getHeight();
        BufferedImage out = new BufferedImage(w, h, BufferedImage.TYPE_INT_ARGB);
        for (int y = 0; y < h; y++) {
            for (int x = 0; x < w; x++) {
                out.setRGB(w - 1 - x, y, src.getRGB(x, y));
            }
        }
        return out;
    }

    private static Identifier upload(String name, BufferedImage img) {
        int w = img.getWidth();
        int h = img.getHeight();
        NativeImage image = new NativeImage(w, h, false);
        for (int y = 0; y < h; y++) {
            for (int x = 0; x < w; x++) {
                int argb = img.getRGB(x, y);
                int a = (argb >>> 24) & 0xFF;
                int r = (argb >> 16) & 0xFF;
                int g = (argb >> 8) & 0xFF;
                int b = argb & 0xFF;
                // NativeImage holds RGBA bytes, which pack into an int as ABGR.
                image.setPixelABGR(x, y, (a << 24) | (b << 16) | (g << 8) | r);
            }
        }
        Identifier id = SkyMaxx.id("totem_" + name);
        Minecraft.getInstance().getTextureManager()
                .register(id, new DynamicTexture(() -> name, image));
        SIZES.put(id, new int[]{w, h});
        IMAGES.put(id, img);
        return id;
    }
}
