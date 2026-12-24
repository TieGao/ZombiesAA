package io.github.zombiesaa.components;
import io.github.zombiesaa.components.M4Runtime;

import io.github.zombiesaa.core.session.GamePlayer;
import io.github.zombiesaa.core.session.GameSession;
import io.github.zombiesaa.map.ComponentDefinition;
import org.bukkit.entity.Player;

/**
 * One right-clickable machine / switch type: one implementation class per
 * {@link ComponentType} value in this package (Power Switch, Armor Shop, Perk
 * Machine, Perk Vending Machine, Lucky Chest, Ultimate Machine, Team Machine,
 * Ammo Refill point and Weapon Shop). {@link M4Runtime} only routes a click
 * to the matching handler.
 */
public interface MachineHandler {
    /**
     * Handles a right-click on a component trigger block.
     *
     * @param host       M4 runtime facade (shared helpers: message/broadcast/applyArmor/triggerCenter)
     * @param player     clicking player
     * @param gp         pure player state
     * @param session    running session
     * @param definition configured component definition
     */
    void handle(M4Runtime host, Player player, GamePlayer gp, GameSession session, ComponentDefinition definition);
}
