package dev.xhue.geyserCommandsYML.extension;

import dev.xhue.geyserCommandsYML.core.CommandLists;
import dev.xhue.geyserCommandsYML.core.CommandsYamlWriter;
import dev.xhue.geyserCommandsYML.core.TabCompleteSettings;
import org.yaml.snakeyaml.LoaderOptions;
import org.yaml.snakeyaml.Yaml;
import org.yaml.snakeyaml.constructor.SafeConstructor;
import org.yaml.snakeyaml.error.YAMLException;

import java.io.IOException;
import java.io.InputStream;
import java.io.Reader;
import java.nio.charset.StandardCharsets;
import java.nio.file.AtomicMoveNotSupportedException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.function.Consumer;

/**
 * Reads and writes config.yml and commands.yml in the extension's data folder
 * (for example plugins/Geyser-Velocity/extensions/geysercommands/).
 */
final class ExtensionFiles {

    static final String CONFIG = "config.yml";
    static final String COMMANDS = "commands.yml";
    /** Defaults live under this folder in the jar, so the names cannot clash with Geyser's own resources. */
    static final String DEFAULTS_FOLDER = "geysercommands/";

    record Loaded(TabCompleteSettings settings, CommandLists lists) {
    }

    private ExtensionFiles() {
    }

    /**
     * Creates missing files from the defaults in the jar, then reads both files. A file that cannot be read or parsed
     * is reported to {@code warnings} and treated as empty, so the defaults apply.
     */
    static Loaded load(Path dataFolder, Consumer<String> warnings) {
        try {
            Files.createDirectories(dataFolder);
        } catch (IOException e) {
            warnings.accept("Could not create " + dataFolder + ": " + e);
        }
        copyDefault(dataFolder, CONFIG, warnings);
        copyDefault(dataFolder, COMMANDS, warnings);

        TabCompleteSettings settings = TabCompleteSettings.fromMap(read(dataFolder.resolve(CONFIG), warnings), warnings);
        CommandLists lists = CommandLists.fromMap(read(dataFolder.resolve(COMMANDS), warnings), warnings);
        return new Loaded(settings, lists);
    }

    /** Reads commands.yml only, for add and remove. Returns null if it cannot be read, so nothing is overwritten. */
    static CommandLists readCommands(Path dataFolder, Consumer<String> warnings) {
        Path file = dataFolder.resolve(COMMANDS);
        if (!Files.exists(file)) {
            return CommandLists.EMPTY;
        }
        try {
            return CommandLists.fromMap(parse(file), warnings);
        } catch (IOException | YAMLException | ClassCastException e) {
            warnings.accept("Could not read " + file + ": " + e.getMessage());
            return null;
        }
    }

    /** Writes commands.yml through a temporary file, so a failed write cannot leave a half-written file. */
    static void writeCommands(Path dataFolder, CommandLists lists) throws IOException {
        Files.createDirectories(dataFolder);
        Path file = dataFolder.resolve(COMMANDS);
        Path temp = dataFolder.resolve(COMMANDS + ".tmp");
        Files.writeString(temp, CommandsYamlWriter.write(lists), StandardCharsets.UTF_8);
        try {
            Files.move(temp, file, StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE);
        } catch (AtomicMoveNotSupportedException e) {
            Files.move(temp, file, StandardCopyOption.REPLACE_EXISTING);
        }
    }

    private static Map<String, Object> read(Path file, Consumer<String> warnings) {
        if (!Files.exists(file)) {
            return Map.of();
        }
        try {
            return parse(file);
        } catch (IOException | YAMLException | ClassCastException e) {
            warnings.accept("Could not read " + file + ", so its defaults are used: " + e.getMessage());
            return Map.of();
        }
    }

    private static Map<String, Object> parse(Path file) throws IOException {
        // SafeConstructor: plain maps, lists and scalars only, no arbitrary Java objects
        Yaml yaml = new Yaml(new SafeConstructor(new LoaderOptions()));
        try (Reader reader = Files.newBufferedReader(file, StandardCharsets.UTF_8)) {
            Object root = yaml.load(reader);
            if (root == null) {
                return Map.of();
            }
            if (!(root instanceof Map<?, ?> map)) {
                throw new IOException("the top level is not a section");
            }
            Map<String, Object> result = new LinkedHashMap<>();
            map.forEach((key, value) -> result.put(String.valueOf(key), value));
            return result;
        }
    }

    private static void copyDefault(Path dataFolder, String name, Consumer<String> warnings) {
        Path target = dataFolder.resolve(name);
        if (Files.exists(target)) {
            return;
        }
        try (InputStream in = ExtensionFiles.class.getClassLoader().getResourceAsStream(DEFAULTS_FOLDER + name)) {
            if (in == null) {
                warnings.accept("The default " + name + " is missing from the extension jar.");
                return;
            }
            Files.copy(in, target);
        } catch (IOException e) {
            warnings.accept("Could not create " + target + ": " + e);
        }
    }
}
