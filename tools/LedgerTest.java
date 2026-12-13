import com.butcher.ledger.Chapter;
import com.butcher.ledger.Facts;
import com.butcher.ledger.Ledger;
import com.butcher.ledger.LedgerData;
import com.butcher.ledger.Stamp;

import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Offline checks for the Ledger's rules (com.butcher.ledger is pure Java).
 *
 *   javac -d out/ledger src/main/java/com/butcher/ledger/*.java tools/LedgerTest.java
 *   java -cp out/ledger LedgerTest
 *
 * Run from the repository root: it reads the game's drop enums as source text, to check every name a stamp looks for
 * is spelled the way the stats are written.
 */
public class LedgerTest {
    static int pass = 0, fail = 0;

    static void check(String what, boolean ok, String detail) {
        if (ok) pass++;
        else {
            fail++;
            System.out.println("FAIL " + what + (detail.isEmpty() ? "" : " - " + detail));
        }
    }

    static void check(String what, boolean ok) {
        check(what, ok, "");
    }

    /** The stamps whose value is an event, kept by award() - the rest are counted from the stats. */
    static final Set<String> EVENTS = Set.of("house_hot_streak", "house_night_shift", "house_jackpot_777", "seraph_eye_contact",
            "scatha_back_to_back", "vg_negative_equity", "vg_in_the_black", "diana_shared_custody", "lava_jaw_dropping",
            "fin_bigger_fish", "scatha_beginners_luck", "house_big_ticket", "fin_feeding_frenzy", "wisp_double_haunting", "wisp_poltergeist",
            "wisp_matched_pair", "wisp_witching_hour",
            // The secret stamps (2026-10-17).
            "house_unlucky_13", "house_leap_of_faith", "house_christmas_ham", "house_two_timer", "house_health_inspector",
            "house_natural", "house_loose_change", "scatha_round_number", "scatha_is_that_it", "scatha_cereal_killer",
            "vg_brain_freeze", "diana_nobody_expects", "hellion_number_beast", "hellion_snake_eyes", "lava_hot_potato",
            "fin_bigger_boat", "wisp_aint_afraid",
            // The new chapters (2026-10-26).
            "rev_open_casket", "tara_eight_legs", "garden_fever_dream", "garden_early_bird", "auto_spare", "auto_six_pack",
            "eye_full_altar", "eye_marathon", "eye_double_vision", "eye_rude_awakening", "eye_red_eye", "eye_wink",
            "eye_first_light",
            // The Crystal Nucleus (2026-11-01).
            "nuc_double_dip",
            // The Ender Dragons (2026-11-13).
            "dragon_legend",
            // Necron's Chest (2026-12-13).
            "necron_overtime");

    static final ZoneId UTC = ZoneOffset.UTC;

    static long at(int hour, int minute) {
        return at(16, hour, minute);
    }

    static long at(int day, int hour, int minute) {
        return LocalDateTime.of(2026, 10, day, hour, minute).atZone(UTC).toInstant().toEpochMilli();
    }

