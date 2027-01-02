package io.github.zombiesaa.map;

import io.github.zombiesaa.core.map.AreaDefinition;
import io.github.zombiesaa.core.map.MapKind;
import io.github.zombiesaa.core.map.StartArea;
import io.github.zombiesaa.core.map.ZombieStatOverride;
import io.github.zombiesaa.core.session.GameDifficulty;

import java.util.ArrayList;
import java.util.Collections;
import java.util.EnumMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;

/**
 * Parsed, immutable runtime view of one {@code maps/<id>.yml} file.
 *
 * <p>P1 adds the multi-map data model (R1-01/R1-02): {@link #kind()},
 * {@link #areas()}, {@link #startAreas()}, per-difficulty round tables
 * ({@link #roundsByDifficulty()}), zombie stat overrides
 * ({@link #zombieStats()}) and zombie appearance overrides
 * ({@link #zombieSkins()}). The old constructor signatures and the old
 * no-difficulty round accessors remain for source/test compatibility and keep
 * their historical AA semantics (the base {@code rounds} table).</p>
 *
 * <p><b>Difficulty tables.</b> {@link #roundsByDifficulty()} is the effective
 * table map for all three {@link GameDifficulty} tiers. A tier that was
 * explicitly configured in {@code rounds-by-difficulty:} keeps its own table;
 * any tier that was not declared falls back to the base {@code rounds} list
 * (that is how AA's single R1–R105 table applies to EZ/NORMAL/RIP unchanged).
 * Runtime code must call {@link #round(int, GameDifficulty)},
 * {@link #maxRound(GameDifficulty)}, {@link #orderedRounds(GameDifficulty)} or
 * {@link #rounds(GameDifficulty)} with {@code session.getDifficulty()}; the
 * no-arg {@link #round(int)} / {@link #maxRound()} / {@link #rounds()} /
 * {@link #orderedRounds()} always read the base table.</p>
 *
 * <p><b>Areas.</b> {@link #areaAt(double, double)} implements the legacy
 * {@link AARegions} algorithm verbatim: floor the world position to block
 * coordinates, scan {@link #areas()} in YAML order, return the first area whose
 * inclusive bounding box contains the block (side rooms are listed before Park
 * Entrance so the door-side overlap resolves to Park Entrance), and when no
 * area contains the block return the area whose centre is nearest by squared
 * distance (ties keep the earlier YAML entry). An empty {@code areas} list
 * returns {@link Optional#empty()}. {@link #areaNameAt(double, double, String)}
 * returns the matched area's localised display name; for legacy maps without
 * areas it falls back to {@link AARegions#areaAt(double, double, String)} for
 * AA (and legacy-constructor UNKNOWN-kind maps) and to {@code ""} for other
 * kinds.</p>
 */
public final class MapDefinition {
    private final String id;
    private final String displayName;
    private final String world;
    private final SpawnPos spawn;
    private final boolean spawnConfirmed;
    private final String spawnNote;
    private final int maxPlayers;
    private final List<DoorDefinition> doors;
    private final List<WindowDefinition> windows;
    private final List<SpawnPointDefinition> spawnPoints;
    private final List<RoundDefinition> rounds;
    private final List<ComponentDefinition> components;
    private final List<String> luckyChestPool;
    /** 3 fixed "street" spawn points for Giant-type bosses (tofix3 + user POV 17:2x). */
    private final List<SpawnPos> giantSpawnPoints;
    /** Fixed ring points for Ghasts (street spawn, upside down, stationary; user analysis 18:0x). */
    private final List<SpawnPos> ghastSpawnPoints;
    private final MapKind kind;
    private final List<AreaDefinition> areas;
    private final List<StartArea> startAreas;
    /** Effective round tables for EZ/NORMAL/RIP (base rounds fill undeclared tiers). */
    private final Map<GameDifficulty, List<RoundDefinition>> roundsByDifficulty;
    /** Pre-built AA RIP Extended R1-R135 round table (used when RIP_EXTENDED_ROUNDS option is ON). */
    private final List<RoundDefinition> ripExtendedRounds;
    private final Map<String, ZombieStatOverride> zombieStats;
    private final Map<GameDifficulty, Map<String, ZombieStatOverride>> zombieStatsByDifficulty;
    private final Map<String, String> zombieSkins;

