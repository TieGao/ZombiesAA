package io.github.zombiesaa.game;

import io.github.zombiesaa.components.ArmorTier;
import io.github.zombiesaa.components.PerkType;
import io.github.zombiesaa.components.PowerUpType;
import io.github.zombiesaa.hud.HudManager;
import io.github.zombiesaa.weapon.BurstSoundRules;
import io.github.zombiesaa.weapon.ChainLightningBehavior;
import io.github.zombiesaa.weapon.HeldFireCadence;
import io.github.zombiesaa.weapon.ShotBehavior;
import io.github.zombiesaa.weapon.ShotgunBehavior;
import io.github.zombiesaa.weapon.WeaponFamily;
import io.github.zombiesaa.weapon.WeaponContext;
import io.github.zombiesaa.weapon.WeaponItemFactory;
import io.github.zombiesaa.weapon.WeaponState;
import io.github.zombiesaa.weapon.WeaponType;
import io.github.zombiesaa.zombie.DamageReductionRules;
import io.github.zombiesaa.zombie.InstaKillRules;
import io.github.zombiesaa.zombie.ZombieKind;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import net.kyori.adventure.text.format.TextDecoration;
import net.kyori.adventure.text.serializer.legacy.LegacyComponentSerializer;
import net.kyori.adventure.text.serializer.plain.PlainTextComponentSerializer;
import org.bukkit.Location;
import org.bukkit.Particle;
import org.bukkit.World;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Player;
import org.bukkit.scheduler.BukkitTask;
import org.bukkit.util.RayTraceResult;
import org.bukkit.util.Vector;

import java.lang.reflect.Method;
import java.lang.reflect.Proxy;
import java.util.ArrayList;
import java.util.EnumMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;

/**
 * Dependency-free self-test for the M3 combat/progression additions: critical
 * hit math, hotbar layout constants, the 27-form upgrade chains, pure upgrade
 * purchases, Puncher special cooldowns, and Quick Fire interval scaling.
 *
 * <p>2026-12-20 task-44 / task-47 add behaviour-level checks for
 * {@link ShotgunBehavior} (tracers/impact at the resolved bbox hit point) and
 * {@link ChainLightningBehavior} (4/5 bounces, round-robin refill, death
 * removal, full damage + hit gold per bounce). Those drive the real behaviour
 * classes through an inert {@link WeaponContext} fake: Bukkit entities/world
 * are {@link Proxy} stubs and locations are plain {@link Location} values, so
 * no server is needed (the Paper API jar is already on test-m3's classpath).</p>
 *
 * <p>2026-12-20 task-50 adds the reload actionbar component check
 * ({@link HudManager#reloadingActionBar}: red, bold, exactly
 * {@code RELOADING}).</p>
 *
 * <p>Run with {@code scripts/test-m3.ps1}; prints
 * {@code M3_SELFTEST_PASS=<n>} on success.</p>
 */
public final class M3FeatureSelfTest {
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

    private static void close(final double expected, final double actual, final String name) {
        if (Math.abs(expected - actual) > 0.000001) {
            throw new AssertionError("FAIL: " + name + " (expected=" + expected + ", actual=" + actual + ")");
        }
        passed++;
    }

    private static UUID id(final int n) {
        return new UUID(0L, n);
    }

    public static void main(final String[] args) {
        testCombatRules();
        testQuickFireIntervals();
        testHotbarLayout();
        testWeaponCatalogUpgradeChains();
        testMultiShotAmmoModel();
        testHeldFireCadence();
        testPerWeaponCooldownIndependence();
        testPureUpgradePurchases();
        testPuncherSpecialCooldown();
        testShotgunPelletLedger();
        testInstaKillGold();
        testSkillGoldAndFeedbackText();
        testInstaKillImmunityAndArmorReduction();
        testPerProjectileCritical();
        testBurstSounds();
        testReloadActionBarComponent();
        testShotgunBehaviorHitPoints();
        testZapperBounceBehavior();
        System.out.println("M3_SELFTEST_PASS=" + passed);
    }

    /**
     * 2026-12-20 10:53 user feedback: "手枪超进化后 二连发应当有两次音效
     * 实机听感只有一次". Every follow-up round of a burst now plays at full
     * volume with a progressively lower pitch, and the rounds are spaced
     * 2 ticks (100 ms) apart instead of 1 tick (50 ms).
     */
    private static void testBurstSounds() {
        eq(2L, GameRuntimeBase.MULTI_SHOT_BURST_TICKS,
                "burst rounds are spaced 2 ticks (100 ms) so each shot is audible");
        close(1.0, BurstSoundRules.burstVolumeScale(1), "first follow-up plays at full volume");
        close(1.0, BurstSoundRules.burstVolumeScale(2), "second follow-up plays at full volume");
        close(1.0, BurstSoundRules.burstVolumeScale(0), "non-positive index behaves like round 1");
        close(1.0, BurstSoundRules.burstPitchScale(1), "first follow-up keeps the normal pitch");
        close(0.90, BurstSoundRules.burstPitchScale(2), "second follow-up is 10% lower");
        close(0.80, BurstSoundRules.burstPitchScale(3), "third follow-up is 20% lower");
        check(BurstSoundRules.burstPitchScale(2) < BurstSoundRules.burstPitchScale(1),
                "follow-up pitch decreases monotonically");
        check(BurstSoundRules.burstPitchScale(4) <= BurstSoundRules.burstPitchScale(3),
                "follow-up pitch never increases");
        check(BurstSoundRules.burstPitchScale(20) >= BurstSoundRules.MIN_FOLLOW_UP_PITCH,
                "follow-up pitch respects the floor");
        close(1.0, BurstSoundRules.burstPitchScale(0), "non-positive index pitch is 1.0");

        // 2026-12-21 user feedback ("彩虹步枪切换走时 不会把连发全射完(原版中是会
        // 的)"): switching hotbar slots must NOT abort the remaining burst rounds.
        // shouldContinueBurst only hard-stops on session end / cleanup / offline /
        // downed — never on the held item, so a switch keeps delivering the
        // last 1-3 rounds exactly like the original game.
        check(io.github.zombiesaa.weapon.MultiHitscanBehavior.shouldContinueBurst(
                        true, false, true, false),
                "burst continues while session RUNNING, not cleaning, online, not downed");
        check(io.github.zombiesaa.weapon.MultiHitscanBehavior.shouldContinueBurst(
                        true, false, true, false),
                "burst continuation never depends on the held weapon (hotbar switch allowed)");
        check(!io.github.zombiesaa.weapon.MultiHitscanBehavior.shouldContinueBurst(
                        false, false, true, false), "burst stops when the session is no longer RUNNING");
        check(!io.github.zombiesaa.weapon.MultiHitscanBehavior.shouldContinueBurst(
                        true, true, true, false), "burst stops during session cleanup");
        check(!io.github.zombiesaa.weapon.MultiHitscanBehavior.shouldContinueBurst(
                        true, false, false, false), "burst stops when the player is offline");
        check(!io.github.zombiesaa.weapon.MultiHitscanBehavior.shouldContinueBurst(
                        true, false, true, true), "burst stops when the player is downed");
    }

    private static void testCombatRules() {
        check(!CombatRules.isCriticalShot(-1.0), "downward aim is not critical");
        check(!CombatRules.isCriticalShot(0.0), "horizontal aim is not critical");
        check(!CombatRules.isCriticalShot(0.0299), "just below the new 0.03 upward threshold is not critical");
        check(CombatRules.isCriticalShot(0.03), "0.03 upward aim is critical");
        check(CombatRules.isCriticalShot(CombatRules.CRIT_MIN_AIM_Y), "the new 0.03 threshold constant itself is critical");
        check(CombatRules.isCriticalShot(1.0), "steep upward aim is critical");

        // 2026-12-20 10:42 task-40 final rule: a critical hit deals 1.5x base
        // damage AND ignores armor (the full 1.5x amount lands); gold is 1.5x too.
        close(9.0, CombatRules.criticalDamage(6.0), "criticalDamage(6) = 6 x 1.5 = 9");
        close(0.0, CombatRules.criticalDamage(-3.0), "negative criticalDamage clamps to 0");
        close(9.0, CombatRules.pelletDamageFor(WeaponType.PISTOL.getDamage(), 0.03),
                "Pistol critical direction deals 6 x 1.5 = 9");
        close(6.0, CombatRules.pelletDamageFor(WeaponType.PISTOL.getDamage(), 0.0),
                "Pistol non-critical direction deals base damage 6");
        close(9.0, CombatRules.pelletDamageFor(WeaponType.RIFLE.getDamage(), 0.03),
                "Rifle critical direction deals 6 x 1.5 = 9");
        close(6.75, CombatRules.pelletDamageFor(WeaponType.SHOTGUN.getDamage(), 0.03),
                "Shotgun critical pellet deals 4.5 x 1.5 = 6.75");
        close(4.5, CombatRules.pelletDamageFor(WeaponType.SHOTGUN.getDamage(), 0.0),
                "Shotgun non-critical pellet deals base damage 4.5");
        close(10.5, CombatRules.pelletDamageFor(WeaponType.DOUBLE_BARREL_SHOTGUN.getDamage(), 0.1),
                "DBSG critical pellet deals 7 x 1.5 = 10.5");
        close(7.5, CombatRules.pelletDamageFor(WeaponType.RAINBOW_RIFLE.getDamage(), 0.04),
                "Rainbow critical round deals 5 x 1.5 = 7.5");
        close(3.0, CombatRules.pelletDamageFor(WeaponType.FLAMETHROWER.getDamage(), 0.03),
                "Flamethrower critical jet deals 2 x 1.5 = 3");
        close(9.0, CombatRules.pelletDamageFor(WeaponType.PISTOL_ULTIMATE.getDamage(), 0.03),
                "Ultimate Pistol critical round deals 6 x 1.5 = 9");
        close(0.0, CombatRules.pelletDamageFor(-3.0, 0.5), "negative base damage clamps to 0");
        eq(15L, CombatRules.hitGold(WeaponType.PISTOL.getHitGold(), true, false),
                "Pistol crit gold at 0.03 aim is 10 x 1.5 = 15 (gold only)");
        eq(10L, CombatRules.hitGold(WeaponType.RIFLE.getHitGold(), true, false),
                "Rifle crit gold at 0.03 aim is 7 x 1.5 floored = 10");
        eq(12L, CombatRules.hitGold(WeaponType.SHOTGUN.getHitGold(), true, false),
                "Shotgun crit pellet gold at 0.03 aim is 8 x 1.5 = 12");

        // task-40 armor-bypass helpers: a critical hit bypasses its full x1.5
        // dealt damage; a normal hit bypasses nothing (flat armor applies).
        close(9.0, CombatRules.armorBypassDamage(9.0, true),
                "critical hit bypasses its full x1.5 damage 9");
        close(0.0, CombatRules.armorBypassDamage(9.0, false),
                "non-critical hit bypasses nothing (0)");
        close(0.0, CombatRules.armorBypassDamage(-5.0, true), "negative base bypass clamps to 0");
        close(6.75, CombatRules.pelletArmorBypassFor(4.5, 0.03),
                "Shotgun upward pellet (y 0.03) bypasses its x1.5 damage 6.75");
        close(0.0, CombatRules.pelletArmorBypassFor(4.5, 0.029),
                "Shotgun pellet just below threshold (y 0.029) bypasses 0");
        close(0.0, CombatRules.pelletArmorBypassFor(4.5, 0.0), "level pellet bypasses 0");
        close(9.0, CombatRules.pelletArmorBypassFor(6.0, 0.5), "Pistol upward hit bypasses 9");

        // task-39 legacy ARMOR modifier scaling helper (kept pure; since task-40
        // the runtime builds the flat 1.8 ARMOR modifier itself and no longer
        // calls this): armorMod * (base - clamp(bypass,0,base)) / base.
        // 10:42 examples: base 9, ARMOR -5 -> fully crit 0, bypass 4.5 -> -2.5.
        close(0.0, CombatRules.armorModifierAfterBypass(9.0, 9.0, -5.0),
                "fully critical hit: legacy ARMOR modifier shrinks to 0 -> full 9 damage");
        close(-2.5, CombatRules.armorModifierAfterBypass(9.0, 4.5, -5.0),
                "half critical (bypass 4.5 of 9): legacy ARMOR modifier shrinks to -2.5");
        close(-4.08, CombatRules.armorModifierAfterBypass(6.0, 0.0, -4.08),
                "non-critical hit: ARMOR modifier unchanged -4.08");
        close(-4.08, CombatRules.armorModifierAfterBypass(6.0, -1.0, -4.08),
                "negative bypass clamps to 0 -> ARMOR unchanged");
        close(0.0, CombatRules.armorModifierAfterBypass(6.0, 99.0, -4.08),
                "bypass above base clamps to base -> ARMOR 0");
        close(-4.08, CombatRules.armorModifierAfterBypass(0.0, 6.0, -4.08),
                "zero base leaves ARMOR modifier unchanged");
        close(-4.08, CombatRules.armorModifierAfterBypass(-2.0, 1.0, -4.08),
                "negative base leaves ARMOR modifier unchanged");
        close(0.0, CombatRules.armorModifierAfterBypass(9.0, 9.0, 0.0),
                "zero ARMOR modifier returned unchanged");
        close(2.5, CombatRules.armorModifierAfterBypass(6.0, 3.0, 2.5),
                "positive ARMOR modifier returned unchanged");

        // task-40 flat 1.8 armor (min(20, armor)/25: 4% per point, cap 80%)
        // with an armor-bypassing critical share (applyArmorWithBypass = bypass +
        // applyArmor(armor, damage - bypass)). Armor 8 -> 32%, 14 -> 56%,
        // 17 -> 68%: Pistol 6 normal -> 4.08 / 2.64 / 1.92; crit 9.0 -> 9.0.
        close(4.08, DamageReductionRules.applyArmorWithBypass(8.0, 6.0, 0.0, 0.0),
                "total armor 8 (innate 2 + leather 6), normal 6-damage hit -> 6 * 0.68 = 4.08");
        close(9.0, DamageReductionRules.applyArmorWithBypass(8.0, 9.0, 0.0, 9.0),
                "total armor 8, critical 9-damage hit -> full 9.0 (armor bypassed)");
        close(2.64, DamageReductionRules.applyArmorWithBypass(14.0, 6.0, 0.0, 0.0),
                "total armor 14 (chain), normal 6-damage hit -> 6 * 0.44 = 2.64");
        close(9.0, DamageReductionRules.applyArmorWithBypass(14.0, 9.0, 0.0, 9.0),
                "total armor 14, critical 9-damage hit -> full 9.0");
        close(1.92, DamageReductionRules.applyArmorWithBypass(17.0, 6.0, 0.0, 0.0),
                "total armor 17 (iron), normal 6-damage hit -> 6 * 0.32 = 1.92");
        close(9.0, DamageReductionRules.applyArmorWithBypass(17.0, 9.0, 0.0, 9.0),
                "total armor 17, critical 9-damage hit -> full 9.0");
        close(1.2, DamageReductionRules.applyArmorWithBypass(90.0, 6.0, 0.0, 0.0),
                "Mega Magma king armor 90, normal 6-damage hit -> 1.2 (80% reduction)");
        close(9.0, DamageReductionRules.applyArmorWithBypass(90.0, 9.0, 0.0, 9.0),
                "Mega Magma king armor 90, critical 9-damage hit -> full 9.0 (not 1.2/1.8)");
        close(5.04, DamageReductionRules.applyArmorWithBypass(8.0, 6.0, 0.0, 3.0),
                "mixed hit on armor 8 (bypass 3 of 6) -> 3 + 3 * 0.68 = 5.04");
        close(29.43, DamageReductionRules.applyArmorWithBypass(8.0, 33.75, 0.0, 20.25),
                "3 critical (6.75) + 3 normal (4.5) Shotgun pellets: 20.25 + 13.5 * 0.68 = 29.43");
        close(6.0, DamageReductionRules.applyArmorWithBypass(0.0, 6.0, 0.0, 6.0),
                "zero armor with critical bypass -> 6.0");
        close(0.0, DamageReductionRules.applyArmorWithBypass(90.0, 0.0, 0.0, 6.0),
                "zero damage stays zero even with a bypass share");
        close(6.0, DamageReductionRules.applyArmorWithBypass(90.0, 6.0, 0.0, 99.0),
                "bypass above damage clamps to damage -> 6.0");

        eq(10L, CombatRules.hitGold(10L, false, false), "noncrit Pistol gold stays 10");
        eq(15L, CombatRules.hitGold(10L, true, false), "crit Pistol gold 15");
        eq(10L, CombatRules.hitGold(7L, true, false), "crit Rifle gold 10 (7*1.5 floored)");
        eq(12L, CombatRules.hitGold(8L, true, false), "crit Shotgun pellet gold 12");
        eq(7L, CombatRules.hitGold(5L, true, false), "crit Rainbow hit gold 7 (5*1.5 floored)");
        eq(6L, CombatRules.hitGold(4L, true, false), "crit Flamethrower hit gold 6");
        eq(22L, CombatRules.hitGold(15L, true, false), "crit Zapper hit gold 22 (15*1.5 floored)");
        eq(18L, CombatRules.hitGold(10L, true, true), "Golden Bullets adds +3 on a crit");
        eq(10L, CombatRules.hitGold(10L, false, true), "Golden Bullets does nothing on a noncrit");
        eq(0L, CombatRules.hitGold(0L, true, false), "zero base stays zero on crit");

        boolean threw = false;
        try {
            CombatRules.hitGold(-1L, true, false);
        } catch (final IllegalArgumentException expected) {
            threw = true;
        }
        check(threw, "negative base hit gold is rejected");

        eq(400L, CombatRules.intervalMillis(500L, 80L), "500 ms at 80% -> 400");
        eq(160L, CombatRules.intervalMillis(200L, 80L), "200 ms at 80% -> 160");
        eq(0L, CombatRules.intervalMillis(0L, 80L), "zero interval stays zero");
        eq(0L, CombatRules.intervalMillis(100L, 0L), "0% interval -> zero");
    }

