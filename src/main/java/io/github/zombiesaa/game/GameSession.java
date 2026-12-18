package io.github.zombiesaa.game;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/**
 * Pure state for one game session: lifecycle phase, round/zombie counter,
 * gold multiplier, players, opened doors and window damage. It has no
 * Bukkit/Paper types and no scheduler; the runtime (GameManager) drives it
 * from the server thread. The class is not thread-safe.
 *
 * <h2>Lifecycle</h2>
 * A new session is {@link GamePhase#COUNTDOWN}; {@link #markRunning()} moves
 * it to {@link GamePhase#RUNNING}, and either {@link #markGameOver(boolean)}
 * or the final down (via {@link #markPlayerDowned(UUID)}) moves it to
 * {@link GamePhase#GAME_OVER}. All gameplay mutators (round control, kills,
 * doors, windows, downs) require {@code RUNNING}; in any other phase they
 * return their failure value / outcome and change nothing. Transitions are
 * one-way: repeated or out-of-order transitions return {@code false}.
 *
 * <h2>Gold</h2>
 * Every award (kill, window repair) is scaled by the session's multiplier:
 * {@code floor(base * goldMultiplierPercent / 100)}, see
 * {@link GameRules#applyPercent(long, long)}. Changing the multiplier only
 * affects future awards. A reward of 0 (e.g. multiplier 0%) is still a
 * successful kill/repair; use the outcome/remaining counters to tell success
 * from refusal.
 *
 * <h2>Validation order</h2>
 * For door/window/repair calls: invalid arguments ({@code INVALID}) first,
 * then the phase check ({@code NOT_RUNNING}), then the player lookup
 * ({@code UNKNOWN_PLAYER}), then state checks ({@code ALREADY_OPEN},
 * {@code INSUFFICIENT_GOLD}, {@code NO_DAMAGE}) and finally the action.
 * A {@code null} player UUID is reported as {@code UNKNOWN_PLAYER} for the
 * door/window calls (and is a no-op for downing).
 */
public final class GameSession {
    /** Outcome of {@link GameSession#tryOpenDoor(String, long, UUID)}. */
    public enum DoorOutcome {
        /** Door was closed, the player could pay and the door is now open. */
        OPENED,
        /** Door was already open; nothing was charged. */
        ALREADY_OPEN,
        /** The player's balance was below the cost; nothing was charged. */
        INSUFFICIENT_GOLD,
        /** The session is not in {@link GamePhase#RUNNING}; nothing changed. */
        NOT_RUNNING,
        /** The player UUID is null or not part of this session. */
        UNKNOWN_PLAYER,
        /** Null/blank door id or negative cost. */
        INVALID
    }

    /**
     * Result of opening a door.
     *
     * @param outcome       what happened
     * @param cost          the requested cost, echoed back (never charged
     *                      unless {@code outcome == OPENED}; charged amount is
     *                      still this value)
     * @param remainingGold the paying player's gold after the call, or 0 when
     *                      the player is unknown
     */
    public record DoorResult(DoorOutcome outcome, long cost, long remainingGold) {
    }

    /** Outcome of {@link GameSession#repairWindowBoard(String, int, UUID)}. */
    public enum WindowRepairOutcome {
        /** A broken board was repaired and the reward was paid. */
        REPAIRED,
        /** The window had no broken boards; nothing was repaired or paid. */
        NO_DAMAGE,
        /** The session is not in {@link GamePhase#RUNNING}; nothing changed. */
        NOT_RUNNING,
        /** The player UUID is null or not part of this session. */
        UNKNOWN_PLAYER,
        /** Null/blank window id or {@code totalBoards < 1}. */
        INVALID
    }

    /**
     * Result of repairing a window board.
     *
     * @param outcome       what happened
     * @param reward        gold actually added to the player (already scaled
     *                      and floored); 0 unless {@code outcome == REPAIRED}
     * @param brokenBoards  broken boards on that window after the call (0 when
     *                      the window id is invalid or unknown)
     */
    public record WindowRepairResult(WindowRepairOutcome outcome, long reward, int brokenBoards) {
    }

    /**
     * Result of {@link GameSession#markPlayerDowned(UUID)}.
     *
     * @param justDowned {@code true} only on the call that moved the player
     *                   from alive to downed
     * @param allDown    {@code true} only when that call left every player in
     *                   the session downed; the session then also moved to
     *                   {@link GamePhase#GAME_OVER} with {@code victory=false}
     */
    public record DownResult(boolean justDowned, boolean allDown) {
    }

