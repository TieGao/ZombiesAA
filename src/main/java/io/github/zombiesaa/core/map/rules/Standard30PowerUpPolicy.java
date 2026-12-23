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
 * The shared R1–R30 power-up schedule for the three non-AA maps (DE / BB /
 * PR), moved out of the AA-only {@code PowerUpScheduleRules}. Pure JDK.
 *
 * <h2>What the tables are (evidence grade B)</h2>
 * The source is {@code 02_数值表/全地图刷怪机制.md} §0.3 "道具（Power-up）规律"
 * (NamuWiki mirror, B-grade community data, not official):
 *
 * <pre>
 * pattern 1: Insta Kill R2, 8, 11, 14, 17, 23     Max Ammo R2, 8, 12, 16, 21, 26
 * pattern 2: Insta Kill R3, 6, 9, 12, 18, 21, 24  Max Ammo R3, 6, 9, 13, 17, 22, 27
 * </pre>
 *
 * <p>Per the same section, Insta Kill and Max Ammo are <b>two fixed round
 * patterns</b> and "the first round of the game falls on one of them and
 * stays locked for the rest of the game", so — unlike AA's three independent
 * locks — Standard30 rolls <b>one</b> pattern number 1–2 shared by both
 * Insta Kill and Max Ammo ({@link #patterns()} has exactly two entries:
 * {@code (1,1,0)} and {@code (2,2,0)}). Shopping Spree is AA-exclusive and
 * is not scheduled here ({@code shoppingPattern = 0}, no roll).</p>
 *
 * <h2>Clear rounds vs boss rounds</h2>
 * <ul>
 *   <li><b>Clear rounds = R5, R10, R15, R20, R25, R30</b> (the multiples of
 *       5). {@code 全地图刷怪机制.md} §0.1 states that boss rounds — "e.g. DE
 *       R5/10/15/20/25/30" — are treated as boss rounds on Normal/Hard too:
 *       "不刷道具、已存在的道具会被清除（despawn）"; §0.3 repeats "Boss 回合必定
 *       不刷道具并清除场上的道具". On these rounds
 *       {@link #dropsForRound(int, PowerUpPattern)} is always empty and
 *       {@link #clearsPowerUps(int)} is true.</li>
 *   <li><b>Core boss rounds = R10, R20, R30</b> ({@link #bossRounds()} /
 *       {@link #isBossRound(int)}). DE bosses: Bombi R10, Inferno R20,
 *       Broodmother R30 (N/H only; R5/R15/R25 spawn Bombi/Inferno/Broodmother
 *       on RIP only). BB bosses: King Slime R10, Wither R20, Herobrine R30
 *       (R15/R25 are RIP-only King Slime waves and are called "pseudo boss
 *       rounds" on Normal/Hard: no boss, but items are cleared). PR bosses:
 *       Angry Prisoner Zombie R10, Corrupted Pigman R20, Warden R30. So R5,
 *       R15 and R25 clear items without a guaranteed core boss; these rounds
 *       are <b>not</b> "boss rounds" for {@link #isBossRound(int)}, and
 *       callers must use {@link #clearsPowerUps(int)} for scheduling.</li>
 * </ul>
 *
 * <h2>Known uncertainty / [remake] flags (do not silently "fix")</h2>
 * <ul>
 *   <li>Shopping Spree: the doc lists it as AA-exclusive; DE/BB/PR may have
 *       other map-specific power-ups (Carpenter/Advent/parts bonus) that are
 *       not part of §0.3's Insta Kill / Max Ammo table and are not modelled
 *       here.</li>
 *   <li>The per-map tables in §1–§4 carry per-round notes that do not always
 *       match the §0.3 summary or each other: BB R5 is annotated
 *       "秒杀p1 弹药p1" although R5 is not in the §0.3 Max Ammo pattern 1
 *       list; PR's R1–R30 table lists "秒杀 弹药" on both R2 and R3 and does
 *       not mark R5/R15/R25 as B/despawn (R15 even lists "秒杀", R5 lists
 *       "秒杀 弹药"). P2 implements the lead-ruled shared Standard30 table
 *       above; per-map overrides or a corrected shared table are a P7
 *       data/verification item once DE/BB/PR yml are imported.</li>
 *   <li>Difficulty: the source gives one per-round item note per map, not a
 *       Normal/Hard/RIP split (only boss spawns differ). The same lock and
 *       clear rounds are therefore applied to all three difficulties.</li>
 * </ul>
 *
 * <h2>Random drop pool — placeholder, not sourced</h2>
 * {@link #randomDropPool()} returns AA's trio Double Gold / Carpenter /
 * Bonus Gold. No DE/BB/PR-specific per-kill random pool has been established
 * for Standard30 yet; this is a deliberately shared placeholder until a
 * later yml field or P7 research extends it. Do not cite it as evidence.
 */
public final class Standard30PowerUpPolicy implements PowerUpPolicy {

    /** First round of a 30-round map. */
    public static final int MIN_ROUND = 1;
    /** Last round of a 30-round map. */
    public static final int MAX_ROUND = 30;
    /** Number of shared locks: pattern 1 or pattern 2. */
    public static final int PATTERN_COUNT = 2;

    /**
     * Creates an immutable, stateless policy instance. There is deliberately
     * no static singleton field (the architecture guard treats
     * {@code INSTANCE}-style fields as mutable static state); instances are
     * cheap and equal in behaviour, and callers must not rely on instance
     * identity.
     */
    public static Standard30PowerUpPolicy create() {
        return new Standard30PowerUpPolicy();
    }

    /** Core boss rounds R10/R20/R30 (see class Javadoc; pseudo-boss rounds are not included). */
    public static final List<Integer> BOSS_ROUNDS = List.of(10, 20, 30);
    /** Rounds that clear scheduled/floor power-ups: every multiple of 5 in R1–R30. */
    public static final List<Integer> CLEAR_ROUNDS = List.of(5, 10, 15, 20, 25, 30);

    /** Insta Kill pattern 1: R2, 8, 11, 14, 17, 23 (§0.3 table). */
    public static final List<Integer> INSTA_KILL_PATTERN_1 = List.of(2, 8, 11, 14, 17, 23);
    /** Max Ammo pattern 1: R2, 8, 12, 16, 21, 26 (§0.3 table). */
    public static final List<Integer> MAX_AMMO_PATTERN_1 = List.of(2, 8, 12, 16, 21, 26);
    /** Insta Kill pattern 2: R3, 6, 9, 12, 18, 21, 24 (§0.3 table). */
    public static final List<Integer> INSTA_KILL_PATTERN_2 = List.of(3, 6, 9, 12, 18, 21, 24);
    /** Max Ammo pattern 2: R3, 6, 9, 13, 17, 22, 27 (§0.3 table). */
    public static final List<Integer> MAX_AMMO_PATTERN_2 = List.of(3, 6, 9, 13, 17, 22, 27);

    /**
     * Per-kill random-drop placeholder: same trio/order as AA. Not sourced
     * for Standard30 — see the class Javadoc.
     */
    public static final List<PowerUpKind> RANDOM_DROP_POOL =
            List.of(PowerUpKind.DOUBLE_GOLD, PowerUpKind.CARPENTER, PowerUpKind.BONUS_GOLD);

    /** The two shared locks, in roll order: pattern 1 → (1,1,0), pattern 2 → (2,2,0). */
    private static final List<PowerUpPattern> PATTERNS = List.of(
            new PowerUpPattern(1, 1, PowerUpPattern.NO_SHOPPING_SPREE),
            new PowerUpPattern(2, 2, PowerUpPattern.NO_SHOPPING_SPREE));

    private Standard30PowerUpPolicy() {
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

    /** Convenience: the locked pattern for roll value {@code 1} or {@code 2}. */
    public static PowerUpPattern patternFor(final int patternNumber) {
        if (patternNumber < 1 || patternNumber > PATTERN_COUNT) {
            throw new IllegalArgumentException("patternNumber must be 1 or 2: " + patternNumber);
        }
        return PATTERNS.get(patternNumber - 1);
    }

    /**
     * Rolls the shared lock once: a single uniform roll 1–2 followed by the
     * {@code patternFor} mapping. (AA's facade rolled three values in a row;
     * that draw order is preserved by {@code AlienArcadiumPowerUpPolicy} and
     * irrelevant here.)
     */
    @Override
    public PowerUpPattern rollPattern(final RandomGenerator random) {
        if (random == null) {
            throw new IllegalArgumentException("random must not be null");
        }
        return patternFor(random.nextInt(PATTERN_COUNT) + 1);
    }

    @Override
    public boolean isLegalPattern(final PowerUpPattern pattern) {
        return pattern != null && pattern.shoppingPattern() == PowerUpPattern.NO_SHOPPING_SPREE
                && pattern.instaKillPattern() == pattern.maxAmmoPattern();
    }

    private static PowerUpPattern requirePattern(final PowerUpPattern pattern) {
        if (pattern == null) {
            throw new IllegalArgumentException("pattern must not be null");
        }
        if (pattern.shoppingPattern() != PowerUpPattern.NO_SHOPPING_SPREE) {
            throw new IllegalArgumentException(
                    "Standard30 has no Shopping Spree; shoppingPattern must be 0: " + pattern.shoppingPattern());
        }
        if (pattern.instaKillPattern() != pattern.maxAmmoPattern()) {
            throw new IllegalArgumentException(
                    "Standard30 locks Insta Kill and Max Ammo together; got Insta Kill "
                            + pattern.instaKillPattern() + " with Max Ammo " + pattern.maxAmmoPattern());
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

    /** Standard30 never schedules Shopping Spree: always an empty list for a legal pattern. */
    @Override
    public List<Integer> shoppingSpreeRounds(final PowerUpPattern pattern) {
        requirePattern(pattern);
        return List.of();
    }

    @Override
    public List<Integer> bossRounds() {
        return BOSS_ROUNDS;
    }

    @Override
    public List<Integer> clearRounds() {
        return CLEAR_ROUNDS;
    }

    @Override
    public boolean isBossRound(final int round) {
        return BOSS_ROUNDS.contains(round);
    }

    @Override
    public boolean clearsPowerUps(final int round) {
        return CLEAR_ROUNDS.contains(round);
    }

    @Override
    public List<PowerUpKind> randomDropPool() {
        return RANDOM_DROP_POOL;
    }

    /**
     * Scheduled power-ups for {@code round} under the shared {@code pattern}:
     * Insta Kill then Max Ammo (the §0.3 table order); never Shopping Spree.
     * Empty for out-of-range rounds, for every clear round (multiples of 5)
     * and for rounds with no scheduled item.
     */
    @Override
    public List<PowerUpKind> dropsForRound(final int round, final PowerUpPattern pattern) {
        requirePattern(pattern);
        if (round < MIN_ROUND || round > MAX_ROUND || clearsPowerUps(round)) {
            return List.of();
        }
        final List<PowerUpKind> drops = new ArrayList<>(2);
        if (instaKillRounds(pattern).contains(round)) {
            drops.add(PowerUpKind.INSTA_KILL);
        }
        if (maxAmmoRounds(pattern).contains(round)) {
            drops.add(PowerUpKind.MAX_AMMO);
        }
        return List.copyOf(drops);
    }

    /** Convenience overload taking the locked pattern number 1 or 2. */
    public List<PowerUpKind> dropsForRound(final int round, final int patternNumber) {
        return dropsForRound(round, patternFor(patternNumber));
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
