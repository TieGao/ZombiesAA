package io.github.zombiesaa.weapon;

import java.util.Objects;

/**
 * Pure-JDK self-test for the 2026-12-22 server-driven gun cooldown display.
 *
 * <p>The vanilla {@code minecraft:use_cooldown} component is deliberately
 * absent from firearm items: its client/server gate blocks
 * {@code useItem}/{@code useItemOn} while cooling, which kills hold-right-click
 * auto fire and machine/door right-clicks. The runtime therefore derives both
 * the XP-bar progress and the hotbar durability fill from the pure rules
 * below. The actual item component check lives in
 * {@code RuntimeSelfTest.item.no_vanilla_use_cooldown}.</p>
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
        testProgress();
        testBarDamage();
        System.out.println("WEAPON_COOLDOWN_SELFTEST_PASS=" + passed);
    }

    private static void testProgress() {
        final long interval = 500L;
        final long firedAt = 1_000_000L;
        final long next = firedAt + interval;
        close(0.0, WeaponCooldownRules.progress(firedAt, next, interval),
                "0% right after firing");
        close(0.25, WeaponCooldownRules.progress(firedAt + 125L, next, interval),
                "25% at quarter cooldown");
        close(0.5, WeaponCooldownRules.progress(firedAt + 250L, next, interval),
                "50% at half cooldown");
        close(1.0, WeaponCooldownRules.progress(firedAt + 500L, next, interval),
                "100% at the cooldown boundary");
        close(1.0, WeaponCooldownRules.progress(firedAt + 5_000L, next, interval),
                "overdue cooldown stays 100%");
        close(1.0, WeaponCooldownRules.progress(firedAt, Long.MIN_VALUE, interval),
                "never-fired weapon is ready");
        close(1.0, WeaponCooldownRules.progress(firedAt, next, 0L),
                "zero interval is always ready");
        close(1.0, WeaponCooldownRules.progress(firedAt, next, -5L),
                "negative interval is always ready");
        check(WeaponCooldownRules.isCoolingDown(firedAt, next),
                "cooling immediately after firing");
        check(!WeaponCooldownRules.isCoolingDown(next, next),
                "not cooling at the boundary");
        check(!WeaponCooldownRules.isCoolingDown(firedAt, Long.MIN_VALUE),
                "never-fired weapon is not cooling");
    }

    private static void testBarDamage() {
        eq(130, WeaponCooldownRules.barDamage(131, 0.0),
                "max-1 damage at 0% (empty bar)");
        eq(65, WeaponCooldownRules.barDamage(131, 0.5),
                "half fill at 50%");
        eq(1, WeaponCooldownRules.barDamage(131, 1.0),
                "1 damage at 100% (full bar)");
        eq(1, WeaponCooldownRules.barDamage(131, 2.0),
                "progress above 1 clamps");
        eq(130, WeaponCooldownRules.barDamage(131, -1.0),
                "progress below 0 clamps");
        eq(0, WeaponCooldownRules.barDamage(1, 0.5),
                "non-durable material has no bar");
        eq(0, WeaponCooldownRules.barDamage(0, 0.5),
                "unknown durability has no bar");
        eq(58, WeaponCooldownRules.barDamage(59, 0.0),
                "wooden-hoe pistol bar at 0%");
        eq(1, WeaponCooldownRules.barDamage(59, 1.0),
                "wooden-hoe pistol bar at 100%");
    }
}
