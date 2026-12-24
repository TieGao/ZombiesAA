package io.github.zombiesaa.components;
import io.github.zombiesaa.core.content.PowerUpType;

import io.github.zombiesaa.core.map.PowerUpKind;
import io.github.zombiesaa.core.map.PowerUpPattern;
import io.github.zombiesaa.core.map.PowerUpPolicy;
import io.github.zombiesaa.core.map.rules.AlienArcadiumPowerUpPolicy;

import java.util.ArrayList;
import java.util.List;
import java.util.random.RandomGenerator;

/**
 * Alien Arcadium's <b>fixed-round power-up schedule</b> — legacy facade.
 *
 * <p><b>R2-02/P2:</b> the AA tables and logic moved to the pure core class
 * {@link AlienArcadiumPowerUpPolicy} (and the AA rule set exposes it through
 * {@code AlienArcadiumRules.powerUps()}). This class keeps the historical
 * public API — constants, the {@link Pattern} record and every static method
 * — as a thin delegation layer so the many existing tests and callers keep
 * compiling and behaving identically. <b>Do not add schedule data here</b>;
 * edit {@link AlienArcadiumPowerUpPolicy} and this facade follows.</p>
 *
 * <p>Runtime code that must honour the active map (AA vs Standard30) uses
 * {@code MapRules.powerUps()} / {@link PowerUpPolicy} instead of this
 * AA-only facade; {@code PowerUpService} does so since P2.</p>
 *
 * <p>The AA-specific derivation, evidence and [remake] flags live in
 * {@link AlienArcadiumPowerUpPolicy}'s Javadoc: three independently locked
 * patterns (Insta Kill 1–2, Max Ammo 1–2, Shopping Spree 1–3 → 12 equally
 * likely combinations); boss rounds R25/R35/R56/R57/R101; R61–105
 * extrapolation; the per-kill random trio Double Gold / Carpenter / Bonus
 * Gold is never part of a fixed-round drop list.</p>
 */
public final class PowerUpScheduleRules {
    /** First round of an AA game. */
    public static final int MIN_ROUND = AlienArcadiumPowerUpPolicy.MIN_ROUND;
    /** Full-run last round of AA. */
    public static final int MAX_ROUND = AlienArcadiumPowerUpPolicy.MAX_ROUND;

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

    /** The AA core policy (fresh immutable instance; no shared state). */
    private static PowerUpPolicy policy() {
        return AlienArcadiumPowerUpPolicy.create();
    }

    /**
     * Rolls the whole-game locked schedule once at game start. The three
     * patterns are rolled independently and uniformly: Insta Kill 1–2 × Max
     * Ammo 1–2 × Shopping Spree 1–3 → 12 equally likely combinations.
     * Delegates to {@link AlienArcadiumPowerUpPolicy#rollPattern(RandomGenerator)}.
     */
    public static Pattern rollPattern(final RandomGenerator random) {
        final PowerUpPattern rolled = policy().rollPattern(random);
        return new Pattern(rolled.instaKillPattern(), rolled.maxAmmoPattern(), rolled.shoppingPattern());
    }

    /** True for an AA boss round: no power-up spawns and floor drops are cleared. */
    public static boolean isBossRound(final int round) {
        return policy().clearsPowerUps(round);
    }

    /** The five boss rounds of the AA archive (R25, R35, R56, R57, R101). */
    public static List<Integer> bossRounds() {
        return policy().bossRounds();
    }

    /**
     * Insta Kill rounds for the locked {@code instaKillPattern} (1 or 2).
     * Pattern 1 ends after R23; pattern 2 ends after R21. Sorted, immutable.
     */
    public static List<Integer> instaKillRounds(final int instaKillPattern) {
        if (instaKillPattern < 1 || instaKillPattern > 2) {
            throw new IllegalArgumentException("instaKillPattern must be 1 or 2: " + instaKillPattern);
        }
        return policy().instaKillRounds(new PowerUpPattern(instaKillPattern, 1, 1));
    }

    /**
     * Max Ammo rounds for the locked {@code maxAmmoPattern} (1 or 2): pattern
     * 1 = early 2,5,8,12,16 then every round ending in 1 or 6; pattern 2 =
     * early 3,6,9,13,17 then every round ending in 2 or 7. Sorted, immutable.
     */
    public static List<Integer> maxAmmoRounds(final int maxAmmoPattern) {
        if (maxAmmoPattern < 1 || maxAmmoPattern > 2) {
            throw new IllegalArgumentException("maxAmmoPattern must be 1 or 2: " + maxAmmoPattern);
        }
        return policy().maxAmmoRounds(new PowerUpPattern(1, maxAmmoPattern, 1));
    }

    /**
     * Shopping Spree rounds for the locked variant (1 = rounds ending in 5,
     * 2 = ending in 6, 3 = ending in 7), always excluding boss rounds. Sorted,
     * immutable.
     */
    public static List<Integer> shoppingSpreeRounds(final int shoppingPattern) {
        if (shoppingPattern < 1 || shoppingPattern > 3) {
            throw new IllegalArgumentException("shoppingPattern must be 1, 2 or 3: " + shoppingPattern);
        }
        return policy().shoppingSpreeRounds(new PowerUpPattern(1, 1, shoppingPattern));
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
        // Preserve the historical order of checks: an out-of-range / boss
        // round yields an empty list before the pattern arguments are
        // validated (e.g. dropsForRound(0, 1, 1, 4) == []).
        if (round < MIN_ROUND || round > MAX_ROUND || isBossRound(round)) {
            return List.of();
        }
        final List<PowerUpKind> kinds = policy().dropsForRound(round,
                new PowerUpPattern(instaKillPattern, maxAmmoPattern, shoppingPattern));
        final List<PowerUpType> drops = new ArrayList<>(kinds.size());
        for (final PowerUpKind kind : kinds) {
            final PowerUpType type = PowerUpType.byId(kind.id());
            if (type == null) {
                throw new IllegalStateException("No PowerUpType for core PowerUpKind " + kind);
            }
            drops.add(type);
        }
        return List.copyOf(drops);
    }
}
