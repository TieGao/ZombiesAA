package io.github.zombiesaa.core.map.rules;

import io.github.zombiesaa.core.map.PowerUpKind;
import io.github.zombiesaa.core.map.PowerUpPattern;
import io.github.zombiesaa.core.map.PowerUpPolicy;

import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.random.RandomGenerator;

/**
 * Alien Arcadium's fixed-round power-up schedule, moved verbatim from the
 * legacy {@code io.github.zombiesaa.components.PowerUpScheduleRules}
 * (gaps G-20/G-21, revised by the user's 2026-12-20 15:0x authoritative
 * ruling from NoMoreZombies {@code powerup_patterns.json} /
 * {@code PowerupDetect.java} and ShowSpawnTime {@code PowerupPredict}).
 * Pure JDK only: this class must stay loadable without Paper.
 *
 * <p>{@code PowerUpScheduleRules} keeps its public static API and its own
 * {@code Pattern} record as a thin facade over this class; the tables below
 * are the single source of truth for AA and the facade only maps
 * {@link PowerUpKind} → {@code PowerUpType}.</p>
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
 *       Boss rounds are skipped; R102 is kept for both patterns because the
 *       AA table explicitly notes {@code 刷新弹药补给} there [remake].</li>
 *   <li>{@code shoppingPattern} 1, 2 or 3 — <b>Shopping Spree</b> only: first
 *       appears on round 5 / 6 / 7 and afterwards on every round ending with
 *       the respective last digit (1 → …5, 2 → …6, 3 → …7), except boss
 *       rounds.</li>
 * </ul>
 *
 * <h2>What is deliberately NOT scheduled</h2>
 * Double Gold, Carpenter and Bonus Gold have no fixed-round table: per the
 * user's ruling they are <b>per-zombie-kill random drops</b> (see
 * {@link #randomDropPool()}). They never appear in {@link #dropsForRound} and
 * are produced only by {@code PowerUpService.trySpawnDropOnKill} (config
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
 * spawns and any power-up still on the floor is despawned. For AA
 * {@link #isBossRound(int)} and {@link #clearsPowerUps(int)} are the same
 * five rounds.
 */
public final class AlienArcadiumPowerUpPolicy implements PowerUpPolicy {

    /** First round of an AA game. */
    public static final int MIN_ROUND = 1;
    /** Full-run last round of AA. */
    public static final int MAX_ROUND = 105;

    /**
     * Creates an immutable, stateless policy instance. There is deliberately
     * no static singleton field (the architecture guard treats
     * {@code INSTANCE}-style fields as mutable static state); instances are
     * cheap and equal in behaviour, and {@link #equals(Object)} is identity
     * only — callers must not rely on instance identity.
     */
    public static AlienArcadiumPowerUpPolicy create() {
        return new AlienArcadiumPowerUpPolicy();
    }

    /** AA archive boss rounds; see the class Javadoc. Sorted ascending. */
    public static final List<Integer> BOSS_ROUNDS = List.of(25, 35, 56, 57, 101);

    /**
     * Per-kill random drop candidates, in the historical roll order:
     * Double Gold, Carpenter, Bonus Gold. There is no fixed-round table for
     * these three.
     */
    public static final List<PowerUpKind> RANDOM_DROP_POOL =
            List.of(PowerUpKind.DOUBLE_GOLD, PowerUpKind.CARPENTER, PowerUpKind.BONUS_GOLD);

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

    /**
     * All 12 lock combinations, Insta Kill 1–2 × Max Ammo 1–2 × Shopping
     * Spree 1–3 (the legacy roll order).
     */
    private static final List<PowerUpPattern> PATTERNS = buildPatterns();

    private AlienArcadiumPowerUpPolicy() {
    }

    private static List<PowerUpPattern> buildPatterns() {
        final List<PowerUpPattern> all = new ArrayList<>(12);
        for (int instaKill = 1; instaKill <= 2; instaKill++) {
            for (int maxAmmo = 1; maxAmmo <= 2; maxAmmo++) {
                for (int shopping = 1; shopping <= 3; shopping++) {
                    all.add(new PowerUpPattern(instaKill, maxAmmo, shopping));
                }
            }
        }
        return List.copyOf(all);
    }

    @Override
    public int minRound() {
        return MIN_ROUND;
    }

    @Override
    public int maxRound() {
        return MAX_ROUND;
    }

    @Override
    public List<PowerUpPattern> patterns() {
        return PATTERNS;
    }

