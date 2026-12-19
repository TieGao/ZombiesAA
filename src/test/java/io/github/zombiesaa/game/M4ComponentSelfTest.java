package io.github.zombiesaa.game;

import io.github.zombiesaa.components.ArmorTier;
import io.github.zombiesaa.components.AmmoRefillRules;
import io.github.zombiesaa.components.ComponentHologramText;
import io.github.zombiesaa.components.ComponentType;
import io.github.zombiesaa.components.LuckyChestClaimRules;
import io.github.zombiesaa.components.LuckyReward;
import io.github.zombiesaa.components.PerkType;
import io.github.zombiesaa.components.PowerUpType;
import io.github.zombiesaa.components.SkillType;
import io.github.zombiesaa.components.TeamService;
import io.github.zombiesaa.components.WeaponShopRules;
import io.github.zombiesaa.map.AARegions;
import io.github.zombiesaa.map.BlockPos;
import io.github.zombiesaa.map.ComponentDefinition;
import io.github.zombiesaa.map.MapDefinition;
import io.github.zombiesaa.map.MapLoader;
import io.github.zombiesaa.weapon.WeaponState;
import io.github.zombiesaa.weapon.WeaponType;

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
        testAmmoRefillRules();
        testComponentHolograms();
        testWeaponShopRules();
        testWeaponPurchase();
        testPowerUps();
        testTeamServices();
        testMapLoaderComponents();
        testAreaRegions();
        testSessionClock();
        testLuckyChestRollTiming();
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
        eq(500L, PerkType.FROZEN_BULLETS.costForNextTier(0), "Frozen Bullets 500");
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
        }
        eq(10, p.getExtraHealthTier(), "Extra Health reaches tier 10");
        eq(40.0, p.getMaxHealth(), "Extra Health tier 10 = 40 HP in this remake");
        check(!p.grantPerk(PerkType.EXTRA_HEALTH), "Extra Health cannot exceed tier 10");
        eq(40.0, p.getMaxHealth(), "capped Extra Health stays 40 HP");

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
        check(p.getPerks().isEmpty(), "going down clears all perks");
        eq(0, p.getExtraHealthTier(), "going down resets Extra Health tier");
        eq(20.0, p.getMaxHealth(), "going down returns max health to 20");
        eq(500L, p.getFireIntervalMillis(WeaponType.PISTOL), "going down removes Quick Fire");
        eq(ArmorTier.DIAMOND_BOOTS, p.getArmorTier(), "going down keeps purchased armor");
        eq(SkillType.LIGHTNING_ROD, p.getSkill(), "going down keeps the skill (source notes pending)");
        check(p.revive(), "revive downed player");
        check(!p.isDowned(), "revived player is alive");
        check(!p.revive(), "reviving an alive player is a no-op");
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
        }
        eq(40.0, p.getMaxHealth(), "Extra Health tier 10 max health 40");
        final long afterAll = p.getGold();
        final GameSession.PerkPurchaseResult capped = s.tryBuyPerk(p.getUuid(), PerkType.EXTRA_HEALTH);
        eq(GameSession.PurchaseOutcome.MAX_TIER, capped.outcome(), "Extra Health tier 11 rejected");
        eq(0L, capped.cost(), "capped Extra Health costs nothing");
        eq(afterAll, p.getGold(), "capped Extra Health charges nothing");
        eq(1_000_000L - 2500L - 388_500L, afterAll, "perk purchases charge exact AA prices");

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

    private static void testAmmoRefillRules() {
        eq(400L, AmmoRefillRules.costForRound(1), "ammo refill R1 = 400 G");
        eq(400L, AmmoRefillRules.costForRound(20), "ammo refill R20 = 400 G");
        eq(500L, AmmoRefillRules.costForRound(21), "ammo refill R21 = 500 G");
        eq(500L, AmmoRefillRules.costForRound(40), "ammo refill R40 = 500 G");
        eq(600L, AmmoRefillRules.costForRound(41), "ammo refill R41 = 600 G");
        eq(600L, AmmoRefillRules.costForRound(100), "ammo refill R100 = 600 G");
        eq(400L, AmmoRefillRules.costForRound(0), "ammo refill unstarted round falls in the first bracket");

        check(!AmmoRefillRules.isEligible(null), "null weapon is not eligible for the generic ammo point");
        check(AmmoRefillRules.isEligible(WeaponType.PISTOL), "Pistol is eligible for the generic ammo point");
        check(AmmoRefillRules.isEligible(WeaponType.PISTOL_ULTIMATE), "Ultimate Pistol is eligible");
        check(!AmmoRefillRules.isEligible(WeaponType.RIFLE), "Rifle is excluded from the generic ammo point");
        check(!AmmoRefillRules.isEligible(WeaponType.RIFLE_ULTIMATE),
                "Ultimate Rifle is excluded (Rifle family)");
        check(!AmmoRefillRules.isEligible(WeaponType.SHOTGUN), "Shotgun is excluded from the generic ammo point");
        check(!AmmoRefillRules.isEligible(WeaponType.SHOTGUN_ULTIMATE),
                "Ultimate Shotgun is excluded (Shotgun family)");
        check(AmmoRefillRules.isEligible(WeaponType.FLAMETHROWER), "Flamethrower is eligible");
        check(AmmoRefillRules.isEligible(WeaponType.FLAMETHROWER_ULTIMATE), "Ultimate Flamethrower is eligible");
        check(AmmoRefillRules.isEligible(WeaponType.GOLD_DIGGER_V), "Gold Digger V is eligible");
        check(AmmoRefillRules.isEligible(WeaponType.ZAPPER_ULTIMATE), "Ultimate Zapper is eligible");
        check(AmmoRefillRules.isEligible(WeaponType.RAINBOW_RIFLE_III), "Rainbow Rifle III is eligible");
        check(AmmoRefillRules.isEligible(WeaponType.DOUBLE_BARREL_SHOTGUN_III),
                "Double Barrel Shotgun III is eligible");
        check(!AmmoRefillRules.isEligible(WeaponType.KNIFE), "Knife is melee and never needs ammo");
        check(!AmmoRefillRules.isEligible(WeaponType.PUNCHER), "Puncher is melee and never needs ammo");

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
    }

    /** 2026-12-19 feedback: short machine holograms; the Ammo Refill price follows the round. */
    private static void testComponentHolograms() {
        eq("Ammo Refill — 400 G", hologram(ComponentType.AMMO_REFILL, "", "", 0L, null, 0, 1, false),
                "ammo hologram round 1");
        eq("Ammo Refill — 500 G", hologram(ComponentType.AMMO_REFILL, "", "", 0L, null, 0, 21, false),
                "ammo hologram follows round 21");
        eq("Ammo Refill — 600 G", hologram(ComponentType.AMMO_REFILL, "", "", 0L, null, 0, 41, false),
                "ammo hologram round 41");
        eq("Ammo Refill — 400 G", hologram(ComponentType.AMMO_REFILL, "", "", 0L, null, 0, 0, false),
                "unstarted round uses the first ammo bracket");

        eq("Armor — 500 G", hologram(ComponentType.ARMOR_SHOP, "", "", 0L, null, 0, 1, false),
                "armor hologram starts at Leather");
        eq("Armor — 1000 G", hologram(ComponentType.ARMOR_SHOP, "", "", 0L, ArmorTier.LEATHER_SET, 0, 1, false),
                "armor hologram follows the nearest player tier");
        eq("Armor — MAX", hologram(ComponentType.ARMOR_SHOP, "", "", 0L, ArmorTier.DIAMOND_CHESTPLATE, 0, 1, false),
                "armor hologram at max tier");

        eq("Speed — 500 G", hologram(ComponentType.PERK_MACHINE, "speed", "", 0L, null, 0, 1, false),
                "single perk machine hologram");
        eq("Extra Health — 500 G", hologram(ComponentType.PERK_MACHINE, "extra_health", "", 0L, null, 0, 1, false),
                "extra health first tier hologram");
        eq("Extra Health — 2000 G", hologram(ComponentType.PERK_MACHINE, "extra_health", "", 0L, null, 2, 1, false),
                "extra health tier 3 hologram");
        eq("Extra Health — MAX", hologram(ComponentType.PERK_MACHINE, "extra_health", "", 0L, null, 10, 1, false),
                "extra health maxed hologram");

        eq("Rifle — 500 G", hologram(ComponentType.WEAPON_SHOP, "", "rifle", 500L, null, 0, 1, false),
                "weapon shop purchase hologram");
        eq("Rifle — 600 G", hologram(ComponentType.WEAPON_SHOP, "", "rifle", 500L, null, 0, 41, true),
                "owned weapon shop ammo hologram follows the round");

        eq("Ultimate — 1500 G", hologram(ComponentType.ULTIMATE_MACHINE, "", "", 0L, null, 0, 1, false),
                "ultimate machine hologram");
        eq("Lucky Chest — 1000 G", hologram(ComponentType.LUCKY_CHEST, "", "", 1000L, null, 0, 1, false),
                "lucky chest hologram");
        eq("Team Machine", hologram(ComponentType.TEAM_MACHINE, "", "", 0L, null, 0, 1, false),
                "team machine hologram");
        eq("Perks — 500 G+", hologram(ComponentType.PERK_VENDING, "", "", 0L, null, 0, 1, false),
                "perk vending hologram");
        eq("Power Switch", hologram(ComponentType.POWER_SWITCH, "", "", 0L, null, 0, 1, false),
                "power switch hologram");

        // No machine may fall back to the long configured map name: every
        // hologram stays on one short line even when the configured name is long.
        for (final ComponentType type : ComponentType.values()) {
            final String text = ComponentHologramText.text(type, "Armor Shop (Park Entrance)",
                    "extra_health", "rifle", 1000L, ArmorTier.IRON_SET, 0, 60, true);
            check(text.length() <= ComponentHologramText.MAX_LENGTH,
                    "hologram " + type.getId() + " is short (" + text.length() + "): " + text);
            check(!text.contains("(") && !text.contains(")"),
                    "hologram " + type.getId() + " has no long parenthetical: " + text);
        }
    }

    private static String hologram(final ComponentType type, final String perkId, final String weaponId,
                                   final long cost, final ArmorTier tier, final int extraHealthTier,
                                   final int round, final boolean ownsFamily) {
        final ComponentDefinition definition = new ComponentDefinition(
                "hologram_" + type.getId(), type, "Armor Shop (Park Entrance)",
                new BlockPos(0, 64, 0), perkId, weaponId, cost, 0, 0.0, List.of(), false, true, "");
        return ComponentHologramText.text(definition, tier, extraHealthTier, round, ownsFamily);
    }

    private static void testWeaponShopRules() {
        eq(500L, WeaponShopRules.DEFAULT_WEAPON_PRICE, "weapon shop default base gun price is 500 G");
        check(WeaponShopRules.isShopWeapon(WeaponType.RIFLE), "base Rifle is a valid weapon shop weapon");
        check(WeaponShopRules.isShopWeapon(WeaponType.SHOTGUN), "base Shotgun is a valid weapon shop weapon");
        check(WeaponShopRules.isShopWeapon(WeaponType.PISTOL), "base Pistol is a valid weapon shop weapon");
        check(WeaponShopRules.isShopWeapon(WeaponType.GOLD_DIGGER), "base Gold Digger is a valid weapon shop weapon");
        check(!WeaponShopRules.isShopWeapon(null), "null is not a shop weapon");
        check(!WeaponShopRules.isShopWeapon(WeaponType.KNIFE), "Knife is not a shop weapon");
        check(!WeaponShopRules.isShopWeapon(WeaponType.PUNCHER), "melee Puncher is not a shop weapon");
        check(!WeaponShopRules.isShopWeapon(WeaponType.RIFLE_ULTIMATE), "upgraded Rifle is not a shop weapon id");
        check(!WeaponShopRules.isShopWeapon(WeaponType.GOLD_DIGGER_I), "upgraded Gold Digger is not a shop weapon id");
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

    /** 2026-12-19 feedback: Lucky Chest roll music + 4.0 s roll / 2.0 s under Spree. */
    private static void testLuckyChestRollTiming() {
        eq(80L, LuckyChestClaimRules.rollDurationTicks(false), "normal Lucky Chest roll is 4.0 s");
        eq(40L, LuckyChestClaimRules.rollDurationTicks(true), "Shopping Spree halves the roll");
        eq(8L, LuckyChestClaimRules.rollJingleIntervalTicks(false), "normal jingle note every 8 ticks");
        eq(4L, LuckyChestClaimRules.rollJingleIntervalTicks(true), "spree jingle note every 4 ticks");
        final float[] pitches = LuckyChestClaimRules.rollJinglePitches();
        eq(10L, (long) pitches.length, "jingle has ten notes");
        check(pitches[0] == 0.5f, "jingle starts at the low note 0.5");
        check(pitches[6] == 2.0f, "jingle peaks at the high note 2.0");
        final float[] copy = LuckyChestClaimRules.rollJinglePitches();
        check(copy != pitches, "jingle pitches are a defensive copy");
    }

    @SuppressWarnings("unchecked")
    private static void testMapLoaderComponents() throws Exception {
        final Path aa = Path.of("plugin", "src", "main", "resources", "maps", "aa.yml");
        check(Files.exists(aa), "bundled aa.yml exists for map test: " + aa.toAbsolutePath());
        final MapDefinition map;
        try (var in = Files.newInputStream(aa)) {
            map = MapLoader.load(in);
        }
        eq(17L, map.components().size(),
                "bundled map has 17 components (10 provisional demos + 7 confirmed real)");
        eq(10L, map.components().stream().filter(c -> !c.confirmed()).count(),
                "all bundled M3/M4 fixtures are explicitly provisional");
        eq(7L, map.components().stream().filter(ComponentDefinition::confirmed).count(),
                "seven confirmed real AA components");
        eq(1L, map.components().stream().filter(c -> c.type() == ComponentType.POWER_SWITCH).count(),
                "one demo power switch");
        eq(2L, map.components().stream().filter(c -> c.type() == ComponentType.ARMOR_SHOP).count(),
                "demo + real armor shop");
        eq(2L, map.components().stream().filter(c -> c.type() == ComponentType.LUCKY_CHEST).count(),
                "demo + real lucky chest");
        eq(1L, map.components().stream().filter(c -> c.type() == ComponentType.TEAM_MACHINE).count(),
                "one demo team machine");
        eq(2L, map.components().stream().filter(c -> c.type() == ComponentType.ULTIMATE_MACHINE).count(),
                "demo + real Ultimate Machine");
        eq(5L, map.components().stream().filter(c -> c.type() == ComponentType.PERK_MACHINE).count(),
                "five demo perk machines");
        eq(1L, map.components().stream().filter(c -> c.type() == ComponentType.PERK_VENDING).count(),
                "one real perk vending machine");
        eq(1L, map.components().stream().filter(c -> c.type() == ComponentType.AMMO_REFILL).count(),
                "one real generic Ammo Refill point");
        eq(2L, map.components().stream().filter(c -> c.type() == ComponentType.WEAPON_SHOP).count(),
                "two real weapon shops (Rifle + Shotgun)");
        eq(10L, map.luckyChestPool().size(), "ten provisional Lucky Chest rewards");
        check(map.luckyChestPool().contains("skill:heal")
                && map.luckyChestPool().contains("skill:lightning_rod")
                && map.luckyChestPool().contains("weapon:rifle")
                && map.luckyChestPool().contains("weapon:shotgun")
                && map.luckyChestPool().contains("weapon:puncher")
                && map.luckyChestPool().contains("weapon:rainbow_rifle")
                && map.luckyChestPool().contains("weapon:double_barrel_shotgun"),
                "bundled Lucky Chest pool contains both skills and the M3 AA weapon families");
        int extraTriggers = 0;
        for (final ComponentDefinition component : map.components()) {
            check(map.componentAt(component.trigger()).isPresent(), "trigger lookup " + component.id());
            eq(component, map.component(component.id()).orElse(null), "id lookup " + component.id());
            for (final BlockPos extra : component.extraTriggers()) {
                extraTriggers++;
                eq(component, map.componentAt(extra).orElse(null),
                        "extra trigger lookup " + component.id() + " " + extra);
            }
            if (component.type() == ComponentType.PERK_MACHINE) {
                check(PerkType.byId(component.perkId()) != null, "valid perk on " + component.id());
                check(component.requiresPower(), "demo perk machine requires power: " + component.id());
            }
            if (component.type() == ComponentType.WEAPON_SHOP) {
                check(WeaponShopRules.isShopWeapon(WeaponType.byId(component.weaponId())),
                        "valid base weapon on " + component.id());
                eq(500L, component.cost(), "weapon shop base price 500 G on " + component.id());
            }
        }
        eq(1L, (long) extraTriggers,
                "exactly one extra trigger in the bundled map (lucky chest right half)");
        eq("m4_demo_power_switch", map.componentAt(new BlockPos(10, 71, 28))
                .orElseThrow().id(), "power switch trigger at (10,71,28)");
        eq("m4_demo_perk_extra_health", map.componentAt(new BlockPos(13, 71, 22))
                .orElseThrow().id(), "Extra Health trigger at (13,71,22)");

        // ---- Real AA components: exact triggers, area radius, extra triggers.
        final ComponentDefinition vending = map.component("real_perk_vending_bumper").orElseThrow();
        eq(ComponentType.PERK_VENDING, vending.type(), "real perk vending type");
        eq(new BlockPos(14, 72, -7), vending.trigger(),
                "real perk vending trigger is the oak_button at (14,72,-7)");
        eq(4.0, vending.radius(), "real perk vending area radius 4.0");
        check(!vending.requiresPower(), "real perk vending does not require power in the bundled config");
        check(vending.confirmed(), "real perk vending is confirmed");
        check(vending.perkId().isEmpty(), "perk_vending has no single perk");
        eq("real_perk_vending_bumper", map.componentAt(new BlockPos(14, 72, -7)).orElseThrow().id(),
                "vending button exact trigger");
        check(map.componentAt(new BlockPos(14, 72, -6)).isEmpty(),
                "a block next to the vending button is not an exact trigger");
        eq(vending, map.componentNear(new BlockPos(14, 72, -6)).orElse(null),
                "block 1 away within radius 4 opens the vending machine");
        eq(vending, map.componentNear(new BlockPos(18, 72, -7)).orElse(null),
                "block at exactly radius 4 still matches vending");
        check(map.componentNear(new BlockPos(19, 72, -7)).isEmpty(),
                "block beyond radius 4 does not match vending");
        check(map.componentNear(new BlockPos(14, 77, -7)).isEmpty(),
                "vertical distance beyond radius 4 does not match vending");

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
}
