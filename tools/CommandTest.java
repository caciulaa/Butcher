import com.butcher.ButcherClient;
import com.mojang.brigadier.CommandDispatcher;
import com.mojang.brigadier.context.CommandContext;
import com.mojang.brigadier.context.CommandContextBuilder;
import com.mojang.brigadier.tree.CommandNode;
import com.mojang.brigadier.tree.LiteralCommandNode;
import net.fabricmc.fabric.api.client.command.v2.FabricClientCommandSource;
import net.minecraft.network.chat.Component;

import java.lang.reflect.InvocationHandler;
import java.lang.reflect.Method;
import java.lang.reflect.Modifier;
import java.lang.reflect.Proxy;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import java.util.TreeSet;

/**
 * The whole {@code /butcher} command tree, built as the game builds it and checked against itself - no game:
 * <ul>
 *   <li>every command can be typed to its end: no word that stops at "Unknown or incomplete command";</li>
 *   <li>every level that lists its options ("/butcher test slayer - pick one:") lists exactly the words that exist
 *   under it, and under the path it says it is at - a listed word that is not a command is a dead click, a command
 *   that is not listed is one nobody finds;</li>
 *   <li>every line of {@code /butcher help} is a command that exists;</li>
 *   <li>everything the menu's "Try it" plays has its {@code /butcher test} command too (the menu is how players see
 *   a cutscene, the command is how it is replayed while working on one).</li>
 * </ul>
 * What a command does once run needs the game and is not checked here.
 *
 * The tree is registered inside {@code ButcherClient.onInitializeClient}, which needs the game; this test calls the
 * registration lambda itself (javac compiles it to a private static method taking the dispatcher), so the mod's
 * code is as it was.  java -cp build/classes/java/main;... CommandTest
 */
public final class CommandTest {
    static int passed, failed;

    static void check(boolean ok, String what) {
        if (ok) passed++;
        else {
            failed++;
            System.out.println("FAIL " + what);
        }
    }

    /** What a command said, as plain text without the colour codes. */
    static final List<String> said = new ArrayList<>();

    static FabricClientCommandSource source() {
        InvocationHandler h = (proxy, m, args) -> {
            if (m.getName().equals("sendFeedback") || m.getName().equals("sendError")) {
                said.add(((Component) args[0]).getString().replaceAll("§.", ""));
                return null;
            }
            if (m.isDefault()) return InvocationHandler.invokeDefault(proxy, m, args);
            Class<?> r = m.getReturnType();
            return r == boolean.class ? (Object) false : r == int.class ? (Object) 0 : null;
        };
        return (FabricClientCommandSource) Proxy.newProxyInstance(CommandTest.class.getClassLoader(),
                new Class<?>[]{FabricClientCommandSource.class}, h);
    }

    @SuppressWarnings("unchecked")
    static CommandDispatcher<FabricClientCommandSource> tree() throws Exception {
        CommandDispatcher<FabricClientCommandSource> dispatcher = new CommandDispatcher<>();
        Method register = null;
        for (Method m : ButcherClient.class.getDeclaredMethods()) {
            Class<?>[] p = m.getParameterTypes();
            if (Modifier.isStatic(m.getModifiers()) && p.length == 2 && p[0] == CommandDispatcher.class && m.getReturnType() == void.class) register = m;
        }
        if (register == null) throw new IllegalStateException("ButcherClient's command registration was not found - was it moved?");
        register.setAccessible(true);
        register.invoke(null, dispatcher, null);
        return dispatcher;
    }

    /** Runs a node's own command and returns what it said, or null if it needs the game. */
    static List<String> run(CommandDispatcher<FabricClientCommandSource> d, FabricClientCommandSource src, CommandNode<FabricClientCommandSource> node,
                            String path) {
        said.clear();
        try {
            CommandContext<FabricClientCommandSource> ctx = new CommandContextBuilder<>(d, src, d.getRoot(), 0).build(path);
            node.getCommand().run(ctx);
        } catch (Throwable needsTheGame) {
            return null;
        }
        return new ArrayList<>(said);
    }

