package io.github.zombiesaa.runtime;
import io.github.zombiesaa.core.session.GameSession;
import io.github.zombiesaa.core.session.GameRules;
import io.github.zombiesaa.core.session.DifficultyRules;

import io.github.zombiesaa.platform.WorldView;
import org.bukkit.plugin.Plugin;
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
import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/**
 * Hypixel-style AA regeneration (2026-12-19 newest feedback):
 *
 * <ul>
 *   <li>Every in-game player permanently carries <b>Mining Fatigue V</b>
 *       (the original server's passive effect). EZ additionally grants
 *       permanent <b>Resistance I</b> (20% damage reduction, 2026-12-23
 *       combined feedback).</li>
 *   <li><b>One regeneration rule for every mode (2026-12-24 correction):</b>
 *       EZ, Normal and RIP all use <b>Regeneration III</b> out of combat and
 *       <b>Regeneration I</b> after real damage. The 2026-12-23 EZ-only
 *       "Regeneration II in combat" bonus was removed: the user reported that
 *       EZ stayed on II the whole game instead of dropping from III
 *       ("EZ 模式生命恢复全程为 2，不符合被打后从 3 降级的全模式统一规则").
 *       No difficulty ever asks for amplifier 1; see
 *       {@link DifficultyRules#regenerationAmplifier}.</li>
 *   <li>Out-of-combat rule: after the player takes no damage for <b>3 s</b>
 *       (and is not burning/poisoned/withered), the Regeneration effect is
 *       upgraded to <b>Regeneration III</b> (amplifier 2) for fast natural
 *       healing; the next damage reverts it to <b>Regeneration I</b>
 *       (amplifier 0) and restarts the 3 s timer. This replaces the old
 *       "1 HP every 4 s" manual heal.</li>
 *   <li>Damage downgrades <b>immediately</b> in the damage event itself, not on
 *       the next 1 s sweep (user report 2026-12-19: "生命恢复有bug，被打一下不会
 *       立马降级成生命恢复1"). Downgrading also needs an explicit
 *       remove-then-add: a plain {@code addPotionEffect(Regeneration I, infinite)}
 *       is discarded while the player still has infinite Regeneration III,
 *       because vanilla keeps the stronger amplifier for equal duration. See
 *       {@link #setInfiniteEffect}.</li>
 *   <li>World {@code natural_health_regeneration} stays off and any
 *       {@link EntityRegainHealthEvent.RegainReason#SATIATED} heal is denied, so
 *       only the deterministic potion-driven regeneration runs. Heal skill /
 *       golden-apple MAGIC heals are untouched.</li>
 * </ul>
 */
public final class HealthRegenManager implements Listener {
    /** Mining Fatigue V (amplifier 4). */
    private static final int MINING_FATIGUE_AMPLIFIER = 4;
    /** The effect/timer sweep runs once per second. */
    private static final long TICK_PERIOD_TICKS = 20L;

    private final Plugin plugin;
    private final WorldView worldManager;
    private final GameManager gameManager;
    /** Last real damage time per participant; drives the 3 s out-of-combat rule. */
    private final Map<UUID, Long> lastDamageAt = new HashMap<>();
    /** Session the timestamps belong to; a new session starts with fresh timers. */
    private GameSession seenSession;

    private BukkitTask healTask;

    public HealthRegenManager(final Plugin plugin, final WorldView worldManager,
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
        seenSession = null;
    }

    private static void applyNoNaturalRegeneration(final World world) {
        // org.bukkit.GameRules is the Paper 26.2 replacement for the deprecated
        // org.bukkit.GameRule.NATURAL_REGENERATION constant; both are Boolean.
        world.setGameRule(org.bukkit.GameRules.NATURAL_HEALTH_REGENERATION, false);
    }

