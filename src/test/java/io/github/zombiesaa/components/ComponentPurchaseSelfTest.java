package io.github.zombiesaa.components;

import io.github.zombiesaa.components.ArmorTier;
import io.github.zombiesaa.components.AmmoRefillRules;
import io.github.zombiesaa.components.ComponentHologramText;
import io.github.zombiesaa.components.ComponentType;
import io.github.zombiesaa.components.LuckyChestClaimRules;
import io.github.zombiesaa.components.LuckyReward;
import io.github.zombiesaa.components.PerkType;
import io.github.zombiesaa.components.PowerUpPickupFeedback;
import io.github.zombiesaa.components.PowerUpScheduleRules;
import io.github.zombiesaa.components.PowerUpType;
import io.github.zombiesaa.components.SkillType;
import io.github.zombiesaa.components.TeamService;
import io.github.zombiesaa.components.WeaponShopRules;
import io.github.zombiesaa.map.AARegions;
import io.github.zombiesaa.map.BlockPos;
import io.github.zombiesaa.map.ComponentDefinition;
import io.github.zombiesaa.map.ComponentDisplayRules;
import io.github.zombiesaa.map.MapDefinition;
import io.github.zombiesaa.map.MapLoader;
import io.github.zombiesaa.map.VendingInteractionRules;
import io.github.zombiesaa.weapon.WeaponState;
import io.github.zombiesaa.weapon.WeaponFamily;
import io.github.zombiesaa.weapon.WeaponType;
import io.github.zombiesaa.i18n.TextLang;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;
import io.github.zombiesaa.game.*;
import io.github.zombiesaa.game.GamePlayerTestSupport;

/**
 * Split from {@code M4ComponentSelfTest} during the 2026-12-21 src cleanup;
 * same assertions, same PASS accounting.
 */
public final class ComponentPurchaseSelfTest {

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

    private static void eq(final double expected, final double actual, final String name) {
        if (Math.abs(expected - actual) > 0.0001) {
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
            throw new AssertionError("FAIL: " + name + " threw " + thrown.getClass().getName(), thrown);
        }
        throw new AssertionError("FAIL: " + name + " did not throw " + expected.getName());
    }

    private static UUID id(final int n) {
        return new UUID(0L, 10_000L + n);
    }

    private static GameSession running(final GamePlayer... players) {
        final GameSession session = new GameSession("aa", players);
        check(session.markRunning(), "session enters RUNNING for test");
        return session;
    }

    private static void testComponentData() {
        eq(7L, ArmorTier.values().length, "seven AA armor tiers");
        eq(ArmorTier.LEATHER_SET, ArmorTier.next(null), "first armor purchase is Leather");
        eq(ArmorTier.GOLD_SET, ArmorTier.next(ArmorTier.LEATHER_SET), "Leather -> Gold");
        eq(ArmorTier.DIAMOND_BOOTS, ArmorTier.next(ArmorTier.IRON_SET), "Iron -> Diamond Boots");
        eq(null, ArmorTier.next(ArmorTier.DIAMOND_CHESTPLATE), "Diamond Chestplate is final");
        eq(500L, ArmorTier.LEATHER_SET.getCost(), "Leather 500");
        eq(1_000L, ArmorTier.GOLD_SET.getCost(), "Gold 1000");
        eq(2_000L, ArmorTier.IRON_SET.getCost(), "Iron 2000");
        eq(5_000L, ArmorTier.DIAMOND_BOOTS.getCost(), "Diamond boots 5000");
        eq(10_000L, ArmorTier.DIAMOND_HELMET.getCost(), "Diamond helmet 10000");
        eq(20_000L, ArmorTier.DIAMOND_LEGGINGS.getCost(), "Diamond leggings 20000");
        eq(100_000L, ArmorTier.DIAMOND_CHESTPLATE.getCost(), "Diamond chestplate 100000");
        eq(7L, ArmorTier.DIAMOND_CHESTPLATE.getOrder(), "last armor order 7");
        eq(ArmorTier.GOLD_SET, ArmorTier.byId("gold_set"), "armor byId");
        eq(null, ArmorTier.byId("diamond"), "armor byId rejects unknown");

        eq(5L, PerkType.values().length, "five AA vending-machine perks");
        eq(500L, PerkType.SPEED.costForNextTier(0), "Speed 500");
        eq(1_000L, PerkType.FROZEN_BULLETS.costForNextTier(0), "Frozen Bullets 1000");
        eq(1_000L, PerkType.QUICK_FIRE.costForNextTier(0), "Quick Fire 1000");
        eq(500L, PerkType.QUICK_REVIVE.costForNextTier(0), "Quick Revive 500");
        long extraHealthTotal = 0L;
        for (int tier = 0; tier < PerkType.MAX_EXTRA_HEALTH_TIER; tier++) {
            final long cost = PerkType.EXTRA_HEALTH.costForNextTier(tier);
            check(cost > 0L, "Extra Health tier " + (tier + 1) + " has a positive price");
            extraHealthTotal += cost;
        }
        eq(388_500L, extraHealthTotal, "Extra Health ten-tier total");
        eq(-1L, PerkType.EXTRA_HEALTH.costForNextTier(10), "Extra Health tier 10 is capped");
        eq(500L, PerkType.EXTRA_HEALTH.costForNextTier(0), "Extra Health first tier 500");
        eq(1_000L, PerkType.EXTRA_HEALTH.costForNextTier(1), "Extra Health second tier 1000");
        eq(100_000L, PerkType.EXTRA_HEALTH.costForNextTier(9), "Extra Health tenth tier 100000");
        eq(PerkType.QUICK_FIRE, PerkType.byId("quick_fire"), "perk byId");
        eq(null, PerkType.byId("golden_bullets"), "Golden Bullets is not an AA vending perk");

        eq(1_000L, TeamService.AMMO_SUPPLY.getBaseCost(), "Ammo Supply 1000");
        eq(2_000L, TeamService.FULL_REVIVE.getBaseCost(), "Full Revive 2000");
        eq(3_000L, TeamService.DRAGONS_WRATH.getBaseCost(), "Dragon's Wrath base 3000");

        eq(10_000L, PowerUpType.INSTA_KILL.getDurationMillis(), "Insta Kill 10s");
        eq(30_000L, PowerUpType.DOUBLE_GOLD.getDurationMillis(), "Double Gold 30s");
        eq(20_000L, PowerUpType.SHOPPING_SPREE.getDurationMillis(), "Shopping Spree 20s");
        check(PowerUpType.INSTA_KILL.isTimed(), "Insta Kill is timed");
        check(!PowerUpType.MAX_AMMO.isTimed(), "Max Ammo is instant");
        check(PowerUpType.BONUS_GOLD.isOncePerGame(), "Bonus Gold is once per game");
        check(!PowerUpType.CARPENTER.isOncePerGame(), "Carpenter is not once per game");
        eq(PowerUpType.DOUBLE_GOLD, PowerUpType.byId("double_gold"), "power-up byId");
        eq(null, PowerUpType.byId("nope"), "power-up byId rejects unknown");

        eq(30_000L, SkillType.HEAL.getCooldownMillis(), "Heal cooldown 30s");
        eq(20_000L, SkillType.LIGHTNING_ROD.getCooldownMillis(), "Lightning Rod cooldown 20s");
        eq(SkillType.HEAL, SkillType.byId("heal"), "skill byId");

        final LuckyReward weapon = LuckyReward.parse("weapon:rifle");
        eq(LuckyReward.Kind.WEAPON, weapon.kind(), "lucky weapon kind");
        eq("weapon:rifle", weapon.token(), "lucky weapon token round-trip");
        eq("weapon:puncher", LuckyReward.parse("weapon:puncher").token(),
                "lucky pool accepts the melee Puncher family");
        final LuckyReward skill = LuckyReward.parse("skill:lightning_rod");
        eq(LuckyReward.Kind.SKILL, skill.kind(), "lucky skill kind");
        eq("skill:lightning_rod", skill.token(), "lucky skill token round-trip");
        expectThrows(IllegalArgumentException.class, () -> LuckyReward.parse("rifle"), "lucky token needs prefix");
        expectThrows(IllegalArgumentException.class, () -> LuckyReward.parse("weapon:knife"),
                "lucky pool rejects melee weapon");
        expectThrows(IllegalArgumentException.class, () -> LuckyReward.parse("skill:unknown"),
                "lucky pool rejects unknown skill");
    }