    // ------------------------------------------------------------ legacy ctors
    // The four historical signatures are kept byte-for-byte compatible for
    // existing callers/tests. They infer kind from the id (AA for "aa"), use no
    // areas/start-areas/difficulty overrides/zombie overrides, and keep the
    // historical default AA lucky-chest pool in the first constructor.

    public MapDefinition(final String id, final String displayName, final String world,
                         final SpawnPos spawn, final boolean spawnConfirmed, final String spawnNote,
                         final int maxPlayers, final List<DoorDefinition> doors,
                         final List<WindowDefinition> windows,
                         final List<SpawnPointDefinition> spawnPoints,
                         final List<RoundDefinition> rounds) {
        this(id, displayName, world, spawn, spawnConfirmed, spawnNote, maxPlayers, doors,
                windows, spawnPoints, rounds, List.of(),
                List.of("skill:heal", "skill:lightning_rod",
                        "weapon:flamethrower", "weapon:gold_digger", "weapon:puncher", "weapon:zapper",
                        "weapon:rainbow_rifle", "weapon:double_barrel_shotgun"));
    }

    public MapDefinition(final String id, final String displayName, final String world,
                         final SpawnPos spawn, final boolean spawnConfirmed, final String spawnNote,
                         final int maxPlayers, final List<DoorDefinition> doors,
                         final List<WindowDefinition> windows,
                         final List<SpawnPointDefinition> spawnPoints,
                         final List<RoundDefinition> rounds,
                         final List<ComponentDefinition> components,
                         final List<String> luckyChestPool) {
        this(id, displayName, world, spawn, spawnConfirmed, spawnNote, maxPlayers, doors,
                windows, spawnPoints, rounds, components, luckyChestPool, List.of());
    }

    public MapDefinition(final String id, final String displayName, final String world,
                         final SpawnPos spawn, final boolean spawnConfirmed, final String spawnNote,
                         final int maxPlayers, final List<DoorDefinition> doors,
                         final List<WindowDefinition> windows,
                         final List<SpawnPointDefinition> spawnPoints,
                         final List<RoundDefinition> rounds,
                         final List<ComponentDefinition> components,
                         final List<String> luckyChestPool,
                         final List<SpawnPos> giantSpawnPoints) {
        this(id, displayName, world, spawn, spawnConfirmed, spawnNote, maxPlayers, doors, windows,
                spawnPoints, rounds, components, luckyChestPool, giantSpawnPoints, List.of());
    }

    public MapDefinition(final String id, final String displayName, final String world,
                         final SpawnPos spawn, final boolean spawnConfirmed, final String spawnNote,
                         final int maxPlayers, final List<DoorDefinition> doors,
                         final List<WindowDefinition> windows,
                         final List<SpawnPointDefinition> spawnPoints,
                         final List<RoundDefinition> rounds,
                         final List<ComponentDefinition> components,
                         final List<String> luckyChestPool,
                         final List<SpawnPos> giantSpawnPoints,
                         final List<SpawnPos> ghastSpawnPoints) {
        this(id, displayName, world, spawn, spawnConfirmed, spawnNote, maxPlayers, doors, windows,
                spawnPoints, rounds, components, luckyChestPool, giantSpawnPoints, ghastSpawnPoints,
                MapKind.fromMapId(id), List.of(), List.of(), Map.of(), Map.of(), Map.of());
    }

    // -------------------------------------------------------------- full ctor

