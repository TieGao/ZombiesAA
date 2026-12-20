package io.github.zombiesaa.weapon;

import io.github.zombiesaa.weapon.WeaponState.FireResult;

import java.util.ArrayList;
import java.util.EnumMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;

/**
 * Dependency-free self-test for the 27-form weapon catalog.
 *
 * <p>Covers the frozen first-four constants, all published data rows, the
 * documented {@code [remake]} assumptions, family/helper lookups, the full
 * upgrade chains, and a small integration smoke test with {@link WeaponState}.
 * Run with plain JDK 25 against only the weapon classes; no Bukkit/Paper or
 * JUnit dependency is needed. Prints {@code WEAPON_SELFTEST_PASS=<n>} on
 * success; the first failed check throws {@link AssertionError}, making the
 * JVM exit non-zero.</p>
 */
public final class WeaponCatalogSelfTest {
    private static int passed = 0;

    private WeaponCatalogSelfTest() {
    }

    public static void main(final String[] args) {
        testCatalogShape();
        testOriginalFourCompatibility();
        testCatalogData();
        testFamiliesAndHelpers();
        testUpgradeChains();
        testDescriptions();
        testStateSmoke();

        System.out.println("WEAPON_SELFTEST_PASS=" + passed);
    }

    private static void check(final boolean ok, final String name) {
        if (!ok) {
            throw new AssertionError("FAIL: " + name);
        }
        passed++;
    }

    private static void eq(final long expected, final long actual, final String name) {
        if (expected != actual) {
            throw new AssertionError("FAIL: " + name + " (expected=" + expected + ", actual=" + actual + ")");
        }
        passed++;
    }

    private static void eq(final double expected, final double actual, final String name) {
        if (Double.compare(expected, actual) != 0) {
            throw new AssertionError("FAIL: " + name + " (expected=" + expected + ", actual=" + actual + ")");
        }
        passed++;
    }

    private static void eq(final Object expected, final Object actual, final String name) {
        if (!Objects.equals(expected, actual)) {
            throw new AssertionError("FAIL: " + name + " (expected=" + expected + ", actual=" + actual + ")");
        }
        passed++;
    }

    private static <T extends Throwable> void expectThrows(final Class<T> expected, final Runnable action,
                                                           final String name) {
        try {
            action.run();
        } catch (final Throwable thrown) {
            if (expected.isInstance(thrown)) {
                passed++;
                return;
            }
            throw new AssertionError("FAIL: " + name + " threw " + thrown.getClass().getName()
                    + " instead of " + expected.getName(), thrown);
        }
        throw new AssertionError("FAIL: " + name + " did not throw " + expected.getName());
    }

    // ------------------------------------------------------------------
    // Catalog shape
    // ------------------------------------------------------------------

    private static void testCatalogShape() {
        eq(27, WeaponType.values().length, "27 AA weapon forms");
        eq(27, WeaponType.entries().size(), "entries() has 27 forms");
        eq(27, WeaponType.entriesById().size(), "entriesById() has 27 forms");
        eq(10, WeaponFamily.values().length, "10 AA weapon families");
        eq(10, WeaponType.baseTypes().size(), "one base form per family");
        eq(7, ShotBehavior.values().length, "7 shot behaviors");
        eq(1, WeaponFamily.KNIFE.getForms().size(), "Knife family has 1 form");
        eq(2, WeaponFamily.PISTOL.getForms().size(), "Pistol family has 2 forms");
        eq(2, WeaponFamily.RIFLE.getForms().size(), "Rifle family has 2 forms");
        eq(2, WeaponFamily.SHOTGUN.getForms().size(), "Shotgun family has 2 forms");
        eq(2, WeaponFamily.FLAMETHROWER.getForms().size(), "Flamethrower family has 2 forms");
        eq(6, WeaponFamily.GOLD_DIGGER.getForms().size(), "Gold Digger family has 6 forms");
        eq(2, WeaponFamily.PUNCHER.getForms().size(), "Puncher family has 2 forms");
        eq(2, WeaponFamily.ZAPPER.getForms().size(), "Zapper family has 2 forms");
        eq(4, WeaponFamily.RAINBOW_RIFLE.getForms().size(), "Rainbow Rifle family has 4 forms");
        eq(4, WeaponFamily.DOUBLE_BARREL_SHOTGUN.getForms().size(), "Double Barrel Shotgun family has 4 forms");

        eq(List.of(WeaponType.values()), WeaponType.entries(), "entries() is in enum order");
        final Set<String> ids = new HashSet<>();
        final List<String> idOrder = new ArrayList<>();
        for (final WeaponType type : WeaponType.values()) {
            check(ids.add(type.getId()), "unique id " + type.getId());
            idOrder.add(type.getId());
            check(WeaponType.entriesById().get(type.getId()) == type, "entriesById maps " + type.getId() + " to the enum");
            check(WeaponType.byId(type.getId()) == type, "byId round-trips " + type.getId());
            check(type.getFamily() != null, type.name() + " has a family");
            check(type.getShotBehavior() != null, type.name() + " has a shot behavior");
        }
        eq(27, ids.size(), "all 27 ids are unique");
        eq(idOrder, List.copyOf(WeaponType.entriesById().keySet()), "entriesById keeps enum order");
    }

    // ------------------------------------------------------------------
    // Existing four constants: order and values are frozen
    // ------------------------------------------------------------------

