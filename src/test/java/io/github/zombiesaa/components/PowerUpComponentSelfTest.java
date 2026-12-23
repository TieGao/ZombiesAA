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

/**
 * Split from {@code M4ComponentSelfTest} during the 2026-12-21 src cleanup;
 * same assertions, same PASS accounting.
 */
public final class PowerUpComponentSelfTest {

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
     * task-41: pickup feedback table (per-type sound + bilingual title).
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
        eq(250L, PowerUpPickupFeedback.TITLE_FADE_IN_MILLIS, "title fade-in 250ms");
        eq(4_000L, PowerUpPickupFeedback.TITLE_STAY_MILLIS, "title stay 4000ms (4s)");
        eq(250L, PowerUpPickupFeedback.TITLE_FADE_OUT_MILLIS, "title fade-out 250ms");

        // 2026-12-23: text is the power-up's name itself, no "Picked up"/"捡到了" prefix;
        // PowerUpService renders it in the subtitle slot (locked by PowerUpWiringSelfTest).
        eq("瞬间击杀", PowerUpPickupFeedback.title(PowerUpType.INSTA_KILL, TextLang.ZH),
                "insta kill title zh");
        eq("Insta Kill", PowerUpPickupFeedback.title(PowerUpType.INSTA_KILL, TextLang.EN),
                "insta kill title en");
        eq("额外金钱", PowerUpPickupFeedback.title(PowerUpType.BONUS_GOLD, TextLang.ZH),
                "bonus gold title zh");
        eq("购物狂潮", PowerUpPickupFeedback.title(PowerUpType.SHOPPING_SPREE, TextLang.ZH),
                "shopping spree title zh");
        eq("", PowerUpPickupFeedback.title(null, TextLang.EN), "null power-up has no title");

        // Theme colours used by the pickup title / drop label.
        eq('c', PowerUpType.INSTA_KILL.themedColorCode(), "insta kill theme colour red");
        eq('9', PowerUpType.MAX_AMMO.themedColorCode(), "max ammo theme colour blue");
        eq('6', PowerUpType.DOUBLE_GOLD.themedColorCode(), "double gold theme colour gold");
        eq('5', PowerUpType.SHOPPING_SPREE.themedColorCode(), "shopping spree theme colour dark purple");
        eq('9', PowerUpType.CARPENTER.themedColorCode(), "carpenter theme colour blue");
        eq('6', PowerUpType.BONUS_GOLD.themedColorCode(), "bonus gold theme colour gold");
    }

    public static void main(final String[] args) throws Exception {
        testPowerUps();
        testPowerUpSchedule();
        testPowerUpPickupFeedback();
        System.out.println("POWERUP_COMPONENT_SELFTEST_PASS=" + passed);
    }
}
