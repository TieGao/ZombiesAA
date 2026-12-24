package io.github.zombiesaa.game;
import io.github.zombiesaa.runtime.weapon.MultiHitscanBehavior;
import io.github.zombiesaa.runtime.RuntimeSupport;
import io.github.zombiesaa.core.session.GameSession;
import io.github.zombiesaa.core.session.GamePlayer;
import io.github.zombiesaa.core.session.GameFeedbackText;
import io.github.zombiesaa.core.session.CombatRules;

import io.github.zombiesaa.core.content.ArmorTier;
import io.github.zombiesaa.core.content.PowerUpType;
import io.github.zombiesaa.hud.HudManager;
import io.github.zombiesaa.weapon.BurstSoundRules;
import io.github.zombiesaa.weapon.HeldFireCadence;
import io.github.zombiesaa.weapon.WeaponItemFactory;
import io.github.zombiesaa.core.content.WeaponType;
import io.github.zombiesaa.zombie.DamageReductionRules;
import io.github.zombiesaa.zombie.InstaKillRules;
import io.github.zombiesaa.core.content.ZombieKind;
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
 * Split from {@code M3FeatureSelfTest} during the 2026-12-21 src cleanup;
 * same assertions, same PASS accounting.
 */
public final class WeaponCombatSelfTest {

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