    private static void testOriginalFourCompatibility() {
        eq(WeaponType.KNIFE, WeaponType.values()[0], "KNIFE remains the first constant");
        eq(WeaponType.PISTOL, WeaponType.values()[1], "PISTOL remains the second constant");
        eq(WeaponType.RIFLE, WeaponType.values()[2], "RIFLE remains the third constant");
        eq(WeaponType.SHOTGUN, WeaponType.values()[3], "SHOTGUN remains the fourth constant");

        eq("knife", WeaponType.KNIFE.getId(), "knife id unchanged");
        eq("Knife", WeaponType.KNIFE.getDisplayName(), "knife display name unchanged");
        eq(6.0, WeaponType.KNIFE.getDamage(), "knife damage unchanged");
        eq(1, WeaponType.KNIFE.getPellets(), "knife pellets unchanged");
        eq(10L, WeaponType.KNIFE.getHitGold(), "knife hit gold unchanged");
        eq(0, WeaponType.KNIFE.getMagazineSize(), "knife magazine unchanged");
        eq(0, WeaponType.KNIFE.getReserveAmmo(), "knife reserve unchanged");
        eq(500L, WeaponType.KNIFE.getFireIntervalMillis(), "knife interval unchanged");
        eq(0L, WeaponType.KNIFE.getReloadMillis(), "knife reload unchanged");
        check(WeaponType.KNIFE.isMelee(), "knife is still melee");
        check(!WeaponType.KNIFE.isFirearm(), "knife is still not a firearm");
        check(WeaponType.KNIFE.isInfiniteAmmo(), "knife is still infinite ammo");
        eq(0.0, WeaponType.KNIFE.getSpreadDegrees(), "knife spread unchanged");

        eq("pistol", WeaponType.PISTOL.getId(), "pistol id unchanged");
        eq("Pistol", WeaponType.PISTOL.getDisplayName(), "pistol display name unchanged");
        eq(6.0, WeaponType.PISTOL.getDamage(), "pistol damage unchanged");
        eq(1, WeaponType.PISTOL.getPellets(), "pistol pellets unchanged");
        eq(10L, WeaponType.PISTOL.getHitGold(), "pistol hit gold unchanged");
        eq(10, WeaponType.PISTOL.getMagazineSize(), "pistol magazine unchanged");
        eq(300, WeaponType.PISTOL.getReserveAmmo(), "pistol reserve unchanged");
        eq(500L, WeaponType.PISTOL.getFireIntervalMillis(), "pistol interval unchanged");
        eq(1500L, WeaponType.PISTOL.getReloadMillis(), "pistol reload unchanged");
        check(!WeaponType.PISTOL.isMelee() && WeaponType.PISTOL.isFirearm(), "pistol remains a firearm");
        check(!WeaponType.PISTOL.isInfiniteAmmo(), "pistol remains finite");
        eq(0.0, WeaponType.PISTOL.getSpreadDegrees(), "pistol spread unchanged");

        eq("rifle", WeaponType.RIFLE.getId(), "rifle id unchanged");
        eq("Rifle", WeaponType.RIFLE.getDisplayName(), "rifle display name unchanged");
        eq(6.0, WeaponType.RIFLE.getDamage(), "rifle damage unchanged");
        eq(1, WeaponType.RIFLE.getPellets(), "rifle pellets unchanged");
        eq(7L, WeaponType.RIFLE.getHitGold(), "rifle hit gold unchanged");
        eq(32, WeaponType.RIFLE.getMagazineSize(), "rifle magazine unchanged");
        eq(288, WeaponType.RIFLE.getReserveAmmo(), "rifle reserve unchanged");
        eq(200L, WeaponType.RIFLE.getFireIntervalMillis(), "rifle interval unchanged");
        eq(1500L, WeaponType.RIFLE.getReloadMillis(), "rifle reload unchanged");
        check(!WeaponType.RIFLE.isMelee() && WeaponType.RIFLE.isFirearm(), "rifle remains a firearm");
        check(!WeaponType.RIFLE.isInfiniteAmmo(), "rifle remains finite");
        eq(0.0, WeaponType.RIFLE.getSpreadDegrees(), "rifle spread unchanged");

        eq("shotgun", WeaponType.SHOTGUN.getId(), "shotgun id unchanged");
        eq("Shotgun", WeaponType.SHOTGUN.getDisplayName(), "shotgun display name unchanged");
        eq(4.5, WeaponType.SHOTGUN.getDamage(), "shotgun damage unchanged");
        eq(10, WeaponType.SHOTGUN.getPellets(), "shotgun pellets unchanged");
        eq(8L, WeaponType.SHOTGUN.getHitGold(), "shotgun hit gold unchanged");
        eq(5, WeaponType.SHOTGUN.getMagazineSize(), "shotgun magazine unchanged");
        eq(65, WeaponType.SHOTGUN.getReserveAmmo(), "shotgun reserve unchanged");
        eq(1400L, WeaponType.SHOTGUN.getFireIntervalMillis(), "shotgun interval unchanged");
        eq(1500L, WeaponType.SHOTGUN.getReloadMillis(), "shotgun reload unchanged");
        check(!WeaponType.SHOTGUN.isMelee() && WeaponType.SHOTGUN.isFirearm(), "shotgun remains a firearm");
        check(!WeaponType.SHOTGUN.isInfiniteAmmo(), "shotgun remains finite");
        eq(18.0, WeaponType.SHOTGUN.getSpreadDegrees(), "shotgun spread is an 18 degree AOE blast per pellet");

        check(WeaponType.byId("knife") == WeaponType.KNIFE, "byId(knife)");
        check(WeaponType.byId("pistol") == WeaponType.PISTOL, "byId(pistol)");
        check(WeaponType.byId("rifle") == WeaponType.RIFLE, "byId(rifle)");
        check(WeaponType.byId("shotgun") == WeaponType.SHOTGUN, "byId(shotgun)");
        check(WeaponType.byId("Pistol") == null, "byId remains case-sensitive");
        check(WeaponType.byId("KNIFE") == null, "byId does not accept enum names");
        check(WeaponType.byId("") == null, "byId(empty) is null");
        check(WeaponType.byId("sniper") == null, "byId(unknown AA-excluded weapon) is null");
        check(WeaponType.byId(null) == null, "byId(null) is null");
    }

    // ------------------------------------------------------------------
    // Full catalog data: exact rows and documented [remake] values
    // ------------------------------------------------------------------