    private static void testQuickFireIntervals() {
        final GamePlayer p = new GamePlayer(id(1), "Quick");
        eq(500L, p.getFireIntervalMillis(WeaponType.PISTOL), "Pistol base interval 500");
        check(p.grantPerk(PerkType.QUICK_FIRE), "grant Quick Fire");
        eq(400L, p.getFireIntervalMillis(WeaponType.PISTOL), "Quick Fire Pistol 500 -> 400");
        eq(160L, p.getFireIntervalMillis(WeaponType.RIFLE), "Quick Fire Rifle 200 -> 160");
        eq(1120L, p.getFireIntervalMillis(WeaponType.SHOTGUN), "Quick Fire Shotgun 1400 -> 1120");
        eq(400L, p.getFireIntervalMillis(WeaponType.GOLD_DIGGER), "Quick Fire Gold Digger 500 -> 400");
        eq(200L, p.getFireIntervalMillis(WeaponType.GOLD_DIGGER_V), "Quick Fire Gold Digger V 250 -> 200");
        eq(160L, p.getFireIntervalMillis(WeaponType.RAINBOW_RIFLE_III), "Quick Fire Rainbow III 200 -> 160");
        eq(80L, p.getFireIntervalMillis(WeaponType.FLAMETHROWER), "Quick Fire Flamethrower 100 -> 80");
        eq(500L, p.getFireIntervalMillis(WeaponType.KNIFE), "Quick Fire does not change melee interval");
        eq(500L, p.getFireIntervalMillis(WeaponType.PUNCHER), "Quick Fire does not change Puncher interval");
        eq(0L, p.getFireIntervalMillis(null), "null type interval is 0");

        final WeaponState pistol = p.getWeapon(WeaponType.PISTOL);
        eq(WeaponState.FireResult.FIRED, pistol.tryFire(1_000L, p.getFireIntervalMillis(WeaponType.PISTOL)),
                "Pistol fires with Quick Fire interval");
        eq(1_400L, pistol.getNextFireAtMillis(), "Quick Fire next fire is now + 400, not + 500");
        eq(WeaponState.FireResult.COOLDOWN, pistol.tryFire(1_399L, 400L), "still in 400 ms cooldown");
        eq(WeaponState.FireResult.FIRED, pistol.tryFire(1_400L, 400L), "fires at 400 ms boundary");
    }

    private static void testHotbarLayout() {
        eq(0, HotbarLayout.MELEE_SLOT, "melee slot 1 -> index 0");
        eq(1, HotbarLayout.FIRST_GUN_SLOT, "first gun slot 2 -> index 1");
        eq(3, HotbarLayout.LAST_GUN_SLOT, "last gun slot 4 -> index 3");
        eq(4, HotbarLayout.SKILL_SLOT, "skill slot 5 -> index 4");
        eq(5, HotbarLayout.UNUSED_SLOT, "slot 6 -> index 5 unused");
        eq(6, HotbarLayout.FIRST_PERK_SLOT, "first perk slot 7 -> index 6");
        eq(8, HotbarLayout.LAST_PERK_SLOT, "last perk slot 9 -> index 8");
        check(HotbarLayout.isWeaponSlot(0) && HotbarLayout.isWeaponSlot(1)
                && HotbarLayout.isWeaponSlot(2) && HotbarLayout.isWeaponSlot(3), "0-3 are weapon slots");
        check(!HotbarLayout.isWeaponSlot(4) && !HotbarLayout.isWeaponSlot(5)
                && !HotbarLayout.isWeaponSlot(6), "4-6 are not weapon slots");
        check(HotbarLayout.isGunSlot(1) && HotbarLayout.isGunSlot(2) && HotbarLayout.isGunSlot(3),
                "indices 1-3 are gun slots");
        check(!HotbarLayout.isGunSlot(0) && !HotbarLayout.isGunSlot(4), "0/4 are not gun slots");
        check(HotbarLayout.isPerkSlot(6) && HotbarLayout.isPerkSlot(7) && HotbarLayout.isPerkSlot(8),
                "indices 6-8 are perk slots");
        check(!HotbarLayout.isPerkSlot(5) && !HotbarLayout.isPerkSlot(9), "5/9 are not perk slots");
    }

    private static void testWeaponCatalogUpgradeChains() {
        eq(27, WeaponType.values().length, "27 weapon forms");
        eq(10, WeaponFamily.values().length, "10 weapon families");
        final Set<String> ids = new HashSet<>();
        for (final WeaponType type : WeaponType.values()) {
            check(ids.add(type.getId()), "unique weapon id " + type.getId());
            eq(WeaponType.byId(type.getId()), type, "byId roundtrip " + type.getId());
            check(type.getUpgradeLevel() >= 0, "upgrade level is non-negative " + type.getId());
            if (type.isMelee()) {
                check(!type.isFirearm(), "melee is not firearm " + type.getId());
                check(type.isInfiniteAmmo(), "melee has infinite ammo " + type.getId());
                eq(0, type.getMagazineSize(), "melee has no magazine " + type.getId());
            }
            if (type.isUpgradable()) {
                eq(1500L, type.getUpgradeCost(), "upgrade cost 1500 for " + type.getId());
                final WeaponType next = type.nextUpgrade();
                check(next != null && next.getFamily() == type.getFamily(), "next upgrade same family " + type.getId());
                eq(type.getUpgradeLevel() + 1, next.getUpgradeLevel(), "upgrade depth increments " + type.getId());
            } else {
                eq(0L, type.getUpgradeCost(), "non-upgradable cost 0 " + type.getId());
                check(type.nextUpgrade() == null, "no next upgrade " + type.getId());
            }
        }
        final Map<WeaponFamily, Integer> expectedForms = new EnumMap<>(WeaponFamily.class);
        expectedForms.put(WeaponFamily.KNIFE, 1);
        expectedForms.put(WeaponFamily.PISTOL, 2);
        expectedForms.put(WeaponFamily.RIFLE, 2);
        expectedForms.put(WeaponFamily.SHOTGUN, 2);
        expectedForms.put(WeaponFamily.FLAMETHROWER, 2);
        expectedForms.put(WeaponFamily.GOLD_DIGGER, 6);
        expectedForms.put(WeaponFamily.PUNCHER, 2);
        expectedForms.put(WeaponFamily.ZAPPER, 2);
        expectedForms.put(WeaponFamily.RAINBOW_RIFLE, 4);
        expectedForms.put(WeaponFamily.DOUBLE_BARREL_SHOTGUN, 4);
        for (final Map.Entry<WeaponFamily, Integer> entry : expectedForms.entrySet()) {
            eq(entry.getValue().intValue(), WeaponType.formsOf(entry.getKey()).size(),
                    "form count " + entry.getKey().getId());
            eq(WeaponType.formsOf(entry.getKey()).get(0), entry.getKey().getBaseType(),
                    "base type is first form " + entry.getKey().getId());
            eq(WeaponType.baseOf(entry.getKey()), entry.getKey().getBaseType(),
                    "baseOf matches family " + entry.getKey().getId());
        }
        eq(WeaponFamily.GOLD_DIGGER.getBaseType(), WeaponType.GOLD_DIGGER, "Gold Digger family base");
        eq(WeaponType.GOLD_DIGGER_V, WeaponType.GOLD_DIGGER.nextUpgrade().nextUpgrade().nextUpgrade()
                .nextUpgrade().nextUpgrade(), "Gold Digger chain reaches V");
        check(WeaponType.GOLD_DIGGER_V.isMaxUpgrade(), "Gold Digger V is max");
        check(!WeaponType.GOLD_DIGGER_V.isUpgradable(), "Gold Digger V cannot upgrade");
        check(WeaponType.RAINBOW_RIFLE_III.isMaxUpgrade(), "Rainbow III is max");
        check(WeaponType.DOUBLE_BARREL_SHOTGUN_III.isMaxUpgrade(), "DBSG III is max");
        check(WeaponType.KNIFE.isMaxUpgrade() == false && !WeaponType.KNIFE.isUpgradable(),
                "Knife is simply non-upgradable");
        long gdTotal = 0L;
        for (WeaponType type = WeaponType.GOLD_DIGGER; type.isUpgradable(); type = type.nextUpgrade()) {
            gdTotal += type.getUpgradeCost();
        }
        eq(7500L, gdTotal, "Gold Digger I-V totals 7500 G");
        eq(ShotBehavior.PUNCHER, WeaponType.PUNCHER.getShotBehavior(), "Puncher behavior");
        eq(3, WeaponType.PUNCHER.getSpecialTargets(), "Puncher base 3 targets");
        eq(5, WeaponType.PUNCHER_UPGRADED.getSpecialTargets(), "Upgraded Puncher 5 targets");
        eq(5000L, WeaponType.PUNCHER.getSpecialCooldownMillis(), "Puncher base 5s special cooldown");
        eq(3000L, WeaponType.PUNCHER_UPGRADED.getSpecialCooldownMillis(), "Upgraded Puncher 3s special cooldown");
        eq(4, WeaponType.ZAPPER.getSpecialTargets(), "Zapper base 4 total targets");
        eq(5, WeaponType.ZAPPER_ULTIMATE.getSpecialTargets(), "Ultimate Zapper 5 total targets");
        eq(ShotBehavior.CHAIN_LIGHTNING, WeaponType.ZAPPER.getShotBehavior(), "Zapper chain behavior");
    }

    private static GameSession running(final GamePlayer... players) {
        final GameSession session = new GameSession("aa", players);
        check(session.markRunning(), "session becomes RUNNING");
        return session;
    }

    private static void testMultiShotAmmoModel() {
        eq(3, WeaponType.RAINBOW_RIFLE.getPellets(), "unawakened Rainbow fires the Wiki's 3-round burst");
        eq(ShotBehavior.MULTI_HITSCAN, WeaponType.RAINBOW_RIFLE.getShotBehavior(),
                "unawakened Rainbow uses burst hitscan");
        eq(3, WeaponType.RAINBOW_RIFLE.getAmmoPerTrigger(),
                "unawakened Rainbow burst delivers 3 projectiles (one round each at fire time)");
        eq(4, WeaponType.RAINBOW_RIFLE_I.getPellets(), "Rainbow I upgraded burst is 4 rounds");
        eq(4, WeaponType.RAINBOW_RIFLE_II.getPellets(), "Rainbow II upgraded burst is 4 rounds");
        eq(4, WeaponType.RAINBOW_RIFLE_III.getPellets(), "Rainbow III upgraded burst is 4 rounds");
        eq(ShotBehavior.MULTI_HITSCAN, WeaponType.RAINBOW_RIFLE_I.getShotBehavior(),
                "Rainbow I uses burst hitscan");
        eq(4, WeaponType.RAINBOW_RIFLE_I.getAmmoPerTrigger(), "Rainbow I burst delivers 4 projectiles");
        eq(4, WeaponType.RAINBOW_RIFLE_II.getAmmoPerTrigger(), "Rainbow II burst delivers 4 projectiles");
        eq(4, WeaponType.RAINBOW_RIFLE_III.getAmmoPerTrigger(), "Rainbow III burst delivers 4 projectiles");
        eq(2, WeaponType.PISTOL_ULTIMATE.getPellets(), "Ultimate Pistol fires 2 rounds");
        eq(2, WeaponType.PISTOL_ULTIMATE.getAmmoPerTrigger(), "Ultimate Pistol double shot delivers 2 projectiles");
        eq(1, WeaponType.SHOTGUN.getPellets() > 1 ? WeaponType.SHOTGUN.getAmmoPerTrigger() : -1,
                "Shotgun 10 pellets still cost one shell");

        final WeaponState ultPistol = new WeaponState(WeaponType.PISTOL_ULTIMATE);
        eq(14, ultPistol.getAmmoInMagazine(), "Ultimate Pistol starts 14");
        eq(WeaponState.FireResult.FIRED, ultPistol.tryFire(1_000L, 400L), "Ultimate Pistol fires");
        eq(13, ultPistol.getAmmoInMagazine(), "Ultimate Pistol first round consumed");
        // 2026-12-19: every projectile consumes one round at fire time, so the
        // follow-up round is taken individually rather than up front.
        eq(1, ultPistol.consumeAmmo(1), "Ultimate Pistol second projectile consumes one round");
        eq(12, ultPistol.getAmmoInMagazine(), "Ultimate Pistol double shot spent 2 rounds one by one");
        eq(WeaponState.FireResult.COOLDOWN, ultPistol.tryFire(1_399L, 400L),
                "Ultimate Pistol cooldown still applies to the trigger pull");
        eq(12, ultPistol.getAmmoInMagazine(), "COOLDOWN double shot consumes no ammo");

        final WeaponState rainbowBase = new WeaponState(WeaponType.RAINBOW_RIFLE);
        eq(30, rainbowBase.getAmmoInMagazine(), "Rainbow base starts 30");
        eq(WeaponState.FireResult.FIRED, rainbowBase.tryFire(0L, 250L), "Rainbow base 3-round burst fires");
        eq(1, rainbowBase.consumeAmmo(1), "Rainbow base follow-up 1 consumes one round");
        eq(1, rainbowBase.consumeAmmo(1), "Rainbow base follow-up 2 consumes one round");
        eq(27, rainbowBase.getAmmoInMagazine(), "Rainbow base 3-round burst costs 3 rounds");
        eq(27, rainbowBase.consumeAmmo(27), "Rainbow base can be drained to zero");
        eq(0, rainbowBase.getAmmoInMagazine(), "Rainbow base magazine never negative");

        final WeaponState rainbowIII = new WeaponState(WeaponType.RAINBOW_RIFLE_III);
        eq(42, rainbowIII.getAmmoInMagazine(), "Rainbow III starts 42");
        eq(WeaponState.FireResult.FIRED, rainbowIII.tryFire(0L, 200L), "Rainbow III burst fires");
        eq(1, rainbowIII.consumeAmmo(1), "Rainbow III follow-up 1 consumes one round");
        eq(1, rainbowIII.consumeAmmo(1), "Rainbow III follow-up 2 consumes one round");
        eq(1, rainbowIII.consumeAmmo(1), "Rainbow III follow-up 3 consumes one round");
        eq(38, rainbowIII.getAmmoInMagazine(), "Rainbow III 4-round burst costs 4 rounds");

        final WeaponState rainbowII = new WeaponState(WeaponType.RAINBOW_RIFLE_II);
        eq(39, rainbowII.getAmmoInMagazine(), "Rainbow II starts 39");
        eq(WeaponState.FireResult.FIRED, rainbowII.tryFire(0L, 200L), "Rainbow II burst fires");
        eq(1, rainbowII.consumeAmmo(1), "Rainbow II follow-up 1 consumes one round");
        eq(1, rainbowII.consumeAmmo(1), "Rainbow II follow-up 2 consumes one round");
        eq(1, rainbowII.consumeAmmo(1), "Rainbow II follow-up 3 consumes one round");
        eq(35, rainbowII.getAmmoInMagazine(), "Rainbow II 4-round burst costs 4 rounds");
        eq(32, rainbowII.consumeAmmo(32), "Rainbow II can be drained to three rounds");
        eq(WeaponState.FireResult.FIRED, rainbowII.tryFire(200L, 200L), "partial Rainbow II burst fires");
        eq(1, rainbowII.consumeAmmo(1), "partial Rainbow II follow-up 1 consumes its last extra round");
        eq(1, rainbowII.consumeAmmo(1), "partial Rainbow II follow-up 2 consumes the last round");
        eq(0, rainbowII.consumeAmmo(1), "partial Rainbow II stops the burst when the magazine is empty");
        eq(0, rainbowII.getAmmoInMagazine(), "partial Rainbow II never makes magazine negative");

        final WeaponState partial = new WeaponState(WeaponType.RAINBOW_RIFLE_I);
        eq(33, partial.consumeAmmo(33), "consumeAmmo can drain to three rounds");
        eq(3, partial.getAmmoInMagazine(), "Rainbow I left with 3 rounds");
        eq(WeaponState.FireResult.FIRED, partial.tryFire(0L, 200L), "partial burst still fires");
        eq(1, partial.consumeAmmo(1), "partial burst follow-up 1 consumes one round");
        eq(1, partial.consumeAmmo(1), "partial burst follow-up 2 consumes one round");
        eq(0, partial.consumeAmmo(1), "partial burst stops at the empty magazine");
        eq(0, partial.getAmmoInMagazine(), "partial burst never makes magazine negative");
        eq(0, partial.consumeAmmo(5), "no extra ammo consumed from an empty magazine");
        eq(0, new WeaponState(WeaponType.KNIFE).consumeAmmo(5), "infinite Knife ignores consumeAmmo");
        eq(0, new WeaponState(WeaponType.PISTOL).consumeAmmo(-1), "negative consumeAmmo is a no-op");
    }