    private final UUID id;
    private final String mapId;
    private final List<GamePlayer> players;
    private final Map<UUID, GamePlayer> playersByUuid;
    private final List<GamePlayer> playersView;

    private final Set<String> openedDoors = new LinkedHashSet<>();
    private final Map<String, Integer> windowBrokenBoards = new LinkedHashMap<>();

    private GamePhase phase = GamePhase.COUNTDOWN;
    private int round = GameRules.INITIAL_ROUND;
    private int remainingZombies;
    private long goldMultiplierPercent = GameRules.DEFAULT_GOLD_MULTIPLIER_PERCENT;
    private boolean victory;

    /**
     * Creates a session in {@link GamePhase#COUNTDOWN} with a fresh random
     * UUID, round {@link GameRules#INITIAL_ROUND}, 0 remaining zombies, a
     * 100% gold multiplier and no opened doors or window damage.
     *
     * <p>The list is copied (later changes to the caller's list do not affect
     * the session) and must contain at least one player; at least one player
     * is required so that "all players downed" is never vacuously true. The
     * same {@link GamePlayer} instances are stored, so their gold/ammo/downed
     * state is shared with the caller.</p>
     *
     * @param mapId   non-null, non-blank map key such as {@code "aa"}
     * @param players non-empty list of non-null players with distinct UUIDs
     * @throws IllegalArgumentException for a blank map id, null/empty list,
     *                                  null player or duplicate player UUID
     */
    public GameSession(final String mapId, final List<GamePlayer> players) {
        if (mapId == null || mapId.isBlank()) {
            throw new IllegalArgumentException("mapId must be non-null and not blank");
        }
        if (players == null || players.isEmpty()) {
            throw new IllegalArgumentException("players must contain at least one player");
        }
        this.id = UUID.randomUUID();
        this.mapId = mapId;
        this.players = new ArrayList<>(players.size());
        this.playersByUuid = new LinkedHashMap<>();
        for (final GamePlayer player : players) {
            if (player == null) {
                throw new IllegalArgumentException("players must not contain null");
            }
            final UUID playerUuid = player.getUuid();
            if (playersByUuid.containsKey(playerUuid)) {
                throw new IllegalArgumentException("duplicate player uuid: " + playerUuid);
            }
            this.players.add(player);
            this.playersByUuid.put(playerUuid, player);
        }
        this.playersView = Collections.unmodifiableList(this.players);
    }

    /**
     * Varargs convenience for {@link #GameSession(String, List)}; same rules.
     */
    public GameSession(final String mapId, final GamePlayer... players) {
        this(mapId, players == null ? null : Arrays.asList(players));
    }

    // ------------------------------------------------------------------
    // Basic getters
    // ------------------------------------------------------------------

    /** Unique id of this session (random UUID generated at construction). */
    public UUID getId() {
        return id;
    }

    /** Map/config key this session runs on, e.g. {@code "aa"}. */
    public String getMapId() {
        return mapId;
    }

    public GamePhase getPhase() {
        return phase;
    }

    /** Current round number; starts at {@link GameRules#INITIAL_ROUND}. */
    public int getRound() {
        return round;
    }

    /**
     * Unmodifiable view of the players in the order they were passed to the
     * constructor. The list itself cannot change; the player objects are
     * mutable and reflect live gold/weapons/downed state.
     */
    public List<GamePlayer> getPlayers() {
        return playersView;
    }

    /**
     * Looks up a player by UUID.
     *
     * @return the player, or {@code null} if {@code uuid} is null or unknown
     */
    public GamePlayer getPlayer(final UUID uuid) {
        return uuid == null ? null : playersByUuid.get(uuid);
    }

    /** Zombies still alive in the current round (never negative). */
    public int getRemainingZombies() {
        return remainingZombies;
    }

    /** Whether the session ended in victory (false unless set by {@link #markGameOver(boolean)} with true). */
    public boolean isVictory() {
        return victory;
    }

    /** Current gold multiplier in percent; 100 = default, 200 = double gold. */
    public long getGoldMultiplierPercent() {
        return goldMultiplierPercent;
    }

    // ------------------------------------------------------------------
    // Lifecycle / rounds
    // ------------------------------------------------------------------

    /**
     * COUNTDOWN -> RUNNING. Safe to call repeatedly: returns {@code false}
     * without changing anything in any other phase.
     */
    public boolean markRunning() {
        if (phase != GamePhase.COUNTDOWN) {
            return false;
        }
        phase = GamePhase.RUNNING;
        return true;
    }