    private static void testCatalogData() {
        // Original four (also checked directly above).
        checkForm(WeaponType.KNIFE, "knife", "Knife", WeaponFamily.KNIFE, 0, "Base",
                6.0, 1, 10L, 0, 0, 500L, 0L, true, true, 0.0,
                ShotBehavior.MELEE, 0, 0L, 0.0, false, 0.0);
        checkForm(WeaponType.PISTOL, "pistol", "Pistol", WeaponFamily.PISTOL, 0, "Base",
                6.0, 1, 10L, 10, 300, 500L, 1500L, false, false, 0.0,
                ShotBehavior.HITSCAN, 0, 0L, 0.0, false, 0.0);
        checkForm(WeaponType.RIFLE, "rifle", "Rifle", WeaponFamily.RIFLE, 0, "Base",
                6.0, 1, 7L, 32, 288, 200L, 1500L, false, false, 0.0,
                ShotBehavior.HITSCAN, 0, 0L, 0.0, false, 0.0);
        checkForm(WeaponType.SHOTGUN, "shotgun", "Shotgun", WeaponFamily.SHOTGUN, 0, "Base",
                4.5, 10, 8L, 5, 65, 1400L, 1500L, false, false, 18.0,
                ShotBehavior.SHOTGUN_PELLETS, 0, 0L, 0.0, false, 0.0);

        // Ultimate Pistol / Rifle / Shotgun: published rows.
        checkForm(WeaponType.PISTOL_ULTIMATE, "pistol_ultimate", "Ultimate Pistol",
                WeaponFamily.PISTOL, 1, "Ultimate",
                6.0, 2, 10L, 14, 450, 400L, 1000L, false, false, 0.0,
                ShotBehavior.MULTI_HITSCAN, 0, 0L, 0.0, false, 0.0);
        checkForm(WeaponType.RIFLE_ULTIMATE, "rifle_ultimate", "Ultimate Rifle",
                WeaponFamily.RIFLE, 1, "Ultimate",
                8.0, 1, 7L, 35, 320, 200L, 1000L, false, false, 0.0,
                ShotBehavior.HITSCAN, 0, 0L, 0.0, false, 0.0);
        checkForm(WeaponType.SHOTGUN_ULTIMATE, "shotgun_ultimate", "Ultimate Shotgun",
                WeaponFamily.SHOTGUN, 1, "Ultimate",
                4.5, 10, 8L, 5, 80, 1000L, 1000L, false, false, 18.0,
                ShotBehavior.SHOTGUN_PELLETS, 0, 0L, 0.0, false, 0.0);

        // Flamethrower: published stats; single-target jet (NOT a DBSG-style cone).
        // 12 degree aim-assist fan / 8 block range are [remake].
        checkForm(WeaponType.FLAMETHROWER, "flamethrower", "Flamethrower",
                WeaponFamily.FLAMETHROWER, 0, "Base",
                2.0, 1, 4L, 50, 350, 100L, 3000L, false, false, 12.0,
                ShotBehavior.FLAME_STREAM, 0, 0L, 0.0, true, 8.0);
        checkForm(WeaponType.FLAMETHROWER_ULTIMATE, "flamethrower_ultimate", "Ultimate Flamethrower",
                WeaponFamily.FLAMETHROWER, 1, "Ultimate",
                2.0, 1, 4L, 50, 500, 100L, 1800L, false, false, 12.0,
                ShotBehavior.FLAME_STREAM, 0, 0L, 0.0, true, 8.0);

        // Gold Digger: base and V are published; I/II/III/IV mag, reserve,
        // fire and reload are [remake] linear interpolations, damage is published.
        checkForm(WeaponType.GOLD_DIGGER, "gold_digger", "Gold Digger",
                WeaponFamily.GOLD_DIGGER, 0, "Base",
                6.0, 1, 10L, 7, 70, 500L, 1500L, false, false, 0.0,
                ShotBehavior.HITSCAN, 0, 0L, 0.0, false, 0.0);
        checkForm(WeaponType.GOLD_DIGGER_I, "gold_digger_i", "Gold Digger I",
                WeaponFamily.GOLD_DIGGER, 1, "I",
                8.0, 1, 10L, 10, 100, 450L, 1400L, false, false, 0.0,
                ShotBehavior.HITSCAN, 0, 0L, 0.0, false, 0.0);
        checkForm(WeaponType.GOLD_DIGGER_II, "gold_digger_ii", "Gold Digger II",
                WeaponFamily.GOLD_DIGGER, 2, "II",
                10.0, 1, 10L, 14, 138, 400L, 1300L, false, false, 0.0,
                ShotBehavior.HITSCAN, 0, 0L, 0.0, false, 0.0);
        checkForm(WeaponType.GOLD_DIGGER_III, "gold_digger_iii", "Gold Digger III",
                WeaponFamily.GOLD_DIGGER, 3, "III",
                12.0, 1, 10L, 18, 175, 350L, 1200L, false, false, 0.0,
                ShotBehavior.HITSCAN, 0, 0L, 0.0, false, 0.0);
        checkForm(WeaponType.GOLD_DIGGER_IV, "gold_digger_iv", "Gold Digger IV",
                WeaponFamily.GOLD_DIGGER, 4, "IV",
                15.0, 1, 10L, 21, 213, 300L, 1100L, false, false, 0.0,
                ShotBehavior.HITSCAN, 0, 0L, 0.0, false, 0.0);
        checkForm(WeaponType.GOLD_DIGGER_V, "gold_digger_v", "Gold Digger V",
                WeaponFamily.GOLD_DIGGER, 5, "V",
                20.0, 1, 10L, 25, 250, 250L, 1000L, false, false, 0.0,
                ShotBehavior.HITSCAN, 0, 0L, 0.0, false, 0.0);

        // The Puncher: published targets/cooldowns; infinite melee-area behavior.
        checkForm(WeaponType.PUNCHER, "puncher", "The Puncher",
                WeaponFamily.PUNCHER, 0, "Base",
                6.0, 1, 10L, 0, 0, 500L, 0L, true, true, 0.0,
                ShotBehavior.PUNCHER, 3, 5000L, 0.0, false, 0.0);
        checkForm(WeaponType.PUNCHER_UPGRADED, "puncher_upgraded", "Upgraded Puncher",
                WeaponFamily.PUNCHER, 1, "Upgraded",
                6.0, 1, 10L, 0, 0, 500L, 0L, true, true, 0.0,
                ShotBehavior.PUNCHER, 5, 3000L, 0.0, false, 0.0);

        // Zombie Zapper: Wiki primary counts 4 -> 5; 6 block chain radius is [remake].
        checkForm(WeaponType.ZAPPER, "zapper", "Zombie Zapper",
                WeaponFamily.ZAPPER, 0, "Base",
                12.0, 1, 15L, 10, 100, 500L, 2000L, false, false, 0.0,
                ShotBehavior.CHAIN_LIGHTNING, 4, 0L, 6.0, false, 0.0);
        checkForm(WeaponType.ZAPPER_ULTIMATE, "zapper_ultimate", "Ultimate Zombie Zapper",
                WeaponFamily.ZAPPER, 1, "Ultimate",
                18.0, 1, 15L, 10, 120, 500L, 1500L, false, false, 0.0,
                ShotBehavior.CHAIN_LIGHTNING, 5, 0L, 6.0, false, 0.0);

        // Rainbow Rifle: user correction (2026-12-18 23:41) from the Wiki
        // table — unawakened base is a 3-round burst, every upgraded form
        // I/II/III is a 4-round burst. 0.25 s base / 0.20 s upgraded cadence,
        // the 50 ms inter-round gap and the 2.5 degree fan are [remake].
        checkForm(WeaponType.RAINBOW_RIFLE, "rainbow_rifle", "Rainbow Rifle",
                WeaponFamily.RAINBOW_RIFLE, 0, "Base",
                5.0, 3, 5L, 30, 240, 250L, 1500L, false, false, 2.5,
                ShotBehavior.MULTI_HITSCAN, 0, 0L, 0.0, false, 0.0);
        checkForm(WeaponType.RAINBOW_RIFLE_I, "rainbow_rifle_i", "Rainbow Rifle I",
                WeaponFamily.RAINBOW_RIFLE, 1, "I",
                6.0, 4, 5L, 36, 288, 200L, 1000L, false, false, 2.5,
                ShotBehavior.MULTI_HITSCAN, 0, 0L, 0.0, false, 0.0);
        checkForm(WeaponType.RAINBOW_RIFLE_II, "rainbow_rifle_ii", "Rainbow Rifle II",
                WeaponFamily.RAINBOW_RIFLE, 2, "II",
                6.5, 4, 5L, 39, 312, 200L, 1000L, false, false, 2.5,
                ShotBehavior.MULTI_HITSCAN, 0, 0L, 0.0, false, 0.0);
        checkForm(WeaponType.RAINBOW_RIFLE_III, "rainbow_rifle_iii", "Rainbow Rifle III",
                WeaponFamily.RAINBOW_RIFLE, 3, "III",
                7.0, 4, 5L, 42, 336, 200L, 1000L, false, false, 2.5,
                ShotBehavior.MULTI_HITSCAN, 0, 0L, 0.0, false, 0.0);
        eq(3, WeaponType.RAINBOW_RIFLE.getAmmoPerTrigger(), "unawakened Rainbow 3-round burst spends 3 rounds one by one");
        eq(4, WeaponType.RAINBOW_RIFLE_I.getAmmoPerTrigger(), "Rainbow I burst spends 4 rounds one by one");
        eq(4, WeaponType.RAINBOW_RIFLE_II.getAmmoPerTrigger(), "Rainbow II burst spends 4 rounds one by one");
        eq(4, WeaponType.RAINBOW_RIFLE_III.getAmmoPerTrigger(), "Rainbow III burst spends 4 rounds one by one");
        eq(2, WeaponType.PISTOL_ULTIMATE.getAmmoPerTrigger(), "Ultimate Pistol double shot spends 2 rounds one by one");
        eq(1, WeaponType.SHOTGUN.getAmmoPerTrigger(), "Shotgun keeps 1 shell per trigger for 10 pellets");
        eq(1, WeaponType.DOUBLE_BARREL_SHOTGUN.getAmmoPerTrigger(), "DBSG keeps 1 shell per trigger for 9 pellets");

        // Double Barrel Shotgun: Wiki 7x9 / 8x9 (9 pellets, not NamuWiki 8x10);
        // 14 degree pellet spread (DBSG AOE blast) is [remake].
        checkForm(WeaponType.DOUBLE_BARREL_SHOTGUN, "double_barrel_shotgun", "Double Barrel Shotgun",
                WeaponFamily.DOUBLE_BARREL_SHOTGUN, 0, "Base",
                7.0, 9, 8L, 2, 20, 300L, 3000L, false, false, 14.0,
                ShotBehavior.SHOTGUN_PELLETS, 0, 0L, 0.0, false, 0.0);
        checkForm(WeaponType.DOUBLE_BARREL_SHOTGUN_I, "double_barrel_shotgun_i", "Double Barrel Shotgun I",
                WeaponFamily.DOUBLE_BARREL_SHOTGUN, 1, "I",
                7.0, 9, 8L, 2, 30, 300L, 2500L, false, false, 14.0,
                ShotBehavior.SHOTGUN_PELLETS, 0, 0L, 0.0, false, 0.0);
        checkForm(WeaponType.DOUBLE_BARREL_SHOTGUN_II, "double_barrel_shotgun_ii", "Double Barrel Shotgun II",
                WeaponFamily.DOUBLE_BARREL_SHOTGUN, 2, "II",
                8.0, 9, 8L, 2, 36, 300L, 2300L, false, false, 14.0,
                ShotBehavior.SHOTGUN_PELLETS, 0, 0L, 0.0, false, 0.0);
        checkForm(WeaponType.DOUBLE_BARREL_SHOTGUN_III, "double_barrel_shotgun_iii", "Double Barrel Shotgun III",
                WeaponFamily.DOUBLE_BARREL_SHOTGUN, 3, "III",
                8.0, 9, 8L, 2, 42, 300L, 2000L, false, false, 14.0,
                ShotBehavior.SHOTGUN_PELLETS, 0, 0L, 0.0, false, 0.0);

        // Behavior coverage: every ShotBehavior constant is used by at least one form.
        final Set<ShotBehavior> usedBehaviors = new HashSet<>();
        for (final WeaponType type : WeaponType.values()) {
            usedBehaviors.add(type.getShotBehavior());
        }
        eq(Set.of(ShotBehavior.values()), usedBehaviors, "every ShotBehavior constant is used");
    }

