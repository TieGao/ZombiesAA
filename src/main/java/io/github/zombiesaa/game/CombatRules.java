package io.github.zombiesaa.game;

/**
 * Pure combat-number rules shared by the runtime and the dependency-free
 * self-tests.
 *
 * <h2>Critical hits</h2>
 * The local Wiki/NamuWiki notes describe the original critical as "the bullet
 * direction is slightly upward", without publishing an angle threshold.
 * 2026-12-20 user feedback: "暴击应当改成随子弹发射角度暴击 而不是指针；原作中
 * 霰弹枪是可以打出暴击+非暴击的伤害的" — the critical roll follows the
 * <b>projectile's own launch direction (after the weapon's spread)</b>, not the
 * player's crosshair aim. The runtime uses a deliberately small, documented
 * {@code [remake]} threshold: a projectile whose own direction vector (after
 * spread) has {@code y >= 0.03} (about 1.72 degrees upward) is a critical; the
 * {@code 0.03} is tested against the direction vector's vertical component
 * ({@code dir.getY()}), never against the aim/crosshair vector. Critical hits
 * deal 1.5x damage and pay 1.5x gold, floored like every other gold
 * calculation. With Golden Bullets the critical hit pays an additional +3
 * gold. Horizontal/downward directions are unchanged from the accepted M3-0
 * behaviour.
 *
 * <p><b>Per-weapon granularity (2026-12-20):</b> a Shotgun / Ultimate Shotgun
 * / Double Barrel Shotgun rolls <b>every pellet</b> from its own spread
 * direction, so one trigger pull can mix critical and non-critical pellets
 * (e.g. {@code +12 Gold (Critical Hit)} and {@code +8 Gold} chat lines);
 * Rainbow Rifle / Ultimate Pistol roll <b>each burst round</b> from that
 * round's own spread direction; the Flamethrower samples <b>one random cone
 * direction per trigger pull</b>; zero-spread weapons (Pistol, Rifle, Gold
 * Digger, Zombie Zapper) have {@code direction == aim}, so their direction's
 * y component equals the aim's y component.</p>
 */
public final class CombatRules {
    /** Minimum upward y component of the projectile's own direction (after spread) for a critical hit (about 1.72 degrees up). */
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
     * Whether a projectile travelling in a direction whose vertical component
     * is {@code directionY} is a critical hit under the documented
     * approximation. Callers pass the projectile's OWN post-spread direction
     * ({@code direction.getY()}); for zero-spread weapons that equals the
     * aim's y. The value is never the crosshair aim's y for a spread shot.
     */
    public static boolean isCriticalShot(final double directionY) {
        return directionY >= CRIT_MIN_AIM_Y;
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

    /**
     * Damage of one pellet / projectile whose own launch direction has vertical
     * component {@code directionY}: 1.5x the base for a critical direction
     * ({@link #isCriticalShot(double)}), the unchanged base otherwise. This is
     * the pure per-projectile roll used by the Shotgun (each pellet after its
     * own spread), the Rainbow Rifle (each round's own direction) and the
     * Flamethrower (the sampled jet direction).
     */
    public static double pelletDamageFor(final double baseDamage, final double directionY) {
        return isCriticalShot(directionY) ? criticalDamage(baseDamage) : baseDamage;
    }

    /**
     * Hit gold of one pellet / projectile whose own launch direction has
     * vertical component {@code directionY}: {@link #hitGold(long, boolean, boolean)}
     * with the critical flag rolled from that direction (Golden Bullets is not
     * part of these weapon hit-gold awards, so the bonus flag is false).
     */
    public static long pelletHitGoldFor(final long baseHitGold, final double directionY) {
        return hitGold(baseHitGold, isCriticalShot(directionY), false);
    }

    /** Applies a percentage to a base fire interval, floored, never negative. */
    public static long intervalMillis(final long baseMillis, final long percent) {
        return GameRules.applyPercent(Math.max(0L, baseMillis), Math.max(0L, percent));
    }
}
