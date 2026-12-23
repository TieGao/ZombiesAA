package io.github.zombiesaa.zombie;

import io.github.zombiesaa.map.MapDefinition;
import io.github.zombiesaa.map.MapLoader;
import io.github.zombiesaa.map.RoundDefinition;
import io.github.zombiesaa.map.WaveDefinition;
import io.github.zombiesaa.zombie.CubeSplitRules;
import io.github.zombiesaa.zombie.CubeSpawnSafety;
import io.github.zombiesaa.zombie.DamageReductionRules;
import io.github.zombiesaa.zombie.EndgameRules;
import io.github.zombiesaa.zombie.ElderGuardianWarningSequence;
import io.github.zombiesaa.zombie.FireballRules;
import io.github.zombiesaa.zombie.GiantWarningSequence;
import io.github.zombiesaa.zombie.HeavyMobRules;
import io.github.zombiesaa.zombie.InstaKillRules;
import io.github.zombiesaa.zombie.RainbowArmorPalette;
import io.github.zombiesaa.zombie.RangedVolleyRules;
import io.github.zombiesaa.zombie.SpecialMobRules;
import io.github.zombiesaa.zombie.SpaceBlasterRules;
import io.github.zombiesaa.zombie.StrengthRules;
import io.github.zombiesaa.zombie.UfoDropRules;
import io.github.zombiesaa.zombie.UfoVisualRules;
import io.github.zombiesaa.zombie.ZombieRoundStats;
import io.github.zombiesaa.zombie.ZombieKind;
import io.github.zombiesaa.weapon.WeaponState;
import io.github.zombiesaa.weapon.WeaponType;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.EnumMap;
import java.util.EnumSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;
import io.github.zombiesaa.game.*;

/**
 * Split from {@code M5RoundSelfTest} during the 2026-12-21 src cleanup;
 * same assertions, same PASS accounting.
 */
public final class CubeRulesSelfTest {

    private static int passed = 0;

    private static void check(final boolean ok, final String name) {
        if (!ok) {
            throw new AssertionError("FAIL: " + name);
        }
        passed++;
    }

