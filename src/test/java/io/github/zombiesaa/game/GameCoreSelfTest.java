package io.github.zombiesaa.game;
import io.github.zombiesaa.runtime.RuntimeSupport;
import io.github.zombiesaa.core.content.WeaponFamily;
import io.github.zombiesaa.core.session.ReviveRules;
import io.github.zombiesaa.core.session.HungerLock;
import io.github.zombiesaa.core.session.GameSession;
import io.github.zombiesaa.core.session.GameRules;
import io.github.zombiesaa.core.session.GamePlayer;
import io.github.zombiesaa.core.session.GamePhase;

import io.github.zombiesaa.core.content.ArmorTier;
import io.github.zombiesaa.core.content.PerkType;
import io.github.zombiesaa.core.content.SkillType;
import io.github.zombiesaa.core.content.TeamService;
import io.github.zombiesaa.hud.SidebarPlayerStatus;
import io.github.zombiesaa.hud.TabDisplayName;
import io.github.zombiesaa.core.session.WeaponState;
import io.github.zombiesaa.core.session.WeaponState.FireResult;
import io.github.zombiesaa.core.content.WeaponType;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Objects;
import java.util.UUID;

/**
 * Dependency-free self-test for the M2 pure game/weapon core: GameRules,
 * WeaponType, WeaponState, GamePlayer and GameSession. Run with
 * scripts/test-game.ps1 (classpath is only plugin/target/classes -- no Paper
 * API jar involved).
 *
 * <p>Prints {@code GAME_SELFTEST_PASS=<n>} on success; the first failed check
 * throws AssertionError, which makes the JVM exit non-zero.</p>
 */
public final class GameCoreSelfTest {
    private static int passed = 0;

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

    private static UUID id(final int n) {
        return new UUID(0L, n);
    }

    public static void main(final String[] args) {
        testRules();
        testWeaponTypes();
        testWeaponState();
        testGamePlayer();
        testSessionConstruction();
        testLifecycleAndKills();
        testGoldMultiplier();
        testWeaponHitGold();
        testDoors();
        testWindows();
        testDownedAndAllDown();
        testDeadAndRoundStartRevive();
        testGameOverFreezesGameplay();
        testArmorLadderAndDisplay();
        testReviveRules();
        testPerkRetentionRules();
        testTabDisplayNameRules();
        testHungerLockRules();

        System.out.println("GAME_SELFTEST_PASS=" + passed);
    }

    // ------------------------------------------------------------------
    // GameRules
    // ------------------------------------------------------------------

    private static void testRules() {
        eq(10L, GameRules.KILL_GOLD, "KILL_GOLD is 10");
        eq(10L, GameRules.WINDOW_REPAIR_GOLD, "WINDOW_REPAIR_GOLD is 10");
        eq(1L, GameRules.INITIAL_ROUND, "INITIAL_ROUND is 1");
        eq(1500L, GameRules.DEFAULT_DOOR_COST, "DEFAULT_DOOR_COST is 1500");
        eq(100L, GameRules.DEFAULT_GOLD_MULTIPLIER_PERCENT, "default multiplier is 100");

        eq(10L, GameRules.applyPercent(10L, 100L), "applyPercent: 10 @ 100% = 10");
        eq(20L, GameRules.applyPercent(10L, 200L), "applyPercent: 10 @ 200% = 20");
        eq(0L, GameRules.applyPercent(10L, 0L), "applyPercent: 10 @ 0% = 0");
        eq(22L, GameRules.applyPercent(15L, 150L), "applyPercent floors 22.5 down to 22");
        eq(17L, GameRules.applyPercent(7L, 250L), "applyPercent floors 17.5 down to 17");
        eq(0L, GameRules.applyPercent(1L, 99L), "applyPercent floors 0.99 down to 0");
        eq(0L, GameRules.applyPercent(0L, 500L), "applyPercent of 0 base is 0");
        eq(Long.MAX_VALUE, GameRules.applyPercent(Long.MAX_VALUE, 100L), "applyPercent keeps Long.MAX_VALUE at 100%");
        eq(Long.MAX_VALUE, GameRules.applyPercent(Long.MAX_VALUE, 200L), "applyPercent saturates instead of overflowing");
        eq(Long.MAX_VALUE, GameRules.applyPercent(Long.MAX_VALUE, Long.MAX_VALUE), "applyPercent saturates huge products");

        expectThrows(IllegalArgumentException.class, () -> GameRules.applyPercent(-1L, 100L),
                "applyPercent rejects negative base");
        expectThrows(IllegalArgumentException.class, () -> GameRules.applyPercent(10L, -1L),
                "applyPercent rejects negative percent");
    }

    // ------------------------------------------------------------------
    // WeaponType
    // ------------------------------------------------------------------

    private static void testWeaponTypes() {
        // P7 R7-02: the AA 27-form / 10-family catalog is unchanged (aaEntries/
        // aaFamilies); the map-only Standard30 Sniper family is appended.
        eq(27, WeaponType.aaEntries().size(), "27 AA weapon forms across 10 AA families");
        eq(10L, io.github.zombiesaa.core.content.WeaponFamily.aaFamilies().size(), "10 AA weapon families");
        eq(45L, WeaponType.values().length, "27 AA + 5 x 2 map-only + Nail Gun 4 + Rail Gun 4");
        eq(17L, io.github.zombiesaa.core.content.WeaponFamily.values().length,
                "10 AA weapon families + 7 map-only families");
        eq(45, WeaponType.entries().size(), "WeaponType.entries has all 45 forms");
        eq(17, WeaponType.baseTypes().size(), "WeaponType.baseTypes has the 17 base forms");
        eq(WeaponType.KNIFE, WeaponType.values()[0], "KNIFE is the first constant");
        eq(WeaponType.PISTOL, WeaponType.values()[1], "PISTOL is the second constant");
        eq(WeaponType.RIFLE, WeaponType.values()[2], "RIFLE is the third constant");
        eq(WeaponType.SHOTGUN, WeaponType.values()[3], "SHOTGUN is the fourth constant");

        eq("knife", WeaponType.KNIFE.getId(), "knife id");
        eq("Knife", WeaponType.KNIFE.getDisplayName(), "knife display name");
        eq(6.0, WeaponType.KNIFE.getDamage(), "knife damage 6.0");
        eq(1L, WeaponType.KNIFE.getPellets(), "knife single target");
        eq(10L, WeaponType.KNIFE.getHitGold(), "knife hit gold 10");
        eq(0L, WeaponType.KNIFE.getMagazineSize(), "knife has no magazine");
        eq(0L, WeaponType.KNIFE.getReserveAmmo(), "knife has no reserve");
        eq(500L, WeaponType.KNIFE.getFireIntervalMillis(), "knife fire interval 500 ms");
        eq(0L, WeaponType.KNIFE.getReloadMillis(), "knife reload time 0");
        check(WeaponType.KNIFE.isMelee(), "knife is melee");
        check(!WeaponType.KNIFE.isFirearm(), "knife is not a firearm");
        check(WeaponType.KNIFE.isInfiniteAmmo(), "knife has infinite ammo");
        eq(0.0, WeaponType.KNIFE.getSpreadDegrees(), "knife has no spread");

        eq("pistol", WeaponType.PISTOL.getId(), "pistol id");
        eq("Pistol", WeaponType.PISTOL.getDisplayName(), "pistol display name");
        eq(6.0, WeaponType.PISTOL.getDamage(), "pistol damage 6.0");
        eq(1L, WeaponType.PISTOL.getPellets(), "pistol fires one projectile");
        eq(10L, WeaponType.PISTOL.getHitGold(), "pistol hit gold 10");
        eq(10L, WeaponType.PISTOL.getMagazineSize(), "pistol magazine 10");
        eq(300L, WeaponType.PISTOL.getReserveAmmo(), "pistol reserve 300");
        eq(500L, WeaponType.PISTOL.getFireIntervalMillis(), "pistol fire interval 500 ms");
        eq(1500L, WeaponType.PISTOL.getReloadMillis(), "pistol reload 1500 ms");
        check(!WeaponType.PISTOL.isMelee(), "pistol is not melee");
        check(WeaponType.PISTOL.isFirearm(), "pistol is a firearm");
        check(!WeaponType.PISTOL.isInfiniteAmmo(), "pistol ammo is finite");
        eq(0.0, WeaponType.PISTOL.getSpreadDegrees(), "pistol has exact crosshair aim");

        eq("rifle", WeaponType.RIFLE.getId(), "rifle id");
        eq("Rifle", WeaponType.RIFLE.getDisplayName(), "rifle display name");
        eq(6.0, WeaponType.RIFLE.getDamage(), "rifle damage 6.0");
        eq(1L, WeaponType.RIFLE.getPellets(), "rifle fires one projectile");
        eq(7L, WeaponType.RIFLE.getHitGold(), "rifle hit gold 7");
        eq(32L, WeaponType.RIFLE.getMagazineSize(), "rifle magazine 32");
        eq(288L, WeaponType.RIFLE.getReserveAmmo(), "rifle reserve 288");
        eq(200L, WeaponType.RIFLE.getFireIntervalMillis(), "rifle fire interval 200 ms");
        eq(1500L, WeaponType.RIFLE.getReloadMillis(), "rifle reload 1500 ms");
        check(!WeaponType.RIFLE.isMelee(), "rifle is not melee");
        check(WeaponType.RIFLE.isFirearm(), "rifle is a firearm");
        check(!WeaponType.RIFLE.isInfiniteAmmo(), "rifle ammo is finite");
        eq(0.0, WeaponType.RIFLE.getSpreadDegrees(), "rifle has exact crosshair aim");

        eq("shotgun", WeaponType.SHOTGUN.getId(), "shotgun id");
        eq("Shotgun", WeaponType.SHOTGUN.getDisplayName(), "shotgun display name");
        eq(4.5, WeaponType.SHOTGUN.getDamage(), "shotgun damage 4.5 per pellet");
        eq(10L, WeaponType.SHOTGUN.getPellets(), "shotgun fires ten pellets");
        eq(8L, WeaponType.SHOTGUN.getHitGold(), "shotgun hit gold 8 per pellet");
        eq(5L, WeaponType.SHOTGUN.getMagazineSize(), "shotgun magazine 5 shells");
        eq(65L, WeaponType.SHOTGUN.getReserveAmmo(), "shotgun reserve 65 shells");
        eq(1400L, WeaponType.SHOTGUN.getFireIntervalMillis(), "shotgun fire interval 1400 ms");
        eq(1500L, WeaponType.SHOTGUN.getReloadMillis(), "shotgun reload 1500 ms");
        check(!WeaponType.SHOTGUN.isMelee(), "shotgun is not melee");
        check(WeaponType.SHOTGUN.isFirearm(), "shotgun is a firearm");
        check(!WeaponType.SHOTGUN.isInfiniteAmmo(), "shotgun ammo is finite");
        check(WeaponType.SHOTGUN.getSpreadDegrees() > 0.0, "shotgun pellets have spread");

        check(WeaponType.byId("knife") == WeaponType.KNIFE, "byId(knife)");
        check(WeaponType.byId("pistol") == WeaponType.PISTOL, "byId(pistol)");
        check(WeaponType.byId("rifle") == WeaponType.RIFLE, "byId(rifle)");
        check(WeaponType.byId("shotgun") == WeaponType.SHOTGUN, "byId(shotgun)");
        check(WeaponType.byId("Pistol") == null, "byId is case-sensitive");
        check(WeaponType.byId("KNIFE") == null, "byId does not accept enum names");
        check(WeaponType.byId("") == null, "byId(empty) is null");
        check(WeaponType.byId("sniper") == WeaponType.SNIPER,
                "byId(sniper) resolves the map-only Standard30 weapon");
        check(WeaponType.byId("rocket_launcher") == WeaponType.ROCKET_LAUNCHER,
                "byId(rocket_launcher) resolves the map-only Standard30 weapon");
        check(WeaponType.byId("elder_gun") == WeaponType.ELDER_GUN,
                "byId(elder_gun) resolves the map-only Standard30 weapon");
        check(WeaponType.byId("zombie_soaker") == WeaponType.ZOMBIE_SOAKER,
                "byId(zombie_soaker) resolves the map-only Standard30 weapon");
        check(WeaponType.byId("blow_dart") == WeaponType.BLOW_DART,
                "byId(blow_dart) resolves the map-only Standard30 weapon");
        check(WeaponType.byId(null) == null, "byId(null) is null");
    }

    // ------------------------------------------------------------------
    // WeaponState
    // ------------------------------------------------------------------

    private static void testWeaponState() {
        testPistolInitialAndCooldown();
        testPistolReloadFlow();
        testReloadAutoSettleAndDueQuery();
        testPistolEmptyAndReloadFromEmpty();
        testPartialReloadAndReserveShortage();
        testKnife();
        testRifleAndShotgun();
        testRefill();
        testNegativeInjectedClock();
    }

    private static void testPistolInitialAndCooldown() {
        final WeaponState p = new WeaponState(WeaponType.PISTOL);
        eq(WeaponType.PISTOL, p.getType(), "pistol state type");
        check(!p.isInfiniteAmmo(), "pistol state not infinite");
        eq(10L, p.getAmmoInMagazine(), "pistol starts with 10 in magazine");
        eq(300L, p.getReserveAmmo(), "pistol starts with 300 reserve");
        eq(Long.MIN_VALUE, p.getNextFireAtMillis(), "fresh pistol has not fired yet");
        check(!p.isReloading(0L), "fresh pistol is not reloading");
        eq(0L, p.getReloadRemainingMillis(0L), "fresh pistol reload remaining is 0");
        check(!p.canReload(0L), "full pistol cannot reload");
        check(!p.beginReload(0L), "beginReload on full magazine is refused");
        eq(10L, p.getAmmoInMagazine(), "refused reload leaves magazine");
        eq(300L, p.getReserveAmmo(), "refused reload leaves reserve");
        check(!p.tick(0L), "tick with nothing reloading is false");
        eq(10L, p.getAmmoInMagazine(), "tick without reload leaves magazine");

        eq(FireResult.FIRED, p.tryFire(1000L), "pistol fires at t=1000");
        eq(9L, p.getAmmoInMagazine(), "shot consumes one round");
        eq(300L, p.getReserveAmmo(), "shot does not touch reserve");
        eq(1500L, p.getNextFireAtMillis(), "next fire is now + 500 ms");
        eq(FireResult.COOLDOWN, p.tryFire(1499L), "1 ms before cooldown ends is COOLDOWN");
        eq(9L, p.getAmmoInMagazine(), "COOLDOWN consumes no ammo");
        eq(1500L, p.getNextFireAtMillis(), "COOLDOWN leaves next fire time untouched");
        eq(FireResult.FIRED, p.tryFire(1500L), "shot fires exactly at next fire time");
        eq(8L, p.getAmmoInMagazine(), "second shot consumes one round");
        eq(2000L, p.getNextFireAtMillis(), "cooldown restarts from the second shot's now");
        eq(FireResult.COOLDOWN, p.tryFire(1999L), "cooldown after second shot");
        eq(FireResult.FIRED, p.tryFire(5000L), "late shot fires at its own now");
        eq(7L, p.getAmmoInMagazine(), "third shot consumes one round");
        eq(5500L, p.getNextFireAtMillis(), "late shot sets now + 500, not old schedule + 500");
    }