    private static void testPlayerM4State() {
        final GamePlayer p = new GamePlayer(id(1), "Ann");
        eq(null, p.getArmorTier(), "new player has no armor");
        check(p.getPerks().isEmpty(), "new player has no perks");
        eq(0, p.getExtraHealthTier(), "new player Extra Health tier 0");
        eq(20.0, p.getMaxHealth(), "base max health 20");
        eq(1_500L, p.getReviveDurationMillis(), "base revive time 1500ms");
        eq(500L, p.getFireIntervalMillis(WeaponType.PISTOL), "base pistol interval 500ms");
        eq(0L, p.getSkillCooldownRemainingMillis(1000L), "no skill means no cooldown");
        check(!p.isSkillReady(1000L), "no skill is not ready");

        check(p.grantPerk(PerkType.SPEED), "grant Speed");
        check(p.hasPerk(PerkType.SPEED), "has Speed");
        check(!p.grantPerk(PerkType.SPEED), "duplicate Speed is rejected");
        check(p.grantPerk(PerkType.QUICK_FIRE), "grant Quick Fire");
        eq(400L, p.getFireIntervalMillis(WeaponType.PISTOL), "Quick Fire pistol 500 -> 400ms");
        eq(160L, p.getFireIntervalMillis(WeaponType.RIFLE), "Quick Fire rifle 200 -> 160ms");
        eq(1_120L, p.getFireIntervalMillis(WeaponType.SHOTGUN), "Quick Fire shotgun 1400 -> 1120ms");
        eq(500L, p.getFireIntervalMillis(WeaponType.KNIFE), "Quick Fire leaves Knife 500ms unchanged");
        check(p.grantPerk(PerkType.QUICK_REVIVE), "grant Quick Revive");
        eq(300L, p.getReviveDurationMillis(), "Quick Revive 300ms");

        for (int i = 0; i < PerkType.MAX_EXTRA_HEALTH_TIER; i++) {
            check(p.grantPerk(PerkType.EXTRA_HEALTH), "grant Extra Health tier " + (i + 1));
            eq(20.0 + 4.0 * (i + 1), p.getMaxHealth(),
                    "Extra Health tier " + (i + 1) + " = " + (24 + 4 * i) + " HP");
        }
        eq(10, p.getExtraHealthTier(), "Extra Health reaches tier 10");
        eq(60.0, p.getMaxHealth(), "Extra Health tier 10 = 60 HP (20 base + 10 x 4)");
        check(!p.grantPerk(PerkType.EXTRA_HEALTH), "Extra Health cannot exceed tier 10");
        eq(60.0, p.getMaxHealth(), "capped Extra Health stays 60 HP");

        p.setSkill(SkillType.HEAL);
        check(p.isSkillReady(1000L), "new Heal is ready");
        p.startSkillCooldown(1000L);
        check(!p.isSkillReady(1000L), "Heal not ready immediately after use");
        eq(30_000L, p.getSkillCooldownRemainingMillis(1000L), "Heal cooldown 30s");
        eq(1L, p.getSkillCooldownRemainingMillis(30_999L), "Heal has 1ms left before deadline");
        check(p.isSkillReady(31_000L), "Heal ready exactly at deadline");
        p.setSkill(SkillType.LIGHTNING_ROD);
        check(p.isSkillReady(31_000L), "replacing skill clears its cooldown");

        GamePlayerTestSupport.setArmorTier(p, ArmorTier.DIAMOND_BOOTS);
        check(p.markDowned(), "mark downed");
        // task-41: going down keeps ALL perks / Extra Health tiers (the player
        // is only waiting for a revive); the wipe happens on DEAD (markDead),
        // the Team Machine Full Revive, or an explicit clearPerks().
        check(p.hasPerk(PerkType.SPEED) && p.hasPerk(PerkType.QUICK_FIRE)
                && p.hasPerk(PerkType.QUICK_REVIVE), "going down keeps all perks");
        eq(10, p.getExtraHealthTier(), "going down keeps Extra Health tier 10");
        eq(60.0, p.getMaxHealth(), "going down keeps max health 60");
        eq(400L, p.getFireIntervalMillis(WeaponType.PISTOL), "going down keeps Quick Fire (400ms)");
        eq(300L, p.getReviveDurationMillis(), "going down keeps Quick Revive (300ms)");
        eq(ArmorTier.DIAMOND_BOOTS, p.getArmorTier(), "going down keeps purchased armor");
        eq(SkillType.LIGHTNING_ROD, p.getSkill(), "going down keeps the skill (source notes pending)");
        check(p.revive(), "revive downed player");
        check(!p.isDowned(), "revived player is alive");
        check(p.hasPerk(PerkType.SPEED) && p.getExtraHealthTier() == 10,
                "teammate revive keeps perks and Extra Health");
        check(!p.revive(), "reviving an alive player is a no-op");
        check(p.markDowned(), "down again for the DEAD-wipe check");
        check(p.markDead(), "downed -> DEAD when the 25s revive window expires");
        check(p.getPerks().isEmpty(), "DEAD clears all perks");
        eq(0, p.getExtraHealthTier(), "DEAD resets Extra Health tier");
        eq(20.0, p.getMaxHealth(), "DEAD returns max health to 20");
        eq(500L, p.getFireIntervalMillis(WeaponType.PISTOL), "DEAD removes Quick Fire");
        eq(ArmorTier.DIAMOND_BOOTS, p.getArmorTier(), "DEAD keeps purchased armor");
        eq(SkillType.LIGHTNING_ROD, p.getSkill(), "DEAD keeps the skill");
    }

