package dev.xhue.geyserCommandsYML.extension;

import dev.xhue.geyserCommandsYML.core.TabCompleteFilter;
import org.geysermc.geyser.api.event.java.ServerDefineCommandsEvent.CommandInfo;

import java.lang.reflect.Field;
import java.lang.reflect.Modifier;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashSet;
import java.util.IdentityHashMap;
import java.util.Iterator;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Applies {@link TabCompleteFilter} to the commands in a {@code ServerDefineCommandsEvent}.
 * <p>
 * Geyser merges Java commands that have the same parameters and description into one Bedrock command with an alias
 * list, and the event only shows one {@link CommandInfo} per merged command, named after its first alias
 * (JavaCommandsTranslator: PARAM_STRATEGY and {@code commands.computeIfAbsent(info, ...).add(name)}). Every plain
 * Bukkit/BungeeCord command has the same single text argument and an empty description, so they all end up in one
 * merged command. Filtering only by {@link CommandInfo#name()} would keep or drop all of them together.
 * <p>
 * So this class first tries to reach the alias sets: the event's set is the key set of Geyser's map, and the alias
 * sets are that map's values. That relies on Geyser internals (a fastutil key-set view that holds its map in a
 * field), so it is checked carefully and, if anything does not match, the filter falls back to whole entries by
 * name. Either way it only removes; it never adds a name.
 */
final class ServerCommandsFilter {

    /**
     * @param aliasLevel   true if individual aliases were filtered; false if whole entries were filtered by name
     * @param labelsBefore every label the server sent (aliases, or entry names in the fallback)
     * @param result       the filter result for those labels
     * @param entriesRemoved how many Bedrock command entries were removed completely
     */
    record Outcome(boolean aliasLevel, List<String> labelsBefore, TabCompleteFilter.Result result, int entriesRemoved) {
    }

    private ServerCommandsFilter() {
    }

    /**
     * Filters the event's commands in place.
     *
     * @param commands the event's {@code commands()} set
     * @param mode     the bedrock-tab-complete mode; {@link TabCompleteFilter.Mode#OFF} changes nothing
     * @param entries  the raw commands.yml entries
     * @param ignore   the raw bedrock-tab-complete-ignore entries
     * @return what happened, or null in off mode
     */
    static Outcome apply(Set<? extends CommandInfo> commands, TabCompleteFilter.Mode mode,
                         List<String> entries, List<String> ignore) {
        if (mode == TabCompleteFilter.Mode.OFF) {
            return null;
        }

        Map<CommandInfo, Set<?>> aliasSets = aliasSets(commands);
        if (aliasSets != null) {
            return filterAliases(commands, aliasSets, mode, entries, ignore);
        }
        return filterEntries(commands, mode, entries, ignore);
    }

    private static Outcome filterAliases(Set<? extends CommandInfo> commands, Map<CommandInfo, Set<?>> aliasSets,
                                         TabCompleteFilter.Mode mode, List<String> entries, List<String> ignore) {
        Set<String> labels = new LinkedHashSet<>();
        for (Set<?> aliases : aliasSets.values()) {
            for (Object alias : aliases) {
                labels.add((String) alias);
            }
        }
        TabCompleteFilter.Result result = TabCompleteFilter.compute(mode, labels, entries, ignore);
        Set<String> keep = new HashSet<>(result.kept());

        int removed = 0;
        Iterator<? extends CommandInfo> it = commands.iterator();
        while (it.hasNext()) {
            Set<?> aliases = aliasSets.get(it.next());
            aliases.removeIf(alias -> !keep.contains(alias));
            // Geyser takes the first alias as the command name, so an empty set must not stay in the map
            if (aliases.isEmpty()) {
                it.remove();
                removed++;
            }
        }
        return new Outcome(true, new ArrayList<>(labels), result, removed);
    }

    private static Outcome filterEntries(Set<? extends CommandInfo> commands, TabCompleteFilter.Mode mode,
                                         List<String> entries, List<String> ignore) {
        List<String> names = new ArrayList<>();
        for (CommandInfo info : commands) {
            names.add(info.name());
        }
        TabCompleteFilter.Result result = TabCompleteFilter.compute(mode, names, entries, ignore);
        Set<String> keep = new HashSet<>(result.kept());
        int before = commands.size();
        commands.removeIf(info -> !keep.contains(info.name()));
        return new Outcome(false, names, result, before - commands.size());
    }

    /**
     * Finds the alias set of every command in the event, or returns null if Geyser's internals do not look as
     * expected. Nothing is modified here.
     */
    static Map<CommandInfo, Set<?>> aliasSets(Set<? extends CommandInfo> commands) {
        Map<?, ?> backing = backingMap(commands);
        if (backing == null || backing.size() != commands.size()) {
            return null;
        }
        Map<CommandInfo, Set<?>> result = new IdentityHashMap<>();
        for (CommandInfo info : commands) {
            if (!(backing.get(info) instanceof Set<?> aliases) || aliases.isEmpty()) {
                return null;
            }
            for (Object alias : aliases) {
                if (!(alias instanceof String)) {
                    return null;
                }
            }
            result.put(info, aliases);
        }
        return result;
    }

    /**
     * Returns the map whose key set {@code keySet} is, by looking for an instance field of a {@link Map} type in the
     * set's class (for fastutil's {@code Object2ObjectOpenCustomHashMap.KeySet} that is the synthetic {@code this$0}).
     * JDK classes are skipped because they cannot be opened by reflection.
     */
    static Map<?, ?> backingMap(Collection<?> keySet) {
        for (Class<?> type = keySet.getClass(); type != null && type != Object.class; type = type.getSuperclass()) {
            if (type.getName().startsWith("java.")) {
                return null;
            }
            for (Field field : type.getDeclaredFields()) {
                if (Modifier.isStatic(field.getModifiers()) || !Map.class.isAssignableFrom(field.getType())) {
                    continue;
                }
                try {
                    field.setAccessible(true);
                    if (field.get(keySet) instanceof Map<?, ?> map && map.keySet().equals(keySet)) {
                        return map;
                    }
                } catch (RuntimeException | IllegalAccessException e) {
                    // InaccessibleObjectException or SecurityException: fall back to entry-level filtering
                    return null;
                }
            }
        }
        return null;
    }
}