    public static void main(String[] a) throws Exception {
        // ---- the table
        check("59 stamps or more", Ledger.STAMPS.size() >= 59, "" + Ledger.STAMPS.size());
        Set<String> ids = new java.util.HashSet<>();
        for (Stamp s : Ledger.STAMPS) {
            check("unique id " + s.id(), ids.add(s.id()));
            if (s.tiered()) {
                check(s.id() + " tiered has tiers", s.tiers().length >= 2);
                for (int i = 1; i < s.tiers().length; i++) check(s.id() + " tiers rise", s.tiers()[i] > s.tiers()[i - 1]);
            }
        }
        for (Chapter c : Chapter.values()) check("chapter " + c + " has stamps", !Ledger.chapter(c).isEmpty());

        // ---- every counted stamp is wired to a number: with everything at plenty, it reads more than 0
        Facts rich = rich();
        LedgerData d0 = new LedgerData();
        d0.cutscenes = 99_999;
        d0.worstBustRun = 999;
        d0.skips = 999;
        d0.coins = 99_000_000_000L;
        d0.firstPetKill = 1;
        for (Stamp s : Ledger.STAMPS) {
            if (EVENTS.contains(s.id())) {
                check(s.id() + " is 0 until it happens", Ledger.value(s, rich, d0) == 0);
                Ledger.award(d0, s.id(), 7);
                check(s.id() + " counts once awarded", Ledger.gradeFor(s, Ledger.value(s, rich, d0)) >= 1);
            } else {
                check(s.id() + " reads the stats", Ledger.value(s, rich, d0) > 0, "value 0 with every number high");
            }
        }

        // ---- the names stamps look for are the game's own
        String hellion = Files.readString(Path.of("src/main/java/com/butcher/anim/HellionTimeline.java"));
        String eruption = Files.readString(Path.of("src/main/java/com/butcher/anim/EruptionTimeline.java"));
        String shark = Files.readString(Path.of("src/main/java/com/butcher/detect/SharkDrops.java"));
        String ghost = Files.readString(Path.of("src/main/java/com/butcher/detect/GhostDrops.java"));
        String diana = Files.readString(Path.of("src/main/java/com/butcher/render/DianaItems.java"));
        for (String n : HELLION) check("Hellion names " + n, hellion.contains("\"" + n + "\""));
        String seraph = Files.readString(Path.of("src/main/java/com/butcher/anim/SeraphTimeline.java"));
        for (String n : SERAPH) check("Seraph names " + n, seraph.contains("\"" + n + "\""));
        for (String n : ERUPTION) check("Eruption names " + n, eruption.contains("\"" + n + "\""));
        String vanguard = Files.readString(Path.of("src/main/java/com/butcher/detect/vanguard/VanguardLoot.java"));
        for (String n : List.of("Caged Wisp", "Frozen Scute", "Skeleton Key")) {
            check("Vanguard names " + n, vanguard.contains("\"" + n + "\""));
        }
        String chop = Files.readString(Path.of("src/main/java/com/butcher/anim/ChopTimeline.java"));
        check("Diana creature INQUISITOR", chop.contains("INQUISITOR"));
        for (com.butcher.ledger.Chapter c : com.butcher.ledger.Chapter.values()) {
            check("10 or more stamps in " + c, Ledger.chapter(c).size() >= 10, Ledger.chapter(c).size() + "");
        }
        for (String n : List.of("Megalodon", "Great White Shark Tooth")) check("Fin names " + n, shark.contains("\"" + n + "\""));
        String slayer = Files.readString(Path.of("src/main/java/com/butcher/anim/SlayerTimeline.java"));
        for (String n : REVENANT) check("Revenant names " + n, slayer.contains("\"" + n + "\""));
        for (String n : TARANTULA) check("Tarantula names " + n, slayer.contains("\"" + n + "\""));
        for (String n : SVEN) check("Sven names " + n, slayer.contains("\"" + n + "\""));
        for (String n : NECRON) check("Necron names " + n, slayer.contains("\"" + n + "\""));
        String automaton = Files.readString(Path.of("src/main/java/com/butcher/detect/AutomatonDrops.java"));
        for (String n : AUTOMATON) check("Automaton names " + n, automaton.contains("\"" + n + "\""));
        String popups = Files.readString(Path.of("src/main/java/com/butcher/Popups.java"));
        check("Eye names both eyes", popups.contains("\"Awakened Summoning Eye\"") && popups.contains("\"Summoning Eye\""));
        check("Garden tallies Crop Fever by tier", popups.contains("\"Crop Fever \" + CropFever.pretty"));
        String visitors = Files.readString(Path.of("src/main/java/com/butcher/detect/GardenVisitors.java"));
        for (String n : List.of("Copper Dye", "Wild Strawberry Dye", "Space Helmet")) {
            check("Garden names " + n, visitors.contains("\"" + n + "\""));
        }
        String water = Files.readString(Path.of("src/main/java/com/butcher/skymaxx/config/DropItem.java"));
        for (String n : List.of("Tiki Mask", "Troubled Bubble", "Bobbin' Scriptures", "Aquamarine Dye", "Condensed Lily Pad",
                "Titanoboa Shed", "Snake Eyes")) {
            check("water fishing names " + n, water.contains("\"" + n + "\""));
        }
        String skymaxx = Files.readString(Path.of("src/main/java/com/butcher/skymaxx/SkyMaxx.java"));
        for (String n : List.of("Tiki Mask", "Troubled Bubble", "Condensed Lily Pad", "Titanoboa Shed", "Snake Eyes")) {
            check("the Ledger's filler names " + n, skymaxx.contains("\"" + n + "\""));
        }
        String egg = Files.readString(Path.of("src/main/java/com/butcher/anim/EggTimeline.java"));
        for (String n : List.of("Dragon Claw", "Aspect of the Dragons", "Dragon Horn", "Dragon Chestplate", "Ender Dragon",
                "Pearlescent Dye")) {
            check("Egg names " + n, egg.contains("\"" + n + "\""));
        }
        String fever = Files.readString(Path.of("src/main/java/com/butcher/detect/CropFever.java"));
        check("Crop Fever's top tier reads Pray to RNGesus", fever.contains("PRAY TO RNGESUS DROP") && fever.contains("\"RNGesus\""));
        for (String n : List.of("Sorrow", "Plasma")) check("Wisp names " + n, ghost.contains("\"" + n + "\""));
        for (String n : List.of("Brain Food", "Chimera I", "Fateful Stinger", "Manti-core", "Crown of Greed",
                "Shimmering Wool", "Minos Relic", "Mythological Dye", "Looting VII")) {
            check("Diana names " + n, diana.contains("\"" + n + "\""));
        }

        // ---- backfill: the stats already on disk earn their stamps, undated and unannounced
        Stamp worm = Ledger.byId("scatha_worm_food");
        Stamp dry = Ledger.byId("scatha_dry_aged");
        Facts f = new Facts();
        f.scathaKills = worm.need(2) + 1;
        f.scathaWorstDry = dry.need(1);
        f.petsEpic = 1;
        LedgerData d = new LedgerData();
        List<Stamp> fresh = Ledger.refresh(f, d, 123, true);
        check("backfill announces nothing", fresh.isEmpty());
        check("backfill grade from kills", Ledger.grade(worm, d) == 2, "" + Ledger.grade(worm, d));
        check("backfill is undated", d.stamps.get(worm.id()).at == 0);
        check("backfill dry aged", Ledger.grade(dry, d) == 1);
        check("backfill epic pet", Ledger.grade(Ledger.byId("scatha_choice_cut"), d) == 1);
        check("no legendary pet", Ledger.grade(Ledger.byId("scatha_prime_cut"), d) == 0);

        // ---- live: a grade is raised, dated and announced once
        f.scathaKills = worm.need(3);
        fresh = Ledger.refresh(f, d, 5_000, false);
        check("raised a grade", fresh.contains(worm) && Ledger.grade(worm, d) == 3);
        check("dated", d.stamps.get(worm.id()).at == 5_000);
        check("fresh ink", !d.seen.contains(worm.id()));
        check("announced once", Ledger.refresh(f, d, 6_000, false).isEmpty());
        f.scathaKills = 0;
        Ledger.refresh(f, d, 7_000, false);
        check("never taken away", Ledger.grade(worm, d) == 3);
        check("a grade past the last tier is the last", Ledger.grade(worm, d) <= worm.grades());

        // ---- luck: hot streak, night shift, jackpot, back to back, beginner's luck
        LedgerData luck = new LedgerData();
        Ledger.drop(luck, "blaze", "Archfiend Dice", 10, at(14, 0), UTC);
        check("one drop is no streak", !luck.flags.containsKey("house_hot_streak"));
        Ledger.drop(luck, "lava", "Flash I", 5, at(14, 9), UTC);
        check("two within 10 minutes", luck.flags.containsKey("house_hot_streak"));
        LedgerData luck2 = new LedgerData();
        Ledger.drop(luck2, "blaze", "Archfiend Dice", 10, at(14, 0), UTC);
        Ledger.drop(luck2, "blaze", "Archfiend Dice", 11, at(14, 11), UTC);
        check("eleven minutes apart is no streak", !luck2.flags.containsKey("house_hot_streak"));
        check("2 PM is not the night shift", !luck2.flags.containsKey("house_night_shift"));
        Ledger.drop(luck2, "diana", "Brain Food", 3, at(17, 3, 30), UTC);
        check("3:30 AM is the night shift", luck2.flags.containsKey("house_night_shift"));
        Ledger.drop(luck2, "diana", "Brain Food", 4, at(17, 5, 0), UTC);
        Ledger.drop(luck2, "lava", "Flash I", 777, at(17, 12, 0), UTC);
        check("777th kill", luck2.flags.get("house_jackpot_777") == 777L);
        Ledger.drop(luck2, "ghost", "Sorrow", 0, at(17, 13, 0), UTC);
        check("a ghost drop has no kill to be 777th", luck2.flags.get("house_jackpot_777") == 777L);

        long within = Ledger.byId("scatha_back_to_back").number(50);
        LedgerData b2b = new LedgerData();
        Ledger.drop(b2b, "scatha", "epic", 100, at(10, 0), UTC);
        Ledger.drop(b2b, "scatha", "rare", 100 + within + 1, at(18, 0), UTC);
        check("pets too far apart", !b2b.flags.containsKey("scatha_back_to_back"));
        Ledger.drop(b2b, "scatha", "rare", 100 + within + 1 + within, at(20, 0), UTC);
        check("pets within reach", b2b.flags.containsKey("scatha_back_to_back"));
        check("first pet kill kept", b2b.firstPetKill == 100);

        // Eye Contact: a Judgement Core within N Seraph kills of the last one - another drop between does not count.
        long eyeWithin = Ledger.byId("seraph_eye_contact").number(100);
        LedgerData ec = new LedgerData();
        Ledger.drop(ec, "seraph", "Judgement Core", 200, at(10, 0), UTC);
        Ledger.drop(ec, "seraph", "Byzantium Dye", 230, at(11, 0), UTC);
        Ledger.drop(ec, "seraph", "Judgement Core", 200 + eyeWithin + 1, at(12, 0), UTC);
        check("two Judgement Cores too far apart", !ec.flags.containsKey("seraph_eye_contact"));
        Ledger.drop(ec, "seraph", "Judgement Core", 200 + 2 * eyeWithin, at(13, 0), UTC);
        check("two Judgement Cores within reach", ec.flags.containsKey("seraph_eye_contact"));

        // Beginner's Luck: a pet within the day's first N kills, the count starting again each day.
        Stamp beginner = Ledger.byId("scatha_beginners_luck");
        long n = beginner.number(10);
        LedgerData late = new LedgerData();
        for (int i = 0; i < n + 1; i++) Ledger.scathaKill(late, at(9, i), UTC);
        Ledger.drop(late, "scatha", "rare", 500, at(9, 30), UTC);
        Ledger.refresh(new Facts(), late, 1, false);
        check("pet one kill too late in the day", Ledger.grade(beginner, late) == 0);
        Ledger.scathaKill(late, at(17, 8, 0), UTC);
        check("a new day starts the count again", late.scathaDayKills == 1);
        Ledger.drop(late, "scatha", "epic", 501, at(17, 8, 1), UTC);
        Ledger.refresh(new Facts(), late, 1, false);
        check("pet on the first kill of the next day", Ledger.grade(beginner, late) == 1);
        LedgerData lucky = new LedgerData();
        for (int i = 0; i < n; i++) Ledger.scathaKill(lucky, at(9, i), UTC);
        Ledger.drop(lucky, "scatha", "rare", 9000, at(9, 30), UTC);
        check("pet on the day's Nth kill, whatever the lifetime count", lucky.flags.containsKey("scatha_beginners_luck"));

        // ---- the House's runs, corpses' worth
        LedgerData runs = new LedgerData();
        for (int i = 0; i < 5; i++) Ledger.run(runs, false);
        Ledger.run(runs, true);
        Ledger.run(runs, false);
        check("bust run", runs.bustRun == 1 && runs.worstBustRun == 5 && runs.cutscenes == 7);
        Stamp black = Ledger.byId("vg_in_the_black");
        LedgerData worth = new LedgerData();
        Ledger.corpseWorth(worth, -12_000, 40_000, 3);
        check("negative equity", worth.flags.containsKey("vg_negative_equity") && !worth.flags.containsKey("vg_in_the_black"));
        Ledger.corpseWorth(worth, black.number(0), black.number(0) + 50_000, 4);
        check("in the black", worth.flags.get("vg_in_the_black") == 4L);
        check("coins counted", worth.coins == 40_000 + black.number(0) + 50_000);
        check("recent is capped", capped());

        // ---- every event, once awarded, is stamped - numbered ones too (a flag read as 1 never met "50 kills")
        for (String id : EVENTS) {
            Stamp e = Ledger.byId(id);
            // A chapter players do not see (the Egg until its detection) earns nothing.
            if (!e.chapter().shown()) continue;
            LedgerData one = new LedgerData();
            Ledger.award(one, id, 7);
            Ledger.refresh(new Facts(), one, 1, false);
            check(id + " stamps once awarded", Ledger.grade(e, one) == 1, "number " + e.number(0));
        }

        // ---- the Fin and Wisp runs of luck
        LedgerData runs2 = new LedgerData();
        Ledger.drop(runs2, "shark", "Megalodon", 10, at(14, 0), UTC);
        check("one shark drop is no frenzy", !runs2.flags.containsKey("fin_feeding_frenzy"));
        Ledger.drop(runs2, "lava", "Flash I", 5, at(14, 2), UTC);
        check("another source's drop is no frenzy", !runs2.flags.containsKey("fin_feeding_frenzy"));
        Ledger.drop(runs2, "shark", "Great White Shark Tooth", 12, at(14, 8), UTC);
        check("two shark drops in 10 minutes", runs2.flags.containsKey("fin_feeding_frenzy"));
        LedgerData g = new LedgerData();
        long t0 = at(13, 0);
        Ledger.drop(g, "ghost", "Sorrow", 0, t0, UTC);
        Ledger.drop(g, "ghost", "Plasma", 0, t0 + 61_000, UTC);
        check("61 seconds apart is no double haunting", !g.flags.containsKey("wisp_double_haunting"));
        check("61 seconds apart is no matched pair", !g.flags.containsKey("wisp_matched_pair"));
        Ledger.drop(g, "ghost", "Plasma", 0, t0 + 61_000 + 31_000, UTC);
        check("31 seconds apart is no double haunting", !g.flags.containsKey("wisp_double_haunting"));
        check("two Plasmas are no matched pair", !g.flags.containsKey("wisp_matched_pair"));
        check("two in a minute is no poltergeist", !g.flags.containsKey("wisp_poltergeist"));
        Ledger.drop(g, "ghost", "Sorrow", 0, t0 + 61_000 + 31_000 + 20_000, UTC);
        check("double haunting in 20 seconds", g.flags.containsKey("wisp_double_haunting"));
        check("poltergeist: three in 51 seconds", g.flags.containsKey("wisp_poltergeist"));
        check("matched pair within a minute", g.flags.containsKey("wisp_matched_pair"));
        check("1 PM is no witching hour", !g.flags.containsKey("wisp_witching_hour"));
        Ledger.drop(g, "ghost", "Sorrow", 0, at(17, 0, 30), UTC);
        check("witching hour", g.flags.containsKey("wisp_witching_hour"));

        // ---- the secret stamps
        int secrets = 0;
        for (Stamp s : Ledger.STAMPS) if (s.hidden()) {
            secrets++;
            check(s.id() + " has a hint", s.hint() != null && !s.hint().isEmpty());
        }
        check("20 or more secret stamps", secrets >= 20, "" + secrets);
        LedgerData dates = new LedgerData();
        Ledger.drop(dates, "lava", "Flash I", 40, LocalDateTime.of(2026, 11, 13, 12, 0).atZone(UTC).toInstant().toEpochMilli(), UTC);
        check("Friday the 13th", dates.flags.containsKey("house_unlucky_13"));
        Ledger.drop(dates, "lava", "Flash I", 41, LocalDateTime.of(2027, 12, 25, 12, 0).atZone(UTC).toInstant().toEpochMilli(), UTC);
        check("Christmas", dates.flags.containsKey("house_christmas_ham"));
        check("not a leap day", !dates.flags.containsKey("house_leap_of_faith"));
        Ledger.drop(dates, "lava", "Flash I", 42, LocalDateTime.of(2028, 2, 29, 12, 0).atZone(UTC).toInstant().toEpochMilli(), UTC);
        check("leap day", dates.flags.containsKey("house_leap_of_faith"));
        check("a year apart is no hot potato", !dates.flags.containsKey("lava_hot_potato"));
        LedgerData tues = new LedgerData();
        Ledger.drop(tues, "lava", "Flash I", 40, at(13, 12, 0), UTC);     // a Tuesday the 13th
        check("Tuesday the 13th is fine", !tues.flags.containsKey("house_unlucky_13"));
        check("no kill counted today is no natural", !tues.flags.containsKey("house_natural"));
        Ledger.kill(tues, "blaze", at(12, 23, 0), UTC);                    // yesterday's kill
        Ledger.kill(tues, "blaze", at(13, 12, 2), UTC);
        Ledger.kill(tues, "blaze", at(13, 12, 3), UTC);
        Ledger.drop(tues, "blaze", "Duplex I", 300, at(13, 12, 3), UTC);
        check("the day's second kill is no natural", !tues.flags.containsKey("house_natural"));
        Ledger.kill(tues, "blaze", at(14, 9, 0), UTC);                     // a new day starts the count again
        Ledger.drop(tues, "blaze", "Duplex I", 301, at(14, 9, 0), UTC);
        check("natural: a drop on the day's first kill", tues.flags.get("house_natural") == 301L);
        LedgerData scathaDay = new LedgerData();
        Ledger.scathaKill(scathaDay, at(9, 0), UTC);
        Ledger.drop(scathaDay, "scatha", "epic", 900, at(9, 0), UTC);
        check("natural: the Scatha's day count", scathaDay.flags.containsKey("house_natural"));
        LedgerData inq = new LedgerData();
        for (int i = 0; i < 6; i++) Ledger.kill(inq, "diana:INQUISITOR", at(10, i), UTC);
        check("six Inquisitors today", Ledger.killsToday(inq, "diana:INQUISITOR", at(10, 9), UTC) == 6);
        check("a new day has none", Ledger.killsToday(inq, "diana:INQUISITOR", at(17, 10, 0), UTC) == 0);
        check("nobody expects: 5 a day", Ledger.byId("diana_nobody_expects").number(0) == 5);
        check("two-timer: two animations in 3 minutes", tues.flags.containsKey("house_two_timer"));
        Ledger.drop(tues, "lava", "Flash I", 41, at(14, 9, 2), UTC);
        Ledger.drop(tues, "lava", "Flash I", 42, at(14, 9, 4), UTC);
        check("hot potato: two lava drops in 4 minutes", tues.flags.containsKey("lava_hot_potato"));

        LedgerData dice = new LedgerData();
        Ledger.drop(dice, "blaze", "Archfiend Dice", 20, at(10, 0), UTC);
        Ledger.drop(dice, "blaze", "Duplex I", 30, at(11, 0), UTC);
        Ledger.drop(dice, "blaze", "High Class Archfiend Dice", 40, at(12, 0), UTC);
        check("dice with a Duplex between is no snake eyes", !dice.flags.containsKey("hellion_snake_eyes"));
        Ledger.drop(dice, "lava", "Flash I", 9, at(12, 30), UTC);
        Ledger.drop(dice, "blaze", "Archfiend Dice", 666, at(13, 0), UTC);
        check("snake eyes: dice twice in a row (another source between)", dice.flags.get("hellion_snake_eyes") == 666L);
        check("number of the beast", dice.flags.get("hellion_number_beast") == 666L);

        LedgerData pets = new LedgerData();
        Ledger.drop(pets, "scatha", "epic", 250, at(10, 0), UTC);
        check("a first pet at 250 is not 'is that it' (epic)", !pets.flags.containsKey("scatha_is_that_it"));
        Ledger.drop(pets, "scatha", "common", 500, at(11, 0), UTC);
        check("250 dry is not enough", !pets.flags.containsKey("scatha_is_that_it"));
        check("round number: kill 500", pets.flags.get("scatha_round_number") == 500L);
        Ledger.drop(pets, "scatha", "common", 801, at(12, 0), UTC);
        check("is that it: a common pet after 301 dry", pets.flags.get("scatha_is_that_it") == 801L);
        LedgerData firstCommon = new LedgerData();
        Ledger.drop(firstCommon, "scatha", "common", 333, at(12, 0), UTC);
        check("is that it: a first pet, common, at 333", firstCommon.flags.containsKey("scatha_is_that_it"));
        LedgerData oldRare = new LedgerData();
        Ledger.drop(oldRare, "scatha", "rare", 333, at(12, 0), UTC);
        check("is that it: a rare pet no longer counts (only commons drop)", !oldRare.flags.containsKey("scatha_is_that_it"));
        LedgerData unknownGap = new LedgerData();
        unknownGap.firstPetKill = 40;                                      // backfilled: a pet, but not in the recent list
        Ledger.drop(unknownGap, "scatha", "common", 900, at(12, 0), UTC);
        check("is that it: no guess when the last pet is unknown", !unknownGap.flags.containsKey("scatha_is_that_it"));

        LedgerData cereal = new LedgerData();
        Ledger.scathaResult(cereal, null, true, 1);
        Ledger.scathaResult(cereal, null, true, 2);
        Ledger.scathaResult(cereal, null, false, 3);                       // gemstones break the run
        Ledger.scathaResult(cereal, null, true, 4);
        Ledger.scathaResult(cereal, null, true, 5);
        check("two O's, gems, two O's is no cereal killer", !cereal.flags.containsKey("scatha_cereal_killer"));
        Ledger.scathaResult(cereal, null, true, 6);
        check("cereal killer: three O's in a row", cereal.flags.get("scatha_cereal_killer") == 6L);

        LedgerData sea = new LedgerData();
        long s0 = at(15, 0);
        Ledger.drop(sea, "shark", "Great White Shark Tooth", 10, s0, UTC);
        Ledger.drop(sea, "shark", "Great White Shark Tooth", 11, s0 + 4 * 60_000, UTC);
        check("two shark drops are no bigger boat", !sea.flags.containsKey("fin_bigger_boat"));
        Ledger.drop(sea, "shark", "Megalodon", 12, s0 + 9 * 60_000, UTC);
        check("bigger boat: three in 9 minutes", sea.flags.containsKey("fin_bigger_boat"));
        LedgerData boo = new LedgerData();
        for (int i = 0; i < 4; i++) Ledger.drop(boo, "ghost", "Sorrow", 0, s0 + i * 120_000L, UTC);
        check("four ghost drops are not five", !boo.flags.containsKey("wisp_aint_afraid"));
        Ledger.drop(boo, "ghost", "Plasma", 0, s0 + 9 * 60_000, UTC);
        check("ain't afraid: five in 9 minutes", boo.flags.containsKey("wisp_aint_afraid"));

        // ---- fail-safes: a clock that went back, and a file that was edited by hand
        LedgerData clock = new LedgerData();
        Ledger.drop(clock, "blaze", "Archfiend Dice", 10, at(14, 0), UTC);
        Ledger.drop(clock, "diana", "Brain Food", 3, at(3, 30), UTC);     // earlier than the last drop
        check("clock back: no night shift", !clock.flags.containsKey("house_night_shift"));
        check("clock back: no hot streak", !clock.flags.containsKey("house_hot_streak"));
        check("clock back: the drop is still kept", clock.recent.size() == 2);
        Ledger.drop(clock, "lava", "Flash I", 777, at(3, 35), UTC);       // past the last drop again
        check("clock back: the count needs no clock", clock.flags.get("house_jackpot_777") == 777L);
        check("clock fine again: night shift", clock.flags.containsKey("house_night_shift"));
        check("clock fine again: hot streak", clock.flags.containsKey("house_hot_streak"));

        LedgerData bad = new LedgerData();
        LedgerData.Entry over = new LedgerData.Entry();
        over.grade = 99;
        over.at = -5;
        bad.stamps.put(worm.id(), over);
        LedgerData.Entry zero = new LedgerData.Entry();
        bad.stamps.put(Ledger.STAMPS.get(1).id(), zero);
        bad.stamps.put("no_such_stamp", new LedgerData.Entry());
        bad.stamps.get("no_such_stamp").grade = 2;
        bad.stamps.put("null_entry", null);
        bad.flags.put("house_night_shift", -3L);
        bad.recent.add(null);
        for (int i = 0; i < Ledger.RECENT + 9; i++) bad.recent.add(new LedgerData.Drop());
        bad.cutscenes = -4;
        bad.bustRun = 7;
        bad.worstBustRun = 2;
        bad.coins = -100;
        bad.fix();
        check("clean load: grade capped at the stamp's", bad.stamps.get(worm.id()).grade == worm.grades());
        check("clean load: no negative date", bad.stamps.get(worm.id()).at == 0);
        check("clean load: empty entries dropped", !bad.stamps.containsKey(Ledger.STAMPS.get(1).id())
                && !bad.stamps.containsKey("null_entry"));
        check("clean load: unknown ids kept", bad.stamps.containsKey("no_such_stamp"));
        check("clean load: no negative flag", bad.flags.get("house_night_shift") == 0L);
        check("clean load: recent capped, no nulls", bad.recent.size() == Ledger.RECENT && !bad.recent.contains(null));
        check("clean load: counters", bad.cutscenes == 0 && bad.coins == 0 && bad.worstBustRun == 7);
        check("clean load: the book still counts", Ledger.earnedGrades(bad) >= worm.grades());

        tallies();
        retiredAndNew();

        System.out.println(pass + " passed, " + fail + " failed");
        if (fail > 0) System.exit(1);
    }