    private static void testPowerSwitchAndArmor() {
        final GamePlayer p = new GamePlayer(id(2), "Bea");
        final GameSession s = new GameSession("aa", p);
        eq(GameSession.PowerSwitchOutcome.NOT_RUNNING, s.activatePower(), "power switch needs RUNNING");
        eq(GameSession.PurchaseOutcome.NOT_RUNNING, s.tryBuyNextArmor(p.getUuid()).outcome(),
                "armor purchase needs RUNNING");
        check(s.markRunning(), "mark RUNNING");
        eq(GameSession.PowerSwitchOutcome.ACTIVATED, s.activatePower(), "power switch activates once");
        check(s.isPowerOn(), "power flag is on");
        eq(GameSession.PowerSwitchOutcome.ALREADY_ON, s.activatePower(), "second power switch is a no-op");

        eq(GameSession.PurchaseOutcome.UNKNOWN_PLAYER, s.tryBuyNextArmor(id(999)).outcome(),
                "armor unknown player");
        eq(GameSession.PurchaseOutcome.INSUFFICIENT_GOLD, s.tryBuyNextArmor(p.getUuid()).outcome(),
                "armor insufficient gold");
        eq(null, p.getArmorTier(), "failed armor purchase grants nothing");
        eq(0L, p.getGold(), "failed armor purchase charges nothing");

        p.addGold(138_500L);
        ArmorTier expected = null;
        for (final ArmorTier tier : ArmorTier.values()) {
            final GameSession.ArmorPurchaseResult result = s.tryBuyNextArmor(p.getUuid());
            eq(GameSession.PurchaseOutcome.PURCHASED, result.outcome(), "buy armor " + tier.getId());
            eq(tier, result.tier(), "bought expected tier " + tier.getId());
            eq(tier.getCost(), result.cost(), "armor cost " + tier.getId());
            eq(tier, p.getArmorTier(), "player armor updated to " + tier.getId());
            expected = tier;
        }
        eq(ArmorTier.DIAMOND_CHESTPLATE, expected, "last armor tier bought");
        eq(0L, p.getGold(), "armor ladder consumes exactly 138500 G");
        final GameSession.ArmorPurchaseResult maxed = s.tryBuyNextArmor(p.getUuid());
        eq(GameSession.PurchaseOutcome.MAX_TIER, maxed.outcome(), "armor ladder caps at diamond chestplate");
        eq(0L, maxed.cost(), "maxed armor costs nothing");
        eq(0L, p.getGold(), "maxed armor does not change gold");
    }

