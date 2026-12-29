package io.github.zombiesaa.runtime.zombie;

import io.github.zombiesaa.runtime.GameManager;
import io.github.zombiesaa.core.session.GamePlayer;
import io.github.zombiesaa.platform.PlayerSnapshot;
import io.github.zombiesaa.i18n.LocalizedText;
import io.github.zombiesaa.i18n.TextLang;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import org.bukkit.Bukkit;
import org.bukkit.GameMode;
import org.bukkit.Location;
import org.bukkit.entity.Player;
import org.bukkit.scheduler.BukkitTask;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.logging.Level;
import io.github.zombiesaa.runtime.hud.PlayerHud;
import io.github.zombiesaa.zombie.ZombieManager;

/**
 * Zombie cleanup service (R4-03d): session abort / cleanup, player restore and
 * the localized cleanup-reason / nearest-participant helpers that used to live
 * in ZombieManager. All base state is read/written through live host ports;
 * no state is copied.
 */
public final class ZombieCleanupService implements ZombieOperations.CleanupOperations {

    private final GameManager host;

    public ZombieCleanupService(final GameManager host) {
        if (host == null) {
            throw new NullPointerException("host");
        }
        this.host = host;
    }

    private static void cancelTask(final BukkitTask task) {
        if (task != null) {
            try {
                task.cancel();
            } catch (final RuntimeException ignored) {
                // already cancelled
            }
        }
    }

    // --------------------------------------------------------------- cleanup

    public void abortSetup() {
        host.setCleaningUp(true);
        try {
            host.m4Runtime().onSessionEnd();
            host.cancelHudTask();
            host.cancelReloadBarTask();
            // 2026-12-20: merged power-up bossbar 2-tick refresh task.
            host.cancelPowerUpBarTask();
            host.cancelBurstTasks();
            host.cancelCountdownTask();
            host.cancelRoundTask();
            host.cancelWaveTasks();
            host.incrementWaveGeneration();
            host.cancelWindowRepairTask();
            host.cancelSlimeWalkTask();
            host.cancelGhastAndHeavyChaserTasks();
            host.clearDoorHolograms();
            host.sneakRepairNextAt().clear();
            host.clearComponentDisplays();
            host.clearZombies();
            host.restoreBlocks();
            final Set<UUID> restored = new HashSet<>();
            for (final UUID id : new ArrayList<>(host.snapshots().keySet())) {
                final PlayerSnapshot snapshot = host.snapshots().remove(id);
                final Player online = Bukkit.getPlayer(id);
                if (snapshot != null && online != null) {
                    try {
                        snapshot.restore(online, null);
                    } catch (final RuntimeException ex) {
                        host.plugin().getLogger().log(Level.WARNING, "Rollback restore failed for " + online.getName(), ex);
                    }
                    restored.add(id);
                }
                host.huds().remove(id);
            }
            for (final Map.Entry<UUID, PlayerHud> entry : host.huds().entrySet()) {
                final Player online = Bukkit.getPlayer(entry.getKey());
                if (online != null && !restored.contains(entry.getKey())) {
                    online.setScoreboard(Bukkit.getScoreboardManager().getMainScoreboard());
                    online.sendActionBar(Component.empty());
                    online.resetTitle();
                    online.setExp(0.0f);
                    online.setLevel(0);
                }
            }
        } finally {
            host.clearPowerUpBars();
            host.huds().clear();
        // R4-03e fix: windowRuntimes() is the read-only admin view now that
        // cleanup runs outside the GameManager inheritance chain; mutate the
        // live backing map through the dedicated live accessor.
        host.liveWindowRuntimes().clear();
            host.nextWindowBreak().clear();
            host.burnUntil().clear();
            host.internalDamageVictims().clear();
            host.pendingArmorBypass().clear();
            host.actionBarUntil().clear();
            host.removeAllChaglugluCarriers();
            host.recordedChanges().clear();
            host.blockChanges().clear();
            host.clearSession();
            host.clearActiveMap();
            host.clearActiveWorld();
            host.clearActiveSpawn();
            host.setRoundTransitionPending(false);
            host.resetCountdownLeft();
            host.resetWaveState();
            host.incrementWaveGeneration();
            host.setCleaningUp(false);
        }
    }