    private static void testPistolReloadFlow() {
        final WeaponState p = new WeaponState(WeaponType.PISTOL);
        eq(FireResult.FIRED, p.tryFire(0L), "reload-flow setup shot 1");
        eq(FireResult.FIRED, p.tryFire(500L), "reload-flow setup shot 2");
        eq(FireResult.FIRED, p.tryFire(1000L), "reload-flow setup shot 3");
        eq(7L, p.getAmmoInMagazine(), "reload-flow setup leaves 7 rounds");
        eq(300L, p.getReserveAmmo(), "reload-flow setup keeps reserve");
        eq(1500L, p.getNextFireAtMillis(), "reload-flow setup cooldown");

        check(p.canReload(1200L), "damaged pistol can reload");
        check(p.beginReload(1200L), "beginReload succeeds");
        check(p.isReloading(1200L), "reloading right after beginReload");
        check(p.isReloading(2699L), "still reloading 1 ms before completion");
        check(!p.isReloading(2700L), "not reloading at completion time");
        eq(1500L, p.getReloadRemainingMillis(1200L), "full reload remaining at start");
        eq(900L, p.getReloadRemainingMillis(1800L), "reload remaining mid-way");
        eq(0L, p.getReloadRemainingMillis(2700L), "reload remaining is 0 at completion");
        eq(0L, p.getReloadRemainingMillis(9999L), "reload remaining is 0 after completion");

        eq(FireResult.RELOADING, p.tryFire(1800L), "cannot fire while reloading");
        eq(FireResult.RELOADING, p.tryFire(2699L), "cannot fire 1 ms before reload ends");
        check(p.isReloading(2699L), "refused fire does not cancel reload");
        eq(7L, p.getAmmoInMagazine(), "refused fire during reload consumes no ammo");
        eq(1500L, p.getNextFireAtMillis(), "reload firing checks leave cooldown time untouched");

        check(!p.canReload(1800L), "cannot reload while already reloading");
        check(!p.beginReload(1800L), "repeat beginReload is refused");
        eq(900L, p.getReloadRemainingMillis(1800L), "repeat beginReload does not reset completion");
        eq(7L, p.getAmmoInMagazine(), "repeat beginReload leaves magazine");
        eq(300L, p.getReserveAmmo(), "repeat beginReload leaves reserve");
        eq(1500L, p.getNextFireAtMillis(), "repeat beginReload leaves shot cooldown time untouched");

        check(!p.tick(2699L), "tick 1 ms before completion does not settle");
        check(p.isReloading(2699L), "still reloading after early tick");
        eq(7L, p.getAmmoInMagazine(), "early tick leaves magazine");
        eq(300L, p.getReserveAmmo(), "early tick leaves reserve");
        check(p.tick(2700L), "tick at completion settles");
        eq(10L, p.getAmmoInMagazine(), "reload fills magazine to capacity");
        eq(297L, p.getReserveAmmo(), "reload moves exactly the missing 3 rounds from reserve");
        eq(307L, p.getAmmoInMagazine() + p.getReserveAmmo(), "ammo is conserved across the reload");
        check(!p.tick(2700L), "second tick at completion is false");
        check(!p.tick(9999L), "later tick after settlement is false");
        check(!p.isReloading(2700L), "not reloading after settlement");
        eq(1500L, p.getNextFireAtMillis(), "reload completion does not change cooldown timestamp");
        eq(FireResult.FIRED, p.tryFire(2700L), "fires immediately at reload completion");
        eq(9L, p.getAmmoInMagazine(), "first shot after reload consumes one round");
        eq(297L, p.getReserveAmmo(), "post-reload shot keeps reserve");
        eq(3200L, p.getNextFireAtMillis(), "post-reload shot sets cooldown from its now");
    }

    private static void testReloadAutoSettleAndDueQuery() {
        final WeaponState q = new WeaponState(WeaponType.PISTOL);
        eq(FireResult.FIRED, q.tryFire(0L), "auto-settle setup shot");
        check(q.beginReload(0L), "auto-settle reload starts at t=0");
        eq(FireResult.RELOADING, q.tryFire(500L), "reload still blocks a shot at the old cooldown boundary");
        eq(FireResult.RELOADING, q.tryFire(1499L), "reload blocks a shot 1 ms before completion");
        eq(FireResult.FIRED, q.tryFire(1500L), "due reload settles inside tryFire and fires at the completion time");
        eq(9L, q.getAmmoInMagazine(), "auto-settled then fired: 10 - 1");
        eq(299L, q.getReserveAmmo(), "auto-settled reserve lost exactly one round");
        check(!q.tick(1500L), "tick after tryFire already settled returns false");
        check(!q.isReloading(1500L), "not reloading after the auto-settled shot");
        eq(2000L, q.getNextFireAtMillis(), "auto-settled shot sets its own cooldown");

        // canReload(now) is pure: a due-but-not-ticked reload is evaluated logically.
        final WeaponState c = new WeaponState(WeaponType.PISTOL);
        eq(FireResult.FIRED, c.tryFire(0L), "due-query setup shot");
        check(c.beginReload(0L), "due-query reload starts");
        check(!c.canReload(1500L), "canReload at completion sees the logically full magazine");
        check(c.isReloading(1499L), "canReload query did not settle the reload early");
        eq(9L, c.getAmmoInMagazine(), "canReload query did not change ammo");
        check(c.tick(1500L), "canReload is pure: due reload still settles on tick");
        eq(10L, c.getAmmoInMagazine(), "logical due state matched the actual settlement");
        eq(299L, c.getReserveAmmo(), "logical due reserve matched the actual settlement");
    }

    private static void testPistolEmptyAndReloadFromEmpty() {
        final WeaponState e = new WeaponState(WeaponType.PISTOL);
        long t = 0L;
        for (int i = 0; i < 10; i++) {
            eq(FireResult.FIRED, e.tryFire(t), "empty-test shot " + i);
            t += 500L;
        }
        eq(0L, e.getAmmoInMagazine(), "magazine is empty after 10 shots");
        eq(300L, e.getReserveAmmo(), "empty magazine leaves reserve untouched");
        eq(5000L, e.getNextFireAtMillis(), "next fire time after the last round");
        eq(FireResult.COOLDOWN, e.tryFire(4750L), "cooldown is still reported right after the last round");
        eq(FireResult.EMPTY, e.tryFire(5000L), "empty magazine at the cooldown boundary is EMPTY");
        eq(FireResult.EMPTY, e.tryFire(9000L), "empty magazine stays EMPTY");
        eq(5000L, e.getNextFireAtMillis(), "EMPTY does not restart the cooldown");
        eq(0L, e.getAmmoInMagazine(), "EMPTY never makes ammo negative");
        eq(300L, e.getReserveAmmo(), "EMPTY leaves reserve alone");

        check(e.canReload(9000L), "empty magazine with reserve can reload");
        check(e.beginReload(9000L), "reload from empty starts");
        check(e.isReloading(9000L), "reloading from empty is active");
        eq(FireResult.RELOADING, e.tryFire(9001L), "cannot fire while reloading from empty");
        check(!e.tick(10499L), "reload from empty does not settle early");
        check(e.tick(10500L), "reload from empty settles at 9000 + 1500");
        eq(10L, e.getAmmoInMagazine(), "empty reload refills the magazine");
        eq(290L, e.getReserveAmmo(), "empty reload takes 10 from reserve");
        eq(FireResult.FIRED, e.tryFire(10500L), "can fire at the exact reload completion time");
        eq(9L, e.getAmmoInMagazine(), "shot at completion consumes one round");
        eq(290L, e.getReserveAmmo(), "shot at completion keeps the refilled reserve");
    }

    private static void testPartialReloadAndReserveShortage() {
        final WeaponState s = new WeaponState(WeaponType.PISTOL);
        long t = 0L;
        boolean cyclesOk = true;
        // Each cycle fires 5 rounds and reloads to full, draining 5 reserve.
        // After 59 cycles: magazine 10, reserve 300 - 59*5 = 5.
        for (int cycle = 0; cycle < 59; cycle++) {
            for (int i = 0; i < 5; i++) {
                if (s.tryFire(t) != FireResult.FIRED) {
                    cyclesOk = false;
                }
                t += 500L;
            }
            if (!s.beginReload(t)) {
                cyclesOk = false;
            }
            t += 1500L;
            if (!s.tick(t)) {
                cyclesOk = false;
            }
        }
        check(cyclesOk, "59 x (5 shots + reload) cycles all succeed");
        eq(10L, s.getAmmoInMagazine(), "after 59 cycles the magazine is full");
        eq(5L, s.getReserveAmmo(), "after 59 cycles reserve is 300 - 59*5 = 5");

        for (int i = 0; i < 7; i++) {
            eq(FireResult.FIRED, s.tryFire(t), "late-cycle shot " + i);
            t += 500L;
        }
        eq(3L, s.getAmmoInMagazine(), "7 shots leave 3 rounds");
        eq(5L, s.getReserveAmmo(), "7 shots do not change reserve");
        check(s.canReload(t), "partially empty magazine with a small reserve can reload");
        check(s.beginReload(t), "partial reload starts");
        eq(1500L, s.getReloadRemainingMillis(t), "partial reload takes the full 1500 ms");
        t += 1500L;
        check(s.tick(t), "partial reload settles at completion");
        eq(8L, s.getAmmoInMagazine(), "partial reload fills only min(missing 7, reserve 5): 3 + 5 = 8");
        eq(0L, s.getReserveAmmo(), "partial reload drains reserve to zero, never negative");
        eq(8L, s.getAmmoInMagazine() + s.getReserveAmmo(), "ammo is conserved across the partial reload");
        check(!s.canReload(t), "empty reserve: cannot reload with 8/10 magazine");
        check(!s.beginReload(t), "beginReload is refused when reserve is empty");
        eq(8L, s.getAmmoInMagazine(), "refused reload keeps the partial magazine");
        eq(0L, s.getReserveAmmo(), "refused reload keeps reserve at zero");
        check(!s.tick(t + 2000L), "tick without an active reload is false");

        for (int i = 0; i < 8; i++) {
            eq(FireResult.FIRED, s.tryFire(t), "partial-end shot " + i);
            t += 500L;
        }
        eq(0L, s.getAmmoInMagazine(), "ammo is exhausted after 8 more shots");
        eq(0L, s.getReserveAmmo(), "reserve is still zero");
        eq(FireResult.EMPTY, s.tryFire(t), "totally dry pistol reports EMPTY");
        check(!s.canReload(t), "totally dry pistol cannot reload");
        check(!s.beginReload(t), "beginReload fails with no reserve");
        check(!s.tick(t + 5000L), "no reload is pending on the dry pistol");
        eq(0L, s.getAmmoInMagazine(), "ammo never goes negative");
        eq(0L, s.getReserveAmmo(), "reserve never goes negative");
    }

    private static void testKnife() {
        final WeaponState k = new WeaponState(WeaponType.KNIFE);
        check(k.isInfiniteAmmo(), "knife state reports infinite ammo");
        eq(WeaponType.KNIFE, k.getType(), "knife state type");
        eq(0L, k.getAmmoInMagazine(), "knife tracks no magazine ammo");
        eq(0L, k.getReserveAmmo(), "knife tracks no reserve ammo");
        check(!k.isReloading(0L), "knife never reloads");
        check(!k.canReload(0L), "knife cannot reload");
        check(!k.beginReload(0L), "knife beginReload is refused");
        eq(0L, k.getReloadRemainingMillis(0L), "knife reload remaining is 0");
        check(!k.tick(0L), "knife tick is always false");

        eq(FireResult.FIRED, k.tryFire(1000L), "knife swing fires");
        eq(1500L, k.getNextFireAtMillis(), "knife swing sets a 500 ms cooldown");
        eq(FireResult.COOLDOWN, k.tryFire(1499L), "knife has a fire-rate cooldown");
        eq(FireResult.FIRED, k.tryFire(1500L), "knife swings again at the cooldown boundary");

        boolean unlimited = true;
        for (int i = 0; i < 60; i++) {
            if (k.tryFire(2000L + i * 500L) != FireResult.FIRED) {
                unlimited = false;
            }
            if (k.getAmmoInMagazine() != 0 || k.getReserveAmmo() != 0) {
                unlimited = false;
            }
        }
        check(unlimited, "60 knife swings never consume ammo or run out");
        // Last loop swing was at 2000 + 59*500 = 31500; next allowed at 32000.
        eq(FireResult.COOLDOWN, k.tryFire(31600L), "knife cooldown applies after many swings");
        eq(FireResult.FIRED, k.tryFire(32000L), "knife fires again after its cooldown");
        eq(32500L, k.getNextFireAtMillis(), "knife cooldown timestamp after the later swing");
        check(!k.beginReload(32000L), "reload is still refused for the knife after swinging");

        k.refill();
        eq(0L, k.getAmmoInMagazine(), "knife refill keeps 0 magazine");
        eq(0L, k.getReserveAmmo(), "knife refill keeps 0 reserve");
        eq(FireResult.COOLDOWN, k.tryFire(32100L), "knife refill does not reset its cooldown");
    }

    private static void testRifleAndShotgun() {
        final WeaponState r = new WeaponState(WeaponType.RIFLE);
        eq(WeaponType.RIFLE, r.getType(), "rifle state type");
        eq(32L, r.getAmmoInMagazine(), "rifle starts with 32 in magazine");
        eq(288L, r.getReserveAmmo(), "rifle starts with 288 reserve");
        eq(FireResult.FIRED, r.tryFire(1000L), "rifle fires at t=1000");
        eq(31L, r.getAmmoInMagazine(), "rifle shot consumes one round");
        eq(288L, r.getReserveAmmo(), "rifle shot leaves reserve untouched");
        eq(1200L, r.getNextFireAtMillis(), "rifle cooldown is 200 ms");
        eq(FireResult.COOLDOWN, r.tryFire(1199L), "rifle COOLDOWN 1 ms before boundary");
        eq(31L, r.getAmmoInMagazine(), "rifle COOLDOWN consumes no ammo");
        eq(FireResult.FIRED, r.tryFire(1200L), "rifle fires at the 200 ms boundary");
        eq(30L, r.getAmmoInMagazine(), "rifle second shot consumes one round");
        eq(1400L, r.getNextFireAtMillis(), "rifle second cooldown from its own now");
        check(r.beginReload(1500L), "rifle begins a reload");
        eq(1500L, r.getReloadRemainingMillis(1500L), "rifle reload takes 1500 ms");
        eq(FireResult.RELOADING, r.tryFire(2999L), "rifle cannot fire during reload");
        check(r.tick(3000L), "rifle reload settles at start + 1500");
        eq(32L, r.getAmmoInMagazine(), "rifle reload fills to 32");
        eq(286L, r.getReserveAmmo(), "rifle reload takes exactly 2 from reserve");
        eq(FireResult.FIRED, r.tryFire(3000L), "rifle fires at exact reload completion");
        eq(31L, r.getAmmoInMagazine(), "rifle post-reload shot consumes one round");

        final WeaponState s = new WeaponState(WeaponType.SHOTGUN);
        eq(WeaponType.SHOTGUN, s.getType(), "shotgun state type");
        eq(5L, s.getAmmoInMagazine(), "shotgun starts with 5 shells");
        eq(65L, s.getReserveAmmo(), "shotgun starts with 65 reserve shells");
        for (int i = 0; i < 5; i++) {
            eq(FireResult.FIRED, s.tryFire(i * 1400L), "shotgun shell " + i + " fires");
            eq(5L - i - 1L, s.getAmmoInMagazine(), "shotgun shell " + i + " consumes one shell");
        }
        eq(0L, s.getAmmoInMagazine(), "shotgun magazine is empty after 5 shells");
        eq(65L, s.getReserveAmmo(), "shotgun firing leaves reserve untouched");
        eq(7000L, s.getNextFireAtMillis(), "shotgun fire interval is 1400 ms");
        eq(FireResult.COOLDOWN, s.tryFire(6999L), "shotgun COOLDOWN 1 ms before boundary");
        eq(FireResult.EMPTY, s.tryFire(7000L), "empty shotgun is EMPTY at cooldown boundary");
        eq(0L, s.getAmmoInMagazine(), "EMPTY leaves shotgun magazine at zero");
        check(s.beginReload(6000L), "shotgun begins reload from empty");
        eq(1500L, s.getReloadRemainingMillis(6000L), "shotgun reload takes 1500 ms");
        eq(FireResult.RELOADING, s.tryFire(7000L), "shotgun cannot fire while reloading");
        check(!s.tick(7499L), "shotgun reload does not settle early");
        check(s.tick(7500L), "shotgun reload settles at start + 1500");
        eq(5L, s.getAmmoInMagazine(), "shotgun reload fills all 5 shells");
        eq(60L, s.getReserveAmmo(), "shotgun reload takes 5 from reserve");
        eq(FireResult.FIRED, s.tryFire(7500L), "shotgun fires at exact reload completion");
        eq(4L, s.getAmmoInMagazine(), "shotgun post-reload shot consumes one shell");
        eq(60L, s.getReserveAmmo(), "shotgun post-reload shot keeps reserve");
    }

