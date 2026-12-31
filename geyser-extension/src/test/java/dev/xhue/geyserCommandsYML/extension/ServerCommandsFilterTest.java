package dev.xhue.geyserCommandsYML.extension;

import dev.xhue.geyserCommandsYML.core.TabCompleteFilter.Mode;
import it.unimi.dsi.fastutil.Hash;
import it.unimi.dsi.fastutil.objects.Object2ObjectOpenCustomHashMap;
import org.geysermc.geyser.api.event.java.ServerDefineCommandsEvent;
import org.geysermc.geyser.api.event.java.ServerDefineCommandsEvent.CommandInfo;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.TreeSet;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Rebuilds the structure JavaCommandsTranslator hands to ServerDefineCommandsEvent: a fastutil
 * Object2ObjectOpenCustomHashMap keyed by command info, merging commands with equal parameters and description,
 * whose values are the alias sets. The event gets {@code map.keySet()}.
 */
class ServerCommandsFilterTest {

    /** Like Geyser's BedrockCommandInfo: name, description and a stand-in for the parameter data. */
    private record Info(String name, String description, String params) implements CommandInfo {
    }

    /** Like Geyser's PARAM_STRATEGY: equal when description and parameters match; the name is ignored. */
    private static final Hash.Strategy<Info> PARAM_STRATEGY = new Hash.Strategy<>() {
        @Override
        public int hashCode(Info o) {
            return o == null ? 0 : Objects.hash(o.description(), o.params());
        }

        @Override
        public boolean equals(Info a, Info b) {
            if (a == b) return true;
            if (a == null || b == null) return false;
            return a.description().equals(b.description()) && a.params().equals(b.params());
        }
    };

    private static final String BUKKIT_ARGS = "[args: string]";

    /** A server tree: vanilla commands with distinct parameters, and Bukkit commands that all share one shape. */
    private static Object2ObjectOpenCustomHashMap<Info, Set<String>> geyserMap() {
        Object2ObjectOpenCustomHashMap<Info, Set<String>> map = new Object2ObjectOpenCustomHashMap<>(PARAM_STRATEGY);
        add(map, "help", "", "[page: int]");
        add(map, "tell", "", "<target> <message>");
        add(map, "minecraft:tell", "", "<target> <message>");
        add(map, "gamemode", "", "<mode> [target]");
        for (String bukkit : List.of("version", "plugins", "spawn", "essentials:spawn", "home", "essentials:home",
                "warp", "shop", "/wand", "worldedit:/wand")) {
            add(map, bukkit, "", BUKKIT_ARGS);
        }
        return map;
    }

    private static void add(Map<Info, Set<String>> map, String name, String description, String params) {
        // Same as Geyser: commands.computeIfAbsent(info, $ -> new HashSet<>()).add(name)
        map.computeIfAbsent(new Info(name, description, params), $ -> new HashSet<>()).add(name);
    }

    private static Set<String> allAliases(Map<Info, Set<String>> map) {
        Set<String> all = new TreeSet<>();
        map.values().forEach(all::addAll);
        return all;
    }

    @Test
    void geyserMergesAllBukkitCommandsIntoOneEntry() {
        Object2ObjectOpenCustomHashMap<Info, Set<String>> map = geyserMap();
        // help, tell (+minecraft:tell), gamemode, and one merged Bukkit entry
        assertEquals(4, map.size());
        // The event only shows one name per merged entry
        Set<String> names = new TreeSet<>();
        map.keySet().forEach(info -> names.add(info.name()));
        assertEquals(Set.of("help", "tell", "gamemode", "version"), names);
    }

    @Test
    void findsTheAliasSetsThroughTheKeySet() {
        Object2ObjectOpenCustomHashMap<Info, Set<String>> map = geyserMap();
        Map<CommandInfo, Set<?>> aliases = ServerCommandsFilter.aliasSets(map.keySet());
        assertNotNull(aliases);
        assertEquals(4, aliases.size());
    }

