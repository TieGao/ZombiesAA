package io.github.zombiesaa.platform;

import io.github.zombiesaa.core.session.GameSession;
import io.github.zombiesaa.core.session.GamePlayer;
import io.github.zombiesaa.core.map.MapRules;
import io.github.zombiesaa.map.ComponentDefinition;
import io.github.zombiesaa.map.MapDefinition;
import org.bukkit.Location;
import org.bukkit.World;
import org.bukkit.entity.Player;

import java.util.UUID;

/**
 * P6 (R6-02): the narrow component-runtime view of the live game facade.
 *
 * <p>Implemented by the runtime {@code GameManager}; components depend on this
 * port instead of importing the runtime package, keeping components -> runtime
 * one-way.</p>
 */
public interface M4Host {

    GameSession currentSession();

    MapDefinition currentMap();

    World activeWorld();

    Location activeSpawn();

    ComponentDefinition armorShopForEntity(UUID entityId);

    ComponentDefinition floatingShopForEntity(UUID entityId);

    boolean isComponentDisplayEntity(UUID entityId);

    void refreshHud();

    MapRules currentMapRules();

    void restoreAllBrokenWindows();

    int countZombiesNear(Location center, double radius);

    int killZombiesNear(Location center, double radius, Player killer);

    void syncPerkEffects(Player player, GamePlayer gp);

    /** Original Hypixel death summary: broadcast one participant's stats block. */
    void broadcastPlayerSummary(GamePlayer gp);
}