    private static void testPerks() {
        final GamePlayer p = new GamePlayer(id(3), "Cal");
        final GameSession s = running(p);
        eq(GameSession.PurchaseOutcome.INVALID, s.tryBuyPerk(p.getUuid(), null).outcome(),
                "null perk is invalid");
        eq(GameSession.PurchaseOutcome.UNKNOWN_PLAYER, s.tryBuyPerk(id(999), PerkType.SPEED).outcome(),
                "unknown player perk purchase");
        eq(GameSession.PurchaseOutcome.INSUFFICIENT_GOLD,
                s.tryBuyPerk(p.getUuid(), PerkType.SPEED).outcome(), "insufficient gold for Speed");
        check(!p.hasPerk(PerkType.SPEED), "failed perk purchase grants nothing");

        p.addGold(1_000_000L);
        final GameSession.PerkPurchaseResult speed = s.tryBuyPerk(p.getUuid(), PerkType.SPEED);
        eq(GameSession.PurchaseOutcome.PURCHASED, speed.outcome(), "buy Speed");
        eq(500L, speed.cost(), "Speed costs 500");
        check(p.hasPerk(PerkType.SPEED), "Speed owned");
        final long afterSpeed = p.getGold();
        eq(GameSession.PurchaseOutcome.ALREADY_OWNED, s.tryBuyPerk(p.getUuid(), PerkType.SPEED).outcome(),
                "duplicate Speed rejected");
        eq(afterSpeed, p.getGold(), "duplicate Speed charges nothing");
        eq(GameSession.PurchaseOutcome.PURCHASED, s.tryBuyPerk(p.getUuid(), PerkType.FROZEN_BULLETS).outcome(),
                "buy Frozen Bullets");
        eq(GameSession.PurchaseOutcome.PURCHASED, s.tryBuyPerk(p.getUuid(), PerkType.QUICK_FIRE).outcome(),
                "buy Quick Fire");
        eq(GameSession.PurchaseOutcome.PURCHASED, s.tryBuyPerk(p.getUuid(), PerkType.QUICK_REVIVE).outcome(),
                "buy Quick Revive");
        check(p.hasPerk(PerkType.FROZEN_BULLETS) && p.hasPerk(PerkType.QUICK_FIRE)
                && p.hasPerk(PerkType.QUICK_REVIVE), "all non-tiered perks owned");

        for (int tier = 1; tier <= PerkType.MAX_EXTRA_HEALTH_TIER; tier++) {
            final GameSession.PerkPurchaseResult result = s.tryBuyPerk(p.getUuid(), PerkType.EXTRA_HEALTH);
            eq(GameSession.PurchaseOutcome.PURCHASED, result.outcome(), "buy Extra Health tier " + tier);
            eq(tier, result.tier(), "Extra Health result tier " + tier);
            eq(tier, p.getExtraHealthTier(), "player Extra Health tier " + tier);
            eq(20.0 + 4.0 * tier, p.getMaxHealth(),
                    "Extra Health purchase tier " + tier + " = " + (20 + 4 * tier) + " HP");
        }
        eq(60.0, p.getMaxHealth(), "Extra Health tier 10 max health 60 (20 + 10 x 4)");
        final long afterAll = p.getGold();
        final GameSession.PerkPurchaseResult capped = s.tryBuyPerk(p.getUuid(), PerkType.EXTRA_HEALTH);
        eq(GameSession.PurchaseOutcome.MAX_TIER, capped.outcome(), "Extra Health tier 11 rejected");
        eq(0L, capped.cost(), "capped Extra Health costs nothing");
        eq(afterAll, p.getGold(), "capped Extra Health charges nothing");
        eq(1_000_000L - 3_000L - 388_500L, afterAll, "perk purchases charge exact AA prices");

        final GameSession notRunning = new GameSession("aa", new GamePlayer(id(4), "Dee"));
        eq(GameSession.PurchaseOutcome.NOT_RUNNING,
                notRunning.tryBuyPerk(id(4), PerkType.SPEED).outcome(), "perk purchase needs RUNNING");
    }

