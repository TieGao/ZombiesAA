package io.github.zombiesaa.core.content;

import io.github.zombiesaa.core.content.WeaponType;

import java.util.Collection;

/**
 * Pure catalogue rules for the Park Entrance Rifle / Shotgun shops
 * ({@code weapon_shop} components). No Bukkit types.
 *
 * <h2>Price provenance</h2>
 * Both AA Park Entrance shops sell their base gun for 500 G (Shotgun 500 G,
 * Rifle 500 G; the local archive also lists a 400 G alternative for the
 * Rifle — this remake follows the primary 500 G value, which is also the
 * default configured with {@code cost: 500} in {@code maps/aa.yml}).
 *
 * <h2>After the player already owns the family (2026-12-19 latest feedback)</h2>
 * A player who owns any form of the family — judged from <b>that player's own
 * inventory only</b>; purchases are never shared between players — pays the
 * flat {@link AmmoRefillRules#WEAPON_SHOP_REFILL_COST} (400 G) to refill the
 * one family form they are holding at this shop. The generic round bracket
 * {@link AmmoRefillRules#costForRound(int)} (400/500/600 G) belongs to the
 * generic Ammo Refill point only, never to a weapon shop.
 */
public final class WeaponShopRules {
    /** Default purchase price of a Park Entrance shop base gun (500 G). */
    public static final long DEFAULT_WEAPON_PRICE = 500L;

    private WeaponShopRules() {
    }

    /**
     * Whether {@code type} may be configured as a {@code weapon_shop}
     * {@code weapon:}: a base (upgrade level 0) firearm. Melee forms, unknown
     * ids and already-upgraded forms are rejected; the shop always offers the
     * family's base gun at its base price. The runtime may return a remembered
     * higher form of the same family (Ultimate-tier retention).
     */
    public static boolean isShopWeapon(final WeaponType type) {
        return type != null && type.isFirearm() && type.getUpgradeLevel() == 0;
    }

    /**
     * Whether this player already owns the shop's family: {@code inventoryTypes}
     * is the list of weapon types of the tagged items in <b>that player's own
     * inventory</b> (main hand included). Any form of the family — base,
     * Ultimate or another upgraded tier — counts; {@code null} entries are
     * ignored. Pure: nothing but the arguments is read, so one player's
     * purchase can never leak into another player's decision.
     */
    public static boolean ownsFamily(final WeaponType shopBase, final Collection<WeaponType> inventoryTypes) {
        if (!isShopWeapon(shopBase) || inventoryTypes == null) {
            return false;
        }
        for (final WeaponType type : inventoryTypes) {
            if (type != null && type.getFamily() == shopBase.getFamily()) {
                return true;
            }
        }
        return false;
    }

    /**
     * The single weapon state a weapon shop may refill: the form of the shop's
     * family that is actually in the player's main hand. Returns the held form
     * (the target to refill), or {@code null} when the hand is empty
     * ({@code heldType == null}), holds melee or another family's weapon, or
     * the shop base is invalid — the caller then asks the player to hold the
     * gun and charges nothing.
     */
    public static WeaponType heldFamilyForm(final WeaponType shopBase, final WeaponType heldType) {
        if (!isShopWeapon(shopBase) || heldType == null) {
            return null;
        }
        return heldType.getFamily() == shopBase.getFamily() ? heldType : null;
    }
}
