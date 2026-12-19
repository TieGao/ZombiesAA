package io.github.zombiesaa.components;

import java.util.ArrayList;
import java.util.List;
import java.util.random.RandomGenerator;

/**
 * Alien Arcadium's <b>fixed-round power-up schedule</b> (gaps G-20/G-21).
 * Pure JDK only: the M4 self-test loads this class without the Paper API.
 *
 * <p>Source of truth: {@code 02_数值表/AA全回合刷怪表.md} (the AA-specific
 * per-round note column, R1–R60, ~30 rows with {@code 秒杀 / 弹药 / 购物狂欢
 * （规律N）}); <b>not</b> the Dead End table. The per-item "(规律N)" labels
 * were cross-checked row by row against the derived sets below: for every
 * annotated round, the items listed for pattern N equal exactly the items the
 * pattern-N sets below put in that round. See
 * {@code verify/2026-12-20_powerup_schedule.md} for the full derivation table.</p>
 *
 * <h2>Locked pattern</h2>
 * Two independent rolls are made once per game session and stay fixed for the
 * whole run ({@link #rollPattern(RandomGenerator)}):
 * <ul>
 *   <li>{@code hitPattern} 1 or 2 — governs <b>Insta Kill</b> and <b>Max
 *       Ammo</b>; the AA table is consistent with one shared pattern for both
 *       (e.g. R12 = 秒杀（规律2）/ 弹药（规律1）: pattern 1 → Max Ammo only,
 *       pattern 2 → Insta Kill only).</li>
 *   <li>{@code shoppingPattern} 1, 2 or 3 — which of the rounds 5 / 6 / 7
 *       Shopping Spree first appears on; afterwards it is "guaranteed to
 *       appear on rounds ending with the respective number" (Fandom Wiki:
 *       found on round 6 → 6, 16, 26, 36 …), except boss rounds.</li>
 * </ul>
 *
 * <h2>What is deliberately NOT scheduled</h2>
 * Double Gold, Carpenter and Bonus Gold never appear in the AA table's item
 * column, so there is no round schedule evidence for them and they are NOT
 * invented here. They remain reachable only through the optional per-kill
 * random extra drop (config {@code game.power-up-drop-chance}, default 0) or
 * the debug commands. (Fandom says Bonus Gold appears randomly in rounds 1–15
 * once per game, but gives no rate; left for a later, evidence-backed pass.)
 *
 * <h2>R61–105 extrapolation [remake]</h2>
 * The archive has no item column for R61–105. Policy:
 * <ul>
 *   <li><b>Insta Kill</b>: none. The table lists Insta Kill up to R24 only and
 *       R25–R60 (where the notes do list other items) never mention it, so the
 *       sequence is treated as finished after R24.</li>
 *   <li><b>Max Ammo</b>: continue the observed +5 cadence past the last
 *       sourced rounds (pattern 1: R51 = 12, 16, 21, 26 … 51; pattern 2:
 *       R52 = 13, 17, 22 … 52), skipping boss rounds. In addition R102's table
 *       note explicitly says {@code 刷新弹药补给} (no pattern tag) → Max Ammo
 *       for both patterns [remake interpretation].</li>
 *   <li><b>Shopping Spree</b>: the last-digit cycle continues to R105 (variant
 *       1: rounds ending in 5 except R25/R35; variant 2: ending in 6; variant
 *       3: ending in 7), skipping boss rounds. Note: the AA table does not
 *       mention Shopping Spree on R55 / R105 (variant 1) while the Fandom rule
 *       says it is guaranteed there — the rule is followed and flagged
 *       [remake] for in-game confirmation.</li>
 * </ul>
 *
 * <h2>Boss rounds</h2>
 * AA archive boss rounds (Mega Blob R25, Mega Magma R35, Mega Blob + Iron
 * Golems R56, Mega Magma + Iron Golems R57, World Ender R101): no power-up
 * spawns and any power-up still on the floor is despawned.
 */
