package com.butcher.skymaxx.render.boa;

import java.awt.AlphaComposite;
import java.awt.BasicStroke;
import java.awt.Color;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.Shape;
import java.awt.geom.AffineTransform;
import java.awt.geom.Area;
import java.awt.geom.Ellipse2D;
import java.awt.geom.Path2D;
import java.awt.geom.Rectangle2D;
import java.awt.geom.RoundRectangle2D;
import java.awt.image.BufferedImage;
import java.util.Random;

/**
 * Everything the Titanoboa run draws that is not a model: generated, not shipped.
 *
 * <p>Drawn the way the totem is drawn - <b>flat blocks of tone with a hard edge between them and an
 * ink line round the outside</b> - so the two reveals read as one mod. Every shape here is a base
 * tone, a lit crescent and a shadowed crescent cut out of the same shape, and a stroke of ink; no
 * gradients anywhere except the sky, and the sky is banded.
 *
 * <p>Free of Minecraft, like the model code, so {@code tools/RenderBoa.java} can draw frames of a run
 * to a PNG from exactly the same art the game uploads.
 */
public final class BoaArt {

    /** The ink. The totem's, a very dark green rather than black. */
    public static final int INK = 0xFF070C09;

    private static final Color INK_C = new Color(INK, true);

    private BoaArt() {
    }

    // ---------------------------------------------------------------- helpers

    private static BufferedImage image(int w, int h) {
        return new BufferedImage(w, h, BufferedImage.TYPE_INT_ARGB);
    }

    private static Graphics2D g(BufferedImage img) {
        Graphics2D g = img.createGraphics();
        g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
        g.setRenderingHint(RenderingHints.KEY_STROKE_CONTROL, RenderingHints.VALUE_STROKE_PURE);
        return g;
    }

    private static Color c(int argb) {
        return new Color(argb, true);
    }

    private static Ellipse2D circle(double cx, double cy, double r) {
        return new Ellipse2D.Double(cx - r, cy - r, r * 2, r * 2);
    }

    /** The part of {@code shape} that a copy of it shifted by (dx, dy) does not cover: a crescent. */
    private static Area crescent(Shape shape, double dx, double dy) {
        Area a = new Area(shape);
        a.subtract(new Area(AffineTransform.getTranslateInstance(dx, dy).createTransformedShape(shape)));
        return a;
    }

