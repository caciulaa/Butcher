package com.butcher.skymaxx.render.boa;

/**
 * Where the shooting happens. One is picked per run, from the run's seed, so the bayou is not the
 * same picture every kill.
 *
 * <p>A backdrop is its sky and treeline, the colours of the water under it, the colour of the light
 * the sun or moon lays across that water, and the two colours the snake is lit in. The snake's are
 * the part that makes it one place rather than a new wallpaper: cel shading tints each face warm
 * where the key reaches and cool where it does not, and at dusk that is amber and teal, by moonlight
 * silver and navy, and in the fog a flat cream and grey-green.
 *
 * <p>They are not equally likely. Three of them are the bayou you shoot in; the golden hour is the
 * one you do not get often, and getting it is a small thing that happens to a run on top of
 * everything else that might.
 */
public enum BoaBackdrop {

    /** The bayou at dusk: a swollen orange sun and purple bands. The original. */
    DUSK(BoaTex.SKY_DUSK, 0xFF1C1A3A, 0xFF12292A, 0xFF2E4A48, 0xFF4E7470, 0xFFE9A25C, 0.64F,
            0xFF0A1210, 0xFFFFD6A2, 0xFF4E6C8C, 0),

    /** Night: stars, a big moon, silver on the water and fireflies over it. */
    MOONLIT(BoaTex.SKY_NIGHT, 0xFF060A1C, 0xFF07131F, 0xFF1B2D45, 0xFF32507A, 0xFFDDE8FF, 0.30F,
            0xFF020509, 0xFFC9DAF2, 0xFF2A3A62, 0),

    /** First light in a fog: pale everything, and wisps of it drifting over the water. */
    MIST(BoaTex.SKY_MIST, 0xFF7F979A, 0xFF4D6461, 0xFF8AA09B, 0xFFA7BBB5, 0xFFF6F2E2, 0.62F,
            0xFF3E524C, 0xFFF4EEDA, 0xFF647C78, 0x59D6DFD4),

    /**
     * The golden hour, and the rare one. The sun is still up and everything it reaches is gold: the
     * water, the reeds, and the snake, which is lit warmer here than anywhere else.
     */
    GOLDEN(BoaTex.SKY_GOLDEN, 0xFF2F6C9C, 0xFF26200F, 0xFF8A6A34, 0xFFD8A860, 0xFFFFF2C8, 0.57F,
            0xFF160E04, 0xFFFFE2A0, 0xFF5C4A56, 0x52FFDCA4);

    /**
     * How often each one comes up, against the others. The golden hour is about one run in ten.
     * Written in the same order as the constants above.
     */
    private static final int[] WEIGHT = {6, 6, 5, 2};

    /** The sky and treeline, the bottom edge of which is the waterline. */
    public final BoaTex sky;
    /** Flat colour above the top of the sky image. */
    public final int top;
    public final int waterDeep;
    public final int waterFar;
    public final int waterLight;
    /** The sun's or moon's light on the water, laid in a column under it. */
    public final int glint;
    /** Where the sun or moon is across the sky image, 0 to 1. */
    public final float glintAt;
    public final int reeds;
    /** The snake lit where the key reaches, and where it does not. */
    public final int warm;
    public final int cool;
    /**
     * A band of air lying along the waterline, or 0 for a place with clear air. The fog's is a cold
     * white and the golden hour's is the light itself hanging in it.
     */
    public final int haze;

    BoaBackdrop(BoaTex sky, int top, int waterDeep, int waterFar, int waterLight, int glint,
                float glintAt, int reeds, int warm, int cool, int haze) {
        this.sky = sky;
        this.top = top;
        this.waterDeep = waterDeep;
        this.waterFar = waterFar;
        this.waterLight = waterLight;
        this.glint = glint;
        this.glintAt = glintAt;
        this.reeds = reeds;
        this.warm = warm;
        this.cool = cool;
        this.haze = haze;
    }

    /** The backdrop a run is shot in, fixed by its seed and drawn against {@link #WEIGHT}. */
    public static BoaBackdrop forRun(int seed) {
        int h = seed * 0x2C1B3C6D;
        h ^= h >>> 15;
        int total = 0;
        for (int weight : WEIGHT) {
            total += weight;
        }
        int roll = Math.floorMod(h, total);
        for (int i = 0; i < WEIGHT.length && i < values().length; i++) {
            roll -= WEIGHT[i];
            if (roll < 0) {
                return values()[i];
            }
        }
        return DUSK;
    }

    /** Looks one up by name, for the offline renderer. Null if there is no such backdrop. */
    public static BoaBackdrop byName(String name) {
        for (BoaBackdrop b : values()) {
            if (b.name().equalsIgnoreCase(name)) {
                return b;
            }
        }
        return null;
    }
}
