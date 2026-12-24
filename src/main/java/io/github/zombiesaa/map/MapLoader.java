package io.github.zombiesaa.map;

import io.github.zombiesaa.core.content.ComponentType;
import io.github.zombiesaa.core.content.LuckyReward;
import io.github.zombiesaa.core.content.PerkType;
import io.github.zombiesaa.core.content.WeaponShopRules;
import io.github.zombiesaa.core.map.AreaDefinition;
import io.github.zombiesaa.core.map.MapKind;
import io.github.zombiesaa.core.map.StartArea;
import io.github.zombiesaa.core.map.ZombieStatOverride;
import io.github.zombiesaa.core.session.GameDifficulty;
import io.github.zombiesaa.core.session.GameRules;
import io.github.zombiesaa.core.content.WeaponType;
import io.github.zombiesaa.core.content.ZombieKind;
import org.yaml.snakeyaml.Yaml;

import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.Reader;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.EnumMap;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.NavigableMap;
import java.util.Set;
import java.util.TreeMap;
import java.util.function.Consumer;

/**
 * Loads {@code maps/<id>.yml} into a {@link MapDefinition}. Pure data parsing,
 * no Bukkit dependency, so the format can be validated offline.
 *
 * <p><b>P1 strict schema (R1-03).</b></p>
 * <ul>
 *   <li>{@code id} and {@code world} are required and non-blank (there is no
 *       default world such as {@code ZombiesAA});</li>
 *   <li>{@code spawn.x/y/z} are required ({@code yaw}/{@code pitch} stay
 *       optional);</li>
 *   <li>at least one of {@code rounds} (base table) or
 *       {@code rounds-by-difficulty} must be present — the M2
 *       {@link #defaultM2Rounds()} placeholder is never injected by the
 *       loader;</li>
 *   <li>{@code lucky-chest-pool} absent means an <b>empty</b> pool; the AA
 *       default pool is only a test utility and every bundled AA yml declares
 *       its pool explicitly;</li>
 *   <li>{@code kind} is optional only when {@code id} is a known map id alias
 *       ({@code aa}/{@code de}/{@code bb}/{@code pr} or the canonical ids);
 *       an unknown id with no {@code kind}, or an unknown {@code kind}, is an
 *       error;</li>
 *   <li>unknown keys are reported to the optional warning sink
 *       ({@code Consumer<String>}) and ignored — they never fail the load.
 *       Top-level keys are checked against the complete known-key list, and
 *       known nested sections (spawn, doors, windows, spawn-points, rounds,
 *       waves, components, areas, zombie-stats) are checked too.</li>
 * </ul>
 *
 * <p><b>Difficulty tables.</b> {@code rounds-by-difficulty} maps a difficulty
 * key to a rounds table (same list/map shapes as {@code rounds}). Accepted
 * keys:</p>
 * <ul>
 *   <li>EZ: {@code ez} (canonical), {@code easy}, {@code n}
 *       (plan notation: N = old Normal = current EZ);</li>
 *   <li>NORMAL: {@code normal} (canonical), {@code hard}, {@code h}
 *       (H = old Hard = current NORMAL);</li>
 *   <li>RIP: {@code rip} (canonical), {@code r}.</li>
 * </ul>
 * <p>Two keys that resolve to the same tier (e.g. {@code ez} and {@code easy})
 * are rejected instead of silently overwriting each other. Every declared
 * table is validated independently (contiguous unique rounds from 1, waves,
 * optional {@code total} cross-check). The base {@code rounds} table remains
 * the fallback for undeclared tiers, so AA's single R1–R105 table serves all
 * three difficulties unchanged.</p>
 *
 * <p>All core required/type errors are {@link IllegalArgumentException}s whose
 * message carries the key path (for example {@code spawn.x is missing},
 * {@code rounds-by-difficulty.ez[0].waves[1].at is missing}).</p>
 */
public final class MapLoader {
    private MapLoader() {
    }

    // ------------------------------------------------------------ known keys

    private static final Set<String> TOP_LEVEL_KEYS = Set.of(
            "id", "kind", "display-name", "name", "world", "max-players", "spawn",
            "doors", "windows", "spawn-points", "giant-spawn-points", "ghast-spawn-points",
            "rounds", "rounds-by-difficulty", "areas", "start-areas", "components",
            "lucky-chest-pool", "zombie-stats", "zombie-skins");
    private static final Set<String> SPAWN_KEYS = Set.of(
            "x", "y", "z", "yaw", "pitch", "confirmed", "note");
    private static final Set<String> DOOR_KEYS = Set.of(
            "id", "name", "cost", "price", "trigger", "blocks", "block-materials",
            "confirmed", "evidence", "area");
    private static final Set<String> WINDOW_KEYS = Set.of(
            "id", "area", "trigger", "blocks", "sill", "board-block", "board_block",
            "material", "confirmed", "evidence");
    private static final Set<String> SPAWN_POINT_KEYS = Set.of(
            "x", "y", "z", "window", "window-id", "note", "confirmed");
    private static final Set<String> POS_KEYS = Set.of("x", "y", "z");
    private static final Set<String> COMPONENT_KEYS = Set.of(
            "id", "type", "name", "trigger", "extra-triggers", "extra_triggers",
            "interaction-cells", "interaction_cells", "perk", "weapon", "radius",
            "cost", "uses", "requires-power", "requires_power", "confirmed", "note");
    private static final Set<String> ROUND_KEYS = Set.of(
            "round", "note", "waves", "total", "zombies", "mobs");
    private static final Set<String> WAVE_KEYS = Set.of("at", "delay", "zombies", "mobs");
    private static final Set<String> MAP_ROUND_WRAPPER_KEYS = Set.of("zombies", "mobs");
    private static final Set<String> AREA_KEYS = Set.of(
            "id", "name", "name-zh", "min-x", "max-x", "min-z", "max-z");
    private static final Set<String> ZOMBIE_STAT_KEYS = Set.of(
            "kind", "hp", "speed", "attack", "display-name", "difficulty");

    private static void warnUnknownKeys(final Map<String, Object> map, final String where,
                                        final Set<String> known, final Consumer<String> warningSink) {
        if (warningSink == null) {
            return;
        }
        for (final String key : map.keySet()) {
            if (!known.contains(key)) {
                final String path = where == null || where.isEmpty() ? key : where + "." + key;
                warningSink.accept("unknown key '" + path + "' (ignored)");
            }
        }
    }

    // ------------------------------------------------------------ entry points

