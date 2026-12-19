package io.github.zombiesaa.game;

import io.github.zombiesaa.game.CombatRules;
import io.github.zombiesaa.game.GamePhase;
import io.github.zombiesaa.game.GamePlayer;
import io.github.zombiesaa.game.GameRules;
import io.github.zombiesaa.game.GameSession;
import io.github.zombiesaa.game.HotbarLayout;
import io.github.zombiesaa.components.M4Runtime;
import io.github.zombiesaa.game.PlayerSnapshot;

import io.github.zombiesaa.WorldManager;
import io.github.zombiesaa.ZombiesAAPlugin;
import io.github.zombiesaa.components.ArmorTier;
import io.github.zombiesaa.components.ComponentType;
import io.github.zombiesaa.components.PerkType;
import io.github.zombiesaa.components.PowerUpType;
import io.github.zombiesaa.components.SkillItemFactory;
import io.github.zombiesaa.components.SkillType;
import io.github.zombiesaa.map.BlockPos;
import io.github.zombiesaa.map.ComponentDefinition;
import io.github.zombiesaa.map.DoorDefinition;
import io.github.zombiesaa.map.MapDefinition;
import io.github.zombiesaa.map.MapLoader;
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
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import net.kyori.adventure.title.Title;
import org.bukkit.Bukkit;
import org.bukkit.Color;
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
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Mob;
import org.bukkit.entity.Player;
import org.bukkit.entity.Projectile;
import org.bukkit.entity.Zombie;
import org.bukkit.event.Event;
import org.bukkit.event.block.Action;
import org.bukkit.event.entity.EntityDamageByEntityEvent;
import org.bukkit.event.entity.EntityDamageEvent;
import org.bukkit.event.entity.EntityDeathEvent;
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
import java.util.logging.Level;
import io.github.zombiesaa.game.GameRuntimeBase;
import io.github.zombiesaa.hud.HudManager;
import io.github.zombiesaa.hud.PlayerHud;
import io.github.zombiesaa.map.MapRuntime;
import io.github.zombiesaa.weapon.WeaponCombat;
import io.github.zombiesaa.zombie.ZombieManager;

/**
 * Coordinator for one Alien Arcadium session at a time.
 *
 * <p>Authority for economy, rounds, doors and windows lives in the pure
 * {@link GameSession}. The feature layers (HUD, map, monsters, weapons, debug)
 * are separate classes in their own packages; this class owns the lifecycle
 * (start/countdown/rounds/stop/cleanup), the public command API and the
 * Bukkit event entry points.</p>
 */
public final class GameManager extends DebugCommands {

    public GameManager(final ZombiesAAPlugin plugin, final WorldManager worldManager) {
        super(plugin, worldManager);
    }


    /**
     * Package-visible override so M4Runtime/QuickMenu (same package) can sync
     * perk effects through the GameManager facade.
     */
    @Override
    public void syncPerkEffects(final Player player, final GamePlayer gp) {
        super.syncPerkEffects(player, gp);
    }

    /** Loads the bundled map config; called on enable and by /zombies reload. */
    public void loadMaps() {
        maps.clear();
        try (InputStream in = plugin.getResource("maps/aa.yml")) {
            if (in == null) {
                plugin.getLogger().warning("maps/aa.yml is missing from the plugin jar; AA gameplay is unavailable");
                return;
            }
            final MapDefinition definition = MapLoader.load(in);
            maps.put(definition.id().toLowerCase(Locale.ROOT), definition);
            ensureComponentAnchors(definition);
            plugin.getLogger().info("Loaded map '" + definition.id() + "': spawn="
                    + definition.spawn() + " (confirmed=" + definition.spawnConfirmed() + ")"
                    + ", doors=" + definition.doors().size()
                    + ", windows=" + definition.windows().size()
                    + ", spawn-points=" + definition.spawnPoints().size()
                    + ", rounds=" + definition.rounds().size());
        } catch (final IOException | RuntimeException ex) {
            plugin.getLogger().log(Level.SEVERE, "Failed to load maps/aa.yml; AA gameplay is unavailable", ex);
        }
    }

