package io.github.zombiesaa.components;

import io.github.zombiesaa.weapon.WeaponType;

/**
 * Pure catalogue rules for the Park Entrance Rifle / Shotgun shops
 * ({@code weapon_shop} components). No Bukkit types.
 *
 * <h2>Price provenance</h2>
 * Both AA Park Entrance shops sell their base gun for 500 G (Shotgun 500 G,
 * Rifle 500 G; the local archive also lists a 400 G alternative for the
 * Rifle — this remake follows the primary 500 G value, which is also the
 * default configured with {@code cost: 500} in {@code maps/aa.yml}). Once
 * the family is owned, the shop instead refills it for the round-dependent
 * ammo price from {@link AmmoRefillRules#costForRound(int)} (400/500/600 G),
 * matching the generic Ammo Refill point.
 */
public final class WeaponShopRules {
    /** Default purchase price of a Park Entrance shop base gun (500 G). */
    public static final long DEFAULT_WEAPON_PRICE = 500L;

    private WeaponShopRules() {
    }

    /**
     * Whether {@code type} may be configured as a {@code weapon_shop}
     * {@code weapon:}: a base (upgrade level 0) firearm. Melee forms, unknown
     * ids and already-upgraded forms are rejected; the shop always sells the
     * family's base gun.
     */
    public static boolean isShopWeapon(final WeaponType type) {
        return type != null && type.isFirearm() && type.getUpgradeLevel() == 0;
    }
}