    /**
     * Loads a UTF-8 YAML stream. The caller owns/closes the stream. Unknown-key
     * warnings are discarded; use {@link #load(InputStream, Consumer)} to
     * collect them.
     */
    public static MapDefinition load(final InputStream input) throws IOException {
        return load(input, null);
    }

    /**
     * Loads a UTF-8 YAML stream, reporting unknown-key warnings to
     * {@code warningSink} (nullable = ignore warnings). Core schema errors are
     * thrown as {@link IllegalArgumentException} / {@link IOException}.
     */
    public static MapDefinition load(final InputStream input, final Consumer<String> warningSink) throws IOException {
        if (input == null) {
            throw new IOException("map YAML stream is null");
        }
        try (Reader reader = new InputStreamReader(input, StandardCharsets.UTF_8)) {
            final Object loaded = new Yaml().load(reader);
            return fromRoot(asMap(loaded, "root"), warningSink);
        }
    }

    /** Parses a YAML document already loaded as a plain Map (warnings discarded). */
    public static MapDefinition fromRoot(final Map<String, Object> root) {
        return fromRoot(root, null);
    }

    /** Parses a YAML document already loaded as a plain Map; see {@link #load(InputStream, Consumer)}. */
    public static MapDefinition fromRoot(final Map<String, Object> root, final Consumer<String> warningSink) {
        if (root == null) {
            throw new IllegalArgumentException("root must be a map, got: null");
        }
        final Consumer<String> warnings = warningSink == null ? message -> { } : warningSink;
        warnUnknownKeys(root, "", TOP_LEVEL_KEYS, warnings);

        // id / world: both required, no implicit AA/ZombiesAA defaults.
        final String id = requiredRootString(root, "id");
        final String displayName = str(root.get("display-name"), str(root.get("name"), id));
        final String world = requiredRootString(root, "world");

        // kind: explicit value must be known; absent is inferred only from a
        // known map id alias (unknown id without kind is an error).
        final MapKind kind;
        if (root.get("kind") != null) {
            final String kindRaw = String.valueOf(root.get("kind"));
            kind = MapKind.byId(kindRaw);
            if (!kind.isKnown()) {
                throw new IllegalArgumentException("kind is unknown: '" + kindRaw.trim()
                        + "' (expected aa/de/bb/pr or canonical ids alien_arcadium/dead_end/bad_blood/prison)");
            }
        } else {
            kind = MapKind.fromMapId(id);
            if (!kind.isKnown()) {
                throw new IllegalArgumentException("kind is required when id '" + id
                        + "' is not a known map id alias (aa/de/bb/pr or canonical ids)");
            }
        }

        final Object spawnRaw = root.get("spawn");
        if (spawnRaw == null) {
            throw new IllegalArgumentException("spawn is required (spawn.x/y/z)");
        }
        final Map<String, Object> spawnMap = asMap(spawnRaw, "spawn");
        warnUnknownKeys(spawnMap, "spawn", SPAWN_KEYS, warnings);
        final SpawnPos spawn = new SpawnPos(
                number(spawnMap.get("x"), "spawn.x"),
                number(spawnMap.get("y"), "spawn.y"),
                number(spawnMap.get("z"), "spawn.z"),
                (float) number(spawnMap.get("yaw"), "spawn.yaw", 0.0),
                (float) number(spawnMap.get("pitch"), "spawn.pitch", 0.0));
        final boolean spawnConfirmed = bool(spawnMap.get("confirmed"), "spawn.confirmed", false);
        final String spawnNote = str(spawnMap.get("note"), "");

        final int maxPlayers = (int) number(root.get("max-players"), "max-players", 4.0);
        final List<DoorDefinition> doors = parseDoors(root.get("doors"), warnings);
        final List<WindowDefinition> windows = parseWindows(root.get("windows"), warnings);
        final List<SpawnPointDefinition> spawnPoints = parseSpawnPoints(root.get("spawn-points"), warnings);
        final List<SpawnPos> giantSpawnPoints = parseSpawnPosList(root.get("giant-spawn-points"),
                "giant-spawn-points", warnings);
        final List<SpawnPos> ghastSpawnPoints = parseSpawnPosList(root.get("ghast-spawn-points"),
                "ghast-spawn-points", warnings);

        // rounds: base table (AA) and/or per-difficulty tables. The loader never
        // falls back to defaultM2Rounds(); at least one table must be present.
        final Object roundsRaw = root.get("rounds");
        final List<RoundDefinition> rounds = parseRounds(roundsRaw, "rounds", warnings);
        if (roundsRaw != null && rounds.isEmpty()) {
            throw new IllegalArgumentException("rounds must not be empty when present");
        }
        final Map<GameDifficulty, List<RoundDefinition>> roundsByDifficulty =
                parseRoundsByDifficulty(root.get("rounds-by-difficulty"), warnings);
        if (roundsRaw == null && roundsByDifficulty.isEmpty()) {
            throw new IllegalArgumentException(
                    "rounds is required: define a base 'rounds' table or 'rounds-by-difficulty' for at least one difficulty");
        }
        validateRounds(rounds, "rounds");

        final List<AreaDefinition> areas = parseAreas(root.get("areas"), warnings);
        final List<StartArea> startAreas = parseStartAreas(root.get("start-areas"));
        final List<ComponentDefinition> components = parseComponents(root.get("components"), warnings);
        final List<String> luckyChestPool = parseLuckyChestPool(root.get("lucky-chest-pool"));
        final ParsedZombieStats zombieStatTables = parseZombieStats(root.get("zombie-stats"), warnings);
        final Map<String, ZombieStatOverride> zombieStats = zombieStatTables.shared();
        final Map<String, String> zombieSkins = parseZombieSkins(root.get("zombie-skins"));

        return new MapDefinition(id, displayName, world, spawn, spawnConfirmed, spawnNote,
                maxPlayers, doors, windows, spawnPoints, rounds, components, luckyChestPool, giantSpawnPoints,
                ghastSpawnPoints, kind, areas, startAreas, roundsByDifficulty, zombieStats,
                zombieStatTables.byDifficulty(), zombieSkins);
    }

    private static String requiredRootString(final Map<String, Object> root, final String key) {
        final Object raw = root.get(key);
        if (raw == null || String.valueOf(raw).isBlank()) {
            throw new IllegalArgumentException(key + " is required");
        }
        return String.valueOf(raw).trim();
    }

    /**
     * Explicit AA Lucky Chest pool: both AA skills + the six weapons that are
     * NOT sold at a normal shop. Kept as a public data utility for tests/tools;
     * since P1 the loader never applies it implicitly — {@code maps/aa.yml}
     * declares the same eight tokens explicitly and a map without
     * {@code lucky-chest-pool} gets an empty pool.
     */
    public static List<String> defaultLuckyChestPool() {
        return List.of("skill:heal", "skill:lightning_rod",
                "weapon:flamethrower", "weapon:gold_digger", "weapon:puncher", "weapon:zapper",
                "weapon:rainbow_rifle", "weapon:double_barrel_shotgun");
    }