    /**
     * Some real machines are only visual pillar/stair blocks and were registered
     * with an all-air trigger block (e.g. the Armor Shop at {@code (6,72,27)}).
     * An exact-trigger component cannot be right-clicked while that block is
     * air, and the runtime selftest's {@code trigger_block} check fails. This
     * restores the machine anchor block whenever the map is (re)loaded. Radius-
     * based components are skipped because an air trigger there is intentional.
     */
    private void ensureComponentAnchors(final MapDefinition definition) {
        final org.bukkit.World world = worldManager.getWorld(definition.id().toLowerCase(Locale.ROOT));
        if (world == null) {
            return;
        }
        for (final ComponentDefinition component : definition.components()) {
            if (!component.confirmed() || component.radius() > 0.0) {
                continue;
            }
            final BlockPos trigger = component.trigger();
            final org.bukkit.block.Block block = world.getBlockAt(trigger.x(), trigger.y(), trigger.z());
            if (block.getType().isAir() || block.isLiquid()) {
                block.setType(Material.QUARTZ_PILLAR, false);
                plugin.getLogger().info("Restored machine anchor block for component '"
                        + component.id() + "' at " + trigger);
            }
        }
    }

    public boolean isGameMap(final String rawKey) {
        return rawKey != null && maps.containsKey(rawKey.trim().toLowerCase(Locale.ROOT));
    }

    public boolean hasActiveSession() {
        return session != null;
    }

    public boolean isParticipant(final UUID uuid) {
        return session != null && uuid != null && session.getPlayer(uuid) != null;
    }

    public Location activeSpawn() {
        return activeSpawn == null ? null : activeSpawn.clone();
    }

    // Package-private accessors used by M4Runtime (same package, no Bukkit
    // public API surface added to the plugin's command-facing class).
    public GameSession currentSession() {
        return session;
    }

    public MapDefinition currentMap() {
        return activeMap;
    }

    public World activeWorld() {
        return activeWorld;
    }

    /**
     * The M4 component runtime, which is also a Bukkit {@link Listener} for its
     * own events (lucky-chest claim clicks, machine menu inventory clicks,
     * power-up pickups, revive armor-stand clicks). {@code ZombiesAAPlugin}
     * registers it via this accessor.
     */
    public M4Runtime m4Runtime() {
        return m4Runtime;
    }

    public void refreshHud() {
        updateHud();
    }

    // ----------------------------------------------------------- start/stop

    /**
     * Starts an AA session for the given players. All validation is done before
     * any player is changed, so failure leaves the server untouched.
     */
    public boolean startGame(final CommandSender sender, final String rawKey, final List<UUID> requested) {
        if (session != null) {
            send(sender, "A game is already running (" + session.getMapId() + ", round "
                    + session.getRound() + "). Use /zombies stop first.", NamedTextColor.RED);
            return false;
        }
        final String key = rawKey == null ? "" : rawKey.trim().toLowerCase(Locale.ROOT);
        final MapDefinition definition = maps.get(key);
        if (definition == null) {
            send(sender, "Unknown game map '" + rawKey + "' (AA gameplay config is not loaded).", NamedTextColor.RED);
            return false;
        }
        if (requested == null || requested.isEmpty()) {
            send(sender, "No players to start the game with.", NamedTextColor.RED);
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
                send(sender, "Player is not online: " + id, NamedTextColor.RED);
                return false;
            }
            players.add(online);
        }
        if (players.isEmpty()) {
            send(sender, "No players to start the game with.", NamedTextColor.RED);
            return false;
        }
        if (players.size() > definition.maxPlayers()) {
            send(sender, "Too many players: " + players.size() + " > max " + definition.maxPlayers() + ".", NamedTextColor.RED);
            return false;
        }
        if (definition.spawnPoints().isEmpty()) {
            send(sender, "Map '" + key + "' has no zombie spawn points configured; refusing to start.", NamedTextColor.RED);
            return false;
        }
        final World world = Bukkit.getWorld(definition.world());
        if (world == null) {
            send(sender, "Map '" + key + "' world is not loaded: " + definition.world(), NamedTextColor.RED);
            return false;
        }
        final SpawnPos spawnPos = definition.spawn();
        final Location spawn = new Location(world, spawnPos.x(), spawnPos.y(), spawnPos.z(),
                spawnPos.yaw(), spawnPos.pitch());

