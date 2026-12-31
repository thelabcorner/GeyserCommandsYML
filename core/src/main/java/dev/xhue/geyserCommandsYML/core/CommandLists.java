package dev.xhue.geyserCommandsYML.core;

import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.TreeMap;
import java.util.UUID;
import java.util.function.Consumer;

/**
 * The contents of commands.yml: the global {@code bedrock-commands} list and the optional per-group lists under
 * {@code bedrock-commands-by-group}. Entries are kept raw (as written in the file); {@link TabCompleteFilter}
 * normalizes them.
 * <pre>
 * bedrock-commands:
 *   - "spawn"
 * bedrock-commands-by-group:
 *   vip:
 *     - "fly"
 * </pre>
 */
public final class CommandLists {

    public static final String GLOBAL_KEY = "bedrock-commands";
    public static final String BY_GROUP_KEY = "bedrock-commands-by-group";

    public static final CommandLists EMPTY = new CommandLists(List.of(), Map.of());

    private final List<String> global;
    // Lowercase group name -> raw entries, sorted by group name
    private final Map<String, List<String>> byGroup;

    private CommandLists(List<String> global, Map<String, List<String>> byGroup) {
        this.global = List.copyOf(global);
        Map<String, List<String>> groups = new TreeMap<>();
        // A group with no entries adds nothing, so it is not kept
        byGroup.forEach((group, entries) -> {
            if (!entries.isEmpty()) {
                groups.put(group, List.copyOf(entries));
            }
        });
        this.byGroup = Collections.unmodifiableMap(groups);
    }

    /**
     * Creates lists from already-parsed values. Group names are lowercased; invalid names are skipped.
     * If two names differ only in case, their lists are merged.
     */
    public static CommandLists of(List<String> global, Map<String, ? extends List<String>> byGroup) {
        Map<String, List<String>> groups = new LinkedHashMap<>();
        if (byGroup != null) {
            byGroup.forEach((name, entries) -> {
                String group = normalizeGroup(name);
                if (group != null && entries != null) {
                    groups.computeIfAbsent(group, g -> new ArrayList<>()).addAll(entries);
                }
            });
        }
        return new CommandLists(global == null ? List.of() : global, groups);
    }

    /**
     * Reads commands.yml after it has been loaded into plain maps and lists.
     *
     * @param commandsYml the top-level YAML map; null is treated as empty
     * @param warnings    receives one message per problem
     */
    public static CommandLists fromMap(Map<String, ?> commandsYml, Consumer<String> warnings) {
        List<String> global = YamlValues.stringList(commandsYml, GLOBAL_KEY, warnings);
        Map<String, List<String>> groups = new LinkedHashMap<>();
        Object section = commandsYml == null ? null : commandsYml.get(BY_GROUP_KEY);
        if (section instanceof Map<?, ?> map) {
            for (Map.Entry<?, ?> entry : map.entrySet()) {
                String name = String.valueOf(entry.getKey());
                String group = normalizeGroup(name);
                if (group == null) {
                    warnings.accept("'" + BY_GROUP_KEY + "' has an invalid group name '" + name
                            + "'. Use letters, digits, '-' and '_' only. It is ignored.");
                    continue;
                }
                List<String> entries = YamlValues.stringList(entry.getValue(), BY_GROUP_KEY + "." + name, warnings);
                groups.computeIfAbsent(group, g -> new ArrayList<>()).addAll(entries);
            }
        } else if (section != null) {
            warnings.accept("'" + BY_GROUP_KEY + "' should be a section that maps group names to lists. It is ignored.");
        }
        return of(global, groups);
    }

    /**
     * Normalizes a group name: trim and lowercase. LuckPerms stores group names in lowercase.
     *
     * @return the name, or null if it is blank or contains characters other than letters, digits, '-' and '_'
     *         (a '.' would break Bukkit's configuration paths)
     */
    public static String normalizeGroup(String raw) {
        if (raw == null) {
            return null;
        }
        String group = raw.trim().toLowerCase(Locale.ROOT);
        if (group.isEmpty()) {
            return null;
        }
        for (int i = 0; i < group.length(); i++) {
            char c = group.charAt(i);
            boolean ok = (c >= 'a' && c <= 'z') || (c >= '0' && c <= '9') || c == '-' || c == '_';
            if (!ok) {
                return null;
            }
        }
        return group;
    }

    /** The raw {@code bedrock-commands} entries. */
    public List<String> global() {
        return global;
    }

    /** The per-group lists, keyed by lowercase group name and sorted by name. */
    public Map<String, List<String>> byGroup() {
        return byGroup;
    }