    @Test
    void ymlModeKeepsIndividualPluginCommands() {
        Object2ObjectOpenCustomHashMap<Info, Set<String>> map = geyserMap();
        ServerCommandsFilter.Outcome outcome = ServerCommandsFilter.apply(map.keySet(), Mode.YML,
                List.of("spawn", "home", "//wand", "help", "etc"), List.of());

        assertTrue(outcome.aliasLevel());
        assertEquals(Set.of("/wand", "help", "home", "spawn"), allAliases(map));
        assertEquals(List.of("etc"), outcome.result().unmatchedYml());
        // tell and gamemode entries are gone completely; the merged Bukkit entry stays with three aliases
        assertEquals(2, outcome.entriesRemoved());
        assertEquals(2, map.size());
    }

    @Test
    void noEntryIsLeftWithAnEmptyAliasSet() {
        Object2ObjectOpenCustomHashMap<Info, Set<String>> map = geyserMap();
        ServerCommandsFilter.apply(map.keySet(), Mode.YML, List.of("help"), List.of());
        // Geyser later calls entry.getValue().iterator().next() on every entry
        for (Map.Entry<Info, Set<String>> entry : map.entrySet()) {
            assertFalse(entry.getValue().isEmpty(), entry.getKey().name());
            assertNotNull(entry.getValue().iterator().next());
        }
        assertEquals(Set.of("help"), allAliases(map));
    }

    @Test
    void allModeRemovesNamespacedDuplicatesAndIgnoredCommands() {
        Object2ObjectOpenCustomHashMap<Info, Set<String>> map = geyserMap();
        ServerCommandsFilter.apply(map.keySet(), Mode.ALL, List.of(), List.of("version", "/plugins"));
        assertEquals(Set.of("/wand", "gamemode", "help", "home", "shop", "spawn", "tell", "warp"), allAliases(map));
    }

    @Test
    void neverAddsNames() {
        Object2ObjectOpenCustomHashMap<Info, Set<String>> map = geyserMap();
        Set<String> before = allAliases(map);
        ServerCommandsFilter.apply(map.keySet(), Mode.ALL, List.of("brand-new-command"), List.of());
        assertTrue(before.containsAll(allAliases(map)));
        assertFalse(allAliases(map).contains("brand-new-command"));
    }

    @Test
    void offModeChangesNothing() {
        Object2ObjectOpenCustomHashMap<Info, Set<String>> map = geyserMap();
        Set<String> before = allAliases(map);
        assertNull(ServerCommandsFilter.apply(map.keySet(), Mode.OFF, List.of("spawn"), List.of()));
        assertEquals(before, allAliases(map));
        assertEquals(4, map.size());
    }

    @Test
    void fallsBackToWholeEntriesWhenAliasesAreNotReachable() {
        // A JDK set cannot be opened by reflection, so only entry names are available
        Set<Info> plain = new LinkedHashSet<>(List.of(
                new Info("help", "", "a"), new Info("tell", "", "b"), new Info("version", "", BUKKIT_ARGS)));
        assertNull(ServerCommandsFilter.aliasSets(plain));

        ServerCommandsFilter.Outcome outcome = ServerCommandsFilter.apply(plain, Mode.YML, List.of("help", "spawn"), List.of());
        assertFalse(outcome.aliasLevel());
        List<String> names = new ArrayList<>();
        plain.forEach(info -> names.add(info.name()));
        assertEquals(List.of("help"), names);
        assertEquals(2, outcome.entriesRemoved());
    }

    @Test
    void worksWithTheRealEventClass() {
        Object2ObjectOpenCustomHashMap<Info, Set<String>> map = geyserMap();
        ServerDefineCommandsEvent event = new ServerDefineCommandsEvent(null, map.keySet());
        ServerCommandsFilter.Outcome outcome = ServerCommandsFilter.apply(event.commands(), Mode.YML, List.of("spawn"), List.of());
        assertTrue(outcome.aliasLevel());
        assertEquals(Set.of("spawn"), allAliases(map));
    }
}