    /** The pop-ups' own runs of luck (Ledger.tally) - and that they stay out of the House's totals. */
    static void tallies() {
        LedgerData d = new LedgerData();
        Ledger.tally(d, "automaton", "Control Switch", at(12, 0), UTC);
        Ledger.tally(d, "automaton", "Control Switch", at(12, 5), UTC);
        check("spare parts: not 5 minutes apart", !d.flags.containsKey("auto_spare"));
        Ledger.tally(d, "automaton", "Control Switch", at(12, 5) + 30_000, UTC);
        check("spare parts: the same part within a minute", d.flags.containsKey("auto_spare"));
        for (String p : AUTOMATON) if (!p.equals("FTX 3070")) Ledger.tally(d, "automaton", p, at(13, 0), UTC);
        check("six pack: not with one missing", !d.flags.containsKey("auto_six_pack"));
        Ledger.tally(d, "automaton", "FTX 3070", at(17, 1, 0), UTC);
        check("six pack: not across two days", !d.flags.containsKey("auto_six_pack"));
        for (String p : AUTOMATON) Ledger.tally(d, "automaton", p, at(17, 2, 0), UTC);
        check("six pack: all six in a day", d.flags.containsKey("auto_six_pack"));

        LedgerData e = new LedgerData();
        Ledger.tally(e, "eye", "Awakened Summoning Eye", at(18, 9, 0), UTC);
        check("first light: an Awakened eye first today", e.flags.containsKey("eye_first_light"));
        check("red eye: not at 9 AM", !e.flags.containsKey("eye_red_eye"));
        Ledger.tally(e, "eye", "Summoning Eye", at(18, 9, 20), UTC);
        check("double vision: not 20 minutes apart", !e.flags.containsKey("eye_double_vision"));
        Ledger.tally(e, "eye", "Awakened Summoning Eye", at(18, 9, 20) + 40_000, UTC);
        check("double vision: two within 5 minutes", e.flags.containsKey("eye_double_vision"));
        check("wink: Awakened a minute after a normal one", e.flags.containsKey("eye_wink"));
        check("rude awakening: two Awakened today", e.flags.containsKey("eye_rude_awakening"));
        int altar = (int) Ledger.byId("eye_full_altar").number(8);
        check("full altar: not yet at 3", !e.flags.containsKey("eye_full_altar"));
        for (int i = 3; i < altar; i++) Ledger.tally(e, "eye", "Summoning Eye", at(18, 10, i), UTC);
        check("full altar: " + altar + " in a day", e.flags.containsKey("eye_full_altar"));
        check("full altar stamps", Ledger.gradeFor(Ledger.byId("eye_full_altar"),
                Ledger.value(Ledger.byId("eye_full_altar"), new Facts(), e)) == 1);
        Ledger.tally(e, "eye", "Summoning Eye", at(19, 3, 0), UTC);
        check("red eye: 3 AM", e.flags.containsKey("eye_red_eye"));
        check("first light: not for a normal eye", e.flags.get("eye_first_light") != null);

        LedgerData g = new LedgerData();
        Ledger.tally(g, "garden", "Crop Fever Pray to RNGesus", at(20, 12, 0), UTC);
        Ledger.tally(g, "garden", "Crop Fever Crazy Rare", at(20, 12, 2), UTC);
        check("fever dream: one is not two", !g.flags.containsKey("garden_fever_dream"));
        Ledger.tally(g, "garden", "Crop Fever Pray to RNGesus", at(20, 12, 8), UTC);
        check("fever dream: two RNGesus within 10 minutes", g.flags.containsKey("garden_fever_dream"));
        check("early bird: not at noon", !g.flags.containsKey("garden_early_bird"));
        Ledger.tally(g, "garden", "Crop Fever Pray to RNGesus", at(21, 6, 0), UTC);
        check("early bird: 6 AM", g.flags.containsKey("garden_early_bird"));
        check("tallies capped", g.tallies.size() <= Ledger.RECENT);
        check("tallies are not the rare drops", g.recent.isEmpty() && g.cutscenes == 0);

        // The pop-ups stay out of the House: Well Done and Mixed Grill count cutscene drops only (the Garden not at all).
        Facts f = new Facts();
        put(f, "automaton", AUTOMATON);
        put(f, "garden", "Crop Fever Uncommon");
        check("pop-up drops are not the House's rare drops", f.allDrops() == 0);
        check("the Automaton is an animation, the Garden's crops are not", f.dropSources() == 1);
        Facts gf = new Facts();
        put(gf, "garden", "Crop Fever Uncommon", "Crop Fever Rare", "Copper Dye");
        check("generous guests: gifts only", Ledger.value(Ledger.byId("garden_guests"), gf, new LedgerData()) == 5);
        check("feverish: every tier", Ledger.value(Ledger.byId("garden_feverish"), gf, new LedgerData()) == 10);

        // The slayers' own events.
        LedgerData r = new LedgerData();
        long within = Ledger.byId("rev_open_casket").number(10);
        Ledger.drop(r, "revenant", "Scythe Blade", 200, at(10, 0), UTC);
        Ledger.drop(r, "revenant", "Severed Hand", 200 + within + 1, at(11, 0), UTC);
        check("open casket: not " + (within + 1) + " kills apart", !r.flags.containsKey("rev_open_casket"));
        Ledger.drop(r, "revenant", "Warden Heart", 200 + within + 1 + within, at(12, 0), UTC);
        check("open casket: within " + within, r.flags.containsKey("rev_open_casket"));
        LedgerData nd = new LedgerData();
        Ledger.drop(nd, "nucleus", "Jaderald", 40, at(10, 0), UTC);
        Ledger.drop(nd, "nucleus", "Gemstone Mixture", 42, at(10, 5), UTC);
        check("double dip: not two runs apart", !nd.flags.containsKey("nuc_double_dip"));
        Ledger.drop(nd, "nucleus", "Flawless Ruby Gemstone", 43, at(10, 6), UTC);
        check("double dip: back to back", nd.flags.containsKey("nuc_double_dip"));
        LedgerData t = new LedgerData();
        long legs = Ledger.byId("tara_eight_legs").number(888);
        Ledger.drop(t, "tarantula", "Vial of Venom", legs - 1, at(10, 0), UTC);
        check("eight legs: not on " + (legs - 1), !t.flags.containsKey("tara_eight_legs"));
        Ledger.drop(t, "tarantula", "Vial of Venom", legs, at(11, 0), UTC);
        check("eight legs: on " + legs, t.flags.containsKey("tara_eight_legs"));
        Facts few = new Facts();
        put(few, "revenant", REVENANT);
        few.drops.get("revenant").put("Matcha Dye", 0);
        check("rest in pieces: needs every drop", Ledger.value(Ledger.byId("rev_rest_in_pieces"), few, new LedgerData()) == 0);
        few.drops.get("revenant").put("Matcha Dye", 1);
        check("rest in pieces: every drop", Ledger.value(Ledger.byId("rev_rest_in_pieces"), few, new LedgerData()) == 1);
        // The Nucleus's names are the haul's own (NucleusHaul builds the gemstones' names, so look each one up).
        for (String n : NUCLEUS) check("Nucleus names " + n, com.butcher.anim.NucleusHaul.item(n) != null);
        Facts nf = new Facts();
        put(nf, "nucleus", NUCLEUS);
        check("full spectrum: five sets of all seven", Ledger.value(Ledger.byId("nuc_full_spectrum"), nf, new LedgerData()) == 5);
        check("flawless victory: all seven kinds count", Ledger.value(Ledger.byId("nuc_flawless_victory"), nf, new LedgerData()) == 35);
        check("the heist: the Alloy and the Dye", Ledger.value(Ledger.byId("nuc_heist"), nf, new LedgerData()) == 5);
        nf.drops.get("nucleus").remove("Jade Dye");
        check("no heist without the Dye", Ledger.value(Ledger.byId("nuc_heist"), nf, new LedgerData()) == 0);

        // The book has every chapter players see, once, in the menu's order - the Egg's only once it is detected.
        int seen = 0;
        for (Chapter c : Chapter.values()) if (c.shown()) seen++;
        check("the book has every chapter shown", Chapter.BOOK.size() == seen && new java.util.HashSet<>(Chapter.BOOK).size() == seen);
        check("the Egg's chapter waits for its detection", Chapter.BOOK.contains(Chapter.DRAGON) != com.butcher.Maintenance.DRAGON);
        int left = 0;
        for (Chapter c : Chapter.BOOK) if (c.leftTab()) left++;
        check("nine tabs on the left, the new ones on the right", left == 9 && !Chapter.REVENANT.leftTab() && Chapter.SERAPH.leftTab()
                && !Chapter.NUCLEUS.leftTab() && !Chapter.DRAGON.leftTab());
    }

