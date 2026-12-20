package io.github.zombiesaa.components;

import java.util.ArrayList;
import java.util.List;
import java.util.random.RandomGenerator;

/**
 * Alien Arcadium's <b>fixed-round power-up schedule</b> (gaps G-20/G-21,
 * revised by the user's 2026-12-20 15:0x authoritative ruling from
 * NoMoreZombies {@code powerup_patterns.json} / {@code PowerupDetect.java} and
 * ShowSpawnTime {@code PowerupPredict}).
 * Pure JDK only: the M4 self-test loads this class without the Paper API.
 *
 * <p>The AA-specific {@code 02_数值表/AA全回合刷怪表.md} per-round note column
 * (R1–R60, ~30 rows with {@code 秒杀 / 弹药 / 购物狂欢（规律N）}) is the
 * in-archive cross-check; see {@code verify/2026-12-20_powerup_schedule.md} for
 * the derivation table. The earlier reading that Insta Kill and Max Ammo
 * shared one {@code hitPattern} is <b>superseded</b>: the user's ruling says
 * the three core power-ups each lock their <b>own</b> pattern independently at
 * game start (2 × 2 × 3 = 12 equally likely combinations).</p>
 *
 * <h2>Locked patterns (three independent rolls)</h2>
 * Each is rolled once per game session and stays fixed for the whole run
 * ({@link #rollPattern(RandomGenerator)}):
 * <ul>
 *   <li>{@code instaKillPattern} 1 or 2 — <b>Insta Kill</b> only:
 *       <ul>
 *         <li>pattern 1: 2, 5, 8, 11, 14, 17, 20, 23 (every 3 rounds from R2;
 *             <b>stops after R23</b>);</li>
 *         <li>pattern 2: 3, 6, 9, 12, 15, 18, 21 (every 3 rounds from R3;
 *             <b>stops after R21</b>, so R24 no longer has Insta Kill and
 *             R25+ never has it).</li>
 *       </ul></li>
 *   <li>{@code maxAmmoPattern} 1 or 2 — <b>Max Ammo</b> only:
 *       <ul>
 *         <li>pattern 1: early 2, 5, 8, 12, 16, then every round whose last
 *             digit is 1 or 6 (21, 26, 31, 36, 41, 46, 51, … 96);</li>
 *         <li>pattern 2: early 3, 6, 9, 13, 17, then every round whose last
 *             digit is 2 or 7 (22, 27, 32, 37, 42, 47, 52, … 97).</li>
 *       </ul>
 *       Boss rounds are skipped; R102 is kept for both patterns because the AA
 *       table explicitly notes {@code 刷新弹药补给} there [remake].</li>
 *   <li>{@code shoppingPattern} 1, 2 or 3 — <b>Shopping Spree</b> only: first
 *       appears on round 5 / 6 / 7 and afterwards on every round ending with
 *       the respective last digit (1 → …5, 2 → …6, 3 → …7), except boss
 *       rounds.</li>
 * </ul>
 *
 * <h2>What is deliberately NOT scheduled</h2>
 * Double Gold, Carpenter and Bonus Gold have no fixed-round table: per the
 * user's ruling they are <b>per-zombie-kill random drops</b>. They never
 * appear in {@link #dropsForRound} and are produced only by
 * {@code PowerUpService.trySpawnDropOnKill} (config
 * {@code game.power-up-drop-chance}, default 0.10), where Bonus Gold is
 * limited to rounds 1–15 and once per game.
 *
 * <h2>R61–105 extrapolation [remake]</h2>
 * The archive has no item column for R61–105. Policy:
 * <ul>
 *   <li><b>Insta Kill</b>: none. Pattern 1 ends after R23 and pattern 2 ends
 *       after R21, so R25–R105 never have Insta Kill.</li>
 *   <li><b>Max Ammo</b>: the user's last-digit rule continues past the last
 *       sourced rounds (pattern 1: every round ending in 1 or 6; pattern 2:
 *       every round ending in 2 or 7), skipping boss rounds. R102's table note
 *       explicitly says {@code 刷新弹药补给} → Max Ammo for both patterns.</li>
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
 *
 * <h2>Delivery (task-52)</h2>
 * The schedule sets themselves are unchanged. {@link #dropsForRound} now feeds
 * {@code PowerUpDropAssignments}: each scheduled power-up is assigned to a
 * designated tracked monster of that round and only appears at that monster's
 * death location (never on the floor at round start).
 */