    // -------------------------------------------------------------- components

    private static List<ComponentDefinition> parseComponents(final Object raw,
                                                             final Consumer<String> warnings) {
        final List<ComponentDefinition> result = new ArrayList<>();
        if (raw == null) {
            return result;
        }
        final List<?> list = asList(raw, "components");
        final Set<String> ids = new HashSet<>();
        final Set<BlockPos> triggers = new HashSet<>();
        for (int i = 0; i < list.size(); i++) {
            final String where = "components[" + i + "]";
            final Map<String, Object> map = asMap(list.get(i), where);
            warnUnknownKeys(map, where, COMPONENT_KEYS, warnings);
            final String id = requiredString(map, "id", where).trim();
            final String typeText = requiredString(map, "type", where).trim().toLowerCase(Locale.ROOT);
            final ComponentType type = ComponentType.byId(typeText);
            if (type == null) {
                throw new IllegalArgumentException(where + ".type is unknown: " + typeText);
            }
            final String name = str(map.get("name"), id);
            final BlockPos trigger = blockPos(map.get("trigger"), where + ".trigger");
            final List<BlockPos> extraTriggers = parseExtraTriggers(map, where);
            final List<BlockPos> interactionCells = parseInteractionCells(map, where);
            final String perkId = str(map.get("perk"), "").trim().toLowerCase(Locale.ROOT);
            if (type == ComponentType.PERK_MACHINE) {
                if (PerkType.byId(perkId) == null) {
                    throw new IllegalArgumentException(where + ".perk is required and must be a known perk: "
                            + perkId);
                }
            } else if (!perkId.isBlank()) {
                throw new IllegalArgumentException(where + ".perk is only valid for perk_machine");
            }
            final String weaponId = str(map.get("weapon"), "").trim().toLowerCase(Locale.ROOT);
            if (type == ComponentType.WEAPON_SHOP) {
                if (!WeaponShopRules.isShopWeapon(WeaponType.byId(weaponId))) {
                    throw new IllegalArgumentException(where
                            + ".weapon is required for weapon_shop and must be a base firearm id "
                            + "(e.g. rifle, shotgun): " + weaponId);
                }
            } else if (!weaponId.isBlank()) {
                throw new IllegalArgumentException(where + ".weapon is only valid for weapon_shop");
            }
            final double radius = number(map.get("radius"), where + ".radius", 0.0);
            if (radius < 0.0) {
                throw new IllegalArgumentException(where + ".radius must be >= 0");
            }
            final long defaultCost = switch (type) {
                case PERK_MACHINE -> PerkType.byId(perkId).getBaseCost();
                case LUCKY_CHEST -> 1_000L;
                case WEAPON_SHOP -> WeaponShopRules.DEFAULT_WEAPON_PRICE;
                default -> 0L;
            };
            final long cost = (long) number(map.get("cost"), where + ".cost", (double) defaultCost);
            if (cost < 0L) {
                throw new IllegalArgumentException(where + ".cost must be >= 0");
            }
            if (cost != 0L && (type == ComponentType.PERK_VENDING || type == ComponentType.AMMO_REFILL)) {
                throw new IllegalArgumentException(where + ".cost must not be set for " + type.getId()
                        + " (prices come from the perk table / round-based ammo rule)");
            }
            final int uses = (int) number(map.get("uses"), where + ".uses", 5.0);
            if (uses < 0) {
                throw new IllegalArgumentException(where
                        + ".uses must be >= 0 (0 = unlimited for lucky_chest)");
            }
            final boolean defaultRequiresPower = type == ComponentType.PERK_MACHINE
                    || type == ComponentType.PERK_VENDING;
            Object powerRaw = map.containsKey("requires-power") ? map.get("requires-power")
                    : map.get("requires_power");
            final boolean requiresPower = bool(powerRaw, where + ".requires-power", defaultRequiresPower);
            if (!ids.add(id)) {
                throw new IllegalArgumentException("duplicate component id: " + id);
            }
            if (!triggers.add(trigger)) {
                throw new IllegalArgumentException("duplicate component trigger " + trigger
                        + " (component '" + id + "')");
            }
            for (int j = 0; j < extraTriggers.size(); j++) {
                final BlockPos extra = extraTriggers.get(j);
                if (!triggers.add(extra)) {
                    throw new IllegalArgumentException("duplicate component trigger " + extra
                            + " (component '" + id + "', extra-triggers[" + j + "])");
                }
            }
            result.add(new ComponentDefinition(id, type, name, trigger, perkId, weaponId, cost, uses,
                    radius, extraTriggers, interactionCells, requiresPower,
                    bool(map.get("confirmed"), where + ".confirmed", false),
                    str(map.get("note"), "")));
        }
        return result;
    }

    /**
     * Parses the optional {@code extra-triggers:} list (also accepted as
     * {@code extra_triggers:}). Every entry uses the same coordinate forms as
     * {@code trigger:} ({@code [x, y, z]}, {@code {x:, y:, z:}} or
     * {@code "x,y,z"}). An absent or empty list means no extra triggers.
     */
    private static List<BlockPos> parseExtraTriggers(final Map<String, Object> map, final String where) {
        Object raw = null;
        if (map.containsKey("extra-triggers")) {
            raw = map.get("extra-triggers");
        } else if (map.containsKey("extra_triggers")) {
            raw = map.get("extra_triggers");
        }
        if (raw == null) {
            return List.of();
        }
        final List<?> list = asList(raw, where + ".extra-triggers");
        final List<BlockPos> result = new ArrayList<>(list.size());
        for (int i = 0; i < list.size(); i++) {
            result.add(blockPos(list.get(i), where + ".extra-triggers[" + i + "]"));
        }
        return List.copyOf(result);
    }