    /**
     * Full P1 constructor. {@code roundsByDifficulty} holds the explicitly
     * declared tier tables (missing tiers fall back to {@code rounds}); all
     * collections/maps are defensively copied. {@code kind == null} infers the
     * kind from {@code id} via {@link MapKind#fromMapId(String)}.
     */
    public MapDefinition(final String id, final String displayName, final String world,
                         final SpawnPos spawn, final boolean spawnConfirmed, final String spawnNote,
                         final int maxPlayers, final List<DoorDefinition> doors,
                         final List<WindowDefinition> windows,
                         final List<SpawnPointDefinition> spawnPoints,
                         final List<RoundDefinition> rounds,
                         final List<ComponentDefinition> components,
                         final List<String> luckyChestPool,
                         final List<SpawnPos> giantSpawnPoints,
                         final List<SpawnPos> ghastSpawnPoints,
                         final MapKind kind,
                         final List<AreaDefinition> areas,
                         final List<StartArea> startAreas,
                         final Map<GameDifficulty, List<RoundDefinition>> roundsByDifficulty,
                          final Map<String, ZombieStatOverride> zombieStats,
                          final Map<String, String> zombieSkins) {
        this(id, displayName, world, spawn, spawnConfirmed, spawnNote, maxPlayers, doors, windows,
                spawnPoints, rounds, components, luckyChestPool, giantSpawnPoints, ghastSpawnPoints,
                kind, areas, startAreas, roundsByDifficulty, zombieStats, Map.of(), zombieSkins);
    }

