package io.github.zombiesaa.core.map;

import java.util.List;
import java.util.Map;
import java.util.random.RandomGenerator;

/**
 * Pure strategy interface for one rule set's <b>fixed-round power-up
 * schedule</b>. Implementations depend on the JDK only and hold no mutable
 * state: all queries are deterministic functions of the round and the locked
 * {@link PowerUpPattern}.
 *
 * <p>Two implementations ship with the core:</p>
 * <ul>
 *   <li>{@code AlienArcadiumPowerUpPolicy} — the AA archive's three
 *       independently locked patterns (Insta Kill 1–2, Max Ammo 1–2,
 *       Shopping Spree 1–3 → 12 equally likely combinations); boss rounds
 *       R25/R35/R56/R57/R101; max round 105.</li>
 *   <li>{@code Standard30PowerUpPolicy} — DE/BB/PR's shared R1–R30 table:
 *       one locked pattern 1–2 for both Insta Kill and Max Ammo, no Shopping
 *       Spree; clear rounds are the multiples of 5; core boss rounds are
 *       R10/R20/R30.</li>
 * </ul>
 *
 * <p><b>Meaning of the round queries.</b> {@link #dropsForRound} returns the
 * power-ups that are <i>scheduled</i> for a round, in display order Insta
 * Kill → Max Ammo → Shopping Spree. It returns an empty list on out-of-range
 * rounds, on {@linkplain #clearsPowerUps clear rounds} and on rounds without a
 * scheduled item. The per-kill random drops ({@link #randomDropPool()}) are
 * never part of this list.</p>
 *
 * <p><b>Boss vs clear rounds.</b> {@link #bossRounds()} are the rounds the
 * rule set considers its boss rounds ({@link #isBossRound(int)}).
 * {@link #clearRounds()} / {@link #clearsPowerUps(int)} are the rounds on
 * which scheduled power-ups are suppressed and any power-up still on the
 * floor is removed. They coincide for AA, but not for Standard30, where the
 * Normal/Hard "pseudo-boss" rounds R5/R15/R25 also clear power-ups without a
 * boss spawn. Runtime scheduling code must therefore ask
 * {@link #clearsPowerUps(int)}, not {@link #isBossRound(int)}.</p>
 *
 * <p>All returned lists/maps are immutable. Unknown/invalid arguments are
 * rejected with {@link IllegalArgumentException} (null patterns, patterns
 * illegal for the rule set, null random source).</p>
 */
public interface PowerUpPolicy {

    /** First round for which the schedule is defined (1 for both rule sets). */
    int minRound();

    /** Last round for which the schedule is defined (AA 105; Standard30 30). */
    int maxRound();

    /**
     * Every lock combination this rule set can roll, in deterministic order
     * (AA: 12 combinations, Insta Kill 1–2 × Max Ammo 1–2 × Shopping Spree
     * 1–3; Standard30: the two patterns {@code (1,1,0)} and {@code (2,2,0)}).
     */
    List<PowerUpPattern> patterns();

    /** Number of distinct lock combinations — {@code patterns().size()}. */
    default int patternCount() {
        return patterns().size();
    }

    /**
     * Rolls the whole-game lock once. The roll is uniform over
     * {@link #patterns()} — for AA that is three independent uniform rolls
     * (1–2, 1–2, 1–3) giving 12 equally likely combinations; for Standard30 a
     * single uniform roll (1–2). The {@code random} draws happen in the same
     * order as the legacy AA facade always used.
     *
     * @throws IllegalArgumentException when {@code random} is null
     */
    PowerUpPattern rollPattern(RandomGenerator random);

    /** Whether {@code pattern} is one of the combinations this rule set can roll. */
    boolean isLegalPattern(PowerUpPattern pattern);

    /**
     * Insta Kill rounds for {@code pattern}, ascending and immutable. Empty
     * when the pattern is legal but this rule set never schedules Insta Kill
     * on any round (not the case for AA or Standard30 today).
     */
    List<Integer> instaKillRounds(PowerUpPattern pattern);

    /** Max Ammo rounds for {@code pattern}, ascending and immutable. */
    List<Integer> maxAmmoRounds(PowerUpPattern pattern);

    /**
     * Shopping Spree rounds for {@code pattern}, ascending and immutable.
     * Always empty for rule sets without Shopping Spree.
     */
    List<Integer> shoppingSpreeRounds(PowerUpPattern pattern);

    /**
     * Scheduled power-ups for {@code round} under the locked {@code pattern},
     * in display order Insta Kill → Max Ammo → Shopping Spree. Empty for
     * out-of-range rounds, for {@linkplain #clearsPowerUps(int) clear rounds}
     * and when nothing is scheduled.
     */
    List<PowerUpKind> dropsForRound(int round, PowerUpPattern pattern);

    /**
     * The full schedule for {@code pattern}: one entry for every round from
     * {@link #minRound()} to {@link #maxRound()} in ascending order, each
     * mapped to its (possibly empty) immutable drop list. Unmodifiable,
     * insertion-ordered.
     */
    Map<Integer, List<PowerUpKind>> schedule(PowerUpPattern pattern);

    /**
     * Core boss rounds of this rule set, ascending. AA: R25, R35, R56, R57,
     * R101 (the archive's boss rounds, including the World Ender round).
     * Standard30: R10, R20, R30.
     */
    List<Integer> bossRounds();

    /**
     * Rounds that suppress scheduled power-ups and clear floor drops,
     * ascending. AA: the same five boss rounds. Standard30: R5, R10, R15,
     * R20, R25, R30 (all multiples of 5; includes the Normal/Hard pseudo-boss
     * rounds that clear items without spawning a boss).
     */
    List<Integer> clearRounds();

    /** {@code true} when {@code round} is in {@link #bossRounds()}. */
    boolean isBossRound(int round);

    /** {@code true} when {@code round} is in {@link #clearRounds()}. */
    boolean clearsPowerUps(int round);

    /**
     * Per-kill random-drop candidates, in roll order, for this rule set.
     * Both rule sets currently use the AA trio Double Gold / Carpenter /
     * Bonus Gold; Standard30's pool is a documented placeholder (see the
     * implementation's Javadoc).
     */
    List<PowerUpKind> randomDropPool();
}