    private static void testRefill() {
        final WeaponState r = new WeaponState(WeaponType.PISTOL);
        eq(FireResult.FIRED, r.tryFire(0L), "refill setup shot");
        check(r.beginReload(0L), "refill setup reload starts");
        r.refill();
        eq(10L, r.getAmmoInMagazine(), "refill fills the magazine");
        eq(300L, r.getReserveAmmo(), "refill fills the reserve");
        check(!r.isReloading(100L), "refill cancels an active reload");
        eq(0L, r.getReloadRemainingMillis(100L), "refill leaves no reload remaining");
        check(!r.tick(2000L), "no reload settles after refill");
        eq(10L, r.getAmmoInMagazine(), "magazine stays full after a later tick");
        eq(500L, r.getNextFireAtMillis(), "refill does not reset the shot cooldown");
        eq(FireResult.COOLDOWN, r.tryFire(400L), "shot is still on cooldown right after refill");
        eq(FireResult.FIRED, r.tryFire(500L), "shot is allowed when the original cooldown ends");
        eq(9L, r.getAmmoInMagazine(), "post-refill shot consumes one round");
        r.refill();
        eq(10L, r.getAmmoInMagazine(), "second refill refills the magazine");
        eq(300L, r.getReserveAmmo(), "second refill refills the reserve");
    }

    private static void testNegativeInjectedClock() {
        final WeaponState n = new WeaponState(WeaponType.PISTOL);
        eq(FireResult.FIRED, n.tryFire(-1000L), "pistol can fire at a negative injected time");
        eq(9L, n.getAmmoInMagazine(), "negative-time shot consumes one round");
        eq(-500L, n.getNextFireAtMillis(), "negative-time cooldown is now + 500");
        eq(FireResult.COOLDOWN, n.tryFire(-501L), "negative-time cooldown boundary - 1");
        eq(FireResult.FIRED, n.tryFire(-500L), "negative-time cooldown boundary");
    }

    // ------------------------------------------------------------------
    // GamePlayer
    // ------------------------------------------------------------------

    private static void testGamePlayer() {
        final UUID aId = id(1);
        final GamePlayer a = new GamePlayer(aId, "Alice");
        eq(aId, a.getUuid(), "player uuid");
        eq("Alice", a.getName(), "player name");
        eq(0L, a.getGold(), "player starts with 0 gold");
        eq(0L, a.getKills(), "player starts with 0 kills");
        check(!a.isDowned(), "player starts alive");
        eq(WeaponType.KNIFE, a.getKnife().getType(), "new player knife type");
        eq(WeaponType.PISTOL, a.getPistol().getType(), "new player pistol type");
        eq(WeaponType.RIFLE, a.getRifle().getType(), "new player rifle type");
        eq(WeaponType.SHOTGUN, a.getShotgun().getType(), "new player shotgun type");
        check(a.getWeapon(WeaponType.KNIFE) == a.getKnife(), "getWeapon(KNIFE) returns the same knife state");
        check(a.getWeapon(WeaponType.PISTOL) == a.getPistol(), "getWeapon(PISTOL) returns the same pistol state");
        check(a.getWeapon(WeaponType.RIFLE) == a.getRifle(), "getWeapon(RIFLE) returns the same rifle state");
        check(a.getWeapon(WeaponType.SHOTGUN) == a.getShotgun(), "getWeapon(SHOTGUN) returns the same shotgun state");
        check(a.getWeapon(null) == null, "getWeapon(null) is null");
        eq(10L, a.getPistol().getAmmoInMagazine(), "starting pistol magazine is 10");
        eq(300L, a.getPistol().getReserveAmmo(), "starting pistol reserve is 300");
        eq(32L, a.getRifle().getAmmoInMagazine(), "starting rifle magazine is 32");
        eq(288L, a.getRifle().getReserveAmmo(), "starting rifle reserve is 288");
        eq(5L, a.getShotgun().getAmmoInMagazine(), "starting shotgun magazine is 5");
        eq(65L, a.getShotgun().getReserveAmmo(), "starting shotgun reserve is 65");
        check(a.getKnife().isInfiniteAmmo(), "starting knife has infinite ammo");

        a.addGold(10L);
        eq(10L, a.getGold(), "addGold(10)");
        a.addGold(0L);
        eq(10L, a.getGold(), "addGold(0) is a no-op");
        a.addGold(90L);
        eq(100L, a.getGold(), "addGold accumulates");
        check(a.spendGold(40L), "spendGold succeeds when affordable");
        eq(60L, a.getGold(), "spendGold deducts");
        check(!a.spendGold(61L), "spendGold fails when 1 short");
        eq(60L, a.getGold(), "failed spendGold leaves balance untouched");
        check(a.spendGold(60L), "spendGold of the exact remaining balance succeeds");
        eq(0L, a.getGold(), "balance is zero after spending everything");
        check(a.spendGold(0L), "spendGold(0) succeeds");
        eq(0L, a.getGold(), "spendGold(0) leaves zero balance");
        check(!a.spendGold(1L), "spendGold fails at zero balance");
        eq(0L, a.getGold(), "gold never goes negative");
        expectThrows(IllegalArgumentException.class, () -> a.addGold(-1L), "addGold rejects negative amounts");
        eq(0L, a.getGold(), "rejected addGold leaves gold unchanged");
        expectThrows(IllegalArgumentException.class, () -> a.spendGold(-5L),
                "spendGold rejects negative amounts (cannot mint gold)");
        eq(0L, a.getGold(), "rejected spendGold leaves gold unchanged");

        a.addGold(Long.MAX_VALUE - 5L);
        eq(Long.MAX_VALUE - 5L, a.getGold(), "large addGold works");
        a.addGold(10L);
        eq(Long.MAX_VALUE, a.getGold(), "addGold saturates at Long.MAX_VALUE without overflow");
        a.addGold(1L);
        eq(Long.MAX_VALUE, a.getGold(), "addGold stays saturated");
        check(a.spendGold(Long.MAX_VALUE), "a Long.MAX_VALUE balance can be spent");
        eq(0L, a.getGold(), "balance returns to zero after spending Long.MAX_VALUE");

        eq(1L, a.recordKill(), "recordKill returns 1");
        eq(2L, a.recordKill(), "recordKill returns 2");
        eq(2L, a.getKills(), "kills accumulate");

        check(a.markDowned(), "first markDowned is true");
        check(a.isDowned(), "player is downed");
        check(!a.markDowned(), "second markDowned is false");
        check(a.isDowned(), "player remains downed");

        final GamePlayer b = new GamePlayer(id(2), "Bob");
        check(b.getKnife() != a.getKnife() && b.getPistol() != a.getPistol(), "weapon states are per player");
        check(b.getRifle() != a.getRifle() && b.getShotgun() != a.getShotgun(),
                "rifle and shotgun states are per player");
        b.getPistol().tryFire(0L);
        eq(9L, b.getPistol().getAmmoInMagazine(), "Bob's pistol consumed a round");
        eq(10L, new GamePlayer(id(3), "Cara").getPistol().getAmmoInMagazine(), "a new player's pistol is full");
        b.getRifle().tryFire(0L);
        b.getShotgun().tryFire(0L);
        eq(31L, b.getRifle().getAmmoInMagazine(), "Bob's rifle consumed a round");
        eq(4L, b.getShotgun().getAmmoInMagazine(), "Bob's shotgun consumed a shell");
        final GamePlayer fresh = new GamePlayer(id(7), "Drew");
        eq(32L, fresh.getRifle().getAmmoInMagazine(), "a new player's rifle is full");
        eq(5L, fresh.getShotgun().getAmmoInMagazine(), "a new player's shotgun is full");

        expectThrows(NullPointerException.class, () -> new GamePlayer(null, "X"), "null uuid is rejected");
        expectThrows(IllegalArgumentException.class, () -> new GamePlayer(id(4), null), "null name is rejected");
        expectThrows(IllegalArgumentException.class, () -> new GamePlayer(id(5), ""), "empty name is rejected");
        expectThrows(IllegalArgumentException.class, () -> new GamePlayer(id(6), "   "), "blank name is rejected");
    }

    // ------------------------------------------------------------------
    // GameSession construction / getters
    // ------------------------------------------------------------------

    private static void testSessionConstruction() {
        final GamePlayer a = new GamePlayer(id(11), "Ann");
        final GamePlayer b = new GamePlayer(id(12), "Ben");
        final GamePlayer c = new GamePlayer(id(13), "Cat");
        final List<GamePlayer> input = new ArrayList<>(List.of(a, b, c));
        final GameSession s = new GameSession("aa", input);

        check(s.getId() != null, "session id is generated");
        eq("aa", s.getMapId(), "session map id");
        eq(GamePhase.COUNTDOWN, s.getPhase(), "new session phase is COUNTDOWN");
        eq(1L, s.getRound(), "new session round is 1");
        eq(0L, s.getRemainingZombies(), "new session has 0 remaining zombies");
        eq(100L, s.getGoldMultiplierPercent(), "new session multiplier is 100");
        check(!s.isVictory(), "new session is not a victory");
        eq(List.of(a, b, c), s.getPlayers(), "players keep insertion order");
        check(s.getPlayer(a.getUuid()) == a, "getPlayer finds the first player by uuid");
        check(s.getPlayer(b.getUuid()) == b, "getPlayer finds the second player by uuid");
        check(s.getPlayer(c.getUuid()) == c, "getPlayer finds the third player by uuid");
        check(s.getPlayer(id(999)) == null, "getPlayer returns null for an unknown uuid");
        check(s.getPlayer(null) == null, "getPlayer returns null for a null uuid");
        eq(3L, s.aliveCount(), "all players start alive");
        check(!s.isAllDown(), "fresh session is not all down");
        check(!s.isRoundClear(), "COUNTDOWN session is not round clear");
        check(!s.isDoorOpen("park"), "no door is open initially");
        check(s.getOpenedDoors().isEmpty(), "opened doors are initially empty");
        eq(0L, s.getBrokenBoards("win-1"), "initial broken boards are 0");
        check(s.getAllWindowDamage().isEmpty(), "initial window damage is empty");

        input.add(new GamePlayer(id(14), "Dan"));
        eq(3L, s.getPlayers().size(), "constructor copies the input list");
        check(s.getPlayer(id(14)) == null, "a player added to the caller list afterwards is not in the session");

        a.addGold(7L);
        eq(7L, s.getPlayer(a.getUuid()).getGold(), "session shares the player instances");

        final GameSession s2 = new GameSession("aa", a, b);
        eq(2L, s2.getPlayers().size(), "varargs constructor works");
        eq(List.of(a, b), s2.getPlayers(), "varargs constructor keeps order");
        check(!s.getId().equals(s2.getId()), "each session gets a distinct id");
        eq(s.getId(), s.getId(), "session id is stable");

        expectThrows(UnsupportedOperationException.class, () -> s.getPlayers().add(c),
                "getPlayers view is read-only (add)");
        expectThrows(UnsupportedOperationException.class, () -> s.getPlayers().remove(0),
                "getPlayers view is read-only (remove)");
        expectThrows(UnsupportedOperationException.class, () -> s.getPlayers().set(0, c),
                "getPlayers view is read-only (set)");
        expectThrows(UnsupportedOperationException.class, () -> s.getOpenedDoors().add("x"),
                "getOpenedDoors is read-only");
        expectThrows(UnsupportedOperationException.class, () -> s.getAllWindowDamage().put("x", 1),
                "getAllWindowDamage is read-only");

        expectThrows(IllegalArgumentException.class, () -> new GameSession("aa", List.of()),
                "empty player list is rejected");
        expectThrows(IllegalArgumentException.class, () -> new GameSession("aa"),
                "zero-player varargs is rejected");
        expectThrows(IllegalArgumentException.class, () -> new GameSession("aa", (List<GamePlayer>) null),
                "null player list is rejected");
        expectThrows(IllegalArgumentException.class, () -> new GameSession("aa", Arrays.asList(a, null)),
                "null player element is rejected");
        expectThrows(IllegalArgumentException.class,
                () -> new GameSession("aa", List.of(a, new GamePlayer(a.getUuid(), "Twin"))),
                "duplicate player uuid is rejected");
        expectThrows(IllegalArgumentException.class, () -> new GameSession("aa", a, a),
                "the same player twice is rejected");
        expectThrows(IllegalArgumentException.class, () -> new GameSession(null, List.of(a)),
                "null map id is rejected");
        expectThrows(IllegalArgumentException.class, () -> new GameSession("", List.of(a)),
                "empty map id is rejected");
        expectThrows(IllegalArgumentException.class, () -> new GameSession("   ", List.of(a)),
                "blank map id is rejected");
    }

    // ------------------------------------------------------------------
    // GameSession lifecycle, kills, rounds, game over
    // ------------------------------------------------------------------

