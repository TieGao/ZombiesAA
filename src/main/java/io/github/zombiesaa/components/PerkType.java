package io.github.zombiesaa.components;

/**
 * The five Alien Arcadium Bumper-Cars vending-machine perks. Pure data.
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
    EXTRA_HEALTH("extra_health", "Extra Health", 500L, true);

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

    /**
     * Price of the next purchase for a player whose current Extra Health tier
     * is {@code currentTier}. For non-tiered perks this is simply the base
     * price. Returns {@code -1} when Extra Health is already at tier 10.
     */
    public long costForNextTier(final int currentTier) {
        if (!tiered) {
            return baseCost;
        }
        final int tier = Math.max(0, Math.min(MAX_EXTRA_HEALTH_TIER, currentTier));
        return tier >= MAX_EXTRA_HEALTH_TIER ? -1L : EXTRA_HEALTH_COSTS[tier];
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
