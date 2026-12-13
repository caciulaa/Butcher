package com.butcher.anim;

/**
 * "The Seraph's Glyph" - the Voidgloom Seraph's animation (Enderman slayer, tier IV only, the user's
 * call, as for Hellion). Pure: everything is a function of time, the drop and a seed, so it can be
 * checked offline.
 *
 * In the fight the Seraph "holds a beacon for 2 seconds then throws it" - the Yang Glyph. Here it is
 * the tell. The Seraph (the vanilla enderman, carrying the beacon exactly as an enderman carries a
 * block) stands between two End Crystals behind a Malevolent Hitshield of 100 hits; every ten hits tick
 * the beam out of the glyph through a fixed cycle of stained-glass colours - black, white, light blue,
 * magenta, purple - each fading into the next and faster and faster, as the Thaw's last strike cycles.
 * At 0 hits it holds the glyph, shaking, while the colours race; then it throws it, and where it lands
 * the beam fires in the colour that is true. <b>Everything before {@link #REVEAL} is the same for every
 * drop</b> (SeraphTest hashes frames and audio). Black is a bust; any other colour is a win, and the
 * colour is the value tier.
 *
 * The rework of 2026-11-08 (the user, after a review of every frame): a shorter build-up so a bust is over in
 * about 4 s, no laser phase, the four cheap drops on the plain ending, the jackpot with solid endermen and
 * end stone that settles, the Eye rebuilt, and the Dragon replaced by "The Seraph's Wings".
 *
 * Only drops worth 500k or more play it (the user's floor, judged on live prices by detection).
 */
public final class SeraphTimeline {

    /** The stained glass over the beacon - vanilla's own beam colours for these dyes. */
    public enum Glass {
        BLACK(0x1D1D21), WHITE(0xF9FFFE), LIGHT_BLUE(0x3AB3DA), MAGENTA(0xC74EBD), PURPLE(0x8932B8);

        public final int rgb;

        Glass(int rgb) {
            this.rgb = rgb;
        }
    }

    /** How a win ends. */
    public enum Ending { BUST, PLAIN, JACKPOT, EYE, WINGS }

    /**
     * What dropped. Odds and prices from the Hypixel SkyBlock wiki (hypixelskyblock.minecraft.wiki) and
     * Coflnet / the bazaar on 2026-10-03: Byzantium Dye 1 in 500,000 (775M), Judgement Core 1 in 1,771
     * (190M), End Stone Idol 1 in 7,085 (43.5M), Exceedingly Rare Ender Artifact Upgrade 1 in 3,542
     * (9.4M), Enchant Rune I 1 in 2,157 (4.9M), Paragon Shard 1 in 400 (2.1M), Summoning Eye 1 in 177
     * (1.55M), Etherwarp Merger 1 in 236 (650k). Chalice (299k), Espresso (150k), Sinful Dice (350k) and
     * the Void Conqueror skin (75k) were under the floor that day; they play only if their price rises past
     * it, and then on the plain ending (the user, 2026-11-08).
     */
    public enum Drop {
        BUST("", 0, Glass.BLACK, Ending.BUST, null, null, null, false, 0),
        ETHERWARP_MERGER("Etherwarp Merger", 0xAA00AA, Glass.WHITE, Ending.PLAIN, "ETHERWARP_MERGER", "ETHERWARP_MERGER", "Etherwarp Merger", true, 236),
        SUMMONING_EYE("Summoning Eye", 0xAA00AA, Glass.LIGHT_BLUE, Ending.PLAIN, "SUMMONING_EYE", "SUMMONING_EYE", "Summoning Eye", true, 177),
        PARAGON("Paragon Shard", 0xFF55FF, Glass.LIGHT_BLUE, Ending.PLAIN, "SHARD_PARAGON", "SHARD_PARAGON", "Paragon Shard", true, 400),
        ENCHANT_RUNE("Enchant Rune I", 0xAAAAAA, Glass.LIGHT_BLUE, Ending.PLAIN, "RUNE_ENCHANT", "ENCHANT_RUNE", "Enchant Rune I", true, 2157),
        BLOOD_CHALICE("Handy Blood Chalice", 0xFFFFFF, Glass.WHITE, Ending.PLAIN, "HANDY_BLOOD_CHALICE", "HANDY_BLOOD_CHALICE", "Handy Blood Chalice", true, 567),
        ESPRESSO("Pocket Espresso Machine", 0xFFFFFF, Glass.WHITE, Ending.PLAIN, "POCKET_ESPRESSO_MACHINE", "POCKET_ESPRESSO_MACHINE", "Pocket Espresso Machine", true, 258),
        SINFUL_DICE("Sinful Dice", 0xAA00AA, Glass.WHITE, Ending.PLAIN, "SINFUL_DICE", "SINFUL_DICE", "Sinful Dice", true, 218),
        VOID_SKIN("Void Conqueror Enderman Skin", 0xAA00AA, Glass.WHITE, Ending.PLAIN, "PET_SKIN_ENDERMAN_SLAYER", "PET_SKIN_ENDERMAN_SLAYER", "Void Conqueror Enderman Skin", true, 604),
        ARTIFACT_UPGRADE("Exceedingly Rare Ender Artifact Upgrade", 0xFFAA00, Glass.MAGENTA, Ending.JACKPOT, "EXCEEDINGLY_RARE_ENDER_ARTIFACT_UPGRADER", "EXCEEDINGLY_RARE_ENDER_ARTIFACT_UPGRADER", "Exceedingly Rare Ender Artifact Upgrade", true, 3542),
        END_STONE_IDOL("End Stone Idol", 0xFFAA00, Glass.MAGENTA, Ending.JACKPOT, "ENDSTONE_IDOL", "ENDSTONE_IDOL", "End Stone Idol", true, 7085),
        JUDGEMENT_CORE("Judgement Core", 0xFFAA00, Glass.PURPLE, Ending.EYE, "JUDGEMENT_CORE", "JUDGEMENT_CORE", "Judgement Core", true, 1771),
        BYZANTIUM_DYE("Byzantium Dye", 0xAA00AA, Glass.PURPLE, Ending.WINGS, "DYE_BYZANTIUM", "DYE_BYZANTIUM", "Byzantium Dye", true, 500_000);