    private static void testLifecycleAndKills() {
        final GamePlayer a = new GamePlayer(id(21), "Ann");
        final GamePlayer b = new GamePlayer(id(22), "Ben");
        final GamePlayer c = new GamePlayer(id(23), "Cat");
        final GameSession s = new GameSession("aa", List.of(a, b, c));

        eq(0L, s.recordZombieKill(a.getUuid()), "COUNTDOWN kill returns 0");
        eq(0L, a.getGold(), "COUNTDOWN kill pays no gold");
        eq(0L, a.getKills(), "COUNTDOWN kill records no kill");
        eq(0L, s.getRemainingZombies(), "COUNTDOWN kill leaves remaining at 0");
        check(!s.beginRound(1, 3), "beginRound is refused in COUNTDOWN");
        eq(1L, s.getRound(), "refused beginRound leaves round at 1");
        eq(0L, s.getRemainingZombies(), "refused beginRound leaves remaining at 0");
        check(!s.discardRemainingZombie(), "discardRemainingZombie is refused in COUNTDOWN");
        check(!s.markGameOver(true), "markGameOver is refused in COUNTDOWN");
        eq(GamePhase.COUNTDOWN, s.getPhase(), "refused markGameOver leaves COUNTDOWN");
        check(!s.isVictory(), "refused markGameOver leaves victory false");
        final GameSession.DownResult earlyDown = s.markPlayerDowned(a.getUuid());
        check(!earlyDown.justDowned() && !earlyDown.allDown(), "down is refused in COUNTDOWN");
        check(!a.isDowned(), "refused down leaves the player alive");
        eq(3L, s.aliveCount(), "alive count unchanged in COUNTDOWN");

        check(s.markRunning(), "COUNTDOWN -> RUNNING");
        eq(GamePhase.RUNNING, s.getPhase(), "phase is RUNNING");
        check(!s.markRunning(), "markRunning twice is refused");
        eq(GamePhase.RUNNING, s.getPhase(), "phase stays RUNNING after the repeat");
        check(s.isRoundClear(), "RUNNING with remaining 0 is round clear (before the first beginRound)");

        check(!s.beginRound(0, 5), "round 0 is rejected");
        check(!s.beginRound(-2, 5), "negative round is rejected");
        check(!s.beginRound(1, -1), "negative zombie count is rejected");
        eq(1L, s.getRound(), "rejected beginRound keeps round 1");
        eq(0L, s.getRemainingZombies(), "rejected beginRound keeps remaining 0");
        check(s.beginRound(1, 3), "beginRound(1, 3) succeeds in RUNNING");
        eq(1L, s.getRound(), "round is 1");
        eq(3L, s.getRemainingZombies(), "remaining zombies is 3");
        check(!s.isRoundClear(), "round is not clear with 3 zombies left");

        eq(0L, s.recordZombieKill(id(999), 10L), "unknown killer gets no reward");
        eq(3L, s.getRemainingZombies(), "unknown killer does not remove a zombie");
        eq(0L, s.recordZombieKill(null, 10L), "null killer gets no reward");
        eq(3L, s.getRemainingZombies(), "null killer does not remove a zombie");
        eq(0L, s.recordZombieKill(a.getUuid(), -5L), "negative base gold is refused");
        eq(3L, s.getRemainingZombies(), "negative base gold does not remove a zombie");
        eq(0L, a.getKills(), "negative base gold records no kill");
        eq(0L, a.getGold(), "negative base gold pays nothing");

        eq(0L, s.recordZombieKill(a.getUuid(), 0L), "zero base gold kill is a successful kill with 0 reward");
        eq(2L, s.getRemainingZombies(), "zero base gold kill removes one zombie");
        eq(1L, a.getKills(), "zero base gold kill records one kill");
        eq(0L, a.getGold(), "zero base gold pays 0");

        eq(10L, s.recordZombieKill(b.getUuid()), "default kill pays 10 at the default multiplier");
        eq(1L, s.getRemainingZombies(), "default kill removes one zombie");
        eq(10L, b.getGold(), "killer b is paid");
        eq(1L, b.getKills(), "killer b gets one kill");
        eq(0L, a.getGold(), "non-killer a is not paid");

        eq(25L, s.recordZombieKill(c.getUuid(), 25L), "custom base gold is paid at 100%");
        eq(0L, s.getRemainingZombies(), "last zombie removed");
        eq(25L, c.getGold(), "killer c is paid the custom base");
        eq(1L, c.getKills(), "killer c gets one kill");
        check(s.isRoundClear(), "round is clear when the last zombie dies");

        eq(0L, s.recordZombieKill(a.getUuid()), "kill with no zombies left returns 0");
        eq(0L, s.getRemainingZombies(), "remaining stays 0, never negative");
        eq(1L, a.getKills(), "no kill recorded with no zombies left");
        eq(0L, a.getGold(), "no gold paid with no zombies left");
        check(!s.discardRemainingZombie(), "discard with no zombies left is false");
        eq(0L, s.getRemainingZombies(), "discard does not push remaining negative");

        check(s.beginRound(2, 2), "beginRound(2, 2) after a clear");
        eq(2L, s.getRound(), "round advances to 2");
        eq(2L, s.getRemainingZombies(), "remaining resets to 2");
        check(!s.isRoundClear(), "round 2 is not clear yet");
        check(s.beginRound(3, 1), "beginRound may replace an in-progress round while RUNNING");
        eq(3L, s.getRound(), "round replaced to 3");
        eq(1L, s.getRemainingZombies(), "remaining replaced to 1");
        check(s.discardRemainingZombie(), "discardRemainingZombie removes one zombie");
        eq(0L, s.getRemainingZombies(), "remaining is 0 after discard");
        check(s.isRoundClear(), "round clears through discard");
        eq(1L, a.getKills(), "discard does not record a kill");
        eq(10L, b.getGold(), "discard does not pay gold");
        check(!s.discardRemainingZombie(), "discard with 0 remaining is false");

        check(s.beginRound(4, 1), "beginRound(4, 1)");
        eq(10L, s.recordZombieKill(a.getUuid()), "a gets a normal kill in round 4");
        eq(10L, a.getGold(), "a finally earns gold");
        eq(2L, a.getKills(), "a kill count increments");
        check(s.isRoundClear(), "round 4 is clear");
        eq(GamePhase.RUNNING, s.getPhase(), "clearing a round does not change the phase");

        check(s.markGameOver(false), "markGameOver(false) from RUNNING");
        eq(GamePhase.GAME_OVER, s.getPhase(), "phase GAME_OVER");
        check(!s.isVictory(), "abort is not a victory");
        check(!s.isRoundClear(), "GAME_OVER is never round clear");
        check(!s.markGameOver(true), "second markGameOver is refused");
        eq(GamePhase.GAME_OVER, s.getPhase(), "phase stays GAME_OVER");
        check(!s.isVictory(), "refused markGameOver does not overwrite the victory flag");
        check(!s.markRunning(), "GAME_OVER cannot go back to RUNNING");
        eq(GamePhase.GAME_OVER, s.getPhase(), "phase stays GAME_OVER after markRunning");
        check(!s.beginRound(5, 3), "beginRound is refused in GAME_OVER");
        eq(4L, s.getRound(), "refused beginRound keeps round 4");
        eq(0L, s.getRemainingZombies(), "refused beginRound keeps remaining 0");
        eq(0L, s.recordZombieKill(a.getUuid()), "kill in GAME_OVER returns 0");
        eq(10L, a.getGold(), "kill in GAME_OVER pays nothing");
        eq(2L, a.getKills(), "kill in GAME_OVER records nothing");
        check(!s.discardRemainingZombie(), "discard in GAME_OVER is false");

        final GamePlayer v = new GamePlayer(id(24), "Vic");
        final GameSession win = new GameSession("aa", List.of(v));
        check(win.markRunning(), "victory session is RUNNING");
        check(win.beginRound(1, 0), "beginRound allows zombieCount 0");
        check(win.isRoundClear(), "a zero-zombie round is clear immediately");
        eq(0L, win.recordZombieKill(v.getUuid()), "kill with 0 zombies is refused even when round clear");
        check(win.markGameOver(true), "markGameOver(true) from RUNNING");
        eq(GamePhase.GAME_OVER, win.getPhase(), "victory phase is GAME_OVER");
        check(win.isVictory(), "victory flag is true");
        check(!win.markGameOver(false), "cannot overwrite a victory after GAME_OVER");
        check(win.isVictory(), "victory stays true");
        eq(0L, win.recordZombieKill(v.getUuid(), 100L), "kill after victory returns 0");
        eq(0L, v.getGold(), "kill after victory pays nothing");
        eq(0L, v.getKills(), "kill after victory records nothing");
        check(!win.isRoundClear(), "a victory session is not round clear");
    }

    private static void testGoldMultiplier() {
        final GamePlayer a = new GamePlayer(id(31), "Ann");
        final GamePlayer b = new GamePlayer(id(32), "Ben");
        final GamePlayer c = new GamePlayer(id(33), "Cat");
        final GamePlayer d = new GamePlayer(id(34), "Dan");
        final GameSession s = new GameSession("aa", List.of(a, b, c, d));
        check(s.markRunning(), "multiplier session is RUNNING");
        check(s.beginRound(1, 20), "multiplier session starts with 20 zombies");
        check(s.setGoldMultiplierPercent(200L), "set multiplier to 200");
        eq(200L, s.getGoldMultiplierPercent(), "multiplier getter returns 200");
        eq(20L, s.recordZombieKill(a.getUuid(), 10L), "200%: base 10 -> 20");
        eq(20L, a.getGold(), "a gold is 20");
        eq(30L, s.recordZombieKill(b.getUuid(), 15L), "200%: base 15 -> 30");
        eq(14L, s.recordZombieKill(c.getUuid(), 7L), "200%: base 7 -> 14");
        eq(20L, s.recordZombieKill(a.getUuid()), "200%: default kill base 10 -> 20");
        eq(40L, a.getGold(), "a gold accumulates 20 + 20");
        eq(2L, a.getKills(), "a kill count is 2");
        eq(30L, b.getGold(), "b gold is 30");
        eq(14L, c.getGold(), "c gold is 14");

        check(s.setGoldMultiplierPercent(150L), "set multiplier to 150");
        eq(22L, s.recordZombieKill(b.getUuid(), 15L), "150%: base 15 floors to 22");
        eq(52L, b.getGold(), "b gold accumulates 30 + 22");
        eq(2L, b.getKills(), "b kill count is 2");

        check(s.setGoldMultiplierPercent(0L), "set multiplier to 0");
        eq(0L, s.getGoldMultiplierPercent(), "multiplier getter returns 0");
        eq(0L, s.recordZombieKill(c.getUuid(), 10L), "0%: kill reward is 0");
        eq(14L, c.getGold(), "0%: existing gold is unchanged");
        eq(2L, c.getKills(), "0%: the kill is still recorded");
        eq(14L, s.getRemainingZombies(), "0%: the zombie was still removed (20 - 6)");

        check(s.setGoldMultiplierPercent(250L), "set multiplier to 250");
        eq(17L, s.recordZombieKill(a.getUuid(), 7L), "250%: base 7 floors to 17");
        eq(57L, a.getGold(), "a gold accumulates 40 + 17");
        eq(3L, a.getKills(), "a kill count is 3");
        check(!s.setGoldMultiplierPercent(-1L), "negative multiplier is refused");
        eq(250L, s.getGoldMultiplierPercent(), "refused negative multiplier leaves 250");
        eq(25L, s.recordZombieKill(d.getUuid()), "250% still applies after the refused change");
        eq(25L, d.getGold(), "d gold is 25");
        eq(1L, d.getKills(), "d kill count is 1");

        check(s.setGoldMultiplierPercent(Long.MAX_VALUE), "huge multiplier is accepted");
        eq(Long.MAX_VALUE, s.recordZombieKill(d.getUuid(), Long.MAX_VALUE),
                "huge multiplier and base saturate the reward at Long.MAX_VALUE");
        eq(Long.MAX_VALUE, d.getGold(), "d gold saturates at Long.MAX_VALUE instead of overflowing");
        eq(2L, d.getKills(), "saturated kill still records the kill");
        eq(11L, s.getRemainingZombies(), "saturated kill still removes a zombie (20 - 9)");

        check(s.setGoldMultiplierPercent(100L), "reset multiplier to 100");
        eq(10L, s.recordZombieKill(b.getUuid(), 10L), "back at 100%: base 10 -> 10");
        eq(62L, b.getGold(), "b gold accumulates 52 + 10");
        eq(3L, b.getKills(), "b kill count is 3");
        eq(10L, s.getRemainingZombies(), "remaining is 10 after ten kills");
    }

    private static void testWeaponHitGold() {
        final GamePlayer a = new GamePlayer(id(35), "Ann");
        final GamePlayer b = new GamePlayer(id(36), "Ben");
        final GamePlayer c = new GamePlayer(id(37), "Cat");
        final GamePlayer d = new GamePlayer(id(38), "Dan");
        final GameSession s = new GameSession("aa", List.of(a, b, c, d));

        eq(0L, s.awardWeaponHitGold(a.getUuid(), 10L), "COUNTDOWN hit pays no gold");
        eq(0L, a.getGold(), "COUNTDOWN hit leaves balance at zero");
        check(s.markRunning(), "hit-gold session is RUNNING");
        check(s.beginRound(1, 3), "hit-gold session has 3 zombies");
        eq(0L, s.awardWeaponHitGold(id(999), 10L), "unknown player hit pays no gold");
        eq(0L, s.awardWeaponHitGold(null, 10L), "null player hit pays no gold");
        eq(0L, s.awardWeaponHitGold(a.getUuid(), -1L), "negative hit gold is refused");
        eq(0L, a.getGold(), "refused hit pays nothing");
        eq(3L, s.getRemainingZombies(), "hit gold never changes remaining zombies");

        eq(10L, s.awardWeaponHitGold(a.getUuid(), WeaponType.PISTOL.getHitGold()),
                "pistol hit pays 10 at 100%");
        eq(10L, a.getGold(), "pistol hit credits gold before any kill");
        eq(0L, a.getKills(), "hit gold is not a kill");
        eq(7L, s.awardWeaponHitGold(a.getUuid(), WeaponType.RIFLE.getHitGold()),
                "rifle hit pays 7 at 100%");
        eq(17L, a.getGold(), "pistol 10 + rifle 7 accumulate");
        eq(8L, s.awardWeaponHitGold(b.getUuid(), WeaponType.SHOTGUN.getHitGold()),
                "one shotgun pellet pays 8 at 100%");
        eq(8L, b.getGold(), "shotgun pellet credits the shooter");
        eq(0L, c.getGold(), "non-shooters are not paid");

        check(s.setGoldMultiplierPercent(200L), "hit-gold multiplier set to 200");
        eq(20L, s.awardWeaponHitGold(c.getUuid(), WeaponType.PISTOL.getHitGold()),
                "200%: pistol hit 10 -> 20");
        eq(16L, s.awardWeaponHitGold(c.getUuid(), WeaponType.SHOTGUN.getHitGold()),
                "200%: shotgun pellet 8 -> 16");
        eq(36L, c.getGold(), "200%: 20 + 16 = 36");
        eq(0L, s.awardWeaponHitGold(c.getUuid(), 0L), "zero base hit pays 0");
        eq(36L, c.getGold(), "zero base hit leaves balance untouched");

        // Runtime kill path: record the kill with zero base gold; the earlier
        // hit gold is the only payout. A kill does not mint a second bonus.
        eq(0L, s.recordZombieKill(a.getUuid(), 0L), "zero-base kill pays no separate bonus");
        eq(1L, a.getKills(), "zero-base kill still records the kill");
        eq(2L, s.getRemainingZombies(), "zero-base kill removes one zombie");
        eq(17L, a.getGold(), "zero-base kill does not add gold on top of hit gold");

        check(s.setGoldMultiplierPercent(0L), "hit-gold multiplier set to 0");
        eq(0L, s.awardWeaponHitGold(b.getUuid(), 10L), "0%: hit reward is 0");
        eq(8L, b.getGold(), "0%: existing gold is unchanged");
        eq(0L, b.getKills(), "0%: hit reward still records no kill");
        check(s.setGoldMultiplierPercent(Long.MAX_VALUE), "hit-gold multiplier accepts a huge value");
        eq(Long.MAX_VALUE, s.awardWeaponHitGold(d.getUuid(), Long.MAX_VALUE),
                "huge hit gold saturates at Long.MAX_VALUE");
        eq(Long.MAX_VALUE, d.getGold(), "saturated hit gold keeps the balance at Long.MAX_VALUE");
        eq(0L, d.getKills(), "saturated hit gold records no kill");

        check(s.markGameOver(false), "hit-gold session ends");
        eq(0L, s.awardWeaponHitGold(d.getUuid(), 10L), "GAME_OVER hit pays no gold");
        eq(Long.MAX_VALUE, d.getGold(), "GAME_OVER hit leaves balance unchanged");
        eq(2L, s.getRemainingZombies(), "GAME_OVER hit changes no zombie count");
    }

    // ------------------------------------------------------------------
    // Doors
    // ------------------------------------------------------------------