    private static void testHeldFireCadence() {
        // A tick boundary that arrives just after the logical due time must not
        // restart the cooldown from the late tick, otherwise a 100/200 ms gun
        // would drift to 150/250 ms while held.
        eq(1_000L, HeldFireCadence.logicalFireTime(1_030L, 1_000L, 200L),
                "held shot 30 ms late keeps its logical due timestamp");
        eq(1_000L, HeldFireCadence.logicalFireTime(1_000L, 1_000L, 200L),
                "held shot exactly due uses the due timestamp");
        eq(1_200L, HeldFireCadence.logicalFireTime(1_200L, 1_000L, 200L),
                "held shot one full interval late restarts from now (no catch-up double)");
        eq(1_400L, HeldFireCadence.logicalFireTime(1_400L, 1_000L, 200L),
                "more than one interval overdue restarts from now (after reload)");
        eq(500L, HeldFireCadence.logicalFireTime(500L, Long.MIN_VALUE, 200L),
                "never-fired weapon starts from now");
        eq(500L, HeldFireCadence.logicalFireTime(500L, 700L, 200L),
                "future due time returns now instead of firing early");
        eq(1_030L, HeldFireCadence.logicalFireTime(1_030L, 1_000L, 0L),
                "zero interval never rewinds");

        // Simulate short-held auto fire on 50 ms ticks: 200 ms cadence must
        // yield 5 shots per second, not the 4/s that late tick restamping
        // would produce.
        final WeaponState rifle = new WeaponState(WeaponType.RAINBOW_RIFLE_I);
        long due = rifle.getNextFireAtMillis();
        long now = 17L;
        check(rifle.tryFire(now, 200L) == WeaponState.FireResult.FIRED, "held simulation starts with a click");
        eq(3, consumeOneByOne(rifle, 3), "held simulation pays Rainbow I's other three rounds one by one");
        due = rifle.getNextFireAtMillis();
        long first = now;
        int shots = 1;
        for (long tick = now + 50L; tick <= now + 1_000L; tick += 50L) {
            if (due > tick) {
                continue;
            }
            final long fireAt = HeldFireCadence.logicalFireTime(tick, due, 200L);
            if (rifle.tryFire(fireAt, 200L) == WeaponState.FireResult.FIRED) {
                shots++;
                eq(3, consumeOneByOne(rifle, 3), "each held burst pays its other three rounds one by one");
                due = rifle.getNextFireAtMillis();
            }
        }
        // Rainbow I has 36 rounds and pays 4 per burst: 9 bursts fit.
        // Over one second at 200 ms cadence: t=0, 200, 400, 600, 800, 1000 = 6.
        eq(6, shots, "held Rainbow I on 50 ms ticks fires at full 5/s cadence");
        eq(12, rifle.getAmmoInMagazine(), "six held Rainbow I bursts cost 24 rounds");
        eq(first + 1_200L, due, "logical cadence does not drift with tick boundaries");
    }

    /**
     * 2026-12-19 per-projectile ammo: a burst spends one round per projectile at
     * fire time, so simulations pop rounds individually instead of bulk-consuming
     * {@code ammoPerTrigger - 1}.
     */
    private static int consumeOneByOne(final WeaponState state, final int rounds) {
        int consumed = 0;
        for (int i = 0; i < rounds; i++) {
            if (state.consumeAmmo(1) != 1) {
                break;
            }
            consumed++;
        }
        return consumed;
    }

    /**
     * Gun swapping must work: the shoot cooldown is per weapon form, never a
     * single shared cooldown. Firing the Shotgun (1.4 s) must not block an
     * immediate Rifle/Pistol shot; each gun's own interval still applies to
     * that gun.
     */
    private static void testPerWeaponCooldownIndependence() {
        final GamePlayer p = new GamePlayer(id(30), "Swapper");
        final WeaponState pistol = p.getWeapon(WeaponType.PISTOL);
        final WeaponState rifle = p.getWeapon(WeaponType.RIFLE);
        final WeaponState shotgun = p.getWeapon(WeaponType.SHOTGUN);
        check(pistol != rifle && rifle != shotgun && pistol != shotgun,
                "base guns have distinct WeaponState instances");

        eq(WeaponState.FireResult.FIRED, shotgun.tryFire(10_000L, p.getFireIntervalMillis(WeaponType.SHOTGUN)),
                "Shotgun fires at t=10000");
        eq(WeaponState.FireResult.FIRED, rifle.tryFire(10_050L, p.getFireIntervalMillis(WeaponType.RIFLE)),
                "Rifle fires 50 ms after Shotgun (swap is not blocked by Shotgun's 1.4 s cooldown)");
        eq(WeaponState.FireResult.FIRED, pistol.tryFire(10_100L, p.getFireIntervalMillis(WeaponType.PISTOL)),
                "Pistol fires 100 ms after Shotgun (swap is not blocked)");
        eq(WeaponState.FireResult.COOLDOWN,
                shotgun.tryFire(10_500L, p.getFireIntervalMillis(WeaponType.SHOTGUN)),
                "Shotgun is still on its own 1.4 s cooldown");
        eq(WeaponState.FireResult.FIRED, rifle.tryFire(10_250L, p.getFireIntervalMillis(WeaponType.RIFLE)),
                "Rifle fires again after its own 200 ms interval");
        eq(WeaponState.FireResult.COOLDOWN,
                rifle.tryFire(10_400L, p.getFireIntervalMillis(WeaponType.RIFLE)),
                "Rifle is still cooling down 150 ms after its last shot");
        eq(WeaponState.FireResult.FIRED, shotgun.tryFire(11_400L, p.getFireIntervalMillis(WeaponType.SHOTGUN)),
                "Shotgun fires again at its own 1.4 s boundary");
        eq(WeaponState.FireResult.FIRED, pistol.tryFire(10_600L, p.getFireIntervalMillis(WeaponType.PISTOL)),
                "Pistol fires again after its own 500 ms interval");

        // Reloading one gun must not stop another gun from firing either.
        check(rifle.beginReload(11_500L), "Rifle starts reloading");
        eq(WeaponState.FireResult.FIRED, pistol.tryFire(11_500L, p.getFireIntervalMillis(WeaponType.PISTOL)),
                "Pistol fires while Rifle is reloading");
        eq(WeaponState.FireResult.RELOADING,
                rifle.tryFire(11_600L, p.getFireIntervalMillis(WeaponType.RIFLE)),
                "Rifle itself is reloading");
    }

    private static void testPureUpgradePurchases() {
        final GamePlayer a = new GamePlayer(id(20), "Upgrader");
        final GamePlayer b = new GamePlayer(id(21), "Bystander");
        final GameSession countdown = new GameSession("aa", a);
        eq(GameSession.UpgradeOutcome.NOT_RUNNING,
                countdown.tryUpgradeWeapon(a.getUuid(), WeaponType.PISTOL).outcome(),
                "upgrade refused in COUNTDOWN");
        eq(0L, a.getGold(), "refused upgrade charges nothing");

        final GameSession s = running(a, b);
        eq(GameSession.UpgradeOutcome.INVALID, s.tryUpgradeWeapon(a.getUuid(), null).outcome(),
                "null weapon is invalid");
        eq(GameSession.UpgradeOutcome.UNKNOWN_PLAYER, s.tryUpgradeWeapon(id(999), WeaponType.PISTOL).outcome(),
                "unknown player upgrade is refused");
        eq(GameSession.UpgradeOutcome.NOT_UPGRADABLE, s.tryUpgradeWeapon(a.getUuid(), WeaponType.KNIFE).outcome(),
                "Knife has no upgrade");
        eq(GameSession.UpgradeOutcome.INSUFFICIENT_GOLD,
                s.tryUpgradeWeapon(a.getUuid(), WeaponType.PISTOL).outcome(), "0 gold cannot upgrade");
        check(a.getWeapon(WeaponType.PISTOL_ULTIMATE).getType() == WeaponType.PISTOL_ULTIMATE,
                "failed upgrade does not lose later state");

        a.addGold(1500L);
        final GameSession.UpgradeResult pistol = s.tryUpgradeWeapon(a.getUuid(), WeaponType.PISTOL);
        eq(GameSession.UpgradeOutcome.UPGRADED, pistol.outcome(), "Pistol base upgrades");
        eq(WeaponType.PISTOL, pistol.previous(), "upgrade echoes previous form");
        eq(WeaponType.PISTOL_ULTIMATE, pistol.upgraded(), "Pistol -> Ultimate Pistol");
        eq(1500L, pistol.cost(), "upgrade costs 1500");
        eq(0L, a.getGold(), "upgrade deducts 1500");
        eq(0L, pistol.remainingGold(), "result remaining gold 0");
        eq(WeaponType.PISTOL_ULTIMATE, a.getWeapon(WeaponType.PISTOL_ULTIMATE).getType(),
                "player owns upgraded form state");
        eq(14L, a.getWeapon(WeaponType.PISTOL_ULTIMATE).getAmmoInMagazine(), "Ultimate Pistol starts 14/450");
        eq(450L, a.getWeapon(WeaponType.PISTOL_ULTIMATE).getReserveAmmo(), "Ultimate Pistol reserve 450");
        eq(10L, a.getWeapon(WeaponType.PISTOL).getAmmoInMagazine(), "old Pistol state untouched");
        eq(WeaponType.PISTOL, b.getPistol().getType(), "other player's pistol unchanged");
        eq(0L, b.getGold(), "other player not charged");

        final GameSession.UpgradeResult maxed = s.tryUpgradeWeapon(a.getUuid(), WeaponType.PISTOL_ULTIMATE);
        eq(GameSession.UpgradeOutcome.MAX_TIER, maxed.outcome(), "Ultimate Pistol is max tier");
        eq(0L, maxed.cost(), "max tier reports 0 cost");
        eq(0L, a.getGold(), "max tier refusal charges nothing");
        final GameSession.UpgradeResult broke = s.tryUpgradeWeapon(a.getUuid(), WeaponType.PISTOL);
        eq(GameSession.UpgradeOutcome.INSUFFICIENT_GOLD, broke.outcome(), "second Pistol upgrade needs gold");
        eq(1500L, broke.cost(), "insufficient result reports 1500");

        a.addGold(7500L);
        WeaponType current = WeaponType.GOLD_DIGGER;
        for (final WeaponType expected : List.of(WeaponType.GOLD_DIGGER_I, WeaponType.GOLD_DIGGER_II,
                WeaponType.GOLD_DIGGER_III, WeaponType.GOLD_DIGGER_IV, WeaponType.GOLD_DIGGER_V)) {
            final GameSession.UpgradeResult step = s.tryUpgradeWeapon(a.getUuid(), current);
            eq(GameSession.UpgradeOutcome.UPGRADED, step.outcome(), "Gold Digger step to " + expected.getId());
            eq(expected, step.upgraded(), "Gold Digger upgrade target " + expected.getId());
            current = expected;
        }
        eq(0L, a.getGold(), "Gold Digger I-V consumed exactly 7500 G");
        eq(GameSession.UpgradeOutcome.MAX_TIER,
                s.tryUpgradeWeapon(a.getUuid(), WeaponType.GOLD_DIGGER_V).outcome(),
                "Gold Digger V is max");
        check(a.getOwnedWeaponStates().stream().anyMatch(st -> st.getType() == WeaponType.GOLD_DIGGER_V),
                "owned states include Gold Digger V");
        eq(25L, a.getWeapon(WeaponType.GOLD_DIGGER_V).getAmmoInMagazine(), "GD V state 25/250");
        eq(250L, a.getWeapon(WeaponType.GOLD_DIGGER_V).getReserveAmmo(), "GD V reserve 250");
    }

    private static void testPuncherSpecialCooldown() {
        final GamePlayer p = new GamePlayer(id(30), "Punch");
        check(p.isSpecialReady(WeaponFamily.PUNCHER, 0L), "Puncher special ready initially");
        check(p.tryUseSpecial(WeaponFamily.PUNCHER, 1_000L, 5_000L), "first Puncher special accepted");
        check(!p.isSpecialReady(WeaponFamily.PUNCHER, 1_000L), "not ready immediately after use");
        eq(5_000L, p.getSpecialCooldownRemainingMillis(WeaponFamily.PUNCHER, 1_000L),
                "Puncher special remaining 5000 at use time");
        eq(1L, p.getSpecialCooldownRemainingMillis(WeaponFamily.PUNCHER, 5_999L),
                "Puncher special 1 ms before deadline");
        check(!p.tryUseSpecial(WeaponFamily.PUNCHER, 5_999L, 5_000L), "second Puncher special refused at 5999");
        check(p.isSpecialReady(WeaponFamily.PUNCHER, 6_000L), "Puncher special ready at deadline");
        check(p.tryUseSpecial(WeaponFamily.PUNCHER, 6_000L, 5_000L), "Puncher special accepted at deadline");
        eq(0L, p.getSpecialCooldownRemainingMillis(WeaponFamily.PUNCHER, 11_000L),
                "expired Puncher special remaining 0");
        check(p.isSpecialReady(WeaponFamily.ZAPPER, 1_000L), "other families have independent special cooldown");
        eq(0L, p.getSpecialCooldownRemainingMillis(null, 1_000L), "null family remaining 0");
        check(!p.tryUseSpecial(null, 1_000L, 5_000L), "null family special refused");
        check(!p.tryUseSpecial(WeaponFamily.PUNCHER, 20_000L, -1L), "negative cooldown refused");
        check(p.isSpecialReady(WeaponFamily.PUNCHER, 11_000L), "negative-cooldown refusal leaves ready state");
    }

    private static void testShotgunPelletLedger() {
        // 20 HP target, non-crit pellet 4.5 dmg / 8 G: the fifth pellet kills, so
        // only 5 of the 10 pellets land (40 G) and every later pellet is void.
        final ShotgunPelletLedger ledger = new ShotgunPelletLedger();
        final UUID target = id(101);
        for (int pellet = 1; pellet <= 5; pellet++) {
            check(ledger.recordHit(target, "Alien", 20.0, 4.5, 8L),
                    "pellet " + pellet + " lands on a 20 HP target");
        }
        eq(5, ledger.landedPellets(), "five pellets land before the 20 HP kill");
        eq(40L, ledger.totalGold(), "five landed pellets pay 5 x 8 = 40 G");
        eq(1, ledger.targets().size(), "one target recorded");
        check(ledger.targets().get(0).killed(), "20 HP target is killed by the fifth pellet");
        eq(5, ledger.targets().get(0).pelletsHit(), "target records five landed pellets");
        close(22.5, ledger.targets().get(0).damage(), "target takes 5 x 4.5 = 22.5 damage");
        for (int pellet = 6; pellet <= 10; pellet++) {
            check(!ledger.recordHit(target, "Alien", 20.0, 4.5, 8L),
                    "pellet " + pellet + " is void after the kill");
        }
        eq(40L, ledger.totalGold(), "void pellets add no gold");
        eq(5, ledger.landedPellets(), "void pellets are not counted as landed");

        // Critical pellet 6.75 dmg / 12 G on the same 20 HP target: the third
        // pellet kills, so only 3 land for 36 G.
        final ShotgunPelletLedger crit = new ShotgunPelletLedger();
        final UUID critTarget = id(102);
        check(crit.recordHit(critTarget, "Eye Hunter", 20.0, 6.75, 12L), "crit pellet 1 lands");
        check(crit.recordHit(critTarget, "Eye Hunter", 20.0, 6.75, 12L), "crit pellet 2 lands");
        check(crit.recordHit(critTarget, "Eye Hunter", 20.0, 6.75, 12L), "crit pellet 3 kills");
        check(!crit.recordHit(critTarget, "Eye Hunter", 20.0, 6.75, 12L), "crit pellet 4 is void");
        eq(36L, crit.totalGold(), "three crit pellets pay 3 x 12 = 36 G");
        eq(3, crit.landedPellets(), "three crit pellets land");
        check(crit.targets().get(0).killed(), "crit target is killed");

        // Two separate 20 HP targets each soak five pellets -> 10 landed, 80 G.
        final ShotgunPelletLedger multi = new ShotgunPelletLedger();
        final UUID a = id(103);
        final UUID b = id(104);
        for (int pellet = 0; pellet < 5; pellet++) {
            check(multi.recordHit(a, "Alien", 20.0, 4.5, 8L), "target A pellet " + pellet + " lands");
            check(multi.recordHit(b, "Space Grunt", 20.0, 4.5, 8L), "target B pellet " + pellet + " lands");
        }
        eq(10, multi.landedPellets(), "two targets soak ten pellets total");
        eq(80L, multi.totalGold(), "two targets pay 10 x 8 = 80 G");
        eq(2, multi.targets().size(), "two targets recorded");

        // Nothing hit -> no gold, empty ledger.
        final ShotgunPelletLedger empty = new ShotgunPelletLedger();
        check(empty.isEmpty(), "empty ledger reports empty");
        eq(0L, empty.totalGold(), "no hits pay no gold");
        eq(0, empty.landedPellets(), "no hits land no pellets");
        check(empty.targets().isEmpty(), "no hits record no targets");

        // A pellet on an already-dead (health <= 0) target is void from the start.
        final ShotgunPelletLedger dead = new ShotgunPelletLedger();
        check(!dead.recordHit(id(105), "Corpse", 0.0, 4.5, 8L),
                "zero-health target has no landing pellet");
        eq(0L, dead.totalGold(), "zero-health target pays nothing");
        check(dead.isEmpty(), "zero-health target is not recorded");
    }