    public void cleanupSession(final String reason) {
        if (host.session() == null || host.cleaningUp()) {
            return;
        }
        host.setCleaningUp(true);
        final List<Player> online = host.onlineParticipants();
        try {
            host.m4Runtime().onSessionEnd();
            host.cancelCountdownTask();
            host.cancelHudTask();
            host.cancelReloadBarTask();
            // 2026-12-20: merged power-up bossbar 2-tick refresh task.
            host.cancelPowerUpBarTask();
            host.cancelBurstTasks();
            host.cancelRoundTask();
            host.cancelWaveTasks();
            host.incrementWaveGeneration();
            host.cancelGameOverTask();
            host.cancelWindowRepairTask();
            host.cancelSlimeWalkTask();
            host.cancelGhastAndHeavyChaserTasks();
            host.clearDoorHolograms();
            host.sneakRepairNextAt().clear();
            host.clearComponentDisplays();
            host.clearZombies();
            host.restoreBlocks();

            Location lobby = host.worldManager().getSpawn("lobby");
            if (lobby == null && !Bukkit.getWorlds().isEmpty()) {
                lobby = Bukkit.getWorlds().get(0).getSpawnLocation();
            }
            final Set<UUID> restored = new HashSet<>();
            for (final UUID id : new ArrayList<>(host.snapshots().keySet())) {
                final PlayerSnapshot snapshot = host.snapshots().remove(id);
                final Player player = Bukkit.getPlayer(id);
                if (player == null) {
                    continue;
                }
                try {
                    snapshot.restore(player, lobby);
                } catch (final RuntimeException ex) {
                    host.plugin().getLogger().log(Level.WARNING, "Restore failed for " + player.getName(), ex);
                    player.getInventory().clear();
                    player.setGameMode(GameMode.ADVENTURE);
                    player.setScoreboard(Bukkit.getScoreboardManager().getMainScoreboard());
                    if (lobby != null) {
                        player.teleport(lobby);
                    }
                }
                restored.add(id);
            }
            // Snapshot.restore() already puts back each restored player's original
            // scoreboard. Only players that reconnected after quitting (their snapshot
            // was restored and removed at quit time) can still have a runtime HUD
            // without a snapshot; reset exactly those to the main board.
            for (final Map.Entry<UUID, PlayerHud> entry : host.huds().entrySet()) {
                final Player player = Bukkit.getPlayer(entry.getKey());
                if (player != null && !restored.contains(entry.getKey())) {
                    player.setScoreboard(Bukkit.getScoreboardManager().getMainScoreboard());
                    player.sendActionBar(Component.empty());
                    player.resetTitle();
                }
            }
            host.huds().clear();
            for (final Player player : online) {
                if (player.isOnline()) {
                    final String lang = LocalizedText.lang(player);
                    player.sendMessage(Component.text(TextLang.fmt(lang,
                            "Returned to the lobby. ({0})", "已返回大厅。（{0}）",
                            cleanupReasonText(reason, lang)), NamedTextColor.GRAY));
                }
            }
            host.plugin().getLogger().info("M2 host.session() cleaned up (" + reason + ")");
        } finally {
            // 2026-12-20: also hide the merged power-up bossbar on a normal
            // session() end (previously only abortSetup called this) so the bar
            // can never outlive the session() it belongs to.
            host.clearPowerUpBars();
        host.liveWindowRuntimes().clear();
            host.nextWindowBreak().clear();
            host.burnUntil().clear();
            host.internalDamageVictims().clear();
            host.pendingArmorBypass().clear();
            host.actionBarUntil().clear();
            host.slimeNextAttackAt().clear();
            host.chainLineageRoot().clear();
            host.chainLineageSpawned().clear();
            host.giantNextAttackAt().clear();
            host.pigZombieBaseSpeed().clear();
            host.clearSpawnWaveContext();
            host.removeAllChaglugluCarriers();
            host.recordedChanges().clear();
            host.blockChanges().clear();
            host.clearSession();
            host.clearActiveMap();
            host.clearActiveWorld();
            host.clearActiveSpawn();
            host.setRoundTransitionPending(false);
            host.resetCountdownLeft();
            host.resetWaveState();
            host.incrementWaveGeneration();
            host.setCleaningUp(false);
        }
    }

    /**
     * task-49: localised display form of an internal cleanup reason (IDs such
     * as {@code "admin stop"} stay unchanged as the method argument).
     */
    private static String cleanupReasonText(final String reason, final String lang) {
        if (!TextLang.isChinese(lang)) {
            return reason == null ? "host.session() ended" : reason;
        }
        if (reason == null) {
            return "对局已结束";
        }
        return switch (reason) {
            case "admin stop" -> "管理员停止";
            case "host.plugin() disable" -> "插件停用";
            case "player quit during countdown" -> "玩家在倒计时期间退出";
            case "last player quit" -> "最后一名玩家退出";
            case "game over" -> "游戏结束";
            case "player quit" -> "玩家退出";
            case "paused" -> "已暂停";
            default -> reason;
        };
    }

    // ------------------------------------------------- task-49 language helpers

    private static String nearestTieKey(final Player player) {
        return player == null ? "" : player.getUniqueId().toString();
    }

    /** Nearer wins; distance ties (<=1e-6) break by UUID for a deterministic pick. */
    private static boolean isPreferredNearest(final Player candidate, final double candidateDistSq,
                                              final Player current, final double currentDistSq) {
        if (current == null) {
            return true;
        }
        if (candidateDistSq < currentDistSq - 1.0e-6) {
            return true;
        }
        if (Math.abs(candidateDistSq - currentDistSq) <= 1.0e-6) {
            return nearestTieKey(candidate).compareTo(nearestTieKey(current)) < 0;
        }
        return false;
    }

    /**
     * task-49: language of the nearest online session() participant to a shared
     * world entity (mob nameplate) at spawn; English when none is online/near
     * or there is no session().
     */
    private String nearestParticipantLanguage(final Location at) {
        if (host.session() == null || at == null || at.getWorld() == null) {
            return TextLang.EN;
        }
        Player nearest = null;
        double bestDistSq = Double.MAX_VALUE;
        for (final GamePlayer gp : host.session().getPlayers()) {
            final Player candidate = Bukkit.getPlayer(gp.getUuid());
            if (candidate == null || !candidate.isOnline()
                    || candidate.getWorld() != at.getWorld()) {
                continue;
            }
            final double distSq;
            try {
                distSq = candidate.getLocation().distanceSquared(at);
            } catch (final RuntimeException ignored) {
                continue;
            }
            if (isPreferredNearest(candidate, distSq, nearest, bestDistSq)) {
                nearest = candidate;
                bestDistSq = distSq;
            }
        }
        return nearest == null ? TextLang.EN : LocalizedText.lang(nearest);
    }
}
