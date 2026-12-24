package io.github.zombiesaa.map;

import io.github.zombiesaa.core.map.AreaDefinition;
import io.github.zombiesaa.core.map.MapKind;
import io.github.zombiesaa.core.map.StartArea;
import io.github.zombiesaa.core.map.ZombieStatOverride;
import io.github.zombiesaa.core.session.GameDifficulty;
import org.yaml.snakeyaml.Yaml;

import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;

/**
 * Strict-schema and data-model tests for MapLoader v2 (R1-03/R1-05/R1-06):
 * required fields, no silent AA defaults, unknown-key warnings, old-yaml
 * compatibility, AA yml explicitness, areas round-trip, rounds-by-difficulty
 * validation and the zombie-stats / zombie-skins data model.
 */
public final class MapLoaderStrictSelfTest {
    private static int passed = 0;

    private static void check(final boolean ok, final String name) {
        if (!ok) {
            throw new AssertionError("FAIL: " + name);
        }
        passed++;
    }

    private static void eq(final long expected, final long actual, final String name) {
        if (expected != actual) {
            throw new AssertionError("FAIL: " + name + " (expected=" + expected + ", actual=" + actual + ")");
        }
        passed++;
    }

    private static void eq(final Object expected, final Object actual, final String name) {
        if (!Objects.equals(expected, actual)) {
            throw new AssertionError("FAIL: " + name + " (expected=" + expected + ", actual=" + actual + ")");
        }
        passed++;
    }

    private static <T extends Throwable> void expectThrows(final Class<T> expected, final Runnable action,
                                                           final String name) {
        try {
            action.run();
        } catch (final Throwable thrown) {
            if (expected.isInstance(thrown)) {
                passed++;
                return;
            }
            throw new AssertionError("FAIL: " + name + " threw " + thrown.getClass().getName() + ": " + thrown, thrown);
        }
        throw new AssertionError("FAIL: " + name + " did not throw " + expected.getName());
    }

    private static void expectError(final String messageFragment, final Runnable action, final String name) {
        try {
            action.run();
        } catch (final IllegalArgumentException ex) {
            if (ex.getMessage() == null || !ex.getMessage().contains(messageFragment)) {
                throw new AssertionError("FAIL: " + name + " message '" + ex.getMessage()
                        + "' does not contain '" + messageFragment + "'", ex);
            }
            passed++;
            return;
        } catch (final Throwable thrown) {
            throw new AssertionError("FAIL: " + name + " threw " + thrown.getClass().getName() + ": " + thrown, thrown);
        }
        throw new AssertionError("FAIL: " + name + " did not throw IllegalArgumentException");
    }

    private record Loaded(MapDefinition map, List<String> warnings) {
    }

    private static Loaded load(final Map<String, Object> root) {
        final List<String> warnings = new ArrayList<>();
        final MapDefinition map = MapLoader.fromRoot(root, warnings::add);
        return new Loaded(map, warnings);
    }

    private static boolean hasWarning(final List<String> warnings, final String fragment) {
        for (final String warning : warnings) {
            if (warning != null && warning.contains(fragment)) {
                return true;
            }
        }
        return false;
    }

    // ------------------------------------------------------------- fixtures

    private static Map<String, Object> spawn() {
        final Map<String, Object> spawn = new LinkedHashMap<>();
        spawn.put("x", 0);
        spawn.put("y", 64);
        spawn.put("z", 0);
        return spawn;
    }

    private static Map<String, Object> legacyRound(final int number, final int aliens) {
        final Map<String, Object> round = new LinkedHashMap<>();
        round.put("round", number);
        round.put("zombies", Map.of("alien", aliens));
        return round;
    }

    private static Map<String, Object> waveRound(final int number, final int... counts) {
        final List<Map<String, Object>> waves = new ArrayList<>();
        for (int i = 0; i < counts.length; i++) {
            final Map<String, Object> wave = new LinkedHashMap<>();
            wave.put("at", i * 10);
            wave.put("zombies", Map.of("alien", counts[i]));
            waves.add(wave);
        }
        final Map<String, Object> round = new LinkedHashMap<>();
        round.put("round", number);
        round.put("waves", waves);
        return round;
    }

    /** A valid minimal old-style map: known id alias (kind inferred), legacy round list, no pool/areas. */
    private static Map<String, Object> minimalRoot() {
        final Map<String, Object> root = new LinkedHashMap<>();
        root.put("id", "de");
        root.put("world", "TestWorld");
        root.put("spawn", spawn());
        root.put("rounds", List.of(legacyRound(1, 2)));
        return root;
    }

    private static Map<String, Object> minimalAaRoot() {
        final Map<String, Object> root = minimalRoot();
        root.put("id", "aa");
        return root;
    }

    private static Map<String, Object> roundMap(final int round, final int aliens) {
        final Map<String, Object> map = new LinkedHashMap<>();
        map.put("round", round);
        map.put("zombies", Map.of("alien", aliens));
        return map;
    }

    // -------------------------------------------------- old yml compatibility

