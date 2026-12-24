package io.github.zombiesaa.runtime.lifecycle;

import io.github.zombiesaa.compat.CubeMobCompat;
import io.github.zombiesaa.game.CombatRules;
import io.github.zombiesaa.game.GamePhase;
import io.github.zombiesaa.game.GamePlayer;
import io.github.zombiesaa.game.GameRules;
import io.github.zombiesaa.game.GameSession;
import io.github.zombiesaa.game.HotbarLayout;
import io.github.zombiesaa.components.M4Runtime;
import io.github.zombiesaa.runtime.admin.AdminDebugHost;
import io.github.zombiesaa.runtime.admin.AdminDebugService;
import io.github.zombiesaa.game.PlayerSnapshot;
import io.github.zombiesaa.game.GameDifficulty;
import io.github.zombiesaa.WorldManager;
import io.github.zombiesaa.ZombiesAAPlugin;
import io.github.zombiesaa.components.ArmorTier;
import io.github.zombiesaa.components.ComponentType;
import io.github.zombiesaa.components.PerkType;
import io.github.zombiesaa.components.PowerUpType;
import io.github.zombiesaa.components.SkillItemFactory;
import io.github.zombiesaa.components.SkillType;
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
import io.github.zombiesaa.weapon.WeaponFamily;
import io.github.zombiesaa.weapon.WeaponState;
import io.github.zombiesaa.weapon.WeaponType;
import io.github.zombiesaa.weapon.ShotBehavior;
import io.github.zombiesaa.zombie.ZombieKind;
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
import io.github.zombiesaa.game.RuntimeSupport;
import io.github.zombiesaa.hud.HotbarPlaceholders;
import io.github.zombiesaa.hud.PlayerHud;
import io.github.zombiesaa.runtime.hud.HudHost;
import io.github.zombiesaa.runtime.hud.HudService;
import io.github.zombiesaa.runtime.GameContext;
import io.github.zombiesaa.game.RuntimeSupport.ArmorDisplay;
import io.github.zombiesaa.game.RuntimeSupport.BlockChange;
import io.github.zombiesaa.game.RuntimeSupport.ComponentLabel;
import io.github.zombiesaa.game.RuntimeSupport.TrackedZombie;
import io.github.zombiesaa.game.RuntimeSupport.WindowRuntime;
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
import io.github.zombiesaa.game.*;
import io.github.zombiesaa.hud.PlayerHud;
import io.github.zombiesaa.runtime.lifecycle.GameLifecycleState;
import static io.github.zombiesaa.game.GameManager.reply;
import static io.github.zombiesaa.game.GameManager.replyf;
import static io.github.zombiesaa.game.RuntimeSupport.cancelTask;
import static io.github.zombiesaa.game.RuntimeSupport.clampInt;


/**
 * R4-06 session lifecycle service: start/stop/shutdown, countdown and round
 * transitions, /rejoin and /forcejoin, lobby-return helpers, status and the
 * session tick scheduler. It owns the lifecycle-only state (rejoin snapshots,
 * lobby-return tasks, guide preferences, difficulty leader, intro quote index,
 * Ghast/heavy-chaser tasks) and reads/writes the shared runtime state only
 * through the single {@link GameLifecycleState} object owned by RuntimeSupport.
 * GameManager keeps its public entry points as one-line delegates.
 */
public final class GameLifecycleService {

    private final GameManager host;
    private final GameLifecycleState state;

    private int introQuoteIndex;
    private final GameSettingsMenu settingsMenu;
    private final LoadoutProtectionListener loadoutProtection;
    private final PracticeDummyManager practiceDummies;
    private final Map<UUID, BukkitTask> lobbyReturnTasks = new HashMap<>();
    private final Set<UUID> hiddenGuides = new HashSet<>();
    private UUID difficultyLeaderId;
    private int initialPartySize = 1;
    private Difficulty worldDifficultyBeforeSession;
    private final Map<UUID, RejoinState> rejoinInventories = new LinkedHashMap<>();
    private BukkitTask ghastVolleyTask;
    private BukkitTask heavyChaserTask;

    private record RejoinState(ItemStack[] contents, int heldSlot, Set<PerkType> perks,
                               int extraHealthTier, int ultimatePerkTier) {
    }

    public GameLifecycleService(final GameManager host, final GameLifecycleState state) {
        this.host = java.util.Objects.requireNonNull(host, "host");
        this.state = java.util.Objects.requireNonNull(state, "state");
        this.settingsMenu = new GameSettingsMenu(host, host.plugin());
        this.loadoutProtection = new LoadoutProtectionListener(host, host.weaponItems(), host.skillItems(), settingsMenu);
        this.practiceDummies = new PracticeDummyManager(host, host.plugin());
    }

    public GameSettingsMenu settingsMenu() { return settingsMenu; }
    public LoadoutProtectionListener loadoutProtection() { return loadoutProtection; }
    public PracticeDummyManager practiceDummies() { return practiceDummies; }
    public UUID difficultyLeaderId() { return difficultyLeaderId; }
    public int initialPartySize() { return initialPartySize; }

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

    public boolean canChooseDifficulty(final Player player, final GameDifficulty target) {
        return player != null && state.session() != null && MapDifficultyRules.canSelect(
                state.session().getMapId(), target, player.getUniqueId(), difficultyLeaderId,
                initialPartySize, state.session().getPlayers().size(), state.session().getDifficulty(),
                state.session().isDifficultyLocked());
    }

