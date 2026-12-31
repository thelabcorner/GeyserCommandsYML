package dev.xhue.geyserCommandsYML.core;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.function.Consumer;

/**
 * Reads values from a YAML document that has already been loaded into plain Java objects (maps, lists, strings,
 * numbers, booleans). Both SnakeYAML and Bukkit's configuration API can produce that shape, so this class needs
 * neither of them.
 */
final class YamlValues {

    private YamlValues() {
    }

    /**
     * Reads a list of strings. Scalars inside the list are converted with {@link String#valueOf}, like Bukkit's
     * {@code getStringList}. Null entries and nested lists or maps are skipped with a warning.
     *
     * @return the list, or an empty list if the key is missing or null
     */
    static List<String> stringList(Map<String, ?> map, String key, Consumer<String> warnings) {
        Object value = map == null ? null : map.get(key);
        return stringList(value, key, warnings);
    }

    static List<String> stringList(Object value, String key, Consumer<String> warnings) {
        if (value == null) {
            return Collections.emptyList();
        }
        if (!(value instanceof List<?> list)) {
            warnings.accept("'" + key + "' should be a list, but it is " + describe(value) + ". It is ignored.");
            return Collections.emptyList();
        }
        List<String> result = new ArrayList<>(list.size());
        for (Object element : list) {
            if (element instanceof String || element instanceof Number || element instanceof Boolean
                    || element instanceof Character) {
                result.add(String.valueOf(element));
            } else {
                warnings.accept("'" + key + "' contains " + describe(element) + ", which is not a command. It is ignored.");
            }
        }
        return result;
    }

    /** Reads a boolean. Accepts YAML booleans and the strings "true" and "false". */
    static boolean bool(Map<String, ?> map, String key, boolean fallback, Consumer<String> warnings) {
        Object value = map == null ? null : map.get(key);
        if (value == null) {
            return fallback;
        }
        if (value instanceof Boolean b) {
            return b;
        }
        if (value instanceof String s) {
            if (s.trim().equalsIgnoreCase("true")) {
                return true;
            }
            if (s.trim().equalsIgnoreCase("false")) {
                return false;
            }
        }
        warnings.accept("'" + key + "' should be true or false, but it is " + describe(value) + ". Using " + fallback + ".");
        return fallback;
    }

    /** Reads a scalar as a string, or returns null if the key is missing. Lists and maps give a warning. */
    static String string(Map<String, ?> map, String key, Consumer<String> warnings) {
        Object value = map == null ? null : map.get(key);
        if (value == null) {
            return null;
        }
        if (value instanceof List<?> || value instanceof Map<?, ?>) {
            warnings.accept("'" + key + "' should be a single value, but it is " + describe(value) + ". It is ignored.");
            return null;
        }
        return String.valueOf(value);
    }

    static String describe(Object value) {
        if (value == null) {
            return "empty";
        }
        if (value instanceof List<?>) {
            return "a list";
        }
        if (value instanceof Map<?, ?>) {
            return "a section";
        }
        return "'" + value + "'";
    }
}