    private static void testAmmoRefillRules() {
        // Flat round rate: 400 / 500 / 600 G for R1–20 / R21–40 / R41+.
        eq(400L, AmmoRefillRules.costForRound(1), "ammo refill R1 = 400 G");
        eq(400L, AmmoRefillRules.costForRound(20), "ammo refill R20 = 400 G");
        eq(500L, AmmoRefillRules.costForRound(21), "ammo refill R21 = 500 G");
        eq(500L, AmmoRefillRules.costForRound(40), "ammo refill R40 = 500 G");
        eq(600L, AmmoRefillRules.costForRound(41), "ammo refill R41 = 600 G");
        eq(600L, AmmoRefillRules.costForRound(60), "ammo refill R60 = 600 G");
        eq(600L, AmmoRefillRules.costForRound(100), "ammo refill R100 = 600 G");
        eq(400L, AmmoRefillRules.costForRound(0), "ammo refill unstarted round falls in the first bracket");
        eq(400L, AmmoRefillRules.costForRound(-5), "negative round falls in the first bracket");
        eq(400L, AmmoRefillRules.EARLY_ROUND_COST, "early bracket constant is 400 G");
        eq(500L, AmmoRefillRules.MID_ROUND_COST, "mid bracket constant is 500 G");
        eq(600L, AmmoRefillRules.LATE_ROUND_COST, "late bracket constant is 600 G");
        eq(400L, AmmoRefillRules.WEAPON_SHOP_REFILL_COST,
                "weapon shop ammo refill is a flat 400 G, independent of the round");

        // 2026-12-19 latest feedback: every firearm family is eligible now —
        // Rifle / Shotgun and their Ultimate forms are no longer excluded.
        check(!AmmoRefillRules.isEligible(null), "null weapon is not eligible for the generic ammo point");
        check(AmmoRefillRules.isEligible(WeaponType.PISTOL), "Pistol is eligible for the generic ammo point");
        check(AmmoRefillRules.isEligible(WeaponType.PISTOL_ULTIMATE), "Ultimate Pistol is eligible");
        check(AmmoRefillRules.isEligible(WeaponType.RIFLE), "Rifle is eligible for the generic ammo point");
        check(AmmoRefillRules.isEligible(WeaponType.RIFLE_ULTIMATE), "Ultimate Rifle is eligible");
        check(AmmoRefillRules.isEligible(WeaponType.SHOTGUN), "Shotgun is eligible for the generic ammo point");
        check(AmmoRefillRules.isEligible(WeaponType.SHOTGUN_ULTIMATE), "Ultimate Shotgun is eligible");
        check(AmmoRefillRules.isEligible(WeaponType.FLAMETHROWER), "Flamethrower is eligible");
        check(AmmoRefillRules.isEligible(WeaponType.FLAMETHROWER_ULTIMATE), "Ultimate Flamethrower is eligible");
        check(AmmoRefillRules.isEligible(WeaponType.GOLD_DIGGER_V), "Gold Digger V is eligible");
        check(AmmoRefillRules.isEligible(WeaponType.ZAPPER_ULTIMATE), "Ultimate Zapper is eligible");
        check(AmmoRefillRules.isEligible(WeaponType.RAINBOW_RIFLE_III), "Rainbow Rifle III is eligible");
        check(AmmoRefillRules.isEligible(WeaponType.DOUBLE_BARREL_SHOTGUN_III),
                "Double Barrel Shotgun III is eligible");
        check(!AmmoRefillRules.isEligible(WeaponType.KNIFE), "Knife is melee and never needs ammo");
        check(!AmmoRefillRules.isEligible(WeaponType.PUNCHER), "Puncher is melee and never needs ammo");
        check(!AmmoRefillRules.isEligible(WeaponType.PUNCHER_UPGRADED), "Upgraded Puncher is melee too");
        for (final WeaponType type : WeaponType.values()) {
            eq(type.isFirearm(), AmmoRefillRules.isEligible(type),
                    "generic ammo eligibility is exactly 'is a firearm' for " + type.getId());
        }

        final WeaponState pistol = new WeaponState(WeaponType.PISTOL);
        check(!AmmoRefillRules.needsRefill(pistol), "fresh pistol needs no refill");
        check(!AmmoRefillRules.needsRefill(null), "null state needs no refill");
        check(!AmmoRefillRules.needsRefill(new WeaponState(WeaponType.KNIFE)), "knife never needs refill");
        pistol.tryFire(0L);
        check(AmmoRefillRules.needsRefill(pistol), "pistol after one shot needs refill");
        pistol.refill();
        check(!AmmoRefillRules.needsRefill(pistol), "refilled pistol needs no refill");

        final WeaponState rifle = new WeaponState(WeaponType.RIFLE);
        rifle.tryFire(0L);
        check(AmmoRefillRules.needsRefill(rifle), "spent rifle state needs a refill (weapon shops use this rule)");

        // Reserve-only loss: fire once, reload to a full magazine, reserve is down one.
        final WeaponState reserveDrained = new WeaponState(WeaponType.RIFLE);
        reserveDrained.tryFire(0L);
        check(reserveDrained.beginReload(0L), "rifle begins reload");
        check(reserveDrained.tick(WeaponType.RIFLE.getReloadMillis()), "rifle reload settles");
        eq(WeaponType.RIFLE.getMagazineSize(), reserveDrained.getAmmoInMagazine(),
                "rifle magazine full after reload");
        eq(WeaponType.RIFLE.getReserveAmmo() - 1, reserveDrained.getReserveAmmo(),
                "rifle reserve drained by one round");
        check(AmmoRefillRules.needsRefill(reserveDrained),
                "a full magazine with a drained reserve still needs a refill");

        // Individual Weapon Refill: only the held firearm is the refill target.
        final GamePlayer holder = new GamePlayer(id(31), "Holder");
        eq(holder.getRifle(), AmmoRefillRules.heldRefillTarget(WeaponType.RIFLE, holder),
                "holding a Rifle targets only the Rifle state");
        eq(holder.getShotgun(), AmmoRefillRules.heldRefillTarget(WeaponType.SHOTGUN, holder),
                "holding a Shotgun targets only the Shotgun state");
        eq(holder.getWeapon(WeaponType.RIFLE_ULTIMATE),
                AmmoRefillRules.heldRefillTarget(WeaponType.RIFLE_ULTIMATE, holder),
                "holding an upgraded form targets that exact form");
        eq(null, AmmoRefillRules.heldRefillTarget(WeaponType.KNIFE, holder),
                "melee in hand has no refill target");
        eq(null, AmmoRefillRules.heldRefillTarget(WeaponType.PUNCHER_UPGRADED, holder),
                "Puncher in hand has no refill target");
        eq(null, AmmoRefillRules.heldRefillTarget(null, holder), "empty hand has no refill target");
        eq(null, AmmoRefillRules.heldRefillTarget(WeaponType.RIFLE, null), "null player has no refill target");
        // Refilling the held gun must leave every other owned gun spent.
        holder.getPistol().tryFire(0L);
        holder.getRifle().tryFire(0L);
        final WeaponState heldRifle = AmmoRefillRules.heldRefillTarget(WeaponType.RIFLE, holder);
        check(heldRifle != null && AmmoRefillRules.needsRefill(heldRifle), "held spent Rifle needs a refill");
        heldRifle.refill();
        check(!AmmoRefillRules.needsRefill(holder.getRifle()), "held Rifle is full after its refill");
        check(AmmoRefillRules.needsRefill(holder.getPistol()),
                "the other owned gun stays spent (only the held one refills)");
    }

