package io.github.zombiesaa.core.content;

/** Kinds of M4 interactive map components. Pure data. */
public enum ComponentType {
    ARMOR_SHOP("armor_shop"),
    PERK_MACHINE("perk_machine"),
    POWER_SWITCH("power_switch"),
    LUCKY_CHEST("lucky_chest"),
    TEAM_MACHINE("team_machine"),
    /** M3 weapon upgrade station: upgrades the held weapon for 1500 G per tier. */
    ULTIMATE_MACHINE("ultimate_machine"),
    /**
     * AA Bumper Cars perk vending machine: one 27-slot menu selling all five
     * AA perks (Speed, Frozen Bullets, Quick Fire, Quick Revive, Extra Health
     * tiers) instead of one perk per machine. Supports an interaction radius.
     */
    PERK_VENDING("perk_vending"),
    /**
     * Park Entrance generic ammo refill point: refills every owned firearm
     * except the Rifle and Shotgun families for a round-dependent price.
     */
    AMMO_REFILL("ammo_refill"),
    /**
     * Park Entrance weapon shop: sells the configured base firearm (Rifle /
     * Shotgun, 500 G) or refills the owned family for the round-dependent
     * ammo price. The weapon key is configured with {@code weapon: <id>}.
     */
    WEAPON_SHOP("weapon_shop");

    private final String id;

    ComponentType(final String id) {
        this.id = id;
    }

    public String getId() {
        return id;
    }

    public static ComponentType byId(final String id) {
        if (id == null) {
            return null;
        }
        for (final ComponentType type : values()) {
            if (type.id.equals(id)) {
                return type;
            }
        }
        return null;
    }
}
