package com.butcher.skymaxx.config;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;

import java.io.File;
import java.io.FileReader;
import java.io.FileWriter;
import java.io.Reader;
import java.io.Writer;
import java.lang.reflect.Field;
import java.lang.reflect.Modifier;

/**
 * Every knob the animation exposes, serialised to {@code config/skymaxx/config.json}.
 *
 * <p>Fields are public and flat on purpose: the settings screen and the reload both reflect over
 * them, so adding a tunable here makes it editable in game with no extra wiring.
 *
 * <p>The block of constants at the top is the opposite: things that used to be adjustable and are
 * now fixed. They live here rather than scattered through the renderer so there is one list of what
 * the animation has decided for itself, and none of them appear in the settings screen.
 */
public class TikiConfig {

    // ------------------------------------------------------------ locked in
    // Adjustable once, fixed now. Changing any of these changes what the animation *is* rather than
    // how it is tuned, so they are not offered.

    /**
     * Amplitude of the high frequency judder layered over the turn, in degrees. 0.5 until 2026-09-17:
     * with the fight rocking smoothly, the buzz at full strength read as noise on top of it.
     */
    public static final float JUDDER_DEGREES = 0.3F;

    /** Backslip multiplier. At 3 the totem fights the turn as hard as the profiles allow. */
    public static final float RESISTANCE_SCALE = 3.0F;

    /**
     * How far below the totem the camera sits, in degrees.
     *
     * <p>Eight degrees of looking up, and it never changes - not between masks, not between a mask
     * that is turning and one that is standing still. A resting mask is the same solid object seen
     * from the same place as a turning one; its underside is in view the whole time, which is what
     * stops the totem reading as a flat picture that suddenly becomes a rotating skull.
     */
    public static final float CAMERA_PITCH = 8.0F;

    /**
     * Gap between stacked masks, as a fraction of one mask height.
     *
     * <p>Zero, and no longer adjustable. The masks are carved out of one trunk, so they sit directly
     * on each other; tiers are spaced by the head box rather than the hat layer around it, which is
     * what actually puts them flush. See {@code TikiModel.coreHeight}.
     */
    public static final float MASK_GAP = 0.0F;

    /** Height of one mask as a fraction of the screen, while the camera is holding on it. */
    public static final float MASK_SCREEN_FRACTION = 0.455F;

    /** Height of the whole totem as a fraction of the screen, once the camera pulls back on a win. */
    public static final float TOTEM_SCREEN_FRACTION = 0.90F;

    /** A Wiki Tiki's health at full, per the wiki. The top of its hide-and-mute slider. */
    public static final double TIKI_MAX_HEALTH = 75_000_000.0D;

    /** A Titanoboa's health at full, per the wiki. The top of its hide-and-mute slider. */
    public static final double TITANOBOA_MAX_HEALTH = 45_000_000.0D;

    /**
     * Bumped when a redesign changes what a default means.
     *
     * <p>A saved file always wins over a default, which is right for something the player chose and
     * wrong for something that was only ever the old shape of the animation. See {@link #migrate}.
     */
    public static final int CURRENT_VERSION = 8;

    public int configVersion = CURRENT_VERSION;

    // ---------------------------------------------------------------- master

    /** Whether a Wiki Tiki kill runs the totem. */
    public boolean tikiEnabled = true;

    /** Only run while we are on Hypixel. */
    public boolean requireSkyblock = true;

    // ------------------------------------------------------------- detection
    // Not shown in the settings screen: these are for rescuing detection by hand if Hypixel ever
    // renames something, not for tuning.

    /** Substring searched for in sea creature nametags. */
    public String creatureName = "Wiki Tiki";

    /**
     * Comma separated substrings that disqualify a match. The Wiki Tiki periodically summons
     * "Wiki Tiki Laser Totem" adds, whose names contain the creature name, so without this the
     * animation fires on every totem you break.
     */
    public String excludeNames = "Laser Totem";

    /**
     * What the game says, only to you, when you fish up a Wiki Tiki.
     *
     * <p>This is what makes a Wiki Tiki yours: a nametag that surfaces right after this line is the
     * one you caught, and a reveal only plays for a creature you caught or loot shared. Matched against
     * the <b>whole</b> line, ignoring case, spacing and punctuation - so the line has to be this and
     * nothing else. Anybody pasting it into chat sends it with their name and a colon in front, and
     * that is not the line. The wording is the one SkyHanni's sea creature list carries.
     */
    public String tikiCatchMessage =
            "The water bubbles and froths. A massive form emerges- you have disturbed the Wiki Tiki! You shall pay the price.";

