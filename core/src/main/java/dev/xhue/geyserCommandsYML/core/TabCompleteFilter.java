package dev.xhue.geyserCommandsYML.core;

import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.TreeSet;

/**
 * Decides which top-level command labels a Bedrock player keeps in their command suggestions.
 * <p>
 * This class does not use Bukkit, so the logic can be unit tested on its own.
 * <p>
 * Paper only applies <em>removals</em> from {@code PlayerCommandSendEvent#getCommands()}: after the event it
 * removes every original label that is no longer in the collection, and it ignores labels that were added.
 * So every result here is a subset of the server's list, and {@link #apply} only ever removes entries.
 * <p>
 * Two kinds of names are handled:
 * <ul>
 *     <li><b>Server labels</b> (from the event) are compared case-insensitively and are not otherwise changed.
 *     A label can itself start with {@code /}: WorldEdit registers {@code /wand}, which players type as
 *     {@code //wand}.</li>
 *     <li><b>Configured entries</b> (commands.yml, the ignore list) are written the way a player types them.
 *     {@link #normalize} trims them, strips one leading {@code /} and lowercases them.</li>
 * </ul>
 */
public final class TabCompleteFilter {

    /** The {@code bedrock-tab-complete} setting. */
    public enum Mode {
        /** Only commands.yml entries that the player is allowed to use. */
        YML,
        /** Everything the player is allowed to use, without namespaced duplicates or ignored labels. */
        ALL,
        /** Leave the list alone. */
        OFF;

        /**
         * Parses a config value, ignoring case and surrounding whitespace.
         *
         * @return the mode, or empty if the value is null or unknown
         */
        public static Optional<Mode> parse(String raw) {
            if (raw == null) {
                return Optional.empty();
            }
            String value = raw.trim().toUpperCase(Locale.ROOT);
            for (Mode mode : values()) {
                if (mode.name().equals(value)) {
                    return Optional.of(mode);
                }
            }
            return Optional.empty();
        }
    }

    /**
     * The outcome of a filter run.
     *
     * @param kept         labels to keep, using the server's spelling, de-duplicated and sorted
     * @param removed      labels from the input that are not kept, in input order
     * @param unmatchedYml normalized commands.yml entries that are not in the player's list (the command is not
     *                     registered, or the player lacks permission), sorted
     */
    public record Result(List<String> kept, List<String> removed, List<String> unmatchedYml) {
        public Result {
            kept = List.copyOf(kept);
            removed = List.copyOf(removed);
            unmatchedYml = List.copyOf(unmatchedYml);
        }
    }

    private TabCompleteFilter() {
    }

    /**
     * Normalizes a configured entry: trim, strip one leading {@code /}, trim again, lowercase.
     * Only one slash is stripped, so {@code //wand} becomes the WorldEdit label {@code /wand}.
     *
     * @return the normalized entry, or null if the input is null or blank
     */
    public static String normalize(String raw) {
        if (raw == null) {
            return null;
        }
        String value = raw.trim();
        if (value.startsWith("/")) {
            value = value.substring(1).trim();
        }
        if (value.isEmpty()) {
            return null;
        }
        return value.toLowerCase(Locale.ROOT);
    }

    /**
     * Returns the text to store in commands.yml for a normalized entry, so that {@code normalize(toYmlEntry(key))}
     * gives {@code key} back. A key that starts with {@code /} (a WorldEdit label such as {@code /wand}) gets the
     * typed slash back: {@code //wand}.
     */
    public static String toYmlEntry(String key) {
        return key.startsWith("/") ? "/" + key : key;
    }

    /**
     * Normalizes configured entries and drops blanks and duplicates.
     * <p>
     * Pass raw entries only. {@link #normalize} is not idempotent for entries that start with two slashes.
     *
     * @return a sorted, de-duplicated list; empty if the input is null
     */
    public static List<String> normalizeAll(Collection<String> raw) {
        Set<String> result = new TreeSet<>();
        if (raw != null) {
            for (String entry : raw) {
                String normalized = normalize(entry);
                if (normalized != null) {
                    result.add(normalized);
                }
            }
        }
        return new ArrayList<>(result);
    }