        public final String title;
        public final int colour;
        public final Glass lands;
        public final Ending ending;
        /** The ID its price is looked up by (bazaar product, else Coflnet's tag). */
        public final String priceId;
        /** Its NEU id, for the preview's skin files. */
        public final String id;
        /** A head skin's name (HeadSkins.SLAYER) when {@link #head}, else a vanilla item icon. */
        public final String art;
        public final boolean head;
        /** About one in this many tier IV bosses; 0 for none. */
        public final int oneIn;

        Drop(String title, int colour, Glass lands, Ending ending, String priceId, String id, String art, boolean head, int oneIn) {
            this.title = title;
            this.colour = colour;
            this.lands = lands;
            this.ending = ending;
            this.priceId = priceId;
            this.id = id;
            this.art = art;
            this.head = head;
            this.oneIn = oneIn;
        }

        public boolean win() {
            return this != BUST;
        }
    }

    // ------------------------------------------------------------------ the build-up, ms (the same for every drop)

    /** The Seraph blinks in out of the portal swirl. */
    public static final long TELEPORT_IN = 200;
    /** Everything is in place and the shield starts. */
    public static final long APPEAR = 550;
    /** Ten hits of ten: the first 360 ms, each 14% shorter - slow, then a rush. */
    public static final int HITS = 10;
    public static final long[] STEPS = steps(HITS, APPEAR, 360f, 0.86f);
    /** The last hit's end: 0 hits. It holds the glyph, shaking, while the colours race. */
    public static final long HANG = STEPS[HITS - 1] + Math.round(360f * Math.pow(0.86f, HITS - 1));
    /**
     * The throw. A vanilla enderman never lifts its arms (the user): it holds the glyph in the carry, charging and
     * shaking, from {@link #THROW}; at {@link #RELEASE} it leaves its hands in a high arc and lands at the reveal.
     */
    public static final long THROW = HANG, LIFT_MS = 300, RELEASE = THROW + 720, FLIGHT_MS = 520;
    /** The answer. Nothing before this may depend on the drop. */
    public static final long REVEAL = RELEASE + FLIGHT_MS;
    /** The race of colours from the last hit to the landing: each step shorter, down to {@link #FLICK_MIN}. */
    public static final long[] FLICKS = flicks();
    public static final long FLICK_MIN = 42;
    /** A bust is over by this - back to the next boss (the user: about 4 s in all). */
    public static final long BUST_END = REVEAL + 700;
    /**
     * The heartbeat under the build-up (the user, 2026-11-09: it had no adrenaline): beats coming closer and closer, from
     * a slow thump as the shield starts to a race in the hold, the last one the throw itself. Then nothing while the glyph
     * flies - a held breath - until it lands. Worked out backwards from the release, each gap 18% longer than the next.
     */
    public static final long[] HEARTS = hearts();
    public static final long FADE = 400;
    /** The hits at which the Seraph dodges - teleports to another spot - and where to. */
    public static final int[] DODGE_STEPS = {2, 5, 8};
    public static final float[] DODGE_X = {-11f, 10f, 0f};
    /** The fixed cycle of the stained glass, one colour per hit. */
    public static final Glass[] CYCLE = {Glass.BLACK, Glass.WHITE, Glass.LIGHT_BLUE, Glass.MAGENTA, Glass.PURPLE};

    // ------------------------------------------------------------------ after the reveal

