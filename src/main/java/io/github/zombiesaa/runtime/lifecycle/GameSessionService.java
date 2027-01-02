package io.github.zombiesaa.runtime.lifecycle;
import io.github.arcadecore.api.JoinResult;
import io.github.arcadecore.api.LeaseAcquireResult;
import io.github.arcadecore.api.LeaseState;
import io.github.zombiesaa.runtime.PracticeDummyManager;
import io.github.zombiesaa.runtime.GameSettingsMenu;
import io.github.zombiesaa.runtime.GameManager;
import io.github.zombiesaa.runtime.HealthRegenManager;
import io.github.zombiesaa.api.CompanionStartRequest;
import io.github.zombiesaa.runtime.GameViewImpl;

import io.github.zombiesaa.compat.CubeMobCompat;
import io.github.zombiesaa.core.session.GamePlayer;
import io.github.zombiesaa.core.session.GameSession;
import io.github.zombiesaa.components.M4Runtime;
import io.github.zombiesaa.runtime.admin.AdminDebugHost;
import io.github.zombiesaa.runtime.admin.AdminDebugService;
import org.bukkit.plugin.Plugin;
import io.github.zombiesaa.components.SkillItemFactory;
import io.github.zombiesaa.core.map.MapIntroProfile;
import io.github.zombiesaa.core.map.MapRules;
import io.github.zombiesaa.i18n.LocalizedText;
import io.github.zombiesaa.i18n.TextLang;
import io.github.zombiesaa.map.BlockPos;
import io.github.zombiesaa.map.ComponentDefinition;
import io.github.zombiesaa.map.DoorDefinition;
import io.github.zombiesaa.map.MapDefinition;
import io.github.zombiesaa.map.MapLoader;
import io.github.zombiesaa.map.MapRegistry;
import io.github.zombiesaa.map.RoundDefinition;
import io.github.zombiesaa.map.SpawnPointDefinition;
import io.github.zombiesaa.map.SpawnPos;
import io.github.zombiesaa.map.WindowDefinition;
import io.github.zombiesaa.weapon.HeldFireCadence;
import io.github.zombiesaa.weapon.WeaponItemFactory;
import io.github.zombiesaa.zombie.CubeSplitRules;
import io.github.zombiesaa.zombie.DamageReductionRules;
import io.github.zombiesaa.zombie.HeavyMobRules;
import io.github.zombiesaa.zombie.ZombieRoundStats;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import net.kyori.adventure.title.Title;
import org.bukkit.Bukkit;
import org.bukkit.Color;
import org.bukkit.Difficulty;
import org.bukkit.FluidCollisionMode;
import org.bukkit.GameMode;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.Particle;
import org.bukkit.Sound;
import org.bukkit.World;
import org.bukkit.attribute.Attribute;
import org.bukkit.attribute.AttributeInstance;
import org.bukkit.block.Block;
import org.bukkit.block.data.BlockData;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.AbstractSkeleton;
import org.bukkit.entity.Entity;
import org.bukkit.entity.EntityType;
import org.bukkit.entity.Fireball;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Mob;
import org.bukkit.entity.Player;
import org.bukkit.entity.Projectile;
import org.bukkit.entity.Zombie;
import org.bukkit.event.Event;
import org.bukkit.event.block.Action;
import org.bukkit.event.entity.CreatureSpawnEvent;
import org.bukkit.event.entity.EntityExplodeEvent;
import org.bukkit.event.entity.EntityMountEvent;
import org.bukkit.event.entity.EntityTransformEvent;
import org.bukkit.event.entity.ExplosionPrimeEvent;
import org.bukkit.event.entity.SlimeSplitEvent;
import org.bukkit.event.entity.EntityDamageByEntityEvent;
import org.bukkit.event.entity.EntityDamageEvent;
import org.bukkit.event.entity.EntityDeathEvent;
import org.bukkit.event.entity.EntityTargetEvent;
import org.bukkit.event.entity.PlayerDeathEvent;
import org.bukkit.event.player.PlayerItemConsumeEvent;
import org.bukkit.event.player.PlayerItemHeldEvent;
import org.bukkit.event.player.PlayerItemDamageEvent;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.event.player.PlayerRespawnEvent;
import org.bukkit.inventory.EntityEquipment;
import org.bukkit.inventory.EquipmentSlot;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.Damageable;
import org.bukkit.persistence.PersistentDataType;
import org.bukkit.potion.PotionEffect;
import org.bukkit.potion.PotionEffectType;
import org.bukkit.projectiles.ProjectileSource;
import org.bukkit.scheduler.BukkitTask;
import org.bukkit.util.RayTraceResult;
import org.bukkit.util.Vector;
import java.io.IOException;
import java.io.InputStream;
import java.time.Duration;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Deque;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ThreadLocalRandom;
import java.util.logging.Level;
import io.github.zombiesaa.runtime.RuntimeSupport;
import io.github.zombiesaa.hud.HotbarPlaceholders;
import io.github.zombiesaa.runtime.hud.HudHost;
import io.github.zombiesaa.runtime.hud.HudService;
import io.github.zombiesaa.runtime.GameContext;
import io.github.zombiesaa.runtime.RuntimeSupport.ArmorDisplay;
import io.github.zombiesaa.runtime.RuntimeSupport.BlockChange;
import io.github.zombiesaa.runtime.RuntimeSupport.ComponentLabel;
import io.github.zombiesaa.runtime.RuntimeSupport.TrackedZombie;
import io.github.zombiesaa.runtime.RuntimeSupport.WindowRuntime;
import io.github.zombiesaa.runtime.map.MapHost;
import io.github.zombiesaa.runtime.map.MapService;
import io.github.zombiesaa.runtime.weapon.WeaponCombatService;
import io.github.zombiesaa.runtime.weapon.WeaponFxService;
import io.github.zombiesaa.runtime.weapon.WeaponHost;
import io.github.zombiesaa.runtime.weapon.WeaponSkillService;
import io.github.zombiesaa.runtime.zombie.ZombieBossService;
import io.github.zombiesaa.runtime.zombie.ZombieAiService;
import io.github.zombiesaa.runtime.zombie.ZombieCarrierService;
import io.github.zombiesaa.runtime.zombie.ZombieCleanupService;
import io.github.zombiesaa.runtime.zombie.ZombieFxService;
import io.github.zombiesaa.runtime.zombie.ZombieCubeService;
import io.github.zombiesaa.runtime.zombie.ZombieLifecycleService;
import io.github.zombiesaa.runtime.zombie.ZombieRangedService;
import io.github.zombiesaa.runtime.zombie.ZombieSpawnService;
import io.github.zombiesaa.runtime.zombie.ZombieUfoService;
import io.github.zombiesaa.zombie.ZombieManager;
import static io.github.zombiesaa.hud.HudManager.lockHunger;
import io.github.zombiesaa.core.session.*;
import io.github.zombiesaa.runtime.lifecycle.GameLifecycleState;
import static io.github.zombiesaa.runtime.GameManager.reply;
import static io.github.zombiesaa.runtime.GameManager.replyf;
import static io.github.zombiesaa.runtime.RuntimeSupport.cancelTask;
import static io.github.zombiesaa.runtime.RuntimeSupport.clampInt;

