package com.butcher.anim;

/**
 * "The Egg" - the Ender Dragon's cutscene (the user, 2026-11-12): the dragon egg on its pedestal over the dimmed game,
 * nothing else on screen. Something knocks from inside, faster and faster like a heartbeat; each knock adds a crack and
 * the light through the cracks cycles colours; one last blow lands on the true colour. Pure - no Minecraft.
 *
 * The user's rule for it, after the Seraph's endings: <b>one object, one hit, then the text</b>. Nothing appears, flies
 * in or is pulled anywhere, and no second event follows the hit. A bust is over in under a second; a normal win bursts
 * the shell at full speed; the pets and the dye get the hit in slow motion and the full text reveal under black bars.
 *
 * Nothing before {@link #HIT} may depend on the drop.
 */
public final class EggTimeline {

    /** The dragon that was fought: known before the end, so it spoils nothing - the egg's glimmer and nametag take its colour. */
    public enum Dragon {
        PROTECTOR("Protector", 0x9A9A9A), OLD("Old", 0xF0E6AA), WISE("Wise", 0x29F0E9), UNSTABLE("Unstable", 0xB212E3),
        YOUNG("Young", 0xDDE4F0), STRONG("Strong", 0xE0463C), SUPERIOR("Superior", 0xF2DF11);

        public final String title;
        public final int rgb;

        Dragon(String title, int rgb) {
            this.title = title;
            this.rgb = rgb;
        }
    }

    /** The light through the cracks. DEAD is the bust. */
    public enum Light {
        DEAD(0x6A6474), BLUE(0x55A0FF), PURPLE(0xB45CFF), GOLD(0xFFB52E), PEARL(0xFFD9F2);

        public final int rgb;

        Light(int rgb) {
            this.rgb = rgb;
        }
    }

    /** The fixed cycle, a colour a knock. */
    public static final Light[] CYCLE = {Light.BLUE, Light.PURPLE, Light.GOLD, Light.PEARL};

    public enum Ending { BUST, PLAIN, PET, DYE }

    public enum Drop {
        BUST(null, 0, Light.DEAD, Ending.BUST, null, 0),
        DRAGON_CLAW("Dragon Claw", 0x5555FF, Light.BLUE, Ending.PLAIN, "DRAGON_CLAW", 50),
        ASPECT_OF_THE_DRAGONS("Aspect of the Dragons", 0xFFAA00, Light.BLUE, Ending.PLAIN, "ASPECT_OF_THE_DRAGON", 33),
        DRAGON_HORN("Dragon Horn", 0xAA00AA, Light.BLUE, Ending.PLAIN, "DRAGON_HORN", 0),
        DRAGON_ARMOR("Dragon Chestplate", 0xFFAA00, Light.BLUE, Ending.PLAIN, null, 0),
        PET_EPIC("Ender Dragon", 0xAA00AA, Light.PURPLE, Ending.PET, "PET_ENDER_DRAGON?Rarity=EPIC", 2_000),
        PET_LEGENDARY("Ender Dragon", 0xFFAA00, Light.GOLD, Ending.PET, "PET_ENDER_DRAGON?Rarity=LEGENDARY", 10_000),
        PEARLESCENT_DYE("Pearlescent Dye", 0xFFD9F2, Light.PEARL, Ending.DYE, "DYE_PEARLESCENT", 100_000);

        public final String title;
        /** The name's colour: the item's SkyBlock rarity. */
        public final int colour;
        public final Light lands;
        public final Ending ending;
        /** The id its price is asked for by (the pets' with Coflnet's rarity filter, as the Scatha's is), or null. */
        public final String id;
        /** One in this many dragons with one eye placed (the wiki's per-eye chance), 0 where it does not go by eyes. */
        public final int oneInPerEye;

        Drop(String title, int colour, Light lands, Ending ending, String id, int oneInPerEye) {
            this.title = title;
            this.colour = colour;
            this.lands = lands;
            this.ending = ending;
            this.id = id;
            this.oneInPerEye = oneInPerEye;
        }

        public boolean win() {
            return this != BUST;
        }
    }

