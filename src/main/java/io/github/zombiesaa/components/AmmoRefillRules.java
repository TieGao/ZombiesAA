package io.github.zombiesaa.components;

import io.github.zombiesaa.weapon.WeaponFamily;
import io.github.zombiesaa.weapon.WeaponState;
import io.github.zombiesaa.weapon.WeaponType;

/**
 * Pure rules for the Park Entrance generic Ammo Refill point and the
 * round-dependent ammo refill price shared by the Rifle and Shotgun shops.
 * No Bukkit types and no clock.
 *
 * <h2>Price table (AA archive)</h2>
 * <ul>
 *   <li>Rounds 1–20: 400 G</li>
 *   <li>Rounds 21–40: 500 G</li>
 *   <li>Round 41+: 600 G</li>
 * </ul>
 * Rounds outside 1..N (e.g. an unstarted round 0) fall into the first bracket.
 *
 * <h2>Which weapons the generic point refills</h2>
 * Every owned firearm ({@link WeaponType#isFirearm()}) except the Rifle and
 * Shotgun families ({@link WeaponFamily#RIFLE}, {@link WeaponFamily#SHOTGUN})
 * — those two families have their own Park Entrance purchase/ammo shops. The
 * Pistol and every Lucky-Chest gun / Ultimate / upgraded variant (including
 * Ultimate Rifle / Ultimate Shotgun, which belong to the excluded families)
 * are therefore covered by the family check, not by a hard-coded form list.
 * Melee weapons (Knife, Puncher) are not firearms and have unlimited ammo.
 */
public final class AmmoRefillRules {
    /** Rounds 1–20 price for a full ammo refill. */
    public static final long EARLY_ROUND_COST = 400L;
    /** Rounds 21–40 price for a full ammo refill. */
    public static final long MID_ROUND_COST = 500L;
    /** Round 41+ price for a full ammo refill. */
    public static final long LATE_ROUND_COST = 600L;
    /** Last round of the 400 G bracket (inclusive). */
    public static final int EARLY_LAST_ROUND = 20;
    /** Last round of the 500 G bracket (inclusive). */
    public static final int MID_LAST_ROUND = 40;

    private AmmoRefillRules() {
    }

    /**
     * Price of one full ammo refill in {@code round}: 400 G for rounds 1–20,
     * 500 G for rounds 21–40 and 600 G for round 41 and later.
     */
    public static long costForRound(final int round) {
        if (round <= EARLY_LAST_ROUND) {
            return EARLY_ROUND_COST;
        }
        if (round <= MID_LAST_ROUND) {
            return MID_ROUND_COST;
        }
        return LATE_ROUND_COST;
    }

    /**
     * Short price text for the Ammo Refill hologram in {@code round}, e.g.
     * {@code "400 G"}. The hologram shows only the price the next click costs,
     * so it follows the round live instead of printing the whole 400–600 G
     * range (2026-12-19 feedback: no long wall of text).
     */
    public static String priceLabel(final int round) {
        return costForRound(round) + " G";
    }

    /** Whether a family is excluded from the generic Ammo Refill point. */
    public static boolean isExcludedFamily(final WeaponFamily family) {
        return family == WeaponFamily.RIFLE || family == WeaponFamily.SHOTGUN;
    }

    /**
     * Whether {@code type} is refilled by the generic Ammo Refill point: any
     * firearm whose family is neither Rifle nor Shotgun. Null, melee and
     * unlimited-ammo forms return {@code false}.
     */
    public static boolean isEligible(final WeaponType type) {
        return type != null && type.isFirearm() && !isExcludedFamily(type.getFamily());
    }

    /** Whether {@code state} has any missing magazine or reserve ammo. */
    public static boolean needsRefill(final WeaponState state) {
        if (state == null || state.getType().isInfiniteAmmo()) {
            return false;
        }
        final WeaponType type = state.getType();
        return state.getAmmoInMagazine() < type.getMagazineSize()
                || state.getReserveAmmo() < type.getReserveAmmo();
    }
}
