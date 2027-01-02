package io.github.zombiesaa.core.session;

import io.github.zombiesaa.core.content.ArmorTier;
import io.github.zombiesaa.core.content.LuckyReward;
import io.github.zombiesaa.core.content.PerkType;
import io.github.zombiesaa.core.content.UltimatePerkRules;
import io.github.zombiesaa.core.content.PowerUpType;
import io.github.zombiesaa.core.content.TeamService;
import io.github.zombiesaa.core.content.WeaponShopRules;
import io.github.zombiesaa.core.content.WeaponType;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collection;
import java.util.Collections;
import java.util.Iterator;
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

    /** Shared outcome for armor and perk purchases. */
    public enum PurchaseOutcome {
        PURCHASED,
        INSUFFICIENT_GOLD,
        NOT_RUNNING,
        UNKNOWN_PLAYER,
        ALREADY_OWNED,
        MAX_TIER,
        /** Perk purchase would exceed {@link GamePlayer#MAX_PERKS}; choose a replacement first. */
        SLOTS_FULL,
        /** ULTIMATE PERK needs the complete 4/4 diamond armour set first. */
        LOCKED,
        /** ULTIMATE PERK is disabled by the current session's gameplay settings. */
        DISABLED,
        INVALID
    }

    public record ArmorPurchaseResult(PurchaseOutcome outcome, ArmorTier tier, long cost,
                                      long remainingGold) {
    }

    public record PerkPurchaseResult(PurchaseOutcome outcome, PerkType perk, int tier,
                                     long cost, long remainingGold) {
    }

    /** Outcome of upgrading a held weapon at an Ultimate Machine. */
    public enum UpgradeOutcome {
        UPGRADED,
        /** This form is already the final form of its family. */
        MAX_TIER,
        /** This form has no upgrade chain at all (Knife). */
        NOT_UPGRADABLE,
        INSUFFICIENT_GOLD,
        NOT_RUNNING,
        UNKNOWN_PLAYER,
        INVALID
    }

    /**
     * Result of {@link #tryUpgradeWeapon(UUID, WeaponType)}.
     *
     * @param outcome       what happened
     * @param previous      the form passed by the caller (may be null on invalid input)
     * @param upgraded      the new form on {@link UpgradeOutcome#UPGRADED}, else null
     * @param cost          the upgrade price, echoed back (charged only on success)
     * @param remainingGold the player's gold after the call, or 0 for an unknown player
     */
    public record UpgradeResult(UpgradeOutcome outcome, WeaponType previous, WeaponType upgraded,
                                long cost, long remainingGold) {
    }

    /** Outcome of {@link #tryOverclockWeapon(UUID, WeaponType, boolean)}. */
    public enum OverclockOutcome {
        OVERCLOCKED,
        LOCKED_BEFORE_R106,
        NOT_MAX_ULTIMATE,
        MAX_OVERCLOCK,
        INSUFFICIENT_GOLD,
        NOT_RUNNING,
        UNKNOWN_PLAYER,
        INVALID
    }

    /** Result of {@link #tryOverclockWeapon(UUID, WeaponType, boolean)}. */
    public record OverclockResult(OverclockOutcome outcome, WeaponType weapon, int newLevel,
                                  long cost, long remainingGold) {
    }

    /** True when AA RIP reworked R61-R100 & R106-R135 Abyssal Overtime are active for this session. */
    public boolean isRipExtendedActive() {
        return isAlienArcadium()
                && getDifficulty() == GameDifficulty.RIP
                && getGameplayOptions().ripExtendedRounds();
    }

    /** True when RIP R106+ Overclock upgrades are unlocked for this session. */
    public boolean isOverclockUnlocked() {
        return isRipExtendedActive()
                && round >= WeaponState.OVERCLOCK_UNLOCK_ROUND;
    }

    /** True when the R106+ 4th Hidden Perk slot is unlocked for this session. */
    public boolean isHiddenPerkUnlocked() {
        return isOverclockUnlocked();
    }

    /**
     * Result of {@link #tryBuyWeapon(UUID, WeaponType, long)} (Park Entrance
     * Rifle / Shotgun shops). Uses the shared {@link PurchaseOutcome} values
     * relevant to a purchase ({@code PURCHASED}, {@code INSUFFICIENT_GOLD},
     * {@code NOT_RUNNING}, {@code UNKNOWN_PLAYER}, {@code INVALID}).
     *
     * @param outcome       what happened
     * @param weapon        the requested weapon (may be null on invalid input)
     * @param granted       the form actually placed on {@code PURCHASED} after
     *                      Ultimate-tier retention (else null)
     * @param cost          the fixed purchase price, echoed back (charged only
     *                      on {@code PURCHASED})
     * @param remainingGold payer's gold after the call, or 0 for unknown players
     */
    public record WeaponPurchaseResult(PurchaseOutcome outcome, WeaponType weapon, WeaponType granted,
                                       long cost, long remainingGold) {
    }

    public enum PowerSwitchOutcome {
        ACTIVATED,
        ALREADY_ON,
        NOT_RUNNING
    }

    public enum LuckyChestOutcome {
        OPENED,
        EMPTY,
        INSUFFICIENT_GOLD,
        NOT_RUNNING,
        UNKNOWN_PLAYER,
        INVALID
    }

    /**
     * {@link LuckyChestResult#usesRemaining()} sentinel for an unlimited chest
     * ({@code maxUses == 0}): the AA Lucky Chest can be opened any number of
     * times and never reports {@link LuckyChestOutcome#EMPTY}.
     */
    public static final int LUCKY_CHEST_UNLIMITED_USES = -1;

    /**
     * Base gold paid for each zombie killed while the Insta Kill power-up is
     * active, before the session gold multiplier is applied (2026-12-19 user
     * requirement: "瞬间击杀击杀的怪物直接给予50金币 而不是按枪的金币结算").
     * Paid once per dead zombie via {@link #awardInstaKillKillGold(UUID, long)};
     * Double Gold scales it to 100 G. While Insta Kill is active,
     * {@link #awardWeaponHitGold(UUID, long, long)} pays nothing.
     */
    public static final long INSTA_KILL_KILL_GOLD = 50L;

    /**
     * Base gold paid to the caster for one successful Lightning Rod cast,
     * before the session gold multiplier is applied (2026-12-20 in-game
     * screenshots: the strike line is followed by {@code +50 Gold (Lightning
     * Rod)}). Paid once per cast via {@link #awardSkillGold(UUID, long, long)};
     * Double Gold scales it to 100 G. It is independent of Insta Kill's
     * per-kill reward (which may also fire for the zombies this cast kills).
     */
    public static final long LIGHTNING_ROD_SKILL_GOLD = 50L;

    /**
     * Result of {@link #tryOpenLuckyChest(String, long, int, UUID, long)}.
     *
     * @param outcome       what happened
     * @param cost          the price charged (or requested), echoed back
     * @param usesRemaining uses left after the call; {@code 0} on a finite
     *                      chest that just ran out or was already empty, and
     *                      {@link #LUCKY_CHEST_UNLIMITED_USES} for an unlimited
     *                      chest
     * @param remainingGold payer's gold after the call, or 0 for unknown players
     */
    public record LuckyChestResult(LuckyChestOutcome outcome, long cost, int usesRemaining,
                                   long remainingGold) {
    }

    public enum PowerUpOutcome {
        ACTIVATED,
        ALREADY_USED,
        NOT_RUNNING,
        INVALID
    }

    public record PowerUpResult(PowerUpOutcome outcome, PowerUpType type, long goldPerPlayer) {
    }

    public enum TeamServiceOutcome {
        SUCCESS,
        NOTHING_TO_DO,
        INSUFFICIENT_GOLD,
        NOT_RUNNING,
        UNKNOWN_PLAYER,
        INVALID
    }

    public record TeamServiceResult(TeamServiceOutcome outcome, TeamService service, long cost,
                                    long remainingGold, List<UUID> revivedPlayers) {
        public TeamServiceResult {
            revivedPlayers = revivedPlayers == null ? List.of() : List.copyOf(revivedPlayers);
        }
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
    /** Wall-clock start of RUNNING (0 while still in COUNTDOWN); drives the sidebar "Time:" row. */
    private long startedAtMillis;
    private long goldMultiplierPercent = GameRules.DEFAULT_GOLD_MULTIPLIER_PERCENT;
    private boolean victory;
    /** Latched after a Normal/RIP party shrinks below three during preparation. */
    private boolean difficultyLocked;
    /**
     * Per-session gameplay switches and future difficulty. Immutable snapshots
     * are replaced only while COUNTDOWN; markRunning() freezes them for the
     * whole game. New sessions always start at NORMAL + OFFICIAL.
     */
    private GameRuleSet ruleSet = GameRuleSet.defaults();

    // M4 component state (all reset with the GameSession).
    private boolean powerOn;
    private final Map<String, Integer> luckyChestUses = new LinkedHashMap<>();
    private final Map<PowerUpType, Long> powerUpDeadlines = new LinkedHashMap<>();
    private boolean bonusGoldUsed;
    private int dragonsWrathUses;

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
        this(mapId, players, GameRuleSet.defaults());
    }

    /** Convenience constructor for pure tests/runtime callers that only need to pick switches. */
    public GameSession(final String mapId, final List<GamePlayer> players,
                       final GameplayOptions options) {
        this(mapId, players, new GameRuleSet(GameDifficulty.NORMAL, options));
    }

    /**
     * Creates a session with an explicit initial ruleset. The default
     * two-argument constructor uses {@link GameRuleSet#defaults()} (NORMAL +
     * OFFICIAL); callers preparing a non-default session pass their snapshot
     * here before any gameplay item is created.
     */
    public GameSession(final String mapId, final List<GamePlayer> players,
                       final GameRuleSet ruleSet) {
        if (mapId == null || mapId.isBlank()) {
            throw new IllegalArgumentException("mapId must be non-null and not blank");
        }
        if (players == null || players.isEmpty()) {
            throw new IllegalArgumentException("players must contain at least one player");
        }
        if (ruleSet == null) {
            throw new IllegalArgumentException("ruleSet must not be null");
        }
        this.id = UUID.randomUUID();
        this.mapId = mapId;
        this.ruleSet = ruleSet;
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

    public boolean isAlienArcadium() {
        return MapDifficultyRules.kindOf(mapId) == MapDifficultyRules.MapKind.ALIEN_ARCARDIUM;
    }

    public GamePhase getPhase() {
        return phase;
    }

    /** Immutable snapshot of this session's difficulty and gameplay switches. */
    public GameRuleSet getRuleSet() {
        return ruleSet;
    }

    public GameplayOptions getGameplayOptions() {
        return ruleSet.options();
    }

    public GameDifficulty getDifficulty() {
        return ruleSet.difficulty();
    }

    /**
     * Replaces one gameplay switch while the game is still in COUNTDOWN.
     * Returns {@code false} (changing nothing) for a null option, an option
     * that is not available on this map, an unknown phase, or the same value.
     * The frozen snapshot is read by all runtime subsystems once RUNNING begins.
     */
    public boolean setGameplayOption(final GameplayOption option, final boolean enabled) {
        if (option == null || !option.appliesTo(mapId) || phase != GamePhase.COUNTDOWN) {
            return false;
        }
        final GameplayOptions next = ruleSet.options().with(option, enabled);
        if (next.equals(ruleSet.options())) {
            return false;
        }
        ruleSet = ruleSet.withOptions(next);
        return true;
    }

    /** Toggles one gameplay switch while COUNTDOWN; false outside COUNTDOWN. */
    public boolean toggleGameplayOption(final GameplayOption option) {
        if (option == null || phase != GamePhase.COUNTDOWN) {
            return false;
        }
        return setGameplayOption(option, !ruleSet.options().isEnabled(option));
    }

    /** Applies all switches of a preset atomically while COUNTDOWN. */
    public boolean applyGameplayPreset(final GameplayPreset preset) {
        if (preset == null || phase != GamePhase.COUNTDOWN) {
            return false;
        }
        final GameplayOptions next = GameplayOptions.fromPreset(preset);
        if (next.equals(ruleSet.options())) {
            return false;
        }
        ruleSet = ruleSet.withOptions(next);
        return true;
    }

    /**
     * Selects the encounter difficulty while COUNTDOWN. Known maps (including
     * Alien Arcadium) accept EZ / Normal / RIP; unknown maps reject changes.
     * A Normal/RIP party that falls below three is latched to its current
     * difficulty by {@link #removePlayer(UUID)}.
     */
    public boolean setDifficulty(final GameDifficulty difficulty) {
        if (difficulty == null || phase != GamePhase.COUNTDOWN || difficultyLocked
                || !MapDifficultyRules.supportsDifficultySelection(mapId)) {
            return false;
        }
        if (difficulty == ruleSet.difficulty()) {
            return false;
        }
        ruleSet = ruleSet.withDifficulty(difficulty);
        return true;
    }

    public boolean isGameplayOptionEnabled(final GameplayOption option) {
        return ruleSet.options().isEnabled(option);
    }

    /** True once a Normal/RIP party shrank below three and the tier became unchangeable. */
    public boolean isDifficultyLocked() {
        return difficultyLocked;
    }

    /** Current round number; starts at {@link GameRules#INITIAL_ROUND}. */
    public int getRound() {
        return round;
    }

    /**
     * Round number shown in the sidebar, banners, victory text and skip UI.
     * Equal to {@link #getRound()} except for EZ/Alien-Arcadium endgame:
     * source 101-105 displays as 71-75. Internal gameplay tables keep using
     * {@link #getRound()} so all source-derived stats stay correct.
     */
    public int getDisplayRound() {
        return DifficultyRoundRules.displayRound(mapId, ruleSet.difficulty(), round);
    }

    /**
     * Unmodifiable live view of the players in the order they were passed to
     * the constructor, followed by anyone added later through
     * {@link #addPlayer(GamePlayer)} (mid-game join). The list cannot be
     * modified through this view; the player objects are mutable and reflect
     * live gold/weapons/downed state.
     */
    public List<GamePlayer> getPlayers() {
        return playersView;
    }

    /**
     * Number of current participants used for ULTIMATE PERK pricing and
     * bonuses: non-quit players only (downed/DEAD players still count because
     * they remain part of the team), clamped to the four published rows 1..4.
     * A quit player stops affecting the party scaling immediately; rejoining
     * restores the larger team row.
     */
    public int getEffectivePlayerCount() {
        int count = 0;
        for (final GamePlayer player : players) {
            if (!player.isQuit()) {
                count++;
            }
        }
        return UltimatePerkRules.playerCount(count);
    }

    /**
     * Current total outgoing-damage multiplier for one participant: neutral
     * base times the live player-count-scaled ULTIMATE PERK bonus when that
     * option is enabled. Unknown UUIDs (pure probe/fake contexts) keep 1.0x.
     */
    public double getOutgoingDamageMultiplier(final UUID playerUuid) {
        final GamePlayer player = getPlayer(playerUuid);
        if (player == null) {
            return 1.0;
        }
        if (!ruleSet.options().ultimatePerk()) {
            // The disabled ULTIMATE option must neutralize any stale/loaded
            // tier, leaving the neutral baseline (no artificial 2.0x boost).
            return CombatRules.BASE_PLAYER_DAMAGE_MULTIPLIER;
        }
        return player.getOutgoingDamageMultiplier(getEffectivePlayerCount());
    }

    /**
     * Looks up a player by UUID.
     *
     * @return the player, or {@code null} if {@code uuid} is null or unknown
     */
    public GamePlayer getPlayer(final UUID uuid) {
        return uuid == null ? null : playersByUuid.get(uuid);
    }

    /**
     * Adds a participant to a session that is already in progress (mid-game
     * join, e.g. {@code /forcejoin}). The new player joins the end of
     * {@link #getPlayers()} — {@code playersView} is a live unmodifiable view
     * of the same list, so every later {@code getPlayers()} call includes the
     * new player and {@link #aliveCount()} / {@link #isAllDown()} count them
     * too.
     *
     * <p>Refused once the session is {@link GamePhase#GAME_OVER} (a finished
     * game never accepts more participants) and for a null player or a UUID
     * that is already a participant. COUNTDOWN and RUNNING both accept new
     * players. Callers are responsible for the map's max-player limit and for
     * preparing the Bukkit player (see {@code GameManager#forceJoin}).</p>
     *
     * @param player the new participant, non-null
     * @return {@code true} if the player was added, {@code false} if the
     *         session is over or the UUID is already a participant
     */
    public boolean addPlayer(final GamePlayer player) {
        if (player == null || phase == GamePhase.GAME_OVER) {
            return false;
        }
        if (playersByUuid.containsKey(player.getUuid())) {
            return false;
        }
        this.players.add(player);
        this.playersByUuid.put(player.getUuid(), player);
        return true;
    }

    /**
     * Removes a participant who chooses to return to the lobby during the
     * preparation/COUNTDOWN phase. Refused once the round is running (or over),
     * so in-game participants can never be removed through this pre-game path.
     */
    public GamePlayer removePlayer(final UUID playerUuid) {
        if (playerUuid == null || phase != GamePhase.COUNTDOWN) {
            return null;
        }
        final GamePlayer removed = playersByUuid.remove(playerUuid);
        if (removed != null) {
            players.remove(removed);
            if (ruleSet.difficulty() != GameDifficulty.EZ && players.size() < 3) {
                // Official rule: keep the chosen Normal/RIP tier, but no further
                // difficulty changes are allowed after the party drops < 3.
                difficultyLocked = true;
            }
        }
        return removed;
    }

    /** Zombies still alive in the current round (never negative). */
    public int getRemainingZombies() {
        return remainingZombies;
    }

    /** Whether the session ended in victory (false unless set by {@link #markGameOver(boolean)} with true). */
    public boolean isVictory() {
        return victory;
    }

    /**
     * Base gold multiplier in percent (100 = default, 200 = double gold).
     * Timed Double Gold is applied on top of this base by
     * {@link #getGoldMultiplierPercent(long)}; use the time-aware overload
     * when a power-up may be active.
     */
    public long getGoldMultiplierPercent() {
        return goldMultiplierPercent;
    }

    /**
     * Effective multiplier for an award at {@code now}: the base multiplier,
     * doubled while the Double Gold power-up is active. Saturates safely.
     */
    public long getGoldMultiplierPercent(final long now) {
        return effectiveGoldMultiplierPercent(now);
    }

    private long effectiveGoldMultiplierPercent(final long now) {
        if (isPowerUpActive(PowerUpType.DOUBLE_GOLD, now)) {
            return GameRules.applyPercent(goldMultiplierPercent, 200L);
        }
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
        if (startedAtMillis <= 0L) {
            startedAtMillis = System.currentTimeMillis();
        }
        return true;
    }

    /** Wall-clock start of RUNNING, or 0 before the session starts. */
    public long getStartedAtMillis() {
        return startedAtMillis;
    }

    /**
     * Elapsed RUNNING time at {@code now} in milliseconds; 0 during the
     * countdown (and for clocks before the recorded start). The sidebar uses
     * this for the original "Time: 32:20" row.
     */
    public long getElapsedMillis(final long now) {
        if (phase == GamePhase.COUNTDOWN || startedAtMillis <= 0L) {
            return 0L;
        }
        return Math.max(0L, now - startedAtMillis);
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
        return recordZombieKill(killerUuid, baseGold, System.currentTimeMillis());
    }

    /**
     * Time-aware variant used by the runtime so Double Gold can scale the
     * reward without mutating the configured base multiplier.
     */
    public long recordZombieKill(final UUID killerUuid, final long baseGold, final long now) {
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
        final long reward = GameRules.applyPercent(baseGold, effectiveGoldMultiplierPercent(now));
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
     * <p><b>Insta Kill (2026-12-19):</b> while the Insta Kill power-up is
     * active at {@code now} this returns 0 and credits nothing (even for a
     * critical hit): every kill is settled by the flat
     * {@link #INSTA_KILL_KILL_GOLD} reward through
     * {@link #awardInstaKillKillGold(UUID, long)} instead of the weapon's
     * per-projectile / per-pellet / per-hit gold. Outside Insta Kill the
     * behavior is unchanged.</p>
     *
     * @param playerUuid UUID of the player who landed the hit
     * @param baseGold   base hit gold before the session multiplier (>= 0)
     * @return gold actually added to the player (0 on refusal or zero award)
     */
    public long awardWeaponHitGold(final UUID playerUuid, final long baseGold) {
        return awardWeaponHitGold(playerUuid, baseGold, System.currentTimeMillis());
    }

    /**
     * Time-aware variant used by the runtime so Double Gold scales hit gold.
     */
    public long awardWeaponHitGold(final UUID playerUuid, final long baseGold, final long now) {
        if (baseGold < 0L || phase != GamePhase.RUNNING) {
            return 0L;
        }
        final GamePlayer player = getPlayer(playerUuid);
        if (player == null) {
            return 0L;
        }
        if (isPowerUpActive(PowerUpType.INSTA_KILL, now)) {
            // Insta Kill replaces per-hit gold with the flat per-kill reward.
            return 0L;
        }
        final long reward = GameRules.applyPercent(baseGold, effectiveGoldMultiplierPercent(now));
        player.addGold(reward);
        return reward;
    }

    /**
     * Credits the flat Insta Kill kill reward for one zombie killed while
     * Insta Kill is active: {@link #INSTA_KILL_KILL_GOLD} (50 G base) scaled by
     * the session's effective gold multiplier, i.e. 50 G normally and 100 G
     * while Double Gold is active. This replaces the per-projectile /
     * per-pellet / per-hit gold that {@link #awardWeaponHitGold(UUID, long, long)}
     * suppresses during Insta Kill and is paid once per dead zombie (never once
     * per pellet or projectile). It does not change the kill counter or the
     * remaining-zombie count.
     *
     * <p>Returns 0 and changes nothing when the session is not RUNNING, Insta
     * Kill is not active at {@code now}, the player is null/unknown, or the
     * computed reward is 0 (0% multiplier).</p>
     *
     * @param playerUuid UUID of the player credited with the kill
     * @param now        wall-clock milliseconds used for the Insta Kill and
     *                   Double Gold deadline checks
     * @return gold actually added to the player (0 on refusal or zero award)
     */
    public long awardInstaKillKillGold(final UUID playerUuid, final long now) {
        if (phase != GamePhase.RUNNING || !isPowerUpActive(PowerUpType.INSTA_KILL, now)) {
            return 0L;
        }
        final GamePlayer player = getPlayer(playerUuid);
        if (player == null) {
            return 0L;
        }
        final long reward = GameRules.applyPercent(INSTA_KILL_KILL_GOLD,
                effectiveGoldMultiplierPercent(now));
        player.addGold(reward);
        return reward;
    }

    /** Convenience overload using {@link System#currentTimeMillis()} as {@code now}. */
    public long awardInstaKillKillGold(final UUID playerUuid) {
        return awardInstaKillKillGold(playerUuid, System.currentTimeMillis());
    }

    /**
     * Credits gold for a successful skill cast while RUNNING (2026-12-20
     * screenshots: Lightning Rod pays {@code +50 Gold (Lightning Rod)} to the
     * caster once per successful cast). The reward is
     * {@code floor(baseGold * effectiveGoldMultiplierPercent(now) / 100)} like
     * every other gold award, so Double Gold doubles it (50 G -> 100 G).
     *
     * <p>Unlike {@link #awardWeaponHitGold(UUID, long, long)} this is NOT
     * suppressed while Insta Kill is active: the cast's own +50 is separate
     * from the Insta Kill per-kill reward that {@code damageZombieFromSession}
     * may credit for the zombies it kills. It does not change the kill counter
     * or the remaining-zombie count.</p>
     *
     * <p>Returns 0 and changes nothing when the session is not RUNNING, the
     * player is null/unknown, or {@code baseGold < 0}. A 0% multiplier or a
     * zero base is a valid call that credits 0.</p>
     *
     * @param playerUuid UUID of the caster receiving the skill gold
     * @param baseGold   base skill gold before the session multiplier (>= 0)
     * @param now        wall-clock milliseconds used for Double Gold expiry
     * @return gold actually added to the player (0 on refusal or zero award)
     */
    public long awardSkillGold(final UUID playerUuid, final long baseGold, final long now) {
        if (baseGold < 0L || phase != GamePhase.RUNNING) {
            return 0L;
        }
        final GamePlayer player = getPlayer(playerUuid);
        if (player == null) {
            return 0L;
        }
        final long reward = GameRules.applyPercent(baseGold, effectiveGoldMultiplierPercent(now));
        player.addGold(reward);
        return reward;
    }

    /** Convenience overload using {@link System#currentTimeMillis()} as {@code now}. */
    public long awardSkillGold(final UUID playerUuid, final long baseGold) {
        return awardSkillGold(playerUuid, baseGold, System.currentTimeMillis());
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
     * Adds newly summoned zombies to the remaining-zombie counter (M5: the
     * Slime / Magma Cube death split). Only allowed while RUNNING with a
     * positive count. The runtime calls this once per child that was actually
     * spawned and tracked, so {@code remainingZombies} keeps meaning "zombies
     * of this round still alive or still to come" — the round can no longer
     * clear while a split child is alive, and killing a child decrements the
     * counter like any other zombie (via {@link #recordZombieKill} or
     * {@link #discardRemainingZombie}).
     *
     * <p>Refuses counts that would overflow the int counter. Does not award
     * gold or record a kill.</p>
     *
     * @param count number of newly spawned, tracked zombies (&gt; 0)
     * @return {@code true} if the counter was increased
     */
    public boolean addRemainingZombies(final int count) {
        if (phase != GamePhase.RUNNING || count <= 0) {
            return false;
        }
        if (remainingZombies > Integer.MAX_VALUE - count) {
            return false;
        }
        remainingZombies += count;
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
        player.recordDoorOpened();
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
        return repairWindowBoard(windowId, totalBoards, playerUuid, System.currentTimeMillis());
    }

    /**
     * Time-aware variant used by the runtime so Double Gold scales window
     * repair gold.
     */
    public WindowRepairResult repairWindowBoard(final String windowId, final int totalBoards,
                                                final UUID playerUuid, final long now) {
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
        final long reward = GameRules.applyPercent(GameRules.WINDOW_REPAIR_GOLD,
                effectiveGoldMultiplierPercent(now));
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
        player.recordKnockedDown();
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

    /**
     * Revives one downed player while RUNNING (teammate revive or Team Machine
     * Full Revive helper). A session already moved to GAME_OVER refuses, and a
     * DEAD player (revive window expired) is refused as well: DEAD players
     * only return through {@link #reviveAllAtRoundStart()}.
     */
    public boolean revivePlayer(final UUID playerUuid) {
        if (phase != GamePhase.RUNNING) {
            return false;
        }
        final GamePlayer player = getPlayer(playerUuid);
        return player != null && player.revive();
    }

    /**
     * Marks a downed player as DEAD while RUNNING (their 25 s revive window
     * ran out). A DEAD player stays downed for sidebar/all-down purposes but
     * can no longer be revived by teammates or the Team Machine. Refused for
     * unknown/not-downed/already-dead players and outside RUNNING.
     *
     * @return {@code true} only on the transition downed -> dead
     */
    public boolean markPlayerDead(final UUID playerUuid) {
        if (phase != GamePhase.RUNNING) {
            return false;
        }
        final GamePlayer player = getPlayer(playerUuid);
        if (player == null || !player.markDead()) {
            return false;
        }
        player.recordDeath();
        return true;
    }

    /** Whether {@code playerUuid} is currently DEAD (revive window expired). */
    public boolean isPlayerDead(final UUID playerUuid) {
        final GamePlayer player = getPlayer(playerUuid);
        return player != null && player.isDead();
    }

    /**
     * Next-round resurrection while RUNNING: every still-downed participant
     * (including DEAD ones) is brought back and both the downed and dead
     * flags are cleared. Returns the UUIDs that actually changed state, in
     * session order, so the runtime can restore their bodies/positions.
     */
    public List<UUID> reviveAllAtRoundStart() {
        final List<UUID> revived = new ArrayList<>();
        if (phase != GamePhase.RUNNING) {
            return revived;
        }
        for (final GamePlayer player : players) {
            if (player.reviveAtRoundStart()) {
                revived.add(player.getUuid());
            }
        }
        return revived;
    }

    // ------------------------------------------------------------------
    // M4 components: power, armor, perks, Lucky Chest, Team Machine, power-ups
    // ------------------------------------------------------------------

    /**
     * Activates the map's Power Switch. Perk machines are gated on this flag
     * by the runtime; it is one-way for a session.
     */
    public PowerSwitchOutcome activatePower() {
        if (phase != GamePhase.RUNNING) {
            return PowerSwitchOutcome.NOT_RUNNING;
        }
        if (powerOn) {
            return PowerSwitchOutcome.ALREADY_ON;
        }
        powerOn = true;
        return PowerSwitchOutcome.ACTIVATED;
    }

    public boolean isPowerOn() {
        return powerOn;
    }

    /**
     * Buys the next armor tier in the strict AA ladder. There is no skipping
     * and no downgrade; a maxed player receives {@link PurchaseOutcome#MAX_TIER}.
     */
    public ArmorPurchaseResult tryBuyNextArmor(final UUID playerUuid) {
        final GamePlayer player = getPlayer(playerUuid);
        if (phase != GamePhase.RUNNING) {
            return new ArmorPurchaseResult(PurchaseOutcome.NOT_RUNNING,
                    player == null ? null : ArmorTier.next(player.getArmorTier()), 0L,
                    player == null ? 0L : player.getGold());
        }
        if (player == null) {
            return new ArmorPurchaseResult(PurchaseOutcome.UNKNOWN_PLAYER, null, 0L, 0L);
        }
        final ArmorTier next = ArmorTier.next(player.getArmorTier());
        if (next == null) {
            return new ArmorPurchaseResult(PurchaseOutcome.MAX_TIER, null, 0L, player.getGold());
        }
        if (!player.spendGold(next.getCost())) {
            return new ArmorPurchaseResult(PurchaseOutcome.INSUFFICIENT_GOLD, next,
                    next.getCost(), player.getGold());
        }
        player.setArmorTier(next);
        return new ArmorPurchaseResult(PurchaseOutcome.PURCHASED, next, next.getCost(), player.getGold());
    }

    /**
     * Buys one perk at its AA price without replacing an owned perk. Extra
     * Health is the only tiered perk: its ten tiers must be bought in order
     * and each adds +4 max HP (2 hearts; tier 1 = 24 HP, tier 10 = 60 HP).
     *
     * <p>2026-12-22 user: a player may own at most
     * {@link GamePlayer#MAX_PERKS} distinct perks (the three hotbar slots).
     * Buying a fourth returns {@link PurchaseOutcome#SLOTS_FULL} without
     * charging. The caller then lets the player pick an owned perk to replace
     * and calls {@link #tryBuyPerkReplacing(UUID, PerkType, PerkType)}.</p>
     *
     * <p>The runtime checks the machine's power requirement before calling
     * this method; this pure method handles validation, payment and the grant.</p>
     */
    public PerkPurchaseResult tryBuyPerk(final UUID playerUuid, final PerkType perk) {
        return tryBuyPerkReplacing(playerUuid, perk, null);
    }

    /**
     * Buys one perk, optionally replacing {@code replacedPerk} when the player
     * already owns {@link GamePlayer#MAX_PERKS} distinct perks.
     *
     * <p>Validation order: invalid perk ({@code INVALID}); phase
     * ({@code NOT_RUNNING}); unknown player; ULTIMATE PERK disabled by the
     * session settings ({@code DISABLED}); ULTIMATE PERK without complete
     * 4/4 diamond armour ({@code LOCKED}); maxed tiered perk
     * ({@code MAX_TIER}) / already owned non-tiered perk
     * ({@code ALREADY_OWNED}); malformed replacement request ({@code INVALID});
     * insufficient gold ({@code INSUFFICIENT_GOLD}); a full perk set with
     * {@code replacedPerk == null} ({@code SLOTS_FULL}). Only a
     * {@code PURCHASED} result charges gold. The next price for ULTIMATE PERK
     * is looked up from the live non-quit participant count; Extra Health
     * keeps its fixed ten-tier table. The replaced perk is lost completely
     * (tiered perks clear every tier) and a newly bought tiered perk starts at
     * tier 1.</p>
     */
    public PerkPurchaseResult tryBuyPerkReplacing(final UUID playerUuid, final PerkType perk,
                                                  final PerkType replacedPerk) {
        if (perk == null) {
            return new PerkPurchaseResult(PurchaseOutcome.INVALID, null, 0, 0L, 0L);
        }
        final GamePlayer player = getPlayer(playerUuid);
        final int currentTier = player == null ? 0
                : (perk.isTiered() ? player.getPerkTier(perk) : 0);
        if (phase != GamePhase.RUNNING) {
            return new PerkPurchaseResult(PurchaseOutcome.NOT_RUNNING, perk, currentTier, 0L,
                    player == null ? 0L : player.getGold());
        }
        if (player == null) {
            return new PerkPurchaseResult(PurchaseOutcome.UNKNOWN_PLAYER, perk, 0, 0L, 0L);
        }
        if (perk == PerkType.ULTIMATE && !ruleSet.options().ultimatePerk()) {
            return new PerkPurchaseResult(PurchaseOutcome.DISABLED, perk, currentTier, 0L,
                    player.getGold());
        }
        if (perk == PerkType.ULTIMATE && !player.hasFullDiamondArmor()) {
            return new PerkPurchaseResult(PurchaseOutcome.LOCKED, perk, currentTier, 0L,
                    player.getGold());
        }
        if (perk.isTiered()) {
            if (currentTier >= perk.maxTier()) {
                return new PerkPurchaseResult(PurchaseOutcome.MAX_TIER, perk, currentTier, 0L,
                        player.getGold());
            }
        } else if (player.hasPerk(perk)) {
            return new PerkPurchaseResult(PurchaseOutcome.ALREADY_OWNED, perk, 0,
                    perk.getBaseCost(), player.getGold());
        }
        final long cost = perk == PerkType.ULTIMATE
                ? UltimatePerkRules.nextTierCost(getEffectivePlayerCount(), currentTier)
                : perk.costForNextTier(currentTier);
        final boolean ownsPerk = player.hasPerk(perk);
        final boolean needsSlot = !ownsPerk
                && player.getPerks().size() >= GamePlayer.MAX_PERKS;
        if (!needsSlot && replacedPerk != null) {
            // A replacement is only meaningful when the player is at the cap.
            return new PerkPurchaseResult(PurchaseOutcome.INVALID, perk, currentTier,
                    cost, player.getGold());
        }
        if (needsSlot && replacedPerk != null
                && (replacedPerk == perk || !player.hasPerk(replacedPerk))) {
            return new PerkPurchaseResult(PurchaseOutcome.INVALID, perk, currentTier,
                    cost, player.getGold());
        }
        if (cost < 0L || player.getGold() < cost) {
            return new PerkPurchaseResult(PurchaseOutcome.INSUFFICIENT_GOLD, perk, currentTier,
                    cost, player.getGold());
        }
        final boolean useHiddenSlot = needsSlot && replacedPerk == null
                && isHiddenPerkUnlocked() && !player.hasHiddenPerk() && !perk.isTiered();
        if (needsSlot && replacedPerk == null && !useHiddenSlot) {
            // Do not charge yet: the caller shows the replacement picker and
            // only a confirmed replacement pays the new perk's price.
            return new PerkPurchaseResult(PurchaseOutcome.SLOTS_FULL, perk, currentTier,
                    cost, player.getGold());
        }
        if (!player.spendGold(cost)) {
            return new PerkPurchaseResult(PurchaseOutcome.INSUFFICIENT_GOLD, perk, currentTier,
                    cost, player.getGold());
        }
        final boolean granted = useHiddenSlot
                ? player.grantHiddenPerk(perk)
                : (needsSlot ? player.replacePerk(replacedPerk, perk) : player.grantPerk(perk));
        if (!granted) {
            // State changed between validation and grant (not possible in the
            // single-threaded core); restore the paid amount.
            player.addGold(cost);
            return new PerkPurchaseResult(PurchaseOutcome.INVALID, perk, currentTier,
                    cost, player.getGold());
        }
        final int newTier = perk.isTiered() ? player.getPerkTier(perk) : 0;
        return new PerkPurchaseResult(PurchaseOutcome.PURCHASED, perk, newTier, cost, player.getGold());
    }

    /**
     * Upgrades one held weapon form to its next tier for
     * {@link WeaponType#UPGRADE_COST} (1500 G per step). The runtime checks
     * which item is actually held and replaces it; this pure method only
     * validates the chain, charges the player and records the new owned form.
     * Gold Digger has five steps, Rainbow Rifle and Double Barrel Shotgun have
     * three, and the other AA families have one upgrade each.
     *
     * <p>On success the player's new form receives a fresh state (full
     * magazine/reserve on first creation). The old form's state is kept for
     * reference. Refusals never deduct gold or change owned states.</p>
     */
    public UpgradeResult tryUpgradeWeapon(final UUID playerUuid, final WeaponType current) {
        final GamePlayer player = getPlayer(playerUuid);
        if (current == null) {
            return new UpgradeResult(UpgradeOutcome.INVALID, null, null, 0L,
                    player == null ? 0L : player.getGold());
        }
        if (phase != GamePhase.RUNNING) {
            return new UpgradeResult(UpgradeOutcome.NOT_RUNNING, current, null, 0L,
                    player == null ? 0L : player.getGold());
        }
        if (player == null) {
            return new UpgradeResult(UpgradeOutcome.UNKNOWN_PLAYER, current, null, 0L, 0L);
        }
        final WeaponType next = current.nextUpgrade();
        if (next == null) {
            final UpgradeOutcome outcome = current.getUpgradeLevel() > 0
                    ? UpgradeOutcome.MAX_TIER : UpgradeOutcome.NOT_UPGRADABLE;
            return new UpgradeResult(outcome, current, null, 0L, player.getGold());
        }
        final long cost = current.getUpgradeCost();
        if (!player.spendGold(cost)) {
            return new UpgradeResult(UpgradeOutcome.INSUFFICIENT_GOLD, current, null, cost,
                    player.getGold());
        }
        player.upgradeWeapon(current);
        return new UpgradeResult(UpgradeOutcome.UPGRADED, current, next, cost, player.getGold());
    }

    /**
     * Attempts to Overclock a max-tier Ultimate weapon (+1 tier up to III).
     * When {@code freeDebug} is false, requires {@link #isOverclockUnlocked()}
     * (AA RIP R106+) and charges 10,000 / 20,000 / 35,000 G.
     */
    public OverclockResult tryOverclockWeapon(final UUID playerUuid, final WeaponType held,
                                              final boolean freeDebug) {
        return tryOverclockWeapon(playerUuid, -1, held, freeDebug);
    }

    public OverclockResult tryOverclockWeapon(final UUID playerUuid, final int slot,
                                              final WeaponType held, final boolean freeDebug) {
        final GamePlayer player = getPlayer(playerUuid);
        if (held == null) {
            return new OverclockResult(OverclockOutcome.INVALID, null, 0, 0L,
                    player == null ? 0L : player.getGold());
        }
        if (phase != GamePhase.RUNNING) {
            return new OverclockResult(OverclockOutcome.NOT_RUNNING, held, 0, 0L,
                    player == null ? 0L : player.getGold());
        }
        if (player == null) {
            return new OverclockResult(OverclockOutcome.UNKNOWN_PLAYER, held, 0, 0L, 0L);
        }
        if (!freeDebug && !isOverclockUnlocked()) {
            return new OverclockResult(OverclockOutcome.LOCKED_BEFORE_R106, held, 0, 0L, player.getGold());
        }
        if (held.nextUpgrade() != null || held.getUpgradeLevel() <= 0) {
            return new OverclockResult(OverclockOutcome.NOT_MAX_ULTIMATE, held, 0, 0L, player.getGold());
        }
        final WeaponState state = slot >= 0 ? player.getWeaponForSlot(slot, held) : player.getWeapon(held);
        if (state == null) {
            return new OverclockResult(OverclockOutcome.INVALID, held, 0, 0L, player.getGold());
        }
        final int currentLevel = state.getOverclockLevel();
        if (currentLevel >= WeaponState.MAX_OVERCLOCK_LEVEL) {
            return new OverclockResult(OverclockOutcome.MAX_OVERCLOCK, held, currentLevel, 0L, player.getGold());
        }
        final long cost = freeDebug ? 0L : WeaponState.overclockCostForNextLevel(currentLevel);
        if (cost > 0L && !player.spendGold(cost)) {
            return new OverclockResult(OverclockOutcome.INSUFFICIENT_GOLD, held, currentLevel, cost, player.getGold());
        }
        final int nextLevel = currentLevel + 1;
        state.setOverclockLevel(nextLevel);
        return new OverclockResult(OverclockOutcome.OVERCLOCKED, held, nextLevel, cost, player.getGold());
    }

    /**
     * Price of one Lucky Chest use at {@code now}: the configured base price,
     * or 100 G (or the base if cheaper) while Shopping Spree is active.
     */
    public long getLuckyChestCost(final long baseCost, final long now) {
        if (baseCost < 0L) {
            return baseCost;
        }
        return isPowerUpActive(PowerUpType.SHOPPING_SPREE, now)
                ? Math.min(baseCost, 100L) : baseCost;
    }

    /**
     * Pays for one Lucky Chest roll and consumes one of that chest's uses.
     * {@code maxUses == 0} marks an unlimited chest (the official AA Lucky
     * Chest): the use cap is not applied, {@link LuckyChestOutcome#EMPTY} can
     * never happen, and {@code usesRemaining} is reported as
     * {@link #LUCKY_CHEST_UNLIMITED_USES}; the open count is still tracked for
     * status/tests. Finite chests ({@code maxUses > 0}) keep the original
     * behaviour. A negative {@code maxUses} is {@link LuckyChestOutcome#INVALID}.
     * The caller selects and grants the actual reward after this succeeds.
     */
    public LuckyChestResult tryOpenLuckyChest(final String chestId, final long cost,
                                              final int maxUses, final UUID playerUuid,
                                              final long now) {
        final GamePlayer player = getPlayer(playerUuid);
        final long gold = player == null ? 0L : player.getGold();
        if (chestId == null || chestId.isBlank() || cost < 0L || maxUses < 0) {
            return new LuckyChestResult(LuckyChestOutcome.INVALID, cost, 0,
                    gold);
        }
        final boolean unlimited = maxUses == 0;
        if (phase != GamePhase.RUNNING) {
            return new LuckyChestResult(LuckyChestOutcome.NOT_RUNNING, cost,
                    unlimited ? LUCKY_CHEST_UNLIMITED_USES
                            : Math.max(0, maxUses - getLuckyChestUses(chestId)),
                    gold);
        }
        if (player == null) {
            return new LuckyChestResult(LuckyChestOutcome.UNKNOWN_PLAYER, cost, 0, 0L);
        }
        final int used = getLuckyChestUses(chestId);
        if (!unlimited && used >= maxUses) {
            return new LuckyChestResult(LuckyChestOutcome.EMPTY, cost, 0, player.getGold());
        }
        if (!player.spendGold(cost)) {
            return new LuckyChestResult(LuckyChestOutcome.INSUFFICIENT_GOLD, cost,
                    unlimited ? LUCKY_CHEST_UNLIMITED_USES : maxUses - used, player.getGold());
        }
        luckyChestUses.put(chestId, used + 1);
        return new LuckyChestResult(LuckyChestOutcome.OPENED, cost,
                unlimited ? LUCKY_CHEST_UNLIMITED_USES : maxUses - used - 1,
                player.getGold());
    }

    public int getLuckyChestUses(final String chestId) {
        return chestId == null ? 0 : luckyChestUses.getOrDefault(chestId, 0);
    }

    /**
     * Buys one base weapon for a fixed price (the Park Entrance Rifle / Shotgun
     * shops, 500 G each). The runtime owns the Bukkit side (checking whether
     * the player already owns the family, finding a free gun slot and placing
     * the item); this pure method validates the arguments, charges the payer
     * and creates the weapon state on success so the first shot starts from a
     * full magazine/reserve. If this player previously upgraded the family,
     * {@link GamePlayer#formForAcquisition(WeaponType)} restores its remembered
     * highest form instead of the base form. Refusals never deduct gold or
     * create state.
     */
    public WeaponPurchaseResult tryBuyWeapon(final UUID playerUuid, final WeaponType weapon,
                                             final long cost) {
        final GamePlayer player = getPlayer(playerUuid);
        final long gold = player == null ? 0L : player.getGold();
        if (!WeaponShopRules.isShopWeapon(weapon) || cost < 0L) {
            return new WeaponPurchaseResult(PurchaseOutcome.INVALID, weapon, null, cost, gold);
        }
        if (phase != GamePhase.RUNNING) {
            return new WeaponPurchaseResult(PurchaseOutcome.NOT_RUNNING, weapon, null, cost, gold);
        }
        if (player == null) {
            return new WeaponPurchaseResult(PurchaseOutcome.UNKNOWN_PLAYER, weapon, null, cost, 0L);
        }
        if (!player.spendGold(cost)) {
            return new WeaponPurchaseResult(PurchaseOutcome.INSUFFICIENT_GOLD, weapon, null, cost,
                    player.getGold());
        }
        final WeaponType granted = player.formForAcquisition(weapon);
        player.getWeapon(granted);
        player.rememberWeaponForm(granted);
        return new WeaponPurchaseResult(PurchaseOutcome.PURCHASED, weapon, granted, cost,
                player.getGold());
    }

    /**
     * Applies a power-up while RUNNING. Timed types set/refresh a deadline;
     * instant types apply their team-wide effect here. Bonus Gold can only be
     * applied once per session. The returned {@code goldPerPlayer} is the
     * amount added to each player by Carpenter (200) or Bonus Gold (500), else 0.
     */
    public PowerUpResult activatePowerUp(final PowerUpType type, final long now) {
        if (type == null) {
            return new PowerUpResult(PowerUpOutcome.INVALID, null, 0L);
        }
        if (phase != GamePhase.RUNNING) {
            return new PowerUpResult(PowerUpOutcome.NOT_RUNNING, type, 0L);
        }
        if (type.isTimed()) {
            powerUpDeadlines.put(type, safeAdd(now, type.getDurationMillis()));
            return new PowerUpResult(PowerUpOutcome.ACTIVATED, type, 0L);
        }
        switch (type) {
            case MAX_AMMO -> {
                refillAllAmmo();
                return new PowerUpResult(PowerUpOutcome.ACTIVATED, type, 0L);
            }
            case CARPENTER -> {
                // 2026-12-19 feedback: Double Gold must double EVERY gold source,
                // including Carpenter and Bonus Gold, not only kills/hits/repairs.
                final long amount = GameRules.applyPercent(200L, effectiveGoldMultiplierPercent(now));
                windowBrokenBoards.clear();
                addGoldToAll(amount);
                return new PowerUpResult(PowerUpOutcome.ACTIVATED, type, amount);
            }
            case BONUS_GOLD -> {
                if (bonusGoldUsed) {
                    return new PowerUpResult(PowerUpOutcome.ALREADY_USED, type, 0L);
                }
                final long amount = GameRules.applyPercent(500L, effectiveGoldMultiplierPercent(now));
                bonusGoldUsed = true;
                addGoldToAll(amount);
                return new PowerUpResult(PowerUpOutcome.ACTIVATED, type, amount);
            }
            default -> {
                return new PowerUpResult(PowerUpOutcome.INVALID, type, 0L);
            }
        }
    }

    /**
     * Removes timed power-ups whose deadline has been reached and returns
     * those that just expired, in activation order. Safe to call at any time.
     */
    public List<PowerUpType> expirePowerUps(final long now) {
        final List<PowerUpType> expired = new ArrayList<>();
        final Iterator<Map.Entry<PowerUpType, Long>> iterator = powerUpDeadlines.entrySet().iterator();
        while (iterator.hasNext()) {
            final Map.Entry<PowerUpType, Long> entry = iterator.next();
            if (entry.getValue() <= now) {
                expired.add(entry.getKey());
                iterator.remove();
            }
        }
        return expired;
    }

    public boolean isPowerUpActive(final PowerUpType type, final long now) {
        if (type == null) {
            return false;
        }
        final Long deadline = powerUpDeadlines.get(type);
        return deadline != null && now < deadline;
    }

    public long getPowerUpRemainingMillis(final PowerUpType type, final long now) {
        if (!isPowerUpActive(type, now)) {
            return 0L;
        }
        return powerUpDeadlines.get(type) - now;
    }

    public long getPowerUpDeadlineMillis(final PowerUpType type) {
        return type == null ? 0L : powerUpDeadlines.getOrDefault(type, 0L);
    }

    public boolean hasUsedBonusGold() {
        return bonusGoldUsed;
    }

    /**
     * Buys and resolves a Team Machine service. Ammo Supply refills every
     * firearm of every player; Full Revive revives all downed (not DEAD)
     * players, clears every revived player's perks / Extra Health tiers
     * (task-41) and returns their UUIDs; Dragon's Wrath charges 3000 + 1000
     * per previous use and increments the counter (the runtime kills zombies
     * in range).
     */
    public TeamServiceResult tryUseTeamService(final UUID playerUuid, final TeamService service) {
        final GamePlayer player = getPlayer(playerUuid);
        if (service == null) {
            return new TeamServiceResult(TeamServiceOutcome.INVALID, null, 0L,
                    player == null ? 0L : player.getGold(), List.of());
        }
        if (phase != GamePhase.RUNNING) {
            return new TeamServiceResult(TeamServiceOutcome.NOT_RUNNING, service, 0L,
                    player == null ? 0L : player.getGold(), List.of());
        }
        if (player == null) {
            return new TeamServiceResult(TeamServiceOutcome.UNKNOWN_PLAYER, service, 0L, 0L, List.of());
        }
        final long cost = service == TeamService.DRAGONS_WRATH
                ? getDragonsWrathCost() : service.getBaseCost();
        if (service == TeamService.FULL_REVIVE && !hasDownedPlayer()) {
            return new TeamServiceResult(TeamServiceOutcome.NOTHING_TO_DO, service, cost,
                    player.getGold(), List.of());
        }
        if (!player.spendGold(cost)) {
            return new TeamServiceResult(TeamServiceOutcome.INSUFFICIENT_GOLD, service, cost,
                    player.getGold(), List.of());
        }
        final List<UUID> revived = new ArrayList<>();
        switch (service) {
            case AMMO_SUPPLY -> refillAllAmmo();
            case FULL_REVIVE -> {
                for (final GamePlayer member : players) {
                    if (member.revive()) {
                        // A Team Machine Full Revive is a "clean" revive: it
                        // wipes ordinary perks and Extra Health, but the
                        // ULTIMATE PERK is exempt and survives every death.
                        member.clearPerksOnDeath();
                        revived.add(member.getUuid());
                    }
                }
            }
            case DRAGONS_WRATH -> dragonsWrathUses++;
        }
        if (service == TeamService.FULL_REVIVE && !revived.isEmpty()) {
            player.recordRevivedPlayers(revived.size());
        }
        return new TeamServiceResult(TeamServiceOutcome.SUCCESS, service, cost, player.getGold(), revived);
    }

    /** Current Dragon's Wrath price: 3000, then +1000 after every use. */
    public long getDragonsWrathCost() {
        return TeamService.DRAGONS_WRATH.getBaseCost() + 1_000L * (long) dragonsWrathUses;
    }

    public int getDragonsWrathUses() {
        return dragonsWrathUses;
    }

    /** Restores persisted session-level state after {@link #markRunning()} (used by /zb continue). */
    public void restoreSavedState(final long savedStartedAtMillis, final long savedGoldMultiplierPercent,
                                  final boolean savedPowerOn, final boolean savedBonusGoldUsed,
                                  final int savedDragonsWrathUses, final Collection<String> savedOpenedDoors,
                                  final Map<String, Integer> savedWindowBrokenBoards,
                                  final Map<String, Integer> savedLuckyChestUses,
                                  final Map<PowerUpType, Long> savedPowerUpRemainingMillis,
                                  final long now) {
        if (savedStartedAtMillis > 0L) {
            this.startedAtMillis = savedStartedAtMillis;
        }
        if (savedGoldMultiplierPercent >= 0L) {
            this.goldMultiplierPercent = savedGoldMultiplierPercent;
        }
        this.powerOn = savedPowerOn;
        this.bonusGoldUsed = savedBonusGoldUsed;
        this.dragonsWrathUses = Math.max(0, savedDragonsWrathUses);
        this.openedDoors.clear();
        if (savedOpenedDoors != null) {
            for (final String doorId : savedOpenedDoors) {
                if (doorId != null && !doorId.isBlank()) {
                    this.openedDoors.add(doorId);
                }
            }
        }
        this.windowBrokenBoards.clear();
        if (savedWindowBrokenBoards != null) {
            for (final Map.Entry<String, Integer> entry : savedWindowBrokenBoards.entrySet()) {
                if (entry.getKey() != null && entry.getValue() != null && entry.getValue() > 0) {
                    this.windowBrokenBoards.put(entry.getKey(), entry.getValue());
                }
            }
        }
        this.luckyChestUses.clear();
        if (savedLuckyChestUses != null) {
            for (final Map.Entry<String, Integer> entry : savedLuckyChestUses.entrySet()) {
                if (entry.getKey() != null && entry.getValue() != null && entry.getValue() > 0) {
                    this.luckyChestUses.put(entry.getKey(), entry.getValue());
                }
            }
        }
        this.powerUpDeadlines.clear();
        if (savedPowerUpRemainingMillis != null) {
            for (final Map.Entry<PowerUpType, Long> entry : savedPowerUpRemainingMillis.entrySet()) {
                if (entry.getKey() != null && entry.getKey().isTimed()
                        && entry.getValue() != null && entry.getValue() > 0L) {
                    this.powerUpDeadlines.put(entry.getKey(), safeAdd(now, entry.getValue()));
                }
            }
        }
    }

    /** Returns an unmodifiable snapshot of lucky-chest use counts (for /zb pause persistence). */
    public Map<String, Integer> getLuckyChestUsesSnapshot() {
        return Collections.unmodifiableMap(new LinkedHashMap<>(luckyChestUses));
    }

    /** Returns an unmodifiable snapshot of broken window board counts (for /zb pause persistence). */
    public Map<String, Integer> getWindowBrokenBoardsSnapshot() {
        return Collections.unmodifiableMap(new LinkedHashMap<>(windowBrokenBoards));
    }

    private boolean hasDownedPlayer() {
        for (final GamePlayer player : players) {
            // DEAD players (window expired) cannot be revived by the Team
            // Machine; only still-revivable downed teammates count.
            if (player.isDowned() && !player.isDead()) {
                return true;
            }
        }
        return false;
    }

    private void refillAllAmmo() {
        for (final GamePlayer player : players) {
            // Refill only weapon states the player actually owns; asking for
            // every enum value would lazily create all 27 catalog forms.
            for (final io.github.zombiesaa.core.session.WeaponState state : player.getOwnedWeaponStates()) {
                if (!state.isInfiniteAmmo()) {
                    state.refill();
                }
            }
        }
    }

    /**
     * 2026-12-20 endgame G-01 (R102 reward): the defeat of the paper-holding
     * Old One refills every participant's owned weapons to full — exactly the
     * Max Ammo / Ammo Supply refill ({@link #refillAllAmmo()}: magazine +
     * reserve of every non-infinite owned form, including downed teammates so
     * they come back loaded). No gold is involved. Only RUNNING sessions
     * refill; otherwise nothing changes and 0 is returned. The runtime
     * broadcasts its own {@code Ammo refilled!} line.
     *
     * @return number of participants whose ammo was refilled (0 when not RUNNING)
     */
    public int refillAllAmmoForEndgame() {
        if (phase != GamePhase.RUNNING) {
            return 0;
        }
        refillAllAmmo();
        return players.size();
    }

    private void addGoldToAll(final long amount) {
        for (final GamePlayer player : players) {
            player.addGold(amount);
        }
    }

    private static long safeAdd(final long now, final long duration) {
        if (duration > 0L && now > Long.MAX_VALUE - duration) {
            return Long.MAX_VALUE;
        }
        return now + duration;
    }

    // ------------------------------------------------------------------
    // Lucky Chest RNG & Global Luck state (session-wide)
    // ------------------------------------------------------------------

    /** Session-wide admin Luck bonus/penalty in [-100, 100] (modified via /zbgui). */
    private int globalLuckyChestLuck;
    /** Session-wide admin-forced next Lucky Chest reward (applies to the very next roll by any player). */
    private LuckyReward forcedNextLuckyReward;
    /** Pre-rolled natural next Lucky Chest reward (shown by /zb debug when no override is set). */
    private LuckyReward queuedNextLuckyReward;

    public int getGlobalLuckyChestLuck() {
        return globalLuckyChestLuck;
    }

    public void setGlobalLuckyChestLuck(final int luck) {
        this.globalLuckyChestLuck = Math.max(-100, Math.min(100, luck));
    }

    public void addGlobalLuckyChestLuck(final int delta) {
        setGlobalLuckyChestLuck(this.globalLuckyChestLuck + delta);
    }

    public LuckyReward getForcedNextLuckyReward() {
        return forcedNextLuckyReward;
    }

    public void setForcedNextLuckyReward(final LuckyReward reward) {
        this.forcedNextLuckyReward = reward;
    }

    public LuckyReward getQueuedNextLuckyReward() {
        return queuedNextLuckyReward;
    }

    public void setQueuedNextLuckyReward(final LuckyReward reward) {
        this.queuedNextLuckyReward = reward;
    }
}
