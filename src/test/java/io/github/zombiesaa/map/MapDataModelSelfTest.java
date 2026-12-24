package io.github.zombiesaa.map;

import io.github.zombiesaa.core.map.AreaDefinition;
import io.github.zombiesaa.core.map.MapKind;
import io.github.zombiesaa.core.map.StartArea;
import io.github.zombiesaa.core.map.ZombieStatOverride;
import io.github.zombiesaa.core.session.GameDifficulty;
import io.github.zombiesaa.core.session.TextNames;
import io.github.zombiesaa.core.content.ZombieKind;

import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.NavigableMap;
import java.util.Objects;
import java.util.Optional;
import java.util.OptionalDouble;
import java.util.TreeMap;
import java.util.regex.Pattern;

/**
 * Pure-logic self-test for the P1 map data model (R1-01/R1-02/R1-05/R1-06):
 * MapKind, AreaDefinition, StartArea, ZombieStatOverride, MapDefinition's
 * difficulty-aware round tables and area lookup parity with the legacy
 * {@link AARegions}, legacy constructor compatibility, and source wiring
 * assertions for the runtime selection paths.
 */
public final class MapDataModelSelfTest {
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

    private static void eq(final double expected, final double actual, final String name) {
        if (Math.abs(expected - actual) > 1e-9) {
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

    private static MapDefinition loadBundledAa() throws Exception {
        final Path aa = Path.of("plugin", "src", "main", "resources", "maps", "aa.yml");
        check(Files.exists(aa), "bundled aa.yml exists for map data test: " + aa.toAbsolutePath());
        try (InputStream in = Files.newInputStream(aa)) {
            return MapLoader.load(in);
        }
    }

    private static RoundDefinition singleWave(final int number, final int aliens) {
        return new RoundDefinition(number, Map.of(ZombieKind.ALIEN, aliens));
    }

    private static RoundDefinition multiWave(final int number, final int... counts) {
        final List<WaveDefinition> waves = new ArrayList<>();
        for (int i = 0; i < counts.length; i++) {
            waves.add(new WaveDefinition(i * 10, Map.of(ZombieKind.ALIEN, counts[i])));
        }
        return new RoundDefinition(number, waves, "");
    }

    // -------------------------------------------------------------- MapKind

    private static void testMapKind() {
        eq("alien_arcadium", MapKind.AA.canonicalId(), "AA canonical id");
        eq("dead_end", MapKind.DE.canonicalId(), "DE canonical id");
        eq("bad_blood", MapKind.BB.canonicalId(), "BB canonical id");
        eq("prison", MapKind.PR.canonicalId(), "PR canonical id");
        eq("unknown", MapKind.UNKNOWN.canonicalId(), "UNKNOWN canonical id");
        eq("aa", MapKind.AA.shortId(), "AA short id");
        eq("de", MapKind.DE.shortId(), "DE short id");
        eq("bb", MapKind.BB.shortId(), "BB short id");
        eq("pr", MapKind.PR.shortId(), "PR short id");
        check(MapKind.AA.isKnown() && !MapKind.UNKNOWN.isKnown(), "known/unknown flags");

        eq(MapKind.AA, MapKind.byId("aa"), "byId aa");
        eq(MapKind.DE, MapKind.byId("de"), "byId de");
        eq(MapKind.BB, MapKind.byId("bb"), "byId bb");
        eq(MapKind.PR, MapKind.byId("pr"), "byId pr");
        eq(MapKind.AA, MapKind.byId(" ALIEN-ARCADIUM "), "byId trims/case/hyphen canonical");
        eq(MapKind.AA, MapKind.byId("alienarcadium"), "byId compact canonical");
        eq(MapKind.DE, MapKind.byId("Dead End"), "byId spaces canonical");
        eq(MapKind.BB, MapKind.byId("BAD_BLOOD"), "byId uppercase canonical");
        eq(MapKind.PR, MapKind.byId("Prison"), "byId mixed-case canonical");
        eq(MapKind.AA, MapKind.fromMapId("aa"), "fromMapId aa");
        eq(MapKind.DE, MapKind.fromMapId("deadend"), "fromMapId deadend");
        eq(MapKind.BB, MapKind.fromMapId("badblood"), "fromMapId badblood");
        eq(MapKind.PR, MapKind.fromMapId("prison"), "fromMapId prison");
        eq(MapKind.AA, MapKind.fromMapId("alien_arcadium"), "fromMapId canonical");
        eq(MapKind.UNKNOWN, MapKind.fromMapId("test"), "fromMapId unknown id is UNKNOWN");
        eq(MapKind.UNKNOWN, MapKind.byId("nope"), "byId unknown is UNKNOWN");
        check(MapKind.find("nope").isEmpty(), "find unknown is empty");
        check(MapKind.find(null).isEmpty() && MapKind.find("  ").isEmpty(), "find null/blank is empty");
        eq(MapKind.DE, MapKind.find("DE").orElseThrow(), "find returns Optional of known kind");
    }

    // ------------------------------------------------------- AreaDefinition

    private static void testAreaDefinition() {
        final AreaDefinition area = new AreaDefinition("room", "Room", "房间", 10, 20, -5, 5);
        eq("room", area.id(), "area id");
        eq("Room", area.name(), "area name");
        eq("房间", area.nameZh(), "area name-zh");
        check(area.contains(10, -5) && area.contains(20, 5), "bbox corners inclusive");
        check(area.contains(15, 0) && area.contains(10, 0) && area.contains(20, 0), "bbox interior/min/max");
        check(!area.contains(9, 0) && !area.contains(21, 0) && !area.contains(15, -6) && !area.contains(15, 6),
                "bbox excludes values outside each edge");
        check(area.contains(10.0, -5.0), "double contains at exact min corner");
        check(area.contains(20.999, 5.999), "double contains floors into max corner");
        check(!area.contains(21.0, 5.0), "double contains floors 21.0 to 21 (outside)");
        check(!area.contains(9.999, 0.0), "double contains floors 9.999 to 9 (outside)");
        check(!area.contains(Double.NaN, 0.0), "NaN is not contained");
        eq(15.5, area.centerX(), "centerX = (min+max+1)/2");
        eq(0.5, area.centerZ(), "centerZ = (min+max+1)/2");

        eq("Room", area.displayName("en"), "displayName en");
        eq("Room", area.displayName(null), "displayName null is en");
        eq("Room", area.displayName("fr"), "displayName other language is en");
        eq("房间", area.displayName("zh"), "displayName zh");
        eq("房间", area.displayName("zh_CN"), "displayName zh_CN");
        eq("房间", area.displayName("ZH-TW"), "displayName zh-TW");
        eq("房间", area.displayName(" zh "), "displayName trims zh");

        final AreaDefinition fallbackName = new AreaDefinition("  id-x ", " ", "", 0, 1, 0, 1);
        eq("id-x", fallbackName.id(), "id is trimmed");
        eq("id-x", fallbackName.name(), "blank name falls back to id");
        eq("id-x", fallbackName.nameZh(), "blank nameZh falls back to name");
        eq("id-x", fallbackName.displayName("zh"), "zh fallback uses name when nameZh blank");

        expectThrows(IllegalArgumentException.class, () -> new AreaDefinition("", "X", "Y", 0, 1, 0, 1),
                "blank area id is rejected");
        expectThrows(IllegalArgumentException.class, () -> new AreaDefinition("x", "X", "Y", 5, 1, 0, 1),
                "min-x > max-x is rejected");
        expectThrows(IllegalArgumentException.class, () -> new AreaDefinition("x", "X", "Y", 0, 1, 5, 1),
                "min-z > max-z is rejected");
    }

    // ---------------------------------------------------------- StartArea

    private static void testStartArea() {
        eq("park_entrance", StartArea.normalize("Park Entrance"), "normalize spaces");
        eq("park_entrance", StartArea.normalize(" PARK-ENTRANCE "), "normalize hyphen/case/trim");
        eq("", StartArea.normalize(null), "normalize null is empty");
        eq("park_entrance", StartArea.parse("park_entrance").id(), "parse id");
        eq("park_entrance", new StartArea(" Park Entrance ").areaId(), "areaId is normalized");
        check(StartArea.parse("park_entrance").matches("park_entrance"), "matches exact id");
        check(StartArea.parse("park_entrance").matches("Park Entrance"), "matches display form");
        check(!StartArea.parse("park_entrance").matches("bumper_cars"), "does not match other area");
        check(!StartArea.parse("park_entrance").matches(""), "does not match empty");
        check(!StartArea.parse("park_entrance").matches(null), "does not match null");
        expectThrows(IllegalArgumentException.class, () -> new StartArea("  "), "blank start-area is rejected");
        expectThrows(IllegalArgumentException.class, () -> StartArea.parse(null), "null start-area is rejected");
    }

    // ------------------------------------------------- AA area data + parity

    private static void testAaAreasMatchLegacy() throws Exception {
        final MapDefinition map = loadBundledAa();
        eq(MapKind.AA, map.kind(), "bundled aa.yml kind is AA");
        final List<AreaDefinition> expected = List.of(
                new AreaDefinition("bumper_cars", "Bumper Cars", "碰碰车", 15, 28, -9, 7),
                new AreaDefinition("ferris_wheel", "Ferris Wheel", "摩天轮", 15, 22, 16, 39),
                new AreaDefinition("roller_coaster", "Roller Coaster", "过山车", -24, -15, 20, 34),
                new AreaDefinition("park_entrance", "Park Entrance", "公园入口", -14, 14, -15, 28));
        eq(expected, map.areas(), "aa.yml areas equal legacy AARegions boxes, order, names and Chinese names");
        eq(4, map.areas().size(), "bundled map has four areas");
        eq(0.5, map.areas().get(3).centerX(), "Park Entrance centerX");
        eq(7.0, map.areas().get(3).centerZ(), "Park Entrance centerZ");
        eq(22.0, map.areas().get(0).centerX(), "Bumper Cars centerX");
        eq(-0.5, map.areas().get(0).centerZ(), "Bumper Cars centerZ");
        eq(19.0, map.areas().get(1).centerX(), "Ferris Wheel centerX");
        eq(28.0, map.areas().get(1).centerZ(), "Ferris Wheel centerZ");
        eq(-19.0, map.areas().get(2).centerX(), "Roller Coaster centerX");
        eq(27.5, map.areas().get(2).centerZ(), "Roller Coaster centerZ");

        // Every AA area's EN/ZH displays are exactly the legacy TextNames.area output.
        for (final AreaDefinition area : map.areas()) {
            check(AARegions.names().contains(area.name()), "area name exists in legacy AARegions: " + area.name());
            eq(TextNames.area(area.name(), "en"), area.displayName("en"), "EN display matches TextNames: " + area.id());
            eq(TextNames.area(area.name(), "zh"), area.displayName("zh"), "ZH display matches TextNames: " + area.id());
            eq(AARegions.areaAt(area.centerX(), area.centerZ()), area.name(),
                    "legacy AARegions resolves the area centre to " + area.name());
        }
        eq(List.of("bumper_cars", "ferris_wheel", "roller_coaster", "park_entrance"),
                map.areas().stream().map(AreaDefinition::id).toList(), "area order keeps side rooms before hub");

        // Exhaustive-ish grid parity (0.5 block steps) with the legacy algorithm.
        int samples = 0;
        for (double x = -30.0; x <= 40.0; x += 0.5) {
            for (double z = -25.0; z <= 45.0; z += 0.5) {
                samples++;
                final String expectedEn = AARegions.areaAt(x, z);
                final String actualName = map.areaAt(x, z).map(AreaDefinition::name).orElse("<empty>");
                if (!expectedEn.equals(actualName)) {
                    throw new AssertionError("FAIL: areaAt parity at x=" + x + " z=" + z
                            + " legacy=" + expectedEn + " map=" + actualName);
                }
                final String expectedZh = AARegions.areaAt(x, z, "zh_CN");
                if (!expectedZh.equals(map.areaNameAt(x, z, "zh_CN"))) {
                    throw new AssertionError("FAIL: areaNameAt zh parity at x=" + x + " z=" + z
                            + " legacy=" + expectedZh + " map=" + map.areaNameAt(x, z, "zh_CN"));
                }
                if (!expectedEn.equals(map.areaNameAt(x, z, "en"))) {
                    throw new AssertionError("FAIL: areaNameAt en parity at x=" + x + " z=" + z);
                }
                if (!expectedEn.equals(map.areaNameAt(x, z, null))) {
                    throw new AssertionError("FAIL: areaNameAt null-language parity at x=" + x + " z=" + z);
                }
            }
        }
        check(samples > 10_000, "area parity grid covered " + samples + " sample points");
        check(true, "map.areaAt/areaNameAt match AARegions at every sampled point (" + samples + ")");

        // Explicit boundary probes: inclusive bbox corners and nearest-centre fallback.
        eq("Bumper Cars", map.areaAt(15.0, 0.0).orElseThrow().name(), "Bumper Cars west edge inclusive");
        eq("Bumper Cars", map.areaAt(28.999, 7.999).orElseThrow().name(), "Bumper Cars max corner inclusive");
        eq("Park Entrance", map.areaAt(14.999, 0.0).orElseThrow().name(), "Park Entrance maxX inclusive");
        eq("Bumper Cars", map.areaAt(15.0, 8.0).orElseThrow().name(),
                "just north of Bumper Cars is still nearest to its centre");
        eq("Park Entrance", map.areaAt(0.0, -20.0).orElseThrow().name(),
                "outside all boxes falls back to nearest centre");
        eq("Bumper Cars", map.areaAt(35.0, -20.0).orElseThrow().name(),
                "far north-east falls back to Bumper Cars by centre distance");
        eq("Roller Coaster", map.areaAt(-30.0, 30.0).orElseThrow().name(),
                "far north-west falls back to Roller Coaster by centre distance");
        eq("Park Entrance", map.areaAt(0.0, -20.0).orElseThrow().name(),
                "areaAt never returns empty when areas are configured");
        check(map.areaAt(1000.0, 1000.0).isPresent(), "areaAt outside every box still returns nearest area");

        // start-areas data + fallback.
        eq(List.of(new StartArea("park_entrance")), map.startAreas(), "aa.yml start-areas = [park_entrance]");
        check(map.isStartArea("park_entrance"), "park_entrance is a start area");
        check(map.isStartArea("Park Entrance"), "start-area matching normalises spaces/case");
        check(!map.isStartArea("bumper_cars"), "bumper_cars is not a start area");
        check(!map.isStartArea(""), "blank is not a start area");
        check(!map.isStartArea(null), "null is not a start area");
    }

    // ------------------------------------------- legacy fallback + ctors

    private static MapDefinition legacyAaLegacyConstructor(final String id, final List<RoundDefinition> rounds) {
        return new MapDefinition(id, "Alien Arcadium", "ZombiesAA",
                new SpawnPos(0.5, 72.0, 8.9, 0.0f, 0.0f), true, "legacy", 4,
                List.of(), List.of(), List.of(), rounds);
    }

    private static void testLegacyConstructorAndFallback() {
        final List<RoundDefinition> base = List.of(singleWave(1, 5), singleWave(2, 7), singleWave(3, 9));
        final MapDefinition legacy = legacyAaLegacyConstructor("aa", base);
        eq(MapKind.AA, legacy.kind(), "legacy constructor infers AA kind from id aa");
        eq(base, legacy.rounds(), "legacy rounds() returns base table");
        eq(3, legacy.maxRound(), "legacy maxRound() is base max");
        eq(Optional.of(base.get(1)), legacy.round(2), "legacy round(2) reads base");
        check(legacy.round(4).isEmpty(), "legacy round(4) absent");
        eq(base, legacy.orderedRounds(), "legacy orderedRounds returns base ordered");
        for (final GameDifficulty difficulty : GameDifficulty.values()) {
            eq(base, legacy.rounds(difficulty), "legacy base rounds apply to " + difficulty);
            eq(3, legacy.maxRound(difficulty), "legacy maxRound applies to " + difficulty);
            eq(base, legacy.roundsByDifficulty().get(difficulty),
                    "effective roundsByDifficulty fills " + difficulty + " from base");
        }
        eq(3, legacy.roundsByDifficulty().size(), "effective roundsByDifficulty has three tiers");
        eq(MapLoader.defaultLuckyChestPool(), legacy.luckyChestPool(),
                "11-arg legacy constructor keeps the historical default AA lucky pool");
        check(legacy.areas().isEmpty() && legacy.startAreas().isEmpty(), "legacy constructor has no areas/start-areas");
        check(legacy.zombieStats().isEmpty() && legacy.zombieSkins().isEmpty(), "legacy constructor has no zombie overrides");
        check(!legacy.areaNameAt(0.0, 0.0, "en").isEmpty(),
                "legacy map without areas still resolves an area name through AARegions");
        eq(AARegions.areaAt(20.0, 0.0, "zh_CN"), legacy.areaNameAt(20.0, 0.0, "zh_CN"),
                "legacy map without areas falls back to AARegions (zh)");
        eq(AARegions.areaAt(20.0, 0.0), legacy.areaNameAt(20.0, 0.0, "en"),
                "legacy map without areas falls back to AARegions (en)");
        check(legacy.areaAt(20.0, 0.0).isEmpty(), "areaAt is empty when no areas are configured");
        check(legacy.isStartArea("park_entrance"), "legacy map without start-areas keeps park_entrance fallback");
        check(!legacy.isStartArea("bumper_cars"), "legacy fallback only allows park_entrance");

        final MapDefinition unknownId = legacyAaLegacyConstructor("custom_id", base);
        eq(MapKind.UNKNOWN, unknownId.kind(), "legacy constructor with unknown id keeps UNKNOWN kind");
        eq(AARegions.areaAt(20.0, 0.0), unknownId.areaNameAt(20.0, 0.0, "en"),
                "legacy-constructed UNKNOWN map still uses historical AARegions fallback");

        final List<DoorDefinition> noDoors = List.of();
        final MapDefinition deNoAreas = new MapDefinition("de", "Dead End", "DeadEnd", 
                new SpawnPos(0.0, 64.0, 0.0, 0.0f, 0.0f), true, "", 4,
                noDoors, List.of(), List.of(), base, List.of(), List.of(), List.of(), List.of(),
                MapKind.DE, List.of(), List.of(), Map.of(), Map.of(), Map.of());
        eq("", deNoAreas.areaNameAt(20.0, 0.0, "en"), "non-AA map without areas has no AARegions fallback");
        check(deNoAreas.isStartArea("park_entrance"), "legacy park_entrance fallback when start-areas absent");

        final MapDefinition withStart = new MapDefinition("de", "Dead End", "DeadEnd",
                new SpawnPos(0.0, 64.0, 0.0, 0.0f, 0.0f), true, "", 4,
                noDoors, List.of(), List.of(), base, List.of(), List.of(), List.of(), List.of(),
                MapKind.DE, List.of(), List.of(new StartArea("alley")), Map.of(), Map.of(), Map.of());
        check(withStart.isStartArea("alley"), "explicit start-areas replace the legacy default");
        check(!withStart.isStartArea("park_entrance"), "explicit start-areas disable the park_entrance fallback");

        // 13/14/15-arg legacy constructors keep compiling and defaulting the way they did.
        final MapDefinition thirteen = new MapDefinition("aa", "AA", "ZombiesAA",
                new SpawnPos(0.0, 64.0, 0.0, 0.0f, 0.0f), true, "", 4,
                noDoors, List.of(), List.of(), base, List.of(), List.of("weapon:zapper"));
        eq(List.of("weapon:zapper"), thirteen.luckyChestPool(), "13-arg constructor keeps explicit pool");
        final MapDefinition fourteen = new MapDefinition("aa", "AA", "ZombiesAA",
                new SpawnPos(0.0, 64.0, 0.0, 0.0f, 0.0f), true, "", 4,
                noDoors, List.of(), List.of(), base, List.of(), List.of(), List.of());
        check(fourteen.giantSpawnPoints().isEmpty(), "14-arg constructor has empty giant spawn list");
        final MapDefinition fifteen = new MapDefinition("aa", "AA", "ZombiesAA",
                new SpawnPos(0.0, 64.0, 0.0, 0.0f, 0.0f), true, "", 4,
                noDoors, List.of(), List.of(), base, List.of(), List.of(), List.of(), List.of());
        eq(base, fifteen.rounds(), "15-arg legacy constructor keeps base rounds");
    }

    // -------------------------------------------- ZombieStatOverride floor

    private static void testZombieStatOverrideFloor() {
        final TreeMap<Integer, Double> hp = new TreeMap<>(Map.of(1, 20.0, 7, 21.0, 11, 22.0));
        final TreeMap<Integer, Double> speed = new TreeMap<>(Map.of(1, 0.30, 10, 0.32, 20, 0.35));
        final ZombieStatOverride stat = new ZombieStatOverride("Alien", hp, speed, 3.5, "  Zed  ");
        eq("alien", stat.kindId(), "kindId normalised");
        eq("Zed", stat.displayName(), "displayName trimmed");
        check(stat.hasAttack(), "attack present");
        eq(3.5, stat.attackValue().orElseThrow(), "attackValue floor-free scalar");
        eq("Zed", stat.displayNameValue().orElseThrow(), "displayNameValue present");
        eq(OptionalDouble.empty(), stat.hp(0), "hp below first key is empty");
        eq(20.0, stat.hp(1).orElseThrow(), "hp at exact first key");
        eq(20.0, stat.hp(6).orElseThrow(), "hp floor between 1 and 7");
        eq(21.0, stat.hp(7).orElseThrow(), "hp at exact second key");
        eq(21.0, stat.hp(10).orElseThrow(), "hp floor between 7 and 11");
        eq(22.0, stat.hp(11).orElseThrow(), "hp at exact third key");
        eq(22.0, stat.hp(99).orElseThrow(), "hp floor above last key");
        eq(OptionalDouble.empty(), stat.speed(0), "speed below first key is empty");
        eq(0.30, stat.speed(1).orElseThrow(), "speed at exact first key");
        eq(0.30, stat.speed(9).orElseThrow(), "speed floor below 10");
        eq(0.32, stat.speed(10).orElseThrow(), "speed floor at 10");
        eq(0.32, stat.speed(19).orElseThrow(), "speed floor below 20");
        eq(0.35, stat.speed(20).orElseThrow(), "speed floor at 20");
        eq(0.35, stat.speed(1000).orElseThrow(), "speed floor above last key");

        // Defensive copies: input mutation does not leak, output is unmodifiable.
        hp.put(50, 999.0);
        eq(22.0, stat.hp(50).orElseThrow(), "constructed override is isolated from later input mutation");
        expectThrows(UnsupportedOperationException.class, () -> stat.hpByRound().put(1, 1.0),
                "hpByRound is unmodifiable");
        expectThrows(UnsupportedOperationException.class, () -> stat.speedByRound().put(1, 1.0),
                "speedByRound is unmodifiable");

        final ZombieStatOverride bare = new ZombieStatOverride("eye_hunter", new TreeMap<>(), new TreeMap<>(),
                null, null);
        eq("", bare.displayName(), "absent displayName is empty string");
        check(!bare.hasAttack(), "absent attack hasAttack false");
        eq(OptionalDouble.empty(), bare.attackValue(), "absent attackValue is empty");
        eq(java.util.Optional.empty(), bare.displayNameValue(), "absent displayNameValue is empty");
        eq(OptionalDouble.empty(), bare.hp(1), "empty hp table has no override");
        eq(OptionalDouble.empty(), bare.speed(1), "empty speed table has no override");
        eq(0.0, new ZombieStatOverride("golem", new TreeMap<>(Map.of(1, 100.0)),
                new TreeMap<>(Map.of(1, 0.0)), null, "").speed(1).orElseThrow(),
                "speed 0 is allowed (stationary override)");
        eq(0.0, new ZombieStatOverride("golem", new TreeMap<>(Map.of(1, 100.0)),
                new TreeMap<>(Map.of(1, 0.0)), 0.0, "").attack().doubleValue(), "attack 0 is allowed");

        expectThrows(IllegalArgumentException.class, () -> new ZombieStatOverride(" ", new TreeMap<>(), new TreeMap<>(), null, null),
                "blank kindId rejected");
        expectThrows(IllegalArgumentException.class, () -> new ZombieStatOverride("alien", new TreeMap<>(Map.of(0, 20.0)), new TreeMap<>(), null, null),
                "hp round 0 rejected");
        expectThrows(IllegalArgumentException.class, () -> new ZombieStatOverride("alien", new TreeMap<>(Map.of(1, 0.0)), new TreeMap<>(), null, null),
                "hp 0 rejected");
        expectThrows(IllegalArgumentException.class, () -> new ZombieStatOverride("alien", new TreeMap<>(), new TreeMap<>(Map.of(1, -0.1)), null, null),
                "negative speed rejected");
        expectThrows(IllegalArgumentException.class, () -> new ZombieStatOverride("alien", new TreeMap<>(), new TreeMap<>(), -1.0, null),
                "negative attack rejected");
        expectThrows(IllegalArgumentException.class, () -> new ZombieStatOverride("alien", new TreeMap<>(), new TreeMap<>(), Double.NaN, null),
                "NaN attack rejected");
    }

    // ------------------------------------- MapDefinition difficulty tables

    private static Map<String, Object> rootWith(final Map<String, Object> extra) {
        final Map<String, Object> root = new LinkedHashMap<>();
        root.put("id", "de");
        root.put("world", "TestWorld");
        root.put("spawn", Map.of("x", 0, "y", 64, "z", 0));
        root.putAll(extra);
        return root;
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

    private static void testDifficultyTables() throws Exception {
        final Map<String, Object> byDifficulty = new LinkedHashMap<>();
        byDifficulty.put("ez", List.of(legacyRound(1, 1)));
        byDifficulty.put("normal", List.of(waveRound(1, 2, 3), legacyRound(2, 5)));
        byDifficulty.put("rip", List.of(waveRound(1, 4, 5, 6), waveRound(2, 7), legacyRound(3, 8)));
        final MapDefinition map = MapLoader.fromRoot(rootWith(Map.of("rounds-by-difficulty", byDifficulty)));
        eq(MapKind.DE, map.kind(), "difficulty test map kind DE");
        eq(3, map.roundsByDifficulty().size(), "three difficulty tables present");
        eq(1, map.rounds(GameDifficulty.EZ).size(), "EZ table has 1 round");
        eq(2, map.rounds(GameDifficulty.NORMAL).size(), "NORMAL table has 2 rounds");
        eq(3, map.rounds(GameDifficulty.RIP).size(), "RIP table has 3 rounds");
        eq(1, map.round(1, GameDifficulty.EZ).orElseThrow().totalZombies(), "EZ R1 total");
        eq(1, map.round(1, GameDifficulty.EZ).orElseThrow().waveCount(), "EZ R1 waves");
        eq(5, map.round(1, GameDifficulty.NORMAL).orElseThrow().totalZombies(), "NORMAL R1 total");
        eq(2, map.round(1, GameDifficulty.NORMAL).orElseThrow().waveCount(), "NORMAL R1 waves");
        eq(5, map.round(2, GameDifficulty.NORMAL).orElseThrow().totalZombies(), "NORMAL R2 total");
        eq(15, map.round(1, GameDifficulty.RIP).orElseThrow().totalZombies(), "RIP R1 total");
        eq(3, map.round(1, GameDifficulty.RIP).orElseThrow().waveCount(), "RIP R1 waves");
        eq(8, map.round(3, GameDifficulty.RIP).orElseThrow().totalZombies(), "RIP R3 total");
        eq(1, map.maxRound(GameDifficulty.EZ), "EZ max round");
        eq(2, map.maxRound(GameDifficulty.NORMAL), "NORMAL max round");
        eq(3, map.maxRound(GameDifficulty.RIP), "RIP max round");
        check(map.round(2, GameDifficulty.EZ).isEmpty(), "EZ R2 absent");
        check(map.round(3, GameDifficulty.NORMAL).isEmpty(), "NORMAL R3 absent");
        check(map.round(3, GameDifficulty.RIP).isPresent(), "RIP R3 present");
        eq(List.of(1, 2), map.orderedRounds(GameDifficulty.NORMAL).stream().map(RoundDefinition::number).toList(),
                "orderedRounds sorts by number per difficulty");
        check(map.rounds().isEmpty(), "old rounds() reads the absent base table (empty)");
        eq(0, map.maxRound(), "old maxRound() reads the absent base table (0)");
        check(map.round(1).isEmpty(), "old round(1) reads the absent base table (empty)");
        expectThrows(IllegalArgumentException.class, () -> map.rounds(null), "null difficulty is rejected");
        expectThrows(UnsupportedOperationException.class, () -> map.roundsByDifficulty().put(GameDifficulty.EZ, List.of()),
                "roundsByDifficulty map is unmodifiable");

        // Base rounds fall back for undeclared tiers; declared tier is not silently overwritten.
        final Map<String, Object> mixed = new LinkedHashMap<>();
        mixed.put("rounds", List.of(legacyRound(1, 2), legacyRound(2, 4)));
        mixed.put("rounds-by-difficulty", Map.of("rip", List.of(legacyRound(1, 9), legacyRound(2, 10), legacyRound(3, 11))));
        final MapDefinition withBase = MapLoader.fromRoot(rootWith(mixed));
        eq(withBase.rounds(), withBase.rounds(GameDifficulty.EZ), "undeclared EZ falls back to base rounds");
        eq(withBase.rounds(), withBase.rounds(GameDifficulty.NORMAL), "undeclared NORMAL falls back to base rounds");
        eq(3, withBase.rounds(GameDifficulty.RIP).size(), "declared RIP override used");
        eq(2, withBase.maxRound(GameDifficulty.EZ), "EZ max from base");
        eq(2, withBase.maxRound(GameDifficulty.NORMAL), "NORMAL max from base");
        eq(3, withBase.maxRound(GameDifficulty.RIP), "RIP max from override");
        eq(2, withBase.maxRound(), "old maxRound() still reads base");
        eq(2, withBase.round(1, GameDifficulty.NORMAL).orElseThrow().totalZombies(),
                "NORMAL R1 total from base");

        // Only one tier configured and no base: the undeclared tiers are empty (documented).
        final MapDefinition onlyEz = MapLoader.fromRoot(rootWith(
                Map.of("rounds-by-difficulty", Map.of("ez", List.of(legacyRound(1, 3))))));
        eq(1, onlyEz.rounds(GameDifficulty.EZ).size(), "only EZ declared");
        check(onlyEz.rounds(GameDifficulty.NORMAL).isEmpty(), "NORMAL empty when undeclared and no base");
        check(onlyEz.rounds(GameDifficulty.RIP).isEmpty(), "RIP empty when undeclared and no base");
        eq(0, onlyEz.maxRound(GameDifficulty.RIP), "empty RIP max round is 0");

        // Alias mapping: easy/hard -> EZ/NORMAL; N/H/R (plan notation) -> EZ/NORMAL/RIP.
        final Map<String, Object> wordAliases = new LinkedHashMap<>();
        wordAliases.put("easy", List.of(legacyRound(1, 1)));
        wordAliases.put("hard", List.of(legacyRound(1, 2), legacyRound(2, 3)));
        wordAliases.put("rip", List.of(legacyRound(1, 4), legacyRound(2, 5), legacyRound(3, 6)));
        final MapDefinition aliased = MapLoader.fromRoot(rootWith(Map.of("rounds-by-difficulty", wordAliases)));
        eq(1, aliased.rounds(GameDifficulty.EZ).size(), "easy maps to EZ");
        eq(2, aliased.rounds(GameDifficulty.NORMAL).size(), "hard maps to NORMAL (old Hard = current NORMAL)");
        eq(3, aliased.rounds(GameDifficulty.RIP).size(), "rip maps to RIP");
        eq(1, aliased.round(1, GameDifficulty.EZ).orElseThrow().totalZombies(), "easy table total");
        eq(3, aliased.round(2, GameDifficulty.NORMAL).orElseThrow().totalZombies(), "hard table total");

        final Map<String, Object> planAliases = new LinkedHashMap<>();
        planAliases.put("N", List.of(legacyRound(1, 1)));
        planAliases.put("H", List.of(waveRound(1, 2, 2)));
        planAliases.put("R", List.of(legacyRound(1, 9), legacyRound(2, 9), legacyRound(3, 9)));
        final MapDefinition plan = MapLoader.fromRoot(rootWith(Map.of("rounds-by-difficulty", planAliases)));
        eq(1, plan.rounds(GameDifficulty.EZ).size(), "N maps to EZ (old Normal = current EZ)");
        eq(1, plan.rounds(GameDifficulty.NORMAL).size(), "H maps to NORMAL (old Hard = current NORMAL)");
        eq(3, plan.rounds(GameDifficulty.RIP).size(), "R maps to RIP");
        eq(1, plan.maxRound(GameDifficulty.EZ), "N max round");
        eq(4, plan.round(1, GameDifficulty.NORMAL).orElseThrow().totalZombies(), "H table total");
        eq(2, plan.round(1, GameDifficulty.NORMAL).orElseThrow().waveCount(), "H table waves");
        eq(9, plan.round(3, GameDifficulty.RIP).orElseThrow().totalZombies(), "R table R3 total");

        // Map-form per-difficulty table is accepted too.
        final Map<String, Object> mapForm = new LinkedHashMap<>();
        final Map<String, Object> ezForm = new LinkedHashMap<>();
        ezForm.put("1", Map.of("zombies", Map.of("alien", 4)));
        mapForm.put("ez", ezForm);
        final MapDefinition mapFormMap = MapLoader.fromRoot(rootWith(Map.of("rounds-by-difficulty", mapForm)));
        eq(4, mapFormMap.round(1, GameDifficulty.EZ).orElseThrow().totalZombies(),
                "rounds-by-difficulty accepts the legacy rounds map form");

        // AA: a single base R1-R105 table applies to all three tiers unchanged.
        final MapDefinition aa = loadBundledAa();
        final List<RoundDefinition> base = aa.rounds();
        for (final GameDifficulty difficulty : GameDifficulty.values()) {
            eq(base, aa.rounds(difficulty), "AA base rounds apply unchanged to " + difficulty);
            eq(105, aa.maxRound(difficulty), "AA max round 105 for " + difficulty);
            eq(105, aa.orderedRounds(difficulty).size(), "AA orderedRounds 105 for " + difficulty);
        }
        eq(base, aa.roundsByDifficulty().get(GameDifficulty.EZ), "AA effective EZ table equals base");
        eq(base, aa.roundsByDifficulty().get(GameDifficulty.NORMAL), "AA effective NORMAL table equals base");
        eq(base, aa.roundsByDifficulty().get(GameDifficulty.RIP), "AA effective RIP table equals base");
        int total = 0;
        for (final RoundDefinition round : base) {
            total += round.totalZombies();
        }
        eq(6733, total, "AA R1-R105 total zombies unchanged");
        eq(aa.round(50), aa.round(50, GameDifficulty.EZ), "AA round(50) legacy equals EZ lookup");
        eq(aa.round(50), aa.round(50, GameDifficulty.RIP), "AA round(50) legacy equals RIP lookup");
    }

    // ------------------------------------------- source wiring assertions

    private static String source(final String relative) throws Exception {
        final Path path = Path.of("plugin", "src", "main", "java", "io", "github", "zombiesaa", relative);
        check(Files.isRegularFile(path), "source exists: " + relative);
        return Files.readString(path, StandardCharsets.UTF_8);
    }

    private static int count(final String haystack, final String needle) {
        int count = 0;
        int index = 0;
        while ((index = haystack.indexOf(needle, index)) >= 0) {
            count++;
            index += needle.length();
        }
        return count;
    }

    private static void testSourceWiring() throws Exception {
        final String zombie = source(Path.of("zombie", "ZombieManager.java").toString());
        final String spawn = source(Path.of("runtime", "zombie", "ZombieSpawnService.java").toString());
        final String life = source(Path.of("runtime", "zombie", "ZombieLifecycleService.java").toString());
        final String zombieAll = zombie + " " + spawn + " " + life;
        eq(3, count(zombieAll, "activeMap().round(roundNumber, host.session().getDifficulty()).orElse(null)"),
                "Zombie spawn/lifecycle round(roundNumber) lookups pass session difficulty (spawnRound/spawnWave/jumpToRound)");
        eq(1, count(zombieAll, "activeMap().round(next, host.session().getDifficulty()).orElse(null)"),
                "ZombieLifecycleService startNextRound passes session difficulty");
        eq(3, count(life, "activeMap().maxRound(host.session().getDifficulty())"),
                "ZombieLifecycleService maxRound calls pass session difficulty");
        check(!Pattern.compile("activeMap\\(\\)?\\.round\\(\\s*(?:roundNumber|next)\\s*\\)").matcher(zombieAll).find(),
                "Zombie spawn/lifecycle have no legacy no-difficulty activeMap.round(...) calls left");
        check(!zombieAll.contains("activeMap.maxRound()") && !zombieAll.contains("activeMap().maxRound()"),
                "Zombie spawn/lifecycle have no legacy activeMap.maxRound() calls left");
        final int spawnRoundStart = spawn.indexOf("public void spawnRound(");
        final int spawnRoundLookup = spawn.indexOf(
                "activeMap().round(roundNumber, host.session().getDifficulty())", spawnRoundStart);
        final int bannerCall = spawn.indexOf(
                "host.showRoundBanner(DifficultyRoundRules.displayRound(host.activeMap().id(),", spawnRoundStart);
        check(spawnRoundStart >= 0 && spawnRoundLookup > spawnRoundStart && bannerCall > spawnRoundLookup,
                "spawnRound selects its table with session.getDifficulty() before rolling waves/banner");

        // R4-05: the debug helpers moved from dev/DebugCommands to
        // runtime/admin/AdminDebugService; the service reads the live runtime
        // through AdminDebugHost, so fields are reached as host.activeMap() /
        // host.session(). The difficulty rule asserted here is unchanged.
        final String debug = source(Path.of("runtime", "admin", "AdminDebugService.java").toString());
        check(debug.contains("host.activeMap().maxRound(host.session().getDifficulty())"),
                "AdminDebugService round max uses session difficulty");
        check(debug.contains("host.activeMap().round(sourceRound, host.session().getDifficulty()).orElse(null)"),
                "AdminDebugService round lookup uses session difficulty");
        check(!debug.contains("activeMap.maxRound()") && !debug.contains("activeMap.round(sourceRound).orElse(null)"),
                "AdminDebugService has no no-difficulty round lookup left");
        check(!debug.contains("host.activeMap().maxRound()")
                        && !debug.contains("host.activeMap().round(sourceRound).orElse(null)"),
                "AdminDebugService has no no-difficulty host.activeMap() round lookup left");

        final String game = source(Path.of("runtime", "GameManager.java").toString());
        check(game.contains("support.plugin.getConfig().getStringList(\"maps\")"),
                "GameManager.loadMaps reads config.yml maps list");
        check(game.contains("MapRegistry.loadAll(configured, support.plugin::getResource"),
                "GameManager.loadMaps loads maps through MapRegistry");
        check(game.contains("map 'aa' is not loaded; AA gameplay is unavailable"),
                "GameManager reports AA unavailable when the AA map failed to load");
        final String lifecycle = source(Path.of("runtime", "lifecycle", "GameRoundService.java").toString());
        eq(1, count(lifecycle, "state.activeMap().maxRound(state.session().getDifficulty())"),
                "GameRoundService skip-round max uses session difficulty");
        eq(2, count(lifecycle, "state.activeMap().round(targetSource, state.session().getDifficulty()).isEmpty()"),
                "GameRoundService skip-round lookups use session difficulty");
        check(!lifecycle.contains("activeMap.maxRound()") && !lifecycle.contains("activeMap.round(targetSource).isEmpty()"),
                "GameRoundService has no no-difficulty round lookup left");

        // R4-02/R4-02b: the spawn-area logic moved from map/MapRuntime to
        // runtime/map/MapService and then to the focused DoorService (door-gated
        // start areas); activeMap is read through the live MapHost port
        // (host.activeMap()). The acceptance intent is unchanged.
        final String runtime = source(Path.of("runtime", "map", "DoorService.java").toString());
        check(runtime.contains("host.activeMap().isStartArea(area)"),
                "MapService.isSpawnAreaActive delegates to activeMap.isStartArea");
        check(runtime.contains("host.activeMap() == null") && runtime.contains("area.equalsIgnoreCase(\"park_entrance\")"),
                "MapService keeps the no-active-map park_entrance legacy fallback");

        // R4-01/P5: the sidebar logic moved from hud/HudManager to
        // runtime/hud/SidebarService (called by HudService); the activeMap reads are unchanged in content.
        final String hud = source(Path.of("runtime", "hud", "SidebarService.java").toString());
        check(hud.contains("activeMap != null") && hud.contains("activeMap.areaNameAt("),
                "SidebarService reads area from activeMap.areaNameAt (legacy fallback otherwise)");
        final String revive = source(Path.of("components", "ReviveService.java").toString());
        check(revive.contains("host.game.currentMap()") && revive.contains("map.areaNameAt(areaX, areaZ, lang)"),
                "ReviveService knocked-down broadcast reads the active map's area name");
    }

    public static void main(final String[] args) throws Exception {
        testMapKind();
        testAreaDefinition();
        testStartArea();
        testAaAreasMatchLegacy();
        testLegacyConstructorAndFallback();
        testZombieStatOverrideFloor();
        testDifficultyTables();
        testSourceWiring();
        System.out.println("MAP_DATA_MODEL_SELFTEST_PASS=" + passed);
    }
}
