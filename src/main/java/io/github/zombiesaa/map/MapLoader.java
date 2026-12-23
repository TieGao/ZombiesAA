package io.github.zombiesaa.map;

import io.github.zombiesaa.components.ComponentType;
import io.github.zombiesaa.components.LuckyReward;
import io.github.zombiesaa.components.PerkType;
import io.github.zombiesaa.components.WeaponShopRules;
import io.github.zombiesaa.game.GameRules;
import io.github.zombiesaa.weapon.WeaponType;
import io.github.zombiesaa.zombie.ZombieKind;
import org.yaml.snakeyaml.Yaml;

import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.Reader;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.EnumMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

/**
 * Loads {@code maps/<id>.yml} into a {@link MapDefinition}. Pure data parsing,
 * no Bukkit dependency, so the format can be validated offline.
 */
public final class MapLoader {
    private MapLoader() {
    }

    /** Loads a UTF-8 YAML stream. The caller owns/close the stream. */
    public static MapDefinition load(final InputStream input) throws IOException {
        if (input == null) {
            throw new IOException("map YAML stream is null");
        }
        try (Reader reader = new InputStreamReader(input, StandardCharsets.UTF_8)) {
            final Object loaded = new Yaml().load(reader);
            return fromRoot(asMap(loaded, "root"));
        }
    }

    /** Parses a YAML document already loaded as a plain Map. */
    public static MapDefinition fromRoot(final Map<String, Object> root) {
        final String id = str(root.get("id"), "aa");
        final String displayName = str(root.get("display-name"), str(root.get("name"), id));
        final String world = str(root.get("world"), "ZombiesAA");

        final Map<String, Object> spawnMap = asMap(root.get("spawn"), "spawn");
        final SpawnPos spawn = new SpawnPos(
                number(spawnMap.get("x"), "spawn.x"),
                number(spawnMap.get("y"), "spawn.y"),
                number(spawnMap.get("z"), "spawn.z"),
                (float) number(spawnMap.get("yaw"), "spawn.yaw", 0.0),
                (float) number(spawnMap.get("pitch"), "spawn.pitch", 0.0));
        final boolean spawnConfirmed = bool(spawnMap.get("confirmed"), "spawn.confirmed", false);
        final String spawnNote = str(spawnMap.get("note"), "");

        final int maxPlayers = (int) number(root.get("max-players"), "max-players", 4.0);
        final List<DoorDefinition> doors = parseDoors(root.get("doors"));
        final List<WindowDefinition> windows = parseWindows(root.get("windows"));
        final List<SpawnPointDefinition> spawnPoints = parseSpawnPoints(root.get("spawn-points"));
        final List<SpawnPos> giantSpawnPoints = parseSpawnPosList(root.get("giant-spawn-points"), "giant-spawn-points");
        final List<SpawnPos> ghastSpawnPoints = parseSpawnPosList(root.get("ghast-spawn-points"), "ghast-spawn-points");
        final Object roundsRaw = root.get("rounds");
        List<RoundDefinition> rounds = parseRounds(roundsRaw);
        if (rounds.isEmpty()) {
            if (roundsRaw != null) {
                // An explicitly present but empty rounds list must not silently
                // start a 3-round M2 placeholder game.
                throw new IllegalArgumentException(
                        "rounds must not be empty when present (omit the key to use the M2 fallback)");
            }
            rounds = defaultM2Rounds();
        }
        validateRounds(rounds);
        final List<ComponentDefinition> components = parseComponents(root.get("components"));
        final List<String> luckyChestPool = parseLuckyChestPool(root.get("lucky-chest-pool"));
        return new MapDefinition(id, displayName, world, spawn, spawnConfirmed, spawnNote,
                maxPlayers, doors, windows, spawnPoints, rounds, components, luckyChestPool, giantSpawnPoints,
                ghastSpawnPoints);
    }