    /**
     * Parses the optional {@code interaction-cells:} list for floating shops
     * (the 2026-12-23 two-cell aim volume above each quartz stair). Same
     * coordinate forms as {@code trigger:}. Absent/empty means no aim volume
     * and keeps the previous block/radius interaction path. Duplicate cells
     * within one component are rejected; the compact constructor in
     * {@link ComponentDefinition} also enforces radius 0 whenever this list is
     * present.
     */
    private static List<BlockPos> parseInteractionCells(final Map<String, Object> map, final String where) {
        Object raw = null;
        if (map.containsKey("interaction-cells")) {
            raw = map.get("interaction-cells");
        } else if (map.containsKey("interaction_cells")) {
            raw = map.get("interaction_cells");
        }
        if (raw == null) {
            return List.of();
        }
        final List<?> list = asList(raw, where + ".interaction-cells");
        final Set<BlockPos> seen = new HashSet<>();
        final List<BlockPos> result = new ArrayList<>(list.size());
        for (int i = 0; i < list.size(); i++) {
            final BlockPos cell = blockPos(list.get(i), where + ".interaction-cells[" + i + "]");
            if (!seen.add(cell)) {
                throw new IllegalArgumentException(where
                        + ".interaction-cells contains duplicate cell " + cell);
            }
            result.add(cell);
        }
        return List.copyOf(result);
    }

    private static List<String> parseLuckyChestPool(final Object raw) {
        if (raw == null) {
            // P1: no implicit AA pool. The bundled aa.yml declares its own pool.
            return List.of();
        }
        final List<?> list = asList(raw, "lucky-chest-pool");
        if (list.isEmpty()) {
            throw new IllegalArgumentException("lucky-chest-pool must not be empty");
        }
        final List<String> result = new ArrayList<>();
        final Set<String> seen = new HashSet<>();
        for (int i = 0; i < list.size(); i++) {
            final String token = String.valueOf(list.get(i));
            final LuckyReward reward;
            try {
                reward = LuckyReward.parse(token);
            } catch (final IllegalArgumentException ex) {
                throw new IllegalArgumentException("lucky-chest-pool[" + i + "]: " + ex.getMessage(), ex);
            }
            if (seen.add(reward.token())) {
                result.add(reward.token());
            }
        }
        return result;
    }

    // ------------------------------------------------------------------ areas

    private static List<AreaDefinition> parseAreas(final Object raw, final Consumer<String> warnings) {
        final List<AreaDefinition> result = new ArrayList<>();
        if (raw == null) {
            return result;
        }
        final List<?> list = asList(raw, "areas");
        final Set<String> ids = new HashSet<>();
        for (int i = 0; i < list.size(); i++) {
            final String where = "areas[" + i + "]";
            final Map<String, Object> map = asMap(list.get(i), where);
            warnUnknownKeys(map, where, AREA_KEYS, warnings);
            final String id = requiredString(map, "id", where).trim();
            if (!ids.add(id.toLowerCase(Locale.ROOT))) {
                throw new IllegalArgumentException(where + ": duplicate area id '" + id + "'");
            }
            final String name = requiredString(map, "name", where).trim();
            final String nameZhRaw = str(map.get("name-zh"), "").trim();
            final String nameZh = nameZhRaw.isEmpty() ? name : nameZhRaw;
            final int minX = wholeNumber(map.get("min-x"), where + ".min-x");
            final int maxX = wholeNumber(map.get("max-x"), where + ".max-x");
            final int minZ = wholeNumber(map.get("min-z"), where + ".min-z");
            final int maxZ = wholeNumber(map.get("max-z"), where + ".max-z");
            try {
                result.add(new AreaDefinition(id, name, nameZh, minX, maxX, minZ, maxZ));
            } catch (final IllegalArgumentException ex) {
                throw new IllegalArgumentException(where + ": " + ex.getMessage(), ex);
            }
        }
        return List.copyOf(result);
    }

    private static List<StartArea> parseStartAreas(final Object raw) {
        if (raw == null) {
            return List.of();
        }
        final List<?> list = asList(raw, "start-areas");
        final List<StartArea> result = new ArrayList<>(list.size());
        for (int i = 0; i < list.size(); i++) {
            final Object value = list.get(i);
            if (value == null || String.valueOf(value).isBlank()) {
                throw new IllegalArgumentException("start-areas[" + i + "] must not be blank");
            }
            result.add(StartArea.parse(String.valueOf(value)));
        }
        return List.copyOf(result);
    }

    // ------------------------------------------------------------ zombie data

    private record ParsedZombieStats(Map<String, ZombieStatOverride> shared,
                                     Map<GameDifficulty, Map<String, ZombieStatOverride>> byDifficulty) {
    }

    /**
     * Parses {@code zombie-stats}. Entries without {@code difficulty} apply to
     * all three difficulties (at most one per kind); entries with
     * {@code difficulty: ez|normal|rip} (aliases same as {@code rounds-by-difficulty})
     * apply only to that tier and take precedence over the shared entry for that
     * kind (P7 R7-02).
     */
    private static ParsedZombieStats parseZombieStats(final Object raw,
                                                      final Consumer<String> warnings) {
        final Map<String, ZombieStatOverride> shared = new LinkedHashMap<>();
        final Map<GameDifficulty, Map<String, ZombieStatOverride>> byDifficulty =
                new EnumMap<>(GameDifficulty.class);
        final Map<String, GameDifficulty> scopedOwners = new HashMap<>();
        if (raw == null) {
            return new ParsedZombieStats(shared, byDifficulty);
        }
        final List<?> list = asList(raw, "zombie-stats");
        for (int i = 0; i < list.size(); i++) {
            final String where = "zombie-stats[" + i + "]";
            final Map<String, Object> map = asMap(list.get(i), where);
            warnUnknownKeys(map, where, ZOMBIE_STAT_KEYS, warnings);
            final String kindRaw = requiredString(map, "kind", where).trim();
            final ZombieKind kind = ZombieKind.byId(kindRaw);
            if (kind == null) {
                throw new IllegalArgumentException(where + ".kind is unknown zombie kind: " + kindRaw);
            }
            GameDifficulty scopedDifficulty = null;
            if (map.get("difficulty") != null) {
                scopedDifficulty = parseDifficultyKey(String.valueOf(map.get("difficulty")));
                if (scopedDifficulty == null) {
                    throw new IllegalArgumentException(where + ".difficulty is unknown: '" + map.get("difficulty")
                            + "' (expected ez/easy/n, normal/hard/h or rip/r)");
                }
            }
            if (scopedDifficulty == null) {
                if (shared.containsKey(kind.id())) {
                    throw new IllegalArgumentException(where + ".kind duplicates an earlier zombie-stats entry: "
                            + kind.id());
                }
            } else {
                final String pairKey = scopedDifficulty.name() + ":" + kind.id();
                if (scopedOwners.putIfAbsent(pairKey, scopedDifficulty) != null) {
                    throw new IllegalArgumentException(where + ".kind duplicates an earlier zombie-stats entry "
                            + "for difficulty " + scopedDifficulty.getId() + ": " + kind.id());
                }
            }
            final NavigableMap<Integer, Double> hp = parseRoundStatTable(map.get("hp"), where + ".hp", "hp");
            final NavigableMap<Integer, Double> speed = parseRoundStatTable(map.get("speed"), where + ".speed",
                    "speed");
            Double attack = null;
            if (map.get("attack") != null) {
                attack = number(map.get("attack"), where + ".attack");
                if (attack < 0.0) {
                    throw new IllegalArgumentException(where + ".attack must be >= 0, got " + attack);
                }
            }
            final String displayName = str(map.get("display-name"), "").trim();
            try {
                final ZombieStatOverride stat = new ZombieStatOverride(kind.id(), hp, speed, attack, displayName);
                if (scopedDifficulty == null) {
                    shared.put(kind.id(), stat);
                } else {
                    byDifficulty.computeIfAbsent(scopedDifficulty, ignored -> new LinkedHashMap<>())
                            .put(kind.id(), stat);
                }
            } catch (final IllegalArgumentException ex) {
                throw new IllegalArgumentException(where + ": " + ex.getMessage(), ex);
            }
        }
        return new ParsedZombieStats(shared, byDifficulty);
    }

