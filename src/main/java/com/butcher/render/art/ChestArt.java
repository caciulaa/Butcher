package com.butcher.render.art;

import java.awt.image.BufferedImage;

/**
 * The Bedrock Chest as Hypixel shows it - a head, not a block: black bedrock with grey specks, two raised bands
 * running front to back over its lid, and a latch with a keyhole on its front. Read off the wiki's render of it
 * (hypixelskyblock.minecraft.wiki, Bedrock_Chest_Render.png), sixteen samples a face; that render is lit (top full,
 * front 0.8, side 0.6), so the faces are divided back out here and the scene lights them again.
 *
 * <p>Laid out like a head skin at twice the size - {@code SlayerScene.uv(0, 0, 16, 16, 16)} on a 64 x 32 sheet - with
 * the inside of the chest (dark, what the open lid shows) where a skin has nothing, at (0, 0). Rows 0-5 of each side
 * are the lid, 6-15 the body. The real skin, once a player's game has captured it, replaces all of this.
 */
public final class ChestArt {
    private ChestArt() {}

    public static final String TEX_BEDROCK_CHEST = "bedrock_chest";
    /** The sheet's size, and how many of a side's 16 rows are the lid. */
    public static final int W = 64, H = 32, LID_ROWS = 6;

    /** One character a colour. */
    private static final String PALETTE =
            "m111214 h111215 !121215 c141418 k141517 &222327 i232426 <303134 " +
            "I323235 B323236 R323336 H333337 N404145 (424347 +444448 $444449 " +
            "M575659 2747070 G898481 #605e61 %2b2b2e )3e4044 *3b3c41 ,3b3c40 " +
            "-6a6869 /46474b 046464b 134363b 349494e 42c2d30 548484d 645464a " +
            "749494d 87d7978 94b4c50 :2e2e32 ;4b4b4f >4b4c4f ?4e4e52 @847f7d " +
            "A4d4e52 C4d4d52 D4f4f53 E4d4d51 F4e4e51 J4a4b50 K48494d L2c2c30 " +
            "O28282b P2f3033 Q3f3f42 S1b1c1f T2f3034 U2d2e32 V0e0e10 W2a2b2f " +
            "X2b2d31 Y17181b Z6d6a67 [3b3b3f ]18191c ^0f0f11 _1f1f21 a070709 " +
            "b060609 d19191c e0a0b0d f18191b g0b0b0d j1f2023 l0b0b0c n0d0e10 " +
            "o2c2c2f p080809 ";

    private static final String[] TOP = {
            "!#$%&())*((+##!,",
            "!-/%&()()((0--!1",
            "!234&565655722!&",
            "!89:&6;5;;6988!,",
            ",89<&>?;?;;988!,",
            "!@AB&CD?DEEF@@!,",
            "!GDH&D?D??DDGG!,",
            ",GDH&DDDDDDDGG!,",
            ",GDH&D?D?DDDGG!,",
            "!@FI&EDCDCCF@@!,",
            "!89I&EDCDDC988!,",
            ",27<&;?J??>722!,",
            ",-0:&6;K;66022!,",
            "!-0L&56566500-!&",
            "1#+%&()())(+##!1",
            ",MNO&)*)**)NMM!,"
    };
    /** The front, latch and keyhole. */
    private static final String[] FRONT = {
            "PQRRSTUTUUTRRQVP",
            "WW<<SUTUTTU<<WVW",
            "SSWWSXWXWWXWWSVS",
            "YSZZ[SYYY][ZZVSY",
            "PYZ[[^YYY_[ZZVY[",
            "PW[[PY[Z[YP[[VWP",
            "VVVVY[P[P[YaVVVV",
            "VVVVVPbbbPVaVVVV",
            "SSPPVYcbcYVdPPSS",
            "VVVVVeVbVefVVVVV",
            "eeeeebgggbaeeeee",
            "VVVVVebbbaeVVVVV",
            "ShhhhheeeehhhhhS",
            "[[SSSSShSSSSSS[[",
            "VVVVhhVVVVhhVVVV",
            "eeeeeeeeeeeeeeee"
    };
    /** The head's left side (the chest's right as you face it), its column 0 at the front. */
    private static final String[] SIDE = {
            "ijkjjjjjjjjjjkji",
            "jllllllllllllllj",
            "kljijiijijijijlk",
            "mkljmjjmjmjmjlkm",
            "imlmnmmnmnmnmlmo",
            "ijllllllllllllji",
            "llooiiiiiiiiooll",
            "llooiiiiiiiiooll",
            "kkllllllkkkkiiii",
            "lllpppppppppllll",
            "pppppoonnopppppp",
            "nnnnkkkolkknnnnn",
            "kkkollllnllokkkk",
            "onnnonnnnnonnnoo",
            "kkkkkkkllkkkkkkk",
            "pppppppppppppppp"
    };

    public static BufferedImage bedrockChest() {
        java.util.Map<Character, Integer> pal = new java.util.HashMap<>();
        for (String tok : PALETTE.trim().split(" ")) pal.put(tok.charAt(0), Integer.parseInt(tok.substring(1), 16));
        BufferedImage img = new BufferedImage(W, H, BufferedImage.TYPE_INT_ARGB);
        // The inside, and the bottom: near black, a few specks.
        for (int y = 0; y < 16; y++) {
            for (int x = 0; x < 16; x++) {
                int h = (x * 73 + y * 151 + x * y * 7) % 23;
                int rgb = h == 0 ? 0x1C1D20 : h < 3 ? 0x08080A : 0x111214;
                img.setRGB(x, y, 0xFF000000 | rgb);
                img.setRGB(32 + x, y, 0xFF000000 | rgb);
            }
        }
        face(img, pal, TOP, 16, 0, 1f, false);
        face(img, pal, FRONT, 16, 16, 0.8f, false);
        face(img, pal, SIDE, 32, 16, 0.6f, false);
        face(img, pal, SIDE, 0, 16, 0.6f, true);
        face(img, pal, SIDE, 48, 16, 0.6f, true);
        return img;
    }

    /** One face at (u, v), its render's light divided back out, mirrored left to right if asked. */
    private static void face(BufferedImage img, java.util.Map<Character, Integer> pal, String[] rows, int u, int v, float lit, boolean mirror) {
        for (int y = 0; y < 16; y++) {
            for (int x = 0; x < 16; x++) {
                int rgb = pal.get(rows[y].charAt(mirror ? 15 - x : x));
                int r = Math.min(255, Math.round(((rgb >> 16) & 255) / lit));
                int g = Math.min(255, Math.round(((rgb >> 8) & 255) / lit));
                int b = Math.min(255, Math.round((rgb & 255) / lit));
                img.setRGB(u + x, v + y, 0xFF000000 | r << 16 | g << 8 | b);
            }
        }
    }
}
