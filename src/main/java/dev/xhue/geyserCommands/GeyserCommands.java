package dev.xhue.geyserCommands;

import dev.xhue.geyserCommands.core.CommandLists;
import dev.xhue.geyserCommands.core.GroupProvider;
import dev.xhue.geyserCommands.core.TabCompleteFilter;
import dev.xhue.geyserCommands.core.TabCompleteSettings;
import org.bukkit.command.PluginCommand;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.file.FileConfiguration;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerCommandSendEvent;
import org.bukkit.plugin.java.JavaPlugin;
import org.geysermc.floodgate.api.FloodgateApi;
import org.geysermc.geyser.api.GeyserApi;

import java.io.File;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

public class GeyserCommands extends JavaPlugin implements Listener {
    /** The plugin's earlier name. Paper kept its data in plugins/GeyserCommandsYML/. */
    static final String LEGACY_NAME = "GeyserCommandsYML";

    /** The Geyser extension's id. Running it next to this plugin filters the same list twice. */
    static final String EXTENSION_ID = "geysercommands";

    private FileConfiguration commandsConfig;
    // Raw entries as written in the files. TabCompleteFilter normalizes them exactly once: normalizing
    // twice would turn "//wand" into "wand".
    private CommandLists commandLists = CommandLists.EMPTY;
    private TabCompleteSettings settings = TabCompleteSettings.DEFAULTS;
    // LuckPerms groups for bedrock-commands-by-group; NONE when LuckPerms is not installed
    private GroupProvider groupProvider = GroupProvider.NONE;
    private boolean luckPermsPresent = false;
    // Cache plugin presence and debug status
    private boolean floodgatePresent = false;
    private boolean geyserPresent = false;
    private boolean debugEnabled = false;

    @Override
    public void onEnable() {
        // Must run before anything creates files in the new data folder
        migrateLegacyDataFolder();

        // Create default config if it doesn't exist
        saveDefaultConfig();

        // Set bstats to true by default if not present
        if (!getConfig().contains("bstats")) {
            getConfig().set("bstats", true);
            saveConfig();
        }
        boolean bstatsEnabled = getConfig().getBoolean("bstats", true);
        if (bstatsEnabled) {
            new Metrics(this, 25653);
        }

        // Check for Floodgate and Geyser *once*
        floodgatePresent = getServer().getPluginManager().isPluginEnabled("floodgate");
        geyserPresent = getServer().getPluginManager().isPluginEnabled("Geyser-Spigot");
        setUpLuckPerms();

        // Load commands configuration and cache settings
        loadCommandsConfig();

        // Register event listener
        getServer().getPluginManager().registerEvents(this, this);

        // Register command
        PluginCommand command = getCommand("geysercommands");
        if (command != null) {
            CommandHandler handler = new CommandHandler(this);
            command.setExecutor(handler);
            command.setTabCompleter(handler);
        }

        getLogger().info("GeyserCommands has been enabled!");
        if (!floodgatePresent && !geyserPresent) {
            getLogger().warning("Neither Floodgate nor Geyser-Spigot is enabled, so Bedrock players cannot be detected"
                    + " and their command list will not be changed. Install Floodgate on this server.");
        } else {
            if (floodgatePresent) getLogger().info("Floodgate API detected.");
            if (geyserPresent) getLogger().info("Geyser API detected.");
        }
        if (getServer().getPluginManager().getPlugin(LEGACY_NAME) != null) {
            getLogger().warning("The old " + LEGACY_NAME + " plugin is also installed. It registers the same"
                    + " command and filters the same list. Remove its jar from the plugins folder.");
        }
        warnIfExtensionInstalled();
    }

    /**
     * Connects to LuckPerms if it is enabled. Every LuckPerms type lives in {@link LuckPermsGroupProvider}, which is
     * only loaded here, so a missing LuckPerms never breaks this plugin.
     */
    private void setUpLuckPerms() {
        groupProvider = GroupProvider.NONE;
        luckPermsPresent = false;
        if (!getServer().getPluginManager().isPluginEnabled("LuckPerms")) {
            return;
        }
        try {
            groupProvider = LuckPermsGroupProvider.create(getLogger(), () -> debugEnabled);
            luckPermsPresent = true;
            getLogger().info("LuckPerms detected. Group lists (" + CommandLists.BY_GROUP_KEY + ") in commands.yml are enabled.");
        } catch (RuntimeException | LinkageError e) {
            getLogger().warning("LuckPerms is installed but its API could not be used, so group lists are disabled: " + e);
        }
    }

