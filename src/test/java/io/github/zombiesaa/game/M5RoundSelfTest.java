package io.github.zombiesaa.game;

import io.github.zombiesaa.map.MapDefinition;
import io.github.zombiesaa.map.MapLoader;
import io.github.zombiesaa.map.RoundDefinition;
import io.github.zombiesaa.map.WaveDefinition;
import io.github.zombiesaa.zombie.CubeSplitRules;
import io.github.zombiesaa.zombie.CubeSpawnSafety;
import io.github.zombiesaa.zombie.GiantWarningSequence;
import io.github.zombiesaa.zombie.RainbowArmorPalette;
import io.github.zombiesaa.zombie.UfoDropRules;
import io.github.zombiesaa.zombie.ZombieRoundStats;
import io.github.zombiesaa.zombie.ZombieKind;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.EnumMap;
import java.util.EnumSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;

/**
 * Dependency-free M5 self-test for the first sixty rounds' spawn table:
 * the 23-kind {@link ZombieKind} catalog, multi-wave {@link RoundDefinition}s,
 * the {@code waves:} map schema in {@link MapLoader}, and the bundled
 * {@code maps/aa.yml} R1–R60 data checked against the archived table
 * ({@code 02_数值表/AA全回合刷怪表.json}) plus the zombiesutils-core 2.7.1
 * wave data ({@code tools/moddata/wavedata_aa.json}).
 *
 * <p>Run with {@code scripts/test-m5.ps1}. Only the pure-JDK classes plus the
 * SnakeYAML jar (for MapLoader) are on the classpath — no Paper API.</p>
 */
public final class M5RoundSelfTest {
    private static int passed = 0;

    private static void check(final boolean ok, final String name) {
        if (!ok) {
            throw new AssertionError("FAIL: " + name);
        }
        passed++;
    }

    private static void eq(final Object expected, final Object actual, final String name) {
        // Number-aware equality so int/long/Integer literals and double stats
        // can all be compared with one overload without Java overload ambiguity.
        final boolean ok;
        if (expected instanceof Number a && actual instanceof Number b) {
            ok = (expected instanceof Double || expected instanceof Float || actual instanceof Double
                    || actual instanceof Float)
                    ? Double.compare(a.doubleValue(), b.doubleValue()) == 0
                    : a.longValue() == b.longValue();
        } else {
            ok = Objects.equals(expected, actual);
        }
        if (!ok) {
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
            throw new AssertionError("FAIL: " + name + " threw " + thrown.getClass().getName(), thrown);
        }
        throw new AssertionError("FAIL: " + name + " did not throw " + expected.getName());
    }

    /**
     * Round totals R1–R30 from the zombiesutils-core 2.7.1 wave data
     * (tools/moddata/wavedata_aa.json; exact). Differs from the NamuWiki draft
     * in R2 (13 vs 14), R15 (36 vs 34), R18 (49 vs 48); the other 27 agree.
     */
    static final int[] SOURCE_TOTALS = {12, 13, 14, 17, 16, 18, 18, 21, 24, 23,
            25, 30, 33, 48, 36, 39, 44, 49, 58, 41, 51, 38, 49, 45, 1, 45, 51, 54, 60, 52};

    /** Wave offsets (seconds from round start) R1–R30 from the table's "波次生成延迟" column. */
    static final int[][] SOURCE_DELAYS = {
            {10, 13, 16, 19}, {10, 14, 18, 22}, {10, 13, 16, 19}, {10, 14, 17, 21, 25, 28},
            {10, 14, 18, 22, 26, 30}, {10, 14, 19, 23, 28, 32}, {10, 15, 19, 23, 27, 31},
            {10, 15, 20, 25, 30, 35}, {10, 14, 19, 23, 28, 32}, {10, 16, 22, 27, 33, 38},
            {10, 16, 21, 27, 32, 38}, {10, 16, 22, 28, 34, 40}, {10, 16, 22, 28, 34, 40},
            {10, 16, 21, 26, 31, 36}, {10, 17, 24, 31, 38, 46}, {10, 16, 22, 27, 33, 38},
            {10, 14, 19, 23, 28, 32}, {10, 14, 19, 23, 28, 32}, {10, 14, 18, 22, 26, 30},
            {10, 15, 21, 26, 31, 36}, {10, 14, 19, 23, 28, 32}, {10, 14, 19, 23, 28, 34},
            {10, 14, 18, 22, 26, 30}, {10, 14, 19, 23, 28, 32}, {10},
            {10, 23, 36}, {10, 22, 34}, {10, 20, 30}, {10, 24, 38}, {10, 22, 34}};

    /**
     * Per-wave zombie_count R1–R30 from the zombiesutils-core 2.7.1 wave data
     * (exact; equals sum of the wave's kind counts; the wave offsets are SOURCE_DELAYS).
     */
    static final int[][] MOD_WAVE_COUNTS = {
            {3, 3, 3, 3}, {4, 3, 3, 3}, {4, 3, 4, 3}, {4, 2, 4, 2, 4, 1}, {4, 2, 3, 2, 3, 2},
            {3, 3, 3, 3, 3, 3}, {3, 3, 3, 3, 3, 3}, {4, 3, 4, 3, 4, 3}, {4, 4, 4, 4, 4, 4},
            {4, 4, 4, 3, 4, 4}, {5, 4, 5, 4, 4, 3}, {6, 4, 6, 4, 6, 4}, {6, 5, 6, 5, 6, 5},
            {8, 8, 8, 8, 8, 8}, {7, 6, 8, 4, 5, 6}, {8, 5, 8, 5, 8, 5}, {8, 8, 7, 7, 7, 7},
            {9, 8, 9, 7, 9, 7}, {10, 10, 10, 9, 10, 9}, {9, 4, 8, 6, 8, 6}, {9, 8, 9, 8, 9, 8},
            {6, 6, 6, 7, 6, 7}, {9, 8, 9, 7, 9, 7}, {7, 8, 7, 8, 7, 8}, {1},
            {15, 15, 15}, {17, 17, 17}, {18, 18, 18}, {20, 20, 20}, {17, 17, 18}};

    /**
     * Per-round, per-kind totals of the generated R1–R30 schedule. Since the
     * zombiesutils-core 2.7.1 wave data (17:30) the totals/wave counts/spawn
     * classes are exact: SLIME/GHAST/GIANT/GOLEM/BOSS counts come from the mod
     * data; only the WINDOW class is still split into species by our documented
     * estimate (listed-order weights, then per-wave proportional to the mod's
     * exact WINDOW counts). Pinned here so the config cannot drift
     * (out/aa_rounds_from_mod_report.txt, docs/M5前三十回合刷怪.md §5.3).
     */
    static final String[][] EXPECTED_KIND_TOTALS = {
            {"alien:8", "eye_hunter:4"},
            {"alien:7", "eye_hunter:4", "pig_zombie:2"},
            {"alien:7", "eye_hunter:5", "space_grunt:2"},
            {"alien:8", "eye_hunter:6", "pig_zombie:3"},
            {"space_grunt:7", "worm_zombie:9"},
            {"alien:9", "space_grunt:6", "space_blaster:3"},
            {"pig_zombie:6", "worm_zombie:12"},
            {"alien:14", "rainbow_zombie:7"},
            {"alien:12", "space_grunt:8", "rainbow_zombie:4"},
            {"alien:17", "blob:6"},
            {"alien:13", "pig_zombie:8", "space_blaster:4"},
            {"alien:15", "worm_zombie:10", "sentinel:5"},
            {"pig_zombie:17", "rainbow_zombie:11", "clown:5"},
            {"space_grunt:16", "worm_zombie:8", "space_blaster:24"},
            {"alien:18", "worm_zombie:9", "blob:8", "giant:1"},
            {"pig_zombie:17", "worm_zombie:11", "blob:6", "sentinel:5"},
            {"alien:18", "pig_zombie:13", "space_grunt:4", "space_blaster:9"},
            {"space_grunt:27", "blob:16", "ghast:6"},
            {"worm_zombie:35", "chagluglu:17", "ghast:6"},
            {"pig_zombie:19", "rainbow_zombie:13", "clown:6", "iron_golem:1", "giant:2"},
            {"sentinel:39", "ghast:12"},
            {"alien:36", "giant_iron:2"},
            {"worm_zombie:27", "blob:22"},
            {"sentinel:36", "ghast:6", "giant_iron:3"},
            {"mega_blob:1"},
            {"magma_blob:45"},
            {"alien:26", "sentinel:17", "chagluglu:8"},
            {"worm_zombie:34", "rainbow_zombie:17", "ghast:3"},
            {"space_grunt:26", "clown:13", "magma_blob:21"},
            {"worm_zombie:28", "sentinel:14", "ghast:6", "giant_diamond:4"}};

    // ------------------------------------------------------------------
    // R31-R60 (zombiesutils-core 2.7.1 wave data, generated by
    // tools/m5_rounds_from_mod_31_60.py; exact spawn classes per wave, only the
    // species inside WINDOW/SLIME are the documented deterministic estimate).
    // ------------------------------------------------------------------

