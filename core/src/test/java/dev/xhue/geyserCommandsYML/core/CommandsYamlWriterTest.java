package dev.xhue.geyserCommandsYML.core;

import org.junit.jupiter.api.Test;
import org.yaml.snakeyaml.LoaderOptions;
import org.yaml.snakeyaml.Yaml;
import org.yaml.snakeyaml.constructor.SafeConstructor;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class CommandsYamlWriterTest {

    @SuppressWarnings("unchecked")
    private static CommandLists parse(String text) {
        Map<String, Object> map = new Yaml(new SafeConstructor(new LoaderOptions())).load(text);
        List<String> warnings = new ArrayList<>();
        CommandLists lists = CommandLists.fromMap(map, warnings::add);
        assertEquals(List.of(), warnings);
        return lists;
    }

    @Test
    void roundTripsGlobalAndGroups() {
        CommandLists lists = CommandLists.of(List.of("spawn", "//wand", "essentials:home"),
                Map.of("vip", List.of("fly"), "123", List.of("nick"), "true", List.of("kit")));
        assertEquals(lists, parse(CommandsYamlWriter.write(lists)));
    }

    @Test
    void quotesValuesThatYamlWouldOtherwiseChange() {
        // yes/no/on/off/true/123/null would become booleans, numbers or null if left unquoted
        List<String> tricky = List.of("yes", "off", "true", "123", "null", "~", "#hash", "a: b", "say \"hi\"",
                "back\\slash", "- dash", "[x]", "{y}", "*star", "&amp", "!bang", "%pct", "@at", "`tick`");
        CommandLists lists = CommandLists.of(tricky, Map.of());
        assertEquals(lists, parse(CommandsYamlWriter.write(lists)));
    }

    @Test
    void emptyGlobalListIsWrittenAsEmptyList() {
        String text = CommandsYamlWriter.write(CommandLists.EMPTY);
        assertTrue(text.contains("bedrock-commands: []"), text);
        assertFalse(text.contains("bedrock-commands-by-group"), text);
        assertEquals(CommandLists.EMPTY, parse(text));
    }

    @Test
    void quoteEscapesControlCharacters() {
        assertEquals("\"a\\tb\\nc\"", CommandsYamlWriter.quote("a\tb\nc"));
        assertEquals("\"\\x01\"", CommandsYamlWriter.quote("\u0001"));
    }
}