    private static void testOldYmlCompatibility() {
        final LinkedHashMap<String, Object> root = new LinkedHashMap<>();
        root.put("id", "de");
        root.put("world", "TestWorld");
        root.put("spawn", spawn());
        final LinkedHashMap<String, Object> round = new LinkedHashMap<>();
        round.put("round", 1);
        round.put("zombies", Map.of("alien", 2, "eye_hunter", 1));
        root.put("rounds", List.of(round));

        final Loaded loaded = load(root);
        final MapDefinition map = loaded.map();
        eq(List.of(), loaded.warnings(), "old minimal yml produces no warnings");
        eq("de", map.id(), "old yml id loaded");
        eq("de", map.displayName(), "display-name defaults to id");
        eq("TestWorld", map.world(), "old yml world loaded");
        eq(MapKind.DE, map.kind(), "kind inferred from known id alias de");
        eq(4, map.maxPlayers(), "max-players defaults to 4");
        eq(0.0, map.spawn().x(), "spawn.x");
        eq(64.0, map.spawn().y(), "spawn.y");
        eq(0.0, map.spawn().z(), "spawn.z");
        eq(0.0, (double) map.spawn().yaw(), "spawn.yaw defaults to 0");
        eq(0.0, (double) map.spawn().pitch(), "spawn.pitch defaults to 0");
        check(!map.spawnConfirmed(), "spawn.confirmed defaults to false");
        eq("", map.spawnNote(), "spawn.note defaults to empty");
        check(map.doors().isEmpty() && map.windows().isEmpty() && map.spawnPoints().isEmpty(),
                "absent doors/windows/spawn-points are empty");
        check(map.giantSpawnPoints().isEmpty() && map.ghastSpawnPoints().isEmpty(),
                "absent giant/ghast spawn points are empty");
        check(map.areas().isEmpty() && map.startAreas().isEmpty(), "absent areas/start-areas are empty");
        check(map.zombieStats().isEmpty() && map.zombieSkins().isEmpty(), "absent zombie overrides are empty");
        eq(List.of(), map.luckyChestPool(), "absent lucky-chest-pool is empty (no implicit AA pool)");
        eq(1, map.rounds().size(), "old legacy rounds list loaded");
        eq(3, map.round(1).orElseThrow().totalZombies(), "legacy one-wave round total");
        eq(1, map.round(1).orElseThrow().waveCount(), "legacy round has one wave");
        eq(0, map.round(1).orElseThrow().lastWaveSeconds(), "legacy round wave at t=0");
        for (final GameDifficulty difficulty : GameDifficulty.values()) {
            eq(map.rounds(), map.rounds(difficulty), "single base table applies to " + difficulty);
        }

        // Old map-form rounds: {1: {zombies: {...}}, 2: {...}} still accepted.
        final Map<String, Object> mapForm = new LinkedHashMap<>();
        mapForm.put("1", Map.of("zombies", Map.of("alien", 2)));
        mapForm.put("2", Map.of("alien", 3, "eye_hunter", 1));
        final Map<String, Object> mapFormRoot = minimalRoot();
        mapFormRoot.put("rounds", mapForm);
        final MapDefinition mapFormLoaded = load(mapFormRoot).map();
        eq(2, mapFormLoaded.rounds().size(), "legacy rounds map form loaded two rounds");
        eq(1, mapFormLoaded.round(1).orElseThrow().number(), "map-form round numbers sorted");
        eq(2, mapFormLoaded.round(2).orElseThrow().number(), "map-form second round sorted");
        eq(4, mapFormLoaded.round(2).orElseThrow().totalZombies(), "map-form round 2 total");

        // Legacy display-name alias `name` is still accepted (and not warned).
        final Map<String, Object> namedRoot = minimalRoot();
        namedRoot.put("name", "Legacy Map Name");
        final Loaded named = load(namedRoot);
        eq("Legacy Map Name", named.map().displayName(), "legacy name alias used as display-name");
        eq(List.of(), named.warnings(), "legacy name key is known and not warned");

        // kind inference from every known id alias / canonical id.
        final Map<String, MapKind> aliases = new LinkedHashMap<>();
        aliases.put("aa", MapKind.AA);
        aliases.put("alien_arcadium", MapKind.AA);
        aliases.put("alienarcadium", MapKind.AA);
        aliases.put("de", MapKind.DE);
        aliases.put("deadend", MapKind.DE);
        aliases.put("dead_end", MapKind.DE);
        aliases.put("bb", MapKind.BB);
        aliases.put("badblood", MapKind.BB);
        aliases.put("bad_blood", MapKind.BB);
        aliases.put("pr", MapKind.PR);
        aliases.put("prison", MapKind.PR);
        for (final Map.Entry<String, MapKind> entry : aliases.entrySet()) {
            final Map<String, Object> aliasRoot = minimalRoot();
            aliasRoot.put("id", entry.getKey());
            eq(entry.getValue(), load(aliasRoot).map().kind(),
                    "kind inferred from known id alias '" + entry.getKey() + "'");
        }
    }

    // ------------------------------------------------------ required fields

    private static void testRequiredFieldsRejected() {
        final Map<String, Object> noId = minimalRoot();
        noId.remove("id");
        expectError("id", () -> load(noId), "missing id includes key path");
        final Map<String, Object> blankId = minimalRoot();
        blankId.put("id", "   ");
        expectError("id", () -> load(blankId), "blank id rejected");

        final Map<String, Object> noWorld = minimalRoot();
        noWorld.remove("world");
        expectError("world", () -> load(noWorld), "missing world is rejected (no ZombiesAA default)");
        final Map<String, Object> blankWorld = minimalRoot();
        blankWorld.put("world", " ");
        expectError("world", () -> load(blankWorld), "blank world rejected");

        final Map<String, Object> noSpawn = minimalRoot();
        noSpawn.remove("spawn");
        expectError("spawn", () -> load(noSpawn), "missing spawn rejected");
        final Map<String, Object> noSpawnX = minimalRoot();
        final Map<String, Object> spawnWithoutX = spawn();
        spawnWithoutX.remove("x");
        noSpawnX.put("spawn", spawnWithoutX);
        expectError("spawn.x", () -> load(noSpawnX), "missing spawn.x includes key path");
        final Map<String, Object> badSpawnY = minimalRoot();
        final Map<String, Object> spawnBadY = spawn();
        spawnBadY.put("y", "high");
        badSpawnY.put("spawn", spawnBadY);
        expectError("spawn.y", () -> load(badSpawnY), "non-numeric spawn.y includes key path");

        final Map<String, Object> unknownIdNoKind = minimalRoot();
        unknownIdNoKind.put("id", "test");
        expectError("kind", () -> load(unknownIdNoKind), "unknown id without kind rejected");
        final Map<String, Object> unknownKind = minimalRoot();
        unknownKind.put("kind", "nope");
        expectError("kind", () -> load(unknownKind), "unknown explicit kind rejected even with known id");
        final Map<String, Object> unknownKindSentence = minimalRoot();
        unknownKindSentence.put("kind", "nightmare");
        expectError("kind", () -> load(unknownKindSentence), "unknown explicit kind message carries key");

        final Map<String, Object> noRounds = minimalRoot();
        noRounds.remove("rounds");
        expectError("rounds", () -> load(noRounds), "missing rounds and rounds-by-difficulty rejected");
        final Map<String, Object> emptyRounds = minimalRoot();
        emptyRounds.put("rounds", List.of());
        expectError("rounds", () -> load(emptyRounds), "explicitly empty rounds rejected");
        final Map<String, Object> emptyDifficulty = minimalRoot();
        emptyDifficulty.remove("rounds");
        emptyDifficulty.put("rounds-by-difficulty", Map.of());
        expectError("rounds", () -> load(emptyDifficulty), "empty rounds-by-difficulty without base rejected");
        final Map<String, Object> badRoundsType = minimalRoot();
        badRoundsType.put("rounds", "one");
        expectError("rounds must be a list or map", () -> load(badRoundsType), "non-list/map rounds rejected");

        // A known id with no kind is valid (inference) - sanity check after the error probes.
        eq(MapKind.DE, load(minimalRoot()).map().kind(), "known id without kind still loads");
    }