    // The plain win: the glyph's glass bursts (the glyph stays, its beam rising out of it), the Seraph takes the hit and
    // falls (vanilla's death), the crystals blow. Slower than at first (the user, 2026-11-08: too fast, sounds cut off).
    public static final long SHATTER = REVEAL + 200, DEATH = REVEAL + 300, CRYSTALS_BLOW = REVEAL + 700, POOF = REVEAL + 1500;
    // A bust: the black beam sputters out, the Seraph laughs and blinks away, the crystals go dark.
    public static final long B_SPUTTER = REVEAL + 160, B_DEAD = REVEAL + 380, B_LAUGH = REVEAL + 130, B_BLINK = REVEAL + 460;
    // The jackpot: the Seraph blinks out; eight endermen blink in round the beam, stare, are dragged into it; the shock.
    // Slower again (the user, 2026-11-09: the Idol's sound still came too fast): an enderman every 380 ms, not 260.
    public static final long J_VANISH = REVEAL + 600, J_IN = REVEAL + 1000, J_STEP = 380, J_STARE = REVEAL + 4200,
            J_PULL = REVEAL + 4800, J_PULLED = REVEAL + 6000, J_SHOCK = REVEAL + 6100;
    /** The end stone thrown up by the shock falls under this, in world units a second squared. */
    public static final float J_GRAVITY = 160f;
    public static final int J_COUNT = 8;
    // The Judgement Core: "The Eye Opens", rebuilt (the user, 2026-11-08).
    public static final long E_SUCK = REVEAL + 600, E_BURST = REVEAL + 2250, E_POP = 260,
            E_UP = REVEAL + 3800, E_LEFT = REVEAL + 4350, E_RIGHT = REVEAL + 4900, E_CENTRE = REVEAL + 5450,
            E_BLINK = REVEAL + 5850, E_PULSE = REVEAL + 6250, E_PULL = REVEAL + 6650, E_PULLED = REVEAL + 8400,
            E_TRANSFORM = REVEAL + 8600, E_SHOW = REVEAL + 9400;
    /** The core's turn as it becomes the Judgement Core itself: a whole turn, the real head on the far side of it. */
    public static final long E_TURN = 700;
    /** The glass cracking in three steps, and the lids opening in three. */
    public static final long[] E_CRACK = {REVEAL + 1100, REVEAL + 1500, REVEAL + 1850}, E_OPEN = {REVEAL + 2900, REVEAL + 3100, REVEAL + 3300};
    // The Byzantium Dye: "The Seraph's Wings" (the user's pick, 2026-11-08).
    public static final long W_DEEPEN = REVEAL + 300, W_FREEZE = REVEAL + 800, W_RISE = REVEAL + 1200, W_RISEN = REVEAL + 2600,
            W_HALO = REVEAL + 5000, W_FLARE = REVEAL + 5800, W_HUSH = REVEAL + 6400, W_BURST = REVEAL + 6800,
            W_PAINTED = REVEAL + 8800;
    /**
     * The dye's coming (the user, 2026-11-08: more than just appearing): the paint is drawn back in a spiral to a point high
     * in the beam ({@link #W_GATHER}), an orb of it forms and beats three times ({@link #W_ORB}), bursts into the dye
     * spinning ({@link #W_FORM}), and the dye comes down the beam ({@link #W_DROP}).
     */
    public static final long W_GATHER = REVEAL + 7500, W_ORB = REVEAL + 8500, W_FORM = REVEAL + 9800, W_DROP = REVEAL + 10200;
    /** The orb's three beats. */
    public static final long[] W_BEATS = {REVEAL + 8700, REVEAL + 9100, REVEAL + 9500};
    /** The three pairs of wings unfolding, lowest first, each over {@link #W_UNFOLD}. */
    public static final long[] W_PAIR = {REVEAL + 2900, REVEAL + 3600, REVEAL + 4300};
    public static final long W_UNFOLD = 600;
    /** Byzantium, the dye's own purple. */
    public static final int BYZANTIUM = 0x702963;

    private static long[] steps(int n, long start, float first, float ratio) {
        long[] out = new long[n];
        float t = start, d = first;
        for (int i = 0; i < n; i++) {
            out[i] = Math.round(t);
            t += d;
            d *= ratio;
        }
        return out;
    }

    private static long[] hearts() {
        java.util.List<Long> at = new java.util.ArrayList<>();
        float t = RELEASE, gap = 170f;
        while (t > APPEAR + 300) {
            at.add(0, (long) Math.round(t));
            t -= gap;
            gap /= 0.82f;
        }
        long[] out = new long[at.size()];
        for (int i = 0; i < out.length; i++) out[i] = at.get(i);
        return out;
    }

    /** The heartbeat's throb, 1 on each beat and gone in about 200 ms; nothing after the release. */
    public static float pulse(long t) {
        if (t >= REVEAL) return 0f;
        float p = 0f;
        for (long b : HEARTS) if (t >= b) p = Math.max(p, (float) Math.exp(-(t - b) / 75.0));
        return p;
    }