    /**
     * Default AA Lucky Chest pool: both AA skills + the six weapons that are
     * NOT sold at a normal shop. 2026-12-20 10:53 user feedback: "Lucky Chest
     * 不应该包含已经正常售卖的武器 比如普通步枪 霰弹枪" — the base Rifle and
     * Shotgun have 500 G shops at the Park Entrance, so they are excluded.
     */
    public static List<String> defaultLuckyChestPool() {
        return List.of("skill:heal", "skill:lightning_rod",
                "weapon:flamethrower", "weapon:gold_digger", "weapon:puncher", "weapon:zapper",
                "weapon:rainbow_rifle", "weapon:double_barrel_shotgun");
    }

    // -------------------------------------------------------------- components

    private static List<ComponentDefinition> parseComponents(final Object raw) {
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
            return defaultLuckyChestPool();
        }
        final List<?> list = asList(raw, "lucky-chest-pool");
        if (list.isEmpty()) {
            throw new IllegalArgumentException("lucky-chest-pool must not be empty");
        }
        final List<String> result = new ArrayList<>();
        final Set<String> seen = new HashSet<>();
        for (int i = 0; i < list.size(); i++) {
            final String token = String.valueOf(list.get(i));
            final LuckyReward reward = LuckyReward.parse(token);
            if (seen.add(reward.token())) {
                result.add(reward.token());
            }
        }
        return result;
    }

    /**
     * Rounds must be unique and contiguous from 1 (1..N): the runtime advances
     * by {@code round + 1} and treats "next round missing" as victory, so a
     * gap such as [1, 3] would silently skip content and end the game early.
     */
    private static void validateRounds(final List<RoundDefinition> rounds) {
        for (int i = 0; i < rounds.size(); i++) {
            final int expected = i + 1;
            final int actual = rounds.get(i).number();
            if (actual != expected) {
                throw new IllegalArgumentException("rounds must be unique and contiguous from 1; expected round "
                        + expected + " but found " + actual);
            }
        }
    }

    // ------------------------------------------------------------------ doors

    private static List<DoorDefinition> parseDoors(final Object raw) {
        final List<DoorDefinition> result = new ArrayList<>();
        if (raw == null) {
            return result;
        }
        final List<?> list = asList(raw, "doors");
        for (int i = 0; i < list.size(); i++) {
            final String where = "doors[" + i + "]";
            final Map<String, Object> map = asMap(list.get(i), where);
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

    private static List<WindowDefinition> parseWindows(final Object raw) {
        final List<WindowDefinition> result = new ArrayList<>();
        if (raw == null) {
            return result;
        }
        final List<?> list = asList(raw, "windows");
        for (int i = 0; i < list.size(); i++) {
            final String where = "windows[" + i + "]";
            final Map<String, Object> map = asMap(list.get(i), where);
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

    private static List<SpawnPointDefinition> parseSpawnPoints(final Object raw) {
        final List<SpawnPointDefinition> result = new ArrayList<>();
        if (raw == null) {
            return result;
        }
        if (raw instanceof List<?> list) {
            for (int i = 0; i < list.size(); i++) {
                result.add(parseSpawnPoint(list.get(i), "spawn-points[" + i + "]", ""));
            }
            return result;
        }
        if (raw instanceof Map<?, ?> rawMap) {
            final Map<String, Object> map = asMap(rawMap, "spawn-points");
            if (map.containsKey("x") && map.containsKey("y") && map.containsKey("z")) {
                result.add(parseSpawnPoint(map, "spawn-points", ""));
                return result;
            }
            // Also accept the older shorthand {round1: [[x,y,z], ...]}.
            for (final Map.Entry<String, Object> entry : map.entrySet()) {
                final Object value = entry.getValue();
                if (value instanceof List<?> points) {
                    for (int i = 0; i < points.size(); i++) {
                        result.add(parseSpawnPoint(points.get(i),
                                "spawn-points." + entry.getKey() + "[" + i + "]",
                                entry.getKey()));
                    }
                } else if (value instanceof Map<?, ?>) {
                    result.add(parseSpawnPoint(value,
                            "spawn-points." + entry.getKey(), entry.getKey()));
                }
            }
            return result;
        }
        throw new IllegalArgumentException("spawn-points must be a list or map");
    }

    private static SpawnPointDefinition parseSpawnPoint(final Object raw, final String where,
                                                        final String defaultNote) {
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
    private static List<SpawnPos> parseSpawnPosList(final Object raw, final String key) {
        final List<SpawnPos> result = new ArrayList<>();
        if (raw == null) {
            return result;
        }
        final List<?> list = asList(raw, key);
        for (int i = 0; i < list.size(); i++) {
            final String where = key + "[" + i + "]";
            final Map<String, Object> m = asMap(list.get(i), where);
            result.add(new SpawnPos(number(m.get("x"), where + ".x"), number(m.get("y"), where + ".y"),
                    number(m.get("z"), where + ".z"), 0.0f, 0.0f));
        }
        return result;
    }

    // ------------------------------------------------------------------ rounds

    private static List<RoundDefinition> parseRounds(final Object raw) {
        final List<RoundDefinition> result = new ArrayList<>();
        if (raw == null) {
            return result;
        }
        if (raw instanceof List<?> list) {
            for (int i = 0; i < list.size(); i++) {
                final String where = "rounds[" + i + "]";
                final Map<String, Object> map = asMap(list.get(i), where);
                final int number = wholeNumber(map.get("round"), where + ".round");
                final String note = str(map.get("note"), "");
                if (map.containsKey("waves")) {
                    // M5 multi-wave schema: waves: [{at: 10, zombies: {...}}, ...]
                    final List<WaveDefinition> waves = parseWaves(map.get("waves"), where + ".waves");
                    final RoundDefinition round = new RoundDefinition(number, waves, note);
                    if (map.containsKey("total")) {
                        // Optional documentation/cross-check field: the archived
                        // table's round total must equal the sum of the waves.
                        final int declared = wholeNumber(map.get("total"), where + ".total");
                        if (declared != round.totalZombies()) {
                            throw new IllegalArgumentException(where + ".total=" + declared
                                    + " does not match the sum of its waves (" + round.totalZombies() + ")");
                        }
                    }
                    result.add(round);
                } else {
                    // Legacy M2 schema: one wave released at round start.
                    final Object zombiesRaw = map.containsKey("zombies") ? map.get("zombies") : map.get("mobs");
                    final RoundDefinition round = new RoundDefinition(number,
                            parseZombieCounts(zombiesRaw, where + ".zombies"));
                    result.add(note.isBlank() ? round : new RoundDefinition(number, round.waves(), note));
                }
            }
        } else if (raw instanceof Map<?, ?> rawMap) {
            for (final Map.Entry<?, ?> entry : rawMap.entrySet()) {
                final String key = String.valueOf(entry.getKey());
                final String where = "rounds." + key;
                if ("round".equals(key)) {
                    continue;
                }
                final Integer number = tryRoundNumber(key);
                if (number == null) {
                    throw new IllegalArgumentException(where + " is not a round number");
                }
                final Object value = entry.getValue();
                if (value instanceof Map<?, ?> m && m.containsKey("waves")) {
                    throw new IllegalArgumentException(where + ": the rounds map form does not support 'waves'; "
                            + "use the list form: rounds: [{round: <n>, waves: [{at: <s>, zombies: {...}}]}]");
                }
                final Map<?, ?> countsMap = value instanceof Map<?, ?> m && m.containsKey("zombies")
                        ? asMap(m.get("zombies"), where + ".zombies") : asMap(value, where);
                result.add(new RoundDefinition(number, parseZombieCounts(countsMap, where)));
            }
        } else {
            throw new IllegalArgumentException("rounds must be a list or map");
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
    private static List<WaveDefinition> parseWaves(final Object raw, final String where) {
        final List<?> list = asList(raw, where);
        if (list.isEmpty()) {
            throw new IllegalArgumentException(where + " must not be empty");
        }
        final List<WaveDefinition> result = new ArrayList<>(list.size());
        int previousAt = -1;
        for (int i = 0; i < list.size(); i++) {
            final String waveWhere = where + "[" + i + "]";
            final Map<String, Object> map = asMap(list.get(i), waveWhere);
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
     * M2 playability placeholder waves (5/1, 7/2, 9/3 aliens/eye hunters).
     * These are NOT the archived AA numbers; {@code maps/aa.yml} now provides
     * the real R1–R30 table. This fallback only keeps an older map file
     * bootable.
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
