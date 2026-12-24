package io.github.zombiesaa.game;
import io.github.zombiesaa.core.session.GameplayOptions;
import io.github.zombiesaa.core.session.GameSession;
import io.github.zombiesaa.core.session.GamePlayer;
import io.github.zombiesaa.core.session.CombatRules;

import io.github.zombiesaa.core.content.ArmorTier;
import io.github.zombiesaa.core.content.PerkType;
import io.github.zombiesaa.core.content.TeamService;
import io.github.zombiesaa.core.content.UltimatePerkRules;

import java.util.List;
import java.util.UUID;

/**
 * Pure tests for the custom ULTIMATE PERK: all 20 player-count/tier costs and
 * bonuses, diamond-set unlock gate, live party scaling, death retention, full
 * revive retention, quit/rejoin retention, no cross-game carry-over,
 * replacement clearing and the ULTIMATE damage multiplier.
 */
public final class UltimatePerkSelfTest {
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
        if (Double.compare(expected, actual) != 0) {
            throw new AssertionError("FAIL: " + name + " (expected=" + expected + ", actual=" + actual + ")");
        }
        passed++;
    }

    private static GamePlayer player(final long id, final String name) {
        return new GamePlayer(new UUID(0L, id), name);
    }

    private static void testTables() {
        final long[][] costs = {
                {10_000L, 20_000L, 50_000L, 100_000L, 200_000L},
                {5_000L, 10_000L, 25_000L, 50_000L, 100_000L},
                {3_750L, 7_500L, 18_750L, 37_500L, 75_000L},
                {2_500L, 5_000L, 12_500L, 25_000L, 50_000L}
        };
        final long[] expectedTotals = {380_000L, 190_000L, 142_500L, 95_000L};
        final int[][] bonuses = {
                {40, 80, 120, 160, 200},
                {20, 40, 60, 80, 100},
                {15, 30, 45, 60, 75},
                {10, 20, 30, 40, 50}
        };
        for (int players = 1; players <= 4; players++) {
            long total = 0L;
            for (int tier = 1; tier <= UltimatePerkRules.MAX_TIER; tier++) {
                final long cost = UltimatePerkRules.nextTierCost(players, tier - 1);
                eq(costs[players - 1][tier - 1], cost,
                        players + "-player ULTIMATE tier " + tier + " cost");
                total += cost;
                eq(bonuses[players - 1][tier - 1],
                        UltimatePerkRules.bonusPercent(players, tier),
                        players + "-player ULTIMATE tier " + tier + " bonus %");
                close(1.0 + bonuses[players - 1][tier - 1] / 100.0,
                        UltimatePerkRules.damageMultiplier(players, tier),
                        players + "-player ULTIMATE tier " + tier + " damage multiplier");
            }
            eq(0, UltimatePerkRules.bonusPercent(players, 0), "tier 0 has no bonus");
            eq(-1L, UltimatePerkRules.nextTierCost(players, 5), "tier V is the cap");
            eq(expectedTotals[players - 1], total,
                    players + "-player ULTIMATE five-tier total");
            check(total == costs[players - 1][0] + costs[players - 1][1]
                            + costs[players - 1][2] + costs[players - 1][3] + costs[players - 1][4],
                    players + "-player five-tier sum");
        }
        eq(1, UltimatePerkRules.playerCount(0), "party count clamps low to 1");
        eq(4, UltimatePerkRules.playerCount(99), "party count clamps high to 4");
        eq(4, UltimatePerkRules.playerCount(4), "four players stays four");
        for (final ArmorTier tier : ArmorTier.values()) {
            eq(tier == ArmorTier.DIAMOND_CHESTPLATE, UltimatePerkRules.isUnlocked(tier),
                    "only complete 4/4 diamond armour unlocks ULTIMATE: " + tier);
        }
        check(!UltimatePerkRules.isUnlocked(null), "null armour tier is locked");
        eq(PerkType.ULTIMATE, PerkType.byId("ultimate"), "ult enum id");
        eq(UltimatePerkRules.MAX_TIER, PerkType.ULTIMATE.maxTier(), "perk max tier mirrors rules");
        eq(2_500L, PerkType.ULTIMATE.costForNextTier(0, 4), "PerkType live-price delegation");
        eq(200_000L, PerkType.ULTIMATE.costForNextTier(4, 1), "PerkType solo tier-V price");
    }

    private static void testDamageStack() {
        close(1.0, CombatRules.playerDamageMultiplier(4, 0),
                "no artificial base multiplier with no ULTIMATE perk");
        close(1.1, CombatRules.playerDamageMultiplier(4, 1),
                "4-player ULTIMATE I is 1.10x");
        close(1.8, CombatRules.playerDamageMultiplier(1, 2),
                "solo ULTIMATE II is 1.80x");
        close(3.0, CombatRules.playerDamageMultiplier(1, 5),
                "solo ULTIMATE V is 3.00x");
        close(1.5, CombatRules.playerDamageMultiplier(4, 5),
                "4-player ULTIMATE V is 1.50x");
        final GamePlayer p = player(91_001L, "DamageTester");
        close(1.0, p.getOutgoingDamageMultiplier(4), "player with no ULTIMATE gets neutral 1.0x");
        check(p.grantPerk(PerkType.ULTIMATE), "grant ULTIMATE tier I");
        close(1.4, p.getOutgoingDamageMultiplier(1), "solo ULTIMATE I is 1.4x");
        close(1.1, p.getOutgoingDamageMultiplier(4), "four-player ULTIMATE I is 1.1x");
    }

    private static void testPurchaseUnlockAndScaling() {
        final GamePlayer buyer = player(92_001L, "Buyer");
        final GamePlayer b = player(92_002L, "B");
        final GamePlayer c = player(92_003L, "C");
        final GamePlayer d = player(92_004L, "D");
        final GameSession session = new GameSession("aa", List.of(buyer, b, c, d),
                GameplayOptions.ENHANCED);
        check(session.markRunning(), "session running");
        buyer.addGold(10_000_000L);
        final long beforeLocked = buyer.getGold();
        final GameSession.PerkPurchaseResult locked = session.tryBuyPerk(buyer.getUuid(), PerkType.ULTIMATE);
        eq(GameSession.PurchaseOutcome.LOCKED, locked.outcome(), "ULTIMATE locked without diamond armour");
        eq(beforeLocked, buyer.getGold(), "locked ULTIMATE charges no gold");
        eq(0, buyer.getUltimatePerkTier(), "locked ULTIMATE grants no tier");

        for (int i = 0; i < ArmorTier.values().length; i++) {
            eq(GameSession.PurchaseOutcome.PURCHASED, session.tryBuyNextArmor(buyer.getUuid()).outcome(),
                    "armor ladder step " + (i + 1));
        }
        check(buyer.hasFullDiamondArmor(), "buyer completed the 4/4 diamond armour set");
        eq(ArmorTier.DIAMOND_CHESTPLATE, buyer.getArmorTier(), "armor state is complete diamond");
        eq(4, session.getEffectivePlayerCount(), "four non-quit participants price tier I");

        final long before = buyer.getGold();
        final GameSession.PerkPurchaseResult first = session.tryBuyPerk(buyer.getUuid(), PerkType.ULTIMATE);
        eq(GameSession.PurchaseOutcome.PURCHASED, first.outcome(), "first ULTIMATE purchase succeeds");
        eq(1, first.tier(), "first purchase reaches tier I");
        eq(2_500L, first.cost(), "4-player tier I costs 2.5K");
        eq(before - 2_500L, buyer.getGold(), "tier I gold deducted");
        eq(1, buyer.getUltimatePerkTier(), "owned tier is I");
        close(1.1, session.getOutgoingDamageMultiplier(buyer.getUuid()),
                "buyer damage multiplier at 4 players tier I");

        final GameSession.PerkPurchaseResult second = session.tryBuyPerk(buyer.getUuid(), PerkType.ULTIMATE);
        eq(GameSession.PurchaseOutcome.PURCHASED, second.outcome(), "tier I -> II upgrades in place");
        eq(2, second.tier(), "tier II owned");
        eq(5_000L, second.cost(), "4-player tier II costs 5K");
        eq(1, buyer.getPerks().size(), "tier-upgraded ULTIMATE occupies exactly one perk slot");

        b.markQuit();
        c.markQuit();
        d.markQuit();
        eq(1, session.getEffectivePlayerCount(), "quitting three teammates drops live scaling to solo");
        close(1.8, session.getOutgoingDamageMultiplier(buyer.getUuid()),
                "same owned tier II becomes solo-scaled 1.80");
        final long soloBefore = buyer.getGold();
        final GameSession.PerkPurchaseResult third = session.tryBuyPerk(buyer.getUuid(), PerkType.ULTIMATE);
        eq(GameSession.PurchaseOutcome.PURCHASED, third.outcome(), "solo tier II -> III");
        eq(50_000L, third.cost(), "solo tier III costs 50K");
        eq(soloBefore - 50_000L, buyer.getGold(), "solo-scaled price is deducted");
        eq(3, buyer.getUltimatePerkTier(), "tier III owned");

        eq(GameSession.PurchaseOutcome.PURCHASED,
                session.tryBuyPerk(buyer.getUuid(), PerkType.ULTIMATE).outcome(), "tier III -> IV");
        eq(GameSession.PurchaseOutcome.PURCHASED,
                session.tryBuyPerk(buyer.getUuid(), PerkType.ULTIMATE).outcome(), "tier IV -> V");
        eq(5, buyer.getUltimatePerkTier(), "tier V owned");
        final long maxGold = buyer.getGold();
        final GameSession.PerkPurchaseResult capped = session.tryBuyPerk(buyer.getUuid(), PerkType.ULTIMATE);
        eq(GameSession.PurchaseOutcome.MAX_TIER, capped.outcome(), "tier V cannot be bought again");
        eq(maxGold, buyer.getGold(), "maxed tier charges no gold");
        eq(1, buyer.getPerks().size(), "maxed ULTIMATE still occupies exactly one perk slot");
        close(3.0, session.getOutgoingDamageMultiplier(buyer.getUuid()), "solo tier V is 3.0x");
        close(1.5, CombatRules.playerDamageMultiplier(4, buyer.getUltimatePerkTier()),
                "same tier V at four players is 1.5x");
    }

    private static void testDeathAndReplacement() {
        final GamePlayer p = player(93_001L, "Kept");
        check(p.grantPerk(PerkType.ULTIMATE), "grant ULTIMATE I");
        check(p.grantPerk(PerkType.ULTIMATE), "upgrade ULTIMATE II");
        check(p.grantPerk(PerkType.SPEED), "grant Speed beside ULTIMATE");
        check(p.grantPerk(PerkType.EXTRA_HEALTH), "grant Extra Health beside ULTIMATE");
        eq(3, p.getPerks().size(), "three distinct perks occupy the full 3-slot cap");
        check(p.markDowned(), "mark downed");
        eq(2, p.getUltimatePerkTier(), "downed keeps ULTIMATE tier");
        check(p.markDead(), "mark dead (bleed-out)");
        check(p.hasPerk(PerkType.ULTIMATE) && p.getUltimatePerkTier() == 2,
                "DEAD keeps ULTIMATE PERK and its tier");
        check(!p.hasPerk(PerkType.SPEED) && !p.hasPerk(PerkType.EXTRA_HEALTH),
                "DEAD still wipes ordinary perks and Extra Health");
        eq(0, p.getExtraHealthTier(), "DEAD resets Extra Health tiers");
        check(!p.clearPerksOnDeath(), "no further death wipe when only ULTIMATE remains");
        eq(2, p.getUltimatePerkTier(), "repeated death wipe leaves ULTIMATE untouched");
        p.markQuit();
        check(p.isQuit() && p.hasPerk(PerkType.ULTIMATE) && p.getUltimatePerkTier() == 2,
                "quitting the active game keeps ULTIMATE like weapons and skills");
        p.markRejoinedDead();
        check(p.hasPerk(PerkType.ULTIMATE) && p.getUltimatePerkTier() == 2,
                "the rejoin-dead placeholder keeps ULTIMATE");
        check(p.reviveAtRoundStart() && p.getUltimatePerkTier() == 2,
                "next-round revival leaves the retained ULTIMATE tier intact");
        check(p.clearPerks(), "explicit full clear removes all perks");
        eq(0, p.getUltimatePerkTier(), "explicit full clear resets ULTIMATE to tier 0");

        // A new game creates fresh GamePlayer state for each participant, so the
        // previous game's tier must not carry over merely because the UUID/name
        // are the same. (Within a game, rejoin uses the existing GamePlayer;
        // across games GameManager constructs a new GamePlayer.)
        final GamePlayer oldGamePlayer = player(94_001L, "FreshNextGame");
        check(oldGamePlayer.grantPerk(PerkType.ULTIMATE)
                        && oldGamePlayer.grantPerk(PerkType.ULTIMATE),
                "setup previous game ULTIMATE II");
        eq(2, oldGamePlayer.getUltimatePerkTier(), "previous game owns tier II");
        final GamePlayer freshNextGame = player(94_001L, "FreshNextGame");
        final GameSession nextGame = new GameSession("aa", List.of(freshNextGame),
                GameplayOptions.ENHANCED);
        eq(0, freshNextGame.getUltimatePerkTier(), "fresh next-game participant owns no ULTIMATE");
        close(1.0, nextGame.getOutgoingDamageMultiplier(freshNextGame.getUuid()),
                "next game starts with no ULTIMATE damage bonus");
        close(1.0, CombatRules.playerDamageMultiplier(4, freshNextGame.getUltimatePerkTier()),
                "next-game base multiplier is neutral before any new purchase");

        final GamePlayer full = player(93_002L, "FullRevive");
        check(full.grantPerk(PerkType.ULTIMATE) && full.grantPerk(PerkType.ULTIMATE)
                        && full.grantPerk(PerkType.QUICK_FIRE),
                "setup full-revive victim: ULTIMATE II + Quick Fire");
        check(full.markDowned(), "victim downed");
        final GamePlayer payer = player(93_003L, "Payer");
        payer.addGold(2_000L);
        final GameSession session = new GameSession("aa", List.of(full, payer),
                GameplayOptions.ENHANCED);
        check(session.markRunning(), "session running for Full Revive");
        final GameSession.TeamServiceResult revived = session.tryUseTeamService(
                payer.getUuid(), TeamService.FULL_REVIVE);
        eq(GameSession.TeamServiceOutcome.SUCCESS, revived.outcome(), "Team Full Revive succeeds");
        check(!full.isDowned() && full.hasPerk(PerkType.ULTIMATE) && full.getUltimatePerkTier() == 2,
                "Team Full Revive keeps ULTIMATE II");
        check(!full.hasPerk(PerkType.QUICK_FIRE), "Team Full Revive clears ordinary perks");

        final GamePlayer replace = player(93_004L, "Replace");
        check(replace.grantPerk(PerkType.ULTIMATE) && replace.grantPerk(PerkType.ULTIMATE)
                        && replace.grantPerk(PerkType.SPEED) && replace.grantPerk(PerkType.QUICK_FIRE),
                "setup three-perk full set containing ULTIMATE II");
        check(replace.replacePerk(PerkType.ULTIMATE, PerkType.QUICK_REVIVE),
                "replace ULTIMATE at full set");
        check(!replace.hasPerk(PerkType.ULTIMATE) && replace.getUltimatePerkTier() == 0,
                "replacing ULTIMATE clears the whole tier ladder");
        check(replace.replacePerk(PerkType.SPEED, PerkType.ULTIMATE),
                "replace Speed with a fresh ULTIMATE");
        eq(1, replace.getUltimatePerkTier(), "a replacement ULTIMATE starts again at tier I");
    }

    public static void main(final String[] args) {
        testTables();
        testDamageStack();
        testPurchaseUnlockAndScaling();
        testDeathAndReplacement();
        System.out.println("ULTIMATE_PERK_SELFTEST_PASS=" + passed);
    }
}