    /** Per-round zombie totals R31-R60 (mod zombie_count sum). */
    static final int[] R31_60_TOTALS = {68, 66, 68, 64, 1, 75, 66, 75, 69, 86, 82, 105, 96, 75, 81, 55, 65, 73, 108, 88, 91, 82, 71, 80, 97, 25, 25, 87, 13, 62};

    /** Per-wave offsets (seconds) R31-R60 (mod ticks/20). */
    static final int[][] R31_60_DELAYS = {
            {10, 22, 34}, {10, 21, 32}, {10, 22, 34}, {10, 22, 34}, {10},
            {10, 22, 34}, {10, 20, 31}, {10, 22, 34}, {10, 22, 34}, {10, 22, 34, 37, 45},
            {10, 21, 32}, {10, 22, 34}, {10, 13, 22, 25, 34, 37}, {10, 22, 34}, {10, 22, 34, 35},
            {10, 21, 32, 35}, {10, 20, 30}, {10, 20, 30, 33}, {10, 21, 32}, {10, 22, 34, 37},
            {10, 20, 30, 33}, {10, 22, 34, 37}, {10, 22, 34, 37}, {10, 20, 32, 35, 39}, {10, 16, 22, 28, 34, 40},
            {10, 14, 18}, {10, 14, 18}, {10, 22, 34, 37, 38}, {10, 14, 18, 22, 26, 30}, {10, 20, 30, 33}};

    /** Per-wave zombie_count R31-R60 (mod zombie_count, exact). */
    static final int[][] R31_60_WAVE_COUNTS = {
            {22, 23, 23}, {24, 21, 21}, {22, 23, 23}, {20, 22, 22}, {1},
            {24, 25, 26}, {21, 22, 23}, {24, 25, 26}, {22, 23, 24}, {26, 28, 25, 6, 1},
            {26, 28, 28}, {35, 35, 35}, {30, 2, 30, 2, 30, 2}, {25, 25, 25}, {35, 22, 23, 1},
            {18, 18, 18, 1}, {28, 28, 9}, {24, 24, 24, 1}, {36, 36, 36}, {28, 30, 28, 2},
            {29, 31, 29, 2}, {26, 28, 26, 2}, {23, 24, 22, 2}, {18, 21, 38, 2, 1}, {19, 19, 19, 19, 20, 1},
            {9, 8, 8}, {9, 8, 8}, {18, 23, 40, 3, 3}, {3, 2, 2, 2, 2, 2}, {20, 20, 21, 1}};

    /** Per-round per-kind totals R31-R60 (pins the reviewed allocation). */
    static final String[][] R31_60_KIND_TOTALS = {
            {"alien:26", "eye_hunter:17", "space_blaster:8", "iron_golem:2", "magma_blob:15"},
            {"pig_zombie:26", "space_grunt:13", "worm_zombie:19", "rainbow_zombie:6", "iron_golem:2"},
            {"alien:28", "sentinel:14", "ghast:9", "iron_golem:2", "magma_blob:15"},
            {"pig_zombie:30", "iron_golem:4", "magma_blob:30"},
            {"mega_magma:1"},
            {"space_grunt:36", "rainbow_zombie:24", "clown:12", "giant_diamond:3"},
            {"sentinel:54", "ghast:9", "giant_diamond:3"},
            {"pig_zombie:36", "worm_zombie:24", "rainbow_zombie:12", "giant_diamond:3"},
            {"giant_diamond:3", "magma_blob:66"},
            {"worm_zombie:36", "sentinel:24", "ghast:9", "chagluglu:12", "giant_diamond:4", "the_old_one:1"},
            {"worm_zombie:40", "ghast:9", "chagluglu:20", "iron_golem:9", "giant_diamond:4"},
            {"pig_zombie:36", "worm_zombie:27", "space_blaster:18", "chagluglu:9", "iron_golem:9", "giant_diamond:6"},
            {"blob:60", "giant_diamond:6", "magma_blob:30"},
            {"space_blaster:54", "iron_golem:12", "giant_diamond:9"},
            {"space_blaster:34", "sentinel:23", "clown:11", "ghast:4", "iron_golem:4", "giant_diamond:3", "the_old_one:2"},
            {"iron_golem:54", "the_old_one:1"},
            {"blob:29", "ghast:6", "iron_golem:12", "giant_diamond:3", "magma_blob:15"},
            {"iron_golem:12", "the_old_one:1", "charged_creeper:60"},
            {"space_blaster:43", "rainbow_zombie:32", "clown:22", "chagluglu:11"},
            {"alien:72", "iron_golem:12", "giant_diamond:4"},
            {"eye_hunter:75", "iron_golem:12", "giant_diamond:4"},
            {"blob:44", "iron_golem:12", "giant_diamond:4", "magma_blob:22"},
            {"clown:55", "iron_golem:12", "giant_diamond:4"},
            {"clown:20", "iron_golem:54", "giant_diamond:4", "the_old_one:2"},
            {"space_blaster:33", "clown:17", "iron_golem:15", "giant_diamond:5", "magma_blob:25", "the_old_one:2"},
            {"iron_golem:24", "mega_blob:1"},
            {"iron_golem:24", "mega_magma:1"},
            {"clown:22", "iron_golem:54", "giant_diamond:6", "the_old_one:5"},
            {"the_old_one:13"},
            {"the_old_one:2", "mini_space_blaster:60"}};

    private static int srcTotal(final int r) {
        return r <= 30 ? SOURCE_TOTALS[r - 1] : R31_60_TOTALS[r - 31];
    }

    private static int[] srcDelays(final int r) {
        return r <= 30 ? SOURCE_DELAYS[r - 1] : R31_60_DELAYS[r - 31];
    }

    private static int[] modWaveCounts(final int r) {
        return r <= 30 ? MOD_WAVE_COUNTS[r - 1] : R31_60_WAVE_COUNTS[r - 31];
    }

    private static String[] kindTotals(final int r) {
        return r <= 30 ? EXPECTED_KIND_TOTALS[r - 1] : R31_60_KIND_TOTALS[r - 31];
    }

    public static void main(final String[] args) throws Exception {
        testZombieKindCatalog();
        testWaveAndRoundValueObjects();
        testBundledRoundTable();
        testWaveAllocationInvariants();
        testR31to60Table();
        testMapLoaderWavesSchema();
        testMapLoaderRejectsBadRounds();
        testCubeSplitRules();
        testCubeSpawnSafety();
        testAddRemainingZombies();
        testBundledGhastSpawnPoints();
        testGiantWarningSequence();
        testRainbowArmorPalette();
        testZombieRoundStats();
        testMapMirrorsMatch();
        System.out.println("M5_SELFTEST_PASS=" + passed);
    }

    // ------------------------------------------------------------------ kinds

    private static void testZombieKindCatalog() {
        eq(23L, ZombieKind.values().length,
                "18 R1-R30 + 4 R31-R60 round kinds + EARTHWORM summon = 23 ZombieKind constants");
        final List<String> expectedIds = List.of("alien", "eye_hunter", "pig_zombie", "space_grunt",
                "worm_zombie", "space_blaster", "rainbow_zombie", "blob", "sentinel", "clown", "ghast",
                "chagluglu", "iron_golem", "giant", "giant_iron", "giant_diamond", "magma_blob", "mega_blob",
                "the_old_one", "mega_magma", "mini_space_blaster", "charged_creeper",
                "earthworm");
        final EnumSet<ZombieKind> ranged = EnumSet.of(ZombieKind.EYE_HUNTER, ZombieKind.SPACE_BLASTER,
                ZombieKind.RAINBOW_ZOMBIE, ZombieKind.CLOWN, ZombieKind.GHAST,
                ZombieKind.MINI_SPACE_BLASTER);
        final List<String> ids = new ArrayList<>();
        for (final ZombieKind kind : ZombieKind.values()) {
            ids.add(kind.id());
            check(kind.displayName() != null && !kind.displayName().isBlank(),
                    kind.id() + " has a display name");
            check(kind.maxHealth() > 0.0, kind.id() + " has positive max health");
            check(kind.attackDamage() >= 0.0, kind.id() + " has non-negative attack damage");
            check(kind.movementSpeed() > 0.0, kind.id() + " has positive movement speed");
            eq(ranged.contains(kind), kind.ranged(), kind.id() + " ranged flag");
            check(ZombieKind.byId(kind.id()) == kind, "byId round-trips " + kind.id());
        }
        eq(expectedIds, ids, "ZombieKind declaration order");
        // byId normalisation (spaces / dashes / case)
        eq(ZombieKind.EYE_HUNTER, ZombieKind.byId("Eye Hunter"), "byId 'Eye Hunter'");
        eq(ZombieKind.GIANT_IRON, ZombieKind.byId("giant-iron"), "byId 'giant-iron'");
        eq(ZombieKind.GIANT_DIAMOND, ZombieKind.byId(" GIANT_DIAMOND "), "byId trimmed upper-case");
        eq(ZombieKind.SPACE_GRUNT, ZombieKind.byId("space grunt"), "byId 'space grunt'");
        eq(null, ZombieKind.byId("no_such_kind"), "byId rejects an unknown id");
        eq(null, ZombieKind.byId(null), "byId accepts null");
        // Existing M2 values must not have changed.
        eq(20.0, ZombieKind.ALIEN.maxHealth(), "Alien keeps 20 HP");
        eq(3.0, ZombieKind.ALIEN.attackDamage(), "Alien keeps 3.0 damage");
        eq(0.23, ZombieKind.ALIEN.movementSpeed(), "Alien keeps 0.23 speed");
        eq(20.0, ZombieKind.EYE_HUNTER.maxHealth(), "Eye Hunter keeps 20 HP");
        eq(0.25, ZombieKind.EYE_HUNTER.movementSpeed(), "Eye Hunter keeps 0.25 speed");
        check(ZombieKind.EYE_HUNTER.ranged(), "Eye Hunter is ranged (skeleton bow)");
    }