    /**
     * 2026-12-19 Insta Kill gold (B1/B2): while Insta Kill is active every
     * zombie kill pays a flat base 50 G (scaled by the session multiplier,
     * e.g. 100 G under Double Gold) and the weapon's per-hit / per-pellet /
     * critical hit gold is suppressed (returns 0 and credits nothing). Outside
     * Insta Kill every existing hit-gold rule is unchanged.
     */
    private static void testInstaKillGold() {
        // --- Non-Insta-Kill baseline: per-hit gold behaves exactly as before. ---
        final GamePlayer p = new GamePlayer(id(201), "Rex");
        final GameSession s = running(p);
        s.beginRound(1, 5);
        eq(0L, p.getGold(), "fresh player starts at 0 gold");
        eq(10L, s.awardWeaponHitGold(p.getUuid(), WeaponType.PISTOL.getHitGold(), 1_000L),
                "without Insta Kill a Pistol hit still pays 10 G");
        eq(8L, s.awardWeaponHitGold(p.getUuid(), WeaponType.SHOTGUN.getHitGold(), 1_000L),
                "without Insta Kill a Shotgun pellet still pays 8 G");
        eq(7L, s.awardWeaponHitGold(p.getUuid(), WeaponType.RIFLE.getHitGold(), 1_000L),
                "without Insta Kill a Rifle hit still pays 7 G");
        eq(25L, p.getGold(), "regular hit gold credited one hit at a time");
        eq(0L, s.awardInstaKillKillGold(p.getUuid(), 1_000L),
                "Insta Kill kill reward refused while the power-up is inactive");
        eq(25L, p.getGold(), "inactive kill reward credits nothing");

        // --- Insta Kill active (t=2000, deadline t=12000). ---
        eq(GameSession.PowerUpOutcome.ACTIVATED,
                s.activatePowerUp(PowerUpType.INSTA_KILL, 2_000L).outcome(),
                "activate Insta Kill at t=2000");
        eq(0L, s.awardWeaponHitGold(p.getUuid(), WeaponType.PISTOL.getHitGold(), 2_000L),
                "Insta Kill active: Pistol per-hit gold returns 0");
        eq(0L, s.awardWeaponHitGold(p.getUuid(), WeaponType.SHOTGUN.getHitGold(), 2_000L),
                "Insta Kill active: Shotgun per-pellet gold returns 0");
        eq(0L, s.awardWeaponHitGold(p.getUuid(), WeaponType.RIFLE.getHitGold(), 2_000L),
                "Insta Kill active: Rifle per-hit gold returns 0");
        eq(0L, s.awardWeaponHitGold(p.getUuid(), CombatRules.hitGold(10L, true, false), 2_000L),
                "Insta Kill active: a critical hit's 15 G hit gold also returns 0");
        eq(25L, p.getGold(), "suppressed hit gold credits nothing");
        eq(50L, s.awardInstaKillKillGold(p.getUuid(), 2_000L),
                "Insta Kill active: one kill pays 50 G");
        eq(75L, p.getGold(), "flat kill reward credited");
        eq(0L, s.awardWeaponHitGold(p.getUuid(), 10L, 11_999L),
                "Insta Kill active: per-hit gold still suppressed 1 ms before the deadline");
        eq(50L, s.awardInstaKillKillGold(p.getUuid(), 11_999L),
                "Insta Kill active: kill reward still 50 G 1 ms before the deadline");
        eq(125L, p.getGold(), "second kill reward credited");
        eq(0L, s.awardInstaKillKillGold(p.getUuid(), 12_000L),
                "Insta Kill deadline: kill reward refused at t=12000");
        eq(10L, s.awardWeaponHitGold(p.getUuid(), 10L, 12_000L),
                "Insta Kill deadline: per-hit gold resumes at t=12000");
        eq(135L, p.getGold(), "regular hit gold credited after Insta Kill expires");
        eq(5, s.getRemainingZombies(), "hit / kill gold awards never change remaining zombies");
        eq(0, p.getKills(), "gold awards never change the kill counter");

        // --- Double Gold (t=1000, deadline t=31000) + Insta Kill (deadline t=11000). ---
        final GamePlayer d = new GamePlayer(id(202), "Dot");
        final GameSession ds = running(d);
        ds.beginRound(1, 5);
        eq(0L, ds.awardInstaKillKillGold(d.getUuid(), 1_000L),
                "Double Gold without Insta Kill pays no Insta Kill kill reward");
        eq(GameSession.PowerUpOutcome.ACTIVATED,
                ds.activatePowerUp(PowerUpType.DOUBLE_GOLD, 1_000L).outcome(), "activate Double Gold");
        eq(GameSession.PowerUpOutcome.ACTIVATED,
                ds.activatePowerUp(PowerUpType.INSTA_KILL, 1_000L).outcome(),
                "activate Insta Kill alongside Double Gold");
        eq(200L, ds.getGoldMultiplierPercent(1_000L), "Double Gold gives a 200% effective multiplier");
        eq(0L, ds.awardWeaponHitGold(d.getUuid(), 10L, 1_000L),
                "Insta Kill + Double Gold: per-hit gold is still suppressed (returns 0)");
        eq(100L, ds.awardInstaKillKillGold(d.getUuid(), 1_000L),
                "Double Gold doubles the Insta Kill kill reward to 100 G");
        eq(100L, d.getGold(), "doubled kill reward credited");
        eq(0L, ds.awardInstaKillKillGold(d.getUuid(), 11_000L),
                "Insta Kill expiry at t=11000 refuses the kill reward even with Double Gold still active");
        eq(20L, ds.awardWeaponHitGold(d.getUuid(), 10L, 11_000L),
                "after Insta Kill expires Double Gold still doubles regular hit gold to 20 G");
        eq(120L, d.getGold(), "regular doubled hit gold credited after Insta Kill expires");
        ds.activatePowerUp(PowerUpType.INSTA_KILL, 25_000L);
        eq(100L, ds.awardInstaKillKillGold(d.getUuid(), 30_999L),
                "re-activated Insta Kill: Double Gold pays 100 G per kill");
        eq(50L, ds.awardInstaKillKillGold(d.getUuid(), 31_000L),
                "after Double Gold expires at t=31000 the Insta Kill kill reward is 50 G again");

        // --- Refusals: unknown / null player and non-RUNNING phases pay nothing. ---
        eq(0L, s.awardInstaKillKillGold(id(999), 2_000L),
                "unknown player receives no Insta Kill kill reward");
        eq(0L, s.awardInstaKillKillGold(null, 2_000L),
                "null player receives no Insta Kill kill reward");
        eq(0L, s.awardWeaponHitGold(null, 10L, 2_000L),
                "null player receives no hit gold under Insta Kill");
        final GamePlayer c = new GamePlayer(id(203), "Cal");
        final GameSession countdown = new GameSession("aa", c);
        eq(0L, countdown.awardInstaKillKillGold(c.getUuid(), 0L),
                "COUNTDOWN refuses the Insta Kill kill reward");
        eq(0L, countdown.awardWeaponHitGold(c.getUuid(), 10L, 0L),
                "COUNTDOWN refuses hit gold as before");

        final GamePlayer o = new GamePlayer(id(204), "Ode");
        final GameSession over = running(o);
        over.beginRound(1, 2);
        over.activatePowerUp(PowerUpType.INSTA_KILL, 1_000L); // deadline t=11000
        check(over.markGameOver(true), "session moves to GAME_OVER");
        eq(0L, over.awardInstaKillKillGold(o.getUuid(), 2_000L),
                "GAME_OVER refuses the Insta Kill kill reward even before the power-up deadline");
        eq(0L, over.awardWeaponHitGold(o.getUuid(), 10L, 2_000L),
                "GAME_OVER refuses hit gold as before");
        eq(0L, o.getGold(), "refused awards credit nothing");
    }

    /**
     * 2026-12-20 screenshots: Lightning Rod cast gold (+50 per successful
     * cast, Double Gold -> 100, NOT suppressed by Insta Kill), the
     * source-tagged gold chat text, the Lightning Rod strike lines (including
     * the Worm short name), the empty-ammo chat hint, the generic
     * insufficient-gold line and the Ultimate Machine target text (DBSG ->
     * Ultimate I/II/III).
     */
    private static void testSkillGoldAndFeedbackText() {
        // --- awardSkillGold: once per successful cast, multiplier-aware. ---
        final GamePlayer p = new GamePlayer(id(301), "Rod");
        final GameSession s = running(p);
        s.beginRound(1, 4);
        eq(50L, GameSession.LIGHTNING_ROD_SKILL_GOLD, "Lightning Rod cast base gold is 50");
        eq(0L, p.getGold(), "fresh caster starts at 0 gold");
        eq(50L, s.awardSkillGold(p.getUuid(), GameSession.LIGHTNING_ROD_SKILL_GOLD, 1_000L),
                "one Lightning Rod cast pays 50 G");
        eq(50L, p.getGold(), "Lightning Rod cast gold credited to the balance");
        eq(0L, s.awardSkillGold(p.getUuid(), -1L, 1_000L), "negative skill gold is refused");
        eq(0L, s.awardSkillGold(id(999), 50L, 1_000L), "unknown player earns no skill gold");
        eq(0L, s.awardSkillGold(null, 50L, 1_000L), "null player earns no skill gold");
        eq(50L, s.awardSkillGold(p.getUuid(), GameSession.LIGHTNING_ROD_SKILL_GOLD, 1_000L),
                "a second cast pays its own 50 G (once per cast)");
        eq(100L, p.getGold(), "two casts credited 100 G in total");
        eq(0L, s.awardSkillGold(p.getUuid(), 0L, 1_000L), "zero base skill gold pays 0");
        eq(4, s.getRemainingZombies(), "skill gold does not change remaining zombies");
        eq(0, p.getKills(), "skill gold does not change the kill counter");

        // Double Gold doubles the cast reward; Insta Kill must NOT suppress it.
        final GamePlayer d = new GamePlayer(id(302), "Bolt");
        final GameSession ds = running(d);
        ds.beginRound(1, 4);
        ds.activatePowerUp(PowerUpType.DOUBLE_GOLD, 1_000L); // deadline t=31000
        ds.activatePowerUp(PowerUpType.INSTA_KILL, 1_000L);  // deadline t=11000
        eq(100L, ds.awardSkillGold(d.getUuid(), GameSession.LIGHTNING_ROD_SKILL_GOLD, 1_000L),
                "Double Gold doubles the Lightning Rod cast reward to 100 G");
        eq(0L, ds.awardWeaponHitGold(d.getUuid(), 10L, 1_000L),
                "Insta Kill still suppresses weapon hit gold (skill gold is separate)");
        eq(100L, d.getGold(), "Insta Kill does not suppress the cast's own +50");
        eq(50L, ds.awardSkillGold(d.getUuid(), GameSession.LIGHTNING_ROD_SKILL_GOLD, 31_000L),
                "after Double Gold expires the cast reward is 50 G again");
        eq(150L, d.getGold(), "post-expiry cast reward credited");

        // Non-RUNNING phases refuse skill gold like every other gold award.
        final GamePlayer c = new GamePlayer(id(303), "Idle");
        final GameSession countdown = new GameSession("aa", c);
        eq(0L, countdown.awardSkillGold(c.getUuid(), GameSession.LIGHTNING_ROD_SKILL_GOLD, 0L),
                "COUNTDOWN refuses skill gold");
        eq(0L, c.getGold(), "refused skill gold credits nothing");

        // --- Gold chat text: sourceTag overload and unchanged two-arg form. ---
        eq("+50 Gold (Lightning Rod)",
                GameFeedbackText.goldLine(50L, false, GameFeedbackText.LIGHTNING_ROD_SOURCE),
                "Lightning Rod gold line text");
        eq("+100 Gold (Lightning Rod)",
                GameFeedbackText.goldLine(100L, false, GameFeedbackText.LIGHTNING_ROD_SOURCE),
                "Double Gold Lightning Rod gold line text");
        eq("+8 Gold", GameFeedbackText.goldLine(8L, false), "plain gold line unchanged");
        eq("+12 Gold (Critical Hit)", GameFeedbackText.goldLine(12L, true),
                "critical gold line unchanged");
        eq("+12 Gold (Critical Hit)", GameFeedbackText.goldLine(12L, true, null),
                "null source tag adds nothing");
        eq("+12 Gold (Critical Hit)", GameFeedbackText.goldLine(12L, true, "  "),
                "blank source tag adds nothing");
        eq("+50 Gold (Lightning Rod)", GameFeedbackText.goldLine(50L, false, "Lightning Rod"),
                "source-tagged line carries no running balance");
        eq("+12 Gold (Critical Hit) (Lightning Rod)",
                GameFeedbackText.goldLine(12L, true, "Lightning Rod"),
                "critical tag precedes an optional source tag");

        // --- Lightning Rod strike lines + Worm short name. ---
        eq("You struck 2 enemies with your Lightning Rod Skill!",
                GameFeedbackText.lightningRodStrikeLine(2, "Worm"), "two struck enemies plural line");
        eq("You struck 5 enemies with your Lightning Rod Skill!",
                GameFeedbackText.lightningRodStrikeLine(5, "Alien"), "five struck enemies plural line");
        eq("You struck Worm with your Lightning Rod Skill!",
                GameFeedbackText.lightningRodStrikeLine(1, "Worm"), "single-target line uses the struck name");
        eq("Worm", GameFeedbackText.lightningRodTargetName(ZombieKind.WORM_ZOMBIE, "fallback"),
                "Worm Zombie is shown as Worm in the single-target line");
        eq(ZombieKind.EARTHWORM.displayName(),
                GameFeedbackText.lightningRodTargetName(ZombieKind.EARTHWORM, "fallback"),
                "other kinds keep their display name");
        eq("EntityName", GameFeedbackText.lightningRodTargetName(null, "EntityName"),
                "unknown kind falls back to the entity name");
        eq(GameFeedbackText.UNKNOWN_TARGET_NAME, GameFeedbackText.lightningRodTargetName(null, null),
                "missing name falls back to Zombie");

        // --- Empty-ammo chat hint. ---
        eq("This weapon is out of ammo! You can refill ammo at the place that you purchased the weapon, "
                        + "with the Max Ammo Power Up, or at the Refill Ammo wall shop.",
                GameFeedbackText.OUT_OF_AMMO_FULL, "empty-ammo chat line text");
        check(GameFeedbackText.OUT_OF_AMMO_FULL.contains("Max Ammo Power Up"),
                "Max Ammo Power Up stays in one phrase");
        check(GameFeedbackText.OUT_OF_AMMO_FULL.endsWith("Refill Ammo wall shop."),
                "empty-ammo line ends with the wall shop phrase");

        // --- Generic insufficient-gold line. ---
        eq("You don't have enough Gold!", GameFeedbackText.NOT_ENOUGH_GOLD, "generic insufficient-gold line");

        // --- Purchase / refill / armor success lines (C1/C2/C3). ---
        eq("You purchased Rifle!", GameFeedbackText.weaponPurchaseLine("Rifle"),
                "weapon shop purchase line has no price or balance");
        eq("You purchased Ultimate Rifle!", GameFeedbackText.weaponPurchaseLine("Ultimate Rifle"),
                "weapon purchase line uses the bought form's name");
        eq("You refilled your Rifle!", GameFeedbackText.ammoRefillLine("Rifle"),
                "generic ammo refill line uses the held weapon name");
        eq("You refilled your Double Barrel Shotgun II!",
                GameFeedbackText.ammoRefillLine("Double Barrel Shotgun II"),
                "ammo refill line keeps the held form's exact name");
        eq("You purchased Leather Armor!",
                GameFeedbackText.armorPurchaseLine(ArmorTier.LEATHER_SET.purchaseDisplayName()),
                "leather armor purchase line reads Leather Armor");
        eq("You purchased Gold Armor!",
                GameFeedbackText.armorPurchaseLine(ArmorTier.GOLD_SET.purchaseDisplayName()),
                "gold armor purchase line reads Gold Armor");
        eq("You purchased Iron Armor!",
                GameFeedbackText.armorPurchaseLine(ArmorTier.IRON_SET.purchaseDisplayName()),
                "iron armor purchase line reads Iron Armor");
        eq("You purchased Diamond Boots!",
                GameFeedbackText.armorPurchaseLine(ArmorTier.DIAMOND_BOOTS.purchaseDisplayName()),
                "diamond boots purchase line keeps the piece name");
        eq("You purchased Diamond Helmet!",
                GameFeedbackText.armorPurchaseLine(ArmorTier.DIAMOND_HELMET.purchaseDisplayName()),
                "diamond helmet purchase line keeps the piece name");
        eq("You purchased Diamond Leggings!",
                GameFeedbackText.armorPurchaseLine(ArmorTier.DIAMOND_LEGGINGS.purchaseDisplayName()),
                "diamond leggings purchase line keeps the piece name");
        eq("You purchased Diamond Chestplate!",
                GameFeedbackText.armorPurchaseLine(ArmorTier.DIAMOND_CHESTPLATE.purchaseDisplayName()),
                "diamond chestplate purchase line keeps the piece name");
        eq("Leather Set", ArmorTier.LEATHER_SET.getDisplayName(),
                "armor hologram display name stays Leather Set");

        // --- Ultimate Machine target text. ---
        // 2026-12-20 final rule (C6): the Double Barrel Shotgun is a genuine
        // multi-tier chain, so its I/II/III forms read "Ultimate I/II/III".
        eq("Ultimate I", GameFeedbackText.ultimateUpgradeTarget(WeaponType.DOUBLE_BARREL_SHOTGUN_I),
                "DBSG base -> Ultimate I");
        eq("Ultimate II", GameFeedbackText.ultimateUpgradeTarget(WeaponType.DOUBLE_BARREL_SHOTGUN_II),
                "DBSG I -> Ultimate II");
        eq("Ultimate III", GameFeedbackText.ultimateUpgradeTarget(WeaponType.DOUBLE_BARREL_SHOTGUN_III),
                "DBSG II -> Ultimate III");
        eq("You have upgraded your Double Barrel Shotgun to Ultimate I!",
                GameFeedbackText.ultimateUpgradeLine(WeaponType.DOUBLE_BARREL_SHOTGUN,
                        WeaponType.DOUBLE_BARREL_SHOTGUN_I),
                "DBSG upgrade line reads Ultimate I");
        check(GameFeedbackText.ultimateUpgradeLine(WeaponType.DOUBLE_BARREL_SHOTGUN,
                        WeaponType.DOUBLE_BARREL_SHOTGUN_I).contains("Ultimate I"),
                "DBSG upgrade line contains 'Ultimate I'");
        eq("You have upgraded your Double Barrel Shotgun I to Ultimate II!",
                GameFeedbackText.ultimateUpgradeLine(WeaponType.DOUBLE_BARREL_SHOTGUN_I,
                        WeaponType.DOUBLE_BARREL_SHOTGUN_II),
                "DBSG I -> Ultimate II full line");
        eq("You have upgraded your Double Barrel Shotgun II to Ultimate III!",
                GameFeedbackText.ultimateUpgradeLine(WeaponType.DOUBLE_BARREL_SHOTGUN_II,
                        WeaponType.DOUBLE_BARREL_SHOTGUN_III),
                "DBSG II -> Ultimate III full line");
        for (final WeaponType single : List.of(WeaponType.PISTOL_ULTIMATE, WeaponType.RIFLE_ULTIMATE,
                WeaponType.SHOTGUN_ULTIMATE, WeaponType.FLAMETHROWER_ULTIMATE, WeaponType.ZAPPER_ULTIMATE)) {
            eq("Ultimate", GameFeedbackText.ultimateUpgradeTarget(single),
                    "single-form Ultimate family reads plain Ultimate: " + single.getId());
        }
        eq("You have upgraded your Pistol to Ultimate!",
                GameFeedbackText.ultimateUpgradeLine(WeaponType.PISTOL, WeaponType.PISTOL_ULTIMATE),
                "Pistol -> Ultimate line unchanged");
        eq("Gold Digger I", GameFeedbackText.ultimateUpgradeTarget(WeaponType.GOLD_DIGGER_I),
                "Gold Digger keeps its upgraded display name");
        eq("Rainbow Rifle I", GameFeedbackText.ultimateUpgradeTarget(WeaponType.RAINBOW_RIFLE_I),
                "Rainbow Rifle keeps its upgraded display name");
        eq("Upgraded Puncher", GameFeedbackText.ultimateUpgradeTarget(WeaponType.PUNCHER_UPGRADED),
                "Puncher keeps its upgraded display name");

        // --- Weapon tooltip decimal / suffix consistency (2026-12-20 11:0x). ---
        // Fire Rate always keeps two decimals (original capture 0.50s / 0.20s /
        // 1.40s); Reload keeps one (1.5s); the stat block never appends "(2)".
        final java.util.List<String> rifleStats =
                io.github.zombiesaa.weapon.WeaponDescriptions.statLines(WeaponType.RIFLE);
        final java.util.List<String> shotgunStats =
                io.github.zombiesaa.weapon.WeaponDescriptions.statLines(WeaponType.SHOTGUN);
        check(rifleStats.contains("▪ Fire Rate: 0.20s"), "Rifle fire rate keeps two decimals");
        check(rifleStats.contains("▪ Reload: 1.5s"), "Rifle reload line is plain 1.5s");
        check(!rifleStats.contains("▪ Reload: 1.5s (2)"), "Rifle reload line has no stray '(2)' suffix");
        check(shotgunStats.contains("▪ Fire Rate: 1.40s"), "Shotgun fire rate keeps two decimals");
        check(shotgunStats.contains("▪ Reload: 1.5s"), "Shotgun reload line is plain 1.5s");
    }