    private void tick() {
        final GameSession session = gameManager.currentSession();
        if (session == null) {
            // No game running: never carry a stale "last hit" into the next one.
            if (!lastDamageAt.isEmpty()) {
                lastDamageAt.clear();
            }
            seenSession = null;
            return;
        }
        if (session != seenSession) {
            // A new session starts every participant in Regeneration I for 3 s,
            // even if a previous game ended moments ago.
            lastDamageAt.clear();
            seenSession = session;
        }
        final long now = System.currentTimeMillis();
        final Set<UUID> tracked = new HashSet<>();
        for (final Player player : Bukkit.getOnlinePlayers()) {
            final UUID id = player.getUniqueId();
            if (!gameManager.isParticipant(id)) {
                continue;
            }
            tracked.add(id);
            if (player.isDead() || player.getGameMode() != GameMode.ADVENTURE) {
                // Downed players are SPECTATOR corpses; only living participants
                // carry the AA effects / out-of-combat regeneration.
                continue;
            }
            // First sighting of a living participant starts the countdown now.
            // A missing record must not read as "never damaged" (the old default
            // of 0 promoted everyone to Regeneration III on the very first sweep
            // right after the game started).
            final long lastDamage = lastDamageAt.computeIfAbsent(id, ignored -> now);
            final boolean outOfCombat = isOutOfCombat(now, lastDamage,
                    player.getFireTicks() > 0,
                    player.hasPotionEffect(PotionEffectType.POISON),
                    player.hasPotionEffect(PotionEffectType.WITHER));
            setInfiniteEffect(player, PotionEffectType.REGENERATION,
                    DifficultyRules.regenerationAmplifier(session.getDifficulty(), outOfCombat));
            setInfiniteEffect(player, PotionEffectType.MINING_FATIGUE, MINING_FATIGUE_AMPLIFIER);
            final int resistanceAmplifier = DifficultyRules.permanentResistanceAmplifier(
                    session.getDifficulty());
            if (resistanceAmplifier >= 0) {
                setInfiniteEffect(player, PotionEffectType.RESISTANCE, resistanceAmplifier);
            } else {
                clearInfiniteEffect(player, PotionEffectType.RESISTANCE);
            }
        }
        // Forget players who left / stopped being participants, so a rejoin
        // starts again from Regeneration I.
        lastDamageAt.keySet().retainAll(tracked);
    }

    /**
     * Out-of-combat predicate: at least
     * {@link DifficultyRules#OUT_OF_COMBAT_MILLIS} since the last real hit and
     * no fire / poison / wither. The pure rule lives in
     * {@link DifficultyRules#regenerationOutOfCombat} so the 3 000 ms boundary
     * is covered by the pure regeneration scenario self-test.
     */
    static boolean isOutOfCombat(final long now, final long lastDamageAt,
                                 final boolean burning, final boolean poisoned, final boolean withered) {
        return DifficultyRules.regenerationOutOfCombat(now, lastDamageAt, burning, poisoned, withered);
    }

    /**
     * Keeps one hidden, infinite effect at the wanted amplifier, without
     * re-spamming it every sweep.
     *
     * <p>A plain {@code addPotionEffect} cannot downgrade an existing infinite
     * effect: vanilla's {@code MobEffectInstance.update} only accepts a higher
     * amplifier, or the same amplifier with a longer duration. Regeneration I
     * (amp 0, infinite) added on top of infinite Regeneration III (amp 2) is
     * therefore silently ignored. Paper 26.2's {@code addPotionEffect(effect,
     * force)} is an API default method that ignores {@code force} and just calls
     * {@code addPotionEffect(effect)} (CraftLivingEntity implements only the
     * one-argument form), so that overload does not help either. Removing the
     * old instance first makes the server accept the wanted amplifier for both
     * downgrades and upgrades.</p>
     */
    private static void setInfiniteEffect(final Player player, final PotionEffectType type, final int amplifier) {
        final PotionEffect current = player.getPotionEffect(type);
        if (current != null && current.getAmplifier() == amplifier
                && current.getDuration() == PotionEffect.INFINITE_DURATION
                && !current.isAmbient() && !current.hasParticles() && !current.hasIcon()) {
            return;
        }
        if (current != null) {
            player.removePotionEffect(type);
        }
        player.addPotionEffect(new PotionEffect(type, PotionEffect.INFINITE_DURATION,
                amplifier, false, false, false));
    }

    /** Removes a hidden infinite effect when the current mode no longer grants it. */
    private static void clearInfiniteEffect(final Player player, final PotionEffectType type) {
        final PotionEffect current = player.getPotionEffect(type);
        if (current != null && current.getDuration() == PotionEffect.INFINITE_DURATION) {
            player.removePotionEffect(type);
        }
    }

    /**
     * Records real damage so the next 3 s are "in combat" (Regeneration I only)
     * and downgrades Regeneration right here, without waiting for the next sweep.
     * Runs at MONITOR after HIGHEST damage handlers (including the lethal-damage
     * interception that sends a downed player to SPECTATOR).
     */
    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onPlayerDamage(final EntityDamageEvent event) {
        if (!(event.getEntity() instanceof final Player player) || event.getFinalDamage() <= 0.0) {
            return;
        }
        final UUID id = player.getUniqueId();
        if (!gameManager.isParticipant(id)) {
            return;
        }
        lastDamageAt.put(id, System.currentTimeMillis());
        if (player.isDead() || player.getGameMode() != GameMode.ADVENTURE) {
            return;
        }
        // Immediate downgrade from III to Regeneration I in every mode (the
        // 3 s timer is restarted above; EZ's Resistance I stays). No mode
        // uses Regeneration II any more.
        // The replace must remove the stronger infinite effect first; see
        // setInfiniteEffect for why a plain addPotionEffect would be ignored.
        final GameSession session = gameManager.currentSession();
        if (session != null) {
            setInfiniteEffect(player, PotionEffectType.REGENERATION,
                    DifficultyRules.regenerationAmplifier(session.getDifficulty(), false));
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
