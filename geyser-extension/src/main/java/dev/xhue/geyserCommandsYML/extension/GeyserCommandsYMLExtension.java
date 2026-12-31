package dev.xhue.geyserCommandsYML.extension;

import dev.xhue.geyserCommandsYML.core.CommandLists;
import dev.xhue.geyserCommandsYML.core.TabCompleteFilter;
import dev.xhue.geyserCommandsYML.core.TabCompleteSettings;
import org.geysermc.event.subscribe.Subscribe;
import org.geysermc.geyser.api.command.Command;
import org.geysermc.geyser.api.command.CommandSource;
import org.geysermc.geyser.api.event.java.ServerDefineCommandsEvent;
import org.geysermc.geyser.api.event.lifecycle.GeyserDefineCommandsEvent;
import org.geysermc.geyser.api.event.lifecycle.GeyserPostReloadEvent;
import org.geysermc.geyser.api.event.lifecycle.GeyserPreInitializeEvent;
import org.geysermc.geyser.api.extension.Extension;

import java.io.IOException;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;

/**
 * Geyser extension version of GeyserCommandsYML, for platforms where the Paper plugin cannot run: Geyser Standalone,
 * Geyser-BungeeCord and Geyser-Velocity (it also works on Geyser-Spigot).
 * <p>
 * It filters the commands Geyser is about to send to a Bedrock player, using the same modes and files as the Paper
 * plugin. The Java server has already removed commands the player lacks permission for.
 */
public class GeyserCommandsYMLExtension implements Extension {

    private volatile ExtensionFiles.Loaded state =
            new ExtensionFiles.Loaded(TabCompleteSettings.DEFAULTS, CommandLists.EMPTY);
    private volatile boolean warnedEntryLevel = false;

    @Subscribe
    public void onPreInitialize(GeyserPreInitializeEvent event) {
        load();
    }

    @Subscribe
    public void onPostReload(GeyserPostReloadEvent event) {
        // /geyser reload also reloads this extension's files
        load();
    }

    private synchronized ExtensionFiles.Loaded load() {
        ExtensionFiles.Loaded loaded = ExtensionFiles.load(dataFolder(), message -> logger().warning(message));
        state = loaded;
        TabCompleteSettings settings = loaded.settings();
        int count = TabCompleteFilter.normalizeAll(loaded.lists().global()).size();
        logger().info("Loaded " + count + " commands for Bedrock players from commands.yml. Tab-complete mode: "
                + settings.mode().name().toLowerCase(Locale.ROOT) + ".");
        if (loaded.lists().hasGroupLists()) {
            logger().info(CommandLists.BY_GROUP_KEY + " is only used by the Paper plugin with LuckPerms."
                    + " The extension ignores it.");
        }
        return loaded;
    }

    @Subscribe
    public void onServerDefineCommands(ServerDefineCommandsEvent event) {
        ExtensionFiles.Loaded current = state;
        TabCompleteSettings settings = current.settings();
        ServerCommandsFilter.Outcome outcome;
        try {
            outcome = ServerCommandsFilter.apply(event.commands(), settings.mode(), current.lists().global(),
                    settings.ignore());
        } catch (RuntimeException e) {
            // Never break Geyser's command translation: if filtering fails, the player gets the unfiltered list
            logger().error("Could not filter the command list for " + event.connection().bedrockUsername(), e);
            return;
        }
        if (outcome == null) {
            return;
        }

        if (!outcome.aliasLevel() && !warnedEntryLevel) {
            warnedEntryLevel = true;
            logger().warning("This Geyser version does not expose individual command aliases, so commands that Geyser"
                    + " merges into one entry (most plugin commands) can only be kept or hidden together.");
        }
        if (settings.debug()) {
            logger().info("Bedrock player " + event.connection().bedrockUsername() + " (mode "
                    + settings.mode().name().toLowerCase(Locale.ROOT) + ", "
                    + (outcome.aliasLevel() ? "per command" : "per merged entry") + "): kept "
                    + outcome.result().kept().size() + " of " + outcome.labelsBefore().size() + ": "
                    + outcome.result().kept());
            if (!outcome.result().unmatchedYml().isEmpty()) {
                logger().info("commands.yml entries not sent (not on the server, or no permission): "
                        + outcome.result().unmatchedYml());
            }
        }
    }

    @Subscribe
    public void onDefineCommands(GeyserDefineCommandsEvent event) {
        event.register(command("add", "Add a command to the Bedrock command list", (source, args) -> edit(source, args, true)));
        event.register(command("remove", "Remove a command from the Bedrock command list", (source, args) -> edit(source, args, false)));
        event.register(command("list", "Show the Bedrock command list", this::list));
        event.register(command("reload", "Reload config.yml and commands.yml", this::reload));
    }

    @FunctionalInterface
    private interface Handler {
        void handle(CommandSource source, String[] args);
    }

    private Command command(String name, String description, Handler handler) {
        return Command.builder(this)
                .source(CommandSource.class)
                .name(name)
                .description(description)
                .permission("geysercommands." + name)
                .executor((source, command, args) -> handler.handle(source, args))
                .build();
    }

    private void edit(CommandSource source, String[] args, boolean add) {
        String usage = "Usage: /" + rootCommand() + (add ? " add" : " remove") + " <command>";
        String key = args.length < 1 ? null : TabCompleteFilter.normalize(args[0]);
        if (key == null) {
            source.sendMessage(usage);
            return;
        }
        synchronized (this) {
            CommandLists lists = ExtensionFiles.readCommands(dataFolder(), message -> logger().warning(message));
            if (lists == null) {
                source.sendMessage("commands.yml could not be read, so it was not changed. See the console.");
                return;
            }
            Optional<List<String>> changed = add
                    ? CommandLists.withAdded(lists.global(), key)
                    : CommandLists.withRemoved(lists.global(), key);
            if (changed.isEmpty()) {
                source.sendMessage("Command '" + key + "' is " + (add ? "already" : "not") + " in the list.");
                return;
            }
            try {
                ExtensionFiles.writeCommands(dataFolder(), lists.withGlobal(changed.get()));
            } catch (IOException e) {
                logger().error("Could not save commands.yml", e);
                source.sendMessage("Could not save commands.yml. See the console.");
                return;
            }
            load();
        }
        source.sendMessage("Command '" + key + "' has been " + (add ? "added" : "removed") + ". "
                + "It applies the next time the server sends its command list (rejoin, server switch, or a permission change).");
    }

    private void list(CommandSource source, String[] args) {
        CommandLists lists = state.lists();
        if (lists.global().isEmpty()) {
            source.sendMessage("No Bedrock commands have been added yet.");
        } else {
            source.sendMessage("Bedrock commands (" + lists.global().size() + "):");
            for (String entry : lists.global()) {
                source.sendMessage(" - " + (entry.startsWith("/") ? entry : "/" + entry));
            }
        }
        for (Map.Entry<String, List<String>> group : lists.byGroup().entrySet()) {
            source.sendMessage("Group " + group.getKey() + " (Paper plugin only, ignored here): " + group.getValue());
        }
    }

    private void reload(CommandSource source, String[] args) {
        ExtensionFiles.Loaded loaded = load();
        source.sendMessage("Reloaded. Mode: " + loaded.settings().mode().name().toLowerCase(Locale.ROOT)
                + ". It applies the next time the server sends its command list (rejoin, server switch, or a permission change).");
    }
}