    /** 2026-12-19 feedback: short machine holograms; the Ammo Refill price follows the round. */
    private static void testComponentHolograms() {
        eq("Ammo Refill — 400 G", hologram(ComponentType.AMMO_REFILL, "", "", 0L, null, 0, 1),
                "ammo hologram round 1");
        eq("Ammo Refill — 500 G", hologram(ComponentType.AMMO_REFILL, "", "", 0L, null, 0, 21),
                "ammo hologram follows round 21");
        eq("Ammo Refill — 600 G", hologram(ComponentType.AMMO_REFILL, "", "", 0L, null, 0, 41),
                "ammo hologram round 41");
        eq("Ammo Refill — 400 G", hologram(ComponentType.AMMO_REFILL, "", "", 0L, null, 0, 0),
                "unstarted round uses the first ammo bracket");

        eq("Armor — 500 G", hologram(ComponentType.ARMOR_SHOP, "", "", 0L, null, 0, 1),
                "armor hologram starts at Leather");
        eq("Armor — 1000 G", hologram(ComponentType.ARMOR_SHOP, "", "", 0L, ArmorTier.LEATHER_SET, 0, 1),
                "armor hologram follows the nearest player tier");
        eq("Armor — MAX", hologram(ComponentType.ARMOR_SHOP, "", "", 0L, ArmorTier.DIAMOND_CHESTPLATE, 0, 1),
                "armor hologram at max tier");

        eq("Speed — 500 G", hologram(ComponentType.PERK_MACHINE, "speed", "", 0L, null, 0, 1),
                "single perk machine hologram");
        eq("Extra Health — 500 G", hologram(ComponentType.PERK_MACHINE, "extra_health", "", 0L, null, 0, 1),
                "extra health first tier hologram");
        eq("Extra Health — 2000 G", hologram(ComponentType.PERK_MACHINE, "extra_health", "", 0L, null, 2, 1),
                "extra health tier 3 hologram");
        eq("Extra Health — MAX", hologram(ComponentType.PERK_MACHINE, "extra_health", "", 0L, null, 10, 1),
                "extra health maxed hologram");

        // 2026-12-19 latest feedback: weapon-shop labels are fixed — 500 G base
        // gun + 400 G flat ammo refill — for the whole team and every round.
        eq("Rifle — 500 G / ammo 400 G", hologram(ComponentType.WEAPON_SHOP, "", "rifle", 500L, null, 0, 1),
                "rifle shop: fixed purchase + refill hologram");
        eq("Rifle — 500 G / ammo 400 G", hologram(ComponentType.WEAPON_SHOP, "", "rifle", 500L, null, 0, 41),
                "rifle shop hologram does not follow the round");
        eq("Shotgun — 500 G / ammo 400 G", hologram(ComponentType.WEAPON_SHOP, "", "shotgun", 500L, null, 0, 21),
                "shotgun shop: fixed purchase + refill hologram");
        check("Shotgun — 500 G / ammo 400 G".length() <= ComponentHologramText.MAX_LENGTH,
                "shotgun shop label fits MAX_LENGTH exactly");

        eq("Ultimate — 1500 G", hologram(ComponentType.ULTIMATE_MACHINE, "", "", 0L, null, 0, 1),
                "ultimate machine hologram");
        eq("Lucky Chest — 1000 G", hologram(ComponentType.LUCKY_CHEST, "", "", 1000L, null, 0, 1),
                "lucky chest hologram");
        eq("Team Machine", hologram(ComponentType.TEAM_MACHINE, "", "", 0L, null, 0, 1),
                "team machine hologram");
        eq("Perks — 500 G+", hologram(ComponentType.PERK_VENDING, "", "", 0L, null, 0, 1),
                "perk vending hologram");
        eq("Power Switch", hologram(ComponentType.POWER_SWITCH, "", "", 0L, null, 0, 1),
                "power switch hologram");

        // No machine may fall back to the long configured map name: every
        // hologram stays on one short line even when the configured name is long.
        for (final ComponentType type : ComponentType.values()) {
            final String text = ComponentHologramText.text(type, "Armor Shop (Park Entrance)",
                    "extra_health", "rifle", 1000L, ArmorTier.IRON_SET, 0, 60);
            check(text.length() <= ComponentHologramText.MAX_LENGTH,
                    "hologram " + type.getId() + " is short (" + text.length() + "): " + text);
            check(!text.contains("(") && !text.contains(")"),
                    "hologram " + type.getId() + " has no long parenthetical: " + text);
        }
        // Every valid weapon-shop weapon id (500 G base gun) must stay within
        // the short-line guard and show the fixed 500 G base price. Long gun
        // names (e.g. Flamethrower) legitimately drop the optional refill
        // suffix to respect MAX_LENGTH; Rifle/Shotgun fit both prices above.
        for (final WeaponType shopWeapon : WeaponType.values()) {
            if (!WeaponShopRules.isShopWeapon(shopWeapon)) {
                continue;
            }
            final String text = ComponentHologramText.text(ComponentType.WEAPON_SHOP,
                    "Weapon Shop", "", shopWeapon.getId(), 500L, null, 0, 1);
            check(text.length() <= ComponentHologramText.MAX_LENGTH,
                    "weapon-shop hologram for " + shopWeapon.getId() + " is short (" + text.length() + "): " + text);
            check(text.contains("500 G"),
                    "weapon-shop hologram for " + shopWeapon.getId() + " shows the fixed 500 G base price: " + text);
        }
    }

    private static String hologram(final ComponentType type, final String perkId, final String weaponId,
                                   final long cost, final ArmorTier tier, final int extraHealthTier,
                                   final int round) {
        final ComponentDefinition definition = new ComponentDefinition(
                "hologram_" + type.getId(), type, "Armor Shop (Park Entrance)",
                new BlockPos(0, 64, 0), perkId, weaponId, cost, 0, 0.0, List.of(), false, true, "");
        return ComponentHologramText.text(definition, tier, extraHealthTier, round);
    }