    // ------------------------------------------------------------------ the build-up, ms (the same for every drop)

    /** The egg is there and still. */
    public static final long APPEAR = 350;
    /** The answer: the last blow. */
    public static final long HIT = 4000;
    /** A held breath before it: no knocks, the egg trembling, the light racing. */
    public static final long HOLD = HIT - 380;
    /** The knocks, the last at {@link #HOLD}: worked out backwards, each gap 16% longer than the next - a heart speeding up. */
    public static final long[] KNOCKS = knocks();
    /** The light racing through the cycle in the hold, a step every this many ms. */
    public static final long RACE_MS = 64;
    public static final long FADE = 350;
    /** How brightly a dead egg's cracks still show: dull lines, no light. */
    public static final float DEAD_GLOW = 0.32f;

    private static long[] knocks() {
        java.util.List<Long> at = new java.util.ArrayList<>();
        float t = HOLD, gap = 150f;
        while (t > APPEAR + 200) {
            at.add(0, (long) Math.round(t));
            t -= gap;
            gap /= 0.84f;
        }
        long[] out = new long[at.size()];
        for (int i = 0; i < out.length; i++) out[i] = at.get(i);
        return out;
    }

    // ------------------------------------------------------------------ after the hit

    /** A bust: the light dies and the egg settles. */
    public static final long BUST_END = HIT + 850;
    /** A plain win: the drop stands where the egg was. */
    public static final long P_ARRIVE = HIT + 550;
    /** The pets: the hit in slow motion ({@link #SLOW_RATE}), longer for the Legendary. */
    public static final long PET_SLOW_EPIC = 1000, PET_SLOW_LEGENDARY = 1500;
    public static final float SLOW_RATE = 0.1f;
    /**
     * The dye - the one ending in which the egg does not break (the user, 2026-11-13: "really special, the egg doesn't
     * just break"). The hit stops everything. Pearl climbs the shell ({@link #D_PEARL}..{@link #D_PEARLED}) and goes on
     * out over the block and the spikes ({@link #D_WORLD}) while the cracks close again ({@link #D_SEALED}); the egg, whole
     * and pearl, lifts off its block and spins faster and faster ({@link #D_RISE}); at {@link #D_BURST} it draws in on
     * itself and is the dye. One object the whole way: the egg becomes the drop.
     */
    public static final long D_PEARL = HIT + 200, D_PEARLED = HIT + 1300, D_SEALED = HIT + 2200, D_WORLD = HIT + 2500,
            D_RISE = HIT + 1800, D_BURST = HIT + 3700, D_SLOW = 700, D_SHRINK = 220;
    /** How far the dye's egg lifts off its block, in the egg's texels; and how many turns it makes on the way. */
    public static final float D_LIFT = 9f, D_TURNS = 3.5f;
    /** A letter of the name every this many ms; the price counts up over {@link #COUNT_MS}. */
    public static final long LETTER_MS = 55, COUNT_MS = 900;

    private final Drop drop;
    private final Dragon dragon;
    private final long seed;
    private final int eyes;
    private long price;
    private String priceSource;

    /** {@code eyes}: the Summoning Eyes the player placed (1-8), which set the odds shown. */
    public EggTimeline(Drop drop, Dragon dragon, int eyes, long seed) {
        this.drop = drop;
        this.dragon = dragon;
        this.eyes = Math.max(1, Math.min(8, eyes));
        this.seed = seed;
    }

    public Drop drop() { return drop; }
    public Dragon dragon() { return dragon; }
    public long seed() { return seed; }
    public Ending ending() { return drop.ending; }
    public int eyes() { return eyes; }

    public void price(long coins, String source) {
        this.price = coins;
        this.priceSource = source;
    }

    public long price() { return price; }
    public String priceSource() { return priceSource; }

    /** The name as shown: the armour piece takes the dragon's name. */
    public String title() {
        if (drop == Drop.DRAGON_ARMOR) return dragon.title + " " + drop.title;
        return drop.title;
    }

