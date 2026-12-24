package io.github.zombiesaa.runtime;
import io.github.zombiesaa.core.session.GameSession;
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
 * Hypixel-style AA regeneration (2026-12-24 combat-hit rewrite):
 *
 * <ul>
 *   <li>Every in-game player permanently carries <b>Mining Fatigue V</b>
 *       (the original server's passive effect), and EZ additionally carries
 *       permanent <b>Resistance I</b> (20% damage reduction). Both are applied
 *       <b>once per player per session</b> — the 1 s sweep never re-applies or
 *       clears Resistance, so a player's own stronger Resistance (e.g. a
 *       manual Resistance V) is never wiped every tick.</li>
 *   <li><b>One regeneration rule for every mode:</b> EZ, Normal and RIP all
 *       use <b>Regeneration III</b> out of combat and <b>Regeneration I</b>
 *       after a hit. No difficulty asks for amplifier 1; see
 *       {@link DifficultyRules#regenerationAmplifier}.</li>
 *   <li><b>Any real hit downgrades immediately</b> in the damage event itself,
 *       even when armor / Resistance reduce {@code getFinalDamage()} to zero
 *       (Space Blaster and The Old One hits under Resistance V). The decision
 *       uses {@link DifficultyRules#isCombatHit} on the raw base damage rather
 *       than final damage, and the listener runs at MONITOR with
 *       {@code ignoreCancelled = false} so the plugin's own lethal-damage
 *       interception (which cancels the event and downs the player) is also
 *       recorded. Downgrading needs an explicit remove-then-add because a
 *       plain {@code addPotionEffect(Regeneration I, infinite)} is discarded
 *       while infinite Regeneration III is present; see
 *       {@link #setInfiniteEffect}.</li>
 *   <li>Out-of-combat rule: after <b>3 s</b> without a hit (and not
 *       burning/poisoned/withered), the 1 s sweep upgrades Regeneration to III.
 *       Revive / rejoin / first sighting of a living participant starts at the
 *       in-combat floor I with a fresh 3 s countdown, so a downed player never
 *       comes back with stale Regeneration III.</li>
 *   <li>{@link #setInfiniteEffect} returns without touching the player when
 *       the wanted infinite effect is already present at the same amplifier,
 *       so neither Resistance nor Regeneration is re-granted every tick.</li>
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
    /** Last combat hit per participant; drives the 3 s out-of-combat rule. */
    private final Map<UUID, Long> lastDamageAt = new HashMap<>();
    /** Participants already given their one-time session Resistance decision. */
    private final Set<UUID> resistanceHandled = new HashSet<>();
    /** Participants currently living in ADVENTURE, for revive/rejoin detection. */
    private final Set<UUID> livingAdventure = new HashSet<>();
    /** Session the per-player state belongs to; a new session starts fresh. */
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
        resetState();
    }

    private void resetState() {
        lastDamageAt.clear();
        resistanceHandled.clear();
        livingAdventure.clear();
        seenSession = null;
    }

    private static void applyNoNaturalRegeneration(final World world) {
        // org.bukkit.GameRules is the Paper 26.2 replacement for the deprecated
        // org.bukkit.GameRule.NATURAL_REGENERATION constant; both are Boolean.
        world.setGameRule(org.bukkit.GameRules.NATURAL_HEALTH_REGENERATION, false);
    }

    private void tick() {
        final GameSession session = gameManager.currentSession();
        if (session == null || gameManager.cleaningUp()) {
            // No game running: never carry a stale "last hit" into the next one.
            resetState();
            return;
        }
        if (session != seenSession) {
            resetState();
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
                livingAdventure.remove(id);
                continue;
            }
            // First sighting of a living participant (including revive and
            // rejoin) starts a fresh 3 s in-combat floor: Regeneration I.
            if (!livingAdventure.contains(id)) {
                livingAdventure.add(id);
                lastDamageAt.put(id, now);
                setInfiniteEffect(player, PotionEffectType.REGENERATION,
                        DifficultyRules.regenerationAmplifier(session.getDifficulty(), false));
            }
            // One-time per-session permanent Resistance decision. Even in EZ an
            // existing Resistance is never downgraded/cleared; other modes do
            // nothing at all, so player-applied Resistance survives the sweep.
            if (resistanceHandled.add(id)
                    && DifficultyRules.shouldGrantPermanentResistance(
                            session.getDifficulty(), false,
                            player.hasPotionEffect(PotionEffectType.RESISTANCE))) {
                setInfiniteEffect(player, PotionEffectType.RESISTANCE,
                        DifficultyRules.permanentResistanceAmplifier(session.getDifficulty()));
            }
            setInfiniteEffect(player, PotionEffectType.MINING_FATIGUE, MINING_FATIGUE_AMPLIFIER);
            final long lastDamage = lastDamageAt.computeIfAbsent(id, ignored -> now);
            final boolean outOfCombat = isOutOfCombat(now, lastDamage,
                    player.getFireTicks() > 0,
                    player.hasPotionEffect(PotionEffectType.POISON),
                    player.hasPotionEffect(PotionEffectType.WITHER));
            setInfiniteEffect(player, PotionEffectType.REGENERATION,
                    DifficultyRules.regenerationAmplifier(session.getDifficulty(), outOfCombat));
        }
        // Forget players who left / stopped being participants, so a rejoin
        // starts again from Regeneration I.
        lastDamageAt.keySet().retainAll(tracked);
        resistanceHandled.retainAll(tracked);
        livingAdventure.retainAll(tracked);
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
     * downgrades and upgrades. When the wanted infinite effect is already
     * present this is a pure no-op — no remove, no add, no effect-timer churn.</p>
     */
    private static void setInfiniteEffect(final Player player, final PotionEffectType type, final int amplifier) {
        final PotionEffect current = player.getPotionEffect(type);
        if (current != null && current.getAmplifier() == amplifier
                && current.getDuration() == PotionEffect.INFINITE_DURATION) {
            return;
        }
        if (current != null) {
            player.removePotionEffect(type);
        }
        player.addPotionEffect(new PotionEffect(type, PotionEffect.INFINITE_DURATION,
                amplifier, false, false, false));
    }

    /**
     * Records any combat hit on a participant so the next 3 s are "in combat"
     * (Regeneration I) and downgrades Regeneration right here, without waiting
     * for the next sweep. Runs at MONITOR with {@code ignoreCancelled = false}
     * so both zero-final-damage hits (Space Blaster / The Old One under
     * Resistance V) and the plugin's cancelled lethal hits are covered;
     * {@link DifficultyRules#isCombatHit} filters out non-hits.
     */
    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = false)
    public void onPlayerDamage(final EntityDamageEvent event) {
        if (!(event.getEntity() instanceof final Player player)) {
            return;
        }
        final UUID id = player.getUniqueId();
        if (!gameManager.isParticipant(id)) {
            return;
        }
        final GameSession session = gameManager.currentSession();
        if (session == null || gameManager.cleaningUp()
                || session.getPhase() != io.github.zombiesaa.core.session.GamePhase.RUNNING
                || session.getPlayer(id) == null) {
            return;
        }
        if (!DifficultyRules.isCombatHit(event.getDamage(), event.getFinalDamage(), event.isCancelled())) {
            return;
        }
        lastDamageAt.put(id, System.currentTimeMillis());
        if (player.isDead() || player.getGameMode() != GameMode.ADVENTURE) {
            return;
        }
        // Immediate downgrade from III to Regeneration I in every mode (the
        // 3 s timer is restarted above; EZ's Resistance I is untouched).
        // The replace must remove the stronger infinite effect first; see
        // setInfiniteEffect for why a plain addPotionEffect would be ignored.
        setInfiniteEffect(player, PotionEffectType.REGENERATION,
                DifficultyRules.regenerationAmplifier(session.getDifficulty(), false));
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
