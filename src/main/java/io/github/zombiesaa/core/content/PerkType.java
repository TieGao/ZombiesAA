package io.github.zombiesaa.core.content;

/**
 * The five original Alien Arcadium Bumper-Cars vending-machine perks plus the
 * custom ULTIMATE PERK (2026-12-22 user request). Pure data.
 *
 * <p>Prices follow the A-level 2026-12-20 Sell Machine capture
 * ({@code 06_资料来源/2026-12-20_三份抓包数据整理归类.md} §2):
 * Speed 500 / Frozen Bullets 1000 / Quick Fire 1000 / Fast Revive 500 and
 * Extra Health's ten tiers. There is a local source conflict for Extra Health's
 * first tier (500 here vs 1000 in one summary table); this implementation
 * follows the explicit HANDOFF list 500,1000,2000,5000,10000,20000,50000,
 * 100000,100000,100000.</p>
 *
 * <p>2026-12-20 in-game chat screenshot: the perk's display name is
 * <b>Fast Revive</b> ({@code You activated Fast Revive Perk!}); its id stays
 * {@code quick_revive} (map config / PDC / tests keep using the id).</p>
 */
public enum PerkType {
    SPEED("speed", "Speed", 500L, false),
    FROZEN_BULLETS("frozen_bullets", "Frozen Bullets", 1_000L, false),
    QUICK_FIRE("quick_fire", "Quick Fire", 1_000L, false),
    QUICK_REVIVE("quick_revive", "Fast Revive", 500L, false),
    EXTRA_HEALTH("extra_health", "Extra Health", 500L, true),
    /**
     * Custom five-tier global damage perk. Its price and bonus depend on the
     * current session's participant count, so callers must use
     * {@link #costForNextTier(int, int)} with the live count. The one-arg
     * overload is kept only as a deterministic 4-player fallback for
     * static/legacy display paths.
     */
    ULTIMATE("ultimate", "Ultimate", 2_500L, true);

    /** Maximum Extra Health tiers in AA. */
    public static final int MAX_EXTRA_HEALTH_TIER = 10;

    /** Cost of each successive Extra Health tier (index = current tier 0..9). */
    private static final long[] EXTRA_HEALTH_COSTS = {
            500L, 1_000L, 2_000L, 5_000L, 10_000L,
            20_000L, 50_000L, 100_000L, 100_000L, 100_000L
    };

    private final String id;
    private final String displayName;
    private final long baseCost;
    private final boolean tiered;

    PerkType(final String id, final String displayName, final long baseCost, final boolean tiered) {
        this.id = id;
        this.displayName = displayName;
        this.baseCost = baseCost;
        this.tiered = tiered;
    }

    public String getId() {
        return id;
    }

    public String getDisplayName() {
        return displayName;
    }

    public long getBaseCost() {
        return baseCost;
    }

    public boolean isTiered() {
        return tiered;
    }

    /** Maximum owned tier for this perk (1 for a normal one-off perk). */
    public int maxTier() {
        if (this == EXTRA_HEALTH) {
            return MAX_EXTRA_HEALTH_TIER;
        }
        if (this == ULTIMATE) {
            return UltimatePerkRules.MAX_TIER;
        }
        return 1;
    }

    /**
     * Price of the next purchase for a player whose current Extra Health tier
     * is {@code currentTier}. For non-tiered perks this is simply the base
     * price. Returns {@code -1} when Extra Health is already at tier 10.
     */
    public long costForNextTier(final int currentTier) {
        if (this == ULTIMATE) {
            // A deterministic fallback for callers without a session (static
            // hologram helpers/tests). Live purchases use the two-arg form.
            return UltimatePerkRules.nextTierCost(4, currentTier);
        }
        if (!tiered) {
            return baseCost;
        }
        final int tier = Math.max(0, Math.min(MAX_EXTRA_HEALTH_TIER, currentTier));
        return tier >= MAX_EXTRA_HEALTH_TIER ? -1L : EXTRA_HEALTH_COSTS[tier];
    }

    /**
     * Live next-tier price. Only ULTIMATE depends on the player count; the
     * original perks keep their published fixed prices.
     */
    public long costForNextTier(final int currentTier, final int playerCount) {
        if (this == ULTIMATE) {
            return UltimatePerkRules.nextTierCost(playerCount, currentTier);
        }
        return costForNextTier(currentTier);
    }

    public static PerkType byId(final String id) {
        if (id == null) {
            return null;
        }
        for (final PerkType perk : values()) {
            if (perk.id.equals(id)) {
                return perk;
            }
        }
        return null;
    }
}
