package io.github.zombiesaa.game;

/**
 * Pure combat-number rules shared by the runtime and the dependency-free
 * self-tests.
 *
 * <h2>Critical hits</h2>
 * The local Wiki/NamuWiki notes describe the original critical as "the bullet
 * direction is slightly upward", without publishing an angle threshold. The
 * runtime therefore uses a deliberately small, documented {@code [remake]}
 * threshold: a firearm shot whose aim vector has {@code y >= 0.03} (about 1.72
 * degrees upward) is a critical. Critical hits deal 1.5x damage and pay 1.5x
 * gold, floored like every other gold calculation. With Golden Bullets the
 * critical hit pays an additional +3 gold. Horizontal/downward shots are
 * unchanged from the accepted M3-0 behaviour.
 */
public final class CombatRules {
    /** Minimum upward component of the aim vector for a critical shot (about 1.72 degrees up). */
    public static final double CRIT_MIN_AIM_Y = 0.03;

    /** Critical damage/gold multiplier in percent. */
    public static final long CRIT_PERCENT = 150L;

    /** Extra gold paid on a critical hit while Golden Bullets is owned. */
    public static final long GOLDEN_BULLETS_CRIT_BONUS = 3L;

    /**
     * Frozen Bullets slow duration in milliseconds. The original only says
     * "slowed by 25% for several seconds"; 4 seconds is a {@code [remake]}
     * duration.
     */
    public static final long FROZEN_BULLETS_DURATION_MILLIS = 4_000L;

    /**
     * Flame Bullets / Flamethrower burn duration in milliseconds.
     * {@code [remake]} duration: the original does not publish a fixed value.
     */
    public static final long FLAME_BURN_DURATION_MILLIS = 5_000L;

    private CombatRules() {
    }

    /**
     * Whether a firearm shot aimed with the given vertical aim component is a
     * critical hit under the documented approximation.
     */
    public static boolean isCriticalShot(final double aimY) {
        return aimY >= CRIT_MIN_AIM_Y;
    }

    /**
     * Scales a base damage value by the critical multiplier (1.5x).
     *
     * @param baseDamage non-negative base damage
     * @return critical damage, or the unchanged value when negative input is
     *         passed (never used by the runtime; defensive for callers)
     */
    public static double criticalDamage(final double baseDamage) {
        if (baseDamage <= 0.0) {
            return Math.max(0.0, baseDamage);
        }
        return baseDamage * ((double) CRIT_PERCENT / 100.0);
    }

    /**
     * Gold for one landed projectile before the session's Double Gold
     * multiplier is applied. On a critical hit the base is multiplied by
     * 1.5 and floored; Golden Bullets then adds +3. A non-critical hit is
     * exactly {@code baseHitGold}, preserving the M3-0 numbers (Pistol 10,
     * Rifle 7, Shotgun 8 per pellet, Knife 10).
     */
    public static long hitGold(final long baseHitGold, final boolean critical,
                               final boolean goldenBullets) {
        if (baseHitGold < 0L) {
            throw new IllegalArgumentException("baseHitGold must be >= 0: " + baseHitGold);
        }
        if (!critical) {
            return baseHitGold;
        }
        final long scaled = GameRules.applyPercent(baseHitGold, CRIT_PERCENT);
        if (!goldenBullets) {
            return scaled;
        }
        return scaled > Long.MAX_VALUE - GOLDEN_BULLETS_CRIT_BONUS
                ? Long.MAX_VALUE : scaled + GOLDEN_BULLETS_CRIT_BONUS;
    }

    /** Applies a percentage to a base fire interval, floored, never negative. */
    public static long intervalMillis(final long baseMillis, final long percent) {
        return GameRules.applyPercent(Math.max(0L, baseMillis), Math.max(0L, percent));
    }
}