    // ------------------------------------------------- no silent AA defaults

    private static void testNoSilentAaDefaults() {
        final Loaded noPool = load(minimalRoot());
        eq(List.of(), noPool.map().luckyChestPool(),
                "missing lucky-chest-pool gives an empty pool, not defaultLuckyChestPool");
        eq(List.of(), noPool.warnings(), "missing lucky-chest-pool does not warn");

        final Map<String, Object> withPool = minimalRoot();
        withPool.put("lucky-chest-pool", List.of("skill:heal", "weapon:zapper"));
        final MapDefinition poolMap = load(withPool).map();
        eq(List.of("skill:heal", "weapon:zapper"), poolMap.luckyChestPool(), "explicit pool parsed in order");

        final Map<String, Object> badPool = minimalRoot();
        badPool.put("lucky-chest-pool", List.of("weapon:no_such_gun"));
        expectError("lucky-chest-pool[0]", () -> load(badPool), "invalid lucky reward carries key path");
        final Map<String, Object> emptyPool = minimalRoot();
        emptyPool.put("lucky-chest-pool", List.of());
        expectError("lucky-chest-pool", () -> load(emptyPool), "explicitly empty pool rejected");

        // defaultM2Rounds remains available as an explicit utility, never a loader fallback.
        eq(3, MapLoader.defaultM2Rounds().size(), "defaultM2Rounds explicit utility still has 3 rounds");
        final Map<String, Object> noRounds = minimalRoot();
        noRounds.remove("rounds");
        expectError("rounds", () -> load(noRounds), "loader does not inject defaultM2Rounds when rounds absent");
        eq(8, MapLoader.defaultLuckyChestPool().size(), "defaultLuckyChestPool explicit utility still has 8 tokens");
    }

    // ---------------------------------------------------- unknown-key warnings

    private static void testUnknownKeyWarnings() {
        final Map<String, Object> topUnknown = minimalRoot();
        topUnknown.put("unknown-top", 1);
        final Loaded top = load(topUnknown);
        check(hasWarning(top.warnings(), "unknown-top"), "unknown top-level key reported to warning sink");
        eq(1, top.map().rounds().size(), "unknown top-level key does not fail the load");

        final Map<String, Object> nested = minimalRoot();
        final Map<String, Object> nestedSpawn = spawn();
        nestedSpawn.put("bogus", 1);
        nested.put("spawn", nestedSpawn);
        final LinkedHashMap<String, Object> door = new LinkedHashMap<>();
        door.put("id", "d");
        door.put("trigger", Map.of("x", 0, "y", 64, "z", 0));
        door.put("blocks", List.of(List.of(1, 64, 0)));
        door.put("extra", 1);
        nested.put("doors", List.of(door));
        final LinkedHashMap<String, Object> window = new LinkedHashMap<>();
        window.put("id", "w");
        window.put("trigger", Map.of("x", 0, "y", 64, "z", 0));
        window.put("blocks", List.of(List.of(1, 64, 0)));
        window.put("mystery", 1);
        nested.put("windows", List.of(window));
        final LinkedHashMap<String, Object> spawnPoint = new LinkedHashMap<>();
        spawnPoint.put("x", 1);
        spawnPoint.put("y", 64);
        spawnPoint.put("z", 1);
        spawnPoint.put("weird", 1);
        nested.put("spawn-points", List.of(spawnPoint));
        final LinkedHashMap<String, Object> giant = new LinkedHashMap<>();
        giant.put("x", 1);
        giant.put("y", 64);
        giant.put("z", 1);
        giant.put("oops", 1);
        nested.put("giant-spawn-points", List.of(giant));
        final LinkedHashMap<String, Object> ghast = new LinkedHashMap<>();
        ghast.put("x", 1);
        ghast.put("y", 64);
        ghast.put("z", 1);
        ghast.put("oops2", 1);
        nested.put("ghast-spawn-points", List.of(ghast));
        final LinkedHashMap<String, Object> component = new LinkedHashMap<>();
        component.put("id", "c");
        component.put("type", "lucky_chest");
        component.put("trigger", Map.of("x", 1, "y", 64, "z", 1));
        component.put("spooky", 1);
        nested.put("components", List.of(component));
        final LinkedHashMap<String, Object> wave = new LinkedHashMap<>();
        wave.put("at", 0);
        wave.put("zombies", Map.of("alien", 1));
        wave.put("whence", 1);
        final LinkedHashMap<String, Object> round = new LinkedHashMap<>();
        round.put("round", 1);
        round.put("waves", List.of(wave));
        round.put("huh", 1);
        nested.put("rounds", List.of(round));
        final LinkedHashMap<String, Object> area = new LinkedHashMap<>();
        area.put("id", "a");
        area.put("name", "A");
        area.put("min-x", 0);
        area.put("max-x", 1);
        area.put("min-z", 0);
        area.put("max-z", 1);
        area.put("mystery", 1);
        nested.put("areas", List.of(area));
        final LinkedHashMap<String, Object> stat = new LinkedHashMap<>();
        stat.put("kind", "alien");
        stat.put("hp", Map.of(1, 20));
        stat.put("mystery", 1);
        nested.put("zombie-stats", List.of(stat));

        final Loaded loaded = load(nested);
        final List<String> warnings = loaded.warnings();
        for (final String path : List.of(
                "spawn.bogus", "doors[0].extra", "windows[0].mystery", "spawn-points[0].weird",
                "giant-spawn-points[0].oops", "ghast-spawn-points[0].oops2", "components[0].spooky",
                "rounds[0].huh", "rounds[0].waves[0].whence", "areas[0].mystery", "zombie-stats[0].mystery")) {
            check(hasWarning(warnings, path), "unknown nested key warning carries path: " + path);
        }
        eq(1, loaded.map().rounds().size(), "unknown nested keys do not fail the load");
        eq(1, loaded.map().areas().size(), "area with unknown nested key still loads");

        // The no-sink overload tolerates unknown keys silently.
        final Map<String, Object> noSink = minimalRoot();
        noSink.put("unknown-top", 1);
        eq(1, MapLoader.fromRoot(noSink).rounds().size(), "no-sink overload ignores unknown keys");
    }

