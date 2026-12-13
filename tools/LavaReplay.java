import com.butcher.anim.EruptionTimeline.Creature;
import com.butcher.anim.EruptionTimeline.Drop;
import com.butcher.detect.DecisionLog;
import com.butcher.detect.LavaWatcher;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Instant;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Plays a records file's lava creature nametags ({@code lava_mob}: seen, changed, gone) and its fishing and slayer chat
 * lines back through the real {@link LavaWatcher} at their own times, and prints every Eruption it would open and what
 * resolved it. Usage: {@code java LavaReplay <butcher-drops.jsonl> [yyyy-mm-dd] [player name]}. Needs the game's
 * classpath and {@code build/classes/java/main} (the watcher imports Minecraft), as RevTaraReplay does.
 *
 * Records sample a nametag at most once a second on a change, so a 0 the game showed for a tick can be missed: a death
 * the replay only sees as the nametag going is judged by the watcher's "gone at 5% or less" rule, as in game.
 */
public class LavaReplay {
    record Ev(long at, String kind, JsonObject o) {
    }

    static long now;

    public static void main(String[] args) throws Exception {
        String day = args.length > 1 ? args[1] : null;
        String self = args.length > 2 ? args[2] : null;
        List<Ev> evs = new ArrayList<>();
        for (String line : Files.readAllLines(Path.of(args[0]), StandardCharsets.UTF_8)) {
            if (line.isBlank()) continue;
            JsonObject o = JsonParser.parseString(line).getAsJsonObject();
            String kind = o.get("kind").getAsString();
            if (!kind.equals("lava_mob") && !kind.equals("fishing_line") && !kind.equals("slayer_line")) continue;
            String time = o.get("time").getAsString();
            if (day != null && !time.startsWith(day)) continue;
            evs.add(new Ev(Instant.parse(time).toEpochMilli(), kind, o));
        }
        int[] opened = {0}, wins = {0};
        LavaWatcher w = new LavaWatcher(new DecisionLog(), new LavaWatcher.Listener() {
            @Override
            public void kill(Creature creature, String why) {
                opened[0]++;
                System.out.println(t(now) + "  OPEN " + creature + " pending (" + why + ")");
            }

            @Override
            public void resolve(Creature creature, Drop drop, String line) {
                if (drop.win()) wins[0]++;
                System.out.println(t(now) + "    resolved " + creature + " " + drop + (line == null ? "" : " (" + clean(line) + ")"));
            }

            @Override
            public void killKnown(Creature creature, Drop drop, String line) {
                opened[0]++;
                if (drop.win()) wins[0]++;
                System.out.println(t(now) + "  OPEN " + creature + " known " + drop + (line == null ? "" : " (" + clean(line) + ")"));
            }
        });
        w.lootShare = true;
        w.self = self;
        Map<Integer, LavaWatcher.Tag> present = new LinkedHashMap<>();
        for (Ev e : evs) {
            // The ticks between records: the watcher's timers (pending kills, packs) run on them.
            for (long step = now == 0 ? e.at : now + 50; step < e.at; step += 50) {
                now = step;
                w.afterTick(now);
            }
            now = e.at;
            w.afterTick(now);
            if (!e.kind.equals("lava_mob")) {
                String s = e.o.get("line").getAsString();
                w.onChatLine(s, now);
                continue;
            }
            int id = e.o.get("entity").getAsInt();
            String name = e.o.get("name").getAsString(), ev = e.o.get("event").getAsString();
            double d = e.o.get("distance").getAsDouble();
            present.put(id, new LavaWatcher.Tag(id, name, d * d));
            if (ev.equals("gone")) {
                w.observe(new ArrayList<>(present.values()), false, now);
                present.remove(id);
            }
            w.observe(new ArrayList<>(present.values()), false, now);
        }
        System.out.println(opened[0] + " opened, " + wins[0] + " wins");
    }

    static String clean(String s) {
        return s.replaceAll("§.", "").replaceAll("[^ -~]", "").trim();
    }

    static String t(long ms) {
        return java.time.format.DateTimeFormatter.ofPattern("MM-dd HH:mm:ss.SSS").withZone(java.time.ZoneOffset.UTC).format(Instant.ofEpochMilli(ms));
    }
}