    private static void eq(final Object expected, final Object actual, final String name) {
        // Number-aware equality so int/long/Integer literals and double stats
        // can all be compared with one overload without Java overload ambiguity.
        final boolean ok;
        if (expected instanceof Number a && actual instanceof Number b) {
            ok = (expected instanceof Double || expected instanceof Float || actual instanceof Double
                    || actual instanceof Float)
                    ? Double.compare(a.doubleValue(), b.doubleValue()) == 0
                    : a.longValue() == b.longValue();
        } else {
            ok = Objects.equals(expected, actual);
        }
        if (!ok) {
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

    private static MapDefinition loadBundled() throws Exception {
        final Path aa = Path.of("plugin", "src", "main", "resources", "maps", "aa.yml");
        check(Files.exists(aa), "bundled aa.yml exists for M5 test: " + aa.toAbsolutePath());
        try (var in = Files.newInputStream(aa)) {
            return MapLoader.load(in);
        }
    }

    private static void testCubeSplitRules() {
        // ---- 7-stage Mega Blob / Mega Magma split chain (user live data 18:2x) ----
        eq(23, CubeSplitRules.KING_SIZE, "Mega king NBT Size 23");
        eq(0, CubeSplitRules.TERMINAL_SIZE, "terminal stage NBT Size 0");
        eq(7, CubeSplitRules.SPLIT_CHAIN_SIZES.length, "7 split stages");
        eq(23, CubeSplitRules.SPLIT_CHAIN_SIZES[0], "stage 1 size 23");
        eq(15, CubeSplitRules.SPLIT_CHAIN_SIZES[1], "stage 2 size 15");
        eq(11, CubeSplitRules.SPLIT_CHAIN_SIZES[2], "stage 3 size 11");
        eq(7, CubeSplitRules.SPLIT_CHAIN_SIZES[3], "stage 4 size 7");
        eq(3, CubeSplitRules.SPLIT_CHAIN_SIZES[4], "stage 5 size 3");
        eq(1, CubeSplitRules.SPLIT_CHAIN_SIZES[5], "stage 6 size 1");
        eq(0, CubeSplitRules.SPLIT_CHAIN_SIZES[6], "stage 7 size 0");
        eq(15, CubeSplitRules.nextSplitSize(23), "23 -> 15");
        eq(11, CubeSplitRules.nextSplitSize(15), "15 -> 11");
        eq(7, CubeSplitRules.nextSplitSize(11), "11 -> 7");
        eq(3, CubeSplitRules.nextSplitSize(7), "7 -> 3");
        eq(1, CubeSplitRules.nextSplitSize(3), "3 -> 1");
        eq(0, CubeSplitRules.nextSplitSize(1), "1 -> 0");
        eq(-1, CubeSplitRules.nextSplitSize(0), "0 is terminal");
        eq(-1, CubeSplitRules.nextSplitSize(4), "4 is not on the 7-stage chain");
        check(CubeSplitRules.splits(23), "stage 1 splits");
        check(CubeSplitRules.splits(1), "stage 6 (size 1) splits into size 0");
        check(!CubeSplitRules.splits(0), "stage 7 (size 0) does not split");
        // 2026-12-21 21:5x server-safety cap: the raw 2-4 tree is 1093 cubes on
        // average (worst case 5461) from one king; the cap keeps a single boss
        // fight bounded so it can never look like an endless multiplication.
        check(CubeSplitRules.MAX_LIVE_CHAIN_CUBES > 0,
                "chain live cap is positive");
        check(CubeSplitRules.MAX_LIVE_CHAIN_CUBES <= 200,
                "chain live cap bounds one boss fight (<= 200 cubes)");
        check(CubeSplitRules.MAX_LIVE_CHAIN_CUBES < 1093,
                "chain live cap is below the average full 2-4 tree (1093)");
        // 2026-12-21 22:2x user: "岩浆怪 史莱姆分裂仍未修复 ... 还在有丝分裂": the
        // vanilla 2-4 roll made one R35 king produce 7125 tracked deaths (log
        // 22:20:42-22:34:58). The runtime now spawns a fixed 2 children per
        // death (remake tuning) and each king has a hard lineage budget equal
        // to the complete binary 7-stage chain's descendants (2+4+8+16+32+64).
        eq(2, CubeSplitRules.CHILDREN_PER_SPLIT,
                "chain spawns exactly 2 children per death (remake tuning)");
        int fullBinaryDescendants = 0;
        for (int stage = 1; stage < CubeSplitRules.SPLIT_CHAIN_SIZES.length; stage++) {
            fullBinaryDescendants += (1 << stage); // 2, 4, 8, 16, 32, 64
        }
        eq(126, fullBinaryDescendants, "binary 7-stage chain descendants = 2+4+8+16+32+64");
        eq(fullBinaryDescendants, CubeSplitRules.MAX_CHAIN_DESCENDANTS,
                "lineage budget equals the full binary chain so a king can finish at Size 0");
        check(1 + CubeSplitRules.MAX_CHAIN_DESCENDANTS <= 200,
                "one king's whole lineage stays bounded (king + <=126 descendants)");
        check(CubeSplitRules.MAX_LIVE_CHAIN_CUBES <= 24,
                "live chain population is kept small enough to move smoothly");
        eq(900.0, CubeSplitRules.splitHealth(23), "stage 1 hp 900");
        eq(324.0, CubeSplitRules.splitHealth(15), "stage 2 hp 324");
        eq(144.0, CubeSplitRules.splitHealth(11), "stage 3 hp 144");
        eq(64.0, CubeSplitRules.splitHealth(7), "stage 4 hp 64 (8^2)");
        eq(16.0, CubeSplitRules.splitHealth(3), "stage 5 hp 16 (4^2)");
        eq(4.0, CubeSplitRules.splitHealth(1), "stage 6 hp 4 (2^2)");
        eq(1.0, CubeSplitRules.splitHealth(0), "stage 7 hp 1 (1^2)");
        eq(90.0, CubeSplitRules.megaMagmaArmor(23), "Mega Magma stage-1 armour 90");
        eq(48.0, CubeSplitRules.megaMagmaArmor(15), "stage-2 armour (15+1)*3 = 48");
        eq(3.0, CubeSplitRules.megaMagmaArmor(0), "stage-7 armour (0+1)*3 = 3");
        // ---- task-40 authority: the complete 7-stage tables (size / HP / armor).
        // Armor 90 / 48 / 36 / 24 / 12 / 6 / 3: stage 1 is the extra 90; every
        // smaller stage is (Size+1)*3 (old 54 retired). GameManager.
        // applySessionArmorRules feeds megaMagmaArmor(size) into the flat 1.8
        // layer, so assert the resulting 6-damage numbers for every stage too.
        final double[] stageArmor = {90.0, 48.0, 36.0, 24.0, 12.0, 6.0, 3.0};
        final double[] stageSixDamage = {1.2, 1.2, 1.2, 1.2, 3.12, 4.56, 5.28};
        eq(7L, (long) CubeSplitRules.SPLIT_CHAIN_MEGA_MAGMA_ARMOR.length,
                "Mega Magma armor table has one row per stage");
        for (int stage = 0; stage < CubeSplitRules.SPLIT_CHAIN_SIZES.length; stage++) {
            final int size = CubeSplitRules.SPLIT_CHAIN_SIZES[stage];
            eq(stage, CubeSplitRules.chainStageIndex(size), "chainStageIndex(" + size + ") = stage " + (stage + 1));
            eq(stageArmor[stage], CubeSplitRules.SPLIT_CHAIN_MEGA_MAGMA_ARMOR[stage],
                    "Mega Magma armor table row " + (stage + 1));
            eq(stageArmor[stage], CubeSplitRules.megaMagmaArmor(size),
                    "Mega Magma stage " + (stage + 1) + " (size " + size + ") armor " + stageArmor[stage]);
            if (stage > 0) {
                eq((size + 1) * 3.0, CubeSplitRules.megaMagmaArmor(size),
                        "non-king stage " + (stage + 1) + " armor is (size+1)*3");
            }
            eq(stageArmor[stage], DamageReductionRules.megaMagmaArmor(size),
                    "DamageReductionRules delegates stage " + (stage + 1) + " armor");
            final double factor = Math.min(20.0, stageArmor[stage]) / 25.0;
            check(Math.abs(factor - DamageReductionRules.armorReductionFactor(stageArmor[stage], 6.0, 0.0)) < 1e-9,
                    "stage " + (stage + 1) + " flat 1.8 armor factor");
            check(Math.abs(stageSixDamage[stage] - DamageReductionRules.applyArmor(stageArmor[stage], 6.0, 0.0)) < 1e-9,
                    "stage " + (stage + 1) + " 6 damage after armor");
            check(Math.abs(DamageReductionRules.applyArmorWithBypass(stageArmor[stage], 9.0, 0.0, 9.0) - 9.0) < 1e-9,
                    "stage " + (stage + 1) + " critical 9 ignores the Mega Magma layer");
        }
        eq(-1, CubeSplitRules.chainStageIndex(24), "size 24 is not a chain stage");
        eq(-1, CubeSplitRules.chainStageIndex(4), "size 4 is not a chain stage");
        eq(-1, CubeSplitRules.chainStageIndex(-1), "negative size is not a chain stage");
        eq(90.0, CubeSplitRules.megaMagmaArmor(30), "any size >= 23 keeps the king's 90 armor");
        eq(57.0, CubeSplitRules.megaMagmaArmor(18), "non-chain size 18 keeps the (18+1)*3 = 57 formula");
        eq(3.0, CubeSplitRules.megaMagmaArmor(-5), "negative size clamps to 3 armor");
        // Walk every adjacent pair of the chain exactly once (stage 1..6 -> next),
        // and confirm the next stage's HP row is what a child gets. Non-chain
        // ("越过一级/跳级") sizes and terminal Size 0 never split.
        for (int stage = 0; stage < CubeSplitRules.SPLIT_CHAIN_SIZES.length - 1; stage++) {
            final int size = CubeSplitRules.SPLIT_CHAIN_SIZES[stage];
            final int next = CubeSplitRules.SPLIT_CHAIN_SIZES[stage + 1];
            eq(next, CubeSplitRules.nextSplitSize(size), "chain walk " + size + " -> " + next);
            check(CubeSplitRules.splits(size) && CubeSplitRules.isChainSize(size),
                    "chain stage " + size + " splits");
            eq(CubeSplitRules.SPLIT_CHAIN_HEALTH[stage + 1], CubeSplitRules.splitHealth(next),
                    "child HP after size " + size + " is the next stage row");
        }
        final int[] offChainSizes = {24, 22, 16, 14, 12, 10, 8, 6, 4, 2, -1};
        for (final int off : offChainSizes) {
            eq(-1, CubeSplitRules.nextSplitSize(off), "off-chain size " + off + " has no next stage");
            check(!CubeSplitRules.splits(off), "off-chain size " + off + " never splits");
            check(!CubeSplitRules.isChainSize(off), "off-chain size " + off + " is not a chain stage");
        }
        eq(-1, CubeSplitRules.nextSplitSize(CubeSplitRules.TERMINAL_SIZE),
                "size 0 -> no next stage (final kill spawns nothing)");
        check(!CubeSplitRules.splits(CubeSplitRules.TERMINAL_SIZE),
                "terminal Size 0 is never split again");
        // Paper 26.2 AbstractCubeMob#getSize() is the internal size (NBT Size + 1,
        // min 1); the split rules are expressed in NBT Size. The old runtime fed
        // the raw API value into nextSplitSize, so NBT Size 0 (API 1) mapped to
        // stage 6 and kept spawning API-size-1 copies of itself.
        eq(1, CubeSplitRules.MIN_API_SIZE, "Paper 26.2 API cube size minimum is 1");
        eq(127, CubeSplitRules.MAX_API_SIZE, "Paper 26.2 API cube size maximum is 127");
        eq(0, CubeSplitRules.nbtSize(1), "API size 1 is NBT Size 0");
        eq(23, CubeSplitRules.nbtSize(24), "API size 24 is NBT Size 23 (mega king)");
        eq(1, CubeSplitRules.apiSize(0), "NBT Size 0 maps to API size 1");
        eq(24, CubeSplitRules.apiSize(23), "NBT Size 23 maps to API size 24");
        eq(10, CubeSplitRules.apiSize(9), "NBT Size 9 maps to API size 10");
        eq(1, CubeSplitRules.apiSize(-5), "negative NBT Size clamps to API size 1");
        eq(127, CubeSplitRules.apiSize(126), "NBT Size 126 maps to API size 127");
        eq(127, CubeSplitRules.apiSize(127), "API size above 127 clamps to 127");
        eq(0, CubeSplitRules.nbtSize(0), "API size below 1 clamps to NBT Size 0");
        for (final int chainSize : CubeSplitRules.SPLIT_CHAIN_SIZES) {
            final int apiSize = CubeSplitRules.apiSize(chainSize);
            eq(chainSize, CubeSplitRules.nbtSize(apiSize),
                    "NBT/API round trip keeps chain Size " + chainSize);
        }
        eq(0, CubeSplitRules.nextSplitSize(CubeSplitRules.nbtSize(CubeSplitRules.apiSize(1))),
                "API size 2 (NBT Size 1) splits to NBT Size 0");
        eq(-1, CubeSplitRules.nextSplitSize(CubeSplitRules.nbtSize(CubeSplitRules.apiSize(0))),
                "API size 1 (NBT Size 0) is terminal after conversion");
        check(!CubeSplitRules.splits(CubeSplitRules.nbtSize(CubeSplitRules.apiSize(0))),
                "raw API getSize()==1 (NBT Size 0) must never split");
        eq(1.0, CubeSplitRules.splitHealth(CubeSplitRules.TERMINAL_SIZE), "terminal Size 0 HP is 1");
        eq(25.0, CubeSplitRules.splitHealth(4), "off-chain splitHealth fallback (4+1)^2 = 25");
        // 16:0x correction: ONLY the cube kings split; their children are ordinary
        // blobs, and small blob / magma_blob do NOT split — they spawn tiny and grow.
        check(CubeSplitRules.splitsOnDeath(ZombieKind.MEGA_BLOB), "Mega Blob (slime king) splits on death");
        check(CubeSplitRules.splitsOnDeath(ZombieKind.MEGA_MAGMA), "Mega Magma (magma king) splits on death");
        check(!CubeSplitRules.splitsOnDeath(ZombieKind.BLOB), "small blob does NOT split on death");
        check(!CubeSplitRules.splitsOnDeath(ZombieKind.MAGMA_BLOB), "magma_blob does NOT split on death");
        check(!CubeSplitRules.splitsOnDeath(ZombieKind.ALIEN), "Alien does not split");
        check(!CubeSplitRules.splitsOnDeath(ZombieKind.EARTHWORM), "Earthworm does not split");
        eq(ZombieKind.BLOB, CubeSplitRules.splitChildKind(ZombieKind.MEGA_BLOB),
                "Mega Blob children are blob family");
        eq(ZombieKind.MAGMA_BLOB, CubeSplitRules.splitChildKind(ZombieKind.MEGA_MAGMA),
                "Mega Magma children are magma family");
        eq(null, CubeSplitRules.splitChildKind(ZombieKind.BLOB), "blob has no split-child kind");
        eq(null, CubeSplitRules.splitChildKind(ZombieKind.MAGMA_BLOB), "magma_blob has no split-child kind");
        // Task-37 growth authority: blob + magma_blob spawn at NBT Size 0 and
        // climb one size per stage in ~25 s; Slime caps at Size 8, Magma at 9.
        check(CubeSplitRules.grows(ZombieKind.BLOB), "blob grows");
        check(CubeSplitRules.grows(ZombieKind.MAGMA_BLOB), "magma_blob grows");
        check(!CubeSplitRules.grows(ZombieKind.MEGA_BLOB), "Mega Blob king does not grow");
        check(!CubeSplitRules.grows(ZombieKind.MEGA_MAGMA), "Mega Magma king does not grow");
        check(!CubeSplitRules.grows(ZombieKind.ALIEN), "Alien does not grow");
        eq(0, CubeSplitRules.INITIAL_GROWTH_SIZE, "growing blobs spawn at NBT Size 0 (task-37)");
        eq(8, CubeSplitRules.BLOB_FULL_SIZE, "Slime Blob cap Size 8");
        eq(9, CubeSplitRules.MAGMA_BLOB_FULL_SIZE, "Magma Blob cap Size 9 (distinct from Slime 8)");
        eq(8, CubeSplitRules.maxGrowthSize(ZombieKind.BLOB), "maxGrowthSize(blob) = 8");
        eq(9, CubeSplitRules.maxGrowthSize(ZombieKind.MAGMA_BLOB), "maxGrowthSize(magma_blob) = 9");
        eq(9, CubeSplitRules.FULL_SIZE, "legacy FULL_SIZE remains the larger Magma cap 9");
        eq(9, CubeSplitRules.BLOB_GROWTH_SIZES.length, "Slime stages Size 0..8 = 9 stages");
        eq(10, CubeSplitRules.MAGMA_BLOB_GROWTH_SIZES.length, "Magma stages Size 0..9 = 10 stages");
        check(CubeSplitRules.isGrowthSize(ZombieKind.BLOB, 0)
                        && CubeSplitRules.isGrowthSize(ZombieKind.BLOB, 8),
                "Slime stages include Size 0 and Size 8");
        check(!CubeSplitRules.isGrowthSize(ZombieKind.BLOB, 9), "Size 9 is outside Slime cap 8");
        check(CubeSplitRules.isGrowthSize(ZombieKind.MAGMA_BLOB, 9), "Magma stages include Size 9");
        check(!CubeSplitRules.isGrowthSize(ZombieKind.MAGMA_BLOB, 10), "Size 10 is outside Magma cap 9");
        for (int s = 0; s < CubeSplitRules.BLOB_FULL_SIZE; s++) {
            eq(s + 1, CubeSplitRules.nextGrowthSize(ZombieKind.BLOB, s), "Slime stage " + s + " -> " + (s + 1));
        }
        eq(-1, CubeSplitRules.nextGrowthSize(ZombieKind.BLOB, CubeSplitRules.BLOB_FULL_SIZE),
                "Slime stops growing at Size 8");
        for (int s = 0; s < CubeSplitRules.MAGMA_BLOB_FULL_SIZE; s++) {
            eq(s + 1, CubeSplitRules.nextGrowthSize(ZombieKind.MAGMA_BLOB, s),
                    "Magma stage " + s + " -> " + (s + 1));
        }
        eq(-1, CubeSplitRules.nextGrowthSize(ZombieKind.MAGMA_BLOB, CubeSplitRules.MAGMA_BLOB_FULL_SIZE),
                "Magma stops growing at Size 9");
        eq(25_000L, CubeSplitRules.GROW_TOTAL_MILLIS, "growth window ~25 s = 25,000 ms");
        long slimeGrowthTotal = 0L;
        for (int s = 0; s < CubeSplitRules.BLOB_FULL_SIZE; s++) {
            final long delay = CubeSplitRules.growthDelayMillis(ZombieKind.BLOB, s);
            check(delay > 0L, "Slime step " + s + " growth delay positive");
            slimeGrowthTotal += delay;
        }
        eq(25_000L, slimeGrowthTotal, "Slime growth delays sum to 25 s");
        long magmaGrowthTotal = 0L;
        for (int s = 0; s < CubeSplitRules.MAGMA_BLOB_FULL_SIZE; s++) {
            final long delay = CubeSplitRules.growthDelayMillis(ZombieKind.MAGMA_BLOB, s);
            check(delay > 0L, "Magma step " + s + " growth delay positive");
            magmaGrowthTotal += delay;
        }
        eq(25_000L, magmaGrowthTotal, "Magma growth delays sum to 25 s");
        eq(0L, CubeSplitRules.growthDelayMillis(ZombieKind.BLOB, CubeSplitRules.BLOB_FULL_SIZE),
                "no growth delay after Slime cap 8");
        eq(0L, CubeSplitRules.growthDelayMillis(ZombieKind.MAGMA_BLOB, CubeSplitRules.MAGMA_BLOB_FULL_SIZE),
                "no growth delay after Magma cap 9");
        eq(150.0, ZombieKind.BLOB.maxHealth(), "Slime Blob full HP default 150 (xAlign R47; task-37)");
        eq(250.0, ZombieKind.MAGMA_BLOB.maxHealth(), "Magma Blob full HP default 250 (xAlign R47; task-37)");
        eq(0.30, ZombieKind.BLOB.movementSpeed(), "Slime Blob default speed 0.30 (full stage)");
        eq(0.30, ZombieKind.MAGMA_BLOB.movementSpeed(), "Magma Blob default speed 0.30 (full stage)");
        eq(0.0, ZombieKind.BLOB.attackDamage(), "Slime Blob Attack Power 0.0 (xAlign; manual melee keeps 2.0)");
        eq(0.0, ZombieKind.MAGMA_BLOB.attackDamage(), "Magma Blob Attack Power 0.0 (xAlign; manual melee keeps 3.0)");
        eq(2.0, CubeSplitRules.meleeAttackDamage(ZombieKind.BLOB), "Slime Blob manual melee 2.0 [remake]");
        eq(3.0, CubeSplitRules.meleeAttackDamage(ZombieKind.MAGMA_BLOB), "Magma Blob manual melee 3.0 [remake]");
        eq(0.0, CubeSplitRules.meleeAttackDamage(ZombieKind.MEGA_BLOB), "Mega Blob manual melee 0.0 (xAlign attack 0)");
        eq(0.0, CubeSplitRules.meleeAttackDamage(ZombieKind.MEGA_MAGMA), "Mega Magma manual melee 0.0 (xAlign attack 0)");
        // Task-37 stage stats: HP/base anchors, defense, and strictly rising
        // HP / hitbox / speed / melee / knockback at every stage.
        eq(25.0, CubeSplitRules.BLOB_BASE_HEALTH, "Slime Blob base HP 25 at Size 0 [remake]");
        eq(150.0, CubeSplitRules.BLOB_FULL_HEALTH, "Slime Blob full HP 150 at Size 8 (xAlign R47)");
        eq(50.0, CubeSplitRules.MAGMA_BLOB_BASE_HEALTH, "Magma Blob base HP 50 at Size 0 (R26+ authority)");
        eq(250.0, CubeSplitRules.MAGMA_BLOB_FULL_HEALTH, "Magma Blob full HP 250 at Size 9 (xAlign R47)");
        eq(25.0, CubeSplitRules.growthHealth(ZombieKind.BLOB, 0), "Slime Size 0 HP 25");
        eq(150.0, CubeSplitRules.growthHealth(ZombieKind.BLOB, 8), "Slime Size 8 HP 150");
        eq(50.0, CubeSplitRules.growthHealth(ZombieKind.MAGMA_BLOB, 0), "Magma Size 0 HP 50");
        eq(250.0, CubeSplitRules.growthHealth(ZombieKind.MAGMA_BLOB, 9), "Magma Size 9 HP 250");
        eq(90.0, CubeSplitRules.healthAfterGrowth(50.0, 100.0, 140.0),
                "growth keeps missing HP: 50/100 + 40 max -> 90/140");
        eq(140.0, CubeSplitRules.healthAfterGrowth(100.0, 100.0, 140.0),
                "growth caps at the new max");
        eq(10.0, CubeSplitRules.healthAfterGrowth(10.0, 100.0, 80.0),
                "a shrinking max does not heal");
        eq(0.0, CubeSplitRules.healthAfterGrowth(Double.NaN, 100.0, 140.0),
                "non-finite growth health is rejected");
        eq(150.0, CubeSplitRules.growthHealth(ZombieKind.BLOB, 99), "Slime oversize HP clamps to 150");
        eq(250.0, CubeSplitRules.growthHealth(ZombieKind.MAGMA_BLOB, 99), "Magma oversize HP clamps to 250");
        eq(0.0, CubeSplitRules.growthDefensePoints(ZombieKind.BLOB, 0), "Slime Size 0 defense 0");
        eq(0.0, CubeSplitRules.growthDefensePoints(ZombieKind.BLOB, 8), "Slime Size 8 defense 0");
        eq(3.0, CubeSplitRules.growthDefensePoints(ZombieKind.MAGMA_BLOB, 0), "Magma Size 0 defense 3");
        eq(30.0, CubeSplitRules.growthDefensePoints(ZombieKind.MAGMA_BLOB, 9), "Magma Size 9 defense 30");
        eq(15.0, CubeSplitRules.growthDefensePoints(ZombieKind.MAGMA_BLOB, 4), "Magma Size 4 defense 3+3*4=15");
        eq(0.5, CubeSplitRules.growthAttackDamage(ZombieKind.BLOB, 0), "Slime Size 0 melee 0.5 [remake]");
        eq(2.0, CubeSplitRules.growthAttackDamage(ZombieKind.BLOB, 8), "Slime Size 8 melee 2.0");
        eq(0.75, CubeSplitRules.growthAttackDamage(ZombieKind.MAGMA_BLOB, 0), "Magma Size 0 melee 0.75 [remake]");
        eq(3.0, CubeSplitRules.growthAttackDamage(ZombieKind.MAGMA_BLOB, 9), "Magma Size 9 melee 3.0");
        eq(0.15, CubeSplitRules.growthSpeed(ZombieKind.BLOB, 0), "Slime Size 0 speed 0.15 [remake]");
        eq(0.30, CubeSplitRules.growthSpeed(ZombieKind.BLOB, 8), "Slime Size 8 speed 0.30");
        eq(0.15, CubeSplitRules.growthSpeed(ZombieKind.MAGMA_BLOB, 0), "Magma Size 0 speed 0.15 [remake]");
        eq(0.30, CubeSplitRules.growthSpeed(ZombieKind.MAGMA_BLOB, 9), "Magma Size 9 speed 0.30");
        eq(0.10, CubeSplitRules.growthKnockback(ZombieKind.BLOB, 0), "Slime Size 0 knockback 0.10 [remake]");
        eq(0.55, CubeSplitRules.growthKnockback(ZombieKind.BLOB, 8), "Slime Size 8 knockback 0.55");
        eq(0.15, CubeSplitRules.growthKnockback(ZombieKind.MAGMA_BLOB, 0), "Magma Size 0 knockback 0.15 [remake]");
        eq(0.70, CubeSplitRules.growthKnockback(ZombieKind.MAGMA_BLOB, 9), "Magma Size 9 knockback 0.70");
        eq(5, CubeSpawnSafety.edgeBlocks(CubeSplitRules.BLOB_FULL_SIZE), "Slime cap Size 8 hitbox = 5 blocks");
        eq(6, CubeSpawnSafety.edgeBlocks(CubeSplitRules.MAGMA_BLOB_FULL_SIZE), "Magma cap Size 9 hitbox = 6 blocks");
        eq(1, CubeSpawnSafety.edgeBlocks(CubeSplitRules.INITIAL_GROWTH_SIZE), "spawn Size 0 hitbox = 1 block");
        for (final ZombieKind growing : new ZombieKind[] {ZombieKind.BLOB, ZombieKind.MAGMA_BLOB}) {
            final int cap = CubeSplitRules.maxGrowthSize(growing);
            double prevHp = -1.0;
            double prevHitbox = -1.0;
            double prevSpeed = -1.0;
            double prevAttack = -1.0;
            double prevKnockback = -1.0;
            double prevDefense = -1.0;
            for (int s = 0; s <= cap; s++) {
                final double hp = CubeSplitRules.growthHealth(growing, s);
                final double hitbox = CubeSpawnSafety.HITBOX_PER_SIZE * (s + 1);
                final double speed = CubeSplitRules.growthSpeed(growing, s);
                final double attack = CubeSplitRules.growthAttackDamage(growing, s);
                final double knockback = CubeSplitRules.growthKnockback(growing, s);
                final double defense = CubeSplitRules.growthDefensePoints(growing, s);
                check(hp > prevHp, growing.id() + " stage " + s + " HP rises");
                check(hitbox > prevHitbox, growing.id() + " stage " + s + " hitbox rises");
                check(speed > prevSpeed, growing.id() + " stage " + s + " speed rises");
                check(attack > prevAttack, growing.id() + " stage " + s + " melee rises");
                check(knockback > prevKnockback, growing.id() + " stage " + s + " knockback rises");
                if (growing == ZombieKind.BLOB) {
                    eq(0.0, defense, "Slime stage " + s + " defense stays 0");
                } else {
                    check(defense > prevDefense, "Magma stage " + s + " defense rises");
                    eq(3.0 + 3.0 * s, defense, "Magma stage " + s + " defense = 3+3*size");
                }
                prevHp = hp;
                prevHitbox = hitbox;
                prevSpeed = speed;
                prevAttack = attack;
                prevKnockback = knockback;
                prevDefense = defense;
            }
        }
        // Fixed small Magma Cube (Molten summon): 60 HP / defense 6 / fast.
        eq(60.0, CubeSplitRules.MAGMA_CUBE_HEALTH, "fixed Magma Cube HP 60");
        eq(6.0, CubeSplitRules.MAGMA_CUBE_DEFENSE, "fixed Magma Cube defense 6");
        check(CubeSplitRules.MAGMA_CUBE_SPEED > CubeSplitRules.MAGMA_BLOB_FULL_SPEED,
                "fixed Magma Cube is fast (0.42 > full Magma 0.30) [remake]");
        eq(2.0 / 3.0, CubeSplitRules.MAGMA_CUBE_MELEE_DAMAGE, "fixed Magma Cube melee 2/3 [remake]");
        eq(0.45, CubeSplitRules.MAGMA_CUBE_KNOCKBACK, "fixed Magma Cube knockback 0.45 [remake]");
        check(!CubeSplitRules.grows(ZombieKind.MEGA_BLOB) && !CubeSplitRules.grows(ZombieKind.MEGA_MAGMA),
                "Mega kings stay outside the ordinary growth curves");
        // Earthworm: the Worm Zombie death summon kind exists and is not a round kind.
        eq(ZombieKind.EARTHWORM, ZombieKind.byId("earthworm"), "earthworm kind exists");
        check(!CubeSplitRules.grows(ZombieKind.EARTHWORM), "earthworm is not a growing cube");
        // task-39 / lead-confirmed route: R10+ central UFO; wave0 of every
        // R10+ round is a whole-wave ordinary airdrop with the existing wave
        // kinds/counts unchanged; other waves are normal; Sentinel is always
        // UFO-only and never window-spawned.
        eq(10, UfoDropRules.FROM_ROUND, "UFO airdrop starts at R10 (task-39)");
        check(!UfoDropRules.isDropRound(9), "round 9 has no UFO airdrop");
        check(UfoDropRules.isDropRound(10), "round 10 has a UFO airdrop");
        check(UfoDropRules.isDropRound(30), "round 30 has a UFO airdrop");
        check(!UfoDropRules.isDropWave(9, 0), "R9 wave0 is not a UFO drop wave");
        check(UfoDropRules.isDropWave(10, 0), "R10 wave0 is the whole-wave UFO drop");
        check(!UfoDropRules.isDropWave(10, 1), "R10 wave1 is normal");
        check(!UfoDropRules.isDropWave(30, 1), "R30 wave1 is normal");
        check(UfoDropRules.isAirdropKind(ZombieKind.SENTINEL),
                "Sentinel is the always-UFO kind (tofix3: never window-spawned)");
        check(!UfoDropRules.isAirdropKind(ZombieKind.ALIEN), "Alien is not itself an always-airdrop kind");
        check(UfoDropRules.shouldAirdrop(10, 0, ZombieKind.ALIEN),
                "R10 wave0 ordinary Alien is dropped from the UFO");
        check(!UfoDropRules.shouldAirdrop(10, 0, ZombieKind.GIANT_DIAMOND)
                        && UfoDropRules.shouldAirdrop(10, 0, ZombieKind.WORM_ZOMBIE)
                        && !UfoDropRules.shouldAirdrop(10, 0, ZombieKind.BLOB),
                "2026-12-22: Giants/cubes use fixed points; ordinary wave0 mobs still airdrop");
        check(!UfoDropRules.shouldAirdrop(10, 1, ZombieKind.ALIEN)
                        && !UfoDropRules.shouldAirdrop(9, 0, ZombieKind.ALIEN),
                "later waves and R<10 ordinary kinds spawn normally");
        check(!UfoDropRules.shouldAirdrop(18, 0, ZombieKind.GHAST)
                        && !UfoDropRules.shouldAirdrop(25, 0, ZombieKind.MEGA_BLOB)
                        && !UfoDropRules.shouldAirdrop(35, 0, ZombieKind.MEGA_MAGMA)
                        && !UfoDropRules.shouldAirdrop(101, 0, ZombieKind.WORLD_ENDER)
                        && !UfoDropRules.shouldAirdrop(10, 0, ZombieKind.GIANT)
                        && !UfoDropRules.shouldAirdrop(10, 0, ZombieKind.GIANT_IRON)
                        && !UfoDropRules.shouldAirdrop(10, 0, ZombieKind.RAINBOW_GIANT)
                        && !UfoDropRules.shouldAirdrop(10, 0, ZombieKind.MAGMA_BLOB),
                "fixed-spawn kinds keep existing paths (Ghast / Mega / World Ender / Giants / cubes)");
        check(UfoDropRules.shouldAirdrop(10, 0, ZombieKind.SENTINEL)
                        && UfoDropRules.shouldAirdrop(10, 3, ZombieKind.SENTINEL)
                        && UfoDropRules.shouldAirdrop(30, 2, ZombieKind.SENTINEL),
                "Sentinel is airdropped in any wave/round and never window-spawned");
        // Vanilla 2 + rand(3) children: roll 0/1/2 -> 2/3/4.
        eq(2, CubeSplitRules.childCount(0), "roll 0 -> 2 children");
        eq(3, CubeSplitRules.childCount(1), "roll 1 -> 3 children");
        eq(4, CubeSplitRules.childCount(2), "roll 2 -> 4 children");
        expectThrows(IllegalArgumentException.class, () -> CubeSplitRules.childCount(3),
                "roll 3 is out of range");
        expectThrows(IllegalArgumentException.class, () -> CubeSplitRules.childCount(-1),
                "negative roll is out of range");
        // Split-chain health remains separate (splitHealth, unchanged); the
        // legacy scaledAttackDamage helper still serves Mega split children.
        eq(4.0, CubeSplitRules.scaledAttackDamage(8.0, 8, 4), "mega 8 dmg -> size 4 child 4.0");
        eq(2.0, CubeSplitRules.scaledAttackDamage(8.0, 8, 2), "mega 8 dmg -> size 2 child 2.0");
        eq(1.0, CubeSplitRules.scaledAttackDamage(8.0, 8, 1), "mega 8 dmg -> size 1 child 1.0");
        eq(1.0, CubeSplitRules.scaledAttackDamage(2.0, 4, 2), "blob 2 dmg -> size 2 child 1.0");
        eq(0.5, CubeSplitRules.scaledAttackDamage(2.0, 4, 1), "blob 2 dmg -> size 1 child 0.5");
        eq(1.5, CubeSplitRules.scaledAttackDamage(3.0, 4, 2), "magma 3 dmg -> size 2 child 1.5");
        eq(0.0, CubeSplitRules.scaledAttackDamage(3.0, 4, 0), "zero-size child deals 0");
        eq(0.0, CubeSplitRules.scaledAttackDamage(0.0, 4, 2), "zero parent damage stays 0");
        eq(2.0, CubeSplitRules.scaledAttackDamage(2.0, 4, 4), "never above the parent damage");
    }

    private static void testCubeSpawnSafety() {
        // Vanilla-ish cube footprint: ceil(0.51 × (Size + 1)).
        eq(2, CubeSpawnSafety.edgeBlocks(1), "size 1 needs a 2-block edge");
        eq(2, CubeSpawnSafety.edgeBlocks(2), "size 2 needs a 2-block edge");
        eq(3, CubeSpawnSafety.edgeBlocks(4), "size 4 needs a 3-block edge");
        eq(5, CubeSpawnSafety.edgeBlocks(8), "size 8 needs a 5-block edge");
        eq(6, CubeSpawnSafety.edgeBlocks(9), "captured size 9 needs a 6-block edge");
        eq(13, CubeSpawnSafety.edgeBlocks(23), "size 23 needs a 13-block edge");
        eq(1, CubeSpawnSafety.halfWidthBlocks(1), "size 1 half width 1");
        eq(1, CubeSpawnSafety.halfWidthBlocks(4), "size 4 half width 1");
        eq(3, CubeSpawnSafety.halfWidthBlocks(9), "size 9 half width 3");
        eq(6, CubeSpawnSafety.halfWidthBlocks(23), "size 23 half width 6");
        eq(CubeSpawnSafety.edgeBlocks(4), CubeSpawnSafety.heightBlocks(4), "height matches edge for cubes");
        eq(8, CubeSpawnSafety.cellCount(2, 2), "2x2x2 grid = 8 cells");
        eq(27, CubeSpawnSafety.cellCount(3, 3), "3x3x3 grid = 27 cells");
        // Growing 1→2 needs a 2x2x2 clear column; 2→4 needs 3x3x3.
        final boolean[] clear2 = new boolean[CubeSpawnSafety.cellCount(2, 2)];
        for (int i = 0; i < clear2.length; i++) {
            clear2[i] = true;
        }
        check(CubeSpawnSafety.hasRoom(clear2, 2, 2), "clear 2x2x2 column allows size-2 growth");
        final boolean[] blocked2 = clear2.clone();
        blocked2[3] = false;
        check(!CubeSpawnSafety.hasRoom(blocked2, 2, 2), "one blocked cell rejects size-2 growth");
        final boolean[] clear3 = new boolean[CubeSpawnSafety.cellCount(3, 3)];
        for (int i = 0; i < clear3.length; i++) {
            clear3[i] = true;
        }
        check(CubeSpawnSafety.hasRoom(clear3, 3, 3), "clear 3x3x3 column allows size-4 growth");
        check(!CubeSpawnSafety.hasRoom(new boolean[5], 3, 3), "too-short occupancy array is rejected");
        check(!CubeSpawnSafety.hasRoom(null, 2, 2), "null occupancy array is rejected");
        // index() covers unique cells.
        eq(0, CubeSpawnSafety.index(0, 0, 0, 2), "index origin");
        eq(7, CubeSpawnSafety.index(1, 1, 1, 2), "index last cell of 2x2x2");
        // Void fall threshold (arena floor y≈71; the escapee was y=-27).
        check(CubeSpawnSafety.isFallen(-27.0, CubeSpawnSafety.DEFAULT_SAFE_MIN_Y), "y=-27 is fallen");
        check(!CubeSpawnSafety.isFallen(71.0, CubeSpawnSafety.DEFAULT_SAFE_MIN_Y), "y=71 is safe");
        check(!CubeSpawnSafety.isFallen(CubeSpawnSafety.DEFAULT_SAFE_MIN_Y, CubeSpawnSafety.DEFAULT_SAFE_MIN_Y),
                "exactly at the safe floor is safe");
        check(CubeSpawnSafety.isFallen(CubeSpawnSafety.DEFAULT_SAFE_MIN_Y - 0.01, CubeSpawnSafety.DEFAULT_SAFE_MIN_Y),
                "just below the safe floor is fallen");
        eq(50.0, CubeSpawnSafety.DEFAULT_SAFE_MIN_Y, "safe floor is y=50");
        // Bounded growth retries.
        check(CubeSpawnSafety.withinGrowRetryBudget(0), "0 retries still allowed");
        check(CubeSpawnSafety.withinGrowRetryBudget(CubeSpawnSafety.MAX_GROW_RETRIES - 1), "last retry allowed");
        check(!CubeSpawnSafety.withinGrowRetryBudget(CubeSpawnSafety.MAX_GROW_RETRIES), "retry budget exhausted");
        // 2026-12-20 11:0x roof-spawn fix: interior spawns may only move a
        // little vertically and must be under a ceiling, so a blocked window
        // column can no longer climb onto the Park Entrance roof.
        eq(2, CubeSpawnSafety.MAX_RELOCATE_UP_BLOCKS_INTERIOR, "interior spawn lifts at most 2 blocks");
        check(CubeSpawnSafety.CEILING_SCAN_BLOCKS >= 4, "ceiling is scanned over several blocks");
        check(CubeSpawnSafety.withinInteriorBand(71, 71), "same floor is inside the band");
        check(CubeSpawnSafety.withinInteriorBand(71, 72), "one block up is inside the band");
        check(CubeSpawnSafety.withinInteriorBand(71, 73), "two blocks up is inside the band");
        check(!CubeSpawnSafety.withinInteriorBand(71, 74), "three blocks up leaves the interior band (roof)");
        check(CubeSpawnSafety.withinInteriorBand(71, 70), "one block down is allowed");
        check(!CubeSpawnSafety.withinInteriorBand(71, 69), "two blocks down is rejected");
        check(CubeSpawnSafety.hasCeiling(new boolean[] {false, false, true}), "a solid layer above is a ceiling");
        check(!CubeSpawnSafety.hasCeiling(new boolean[] {false, false, false}), "open sky is not a ceiling");
        check(!CubeSpawnSafety.hasCeiling(null), "null ceiling scan is rejected");
    }

    private static void testBundledGhastSpawnPoints() throws Exception {
        final MapDefinition map = loadBundled();
        final var pts = map.ghastSpawnPoints();
        eq(8, pts.size(), "8 fixed ghast ring points");
        final var giants = map.giantSpawnPoints();
        eq(3, giants.size(), "giant fixed points still 3");
        // 2026-12-22 user: Park centre is (0,72,12) (light_gray_carpet, still
        // a valid fixed Giant spawn); the wedged plaza point moved from
        // (10,71,12) to the raised terrace at (8,72,12).
        eq(0.0, giants.get(0).x(), "giant fixed point 0 x = Park Entrance 0");
        eq(71.0, giants.get(0).y(), "giant fixed point 0 y = 71");
        eq(-10.0, giants.get(0).z(), "giant fixed point 0 z = -10");
        eq(8.0, giants.get(1).x(), "giant fixed plaza point x moved from 10 to 8");
        eq(72.0, giants.get(1).y(), "giant fixed plaza point y = 72 (raised terrace floor)");
        eq(12.0, giants.get(1).z(), "giant fixed plaza point z = 12");
        eq(0.0, giants.get(2).x(), "giant fixed Park-centre point x = 0");
        eq(72.0, giants.get(2).y(), "giant fixed Park-centre point y = 72");
        eq(12.0, giants.get(2).z(), "giant fixed Park-centre point z = 12");
        final java.util.Set<String> seen = new java.util.HashSet<>();
        for (final var p : pts) {
            eq(84.0, p.y(), "ghast spawn Y = 84 (ground 72 + giant height)");
            final double dx = p.x() - 0.0;
            final double dz = p.z() - 12.0;
            final double r = Math.hypot(dx, dz);
            check(Math.abs(r - 8.0) < 0.51, "ghast point on the R=8 ring: " + p.x() + "," + p.z() + " r=" + r);
            check(seen.add(p.x() + "/" + p.z()), "ghast points are distinct");
        }
    }

    /**
     * 2026-12-22 user: "完全重写史莱姆和岩浆怪走路系统 应当类似僵尸 在xy移动
     * 不可跳跃 可上一格台阶". Pure policy assertions for the runtime installer.
     * Follow-up: "史莱姆/岩浆怪移动上台阶时会瞬移 而正确的应当为僵尸正常走路那样
     * 走上去" — the step height must be the zombie default (0.6), not 1.0 (which
     * let vanilla collide() snap a full block in one tick), and the step-up hop
     * uses the vanilla zombie jump velocity 0.42.
     */
    private static void testCubeGroundRules() {
        check(CubeGroundRules.isCubeKind(ZombieKind.BLOB), "Slime Blob is a cube walker");
        check(CubeGroundRules.isCubeKind(ZombieKind.MAGMA_BLOB), "Magma Blob is a cube walker");
        check(CubeGroundRules.isCubeKind(ZombieKind.MEGA_BLOB), "Mega Blob is a cube body");
        check(CubeGroundRules.isCubeKind(ZombieKind.MEGA_MAGMA), "Mega Magma is a cube walker");
        check(!CubeGroundRules.isCubeKind(ZombieKind.ALIEN), "ordinary zombie is not a cube");
        check(!CubeGroundRules.isCubeKind(ZombieKind.GIANT), "Giant is not a cube");
        eq(CubeGroundRules.STEP_HEIGHT, 0.6, "cube step height equals the vanilla zombie default 0.6");
        check(CubeGroundRules.STEP_HEIGHT < 1.0,
                "one-block ledge is above the auto-step height: no one-tick snap, zombie-style hop instead");
        eq(CubeGroundRules.STEP_UP_JUMP_POWER, 0.42, "step-up hop uses the vanilla zombie jump velocity 0.42");
        eq(CubeGroundRules.PATH_SPEED_MODIFIER, 1.0, "path speed modifier is the ordinary 1.0");
        eq(CubeGroundRules.PATH_REFRESH_MILLIS, 500L, "cube path refresh matches the zombie 500 ms lane");
        check(CubeGroundRules.walksLikeZombie(ZombieKind.BLOB), "Slime Blob walks like a zombie");
        check(CubeGroundRules.walksLikeZombie(ZombieKind.MAGMA_BLOB), "Magma Blob walks like a zombie");
        check(CubeGroundRules.walksLikeZombie(ZombieKind.MEGA_MAGMA), "Mega Magma walks like a zombie");
        check(!CubeGroundRules.walksLikeZombie(ZombieKind.MEGA_BLOB), "Mega Blob stays stationary");
        check(!CubeGroundRules.walksLikeZombie(ZombieKind.ALIEN), "non-cube never uses the cube lane");
    }

    public static void main(final String[] args) throws Exception {
        testCubeSplitRules();
        testCubeSpawnSafety();
        testBundledGhastSpawnPoints();
        testCubeGroundRules();
        System.out.println("CUBE_RULES_SELFTEST_PASS=" + passed);
    }
}