    private static NavigableMap<Integer, Double> parseRoundStatTable(final Object raw, final String where,
                                                                     final String field) {
        final TreeMap<Integer, Double> table = new TreeMap<>();
        if (raw == null) {
            return table;
        }
        final Map<String, Object> map = asMap(raw, where);
        for (final Map.Entry<String, Object> entry : map.entrySet()) {
            final String key = entry.getKey() == null ? "" : entry.getKey().trim();
            final int round;
            try {
                round = Integer.parseInt(key);
            } catch (final NumberFormatException ex) {
                throw new IllegalArgumentException(where + "." + entry.getKey() + " is not a round number");
            }
            if (round < 1) {
                throw new IllegalArgumentException(where + "." + entry.getKey() + " round must be >= 1");
            }
            if (table.containsKey(round)) {
                throw new IllegalArgumentException(where + " has duplicate round " + round);
            }
            final double value = number(entry.getValue(), where + "." + entry.getKey());
            if (value < 0.0 || ("hp".equals(field) && value == 0.0)) {
                throw new IllegalArgumentException(where + "." + entry.getKey() + " must be "
                        + ("hp".equals(field) ? "> 0" : ">= 0"));
            }
            table.put(round, value);
        }
        return table;
    }

    private static Map<String, String> parseZombieSkins(final Object raw) {
        final Map<String, String> result = new LinkedHashMap<>();
        if (raw == null) {
            return result;
        }
        final Map<String, Object> map = asMap(raw, "zombie-skins");
        for (final Map.Entry<String, Object> entry : map.entrySet()) {
            final String key = entry.getKey();
            final ZombieKind kind = ZombieKind.byId(key);
            if (kind == null) {
                throw new IllegalArgumentException("zombie-skins." + key + ": unknown zombie kind");
            }
            if (result.containsKey(kind.id())) {
                throw new IllegalArgumentException("zombie-skins: duplicate zombie kind '" + kind.id() + "'");
            }
            final String appearance = str(entry.getValue(), "").trim();
            if (appearance.isEmpty()) {
                throw new IllegalArgumentException("zombie-skins." + key + " must be a non-blank appearance id");
            }
            result.put(kind.id(), appearance);
        }
        return result;
    }

    // ----------------------------------------------------------- difficulty

    /**
     * Canonical difficulty keys {@code ez}/{@code normal}/{@code rip} plus the
     * aliases {@code easy}/{@code hard} and the plan notation {@code n}/{@code h}/{@code r}
     * (N = old Normal = current EZ, H = old Hard = current NORMAL, R = RIP).
     */
    private static GameDifficulty parseDifficultyKey(final String raw) {
        if (raw == null) {
            return null;
        }
        return switch (raw.trim().toLowerCase(Locale.ROOT)) {
            case "ez", "easy", "n" -> GameDifficulty.EZ;
            case "normal", "hard", "h" -> GameDifficulty.NORMAL;
            case "rip", "r" -> GameDifficulty.RIP;
            default -> null;
        };
    }

    private static Map<GameDifficulty, List<RoundDefinition>> parseRoundsByDifficulty(
            final Object raw, final Consumer<String> warnings) {
        final EnumMap<GameDifficulty, List<RoundDefinition>> result = new EnumMap<>(GameDifficulty.class);
        if (raw == null) {
            return Collections.unmodifiableMap(result);
        }
        final Map<String, Object> map = asMap(raw, "rounds-by-difficulty");
        final EnumMap<GameDifficulty, String> firstKey = new EnumMap<>(GameDifficulty.class);
        for (final Map.Entry<String, Object> entry : map.entrySet()) {
            final String key = entry.getKey();
            final String where = "rounds-by-difficulty." + key;
            final GameDifficulty difficulty = parseDifficultyKey(key);
            if (difficulty == null) {
                throw new IllegalArgumentException(where + ": unknown difficulty key '" + key
                        + "' (expected ez/easy/n, normal/hard/h or rip/r)");
            }
            if (firstKey.containsKey(difficulty)) {
                throw new IllegalArgumentException("rounds-by-difficulty: keys '" + firstKey.get(difficulty)
                        + "' and '" + key + "' both map to " + difficulty
                        + "; refusing to silently override a difficulty table");
            }
            firstKey.put(difficulty, key);
            final Object value = entry.getValue();
            if (value == null) {
                throw new IllegalArgumentException(where + " must not be empty when present");
            }
            final List<RoundDefinition> table = parseRounds(value, where, warnings);
            if (table.isEmpty()) {
                throw new IllegalArgumentException(where + " must not be empty when present");
            }
            validateRounds(table, where);
            result.put(difficulty, List.copyOf(table));
        }
        return Collections.unmodifiableMap(result);
    }

    // ------------------------------------------------------------------ doors