    /** P7 R7-02 full constructor with optional difficulty-scoped {@code zombie-stats} overrides. */
    public MapDefinition(final String id, final String displayName, final String world,
                         final SpawnPos spawn, final boolean spawnConfirmed, final String spawnNote,
                         final int maxPlayers, final List<DoorDefinition> doors,
                         final List<WindowDefinition> windows,
                         final List<SpawnPointDefinition> spawnPoints,
                         final List<RoundDefinition> rounds,
                         final List<ComponentDefinition> components,
                         final List<String> luckyChestPool,
                         final List<SpawnPos> giantSpawnPoints,
                         final List<SpawnPos> ghastSpawnPoints,
                         final MapKind kind,
                         final List<AreaDefinition> areas,
                         final List<StartArea> startAreas,
                         final Map<GameDifficulty, List<RoundDefinition>> roundsByDifficulty,
                         final Map<String, ZombieStatOverride> zombieStats,
                         final Map<GameDifficulty, Map<String, ZombieStatOverride>> zombieStatsByDifficulty,
                         final Map<String, String> zombieSkins) {
        if (id == null || id.isBlank()) {
            throw new IllegalArgumentException("map id must not be blank");
        }
        this.id = id;
        this.displayName = displayName == null || displayName.isBlank() ? id : displayName;
        this.world = world == null ? "" : world;
        if (spawn == null) {
            throw new IllegalArgumentException("map '" + id + "' has no spawn");
        }
        this.spawn = spawn;
        this.spawnConfirmed = spawnConfirmed;
        this.spawnNote = spawnNote == null ? "" : spawnNote;
        this.maxPlayers = Math.max(1, Math.min(4, maxPlayers));
        this.doors = List.copyOf(doors == null ? List.of() : doors);
        this.windows = List.copyOf(windows == null ? List.of() : windows);
        this.spawnPoints = List.copyOf(spawnPoints == null ? List.of() : spawnPoints);
        this.rounds = copyRounds(rounds, "rounds");
        this.components = List.copyOf(components == null ? List.of() : components);
        this.luckyChestPool = List.copyOf(luckyChestPool == null ? List.of() : luckyChestPool);
        this.giantSpawnPoints = List.copyOf(giantSpawnPoints == null ? List.of() : giantSpawnPoints);
        this.ghastSpawnPoints = List.copyOf(ghastSpawnPoints == null ? List.of() : ghastSpawnPoints);
        this.kind = kind == null ? MapKind.fromMapId(id) : kind;
        this.areas = copyAreas(areas);
        this.startAreas = List.copyOf(startAreas == null ? List.of() : startAreas);

        final EnumMap<GameDifficulty, List<RoundDefinition>> effective =
                new EnumMap<>(GameDifficulty.class);
        for (final GameDifficulty difficulty : GameDifficulty.values()) {
            final List<RoundDefinition> declared = roundsByDifficulty == null
                    ? null : roundsByDifficulty.get(difficulty);
            if (declared != null) {
                effective.put(difficulty, copyRounds(declared, "rounds-by-difficulty." + difficulty.getId()));
            } else {
                effective.put(difficulty, this.rounds);
            }
        }
        this.roundsByDifficulty = Collections.unmodifiableMap(effective);
        this.ripExtendedRounds = (this.kind == MapKind.AA && !this.rounds.isEmpty() && maxRoundOf(this.rounds) >= 60)
                ? RipExtendedRoundTable.build(this.rounds)
                : effective.get(GameDifficulty.RIP);

        final Map<String, ZombieStatOverride> stats = new LinkedHashMap<>();
        if (zombieStats != null) {
            for (final Map.Entry<String, ZombieStatOverride> entry : zombieStats.entrySet()) {
                if (entry.getValue() == null) {
                    throw new IllegalArgumentException("zombie-stats contains a null override for '"
                            + entry.getKey() + "'");
                }
                final ZombieStatOverride stat = entry.getValue();
                final String key = normalizeKind(entry.getKey() == null ? stat.kindId() : entry.getKey());
                if (stats.put(key, stat) != null) {
                    throw new IllegalArgumentException("zombie-stats has duplicate kind '" + key + "'");
                }
            }
        }
        this.zombieStats = Collections.unmodifiableMap(stats);

        final Map<GameDifficulty, Map<String, ZombieStatOverride>> scoped = new EnumMap<>(GameDifficulty.class);
        if (zombieStatsByDifficulty != null) {
            for (final Map.Entry<GameDifficulty, Map<String, ZombieStatOverride>> entry : zombieStatsByDifficulty.entrySet()) {
                if (entry.getKey() == null) {
                    throw new IllegalArgumentException("zombie-stats difficulty key must not be null");
                }
                final Map<String, ZombieStatOverride> inner = new LinkedHashMap<>();
                if (entry.getValue() != null) {
                    for (final Map.Entry<String, ZombieStatOverride> sub : entry.getValue().entrySet()) {
                        if (sub.getValue() == null) {
                            throw new IllegalArgumentException("zombie-stats contains a null override for '"
                                    + sub.getKey() + "'");
                        }
                        final String key = normalizeKind(sub.getKey() == null ? sub.getValue().kindId() : sub.getKey());
                        if (inner.put(key, sub.getValue()) != null) {
                            throw new IllegalArgumentException("zombie-stats has duplicate kind '" + key
                                    + "' for difficulty " + entry.getKey().getId());
                        }
                    }
                }
                scoped.put(entry.getKey(), Collections.unmodifiableMap(inner));
            }
        }
        this.zombieStatsByDifficulty = Collections.unmodifiableMap(scoped);

        final Map<String, String> skins = new LinkedHashMap<>();
        if (zombieSkins != null) {
            for (final Map.Entry<String, String> entry : zombieSkins.entrySet()) {
                final String key = normalizeKind(entry.getKey());
                final String value = entry.getValue() == null ? "" : entry.getValue().trim();
                if (value.isEmpty()) {
                    throw new IllegalArgumentException("zombie-skins '" + key + "' must not be blank");
                }
                if (skins.put(key, value) != null) {
                    throw new IllegalArgumentException("zombie-skins has duplicate kind '" + key + "'");
                }
            }
        }
        this.zombieSkins = Collections.unmodifiableMap(skins);
    }

    private static List<RoundDefinition> copyRounds(final List<RoundDefinition> source, final String where) {
        if (source == null) {
            return List.of();
        }
        final List<RoundDefinition> copy = new ArrayList<>(source.size());
        for (final RoundDefinition round : source) {
            if (round == null) {
                throw new IllegalArgumentException(where + " contains a null round");
            }
            copy.add(round);
        }
        return List.copyOf(copy);
    }

    private static List<AreaDefinition> copyAreas(final List<AreaDefinition> source) {
        if (source == null) {
            return List.of();
        }
        final List<AreaDefinition> copy = new ArrayList<>(source.size());
        for (final AreaDefinition area : source) {
            if (area == null) {
                throw new IllegalArgumentException("areas contains a null area");
            }
            copy.add(area);
        }
        return List.copyOf(copy);
    }

