package io.github.zombiesaa.runtime;

import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.entity.Projectile;
import org.bukkit.event.entity.CreatureSpawnEvent;
import org.bukkit.event.entity.EntityDamageByEntityEvent;
import org.bukkit.event.entity.EntityDamageEvent;
import org.bukkit.event.entity.EntityDeathEvent;
import org.bukkit.event.entity.EntityExplodeEvent;
import org.bukkit.event.entity.EntityMountEvent;
import org.bukkit.event.entity.EntityShootBowEvent;
import org.bukkit.event.entity.EntityTargetEvent;
import org.bukkit.event.entity.EntityTransformEvent;
import org.bukkit.event.entity.ExplosionPrimeEvent;
import org.bukkit.event.entity.PlayerDeathEvent;
import org.bukkit.event.entity.ProjectileLaunchEvent;
import org.bukkit.event.entity.ProjectileHitEvent;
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
     * 2026-12-21 20:4x user: "限制da bomb和the old one的跳跃能力". Paper fires
     * this right before {@code jumpFromGround()}; the manager cancels it only
     * for tracked Da Bomb / The Old One (baby-zombie bodies that otherwise hop
     * up 1-block ledges).
     */
    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void onEntityJump(final com.destroystokyo.paper.event.entity.EntityJumpEvent event) {
        gameManager.handleEntityJump(event);
    }

    /**
     * 2026-12-20 15:5x "检查巨人 铁傀儡是否做好了索敌": the tracked Giant kinds
     * and Iron Golem must always target the nearest living player. Their own
     * vanilla target selectors (Iron Golem's NearestAttackableTargetGoal&lt;Mob&gt;)
     * would otherwise switch the target to a nearby hostile mob. The plugin's
     * 1-tick tickHeavyChasers() forces the player target; this listener keeps a
     * non-player target from being acquired in the first place (all other
     * entities are ignored).
     *
     * <p>2026-12-20 16:0x "还要做好防止怪物内讧": GameManager.handleEntityTarget
     * extends this to EVERY tracked zombie: any session monster acquiring
     * another session monster (tracked zombie or hidden Chagluglu carrier) as
     * its mob target is cancelled, while Player / non-session targets pass
     * through to the Giant / Iron Golem rule above.</p>
     */
    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void onEntityTarget(final EntityTargetEvent event) {
        gameManager.handleEntityTarget(event);
    }

    /**
     * 2026-12-22: vanilla special-variant guards. Block the vanilla JOCKEY /
     * MOUNT chicken spawns and REINFORCEMENTS zombie spawns while our game
     * world is active. Our own tracked/carrier spawns use SpawnReason.CUSTOM.
     */
    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void onCreatureSpawn(final CreatureSpawnEvent event) {
        gameManager.handleCreatureSpawn(event);
    }

    /** Never let a zombie mount a chicken (would create a chicken jockey). */
    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void onEntityMount(final EntityMountEvent event) {
        gameManager.handleEntityMount(event);
    }

    /** Never let a game zombie drown into a Drowned (or Skeleton freeze into a Stray). */
    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void onEntityTransform(final EntityTransformEvent event) {
        gameManager.handleEntityTransform(event);
    }

    /**
     * Session armor rules (2026-12-20, task-40): flat Minecraft-1.8 armor
     * ({@code min(20, armor)/25} = 4% per point, cap 80%) for session players
     * and tracked session zombies (including the G-07 Mega Magma 90-armor
     * custom layer), plus the 10:42 critical rule: 1.5x damage that ignores
     * armor.
     *
     * <p>MONITOR + ignoreCancelled so it runs after every HIGHEST handler has
     * set the base damage of this event (the melee damage override, the base
     * damage passed to {@code damageZombieFromSession} by every gun/skill —
     * already ×1.5 for critical hits — and the Insta Kill boost for zombies
     * that are not immune) and only for events that will actually apply
     * damage. At that point the server has already computed its modern
     * negative {@code DamageModifier.ARMOR}; {@code GameManager.applySessionArmorRules}
     * overwrites that modifier with the flat 1.8 correction for players and
     * ordinary tracked zombies (critical share left at full 1.5x damage) and
     * applies the flat formula to the Mega Magma custom layer. Non-participant
     * players, non-tracked entities and damage types without an applicable
     * ARMOR modifier are left untouched.</p>
     */
    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onEntityDamageMonitor(final EntityDamageEvent event) {
        gameManager.applySessionArmorRules(event);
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

    /**
     * Task-35: Eye Hunter's vanilla skeleton bow shots are replaced by the
     * plugin's distance-scaled, LOS-gated custom arrows ({@code tickEyeHunters}
     * spawns them); cancel the vanilla arrow event so it cannot double-attack.
     */
    @EventHandler(priority = EventPriority.HIGHEST)
    public void onEntityShootBow(final EntityShootBowEvent event) {
        if (event != null && gameManager.isCustomBowMob(event.getEntity())) {
            event.setCancelled(true);
        }
    }

    /**
     * Task-35: Clown juggling-ball impact -> controlled player-only explosion
     * only when the PENDING_AUTHORITY Clown path is enabled (default OFF, so no
     * such projectile exists in normal play). Untagged projectiles are ignored.
     */
    @EventHandler(priority = EventPriority.HIGHEST)
    public void onProjectileHit(final ProjectileHitEvent event) {
        if (event != null) {
            gameManager.handleMobProjectileHit(event.getEntity());
        }
    }

    /**
     * Task-21: a Blaze behaves like a vanilla Blaze (AI/movement/hover) but its
     * native {@code SmallFireball} attack is replaced by the authoritative
     * 3-shot volley; cancel the vanilla projectile here.
     */
    @EventHandler(priority = EventPriority.HIGHEST)
    public void onProjectileLaunch(final ProjectileLaunchEvent event) {
        if (event != null && event.getEntity() instanceof Projectile projectile
                && gameManager.shouldCancelVanillaBlazeProjectile(projectile)) {
            event.setCancelled(true);
        }
    }

    /**
     * Task-35 projectile damage bridge (runs before the normal handlers):
     * Blaze fireballs only damage via their controlled explosion when that
     * PENDING_AUTHORITY path is enabled (default OFF); Eye Hunter arrows may
     * only hurt live session participants. Clown throws a TNT item entity
     * (not a projectile); its plugin-driven blast does not use ExplosionPrimeEvent.
     */
    @EventHandler(priority = EventPriority.LOWEST, ignoreCancelled = true)
    public void onMobProjectileDamage(final EntityDamageByEntityEvent event) {
        if (event != null && event.getDamager() instanceof Projectile projectile) {
            gameManager.handleMobProjectileAttack(event, projectile);
        }
    }
}