    /** "1 in ~1,250 dragons" for what goes by eyes placed; the Horn's and the armour's own lines; null for a bust. */
    public String odds() {
        if (drop.oneInPerEye > 0) {
            int n = drop == Drop.PEARLESCENT_DYE ? (dragon == Dragon.SUPERIOR ? 50_000 : 100_000) : Math.max(1, Math.round(drop.oneInPerEye / (float) eyes));
            return "1 in ~" + String.format("%,d", n) + " dragons";
        }
        return switch (drop) {
            case DRAGON_HORN -> "30% from a Superior Dragon";
            case DRAGON_ARMOR -> "30% with enough quality";
            default -> null;
        };
    }

    // ------------------------------------------------------------------ when

    /** When the shell bursts. */
    public long burst() {
        return drop.ending == Ending.DYE ? D_BURST : HIT;
    }

    /** How long the slow motion after the burst lasts, in real ms; 0 for a plain win. */
    public long slow() {
        return switch (drop.ending) {
            case PET -> drop == Drop.PET_LEGENDARY ? PET_SLOW_LEGENDARY : PET_SLOW_EPIC;
            case DYE -> D_SLOW;
            default -> 0;
        };
    }

    /** When the drop stands where it is shown and its name starts. */
    public long arrive() {
        return switch (drop.ending) {
            case BUST -> BUST_END;
            case PLAIN -> P_ARRIVE;
            // The name starts as the slow motion lets go and the shell's pieces fly off.
            case PET, DYE -> burst() + slow();
        };
    }

    public long total() {
        return switch (drop.ending) {
            case BUST -> BUST_END;
            case PLAIN -> arrive() + 3600;
            case PET -> arrive() + (drop == Drop.PET_LEGENDARY ? 6000 : 5200);
            case DYE -> arrive() + 6500;
        };
    }

    // ------------------------------------------------------------------ the build-up (the same for every drop)

    /** How many knocks have landed. */
    public static int knocksLanded(long t) {
        int n = 0;
        for (long k : KNOCKS) if (t >= k) n++;
        return n;
    }

    /** The newest knock's throb: 1 as it lands, gone in about 250 ms; the hit's own after it. */
    public static float knock(long t) {
        float p = 0f;
        for (long k : KNOCKS) if (t >= k) p = Math.max(p, (float) Math.exp(-(t - k) / 85.0));
        if (t >= HIT) p = Math.max(p, (float) Math.exp(-(t - HIT) / 140.0));
        return p;
    }

    /** Which way the newest knock tips the egg: -1 or 1, a different order per seed. */
    public int knockSide(long t) {
        int n = knocksLanded(t);
        long h = seed * 0x9E3779B97F4A7C15L + n * 0xC2B2AE3D27D4EB4FL;
        return ((h >>> 33) & 1) == 0 ? -1 : 1;
    }

    /** How far through the hold, 0..1: the egg trembles harder and harder. */
    public static float hold(long t) {
        if (t < HOLD || t >= HIT) return 0f;
        return (t - HOLD) / (float) (HIT - HOLD);
    }

    /** How cracked the shell is, 0..1: a step a knock, all of it at the hit. */
    public static float cracked(long t) {
        if (t >= HIT) return 1f;
        float g = 0f;
        for (long k : KNOCKS) g += ease((t - k) / 120f);
        return 0.92f * g / KNOCKS.length;
    }

    /** The light through the cracks: a colour a knock, each fading into the next; a race in the hold; then the answer. */
    public int lightRgb(long t) {
        if (t >= HIT) return drop.lands.rgb;
        if (t >= HOLD) {
            int step = (int) ((t - HOLD) / RACE_MS);
            // From the last knock's own colour on.
            return CYCLE[(KNOCKS.length - 1 + step) % CYCLE.length].rgb;
        }
        int n = knocksLanded(t);
        if (n == 0) return CYCLE[0].rgb;
        long from = KNOCKS[n - 1], to = n < KNOCKS.length ? KNOCKS[n] : HOLD;
        int a = CYCLE[(n - 1) % CYCLE.length].rgb, b = CYCLE[n % CYCLE.length].rgb;
        float k = ease(((t - from) / (float) (to - from) - 0.66f) / 0.34f);
        return mix(a, b, k);
    }