    private static long[] flicks() {
        java.util.List<Long> at = new java.util.ArrayList<>();
        float t = HANG, d = 150f;
        while (t < REVEAL) {
            at.add((long) Math.round(t));
            t += d;
            d = Math.max(FLICK_MIN, d * 0.86f);
        }
        long[] out = new long[at.size()];
        for (int i = 0; i < out.length; i++) out[i] = at.get(i);
        return out;
    }

    private final Drop drop;
    private final long seed;

    public SeraphTimeline(Drop drop, long seed) {
        this.drop = drop;
        this.seed = seed;
    }

    public Drop drop() { return drop; }
    public long seed() { return seed; }
    public Ending ending() { return drop.ending; }

    /** When the drop stands where it is shown, with its name. */
    public long arrive() {
        return switch (drop.ending) {
            case BUST -> BUST_END;
            case PLAIN -> REVEAL + 2000;
            case JACKPOT -> J_SHOCK + 1100;
            case EYE -> E_SHOW + 600;
            case WINGS -> W_DROP + 1400;
        };
    }

    public long total() {
        return switch (drop.ending) {
            case BUST -> BUST_END;
            case PLAIN -> arrive() + 4000;
            case JACKPOT -> arrive() + 5000;
            case EYE -> arrive() + 5000;
            case WINGS -> arrive() + 6200;
        };
    }

    // ------------------------------------------------------------------ the build-up (the same for every drop)

    /** Which hit {@code t} is in, -1 before the shield starts. */
    public static int step(long t) {
        int k = -1;
        for (int i = 0; i < STEPS.length; i++) if (t >= STEPS[i]) k = i;
        return k;
    }

    /** The hits left on the shield, as its nametag shows them: 100, down 10 a hit. */
    public static int hitsLeft(long t) {
        return Math.max(0, 100 - 10 * (step(t) + 1));
    }

    /** A flash on each hit, 1 at the hit and gone in about 200 ms. */
    public static float hit(long t) {
        int k = step(t);
        if (k < 0 || t >= HANG + 150) return 0f;
        return (float) Math.exp(-(t - STEPS[k]) / 90.0);
    }

    /** Which step of the last race of colours {@code t} is in, -1 outside it. */
    public static int flick(long t) {
        if (t < HANG || t >= REVEAL) return -1;
        int k = 0;
        for (int i = 0; i < FLICKS.length; i++) if (t >= FLICKS[i]) k = i;
        return k;
    }

    /** The glass now: the fixed cycle (a colour a hit, then the race), then the answer. */
    public Glass glass(long t) {
        if (t >= REVEAL) return drop.lands;
        int f = flick(t);
        if (f >= 0) return CYCLE[(HITS + f) % CYCLE.length];
        return CYCLE[Math.max(0, step(t)) % CYCLE.length];
    }

    /** The colour of the moment, each step fading into the next over its last third (the Thaw's cycle); the answer after. */
    public int glassRgb(long t) {
        if (t >= REVEAL) return drop.lands.rgb;
        long from, to;
        int idx;
        int f = flick(t);
        if (f >= 0) {
            idx = HITS + f;
            from = FLICKS[f];
            to = f + 1 < FLICKS.length ? FLICKS[f + 1] : REVEAL;
        } else {
            int k = step(t);
            if (k < 0) return CYCLE[0].rgb;
            idx = k;
            from = STEPS[k];
            to = k + 1 < STEPS.length ? STEPS[k + 1] : HANG;
        }
        float span = Math.max(1f, to - from), into = (t - from) / span;
        int now = CYCLE[idx % CYCLE.length].rgb, next = CYCLE[(idx + 1) % CYCLE.length].rgb;
        // The very last step before the landing does not fade: the truth replaces it.
        if (f >= 0 && f == FLICKS.length - 1) return now;
        float k = ease((into - 0.66f) / 0.34f);
        return mix(now, next, k);
    }

    /** Where the Seraph stands (world x) - it dodges on three fixed hits; a blink is instant. */
    public static float seraphX(long t) {
        float x = 0f;
        for (int i = 0; i < DODGE_STEPS.length; i++) if (t >= STEPS[DODGE_STEPS[i]]) x = DODGE_X[i];
        return x;
    }

    /** How angry it looks, 0..1: the jaw drops from the sixth hit on, and wide open in the hold. */
    public static float creepy(long t) {
        if (t < STEPS[5]) return 0f;
        if (t < HANG) return 0.6f * ease((t - STEPS[5]) / 250f);
        return 0.6f + 0.4f * ease((t - HANG) / 150f);
    }

    /**
     * The throw: 0 before {@link #THROW}; holding and charging to {@link #RELEASE} (0..0.5), then the glyph in flight
     * until it lands at the reveal (0.5..1). The same on every run.
     */
    public static float throwK(long t) {
        if (t < THROW) return 0f;
        if (t < RELEASE) return 0.5f * (t - THROW) / (float) (RELEASE - THROW);
        if (t < REVEAL) return 0.5f + 0.5f * (t - RELEASE) / (float) (REVEAL - RELEASE);
        return 1f;
    }

