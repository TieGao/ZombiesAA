package io.github.zombiesaa.game;
import io.github.zombiesaa.core.session.GameplayPreset;
import io.github.zombiesaa.core.session.GameplayOptions;
import io.github.zombiesaa.core.session.GameplayOption;
import io.github.zombiesaa.core.session.GameSession;
import io.github.zombiesaa.core.session.GamePlayer;
import io.github.zombiesaa.core.session.GameDifficulty;
import io.github.zombiesaa.core.session.CombatRules;

import io.github.zombiesaa.core.content.ArmorTier;
import io.github.zombiesaa.core.content.PerkType;
import io.github.zombiesaa.components.PerksVendingDisplayProbe;
import io.github.zombiesaa.components.PowerUpDropLimit;
import io.github.zombiesaa.core.content.PowerUpType;
import io.github.zombiesaa.weapon.ChainLightningRules;
import io.github.zombiesaa.core.content.WeaponType;
import org.bukkit.Material;

import java.util.List;
import java.util.UUID;

/**
 * Pure tests for the preparation-phase rules model: nine options, both
 * presets, the Independent difficulty seam, COUNTDOWN-only mutations, critical
 * damage/bypass switches, Zapper caps, the sword-armor order, the ULTIMATE
 * gate (plus the vending barrier icon) and the per-round Double Gold /
 * Carpenter limit.
 */
public final class GameplaySettingsSelfTest {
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

    private static void close(final double expected, final double actual, final String name) {
        if (Math.abs(expected - actual) > 1.0e-9) {
            throw new AssertionError("FAIL: " + name + " (expected=" + expected + ", actual=" + actual + ")");
        }
        passed++;
    }

    private static GamePlayer player(final long id, final String name) {
        return new GamePlayer(new UUID(0L, id), name);
    }

    private static void testPresetMatrix() {
        eq(9, GameplayOption.values().length, "nine gameplay options are exposed");
        final GameplayOptions official = GameplayOptions.OFFICIAL;
        final GameplayOptions enhanced = GameplayOptions.ENHANCED;
        for (final GameplayOption option : GameplayOption.values()) {
            eq(option.officialValue(), official.isEnabled(option), "official value " + option.getId());
            eq(option.enhancedValue(), enhanced.isEnabled(option), "enhanced value " + option.getId());
        }
        check(!official.enhancedSwordBlock() && enhanced.enhancedSwordBlock(), "sword block differs");
        check(!official.zapperRepeatHits() && enhanced.zapperRepeatHits(), "Zapper repeat hits differs");
        check(!official.shotgunAutoAim() && enhanced.shotgunAutoAim(), "shotgun auto-target differs");
        check(!official.repeatRoundPowerUps() && enhanced.repeatRoundPowerUps(), "repeat drops differs");
        check(!official.zapperAutoAim() && !enhanced.zapperAutoAim(), "Zapper auto-aim is off in BOTH presets");
        check(!official.ultimatePerk() && enhanced.ultimatePerk(), "Ultimate Perk is Enhanced-only");
        check(!official.enhancedCritDamage() && enhanced.enhancedCritDamage(), "crit damage differs");
        check(official.critArmorBypass() && enhanced.critArmorBypass(),
                "crit armor bypass is on in BOTH presets");
        check(!official.luckyChestUsesHint() && enhanced.luckyChestUsesHint(),
                "Lucky Chest remaining-draw hint is Enhanced-only");
        final GameplayOptions officialHint = official.toggle(GameplayOption.LUCKY_CHEST_USES_HINT);
        check(officialHint.luckyChestUsesHint(), "remaining-draw hint can be toggled independently");
        eq(null, officialHint.matchingPreset(), "hint toggle makes Custom");
        eq(GameplayPreset.OFFICIAL,
                officialHint.toggle(GameplayOption.LUCKY_CHEST_USES_HINT).matchingPreset(),
                "toggling the hint back restores Official");
        eq(GameplayPreset.OFFICIAL, new GameplayOptions(false, false, false, false,
                false, false, false, true, false).matchingPreset(), "official preset detected");
        eq(GameplayPreset.ENHANCED, enhanced.matchingPreset(), "enhanced preset detected");
        final GameplayOptions custom = official.toggle(GameplayOption.ENHANCED_CRIT_DAMAGE);
        eq(null, custom.matchingPreset(), "a manual change produces a custom state");
        eq(GameplayPreset.OFFICIAL, custom.toggle(GameplayOption.ENHANCED_CRIT_DAMAGE).matchingPreset(),
                "toggling back restores official");
        eq(true, custom.toggle(GameplayOption.ENHANCED_CRIT_DAMAGE).isEnabled(GameplayOption.CRIT_ARMOR_BYPASS),
                "independent toggle does not disturb other options");
    }

