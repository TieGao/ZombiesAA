package io.github.zombiesaa.game;

import io.github.zombiesaa.WorldManager;
import io.github.zombiesaa.ZombiesAAPlugin;
import org.bukkit.Bukkit;
import org.bukkit.GameMode;
import org.bukkit.World;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.entity.EntityDamageEvent;
import org.bukkit.event.entity.EntityRegainHealthEvent;
import org.bukkit.potion.PotionEffect;
import org.bukkit.potion.PotionEffectType;
import org.bukkit.scheduler.BukkitTask;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

/**
 * Hypixel-style AA regeneration (2026-12-19 newest feedback):
 *
 * <ul>
 *   <li>Every in-game player permanently carries <b>Regeneration I</b> and
 *       <b>Mining Fatigue V</b> (the original server's passive effects).</li>
 *   <li>Out-of-combat rule: after the player takes no damage for <b>3 s</b>
 *       (and is not burning/poisoned/withered), the Regeneration effect is
 *       upgraded to <b>Regeneration III</b> (amplifier 2) for fast natural
 *       healing; the next damage reverts it to Regeneration I and restarts the
 *       3 s timer. This replaces the old "1 HP every 4 s" manual heal.</li>
 *   <li>World {@code natural_health_regeneration} stays off and any
 *       {@link EntityRegainHealthEvent.RegainReason#SATIATED} heal is denied, so
 *       only the deterministic potion-driven regeneration runs. Heal skill /
 *       golden-apple MAGIC heals are untouched.</li>
 * </ul>
 */
public final class HealthRegenManager implements Listener {
    /** Regeneration I (permanent baseline). */
    private static final int REGEN_BASE_AMPLIFIER = 0;
    /** Regeneration III once out of combat (original "fast" out-of-combat heal). */
    private static final int REGEN_FAST_AMPLIFIER = 2;
    /** Mining Fatigue V (amplifier 4). */
    private static final int MINING_FATIGUE_AMPLIFIER = 4;
    /** No damage for this long (and no fire/poison/wither) upgrades the regen level. */
    private static final long OUT_OF_COMBAT_MILLIS = 3_000L;
    /** The effect/timer sweep runs once per second. */
    private static final long TICK_PERIOD_TICKS = 20L;

    private final ZombiesAAPlugin plugin;
    private final WorldManager worldManager;
    private final GameManager gameManager;
    /** Last real damage time per participant; drives the 3 s out-of-combat rule. */
    private final Map<UUID, Long> lastDamageAt = new HashMap<>();

    private BukkitTask healTask;

    public HealthRegenManager(final ZombiesAAPlugin plugin, final WorldManager worldManager,
                              final GameManager gameManager) {
        this.plugin = plugin;
        this.worldManager = worldManager;
        this.gameManager = gameManager;
    }

    /** Applies world rules and starts the effect/regen task. Safe to call once. */
    public void enable() {
        disable();
        for (final Map.Entry<String, World> entry : worldManager.snapshot().entrySet()) {
            if (!worldManager.isMain(entry.getKey())) {
                applyNoNaturalRegeneration(entry.getValue());
            }
        }
        healTask = Bukkit.getScheduler().runTaskTimer(plugin, this::tick,
                TICK_PERIOD_TICKS, TICK_PERIOD_TICKS);
    }

    /** Stops the task. World gamerules are left as-is (they are world state). */
    public void disable() {
        if (healTask != null) {
            healTask.cancel();
            healTask = null;
        }
        lastDamageAt.clear();
    }

    private static void applyNoNaturalRegeneration(final World world) {
        // org.bukkit.GameRules is the Paper 26.2 replacement for the deprecated
        // org.bukkit.GameRule.NATURAL_REGENERATION constant; both are Boolean.
        world.setGameRule(org.bukkit.GameRules.NATURAL_HEALTH_REGENERATION, false);
    }

    private void tick() {
        if (!gameManager.hasActiveSession()) {
            return;
        }
        final long now = System.currentTimeMillis();
        for (final Player player : Bukkit.getOnlinePlayers()) {
            if (!gameManager.isParticipant(player.getUniqueId())
                    || player.isDead()
                    || player.getGameMode() != GameMode.ADVENTURE) {
                // Downed players are SPECTATOR corpses; only living participants
                // carry the AA effects / out-of-combat regeneration.
                continue;
            }
            final boolean outOfCombat = now - lastDamageAt.getOrDefault(player.getUniqueId(), 0L)
                            >= OUT_OF_COMBAT_MILLIS
                    && player.getFireTicks() <= 0
                    && !player.hasPotionEffect(PotionEffectType.POISON)
                    && !player.hasPotionEffect(PotionEffectType.WITHER);
            ensureEffect(player, PotionEffectType.REGENERATION,
                    outOfCombat ? REGEN_FAST_AMPLIFIER : REGEN_BASE_AMPLIFIER);
            ensureEffect(player, PotionEffectType.MINING_FATIGUE, MINING_FATIGUE_AMPLIFIER);
        }
    }

    /** Keeps one infinite effect at the wanted amplifier, without re-spamming it every tick. */
    private static void ensureEffect(final Player player, final PotionEffectType type, final int amplifier) {
        final PotionEffect current = player.getPotionEffect(type);
        if (current != null && current.getAmplifier() == amplifier
                && current.getDuration() == PotionEffect.INFINITE_DURATION) {
            return;
        }
        player.addPotionEffect(new PotionEffect(type, PotionEffect.INFINITE_DURATION,
                amplifier, false, false, false));
    }

    /** Records real damage so the next 3 s are "in combat" (Regeneration I only). */
    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onPlayerDamage(final EntityDamageEvent event) {
        if (!(event.getEntity() instanceof final Player player) || event.getFinalDamage() <= 0.0) {
            return;
        }
        if (gameManager.isParticipant(player.getUniqueId())) {
            lastDamageAt.put(player.getUniqueId(), System.currentTimeMillis());
        }
    }

    /**
     * Fallback for the case where a game world's gamerule is re-enabled at
     * runtime: never allow passive food/saturation healing in a session.
     * Potion-based healing (Heal skill / golden apple) uses a different reason
     * and is intentionally not cancelled.
     */
    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void onNaturalRegain(final EntityRegainHealthEvent event) {
        if (event.getRegainReason() != EntityRegainHealthEvent.RegainReason.SATIATED) {
            return;
        }
        if (!(event.getEntity() instanceof final Player player)) {
            return;
        }
        if (gameManager.isParticipant(player.getUniqueId())) {
            event.setCancelled(true);
        }
    }
}