    // ----------------------------------------------------------- value objects

    private static Map<ZombieKind, Integer> counts(final Object... pairs) {
        final EnumMap<ZombieKind, Integer> map = new EnumMap<>(ZombieKind.class);
        for (int i = 0; i < pairs.length; i += 2) {
            map.put((ZombieKind) pairs[i], (Integer) pairs[i + 1]);
        }
        return map;
    }

    private static void testWaveAndRoundValueObjects() {
        final WaveDefinition wave = new WaveDefinition(10,
                counts(ZombieKind.ALIEN, 2, ZombieKind.EYE_HUNTER, 1));
        eq(3, wave.totalZombies(), "wave total");
        eq(10, wave.atSeconds(), "wave at");
        eq(3, wave.zombies().get(ZombieKind.ALIEN) + wave.zombies().get(ZombieKind.EYE_HUNTER),
                "wave counts readable");

        // Legacy 2-arg RoundDefinition: one wave released at t=0.
        final RoundDefinition legacy = new RoundDefinition(7, counts(ZombieKind.ALIEN, 5));
        eq(1, legacy.waveCount(), "legacy round has one wave");
        eq(0, legacy.lastWaveSeconds(), "legacy wave is immediate");
        eq(5, legacy.totalZombies(), "legacy round total");
        eq(5, legacy.zombies().get(ZombieKind.ALIEN), "legacy round aggregate");
        eq("", legacy.note(), "legacy round has empty note");

        // Multi-wave round: aggregate across waves, order preserved.
        final RoundDefinition multi = new RoundDefinition(2,
                List.of(new WaveDefinition(10, counts(ZombieKind.ALIEN, 2, ZombieKind.EYE_HUNTER, 2,
                                ZombieKind.PIG_ZOMBIE, 2)),
                        new WaveDefinition(14, counts(ZombieKind.ALIEN, 2, ZombieKind.EYE_HUNTER, 1)),
                        new WaveDefinition(18, counts(ZombieKind.ALIEN, 2, ZombieKind.EYE_HUNTER, 1)),
                        new WaveDefinition(22, counts(ZombieKind.ALIEN, 1, ZombieKind.EYE_HUNTER, 1))),
                "刷新秒杀 / 弹药补给（规律1）");
        eq(4, multi.waveCount(), "multi wave count");
        eq(14, multi.totalZombies(), "multi total");
        eq(22, multi.lastWaveSeconds(), "last wave offset");
        eq(7, multi.zombies().get(ZombieKind.ALIEN), "aggregated alien count");
        eq(5, multi.zombies().get(ZombieKind.EYE_HUNTER), "aggregated eye hunter count");
        eq(2, multi.zombies().get(ZombieKind.PIG_ZOMBIE), "aggregated pig count");
        eq(3, multi.zombies().size(), "aggregate has exactly the kinds present");
        eq(22, multi.waves().get(3).atSeconds(), "wave list indexable");

        // Validation of WaveDefinition
        expectThrows(IllegalArgumentException.class, () -> new WaveDefinition(-1, counts(ZombieKind.ALIEN, 1)),
                "negative wave offset rejected");
        expectThrows(IllegalArgumentException.class, () -> new WaveDefinition(10, Map.of()),
                "empty wave rejected");
        expectThrows(IllegalArgumentException.class, () -> new WaveDefinition(10, counts(ZombieKind.ALIEN, 0)),
                "zero count rejected");

        // Validation of RoundDefinition
        expectThrows(IllegalArgumentException.class, () -> new RoundDefinition(0, counts(ZombieKind.ALIEN, 1)),
                "round 0 rejected");
        expectThrows(IllegalArgumentException.class, () -> new RoundDefinition(1, List.of()),
                "round without waves rejected");
        expectThrows(IllegalArgumentException.class, () -> new RoundDefinition(1,
                        List.of(new WaveDefinition(20, counts(ZombieKind.ALIEN, 1)),
                                new WaveDefinition(10, counts(ZombieKind.ALIEN, 1)))),
                "waves out of ascending at-order rejected");
        // Same-second waves are allowed and keep list order.
        final RoundDefinition sameSecond = new RoundDefinition(1,
                List.of(new WaveDefinition(10, counts(ZombieKind.ALIEN, 1)),
                        new WaveDefinition(10, counts(ZombieKind.EYE_HUNTER, 1))));
        eq(2, sameSecond.waveCount(), "same-second waves allowed");
        eq(2, sameSecond.totalZombies(), "same-second waves both counted");
    }

    // ----------------------------------------------------- bundled R1–R30 data

    private static MapDefinition loadBundled() throws Exception {
        final Path aa = Path.of("plugin", "src", "main", "resources", "maps", "aa.yml");
        check(Files.exists(aa), "bundled aa.yml exists for M5 test: " + aa.toAbsolutePath());
        try (var in = Files.newInputStream(aa)) {
            return MapLoader.load(in);
        }
    }

    private static void testBundledRoundTable() throws Exception {
        final MapDefinition map = loadBundled();
        eq(60, map.maxRound(), "bundled map maxRound is 60 (R1-R60 table installed)");
        eq(60, map.rounds().size(), "bundled map has 60 rounds");
        final EnumSet<ZombieKind> used = EnumSet.noneOf(ZombieKind.class);
        for (int r = 1; r <= 60; r++) {
            final RoundDefinition rd = map.round(r).orElse(null);
            check(rd != null, "round " + r + " present");
            eq(r, rd.number(), "round " + r + " number");
            eq(srcTotal(r), rd.totalZombies(), "round " + r + " total (source)");
            eq(srcDelays(r).length, rd.waveCount(), "round " + r + " wave count (source)");
            final List<WaveDefinition> waves = rd.waves();
            for (int w = 0; w < waves.size(); w++) {
                eq(srcDelays(r)[w], waves.get(w).atSeconds(),
                        "round " + r + " wave " + w + " offset (source)");
                eq(modWaveCounts(r)[w], waves.get(w).totalZombies(),
                        "round " + r + " wave " + w + " zombie_count (mod wave data)");
                check(waves.get(w).totalZombies() > 0, "round " + r + " wave " + w + " non-empty");
            }
            // Aggregated per-kind totals pin the reviewed allocation.
            final Map<ZombieKind, Integer> agg = rd.zombies();
            eq(kindTotals(r).length, agg.size(), "round " + r + " distinct kinds");
            for (final String token : kindTotals(r)) {
                final String[] parts = token.split(":");
                final ZombieKind kind = ZombieKind.byId(parts[0]);
                eq(Integer.parseInt(parts[1]), agg.getOrDefault(kind, 0),
                        "round " + r + " kind total " + parts[0]);
            }
            used.addAll(agg.keySet());
        }
        final EnumSet<ZombieKind> expectedUsed = EnumSet.allOf(ZombieKind.class);
        expectedUsed.remove(ZombieKind.EARTHWORM);
        eq(expectedUsed, used, "all 23 round kinds (and not the earthworm summon) are used in R1-R60");
        // legacy R1-R3 placeholder totals must be gone
        check(map.round(1).get().totalZombies() != 6, "R1 is no longer the old M2 6-zombie placeholder");
        // notes preserved from the source table (— means omitted)
        eq("初始回合", map.round(1).get().note(), "R1 note");
        eq("UFO 开始降落怪物", map.round(10).get().note(), "R10 note");
        eq("巨人开始穿戴钻石套", map.round(30).get().note(), "R30 note");
        eq("", map.round(4).get().note(), "R4 source note '—' becomes an empty note");
        eq("", map.round(19).get().note(), "R19 source note '—' becomes an empty note");
        eq(3124, totalOf(map), "R1-R60 total zombies = 3124 (1025 R1-R30 + 2099 R31-R60)");
        eq(265, wavesOf(map), "R1-R60 total waves = 265 (154 R1-R30 + 111 R31-R60)");
    }

    private static int totalOf(final MapDefinition map) {
        int total = 0;
        for (final RoundDefinition rd : map.rounds()) {
            total += rd.totalZombies();
        }
        return total;
    }

    private static int wavesOf(final MapDefinition map) {
        int total = 0;
        for (final RoundDefinition rd : map.rounds()) {
            total += rd.waveCount();
        }
        return total;
    }

    // ------------------------------------------------------ explicit + spread

    private static int at(final MapDefinition map, final int round, final int waveIndex, final ZombieKind kind) {
        final RoundDefinition rd = map.round(round).orElseThrow();
        return rd.waves().get(waveIndex).zombies().getOrDefault(kind, 0);
    }