public final class PowerUpScheduleRules {
    /** First round of an AA game. */
    public static final int MIN_ROUND = 1;
    /** Full-run last round of AA. */
    public static final int MAX_ROUND = 105;

    /** AA archive boss rounds; see the class Javadoc. Sorted ascending. */
    private static final List<Integer> BOSS_ROUNDS = List.of(25, 35, 56, 57, 101);

    /** Insta Kill, pattern 1: AA table R2, R5, R8, R11, R14, R17, R20, R23. */
    private static final List<Integer> INSTA_KILL_PATTERN_1 =
            List.of(2, 5, 8, 11, 14, 17, 20, 23);
    /** Insta Kill, pattern 2: AA table R3, R6, R9, R12, R15, R18, R21, R24. */
    private static final List<Integer> INSTA_KILL_PATTERN_2 =
            List.of(3, 6, 9, 12, 15, 18, 21, 24);

    /**
     * Max Ammo, pattern 1: AA table R2,5,8,12,16,21,26,31,36,41,46,51;
     * R61–105 extrapolated [remake] 61,66,71,76,81,86,91,96; R102 explicit
     * "刷新弹药补给" [remake interpretation].
     */
    private static final List<Integer> MAX_AMMO_PATTERN_1 = List.of(
            2, 5, 8, 12, 16, 21, 26, 31, 36, 41, 46, 51,
            61, 66, 71, 76, 81, 86, 91, 96, 102);
    /**
     * Max Ammo, pattern 2: AA table R3,6,9,13,17,22,27,32,37,42,47,52;
     * R61–105 extrapolated [remake] 62,67,72,77,82,87,92,97 (+ R102, which is
     * also the natural +5 continuation from R52: 52, 57 boss, 62 … 102).
     */
    private static final List<Integer> MAX_AMMO_PATTERN_2 = List.of(
            3, 6, 9, 13, 17, 22, 27, 32, 37, 42, 47, 52,
            62, 67, 72, 77, 82, 87, 92, 97, 102);

    /**
     * Shopping Spree, variant 1 (first appears on R5): rounds ending in 5,
     * except R25/R35 (boss) → 5,15,45 from the table, 55..105 extrapolated
     * [remake per the Fandom "rounds ending with the respective number" rule].
     */
    private static final List<Integer> SHOPPING_PATTERN_1 =
            List.of(5, 15, 45, 55, 65, 75, 85, 95, 105);
    /** Shopping Spree, variant 2 (first appears on R6): rounds ending in 6; R56 is boss. */
    private static final List<Integer> SHOPPING_PATTERN_2 =
            List.of(6, 16, 26, 36, 46, 66, 76, 86, 96);
    /** Shopping Spree, variant 3 (first appears on R7): rounds ending in 7; R57 is boss. */
    private static final List<Integer> SHOPPING_PATTERN_3 =
            List.of(7, 17, 27, 37, 47, 67, 77, 87, 97);

    private PowerUpScheduleRules() {
    }

    /**
     * One game's locked schedule: the shared Insta Kill / Max Ammo pattern
     * ({@code hitPattern} 1 or 2) and the Shopping Spree variant
     * ({@code shoppingPattern} 1, 2 or 3, i.e. first appears on round 5, 6 or 7).
     */
    public record Pattern(int hitPattern, int shoppingPattern) {
        public Pattern {
            if (hitPattern < 1 || hitPattern > 2) {
                throw new IllegalArgumentException("hitPattern must be 1 or 2: " + hitPattern);
            }
            if (shoppingPattern < 1 || shoppingPattern > 3) {
                throw new IllegalArgumentException("shoppingPattern must be 1, 2 or 3: " + shoppingPattern);
            }
        }
    }