    /**
     * Gap G-06 (Insta Kill immunity) + G-07 (Mega Magma real armor reduction):
     * pure rules only. Source for G-06: 护甲Perk与怪物Boss表 line 66 "对
     * Ghast/Giants/Boss 无效". G-07 / task-40: the original flat Minecraft-1.8
     * armor rule {@code min(20, max(0, armor)) / 25} — 1 armor point = 4%, cap
     * 80%, independent of damage/toughness (user 2026-12-20 10:16).
     */
    private static void testInstaKillImmunityAndArmorReduction() {
        // ---- G-06: Insta Kill immunity (Ghast / every Giant / Bosses) ----
        final ZombieKind[] immune = {
                ZombieKind.GHAST,
                ZombieKind.GIANT, ZombieKind.GIANT_IRON, ZombieKind.GIANT_DIAMOND, ZombieKind.RAINBOW_GIANT,
                ZombieKind.MEGA_BLOB, ZombieKind.MEGA_MAGMA, ZombieKind.WORLD_ENDER};
        for (final ZombieKind kind : immune) {
            check(InstaKillRules.isImmune(kind), kind.id() + " is immune to Insta Kill (Ghast/Giants/Boss)");
            check(InstaKillRules.keepsNormalHitGoldUnderInstaKill(kind),
                    kind.id() + " keeps its normal hit gold while Insta Kill is active");
        }
        eq(immune.length, InstaKillRules.immuneKinds().size(), "exactly 8 Insta-Kill-immune kinds");
        // Ordinary zombies (and the [remake] unlisted elites) stay one-shot-able.
        final ZombieKind[] ordinary = {
                ZombieKind.ALIEN, ZombieKind.EYE_HUNTER, ZombieKind.PIG_ZOMBIE, ZombieKind.SPACE_GRUNT,
                ZombieKind.WORM_ZOMBIE, ZombieKind.EARTHWORM, ZombieKind.BLOB, ZombieKind.MAGMA_BLOB,
                ZombieKind.SENTINEL, ZombieKind.CLOWN, ZombieKind.RAINBOW_ZOMBIE, ZombieKind.IRON_GOLEM,
                ZombieKind.THE_OLD_ONE, ZombieKind.MINI_SPACE_BLASTER, ZombieKind.CHARGED_CREEPER,
                ZombieKind.ZOMBIE_WOLF, ZombieKind.BLAZE, ZombieKind.FIRE_LORD, ZombieKind.MOLTEN_ZOMBIE,
                ZombieKind.DA_BOMB, ZombieKind.GUARDIAN_ZOMBIE, ZombieKind.CHAGLUGLU,
                ZombieKind.SPACE_BLASTER};
        for (final ZombieKind kind : ordinary) {
            check(!InstaKillRules.isImmune(kind), kind.id() + " is NOT immune to Insta Kill");
            check(!InstaKillRules.keepsNormalHitGoldUnderInstaKill(kind),
                    kind.id() + " pays the Insta Kill per-kill reward instead of hit gold");
        }
        check(!InstaKillRules.isImmune(null), "null kind is not immune");
        int immuneCount = 0;
        for (final ZombieKind kind : ZombieKind.values()) {
            if (InstaKillRules.isImmune(kind)) {
                immuneCount++;
            }
        }
        eq(immune.length, immuneCount, "the immune set is exactly the 8 enumerated kinds");
        eq(ZombieKind.values().length - immune.length, ordinary.length,
                "every other ZombieKind is ordinary (no missing kind)");

        // ---- G-07: Mega Magma armor values & flat 1.8 armor formula (task-40) ----
        eq(90.0, DamageReductionRules.megaMagmaArmor(23), "Mega Magma king (Size 23) has 90 armor");
        eq(90.0, DamageReductionRules.megaMagmaArmor(30), "any size >= 23 uses the king's 90 armor");
        eq(48.0, DamageReductionRules.megaMagmaArmor(15), "Size 15 child has (15+1)*3 = 48 armor");
        eq(36.0, DamageReductionRules.megaMagmaArmor(11), "Size 11 child has 36 armor");
        eq(24.0, DamageReductionRules.megaMagmaArmor(7), "Size 7 child has 24 armor");
        eq(12.0, DamageReductionRules.megaMagmaArmor(3), "Size 3 child has 12 armor");
        eq(6.0, DamageReductionRules.megaMagmaArmor(1), "Size 1 child has 6 armor");
        eq(3.0, DamageReductionRules.megaMagmaArmor(0), "Size 0 child has 3 armor");

        // 2026-12-20 10:16 task-40: flat 1.8 rule — 1 armor point = 4%, cap
        // 80%: factor = min(20, max(0, armor)) / 25, independent of damage and
        // toughness (the old damage/toughness parameters are kept and ignored).
        // Player tiers: leather 7 -> 28%, gold 11 -> 44%, chain 12 -> 48%,
        // iron 15 -> 60%, diamond 20 -> 80%; AA ladder boots 16 -> 64%,
        // helmet 17 -> 68%, leggings 18 -> 72%, chestplate 20 -> 80%.
        close(0.28, DamageReductionRules.armorReductionFactor(7.0, 6.0, 0.0), "player leather 7 armor -> 28%");
        close(0.44, DamageReductionRules.armorReductionFactor(11.0, 6.0, 0.0), "player gold 11 armor -> 44%");
        close(0.48, DamageReductionRules.armorReductionFactor(12.0, 6.0, 0.0), "player chain 12 armor -> 48%");
        close(0.60, DamageReductionRules.armorReductionFactor(15.0, 6.0, 0.0), "player iron 15 armor -> 60%");
        close(0.80, DamageReductionRules.armorReductionFactor(20.0, 6.0, 0.0), "player diamond 20 armor -> 80%");
        close(0.64, DamageReductionRules.armorReductionFactor(16.0, 10.0, 0.0), "AA boots 16 armor -> 64%");
        close(0.68, DamageReductionRules.armorReductionFactor(17.0, 10.0, 0.0), "AA helmet 17 armor -> 68%");
        close(0.72, DamageReductionRules.armorReductionFactor(18.0, 10.0, 0.0), "AA leggings 18 armor -> 72%");
        close(0.80, DamageReductionRules.armorReductionFactor(20.0, 10.0, 0.0), "diamond chestplate 20 armor -> 80%");
        // Zombies: innate 2 + equipment armor (leather 6 -> 8, chain 12 -> 14,
        // iron 15 -> 17): a 6-damage Pistol body hit -> 4.08 / 2.64 / 1.92.
        close(0.32, DamageReductionRules.armorReductionFactor(8.0, 6.0, 0.0), "zombie leather 8 armor -> 32%");
        close(4.08, DamageReductionRules.applyArmor(8.0, 6.0, 0.0), "zombie leather 8 armor, 6 dmg -> 4.08");
        close(0.56, DamageReductionRules.armorReductionFactor(14.0, 6.0, 0.0), "zombie chain 14 armor -> 56%");
        close(2.64, DamageReductionRules.applyArmor(14.0, 6.0, 0.0), "zombie chain 14 armor, 6 dmg -> 2.64");
        close(0.68, DamageReductionRules.armorReductionFactor(17.0, 6.0, 0.0), "zombie iron 17 armor -> 68%");
        close(1.92, DamageReductionRules.applyArmor(17.0, 6.0, 0.0), "zombie iron 17 armor, 6 dmg -> 1.92");
        close(1.2, DamageReductionRules.applyArmor(20.0, 6.0, 0.0), "armor 20, 6 dmg -> 1.2");
        // Flat: damage and toughness never change the factor (no attenuation).
        close(0.8, DamageReductionRules.armorReductionFactor(90.0, 6.0, 0.0), "armor 90 at 6 damage -> capped 80%");
        close(0.8, DamageReductionRules.armorReductionFactor(90.0, 10.0, 0.0), "armor 90 at 10 damage -> still 80%");
        close(20.0, DamageReductionRules.effectiveArmor(90.0, 6.0, 0.0), "armor 90 is capped at 20 effective armor points");
        close(20.0, DamageReductionRules.effectiveArmor(90.0, 1000.0, 8.0),
                "flat: effective armor ignores damage/toughness (still 20)");
        close(1.2, DamageReductionRules.megaMagmaDamageAfterArmor(23, 6.0, 0.0),
                "Mega Magma king takes 6 * 0.2 = 1.2 from a 6-damage hit");
        close(0.8, DamageReductionRules.armorReductionFactor(48.0, 6.0, 0.0), "Size 15 child (armor 48) -> 80%");
        close(0.8, DamageReductionRules.armorReductionFactor(36.0, 6.0, 0.0), "Size 11 child (armor 36) -> 80%");
        close(0.24, DamageReductionRules.armorReductionFactor(6.0, 6.0, 0.0), "Size 1 child (armor 6) -> 24%");
        close(0.12, DamageReductionRules.armorReductionFactor(3.0, 6.0, 0.0), "Size 0 child (armor 3) at 6 damage -> 12%");
        close(0.12, DamageReductionRules.armorReductionFactor(3.0, 1.0, 0.0), "Size 0 child (armor 3) at 1 damage -> still 12%");
        close(0.48, DamageReductionRules.armorReductionFactor(12.0, 6.0, 0.0), "armor 12 -> 48%");
        close(0.48, DamageReductionRules.armorReductionFactor(12.0, 1000.0, 0.0), "armor 12 at 1000 damage -> still 48%");
        close(0.8, DamageReductionRules.armorReductionFactor(20.0, 0.0, 0.0), "armor 20 at zero damage -> 80%");
        close(0.8, DamageReductionRules.armorReductionFactor(20.0, 100.0, 0.0), "armor 20 at 100 damage -> still 80% (flat)");
        close(0.8, DamageReductionRules.armorReductionFactor(20.0, 10.0, 8.0),
                "armor 20 with toughness 8 -> still 80% (toughness ignored)");
        close(0.80, DamageReductionRules.armorReductionFactor(500.0, 0.001, 0.0),
                "reduction never exceeds the 80% cap");
        close(20.0, DamageReductionRules.applyArmor(20.0, 100.0, 0.0), "armor 20 at 100 damage -> 100 * 0.2 = 20");
        close(6.0, DamageReductionRules.applyArmor(0.0, 6.0, 0.0), "zero armor leaves damage unchanged");
        close(6.0, DamageReductionRules.applyArmor(-5.0, 6.0, 0.0), "negative armor clamps to zero");
        close(0.0, DamageReductionRules.applyArmor(90.0, 0.0, 0.0), "zero damage stays zero");
        close(0.0, DamageReductionRules.applyArmor(90.0, -3.0, 0.0), "negative damage clamps to zero");
        close(0.0, DamageReductionRules.applyArmor(90.0, Double.NaN, 0.0), "NaN damage stays zero");
        close(1.44, DamageReductionRules.applyArmor(90.0, 7.2, 0.0),
                "armor 90 turns a 7.2-damage hit into 1.44 (80% off)");
        close(8.8, DamageReductionRules.applyArmor(3.0, 10.0, 0.0),
                "armor 3 at 10 damage -> 10 * (1 - 0.12) = 8.8 (flat 4%/point)");
    }