    /**
     * Starts (or replaces) the wave counter for a round. Only allowed while
     * {@link GamePhase#RUNNING}; requires {@code roundNumber >= 1} and
     * {@code zombieCount >= 0}. On success sets the round number and
     * {@code remainingZombies = zombieCount}. Invalid input or a non-RUNNING
     * phase returns {@code false} and changes nothing.
     *
     * <p>This method does not require the previous round to be clear: calling
     * it mid-wave replaces the round number and remaining count (the runtime
     * decides when a new round may start, e.g. after {@link #isRoundClear()}).</p>
     *
     * @return {@code true} if the round was set
     */
    public boolean beginRound(final int roundNumber, final int zombieCount) {
        if (phase != GamePhase.RUNNING) {
            return false;
        }
        if (roundNumber < 1 || zombieCount < 0) {
            return false;
        }
        this.round = roundNumber;
        this.remainingZombies = zombieCount;
        return true;
    }

    /**
     * Records one zombie kill by a known player while RUNNING and while
     * zombies remain. Decrements {@code remainingZombies} by one, credits the
     * killer with {@code floor(baseGold * multiplier / 100)} gold and records
     * one kill for them.
     *
     * <p>Returns 0 and changes nothing when: the session is not RUNNING, no
     * zombies remain, the killer UUID is null/unknown, or
     * {@code baseGold < 0}. Note that 0 is also the legitimate reward when the
     * multiplier is 0% (or {@code baseGold == 0}); in that case the kill was
     * still counted and the zombie still removed.</p>
     *
     * @param killerUuid UUID of the player credited with the kill
     * @param baseGold   base reward before the session multiplier (>= 0)
     * @return the gold actually added to the killer (0 on refusal or zero reward)
     */
    public long recordZombieKill(final UUID killerUuid, final long baseGold) {
        if (baseGold < 0L) {
            return 0L;
        }
        if (phase != GamePhase.RUNNING || remainingZombies <= 0) {
            return 0L;
        }
        final GamePlayer killer = getPlayer(killerUuid);
        if (killer == null) {
            return 0L;
        }
        remainingZombies--;
        final long reward = GameRules.applyPercent(baseGold, goldMultiplierPercent);
        killer.addGold(reward);
        killer.recordKill();
        return reward;
    }

    /**
     * Convenience overload using {@link GameRules#KILL_GOLD} (10 G) as the base.
     * Same rules and return value as {@link #recordZombieKill(UUID, long)}.
     * Kept for the legacy M2 pure-test/API contract; the runtime instead pays
     * hit gold with {@link #awardWeaponHitGold(UUID, long)} and calls the
     * two-argument overload with {@code 0L} when recording a kill.
     */
    public long recordZombieKill(final UUID killerUuid) {
        return recordZombieKill(killerUuid, GameRules.KILL_GOLD);
    }

    /**
     * Credits gold for a single weapon projectile or melee hit while RUNNING.
     * This is the AA original hit-gold path ("每发金币": Pistol 10, Rifle 7,
     * Shotgun 8 per pellet, Knife 10 at 100%): the reward is paid when a hit
     * lands, independently of whether that hit kills. It does not change the
     * kill counter or remaining-zombie count; those stay in
     * {@link #recordZombieKill(UUID, long)}.
     *
     * <p>The amount is {@code floor(baseGold * multiplier / 100)} and saturates
     * like every other gold award. Returns 0 and changes nothing when the
     * session is not RUNNING, the player is null/unknown, or
     * {@code baseGold < 0}. A 0% multiplier or a zero base is a valid call
     * that credits 0.</p>
     *
     * @param playerUuid UUID of the player who landed the hit
     * @param baseGold   base hit gold before the session multiplier (>= 0)
     * @return gold actually added to the player (0 on refusal or zero award)
     */
    public long awardWeaponHitGold(final UUID playerUuid, final long baseGold) {
        if (baseGold < 0L || phase != GamePhase.RUNNING) {
            return 0L;
        }
        final GamePlayer player = getPlayer(playerUuid);
        if (player == null) {
            return 0L;
        }
        final long reward = GameRules.applyPercent(baseGold, goldMultiplierPercent);
        player.addGold(reward);
        return reward;
    }

    /**
     * Removes one remaining zombie without paying gold or recording a kill.
     * Intended for runtime cleanup such as a failed spawn or a despawned
     * zombie. Only works while RUNNING with {@code remainingZombies > 0}.
     *
     * @return {@code true} if one remaining zombie was discarded
     */
    public boolean discardRemainingZombie() {
        if (phase != GamePhase.RUNNING || remainingZombies <= 0) {
            return false;
        }
        remainingZombies--;
        return true;
    }

