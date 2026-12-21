package io.github.zombiesaa.game;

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

/**
 * Dependency-free M4 component self-test. Run with
 * {@code scripts/test-m4.ps1}; the classpath contains only plugin classes (no
 * Paper API), proving that all component rules live in the pure game core.
 */
public final class M4ComponentSelfTest {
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

    public static void main(final String[] args) throws Exception {
        testComponentData();
        testPlayerM4State();
        testPowerSwitchAndArmor();
        testPerks();
        testLuckyChest();
        testUnlimitedLuckyChest();
        testLuckyChestClaimRules();
        testLuckyChestFamilyRefill();
        testAmmoRefillRules();
        testComponentHolograms();
        testComponentDisplayRules();
        testWeaponShopRules();
        testWeaponPurchase();
        testPowerUps();
        testPowerUpSchedule();
        testPowerUpPickupFeedback();
        testTeamServices();
        testDeadTeammatesAndTeamMachine();
        testMapLoaderComponents();
        testAreaRegions();
        testSessionClock();
        testLuckyChestRollTiming();
        testLuckyChestRollExhibit();
        System.out.println("M4_SELFTEST_PASS=" + passed);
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

        p.setArmorTier(ArmorTier.DIAMOND_BOOTS);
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

    private static void testLuckyChest() {
        final GamePlayer p = new GamePlayer(id(5), "Eve");
        final GameSession s = running(p);
        p.addGold(6_000L);
        for (int use = 1; use <= 5; use++) {
            final GameSession.LuckyChestResult result = s.tryOpenLuckyChest("demo_chest", 1_000L, 5,
                    p.getUuid(), 1_000L);
            eq(GameSession.LuckyChestOutcome.OPENED, result.outcome(), "lucky chest use " + use);
            eq(5 - use, result.usesRemaining(), "lucky chest remaining uses " + (5 - use));
            eq(use, s.getLuckyChestUses("demo_chest"), "lucky chest stored use count " + use);
        }
        eq(1_000L, p.getGold(), "five 1000 G rolls cost 5000 G");
        final GameSession.LuckyChestResult empty = s.tryOpenLuckyChest("demo_chest", 1_000L, 5,
                p.getUuid(), 1_000L);
        eq(GameSession.LuckyChestOutcome.EMPTY, empty.outcome(), "sixth use of chest is empty");
        eq(1_000L, p.getGold(), "empty chest charges nothing");

        eq(1_000L, s.getLuckyChestCost(1_000L, 2_000L), "normal lucky chest price");
        eq(GameSession.PowerUpOutcome.ACTIVATED,
                s.activatePowerUp(PowerUpType.SHOPPING_SPREE, 2_000L).outcome(), "activate Shopping Spree");
        eq(100L, s.getLuckyChestCost(1_000L, 2_000L), "Shopping Spree reduces chest to 100 G");
        eq(100L, s.getLuckyChestCost(1_000L, 21_999L), "Shopping Spree price still active before 20s");
        eq(1_000L, s.getLuckyChestCost(1_000L, 22_000L), "Shopping Spree price ends at 20s");
        eq(50L, s.getLuckyChestCost(50L, 2_000L), "Shopping Spree never raises a cheaper chest price");
        final GameSession.LuckyChestResult discounted = s.tryOpenLuckyChest("second_chest", 100L, 5,
                p.getUuid(), 2_000L);
        eq(GameSession.LuckyChestOutcome.OPENED, discounted.outcome(), "open chest at Shopping Spree price");
        eq(900L, p.getGold(), "discounted chest charges 100 G");

        eq(GameSession.LuckyChestOutcome.INVALID, s.tryOpenLuckyChest(" ", 100L, 5,
                p.getUuid(), 2_000L).outcome(), "blank chest id invalid");
        eq(GameSession.LuckyChestOutcome.INVALID, s.tryOpenLuckyChest("x", 100L, -1,
                p.getUuid(), 2_000L).outcome(), "negative uses invalid");
        eq(GameSession.LuckyChestOutcome.UNKNOWN_PLAYER, s.tryOpenLuckyChest("x", 100L, 5,
                id(999), 2_000L).outcome(), "unknown player cannot open chest");

        final GamePlayer poor = new GamePlayer(id(6), "Fay");
        final GameSession s2 = running(poor);
        eq(GameSession.LuckyChestOutcome.INSUFFICIENT_GOLD,
                s2.tryOpenLuckyChest("x", 100L, 5, poor.getUuid(), 1_000L).outcome(),
                "insufficient gold for chest");
        eq(0, s2.getLuckyChestUses("x"), "failed chest does not consume a use");
        final GameSession countdown = new GameSession("aa", new GamePlayer(id(7), "Gus"));
        eq(GameSession.LuckyChestOutcome.NOT_RUNNING,
                countdown.tryOpenLuckyChest("x", 100L, 5, id(7), 1_000L).outcome(),
                "chest needs RUNNING");
    }

    private static void testUnlimitedLuckyChest() {
        // AA official chest: uses: 0 = unlimited draws, never EMPTY.
        final GamePlayer p = new GamePlayer(id(20), "Uma");
        final GameSession s = running(p);
        p.addGold(10_000L);
        for (int use = 1; use <= 8; use++) {
            final GameSession.LuckyChestResult result = s.tryOpenLuckyChest("aa_chest", 1_000L, 0,
                    p.getUuid(), 1_000L);
            eq(GameSession.LuckyChestOutcome.OPENED, result.outcome(),
                    "unlimited chest open " + use + " succeeds past the old 5-use cap");
            eq(GameSession.LUCKY_CHEST_UNLIMITED_USES, result.usesRemaining(),
                    "unlimited chest reports the unlimited marker on open " + use);
            eq(1_000L, result.cost(), "unlimited chest echoes cost on open " + use);
            eq(use, s.getLuckyChestUses("aa_chest"), "unlimited chest counts opens " + use);
        }
        eq(2_000L, p.getGold(), "eight 1000 G unlimited rolls cost 8000 G");

        // A finite chest on the same session still runs out (cap preserved).
        p.addGold(2_000L);
        for (int use = 1; use <= 2; use++) {
            eq(GameSession.LuckyChestOutcome.OPENED,
                    s.tryOpenLuckyChest("finite_chest", 1_000L, 2, p.getUuid(), 1_000L).outcome(),
                    "finite chest open " + use);
        }
        eq(GameSession.LuckyChestOutcome.EMPTY,
                s.tryOpenLuckyChest("finite_chest", 1_000L, 2, p.getUuid(), 1_000L).outcome(),
                "finite chest still reports EMPTY after its cap");
        eq(2_000L, p.getGold(), "empty finite chest charges nothing");

        // Insufficient gold on an unlimited chest: no open, no charge, no count.
        final GamePlayer poor = new GamePlayer(id(21), "Vic");
        final GameSession s2 = running(poor);
        final GameSession.LuckyChestResult poorResult = s2.tryOpenLuckyChest("aa_chest", 1_000L, 0,
                poor.getUuid(), 1_000L);
        eq(GameSession.LuckyChestOutcome.INSUFFICIENT_GOLD, poorResult.outcome(),
                "unlimited chest still requires gold");
        eq(GameSession.LUCKY_CHEST_UNLIMITED_USES, poorResult.usesRemaining(),
                "insufficient-gold unlimited result keeps the unlimited marker");
        eq(0, s2.getLuckyChestUses("aa_chest"), "failed unlimited open is not counted");

        final GameSession countdown = new GameSession("aa", new GamePlayer(id(22), "Wes"));
        final GameSession.LuckyChestResult notRunning = countdown.tryOpenLuckyChest("aa_chest", 1_000L, 0,
                id(22), 1_000L);
        eq(GameSession.LuckyChestOutcome.NOT_RUNNING, notRunning.outcome(), "unlimited chest needs RUNNING");
        eq(GameSession.LUCKY_CHEST_UNLIMITED_USES, notRunning.usesRemaining(),
                "not-running unlimited result keeps the unlimited marker");

        // The real bundled chest is configured unlimited (uses 0) at 1000 G.
        final MapDefinition real = MapLoader.fromRoot(Map.of(
                "id", "t", "world", "w", "spawn", Map.of("x", 0, "y", 64, "z", 0),
                "components", List.of(Map.of(
                        "id", "chest", "type", "lucky_chest", "cost", 1000, "uses", 0,
                        "trigger", Map.of("x", 0, "y", 64, "z", 0)))));
        final ComponentDefinition chest = real.component("chest").orElseThrow();
        final GamePlayer u = new GamePlayer(id(23), "Xan");
        final GameSession us = running(u);
        u.addGold(6_000L);
        for (int use = 1; use <= 6; use++) {
            eq(GameSession.LuckyChestOutcome.OPENED,
                    us.tryOpenLuckyChest(chest.id(), chest.cost(), chest.uses(), u.getUuid(), 1_000L).outcome(),
                    "configured uses 0 chest opens indefinitely, roll " + use);
        }
    }

    private static void testLuckyChestClaimRules() {
        final LuckyReward flamethrower = LuckyReward.parse("weapon:flamethrower");
        final LuckyReward rifle = LuckyReward.parse("weapon:rifle");
        final LuckyReward goldDigger = LuckyReward.parse("weapon:gold_digger");
        final LuckyReward puncher = LuckyReward.parse("weapon:puncher");
        final LuckyReward heal = LuckyReward.parse("skill:heal");

        // 1. Empty gun slot -> place the gun there (slot 1 holds a rifle, so
        //    the first free gun slot is hotbar index 2).
        final LuckyChestClaimRules.ClaimInventory empty = new LuckyChestClaimRules.ClaimInventory(
                java.util.Arrays.asList(WeaponType.RIFLE, null, null), WeaponType.KNIFE,
                HotbarLayout.MELEE_SLOT, WeaponType.KNIFE);
        final LuckyChestClaimRules.ClaimDecision emptyDecision =
                LuckyChestClaimRules.decide(flamethrower, empty, 0L, 0L);
        eq(LuckyChestClaimRules.ClaimOutcome.CLAIM_EMPTY_SLOT, emptyDecision.outcome(),
                "empty gun slot claim");
        eq(HotbarLayout.FIRST_GUN_SLOT + 1, emptyDecision.targetSlot(),
                "empty claim targets the first free gun slot");

        // 2. Full gun slots + holding a gun -> replace the held gun.
        final LuckyChestClaimRules.ClaimInventory fullHeld = new LuckyChestClaimRules.ClaimInventory(
                List.of(WeaponType.PISTOL, WeaponType.RIFLE, WeaponType.SHOTGUN),
                WeaponType.KNIFE, HotbarLayout.LAST_GUN_SLOT, WeaponType.SHOTGUN);
        final LuckyChestClaimRules.ClaimDecision replaceDecision =
                LuckyChestClaimRules.decide(goldDigger, fullHeld, 0L, 0L);
        eq(LuckyChestClaimRules.ClaimOutcome.CLAIM_REPLACE_HELD, replaceDecision.outcome(),
                "full gun slots with a held gun replace it");
        eq(HotbarLayout.LAST_GUN_SLOT, replaceDecision.targetSlot(),
                "replacement runs on the held gun slot");

        // 3. Full gun slots + not holding a gun -> refuse.
        final LuckyChestClaimRules.ClaimInventory fullNotHeld = new LuckyChestClaimRules.ClaimInventory(
                List.of(WeaponType.PISTOL, WeaponType.RIFLE, WeaponType.SHOTGUN),
                WeaponType.KNIFE, HotbarLayout.MELEE_SLOT, WeaponType.KNIFE);
        eq(LuckyChestClaimRules.ClaimOutcome.REJECT_FULL_NOT_HOLDING,
                LuckyChestClaimRules.decide(goldDigger, fullNotHeld, 0L, 0L).outcome(),
                "full gun slots without a held gun are refused");

        // 4. Duplicate firearm -> ammo refill.
        final LuckyChestClaimRules.ClaimInventory ownsRifle = new LuckyChestClaimRules.ClaimInventory(
                java.util.Arrays.asList(WeaponType.RIFLE, null, null), WeaponType.KNIFE,
                HotbarLayout.FIRST_GUN_SLOT, WeaponType.RIFLE);
        eq(LuckyChestClaimRules.ClaimOutcome.CLAIM_REFILL,
                LuckyChestClaimRules.decide(rifle, ownsRifle, 0L, 0L).outcome(),
                "duplicate gun refills its ammo");

        // 5. Duplicate Puncher -> refused (must wait for it to vanish).
        final LuckyChestClaimRules.ClaimInventory ownsPuncher = new LuckyChestClaimRules.ClaimInventory(
                List.of(WeaponType.PISTOL, WeaponType.RIFLE, WeaponType.SHOTGUN),
                WeaponType.PUNCHER, HotbarLayout.MELEE_SLOT, WeaponType.PUNCHER);
        eq(LuckyChestClaimRules.ClaimOutcome.REJECT_DUPLICATE_PUNCHER,
                LuckyChestClaimRules.decide(puncher, ownsPuncher, 0L, 0L).outcome(),
                "duplicate Puncher is refused");

        // 6. New Puncher -> melee (Knife) slot replacement.
        final LuckyChestClaimRules.ClaimInventory knifeOnly = new LuckyChestClaimRules.ClaimInventory(
                List.of(WeaponType.PISTOL, WeaponType.RIFLE, WeaponType.SHOTGUN),
                WeaponType.KNIFE, HotbarLayout.MELEE_SLOT, WeaponType.KNIFE);
        final LuckyChestClaimRules.ClaimDecision puncherDecision =
                LuckyChestClaimRules.decide(puncher, knifeOnly, 0L, 0L);
        eq(LuckyChestClaimRules.ClaimOutcome.CLAIM_MELEE, puncherDecision.outcome(),
                "a new Puncher claims into the melee slot");
        eq(HotbarLayout.MELEE_SLOT, puncherDecision.targetSlot(), "Puncher targets the melee slot");

        // 7. Skill -> skill slot.
        final LuckyChestClaimRules.ClaimDecision skillDecision =
                LuckyChestClaimRules.decide(heal, knifeOnly, 0L, 0L);
        eq(LuckyChestClaimRules.ClaimOutcome.CLAIM_SKILL, skillDecision.outcome(),
                "a skill claims into the skill slot");
        eq(HotbarLayout.SKILL_SLOT, skillDecision.targetSlot(), "skill targets the skill slot");

        // 8. Expired window cannot be claimed.
        check(!LuckyChestClaimRules.isExpired(10_000L, 9_999L),
                "reward claimable 1 ms before the window ends");
        check(LuckyChestClaimRules.isExpired(10_000L, 10_000L),
                "reward expires exactly at the deadline");
        eq(LuckyChestClaimRules.ClaimOutcome.EXPIRED,
                LuckyChestClaimRules.decide(flamethrower, empty, 10_000L, 10_000L).outcome(),
                "expired reward cannot be claimed");
        eq(LuckyChestClaimRules.ClaimOutcome.INVALID,
                LuckyChestClaimRules.decide(null, empty, 0L, 0L).outcome(), "null reward is invalid");

        // 9. Claiming never charges gold or consumes a use: the roll already
        //    paid up front, so a later claim must leave both counters unchanged.
        final GamePlayer p = new GamePlayer(id(30), "Yan");
        final GameSession s = running(p);
        p.addGold(1_000L);
        final GameSession.LuckyChestResult opened = s.tryOpenLuckyChest("aa_chest", 1_000L, 0,
                p.getUuid(), 1_000L);
        eq(GameSession.LuckyChestOutcome.OPENED, opened.outcome(), "roll opens and charges up front");
        eq(0L, p.getGold(), "opening charged the roll cost");
        eq(1, s.getLuckyChestUses("aa_chest"), "opening consumed one use");
        LuckyChestClaimRules.decide(rifle, ownsRifle, 0L, 2_000L);
        eq(0L, p.getGold(), "claiming does not charge gold again");
        eq(1, s.getLuckyChestUses("aa_chest"), "claiming does not consume another use");
    }

    /**
     * task-24 regression: rolling a gun form whose family the player already
     * owns (e.g. base Rainbow Rifle while carrying Rainbow Rifle III) must
     * refill the actually owned upgraded form, never replace/downgrade it and
     * never place a duplicate in an empty gun slot. Covers every firearm
     * family and the reverse direction (owning base, rolling Ultimate).
     */
    private static void testLuckyChestFamilyRefill() {
        final LuckyReward baseRainbow = LuckyReward.parse("weapon:rainbow_rifle");
        final LuckyReward basePuncher = LuckyReward.parse("weapon:puncher");

        // 1. Exact user report: Rainbow Rifle III in slot 2 (held), roll base
        //    Rainbow Rifle -> CLAIM_REFILL with no target slot, never replace.
        final LuckyChestClaimRules.ClaimInventory rainbowHeld =
                new LuckyChestClaimRules.ClaimInventory(
                        List.of(WeaponType.PISTOL, WeaponType.RAINBOW_RIFLE_III, WeaponType.SHOTGUN),
                        WeaponType.KNIFE, HotbarLayout.FIRST_GUN_SLOT + 1, WeaponType.RAINBOW_RIFLE_III);
        final LuckyChestClaimRules.ClaimDecision rainbowHeldDecision =
                LuckyChestClaimRules.decide(baseRainbow, rainbowHeld, 0L, 0L);
        eq(LuckyChestClaimRules.ClaimOutcome.CLAIM_REFILL, rainbowHeldDecision.outcome(),
                "owning Rainbow Rifle III refills a rolled base Rainbow Rifle");
        eq(-1, rainbowHeldDecision.targetSlot(),
                "Rainbow Rifle family refill never targets/replaces the Rainbow Rifle III slot");
        check(rainbowHeld.ownsWeapon(WeaponType.RAINBOW_RIFLE),
                "ownsWeapon(base) is true when only upgraded Rainbow Rifle III is owned");
        check(rainbowHeld.ownsWeapon(WeaponType.RAINBOW_RIFLE_III),
                "ownsWeapon(upgraded) is true for the exact owned form");
        check(!rainbowHeld.ownsWeapon(WeaponType.GOLD_DIGGER),
                "ownsWeapon(other family) stays false");
        eq(List.of(WeaponType.RAINBOW_RIFLE_III),
                rainbowHeld.ownedFirearmsInFamily(WeaponFamily.RAINBOW_RIFLE),
                "ownedFirearmsInFamily lists the actual Rainbow Rifle III form");

        // 2. Even with a free gun slot, an already-owned family never spawns a
        //    duplicate lower form into that empty slot.
        final LuckyChestClaimRules.ClaimInventory rainbowWithEmpty =
                new LuckyChestClaimRules.ClaimInventory(
                        java.util.Arrays.asList(WeaponType.PISTOL, WeaponType.RAINBOW_RIFLE_III, null),
                        WeaponType.KNIFE, HotbarLayout.FIRST_GUN_SLOT + 1, WeaponType.RAINBOW_RIFLE_III);
        final LuckyChestClaimRules.ClaimDecision emptySlotDecision =
                LuckyChestClaimRules.decide(baseRainbow, rainbowWithEmpty, 0L, 0L);
        eq(LuckyChestClaimRules.ClaimOutcome.CLAIM_REFILL, emptySlotDecision.outcome(),
                "owned family still refills instead of using an empty gun slot");
        eq(-1, emptySlotDecision.targetSlot(), "no empty gun slot is targeted for an owned family");

        // 3. A different, unowned family still goes to the empty slot normally.
        final LuckyChestClaimRules.ClaimDecision otherFamilyDecision =
                LuckyChestClaimRules.decide(LuckyReward.parse("weapon:rifle"), rainbowWithEmpty, 0L, 0L);
        eq(LuckyChestClaimRules.ClaimOutcome.CLAIM_EMPTY_SLOT, otherFamilyDecision.outcome(),
                "unowned family still uses a free gun slot");
        eq(HotbarLayout.FIRST_GUN_SLOT + 2, otherFamilyDecision.targetSlot(),
                "unowned family targets the first empty gun slot");

        // 4. Refill the live state of the owned Rainbow Rifle III (and never
        //    create a base Rainbow Rifle state).
        final GamePlayer rainbowPlayer = new GamePlayer(id(40), "RainbowRefill");
        final WeaponState rainbowIII = rainbowPlayer.getWeapon(WeaponType.RAINBOW_RIFLE_III);
        final int rainbowIIIFullMag = rainbowIII.getAmmoInMagazine();
        check(rainbowIII.consumeAmmo(5) > 0, "consume Rainbow Rifle III magazine for refill test");
        check(rainbowIII.getAmmoInMagazine() < rainbowIIIFullMag,
                "Rainbow Rifle III magazine is not full before refill");
        final List<WeaponType> rainbowRefilled = LuckyChestClaimRules.refillOwnedFamilyFirearms(
                rainbowHeld, WeaponFamily.RAINBOW_RIFLE, rainbowPlayer);
        eq(List.of(WeaponType.RAINBOW_RIFLE_III), rainbowRefilled,
                "refill helper returns the actual owned Rainbow Rifle III form");
        eq(rainbowIIIFullMag, rainbowIII.getAmmoInMagazine(),
                "Rainbow Rifle III magazine is refilled to full");
        eq(WeaponType.RAINBOW_RIFLE_III.getReserveAmmo(), rainbowIII.getReserveAmmo(),
                "Rainbow Rifle III reserve is refilled to full");
        boolean baseRainbowStateCreated = false;
        for (final WeaponState state : rainbowPlayer.getOwnedWeaponStates()) {
            if (state.getType() == WeaponType.RAINBOW_RIFLE) {
                baseRainbowStateCreated = true;
            }
        }
        check(!baseRainbowStateCreated,
                "refill never creates a base Rainbow Rifle WeaponState");

        // 5. Every firearm family: owning an upgraded form and rolling the base
        //    form refills that upgraded form's live state.
        final String[] rolledTokens = {
                "weapon:rifle", "weapon:shotgun", "weapon:flamethrower", "weapon:zapper",
                "weapon:double_barrel_shotgun", "weapon:gold_digger"
        };
        final WeaponType[] ownedForms = {
                WeaponType.RIFLE_ULTIMATE, WeaponType.SHOTGUN_ULTIMATE, WeaponType.FLAMETHROWER_ULTIMATE,
                WeaponType.ZAPPER_ULTIMATE, WeaponType.DOUBLE_BARREL_SHOTGUN_III, WeaponType.GOLD_DIGGER_V
        };
        for (int i = 0; i < rolledTokens.length; i++) {
            final WeaponType owned = ownedForms[i];
            final LuckyReward rolled = LuckyReward.parse(rolledTokens[i]);
            final LuckyChestClaimRules.ClaimInventory inventory =
                    new LuckyChestClaimRules.ClaimInventory(
                            java.util.Arrays.asList(WeaponType.PISTOL, owned, null), WeaponType.KNIFE,
                            HotbarLayout.FIRST_GUN_SLOT + 1, owned);
            final LuckyChestClaimRules.ClaimDecision decision =
                    LuckyChestClaimRules.decide(rolled, inventory, 0L, 0L);
            eq(LuckyChestClaimRules.ClaimOutcome.CLAIM_REFILL, decision.outcome(),
                    "owned " + owned.getId() + " refills rolled " + rolled.id());
            eq(-1, decision.targetSlot(),
                    "owned " + owned.getId() + " refill targets no gun slot");
            eq(List.of(owned), inventory.ownedFirearmsInFamily(owned.getFamily()),
                    "ownedFirearmsInFamily finds " + owned.getId());
            final GamePlayer familyPlayer = new GamePlayer(id(41 + i), "FamilyRefill" + i);
            final WeaponState state = familyPlayer.getWeapon(owned);
            final int fullMag = state.getAmmoInMagazine();
            check(state.consumeAmmo(1) > 0, "consume one round for " + owned.getId());
            final List<WeaponType> refilled = LuckyChestClaimRules.refillOwnedFamilyFirearms(
                    inventory, owned.getFamily(), familyPlayer);
            eq(List.of(owned), refilled, "refill helper refills actual owned " + owned.getId());
            eq(fullMag, state.getAmmoInMagazine(), "magazine refilled for " + owned.getId());
            eq(owned.getReserveAmmo(), state.getReserveAmmo(), "reserve refilled for " + owned.getId());
        }

        // 6. Reverse direction: owning the base form and rolling its Ultimate
        //    refills the owned base gun (no duplicate higher gun is created).
        final LuckyChestClaimRules.ClaimInventory ownsBaseRifle =
                new LuckyChestClaimRules.ClaimInventory(
                        List.of(WeaponType.PISTOL, WeaponType.RIFLE, WeaponType.SHOTGUN),
                        WeaponType.KNIFE, HotbarLayout.FIRST_GUN_SLOT + 1, WeaponType.RIFLE);
        final LuckyChestClaimRules.ClaimDecision higherRolled =
                LuckyChestClaimRules.decide(LuckyReward.parse("weapon:rifle_ultimate"), ownsBaseRifle, 0L, 0L);
        eq(LuckyChestClaimRules.ClaimOutcome.CLAIM_REFILL, higherRolled.outcome(),
                "rolling Ultimate Rifle while owning base Rifle refills the owned rifle");
        eq(-1, higherRolled.targetSlot(), "higher-form roll also targets no slot");
        final GamePlayer baseRiflePlayer = new GamePlayer(id(50), "BaseRifleRefill");
        final WeaponState baseRifle = baseRiflePlayer.getWeapon(WeaponType.RIFLE);
        final int baseRifleFullMag = baseRifle.getAmmoInMagazine();
        check(baseRifle.consumeAmmo(3) > 0, "consume base Rifle ammo for refill test");
        eq(List.of(WeaponType.RIFLE), LuckyChestClaimRules.refillOwnedFamilyFirearms(
                ownsBaseRifle, WeaponFamily.RIFLE, baseRiflePlayer),
                "reverse-direction refill returns owned base Rifle");
        eq(baseRifleFullMag, baseRifle.getAmmoInMagazine(), "owned base Rifle magazine refilled");
        boolean ultimateRifleStateCreated = false;
        for (final WeaponState state : baseRiflePlayer.getOwnedWeaponStates()) {
            if (state.getType() == WeaponType.RIFLE_ULTIMATE) {
                ultimateRifleStateCreated = true;
            }
        }
        check(!ultimateRifleStateCreated,
                "rolling Ultimate Rifle never creates an Ultimate Rifle WeaponState when only base is owned");

        // 7. Multiple owned forms of one family are all refilled; the helper
        //    reports each distinct owned form once in slot order.
        final LuckyChestClaimRules.ClaimInventory twoRainbows =
                new LuckyChestClaimRules.ClaimInventory(
                        java.util.Arrays.asList(WeaponType.RAINBOW_RIFLE_III, WeaponType.RAINBOW_RIFLE, null),
                        WeaponType.KNIFE, HotbarLayout.FIRST_GUN_SLOT, WeaponType.RAINBOW_RIFLE_III);
        eq(List.of(WeaponType.RAINBOW_RIFLE_III, WeaponType.RAINBOW_RIFLE),
                twoRainbows.ownedFirearmsInFamily(WeaponFamily.RAINBOW_RIFLE),
                "ownedFirearmsInFamily reports several owned family forms in slot order");
        final GamePlayer twoPlayer = new GamePlayer(id(51), "TwoRainbows");
        final WeaponState firstRainbow = twoPlayer.getWeapon(WeaponType.RAINBOW_RIFLE_III);
        final WeaponState secondRainbow = twoPlayer.getWeapon(WeaponType.RAINBOW_RIFLE);
        firstRainbow.consumeAmmo(1);
        secondRainbow.consumeAmmo(1);
        final List<WeaponType> bothRefilled = LuckyChestClaimRules.refillOwnedFamilyFirearms(
                twoRainbows, WeaponFamily.RAINBOW_RIFLE, twoPlayer);
        eq(List.of(WeaponType.RAINBOW_RIFLE_III, WeaponType.RAINBOW_RIFLE), bothRefilled,
                "refill helper refills every actually owned form of the family");
        eq(WeaponType.RAINBOW_RIFLE_III.getMagazineSize(), firstRainbow.getAmmoInMagazine(),
                "Rainbow Rifle III refilled in multi-form inventory");
        eq(WeaponType.RAINBOW_RIFLE.getMagazineSize(), secondRainbow.getAmmoInMagazine(),
                "Rainbow Rifle refilled in multi-form inventory");

        // 8. Puncher family duplicate (upgraded form owned) is still rejected,
        //    never claimed/replaced; unrelated families keep working.
        final LuckyChestClaimRules.ClaimInventory upgradedPuncher =
                new LuckyChestClaimRules.ClaimInventory(
                        List.of(WeaponType.PISTOL, WeaponType.RIFLE, WeaponType.SHOTGUN),
                        WeaponType.PUNCHER_UPGRADED, HotbarLayout.MELEE_SLOT, WeaponType.PUNCHER_UPGRADED);
        eq(LuckyChestClaimRules.ClaimOutcome.REJECT_DUPLICATE_PUNCHER,
                LuckyChestClaimRules.decide(basePuncher, upgradedPuncher, 0L, 0L).outcome(),
                "upgraded Puncher owner cannot claim a duplicate base Puncher");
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

    private static void testPowerUps() {
        final GamePlayer p = new GamePlayer(id(8), "Hal");
        final GamePlayer q = new GamePlayer(id(9), "Ivy");
        final GameSession countdown = new GameSession("aa", new GamePlayer(id(10), "Jo"));
        eq(GameSession.PowerUpOutcome.NOT_RUNNING,
                countdown.activatePowerUp(PowerUpType.INSTA_KILL, 0L).outcome(), "power-up needs RUNNING");
        eq(GameSession.PowerUpOutcome.INVALID, countdown.activatePowerUp(null, 0L).outcome(),
                "null power-up is invalid");

        final GameSession s = running(p, q);
        s.beginRound(1, 3);
        eq(GameSession.PowerUpOutcome.ACTIVATED,
                s.activatePowerUp(PowerUpType.INSTA_KILL, 1_000L).outcome(), "activate Insta Kill");
        check(s.isPowerUpActive(PowerUpType.INSTA_KILL, 1_000L), "Insta Kill active at start");
        check(s.isPowerUpActive(PowerUpType.INSTA_KILL, 10_999L), "Insta Kill active 1ms before 10s");
        eq(10_000L, s.getPowerUpRemainingMillis(PowerUpType.INSTA_KILL, 1_000L),
                "Insta Kill remaining 10s");
        check(s.expirePowerUps(10_999L).isEmpty(), "Insta Kill not expired before deadline");
        eq(List.of(PowerUpType.INSTA_KILL), s.expirePowerUps(11_000L), "Insta Kill expires at 10s");
        check(!s.isPowerUpActive(PowerUpType.INSTA_KILL, 11_000L), "Insta Kill inactive at deadline");
        check(s.expirePowerUps(11_000L).isEmpty(), "expiry is reported only once");

        s.activatePowerUp(PowerUpType.DOUBLE_GOLD, 20_000L);
        eq(200L, s.getGoldMultiplierPercent(20_000L), "Double Gold gives 200% effective multiplier");
        eq(100L, s.getGoldMultiplierPercent(), "base multiplier getter stays 100");
        final long before = p.getGold();
        eq(20L, s.awardWeaponHitGold(p.getUuid(), 10L, 20_000L), "Double Gold doubles hit gold");
        eq(before + 20L, p.getGold(), "doubled hit gold credited");
        s.breakWindowBoard("w", 4);
        final GameSession.WindowRepairResult repair = s.repairWindowBoard("w", 4, p.getUuid(), 20_000L);
        eq(20L, repair.reward(), "Double Gold doubles window repair reward");
        eq(20L, s.recordZombieKill(p.getUuid(), 10L, 20_000L), "Double Gold doubles base kill reward");
        eq(2, s.getRemainingZombies(), "kill record still decrements remaining");
        check(s.setGoldMultiplierPercent(150L), "set base multiplier 150");
        eq(300L, s.getGoldMultiplierPercent(20_000L), "Double Gold stacks on base multiplier");
        check(s.setGoldMultiplierPercent(100L), "restore base multiplier 100");
        s.expirePowerUps(50_000L);
        eq(100L, s.getGoldMultiplierPercent(50_000L), "Double Gold expires after 30s");
        eq(10L, s.awardWeaponHitGold(p.getUuid(), 10L, 50_000L), "hit gold back to normal after expiry");

        p.getPistol().tryFire(0L);
        p.getRifle().tryFire(0L);
        eq(9, p.getPistol().getAmmoInMagazine(), "pistol fired once before Max Ammo");
        eq(GameSession.PowerUpOutcome.ACTIVATED,
                s.activatePowerUp(PowerUpType.MAX_AMMO, 60_000L).outcome(), "activate Max Ammo");
        eq(WeaponType.PISTOL.getMagazineSize(), p.getPistol().getAmmoInMagazine(),
                "Max Ammo refills pistol magazine");
        eq(WeaponType.PISTOL.getReserveAmmo(), p.getPistol().getReserveAmmo(),
                "Max Ammo refills pistol reserve");
        eq(WeaponType.RIFLE.getMagazineSize(), p.getRifle().getAmmoInMagazine(),
                "Max Ammo refills rifle magazine");
        eq(0, p.getKnife().getAmmoInMagazine(), "Max Ammo leaves Knife alone");

        final long beforeCarpenter = p.getGold();
        s.breakWindowBoard("w", 4);
        final GameSession.PowerUpResult carpenter = s.activatePowerUp(PowerUpType.CARPENTER, 70_000L);
        eq(GameSession.PowerUpOutcome.ACTIVATED, carpenter.outcome(), "activate Carpenter");
        eq(200L, carpenter.goldPerPlayer(), "Carpenter reports 200 G per player");
        check(s.getAllWindowDamage().isEmpty(), "Carpenter clears all broken window boards");
        eq(beforeCarpenter + 200L, p.getGold(), "Carpenter pays the first player 200");
        eq(200L, q.getGold(), "Carpenter pays every team member 200");

        final GameSession.PowerUpResult bonus = s.activatePowerUp(PowerUpType.BONUS_GOLD, 80_000L);
        eq(GameSession.PowerUpOutcome.ACTIVATED, bonus.outcome(), "activate Bonus Gold");
        eq(500L, bonus.goldPerPlayer(), "Bonus Gold reports 500 G per player");
        eq(beforeCarpenter + 700L, p.getGold(), "Bonus Gold pays the first player 500");
        eq(700L, q.getGold(), "Bonus Gold pays every team member 500");
        check(s.hasUsedBonusGold(), "Bonus Gold marked used");
        final long afterBonus = p.getGold();
        final GameSession.PowerUpResult secondBonus = s.activatePowerUp(PowerUpType.BONUS_GOLD, 81_000L);
        eq(GameSession.PowerUpOutcome.ALREADY_USED, secondBonus.outcome(), "Bonus Gold is once per game");
        eq(afterBonus, p.getGold(), "second Bonus Gold pays nothing");

        s.activatePowerUp(PowerUpType.SHOPPING_SPREE, 90_000L);
        eq(100L, s.getLuckyChestCost(1_000L, 90_000L), "Shopping Spree discount active");
        eq(1_000L, s.getLuckyChestCost(1_000L, 110_000L), "Shopping Spree discount ends at 20s");

        s.activatePowerUp(PowerUpType.INSTA_KILL, 200_000L);
        s.activatePowerUp(PowerUpType.INSTA_KILL, 205_000L);
        eq(215_000L, s.getPowerUpDeadlineMillis(PowerUpType.INSTA_KILL),
                "re-activating a timed power-up refreshes its deadline");

        // 2026-12-19 feedback: Double Gold doubles every gold source, including
        // the instant Carpenter / Bonus Gold payouts.
        final GamePlayer goldP = new GamePlayer(id(61), "Gold");
        final GameSession goldSession = running(goldP);
        goldSession.activatePowerUp(PowerUpType.DOUBLE_GOLD, 1_000L);
        final GameSession.PowerUpResult doubledCarpenter =
                goldSession.activatePowerUp(PowerUpType.CARPENTER, 2_000L);
        eq(400L, doubledCarpenter.goldPerPlayer(), "Double Gold doubles Carpenter to 400 G per player");
        final GameSession.PowerUpResult doubledBonus =
                goldSession.activatePowerUp(PowerUpType.BONUS_GOLD, 3_000L);
        eq(1_000L, doubledBonus.goldPerPlayer(), "Double Gold doubles Bonus Gold to 1000 G per player");
    }

    private static void testTeamServices() {
        final GamePlayer p = new GamePlayer(id(11), "Kim");
        final GamePlayer q = new GamePlayer(id(12), "Lee");
        final GameSession countdown = new GameSession("aa", new GamePlayer(id(13), "Max"));
        eq(GameSession.TeamServiceOutcome.NOT_RUNNING,
                countdown.tryUseTeamService(id(13), TeamService.AMMO_SUPPLY).outcome(),
                "team service needs RUNNING");
        eq(GameSession.TeamServiceOutcome.INVALID,
                countdown.tryUseTeamService(id(13), null).outcome(), "null team service invalid");

        final GameSession s = running(p, q);
        eq(GameSession.TeamServiceOutcome.UNKNOWN_PLAYER,
                s.tryUseTeamService(id(999), TeamService.AMMO_SUPPLY).outcome(), "unknown payer");
        eq(GameSession.TeamServiceOutcome.INSUFFICIENT_GOLD,
                s.tryUseTeamService(p.getUuid(), TeamService.AMMO_SUPPLY).outcome(),
                "team service insufficient gold");
        p.addGold(20_000L);
        q.getPistol().tryFire(0L);
        final long beforeAmmo = p.getGold();
        final GameSession.TeamServiceResult ammo = s.tryUseTeamService(p.getUuid(), TeamService.AMMO_SUPPLY);
        eq(GameSession.TeamServiceOutcome.SUCCESS, ammo.outcome(), "Ammo Supply succeeds");
        eq(1_000L, ammo.cost(), "Ammo Supply costs 1000");
        eq(beforeAmmo - 1_000L, p.getGold(), "Ammo Supply charged to payer");
        eq(WeaponType.PISTOL.getMagazineSize(), q.getPistol().getAmmoInMagazine(),
                "Ammo Supply refills teammate's pistol");
        check(ammo.revivedPlayers().isEmpty(), "Ammo Supply revives nobody");

        final long beforeNoop = p.getGold();
        final GameSession.TeamServiceResult noop = s.tryUseTeamService(p.getUuid(), TeamService.FULL_REVIVE);
        eq(GameSession.TeamServiceOutcome.NOTHING_TO_DO, noop.outcome(),
                "Full Revive with nobody downed is rejected");
        eq(beforeNoop, p.getGold(), "rejected Full Revive charges nothing");

        check(s.markPlayerDowned(q.getUuid()).justDowned(), "down second player");
        check(q.isDowned(), "second player downed");
        check(!s.isAllDown(), "one alive player keeps the session RUNNING");
        final GameSession.TeamServiceResult revive = s.tryUseTeamService(p.getUuid(), TeamService.FULL_REVIVE);
        eq(GameSession.TeamServiceOutcome.SUCCESS, revive.outcome(), "Full Revive succeeds");
        eq(2_000L, revive.cost(), "Full Revive costs 2000");
        eq(List.of(q.getUuid()), revive.revivedPlayers(), "Full Revive reports revived teammate");
        check(!q.isDowned(), "Full Revive makes teammate alive");
        eq(beforeNoop - 2_000L, p.getGold(), "Full Revive charged to payer");
        eq(GameSession.TeamServiceOutcome.NOTHING_TO_DO,
                s.tryUseTeamService(p.getUuid(), TeamService.FULL_REVIVE).outcome(),
                "second Full Revive has nobody to revive");

        final long beforeWrath = p.getGold();
        final GameSession.TeamServiceResult wrath1 = s.tryUseTeamService(p.getUuid(), TeamService.DRAGONS_WRATH);
        eq(GameSession.TeamServiceOutcome.SUCCESS, wrath1.outcome(), "first Dragon's Wrath succeeds");
        eq(3_000L, wrath1.cost(), "first Dragon's Wrath costs 3000");
        eq(1, s.getDragonsWrathUses(), "Dragon's Wrath use count 1");
        eq(4_000L, s.getDragonsWrathCost(), "next Dragon's Wrath costs 4000");
        final GameSession.TeamServiceResult wrath2 = s.tryUseTeamService(p.getUuid(), TeamService.DRAGONS_WRATH);
        eq(GameSession.TeamServiceOutcome.SUCCESS, wrath2.outcome(), "second Dragon's Wrath succeeds");
        eq(4_000L, wrath2.cost(), "second Dragon's Wrath costs 4000");
        eq(beforeWrath - 7_000L, p.getGold(), "Dragon's Wrath charges 3000 then 4000");
        eq(5_000L, s.getDragonsWrathCost(), "third Dragon's Wrath would cost 5000");

        final GamePlayer poor = new GamePlayer(id(14), "Ned");
        final GameSession s2 = running(poor);
        final GameSession.TeamServiceResult poorWrath = s2.tryUseTeamService(poor.getUuid(), TeamService.DRAGONS_WRATH);
        eq(GameSession.TeamServiceOutcome.INSUFFICIENT_GOLD, poorWrath.outcome(),
                "unaffordable Dragon's Wrath rejected");
        eq(0, s2.getDragonsWrathUses(), "unaffordable Dragon's Wrath does not increment uses");

        final GamePlayer solo = new GamePlayer(id(15), "Oli");
        final GameSession soloSession = running(solo);
        soloSession.markPlayerDowned(solo.getUuid());
        eq(GamePhase.GAME_OVER, soloSession.getPhase(), "solo down ends the game");
        check(!soloSession.revivePlayer(solo.getUuid()), "a GAME_OVER session refuses revive");
    }

    /**
     * 2026-12-19 §26.3-A: DEAD (25 s revive window expired) teammates are a
     * sub-state of downed. They are not counted as alive, cannot be revived by
     * the single-player revive or the Team Machine Full Revive, must not make
     * the Team Machine charge anything, and only come back at the next round.
     */
    private static void testDeadTeammatesAndTeamMachine() {
        final GamePlayer p = new GamePlayer(id(20), "Pam");
        final GamePlayer q = new GamePlayer(id(21), "Quin");
        final GamePlayer r = new GamePlayer(id(22), "Rae");
        final GameSession s = running(p, q, r);
        check(s.beginRound(1, 3), "dead-team session starts round 1");
        p.addGold(10_000L);
        final long pGold = p.getGold();

        // q goes down and its 25 s revive window expires -> DEAD.
        check(s.markPlayerDowned(q.getUuid()).justDowned(), "down q");
        check(s.markPlayerDead(q.getUuid()), "q becomes DEAD when its revive window expires");
        check(q.isDead() && q.isDowned(), "DEAD q stays downed (still a corpse / sidebar row)");
        eq(GamePhase.RUNNING, s.getPhase(), "two alive teammates keep the session RUNNING");
        check(!s.isAllDown(), "DEAD + alive teammates is not all-down");
        eq(2L, s.aliveCount(), "DEAD q is not counted alive");

        // Only DEAD downed teammates: Full Revive is NOTHING_TO_DO and free.
        final GameSession.TeamServiceResult deadOnly =
                s.tryUseTeamService(p.getUuid(), TeamService.FULL_REVIVE);
        eq(GameSession.TeamServiceOutcome.NOTHING_TO_DO, deadOnly.outcome(),
                "Full Revive with only DEAD teammates returns NOTHING_TO_DO");
        eq(pGold, p.getGold(), "rejected Full Revive with only DEAD teammates charges nothing");
        check(deadOnly.revivedPlayers().isEmpty(), "NOTHING_TO_DO Full Revive revives nobody");
        check(q.isDead() && q.isDowned(), "DEAD q stays DEAD after the rejected Full Revive");

        // The single-player revive path refuses DEAD as well and changes nothing.
        check(!s.revivePlayer(q.getUuid()), "revivePlayer refuses a DEAD player");
        check(q.isDead() && q.isDowned() && q.getGold() == 0L && q.getKills() == 0,
                "refused revive leaves DEAD q's state untouched");
        check(!s.markPlayerDead(q.getUuid()), "second markPlayerDead on DEAD q is a no-op");
        check(!q.revive(), "GamePlayer.revive() returns false for DEAD q");

        // A revivable teammate alongside the DEAD one: Full Revive only brings
        // back the revivable teammate, still charges its 2000 G once, and
        // leaves the DEAD teammate dead.
        check(s.markPlayerDowned(r.getUuid()).justDowned(), "down r (still revivable)");
        final long beforeFullRevive = p.getGold();
        final GameSession.TeamServiceResult revive =
                s.tryUseTeamService(p.getUuid(), TeamService.FULL_REVIVE);
        eq(GameSession.TeamServiceOutcome.SUCCESS, revive.outcome(),
                "Full Revive succeeds with one revivable teammate");
        eq(2_000L, revive.cost(), "Full Revive costs 2000 G");
        eq(List.of(r.getUuid()), revive.revivedPlayers(),
                "Full Revive reports only the revivable teammate, never DEAD q");
        check(!r.isDowned() && !r.isDead(), "r is alive after Full Revive");
        check(q.isDead() && q.isDowned(), "DEAD q is not revived by Full Revive");
        eq(beforeFullRevive - 2_000L, p.getGold(), "Full Revive charged the payer exactly 2000 G");

        // Now only DEAD q remains downed: another Full Revive is free and rejected.
        final long afterFullRevive = p.getGold();
        eq(GameSession.TeamServiceOutcome.NOTHING_TO_DO,
                s.tryUseTeamService(p.getUuid(), TeamService.FULL_REVIVE).outcome(),
                "Full Revive with only DEAD q left returns NOTHING_TO_DO");
        eq(afterFullRevive, p.getGold(), "the second rejected Full Revive charges nothing");
        check(q.isDead() && q.isDowned(), "DEAD q is still DEAD after the second rejection");

        // Next round start brings DEAD q back; nothing is left for Full Revive.
        final List<UUID> roundStart = s.reviveAllAtRoundStart();
        eq(List.of(q.getUuid()), roundStart, "reviveAllAtRoundStart returns DEAD q");
        check(!q.isDead() && !q.isDowned(), "round-start revive clears q's DEAD + downed flags");
        eq(3L, s.aliveCount(), "all three teammates are alive after the round-start revive");
        check(s.reviveAllAtRoundStart().isEmpty(), "second reviveAllAtRoundStart is a no-op");
        eq(GameSession.TeamServiceOutcome.NOTHING_TO_DO,
                s.tryUseTeamService(p.getUuid(), TeamService.FULL_REVIVE).outcome(),
                "Full Revive after the round-start revive has nobody to revive");
        eq(afterFullRevive, p.getGold(), "Full Revive after the round-start revive charges nothing");

        // After the round-start revive the teammate is a normal revivable player.
        check(s.markPlayerDowned(q.getUuid()).justDowned(), "q can be downed again next round");
        check(!q.isDead(), "re-downed q is not DEAD");
        check(s.revivePlayer(q.getUuid()), "revivePlayer works again for re-downed q");
        check(!q.isDowned() && !q.isDead(), "q is alive after the normal revivePlayer");

        // GAME_OVER never accepts DEAD and never revives at round start.
        final GamePlayer solo = new GamePlayer(id(24), "Sol");
        final GameSession gone = running(solo);
        gone.markPlayerDowned(solo.getUuid());
        eq(GamePhase.GAME_OVER, gone.getPhase(), "solo down flips to GAME_OVER");
        check(!gone.markPlayerDead(solo.getUuid()), "GAME_OVER refuses markPlayerDead");
        check(!solo.isDead() && solo.isDowned(), "the solely downed player stays non-DEAD in GAME_OVER");
        check(gone.reviveAllAtRoundStart().isEmpty(), "GAME_OVER refuses reviveAllAtRoundStart");
    }

    /** 2026-12-19 feedback: the sidebar's area line follows the four AA rooms. */
    private static void testAreaRegions() {
        eq(4, AARegions.names().size(), "AA has four named rooms");
        eq(AARegions.PARK_ENTRANCE, AARegions.names().get(0), "Park Entrance listed first");
        eq(AARegions.PARK_ENTRANCE, AARegions.areaAt(10.5, 27.5), "spawn is Park Entrance");
        eq(AARegions.PARK_ENTRANCE, AARegions.areaAt(6.5, 27.5), "armor shop is Park Entrance");
        eq(AARegions.PARK_ENTRANCE, AARegions.areaAt(-5.5, 27.5), "ammo refill is Park Entrance");
        eq(AARegions.PARK_ENTRANCE, AARegions.areaAt(-13.5, 12.5), "rifle shop is Park Entrance");
        eq(AARegions.PARK_ENTRANCE, AARegions.areaAt(0.5, -14.5), "north end of Park Entrance");
        eq(AARegions.BUMPER_CARS, AARegions.areaAt(20.5, 0.5), "Bumper Cars centre");
        eq(AARegions.BUMPER_CARS, AARegions.areaAt(15.5, -8.5), "Bumper Cars north-west corner");
        eq(AARegions.FERRIS_WHEEL, AARegions.areaAt(21.5, 31.5), "Ferris Wheel ultimate machine");
        eq(AARegions.FERRIS_WHEEL, AARegions.areaAt(15.5, 20.5), "Ferris Wheel west edge");
        eq(AARegions.ROLLER_COASTER, AARegions.areaAt(-23.5, 32.5), "Roller Coaster lucky chest");
        eq(AARegions.ROLLER_COASTER, AARegions.areaAt(-23.5, 24.5), "Roller Coaster window");
        // Door thresholds stay Park Entrance until the player is inside the room.
        eq(AARegions.PARK_ENTRANCE, AARegions.areaAt(12.5, 22.5), "Ferris door threshold is Park Entrance");
        eq(AARegions.PARK_ENTRANCE, AARegions.areaAt(-13.5, 22.5), "Roller door threshold is Park Entrance");
    }

    /** 2026-12-19 feedback: sidebar "Time:" row counts from the RUNNING start. */
    private static void testSessionClock() {
        final GamePlayer timed = new GamePlayer(id(60), "Tick");
        final GameSession timedSession = new GameSession("aa", timed);
        eq(0L, timedSession.getElapsedMillis(12_345L), "countdown session has no elapsed time");
        eq(0L, timedSession.getStartedAtMillis(), "countdown session has no start timestamp");
        check(timedSession.markRunning(), "session enters RUNNING for the clock test");
        final long start = timedSession.getStartedAtMillis();
        check(start > 0L, "RUNNING records the start timestamp");
        eq(5_000L, timedSession.getElapsedMillis(start + 5_000L), "elapsed time counts from RUNNING");
        eq(0L, timedSession.getElapsedMillis(start - 1_000L), "elapsed time never goes negative");
    }

    /**
     * 2026-12-19 feedback: Lucky Chest roll music per the A-level capture
     * (游戏事件音效考证.md §3D.1 / 原始资料/幸运箱抽奖实抓_sound_sequence_2026-12-19_22-24-18-311.json):
     * 9032 ms = 181 ticks normally, 20 {@code block.note_block.pling} notes at
     * volume 2.0 on the captured four-note motif × 5 rounds and ritardando
     * timeline. 2026-12-21 19:35 user feedback: Shopping Spree keeps the
     * 68-tick / 3.4 s (B-level) roll but plays only the first 10 captured
     * notes at the <b>original captured rate</b> (ticks 6..67, no speed-up)
     * and reveals at tick 68. The old 4.0 s / 2.0 s roll, 10-note ascending
     * arpeggio, fixed 8/4-tick interval and HAT ticks are gone.
     */
    private static void testLuckyChestRollTiming() {
        // Durations: captured 9032 ms normal, B-level 3.4 s Spree.
        eq(181L, LuckyChestClaimRules.rollDurationTicks(false),
                "normal Lucky Chest roll is 181 ticks (A-level capture: 9032 ms)");
        eq(68L, LuckyChestClaimRules.rollDurationTicks(true),
                "Shopping Spree roll is 68 ticks / 3.4 s (B-level NamuWiki)");
        eq(9032L, (long) LuckyChestClaimRules.ROLL_DURATION_MILLIS,
                "captured normal roll lasts 9032 ms");
        eq(3400L, (long) LuckyChestClaimRules.SPREE_ROLL_DURATION_MILLIS,
                "Shopping Spree roll lasts 3400 ms");
        eq(20L, (long) LuckyChestClaimRules.ROLL_NOTE_COUNT, "one roll has twenty pling notes");
        eq(10L, (long) LuckyChestClaimRules.SPREE_ROLL_NOTE_COUNT,
                "Shopping Spree plays exactly ten pling notes");

        // Captured volumes: open 1.0, every pling 2.0.
        eq(1.0, (double) LuckyChestClaimRules.CHEST_OPEN_VOLUME, "chest open volume is 1.0");
        eq(1.0, (double) LuckyChestClaimRules.CHEST_OPEN_PITCH, "chest open pitch is 1.0");
        eq(2.0, (double) LuckyChestClaimRules.ROLL_NOTE_VOLUME, "every roll pling is volume 2.0");

        // 20-note pitch sequence: captured motif 0.63492066 → 1.0 → 1.4920635 → 1.0 × 5.
        final float[] pitches = LuckyChestClaimRules.rollJinglePitches(false);
        eq(20L, (long) pitches.length, "jingle has twenty notes");
        final float[] motif = {0.63492066f, 1.0f, 1.4920635f, 1.0f};
        for (int i = 0; i < pitches.length; i++) {
            check(pitches[i] == motif[i % motif.length],
                    "pling #" + i + " pitch is captured motif note " + (i % motif.length)
                            + " (got " + pitches[i] + ")");
        }
        check(pitches[0] == 0.63492066f, "first pling is the captured low note 0.63492066");
        check(pitches[2] == 1.4920635f, "third pling is the captured high note 1.4920635");
        check(pitches[4] == 0.63492066f, "second round restarts the captured motif");
        check(pitches[18] == 1.4920635f, "fifth round high note is index 18");
        check(pitches[19] == 1.0f, "final pling is the captured middle 1.0 note");
        final float[] spreePitches = LuckyChestClaimRules.rollJinglePitches(true);
        eq(10L, (long) spreePitches.length, "Spree jingle has ten notes (the first 10 of the capture)");
        for (int i = 0; i < spreePitches.length; i++) {
            check(spreePitches[i] == pitches[i],
                    "Spree pling #" + i + " reuses captured motif note " + (i % motif.length));
        }
        check(spreePitches != pitches, "Spree jingle pitches are a separate defensive copy");
        final float[] copy = LuckyChestClaimRules.rollJinglePitches();
        check(copy != pitches, "jingle pitches are a defensive copy");
        check(java.util.Arrays.equals(pitches, copy), "defensive copy keeps the captured pitches");

        // Captured millisecond timeline, verbatim from the raw JSON (§3D.1).
        // No HAT ticks, no experience-orb sound, no button click in the capture.
        final int[] capturedMs = {
                278, 520, 779, 1165, 1366, 1753, 2070, 2424, 2860, 3346,
                3807, 4217, 4777, 5322, 6004, 6422, 7076, 7739, 8411, 9032
        };
        for (int i = 0; i < capturedMs.length; i++) {
            eq((long) capturedMs[i], (long) LuckyChestClaimRules.rollNoteOffsetMillis(i),
                    "captured pling #" + i + " offset in ms");
        }

        // Normal: round(ms / 50) — 278 ms → 6 ticks, 9032 ms → 181 ticks; the
        // gaps grow overall (ritardando from the capture).
        final long[] normalTicks = {
                6L, 10L, 16L, 23L, 27L, 35L, 41L, 48L, 57L, 67L,
                76L, 84L, 96L, 106L, 120L, 128L, 142L, 155L, 168L, 181L
        };
        long previous = 0L;
        for (int i = 0; i < normalTicks.length; i++) {
            final long offset = LuckyChestClaimRules.rollNoteOffsetTicks(i, false);
            eq(normalTicks[i], offset, "normal pling #" + i + " tick offset");
            check(offset > previous, "normal pling #" + i + " plays strictly after the previous note");
            check(offset <= LuckyChestClaimRules.rollDurationTicks(false),
                    "normal pling #" + i + " is not scheduled past the reveal");
            previous = offset;
        }
        eq(6L, LuckyChestClaimRules.rollNoteOffsetTicks(0, false), "278 ms → 6 ticks");
        eq(181L, LuckyChestClaimRules.rollNoteOffsetTicks(19, false),
                "9032 ms last pling lands on tick 181 (the reveal tick)");
        eq(LuckyChestClaimRules.rollDurationTicks(false),
                LuckyChestClaimRules.rollNoteOffsetTicks(19, false),
                "normal roll length covers the last captured note");
        check(LuckyChestClaimRules.rollNoteOffsetTicks(10, false)
                        - LuckyChestClaimRules.rollNoteOffsetTicks(0, false)
                        > LuckyChestClaimRules.rollNoteOffsetTicks(4, false),
                "normal pling gaps widen overall (ritardando, not a fixed interval)");

        // Shopping Spree (user 2026-12-21 19:35): only the first 10 captured
        // notes play, at the ORIGINAL captured rate — the same round(ms / 50)
        // ticks as the normal roll (6..67), never squeezed onto 68 ticks.
        final long[] spreeTicks = {
                6L, 10L, 16L, 23L, 27L, 35L, 41L, 48L, 57L, 67L
        };
        eq((long) LuckyChestClaimRules.SPREE_ROLL_NOTE_COUNT, (long) spreeTicks.length,
                "Spree tick table covers all 10 Spree notes");
        previous = -1L;
        for (int i = 0; i < spreeTicks.length; i++) {
            final long offset = LuckyChestClaimRules.rollNoteOffsetTicks(i, true);
            eq(spreeTicks[i], offset, "spree pling #" + i + " tick offset (original rate)");
            eq(normalTicks[i], offset, "spree pling #" + i + " uses the normal captured rate");
            check(offset > previous, "spree pling #" + i + " plays strictly after the previous note");
            check(offset < LuckyChestClaimRules.rollDurationTicks(true),
                    "spree pling #" + i + " lands before the tick-68 reveal");
            previous = offset;
        }
        eq(6L, LuckyChestClaimRules.rollNoteOffsetTicks(0, true),
                "spree 278 ms → 6 ticks (not squeezed)");
        eq(67L, LuckyChestClaimRules.rollNoteOffsetTicks(9, true),
                "spree 10th and last pling lands on tick 67");
        eq(68L, LuckyChestClaimRules.rollDurationTicks(true),
                "Spree reveal stays on tick 68 (3.4 s)");
        check(LuckyChestClaimRules.rollNoteOffsetTicks(9, true)
                        < LuckyChestClaimRules.rollDurationTicks(true),
                "Spree's last (10th) pling lands one tick before the tick-68 reveal");

        // Out-of-range note indexes are rejected: 0..19 for a normal roll,
        // 0..9 for Shopping Spree.
        expectThrows(IndexOutOfBoundsException.class,
                () -> LuckyChestClaimRules.rollNoteOffsetTicks(20, false),
                "roll note index 20 is rejected");
        expectThrows(IndexOutOfBoundsException.class,
                () -> LuckyChestClaimRules.rollNoteOffsetTicks(10, true),
                "Spree roll note index 10 is rejected (only 10 notes play)");
        expectThrows(IndexOutOfBoundsException.class,
                () -> LuckyChestClaimRules.rollNoteOffsetTicks(-1, true),
                "roll note index -1 is rejected");
        expectThrows(IndexOutOfBoundsException.class,
                () -> LuckyChestClaimRules.rollNoteOffsetMillis(20),
                "roll note millisecond index 20 is rejected");
        eq(normalTicks[10], LuckyChestClaimRules.rollNoteOffsetTicks(10, false),
                "normal roll still plays notes 10..19 (index 10 unaffected)");
    }

    /**
     * 2026-12-20 feedback: Lucky Chest roll exhibit ("每个音阶更换一个展示武器").
     * The current item starts at pool index 0 and advances by one on each of
     * the roll pling ticks (20 notes normally; the first 10 at the original
     * captured rate under Shopping Spree), wrapping around the map pool in map
     * order; the map pool can be parsed into the exhibit cycle with a
     * single-reward fallback. (The three-line hologram itself is built from
     * Adventure components in the Bukkit-facing service, outside this
     * pure-JDK test.)
     */
    private static void testLuckyChestRollExhibit() {
        // Before the first pling the chest already shows pool item 0.
        eq(0, LuckyChestClaimRules.rollDisplayIndex(0, 10), "initial exhibit is pool item 0");
        // Each pling advances one step in map order.
        eq(1, LuckyChestClaimRules.rollDisplayIndex(1, 10), "first pling shows the next pool item");
        eq(2, LuckyChestClaimRules.rollDisplayIndex(2, 10), "second pling shows pool item 2");
        eq(9, LuckyChestClaimRules.rollDisplayIndex(9, 10), "ninth pling shows the last of ten pool items");
        eq(0, LuckyChestClaimRules.rollDisplayIndex(10, 10), "tenth pling wraps back to pool item 0");
        eq(0, LuckyChestClaimRules.rollDisplayIndex(20, 10), "twenty plings over ten items = two full cycles");
        eq(6, LuckyChestClaimRules.rollDisplayIndex(20, 7), "twenty plings over seven items end at index 6");
        eq(2, LuckyChestClaimRules.rollDisplayIndex(19, 17), "twenty pling notes cycle any pool size (index 2 for 17)");

        // With the bundled AA pool (10 items) every one of the 20 notes changes
        // the exhibit and all 10 items are exhibited exactly twice.
        final int aaPoolSize = 10;
        final int[] visits = new int[aaPoolSize];
        int lastIndex = LuckyChestClaimRules.rollDisplayIndex(0, aaPoolSize);
        for (int note = 1; note <= LuckyChestClaimRules.ROLL_NOTE_COUNT; note++) {
            final int index = LuckyChestClaimRules.rollDisplayIndex(note, aaPoolSize);
            check(index >= 0 && index < aaPoolSize, "exhibit index in range at note " + note);
            check(index != lastIndex, "exhibit changes on pling #" + note);
            lastIndex = index;
            visits[index]++;
        }
        for (int i = 0; i < aaPoolSize; i++) {
            eq(2L, (long) visits[i], "pool item " + i + " is exhibited twice over 20 plings");
        }

        // The exhibit steps on the same 20 pling ticks as the A-level sound
        // timeline (normal offsets 6..181): one exhibit change per note, same
        // circular order, and the 20th pling lands on the reveal tick.
        int played = 0;
        long previousOffset = -1L;
        for (int note = 0; note < LuckyChestClaimRules.ROLL_NOTE_COUNT; note++) {
            final long offset = LuckyChestClaimRules.rollNoteOffsetTicks(note, false);
            check(offset > previousOffset, "pling #" + note + " strictly later than the previous pling");
            previousOffset = offset;
            played++;
            eq(played % aaPoolSize, LuckyChestClaimRules.rollDisplayIndex(played, aaPoolSize),
                    "exhibit after pling #" + (note + 1) + " follows the captured sound tick");
        }
        eq((long) LuckyChestClaimRules.ROLL_NOTE_COUNT, (long) played,
                "the exhibit advances once per captured pling note (20)");
        eq(LuckyChestClaimRules.rollDurationTicks(false), previousOffset,
                "the 20th exhibit change happens on the reveal tick");
        // Shopping Spree plays only the first 10 notes at the original rate
        // (ticks 6..67): the exhibit advances 10 times, once per pling, and
        // the last change happens on tick 67 — one tick before the tick-68
        // reveal.
        final long[] spreeTicks = {
                6L, 10L, 16L, 23L, 27L, 35L, 41L, 48L, 57L, 67L
        };
        final int spreePoolSize = 10;
        final int[] spreeVisits = new int[spreePoolSize];
        int spreeLastIndex = LuckyChestClaimRules.rollDisplayIndex(0, spreePoolSize);
        long spreePrevious = -1L;
        for (int note = 0; note < LuckyChestClaimRules.SPREE_ROLL_NOTE_COUNT; note++) {
            final long offset = LuckyChestClaimRules.rollNoteOffsetTicks(note, true);
            eq(spreeTicks[note], offset, "spree pling #" + note + " tick offset (original rate)");
            check(offset > spreePrevious, "spree pling #" + note + " tick strictly later than the previous");
            spreePrevious = offset;
            final int index = LuckyChestClaimRules.rollDisplayIndex(note + 1, spreePoolSize);
            check(index != spreeLastIndex, "spree exhibit changes on pling #" + (note + 1));
            spreeLastIndex = index;
            spreeVisits[index]++;
        }
        eq(10L, (long) LuckyChestClaimRules.SPREE_ROLL_NOTE_COUNT,
                "Spree plays exactly 10 pling notes (10 exhibit advances)");
        for (int i = 0; i < spreePoolSize; i++) {
            eq(1L, (long) spreeVisits[i],
                    "Spree pool item " + i + " is exhibited once over its 10 plings");
        }
        eq(67L, spreePrevious, "Spree's 10th and last exhibit change happens on tick 67");
        eq(LuckyChestClaimRules.rollDurationTicks(true) - 1L, spreePrevious,
                "Spree's last pling is one tick before the tick-68 reveal");
        check(spreePrevious < LuckyChestClaimRules.rollDurationTicks(true),
                "Spree exhibit ends before the reveal (no 20th change, no tick-68 squeeze)");

        // Degenerate inputs stay on item 0 / fall back safely.
        eq(0, LuckyChestClaimRules.rollDisplayIndex(5, 1), "single-item pool stays on its only item");
        eq(0, LuckyChestClaimRules.rollDisplayIndex(5, 0), "empty pool yields index 0");
        eq(0, LuckyChestClaimRules.rollDisplayIndex(5, -3), "negative pool size yields index 0");
        eq(0, LuckyChestClaimRules.rollDisplayIndex(-1, 10), "negative note count yields index 0");

        // Pool parsing keeps map order and skips malformed / ineligible tokens.
        final List<String> tokens = List.of(
                "skill:heal", "weapon:rifle", "bogus:token", "weapon:not_a_gun",
                "weapon:shotgun", "skill:lightning_rod", "weapon:knife");
        final List<LuckyReward> parsed = LuckyChestClaimRules.rollDisplayPool(tokens, null);
        eq(4L, (long) parsed.size(), "pool parser keeps only the four valid reward tokens");
        eq(LuckyReward.parse("skill:heal"), parsed.get(0), "pool order 0: skill:heal");
        eq(LuckyReward.parse("weapon:rifle"), parsed.get(1), "pool order 1: weapon:rifle");
        eq(LuckyReward.parse("weapon:shotgun"), parsed.get(2), "pool order 2: weapon:shotgun");
        eq(LuckyReward.parse("skill:lightning_rod"), parsed.get(3), "pool order 3: skill:lightning_rod");

        // An empty / unavailable pool falls back to the rolled reward itself.
        final LuckyReward fallback = LuckyReward.parse("weapon:zapper");
        eq(List.of(fallback), LuckyChestClaimRules.rollDisplayPool(List.of(), fallback),
                "empty pool falls back to the rolled reward");
        eq(List.of(fallback), LuckyChestClaimRules.rollDisplayPool(null, fallback),
                "null pool falls back to the rolled reward");
        eq(List.of(fallback), LuckyChestClaimRules.rollDisplayPool(List.of("nonsense"), fallback),
                "all-invalid pool falls back to the rolled reward");
        check(LuckyChestClaimRules.rollDisplayPool(List.of(), null).isEmpty(),
                "no pool and no fallback yields an empty exhibit pool");
    }

    @SuppressWarnings("unchecked")
    private static void testMapLoaderComponents() throws Exception {
        final Path aa = Path.of("plugin", "src", "main", "resources", "maps", "aa.yml");
        check(Files.exists(aa), "bundled aa.yml exists for map test: " + aa.toAbsolutePath());
        final MapDefinition map;
        try (var in = Files.newInputStream(aa)) {
            map = MapLoader.load(in);
        }
        eq(10L, map.components().size(),
                "bundled map has 10 components (3 provisional demos + 7 confirmed real)");
        eq(3L, map.components().stream().filter(c -> !c.confirmed()).count(),
                "all remaining bundled M3/M4 fixtures are explicitly provisional");
        eq(7L, map.components().stream().filter(ComponentDefinition::confirmed).count(),
                "seven confirmed real AA components");
        eq(0L, map.components().stream().filter(c -> c.type() == ComponentType.POWER_SWITCH).count(),
                "no power switch: AA has no Power Station");
        eq(2L, map.components().stream().filter(c -> c.type() == ComponentType.ARMOR_SHOP).count(),
                "demo + real armor shop");
        eq(2L, map.components().stream().filter(c -> c.type() == ComponentType.LUCKY_CHEST).count(),
                "demo + real lucky chest");
        eq(0L, map.components().stream().filter(c -> c.type() == ComponentType.TEAM_MACHINE).count(),
                "no team machine in AA");
        eq(2L, map.components().stream().filter(c -> c.type() == ComponentType.ULTIMATE_MACHINE).count(),
                "demo + real Ultimate Machine");
        eq(0L, map.components().stream().filter(c -> c.type() == ComponentType.PERK_MACHINE).count(),
                "no standalone perk machines: AA uses one vending machine");
        eq(1L, map.components().stream().filter(c -> c.type() == ComponentType.PERK_VENDING).count(),
                "one real perk vending machine");
        eq(1L, map.components().stream().filter(c -> c.type() == ComponentType.AMMO_REFILL).count(),
                "one real generic Ammo Refill point");
        eq(2L, map.components().stream().filter(c -> c.type() == ComponentType.WEAPON_SHOP).count(),
                "two real weapon shops (Rifle + Shotgun)");
        // 2026-12-20 10:53 user feedback: "Lucky Chest 不应该包含已经正常售卖的武器
        // 比如普通步枪 霰弹枪" — the base Rifle/Shotgun have 500 G shops, so the
        // pool dropped from 10 to 8 rewards.
        eq(8L, map.luckyChestPool().size(), "eight Lucky Chest rewards (no normally sold weapons)");
        check(map.luckyChestPool().contains("skill:heal")
                && map.luckyChestPool().contains("skill:lightning_rod")
                && !map.luckyChestPool().contains("weapon:rifle")
                && !map.luckyChestPool().contains("weapon:shotgun")
                && map.luckyChestPool().contains("weapon:flamethrower")
                && map.luckyChestPool().contains("weapon:gold_digger")
                && map.luckyChestPool().contains("weapon:puncher")
                && map.luckyChestPool().contains("weapon:zapper")
                && map.luckyChestPool().contains("weapon:rainbow_rifle")
                && map.luckyChestPool().contains("weapon:double_barrel_shotgun"),
                "Lucky Chest pool = both skills + the six non-shop weapons; rifle/shotgun removed");
        int extraTriggers = 0;
        for (final ComponentDefinition component : map.components()) {
            check(map.componentAt(component.trigger()).isPresent(), "trigger lookup " + component.id());
            eq(component, map.component(component.id()).orElse(null), "id lookup " + component.id());
            for (final BlockPos extra : component.extraTriggers()) {
                extraTriggers++;
                eq(component, map.componentAt(extra).orElse(null),
                        "extra trigger lookup " + component.id() + " " + extra);
            }
            if (component.type() == ComponentType.WEAPON_SHOP) {
                check(WeaponShopRules.isShopWeapon(WeaponType.byId(component.weaponId())),
                        "valid base weapon on " + component.id());
                eq(500L, component.cost(), "weapon shop base price 500 G on " + component.id());
            }
        }
        eq(29L, (long) extraTriggers,
                "29 extra triggers in the bundled map: 28 vending body blocks + lucky chest right half");
        for (final String removed : List.of("m4_demo_power_switch", "m4_demo_team_machine",
                "m4_demo_perk_speed", "m4_demo_perk_frozen_bullets", "m4_demo_perk_quick_fire",
                "m4_demo_perk_quick_revive", "m4_demo_perk_extra_health")) {
            check(map.component(removed).isEmpty(), "removed demo component is gone: " + removed);
        }
        check(map.componentAt(new BlockPos(10, 71, 28)).isEmpty(),
                "removed demo power switch trigger (10,71,28) is gone");
        check(map.componentAt(new BlockPos(13, 71, 22)).isEmpty(),
                "removed demo Extra Health trigger (13,71,22) is gone");

        // ---- Real AA components: exact triggers, area radius, extra triggers.
        final ComponentDefinition vending = map.component("real_perk_vending_bumper").orElseThrow();
        eq(ComponentType.PERK_VENDING, vending.type(), "real perk vending type");
        eq(new BlockPos(14, 72, -7), vending.trigger(),
                "real perk vending trigger is the oak_button at (14,72,-7)");
        // 2026-12-20 15:4x: the player marked the whole machine (“贩卖机整体”,
        // 29 blocks). All 29 are exact triggers and the area radius is gone
        // (radius 0, like the Ultimate Machine / Lucky Chest) so adjacent
        // unmarked blocks never open the vending menu.
        eq(0.0, vending.radius(),
                "real perk vending is exact-trigger-only (radius 0; touch rule)");
        check(!vending.requiresPower(), "real perk vending does not require power in the bundled config");
        check(vending.confirmed(), "real perk vending is confirmed");
        check(vending.perkId().isEmpty(), "perk_vending has no single perk");
        final List<BlockPos> expectedVendingBody = List.of(
                new BlockPos(14, 72, -7),
                new BlockPos(16, 71, -8), new BlockPos(16, 71, -9),
                new BlockPos(16, 72, -9), new BlockPos(16, 72, -8),
                new BlockPos(15, 71, -8), new BlockPos(14, 71, -8),
                new BlockPos(14, 71, -9), new BlockPos(14, 72, -9),
                new BlockPos(14, 72, -8), new BlockPos(15, 72, -8),
                new BlockPos(15, 73, -8), new BlockPos(16, 73, -8),
                new BlockPos(15, 74, -8), new BlockPos(14, 73, -8),
                new BlockPos(14, 74, -7), new BlockPos(14, 75, -8),
                new BlockPos(16, 75, -8), new BlockPos(16, 74, -8),
                new BlockPos(15, 75, -8), new BlockPos(13, 74, -8),
                new BlockPos(14, 74, -9), new BlockPos(14, 73, -9),
                new BlockPos(16, 73, -9), new BlockPos(16, 74, -9),
                new BlockPos(16, 75, -9), new BlockPos(16, 76, -8),
                new BlockPos(15, 76, -8), new BlockPos(14, 76, -8));
        eq(28L, (long) vending.extraTriggers().size(),
                "vending has the other 28 marked body blocks as extra triggers");
        eq(expectedVendingBody, vending.allTriggers(),
                "vending allTriggers = main button + 28 marked body blocks (29 unique)");
        eq(29L, (long) new java.util.HashSet<>(vending.allTriggers()).size(),
                "vending trigger list has no duplicates");
        for (final BlockPos trigger : expectedVendingBody) {
            eq(vending, map.componentAt(trigger).orElse(null),
                    "vending marked block is clickable: " + trigger);
        }
        check(map.componentAt(new BlockPos(14, 72, -6)).isEmpty(),
                "a block next to the vending button is not an exact trigger");
        check(map.componentAt(new BlockPos(15, 72, -7)).isEmpty(),
                "an unmarked block in front of the vending machine is not an exact trigger");
        check(map.componentNear(new BlockPos(14, 72, -6)).isEmpty(),
                "componentNear no longer falls back to the block in front of the vending button");
        check(map.componentNear(new BlockPos(15, 72, -6)).isEmpty(),
                "componentNear no longer falls back to the diagonal block at 1.41");
        check(map.componentNear(new BlockPos(15, 72, -7)).isEmpty(),
                "componentNear no longer falls back to the unmarked block beside the button");
        check(map.componentNear(new BlockPos(14, 72, -7)).isEmpty(),
                "componentNear never returns the radius-0 vending component");
        // 2026-12-21 task-25 “贩卖机现在点不动了”: the interaction range is the
        // UNION of the legacy 15:4x front body-box (front = pz - (maxZ+0.5) in
        // (-0.25, 1.5], px in [13, 17], |py-72| <= 1.0; constants restored
        // verbatim from a1f0308) and the 17:2x touch test (player hitbox
        // [px±0.3] × [py, py+1.8] × [pz±0.3] within 0.25 of any of the 29
        // marked blocks on every axis). Either rule passing allows the click,
        // so old front-band positions AND side/back/corner/top contact work;
        // positions outside both are rejected.
        eq(1.5, VendingInteractionRules.VENDING_INTERACTION_RANGE,
                "legacy front range 1.5 restored (a1f0308)");
        eq(0.25, VendingInteractionRules.VENDING_FRONT_MARGIN,
                "legacy front margin 0.25 restored (a1f0308)");
        eq(1.0, VendingInteractionRules.VENDING_VERTICAL_TOLERANCE,
                "legacy vertical tolerance 1.0 restored (a1f0308)");
        eq(0.3, VendingInteractionRules.PLAYER_HITBOX_HALF_WIDTH,
                "vending hitbox half-width is 0.3");
        eq(1.8, VendingInteractionRules.PLAYER_HITBOX_HEIGHT,
                "vending hitbox height is 1.8");
        eq(0.25, VendingInteractionRules.VENDING_TOUCH_TOLERANCE,
                "vending touch tolerance is 0.25");
        // Legacy front body-box positions (touch rule alone rejects them: gap
        // 0.3..0.7 to the front face) are accepted again through the union.
        check(VendingInteractionRules.isInFront(vending, 14.5, 72.0, -5.4),
                "vending union: legacy front 1.1 (z=-5.4) passes via the old box");
        check(!VendingInteractionRules.isTouching(vending, 14.5, 72.0, -5.4),
                "vending union: touch rule alone rejects z=-5.4 (gap 0.3)");
        check(VendingInteractionRules.isInFrontBox(vending, 14.5, 72.0, -5.4),
                "vending union: legacy box alone accepts z=-5.4");
        check(VendingInteractionRules.isInFront(vending, 14.5, 72.0, -5.0),
                "vending union: legacy front 1.5 inclusive (z=-5.0) passes");
        check(VendingInteractionRules.isInFront(vending, 13.0, 72.0, -5.0),
                "vending union: legacy x footprint left edge x=13 passes");
        check(VendingInteractionRules.isInFront(vending, 17.0, 72.0, -5.0),
                "vending union: legacy x footprint right edge x=17 passes");
        check(VendingInteractionRules.isInFront(vending, 16.5, 72.0, -5.5),
                "vending union: right half at legacy front 1.0 passes");
        check(VendingInteractionRules.isInFront(vending, 14.5, 71.0, -5.2),
                "vending union: legacy py 71 (vertical tolerance) passes");
        check(VendingInteractionRules.isInFront(vending, 14.5, 73.0, -5.0),
                "vending union: legacy py 73 (vertical tolerance) passes");
        check(VendingInteractionRules.isInFront(vending, 14.5, 72.0, -6.4),
                "vending union: inside the legacy front margin (z=-6.4) passes");
        // Side/back positions: the legacy box alone rejects them, the touch
        // rule accepts them, and the union keeps them (task-46 preserved).
        check(!VendingInteractionRules.isInFrontBox(vending, 17.5, 72.0, -7.5),
                "vending union: legacy box rejects the side x=17.5");
        check(VendingInteractionRules.isTouching(vending, 17.5, 72.0, -7.5),
                "vending union: touch rule accepts the side x=17.5");
        check(VendingInteractionRules.isInFront(vending, 17.5, 72.0, -7.5),
                "vending union: union accepts the side x=17.5");
        // front: hugging the oak_button face / standing on the adjacent block
        check(VendingInteractionRules.isInFront(vending, 14.5, 72.0, -5.5),
                "vending touch: front adjacent block centre (gap 0.2)");
        check(VendingInteractionRules.isInFront(vending, 14.5, 72.0, -5.7),
                "vending touch: hugging the oak_button face (gap 0)");
        check(VendingInteractionRules.isInFront(vending, 16.5, 72.0, -6.5),
                "vending touch: right half in the z=-7 recess (gap 0.2)");
        // sides
        check(VendingInteractionRules.isInFront(vending, 13.5, 72.0, -7.5),
                "vending touch: left side (gap 0.2)");
        check(VendingInteractionRules.isInFront(vending, 17.5, 72.0, -7.5),
                "vending touch: right side (gap 0.2)");
        check(VendingInteractionRules.isInFront(vending, 12.5, 74.0, -7.5),
                "vending touch: left protrusion block (13,74,-8) from the side one floor up");
        // back and corners
        check(VendingInteractionRules.isInFront(vending, 14.5, 72.0, -9.5),
                "vending touch: directly behind (gap 0.2)");
        check(VendingInteractionRules.isInFront(vending, 17.5, 72.0, -9.5),
                "vending touch: back-right corner (0.2 on X and Z)");
        check(VendingInteractionRules.isInFront(vending, 13.5, 72.0, -9.5),
                "vending touch: back-left corner (0.2 on X and Z)");
        // vertical: the 1.8-block hitbox spans several marked layers
        check(VendingInteractionRules.isInFront(vending, 14.5, 74.5, -5.5),
                "vending touch: in front of the upper (14,74,-7) block");
        check(VendingInteractionRules.isInFront(vending, 15.5, 77.0, -7.5),
                "vending touch: standing on the top marked blocks (y=76)");
        check(VendingInteractionRules.isInFront(vending, 15.5, 77.2, -7.5),
                "vending touch: hovering 0.2 above the roof, within tolerance");
        // clearly too far outside BOTH rules
        check(!VendingInteractionRules.isInFront(vending, 14.5, 72.0, -4.9),
                "vending union: front 1.6 (> 1.5) and touch gap 0.8 rejected");
        check(!VendingInteractionRules.isInFront(vending, 14.5, 72.0, -4.5),
                "vending union: front 2.0 and touch gap 1.2 rejected");
        check(!VendingInteractionRules.isInFront(vending, 17.6, 72.0, -7.5),
                "vending union: side gap 0.3 (outside both) rejected");
        check(!VendingInteractionRules.isInFront(vending, 18.0, 72.0, -7.5),
                "vending union: right, one block away (gap 0.7) rejected");
        check(!VendingInteractionRules.isInFront(vending, 18.5, 72.0, -7.5),
                "vending union: right, gap 1.2 rejected");
        check(!VendingInteractionRules.isInFront(vending, 14.5, 72.0, -10.0),
                "vending touch: back, one block away (gap 0.7) rejected");
        check(!VendingInteractionRules.isInFront(vending, 14.5, 72.0, -10.5),
                "vending touch: back, gap 1.2 rejected");
        check(!VendingInteractionRules.isInFront(vending, 15.5, 77.6, -7.5),
                "vending touch: 0.6 above the roof rejected");
        check(!VendingInteractionRules.isInFront(vending, 18.5, 72.0, -9.5),
                "vending touch: far diagonal corner rejected");
        check(!VendingInteractionRules.isInFront(vending, 14.5, 76.4, -5.5),
                "vending touch: too high in front rejected");
        // invalid input
        check(!VendingInteractionRules.isInFront((ComponentDefinition) null, 14.5, 72.0, -5.5),
                "vending touch: null component rejected");
        check(!VendingInteractionRules.isInFront((List<BlockPos>) null, 14.5, 72.0, -5.5),
                "vending touch: null trigger list rejected");
        check(!VendingInteractionRules.isInFront(List.of(), 14.5, 72.0, -5.5),
                "vending touch: empty trigger list rejected");
        check(!VendingInteractionRules.isInFront(java.util.Arrays.asList((BlockPos) null, null),
                        14.5, 72.0, -5.5),
                "vending touch: list of only null blocks rejected");
        check(!VendingInteractionRules.isInFront(vending, Double.NaN, 72.0, -5.5),
                "vending touch: NaN x rejected");
        check(!VendingInteractionRules.isInFront(vending, 14.5, Double.NaN, -5.5),
                "vending touch: NaN y rejected");
        check(!VendingInteractionRules.isInFront(vending, 14.5, 72.0, Double.NaN),
                "vending touch: NaN z rejected");
        check(!VendingInteractionRules.isInFront(vending, Double.POSITIVE_INFINITY, 72.0, -5.5),
                "vending touch: +Infinity x rejected");
        // single-block overload: same union; the one block at (14,72,-7) makes
        // the legacy box pz in (-6.75, -5.0], px in [14, 15], |py-72| <= 1.0.
        check(VendingInteractionRules.isInFront(14, 72, -7, 14.5, 72.0, -5.5),
                "vending single block: front (gap 0.2)");
        check(VendingInteractionRules.isInFront(14, 72, -7, 14.5, 72.0, -6.7),
                "vending single block: hugging the panel");
        check(VendingInteractionRules.isInFront(14, 72, -7, 14.5, 72.0, -5.0),
                "vending single block: legacy front 1.5 inclusive (z=-5.0)");
        check(VendingInteractionRules.isInFront(14, 72, -7, 14.0, 72.0, -5.0),
                "vending single block: legacy x footprint left edge x=14");
        check(VendingInteractionRules.isInFront(14, 72, -7, 15.0, 72.0, -5.0),
                "vending single block: legacy x footprint right edge x=15");
        check(VendingInteractionRules.isInFront(14, 72, -7, 14.5, 71.0, -5.2),
                "vending single block: legacy py 71 within tolerance");
        check(VendingInteractionRules.isInFront(14, 72, -7, 15.5, 72.0, -6.5),
                "vending single block: right side (gap 0.2)");
        check(VendingInteractionRules.isInFront(14, 72, -7, 13.5, 72.0, -6.5),
                "vending single block: left side (gap 0.2)");
        check(VendingInteractionRules.isInFront(14, 72, -7, 14.5, 72.0, -7.5),
                "vending single block: behind (gap 0.2)");
        check(VendingInteractionRules.isInFront(14, 72, -7, 14.5, 73.0, -6.5),
                "vending single block: standing on top");
        check(!VendingInteractionRules.isInFront(14, 72, -7, 16.0, 72.0, -6.5),
                "vending single block: right gap 0.7 rejected");
        check(!VendingInteractionRules.isInFront(14, 72, -7, 14.5, 72.0, -4.5),
                "vending single block: front gap 1.2 rejected");
        check(!VendingInteractionRules.isInFront(14, 72, -7, 14.5, 72.0, -8.0),
                "vending single block: back gap 0.7 rejected");
        check(!VendingInteractionRules.isInFront(14, 72, -7, 14.5, 73.6, -6.5),
                "vending single block: 0.6 above rejected");
        check(!VendingInteractionRules.isInFront(14, 72, -7, 14.5, 72.0, -4.9),
                "vending single block: legacy front 1.6 and touch gap 0.8 rejected");
        check(!VendingInteractionRules.isInFront(14, 72, -7, 15.1, 72.0, -5.0),
                "vending single block: 0.1 outside legacy x footprint rejected");
        check(!VendingInteractionRules.isInFront((BlockPos) null, 14.5, 72.0, -5.5),
                "vending single block: null trigger rejected");
        // Every one of the 29 marked blocks must be touchable from each
        // horizontal face (0.2 gap) and from the top — the old front-only box
        // rejected side/back/corner contact.
        boolean allMarkedTouchable = true;
        int touchProbes = 0;
        for (final BlockPos b : vending.allTriggers()) {
            final double cx = b.x() + 0.5;
            final double cz = b.z() + 0.5;
            final double py = b.y();
            if (!VendingInteractionRules.isInFront(vending, b.x() + 1.5, py, cz)
                    || !VendingInteractionRules.isInFront(vending, b.x() - 0.5, py, cz)
                    || !VendingInteractionRules.isInFront(vending, cx, py, b.z() + 1.5)
                    || !VendingInteractionRules.isInFront(vending, cx, py, b.z() - 0.5)
                    || !VendingInteractionRules.isInFront(vending, cx, py + 1.0, cz)) {
                allMarkedTouchable = false;
                break;
            }
            touchProbes += 5;
        }
        check(allMarkedTouchable && touchProbes == 29 * 5,
                "vending touch: all 29 marked blocks reachable from ±X, ±Z and top ("
                        + touchProbes + " probes)");
        // Component overload: main + extra trigger are both touchable, and the
        // same "too far" positions stay rejected.
        final ComponentDefinition twoBlockVending = new ComponentDefinition(
                "synthetic_vending", ComponentType.PERK_VENDING, "Perk Vending Machine",
                new BlockPos(14, 72, -7), "", "", 0L, 0, 0.0,
                List.of(new BlockPos(16, 72, -8)), false, true, "");
        check(VendingInteractionRules.isInFront(twoBlockVending, 17.5, 72.0, -7.5),
                "vending component overload: extra-trigger right side passes");
        check(VendingInteractionRules.isInFront(twoBlockVending, 16.5, 72.0, -6.5),
                "vending component overload: extra-trigger front passes");
        check(VendingInteractionRules.isInFront(twoBlockVending, 14.5, 72.0, -5.5),
                "vending component overload: main-trigger front passes");
        check(!VendingInteractionRules.isInFront(twoBlockVending, 17.5, 72.0, -5.5),
                "vending component overload: far diagonal rejected");
        check(!VendingInteractionRules.isInFront(twoBlockVending, 18.5, 72.0, -7.5),
                "vending component overload: far right rejected");

        // 2026-12-21 22:24 user: “售货机打不开” + “售货机的完整方块我都标记了 让这些
        // 方块都可以被右键交互并打开贩卖机窗口”. The click gate no longer depends
        // on where the player stands: any of the 29 marked blocks opens the
        // 5-perk menu whenever the client can reach it. Only the actionbar
        // prompt keeps a 6-block proximity radius.
        check(VendingInteractionRules.isClickable(vending),
                "vending click gate accepts the real Bumper Cars machine");
        check(VendingInteractionRules.isClickable(twoBlockVending),
                "vending click gate accepts a synthetic vending machine");
        check(!VendingInteractionRules.isClickable(null),
                "vending click gate rejects null");
        check(!VendingInteractionRules.isClickable(
                        map.component("real_ultimate_ferris").orElseThrow()),
                "vending click gate does not apply to other component types");
        // 2026-12-21 23:3x regression: the shared click gate must let EVERY
        // non-vending component through (rifle / shotgun weapon shops, Ultimate
        // Machine, Lucky Chest, ammo refill, armor shop, ...). Batch 6 returned
        // isClickable(component) directly, which is false for non-vending types,
        // so right-clicking the rifle / shotgun shops silently did nothing.
        check(VendingInteractionRules.allowsComponentClick(vending),
                "shared click gate allows the vending machine");
        check(VendingInteractionRules.allowsComponentClick(
                        map.component("real_rifle_shop_parkentrance").orElseThrow()),
                "shared click gate allows the Rifle weapon shop");
        check(VendingInteractionRules.allowsComponentClick(
                        map.component("real_shotgun_shop_parkentrance").orElseThrow()),
                "shared click gate allows the Shotgun weapon shop");
        check(VendingInteractionRules.allowsComponentClick(
                        map.component("real_ultimate_ferris").orElseThrow()),
                "shared click gate allows the Ultimate Machine");
        check(VendingInteractionRules.allowsComponentClick(
                        map.component("real_lucky_chest_coaster").orElseThrow()),
                "shared click gate allows the Lucky Chest");
        check(VendingInteractionRules.allowsComponentClick(
                        map.component("real_ammo_refill_parkentrance").orElseThrow()),
                "shared click gate allows the Ammo Refill");
        check(VendingInteractionRules.allowsComponentClick(
                        map.component("real_armor_shop_parkentrance").orElseThrow()),
                "shared click gate allows the Armor Shop");
        check(!VendingInteractionRules.allowsComponentClick(null),
                "shared click gate rejects null");
        check(!VendingInteractionRules.isInFront(vending, 16.5, 64.0, -5.5),
                "old position rule rejects standing far below the machine (y=64)");
        check(VendingInteractionRules.isClickable(vending),
                "new click gate ignores the standing position (same far-below case)");
        eq(6.0, VendingInteractionRules.VENDING_HINT_RANGE,
                "vending prompt proximity radius (remake, prompt only)");
        check(VendingInteractionRules.isNearAnyTrigger(vending, 16.5, 72.0, -5.5, 6.0),
                "vending prompt: front of the right half within 6 blocks");
        check(VendingInteractionRules.isNearAnyTrigger(vending, 16.5, 67.0, -7.5, 6.0),
                "vending prompt: 5 blocks below the machine within 6 blocks");
        check(!VendingInteractionRules.isNearAnyTrigger(vending, 0.5, 72.0, 12.5, 6.0),
                "vending prompt: across the arena is out of range");
        check(!VendingInteractionRules.isNearAnyTrigger(vending, 16.5, 72.0, -5.5, 0.0),
                "vending prompt: zero range never matches");
        check(!VendingInteractionRules.isNearAnyTrigger(null, 16.5, 72.0, -5.5, 6.0),
                "vending prompt: null component never matches");

        final ComponentDefinition ultimate = map.component("real_ultimate_ferris").orElseThrow();
        eq(new BlockPos(21, 72, 31), ultimate.trigger(),
                "Ultimate Machine trigger unchanged at (21,72,31)");
        eq(0.0, ultimate.radius(), "Ultimate Machine stays exact-button-only (radius 0)");
        check(map.componentNear(new BlockPos(21, 72, 30)).isEmpty(),
                "block next to the Ultimate Machine button does not trigger it");
        check(map.componentNear(new BlockPos(21, 72, 31)).isEmpty(),
                "componentNear never returns a radius-0 component");
        eq(ultimate, map.componentAt(new BlockPos(21, 72, 31)).orElse(null),
                "Ultimate Machine exact button still matches");

        final ComponentDefinition armor = map.component("real_armor_shop_parkentrance").orElseThrow();
        eq(new BlockPos(6, 72, 27), armor.trigger(),
                "armor shop trigger stays at the marked point (6,72,27)");
        // 2026-12-19 19:40: the temporary quartz-pillar anchor block at the
        // trigger was removed per player request ("把这个从地图删了"), so the
        // armor shop now uses a 3-block area trigger around the quartz-pillar
        // machine wall (z=28) instead of requiring an exact air block.
        eq(3.0, armor.radius(), "armor shop uses the area trigger radius 3.0");
        eq(armor, map.componentAt(new BlockPos(6, 72, 27)).orElse(null),
                "armor shop exact trigger still matches");
        eq(armor, map.componentNear(new BlockPos(6, 72, 27)).orElse(null),
                "armor shop area trigger matches near the machine");
        check(map.componentAt(new BlockPos(6, 73, 28)).isEmpty(),
                "old armor shop trigger (6,73,28) is no longer mapped");

        final ComponentDefinition lucky = map.component("real_lucky_chest_coaster").orElseThrow();
        eq(new BlockPos(-24, 71, 32), lucky.trigger(),
                "lucky chest main trigger is the left half (-24,71,32)");
        eq(List.of(new BlockPos(-23, 71, 32)), lucky.extraTriggers(),
                "lucky chest right half is an extra trigger (-23,71,32)");
        eq(List.of(new BlockPos(-24, 71, 32), new BlockPos(-23, 71, 32)), lucky.allTriggers(),
                "lucky chest all triggers are both chest halves");
        eq(lucky, map.componentAt(new BlockPos(-24, 71, 32)).orElse(null),
                "lucky chest left half is clickable");
        eq(lucky, map.componentAt(new BlockPos(-23, 71, 32)).orElse(null),
                "lucky chest right half is clickable");
        eq(0, lucky.uses(), "real lucky chest uses 0 = unlimited draws");
        eq(1_000L, lucky.cost(), "real lucky chest costs 1000 G");
        eq(0.0, lucky.radius(), "lucky chest is exact-half only (radius 0)");
        check(map.componentNear(new BlockPos(-24, 72, 32)).isEmpty(),
                "lucky chest is not an area trigger");

        final ComponentDefinition ammo = map.component("real_ammo_refill_parkentrance").orElseThrow();
        eq(ComponentType.AMMO_REFILL, ammo.type(), "ammo refill type");
        eq(new BlockPos(-6, 72, 27), ammo.trigger(), "ammo refill trigger at (-6,72,27)");
        eq(3.5, ammo.radius(), "ammo refill area radius 3.5");
        eq(0L, ammo.cost(), "ammo refill has no fixed cost (round-based)");
        check(ammo.extraTriggers().isEmpty(), "ammo refill has no extra triggers");
        eq(ammo, map.componentNear(new BlockPos(-6, 72, 28)).orElse(null),
                "block near the ammo refill point matches within radius 3.5");
        eq(ammo, map.componentNear(new BlockPos(-6, 72, 27)).orElse(null),
                "componentNear also finds a radius component's exact trigger");
        check(map.componentNear(new BlockPos(-6, 72, 31)).isEmpty(),
                "block 4 away does not match ammo refill radius 3.5");

        final ComponentDefinition rifle = map.component("real_rifle_shop_parkentrance").orElseThrow();
        eq(ComponentType.WEAPON_SHOP, rifle.type(), "rifle shop type");
        eq("rifle", rifle.weaponId(), "rifle shop sells the base rifle");
        eq(new BlockPos(-14, 72, 12), rifle.trigger(), "rifle shop trigger at (-14,72,12)");
        eq(3.5, rifle.radius(), "rifle shop area radius 3.5");
        eq(500L, rifle.cost(), "rifle shop base price 500 G");
        check(rifle.confirmed(), "rifle shop is confirmed");
        check(!rifle.requiresPower(), "rifle shop does not require power");
        eq(rifle, map.componentNear(new BlockPos(-14, 72, 13)).orElse(null),
                "rifle shop matches a nearby block within radius");

        final ComponentDefinition shotgun = map.component("real_shotgun_shop_parkentrance").orElseThrow();
        eq(ComponentType.WEAPON_SHOP, shotgun.type(), "shotgun shop type");
        eq("shotgun", shotgun.weaponId(), "shotgun shop sells the base shotgun");
        eq(new BlockPos(6, 72, -3), shotgun.trigger(), "shotgun shop trigger at (6,72,-3)");
        eq(3.5, shotgun.radius(), "shotgun shop area radius 3.5");
        eq(500L, shotgun.cost(), "shotgun shop base price 500 G");
        check(shotgun.confirmed(), "shotgun shop is confirmed");
        eq(shotgun, map.componentNear(new BlockPos(4, 72, -3)).orElse(null),
                "nearest radius component (shotgun shop) wins near the Park Entrance");

        final Map<String, Object> minimal = new LinkedHashMap<>();
        minimal.put("id", "test");
        minimal.put("world", "TestWorld");
        minimal.put("spawn", Map.of("x", 0, "y", 64, "z", 0));
        final Map<String, Object> badComponent = new LinkedHashMap<>();
        badComponent.put("id", "bad");
        badComponent.put("type", "perk_machine");
        badComponent.put("perk", "nope");
        badComponent.put("trigger", Map.of("x", 1, "y", 64, "z", 1));
        minimal.put("components", List.of(badComponent));
        expectThrows(IllegalArgumentException.class, () -> MapLoader.fromRoot(minimal),
                "map loader rejects unknown perk on a perk machine");

        final Map<String, Object> duplicate = new LinkedHashMap<>();
        duplicate.put("id", "test");
        duplicate.put("world", "TestWorld");
        duplicate.put("spawn", Map.of("x", 0, "y", 64, "z", 0));
        final Map<String, Object> c = new LinkedHashMap<>();
        c.put("id", "same");
        c.put("type", "power_switch");
        c.put("trigger", Map.of("x", 1, "y", 64, "z", 1));
        duplicate.put("components", List.of(c, new LinkedHashMap<>(c)));
        expectThrows(IllegalArgumentException.class, () -> MapLoader.fromRoot(duplicate),
                "map loader rejects duplicate component ids/triggers");

        final Map<String, Object> badPool = new LinkedHashMap<>();
        badPool.put("id", "test");
        badPool.put("world", "TestWorld");
        badPool.put("spawn", Map.of("x", 0, "y", 64, "z", 0));
        badPool.put("lucky-chest-pool", List.of("weapon:no_such_gun"));
        expectThrows(IllegalArgumentException.class, () -> MapLoader.fromRoot(badPool),
                "map loader rejects unknown Lucky Chest reward");

        final Map<String, Object> defaultPool = new LinkedHashMap<>();
        defaultPool.put("id", "test");
        defaultPool.put("world", "TestWorld");
        defaultPool.put("spawn", Map.of("x", 0, "y", 64, "z", 0));
        final MapDefinition loaded = MapLoader.fromRoot(defaultPool);
        check(loaded.components().isEmpty(), "no components section means no components");
        eq(MapLoader.defaultLuckyChestPool(), loaded.luckyChestPool(), "default Lucky Chest pool used when absent");

        // ---- New schema validation: weapon_shop / perk_vending / ammo_refill.
        final Map<String, Object> base = new LinkedHashMap<>();
        base.put("id", "test");
        base.put("world", "TestWorld");
        base.put("spawn", Map.of("x", 0, "y", 64, "z", 0));

        expectThrows(IllegalArgumentException.class,
                () -> MapLoader.fromRoot(withComponents(base, Map.of(
                        "id", "shop", "type", "weapon_shop",
                        "trigger", Map.of("x", 1, "y", 64, "z", 1)))),
                "weapon_shop without weapon is rejected");
        expectThrows(IllegalArgumentException.class,
                () -> MapLoader.fromRoot(withComponents(base, Map.of(
                        "id", "shop", "type", "weapon_shop", "weapon", "nope",
                        "trigger", Map.of("x", 1, "y", 64, "z", 1)))),
                "weapon_shop with unknown weapon is rejected");
        expectThrows(IllegalArgumentException.class,
                () -> MapLoader.fromRoot(withComponents(base, Map.of(
                        "id", "shop", "type", "weapon_shop", "weapon", "rifle_ultimate",
                        "trigger", Map.of("x", 1, "y", 64, "z", 1)))),
                "weapon_shop rejects upgraded weapon ids");
        expectThrows(IllegalArgumentException.class,
                () -> MapLoader.fromRoot(withComponents(base, Map.of(
                        "id", "shop", "type", "weapon_shop", "weapon", "knife",
                        "trigger", Map.of("x", 1, "y", 64, "z", 1)))),
                "weapon_shop rejects melee weapon ids");
        expectThrows(IllegalArgumentException.class,
                () -> MapLoader.fromRoot(withComponents(base, Map.of(
                        "id", "switch", "type", "power_switch", "weapon", "rifle",
                        "trigger", Map.of("x", 1, "y", 64, "z", 1)))),
                "weapon is only valid for weapon_shop");
        final ComponentDefinition syntheticShop = MapLoader.fromRoot(withComponents(base, Map.of(
                "id", "shop", "type", "weapon_shop", "weapon", "Rifle",
                "trigger", Map.of("x", 1, "y", 64, "z", 1)))).component("shop").orElseThrow();
        eq("rifle", syntheticShop.weaponId(), "weapon id is normalised to lowercase");
        eq(500L, syntheticShop.cost(), "weapon_shop default cost is 500 G");
        eq(0.0, syntheticShop.radius(), "radius defaults to 0");
        check(syntheticShop.extraTriggers().isEmpty(), "extra-triggers default to empty");
        check(!syntheticShop.requiresPower(), "weapon_shop does not require power by default");

        expectThrows(IllegalArgumentException.class,
                () -> MapLoader.fromRoot(withComponents(base, Map.of(
                        "id", "v", "type", "perk_vending", "perk", "speed",
                        "trigger", Map.of("x", 1, "y", 64, "z", 1)))),
                "perk is not valid on perk_vending");
        final ComponentDefinition syntheticVending = MapLoader.fromRoot(withComponents(base, Map.of(
                "id", "v", "type", "perk_vending", "radius", 4,
                "trigger", Map.of("x", 1, "y", 64, "z", 1)))).component("v").orElseThrow();
        check(syntheticVending.requiresPower(), "perk_vending requires power by default like perk_machine");
        eq(4.0, syntheticVending.radius(), "numeric radius is loaded");
        eq(0L, syntheticVending.cost(), "perk_vending default cost is 0");

        expectThrows(IllegalArgumentException.class,
                () -> MapLoader.fromRoot(withComponents(base, Map.of(
                        "id", "a", "type", "ammo_refill", "cost", 100,
                        "trigger", Map.of("x", 1, "y", 64, "z", 1)))),
                "ammo_refill rejects a fixed cost (round-based pricing)");
        expectThrows(IllegalArgumentException.class,
                () -> MapLoader.fromRoot(withComponents(base, Map.of(
                        "id", "a", "type", "ammo_refill", "perk", "speed",
                        "trigger", Map.of("x", 1, "y", 64, "z", 1)))),
                "perk is not valid on ammo_refill");
        final ComponentDefinition syntheticAmmo = MapLoader.fromRoot(withComponents(base, Map.of(
                "id", "a", "type", "ammo_refill", "radius", 3.5,
                "trigger", Map.of("x", 1, "y", 64, "z", 1)))).component("a").orElseThrow();
        eq(3.5, syntheticAmmo.radius(), "ammo_refill radius loaded");
        check(!syntheticAmmo.requiresPower(), "ammo_refill does not require power by default");

        expectThrows(IllegalArgumentException.class,
                () -> MapLoader.fromRoot(withComponents(base, Map.of(
                        "id", "v", "type", "perk_vending", "radius", -1,
                        "trigger", Map.of("x", 1, "y", 64, "z", 1)))),
                "negative radius is rejected");
        expectThrows(IllegalArgumentException.class,
                () -> MapLoader.fromRoot(withComponents(base, Map.of(
                        "id", "v", "type", "perk_vending", "radius", "wide",
                        "trigger", Map.of("x", 1, "y", 64, "z", 1)))),
                "non-numeric radius is rejected");

        expectThrows(IllegalArgumentException.class,
                () -> MapLoader.fromRoot(withComponents(base, Map.of(
                        "id", "c", "type", "lucky_chest", "uses", -1,
                        "trigger", Map.of("x", 1, "y", 64, "z", 1)))),
                "negative uses is rejected");
        final ComponentDefinition unlimitedChest = MapLoader.fromRoot(withComponents(base, Map.of(
                "id", "c", "type", "lucky_chest", "uses", 0,
                "trigger", Map.of("x", 1, "y", 64, "z", 1)))).component("c").orElseThrow();
        eq(0, unlimitedChest.uses(), "uses 0 loads as unlimited");
        eq(1_000L, unlimitedChest.cost(), "lucky_chest default cost is 1000 G");

        // extra-triggers: list form, map form, and duplicate rejection.
        final MapDefinition chestMap = MapLoader.fromRoot(withComponents(base, Map.of(
                "id", "c", "type", "lucky_chest", "uses", 0,
                "trigger", Map.of("x", 1, "y", 64, "z", 1),
                "extra-triggers", List.of(List.of(2, 64, 1)))));
        final ComponentDefinition chest = chestMap.component("c").orElseThrow();
        eq(List.of(new BlockPos(2, 64, 1)), chest.extraTriggers(), "extra-triggers list form parsed");
        eq(chest, chestMap.componentAt(new BlockPos(1, 64, 1)).orElse(null),
                "synthetic chest main trigger lookup");
        eq(chest, chestMap.componentAt(new BlockPos(2, 64, 1)).orElse(null),
                "synthetic chest extra trigger lookup");
        final MapDefinition chestMapForm = MapLoader.fromRoot(withComponents(base, Map.of(
                "id", "c", "type", "lucky_chest", "uses", 0,
                "trigger", Map.of("x", 1, "y", 64, "z", 1),
                "extra-triggers", List.of(Map.of("x", 2, "y", 64, "z", 1)))));
        eq(chest, chestMapForm.component("c").orElseThrow(), "extra-triggers map form parsed identically");

        final List<Object> collide = new ArrayList<>();
        collide.add(Map.of("id", "a", "type", "power_switch", "trigger", Map.of("x", 1, "y", 64, "z", 1)));
        collide.add(Map.of("id", "b", "type", "lucky_chest", "trigger", Map.of("x", 2, "y", 64, "z", 2),
                "extra-triggers", List.of(List.of(1, 64, 1))));
        expectThrows(IllegalArgumentException.class,
                () -> MapLoader.fromRoot(withComponents(base, collide)),
                "extra trigger colliding with another component's trigger is rejected");
        expectThrows(IllegalArgumentException.class,
                () -> MapLoader.fromRoot(withComponents(base, Map.of(
                        "id", "c", "type", "lucky_chest",
                        "trigger", Map.of("x", 1, "y", 64, "z", 1),
                        "extra-triggers", List.of(List.of(1, 64, 1))))),
                "extra trigger duplicating its own main trigger is rejected");
        expectThrows(IllegalArgumentException.class,
                () -> MapLoader.fromRoot(withComponents(base, Map.of(
                        "id", "c", "type", "lucky_chest",
                        "trigger", Map.of("x", 1, "y", 64, "z", 1),
                        "extra-triggers", List.of(List.of(2, 64, 1), List.of(2, 64, 1))))),
                "duplicate extra triggers on one component are rejected");

        // radius lookup: nearest wins; ties keep YAML order; exact lookup is separate.
        // (The bundled AA vending machine is radius 0 / exact-only; a synthetic
        // perk_vending with an explicit radius still follows the generic radius
        // contract, so this fixture keeps exercising it.)
        final List<Object> twoRadii = new ArrayList<>();
        twoRadii.add(Map.of("id", "first", "type", "perk_vending", "radius", 4,
                "trigger", Map.of("x", 0, "y", 64, "z", 0)));
        twoRadii.add(Map.of("id", "second", "type", "ammo_refill", "radius", 4,
                "trigger", Map.of("x", 4, "y", 64, "z", 0)));
        final MapDefinition radiiMap = MapLoader.fromRoot(withComponents(base, twoRadii));
        eq("first", radiiMap.componentNear(new BlockPos(1, 64, 0)).orElseThrow().id(),
                "nearer radius component wins (1 block from first)");
        eq("second", radiiMap.componentNear(new BlockPos(3, 64, 0)).orElseThrow().id(),
                "nearer radius component wins (1 block from second)");
        eq("first", radiiMap.componentNear(new BlockPos(2, 64, 0)).orElseThrow().id(),
                "equidistant radius components keep the first YAML order");
        check(radiiMap.componentNear(new BlockPos(20, 64, 0)).isEmpty(),
                "far from all radius components returns empty");
        eq("second", radiiMap.componentAt(new BlockPos(4, 64, 0)).orElseThrow().id(),
                "exact trigger still resolves through componentAt");
        check(radiiMap.componentAt(new BlockPos(3, 64, 0)).isEmpty(),
                "componentAt is exact-only (radius is resolved by componentNear)");
    }

    private static Map<String, Object> withComponents(final Map<String, Object> base,
                                                      final Object components) {
        final Map<String, Object> result = new LinkedHashMap<>(base);
        result.put("components", components instanceof List<?> ? components : List.of(components));
        return result;
    }

    /**
     * G-20/G-21 fixed-round power-up schedule (2026-12-20 15:0x user ruling):
     * three independently locked patterns (Insta Kill 1–2 × Max Ammo 1–2 ×
     * Shopping Spree 1–3), AA-table derived sets, Insta Kill pattern 2
     * stopping after R21 (R24 removed), boss rounds, the Max Ammo / Shopping
     * Spree last-digit rules, the R61–105 [remake] extrapolation, and the
     * once-per-game roll over all 12 combinations.
     */
    private static void testPowerUpSchedule() {
        // --- Boss rounds (AA archive): R25 Mega Blob, R35 Mega Magma,
        // R56 Mega Blob + Iron Golems, R57 Mega Magma + Iron Golems, R101 World Ender.
        eq(List.of(25, 35, 56, 57, 101), PowerUpScheduleRules.bossRounds(), "AA boss rounds");
        for (final int r : new int[]{25, 35, 56, 57, 101}) {
            check(PowerUpScheduleRules.isBossRound(r), "R" + r + " is a boss round");
            check(PowerUpScheduleRules.dropsForRound(r, 1, 1, 1).isEmpty(),
                    "boss R" + r + " drops nothing (ik1/ma1/shop1)");
            check(PowerUpScheduleRules.dropsForRound(r, 2, 2, 3).isEmpty(),
                    "boss R" + r + " drops nothing (ik2/ma2/shop3)");
        }
        check(!PowerUpScheduleRules.isBossRound(24), "R24 is not a boss round");
        check(!PowerUpScheduleRules.isBossRound(55), "R55 is not a boss round");
        check(!PowerUpScheduleRules.isBossRound(102), "R102 is not a boss round");

        // --- Exact sets (also pins the R61–105 [remake] extrapolation).
        eq(List.of(2, 5, 8, 11, 14, 17, 20, 23), PowerUpScheduleRules.instaKillRounds(1),
                "Insta Kill pattern 1 rounds (2..23, stops after R23)");
        eq(List.of(3, 6, 9, 12, 15, 18, 21), PowerUpScheduleRules.instaKillRounds(2),
                "Insta Kill pattern 2 rounds (3..21, stops after R21 — no R24)");
        check(!PowerUpScheduleRules.instaKillRounds(1).contains(24),
                "Insta Kill pattern 1 has no R24");
        check(!PowerUpScheduleRules.instaKillRounds(2).contains(24),
                "Insta Kill pattern 2 no longer contains R24");
        eq(List.of(2, 5, 8, 12, 16, 21, 26, 31, 36, 41, 46, 51, 61, 66, 71, 76, 81, 86, 91, 96, 102),
                PowerUpScheduleRules.maxAmmoRounds(1),
                "Max Ammo pattern 1 (early 2,5,8,12,16 then rounds ending 1/6; R102 explicit)");
        eq(List.of(3, 6, 9, 13, 17, 22, 27, 32, 37, 42, 47, 52, 62, 67, 72, 77, 82, 87, 92, 97, 102),
                PowerUpScheduleRules.maxAmmoRounds(2),
                "Max Ammo pattern 2 (early 3,6,9,13,17 then rounds ending 2/7; R102 explicit)");
        eq(List.of(5, 15, 45, 55, 65, 75, 85, 95, 105), PowerUpScheduleRules.shoppingSpreeRounds(1),
                "Shopping Spree variant 1 (rounds ending in 5, no R25/R35)");
        eq(List.of(6, 16, 26, 36, 46, 66, 76, 86, 96), PowerUpScheduleRules.shoppingSpreeRounds(2),
                "Shopping Spree variant 2 (rounds ending in 6, no R56 boss)");
        eq(List.of(7, 17, 27, 37, 47, 67, 77, 87, 97), PowerUpScheduleRules.shoppingSpreeRounds(3),
                "Shopping Spree variant 3 (rounds ending in 7, no R57 boss)");

        // --- Formula checks against the user's authoritative ruling:
        //   Max Ammo 1 = early 2,5,8,12,16 then every round ending in 1 or 6;
        //   Max Ammo 2 = early 3,6,9,13,17 then every round ending in 2 or 7;
        //   Shopping Spree 1/2/3 = every round ending in 5/6/7.
        // Boss rounds never spawn, and R102 is the AA table's explicit Max Ammo round.
        for (int round = PowerUpScheduleRules.MIN_ROUND; round <= PowerUpScheduleRules.MAX_ROUND; round++) {
            if (PowerUpScheduleRules.isBossRound(round)) {
                continue;
            }
            final boolean ma1 = round <= 16 ? List.of(2, 5, 8, 12, 16).contains(round)
                    : round % 10 == 1 || round % 10 == 6;
            final boolean ma2 = round <= 17 ? List.of(3, 6, 9, 13, 17).contains(round)
                    : round % 10 == 2 || round % 10 == 7;
            check(PowerUpScheduleRules.maxAmmoRounds(1).contains(round) == (ma1 || round == 102),
                    "Max Ammo pattern 1 follows the 1/6 last-digit rule at R" + round);
            check(PowerUpScheduleRules.maxAmmoRounds(2).contains(round) == (ma2 || round == 102),
                    "Max Ammo pattern 2 follows the 2/7 last-digit rule at R" + round);
            for (int shop = 1; shop <= 3; shop++) {
                final int lastDigit = shop + 4; // variant 1 → 5, 2 → 6, 3 → 7
                check(PowerUpScheduleRules.shoppingSpreeRounds(shop).contains(round)
                                == (round % 10 == lastDigit),
                        "Shopping Spree variant " + shop + " follows the last-digit rule at R" + round);
            }
        }

        // --- dropsForRound cross-checks: each core item follows its OWN pattern.
        eq(List.of(PowerUpType.INSTA_KILL, PowerUpType.MAX_AMMO),
                PowerUpScheduleRules.dropsForRound(2, 1, 1, 1), "R2 ik1/ma1 = Insta Kill + Max Ammo");
        eq(List.of(PowerUpType.INSTA_KILL, PowerUpType.MAX_AMMO),
                PowerUpScheduleRules.dropsForRound(3, 2, 2, 1), "R3 ik2/ma2 = Insta Kill + Max Ammo");
        eq(List.of(PowerUpType.INSTA_KILL, PowerUpType.MAX_AMMO, PowerUpType.SHOPPING_SPREE),
                PowerUpScheduleRules.dropsForRound(5, 1, 1, 1),
                "R5 ik1/ma1/shop1 = Insta Kill + Max Ammo + Shopping Spree");
        eq(List.of(PowerUpType.INSTA_KILL, PowerUpType.MAX_AMMO, PowerUpType.SHOPPING_SPREE),
                PowerUpScheduleRules.dropsForRound(6, 2, 2, 2),
                "R6 ik2/ma2/shop2 = Insta Kill + Max Ammo + Shopping Spree");
        eq(List.of(PowerUpType.SHOPPING_SPREE),
                PowerUpScheduleRules.dropsForRound(7, 1, 1, 3), "R7 ik1/ma1/shop3 = Shopping Spree only");
        eq(List.of(), PowerUpScheduleRules.dropsForRound(7, 1, 1, 1),
                "R7 has nothing under shopping variant 1");
        // Independent rolls: Insta Kill and Max Ammo no longer share a hitPattern.
        eq(List.of(PowerUpType.INSTA_KILL, PowerUpType.MAX_AMMO),
                PowerUpScheduleRules.dropsForRound(12, 2, 1, 1),
                "R12 ik2/ma1 = Insta Kill + Max Ammo (IK and Max Ammo lock independently)");
        eq(List.of(PowerUpType.MAX_AMMO), PowerUpScheduleRules.dropsForRound(12, 1, 1, 1),
                "R12 ik1/ma1 = Max Ammo only");
        eq(List.of(PowerUpType.INSTA_KILL), PowerUpScheduleRules.dropsForRound(12, 2, 2, 1),
                "R12 ik2/ma2 = Insta Kill only");
        eq(List.of(PowerUpType.MAX_AMMO), PowerUpScheduleRules.dropsForRound(13, 1, 2, 1),
                "R13 ik1/ma2 = Max Ammo only");
        eq(List.of(PowerUpType.INSTA_KILL), PowerUpScheduleRules.dropsForRound(14, 1, 1, 1),
                "R14 ik1/ma1 = Insta Kill only");
        eq(List.of(PowerUpType.INSTA_KILL, PowerUpType.SHOPPING_SPREE),
                PowerUpScheduleRules.dropsForRound(15, 2, 2, 1),
                "R15 ik2/ma2/shop1 = Insta Kill + Shopping Spree");
        eq(List.of(PowerUpType.MAX_AMMO, PowerUpType.SHOPPING_SPREE),
                PowerUpScheduleRules.dropsForRound(16, 1, 1, 2),
                "R16 ik1/ma1/shop2 = Max Ammo + Shopping Spree");
        eq(List.of(PowerUpType.INSTA_KILL, PowerUpType.MAX_AMMO, PowerUpType.SHOPPING_SPREE),
                PowerUpScheduleRules.dropsForRound(17, 1, 2, 3),
                "R17 ik1/ma2/shop3 = Insta Kill + Max Ammo + Shopping Spree (independent patterns)");
        eq(List.of(PowerUpType.MAX_AMMO, PowerUpType.SHOPPING_SPREE),
                PowerUpScheduleRules.dropsForRound(17, 2, 2, 3),
                "R17 ik2/ma2/shop3 = Max Ammo + Shopping Spree (IK pattern 2 has no R17)");
        eq(List.of(PowerUpType.MAX_AMMO), PowerUpScheduleRules.dropsForRound(21, 1, 1, 1),
                "R21 ik1/ma1 = Max Ammo only");
        eq(List.of(PowerUpType.INSTA_KILL), PowerUpScheduleRules.dropsForRound(21, 2, 2, 1),
                "R21 ik2/ma2 = Insta Kill only (last Insta Kill of pattern 2)");
        eq(List.of(PowerUpType.INSTA_KILL, PowerUpType.MAX_AMMO),
                PowerUpScheduleRules.dropsForRound(21, 2, 1, 1),
                "R21 ik2/ma1 = Insta Kill + Max Ammo (independent patterns)");
        eq(List.of(), PowerUpScheduleRules.dropsForRound(24, 2, 2, 1),
                "R24 ik2/ma2 = nothing (Insta Kill pattern 2 stops after R21)");
        eq(List.of(PowerUpType.MAX_AMMO), PowerUpScheduleRules.dropsForRound(26, 1, 1, 1),
                "R26 ik1/ma1 = Max Ammo only");
        eq(List.of(PowerUpType.MAX_AMMO, PowerUpType.SHOPPING_SPREE),
                PowerUpScheduleRules.dropsForRound(26, 1, 1, 2),
                "R26 ik1/ma1/shop2 = Max Ammo + Shopping Spree");
        eq(List.of(PowerUpType.MAX_AMMO, PowerUpType.SHOPPING_SPREE),
                PowerUpScheduleRules.dropsForRound(27, 2, 2, 3),
                "R27 ik2/ma2/shop3 = Max Ammo + Shopping Spree");
        eq(List.of(PowerUpType.MAX_AMMO), PowerUpScheduleRules.dropsForRound(31, 1, 1, 1),
                "R31 ik1/ma1 = Max Ammo only");
        eq(List.of(PowerUpType.MAX_AMMO), PowerUpScheduleRules.dropsForRound(32, 2, 2, 1),
                "R32 ik2/ma2 = Max Ammo only");
        eq(List.of(PowerUpType.MAX_AMMO), PowerUpScheduleRules.dropsForRound(41, 1, 1, 1),
                "R41 ik1/ma1 = Max Ammo only");
        eq(List.of(PowerUpType.MAX_AMMO, PowerUpType.SHOPPING_SPREE),
                PowerUpScheduleRules.dropsForRound(47, 2, 2, 3),
                "R47 ik2/ma2/shop3 = Max Ammo + Shopping Spree");
        eq(List.of(PowerUpType.SHOPPING_SPREE), PowerUpScheduleRules.dropsForRound(45, 1, 1, 1),
                "R45 ik1/ma1/shop1 = Shopping Spree only");
        eq(List.of(PowerUpType.SHOPPING_SPREE), PowerUpScheduleRules.dropsForRound(45, 2, 2, 1),
                "R45 ik2/ma2/shop1 = Shopping Spree only (no Insta Kill after R21)");
        eq(List.of(), PowerUpScheduleRules.dropsForRound(48, 1, 1, 1),
                "R48 has no scheduled power-up");
        eq(List.of(), PowerUpScheduleRules.dropsForRound(52, 1, 1, 1), "R52 ik1/ma1 = nothing");
        eq(List.of(PowerUpType.MAX_AMMO), PowerUpScheduleRules.dropsForRound(52, 2, 2, 1),
                "R52 ik2/ma2 = Max Ammo only");

        // --- R61–105 [remake] extrapolation.
        eq(List.of(PowerUpType.MAX_AMMO), PowerUpScheduleRules.dropsForRound(61, 1, 1, 1),
                "R61 ik1/ma1 = extrapolated Max Ammo");
        eq(List.of(PowerUpType.MAX_AMMO), PowerUpScheduleRules.dropsForRound(62, 2, 2, 1),
                "R62 ik2/ma2 = extrapolated Max Ammo");
        eq(List.of(PowerUpType.MAX_AMMO), PowerUpScheduleRules.dropsForRound(66, 1, 1, 1),
                "R66 ik1/ma1 = extrapolated Max Ammo");
        eq(List.of(PowerUpType.MAX_AMMO, PowerUpType.SHOPPING_SPREE),
                PowerUpScheduleRules.dropsForRound(66, 1, 1, 2),
                "R66 ik1/ma1/shop2 = Max Ammo + Shopping Spree");
        eq(List.of(PowerUpType.SHOPPING_SPREE), PowerUpScheduleRules.dropsForRound(66, 2, 2, 2),
                "R66 ik2/ma2/shop2 = Shopping Spree only");
        eq(List.of(PowerUpType.MAX_AMMO, PowerUpType.SHOPPING_SPREE),
                PowerUpScheduleRules.dropsForRound(67, 2, 2, 3),
                "R67 ik2/ma2/shop3 = Max Ammo + Shopping Spree");
        eq(List.of(PowerUpType.MAX_AMMO), PowerUpScheduleRules.dropsForRound(96, 1, 1, 1),
                "R96 ik1/ma1 = extrapolated Max Ammo");
        eq(List.of(PowerUpType.MAX_AMMO), PowerUpScheduleRules.dropsForRound(97, 2, 2, 1),
                "R97 ik2/ma2 = extrapolated Max Ammo");
        eq(List.of(PowerUpType.MAX_AMMO), PowerUpScheduleRules.dropsForRound(102, 1, 1, 1),
                "R102 explicit Max Ammo (ik1/ma1)");
        eq(List.of(PowerUpType.MAX_AMMO), PowerUpScheduleRules.dropsForRound(102, 2, 2, 1),
                "R102 explicit Max Ammo (ik2/ma2)");
        eq(List.of(PowerUpType.SHOPPING_SPREE), PowerUpScheduleRules.dropsForRound(55, 1, 1, 1),
                "R55 = Shopping Spree variant 1 (Fandom last-digit rule, [remake])");
        eq(List.of(PowerUpType.SHOPPING_SPREE), PowerUpScheduleRules.dropsForRound(105, 1, 1, 1),
                "R105 = Shopping Spree variant 1 (last-digit rule, [remake])");
        eq(List.of(), PowerUpScheduleRules.dropsForRound(101, 1, 1, 1),
                "R101 World Ender boss round = nothing");
        eq(List.of(PowerUpType.SHOPPING_SPREE), PowerUpScheduleRules.dropsForRound(75, 2, 2, 1),
                "R75 ik2/ma2/shop1 = Shopping Spree variant 1 only");

        // --- Fixed schedule boundary: only IK / Max Ammo / Shopping Spree; no
        // Insta Kill after R21 for pattern 2 or after R23 for any pattern;
        // R24 is empty; Double Gold / Carpenter / Bonus Gold are never
        // scheduled; no duplicates.
        final java.util.Set<PowerUpType> allowed = java.util.EnumSet.of(
                PowerUpType.INSTA_KILL, PowerUpType.MAX_AMMO, PowerUpType.SHOPPING_SPREE);
        for (int round = PowerUpScheduleRules.MIN_ROUND; round <= PowerUpScheduleRules.MAX_ROUND; round++) {
            for (int ik = 1; ik <= 2; ik++) {
                for (int ma = 1; ma <= 2; ma++) {
                    for (int shop = 1; shop <= 3; shop++) {
                        final List<PowerUpType> drops =
                                PowerUpScheduleRules.dropsForRound(round, ik, ma, shop);
                        if (PowerUpScheduleRules.isBossRound(round)) {
                            check(drops.isEmpty(), "boss round R" + round + " never schedules drops");
                        }
                        check(allowed.containsAll(drops), "R" + round + " only schedules IK/MA/SS");
                        check(java.util.Set.copyOf(drops).size() == drops.size(),
                                "R" + round + " drops are duplicate-free");
                        if (ik == 2 && round > 21) {
                            check(!drops.contains(PowerUpType.INSTA_KILL),
                                    "no Insta Kill after R21 for pattern 2 (R" + round + ")");
                        }
                        if (round > 23) {
                            check(!drops.contains(PowerUpType.INSTA_KILL),
                                    "no Insta Kill after R23 (R" + round + ")");
                        }
                        if (round == 24) {
                            check(drops.isEmpty(), "R24 schedules nothing (ik" + ik + "/ma" + ma
                                    + "/shop" + shop + ")");
                        }
                    }
                }
            }
        }
        check(PowerUpScheduleRules.dropsForRound(0, 1, 1, 1).isEmpty(), "R0 schedules nothing");
        check(PowerUpScheduleRules.dropsForRound(106, 1, 1, 1).isEmpty(), "R106 schedules nothing");

        // --- Locked pattern roll: ranges, all 12 combinations reachable, validation.
        final boolean[][][] seen = new boolean[2][2][3];
        final java.util.Random random = new java.util.Random(20261220L);
        for (int i = 0; i < 96; i++) {
            final PowerUpScheduleRules.Pattern pattern = PowerUpScheduleRules.rollPattern(random);
            check(pattern.instaKillPattern() >= 1 && pattern.instaKillPattern() <= 2,
                    "rolled instaKillPattern is 1 or 2");
            check(pattern.maxAmmoPattern() >= 1 && pattern.maxAmmoPattern() <= 2,
                    "rolled maxAmmoPattern is 1 or 2");
            check(pattern.shoppingPattern() >= 1 && pattern.shoppingPattern() <= 3,
                    "rolled shoppingPattern is 1..3");
            seen[pattern.instaKillPattern() - 1][pattern.maxAmmoPattern() - 1]
                    [pattern.shoppingPattern() - 1] = true;
            for (final int r : new int[]{2, 12, 17, 24, 66, 102}) {
                eq(PowerUpScheduleRules.dropsForRound(r, pattern),
                        PowerUpScheduleRules.dropsForRound(r, pattern.instaKillPattern(),
                                pattern.maxAmmoPattern(), pattern.shoppingPattern()),
                        "Pattern overload matches the 4-arg form (R" + r + ")");
            }
        }
        for (int ik = 0; ik < 2; ik++) {
            for (int ma = 0; ma < 2; ma++) {
                for (int shop = 0; shop < 3; shop++) {
                    check(seen[ik][ma][shop], "roll reaches ik" + (ik + 1) + "/ma" + (ma + 1)
                            + "/shop" + (shop + 1));
                }
            }
        }
        expectThrows(IllegalArgumentException.class, () -> new PowerUpScheduleRules.Pattern(0, 1, 1),
                "instaKillPattern 0 rejected");
        expectThrows(IllegalArgumentException.class, () -> new PowerUpScheduleRules.Pattern(3, 1, 1),
                "instaKillPattern 3 rejected");
        expectThrows(IllegalArgumentException.class, () -> new PowerUpScheduleRules.Pattern(1, 0, 1),
                "maxAmmoPattern 0 rejected");
        expectThrows(IllegalArgumentException.class, () -> new PowerUpScheduleRules.Pattern(1, 3, 1),
                "maxAmmoPattern 3 rejected");
        expectThrows(IllegalArgumentException.class, () -> new PowerUpScheduleRules.Pattern(1, 1, 0),
                "shoppingPattern 0 rejected");
        expectThrows(IllegalArgumentException.class, () -> new PowerUpScheduleRules.Pattern(1, 1, 4),
                "shoppingPattern 4 rejected");
        expectThrows(IllegalArgumentException.class, () -> PowerUpScheduleRules.instaKillRounds(0),
                "instaKillRounds(0) rejected");
        expectThrows(IllegalArgumentException.class, () -> PowerUpScheduleRules.instaKillRounds(3),
                "instaKillRounds(3) rejected");
        expectThrows(IllegalArgumentException.class, () -> PowerUpScheduleRules.maxAmmoRounds(0),
                "maxAmmoRounds(0) rejected");
        expectThrows(IllegalArgumentException.class, () -> PowerUpScheduleRules.maxAmmoRounds(3),
                "maxAmmoRounds(3) rejected");
        expectThrows(IllegalArgumentException.class, () -> PowerUpScheduleRules.shoppingSpreeRounds(0),
                "shoppingSpreeRounds(0) rejected");
        expectThrows(IllegalArgumentException.class, () -> PowerUpScheduleRules.shoppingSpreeRounds(4),
                "shoppingSpreeRounds(4) rejected");
        expectThrows(IllegalArgumentException.class, () -> PowerUpScheduleRules.dropsForRound(2, null),
                "dropsForRound(round, null) rejected");
        expectThrows(IllegalArgumentException.class, () -> PowerUpScheduleRules.dropsForRound(2, 3, 1, 1),
                "dropsForRound with instaKillPattern 3 rejected");
        expectThrows(IllegalArgumentException.class, () -> PowerUpScheduleRules.dropsForRound(2, 1, 3, 1),
                "dropsForRound with maxAmmoPattern 3 rejected");
        expectThrows(IllegalArgumentException.class, () -> PowerUpScheduleRules.dropsForRound(2, 1, 1, 4),
                "dropsForRound with shoppingPattern 4 rejected");
        expectThrows(IllegalArgumentException.class, () -> PowerUpScheduleRules.rollPattern(null),
                "rollPattern(null) rejected");
    }

    /**
     * task-41: pickup feedback table (per-type sound + bilingual subtitle).
     * Pure-JDK assertions so the values are locked without a running server.
     */
    private static void testPowerUpPickupFeedback() {
        // Insta Kill: exact user cue, category HOSTILE, pitch kept as 0.0f.
        final PowerUpPickupFeedback.Feedback insta = PowerUpPickupFeedback.soundFor(PowerUpType.INSTA_KILL);
        eq("ENTITY_ZOMBIE_HORSE_DEATH", insta.soundKey(), "insta kill pickup sound");
        eq("HOSTILE", insta.category(), "insta kill pickup category");
        eq(1.0, insta.volume(), "insta kill pickup volume 1.0");
        eq(0.0, insta.pitch(), "insta kill pickup pitch 0.0 (clamped to 0.5 by server)");
        eq(0.0f, PowerUpPickupFeedback.INSTA_KILL_PITCH, "insta kill pitch constant is 0.0f");

        final PowerUpPickupFeedback.Feedback maxAmmo = PowerUpPickupFeedback.soundFor(PowerUpType.MAX_AMMO);
        eq("ENTITY_WOLF_SHAKE", maxAmmo.soundKey(), "max ammo pickup sound");
        eq("NEUTRAL", maxAmmo.category(), "max ammo pickup category");
        eq(1.7, maxAmmo.pitch(), "max ammo pickup pitch 1.7");

        final PowerUpPickupFeedback.Feedback carpenter = PowerUpPickupFeedback.soundFor(PowerUpType.CARPENTER);
        eq("BLOCK_ANVIL_USE", carpenter.soundKey(), "carpenter pickup sound");
        eq("NEUTRAL", carpenter.category(), "carpenter pickup category");
        eq(0.5, carpenter.pitch(), "carpenter pickup pitch 0.5");

        final PowerUpPickupFeedback.Feedback shopping = PowerUpPickupFeedback.soundFor(PowerUpType.SHOPPING_SPREE);
        eq("ENTITY_HORSE_ARMOR", shopping.soundKey(), "shopping spree pickup sound");
        eq("NEUTRAL", shopping.category(), "shopping spree pickup category");
        eq(0.5, shopping.pitch(), "shopping spree pickup pitch 0.5");

        final PowerUpPickupFeedback.Feedback doubleGold = PowerUpPickupFeedback.soundFor(PowerUpType.DOUBLE_GOLD);
        eq("ENTITY_HORSE_ARMOR", doubleGold.soundKey(), "double gold pickup sound");
        eq("NEUTRAL", doubleGold.category(), "double gold pickup category");
        eq(0.5, doubleGold.pitch(), "double gold pickup pitch 0.5");

        // Bonus Gold keeps the historical level-up chime (not in the user's list).
        final PowerUpPickupFeedback.Feedback bonus = PowerUpPickupFeedback.soundFor(PowerUpType.BONUS_GOLD);
        eq("ENTITY_PLAYER_LEVELUP", bonus.soundKey(), "bonus gold pickup sound unchanged");
        eq("PLAYERS", bonus.category(), "bonus gold pickup category unchanged");

        eq(null, PowerUpPickupFeedback.soundFor(null), "null power-up has no pickup sound");
        eq(250L, PowerUpPickupFeedback.SUBTITLE_FADE_IN_MILLIS, "subtitle fade-in 250ms");
        eq(1_500L, PowerUpPickupFeedback.SUBTITLE_STAY_MILLIS, "subtitle stay 1500ms");
        eq(250L, PowerUpPickupFeedback.SUBTITLE_FADE_OUT_MILLIS, "subtitle fade-out 250ms");

        // Bilingual subtitle wording with the final Chinese name catalog.
        eq("捡到了 瞬间击杀", PowerUpPickupFeedback.subtitle(PowerUpType.INSTA_KILL, TextLang.ZH),
                "insta kill subtitle zh");
        eq("Picked up Insta Kill", PowerUpPickupFeedback.subtitle(PowerUpType.INSTA_KILL, TextLang.EN),
                "insta kill subtitle en");
        eq("捡到了 额外金钱", PowerUpPickupFeedback.subtitle(PowerUpType.BONUS_GOLD, TextLang.ZH),
                "bonus gold subtitle zh");
        eq("捡到了 购物狂潮", PowerUpPickupFeedback.subtitle(PowerUpType.SHOPPING_SPREE, TextLang.ZH),
                "shopping spree subtitle zh");
    }
}
