package dev.xhue.geyserCommands;

import org.bukkit.command.PluginCommand;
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
import java.util.Collections;
import java.util.List;
import java.util.Locale;

public class GeyserCommands extends JavaPlugin implements Listener {
    /** The plugin's earlier name. Paper kept its data in plugins/GeyserCommandsYML/. */
    static final String LEGACY_NAME = "GeyserCommandsYML";

    private FileConfiguration commandsConfig;
    // Raw entries as written in the files. TabCompleteFilter normalizes them exactly once: normalizing
    // twice would turn "//wand" into "wand".
    private List<String> bedrockCommands = Collections.emptyList();
    private List<String> tabCompleteIgnore = Collections.emptyList();
    private TabCompleteFilter.Mode tabCompleteMode = TabCompleteFilter.Mode.YML;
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

        // Cache debug setting *before* using it for logging
        // Reload config first to get the latest value
        reloadConfig();
        debugEnabled = getConfig().getBoolean("debug", false);

        String rawMode = getConfig().getString("bedrock-tab-complete", "yml");
        tabCompleteMode = TabCompleteFilter.Mode.parse(rawMode).orElseGet(() -> {
            getLogger().warning("Unknown bedrock-tab-complete value '" + rawMode + "' in config.yml."
                    + " Use yml, all or off. Using yml.");
            return TabCompleteFilter.Mode.YML;
        });
        if (!getConfig().isSet("bedrock-tab-complete")) {
            getLogger().info("config.yml has no bedrock-tab-complete setting, so the default (yml) is used."
                    + " The default config.yml in the plugin jar documents the new options.");
        }
        tabCompleteIgnore = List.copyOf(getConfig().getStringList("bedrock-tab-complete-ignore"));
        bedrockCommands = List.copyOf(commandsConfig.getStringList("bedrock-commands"));

        List<String> normalized = TabCompleteFilter.normalizeAll(bedrockCommands);
        getLogger().info("Loaded " + normalized.size() + " commands for Bedrock players from commands.yml."
                + " Tab-complete mode: " + tabCompleteMode.name().toLowerCase(Locale.ROOT) + ".");
        if (debugEnabled) {
            getLogger().info("Debug mode enabled. commands.yml entries after normalizing: " + normalized);
        }
    }

    @EventHandler
    public void onPlayerCommandSend(PlayerCommandSendEvent event) {
        if (tabCompleteMode == TabCompleteFilter.Mode.OFF) {
            return;
        }
        Player player = event.getPlayer();
        if (!isBedrockPlayer(player)) {
            return;
        }

        int before = event.getCommands().size();
        // Removes entries only. Paper ignores names added to this collection.
        TabCompleteFilter.Result result = TabCompleteFilter.apply(
                tabCompleteMode, event.getCommands(), bedrockCommands, tabCompleteIgnore);

        if (debugEnabled) {
            getLogger().info("Bedrock player " + player.getName() + " (mode " + tabCompleteMode.name().toLowerCase(Locale.ROOT)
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
}
