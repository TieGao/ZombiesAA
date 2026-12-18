package io.github.zombiesaa.game;

import io.github.zombiesaa.WorldManager;
import io.github.zombiesaa.ZombiesAAPlugin;
import io.github.zombiesaa.map.BlockPos;
import io.github.zombiesaa.map.DoorDefinition;
import io.github.zombiesaa.map.MapDefinition;
import io.github.zombiesaa.map.MapLoader;
import io.github.zombiesaa.map.RoundDefinition;
import io.github.zombiesaa.map.SpawnPointDefinition;
import io.github.zombiesaa.map.SpawnPos;
import io.github.zombiesaa.map.WindowDefinition;
import io.github.zombiesaa.weapon.WeaponItemFactory;
import io.github.zombiesaa.weapon.WeaponState;
import io.github.zombiesaa.weapon.WeaponType;
import io.github.zombiesaa.zombie.ZombieKind;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import net.kyori.adventure.title.Title;
import org.bukkit.Bukkit;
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
import org.bukkit.event.block.Action;
import org.bukkit.event.entity.EntityDamageByEntityEvent;
import org.bukkit.event.entity.EntityDamageEvent;
import org.bukkit.event.entity.EntityDeathEvent;
import org.bukkit.event.entity.PlayerDeathEvent;
import org.bukkit.event.player.PlayerItemHeldEvent;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.event.player.PlayerRespawnEvent;
import org.bukkit.inventory.EntityEquipment;
import org.bukkit.inventory.EquipmentSlot;
import org.bukkit.inventory.ItemStack;
import org.bukkit.persistence.PersistentDataType;
import org.bukkit.potion.PotionEffect;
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

/**
 * M2 Bukkit runtime for one Alien Arcadium session at a time.
 *
 * <p>Authority for economy, rounds, doors and windows lives in the pure
 * {@link GameSession}. This class only applies Bukkit side effects (teleports,
 * items, entities, blocks, HUD, tasks) and keeps the snapshots needed to undo
 * every world/player change when the session ends.</p>
 */
public final class GameManager {
    private static final long HUD_PERIOD_TICKS = 10L;
    /** Hitscan limit (not an officially published per-weapon range). */
    private static final double WEAPON_RANGE = 32.0;
    private static final double WEAPON_HITBOX = 0.35;
    /** Shotgun AOE blast reach (remake approximation; not an official published range). */
    private static final double SHOTGUN_RANGE = 24.0;
    /**
     * Inside this distance the frontal cone test is relaxed: at point-blank
     * range a zombie's torso is well below the eye ray, so its angular offset
     * can exceed the 18-degree cone even though it is directly in front of the
     * shotgun. Close targets still need line of sight and to be in front.
     */
    private static final double SHOTGUN_POINT_BLANK_RADIUS = 3.0;
    private static final double SHOTGUN_POINT_BLANK_MIN_DOT = 0.25;
    /** A blast target may be at most this far behind a visible block and still be in the open. */
    private static final double SHOTGUN_LINE_OF_SIGHT_MARGIN = 0.75;
    private static final double WINDOW_BREAK_RADIUS_DEFAULT = 2.5;

    private record TrackedZombie(LivingEntity entity, ZombieKind kind) {
    }

    private record BlockChange(BlockPos pos, BlockData original) {
    }

    /** What one pellet's ray resolved to; used for damage, particles and tracers. */
    private record PelletTrace(RayTraceResult entityHit, RayTraceResult blockHit,
                               double blockDistance, Location endpoint) {
    }

    /** One zombie caught inside the Shotgun's frontal AOE cone. */
    private record ShotgunTarget(LivingEntity entity, String name, double distance,
                                 double angleDegrees, Location center) {
    }

    /** Per-target totals for one trigger pull (the Shotgun's 10 pellets share one summary). */
    private static final class HitAccumulator {
        private final String name;
        private double damage;
        private long gold;
        private int pelletsHit;
        private boolean killed;

        private HitAccumulator(final String name) {
            this.name = name;
        }
    }

    private static final class WindowRuntime {
        private final WindowDefinition definition;
        private final List<BlockPos> positions = new ArrayList<>();
        private final List<BlockData> originalData = new ArrayList<>();
        private final boolean[] broken;

        private WindowRuntime(final WindowDefinition definition) {
            this.definition = definition;
            this.broken = new boolean[definition.blocks().size()];
        }

        int totalBoards() {
            return positions.size();
        }

        int remainingIntact() {
            int intact = 0;
            for (int i = 0; i < positions.size(); i++) {
                if (!broken[i]) {
                    intact++;
                }
            }
            return intact;
        }

        int nearestIntact(final Location location) {
            int best = -1;
            double bestDistance = Double.MAX_VALUE;
            for (int i = 0; i < positions.size(); i++) {
                if (broken[i]) {
                    continue;
                }
                final BlockPos pos = positions.get(i);
                final double dx = location.getX() - pos.centerX();
                final double dy = location.getY() - pos.y();
                final double dz = location.getZ() - pos.centerZ();
                final double distance = dx * dx + dy * dy + dz * dz;
                if (distance < bestDistance) {
                    bestDistance = distance;
                    best = i;
                }
            }
            return best;
        }

        int lastBroken() {
            for (int i = positions.size() - 1; i >= 0; i--) {
                if (broken[i]) {
                    return i;
                }
            }
            return -1;
        }
    }

    private final ZombiesAAPlugin plugin;
    private final WorldManager worldManager;
    private final WeaponItemFactory weaponItems;
    private final NamespacedKey zombieKey;
    private final Map<String, MapDefinition> maps = new LinkedHashMap<>();

    private GameSession session;
    private MapDefinition activeMap;
    private World activeWorld;
    private Location activeSpawn;

    private final Map<UUID, PlayerSnapshot> snapshots = new LinkedHashMap<>();
    private final Map<UUID, PlayerHud> huds = new HashMap<>();
    private final Map<UUID, TrackedZombie> zombies = new LinkedHashMap<>();
    private final List<BlockChange> blockChanges = new ArrayList<>();
    private final Set<BlockPos> recordedChanges = new HashSet<>();
    private final Map<String, WindowRuntime> windowRuntimes = new LinkedHashMap<>();
    private final Map<UUID, Long> nextWindowBreak = new HashMap<>();
    /** Per-player deadline until which transient actionbar feedback must not be overwritten by the HUD tick. */
    private final Map<UUID, Long> actionBarUntil = new HashMap<>();
    /** Victims whose next EntityDamageByEntityEvent is our own hitscan/debug damage. */
    private final Set<UUID> internalDamageVictims = new HashSet<>();

    private BukkitTask countdownTask;
    private BukkitTask hudTask;
    private BukkitTask roundTask;
    private BukkitTask gameOverTask;
    private boolean roundTransitionPending;
    private int countdownLeft;
    private boolean cleaningUp;

    private int countdownSeconds = 3;
    private int roundGapSeconds = 3;
    private int gameOverDelaySeconds = 3;
    private long windowBreakIntervalMillis = 1500L;
    private double windowBreakRadius = WINDOW_BREAK_RADIUS_DEFAULT;