    private static void testDoors() {
        final GamePlayer a = new GamePlayer(id(41), "Ann");
        final GamePlayer b = new GamePlayer(id(42), "Ben");
        final GamePlayer c = new GamePlayer(id(43), "Cat");
        final GameSession s = new GameSession("aa", List.of(a, b, c));
        check(s.markRunning(), "door session is RUNNING");
        check(s.beginRound(1, 5), "door session round starts");

        GameSession.DoorResult r = s.tryOpenDoor("park", 1500L, a.getUuid());
        eq(GameSession.DoorOutcome.INSUFFICIENT_GOLD, r.outcome(), "0 gold cannot open a 1500 door");
        eq(1500L, r.cost(), "insufficient result echoes the cost");
        eq(0L, r.remainingGold(), "insufficient result reports the remaining gold");
        eq(0L, a.getGold(), "insufficient gold leaves the balance");
        check(!s.isDoorOpen("park"), "door stays closed after an insufficient attempt");

        r = s.tryOpenDoor(null, 1500L, a.getUuid());
        eq(GameSession.DoorOutcome.INVALID, r.outcome(), "null door id is INVALID");
        eq(0L, r.remainingGold(), "invalid door result reports the current gold");
        r = s.tryOpenDoor("   ", 1500L, a.getUuid());
        eq(GameSession.DoorOutcome.INVALID, r.outcome(), "blank door id is INVALID");
        r = s.tryOpenDoor("park", -1L, a.getUuid());
        eq(GameSession.DoorOutcome.INVALID, r.outcome(), "negative cost is INVALID");
        eq(-1L, r.cost(), "invalid result echoes the requested cost");
        eq(0L, a.getGold(), "invalid attempts never touch gold");
        check(!s.isDoorOpen("park"), "invalid attempts do not open the door");
        check(s.getOpenedDoors().isEmpty(), "invalid attempts open nothing");

        r = s.tryOpenDoor("park", 1500L, id(999));
        eq(GameSession.DoorOutcome.UNKNOWN_PLAYER, r.outcome(), "unknown player is UNKNOWN_PLAYER");
        eq(1500L, r.cost(), "unknown player result echoes the cost");
        eq(0L, r.remainingGold(), "unknown player result reports 0 remaining gold");
        r = s.tryOpenDoor("park", 1500L, null);
        eq(GameSession.DoorOutcome.UNKNOWN_PLAYER, r.outcome(), "null player uuid is UNKNOWN_PLAYER");
        check(!s.isDoorOpen("park"), "unknown player cannot open the door");

        a.addGold(2000L);
        r = s.tryOpenDoor("park", 1500L, a.getUuid());
        eq(GameSession.DoorOutcome.OPENED, r.outcome(), "affordable player opens the door");
        eq(1500L, r.cost(), "opened result echoes the cost");
        eq(500L, r.remainingGold(), "opened result reports gold after payment");
        eq(500L, a.getGold(), "1500 is deducted from 2000");
        check(s.isDoorOpen("park"), "door is now open");
        eq(List.of("park"), new ArrayList<>(s.getOpenedDoors()), "opened door is recorded");
        eq(500L, s.getPlayer(a.getUuid()).getGold(), "session sees the deducted balance");

        b.addGold(3000L);
        r = s.tryOpenDoor("park", 1500L, b.getUuid());
        eq(GameSession.DoorOutcome.ALREADY_OPEN, r.outcome(), "second attempt is ALREADY_OPEN");
        eq(1500L, r.cost(), "already-open result echoes the cost");
        eq(3000L, r.remainingGold(), "already-open does not charge b");
        eq(3000L, b.getGold(), "b balance is unchanged by ALREADY_OPEN");
        eq(500L, a.getGold(), "original payer is unchanged by ALREADY_OPEN");
        eq(1L, s.getOpenedDoors().size(), "ALREADY_OPEN adds no duplicate record");

        r = s.tryOpenDoor("free", 0L, c.getUuid());
        eq(GameSession.DoorOutcome.OPENED, r.outcome(), "zero-cost door opens for a player with 0 gold");
        eq(0L, r.cost(), "free door cost 0 is echoed");
        eq(0L, r.remainingGold(), "free door leaves 0 gold");
        eq(0L, c.getGold(), "free door charges nothing");
        check(s.isDoorOpen("free"), "free door is recorded open");

        r = s.tryOpenDoor("second", 1500L, b.getUuid());
        eq(GameSession.DoorOutcome.OPENED, r.outcome(), "b opens the second door");
        eq(1500L, r.remainingGold(), "b has 1500 left");
        r = s.tryOpenDoor("third", 1500L, b.getUuid());
        eq(GameSession.DoorOutcome.OPENED, r.outcome(), "b opens the third door with an exact balance");
        eq(0L, r.remainingGold(), "b has 0 left");
        eq(0L, b.getGold(), "b gold is 0");
        r = s.tryOpenDoor("fourth", 1L, b.getUuid());
        eq(GameSession.DoorOutcome.INSUFFICIENT_GOLD, r.outcome(), "b cannot afford the fourth door with 0 gold");
        eq(0L, r.remainingGold(), "b remains at 0");
        check(!s.isDoorOpen("fourth"), "the fourth door stays closed");
        eq(List.of("park", "free", "second", "third"), new ArrayList<>(s.getOpenedDoors()),
                "opened doors are kept in opening order");

        c.addGold(1500L);
        r = s.tryOpenDoor("fifth", 1500L, c.getUuid());
        eq(GameSession.DoorOutcome.OPENED, r.outcome(), "c opens a door with an exact balance");
        eq(0L, r.remainingGold(), "c is left with 0");
        eq(5L, s.getOpenedDoors().size(), "five doors are open");

        // NOT_RUNNING / validation ordering in a fresh COUNTDOWN session.
        final GamePlayer x = new GamePlayer(id(44), "Xan");
        final GameSession t = new GameSession("aa", List.of(x));
        x.addGold(5000L);
        r = t.tryOpenDoor("d1", 1500L, x.getUuid());
        eq(GameSession.DoorOutcome.NOT_RUNNING, r.outcome(), "COUNTDOWN door attempt is NOT_RUNNING");
        eq(1500L, r.cost(), "NOT_RUNNING echoes the cost");
        eq(5000L, r.remainingGold(), "NOT_RUNNING reports the current gold");
        eq(5000L, x.getGold(), "NOT_RUNNING charges nothing");
        check(!t.isDoorOpen("d1"), "NOT_RUNNING opens nothing");
        r = t.tryOpenDoor(null, 1500L, x.getUuid());
        eq(GameSession.DoorOutcome.INVALID, r.outcome(), "invalid arguments are checked before the phase");
        r = t.tryOpenDoor("d1", 1500L, id(999));
        eq(GameSession.DoorOutcome.NOT_RUNNING, r.outcome(), "the phase is checked before the unknown player");
        check(t.markRunning(), "door not-running session is RUNNING");
        r = t.tryOpenDoor("d1", 1500L, id(999));
        eq(GameSession.DoorOutcome.UNKNOWN_PLAYER, r.outcome(), "unknown player is reported once RUNNING");
        r = t.tryOpenDoor("d1", 1500L, x.getUuid());
        eq(GameSession.DoorOutcome.OPENED, r.outcome(), "door opens after RUNNING");
        eq(3500L, x.getGold(), "5000 - 1500 = 3500");
        check(t.markGameOver(true), "door session wins");
        r = t.tryOpenDoor("d2", 0L, x.getUuid());
        eq(GameSession.DoorOutcome.NOT_RUNNING, r.outcome(), "GAME_OVER door attempt is NOT_RUNNING");
        check(!t.isDoorOpen("d2"), "GAME_OVER opens nothing");
        r = t.tryOpenDoor("d1", 1500L, x.getUuid());
        eq(GameSession.DoorOutcome.NOT_RUNNING, r.outcome(), "GAME_OVER reports NOT_RUNNING even for an already-open door");
        eq(3500L, x.getGold(), "GAME_OVER door attempt charges nothing");
    }

    // ------------------------------------------------------------------
    // Windows
    // ------------------------------------------------------------------

    private static void testWindows() {
        final GamePlayer a = new GamePlayer(id(51), "Ann");
        final GamePlayer b = new GamePlayer(id(52), "Ben");
        final GamePlayer c = new GamePlayer(id(53), "Cat");
        final GameSession s = new GameSession("aa", List.of(a, b, c));
        check(s.markRunning(), "window session is RUNNING");
        check(s.beginRound(1, 10), "window session round starts");

        eq(0L, s.getBrokenBoards("win1"), "no damage initially");
        eq(0L, s.getBrokenBoards("never-seen"), "unknown window reports 0 damage");
        eq(0L, s.getBrokenBoards(null), "null window reports 0 damage");
        GameSession.WindowRepairResult wr = s.repairWindowBoard("win1", 3, a.getUuid());
        eq(GameSession.WindowRepairOutcome.NO_DAMAGE, wr.outcome(), "repairing an intact window is NO_DAMAGE");
        eq(0L, wr.reward(), "NO_DAMAGE pays 0");
        eq(0L, wr.brokenBoards(), "NO_DAMAGE reports 0 broken boards");
        eq(0L, a.getGold(), "NO_DAMAGE pays no gold");

        check(!s.breakWindowBoard(null, 3), "null window id cannot break");
        check(!s.breakWindowBoard("", 3), "empty window id cannot break");
        check(!s.breakWindowBoard("   ", 3), "blank window id cannot break");
        check(!s.breakWindowBoard("win1", 0), "totalBoards 0 is invalid for break");
        check(!s.breakWindowBoard("win1", -2), "negative totalBoards is invalid for break");
        eq(0L, s.getBrokenBoards("win1"), "invalid break calls add no damage");

        wr = s.repairWindowBoard(null, 3, a.getUuid());
        eq(GameSession.WindowRepairOutcome.INVALID, wr.outcome(), "null window id is INVALID for repair");
        eq(0L, wr.reward(), "INVALID repair pays 0");
        wr = s.repairWindowBoard("win1", 0, a.getUuid());
        eq(GameSession.WindowRepairOutcome.INVALID, wr.outcome(), "totalBoards 0 is INVALID for repair");
        eq(0L, wr.brokenBoards(), "INVALID repair reports the current broken count");
        wr = s.repairWindowBoard("win1", -1, a.getUuid());
        eq(GameSession.WindowRepairOutcome.INVALID, wr.outcome(), "negative totalBoards is INVALID for repair");
        wr = s.repairWindowBoard("win1", 3, null);
        eq(GameSession.WindowRepairOutcome.UNKNOWN_PLAYER, wr.outcome(), "null repairer is UNKNOWN_PLAYER");
        eq(0L, wr.reward(), "UNKNOWN_PLAYER pays 0");
        wr = s.repairWindowBoard("win1", 3, id(999));
        eq(GameSession.WindowRepairOutcome.UNKNOWN_PLAYER, wr.outcome(), "unknown repairer is UNKNOWN_PLAYER");

        check(s.breakWindowBoard("win1", 3), "break board 1 of 3");
        eq(1L, s.getBrokenBoards("win1"), "1 broken board");
        check(s.breakWindowBoard("win1", 3), "break board 2 of 3");
        check(s.breakWindowBoard("win1", 3), "break board 3 of 3");
        eq(3L, s.getBrokenBoards("win1"), "3 broken boards");
        check(!s.breakWindowBoard("win1", 3), "cannot break more than totalBoards");
        eq(3L, s.getBrokenBoards("win1"), "broken count is capped at totalBoards");
        eq(3L, s.getAllWindowDamage().get("win1").intValue(), "damage snapshot reports 3 for win1");

        wr = s.repairWindowBoard("win1", 3, a.getUuid());
        eq(GameSession.WindowRepairOutcome.REPAIRED, wr.outcome(), "repair 1 succeeds");
        eq(10L, wr.reward(), "100% repair reward is 10");
        eq(2L, wr.brokenBoards(), "2 broken boards remain");
        eq(10L, a.getGold(), "repairer a is paid 10");
        eq(2L, s.getBrokenBoards("win1"), "session broken count is 2");
        wr = s.repairWindowBoard("win1", 3, b.getUuid());
        eq(GameSession.WindowRepairOutcome.REPAIRED, wr.outcome(), "repair 2 succeeds");
        eq(10L, wr.reward(), "second repair reward is 10");
        eq(1L, wr.brokenBoards(), "1 broken board remains");
        eq(10L, b.getGold(), "repairer b is paid 10");
        wr = s.repairWindowBoard("win1", 3, id(999));
        eq(GameSession.WindowRepairOutcome.UNKNOWN_PLAYER, wr.outcome(), "unknown repairer with damage is UNKNOWN_PLAYER");
        eq(0L, wr.reward(), "unknown repairer pays nothing");
        eq(1L, wr.brokenBoards(), "unknown repairer leaves 1 broken board");
        eq(1L, s.getBrokenBoards("win1"), "damage unchanged by unknown repairer");
        wr = s.repairWindowBoard("win1", 3, a.getUuid());
        eq(GameSession.WindowRepairOutcome.REPAIRED, wr.outcome(), "repair 3 succeeds");
        eq(10L, wr.reward(), "third repair reward is 10");
        eq(0L, wr.brokenBoards(), "all boards repaired");
        eq(20L, a.getGold(), "a gold is 10 + 10");
        eq(0L, s.getBrokenBoards("win1"), "fully repaired window reports 0 broken boards");
        check(s.getAllWindowDamage().isEmpty(), "fully repaired window leaves the damage map");
        wr = s.repairWindowBoard("win1", 3, a.getUuid());
        eq(GameSession.WindowRepairOutcome.NO_DAMAGE, wr.outcome(), "repairing a fully repaired window is NO_DAMAGE");
        eq(0L, wr.reward(), "NO_DAMAGE after full repair pays 0");
        eq(20L, a.getGold(), "NO_DAMAGE after full repair leaves gold at 20");

        check(s.breakWindowBoard("win1", 3), "window can be broken again after full repair");
        eq(1L, s.getBrokenBoards("win1"), "1 broken board after re-breaking");
        check(s.setGoldMultiplierPercent(200L), "set multiplier 200 for windows");
        wr = s.repairWindowBoard("win1", 3, c.getUuid());
        eq(GameSession.WindowRepairOutcome.REPAIRED, wr.outcome(), "double-gold repair succeeds");
        eq(20L, wr.reward(), "double gold: repair reward is 20");
        eq(0L, wr.brokenBoards(), "double-gold repair completes the window");
        eq(20L, c.getGold(), "c gold is 20");
        check(s.breakWindowBoard("win1", 3), "re-break for second double-gold repair");
        wr = s.repairWindowBoard("win1", 3, a.getUuid());
        eq(20L, wr.reward(), "second double-gold repair reward is 20");
        eq(40L, a.getGold(), "a gold is 20 + 20");

        check(s.setGoldMultiplierPercent(150L), "set multiplier 150 for windows");
        check(s.breakWindowBoard("win1", 3), "re-break for 150% repair");
        wr = s.repairWindowBoard("win1", 3, b.getUuid());
        eq(15L, wr.reward(), "150%: repair reward floors 15");
        eq(25L, b.getGold(), "b gold is 10 + 15");

        check(s.setGoldMultiplierPercent(0L), "set multiplier 0 for windows");
        check(s.breakWindowBoard("win1", 3), "re-break for 0% repair");
        wr = s.repairWindowBoard("win1", 3, c.getUuid());
        eq(GameSession.WindowRepairOutcome.REPAIRED, wr.outcome(), "0% repair still repairs the board");
        eq(0L, wr.reward(), "0% repair pays 0");
        eq(0L, wr.brokenBoards(), "0% repair still reduces damage to 0");
        eq(20L, c.getGold(), "0% repair leaves existing gold unchanged");
        check(s.setGoldMultiplierPercent(100L), "reset multiplier to 100 for windows");

        check(s.breakWindowBoard("win2", 2), "win2 board 1");
        check(s.breakWindowBoard("win2", 2), "win2 board 2");
        check(!s.breakWindowBoard("win2", 2), "win2 cannot exceed 2 boards");
        check(s.breakWindowBoard("win1", 2), "win1 board 1 of 2");
        eq(2L, s.getAllWindowDamage().size(), "damage map tracks two windows");
        eq(2L, s.getAllWindowDamage().get("win2").intValue(), "damage map win2 = 2");
        eq(1L, s.getAllWindowDamage().get("win1").intValue(), "damage map win1 = 1");
        wr = s.repairWindowBoard("win2", 2, a.getUuid());
        eq(10L, wr.reward(), "multi-window repair pays 10");
        eq(1L, wr.brokenBoards(), "win2 has 1 broken board after repair");
        eq(50L, a.getGold(), "a gold 40 + 10");
        wr = s.repairWindowBoard("win2", 0, a.getUuid());
        eq(GameSession.WindowRepairOutcome.INVALID, wr.outcome(), "totalBoards 0 is INVALID even with damage");
        eq(1L, wr.brokenBoards(), "INVALID repair with damage reports the existing broken count");
        eq(1L, s.getBrokenBoards("win2"), "INVALID repair leaves win2 damage untouched");
        eq(50L, a.getGold(), "INVALID repair pays nothing");
        check(!s.breakWindowBoard("win2", 0), "break with totalBoards 0 is refused even with damage");
        eq(1L, s.getBrokenBoards("win2"), "refused break leaves win2 damage untouched");
        wr = s.repairWindowBoard("win2", 2, id(999));
        eq(GameSession.WindowRepairOutcome.UNKNOWN_PLAYER, wr.outcome(), "unknown player with damage is UNKNOWN_PLAYER");
        eq(0L, wr.reward(), "unknown player repair with damage pays 0");
        eq(1L, wr.brokenBoards(), "unknown player repair with damage leaves count at 1");

        // NOT_RUNNING / GAME_OVER / validation ordering in a fresh session.
        final GamePlayer w = new GamePlayer(id(54), "Wes");
        w.addGold(100L);
        final GameSession t = new GameSession("aa", List.of(w));
        check(!t.breakWindowBoard("win", 2), "COUNTDOWN breakWindowBoard is false");
        wr = t.repairWindowBoard("win", 2, w.getUuid());
        eq(GameSession.WindowRepairOutcome.NOT_RUNNING, wr.outcome(), "COUNTDOWN repair is NOT_RUNNING");
        eq(0L, wr.reward(), "COUNTDOWN repair pays 0");
        eq(0L, wr.brokenBoards(), "COUNTDOWN repair reports 0 broken");
        eq(100L, w.getGold(), "COUNTDOWN repair pays nothing");
        wr = t.repairWindowBoard(null, 2, w.getUuid());
        eq(GameSession.WindowRepairOutcome.INVALID, wr.outcome(), "invalid args are checked before the phase for repair");
        wr = t.repairWindowBoard("win", 0, w.getUuid());
        eq(GameSession.WindowRepairOutcome.INVALID, wr.outcome(), "totalBoards 0 is INVALID before the phase check");
        wr = t.repairWindowBoard("win", 2, id(999));
        eq(GameSession.WindowRepairOutcome.NOT_RUNNING, wr.outcome(), "the phase is checked before the unknown player for repair");
        check(t.markRunning(), "window not-running session is RUNNING");
        check(t.breakWindowBoard("win", 2), "break in RUNNING");
        eq(1L, t.getBrokenBoards("win"), "one broken board");
        check(t.markGameOver(false), "window session aborts");
        check(!t.breakWindowBoard("win", 2), "GAME_OVER breakWindowBoard is false");
        wr = t.repairWindowBoard("win", 2, w.getUuid());
        eq(GameSession.WindowRepairOutcome.NOT_RUNNING, wr.outcome(), "GAME_OVER repair is NOT_RUNNING");
        eq(0L, wr.reward(), "GAME_OVER repair pays 0");
        eq(1L, wr.brokenBoards(), "GAME_OVER repair reports the current damage");
        eq(1L, t.getBrokenBoards("win"), "GAME_OVER leaves damage unchanged");
        eq(100L, w.getGold(), "GAME_OVER repair pays nothing");
        eq(1L, t.getAllWindowDamage().size(), "GAME_OVER damage map still holds the window");
    }