    private static void checkForm(final WeaponType type, final String id, final String displayName,
                                  final WeaponFamily family, final int upgradeLevel, final String tierLabel,
                                  final double damage, final int pellets, final long hitGold,
                                  final int magazineSize, final int reserveAmmo,
                                  final long fireIntervalMillis, final long reloadMillis,
                                  final boolean melee, final boolean infiniteAmmo,
                                  final double spreadDegrees, final ShotBehavior shotBehavior,
                                  final int specialTargets, final long specialCooldownMillis,
                                  final double chainRadius, final boolean flame, final double flameRange) {
        final String p = type.name() + ".";
        eq(id, type.getId(), p + "id");
        eq(displayName, type.getDisplayName(), p + "displayName");
        eq(family, type.getFamily(), p + "family");
        eq(upgradeLevel, type.getUpgradeLevel(), p + "upgradeLevel");
        eq(tierLabel, type.getUpgradeTierLabel(), p + "upgradeTierLabel");
        eq(damage, type.getDamage(), p + "damage");
        eq(pellets, type.getPellets(), p + "pellets");
        eq(hitGold, type.getHitGold(), p + "hitGold");
        eq(magazineSize, type.getMagazineSize(), p + "magazineSize");
        eq(reserveAmmo, type.getReserveAmmo(), p + "reserveAmmo");
        eq(fireIntervalMillis, type.getFireIntervalMillis(), p + "fireIntervalMillis");
        eq(reloadMillis, type.getReloadMillis(), p + "reloadMillis");
        check(melee == type.isMelee(), p + "isMelee");
        check(!melee == type.isFirearm(), p + "isFirearm");
        check(infiniteAmmo == type.isInfiniteAmmo(), p + "isInfiniteAmmo");
        eq(spreadDegrees, type.getSpreadDegrees(), p + "spreadDegrees");
        eq(shotBehavior, type.getShotBehavior(), p + "shotBehavior");
        eq(specialTargets, type.getSpecialTargets(), p + "specialTargets");
        eq(specialCooldownMillis, type.getSpecialCooldownMillis(), p + "specialCooldownMillis");
        eq(chainRadius, type.getChainRadius(), p + "chainRadius");
        check(flame == type.isFlame(), p + "isFlame");
        eq(flameRange, type.getFlameRange(), p + "flameRange");

        final boolean upgradable = type.nextUpgrade() != null;
        check(upgradable == type.isUpgradable(), p + "isUpgradable matches nextUpgrade");
        check((upgradeLevel > 0 && !upgradable) == type.isMaxUpgrade(), p + "isMaxUpgrade");
        eq(upgradable ? WeaponType.UPGRADE_COST : 0L, type.getUpgradeCost(), p + "upgradeCost");
    }

