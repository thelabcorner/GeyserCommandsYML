package dev.xhue.geyserCommandsYML.core;

import java.util.Collection;
import java.util.Set;
import java.util.UUID;

/**
 * Looks up the permission groups a player belongs to, so per-group command lists can be applied.
 * The Paper plugin backs this with LuckPerms. Tests use a fake.
 */
@FunctionalInterface
public interface GroupProvider {

    /** Used when no permissions plugin is available. Every player is in no groups. */
    GroupProvider NONE = playerId -> Set.of();

    /**
     * Returns the groups the player is in, including groups inherited through other groups.
     * Implementations must not throw. They return an empty collection when the player is unknown.
     *
     * @param playerId the player's UUID
     * @return group names; never null
     */
    Collection<String> groups(UUID playerId);
}
