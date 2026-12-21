package io.github.zombiesaa.game;

import io.github.zombiesaa.map.MapDefinition;
import io.github.zombiesaa.map.MapLoader;
import io.github.zombiesaa.map.RoundDefinition;
import io.github.zombiesaa.map.WaveDefinition;
import io.github.zombiesaa.zombie.CubeSplitRules;
import io.github.zombiesaa.zombie.CubeSpawnSafety;
import io.github.zombiesaa.zombie.DamageReductionRules;
import io.github.zombiesaa.zombie.EndgameRules;
import io.github.zombiesaa.zombie.ElderGuardianWarningSequence;
import io.github.zombiesaa.zombie.FireballRules;
import io.github.zombiesaa.zombie.GiantWarningSequence;
import io.github.zombiesaa.zombie.HeavyMobRules;
import io.github.zombiesaa.zombie.InstaKillRules;
import io.github.zombiesaa.zombie.RainbowArmorPalette;
import io.github.zombiesaa.zombie.RangedVolleyRules;
import io.github.zombiesaa.zombie.SpecialMobRules;
import io.github.zombiesaa.zombie.SpaceBlasterRules;
import io.github.zombiesaa.zombie.StrengthRules;
import io.github.zombiesaa.zombie.UfoDropRules;
import io.github.zombiesaa.zombie.UfoVisualRules;
import io.github.zombiesaa.zombie.ZombieRoundStats;
import io.github.zombiesaa.zombie.ZombieKind;
import io.github.zombiesaa.weapon.WeaponState;
import io.github.zombiesaa.weapon.WeaponType;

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
 * Dependency-free M5 self-test for the full 105-round spawn table:
 * the 31-kind {@link ZombieKind} catalog (30 round kinds + EARTHWORM summon),
 * multi-wave {@link RoundDefinition}s, the {@code waves:} map schema in
 * {@link MapLoader}, and the bundled {@code maps/aa.yml} R1–R105 data checked
 * against the archived table ({@code 02_数值表/AA全回合刷怪表.json}) plus the
 * zombiesutils-core 2.7.1 wave data ({@code tools/moddata/wavedata_aa.json}).
 * R61–R105 (appended 2026-12-20 by {@code tools/m5_rounds_from_mod_61_105.py})
 * add the eight new kinds zombie_wolf, blaze, fire_lord, molten_zombie,
 * rainbow_giant, da_bomb, guardian_zombie and world_ender.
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
            {"clown:20", "iron_golem:54", "rainbow_giant:4", "the_old_one:2"},
            {"space_blaster:33", "clown:17", "iron_golem:15", "rainbow_giant:5", "magma_blob:25", "the_old_one:2"},
            {"iron_golem:24", "mega_blob:1"},
            {"iron_golem:24", "mega_magma:1"},
            {"clown:22", "iron_golem:54", "rainbow_giant:6", "the_old_one:5"},
            {"the_old_one:13"},
            {"the_old_one:2", "mini_space_blaster:60"}};

    // ------------------------------------------------------------------
    // R61-R105 (zombiesutils-core 2.7.1 wave data, appended 2026-12-20 by
    // tools/m5_rounds_from_mod_61_105.py; exact totals/waves/delays and exact
    // spawn classes per wave; only the species split inside multi-species
    // WINDOW classes is the documented listed-order weight estimate).
    // ------------------------------------------------------------------

    /** Per-round zombie totals R61-R105 (mod zombie_count sum; 45 rounds). */
    static final int[] R61_105_TOTALS = {
            90, 70, 90, 92, 87, 89, 86, 87, 87, 84, 95, 73, 92, 90, 86, 91, 89, 90, 89, 89,
            95, 75, 95, 96, 93, 94, 94, 93, 92, 91, 97, 77, 97, 98, 95, 95, 94, 95, 95, 97,
            1, 1, 1, 1, 1};

    /**
     * Per-wave offsets (seconds) R61-R105 (mod ticks/20).  All R61-R100 cycles
     * are 6 waves @10/14/18/22/26/30s except R76 (mod ticks 540/640 -> 27s/32s)
     * and the R101-R105 final rounds (@5s, one wave). R75 was corrected from
     * the mod 27/32s to 26/30s by the user's 2026-12-20 Giant spec.
     */
    static final int[][] R61_105_DELAYS = {
            {10, 14, 18, 22, 26, 30}, {10, 14, 18, 22, 26, 30}, {10, 14, 18, 22, 26, 30},
            {10, 14, 18, 22, 26, 30}, {10, 14, 18, 22, 26, 30}, {10, 14, 18, 22, 26, 30},
            {10, 14, 18, 22, 26, 30}, {10, 14, 18, 22, 26, 30}, {10, 14, 18, 22, 26, 30},
            {10, 14, 18, 22, 26, 30}, {10, 14, 18, 22, 26, 30}, {10, 14, 18, 22, 26, 30},
            {10, 14, 18, 22, 26, 30}, {10, 14, 18, 22, 26, 30}, {10, 14, 18, 22, 26, 30},
            {10, 14, 18, 22, 27, 32}, {10, 14, 18, 22, 26, 30}, {10, 14, 18, 22, 26, 30},
            {10, 14, 18, 22, 26, 30}, {10, 14, 18, 22, 26, 30}, {10, 14, 18, 22, 26, 30},
            {10, 14, 18, 22, 26, 30}, {10, 14, 18, 22, 26, 30}, {10, 14, 18, 22, 26, 30},
            {10, 14, 18, 22, 26, 30}, {10, 14, 18, 22, 26, 30}, {10, 14, 18, 22, 26, 30},
            {10, 14, 18, 22, 26, 30}, {10, 14, 18, 22, 26, 30}, {10, 14, 18, 22, 26, 30},
            {10, 14, 18, 22, 26, 30}, {10, 14, 18, 22, 26, 30}, {10, 14, 18, 22, 26, 30},
            {10, 14, 18, 22, 26, 30}, {10, 14, 18, 22, 26, 30}, {10, 14, 18, 22, 26, 30},
            {10, 14, 18, 22, 26, 30}, {10, 14, 18, 22, 26, 30}, {10, 14, 18, 22, 26, 30},
            {10, 14, 18, 22, 26, 30}, {5}, {5}, {5}, {5}, {5}};

    /** Per-wave zombie_count R61-R105 (mod zombie_count, exact). */
    static final int[][] R61_105_WAVE_COUNTS = {
            {20, 14, 14, 14, 14, 14}, {20, 10, 10, 10, 10, 10}, {10, 16, 16, 16, 16, 16},
            {20, 14, 14, 14, 15, 15}, {20, 16, 12, 13, 13, 13}, {10, 16, 12, 17, 17, 17},
            {10, 15, 15, 15, 15, 16}, {10, 15, 15, 15, 16, 16}, {10, 15, 15, 15, 16, 16},
            {10, 14, 13, 16, 15, 16}, {20, 15, 15, 15, 15, 15}, {20, 12, 11, 10, 10, 10},
            {10, 17, 17, 16, 16, 16}, {17, 14, 14, 15, 15, 15}, {18, 14, 13, 14, 14, 13},
            {11, 17, 12, 17, 17, 17}, {10, 17, 16, 15, 15, 16}, {12, 16, 15, 15, 16, 16},
            {10, 16, 16, 15, 16, 16}, {10, 15, 15, 16, 16, 17}, {20, 15, 15, 15, 15, 15},
            {20, 12, 12, 11, 10, 10}, {10, 17, 17, 17, 17, 17}, {20, 15, 15, 16, 15, 15},
            {20, 16, 14, 15, 15, 13}, {11, 17, 13, 18, 18, 17}, {10, 17, 17, 17, 15, 18},
            {13, 16, 16, 16, 16, 16}, {11, 17, 17, 15, 16, 16}, {10, 15, 15, 17, 17, 17},
            {20, 16, 16, 15, 15, 15}, {20, 12, 12, 12, 11, 10}, {10, 18, 18, 17, 17, 17},
            {20, 15, 15, 16, 16, 16}, {20, 16, 14, 15, 15, 15}, {11, 17, 13, 18, 18, 18},
            {10, 17, 17, 17, 17, 16}, {13, 16, 16, 16, 17, 17}, {11, 17, 17, 16, 17, 17},
            {11, 16, 16, 18, 18, 18}, {1}, {1}, {1}, {1}, {1}};

    /** Per-round per-kind totals R61-R105 (pins the reviewed species allocation). */
    static final String[][] R61_105_KIND_TOTALS = {
            {"magma_blob:20", "zombie_wolf:70"},
            {"clown:70"},
            {"charged_creeper:60", "zombie_wolf:30"},
            {"worm_zombie:70", "the_old_one:2", "blaze:20"},
            {"sentinel:39", "blaze:6", "fire_lord:26", "molten_zombie:13", "rainbow_giant:3"},
            {"magma_blob:15", "charged_creeper:49", "da_bomb:25"},
            {"magma_blob:35", "the_old_one:1", "fire_lord:33", "molten_zombie:17"},
            {"worm_zombie:40", "iron_golem:25", "the_old_one:2", "da_bomb:20"},
            {"eye_hunter:43", "clown:28", "the_old_one:2", "mini_space_blaster:14"},
            {"clown:45", "iron_golem:25", "the_old_one:8", "rainbow_giant:6"},
            {"magma_blob:20", "zombie_wolf:75"},
            {"clown:73"},
            {"charged_creeper:61", "zombie_wolf:31"},
            {"worm_zombie:67", "the_old_one:3", "blaze:20"},
            {"sentinel:38", "blaze:6", "fire_lord:26", "molten_zombie:13", "rainbow_giant:3"},
            {"magma_blob:15", "charged_creeper:51", "da_bomb:25"},
            {"magma_blob:35", "the_old_one:1", "fire_lord:35", "molten_zombie:18"},
            {"worm_zombie:42", "iron_golem:25", "the_old_one:2", "da_bomb:21"},
            {"eye_hunter:44", "clown:29", "the_old_one:2", "mini_space_blaster:14"},
            {"clown:48", "iron_golem:25", "the_old_one:10", "rainbow_giant:6"},
            {"magma_blob:20", "zombie_wolf:75"},
            {"clown:75"},
            {"charged_creeper:63", "zombie_wolf:32"},
            {"worm_zombie:73", "the_old_one:3", "blaze:20"},
            {"sentinel:42", "blaze:6", "fire_lord:28", "molten_zombie:14", "rainbow_giant:3"},
            {"magma_blob:15", "charged_creeper:53", "da_bomb:26"},
            {"magma_blob:35", "the_old_one:1", "fire_lord:39", "molten_zombie:19"},
            {"worm_zombie:44", "iron_golem:25", "the_old_one:2", "da_bomb:22"},
            {"clown:45", "the_old_one:2", "mini_space_blaster:30", "guardian_zombie:15"},
            {"clown:50", "iron_golem:25", "the_old_one:10", "rainbow_giant:6"},
            {"magma_blob:20", "zombie_wolf:77"},
            {"clown:77"},
            {"charged_creeper:65", "zombie_wolf:32"},
            {"worm_zombie:75", "the_old_one:3", "blaze:20"},
            {"sentinel:43", "blaze:6", "fire_lord:29", "molten_zombie:14", "rainbow_giant:3"},
            {"magma_blob:15", "charged_creeper:53", "da_bomb:27"},
            {"magma_blob:35", "the_old_one:1", "fire_lord:39", "molten_zombie:19"},
            {"worm_zombie:45", "iron_golem:25", "the_old_one:2", "da_bomb:23"},
            {"clown:47", "the_old_one:2", "mini_space_blaster:31", "guardian_zombie:15"},
            {"clown:56", "iron_golem:25", "the_old_one:10", "rainbow_giant:6"},
            {"world_ender:1"},
            {"the_old_one:1"},
            {"the_old_one:1"},
            {"the_old_one:1"},
            {"the_old_one:1"}};

    private static int srcTotal(final int r) {
        return r <= 30 ? SOURCE_TOTALS[r - 1]
                : r <= 60 ? R31_60_TOTALS[r - 31] : R61_105_TOTALS[r - 61];
    }

    private static int[] srcDelays(final int r) {
        return r <= 30 ? SOURCE_DELAYS[r - 1]
                : r <= 60 ? R31_60_DELAYS[r - 31] : R61_105_DELAYS[r - 61];
    }

    private static int[] modWaveCounts(final int r) {
        return r <= 30 ? MOD_WAVE_COUNTS[r - 1]
                : r <= 60 ? R31_60_WAVE_COUNTS[r - 31] : R61_105_WAVE_COUNTS[r - 61];
    }

    private static String[] kindTotals(final int r) {
        return r <= 30 ? EXPECTED_KIND_TOTALS[r - 1]
                : r <= 60 ? R31_60_KIND_TOTALS[r - 31] : R61_105_KIND_TOTALS[r - 61];
    }

    public static void main(final String[] args) throws Exception {
        testZombieKindCatalog();
        testWaveAndRoundValueObjects();
        testBundledRoundTable();
        testWaveAllocationInvariants();
        testR31to60Table();
        testR61to105Table();
        testMapLoaderWavesSchema();
        testMapLoaderRejectsBadRounds();
        testCubeSplitRules();
        testCubeSpawnSafety();
        testAddRemainingZombies();
        testBundledGhastSpawnPoints();
        testGiantWarningSequence();
        testUfoVisualRules();
        testRainbowArmorPalette();
        testSpaceBlasterRules();
        testTask35RangedRules();
        testZombieRoundStats();
        testMovementSpeedRules();
        testTask36Rules();
        testTask21Rules();
        testIronGolemAuthoritativeTable();
        testTask38HeavyMobRules();
        testEndgameRules();
        testMapMirrorsMatch();
        System.out.println("M5_SELFTEST_PASS=" + passed);
    }

    // ------------------------------------------------------------------ kinds

    private static void testZombieKindCatalog() {
        eq(31L, ZombieKind.values().length,
                "18 R1-R30 + 4 R31-R60 + 8 R61-R105 round kinds + EARTHWORM summon = 31 ZombieKind constants");
        final List<String> expectedIds = List.of("alien", "eye_hunter", "pig_zombie", "space_grunt",
                "worm_zombie", "space_blaster", "rainbow_zombie", "blob", "sentinel", "clown", "ghast",
                "chagluglu", "iron_golem", "giant", "giant_iron", "giant_diamond", "magma_blob", "mega_blob",
                "the_old_one", "mega_magma", "mini_space_blaster", "charged_creeper",
                "zombie_wolf", "blaze", "fire_lord", "molten_zombie", "rainbow_giant", "da_bomb",
                "guardian_zombie", "world_ender",
                "earthworm");
        final EnumSet<ZombieKind> ranged = EnumSet.of(ZombieKind.EYE_HUNTER, ZombieKind.SPACE_BLASTER,
                ZombieKind.RAINBOW_ZOMBIE, ZombieKind.CLOWN, ZombieKind.GHAST,
                ZombieKind.MINI_SPACE_BLASTER, ZombieKind.BLAZE, ZombieKind.GUARDIAN_ZOMBIE,
                ZombieKind.WORLD_ENDER);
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
        // 2026-12-20 xAlign authoritative table: Zombie (= ALIEN) 3.0 attack /
        // 0.38 speed; the other kinds' defaults are their first anchors where
        // they only appear late, otherwise a low round-1 baseline.
        eq(20.0, ZombieKind.ALIEN.maxHealth(), "Alien keeps 20 HP");
        eq(3.0, ZombieKind.ALIEN.attackDamage(), "Zombie (alien) Attack Power 3.0");
        eq(0.38, ZombieKind.ALIEN.movementSpeed(), "Zombie (alien) speed 0.38 (xAlign)");
        eq(20.0, ZombieKind.EYE_HUNTER.maxHealth(), "Eye Hunter keeps 20 HP");
        eq(2.0, ZombieKind.EYE_HUNTER.attackDamage(), "Eye Hunter Attack Power 2.0");
        eq(0.37, ZombieKind.EYE_HUNTER.movementSpeed(),
                "Eye Hunter late speed default 0.37 (task-51 table; R1 0.33 via ZombieRoundStats)");
        check(ZombieKind.EYE_HUNTER.ranged(), "Eye Hunter is ranged (skeleton bow)");
        // R61-R105 additions: ids parse and the xAlign stats stay pinned.
        eq(ZombieKind.ZOMBIE_WOLF, ZombieKind.byId("Zombie Wolf"), "byId 'Zombie Wolf' -> zombie_wolf");
        eq(ZombieKind.RAINBOW_GIANT, ZombieKind.byId("rainbow-giant"), "byId 'rainbow-giant' -> rainbow_giant");
        eq(ZombieKind.GUARDIAN_ZOMBIE, ZombieKind.byId("guardian_zombie"), "byId guardian_zombie");
        eq(ZombieKind.WORLD_ENDER, ZombieKind.byId("world_ender"), "byId world_ender");
        eq(200.0, ZombieKind.ZOMBIE_WOLF.maxHealth(), "Zombie Wolf default HP 200 (R61 anchor)");
        eq(80.0, ZombieKind.BLAZE.maxHealth(), "Blaze default HP 80 (R64 anchor)");
        eq(6.0, ZombieKind.BLAZE.attackDamage(), "Blaze Attack Power 6.0 (xAlign)");
        eq(120.0, ZombieKind.FIRE_LORD.maxHealth(), "Fire Lord default HP 120 (R65 anchor)");
        eq(120.0, ZombieKind.MOLTEN_ZOMBIE.maxHealth(), "Molten Zombie default HP 120 (R65 anchor)");
        eq(650.0, ZombieKind.RAINBOW_GIANT.maxHealth(),
                "Rainbow Giant default HP 650 (R54 anchor; per-round values via ZombieRoundStats)");
        eq(50.0, ZombieKind.DA_BOMB.maxHealth(), "Da Bomb default HP 50 (R66 anchor)");
        eq(100.0, ZombieKind.GUARDIAN_ZOMBIE.maxHealth(), "Guardian Zombie default HP 100 (R89 anchor)");
        eq(500.0, ZombieKind.WORLD_ENDER.maxHealth(), "World Ender HP 500 (archived NamuWiki cross-check)");
        eq(2.0, ZombieKind.WORLD_ENDER.attackDamage(), "World Ender Attack Power 2.0 (xAlign)");
        // Giant family base Attack Power 50.0 with Weakness 8 -> effective 18.0.
        for (final ZombieKind giant : new ZombieKind[] {ZombieKind.GIANT, ZombieKind.GIANT_IRON,
                ZombieKind.GIANT_DIAMOND, ZombieKind.RAINBOW_GIANT}) {
            eq(50.0, giant.attackDamage(), giant.id() + " base Attack Power 50.0 (xAlign)");
            eq(18.0, ZombieRoundStats.effectiveAttackDamage(giant),
                    giant.id() + " effective melee 18.0 after Weakness 8 (50 - 8 x 4)");
        }
        eq(18.0, ZombieRoundStats.GIANT_MELEE_DAMAGE, "Giant Weakness 8 formula constant 18.0");
        // Full 2026-12-20 xAlign Attack Power column, one assertion per kind.
        final Object[] xalignAttack = {
                ZombieKind.ALIEN, 3.0, ZombieKind.EYE_HUNTER, 2.0, ZombieKind.PIG_ZOMBIE, 5.0,
                ZombieKind.WORM_ZOMBIE, 3.0, ZombieKind.EARTHWORM, 3.0,
                ZombieKind.SPACE_BLASTER, 3.0, ZombieKind.RAINBOW_ZOMBIE, 3.0,
                ZombieKind.BLOB, 0.0, ZombieKind.SENTINEL, 3.0, ZombieKind.CLOWN, 3.0,
                ZombieKind.GHAST, 0.0, ZombieKind.CHAGLUGLU, 3.0, ZombieKind.IRON_GOLEM, 0.0,
                ZombieKind.GIANT, 50.0, ZombieKind.GIANT_IRON, 50.0,
                ZombieKind.GIANT_DIAMOND, 50.0, ZombieKind.RAINBOW_GIANT, 50.0,
                ZombieKind.MAGMA_BLOB, 0.0, ZombieKind.THE_OLD_ONE, 3.0,
                ZombieKind.MEGA_BLOB, 0.0, ZombieKind.MEGA_MAGMA, 0.0,
                ZombieKind.MINI_SPACE_BLASTER, 3.0, ZombieKind.CHARGED_CREEPER, 2.0,
                ZombieKind.ZOMBIE_WOLF, 4.0, ZombieKind.BLAZE, 6.0,
                ZombieKind.FIRE_LORD, 3.0, ZombieKind.MOLTEN_ZOMBIE, 3.0,
                ZombieKind.DA_BOMB, 3.0, ZombieKind.GUARDIAN_ZOMBIE, 3.0,
                ZombieKind.WORLD_ENDER, 2.0,
        };
        for (int i = 0; i < xalignAttack.length; i += 2) {
            final ZombieKind k = (ZombieKind) xalignAttack[i];
            eq((Double) xalignAttack[i + 1], k.attackDamage(), k.id() + " Attack Power (xAlign table)");
        }
        eq(4.0, ZombieKind.SPACE_GRUNT.attackDamage(),
                "Space Grunt is not in the xAlign table and keeps attack 4.0");
        eq(0.0, ZombieKind.IRON_GOLEM.attackDamage(), "Iron Golem Attack Power 0.0 (xAlign)");
        eq(0.0, ZombieRoundStats.effectiveAttackDamage(ZombieKind.IRON_GOLEM),
                "Iron Golem ATTACK_DAMAGE 0.0; task-21 manual melee uses Strength instead");
        // xAlign speed column: Zombie 0.38, Worm Zombie 0.36. Earthworm's enum
        // field is the legacy 0.465 fallback; its live spawn speed is 0.345
        // (see the ZombieRoundStats.movementSpeed checks below).
        eq(0.38, ZombieKind.ALIEN.movementSpeed(), "Zombie speed 0.38 (xAlign)");
        eq(0.36, ZombieKind.WORM_ZOMBIE.movementSpeed(), "Worm Zombie speed 0.36 (xAlign)");
        eq(0.465, ZombieKind.EARTHWORM.movementSpeed(),
                "Earthworm enum fallback 0.465 (live spawn speed is ZombieRoundStats 0.345)");
        check(ZombieKind.RAINBOW_GIANT.movementSpeed() > 0.0, "Rainbow Giant has positive speed");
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
        eq(105, map.maxRound(), "bundled map maxRound is 105 (R1-R105 table installed)");
        eq(105, map.rounds().size(), "bundled map has 105 rounds");
        final EnumSet<ZombieKind> used = EnumSet.noneOf(ZombieKind.class);
        for (int r = 1; r <= 105; r++) {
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
        eq(expectedUsed, used, "all 30 round kinds (and not the earthworm summon) are used in R1-R105");
        // legacy R1-R3 placeholder totals must be gone
        check(map.round(1).get().totalZombies() != 6, "R1 is no longer the old M2 6-zombie placeholder");
        // notes preserved from the source table (— means omitted)
        eq("初始回合", map.round(1).get().note(), "R1 note");
        eq("UFO 开始降落怪物", map.round(10).get().note(), "R10 note");
        eq("巨人开始穿戴钻石套", map.round(30).get().note(), "R30 note");
        eq("", map.round(4).get().note(), "R4 source note '—' becomes an empty note");
        eq("", map.round(19).get().note(), "R19 source note '—' becomes an empty note");
        eq(6733, totalOf(map), "R1-R105 total zombies = 6733 (1025 R1-R30 + 2099 R31-R60 + 3609 R61-R105)");
        eq(510, wavesOf(map), "R1-R105 total waves = 510 (154 R1-R30 + 111 R31-R60 + 245 R61-R105)");
        check(map.round(106).isEmpty(), "round 106 is absent (no extra round past R105)");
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

        // GIANT progression (2026-12-20 15:2x authoritative spec): R30–53 are
        // giant_diamond; R54–100 are rainbow_giant (R54/R55/R58 were wrongly
        // giant_diamond before the spec fix).
        eq(3, map.round(36).orElseThrow().zombies().get(ZombieKind.GIANT_DIAMOND), "R36 giant (diamond) = 3");
        eq(9, map.round(44).orElseThrow().zombies().get(ZombieKind.GIANT_DIAMOND), "R44 giant (diamond) = 9");
        eq(4, map.round(54).orElseThrow().zombies().get(ZombieKind.RAINBOW_GIANT), "R54 rainbow giant = 4");
        eq(5, map.round(55).orElseThrow().zombies().get(ZombieKind.RAINBOW_GIANT), "R55 rainbow giant = 5");
        eq(6, map.round(58).orElseThrow().zombies().get(ZombieKind.RAINBOW_GIANT), "R58 rainbow giant = 6");
        eq(0, map.round(54).orElseThrow().zombies().getOrDefault(ZombieKind.GIANT_DIAMOND, 0),
                "R54 no longer lists giant_diamond");
        eq(0, map.round(58).orElseThrow().zombies().getOrDefault(ZombieKind.GIANT_DIAMOND, 0),
                "R58 no longer lists giant_diamond");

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

    // ---------------------------------------------------- R61-R105 specifics

    /**
     * R61-R105 spot checks against the zombiesutils-core 2.7.1 wave data and
     * cycle templates: new kinds (zombie_wolf, blaze, fire_lord, molten_zombie,
     * rainbow_giant, da_bomb, guardian_zombie, world_ender), the multi-species
     * WINDOW estimates, the X0 six-wave structure, the mod-vs-archive number
     * differences (R71/R74/R87/R99 totals; R76 27/32s; R75 corrected to 26/30s
     * by the 2026-12-20 Giant spec), and the R101-R105
     * final rounds.  The generic per-round loop above already pins every
     * total / wave count / offset / kind total for all 105 rounds.
     */
    private static void testR61to105Table() throws Exception {
        final MapDefinition map = loadBundled();
        int subTotal = 0;
        int subWaves = 0;
        final EnumSet<ZombieKind> usedR61 = EnumSet.noneOf(ZombieKind.class);
        for (int r = 61; r <= 105; r++) {
            final RoundDefinition rd = map.round(r).orElseThrow();
            subTotal += rd.totalZombies();
            subWaves += rd.waveCount();
            usedR61.addAll(rd.zombies().keySet());
            for (final WaveDefinition wave : rd.waves()) {
                check(wave.totalZombies() > 0, "R" + r + " has no empty wave");
                check(wave.zombies().values().stream().allMatch(c -> c > 0),
                        "R" + r + " has no non-positive count");
            }
        }
        eq(3609, subTotal, "R61-R105 total zombies = 3609 (mod wave data)");
        eq(245, subWaves, "R61-R105 total waves = 245");
        for (final ZombieKind k : new ZombieKind[] {ZombieKind.ZOMBIE_WOLF, ZombieKind.BLAZE,
                ZombieKind.FIRE_LORD, ZombieKind.MOLTEN_ZOMBIE, ZombieKind.RAINBOW_GIANT,
                ZombieKind.DA_BOMB, ZombieKind.GUARDIAN_ZOMBIE, ZombieKind.WORLD_ENDER}) {
            check(usedR61.contains(k), "R61-R105 uses the new kind " + k.id());
        }
        eq(17, usedR61.size(), "R61-R105 uses 17 distinct kinds (8 new + 9 returning)");
        check(!usedR61.contains(ZombieKind.EARTHWORM), "R61-R105 never lists the earthworm summon");

        // X1 / X2 / X3 (R61-63): single/multi-species WINDOW + SLIME.
        eq(90, map.round(61).orElseThrow().totalZombies(), "R61 total 90");
        eq(6, map.round(61).orElseThrow().waveCount(), "R61 6 waves");
        eq(70, map.round(61).orElseThrow().zombies().get(ZombieKind.ZOMBIE_WOLF), "R61 zombie wolf = 70");
        eq(20, map.round(61).orElseThrow().zombies().get(ZombieKind.MAGMA_BLOB), "R61 magma blob = 20");
        eq(20, at(map, 61, 0, ZombieKind.ZOMBIE_WOLF), "R61 wave 1 (10s) zombie wolf = 20");
        eq(4, at(map, 61, 1, ZombieKind.MAGMA_BLOB), "R61 wave 2 magma blob = 4");
        eq(70, map.round(62).orElseThrow().zombies().get(ZombieKind.CLOWN), "R62 pure clown = 70");
        eq(60, map.round(63).orElseThrow().zombies().get(ZombieKind.CHARGED_CREEPER), "R63 charged creeper = 60");
        eq(30, map.round(63).orElseThrow().zombies().get(ZombieKind.ZOMBIE_WOLF), "R63 zombie wolf = 30");

        // X4 (R64/74/84/94): worm + blaze + o1; o1 at 26/30s for R64, 22/26/30s for R74+.
        eq(92, map.round(64).orElseThrow().totalZombies(), "R64 total 92");
        eq(70, map.round(64).orElseThrow().zombies().get(ZombieKind.WORM_ZOMBIE), "R64 worm zombie = 70");
        eq(20, map.round(64).orElseThrow().zombies().get(ZombieKind.BLAZE), "R64 blaze = 20");
        eq(2, map.round(64).orElseThrow().zombies().get(ZombieKind.THE_OLD_ONE), "R64 the_old_one = 2");
        eq(4, at(map, 64, 1, ZombieKind.BLAZE), "R64 wave 2 blaze = 4");
        eq(1, at(map, 64, 4, ZombieKind.THE_OLD_ONE), "R64 o1 at 26s");
        eq(1, at(map, 64, 5, ZombieKind.THE_OLD_ONE), "R64 o1 at 30s");
        eq(0, at(map, 64, 3, ZombieKind.THE_OLD_ONE), "R64 no o1 at 22s");
        eq(90, map.round(74).orElseThrow().totalZombies(), "R74 total 90 (mod; archive says 86)");
        eq(3, map.round(74).orElseThrow().zombies().get(ZombieKind.THE_OLD_ONE), "R74 o1 = 3");
        eq(1, at(map, 74, 3, ZombieKind.THE_OLD_ONE), "R74 o1 at 22s");
        eq(1, at(map, 74, 4, ZombieKind.THE_OLD_ONE), "R74 o1 at 26s");
        eq(1, at(map, 74, 5, ZombieKind.THE_OLD_ONE), "R74 o1 at 30s");

        // X5 (R65/75/85/95): sentinel/fire_lord/molten split + blaze 6 + 3 rainbow giants.
        eq(39, map.round(65).orElseThrow().zombies().get(ZombieKind.SENTINEL), "R65 sentinel = 39");
        eq(6, map.round(65).orElseThrow().zombies().get(ZombieKind.BLAZE), "R65 blaze = 6");
        eq(26, map.round(65).orElseThrow().zombies().get(ZombieKind.FIRE_LORD), "R65 fire lord = 26");
        eq(13, map.round(65).orElseThrow().zombies().get(ZombieKind.MOLTEN_ZOMBIE), "R65 molten zombie = 13");
        eq(3, map.round(65).orElseThrow().zombies().get(ZombieKind.RAINBOW_GIANT), "R65 rainbow giant = 3");
        eq(1, at(map, 65, 3, ZombieKind.RAINBOW_GIANT), "R65 rainbow giant at 22s");
        eq(1, at(map, 65, 4, ZombieKind.RAINBOW_GIANT), "R65 rainbow giant at 26s");
        eq(1, at(map, 65, 5, ZombieKind.RAINBOW_GIANT), "R65 rainbow giant at 30s");
        eq(6, at(map, 65, 1, ZombieKind.BLAZE), "R65 blaze wave 2 = 6");
        eq(86, map.round(75).orElseThrow().totalZombies(), "R75 total 86");
        eq(26, map.round(75).orElseThrow().waves().get(4).atSeconds(), "R75 wave 5 at 26s (2026-12-20 Giant spec)");
        eq(30, map.round(75).orElseThrow().lastWaveSeconds(), "R75 last wave at 30s (2026-12-20 Giant spec)");
        eq(1, at(map, 75, 4, ZombieKind.RAINBOW_GIANT), "R75 rainbow giant at 26s");
        eq(1, at(map, 75, 5, ZombieKind.RAINBOW_GIANT), "R75 rainbow giant at 30s");
        eq(3, map.round(85).orElseThrow().zombies().get(ZombieKind.RAINBOW_GIANT), "R85 rainbow giant = 3");
        eq(3, map.round(95).orElseThrow().zombies().get(ZombieKind.RAINBOW_GIANT), "R95 rainbow giant = 3");

        // X6 (R66-96): magma_blob + charged_creeper/da_bomb split.
        eq(15, map.round(66).orElseThrow().zombies().get(ZombieKind.MAGMA_BLOB), "R66 magma blob = 15");
        eq(49, map.round(66).orElseThrow().zombies().get(ZombieKind.CHARGED_CREEPER), "R66 charged creeper = 49");
        eq(25, map.round(66).orElseThrow().zombies().get(ZombieKind.DA_BOMB), "R66 da bomb = 25");
        eq(5, at(map, 66, 3, ZombieKind.MAGMA_BLOB), "R66 wave 4 magma blob = 5");
        eq(91, map.round(76).orElseThrow().totalZombies(), "R76 total 91");
        eq(27, map.round(76).orElseThrow().waves().get(4).atSeconds(), "R76 wave 5 at 27s (mod ticks 540)");
        eq(32, map.round(76).orElseThrow().lastWaveSeconds(), "R76 last wave at 32s (mod ticks 640)");
        eq(51, map.round(76).orElseThrow().zombies().get(ZombieKind.CHARGED_CREEPER), "R76 charged creeper = 51");
        eq(27, map.round(96).orElseThrow().zombies().get(ZombieKind.DA_BOMB), "R96 da bomb = 27");

        // X7 (R67-97): magma_blob 35 + fire_lord/molten split + one o1 at 30s only.
        eq(35, map.round(67).orElseThrow().zombies().get(ZombieKind.MAGMA_BLOB), "R67 magma blob = 35");
        eq(33, map.round(67).orElseThrow().zombies().get(ZombieKind.FIRE_LORD), "R67 fire lord = 33");
        eq(17, map.round(67).orElseThrow().zombies().get(ZombieKind.MOLTEN_ZOMBIE), "R67 molten zombie = 17");
        eq(1, map.round(67).orElseThrow().zombies().get(ZombieKind.THE_OLD_ONE), "R67 o1 = 1");
        eq(0, at(map, 67, 4, ZombieKind.THE_OLD_ONE), "R67 no o1 at 26s");
        eq(1, at(map, 67, 5, ZombieKind.THE_OLD_ONE), "R67 o1 at 30s");
        eq(10, at(map, 67, 0, ZombieKind.MAGMA_BLOB), "R67 wave 1 is 10 magma blobs only");
        eq(94, map.round(87).orElseThrow().totalZombies(), "R87 total 94 (mod; archive says 92)");
        eq(39, map.round(87).orElseThrow().zombies().get(ZombieKind.FIRE_LORD), "R87 fire lord = 39");
        eq(19, map.round(87).orElseThrow().zombies().get(ZombieKind.MOLTEN_ZOMBIE), "R87 molten zombie = 19");

        // X8 (R68-98): worm/da_bomb split, golem 25, two o1 at 26/30s.
        eq(40, map.round(68).orElseThrow().zombies().get(ZombieKind.WORM_ZOMBIE), "R68 worm zombie = 40");
        eq(25, map.round(68).orElseThrow().zombies().get(ZombieKind.IRON_GOLEM), "R68 iron golem = 25");
        eq(20, map.round(68).orElseThrow().zombies().get(ZombieKind.DA_BOMB), "R68 da bomb = 20");
        eq(2, map.round(68).orElseThrow().zombies().get(ZombieKind.THE_OLD_ONE), "R68 o1 = 2");
        eq(1, at(map, 68, 4, ZombieKind.THE_OLD_ONE), "R68 o1 at 26s");
        eq(1, at(map, 68, 5, ZombieKind.THE_OLD_ONE), "R68 o1 at 30s");
        eq(23, map.round(98).orElseThrow().zombies().get(ZombieKind.DA_BOMB), "R98 da bomb = 23");
        eq(45, map.round(98).orElseThrow().zombies().get(ZombieKind.WORM_ZOMBIE), "R98 worm zombie = 45");

        // X9a (R69/79) and X9b (R89/99): three-species WINDOW split + two o1.
        eq(43, map.round(69).orElseThrow().zombies().get(ZombieKind.EYE_HUNTER), "R69 eye hunter = 43");
        eq(28, map.round(69).orElseThrow().zombies().get(ZombieKind.CLOWN), "R69 clown = 28");
        eq(14, map.round(69).orElseThrow().zombies().get(ZombieKind.MINI_SPACE_BLASTER), "R69 mini space blaster = 14");
        eq(2, map.round(69).orElseThrow().zombies().get(ZombieKind.THE_OLD_ONE), "R69 o1 = 2");
        eq(92, map.round(89).orElseThrow().totalZombies(), "R89 total 92");
        eq(45, map.round(89).orElseThrow().zombies().get(ZombieKind.CLOWN), "R89 clown = 45");
        eq(30, map.round(89).orElseThrow().zombies().get(ZombieKind.MINI_SPACE_BLASTER), "R89 mini space blaster = 30");
        eq(15, map.round(89).orElseThrow().zombies().get(ZombieKind.GUARDIAN_ZOMBIE), "R89 guardian zombie = 15");
        check(!map.round(89).orElseThrow().zombies().containsKey(ZombieKind.EYE_HUNTER),
                "R89 has no eye hunter (replaced by guardian zombie)");
        eq(3, at(map, 89, 5, ZombieKind.GUARDIAN_ZOMBIE), "R89 guardian zombie at 30s = 3");
        eq(1, at(map, 89, 4, ZombieKind.THE_OLD_ONE), "R89 o1 at 26s");
        eq(1, at(map, 89, 5, ZombieKind.THE_OLD_ONE), "R89 o1 at 30s");
        eq(95, map.round(99).orElseThrow().totalZombies(), "R99 total 95 (mod; archive says 94)");
        eq(47, map.round(99).orElseThrow().zombies().get(ZombieKind.CLOWN), "R99 clown = 47");
        eq(31, map.round(99).orElseThrow().zombies().get(ZombieKind.MINI_SPACE_BLASTER), "R99 mini space blaster = 31");
        eq(15, map.round(99).orElseThrow().zombies().get(ZombieKind.GUARDIAN_ZOMBIE), "R99 guardian zombie = 15");

        // X0 (R70/80/90/100): clown + golem 25 + 6 rainbow giants + 8/10 o1, 6 waves incl 10s opener.
        for (final int r : new int[] {70, 80, 90, 100}) {
            eq(6, map.round(r).orElseThrow().waveCount(), "R" + r + " X0 has 6 waves (mod; archive says 5)");
            eq(25, map.round(r).orElseThrow().zombies().get(ZombieKind.IRON_GOLEM), "R" + r + " iron golem = 25");
            eq(6, map.round(r).orElseThrow().zombies().get(ZombieKind.RAINBOW_GIANT), "R" + r + " rainbow giant = 6");
            eq(2, at(map, r, 3, ZombieKind.RAINBOW_GIANT), "R" + r + " 2 rainbow giants at 22s");
            eq(2, at(map, r, 4, ZombieKind.RAINBOW_GIANT), "R" + r + " 2 rainbow giants at 26s");
            eq(2, at(map, r, 5, ZombieKind.RAINBOW_GIANT), "R" + r + " 2 rainbow giants at 30s");
            eq(at(map, r, 0, ZombieKind.CLOWN), map.round(r).orElseThrow().waves().get(0).totalZombies(),
                    "R" + r + " wave 1 @10s is clown-only");
            eq(2, at(map, r, 3, ZombieKind.THE_OLD_ONE), "R" + r + " 2 o1 at 22s");
            eq(2, at(map, r, 5, ZombieKind.THE_OLD_ONE), "R" + r + " 2 o1 at 30s");
        }
        eq(45, map.round(70).orElseThrow().zombies().get(ZombieKind.CLOWN), "R70 clown = 45");
        eq(8, map.round(70).orElseThrow().zombies().get(ZombieKind.THE_OLD_ONE), "R70 o1 = 8 (mod; archive 8 or 10)");
        eq(48, map.round(80).orElseThrow().zombies().get(ZombieKind.CLOWN), "R80 clown = 48");
        eq(10, map.round(80).orElseThrow().zombies().get(ZombieKind.THE_OLD_ONE), "R80 o1 = 10");
        eq(50, map.round(90).orElseThrow().zombies().get(ZombieKind.CLOWN), "R90 clown = 50");
        eq(56, map.round(100).orElseThrow().zombies().get(ZombieKind.CLOWN), "R100 clown = 56");
        eq(97, map.round(100).orElseThrow().totalZombies(), "R100 total 97");

        // R101 World Ender (BOSS) + R102-R105 paper o1 welfare/final rounds.
        final RoundDefinition r101 = map.round(101).orElseThrow();
        eq(1, r101.totalZombies(), "R101 total 1");
        eq(1, r101.waveCount(), "R101 one wave");
        eq(5, r101.waves().get(0).atSeconds(), "R101 boss at 5s");
        eq(1, r101.zombies().size(), "R101 exactly one kind");
        eq(1, r101.zombies().get(ZombieKind.WORLD_ENDER), "R101 world_ender = 1");
        check(!r101.zombies().containsKey(ZombieKind.THE_OLD_ONE), "R101 has no the_old_one");
        check(r101.note().contains("World Ender") && r101.note().contains("5 秒"),
                "R101 note names World Ender and the 5 s wipe");
        for (int r = 102; r <= 105; r++) {
            final RoundDefinition rd = map.round(r).orElseThrow();
            eq(1, rd.totalZombies(), "R" + r + " total 1");
            eq(1, rd.waveCount(), "R" + r + " one wave");
            eq(5, rd.waves().get(0).atSeconds(), "R" + r + " wave at 5s");
            eq(1, rd.zombies().size(), "R" + r + " exactly one kind");
            eq(1, rd.zombies().get(ZombieKind.THE_OLD_ONE), "R" + r + " the_old_one = 1");
            check(!rd.zombies().containsKey(ZombieKind.WORLD_ENDER), "R" + r + " has no world_ender");
        }
        check(map.round(105).orElseThrow().note().contains("You Win")
                && map.round(105).orElseThrow().note().contains("通关"),
                "R105 note records the You Win! / clear condition");

        // Source notes name the cycle / mod ticks (spot checks; R75 uses the
        // corrected 22/26/30s from the 2026-12-20 Giant spec, R76 keeps 27/32s).
        check(map.round(61).orElseThrow().note().contains("循环模板 X1"), "R61 note names template X1");
        check(map.round(70).orElseThrow().note().contains("X0")
                && map.round(70).orElseThrow().note().contains("10s 首波"), "R70 note explains the 6th (10s) wave");
        check(map.round(75).orElseThrow().note().contains("22/26/30s"),
                "R75 note uses the corrected giant times 22/26/30s");
        check(map.round(89).orElseThrow().note().contains("守卫者僵尸替换眼球猎手"), "R89 note names the X9b guardian swap");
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
        // 2026-12-21 21:5x server-safety cap: the raw 2-4 tree is 1093 cubes on
        // average (worst case 5461) from one king; the cap keeps a single boss
        // fight bounded so it can never look like an endless multiplication.
        check(CubeSplitRules.MAX_LIVE_CHAIN_CUBES > 0,
                "chain live cap is positive");
        check(CubeSplitRules.MAX_LIVE_CHAIN_CUBES <= 200,
                "chain live cap bounds one boss fight (<= 200 cubes)");
        check(CubeSplitRules.MAX_LIVE_CHAIN_CUBES < 1093,
                "chain live cap is below the average full 2-4 tree (1093)");
        // 2026-12-21 22:2x user: "岩浆怪 史莱姆分裂仍未修复 ... 还在有丝分裂": the
        // vanilla 2-4 roll made one R35 king produce 7125 tracked deaths (log
        // 22:20:42-22:34:58). The runtime now spawns a fixed 2 children per
        // death (remake tuning) and each king has a hard lineage budget equal
        // to the complete binary 7-stage chain's descendants (2+4+8+16+32+64).
        eq(2, CubeSplitRules.CHILDREN_PER_SPLIT,
                "chain spawns exactly 2 children per death (remake tuning)");
        int fullBinaryDescendants = 0;
        for (int stage = 1; stage < CubeSplitRules.SPLIT_CHAIN_SIZES.length; stage++) {
            fullBinaryDescendants += (1 << stage); // 2, 4, 8, 16, 32, 64
        }
        eq(126, fullBinaryDescendants, "binary 7-stage chain descendants = 2+4+8+16+32+64");
        eq(fullBinaryDescendants, CubeSplitRules.MAX_CHAIN_DESCENDANTS,
                "lineage budget equals the full binary chain so a king can finish at Size 0");
        check(1 + CubeSplitRules.MAX_CHAIN_DESCENDANTS <= 200,
                "one king's whole lineage stays bounded (king + <=126 descendants)");
        check(CubeSplitRules.MAX_LIVE_CHAIN_CUBES <= 24,
                "live chain population is kept small enough to move smoothly");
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
        // ---- task-40 authority: the complete 7-stage tables (size / HP / armor).
        // Armor 90 / 48 / 36 / 24 / 12 / 6 / 3: stage 1 is the extra 90; every
        // smaller stage is (Size+1)*3 (old 54 retired). GameManager.
        // applySessionArmorRules feeds megaMagmaArmor(size) into the flat 1.8
        // layer, so assert the resulting 6-damage numbers for every stage too.
        final double[] stageArmor = {90.0, 48.0, 36.0, 24.0, 12.0, 6.0, 3.0};
        final double[] stageSixDamage = {1.2, 1.2, 1.2, 1.2, 3.12, 4.56, 5.28};
        eq(7L, (long) CubeSplitRules.SPLIT_CHAIN_MEGA_MAGMA_ARMOR.length,
                "Mega Magma armor table has one row per stage");
        for (int stage = 0; stage < CubeSplitRules.SPLIT_CHAIN_SIZES.length; stage++) {
            final int size = CubeSplitRules.SPLIT_CHAIN_SIZES[stage];
            eq(stage, CubeSplitRules.chainStageIndex(size), "chainStageIndex(" + size + ") = stage " + (stage + 1));
            eq(stageArmor[stage], CubeSplitRules.SPLIT_CHAIN_MEGA_MAGMA_ARMOR[stage],
                    "Mega Magma armor table row " + (stage + 1));
            eq(stageArmor[stage], CubeSplitRules.megaMagmaArmor(size),
                    "Mega Magma stage " + (stage + 1) + " (size " + size + ") armor " + stageArmor[stage]);
            if (stage > 0) {
                eq((size + 1) * 3.0, CubeSplitRules.megaMagmaArmor(size),
                        "non-king stage " + (stage + 1) + " armor is (size+1)*3");
            }
            eq(stageArmor[stage], DamageReductionRules.megaMagmaArmor(size),
                    "DamageReductionRules delegates stage " + (stage + 1) + " armor");
            final double factor = Math.min(20.0, stageArmor[stage]) / 25.0;
            check(Math.abs(factor - DamageReductionRules.armorReductionFactor(stageArmor[stage], 6.0, 0.0)) < 1e-9,
                    "stage " + (stage + 1) + " flat 1.8 armor factor");
            check(Math.abs(stageSixDamage[stage] - DamageReductionRules.applyArmor(stageArmor[stage], 6.0, 0.0)) < 1e-9,
                    "stage " + (stage + 1) + " 6 damage after armor");
            check(Math.abs(DamageReductionRules.applyArmorWithBypass(stageArmor[stage], 9.0, 0.0, 9.0) - 9.0) < 1e-9,
                    "stage " + (stage + 1) + " critical 9 ignores the Mega Magma layer");
        }
        eq(-1, CubeSplitRules.chainStageIndex(24), "size 24 is not a chain stage");
        eq(-1, CubeSplitRules.chainStageIndex(4), "size 4 is not a chain stage");
        eq(-1, CubeSplitRules.chainStageIndex(-1), "negative size is not a chain stage");
        eq(90.0, CubeSplitRules.megaMagmaArmor(30), "any size >= 23 keeps the king's 90 armor");
        eq(57.0, CubeSplitRules.megaMagmaArmor(18), "non-chain size 18 keeps the (18+1)*3 = 57 formula");
        eq(3.0, CubeSplitRules.megaMagmaArmor(-5), "negative size clamps to 3 armor");
        // Walk every adjacent pair of the chain exactly once (stage 1..6 -> next),
        // and confirm the next stage's HP row is what a child gets. Non-chain
        // ("越过一级/跳级") sizes and terminal Size 0 never split.
        for (int stage = 0; stage < CubeSplitRules.SPLIT_CHAIN_SIZES.length - 1; stage++) {
            final int size = CubeSplitRules.SPLIT_CHAIN_SIZES[stage];
            final int next = CubeSplitRules.SPLIT_CHAIN_SIZES[stage + 1];
            eq(next, CubeSplitRules.nextSplitSize(size), "chain walk " + size + " -> " + next);
            check(CubeSplitRules.splits(size) && CubeSplitRules.isChainSize(size),
                    "chain stage " + size + " splits");
            eq(CubeSplitRules.SPLIT_CHAIN_HEALTH[stage + 1], CubeSplitRules.splitHealth(next),
                    "child HP after size " + size + " is the next stage row");
        }
        final int[] offChainSizes = {24, 22, 16, 14, 12, 10, 8, 6, 4, 2, -1};
        for (final int off : offChainSizes) {
            eq(-1, CubeSplitRules.nextSplitSize(off), "off-chain size " + off + " has no next stage");
            check(!CubeSplitRules.splits(off), "off-chain size " + off + " never splits");
            check(!CubeSplitRules.isChainSize(off), "off-chain size " + off + " is not a chain stage");
        }
        eq(-1, CubeSplitRules.nextSplitSize(CubeSplitRules.TERMINAL_SIZE),
                "size 0 -> no next stage (final kill spawns nothing)");
        check(!CubeSplitRules.splits(CubeSplitRules.TERMINAL_SIZE),
                "terminal Size 0 is never split again");
        eq(1.0, CubeSplitRules.splitHealth(CubeSplitRules.TERMINAL_SIZE), "terminal Size 0 HP is 1");
        eq(25.0, CubeSplitRules.splitHealth(4), "off-chain splitHealth fallback (4+1)^2 = 25");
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
        // Task-37 growth authority: blob + magma_blob spawn at NBT Size 0 and
        // climb one size per stage in ~25 s; Slime caps at Size 8, Magma at 9.
        check(CubeSplitRules.grows(ZombieKind.BLOB), "blob grows");
        check(CubeSplitRules.grows(ZombieKind.MAGMA_BLOB), "magma_blob grows");
        check(!CubeSplitRules.grows(ZombieKind.MEGA_BLOB), "Mega Blob king does not grow");
        check(!CubeSplitRules.grows(ZombieKind.MEGA_MAGMA), "Mega Magma king does not grow");
        check(!CubeSplitRules.grows(ZombieKind.ALIEN), "Alien does not grow");
        eq(0, CubeSplitRules.INITIAL_GROWTH_SIZE, "growing blobs spawn at NBT Size 0 (task-37)");
        eq(8, CubeSplitRules.BLOB_FULL_SIZE, "Slime Blob cap Size 8");
        eq(9, CubeSplitRules.MAGMA_BLOB_FULL_SIZE, "Magma Blob cap Size 9 (distinct from Slime 8)");
        eq(8, CubeSplitRules.maxGrowthSize(ZombieKind.BLOB), "maxGrowthSize(blob) = 8");
        eq(9, CubeSplitRules.maxGrowthSize(ZombieKind.MAGMA_BLOB), "maxGrowthSize(magma_blob) = 9");
        eq(9, CubeSplitRules.FULL_SIZE, "legacy FULL_SIZE remains the larger Magma cap 9");
        eq(9, CubeSplitRules.BLOB_GROWTH_SIZES.length, "Slime stages Size 0..8 = 9 stages");
        eq(10, CubeSplitRules.MAGMA_BLOB_GROWTH_SIZES.length, "Magma stages Size 0..9 = 10 stages");
        check(CubeSplitRules.isGrowthSize(ZombieKind.BLOB, 0)
                        && CubeSplitRules.isGrowthSize(ZombieKind.BLOB, 8),
                "Slime stages include Size 0 and Size 8");
        check(!CubeSplitRules.isGrowthSize(ZombieKind.BLOB, 9), "Size 9 is outside Slime cap 8");
        check(CubeSplitRules.isGrowthSize(ZombieKind.MAGMA_BLOB, 9), "Magma stages include Size 9");
        check(!CubeSplitRules.isGrowthSize(ZombieKind.MAGMA_BLOB, 10), "Size 10 is outside Magma cap 9");
        for (int s = 0; s < CubeSplitRules.BLOB_FULL_SIZE; s++) {
            eq(s + 1, CubeSplitRules.nextGrowthSize(ZombieKind.BLOB, s), "Slime stage " + s + " -> " + (s + 1));
        }
        eq(-1, CubeSplitRules.nextGrowthSize(ZombieKind.BLOB, CubeSplitRules.BLOB_FULL_SIZE),
                "Slime stops growing at Size 8");
        for (int s = 0; s < CubeSplitRules.MAGMA_BLOB_FULL_SIZE; s++) {
            eq(s + 1, CubeSplitRules.nextGrowthSize(ZombieKind.MAGMA_BLOB, s),
                    "Magma stage " + s + " -> " + (s + 1));
        }
        eq(-1, CubeSplitRules.nextGrowthSize(ZombieKind.MAGMA_BLOB, CubeSplitRules.MAGMA_BLOB_FULL_SIZE),
                "Magma stops growing at Size 9");
        eq(25_000L, CubeSplitRules.GROW_TOTAL_MILLIS, "growth window ~25 s = 25,000 ms");
        long slimeGrowthTotal = 0L;
        for (int s = 0; s < CubeSplitRules.BLOB_FULL_SIZE; s++) {
            final long delay = CubeSplitRules.growthDelayMillis(ZombieKind.BLOB, s);
            check(delay > 0L, "Slime step " + s + " growth delay positive");
            slimeGrowthTotal += delay;
        }
        eq(25_000L, slimeGrowthTotal, "Slime growth delays sum to 25 s");
        long magmaGrowthTotal = 0L;
        for (int s = 0; s < CubeSplitRules.MAGMA_BLOB_FULL_SIZE; s++) {
            final long delay = CubeSplitRules.growthDelayMillis(ZombieKind.MAGMA_BLOB, s);
            check(delay > 0L, "Magma step " + s + " growth delay positive");
            magmaGrowthTotal += delay;
        }
        eq(25_000L, magmaGrowthTotal, "Magma growth delays sum to 25 s");
        eq(0L, CubeSplitRules.growthDelayMillis(ZombieKind.BLOB, CubeSplitRules.BLOB_FULL_SIZE),
                "no growth delay after Slime cap 8");
        eq(0L, CubeSplitRules.growthDelayMillis(ZombieKind.MAGMA_BLOB, CubeSplitRules.MAGMA_BLOB_FULL_SIZE),
                "no growth delay after Magma cap 9");
        eq(150.0, ZombieKind.BLOB.maxHealth(), "Slime Blob full HP default 150 (xAlign R47; task-37)");
        eq(250.0, ZombieKind.MAGMA_BLOB.maxHealth(), "Magma Blob full HP default 250 (xAlign R47; task-37)");
        eq(0.30, ZombieKind.BLOB.movementSpeed(), "Slime Blob default speed 0.30 (full stage)");
        eq(0.30, ZombieKind.MAGMA_BLOB.movementSpeed(), "Magma Blob default speed 0.30 (full stage)");
        eq(0.0, ZombieKind.BLOB.attackDamage(), "Slime Blob Attack Power 0.0 (xAlign; manual melee keeps 2.0)");
        eq(0.0, ZombieKind.MAGMA_BLOB.attackDamage(), "Magma Blob Attack Power 0.0 (xAlign; manual melee keeps 3.0)");
        eq(2.0, CubeSplitRules.meleeAttackDamage(ZombieKind.BLOB), "Slime Blob manual melee 2.0 [remake]");
        eq(3.0, CubeSplitRules.meleeAttackDamage(ZombieKind.MAGMA_BLOB), "Magma Blob manual melee 3.0 [remake]");
        eq(0.0, CubeSplitRules.meleeAttackDamage(ZombieKind.MEGA_BLOB), "Mega Blob manual melee 0.0 (xAlign attack 0)");
        eq(0.0, CubeSplitRules.meleeAttackDamage(ZombieKind.MEGA_MAGMA), "Mega Magma manual melee 0.0 (xAlign attack 0)");
        // Task-37 stage stats: HP/base anchors, defense, and strictly rising
        // HP / hitbox / speed / melee / knockback at every stage.
        eq(25.0, CubeSplitRules.BLOB_BASE_HEALTH, "Slime Blob base HP 25 at Size 0 [remake]");
        eq(150.0, CubeSplitRules.BLOB_FULL_HEALTH, "Slime Blob full HP 150 at Size 8 (xAlign R47)");
        eq(50.0, CubeSplitRules.MAGMA_BLOB_BASE_HEALTH, "Magma Blob base HP 50 at Size 0 (R26+ authority)");
        eq(250.0, CubeSplitRules.MAGMA_BLOB_FULL_HEALTH, "Magma Blob full HP 250 at Size 9 (xAlign R47)");
        eq(25.0, CubeSplitRules.growthHealth(ZombieKind.BLOB, 0), "Slime Size 0 HP 25");
        eq(150.0, CubeSplitRules.growthHealth(ZombieKind.BLOB, 8), "Slime Size 8 HP 150");
        eq(50.0, CubeSplitRules.growthHealth(ZombieKind.MAGMA_BLOB, 0), "Magma Size 0 HP 50");
        eq(250.0, CubeSplitRules.growthHealth(ZombieKind.MAGMA_BLOB, 9), "Magma Size 9 HP 250");
        eq(150.0, CubeSplitRules.growthHealth(ZombieKind.BLOB, 99), "Slime oversize HP clamps to 150");
        eq(250.0, CubeSplitRules.growthHealth(ZombieKind.MAGMA_BLOB, 99), "Magma oversize HP clamps to 250");
        eq(0.0, CubeSplitRules.growthDefensePoints(ZombieKind.BLOB, 0), "Slime Size 0 defense 0");
        eq(0.0, CubeSplitRules.growthDefensePoints(ZombieKind.BLOB, 8), "Slime Size 8 defense 0");
        eq(3.0, CubeSplitRules.growthDefensePoints(ZombieKind.MAGMA_BLOB, 0), "Magma Size 0 defense 3");
        eq(30.0, CubeSplitRules.growthDefensePoints(ZombieKind.MAGMA_BLOB, 9), "Magma Size 9 defense 30");
        eq(15.0, CubeSplitRules.growthDefensePoints(ZombieKind.MAGMA_BLOB, 4), "Magma Size 4 defense 3+3*4=15");
        eq(0.5, CubeSplitRules.growthAttackDamage(ZombieKind.BLOB, 0), "Slime Size 0 melee 0.5 [remake]");
        eq(2.0, CubeSplitRules.growthAttackDamage(ZombieKind.BLOB, 8), "Slime Size 8 melee 2.0");
        eq(0.75, CubeSplitRules.growthAttackDamage(ZombieKind.MAGMA_BLOB, 0), "Magma Size 0 melee 0.75 [remake]");
        eq(3.0, CubeSplitRules.growthAttackDamage(ZombieKind.MAGMA_BLOB, 9), "Magma Size 9 melee 3.0");
        eq(0.15, CubeSplitRules.growthSpeed(ZombieKind.BLOB, 0), "Slime Size 0 speed 0.15 [remake]");
        eq(0.30, CubeSplitRules.growthSpeed(ZombieKind.BLOB, 8), "Slime Size 8 speed 0.30");
        eq(0.15, CubeSplitRules.growthSpeed(ZombieKind.MAGMA_BLOB, 0), "Magma Size 0 speed 0.15 [remake]");
        eq(0.30, CubeSplitRules.growthSpeed(ZombieKind.MAGMA_BLOB, 9), "Magma Size 9 speed 0.30");
        eq(0.10, CubeSplitRules.growthKnockback(ZombieKind.BLOB, 0), "Slime Size 0 knockback 0.10 [remake]");
        eq(0.55, CubeSplitRules.growthKnockback(ZombieKind.BLOB, 8), "Slime Size 8 knockback 0.55");
        eq(0.15, CubeSplitRules.growthKnockback(ZombieKind.MAGMA_BLOB, 0), "Magma Size 0 knockback 0.15 [remake]");
        eq(0.70, CubeSplitRules.growthKnockback(ZombieKind.MAGMA_BLOB, 9), "Magma Size 9 knockback 0.70");
        eq(5, CubeSpawnSafety.edgeBlocks(CubeSplitRules.BLOB_FULL_SIZE), "Slime cap Size 8 hitbox = 5 blocks");
        eq(6, CubeSpawnSafety.edgeBlocks(CubeSplitRules.MAGMA_BLOB_FULL_SIZE), "Magma cap Size 9 hitbox = 6 blocks");
        eq(1, CubeSpawnSafety.edgeBlocks(CubeSplitRules.INITIAL_GROWTH_SIZE), "spawn Size 0 hitbox = 1 block");
        for (final ZombieKind growing : new ZombieKind[] {ZombieKind.BLOB, ZombieKind.MAGMA_BLOB}) {
            final int cap = CubeSplitRules.maxGrowthSize(growing);
            double prevHp = -1.0;
            double prevHitbox = -1.0;
            double prevSpeed = -1.0;
            double prevAttack = -1.0;
            double prevKnockback = -1.0;
            double prevDefense = -1.0;
            for (int s = 0; s <= cap; s++) {
                final double hp = CubeSplitRules.growthHealth(growing, s);
                final double hitbox = CubeSpawnSafety.HITBOX_PER_SIZE * (s + 1);
                final double speed = CubeSplitRules.growthSpeed(growing, s);
                final double attack = CubeSplitRules.growthAttackDamage(growing, s);
                final double knockback = CubeSplitRules.growthKnockback(growing, s);
                final double defense = CubeSplitRules.growthDefensePoints(growing, s);
                check(hp > prevHp, growing.id() + " stage " + s + " HP rises");
                check(hitbox > prevHitbox, growing.id() + " stage " + s + " hitbox rises");
                check(speed > prevSpeed, growing.id() + " stage " + s + " speed rises");
                check(attack > prevAttack, growing.id() + " stage " + s + " melee rises");
                check(knockback > prevKnockback, growing.id() + " stage " + s + " knockback rises");
                if (growing == ZombieKind.BLOB) {
                    eq(0.0, defense, "Slime stage " + s + " defense stays 0");
                } else {
                    check(defense > prevDefense, "Magma stage " + s + " defense rises");
                    eq(3.0 + 3.0 * s, defense, "Magma stage " + s + " defense = 3+3*size");
                }
                prevHp = hp;
                prevHitbox = hitbox;
                prevSpeed = speed;
                prevAttack = attack;
                prevKnockback = knockback;
                prevDefense = defense;
            }
        }
        // Fixed small Magma Cube (Molten summon): 60 HP / defense 6 / fast.
        eq(60.0, CubeSplitRules.MAGMA_CUBE_HEALTH, "fixed Magma Cube HP 60");
        eq(6.0, CubeSplitRules.MAGMA_CUBE_DEFENSE, "fixed Magma Cube defense 6");
        check(CubeSplitRules.MAGMA_CUBE_SPEED > CubeSplitRules.MAGMA_BLOB_FULL_SPEED,
                "fixed Magma Cube is fast (0.42 > full Magma 0.30) [remake]");
        eq(2.0 / 3.0, CubeSplitRules.MAGMA_CUBE_MELEE_DAMAGE, "fixed Magma Cube melee 2/3 [remake]");
        eq(0.45, CubeSplitRules.MAGMA_CUBE_KNOCKBACK, "fixed Magma Cube knockback 0.45 [remake]");
        check(!CubeSplitRules.grows(ZombieKind.MEGA_BLOB) && !CubeSplitRules.grows(ZombieKind.MEGA_MAGMA),
                "Mega kings stay outside the ordinary growth curves");
        // Earthworm: the Worm Zombie death summon kind exists and is not a round kind.
        eq(ZombieKind.EARTHWORM, ZombieKind.byId("earthworm"), "earthworm kind exists");
        check(!CubeSplitRules.grows(ZombieKind.EARTHWORM), "earthworm is not a growing cube");
        // task-39 / lead-confirmed route: R10+ central UFO; wave0 of every
        // R10+ round is a whole-wave ordinary airdrop with the existing wave
        // kinds/counts unchanged; other waves are normal; Sentinel is always
        // UFO-only and never window-spawned.
        eq(10, UfoDropRules.FROM_ROUND, "UFO airdrop starts at R10 (task-39)");
        check(!UfoDropRules.isDropRound(9), "round 9 has no UFO airdrop");
        check(UfoDropRules.isDropRound(10), "round 10 has a UFO airdrop");
        check(UfoDropRules.isDropRound(30), "round 30 has a UFO airdrop");
        check(!UfoDropRules.isDropWave(9, 0), "R9 wave0 is not a UFO drop wave");
        check(UfoDropRules.isDropWave(10, 0), "R10 wave0 is the whole-wave UFO drop");
        check(!UfoDropRules.isDropWave(10, 1), "R10 wave1 is normal");
        check(!UfoDropRules.isDropWave(30, 1), "R30 wave1 is normal");
        check(UfoDropRules.isAirdropKind(ZombieKind.SENTINEL),
                "Sentinel is the always-UFO kind (tofix3: never window-spawned)");
        check(!UfoDropRules.isAirdropKind(ZombieKind.ALIEN), "Alien is not itself an always-airdrop kind");
        check(UfoDropRules.shouldAirdrop(10, 0, ZombieKind.ALIEN),
                "R10 wave0 ordinary Alien is dropped from the UFO");
        check(UfoDropRules.shouldAirdrop(10, 0, ZombieKind.GIANT_DIAMOND)
                        && UfoDropRules.shouldAirdrop(10, 0, ZombieKind.WORM_ZOMBIE)
                        && UfoDropRules.shouldAirdrop(10, 0, ZombieKind.BLOB),
                "whole R10+ wave0 composition is airdropped using existing wave counts");
        check(!UfoDropRules.shouldAirdrop(10, 1, ZombieKind.ALIEN)
                        && !UfoDropRules.shouldAirdrop(9, 0, ZombieKind.ALIEN),
                "later waves and R<10 ordinary kinds spawn normally");
        check(!UfoDropRules.shouldAirdrop(18, 0, ZombieKind.GHAST)
                        && !UfoDropRules.shouldAirdrop(25, 0, ZombieKind.MEGA_BLOB)
                        && !UfoDropRules.shouldAirdrop(35, 0, ZombieKind.MEGA_MAGMA)
                        && !UfoDropRules.shouldAirdrop(101, 0, ZombieKind.WORLD_ENDER),
                "stationary/fixed-spawn kinds keep existing paths (Ghast / Mega kings / R101 World Ender)");
        check(UfoDropRules.shouldAirdrop(10, 0, ZombieKind.SENTINEL)
                        && UfoDropRules.shouldAirdrop(10, 3, ZombieKind.SENTINEL)
                        && UfoDropRules.shouldAirdrop(30, 2, ZombieKind.SENTINEL),
                "Sentinel is airdropped in any wave/round and never window-spawned");
        // Vanilla 2 + rand(3) children: roll 0/1/2 -> 2/3/4.
        eq(2, CubeSplitRules.childCount(0), "roll 0 -> 2 children");
        eq(3, CubeSplitRules.childCount(1), "roll 1 -> 3 children");
        eq(4, CubeSplitRules.childCount(2), "roll 2 -> 4 children");
        expectThrows(IllegalArgumentException.class, () -> CubeSplitRules.childCount(3),
                "roll 3 is out of range");
        expectThrows(IllegalArgumentException.class, () -> CubeSplitRules.childCount(-1),
                "negative roll is out of range");
        // Split-chain health remains separate (splitHealth, unchanged); the
        // legacy scaledAttackDamage helper still serves Mega split children.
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
        eq(6, CubeSpawnSafety.edgeBlocks(9), "captured size 9 needs a 6-block edge");
        eq(13, CubeSpawnSafety.edgeBlocks(23), "size 23 needs a 13-block edge");
        eq(1, CubeSpawnSafety.halfWidthBlocks(1), "size 1 half width 1");
        eq(1, CubeSpawnSafety.halfWidthBlocks(4), "size 4 half width 1");
        eq(3, CubeSpawnSafety.halfWidthBlocks(9), "size 9 half width 3");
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
        // 2026-12-20 11:0x roof-spawn fix: interior spawns may only move a
        // little vertically and must be under a ceiling, so a blocked window
        // column can no longer climb onto the Park Entrance roof.
        eq(2, CubeSpawnSafety.MAX_RELOCATE_UP_BLOCKS_INTERIOR, "interior spawn lifts at most 2 blocks");
        check(CubeSpawnSafety.CEILING_SCAN_BLOCKS >= 4, "ceiling is scanned over several blocks");
        check(CubeSpawnSafety.withinInteriorBand(71, 71), "same floor is inside the band");
        check(CubeSpawnSafety.withinInteriorBand(71, 72), "one block up is inside the band");
        check(CubeSpawnSafety.withinInteriorBand(71, 73), "two blocks up is inside the band");
        check(!CubeSpawnSafety.withinInteriorBand(71, 74), "three blocks up leaves the interior band (roof)");
        check(CubeSpawnSafety.withinInteriorBand(71, 70), "one block down is allowed");
        check(!CubeSpawnSafety.withinInteriorBand(71, 69), "two blocks down is rejected");
        check(CubeSpawnSafety.hasCeiling(new boolean[] {false, false, true}), "a solid layer above is a ceiling");
        check(!CubeSpawnSafety.hasCeiling(new boolean[] {false, false, false}), "open sky is not a ceiling");
        check(!CubeSpawnSafety.hasCeiling(null), "null ceiling scan is rejected");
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

    // ------------- task-39 / task-28: UFO and Giant are DIFFERENT sound sets

    private static void testGiantWarningSequence() {
        // Exact values from verify/2026-12-20_ufo_giant_warning_audio_analysis.md.
        eq("minecraft:entity.elder_guardian.curse", ElderGuardianWarningSequence.SOUND_ID,
                "shared warning sound id entity.elder_guardian.curse");
        eq(1.4f, ElderGuardianWarningSequence.PITCH, "warning pitch 1.4");
        eq(1.0f, ElderGuardianWarningSequence.VOLUME, "warning volume 1.0");
        eq(170, ElderGuardianWarningSequence.LEAD_TICKS, "15-sound sequence lead = 170 ticks (8.5 s)");
        eq(15, ElderGuardianWarningSequence.TOTAL_SOUNDS, "5 groups × 3 sounds = 15 sounds");
        eq(15, ElderGuardianWarningSequence.soundCount(), "soundCount = 15");
        eq(List.of(0, 5, 10, 40, 45, 50, 80, 85, 90, 120, 125, 130, 160, 165, 170),
                java.util.Arrays.stream(ElderGuardianWarningSequence.offsets()).boxed().toList(),
                "exact 15 tick list 0,5,10,40,45,50,80,85,90,120,125,130,160,165,170");
        eq(List.of(0, 40, 80, 120, 160),
                java.util.Arrays.stream(ElderGuardianWarningSequence.groupStartTicks()).boxed().toList(),
                "five group starts 0/40/80/120/160");
        eq(List.of(0, 5, 10),
                java.util.Arrays.stream(ElderGuardianWarningSequence.subOffsets()).boxed().toList(),
                "three sub-offsets 0/5/10 inside each group");
        eq(30, ElderGuardianWarningSequence.UFO_SILENCE_BEFORE_WAVE_TICKS,
                "R10 wave0 at 200 ticks leaves 30 ticks of silence after tick 170");
        final int[] offsets = ElderGuardianWarningSequence.offsets();
        eq(ElderGuardianWarningSequence.LEAD_TICKS, offsets[offsets.length - 1],
                "last sound tick equals lead 170");
        for (int i = 1; i < offsets.length; i++) {
            check(offsets[i] > offsets[i - 1], "sound offsets are strictly ascending");
            final int delta = offsets[i] - offsets[i - 1];
            if (i % 3 != 0) {
                eq(5, delta, "within-group spacing is 5 ticks");
            }
        }
        eq(30, offsets[3] - offsets[2], "gap between group 1 last (10) and group 2 first (40) = 30 ticks");
        eq(30, offsets[12] - offsets[11],
                "gap between last sound of group 4 (130) and first of group 5 (160) = 30 ticks");

        eq(0, ElderGuardianWarningSequence.UFO_START_TICK, "UFO warning starts at round tick 0");
        eq(10, ElderGuardianWarningSequence.UFO_WARNING_ROUND,
                "UFO animation + warning are R10 only (user 2026-12-21 19:28)");
        eq(List.of(), ElderGuardianWarningSequence.planUfoWarningStarts(9),
                "R9 has no UFO warning");
        eq(List.of(0), ElderGuardianWarningSequence.planUfoWarningStarts(10),
                "R10 UFO warning starts at tick 0 (UFO-only, never includes Giant triggers)");
        eq(List.of(), ElderGuardianWarningSequence.planUfoWarningStarts(11),
                "R11 has no UFO warning (animation + warning R10 only)");
        eq(List.of(), ElderGuardianWarningSequence.planUfoWarningStarts(30),
                "R30 has no UFO warning (R11+ airdrop rounds are silent)");
        eq(java.util.List.of(0, 5, 10), java.util.Arrays.stream(offsets, 0, 3).boxed().toList(),
                "first group ticks 0/5/10");
        eq(java.util.List.of(160, 165, 170), java.util.Arrays.stream(offsets, 12, 15).boxed().toList(),
                "last group ticks 160/165/170");

        // Task-28: Giant warnings are the ORIGINAL converted/cure sequence.
        eq("minecraft:entity.zombie_villager.converted", GiantWarningSequence.CONVERTED_SOUND_ID,
                "Giant converted sound id");
        eq("minecraft:entity.zombie_villager.cure", GiantWarningSequence.CURE_SOUND_ID,
                "Giant cure sound id");
        eq(180, GiantWarningSequence.WARNING_LEAD_TICKS, "Giant warning lead = 180 ticks (9.0 s)");
        eq(6, GiantWarningSequence.convertedCount(), "six converted plays");
        eq(List.of(0, 20, 40, 80, 100, 120),
                java.util.Arrays.stream(GiantWarningSequence.convertedOffsets()).boxed().toList(),
                "Giant converted offsets 0/20/40/80/100/120");
        eq(180, GiantWarningSequence.CURE_OFFSET_TICKS, "Giant cure at +180 ticks (= spawn)");
        eq(2.0f, GiantWarningSequence.CONVERTED_PITCH, "Giant converted pitch 2.0");
        eq(0.5f, GiantWarningSequence.CURE_PITCH, "Giant cure pitch 0.5");
        eq(1.0f, GiantWarningSequence.VOLUME, "Giant warning per-player volume 1.0");
        eq(20, GiantWarningSequence.startDelayTicks(200),
                "Giant wave at 200t -> warning starts 20t (cure lands at 200t)");
        eq(180, GiantWarningSequence.startDelayTicks(360),
                "Giant wave at 360t -> warning starts 180t (cure lands at 360t)");
        eq(-80, GiantWarningSequence.startDelayTicks(100),
                "Giant wave before 180t cannot carry the full warning (-80)");
        eq(0, GiantWarningSequence.startDelayTicks(180),
                "Giant wave exactly 180t starts at 0");
        check(GiantWarningSequence.fits(200) && GiantWarningSequence.fits(180),
                "Giant waves at/after 180t fit the 9 s warning");
        check(!GiantWarningSequence.fits(179) && !GiantWarningSequence.fits(100),
                "Giant waves before 180t are skipped");
        check(!ElderGuardianWarningSequence.SOUND_ID.equals(GiantWarningSequence.CONVERTED_SOUND_ID)
                        && !ElderGuardianWarningSequence.SOUND_ID.equals(
                        GiantWarningSequence.CURE_SOUND_ID),
                "UFO audio and Giant audio are different sound sets (task-28)");
    }

    // ------------------------- task-39 UFO visual geometry / density

    private static void testUfoVisualRules() {
        eq(8, UfoVisualRules.BEAM_HEIGHT_DEFAULT, "beam_height constant default = 8 (lead-confirmed)");
        eq(0, UfoVisualRules.CENTER_X, "UFO centre x=0");
        eq(103, UfoVisualRules.CENTER_Y, "UFO centre y=103");
        eq(12, UfoVisualRules.CENTER_Z, "UFO centre z=12");
        eq(104, UfoVisualRules.BEAM_START_Y, "beam starts at y=104");
        eq(8, UfoVisualRules.columnCount(), "eight anchor/curtain columns");
        eq(1.0, UfoVisualRules.TOP_DENSITY, "top density 100% from user spec");
        eq(0.6, UfoVisualRules.MIDDLE_DENSITY, "middle density ~60% from user spec");
        eq(0.3, UfoVisualRules.BOTTOM_DENSITY, "bottom density ~30% from user spec");
        eq(0x00FF00, UfoVisualRules.PARTICLE_COLOR_RGB, "pure green particle default (source gives no RGB)");

        final java.util.Set<String> stones = new java.util.HashSet<>();
        for (final UfoVisualRules.Point p : UfoVisualRules.smoothStonePositions()) {
            eq(104, p.y(), "smooth_stone anchor is at y=104");
            check(stones.add(p.x() + "," + p.y() + "," + p.z()), "stone anchor is unique");
        }
        eq(8, stones.size(), "exactly eight smooth_stone anchors");
        for (final String expected : List.of(
                "-3,104,9", "3,104,9", "-3,104,15", "3,104,15",
                "-4,104,12", "4,104,12", "0,104,8", "0,104,16")) {
            check(stones.contains(expected), "smooth_stone anchor present: " + expected);
        }

        eq(1.0, UfoVisualRules.densityAtLayer(0, 8), "layer0 top density 1.0");
        eq(1.0, UfoVisualRules.densityAtLayer(2, 8), "layer2 still top third 1.0");
        eq(0.6, UfoVisualRules.densityAtLayer(3, 8), "layer3 middle third density 0.6");
        eq(0.6, UfoVisualRules.densityAtLayer(5, 8), "layer5 middle third density 0.6");
        eq(0.3, UfoVisualRules.densityAtLayer(6, 8), "layer6 bottom third density 0.3");
        eq(0.3, UfoVisualRules.densityAtLayer(7, 8), "layer7 bottom density 0.3");
        eq(0.0, UfoVisualRules.densityAtLayer(0, 0), "zero beam height has no panes");
        eq(8, UfoVisualRules.paneCountAtLayer(0, 8), "top layer = 8 panes (100% of 8 columns)");
        eq(5, UfoVisualRules.paneCountAtLayer(3, 8), "middle layer = round(0.6×8) = 5 panes");
        eq(2, UfoVisualRules.paneCountAtLayer(6, 8), "bottom layer = round(0.3×8) = 2 panes");
        eq(43, UfoVisualRules.defaultPanePositions().size(),
                "default height 8 curtain = 3×8 top + 3×5 middle + 2×2 bottom = 43 panes");
        eq(103, UfoVisualRules.paneY(0), "top pane layer y=103 (anchors occupy y=104; beam downwards)");
        eq(96, UfoVisualRules.bottomPaneY(8), "height 8 lowest pane y=96");

        final java.util.Set<String> columns = new java.util.HashSet<>();
        for (final int[] xz : UfoVisualRules.anchorColumns()) {
            columns.add(xz[0] + "," + xz[1]);
        }
        final java.util.Set<String> panes = new java.util.HashSet<>();
        for (final UfoVisualRules.Pane p : UfoVisualRules.defaultPanePositions()) {
            check(columns.contains(p.x() + "," + p.z()),
                    "pane is on one of the eight named anchor columns");
            check(p.y() >= 96 && p.y() <= 103, "default pane y stays in 96..103 below anchors");
            check(panes.add(p.x() + "," + p.y() + "," + p.z()), "pane position is unique");
        }
        eq(43, panes.size(), "all 43 default panes are distinct");
        final List<UfoVisualRules.Pane> taller = UfoVisualRules.panePositions(10);
        check(!taller.isEmpty() && UfoVisualRules.bottomPaneY(10) == 94,
                "beam_height is adjustable: height 10 extends panes down to y=94");
        check(UfoVisualRules.panePositions(10).stream().anyMatch(p -> p.y() == 94),
                "height 10 includes a pane at y=94");
        check(UfoVisualRules.panePositions(0).size() == UfoVisualRules.panePositions(1).size(),
                "beam_height <=0 clamps to one layer for safe placement");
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
        // 2026-12-20 xAlign authoritative per-round anchors (piecewise linear
        // between anchors; before the first anchor a linear ramp from the
        // kind's round-1 default; after the last anchor held).
        eq(100.0, ZombieRoundStats.maxHealth(ZombieKind.EYE_HUNTER, 51), "R51 Eye Hunter HP 100");
        eq(130.0, ZombieRoundStats.maxHealth(ZombieKind.EYE_HUNTER, 79), "R79 Eye Hunter HP 130");
        eq(115.0, ZombieRoundStats.maxHealth(ZombieKind.EYE_HUNTER, 65), "R65 Eye Hunter HP 115 (linear 100->130)");
        eq(30.0, ZombieRoundStats.maxHealth(ZombieKind.PIG_ZOMBIE, 42), "R42 Pig Zombie HP 30");
        // 2026-12-21 21:3x user CSV (movement speed final.csv): Worm Zombie /
        // Baby Worm HP is a STEP table (value applies from the Effective_Round
        // onward until the next row): 17/28/35/100/100/110/130 and
        // 8/15/18/25/30/35/50 at R5/28/38/64/74/84/94. R74 Worm stays 100
        // (no linear 105).
        eq(17.0, ZombieRoundStats.maxHealth(ZombieKind.WORM_ZOMBIE, 5), "R5 Worm Zombie HP 17 (CSV)");
        eq(17.0, ZombieRoundStats.maxHealth(ZombieKind.WORM_ZOMBIE, 23), "R23 Worm Zombie holds HP 17");
        eq(28.0, ZombieRoundStats.maxHealth(ZombieKind.WORM_ZOMBIE, 28), "R28 Worm Zombie HP 28 (CSV)");
        eq(35.0, ZombieRoundStats.maxHealth(ZombieKind.WORM_ZOMBIE, 38), "R38 Worm Zombie HP 35 (CSV)");
        eq(35.0, ZombieRoundStats.maxHealth(ZombieKind.WORM_ZOMBIE, 42), "R42 Worm Zombie holds HP 35");
        eq(100.0, ZombieRoundStats.maxHealth(ZombieKind.WORM_ZOMBIE, 64), "R64 Worm Zombie HP 100");
        eq(100.0, ZombieRoundStats.maxHealth(ZombieKind.WORM_ZOMBIE, 74), "R74 Worm Zombie holds HP 100 (step, not 105)");
        eq(110.0, ZombieRoundStats.maxHealth(ZombieKind.WORM_ZOMBIE, 84), "R84 Worm Zombie HP 110");
        eq(130.0, ZombieRoundStats.maxHealth(ZombieKind.WORM_ZOMBIE, 94), "R94 Worm Zombie HP 130");
        eq(8.0, ZombieRoundStats.maxHealth(ZombieKind.EARTHWORM, 5), "R5 Baby Worm HP 8 (CSV)");
        eq(15.0, ZombieRoundStats.maxHealth(ZombieKind.EARTHWORM, 28), "R28 Baby Worm HP 15 (CSV)");
        eq(18.0, ZombieRoundStats.maxHealth(ZombieKind.EARTHWORM, 38), "R38 Baby Worm HP 18 (CSV)");
        eq(25.0, ZombieRoundStats.maxHealth(ZombieKind.EARTHWORM, 64), "R64 Earthworm HP 25");
        eq(30.0, ZombieRoundStats.maxHealth(ZombieKind.EARTHWORM, 74), "R74 Baby Worm HP 30 (CSV)");
        eq(35.0, ZombieRoundStats.maxHealth(ZombieKind.EARTHWORM, 84), "R84 Earthworm HP 35");
        eq(50.0, ZombieRoundStats.maxHealth(ZombieKind.EARTHWORM, 94), "R94 Earthworm HP 50");
        // Strength Power (AA-specific attack-scaling level, CSV 2026-12-21 21:3x):
        // Worm 0/15/25/100/130/150/200; Baby 0/0/30/100/120/140/160 (step).
        eq(0.0, ZombieRoundStats.wormStrengthPower(ZombieKind.WORM_ZOMBIE, 5), "R5 Worm Strength Power 0");
        eq(15.0, ZombieRoundStats.wormStrengthPower(ZombieKind.WORM_ZOMBIE, 28), "R28 Worm Strength Power 15");
        eq(25.0, ZombieRoundStats.wormStrengthPower(ZombieKind.WORM_ZOMBIE, 38), "R38 Worm Strength Power 25");
        eq(100.0, ZombieRoundStats.wormStrengthPower(ZombieKind.WORM_ZOMBIE, 64), "R64 Worm Strength Power 100");
        eq(130.0, ZombieRoundStats.wormStrengthPower(ZombieKind.WORM_ZOMBIE, 74), "R74 Worm Strength Power 130");
        eq(150.0, ZombieRoundStats.wormStrengthPower(ZombieKind.WORM_ZOMBIE, 84), "R84 Worm Strength Power 150");
        eq(200.0, ZombieRoundStats.wormStrengthPower(ZombieKind.WORM_ZOMBIE, 94), "R94 Worm Strength Power 200");
        eq(0.0, ZombieRoundStats.wormStrengthPower(ZombieKind.EARTHWORM, 5), "R5 Baby Worm Strength Power 0");
        eq(0.0, ZombieRoundStats.wormStrengthPower(ZombieKind.EARTHWORM, 28), "R28 Baby Worm Strength Power 0");
        eq(30.0, ZombieRoundStats.wormStrengthPower(ZombieKind.EARTHWORM, 38), "R38 Baby Worm Strength Power 30");
        eq(100.0, ZombieRoundStats.wormStrengthPower(ZombieKind.EARTHWORM, 64), "R64 Baby Worm Strength Power 100");
        eq(120.0, ZombieRoundStats.wormStrengthPower(ZombieKind.EARTHWORM, 74), "R74 Baby Worm Strength Power 120");
        eq(140.0, ZombieRoundStats.wormStrengthPower(ZombieKind.EARTHWORM, 84), "R84 Baby Worm Strength Power 140");
        eq(160.0, ZombieRoundStats.wormStrengthPower(ZombieKind.EARTHWORM, 94), "R94 Baby Worm Strength Power 160");
        eq(0.0, ZombieRoundStats.wormStrengthPower(ZombieKind.SENTINEL, 94), "non-worm Strength Power accessor = 0");
        eq(50.0, ZombieRoundStats.maxHealth(ZombieKind.SPACE_BLASTER, 49), "R49 Space Blaster HP 50");
        eq(100.0, ZombieRoundStats.maxHealth(ZombieKind.SPACE_BLASTER, 55), "R55 Space Blaster HP 100");
        eq(40.0, ZombieRoundStats.maxHealth(ZombieKind.RAINBOW_ZOMBIE, 49), "R49 Rainbow Zombie HP 40");
        eq(150.0, ZombieRoundStats.maxHealth(ZombieKind.BLOB, 47), "R47 Slime Blob HP 150");
        eq(40.0, ZombieRoundStats.maxHealth(ZombieKind.SENTINEL, 45), "R45 Sentinel HP 40");
        eq(80.0, ZombieRoundStats.maxHealth(ZombieKind.SENTINEL, 65), "R65 Sentinel HP 80");
        eq(100.0, ZombieRoundStats.maxHealth(ZombieKind.SENTINEL, 75), "R75 Sentinel HP 100");
        eq(110.0, ZombieRoundStats.maxHealth(ZombieKind.SENTINEL, 85), "R85 Sentinel HP 110");
        eq(120.0, ZombieRoundStats.maxHealth(ZombieKind.SENTINEL, 95), "R95 Sentinel HP 120");
        eq(75.0, ZombieRoundStats.maxHealth(ZombieKind.CLOWN, 45), "R45 Clown HP 75");
        eq(105.0, ZombieRoundStats.maxHealth(ZombieKind.CLOWN, 69), "R69 Clown HP 105");
        eq(110.0, ZombieRoundStats.maxHealth(ZombieKind.CLOWN, 82), "R82 Clown HP 110");
        eq(115.0, ZombieRoundStats.maxHealth(ZombieKind.CLOWN, 92), "R92 Clown HP 115");
        eq(170.0, ZombieRoundStats.maxHealth(ZombieKind.GHAST, 40), "R40 Ghast HP 170");
        eq(210.0, ZombieRoundStats.maxHealth(ZombieKind.GHAST, 45), "R45 Ghast HP 210");
        eq(40.0, ZombieRoundStats.maxHealth(ZombieKind.CHAGLUGLU, 40), "R40 Chagluglu HP 40");
        eq(50.0, ZombieRoundStats.maxHealth(ZombieKind.CHAGLUGLU, 49), "R49 Chagluglu HP 50");
        // Task-21 authoritative HP sequences (new user data supersedes the old
        // partial R46 250 / R54 300 / R68 400 anchors).
        eq(40.0, ZombieRoundStats.maxHealth(ZombieKind.CLOWN, 13), "R13 Clown HP 40");
        eq(45.0, ZombieRoundStats.maxHealth(ZombieKind.CLOWN, 20), "R20 Clown HP 45");
        eq(55.0, ZombieRoundStats.maxHealth(ZombieKind.CLOWN, 29), "R29 Clown HP 55");
        eq(20.0, ZombieRoundStats.maxHealth(ZombieKind.CHAGLUGLU, 19), "R19 Chagluglu HP 20");
        eq(30.0, ZombieRoundStats.maxHealth(ZombieKind.CHAGLUGLU, 27), "R27 Chagluglu HP 30");
        // 2026-12-21 18:30 user-authoritative Iron Golem per-round / per-wave
        // table (carry-forward, no interpolation): the 2-arg maxHealth is
        // Wave 1, so R31 = R20 W2 row (150) and R41 = R41 W1 (150).
        eq(150.0, ZombieRoundStats.maxHealth(ZombieKind.IRON_GOLEM, 31),
                "R31 W1 Iron Golem HP 150 (carries R20 W2 row)");
        eq(150.0, ZombieRoundStats.maxHealth(ZombieKind.IRON_GOLEM, 41), "R41 W1 Iron Golem HP 150");
        eq(250.0, ZombieRoundStats.maxHealth(ZombieKind.IRON_GOLEM, 46), "R46 W1 Iron Golem HP 250");
        eq(300.0, ZombieRoundStats.maxHealth(ZombieKind.IRON_GOLEM, 54), "R54 W1 Iron Golem HP 300");
        eq(400.0, ZombieRoundStats.maxHealth(ZombieKind.IRON_GOLEM, 68), "R68 W1 Iron Golem HP 400");
        eq(400.0, ZombieRoundStats.maxHealth(ZombieKind.IRON_GOLEM, 78), "R78 W1 Iron Golem HP 400");
        // Wave-aware 4-arg maxHealth: R41 W1 150 vs W2/W3 200; R47/R52 W3 200
        // vs W1/W2 250; R31 W2 175 carried to W3 / R32; R68 400.
        eq(150.0, ZombieRoundStats.maxHealth(ZombieKind.IRON_GOLEM, 41, 0, 10),
                "R41 W1 golem HP 150 (4-arg)");
        eq(200.0, ZombieRoundStats.maxHealth(ZombieKind.IRON_GOLEM, 41, 1, 21),
                "R41 W2 golem HP 200 (4-arg)");
        eq(200.0, ZombieRoundStats.maxHealth(ZombieKind.IRON_GOLEM, 41, 2, 32),
                "R41 W3 golem HP 200 (carries W2 row)");
        eq(200.0, ZombieRoundStats.maxHealth(ZombieKind.IRON_GOLEM, 47, 2, 30),
                "R47 W3 golem HP 200");
        eq(250.0, ZombieRoundStats.maxHealth(ZombieKind.IRON_GOLEM, 47, 0, 10),
                "R47 W1 golem HP 250 (carries R46 row)");
        eq(200.0, ZombieRoundStats.maxHealth(ZombieKind.IRON_GOLEM, 52, 2, 34),
                "R52 W3 golem HP 200");
        eq(250.0, ZombieRoundStats.maxHealth(ZombieKind.IRON_GOLEM, 52, 0, 10),
                "R52 W1 golem HP 250 (carries R48 row)");
        eq(175.0, ZombieRoundStats.maxHealth(ZombieKind.IRON_GOLEM, 31, 1, 22),
                "R31 W2 golem HP 175");
        eq(175.0, ZombieRoundStats.maxHealth(ZombieKind.IRON_GOLEM, 32, 1, 21),
                "R32 W2 golem HP 175 (carries R31 W2 row)");
        eq(400.0, ZombieRoundStats.maxHealth(ZombieKind.IRON_GOLEM, 68, 1, 14),
                "R68 W2 golem HP 400");
        eq(250.0, ZombieRoundStats.maxHealth(ZombieKind.MAGMA_BLOB, 47), "R47 Magma Blob HP 250");
        eq(260.0, ZombieRoundStats.maxHealth(ZombieKind.MAGMA_BLOB, 81), "R81 Magma Blob HP 260");
        eq(270.0, ZombieRoundStats.maxHealth(ZombieKind.MAGMA_BLOB, 91), "R91 Magma Blob HP 270");
        eq(250.0, ZombieRoundStats.maxHealth(ZombieKind.THE_OLD_ONE, 40), "R40 The Old One HP 250");
        eq(650.0, ZombieRoundStats.maxHealth(ZombieKind.THE_OLD_ONE, 64), "R64 The Old One HP 650");
        eq(900.0, ZombieRoundStats.maxHealth(ZombieKind.THE_OLD_ONE, 102), "R102 (paper) The Old One HP 900");
        eq(90.0, ZombieRoundStats.maxHealth(ZombieKind.CHARGED_CREEPER, 48), "R48 Charged Creeper HP 90");
        eq(110.0, ZombieRoundStats.maxHealth(ZombieKind.CHARGED_CREEPER, 83), "R83 Charged Creeper HP 110");
        eq(120.0, ZombieRoundStats.maxHealth(ZombieKind.CHARGED_CREEPER, 93), "R93 Charged Creeper HP 120");
        eq(200.0, ZombieRoundStats.maxHealth(ZombieKind.ZOMBIE_WOLF, 61), "R61 Zombie Wolf HP 200");
        eq(230.0, ZombieRoundStats.maxHealth(ZombieKind.ZOMBIE_WOLF, 71), "R71 Zombie Wolf HP 230");
        eq(240.0, ZombieRoundStats.maxHealth(ZombieKind.ZOMBIE_WOLF, 81), "R81 Zombie Wolf HP 240");
        eq(250.0, ZombieRoundStats.maxHealth(ZombieKind.ZOMBIE_WOLF, 91), "R91 Zombie Wolf HP 250");
        eq(80.0, ZombieRoundStats.maxHealth(ZombieKind.BLAZE, 64), "R64 Blaze HP 80");
        eq(120.0, ZombieRoundStats.maxHealth(ZombieKind.MOLTEN_ZOMBIE, 65), "R65 Molten Zombie HP 120");
        eq(140.0, ZombieRoundStats.maxHealth(ZombieKind.MOLTEN_ZOMBIE, 75), "R75 Molten Zombie HP 140");
        eq(150.0, ZombieRoundStats.maxHealth(ZombieKind.MOLTEN_ZOMBIE, 85), "R85 Molten Zombie HP 150");
        eq(160.0, ZombieRoundStats.maxHealth(ZombieKind.MOLTEN_ZOMBIE, 95), "R95 Molten Zombie HP 160");
        eq(120.0, ZombieRoundStats.maxHealth(ZombieKind.FIRE_LORD, 65), "R65 Fire Lord HP 120");
        eq(150.0, ZombieRoundStats.maxHealth(ZombieKind.FIRE_LORD, 85), "R85 Fire Lord HP 150");
        eq(160.0, ZombieRoundStats.maxHealth(ZombieKind.FIRE_LORD, 95), "R95 Fire Lord HP 160");
        eq(50.0, ZombieRoundStats.maxHealth(ZombieKind.DA_BOMB, 66), "R66 Da Bomb HP 50");
        eq(75.0, ZombieRoundStats.maxHealth(ZombieKind.DA_BOMB, 86), "R86 Da Bomb HP 75");
        eq(100.0, ZombieRoundStats.maxHealth(ZombieKind.DA_BOMB, 96), "R96 Da Bomb HP 100");
        eq(100.0, ZombieRoundStats.maxHealth(ZombieKind.GUARDIAN_ZOMBIE, 89), "R89 Guardian Zombie HP 100");
        eq(120.0, ZombieRoundStats.maxHealth(ZombieKind.GUARDIAN_ZOMBIE, 99), "R99 Guardian Zombie HP 120");
        eq(900.0, ZombieRoundStats.maxHealth(ZombieKind.MEGA_BLOB, 56), "Mega Blob 900 HP (R56 strengthened)");
        eq(500.0, ZombieRoundStats.maxHealth(ZombieKind.WORLD_ENDER, 101), "R101 World Ender HP 500");
        // Space Grunt is not in the xAlign table -> constant kind value.
        eq(25.0, ZombieRoundStats.maxHealth(ZombieKind.SPACE_GRUNT, 5), "Space Grunt keeps constant 25 HP");
        eq(25.0, ZombieRoundStats.maxHealth(ZombieKind.SPACE_GRUNT, 36), "Space Grunt R36 still 25 HP");
        // R31-R60 additions now use the xAlign anchors above.
        eq(900.0, ZombieRoundStats.maxHealth(ZombieKind.MEGA_MAGMA, 57), "Mega Magma constant 900 HP (stage 1)");
        check(Math.abs(ZombieRoundStats.maxHealth(ZombieKind.THE_OLD_ONE, 59) - 566.6666666666666) < 1e-9,
                "The Old One R59 linear 250(R40)->650(R64)");
        eq(250.0, ZombieRoundStats.maxHealth(ZombieKind.MINI_SPACE_BLASTER, 60),
                "Mini Space Blaster 250 HP (xAlign R60 anchor, held)");
        eq(null, ZombieRoundStats.mainHandForRound(ZombieKind.THE_OLD_ONE, 59),
                "The Old One keeps its appearance diamond sword");

        // ---- 2026-12-20 15:2x authoritative Giant spec ----
        // Base health per round: R15/R20 gold 105; R22/R24 iron 130; diamond
        // R30 170 / R36 210 / R38 260 / R42 400 / R47 420; rainbow R54 650,
        // R65–80 700, R85–90 750, R95 700, R100 750.
        eq(105.0, ZombieRoundStats.maxHealth(ZombieKind.GIANT, 15), "R15 gold Giant HP 105");
        eq(105.0, ZombieRoundStats.maxHealth(ZombieKind.GIANT, 20), "R20 gold Giant HP 105");
        eq(130.0, ZombieRoundStats.maxHealth(ZombieKind.GIANT_IRON, 22), "R22 iron Giant HP 130");
        eq(130.0, ZombieRoundStats.maxHealth(ZombieKind.GIANT_IRON, 24), "R24 iron Giant HP 130");
        eq(170.0, ZombieRoundStats.maxHealth(ZombieKind.GIANT_DIAMOND, 30), "R30 diamond Giant HP 170");
        eq(210.0, ZombieRoundStats.maxHealth(ZombieKind.GIANT_DIAMOND, 36), "R36 diamond Giant HP 210");
        eq(260.0, ZombieRoundStats.maxHealth(ZombieKind.GIANT_DIAMOND, 38), "R38 diamond Giant HP 260");
        eq(400.0, ZombieRoundStats.maxHealth(ZombieKind.GIANT_DIAMOND, 42), "R42 diamond Giant HP 400");
        eq(420.0, ZombieRoundStats.maxHealth(ZombieKind.GIANT_DIAMOND, 47), "R47 diamond Giant HP 420");
        // Unlisted diamond rounds step at the nearest lower anchor.
        eq(170.0, ZombieRoundStats.maxHealth(ZombieKind.GIANT_DIAMOND, 33), "R33 diamond Giant default 170 (R30–35)");
        eq(210.0, ZombieRoundStats.maxHealth(ZombieKind.GIANT_DIAMOND, 37), "R37 diamond Giant 210 (R36 anchor)");
        eq(260.0, ZombieRoundStats.maxHealth(ZombieKind.GIANT_DIAMOND, 40), "R40 diamond Giant 260 (R38 anchor)");
        eq(400.0, ZombieRoundStats.maxHealth(ZombieKind.GIANT_DIAMOND, 45), "R45 diamond Giant 400 (R42 anchor)");
        eq(420.0, ZombieRoundStats.maxHealth(ZombieKind.GIANT_DIAMOND, 53), "R53 diamond Giant 420 (R47 anchor)");
        eq(650.0, ZombieRoundStats.maxHealth(ZombieKind.RAINBOW_GIANT, 54), "R54 rainbow Giant HP 650");
        eq(650.0, ZombieRoundStats.maxHealth(ZombieKind.RAINBOW_GIANT, 55), "R55 rainbow Giant default 650");
        eq(650.0, ZombieRoundStats.maxHealth(ZombieKind.RAINBOW_GIANT, 58), "R58 rainbow Giant default 650");
        eq(700.0, ZombieRoundStats.maxHealth(ZombieKind.RAINBOW_GIANT, 65), "R65 rainbow Giant HP 700");
        eq(700.0, ZombieRoundStats.maxHealth(ZombieKind.RAINBOW_GIANT, 70), "R70 rainbow Giant HP 700");
        eq(700.0, ZombieRoundStats.maxHealth(ZombieKind.RAINBOW_GIANT, 75), "R75 rainbow Giant HP 700");
        eq(700.0, ZombieRoundStats.maxHealth(ZombieKind.RAINBOW_GIANT, 80), "R80 rainbow Giant HP 700");
        eq(750.0, ZombieRoundStats.maxHealth(ZombieKind.RAINBOW_GIANT, 85), "R85 rainbow Giant HP 750");
        eq(750.0, ZombieRoundStats.maxHealth(ZombieKind.RAINBOW_GIANT, 90), "R90 rainbow Giant HP 750");
        eq(700.0, ZombieRoundStats.maxHealth(ZombieKind.RAINBOW_GIANT, 95), "R95 rainbow Giant HP 700");
        eq(750.0, ZombieRoundStats.maxHealth(ZombieKind.RAINBOW_GIANT, 100), "R100 rainbow Giant HP 750");
        // Defence points: gold 9 / iron 15 / diamond 20 / rainbow leather 7 ->
        // flat 1.8 reduction 36% / 60% / 80% / 28%; non-Giants return -1.
        eq(9.0, ZombieRoundStats.defensePoints(ZombieKind.GIANT), "gold Giant defence 9");
        eq(15.0, ZombieRoundStats.defensePoints(ZombieKind.GIANT_IRON), "iron Giant defence 15");
        eq(20.0, ZombieRoundStats.defensePoints(ZombieKind.GIANT_DIAMOND), "diamond Giant defence 20");
        eq(7.0, ZombieRoundStats.defensePoints(ZombieKind.RAINBOW_GIANT), "rainbow Giant defence 7");
        eq(-1.0, ZombieRoundStats.defensePoints(ZombieKind.ALIEN), "non-Giant: no defence table");
        eq(-1.0, ZombieRoundStats.defensePoints(ZombieKind.WORLD_ENDER), "World Ender keeps the ARMOR=20 attribute path");
        eq(-1.0, ZombieRoundStats.defensePoints(ZombieKind.MEGA_MAGMA), "Mega Magma keeps the custom 90-armor path");
        check(Math.abs(DamageReductionRules.armorReductionFactor(9.0, 6.0, 0.0) - 0.36) < 1e-9, "9 defence -> 36%");
        check(Math.abs(DamageReductionRules.armorReductionFactor(15.0, 6.0, 0.0) - 0.60) < 1e-9, "15 defence -> 60%");
        check(Math.abs(DamageReductionRules.armorReductionFactor(20.0, 6.0, 0.0) - 0.80) < 1e-9, "20 defence -> 80%");
        check(Math.abs(DamageReductionRules.armorReductionFactor(7.0, 6.0, 0.0) - 0.28) < 1e-9, "7 defence -> 28%");
        check(ZombieRoundStats.isGiantKind(ZombieKind.GIANT) && ZombieRoundStats.isGiantKind(ZombieKind.GIANT_IRON)
                && ZombieRoundStats.isGiantKind(ZombieKind.GIANT_DIAMOND)
                && ZombieRoundStats.isGiantKind(ZombieKind.RAINBOW_GIANT)
                && !ZombieRoundStats.isGiantKind(ZombieKind.GHAST), "isGiantKind = the four Giant kinds only");
        // Weapons: ordinary Giants are empty-handed; Rainbow Giant golden sword
        // by default, diamond for R85 wave index 5 / 30 s, R95 wave indices 4–5
        // (26 s / 30 s) and all R90 / R100.
        eq(null, ZombieRoundStats.mainHandForRound(ZombieKind.GIANT, 15), "gold Giant empty-handed");
        eq(null, ZombieRoundStats.mainHandForRound(ZombieKind.GIANT_IRON, 22), "iron Giant empty-handed");
        eq(null, ZombieRoundStats.mainHandForRound(ZombieKind.GIANT_DIAMOND, 30), "diamond Giant empty-handed");
        eq("GOLDEN_SWORD", ZombieRoundStats.mainHandForRound(ZombieKind.RAINBOW_GIANT, 54), "R54 rainbow Giant golden sword");
        eq("GOLDEN_SWORD", ZombieRoundStats.mainHandForRound(ZombieKind.RAINBOW_GIANT, 55, 0, 10), "R55 rainbow Giant golden sword");
        eq("GOLDEN_SWORD", ZombieRoundStats.mainHandForRound(ZombieKind.RAINBOW_GIANT, 58, 3, 37), "R58 rainbow Giant golden sword");
        eq("GOLDEN_SWORD", ZombieRoundStats.mainHandForRound(ZombieKind.RAINBOW_GIANT, 65, 3, 22), "R65 rainbow Giant golden sword");
        eq("GOLDEN_SWORD", ZombieRoundStats.mainHandForRound(ZombieKind.RAINBOW_GIANT, 75, 4, 26), "R75 rainbow Giant golden sword");
        eq("GOLDEN_SWORD", ZombieRoundStats.mainHandForRound(ZombieKind.RAINBOW_GIANT, 80, 5, 30), "R80 rainbow Giant golden sword");
        eq("GOLDEN_SWORD", ZombieRoundStats.mainHandForRound(ZombieKind.RAINBOW_GIANT, 85, 3, 22), "R85 first rainbow Giant (22 s) golden sword");
        eq("GOLDEN_SWORD", ZombieRoundStats.mainHandForRound(ZombieKind.RAINBOW_GIANT, 85, 4, 26), "R85 second rainbow Giant (26 s) golden sword");
        eq("DIAMOND_SWORD", ZombieRoundStats.mainHandForRound(ZombieKind.RAINBOW_GIANT, 85, 5, 30), "R85 last rainbow Giant (30 s) diamond sword");
        for (final int w : new int[] {3, 4, 5}) {
            eq("DIAMOND_SWORD", ZombieRoundStats.mainHandForRound(ZombieKind.RAINBOW_GIANT, 90, w, 22 + (w - 3) * 4),
                    "R90 rainbow Giant wave " + w + " diamond sword");
            eq("DIAMOND_SWORD", ZombieRoundStats.mainHandForRound(ZombieKind.RAINBOW_GIANT, 100, w, 22 + (w - 3) * 4),
                    "R100 rainbow Giant wave " + w + " diamond sword");
        }
        eq("GOLDEN_SWORD", ZombieRoundStats.mainHandForRound(ZombieKind.RAINBOW_GIANT, 95, 3, 22), "R95 first rainbow Giant (22 s) golden sword");
        eq("DIAMOND_SWORD", ZombieRoundStats.mainHandForRound(ZombieKind.RAINBOW_GIANT, 95, 4, 26), "R95 second rainbow Giant (26 s) diamond sword");
        eq("DIAMOND_SWORD", ZombieRoundStats.mainHandForRound(ZombieKind.RAINBOW_GIANT, 95, 5, 30), "R95 third rainbow Giant (30 s) diamond sword");
    }

    // ------------------------------------ task-51 movement speed staircase

    /**
     * 2026-12-20 task-51: xAlign per-round Speed table. Values are held until
     * the next step and never interpolated. Rows with endpoint-only handoff
     * data use documented [remake] transition rounds; unanchored kinds keep
     * their ZombieKind base speed. Also pins the stationary-kind set used by
     * {@code ZombieManager} for Ghast / Blaze / Mega Blob / World Ender.
     */
    private static void testMovementSpeedRules() {
        // Alien: exact R1 / R50 anchors; staircase, not linear interpolation.
        eq(0.25, ZombieRoundStats.movementSpeed(ZombieKind.ALIEN, 0),
                "Alien R0 clamps to R1 speed 0.25");
        eq(0.25, ZombieRoundStats.movementSpeed(ZombieKind.ALIEN, 1), "Alien R1 speed 0.25");
        eq(0.25, ZombieRoundStats.movementSpeed(ZombieKind.ALIEN, 25),
                "Alien R25 still 0.25 (held, NOT interpolated toward 0.38)");
        eq(0.25, ZombieRoundStats.movementSpeed(ZombieKind.ALIEN, 49),
                "Alien R49 still 0.25 (before R50 step)");
        eq(0.38, ZombieRoundStats.movementSpeed(ZombieKind.ALIEN, 50), "Alien R50 steps to 0.38");
        eq(0.38, ZombieRoundStats.movementSpeed(ZombieKind.ALIEN, 51), "Alien R51 holds 0.38");
        eq(0.38, ZombieRoundStats.movementSpeed(ZombieKind.ALIEN, 105), "Alien R105 holds 0.38");
        eq(0.25, ZombieRoundStats.movementSpeed(ZombieKind.ALIEN, 1, 0, 10),
                "Alien R1 wave context leaves the round staircase at 0.25");
        eq(0.38, ZombieRoundStats.movementSpeed(ZombieKind.ALIEN, 50, 0, 10),
                "Alien R50 wave context leaves the round staircase at 0.38");

        // Eye Hunter: endpoints 0.33 -> 0.37; step round 50 is [remake].
        eq(0.33, ZombieRoundStats.movementSpeed(ZombieKind.EYE_HUNTER, 1), "Eye Hunter R1 0.33");
        eq(0.33, ZombieRoundStats.movementSpeed(ZombieKind.EYE_HUNTER, 25), "Eye Hunter R25 holds 0.33");
        eq(0.33, ZombieRoundStats.movementSpeed(ZombieKind.EYE_HUNTER, 49), "Eye Hunter R49 holds 0.33");
        eq(0.37, ZombieRoundStats.movementSpeed(ZombieKind.EYE_HUNTER, 50),
                "Eye Hunter R50 steps to 0.37 [remake step]");
        eq(0.37, ZombieRoundStats.movementSpeed(ZombieKind.EYE_HUNTER, 79), "Eye Hunter R79 0.37");
        eq(0.37, ZombieRoundStats.movementSpeed(ZombieKind.EYE_HUNTER, 105), "Eye Hunter R105 holds 0.37");

        // Pig Zombie: R16 waves alternate 0.32 / 0.33 (even waveIndex -> 0.32).
        for (int wave = 0; wave < 6; wave++) {
            eq((wave & 1) == 0 ? 0.32 : 0.33,
                    ZombieRoundStats.movementSpeed(ZombieKind.PIG_ZOMBIE, 16, wave, -1),
                    "Pig Zombie R16 waveIndex " + wave + " alternates 0.32/0.33");
        }
        eq(0.32, ZombieRoundStats.movementSpeed(ZombieKind.PIG_ZOMBIE, 16),
                "Pig Zombie R16 without wave context defaults to wave 0 0.32");
        eq(0.32, ZombieRoundStats.movementSpeed(ZombieKind.PIG_ZOMBIE, 16, -1, 10),
                "Pig R16 waveAt 10s -> 0.32");
        eq(0.33, ZombieRoundStats.movementSpeed(ZombieKind.PIG_ZOMBIE, 16, -1, 16),
                "Pig R16 waveAt 16s -> 0.33");
        eq(0.32, ZombieRoundStats.movementSpeed(ZombieKind.PIG_ZOMBIE, 16, -1, 22),
                "Pig R16 waveAt 22s -> 0.32");
        eq(0.33, ZombieRoundStats.movementSpeed(ZombieKind.PIG_ZOMBIE, 16, -1, 27),
                "Pig R16 waveAt 27s -> 0.33");
        eq(0.32, ZombieRoundStats.movementSpeed(ZombieKind.PIG_ZOMBIE, 16, -1, 33),
                "Pig R16 waveAt 33s -> 0.32");
        eq(0.33, ZombieRoundStats.movementSpeed(ZombieKind.PIG_ZOMBIE, 16, -1, 38),
                "Pig R16 waveAt 38s -> 0.33");
        eq(0.33, ZombieRoundStats.movementSpeed(ZombieKind.PIG_ZOMBIE, 15),
                "Pig Zombie R15 falls back to kind base 0.33 [remake/pending]");

        // Giants (all four kinds): 0.41 -> 0.46; R50 step is [remake].
        for (final ZombieKind giant : new ZombieKind[] {ZombieKind.GIANT, ZombieKind.GIANT_IRON,
                ZombieKind.GIANT_DIAMOND, ZombieKind.RAINBOW_GIANT}) {
            eq(0.41, ZombieRoundStats.movementSpeed(giant, 15), giant.id() + " R15 speed 0.41");
            eq(0.41, ZombieRoundStats.movementSpeed(giant, 49), giant.id() + " R49 holds 0.41");
            eq(0.46, ZombieRoundStats.movementSpeed(giant, 50),
                    giant.id() + " R50 steps to 0.46 [remake step]");
            eq(0.46, ZombieRoundStats.movementSpeed(giant, 100), giant.id() + " R100 holds 0.46");
        }

        // Constant speed anchors.
        eq(0.70, ZombieRoundStats.movementSpeed(ZombieKind.GHAST, 1), "Ghast constant 0.70");
        eq(0.70, ZombieRoundStats.movementSpeed(ZombieKind.GHAST, 45), "Ghast R45 still 0.70");
        eq(0.495, ZombieRoundStats.movementSpeed(ZombieKind.THE_OLD_ONE, 40), "The Old One R40 0.495");
        eq(0.495, ZombieRoundStats.movementSpeed(ZombieKind.THE_OLD_ONE, 102),
                "The Old One R102 (paper variant) still 0.495");
        eq(0.70, ZombieRoundStats.movementSpeed(ZombieKind.MEGA_BLOB, 25), "Mega Blob R25 0.70");
        eq(0.70, ZombieRoundStats.movementSpeed(ZombieKind.MEGA_BLOB, 56), "Mega Blob R56 0.70");
        eq(0.42, ZombieRoundStats.movementSpeed(ZombieKind.MEGA_MAGMA, 35), "Mega Magma R35 0.42");
        eq(0.42, ZombieRoundStats.movementSpeed(ZombieKind.MEGA_MAGMA, 57), "Mega Magma R57 0.42");
        eq(0.25, ZombieRoundStats.movementSpeed(ZombieKind.WORLD_ENDER, 101), "World Ender R101 0.25");
        // 2026-12-21 21:2x user exact speed table ("精确的移速表"):
        // Worm Zombie total attr 0.30 / 0.31 / 0.32 / 0.35 / 0.36
        // (R5-27, R28-37, R38-63, R64-73, R74+); Baby Worm (Earthworm) BASE
        // 0.28 (R5-37) / 0.29 (R38-73) / 0.30 (R74-93) / 0.31 (R94+) and with
        // the vanilla baby +50% modifier FINAL 0.42 / 0.435 / 0.45 / 0.465.
        // Step (hold previous), never interpolated; below first row clamps.
        eq(0.30, ZombieRoundStats.movementSpeed(ZombieKind.WORM_ZOMBIE, 5),
                "Worm Zombie R5 total speed 0.30");
        eq(0.30, ZombieRoundStats.movementSpeed(ZombieKind.WORM_ZOMBIE, 23),
                "Worm Zombie R23 holds 0.30");
        eq(0.31, ZombieRoundStats.movementSpeed(ZombieKind.WORM_ZOMBIE, 28),
                "Worm Zombie R28 steps to 0.31");
        eq(0.32, ZombieRoundStats.movementSpeed(ZombieKind.WORM_ZOMBIE, 38),
                "Worm Zombie R38 steps to 0.32");
        eq(0.32, ZombieRoundStats.movementSpeed(ZombieKind.WORM_ZOMBIE, 42),
                "Worm Zombie R42 holds 0.32");
        eq(0.35, ZombieRoundStats.movementSpeed(ZombieKind.WORM_ZOMBIE, 64),
                "Worm Zombie R64 steps to 0.35");
        eq(0.35, ZombieRoundStats.movementSpeed(ZombieKind.WORM_ZOMBIE, 68),
                "Worm Zombie R68 holds 0.35");
        eq(0.36, ZombieRoundStats.movementSpeed(ZombieKind.WORM_ZOMBIE, 74),
                "Worm Zombie R74 steps to 0.36");
        eq(0.36, ZombieRoundStats.movementSpeed(ZombieKind.WORM_ZOMBIE, 98),
                "Worm Zombie R98 holds 0.36");
        eq(0.30, ZombieRoundStats.movementSpeed(ZombieKind.WORM_ZOMBIE, 1),
                "Worm Zombie R1 clamps to the first table row 0.30");
        eq(0.28, ZombieRoundStats.movementSpeed(ZombieKind.EARTHWORM, 1),
                "Baby Worm R1 clamps to the first table row (base 0.28)");
        eq(0.28, ZombieRoundStats.movementSpeed(ZombieKind.EARTHWORM, 5),
                "Baby Worm R5 base speed 0.28");
        eq(0.28, ZombieRoundStats.movementSpeed(ZombieKind.EARTHWORM, 32),
                "Baby Worm R32 holds base 0.28");
        eq(0.29, ZombieRoundStats.movementSpeed(ZombieKind.EARTHWORM, 38),
                "Baby Worm R38 steps to base 0.29");
        eq(0.29, ZombieRoundStats.movementSpeed(ZombieKind.EARTHWORM, 64),
                "Baby Worm R64 holds base 0.29 (CSV: final 0.435, not 0.45)");
        eq(0.30, ZombieRoundStats.movementSpeed(ZombieKind.EARTHWORM, 74),
                "Baby Worm R74 steps to base 0.30");
        eq(0.30, ZombieRoundStats.movementSpeed(ZombieKind.EARTHWORM, 88),
                "Baby Worm R88 holds base 0.30");
        eq(0.31, ZombieRoundStats.movementSpeed(ZombieKind.EARTHWORM, 94),
                "Baby Worm R94 steps to base 0.31");
        eq(0.31, ZombieRoundStats.movementSpeed(ZombieKind.EARTHWORM, 98),
                "Baby Worm R98 holds base 0.31");
        // Vanilla baby modifier (+50% ADD_MULTIPLIED_BASE, Paper config 0.5):
        // final attribute = base x 1.5 — assert the CSV Final_Movement_Speed.
        final int[] babyFinalRounds = {5, 28, 38, 64, 74, 84, 94, 98};
        final double[] babyFinalValues = {0.42, 0.42, 0.435, 0.435, 0.45, 0.45, 0.465, 0.465};
        for (int i = 0; i < babyFinalRounds.length; i++) {
            check(Math.abs(ZombieRoundStats.movementSpeed(ZombieKind.EARTHWORM, babyFinalRounds[i]) * 1.5
                            - babyFinalValues[i]) < 1e-9,
                    "Baby Worm R" + babyFinalRounds[i] + " final speed = base x 1.5 = "
                            + babyFinalValues[i] + " (CSV Final_Movement_Speed)");
        }
        for (final int r : new int[] {5, 7, 12, 14, 15, 16, 19, 23}) {
            eq(0.30, ZombieRoundStats.movementSpeed(ZombieKind.WORM_ZOMBIE, r),
                    "Worm Zombie R" + r + " = 0.30 (table)");
            check(Math.abs(ZombieRoundStats.movementSpeed(ZombieKind.EARTHWORM, r) * 1.5 - 0.42) < 1e-9,
                    "Baby Worm R" + r + " final = 0.42 (table)");
        }
        for (final int r : new int[] {28, 30, 32}) {
            eq(0.31, ZombieRoundStats.movementSpeed(ZombieKind.WORM_ZOMBIE, r),
                    "Worm Zombie R" + r + " = 0.31 (table)");
            check(Math.abs(ZombieRoundStats.movementSpeed(ZombieKind.EARTHWORM, r) * 1.5 - 0.42) < 1e-9,
                    "Baby Worm R" + r + " final = 0.42 (table)");
        }
        for (final int r : new int[] {38, 40, 41, 42}) {
            eq(0.32, ZombieRoundStats.movementSpeed(ZombieKind.WORM_ZOMBIE, r),
                    "Worm Zombie R" + r + " = 0.32 (table)");
            check(Math.abs(ZombieRoundStats.movementSpeed(ZombieKind.EARTHWORM, r) * 1.5 - 0.435) < 1e-9,
                    "Baby Worm R" + r + " final = 0.435 (table)");
        }
        for (final int r : new int[] {64, 68}) {
            eq(0.35, ZombieRoundStats.movementSpeed(ZombieKind.WORM_ZOMBIE, r),
                    "Worm Zombie R" + r + " = 0.35 (table)");
            check(Math.abs(ZombieRoundStats.movementSpeed(ZombieKind.EARTHWORM, r) * 1.5 - 0.435) < 1e-9,
                    "Baby Worm R" + r + " final = 0.435 (CSV)");
        }
        for (final int r : new int[] {74, 78, 84, 88}) {
            eq(0.36, ZombieRoundStats.movementSpeed(ZombieKind.WORM_ZOMBIE, r),
                    "Worm Zombie R" + r + " = 0.36 (table)");
            check(Math.abs(ZombieRoundStats.movementSpeed(ZombieKind.EARTHWORM, r) * 1.5 - 0.45) < 1e-9,
                    "Baby Worm R" + r + " final = 0.45 (CSV)");
        }
        for (final int r : new int[] {94, 98}) {
            eq(0.36, ZombieRoundStats.movementSpeed(ZombieKind.WORM_ZOMBIE, r),
                    "Worm Zombie R" + r + " = 0.36 (table)");
            check(Math.abs(ZombieRoundStats.movementSpeed(ZombieKind.EARTHWORM, r) * 1.5 - 0.465) < 1e-9,
                    "Baby Worm R" + r + " final = 0.465 (table)");
        }

        // Da Bomb: 0.45 -> 0.495; R86 step is [remake].
        eq(0.45, ZombieRoundStats.movementSpeed(ZombieKind.DA_BOMB, 66), "Da Bomb R66 0.45");
        eq(0.45, ZombieRoundStats.movementSpeed(ZombieKind.DA_BOMB, 85), "Da Bomb R85 holds 0.45");
        eq(0.495, ZombieRoundStats.movementSpeed(ZombieKind.DA_BOMB, 86),
                "Da Bomb R86 steps to 0.495 [remake step]");
        eq(0.495, ZombieRoundStats.movementSpeed(ZombieKind.DA_BOMB, 96), "Da Bomb R96 holds 0.495");

        // 2026-12-21 18:30 user-authoritative Iron Golem per-round / per-wave
        // speed table (carry-forward, no interpolation); Chagluglu
        // 0.37→0.38→0.39, Clown 0.35→0.36, Blaze fixed 0.70.
        eq(0.36, ZombieRoundStats.movementSpeed(ZombieKind.IRON_GOLEM, 31, 1, 22),
                "Iron Golem R31 W2 speed 0.36");
        eq(0.35, ZombieRoundStats.movementSpeed(ZombieKind.IRON_GOLEM, 41, 0, 10),
                "Iron Golem R41 W1 speed 0.35");
        eq(0.36, ZombieRoundStats.movementSpeed(ZombieKind.IRON_GOLEM, 41, 1, 21),
                "Iron Golem R41 W2 speed 0.36 (step, no interpolation)");
        eq(0.36, ZombieRoundStats.movementSpeed(ZombieKind.IRON_GOLEM, 46),
                "Iron Golem R46 speed 0.36");
        eq(0.37, ZombieRoundStats.movementSpeed(ZombieKind.IRON_GOLEM, 54),
                "Iron Golem R54 speed 0.37");
        eq(0.37, ZombieRoundStats.movementSpeed(ZombieKind.IRON_GOLEM, 68),
                "Iron Golem R68 speed 0.37");
        eq(0.36, ZombieRoundStats.movementSpeed(ZombieKind.IRON_GOLEM, 45),
                "Iron Golem R45 speed 0.36 (carries R41 W2 row)");
        eq(0.36, ZombieRoundStats.movementSpeed(ZombieKind.IRON_GOLEM, 47, 2, 30),
                "Iron Golem R47 W3 speed 0.36");
        eq(0.36, ZombieRoundStats.movementSpeed(ZombieKind.IRON_GOLEM, 53),
                "Iron Golem R53 speed 0.36");
        eq(0.37, ZombieRoundStats.movementSpeed(ZombieKind.IRON_GOLEM, 55),
                "Iron Golem R55 speed 0.37 (carries R54 row)");
        eq(0.37, ZombieRoundStats.movementSpeed(ZombieKind.IRON_GOLEM, 70),
                "Iron Golem R70 speed 0.37");
        eq(0.37, ZombieRoundStats.movementSpeed(ZombieKind.CHAGLUGLU, 19),
                "Chagluglu R19 speed 0.37");
        eq(0.38, ZombieRoundStats.movementSpeed(ZombieKind.CHAGLUGLU, 40),
                "Chagluglu R40 speed 0.38");
        eq(0.39, ZombieRoundStats.movementSpeed(ZombieKind.CHAGLUGLU, 49),
                "Chagluglu R49 speed 0.39");
        eq(0.35, ZombieRoundStats.movementSpeed(ZombieKind.CLOWN, 13),
                "Clown R13 speed 0.35");
        eq(0.36, ZombieRoundStats.movementSpeed(ZombieKind.CLOWN, 45),
                "Clown R45 speed 0.36");
        eq(0.70, ZombieRoundStats.movementSpeed(ZombieKind.BLAZE, 64),
                "Blaze speed 0.70 (vanilla-like, not stationary)");

        // Every unanchored kind keeps its current ZombieKind base speed.
        final EnumSet<ZombieKind> tabulated = EnumSet.of(ZombieKind.ALIEN, ZombieKind.EYE_HUNTER,
                ZombieKind.PIG_ZOMBIE, ZombieKind.GHAST, ZombieKind.GIANT, ZombieKind.GIANT_IRON,
                ZombieKind.GIANT_DIAMOND, ZombieKind.RAINBOW_GIANT, ZombieKind.THE_OLD_ONE,
                ZombieKind.DA_BOMB, ZombieKind.MEGA_BLOB, ZombieKind.MEGA_MAGMA,
                ZombieKind.WORLD_ENDER, ZombieKind.IRON_GOLEM, ZombieKind.CHAGLUGLU,
                ZombieKind.CLOWN, ZombieKind.BLAZE, ZombieKind.WORM_ZOMBIE);
        for (final ZombieKind kind : ZombieKind.values()) {
            if (tabulated.contains(kind)) {
                continue;
            }
            // Earthworm is not a "keep base speed" kind: its live spawn speed is
            // the explicit per-round Baby Worm table (base 0.28 / 0.29 / 0.30 /
            // 0.31 + vanilla baby boost, asserted above), not
            // ZombieKind.EARTHWORM.movementSpeed() (the legacy 0.465 fallback).
            if (kind == ZombieKind.EARTHWORM) {
                continue;
            }
            eq(kind.movementSpeed(), ZombieRoundStats.movementSpeed(kind, 1),
                    kind.id() + " R1 keeps base speed [remake/pending]");
            eq(kind.movementSpeed(), ZombieRoundStats.movementSpeed(kind, 99, 1, 16),
                    kind.id() + " R99 keeps base speed [remake/pending]");
        }
        for (final ZombieKind kind : tabulated) {
            eq(kind.movementSpeed(), ZombieRoundStats.movementSpeed(kind, 105),
                    kind.id() + " enum default equals late speed anchor");
        }

        // Stationary classification: task-21 removed Blaze (vanilla AI/movement).
        final EnumSet<ZombieKind> stationary = EnumSet.of(ZombieKind.GHAST,
                ZombieKind.MEGA_BLOB, ZombieKind.WORLD_ENDER);
        for (final ZombieKind kind : ZombieKind.values()) {
            eq(stationary.contains(kind), ZombieRoundStats.isStationaryKind(kind),
                    kind.id() + " stationary classification");
        }
    }

    // ------------------------------------ task-36 fire immunity / defense check

    /**
     * Task-21 authoritative Strength tables and derived skill damage
     * (user 2026-12-21 11:05): Chagluglu / Clown Strength anchors, piecewise
     * linear interpolation + boundary clamping, ink/ball damage formulas,
     * Blaze fireball/ground fire numbers and Iron Golem melee/knockback.
     */
    private static void testTask21Rules() {
        // ---- Chagluglu Strength anchors and ink damage ----
        eq(50.0, StrengthRules.chaglugluStrength(19), "Chagluglu Strength R19 = 50");
        eq(80.0, StrengthRules.chaglugluStrength(27), "Chagluglu Strength R27 = 80");
        eq(110.0, StrengthRules.chaglugluStrength(40), "Chagluglu Strength R40 = 110");
        eq(150.0, StrengthRules.chaglugluStrength(49), "Chagluglu Strength R49 = 150");
        eq(65.0, StrengthRules.chaglugluStrength(23),
                "Chagluglu R23 Strength interpolates linearly (50->80 midpoint 65)");
        eq(50.0, StrengthRules.chaglugluStrength(1), "Chagluglu Strength clamps below R19");
        eq(150.0, StrengthRules.chaglugluStrength(105), "Chagluglu Strength clamps above R49");
        eq(3.0 * (1.0 + 50.0 / 35.0), StrengthRules.chaglugluInkDamage(19),
                "Chagluglu ink damage R19 = 3*(1+50/35) = 7.3");
        eq(3.0 * (1.0 + 80.0 / 35.0), StrengthRules.chaglugluInkDamage(27),
                "Chagluglu ink damage R27 = 9.9");
        eq(3.0 * (1.0 + 110.0 / 35.0), StrengthRules.chaglugluInkDamage(40),
                "Chagluglu ink damage R40 = 12.4");
        eq(3.0 * (1.0 + 150.0 / 35.0), StrengthRules.chaglugluInkDamage(49),
                "Chagluglu ink damage R49 = 15.9");
        check(Math.abs(StrengthRules.chaglugluInkDamage(19) - 7.3) < 0.05
                        && Math.abs(StrengthRules.chaglugluInkDamage(49) - 15.9) < 0.05,
                "Chagluglu ink damage rounds to the documented 7.3 / 15.9 HP");
        eq(6_000L, SpecialMobRules.CHAGLUGLU_INK_INTERVAL_MILLIS, "Chagluglu ink CD 6.0 s");
        eq(8.0, SpecialMobRules.CHAGLUGLU_INK_RANGE, "Chagluglu ink range 8.0 blocks");
        check(SpecialMobRules.isInChaglugluInkRange(8.0)
                        && !SpecialMobRules.isInChaglugluInkRange(8.0001)
                        && !SpecialMobRules.isInChaglugluInkRange(-0.1),
                "Chagluglu ink range inclusive at 8.0 and rejects invalid/negative");
        eq(2.0, ZombieRoundStats.defensePoints(ZombieKind.CHAGLUGLU),
                "Chagluglu defence points 2.0");
        check(Math.abs(DamageReductionRules.armorReductionFactor(2.0, 6.0, 0.0) - 0.08) < 1e-9,
                "Chagluglu defence 2 -> 8% flat 1.8 reduction");

        // ---- Clown Strength anchors and juggling-ball damage ----
        eq(10.0, StrengthRules.clownStrength(13), "Clown Strength R13 = 10");
        eq(20.0, StrengthRules.clownStrength(20), "Clown Strength R20 = 20");
        eq(35.0, StrengthRules.clownStrength(29), "Clown Strength R29 = 35");
        eq(45.0, StrengthRules.clownStrength(45), "Clown Strength R45 = 45");
        eq(47.0, StrengthRules.clownStrength(53), "Clown Strength R53 = 47");
        eq(53.0, StrengthRules.clownStrength(69), "Clown Strength R69 = 53");
        eq(56.0, StrengthRules.clownStrength(82), "Clown Strength R82 = 56");
        eq(60.0, StrengthRules.clownStrength(92), "Clown Strength R92 = 60");
        eq(10.0, StrengthRules.clownStrength(1), "Clown Strength clamps below R13");
        eq(60.0, StrengthRules.clownStrength(105), "Clown Strength clamps above R92");
        eq(4.5, StrengthRules.clownBallMaxDamage(13), "Clown ball max damage R13 = 4.5");
        eq(3.0 * (1.0 + 20.0 / 20.0), StrengthRules.clownBallMaxDamage(20),
                "Clown ball max damage R20 = 6.0");
        eq(3.0 * (1.0 + 35.0 / 20.0), StrengthRules.clownBallMaxDamage(29),
                "Clown ball max damage R29 = 8.25");
        eq(10.05, StrengthRules.clownBallMaxDamage(53), "Clown ball max damage R53 = 10.05");
        eq(12.0, StrengthRules.clownBallMaxDamage(92), "Clown ball max damage R92 = 12.0");
        eq(10.05, StrengthRules.clownBallDamage(0.0, 53),
                "Clown ball centre damage = max (10.05 at R53)");
        eq(10.05 * 0.5, StrengthRules.clownBallDamage(1.75, 53),
                "Clown ball linear falloff midpoint = 50% of max");
        eq(10.05 * 0.3, StrengthRules.clownBallDamage(3.5, 53),
                "Clown ball edge damage keeps the 30% floor");
        eq(0.0, StrengthRules.clownBallDamage(3.5001, 53),
                "Clown ball deals 0 just outside the 3.5 radius");
        eq(0.0, StrengthRules.clownBallDamage(-0.1, 53), "Clown ball 0 for negative distance");
        eq(0.0, StrengthRules.clownBallDamage(Double.NaN, 53), "Clown ball 0 for NaN distance");
        check(StrengthRules.clownBallDamage(2.0, 53) > StrengthRules.clownBallDamage(3.0, 53),
                "Clown ball damage decreases with distance");
        eq(3.5, StrengthRules.CLOWN_BALL_RADIUS, "Clown ball radius 3.5");
        eq(3_500L, SpecialMobRules.CLOWN_THROW_INTERVAL_MILLIS, "Clown throw CD 3.5 s");
        eq(500L, SpecialMobRules.CLOWN_THROW_WINDUP_MILLIS, "Clown throw wind-up 0.5 s");
        eq(14.0, SpecialMobRules.CLOWN_THROW_RANGE, "Clown throw range 14.0");
        eq(2.0, SpecialMobRules.CLOWN_THROW_MIN_DISTANCE, "Clown minimum throw distance 2.0");
        eq(20, SpecialMobRules.CLOWN_TNT_FUSE_TICKS,
                "Clown juggling TNT fuse = 1 s (20 ticks)");
        check(SpecialMobRules.isInClownThrowRange(14.0)
                        && !SpecialMobRules.isInClownThrowRange(14.0001),
                "Clown throw range inclusive at 14.0");
        eq(8.0, ZombieRoundStats.defensePoints(ZombieKind.CLOWN),
                "Clown defence points 8.0");
        check(Math.abs(DamageReductionRules.armorReductionFactor(8.0, 6.0, 0.0) - 0.32) < 1e-9,
                "Clown defence 8 -> 32% flat 1.8 reduction");

        // ---- Blaze authoritative fireball / ground fire ----
        eq(250.0, StrengthRules.blazeStrength(), "Blaze fixed Strength 250");
        eq(18.0, StrengthRules.blazeFireballDamage(),
                "Blaze fireball direct hit = 6*(1+250/125) = 18.0");
        eq(18.0, FireballRules.blazeFireballDamage(), "FireballRules exposes the 18.0 direct hit");
        eq(3, FireballRules.BLAZE_VOLLEY_SIZE, "Blaze volley = 3 fireballs");
        eq(300L, FireballRules.BLAZE_SHOT_INTERVAL_MILLIS, "Blaze intra-volley 0.3 s");
        eq(6, FireballRules.BLAZE_SHOT_INTERVAL_TICKS, "Blaze intra-volley 6 ticks");
        eq(5_000L, FireballRules.BLAZE_VOLLEY_INTERVAL_MILLIS, "Blaze volley CD 5.0 s");
        eq(24.0, FireballRules.BLAZE_RANGE, "Blaze range 24.0");
        eq(12.0, FireballRules.BLAZE_SPREAD_DEGREES, "Blaze spread ±12°");
        check(FireballRules.isWithinBlazeSpread(12.0)
                        && FireballRules.isWithinBlazeSpread(-12.0)
                        && !FireballRules.isWithinBlazeSpread(12.0001)
                        && !FireballRules.isWithinBlazeSpread(Double.NaN),
                "Blaze spread helper accepts exactly the ±12° cone");
        eq(-12.0, FireballRules.blazeSpreadYawDegrees(0), "Blaze fan shot 0 = -12°");
        eq(0.0, FireballRules.blazeSpreadYawDegrees(1), "Blaze fan shot 1 = 0°");
        eq(12.0, FireballRules.blazeSpreadYawDegrees(2), "Blaze fan shot 2 = +12°");
        eq(4_000L, FireballRules.BLAZE_GROUND_FIRE_DURATION_MILLIS, "Blaze ground fire lasts 4.0 s");
        eq(500L, FireballRules.BLAZE_GROUND_FIRE_PULSE_MILLIS, "Ground fire pulses every 0.5 s");
        eq(1.0, FireballRules.BLAZE_GROUND_FIRE_DAMAGE, "Ground fire 1.0 HP per 0.5 s = 2.0 HP/s");
        check(FireballRules.isInBlazeGroundFire(1.0)
                        && !FireballRules.isInBlazeGroundFire(1.0001),
                "Ground fire damage footprint is the placed fire block radius");
        check(!ZombieRoundStats.isStationaryKind(ZombieKind.BLAZE),
                "Blaze is not a stationary kind (task-21 vanilla-like behaviour)");
        eq(0.70, ZombieKind.BLAZE.movementSpeed(), "Blaze kind speed 0.70");

        // ---- Iron Golem authoritative per-round / per-wave Strength / melee /
        // knockback (user 2026-12-21 18:30: 18-row carry-forward table, no
        // interpolation, wave-aware). R41 W1 is 0 (melee 1.0), not the W2 120.
        eq(0.0, StrengthRules.ironGolemStrength(20, 1, 15), "Iron Golem R20 W2 Strength 0");
        eq(0.0, StrengthRules.ironGolemStrength(30, -1, -1),
                "Iron Golem R30 W1 Strength 0 (carries R20 W2 row)");
        eq(0.0, StrengthRules.ironGolemStrength(31, -1, -1),
                "Iron Golem R31 W1 Strength 0 (carries R20 W2 row)");
        eq(80.0, StrengthRules.ironGolemStrength(31, 1, 22), "Iron Golem Strength R31 W2 = 80");
        eq(0.0, StrengthRules.ironGolemStrength(41, 0, 10),
                "Iron Golem R41 W1 Strength 0 (melee 1.0)");
        eq(120.0, StrengthRules.ironGolemStrength(41, 1, 21),
                "Iron Golem Strength R41 W2 = 120");
        eq(120.0, StrengthRules.ironGolemStrength(41, 2, 32),
                "Iron Golem Strength R41 W3 = 120 (carries W2 row)");
        eq(150.0, StrengthRules.ironGolemStrength(46, -1, -1), "Iron Golem Strength R46 = 150");
        eq(150.0, StrengthRules.ironGolemStrength(47, 0, 10),
                "Iron Golem R47 W1 Strength 150 (carries R46 row)");
        eq(120.0, StrengthRules.ironGolemStrength(47, 2, 30), "Iron Golem R47 W3 Strength 120");
        eq(150.0, StrengthRules.ironGolemStrength(52, 0, 10),
                "Iron Golem R52 W1 Strength 150 (carries R48 row)");
        eq(120.0, StrengthRules.ironGolemStrength(52, 2, 34), "Iron Golem R52 W3 Strength 120");
        eq(150.0, StrengthRules.ironGolemStrength(53, -1, -1), "Iron Golem Strength R53 = 150");
        eq(200.0, StrengthRules.ironGolemStrength(54, -1, -1), "Iron Golem Strength R54 = 200");
        eq(200.0, StrengthRules.ironGolemStrength(55, -1, -1), "Iron Golem Strength R55 = 200");
        eq(44.0, StrengthRules.ironGolemStrength(68, -1, -1), "Iron Golem Strength R68 = 44");
        eq(44.0, StrengthRules.ironGolemStrength(70, -1, -1), "Iron Golem Strength R70 = 44");
        eq(144.0, StrengthRules.ironGolemStrength(78, -1, -1), "Iron Golem Strength R78 = 144");
        eq(144.0, StrengthRules.ironGolemStrength(100, -1, -1), "Iron Golem Strength R100 = 144");
        eq(0.0, StrengthRules.ironGolemStrength(1, -1, -1),
                "Iron Golem Strength below R20 W2 clamps to the first row (0)");
        eq(144.0, StrengthRules.ironGolemStrength(105, -1, -1),
                "Iron Golem Strength above R100 holds the last row (144)");
        eq(1.0, StrengthRules.ironGolemMeleeDamage(31, 1, 22),
                "Iron Golem melee R31 W2 = max(1.0, 80/100) = 1.0");
        eq(1.0, StrengthRules.ironGolemMeleeDamage(41, 0, 10),
                "Iron Golem melee R41 W1 = max(1.0, 0/100) = 1.0");
        eq(1.2, StrengthRules.ironGolemMeleeDamage(41, 1, 21),
                "Iron Golem melee R41 W2 = 1.2");
        eq(1.2, StrengthRules.ironGolemMeleeDamage(41, 2, 32),
                "Iron Golem melee R41 W3 = 1.2");
        eq(1.5, StrengthRules.ironGolemMeleeDamage(46, -1, -1), "Iron Golem melee R46 = 1.5");
        eq(1.5, StrengthRules.ironGolemMeleeDamage(47, 0, 10), "Iron Golem melee R47 W1 = 1.5");
        eq(1.2, StrengthRules.ironGolemMeleeDamage(47, 2, 30), "Iron Golem melee R47 W3 = 1.2");
        eq(1.5, StrengthRules.ironGolemMeleeDamage(52, 0, 10), "Iron Golem melee R52 W1 = 1.5");
        eq(1.2, StrengthRules.ironGolemMeleeDamage(52, 2, 34), "Iron Golem melee R52 W3 = 1.2");
        eq(1.5, StrengthRules.ironGolemMeleeDamage(53, -1, -1), "Iron Golem melee R53 = 1.5");
        eq(2.0, StrengthRules.ironGolemMeleeDamage(54, -1, -1), "Iron Golem melee R54 = 2.0");
        eq(2.0, StrengthRules.ironGolemMeleeDamage(55, -1, -1), "Iron Golem melee R55 = 2.0");
        eq(1.0, StrengthRules.ironGolemMeleeDamage(68, -1, -1),
                "Iron Golem melee R68 = max(1.0, 0.44) = 1.0");
        eq(1.0, StrengthRules.ironGolemMeleeDamage(70, -1, -1),
                "Iron Golem melee R70 = max(1.0, 0.44) = 1.0");
        eq(1.44, StrengthRules.ironGolemMeleeDamage(78, -1, -1), "Iron Golem melee R78 = 1.44");
        eq(1.44, StrengthRules.ironGolemMeleeDamage(100, -1, -1), "Iron Golem melee R100 = 1.44");
        eq(0.8, StrengthRules.IRON_GOLEM_KNOCKBACK_Y, "Iron Golem Vy 0.8 blocks/tick");
        eq(0.4, StrengthRules.IRON_GOLEM_KNOCKBACK_XZ, "Iron Golem Vxz 0.4 blocks/tick");
        eq(ZombieRoundStats.NO_GIANT_DEFENSE_TABLE,
                ZombieRoundStats.defensePoints(ZombieKind.IRON_GOLEM),
                "Iron Golem has no custom defence table (ATTACK/defence 0.0, no armour gear)");

        // ---- Charged Creeper: no chain reaction (task-21) ----
        eq(4.0, FireballRules.CREEPER_EXPLOSION_RADIUS, "Charged Creeper blast radius stays 4.0");
        eq(18.0, FireballRules.creeperExplosionDamage(0.0),
                "Charged Creeper centre damage stays 18.0 (high damage)");
        eq(6.0, FireballRules.creeperExplosionDamage(4.0),
                "Charged Creeper edge damage stays 6.0");
        check(UfoDropRules.isFixedSpawnKind(ZombieKind.BLAZE)
                        && UfoDropRules.isFixedSpawnKind(ZombieKind.GHAST)
                        && !UfoDropRules.isFixedSpawnKind(ZombieKind.ALIEN),
                "UFO fixed-spawn exclusion covers Ghast/Blaze/Mega kings/R101 boss only");
    }

    /**
     * 2026-12-21 18:30 user-authoritative Iron Golem per-round / per-wave table:
     * 18 rows (Round, Wave, HP, Speed, Strength) with carry-forward lookup and
     * no interpolation. Wave context: 0-based waveIndex wins; when it is -1,
     * waveAtSeconds maps through the round's aa.yml wave offsets; neither means
     * Wave 1. Each row is asserted through StrengthRules (row number, HP,
     * speed, Strength, melee) and the wave-aware ZombieRoundStats.maxHealth /
     * movementSpeed overloads.
     */
    private static void testIronGolemAuthoritativeTable() {
        // Row order = authoritative table order: (round, wave, HP, speed, Strength).
        final int[][] roundsWaves = {
                {20, 2}, {31, 2}, {41, 1}, {41, 2}, {46, 1}, {47, 3}, {48, 1}, {52, 3},
                {53, 1}, {54, 1}, {68, 1}, {70, 1}, {78, 1}, {80, 1}, {88, 1}, {90, 1},
                {98, 1}, {100, 1}
        };
        final double[][] stats = {
                {150.0, 0.35, 0.0}, {175.0, 0.36, 80.0}, {150.0, 0.35, 0.0}, {200.0, 0.36, 120.0},
                {250.0, 0.36, 150.0}, {200.0, 0.36, 120.0}, {250.0, 0.36, 150.0}, {200.0, 0.36, 120.0},
                {250.0, 0.36, 150.0}, {300.0, 0.37, 200.0}, {400.0, 0.37, 44.0}, {400.0, 0.37, 44.0},
                {400.0, 0.37, 144.0}, {400.0, 0.37, 144.0}, {400.0, 0.37, 144.0}, {400.0, 0.37, 144.0},
                {400.0, 0.37, 144.0}, {400.0, 0.37, 144.0}
        };
        eq(18, roundsWaves.length, "Iron Golem authoritative table has 18 rows");
        eq(roundsWaves.length, stats.length, "Iron Golem table columns align");
        for (int i = 0; i < roundsWaves.length; i++) {
            final int round = roundsWaves[i][0];
            // 1+ rows are stored as Wave 1 → waveIndex 0.
            final int waveIndex = roundsWaves[i][1] - 1;
            final String label = "Iron Golem row " + (i + 1) + " (R" + round + " W"
                    + roundsWaves[i][1] + ")";
            golemRow(label, round, waveIndex, -1, i + 1,
                    stats[i][0], stats[i][1], stats[i][2]);
        }

        // Carry-forward between rows: unlisted rounds / waves hold the previous
        // row's values (no interpolation). Fields: round, waveIndex, waveAtSeconds,
        // expected row #, HP, speed, Strength.
        final double[][] carry = {
                {32, 1, 21, 2, 175.0, 0.36, 80.0},    // R32 W2 → R31 W2
                {34, 2, -1, 2, 175.0, 0.36, 80.0},    // R34 W3 → R31 W2
                {42, 0, -1, 4, 200.0, 0.36, 120.0},   // R42 W1 → R41 W2
                {45, 1, -1, 4, 200.0, 0.36, 120.0},   // R45 W2 → R41 W2
                {47, 0, 10, 5, 250.0, 0.36, 150.0},   // R47 W1 → R46
                {47, 1, 20, 5, 250.0, 0.36, 150.0},   // R47 W2 → R46
                {55, 0, -1, 10, 300.0, 0.37, 200.0},  // R55 W1 → R54
                {56, 2, -1, 10, 300.0, 0.37, 200.0},  // R56 W3 → R54
                {58, 2, -1, 10, 300.0, 0.37, 200.0},  // R58 W3 → R54
                {70, 1, -1, 12, 400.0, 0.37, 44.0},   // R70 W2 → R70 (own row, same values as R68)
                {88, 1, -1, 15, 400.0, 0.37, 144.0},  // R88 W2 → R88 (own row)
                {98, 4, -1, 17, 400.0, 0.37, 144.0},  // R98 W5 → R98 (own row)
                {1, -1, -1, 1, 150.0, 0.35, 0.0},     // below first row → row 1
                {105, -1, -1, 18, 400.0, 0.37, 144.0} // above last row → row 18
        };
        for (final double[] c : carry) {
            golemRow("Iron Golem carry-forward R" + (int) c[0] + " w" + (int) c[1]
                            + " @" + (int) c[2] + "s",
                    (int) c[0], (int) c[1], (int) c[2], (int) c[3],
                    c[4], c[5], c[6]);
        }

        // waveAtSeconds fallback (waveIndex < 0) using each round's aa.yml wave
        // offsets: R20 10/15/21/26/31/36, R31 22/34, R41 10/21/32, R47 10/20/30,
        // R52 10/22/34.
        golemRow("R41 fallback @10s", 41, -1, 10, 3, 150.0, 0.35, 0.0);
        golemRow("R41 fallback @21s", 41, -1, 21, 4, 200.0, 0.36, 120.0);
        golemRow("R41 fallback @32s", 41, -1, 32, 4, 200.0, 0.36, 120.0);
        golemRow("R47 fallback @30s", 47, -1, 30, 6, 200.0, 0.36, 120.0);
        golemRow("R52 fallback @34s", 52, -1, 34, 8, 200.0, 0.36, 120.0);
        golemRow("R31 fallback @34s", 31, -1, 34, 2, 175.0, 0.36, 80.0);
        golemRow("R20 fallback @15s", 20, -1, 15, 1, 150.0, 0.35, 0.0);
        golemRow("R20 fallback @36s", 20, -1, 36, 1, 150.0, 0.35, 0.0);
        // A real waveIndex wins over waveAtSeconds.
        golemRow("R41 waveIndex 0 wins over @32s", 41, 0, 32, 3, 150.0, 0.35, 0.0);
        // No wave context at all → Wave 1.
        golemRow("R41 no wave context → Wave 1", 41, -1, -1, 3, 150.0, 0.35, 0.0);
        golemRow("R31 no wave context → Wave 1", 31, -1, -1, 1, 150.0, 0.35, 0.0);
        golemRow("R47 no wave context → Wave 1", 47, -1, -1, 5, 250.0, 0.36, 150.0);
        golemRow("R52 no wave context → Wave 1", 52, -1, -1, 7, 250.0, 0.36, 150.0);

        // The 2-arg StrengthRules / ZombieRoundStats helpers are Wave 1.
        for (final int round : new int[] {20, 31, 41, 46, 47, 48, 52, 53, 54, 68, 70, 78, 100}) {
            eq(StrengthRules.ironGolemHealth(round, -1, -1), StrengthRules.ironGolemHealth(round),
                    "ironGolemHealth(" + round + ") == Wave 1");
            eq(StrengthRules.ironGolemSpeed(round, -1, -1), StrengthRules.ironGolemSpeed(round),
                    "ironGolemSpeed(" + round + ") == Wave 1");
            eq(StrengthRules.ironGolemHealth(round, -1, -1),
                    ZombieRoundStats.maxHealth(ZombieKind.IRON_GOLEM, round),
                    "ZombieRoundStats.maxHealth(2-arg) R" + round + " == Wave 1");
        }

        // Other kinds ignore the wave parameters: 4-arg == 2-arg.
        for (final ZombieKind kind : new ZombieKind[] {ZombieKind.ALIEN, ZombieKind.PIG_ZOMBIE,
                ZombieKind.CLOWN, ZombieKind.CHAGLUGLU, ZombieKind.BLAZE, ZombieKind.GIANT,
                ZombieKind.THE_OLD_ONE}) {
            eq(ZombieRoundStats.maxHealth(kind, 45), ZombieRoundStats.maxHealth(kind, 45, 2, 30),
                    kind.id() + " maxHealth ignores wave context");
            eq(ZombieRoundStats.movementSpeed(kind, 45),
                    ZombieRoundStats.movementSpeed(kind, 45, 2, 30),
                    kind.id() + " movementSpeed ignores wave context (R45)");
        }
    }

    /**
     * Asserts one Iron Golem (round, wave context) lookup against the expected
     * authoritative row: row number, HP, speed, Strength, melee damage and the
     * wave-aware ZombieRoundStats.maxHealth / movementSpeed results.
     */
    private static void golemRow(final String label, final int round, final int waveIndex,
                                 final int waveAtSeconds, final int row, final double hp,
                                 final double speed, final double strength) {
        eq(row, StrengthRules.ironGolemRow(round, waveIndex, waveAtSeconds),
                label + ": effective row #" + row);
        eq(hp, StrengthRules.ironGolemHealth(round, waveIndex, waveAtSeconds), label + ": HP " + hp);
        eq(speed, StrengthRules.ironGolemSpeed(round, waveIndex, waveAtSeconds),
                label + ": speed " + speed);
        eq(strength, StrengthRules.ironGolemStrength(round, waveIndex, waveAtSeconds),
                label + ": Strength " + strength);
        eq(Math.max(1.0, strength / 100.0),
                StrengthRules.ironGolemMeleeDamage(round, waveIndex, waveAtSeconds),
                label + ": melee max(1.0, Strength/100)");
        eq(hp, ZombieRoundStats.maxHealth(ZombieKind.IRON_GOLEM, round, waveIndex, waveAtSeconds),
                label + ": ZombieRoundStats.maxHealth (4-arg)");
        eq(speed, ZombieRoundStats.movementSpeed(ZombieKind.IRON_GOLEM, round, waveIndex,
                        waveAtSeconds),
                label + ": ZombieRoundStats.movementSpeed");
    }

    /**
     * 2026-12-20 task-36: Pig Zombie + ordinary Magma Blob fire immunity
     * classification; ordinary Magma Blob defense 3–30 mapped through the flat
     * 1.8 armor rule; Molten Zombie existing attack/HP anchors confirmed.
     * Mega Magma's defense table belongs to task-40 and is deliberately not
     * reimplemented here.
     */
    private static void testTask36Rules() {
        check(ZombieRoundStats.isFireImmune(ZombieKind.PIG_ZOMBIE),
                "Pig Zombie is permanently fire-immune");
        check(ZombieRoundStats.isFireImmune(ZombieKind.MAGMA_BLOB),
                "ordinary Magma Blob kind is fire-immune (covers fixed Magma Cube and chain children sharing this kind)");
        check(!ZombieRoundStats.isFireImmune(ZombieKind.ALIEN), "Alien is not fire-immune");
        check(!ZombieRoundStats.isFireImmune(ZombieKind.BLOB), "Slime Blob is not fire-immune");
        check(!ZombieRoundStats.isFireImmune(ZombieKind.MEGA_BLOB), "Mega Blob is not fire-immune");
        check(!ZombieRoundStats.isFireImmune(ZombieKind.MEGA_MAGMA),
                "MEGA_MAGMA king is outside task-36's ordinary Magma scope");
        check(!ZombieRoundStats.isFireImmune(null), "null kind is not fire-immune");
        for (final ZombieKind kind : ZombieKind.values()) {
            eq(kind == ZombieKind.PIG_ZOMBIE || kind == ZombieKind.MAGMA_BLOB,
                    ZombieRoundStats.isFireImmune(kind),
                    kind.id() + " fire-immunity classification");
        }

        // Ordinary Magma Blob defense 3–30 per growth Size (task-37 apply /
        // task-36 authority): Slime stays 0; Magma = 3 + 3×Size.
        for (final ZombieKind kind : new ZombieKind[] {ZombieKind.BLOB, ZombieKind.MAGMA_BLOB}) {
            final int cap = CubeSplitRules.maxGrowthSize(kind);
            double prevDefense = -1.0;
            double prevFactor = -1.0;
            for (int size = 0; size <= cap; size++) {
                final double defense = CubeSplitRules.growthDefensePoints(kind, size);
                final double factor = DamageReductionRules.armorReductionFactor(defense, 6.0, 0.0);
                if (kind == ZombieKind.BLOB) {
                    eq(0.0, defense, "Slime Size " + size + " defense 0");
                    eq(0.0, factor, "Slime Size " + size + " takes no flat armor reduction");
                } else {
                    eq(3.0 + 3.0 * size, defense, "Magma Size " + size + " defense = 3 + 3×Size");
                    check(defense > prevDefense, "Magma Size " + size + " defense rises");
                    check(factor >= prevFactor, "Magma Size " + size + " armor factor non-decreasing");
                }
                prevDefense = defense;
                prevFactor = factor;
            }
        }
        check(Math.abs(DamageReductionRules.armorReductionFactor(
                CubeSplitRules.growthDefensePoints(ZombieKind.MAGMA_BLOB, 0), 6.0, 0.0) - 0.12) < 1e-9,
                "ordinary Magma Size 0 defense 3 -> 12% flat reduction");
        check(Math.abs(DamageReductionRules.armorReductionFactor(
                CubeSplitRules.growthDefensePoints(ZombieKind.MAGMA_BLOB, 5), 6.0, 0.0) - 0.72) < 1e-9,
                "ordinary Magma Size 5 defense 18 -> 72% flat reduction");
        check(Math.abs(DamageReductionRules.armorReductionFactor(
                CubeSplitRules.growthDefensePoints(ZombieKind.MAGMA_BLOB, 6), 6.0, 0.0) - 0.80) < 1e-9,
                "ordinary Magma Size 6 defense 21 -> capped 80% flat reduction");
        check(Math.abs(DamageReductionRules.armorReductionFactor(
                CubeSplitRules.growthDefensePoints(ZombieKind.MAGMA_BLOB, 9), 6.0, 0.0) - 0.80) < 1e-9,
                "ordinary Magma Size 9 defense 30 -> capped 80% flat reduction");
        check(Math.abs(DamageReductionRules.applyArmor(
                CubeSplitRules.growthDefensePoints(ZombieKind.MAGMA_BLOB, 9), 10.0, 0.0) - 2.0) < 1e-9,
                "ordinary Magma Size 9: 10 raw -> 2.0 after flat 80% armor");

        // Molten Zombie existing implementation verification: xAlign attack/HP
        // anchors stay untouched; its 3 fixed Magma Cubes are task-37 sibling
        // behavior covered by M5/SpecialMobRulesSelfTest.
        eq(3.0, ZombieKind.MOLTEN_ZOMBIE.attackDamage(), "Molten Zombie attack stays xAlign 3.0");
        eq(120.0, ZombieRoundStats.maxHealth(ZombieKind.MOLTEN_ZOMBIE, 65), "Molten Zombie R65 HP 120");
        eq(160.0, ZombieRoundStats.maxHealth(ZombieKind.MOLTEN_ZOMBIE, 95), "Molten Zombie R95 HP 160");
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

    // ------------------------------------- R101-R105 endgame rules (G-01)

    /**
     * 2026-12-20 endgame gap G-01: {@link EndgameRules} constants + helpers,
     * the bundled R101-R105 table entries and the pure-state R102 ammo
     * refill ({@link GameSession#refillAllAmmoForEndgame()}).
     */
    private static void testEndgameRules() throws Exception {
        // ---- R101 World Ender constants ----
        eq(5_000L, EndgameRules.WORLD_ENDER_WIPE_DELAY_MILLIS, "World Ender wipe delay 5.0 s (archived)");
        eq(100L, EndgameRules.WORLD_ENDER_WIPE_DELAY_TICKS, "5.0 s = 100 server ticks");
        eq(EndgameRules.WORLD_ENDER_WIPE_DELAY_MILLIS, EndgameRules.WORLD_ENDER_WIPE_DELAY_TICKS * 50L,
                "wipe ticks * 50 ms == wipe millis");
        eq(500.0, EndgameRules.WORLD_ENDER_HEALTH, "World Ender HP 500 (archived)");
        eq(ZombieKind.WORLD_ENDER.maxHealth(), EndgameRules.WORLD_ENDER_HEALTH,
                "EndgameRules HP matches ZombieKind.WORLD_ENDER");
        eq(20.0, EndgameRules.WORLD_ENDER_ARMOR, "World Ender 20 armour (archived NamuWiki cross-check)");
        eq("World Ender", EndgameRules.WORLD_ENDER_NAME, "World Ender display / killer name");
        eq(ZombieKind.WORLD_ENDER.displayName(), EndgameRules.WORLD_ENDER_NAME,
                "killer name matches the kind display name");
        eq(0.5, EndgameRules.WORLD_ENDER_SPAWN_X, "World Ender spawn x = 0.5 (midfield plaza centre) [remake]");
        eq(72.0, EndgameRules.WORLD_ENDER_SPAWN_Y, "World Ender spawn y = 72 (on the y71 sea_lantern / y72 carpet) [remake]");
        eq(12.5, EndgameRules.WORLD_ENDER_SPAWN_Z, "World Ender spawn z = 12.5 (Mid) [remake]");
        eq(180.0, (double) EndgameRules.WORLD_ENDER_SPAWN_YAW, "World Ender faces north toward the player spawn");
        check(Math.abs(EndgameRules.WORLD_ENDER_SPAWN_X) <= 2.0
                        && Math.abs(EndgameRules.WORLD_ENDER_SPAWN_Z - 12.0) <= 2.0,
                "spawn point is the midfield Mid plaza (near 0,12), not a window point");
        check(!EndgameRules.WORLD_ENDER_SPAWN_SUBTITLE.isBlank(), "World Ender spawn subtitle is set");
        check(!EndgameRules.WORLD_ENDER_WIPE_SUBTITLE.isBlank(), "World Ender wipe subtitle is set");
        check(!EndgameRules.WORLD_ENDER_WIPE_BROADCAST.isBlank(), "World Ender wipe broadcast line is set");

        // ---- R102-R105 paper Old One ----
        eq(102, EndgameRules.PAPER_OLD_ONE_FIRST_ROUND, "first paper Old One round is R102");
        eq(105, EndgameRules.FINAL_ROUND, "final round is R105");
        check(!EndgameRules.isPaperOldOneRound(101), "R101 is the World Ender, not a paper Old One");
        check(!EndgameRules.isPaperOldOneRound(60), "R60's Old One is the normal 250 HP kind");
        for (int r = 102; r <= 105; r++) {
            check(EndgameRules.isPaperOldOneRound(r), "R" + r + " is a paper Old One round");
        }
        check(!EndgameRules.isPaperOldOneRound(106), "R106 is past the end (not paper)");
        check(!EndgameRules.isPaperOldOneRound(0) && !EndgameRules.isPaperOldOneRound(-1),
                "non-positive rounds are not paper Old One rounds");
        eq(900.0, EndgameRules.PAPER_OLD_ONE_HEALTH, "paper Old One 900 HP (archived)");
        check(EndgameRules.PAPER_OLD_ONE_HEALTH > ZombieKind.THE_OLD_ONE.maxHealth(),
                "paper Old One is tankier than the normal 250 HP Old One");
        check(EndgameRules.PAPER_OLD_ONE_ATTACK >= 0.0 && EndgameRules.PAPER_OLD_ONE_ATTACK <= 1.0,
                "paper Old One attack is about 0-1 [remake]");
        check(EndgameRules.PAPER_OLD_ONE_ATTACK < ZombieKind.THE_OLD_ONE.attackDamage(),
                "paper Old One hits softer than the normal 3.0 Old One");
        eq("paper", EndgameRules.PAPER_OLD_ONE_HELD_ITEM, "paper Old One main-hand item id is paper");

        // ---- R102 ammo refill + R105 victory strings ----
        eq(102, EndgameRules.AMMO_REFILL_ROUND, "R102 is the ammo refill round");
        check(EndgameRules.isAmmoRefillRound(102), "isAmmoRefillRound(102)");
        check(!EndgameRules.isAmmoRefillRound(101) && !EndgameRules.isAmmoRefillRound(103)
                        && !EndgameRules.isAmmoRefillRound(104) && !EndgameRules.isAmmoRefillRound(105),
                "R101/R103/R104/R105 are not ammo refill rounds");
        eq("Ammo refilled!", EndgameRules.AMMO_REFILL_MESSAGE, "R102 ammo refill chat line [remake]");
        eq("You Win!", EndgameRules.VICTORY_TITLE, "R105 victory title You Win! (archived)");
        // 2026-12-21 20:1x user: victory subtitle is "&7You made it to Round 105!".
        eq("You made it to Round 105!", EndgameRules.victorySubtitle(105),
                "R105 victory subtitle = You made it to Round 105!");
        eq("You made it to Round 60!", EndgameRules.victorySubtitle(60), "victory subtitle is dynamic");
        eq("You made it to Round 105!", EndgameRules.victorySubtitle(105, "en"),
                "localised victory subtitle (en) matches the user text");
        eq("你打到了第 105 回合！", EndgameRules.victorySubtitle(105, "zh"),
                "localised victory subtitle (zh)");
        // All settlement titles stay 4 s; game-over/victory phase outlasts the
        // Ender Dragon death sound (~7.5 s), both outcomes play it.
        eq(4_000L, EndgameRules.SETTLEMENT_TITLE_STAY_MILLIS,
                "settlement title (game over + victory) stays 4 s");
        eq(150, EndgameRules.ENDER_DRAGON_DEATH_SOUND_TICKS,
                "Ender Dragon death sound ~7.5 s = 150 ticks [remake]");
        check(EndgameRules.SETTLEMENT_TITLE_STAY_MILLIS > 0L
                        && EndgameRules.ENDER_DRAGON_DEATH_SOUND_TICKS * 50L > 3_000L,
                "settlement hold (4 s) and dragon sound (7.5 s) are both longer than the old 3 s delay");
        check(EndgameRules.isFinalRound(105), "R105 is the final round");
        check(!EndgameRules.isFinalRound(104), "R104 is not the final round");

        // ---- wipe countdown helpers ----
        eq("5.0s", EndgameRules.wipeCountdownLabel(5_000L), "countdown label starts at 5.0s");
        eq("4.2s", EndgameRules.wipeCountdownLabel(4_200L), "countdown label 4.2s");
        eq("0.1s", EndgameRules.wipeCountdownLabel(100L), "countdown label 0.1s");
        eq("0.0s", EndgameRules.wipeCountdownLabel(0L), "countdown label 0.0s at the deadline");
        eq("0.0s", EndgameRules.wipeCountdownLabel(-250L), "negative remaining clamps to 0.0s");
        eq(2_500L, EndgameRules.remainingWipeMillis(10_000L, 7_500L), "remaining wipe millis 2500");
        eq(0L, EndgameRules.remainingWipeMillis(10_000L, 10_000L), "remaining wipe millis 0 at the deadline");
        eq(0L, EndgameRules.remainingWipeMillis(10_000L, 11_000L), "remaining wipe millis never negative");
        eq(0L, EndgameRules.remainingWipeMillis(0L, 500L), "no wipe deadline -> 0");
        check(!EndgameRules.isWipeDue(10_000L, 9_999L), "wipe not due 1 ms before the deadline");
        check(EndgameRules.isWipeDue(10_000L, 10_000L), "wipe due exactly at the deadline");
        check(EndgameRules.isWipeDue(10_000L, 10_001L), "wipe due after the deadline");
        check(!EndgameRules.isWipeDue(0L, 999_999L), "no deadline never wipes");

        // ---- bundled aa.yml R101-R105 structure (world_ender:1; the_old_one:1 x4) ----
        final Path aaPath = Path.of("plugin", "src", "main", "resources", "maps", "aa.yml");
        final MapDefinition map;
        try (var in = Files.newInputStream(aaPath)) {
            map = MapLoader.load(in);
        }
        final RoundDefinition r101 = map.round(101).orElseThrow();
        eq(1, r101.totalZombies(), "R101 has exactly 1 zombie");
        eq(1, r101.waveCount(), "R101 has a single wave");
        eq(1, countKind(r101, ZombieKind.WORLD_ENDER), "R101 spawns exactly 1 World Ender");
        eq(0, countKind(r101, ZombieKind.THE_OLD_ONE), "R101 has no Old One");
        for (int r = 102; r <= 105; r++) {
            final RoundDefinition rr = map.round(r).orElseThrow();
            eq(1, rr.totalZombies(), "R" + r + " has exactly 1 zombie");
            eq(1, countKind(rr, ZombieKind.THE_OLD_ONE), "R" + r + " spawns exactly 1 Old One (paper variant)");
            eq(0, countKind(rr, ZombieKind.WORLD_ENDER), "R" + r + " has no World Ender");
        }

        // ---- GameSession.refillAllAmmoForEndgame (R102 reward, pure state) ----
        final GamePlayer alice = new GamePlayer(new UUID(0L, 101L), "Alice");
        final GamePlayer bob = new GamePlayer(new UUID(0L, 102L), "Bob");
        final GameSession refill = new GameSession("aa", List.of(alice, bob));
        eq(WeaponState.FireResult.FIRED, alice.getPistol().tryFire(0L), "Alice fires her pistol once");
        eq(WeaponType.PISTOL.getMagazineSize() - 1, alice.getPistol().getAmmoInMagazine(),
                "pistol magazine 10 -> 9");
        eq(WeaponState.FireResult.FIRED, bob.getShotgun().tryFire(0L), "Bob fires his shotgun once");
        eq(WeaponType.SHOTGUN.getMagazineSize() - 1, bob.getShotgun().getAmmoInMagazine(),
                "shotgun magazine 5 -> 4");
        eq(0, refill.refillAllAmmoForEndgame(), "COUNTDOWN refuses the ammo refill (returns 0)");
        eq(WeaponType.PISTOL.getMagazineSize() - 1, alice.getPistol().getAmmoInMagazine(),
                "refused refill leaves Alice's magazine at 9");
        check(refill.markRunning(), "refill session enters RUNNING");
        check(refill.beginRound(102, 1), "refill session begins round 102");
        check(refill.markPlayerDowned(bob.getUuid()).justDowned(), "Bob is downed before the refill");
        eq(2, refill.refillAllAmmoForEndgame(), "RUNNING refill refills both participants (including downed Bob)");
        eq(WeaponType.PISTOL.getMagazineSize(), alice.getPistol().getAmmoInMagazine(),
                "Alice's pistol magazine is full again");
        eq(WeaponType.PISTOL.getReserveAmmo(), alice.getPistol().getReserveAmmo(),
                "Alice's pistol reserve is full again");
        eq(WeaponType.SHOTGUN.getMagazineSize(), bob.getShotgun().getAmmoInMagazine(),
                "Bob's shotgun magazine is full again (downed teammate)");
        eq(WeaponType.SHOTGUN.getReserveAmmo(), bob.getShotgun().getReserveAmmo(),
                "Bob's shotgun reserve is full again");
        check(alice.getKnife().isInfiniteAmmo(), "knife stays the infinite-ammo melee weapon");
        eq(0L, alice.getGold(), "refill gives no gold to Alice");
        eq(0L, bob.getGold(), "refill gives no gold to Bob");
        eq(2, refill.refillAllAmmoForEndgame(), "second refill is idempotent (returns 2, still full)");
        eq(WeaponType.PISTOL.getMagazineSize(), alice.getPistol().getAmmoInMagazine(),
                "pistol stays full after the second refill");
        check(refill.markGameOver(false), "refill test session goes to GAME_OVER");
        eq(0, refill.refillAllAmmoForEndgame(), "GAME_OVER refuses the ammo refill (returns 0)");
    }

    /**
     * 2026-12-20 16:0x: Space Blaster / Mini Space Blaster hit-scan bullet
     * (SpaceBlasterRules) — one high-damage shot every 4.5 s, 0° spread,
     * 16 block range; the Rainbow Zombie's RangedVolleyRules numbers are
     * pinned unchanged next to it.
     */
    private static void testSpaceBlasterRules() {
        check(SpaceBlasterRules.isSpaceBlaster(ZombieKind.SPACE_BLASTER),
                "space blaster rules: SPACE_BLASTER uses the bullet");
        check(SpaceBlasterRules.isSpaceBlaster(ZombieKind.MINI_SPACE_BLASTER),
                "space blaster rules: MINI_SPACE_BLASTER uses the bullet");
        check(!SpaceBlasterRules.isSpaceBlaster(ZombieKind.RAINBOW_ZOMBIE)
                        && !SpaceBlasterRules.isSpaceBlaster(ZombieKind.ALIEN),
                "space blaster rules: Rainbow / Alien are not Space Blasters");
        eq(8.0, SpaceBlasterRules.shotDamage(ZombieKind.SPACE_BLASTER),
                "space blaster rules: regular bullet damage 8.0 [remake]");
        eq(10.0, SpaceBlasterRules.shotDamage(ZombieKind.MINI_SPACE_BLASTER),
                "space blaster rules: mini bullet damage 10.0 [remake]");
        eq(0.0, SpaceBlasterRules.shotDamage(ZombieKind.RAINBOW_ZOMBIE),
                "space blaster rules: Rainbow does not use the Space Blaster damage");
        check(SpaceBlasterRules.SPACE_BLASTER_DAMAGE >= 6.0
                        && SpaceBlasterRules.SPACE_BLASTER_DAMAGE <= 8.0,
                "space blaster rules: regular damage inside the suggested 6.0-8.0 range");
        check(SpaceBlasterRules.SPACE_BLASTER_DAMAGE > RangedVolleyRules.SHOT_DAMAGE,
                "space blaster rules: single hit is higher than Rainbow's 3.0 bolt");
        check(SpaceBlasterRules.MINI_SPACE_BLASTER_DAMAGE > SpaceBlasterRules.SPACE_BLASTER_DAMAGE,
                "space blaster rules: mini hits harder than regular");
        check(SpaceBlasterRules.MINI_SPACE_BLASTER_DAMAGE < 20.0
                        && SpaceBlasterRules.SPACE_BLASTER_DAMAGE < 20.0,
                "space blaster rules: neither bullet one-shots a full-health 20 HP player");
        eq(4_500L, SpaceBlasterRules.VOLLEY_INTERVAL_MILLIS, "space blaster rules: 4.5 s between shots [remake]");
        eq(1L, (long) SpaceBlasterRules.VOLLEY_SIZE, "space blaster rules: one bullet per volley [remake]");
        eq(0L, (long) SpaceBlasterRules.SHOT_INTERVAL_TICKS, "space blaster rules: single shot, no intra-volley delay");
        eq(0L, (long) SpaceBlasterRules.shotDelayTicks(0), "space blaster rules: first shot delay 0");
        eq(4_500L, SpaceBlasterRules.nextVolleyAt(0L), "space blaster rules: nextVolleyAt(0) = 4500");
        check(SpaceBlasterRules.ready(1_000L, 1_000L) && !SpaceBlasterRules.ready(1_000L, 999L),
                "space blaster rules: ready() at the deadline, not before");
        eq(0.0, SpaceBlasterRules.SPREAD_DEGREES, "space blaster rules: 0 deg spread [remake, source 100% hit rate]");
        eq(16.0, SpaceBlasterRules.MAX_TARGET_DISTANCE, "space blaster rules: 16 block range [remake]");
        check(SpaceBlasterRules.MAX_TARGET_DISTANCE > RangedVolleyRules.MAX_TARGET_DISTANCE,
                "space blaster rules: out-ranges the Rainbow volley (16 > 12)");
        check(SpaceBlasterRules.inRange(256.0) && !SpaceBlasterRules.inRange(256.0001)
                        && !SpaceBlasterRules.inRange(-0.1) && !SpaceBlasterRules.inRange(Double.NaN),
                "space blaster rules: inRange bounds (256 sq = 16 blocks)");
        // Rainbow Zombie's volley numbers must stay exactly as they were.
        eq(5_000L, RangedVolleyRules.VOLLEY_INTERVAL_MILLIS, "space blaster rules: Rainbow interval stays 5.0 s");
        eq(3L, (long) RangedVolleyRules.VOLLEY_SIZE, "space blaster rules: Rainbow stays 3 bolts");
        eq(4L, (long) RangedVolleyRules.SHOT_INTERVAL_TICKS, "space blaster rules: Rainbow stays 4 ticks apart");
        eq(3.0, RangedVolleyRules.SHOT_DAMAGE, "space blaster rules: Rainbow bolt stays 3.0 damage");
        eq(2.0, RangedVolleyRules.SPREAD_DEGREES, "space blaster rules: Rainbow spread stays 2 deg");
        eq(12.0, RangedVolleyRules.MAX_TARGET_DISTANCE, "space blaster rules: Rainbow range stays 12 blocks");
    }

    /**
     * Task-35: Eye Hunter active bow rules in RangedVolleyRules, from the real
     * 1.8 EntityAIArrowAttack source: 15-block range, 20-tick continuous sight,
     * 20..60 tick distance-scaled cooldown, charge factor
     * clamp(distance/15, 0.1, 1.0), vanilla 1.8 skeleton arrow base damage
     * 2.0 * charge and launch speed 1.6. The server resolves the actual arrow
     * hit and the existing flat armor formula applies normally; there is NO
     * special diamond/netherite reduction and no player-description target.
     */
    private static void testTask35RangedRules() {
        eq(15.0, RangedVolleyRules.EYE_HUNTER_RANGE, "eye hunter: 15 block bow range");
        eq(20L, (long) RangedVolleyRules.EYE_HUNTER_SEE_TICKS, "eye hunter: 1 s (20 ticks) continuous sight before shooting");
        eq(20L, (long) RangedVolleyRules.EYE_HUNTER_MIN_COOLDOWN_TICKS, "eye hunter: minimum 20-tick cooldown");
        eq(60L, (long) RangedVolleyRules.EYE_HUNTER_MAX_COOLDOWN_TICKS, "eye hunter: maximum 60-tick cooldown");
        eq(2.0, RangedVolleyRules.EYE_HUNTER_ARROW_DAMAGE,
                "eye hunter: vanilla 1.8 skeleton base arrow damage multiplier 2.0");
        eq(1.6, RangedVolleyRules.EYE_HUNTER_ARROW_SPEED,
                "eye hunter: vanilla 1.8 skeleton arrow launch speed 1.6");
        eq(0.05, RangedVolleyRules.EYE_HUNTER_ARROW_GRAVITY,
                "vanilla arrow gravity 0.05/tick (geometry only)");
        check(Math.abs(RangedVolleyRules.eyeHunterArrowBaseDamage() - 2.0) < 1.0E-9,
                "eye hunter: full-charge Arrow#setDamage = vanilla 2.0 * 1.0 = 2.0");
        check(Math.abs(RangedVolleyRules.eyeHunterArrowBaseDamage(7.5) - 1.0) < 1.0E-9,
                "eye hunter: half-range charge 0.5 -> base damage 2.0 * 0.5 = 1.0");
        check(Math.abs(RangedVolleyRules.eyeHunterArrowBaseDamage(0.0) - 0.2) < 1.0E-9,
                "eye hunter: point-blank minimum charge 0.1 -> base damage 2.0 * 0.1 = 0.2");
        check(RangedVolleyRules.eyeHunterArrowBaseDamage(3.75)
                        < RangedVolleyRules.eyeHunterArrowBaseDamage(7.5)
                        && RangedVolleyRules.eyeHunterArrowBaseDamage(7.5)
                        < RangedVolleyRules.eyeHunterArrowBaseDamage(15.0),
                "eye hunter: vanilla 1.8 charge scaling grows with distance");
        check(RangedVolleyRules.eyeHunterInRange(0.0)
                        && RangedVolleyRules.eyeHunterInRange(225.0)
                        && !RangedVolleyRules.eyeHunterInRange(225.0001)
                        && !RangedVolleyRules.eyeHunterInRange(-0.1)
                        && !RangedVolleyRules.eyeHunterInRange(Double.NaN),
                "eye hunter: inRange is inclusive at 15 blocks (225 sq) and rejects invalid distances");
        eq(20L, (long) RangedVolleyRules.eyeHunterCooldownTicks(0.0), "eye hunter: cooldown 20 ticks at point blank");
        eq(30L, (long) RangedVolleyRules.eyeHunterCooldownTicks(3.75), "eye hunter: cooldown linear (quarter range = 30 ticks)");
        eq(40L, (long) RangedVolleyRules.eyeHunterCooldownTicks(7.5), "eye hunter: cooldown 40 ticks at half range");
        eq(60L, (long) RangedVolleyRules.eyeHunterCooldownTicks(15.0), "eye hunter: cooldown 60 ticks at 15 blocks");
        eq(60L, (long) RangedVolleyRules.eyeHunterCooldownTicks(99.0), "eye hunter: cooldown clamps above range");
        eq(20L, (long) RangedVolleyRules.eyeHunterCooldownTicks(-5.0), "eye hunter: cooldown clamps below zero");
        eq(20L, (long) RangedVolleyRules.eyeHunterCooldownTicks(Double.NaN), "eye hunter: NaN distance uses minimum cooldown");
        eq(1_000L, RangedVolleyRules.eyeHunterCooldownMillis(0.0), "eye hunter: 20 ticks = 1000 ms");
        eq(3_000L, RangedVolleyRules.eyeHunterCooldownMillis(15.0), "eye hunter: 60 ticks = 3000 ms");
        eq(0.1, RangedVolleyRules.eyeHunterChargeFactor(0.0), "eye hunter: charge factor lower clamp 0.1");
        eq(0.1, RangedVolleyRules.eyeHunterChargeFactor(-1.0), "eye hunter: negative distance charge lower clamp");
        eq(0.1, RangedVolleyRules.eyeHunterChargeFactor(Double.NaN), "eye hunter: NaN charge lower clamp");
        eq(0.5, RangedVolleyRules.eyeHunterChargeFactor(7.5), "eye hunter: charge factor = distance / 15");
        eq(1.0, RangedVolleyRules.eyeHunterChargeFactor(15.0), "eye hunter: charge factor upper clamp 1.0");
        eq(1.0, RangedVolleyRules.eyeHunterChargeFactor(99.0), "eye hunter: above-range charge clamps 1.0");
        eq(0.0, RangedVolleyRules.eyeHunterAimLift(0.0), "eye hunter: zero aim lift at point blank");
        eq(0.0, RangedVolleyRules.eyeHunterAimLift(Double.NaN), "eye hunter: NaN aim lift safe");
        check(RangedVolleyRules.eyeHunterAimLift(15.0) > 2.0
                        && RangedVolleyRules.eyeHunterAimLift(15.0) < 2.5,
                "eye hunter: aim lift compensates vanilla gravity at 15 blocks (~2.2)");
        check(RangedVolleyRules.eyeHunterAimLift(10.0)
                        < RangedVolleyRules.eyeHunterAimLift(15.0),
                "eye hunter: aim lift grows with distance");
    }

    /**
     * Task-38 Boss / elite pure rules: Old One gun/Puncher knockback immunity
     * predicate (4 Giants + The Old One only; Old One stays outside
     * isGiantKind), Giant multi-target candidate filter (every living,
     * in-range, unobstructed player is hit — not only the nearest; walls /
     * dead / out-of-range are excluded; nobody eligible -> none), the
     * pending-authority Iron Golem knockback path (disabled by default,
     * placeholder strength 0.0, no invented value), and regression pins for
     * unchanged elite values (18.0 Giant melee, 8.0/0.0 Iron Golem, Rainbow
     * Giant defence 7, Blaze/World Ender stationary, 5.0 s World Ender wipe,
     * R102 paper Old One, Sentinel airdrop kind).
     */
    private static void testTask38HeavyMobRules() {
        // --- Old One gun / Puncher knockback immunity (plugin-side only) ---
        check(ZombieRoundStats.isGunKnockbackImmune(ZombieKind.GIANT)
                        && ZombieRoundStats.isGunKnockbackImmune(ZombieKind.GIANT_IRON)
                        && ZombieRoundStats.isGunKnockbackImmune(ZombieKind.GIANT_DIAMOND)
                        && ZombieRoundStats.isGunKnockbackImmune(ZombieKind.RAINBOW_GIANT),
                "task-38: four Giant kinds stay gun-knockback immune (task-29)");
        check(ZombieRoundStats.isGunKnockbackImmune(ZombieKind.THE_OLD_ONE),
                "task-38: The Old One is gun-knockback immune (plugin-side)");
        check(!ZombieRoundStats.isGiantKind(ZombieKind.THE_OLD_ONE),
                "task-38: The Old One is NOT added to isGiantKind (Giant-only rules unchanged)");
        for (final ZombieKind kind : ZombieKind.values()) {
            eq(ZombieRoundStats.isGiantKind(kind) || kind == ZombieKind.THE_OLD_ONE,
                    ZombieRoundStats.isGunKnockbackImmune(kind),
                    "task-38: gun-knockback immunity == 4 Giants + Old One for " + kind.id());
        }
        check(!ZombieRoundStats.isGunKnockbackImmune(ZombieKind.ALIEN)
                        && !ZombieRoundStats.isGunKnockbackImmune(ZombieKind.SENTINEL)
                        && !ZombieRoundStats.isGunKnockbackImmune(ZombieKind.IRON_GOLEM)
                        && !ZombieRoundStats.isGunKnockbackImmune(ZombieKind.WORLD_ENDER),
                "task-38: other kinds keep normal gun knockback");
        check(!InstaKillRules.isImmune(ZombieKind.THE_OLD_ONE),
                "task-38: Insta Kill semantics unchanged (Old One not immune)");
        eq(ZombieRoundStats.NO_GIANT_DEFENSE_TABLE, ZombieRoundStats.defensePoints(ZombieKind.THE_OLD_ONE),
                "task-38: Old One does not inherit Giant defence points");
        eq(0.495, ZombieRoundStats.movementSpeed(ZombieKind.THE_OLD_ONE, 59),
                "task-38: Old One speed stays task-51's 0.495");

        // --- Giant multi-target candidate selection ---
        final double range = 4.5;
        check(HeavyMobRules.withinGiantMeleeRange(3.0, 4.0, 5.0),
                "task-38: Giant reach boundary inclusive");
        check(!HeavyMobRules.withinGiantMeleeRange(4.51, 0.0, range),
                "task-38: 4.51 blocks is outside the 4.5 Giant reach");
        final List<HeavyMobRules.GiantMeleeCandidate> candidates = List.of(
                new HeavyMobRules.GiantMeleeCandidate(0, 1.0, 0.0, true, true),
                new HeavyMobRules.GiantMeleeCandidate(1, -3.0, 3.0, true, true),
                new HeavyMobRules.GiantMeleeCandidate(2, 0.0, 4.0, true, false),
                new HeavyMobRules.GiantMeleeCandidate(3, 4.51, 0.0, true, true),
                new HeavyMobRules.GiantMeleeCandidate(4, 0.0, 0.0, false, true),
                new HeavyMobRules.GiantMeleeCandidate(5, 4.5, 0.0, true, true));
        eq(List.of(0, 1, 5), HeavyMobRules.giantMeleeTargets(range, candidates),
                "task-38: Giant sweep hits every living, in-range, unobstructed player (not only the nearest)");
        eq(List.of(), HeavyMobRules.giantMeleeTargets(range, List.of(
                        new HeavyMobRules.GiantMeleeCandidate(0, 0.0, 4.0, true, false),
                        new HeavyMobRules.GiantMeleeCandidate(1, 4.6, 0.0, true, true),
                        new HeavyMobRules.GiantMeleeCandidate(2, 0.0, 0.0, false, true))),
                "task-38: wall / out-of-range / dead candidates are never hit (no eligible -> no damage)");
        eq(List.of(), HeavyMobRules.giantMeleeTargets(range, List.of()),
                "task-38: empty candidate list -> no targets");
        check(HeavyMobRules.giantMeleeTargets(Double.NaN, candidates).isEmpty()
                        && HeavyMobRules.giantMeleeTargets(-1.0, candidates).isEmpty(),
                "task-38: invalid range -> no targets");

        // --- task-21 Iron Golem authoritative knockback: Vy 0.8 / Vxz 0.4 ---
        check(HeavyMobRules.IRON_GOLEM_KNOCKBACK_ENABLED,
                "task-21: Iron Golem knockback path is enabled with authoritative values");
        final HeavyMobRules.Velocity golemPush =
                HeavyMobRules.ironGolemKnockbackVelocity(3.0, 4.0);
        eq(0.8, golemPush.y(), "task-21: Iron Golem vertical knockback Vy = 0.8 blocks/tick");
        check(Math.abs(golemPush.x() - 0.4 * 3.0 / 5.0) < 1e-9,
                "task-21: horizontal knockback Vxz = 0.4 along the normalized direction (x)");
        check(Math.abs(golemPush.z() - 0.4 * 4.0 / 5.0) < 1e-9,
                "task-21: horizontal knockback Vxz = 0.4 along the normalized direction (z)");
        final HeavyMobRules.Velocity zeroDir =
                HeavyMobRules.ironGolemKnockbackVelocity(0.0, 0.0);
        eq(0.0, zeroDir.x(), "task-21: zero-length direction produces no push (x)");
        eq(0.0, zeroDir.y(), "task-21: zero-length direction produces no push (y)");
        eq(0.0, zeroDir.z(), "task-21: zero-length direction produces no push (z)");

        // --- unchanged values / regression pins ---
        eq(18.0, ZombieRoundStats.GIANT_MELEE_DAMAGE, "task-38: Giant melee stays 18.0");
        eq(0.0, ZombieKind.IRON_GOLEM.attackDamage(), "task-38: Iron Golem xAlign table attack stays 0.0");
        eq(0.0, ZombieRoundStats.effectiveAttackDamage(ZombieKind.IRON_GOLEM),
                "task-21: Iron Golem ATTACK_DAMAGE attribute stays 0.0 (manual 1.0-2.0 HP melee)");
        eq(7.0, ZombieRoundStats.defensePoints(ZombieKind.RAINBOW_GIANT),
                "task-38: Rainbow Giant defence stays 7.0");
        check(Math.abs(DamageReductionRules.armorReductionFactor(7.0, 6.0, 0.0) - 0.28) < 1e-9,
                "task-38: Rainbow Giant defence 7 -> 28% flat 1.8 reduction");
        check(!ZombieRoundStats.isStationaryKind(ZombieKind.BLAZE)
                        && ZombieRoundStats.isStationaryKind(ZombieKind.WORLD_ENDER),
                "task-21: Blaze is no longer stationary; World Ender stays fixed");
        eq(5_000L, EndgameRules.WORLD_ENDER_WIPE_DELAY_MILLIS, "task-38: World Ender wipe stays 5.0 s");
        eq(100L, EndgameRules.WORLD_ENDER_WIPE_DELAY_TICKS, "task-38: World Ender wipe stays 100 ticks");
        check(EndgameRules.isPaperOldOneRound(102) && !EndgameRules.isPaperOldOneRound(101),
                "task-38: R102 paper Old One boundary unchanged");
        check(UfoDropRules.isAirdropKind(ZombieKind.SENTINEL),
                "task-38: Sentinel remains an airdrop kind");
    }

    /** Sum of {@code kind} across all waves of {@code round} (0 when absent). */
    private static int countKind(final RoundDefinition round, final ZombieKind kind) {
        int total = 0;
        for (final WaveDefinition wave : round.waves()) {
            total += wave.zombies().getOrDefault(kind, 0);
        }
        return total;
    }
}