    /** The scene appearing: 0..1. */
    public static float appear(long t) {
        return ease(t / 400f);
    }

    /**
     * How far the void has crept in from the screen's edges, 0..1 (the Thaw's frost): a little as the scene opens, a step
     * with each hit, the rest through the hold. The same on every run.
     */
    public static float creep(long t) {
        float g = 0.1f * ease(t / 500f);
        for (int i = 0; i < STEPS.length; i++) g += 0.075f * ease((t - STEPS[i]) / 160f);
        g += 0.12f * ease((t - HANG) / (float) (RELEASE - HANG));
        // The flight: it closes in hard, a held breath; and every heartbeat pushes it in a little - tunnel vision.
        g += 0.12f * ease((t - RELEASE) / (float) (REVEAL - RELEASE));
        g += 0.025f * pulse(t);
        return Math.min(1f, g);
    }

    /** The newest creep catches the hit's colour, fading after each hit; it throbs with the heartbeat, and burns in flight. */
    public static float creepGlint(long t) {
        if (t >= REVEAL) return 0f;
        if (t >= RELEASE) return 0.9f;
        float beat = pulse(t);
        if (t >= HANG) return 0.45f + 0.5f * beat;
        int k = step(t);
        float hitGlint = k < 0 ? 0f : (float) Math.exp(-(t - STEPS[k]) / 260.0);
        return Math.max(hitGlint, 0.4f * beat);
    }

    // ------------------------------------------------------------------ after the reveal

    /**
     * The clock the physical things run on - the beams' scroll, the crystals' spin, the particles. The same as
     * {@code t}, but the Eye stops it dead when the beam is sucked back in, the Wings from the freeze until he bursts,
     * and the jackpot's shock holds it for an instant.
     */
    public long phys(long t) {
        if (drop.ending == Ending.EYE && t >= E_SUCK) return E_SUCK;
        if (drop.ending == Ending.WINGS && t >= W_FREEZE) return t < W_BURST ? W_FREEZE : W_FREEZE + (t - W_BURST);
        if (drop.ending == Ending.JACKPOT && t >= J_SHOCK) {
            if (t < J_SHOCK + 120) return J_SHOCK;
            return t - 120;
        }
        return t;
    }

    /** A bust's ending: 0..1 from the reveal to its end, -1 before the reveal or on a win. */
    public float bust(long t) {
        if (drop.win() || t < REVEAL) return -1f;
        return Math.min(1f, (t - REVEAL) / (float) (BUST_END - REVEAL));
    }

    /** How tall the beam stands, 0..1 of its full reach: a bust's sputters and dies, the Eye's is sucked back in. */
    public float beam(long t) {
        if (t < REVEAL) return 0f;
        float up = ease((t - REVEAL) / 140f);
        if (!drop.win()) {
            // Up, two stutters, gone.
            if (t >= B_DEAD) return 0f;
            if (t >= B_SPUTTER) {
                long s = t - B_SPUTTER;
                boolean on = s < 50 || (s >= 110 && s < 150) || (s >= 200 && s < 225);
                return on ? 0.55f - s / 600f : 0f;
            }
            return up * 0.8f;
        }
        if (drop.ending == Ending.EYE) return up * (1f - ease((t - E_SUCK) / 260f));
        // The Wings: the light goes into him as he rises (it stood in front of him), and comes back when he bursts.
        if (drop.ending == Ending.WINGS) return t < W_BURST ? up * (1f - ease((t - W_RISE) / 500f)) : ease((t - W_BURST) / 250f);
        return up;
    }

    /** The beam's swell as it fires: 1 + a burst. */
    public float beamWidth(long t) {
        if (t < REVEAL) return 1f;
        float k = (t - REVEAL) / 1000f;
        float burst = drop.win() ? 1.2f * (float) Math.exp(-k * 3.5f) * Math.min(1f, k * 12f) : 0f;
        float jackpot = drop.ending == Ending.JACKPOT && t >= J_SHOCK ? 0.8f * (float) Math.exp(-(t - J_SHOCK) / 400.0) : 0f;
        return 1f + burst + jackpot + (drop.win() ? 0.4f : 0f);
    }

    /**
     * Whether the beacon still stands: the beam always rises out of it (the user, 2026-11-08: a beam over the spot where
     * the glyph had shattered came out of nowhere). Only the Eye's bursts, into the core.
     */
    public boolean beaconStands(long t) {
        if (drop.ending == Ending.EYE) return t < E_BURST;
        return true;
    }

    /** The Seraph's death fall, 0..1 (vanilla: the square root of the death clock, 90 degrees); -1 if not dying. */
    public float death(long t) {
        if (drop.ending != Ending.PLAIN || t < DEATH) return -1f;
        return Math.min(1f, (float) Math.sqrt(Math.max(0f, (t - DEATH) / 1000f * 1.6f)));
    }

