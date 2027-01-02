package io.github.zombiesaa.components;

import io.github.zombiesaa.core.session.GamePlayer;
import io.github.zombiesaa.core.session.WeaponState;
import io.github.zombiesaa.core.content.WeaponType;

/**
 * Pure rules for the Park Entrance generic Ammo Refill point and the fixed
 * weapon-shop ammo refill price. No Bukkit types and no clock.
 *
 * <h2>Generic Ammo Refill point (2026-12-19 latest feedback)</h2>
 * <ul>
 *   <li><b>Individual Weapon Refill</b>: the player must hold the firearm they
 *       want refilled ({@link #heldRefillTarget}); only that one weapon state
 *       has its magazine + reserve refilled, and the price is charged once.</li>
 *   <li><b>Flat rate across weapons</b>: the price only depends on the round —
 *       {@link #costForRound(int)}: rounds 1–20 = 400 G, rounds 21–40 = 500 G,
 *       round 41+ = 600 G — never on the family, upgrade tier or purchase
 *       count. Rounds outside 1..N (e.g. an unstarted round 0) fall into the
 *       first bracket.</li>
 *   <li>Every firearm family is accepted, including the Rifle and Shotgun
 *       families and their Ultimate forms ({@link #isEligible}); the old
 *       Rifle/Shotgun exclusion was removed. Melee weapons (Knife, Puncher) are
 *       not firearms and have unlimited ammo.</li>
 * </ul>
 *
 * <h2>Weapon-shop ammo refill</h2>
 * The Rifle/Shotgun shops refill only the family's held gun once the player
 * owns the family, for the flat {@link #WEAPON_SHOP_REFILL_COST} (400 G) —
 * deliberately not the round bracket above.
 */
public final class AmmoRefillRules {
    /** Rounds 1–20 price for one generic Ammo Refill. */
    public static final long EARLY_ROUND_COST = 400L;
    /** Rounds 21–40 price for one generic Ammo Refill. */
    public static final long MID_ROUND_COST = 500L;
    /** Round 41+ price for one generic Ammo Refill. */
    public static final long LATE_ROUND_COST = 600L;
    /** Last round of the 400 G bracket (inclusive). */
    public static final int EARLY_LAST_ROUND = 20;
    /** Last round of the 500 G bracket (inclusive). */
    public static final int MID_LAST_ROUND = 40;
    /**
     * Fixed price (400 G) of the ammo refill at a player's own weapon shop
     * (Rifle / Shotgun shop) once that player owns the family. Independent of
     * {@link #costForRound(int)} and of the round.
     */
    public static final long WEAPON_SHOP_REFILL_COST = 400L;

    private AmmoRefillRules() {
    }

    /**
     * Price of one generic Ammo Refill in {@code round}: 400 G for rounds
     * 1–20, 500 G for rounds 21–40 and 600 G for round 41 and later. The same
     * flat price applies to every firearm family and upgrade tier.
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

    /**
     * Whether {@code type} can be refilled by the generic Ammo Refill point:
     * any firearm, regardless of family or upgrade tier (Rifle, Shotgun and
     * their Ultimates included). Null and melee/unlimited-ammo forms return
     * {@code false}.
     */
    public static boolean isEligible(final WeaponType type) {
        return type != null && type.isFirearm();
    }

    /**
     * The single weapon state the generic Ammo Refill point acts on for a
     * player holding {@code heldType} — the type of the tagged item in that
     * player's main hand ({@code null} for an empty hand or any untagged
     * placeholder item). Returns {@code null} when the held item is not a
     * refillable firearm (empty hand, Knife, Puncher, ...), in which case the
     * machine asks the player to hold a weapon and charges nothing.
     */
    public static WeaponState heldRefillTarget(final WeaponType heldType, final GamePlayer gp) {
        if (gp == null || !isEligible(heldType)) {
            return null;
        }
        return gp.getWeapon(heldType);
    }

    /** Whether {@code state} has any missing magazine or reserve ammo. */
    public static boolean needsRefill(final WeaponState state) {
        if (state == null || state.getType().isInfiniteAmmo()) {
            return false;
        }
        final WeaponType type = state.getType();
        return state.getAmmoInMagazine() < state.getMaxMagazineSize()
                || state.getReserveAmmo() < state.getMaxReserveAmmo();
    }
}