        readTimingConfig();
        try {
            // Load the chunks synchronously so the first spawn/teleport is deterministic.
            world.getChunkAt(spawn);
            for (final SpawnPointDefinition point : definition.spawnPoints()) {
                world.getChunkAt(new Location(world, point.x(), point.y(), point.z()));
            }
            for (final Player player : players) {
                snapshots.put(player.getUniqueId(), PlayerSnapshot.capture(player));
            }
            final List<GamePlayer> corePlayers = new ArrayList<>();
            for (final Player player : players) {
                preparePlayer(player, spawn);
                corePlayers.add(new GamePlayer(player.getUniqueId(), player.getName()));
            }
            activeMap = definition;
            activeWorld = world;
            restoreDoorBlocks();
            activeSpawn = spawn.clone();
            session = new GameSession(key, corePlayers);
            windowRuntimes.clear();
            nextWindowBreak.clear();
            burnUntil.clear();
            internalDamageVictims.clear();
            actionBarUntil.clear();
            roundTransitionPending = false;
            initWindowRuntimes();
            cleanupArenaDecor();
            startHudTask();
            broadcast(players, "Alien Arcadium: " + corePlayers.size() + " player(s) starting at "
                    + definition.displayName() + ".", NamedTextColor.GOLD);
            if (countdownSeconds <= 0) {
                beginRunningRoundOne();
            } else {
                beginCountdown();
            }
            return true;
        } catch (final RuntimeException ex) {
            plugin.getLogger().log(Level.SEVERE, "Failed to start AA session; rolling back", ex);
            abortSetup();
            send(sender, "Failed to start the game (see server log).", NamedTextColor.RED);
            return false;
        }
    }

    /** Admin stop: cleanup immediately. */
    public void stopGame(final CommandSender sender) {
        if (session == null) {
            send(sender, "No active game to stop.", NamedTextColor.YELLOW);
            return;
        }
        final List<Player> online = onlineParticipants();
        broadcast(online, "Game stopped by an admin. Returning everyone to the lobby.", NamedTextColor.YELLOW);
        cleanupSession("admin stop");
        send(sender, "Stopped the active game and cleaned up.", NamedTextColor.GREEN);
    }

    /** Called from onDisable: restore blocks/inventories, cancel tasks, remove zombies. */
    public void shutdown() {
        if (session != null) {
            cleanupSession("plugin disable");
        } else {
            cancelTask(countdownTask);
            countdownTask = null;
            cancelTask(hudTask);
            hudTask = null;
            cancelTask(reloadBarTask);
            reloadBarTask = null;
            cancelBurstTasks();
            cancelTask(roundTask);
            roundTask = null;
            cancelTask(gameOverTask);
            gameOverTask = null;
            cancelTask(windowRepairTask);
            windowRepairTask = null;
            resetWaveState();
        }
    }

    /** Prints a deterministic, RCON-friendly status snapshot. */
    public void sendStatus(final CommandSender sender) {
        for (final String line : statusLines()) {
            send(sender, line, NamedTextColor.GRAY);
        }
    }

    public List<String> statusLines() {
        final List<String> lines = new ArrayList<>();
        if (session == null) {
            lines.add("GAME_STATUS=IDLE");
            return lines;
        }
        lines.add("GAME_STATUS=" + session.getPhase() + " MAP=" + session.getMapId()
                + " ROUND=" + session.getRound() + " ZOMBIES_LEFT=" + session.getRemainingZombies()
                + " VICTORY=" + session.isVictory());
        lines.add("GAME_TIMING countdown=" + countdownSeconds + " round_gap=" + roundGapSeconds
                + " game_over_delay=" + gameOverDelaySeconds
                + " round_transition_pending=" + roundTransitionPending);
        for (final GamePlayer gp : session.getPlayers()) {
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
                    + " perks=" + perkSummary(gp)
                    + " armor=" + (gp.getArmorTier() == null ? "none" : gp.getArmorTier().getId())
                    + " extra_health_tier=" + gp.getExtraHealthTier()
                    + " max_health=" + formatDamage(gp.getMaxHealth())
                    + " skill=" + (gp.getSkill() == null ? "none" : gp.getSkill().getId())
                    + " skill_cooldown_ms=" + gp.getSkillCooldownRemainingMillis(now));
            if (online != null) {
                final StringBuilder loadout = new StringBuilder();
                for (int slot = 0; slot < 9; slot++) {
                    final ItemStack item = online.getInventory().getItem(slot);
                    if (item == null || item.getType().isAir()) {
                        continue;
                    }
                    final WeaponType weapon = weaponItems.weaponOf(item);
                    final SkillType skill = weapon == null ? skillItems.skillOf(item) : null;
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
            final long remaining = session.getPowerUpRemainingMillis(type, System.currentTimeMillis());
            if (remaining > 0L) {
                if (powerUps.length() > 0) {
                    powerUps.append(',');
                }
                powerUps.append(type.getId()).append(':').append(remaining).append("ms");
            }
        }
        lines.add("GAME_COMPONENTS power=" + session.isPowerOn()
                + " active_powerups=" + (powerUps.length() == 0 ? "none" : powerUps)
                + " dragons_wrath_uses=" + session.getDragonsWrathUses()
                + " dragons_wrath_next_cost=" + session.getDragonsWrathCost()
                + " bonus_gold_used=" + session.hasUsedBonusGold()
                + " pending_powerup_drops=" + m4Runtime.pendingPowerUpDrops());
        for (final ComponentDefinition component : activeMap.components()) {
            lines.add("GAME_COMPONENT " + component.id() + " type=" + component.type().getId()
                    + " trigger=" + component.trigger()
                    + (component.type() == io.github.zombiesaa.components.ComponentType.LUCKY_CHEST
                    ? " uses=" + session.getLuckyChestUses(component.id()) + "/" + component.uses()
                    + " cost=" + session.getLuckyChestCost(component.cost(), System.currentTimeMillis())
                    : ""));
        }
        for (final DoorDefinition door : activeMap.doors()) {
            lines.add("GAME_DOOR " + door.id() + " open=" + session.isDoorOpen(door.id())
                    + " cost=" + door.cost() + " trigger=" + door.trigger());
        }
        for (final WindowDefinition window : activeMap.windows()) {
            final WindowRuntime rt = windowRuntimes.get(window.id());
            lines.add("GAME_WINDOW " + window.id() + " broken=" + session.getBrokenBoards(window.id())
                    + " intact_boards=" + (rt == null ? 0 : rt.remainingIntact())
                    + "/" + (rt == null ? 0 : rt.totalBoards()));
        }
        lines.add("GAME_RUNTIME zombies=" + zombies.size() + " block_changes=" + blockChanges.size()
                + " snapped_players=" + snapshots.size() + " burning=" + burnUntil.size());
        return lines;
    }

    /**
     * Player-free runtime self-test (admin command). Only allowed while no
     * session is active so its temporary block/entity checks cannot collide
     * with live gameplay.
     */
    public boolean runRuntimeSelfTest(final CommandSender sender) {
        if (session != null) {
            send(sender, "Stop the active game before running /zombies selftest.", NamedTextColor.RED);
            return false;
        }
        final MapDefinition definition = maps.get("aa");
        if (definition == null) {
            send(sender, "AA map config is not loaded.", NamedTextColor.RED);
            return false;
        }
        final World world = Bukkit.getWorld(definition.world());
        if (world == null) {
            send(sender, "AA world is not loaded: " + definition.world(), NamedTextColor.RED);
            return false;
        }
        final List<String> lines;
        try {
            lines = RuntimeSelfTest.run(definition, world, weaponItems, zombieKey);
        } catch (final RuntimeException ex) {
            plugin.getLogger().log(Level.WARNING, "Runtime self-test aborted unexpectedly", ex);
            send(sender, "RUNTIME_SELFTEST_ABORTED " + ex, NamedTextColor.RED);
            return false;
        }
        boolean allPass = true;
        for (final String line : lines) {
            plugin.getLogger().info(line);
            send(sender, line, line.contains("=FAIL") ? NamedTextColor.RED : NamedTextColor.GRAY);
            if (line.contains("=FAIL") || line.contains("FAIL=") && !line.endsWith("FAIL=0")) {
                allPass = false;
            }
        }
        return allPass;
    }

    // -------------------------------------------------------------- countdown

    private void readTimingConfig() {
        countdownSeconds = clampInt(plugin.getConfig().getInt("game.countdown-seconds", 3), 0, 60);
        roundGapSeconds = clampInt(plugin.getConfig().getInt("game.round-gap-seconds", 3), 0, 60);
        gameOverDelaySeconds = clampInt(plugin.getConfig().getInt("game.game-over-delay-seconds", 3), 0, 60);
        windowBreakIntervalMillis = (long) (Math.max(0.25,
                plugin.getConfig().getDouble("game.window-break-interval-seconds", 1.5)) * 1000.0);
        windowBreakRadius = Math.max(0.5,
                plugin.getConfig().getDouble("game.window-break-radius", WINDOW_BREAK_RADIUS_DEFAULT));
        powerUpDropChance = Math.max(0.0, Math.min(1.0,
                plugin.getConfig().getDouble("game.power-up-drop-chance", 0.10)));
        powerUpDropLifetimeSeconds = clampInt(
                plugin.getConfig().getInt("game.power-up-drop-lifetime-seconds", 30), 5, 300);
    }

    private void beginCountdown() {
        countdownLeft = countdownSeconds;
        showTitleAll("ALIEN ARCARIUM", "Starting in " + countdownLeft + "s", NamedTextColor.GOLD, NamedTextColor.GRAY);
        updateHud();
        countdownTask = Bukkit.getScheduler().runTaskTimer(plugin, () -> {
            if (session == null || cleaningUp) {
                cancelTask(countdownTask);
                countdownTask = null;
                return;
            }
            countdownLeft--;
            if (countdownLeft > 0) {
                showTitleAll("ALIEN ARCARIUM", "Starting in " + countdownLeft + "s",
                        NamedTextColor.GOLD, NamedTextColor.GRAY);
                updateHud();
            } else {
                cancelTask(countdownTask);
                countdownTask = null;
                beginRunningRoundOne();
            }
        }, 20L, 20L);
    }

    private void beginRunningRoundOne() {
        if (session == null || session.getPhase() != GamePhase.COUNTDOWN) {
            return;
        }
        if (!session.markRunning()) {
            return;
        }
        roundTransitionPending = false;
        showTitleAll("ROUND 1", "Alien + Eye Hunter are incoming", NamedTextColor.RED, NamedTextColor.GRAY);
        spawnRound(session.getRound());
    }

    // ------------------------------------------------------------------- HUD

    private void startHudTask() {
        cancelTask(hudTask);
        hudTask = Bukkit.getScheduler().runTaskTimer(plugin, this::tickSession, HUD_PERIOD_TICKS, HUD_PERIOD_TICKS);
        cancelTask(reloadBarTask);
        reloadBarTask = Bukkit.getScheduler().runTaskTimer(plugin, this::tickWeaponItems, 1L, 1L);
        cancelTask(windowRepairTask);
        windowRepairTask = Bukkit.getScheduler().runTaskTimer(plugin, this::tickSneakRepairs, 10L, 10L);
        spawnDoorHolograms();
        spawnComponentDisplays();
    }

    private void tickSession() {
        if (session == null || cleaningUp) {
            return;
        }
        final long now = System.currentTimeMillis();
        if (session.getPhase() == GamePhase.RUNNING) {
            updateComponentLabelVisibility();
            updateArmorDisplays();
            for (final GamePlayer gp : session.getPlayers()) {
                if (gp.isDowned()) {
                    continue;
                }
                final Player player = Bukkit.getPlayer(gp.getUuid());
                if (player == null) {
                    continue;
                }
                syncPerkEffects(player, gp);
                final WeaponType heldNow = weaponItems.weaponOf(player.getInventory().getItemInMainHand());
                for (final WeaponState state : gp.getOwnedWeaponStates()) {
                    final WeaponType type = state.getType();
                    if (type.isMelee() || !state.tick(now)) {
                        continue;
                    }
                    // A reload keeps ticking while the player swaps guns, so
                    // entering another weapon's cooldown never freezes it.
                    player.playSound(player.getLocation(), Sound.ITEM_CROSSBOW_LOADING_END,
                            0.55f, reloadPitch(type));
                    player.playSound(player.getLocation(), Sound.BLOCK_NOTE_BLOCK_PLING, 0.55f, 1.4f);
                    if (heldNow == type) {
                        feedback(player, type.getDisplayName() + " reloaded ("
                                + state.getAmmoInMagazine() + "/" + state.getReserveAmmo() + ").",
                                NamedTextColor.GREEN);
                    }
                }
            }
            maintainZombies(now);
        }
        m4Runtime.tick(now);
        updateHud();
    }

    /** Called at HIGHEST priority for all damage: intercept lethal damage before death. */
    public void handleEntityDamage(final EntityDamageEvent event) {
        if (session == null || cleaningUp) {
            return;
        }
        if (!(event.getEntity() instanceof Player player)) {
            return;
        }
        final GamePlayer gp = session.getPlayer(player.getUniqueId());
        if (gp == null) {
            return;
        }
        if (session.getPhase() != GamePhase.RUNNING || gp.isDowned()) {
            event.setCancelled(true);
            return;
        }
        if (event.getFinalDamage() >= player.getHealth()) {
            event.setCancelled(true);
            downPlayer(player);
        }
    }

    /** Fallback if something bypasses EntityDamageEvent and fires PlayerDeathEvent. */
    public void handlePlayerDeath(final PlayerDeathEvent event) {
        final Player player = event.getEntity();
        if (session == null || cleaningUp || session.getPlayer(player.getUniqueId()) == null) {
            return;
        }
        event.setCancelled(true);
        event.setKeepInventory(true);
        event.setKeepLevel(true);
        event.setDroppedExp(0);
        event.getDrops().clear();
        if (session.getPhase() == GamePhase.RUNNING && !session.getPlayer(player.getUniqueId()).isDowned()) {
            player.setHealth(1.0);
            downPlayer(player);
        } else {
            final AttributeInstance maxHealth = player.getAttribute(Attribute.MAX_HEALTH);
            player.setHealth(Math.min(1.0, maxHealth == null ? 20.0 : maxHealth.getValue()));
        }
    }

    public void handlePlayerRespawn(final PlayerRespawnEvent event) {
        if (session == null || activeSpawn == null || session.getPlayer(event.getPlayer().getUniqueId()) == null) {
            return;
        }
        event.setRespawnLocation(activeSpawn.clone());
        final UUID id = event.getPlayer().getUniqueId();
        Bukkit.getScheduler().runTask(plugin, () -> {
            if (session == null || !snapshots.containsKey(id)) {
                return;
            }
            final Player online = Bukkit.getPlayer(id);
            final GamePlayer gp = session.getPlayer(id);
            if (online == null || gp == null) {
                return;
            }
            if (session.getPhase() == GamePhase.RUNNING) {
                if (!gp.isDowned()) {
                    online.setHealth(1.0);
                    downPlayer(online);
                } else {
                    online.setGameMode(GameMode.SPECTATOR);
                }
            }
        });
    }

    // ------------------------------------------------------------------ quit

    public void handlePlayerQuit(final Player player) {
        if (session == null || cleaningUp) {
            return;
        }
        final UUID id = player.getUniqueId();
        final GamePlayer gp = session.getPlayer(id);
        if (gp == null) {
            return;
        }
        m4Runtime.onPlayerQuit(id);
        final PlayerSnapshot snapshot = snapshots.remove(id);
        if (snapshot != null) {
            try {
                snapshot.restore(player, null);
            } catch (final RuntimeException ex) {
                plugin.getLogger().warning("Could not restore quitting player " + player.getName() + ": " + ex);
            }
        }
        huds.remove(id);
        if (session.getPhase() == GamePhase.COUNTDOWN) {
            broadcast(gp.getName() + " disconnected during countdown; session cancelled.", NamedTextColor.YELLOW);
            cleanupSession("player quit during countdown");
            return;
        }
        if (session.getPhase() == GamePhase.RUNNING) {
            if (!gp.isDowned()) {
                final GameSession.DownResult result = session.markPlayerDowned(id);
                if (result.justDowned()) {
                    broadcast(gp.getName() + " disconnected and is out of the game.", NamedTextColor.YELLOW);
                }
                if (result.allDown()) {
                    handleGameOverAfterState(false);
                }
            }
            return;
        }
        if (session.getPhase() == GamePhase.GAME_OVER && snapshots.isEmpty()) {
            cleanupSession("last player quit");
        }
    }

    private void preparePlayer(final Player player, final Location spawn) {
        player.getInventory().clear();
        for (final PotionEffect effect : new ArrayList<>(player.getActivePotionEffects())) {
            player.removePotionEffect(effect.getType());
        }
        // Never let lobby comfort buffs (invulnerability/flight/Speed) leak
        // into a game session: the lobby manager also strips them on world
        // change, but this makes preparePlayer safe on its own.
        player.setInvulnerable(false);
        player.setGameMode(GameMode.ADVENTURE);
        player.setAllowFlight(false);
        player.setFlying(false);
        player.teleport(spawn.clone());
        final AttributeInstance maxHealth = player.getAttribute(Attribute.MAX_HEALTH);
        if (maxHealth != null) {
            maxHealth.setBaseValue(20.0);
        }
        player.setHealth(20.0);
        player.setFoodLevel(20);
        player.setSaturation(20.0f);
        player.setExp(0.0f);
        player.setLevel(0);
        player.setFireTicks(0);
        player.setFallDistance(0.0f);
        player.getInventory().setItem(0, weaponItems.create(WeaponType.KNIFE));
        player.getInventory().setItem(1, weaponItems.create(WeaponType.PISTOL));
        // Testing loadout for the three-gun original-mechanics slice: AA
        // normally starts with Knife + Pistol and sells Rifle/Shotgun in the
        // Park Entrance shops, which do not exist yet. Handing all three base
        // guns out here is the temporary "simplest" way to exercise them.
        player.getInventory().setItem(2, weaponItems.create(WeaponType.RIFLE));
        player.getInventory().setItem(3, weaponItems.create(WeaponType.SHOTGUN));
        player.getInventory().setHeldItemSlot(1);
    }

    /** Number of live tracked zombies within {@code radius} of {@code center}. */
    public int countZombiesNear(final Location center, final double radius) {
        if (center == null || center.getWorld() == null || radius < 0.0) {
            return 0;
        }
        final double radiusSquared = radius * radius;
        int count = 0;
        for (final TrackedZombie tracked : zombies.values()) {
            final LivingEntity entity = tracked.entity();
            if (entity.isValid() && !entity.isDead() && entity.getHealth() > 0.0
                    && entity.getWorld() == center.getWorld()
                    && entity.getLocation().distanceSquared(center) <= radiusSquared) {
                count++;
            }
        }
        return count;
    }

    /**
     * Kills every live tracked zombie within {@code radius} of {@code center}
     * through the normal damage/death path, crediting {@code killer}. Used by
     * the Team Machine's Dragon's Wrath (15-block radius around the machine).
     */
    public int killZombiesNear(final Location center, final double radius, final Player killer) {
        if (center == null || center.getWorld() == null || killer == null || radius < 0.0) {
            return 0;
        }
        final double radiusSquared = radius * radius;
        final List<LivingEntity> targets = new ArrayList<>();
        for (final TrackedZombie tracked : zombies.values()) {
            final LivingEntity entity = tracked.entity();
            if (entity.isValid() && !entity.isDead() && entity.getHealth() > 0.0
                    && entity.getWorld() == center.getWorld()
                    && entity.getLocation().distanceSquared(center) <= radiusSquared) {
                targets.add(entity);
            }
        }
        int killed = 0;
        for (final LivingEntity target : targets) {
            if (target.isValid() && !target.isDead()) {
                damageZombieFromSession(target, killer,
                        Math.max(1_000.0, target.getHealth() + 100.0));
                killed++;
            }
        }
        return killed;
    }

    /**
     * Restores every runtime-broken window board to its pre-session BlockData
     * after the Carpenter power-up clears the pure session damage map.
     */
    public void restoreAllBrokenWindows() {
        if (activeWorld == null) {
            return;
        }
        for (final WindowRuntime runtime : windowRuntimes.values()) {
            for (int i = 0; i < runtime.positions.size(); i++) {
                if (!runtime.broken[i]) {
                    continue;
                }
                runtime.broken[i] = false;
                final BlockPos pos = runtime.positions.get(i);
                final Block block = activeWorld.getBlockAt(pos.x(), pos.y(), pos.z());
                setSessionBlock(block, runtime.originalData.get(i).clone());
            }
        }
    }
}