public final class PowerUpScheduleRules {
    /** First round of an AA game. */
    public static final int MIN_ROUND = 1;
    /** Full-run last round of AA. */
    public static final int MAX_ROUND = 105;

    /** AA archive boss rounds; see the class Javadoc. Sorted ascending. */
    private static final List<Integer> BOSS_ROUNDS = List.of(25, 35, 56, 57, 101);

    /**
     * Insta Kill, pattern 1: R2, R5, R8, R11, R14, R17, R20, R23 (every 3
     * rounds from R2). Stops after R23.
     */
    private static final List<Integer> INSTA_KILL_PATTERN_1 =
            List.of(2, 5, 8, 11, 14, 17, 20, 23);
    /**
     * Insta Kill, pattern 2: R3, R6, R9, R12, R15, R18, R21 (every 3 rounds
     * from R3). Stops after R21 — R24 is intentionally absent (2026-12-20
     * 15:0x ruling: the old list wrongly included 24).
     */
    private static final List<Integer> INSTA_KILL_PATTERN_2 =
            List.of(3, 6, 9, 12, 15, 18, 21);

    /**
     * Max Ammo, pattern 1: early R2, 5, 8, 12, 16, then every round ending in
     * 1 or 6: 21, 26, 31, 36, 41, 46, 51, 61, 66, 71, 76, 81, 86, 91, 96;
     * plus R102, the AA table's explicit {@code 刷新弹药补给} round [remake].
     * Boss rounds (56, 101) are skipped.
     */
    private static final List<Integer> MAX_AMMO_PATTERN_1 = List.of(
            2, 5, 8, 12, 16, 21, 26, 31, 36, 41, 46, 51,
            61, 66, 71, 76, 81, 86, 91, 96, 102);
    /**
     * Max Ammo, pattern 2: early R3, 6, 9, 13, 17, then every round ending in
     * 2 or 7: 22, 27, 32, 37, 42, 47, 52, 62, 67, 72, 77, 82, 87, 92, 97,
     * 102. R102 is both the natural +5 continuation and the table's explicit
     * {@code 刷新弹药补给} round. Boss rounds (57, 101) are skipped.
     */
    private static final List<Integer> MAX_AMMO_PATTERN_2 = List.of(
            3, 6, 9, 13, 17, 22, 27, 32, 37, 42, 47, 52,
            62, 67, 72, 77, 82, 87, 92, 97, 102);

    /**
     * Shopping Spree, variant 1 (first appears on R5): rounds ending in 5,
     * except R25/R35 (boss) → 5, 15, 45 from the table, 55..105 extrapolated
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
     * One game's locked schedule: three <b>independent</b> patterns rolled
     * once at game start and fixed for the whole run.
     *
     * @param instaKillPattern 1 or 2 — Insta Kill only (pattern 1 ends after
     *                         R23, pattern 2 after R21)
     * @param maxAmmoPattern   1 or 2 — Max Ammo only (last digit 1/6 or 2/7
     *                         after the early rounds)
     * @param shoppingPattern  1, 2 or 3 — Shopping Spree only (first appears
     *                         on round 5, 6 or 7; then every round ending with
     *                         that digit)
     */
    public record Pattern(int instaKillPattern, int maxAmmoPattern, int shoppingPattern) {
        public Pattern {
            if (instaKillPattern < 1 || instaKillPattern > 2) {
                throw new IllegalArgumentException(
                        "instaKillPattern must be 1 or 2: " + instaKillPattern);
            }
            if (maxAmmoPattern < 1 || maxAmmoPattern > 2) {
                throw new IllegalArgumentException(
                        "maxAmmoPattern must be 1 or 2: " + maxAmmoPattern);
            }
            if (shoppingPattern < 1 || shoppingPattern > 3) {
                throw new IllegalArgumentException(
                        "shoppingPattern must be 1, 2 or 3: " + shoppingPattern);
            }
        }
    }