    /**
     * Rolls the whole-game locked schedule once at game start. The three
     * patterns are rolled independently and uniformly: Insta Kill 1–2 × Max
     * Ammo 1–2 × Shopping Spree 1–3 → 12 equally likely combinations.
     */
    @Override
    public PowerUpPattern rollPattern(final RandomGenerator random) {
        if (random == null) {
            throw new IllegalArgumentException("random must not be null");
        }
        return new PowerUpPattern(random.nextInt(2) + 1, random.nextInt(2) + 1, random.nextInt(3) + 1);
    }

    @Override
    public boolean isLegalPattern(final PowerUpPattern pattern) {
        return pattern != null && pattern.hasShoppingSpree();
    }

    private static PowerUpPattern requirePattern(final PowerUpPattern pattern) {
        if (pattern == null) {
            throw new IllegalArgumentException("pattern must not be null");
        }
        // The record already guarantees Insta Kill 1–2 and Max Ammo 1–2;
        // AA requires Shopping Spree to be one of 1–3 (0 = none is illegal).
        if (!pattern.hasShoppingSpree()) {
            throw new IllegalArgumentException(
                    "Alien Arcadium pattern requires shoppingPattern 1, 2 or 3: " + pattern.shoppingPattern());
        }
        return pattern;
    }

    @Override
    public List<Integer> instaKillRounds(final PowerUpPattern pattern) {
        return switch (requirePattern(pattern).instaKillPattern()) {
            case 1 -> INSTA_KILL_PATTERN_1;
            case 2 -> INSTA_KILL_PATTERN_2;
            default -> throw new IllegalArgumentException(
                    "instaKillPattern must be 1 or 2: " + pattern.instaKillPattern());
        };
    }

    @Override
    public List<Integer> maxAmmoRounds(final PowerUpPattern pattern) {
        return switch (requirePattern(pattern).maxAmmoPattern()) {
            case 1 -> MAX_AMMO_PATTERN_1;
            case 2 -> MAX_AMMO_PATTERN_2;
            default -> throw new IllegalArgumentException(
                    "maxAmmoPattern must be 1 or 2: " + pattern.maxAmmoPattern());
        };
    }

    @Override
    public List<Integer> shoppingSpreeRounds(final PowerUpPattern pattern) {
        return switch (requirePattern(pattern).shoppingPattern()) {
            case 1 -> SHOPPING_PATTERN_1;
            case 2 -> SHOPPING_PATTERN_2;
            case 3 -> SHOPPING_PATTERN_3;
            default -> throw new IllegalArgumentException(
                    "shoppingPattern must be 1, 2 or 3: " + pattern.shoppingPattern());
        };
    }

    @Override
    public boolean isBossRound(final int round) {
        return BOSS_ROUNDS.contains(round);
    }

    @Override
    public boolean clearsPowerUps(final int round) {
        return BOSS_ROUNDS.contains(round);
    }

    @Override
    public List<Integer> bossRounds() {
        return BOSS_ROUNDS;
    }

    @Override
    public List<Integer> clearRounds() {
        return BOSS_ROUNDS;
    }

    @Override
    public List<PowerUpKind> randomDropPool() {
        return RANDOM_DROP_POOL;
    }

    /**
     * The power-ups scheduled for {@code round} for a game locked to
     * {@code pattern}. Each of the three core power-ups is decided by its own
     * pattern field; order: Insta Kill, Max Ammo, Shopping Spree (the AA
     * table's item order).
     *
     * <p>Empty for boss rounds, for out-of-range rounds, and for rounds with
     * no scheduled item. Double Gold / Carpenter / Bonus Gold are never
     * returned (they are per-kill random drops).</p>
     */
    @Override
    public List<PowerUpKind> dropsForRound(final int round, final PowerUpPattern pattern) {
        requirePattern(pattern);
        if (round < MIN_ROUND || round > MAX_ROUND || isBossRound(round)) {
            return List.of();
        }
        final List<PowerUpKind> drops = new ArrayList<>(3);
        if (instaKillRounds(pattern).contains(round)) {
            drops.add(PowerUpKind.INSTA_KILL);
        }
        if (maxAmmoRounds(pattern).contains(round)) {
            drops.add(PowerUpKind.MAX_AMMO);
        }
        if (shoppingSpreeRounds(pattern).contains(round)) {
            drops.add(PowerUpKind.SHOPPING_SPREE);
        }
        return List.copyOf(drops);
    }

    @Override
    public Map<Integer, List<PowerUpKind>> schedule(final PowerUpPattern pattern) {
        requirePattern(pattern);
        final Map<Integer, List<PowerUpKind>> byRound = new LinkedHashMap<>();
        for (int round = MIN_ROUND; round <= MAX_ROUND; round++) {
            byRound.put(round, dropsForRound(round, pattern));
        }
        return Collections.unmodifiableMap(byRound);
    }
}