    private void warnIfExtensionInstalled() {
        if (!geyserPresent) {
            return;
        }
        try {
            if (GeyserApi.api().extensionManager().extension(EXTENSION_ID) != null) {
                getLogger().warning("The GeyserCommands Geyser extension is also installed in Geyser-Spigot. Use either"
                        + " the plugin or the extension on one server, not both. Remove the extension from"
                        + " plugins/Geyser-Spigot/extensions/.");
            }
        } catch (RuntimeException | LinkageError e) {
            if (debugEnabled) {
                getLogger().warning("Could not check Geyser's extensions: " + e);
            }
        }
    }

    /**
     * One-time copy of commands.yml and config.yml from plugins/GeyserCommandsYML/ to this plugin's data folder.
     * Runs only when the new folder has no commands.yml and the old folder does. Never overwrites a file and never
     * changes or deletes anything in the old folder. IO errors are logged and the plugin keeps loading.
     */
    private void migrateLegacyDataFolder() {
        File newFolder = getDataFolder();
        File oldFolder = new File(newFolder.getParentFile(), LEGACY_NAME);
        File oldCommands = new File(oldFolder, "commands.yml");
        File newCommands = new File(newFolder, "commands.yml");
        if (newCommands.exists() || !oldCommands.isFile()) {
            return;
        }

        getLogger().info("Found data from " + LEGACY_NAME + " in " + oldFolder.getPath() + ". Copying it to "
                + newFolder.getPath() + ".");
        if (!newFolder.isDirectory() && !newFolder.mkdirs()) {
            getLogger().warning("Could not create " + newFolder.getPath() + ". Nothing was migrated.");
            return;
        }

        List<String> migrated = new ArrayList<>();
        if (copyIfAbsent(oldCommands, newCommands)) {
            migrated.add("commands.yml");
        }
        File oldConfig = new File(oldFolder, "config.yml");
        File newConfig = new File(newFolder, "config.yml");
        if (oldConfig.isFile() && !newConfig.exists() && copyIfAbsent(oldConfig, newConfig)) {
            migrated.add("config.yml");
        }

        if (migrated.isEmpty()) {
            getLogger().warning("Migration from " + LEGACY_NAME + " copied nothing. Default files will be created.");
        } else {
            getLogger().info("Migrated " + String.join(" and ", migrated) + " from " + LEGACY_NAME + ". The old folder "
                    + oldFolder.getPath() + " was left unchanged. You can delete it after checking the new files.");
        }
    }

    private boolean copyIfAbsent(File source, File target) {
        try {
            // No REPLACE_EXISTING: if the target appeared in the meantime, this throws instead of overwriting it
            Files.copy(source.toPath(), target.toPath(), StandardCopyOption.COPY_ATTRIBUTES);
            return true;
        } catch (IOException | SecurityException e) {
            getLogger().warning("Could not copy " + source.getPath() + " to " + target.getPath() + ": " + e);
            return false;
        }
    }

    public void loadCommandsConfig() {
        // Ensure config directory exists
        if (!getDataFolder().exists()) {
            getDataFolder().mkdirs();
        }

        // Create commands.yml file if it doesn't exist
        File commandsFile = new File(getDataFolder(), "commands.yml");
        if (!commandsFile.exists()) {
            saveResource("commands.yml", false);
        }

        // Load commands configuration
        commandsConfig = YamlConfiguration.loadConfiguration(commandsFile);

        // Reload config first to get the latest value. getValues(false) does not include the jar's defaults, and the
        // shared parser's defaults are the same values.
        reloadConfig();
        settings = TabCompleteSettings.fromMap(toMap(getConfig()), message -> getLogger().warning("config.yml: " + message));
        debugEnabled = settings.debug();
        if (!settings.modeSet()) {
            getLogger().info("config.yml has no bedrock-tab-complete setting, so the default (yml) is used."
                    + " The default config.yml in the plugin jar documents the new options.");
        }

        commandLists = CommandLists.fromMap(toMap(commandsConfig), message -> getLogger().warning("commands.yml: " + message));

        List<String> normalized = TabCompleteFilter.normalizeAll(commandLists.global());
        getLogger().info("Loaded " + normalized.size() + " commands for Bedrock players from commands.yml."
                + " Tab-complete mode: " + settings.mode().name().toLowerCase(Locale.ROOT) + ".");
        if (commandLists.hasGroupLists()) {
            if (luckPermsPresent) {
                getLogger().info("Group lists for: " + String.join(", ", commandLists.byGroup().keySet()) + ".");
            } else {
                getLogger().warning(CommandLists.BY_GROUP_KEY + " is set in commands.yml, but LuckPerms is not installed,"
                        + " so the group lists are ignored.");
            }
        }
        if (debugEnabled) {
            getLogger().info("Debug mode enabled. commands.yml entries after normalizing: " + normalized);
        }
    }