    // --------------------------------------------------------- AA yml checks

    private static void testAaYmlExplicitFields() throws Exception {
        final Path aa = Path.of("plugin", "src", "main", "resources", "maps", "aa.yml");
        check(Files.exists(aa), "bundled aa.yml exists: " + aa.toAbsolutePath());
        final List<String> warnings = new ArrayList<>();
        final MapDefinition map;
        try (InputStream in = Files.newInputStream(aa)) {
            map = MapLoader.load(in, warnings::add);
        }
        eq(List.of(), warnings, "bundled aa.yml loads without warnings (all keys known)");
        eq("aa", map.id(), "aa.yml id");
        eq(MapKind.AA, map.kind(), "aa.yml has explicit kind alien_arcadium");
        eq("Alien Arcadium", map.displayName(), "aa.yml display-name unchanged");
        eq("ZombiesAA", map.world(), "aa.yml world unchanged");
        eq(105, map.rounds().size(), "aa.yml base rounds 105");
        eq(105, map.maxRound(), "aa.yml maxRound 105");
        for (final GameDifficulty difficulty : GameDifficulty.values()) {
            eq(105, map.rounds(difficulty).size(), "aa.yml rounds(" + difficulty + ") 105");
            eq(map.rounds(), map.rounds(difficulty), "aa.yml base rounds apply to " + difficulty);
            eq(105, map.maxRound(difficulty), "aa.yml maxRound(" + difficulty + ") 105");
        }
        eq(8, map.luckyChestPool().size(), "aa.yml declares the explicit 8-token Lucky Chest pool");
        eq(MapLoader.defaultLuckyChestPool(), map.luckyChestPool(),
                "aa.yml explicit pool equals the historical AA default list");
        check(!map.luckyChestPool().isEmpty(), "aa.yml pool is not silently missing");

        eq(List.of(
                new AreaDefinition("bumper_cars", "Bumper Cars", "碰碰车", 15, 28, -9, 7),
                new AreaDefinition("ferris_wheel", "Ferris Wheel", "摩天轮", 15, 22, 16, 39),
                new AreaDefinition("roller_coaster", "Roller Coaster", "过山车", -24, -15, 20, 34),
                new AreaDefinition("park_entrance", "Park Entrance", "公园入口", -14, 14, -15, 28)),
                map.areas(), "aa.yml areas load with exact legacy bboxes/names/order");
        eq(List.of(new StartArea("park_entrance")), map.startAreas(), "aa.yml explicit start-areas");
        check(map.isStartArea("park_entrance"), "aa.yml park_entrance is a start area");
        check(!map.isStartArea("bumper_cars"), "aa.yml bumper_cars is not a start area");

        // areas round-trip: MapDefinition -> plain YAML maps -> dumper -> parser -> loader.
        final List<Map<String, Object>> areaMaps = new ArrayList<>();
        for (final AreaDefinition area : map.areas()) {
            final Map<String, Object> m = new LinkedHashMap<>();
            m.put("id", area.id());
            m.put("name", area.name());
            m.put("name-zh", area.nameZh());
            m.put("min-x", area.minX());
            m.put("max-x", area.maxX());
            m.put("min-z", area.minZ());
            m.put("max-z", area.maxZ());
            areaMaps.add(m);
        }
        final String yaml = new Yaml().dump(areaMaps);
        final Object reparsed = new Yaml().load(yaml);
        final Map<String, Object> roundTripRoot = minimalAaRoot();
        roundTripRoot.put("areas", reparsed);
        roundTripRoot.put("start-areas", List.of("Park Entrance"));
        final Loaded roundTrip = load(roundTripRoot);
        eq(List.of(), roundTrip.warnings(), "areas round-trip emits no warnings");
        eq(map.areas(), roundTrip.map().areas(), "areas survive YAML dump/load round-trip");
        eq(List.of(new StartArea("park_entrance")), roundTrip.map().startAreas(),
                "start-areas accept the display form 'Park Entrance' and normalise");
    }

    // -------------------------------------------------- areas loader validation