    private static void testSessionLifecycleAndDifficulty() {
        final GamePlayer p = player(1L, "P");
        final GameSession session = new GameSession("deadend", List.of(p));
        eq(GameplayPreset.OFFICIAL, session.getRuleSet().preset(), "new session starts Official");
        eq(GameDifficulty.NORMAL, session.getDifficulty(), "new session starts the default Normal tier");
        check(session.toggleGameplayOption(GameplayOption.ENHANCED_CRIT_DAMAGE),
                "toggle works in COUNTDOWN");
        eq(null, session.getRuleSet().preset(), "manual toggle makes Custom");
        check(session.applyGameplayPreset(GameplayPreset.ENHANCED), "Enhanced preset applies in COUNTDOWN");
        check(session.getGameplayOptions().ultimatePerk(), "Enhanced turns Ultimate on");
        check(!session.applyGameplayPreset(GameplayPreset.ENHANCED),
                "re-applying the active preset reports no change");
        check(session.setDifficulty(GameDifficulty.RIP), "difficulty change works in COUNTDOWN");
        eq(GameDifficulty.RIP, session.getDifficulty(), "difficulty set before start");
        check(session.markRunning(), "session enters RUNNING");
        check(!session.toggleGameplayOption(GameplayOption.SHOTGUN_AUTO_AIM),
                "toggle is locked once RUNNING");
        check(!session.applyGameplayPreset(GameplayPreset.OFFICIAL),
                "preset switch is locked once RUNNING");
        check(!session.setDifficulty(GameDifficulty.EZ), "difficulty is locked once RUNNING");
        check(session.getGameplayOptions().enhancedSwordBlock(),
                "locked options stay at their preparation snapshot");
        eq(GameDifficulty.RIP, session.getDifficulty(), "locked difficulty stays unchanged");
        final GameSession presetCtor = new GameSession("aa", List.of(player(2L, "Q")),
                GameplayOptions.ENHANCED);
        eq(GameplayPreset.ENHANCED, presetCtor.getRuleSet().preset(),
                "constructor overload accepts an initial options snapshot");
        check(presetCtor.getGameplayOptions().ultimatePerk(),
                "constructor overload keeps Enhanced switches");
        eq(GameDifficulty.NORMAL, presetCtor.getDifficulty(),
                "options-only constructor uses default Normal");
        eq(GameDifficulty.EZ, GameDifficulty.byId("ez"), "official EZ id parses");
        eq(GameDifficulty.EZ, GameDifficulty.byId("easy"), "legacy easy id maps to EZ");
        eq(GameDifficulty.NORMAL, GameDifficulty.byId("normal"),
                "new Normal is the old Hard tier");
        eq(GameDifficulty.NORMAL, GameDifficulty.byId("hard"),
                "legacy Hard id remains accepted as the new Normal tier");
        eq(GameDifficulty.RIP, GameDifficulty.byId("RIP"), "difficulty ids are case-insensitive");
        eq(null, GameDifficulty.byId("nightmare"), "unknown difficulty id is rejected");
    }

    private static void testCritRules() {
        final GameplayOptions official = GameplayOptions.OFFICIAL;
        final GameplayOptions enhanced = GameplayOptions.ENHANCED;
        final GameplayOptions enhancedNoBypass = enhanced.with(GameplayOption.CRIT_ARMOR_BYPASS, false);
        final GameplayOptions enhancedNoCrit2 = enhanced.with(GameplayOption.ENHANCED_CRIT_DAMAGE, false);
        close(1.5, CombatRules.criticalDamageMultiplier(official), "official crit multiplier is 1.5x");
        close(2.0, CombatRules.criticalDamageMultiplier(enhanced), "enhanced crit multiplier is 2.0x");
        close(15.0, CombatRules.criticalDamage(10.0, official), "official crit 10 -> 15");
        close(20.0, CombatRules.criticalDamage(10.0, enhanced), "enhanced crit 10 -> 20");
        close(15.0, CombatRules.criticalDamage(10.0, enhancedNoCrit2), "crit damage switch can be turned off");
        eq(15L, CombatRules.hitGold(10L, true, false), "critical gold stays 1.5x (10 -> 15) in both presets");
        eq(12L, CombatRules.hitGold(8L, true, false), "Shotgun pellet crit gold 8 -> 12");
        close(15.0, CombatRules.armorBypassDamage(15.0, true, official),
                "official crit bypasses its full 15 damage");
        close(20.0, CombatRules.armorBypassDamage(20.0, true, enhanced),
                "enhanced crit bypasses its full 20 damage");
        close(0.0, CombatRules.armorBypassDamage(20.0, true, enhancedNoBypass),
                "crit with bypass toggled off sends zero bypass");
        close(0.0, CombatRules.armorBypassDamage(20.0, false, enhanced),
                "non-crit never bypasses armor");
        close(20.0, CombatRules.pelletArmorBypassFor(10.0, 0.1, enhanced),
                "enhanced upward pellet bypass equals 2.0x pellet damage");
        close(0.0, CombatRules.pelletArmorBypassFor(10.0, 0.1, enhancedNoBypass),
                "enhanced pellet with bypass off supplies zero bypass");
        close(15.0, CombatRules.pelletArmorBypassFor(10.0, 0.1, official),
                "official pellet bypass equals 1.5x pellet damage");
        // Combined outgoing damage multiplier: the artificial 2.0x base pass is reverted.
        close(1.0, CombatRules.playerDamageMultiplier(4, 0), "no perk = neutral 1.0x at 4 players");
        close(1.1, CombatRules.playerDamageMultiplier(4, 1), "4p Ultimate I = 1.10x with no base boost");
        close(3.0, CombatRules.playerDamageMultiplier(1, 5), "solo Ultimate V = 3.0x with no base boost");
    }

