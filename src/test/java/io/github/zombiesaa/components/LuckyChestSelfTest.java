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
public final class LuckyChestSelfTest {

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
                "id", "t", "kind", "de", "world", "w", "spawn", Map.of("x", 0, "y", 64, "z", 0),
                "rounds", List.of(Map.of("round", 1, "zombies", Map.of("alien", 1))),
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

    public static void main(final String[] args) throws Exception {
        testLuckyChest();
        testUnlimitedLuckyChest();
        testLuckyChestClaimRules();
        testLuckyChestFamilyRefill();
        testLuckyChestRollTiming();
        testLuckyChestRollExhibit();
        System.out.println("LUCKY_CHEST_SELFTEST_PASS=" + passed);
    }
}