/**
 * P5 (R5-04): game start/stop/shutdown, cleanup/abort, timing config and
 * world-difficulty application.
 *
 * <p>Package-private collaborator of {@link GameLifecycleService}; it owns the
 * pre-session world difficulty and orchestrates the join/round collaborators.</p>
 */
final class GameSessionService {

    private final GameManager host;
    private final GameLifecycleState state;
    private final GameSettingsMenu settingsMenu;
    private final PracticeDummyManager practiceDummies;
    private final GameJoinService joins;
    private final GameRoundService rounds;
    private Difficulty worldDifficultyBeforeSession;

    GameSessionService(final GameManager host, final GameLifecycleState state,
                       final GameSettingsMenu settingsMenu, final PracticeDummyManager practiceDummies,
                       final GameJoinService joins, final GameRoundService rounds) {
        this.host = java.util.Objects.requireNonNull(host, "host");
        this.state = java.util.Objects.requireNonNull(state, "state");
        this.settingsMenu = java.util.Objects.requireNonNull(settingsMenu, "settingsMenu");
        this.practiceDummies = java.util.Objects.requireNonNull(practiceDummies, "practiceDummies");
        this.joins = java.util.Objects.requireNonNull(joins, "joins");
        this.rounds = java.util.Objects.requireNonNull(rounds, "rounds");
    }

    void setWorldDifficultyBeforeSession(final Difficulty difficulty) {
        this.worldDifficultyBeforeSession = difficulty;
    }

    public void applySessionWorldDifficulty() {
        if (state.activeWorld() == null || state.session() == null) {
            return;
        }
        state.activeWorld().setDifficulty(switch (state.session().getDifficulty()) {
            case EZ -> Difficulty.EASY;
            case NORMAL -> Difficulty.NORMAL;
            case RIP -> Difficulty.HARD;
        });
    }