    /**
     * What the game says when you get loot from a creature somebody else killed - the other way a
     * creature counts as yours. Arrives on the tick it dies. Shared by both creatures.
     */
    public String lootShareMessage = "LOOT SHARE You received loot for assisting";

    /**
     * The item names looked for in your inventory, one field per prize.
     *
     * <p>A drop is recognised by the item arriving in your own inventory (or sack) right after one
     * of these creatures died next to you - never by a chat line, which could be anybody's. See
     * {@code InventoryWatch}.
     *
     * <p><b>Matching ignores case, punctuation and spacing entirely</b>, so {@code Bobbin' Scriptures}
     * here matches {@code Bobbin Scriptures}, {@code bobbin’ scriptures} and anything else that
     * reduces to the same letters. That is not laziness: the apostrophe in the real item name is
     * exactly the kind of character that arrives as a different codepoint than the one you typed, and
     * a name that is one character out fails silently and forever. An entry also matches the SkyBlock
     * item id squashed the same way, so {@code TITANOBOA_SHED} works as well as the name.
     *
     * <p>Each field takes a <b>comma separated list</b>, so an item that gets renamed can be caught
     * without a rebuild. A blank field matches nothing rather than everything, and if an item somehow
     * names two of these the better prize wins. See {@code DropLines}.
     *
     * <ul>
     *   <li>A <b>Troubled Bubble</b> and an <b>Aquamarine Dye</b> take the fourth mask, the same as a
     *       Tiki Mask does. The dye also lights the halo in its own colour.</li>
     *   <li>A <b>Bobbin' Scriptures</b> takes the <em>third</em>, and the run ends there.</li>
     * </ul>
     */
    public String dropItemName = "Tiki Mask";

    public String bubbleItemName = "Troubled Bubble";

    public String aquamarineItemName = "Aquamarine Dye";

    public String bobbinItemName = "Bobbin' Scriptures";

    /** How far away (blocks) a dying creature still counts as ours. */
    public double killRadius = 32.0D;

    /**
     * "Only My Wiki Tikis" (named so 2026-09-22): only Wiki Tikis you fished up yourself, none you only
     * loot shared (asked for 2026-09-21).
     *
     * <p>A Wiki Tiki is yours for this when the game's own catch message named it to you - see
     * {@link #tikiCatchMessage}. With this on, anybody else's Wiki Tiki is left alone completely: it
     * never claims the screen or the sound ahead of its death, and its death plays nothing, even when
     * you loot shared it.
     */
    public boolean tikiOwnCatchesOnly = false;

    // ------------------------------------------------------------- Titanoboa
    // The second creature: a chamber of bullets and a rifle. Everything here is the same kind of
    // thing as the block above, and it is separate rather than shared because the two creatures are
    // not interchangeable - different health, different adds, different drop tables.

    /** Whether killing a Titanoboa runs the rifle. Separately switchable from the totem. */
    public boolean titanoboaEnabled = true;

    /** Substring searched for in sea creature nametags. */
    public String titanoboaName = "Titanoboa";

    /**
     * Names that disqualify a Titanoboa match. Empty, because it summons nothing whose name contains
     * its own - the field exists so a future add can be excluded without waiting for a build.
     */
    public String titanoboaExcludeNames = "";

    /** What the game says, only to you, when you fish up a Titanoboa. See {@link #tikiCatchMessage}. */
    public String titanoboaCatchMessage =
            "A massive Titanoboa surfaces. Its body stretches as far as the eye can see.";

    /** "Only My Titanoboas": only Titanoboas you fished up yourself. See {@link #tikiOwnCatchesOnly}. */
    public boolean titanoboaOwnCatchesOnly = false;

    /**
     * Health left on a Titanoboa at which the screen and the sound are claimed.
     *
     * <p>Five million off a creature with forty-five, so the last ninth of the fight. Absolute rather
     * than a fraction for the reason {@link #muteFromHealth} gives.
     */
    public double titanoboaMuteFromHealth = 5_000_000.0D;

    /**
     * The Titanoboa's own drops, matched exactly the way the totem's are. The Bobbin' Scriptures and
     * the Aquamarine Dye it shares with the Wiki Tiki are read from the fields above.
     *
     * <p><b>{@code Condensed Lily Pad} is not {@code Enchanted Lily Pad}</b>, which it drops several
     * of on every kill. Matching is on the whole name, so the common one cannot fire the rare one. A
     * Condensed Lily Pad goes into a Large Enchanted Fishing Sack when you own one, and is read from
     * the sack report instead.
     */
    public String lilyPadItemName = "Condensed Lily Pad";