    public boolean toggleGuideHidden(final Player player) {
        if (player == null) {
            return false;
        }
        final UUID id = player.getUniqueId();
        if (hiddenGuides.remove(id)) {
            if (state.session() != null && state.session().getPhase() == GamePhase.COUNTDOWN
                    && state.session().getPlayer(id) != null
                    && (player.getInventory().getItem(HotbarLayout.MELEE_SLOT) == null
                    || player.getInventory().getItem(HotbarLayout.MELEE_SLOT).getType().isAir())) {
                player.getInventory().setItem(HotbarLayout.MELEE_SLOT,
                        HotbarPlaceholders.guide(LocalizedText.lang(player)));
            }
            player.sendMessage(Component.text(TextLang.pick(LocalizedText.lang(player),
                    "The Guide book will appear again during preparation.",
                    "指南书将重新在准备阶段出现。"), NamedTextColor.GREEN));
            return false;
        }
        hiddenGuides.add(id);
        if (state.session() != null && state.session().getPhase() == GamePhase.COUNTDOWN
                && state.session().getPlayer(id) != null
                && HotbarPlaceholders.tagOf(player.getInventory().getItem(HotbarLayout.MELEE_SLOT))
                        == HotbarPlaceholders.Tag.GUIDE) {
            player.getInventory().setItem(HotbarLayout.MELEE_SLOT, null);
        }
        player.sendMessage(Component.text(TextLang.pick(LocalizedText.lang(player),
                "The Guide book is hidden.",
                "已隐藏指南书。"), NamedTextColor.YELLOW));
        return true;
    }

    public boolean tryUseLobbyBed(final PlayerInteractEvent event) {
        if (event == null || event.getHand() != EquipmentSlot.HAND) {
            return false;
        }
        final Action action = event.getAction();
        if (action != Action.RIGHT_CLICK_AIR && action != Action.RIGHT_CLICK_BLOCK) {
            return false;
        }
        if (HotbarPlaceholders.tagOf(event.getItem()) != HotbarPlaceholders.Tag.BED) {
            return false;
        }
        event.setCancelled(true);
        event.setUseInteractedBlock(Event.Result.DENY);
        event.setUseItemInHand(Event.Result.DENY);
        final Player player = event.getPlayer();
        if (state.session() == null || state.session().getPhase() != GamePhase.COUNTDOWN
                || state.session().getPlayer(player.getUniqueId()) == null) {
            return true;
        }
        requestReturnToLobby(player);
        return true;
    }

    private void requestReturnToLobby(final Player player) {
        final UUID id = player.getUniqueId();
        if (lobbyReturnTasks.containsKey(id)) {
            player.sendActionBar(Component.text(TextLang.pick(LocalizedText.lang(player),
                    "Returning to the lobby in 3 seconds...",
                    "将在 3 秒后返回大厅……"), NamedTextColor.YELLOW));
            return;
        }
        player.sendMessage(Component.text(TextLang.pick(LocalizedText.lang(player),
                "Returning to the lobby in 3 seconds.",
                "将在 3 秒后返回大厅。"), NamedTextColor.YELLOW));
        player.playSound(player.getLocation(), Sound.BLOCK_NOTE_BLOCK_PLING, 0.65f, 1.2f);
        lobbyReturnTasks.put(id, Bukkit.getScheduler().runTaskLater(state.plugin(),
                () -> finishReturnToLobby(player), PreGameRules.RETURN_TO_LOBBY_DELAY_TICKS));
    }

    private void finishReturnToLobby(final Player player) {
        final UUID id = player.getUniqueId();
        lobbyReturnTasks.remove(id);
        if (state.session() == null || state.session().getPhase() != GamePhase.COUNTDOWN
                || state.session().getPlayer(id) == null) {
            return;
        }
        leaveCountdownToLobby(player);
    }

    private void leaveCountdownToLobby(final Player player) {
        final UUID id = player.getUniqueId();
        if (state.session() == null || state.session().getPhase() != GamePhase.COUNTDOWN) {
            return;
        }
        settingsMenu.releaseFor(player);
        if (state.session().removePlayer(id) == null) {
            return;
        }
        settingsMenu.refreshOpenMenus();
        final PlayerSnapshot snapshot = state.snapshots().remove(id);
        state.huds().remove(id);
        host.clearPowerUpBars(id);
        host.restoreTabNames();
        final Location lobby = state.worldManager().getSpawn("lobby");
        if (snapshot != null) {
            snapshot.restore(player, lobby);
        } else if (lobby != null) {
            player.teleport(lobby);
        }
        player.sendMessage(Component.text(TextLang.pick(LocalizedText.lang(player),
                "Returned to the lobby.", "已返回大厅。"), NamedTextColor.GREEN));
        if (state.session().getPlayers().isEmpty()) {
            cleanupSession("all players returned to lobby during preparation");
            return;
        }
        host.broadcast(lang -> Component.text(TextLang.fmt(lang,
                "{0} returned to the lobby during preparation.",
                "{0} 在准备阶段返回了大厅。", player.getName()), NamedTextColor.YELLOW));
        host.updateHud();
    }

    private void cancelLobbyReturnTasks() {
        for (final BukkitTask task : lobbyReturnTasks.values()) {
            cancelTask(task);
        }
        lobbyReturnTasks.clear();
    }

    public void cancelLobbyReturnTask(final UUID id) {
        final BukkitTask task = lobbyReturnTasks.remove(id);
        if (task != null) {
            cancelTask(task);
        }
    }

