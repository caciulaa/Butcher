package com.butcher.skymaxx;

import java.util.List;

/** What "Try it" offers for the two water animations, and their names. Pure, so the menu can use it offline. */
public final class WaterTries {

    private WaterTries() {
    }

    /** A kill rolled at the real rates first, then each outcome by name. */
    public static final List<String> TIKI = List.of("RANDOM", "NONE", "BOBBIN", "BUBBLE", "MASK", "AQUAMARINE",
            "SCARE", "DOUBLE");
    public static final List<String> BOA = List.of("RANDOM", "NONE", "LILY_PAD", "BOBBIN", "SHED", "SNAKE_EYES",
            "AQUAMARINE", "DOUBLE");

    public static String tikiTitle(String n) {
        return switch (n) {
            case "RANDOM" -> "A real roll";
            case "NONE" -> "Nothing";
            case "BOBBIN" -> "Bobbin' Scriptures";
            case "BUBBLE" -> "Troubled Bubble";
            case "MASK" -> "Tiki Mask";
            case "AQUAMARINE" -> "Aquamarine Dye";
            case "SCARE" -> "The scare";
            case "DOUBLE" -> "A double hook";
            default -> n;
        };
    }

    public static String boaTitle(String n) {
        return switch (n) {
            case "RANDOM" -> "A real roll";
            case "NONE" -> "Nothing";
            case "LILY_PAD" -> "Condensed Lily Pad";
            case "BOBBIN" -> "Bobbin' Scriptures";
            case "SHED" -> "Titanoboa Shed";
            case "SNAKE_EYES" -> "Snake Eyes";
            case "AQUAMARINE" -> "Aquamarine Dye";
            case "DOUBLE" -> "A double hook";
            default -> n;
        };
    }
}
