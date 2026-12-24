package io.github.zombiesaa.command;

import io.github.zombiesaa.core.content.ArmorTier;
import io.github.zombiesaa.core.content.PerkType;
import io.github.zombiesaa.core.content.PowerUpType;
import io.github.zombiesaa.core.content.SkillType;
import io.github.zombiesaa.core.content.WeaponFamily;
import io.github.zombiesaa.core.content.WeaponType;
import io.github.zombiesaa.core.session.GamePlayer;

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
        testDebugPanelPaging();
        System.out.println("QUICK_MENU_SELFTEST_PASS=" + passed);
    }

    private static void testDebugPanelPaging() {
        final QuickMenuPages pages = QuickMenu.pageModel();
        final QuickMenuPages.Category[] categories = QuickMenuPages.Category.values();
        eq(6, categories.length, "debug panel has six category tabs");

        int weaponCount = 0;
        for (final WeaponFamily family : WeaponFamily.values()) {
            weaponCount += family.getForms().size();
        }
        eq(29, weaponCount, "all-map weapon catalog = 27 AA forms + 2 Sniper forms");
        eq(29, pages.itemCount(QuickMenuPages.Category.WEAPONS), "weapon tab count follows the live family catalog");
        eq(PerkType.values().length, pages.itemCount(QuickMenuPages.Category.PERKS), "perk tab exposes every perk");
        eq(PowerUpType.values().length, pages.itemCount(QuickMenuPages.Category.POWER_UPS),
                "power-up tab exposes every power-up");
        eq(ArmorTier.values().length, pages.itemCount(QuickMenuPages.Category.ARMOR),
                "armor tab exposes the complete armor ladder");
        eq(SkillType.values().length, pages.itemCount(QuickMenuPages.Category.SKILLS),
                "skill tab exposes every skill");
        eq(6, pages.itemCount(QuickMenuPages.Category.UTILITY),
                "utility tab exposes refill, clear perks, clear armor, clear skill, reset cooldown and add gold");

        eq(2, pages.pagesInCategory(QuickMenuPages.Category.WEAPONS), "29 weapons need 2 pages of 27");
        eq(1, pages.pagesInCategory(QuickMenuPages.Category.PERKS), "perks fit on one page");
        eq(1, pages.pagesInCategory(QuickMenuPages.Category.POWER_UPS), "power-ups fit on one page");
        eq(1, pages.pagesInCategory(QuickMenuPages.Category.ARMOR), "armor fits on one page");
        eq(1, pages.pagesInCategory(QuickMenuPages.Category.SKILLS), "skills fit on one page");
        eq(1, pages.pagesInCategory(QuickMenuPages.Category.UTILITY), "utility fits on one page");
        eq(7, pages.totalPages(), "flattened debug-panel page count");

        eq(0, pages.firstPage(QuickMenuPages.Category.WEAPONS), "weapon tab jumps to page 1");
        eq(2, pages.firstPage(QuickMenuPages.Category.PERKS), "perk tab jumps past weapon page 2");
        eq(3, pages.firstPage(QuickMenuPages.Category.POWER_UPS), "power-up tab page");
        eq(4, pages.firstPage(QuickMenuPages.Category.ARMOR), "armor tab page");
        eq(5, pages.firstPage(QuickMenuPages.Category.SKILLS), "skill tab page");
        eq(6, pages.firstPage(QuickMenuPages.Category.UTILITY), "utility tab page");

        eq(QuickMenuPages.Category.WEAPONS, pages.categoryAt(0), "page 0 is weapons");
        eq(QuickMenuPages.Category.WEAPONS, pages.categoryAt(1), "weapon page 2 stays in the weapon category");
        eq(QuickMenuPages.Category.PERKS, pages.categoryAt(2), "page 3 is perks");
        eq(QuickMenuPages.Category.UTILITY, pages.categoryAt(6), "last page is utility");
        eq(0, pages.pageWithinCategory(0), "first weapon page is local page 0");
        eq(1, pages.pageWithinCategory(1), "second weapon page is local page 1");
        eq(0, pages.itemOffset(0), "first weapon page starts at item 0");
        eq(QuickMenuPages.PAGE_SIZE, pages.itemOffset(1), "second weapon page starts at item 27");
        eq(27, pages.itemOffset(1), "page size is the 3x9 content grid");

        check(!pages.hasPrevious(0), "page 1 has no previous page");
        eq(0, pages.previous(0), "previous clamps at page 1");
        check(pages.hasNext(0), "page 1 has a next page");
        eq(1, pages.next(0), "next moves from page 1 to page 2");
        check(pages.hasPrevious(1) && pages.hasNext(1), "middle page has both arrows enabled");
        eq(2, pages.next(1), "next crosses from weapon page 2 into the perk tab page");
        eq(0, pages.previous(1), "previous returns from weapon page 2 to page 1");
        eq(QuickMenuPages.Category.PERKS, pages.categoryAt(pages.next(1)),
                "next arrow crosses a category boundary without skipping a tab");
        eq(1, pages.previous(2), "previous from perks returns to weapon page 2");
        check(!pages.hasNext(6), "last page has no next page");
        eq(6, pages.next(6), "next clamps at the last page");
        eq(6, pages.clamp(99), "clamp caps oversized page requests");
        eq(0, pages.clamp(-5), "clamp floors negative page requests");
        eq(1, pages.pageFor(QuickMenuPages.Category.WEAPONS, 1), "pageFor resolves weapon local page 2 to flattened page 2");
        eq(1, pages.pageFor(QuickMenuPages.Category.WEAPONS, 99), "pageFor clamps local pages at the last one");
        eq(0, pages.pageFor(QuickMenuPages.Category.WEAPONS, -1), "pageFor clamps local pages at zero");
        eq(4, pages.pageFor(QuickMenuPages.Category.ARMOR, 7), "single-page categories clamp to their sole page");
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