    private static void testAreaLoaderValidation() {
        final Map<String, Object> withArea = minimalRoot();
        final LinkedHashMap<String, Object> area = new LinkedHashMap<>();
        area.put("id", "lobby_room");
        area.put("name", "Lobby Room");
        area.put("name-zh", "大厅");
        area.put("min-x", -5);
        area.put("max-x", 10);
        area.put("min-z", -3);
        area.put("max-z", 7);
        withArea.put("areas", List.of(area));
        final Loaded loaded = load(withArea);
        eq(List.of(), loaded.warnings(), "valid area emits no warnings");
        eq(List.of(new AreaDefinition("lobby_room", "Lobby Room", "大厅", -5, 10, -3, 7)),
                loaded.map().areas(), "area loaded with negative bounds and Chinese name");
        check(loaded.map().areaAt(-5.0, -3.0).isPresent(), "loaded area is queryable at min corner");
        eq("大厅", loaded.map().areaNameAt(0.0, 0.0, "zh_CN"), "areaNameAt uses loaded area Chinese name");
        eq("Lobby Room", loaded.map().areaNameAt(0.0, 0.0, "en"), "areaNameAt uses loaded area English name");

        final Map<String, Object> noNameZh = minimalRoot();
        final LinkedHashMap<String, Object> areaNoZh = new LinkedHashMap<>(area);
        areaNoZh.remove("name-zh");
        noNameZh.put("areas", List.of(areaNoZh));
        eq(List.of(new AreaDefinition("lobby_room", "Lobby Room", "Lobby Room", -5, 10, -3, 7)),
                load(noNameZh).map().areas(), "name-zh falls back to name");

        final Map<String, Object> missingId = minimalRoot();
        final LinkedHashMap<String, Object> areaNoId = new LinkedHashMap<>(area);
        areaNoId.remove("id");
        missingId.put("areas", List.of(areaNoId));
        expectError("areas[0].id", () -> load(missingId), "area missing id carries key path");
        final Map<String, Object> missingName = minimalRoot();
        final LinkedHashMap<String, Object> areaNoName = new LinkedHashMap<>(area);
        areaNoName.remove("name");
        missingName.put("areas", List.of(areaNoName));
        expectError("areas[0].name", () -> load(missingName), "area missing name carries key path");
        final Map<String, Object> missingMinX = minimalRoot();
        final LinkedHashMap<String, Object> areaNoMinX = new LinkedHashMap<>(area);
        areaNoMinX.remove("min-x");
        missingMinX.put("areas", List.of(areaNoMinX));
        expectError("areas[0].min-x", () -> load(missingMinX), "area missing min-x carries key path");
        final Map<String, Object> fractional = minimalRoot();
        final LinkedHashMap<String, Object> areaFractional = new LinkedHashMap<>(area);
        areaFractional.put("max-x", 10.5);
        fractional.put("areas", List.of(areaFractional));
        expectError("areas[0].max-x", () -> load(fractional), "fractional area bound carries key path");
        final Map<String, Object> inverted = minimalRoot();
        final LinkedHashMap<String, Object> areaInverted = new LinkedHashMap<>(area);
        areaInverted.put("min-x", 20);
        inverted.put("areas", List.of(areaInverted));
        expectError("areas[0]", () -> load(inverted), "min-x > max-x error carries area index path");
        final Map<String, Object> duplicate = minimalRoot();
        duplicate.put("areas", List.of(area, new LinkedHashMap<>(area)));
        expectError("areas[1]", () -> load(duplicate), "duplicate area id error carries index path");
        final Map<String, Object> notList = minimalRoot();
        notList.put("areas", "room");
        expectError("areas must be a list", () -> load(notList), "non-list areas rejected");
        final Map<String, Object> badStart = minimalRoot();
        badStart.put("start-areas", "park_entrance");
        expectError("start-areas must be a list", () -> load(badStart), "non-list start-areas rejected");
        final Map<String, Object> blankStart = minimalRoot();
        blankStart.put("start-areas", List.of(" "));
        expectError("start-areas[0]", () -> load(blankStart), "blank start-area entry carries key path");
    }

    // -------------------------------------------------- rounds-by-difficulty

