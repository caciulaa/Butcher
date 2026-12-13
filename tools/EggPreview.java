import com.butcher.anim.EggTimeline;
import com.butcher.anim.EggTimeline.Dragon;
import com.butcher.anim.EggTimeline.Drop;
import com.butcher.render.EggScene;

import javax.imageio.ImageIO;
import java.awt.*;
import java.awt.image.BufferedImage;
import java.io.File;
import java.util.HashMap;
import java.util.Map;

/**
 * Renders frames of "The Egg" (the Ender Dragon) offline, through the real EggScene on ChopPreview's game-accurate
 * canvas: 640 x 360 GUI px rasterised at -Dscale (3), small textures nearest, a dimmed screenshot behind (-Dbg).
 *
 *   java -Dvanilla=<dir with the game's textures> -Dskins=<dir with ID_skin.png> -Dat=0,700,1400
 *        -cp "out;src/main/resources" EggPreview <outdir> <seed> <DRAGON> DROP...
 *
 * The game's textures are read from the user's own client jar for the preview only - the mod reads them at runtime and
 * never bundles them.
 */
public final class EggPreview {

    public static void main(String[] args) throws Exception {
        String out = args[0];
        long seed = Long.parseLong(args[1]);
        Dragon dragon = Dragon.valueOf(args[2]);
        int fps = Integer.getInteger("fps", 30);
        String van = System.getProperty("vanilla"), skins = System.getProperty("skins");
        EggScene.loadTextures(path -> SeraphPreview.read(van, path.substring(path.lastIndexOf('/') + 1)));
        EggScene.rasterScale = Float.parseFloat(System.getProperty("raster", "2"));
        BufferedImage bg = System.getProperty("bg") == null ? null : ImageIO.read(new File(System.getProperty("bg")));
        int W = ChopPreview.W, H = ChopPreview.H, S = ChopPreview.S;
        Map<String, BufferedImage> tex = new HashMap<>();
        tex.putAll(com.butcher.render.art.ChristmasArt.textures());
        for (int i = 3; i < args.length; i++) {
            Drop d = Drop.valueOf(args[i]);
            EggTimeline tl = new EggTimeline(d, dragon, 8, seed);
            long price = switch (d) {
                case PET_LEGENDARY -> 308_000_000L;
                case PET_EPIC -> 113_000_000L;
                case PEARLESCENT_DYE -> 84_000_000L;
                case DRAGON_HORN -> 4_320_000L;
                case ASPECT_OF_THE_DRAGONS -> 3_000_000L;
                case DRAGON_CLAW -> 1_200_000L;
                case DRAGON_ARMOR -> 5_390_000L;
                default -> 0L;
            };
            if (price > 0) tl.price(price, null);
            // Heads stand in the scene itself; anything else is a flat icon the canvas draws (stand-ins here).
            BufferedImage skin = switch (d) {
                case PET_EPIC, PET_LEGENDARY -> SeraphPreview.read(skins, "PET_ENDER_DRAGON_skin.png");
                case PEARLESCENT_DYE -> SeraphPreview.read(skins, "DYE_PEARLESCENT_skin.png");
                default -> null;
            };
            EggScene.dropSkin(skin);
            Object[] art = null;
            String icon = switch (d) {
                case ASPECT_OF_THE_DRAGONS -> "diamond_sword.png";
                case DRAGON_ARMOR -> "leather_chestplate.png";
                case DRAGON_CLAW, DRAGON_HORN -> "paper.png";
                default -> null;
            };
            if (icon != null) {
                BufferedImage img = SeraphPreview.read(van, icon);
                if (img != null) art = new Object[]{"flat", img};
            }
            File dir = new File(out, d.name() + "_" + seed);
            dir.mkdirs();
            long[] times;
            String only = System.getProperty("at");
            if (only != null) {
                String[] q = only.split(",");
                times = new long[q.length];
                for (int k = 0; k < q.length; k++) times[k] = Long.parseLong(q[k].trim());
            } else {
                int n = (int) (tl.total() * fps / 1000) + 1;
                times = new long[n];
                for (int k = 0; k < n; k++) times[k] = k * 1000L / fps;
            }
            int n = 0;
            for (long t : times) {
                BufferedImage img = new BufferedImage(W * S, H * S, BufferedImage.TYPE_INT_ARGB);
                Graphics2D g = img.createGraphics();
                g.scale(S, S);
                ChopPreview.background(g, bg);
                ChopPreview.Java2D canvas = new ChopPreview.Java2D(g, tex, tl.title(), art);
                EggScene.draw(canvas, canvas::fill, tl, t, W, H);
                g.dispose();
                ImageIO.write(img, "PNG", new File(dir, only != null ? String.format("t_%05d.png", t) : String.format("f_%04d.png", n)));
                n++;
            }
            System.out.println(d + ": " + n + " frames");
        }
    }
}