    public String shedItemName = "Titanoboa Shed";

    public String snakeEyesItemName = "Snake Eyes";

    /**
     * How fast the run plays, 1 as written. Only the pacing: the odds are fixed in {@code BoaOdds}
     * and are not offered anywhere. Up to 2 (200%) since 2026-09-22; it stopped at 1.6 before.
     */
    public float boaPace = 1.0F;

    /** The top of the Titanoboa's Speed slider. */
    public static final float BOA_PACE_MAX = 2.0F;

    /**
     * The three parts of the run, each a multiplier on top of {@link #boaPace}.
     *
     * <p>One speed for the whole thing was the wrong knob. The chamber filling, the shooting and the
     * reveal are not worth the same amount of anybody's time, and wanting through the loading
     * quickly says nothing at all about wanting through the reveal quickly - so they move apart.
     * Higher is faster, the same way the master is.
     */
    public float boaLoadPace = 1.0F;

    /** The aim, the shot and where it landed. */
    public float boaShotPace = 1.0F;

    /** The fourth segment opening, the head, the item, and the two ways a run can end badly. */
    public float boaRevealPace = 1.0F;

    /** How far the world behind the chamber and the rifle is darkened. The totem has its own. */
    public float boaScrimStrength = 0.82F;

    /**
     * "Gameplay during Animation": the game itself, very small, in a corner while the Titanoboa run
     * has the screen - so you can see where you are and move about. The HUD stays hidden and the game
     * stays silent, so it gives nothing away. Off unless switched on.
     */
    public boolean boaGameplayView = false;

    /**
     * Which corner the gameplay view sits in: TOP_LEFT, BOTTOM_LEFT or TOP_RIGHT. Never the bottom
     * right, where the ammunition counter is.
     */
    public String boaGameplayCorner = "TOP_LEFT";

    // ------------------------------------------------------- before the kill
    // The switch is in the General tab; the number is here, because it is a fact about the creature
    // rather than a taste.

    // The screen is always claimed from before the kill. It was a switch for a while and it should
    // not have been: turning it off does not make the mod quieter, it makes the reveal wrong. A kill
    // is inferred from a nametag going out, which is at best a tick after the creature died, and by
    // then the death sound, the drop sound, the pickup and every other mod's popup are already in the
    // air. A fifth of a second of a drop sound says what the reveal is going to say a minute before
    // it says it, and there is no recovering from that - so it is not offered.

    /**
     * Health left on a Wiki Tiki at which the screen and the sound are claimed, as an absolute
     * number off its nameplate.
     *
     * <p>Five million, which on this creature is the closing stretch of the fight. An absolute figure
     * rather than a fraction because that is what the tag actually carries: a SkyBlock boss nameplate
     * often shows only what is left, with no maximum to divide by, so a percentage has nothing to be
     * a percentage of.
     *
     * <p>Nothing whose maximum health is known to be below this can ever arm it, which together with
     * {@link #excludeNames} is what keeps the Laser Totem adds out of it - they are excluded by name
     * first, and could not qualify on health even if they were not.
     */
    public double muteFromHealth = 5_000_000.0D;

    /**
     * How long Minecraft's sounds are held back while a Wiki Tiki or a Titanoboa is in range, in
     * milliseconds. 0 turns it off.
     *
     * <p>The drop sound is played on the tick of the kill, before the kill can be noticed, so a sound
     * heard next to one of these waits this long first - and is thrown away if a reveal has started
     * by then. Long enough to cover noticing the kill, short enough that the fight still sounds
     * right. See {@code SoundHold}.
     */
    public int soundHoldMs = 300;

    // --------------------------------------------------------------- timings

    /**
     * How long each mask takes to turn, in seconds, bottom of the totem to top.
     *
     * <p>One slider per mask. They default to an escalation rather than to four identical numbers,
     * because a final reel that takes longer than the ones before it is the oldest anticipation
     * device on a slot floor - and it gives nothing away, since the length of a turn is fixed per
     * mask and has nothing to do with what that mask is about to show.
     */
    public float spinSeconds1 = 2.8F;
    public float spinSeconds2 = 3.0F;
    public float spinSeconds3 = 3.4F;
    public float spinSeconds4 = 4.2F;