    /**
     * 2026-12-20 user feedback: "暴击应当改成随子弹发射角度暴击 而不是指针；原作中
     * 霰弹枪是可以打出暴击+非暴击的伤害的". Critical is rolled from each
     * projectile's / pellet's OWN post-spread direction y component
     * ({@link CombatRules#isCriticalShot(double)}; threshold 0.03 unchanged), so
     * one Shotgun blast can mix critical and non-critical pellets. 2026-12-20
     * 10:42 task-40 final rule: a critical pellet deals 1.5x base damage and
     * that full 1.5x damage bypasses armor; gold stays 1.5x.
     */
    private static void testPerProjectileCritical() {
        // Threshold unchanged, applied to the projectile direction's y.
        check(!CombatRules.isCriticalShot(0.029), "projectile direction y 0.029 is not critical");
        check(CombatRules.isCriticalShot(0.03), "projectile direction y 0.03 is critical");
        check(!CombatRules.isCriticalShot(0.0), "level projectile direction is not critical");
        check(!CombatRules.isCriticalShot(-0.1), "downward projectile direction is not critical");
        check(CombatRules.isCriticalShot(0.2), "upward projectile direction is critical");

        // Per-pellet helpers: Shotgun base 4.5 dmg / 8 G per pellet. Critical
        // = 1.5x base damage (4.5 -> 6.75) that bypasses armor; pays 12 G.
        close(6.75, CombatRules.pelletDamageFor(WeaponType.SHOTGUN.getDamage(), 0.06),
                "Shotgun pellet with direction y 0.06 -> 4.5 x 1.5 = 6.75 damage");
        close(6.75, CombatRules.pelletArmorBypassFor(WeaponType.SHOTGUN.getDamage(), 0.06),
                "Shotgun pellet with direction y 0.06 -> its 6.75 (x1.5) damage bypasses armor");
        eq(12L, CombatRules.pelletHitGoldFor(WeaponType.SHOTGUN.getHitGold(), 0.06),
                "Shotgun pellet with direction y 0.06 -> 8 * 1.5 = 12 crit gold");
        close(0.0, CombatRules.pelletArmorBypassFor(WeaponType.SHOTGUN.getDamage(), 0.0),
                "Shotgun pellet with level direction y 0.0 -> bypass 0 (armor applies)");
        close(4.5, CombatRules.pelletDamageFor(WeaponType.SHOTGUN.getDamage(), 0.0),
                "Shotgun pellet with level direction y 0.0 -> 4.5 non-crit damage");
        eq(8L, CombatRules.pelletHitGoldFor(WeaponType.SHOTGUN.getHitGold(), 0.0),
                "Shotgun pellet with level direction y 0.0 -> 8 non-crit gold");
        close(4.5, CombatRules.pelletDamageFor(WeaponType.SHOTGUN.getDamage(), 0.029),
                "Shotgun pellet just below threshold (y 0.029) -> non-crit damage");
        close(0.0, CombatRules.pelletArmorBypassFor(WeaponType.SHOTGUN.getDamage(), 0.029),
                "Shotgun pellet just below threshold (y 0.029) -> bypass 0");
        eq(8L, CombatRules.pelletHitGoldFor(WeaponType.SHOTGUN.getHitGold(), 0.029),
                "Shotgun pellet just below threshold (y 0.029) -> non-crit gold");
        close(6.75, CombatRules.pelletDamageFor(WeaponType.SHOTGUN.getDamage(), 0.03),
                "Shotgun pellet exactly at threshold (y 0.03) -> 4.5 x 1.5 = 6.75 damage");
        close(6.75, CombatRules.pelletArmorBypassFor(WeaponType.SHOTGUN.getDamage(), 0.03),
                "Shotgun pellet exactly at threshold (y 0.03) -> bypass 6.75");
        eq(12L, CombatRules.pelletHitGoldFor(WeaponType.SHOTGUN.getHitGold(), 0.03),
                "Shotgun pellet exactly at threshold (y 0.03) -> crit gold");
        close(4.5, CombatRules.pelletDamageFor(WeaponType.SHOTGUN.getDamage(), -0.08),
                "Shotgun pellet with downward direction -> non-crit damage");
        close(0.0, CombatRules.pelletArmorBypassFor(WeaponType.SHOTGUN.getDamage(), -0.08),
                "Shotgun pellet with downward direction -> bypass 0");
        eq(8L, CombatRules.pelletHitGoldFor(WeaponType.SHOTGUN.getHitGold(), -0.08),
                "Shotgun pellet with downward direction -> non-crit gold");

        // Mixed blast: six pellets, each with its own direction -> 3 crit + 3 non-crit.
        final double[] directionYs = {0.12, 0.0, 0.05, -0.02, 0.029, 0.2};
        double mixedDamage = 0.0;
        double mixedBypass = 0.0;
        long mixedGold = 0L;
        final java.util.List<String> mixedLines = new java.util.ArrayList<>();
        int critPellets = 0;
        for (final double dirY : directionYs) {
            final boolean crit = CombatRules.isCriticalShot(dirY);
            if (crit) {
                critPellets++;
            }
            mixedDamage += CombatRules.pelletDamageFor(WeaponType.SHOTGUN.getDamage(), dirY);
            mixedBypass += CombatRules.pelletArmorBypassFor(WeaponType.SHOTGUN.getDamage(), dirY);
            final long g = CombatRules.pelletHitGoldFor(WeaponType.SHOTGUN.getHitGold(), dirY);
            mixedGold += g;
            mixedLines.add(GameFeedbackText.goldLine(g, crit));
        }
        eq(3, critPellets, "mixed Shotgun blast: 3 of 6 pellets critical, 3 non-critical");
        close(33.75, mixedDamage,
                "mixed Shotgun blast base damage: 3 * 6.75 crit + 3 * 4.5 normal = 20.25 + 13.5 = 33.75");
        close(20.25, mixedBypass, "mixed Shotgun blast armor-bypass share: 3 critical pellets * 6.75 = 20.25");
        close(29.43, DamageReductionRules.applyArmorWithBypass(8.0, mixedDamage, 0.0, mixedBypass),
                "mixed blast vs armor 8 (32%): 20.25 + 13.5 * 0.68 = 29.43");
        close(22.95, DamageReductionRules.applyArmorWithBypass(90.0, mixedDamage, 0.0, mixedBypass),
                "mixed blast vs Mega Magma king (armor 90, capped 80%): 20.25 + 13.5 * 0.2 = 22.95");
        eq(60L, mixedGold, "mixed Shotgun blast gold: 3 * 12 + 3 * 8 = 60 G");
        check(mixedLines.contains("+12 Gold (Critical Hit)") && mixedLines.contains("+8 Gold"),
                "mixed Shotgun blast chat lines contain both +12 Gold (Critical Hit) and +8 Gold");
        eq("+12 Gold (Critical Hit)", GameFeedbackText.goldLine(12L, true), "crit pellet chat line");
        eq("+8 Gold", GameFeedbackText.goldLine(8L, false), "non-crit pellet chat line");

        // Rainbow Rifle: 5 dmg / 5 G per round (spread 2.5°). Critical = 1.5x
        // damage (7.5) bypassing armor; gold 5 -> 7.
        close(7.5, CombatRules.pelletDamageFor(WeaponType.RAINBOW_RIFLE.getDamage(), 0.04),
                "Rainbow round with direction y 0.04 -> 5 x 1.5 = 7.5 damage");
        close(7.5, CombatRules.pelletArmorBypassFor(WeaponType.RAINBOW_RIFLE.getDamage(), 0.04),
                "Rainbow round with direction y 0.04 -> bypass 7.5");
        eq(7L, CombatRules.pelletHitGoldFor(WeaponType.RAINBOW_RIFLE.getHitGold(), 0.04),
                "Rainbow round with direction y 0.04 -> 7 crit gold (5*1.5 floored)");
        close(5.0, CombatRules.pelletDamageFor(WeaponType.RAINBOW_RIFLE.getDamage(), 0.01),
                "Rainbow round with direction y 0.01 -> 5.0 non-crit damage");
        close(0.0, CombatRules.pelletArmorBypassFor(WeaponType.RAINBOW_RIFLE.getDamage(), 0.01),
                "Rainbow round with direction y 0.01 -> bypass 0");
        eq(5L, CombatRules.pelletHitGoldFor(WeaponType.RAINBOW_RIFLE.getHitGold(), 0.01),
                "Rainbow round with direction y 0.01 -> 5 non-crit gold");

        // Flamethrower: 2 dmg / 4 G per jet (sampled cone direction 12°).
        // Critical jet = 1.5x damage (3.0) bypassing armor; gold 4 -> 6.
        close(3.0, CombatRules.pelletDamageFor(WeaponType.FLAMETHROWER.getDamage(), 0.03),
                "Flamethrower jet with upward sampled direction -> 2 x 1.5 = 3.0 damage");
        close(3.0, CombatRules.pelletArmorBypassFor(WeaponType.FLAMETHROWER.getDamage(), 0.03),
                "Flamethrower jet with upward sampled direction -> bypass 3.0");
        eq(6L, CombatRules.pelletHitGoldFor(WeaponType.FLAMETHROWER.getHitGold(), 0.03),
                "Flamethrower jet with upward sampled direction -> 6 crit gold");
        close(2.0, CombatRules.pelletDamageFor(WeaponType.FLAMETHROWER.getDamage(), 0.0),
                "Flamethrower jet with level sampled direction -> 2.0 non-crit damage");
        close(0.0, CombatRules.pelletArmorBypassFor(WeaponType.FLAMETHROWER.getDamage(), 0.0),
                "Flamethrower jet with level sampled direction -> bypass 0");
        eq(4L, CombatRules.pelletHitGoldFor(WeaponType.FLAMETHROWER.getHitGold(), 0.0),
                "Flamethrower jet with level sampled direction -> 4 non-crit gold");

        // DBSG (7 dmg / 8 G per pellet) and Ultimate Pistol (6 dmg / 10 G per round, zero spread).
        close(10.5, CombatRules.pelletDamageFor(WeaponType.DOUBLE_BARREL_SHOTGUN.getDamage(), 0.1),
                "DBSG pellet with upward direction -> 7 x 1.5 = 10.5 damage");
        close(10.5, CombatRules.pelletArmorBypassFor(WeaponType.DOUBLE_BARREL_SHOTGUN.getDamage(), 0.1),
                "DBSG pellet with upward direction -> bypass 10.5");
        eq(12L, CombatRules.pelletHitGoldFor(WeaponType.DOUBLE_BARREL_SHOTGUN.getHitGold(), 0.1),
                "DBSG pellet with upward direction -> 12 crit gold");
        close(6.0, CombatRules.pelletDamageFor(WeaponType.PISTOL_ULTIMATE.getDamage(), 0.0),
                "Ultimate Pistol level direction -> 6.0 non-crit damage");
        close(0.0, CombatRules.pelletArmorBypassFor(WeaponType.PISTOL_ULTIMATE.getDamage(), 0.0),
                "Ultimate Pistol level direction -> bypass 0");
        close(9.0, CombatRules.pelletDamageFor(WeaponType.PISTOL_ULTIMATE.getDamage(), 0.03),
                "Ultimate Pistol upward direction -> 6 x 1.5 = 9.0 damage");
        close(9.0, CombatRules.pelletArmorBypassFor(WeaponType.PISTOL_ULTIMATE.getDamage(), 0.03),
                "Ultimate Pistol upward direction -> bypass 9.0");
        eq(15L, CombatRules.pelletHitGoldFor(WeaponType.PISTOL_ULTIMATE.getHitGold(), 0.03),
                "Ultimate Pistol upward direction -> 15 crit gold");

        // Zero-spread weapons have direction == aim (aim.y IS the projectile y);
        // spread weapons can roll both critical and non-critical projectiles.
        eq(0.0, WeaponType.PISTOL.getSpreadDegrees(), "Pistol has no spread (direction == aim)");
        eq(0.0, WeaponType.RIFLE.getSpreadDegrees(), "Rifle has no spread (direction == aim)");
        eq(0.0, WeaponType.ZAPPER.getSpreadDegrees(), "Zapper has no spread (direction == aim)");
        eq(18.0, WeaponType.SHOTGUN.getSpreadDegrees(), "Shotgun spread 18°");
        eq(18.0, WeaponType.SHOTGUN_ULTIMATE.getSpreadDegrees(), "Ultimate Shotgun spread 18°");
        eq(14.0, WeaponType.DOUBLE_BARREL_SHOTGUN.getSpreadDegrees(), "DBSG spread 14°");
        eq(14.0, WeaponType.DOUBLE_BARREL_SHOTGUN_III.getSpreadDegrees(), "DBSG III spread 14°");
        eq(2.5, WeaponType.RAINBOW_RIFLE.getSpreadDegrees(), "Rainbow Rifle spread 2.5°");
        eq(12.0, WeaponType.FLAMETHROWER.getSpreadDegrees(), "Flamethrower spread cone 12°");

        // Pure geometry mirror of WeaponEffects.randomConeDirection's y for a
        // level aim (0,0,1): direction.y = sin(cone * sqrt(u)) * sin(roll).
        // Each spread cone contains both upward (y >= 0.03 -> crit) and
        // flat/downward (y < 0.03 -> non-crit) directions.
        final int[] counts = new int[4 * 2];
        final double[] cones = {18.0, 14.0, 2.5, 12.0};
        for (int c = 0; c < cones.length; c++) {
            for (int a = 0; a <= 180; a++) {
                final double u = a / 180.0;
                for (int r = 0; r <= 180; r++) {
                    final double roll = Math.PI * 2.0 * r / 180.0;
                    final double y = Math.sin(Math.toRadians(cones[c]) * Math.sqrt(u)) * Math.sin(roll);
                    if (CombatRules.isCriticalShot(y)) {
                        counts[c * 2]++;
                    } else {
                        counts[c * 2 + 1]++;
                    }
                }
            }
        }
        check(counts[0] > 0 && counts[1] > 0,
                "Shotgun 18° cone yields both upward (crit) and flat/down (non-crit) directions");
        check(counts[2] > 0 && counts[3] > 0,
                "DBSG 14° cone yields both upward (crit) and flat/down (non-crit) directions");
        check(counts[4] > 0 && counts[5] > 0,
                "Rainbow 2.5° cone yields both upward (crit) and flat/down (non-crit) directions");
        check(counts[6] > 0 && counts[7] > 0,
                "Flamethrower 12° cone yields both upward (crit) and flat/down (non-crit) directions");
    }

    /**
     * task-50: the persistent reloading actionbar is red bold
     * {@code RELOADING} (§c§l) and nothing else.
     */
    private static void testReloadActionBarComponent() {
        final Component bar = HudManager.reloadingActionBar();
        eq("RELOADING", PlainTextComponentSerializer.plainText().serialize(bar),
                "reloading actionbar plain text is exactly RELOADING");
        eq(NamedTextColor.RED, bar.color(), "reloading actionbar is red (§c)");
        eq(TextDecoration.State.TRUE, bar.decoration(TextDecoration.BOLD),
                "reloading actionbar is bold (§l)");
        eq("\u00a7c\u00a7lRELOADING", LegacyComponentSerializer.legacySection().serialize(bar),
                "reloading actionbar serialises to red bold §c§lRELOADING");
    }

    // ==================================================================
    // 2026-12-20 task-44 / task-47: behaviour tests against an inert
    // WeaponContext fake (Proxy stubs for Bukkit interfaces, no server).
    // ==================================================================

    private static Object defaultReturn(final Class<?> type) {
        if (type == boolean.class) {
            return Boolean.FALSE;
        }
        if (type == byte.class) {
            return (byte) 0;
        }
        if (type == short.class) {
            return (short) 0;
        }
        if (type == int.class) {
            return 0;
        }
        if (type == long.class) {
            return 0L;
        }
        if (type == float.class) {
            return 0.0f;
        }
        if (type == double.class) {
            return 0.0d;
        }
        if (type == char.class) {
            return '\0';
        }
        return null;
    }

    private static World fakeWorld() {
        return (World) Proxy.newProxyInstance(World.class.getClassLoader(), new Class<?>[]{World.class},
                (proxy, method, args) -> {
                    if ("equals".equals(method.getName())) {
                        return proxy == args[0];
                    }
                    if ("hashCode".equals(method.getName())) {
                        return System.identityHashCode(proxy);
                    }
                    if ("toString".equals(method.getName())) {
                        return "FakeWorld";
                    }
                    return defaultReturn(method.getReturnType());
                });
    }

    private static Player fakePlayer() {
        return (Player) Proxy.newProxyInstance(Player.class.getClassLoader(), new Class<?>[]{Player.class},
                (proxy, method, args) -> {
                    if ("equals".equals(method.getName())) {
                        return proxy == args[0];
                    }
                    if ("hashCode".equals(method.getName())) {
                        return System.identityHashCode(proxy);
                    }
                    if ("toString".equals(method.getName())) {
                        return "FakePlayer";
                    }
                    return defaultReturn(method.getReturnType());
                });
    }

    private static GameSession runningSession() {
        final GameSession session = new GameSession("aa", List.of(new GamePlayer(UUID.randomUUID(), "Tester")));
        check(session.markRunning(), "fake session enters RUNNING for behaviour tests");
        return session;
    }

    private static void eqLocation(final Location expected, final Location actual, final String name) {
        check(actual != null, name + " (location is null)");
        close(expected.getX(), actual.getX(), name + " x");
        close(expected.getY(), actual.getY(), name + " y");
        close(expected.getZ(), actual.getZ(), name + " z");
    }

    /** Inert tracked zombie: plain state + a dynamic-proxy LivingEntity (no server). */
    private static final class FakeZombie {
        final UUID id = UUID.randomUUID();
        final String name;
        final World world;
        final double x;
        final double y;
        final double z;
        final double width;
        final double height;
        double health;
        /**
         * Vanilla hurt-invulnerability model (2026-12-21 19:4x Zapper fix):
         * {@code noDamageTicks > 10} with {@code amount <= lastHurt} drops the
         * hit; {@code setNoDamageTicks(0)} clears it so the next same-tick
         * bounce lands in full.
         */
        int noDamageTicks;
        double lastHurt;
        final LivingEntity proxy;

        FakeZombie(final World world, final String name, final double x, final double y, final double z,
                   final double width, final double height, final double health) {
            this.world = world;
            this.name = name;
            this.x = x;
            this.y = y;
            this.z = z;
            this.width = width;
            this.height = height;
            this.health = health;
            this.proxy = (LivingEntity) Proxy.newProxyInstance(LivingEntity.class.getClassLoader(),
                    new Class<?>[]{LivingEntity.class}, this::handle);
        }