    private static String normalizeKind(final String raw) {
        return raw == null ? "" : raw.trim().toLowerCase(Locale.ROOT).replace('-', '_').replace(' ', '_');
    }

    // ------------------------------------------------------------ core getters

    public String id() {
        return id;
    }

    public String displayName() {
        return displayName;
    }

    public String world() {
        return world;
    }

    public SpawnPos spawn() {
        return spawn;
    }

    public boolean spawnConfirmed() {
        return spawnConfirmed;
    }

    public String spawnNote() {
        return spawnNote;
    }

    public int maxPlayers() {
        return maxPlayers;
    }

    public List<DoorDefinition> doors() {
        return doors;
    }

    public List<WindowDefinition> windows() {
        return windows;
    }

    public List<SpawnPointDefinition> spawnPoints() {
        return spawnPoints;
    }

    /**
     * Base round table, in YAML order. This is the AA-compatible historical
     * view; for the table that applies to a given difficulty use
     * {@link #rounds(GameDifficulty)}.
     */
    public List<RoundDefinition> rounds() {
        return rounds;
    }

    /** M4 machine/switch trigger definitions, in YAML order. */
    public List<ComponentDefinition> components() {
        return components;
    }

    /** Lucky Chest reward tokens ({@code weapon:<id>} / {@code skill:<id>}). */
    public List<String> luckyChestPool() {
        return luckyChestPool;
    }

    /** Fixed Giant "street" spawn points (empty = giants use the normal window spawn points). */
    public List<SpawnPos> giantSpawnPoints() {
        return giantSpawnPoints;
    }

    /** Fixed Ghast ring points (empty = ghasts use the normal window spawn points). */
    public List<SpawnPos> ghastSpawnPoints() {
        return ghastSpawnPoints;
    }

    /** Map kind (AA/DE/BB/PR; UNKNOWN only for legacy-constructed unknown ids). */
    public MapKind kind() {
        return kind;
    }

    /** Configured areas in YAML order (the order that decides overlap resolution). */
    public List<AreaDefinition> areas() {
        return areas;
    }

    /** Configured always-active start areas; empty means the legacy {@code park_entrance} default. */
    public List<StartArea> startAreas() {
        return startAreas;
    }

    /** Effective round tables for all three difficulties (base rounds fill undeclared tiers). */
    public Map<GameDifficulty, List<RoundDefinition>> roundsByDifficulty() {
        return roundsByDifficulty;
    }

    /** Zombie stat overrides keyed by lower-case {@code ZombieKind} id. */
    public Map<String, ZombieStatOverride> zombieStats() {
        return zombieStats;
    }

    /** Difficulty-scoped stat overrides (from {@code zombie-stats} entries with {@code difficulty:}). */
    public Map<GameDifficulty, Map<String, ZombieStatOverride>> zombieStatsByDifficulty() {
        return zombieStatsByDifficulty;
    }

    /** Zombie appearance-id overrides keyed by lower-case {@code ZombieKind} id. */
    public Map<String, String> zombieSkins() {
        return zombieSkins;
    }

    // ------------------------------------------------------------- area lookup

    /**
     * Finds the area containing the block at {@code floor(x), floor(z)} using
     * list order (first match wins); if none contains it, returns the area with
     * the nearest centre (squared Euclidean distance on the un-floored world
     * position, ties keep the earlier entry). Empty when no areas are configured.
     */
    public Optional<AreaDefinition> areaAt(final double x, final double z) {
        if (areas.isEmpty()) {
            return Optional.empty();
        }
        final int blockX = (int) Math.floor(x);
        final int blockZ = (int) Math.floor(z);
        AreaDefinition nearest = null;
        double nearestDistance = Double.MAX_VALUE;
        for (final AreaDefinition area : areas) {
            if (area.contains(blockX, blockZ)) {
                return Optional.of(area);
            }
            final double dx = x - area.centerX();
            final double dz = z - area.centerZ();
            final double distance = dx * dx + dz * dz;
            if (distance < nearestDistance) {
                nearestDistance = distance;
                nearest = area;
            }
        }
        return Optional.ofNullable(nearest);
    }