    public boolean hasGroupLists() {
        return !byGroup.isEmpty();
    }

    /**
     * Returns the global entries followed by the entries of every listed group that has a list.
     * Group names are matched without regard to case. Duplicates are left in; the filter removes them.
     */
    public List<String> entriesFor(Collection<String> groups) {
        if (byGroup.isEmpty() || groups == null || groups.isEmpty()) {
            return global;
        }
        List<String> result = new ArrayList<>(global);
        for (String group : matchedGroups(groups)) {
            result.addAll(byGroup.get(group));
        }
        return result;
    }

    /**
     * Returns the entries for one player: the global list plus the lists of the groups the player is in
     * (including inherited groups, as reported by the provider).
     * <p>
     * The provider is only asked when commands.yml has group lists, so a server without group lists never calls
     * into the permissions plugin. If the provider throws, only the global list is returned.
     */
    public List<String> entriesFor(UUID playerId, GroupProvider provider) {
        return select(playerId, provider).entries();
    }

    /**
     * The entries that apply to one player, and which group lists contributed to them.
     *
     * @param entries the global entries followed by the matched groups' entries (raw)
     * @param groups  the player's groups that have a list, lowercased and sorted
     */
    public record Selection(List<String> entries, List<String> groups) {
    }

    /** Like {@link #entriesFor(UUID, GroupProvider)}, but also reports which groups matched. */
    public Selection select(UUID playerId, GroupProvider provider) {
        if (byGroup.isEmpty() || provider == null) {
            return new Selection(global, List.of());
        }
        Collection<String> groups;
        try {
            groups = provider.groups(playerId);
        } catch (RuntimeException | LinkageError e) {
            return new Selection(global, List.of());
        }
        return new Selection(entriesFor(groups), matchedGroups(groups));
    }

    /** Returns the given groups that have a list here, lowercased and sorted. */
    public List<String> matchedGroups(Collection<String> groups) {
        if (groups == null || byGroup.isEmpty()) {
            return List.of();
        }
        List<String> matched = new ArrayList<>();
        for (String raw : groups) {
            String group = normalizeGroup(raw);
            if (group != null && byGroup.containsKey(group) && !matched.contains(group)) {
                matched.add(group);
            }
        }
        Collections.sort(matched);
        return matched;
    }

    /** Returns a copy with the global list replaced. */
    public CommandLists withGlobal(List<String> entries) {
        return new CommandLists(entries, byGroup);
    }

    /** Returns a copy with one group's list replaced. An empty list removes the group. */
    public CommandLists withGroup(String group, List<String> entries) {
        String name = normalizeGroup(group);
        if (name == null) {
            throw new IllegalArgumentException("Invalid group name: " + group);
        }
        Map<String, List<String>> groups = new LinkedHashMap<>(byGroup);
        if (entries == null || entries.isEmpty()) {
            groups.remove(name);
        } else {
            groups.put(name, entries);
        }
        return new CommandLists(global, groups);
    }

    /**
     * Adds a command to a raw list unless an entry with the same normalized form is already there.
     * The new entry is written with {@link TabCompleteFilter#toYmlEntry}, so it reads back as {@code key}.
     *
     * @param entries the current raw entries
     * @param key     a normalized command (from {@link TabCompleteFilter#normalize})
     * @return the new list, or empty if the command was already listed
     */
    public static Optional<List<String>> withAdded(List<String> entries, String key) {
        List<String> result = new ArrayList<>(entries == null ? List.of() : entries);
        for (String existing : result) {
            if (key.equals(TabCompleteFilter.normalize(existing))) {
                return Optional.empty();
            }
        }
        result.add(TabCompleteFilter.toYmlEntry(key));
        return Optional.of(result);
    }

    /**
     * Removes every entry whose normalized form is {@code key} ("spawn", "/spawn" and "Spawn" all go).
     *
     * @return the new list, or empty if nothing matched
     */
    public static Optional<List<String>> withRemoved(List<String> entries, String key) {
        List<String> result = new ArrayList<>(entries == null ? List.of() : entries);
        if (!result.removeIf(existing -> key.equals(TabCompleteFilter.normalize(existing)))) {
            return Optional.empty();
        }
        return Optional.of(result);
    }

    @Override
    public boolean equals(Object o) {
        return o instanceof CommandLists other && global.equals(other.global) && byGroup.equals(other.byGroup);
    }

    @Override
    public int hashCode() {
        return 31 * global.hashCode() + byGroup.hashCode();
    }

    @Override
    public String toString() {
        return "CommandLists{global=" + global + ", byGroup=" + byGroup + "}";
    }
}
