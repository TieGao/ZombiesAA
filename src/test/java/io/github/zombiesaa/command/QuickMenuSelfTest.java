package io.github.zombiesaa.command;

import io.github.zombiesaa.core.session.GamePlayer;
import io.github.zombiesaa.core.content.PerkType;
import io.github.zombiesaa.core.content.WeaponType;

import java.util.UUID;

/**
 * Dependency-free tests for the pure state changes behind the quick-give
 * container menu: complete perk removal (including every Extra Health tier)
 * and clearing all perks. The Bukkit container click wiring is covered by the
 * runtime selftest / client check, not by this class.
 */
public final class QuickMenuSelfTest {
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
        testRemovePerk();
        testClearPerks();
        testPerkCapAndReplace();
        System.out.println("QUICK_MENU_SELFTEST_PASS=" + passed);
    }

    private static void testRemovePerk() {
        final GamePlayer p = new GamePlayer(new UUID(0L, 20_001L), "MenuTester");
        check(!p.removePerk(null), "null perk cannot be removed");
        check(!p.removePerk(PerkType.SPEED), "removing an unowned perk is a no-op");
        check(!p.clearPerks(), "clearing an empty perk set is a no-op");
        check(!p.removePerk(PerkType.EXTRA_HEALTH), "removing unowned Extra Health is a no-op");

        check(p.grantPerk(PerkType.SPEED), "grant Speed before removal");
        check(p.grantPerk(PerkType.QUICK_FIRE), "grant Quick Fire before removal");
        check(p.grantPerk(PerkType.QUICK_REVIVE), "grant Quick Revive before removal");
        check(!p.grantPerk(PerkType.EXTRA_HEALTH),
                "the 3-perk cap rejects a fourth distinct perk");
        check(p.removePerk(PerkType.QUICK_REVIVE),
                "remove Quick Revive to free a slot for Extra Health");
        check(p.grantPerk(PerkType.EXTRA_HEALTH), "grant Extra Health tier 1");
        eq(24.0, p.getMaxHealth(), "Extra Health tier 1 raises max health to 24");
        check(p.grantPerk(PerkType.EXTRA_HEALTH), "grant Extra Health tier 2");
        eq(28.0, p.getMaxHealth(), "Extra Health tier 2 raises max health to 28");
        check(p.grantPerk(PerkType.EXTRA_HEALTH), "grant Extra Health tier 3");
        eq(32.0, p.getMaxHealth(), "Extra Health tier 3 raises max health to 32");
        eq(400L, p.getFireIntervalMillis(WeaponType.PISTOL), "Quick Fire affects pistol before removal");

        check(p.removePerk(PerkType.SPEED), "remove Speed");
        check(!p.hasPerk(PerkType.SPEED), "Speed is gone");
        check(p.grantPerk(PerkType.QUICK_REVIVE), "re-grant Quick Revive into the freed slot");
        check(p.hasPerk(PerkType.QUICK_FIRE) && p.hasPerk(PerkType.QUICK_REVIVE)
                && p.hasPerk(PerkType.EXTRA_HEALTH), "removing Speed leaves other perks untouched");
        check(!p.removePerk(PerkType.SPEED), "second Speed removal is a no-op");

        check(p.removePerk(PerkType.QUICK_FIRE), "remove Quick Fire");
        check(!p.hasPerk(PerkType.QUICK_FIRE), "Quick Fire is gone");
        eq(500L, p.getFireIntervalMillis(WeaponType.PISTOL), "pistol fire interval returns after Quick Fire removal");
        eq(200L, p.getFireIntervalMillis(WeaponType.RIFLE), "rifle fire interval returns after Quick Fire removal");
        eq(1400L, p.getFireIntervalMillis(WeaponType.SHOTGUN), "shotgun fire interval returns after Quick Fire removal");

        check(p.removePerk(PerkType.EXTRA_HEALTH), "remove Extra Health at tier 3");
        check(!p.hasPerk(PerkType.EXTRA_HEALTH), "Extra Health flag is removed entirely");
        eq(0, p.getExtraHealthTier(), "Extra Health removal clears every tier at once");
        eq(20.0, p.getMaxHealth(), "Extra Health removal restores base max health");
        check(!p.removePerk(PerkType.EXTRA_HEALTH), "removing Extra Health again is a no-op");
        eq(0, p.getExtraHealthTier(), "failed repeat removal leaves tier at zero");
        check(p.hasPerk(PerkType.QUICK_REVIVE), "unrelated perk survives Extra Health removal");

        for (int tier = 1; tier <= PerkType.MAX_EXTRA_HEALTH_TIER; tier++) {
            check(p.grantPerk(PerkType.EXTRA_HEALTH), "re-grant Extra Health tier " + tier);
        }
        eq(60.0, p.getMaxHealth(), "Extra Health can be re-granted after removal (max 60)");
        check(p.removePerk(PerkType.EXTRA_HEALTH), "remove maxed Extra Health");
        eq(0, p.getExtraHealthTier(), "removing maxed Extra Health clears all ten tiers");
        eq(20.0, p.getMaxHealth(), "removing maxed Extra Health restores 20 max health");
    }

    private static void testClearPerks() {
        final GamePlayer p = new GamePlayer(new UUID(0L, 20_002L), "ClearTester");
        check(p.grantPerk(PerkType.SPEED), "grant Speed for clear");
        check(p.grantPerk(PerkType.FROZEN_BULLETS), "grant Frozen Bullets for clear");
        check(p.grantPerk(PerkType.QUICK_FIRE), "grant Quick Fire for clear");
        check(!p.grantPerk(PerkType.QUICK_REVIVE),
                "3-perk cap rejects a fourth perk before clear");
        check(p.removePerk(PerkType.SPEED) && p.removePerk(PerkType.FROZEN_BULLETS),
                "free two perk slots before granting Quick Revive / Extra Health");
        check(p.grantPerk(PerkType.QUICK_REVIVE), "grant Quick Revive for clear");
        check(p.grantPerk(PerkType.EXTRA_HEALTH), "grant Extra Health tier 1 for clear");
        check(p.grantPerk(PerkType.EXTRA_HEALTH), "grant Extra Health tier 2 for clear");

        check(p.clearPerks(), "clear all perks reports a state change");
        check(p.getPerks().isEmpty(), "clear all perks leaves no owned perk");
        eq(0, p.getExtraHealthTier(), "clear all perks resets Extra Health tiers");
        eq(20.0, p.getMaxHealth(), "clear all perks restores base max health");
        eq(1500L, p.getReviveDurationMillis(), "clear all perks restores base revive time");
        eq(500L, p.getFireIntervalMillis(WeaponType.PISTOL), "clear all perks restores base fire interval");
        check(!p.clearPerks(), "clearing an already empty perk set is a no-op");

        check(p.grantPerk(PerkType.QUICK_FIRE), "grant Quick Fire after clear");
        check(p.removePerk(PerkType.QUICK_FIRE), "remove Quick Fire individually after clear");
        check(p.getPerks().isEmpty(), "single removal empties the re-granted set");
    }

    private static void testPerkCapAndReplace() {
        final GamePlayer p = new GamePlayer(new UUID(0L, 20_003L), "CapTester");
        eq(GamePlayer.MAX_PERKS, 3, "perk cap is exactly three");
        check(p.hasPerkSlotFor(PerkType.SPEED), "empty player has a slot for Speed");
        check(p.grantPerk(PerkType.SPEED), "grant Speed at cap test");
        check(p.grantPerk(PerkType.QUICK_FIRE), "grant Quick Fire at cap test");
        check(p.grantPerk(PerkType.QUICK_REVIVE), "grant Quick Revive at cap test");
        eq(3, p.getPerks().size(), "three distinct perks fill the cap");
        check(!p.hasPerkSlotFor(PerkType.EXTRA_HEALTH), "full player has no slot for a fourth perk");
        check(!p.grantPerk(PerkType.EXTRA_HEALTH), "grantPerk refuses a fourth distinct perk");
        eq(0, p.getExtraHealthTier(), "refused Extra Health adds no tier");
        check(!p.hasPerk(PerkType.EXTRA_HEALTH), "refused Extra Health is not owned");

        check(!p.replacePerk(PerkType.EXTRA_HEALTH, PerkType.FROZEN_BULLETS),
                "replacing an unowned perk is rejected");
        check(!p.replacePerk(PerkType.SPEED, PerkType.QUICK_FIRE),
                "replacing with an already-owned perk is rejected");
        check(!p.replacePerk(PerkType.SPEED, PerkType.SPEED),
                "replacing a perk with itself is rejected");
        eq(3, p.getPerks().size(), "failed replacements leave the perk set untouched");

        check(p.replacePerk(PerkType.QUICK_REVIVE, PerkType.EXTRA_HEALTH),
                "replace Quick Revive with Extra Health");
        check(!p.hasPerk(PerkType.QUICK_REVIVE) && p.hasPerk(PerkType.EXTRA_HEALTH),
                "valid replacement swaps the two perks");
        eq(1, p.getExtraHealthTier(), "replacement Extra Health starts at tier 1");
        eq(24.0, p.getMaxHealth(), "replacement Extra Health tier 1 gives 24 HP");
        eq(3, p.getPerks().size(), "valid replacement keeps three perks");
        check(p.hasPerkSlotFor(PerkType.EXTRA_HEALTH), "owned Extra Health upgrade needs no new slot");
        check(p.grantPerk(PerkType.EXTRA_HEALTH), "owned Extra Health can upgrade at the cap");
        eq(2, p.getExtraHealthTier(), "Extra Health upgrade reaches tier 2");
        eq(28.0, p.getMaxHealth(), "Extra Health tier 2 gives 28 HP");

        check(p.replacePerk(PerkType.EXTRA_HEALTH, PerkType.FROZEN_BULLETS),
                "replace maxed-ish Extra Health with Frozen Bullets");
        check(!p.hasPerk(PerkType.EXTRA_HEALTH) && p.hasPerk(PerkType.FROZEN_BULLETS),
                "Extra Health fully removed by replacement");
        eq(0, p.getExtraHealthTier(), "replacing Extra Health clears every tier");
        eq(20.0, p.getMaxHealth(), "replacing Extra Health restores base 20 HP");
        eq(3, p.getPerks().size(), "the replacement is still capped at three perks");
        check(!p.grantPerk(PerkType.QUICK_REVIVE), "a fourth perk is still rejected after replacement");
    }
}