    private static void testRoundsByDifficultyValidation() {
        final Map<String, Object> canonical = minimalRoot();
        canonical.remove("rounds");
        final Map<String, Object> tables = new LinkedHashMap<>();
        tables.put("ez", List.of(legacyRound(1, 1)));
        tables.put("normal", List.of(waveRound(1, 2, 3), legacyRound(2, 5)));
        tables.put("rip", List.of(waveRound(1, 4, 5, 6), legacyRound(2, 7), legacyRound(3, 8)));
        canonical.put("rounds-by-difficulty", tables);
        final MapDefinition map = load(canonical).map();
        eq(1, map.maxRound(GameDifficulty.EZ), "canonical ez max round");
        eq(2, map.maxRound(GameDifficulty.NORMAL), "canonical normal max round");
        eq(3, map.maxRound(GameDifficulty.RIP), "canonical rip max round");
        eq(5, map.round(1, GameDifficulty.NORMAL).orElseThrow().totalZombies(), "normal R1 total");
        eq(2, map.round(1, GameDifficulty.NORMAL).orElseThrow().waveCount(), "normal R1 waves");
        eq(15, map.round(1, GameDifficulty.RIP).orElseThrow().totalZombies(), "rip R1 total");
        eq(3, map.round(1, GameDifficulty.RIP).orElseThrow().waveCount(), "rip R1 waves");

        // Alias keys map to the same tiers.
        final Map<String, Object> wordAliases = minimalRoot();
        wordAliases.remove("rounds");
        final Map<String, Object> wordTables = new LinkedHashMap<>();
        wordTables.put("easy", List.of(legacyRound(1, 1)));
        wordTables.put("hard", List.of(legacyRound(1, 2), legacyRound(2, 3)));
        wordTables.put("r", List.of(legacyRound(1, 4), legacyRound(2, 5), legacyRound(3, 6)));
        wordAliases.put("rounds-by-difficulty", wordTables);
        final MapDefinition aliased = load(wordAliases).map();
        eq(1, aliased.rounds(GameDifficulty.EZ).size(), "easy -> EZ");
        eq(2, aliased.rounds(GameDifficulty.NORMAL).size(), "hard -> NORMAL");
        eq(3, aliased.rounds(GameDifficulty.RIP).size(), "r -> RIP");

        final Map<String, Object> planAliases = minimalRoot();
        planAliases.remove("rounds");
        final Map<String, Object> planTables = new LinkedHashMap<>();
        planTables.put("N", List.of(legacyRound(1, 1)));
        planTables.put("H", List.of(legacyRound(1, 2), legacyRound(2, 3)));
        planTables.put("R", List.of(legacyRound(1, 4), legacyRound(2, 5), legacyRound(3, 6)));
        planAliases.put("rounds-by-difficulty", planTables);
        final MapDefinition plan = load(planAliases).map();
        eq(1, plan.rounds(GameDifficulty.EZ).size(), "N -> EZ");
        eq(2, plan.rounds(GameDifficulty.NORMAL).size(), "H -> NORMAL");
        eq(3, plan.rounds(GameDifficulty.RIP).size(), "R -> RIP");

        // Conflict: two spellings of the same tier are rejected, never silently overwritten.
        for (final List<String> pair : List.of(List.of("ez", "easy"), List.of("normal", "h"),
                List.of("rip", "r"), List.of("N", "n"))) {
            final Map<String, Object> conflict = minimalRoot();
            conflict.remove("rounds");
            final Map<String, Object> conflictTables = new LinkedHashMap<>();
            conflictTables.put(pair.get(0), List.of(legacyRound(1, 1)));
            conflictTables.put(pair.get(1), List.of(legacyRound(1, 9)));
            conflict.put("rounds-by-difficulty", conflictTables);
            expectError("both map to", () -> load(conflict), "difficulty alias conflict " + pair + " rejected");
        }

        final Map<String, Object> unknownKey = minimalRoot();
        unknownKey.remove("rounds");
        unknownKey.put("rounds-by-difficulty", Map.of("nightmare", List.of(legacyRound(1, 1))));
        expectError("rounds-by-difficulty.nightmare", () -> load(unknownKey),
                "unknown difficulty key carries full key path");
        final Map<String, Object> notMap = minimalRoot();
        notMap.remove("rounds");
        notMap.put("rounds-by-difficulty", List.of(legacyRound(1, 1)));
        expectError("rounds-by-difficulty must be a map", () -> load(notMap),
                "non-map rounds-by-difficulty rejected");
        final Map<String, Object> nullTable = minimalRoot();
        nullTable.remove("rounds");
        final Map<String, Object> nullTables = new LinkedHashMap<>();
        nullTables.put("ez", null);
        nullTable.put("rounds-by-difficulty", nullTables);
        expectError("rounds-by-difficulty.ez", () -> load(nullTable), "null difficulty table carries key path");
        final Map<String, Object> emptyTable = minimalRoot();
        emptyTable.remove("rounds");
        emptyTable.put("rounds-by-difficulty", Map.of("ez", List.of()));
        expectError("rounds-by-difficulty.ez", () -> load(emptyTable), "empty difficulty table carries key path");

        final Map<String, Object> gap = minimalRoot();
        gap.remove("rounds");
        gap.put("rounds-by-difficulty", Map.of("ez", List.of(legacyRound(1, 1), legacyRound(3, 2))));
        expectError("rounds-by-difficulty.ez", () -> load(gap),
                "per-difficulty table gap error carries full key path");
        final Map<String, Object> duplicateRound = minimalRoot();
        duplicateRound.remove("rounds");
        duplicateRound.put("rounds-by-difficulty", Map.of("normal",
                List.of(legacyRound(1, 1), legacyRound(1, 2))));
        expectError("rounds-by-difficulty.normal", () -> load(duplicateRound),
                "per-difficulty duplicate rounds error carries full key path");

        final Map<String, Object> badTotal = minimalRoot();
        badTotal.remove("rounds");
        final Map<String, Object> totalRound = waveRound(1, 2);
        totalRound.put("total", 5);
        badTotal.put("rounds-by-difficulty", Map.of("ez", List.of(totalRound)));
        expectError("rounds-by-difficulty.ez[0].total", () -> load(badTotal),
                "per-difficulty total mismatch error carries full key path");
        final Map<String, Object> missingRoundNumber = minimalRoot();
        missingRoundNumber.remove("rounds");
        missingRoundNumber.put("rounds-by-difficulty", Map.of("ez", List.of(Map.of("zombies", Map.of("alien", 1)))));
        expectError("rounds-by-difficulty.ez[0].round", () -> load(missingRoundNumber),
                "per-difficulty missing round number carries full key path");
        final Map<String, Object> badKind = minimalRoot();
        badKind.remove("rounds");
        final LinkedHashMap<String, Object> bogusRound = new LinkedHashMap<>();
        bogusRound.put("round", 1);
        bogusRound.put("zombies", Map.of("bogus_kind", 1));
        badKind.put("rounds-by-difficulty", Map.of("ez", List.of(bogusRound)));
        expectError("rounds-by-difficulty.ez[0].zombies", () -> load(badKind),
                "per-difficulty unknown zombie kind carries full key path");

        // Unknown nested key inside a difficulty table warns with the full path.
        final Map<String, Object> unknownNested = minimalRoot();
        unknownNested.remove("rounds");
        final LinkedHashMap<String, Object> roundWithUnknown = new LinkedHashMap<>(legacyRound(1, 1));
        roundWithUnknown.put("weird", 1);
        unknownNested.put("rounds-by-difficulty", Map.of("ez", List.of(roundWithUnknown)));
        final Loaded nestedLoaded = load(unknownNested);
        check(hasWarning(nestedLoaded.warnings(), "rounds-by-difficulty.ez[0].weird"),
                "unknown key inside rounds-by-difficulty table warns with full path");
        eq(1, nestedLoaded.map().rounds(GameDifficulty.EZ).size(), "warned difficulty table still loads");

        // Base + override: undeclared tiers fall back to base; declared tier wins explicitly.
        final Map<String, Object> mixed = minimalRoot();
        mixed.put("rounds", List.of(legacyRound(1, 2), legacyRound(2, 4)));
        mixed.put("rounds-by-difficulty", Map.of("rip", List.of(legacyRound(1, 9), legacyRound(2, 10),
                legacyRound(3, 11))));
        final MapDefinition mixedLoaded = load(mixed).map();
        eq(2, mixedLoaded.rounds(GameDifficulty.EZ).size(), "undeclared EZ falls back to base");
        eq(2, mixedLoaded.rounds(GameDifficulty.NORMAL).size(), "undeclared NORMAL falls back to base");
        eq(3, mixedLoaded.rounds(GameDifficulty.RIP).size(), "declared RIP uses its own table");
        eq(2, mixedLoaded.maxRound(), "legacy maxRound() still reads base only");
        eq(3, mixedLoaded.maxRound(GameDifficulty.RIP), "RIP maxRound uses override");

        // Map-form rounds inside a difficulty table are accepted.
        final Map<String, Object> mapForm = minimalRoot();
        mapForm.remove("rounds");
        mapForm.put("rounds-by-difficulty", Map.of("ez", Map.of("1", Map.of("zombies", Map.of("alien", 4)))));
        eq(4, load(mapForm).map().round(1, GameDifficulty.EZ).orElseThrow().totalZombies(),
                "map-form rounds inside rounds-by-difficulty accepted");
    }