    static void walk(CommandDispatcher<FabricClientCommandSource> d, FabricClientCommandSource src, CommandNode<FabricClientCommandSource> node,
                     String path, Set<String> all) {
        boolean leaf = node.getChildren().isEmpty();
        if (node.getCommand() != null) all.add(path);
        check(node.getCommand() != null, "/" + path + " stops at \"incomplete command\": it has words under it but does nothing on its own");
        if (!leaf && node.getCommand() != null) {
            List<String> out = run(d, src, node, path);
            if (out != null && !out.isEmpty() && out.get(0).contains("pick one:")) {
                String at = out.get(0).replaceAll(".*(/butcher[^-]*) - pick one:.*", "$1").trim();
                check(at.equals("/" + path), "/" + path + " says it lists \"" + at + "\"");
                Set<String> listed = new LinkedHashSet<>();
                for (String line : out.subList(1, out.size())) listed.add(line.trim().split(" ")[0]);
                Set<String> real = new TreeSet<>();
                for (CommandNode<FabricClientCommandSource> c : node.getChildren()) real.add(c.getName());
                for (String w : listed) check(real.contains(w), "/" + path + " lists \"" + w + "\", which is not a command under it");
                for (String w : real) check(listed.contains(w), "/" + path + " " + w + " exists but /" + path + " does not list it");
            }
        }
        for (CommandNode<FabricClientCommandSource> c : node.getChildren()) {
            if (c instanceof LiteralCommandNode) walk(d, src, c, path + " " + c.getName(), all);
            else all.add(path + " <" + c.getName() + ">");
        }
    }

    public static void main(String[] a) throws Exception {
        CommandDispatcher<FabricClientCommandSource> d = tree();
        FabricClientCommandSource src = source();
        CommandNode<FabricClientCommandSource> root = d.getRoot().getChild("butcher");
        check(root != null, "/butcher is registered");
        if (root == null) return;

        Set<String> all = new TreeSet<>();
        walk(d, src, root, "butcher", all);

        // /butcher help: every line it prints is a command that is there.
        List<String> help = run(d, src, root.getChild("help"), "butcher help");
        check(help != null && help.size() > 3, "/butcher help prints its list");
        if (help != null) {
            for (String line : help) {
                String t = line.trim();
                if (!t.startsWith("/butcher")) continue;
                String cmd = t.substring(1, t.indexOf(" - ")).trim();
                check(all.contains(cmd), "/butcher help lists \"/" + cmd + "\", which is not a command");
            }
        }

        // What the menu's "Try it" plays, and the command that plays the same.
        String[][] tryIt = {
                {"scatha", "butcher test scatha gemstone"}, {"vanguard", "butcher test vanguard locket"}, {"diana", "butcher test diana chimera"},
                {"nucleus", "butcher test nucleus alloy"}, {"lava", "butcher test lava vial"}, {"shark", "butcher test shark megalodon"},
                {"ghost", "butcher test ghost sorrow"}, {"automaton", "butcher test automaton"}, {"eye", "butcher test eye awakened"},
                {"garden", "butcher test garden gift"}, {"blaze", "butcher test slayer blaze duplex"}, {"seraph", "butcher test slayer enderman core"},
                {"revenant", "butcher test slayer revenant bust"}, {"tarantula", "butcher test slayer tarantula bust"},
                {"sven", "butcher test slayer sven overflux"}, {"sven", "butcher test slayer sven bust"},
                {"tiki", "butcher test tiki mask"}, {"tiki", "butcher test tiki bust"},
                {"dungeon", "butcher test necron handle"}, {"dungeon", "butcher test necron claymore"},
                {"fishing_pops", "butcher test fishing clover"},
        };
        for (String[] t : tryIt) check(all.contains(t[1]), "the menu's Try it plays \"" + t[0] + "\" but /" + t[1] + " is not a command");

        if (a.length > 0 && a[0].equals("list")) for (String p : all) System.out.println("/" + p);
        System.out.println(all.size() + " commands; " + passed + " passed, " + failed + " failed");
        if (failed > 0) System.exit(1);
    }
}