    private static void testSwordBlockArmorOrder() {
        close(50.0, CombatRules.playerArmorDamageBase(100.0, -50.0, false),
                "official armor base is post-block 50");
        close(100.0, CombatRules.playerArmorDamageBase(100.0, -50.0, true),
                "enhanced armor base stays the full pre-block 100");
        // 20 armor = 80% flat mitigation. Official: 100 - 50(block) - 40(armor) = 10.
        // Enhanced: 100 - 50(block) - 80(armor) = -30 -> clamped to 0.
        final double officialBase = CombatRules.playerArmorDamageBase(100.0, -50.0, false);
        final double enhancedBase = CombatRules.playerArmorDamageBase(100.0, -50.0, true);
        close(10.0, 100.0 - 50.0 - officialBase * 0.8,
                "official full-block + full-diamond takes 10% (block first, then armor)");
        check(100.0 - 50.0 - enhancedBase * 0.8 <= 0.0,
                "enhanced block + full-diamond stacks to zero (preserved current behavior)");
    }

    private static void testZapperCapOption() {
        eq(1, ChainLightningRules.maxHitsPerTarget(WeaponType.ZAPPER, false),
                "official base Zapper: one hit per target per trigger pull");
        eq(1, ChainLightningRules.maxHitsPerTarget(WeaponType.ZAPPER_ULTIMATE, false),
                "official Ultimate Zapper: one hit per target per trigger pull");
        eq(2, ChainLightningRules.maxHitsPerTarget(WeaponType.ZAPPER, true),
                "enhanced base Zapper: two hits per target");
        eq(3, ChainLightningRules.maxHitsPerTarget(WeaponType.ZAPPER_ULTIMATE, true),
                "enhanced Ultimate Zapper: three hits per target");
        eq(4, ChainLightningRules.hitCount(WeaponType.ZAPPER.getSpecialTargets()),
                "total base Zapper budget remains 4");
        eq(5, ChainLightningRules.hitCount(WeaponType.ZAPPER_ULTIMATE.getSpecialTargets()),
                "total Ultimate Zapper budget remains 5");
    }

    private static void testUltimateGateAndVendingDisplay() {
        final GamePlayer officialPlayer = player(31L, "OfficialBuyer");
        final GameSession official = new GameSession("aa", List.of(officialPlayer));
        check(official.markRunning(), "official session RUNNING");
        officialPlayer.addGold(10_000_000L);
        for (int i = 0; i < ArmorTier.values().length; i++) {
            eq(GameSession.PurchaseOutcome.PURCHASED,
                    official.tryBuyNextArmor(officialPlayer.getUuid()).outcome(),
                    "official armor ladder step " + (i + 1));
        }
        check(officialPlayer.hasFullDiamondArmor(), "official buyer has full diamond armor");
        final long goldBefore = officialPlayer.getGold();
        final GameSession.PerkPurchaseResult disabled =
                official.tryBuyPerk(officialPlayer.getUuid(), PerkType.ULTIMATE);
        eq(GameSession.PurchaseOutcome.DISABLED, disabled.outcome(),
                "Official session refuses Ultimate even with full diamond armor");
        eq(goldBefore, officialPlayer.getGold(), "disabled Ultimate charges no gold");
        eq(0, officialPlayer.getUltimatePerkTier(), "disabled Ultimate grants no tier");
        if (officialPlayer.grantPerk(PerkType.ULTIMATE)) {
            close(1.0, official.getOutgoingDamageMultiplier(officialPlayer.getUuid()),
                    "stale Ultimate tier gives no multiplier while the option is off");
            close(1.0, CombatRules.playerDamageMultiplier(4, 0),
                    "neutral baseline 1.0 with no Ultimate bonus");
        } else {
            close(1.0, official.getOutgoingDamageMultiplier(officialPlayer.getUuid()),
                    "no Ultimate bonus while the option is off");
        }
        eq(Material.BARRIER, PerksVendingDisplayProbe.materialFor(PerkType.ULTIMATE, official),
                "Official vending machine shows a visible barrier for Ultimate");

        final GamePlayer enhancedPlayer = player(32L, "EnhancedBuyer");
        final GameSession enhanced = new GameSession("aa", List.of(enhancedPlayer),
                GameplayOptions.ENHANCED);
        check(enhanced.markRunning(), "enhanced session RUNNING");
        enhancedPlayer.addGold(10_000_000L);
        for (int i = 0; i < ArmorTier.values().length; i++) {
            eq(GameSession.PurchaseOutcome.PURCHASED,
                    enhanced.tryBuyNextArmor(enhancedPlayer.getUuid()).outcome(),
                    "enhanced armor ladder step " + (i + 1));
        }
        final GameSession.PerkPurchaseResult bought =
                enhanced.tryBuyPerk(enhancedPlayer.getUuid(), PerkType.ULTIMATE);
        eq(GameSession.PurchaseOutcome.PURCHASED, bought.outcome(),
                "Enhanced session allows Ultimate after 4/4 diamond");
        eq(1, enhancedPlayer.getUltimatePerkTier(), "Enhanced first purchase is tier I");
        close(1.4, enhanced.getOutgoingDamageMultiplier(enhancedPlayer.getUuid()),
                "Enhanced 1-player Ultimate I with neutral base = 1.40x");
        eq(Material.NETHER_STAR, PerksVendingDisplayProbe.materialFor(PerkType.ULTIMATE, enhanced),
                "Enhanced vending machine shows the normal Ultimate icon");
    }

