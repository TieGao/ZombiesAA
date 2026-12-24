package io.github.zombiesaa.game;
import io.github.zombiesaa.core.session.WeaponSlotRules;

import io.github.zombiesaa.core.content.WeaponType;

import java.util.Arrays;
import java.util.List;

/**
 * Pure-JDK self-test for the 2026-12-22 gun purchase slot rule:
 * held empty slot first, otherwise lowest empty gun slot; with no empty slot
 * only a held gun may be replaced.
 */
public final class WeaponSlotSelfTest {
    private static int passed = 0;

    private static void check(final boolean ok, final String name) {
        if (!ok) {
            throw new AssertionError("FAIL: " + name);
        }
        passed++;
    }

    private static void eq(final Object expected, final Object actual, final String name) {
        if (expected == null ? actual != null : !expected.equals(actual)) {
            throw new AssertionError("FAIL: " + name + " (expected=" + expected + ", actual=" + actual + ")");
        }
        passed++;
    }

    public static void main(final String[] args) {
        final List<WeaponType> empty = Arrays.asList(null, null, null);
        eq(1, WeaponSlotRules.chooseGunSlot(empty, 0), "held non-gun slot falls back to the first empty gun slot");
        eq(2, WeaponSlotRules.chooseGunSlot(empty, 2), "held empty gun slot is filled before lower empty slots");
        eq(1, WeaponSlotRules.chooseGunSlot(empty, 1), "held first empty gun slot is filled");

        final List<WeaponType> firstEmpty = Arrays.asList(WeaponType.RIFLE, null, null);
        eq(2, WeaponSlotRules.chooseGunSlot(firstEmpty, 0), "lowest empty gun slot is used from smallest upward");
        eq(2, WeaponSlotRules.chooseGunSlot(firstEmpty, 2),
                "held empty slot wins even when a lower empty slot exists");

        final List<WeaponType> full = Arrays.asList(WeaponType.PISTOL, WeaponType.RIFLE, WeaponType.SHOTGUN);
        eq(2, WeaponSlotRules.chooseGunSlot(full, 2), "full gun slots: held gun may be replaced");
        eq(1, WeaponSlotRules.chooseGunSlot(full, 1), "full gun slots: either held gun slot may be replaced");
        eq(-1, WeaponSlotRules.chooseGunSlot(full, 0), "full gun slots and held melee: refuse");
        eq(-1, WeaponSlotRules.chooseGunSlot(full, 5), "full gun slots and held non-gun: refuse");
        eq(-1, WeaponSlotRules.chooseGunSlot(null, 1), "null slot list refuses");
        check(WeaponSlotRules.chooseGunSlot(empty, 1) != 2, "held empty slot is not overridden by another empty slot");
        System.out.println("WEAPON_SLOT_SELFTEST_PASS=" + passed);
    }
}