    /**
     * Localised area display name at a world position. Uses {@link #areaAt}
     * (which always resolves a nearest area when {@link #areas()} is non-empty);
     * for maps with no areas configured, falls back to the legacy
     * {@link AARegions} data for AA / legacy-constructed maps and to {@code ""}
     * for other kinds.
     */
    public String areaNameAt(final double x, final double z, final String lang) {
        final Optional<AreaDefinition> area = areaAt(x, z);
        if (area.isPresent()) {
            return area.get().displayName(lang);
        }
        if (kind == MapKind.AA || kind == MapKind.UNKNOWN) {
            return AARegions.areaAt(x, z, lang);
        }
        return "";
    }

    /** Whether {@code area} is one of the configured always-active start areas. */
    public boolean isStartArea(final String area) {
        final String normalized = StartArea.normalize(area);
        if (normalized.isEmpty()) {
            return false;
        }
        if (!startAreas.isEmpty()) {
            for (final StartArea startArea : startAreas) {
                if (startArea.matches(area)) {
                    return true;
                }
            }
            return false;
        }
        // Legacy maps without start-areas: AA's Park Entrance was hard-coded as
        // the always-active area. Keep that fallback until a map opts in.
        return "park_entrance".equals(normalized);
    }

    // ------------------------------------------------------------ zombie data

    /** Stat override for a zombie kind id (case/separator tolerant); empty when none. */
    public Optional<ZombieStatOverride> zombieStat(final String kindId) {
        return Optional.ofNullable(zombieStats.get(normalizeKind(kindId)));
    }

    /** Appearance id override for a zombie kind id; empty means use the base appearance. */
    public Optional<String> zombieSkin(final String kindId) {
        return Optional.ofNullable(zombieSkins.get(normalizeKind(kindId)));
    }

    // -------------------------------------------------------- round lookups

    public Optional<DoorDefinition> doorAt(final BlockPos pos) {
        if (pos == null) {
            return Optional.empty();
        }
        for (final DoorDefinition door : doors) {
            if (door.trigger().equals(pos)) {
                return Optional.of(door);
            }
        }
        return Optional.empty();
    }

    /**
     * Finds the M4 component whose main trigger or one of its
     * {@code extra-triggers} is exactly {@code pos}. Extra triggers route to
     * the same component (e.g. both halves of a double chest).
     */
    public Optional<ComponentDefinition> componentAt(final BlockPos pos) {
        if (pos == null) {
            return Optional.empty();
        }
        for (final ComponentDefinition component : components) {
            if (component.matchesTrigger(pos)) {
                return Optional.of(component);
            }
        }
        return Optional.empty();
    }

    /**
     * Area-trigger lookup for right-clicks on blocks that are not an exact
     * trigger: returns the nearest component with {@code radius > 0} whose main
     * trigger block center is within its configured radius of {@code pos}'s
     * block center (center-to-center Euclidean distance). Inclusive at the
     * boundary ({@code distance <= radius}); equal distances keep the first
     * component in YAML order. Components with radius 0 are never returned, so
     * exact-only machines such as the Ultimate Machine cannot be triggered
     * from a nearby block.
     */
    public Optional<ComponentDefinition> componentNear(final BlockPos pos) {
        if (pos == null) {
            return Optional.empty();
        }
        ComponentDefinition best = null;
        double bestDistSq = Double.POSITIVE_INFINITY;
        for (final ComponentDefinition component : components) {
            final double radius = component.radius();
            if (radius <= 0.0 || !component.interactionCells().isEmpty()) {
                continue;
            }
            // Block centers are (x+0.5, y+0.5, z+0.5) for both the trigger and
            // the clicked block, so the squared center distance equals the
            // squared difference of the integer coordinates.
            final double dx = component.trigger().x() - pos.x();
            final double dy = component.trigger().y() - pos.y();
            final double dz = component.trigger().z() - pos.z();
            final double distSq = dx * dx + dy * dy + dz * dz;
            if (distSq <= radius * radius && distSq < bestDistSq) {
                bestDistSq = distSq;
                best = component;
            }
        }
        return Optional.ofNullable(best);
    }