    private static List<DoorDefinition> parseDoors(final Object raw, final Consumer<String> warnings) {
        final List<DoorDefinition> result = new ArrayList<>();
        if (raw == null) {
            return result;
        }
        final List<?> list = asList(raw, "doors");
        for (int i = 0; i < list.size(); i++) {
            final String where = "doors[" + i + "]";
            final Map<String, Object> map = asMap(list.get(i), where);
            warnUnknownKeys(map, where, DOOR_KEYS, warnings);
            final String id = requiredString(map, "id", where);
            final String name = str(map.get("name"), id);
            final Object costRaw = map.containsKey("cost") ? map.get("cost") : map.get("price");
            final long cost = (long) number(costRaw, where + ".cost", (double) GameRules.DEFAULT_DOOR_COST);
            final BlockPos trigger = blockPos(map.get("trigger"), where + ".trigger");
            final List<BlockPos> blocks = blockList(map.get("blocks"), where + ".blocks");
            final List<String> blockMaterials = new ArrayList<>();
            final Object matsRaw = map.get("block-materials");
            if (matsRaw instanceof List<?> matsList) {
                for (final Object m : matsList) {
                    blockMaterials.add(m == null ? "" : String.valueOf(m).trim());
                }
            }
            result.add(new DoorDefinition(id, name, cost, trigger, blocks,
                    bool(map.get("confirmed"), where + ".confirmed", false),
                    str(map.get("evidence"), ""),
                    str(map.get("area"), ""),
                    blockMaterials));
        }
        return result;
    }

    // ---------------------------------------------------------------- windows

    private static List<WindowDefinition> parseWindows(final Object raw, final Consumer<String> warnings) {
        final List<WindowDefinition> result = new ArrayList<>();
        if (raw == null) {
            return result;
        }
        final List<?> list = asList(raw, "windows");
        for (int i = 0; i < list.size(); i++) {
            final String where = "windows[" + i + "]";
            final Map<String, Object> map = asMap(list.get(i), where);
            warnUnknownKeys(map, where, WINDOW_KEYS, warnings);
            final String id = requiredString(map, "id", where);
            final String area = str(map.get("area"), "");
            final BlockPos trigger = blockPos(map.get("trigger"), where + ".trigger");
            final List<BlockPos> blocks = blockList(map.get("blocks"), where + ".blocks");
            // Optional decorative sill (lower oak-slab row): never a board.
            List<BlockPos> sill = List.of();
            final Object sillRaw = map.get("sill");
            if (sillRaw != null) {
                sill = blockList(sillRaw, where + ".sill");
                final List<BlockPos> seen = new ArrayList<>(blocks);
                for (final BlockPos pos : sill) {
                    if (pos.equals(trigger)) {
                        throw new IllegalArgumentException(
                                where + ".sill must not contain the repair trigger " + pos);
                    }
                    if (seen.contains(pos)) {
                        throw new IllegalArgumentException(
                                where + ".sill duplicates a board/other sill block " + pos);
                    }
                    seen.add(pos);
                }
            }
            Object boardRaw = map.get("board-block");
            if (boardRaw == null) {
                boardRaw = map.get("board_block");
            }
            if (boardRaw == null) {
                boardRaw = map.get("material");
            }
            final String boardBlock = boardRaw == null ? "" : String.valueOf(boardRaw).trim();
            result.add(new WindowDefinition(id, area, trigger, blocks, sill, boardBlock,
                    bool(map.get("confirmed"), where + ".confirmed", false),
                    str(map.get("evidence"), "")));
        }
        return result;
    }

    // ------------------------------------------------------------ spawn points

    private static List<SpawnPointDefinition> parseSpawnPoints(final Object raw,
                                                               final Consumer<String> warnings) {
        final List<SpawnPointDefinition> result = new ArrayList<>();
        if (raw == null) {
            return result;
        }
        if (raw instanceof List<?> list) {
            for (int i = 0; i < list.size(); i++) {
                result.add(parseSpawnPoint(list.get(i), "spawn-points[" + i + "]", "", warnings));
            }
            return result;
        }
        if (raw instanceof Map<?, ?> rawMap) {
            final Map<String, Object> map = asMap(rawMap, "spawn-points");
            if (map.containsKey("x") && map.containsKey("y") && map.containsKey("z")) {
                result.add(parseSpawnPoint(map, "spawn-points", "", warnings));
                return result;
            }
            // Also accept the older shorthand {round1: [[x,y,z], ...]}.
            for (final Map.Entry<String, Object> entry : map.entrySet()) {
                final Object value = entry.getValue();
                if (value instanceof List<?> points) {
                    for (int i = 0; i < points.size(); i++) {
                        result.add(parseSpawnPoint(points.get(i),
                                "spawn-points." + entry.getKey() + "[" + i + "]",
                                entry.getKey(), warnings));
                    }
                } else if (value instanceof Map<?, ?>) {
                    result.add(parseSpawnPoint(value,
                            "spawn-points." + entry.getKey(), entry.getKey(), warnings));
                }
            }
            return result;
        }
        throw new IllegalArgumentException("spawn-points must be a list or map");
    }

    private static SpawnPointDefinition parseSpawnPoint(final Object raw, final String where,
                                                        final String defaultNote,
                                                        final Consumer<String> warnings) {
        if (raw instanceof List<?> coords) {
            if (coords.size() < 3) {
                throw new IllegalArgumentException(where + " needs [x, y, z]");
            }
            return new SpawnPointDefinition(
                    number(coords.get(0), where + "[0]"),
                    number(coords.get(1), where + "[1]"),
                    number(coords.get(2), where + "[2]"),
                    "", defaultNote, false);
        }
        final Map<String, Object> map = asMap(raw, where);
        warnUnknownKeys(map, where, SPAWN_POINT_KEYS, warnings);
        final String note = str(map.get("note"), defaultNote);
        return new SpawnPointDefinition(
                number(map.get("x"), where + ".x"),
                number(map.get("y"), where + ".y"),
                number(map.get("z"), where + ".z"),
                str(map.get("window"), str(map.get("window-id"), "")),
                note,
                bool(map.get("confirmed"), where + ".confirmed", false));
    }

    // ------------------------------------------------------- giant spawn points

    /** Parses an optional {@code <key>: [{x,y,z}, ...]} list of plain spawn positions. */
    private static List<SpawnPos> parseSpawnPosList(final Object raw, final String key,
                                                    final Consumer<String> warnings) {
        final List<SpawnPos> result = new ArrayList<>();
        if (raw == null) {
            return result;
        }
        final List<?> list = asList(raw, key);
        for (int i = 0; i < list.size(); i++) {
            final String where = key + "[" + i + "]";
            final Map<String, Object> m = asMap(list.get(i), where);
            warnUnknownKeys(m, where, POS_KEYS, warnings);
            result.add(new SpawnPos(number(m.get("x"), where + ".x"), number(m.get("y"), where + ".y"),
                    number(m.get("z"), where + ".z"), 0.0f, 0.0f));
        }
        return result;
    }

    // ------------------------------------------------------------------ rounds