    // ------------------------------------------------------------------
    // Downed / all-down
    // ------------------------------------------------------------------

    private static void testDownedAndAllDown() {
        final GamePlayer a = new GamePlayer(id(61), "Ann");
        final GamePlayer b = new GamePlayer(id(62), "Ben");
        final GamePlayer c = new GamePlayer(id(63), "Cat");
        final GameSession s = new GameSession("aa", List.of(a, b, c));

        GameSession.DownResult d = s.markPlayerDowned(a.getUuid());
        check(!d.justDowned() && !d.allDown(), "down in COUNTDOWN is a no-op");
        check(!a.isDowned(), "player stays alive in COUNTDOWN");
        eq(3L, s.aliveCount(), "alive count is 3 in COUNTDOWN");
        check(s.markRunning(), "down session is RUNNING");
        check(s.beginRound(1, 5), "down session starts round 1");
        check(s.breakWindowBoard("win", 3), "down session has a broken board for the freeze test");

        d = s.markPlayerDowned(null);
        check(!d.justDowned() && !d.allDown(), "null down is a no-op");
        d = s.markPlayerDowned(id(999));
        check(!d.justDowned() && !d.allDown(), "unknown player down is a no-op");
        eq(3L, s.aliveCount(), "alive count is unaffected by no-op downs");

        d = s.markPlayerDowned(a.getUuid());
        check(d.justDowned(), "first down of a: justDowned");
        check(!d.allDown(), "first down of a: not all down");
        check(a.isDowned(), "a is downed");
        eq(2L, s.aliveCount(), "alive count is 2 after a is downed");
        eq(GamePhase.RUNNING, s.getPhase(), "game stays RUNNING while players are alive");
        check(!s.isAllDown(), "not all down while b and c are alive");

        d = s.markPlayerDowned(a.getUuid());
        check(!d.justDowned() && !d.allDown(), "second down of a: justDowned false, allDown false");
        eq(2L, s.aliveCount(), "alive count stays 2 after the repeated down");
        eq(GamePhase.RUNNING, s.getPhase(), "repeated down keeps RUNNING");

        d = s.markPlayerDowned(b.getUuid());
        check(d.justDowned() && !d.allDown(), "down of b: justDowned only");
        eq(1L, s.aliveCount(), "alive count is 1");
        eq(GamePhase.RUNNING, s.getPhase(), "game stays RUNNING with one alive");
        d = s.markPlayerDowned(b.getUuid());
        check(!d.justDowned() && !d.allDown(), "repeated down of b: no-op");
        eq(1L, s.aliveCount(), "alive count stays 1 after the repeated down");

        d = s.markPlayerDowned(c.getUuid());
        check(d.justDowned(), "down of the last player: justDowned");
        check(d.allDown(), "down of the last player: allDown");
        check(c.isDowned(), "c is downed");
        eq(0L, s.aliveCount(), "alive count is 0");
        check(s.isAllDown(), "isAllDown is true");
        eq(GamePhase.GAME_OVER, s.getPhase(), "all down auto-transitions to GAME_OVER");
        check(!s.isVictory(), "all down is not a victory");
        check(!s.isRoundClear(), "all-down GAME_OVER is not round clear");

        d = s.markPlayerDowned(c.getUuid());
        check(!d.justDowned() && !d.allDown(), "down after GAME_OVER is a no-op");
        d = s.markPlayerDowned(a.getUuid());
        check(!d.justDowned() && !d.allDown(), "down of an already-downed player after GAME_OVER is a no-op");
        eq(GamePhase.GAME_OVER, s.getPhase(), "phase stays GAME_OVER");
        eq(0L, s.aliveCount(), "alive count stays 0");

        eq(0L, s.recordZombieKill(a.getUuid()), "kill after all-down returns 0");
        eq(5L, s.getRemainingZombies(), "kill after all-down leaves zombies remaining");
        check(!s.beginRound(2, 3), "beginRound after all-down is refused");
        eq(1L, s.getRound(), "round is unchanged after all-down");
        check(!s.markRunning(), "markRunning after all-down is refused");
        check(!s.markGameOver(true), "markGameOver(true) after all-down is refused");
        check(!s.isVictory(), "victory stays false after the refused markGameOver");
        eq(0L, a.getKills(), "no kill is recorded after all-down");
        eq(0L, a.getGold(), "no gold is paid after all-down");
        eq(GameSession.DoorOutcome.NOT_RUNNING, s.tryOpenDoor("free-door", 0L, a.getUuid()).outcome(),
                "door refused after all-down");
        check(!s.isDoorOpen("free-door"), "door is not opened after all-down");
        check(!s.breakWindowBoard("win", 3), "breakWindowBoard is refused after all-down");
        final GameSession.WindowRepairResult wr = s.repairWindowBoard("win", 3, c.getUuid());
        eq(GameSession.WindowRepairOutcome.NOT_RUNNING, wr.outcome(), "repair is refused after all-down");
        eq(0L, wr.reward(), "repair after all-down pays no reward");
        eq(1L, wr.brokenBoards(), "repair after all-down reports existing damage");
        eq(1L, s.getBrokenBoards("win"), "repair after all-down leaves damage unchanged");
        eq(0L, c.getGold(), "repair after all-down pays c nothing");

        // Single-player session: the first down is immediately all-down.
        final GamePlayer solo = new GamePlayer(id(64), "Sol");
        final GameSession s1 = new GameSession("aa", List.of(solo));
        check(s1.markRunning(), "solo session is RUNNING");
        d = s1.markPlayerDowned(solo.getUuid());
        check(d.justDowned() && d.allDown(), "solo first down is immediately allDown");
        eq(GamePhase.GAME_OVER, s1.getPhase(), "solo down ends the game");
        check(!s1.isVictory(), "solo down is not a victory");
        eq(0L, s1.aliveCount(), "solo alive count is 0");
        check(s1.isAllDown(), "solo isAllDown is true");

        // Manual abort with a live player: GAME_OVER is not the same as all-down.
        final GamePlayer p = new GamePlayer(id(65), "Pam");
        final GamePlayer q = new GamePlayer(id(66), "Quin");
        final GameSession s2 = new GameSession("aa", List.of(p, q));
        check(s2.markRunning(), "abort-boundary session is RUNNING");
        d = s2.markPlayerDowned(p.getUuid());
        check(d.justDowned() && !d.allDown(), "p is downed before the manual abort");
        check(s2.markGameOver(false), "manual abort with one player alive");
        eq(GamePhase.GAME_OVER, s2.getPhase(), "abort sets GAME_OVER");
        check(!s2.isVictory(), "abort is not a victory");
        eq(1L, s2.aliveCount(), "alive count is 1 after the abort");
        check(!s2.isAllDown(), "manual abort with a live player is not allDown");
        d = s2.markPlayerDowned(q.getUuid());
        check(!d.justDowned() && !d.allDown(), "down is refused after a manual abort");
        check(!q.isDowned(), "q stays alive after the refused down in GAME_OVER");
        eq(1L, s2.aliveCount(), "alive count is still 1 after the refused down");

        // A victory with everyone alive is not all-down either.
        final GamePlayer r = new GamePlayer(id(67), "Rae");
        final GameSession s3 = new GameSession("aa", List.of(r));
        check(s3.markRunning(), "victory-boundary session is RUNNING");
        check(s3.markGameOver(true), "manual victory with a live player");
        check(!s3.isAllDown(), "victory with a live player is not allDown");
        eq(1L, s3.aliveCount(), "alive count is 1 after victory");
        d = s3.markPlayerDowned(r.getUuid());
        check(!d.justDowned() && !d.allDown(), "down is refused after victory");
        check(!r.isDowned(), "r stays alive after the refused down in a victory");
    }

    // ------------------------------------------------------------------
    // DEAD (25 s revive window expired) + next-round resurrection
    // ------------------------------------------------------------------

    private static void testDeadAndRoundStartRevive() {
        // Pure GamePlayer transitions first.
        final GamePlayer pure = new GamePlayer(id(87), "Pia");
        check(!pure.isDead(), "new player is not DEAD");
        check(!pure.markDead(), "an alive player cannot be marked DEAD");
        check(!pure.isDead() && !pure.isDowned(), "refused markDead leaves the player alive");
        check(pure.markDowned(), "pure player goes down");
        check(!pure.isDead() && pure.isDowned(), "a freshly downed player is not DEAD");
        check(pure.markDead(), "downed -> DEAD is the only markDead transition");
        check(pure.isDead() && pure.isDowned(), "DEAD keeps the downed flag");
        check(!pure.markDead(), "repeated markDead is a no-op (false)");
        check(!pure.revive(), "revive() returns false for a DEAD player");
        check(pure.isDead() && pure.isDowned(), "refused revive() leaves DEAD + downed intact");
        check(pure.reviveAtRoundStart(), "reviveAtRoundStart brings back a DEAD player");
        check(!pure.isDowned() && !pure.isDead(), "reviveAtRoundStart clears downed and DEAD");
        check(!pure.reviveAtRoundStart(), "repeated reviveAtRoundStart is a no-op (false)");
        check(!pure.revive(), "revive() still refuses an alive player");
        check(pure.markDowned(), "a round-start-revived player can be downed again");
        check(!pure.isDead(), "re-downed player starts alive-side again, not DEAD");
        check(pure.reviveAtRoundStart(), "reviveAtRoundStart also lifts a non-DEAD downed player");
        check(!pure.isDowned() && !pure.isDead(), "non-DEAD downed player is alive after round start");

        final GamePlayer a = new GamePlayer(id(81), "Ada");
        final GamePlayer b = new GamePlayer(id(82), "Bob");
        final GamePlayer c = new GamePlayer(id(83), "Cid");
        final GameSession s = new GameSession("aa", List.of(a, b, c));

        // Only RUNNING + downed can become DEAD.
        check(!s.markPlayerDead(a.getUuid()),
                "markPlayerDead is refused in COUNTDOWN / for an alive player");
        check(!a.isDead() && !a.isDowned(), "refused markPlayerDead changes nothing");
        check(!s.isPlayerDead(a.getUuid()), "isPlayerDead is false for an alive player");
        check(s.markRunning(), "dead-state session is RUNNING");
        check(!s.markPlayerDead(a.getUuid()), "markPlayerDead is refused for an alive player while RUNNING");
        check(!a.isDead(), "alive player is still not DEAD after the refused call");
        check(!s.markPlayerDead(null), "markPlayerDead(null) is a no-op");
        check(!s.markPlayerDead(id(999)), "markPlayerDead(unknown) is a no-op");
        check(!s.isPlayerDead(id(999)), "isPlayerDead(unknown) is false");
        check(s.beginRound(1, 5), "dead-state session starts round 1");

        check(s.markPlayerDowned(a.getUuid()).justDowned(), "down a");
        check(!a.isDead(), "freshly downed a is not DEAD yet");
        check(!s.isPlayerDead(a.getUuid()), "isPlayerDead false while a is still revivable");
        check(s.markPlayerDead(a.getUuid()), "markPlayerDead: downed -> DEAD while RUNNING");
        check(a.isDead() && a.isDowned(), "DEAD is a sub-state of downed (both flags set)");
        check(s.isPlayerDead(a.getUuid()), "session reports a as DEAD");
        check(!s.markPlayerDead(a.getUuid()), "repeated markPlayerDead is a no-op (false)");
        eq(2L, s.aliveCount(), "a DEAD player is not counted alive");
        check(!s.isAllDown(), "DEAD with two alive teammates is not all-down");
        eq(GamePhase.RUNNING, s.getPhase(), "DEAD with two alive teammates keeps RUNNING");
        check(!s.markPlayerDowned(a.getUuid()).justDowned(), "markPlayerDowned on a DEAD player is a no-op");
        check(a.isDead() && a.isDowned(), "DEAD state survives a repeated down attempt");

        // a DEAD player can no longer be revived by the single-player revive path.
        check(!s.revivePlayer(a.getUuid()), "session.revivePlayer refuses a DEAD player");
        check(a.isDead() && a.isDowned(), "refused session revive leaves a DEAD");

        // Next-round resurrection brings back every still-downed / DEAD player.
        check(s.markPlayerDowned(b.getUuid()).justDowned(), "down b as well");
        final List<UUID> revived = s.reviveAllAtRoundStart();
        eq(List.of(a.getUuid(), b.getUuid()), revived,
                "reviveAllAtRoundStart returns DEAD and downed players in session order");
        check(!a.isDowned() && !a.isDead(), "round-start revive clears a's downed + DEAD flags");
        check(!b.isDowned() && !b.isDead(), "round-start revive clears b's downed flag");
        eq(3L, s.aliveCount(), "all three players are alive again");
        check(s.reviveAllAtRoundStart().isEmpty(), "repeated reviveAllAtRoundStart returns nothing");
        eq(3L, s.aliveCount(), "repeated reviveAllAtRoundStart is idempotent");
        check(!s.isPlayerDead(a.getUuid()), "a is no longer reported DEAD");
        check(a.markDowned(), "a can go down again in a later round");
        check(!a.isDead(), "re-downed a does not inherit DEAD");
        check(s.markPlayerDead(a.getUuid()), "re-downed a can expire to DEAD again");

        // Manual abort to GAME_OVER: markPlayerDead / round-start revive are refused.
        final GamePlayer x = new GamePlayer(id(84), "Xan");
        final GamePlayer y = new GamePlayer(id(85), "Yul");
        final GameSession aborted = new GameSession("aa", List.of(x, y));
        check(aborted.markRunning(), "abort-boundary session is RUNNING");
        check(aborted.markPlayerDowned(x.getUuid()).justDowned(), "down x while RUNNING");
        check(aborted.markGameOver(false), "manual abort moves the session to GAME_OVER");
        check(!aborted.markPlayerDead(x.getUuid()), "GAME_OVER refuses markPlayerDead");
        check(x.isDowned() && !x.isDead(), "x stays a revivable downed player after the refused DEAD");
        check(aborted.reviveAllAtRoundStart().isEmpty(), "GAME_OVER refuses reviveAllAtRoundStart");
        check(x.isDowned() && !x.isDead(), "GAME_OVER round-start revive leaves x unchanged");

        // All-down GAME_OVER: the last player is never marked DEAD.
        final GamePlayer solo = new GamePlayer(id(86), "Sol");
        final GameSession soloSession = new GameSession("aa", List.of(solo));
        check(soloSession.markRunning(), "solo dead-state session is RUNNING");
        check(soloSession.beginRound(1, 1), "solo dead-state session starts round 1");
        final GameSession.DownResult lastDown = soloSession.markPlayerDowned(solo.getUuid());
        check(lastDown.justDowned() && lastDown.allDown(), "solo down is immediately all-down");
        eq(GamePhase.GAME_OVER, soloSession.getPhase(), "solo down flips the session to GAME_OVER");
        check(!soloSession.markPlayerDead(solo.getUuid()), "all-down GAME_OVER refuses markPlayerDead");
        check(solo.isDowned() && !solo.isDead(), "the last downed player never becomes DEAD");
        check(soloSession.isAllDown(), "all-down still counts the downed last player");
        check(!soloSession.revivePlayer(solo.getUuid()), "GAME_OVER refuses revivePlayer as before");
        check(soloSession.reviveAllAtRoundStart().isEmpty(), "GAME_OVER lists nobody for round-start revive");
        check(solo.isDowned() && !solo.isDead(), "refused GAME_OVER round-start revive changes nothing");

        // Victory GAME_OVER with a downed player: DEAD is refused there as well.
        final GamePlayer v1 = new GamePlayer(id(88), "Vic");
        final GamePlayer v2 = new GamePlayer(id(89), "Wen");
        final GameSession won = new GameSession("aa", List.of(v1, v2));
        check(won.markRunning(), "victory-boundary session is RUNNING");
        check(won.markPlayerDowned(v2.getUuid()).justDowned(), "down v2 before the victory");
        check(won.markGameOver(true), "victory moves the session to GAME_OVER");
        check(!won.markPlayerDead(v2.getUuid()), "victory GAME_OVER refuses markPlayerDead");
        check(v2.isDowned() && !v2.isDead(), "v2 stays a revivable downed player after the victory");
    }