    static boolean capped() {
        LedgerData d = new LedgerData();
        for (int i = 0; i < Ledger.RECENT + 25; i++) Ledger.drop(d, "lava", "Flash I", i + 1, at(12, 0) + i * 3_600_000L, UTC);
        return d.recent.size() == Ledger.RECENT && d.recent.get(d.recent.size() - 1).kill == Ledger.RECENT + 25;
    }

    /** Every number high and every drop had. */
    static final String[] HELLION = {"Duplex I", "Scorched Power Crystal", "Subzero Inverter", "Wilson's Engineering Plans",
            "Paragon Shard", "Archfiend Dice", "High Class Archfiend Dice", "Flame Dye"};
    static final String[] SERAPH = {"Etherwarp Merger", "Summoning Eye", "Paragon Shard", "Enchant Rune I",
            "Exceedingly Rare Ender Artifact Upgrade", "End Stone Idol", "Judgement Core", "Byzantium Dye"};
    static final String[] ERUPTION = {"Chain of the End Times", "Severed Pincer", "Flash I", "Brimstone Handle",
            "Radioactive Vial", "Scuttler Shell", "Burnt Texts", "Carmine Dye"};

    static final String[] REVENANT = {"Beheaded Horror", "Festering Maggot", "Smite VII", "Severed Hand", "Scythe Blade",
            "Shredded Sinew", "Warden Heart", "Matcha Dye"};
    static final String[] TARANTULA = {"Tarantula Talisman", "Vial of Venom", "Fly Swatter", "Ensnared Snail",
            "Shriveled Wasp", "Digested Mosquito", "Primordial Eye", "Brick Red Dye"};
    static final String[] SVEN = {"Red Claw Egg", "Grizzly Salmon", "Bowl of Fresh Air", "Overflux Capacitor",
            "Ever Regenerating Heart", "Nature Spirit", "Slayen't Ring", "Pointy Eye", "Plasma Nucleus", "Soul of the Omega",
            "Celeste Dye"};
    static final String[] NECRON = {"Wither Shield", "Shadow Warp", "Implosion", "Necron's Handle", "Dark Claymore",
            "Necron Dye"};