    private static List<RoundDefinition> parseRounds(final Object raw, final String where,
                                                     final Consumer<String> warnings) {
        final List<RoundDefinition> result = new ArrayList<>();
        if (raw == null) {
            return result;
        }
        if (raw instanceof List<?> list) {
            for (int i = 0; i < list.size(); i++) {
                final String roundWhere = where + "[" + i + "]";
                final Map<String, Object> map = asMap(list.get(i), roundWhere);
                warnUnknownKeys(map, roundWhere, ROUND_KEYS, warnings);
                final int number = wholeNumber(map.get("round"), roundWhere + ".round");
                final String note = str(map.get("note"), "");
                if (map.containsKey("waves")) {
                    // M5 multi-wave schema: waves: [{at: 10, zombies: {...}}, ...]
                    final List<WaveDefinition> waves = parseWaves(map.get("waves"),
                            roundWhere + ".waves", warnings);
                    final RoundDefinition round = new RoundDefinition(number, waves, note);
                    if (map.containsKey("total")) {
                        // Optional documentation/cross-check field: the archived
                        // table's round total must equal the sum of the waves.
                        final int declared = wholeNumber(map.get("total"), roundWhere + ".total");
                        if (declared != round.totalZombies()) {
                            throw new IllegalArgumentException(roundWhere + ".total=" + declared
                                    + " does not match the sum of its waves (" + round.totalZombies() + ")");
                        }
                    }
                    result.add(round);
                } else {
                    // Legacy M2 schema: one wave released at round start.
                    final Object zombiesRaw = map.containsKey("zombies") ? map.get("zombies") : map.get("mobs");
                    final RoundDefinition round = new RoundDefinition(number,
                            parseZombieCounts(zombiesRaw, roundWhere + ".zombies"));
                    result.add(note.isBlank() ? round : new RoundDefinition(number, round.waves(), note));
                }
            }
        } else if (raw instanceof Map<?, ?> rawMap) {
            for (final Map.Entry<?, ?> entry : rawMap.entrySet()) {
                final String key = String.valueOf(entry.getKey());
                final String roundWhere = where + "." + key;
                if ("round".equals(key)) {
                    continue;
                }
                final Integer number = tryRoundNumber(key);
                if (number == null) {
                    throw new IllegalArgumentException(roundWhere + " is not a round number");
                }
                final Object value = entry.getValue();
                if (value instanceof Map<?, ?> m && m.containsKey("waves")) {
                    throw new IllegalArgumentException(roundWhere + ": the rounds map form does not support 'waves'; "
                            + "use the list form: rounds: [{round: <n>, waves: [{at: <s>, zombies: {...}}]}]");
                }
                final Map<?, ?> countsMap = value instanceof Map<?, ?> m && m.containsKey("zombies")
                        ? asMap(m.get("zombies"), roundWhere + ".zombies") : asMap(value, roundWhere);
                if (value instanceof Map<?, ?> m) {
                    final Map<String, Object> wrapper = asMap(m, roundWhere);
                    if (wrapper.containsKey("zombies") || wrapper.containsKey("mobs")) {
                        warnUnknownKeys(wrapper, roundWhere, MAP_ROUND_WRAPPER_KEYS, warnings);
                    }
                }
                result.add(new RoundDefinition(number, parseZombieCounts(countsMap, roundWhere)));
            }
        } else {
            throw new IllegalArgumentException(where + " must be a list or map");
        }
        result.sort(Comparator.comparingInt(RoundDefinition::number));
        return result;
    }

    /**
     * Parses the M5 {@code waves:} list of one round. Each entry is
     * {@code {at: <seconds from round start>, zombies: {<kindId>: <count>}}}.
     * Offsets must be non-negative and the list must be ordered by ascending
     * offset (waves scheduled for the same second keep list order).
     */
    private static List<WaveDefinition> parseWaves(final Object raw, final String where,
                                                   final Consumer<String> warnings) {
        final List<?> list = asList(raw, where);
        if (list.isEmpty()) {
            throw new IllegalArgumentException(where + " must not be empty");
        }
        final List<WaveDefinition> result = new ArrayList<>(list.size());
        int previousAt = -1;
        for (int i = 0; i < list.size(); i++) {
            final String waveWhere = where + "[" + i + "]";
            final Map<String, Object> map = asMap(list.get(i), waveWhere);
            warnUnknownKeys(map, waveWhere, WAVE_KEYS, warnings);
            final Object atRaw = map.containsKey("at") ? map.get("at") : map.get("delay");
            if (atRaw == null) {
                throw new IllegalArgumentException(waveWhere + ".at is missing");
            }
            final double atValue = number(atRaw, waveWhere + ".at");
            if (Math.abs(atValue - Math.rint(atValue)) > 1e-9) {
                throw new IllegalArgumentException(waveWhere + ".at must be whole seconds: " + atValue);
            }
            final int at = (int) Math.rint(atValue);
            if (at < 0) {
                throw new IllegalArgumentException(waveWhere + ".at must be >= 0: " + at);
            }
            if (at < previousAt) {
                throw new IllegalArgumentException(where + " waves must be ordered by ascending at: "
                        + at + " after " + previousAt + " (" + waveWhere + ")");
            }
            previousAt = at;
            final Object zombiesRaw = map.containsKey("zombies") ? map.get("zombies") : map.get("mobs");
            result.add(new WaveDefinition(at, parseZombieCounts(zombiesRaw, waveWhere + ".zombies")));
        }
        return result;
    }

    private static Map<ZombieKind, Integer> parseZombieCounts(final Object raw, final String where) {
        final Map<String, Object> map = asMap(raw, where);
        final EnumMap<ZombieKind, Integer> result = new EnumMap<>(ZombieKind.class);
        for (final Map.Entry<String, Object> entry : map.entrySet()) {
            final ZombieKind kind = ZombieKind.byId(entry.getKey());
            if (kind == null) {
                throw new IllegalArgumentException(where + ": unknown zombie kind '" + entry.getKey() + "'");
            }
            if (result.containsKey(kind)) {
                // e.g. "eye-hunter" + "eye_hunter" both normalise to EYE_HUNTER.
                throw new IllegalArgumentException(where + ": duplicate zombie kind '" + entry.getKey()
                        + "' (already given as " + kind.id() + ")");
            }
            final int count = wholeNumber(entry.getValue(), where + "." + entry.getKey());
            if (count <= 0) {
                throw new IllegalArgumentException(where + "." + entry.getKey() + " must be > 0");
            }
            result.put(kind, count);
        }
        return result;
    }

    /** Parses a numeric value that must be a whole number (rejects fractions instead of truncating). */
    private static int wholeNumber(final Object raw, final String where) {
        final double value = number(raw, where);
        if (Math.abs(value - Math.rint(value)) > 1e-9) {
            throw new IllegalArgumentException(where + " must be a whole number: " + value);
        }
        return (int) Math.rint(value);
    }

