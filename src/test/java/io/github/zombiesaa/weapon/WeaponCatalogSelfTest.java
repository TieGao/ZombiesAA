package io.github.zombiesaa.weapon;
import io.github.zombiesaa.core.session.WeaponState;
import io.github.zombiesaa.core.content.ShotBehavior;
import io.github.zombiesaa.core.content.WeaponFamily;
import io.github.zombiesaa.core.content.WeaponType;

import io.github.zombiesaa.core.session.WeaponState.FireResult;

import java.util.ArrayList;
import java.util.EnumMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;

/**
 * Dependency-free self-test for the 27-form weapon catalog.
 *
 * <p>Covers the frozen first-four constants, all published data rows, the
 * documented {@code [remake]} assumptions, family/helper lookups, the full
 * upgrade chains, a small integration smoke test with {@link WeaponState},
 * the bbox/multi-sample shotgun cone geometry ({@link ShotgunConeRules},
 * 2026-12-20 task-44) and the Zapper bounce rotation / kill ledger
 * ({@link ChainLightningRules}, 2026-12-20 task-47), plus the reload
 * feedback rules ({@link ReloadFeedbackRules}, 2026-12-20 task-50).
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
        testStateSmoke();
        testShotgunConeRules();
        testChainLightningRules();
        testReloadFeedbackRules();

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

    private static void close(final double expected, final double actual, final String name) {
        if (Math.abs(expected - actual) > 1.0e-6) {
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
        // The AA 27-form catalog is unchanged and still exposed as
        // aaEntries()/aaBaseTypes(); map-only Sniper and Rocket Launcher
        // families (base + Ultimate each) are appended after it.
        eq(27, WeaponType.aaEntries().size(), "27 AA weapon forms");
        eq(10, WeaponFamily.aaFamilies().size(), "10 AA weapon families");
        eq(10, WeaponType.aaBaseTypes().size(), "one AA base form per AA family");
        eq(48, WeaponType.values().length, "46 + Bowler/Baller (two forms)");
        eq(48, WeaponType.entries().size(), "entries() has all 48 forms");
        eq(48, WeaponType.entriesById().size(), "entriesById() has all 48 forms");
        eq(19, WeaponFamily.values().length, "10 AA families + 9 map-only families");
        eq(19, WeaponType.baseTypes().size(), "one base form per family (AA + map-only)");
        eq(9, ShotBehavior.values().length, "9 shot behaviors");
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
        eq(2, WeaponFamily.SNIPER.getForms().size(), "Sniper family has 2 forms (base + Ultimate)");
        eq(2, WeaponFamily.ROCKET_LAUNCHER.getForms().size(),
                "Rocket Launcher family has 2 forms (base + Ultimate)");
        eq(2, WeaponFamily.ELDER_GUN.getForms().size(), "Elder Gun family has 2 forms (base + Ultimate)");
        eq(2, WeaponFamily.ZOMBIE_SOAKER.getForms().size(), "Zombie Soaker family has 2 forms (base + Ultimate)");
        eq(2, WeaponFamily.BLOW_DART.getForms().size(), "Blow Dart family has 2 forms (base + Ultimate)");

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
        eq(48, ids.size(), "all 48 ids are unique");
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
        check(WeaponType.byId("sniper") == WeaponType.SNIPER,
                "byId(sniper) resolves the map-only Standard30 weapon");
        check(WeaponType.byId("rocket_launcher") == WeaponType.ROCKET_LAUNCHER,
                "byId(rocket_launcher) resolves the map-only weapon");
        check(WeaponType.byId("elder_gun") == WeaponType.ELDER_GUN,
                "byId(elder_gun) resolves the map-only weapon");
        check(WeaponType.byId("zombie_soaker") == WeaponType.ZOMBIE_SOAKER,
                "byId(zombie_soaker) resolves the map-only weapon");
        check(WeaponType.byId("blow_dart") == WeaponType.BLOW_DART,
                "byId(blow_dart) resolves the map-only weapon");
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

        // P7 R7-02 map-only Standard30 Sniper forms (Dead End / Bad Blood /
        // Prison weapon shop). Published Wiki main-table rows: 20 -> 30
        // damage, 40/4 -> 60/5 ammo, 1.5 s fire, 2.0 -> 1.0 s reload, 30 gold.
        checkForm(WeaponType.SNIPER, "sniper", "Sniper", WeaponFamily.SNIPER, 0, "Base",
                20.0, 1, 30L, 4, 40, 1500L, 2000L, false, false, 0.0,
                ShotBehavior.HITSCAN, 0, 0L, 0.0, false, 0.0);
        checkForm(WeaponType.SNIPER_ULTIMATE, "sniper_ultimate", "Ultimate Sniper",
                WeaponFamily.SNIPER, 1, "Ultimate",
                30.0, 1, 30L, 5, 60, 1500L, 1000L, false, false, 0.0,
                ShotBehavior.HITSCAN, 0, 0L, 0.0, false, 0.0);
        check(!WeaponType.SNIPER.isAlienArcadium() && !WeaponType.SNIPER_ULTIMATE.isAlienArcadium(),
                "Sniper forms are map-only, not AA catalog entries");
        check(WeaponType.RIFLE.isAlienArcadium() && WeaponType.KNIFE.isAlienArcadium(),
                "AA forms stay in the AA catalog");

        // Map-only Rocket Launcher rows: published Wiki main-table stats.
        checkForm(WeaponType.ROCKET_LAUNCHER, "rocket_launcher", "Rocket Launcher",
                WeaponFamily.ROCKET_LAUNCHER, 0, "Base",
                15.0, 1, 20L, 4, 20, 2000L, 3000L, false, false, 0.0,
                ShotBehavior.EXPLOSIVE, 0, 0L, 0.0, false, 0.0);
        checkForm(WeaponType.ROCKET_LAUNCHER_ULTIMATE, "rocket_launcher_ultimate",
                "Ultimate Rocket Launcher", WeaponFamily.ROCKET_LAUNCHER, 1, "Ultimate",
                20.0, 1, 20L, 4, 32, 1500L, 2000L, false, false, 0.0,
                ShotBehavior.EXPLOSIVE, 0, 0L, 0.0, false, 0.0);
        check(!WeaponType.ROCKET_LAUNCHER.isAlienArcadium()
                        && !WeaponType.ROCKET_LAUNCHER_ULTIMATE.isAlienArcadium(),
                "Rocket Launcher forms are map-only, not AA catalog entries");
        check(io.github.zombiesaa.core.content.RocketLauncherRules.isRocket(WeaponType.ROCKET_LAUNCHER)
                        && !io.github.zombiesaa.core.content.RocketLauncherRules.isRocket(WeaponType.SNIPER),
                "only Rocket Launcher forms use rocket rules");

        // Map-only Elder Gun rows: published Wiki main-table stats.
        checkForm(WeaponType.ELDER_GUN, "elder_gun", "Elder Gun", WeaponFamily.ELDER_GUN, 0, "Base",
                15.0, 1, 20L, 4, 60, 900L, 2000L, false, false, 0.0,
                ShotBehavior.HITSCAN, 0, 0L, 0.0, false, 0.0);
        checkForm(WeaponType.ELDER_GUN_ULTIMATE, "elder_gun_ultimate", "Ultimate Elder Gun",
                WeaponFamily.ELDER_GUN, 1, "Ultimate",
                20.0, 1, 20L, 4, 100, 800L, 2000L, false, false, 0.0,
                ShotBehavior.HITSCAN, 0, 0L, 0.0, false, 0.0);
        check(!WeaponType.ELDER_GUN.isAlienArcadium() && !WeaponType.ELDER_GUN_ULTIMATE.isAlienArcadium(),
                "Elder Gun forms are map-only, not AA catalog entries");
        check(io.github.zombiesaa.core.content.ElderGunRules.isElderGun(WeaponType.ELDER_GUN)
                        && !io.github.zombiesaa.core.content.ElderGunRules.isElderGun(WeaponType.ROCKET_LAUNCHER),
                "only Elder Gun forms use elder-gun rules");

        // Map-only Zombie Soaker rows: published Wiki main-table stats.
        checkForm(WeaponType.ZOMBIE_SOAKER, "zombie_soaker", "Zombie Soaker",
                WeaponFamily.ZOMBIE_SOAKER, 0, "Base",
                5.0, 1, 5L, 32, 256, 200L, 1500L, false, false, 0.0,
                ShotBehavior.HITSCAN, 0, 0L, 0.0, false, 0.0);
        checkForm(WeaponType.ZOMBIE_SOAKER_ULTIMATE, "zombie_soaker_ultimate", "Ultimate Zombie Soaker",
                WeaponFamily.ZOMBIE_SOAKER, 1, "Ultimate",
                8.0, 1, 5L, 32, 320, 200L, 1000L, false, false, 0.0,
                ShotBehavior.HITSCAN, 0, 0L, 0.0, false, 0.0);
        check(!WeaponType.ZOMBIE_SOAKER.isAlienArcadium()
                        && !WeaponType.ZOMBIE_SOAKER_ULTIMATE.isAlienArcadium(),
                "Zombie Soaker forms are map-only, not AA catalog entries");
        check(io.github.zombiesaa.core.content.ZombieSoakerRules.isSoaker(WeaponType.ZOMBIE_SOAKER)
                        && !io.github.zombiesaa.core.content.ZombieSoakerRules.isSoaker(WeaponType.ELDER_GUN),
                "only Zombie Soaker forms use soaker rules");

        // Map-only Blow Dart rows: published Wiki base + NamuWiki ultimate detail.
        checkForm(WeaponType.BLOW_DART, "blow_dart", "Blow Dart", WeaponFamily.BLOW_DART, 0, "Base",
                10.0, 1, 20L, 10, 100, 500L, 3000L, false, false, 0.0,
                ShotBehavior.HITSCAN, 0, 0L, 0.0, false, 0.0);
        checkForm(WeaponType.BLOW_DART_ULTIMATE, "blow_dart_ultimate", "Ultimate Blow Dart",
                WeaponFamily.BLOW_DART, 1, "Ultimate",
                10.0, 1, 20L, 10, 150, 300L, 1800L, false, false, 0.0,
                ShotBehavior.HITSCAN, 0, 0L, 0.0, false, 0.0);
        check(!WeaponType.BLOW_DART.isAlienArcadium() && !WeaponType.BLOW_DART_ULTIMATE.isAlienArcadium(),
                "Blow Dart forms are map-only, not AA catalog entries");
        check(io.github.zombiesaa.core.content.BlowDartRules.isBlowDart(WeaponType.BLOW_DART)
                        && !io.github.zombiesaa.core.content.BlowDartRules.isBlowDart(WeaponType.ZOMBIE_SOAKER),
                "only Blow Dart forms use blow-dart rules");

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
                        WeaponFamily.ZAPPER, WeaponFamily.RAINBOW_RIFLE, WeaponFamily.DOUBLE_BARREL_SHOTGUN,
                        WeaponFamily.SNIPER, WeaponFamily.ROCKET_LAUNCHER, WeaponFamily.ELDER_GUN,
                        WeaponFamily.ZOMBIE_SOAKER, WeaponFamily.BLOW_DART, WeaponFamily.NAIL_GUN,
                        WeaponFamily.RAIL_GUN, WeaponFamily.BLACK_HOLE_GUN, WeaponFamily.BOWLER),
                List.of(WeaponFamily.values()), "family enum order");
        eq(10, WeaponFamily.aaFamilies().size(), "ten AA families in the AA catalog view");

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
        expected.put(WeaponFamily.SNIPER, List.of(WeaponType.SNIPER, WeaponType.SNIPER_ULTIMATE));
        expected.put(WeaponFamily.ROCKET_LAUNCHER,
                List.of(WeaponType.ROCKET_LAUNCHER, WeaponType.ROCKET_LAUNCHER_ULTIMATE));
        expected.put(WeaponFamily.ELDER_GUN, List.of(WeaponType.ELDER_GUN, WeaponType.ELDER_GUN_ULTIMATE));
        expected.put(WeaponFamily.ZOMBIE_SOAKER,
                List.of(WeaponType.ZOMBIE_SOAKER, WeaponType.ZOMBIE_SOAKER_ULTIMATE));
        expected.put(WeaponFamily.BLOW_DART, List.of(WeaponType.BLOW_DART, WeaponType.BLOW_DART_ULTIMATE));
        expected.put(WeaponFamily.NAIL_GUN, List.of(WeaponType.NAIL_GUN, WeaponType.NAIL_GUN_I,
                WeaponType.NAIL_GUN_II, WeaponType.NAIL_GUN_III));
        expected.put(WeaponFamily.RAIL_GUN, List.of(WeaponType.RAIL_GUN, WeaponType.RAIL_GUN_I,
                WeaponType.RAIL_GUN_II, WeaponType.RAIL_GUN_III));
        expected.put(WeaponFamily.BLACK_HOLE_GUN, List.of(WeaponType.BLACK_HOLE_GUN));
        expected.put(WeaponFamily.BOWLER, List.of(WeaponType.BOWLER, WeaponType.BALLER));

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
        check(WeaponFamily.byId("sniper") == WeaponFamily.SNIPER,
                "WeaponFamily.byId(sniper) resolves the map-only family");
        check(WeaponFamily.byId("rocket_launcher") == WeaponFamily.ROCKET_LAUNCHER,
                "WeaponFamily.byId(rocket_launcher) resolves the map-only family");
        check(WeaponFamily.byId("elder_gun") == WeaponFamily.ELDER_GUN,
                "WeaponFamily.byId(elder_gun) resolves the map-only family");
        check(WeaponFamily.byId("zombie_soaker") == WeaponFamily.ZOMBIE_SOAKER,
                "WeaponFamily.byId(zombie_soaker) resolves the map-only family");
        check(WeaponFamily.byId("blow_dart") == WeaponFamily.BLOW_DART,
                "WeaponFamily.byId(blow_dart) resolves the map-only family");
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
        checkChain(WeaponType.SNIPER, WeaponType.SNIPER_ULTIMATE);
        checkChain(WeaponType.ROCKET_LAUNCHER, WeaponType.ROCKET_LAUNCHER_ULTIMATE);
        checkChain(WeaponType.ELDER_GUN, WeaponType.ELDER_GUN_ULTIMATE);
        checkChain(WeaponType.ZOMBIE_SOAKER, WeaponType.ZOMBIE_SOAKER_ULTIMATE);
        checkChain(WeaponType.BLOW_DART, WeaponType.BLOW_DART_ULTIMATE);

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
        eq(1500L, totalUpgradeCost(WeaponFamily.SNIPER), "Sniper total upgrade cost");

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
        eq(29L, upgradable, "29 forms have a next upgrade (28 + base Bowler)");
        eq(17L, maxed, "17 upgraded forms are maxed (16 + Baller)");
        eq(29L * 1500L, totalCatalogUpgradeCost(), "catalog-wide upgrade cost 29 x 1500");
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

    // ------------------------------------------------------------------
    // 2026-12-20 task-44: Shotgun bbox / multi-sample cone geometry
    // ------------------------------------------------------------------

    private static final ShotgunConeRules.EntityBox GIANT_BOX =
            new ShotgunConeRules.EntityBox(-1.8, 1.8, 0.0, 12.0, -1.8, 1.8);
    private static final ShotgunConeRules.EntityBox ZOMBIE_BOX =
            new ShotgunConeRules.EntityBox(-0.3, 0.3, 0.0, 1.95, -0.3, 0.3);

    private static List<ShotgunConeRules.ConeHit> rankCone(final ShotgunConeRules.EntityBox box,
                                                           final double eyeX, final double eyeY, final double eyeZ,
                                                           final double targetX, final double targetY,
                                                           final double targetZ,
                                                           final double halfAngleDegrees,
                                                           final boolean pointBlankRelaxed) {
        return ShotgunConeRules.rankHits(eyeX, eyeY, eyeZ,
                targetX - eyeX, targetY - eyeY, targetZ - eyeZ,
                halfAngleDegrees, 24.0, pointBlankRelaxed, 3.0, 0.25, box);
    }

    private static void testShotgunConeRules() {
        final double halfAngle = WeaponType.SHOTGUN.getSpreadDegrees();
        close(18.0, halfAngle, "Shotgun cone half-angle stays 18 degrees (task-44 changes geometry, not spread)");
        close(14.0, WeaponType.DOUBLE_BARREL_SHOTGUN.getSpreadDegrees(),
                "DBSG cone half-angle stays 14 degrees");

        // Giant (vanilla 12 blocks tall, 3.6 wide): the old single sample at
        // feet + 0.55 * height (y = 6.6) missed aims at the feet / lower body.
        final double giantEyeY = 1.62;
        final double giantEyeZ = -6.0;
        final double[] giantAimHeights = {0.0, 0.5, 1.5, 3.0, 5.0, 6.6, 9.0, 11.5, 12.0};
        for (final double aimHeight : giantAimHeights) {
            final List<ShotgunConeRules.ConeHit> hits = rankCone(GIANT_BOX,
                    0.0, giantEyeY, giantEyeZ, 0.0, aimHeight, 0.0, halfAngle, false);
            check(!hits.isEmpty(), "Giant hit when aiming at body height y=" + aimHeight);
            final ShotgunConeRules.ConeHit hit = hits.get(0);
            check(hit.directHit(), "Giant aim y=" + aimHeight + " resolves to an exact crosshair/bbox hit");
            close(0.0, hit.angleDegrees(), "Giant direct hit y=" + aimHeight + " has zero angle");
            close(-1.8, hit.z(), "Giant direct hit y=" + aimHeight + " lands on the front face z=-1.8");
            final double expectedY = giantEyeY + (4.2 / 6.0) * (aimHeight - giantEyeY);
            close(expectedY, hit.y(), "Giant direct hit y=" + aimHeight + " is the exact ray/bbox entry height");
            check(expectedY >= 0.0 && expectedY <= 12.0, "Giant entry y=" + expectedY + " is inside the bbox");
        }
        // Why the old code missed: angle from aim to the 55 % point (y=6.6).
        final double legacySampleY = 12.0 * 0.55;
        for (final double aimHeight : new double[]{0.0, 1.5}) {
            final double aimDy = aimHeight - giantEyeY;
            final double aimDz = -giantEyeZ;
            final double sampleDy = legacySampleY - giantEyeY;
            final double sampleDz = -giantEyeZ;
            final double cos = (aimDy * sampleDy + aimDz * sampleDz)
                    / (Math.sqrt(aimDy * aimDy + aimDz * aimDz) * Math.sqrt(sampleDy * sampleDy + sampleDz * sampleDz));
            final double legacyAngle = Math.toDegrees(Math.acos(cos));
            check(legacyAngle > halfAngle,
                    "legacy 55% single sample misses Giant aim y=" + aimHeight + " (angle " + legacyAngle + " > 18)");
        }
        // Giant corner / edge aim: still an exact hit inside the bbox.
        final List<ShotgunConeRules.ConeHit> giantCorner = rankCone(GIANT_BOX,
                0.0, giantEyeY, giantEyeZ, 1.7, 0.2, 1.7, halfAngle, false);
        check(!giantCorner.isEmpty() && giantCorner.get(0).directHit(), "Giant foot/right-corner aim is a direct hit");
        close(-1.8, giantCorner.get(0).z(), "Giant corner aim enters through the front face");
        check(giantCorner.get(0).x() > 0.5 && giantCorner.get(0).y() < 2.0,
                "Giant corner aim entry point is at the right foot side (x=" + giantCorner.get(0).x()
                        + ", y=" + giantCorner.get(0).y() + ")");
        // Rank order: direct hit first, then non-direct samples by angle.
        final List<ShotgunConeRules.ConeHit> giantFeet = rankCone(GIANT_BOX,
                0.0, giantEyeY, giantEyeZ, 0.0, 0.0, 0.0, halfAngle, false);
        check(giantFeet.size() > 1, "Giant feet aim also yields cone-spill samples behind the direct hit");
        for (int i = 1; i < giantFeet.size(); i++) {
            check(giantFeet.get(i - 1).angleDegrees() <= giantFeet.get(i).angleDegrees() + 1.0e-9,
                    "cone candidates are ranked by non-decreasing angle at index " + i);
            if (i > 1) {
                check(!giantFeet.get(i).directHit(), "only the first candidate can be the direct hit");
            }
        }
        check(!giantFeet.get(1).directHit(), "the second Giant-feet candidate is a bbox sample, not a direct hit");

        // Normal-size zombie (0.6 wide, 1.95 tall): torso / head / feet direct
        // hits, torso regression, behind and outside-cone exclusions.
        final double zombieEyeY = 1.62;
        final double zombieEyeZ = -4.0;
        final List<ShotgunConeRules.ConeHit> torso = rankCone(ZOMBIE_BOX,
                0.0, zombieEyeY, zombieEyeZ, 0.0, 1.0, 0.0, halfAngle, false);
        check(!torso.isEmpty() && torso.get(0).directHit(), "normal zombie torso aim still hits directly");
        close(-0.3, torso.get(0).z(), "normal zombie torso hit lands on the front face z=-0.3");
        close(zombieEyeY + (3.7 / 4.0) * (1.0 - zombieEyeY), torso.get(0).y(), "normal zombie torso entry height");
        final List<ShotgunConeRules.ConeHit> head = rankCone(ZOMBIE_BOX,
                0.0, zombieEyeY, zombieEyeZ, 0.0, 1.8, 0.0, halfAngle, false);
        check(!head.isEmpty() && head.get(0).directHit(), "normal zombie head aim hits directly");
        close(zombieEyeY + (3.7 / 4.0) * (1.8 - zombieEyeY), head.get(0).y(), "normal zombie head entry height");
        final List<ShotgunConeRules.ConeHit> legs = rankCone(ZOMBIE_BOX,
                0.0, zombieEyeY, zombieEyeZ, 0.0, 0.1, 0.0, halfAngle, false);
        check(!legs.isEmpty() && legs.get(0).directHit(), "normal zombie leg aim hits directly");
        close(zombieEyeY + (3.7 / 4.0) * (0.1 - zombieEyeY), legs.get(0).y(), "normal zombie leg entry height");
        final List<ShotgunConeRules.ConeHit> legacyTorso = rankCone(ZOMBIE_BOX,
                0.0, zombieEyeY, zombieEyeZ, 0.0, 1.95 * 0.55, 0.0, halfAngle, false);
        check(!legacyTorso.isEmpty() && legacyTorso.get(0).directHit(),
                "old 55%-height torso aim is still a direct hit for a normal zombie");
        // 45 degrees off to the side at 3.7 blocks: outside the strict cone and
        // outside the 3-block point-blank relaxation radius.
        final List<ShotgunConeRules.ConeHit> offSide = ShotgunConeRules.rankHits(0.0, zombieEyeY, zombieEyeZ,
                4.0, 0.0, 4.0, halfAngle, 24.0, false, 3.0, 0.25, ZOMBIE_BOX);
        check(offSide.isEmpty(), "zombie 45 degrees off the crosshair is outside the 18-degree cone");
        final List<ShotgunConeRules.ConeHit> offSideRelaxed = ShotgunConeRules.rankHits(0.0, zombieEyeY, zombieEyeZ,
                4.0, 0.0, 4.0, halfAngle, 24.0, true, 3.0, 0.25, ZOMBIE_BOX);
        check(offSideRelaxed.isEmpty(), "point-blank relaxation does not reach a zombie ~3.7 blocks away");
        // Aiming away from a zombie behind the player / behind the aim ray.
        final List<ShotgunConeRules.ConeHit> behind = ShotgunConeRules.rankHits(0.0, zombieEyeY, -0.5,
                0.0, 0.0, -1.0, halfAngle, 24.0, true, 3.0, 0.25, ZOMBIE_BOX);
        check(behind.isEmpty(), "zombie behind the aim direction is never hit, even point-blank relaxed");
        final List<ShotgunConeRules.ConeHit> aimedAway = ShotgunConeRules.rankHits(0.0, zombieEyeY, -4.0,
                0.0, 0.0, -1.0, halfAngle, 24.0, true, 3.0, 0.25, ZOMBIE_BOX);
        check(aimedAway.isEmpty(), "aiming away from a zombie in front gives no hit");
        // Point-blank relaxation preserved: 45-degree aim at ~1 block, relaxed
        // only, and never a direct ray hit.
        final List<ShotgunConeRules.ConeHit> pointBlankStrict = ShotgunConeRules.rankHits(0.0, zombieEyeY, -1.2,
                1.2, 0.0, 1.2, halfAngle, 24.0, false, 3.0, 0.25, ZOMBIE_BOX);
        check(pointBlankStrict.isEmpty(), "45-degree off-axis zombie beside the player is outside the strict cone");
        final List<ShotgunConeRules.ConeHit> pointBlank = ShotgunConeRules.rankHits(0.0, zombieEyeY, -1.2,
                1.2, 0.0, 1.2, halfAngle, 24.0, true, 3.0, 0.25, ZOMBIE_BOX);
        check(!pointBlank.isEmpty(), "point-blank relaxation still catches a zombie within 3 blocks");
        check(!pointBlank.get(0).directHit(), "point-blank catch comes from a bbox sample, not the aim ray");
        check(pointBlank.get(0).distance() <= 3.0, "point-blank hit lies inside the relaxed radius");
        // Range is measured to the bbox hit, not to the body centre.
        final List<ShotgunConeRules.ConeHit> inRange = rankCone(ZOMBIE_BOX,
                0.0, zombieEyeY, -22.0, 0.0, 1.0, 0.0, halfAngle, false);
        check(!inRange.isEmpty() && inRange.get(0).directHit(), "normal zombie at 21.7 blocks is in range");
        // The front face is 21.7 blocks away horizontally; the ray also drops
        // 0.62 * (21.7 / 22) in y by then, so its length is slightly larger.
        close(Math.sqrt(21.7 * 21.7 + Math.pow(0.62 * 21.7 / 22.0, 2)), inRange.get(0).distance(),
                "range is measured to the bbox front-face hit point");
        final List<ShotgunConeRules.ConeHit> outOfRange = rankCone(ZOMBIE_BOX,
                0.0, zombieEyeY, -25.0, 0.0, 1.0, 0.0, halfAngle, false);
        check(outOfRange.isEmpty(), "normal zombie 24.7 blocks away is beyond the 24-block blast range");

        // Cone spill (non-direct) on a Giant edge: 14-degree DBSG still catches
        // the right edge of the bbox; a 6-degree cone no longer reaches it
        // (closest bbox sample for this aim is at ~7.14 degrees).
        final List<ShotgunConeRules.ConeHit> dbgSplash = rankCone(GIANT_BOX,
                0.0, giantEyeY, giantEyeZ, 2.8, 6.0, 0.0, WeaponType.DOUBLE_BARREL_SHOTGUN.getSpreadDegrees(), false);
        check(!dbgSplash.isEmpty(), "off-centre Giant edge is caught by the 14-degree DBSG cone (bbox AOE)");
        check(!dbgSplash.get(0).directHit(), "off-centre Giant edge is a bbox sample, not a direct aim-ray hit");
        check(dbgSplash.get(0).x() > 0.7, "best Giant edge sample is on the aimed right side (x=" + dbgSplash.get(0).x() + ")");
        check(dbgSplash.get(0).angleDegrees() <= 14.0 + 1.0e-9, "Giant edge sample lies inside the 14-degree cone");
        check(rankCone(GIANT_BOX, 0.0, giantEyeY, giantEyeZ, 2.8, 6.0, 0.0, 6.0, false).isEmpty(),
                "the same off-centre Giant edge is outside a 6-degree cone (sampling grid stays bounded)");

        // firstVisible walks the ranking and keeps the first visible candidate.
        final ShotgunConeRules.ConeHit lowVisible = ShotgunConeRules.firstVisible(giantFeet,
                candidate -> !candidate.directHit() && candidate.y() <= 2.0);
        check(lowVisible != null, "firstVisible finds a lower-body sample when the direct hit is blocked");
        check(lowVisible != null && !lowVisible.directHit() && lowVisible.y() <= 2.0,
                "firstVisible skips the blocked direct hit and chooses the first visible low sample (y="
                        + (lowVisible == null ? null : lowVisible.y()) + ")");
        check(ShotgunConeRules.firstVisible(giantFeet, candidate -> false) == null,
                "firstVisible returns null when every candidate is blocked");
        eq(giantFeet.get(0), ShotgunConeRules.firstVisible(giantFeet, candidate -> true),
                "firstVisible returns the top-ranked candidate when it is visible");
        check(ShotgunConeRules.firstVisible(List.of(), candidate -> true) == null, "firstVisible on an empty list is null");
        check(ShotgunConeRules.firstVisible(null, null) == null, "firstVisible on a null list is null");

        // Slab ray/bbox helper and invalid inputs.
        close(4.7, ShotgunConeRules.rayBoxEntry(0.0, 1.0, -5.0, 0.0, 0.0, 1.0, ZOMBIE_BOX),
                "rayBoxEntry returns the distance to the near z face");
        check(Double.isInfinite(ShotgunConeRules.rayBoxEntry(0.0, 10.0, -5.0, 0.0, 0.0, 1.0, ZOMBIE_BOX)),
                "rayBoxEntry reports infinity for a ray above the box");
        close(0.0, ShotgunConeRules.rayBoxEntry(0.0, 1.0, 0.0, 0.0, 0.0, 1.0, ZOMBIE_BOX),
                "rayBoxEntry returns 0 when the origin is inside the box");
        check(ShotgunConeRules.rankHits(0.0, 0.0, 0.0, 0.0, 0.0, 0.0, 18.0, 24.0, true, 3.0, 0.25, GIANT_BOX).isEmpty(),
                "zero-length aim yields no cone hits");
        check(ShotgunConeRules.rankHits(0.0, 1.62, -6.0, 0.0, 0.0, 6.0, 18.0, 24.0, true, 3.0, 0.25, null).isEmpty(),
                "null bbox yields no cone hits");
        check(ShotgunConeRules.rankHits(0.0, 1.62, -6.0, 0.0, 0.0, 6.0, 18.0, 0.0, true, 3.0, 0.25, GIANT_BOX).isEmpty(),
                "zero range yields no cone hits");
        check(!new ShotgunConeRules.EntityBox(0.0, 0.0, 1.0, 0.0, 0.0, 0.0).valid(), "inverted bbox is invalid");
    }

    // ------------------------------------------------------------------
    // 2026-12-20 task-47: Zapper bounce rotation / distinct kill ledger
    // ------------------------------------------------------------------

    private static List<Integer> bounceSequence(final int poolSize, final int hits, final int... diesOnFirstHit) {
        final Set<Integer> dies = new HashSet<>();
        for (final int index : diesOnFirstHit) {
            dies.add(index);
        }
        final ChainLightningRules.BounceRotation rotation = new ChainLightningRules.BounceRotation(poolSize);
        final List<Integer> sequence = new ArrayList<>();
        final Set<Integer> removed = new HashSet<>();
        for (int delivered = 0; delivered < hits; delivered++) {
            final int index = rotation.next();
            if (index < 0) {
                break;
            }
            sequence.add(index);
            if (dies.contains(index) && removed.add(index)) {
                rotation.remove(index);
            }
        }
        return sequence;
    }

    private static List<Integer> cappedBounceSequence(final int poolSize, final int hits, final int cap,
                                                       final int... diesOnFirstHit) {
        final Set<Integer> dies = new HashSet<>();
        for (final int index : diesOnFirstHit) {
            dies.add(index);
        }
        final ChainLightningRules.BounceRotation rotation =
                new ChainLightningRules.BounceRotation(poolSize, cap);
        final List<Integer> sequence = new ArrayList<>();
        final Set<Integer> removed = new HashSet<>();
        for (int delivered = 0; delivered < hits; delivered++) {
            final int index = rotation.next();
            if (index < 0) {
                break;
            }
            sequence.add(index);
            if (dies.contains(index) && removed.add(index)) {
                rotation.remove(index);
            } else {
                rotation.recordHit(index);
            }
        }
        return sequence;
    }

    private static void testChainLightningRules() {
        eq(4, ChainLightningRules.hitCount(WeaponType.ZAPPER.getSpecialTargets()),
                "Zapper base lands 4 hits (specialTargets)");
        eq(5, ChainLightningRules.hitCount(WeaponType.ZAPPER_ULTIMATE.getSpecialTargets()),
                "Ultimate Zapper lands 5 hits (specialTargets)");
        eq(1, ChainLightningRules.hitCount(0), "hitCount floors at 1 for a defensive zero");
        eq(1, ChainLightningRules.hitCount(-7), "hitCount floors at 1 for a negative value");
        eq(2, ChainLightningRules.maxHitsPerTarget(WeaponType.ZAPPER),
                "base Zapper per-target cap = 2 hits");
        eq(3, ChainLightningRules.maxHitsPerTarget(WeaponType.ZAPPER_ULTIMATE),
                "Ultimate Zapper per-target cap = 3 hits");

        // Enough living targets: each of the 4 / 5 different targets exactly once.
        eq(List.of(0, 1, 2, 3), bounceSequence(4, 4), "4 targets -> 4 distinct hits");
        eq(List.of(0, 1, 2, 3, 4), bounceSequence(5, 5), "5 targets -> 5 distinct hits");
        eq(List.of(0, 0), cappedBounceSequence(1, 4, 2),
                "lone base target is capped at 2 hits");
        eq(List.of(0, 0, 0), cappedBounceSequence(1, 5, 3),
                "lone Ultimate target is capped at 3 hits");
        eq(List.of(0, 1, 0, 1), cappedBounceSequence(2, 4, 2),
                "two targets each take 2 base hits (A B A B)");
        eq(List.of(0, 1, 0, 1, 0), cappedBounceSequence(2, 5, 3),
                "two targets take 3 + 2 Ultimate hits (A B A B A)");
        eq(List.of(0, 1, 2, 0), cappedBounceSequence(3, 4, 2),
                "three targets take base hits A B C A before the primary caps");
        // Fewer targets: keep bouncing over the living ones until hits are spent.
        eq(List.of(0), bounceSequence(1, 1), "one target, 1 hit");
        eq(List.of(0, 0, 0, 0), bounceSequence(1, 4), "single target is hit 4 times (A A A A)");
        eq(List.of(0, 0, 0, 0, 0), bounceSequence(1, 5), "single target Ultimate is hit 5 times");
        eq(List.of(0, 1, 0, 1), bounceSequence(2, 4), "two targets alternate A B A B for 4 hits");
        eq(List.of(0, 1, 0, 1, 0), bounceSequence(2, 5), "two targets alternate A B A B A for 5 hits");
        eq(List.of(0, 1, 2, 0, 1), bounceSequence(3, 5), "three targets cycle A B C A B for 5 hits");
        // Death removal: a target dying on its hit is dropped immediately.
        eq(List.of(0, 1, 1, 1, 1), bounceSequence(2, 5, 0),
                "A dies on hit 1 -> the remaining 4 hits bounce only on B");
        eq(List.of(0, 1, 2, 0, 2), bounceSequence(3, 5, 1),
                "B dies on its hit -> rotation continues A C A C");
        eq(List.of(0, 1, 2, 1, 1), bounceSequence(3, 5, 0, 2),
                "A and C die -> every later hit goes to the sole survivor B");
        eq(List.of(0, 1), bounceSequence(2, 4, 0, 1),
                "all targets dead -> the chain stops early instead of hitting corpses");
        eq(List.of(0, 1, 2, 3), bounceSequence(4, 4, 1),
                "one of four targets dies after its single hit -> remaining distinct hits unchanged");

        // BounceRotation edge cases.
        final ChainLightningRules.BounceRotation empty = new ChainLightningRules.BounceRotation(0);
        eq(0, empty.livingCount(), "empty rotation has no living targets");
        eq(-1, empty.next(), "empty rotation has no next target");
        empty.remove(0);
        eq(-1, empty.next(), "removing from an empty rotation is a no-op");
        eq(-1, new ChainLightningRules.BounceRotation(-3).next(), "negative pool size is treated as empty");
        final ChainLightningRules.BounceRotation rotation = new ChainLightningRules.BounceRotation(3);
        eq(3, rotation.livingCount(), "rotation starts with the full pool alive");
        eq(0, rotation.next(), "rotation starts at the primary target");
        rotation.remove(1);
        rotation.remove(1);
        rotation.remove(99);
        eq(2, rotation.livingCount(), "double/unknown removal only drops the target once");
        eq(2, rotation.next(), "after the primary, the next living candidate is served");
        eq(0, rotation.next(), "rotation wraps back to the primary");
        rotation.remove(0);
        eq(1, rotation.livingCount(), "primary removal leaves the last survivor");
        eq(2, rotation.next(), "sole survivor keeps being served");
        eq(2, rotation.next(), "sole survivor repeats until the hit budget is spent");
        rotation.remove(2);
        eq(0, rotation.livingCount(), "last survivor removed -> rotation empty");
        eq(-1, rotation.next(), "no next target after the last survivor dies");

        // Distinct-target kill ledger: repeated reports for one target count once.
        final ChainLightningRules.KillLedger kills = new ChainLightningRules.KillLedger();
        final UUID first = new UUID(0L, 1L);
        final UUID second = new UUID(0L, 2L);
        eq(0, kills.killCount(), "kill ledger starts empty");
        check(kills.recordKill(first), "first kill of target A is recorded");
        check(!kills.recordKill(first), "a repeated kill report for target A is ignored");
        eq(1, kills.killCount(), "target A counted once even after a duplicate kill report");
        check(kills.recordKill(second), "first kill of target B is recorded");
        check(!kills.recordKill(null), "null target is never counted");
        eq(2, kills.killCount(), "two distinct targets -> killCount 2");
    }

    // ------------------------------------------------------------------
    // 2026-12-20 task-50: reload feedback rules
    // ------------------------------------------------------------------

    private static void testReloadFeedbackRules() {
        eq("RELOADING", ReloadFeedbackRules.RELOADING_TEXT, "reloading actionbar text is exactly RELOADING");

        // Full-magazine left click: silent, no reload started.
        final WeaponState full = new WeaponState(WeaponType.PISTOL);
        check(ReloadFeedbackRules.magazineIsFull(WeaponType.PISTOL, full), "fresh Pistol magazine is full");
        check(!full.beginReload(1_000L), "full-magazine beginReload still refuses to start");
        check(!full.isReloading(1_000L), "full-magazine left click leaves the gun not reloading");
        eq(WeaponType.PISTOL.getMagazineSize(), full.getAmmoInMagazine(),
                "full-magazine left click consumes no ammo");
        check(!ReloadFeedbackRules.magazineIsFull(WeaponType.RIFLE, full),
                "a state of another weapon type is not 'full' for the held type");
        check(!ReloadFeedbackRules.magazineIsFull(WeaponType.KNIFE, new WeaponState(WeaponType.KNIFE)),
                "melee Knife is never a full-magazine firearm");
        check(!ReloadFeedbackRules.magazineIsFull(null, full), "null type is not a full magazine");
        check(!ReloadFeedbackRules.magazineIsFull(WeaponType.PISTOL, null), "null state is not a full magazine");

        final WeaponState pistol = new WeaponState(WeaponType.PISTOL);
        pistol.consumeAmmo(2);
        check(!ReloadFeedbackRules.magazineIsFull(WeaponType.PISTOL, pistol),
                "Pistol missing 2 rounds is not full");
        final long reloadStart = 10_000L;
        final long pistolEnd = reloadStart + WeaponType.PISTOL.getReloadMillis();
        check(pistol.beginReload(reloadStart), "Pistol reload starts at 10000");
        check(ReloadFeedbackRules.showsReloadingIndicator(true, false, WeaponType.PISTOL, pistol, reloadStart),
                "held reloading gun shows RELOADING right at reload start");
        check(ReloadFeedbackRules.showsReloadingIndicator(true, false, WeaponType.PISTOL, pistol, pistolEnd - 1L),
                "held reloading gun still shows RELOADING 1 ms before completion");
        check(!ReloadFeedbackRules.showsReloadingIndicator(true, false, WeaponType.PISTOL, pistol, pistolEnd),
                "RELOADING is gone once the reload reaches its completion instant");
        check(!ReloadFeedbackRules.showsReloadingIndicator(true, true, WeaponType.PISTOL, pistol, reloadStart + 1L),
                "downed player never shows RELOADING");
        check(!ReloadFeedbackRules.showsReloadingIndicator(false, false, WeaponType.PISTOL, pistol, reloadStart + 1L),
                "non-RUNNING session never shows RELOADING");
        check(!ReloadFeedbackRules.showsReloadingIndicator(true, false, WeaponType.RIFLE, pistol, reloadStart + 1L),
                "holding another gun (Rifle) does not show the Pistol's reload indicator");
        check(!ReloadFeedbackRules.showsReloadingIndicator(true, false, WeaponType.KNIFE, pistol, reloadStart + 1L),
                "holding melee Knife does not show RELOADING even while another gun reloads");
        check(!ReloadFeedbackRules.showsReloadingIndicator(true, false, null, pistol, reloadStart + 1L),
                "empty hand does not show RELOADING");
        check(!ReloadFeedbackRules.showsReloadingIndicator(true, false, WeaponType.PISTOL, null, reloadStart + 1L),
                "missing held state does not show RELOADING");
        check(!ReloadFeedbackRules.showsReloadingIndicator(true, false, WeaponType.ZAPPER,
                        new WeaponState(WeaponType.ZAPPER), reloadStart + 1L),
                "a non-reloading Zapper state never shows RELOADING");

        // Reload in another gun while the player holds a different reloading gun.
        final WeaponState rifle = new WeaponState(WeaponType.RIFLE);
        rifle.consumeAmmo(1);
        check(rifle.beginReload(reloadStart), "Rifle reload starts independently");
        final long rifleEnd = reloadStart + WeaponType.RIFLE.getReloadMillis();
        check(ReloadFeedbackRules.showsReloadingIndicator(true, false, WeaponType.RIFLE, rifle, reloadStart + 1L),
                "switching to another gun that is itself reloading shows RELOADING for that gun");
        check(ReloadFeedbackRules.showsReloadingIndicator(true, false, WeaponType.RIFLE, rifle, rifleEnd - 1L),
                "Rifle keeps showing RELOADING until its own completion time");
        check(!ReloadFeedbackRules.showsReloadingIndicator(true, false, WeaponType.RIFLE, rifle, rifleEnd),
                "Rifle indicator is gone at the Rifle completion instant");
        check(!ReloadFeedbackRules.showsReloadingIndicator(true, false, WeaponType.PISTOL, pistol, pistolEnd + 1L),
                "Pistol reload indicator is gone once its own reload completed");
        final WeaponState zapper = new WeaponState(WeaponType.ZAPPER);
        zapper.consumeAmmo(1);
        check(zapper.beginReload(reloadStart), "Zapper reload starts independently (2000 ms)");
        final long zapperEnd = reloadStart + WeaponType.ZAPPER.getReloadMillis();
        check(zapperEnd > pistolEnd, "Zapper reload is longer than the Pistol reload (test premise)");
        check(ReloadFeedbackRules.showsReloadingIndicator(true, false, WeaponType.ZAPPER, zapper, pistolEnd + 1L),
                "longer Zapper reload still shows RELOADING after the Pistol reload duration");
        check(!ReloadFeedbackRules.showsReloadingIndicator(true, false, WeaponType.ZAPPER, zapper, zapperEnd),
                "Zapper indicator is gone at its own completion instant");

        // Completion: after settlement the magazine is full again and no
        // RELOADING is shown.
        check(pistol.tick(pistolEnd), "Pistol reload settles at its completion time");
        check(ReloadFeedbackRules.magazineIsFull(WeaponType.PISTOL, pistol),
                "Pistol magazine is full again after settlement");
        check(!ReloadFeedbackRules.showsReloadingIndicator(true, false, WeaponType.PISTOL, pistol, pistolEnd + 1L),
                "settled, full Pistol no longer shows RELOADING");

        // Per-HUD-tick actionbar table.
        eq(ReloadFeedbackRules.ActionBarAction.SHOW_RELOADING,
                ReloadFeedbackRules.actionBarAction(true, false, false), "reload start -> SHOW_RELOADING");
        eq(ReloadFeedbackRules.ActionBarAction.SHOW_RELOADING,
                ReloadFeedbackRules.actionBarAction(true, true, false),
                "still reloading -> SHOW_RELOADING refreshed every HUD tick");
        eq(ReloadFeedbackRules.ActionBarAction.NONE,
                ReloadFeedbackRules.actionBarAction(true, true, true),
                "transient feedback hold wins while reloading -> NONE");
        eq(ReloadFeedbackRules.ActionBarAction.NONE,
                ReloadFeedbackRules.actionBarAction(true, false, true),
                "feedback hold active before the indicator appeared -> NONE until it expires");
        eq(ReloadFeedbackRules.ActionBarAction.CLEAR,
                ReloadFeedbackRules.actionBarAction(false, true, false),
                "reload completed / switched gun / downed -> CLEAR");
        eq(ReloadFeedbackRules.ActionBarAction.NONE,
                ReloadFeedbackRules.actionBarAction(false, true, true),
                "indicator ended under a feedback hold -> NONE (the hold owns the bar)");
        eq(ReloadFeedbackRules.ActionBarAction.NONE,
                ReloadFeedbackRules.actionBarAction(false, false, false),
                "no reload and nothing shown -> NONE");
        eq(ReloadFeedbackRules.ActionBarAction.NONE,
                ReloadFeedbackRules.actionBarAction(false, false, true),
                "no reload, indicator never shown, feedback hold -> NONE");

        // Timeline: Pistol reload 10000..11000, HUD ticks every 500 ms.
        final WeaponState timeline = new WeaponState(WeaponType.PISTOL);
        timeline.consumeAmmo(3);
        final long start = 10_000L;
        final long end = start + WeaponType.PISTOL.getReloadMillis();
        check(timeline.beginReload(start), "timeline Pistol reload starts");
        boolean shown = false;
        final List<ReloadFeedbackRules.ActionBarAction> actions = new ArrayList<>();
        for (long t = start; t <= end + 500L; t += 500L) {
            final boolean show = ReloadFeedbackRules.showsReloadingIndicator(true, false, WeaponType.PISTOL, timeline, t);
            final ReloadFeedbackRules.ActionBarAction action = ReloadFeedbackRules.actionBarAction(show, shown, false);
            actions.add(action);
            if (action == ReloadFeedbackRules.ActionBarAction.SHOW_RELOADING) {
                shown = true;
            } else if (action == ReloadFeedbackRules.ActionBarAction.CLEAR) {
                shown = false;
            }
        }
        final int expectedTicks = (int) ((end + 500L - start) / 500L) + 1;
        eq(expectedTicks, actions.size(), "timeline covers every 500 ms HUD tick");
        for (int i = 0; i < actions.size(); i++) {
            final long t = start + 500L * i;
            final ReloadFeedbackRules.ActionBarAction expected = t < end
                    ? ReloadFeedbackRules.ActionBarAction.SHOW_RELOADING
                    : (t == end ? ReloadFeedbackRules.ActionBarAction.CLEAR
                            : ReloadFeedbackRules.ActionBarAction.NONE);
            eq(expected, actions.get(i), "reload timeline action at t=" + t);
        }
        check(!shown, "timeline clears the RELOADING indicator once and leaves it off");
    }
}
