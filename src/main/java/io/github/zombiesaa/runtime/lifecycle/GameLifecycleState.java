package io.github.zombiesaa.runtime.lifecycle;

import io.github.zombiesaa.core.session.GameSession;
import io.github.zombiesaa.runtime.hud.PlayerHud;
import io.github.zombiesaa.platform.PlayerSnapshot;
import io.github.zombiesaa.runtime.RuntimeSupport;
import io.github.zombiesaa.map.MapDefinition;
import org.bukkit.Location;
import org.bukkit.World;
import org.bukkit.scheduler.BukkitTask;

import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/**
 * Narrow mutable-state port used by {@link GameLifecycleService} (R4-06/R4-07).
 *
 * <p>The single implementation is the one {@link RuntimeSupport} composed by
 * {@code GameManager}. Every getter returns the live field or the live backing
 * collection; every setter writes that same field. No copies, projections or
 * second runtime are created here.</p>
 */
public interface GameLifecycleState extends io.github.zombiesaa.runtime.GameContext {

    void setSession(GameSession session);

    void setActiveMap(MapDefinition activeMap);

    void setActiveWorld(World activeWorld);

    void setActiveSpawn(Location activeSpawn);

    Map<UUID, PlayerSnapshot> snapshots();

    Map<UUID, PlayerHud> huds();

    Map<String, RuntimeSupport.WindowRuntime> liveWindowRuntimes();

    Map<UUID, Long> nextWindowBreak();

    Map<UUID, Long> burnUntil();

    Set<UUID> internalDamageVictims();

    Map<UUID, Double> pendingArmorBypass();

    Map<UUID, Long> actionBarUntil();

    List<RuntimeSupport.BlockChange> blockChanges();

    int countdownLeft();

    void setCountdownLeft(int countdownLeft);

    int countdownSeconds();

    void setCountdownSeconds(int countdownSeconds);

    int roundGapSeconds();

    void setRoundGapSeconds(int roundGapSeconds);

    int gameOverDelaySeconds();

    void setGameOverDelaySeconds(int gameOverDelaySeconds);

    boolean roundTransitionPending();

    void setRoundTransitionPending(boolean roundTransitionPending);

    long roundStartedAtMillis();

    void setRoundStartedAtMillis(long roundStartedAtMillis);

    long roundsClockStartedAtMillis();

    void setRoundsClockStartedAtMillis(long roundsClockStartedAtMillis);

    long windowBreakIntervalMillis();

    void setWindowBreakIntervalMillis(long windowBreakIntervalMillis);

    double windowBreakRadius();

    void setWindowBreakRadius(double windowBreakRadius);

    double powerUpDropChance();

    void setPowerUpDropChance(double powerUpDropChance);

    int powerUpDropLifetimeSeconds();

    void setPowerUpDropLifetimeSeconds(int powerUpDropLifetimeSeconds);

    BukkitTask countdownTask();

    void setCountdownTask(BukkitTask countdownTask);

    BukkitTask hudTask();

    void setHudTask(BukkitTask hudTask);

    BukkitTask reloadBarTask();

    void setReloadBarTask(BukkitTask reloadBarTask);

    BukkitTask roundTask();

    void setRoundTask(BukkitTask roundTask);

    BukkitTask gameOverTask();

    void setGameOverTask(BukkitTask gameOverTask);

    BukkitTask windowRepairTask();

    void setWindowRepairTask(BukkitTask windowRepairTask);

    BukkitTask slimeWalkTask();

    void setSlimeWalkTask(BukkitTask slimeWalkTask);

    boolean hasPendingWaves();

    void resetWaveState();
}
