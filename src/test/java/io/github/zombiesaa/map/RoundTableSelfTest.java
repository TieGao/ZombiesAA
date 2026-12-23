package io.github.zombiesaa.map;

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
import io.github.zombiesaa.game.*;

/**
 * Split from {@code M5RoundSelfTest} during the 2026-12-21 src cleanup;
 * same assertions, same PASS accounting.
 */
public final class RoundTableSelfTest {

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

    private static Map<String, Object> minimalRoot() {
        final Map<String, Object> root = new LinkedHashMap<>();
        root.put("id", "test");
        root.put("kind", "de");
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

    public static void main(final String[] args) throws Exception {
        testWaveAndRoundValueObjects();
        testBundledRoundTable();
        testWaveAllocationInvariants();
        testR31to60Table();
        testR61to105Table();
        testMapLoaderWavesSchema();
        testMapLoaderRejectsBadRounds();
        testMapMirrorsMatch();
        System.out.println("ROUND_TABLE_SELFTEST_PASS=" + passed);
    }
}
