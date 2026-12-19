package io.github.zombiesaa.game;

import io.github.zombiesaa.WorldManager;
import io.github.zombiesaa.ZombiesAAPlugin;
import org.bukkit.Bukkit;
import org.bukkit.GameMode;
import org.bukkit.World;
import org.bukkit.attribute.Attribute;
import org.bukkit.attribute.AttributeInstance;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.entity.EntityRegainHealthEvent;
import org.bukkit.scheduler.BukkitTask;

import java.util.Map;

/**
 * Hypixel-style 1.8.9 slow natural regeneration for AA game sessions.
 *
 * <p>Why this exists:</p>
 * <ol>
 *   <li>The lobby grants a permanent Saturation effect (comfort buff). It is
 *       stripped on entry, but any hidden saturation left on the player would
 *       otherwise trigger vanilla's fast "saturation boost" heal (1 HP every
 *       10 ticks at full hunger) and completely break Zombies balance.</li>
 *   <li>1.8.9 shows a permanently full hunger bar, so we cannot lower the
 *       visible food level to slow healing down.</li>
 *   <li>Regeneration potion effects (e.g. the Heal skill) must keep working;
 *       only passive food/saturation healing is replaced.</li>
 * </ol>
 *
 * <p>The method:</p>
 * <ul>
 *   <li>Turn off the {@code naturalRegeneration} gamerule on every game world.
 *       That kills both the slow 80-tick heal and the fast saturation boost in
 *       one engine-level switch, independent of the player's food/saturation.</li>
 *   <li>Provide all in-game passive healing from a deterministic scheduler:
 *       +1 HP (half a heart) every 80 ticks (4 s), which is vanilla's slow
 *       natural regeneration interval and matches the 1.8.9 feel.</li>
 *   <li>Cancel any surviving {@link EntityRegainHealthEvent.RegainReason#SATIATED}
 *       heal for session participants as a belt-and-suspenders guard, in case a
 *       game world's gamerule is changed at runtime.</li>
 * </ul>
 *
 * <p>Food stays at 20/20 throughout a session; there is deliberately no
 * hidden saturation reservoir to exploit.</p>
 */
public final class HealthRegenManager implements Listener {
    /** One unit of {@code Player#getHealth()} is half a vanilla heart. */
    private static final double HEAL_PER_INTERVAL = 1.0;
    /** 80 ticks = 4 seconds: vanilla slow natural-regeneration interval. */
    private static final long HEAL_INTERVAL_TICKS = 80L;

    private final ZombiesAAPlugin plugin;
    private final WorldManager worldManager;
    private final GameManager gameManager;

    private BukkitTask healTask;

    public HealthRegenManager(final ZombiesAAPlugin plugin, final WorldManager worldManager,
                              final GameManager gameManager) {
        this.plugin = plugin;
        this.worldManager = worldManager;
        this.gameManager = gameManager;
    }

    /** Applies world rules and starts the slow-heal task. Safe to call once. */
    public void enable() {
        disable();
        for (final Map.Entry<String, World> entry : worldManager.snapshot().entrySet()) {
            if (!worldManager.isMain(entry.getKey())) {
                applyNoNaturalRegeneration(entry.getValue());
            }
        }
        healTask = Bukkit.getScheduler().runTaskTimer(plugin, this::tick,
                HEAL_INTERVAL_TICKS, HEAL_INTERVAL_TICKS);
    }

    /** Stops the task. World gamerules are left as-is (they are world state). */
    public void disable() {
        if (healTask != null) {
            healTask.cancel();
            healTask = null;
        }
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
        for (final Player player : Bukkit.getOnlinePlayers()) {
            if (!gameManager.isParticipant(player.getUniqueId())
                    || player.isDead()
                    || player.getGameMode() != GameMode.ADVENTURE) {
                // Dead/downed players are SPECTATOR; only living participants heal.
                continue;
            }
            final AttributeInstance maxHealthAttribute = player.getAttribute(Attribute.MAX_HEALTH);
            final double maxHealth = maxHealthAttribute == null ? 20.0 : maxHealthAttribute.getValue();
            final double health = player.getHealth();
            if (health >= maxHealth) {
                continue;
            }
            player.heal(Math.min(HEAL_PER_INTERVAL, maxHealth - health));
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