    public GameManager(final ZombiesAAPlugin plugin, final WorldManager worldManager) {
        this.plugin = plugin;
        this.worldManager = worldManager;
        this.weaponItems = new WeaponItemFactory(plugin);
        this.zombieKey = new NamespacedKey(plugin, "zombie_session");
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
            activeSpawn = spawn.clone();
            session = new GameSession(key, corePlayers);
            windowRuntimes.clear();
            nextWindowBreak.clear();
            internalDamageVictims.clear();
            actionBarUntil.clear();
            roundTransitionPending = false;
            initWindowRuntimes();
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
            cancelTask(roundTask);
            roundTask = null;
            cancelTask(gameOverTask);
            gameOverTask = null;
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
                + " snapped_players=" + snapshots.size());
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
    }

    private static int clampInt(final int value, final int min, final int max) {
        return Math.max(min, Math.min(max, value));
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

    // ----------------------------------------------------------------- rounds

    private void spawnRound(final int roundNumber) {
        if (session == null || session.getPhase() != GamePhase.RUNNING || activeMap == null) {
            return;
        }
        final RoundDefinition round = activeMap.round(roundNumber).orElse(null);
        if (round == null) {
            if (session.markGameOver(true)) {
                handleGameOverAfterState(true);
            }
            return;
        }
        if (!session.beginRound(round.number(), round.totalZombies())) {
            return;
        }
        final List<ZombieKind> queue = new ArrayList<>();
        for (final ZombieKind kind : ZombieKind.values()) {
            final int count = round.zombies().getOrDefault(kind, 0);
            for (int i = 0; i < count; i++) {
                queue.add(kind);
            }
        }
        int index = 0;
        for (final ZombieKind kind : queue) {
            spawnZombie(kind, index++);
        }
        broadcast("Round " + round.number() + " started: " + round.totalZombies() + " zombies.", NamedTextColor.GOLD);
        updateHud();
        if (session != null && session.getPhase() == GamePhase.RUNNING && session.isRoundClear()) {
            onRoundCleared();
        }
    }

    private void spawnZombie(final ZombieKind kind, final int index) {
        if (session == null || activeWorld == null) {
            return;
        }
        final List<SpawnPointDefinition> points = activeMap.spawnPoints();
        if (points.isEmpty()) {
            session.discardRemainingZombie();
            return;
        }
        final SpawnPointDefinition point = points.get(index % points.size());
        final Location location = new Location(activeWorld, point.x(), point.y(), point.z());
        final EntityType entityType = kind == ZombieKind.ALIEN ? EntityType.ZOMBIE : EntityType.SKELETON;
        LivingEntity spawned = null;
        try {
            final Entity created = activeWorld.spawnEntity(location, entityType);
            if (!(created instanceof LivingEntity living)) {
                if (created != null) {
                    created.remove();
                }
                session.discardRemainingZombie();
                return;
            }
            spawned = living;
            if (living instanceof Zombie zombie) {
                // World/capture state can produce a baby Zombie variant; M2
                // Alien must always be an adult (fast babies break pacing/aim).
                zombie.setAdult();
                zombie.setShouldBurnInDay(false);
            } else if (living instanceof AbstractSkeleton skeleton) {
                skeleton.setShouldBurnInDay(false);
            }
            final AttributeInstance maxHealth = living.getAttribute(Attribute.MAX_HEALTH);
            if (maxHealth != null) {
                maxHealth.setBaseValue(kind.maxHealth());
            }
            living.setHealth(kind.maxHealth());
            living.setRemoveWhenFarAway(false);
            living.setCanPickupItems(false);
            living.setPersistent(true);
            living.setFireTicks(0);
            final EntityEquipment equipment = living.getEquipment();
            if (equipment != null) {
                equipment.setHelmet(new ItemStack(Material.LEATHER_HELMET));
                equipment.setHelmetDropChance(0.0f);
            }
            living.customName(Component.text(kind.displayName(), NamedTextColor.RED));
            living.setCustomNameVisible(true);
            if (living instanceof Mob mob) {
                mob.setAware(true);
                final Player target = nearestAlivePlayer(location);
                if (target != null) {
                    mob.setTarget(target);
                }
            }
            living.getPersistentDataContainer().set(zombieKey, PersistentDataType.STRING, session.getId().toString());
            zombies.put(living.getUniqueId(), new TrackedZombie(living, kind));
        } catch (final RuntimeException ex) {
            plugin.getLogger().log(Level.WARNING, "Failed to spawn M2 zombie " + kind + " at " + location, ex);
            if (spawned != null && spawned.isValid() && !zombies.containsKey(spawned.getUniqueId())) {
                // The entity exists but never made it into the tracked map.
                // Remove it immediately so it cannot become an orphan zombie.
                spawned.remove();
            }
            session.discardRemainingZombie();
        }
    }

    private void onRoundCleared() {
        if (session == null || session.getPhase() != GamePhase.RUNNING || roundTransitionPending
                || !session.isRoundClear()) {
            return;
        }
        roundTransitionPending = true;
        final int current = session.getRound();
        if (current >= activeMap.maxRound()) {
            if (session.markGameOver(true)) {
                handleGameOverAfterState(true);
            }
            return;
        }
        final int gap = roundGapSeconds;
        showTitleAll("ROUND " + current + " CLEAR", "Next wave in " + gap + "s", NamedTextColor.GREEN, NamedTextColor.GRAY);
        broadcast("Round " + current + " cleared. Next round in " + gap + "s.", NamedTextColor.GREEN);
        if (gap <= 0) {
            roundTask = Bukkit.getScheduler().runTask(plugin, this::startNextRound);
        } else {
            roundTask = Bukkit.getScheduler().runTaskLater(plugin, this::startNextRound, gap * 20L);
        }
        updateHud();
    }

    private void startNextRound() {
        roundTask = null;
        if (session == null || session.getPhase() != GamePhase.RUNNING) {
            return;
        }
        roundTransitionPending = false;
        final int next = session.getRound() + 1;
        final RoundDefinition round = activeMap.round(next).orElse(null);
        if (round == null) {
            if (session.markGameOver(true)) {
                handleGameOverAfterState(true);
            }
            return;
        }
        spawnRound(next);
    }

    // -------------------------------------------------------------- game over

    private void handleGameOverAfterState(final boolean victory) {
        if (session == null || session.getPhase() != GamePhase.GAME_OVER || gameOverTask != null) {
            return;
        }
        cancelTask(countdownTask);
        countdownTask = null;
        cancelTask(roundTask);
        roundTask = null;
        roundTransitionPending = false;
        clearZombies();
        if (victory) {
            showTitleAll("VICTORY", "All M2 rounds cleared", NamedTextColor.GOLD, NamedTextColor.YELLOW);
            broadcast("VICTORY: all M2 rounds cleared! Returning to the lobby.", NamedTextColor.GOLD);
        } else {
            showTitleAll("GAME OVER", "All players are down", NamedTextColor.RED, NamedTextColor.GRAY);
            broadcast("GAME OVER: all players are down. Returning to the lobby.", NamedTextColor.RED);
        }
        updateHud();
        final int delay = Math.max(0, gameOverDelaySeconds);
        if (delay <= 0) {
            cleanupSession("game over");
        } else {
            gameOverTask = Bukkit.getScheduler().runTaskLater(plugin, () -> {
                gameOverTask = null;
                cleanupSession("game over");
            }, delay * 20L);
        }
    }

    // ------------------------------------------------------------------- HUD

    private void startHudTask() {
        cancelTask(hudTask);
        hudTask = Bukkit.getScheduler().runTaskTimer(plugin, this::tickSession, HUD_PERIOD_TICKS, HUD_PERIOD_TICKS);
    }

    private void tickSession() {
        if (session == null || cleaningUp) {
            return;
        }
        final long now = System.currentTimeMillis();
        if (session.getPhase() == GamePhase.RUNNING) {
            for (final GamePlayer gp : session.getPlayers()) {
                if (gp.isDowned()) {
                    continue;
                }
                final Player player = Bukkit.getPlayer(gp.getUuid());
                if (player == null) {
                    continue;
                }
                final WeaponType heldNow = weaponItems.weaponOf(player.getInventory().getItemInMainHand());
                for (final WeaponType type : WeaponType.values()) {
                    if (type.isMelee()) {
                        continue;
                    }
                    final WeaponState state = gp.getWeapon(type);
                    if (state == null || !state.tick(now)) {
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
        updateHud();
    }

    private void updateHud() {
        if (session == null) {
            return;
        }
        final List<GamePlayer> players = session.getPlayers();
        for (final GamePlayer gp : players) {
            final Player player = Bukkit.getPlayer(gp.getUuid());
            if (player == null) {
                continue;
            }
            PlayerHud hud = huds.get(gp.getUuid());
            if (hud == null) {
                hud = new PlayerHud(player);
                huds.put(gp.getUuid(), hud);
            }
            // A player who quit and reconnected during this session has no
            // snapshot any more (it was restored on quit). Keep them visually
            // and mechanically downed instead of walking around in their old
            // lobby mode; the cleanup fallback below removes their HUD later.
            if (gp.isDowned() && player.getGameMode() != GameMode.SPECTATOR) {
                player.setGameMode(GameMode.SPECTATOR);
            }
            final List<String> lines = new ArrayList<>();
            lines.add("\u00a76Alien Arcadium");
            switch (session.getPhase()) {
                case COUNTDOWN -> lines.add("\u00a7fStatus: \u00a7eStarting in " + Math.max(0, countdownLeft) + "s");
                case RUNNING -> {
                    if (roundTransitionPending) {
                        lines.add("\u00a7fStatus: \u00a7aRound " + session.getRound() + " cleared");
                    } else {
                        lines.add("\u00a7fRound: \u00a7e" + session.getRound());
                        lines.add("\u00a7fZombies left: \u00a7c" + session.getRemainingZombies());
                    }
                }
                case GAME_OVER -> lines.add("\u00a7fStatus: "
                        + (session.isVictory() ? "\u00a7aVICTORY" : "\u00a7cGAME OVER"));
            }
            lines.add("\u00a7fGold: \u00a7e" + gp.getGold());
            lines.add("\u00a7fKills: \u00a7e" + gp.getKills());
            lines.add("\u00a7fHealth: \u00a7c" + Math.ceil(player.getHealth()) + " \u00a78/\u00a7c 20");
            if (gp.isDowned()) {
                lines.add("\u00a7cDOWN");
                lines.add("\u00a77Waiting for game over...");
            } else {
                final WeaponType held = weaponItems.weaponOf(player.getInventory().getItemInMainHand());
                final String weaponName = held == null ? "Fists" : held.getDisplayName();
                final WeaponState heldState = held == null ? null : gp.getWeapon(held);
                final String ammo;
                if (held != null && !held.isInfiniteAmmo() && heldState != null) {
                    ammo = heldState.getAmmoInMagazine() + " \u00a77/ \u00a7f" + heldState.getReserveAmmo();
                } else {
                    ammo = "\u00a7f\u221e";
                }
                lines.add("\u00a7fWeapon: \u00a7b" + weaponName);
                lines.add("\u00a7fAmmo: \u00a7b" + ammo);
                if (heldState != null && heldState.isReloading(System.currentTimeMillis())) {
                    lines.add("\u00a7eReloading...");
                }
            }
            hud.update(lines);
            if (!gp.isDowned() && session.getPhase() != GamePhase.GAME_OVER) {
                final long now = System.currentTimeMillis();
                if (now >= actionBarUntil.getOrDefault(gp.getUuid(), 0L)) {
                    actionBar(player, actionBarText(gp, player), NamedTextColor.YELLOW);
                }
            }
        }
    }

    private String actionBarText(final GamePlayer gp, final Player player) {
        final WeaponType held = weaponItems.weaponOf(player.getInventory().getItemInMainHand());
        final long now = System.currentTimeMillis();
        final WeaponState heldState = held == null ? null : gp.getWeapon(held);
        if (heldState != null && heldState.isReloading(now)) {
            final long remaining = heldState.getReloadRemainingMillis(now);
            final long secondsUp = Math.max(1L, (remaining + 999L) / 1000L);
            return "Reloading... " + secondsUp + "s  |  " + gp.getGold() + " G";
        }
        final String weapon;
        if (held == null) {
            weapon = "Fists";
        } else if (held.isInfiniteAmmo() || heldState == null) {
            weapon = held.getDisplayName();
        } else {
            weapon = held.getDisplayName() + " " + heldState.getAmmoInMagazine() + "/"
                    + heldState.getReserveAmmo();
        }
        return session.getRound() + "  |  " + gp.getGold() + " G  |  " + weapon
                + "  |  " + session.getRemainingZombies() + " left";
    }

    // --------------------------------------------------------------- zombies

    private void maintainZombies(final long now) {
        if (zombies.isEmpty()) {
            return;
        }
        boolean removed = false;
        final Iterator<Map.Entry<UUID, TrackedZombie>> iterator = zombies.entrySet().iterator();
        while (iterator.hasNext()) {
            final Map.Entry<UUID, TrackedZombie> entry = iterator.next();
            final UUID id = entry.getKey();
            final LivingEntity entity = entry.getValue().entity();
            if (!entity.isValid() || entity.isDead()) {
                iterator.remove();
                nextWindowBreak.remove(id);
                if (session.getPhase() == GamePhase.RUNNING && session.discardRemainingZombie()) {
                    removed = true;
                }
                continue;
            }
            if (entity.getFireTicks() > 0) {
                entity.setFireTicks(0);
            }
            if (now < nextWindowBreak.getOrDefault(id, 0L)) {
                continue;
            }
            WindowRuntime nearest = null;
            double bestDistance = windowBreakRadius * windowBreakRadius;
            for (final WindowRuntime runtime : windowRuntimes.values()) {
                if (runtime.remainingIntact() == 0) {
                    continue;
                }
                final int index = runtime.nearestIntact(entity.getLocation());
                if (index < 0) {
                    continue;
                }
                final BlockPos pos = runtime.positions.get(index);
                final double dx = entity.getLocation().getX() - pos.centerX();
                final double dy = entity.getLocation().getY() - pos.y();
                final double dz = entity.getLocation().getZ() - pos.centerZ();
                final double distance = dx * dx + dy * dy + dz * dz;
                if (distance <= bestDistance) {
                    bestDistance = distance;
                    nearest = runtime;
                }
            }
            if (nearest != null) {
                final int index = nearest.nearestIntact(entity.getLocation());
                if (index >= 0 && breakWindowBoardAt(nearest, index)) {
                    nextWindowBreak.put(id, now + windowBreakIntervalMillis);
                    removed = true;
                }
            }
        }
        if (removed && session != null && session.getPhase() == GamePhase.RUNNING && session.isRoundClear()) {
            onRoundCleared();
        }
    }

    private boolean breakWindowBoardAt(final WindowRuntime runtime, final int index) {
        if (runtime == null || session == null || session.getPhase() != GamePhase.RUNNING) {
            return false;
        }
        if (index < 0 || index >= runtime.positions.size() || runtime.broken[index]) {
            return false;
        }
        if (!session.breakWindowBoard(runtime.definition.id(), runtime.totalBoards())) {
            return false;
        }
        runtime.broken[index] = true;
        final BlockPos pos = runtime.positions.get(index);
        final Block block = activeWorld.getBlockAt(pos.x(), pos.y(), pos.z());
        setSessionBlock(block, Material.AIR.createBlockData());
        playWorldSound(block.getLocation(), Sound.BLOCK_WOOD_BREAK, 1.0f, 0.8f);
        return true;
    }

    // ----------------------------------------------------- test/admin helpers

    /**
     * Admin-only M2 verification helper: adds gold directly. This exists so a
     * short test session can exercise the 1500 G door without grinding 150
     * kills before the M5 round table is available.
     */
    public void debugGold(final CommandSender sender, final String playerName, final long amount) {
        if (session == null || session.getPhase() != GamePhase.RUNNING) {
            send(sender, "No RUNNING game to add gold to.", NamedTextColor.RED);
            return;
        }
        if (amount <= 0L || amount > 1_000_000L) {
            send(sender, "Amount must be between 1 and 1000000.", NamedTextColor.RED);
            return;
        }
        final Player target = Bukkit.getPlayerExact(playerName);
        final GamePlayer gp = target == null ? null : session.getPlayer(target.getUniqueId());
        if (target == null || gp == null) {
            send(sender, "Not a player in the active game: " + playerName, NamedTextColor.RED);
            return;
        }
        gp.addGold(amount);
        feedback(target, "+" + amount + " G (admin test grant)", NamedTextColor.GOLD);
        send(sender, "Added " + amount + " G to " + target.getName() + " (now " + gp.getGold() + " G).",
                NamedTextColor.GREEN);
        updateHud();
    }

    /**
     * Admin-only verification helper: kills all currently spawned zombies
     * with {@code killer} as the credited player. Death events go through the
     * normal handler, so kill counters, round clear and cleanup are the real
     * runtime paths (not a direct state mutation). It does not mint gold:
     * AA hit gold is paid by real weapon hits, and this helper deals its
     * damage directly without going through a gun or knife.
     */
    public void debugKillZombies(final CommandSender sender, final String playerName) {
        if (session == null || session.getPhase() != GamePhase.RUNNING) {
            send(sender, "No RUNNING game to kill zombies in.", NamedTextColor.RED);
            return;
        }
        final Player killer = Bukkit.getPlayerExact(playerName);
        if (killer == null || session.getPlayer(killer.getUniqueId()) == null) {
            send(sender, "Not a player in the active game: " + playerName, NamedTextColor.RED);
            return;
        }
        final List<TrackedZombie> snapshot = new ArrayList<>(zombies.values());
        if (snapshot.isEmpty()) {
            send(sender, "No live zombies to kill.", NamedTextColor.YELLOW);
            return;
        }
        int killed = 0;
        for (final TrackedZombie tracked : snapshot) {
            final LivingEntity entity = tracked.entity();
            if (entity.isValid() && !entity.isDead()) {
                damageZombieFromSession(entity, killer, Math.max(1000.0, entity.getHealth() + 100.0));
                killed++;
            }
        }
        send(sender, "Admin test kill triggered for " + killed + " zombie(s), credited to "
                + killer.getName() + ".", NamedTextColor.GREEN);
    }

    /** Admin-only M2 verification helper: downs a participant through the normal down path. */
    public void debugDown(final CommandSender sender, final String playerName) {
        if (session == null || session.getPhase() != GamePhase.RUNNING) {
            send(sender, "No RUNNING game to down a player in.", NamedTextColor.RED);
            return;
        }
        final Player target = Bukkit.getPlayerExact(playerName);
        final GamePlayer gp = target == null ? null : session.getPlayer(target.getUniqueId());
        if (target == null || gp == null) {
            send(sender, "Not a player in the active game: " + playerName, NamedTextColor.RED);
            return;
        }
        if (gp.isDowned()) {
            send(sender, target.getName() + " is already down.", NamedTextColor.YELLOW);
            return;
        }
        downPlayer(target);
        send(sender, "Downed " + target.getName() + " via the runtime down path.", NamedTextColor.GREEN);
    }

    /** Admin-only M2 verification helper: break one intact board of a window. */
    public void debugBreakWindow(final CommandSender sender, final String windowId) {
        if (session == null || session.getPhase() != GamePhase.RUNNING) {
            send(sender, "No RUNNING game to damage a window in.", NamedTextColor.RED);
            return;
        }
        WindowRuntime chosen = null;
        if (windowId == null || windowId.isBlank()) {
            for (final WindowRuntime runtime : windowRuntimes.values()) {
                if (runtime.remainingIntact() > 0) {
                    chosen = runtime;
                    break;
                }
            }
        } else {
            chosen = windowRuntimes.get(windowId);
        }
        if (chosen == null) {
            send(sender, "Unknown window: " + windowId, NamedTextColor.RED);
            return;
        }
        int index = -1;
        for (int i = 0; i < chosen.positions.size(); i++) {
            if (!chosen.broken[i]) {
                index = i;
                break;
            }
        }
        if (index < 0 || !breakWindowBoardAt(chosen, index)) {
            send(sender, "Window " + chosen.definition.id() + " has no intact boards left.", NamedTextColor.YELLOW);
            return;
        }
        send(sender, "Broke one board on window " + chosen.definition.id()
                + " (broken=" + session.getBrokenBoards(chosen.definition.id()) + ").", NamedTextColor.GREEN);
        updateHud();
    }

    private void clearZombies() {
        final List<TrackedZombie> snapshot = new ArrayList<>(zombies.values());
        zombies.clear();
        nextWindowBreak.clear();
        internalDamageVictims.clear();
        for (final TrackedZombie tracked : snapshot) {
            if (tracked.entity().isValid()) {
                tracked.entity().remove();
            }
        }
        // Safety net for a zombie that was spawned but failed before it was
        // registered in `zombies` (or survived a chunk boundary): sweep loaded
        // entities carrying this session's PDC tag.
        if (activeWorld != null && session != null) {
            final String sessionId = session.getId().toString();
            for (final Entity entity : activeWorld.getEntities()) {
                if (entity instanceof LivingEntity living
                        && sessionId.equals(living.getPersistentDataContainer()
                        .get(zombieKey, PersistentDataType.STRING))) {
                    living.remove();
                }
            }
        }
    }

    private Player nearestAlivePlayer(final Location from) {
        Player best = null;
        double bestDistance = Double.MAX_VALUE;
        for (final GamePlayer gp : session.getPlayers()) {
            if (gp.isDowned()) {
                continue;
            }
            final Player player = Bukkit.getPlayer(gp.getUuid());
            if (player == null || !player.isOnline() || player.getGameMode() == GameMode.SPECTATOR) {
                continue;
            }
            if (player.getWorld() != from.getWorld()) {
                continue;
            }
            final double distance = player.getLocation().distanceSquared(from);
            if (distance < bestDistance) {
                bestDistance = distance;
                best = player;
            }
        }
        return best;
    }

    private void playWorldSound(final Location location, final Sound sound, final float volume, final float pitch) {
        for (final Player player : onlineParticipants()) {
            player.playSound(location, sound, volume, pitch);
        }
    }

    // --------------------------------------------------------------- windows

    private void initWindowRuntimes() {
        windowRuntimes.clear();
        for (final WindowDefinition definition : activeMap.windows()) {
            final WindowRuntime runtime = new WindowRuntime(definition);
            for (final BlockPos pos : definition.blocks()) {
                final Block block = activeWorld.getBlockAt(pos.x(), pos.y(), pos.z());
                BlockData original = block.getBlockData().clone();
                if (block.getType().isAir()) {
                    if (definition.boardBlock().isBlank()) {
                        plugin.getLogger().warning("Window '" + definition.id()
                                + "' board at " + pos + " is already air and has no board-block; skipping");
                        continue;
                    }
                    try {
                        original = Bukkit.createBlockData(definition.boardBlock());
                        plugin.getLogger().info("Window '" + definition.id() + "' board at " + pos
                                + " is air at start; will use configured " + definition.boardBlock()
                                + " when repaired");
                    } catch (final IllegalArgumentException ex) {
                        plugin.getLogger().warning("Window '" + definition.id()
                                + "' has invalid board-block '" + definition.boardBlock() + "'; skipping " + pos);
                        continue;
                    }
                }
                runtime.positions.add(pos);
                runtime.originalData.add(original.clone());
            }
            if (runtime.positions.isEmpty()) {
                plugin.getLogger().warning("Window '" + definition.id()
                        + "' has no non-air board blocks in the live world; repair disabled for this window");
            } else {
                windowRuntimes.put(definition.id(), runtime);
            }
        }
    }

    private void handleWindowClick(final Player player, final GamePlayer gp, final WindowDefinition window) {
        final WindowRuntime runtime = windowRuntimes.get(window.id());
        if (runtime == null || runtime.totalBoards() == 0) {
            feedback(player, "This window has no repairable boards.", NamedTextColor.RED);
            return;
        }
        final GameSession.WindowRepairResult result = session.repairWindowBoard(
                window.id(), runtime.totalBoards(), gp.getUuid());
        switch (result.outcome()) {
            case REPAIRED -> {
                final int index = runtime.lastBroken();
                if (index >= 0) {
                    runtime.broken[index] = false;
                    final BlockPos pos = runtime.positions.get(index);
                    final Block block = activeWorld.getBlockAt(pos.x(), pos.y(), pos.z());
                    setSessionBlock(block, runtime.originalData.get(index).clone());
                    playWorldSound(block.getLocation(), Sound.BLOCK_WOOD_PLACE, 0.9f, 1.1f);
                }
                feedback(player, "+" + result.reward() + " G  Window repaired"
                        + (result.brokenBoards() == 0 ? " (fully repaired)" : " (" + result.brokenBoards() + " broken left)"),
                        NamedTextColor.GREEN);
                updateHud();
            }
            case NO_DAMAGE -> feedback(player, "This window is intact.", NamedTextColor.YELLOW);
            case NOT_RUNNING -> feedback(player, "The game is not running.", NamedTextColor.RED);
            default -> feedback(player, "You cannot repair that window.", NamedTextColor.RED);
        }
    }

    // ----------------------------------------------------------------- doors

    private void handleDoorClick(final Player player, final GamePlayer gp, final DoorDefinition door) {
        final GameSession.DoorResult result = session.tryOpenDoor(door.id(), door.cost(), gp.getUuid());
        switch (result.outcome()) {
            case OPENED -> {
                for (final BlockPos pos : door.blocks()) {
                    final Block block = activeWorld.getBlockAt(pos.x(), pos.y(), pos.z());
                    setSessionBlock(block, Material.AIR.createBlockData());
                }
                final String message = door.name() + " opened for " + result.cost() + " G ("
                        + player.getName() + " paid; " + result.remainingGold() + " G left).";
                broadcast(message, NamedTextColor.GREEN);
                for (final Player online : onlineParticipants()) {
                    online.playSound(online.getLocation(), Sound.BLOCK_IRON_DOOR_OPEN, 1.0f, 0.8f);
                }
                updateHud();
            }
            case ALREADY_OPEN -> feedback(player, door.name() + " is already open.", NamedTextColor.YELLOW);
            case INSUFFICIENT_GOLD -> {
                feedback(player, "Need " + door.cost() + " G to open " + door.name()
                        + " (you have " + result.remainingGold() + " G).", NamedTextColor.RED);
                player.playSound(player.getLocation(), Sound.ENTITY_VILLAGER_NO, 0.8f, 1.0f);
            }
            case NOT_RUNNING -> feedback(player, "The game is not running.", NamedTextColor.RED);
            default -> feedback(player, "You cannot open that door.", NamedTextColor.RED);
        }
    }

    // ------------------------------------------------------------- interaction

    /** Called at HIGHEST priority for every PlayerInteractEvent. */
    /**
     * Refreshes the HUD on the next tick after a hotbar change so switching
     * between the three guns shows the newly held gun's own ammo immediately
     * instead of waiting for the 0.5 s periodic update. Per-gun state (ammo,
     * cooldown, reload) is untouched by switching.
     */
    public void handleItemHeld(final PlayerItemHeldEvent event) {
        if (session == null || cleaningUp || session.getPlayer(event.getPlayer().getUniqueId()) == null) {
            return;
        }
        Bukkit.getScheduler().runTask(plugin, this::updateHud);
    }

    public void handleInteract(final PlayerInteractEvent event) {
        if (session == null || cleaningUp) {
            return;
        }
        final Player player = event.getPlayer();
        final GamePlayer gp = session.getPlayer(player.getUniqueId());
        if (gp == null || event.getHand() == EquipmentSlot.OFF_HAND) {
            return;
        }
        final Action action = event.getAction();
        final boolean rightClick = action == Action.RIGHT_CLICK_AIR || action == Action.RIGHT_CLICK_BLOCK;
        final boolean leftClick = action == Action.LEFT_CLICK_AIR || action == Action.LEFT_CLICK_BLOCK;
        if (!rightClick && !leftClick) {
            return;
        }
        plugin.getLogger().info("[gun] interact " + player.getName() + " action=" + action
                + " hand=" + event.getHand() + " held=" + weaponItems.weaponOf(event.getItem()));
        if (session.getPhase() != GamePhase.RUNNING) {
            if (rightClick) {
                event.setCancelled(true);
            }
            return;
        }
        if (gp.isDowned()) {
            event.setCancelled(true);
            return;
        }
        final Block clicked = event.getClickedBlock();
        if (rightClick) {
            if (clicked != null) {
                final BlockPos pos = new BlockPos(clicked.getX(), clicked.getY(), clicked.getZ());
                final Optional<DoorDefinition> door = activeMap.doorAt(pos);
                if (door.isPresent()) {
                    event.setCancelled(true);
                    handleDoorClick(player, gp, door.get());
                    return;
                }
                final Optional<WindowDefinition> window = activeMap.windowForInteraction(pos);
                if (window.isPresent()) {
                    event.setCancelled(true);
                    handleWindowClick(player, gp, window.get());
                    return;
                }
            }
            final WeaponType held = weaponItems.weaponOf(event.getItem());
            if (held != null && held.isFirearm()) {
                event.setCancelled(true);
                handleFire(player, gp, held);
                return;
            }
            if (held == WeaponType.KNIFE) {
                event.setCancelled(true);
            }
            return;
        }
        // Left click: any firearm reloads; knife melee is handled in EntityDamageByEntityEvent.
        final WeaponType held = weaponItems.weaponOf(event.getItem());
        if (held != null && held.isFirearm()) {
            event.setCancelled(true);
            handleReload(player, gp, held);
        } else if (held == WeaponType.KNIFE && action == Action.LEFT_CLICK_BLOCK) {
            event.setCancelled(true);
        }
    }

    /**
     * Right-click trigger handler: one press = one shot attempt. The gun's
     * own shoot cooldown (Pistol 0.5 s, Rifle 0.2 s, Shotgun 1.4 s) decides
     * whether the press fires; excessive clicks are ignored, never turned
     * into a reload. Reload is only an explicit left click or the automatic
     * reload after the magazine actually reaches 0 rounds.
     *
     * <p><b>HANDOFF NOTE (2026-12-18 20:35):</b> held-right-click auto-fire
     * was attempted with {@code Player#startUsingItem} + the item-use flag as
     * a release detector, but it was removed: the client dropped the active
     * item after 1-2 ticks, it did not hold, and using-item state could slow
     * the player. The game is therefore click-to-fire in this snapshot; the
     * hold-to-fire requirement is still open (see HANDOFF.md §0/§3).</p>
     */
    private void handleFire(final Player player, final GamePlayer gp, final WeaponType type) {
        if (session == null || session.getPhase() != GamePhase.RUNNING || gp.isDowned()) {
            return;
        }
        final WeaponState state = gp.getWeapon(type);
        if (state == null || !type.isFirearm()) {
            return;
        }
        final long now = System.currentTimeMillis();
        final WeaponState.FireResult result = state.tryFire(now);
        if (result == WeaponState.FireResult.FIRED) {
            fireShot(player, gp, type);
            maybeAutoReload(player, gp, type, System.currentTimeMillis());
        } else if (result == WeaponState.FireResult.EMPTY) {
            if (!maybeAutoReload(player, gp, type, now)) {
                feedback(player, type.getDisplayName() + " is out of ammo.", NamedTextColor.RED);
            }
        } else if (result == WeaponState.FireResult.RELOADING) {
            feedback(player, "Reloading...", NamedTextColor.YELLOW);
        }
        // COOLDOWN: silently ignore the extra click. It is the gun's shoot
        // cooldown, not a reload; the next click after the interval fires.
    }

    /**
     * Starts an automatic reload only when the magazine is ACTUALLY empty and
     * there is reserve ammo. This is the single gate for auto-reload: firing
     * another round while the magazine still has rounds never calls it.
     *
     * @return true if the gun is reloading now or was already reloading; false
     *         if it is empty with no reserve (cannot auto-reload)
     */
    private boolean maybeAutoReload(final Player player, final GamePlayer gp, final WeaponType type, final long now) {
        final WeaponState state = gp.getWeapon(type);
        if (state == null) {
            return false;
        }
        if (state.isReloading(now)) {
            return true;
        }
        if (state.getAmmoInMagazine() > 0) {
            return true;
        }
        if (state.getReserveAmmo() <= 0) {
            return false;
        }
        if (!state.beginReload(now)) {
            return false;
        }
        plugin.getLogger().info("[gun] auto-reload started for " + player.getName() + " " + type.getId()
                + " (magazine reached 0/" + type.getMagazineSize() + ", reserve=" + state.getReserveAmmo() + ")");
        feedback(player, "Reloading...", NamedTextColor.YELLOW);
        player.playSound(player.getLocation(), Sound.ITEM_CROSSBOW_LOADING_START, 0.65f, reloadPitch(type));
        updateHud();
        return true;
    }

    /**
     * Fires one trigger pull. Pistol/Rifle use one exact hitscan ray; Shotgun
     * uses a frontal AOE blast (see {@link #fireShotgunBlast}). Aim direction
     * is captured before recoil. Every landed pellet pays hit gold; kills are
     * recorded by {@link #handleEntityDeath} with no separate kill bonus.
     */
    private void fireShot(final Player player, final GamePlayer gp, final WeaponType type) {
        final Location eye = player.getEyeLocation();
        final Vector aim = eye.getDirection().normalize();
        final Location muzzle = eye.clone().add(aim.clone().multiply(0.75));
        playGunSound(player, eye, type);
        if (type == WeaponType.SHOTGUN) {
            fireShotgunBlast(player, gp, type, eye, aim, muzzle);
        } else {
            fireSingleShot(player, gp, type, eye, aim, muzzle);
        }
        spawnMuzzleEffect(muzzle, aim, type);
        updateHud();
    }

    /** One hitscan projectile (Pistol/Rifle): exact crosshair aim, no spread. */
    private void fireSingleShot(final Player player, final GamePlayer gp, final WeaponType type,
                                final Location eye, final Vector aim, final Location muzzle) {
        final PelletTrace trace = tracePellet(eye, aim);
        final Entity hitEntity = trace.entityHit() == null ? null : trace.entityHit().getHitEntity();
        final Map<UUID, HitAccumulator> hits = new LinkedHashMap<>();
        long shotGold = 0L;
        int killCount = 0;
        if (hitEntity instanceof LivingEntity target && target.isValid()
                && !target.isDead() && target.getHealth() > 0.0) {
            final UUID targetId = target.getUniqueId();
            final TrackedZombie tracked = zombies.get(targetId);
            final String targetName = tracked == null ? target.getName() : tracked.kind().displayName();
            final long gold = session.awardWeaponHitGold(player.getUniqueId(), type.getHitGold());
            damageZombieFromSession(target, player, type.getDamage());
            final boolean killed = !target.isValid() || target.isDead() || target.getHealth() <= 0.0;
            final HitAccumulator acc = new HitAccumulator(targetName);
            acc.damage = type.getDamage();
            acc.gold = gold;
            acc.pelletsHit = 1;
            acc.killed = killed;
            hits.put(targetId, acc);
            shotGold = gold;
            if (killed) {
                killCount = 1;
            }
            spawnImpactParticles(trace.endpoint(), true);
        } else if (trace.blockHit() != null && trace.blockHit().getHitPosition() != null
                && trace.blockDistance() > 0.3) {
            spawnImpactParticles(trace.endpoint(), false);
            player.playSound(trace.endpoint(), Sound.BLOCK_STONE_HIT, 0.4f, 1.8f);
        }
        drawTracer(muzzle, trace.endpoint(), 0.65);
        if (!hits.isEmpty()) {
            if (killCount < hits.size()) {
                playHitSound(player, type);
            }
            feedback(player, hitSummary(hits, killCount, shotGold),
                    killCount > 0 ? NamedTextColor.GOLD : NamedTextColor.YELLOW);
        }
    }

    /**
     * Shotgun AOE blast. Instead of rolling ten tiny random rays (which often
     * all miss or hit only the aimed zombie), the blast enumerates every live
     * zombie in a frontal cone of {@code getSpreadDegrees()} half-angle and
     * 24-block reach with line of sight. All 10 pellets are then distributed
     * over those targets: every target gets at least one pellet, extras go to
     * the targets nearest the crosshair. A close single target therefore
     * takes 10 x 4.5 = 45; a crowd shares the same 10 pellets (e.g. 3 targets
     * => 4/3/3 pellets = 18/13.5/13.5 damage). Gold stays 8 per landed pellet,
     * so a shot that catches anyone pays 80 G total; misses pay nothing.
     */
    private void fireShotgunBlast(final Player player, final GamePlayer gp, final WeaponType type,
                                  final Location eye, final Vector aim, final Location muzzle) {
        final List<ShotgunTarget> targets = findShotgunTargets(eye, aim, type.getSpreadDegrees());
        final int pellets = type.getPellets();
        final int usedTargets = Math.min(targets.size(), pellets);
        if (usedTargets <= 0) {
            // No zombie inside the cone: draw the spread as misses for feedback.
            final double cone = Math.toRadians(type.getSpreadDegrees());
            boolean blockSoundPlayed = false;
            for (int pellet = 0; pellet < pellets; pellet++) {
                final Vector direction = randomConeDirection(aim, cone);
                final RayTraceResult blockHit = activeWorld.rayTraceBlocks(eye, direction, SHOTGUN_RANGE,
                        FluidCollisionMode.NEVER, true);
                Location endpoint = eye.clone().add(direction.clone().multiply(SHOTGUN_RANGE));
                if (blockHit != null && blockHit.getHitPosition() != null) {
                    endpoint = blockHit.getHitPosition().toLocation(activeWorld);
                    if (!blockSoundPlayed) {
                        player.playSound(endpoint, Sound.BLOCK_STONE_HIT, 0.4f, 1.8f);
                        blockSoundPlayed = true;
                    }
                }
                drawTracer(muzzle, endpoint, 1.0);
            }
            return;
        }

        final int basePellets = pellets / usedTargets;
        final int extraPellets = pellets % usedTargets;
        final Map<UUID, HitAccumulator> hits = new LinkedHashMap<>();
        long totalGold = 0L;
        int killCount = 0;
        for (int i = 0; i < usedTargets; i++) {
            final ShotgunTarget target = targets.get(i);
            final LivingEntity zombie = target.entity();
            if (!zombie.isValid() || zombie.isDead() || zombie.getHealth() <= 0.0) {
                continue;
            }
            final int pelletCount = basePellets + (i < extraPellets ? 1 : 0);
            if (pelletCount <= 0) {
                continue;
            }
            long gold = 0L;
            for (int pellet = 0; pellet < pelletCount; pellet++) {
                gold += session.awardWeaponHitGold(player.getUniqueId(), type.getHitGold());
            }
            final double damage = type.getDamage() * pelletCount;
            damageZombieFromSession(zombie, player, damage);
            final boolean killed = !zombie.isValid() || zombie.isDead() || zombie.getHealth() <= 0.0;
            final HitAccumulator acc = hits.computeIfAbsent(zombie.getUniqueId(),
                    ignored -> new HitAccumulator(target.name()));
            acc.damage += damage;
            acc.gold += gold;
            acc.pelletsHit += pelletCount;
            acc.killed |= killed;
            totalGold += gold;
            if (killed) {
                killCount++;
            }
            // One AOE impact cloud at each target; each assigned pellet gets a
            // short jittered tracer so the blast still reads as a 10-pellet spread.
            final Location impact = target.center();
            spawnImpactParticles(impact, true);
            activeWorld.spawnParticle(Particle.SMOKE, impact, 6, 0.22, 0.28, 0.22, 0.02);
            for (int pellet = 0; pellet < pelletCount; pellet++) {
                drawTracer(muzzle, jitterLocation(impact, 0.18), 1.0);
            }
        }
        if (!hits.isEmpty()) {
            if (killCount < hits.size()) {
                playHitSound(player, type);
            }
            feedback(player, hitSummary(hits, killCount, totalGold),
                    killCount > 0 ? NamedTextColor.GOLD : NamedTextColor.YELLOW);
        }
    }

    /** Every live tracked zombie inside the frontal cone and with line of sight, nearest the aim first. */
    private List<ShotgunTarget> findShotgunTargets(final Location eye, final Vector aim, final double halfAngleDegrees) {
        final double coneCos = Math.cos(Math.toRadians(halfAngleDegrees));
        final List<ShotgunTarget> result = new ArrayList<>();
        for (final TrackedZombie tracked : zombies.values()) {
            final LivingEntity entity = tracked.entity();
            if (!entity.isValid() || entity.isDead() || entity.getHealth() <= 0.0) {
                continue;
            }
            final Location center = entity.getLocation().clone().add(0.0, entity.getHeight() * 0.55, 0.0);
            final Vector to = center.toVector().subtract(eye.toVector());
            final double distance = to.length();
            if (distance < 0.1 || distance > SHOTGUN_RANGE) {
                continue;
            }
            final Vector toUnit = to.clone().normalize();
            final double dot = aim.dot(toUnit);
            final boolean inCone = dot >= coneCos;
            final boolean pointBlank = distance <= SHOTGUN_POINT_BLANK_RADIUS
                    && dot >= SHOTGUN_POINT_BLANK_MIN_DOT;
            if (!inCone && !pointBlank) {
                continue;
            }
            final RayTraceResult blockHit = activeWorld.rayTraceBlocks(eye, toUnit, distance,
                    FluidCollisionMode.NEVER, true);
            if (blockHit != null && blockHit.getHitPosition() != null) {
                final double blockDistance = blockHit.getHitPosition().distance(eye.toVector());
                if (blockDistance < distance - SHOTGUN_LINE_OF_SIGHT_MARGIN) {
                    continue;
                }
            }
            final double angle = Math.toDegrees(Math.acos(Math.max(-1.0, Math.min(1.0, dot))));
            result.add(new ShotgunTarget(entity, tracked.kind().displayName(), distance, angle, center));
        }
        result.sort((a, b) -> {
            final int byAngle = Double.compare(a.angleDegrees(), b.angleDegrees());
            return byAngle != 0 ? byAngle : Double.compare(a.distance(), b.distance());
        });
        return result;
    }

    private static Location jitterLocation(final Location center, final double radius) {
        return center.clone().add(
                (Math.random() - 0.5) * 2.0 * radius,
                (Math.random() - 0.5) * 2.0 * radius,
                (Math.random() - 0.5) * 2.0 * radius);
    }

    private static Vector randomConeDirection(final Vector aim, final double coneAngleRadians) {
        final double angle = coneAngleRadians * Math.sqrt(Math.random());
        final double roll = Math.random() * Math.PI * 2.0;
        final Vector reference = Math.abs(aim.getY()) > 0.99
                ? new Vector(1.0, 0.0, 0.0) : new Vector(0.0, 1.0, 0.0);
        final Vector right = aim.clone().crossProduct(reference).normalize();
        final Vector up = right.clone().crossProduct(aim).normalize();
        return aim.clone().multiply(Math.cos(angle))
                .add(right.multiply(Math.cos(roll) * Math.sin(angle)))
                .add(up.multiply(Math.sin(roll) * Math.sin(angle)))
                .normalize();
    }

    /**
     * Resolves one projectile's block and entity ray. For entities behind a
     * wall the block hit shortens the entity ray, so only the nearest valid
     * target in front of the first solid block can be hit. Block-only hits
     * are reported only when the block is farther than 0.3 blocks (same
     * tolerance as the M2 Pistol implementation).
     */
    private PelletTrace tracePellet(final Location eye, final Vector direction) {
        double range = WEAPON_RANGE;
        final RayTraceResult blockHit = activeWorld.rayTraceBlocks(eye, direction, range,
                FluidCollisionMode.NEVER, true);
        double blockDistance = -1.0;
        if (blockHit != null && blockHit.getHitPosition() != null) {
            blockDistance = blockHit.getHitPosition().distance(eye.toVector());
            if (blockDistance > 0.3) {
                range = Math.min(range, blockDistance);
            }
        }
        final RayTraceResult entityHit = activeWorld.rayTraceEntities(eye, direction, range,
                WEAPON_HITBOX, entity -> entity.isValid() && zombies.containsKey(entity.getUniqueId()));
        Location endpoint = eye.clone().add(direction.clone().multiply(range));
        if (entityHit != null && entityHit.getHitPosition() != null) {
            endpoint = entityHit.getHitPosition().toLocation(activeWorld);
        } else if (blockHit != null && blockHit.getHitPosition() != null && blockDistance > 0.3) {
            endpoint = blockHit.getHitPosition().toLocation(activeWorld);
        }
        return new PelletTrace(entityHit, blockHit, blockDistance, endpoint);
    }

    private static String hitSummary(final Map<UUID, HitAccumulator> hits, final int killCount,
                                     final long totalGold) {
        if (hits.size() == 1) {
            final HitAccumulator acc = hits.values().iterator().next();
            final String pellets = acc.pelletsHit > 1 ? "  (" + acc.pelletsHit + " pellets)" : "";
            return (acc.killed ? "KILL " : "HIT ") + acc.name + "  -" + formatDamage(acc.damage)
                    + " HP  +" + acc.gold + " G" + pellets;
        }
        double totalDamage = 0.0;
        for (final HitAccumulator acc : hits.values()) {
            totalDamage += acc.damage;
        }
        final String killed = killCount > 0 ? "  (" + killCount + " killed)" : "";
        return "HIT " + hits.size() + " targets  -" + formatDamage(totalDamage)
                + " HP  +" + totalGold + " G" + killed;
    }

    private static String formatDamage(final double damage) {
        if (Math.abs(damage - Math.rint(damage)) < 0.0001) {
            return Long.toString(Math.round(damage));
        }
        return String.format(Locale.ROOT, "%.1f", damage);
    }

    /**
     * Firing sounds per gun. Rifle = large firework blast and Shotgun = TNT
     * explosion are the A-level original recordings collected in
     * 10_武器音效与特效; Pistol keeps the layered remake sound. Pitch and
     * volume values are remakes, not official data.
     */
    private void playGunSound(final Player player, final Location eye, final WeaponType type) {
        switch (type) {
            case PISTOL -> {
                final float shotPitch = 1.45f + (float) (Math.random() * 0.15);
                player.playSound(eye, Sound.ITEM_CROSSBOW_SHOOT, 0.9f, shotPitch);
                player.playSound(eye, Sound.ENTITY_FIREWORK_ROCKET_BLAST, 0.35f, 1.9f);
            }
            case RIFLE -> {
                final float shotPitch = 1.65f + (float) (Math.random() * 0.10);
                player.playSound(eye, Sound.ENTITY_FIREWORK_ROCKET_BLAST, 0.55f, shotPitch);
                player.playSound(eye, Sound.ITEM_CROSSBOW_SHOOT, 0.35f, 1.9f);
            }
            case SHOTGUN -> {
                final float shotPitch = 1.15f + (float) (Math.random() * 0.10);
                player.playSound(eye, Sound.ENTITY_GENERIC_EXPLODE, 0.85f, shotPitch);
                player.playSound(eye, Sound.ITEM_CROSSBOW_SHOOT, 0.30f, 1.25f);
            }
            default -> {
                // Knife has its own melee sound.
            }
        }
    }

    private void playHitSound(final Player player, final WeaponType type) {
        switch (type) {
            case PISTOL -> player.playSound(player.getLocation(), Sound.ITEM_CROSSBOW_HIT, 0.75f, 1.55f);
            case RIFLE -> player.playSound(player.getLocation(), Sound.ITEM_CROSSBOW_HIT, 0.45f, 1.85f);
            case SHOTGUN -> player.playSound(player.getLocation(), Sound.ITEM_CROSSBOW_HIT, 0.80f, 1.10f);
            default -> {
                // Knife hits are acknowledged in handleEntityDamageByEntity.
            }
        }
    }

    private void spawnMuzzleEffect(final Location muzzle, final Vector direction, final WeaponType type) {
        if (activeWorld == null) {
            return;
        }
        final Location flash = muzzle.clone().add(direction.clone().multiply(0.25));
        switch (type) {
            case PISTOL -> {
                activeWorld.spawnParticle(Particle.FLAME, flash, 2, 0.02, 0.02, 0.02, 0.005);
                activeWorld.spawnParticle(Particle.SMOKE, flash, 4, 0.06, 0.06, 0.06, 0.02);
            }
            case RIFLE -> {
                activeWorld.spawnParticle(Particle.FLAME, flash, 1, 0.02, 0.02, 0.02, 0.005);
                activeWorld.spawnParticle(Particle.SMOKE, flash, 2, 0.05, 0.05, 0.05, 0.02);
            }
            case SHOTGUN -> {
                activeWorld.spawnParticle(Particle.FLAME, flash, 5, 0.09, 0.09, 0.09, 0.01);
                activeWorld.spawnParticle(Particle.SMOKE, flash, 16, 0.16, 0.16, 0.16, 0.02);
            }
            default -> {
                // No muzzle for melee.
            }
        }
    }

    private static float reloadPitch(final WeaponType type) {
        return switch (type) {
            case PISTOL -> 1.55f;
            case RIFLE -> 1.80f;
            case SHOTGUN -> 1.15f;
            default -> 1.30f;
        };
    }

    /** Impact spark/dust burst; entity hits also show damage-indicator particles. */
    private void spawnImpactParticles(final Location hit, final boolean entity) {
        if (hit == null || hit.getWorld() == null) {
            return;
        }
        final World world = hit.getWorld();
        world.spawnParticle(Particle.CRIT, hit, entity ? 10 : 6, 0.15, 0.15, 0.15, 0.12);
        if (entity) {
            world.spawnParticle(Particle.DAMAGE_INDICATOR, hit.clone().add(0.0, 0.35, 0.0),
                    4, 0.2, 0.2, 0.2, 0.05);
        } else {
            world.spawnParticle(Particle.SMOKE, hit, 3, 0.08, 0.08, 0.08, 0.01);
        }
    }

    /** Draws a thin glowing tracer line from muzzle to the hit/miss endpoint. */
    private void drawTracer(final Location from, final Location to, final double spacing) {
        if (from == null || to == null || from.getWorld() == null || to.getWorld() != from.getWorld()) {
            return;
        }
        final World world = from.getWorld();
        final Vector delta = to.toVector().subtract(from.toVector());
        final double length = delta.length();
        if (length < 0.05) {
            return;
        }
        final Vector step = delta.clone().normalize().multiply(spacing);
        final int count = (int) Math.floor(length / spacing);
        final Location point = from.clone();
        for (int i = 0; i <= count; i++) {
            point.add(step);
            world.spawnParticle(Particle.END_ROD, point, 1, 0.0, 0.0, 0.0, 0.0);
        }
    }

    private void handleReload(final Player player, final GamePlayer gp, final WeaponType type) {
        if (session == null || session.getPhase() != GamePhase.RUNNING || gp.isDowned()) {
            return;
        }
        final WeaponState state = gp.getWeapon(type);
        if (state == null || !type.isFirearm()) {
            return;
        }
        final long now = System.currentTimeMillis();
        plugin.getLogger().info("[gun] manual reload requested for " + player.getName() + " " + type.getId()
                + " (mag=" + state.getAmmoInMagazine() + "/" + type.getMagazineSize()
                + ", reserve=" + state.getReserveAmmo() + ", reloading=" + state.isReloading(now) + ")");
        if (state.isReloading(now)) {
            feedback(player, "Already reloading...", NamedTextColor.YELLOW);
            return;
        }
        if (state.getAmmoInMagazine() >= type.getMagazineSize()) {
            feedback(player, type.getDisplayName() + " magazine is full.", NamedTextColor.YELLOW);
            return;
        }
        if (state.getReserveAmmo() <= 0) {
            feedback(player, "No reserve ammo.", NamedTextColor.RED);
            return;
        }
        if (state.beginReload(now)) {
            feedback(player, "Reloading...", NamedTextColor.YELLOW);
            player.playSound(player.getLocation(), Sound.ITEM_CROSSBOW_LOADING_START,
                    0.65f, reloadPitch(type));
            updateHud();
        }
    }

    /** Called at HIGHEST priority for entity melee hits. */
    public void handleEntityDamageByEntity(final EntityDamageByEntityEvent event) {
        if (session == null || cleaningUp) {
            return;
        }
        final Entity victim = event.getEntity();
        final Entity damager = event.getDamager();
        // Session zombies must never hurt each other. This happened in the
        // 12:38 live run: a Skeleton's stray arrow provoked an Alien, and the
        // Alien killed the R1 Eye Hunter ("Eye Hunter was slain by Alien").
        // Cancel zombie-vs-zombie melee and zombie-owned projectile hits.
        if (zombies.containsKey(victim.getUniqueId()) && isZombieOrOwnedProjectile(damager)) {
            event.setCancelled(true);
            return;
        }
        if (!(damager instanceof Player player)) {
            return;
        }
        final GamePlayer gp = session.getPlayer(player.getUniqueId());
        if (gp == null) {
            return;
        }
        final boolean victimIsZombie = zombies.containsKey(event.getEntity().getUniqueId());
        final WeaponType held = weaponItems.weaponOf(player.getInventory().getItemInMainHand());
        if (!victimIsZombie) {
            return;
        }
        // Our hitscan pistol shot and the admin killzombies helper both call
        // LivingEntity#damage, which fires this same event. Let exactly that
        // internally requested hit through; only real left-click melee
        // attacks are subject to the Knife-only gate below.
        if (internalDamageVictims.remove(event.getEntity().getUniqueId())) {
            return;
        }
        if (gp.isDowned() || session.getPhase() != GamePhase.RUNNING) {
            event.setCancelled(true);
            return;
        }
        if (held != WeaponType.KNIFE) {
            event.setCancelled(true);
            // Left-click on a zombie with a gun is a reload attempt (no melee),
            // so "left click at any time" also works when a zombie is under
            // the crosshair instead of only on air/blocks.
            if (held != null && held.isFirearm()) {
                handleReload(player, gp, held);
            }
            return;
        }
        final WeaponState.FireResult result = gp.getKnife().tryFire(System.currentTimeMillis());
        if (result != WeaponState.FireResult.FIRED) {
            event.setCancelled(true);
            return;
        }
        event.setDamage(WeaponType.KNIFE.getDamage());
        final TrackedZombie tracked = zombies.get(event.getEntity().getUniqueId());
        final String targetName = tracked == null ? event.getEntity().getName() : tracked.kind().displayName();
        final boolean lethal = ((LivingEntity) event.getEntity()).getHealth() <= event.getDamage();
        final long hitGold = session.awardWeaponHitGold(player.getUniqueId(), WeaponType.KNIFE.getHitGold());
        feedback(player, (lethal ? "KILL " : "HIT ") + targetName + "  -"
                + formatDamage(WeaponType.KNIFE.getDamage()) + " HP  +" + hitGold + " G", NamedTextColor.YELLOW);
        player.playSound(player.getLocation(), Sound.ENTITY_PLAYER_ATTACK_STRONG, 0.8f, 1.2f);
    }

    /** True for a tracked zombie itself or a projectile shot by one. */
    private boolean isZombieOrOwnedProjectile(final Entity damager) {
        if (damager == null) {
            return false;
        }
        if (zombies.containsKey(damager.getUniqueId())) {
            return true;
        }
        if (damager instanceof Projectile projectile) {
            final ProjectileSource shooter = projectile.getShooter();
            return shooter instanceof Entity shooterEntity
                    && zombies.containsKey(shooterEntity.getUniqueId());
        }
        return false;
    }

    /**
     * Applies damage that must bypass the Knife-only melee gate in
     * {@link #handleEntityDamageByEntity}. Runs synchronously on the server
     * thread; the marker is removed in a finally block.
     */
    private void damageZombieFromSession(final LivingEntity target, final Player attacker, final double amount) {
        final UUID victimId = target.getUniqueId();
        internalDamageVictims.add(victimId);
        try {
            target.damage(amount, attacker);
        } finally {
            internalDamageVictims.remove(victimId);
        }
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

    private void downPlayer(final Player player) {
        if (session == null || cleaningUp) {
            return;
        }
        final GamePlayer gp = session.getPlayer(player.getUniqueId());
        if (gp == null || gp.isDowned()) {
            return;
        }
        final GameSession.DownResult result = session.markPlayerDowned(player.getUniqueId());
        if (!result.justDowned()) {
            return;
        }
        player.setHealth(1.0);
        player.setFireTicks(0);
        player.setGameMode(GameMode.SPECTATOR);
        player.showTitle(Title.title(
                Component.text("DOWN", NamedTextColor.RED),
                Component.text("Waiting for your team...", NamedTextColor.GRAY),
                Title.Times.times(Duration.ofMillis(200), Duration.ofSeconds(1), Duration.ofMillis(300))));
        broadcast(gp.getName() + " is down!", NamedTextColor.RED);
        if (result.allDown()) {
            handleGameOverAfterState(false);
        } else {
            updateHud();
        }
    }

    // ----------------------------------------------------------- zombie death

    /** Called at MONITOR priority for living entity deaths. */
    public void handleEntityDeath(final EntityDeathEvent event) {
        if (session == null || cleaningUp) {
            return;
        }
        final UUID entityId = event.getEntity().getUniqueId();
        final TrackedZombie tracked = zombies.remove(entityId);
        if (tracked == null) {
            return;
        }
        nextWindowBreak.remove(entityId);
        event.getDrops().clear();
        event.setDroppedExp(0);
        if (session.getPhase() != GamePhase.RUNNING) {
            return;
        }
        final Player killer = event.getEntity().getKiller();
        if (killer != null && session.getPlayer(killer.getUniqueId()) != null) {
            // Original AA pays gold for damage dealt (one hit-gold award per
            // projectile/pellet in fireShot, or per knife hit). The kill itself
            // only records the kill and decrements the remaining counter here;
            // it must not pay the old M2 +10 G kill bonus on top.
            session.recordZombieKill(killer.getUniqueId(), 0L);
            killer.playSound(killer.getLocation(), Sound.ENTITY_PLAYER_ATTACK_CRIT, 0.55f, 1.7f);
        } else {
            session.discardRemainingZombie();
        }
        if (session.getPhase() == GamePhase.RUNNING && session.isRoundClear()) {
            onRoundCleared();
        } else {
            updateHud();
        }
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

    // --------------------------------------------------------------- cleanup

    private void abortSetup() {
        cleaningUp = true;
        try {
            cancelTask(hudTask);
            hudTask = null;
            cancelTask(countdownTask);
            countdownTask = null;
            clearZombies();
            restoreBlocks();
            final Set<UUID> restored = new HashSet<>();
            for (final UUID id : new ArrayList<>(snapshots.keySet())) {
                final PlayerSnapshot snapshot = snapshots.remove(id);
                final Player online = Bukkit.getPlayer(id);
                if (snapshot != null && online != null) {
                    try {
                        snapshot.restore(online, null);
                    } catch (final RuntimeException ex) {
                        plugin.getLogger().log(Level.WARNING, "Rollback restore failed for " + online.getName(), ex);
                    }
                    restored.add(id);
                }
                huds.remove(id);
            }
            for (final Map.Entry<UUID, PlayerHud> entry : huds.entrySet()) {
                final Player online = Bukkit.getPlayer(entry.getKey());
                if (online != null && !restored.contains(entry.getKey())) {
                    online.setScoreboard(Bukkit.getScoreboardManager().getMainScoreboard());
                    online.sendActionBar(Component.empty());
                    online.resetTitle();
                }
            }
        } finally {
            huds.clear();
            windowRuntimes.clear();
            nextWindowBreak.clear();
            internalDamageVictims.clear();
            actionBarUntil.clear();
            recordedChanges.clear();
            blockChanges.clear();
            session = null;
            activeMap = null;
            activeWorld = null;
            activeSpawn = null;
            roundTransitionPending = false;
            countdownLeft = 0;
            cleaningUp = false;
        }
    }

    private void cleanupSession(final String reason) {
        if (session == null || cleaningUp) {
            return;
        }
        cleaningUp = true;
        final List<Player> online = onlineParticipants();
        try {
            cancelTask(countdownTask);
            countdownTask = null;
            cancelTask(hudTask);
            hudTask = null;
            cancelTask(roundTask);
            roundTask = null;
            cancelTask(gameOverTask);
            gameOverTask = null;
            clearZombies();
            restoreBlocks();

            Location lobby = worldManager.getSpawn("lobby");
            if (lobby == null && !Bukkit.getWorlds().isEmpty()) {
                lobby = Bukkit.getWorlds().get(0).getSpawnLocation();
            }
            final Set<UUID> restored = new HashSet<>();
            for (final UUID id : new ArrayList<>(snapshots.keySet())) {
                final PlayerSnapshot snapshot = snapshots.remove(id);
                final Player player = Bukkit.getPlayer(id);
                if (player == null) {
                    continue;
                }
                try {
                    snapshot.restore(player, lobby);
                } catch (final RuntimeException ex) {
                    plugin.getLogger().log(Level.WARNING, "Restore failed for " + player.getName(), ex);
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
            for (final Map.Entry<UUID, PlayerHud> entry : huds.entrySet()) {
                final Player player = Bukkit.getPlayer(entry.getKey());
                if (player != null && !restored.contains(entry.getKey())) {
                    player.setScoreboard(Bukkit.getScoreboardManager().getMainScoreboard());
                    player.sendActionBar(Component.empty());
                    player.resetTitle();
                }
            }
            huds.clear();
            for (final Player player : online) {
                if (player.isOnline()) {
                    player.sendMessage(Component.text("Returned to the lobby. ("
                            + (reason == null ? "session ended" : reason) + ")", NamedTextColor.GRAY));
                }
            }
            plugin.getLogger().info("M2 session cleaned up (" + reason + ")");
        } finally {
            windowRuntimes.clear();
            nextWindowBreak.clear();
            internalDamageVictims.clear();
            actionBarUntil.clear();
            recordedChanges.clear();
            blockChanges.clear();
            session = null;
            activeMap = null;
            activeWorld = null;
            activeSpawn = null;
            roundTransitionPending = false;
            countdownLeft = 0;
            cleaningUp = false;
        }
    }

    private void restoreBlocks() {
        final World world = activeWorld;
        if (world == null) {
            return;
        }
        for (int i = blockChanges.size() - 1; i >= 0; i--) {
            final BlockChange change = blockChanges.get(i);
            try {
                world.getBlockAt(change.pos().x(), change.pos().y(), change.pos().z())
                        .setBlockData(change.original().clone(), false);
            } catch (final RuntimeException ex) {
                plugin.getLogger().log(Level.WARNING, "Could not restore block at " + change.pos(), ex);
            }
        }
    }

    private void setSessionBlock(final Block block, final BlockData data) {
        final BlockPos pos = new BlockPos(block.getX(), block.getY(), block.getZ());
        if (recordedChanges.add(pos)) {
            blockChanges.add(new BlockChange(pos, block.getBlockData().clone()));
        }
        block.setBlockData(data, false);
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
        final double max = maxHealth == null ? 20.0 : maxHealth.getValue();
        player.setHealth(max);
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

    // ---------------------------------------------------------------- helpers

    private List<Player> onlineParticipants() {
        final List<Player> result = new ArrayList<>();
        if (session == null) {
            return result;
        }
        for (final GamePlayer gp : session.getPlayers()) {
            final Player player = Bukkit.getPlayer(gp.getUuid());
            if (player != null && player.isOnline()) {
                result.add(player);
            }
        }
        return result;
    }

    private void send(final CommandSender sender, final String message, final NamedTextColor color) {
        if (sender != null) {
            sender.sendMessage(Component.text(message, color));
        }
    }

    private void broadcast(final String message, final NamedTextColor color) {
        broadcast(onlineParticipants(), message, color);
    }

    private static void broadcast(final List<Player> players, final String message, final NamedTextColor color) {
        for (final Player player : players) {
            if (player != null && player.isOnline()) {
                player.sendMessage(Component.text(message, color));
            }
        }
    }

    private static void actionBar(final Player player, final String message, final NamedTextColor color) {
        player.sendActionBar(Component.text(message, color));
    }

    /**
     * Sends transient actionbar feedback and reserves the actionbar for a
     * short moment so the 0.5s HUD tick (and state-update HUD calls) cannot
     * overwrite hit/kill/reload/door messages before the player can read them.
     */
    private void feedback(final Player player, final String message,
                          final NamedTextColor color) {
        feedback(player, message, color, 900L);
    }

    private void feedback(final Player player, final String message,
                          final NamedTextColor color, final long holdMillis) {
        actionBar(player, message, color);
        actionBarUntil.put(player.getUniqueId(),
                System.currentTimeMillis() + Math.max(0L, holdMillis));
    }

    private void showTitleAll(final String title, final String subtitle,
                              final NamedTextColor titleColor, final NamedTextColor subtitleColor) {
        final Title shown = Title.title(
                Component.text(title, titleColor),
                Component.text(subtitle, subtitleColor),
                Title.Times.times(Duration.ofMillis(150), Duration.ofMillis(900), Duration.ofMillis(250)));
        for (final Player player : onlineParticipants()) {
            player.showTitle(shown);
        }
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
}
