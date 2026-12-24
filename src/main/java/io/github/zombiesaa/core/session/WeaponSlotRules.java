package io.github.zombiesaa.core.session;

import io.github.zombiesaa.core.map.HotbarPolicy;
import io.github.zombiesaa.core.map.MapRules;
import io.github.zombiesaa.core.content.WeaponType;

import java.util.List;

/**
 * Pure hotbar placement rule for gun acquisition (2026-12-22 user rule).
 *
 * <p>Input {@code gunSlots} is ordered from {@link HotbarLayout#FIRST_GUN_SLOT}
 * to {@link HotbarLayout#LAST_GUN_SLOT}; a {@code null} entry means the slot
 * contains no firearm (air or the "Gun #N" placeholder).</p>
 *
 * <ul>
 *   <li>If the player is holding an empty gun slot, fill that held slot first;</li>
 *   <li>otherwise fill the first empty gun slot from the smallest (lowest
 *       hotbar index) upward;</li>
 *   <li>if there is no empty gun slot, only the gun in the player's held slot
 *       may be replaced; holding a non-gun slot refuses ({@code -1}).</li>
 * </ul>
 *
 * <p>This rule is shared by the weapon shop, Lucky Chest claims, the admin
 * quick menu and debug give-weapon so all acquisition paths agree. It does not
 * decide ammo-refill behaviour: Rifle/Shotgun shop refills still use their
 * existing held-family path.</p>
 */
public final class WeaponSlotRules {
    private WeaponSlotRules() {
    }

    /**
     * Chooses a zero-based hotbar slot for a newly acquired gun, or {@code -1}
     * when every gun slot is occupied and the player is not holding a gun.
     */
    public static int chooseGunSlot(final List<WeaponType> gunSlots, final int heldSlot) {
        // Legacy (AA) behaviour: three gun slots. Kept for existing callers/tests.
        return chooseGunSlot(gunSlots, heldSlot, null, false);
    }

    /**
     * Rules-aware form used by runtime acquisition paths (R2-04): the number
     * of considered gun slots is {@code rules.hotbar().gunSlotCount(hasExtraWeapon)}
     * and the held-slot test uses the same policy. AA (or {@code rules == null})
     * is identical to the legacy three-slot rule; Standard30 allows only two
     * gun slots until Extra Weapon exists, so its third slot is never chosen.
     */
    public static int chooseGunSlot(final List<WeaponType> gunSlots, final int heldSlot,
                                    final MapRules rules, final boolean hasExtraWeapon) {
        if (gunSlots == null) {
            return -1;
        }
        final HotbarPolicy hotbar = rules == null ? HotbarPolicy.alienArcadium() : rules.hotbar();
        final int count = Math.min(hotbar.gunSlotCount(hasExtraWeapon), gunSlots.size());
        if (count <= 0) {
            return -1;
        }
        if (hotbar.isGunSlot(heldSlot, hasExtraWeapon)) {
            final int index = heldSlot - HotbarLayout.FIRST_GUN_SLOT;
            if (index >= 0 && index < count && !isFirearm(gunSlots.get(index))) {
                return heldSlot;
            }
        }
        for (int index = 0; index < count; index++) {
            if (!isFirearm(gunSlots.get(index))) {
                return HotbarLayout.FIRST_GUN_SLOT + index;
            }
        }
        if (hotbar.isGunSlot(heldSlot, hasExtraWeapon)) {
            final int index = heldSlot - HotbarLayout.FIRST_GUN_SLOT;
            if (index >= 0 && index < count && isFirearm(gunSlots.get(index))) {
                return heldSlot;
            }
        }
        return -1;
    }

    private static boolean isFirearm(final WeaponType type) {
        return type != null && type.isFirearm();
    }
}
