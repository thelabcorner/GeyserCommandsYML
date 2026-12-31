package dev.xhue.geyserCommandsYML;

import dev.xhue.geyserCommandsYML.core.GroupProvider;
import net.luckperms.api.LuckPerms;
import net.luckperms.api.LuckPermsProvider;
import net.luckperms.api.context.ContextManager;
import net.luckperms.api.model.group.Group;
import net.luckperms.api.model.user.User;
import net.luckperms.api.query.Flag;
import net.luckperms.api.query.QueryOptions;

import java.util.Collection;
import java.util.LinkedHashSet;
import java.util.Set;
import java.util.UUID;
import java.util.function.BooleanSupplier;
import java.util.logging.Logger;

/**
 * Group lookup through the LuckPerms API. This is the only class that refers to LuckPerms types, and it is only
 * loaded when the LuckPerms plugin is enabled, so the plugin still loads when LuckPerms is missing.
 * <p>
 * The LuckPerms API is used instead of {@code player.hasPermission("group.<name>")}, because a player with the
 * {@code *} permission (or op, with some setups) passes every such check and would get every group's list.
 */
final class LuckPermsGroupProvider implements GroupProvider {

    private final LuckPerms luckPerms;
    private final Logger logger;
    private final BooleanSupplier debug;
    private volatile boolean warned = false;

    private LuckPermsGroupProvider(LuckPerms luckPerms, Logger logger, BooleanSupplier debug) {
        this.luckPerms = luckPerms;
        this.logger = logger;
        this.debug = debug;
    }

    /**
     * @throws IllegalStateException if the LuckPerms API is not loaded yet
     */
    static GroupProvider create(Logger logger, BooleanSupplier debug) {
        return new LuckPermsGroupProvider(LuckPermsProvider.get(), logger, debug);
    }

    /**
     * Returns the player's groups, including groups inherited through other groups, in the player's current
     * contexts (for example world-specific membership).
     */
    @Override
    public Collection<String> groups(UUID playerId) {
        try {
            User user = luckPerms.getUserManager().getUser(playerId);
            if (user == null) {
                if (debug.getAsBoolean()) {
                    logger.info("LuckPerms has no data loaded for " + playerId + ", so no group lists apply.");
                }
                return Set.of();
            }
            ContextManager contexts = luckPerms.getContextManager();
            QueryOptions options = contexts.getQueryOptions(user).orElseGet(contexts::getStaticQueryOptions);
            // Walk the whole inheritance tree, not only the directly assigned groups
            options = options.toBuilder().flag(Flag.RESOLVE_INHERITANCE, true).build();

            // Inherited groups only. The "primary group" is not used: with LuckPerms' stored primary group setting it
            // can name a group the player does not actually inherit.
            Set<String> names = new LinkedHashSet<>();
            for (Group group : user.getInheritedGroups(options)) {
                names.add(group.getName());
            }
            return names;
        } catch (RuntimeException | LinkageError e) {
            if (!warned) {
                warned = true;
                logger.warning("Could not read LuckPerms groups, so group lists are skipped: " + e);
            }
            return Set.of();
        }
    }
}