    private static void testWaveAllocationInvariants() throws Exception {
        final MapDefinition map = loadBundled();

        // -- Explicit numbers from the archived source --
        eq(7, map.round(5).orElseThrow().zombies().get(ZombieKind.SPACE_GRUNT), "R5 Space Grunt = 7 (explicit)");
        eq(9, map.round(5).orElseThrow().zombies().get(ZombieKind.WORM_ZOMBIE), "R5 Worm Zombie = 9 (explicit)");
        eq(6, map.round(7).orElseThrow().zombies().get(ZombieKind.PIG_ZOMBIE), "R7 Pig Zombie = 6 (explicit)");
        eq(12, map.round(7).orElseThrow().zombies().get(ZombieKind.WORM_ZOMBIE), "R7 Worm Zombie = 12 (explicit)");
        eq(45, map.round(26).orElseThrow().zombies().get(ZombieKind.MAGMA_BLOB), "R26 Magma Blob = 45 (explicit)");
        eq(15, at(map, 26, 0, ZombieKind.MAGMA_BLOB), "R26 wave 1 = 15");
        eq(15, at(map, 26, 1, ZombieKind.MAGMA_BLOB), "R26 wave 2 = 15");
        eq(15, at(map, 26, 2, ZombieKind.MAGMA_BLOB), "R26 wave 3 = 15");
        eq(1, map.round(25).orElseThrow().zombies().get(ZombieKind.MEGA_BLOB), "R25 Mega Blob boss = 1");
        eq(1, at(map, 25, 0, ZombieKind.MEGA_BLOB), "R25 boss in its only wave");

        // -- Giant placements from the "(巨人)" annotations in wave_delays_raw --
        eq(1, at(map, 15, 5, ZombieKind.GIANT), "R15 gold giant at 46s (last wave)");
        eq(1, map.round(15).orElseThrow().zombies().get(ZombieKind.GIANT), "R15 giant total 1");
        eq(1, at(map, 20, 2, ZombieKind.GIANT), "R20 gold giant at 21s");
        eq(1, at(map, 20, 4, ZombieKind.GIANT), "R20 gold giant at 31s");
        eq(2, map.round(20).orElseThrow().zombies().get(ZombieKind.GIANT), "R20 giant total 2");
        eq(1, at(map, 22, 3, ZombieKind.GIANT_IRON), "R22 iron giant at 23s");
        eq(1, at(map, 22, 5, ZombieKind.GIANT_IRON), "R22 iron giant at 34s");
        eq(2, map.round(22).orElseThrow().zombies().get(ZombieKind.GIANT_IRON), "R22 iron giant total 2");
        eq(1, at(map, 24, 1, ZombieKind.GIANT_IRON), "R24 iron giant at 14s");
        eq(1, at(map, 24, 3, ZombieKind.GIANT_IRON), "R24 iron giant at 23s");
        eq(1, at(map, 24, 5, ZombieKind.GIANT_IRON), "R24 iron giant at 32s");
        eq(3, map.round(24).orElseThrow().zombies().get(ZombieKind.GIANT_IRON), "R24 iron giant total 3");
        eq(1, at(map, 30, 0, ZombieKind.GIANT_DIAMOND), "R30 diamond giant at 10s = 1");
        eq(1, at(map, 30, 1, ZombieKind.GIANT_DIAMOND), "R30 diamond giant at 22s = 1");
        eq(2, at(map, 30, 2, ZombieKind.GIANT_DIAMOND), "R30 diamond giant at 34s = 2");
        eq(4, map.round(30).orElseThrow().zombies().get(ZombieKind.GIANT_DIAMOND), "R30 diamond giant total 4");
        for (final int r : new int[] {15, 20, 22, 24, 30}) {
            int giantWaves = 0;
            for (final WaveDefinition w : map.round(r).orElseThrow().waves()) {
                for (final ZombieKind k : new ZombieKind[] {ZombieKind.GIANT, ZombieKind.GIANT_IRON,
                        ZombieKind.GIANT_DIAMOND}) {
                    giantWaves += w.zombies().getOrDefault(k, 0);
                }
            }
            eq(SOURCE_GIANTS.get(r), giantWaves, "R" + r + " giant count across waves = source");
        }

        // Per-wave counts now come from the exact zombiesutils wave data; the old
        // "even spread between waves" heuristic no longer applies (window counts per
        // wave differ, and SLIME/GHAST/GIANT/GOLEM counts are exact mod values).
        for (final RoundDefinition rd : map.rounds()) {
            for (int w = 0; w < rd.waveCount(); w++) {
                eq(modWaveCounts(rd.number())[w], rd.waves().get(w).totalZombies(),
                        "R" + rd.number() + " wave " + w + " count == mod zombie_count");
            }
        }
    }

    /** Giant totals per round (R15 gold 1, R20 gold 2, R22 iron 2, R24 iron 3, R30 diamond 4). */
    private static final Map<Integer, Integer> SOURCE_GIANTS = Map.of(15, 1, 20, 2, 22, 2, 24, 3, 30, 4);

    // ---------------------------------------------------- R31-R60 specifics

    /**
     * R31-R60 spot checks against the zombiesutils-core 2.7.1 wave data: new
     * spawn classes (BOSS -> mega_magma/mega_blob, OLD_ONE -> the_old_one,
     * GIANT -> giant_diamond incl. 彩虹巨人), the WINDOW-only species (charged_creeper,
     * mini_space_blaster) and the SLIME blob/magma_blob estimate. The generic
     * per-round/per-wave loop above already pins every total/wave/kind.
     */
    private static void testR31to60Table() throws Exception {
        final MapDefinition map = loadBundled();
        int subTotal = 0;
        int subWaves = 0;
        final EnumSet<ZombieKind> usedR31 = EnumSet.noneOf(ZombieKind.class);
        for (int r = 31; r <= 60; r++) {
            final RoundDefinition rd = map.round(r).orElseThrow();
            subTotal += rd.totalZombies();
            subWaves += rd.waveCount();
            usedR31.addAll(rd.zombies().keySet());
        }
        eq(2099, subTotal, "R31-R60 total zombies = 2099 (mod wave data)");
        eq(111, subWaves, "R31-R60 total waves = 111");
        // every R31-R60 addition is actually exercised
        for (final ZombieKind k : new ZombieKind[] {ZombieKind.THE_OLD_ONE, ZombieKind.MEGA_MAGMA,
                ZombieKind.MINI_SPACE_BLASTER, ZombieKind.CHARGED_CREEPER}) {
            check(usedR31.contains(k), "R31-R60 uses the new kind " + k.id());
        }

        // BOSS rounds
        eq(1, map.round(35).orElseThrow().zombies().get(ZombieKind.MEGA_MAGMA), "R35 Mega Magma boss = 1");
        eq(1, at(map, 35, 0, ZombieKind.MEGA_MAGMA), "R35 boss in its only wave");
        eq(1, map.round(56).orElseThrow().zombies().get(ZombieKind.MEGA_BLOB), "R56 Mega Blob boss = 1");
        eq(1, at(map, 56, 0, ZombieKind.MEGA_BLOB), "R56 boss at 10s");
        eq(1, map.round(57).orElseThrow().zombies().get(ZombieKind.MEGA_MAGMA), "R57 Mega Magma boss = 1");

        // OLD_ONE rounds (R40+)
        eq(1, map.round(40).orElseThrow().zombies().get(ZombieKind.THE_OLD_ONE), "R40 the_old_one = 1 (45s)");
        eq(1, at(map, 40, 4, ZombieKind.THE_OLD_ONE), "R40 o1 in the last wave");
        eq(13, map.round(59).orElseThrow().zombies().get(ZombieKind.THE_OLD_ONE), "R59 all 13 are the_old_one");
        eq(2, map.round(60).orElseThrow().zombies().get(ZombieKind.THE_OLD_ONE), "R60 the_old_one = 2");

        // GIANT progression: generic 巨人 / 彩虹巨人 both map to giant_diamond (three
        // armoured giants only; ZombieManager.isGiantKind keeps them on street points)
        eq(3, map.round(36).orElseThrow().zombies().get(ZombieKind.GIANT_DIAMOND), "R36 giant (diamond) = 3");
        eq(9, map.round(44).orElseThrow().zombies().get(ZombieKind.GIANT_DIAMOND), "R44 giant (diamond) = 9");
        eq(4, map.round(54).orElseThrow().zombies().get(ZombieKind.GIANT_DIAMOND), "R54 giant (diamond) = 4");
        eq(6, map.round(58).orElseThrow().zombies().get(ZombieKind.GIANT_DIAMOND), "R58 giant (diamond) = 6");

        // WINDOW-only new species
        eq(60, map.round(48).orElseThrow().zombies().get(ZombieKind.CHARGED_CREEPER), "R48 charged creeper = 60");
        eq(20, at(map, 48, 0, ZombieKind.CHARGED_CREEPER), "R48 wave 1 charged creeper = 20");
        eq(60, map.round(60).orElseThrow().zombies().get(ZombieKind.MINI_SPACE_BLASTER),
                "R60 mini space blaster = 60");
        eq(20, at(map, 60, 2, ZombieKind.MINI_SPACE_BLASTER), "R60 wave 3 mini space blaster = 20");

        // SLIME species split when both blob + magma_blob are listed
        eq(60, map.round(43).orElseThrow().zombies().get(ZombieKind.BLOB), "R43 blob = 60");
        eq(30, map.round(43).orElseThrow().zombies().get(ZombieKind.MAGMA_BLOB), "R43 magma_blob = 30");
        eq(44, map.round(52).orElseThrow().zombies().get(ZombieKind.BLOB), "R52 blob = 44");
        eq(22, map.round(52).orElseThrow().zombies().get(ZombieKind.MAGMA_BLOB), "R52 magma_blob = 22");

        // R39 lists an explicit (66) for magma_blob and a (3) giant count
        eq(66, map.round(39).orElseThrow().zombies().get(ZombieKind.MAGMA_BLOB), "R39 magma_blob = 66 (explicit)");
        eq(3, map.round(39).orElseThrow().zombies().get(ZombieKind.GIANT_DIAMOND), "R39 giant = 3 (explicit)");
    }