    /**
     * 2026-12-20 10:53 user feedback: "手枪超进化后 二连发应当有两次音效
     * 实机听感只有一次". Every follow-up round of a burst now plays at full
     * volume with a progressively lower pitch, and the rounds are spaced
     * 2 ticks (100 ms) apart instead of 1 tick (50 ms).
     */
    private static void testBurstSounds() {
        eq(2L, RuntimeSupport.MULTI_SHOT_BURST_TICKS,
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
        check(io.github.zombiesaa.runtime.weapon.MultiHitscanBehavior.shouldContinueBurst(
                        true, false, true, false),
                "burst continues while session RUNNING, not cleaning, online, not downed");
        check(io.github.zombiesaa.runtime.weapon.MultiHitscanBehavior.shouldContinueBurst(
                        true, false, true, false),
                "burst continuation never depends on the held weapon (hotbar switch allowed)");
        check(!io.github.zombiesaa.runtime.weapon.MultiHitscanBehavior.shouldContinueBurst(
                        false, false, true, false), "burst stops when the session is no longer RUNNING");
        check(!io.github.zombiesaa.runtime.weapon.MultiHitscanBehavior.shouldContinueBurst(
                        true, true, true, false), "burst stops during session cleanup");
        check(!io.github.zombiesaa.runtime.weapon.MultiHitscanBehavior.shouldContinueBurst(
                        true, false, false, false), "burst stops when the player is offline");
        check(!io.github.zombiesaa.runtime.weapon.MultiHitscanBehavior.shouldContinueBurst(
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

    private static GameSession running(final GamePlayer... players) {
        final GameSession session = new GameSession("aa", players);
        check(session.markRunning(), "session becomes RUNNING");
        return session;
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
     * 2026-12-24 stacked critical model:
     * (1) original directionY >= 0.03 upward rule (unchanged);
     * (2) head-region hit on ANY height (top 30% <= 1.40 m, top 15% above 1.40 m);
     * (3) slime / magma cube hit strictly above centerY + 0.5 -> guaranteed crit.
     */
    private static void testLowTargetHeadshotRules() {
        final CombatRules.BoxBounds baby = new CombatRules.BoxBounds(
                -0.15, 0.0, -0.15, 0.15, 0.975, 0.15);
        final CombatRules.BoxBounds adult = new CombatRules.BoxBounds(
                -0.30, 0.0, -0.30, 0.30, 1.95, 0.30);
        final CombatRules.BoxBounds boundaryLow = new CombatRules.BoxBounds(
                -0.3, 0.0, -0.3, 0.3, 1.40, 0.3);
        final CombatRules.BoxBounds boundaryTall = new CombatRules.BoxBounds(
                -0.3, 0.0, -0.3, 0.3, 1.41, 0.3);

        check(baby.valid() && Math.abs(baby.height() - 0.975) < 1e-9, "baby BoxBounds valid with 0.975 height");
        close(0.4875, baby.centerY(), "BoxBounds.centerY is vertical midpoint");

        // Short target head zone: top 30%. Boundary height 1.40 -> headMin = 0.98.
        check(CombatRules.isHeadshotZone(0.975, baby), "top of baby box is in head zone");
        check(CombatRules.isHeadshotZone(0.85, baby), "mid-head 0.85 is in baby head zone");
        check(CombatRules.isHeadshotZone(0.6825, baby), "baby head-zone lower boundary 0.6825 included");
        check(!CombatRules.isHeadshotZone(0.6824, baby), "just below 0.6825 is body, not head");
        check(!CombatRules.isHeadshotZone(0.9751, baby), "point above box maxY is not a head hit");
        check(!CombatRules.isHeadshotZone(0.30, baby), "baby legs at 0.30 are body, not head");
        check(!CombatRules.isHeadshotZone(Double.NaN, baby), "NaN hitY is never a headshot");
        check(CombatRules.isHeadshotZone(0.98, boundaryLow), "1.40 m box still uses 30% head zone (0.98)");
        check(!CombatRules.isHeadshotZone(0.97, boundaryLow), "1.40 m box rejects 0.97 below 30% zone");

        // Taller target head zone: top 15%. Adult 1.95 -> headMin = 1.6575 (above eye 1.62).
        check(!CombatRules.isHeadshotZone(1.19, boundaryTall), "1.41 m box switches to 15% zone (rejects 1.19)");
        check(CombatRules.isHeadshotZone(1.20, boundaryTall), "1.41 m box accepts crown point 1.20 in 15% zone");
        check(CombatRules.isHeadshotZone(1.6575, adult), "adult crown boundary 1.6575 in head zone");
        check(!CombatRules.isHeadshotZone(1.62, adult), "adult eye height 1.62 is below 15% crown zone");
        check(CombatRules.isHeadshotZone(1.85, adult), "adult forehead 1.85 in head zone");

        // Stacked critical rule: direction OR head OR slime.
        check(CombatRules.isCriticalShot(-0.19, 0.88, baby),
                "downward head shot on baby zombie is critical");
        check(!CombatRules.isCriticalShot(-0.19, 0.30, baby),
                "downward body shot on baby zombie is NOT critical");
        check(CombatRules.isCriticalShot(0.03, 0.10, baby),
                "upward direction (original CRIT_MIN_AIM_Y = 0.03) on legs still crits");
        check(CombatRules.isCriticalShot(-0.45, 1.85, adult),
                "HIGH-GROUND downward head shot on standing zombie now crits (stacked rule)");
        check(!CombatRules.isCriticalShot(-0.45, 0.50, adult),
                "high-ground downward BODY shot on standing zombie is still non-crit");
        check(!CombatRules.isCriticalShot(0.0, 1.62, adult),
                "level shot at adult eye level 1.62 keeps original non-crit rule");
        check(CombatRules.isCriticalShot(0.05, 1.0, adult),
                "upward shot on adult body still crits");

        // Slime / Magma Cube rule: strictly above centerY + 0.5.
        final CombatRules.BoxBounds bigCube = new CombatRules.BoxBounds(
                -2.295, 0.0, -2.295, 2.295, 4.59, 2.295); // centerY 2.295, threshold 2.795, headMin 3.9015
        close(2.295, bigCube.centerY(), "big cube centerY = 2.295");
        check(!CombatRules.isSlimeAboveCenterCrit(2.795, bigCube),
                "exactly centerY + 0.5 is NOT strictly above (大于中心0.5)");
        check(CombatRules.isSlimeAboveCenterCrit(2.7951, bigCube), "centerY + 0.5001 is above center + 0.5");
        check(!CombatRules.isSlimeAboveCenterCrit(2.6, bigCube), "hit below center + 0.5 is not slime crit");
        check(!CombatRules.isSlimeAboveCenterCrit(4.7, bigCube), "point above cube maxY does not count");
        check(CombatRules.isCriticalShot(-0.5, 3.2, bigCube, true),
                "slime hit at 3.2 (> center+0.5=2.795, below head zone 3.9015, downward) crits");
        check(!CombatRules.isCriticalShot(-0.5, 3.2, bigCube, false),
                "same point/direction on non-slime target is NOT crit (slime rule is specific)");
        check(!CombatRules.isCriticalShot(-0.5, 1.0, bigCube, true),
                "slime hit below center+0.5 and outside head zone still needs upward direction");

        // Small split slime (0.51 m tall): center+0.5 lies above maxY, so head zone still serves it.
        final CombatRules.BoxBounds smallSlime = new CombatRules.BoxBounds(
                -0.255, 0.0, -0.255, 0.255, 0.51, 0.255);
        check(!CombatRules.isSlimeAboveCenterCrit(0.5, smallSlime),
                "tiny 0.51 m slime cannot satisfy center+0.5 inside its box");
        check(CombatRules.isCriticalShot(-0.2, 0.45, smallSlime, true),
                "tiny slime still crits via its 30% head zone");

        // Ray / unexpanded-box entry height.
        final Vector toHead = new Vector(0.0, 0.88 - 1.62, 4.0);
        final Vector norm = toHead.clone().normalize();
        final double entryScaled = CombatRules.rayBoxEntryY(
                0.0, 1.62, -4.0, toHead.getX(), toHead.getY(), toHead.getZ(), baby, 32.0);
        final double entryUnit = CombatRules.rayBoxEntryY(
                0.0, 1.62, -4.0, norm.getX(), norm.getY(), norm.getZ(), baby, 32.0);
        check(Double.isFinite(entryScaled) && Math.abs(entryScaled - entryUnit) < 1e-9,
                "rayBoxEntryY normalises direction internally");
        check(entryUnit >= 0.6825 && entryUnit <= 0.975,
                "aiming at baby head 0.88 enters real box inside head zone: " + entryUnit);
        check(Double.isNaN(CombatRules.rayBoxEntryY(0.0, 1.62, -4.0, 0.0, 0.0, 1.0, baby, 32.0)),
                "horizontal ray above baby maxY misses unexpanded box (NaN)");
        check(Double.isNaN(CombatRules.rayBoxEntryY(0.0, 1.62, -4.0, 0.0, 0.0, 1.0, baby, 2.0)),
                "ray entering box beyond maxDistance returns NaN");
        close(0.80, CombatRules.rayBoxEntryY(0.0, 0.80, 0.0, 0.0, -1.0, 0.0, baby, 32.0),
                "origin inside box uses its own Y as entry point");

        // Spread pellets around a downward aim on a baby still mix head crits and body non-crits.
        int critPellets = 0;
        int bodyPellets = 0;
        for (int i = 0; i <= 16; i++) {
            final double dy = -0.70 - i * 0.05;
            final double dirY = dy / Math.sqrt(dy * dy + 9.0);
            final double entryY = CombatRules.rayBoxEntryY(
                    0.0, 1.62, -3.0, 0.0, dy, 3.0, baby, 32.0);
            if (Double.isNaN(entryY)) {
                continue;
            }
            check(entryY >= baby.minY() && entryY <= baby.maxY(),
                    "entry point of intersecting pellet ray lies on box: " + entryY);
            if (CombatRules.isCriticalShot(dirY, entryY, baby, false)) {
                critPellets++;
            } else {
                bodyPellets++;
            }
        }
        check(critPellets > 0 && bodyPellets > 0,
                "downward shotgun-style fan on baby mixes head-crit and body non-crit pellets: crit="
                        + critPellets + " body=" + bodyPellets);
    }

    public static void main(final String[] args) throws Exception {
        testCombatRules();
        testInstaKillGold();
        testSkillGoldAndFeedbackText();
        testInstaKillImmunityAndArmorReduction();
        testPerProjectileCritical();
        testBurstSounds();
        testLowTargetHeadshotRules();
        System.out.println("WEAPON_COMBAT_SELFTEST_PASS=" + passed);
    }
}