    // ------------------------------------------------------------------
    // Families, helper views, lookup edge cases
    // ------------------------------------------------------------------

    private static void testFamiliesAndHelpers() {
        eq(List.of(WeaponFamily.KNIFE, WeaponFamily.PISTOL, WeaponFamily.RIFLE, WeaponFamily.SHOTGUN,
                        WeaponFamily.FLAMETHROWER, WeaponFamily.GOLD_DIGGER, WeaponFamily.PUNCHER,
                        WeaponFamily.ZAPPER, WeaponFamily.RAINBOW_RIFLE, WeaponFamily.DOUBLE_BARREL_SHOTGUN),
                List.of(WeaponFamily.values()), "family enum order");

        final Map<WeaponFamily, List<WeaponType>> expected = new EnumMap<>(WeaponFamily.class);
        expected.put(WeaponFamily.KNIFE, List.of(WeaponType.KNIFE));
        expected.put(WeaponFamily.PISTOL, List.of(WeaponType.PISTOL, WeaponType.PISTOL_ULTIMATE));
        expected.put(WeaponFamily.RIFLE, List.of(WeaponType.RIFLE, WeaponType.RIFLE_ULTIMATE));
        expected.put(WeaponFamily.SHOTGUN, List.of(WeaponType.SHOTGUN, WeaponType.SHOTGUN_ULTIMATE));
        expected.put(WeaponFamily.FLAMETHROWER, List.of(WeaponType.FLAMETHROWER, WeaponType.FLAMETHROWER_ULTIMATE));
        expected.put(WeaponFamily.GOLD_DIGGER, List.of(WeaponType.GOLD_DIGGER, WeaponType.GOLD_DIGGER_I,
                WeaponType.GOLD_DIGGER_II, WeaponType.GOLD_DIGGER_III, WeaponType.GOLD_DIGGER_IV,
                WeaponType.GOLD_DIGGER_V));
        expected.put(WeaponFamily.PUNCHER, List.of(WeaponType.PUNCHER, WeaponType.PUNCHER_UPGRADED));
        expected.put(WeaponFamily.ZAPPER, List.of(WeaponType.ZAPPER, WeaponType.ZAPPER_ULTIMATE));
        expected.put(WeaponFamily.RAINBOW_RIFLE, List.of(WeaponType.RAINBOW_RIFLE, WeaponType.RAINBOW_RIFLE_I,
                WeaponType.RAINBOW_RIFLE_II, WeaponType.RAINBOW_RIFLE_III));
        expected.put(WeaponFamily.DOUBLE_BARREL_SHOTGUN, List.of(WeaponType.DOUBLE_BARREL_SHOTGUN,
                WeaponType.DOUBLE_BARREL_SHOTGUN_I, WeaponType.DOUBLE_BARREL_SHOTGUN_II,
                WeaponType.DOUBLE_BARREL_SHOTGUN_III));

        final List<WeaponType> expectedBases = new ArrayList<>();
        for (final WeaponFamily family : WeaponFamily.values()) {
            final List<WeaponType> forms = expected.get(family);
            check(forms != null && !forms.isEmpty(), family.name() + " has expected forms");
            eq(forms, family.getForms(), family.name() + ".getForms()");
            eq(forms, WeaponType.formsOf(family), "WeaponType.formsOf(" + family.name() + ")");
            eq(forms.get(0), family.getBaseType(), family.name() + ".getBaseType()");
            eq(forms.get(0), WeaponType.baseOf(family), "WeaponType.baseOf(" + family.name() + ")");
            expectedBases.add(forms.get(0));
            eq(family.getId(), family.getForms().get(0).getFamily().getId(), family.name() + " id matches forms");
            for (int i = 0; i < forms.size(); i++) {
                eq(i, forms.get(i).getUpgradeLevel(), family.name() + " form " + i + " level");
                eq(family, forms.get(i).getFamily(), family.name() + " form " + i + " family");
            }
        }
        eq(expectedBases, WeaponType.baseTypes(), "baseTypes() is one base per family in family order");

        for (final WeaponFamily family : WeaponFamily.values()) {
            eq(family, WeaponFamily.byId(family.getId()), "WeaponFamily.byId(" + family.getId() + ")");
        }
        check(WeaponFamily.byId("Gold_Digger") == null, "WeaponFamily.byId is case-sensitive");
        check(WeaponFamily.byId("") == null, "WeaponFamily.byId(empty) is null");
        check(WeaponFamily.byId("sniper") == null, "WeaponFamily.byId(unknown) is null");
        check(WeaponFamily.byId(null) == null, "WeaponFamily.byId(null) is null");

        check(WeaponType.byId("pistol_ultimate") == WeaponType.PISTOL_ULTIMATE, "byId(pistol_ultimate)");
        check(WeaponType.byId("gold_digger_iii") == WeaponType.GOLD_DIGGER_III, "byId(gold_digger_iii)");
        check(WeaponType.byId("rainbow_rifle_ii") == WeaponType.RAINBOW_RIFLE_II, "byId(rainbow_rifle_ii)");
        check(WeaponType.byId("double_barrel_shotgun_iii") == WeaponType.DOUBLE_BARREL_SHOTGUN_III,
                "byId(double_barrel_shotgun_iii)");
        check(WeaponType.byId("PISTOL_ULTIMATE") == null, "new byId ids are case-sensitive");
        check(WeaponType.byId("ultimate_pistol") == null, "byId does not accept display-name ids");
        check(WeaponType.byId("gold_digger_1") == null, "byId uses Roman-numeral tier ids");
        check(WeaponType.byId("flame_thrower") == null, "byId uses flamethrower id");
        check(WeaponType.byId("dbsg") == null, "byId does not accept abbreviations");

        check(WeaponType.baseOf(null) == null, "baseOf(null) is null");
        check(WeaponType.formsOf(null).isEmpty(), "formsOf(null) is empty");

        expectThrows(UnsupportedOperationException.class, () -> WeaponType.entries().add(WeaponType.KNIFE),
                "entries() is unmodifiable");
        expectThrows(UnsupportedOperationException.class,
                () -> WeaponType.entriesById().put("x", WeaponType.KNIFE), "entriesById() is unmodifiable");
        expectThrows(UnsupportedOperationException.class, () -> WeaponType.baseTypes().add(WeaponType.KNIFE),
                "baseTypes() is unmodifiable");
        expectThrows(UnsupportedOperationException.class,
                () -> WeaponType.formsOf(WeaponFamily.GOLD_DIGGER).add(WeaponType.KNIFE),
                "formsOf() is unmodifiable");
        expectThrows(UnsupportedOperationException.class,
                () -> WeaponFamily.GOLD_DIGGER.getForms().add(WeaponType.KNIFE),
                "WeaponFamily.getForms() is unmodifiable");
    }

