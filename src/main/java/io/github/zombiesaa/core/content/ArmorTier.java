package io.github.zombiesaa.core.content;

/**
 * Alien Arcadium's sequential seven-step armor ladder. Pure data; no Bukkit
 * types so the purchase rules can be tested without a server.
 *
 * <p>Source: {@code 02_数值表/护甲Perk与怪物Boss表.md} §一 (AA ladder).
 * Each tier can only be bought after the previous one. The first three tiers
 * replace the whole set; the last four add one diamond piece each.</p>
 */
public enum ArmorTier {
    LEATHER_SET("leather_set", "Leather Set", 500L, 1),
    GOLD_SET("gold_set", "Gold Set", 1_000L, 2),
    IRON_SET("iron_set", "Iron Set", 2_000L, 3),
    DIAMOND_BOOTS("diamond_boots", "Diamond Boots", 5_000L, 4),
    DIAMOND_HELMET("diamond_helmet", "Diamond Helmet", 10_000L, 5),
    DIAMOND_LEGGINGS("diamond_leggings", "Diamond Leggings", 20_000L, 6),
    DIAMOND_CHESTPLATE("diamond_chestplate", "Diamond Chestplate", 100_000L, 7);

    private final String id;
    private final String displayName;
    private final long cost;
    private final int order;

    ArmorTier(final String id, final String displayName, final long cost, final int order) {
        this.id = id;
        this.displayName = displayName;
        this.cost = cost;
        this.order = order;
    }

    public String getId() {
        return id;
    }

    public String getDisplayName() {
        return displayName;
    }

    /**
     * Name used in the armor-shop purchase chat line. The three whole-set
     * tiers read {@code Leather Armor} / {@code Gold Armor} / {@code Iron
     * Armor} (the original AA chat wording); the four diamond pieces keep
     * their piece names ({@code Diamond Boots}, etc.). The hologram keeps
     * using {@link #getDisplayName()}, so those labels stay unchanged.
     */
    public String purchaseDisplayName() {
        return switch (this) {
            case LEATHER_SET -> "Leather Armor";
            case GOLD_SET -> "Gold Armor";
            case IRON_SET -> "Iron Armor";
            default -> displayName;
        };
    }

    public long getCost() {
        return cost;
    }

    /** 1-based position in the ladder (Leather=1 ... Diamond Chestplate=7). */
    public int getOrder() {
        return order;
    }

    /** The next tier after {@code current}, or {@code null} when maxed/unknown. */
    public static ArmorTier next(final ArmorTier current) {
        if (current == null) {
            return LEATHER_SET;
        }
        final ArmorTier[] all = values();
        final int index = current.ordinal() + 1;
        return index < all.length ? all[index] : null;
    }

    public static ArmorTier byId(final String id) {
        if (id == null) {
            return null;
        }
        for (final ArmorTier tier : values()) {
            if (tier.id.equals(id)) {
                return tier;
            }
        }
        return null;
    }
}