    // -------------------------------------------------------- MapLoader schema

    private static Map<String, Object> minimalRoot() {
        final Map<String, Object> root = new LinkedHashMap<>();
        root.put("id", "test");
        root.put("world", "TestWorld");
        root.put("spawn", Map.of("x", 0, "y", 64, "z", 0));
        return root;
    }

    private static Map<String, Object> wave(final int at, final Map<String, Object> zombies) {
        final Map<String, Object> wave = new LinkedHashMap<>();
        wave.put("at", at);
        wave.put("zombies", zombies);
        return wave;
    }

    private static Map<String, Object> round(final int number, final List<Map<String, Object>> waves) {
        final Map<String, Object> round = new LinkedHashMap<>();
        round.put("round", number);
        round.put("waves", waves);
        return round;
    }

    private static void testMapLoaderWavesSchema() {
        final Map<String, Object> z1 = new LinkedHashMap<>();
        z1.put("alien", 2);
        z1.put("eye_hunter", 1);
        final Map<String, Object> z2 = new LinkedHashMap<>();
        z2.put("giant_iron", 1);
        final Map<String, Object> r1 = round(1, List.of(wave(10, z1), wave(22, z2)));
        r1.put("total", 4);
        r1.put("note", "test round");
        final Map<String, Object> root = minimalRoot();
        root.put("rounds", List.of(r1));
        final MapDefinition map = MapLoader.fromRoot(root);
        eq(1, map.rounds().size(), "waves schema parsed one round");
        final RoundDefinition rd = map.round(1).orElseThrow();
        eq(2, rd.waveCount(), "waves schema round wave count");
        eq(4, rd.totalZombies(), "waves schema round total");
        eq(22, rd.lastWaveSeconds(), "waves schema last wave offset");
        eq("test round", rd.note(), "waves schema note");
        eq(2, rd.waves().get(0).zombies().get(ZombieKind.ALIEN), "wave 0 alien");
        eq(1, rd.waves().get(1).zombies().get(ZombieKind.GIANT_IRON), "wave 1 giant_iron");
        eq(4, rd.zombies().get(ZombieKind.ALIEN) + rd.zombies().get(ZombieKind.EYE_HUNTER)
                + rd.zombies().get(ZombieKind.GIANT_IRON), "aggregate across two waves");
        eq(ZombieKind.ALIEN, rd.zombies().keySet().iterator().next(), "aggregate iterates in enum order");

        // Legacy one-wave schema still accepted and still immediate.
        final Map<String, Object> legacyRound = new LinkedHashMap<>();
        legacyRound.put("round", 1);
        legacyRound.put("zombies", Map.of("alien", 5, "eye_hunter", 1));
        final Map<String, Object> legacyRoot = minimalRoot();
        legacyRoot.put("rounds", List.of(legacyRound));
        final RoundDefinition legacy = MapLoader.fromRoot(legacyRoot).round(1).orElseThrow();
        eq(1, legacy.waveCount(), "legacy zombies schema = one wave");
        eq(0, legacy.lastWaveSeconds(), "legacy wave at t=0");
        eq(6, legacy.totalZombies(), "legacy total");

        // "total" is optional; omitting it keeps the parsed sum.
        final Map<String, Object> noTotal = round(1, List.of(wave(5, Map.of("alien", 3))));
        final Map<String, Object> noTotalRoot = minimalRoot();
        noTotalRoot.put("rounds", List.of(noTotal));
        eq(3, MapLoader.fromRoot(noTotalRoot).round(1).orElseThrow().totalZombies(), "total field optional");
    }

    private static void testMapLoaderRejectsBadRounds() {
        final Map<String, Object> goodZ = new LinkedHashMap<>();
        goodZ.put("alien", 2);

        // total mismatch
        final Map<String, Object> badTotal = round(1, List.of(wave(10, goodZ)));
        badTotal.put("total", 5);
        final Map<String, Object> r1 = minimalRoot();
        r1.put("rounds", List.of(badTotal));
        expectThrows(IllegalArgumentException.class, () -> MapLoader.fromRoot(r1),
                "round total that disagrees with its waves is rejected");

        // out-of-order offsets
        final Map<String, Object> unordered = round(1, List.of(wave(20, goodZ), wave(10, goodZ)));
        final Map<String, Object> r2 = minimalRoot();
        r2.put("rounds", List.of(unordered));
        expectThrows(IllegalArgumentException.class, () -> MapLoader.fromRoot(r2),
                "waves not ordered by at are rejected");

        // negative offset
        final Map<String, Object> negative = round(1, List.of(wave(-5, goodZ)));
        final Map<String, Object> r3 = minimalRoot();
        r3.put("rounds", List.of(negative));
        expectThrows(IllegalArgumentException.class, () -> MapLoader.fromRoot(r3),
                "negative wave offset is rejected");

        // fractional offset
        final Map<String, Object> fractionalWave = new LinkedHashMap<>();
        fractionalWave.put("at", 10.5);
        fractionalWave.put("zombies", goodZ);
        final Map<String, Object> fractional = round(1, List.of(fractionalWave));
        final Map<String, Object> r4 = minimalRoot();
        r4.put("rounds", List.of(fractional));
        expectThrows(IllegalArgumentException.class, () -> MapLoader.fromRoot(r4),
                "fractional wave offset is rejected");

        // unknown kind inside a wave
        final Map<String, Object> badKind = round(1, List.of(wave(10, Map.of("no_such_kind", 2))));
        final Map<String, Object> r5 = minimalRoot();
        r5.put("rounds", List.of(badKind));
        expectThrows(IllegalArgumentException.class, () -> MapLoader.fromRoot(r5),
                "unknown kind in a wave is rejected");

        // unknown kind must not be silently mapped to a legacy name
        final Map<String, Object> oldAlias = round(1, List.of(wave(10, Map.of("worm", 2))));
        final Map<String, Object> r6 = minimalRoot();
        r6.put("rounds", List.of(oldAlias));
        expectThrows(IllegalArgumentException.class, () -> MapLoader.fromRoot(r6),
                "ZombieKind ids are exact: appearance-only alias 'worm' is not a round kind");

        // empty waves
        final Map<String, Object> emptyWaves = round(1, List.of());
        final Map<String, Object> r7 = minimalRoot();
        r7.put("rounds", List.of(emptyWaves));
        expectThrows(IllegalArgumentException.class, () -> MapLoader.fromRoot(r7),
                "empty waves list is rejected");

        // empty wave zombies map
        final Map<String, Object> noZombies = new LinkedHashMap<>();
        noZombies.put("at", 10);
        noZombies.put("zombies", Map.of());
        final Map<String, Object> r8 = minimalRoot();
        r8.put("rounds", List.of(round(1, List.of(noZombies))));
        expectThrows(IllegalArgumentException.class, () -> MapLoader.fromRoot(r8),
                "wave with no zombies is rejected");

        // missing "at"
        final Map<String, Object> missingAt = new LinkedHashMap<>();
        missingAt.put("zombies", goodZ);
        final Map<String, Object> r9 = minimalRoot();
        r9.put("rounds", List.of(round(1, List.of(missingAt))));
        expectThrows(IllegalArgumentException.class, () -> MapLoader.fromRoot(r9),
                "wave without at/delay is rejected");

        // zero count
        final Map<String, Object> zero = round(1, List.of(wave(10, Map.of("alien", 0))));
        final Map<String, Object> r10 = minimalRoot();
        r10.put("rounds", List.of(zero));
        expectThrows(IllegalArgumentException.class, () -> MapLoader.fromRoot(r10),
                "zero zombie count is rejected");

        // rounds must stay contiguous from 1
        final Map<String, Object> r11 = minimalRoot();
        r11.put("rounds", List.of(round(1, List.of(wave(10, goodZ))), round(3, List.of(wave(10, goodZ)))));
        expectThrows(IllegalArgumentException.class, () -> MapLoader.fromRoot(r11),
                "non-contiguous round numbers are rejected");

        // fractional zombie count must not truncate silently
        final Map<String, Object> fractionCount = round(1, List.of(wave(10, Map.of("alien", 2.9))));
        final Map<String, Object> r12 = minimalRoot();
        r12.put("rounds", List.of(fractionCount));
        expectThrows(IllegalArgumentException.class, () -> MapLoader.fromRoot(r12),
                "fractional zombie count is rejected");

        // fractional total must not truncate silently
        final Map<String, Object> fractionTotal = round(1, List.of(wave(10, goodZ)));
        fractionTotal.put("total", 2.7);
        final Map<String, Object> r13 = minimalRoot();
        r13.put("rounds", List.of(fractionTotal));
        expectThrows(IllegalArgumentException.class, () -> MapLoader.fromRoot(r13),
                "fractional total is rejected");

        // two spellings of the same normalised kind must not silently overwrite
        final Map<String, Object> dupKeys = new LinkedHashMap<>();
        dupKeys.put("eye_hunter", 2);
        dupKeys.put("eye-hunter", 3);
        final Map<String, Object> r14 = minimalRoot();
        r14.put("rounds", List.of(round(1, List.of(wave(10, dupKeys)))));
        expectThrows(IllegalArgumentException.class, () -> MapLoader.fromRoot(r14),
                "normalised duplicate kind keys are rejected");

        // an explicitly empty rounds list must not fall back to the 3-round M2 placeholder
        final Map<String, Object> r15 = minimalRoot();
        r15.put("rounds", List.of());
        expectThrows(IllegalArgumentException.class, () -> MapLoader.fromRoot(r15),
                "explicitly empty rounds list is rejected");

        // levels map (rounds: {1: {...}}) cannot carry waves -> clear error
        final Map<String, Object> mapForm = minimalRoot();
        final Map<String, Object> m1 = new LinkedHashMap<>();
        m1.put("waves", List.of(wave(10, Map.of("alien", 2))));
        mapForm.put("rounds", Map.of("1", m1));
        expectThrows(IllegalArgumentException.class, () -> MapLoader.fromRoot(mapForm),
                "map-form rounds with waves is rejected with a clear error");
    }