    /** Converts a Bukkit configuration section to plain maps and lists for the shared parsers. */
    static Map<String, Object> toMap(ConfigurationSection section) {
        Map<String, Object> map = new LinkedHashMap<>();
        for (Map.Entry<String, Object> entry : section.getValues(false).entrySet()) {
            Object value = entry.getValue();
            map.put(entry.getKey(), value instanceof ConfigurationSection child ? toMap(child) : value);
        }
        return map;
    }

    @EventHandler
    public void onPlayerCommandSend(PlayerCommandSendEvent event) {
        TabCompleteSettings current = settings;
        if (current.mode() == TabCompleteFilter.Mode.OFF) {
            return;
        }
        Player player = event.getPlayer();
        if (!isBedrockPlayer(player)) {
            return;
        }

        // Global list plus the lists of the player's LuckPerms groups. LuckPerms is only asked when group lists exist.
        CommandLists.Selection selection = commandLists.select(player.getUniqueId(), groupProvider);

        int before = event.getCommands().size();
        // Removes entries only. Paper ignores names added to this collection.
        TabCompleteFilter.Result result = TabCompleteFilter.apply(
                current.mode(), event.getCommands(), selection.entries(), current.ignore());

        if (debugEnabled) {
            getLogger().info("Bedrock player " + player.getName() + " (mode " + current.mode().name().toLowerCase(Locale.ROOT)
                    + (selection.groups().isEmpty() ? "" : ", groups " + selection.groups())
                    + "): kept " + result.kept().size() + " of " + before + " commands: " + result.kept());
            if (!result.unmatchedYml().isEmpty()) {
                getLogger().info("commands.yml entries not sent to " + player.getName()
                        + " (not registered on this server, or the player lacks permission): " + result.unmatchedYml());
            }
        }
    }

    public boolean isBedrockPlayer(Player player) {
        boolean isFloodgatePlayer = false;
        boolean isGeyserPlayer = false;

        // Check Floodgate API only if the plugin is present
        if (floodgatePresent) {
            try {
                isFloodgatePlayer = FloodgateApi.getInstance().isFloodgatePlayer(player.getUniqueId());
            } catch (Exception | NoClassDefFoundError e) {
                // Log Floodgate check failure only if debug is enabled
                if (debugEnabled) {
                    getLogger().warning("Error checking Floodgate API for player " + player.getName() + ": " + e.getMessage());
                }
            }
        }

        // Check Geyser API only if the plugin is present and Floodgate didn't identify the player
        if (!isFloodgatePlayer && geyserPresent) {
            try {
                isGeyserPlayer = GeyserApi.api().isBedrockPlayer(player.getUniqueId());
            } catch (Exception | NoClassDefFoundError e) {
                // Log Geyser check failure only if debug is enabled
                if (debugEnabled) {
                    getLogger().warning("Error checking Geyser API for player " + player.getName() + ": " + e.getMessage());
                }
            }
        }

        // Return true if either API identifies the player as Bedrock
        return isFloodgatePlayer || isGeyserPlayer;
    }

    /**
     * Resends the command tree to every online Bedrock player. Paper fires {@link PlayerCommandSendEvent} again, so
     * the current settings are applied, and Geyser translates the new tree into a new Bedrock command list.
     *
     * @return the players that were refreshed
     */
    public List<Player> refreshBedrockPlayers() {
        List<Player> refreshed = new ArrayList<>();
        for (Player player : getServer().getOnlinePlayers()) {
            if (isBedrockPlayer(player)) {
                player.updateCommands();
                refreshed.add(player);
            }
        }
        return refreshed;
    }

    public FileConfiguration getCommandsConfig() {
        return commandsConfig;
    }

    public CommandLists getCommandLists() {
        return commandLists;
    }

    public boolean isLuckPermsPresent() {
        return luckPermsPresent;
    }
}