    private void restoreWorldDifficulty() {
        if (state.activeWorld() != null && worldDifficultyBeforeSession != null) {
            state.activeWorld().setDifficulty(worldDifficultyBeforeSession);
        }
        worldDifficultyBeforeSession = null;
    }

    public JoinResult startGame(final CommandSender sender, final String rawKey, final List<UUID> requested) {
        if (state.session() != null) {
            return reject(sender,
                    "A game is already running ({0}, round {1}). Use /zombies stop first.",
                    "已有对局正在进行（{0}，第 {1} 回合）。请先使用 /zombies stop。",
                    state.session().getMapId(), state.session().getDisplayRound());
        }
        final String key = rawKey == null ? "" : rawKey.trim().toLowerCase(Locale.ROOT);
        final MapDefinition definition = state.maps().get(key);
        if (definition == null) {
            return reject(sender,
                    "Unknown game map '{0}' (AA gameplay config is not loaded).",
                    "未知游戏地图“{0}”（AA 玩法配置未加载）。", rawKey);
        }
        if (requested == null || requested.isEmpty()) {
            return reject(sender,
                    "No players to start the game with.", "没有可用于开局的玩家。");
        }
        final List<Player> players = new ArrayList<>();
        final Set<UUID> seen = new LinkedHashSet<>();
        for (final UUID id : requested) {
            if (id == null || !seen.add(id)) {
                continue;
            }
            final Player online = Bukkit.getPlayer(id);
            if (online == null || !online.isOnline()) {
                return reject(sender,
                        "Player is not online: {0}", "玩家不在线：{0}", id);
            }
            players.add(online);
        }
        if (players.isEmpty()) {
            return reject(sender,
                    "No players to start the game with.", "没有可用于开局的玩家。");
        }
        if (players.size() > definition.maxPlayers()) {
            return reject(sender,
                    "Too many players: {0} > max {1}.",
                    "玩家过多：{0} > 上限 {1}。", players.size(), definition.maxPlayers());
        }
        if (definition.spawnPoints().isEmpty()) {
            return reject(sender,
                    "Map '{0}' has no zombie spawn points configured; refusing to start.",
                    "地图“{0}”没有配置僵尸出生点，拒绝开局。", key);
        }
        final World world = Bukkit.getWorld(definition.world());
        if (world == null) {
            return reject(sender,
                    "Map '{0}' world is not loaded: {1}",
                    "地图“{0}”的世界未加载：{1}", key, definition.world());
        }
        final Difficulty previousWorldDifficulty = world.getDifficulty();
        final SpawnPos spawnPos = definition.spawn();
        final Location spawn = new Location(world, spawnPos.x(), spawnPos.y(), spawnPos.z(),
                spawnPos.yaw(), spawnPos.pitch());

        // Optional companion extension: the provider spawns/returns real
        // server players before the GameSession participant list is frozen.
        final List<Player> companions = host.companionBridge().provideCompanions(
                new CompanionStartRequest(sender, key, definition.maxPlayers(), spawn.clone(),
                        List.copyOf(players)));
        for (final Player companion : companions) {
            players.add(companion);
        }
        if (players.size() > definition.maxPlayers()) {
            host.companionBridge().notifySessionEnded(null);
            return reject(sender,
                    "Too many players (including companions): {0} > max {1}.",
                    "玩家过多（含陪玩）：{0} > 上限 {1}。", players.size(), definition.maxPlayers());
        }
        joins.setParty(sender instanceof Player hostPlayer
                && players.stream().anyMatch(candidate ->
                        candidate.getUniqueId().equals(hostPlayer.getUniqueId()))
                ? hostPlayer.getUniqueId() : null, players.size());

        readTimingConfig();
        // A brand-new game never inherits a previous game's /rejoin loadouts.
        joins.clearRejoinInventories();
        try {
            // Load the chunks synchronously so the first spawn/teleport is deterministic.
            world.getChunkAt(spawn);
            for (final SpawnPointDefinition point : definition.spawnPoints()) {
                world.getChunkAt(new Location(world, point.x(), point.y(), point.z()));
            }
            // Core captures the lobby baseline once, before ZombiesAA touches
            // the player. All players (including companions) are leased
            // atomically; any denial leaves no partial lease behind.
            // Strip any stale AA infinite effects first: an earlier build could
            // leave Regeneration/Mining Fatigue (and EZ Resistance) on a player,
            // and Core's snapshot would otherwise capture and re-apply them on
            // every future exit.
            for (final Player player : players) {
                HealthRegenManager.clearStaleGameEffects(player);
            }
            host.arcadeLeases().beginNewTicket();
            final List<UUID> participantIds = players.stream().map(Player::getUniqueId).toList();
            final LeaseAcquireResult acquired = host.arcadeLeases()
                    .acquireParticipants(participantIds, LeaseState.PREPARING);
            if (!acquired.success()) {
                final String message = host.arcadeLeases()
                        .describeFailure(acquired, LocalizedText.lang(sender));
                host.arcadeLeases().releaseAll();
                host.companionBridge().notifySessionEnded(null);
                return JoinResult.rejected(Component.text(message, NamedTextColor.RED));
            }
            final List<GamePlayer> corePlayers = new ArrayList<>();
            for (final Player player : players) {
                host.preparePlayer(player, spawn);
                corePlayers.add(new GamePlayer(player.getUniqueId(), player.getName()));
            }
            state.setActiveMap(definition);
            state.setActiveWorld(world);
            host.restoreDoorBlocks();
            state.setActiveSpawn(spawn.clone());
            state.setSession(new GameSession(key, corePlayers));
            host.companionBridge().notifySessionStarted(new GameViewImpl(host));
            worldDifficultyBeforeSession = previousWorldDifficulty;
            applySessionWorldDifficulty();
            if (state.countdownSeconds() > 0) {
                // Preparation uses its own loadout, not the in-game preset:
                // slot 1 Guide (blank), slot 2 Pistol (10/999, usable), centre
                // slot Settings (added by beginCountdown below).
                for (final Player player : players) {
                    host.applyPreGameLoadout(player, state.session().getPlayer(player.getUniqueId()));
                }
            }
            state.liveWindowRuntimes().clear();
            state.nextWindowBreak().clear();
            state.burnUntil().clear();
            state.internalDamageVictims().clear();
            state.pendingArmorBypass().clear();
            state.actionBarUntil().clear();
            state.setRoundTransitionPending(false);
            host.initWindowRuntimes();
            host.cleanupArenaDecor();
            rounds.startHudTask();
            final MapIntroProfile startIntro = host.currentMapRules().intro();
            host.broadcast(players, lang -> Component.text(TextLang.fmt(lang,
                    "{0}: {1} player(s) starting at {2}.",
                    "{0}：{1} 名玩家正在开始游戏（地图：{2}）。",
                    startIntro.mapName(lang),
                    corePlayers.size(),
                    startIntro.mapName(lang)),
                    NamedTextColor.GOLD));
            if (state.countdownSeconds() <= 0) {
                rounds.beginRunningRoundOne();
            } else {
                rounds.beginCountdown();
            }
            return JoinResult.accepted(Component.text(TextLang.pick(LocalizedText.lang(sender),
                    "Starting Zombies...", "正在开始 Zombies……"), NamedTextColor.GREEN));
        } catch (final RuntimeException ex) {
            state.plugin().getLogger().log(Level.SEVERE, "Failed to start AA session; rolling back", ex);
            abortSetup();
            return reject(sender,
                    "Failed to start the game (see server log).",
                    "游戏启动失败（请查看服务器日志）。");
        }
    }

