package io.github.zombiesaa.core.content;

/**
 * Pure balance table for the ULTIMATE PERK (2026-12-22 user request;
 * 2026-12-23 price revision from {@code price new.csv}).
 *
 * <p>The perk has five tiers and is unlocked only after the 4/4 diamond
 * armour set has been completed ({@link ArmorTier#DIAMOND_CHESTPLATE}). Both
 * the next-tier price and the global outgoing-damage bonus scale with the
 * current number of non-quit session participants (clamped to 1..4). The
 * bonus is a damage increase: tier I at one player is +40%, tier V is +200%.
 * The values are stored as integer percentages and converted to a multiplier
 * only at the damage boundary.</p>
 *
 * <p>2026-12-23 prices keep the damage bonuses unchanged and scale exactly
 * Quads 1.0 / Trios 1.5 / Duos 2.0 / Solo 4.0, so at every tier the gold cost
 * per 1% damage bonus is identical across all four party sizes. Five-tier
 * totals: Quads 95K, Trios 142.5K, Duos 190K, Solo 380K.</p>
 *
 * <p>No Bukkit types are used here so the price/damage matrix can be tested
 * without a server.</p>
 */
public final class UltimatePerkRules {
    /** Highest purchasable tier (the table uses I..V). */
    public static final int MAX_TIER = 5;

    /**
     * Next-tier costs indexed by {@code [playerCount - 1][currentTier]}, where
     * {@code currentTier} is 0 for an unowned perk (buying tier I) through 4
     * (buying tier V). Each row is ordered 1/2/3/4 players.
     */
    private static final long[][] TIER_COSTS = {
            {10_000L, 20_000L, 50_000L, 100_000L, 200_000L},   // 1 player  (Solo, x4.0, total 380K)
            {5_000L, 10_000L, 25_000L, 50_000L, 100_000L},     // 2 players (Duos, x2.0, total 190K)
            {3_750L, 7_500L, 18_750L, 37_500L, 75_000L},       // 3 players (Trios, x1.5, total 142.5K)
            {2_500L, 5_000L, 12_500L, 25_000L, 50_000L}        // 4 players (Quads, x1.0, total 95K)
    };

    /**
     * Global damage bonus percentages indexed by
     * {@code [playerCount - 1][tier - 1]} for tiers I..V.
     */
    private static final int[][] TIER_BONUS_PERCENT = {
            {40, 80, 120, 160, 200}, // 1 player
            {20, 40, 60, 80, 100},   // 2 players
            {15, 30, 45, 60, 75},    // 3 players
            {10, 20, 30, 40, 50}     // 4 players
    };

    private UltimatePerkRules() {
    }

    /** Clamp an arbitrary participant count to the four published player-count rows. */
    public static int playerCount(final int rawCount) {
        return Math.max(1, Math.min(4, rawCount));
    }

    /**
     * Price of the next tier at the current participant count.
     *
     * @param playerCount current non-quit session participants (clamped to 1..4)
     * @param currentTier owned tier, 0 when the perk is not owned yet
     * @return the next tier cost, or {@code -1} when tier V is already owned
     */
    public static long nextTierCost(final int playerCount, final int currentTier) {
        final int tier = Math.max(0, Math.min(MAX_TIER, currentTier));
        if (tier >= MAX_TIER) {
            return -1L;
        }
        return TIER_COSTS[playerCount(playerCount) - 1][tier];
    }

    /**
     * Global damage bonus in percent for the owned tier (0 for no perk).
     */
    public static int bonusPercent(final int playerCount, final int tier) {
        final int owned = Math.max(0, Math.min(MAX_TIER, tier));
        if (owned == 0) {
            return 0;
        }
        return TIER_BONUS_PERCENT[playerCount(playerCount) - 1][owned - 1];
    }

    /** Global outgoing damage multiplier: 1.00 at tier 0, 1.40..3.00 at tier I..V. */
    public static double damageMultiplier(final int playerCount, final int tier) {
        return 1.0 + bonusPercent(playerCount, tier) / 100.0;
    }

    /** True exactly when the player's armour ladder has reached the complete 4/4 diamond set. */
    public static boolean isUnlocked(final ArmorTier armorTier) {
        return armorTier == ArmorTier.DIAMOND_CHESTPLATE;
    }
}