    /**
     * Rolls the whole-game locked schedule once at game start. The three
     * patterns are rolled independently and uniformly: Insta Kill 1–2 × Max
     * Ammo 1–2 × Shopping Spree 1–3 → 12 equally likely combinations.
     */
    public static Pattern rollPattern(final RandomGenerator random) {
        if (random == null) {
            throw new IllegalArgumentException("random must not be null");
        }
        return new Pattern(random.nextInt(2) + 1, random.nextInt(2) + 1, random.nextInt(3) + 1);
    }

    /** True for an AA boss round: no power-up spawns and floor drops are cleared. */
    public static boolean isBossRound(final int round) {
        return BOSS_ROUNDS.contains(round);
    }

    /** The five boss rounds of the AA archive (R25, R35, R56, R57, R101). */
    public static List<Integer> bossRounds() {
        return BOSS_ROUNDS;
    }

    /**
     * Insta Kill rounds for the locked {@code instaKillPattern} (1 or 2).
     * Pattern 1 ends after R23; pattern 2 ends after R21. Sorted, immutable.
     */
    public static List<Integer> instaKillRounds(final int instaKillPattern) {
        return switch (instaKillPattern) {
            case 1 -> INSTA_KILL_PATTERN_1;
            case 2 -> INSTA_KILL_PATTERN_2;
            default -> throw new IllegalArgumentException(
                    "instaKillPattern must be 1 or 2: " + instaKillPattern);
        };
    }

    /**
     * Max Ammo rounds for the locked {@code maxAmmoPattern} (1 or 2): pattern
     * 1 = early 2,5,8,12,16 then every round ending in 1 or 6; pattern 2 =
     * early 3,6,9,13,17 then every round ending in 2 or 7. Sorted, immutable.
     */
    public static List<Integer> maxAmmoRounds(final int maxAmmoPattern) {
        return switch (maxAmmoPattern) {
            case 1 -> MAX_AMMO_PATTERN_1;
            case 2 -> MAX_AMMO_PATTERN_2;
            default -> throw new IllegalArgumentException(
                    "maxAmmoPattern must be 1 or 2: " + maxAmmoPattern);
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
     * The power-ups scheduled for {@code round} for a game locked to
     * {@code pattern}. Each of the three core power-ups is decided by its own
     * pattern field; order: Insta Kill, Max Ammo, Shopping Spree (the AA
     * table's item order).
     *
     * <p>Since task-52 these are no longer spawned on the floor at round
     * start: {@code PowerUpService} assigns each returned type to a designated
     * monster of that round (see {@code PowerUpDropAssignments}) and the
     * power-up drops at that monster's death location. The returned list and
     * its order are unchanged.</p>
     *
     * <p>Empty for boss rounds, for out-of-range rounds, and for rounds with no
     * scheduled item. Double Gold / Carpenter / Bonus Gold are never returned
     * (they are per-kill random drops — see the class Javadoc).</p>
     */
    public static List<PowerUpType> dropsForRound(final int round, final Pattern pattern) {
        if (pattern == null) {
            throw new IllegalArgumentException("pattern must not be null");
        }
        return dropsForRound(round, pattern.instaKillPattern(), pattern.maxAmmoPattern(),
                pattern.shoppingPattern());
    }

    /**
     * Convenience overload of {@link #dropsForRound(int, Pattern)} taking the
     * three independent locked patterns directly: {@code instaKillPattern}
     * (1–2), {@code maxAmmoPattern} (1–2) and {@code shoppingPattern} (1–3).
     */
    public static List<PowerUpType> dropsForRound(final int round, final int instaKillPattern,
                                                  final int maxAmmoPattern,
                                                  final int shoppingPattern) {
        if (round < MIN_ROUND || round > MAX_ROUND || isBossRound(round)) {
            return List.of();
        }
        final List<PowerUpType> drops = new ArrayList<>(3);
        if (instaKillRounds(instaKillPattern).contains(round)) {
            drops.add(PowerUpType.INSTA_KILL);
        }
        if (maxAmmoRounds(maxAmmoPattern).contains(round)) {
            drops.add(PowerUpType.MAX_AMMO);
        }
        if (shoppingSpreeRounds(shoppingPattern).contains(round)) {
            drops.add(PowerUpType.SHOPPING_SPREE);
        }
        return List.copyOf(drops);
    }
}
