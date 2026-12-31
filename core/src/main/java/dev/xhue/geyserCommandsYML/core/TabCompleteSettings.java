package dev.xhue.geyserCommandsYML.core;

import java.util.List;
import java.util.Map;
import java.util.function.Consumer;

/**
 * The tab-complete settings from config.yml that the Paper plugin and the Geyser extension share.
 * Platform-specific keys (bstats and the permission keys on Paper) are read by each platform itself.
 *
 * @param debug   extra logging
 * @param mode    the bedrock-tab-complete mode
 * @param modeSet false if config.yml has no bedrock-tab-complete key, so the default was used
 * @param ignore  the raw bedrock-tab-complete-ignore entries
 */
public record TabCompleteSettings(boolean debug, TabCompleteFilter.Mode mode, boolean modeSet, List<String> ignore) {

    public static final String DEBUG_KEY = "debug";
    public static final String MODE_KEY = "bedrock-tab-complete";
    public static final String IGNORE_KEY = "bedrock-tab-complete-ignore";

    /** The values used when config.yml is empty. They match the default config.yml. */
    public static final TabCompleteSettings DEFAULTS = new TabCompleteSettings(false, TabCompleteFilter.Mode.YML, false, List.of());

    public TabCompleteSettings {
        ignore = List.copyOf(ignore);
    }

    /**
     * Reads the settings from a loaded config.yml. Problems are reported to {@code warnings} and the default is used
     * for that key. Missing keys use the defaults silently.
     *
     * @param config   the top-level YAML map; null is treated as empty
     * @param warnings receives one message per problem
     */
    public static TabCompleteSettings fromMap(Map<String, ?> config, Consumer<String> warnings) {
        boolean debug = YamlValues.bool(config, DEBUG_KEY, false, warnings);

        // YAML 1.1 (SnakeYAML, Bukkit) reads an unquoted "off" as the boolean false, so accept that as off
        if (config != null && Boolean.FALSE.equals(config.get(MODE_KEY))) {
            return new TabCompleteSettings(debug, TabCompleteFilter.Mode.OFF, true,
                    YamlValues.stringList(config, IGNORE_KEY, warnings));
        }

        String rawMode = YamlValues.string(config, MODE_KEY, warnings);
        TabCompleteFilter.Mode mode = TabCompleteFilter.Mode.YML;
        if (rawMode != null) {
            mode = TabCompleteFilter.Mode.parse(rawMode).orElseGet(() -> {
                warnings.accept("Unknown " + MODE_KEY + " value '" + rawMode + "'. Use yml, all or off. Using yml.");
                return TabCompleteFilter.Mode.YML;
            });
        }

        List<String> ignore = YamlValues.stringList(config, IGNORE_KEY, warnings);
        return new TabCompleteSettings(debug, mode, rawMode != null, ignore);
    }
}
