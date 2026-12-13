package com.butcher.skymaxx.config;

import java.util.Locale;

/**
 * Where "Gameplay during Animation" puts the game during a Titanoboa run. Never the bottom right: the
 * ammunition counter lives there.
 */
public enum GameplayCorner {
    TOP_LEFT("Top left"),
    BOTTOM_LEFT("Bottom left"),
    TOP_RIGHT("Top right");

    private final String title;

    GameplayCorner(String title) {
        this.title = title;
    }

    public String title() {
        return title;
    }

    public GameplayCorner next() {
        GameplayCorner[] all = values();
        return all[(ordinal() + 1) % all.length];
    }

    /** Reads the config string, falling back to the top left for anything unrecognised. */
    public static GameplayCorner byName(String name) {
        if (name != null) {
            String key = name.trim().toUpperCase(Locale.ROOT).replace(' ', '_');
            for (GameplayCorner corner : values()) {
                if (corner.name().equals(key)) {
                    return corner;
                }
            }
        }
        return TOP_LEFT;
    }
}
