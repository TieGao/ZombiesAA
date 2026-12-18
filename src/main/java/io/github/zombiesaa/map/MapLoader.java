package io.github.zombiesaa.map;

import io.github.zombiesaa.game.GameRules;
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
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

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
        List<RoundDefinition> rounds = parseRounds(root.get("rounds"));
        if (rounds.isEmpty()) {
            rounds = defaultM2Rounds();
        }
        validateRounds(rounds);
        return new MapDefinition(id, displayName, world, spawn, spawnConfirmed, spawnNote,
                maxPlayers, doors, windows, spawnPoints, rounds);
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
            result.add(new DoorDefinition(id, name, cost, trigger, blocks,
                    bool(map.get("confirmed"), where + ".confirmed", false),
                    str(map.get("evidence"), "")));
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
            Object boardRaw = map.get("board-block");
            if (boardRaw == null) {
                boardRaw = map.get("board_block");
            }
            if (boardRaw == null) {
                boardRaw = map.get("material");
            }
            final String boardBlock = boardRaw == null ? "" : String.valueOf(boardRaw).trim();
            result.add(new WindowDefinition(id, area, trigger, blocks, boardBlock,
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
                final int number = (int) number(map.get("round"), where + ".round");
                final Object zombiesRaw = map.containsKey("zombies") ? map.get("zombies") : map.get("mobs");
                result.add(new RoundDefinition(number, parseZombieCounts(zombiesRaw, where + ".zombies")));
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

    private static Map<ZombieKind, Integer> parseZombieCounts(final Object raw, final String where) {
        final Map<String, Object> map = asMap(raw, where);
        final EnumMap<ZombieKind, Integer> result = new EnumMap<>(ZombieKind.class);
        for (final Map.Entry<String, Object> entry : map.entrySet()) {
            final ZombieKind kind = ZombieKind.byId(entry.getKey());
            if (kind == null) {
                throw new IllegalArgumentException(where + ": unknown zombie kind '" + entry.getKey() + "'");
            }
            final int count = (int) number(entry.getValue(), where + "." + entry.getKey());
            if (count <= 0) {
                throw new IllegalArgumentException(where + "." + entry.getKey() + " must be > 0");
            }
            result.put(kind, count);
        }
        return result;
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
     * M2 playability placeholder waves. The archive only confirms that R1
     * contains Alien + Eye Hunter; exact counts are not recorded. Real round
     * tables belong to M5. {@code maps/aa.yml} should normally provide
     * {@code rounds}; this fallback keeps an older map file bootable.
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