    /**
     * 2026-12-20 17:2x feedback “删终极机器悬浮铁砧”: the pure floating
     * drop-icon table used by MapRuntime.spawnComponentDisplays() (via
     * MapRuntime.componentDisplayIcon). The Ultimate Machine now has NO
     * floating drop Item; its name/price hologram and interaction are
     * unchanged. Armor Shop and Lucky Chest stay icon-less, every other
     * machine keeps its icon (Weapon Shop resolves the sold gun dynamically).
     */
    private static void testComponentDisplayRules() {
        eq(ComponentDisplayRules.IconKind.NONE,
                ComponentDisplayRules.iconKind(ComponentType.ULTIMATE_MACHINE),
                "Ultimate Machine has no floating drop icon any more (ANVIL removed)");
        eq(ComponentDisplayRules.IconKind.NONE,
                ComponentDisplayRules.iconKind(ComponentType.ARMOR_SHOP),
                "Armor Shop keeps no floating drop icon (removed 2026-12-19)");
        eq(ComponentDisplayRules.IconKind.NONE,
                ComponentDisplayRules.iconKind(ComponentType.LUCKY_CHEST),
                "Lucky Chest keeps no floating drop icon (own chest is the body)");
        eq(ComponentDisplayRules.IconKind.ENCHANTED_BOOK,
                ComponentDisplayRules.iconKind(ComponentType.PERK_MACHINE),
                "Perk Machine keeps its enchanted-book icon");
        eq(ComponentDisplayRules.IconKind.ENCHANTED_BOOK,
                ComponentDisplayRules.iconKind(ComponentType.PERK_VENDING),
                "Vending Machine keeps its enchanted-book icon");
        eq(ComponentDisplayRules.IconKind.COMPARATOR,
                ComponentDisplayRules.iconKind(ComponentType.TEAM_MACHINE),
                "Team Machine keeps its comparator icon");
        eq(ComponentDisplayRules.IconKind.LEVER,
                ComponentDisplayRules.iconKind(ComponentType.POWER_SWITCH),
                "Power Switch keeps its lever icon");
        eq(ComponentDisplayRules.IconKind.ARROW,
                ComponentDisplayRules.iconKind(ComponentType.AMMO_REFILL),
                "Ammo Refill keeps its arrow icon");
        eq(ComponentDisplayRules.IconKind.WEAPON,
                ComponentDisplayRules.iconKind(ComponentType.WEAPON_SHOP),
                "Weapon Shop keeps its dynamic sold-gun icon");
        eq(ComponentDisplayRules.IconKind.NONE,
                ComponentDisplayRules.iconKind(null),
                "null component type has no drop icon");
        // Exhaustiveness guard: every ComponentType must have an explicit icon
        // kind, and exactly the three documented types are icon-less.
        int none = 0;
        for (final ComponentType type : ComponentType.values()) {
            final ComponentDisplayRules.IconKind kind = ComponentDisplayRules.iconKind(type);
            check(kind != null, "display icon kind defined for " + type.getId());
            final boolean expectedIconless = type == ComponentType.ARMOR_SHOP
                    || type == ComponentType.LUCKY_CHEST
                    || type == ComponentType.ULTIMATE_MACHINE;
            check((kind == ComponentDisplayRules.IconKind.NONE) == expectedIconless,
                    "drop icon presence matches the documented table for " + type.getId());
            if (kind == ComponentDisplayRules.IconKind.NONE) {
                none++;
            }
        }
        eq(3L, (long) none, "exactly three component types spawn no floating drop item");
    }

    private static void testWeaponShopRules() {
        eq(500L, WeaponShopRules.DEFAULT_WEAPON_PRICE, "weapon shop default base gun price is 500 G");
        eq(400L, AmmoRefillRules.WEAPON_SHOP_REFILL_COST,
                "weapon shop ammo refill has a flat 400 G price");
        check(WeaponShopRules.isShopWeapon(WeaponType.RIFLE), "base Rifle is a valid weapon shop weapon");
        check(WeaponShopRules.isShopWeapon(WeaponType.SHOTGUN), "base Shotgun is a valid weapon shop weapon");
        check(WeaponShopRules.isShopWeapon(WeaponType.PISTOL), "base Pistol is a valid weapon shop weapon");
        check(WeaponShopRules.isShopWeapon(WeaponType.GOLD_DIGGER), "base Gold Digger is a valid weapon shop weapon");
        check(!WeaponShopRules.isShopWeapon(null), "null is not a shop weapon");
        check(!WeaponShopRules.isShopWeapon(WeaponType.KNIFE), "Knife is not a shop weapon");
        check(!WeaponShopRules.isShopWeapon(WeaponType.PUNCHER), "melee Puncher is not a shop weapon");
        check(!WeaponShopRules.isShopWeapon(WeaponType.RIFLE_ULTIMATE), "upgraded Rifle is not a shop weapon id");
        check(!WeaponShopRules.isShopWeapon(WeaponType.GOLD_DIGGER_I), "upgraded Gold Digger is not a shop weapon id");

        // Ownership is decided from the clicking player's own inventory only:
        // another player's purchase must never change this player's shop.
        final List<WeaponType> rifleOwner = List.of(WeaponType.PISTOL, WeaponType.RIFLE);
        final List<WeaponType> shotgunOwner = List.of(WeaponType.SHOTGUN);
        final List<WeaponType> emptyBag = List.of();
        check(WeaponShopRules.ownsFamily(WeaponType.RIFLE, rifleOwner), "Rifle family owned from own inventory");
        check(!WeaponShopRules.ownsFamily(WeaponType.RIFLE, shotgunOwner),
                "another player's Shotgun does not make this player a Rifle owner");
        check(!WeaponShopRules.ownsFamily(WeaponType.RIFLE, emptyBag), "empty inventory owns no shop family");
        check(WeaponShopRules.ownsFamily(WeaponType.SHOTGUN, shotgunOwner), "Shotgun family owned");
        check(WeaponShopRules.ownsFamily(WeaponType.RIFLE, List.of(WeaponType.RIFLE_ULTIMATE)),
                "any form of the family (Ultimate Rifle) counts as owned");
        check(WeaponShopRules.ownsFamily(WeaponType.SHOTGUN, List.of(WeaponType.SHOTGUN_ULTIMATE)),
                "Ultimate Shotgun counts as an owned Shotgun family");
        check(!WeaponShopRules.ownsFamily(WeaponType.RIFLE, null), "null inventory owns nothing");
        check(!WeaponShopRules.ownsFamily(null, rifleOwner), "invalid shop base owns nothing");
        check(!WeaponShopRules.ownsFamily(WeaponType.KNIFE, List.of(WeaponType.KNIFE)),
                "melee shop base is invalid");
        check(WeaponShopRules.ownsFamily(WeaponType.RIFLE, java.util.Arrays.asList(
                        WeaponType.PISTOL, null, WeaponType.RIFLE_ULTIMATE)),
                "null entries in the own-inventory list are ignored");

        // After purchase the shop only refills the family form held in hand.
        eq(WeaponType.RIFLE, WeaponShopRules.heldFamilyForm(WeaponType.RIFLE, WeaponType.RIFLE),
                "holding the base Rifle refills it at the Rifle shop");
        eq(WeaponType.RIFLE_ULTIMATE, WeaponShopRules.heldFamilyForm(WeaponType.RIFLE, WeaponType.RIFLE_ULTIMATE),
                "holding Ultimate Rifle refills only that form at the Rifle shop");
        eq(WeaponType.SHOTGUN, WeaponShopRules.heldFamilyForm(WeaponType.SHOTGUN, WeaponType.SHOTGUN),
                "holding the Shotgun refills it at the Shotgun shop");
        eq(WeaponType.SHOTGUN_ULTIMATE,
                WeaponShopRules.heldFamilyForm(WeaponType.SHOTGUN, WeaponType.SHOTGUN_ULTIMATE),
                "holding Ultimate Shotgun refills only that form at the Shotgun shop");
        eq(null, WeaponShopRules.heldFamilyForm(WeaponType.RIFLE, WeaponType.SHOTGUN),
                "holding a Shotgun at the Rifle shop is not a refill target");
        eq(null, WeaponShopRules.heldFamilyForm(WeaponType.RIFLE, WeaponType.PISTOL),
                "holding a Pistol at the Rifle shop is not a refill target");
        eq(null, WeaponShopRules.heldFamilyForm(WeaponType.RIFLE, null),
                "empty hand / untagged item is not a refill target");
        eq(null, WeaponShopRules.heldFamilyForm(WeaponType.RIFLE, WeaponType.KNIFE),
                "melee in hand is not a refill target");
        eq(null, WeaponShopRules.heldFamilyForm(null, WeaponType.RIFLE), "invalid shop base has no held target");

    }