    public boolean startGame(final CommandSender sender, final String rawKey, final List<UUID> requested) {
        if (state.session() != null) {
            replyf(sender, NamedTextColor.RED,
                    "A game is already running ({0}, round {1}). Use /zombies stop first.",
                    "已有对局正在进行（{0}，第 {1} 回合）。请先使用 /zombies stop。",
                    state.session().getMapId(), state.session().getDisplayRound());
            return false;
        }
        final String key = rawKey == null ? "" : rawKey.trim().toLowerCase(Locale.ROOT);
        final MapDefinition definition = state.maps().get(key);
        if (definition == null) {
            replyf(sender, NamedTextColor.RED,
                    "Unknown game map '{0}' (AA gameplay config is not loaded).",
                    "未知游戏地图“{0}”（AA 玩法配置未加载）。", rawKey);
            return false;
        }
        if (requested == null || requested.isEmpty()) {
            reply(sender, NamedTextColor.RED,
                    "No players to start the game with.", "没有可用于开局的玩家。");
            return false;
        }
        final List<Player> players = new ArrayList<>();
        final Set<UUID> seen = new LinkedHashSet<>();
        for (final UUID id : requested) {
            if (id == null || !seen.add(id)) {
                continue;
            }
            final Player online = Bukkit.getPlayer(id);
            if (online == null || !online.isOnline()) {
                replyf(sender, NamedTextColor.RED,
                        "Player is not online: {0}", "玩家不在线：{0}", id);
                return false;
            }
            players.add(online);
        }
        if (players.isEmpty()) {
            reply(sender, NamedTextColor.RED,
                    "No players to start the game with.", "没有可用于开局的玩家。");
            return false;
        }
        if (players.size() > definition.maxPlayers()) {
            replyf(sender, NamedTextColor.RED,
                    "Too many players: {0} > max {1}.",
                    "玩家过多：{0} > 上限 {1}。", players.size(), definition.maxPlayers());
            return false;
        }
        initialPartySize = players.size();
        difficultyLeaderId = sender instanceof Player hostPlayer
                && players.stream().anyMatch(candidate ->
                        candidate.getUniqueId().equals(hostPlayer.getUniqueId()))
                ? hostPlayer.getUniqueId() : null;
        if (definition.spawnPoints().isEmpty()) {
            replyf(sender, NamedTextColor.RED,
                    "Map '{0}' has no zombie spawn points configured; refusing to start.",
                    "地图“{0}”没有配置僵尸出生点，拒绝开局。", key);
            return false;
        }
        final World world = Bukkit.getWorld(definition.world());
        if (world == null) {
            replyf(sender, NamedTextColor.RED,
                    "Map '{0}' world is not loaded: {1}",
                    "地图“{0}”的世界未加载：{1}", key, definition.world());
            return false;
        }
        final Difficulty previousWorldDifficulty = world.getDifficulty();
        final SpawnPos spawnPos = definition.spawn();
        final Location spawn = new Location(world, spawnPos.x(), spawnPos.y(), spawnPos.z(),
                spawnPos.yaw(), spawnPos.pitch());

        readTimingConfig();
        // A brand-new game never inherits a previous game's /rejoin loadouts.
        rejoinInventories.clear();
        try {
            // Load the chunks synchronously so the first spawn/teleport is deterministic.
            world.getChunkAt(spawn);
            for (final SpawnPointDefinition point : definition.spawnPoints()) {
                world.getChunkAt(new Location(world, point.x(), point.y(), point.z()));
            }
            for (final Player player : players) {
                state.snapshots().put(player.getUniqueId(), PlayerSnapshot.capture(player));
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
            startHudTask();
            final MapIntroProfile startIntro = host.currentMapRules().intro();
            host.broadcast(players, lang -> Component.text(TextLang.fmt(lang,
                    "{0}: {1} player(s) starting at {2}.",
                    "{0}：{1} 名玩家正在开始游戏（地图：{2}）。",
                    startIntro.mapName(lang),
                    corePlayers.size(),
                    startIntro.mapName(lang)),
                    NamedTextColor.GOLD));
            if (state.countdownSeconds() <= 0) {
                beginRunningRoundOne();
            } else {
                beginCountdown();
            }
            return true;
        } catch (final RuntimeException ex) {
            state.plugin().getLogger().log(Level.SEVERE, "Failed to start AA session; rolling back", ex);
            abortSetup();
            reply(sender, NamedTextColor.RED,
                    "Failed to start the game (see server log).",
                    "游戏启动失败（请查看服务器日志）。");
            return false;
        }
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
        cancelLobbyReturnTasks();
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
            cancelTask(ghastVolleyTask);
            ghastVolleyTask = null;
            cancelTask(heavyChaserTask);
            heavyChaserTask = null;
            host.resetWaveState();
        }
    }

    public void cleanupSession(final String reason) {
        restoreWorldDifficulty();
        rejoinInventories.clear();
        difficultyLeaderId = null;
        initialPartySize = 1;
        cancelLobbyReturnTasks();
        practiceDummies.removeAll();
        settingsMenu.closeAll();
        // task-42: give every participant their plain Tab name back before the
        // superclass restores snapshots and drops the session (covers game
        // over end, /zombies stop, plugin disable, last-player quit and the
        // countdown-cancel path).
        host.restoreTabNames();
        host.performSessionCleanup(reason);
    }

    public void abortSetup() {
        restoreWorldDifficulty();
        rejoinInventories.clear();
        difficultyLeaderId = null;
        initialPartySize = 1;
        cancelLobbyReturnTasks();
        practiceDummies.removeAll();
        settingsMenu.closeAll();
        // task-42: also undo any Tab names written before the rollback.
        host.restoreTabNames();
        host.performAbortSetup();
    }

    public void sendStatus(final CommandSender sender) {
        for (final String line : statusLines()) {
            host.send(sender, line, NamedTextColor.GRAY);
        }
    }