    private static void testRoundDropLimit() {
        final PowerUpDropLimit limit = new PowerUpDropLimit();
        final UUID sessionA = UUID.randomUUID();
        final UUID sessionB = UUID.randomUUID();
        final GameplayOptions official = GameplayOptions.OFFICIAL;
        final GameplayOptions enhanced = GameplayOptions.ENHANCED;
        limit.sync(sessionA, 5);
        check(limit.allowsRandomDrop(PowerUpType.DOUBLE_GOLD, official), "first DG allowed");
        check(limit.allowsRandomDrop(PowerUpType.BONUS_GOLD, official), "Bonus Gold is not round-limited");
        limit.recordRandomDrop(PowerUpType.DOUBLE_GOLD, official);
        check(!limit.allowsRandomDrop(PowerUpType.DOUBLE_GOLD, official), "second DG blocked in same round");
        check(limit.allowsRandomDrop(PowerUpType.CARPENTER, official), "Carpenter remains separately available");
        limit.recordRandomDrop(PowerUpType.CARPENTER, official);
        check(!limit.allowsRandomDrop(PowerUpType.CARPENTER, official), "second Carpenter blocked same round");
        limit.sync(sessionA, 5);
        check(!limit.allowsRandomDrop(PowerUpType.DOUBLE_GOLD, official),
                "same session + round keeps the cap (pickup/expiry cannot reset it)");
        limit.sync(sessionA, 6);
        check(limit.allowsRandomDrop(PowerUpType.DOUBLE_GOLD, official)
                        && limit.allowsRandomDrop(PowerUpType.CARPENTER, official),
                "next round resets both caps");
        limit.recordRandomDrop(PowerUpType.DOUBLE_GOLD, official);
        limit.sync(sessionB, 6);
        check(limit.allowsRandomDrop(PowerUpType.DOUBLE_GOLD, official),
                "new session resets the cap even at the same round number");
        limit.sync(sessionB, 7);
        limit.recordRandomDrop(PowerUpType.DOUBLE_GOLD, enhanced);
        check(limit.allowsRandomDrop(PowerUpType.DOUBLE_GOLD, enhanced),
                "Enhanced Allows repeated DG in one round");
        check(limit.allowsRandomDrop(PowerUpType.DOUBLE_GOLD, official),
                "Enhanced drops do not consume the official cap");
        check(limit.allowsRandomDrop(PowerUpType.CARPENTER, enhanced),
                "Enhanced allows repeated Carpenter in one round");
        limit.recordRandomDrop(PowerUpType.DOUBLE_GOLD, null);
        check(!limit.allowsRandomDrop(PowerUpType.DOUBLE_GOLD, null),
                "null options default to the official capped behavior");
    }

    public static void main(final String[] args) {
        testPresetMatrix();
        testSessionLifecycleAndDifficulty();
        testCritRules();
        testSwordBlockArmorOrder();
        testZapperCapOption();
        testUltimateGateAndVendingDisplay();
        testRoundDropLimit();
        System.out.println("GAMEPLAY_SETTINGS_SELFTEST_PASS=" + passed);
    }
}