    /** Whether the Seraph is still drawn at all. */
    public boolean seraphShown(long t) {
        if (t < TELEPORT_IN) return false;
        if (t < REVEAL) return true;
        return switch (drop.ending) {
            case BUST -> t < B_BLINK;
            case JACKPOT -> t < J_VANISH;
            case EYE -> t < E_PULLED;
            case WINGS -> t < W_BURST;
            default -> t < POOF;
        };
    }

    /** The crystals blowing up: 0..1, -1 before (with the jackpot's shock; never on the Eye, which takes them whole, or the Wings). */
    public float crystalsBlow(long t) {
        if (!drop.win() || drop.ending == Ending.EYE || drop.ending == Ending.WINGS) return -1f;
        long at = drop.ending == Ending.JACKPOT ? J_SHOCK : CRYSTALS_BLOW;
        if (t < at) return -1f;
        return Math.min(1f, (t - at) / 650f);
    }

    /** A bust's crystals going dark, 0..1, -1 before. */
    public float crystalsDim(long t) {
        if (drop.win() || t < REVEAL + 200) return -1f;
        return Math.min(1f, (t - REVEAL - 200) / 450f);
    }

    /** The drop coming up out of the beam, 0..1 (plain and jackpot; the Eye and the Wings bring it their own way). */
    public float itemRise(long t) {
        if (!drop.win()) return 0f;
        long from;
        switch (drop.ending) {
            case PLAIN -> from = REVEAL + 700;
            case JACKPOT -> from = J_SHOCK + 200;
            default -> {
                return 0f;
            }
        }
        if (t < from) return 0f;
        return backOut(Math.min(1f, (t - from) / (float) (arrive() - from)));
    }

    /** The camera's ease towards the drop once it has landed, 0..1 (a win only). */
    public float pan(long t) {
        if (!drop.win() || t < REVEAL) return 0f;
        return ease((t - REVEAL - 300) / 900f);
    }

    public float nameAlpha(long t) {
        return drop.win() ? ease((t - arrive() - 50) / 250f) : 0f;
    }

    public float lineAlpha(long t) {
        return drop.win() ? ease((t - arrive() - 400) / 300f) : 0f;
    }

    /** "PRAY TO RNGESUS DROP!" (or the drop line's own word) on the jackpots, the Eye and the Wings. */
    public boolean banner() {
        return drop.ending == Ending.JACKPOT || drop.ending == Ending.EYE || drop.ending == Ending.WINGS;
    }

    public float bannerStamp(long t) {
        if (!banner() || t < arrive() - 150) return 0f;
        return Math.min(1f, (t - arrive() + 150) / 180f);
    }

    /** How many letters of the name are stamped: every win spells it out (Hellion's and the Thaw's showcase). */
    public int letters(long t) {
        if (!drop.win()) return 0;
        return Math.max(0, (int) ((t - arrive() - 50) / (banner() ? 45 : 30)) + 1);
    }

    /** The letterbox bars of the Eye and the Wings (the Thaw's special endings), 0..1. */
    public float bars(long t) {
        long from = drop.ending == Ending.EYE ? E_SUCK : drop.ending == Ending.WINGS ? W_FREEZE : -1;
        if (from < 0 || t < from) return 0f;
        return ease((t - from) / 350f) * (1f - ease((t - (total() - FADE - 200)) / 400f));
    }

    /** When the price starts counting up. */
    public long countStart() {
        return arrive() + 650;
    }

    public static final long COUNT_MS = 1000;
    private long price = -1;

    public long price() { return price; }

    public void price(long coins) { this.price = coins; }

    private String priceSource;

    /** The price and where it came from ("bazaar instant sell", "lowest BIN"), shown small under it (the review, A6). */
    public void price(long coins, String source) {
        this.price = coins;
        this.priceSource = source;
    }

    public String priceSource() { return priceSource; }

    // ---- the jackpot

    /** When enderman {@code k} blinks in round the beam. */
    public static long jIn(int k) {
        return J_IN + k * J_STEP;
    }

    /**
     * The end stone the shock throws up: twelve of {dx, dz, half, vx, vz, vy, spin x, spin y}, round the beam (dx, dz from
     * it) and never in front of it. Here, not in the scene, so the sound lands each thud when its stone does.
     */
    public static float[][] jStones(long seed) {
        java.util.Random r = new java.util.Random(seed * 29 + 3);
        float[][] out = new float[12][];
        for (int i = 0; i < out.length; i++) {
            double ang;
            float dist, dx, dz;
            // Out to the sides, never in front of the beam or under the words.
            do {
                ang = r.nextDouble() * Math.PI * 2;
                dist = 16f + r.nextFloat() * 22f;
                dx = (float) Math.cos(ang) * dist * 1.4f;
                dz = (float) Math.sin(ang) * dist * 0.8f;
            } while (Math.sin(ang) > 0.55 || Math.abs(dx) < 15f);
            float half = 1.8f + r.nextFloat() * 1.8f;
            float out2 = 6f + r.nextFloat() * 16f;
            out[i] = new float[]{dx, dz, half, (float) Math.cos(ang) * out2, (float) Math.sin(ang) * out2 * 0.6f, 55f + r.nextFloat() * 40f,
                    (r.nextFloat() - 0.5f) * 9f, (r.nextFloat() - 0.5f) * 9f};
        }
        return out;
    }