    // ------------------------------------------------------------------
    // Upgrade chains
    // ------------------------------------------------------------------

    private static void testUpgradeChains() {
        eq(1500L, WeaponType.UPGRADE_COST, "UPGRADE_COST constant is 1500");
        check(WeaponType.KNIFE.nextUpgrade() == null, "Knife has no next upgrade");
        check(!WeaponType.KNIFE.isUpgradable(), "Knife is not upgradable");
        check(!WeaponType.KNIFE.isMaxUpgrade(), "Knife is base, not a maxed upgrade");
        eq(0L, WeaponType.KNIFE.getUpgradeCost(), "Knife has no upgrade cost");

        checkChain(WeaponType.PISTOL, WeaponType.PISTOL_ULTIMATE);
        checkChain(WeaponType.RIFLE, WeaponType.RIFLE_ULTIMATE);
        checkChain(WeaponType.SHOTGUN, WeaponType.SHOTGUN_ULTIMATE);
        checkChain(WeaponType.FLAMETHROWER, WeaponType.FLAMETHROWER_ULTIMATE);
        checkChain(WeaponType.GOLD_DIGGER, WeaponType.GOLD_DIGGER_I, WeaponType.GOLD_DIGGER_II,
                WeaponType.GOLD_DIGGER_III, WeaponType.GOLD_DIGGER_IV, WeaponType.GOLD_DIGGER_V);
        checkChain(WeaponType.PUNCHER, WeaponType.PUNCHER_UPGRADED);
        checkChain(WeaponType.ZAPPER, WeaponType.ZAPPER_ULTIMATE);
        checkChain(WeaponType.RAINBOW_RIFLE, WeaponType.RAINBOW_RIFLE_I, WeaponType.RAINBOW_RIFLE_II,
                WeaponType.RAINBOW_RIFLE_III);
        checkChain(WeaponType.DOUBLE_BARREL_SHOTGUN, WeaponType.DOUBLE_BARREL_SHOTGUN_I,
                WeaponType.DOUBLE_BARREL_SHOTGUN_II, WeaponType.DOUBLE_BARREL_SHOTGUN_III);

        eq(0L, totalUpgradeCost(WeaponFamily.KNIFE), "Knife total upgrade cost");
        eq(1500L, totalUpgradeCost(WeaponFamily.PISTOL), "Pistol total upgrade cost");
        eq(1500L, totalUpgradeCost(WeaponFamily.RIFLE), "Rifle total upgrade cost");
        eq(1500L, totalUpgradeCost(WeaponFamily.SHOTGUN), "Shotgun total upgrade cost");
        eq(1500L, totalUpgradeCost(WeaponFamily.FLAMETHROWER), "Flamethrower total upgrade cost");
        eq(7500L, totalUpgradeCost(WeaponFamily.GOLD_DIGGER), "Gold Digger 5 x 1500 = 7500");
        eq(1500L, totalUpgradeCost(WeaponFamily.PUNCHER), "Puncher total upgrade cost");
        eq(1500L, totalUpgradeCost(WeaponFamily.ZAPPER), "Zapper total upgrade cost");
        eq(4500L, totalUpgradeCost(WeaponFamily.RAINBOW_RIFLE), "Rainbow Rifle 3 x 1500 = 4500");
        eq(4500L, totalUpgradeCost(WeaponFamily.DOUBLE_BARREL_SHOTGUN), "DBSG 3 x 1500 = 4500");

        long upgradable = 0L;
        long maxed = 0L;
        for (final WeaponType type : WeaponType.values()) {
            if (type.isUpgradable()) {
                upgradable++;
                eq(1500L, type.getUpgradeCost(), type.name() + " upgradable cost is 1500");
            } else {
                eq(0L, type.getUpgradeCost(), type.name() + " non-upgradable cost is 0");
            }
            if (type.isMaxUpgrade()) {
                maxed++;
            }
        }
        eq(17L, upgradable, "17 forms have a next upgrade");
        eq(9L, maxed, "9 upgraded forms are maxed");
        eq(17L * 1500L, totalCatalogUpgradeCost(), "catalog-wide upgrade cost 17 x 1500");
    }