    /**
     * Rolls the whole-game locked pattern once at game start. Insta Kill / Max
     * Ammo: uniform 1 or 2. Shopping Spree: uniform 1, 2 or 3 (equivalent to
     * the original "randomly appears on rounds 5, 6 or 7 and then repeats on
     * rounds ending with that number").
     */
    public static Pattern rollPattern(final RandomGenerator random) {
        if (random == null) {
            throw new IllegalArgumentException("random must not be null");
        }
        return new Pattern(random.nextInt(2) + 1, random.nextInt(3) + 1);
    }

    /** True for an AA boss round: no power-up spawns and floor drops are cleared. */
    public static boolean isBossRound(final int round) {
        return BOSS_ROUNDS.contains(round);
    }

    /** The five boss rounds of the AA archive (R25, R35, R56, R57, R101). */
    public static List<Integer> bossRounds() {
        return BOSS_ROUNDS;
    }

    /** Insta Kill rounds for the locked hit pattern (1 or 2). Sorted, immutable. */
    public static List<Integer> instaKillRounds(final int hitPattern) {
        return switch (hitPattern) {
            case 1 -> INSTA_KILL_PATTERN_1;
            case 2 -> INSTA_KILL_PATTERN_2;
            default -> throw new IllegalArgumentException("hitPattern must be 1 or 2: " + hitPattern);
        };
    }

    /** Max Ammo rounds for the locked hit pattern (1 or 2). Sorted, immutable. */
    public static List<Integer> maxAmmoRounds(final int hitPattern) {
        return switch (hitPattern) {
            case 1 -> MAX_AMMO_PATTERN_1;
            case 2 -> MAX_AMMO_PATTERN_2;
            default -> throw new IllegalArgumentException("hitPattern must be 1 or 2: " + hitPattern);
        };
    }

    /**
     * Shopping Spree rounds for the locked variant (1 = rounds ending in 5,
     * 2 = ending in 6, 3 = ending in 7), always excluding boss rounds. Sorted,
     * immutable.
     */
    public static List<Integer> shoppingSpreeRounds(final int shoppingPattern) {
        return switch (shoppingPattern) {
            case 1 -> SHOPPING_PATTERN_1;
            case 2 -> SHOPPING_PATTERN_2;
            case 3 -> SHOPPING_PATTERN_3;
            default -> throw new IllegalArgumentException(
                    "shoppingPattern must be 1, 2 or 3: " + shoppingPattern);
        };
    }

    /**
     * The power-ups that spawn on the floor at the start of {@code round} for a
     * game locked to {@code pattern}. Order: Insta Kill, Max Ammo, Shopping
     * Spree (the AA table's item order).
     *
     * <p>Empty for boss rounds, for out-of-range rounds, and for rounds with no
     * scheduled item. Double Gold / Carpenter / Bonus Gold are never returned
     * (no fixed-round evidence — see the class Javadoc).</p>
     */
    public static List<PowerUpType> dropsForRound(final int round, final Pattern pattern) {
        if (pattern == null) {
            throw new IllegalArgumentException("pattern must not be null");
        }
        return dropsForRound(round, pattern.hitPattern(), pattern.shoppingPattern());
    }

    /**
     * Convenience overload of {@link #dropsForRound(int, Pattern)} taking the
     * two locked variants directly.
     */
    public static List<PowerUpType> dropsForRound(final int round, final int hitPattern,
                                                  final int shoppingPattern) {
        if (round < MIN_ROUND || round > MAX_ROUND || isBossRound(round)) {
            return List.of();
        }
        final List<PowerUpType> drops = new ArrayList<>(3);
        if (instaKillRounds(hitPattern).contains(round)) {
            drops.add(PowerUpType.INSTA_KILL);
        }
        if (maxAmmoRounds(hitPattern).contains(round)) {
            drops.add(PowerUpType.MAX_AMMO);
        }
        if (shoppingSpreeRounds(shoppingPattern).contains(round)) {
            drops.add(PowerUpType.SHOPPING_SPREE);
        }
        return List.copyOf(drops);
    }
}
