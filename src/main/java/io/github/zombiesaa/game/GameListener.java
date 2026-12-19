package io.github.zombiesaa.game;

import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.entity.EntityDamageByEntityEvent;
import org.bukkit.event.entity.EntityDamageEvent;
import org.bukkit.event.entity.EntityDeathEvent;
import org.bukkit.event.entity.PlayerDeathEvent;
import org.bukkit.event.entity.SlimeSplitEvent;
import org.bukkit.event.player.PlayerItemConsumeEvent;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.event.player.PlayerItemDamageEvent;
import org.bukkit.event.player.PlayerItemHeldEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.event.player.PlayerRespawnEvent;

/** Forwards the handful of Bukkit events the M2 runtime cares about. */
public final class GameListener implements Listener {
    private final GameManager gameManager;

    public GameListener(final GameManager gameManager) {
        this.gameManager = gameManager;
    }

    @EventHandler(priority = EventPriority.HIGHEST)
    public void onInteract(final PlayerInteractEvent event) {
        gameManager.handleInteract(event);
    }

    @EventHandler(priority = EventPriority.MONITOR)
    public void onItemHeld(final PlayerItemHeldEvent event) {
        gameManager.handleItemHeld(event);
    }

    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void onItemDamage(final PlayerItemDamageEvent event) {
        gameManager.handlePlayerItemDamage(event);
    }

    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void onItemConsume(final PlayerItemConsumeEvent event) {
        gameManager.handlePlayerItemConsume(event);
    }

    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void onEntityDamageByEntity(final EntityDamageByEntityEvent event) {
        gameManager.handleEntityDamageByEntity(event);
    }

    @EventHandler(priority = EventPriority.HIGHEST)
    public void onEntityDamage(final EntityDamageEvent event) {
        gameManager.handleEntityDamage(event);
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onEntityDeath(final EntityDeathEvent event) {
        gameManager.handleEntityDeath(event);
    }

    @EventHandler(priority = EventPriority.HIGHEST)
    public void onSlimeSplit(final SlimeSplitEvent event) {
        gameManager.handleSlimeSplit(event);
    }

    @EventHandler(priority = EventPriority.HIGHEST)
    public void onPlayerDeath(final PlayerDeathEvent event) {
        gameManager.handlePlayerDeath(event);
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onPlayerRespawn(final PlayerRespawnEvent event) {
        gameManager.handlePlayerRespawn(event);
    }

    @EventHandler
    public void onPlayerQuit(final PlayerQuitEvent event) {
        gameManager.handlePlayerQuit(event.getPlayer());
    }
}