    private static void testMapMirrorsMatch() throws Exception {
        final Path mirror = Path.of("maps", "aa.yml");
        final Path bundled = Path.of("plugin", "src", "main", "resources", "maps", "aa.yml");
        check(Files.exists(mirror), "mirror maps/aa.yml exists");
        eq(Files.readString(mirror), Files.readString(bundled),
                "maps/aa.yml mirror equals the bundled plugin resource");
    }

    // --------------------------------------------------- cube death split

    private static void testCubeSplitRules() {
        // ---- 7-stage Mega Blob / Mega Magma split chain (user live data 18:2x) ----
        eq(23, CubeSplitRules.KING_SIZE, "Mega king NBT Size 23");
        eq(0, CubeSplitRules.TERMINAL_SIZE, "terminal stage NBT Size 0");
        eq(7, CubeSplitRules.SPLIT_CHAIN_SIZES.length, "7 split stages");
        eq(23, CubeSplitRules.SPLIT_CHAIN_SIZES[0], "stage 1 size 23");
        eq(15, CubeSplitRules.SPLIT_CHAIN_SIZES[1], "stage 2 size 15");
        eq(11, CubeSplitRules.SPLIT_CHAIN_SIZES[2], "stage 3 size 11");
        eq(7, CubeSplitRules.SPLIT_CHAIN_SIZES[3], "stage 4 size 7");
        eq(3, CubeSplitRules.SPLIT_CHAIN_SIZES[4], "stage 5 size 3");
        eq(1, CubeSplitRules.SPLIT_CHAIN_SIZES[5], "stage 6 size 1");
        eq(0, CubeSplitRules.SPLIT_CHAIN_SIZES[6], "stage 7 size 0");
        eq(15, CubeSplitRules.nextSplitSize(23), "23 -> 15");
        eq(11, CubeSplitRules.nextSplitSize(15), "15 -> 11");
        eq(7, CubeSplitRules.nextSplitSize(11), "11 -> 7");
        eq(3, CubeSplitRules.nextSplitSize(7), "7 -> 3");
        eq(1, CubeSplitRules.nextSplitSize(3), "3 -> 1");
        eq(0, CubeSplitRules.nextSplitSize(1), "1 -> 0");
        eq(-1, CubeSplitRules.nextSplitSize(0), "0 is terminal");
        eq(-1, CubeSplitRules.nextSplitSize(4), "4 is not on the 7-stage chain");
        check(CubeSplitRules.splits(23), "stage 1 splits");
        check(CubeSplitRules.splits(1), "stage 6 (size 1) splits into size 0");
        check(!CubeSplitRules.splits(0), "stage 7 (size 0) does not split");
        eq(900.0, CubeSplitRules.splitHealth(23), "stage 1 hp 900");
        eq(324.0, CubeSplitRules.splitHealth(15), "stage 2 hp 324");
        eq(144.0, CubeSplitRules.splitHealth(11), "stage 3 hp 144");
        eq(64.0, CubeSplitRules.splitHealth(7), "stage 4 hp 64 (8^2)");
        eq(16.0, CubeSplitRules.splitHealth(3), "stage 5 hp 16 (4^2)");
        eq(4.0, CubeSplitRules.splitHealth(1), "stage 6 hp 4 (2^2)");
        eq(1.0, CubeSplitRules.splitHealth(0), "stage 7 hp 1 (1^2)");
        eq(90.0, CubeSplitRules.megaMagmaArmor(23), "Mega Magma stage-1 armour 90");
        eq(48.0, CubeSplitRules.megaMagmaArmor(15), "stage-2 armour (15+1)*3 = 48");
        eq(3.0, CubeSplitRules.megaMagmaArmor(0), "stage-7 armour (0+1)*3 = 3");
        // 16:0x correction: ONLY the cube kings split; their children are ordinary
        // blobs, and small blob / magma_blob do NOT split — they spawn tiny and grow.
        check(CubeSplitRules.splitsOnDeath(ZombieKind.MEGA_BLOB), "Mega Blob (slime king) splits on death");
        check(CubeSplitRules.splitsOnDeath(ZombieKind.MEGA_MAGMA), "Mega Magma (magma king) splits on death");
        check(!CubeSplitRules.splitsOnDeath(ZombieKind.BLOB), "small blob does NOT split on death");
        check(!CubeSplitRules.splitsOnDeath(ZombieKind.MAGMA_BLOB), "magma_blob does NOT split on death");
        check(!CubeSplitRules.splitsOnDeath(ZombieKind.ALIEN), "Alien does not split");
        check(!CubeSplitRules.splitsOnDeath(ZombieKind.EARTHWORM), "Earthworm does not split");
        eq(ZombieKind.BLOB, CubeSplitRules.splitChildKind(ZombieKind.MEGA_BLOB),
                "Mega Blob children are blob family");
        eq(ZombieKind.MAGMA_BLOB, CubeSplitRules.splitChildKind(ZombieKind.MEGA_MAGMA),
                "Mega Magma children are magma family");
        eq(null, CubeSplitRules.splitChildKind(ZombieKind.BLOB), "blob has no split-child kind");
        eq(null, CubeSplitRules.splitChildKind(ZombieKind.MAGMA_BLOB), "magma_blob has no split-child kind");
        // Growth: blob + magma_blob spawn at size 1 and grow 1 -> 2 -> 4.
        check(CubeSplitRules.grows(ZombieKind.BLOB), "blob grows");
        check(CubeSplitRules.grows(ZombieKind.MAGMA_BLOB), "magma_blob grows");
        check(!CubeSplitRules.grows(ZombieKind.MEGA_BLOB), "Mega Blob king does not grow");
        check(!CubeSplitRules.grows(ZombieKind.MEGA_MAGMA), "Mega Magma king does not grow");
        check(!CubeSplitRules.grows(ZombieKind.ALIEN), "Alien does not grow");
        eq(1, CubeSplitRules.INITIAL_GROWTH_SIZE, "growing blobs spawn at size 1");
        eq(4, CubeSplitRules.FULL_SIZE, "fully grown blob size 4");
        eq(2, CubeSplitRules.nextGrowthSize(1), "size 1 -> 2");
        eq(4, CubeSplitRules.nextGrowthSize(2), "size 2 -> 4");
        eq(-1, CubeSplitRules.nextGrowthSize(4), "size 4 is already full grown");
        eq(-1, CubeSplitRules.nextGrowthSize(8), "size 8 is not a growth stage");
        check(CubeSplitRules.GROW_INTERVAL_MILLIS > 0L, "growth interval is positive");
        eq(0.5, CubeSplitRules.growthAttackDamage(ZombieKind.BLOB, 1), "blob size 1 attack 0.5");
        eq(1.0, CubeSplitRules.growthAttackDamage(ZombieKind.BLOB, 2), "blob size 2 attack 1.0");
        eq(2.0, CubeSplitRules.growthAttackDamage(ZombieKind.BLOB, 4), "blob size 4 attack 2.0");
        eq(0.75, CubeSplitRules.growthAttackDamage(ZombieKind.MAGMA_BLOB, 1), "magma_blob size 1 attack 0.75");
        eq(1.5, CubeSplitRules.growthAttackDamage(ZombieKind.MAGMA_BLOB, 2), "magma_blob size 2 attack 1.5");
        eq(3.0, CubeSplitRules.growthAttackDamage(ZombieKind.MAGMA_BLOB, 4), "magma_blob size 4 attack 3.0");
        // Earthworm: the Worm Zombie death summon kind exists and is not a round kind.
        eq(ZombieKind.EARTHWORM, ZombieKind.byId("earthworm"), "earthworm kind exists");
        check(!CubeSplitRules.grows(ZombieKind.EARTHWORM), "earthworm is not a growing cube");
        // 16:0x UFO airdrop rule: from round 12 on, the FIRST wave of the round
        // is dropped from the sky (slow falling); other rounds/waves unchanged.
        check(!UfoDropRules.isDropRound(11), "round 11 has no UFO drop");
        check(UfoDropRules.isDropRound(12), "round 12 has a UFO drop");
        check(UfoDropRules.isDropRound(30), "round 30 has a UFO drop");
        check(UfoDropRules.isAirdropKind(ZombieKind.SENTINEL), "only Sentinel is UFO-airdropped (tofix3)");
        check(!UfoDropRules.isAirdropKind(ZombieKind.ALIEN), "Alien spawns normally");
        check(!UfoDropRules.isAirdropKind(ZombieKind.GIANT_DIAMOND), "R30 diamond giant is NOT airdropped (street point)");
        check(!UfoDropRules.isAirdropKind(ZombieKind.WORM_ZOMBIE), "Worm Zombie spawns normally");
        check(!UfoDropRules.isAirdropKind(ZombieKind.BLOB), "blob spawns normally");
        eq(12, UfoDropRules.FROM_ROUND, "UFO airdrop starts at round 12");
        // Vanilla 2 + rand(3) children: roll 0/1/2 -> 2/3/4.
        eq(2, CubeSplitRules.childCount(0), "roll 0 -> 2 children");
        eq(3, CubeSplitRules.childCount(1), "roll 1 -> 3 children");
        eq(4, CubeSplitRules.childCount(2), "roll 2 -> 4 children");
        expectThrows(IllegalArgumentException.class, () -> CubeSplitRules.childCount(3),
                "roll 3 is out of range");
        expectThrows(IllegalArgumentException.class, () -> CubeSplitRules.childCount(-1),
                "negative roll is out of range");
        // Vanilla size^2 health.
        eq(64.0, CubeSplitRules.maxHealth(8), "size 8 hp 64");
        eq(16.0, CubeSplitRules.maxHealth(4), "size 4 hp 16 (matches Blob placeholder)");
        eq(4.0, CubeSplitRules.maxHealth(2), "size 2 hp 4");
        eq(1.0, CubeSplitRules.maxHealth(1), "size 1 hp 1");
        // Attack damage scales down with the child size (placeholder base never exceeded).
        eq(4.0, CubeSplitRules.scaledAttackDamage(8.0, 8, 4), "mega 8 dmg -> size 4 child 4.0");
        eq(2.0, CubeSplitRules.scaledAttackDamage(8.0, 8, 2), "mega 8 dmg -> size 2 child 2.0");
        eq(1.0, CubeSplitRules.scaledAttackDamage(8.0, 8, 1), "mega 8 dmg -> size 1 child 1.0");
        eq(1.0, CubeSplitRules.scaledAttackDamage(2.0, 4, 2), "blob 2 dmg -> size 2 child 1.0");
        eq(0.5, CubeSplitRules.scaledAttackDamage(2.0, 4, 1), "blob 2 dmg -> size 1 child 0.5");
        eq(1.5, CubeSplitRules.scaledAttackDamage(3.0, 4, 2), "magma 3 dmg -> size 2 child 1.5");
        eq(0.0, CubeSplitRules.scaledAttackDamage(3.0, 4, 0), "zero-size child deals 0");
        eq(0.0, CubeSplitRules.scaledAttackDamage(0.0, 4, 2), "zero parent damage stays 0");
        eq(2.0, CubeSplitRules.scaledAttackDamage(2.0, 4, 4), "never above the parent damage");
    }