    /** Finds a configured component by its stable id. */
    public Optional<ComponentDefinition> component(final String componentId) {
        if (componentId == null) {
            return Optional.empty();
        }
        for (final ComponentDefinition component : components) {
            if (component.id().equals(componentId)) {
                return Optional.of(component);
            }
        }
        return Optional.empty();
    }

    /**
     * Finds a window whose repair trigger or one of whose board blocks was
     * clicked. Clicking a surviving board is accepted as a convenience so a
     * partially broken window can still be repaired from the remaining boards.
     */
    public Optional<WindowDefinition> windowForInteraction(final BlockPos pos) {
        if (pos == null) {
            return Optional.empty();
        }
        for (final WindowDefinition window : windows) {
            if (window.trigger().equals(pos) || window.blocks().contains(pos)) {
                return Optional.of(window);
            }
        }
        return Optional.empty();
    }

    // ------------------------------------------------ legacy round accessors
    // These read the base rounds table (AA semantics). Runtime code that knows
    // the session difficulty must use the GameDifficulty overloads below.

    public Optional<RoundDefinition> round(final int number) {
        return findRound(rounds, number);
    }

    public int maxRound() {
        return maxRoundOf(rounds);
    }

    /** Ordered list of configured base rounds (by number). */
    public List<RoundDefinition> orderedRounds() {
        return ordered(rounds);
    }

    // -------------------------------------------- difficulty-aware round API

    /** Rounds that apply at {@code difficulty}: its declared table, else the base table. */
    public List<RoundDefinition> rounds(final GameDifficulty difficulty) {
        return rounds(difficulty, false);
    }

    /** Rounds that apply at {@code difficulty}, optionally using AA RIP Extended R61-R135. */
    public List<RoundDefinition> rounds(final GameDifficulty difficulty, final boolean ripExtended) {
        final GameDifficulty req = requireDifficulty(difficulty);
        if (ripExtended && req == GameDifficulty.RIP && ripExtendedRounds != null) {
            return ripExtendedRounds;
        }
        return roundsByDifficulty.get(req);
    }

    public Optional<RoundDefinition> round(final int number, final GameDifficulty difficulty) {
        return round(number, difficulty, false);
    }

    public Optional<RoundDefinition> round(final int number, final GameDifficulty difficulty,
                                           final boolean ripExtended) {
        return findRound(rounds(difficulty, ripExtended), number);
    }

    public int maxRound(final GameDifficulty difficulty) {
        return maxRound(difficulty, false);
    }

    public int maxRound(final GameDifficulty difficulty, final boolean ripExtended) {
        return maxRoundOf(rounds(difficulty, ripExtended));
    }

    /** Ordered list of configured rounds (by number) for {@code difficulty}. */
    public List<RoundDefinition> orderedRounds(final GameDifficulty difficulty) {
        return ordered(rounds(difficulty));
    }

    private static GameDifficulty requireDifficulty(final GameDifficulty difficulty) {
        if (difficulty == null) {
            throw new IllegalArgumentException("difficulty must not be null");
        }
        return difficulty;
    }

    private static Optional<RoundDefinition> findRound(final List<RoundDefinition> table, final int number) {
        for (final RoundDefinition round : table) {
            if (round.number() == number) {
                return Optional.of(round);
            }
        }
        return Optional.empty();
    }

    private static int maxRoundOf(final List<RoundDefinition> table) {
        int max = 0;
        for (final RoundDefinition round : table) {
            max = Math.max(max, round.number());
        }
        return max;
    }

    private static List<RoundDefinition> ordered(final List<RoundDefinition> table) {
        final List<RoundDefinition> result = new ArrayList<>(table);
        result.sort((a, b) -> Integer.compare(a.number(), b.number()));
        return Collections.unmodifiableList(result);
    }
}