    public List<String> statusLines() {
        final List<String> lines = new ArrayList<>();
        if (state.session() == null) {
            lines.add("GAME_STATUS=IDLE");
            return lines;
        }
        lines.add("GAME_STATUS=" + state.session().getPhase() + " MAP=" + state.session().getMapId()
                + " ROUND=" + state.session().getDisplayRound()
                + " ROUND_TABLE=" + state.session().getRound()
                + " ZOMBIES_LEFT=" + state.session().getRemainingZombies()
                + " VICTORY=" + state.session().isVictory());
        lines.add("GAME_TIMING countdown=" + state.countdownSeconds() + " round_gap=" + state.roundGapSeconds()
                + " game_over_delay=" + state.gameOverDelaySeconds()
                + " round_transition_pending=" + state.roundTransitionPending());
        final GameplayPreset preset = state.session().getRuleSet().preset();
        final StringBuilder enabledOptions = new StringBuilder();
        for (final GameplayOption option : GameplayOption.values()) {
            if (!state.session().getGameplayOptions().isEnabled(option)) {
                continue;
            }
            if (enabledOptions.length() > 0) {
                enabledOptions.append(',');
            }
            enabledOptions.append(option.getId());
        }
        lines.add("GAME_RULES preset=" + (preset == null ? "custom" : preset.getId())
                + " difficulty=" + state.session().getDifficulty().getId()
                + " enabled=" + enabledOptions);
        for (final GamePlayer gp : state.session().getPlayers()) {
            final Player online = Bukkit.getPlayer(gp.getUuid());
            final long now = System.currentTimeMillis();
            final WeaponState pistol = gp.getPistol();
            final WeaponState rifle = gp.getRifle();
            final WeaponState shotgun = gp.getShotgun();
            lines.add("GAME_PLAYER " + gp.getName() + " uuid=" + gp.getUuid()
                    + " online=" + (online != null) + " downed=" + gp.isDowned()
                    + " gold=" + gp.getGold() + " kills=" + gp.getKills()
                    + " pistol=" + pistol.getAmmoInMagazine() + "/" + pistol.getReserveAmmo()
                    + " pistol_reloading=" + pistol.isReloading(now)
                    + " rifle=" + rifle.getAmmoInMagazine() + "/" + rifle.getReserveAmmo()
                    + " rifle_reloading=" + rifle.isReloading(now)
                    + " shotgun=" + shotgun.getAmmoInMagazine() + "/" + shotgun.getReserveAmmo()
                    + " shotgun_reloading=" + shotgun.isReloading(now));
            lines.add("GAME_PROGRESSION " + gp.getName()
                    + " perks=" + host.perkSummary(gp)
                    + " armor=" + (gp.getArmorTier() == null ? "none" : gp.getArmorTier().getId())
                    + " extra_health_tier=" + gp.getExtraHealthTier()
                    + " ultimate_perk_tier=" + gp.getUltimatePerkTier()
                    + " max_health=" + host.formatDamage(gp.getMaxHealth())
                    + " skill=" + (gp.getSkill() == null ? "none" : gp.getSkill().getId())
                    + " skill_cooldown_ms=" + gp.getSkillCooldownRemainingMillis(now));
            if (online != null) {
                final StringBuilder loadout = new StringBuilder();
                for (int slot = 0; slot < 9; slot++) {
                    final ItemStack item = online.getInventory().getItem(slot);
                    if (item == null || item.getType().isAir()) {
                        continue;
                    }
                    final WeaponType weapon = state.weaponItems().weaponOf(item);
                    final SkillType skill = weapon == null ? state.skillItems().skillOf(item) : null;
                    if (weapon == null && skill == null) {
                        continue;
                    }
                    if (loadout.length() > 0) {
                        loadout.append(',');
                    }
                    loadout.append(slot + 1).append(':')
                            .append(weapon != null ? weapon.getId() : skill.getId());
                }
                lines.add("GAME_LOADOUT " + gp.getName() + " hotbar=" + loadout
                        + " held_slot=" + (online.getInventory().getHeldItemSlot() + 1));
            }
        }
        final StringBuilder powerUps = new StringBuilder();
        for (final PowerUpType type : PowerUpType.values()) {
            if (!type.isTimed()) {
                continue;
            }
            final long remaining = state.session().getPowerUpRemainingMillis(type, System.currentTimeMillis());
            if (remaining > 0L) {
                if (powerUps.length() > 0) {
                    powerUps.append(',');
                }
                powerUps.append(type.getId()).append(':').append(remaining).append("ms");
            }
        }
        lines.add("GAME_COMPONENTS power=" + state.session().isPowerOn()
                + " active_powerups=" + (powerUps.length() == 0 ? "none" : powerUps)
                + " dragons_wrath_uses=" + state.session().getDragonsWrathUses()
                + " dragons_wrath_next_cost=" + state.session().getDragonsWrathCost()
                + " bonus_gold_used=" + state.session().hasUsedBonusGold()
                + " pending_powerup_drops=" + state.m4Runtime().pendingPowerUpDrops());
        for (final ComponentDefinition component : state.activeMap().components()) {
            lines.add("GAME_COMPONENT " + component.id() + " type=" + component.type().getId()
                    + " trigger=" + component.trigger()
                    + (component.type() == io.github.zombiesaa.components.ComponentType.LUCKY_CHEST
                    ? " uses=" + state.session().getLuckyChestUses(component.id()) + "/" + component.uses()
                    + " cost=" + state.session().getLuckyChestCost(component.cost(), System.currentTimeMillis())
                    : ""));
        }
        for (final DoorDefinition door : state.activeMap().doors()) {
            lines.add("GAME_DOOR " + door.id() + " open=" + state.session().isDoorOpen(door.id())
                    + " cost=" + door.cost() + " trigger=" + door.trigger());
        }
        for (final WindowDefinition window : state.activeMap().windows()) {
            final WindowRuntime rt = state.liveWindowRuntimes().get(window.id());
            lines.add("GAME_WINDOW " + window.id() + " broken=" + state.session().getBrokenBoards(window.id())
                    + " intact_boards=" + (rt == null ? 0 : rt.remainingIntact())
                    + "/" + (rt == null ? 0 : rt.totalBoards()));
        }
        lines.add("GAME_RUNTIME zombies=" + state.zombies().size() + " block_changes=" + state.blockChanges().size()
                + " snapped_players=" + state.snapshots().size() + " burning=" + state.burnUntil().size());
        return lines;
    }