    /** Turn length for one mask, bottom to top. */
    public float spinSecondsFor(int tier) {
        return switch (Math.max(0, Math.min(3, tier))) {
            case 0 -> spinSeconds1;
            case 1 -> spinSeconds2;
            case 2 -> spinSeconds3;
            default -> spinSeconds4;
        };
    }

    /** Totem rise-in. Also the window used to catch the drop before outcomes lock. */
    public float introSeconds = 0.9F;

    /** Beat held on a freshly revealed mask before the next one starts. Also the camera's pan up. */
    public float revealPauseSeconds = 0.7F;

    public float failOutroSeconds = 1.1F;
    public float winOutroSeconds = 2.6F;

    /**
     * Gap between the screen being handed back and the stamp slamming down.
     *
     * <p>These three are the stamp's, not the totem's: since 2026-09-22 they sit under the Stamps switch
     * on the General tab and time every stamp, the Titanoboa's included.
     */
    public float stampDelaySeconds = 0.35F;

    /** How long the stamp lingers before it has fully faded. */
    public float stampFadeMinSeconds = 2.0F;
    public float stampFadeMaxSeconds = 5.0F;

    // ------------------------------------------------------------------ odds
    //
    // There are none here on purpose, and they are not displayed either. The odds are fixed in
    // AnimationDirector, and the fourth mask only ever lands if the game actually gave you a Tiki
    // Mask. Knowing the numbers takes something away from watching it.

    // -------------------------------------------------------------- screen fx

    /** How far the world behind the totem is darkened. */
    public float scrimStrength = 0.82F;

    // ------------------------------------------------------------------ audio

    public boolean soundsEnabled = true;

    /** Master volume for everything this mod plays, 0-1. */
    public float volume = 0.85F;

    public boolean drumsEnabled = true;
    public float drumVolume = 0.95F;

    /** Tempo at the bottom mask and at the top one. The bed steps between them, mask by mask. */
    public float drumBpmMin = 104.0F;
    public float drumBpmMax = 268.0F;

    // There is no sound theme any more: the classic gambling palette is the sound of the mod. An old
    // file's "soundTheme" is simply ignored when it is read.

    // There is no licence server and no early access whitelist any more: the mod is free, for
    // everybody, and talks to no server of its own. An old file's "licenseServer" is ignored.

    // ------------------------------------------------------------------ misc

    /** Print a one line summary to chat after every animation. */
    public boolean chatSummary = false;

    /**
     * Put a stamp on the screen when a reveal ends on something that stamps (asked for 2026-09-18, "add
     * a stamp toggle in the general tab"). Off, the drop is still counted and still numbered - only the
     * picture of it is left out, on both creatures.
     */
    public boolean stampsEnabled = true;

    /**
     * Hotspot text on the water (asked for 2026-09-22): the two lines Hypixel floats over a fishing
     * hotspot - "HOTSPOT" and the buff it gives - are laid flat on the surface of the water under it
     * instead, in the same font and the same colours, HOTSPOT above the buff. Off, the game draws them
     * the way it always does. See {@code HotspotText}.
     */
    public boolean hotspotTextOnWater = false;

    // There is no "hearts" switch: it was added and taken out again on 2026-09-18. An old file's
    // "heartsDuringReveal" is simply ignored when it is read.

    /**
     * Log detection decisions. Deliberately not in the settings screen - it is a diagnostic for when
     * detection misbehaves, edited in the file, not something to leave switched on.
     */
    public boolean debug = false;

    // ------------------------------------------------------------ persistence

    private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();
    private transient File file;

    public void bind(File configDir) {
        this.file = new File(configDir, "config.json");
    }

    public void load() {
        if (file == null || !file.exists()) {
            save();
            return;
        }
        try (Reader reader = new FileReader(file)) {
            JsonObject raw = JsonParser.parseReader(reader).getAsJsonObject();
            // Read the version off the raw object: a missing field would otherwise come back as the
            // field initialiser, which is the current version, and the file would look up to date.
            int version = raw.has("configVersion") ? raw.get("configVersion").getAsInt() : 0;

            TikiConfig loaded = GSON.fromJson(raw, TikiConfig.class);
            if (loaded != null) {
                copyFrom(loaded);
            }
            migrate(version, raw);
        } catch (Exception ignored) {
            // Corrupt config: keep defaults and rewrite a clean file.
        }
        configVersion = CURRENT_VERSION;
        clamp();
        save();
    }