    /**
     * Whether the current round is clear: the session is RUNNING and no
     * zombies remain. Note this is also true for a RUNNING session before the
     * first {@link #beginRound(int, int)} (or when it was given a zombie count
     * of 0), because remaining zombies are 0. Call {@code beginRound} before
     * polling this in the round loop.
     */
    public boolean isRoundClear() {
        return phase == GamePhase.RUNNING && remainingZombies == 0;
    }

    /**
     * RUNNING -> GAME_OVER with the given victory flag. Returns {@code true}
     * only on that transition; in COUNTDOWN or GAME_OVER it returns
     * {@code false} and does not change the phase or the existing victory
     * flag.
     */
    public boolean markGameOver(final boolean victory) {
        if (phase != GamePhase.RUNNING) {
            return false;
        }
        phase = GamePhase.GAME_OVER;
        this.victory = victory;
        return true;
    }

    /**
     * Sets the gold multiplier in percent for future awards. {@code 0} is
     * allowed (no gold), 100 is neutral, 200 is double gold. Existing gold is
     * not changed. Allowed in any phase.
     *
     * @return {@code true} if applied, {@code false} for a negative value
     *         (multiplier unchanged)
     */
    public boolean setGoldMultiplierPercent(final long percent) {
        if (percent < 0L) {
            return false;
        }
        goldMultiplierPercent = percent;
        return true;
    }

    // ------------------------------------------------------------------
    // Doors
    // ------------------------------------------------------------------

    /**
     * Attempts to open a door while RUNNING. A known player must have enough
     * gold; on success the cost is deducted, the door is remembered as open
     * and later attempts return {@link DoorOutcome#ALREADY_OPEN} without
     * charging again. Insufficient funds never deduct anything. A cost of 0
     * opens the door for free.
     *
     * @param doorId     configured door id, non-null/non-blank
     * @param cost       gold price, {@code >= 0}
     * @param playerUuid paying player
     * @return outcome with the requested cost and the player's remaining gold
     */
    public DoorResult tryOpenDoor(final String doorId, final long cost, final UUID playerUuid) {
        final GamePlayer player = getPlayer(playerUuid);
        if (doorId == null || doorId.isBlank() || cost < 0L) {
            return doorResult(DoorOutcome.INVALID, cost, player);
        }
        if (phase != GamePhase.RUNNING) {
            return doorResult(DoorOutcome.NOT_RUNNING, cost, player);
        }
        if (player == null) {
            return doorResult(DoorOutcome.UNKNOWN_PLAYER, cost, null);
        }
        if (openedDoors.contains(doorId)) {
            return doorResult(DoorOutcome.ALREADY_OPEN, cost, player);
        }
        if (!player.spendGold(cost)) {
            return doorResult(DoorOutcome.INSUFFICIENT_GOLD, cost, player);
        }
        openedDoors.add(doorId);
        return doorResult(DoorOutcome.OPENED, cost, player);
    }

    private static DoorResult doorResult(final DoorOutcome outcome, final long cost, final GamePlayer player) {
        return new DoorResult(outcome, cost, player == null ? 0L : player.getGold());
    }

    /** Whether the door has already been opened in this session. */
    public boolean isDoorOpen(final String doorId) {
        return doorId != null && openedDoors.contains(doorId);
    }

    /** Unmodifiable snapshot of opened door ids, in the order they were opened. */
    public Set<String> getOpenedDoors() {
        return Collections.unmodifiableSet(new LinkedHashSet<>(openedDoors));
    }

    // ------------------------------------------------------------------
    // Windows
    // ------------------------------------------------------------------

    /**
     * Adds one broken board to a window while RUNNING. Requires a non-blank
     * window id, {@code totalBoards >= 1} and fewer than {@code totalBoards}
     * boards already broken; otherwise returns {@code false} and changes
     * nothing. Windows are tracked lazily on first damage; breaking boards
     * pays no gold.
     *
     * @return {@code true} if one board was broken
     */
    public boolean breakWindowBoard(final String windowId, final int totalBoards) {
        if (windowId == null || windowId.isBlank() || totalBoards < 1) {
            return false;
        }
        if (phase != GamePhase.RUNNING) {
            return false;
        }
        final int broken = windowBrokenBoards.getOrDefault(windowId, 0);
        if (broken >= totalBoards) {
            return false;
        }
        windowBrokenBoards.put(windowId, broken + 1);
        return true;
    }