    private static Integer tryRoundNumber(final String raw) {
        try {
            return Integer.valueOf(raw.trim());
        } catch (final RuntimeException ex) {
            if (raw != null && raw.toLowerCase(Locale.ROOT).startsWith("round")) {
                try {
                    return Integer.valueOf(raw.substring(5).trim());
                } catch (final RuntimeException ignored) {
                    return null;
                }
            }
            return null;
        }
    }

    /**
     * Rounds must be unique and contiguous from 1 (1..N): the runtime advances
     * by {@code round + 1} and treats "next round missing" as victory, so a
     * gap such as [1, 3] would silently skip content and end the game early.
     * {@code where} is the YAML key path ({@code rounds} or
     * {@code rounds-by-difficulty.<key>}) included in errors.
     */
    private static void validateRounds(final List<RoundDefinition> rounds, final String where) {
        for (int i = 0; i < rounds.size(); i++) {
            final int expected = i + 1;
            final int actual = rounds.get(i).number();
            if (actual != expected) {
                throw new IllegalArgumentException(where + " must be unique and contiguous from 1; expected round "
                        + expected + " but found " + actual);
            }
        }
    }

    /**
     * M2 playability placeholder waves (5/1, 7/2, 9/3 aliens/eye hunters).
     * These are NOT the archived AA numbers. Since P1 this is an explicit test
     * utility only: the map loader never injects it, so a map without
     * {@code rounds} / {@code rounds-by-difficulty} is rejected.
     */
    public static List<RoundDefinition> defaultM2Rounds() {
        final List<RoundDefinition> rounds = new ArrayList<>();
        rounds.add(round(1, 5, 1));
        rounds.add(round(2, 7, 2));
        rounds.add(round(3, 9, 3));
        return List.copyOf(rounds);
    }

    private static RoundDefinition round(final int number, final int aliens, final int eyeHunters) {
        final EnumMap<ZombieKind, Integer> counts = new EnumMap<>(ZombieKind.class);
        counts.put(ZombieKind.ALIEN, aliens);
        counts.put(ZombieKind.EYE_HUNTER, eyeHunters);
        return new RoundDefinition(number, counts);
    }

    // ---------------------------------------------------------------- helpers

    private static BlockPos blockPos(final Object raw, final String where) {
        if (raw == null) {
            throw new IllegalArgumentException(where + " is missing");
        }
        if (raw instanceof List<?> list) {
            if (list.size() < 3) {
                throw new IllegalArgumentException(where + " must be [x, y, z]");
            }
            return new BlockPos((int) number(list.get(0), where + "[0]", 0.0),
                    (int) number(list.get(1), where + "[1]", 0.0),
                    (int) number(list.get(2), where + "[2]", 0.0));
        }
        if (raw instanceof String text) {
            final String[] parts = text.trim().split("[,\\s]+");
            if (parts.length >= 3) {
                try {
                    return new BlockPos(Integer.parseInt(parts[0]), Integer.parseInt(parts[1]),
                            Integer.parseInt(parts[2]));
                } catch (final NumberFormatException ex) {
                    throw new IllegalArgumentException(where + " has invalid coordinates: " + text);
                }
            }
        }
        final Map<String, Object> map = asMap(raw, where);
        return new BlockPos((int) number(map.get("x"), where + ".x"),
                (int) number(map.get("y"), where + ".y"),
                (int) number(map.get("z"), where + ".z"));
    }

    private static List<BlockPos> blockList(final Object raw, final String where) {
        if (raw == null) {
            throw new IllegalArgumentException(where + " is missing");
        }
        final List<?> list = asList(raw, where);
        if (list.isEmpty()) {
            throw new IllegalArgumentException(where + " must not be empty");
        }
        final List<BlockPos> result = new ArrayList<>(list.size());
        for (int i = 0; i < list.size(); i++) {
            result.add(blockPos(list.get(i), where + "[" + i + "]"));
        }
        return result;
    }

    @SuppressWarnings("unchecked")
    private static Map<String, Object> asMap(final Object raw, final String where) {
        if (!(raw instanceof Map<?, ?> map)) {
            throw new IllegalArgumentException(where + " must be a map, got: "
                    + (raw == null ? "null" : raw.getClass().getSimpleName()));
        }
        final Map<String, Object> result = new LinkedHashMap<>();
        for (final Map.Entry<?, ?> entry : map.entrySet()) {
            result.put(String.valueOf(entry.getKey()), entry.getValue());
        }
        return result;
    }

    private static List<?> asList(final Object raw, final String where) {
        if (raw instanceof List<?> list) {
            return list;
        }
        throw new IllegalArgumentException(where + " must be a list");
    }

    private static String requiredString(final Map<String, Object> map, final String key, final String where) {
        final Object raw = map.get(key);
        if (raw == null || String.valueOf(raw).isBlank()) {
            throw new IllegalArgumentException(where + "." + key + " is required");
        }
        return String.valueOf(raw);
    }

    private static String str(final Object raw, final String fallback) {
        return raw == null ? fallback : String.valueOf(raw);
    }

    private static boolean bool(final Object raw, final String where, final boolean fallback) {
        if (raw == null) {
            return fallback;
        }
        if (raw instanceof Boolean b) {
            return b;
        }
        final String text = String.valueOf(raw).trim().toLowerCase(Locale.ROOT);
        if ("true".equals(text) || "yes".equals(text) || "1".equals(text)) {
            return true;
        }
        if ("false".equals(text) || "no".equals(text) || "0".equals(text)) {
            return false;
        }
        throw new IllegalArgumentException(where + " must be boolean, got: " + raw);
    }

    private static double number(final Object raw, final String where) {
        if (raw == null) {
            throw new IllegalArgumentException(where + " is missing");
        }
        return number(raw, where, Double.NaN);
    }

    private static double number(final Object raw, final String where, final double fallback) {
        if (raw == null) {
            if (Double.isNaN(fallback)) {
                throw new IllegalArgumentException(where + " is missing");
            }
            return fallback;
        }
        if (raw instanceof Number n) {
            final double value = n.doubleValue();
            if (!Double.isFinite(value)) {
                throw new IllegalArgumentException(where + " must be finite");
            }
            return value;
        }
        try {
            final double value = Double.parseDouble(String.valueOf(raw).trim());
            if (!Double.isFinite(value)) {
                throw new IllegalArgumentException(where + " must be finite");
            }
            return value;
        } catch (final NumberFormatException ex) {
            throw new IllegalArgumentException(where + " must be numeric, got: " + raw);
        }
    }
}