    /**
     * Brings a file written by an older build up to date.
     *
     * <p>Only values that describe the shape of the animation itself are touched. Volumes, the
     * pacing and the toggles are player choices and are left exactly as they were.
     */
    private void migrate(int fromVersion, JsonObject raw) {
        if (fromVersion >= CURRENT_VERSION) {
            return;
        }
        TikiConfig fresh = new TikiConfig();
        if (fromVersion < 2) {
            // The camera used to sit much further under a stack of plain cubes, and the drums were
            // rebalanced and re-tempoed when the models arrived.
            drumVolume = fresh.drumVolume;
            drumBpmMin = fresh.drumBpmMin;
            drumBpmMax = fresh.drumBpmMax;
        }
        if (fromVersion < 3) {
            // Six per-mask timing windows collapsed into one exact length. Carry the old feel over
            // by taking the middle of the window the third mask used to roll in.
            float low = readFloat(raw, "reel3MinSeconds", Float.NaN);
            float high = readFloat(raw, "reel3MaxSeconds", Float.NaN);
            float carried = (Float.isNaN(low) || Float.isNaN(high))
                    ? Float.NaN : (low + high) * 0.5F;
            if (!Float.isNaN(carried)) {
                spinSeconds1 = spinSeconds2 = spinSeconds3 = spinSeconds4 = carried;
            }
        }
        if (fromVersion < 4) {
            // The single length became four. A file that chose one deliberately keeps it on all
            // four masks; one that never touched it gets the new escalating defaults.
            float single = readFloat(raw, "spinSeconds", Float.NaN);
            if (!Float.isNaN(single)) {
                spinSeconds1 = spinSeconds2 = spinSeconds3 = spinSeconds4 = single;
            }
            // The camera now pans up the totem and pulls back on a win, and the beat it pans on is
            // the reveal pause, so an old file's pacing for those two is no longer what it meant.
            revealPauseSeconds = fresh.revealPauseSeconds;
            winOutroSeconds = fresh.winOutroSeconds;
        }
        if (fromVersion < 5) {
            // The Bobbin' Scriptures went out with its apostrophe missing, which is a wrong fact
            // about the game rather than anybody's preference. Matching ignores punctuation now, so
            // the old value still works - this only puts the real name back in the file, and only if
            // it was left as the one that shipped.
            if ("Bobbin Scriptures".equals(bobbinItemName)) {
                bobbinItemName = fresh.bobbinItemName;
            }
        }
        if (fromVersion < 7) {
            // "enabled" became one switch per feature, and "muteBeforeTheKill" stopped being a
            // switch at all. A file that had the mod turned off keeps the totem off, because that is
            // plainly what it meant; anything else gets the new defaults.
            if (raw.has("enabled") && !readBoolean(raw, "enabled", true)) {
                tikiEnabled = false;
            }
        }
        if (fromVersion < 6) {
            // The screen is claimed from five million health now rather than from ten. Without this
            // the change would land in the source and nowhere else: every existing install has the
            // old number written into its config.json, and a saved value beats a default. Only the
            // number that shipped is moved - anybody who picked their own keeps it.
            if (readDouble(raw, "muteFromHealth", Double.NaN) == 10_000_000.0D) {
                muteFromHealth = fresh.muteFromHealth;
            }
        }
        // Version 8 moved the Titanoboa's step time, and went with the Titanoboa.
    }

    private static double readDouble(JsonObject raw, String name, double fallback) {
        try {
            return raw.has(name) ? raw.get(name).getAsDouble() : fallback;
        } catch (Exception e) {
            return fallback;
        }
    }

    private static boolean readBoolean(JsonObject raw, String name, boolean fallback) {
        try {
            return raw.has(name) ? raw.get(name).getAsBoolean() : fallback;
        } catch (Exception e) {
            return fallback;
        }
    }

    private static float readFloat(JsonObject raw, String name, float fallback) {
        try {
            return raw.has(name) ? raw.get(name).getAsFloat() : fallback;
        } catch (Exception e) {
            return fallback;
        }
    }

    public void save() {
        if (file == null) {
            return;
        }
        try {
            File parent = file.getParentFile();
            if (parent != null && !parent.exists() && !parent.mkdirs()) {
                return;
            }
            try (Writer writer = new FileWriter(file)) {
                GSON.toJson(this, writer);
            }
        } catch (Exception ignored) {
        }
    }