    // ------------------------------------------------------------------
    // GAME_OVER freeze across a session that reached it via all-down
    // ------------------------------------------------------------------

    private static void testGameOverFreezesGameplay() {
        final GamePlayer a = new GamePlayer(id(71), "Ann");
        final GamePlayer b = new GamePlayer(id(72), "Ben");
        final GameSession s = new GameSession("aa", List.of(a, b));
        check(s.markRunning(), "freeze session is RUNNING");
        check(s.beginRound(2, 2), "freeze session round 2 with 2 zombies");
        a.addGold(1500L);
        check(s.tryOpenDoor("d", 1000L, a.getUuid()).outcome() == GameSession.DoorOutcome.OPENED, "freeze setup: door opened");
        eq(500L, a.getGold(), "freeze setup: a has 500 gold");
        check(s.breakWindowBoard("w", 3), "freeze setup: board broken");
        eq(10L, s.recordZombieKill(a.getUuid()), "freeze setup: one kill pays 10");
        eq(510L, a.getGold(), "freeze setup: a has 510 gold");
        eq(1L, s.getRemainingZombies(), "freeze setup: one zombie remains");

        final GameSession.DownResult d1 = s.markPlayerDowned(a.getUuid());
        check(d1.justDowned() && !d1.allDown(), "freeze setup: a downed, b alive");
        eq(GamePhase.RUNNING, s.getPhase(), "still RUNNING with b alive");
        final GameSession.DownResult d2 = s.markPlayerDowned(b.getUuid());
        check(d2.justDowned() && d2.allDown(), "freeze setup: b is the last alive player");
        eq(GamePhase.GAME_OVER, s.getPhase(), "all-down moves to GAME_OVER");
        check(!s.isVictory(), "all-down GAME_OVER is not victory");

        // Snapshot of everything that must not change while GAME_OVER.
        final long goldA = a.getGold();
        final long goldB = b.getGold();
        final int killsA = a.getKills();
        final int killsB = b.getKills();
        final int round = s.getRound();
        final int remaining = s.getRemainingZombies();
        final int broken = s.getBrokenBoards("w");
        final int opened = s.getOpenedDoors().size();

        eq(0L, s.recordZombieKill(a.getUuid(), 10L), "GAME_OVER kill returns 0");
        eq(0L, s.recordZombieKill(b.getUuid()), "GAME_OVER default kill returns 0");
        check(!s.discardRemainingZombie(), "GAME_OVER discard returns false");
        check(!s.beginRound(3, 5), "GAME_OVER beginRound returns false");
        check(!s.markRunning(), "GAME_OVER markRunning returns false");
        check(!s.markGameOver(true), "GAME_OVER markGameOver returns false");
        final GameSession.DoorResult dr = s.tryOpenDoor("d2", 0L, a.getUuid());
        eq(GameSession.DoorOutcome.NOT_RUNNING, dr.outcome(), "GAME_OVER door attempt is NOT_RUNNING");
        eq(goldA, dr.remainingGold(), "GAME_OVER door result reports unchanged gold");
        check(!s.isDoorOpen("d2"), "GAME_OVER does not open a new door");
        check(s.isDoorOpen("d"), "previously opened door stays open after GAME_OVER");
        check(!s.breakWindowBoard("w", 3), "GAME_OVER breakWindowBoard returns false");
        check(!s.breakWindowBoard("new-win", 2), "GAME_OVER cannot break a new window");
        final GameSession.WindowRepairResult wr = s.repairWindowBoard("w", 3, b.getUuid());
        eq(GameSession.WindowRepairOutcome.NOT_RUNNING, wr.outcome(), "GAME_OVER repair is NOT_RUNNING");
        eq(0L, wr.reward(), "GAME_OVER repair returns reward 0");
        eq((long) broken, wr.brokenBoards(), "GAME_OVER repair reports unchanged broken count");
        check(!s.setGoldMultiplierPercent(-5L), "GAME_OVER still refuses a negative multiplier");
        eq(100L, s.getGoldMultiplierPercent(), "multiplier is unchanged by the refused value");

        eq(goldA, a.getGold(), "a gold is unchanged after GAME_OVER attempts");
        eq(goldB, b.getGold(), "b gold is unchanged after GAME_OVER attempts");
        eq(killsA, a.getKills(), "a kills are unchanged after GAME_OVER attempts");
        eq(killsB, b.getKills(), "b kills are unchanged after GAME_OVER attempts");
        eq(round, s.getRound(), "round is unchanged after GAME_OVER attempts");
        eq(remaining, s.getRemainingZombies(), "remaining zombies are unchanged after GAME_OVER attempts");
        eq(broken, s.getBrokenBoards("w"), "window damage is unchanged after GAME_OVER attempts");
        eq(0L, s.getBrokenBoards("new-win"), "new window was never created in GAME_OVER");
        eq(opened, s.getOpenedDoors().size(), "opened door count is unchanged");
        check(!s.isVictory(), "victory remains false");
        check(s.isAllDown(), "allDown remains true");
        eq(0L, s.aliveCount(), "alive count remains 0");
        eq(GamePhase.GAME_OVER, s.getPhase(), "phase remains GAME_OVER");
    }

    // ------------------------------------------------------------------
    // Armor ladder + ArmorDisplay record (2026-12-20 armor-shop click-stand)
    // ------------------------------------------------------------------

    /**
     * Pure assertions for the sequential armor ladder and the extended
     * {@link RuntimeSupport.ArmorDisplay} record that now carries the
     * component id used to map a clicked mini stand back to its armor-shop
     * component. The M4 suite also covers the ladder; these duplicates keep
     * the mapping in the dependency-light GameCore suite for this change.
     */
    private static void testArmorLadderAndDisplay() {
        check(ArmorTier.next(null) == ArmorTier.LEATHER_SET, "next(null) is Leather Set");
        check(ArmorTier.next(ArmorTier.LEATHER_SET) == ArmorTier.GOLD_SET, "Leather -> Gold");
        check(ArmorTier.next(ArmorTier.IRON_SET) == ArmorTier.DIAMOND_BOOTS, "Iron -> Diamond Boots");
        check(ArmorTier.next(ArmorTier.DIAMOND_CHESTPLATE) == null, "Diamond Chestplate is the last tier");

        final UUID standId = id(4242);
        final RuntimeSupport.ArmorDisplay display =
                new RuntimeSupport.ArmorDisplay(null, standId, "real_armor_shop_parkentrance");
        eq(standId, display.standId(), "ArmorDisplay keeps the stand uuid");
        eq("real_armor_shop_parkentrance", display.componentId(), "ArmorDisplay keeps the component id");
        check(display.pos() == null, "ArmorDisplay accepts a null Location for pure checks");
    }

    // ------------------------------------------------------------------
    // task-34: revive at half health (all three revive paths)
    // ------------------------------------------------------------------

    /**
     * Pins {@link ReviveRules#reviveHealth(double)}: 50% of max health, at
     * least 1.0 HP. Base 20 -> 10; Extra Health tiers 24 -> 12, 32 -> 16,
     * 40 -> 20, 60 -> 30. Edge inputs fall back to the 1.0 floor instead of
     * producing 0 / negative / NaN health.
     */
    private static void testReviveRules() {
        eq(10.0, ReviveRules.reviveHealth(20.0), "reviveHealth: base 20 HP -> 10");
        eq(12.0, ReviveRules.reviveHealth(24.0), "reviveHealth: Extra Health tier 1 (24) -> 12");
        eq(16.0, ReviveRules.reviveHealth(32.0), "reviveHealth: Extra Health tier 3 (32) -> 16");
        eq(20.0, ReviveRules.reviveHealth(40.0), "reviveHealth: Extra Health tier 5 (40) -> 20");
        eq(30.0, ReviveRules.reviveHealth(60.0), "reviveHealth: max Extra Health tier 10 (60) -> 30");
        eq(2.0, ReviveRules.reviveHealth(4.0), "reviveHealth: 4 max -> 2");
        eq(1.0, ReviveRules.reviveHealth(2.0), "reviveHealth: 2 max -> 1 (exact floor)");
        eq(1.0, ReviveRules.reviveHealth(1.0), "reviveHealth: 1 max -> floor 1, never 0.5");
        eq(1.0, ReviveRules.reviveHealth(0.0), "reviveHealth: 0 max -> floor 1");
        eq(1.0, ReviveRules.reviveHealth(-8.0), "reviveHealth: negative max -> floor 1");
        eq(1.0, ReviveRules.reviveHealth(Double.NaN), "reviveHealth: NaN max -> floor 1");
        check(Double.isFinite(ReviveRules.reviveHealth(Double.POSITIVE_INFINITY)),
                "reviveHealth: infinite max never yields a non-finite health value");
        check(ReviveRules.reviveHealth(20.0) < 20.0, "reviveHealth is strictly below full health for base 20");
        check(ReviveRules.reviveHealth(60.0) < 60.0,
                "reviveHealth is strictly below full health for the highest Extra Health tier");
        eq(1.0, ReviveRules.MIN_HEALTH, "ReviveRules.MIN_HEALTH is 1.0");
    }

    // ------------------------------------------------------------------
    // task-41: perk retention rules + sidebar status text
    // ------------------------------------------------------------------