    private static void checkChain(final WeaponType... chain) {
        for (int i = 0; i < chain.length; i++) {
            final WeaponType type = chain[i];
            eq(i, type.getUpgradeLevel(), type.name() + " chain level");
            if (i + 1 < chain.length) {
                eq(chain[i + 1], type.nextUpgrade(), type.name() + ".nextUpgrade()");
                check(type.isUpgradable(), type.name() + " is upgradable");
                check(!type.isMaxUpgrade(), type.name() + " is not maxed");
                eq(1500L, type.getUpgradeCost(), type.name() + " costs 1500");
            } else {
                check(type.nextUpgrade() == null, type.name() + " has no next upgrade");
                check(!type.isUpgradable(), type.name() + " is not upgradable");
                check(type.isMaxUpgrade(), type.name() + " is maxed");
                eq(0L, type.getUpgradeCost(), type.name() + " maxed cost is 0");
            }
        }
    }

    private static long totalUpgradeCost(final WeaponFamily family) {
        long total = 0L;
        for (final WeaponType type : family.getForms()) {
            total += type.getUpgradeCost();
        }
        return total;
    }

    private static long totalCatalogUpgradeCost() {
        long total = 0L;
        for (final WeaponType type : WeaponType.values()) {
            total += type.getUpgradeCost();
        }
        return total;
    }

    // ------------------------------------------------------------------
    // Existing WeaponState consumes the new catalog without changes
    // ------------------------------------------------------------------

    /**
     * 2026-12-20 A-level capture: every gun's tooltip description is verbatim
     * from the client capture; Knife/Puncher keep their previous text.
     */
    private static void testDescriptions() {
        for (final WeaponType type : WeaponType.values()) {
            final List<String> lines = WeaponDescriptions.forType(type);
            check(!lines.isEmpty(), type.getId() + " has a description");
            for (final String line : lines) {
                check(line != null && line.length() >= 15,
                        type.getId() + " description line is real text: '" + line + "'");
            }
        }
        eq(List.of("This is your starter gun. You're gonna want to upgrade this at some point."),
                WeaponDescriptions.forType(WeaponType.PISTOL), "base Pistol 26.2 short description");
        eq(List.of("This is your starter gun. Fires 2 bullets at once."),
                WeaponDescriptions.forType(WeaponType.PISTOL_ULTIMATE), "Ultimate Pistol description");
        eq(List.of("Shoots with a high rate of fire."),
                WeaponDescriptions.forType(WeaponType.RIFLE), "Rifle 2026-12-20 capture description");
        eq(List.of("Shoots a barrage of bullets. Good for close range combat."),
                WeaponDescriptions.forType(WeaponType.SHOTGUN), "Shotgun 2026-12-20 capture description");
        eq(WeaponDescriptions.forType(WeaponType.SHOTGUN),
                WeaponDescriptions.forType(WeaponType.SHOTGUN_ULTIMATE), "upgraded tier keeps family description");
        eq(List.of("Sprays fire on enemies. Less effective on fire zombies."),
                WeaponDescriptions.forType(WeaponType.FLAMETHROWER), "Flamethrower 2026-12-20 capture description");
        eq(List.of("This gun craves Gold. Can be upgraded many times!"),
                WeaponDescriptions.forType(WeaponType.GOLD_DIGGER), "Gold Digger 2026-12-20 capture description");
        // Knife / Puncher had no 2026-12-20 capture, so their lore is unchanged.
        check(WeaponDescriptions.forType(WeaponType.PUNCHER_UPGRADED).get(0).contains("knocks them back"),
                "Puncher description mentions knockback");
        eq(List.of("When you shoot an enemy, nearby enemies are electrified."),
                WeaponDescriptions.forType(WeaponType.ZAPPER), "Zombie Zapper 2026-12-20 capture description");
        eq(List.of("Shoots a burst of color."),
                WeaponDescriptions.forType(WeaponType.RAINBOW_RIFLE), "Rainbow Rifle 2026-12-20 capture description");
        eq(List.of("Shoots two blasts in quick succession, dealing heavy damage close range."),
                WeaponDescriptions.forType(WeaponType.DOUBLE_BARREL_SHOTGUN),
                "Double Barrel Shotgun 2026-12-20 capture description");

        // 2026-12-20 Rainbow tooltip adds a sixth "Bullets Per Burst" line after
        // Reload: base 3, upgraded forms their real 4-pellet burst.
        eq(List.of("▪ Damage: 5.0 HP", "▪ Ammo: 240", "▪ Clip Ammo: 30",
                        "▪ Fire Rate: 0.25s", "▪ Reload: 1.5s", "▪ Bullets Per Burst: 3"),
                WeaponDescriptions.statLines(WeaponType.RAINBOW_RIFLE),
                "Rainbow Rifle base stat block has Bullets Per Burst: 3");
        check(WeaponDescriptions.statLines(WeaponType.RAINBOW_RIFLE_III)
                        .contains("▪ Bullets Per Burst: 4"),
                "upgraded Rainbow stat block reports its real 4 pellets");
    }