    // ------------------------------------------- zombie stats/skins from yml

    private static void testZombieOverridesFromLoader() {
        final Map<String, Object> root = minimalRoot();
        final Map<String, Object> alienHp = new LinkedHashMap<>();
        alienHp.put("1", 20);
        alienHp.put("7", 21);
        final Map<String, Object> alienSpeed = new LinkedHashMap<>();
        alienSpeed.put("1", 0.30);
        alienSpeed.put("10", 0.32);
        final Map<String, Object> alien = new LinkedHashMap<>();
        alien.put("kind", "alien");
        alien.put("hp", alienHp);
        alien.put("speed", alienSpeed);
        alien.put("attack", 3.5);
        alien.put("display-name", "Zed");
        final Map<String, Object> eye = new LinkedHashMap<>();
        eye.put("kind", "eye-hunter");
        eye.put("speed", Map.of("5", 0.25));
        root.put("zombie-stats", List.of(alien, eye));
        final Map<String, Object> skins = new LinkedHashMap<>();
        skins.put("alien", "alien_alt");
        skins.put("eye-hunter", "eye_alt");
        root.put("zombie-skins", skins);

        final Loaded loaded = load(root);
        eq(List.of(), loaded.warnings(), "valid zombie-stats/zombie-skins emit no warnings");
        final MapDefinition map = loaded.map();
        final ZombieStatOverride alienStat = map.zombieStat("alien").orElseThrow();
        eq(20.0, alienStat.hp(1).orElseThrow(), "loader hp floor at 1");
        eq(20.0, alienStat.hp(6).orElseThrow(), "loader hp floor between keys");
        eq(21.0, alienStat.hp(7).orElseThrow(), "loader hp floor at 7");
        eq(21.0, alienStat.hp(99).orElseThrow(), "loader hp floor beyond last key");
        eq(0.30, alienStat.speed(9).orElseThrow(), "loader speed floor below 10");
        eq(0.32, alienStat.speed(10).orElseThrow(), "loader speed floor at 10");
        eq(3.5, alienStat.attack(), "loader attack scalar");
        eq("Zed", alienStat.displayName(), "loader display-name");
        final ZombieStatOverride eyeStat = map.zombieStat("eye_hunter").orElseThrow();
        eq("eye_hunter", eyeStat.kindId(), "loader normalises kind id via ZombieKind");
        check(eyeStat.hp(1).isEmpty(), "unspecified hp table stays empty");
        eq(0.25, eyeStat.speed(5).orElseThrow(), "eye hunter speed override");
        check(!eyeStat.hasAttack(), "absent attack stays null");
        eq("", eyeStat.displayName(), "absent display-name stays empty");
        check(map.zombieStat("ALIEN").isPresent(), "zombieStat lookup is case/separator tolerant");
        check(map.zombieStat("no_such_kind").isEmpty(), "unknown kind has no stat override");
        eq("alien_alt", map.zombieSkin("alien").orElseThrow(), "zombie-skins alien override");
        eq("eye_alt", map.zombieSkin("eye_hunter").orElseThrow(), "zombie-skins normalised kind lookup");
        check(map.zombieSkin("no_such_kind").isEmpty(), "unknown kind has no skin override");
        eq(2, map.zombieStats().size(), "two stat overrides stored");
        eq(2, map.zombieSkins().size(), "two skin overrides stored");

        final Map<String, Object> unknownKind = minimalRoot();
        unknownKind.put("zombie-stats", List.of(Map.of("kind", "bogus_monster", "hp", Map.of("1", 20))));
        expectError("zombie-stats[0].kind", () -> load(unknownKind), "unknown zombie-stats kind carries key path");
        final Map<String, Object> duplicateKind = minimalRoot();
        duplicateKind.put("zombie-stats", List.of(Map.of("kind", "eye_hunter", "hp", Map.of("1", 20)),
                Map.of("kind", "eye-hunter", "hp", Map.of("1", 21))));
        expectError("zombie-stats[1].kind", () -> load(duplicateKind),
                "normalised duplicate zombie-stats kind rejected with index path");
        final Map<String, Object> badRoundKey = minimalRoot();
        badRoundKey.put("zombie-stats", List.of(Map.of("kind", "alien", "hp", Map.of("zero", 20))));
        expectError("zombie-stats[0].hp.zero", () -> load(badRoundKey),
                "non-numeric hp round key carries key path");
        final Map<String, Object> zeroRoundKey = minimalRoot();
        zeroRoundKey.put("zombie-stats", List.of(Map.of("kind", "alien", "hp", Map.of("0", 20))));
        expectError("zombie-stats[0].hp.0", () -> load(zeroRoundKey), "hp round 0 key carries key path");
        final Map<String, Object> negativeHp = minimalRoot();
        negativeHp.put("zombie-stats", List.of(Map.of("kind", "alien", "hp", Map.of("1", -5))));
        expectError("zombie-stats[0].hp.1", () -> load(negativeHp), "negative hp carries key path");
        final Map<String, Object> nonNumericHp = minimalRoot();
        nonNumericHp.put("zombie-stats", List.of(Map.of("kind", "alien", "hp", Map.of("1", "lots"))));
        expectError("zombie-stats[0].hp.1", () -> load(nonNumericHp), "non-numeric hp carries key path");
        final Map<String, Object> negativeAttack = minimalRoot();
        negativeAttack.put("zombie-stats", List.of(Map.of("kind", "alien", "attack", -1)));
        expectError("zombie-stats[0].attack", () -> load(negativeAttack), "negative attack carries key path");
        final Map<String, Object> statsNotList = minimalRoot();
        statsNotList.put("zombie-stats", Map.of("alien", 1));
        expectError("zombie-stats must be a list", () -> load(statsNotList), "non-list zombie-stats rejected");

        final Map<String, Object> unknownSkinKind = minimalRoot();
        unknownSkinKind.put("zombie-skins", Map.of("bogus_monster", "skin"));
        expectError("zombie-skins.bogus_monster", () -> load(unknownSkinKind),
                "unknown zombie-skins kind carries key path");
        final Map<String, Object> blankSkin = minimalRoot();
        blankSkin.put("zombie-skins", Map.of("alien", " "));
        expectError("zombie-skins.alien", () -> load(blankSkin), "blank appearance id carries key path");
        final Map<String, Object> duplicateSkin = minimalRoot();
        final Map<String, Object> dupSkins = new LinkedHashMap<>();
        dupSkins.put("eye_hunter", "a");
        dupSkins.put("eye-hunter", "b");
        duplicateSkin.put("zombie-skins", dupSkins);
        expectError("zombie-skins: duplicate zombie kind", () -> load(duplicateSkin),
                "normalised duplicate zombie-skins kind rejected");
        final Map<String, Object> skinsNotMap = minimalRoot();
        skinsNotMap.put("zombie-skins", List.of("alien"));
        expectError("zombie-skins must be a map", () -> load(skinsNotMap), "non-map zombie-skins rejected");

        final Map<String, Object> unknownNested = minimalRoot();
        final LinkedHashMap<String, Object> statWithUnknown = new LinkedHashMap<>();
        statWithUnknown.put("kind", "alien");
        statWithUnknown.put("hp", Map.of("1", 20));
        statWithUnknown.put("speeed", Map.of("1", 0.4));
        unknownNested.put("zombie-stats", List.of(statWithUnknown));
        final Loaded warned = load(unknownNested);
        check(hasWarning(warned.warnings(), "zombie-stats[0].speeed"),
                "unknown zombie-stats nested key warns with full path");
        eq(20.0, warned.map().zombieStat("alien").orElseThrow().hp(1).orElseThrow(),
                "warned zombie-stats entry still loads");
    }