    /** Seconds from the shock until stone {@code s} first hits the ground (it starts half sunk, its centre at feet - half). */
    public static float jStoneLands(float[] s) {
        float half = s[2], vy = s[5];
        return (vy + (float) Math.sqrt(vy * vy + 2 * J_GRAVITY * (-2f * half))) / J_GRAVITY;
    }

    /** The endermen dragged into the beam, 0..1, -1 before. */
    public float jPull(long t) {
        if (drop.ending != Ending.JACKPOT || t < J_PULL) return -1f;
        return Math.min(1f, (t - J_PULL) / (float) (J_PULLED - J_PULL));
    }

    // ---- the Eye (the Judgement Core)

    /** How many of the glass's three cracks are showing (0..3). */
    public int eyeCracks(long t) {
        if (drop.ending != Ending.EYE) return 0;
        int n = 0;
        for (long c : E_CRACK) if (t >= c) n++;
        return n;
    }

    /** The core popping out of the burst glass, 0..1 (overshoots a little). */
    public float eyeForm(long t) {
        if (drop.ending != Ending.EYE || t < E_BURST) return 0f;
        return backOut(Math.min(1f, (t - E_BURST) / (float) E_POP));
    }

    /** The lids: 0 shut, 1 a slit, 2 half, 3 open; a blink shuts them for a moment. */
    public int eyeLids(long t) {
        if (drop.ending != Ending.EYE || t < E_OPEN[0]) return 0;
        if (t >= E_BLINK && t < E_BLINK + 160) return t < E_BLINK + 50 || t >= E_BLINK + 110 ? 1 : 0;
        int n = 0;
        for (long o : E_OPEN) if (t >= o) n++;
        return n;
    }

    /** The core's whole turn as it becomes the Judgement Core itself, 0..1 (the real head from halfway round). */
    public float eyeTransform(long t) {
        if (drop.ending != Ending.EYE || t < E_TRANSFORM) return 0f;
        return ease((t - E_TRANSFORM) / (float) E_TURN);
    }

    /**
     * Where the eye looks, texels {dx, dy} (y down): up at the Seraph behind it, at each crystal, then straight out at you;
     * {0, 0} before. The whole core turns a little with each glance (SeraphScene), so it reads at any size.
     */
    public int[] eyeLook(long t) {
        if (drop.ending != Ending.EYE || t < E_UP) return new int[]{0, 0};
        if (t < E_LEFT) return new int[]{0, -1};
        if (t < E_RIGHT) return new int[]{-1, 0};
        if (t < E_CENTRE) return new int[]{1, 0};
        return new int[]{0, 0};
    }

    /**
     * The core's own turn, {yaw, pitch} degrees: a little with each glance; a whole turn as it transforms; and in the
     * showcase it swings well round each way, so every side of it is seen (the user, 2026-11-08).
     */
    public float[] eyeTurn(long t) {
        if (drop.ending != Ending.EYE || t < E_UP - 120) return new float[]{0f, 0f};
        if (t >= E_TRANSFORM) {
            float spin = 360f * eyeTransform(t);
            float show = ease((t - E_SHOW) / 600f);
            float s = (t - E_SHOW) / 1300f;
            return new float[]{spin + show * 42f * (float) Math.sin(s), show * 10f * (float) Math.sin(s * 0.7f + 1f)};
        }
        float[][] at = {{0f, 0f}, {0f, 14f}, {-18f, 0f}, {18f, 0f}, {0f, 0f}};
        long[] when = {E_UP - 120, E_LEFT - 120, E_RIGHT - 120, E_CENTRE - 120};
        float yaw = 0f, pitch = 0f;
        for (int i = 0; i < when.length; i++) {
            float k = ease((t - when[i]) / 160f);
            yaw += (at[i + 1][0] - at[i][0]) * k;
            pitch += (at[i + 1][1] - at[i][1]) * k;
        }
        return new float[]{yaw, pitch};
    }

    /** The heavy pulse as it stares, 0..1 decaying; again every 1.6 s in the showcase. */
    public float eyePulse(long t) {
        if (drop.ending != Ending.EYE || t < E_PULSE) return 0f;
        float p = (float) Math.exp(-(t - E_PULSE) / 260.0);
        if (t >= E_SHOW) p = Math.max(p, (float) Math.exp(-((t - E_SHOW) % 1600) / 300.0) * 0.6f);
        return p;
    }