    private static JoinResult reject(final CommandSender sender, final String en, final String zh,
                                     final Object... args) {
        final String lang = LocalizedText.lang(sender);
        final String text = args.length == 0 ? TextLang.pick(lang, en, zh)
                : TextLang.fmt(lang, en, zh, args);
        return JoinResult.rejected(Component.text(text, NamedTextColor.RED));
    }

    public void stopGame(final CommandSender sender) {
        if (state.session() == null) {
            reply(sender, NamedTextColor.YELLOW,
                    "No active game to stop.", "当前没有可停止的对局。");
            return;
        }
        final List<Player> online = host.onlineParticipants();
        host.broadcast(online, lang -> Component.text(TextLang.pick(lang,
                "Game stopped by an admin. Returning everyone to the lobby.",
                "管理员已停止游戏。正在将所有人送回大厅。"), NamedTextColor.YELLOW));
        cleanupSession("admin stop");
        reply(sender, NamedTextColor.GREEN,
                "Stopped the active game and cleaned up.", "已停止当前对局并完成清理。");
    }

    public void shutdown() {
        joins.cancelLobbyReturnTasks();
        practiceDummies.removeAll();
        if (state.session() != null) {
            cleanupSession("plugin disable");
        } else {
            cancelTask(state.countdownTask());
            state.setCountdownTask(null);
            cancelTask(state.hudTask());
            state.setHudTask(null);
            cancelTask(state.reloadBarTask());
            state.setReloadBarTask(null);
            // 2026-12-20: cancels the 2-tick merged power-up bossbar refresh too.
            host.clearPowerUpBars();
            host.cancelBurstTasks();
            cancelTask(state.roundTask());
            state.setRoundTask(null);
            cancelTask(state.gameOverTask());
            state.setGameOverTask(null);
            cancelTask(state.windowRepairTask());
            state.setWindowRepairTask(null);
            rounds.cancelGhastAndHeavyChaserTasks();
            host.resetWaveState();
        }
        // Defensive: a failed start or an early shutdown can leave a ticket
        // without a live session; never strand a player in a zombie lease.
        host.arcadeLeases().releaseAll();
    }

