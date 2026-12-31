package dev.xhue.geyserCommandsYML;

import dev.xhue.geyserCommandsYML.core.CommandLists;
import dev.xhue.geyserCommandsYML.core.TabCompleteFilter;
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
import java.util.Map;
import java.util.Optional;

public class CommandHandler implements CommandExecutor, TabCompleter {
    private final GeyserCommandsYML plugin;
    private static final String PREFIX = ChatColor.DARK_AQUA + "GeyserCommandsYML " + ChatColor.DARK_GRAY + "| " + ChatColor.RESET;
    private static final String NO_PERMISSION = PREFIX + ChatColor.RED + "You don't have permission to use this command.";
    private static final String USAGE = "Usage: /geysercommands <add|list|remove|reload> [args]";

    public CommandHandler(GeyserCommandsYML plugin) {
        this.plugin = plugin;
    }

    private String permission(String sub) {
        return plugin.getConfig().getString(sub + "-permission", "geysercommands." + sub);
    }

    @Override
    public boolean onCommand(@NotNull CommandSender sender, @NotNull Command command, @NotNull String label, String[] args) {
        if (args.length < 1) {
            sender.sendMessage(PREFIX + ChatColor.RED + USAGE);
            return true;
        }

        String sub = args[0].toLowerCase(Locale.ROOT);
        switch (sub) {
            case "add", "remove" -> edit(sender, args, sub.equals("add"));
            case "list" -> list(sender);
            case "reload" -> reload(sender);
            default -> sender.sendMessage(PREFIX + ChatColor.RED + "Unknown subcommand. " + USAGE);
        }
        return true;
    }

    /** /geysercommands add|remove <command> [group] */
    private void edit(CommandSender sender, String[] args, boolean add) {
        String sub = add ? "add" : "remove";
        if (!sender.hasPermission(permission(sub))) {
            sender.sendMessage(NO_PERMISSION);
            return;
        }
        String key = args.length < 2 ? null : TabCompleteFilter.normalize(args[1]);
        if (key == null || args.length > 3) {
            sender.sendMessage(PREFIX + ChatColor.RED + "Usage: /geysercommands " + sub + " <command> [group]");
            return;
        }
        String group = null;
        if (args.length == 3) {
            group = CommandLists.normalizeGroup(args[2]);
            if (group == null) {
                sender.sendMessage(PREFIX + ChatColor.RED + "Invalid group name '" + args[2]
                        + "'. Use letters, digits, '-' and '_' only.");
                return;
            }
        }
        String path = group == null ? CommandLists.GLOBAL_KEY : CommandLists.BY_GROUP_KEY + "." + group;
        String where = group == null ? "the list" : "the list for group " + group;

        // Edit through Bukkit's YAML API, which keeps the comments in commands.yml
        File commandsFile = new File(plugin.getDataFolder(), "commands.yml");
        FileConfiguration config = YamlConfiguration.loadConfiguration(commandsFile);
        List<String> current = config.getStringList(path);
        Optional<List<String>> changed = add ? CommandLists.withAdded(current, key) : CommandLists.withRemoved(current, key);
        if (changed.isEmpty()) {
            sender.sendMessage(PREFIX + ChatColor.YELLOW + "Command '" + key + "' is " + (add ? "already" : "not") + " in " + where + ".");
            return;
        }
        // An empty group list is removed rather than left as [], and so is an empty group section
        config.set(path, group != null && changed.get().isEmpty() ? null : changed.get());
        if (group != null && config.getConfigurationSection(CommandLists.BY_GROUP_KEY) != null
                && config.getConfigurationSection(CommandLists.BY_GROUP_KEY).getKeys(false).isEmpty()) {
            config.set(CommandLists.BY_GROUP_KEY, null);
        }
        try {
            config.save(commandsFile);
        } catch (IOException e) {
            sender.sendMessage(PREFIX + ChatColor.RED + "An error occurred while saving commands.yml. Try deleting the commands.yml file.");
            plugin.getLogger().warning("Could not save " + commandsFile.getPath() + ": " + e);
            return;
        }
        plugin.loadCommandsConfig();
        int refreshed = plugin.refreshBedrockPlayers().size();
        sender.sendMessage(PREFIX + ChatColor.GREEN + "Command '" + key + "' has been " + (add ? "added to " : "removed from ")
                + where + "." + refreshedSuffix(refreshed));
        if (group != null && !plugin.isLuckPermsPresent()) {
            sender.sendMessage(PREFIX + ChatColor.YELLOW + "LuckPerms is not installed, so group lists are not used.");
        }
    }

    private void list(CommandSender sender) {
        if (!sender.hasPermission(permission("list"))) {
            sender.sendMessage(NO_PERMISSION);
            return;
        }
        CommandLists lists = plugin.getCommandLists();
        if (lists.global().isEmpty() && !lists.hasGroupLists()) {
            sender.sendMessage(PREFIX + ChatColor.YELLOW + "No Bedrock commands have been added yet.");
            return;
        }
        sender.sendMessage(PREFIX + "\n" + ChatColor.GOLD + "Bedrock Commands List" + ChatColor.DARK_GRAY + " ["
                + ChatColor.GRAY + lists.global().size() + ChatColor.DARK_GRAY + "]:");
        sendEntries(sender, lists.global());

        for (Map.Entry<String, List<String>> group : lists.byGroup().entrySet()) {
            sender.sendMessage(ChatColor.GOLD + "Group " + ChatColor.WHITE + group.getKey() + ChatColor.DARK_GRAY + " ["
                    + ChatColor.GRAY + group.getValue().size() + ChatColor.DARK_GRAY + "]"
                    + (plugin.isLuckPermsPresent() ? "" : ChatColor.YELLOW + " (ignored: LuckPerms is not installed)")
                    + ChatColor.DARK_GRAY + ":");
            sendEntries(sender, group.getValue());
        }
    }

    private static void sendEntries(CommandSender sender, List<String> entries) {
        for (String cmd : entries) {
            String shown = cmd.startsWith("/") ? cmd : "/" + cmd;
            sender.sendMessage(ChatColor.DARK_GRAY + "| " + ChatColor.GRAY + "- " + ChatColor.WHITE + shown);
        }
    }

    private void reload(CommandSender sender) {
        if (!sender.hasPermission(permission("reload"))) {
            sender.sendMessage(NO_PERMISSION);
            return;
        }
        plugin.loadCommandsConfig();
        // Geyser rebuilds the Bedrock command list from each new Java command tree, so a resend is
        // enough. Players no longer have to rejoin.
        List<Player> refreshed = plugin.refreshBedrockPlayers();
        for (Player player : refreshed) {
            player.sendMessage(PREFIX + ChatColor.GRAY + "Your command suggestions have been updated.");
        }
        sender.sendMessage(PREFIX + ChatColor.GREEN + "Configuration reloaded successfully!" + refreshedSuffix(refreshed.size()));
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
        }
        boolean add = args[0].equalsIgnoreCase("add");
        boolean remove = args[0].equalsIgnoreCase("remove");
        if (!(add && sender.hasPermission(permission("add"))) && !(remove && sender.hasPermission(permission("remove")))) {
            return Collections.emptyList();
        }
        CommandLists lists = plugin.getCommandLists();
        if (args.length == 2 && remove) {
            // Commands from every list, so "remove <command> <group>" can be completed too
            List<String> entries = new ArrayList<>(lists.global());
            lists.byGroup().values().forEach(entries::addAll);
            return entries.stream().distinct().toList();
        }
        if (args.length == 3) {
            // Existing group names
            return new ArrayList<>(lists.byGroup().keySet());
        }
        return Collections.emptyList();
    }
}