    /**
     * Part {@code i} of {@code n} pulled into the pupil, 0..1: each comes away in turn - the Seraph's limbs, head and
     * body, then the crystals, then the pillars block by block - and spirals in.
     */
    public float eyePull(long t, int i, int n) {
        if (drop.ending != Ending.EYE || t < E_PULL) return 0f;
        float span = E_PULLED - E_PULL - 650f;
        long from = E_PULL + Math.round(span * i / Math.max(1f, n));
        return Math.min(1f, Math.max(0f, (t - from) / 650f));
    }

    /** The core moving to its showcase, 0..1. */
    public float eyeShow(long t) {
        if (drop.ending != Ending.EYE || t < E_SHOW) return 0f;
        return ease((t - E_SHOW) / 500f);
    }

    // ---- the Wings (the Byzantium Dye)

    /** The beam deepening from purple to Byzantium, 0..1. */
    public float deepen(long t) {
        if (drop.ending != Ending.WINGS || t < W_DEEPEN) return 0f;
        return ease((t - W_DEEPEN) / 400f);
    }

    /** How grey the stopped world is, 0..1; the paint brings its colour back. */
    public float grey(long t) {
        if (drop.ending != Ending.WINGS || t < W_FREEZE) return 0f;
        return ease((t - W_FREEZE) / 450f);
    }

    /** How high he has risen off the ground, 0..1. */
    public float rise(long t) {
        if (drop.ending != Ending.WINGS || t < W_RISE) return 0f;
        return ease((t - W_RISE) / (float) (W_RISEN - W_RISE));
    }

    /** Wing pair {@code p} (0 lowest) unfolding, 0..1 (a little overshoot, then held). */
    public float wing(long t, int p) {
        if (drop.ending != Ending.WINGS || t < W_PAIR[p]) return 0f;
        return backOut(Math.min(1f, (t - W_PAIR[p]) / (float) W_UNFOLD));
    }

    /** The halo's glyphs appearing one by one (0..8). */
    public float halo(long t) {
        if (drop.ending != Ending.WINGS || t < W_HALO) return 0f;
        return Math.min(8f, (t - W_HALO) / 70f);
    }

    /** The flare before he bursts: 0..1, white-hot at the hush. */
    public float flare(long t) {
        if (drop.ending != Ending.WINGS || t < W_FLARE) return 0f;
        return ease((t - W_FLARE) / (float) (W_BURST - W_FLARE));
    }

    /** The paint spreading over the stopped world after the burst, 0..1. */
    public float paint(long t) {
        if (drop.ending != Ending.WINGS || t < W_BURST) return 0f;
        return ease((t - W_BURST) / (float) (W_PAINTED - W_BURST));
    }

    /** The dye coming down the beam, 0..1. */
    public float dyeDrop(long t) {
        if (drop.ending != Ending.WINGS || t < W_DROP) return 0f;
        return ease((t - W_DROP) / (float) (arrive() - W_DROP));
    }

    /** The paint drawn back in to the orb's spot, 0..1. */
    public float gather(long t) {
        if (drop.ending != Ending.WINGS || t < W_GATHER) return 0f;
        return Math.min(1f, (t - W_GATHER) / (float) (W_ORB - W_GATHER));
    }

    /** The orb: 0 before it forms, swelling to 1, with a beat on each of {@link #W_BEATS}; gone once the dye bursts out of it. */
    public float orb(long t) {
        if (drop.ending != Ending.WINGS || t < W_ORB || t >= W_FORM + 120) return 0f;
        float k = ease((t - W_ORB) / 400f);
        for (long b : W_BEATS) if (t >= b) k += 0.35f * (float) Math.exp(-(t - b) / 140.0);
        if (t >= W_FORM) k *= 1f + 2f * (t - W_FORM) / 120f;
        return k;
    }

    /** The dye bursting out of the orb: 0 before, growing in a spin to 1. */
    public float dyeForm(long t) {
        if (drop.ending != Ending.WINGS || t < W_FORM) return 0f;
        return backOut(Math.min(1f, (t - W_FORM) / 350f));
    }

    // ---- everything

    public float master(long t) {
        return ease(t / 200f) * (1f - ease((t - (total() - FADE)) / (float) FADE));
    }

    public float dim(long t) {
        return 0.8f * ease(t / 250f) * (1f - ease((t - (total() - FADE)) / (float) FADE));
    }

    public static float ease(float t) {
        t = Math.max(0f, Math.min(1f, t));
        return t * t * (3f - 2f * t);
    }

    public static float backOut(float t) {
        if (t <= 0f) return 0f;
        t = Math.min(1f, t);
        float c = 1.6f, u = t - 1f;
        return 1f + (c + 1f) * u * u * u + c * u * u;
    }

    static int mix(int a, int b, float t) {
        t = Math.max(0f, Math.min(1f, t));
        int r = Math.round(((a >> 16) & 255) * (1 - t) + ((b >> 16) & 255) * t);
        int g = Math.round(((a >> 8) & 255) * (1 - t) + ((b >> 8) & 255) * t);
        int bl = Math.round((a & 255) * (1 - t) + (b & 255) * t);
        return (r << 16) | (g << 8) | bl;
    }
}