    /** How brightly the cracks shine, 0..1: dim at first, brighter with every knock and on each one, full in the hold. */
    public float lightStrength(long t) {
        if (t < KNOCKS[0]) return 0f;
        if (t >= HIT) {
            if (drop.ending == Ending.BUST) {
                // It sputters and dies.
                // It sputters and dies: what is left is the cracks, dull.
                float k = (t - HIT) / 420f;
                if (k >= 1f) return DEAD_GLOW;
                boolean on = ((t - HIT) / 45) % 2 == 0;
                return DEAD_GLOW + (1f - k) * (on ? 0.6f : 0.1f);
            }
            return 1f;
        }
        if (t >= HOLD) return 0.85f + 0.15f * (float) Math.sin(t * 0.09);
        float base = 0.3f + 0.42f * knocksLanded(t) / KNOCKS.length;
        return Math.min(1f, base + 0.4f * knock(t));
    }

    /** The scene appearing, 0..1 (a pop). */
    public static float appear(long t) {
        return backOut(Math.min(1f, t / (float) APPEAR));
    }

    // ------------------------------------------------------------------ after the hit

    /**
     * The clock the physical things run on - the shell's pieces, the dust. Real time until the burst; then, for the pets
     * and the dye, {@link #SLOW_RATE} of it for {@link #slow()}, easing back to full speed over the last third.
     */
    public long phys(long t) {
        long b = burst(), slow = slow();
        // The dye's hit stops the clock until its shell bursts; the burst then starts from the hit's own moment.
        if (t <= b) return Math.min(t, HIT);
        long base = HIT;
        if (slow <= 0) return base + (t - b);
        float since = t - b;
        float hold = slow * 0.66f;
        if (since <= hold) return base + Math.round(since * SLOW_RATE);
        float ramp = slow - hold;
        if (since < slow) {
            float u = (since - hold) / ramp;
            // The rate climbs from SLOW_RATE to 1: its integral.
            return base + Math.round(hold * SLOW_RATE + ramp * (SLOW_RATE * u + (1f - SLOW_RATE) * u * u / 2f));
        }
        return base + Math.round(hold * SLOW_RATE + ramp * (SLOW_RATE + (1f - SLOW_RATE) / 2f) + (since - slow));
    }

    /** Whether the whole egg is still there (false once it has burst, or - the dye - become the drop). */
    public boolean whole(long t) {
        return !drop.win() || t < burst();
    }

    /** Whether the shell bursts into pieces: every win but the dye, whose egg becomes the drop. */
    public boolean shatters() {
        return drop.win() && drop.ending != Ending.DYE;
    }

    /** How cracked the shell shows: {@link #cracked} - but the dye's cracks close again once the shell is pearl. */
    public float cracks(long t) {
        if (drop.ending == Ending.DYE && t > D_PEARLED) return 1f - ease((t - D_PEARLED) / (float) (D_SEALED - D_PEARLED));
        return cracked(t);
    }

    /** The dye's pearl going on from the egg over its block and out to the spikes, 0..1. */
    public float pearlWorld(long t) {
        if (drop.ending != Ending.DYE) return 0f;
        return ease((t - D_PEARLED) / (float) (D_WORLD - D_PEARLED));
    }

    /** The dye's egg winding up, 0..1 from {@link #D_RISE} to {@link #D_BURST}: it lifts, spins and brightens with it. */
    public float charge(long t) {
        if (drop.ending != Ending.DYE) return 0f;
        return Math.max(0f, Math.min(1f, (t - D_RISE) / (float) (D_BURST - D_RISE)));
    }

    /** The dye's egg turning about its upright, radians: slow at first, a blur at the end. */
    public float spin(long t) {
        float u = charge(t);
        return (float) (Math.PI * 2 * D_TURNS) * u * u * u;
    }

    /** How far the dye's egg (and then the dye) is off its block. */
    public float lift(long t) {
        return D_LIFT * ease(charge(t) * 1.5f);
    }

