package io.github.zombiesaa.game;

import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.entity.EntityDamageByEntityEvent;
import org.bukkit.event.entity.EntityDamageEvent;
import org.bukkit.event.entity.EntityDeathEvent;
import org.bukkit.event.entity.EntityExplodeEvent;
import org.bukkit.event.entity.ExplosionPrimeEvent;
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

    /**
     * Session zombie armor rules (2026-12-20): G-07 Mega Magma 90-armor custom
     * mitigation + task-39 critical hits = full damage ignoring armor.
     *
     * <p>MONITOR + ignoreCancelled so it runs after every HIGHEST handler has
     * set the base damage of this event (the melee damage override, the base
     * damage passed to {@code damageZombieFromSession} by every gun/skill,
     * and the Insta Kill boost for the zombies that are not immune) and only
     * for events that will actually apply damage. At that point vanilla has
     * already computed the negative {@code DamageModifier.ARMOR}; GameManager
     * either applies the Mega Magma custom formula (with the critical bypass
     * share) or shrinks the vanilla ARMOR correction to the non-critical share
     * for tracked zombies. Players, non-tracked entities and non-Mega Magma
     * zombies without an armor-bypassing share are left untouched.</p>
     */
    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onEntityDamageMonitor(final EntityDamageEvent event) {
        gameManager.applySessionZombieArmorRules(event);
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

    /**
     * Gap G-04 / G-05 (2026-12-20): Charged Creeper + Ghast fireball explosions
     * are taken over by the plugin (no blocks, no fire; player damage through
     * the normal damage -> down logic). HIGHEST so our cancel wins over the
     * vanilla explosion that would otherwise fire right after this event.
     */
    @EventHandler(priority = EventPriority.HIGHEST)
    public void onExplosionPrime(final ExplosionPrimeEvent event) {
        gameManager.handleExplosionPrime(event);
    }

    /**
     * Belt-and-braces for the same gap: if a session explosion ever reaches the
     * vanilla block stage, strip its block list and yield.
     */
    @EventHandler(priority = EventPriority.HIGHEST)
    public void onEntityExplode(final EntityExplodeEvent event) {
        gameManager.handleEntityExplode(event);
    }
}