    // ------------------------------- cube spawn / growth space safety (18:2x)

    private static void testCubeSpawnSafety() {
        // Vanilla-ish cube footprint: ceil(0.51 × (Size + 1)).
        eq(2, CubeSpawnSafety.edgeBlocks(1), "size 1 needs a 2-block edge");
        eq(2, CubeSpawnSafety.edgeBlocks(2), "size 2 needs a 2-block edge");
        eq(3, CubeSpawnSafety.edgeBlocks(4), "size 4 needs a 3-block edge");
        eq(5, CubeSpawnSafety.edgeBlocks(8), "size 8 needs a 5-block edge");
        eq(13, CubeSpawnSafety.edgeBlocks(23), "size 23 needs a 13-block edge");
        eq(1, CubeSpawnSafety.halfWidthBlocks(1), "size 1 half width 1");
        eq(1, CubeSpawnSafety.halfWidthBlocks(4), "size 4 half width 1");
        eq(6, CubeSpawnSafety.halfWidthBlocks(23), "size 23 half width 6");
        eq(CubeSpawnSafety.edgeBlocks(4), CubeSpawnSafety.heightBlocks(4), "height matches edge for cubes");
        eq(8, CubeSpawnSafety.cellCount(2, 2), "2x2x2 grid = 8 cells");
        eq(27, CubeSpawnSafety.cellCount(3, 3), "3x3x3 grid = 27 cells");
        // Growing 1→2 needs a 2x2x2 clear column; 2→4 needs 3x3x3.
        final boolean[] clear2 = new boolean[CubeSpawnSafety.cellCount(2, 2)];
        for (int i = 0; i < clear2.length; i++) {
            clear2[i] = true;
        }
        check(CubeSpawnSafety.hasRoom(clear2, 2, 2), "clear 2x2x2 column allows size-2 growth");
        final boolean[] blocked2 = clear2.clone();
        blocked2[3] = false;
        check(!CubeSpawnSafety.hasRoom(blocked2, 2, 2), "one blocked cell rejects size-2 growth");
        final boolean[] clear3 = new boolean[CubeSpawnSafety.cellCount(3, 3)];
        for (int i = 0; i < clear3.length; i++) {
            clear3[i] = true;
        }
        check(CubeSpawnSafety.hasRoom(clear3, 3, 3), "clear 3x3x3 column allows size-4 growth");
        check(!CubeSpawnSafety.hasRoom(new boolean[5], 3, 3), "too-short occupancy array is rejected");
        check(!CubeSpawnSafety.hasRoom(null, 2, 2), "null occupancy array is rejected");
        // index() covers unique cells.
        eq(0, CubeSpawnSafety.index(0, 0, 0, 2), "index origin");
        eq(7, CubeSpawnSafety.index(1, 1, 1, 2), "index last cell of 2x2x2");
        // Void fall threshold (arena floor y≈71; the escapee was y=-27).
        check(CubeSpawnSafety.isFallen(-27.0, CubeSpawnSafety.DEFAULT_SAFE_MIN_Y), "y=-27 is fallen");
        check(!CubeSpawnSafety.isFallen(71.0, CubeSpawnSafety.DEFAULT_SAFE_MIN_Y), "y=71 is safe");
        check(!CubeSpawnSafety.isFallen(CubeSpawnSafety.DEFAULT_SAFE_MIN_Y, CubeSpawnSafety.DEFAULT_SAFE_MIN_Y),
                "exactly at the safe floor is safe");
        check(CubeSpawnSafety.isFallen(CubeSpawnSafety.DEFAULT_SAFE_MIN_Y - 0.01, CubeSpawnSafety.DEFAULT_SAFE_MIN_Y),
                "just below the safe floor is fallen");
        eq(50.0, CubeSpawnSafety.DEFAULT_SAFE_MIN_Y, "safe floor is y=50");
        // Bounded growth retries.
        check(CubeSpawnSafety.withinGrowRetryBudget(0), "0 retries still allowed");
        check(CubeSpawnSafety.withinGrowRetryBudget(CubeSpawnSafety.MAX_GROW_RETRIES - 1), "last retry allowed");
        check(!CubeSpawnSafety.withinGrowRetryBudget(CubeSpawnSafety.MAX_GROW_RETRIES), "retry budget exhausted");
    }

    // -------------------------------- 18:0x Ghast ring spawn points (bundled)

    private static void testBundledGhastSpawnPoints() throws Exception {
        final MapDefinition map = loadBundled();
        final var pts = map.ghastSpawnPoints();
        eq(8, pts.size(), "8 fixed ghast ring points");
        eq(3, map.giantSpawnPoints().size(), "giant street points still 3");
        final java.util.Set<String> seen = new java.util.HashSet<>();
        for (final var p : pts) {
            eq(84.0, p.y(), "ghast spawn Y = 84 (ground 72 + giant height)");
            final double dx = p.x() - 0.0;
            final double dz = p.z() - 12.0;
            final double r = Math.hypot(dx, dz);
            check(Math.abs(r - 8.0) < 0.51, "ghast point on the R=8 ring: " + p.x() + "," + p.z() + " r=" + r);
            check(seen.add(p.x() + "/" + p.z()), "ghast points are distinct");
        }
    }

