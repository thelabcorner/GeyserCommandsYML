package dev.xhue.geyserCommandsYML.core;

import dev.xhue.geyserCommandsYML.core.TabCompleteFilter.Mode;
import org.junit.jupiter.api.Test;
import org.yaml.snakeyaml.LoaderOptions;
import org.yaml.snakeyaml.Yaml;
import org.yaml.snakeyaml.constructor.SafeConstructor;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class TabCompleteSettingsTest {

    private static Map<String, Object> yaml(Object... keyValues) {
        Map<String, Object> map = new LinkedHashMap<>();
        for (int i = 0; i < keyValues.length; i += 2) {
            map.put((String) keyValues[i], keyValues[i + 1]);
        }
        return map;
    }

    @Test
    void emptyConfigGivesDefaultsWithoutWarnings() {
        List<String> warnings = new ArrayList<>();
        assertEquals(TabCompleteSettings.DEFAULTS, TabCompleteSettings.fromMap(yaml(), warnings::add));
        assertEquals(TabCompleteSettings.DEFAULTS, TabCompleteSettings.fromMap(null, warnings::add));
        assertEquals(List.of(), warnings);
    }

    @Test
    void readsAllKeys() {
        TabCompleteSettings settings = TabCompleteSettings.fromMap(yaml(
                "debug", true,
                "bedrock-tab-complete", "ALL",
                "bedrock-tab-complete-ignore", List.of("/me", "trigger")), w -> { });
        assertTrue(settings.debug());
        assertEquals(Mode.ALL, settings.mode());
        assertTrue(settings.modeSet());
        assertEquals(List.of("/me", "trigger"), settings.ignore());
    }

    @Test
    void unknownModeWarnsAndUsesYml() {
        List<String> warnings = new ArrayList<>();
        TabCompleteSettings settings = TabCompleteSettings.fromMap(yaml("bedrock-tab-complete", "everything"), warnings::add);
        assertEquals(Mode.YML, settings.mode());
        assertTrue(settings.modeSet());
        assertEquals(1, warnings.size());
    }

    @Test
    void yamlBooleanOffIsReadAsOff() {
        // Unquoted "off" is the boolean false in YAML 1.1 (SnakeYAML and Bukkit), so false must mean off
        List<String> warnings = new ArrayList<>();
        TabCompleteSettings settings = TabCompleteSettings.fromMap(yaml("bedrock-tab-complete", false), warnings::add);
        assertEquals(Mode.OFF, settings.mode());
        assertEquals(List.of(), warnings);
    }

    @Test
    void unquotedOffInARealYamlFileMeansOff() {
        for (String text : List.of("bedrock-tab-complete: off", "bedrock-tab-complete: \"off\"", "bedrock-tab-complete: OFF")) {
            Map<String, Object> map = new Yaml(new SafeConstructor(new LoaderOptions())).load(text);
            List<String> warnings = new ArrayList<>();
            assertEquals(Mode.OFF, TabCompleteSettings.fromMap(map, warnings::add).mode(), text);
            assertEquals(List.of(), warnings, text);
        }
    }

    @Test
    void unquotedOnIsRejectedWithAWarning() {
        Map<String, Object> map = new Yaml(new SafeConstructor(new LoaderOptions())).load("bedrock-tab-complete: on");
        List<String> warnings = new ArrayList<>();
        assertEquals(Mode.YML, TabCompleteSettings.fromMap(map, warnings::add).mode());
        assertEquals(1, warnings.size());
    }

    @Test
    void missingModeIsMarkedAsNotSet() {
        assertFalse(TabCompleteSettings.fromMap(yaml("debug", false), w -> { }).modeSet());
    }

    @Test
    void debugAcceptsStringsAndWarnsOnJunk() {
        List<String> warnings = new ArrayList<>();
        assertTrue(TabCompleteSettings.fromMap(yaml("debug", "true"), warnings::add).debug());
        assertFalse(TabCompleteSettings.fromMap(yaml("debug", "maybe"), warnings::add).debug());
        assertEquals(1, warnings.size());
    }

    @Test
    void ignoreThatIsNotAListWarns() {
        List<String> warnings = new ArrayList<>();
        TabCompleteSettings settings = TabCompleteSettings.fromMap(yaml("bedrock-tab-complete-ignore", "me"), warnings::add);
        assertEquals(List.of(), settings.ignore());
        assertEquals(1, warnings.size());
    }

    @Test
    void modeAsListWarns() {
        List<String> warnings = new ArrayList<>();
        TabCompleteSettings settings = TabCompleteSettings.fromMap(yaml("bedrock-tab-complete", List.of("all")), warnings::add);
        assertEquals(Mode.YML, settings.mode());
        assertFalse(settings.modeSet());
        assertEquals(1, warnings.size());
    }
}