        private Object handle(final Object proxy, final Method method, final Object[] args) {
            switch (method.getName()) {
                case "getUniqueId":
                    return id;
                case "getLocation":
                    return new Location(world, x, y, z);
                case "getHeight":
                    return height;
                case "getWidth":
                    return width;
                case "getName":
                    return name;
                case "isValid":
                    return Boolean.TRUE;
                case "isDead":
                    return health <= 0.0;
                case "getHealth":
                    return Math.max(0.0, health);
                case "getNoDamageTicks":
                    return noDamageTicks;
                case "setNoDamageTicks":
                    noDamageTicks = (Integer) args[0];
                    return null;
                case "equals":
                    return proxy == args[0];
                case "hashCode":
                    return System.identityHashCode(proxy);
                case "toString":
                    return "FakeZombie(" + name + ")";
                default:
                    return defaultReturn(method.getReturnType());
            }
        }
    }

    /**
     * Recording WeaponContext fake. Only the calls used by ShotgunBehavior /
     * ChainLightningBehavior are implemented with real bookkeeping; the rest
     * are inert. Damage subtracts from {@link FakeZombie#health} so death
     * removal is exercised for real.
     */
    private static final class FakeWeaponContext implements WeaponContext {
        final World world;
        final GameSession session;
        final Map<UUID, GameRuntimeBase.TrackedZombie> zombies = new LinkedHashMap<>();
        final Map<UUID, FakeZombie> fakeZombies = new LinkedHashMap<>();
        final List<LivingEntity> damageTargets = new ArrayList<>();
        final List<Double> damageAmounts = new ArrayList<>();
        final List<Double> damageBypasses = new ArrayList<>();
        final List<UUID> killEvents = new ArrayList<>();
        final List<UUID> goldTargets = new ArrayList<>();
        final List<Long> goldBaseAmounts = new ArrayList<>();
        final List<Long> feedbackGold = new ArrayList<>();
        final List<Boolean> feedbackCritical = new ArrayList<>();
        final List<Boolean> hitSoundCritical = new ArrayList<>();
        final List<LivingEntity> bulletEffectTargets = new ArrayList<>();
        final List<Location> impacts = new ArrayList<>();
        final List<Location> chainSounds = new ArrayList<>();
        final List<Location> tracerFrom = new ArrayList<>();
        final List<Location> tracerTo = new ArrayList<>();
        List<GameRuntimeBase.ShotgunTarget> coneTargets = new ArrayList<>();
        LivingEntity pelletEntity;
        Location pelletEndpoint;
        int particleLines;
        /** Same-tick hits dropped by the modelled vanilla hurt-invulnerability. */
        int hurtDroppedHits;

        FakeWeaponContext(final World world, final GameSession session) {
            this.world = world;
            this.session = session;
        }

        FakeZombie spawn(final String name, final double x, final double y, final double z,
                         final double width, final double height, final double health) {
            final FakeZombie zombie = new FakeZombie(world, name, x, y, z, width, height, health);
            fakeZombies.put(zombie.id, zombie);
            zombies.put(zombie.id, new GameRuntimeBase.TrackedZombie(zombie.proxy, ZombieKind.ALIEN));
            return zombie;
        }

        @Override
        public GameSession session() {
            return session;
        }

        @Override
        public boolean isCleaningUp() {
            return false;
        }

        @Override
        public World activeWorld() {
            return world;
        }

        @Override
        public Map<UUID, GameRuntimeBase.TrackedZombie> zombies() {
            return zombies;
        }

        @Override
        public WeaponItemFactory weaponItems() {
            return null;
        }

        @Override
        public boolean beginBurst(final UUID playerId) {
            return false;
        }

        @Override
        public void endBurst(final UUID playerId) {
        }

        @Override
        public BukkitTask scheduleBurst(final Runnable task) {
            throw new UnsupportedOperationException("scheduleBurst is not used by these behaviours");
        }

        @Override
        public void cancelBurstTask(final BukkitTask task) {
            throw new UnsupportedOperationException("cancelBurstTask is not used by these behaviours");
        }

        @Override
        public void damageZombieFromSession(final LivingEntity target, final Player attacker, final double amount) {
            damageZombieFromSession(target, attacker, amount, 0.0);
        }

        @Override
        public void damageZombieFromSession(final LivingEntity target, final Player attacker, final double amount,
                                            final double armorBypassAmount) {
            damageTargets.add(target);
            damageAmounts.add(amount);
            damageBypasses.add(armorBypassAmount);
            final FakeZombie zombie = fakeZombies.get(target.getUniqueId());
            if (zombie != null) {
                // 2026-12-21 19:4x Zapper repeated-bounce regression: model
                // vanilla LivingEntity hurt-invulnerability. While
                // noDamageTicks > 10 a hit that is not bigger than lastHurt is
                // dropped entirely; a bigger hit only adds the difference.
                // Clearing the cooldown (setNoDamageTicks(0)) lets the hit
                // land in full, exactly like the real server.
                if (zombie.noDamageTicks > 10) {
                    if (amount <= zombie.lastHurt) {
                        hurtDroppedHits++;
                        return;
                    }
                    final boolean wasAlive = zombie.health > 0.0;
                    zombie.health -= amount - zombie.lastHurt;
                    zombie.lastHurt = amount;
                    if (wasAlive && zombie.health <= 0.0) {
                        killEvents.add(zombie.id);
                    }
                    return;
                }
                final boolean wasAlive = zombie.health > 0.0;
                zombie.health -= amount;
                zombie.lastHurt = amount;
                zombie.noDamageTicks = 20;
                if (wasAlive && zombie.health <= 0.0) {
                    killEvents.add(zombie.id);
                }
            }
        }

        @Override
        public boolean instaKillActiveFor(final LivingEntity target, final long now) {
            return false;
        }

        @Override
        public long awardHitGold(final Player player, final LivingEntity target, final long baseGold,
                                 final long now) {
            goldTargets.add(target.getUniqueId());
            goldBaseAmounts.add(baseGold);
            return baseGold;
        }

        @Override
        public void applyBulletEffects(final LivingEntity target, final GamePlayer gp, final WeaponType type,
                                       final long now) {
            bulletEffectTargets.add(target);
        }

        @Override
        public void autoReloadAfterEmpty(final Player player, final GamePlayer gp, final WeaponType type) {
        }

        @Override
        public void applyBurn(final LivingEntity target, final long now) {
        }

        @Override
        public void goldFeedback(final Player player, final long gold, final boolean critical) {
            feedbackGold.add(gold);
            feedbackCritical.add(critical);
        }

        @Override
        public void playHitSound(final Player player, final WeaponType type, final boolean critical) {
            hitSoundCritical.add(critical);
        }

        @Override
        public void spawnImpactParticles(final WeaponType type, final Location hit, final boolean entity) {
            impacts.add(hit.clone());
        }

        @Override
        public void drawWeaponTracer(final WeaponType type, final Location from, final Location to,
                                     final double spacing) {
            tracerFrom.add(from.clone());
            tracerTo.add(to.clone());
        }

        @Override
        public void playGunSound(final Player player, final Location eye, final WeaponType type,
                                 final float volumeScale) {
        }

        @Override
        public void playGunSound(final Player player, final Location eye, final WeaponType type,
                                 final float volumeScale, final float pitchScale) {
        }

        @Override
        public void spawnMuzzleEffect(final Location muzzle, final Vector direction, final WeaponType type) {
        }

        @Override
        public void drawParticleLine(final Location from, final Location to, final double spacing,
                                     final Particle particle) {
            particleLines++;
        }

        @Override
        public void playChainLightningSound(final Location location) {
            chainSounds.add(location.clone());
        }

        @Override
        public GameRuntimeBase.PelletTrace tracePellet(final Location eye, final Vector direction) {
            final RayTraceResult entityHit = pelletEntity == null ? null
                    : new RayTraceResult(new Vector(0.0, 1.0, 0.0), pelletEntity);
            final Location endpoint = pelletEndpoint == null
                    ? eye.clone().add(direction.clone().multiply(10.0)) : pelletEndpoint.clone();
            return new GameRuntimeBase.PelletTrace(entityHit, null, -1.0, endpoint);
        }

        @Override
        public GameRuntimeBase.PelletTrace tracePellet(final Location eye, final Vector direction,
                                                       final double maxRange) {
            return tracePellet(eye, direction);
        }

        @Override
        public GameRuntimeBase.PelletTrace tracePellet(final Location eye, final Vector direction,
                                                       final double maxRange, final double hitbox) {
            return tracePellet(eye, direction);
        }

        @Override
        public List<GameRuntimeBase.ShotgunTarget> findConeTargets(final Location eye, final Vector aim,
                                                                   final double halfAngleDegrees, final double range,
                                                                   final boolean pointBlankRelaxed) {
            return coneTargets;
        }

        @Override
        public Location jitter(final Location center, final double radius) {
            return center.clone();
        }

        @Override
        public Vector coneDirection(final Vector aim, final double coneAngleRadians) {
            return aim.clone().normalize();
        }
    }

    /**
     * task-44 behaviour: ShotgunBehavior draws every tracer and the impact
     * burst at the resolved bbox hit point (ShotgunTarget.center()), not at
     * the old 55%-height torso point; per-pellet damage / gold / settlement
     * are unchanged.
     */
    private static void testShotgunBehaviorHitPoints() {
        final World world = fakeWorld();
        final FakeWeaponContext ctx = new FakeWeaponContext(world, runningSession());
        final FakeZombie giant = ctx.spawn("Giant", 0.0, 0.0, 0.0, 3.6, 12.0, 1000.0);
        final Location feetHit = new Location(world, 0.0, 0.6, -1.8);
        ctx.coneTargets = List.of(new GameRuntimeBase.ShotgunTarget(giant.proxy, "Giant", 4.5, 0.0, feetHit));
        final Location eye = new Location(world, 0.0, 1.62, -6.0);
        final Vector aim = new Vector(0.0, 0.0, 1.0);
        final Location muzzle = eye.clone().add(aim.clone().multiply(0.75));
        new ShotgunBehavior().fire(ctx, fakePlayer(), null, WeaponType.SHOTGUN, eye, aim, muzzle, 1_000L, 0);

        eq(10, ctx.tracerTo.size(), "Shotgun lands 10 pellets on the Giant -> 10 tracers");
        for (int i = 0; i < ctx.tracerTo.size(); i++) {
            eqLocation(feetHit, ctx.tracerTo.get(i),
                    "tracer " + i + " ends at the actual bbox hit point (feet), not 55% up the Giant");
        }
        eq(1, ctx.impacts.size(), "one impact burst for the hit Giant");
        eqLocation(feetHit, ctx.impacts.get(0), "impact particles spawn at the actual bbox hit point");
        check(Math.abs(ctx.impacts.get(0).getY() - 6.6) > 1.0,
                "impact is NOT at the legacy 0.55*height torso point (y=6.6)");
        eq(10, ctx.feedbackGold.size(), "10 landed pellets post 10 +gold lines");
        for (final long gold : ctx.feedbackGold) {
            eq(8L, gold, "non-critical Shotgun pellet gold stays 8");
        }
        for (final boolean crit : ctx.feedbackCritical) {
            check(!crit, "level aim keeps every pellet non-critical");
        }
        eq(1, ctx.damageTargets.size(), "one settlement per target (never per pellet)");
        check(ctx.damageTargets.get(0) == giant.proxy, "settlement targets the Giant");
        close(45.0, ctx.damageAmounts.get(0), "10 pellets x 4.5 damage settle as 45 damage");
        close(0.0, ctx.damageBypasses.get(0), "non-critical pellets bypass no armor");
        close(955.0, giant.health, "Giant 1000 HP - 45 = 955 HP");
        eq(1, ctx.bulletEffectTargets.size(), "surviving Giant receives bullet effects once");
        eq(1, ctx.hitSoundCritical.size(), "hit sound played once for the surviving target");
        eq(Boolean.FALSE, ctx.hitSoundCritical.get(0), "hit sound is non-critical for level aim");
        eq(10, ctx.goldBaseAmounts.size(), "10 per-pellet gold awards");
        for (final long base : ctx.goldBaseAmounts) {
            eq(8L, base, "per-pellet award base gold stays 8");
        }

        // Target killed mid-pull: void pellets stay void, settlement and the
        // impact still use the actual resolved hit point.
        final FakeWeaponContext ctx2 = new FakeWeaponContext(world, runningSession());
        final FakeZombie alien = ctx2.spawn("Alien", 0.0, 0.0, 0.0, 0.6, 1.95, 9.0);
        final Location torsoHit = new Location(world, 0.1, 1.05, -0.3);
        ctx2.coneTargets = List.of(new GameRuntimeBase.ShotgunTarget(alien.proxy, "Alien", 3.7, 0.0, torsoHit));
        new ShotgunBehavior().fire(ctx2, fakePlayer(), null, WeaponType.SHOTGUN, eye, aim, muzzle, 1_000L, 0);
        eq(2, ctx2.tracerTo.size(), "9 HP Alien: only 2 pellets land before the kill");
        eq(2, ctx2.feedbackGold.size(), "pellets voided after the kill pay no gold");
        eq(1, ctx2.damageTargets.size(), "killed target still gets exactly one settlement");
        close(9.0, ctx2.damageAmounts.get(0), "ledger settles the projected 9.0 lethal damage (not 45)");
        check(alien.health <= 0.0, "Alien dies from the settled damage");
        eq(1, ctx2.impacts.size(), "impact still bursts once on the killed target");
        eqLocation(torsoHit, ctx2.impacts.get(0), "killed target's impact stays at its actual hit point");
        eq(0, ctx2.hitSoundCritical.size(), "no hit sound when the target died");
    }

    private static int hitsOn(final FakeWeaponContext ctx, final FakeZombie target) {
        int count = 0;
        for (final LivingEntity hit : ctx.damageTargets) {
            if (hit == target.proxy) {
                count++;
            }
        }
        return count;
    }

    private static int distinctHitTargets(final FakeWeaponContext ctx) {
        final Set<UUID> ids = new HashSet<>();
        for (final LivingEntity hit : ctx.damageTargets) {
            ids.add(hit.getUniqueId());
        }
        return ids.size();
    }

    private static void fireZapper(final FakeWeaponContext ctx, final WeaponType type, final FakeZombie primary,
                                   final Vector aim) {
        final Location eye = new Location(ctx.world, 0.0, 1.62, -2.0);
        final Location muzzle = new Location(ctx.world, 0.0, 1.62, -1.25);
        ctx.pelletEntity = primary == null ? null : primary.proxy;
        ctx.pelletEndpoint = new Location(ctx.world, 0.0, 1.62, 20.0);
        new ChainLightningBehavior().fire(ctx, fakePlayer(), null, type, eye, aim, muzzle, 1_000L, 0);
    }