    /** The retired rarity stamps (SkyBlock 0.28), and the chapters added with them. */
    static void retiredAndNew() {
        Stamp rare = Ledger.byId("scatha_rare_cut");
        check("rare cut is retired", rare != null && rare.retired());
        for (String id : List.of("scatha_choice_cut", "scatha_prime_cut", "scatha_full_set")) {
            check(id + " is retired", Ledger.byId(id).retired());
        }
        LedgerData none = new LedgerData();
        check("a retired stamp not earned is off the page", !Ledger.page(Chapter.SCATHA, none).contains(rare));
        check("the page keeps the rest", Ledger.page(Chapter.SCATHA, none).size() == Ledger.chapter(Chapter.SCATHA).size() - 4);
        check("not earned, it is not in the total either", Ledger.totalGrades(none) == Ledger.totalGrades() - 4);
        Facts old = new Facts();
        old.petsRare = 2;
        Ledger.refresh(old, none, 1000, true);
        check("an old rare pet still earns Rare Cut (backfill)", Ledger.grade(rare, none) == 1);
        check("earned, it is on the page", Ledger.page(Chapter.SCATHA, none).contains(rare));
        check("earned, it counts in the total", Ledger.totalGrades(none) == Ledger.totalGrades() - 3);
        Facts common = new Facts();
        common.petsCommon = 3;
        LedgerData fresh = new LedgerData();
        Ledger.refresh(common, fresh, 1000, false);
        check("common pets earn Fresh Cut", Ledger.grade(Ledger.byId("scatha_fresh_cut"), fresh) >= 2);
        check("common pets count in the dozen", common.pets() == 3);
        check("common pets earn no retired stamp", Ledger.grade(rare, fresh) == 0);
        for (Chapter c : List.of(Chapter.SVEN, Chapter.NECRON)) {
            check(c + " is in the book", Chapter.BOOK.contains(c) && !c.leftTab());
            check(c + " fills a page", Ledger.chapter(c).size() == 12, Ledger.chapter(c).size() + "");
        }
        Facts monarch = new Facts();
        monarch.drops.put("sven", new HashMap<>(Map.of("Ever Regenerating Heart", 3, "Soul of the Omega", 1)));
        check("one heart short of two necklaces", Ledger.value(Ledger.byId("sven_fit_for_a_monarch"), monarch, new LedgerData()) == 1);
        monarch.drops.get("sven").put("Ever Regenerating Heart", 1);
        check("one heart is not a necklace", Ledger.value(Ledger.byId("sven_fit_for_a_monarch"), monarch, new LedgerData()) == 0);
        LedgerData chest = new LedgerData();
        Ledger.kill(chest, "dungeon", at(10, 0), UTC);
        Ledger.drop(chest, "dungeon", "Implosion", 1, at(10, 0), UTC);
        check("one chest drop is not overtime", !chest.flags.containsKey("necron_overtime"));
        Ledger.kill(chest, "dungeon", at(18, 0), UTC);
        Ledger.drop(chest, "dungeon", "Wither Shield", 2, at(18, 0), UTC);
        check("overtime: two chest drops in a day", chest.flags.containsKey("necron_overtime"));
        LedgerData nextDay = new LedgerData();
        Ledger.kill(nextDay, "dungeon", at(16, 23, 0), UTC);
        Ledger.drop(nextDay, "dungeon", "Implosion", 1, at(16, 23, 0), UTC);
        Ledger.kill(nextDay, "dungeon", at(17, 1, 0), UTC);
        Ledger.drop(nextDay, "dungeon", "Implosion", 2, at(17, 1, 0), UTC);
        check("overtime: not across midnight", !nextDay.flags.containsKey("necron_overtime"));
    }

