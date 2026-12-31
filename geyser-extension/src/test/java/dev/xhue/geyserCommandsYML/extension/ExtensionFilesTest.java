package dev.xhue.geyserCommandsYML.extension;

import dev.xhue.geyserCommandsYML.core.CommandLists;
import dev.xhue.geyserCommandsYML.core.TabCompleteFilter.Mode;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ExtensionFilesTest {

    @Test
    void createsDefaultFilesAndReadsThem(@TempDir Path dir) {
        List<String> warnings = new ArrayList<>();
        ExtensionFiles.Loaded loaded = ExtensionFiles.load(dir.resolve("geysercommands"), warnings::add);

        assertEquals(List.of(), warnings);
        assertTrue(Files.exists(dir.resolve("geysercommands/config.yml")));
        assertTrue(Files.exists(dir.resolve("geysercommands/commands.yml")));
        assertEquals(Mode.YML, loaded.settings().mode());
        assertFalse(loaded.settings().debug());
        assertEquals(List.of(), loaded.settings().ignore());
        // The same default list as the Paper plugin
        assertEquals(List.of("help", "spawn", "warp", "shop", "vote", "tpa", "home", "sethome", "rtp", "wild", "etc"),
                loaded.lists().global());
        assertFalse(loaded.lists().hasGroupLists());
    }

    @Test
    void readsAPaperPluginConfigCopiedOver(@TempDir Path dir) throws IOException {
        // A Paper config.yml, with keys the extension does not use
        Files.writeString(dir.resolve("config.yml"), """
                debug: true
                bstats: true
                bedrock-tab-complete: all
                bedrock-tab-complete-ignore:
                  - "/me"
                reload-permission: geysercommands.reload
                """);
        Files.writeString(dir.resolve("commands.yml"), """
                bedrock-commands:
                  - "spawn"
                bedrock-commands-by-group:
                  vip:
                    - "fly"
                """);
        List<String> warnings = new ArrayList<>();
        ExtensionFiles.Loaded loaded = ExtensionFiles.load(dir, warnings::add);
        assertEquals(List.of(), warnings);
        assertEquals(Mode.ALL, loaded.settings().mode());
        assertTrue(loaded.settings().debug());
        assertEquals(List.of("/me"), loaded.settings().ignore());
        assertEquals(List.of("spawn"), loaded.lists().global());
        assertEquals(Map.of("vip", List.of("fly")), loaded.lists().byGroup());
    }

    @Test
    void brokenYamlWarnsAndUsesDefaults(@TempDir Path dir) throws IOException {
        Files.writeString(dir.resolve("config.yml"), "bedrock-tab-complete: [unclosed");
        Files.writeString(dir.resolve("commands.yml"), "- just\n- a list\n");
        List<String> warnings = new ArrayList<>();
        ExtensionFiles.Loaded loaded = ExtensionFiles.load(dir, warnings::add);
        assertEquals(2, warnings.size(), warnings.toString());
        assertEquals(Mode.YML, loaded.settings().mode());
        assertEquals(List.of(), loaded.lists().global());
    }

    @Test
    void writeThenReadKeepsGroupLists(@TempDir Path dir) throws IOException {
        CommandLists lists = CommandLists.of(List.of("spawn", "//wand"), Map.of("vip", List.of("fly")));
        ExtensionFiles.writeCommands(dir, lists);
        assertEquals(lists, ExtensionFiles.readCommands(dir, w -> { }));
        assertFalse(Files.exists(dir.resolve("commands.yml.tmp")));
    }

    @Test
    void unreadableCommandsFileIsNotOverwritten(@TempDir Path dir) throws IOException {
        Path file = dir.resolve("commands.yml");
        Files.writeString(file, "bedrock-commands: [unclosed", StandardCharsets.UTF_8);
        List<String> warnings = new ArrayList<>();
        assertNull(ExtensionFiles.readCommands(dir, warnings::add));
        assertEquals(1, warnings.size());
        assertEquals("bedrock-commands: [unclosed", Files.readString(file));
    }

    @Test
    void missingCommandsFileReadsAsEmpty(@TempDir Path dir) {
        assertEquals(CommandLists.EMPTY, ExtensionFiles.readCommands(dir, w -> { }));
    }
}