    /** A shape lit from the top left: base tone, a lit crescent, a shadowed one, and ink. */
    private static void cel(Graphics2D g, Shape shape, int light, int mid, int dark, double lit,
                            double ink) {
        g.setColor(c(mid));
        g.fill(shape);
        g.setColor(c(light));
        g.fill(crescent(shape, lit, lit));
        g.setColor(c(dark));
        g.fill(crescent(shape, -lit * 0.85, -lit * 0.85));
        if (ink > 0) {
            g.setColor(INK_C);
            g.setStroke(new BasicStroke((float) ink, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
            g.draw(shape);
        }
    }

    // --------------------------------------------------------------- chamber
    //
    // The cylinder is three pictures rather than one, because the light does not turn with it. Baked
    // into one texture and spun, the lit edge of every chamber went round with the cylinder, so the
    // same empty chamber looked different at the bottom from how it had looked at the top - as if the
    // sun had moved. Now only the metal turns; the light on the rim and the chambers themselves are
    // drawn upright wherever they are, so a chamber reads the same in every position.

    /** Where the chambers sit, and how big, in the cylinder's 256-texel art. */
    public static final float CHAMBER_RING = 73.0F / 256.0F;
    public static final float CHAMBER_SIZE = 64.0F / 256.0F;

    /**
     * The back of a revolver cylinder, seen straight on, with no light on it: the flutes between the
     * chambers at the rim, a machined step and the ratchet. This is the part that turns. The chambers
     * are drawn over it by {@link #chamber()}, and the light by {@link #cylinderShade()}.
     */
    public static BufferedImage cylinder() {
        int s = 256;
        double c = s / 2.0;
        BufferedImage img = image(s, s);
        Graphics2D g = g(img);

        Shape outer = circle(c, c, 118);
        g.setColor(c(0xFF6F7B87));
        g.fill(outer);

        // The flutes are drawn over the light, from cylinderFlutes(): see there.
        // A machined step just inside the rim.
        g.setColor(c(0x553A424B));
        g.setStroke(new BasicStroke(3f));
        g.draw(circle(c, c, 100));

        // The ratchet at the hub, flat: its light is in the shade overlay.
        g.setColor(c(0xFF4E5864));
        g.fill(circle(c, c, 23));
        g.setColor(INK_C);
        g.setStroke(new BasicStroke(3f));
        g.draw(circle(c, c, 23));
        Path2D star = new Path2D.Double();
        for (int k = 0; k < 16; k++) {
            double a = Math.toRadians(k * 22.5);
            double r = k % 2 == 0 ? 19 : 12;
            if (k == 0) {
                star.moveTo(c + Math.cos(a) * r, c + Math.sin(a) * r);
            } else {
                star.lineTo(c + Math.cos(a) * r, c + Math.sin(a) * r);
            }
        }
        star.closePath();
        g.setColor(c(0xFF6F7B87));
        g.fill(star);
        g.setColor(INK_C);
        g.setStroke(new BasicStroke(2f));
        g.draw(star);
        g.setColor(c(0xFFA7B2BC));
        g.fill(circle(c, c, 6));
        g.setColor(INK_C);
        g.draw(circle(c, c, 6));

        g.setStroke(new BasicStroke(7f));
        g.draw(outer);
        g.dispose();
        return img;
    }

    /**
     * The light on the cylinder, which stays where it is while the metal turns under it: a lit rim
     * top left, a shadowed one bottom right, and the same on the hub. Translucent, so the flutes
     * passing under it are lit and shadowed rather than painted over.
     */
    public static BufferedImage cylinderShade() {
        int s = 256;
        double c = s / 2.0;
        BufferedImage img = image(s, s);
        Graphics2D g = g(img);
        Shape outer = circle(c, c, 118);
        g.setColor(c(0x70FFFFFF));
        g.fill(crescent(outer, 15, 15));
        g.setColor(c(0x80000000));
        g.fill(crescent(outer, -12.75, -12.75));
        Shape hub = circle(c, c, 21.5);
        g.setColor(c(0x60FFFFFF));
        g.fill(crescent(hub, 4, 4));
        g.setColor(c(0x70000000));
        g.fill(crescent(hub, -3.4, -3.4));

        // The machined step just inside the rim is cut back out of the light. A groove in metal is a
        // groove all the way round, and running the lit crescent and the shadowed one across it made
        // it read as a line that was there on one side of the cylinder and gone on the other (the
        // user, 2026-09-17: "make the shine/shadow thats on the chamber not apply to the indentation
        // around the circle"). Cleared rather than painted over, so what shows in it is the step the
        // cylinder itself carries - see cylinder().
        g.setComposite(AlphaComposite.Clear);
        g.setStroke(new BasicStroke(6f));
        g.draw(circle(c, c, 100));
        g.setComposite(AlphaComposite.SrcOver);

        g.setColor(INK_C);
        g.setStroke(new BasicStroke(7f));
        g.draw(outer);
        g.dispose();
        return img;
    }

    /**
     * The flutes, the grooves cut into the rim between the chambers, on their own: they turn with the
     * cylinder and are drawn over its light.
     *
     * <p>They used to be part of {@link #cylinder()}, under {@link #cylinderShade()}, so the lit crescent
     * at the top left washed over whichever flute was passing under it and turned a dark groove into a
     * pale grey blot on the rim (the user, 2026-09-18, with a picture of one: "remove the shine from the
     * parts of the cylinders like in the image"). The machined step was taken out of the light the same
     * way on 2026-09-17, but the step is a ring and could be cleared out of the light where it stands;
     * the flutes go round, so they are a layer of their own.
     *
     * <p>They run on under the rim's ink and the ink ring is drawn again over them. They were first cut
     * off where the ink began, and the soft inner edge of the ink let a hairline of the lit rim through
     * between the two - light pixels round the top of every flute (the user, 2026-09-18, with a picture).
     */
    public static BufferedImage cylinderFlutes() {
        int s = 256;
        double c = s / 2.0;
        BufferedImage img = image(s, s);
        Graphics2D g = g(img);
        Shape outer = circle(c, c, 118);
        Graphics2D fl = (Graphics2D) g.create();
        fl.clip(circle(c, c, 121.5));
        fl.setColor(c(0xFF262C33));
        for (int k = 0; k < 8; k++) {
            double a = Math.toRadians(22.5 + 45.0 * k);
            Shape flute = new Ellipse2D.Double(-15, -8, 30, 16);
            AffineTransform at = new AffineTransform();
            at.translate(c + Math.cos(a) * 113, c + Math.sin(a) * 113);
            at.rotate(a + Math.PI / 2);
            fl.fill(at.createTransformedShape(flute));
        }
        fl.dispose();
        // The rim's ink, exactly as the light layer draws it, over the ends of the flutes.
        g.setColor(INK_C);
        g.setStroke(new BasicStroke(7f));
        g.draw(outer);
        g.dispose();
        return img;
    }

    /**
     * One chamber, upright: the machined lip lit from the top left, and an empty bore.
     *
     * <p>The bore is one flat dark grey and nothing else. It used to have the far wall of the hole
     * catching the light, which is true of a real chamber and wrong here: eight of them across a
     * cylinder read as eight lit shapes rather than as eight holes, and the round that seats in one
     * then has to compete with a highlight that was already there. An empty chamber is a hole.
     */
    public static BufferedImage chamber() {
        int s = 128;
        double c = s / 2.0;
        BufferedImage img = image(s, s);
        Graphics2D g = g(img);
        cel(g, circle(c, c, 60), 0xFFC7D0D8, 0xFF8793A0, 0xFF4E5864, 8, 0);
        Shape hole = circle(c, c, 50);
        g.setColor(c(0xFF191E24));
        g.fill(hole);
        g.setColor(INK_C);
        g.setStroke(new BasicStroke(6f));
        g.draw(hole);
        g.dispose();
        return img;
    }

    /** The base of a cartridge, seen from behind: rim, head and primer. Gold for a bonus round. */
    public static BufferedImage cartridgeBase(boolean gold) {
        int s = 64;
        double c = s / 2.0;
        BufferedImage img = image(s, s);
        Graphics2D g = g(img);
        int light = gold ? 0xFFFFF7C8 : 0xFFF5DA8C;
        int mid = gold ? 0xFFFFCF45 : 0xFFD0A246;
        int dark = gold ? 0xFFB98410 : 0xFF8A6624;
        cel(g, circle(c, c, 28), light, mid, dark, 5, 3.5);
        g.setColor(c(dark));
        g.setStroke(new BasicStroke(2f));
        g.draw(circle(c, c, 21));
        cel(g, circle(c, c, 10), 0xFFF0F3F6, 0xFFB5BDC6, 0xFF6B737D, 2.5, 2.5);
        if (gold) {
            // A glint, so a gold round reads as treasure rather than as yellow brass.
            g.setColor(Color.WHITE);
            Path2D glint = new Path2D.Double();
            double gx = c - 12;
            double gy = c - 12;
            glint.moveTo(gx, gy - 9);
            glint.lineTo(gx + 2.5, gy - 2.5);
            glint.lineTo(gx + 9, gy);
            glint.lineTo(gx + 2.5, gy + 2.5);
            glint.lineTo(gx, gy + 9);
            glint.lineTo(gx - 2.5, gy + 2.5);
            glint.lineTo(gx - 9, gy);
            glint.lineTo(gx - 2.5, gy - 2.5);
            glint.closePath();
            g.fill(glint);
        }
        g.dispose();
        return img;
    }

    /** A cartridge from the side, tip up: what flies into the chamber. */
    public static BufferedImage bullet(boolean gold) {
        int w = 48;
        int h = 128;
        BufferedImage img = image(w, h);
        Graphics2D g = g(img);
        int caseLight = gold ? 0xFFFFF4BE : 0xFFF4D88A;
        int caseMid = gold ? 0xFFFFCB3C : 0xFFCF9F43;
        int caseDark = gold ? 0xFFB67F0E : 0xFF8A6624;
        int tipLight = gold ? 0xFFFFFFFF : 0xFFF4B07A;
        int tipMid = gold ? 0xFFFFE680 : 0xFFC06A36;
        int tipDark = gold ? 0xFFD49A1C : 0xFF7A3D1B;

        Path2D tip = new Path2D.Double();
        tip.moveTo(24, 5);
        tip.curveTo(33, 12, 35, 26, 35, 40);
        tip.lineTo(13, 40);
        tip.curveTo(13, 26, 15, 12, 24, 5);
        tip.closePath();
        banded(g, tip, 13, 35, tipLight, tipMid, tipDark);

        Shape body = new RoundRectangle2D.Double(11, 38, 26, 78, 5, 5);
        banded(g, body, 11, 37, caseLight, caseMid, caseDark);
        Shape rim = new RoundRectangle2D.Double(8, 112, 32, 12, 4, 4);
        banded(g, rim, 8, 40, caseLight, caseMid, caseDark);

        g.setColor(INK_C);
        g.setStroke(new BasicStroke(3.2f, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
        g.draw(tip);
        g.draw(body);
        g.draw(rim);
        g.setStroke(new BasicStroke(1.6f));
        g.draw(new Rectangle2D.Double(11, 44, 26, 0.1));
        g.dispose();
        return img;
    }

    /**
     * A round in the air, seen from directly behind: the base of the jacket going away from you.
     *
     * <p>The round used to be drawn in flight the way it is drawn going into the chamber - side on,
     * tip up - which is a picture of a round flying <em>past</em> the camera. The camera is down the
     * scope, behind the rifle, and the round is going away from it, so all there is to see is its
     * base. It is drawn much larger to make up for having lost its length.
     */
    public static BufferedImage bulletBack() {
        int s = 96;
        double c = s / 2.0;
        BufferedImage img = image(s, s);
        Graphics2D g = g(img);
        // The air being pushed out of the way, so it reads as travelling rather than as a coin.
        g.setColor(c(0x22FFF3D2));
        g.fill(circle(c, c, 46));
        g.setColor(c(0x33FFF3D2));
        g.fill(circle(c, c, 38));
        // The jacket, lit from the top left the way everything else here is.
        cel(g, circle(c, c, 31), 0xFFF4C98A, 0xFFC98A4E, 0xFF7E4E22, 6, 3.4);
        // The step down to the base, and the hollow at the middle of it.
        cel(g, circle(c, c, 20), 0xFFE0B173, 0xFFB0763F, 0xFF6B3F1B, 4, 2.6);
        g.setColor(c(0xFF4A2A12));
        g.fill(circle(c, c, 8.5));
        g.setColor(INK_C);
        g.setStroke(new BasicStroke(2.4f));
        g.draw(circle(c, c, 8.5));
        // A glint off the rim, top left, so it turns visibly as it goes.
        g.setColor(c(0xCCFFF6DC));
        g.fill(new Ellipse2D.Double(c - 24, c - 24, 15, 9));
        g.dispose();
        return img;
    }

    /** Vertical bands across a round thing lit from the left. */
    private static void banded(Graphics2D g, Shape shape, double x0, double x1, int light, int mid,
                               int dark) {
        g.setColor(c(mid));
        g.fill(shape);
        Graphics2D clip = (Graphics2D) g.create();
        clip.clip(shape);
        double w = x1 - x0;
        clip.setColor(c(light));
        clip.fill(new Rectangle2D.Double(x0 + w * 0.14, 0, w * 0.2, 200));
        clip.setColor(c(dark));
        clip.fill(new Rectangle2D.Double(x0 + w * 0.72, 0, w * 0.3, 200));
        clip.dispose();
    }

    // ------------------------------------------------------------ primitives

    /** The side of the {@link #triangle()} texture, in texels. */
    public static final int TRI = 256;

    /**
     * Half a square, white: the top-left triangle, so any triangle on screen is this under an affine.
     *
     * <p>The GUI only draws quads under a 2D affine, and a quad under an affine is a parallelogram -
     * which is why the snake is axonometric. A triangle is the one shape every perspective polygon
     * breaks down into, and a triangle is half a parallelogram, so this is what lets the rifle be
     * drawn in true perspective. The two short sides are the edges of the quad and come out crisp;
     * the long one is cut by alpha and comes out stepped, so it is only ever used inside a polygon,
     * where the neighbouring triangle covers it. It runs a texel and a half past the diagonal for
     * the same reason: the two halves of a polygon overlap rather than leave a hairline between them.
     */
    public static BufferedImage triangle() {
        int s = TRI;
        BufferedImage img = image(s, s);
        for (int y = 0; y < s; y++) {
            for (int x = 0; x < s; x++) {
                if (x + y <= s + 1) {
                    img.setRGB(x, y, 0xFFFFFFFF);
                }
            }
        }
        return img;
    }

    /** A white disc, for anything round: knobs, lenses, fireflies. */
    public static BufferedImage disc() {
        int s = 64;
        BufferedImage img = image(s, s);
        Graphics2D g = g(img);
        g.setColor(Color.WHITE);
        g.fill(circle(s / 2.0, s / 2.0, s / 2.0 - 1));
        g.dispose();
        return img;
    }

    // ----------------------------------------------------------------- scope

    /**
     * Everything outside the lens, black, with a banded vignette just inside the rim. The middle is
     * clear: the scene is drawn first and this goes over it, which is how a circle gets cut out of a
     * GUI that has no stencil.
     */
    public static BufferedImage scopeMask() {
        int s = 512;
        double c = s / 2.0;
        BufferedImage img = image(s, s);
        for (int y = 0; y < s; y++) {
            for (int x = 0; x < s; x++) {
                double dx = (x + 0.5 - c) / c;
                double dy = (y + 0.5 - c) / c;
                double r = Math.sqrt(dx * dx + dy * dy);
                int a;
                if (r >= 1.0) {
                    a = 255;
                } else if (r >= 0.965) {
                    a = 235;
                } else if (r >= 0.90) {
                    a = 120;
                } else if (r >= 0.82) {
                    a = 46;
                } else {
                    a = 0;
                }
                img.setRGB(x, y, (a << 24) | 0x020403);
            }
        }
        // A cold rim of light where the glass meets the tube.
        Graphics2D g = g(img);
        g.setColor(c(0x5595C3CF));
        g.setStroke(new BasicStroke(3f));
        g.draw(circle(c, c, c * 0.965));
        g.dispose();
        return img;
    }

    /** The crosshair, in white so it can be tinted: posts, fine lines, mil dots and a centre. */
    public static BufferedImage reticle() {
        int s = 512;
        double c = s / 2.0;
        BufferedImage img = image(s, s);
        Graphics2D g = g(img);
        g.setColor(Color.WHITE);
        double post = s * 0.5;
        double fineStart = s * 0.20;
        // Heavy posts from the rim in to the fine section, on all four sides. The top one used to be
        // left off, as on some hunting scopes, and the vertical line then stopped short of the top of
        // the lens - which read as the crosshair being broken rather than as a style.
        g.fill(new Rectangle2D.Double(c - 4, 0, 8, post - fineStart));
        g.fill(new Rectangle2D.Double(c - 4, c + fineStart, 8, post - fineStart));
        g.fill(new Rectangle2D.Double(0, c - 4, post - fineStart, 8));
        g.fill(new Rectangle2D.Double(c + fineStart, c - 4, post - fineStart, 8));
        // Fine lines through the middle, broken at the centre.
        double gap = 7;
        g.fill(new Rectangle2D.Double(c - 1, c - fineStart, 2, fineStart - gap));
        g.fill(new Rectangle2D.Double(c - 1, c + gap, 2, fineStart - gap));
        g.fill(new Rectangle2D.Double(c - fineStart, c - 1, fineStart - gap, 2));
        g.fill(new Rectangle2D.Double(c + gap, c - 1, fineStart - gap, 2));
        // Mil dots.
        for (int i = 1; i <= 4; i++) {
            double d = i * fineStart / 5.0 + gap * 0.5;
            g.fill(circle(c + d, c, 2.6));
            g.fill(circle(c - d, c, 2.6));
            g.fill(circle(c, c + d, 2.6));
            g.fill(circle(c, c - d, 2.6));
        }
        g.fill(circle(c, c, 2.2));
        g.dispose();
        return img;
    }

    // ------------------------------------------------------------------ bayou

    /**
     * The sky over the Backwater Bayou at dusk, and the treeline under it. The bottom edge of the
     * image is the waterline; the scene lays the water on below it.
     */
    public static BufferedImage skyDusk() {
        int w = 1024;
        int h = 400;
        BufferedImage img = image(w, h);
        Graphics2D g = g(img);
        Random rng = new Random(0xB0A);

        bands(g, w, h, new int[]{0xFF1C1A3A, 0xFF30254D, 0xFF542C55, 0xFF8E444C, 0xFFCC7446, 0xFFE9A05A},
                new double[]{0.0, 0.16, 0.30, 0.42, 0.53, 0.63, 1.0});

        sun(g, w * 0.64, h * 0.64, 46, new int[]{0x18FF9E4E, 0x2AFFB05C, 0x44FFC474},
                new int[]{0xFFFF9A3C, 0xFFFFC65E, 0xFFFFE9A8, 0xFFFFF8DC},
                0xFFE9A05A, 0xFFCC7446);

        // Long flat clouds, lit from beneath.
        for (int i = 0; i < 6; i++) {
            double cw = 150 + rng.nextInt(190);
            double ch = 9 + rng.nextInt(9);
            double cx = rng.nextInt(w);
            double cy = h * (0.18 + 0.42 * rng.nextDouble());
            g.setColor(c(0xFF5E3558));
            g.fill(new Ellipse2D.Double(cx - cw / 2, cy - ch / 2, cw, ch));
            g.setColor(c(0xFFCF7E62));
            g.fill(new Ellipse2D.Double(cx - cw * 0.4, cy + ch * 0.1, cw * 0.8, ch * 0.4));
        }

        // Far treeline, hazed blue.
        treeline(g, w, h, h * 0.90, 30, 0xFF2A3B45, rng, false);
        // Near treeline: cypress and hanging moss, nearly black.
        treeline(g, w, h, h * 0.95, 42, 0xFF101A1C, rng, true);
        g.dispose();
        return img;
    }

    /**
     * The same bayou by moonlight: a navy sky thick with stars, a big moon low over the trees and
     * the cypress cut out black against it.
     */
    public static BufferedImage skyNight() {
        int w = 1024;
        int h = 400;
        BufferedImage img = image(w, h);
        Graphics2D g = g(img);
        Random rng = new Random(0x0B1E);

        bands(g, w, h, new int[]{0xFF060A1C, 0xFF0A1128, 0xFF0F1A38, 0xFF152446, 0xFF1C3052, 0xFF253E5E},
                new double[]{0.0, 0.18, 0.34, 0.48, 0.60, 0.70, 1.0});

        // Stars: a scatter of single points, thinning toward the horizon, and a few that twinkle big.
        for (int i = 0; i < 170; i++) {
            double x = rng.nextDouble() * w;
            double y = h * Math.pow(rng.nextDouble(), 1.6) * 0.72;
            int a = 120 + rng.nextInt(135);
            g.setColor(c((a << 24) | 0xE8EEFF));
            double r = rng.nextDouble() < 0.12 ? 1.6 : 0.9;
            g.fill(circle(x, y, r));
        }
        g.setColor(c(0xFFF4F7FF));
        for (int i = 0; i < 7; i++) {
            double x = rng.nextDouble() * w;
            double y = h * rng.nextDouble() * 0.5;
            double r = 5 + rng.nextInt(4);
            Path2D p = new Path2D.Double();
            p.moveTo(x, y - r);
            p.lineTo(x + r * 0.22, y - r * 0.22);
            p.lineTo(x + r, y);
            p.lineTo(x + r * 0.22, y + r * 0.22);
            p.lineTo(x, y + r);
            p.lineTo(x - r * 0.22, y + r * 0.22);
            p.lineTo(x - r, y);
            p.lineTo(x - r * 0.22, y - r * 0.22);
            p.closePath();
            g.fill(p);
        }

        // The moon: two flat rings of glow, the disc lit from the right, and its seas.
        double mx = w * 0.30;
        double my = h * 0.40;
        g.setColor(c(0x22C8D8FF));
        g.fill(circle(mx, my, 96));
        g.setColor(c(0x33C8D8FF));
        g.fill(circle(mx, my, 66));
        Shape moon = circle(mx, my, 44);
        g.setColor(c(0xFFE9EEF6));
        g.fill(moon);
        g.setColor(c(0xFFBFC9D8));
        g.fill(crescent(moon, 11, -4));
        g.setColor(c(0xFFCDD6E2));
        for (double[] sea : new double[][]{{-12, -10, 11}, {10, 6, 8}, {-4, 16, 7}, {16, -14, 5}}) {
            g.fill(circle(mx + sea[0], my + sea[1], sea[2]));
        }

        // Thin clouds, lit silver on their undersides.
        for (int i = 0; i < 5; i++) {
            double cw = 180 + rng.nextInt(200);
            double ch = 7 + rng.nextInt(7);
            double cx = rng.nextInt(w);
            double cy = h * (0.22 + 0.4 * rng.nextDouble());
            g.setColor(c(0xFF1A2A48));
            g.fill(new Ellipse2D.Double(cx - cw / 2, cy - ch / 2, cw, ch));
            g.setColor(c(0xFF5D7396));
            g.fill(new Ellipse2D.Double(cx - cw * 0.38, cy + ch * 0.15, cw * 0.76, ch * 0.35));
        }

        treeline(g, w, h, h * 0.90, 30, 0xFF142234, rng, false);
        treeline(g, w, h, h * 0.95, 44, 0xFF03070B, rng, true);
        g.dispose();
        return img;
    }

    /**
     * The same bayou at first light in a fog: a pale sky, a white sun barely through it, and the
     * treeline fading back into the mist in three steps, with dead trees standing out of the water.
     */
    public static BufferedImage skyMist() {
        int w = 1024;
        int h = 400;
        BufferedImage img = image(w, h);
        Graphics2D g = g(img);
        Random rng = new Random(0x3157);

        bands(g, w, h, new int[]{0xFF7F979A, 0xFF8FA6A6, 0xFFA0B5B1, 0xFFB1C3BB, 0xFFC2D0C4, 0xFFD2DCCD},
                new double[]{0.0, 0.2, 0.36, 0.5, 0.62, 0.72, 1.0});

        // The sun, a white coin behind the fog, with one flat ring.
        double sx = w * 0.62;
        double sy = h * 0.52;
        g.setColor(c(0x44FFFFF2));
        g.fill(circle(sx, sy, 58));
        g.setColor(c(0xFFF8F6EA));
        g.fill(circle(sx, sy, 30));

        // Three treelines, each paler than the one in front of it: the fog between them.
        treeline(g, w, h, h * 0.84, 26, 0xFF9DB0A8, rng, false);
        fogBand(g, w, h * 0.78, 18, 0x88CCD8CE);
        treeline(g, w, h, h * 0.90, 34, 0xFF7B918A, rng, false);
        fogBand(g, w, h * 0.86, 14, 0x77C4D2C8);
        treeline(g, w, h, h * 0.96, 40, 0xFF4E625B, rng, true);
        deadTrees(g, w, h, rng, 0xFF3A4B45);
        fogBand(g, w, h * 0.95, 10, 0x66BCCBC1);
        g.dispose();
        return img;
    }

    /**
     * The sun low over the treeline: the smear of light along its own level, flat rings of haze
     * around it, a disc that gets hotter toward the middle, and bars of the sky lying across the
     * bottom of it.
     *
     * <p>A flat circle inside another flat circle reads as a hole punched in the sky. What makes a
     * low sun read as a sun is that it is not a clean shape - it swells into the haze around it, the
     * middle of it is white rather than orange, and the air in front cuts it into bands.
     *
     * @param halo      the rings around it, outermost first, with their own alphas
     * @param disc      the body, outermost first, ending on the hottest
     * @param nearBand  the sky just under it, for the bars across its face
     * @param farBand   the sky a little further up, for the bars between those
     */
    private static void sun(Graphics2D g, double sx, double sy, double r, int[] halo, int[] disc,
                            int nearBand, int farBand) {
        g.setColor(c(halo[0]));
        g.fill(new Ellipse2D.Double(sx - r * 6.0, sy - r * 0.62, r * 12.0, r * 1.24));
        for (int i = 0; i < halo.length; i++) {
            g.setColor(c(halo[i]));
            g.fill(circle(sx, sy, r * (2.25 - 0.45 * i)));
        }
        Shape body = circle(sx, sy, r);
        for (int i = 0; i < disc.length; i++) {
            g.setColor(c(disc[i]));
            g.fill(circle(sx, sy - r * 0.05 * i, r * (1.0 - 0.19 * i)));
        }
        Graphics2D clip = (Graphics2D) g.create();
        clip.clip(body);
        for (int i = 0; i < 4; i++) {
            clip.setColor(c(i % 2 == 0 ? nearBand : farBand));
            clip.fill(new Rectangle2D.Double(sx - r * 1.2, sy + r * (0.10 + 0.26 * i), r * 2.4,
                    r * (0.07 + 0.028 * i)));
        }
        clip.dispose();
    }

    /** Flat wedges of light out of a point, for the hour of the day that has them. */
    private static void rays(Graphics2D g, double sx, double sy, double length, int argb, int count,
                             double spread) {
        g.setColor(c(argb));
        for (int i = 0; i < count; i++) {
            double a = -Math.PI + i * (Math.PI * 2 / count) + 0.3;
            double half = spread * (0.4 + 0.6 * ((i * 7) % 5) / 5.0);
            Path2D wedge = new Path2D.Double();
            wedge.moveTo(sx, sy);
            wedge.lineTo(sx + Math.cos(a - half) * length, sy + Math.sin(a - half) * length);
            wedge.lineTo(sx + Math.cos(a + half) * length, sy + Math.sin(a + half) * length);
            wedge.closePath();
            g.fill(wedge);
        }
    }

    /**
     * The bayou an hour before the dusk one, and the rare one.
     *
     * <p>Dusk is a sun going down into purple. This is a sun still <b>up</b>, turning everything it
     * touches the same colour: a thin band of blue at the very top and then amber all the way to a
     * white-gold at the waterline, cloud undersides burning, long rays coming through the trees, and
     * a treeline lit along its crown instead of cut out black against the light. It has to read as a
     * different hour from across the room rather than as dusk with the numbers nudged, so nothing in
     * the top two thirds of it is allowed to stay cool.
     */
    public static BufferedImage skyGolden() {
        int w = 1024;
        int h = 400;
        BufferedImage img = image(w, h);
        Graphics2D g = g(img);
        Random rng = new Random(0x60D);

        bands(g, w, h,
                new int[]{0xFF2F6C9C, 0xFF6E8C9E, 0xFFB98A5A, 0xFFE0972F, 0xFFF5B833, 0xFFFFD25A,
                        0xFFFFE9A4},
                new double[]{0.0, 0.09, 0.20, 0.32, 0.45, 0.58, 0.72, 1.0});

        double sx = w * 0.57;
        double sy = h * 0.55;
        // Long light, and plenty of it: this is the hour that has rays.
        rays(g, sx, sy, h * 1.8, 0x1CFFF0C4, 13, 0.045);
        sun(g, sx, sy, 58, new int[]{0x30FFC24E, 0x4CFFD470, 0x6EFFE49C},
                new int[]{0xFFFFB52A, 0xFFFFD463, 0xFFFFEFAE, 0xFFFFFDF0},
                0xFFFFD25A, 0xFFF5B833);

        // Cloud, burning along its underside where the light is coming from.
        for (int i = 0; i < 8; i++) {
            double cw = 170 + rng.nextInt(240);
            double ch = 9 + rng.nextInt(11);
            double cx = rng.nextInt(w);
            double cy = h * (0.10 + 0.34 * rng.nextDouble());
            g.setColor(c(0xFF9C6A3A));
            g.fill(new Ellipse2D.Double(cx - cw / 2, cy - ch / 2, cw, ch));
            g.setColor(c(0xFFFFE7A8));
            g.fill(new Ellipse2D.Double(cx - cw * 0.44, cy + ch * 0.08, cw * 0.88, ch * 0.5));
            g.setColor(c(0xFFFFF6D6));
            g.fill(new Ellipse2D.Double(cx - cw * 0.30, cy + ch * 0.22, cw * 0.60, ch * 0.26));
        }

        // Three treelines going back into the light, each one hazier than the one in front.
        treeline(g, w, h, h * 0.84, 26, 0xFFD8A85E, rng, false);
        treeline(g, w, h, h * 0.90, 32, 0xFF9C7440, rng, false);
        treeline(g, w, h, h * 0.96, 46, 0xFF3B2A17, rng, true);
        // The light lying along the crown of the near trees, and pooling at the waterline.
        g.setColor(c(0x4CFFE4A8));
        g.fill(new Rectangle2D.Double(0, h * 0.86, w, h * 0.045));
        g.setColor(c(0x66FFE9B4));
        g.fill(new Rectangle2D.Double(0, h * 0.975, w, h * 0.025));
        g.dispose();
        return img;
    }

    /**
     * Flat bands of sky, each edge a slow wave. The first band is the top of the image.
     *
     * <p>Painted <b>top band first</b>, each one over the last, so every band shows from its own
     * edge down to the edge of the band under it. Done the other way round - which is how this ran
     * for a long time - the top band is painted last over everything, and all three skies came out
     * as one flat colour with a sun and a treeline on it. That is most of why the dusk sun looked
     * like a sticker: it was sitting in a sheet of navy rather than in the orange it belongs to.
     */
    private static void bands(Graphics2D g, int w, int h, int[] bands, double[] edges) {
        for (int i = 0; i < bands.length; i++) {
            g.setColor(c(bands[i]));
            Path2D band = new Path2D.Double();
            double top = edges[i] * h;
            band.moveTo(0, h);
            band.lineTo(0, top);
            for (int x = 0; x <= w; x += 32) {
                band.lineTo(x, top + Math.sin(x * 0.011 + i * 1.7) * 5.0);
            }
            band.lineTo(w, h);
            band.closePath();
            g.fill(band);
        }
    }

    /** A flat, wavy strip of fog lying across the image. */
    private static void fogBand(Graphics2D g, int w, double y, double thick, int argb) {
        g.setColor(c(argb));
        Path2D band = new Path2D.Double();
        band.moveTo(0, y + thick);
        for (int x = 0; x <= w; x += 16) {
            band.lineTo(x, y - Math.abs(Math.sin(x * 0.009)) * thick * 0.8);
        }
        for (int x = w; x >= 0; x -= 16) {
            band.lineTo(x, y + thick + Math.sin(x * 0.013 + 1.1) * thick * 0.3);
        }
        band.closePath();
        g.fill(band);
    }

    /** Bare trunks with a few crooked branches, standing out of the far water. */
    private static void deadTrees(Graphics2D g, int w, int h, Random rng, int colour) {
        g.setColor(c(colour));
        for (int i = 0; i < 6; i++) {
            double x = w * (0.08 + 0.16 * i) + rng.nextInt(40) - 20;
            double top = h * (0.52 + rng.nextDouble() * 0.16);
            double trunk = 4 + rng.nextInt(3);
            g.setStroke(new BasicStroke((float) trunk, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
            Path2D t = new Path2D.Double();
            t.moveTo(x, h);
            t.lineTo(x + rng.nextInt(9) - 4, top);
            g.draw(t);
            g.setStroke(new BasicStroke(2.2f, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
            for (int b = 0; b < 4; b++) {
                double by = top + (h - top) * (0.05 + 0.25 * rng.nextDouble());
                double dir = rng.nextBoolean() ? 1 : -1;
                double len = 14 + rng.nextInt(18);
                Path2D br = new Path2D.Double();
                br.moveTo(x, by);
                br.lineTo(x + dir * len * 0.6, by - len * 0.5);
                br.lineTo(x + dir * len, by - len * 0.45 - rng.nextInt(8));
                g.draw(br);
            }
        }
    }

    private static void treeline(Graphics2D g, int w, int h, double base, double tall, int colour,
                                 Random rng, boolean cypress) {
        g.setColor(c(colour));
        Path2D line = new Path2D.Double();
        line.moveTo(0, h);
        for (int x = 0; x <= w; x += 8) {
            double y = base - tall * 0.35 - Math.abs(Math.sin(x * 0.02 + rng.nextDouble() * 0.2))
                    * tall * 0.35 - rng.nextDouble() * 6;
            line.lineTo(x, y);
        }
        line.lineTo(w, h);
        line.closePath();
        g.fill(line);
        if (!cypress) {
            return;
        }
        for (int i = 0; i < 11; i++) {
            double x = i * (w / 10.0) + rng.nextInt(50) - 25;
            double top = base - tall * (1.3 + rng.nextDouble() * 0.9);
            double half = 16 + rng.nextInt(12);
            Path2D tree = new Path2D.Double();
            tree.moveTo(x - half * 1.5, h);
            tree.lineTo(x - half * 0.5, base);
            tree.lineTo(x - half * 1.4, base - tall * 0.25);
            tree.lineTo(x - half * 0.6, top + (base - top) * 0.45);
            tree.lineTo(x - half * 1.1, top + (base - top) * 0.3);
            tree.lineTo(x, top);
            tree.lineTo(x + half * 1.1, top + (base - top) * 0.3);
            tree.lineTo(x + half * 0.6, top + (base - top) * 0.45);
            tree.lineTo(x + half * 1.4, base - tall * 0.25);
            tree.lineTo(x + half * 0.5, base);
            tree.lineTo(x + half * 1.5, h);
            tree.closePath();
            g.fill(tree);
            // Moss hanging off the boughs.
            g.setStroke(new BasicStroke(2.2f));
            for (int m = 0; m < 5; m++) {
                double mx = x - half + rng.nextDouble() * half * 2;
                double my = top + (base - top) * (0.3 + rng.nextDouble() * 0.3);
                g.draw(new Rectangle2D.Double(mx, my, 0.1, 10 + rng.nextInt(18)));
            }
        }
    }

    /**
     * Reeds and cattails for the near edge of the scope, in white: each backdrop tints them its own
     * silhouette colour, black at dusk and by night and a fogged green in the mist.
     */
    public static BufferedImage reeds() {
        int w = 512;
        int h = 256;
        BufferedImage img = image(w, h);
        Graphics2D g = g(img);
        Random rng = new Random(0x2EED);
        g.setColor(Color.WHITE);
        for (int i = 0; i < 46; i++) {
            double x = rng.nextDouble() * w;
            double top = h * (0.15 + rng.nextDouble() * 0.6);
            double lean = (rng.nextDouble() - 0.5) * 40;
            Path2D blade = new Path2D.Double();
            blade.moveTo(x - 3, h);
            blade.quadTo(x + lean * 0.3, (h + top) / 2, x + lean, top);
            blade.quadTo(x + lean * 0.3 + 3, (h + top) / 2, x + 4, h);
            blade.closePath();
            g.fill(blade);
            if (rng.nextDouble() < 0.3) {
                g.fill(new RoundRectangle2D.Double(x + lean - 5, top - 4, 10, 30, 8, 8));
            }
        }
        g.dispose();
        return img;
    }

    // --------------------------------------------------------------- effects

    /** Water thrown up by a round going in: a crown of flat white. */
    public static BufferedImage splash() {
        int s = 128;
        BufferedImage img = image(s, s);
        Graphics2D g = g(img);
        Path2D crown = new Path2D.Double();
        crown.moveTo(18, 118);
        crown.curveTo(22, 90, 30, 72, 26, 44);
        crown.curveTo(38, 66, 44, 60, 50, 22);
        crown.curveTo(58, 56, 62, 54, 66, 12);
        crown.curveTo(72, 52, 78, 58, 86, 26);
        crown.curveTo(90, 62, 98, 70, 104, 48);
        crown.curveTo(102, 80, 104, 96, 110, 118);
        crown.closePath();
        cel(g, crown, 0xFFFFFFFF, 0xFFCDEBEE, 0xFF7FB6C0, 6, 3.5);
        for (double[] d : new double[][]{{20, 30, 6}, {104, 22, 5}, {40, 8, 4}, {92, 6, 4}}) {
            cel(g, circle(d[0], d[1], d[2]), 0xFFFFFFFF, 0xFFCDEBEE, 0xFF7FB6C0, 2, 2.5);
        }
        g.dispose();
        return img;
    }

    /**
     * One puff of smoke, in three shapes so a cloud of them never repeats itself: a knot of round
     * lobes, flat grey with the light caught on the upper left, a shadowed underside in two steps, and
     * a soft rim a shade darker than the puff so it holds its shape against a pale sky. White and
     * grey, to be tinted by whatever the smoke is coming off.
     */
    public static BufferedImage smoke(int variant) {
        int s = 128;
        BufferedImage img = image(s, s);
        Graphics2D g = g(img);
        Random rng = new Random(0x5E0CL + variant * 7919L);
        Area cloud = new Area(circle(64, 66, 30));
        int lobes = 4 + variant;
        for (int i = 0; i < lobes; i++) {
            double a = i * Math.PI * 2 / lobes + rng.nextDouble() * 0.6;
            double reach = 18 + rng.nextDouble() * 12;
            double r = 17 + rng.nextDouble() * 11;
            cloud.add(new Area(circle(64 + Math.cos(a) * reach, 64 + Math.sin(a) * reach * 0.85, r)));
        }
        g.setColor(c(0xFFD9DEE0));
        g.fill(cloud);
        g.setColor(c(0xFFFFFFFF));
        g.fill(crescent(cloud, 9, 10));
        g.setColor(c(0xFFAEB6BA));
        g.fill(crescent(cloud, -8, -9));
        g.setColor(c(0xFF8F989D));
        g.fill(crescent(cloud, -15, -17));
        g.setColor(c(0x66707A80));
        g.setStroke(new BasicStroke(2.5f, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
        g.draw(cloud);
        g.dispose();
        return img;
    }

    /**
     * A ripple on the water, round and laid flat: a wavy ring of foam, brighter along its inner edge.
     * For the snake far off on the rifle's screen; the ripples in the scope are drawn as geometry in
     * {@code BoaScene.ripple}, so they can pass behind the snake.
     */
    public static BufferedImage ripple() {
        int s = 128;
        BufferedImage img = image(s, s);
        Graphics2D g = g(img);
        Area ring = new Area(wavyEllipse(64, 64, 60, 60, 11, 2.2, 0.0));
        ring.subtract(new Area(wavyEllipse(64, 64, 49, 49, 8, 2.0, 1.1)));
        g.setColor(c(0xFFBFE0DE));
        g.fill(ring);
        Graphics2D clip = (Graphics2D) g.create();
        clip.clip(ring);
        clip.setColor(c(0xFFFFFFFF));
        clip.fill(new Area(wavyEllipse(64, 64, 53, 53, 8, 2.0, 1.1)));
        clip.dispose();
        g.dispose();
        return img;
    }

    /** A puff of steam or smoke: three flat lobes, tinted by the caller. */
    public static BufferedImage puff() {
        int s = 128;
        BufferedImage img = image(s, s);
        Graphics2D g = g(img);
        Area cloud = new Area(circle(46, 72, 30));
        cloud.add(new Area(circle(78, 66, 34)));
        cloud.add(new Area(circle(62, 44, 30)));
        cloud.add(new Area(circle(64, 84, 26)));
        g.setColor(c(0xFFD7DCDD));
        g.fill(cloud);
        g.setColor(c(0xFFFFFFFF));
        g.fill(crescent(cloud, 10, 10));
        g.setColor(c(0xFFAAB2B5));
        g.fill(crescent(cloud, -8, -8));
        g.dispose();
        return img;
    }

    /** A fireball: cel bands of orange out to a hot core, inked in dark red. */
    public static BufferedImage fire() {
        int s = 128;
        BufferedImage img = image(s, s);
        Graphics2D g = g(img);
        Random rng = new Random(0xF12E);
        Area outer = new Area();
        for (int i = 0; i < 9; i++) {
            double a = i * Math.PI * 2 / 9;
            outer.add(new Area(circle(64 + Math.cos(a) * 30, 64 + Math.sin(a) * 30,
                    20 + rng.nextInt(10))));
        }
        outer.add(new Area(circle(64, 64, 34)));
        g.setColor(c(0xFFE8531A));
        g.fill(outer);
        g.setColor(c(0xFFFF9A2A));
        g.fill(new Area(AffineTransform.getScaleInstance(0.72, 0.72).createTransformedShape(outer))
                .createTransformedArea(AffineTransform.getTranslateInstance(18, 18)));
        g.setColor(c(0xFFFFE9A0));
        g.fill(circle(62, 60, 20));
        g.setColor(c(0xFF5A1606));
        g.setStroke(new BasicStroke(4f));
        g.draw(outer);
        g.dispose();
        return img;
    }

    /** A ring, white, soft inside and hard outside: shockwaves and chamber flashes. */
    public static BufferedImage ring() {
        int s = 256;
        double c = s / 2.0;
        BufferedImage img = image(s, s);
        for (int y = 0; y < s; y++) {
            for (int x = 0; x < s; x++) {
                double dx = (x + 0.5 - c) / c;
                double dy = (y + 0.5 - c) / c;
                double r = Math.sqrt(dx * dx + dy * dy);
                if (r > 1.0 || r < 0.55) {
                    continue;
                }
                double a = r > 0.88 ? 1.0 : (r > 0.76 ? 0.55 : 0.22);
                img.setRGB(x, y, ((int) (a * 255) << 24) | 0xFFFFFF);
            }
        }
        return img;
    }

    /**
     * A ring of light with no hard edge: bright along one circle and falling away softly either side
     * of it, with a faint glow brightening toward it from the middle. White, to be tinted.
     *
     * <p>The light round a revealed drop used to be {@link #ring()}, whose three flat steps of alpha
     * are right for a shockwave that is gone in a third of a second and wrong for a halo that sits
     * round the prize for five: held still, the steps read as a painted hoop.
     */
    public static BufferedImage softRing() {
        int s = 256;
        double c = s / 2.0;
        BufferedImage img = image(s, s);
        for (int y = 0; y < s; y++) {
            for (int x = 0; x < s; x++) {
                double dx = (x + 0.5 - c) / c;
                double dy = (y + 0.5 - c) / c;
                double r = Math.sqrt(dx * dx + dy * dy);
                if (r >= 1.0) {
                    continue;
                }
                double band = Math.exp(-Math.pow((r - 0.80) / 0.07, 2));
                double halo = 0.45 * Math.exp(-Math.pow((r - 0.80) / 0.17, 2));
                double inner = r < 0.80 ? 0.10 * (r / 0.80) * (r / 0.80) : 0.0;
                double a = Math.min(1.0, band + halo + inner);
                if (a <= 0.004) {
                    continue;
                }
                img.setRGB(x, y, ((int) (a * 255) << 24) | 0xFFFFFF);
            }
        }
        return img;
    }

    /** A four-pointed glint. */
    public static BufferedImage spark() {
        int s = 32;
        BufferedImage img = image(s, s);
        Graphics2D g = g(img);
        g.setColor(Color.WHITE);
        Path2D p = new Path2D.Double();
        p.moveTo(16, 0);
        p.lineTo(19, 13);
        p.lineTo(32, 16);
        p.lineTo(19, 19);
        p.lineTo(16, 32);
        p.lineTo(13, 19);
        p.lineTo(0, 16);
        p.lineTo(13, 13);
        p.closePath();
        g.fill(p);
        g.dispose();
        return img;
    }

    /** An ellipse whose radius ripples, for anything made of water. */
    private static Path2D wavyEllipse(double cx, double cy, double rx, double ry, int lobes,
                                      double amp, double phase) {
        Path2D path = new Path2D.Double();
        for (int i = 0; i <= 96; i++) {
            double a = i * Math.PI * 2 / 96.0;
            double k = 1.0 + amp / Math.max(rx, 1.0) * Math.sin(a * lobes + phase);
            double x = cx + Math.cos(a) * rx * k;
            double y = cy + Math.sin(a) * ry * k;
            if (i == 0) {
                path.moveTo(x, y);
            } else {
                path.lineTo(x, y);
            }
        }
        path.closePath();
        return path;
    }

    /** A red cross, for a segment that has been shot off. */
    public static BufferedImage cross() {
        int s = 32;
        BufferedImage img = image(s, s);
        Graphics2D g = g(img);
        g.setStroke(new BasicStroke(9f, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
        g.setColor(INK_C);
        g.drawLine(6, 6, 26, 26);
        g.drawLine(26, 6, 6, 26);
        g.setStroke(new BasicStroke(5f, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
        g.setColor(c(0xFFE4332B));
        g.drawLine(6, 6, 26, 26);
        g.drawLine(26, 6, 6, 26);
        g.dispose();
        return img;
    }

    public static BufferedImage white() {
        BufferedImage img = image(4, 4);
        for (int y = 0; y < 4; y++) {
            for (int x = 0; x < 4; x++) {
                img.setRGB(x, y, 0xFFFFFFFF);
            }
        }
        return img;
    }

    // ------------------------------------------------------------------ stamp

    /**
     * An item's face as a rubber stamp: the head's front, flattened into one ink, broken up at the
     * edges and pitted where the ink did not take. The same recipe {@code tools/make_stamp.py} used
     * for the totem's, so the two stamps are the same kind of object.
     */
    public static BufferedImage stamp(BufferedImage skin, long seed) {
        int cell = 64;
        int size = 8 * cell;
        Random rng = new Random(seed);
        int[] face = new int[64];
        for (int y = 0; y < 8; y++) {
            for (int x = 0; x < 8; x++) {
                int px = texel(skin, 8 + x, 8 + y);
                int hat = texel(skin, 40 + x, 8 + y);
                if ((hat >>> 24) > 8) {
                    px = hat;
                }
                face[y * 8 + x] = (px >>> 24) > 8 ? ink(px) : 0;
            }
        }
        double[][][] octaves = {lattice(rng, 6), lattice(rng, 14), lattice(rng, 34)};
        double[] weights = {0.55, 0.30, 0.15};
        int[] cells = {6, 14, 34};

        BufferedImage img = image(size, size);
        double edge = size * 0.11;
        for (int y = 0; y < size; y++) {
            for (int x = 0; x < size; x++) {
                int px = face[(y / cell) * 8 + (x / cell)];
                if (px == 0) {
                    continue;
                }
                double n = 0.0;
                for (int o = 0; o < 3; o++) {
                    n += sample(octaves[o], cells[o], x / (double) size, y / (double) size) * weights[o];
                }
                double inset = Math.min(Math.min(x, y), Math.min(size - 1 - x, size - 1 - y)) / edge;
                double keep = Math.min(1.0, inset) * 0.78 + 0.22;
                if (n > keep || (n > keep - 0.045 && rng.nextDouble() < 0.42)) {
                    continue;
                }
                if (rng.nextDouble() < 0.30) {
                    double k = 1.0 + (n - 0.5) * 0.16;
                    px = scale(px, k);
                }
                img.setRGB(x, y, px);
            }
        }
        for (int i = 0; i < 150; i++) {
            int cx = rng.nextInt(size);
            int cy = rng.nextInt(size);
            double inset = Math.min(Math.min(cx, cy), Math.min(size - 1 - cx, size - 1 - cy))
                    / (size * 0.5);
            if (rng.nextDouble() > Math.pow(1.0 - inset, 2) * 0.92 + 0.06) {
                continue;
            }
            int r = 2 + rng.nextInt(5);
            for (int yy = Math.max(0, cy - r); yy < Math.min(size, cy + r + 1); yy++) {
                for (int xx = Math.max(0, cx - r); xx < Math.min(size, cx + r + 1); xx++) {
                    if ((xx - cx) * (xx - cx) + (yy - cy) * (yy - cy) <= r * r) {
                        img.setRGB(xx, yy, 0);
                    }
                }
            }
        }
        return img;
    }

    private static int texel(BufferedImage skin, int x, int y) {
        return x < skin.getWidth() && y < skin.getHeight() ? skin.getRGB(x, y) : 0;
    }

    /** Most of the saturation out and lifted toward the middle: pigment rather than a screenshot. */
    private static int ink(int argb) {
        double r = ((argb >> 16) & 0xFF) / 255.0;
        double gr = ((argb >> 8) & 0xFF) / 255.0;
        double b = (argb & 0xFF) / 255.0;
        double lum = 0.299 * r + 0.587 * gr + 0.114 * b;
        r = lum + (r - lum) * 0.5;
        gr = lum + (gr - lum) * 0.5;
        b = lum + (b - lum) * 0.5;
        r += (0.6 - r) * 0.34;
        gr += (0.6 - gr) * 0.34;
        b += (0.6 - b) * 0.34;
        return 0xFF000000 | (clamp((int) Math.round(r * 255)) << 16)
                | (clamp((int) Math.round(gr * 255)) << 8) | clamp((int) Math.round(b * 255));
    }

    private static int scale(int argb, double k) {
        return (argb & 0xFF000000)
                | (clamp((int) (((argb >> 16) & 0xFF) * k)) << 16)
                | (clamp((int) (((argb >> 8) & 0xFF) * k)) << 8)
                | clamp((int) ((argb & 0xFF) * k));
    }

    private static int clamp(int v) {
        return v < 0 ? 0 : Math.min(255, v);
    }

    private static double[][] lattice(Random rng, int cells) {
        double[][] grid = new double[cells + 1][cells + 1];
        for (double[] row : grid) {
            for (int i = 0; i < row.length; i++) {
                row[i] = rng.nextDouble();
            }
        }
        return grid;
    }

    private static double sample(double[][] grid, int cells, double u, double v) {
        double fx = u * cells;
        double fy = v * cells;
        int ix = Math.min(cells - 1, (int) fx);
        int iy = Math.min(cells - 1, (int) fy);
        double tx = fx - ix;
        double ty = fy - iy;
        tx = tx * tx * (3 - 2 * tx);
        ty = ty * ty * (3 - 2 * ty);
        double a = grid[iy][ix] + (grid[iy][ix + 1] - grid[iy][ix]) * tx;
        double b = grid[iy + 1][ix] + (grid[iy + 1][ix + 1] - grid[iy + 1][ix]) * tx;
        return a + (b - a) * ty;
    }
}