    /**
     * Repairs one broken board of a window while RUNNING. Requires a known
     * player, a valid window id, {@code totalBoards >= 1} and at least one
     * broken board. On success decrements the broken count by one and adds
     * {@code floor(GameRules.WINDOW_REPAIR_GOLD * multiplier / 100)} gold to
     * the player. When there is no damage, nothing is repaired and no gold is
     * paid ({@link WindowRepairOutcome#NO_DAMAGE}).
     *
     * @param windowId    configured window id, non-null/non-blank
     * @param totalBoards total boards of the window, {@code >= 1}
     * @param playerUuid  player doing the repair
     * @return outcome with the actual reward and the remaining broken count
     */
    public WindowRepairResult repairWindowBoard(final String windowId, final int totalBoards,
                                                final UUID playerUuid) {
        final GamePlayer player = getPlayer(playerUuid);
        if (windowId == null || windowId.isBlank() || totalBoards < 1) {
            return new WindowRepairResult(WindowRepairOutcome.INVALID, 0L, brokenOrZero(windowId));
        }
        final int broken = getBrokenBoards(windowId);
        if (phase != GamePhase.RUNNING) {
            return new WindowRepairResult(WindowRepairOutcome.NOT_RUNNING, 0L, broken);
        }
        if (player == null) {
            return new WindowRepairResult(WindowRepairOutcome.UNKNOWN_PLAYER, 0L, broken);
        }
        if (broken <= 0) {
            return new WindowRepairResult(WindowRepairOutcome.NO_DAMAGE, 0L, 0);
        }
        final int remaining = broken - 1;
        if (remaining == 0) {
            windowBrokenBoards.remove(windowId);
        } else {
            windowBrokenBoards.put(windowId, remaining);
        }
        final long reward = GameRules.applyPercent(GameRules.WINDOW_REPAIR_GOLD, goldMultiplierPercent);
        player.addGold(reward);
        return new WindowRepairResult(WindowRepairOutcome.REPAIRED, reward, remaining);
    }

    private int brokenOrZero(final String windowId) {
        if (windowId == null || windowId.isBlank()) {
            return 0;
        }
        return getBrokenBoards(windowId);
    }

    /**
     * Broken board count for a window: 0 for an undamaged, unknown or null id.
     */
    public int getBrokenBoards(final String windowId) {
        if (windowId == null) {
            return 0;
        }
        return windowBrokenBoards.getOrDefault(windowId, 0);
    }

    /**
     * Unmodifiable snapshot of windows that currently have damage
     * (broken boards &gt; 0), in first-damage order.
     */
    public Map<String, Integer> getAllWindowDamage() {
        return Collections.unmodifiableMap(new LinkedHashMap<>(windowBrokenBoards));
    }

    // ------------------------------------------------------------------
    // Downed / defeat
    // ------------------------------------------------------------------

    /**
     * Marks a player as downed while RUNNING. An already-downed player or an
     * unknown/null UUID is a no-op returning {@code (false, false)}. When
     * this call leaves every player downed, the session automatically moves
     * to {@link GamePhase#GAME_OVER} with {@code victory=false} and
     * {@code allDown=true}. A single-player session therefore ends on its
     * first down.
     *
     * @return whether this call downed the player and whether all players are
     *         now downed
     */
    public DownResult markPlayerDowned(final UUID playerUuid) {
        if (phase != GamePhase.RUNNING) {
            return new DownResult(false, false);
        }
        final GamePlayer player = getPlayer(playerUuid);
        if (player == null) {
            return new DownResult(false, false);
        }
        if (!player.markDowned()) {
            return new DownResult(false, false);
        }
        final boolean allDown = isAllDown();
        if (allDown) {
            phase = GamePhase.GAME_OVER;
            victory = false;
        }
        return new DownResult(true, allDown);
    }

    /** Number of players not downed; independent of the phase. */
    public int aliveCount() {
        int alive = 0;
        for (final GamePlayer player : players) {
            if (!player.isDowned()) {
                alive++;
            }
        }
        return alive;
    }

    /**
     * Whether every player in the session is downed. The constructor rejects
     * empty player lists, so this is never vacuously true for a session with
     * no players. Independent of the phase (it stays true after the auto
     * GAME_OVER, and is false for a victory/abort with players still alive).
     */
    public boolean isAllDown() {
        for (final GamePlayer player : players) {
            if (!player.isDowned()) {
                return false;
            }
        }
        return true;
    }
}
