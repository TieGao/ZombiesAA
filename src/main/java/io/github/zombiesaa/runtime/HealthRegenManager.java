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
 * Hypixel-style AA regeneration (2026-12-25 {@code tofix (1)} rules):
 *
 * <ul>
 *   <li>Every in-game player permanently carries <b>Mining Fatigue V</b>
 *       (hidden icon, as before), and EZ additionally carries permanent
 *       <b>Resistance I</b> (20% damage reduction) with its <b>HUD potion icon
 *       visible</b> ({@code icon=true}, no swirl particles). EZ Resistance is
 *       maintained by the 1 s sweep whenever missing — never a one-shot flag
 *       that could be consumed by a temporary resistance — and it never
 *       overwrites a stronger or temporary Resistance the player already has.
 *       Once an external temporary Resistance expires, EZ's Resistance I is
 *       restored automatically. Normal and RIP never touch Resistance.</li>
 *   <li><b>One regeneration rule for every mode (EZ / Normal / RIP):</b>
 *       <b>Regeneration III</b> (amp 2) out of combat. Taking actual HP damage
 *       drops Regeneration <b>by one tier</b> — III → II → I, floor Regeneration
 *       I (amp 0) — immediately in the damage event, so a single hit from
 *       Regeneration III gives Regeneration <b>II</b>, not I.</li>
 *   <li><b>All damage types are listened to</b> via {@link EntityDamageEvent}
 *       at MONITOR with {@code ignoreCancelled = false}, and a hit counts only
 *       when it deals real damage: {@link DifficultyRules#isCombatHit} requires
 *       {@code !cancelled && getFinalDamage() > 0}. Because Paper's
 *       {@code getFinalDamage()} is the exact HP amount removed after BLOCKING,
 *       ARMOR (resolved at HIGHEST by the plugin), RESISTANCE and MAGIC, a hit
 *       blocked at 100% reduction (no actual damage, or vanilla-cancelled
 *       block) never downgrades. In Official mode sword/shield block is 50%
 *       before armor so reduction never reaches 100% and blocked hits still
 *       downgrade. Downgrading uses an explicit remove-then-add because plain
 *       {@code addPotionEffect} cannot replace an infinite higher amplifier;
 *       see {@link #setInfiniteEffect}.</li>
 *   <li>Out-of-combat rule: after <b>3 s</b> without actual damage (and not
 *       burning/poisoned/withered), the 1 s sweep upgrades Regeneration back to
 *       III. During the in-combat window the sweep preserves the current
 *       stepped-down tier (II or I) instead of forcing I. Revive / rejoin /
 *       first sighting of a living participant starts a fresh 3 s in-combat
 *       window at Regeneration I, so a downed player never returns with stale
 *       Regeneration III.</li>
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
    /** Last actual HP damage per participant; drives the 3 s out-of-combat rule. */
    private final Map<UUID, Long> lastDamageAt = new HashMap<>();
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
            // rejoin) starts a fresh 3 s in-combat window at the Regeneration I
            // floor before upgrading to III once out of combat.
            if (!livingAdventure.contains(id)) {
                livingAdventure.add(id);
                lastDamageAt.put(id, now);
                setInfiniteEffect(player, PotionEffectType.REGENERATION,
                        DifficultyRules.regenerationAmplifier(session.getDifficulty(), false), false);
            }
            // EZ permanent Resistance I (20%): keep it applied and visible in
            // the HUD, without ever overwriting a stronger/temporary resistance.
            final int resistanceAmplifier =
                    DifficultyRules.permanentResistanceAmplifier(session.getDifficulty());
            if (resistanceAmplifier >= 0) {
                ensurePermanentResistance(player, resistanceAmplifier);
            }
            setInfiniteEffect(player, PotionEffectType.MINING_FATIGUE, MINING_FATIGUE_AMPLIFIER, false);
            final long lastDamage = lastDamageAt.computeIfAbsent(id, ignored -> now);
            final boolean outOfCombat = isOutOfCombat(now, lastDamage,
                    player.getFireTicks() > 0,
                    player.hasPotionEffect(PotionEffectType.POISON),
                    player.hasPotionEffect(PotionEffectType.WITHER));
            final int regenAmplifier = outOfCombat
                    ? DifficultyRules.regenerationAmplifierOutOfCombat()
                    : DifficultyRules.inCombatRegenAmplifier(currentRegenAmplifier(player));
            setInfiniteEffect(player, PotionEffectType.REGENERATION, regenAmplifier, false);
        }
        // Forget players who left / stopped being participants, so a rejoin
        // starts again from the initial in-combat floor.
        lastDamageAt.keySet().retainAll(tracked);
        livingAdventure.retainAll(tracked);
    }

    private static int currentRegenAmplifier(final Player player) {
        final PotionEffect current = player.getPotionEffect(PotionEffectType.REGENERATION);
        return current == null ? -1 : current.getAmplifier();
    }

    /**
     * Keeps EZ's infinite Resistance I present with its HUD icon shown. Any
     * finite-duration (temporary) Resistance or stronger Resistance amplifier
     * is left untouched; if a temporary effect later expires, the next sweep
     * applies Resistance I again.
     */
    private static void ensurePermanentResistance(final Player player, final int amplifier) {
        final PotionEffect current = player.getPotionEffect(PotionEffectType.RESISTANCE);
        if (current != null && (current.getDuration() != PotionEffect.INFINITE_DURATION
                || current.getAmplifier() > amplifier)) {
            return;
        }
        setInfiniteEffect(player, PotionEffectType.RESISTANCE, amplifier, true);
    }

    /**
     * Out-of-combat predicate: at least {@link DifficultyRules#OUT_OF_COMBAT_MILLIS}
     * since the last actual damage and no fire / poison / wither. The pure rule
     * lives in {@link DifficultyRules#regenerationOutOfCombat}.
     */
    static boolean isOutOfCombat(final long now, final long lastDamageAt,
                                 final boolean burning, final boolean poisoned, final boolean withered) {
        return DifficultyRules.regenerationOutOfCombat(now, lastDamageAt, burning, poisoned, withered);
    }

    /**
     * Keeps one infinite effect at the wanted amplifier and icon visibility,
     * without re-spamming it every sweep.
     *
     * <p>A plain {@code addPotionEffect} cannot downgrade an existing infinite
     * effect: vanilla's {@code MobEffectInstance.update} only accepts a higher
     * amplifier, or the same amplifier with a longer duration. Regeneration II
     * (amp 1, infinite) added on top of infinite Regeneration III (amp 2) is
     * therefore silently ignored, and Paper's {@code addPotionEffect(effect,
     * force)} ignores {@code force} on this server. Removing the old instance
     * first makes the server accept the wanted amplifier for both downgrades
     * and upgrades. Also re-applies once when only the {@code icon} visibility
     * differs (e.g. upgrading an older hidden Resistance I to HUD-visible).
     * When amplifier, infinite duration and icon flag all match this is a pure
     * no-op — no remove, no add, no effect-timer churn.</p>
     */
    private static void setInfiniteEffect(final Player player, final PotionEffectType type,
                                          final int amplifier, final boolean showIcon) {
        final PotionEffect current = player.getPotionEffect(type);
        if (current != null && current.getAmplifier() == amplifier
                && current.getDuration() == PotionEffect.INFINITE_DURATION
                && current.hasIcon() == showIcon) {
            return;
        }
        if (current != null) {
            player.removePotionEffect(type);
        }
        player.addPotionEffect(new PotionEffect(type, PotionEffect.INFINITE_DURATION,
                amplifier, false, false, showIcon));
    }

    /**
     * Handles all {@link EntityDamageEvent} damage types (melee, projectile,
     * explosion, fire/lava, fall, poison, drowning, ...). Only hits where the
     * player actually loses HP — event not cancelled and
     * {@code getFinalDamage() > 0} after block / armor / Resistance — restart
     * the 3 s combat timer and immediately drop Regeneration by one tier
     * (III → II → I). Runs at MONITOR with {@code ignoreCancelled = false} so
     * cancelled full blocks are observed and skipped by
     * {@link DifficultyRules#isCombatHit(double, boolean)}.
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
        final io.github.zombiesaa.core.session.GamePlayer gp =
                session == null ? null : session.getPlayer(id);
        if (session == null || gameManager.cleaningUp()
                || session.getPhase() != io.github.zombiesaa.core.session.GamePhase.RUNNING
                || gp == null || gp.isDowned()) {
            return;
        }
        if (!DifficultyRules.isCombatHit(event.getFinalDamage(), event.isCancelled())) {
            return;
        }
        lastDamageAt.put(id, System.currentTimeMillis());
        if (player.isDead() || player.getGameMode() != GameMode.ADVENTURE) {
            return;
        }
        // Immediate one-tier downgrade (Regeneration III -> II -> I), never a
        // direct III -> I jump. Remove-then-add is required by setInfiniteEffect.
        final PotionEffect current = player.getPotionEffect(PotionEffectType.REGENERATION);
        final int currentAmplifier = current == null
                ? DifficultyRules.OUT_OF_COMBAT_REGEN_AMPLIFIER : current.getAmplifier();
        final int nextAmplifier = DifficultyRules.regenerationAmplifierAfterDamage(
                session.getDifficulty(), currentAmplifier);
        setInfiniteEffect(player, PotionEffectType.REGENERATION, nextAmplifier, false);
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