    static final String[] AUTOMATON = {"Synthetic Heart", "Control Switch", "Superlite Motor", "Robotron Reflector",
            "FTX 3070", "Electron Transmitter"};
    static final String[] NUCLEUS = {"Divan's Alloy", "Jade Dye", "Quick Claw", "Jaderald", "Gemstone Mixture",
            "Flawless Amber Gemstone", "Flawless Amethyst Gemstone", "Flawless Jade Gemstone", "Flawless Jasper Gemstone",
            "Flawless Ruby Gemstone", "Flawless Sapphire Gemstone", "Flawless Topaz Gemstone"};

    static Facts rich() {
        Facts f = new Facts();
        f.scathaKills = f.petsCommon = f.petsRare = f.petsEpic = f.petsLegendary = f.scathaWorstDry = f.scathaMisses = 99_999;
        f.corpses = f.corpseLegendaries = f.corpseDyes = f.lockets = f.corpseWorstDry = 99_999;
        f.dianaKills = 99_999;
        f.dwarvenOs = f.corpseRolls = 99_999;
        for (String n : List.of("Caged Wisp", "Frozen Scute", "Skeleton Key")) f.corpseItems.put(n, 3);
        f.dianaKillsBy.put("INQUISITOR", 99_999);
        for (String n : List.of("Brain Food", "Chimera I", "Fateful Stinger", "Manti-core", "Crown of Greed",
                "Shimmering Wool", "Minos Relic", "Mythological Dye", "Looting VII")) f.dianaDrops.put(n, 5);
        put(f, "blaze", HELLION);
        put(f, "seraph", SERAPH);
        put(f, "lava", ERUPTION);
        put(f, "shark", "Megalodon", "Great White Shark Tooth");
        put(f, "ghost", "Sorrow", "Plasma");
        f.drops.get("ghost").put("Sorrow", 99_999);
        put(f, "revenant", REVENANT);
        put(f, "tarantula", TARANTULA);
        put(f, "sven", SVEN);
        put(f, "dungeon", NECRON);
        put(f, "automaton", AUTOMATON);
        put(f, "nucleus", NUCLEUS);
        put(f, "eye", "Summoning Eye", "Awakened Summoning Eye");
        put(f, "tiki", "Tiki Mask", "Troubled Bubble", "Bobbin' Scriptures", "Aquamarine Dye");
        put(f, "boa", "Condensed Lily Pad", "Titanoboa Shed", "Snake Eyes", "Bobbin' Scriptures", "Aquamarine Dye");
        put(f, "dragon", "Dragon Claw", "Aspect of the Dragons", "Dragon Horn", "Dragon Chestplate", "Ender Dragon",
                "Pearlescent Dye");
        for (String k : List.of("tiki_fourth", "tiki_masks", "boa_head")) f.kills.put(k, 99_999L);
        put(f, "garden", "Crop Fever Uncommon", "Crop Fever Rare", "Crop Fever Crazy Rare", "Crop Fever Pray to RNGesus",
                "Copper Dye", "Wild Strawberry Dye", "Space Helmet", "Fruit Bowl");
        for (String k : List.of("automaton", "eye", "garden")) f.drops.get(k).replaceAll((t, v) -> 99_999);
        return f;
    }

    static void put(Facts f, String source, String... titles) {
        Map<String, Integer> m = new HashMap<>();
        for (String t : titles) m.put(t, 5);
        f.drops.put(source, m);
        f.kills.put(source, 99_999L);
        f.worstDry.put(source, 99_999L);
    }
}