    // ------------------------------------ 17:5x Giant spawn warning sounds

    private static void testGiantWarningSequence() {
        eq(180, GiantWarningSequence.WARNING_LEAD_TICKS, "warning lead = 180 ticks (9.0 s)");
        eq(6, GiantWarningSequence.convertedCount(), "six converted plays");
        eq(List.of(0, 20, 40, 80, 100, 120), java.util.Arrays.stream(GiantWarningSequence.convertedOffsets())
                .boxed().toList(), "converted offsets 0/20/40/80/100/120 ticks");
        eq(180, GiantWarningSequence.CURE_OFFSET_TICKS, "cure at +180 ticks (= spawn)");
        eq(2.0f, GiantWarningSequence.CONVERTED_PITCH, "converted pitch 2.0");
        eq(0.5f, GiantWarningSequence.CURE_PITCH, "cure pitch 0.5");
        eq(20, GiantWarningSequence.startDelayTicks(200), "wave at 10 s -> warning starts 1 s after round start");
        eq(-80, GiantWarningSequence.startDelayTicks(100), "wave at 5 s cannot carry the full warning");
        check(GiantWarningSequence.fits(200), "10 s wave fits the 9 s warning");
        check(!GiantWarningSequence.fits(100), "5 s wave does not fit");
        // round-trip: last converted + 60 ticks of silence == cure == wave moment
        final int[] offs = GiantWarningSequence.convertedOffsets();
        eq(GiantWarningSequence.CURE_OFFSET_TICKS, offs[offs.length - 1] + 60,
                "60 ticks of silence between the last converted and the cure");
    }

    // -------------------------------------- 16:59 tofix3 / rainbow armour

    private static void testRainbowArmorPalette() {
        eq(142, RainbowArmorPalette.size(), "DYE_AURORA palette has 142 frames (user attachment)");
        eq(2, RainbowArmorPalette.TICKS_PER_FRAME, "100 ms per frame = 2 ticks");
        eq(0x048F95, RainbowArmorPalette.colorAt(0), "frame 0 colour");
        eq(0x0E9696, RainbowArmorPalette.colorAt(1), "frame 1 colour");
        eq(RainbowArmorPalette.colorAt(141), RainbowArmorPalette.colorAt(0),
                "last frame == first frame (seamless loop)");
        eq(RainbowArmorPalette.colorAt(1), RainbowArmorPalette.colorAt(143), "colorAt wraps around");
        eq(RainbowArmorPalette.colorAt(0), RainbowArmorPalette.colorAt(-142), "negative frame wraps");
    }

    private static void testZombieRoundStats() {
        eq(20.0, ZombieRoundStats.maxHealth(ZombieKind.ALIEN, 1), "Alien R1 hp 20");
        eq(20.0, ZombieRoundStats.maxHealth(ZombieKind.ALIEN, 7), "Alien R7 hp 20");
        eq(22.0, ZombieRoundStats.maxHealth(ZombieKind.ALIEN, 8), "Alien R8 hp 22 (tofix3 anchor)");
        eq(25.0, ZombieRoundStats.maxHealth(ZombieKind.ALIEN, 11), "Alien R11 hp 25");
        eq(30.0, ZombieRoundStats.maxHealth(ZombieKind.ALIEN, 15), "Alien R15 hp 30");
        eq(34.0, ZombieRoundStats.maxHealth(ZombieKind.ALIEN, 17), "Alien R17 hp 34");
        eq(34.0, ZombieRoundStats.maxHealth(ZombieKind.ALIEN, 30), "Alien R30 hp 34");
        eq(80.0, ZombieRoundStats.maxHealth(ZombieKind.ALIEN, 50), "Alien R50 hp 80");
        eq(25.0, ZombieKind.SPACE_GRUNT.maxHealth(), "Space Grunt 25 HP (initial, tofix3)");
        eq(20.0, ZombieKind.PIG_ZOMBIE.maxHealth(), "Pig Zombie 20 HP (R4, tofix3)");
        eq(25.0, ZombieRoundStats.maxHealth(ZombieKind.SPACE_GRUNT, 5), "other kinds: kind value");
        eq("WOODEN_AXE", ZombieRoundStats.mainHandForRound(ZombieKind.ALIEN, 1), "Alien R1 wooden axe");
        eq("WOODEN_AXE", ZombieRoundStats.mainHandForRound(ZombieKind.ALIEN, 7), "Alien R7 wooden axe");
        eq("STONE_AXE", ZombieRoundStats.mainHandForRound(ZombieKind.ALIEN, 8), "Alien R8 stone axe");
        eq("IRON_AXE", ZombieRoundStats.mainHandForRound(ZombieKind.ALIEN, 9), "Alien R9 iron axe");
        eq("IRON_AXE", ZombieRoundStats.mainHandForRound(ZombieKind.ALIEN, 30), "Alien R30 iron axe");
        eq("STONE_SWORD", ZombieRoundStats.mainHandForRound(ZombieKind.SPACE_GRUNT, 17), "Space Grunt R17 stone sword");
        eq("IRON_SWORD", ZombieRoundStats.mainHandForRound(ZombieKind.SPACE_GRUNT, 18), "Space Grunt R18 iron sword");
        eq("IRON_SWORD", ZombieRoundStats.mainHandForRound(ZombieKind.SPACE_GRUNT, 28), "Space Grunt R28 iron sword");
        eq("DIAMOND_SWORD", ZombieRoundStats.mainHandForRound(ZombieKind.SPACE_GRUNT, 29), "Space Grunt R29 diamond sword");
        eq(null, ZombieRoundStats.mainHandForRound(ZombieKind.EYE_HUNTER, 10), "Eye Hunter keeps its bow");
        eq(null, ZombieRoundStats.mainHandForRound(ZombieKind.WORM_ZOMBIE, 10), "Worm Zombie: no round weapon override");
        // R31-R60 additions: no archived growth curve -> constant kind values.
        eq(900.0, ZombieRoundStats.maxHealth(ZombieKind.MEGA_MAGMA, 57), "Mega Magma constant 900 HP (stage 1)");
        eq(250.0, ZombieRoundStats.maxHealth(ZombieKind.THE_OLD_ONE, 59), "The Old One constant 250 HP (tofix3)");
        eq(250.0, ZombieRoundStats.maxHealth(ZombieKind.MINI_SPACE_BLASTER, 60),
                "Mini Space Blaster constant 250 HP (Fandom R60+)");
        eq(null, ZombieRoundStats.mainHandForRound(ZombieKind.THE_OLD_ONE, 59),
                "The Old One keeps its appearance diamond sword");
    }

    // ------------------------------------------- remaining counter for splits

    private static void testAddRemainingZombies() {
        final GamePlayer alice = new GamePlayer(new UUID(0L, 1L), "Alice");
        final GameSession s = new GameSession("aa", List.of(alice));
        check(!s.addRemainingZombies(1), "addRemainingZombies refused before RUNNING");
        check(s.markRunning(), "session enters RUNNING for split test");
        eq(0, s.getRemainingZombies(), "fresh RUNNING session has 0 remaining");
        check(!s.addRemainingZombies(0), "count 0 refused");
        check(!s.addRemainingZombies(-3), "negative count refused");
        eq(0, s.getRemainingZombies(), "refused adds leave remaining at 0");
        check(s.beginRound(1, 12), "beginRound(1, 12)");
        check(s.addRemainingZombies(3), "a split adds 3 children");
        eq(15, s.getRemainingZombies(), "remaining 12 -> 15");
        check(s.addRemainingZombies(4), "a second split adds 4");
        eq(19, s.getRemainingZombies(), "remaining 15 -> 19");
        // Killing the 12 original zombies is not enough: the 7 split children remain.
        for (int i = 0; i < 12; i++) {
            eq(0L, s.recordZombieKill(alice.getUuid(), 0L), "kill " + i + " records with zero base gold");
        }
        eq(7, s.getRemainingZombies(), "12 kills leave the 7 split children");
        check(!s.isRoundClear(), "round is NOT clear while split children are alive");
        // Killing the children (which are ordinary tracked zombies) finishes the round.
        for (int i = 0; i < 7; i++) {
            s.recordZombieKill(alice.getUuid(), 0L);
        }
        eq(0, s.getRemainingZombies(), "after the children die remaining is 0");
        check(s.isRoundClear(), "round clear only after the children are killed");
        eq(19L, alice.getKills(), "kills counter includes the 19 tracked zombies");
        // A discarded child (e.g. removed without a kill) also decrements.
        check(s.beginRound(2, 1), "beginRound(2, 1)");
        check(s.addRemainingZombies(2), "two children added in round 2");
        check(s.discardRemainingZombie(), "discard one child");
        eq(2, s.getRemainingZombies(), "1 parent + 2 children - 1 discarded = 2");
        check(s.markGameOver(false), "session ends");
        check(!s.addRemainingZombies(1), "addRemainingZombies refused after GAME_OVER");
        eq(2, s.getRemainingZombies(), "GAME_OVER keeps the remaining counter unchanged");
    }
}
