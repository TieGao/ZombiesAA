package io.github.zombiesaa.weapon;

import java.util.HashSet;
import java.util.Objects;
import java.util.Set;

/**
 * Pure-JDK self-test for the 2026-12-22 gun use-cooldown rules: every weapon
 * form gets a unique {@code zombiesaa:weapon/<id>} cooldown group, the
 * component seconds follow the base fire interval, and the tick rounding used
 * by {@code Player#setCooldown} is exact. The actual item component is checked
 * by {@code RuntimeSelfTest.item.use_cooldown} on a real server.
 */
public final class WeaponCooldownSelfTest {
    private static int passed = 0;

    private static void check(final boolean ok, final String name) {
        if (!ok) {
            throw new AssertionError("FAIL: " + name);
        }
        passed++;
    }

    private static void eq(final Object expected, final Object actual, final String name) {
        if (!Objects.equals(expected, actual)) {
            throw new AssertionError("FAIL: " + name + " (expected=" + expected + ", actual=" + actual + ")");
        }
        passed++;
    }

    private static void close(final double expected, final double actual, final String name) {
        if (Math.abs(expected - actual) > 0.000001) {
            throw new AssertionError("FAIL: " + name + " (expected=" + expected + ", actual=" + actual + ")");
        }
        passed++;
    }

    public static void main(final String[] args) {
        testRules();
        System.out.println("WEAPON_COOLDOWN_SELFTEST_PASS=" + passed);
    }

    private static void testRules() {
        eq("zombiesaa:weapon/pistol", WeaponCooldownRules.groupId(WeaponType.PISTOL),
                "Pistol cooldown group is zombiesaa:weapon/pistol");
        eq("zombiesaa:weapon/pistol_ultimate", WeaponCooldownRules.groupId(WeaponType.PISTOL_ULTIMATE),
                "Ultimate Pistol has its own cooldown group");
        check(!WeaponCooldownRules.groupId(WeaponType.PISTOL)
                        .equals(WeaponCooldownRules.groupId(WeaponType.PISTOL_ULTIMATE)),
                "base and ultimate pistol never share a cooldown group");
        final Set<String> groups = new HashSet<>();
        for (final WeaponType type : WeaponType.values()) {
            check(groups.add(WeaponCooldownRules.groupId(type)),
                    "unique cooldown group for " + type.getId());
        }
        eq(10, WeaponCooldownRules.ticks(500L), "500 ms -> 10 ticks");
        eq(28, WeaponCooldownRules.ticks(1_400L), "1.4 s -> 28 ticks");
        eq(5, WeaponCooldownRules.ticks(250L), "250 ms -> 5 ticks");
        eq(1, WeaponCooldownRules.ticks(0L), "zero interval clamps to one tick");
        eq(1, WeaponCooldownRules.ticks(-100L), "negative interval clamps to one tick");
        close(0.5, WeaponCooldownRules.seconds(500L), "500 ms component seconds");
        close(1.4, WeaponCooldownRules.seconds(1_400L), "1.4 s component seconds");
        close(0.05, WeaponCooldownRules.seconds(0L), "zero interval clamps to 0.05 s");
    }

}