    /**
     * Pins the task-41 rules at the pure {@link GamePlayer}/{@link GameSession}
     * level: going down keeps every Perk and Extra Health tier; a hold-Shift
     * revive and the next-round auto revive keep them too; running out of the
     * revive window (DEAD) wipes Perk + Extra Health; Team Machine Full Revive
     * wipes them as well; weapons, upgrades, armor and skill survive even a
     * full death; the sidebar labels are yellow "等待救援" / "Waiting for
     * revive" while downed and red "已死亡" / "DEAD" when dead.
     */
    private static void testPerkRetentionRules() {
        // --- pure GamePlayer: markDowned keeps everything; markDead wipes
        //     only perks / Extra Health and keeps weapon, upgrade, armor, skill.
        final GamePlayer p = new GamePlayer(id(101), "Perk");
        check(p.grantPerk(PerkType.SPEED), "setup: grant Speed");
        check(p.grantPerk(PerkType.QUICK_FIRE), "setup: grant Quick Fire");
        check(p.grantPerk(PerkType.QUICK_REVIVE), "setup: grant Quick Revive");
        check(!p.grantPerk(PerkType.EXTRA_HEALTH),
                "setup: the 3-perk cap rejects a fourth distinct perk");
        check(p.removePerk(PerkType.QUICK_REVIVE),
                "setup: remove Quick Revive to replace it with Extra Health");
        for (int i = 0; i < 3; i++) {
            check(p.grantPerk(PerkType.EXTRA_HEALTH), "setup: grant Extra Health tier " + (i + 1));
        }
        eq(3, p.getExtraHealthTier(), "setup: Extra Health tier 3");
        eq(32.0, p.getMaxHealth(), "setup: max health 32 at tier 3");
        p.setArmorTier(ArmorTier.DIAMOND_BOOTS);
        p.setSkill(SkillType.LIGHTNING_ROD);
        p.startSkillCooldown(1_000L);
        check(p.getPistol().tryFire(0L) == WeaponState.FireResult.FIRED, "setup: fire one pistol round");
        final int magAfterShot = p.getPistol().getAmmoInMagazine();
        final int reserveAfterShot = p.getPistol().getReserveAmmo();
        eq(WeaponType.PISTOL.getMagazineSize() - 1, magAfterShot, "setup: pistol magazine 10 -> 9");
        final WeaponType upgraded = p.upgradeWeapon(WeaponType.PISTOL);
        check(upgraded != null && upgraded != WeaponType.PISTOL, "setup: pistol upgrades to another form");
        check(p.getWeapon(upgraded) != null, "setup: upgraded weapon state exists");

        check(p.markDowned(), "task-41: a living player goes down");
        check(p.isDowned() && !p.isDead(), "downed player is downed, not DEAD");
        check(p.hasPerk(PerkType.SPEED) && p.hasPerk(PerkType.QUICK_FIRE)
                && p.hasPerk(PerkType.EXTRA_HEALTH), "task-41: going down keeps all three perks");
        check(!p.hasPerk(PerkType.QUICK_REVIVE), "task-41: the replaced Quick Revive stays gone");
        eq(3, p.getExtraHealthTier(), "task-41: going down keeps Extra Health tiers");
        eq(32.0, p.getMaxHealth(), "task-41: going down keeps the Extra Health max health");
        eq(1_500L, p.getReviveDurationMillis(),
                "task-41: base revive timer after Quick Revive was replaced");
        eq(400L, p.getFireIntervalMillis(WeaponType.PISTOL), "task-41: Quick Fire still applies while downed");
        eq(ArmorTier.DIAMOND_BOOTS, p.getArmorTier(), "task-41: going down keeps armor");
        eq(SkillType.LIGHTNING_ROD, p.getSkill(), "task-41: going down keeps the skill");
        eq(magAfterShot, p.getPistol().getAmmoInMagazine(), "task-41: going down keeps pistol magazine");
        eq(reserveAfterShot, p.getPistol().getReserveAmmo(), "task-41: going down keeps pistol reserve");
        check(p.getWeapon(upgraded) != null, "task-41: going down keeps the upgraded weapon form");
        check(!p.markDowned(), "second markDowned is still a no-op");
        check(p.hasPerk(PerkType.SPEED) && p.getExtraHealthTier() == 3,
                "repeated markDowned still keeps perks and Extra Health");

        check(p.markDead(), "task-41: downed -> DEAD when the revive window expires");
        check(p.getPerks().isEmpty(), "task-41: DEAD wipes every perk");
        eq(0, p.getExtraHealthTier(), "task-41: DEAD wipes Extra Health tiers");
        eq(20.0, p.getMaxHealth(), "task-41: DEAD returns max health to base 20");
        eq(500L, p.getFireIntervalMillis(WeaponType.PISTOL), "task-41: DEAD removes Quick Fire");
        eq(1_500L, p.getReviveDurationMillis(), "task-41: DEAD leaves the base revive timer");
        eq(ArmorTier.DIAMOND_BOOTS, p.getArmorTier(), "task-41: DEAD keeps armor");
        eq(SkillType.LIGHTNING_ROD, p.getSkill(), "task-41: DEAD keeps the skill");
        eq(magAfterShot, p.getPistol().getAmmoInMagazine(), "task-41: DEAD keeps pistol magazine ammo");
        eq(reserveAfterShot, p.getPistol().getReserveAmmo(), "task-41: DEAD keeps pistol reserve ammo");
        check(p.getWeapon(upgraded) != null, "task-41: DEAD keeps the upgraded weapon form");
        check(!p.markDead(), "repeated markDead is a no-op");
        check(p.reviveAtRoundStart(), "task-41: DEAD comes back at next round start");
        check(p.getPerks().isEmpty() && p.getExtraHealthTier() == 0,
                "task-41: the next-round auto revive does not return the wiped perks");
        check(!p.isDowned() && !p.isDead(), "round-start revive clears downed + DEAD");

        // --- session markPlayerDowned / teammate revive / next-round revive
        //     keep perks; DEAD is reached through session.markPlayerDead.
        final GamePlayer d = new GamePlayer(id(102), "Down");
        final GamePlayer mate = new GamePlayer(id(103), "Mate");
        check(d.grantPerk(PerkType.SPEED), "setup: downed player Speed");
        for (int i = 0; i < 2; i++) {
            check(d.grantPerk(PerkType.EXTRA_HEALTH), "setup: downed Extra Health tier " + (i + 1));
        }
        final GameSession s = new GameSession("aa", List.of(mate, d));
        check(s.markRunning(), "session RUNNING");
        check(s.beginRound(1, 2), "session round 1");
        check(s.markPlayerDowned(d.getUuid()).justDowned(), "session: down d");
        check(d.hasPerk(PerkType.SPEED) && d.getExtraHealthTier() == 2,
                "task-41: session.markPlayerDowned keeps d's perks / Extra Health");
        check(s.revivePlayer(d.getUuid()), "hold-Shift-style session revive succeeds");
        check(!d.isDowned() && d.isDead() == false, "d is alive after the teammate revive");
        check(d.hasPerk(PerkType.SPEED) && d.getExtraHealthTier() == 2,
                "task-41: teammate revive keeps d's perks / Extra Health");
        eq(28.0, d.getMaxHealth(), "d still has 28 max health after the teammate revive");
        check(s.markPlayerDowned(d.getUuid()).justDowned(), "down d again");
        final List<UUID> roundStart = s.reviveAllAtRoundStart();
        eq(List.of(d.getUuid()), roundStart, "round-start revive reports d");
        check(d.hasPerk(PerkType.SPEED) && d.getExtraHealthTier() == 2,
                "task-41: next-round auto revive keeps d's perks / Extra Health");
        eq(28.0, d.getMaxHealth(), "d still has 28 max health after the round-start revive");

        check(s.markPlayerDowned(d.getUuid()).justDowned(), "down d a third time");
        check(d.hasPerk(PerkType.SPEED), "d still has Speed right after this down");
        check(s.markPlayerDead(d.getUuid()), "session: d's window expires -> DEAD");
        check(d.getPerks().isEmpty(), "task-41: session.markPlayerDead wipes d's perks");
        eq(0, d.getExtraHealthTier(), "task-41: session.markPlayerDead wipes d's Extra Health");
        eq(20.0, d.getMaxHealth(), "task-41: DEAD d returns to 20 max health");

        // --- Team Machine Full Revive wipes the revived teammate's perks but
        //     leaves the payer's own perks alone.
        final GamePlayer payer = new GamePlayer(id(104), "Payer");
        final GamePlayer q = new GamePlayer(id(105), "Quin");
        check(payer.grantPerk(PerkType.SPEED), "setup: payer Speed");
        check(q.grantPerk(PerkType.QUICK_FIRE), "setup: q Quick Fire");
        check(q.grantPerk(PerkType.EXTRA_HEALTH), "setup: q Extra Health tier 1");
        check(q.grantPerk(PerkType.EXTRA_HEALTH), "setup: q Extra Health tier 2");
        final GameSession s2 = new GameSession("aa", List.of(payer, q));
        check(s2.markRunning(), "team session RUNNING");
        check(s2.beginRound(1, 2), "team session round 1");
        payer.addGold(2_500L);
        check(s2.markPlayerDowned(q.getUuid()).justDowned(), "down q (keeps perks now)");
        check(q.hasPerk(PerkType.QUICK_FIRE) && q.getExtraHealthTier() == 2,
                "downed q kept its perks before the Full Revive");
        final GameSession.TeamServiceResult full =
                s2.tryUseTeamService(payer.getUuid(), TeamService.FULL_REVIVE);
        eq(GameSession.TeamServiceOutcome.SUCCESS, full.outcome(), "Full Revive succeeds");
        eq(List.of(q.getUuid()), full.revivedPlayers(), "Full Revive reports q");
        check(!q.isDowned() && !q.isDead(), "Full Revive brings q back");
        check(q.getPerks().isEmpty(), "task-41: Team Machine Full Revive wipes q's perks");
        eq(0, q.getExtraHealthTier(), "task-41: Team Machine Full Revive wipes q's Extra Health tiers");
        eq(20.0, q.getMaxHealth(), "Full Revive returns q to base max health");
        check(payer.hasPerk(PerkType.SPEED), "Full Revive leaves the payer's own perks untouched");
        eq(500L, payer.getGold(), "Full Revive charged 2000 from 2500");

        // --- task-41 rejoin regression: with markDowned() keeping perks, a
        //     quitter still owns their Extra Health tiers, so re-granting the
        //     saved tier count on top of them would double it (tier 5 -> 10,
        //     max HP 40 -> 60). restoreRejoiningPlayer() now clears first and
        //     then re-grants the saved state, which must land on the same tier.
        final GamePlayer rj = new GamePlayer(id(106), "Rejoin");
        for (int i = 0; i < 5; i++) {
            check(rj.grantPerk(PerkType.EXTRA_HEALTH), "rejoin setup: Extra Health tier " + (i + 1));
        }
        rj.grantPerk(PerkType.SPEED);
        eq(5, rj.getExtraHealthTier(), "rejoin setup: tier 5 before quitting");
        eq(40.0, rj.getMaxHealth(), "rejoin setup: max health 40 at tier 5");
        // Downed on quit: perks and tiers are still there (task-41).
        check(rj.markDowned(), "rejoin: going down keeps the tiers");
        eq(5, rj.getExtraHealthTier(), "rejoin: downed quitter still has tier 5");
        // Exact restore = clear then re-grant the saved snapshot (not stacking).
        check(rj.clearPerks(), "rejoin restore clears the retained state first");
        rj.grantPerk(PerkType.SPEED);
        for (int i = 0; i < 5; i++) {
            check(rj.grantPerk(PerkType.EXTRA_HEALTH), "rejoin restore re-grants tier " + (i + 1));
        }
        eq(5, rj.getExtraHealthTier(), "rejoin: exact restore stays at tier 5 (not 10)");
        eq(40.0, rj.getMaxHealth(), "rejoin: exact restore keeps max health 40 (not 60)");
        check(rj.hasPerk(PerkType.SPEED), "rejoin: exact restore keeps the saved Speed perk");

        // --- sidebar status labels (task-41)
        eq("\u00a7e等待救援", SidebarPlayerStatus.label(true, false, true),
                "ZH downed -> yellow 等待救援");
        eq("\u00a7eWaiting for revive", SidebarPlayerStatus.label(false, false, true),
                "EN downed -> yellow Waiting for revive");
        eq("\u00a7c已死亡", SidebarPlayerStatus.label(true, true, true), "ZH DEAD -> red 已死亡");
        eq("\u00a7cDEAD", SidebarPlayerStatus.label(false, true, true), "EN DEAD -> red DEAD");
        eq("\u00a7c已死亡", SidebarPlayerStatus.label(true, true, false),
                "ZH dead flag alone -> red 已死亡");
        eq("\u00a7cDEAD", SidebarPlayerStatus.label(false, true, false), "EN dead flag alone -> red DEAD");
        eq(null, SidebarPlayerStatus.label(true, false, false), "alive ZH -> no status label (gold row)");
        eq(null, SidebarPlayerStatus.label(false, false, false), "alive EN -> no status label (gold row)");
        check(!SidebarPlayerStatus.label(false, false, true).contains("REVIVE"),
                "EN downed label no longer uses the old red REVIVE text");
        check(SidebarPlayerStatus.label(true, false, true).startsWith("\u00a7e"),
                "ZH downed label uses yellow (§e)");
        check(SidebarPlayerStatus.label(false, false, true).startsWith("\u00a7e"),
                "EN downed label uses yellow (§e)");
        check(SidebarPlayerStatus.label(true, true, true).startsWith("\u00a7c"),
                "ZH DEAD label stays red (§c)");
        check(SidebarPlayerStatus.label(false, true, true).startsWith("\u00a7c"),
                "EN DEAD label stays red (§c)");

        // 2026-12-22 quit state: sidebar shows 已退出 and the next-round
        // auto-revive must skip the quitter until they rejoin and a round ends.
        eq("\u00a77已退出", SidebarPlayerStatus.label(true, true, true, true),
                "ZH quit label is gray 已退出");
        eq("\u00a77QUIT", SidebarPlayerStatus.label(false, true, true, true),
                "EN quit label is gray QUIT");
        final GamePlayer quitter = new GamePlayer(id(107), "Quitter");
        quitter.markQuit();
        check(quitter.isQuit() && quitter.isDowned() && quitter.isDead(),
                "quit marks the participant as quit / downed / dead");
        check(!quitter.reviveAtRoundStart(),
                "a quit participant is skipped by next-round auto-revive");
        quitter.markRejoinedDead();
        check(!quitter.isQuit() && quitter.isDowned() && quitter.isDead(),
                "rejoin restores a DEAD (not alive) participant");
        check(quitter.reviveAtRoundStart(),
                "a rejoined DEAD participant is revived at the next round start");
    }

    // ------------------------------------------------------------------
    // task-42: Tab list kill count helper
    // ------------------------------------------------------------------

    /**
     * Pins the pure Tab-row text rule: {@code "<name> <kills>"} with zero
     * kills shown, negative counts clamped, CJK names kept intact, and the
     * plain-name form used when the kill count is removed again (GAME_OVER /
     * cleanup). Colour and delivery are exercised by the runtime HUD.
     */
    private static void testTabDisplayNameRules() {
        eq("Ice_Axe 12", TabDisplayName.tabDisplayName("Ice_Axe", 12),
                "tab: player name followed by the kill count");
        eq("Ice_Axe 0", TabDisplayName.tabDisplayName("Ice_Axe", 0),
                "tab: zero kills are still shown");
        eq("Ice_Axe 1", TabDisplayName.tabDisplayName("Ice_Axe", 1), "tab: one kill");
        eq("Ice_Axe 99999", TabDisplayName.tabDisplayName("Ice_Axe", 99999), "tab: large kill count");
        eq("冰斧 7", TabDisplayName.tabDisplayName("冰斧", 7), "tab: CJK player names stay intact");
        eq("Ice_Axe 0", TabDisplayName.tabDisplayName("Ice_Axe", -5), "tab: negative kills clamp to 0");
        eq(0, TabDisplayName.clampedKills(-1), "tab: clampedKills(-1) = 0");
        eq(Integer.MAX_VALUE, TabDisplayName.clampedKills(Integer.MAX_VALUE),
                "tab: clampedKills keeps Integer.MAX_VALUE");
        eq(" 0", TabDisplayName.tabDisplayName(null, 0), "tab: null name is treated as empty");
        eq(" 3", TabDisplayName.tabDisplayName("", 3), "tab: empty name still gets the kill suffix");
        check(TabDisplayName.tabDisplayName("Ice_Axe", 0).endsWith(" 0"),
                "tab: zero-kill suffix is exactly ' 0'");
        eq("Ice_Axe", TabDisplayName.plainName("Ice_Axe"), "plain restore: name unchanged");
        eq("", TabDisplayName.plainName(null), "plain restore: null-safe");
        check(!TabDisplayName.tabDisplayName("Ice_Axe", 0).isBlank(),
                "tab: a zero-kill participant never gets a blank row");
    }

    // ------------------------------------------------------------------
    // task-43: hunger lock constants + drift predicate
    // ------------------------------------------------------------------

    /**
     * Pins the pure hunger-lock rule ({@link HungerLock}): full food 20 and
     * full saturation 20.0; anything that drifted (food 19, saturation 19.5,
     * NaN, infinity) must be recognised as unlocked so the HUD / revive /
     * rejoin paths write the locked values again.
     */
    private static void testHungerLockRules() {
        eq(20, HungerLock.FOOD_LEVEL, "HungerLock.FOOD_LEVEL is 20");
        check(Math.abs(HungerLock.SATURATION - 20.0f) < 0.0001f, "HungerLock.SATURATION is 20.0");
        check(HungerLock.isLocked(20, 20.0f), "20 food + 20 saturation is locked");
        check(HungerLock.isLocked(20, 19.99995f), "a sub-epsilon float rounding still counts as locked");
        check(HungerLock.isLocked(20, 20.00005f), "a sub-epsilon float overshoot still counts as locked");
        check(!HungerLock.isLocked(19, 20.0f), "food 19 is not locked");
        check(!HungerLock.isLocked(20, 19.5f), "saturation 19.5 is not locked");
        check(!HungerLock.isLocked(20, 0.0f), "saturation 0 is not locked");
        check(!HungerLock.isLocked(0, 0.0f), "empty hunger is not locked");
        check(!HungerLock.isLocked(20, Float.NaN), "NaN saturation is never locked");
        check(!HungerLock.isLocked(20, Float.POSITIVE_INFINITY),
                "infinite saturation is never locked");
    }
}
