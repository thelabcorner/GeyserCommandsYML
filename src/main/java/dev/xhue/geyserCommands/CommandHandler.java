package dev.xhue.geyserCommands;

import org.bukkit.ChatColor;
import org.bukkit.command.Command;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.CommandSender;
import org.bukkit.command.TabCompleter;
import org.bukkit.configuration.file.FileConfiguration;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.entity.Player;
import org.jetbrains.annotations.NotNull;

import java.io.File;
import java.io.IOException;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Locale;

public class CommandHandler implements CommandExecutor, TabCompleter {
    private final GeyserCommands plugin;
    private static final String PREFIX = ChatColor.DARK_AQUA + "GeyserCommands " + ChatColor.DARK_GRAY + "| " + ChatColor.RESET;
    private static final String NO_PERMISSION = PREFIX + ChatColor.RED + "You don't have permission to use this command.";

    public CommandHandler(GeyserCommands plugin) {
        this.plugin = plugin;
    }

    private String permission(String sub) {
        return plugin.getConfig().getString(sub + "-permission", "geysercommands." + sub);
    }

    @Override
    public boolean onCommand(@NotNull CommandSender sender, @NotNull Command command, @NotNull String label, String[] args) {
        if (args.length < 1) {
            sender.sendMessage(PREFIX + ChatColor.RED + "Usage: /geysercommands <add|list|remove|reload> [args]");
            return true;
        }

        String sub = args[0].toLowerCase(Locale.ROOT);

        switch (sub) {
            case "add": {
                if (!sender.hasPermission(permission("add"))) {
                    sender.sendMessage(NO_PERMISSION);
                    return true;
                }
                String key = args.length < 2 ? null : TabCompleteFilter.normalize(args[1]);
                if (key == null) {
                    sender.sendMessage(PREFIX + ChatColor.RED + "Usage: /geysercommands add <command>");
                    return true;
                }
                File commandsFile = new File(plugin.getDataFolder(), "commands.yml");
                FileConfiguration config = YamlConfiguration.loadConfiguration(commandsFile);
                List<String> commands = new ArrayList<>(config.getStringList("bedrock-commands"));
                for (String existing : commands) {
                    if (key.equals(TabCompleteFilter.normalize(existing))) {
                        sender.sendMessage(PREFIX + ChatColor.YELLOW + "Command '" + key + "' is already in the list.");
                        return true;
                    }
                }
                commands.add(TabCompleteFilter.toYmlEntry(key));
                config.set("bedrock-commands", commands);
                try {
                    config.save(commandsFile);
                } catch (IOException e) {
                    sender.sendMessage(PREFIX + ChatColor.RED + "An error occurred while saving the command. Try deleting the commands.yml file.");
                    plugin.getLogger().warning("Could not save " + commandsFile.getPath() + ": " + e);
                    return true;
                }
                plugin.loadCommandsConfig();
                int refreshed = plugin.refreshBedrockPlayers().size();
                sender.sendMessage(PREFIX + ChatColor.GREEN + "Command '" + key + "' has been added successfully!"
                        + refreshedSuffix(refreshed));
                return true;
            }

            case "list": {
                if (!sender.hasPermission(permission("list"))) {
                    sender.sendMessage(NO_PERMISSION);
                    return true;
                }
                List<String> listCommands = plugin.getCommandsConfig().getStringList("bedrock-commands");
                if (listCommands.isEmpty()) {
                    sender.sendMessage(PREFIX + ChatColor.YELLOW + "No Bedrock commands have been added yet.");
                    return true;
                }
                sender.sendMessage(PREFIX + "\n" + ChatColor.GOLD + "Bedrock Commands List" + ChatColor.DARK_GRAY + " [" + ChatColor.GRAY + listCommands.size() + ChatColor.DARK_GRAY + "]:");
                for (String cmd : listCommands) {
                    String shown = cmd.startsWith("/") ? cmd : "/" + cmd;
                    sender.sendMessage(ChatColor.DARK_GRAY + "| " + ChatColor.GRAY + "- " + ChatColor.WHITE + shown);
                }
                return true;
            }

            case "remove": {
                if (!sender.hasPermission(permission("remove"))) {
                    sender.sendMessage(NO_PERMISSION);
                    return true;
                }
                String key = args.length < 2 ? null : TabCompleteFilter.normalize(args[1]);
                if (key == null) {
                    sender.sendMessage(PREFIX + ChatColor.RED + "Usage: /geysercommands remove <command>");
                    return true;
                }
                File commandsFile = new File(plugin.getDataFolder(), "commands.yml");
                FileConfiguration config = YamlConfiguration.loadConfiguration(commandsFile);
                List<String> commands = new ArrayList<>(config.getStringList("bedrock-commands"));
                // Removes every spelling of the entry: "spawn", "/spawn", "Spawn"
                if (!commands.removeIf(existing -> key.equals(TabCompleteFilter.normalize(existing)))) {
                    sender.sendMessage(PREFIX + ChatColor.YELLOW + "Command '" + key + "' is not in the list.");
                    return true;
                }
                config.set("bedrock-commands", commands);
                try {
                    config.save(commandsFile);
                } catch (IOException e) {
                    sender.sendMessage(PREFIX + ChatColor.RED + "An error occurred while removing the command. Try deleting the commands.yml file.");
                    plugin.getLogger().warning("Could not save " + commandsFile.getPath() + ": " + e);
                    return true;
                }
                plugin.loadCommandsConfig();
                int refreshed = plugin.refreshBedrockPlayers().size();
                sender.sendMessage(PREFIX + ChatColor.GREEN + "Command '" + key + "' has been removed successfully!"
                        + refreshedSuffix(refreshed));
                return true;
            }

            case "reload": {
                if (!sender.hasPermission(permission("reload"))) {
                    sender.sendMessage(NO_PERMISSION);
                    return true;
                }
                plugin.loadCommandsConfig();
                // Geyser rebuilds the Bedrock command list from each new Java command tree, so a resend is
                // enough. Players no longer have to rejoin.
                List<Player> refreshed = plugin.refreshBedrockPlayers();
                for (Player player : refreshed) {
                    player.sendMessage(PREFIX + ChatColor.GRAY + "Your command suggestions have been updated.");
                }
                sender.sendMessage(PREFIX + ChatColor.GREEN + "Configuration reloaded successfully!"
                        + refreshedSuffix(refreshed.size()));
                return true;
            }

            default:
                sender.sendMessage(PREFIX + ChatColor.RED + "Unknown subcommand. Usage: /geysercommands <add|list|remove|reload> [args]");
                return true;
        }
    }

    private static String refreshedSuffix(int refreshed) {
        if (refreshed == 0) {
            return "";
        }
        return ChatColor.GRAY + " Updated command suggestions for " + refreshed + " Bedrock player"
                + (refreshed == 1 ? "" : "s") + ".";
    }

    @Override
    public List<String> onTabComplete(@NotNull CommandSender sender, @NotNull Command command, @NotNull String alias, String[] args) {
        if (args.length == 1) {
            // Suggest subcommands
            List<String> subcommands = new ArrayList<>();
            for (String sub : List.of("add", "list", "remove", "reload")) {
                if (sender.hasPermission(permission(sub))) {
                    subcommands.add(sub);
                }
            }
            return subcommands;
        } else if (args.length == 2 && args[0].equalsIgnoreCase("remove") && sender.hasPermission(permission("remove"))) {
            // Suggest commands for the "remove" subcommand
            return plugin.getCommandsConfig().getStringList("bedrock-commands");
        }
        return Collections.emptyList();
    }
}
