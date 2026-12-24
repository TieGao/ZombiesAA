package io.github.zombiesaa.core.session;

import java.math.BigInteger;

/**
 * Pure economy/number rules shared by the game core. No Bukkit/Paper types.
 *
 * <p>Source for the defaults: HANDOFF.md section 4.1 and
 * {@code 02_数值表/武器数值表.md} -- a normal kill pays 10 G, repairing one
 * window board pays 10 G, round 1 is the initial round and the default door
 * price is 1500 G. All gold awards pass through the session's
 * {@code goldMultiplierPercent} and are floored; see
 * {@link #applyPercent(long, long)}.</p>
 */
public final class GameRules {
    /**
     * Legacy M2 flat kill bonus (10 G), retained for the older pure-test/API
     * contract. The runtime does not use it any more: AA pays hit gold per
     * projectile/pellet via {@link GameSession#awardWeaponHitGold(java.util.UUID, long)}
     * and records kills with a zero base reward.
     */
    public static final long KILL_GOLD = 10L;

    /** Base gold for repairing one window board at 100% multiplier. */
    public static final long WINDOW_REPAIR_GOLD = 10L;

    /** Round number a fresh session starts on. */
    public static final int INITIAL_ROUND = 1;

    /** Default (AA) door price in gold. */
    public static final long DEFAULT_DOOR_COST = 1500L;

    /** Neutral multiplier: 100% pays the base amount. 200 = double gold. */
    public static final long DEFAULT_GOLD_MULTIPLIER_PERCENT = 100L;

    private GameRules() {
    }

    /**
     * Scales {@code base} by {@code percent} and floors the result:
     * {@code floor(base * percent / 100)}. Both arguments must be {@code >= 0}.
     *
     * <p>Examples: {@code applyPercent(10, 200) == 20},
     * {@code applyPercent(15, 150) == 22}, {@code applyPercent(10, 0) == 0}.</p>
     *
     * <p>The product is computed with {@link BigInteger}, so intermediate
     * overflow cannot wrap. A result larger than {@link Long#MAX_VALUE}
     * saturates at {@link Long#MAX_VALUE}.</p>
     *
     * @param base    non-negative base amount
     * @param percent non-negative multiplier in percent (100 = unchanged)
     * @return floored, non-negative scaled amount
     * @throws IllegalArgumentException if either argument is negative
     */
    public static long applyPercent(final long base, final long percent) {
        if (base < 0L) {
            throw new IllegalArgumentException("base must be >= 0: " + base);
        }
        if (percent < 0L) {
            throw new IllegalArgumentException("percent must be >= 0: " + percent);
        }
        final BigInteger scaled = BigInteger.valueOf(base)
                .multiply(BigInteger.valueOf(percent))
                .divide(BigInteger.valueOf(100L));
        final BigInteger max = BigInteger.valueOf(Long.MAX_VALUE);
        return scaled.compareTo(max) > 0 ? Long.MAX_VALUE : scaled.longValue();
    }
}