    /**
     * Returns true if {@code labelKey} looks like {@code namespace:command} and the plain {@code command} is also in
     * {@code labelKeys}. Both arguments must already be lowercase.
     */
    static boolean isNamespacedDuplicate(String labelKey, Set<String> labelKeys) {
        int colon = labelKey.indexOf(':');
        if (colon <= 0 || colon == labelKey.length() - 1) {
            return false;
        }
        return labelKeys.contains(labelKey.substring(colon + 1));
    }

    /**
     * Works out which of the player's permitted labels to keep. Does not modify its arguments.
     *
     * @param mode       the filter mode
     * @param permitted  the labels the server is about to send (already filtered by permission)
     * @param ymlEntries the commands.yml entries as written in the file (raw, not yet normalized)
     * @param ignore     the bedrock-tab-complete-ignore entries as written in the file (only used by {@link Mode#ALL})
     */
    public static Result compute(Mode mode, Collection<String> permitted, Collection<String> ymlEntries,
                                 Collection<String> ignore) {
        List<String> input = new ArrayList<>();
        if (permitted != null) {
            for (String label : permitted) {
                if (label != null) {
                    input.add(label);
                }
            }
        }

        if (mode == Mode.OFF) {
            return new Result(input, Collections.emptyList(), Collections.emptyList());
        }

        // Lowercase key -> the server's spelling. The first spelling wins if two labels differ only in case.
        Map<String, String> byKey = new LinkedHashMap<>();
        for (String label : input) {
            byKey.putIfAbsent(label.toLowerCase(Locale.ROOT), label);
        }

        Set<String> ymlKeys = new HashSet<>(normalizeAll(ymlEntries));
        Set<String> keptKeys = new TreeSet<>();

        if (mode == Mode.YML) {
            for (String key : byKey.keySet()) {
                if (ymlKeys.contains(key)) {
                    keptKeys.add(key);
                }
            }
        } else {
            Set<String> ignoreKeys = new HashSet<>(normalizeAll(ignore));
            for (String key : byKey.keySet()) {
                boolean listedInYml = ymlKeys.contains(key);
                boolean hidden = isNamespacedDuplicate(key, byKey.keySet()) || ignoreKeys.contains(key);
                if (listedInYml || !hidden) {
                    keptKeys.add(key);
                }
            }
        }

        List<String> kept = new ArrayList<>(keptKeys.size());
        Set<String> keptLabels = new HashSet<>();
        for (String key : keptKeys) {
            String label = byKey.get(key);
            kept.add(label);
            keptLabels.add(label);
        }

        List<String> removed = new ArrayList<>();
        for (String label : input) {
            if (!keptLabels.contains(label)) {
                removed.add(label);
            }
        }

        List<String> unmatched = new ArrayList<>();
        for (String key : new TreeSet<>(ymlKeys)) {
            if (!byKey.containsKey(key)) {
                unmatched.add(key);
            }
        }

        return new Result(kept, removed, unmatched);
    }

    /**
     * Runs {@link #compute} and then removes every label that is not kept from {@code commands}.
     * Nothing is ever added. In {@link Mode#OFF} the collection is not touched.
     *
     * @param commands a mutable collection, normally {@code PlayerCommandSendEvent#getCommands()}
     */
    public static Result apply(Mode mode, Collection<String> commands, Collection<String> ymlEntries,
                               Collection<String> ignore) {
        Result result = compute(mode, commands, ymlEntries, ignore);
        if (mode != Mode.OFF && !result.removed().isEmpty()) {
            Set<String> keep = new HashSet<>(result.kept());
            commands.removeIf(label -> !keep.contains(label));
        }
        return result;
    }
}