    /** The dye's egg drawing in on itself over the last {@link #D_SHRINK} ms, 1 down to 0.15. */
    public float eggScale(long t) {
        if (drop.ending != Ending.DYE) return 1f;
        return 1f - 0.85f * ease((t - (D_BURST - D_SHRINK)) / (float) D_SHRINK);
    }

    /**
     * The block under the egg dropping away, 0..1, once the shell has burst - so the drop, its name and its price stand
     * alone (Diana's block does the same): the words would otherwise lie across it.
     */
    public float blockFall(long t) {
        if (!drop.win()) return 0f;
        long from = burst() + (slow() > 0 ? Math.round(slow() * 0.55f) : 120);
        float k = Math.max(0f, Math.min(1f, (t - from) / 520f));
        return k * k;
    }

    /** The dye's pearl climbing the shell, 0..1, bottom to top. */
    public float pearl(long t) {
        if (drop.ending != Ending.DYE) return 0f;
        return ease((t - D_PEARL) / (float) (D_PEARLED - D_PEARL));
    }

    /** The flash of the burst, 1 as it happens and gone in a quarter of a second. */
    public float flash(long t) {
        if (!drop.win() || t < burst()) return 0f;
        float k = (t - burst()) / (slow() > 0 ? 420f : 240f);
        return k >= 1f ? 0f : (1f - k) * (1f - k);
    }

    /** The drop showing, 0..1 with a small overshoot: from the burst. */
    public float dropPop(long t) {
        if (!drop.win() || t < burst()) return 0f;
        float over = slow() > 0 ? 520f : 380f;
        return backOut(Math.min(1f, (t - burst()) / over));
    }

    /** The black bars, 0..1: the pets and the dye. */
    public float bars(long t) {
        if (drop.ending != Ending.PET && drop.ending != Ending.DYE) return 0f;
        return ease((t - burst() - 150) / 400f) * (1f - ease((t - total() + FADE) / (float) FADE));
    }

    public float nameAlpha(long t) {
        if (!drop.win()) return 0f;
        return ease((t - arrive()) / 150f);
    }

    /** How many letters of the name are stamped. */
    public int letters(long t) {
        if (!drop.win() || t < arrive()) return 0;
        return (int) Math.min(title().length(), (t - arrive()) / LETTER_MS + 1);
    }

    /** When the name is whole. */
    public long named() {
        return arrive() + title().length() * LETTER_MS;
    }

    /** The lines under the name: the odds, "your Nth", the price. */
    public float lineAlpha(long t) {
        if (!drop.win()) return 0f;
        return ease((t - named() - 150) / 300f);
    }

    public long countStart() {
        return named() + 350;
    }

    /** The whole scene: in with a pop (never faded in), out over {@link #FADE}. */
    public float master(long t) {
        if (t < 0 || t >= total()) return 0f;
        return 1f - ease((t - total() + FADE) / (float) FADE);
    }

    /** The dim behind it. */
    public float dim(long t) {
        return 0.8f * ease(t / 250f) * (1f - ease((t - total() + FADE) / (float) FADE));
    }

    // ------------------------------------------------------------------ bits

    public static float ease(float t) {
        t = Math.max(0f, Math.min(1f, t));
        return t * t * (3f - 2f * t);
    }

    /** A pop with a small overshoot; exactly 0 before it starts. */
    public static float backOut(float t) {
        if (t <= 0f) return 0f;
        if (t >= 1f) return 1f;
        float c1 = 1.70158f, c3 = c1 + 1f, u = t - 1f;
        return 1f + c3 * u * u * u + c1 * u * u;
    }

    public static int mix(int a, int b, float t) {
        t = Math.max(0f, Math.min(1f, t));
        int r = Math.round((a >> 16 & 255) * (1 - t) + (b >> 16 & 255) * t);
        int g = Math.round((a >> 8 & 255) * (1 - t) + (b >> 8 & 255) * t);
        int bl = Math.round((a & 255) * (1 - t) + (b & 255) * t);
        return r << 16 | g << 8 | bl;
    }
}