    public static void main(final String[] args) throws Exception {
        testOldYmlCompatibility();
        testRequiredFieldsRejected();
        testNoSilentAaDefaults();
        testUnknownKeyWarnings();
        testAaYmlExplicitFields();
        testDeBbLuckyPools();
        testAreaLoaderValidation();
        testRoundsByDifficultyValidation();
        testZombieOverridesFromLoader();
        System.out.println("MAP_LOADER_STRICT_SELFTEST_PASS=" + passed);
    }

    /**
     * Weapon-first phase: DE and BB now use their documented Lucky Chest
     * pool (7 weapons) instead of the AA placeholder pool. Every token must
     * resolve through LuckyReward.parse with the current map-only catalogue.
     */
    private static void testDeBbLuckyPools() throws Exception {
        final List<String> expected = List.of(
                "weapon:zapper",
                "weapon:gold_digger",
                "weapon:puncher",
                "weapon:zombie_soaker",
                "weapon:elder_gun",
                "weapon:flamethrower",
                "weapon:blow_dart");
        for (final String id : List.of("deadend", "badblood")) {
            final Path path = Path.of("plugin", "src", "main", "resources", "maps", id + ".yml");
            check(Files.exists(path), "bundled " + id + ".yml exists: " + path.toAbsolutePath());
            final List<String> warnings = new ArrayList<>();
            final MapDefinition map;
            try (InputStream in = Files.newInputStream(path)) {
                map = MapLoader.load(in, warnings::add);
            }
            eq(List.of(), warnings, id + ".yml loads without warnings");
            eq(expected, map.luckyChestPool(), id + " documented 7-weapon Lucky Chest pool");
            for (final String token : map.luckyChestPool()) {
                final io.github.zombiesaa.core.content.LuckyReward parsed =
                        io.github.zombiesaa.core.content.LuckyReward.parse(token);
                check(parsed != null, id + " pool token parses: " + token);
            }
            check(map.luckyChestPool().contains("weapon:elder_gun")
                            && map.luckyChestPool().contains("weapon:zombie_soaker")
                            && map.luckyChestPool().contains("weapon:blow_dart"),
                    id + " pool includes the three new DE/BB Lucky weapons");
            check(!map.luckyChestPool().contains("weapon:rainbow_rifle")
                            && !map.luckyChestPool().contains("weapon:double_barrel_shotgun"),
                    id + " pool no longer leaks AA-exclusive weapons");
        }
    }
}