    /**
     * task-47 behaviour: Zapper always lands specialTargets hits (4 / 5),
     * bouncing round-robin over the living candidates when fewer are in
     * range, dropping dead targets, paying full damage + hit gold per bounce.
     *
     * <p><b>2026-12-21 19:4x regression (user):</b> with fewer than 4 targets
     * the repeated bounces onto the same zombie lost their damage on the real
     * server (vanilla hurt-invulnerability: after the first target.damage the
     * mob has noDamageTicks ~20 and lastHurt == our amount, so later same-tick
     * equal hits are dropped). The fake context now models that rule
     * faithfully, and the behavior clears {@code noDamageTicks} before every
     * bounce — so these full-damage health assertions fail if that reset is
     * ever removed (e.g. lone zombie 100 - 4x12 = 52, two targets A/B 76 each).</p>
     */
    private static void testZapperBounceBehavior() {
        final Vector aim = new Vector(0.0, 0.0, 1.0);

        // 1) Lone surviving zombie: all 4 base hits land on it.
        final FakeWeaponContext soloCtx = new FakeWeaponContext(fakeWorld(), runningSession());
        final FakeZombie solo = soloCtx.spawn("Solo", 0.0, 0.0, 0.0, 0.6, 1.95, 100.0);
        fireZapper(soloCtx, WeaponType.ZAPPER, solo, aim);
        eq(4, soloCtx.damageTargets.size(), "lone surviving zombie receives all 4 Zapper hits");
        for (int i = 0; i < 4; i++) {
            check(soloCtx.damageTargets.get(i) == solo.proxy, "single-target bounce " + i + " hits the lone zombie");
            close(12.0, soloCtx.damageAmounts.get(i), "single-target bounce " + i + " deals full 12 damage");
            close(0.0, soloCtx.damageBypasses.get(i), "non-critical bounce " + i + " bypasses no armor");
        }
        eq(4, soloCtx.goldBaseAmounts.size(), "each of the 4 bounces pays hit gold");
        for (final long base : soloCtx.goldBaseAmounts) {
            eq(15L, base, "each bounce asks for 15 base hit gold");
        }
        eq(List.of(60L), soloCtx.feedbackGold, "one aggregated +60 Gold line for 4 x 15");
        eq(List.of(Boolean.FALSE), soloCtx.feedbackCritical, "level aim reports non-critical gold");
        eq(4, soloCtx.bulletEffectTargets.size(), "surviving zombie receives bullet effects on every bounce");
        eq(4, soloCtx.impacts.size(), "every bounce spawns its impact particles");
        eq(4, soloCtx.particleLines, "every bounce draws its lightning arc");
        eq(1, soloCtx.chainSounds.size(), "one Zapper discharge sound per volley");
        eqLocation(new Location(soloCtx.world, 0.0, 0.0, 0.0), soloCtx.chainSounds.get(0),
                "discharge sound plays at the primary zombie's location");
        close(52.0, solo.health, "4 x 12 = 48 damage leaves 52 of 100 HP");
        eq(0, soloCtx.killEvents.size(), "surviving zombie records no kill");
        eq(0, soloCtx.hurtDroppedHits,
                "lone zombie: no same-tick bounce is dropped by hurt-invulnerability (all 4 x 12 land)");

        // 1b) Lone surviving zombie, Ultimate: all 5 hits, 18 damage each.
        final FakeWeaponContext soloUltCtx = new FakeWeaponContext(fakeWorld(), runningSession());
        final FakeZombie soloUlt = soloUltCtx.spawn("SoloUlt", 0.0, 0.0, 0.0, 0.6, 1.95, 100.0);
        fireZapper(soloUltCtx, WeaponType.ZAPPER_ULTIMATE, soloUlt, aim);
        eq(5, soloUltCtx.damageTargets.size(), "lone Ultimate Zapper target receives all 5 hits");
        for (final double amount : soloUltCtx.damageAmounts) {
            close(18.0, amount, "Ultimate bounce deals full 18 damage");
        }
        eq(List.of(75L), soloUltCtx.feedbackGold, "Ultimate lone-target volley pays 5 x 15 = 75 gold");
        close(10.0, soloUlt.health, "Ultimate: 100 - 5 x 18 = 10 HP");

        // 2) Single zombie dies on the second hit: dead target removed, chain stops.
        final FakeWeaponContext soloDeadCtx = new FakeWeaponContext(fakeWorld(), runningSession());
        final FakeZombie fragile = soloDeadCtx.spawn("Fragile", 0.0, 0.0, 0.0, 0.6, 1.95, 20.0);
        fireZapper(soloDeadCtx, WeaponType.ZAPPER, fragile, aim);
        eq(2, soloDeadCtx.damageTargets.size(), "20 HP zombie dies on hit 2 -> only 2 hits delivered, no corpse hits");
        close(12.0, soloDeadCtx.damageAmounts.get(0), "first hit deals 12");
        close(12.0, soloDeadCtx.damageAmounts.get(1), "second (lethal) hit deals the full 12 too");
        eq(List.of(30L), soloDeadCtx.feedbackGold, "2 landed hits pay 2 x 15 = 30 gold");
        eq(1, soloDeadCtx.bulletEffectTargets.size(), "bullet effects only on the surviving first hit");
        eq(List.of(fragile.id), soloDeadCtx.killEvents, "the fragile zombie is killed exactly once");
        eq(2, soloDeadCtx.impacts.size(), "two delivered hits spawn two impacts");
        check(fragile.health <= 0.0, "20 HP - 24 damage is dead");

        // 3) Two zombies: base 4 hits alternate A B A B; Ultimate 5 hits A B A B A.
        final FakeWeaponContext pairCtx = new FakeWeaponContext(fakeWorld(), runningSession());
        final FakeZombie a = pairCtx.spawn("A", 0.0, 0.0, 0.0, 0.6, 1.95, 100.0);
        final FakeZombie b = pairCtx.spawn("B", 1.0, 0.0, 0.0, 0.6, 1.95, 100.0);
        fireZapper(pairCtx, WeaponType.ZAPPER, a, aim);
        eq(4, pairCtx.damageTargets.size(), "two zombies, base Zapper: still 4 hits");
        check(pairCtx.damageTargets.get(0) == a.proxy && pairCtx.damageTargets.get(1) == b.proxy
                        && pairCtx.damageTargets.get(2) == a.proxy && pairCtx.damageTargets.get(3) == b.proxy,
                "two zombies bounce A B A B for 4 hits");
        eq(2, hitsOn(pairCtx, a), "A takes 2 of the 4 hits");
        eq(2, hitsOn(pairCtx, b), "B takes 2 of the 4 hits");
        eq(List.of(60L), pairCtx.feedbackGold, "two-target volley pays 4 x 15 = 60 gold in total");
        close(76.0, a.health, "A: 100 - 2 x 12 = 76 HP");
        close(76.0, b.health, "B: 100 - 2 x 12 = 76 HP");
        eq(0, pairCtx.hurtDroppedHits,
                "two-target A B A B: the repeated A/B bounces all land (no hurt-invulnerability loss)");
        for (final double amount : pairCtx.damageAmounts) {
            close(12.0, amount, "each two-target base bounce deals full 12 damage");
        }

        final FakeWeaponContext pairUltCtx = new FakeWeaponContext(fakeWorld(), runningSession());
        final FakeZombie ua = pairUltCtx.spawn("A", 0.0, 0.0, 0.0, 0.6, 1.95, 100.0);
        final FakeZombie ub = pairUltCtx.spawn("B", 1.0, 0.0, 0.0, 0.6, 1.95, 100.0);
        fireZapper(pairUltCtx, WeaponType.ZAPPER_ULTIMATE, ua, aim);
        eq(5, pairUltCtx.damageTargets.size(), "two zombies, Ultimate Zapper: 5 hits");
        eq(3, hitsOn(pairUltCtx, ua), "Ultimate A B A B A: A takes 3 hits");
        eq(2, hitsOn(pairUltCtx, ub), "Ultimate A B A B A: B takes 2 hits");
        check(pairUltCtx.damageTargets.get(4) == ua.proxy, "5th Ultimate bounce wraps back to the primary");
        eq(List.of(75L), pairUltCtx.feedbackGold, "Ultimate pays 5 x 15 = 75 gold");
        close(46.0, ua.health, "Ultimate A: 100 - 3 x 18 = 46 HP");
        close(64.0, ub.health, "Ultimate B: 100 - 2 x 18 = 64 HP");
        for (final double amount : pairUltCtx.damageAmounts) {
            close(18.0, amount, "each two-target Ultimate bounce deals full 18 damage");
        }
        eq(0, pairUltCtx.hurtDroppedHits,
                "two-target Ultimate A B A B A: no repeated same-tick bounce loses damage");

        // 4) Enough living targets: 4 distinct for base; 4th target beyond the
        // base pool stays untouched; Ultimate reaches 5 distinct targets.
        final FakeWeaponContext fiveCtx = new FakeWeaponContext(fakeWorld(), runningSession());
        final FakeZombie p5 = fiveCtx.spawn("P", 0.0, 0.0, 0.0, 0.6, 1.95, 100.0);
        final FakeZombie m1 = fiveCtx.spawn("M1", 1.0, 0.0, 0.0, 0.6, 1.95, 100.0);
        final FakeZombie m2 = fiveCtx.spawn("M2", 2.0, 0.0, 0.0, 0.6, 1.95, 100.0);
        final FakeZombie m3 = fiveCtx.spawn("M3", 3.0, 0.0, 0.0, 0.6, 1.95, 100.0);
        final FakeZombie m4 = fiveCtx.spawn("M4", 4.0, 0.0, 0.0, 0.6, 1.95, 100.0);
        fireZapper(fiveCtx, WeaponType.ZAPPER, p5, aim);
        eq(4, fiveCtx.damageTargets.size(), "5 living targets, base Zapper: pool capped at 4 hits");
        eq(4, distinctHitTargets(fiveCtx), "base Zapper hits 4 different targets when enough are in range");
        eq(1, hitsOn(fiveCtx, p5), "base pool: primary hit once");
        eq(1, hitsOn(fiveCtx, m1), "base pool: nearest neighbour M1 hit once");
        eq(1, hitsOn(fiveCtx, m2), "base pool: M2 hit once");
        eq(1, hitsOn(fiveCtx, m3), "base pool: M3 hit once");
        eq(0, hitsOn(fiveCtx, m4), "base pool: farthest M4 is outside the 4-target cap");
        close(100.0, m4.health, "M4 keeps 100 HP");

        final FakeWeaponContext fiveUltCtx = new FakeWeaponContext(fakeWorld(), runningSession());
        final FakeZombie p5u = fiveUltCtx.spawn("P", 0.0, 0.0, 0.0, 0.6, 1.95, 100.0);
        final FakeZombie u1 = fiveUltCtx.spawn("M1", 1.0, 0.0, 0.0, 0.6, 1.95, 100.0);
        final FakeZombie u2 = fiveUltCtx.spawn("M2", 2.0, 0.0, 0.0, 0.6, 1.95, 100.0);
        final FakeZombie u3 = fiveUltCtx.spawn("M3", 3.0, 0.0, 0.0, 0.6, 1.95, 100.0);
        final FakeZombie u4 = fiveUltCtx.spawn("M4", 4.0, 0.0, 0.0, 0.6, 1.95, 100.0);
        fireZapper(fiveUltCtx, WeaponType.ZAPPER_ULTIMATE, p5u, aim);
        eq(5, fiveUltCtx.damageTargets.size(), "5 living targets, Ultimate Zapper: 5 hits");
        eq(5, distinctHitTargets(fiveUltCtx), "Ultimate Zapper hits 5 different targets when enough are in range");
        eq(5, hitsOn(fiveUltCtx, p5u) + hitsOn(fiveUltCtx, u1) + hitsOn(fiveUltCtx, u2)
                + hitsOn(fiveUltCtx, u3) + hitsOn(fiveUltCtx, u4), "Ultimate 5-target volley delivers 5 hits in total");
        eq(1, hitsOn(fiveUltCtx, p5u), "Ultimate pool: primary hit once");
        eq(1, hitsOn(fiveUltCtx, u1), "Ultimate pool: M1 hit once");
        eq(1, hitsOn(fiveUltCtx, u2), "Ultimate pool: M2 hit once");
        eq(1, hitsOn(fiveUltCtx, u3), "Ultimate pool: M3 hit once");
        eq(1, hitsOn(fiveUltCtx, u4), "Ultimate pool reaches the 5th (farthest) target once");
        eq(List.of(75L), fiveUltCtx.feedbackGold, "5-target Ultimate volley pays 75 gold");

        // 5) Death removal mid-chain: A (12 HP) dies on hit 1; B absorbs the remaining three.
        final FakeWeaponContext deathCtx = new FakeWeaponContext(fakeWorld(), runningSession());
        final FakeZombie da = deathCtx.spawn("A", 0.0, 0.0, 0.0, 0.6, 1.95, 12.0);
        final FakeZombie db = deathCtx.spawn("B", 1.0, 0.0, 0.0, 0.6, 1.95, 100.0);
        fireZapper(deathCtx, WeaponType.ZAPPER, da, aim);
        eq(4, deathCtx.damageTargets.size(), "A dies on hit 1, B absorbs the remaining 3: still 4 hits total");
        check(deathCtx.damageTargets.get(0) == da.proxy, "hit 1 goes to primary A");
        check(deathCtx.damageTargets.get(1) == db.proxy && deathCtx.damageTargets.get(2) == db.proxy
                && deathCtx.damageTargets.get(3) == db.proxy, "hits 2-4 all bounce to the only survivor B");
        eq(1, hitsOn(deathCtx, da), "dead A is never hit again");
        eq(3, hitsOn(deathCtx, db), "B takes 3 full hits");
        eq(List.of(da.id), deathCtx.killEvents, "A dies once");
        eq(List.of(60L), deathCtx.feedbackGold, "all 4 hits pay gold (4 x 15 = 60)");
        eq(3, deathCtx.bulletEffectTargets.size(), "bullet effects only on B's 3 surviving hits");
        close(64.0, db.health, "B: 100 - 3 x 12 = 64 HP");
        eq(4, deathCtx.impacts.size(), "all 4 delivered hits spawn impact particles");

        // 6) Death after surviving one bounce (A 20 HP): A B A(dead) B.
        final FakeWeaponContext death2Ctx = new FakeWeaponContext(fakeWorld(), runningSession());
        final FakeZombie ea = death2Ctx.spawn("A", 0.0, 0.0, 0.0, 0.6, 1.95, 20.0);
        final FakeZombie eb = death2Ctx.spawn("B", 1.0, 0.0, 0.0, 0.6, 1.95, 100.0);
        fireZapper(death2Ctx, WeaponType.ZAPPER, ea, aim);
        eq(4, death2Ctx.damageTargets.size(), "A B A(lethal) B: 4 hits");
        check(death2Ctx.damageTargets.get(0) == ea.proxy && death2Ctx.damageTargets.get(1) == eb.proxy
                        && death2Ctx.damageTargets.get(2) == ea.proxy && death2Ctx.damageTargets.get(3) == eb.proxy,
                "A B A B order when A dies on its second hit");
        eq(List.of(ea.id), death2Ctx.killEvents, "A killed exactly once");
        eq(List.of(60L), death2Ctx.feedbackGold, "4 landed hits pay 60 gold");
        close(76.0, eb.health, "B: 100 - 24 = 76 HP");

        // 6b) Both zombies die on their first hits: the chain stops early.
        final FakeWeaponContext allDeadCtx = new FakeWeaponContext(fakeWorld(), runningSession());
        final FakeZombie fa = allDeadCtx.spawn("A", 0.0, 0.0, 0.0, 0.6, 1.95, 12.0);
        final FakeZombie fb = allDeadCtx.spawn("B", 1.0, 0.0, 0.0, 0.6, 1.95, 12.0);
        fireZapper(allDeadCtx, WeaponType.ZAPPER, fa, aim);
        eq(2, allDeadCtx.damageTargets.size(), "both 12 HP zombies die: only 2 hits can land, chain stops early");
        eq(2, allDeadCtx.killEvents.size(), "two distinct kills recorded");
        eq(List.of(30L), allDeadCtx.feedbackGold, "two landed hits pay 30 gold");
        eq(0, distinctHitTargets(allDeadCtx) - 2, "the two hits land on the two distinct zombies");

        // 7) Chain radius: an out-of-range zombie is never chained.
        final FakeWeaponContext farCtx = new FakeWeaponContext(fakeWorld(), runningSession());
        final FakeZombie fp = farCtx.spawn("Primary", 0.0, 0.0, 0.0, 0.6, 1.95, 100.0);
        final FakeZombie far = farCtx.spawn("Far", 7.0, 0.0, 0.0, 0.6, 1.95, 100.0);
        fireZapper(farCtx, WeaponType.ZAPPER, fp, aim);
        eq(4, farCtx.damageTargets.size(), "zombie beyond the 6-block chain radius is not chained: 4 hits total");
        eq(4, hitsOn(farCtx, fp), "primary takes all 4 bounces when no other zombie is in chain radius");
        eq(0, hitsOn(farCtx, far), "out-of-radius zombie is untouched");
        close(100.0, far.health, "out-of-radius zombie keeps its 100 HP");

        // 8) Critical aim: every bounce deals 1.5x (18) bypassing armor and pays 1.5x gold (22).
        final FakeWeaponContext critCtx = new FakeWeaponContext(fakeWorld(), runningSession());
        final FakeZombie crit = critCtx.spawn("Crit", 0.0, 0.0, 0.0, 0.6, 1.95, 100.0);
        final Vector upAim = new Vector(0.0, 0.1, 1.0).normalize();
        check(CombatRules.isCriticalShot(upAim.getY()), "upward Zapper aim rolls a critical");
        fireZapper(critCtx, WeaponType.ZAPPER, crit, upAim);
        eq(4, critCtx.damageTargets.size(), "critical Zapper still lands 4 hits on a lone survivor");
        for (int i = 0; i < 4; i++) {
            close(18.0, critCtx.damageAmounts.get(i), "critical bounce " + i + " deals 1.5 x 12 = 18");
            close(18.0, critCtx.damageBypasses.get(i), "critical bounce " + i + " bypasses armor with its full 18");
        }
        for (final long base : critCtx.goldBaseAmounts) {
            eq(22L, base, "critical per-hit gold is 15 x 1.5 = 22");
        }
        eq(List.of(88L), critCtx.feedbackGold, "4 x 22 = 88 critical gold");
        eq(List.of(Boolean.TRUE), critCtx.feedbackCritical, "gold feedback carries the critical flag");
        close(28.0, crit.health, "Crit: 100 - 4 x 18 = 28 HP");

        // 9) No primary under the crosshair: unchanged -- only the aim tracer.
        final FakeWeaponContext missCtx = new FakeWeaponContext(fakeWorld(), runningSession());
        missCtx.spawn("Bystander", 0.0, 0.0, 0.0, 0.6, 1.95, 100.0);
        fireZapper(missCtx, WeaponType.ZAPPER, null, aim);
        eq(1, missCtx.tracerTo.size(), "missed Zapper shot draws one aim tracer");
        eq(0, missCtx.damageTargets.size(), "missed Zapper shot deals no damage");
        eq(0, missCtx.goldBaseAmounts.size(), "missed Zapper shot pays no gold");
        eq(0, missCtx.feedbackGold.size(), "missed Zapper shot posts no gold feedback");
        eq(0, missCtx.chainSounds.size(), "missed Zapper shot plays no discharge sound");
    }
}