    private void readTimingConfig() {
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

    private void beginCountdown() {
        state.setCountdownLeft(state.countdownSeconds());
        settingsMenu.giveHotbarItems();
        practiceDummies.spawnAll();
        // 2026-12-20 feedback ("游戏开始 intro 准备阶段(30s)", English + Chinese
        // client screenshots): the whole intro is shown once per game —
        //   • ONE title: red Zombies / 僵尸末日 + one gray quote (per-game pick),
        //   • a PINK bossbar + waiting-lobby sidebar (HudManager, COUNTDOWN),
        //   • chat countdown lines at countdownLeft ∈ {20,10,5,4,3,2,1}:
        //     20/10 once each, then 5..1 every second (2026-12-20 09:34 feedback;
        //     the 15 s slot was removed on 2026-12-20 10:04),
        //   • a BLOCK_NOTE_BLOCK_HAT tick ONLY in the final 5 seconds (5,4,3,2,1;
        //     2026-12-20 09:23 feedback: no tick for 30..6).
        // The title is NEVER re-sent every second (the old behaviour re-showed
        // ALIEN ARCARIUM each tick); it exists for about 4 s only (2026-12-20
        // 09:xx feedback: fade 500 ms / stay 3000 ms / fade 500 ms), while the
        // sidebar + PINK bossbar carry the rest of the countdown.
        // The intro text/profile belongs to the active map rules (R2-04): AA
        // keeps its exact historical texts, Standard30 uses the same generic
        // texts with the map's own display name in both languages.
        introQuoteIndex = ThreadLocalRandom.current().nextInt(host.currentMapRules().intro().quoteCount());
        showIntroTitle();
        // 2026-12-20 09:34 feedback ("剩余5s时 左下角会进行倒计时 20s 15s 10s 会各自
        // 发一次"; 10:04 correction "将15s的挡位删掉"): chat countdown only at
        // countdownLeft = 20, 10, then 5..1 every second (15 is silent). The
        // initial value announces only if it is itself one of those seconds
        // (e.g. a 10 s countdown); 30/60 s starts stay silent until 20 s.
        if (GameIntroText.isCountdownAnnouncementSecond(state.countdownLeft())) {
            broadcastIntroStart();
        }
        // Initial tick only inside the final 5 seconds (a short countdown <= 5 s
        // still starts ticking right away; a 30 s intro is silent until 5 s).
        if (GameIntroText.isCountdownTickSoundSecond(state.countdownLeft())) {
            playCountdownTick();
        }
        host.updateHud();
        state.setCountdownTask(Bukkit.getScheduler().runTaskTimer(state.plugin(), () -> {
            if (state.session() == null || state.cleaningUp()) {
                cancelTask(state.countdownTask());
                state.setCountdownTask(null);
                return;
            }
            state.setCountdownLeft(state.countdownLeft() - 1);
            if (state.countdownLeft() > 0) {
                // 2026-12-20 09:23 feedback ("最后5s才会有打板的音效"):
                // BLOCK_NOTE_BLOCK_HAT only for countdownLeft = 5,4,3,2,1.
                if (GameIntroText.isCountdownTickSoundSecond(state.countdownLeft())) {
                    playCountdownTick();
                }
                // 2026-12-20 09:34: chat countdown at 20/10 once (15 s slot removed
                // 10:04), then 5/4/3/2/1 every second (same sentence for 5..1, [remake]).
                if (GameIntroText.isCountdownAnnouncementSecond(state.countdownLeft())) {
                    broadcastIntroStart();
                }
                host.updateHud();
            } else {
                cancelTask(state.countdownTask());
                state.setCountdownTask(null);
                beginRunningRoundOne();
            }
        }, 20L, 20L));
    }

    private void showIntroTitle() {
        final GameIntroText.TitleTiming timing = GameIntroText.introTitleTiming(state.countdownLeft());
        final MapIntroProfile intro = host.currentMapRules().intro();
        final Title.Times times = Title.Times.times(
                Duration.ofMillis(timing.fadeInMillis()),
                Duration.ofMillis(timing.stayMillis()),
                Duration.ofMillis(timing.fadeOutMillis()));
        for (final Player player : host.onlineParticipants()) {
            final String lang = GameIntroText.languageFor(player.locale());
            final Title shown = Title.title(
                    Component.text(intro.title(lang), NamedTextColor.RED),
                    Component.text(intro.quoteFor(lang, introQuoteIndex), NamedTextColor.GRAY),
                    times);
            player.showTitle(shown);
        }
    }

    private void broadcastIntroStart() {
        final MapIntroProfile intro = host.currentMapRules().intro();
        for (final Player player : host.onlineParticipants()) {
            final String lang = GameIntroText.languageFor(player.locale());
            player.sendMessage(Component.text(intro.startBroadcast(lang, state.countdownLeft()),
                    NamedTextColor.YELLOW));
        }
    }

    private void playCountdownTick() {
        for (final Player player : host.onlineParticipants()) {
            player.playSound(player.getLocation(), Sound.BLOCK_NOTE_BLOCK_HAT, 1.0f, 1.0f);
        }
    }

    private void beginRunningRoundOne() {
        if (state.session() == null || state.session().getPhase() != GamePhase.COUNTDOWN) {
            return;
        }
        if (!state.session().markRunning()) {
            return;
        }
        cancelLobbyReturnTasks();
        practiceDummies.removeAll();
        settingsMenu.closeAll();
        // The preparation phase uses a separate Guide + Pistol(10/999) hotbar.
        // Round 1 swaps in the real AA loadout and resets any pre-game shot
        // cooldown/reload so the temporary ammo cannot leak into the match.
        for (final GamePlayer gp : state.session().getPlayers()) {
            final Player online = Bukkit.getPlayer(gp.getUuid());
            if (online != null && online.isOnline()) {
                gp.resetPistolForGameStart();
                host.applyInGameLoadout(online);
            }
        }
        host.updateHud();
        state.setRoundTransitionPending(false);
        applySessionWorldDifficulty();
        // 2026-12-20: the PINK waiting-lobby intro bossbar belongs to COUNTDOWN
        // only; hide it immediately. The red "ROUND 1" title is now shown by
        // ZombieManager.spawnRound for every round (including round 1), so the
        // old duplicate "Alien + Eye Hunter are incoming" subtitle is gone.
        host.clearIntroBars();
        host.spawnRound(state.session().getRound());
    }

    public boolean forceStart(final CommandSender sender) {
        final String name = sender == null ? "Server" : sender.getName();
        if (state.session() == null) {
            reply(sender, NamedTextColor.RED,
                    "No active game to force start.", "当前没有可强制开始的对局。");
            return false;
        }
        if (state.session().getPhase() != GamePhase.COUNTDOWN) {
            reply(sender, NamedTextColor.RED,
                    "The game is not in the intro/countdown phase.",
                    "当前对局不在开场倒计时阶段。");
            return false;
        }
        // Cancel the countdown task FIRST so none of its remaining ticks can
        // call beginRunningRoundOne() again; beginRunningRoundOne() itself
        // keeps its phase/markRunning guards for repeated calls.
        cancelTask(state.countdownTask());
        state.setCountdownTask(null);
        state.setCountdownLeft(0);
        state.plugin().getLogger().info("[game] forcestart by " + name);
        host.broadcast(lang -> Component.text(name, NamedTextColor.AQUA)
                .append(Component.text(TextLang.pick(lang,
                        " force-started the game!", " 强制开始了游戏！"), NamedTextColor.YELLOW)));
        reply(sender, NamedTextColor.GREEN,
                "Force-started the game.", "已强制开始游戏。");
        beginRunningRoundOne();
        return true;
    }

    public boolean rejoin(final CommandSender sender) {
        if (!(sender instanceof final Player player)) {
            reply(sender, NamedTextColor.RED,
                    "Only players can use /rejoin.", "只有玩家可以使用 /rejoin。");
            return false;
        }
        if (state.session() == null) {
            reply(sender, NamedTextColor.RED,
                    "There is no active game to rejoin.", "当前没有可重新加入的对局。");
            return false;
        }
        final GamePlayer gp = state.session().getPlayer(player.getUniqueId());
        if (gp == null) {
            reply(sender, NamedTextColor.RED,
                    "You are not a player in the current game.",
                    "你不是当前对局中的玩家。");
            return false;
        }
        if (state.snapshots().containsKey(player.getUniqueId())) {
            reply(sender, NamedTextColor.YELLOW,
                    "You are already in the game.", "你已经在游戏中了。");
            return false;
        }
        if (state.session().getPhase() != GamePhase.RUNNING) {
            if (state.session().getPhase() == GamePhase.GAME_OVER) {
                reply(sender, NamedTextColor.RED,
                        "The game is already over; you can no longer rejoin.",
                        "游戏已经结束，无法再重新加入。");
            } else {
                reply(sender, NamedTextColor.RED,
                        "You can only rejoin while the game is running.",
                        "只能在游戏进行中重新加入。");
            }
            return false;
        }
        if (state.activeSpawn() == null) {
            reply(sender, NamedTextColor.RED,
                    "The game arena is not ready yet.", "游戏场地尚未就绪。");
            return false;
        }
        restoreRejoiningPlayer(player, gp);
        host.broadcast(lang -> Component.text(TextLang.fmt(lang,
                "{0} rejoined the game!", "{0} 重新加入了游戏！", gp.getName()),
                NamedTextColor.GOLD));
        return true;
    }

    public boolean forceJoin(final CommandSender sender, final String rawTarget) {
        final Player target;
        if (rawTarget == null || rawTarget.isBlank()) {
            if (!(sender instanceof final Player self)) {
                reply(sender, NamedTextColor.YELLOW,
                        "Usage: /forcejoin <player>", "用法：/forcejoin <玩家>");
                return false;
            }
            target = self;
        } else {
            final Player named = Bukkit.getPlayerExact(rawTarget.trim());
            if (named == null || !named.isOnline()) {
                replyf(sender, NamedTextColor.RED,
                        "Player not online: {0}", "玩家不在线：{0}", rawTarget);
                return false;
            }
            if (sender instanceof final Player self && !self.getUniqueId().equals(named.getUniqueId())
                    && !sender.hasPermission("zombies.admin")) {
                reply(sender, NamedTextColor.RED,
                        "You can only use /forcejoin on yourself.",
                        "你只能对自己使用 /forcejoin。");
                return false;
            }
            target = named;
        }
        if (state.session() == null) {
            reply(sender, NamedTextColor.RED,
                    "There is no active game to join.", "当前没有可加入的对局。");
            return false;
        }
        final UUID id = target.getUniqueId();
        final GamePlayer gp = state.session().getPlayer(id);
        if (gp != null) {
            if (state.snapshots().containsKey(id)) {
                replyf(sender, NamedTextColor.YELLOW,
                        "{0} is already in the game.", "{0} 已经在游戏中了。", target.getName());
                return false;
            }
            // Quit earlier in this session: same restore path as /rejoin.
            if (state.session().getPhase() != GamePhase.RUNNING) {
                if (state.session().getPhase() == GamePhase.GAME_OVER) {
                    replyf(sender, NamedTextColor.RED,
                            "The game is over; {0} can no longer rejoin.",
                            "游戏已经结束，{0} 无法再重新加入。", target.getName());
                } else {
                    reply(sender, NamedTextColor.RED,
                            "Rejoining is only possible while the game is running.",
                            "只能在游戏进行中重新加入。");
                }
                return false;
            }
            if (state.activeSpawn() == null) {
                reply(sender, NamedTextColor.RED,
                        "The game arena is not ready yet.", "游戏场地尚未就绪。");
                return false;
            }
            restoreRejoiningPlayer(target, gp);
            host.broadcast(lang -> Component.text(TextLang.fmt(lang,
                    "{0} rejoined the game!", "{0} 重新加入了游戏！", gp.getName()),
                    NamedTextColor.GOLD));
            if (sender != target) {
                replyf(sender, NamedTextColor.GREEN,
                        "{0} rejoined the game.", "{0} 重新加入了游戏。", gp.getName());
            }
            return true;
        }
        // A brand-new participant.
        if (state.session().getPhase() == GamePhase.GAME_OVER) {
            reply(sender, NamedTextColor.RED,
                    "The game is over; you can no longer join.",
                    "游戏已经结束，你无法再加入。");
            return false;
        }
        if (state.activeMap() == null || state.activeSpawn() == null) {
            reply(sender, NamedTextColor.RED,
                    "The game arena is not ready yet.", "游戏场地尚未就绪。");
            return false;
        }
        if (state.session().getPlayers().size() >= state.activeMap().maxPlayers()) {
            reply(sender, NamedTextColor.RED, "The game is full.", "游戏人数已满。");
            return false;
        }
        state.snapshots().put(id, PlayerSnapshot.capture(target));
        host.preparePlayer(target, state.activeSpawn());
        final GamePlayer joined = new GamePlayer(id, target.getName());
        if (!state.session().addPlayer(joined)) {
            // Practically unreachable (gp == null was checked above): undo.
            final PlayerSnapshot rollback = state.snapshots().remove(id);
            if (rollback != null) {
                rollback.restore(target, null);
            }
            replyf(sender, NamedTextColor.RED,
                    "{0} could not be added to the game.",
                    "无法将 {0} 加入游戏。", target.getName());
            return false;
        }
        host.syncPerkEffects(target, joined);
        if (state.session().getPhase() == GamePhase.COUNTDOWN) {
            host.applyPreGameLoadout(target, joined);
            settingsMenu.giveHotbarItem(target);
        }
        host.updateHud();
        host.broadcast(lang -> Component.text(TextLang.fmt(lang,
                "{0} joined the game!", "{0} 加入了游戏！", joined.getName()), NamedTextColor.GOLD));
        if (sender != target) {
            replyf(sender, NamedTextColor.GREEN,
                    "{0} joined the game.", "{0} 加入了游戏。", joined.getName());
        }
        return true;
    }

    public void saveRejoinState(final Player player, final GamePlayer gp) {
        final UUID id = gp.getUuid();
        if (!state.snapshots().containsKey(id)) {
            return;
        }
        final ItemStack[] raw = player.getInventory().getContents();
        final ItemStack[] copy = new ItemStack[raw.length];
        for (int i = 0; i < raw.length; i++) {
            copy[i] = raw[i] == null ? null : raw[i].clone();
        }
        rejoinInventories.put(id, new RejoinState(copy, player.getInventory().getHeldItemSlot(),
                new LinkedHashSet<>(gp.getPerks()), gp.getExtraHealthTier(), gp.getUltimatePerkTier()));
    }

    private void restoreRejoiningPlayer(final Player player, final GamePlayer gp) {
        final UUID id = gp.getUuid();
        state.snapshots().put(id, PlayerSnapshot.capture(player));
        final RejoinState saved = rejoinInventories.remove(id);
        // 2026-12-22 user rule: a quitter who comes back mid-round starts in
        // the DEAD state; only the next round start revives them. Do not clear
        // the quit flag via the normal round-start/resurrection path here.
        final boolean wasQuit = gp.isQuit();
        if (wasQuit) {
            gp.markRejoinedDead();
        } else {
            gp.reviveAtRoundStart();
        }
        if (saved != null) {
            // task-41: markDowned() no longer wipes perks, so a quitter may
            // still own the same perks / Extra Health tiers that were saved.
            // Restore the saved state EXACTLY: clear first, then re-grant, or
            // grantPerk(EXTRA_HEALTH) would stack the saved tiers on top of
            // the retained ones and double the quitter's max health.
            gp.clearPerks();
            for (final PerkType perk : saved.perks()) {
                if (perk != PerkType.EXTRA_HEALTH && perk != PerkType.ULTIMATE) {
                    gp.grantPerk(perk);
                }
            }
            for (int i = 0; i < saved.extraHealthTier(); i++) {
                gp.grantPerk(PerkType.EXTRA_HEALTH);
            }
            for (int i = 0; i < saved.ultimatePerkTier(); i++) {
                gp.grantPerk(PerkType.ULTIMATE);
            }
        }
        host.preparePlayer(player, state.activeSpawn());
        if (saved != null) {
            final ItemStack[] raw = saved.contents();
            final ItemStack[] copy = new ItemStack[raw.length];
            for (int i = 0; i < raw.length; i++) {
                copy[i] = raw[i] == null ? null : raw[i].clone();
            }
            player.getInventory().setContents(copy);
            player.getInventory().setHeldItemSlot(Math.max(0, Math.min(8, saved.heldSlot())));
        }
        host.syncPerkEffects(player, gp);
        player.setHealth(gp.getMaxHealth());
        state.m4Runtime().applyArmor(player, gp);
        if (gp.isDead()) {
            player.setGameMode(GameMode.SPECTATOR);
        }
        // task-43: /rejoin and /forcejoin (existing participant) re-pin hunger
        // after preparePlayer + inventory restore, before the HUD refresh.
        lockHunger(player);
        host.updateHud();
    }

    public void skipRound(final CommandSender sender, final Integer targetRound) {
        if (state.session() == null || state.session().getPhase() != GamePhase.RUNNING) {
            reply(sender, NamedTextColor.RED,
                    "There is no running game to skip a round in.",
                    "当前没有进行中的对局，无法跳过回合。");
            return;
        }
        if (sender instanceof final Player player
                && state.session().getPlayer(player.getUniqueId()) == null
                && !sender.hasPermission("zombies.admin")) {
            reply(sender, NamedTextColor.RED,
                    "Only players in the current game can skip rounds.",
                    "只有当前对局中的玩家可以跳过回合。");
            return;
        }
        final int currentSource = state.session().getRound();
        final int current = state.session().getDisplayRound();
        final int max = state.activeMap() == null ? 0 : state.activeMap().maxRound(state.session().getDifficulty());
        final int maxDisplay = DifficultyRoundRules.maxDisplayRound(
                state.session().getMapId(), state.session().getDifficulty(), max);
        final int targetSource;
        final int targetDisplay;
        if (targetRound == null) {
            // No argument: skip the current round -> the next displayed round.
            // EZ/Alien Arcadium jumps from source 70 to source 101 (display 71).
            targetSource = state.activeMap() == null ? -1
                    : DifficultyRoundRules.nextSourceRound(state.session().getMapId(),
                            state.session().getDifficulty(), currentSource, max);
            if (targetSource < 0 || state.activeMap() == null
                    || state.activeMap().round(targetSource, state.session().getDifficulty()).isEmpty()) {
                if (state.activeMap() != null && currentSource >= max) {
                    replyf(sender, NamedTextColor.RED,
                            "Round {0} is the last round; there is no round to skip to.",
                            "第 {0} 回合已是最后一回合，没有可跳过的后续回合。", current);
                } else {
                    replyf(sender, NamedTextColor.RED,
                            "No such round: {0} (configured 1..{1}).",
                            "不存在该回合：{0}（已配置 1..{1}）。", current + 1, maxDisplay);
                }
                return;
            }
            targetDisplay = DifficultyRoundRules.displayRound(state.session().getMapId(),
                    state.session().getDifficulty(), targetSource);
        } else {
            targetDisplay = targetRound;
            targetSource = DifficultyRoundRules.sourceRoundForDisplay(state.session().getMapId(),
                    state.session().getDifficulty(), targetRound, max);
            if (targetSource < 0 || state.activeMap() == null
                    || state.activeMap().round(targetSource, state.session().getDifficulty()).isEmpty()) {
                replyf(sender, NamedTextColor.RED,
                        "No such round: {0} (configured 1..{1}).",
                        "不存在该回合：{0}（已配置 1..{1}）。", targetRound, maxDisplay);
                return;
            }
            if (targetSource == currentSource) {
                replyf(sender, NamedTextColor.YELLOW,
                        "Already on round {0}; nothing to skip.",
                        "当前已经是第 {0} 回合，无需跳过。", current);
                return;
            }
        }
        if (!host.jumpToRound(targetSource)) {
            replyf(sender, NamedTextColor.RED,
                    "Could not skip to round {0}.", "无法跳过至第 {0} 回合。", targetDisplay);
            return;
        }
        // spawnRound inside jumpToRound has already shown the normal red ROUND
        // banner; only a gold chat line is added here, localised per client.
        for (final Player player : host.onlineParticipants()) {
            final String language = GameIntroText.languageFor(player.locale());
            final String message = GameIntroText.isChinese(language)
                    ? "已跳过至第 " + targetDisplay + " 回合！"
                    : "Skipped to round " + targetDisplay + "!";
            player.sendMessage(Component.text(message, NamedTextColor.GOLD));
        }
        // Participants already got the broadcast above; console / non-playing
        // admins get a separate green confirmation.
        final boolean senderIsParticipant = sender instanceof final Player player
                && state.session().getPlayer(player.getUniqueId()) != null;
        if (!senderIsParticipant) {
            replyf(sender, NamedTextColor.GREEN,
                    "Skipped from round {0} to round {1}.",
                    "已从第 {0} 回合跳过至第 {1} 回合。", current, targetDisplay);
        }
    }

    private void startHudTask() {
        cancelTask(state.hudTask());
        state.setHudTask(Bukkit.getScheduler().runTaskTimer(state.plugin(), this::tickSession, RuntimeSupport.HUD_PERIOD_TICKS, RuntimeSupport.HUD_PERIOD_TICKS));
        cancelTask(state.reloadBarTask());
        state.setReloadBarTask(Bukkit.getScheduler().runTaskTimer(state.plugin(), host::tickWeaponItems, 1L, 1L));
        // 2026-12-20 feedback (merged power-up bossbar "Double Gold, Insta Kill - 6.6s"):
        // refresh the single merged bar every 2 ticks so its countdown shows 0.1 s
        // precision; the 10-tick HUD task above alone would only update it every 0.5 s.
        host.startPowerUpBarTask();
        cancelTask(state.windowRepairTask());
        state.setWindowRepairTask(Bukkit.getScheduler().runTaskTimer(state.plugin(), host::tickSneakRepairs, 10L, 10L));
        // 2026-12-22: Slime / MagmaCube walking is the ordinary ground
        // MoveControl + PathNavigation lane (installed at spawn by
        // CubeGroundMovement, driven from maintainZombies every 500 ms). This
        // 1-tick task now only runs their manual melee.
        cancelTask(state.slimeWalkTask());
        state.setSlimeWalkTask(Bukkit.getScheduler().runTaskTimer(state.plugin(), host::tickSlimeWalking, 1L, 1L));
        // 2026-12-20 gap G-05: Ghast triple-fireball volleys. Vanilla AI is off on
        // the stationary Ghasts, so a 1-tick plugin scheduler drives the attack
        // (cadence/damage = FireballRules [remake]); cancelled on every cleanup.
        cancelTask(ghastVolleyTask);
        ghastVolleyTask = Bukkit.getScheduler().runTaskTimer(state.plugin(), host::tickGhastVolleys, 1L, 1L);
        // 2026-12-20 15:5x "检查巨人 铁傀儡是否做好了索敌": 1-tick driver for the
        // street-only heavy chasers (4 Giant kinds + Iron Golem). Pins the target
        // to the nearest living participant every tick, direct-drives a pathless
        // Giant and lands the Giant's manual melee (vanilla Giant has no goals).
        cancelTask(heavyChaserTask);
        heavyChaserTask = Bukkit.getScheduler().runTaskTimer(state.plugin(), host::tickHeavyChasers, 1L, 1L);
        host.spawnDoorHolograms();
        host.spawnComponentDisplays();
    }

    private void tickSession() {
        if (state.session() == null || state.cleaningUp()) {
            return;
        }
        final long now = System.currentTimeMillis();
        if (state.session().getPhase() == GamePhase.RUNNING) {
            host.updateComponentLabelVisibility();
            host.updateArmorDisplays();
            host.tickInteractionHints();
            for (final GamePlayer gp : state.session().getPlayers()) {
                if (gp.isDowned()) {
                    continue;
                }
                final Player player = Bukkit.getPlayer(gp.getUuid());
                if (player == null) {
                    continue;
                }
                host.syncPerkEffects(player, gp);
                for (final WeaponState state : gp.getOwnedWeaponStates()) {
                    final WeaponType type = state.getType();
                    if (type.isMelee() || !state.tick(now)) {
                        continue;
                    }
                    // A reload keeps ticking while the player swaps guns, so
                    // entering another weapon's cooldown never freezes it.
                    // 2026-12-20 task-50: reload completion keeps only the
                    // crossbow loading-end sound. The BLOCK_NOTE_BLOCK_PLING
                    // pling and the "<Weapon> reloaded (...)" actionbar are
                    // intentionally removed; updateHud() below clears the
                    // persistent red bold RELOADING indicator on the same tick.
                    player.playSound(player.getLocation(), Sound.ITEM_CROSSBOW_LOADING_END,
                            0.55f, host.reloadPitch(type));
                }
            }
            host.maintainZombies(now);
        }
        state.m4Runtime().tick(now);
        host.updateHud();
    }

    /** Cancels the two 1-tick drivers started by {@link #startHudTask()} (called by cleanup). */
    public void cancelGhastAndHeavyChaserTasks() {
        cancelTask(ghastVolleyTask);
        ghastVolleyTask = null;
        cancelTask(heavyChaserTask);
        heavyChaserTask = null;
    }


    /** Whether the player chose to hide guide items for this server lifetime. */
    public boolean isGuideHidden(final UUID playerId) {
        return hiddenGuides.contains(playerId);
    }

}