    private static void testStateSmoke() {
        final WeaponState pistolUlt = new WeaponState(WeaponType.PISTOL_ULTIMATE);
        eq(14, pistolUlt.getAmmoInMagazine(), "Ultimate Pistol starts 14 in magazine");
        eq(450, pistolUlt.getReserveAmmo(), "Ultimate Pistol starts 450 reserve");
        eq(FireResult.FIRED, pistolUlt.tryFire(1000L), "Ultimate Pistol fires");
        eq(13, pistolUlt.getAmmoInMagazine(), "Ultimate Pistol consumes one round per trigger pull");
        eq(1400L, pistolUlt.getNextFireAtMillis(), "Ultimate Pistol 400 ms cooldown");
        check(pistolUlt.beginReload(1400L), "Ultimate Pistol reload starts");
        eq(1000L, pistolUlt.getReloadRemainingMillis(1400L), "Ultimate Pistol 1000 ms reload");
        check(pistolUlt.tick(2400L), "Ultimate Pistol reload settles at 2400");
        eq(14, pistolUlt.getAmmoInMagazine(), "Ultimate Pistol reload fills to 14");
        eq(449, pistolUlt.getReserveAmmo(), "Ultimate Pistol reload moves exactly one round");

        final WeaponState gd5 = new WeaponState(WeaponType.GOLD_DIGGER_V);
        eq(25, gd5.getAmmoInMagazine(), "Gold Digger V starts 25 in magazine");
        eq(250, gd5.getReserveAmmo(), "Gold Digger V starts 250 reserve");
        eq(FireResult.FIRED, gd5.tryFire(1000L), "Gold Digger V fires");
        eq(24, gd5.getAmmoInMagazine(), "Gold Digger V consumes one round");
        eq(1250L, gd5.getNextFireAtMillis(), "Gold Digger V 250 ms cooldown");
        check(gd5.beginReload(1250L), "Gold Digger V reload starts");
        eq(1000L, gd5.getReloadRemainingMillis(1250L), "Gold Digger V 1000 ms reload");
        check(gd5.tick(2250L), "Gold Digger V reload settles at 2250");
        eq(25, gd5.getAmmoInMagazine(), "Gold Digger V reload fills to 25");
        eq(249, gd5.getReserveAmmo(), "Gold Digger V reload moves exactly one round");

        final WeaponState puncher = new WeaponState(WeaponType.PUNCHER);
        check(puncher.isInfiniteAmmo(), "Puncher state reports infinite ammo");
        eq(0, puncher.getAmmoInMagazine(), "Puncher tracks no magazine");
        eq(0, puncher.getReserveAmmo(), "Puncher tracks no reserve");
        eq(FireResult.FIRED, puncher.tryFire(1000L), "Puncher swing fires");
        eq(1500L, puncher.getNextFireAtMillis(), "Puncher 500 ms cooldown");
        check(!puncher.beginReload(1500L), "Puncher cannot reload");
        puncher.refill();
        eq(0, puncher.getAmmoInMagazine(), "Puncher refill keeps 0 magazine");

        final WeaponState dbsg = new WeaponState(WeaponType.DOUBLE_BARREL_SHOTGUN_III);
        eq(2, dbsg.getAmmoInMagazine(), "DBSG III starts with 2 shells");
        eq(42, dbsg.getReserveAmmo(), "DBSG III starts with 42 reserve shells");
        eq(FireResult.FIRED, dbsg.tryFire(0L), "DBSG III first barrel");
        eq(FireResult.FIRED, dbsg.tryFire(300L), "DBSG III second barrel");
        eq(0, dbsg.getAmmoInMagazine(), "DBSG III is empty after two shells");
        eq(FireResult.EMPTY, dbsg.tryFire(600L), "DBSG III reports EMPTY");
        check(dbsg.beginReload(600L), "DBSG III reload starts");
        eq(2000L, dbsg.getReloadRemainingMillis(600L), "DBSG III reload is 2000 ms");
        check(dbsg.tick(2600L), "DBSG III reload settles");
        eq(2, dbsg.getAmmoInMagazine(), "DBSG III reload fills both shells");
        eq(40, dbsg.getReserveAmmo(), "DBSG III reload takes two from reserve");

        final WeaponState flamethrower = new WeaponState(WeaponType.FLAMETHROWER);
        eq(50, flamethrower.getAmmoInMagazine(), "Flamethrower starts 50 fuel");
        eq(350, flamethrower.getReserveAmmo(), "Flamethrower starts 350 reserve");
        eq(FireResult.FIRED, flamethrower.tryFire(0L), "Flamethrower fires");
        eq(100L, flamethrower.getNextFireAtMillis(), "Flamethrower 100 ms cooldown");
        check(flamethrower.beginReload(100L), "Flamethrower reload starts");
        eq(3000L, flamethrower.getReloadRemainingMillis(100L), "Flamethrower reload is 3000 ms");
        check(flamethrower.tick(3100L), "Flamethrower reload settles");
        eq(50, flamethrower.getAmmoInMagazine(), "Flamethrower reload fills to 50");
        eq(349, flamethrower.getReserveAmmo(), "Flamethrower reload moves exactly one fuel");
    }
}