    public void cleanupSession(final String reason) {
        final UUID previousSessionId = state.session() == null ? null : state.session().getId();
        final List<UUID> previousParticipants = participantIds();
        restoreWorldDifficulty();
        joins.resetSessionState();
        practiceDummies.removeAll();
        settingsMenu.closeAll();
        // task-42: give every participant their plain Tab name back before the
        // superclass restores snapshots and drops the session (covers game
        // over end, /zombies stop, plugin disable, last-player quit and the
        // countdown-cancel path).
        host.restoreTabNames();
        host.performSessionCleanup(reason);
        // Core restores each leased player's lobby baseline, returns them to
        // the lobby they came from and re-applies lobby HUD/items/buffs. Do
        // this after ZombiesAA has cancelled its tasks and cleared its HUD.
        host.arcadeLeases().releaseAll();
        clearStaleGameEffects(previousParticipants);
        host.companionBridge().notifySessionEnded(previousSessionId);
    }

    public void abortSetup() {
        final UUID previousSessionId = state.session() == null ? null : state.session().getId();
        final List<UUID> previousParticipants = participantIds();
        restoreWorldDifficulty();
        joins.resetSessionState();
        practiceDummies.removeAll();
        settingsMenu.closeAll();
        // task-42: also undo any Tab names written before the rollback.
        host.restoreTabNames();
        host.performAbortSetup();
        host.arcadeLeases().releaseAll();
        clearStaleGameEffects(previousParticipants);
        host.companionBridge().notifySessionEnded(previousSessionId);
    }

    private List<UUID> participantIds() {
        final GameSession session = state.session();
        if (session == null) {
            return List.of();
        }
        final List<UUID> ids = new ArrayList<>();
        for (final GamePlayer player : session.getPlayers()) {
            if (player != null && player.getUuid() != null) {
                ids.add(player.getUuid());
            }
        }
        return ids;
    }

    private static void clearStaleGameEffects(final List<UUID> participantIds) {
        for (final UUID id : participantIds) {
            final Player online = Bukkit.getPlayer(id);
            if (online != null) {
                HealthRegenManager.clearStaleGameEffects(online);
            }
        }
    }

    void readTimingConfig() {
        // 2026-12-20 feedback ("游戏开始 intro 准备阶段(30s)"): the default
        // countdown is now the 30 s opening intro/preparation phase; allowed
        // range 0..120, where 0 skips the intro and starts round 1 at once.
        state.setCountdownSeconds(clampInt(state.plugin().getConfig().getInt("game.countdown-seconds", 30), 0, 120));
        state.setRoundGapSeconds(clampInt(state.plugin().getConfig().getInt("game.round-gap-seconds", 3), 0, 60));
        state.setGameOverDelaySeconds(clampInt(state.plugin().getConfig().getInt("game.game-over-delay-seconds", 3), 0, 60));
        state.setWindowBreakIntervalMillis((long) (Math.max(0.25,
                state.plugin().getConfig().getDouble("game.window-break-interval-seconds", 1.5)) * 1000.0));
        state.setWindowBreakRadius(Math.max(0.5,
                state.plugin().getConfig().getDouble("game.window-break-radius", RuntimeSupport.WINDOW_BREAK_RADIUS_DEFAULT)));
        // 2026-12-20 15:0x user ruling: the three core power-ups (Insta Kill /
        // Max Ammo / Shopping Spree) follow the fixed-round schedule
        // (PowerUpScheduleRules, three independently locked patterns); the
        // per-kill random drop only produces Double Gold / Carpenter / Bonus
        // Gold and is enabled by default at 0.10. See config.yml.
        state.setPowerUpDropChance(Math.max(0.0, Math.min(1.0,
                state.plugin().getConfig().getDouble("game.power-up-drop-chance", 0.10))));
        state.setPowerUpDropLifetimeSeconds(clampInt(
                state.plugin().getConfig().getInt("game.power-up-drop-lifetime-seconds", 30), 5, 300));
    }
}