    /** Keeps hand edited values inside ranges the animation can actually render. */
    public void clamp() {
        spinSeconds1 = clampF(spinSeconds1, 0.5F, 12.0F);
        spinSeconds2 = clampF(spinSeconds2, 0.5F, 12.0F);
        spinSeconds3 = clampF(spinSeconds3, 0.5F, 12.0F);
        spinSeconds4 = clampF(spinSeconds4, 0.5F, 12.0F);

        stampFadeMinSeconds = clampF(stampFadeMinSeconds, 0.2F, 30.0F);
        stampFadeMaxSeconds = clampF(stampFadeMaxSeconds, stampFadeMinSeconds, 30.0F);

        introSeconds = clampF(introSeconds, 0.0F, 6.0F);

        revealPauseSeconds = clampF(revealPauseSeconds, 0.0F, 6.0F);
        failOutroSeconds = clampF(failOutroSeconds, 0.1F, 8.0F);
        winOutroSeconds = clampF(winOutroSeconds, 0.1F, 12.0F);
        stampDelaySeconds = clampF(stampDelaySeconds, 0.0F, 8.0F);

        scrimStrength = clampF(scrimStrength, 0.0F, 1.0F);

        volume = clampF(volume, 0.0F, 1.0F);
        drumVolume = clampF(drumVolume, 0.0F, 1.0F);
        drumBpmMin = clampF(drumBpmMin, 40.0F, 300.0F);
        drumBpmMax = clampF(drumBpmMax, drumBpmMin, 400.0F);

        killRadius = Math.max(4.0D, Math.min(128.0D, killRadius));
        muteFromHealth = Math.max(0.0D, Math.min(TIKI_MAX_HEALTH, muteFromHealth));
        titanoboaMuteFromHealth = Math.max(0.0D, Math.min(TITANOBOA_MAX_HEALTH, titanoboaMuteFromHealth));
        soundHoldMs = Math.max(0, Math.min(1_000, soundHoldMs));
        boaPace = clampF(boaPace, 0.6F, BOA_PACE_MAX);
        boaLoadPace = clampF(boaLoadPace, 0.5F, 2.0F);
        boaShotPace = clampF(boaShotPace, 0.5F, 2.0F);
        boaRevealPace = clampF(boaRevealPace, 0.5F, 2.0F);
        boaScrimStrength = clampF(boaScrimStrength, 0.0F, 1.0F);

        if (dropItemName == null || dropItemName.isBlank()) {
            dropItemName = "Tiki Mask";
        }
        if (bubbleItemName == null || bubbleItemName.isBlank()) {
            bubbleItemName = "Troubled Bubble";
        }
        if (aquamarineItemName == null || aquamarineItemName.isBlank()) {
            aquamarineItemName = "Aquamarine Dye";
        }
        if (bobbinItemName == null || bobbinItemName.isBlank()) {
            bobbinItemName = "Bobbin' Scriptures";
        }
        if (titanoboaName == null || titanoboaName.isBlank()) {
            titanoboaName = "Titanoboa";
        }
        if (titanoboaExcludeNames == null) {
            titanoboaExcludeNames = "";
        }
        if (tikiCatchMessage == null || tikiCatchMessage.isBlank()) {
            tikiCatchMessage = new TikiConfig().tikiCatchMessage;
        }
        if (titanoboaCatchMessage == null || titanoboaCatchMessage.isBlank()) {
            titanoboaCatchMessage = new TikiConfig().titanoboaCatchMessage;
        }
        if (lootShareMessage == null || lootShareMessage.isBlank()) {
            lootShareMessage = new TikiConfig().lootShareMessage;
        }
        if (lilyPadItemName == null || lilyPadItemName.isBlank()) {
            lilyPadItemName = "Condensed Lily Pad";
        }
        if (shedItemName == null || shedItemName.isBlank()) {
            shedItemName = "Titanoboa Shed";
        }
        if (snakeEyesItemName == null || snakeEyesItemName.isBlank()) {
            snakeEyesItemName = "Snake Eyes";
        }
        boaGameplayCorner = GameplayCorner.byName(boaGameplayCorner).name();
    }

    private static float clampF(float v, float min, float max) {
        if (Float.isNaN(v)) {
            return min;
        }
        return v < min ? min : (v > max ? max : v);
    }

    private void copyFrom(TikiConfig other) {
        for (Field f : TikiConfig.class.getFields()) {
            if (Modifier.isStatic(f.getModifiers())) {
                continue;
            }
            try {
                f.set(this, f.get(other));
            } catch (Exception ignored) {
            }
        }
    }
}