    private static void testWeaponPurchase() {
        final GamePlayer p = new GamePlayer(id(24), "Pam");
        final GameSession countdown = new GameSession("aa", p);
        eq(GameSession.PurchaseOutcome.NOT_RUNNING,
                countdown.tryBuyWeapon(p.getUuid(), WeaponType.RIFLE, 500L).outcome(),
                "weapon purchase needs RUNNING");
        eq(GameSession.PurchaseOutcome.INVALID,
                countdown.tryBuyWeapon(p.getUuid(), null, 500L).outcome(), "null weapon purchase invalid");
        eq(GameSession.PurchaseOutcome.INVALID,
                countdown.tryBuyWeapon(p.getUuid(), WeaponType.RIFLE_ULTIMATE, 500L).outcome(),
                "upgraded form is not sold by a base weapon shop");
        eq(GameSession.PurchaseOutcome.INVALID,
                countdown.tryBuyWeapon(p.getUuid(), WeaponType.KNIFE, 500L).outcome(),
                "melee is not sold by a weapon shop");
        eq(GameSession.PurchaseOutcome.INVALID,
                countdown.tryBuyWeapon(p.getUuid(), WeaponType.RIFLE, -1L).outcome(),
                "negative weapon price invalid");

        final GameSession s = running(p);
        eq(GameSession.PurchaseOutcome.UNKNOWN_PLAYER,
                s.tryBuyWeapon(id(999), WeaponType.RIFLE, 500L).outcome(), "unknown player weapon purchase");
        final GameSession.WeaponPurchaseResult poor = s.tryBuyWeapon(p.getUuid(),
                WeaponType.FLAMETHROWER, 500L);
        eq(GameSession.PurchaseOutcome.INSUFFICIENT_GOLD, poor.outcome(), "insufficient gold for weapon");
        eq(500L, poor.cost(), "failed weapon purchase echoes the cost");
        eq(0L, p.getGold(), "failed weapon purchase charges nothing");
        eq(4, p.getOwnedWeaponStates().size(), "failed weapon purchase creates no weapon state");

        p.addGold(500L);
        final GameSession.WeaponPurchaseResult bought = s.tryBuyWeapon(p.getUuid(),
                WeaponType.FLAMETHROWER, 500L);
        eq(GameSession.PurchaseOutcome.PURCHASED, bought.outcome(), "buy Flamethrower for 500 G");
        eq(WeaponType.FLAMETHROWER, bought.weapon(), "weapon purchase echoes the weapon");
        eq(500L, bought.cost(), "weapon purchase reports cost 500");
        eq(0L, bought.remainingGold(), "weapon purchase reports remaining gold");
        eq(0L, p.getGold(), "weapon purchase deducts 500 G");
        eq(5, p.getOwnedWeaponStates().size(), "weapon purchase creates the weapon state");
        eq(WeaponType.FLAMETHROWER.getMagazineSize(),
                p.getWeapon(WeaponType.FLAMETHROWER).getAmmoInMagazine(),
                "bought weapon starts with a full magazine");
        eq(WeaponType.FLAMETHROWER.getReserveAmmo(),
                p.getWeapon(WeaponType.FLAMETHROWER).getReserveAmmo(),
                "bought weapon starts with full reserve ammo");

        p.addGold(500L);
        final GameSession.WeaponPurchaseResult rifle = s.tryBuyWeapon(p.getUuid(), WeaponType.RIFLE, 500L);
        eq(GameSession.PurchaseOutcome.PURCHASED, rifle.outcome(), "buy Rifle for 500 G");
        eq(0L, p.getGold(), "Rifle purchase deducts 500 G");
        eq(WeaponType.RIFLE.getMagazineSize(), p.getWeapon(WeaponType.RIFLE).getAmmoInMagazine(),
                "bought Rifle magazine full");
        eq(WeaponType.RIFLE.getReserveAmmo(), p.getWeapon(WeaponType.RIFLE).getReserveAmmo(),
                "bought Rifle reserve full");
    }

    public static void main(final String[] args) throws Exception {
        testComponentData();
        testPlayerM4State();
        testPowerSwitchAndArmor();
        testPerks();
        testWeaponShopRules();
        testWeaponPurchase();
        testAmmoRefillRules();
        testComponentHolograms();
        testComponentDisplayRules();
        System.out.println("COMPONENT_PURCHASE_SELFTEST_PASS=" + passed);
    }
}
