package io.github.zombiesaa.zombie;

import java.util.ArrayList;
import java.util.List;

/**
 * Pure-JDK self-test for task-38 Boss / elite rules:
 * <ul>
 *   <li>{@link HeavyMobRules} — Giant melee multi-target candidate filter
 *       (all living, in-range, unobstructed players; no wall hits; no damage
 *       when nobody is eligible) and the pending-authority Iron Golem
 *       knockback math (disabled by default, placeholder strength 0.0);</li>
 *   <li>{@link ZombieRoundStats#isGunKnockbackImmune(ZombieKind)} — the four
 *       Giants plus The Old One only (plugin-side for The Old One: it stays
 *       outside {@code isGiantKind}, so Giant-only rules are unaffected);</li>
 *   <li>regression pins for unchanged values (Giant 18.0 / Iron Golem 8.0 ·
 *       table 0.0 / Rainbow Giant defence 7 / Blaze + World Ender stationary /
 *       World Ender 5.0 s wipe constants / Sentinel airdrop kind).</li>
 * </ul>
 *
 * <p>Pure JDK only (no Paper API): compile against {@code plugin/target/classes}
 * and run {@code io.github.zombiesaa.zombie.HeavyMobRulesSelfTest}; prints
 * {@code HEAVY_MOB_RULES_SELFTEST_PASS=<n>}.</p>
 */
public final class HeavyMobRulesSelfTest {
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
        if (Math.abs(expected - actual) > 1.0e-9) {
            throw new AssertionError("FAIL: " + name + " (expected=" + expected + ", actual=" + actual + ")");
        }
        passed++;
    }

    private static void eq(final Object expected, final Object actual, final String name) {
        if (!java.util.Objects.equals(expected, actual)) {
            throw new AssertionError("FAIL: " + name + " (expected=" + expected + ", actual=" + actual + ")");
        }
        passed++;
    }

    private static HeavyMobRules.GiantMeleeCandidate candidate(final int index, final double dx,
                                                               final double dz, final boolean alive,
                                                               final boolean lineOfSight) {
        return new HeavyMobRules.GiantMeleeCandidate(index, dx, dz, alive, lineOfSight);
    }

    public static void main(final String[] args) {
        testGunKnockbackImmunity();
        testGiantMeleeTargets();
        testIronGolemPendingKnockback();
        testUnchangedEliteValues();

        System.out.println("HEAVY_MOB_RULES_SELFTEST_PASS=" + passed);
    }

    // ------------------------------------------------------------------
    // Old One + Giant gun/Puncher knockback immunity predicate
    // ------------------------------------------------------------------

    private static void testGunKnockbackImmunity() {
        check(ZombieRoundStats.isGunKnockbackImmune(ZombieKind.GIANT),
                "gun-knockback immune: gold Giant (task-29)");
        check(ZombieRoundStats.isGunKnockbackImmune(ZombieKind.GIANT_IRON),
                "gun-knockback immune: iron Giant (task-29)");
        check(ZombieRoundStats.isGunKnockbackImmune(ZombieKind.GIANT_DIAMOND),
                "gun-knockback immune: diamond Giant (task-29)");
        check(ZombieRoundStats.isGunKnockbackImmune(ZombieKind.RAINBOW_GIANT),
                "gun-knockback immune: Rainbow Giant (task-29)");
        check(ZombieRoundStats.isGunKnockbackImmune(ZombieKind.THE_OLD_ONE),
                "gun-knockback immune: The Old One (task-38, plugin-side)");

        // The Old One is NOT a Giant for Giant-only rules.
        check(!ZombieRoundStats.isGiantKind(ZombieKind.THE_OLD_ONE),
                "The Old One is not in isGiantKind (Giant-only rules stay 4 kinds)");
        eq(4L, countGiantKinds(), "isGiantKind still covers exactly the four Giant forms");
        eq(ZombieRoundStats.NO_GIANT_DEFENSE_TABLE, ZombieRoundStats.defensePoints(ZombieKind.THE_OLD_ONE),
                "The Old One has no Giant defence-point row");
        eq(3.0, ZombieRoundStats.effectiveAttackDamage(ZombieKind.THE_OLD_ONE),
                "The Old One effective attack remains its table value 3.0");
        check(!ZombieRoundStats.isStationaryKind(ZombieKind.THE_OLD_ONE),
                "The Old One is not a stationary kind (speed/movement per task-51)");
        eq(0.495, ZombieRoundStats.movementSpeed(ZombieKind.THE_OLD_ONE, 59),
                "The Old One movement speed stays task-51's 0.495");

        // Insta Kill semantics untouched.
        check(!InstaKillRules.isImmune(ZombieKind.THE_OLD_ONE),
                "Insta Kill immunity set unchanged: The Old One is not immune");
        check(InstaKillRules.isImmune(ZombieKind.GIANT), "Insta Kill immunity set unchanged: Giant immune");
        check(InstaKillRules.isImmune(ZombieKind.MEGA_BLOB), "Insta Kill immunity set unchanged: Mega Blob immune");

        // Exhaustive: immune == 4 Giants + The Old One, for every kind.
        for (final ZombieKind kind : ZombieKind.values()) {
            final boolean expected = ZombieRoundStats.isGiantKind(kind) || kind == ZombieKind.THE_OLD_ONE;
            check(ZombieRoundStats.isGunKnockbackImmune(kind) == expected,
                    "gun-knockback immunity predicate exactly matches 4 Giants + Old One for " + kind.id());
        }
        check(!ZombieRoundStats.isGunKnockbackImmune(null), "null kind is not gun-knockback immune");
        for (final ZombieKind kind : new ZombieKind[] {ZombieKind.ALIEN, ZombieKind.SENTINEL,
                ZombieKind.IRON_GOLEM, ZombieKind.BLAZE, ZombieKind.WORLD_ENDER, ZombieKind.MEGA_BLOB,
                ZombieKind.MEGA_MAGMA, ZombieKind.CHARGED_CREEPER, ZombieKind.ZOMBIE_WOLF}) {
            check(!ZombieRoundStats.isGunKnockbackImmune(kind),
                    "normal knockback kept for " + kind.id() + " (not gun-knockback immune)");
        }
    }

    private static int countGiantKinds() {
        int count = 0;
        for (final ZombieKind kind : ZombieKind.values()) {
            if (ZombieRoundStats.isGiantKind(kind)) {
                count++;
            }
        }
        return count;
    }

    // ------------------------------------------------------------------
    // Giant melee multi-target candidate filter
    // ------------------------------------------------------------------

    private static void testGiantMeleeTargets() {
        final double range = 4.5;

        check(HeavyMobRules.withinGiantMeleeRange(3.0, 4.0, 5.0),
                "giant reach: (3,4) is exactly 5.0 -> inside an inclusive 5.0 range");
        check(!HeavyMobRules.withinGiantMeleeRange(3.01, 4.0, 5.0),
                "giant reach: just beyond 5.0 -> outside");
        check(HeavyMobRules.withinGiantMeleeRange(0.0, 0.0, range), "giant reach: same spot is inside");
        check(!HeavyMobRules.withinGiantMeleeRange(Double.NaN, 0.0, range), "giant reach: NaN dx is never in range");
        check(!HeavyMobRules.withinGiantMeleeRange(0.0, Double.POSITIVE_INFINITY, range),
                "giant reach: infinite dz is never in range");
        check(!HeavyMobRules.withinGiantMeleeRange(0.0, 0.0, 0.0), "giant reach: zero range admits nobody");
        check(!HeavyMobRules.withinGiantMeleeRange(0.0, 0.0, -4.5), "giant reach: negative range admits nobody");

        // 8 candidates: the old code only hit the nearest (index 0); task-38
        // must hit every eligible player, skip blocked/dead/out-of-range ones.
        final List<HeavyMobRules.GiantMeleeCandidate> candidates = List.of(
                candidate(0, 1.0, 0.0, true, true),          // nearest, clear -> HIT
                candidate(1, -3.0, 3.0, true, true),         // dist 4.24, farther, clear -> HIT
                candidate(2, 0.0, 4.0, true, false),         // in range but wall -> skip
                candidate(3, 4.51, 0.0, true, true),         // out of range -> skip
                candidate(4, 0.0, 0.0, false, true),         // downed/dead -> skip
                candidate(5, 4.5, 0.0, true, true),          // boundary 4.5 inclusive -> HIT
                candidate(6, 3.2, 3.2, true, true),          // dist 4.525 > 4.5 -> skip
                candidate(7, Double.NaN, 0.0, true, true));  // non-finite -> skip
        eq(List.of(0, 1, 5), HeavyMobRules.giantMeleeTargets(range, candidates),
                "Giant multi-target: every eligible player is selected (not only the nearest)");
        check(HeavyMobRules.giantMeleeTargets(range, candidates).size() == 3,
                "Giant multi-target: wall / dead / out-of-range / NaN candidates excluded");

        // Order follows the candidate list, not distance.
        eq(List.of(3, 1, 0), HeavyMobRules.giantMeleeTargets(range, List.of(
                        candidate(3, 2.0, 0.0, true, true),
                        candidate(1, 4.0, 0.0, true, true),
                        candidate(0, 0.5, 0.0, true, true),
                        candidate(2, 0.0, 4.4, true, false))),
                "Giant multi-target: candidate order preserved, wall candidate dropped");

        // No eligible candidate -> empty list (no target, no collateral damage).
        eq(List.of(), HeavyMobRules.giantMeleeTargets(range, List.of(
                        candidate(0, 4.6, 0.0, true, true),
                        candidate(1, 0.0, 1.0, false, true),
                        candidate(2, 1.0, 1.0, true, false))),
                "Giant multi-target: nobody in range/alive/visible -> empty (no damage)");
        eq(List.of(), HeavyMobRules.giantMeleeTargets(range, List.of()), "Giant multi-target: empty list -> empty");
        eq(List.of(), HeavyMobRules.giantMeleeTargets(range, null), "Giant multi-target: null list -> empty");

        // A null entry is ignored, the others still evaluated.
        final List<HeavyMobRules.GiantMeleeCandidate> withNull = new ArrayList<>();
        withNull.add(null);
        withNull.add(candidate(9, 1.0, 0.0, true, true));
        eq(List.of(9), HeavyMobRules.giantMeleeTargets(range, withNull),
                "Giant multi-target: null candidate ignored, valid candidate hit");

        // Invalid ranges yield no targets at all.
        final List<HeavyMobRules.GiantMeleeCandidate> one = List.of(candidate(0, 0.0, 0.0, true, true));
        eq(List.of(), HeavyMobRules.giantMeleeTargets(0.0, one), "Giant multi-target: zero range -> empty");
        eq(List.of(), HeavyMobRules.giantMeleeTargets(-1.0, one), "Giant multi-target: negative range -> empty");
        eq(List.of(), HeavyMobRules.giantMeleeTargets(Double.NaN, one), "Giant multi-target: NaN range -> empty");

        // Many players clustered in range: every one is hit (no cap in the rule).
        final List<HeavyMobRules.GiantMeleeCandidate> crowd = new ArrayList<>();
        final List<Integer> expectedCrowd = new ArrayList<>();
        for (int i = 0; i < 6; i++) {
            crowd.add(candidate(i, 0.5 * i, 0.5 * i, true, true));
            expectedCrowd.add(i);
        }
        eq(expectedCrowd, HeavyMobRules.giantMeleeTargets(range, crowd),
                "Giant multi-target: all six living players inside the same swing are selected");
    }

    // ------------------------------------------------------------------
    // Iron Golem knockback — pending authority, disabled by default
    // ------------------------------------------------------------------

    private static void testIronGolemPendingKnockback() {
        check(!HeavyMobRules.PENDING_AUTHORITY_IRON_GOLEM_KNOCKBACK_ENABLED,
                "Iron Golem knockback is DISABLED by default (pending authority)");
        eq(0.0, HeavyMobRules.PENDING_AUTHORITY_IRON_GOLEM_KNOCKBACK_STRENGTH,
                "Iron Golem knockback strength placeholder is 0.0 (no invented value)");

        // With the real (pending) strength nothing is pushed.
        final HeavyMobRules.Velocity pending = HeavyMobRules.ironGolemKnockbackVelocity(
                0.1, 0.2, 0.3, 4.0, 0.0,
                HeavyMobRules.PENDING_AUTHORITY_IRON_GOLEM_KNOCKBACK_STRENGTH);
        eq(0.1, pending.x(), "pending strength 0.0: x velocity unchanged");
        eq(0.3, pending.z(), "pending strength 0.0: z velocity unchanged");
        eq(0.0, pending.y(), "pending strength 0.0: positive y is clamped to 0 (never launched)");

        // The math itself is exercised with a synthetic (non-authoritative) strength.
        final double synthetic = 1.0;
        final HeavyMobRules.Velocity pushed = HeavyMobRules.ironGolemKnockbackVelocity(
                0.0, 0.0, 0.0, 3.0, 4.0, synthetic);
        eq(0.6, pushed.x(), "synthetic strength: horizontal x along (3,4) normalized -> 0.6");
        eq(0.8, pushed.z(), "synthetic strength: horizontal z along (3,4) normalized -> 0.8");
        eq(0.0, pushed.y(), "synthetic strength: y stays 0 (flat ground push)");

        final HeavyMobRules.Velocity added = HeavyMobRules.ironGolemKnockbackVelocity(
                0.2, 0.3, -0.1, 0.0, 2.0, 2.0);
        eq(0.2, added.x(), "synthetic strength: existing x velocity kept");
        eq(1.9, added.z(), "synthetic strength: existing z velocity + 2.0 push");
        eq(0.0, added.y(), "synthetic strength: a jumping player is not launched further up");

        final HeavyMobRules.Velocity falling = HeavyMobRules.ironGolemKnockbackVelocity(
                0.0, -0.2, 0.0, 1.0, 0.0, 0.5);
        eq(0.5, falling.x(), "synthetic strength: push toward +x");
        eq(-0.2, falling.y(), "synthetic strength: a falling player's negative y velocity is kept");

        final HeavyMobRules.Velocity zeroDir = HeavyMobRules.ironGolemKnockbackVelocity(
                0.1, 0.2, 0.3, 0.0, 0.0, 5.0);
        eq(0.1, zeroDir.x(), "zero-length direction: x unchanged");
        eq(0.3, zeroDir.z(), "zero-length direction: z unchanged");
        eq(0.0, zeroDir.y(), "zero-length direction: y clamped to <= 0");

        final HeavyMobRules.Velocity nanDir = HeavyMobRules.ironGolemKnockbackVelocity(
                0.1, -0.1, 0.3, Double.NaN, 1.0, 5.0);
        eq(0.1, nanDir.x(), "NaN direction: x unchanged");
        eq(0.3, nanDir.z(), "NaN direction: z unchanged");
        eq(-0.1, nanDir.y(), "NaN direction: negative y kept");

        final HeavyMobRules.Velocity zeroStrength = HeavyMobRules.ironGolemKnockbackVelocity(
                0.4, 0.9, -0.4, 2.0, 0.0, 0.0);
        eq(0.4, zeroStrength.x(), "zero strength: x unchanged");
        eq(-0.4, zeroStrength.z(), "zero strength: z unchanged");
        eq(0.0, zeroStrength.y(), "zero strength: positive y clamped to 0");

        final HeavyMobRules.Velocity negativeStrength = HeavyMobRules.ironGolemKnockbackVelocity(
                0.4, 0.0, -0.4, 2.0, 0.0, -3.0);
        eq(0.4, negativeStrength.x(), "negative strength: not applied (no pull)");
        eq(-0.4, negativeStrength.z(), "negative strength: z not applied");

        // Sweep a grid of synthetic strengths: y is NEVER increased.
        for (int i = 1; i <= 10; i++) {
            final HeavyMobRules.Velocity v = HeavyMobRules.ironGolemKnockbackVelocity(
                    0.0, 0.25 * i, 0.0, 1.0 + i, -2.0, 0.3 * i);
            check(v.y() <= 0.0, "synthetic sweep " + i + ": y velocity never upward");
            check(v.x() > 0.0, "synthetic sweep " + i + ": pushed away along +x");
            check(v.z() < 0.0, "synthetic sweep " + i + ": pushed away along -z");
        }
    }

    // ------------------------------------------------------------------
    // Unchanged elite values / regression pins
    // ------------------------------------------------------------------

    private static void testUnchangedEliteValues() {
        // Giant melee damage stays 18.0 = 50.0 - 8*4.0.
        eq(18.0, ZombieRoundStats.GIANT_MELEE_DAMAGE, "Giant melee damage stays 18.0");
        eq(18.0, ZombieRoundStats.effectiveAttackDamage(ZombieKind.GIANT),
                "Giant effective attack stays 18.0");
        eq(50.0, ZombieRoundStats.GIANT_BASE_ATTACK, "Giant base Attack Power stays 50.0");
        eq(8L, ZombieRoundStats.GIANT_WEAKNESS_LEVEL, "Giant Weakness stays level 8");

        // Iron Golem: xAlign table 0.0 but independent effective melee 8.0.
        eq(0.0, ZombieKind.IRON_GOLEM.attackDamage(), "Iron Golem xAlign Attack Power table value stays 0.0");
        eq(8.0, ZombieRoundStats.IRON_GOLEM_MELEE_DAMAGE, "Iron Golem independent melee stays 8.0");
        eq(8.0, ZombieRoundStats.effectiveAttackDamage(ZombieKind.IRON_GOLEM),
                "Iron Golem effective melee stays 8.0 (unchanged by task-38)");

        // Rainbow Giant defence 7 -> 28% under the flat 1.8 formula.
        eq(7.0, ZombieRoundStats.RAINBOW_GIANT_DEFENSE, "Rainbow Giant defence points stay 7.0");
        eq(7.0, ZombieRoundStats.defensePoints(ZombieKind.RAINBOW_GIANT), "defensePoints(Rainbow Giant) = 7.0");
        eq(0.28, DamageReductionRules.armorReductionFactor(7.0, 6.0, 0.0),
                "Rainbow Giant defence 7 -> 28% flat 1.8 reduction");
        eq(9.0, ZombieRoundStats.defensePoints(ZombieKind.GIANT), "gold Giant defence stays 9.0");
        eq(15.0, ZombieRoundStats.defensePoints(ZombieKind.GIANT_IRON), "iron Giant defence stays 15.0");
        eq(20.0, ZombieRoundStats.defensePoints(ZombieKind.GIANT_DIAMOND), "diamond Giant defence stays 20.0");

        // Blaze / World Ender fixed in place (task-51 stationary set).
        check(ZombieRoundStats.isStationaryKind(ZombieKind.BLAZE), "Blaze remains a stationary kind");
        check(ZombieRoundStats.isStationaryKind(ZombieKind.WORLD_ENDER), "World Ender remains stationary");
        check(ZombieRoundStats.isStationaryKind(ZombieKind.GHAST), "Ghast remains stationary");
        check(ZombieRoundStats.isStationaryKind(ZombieKind.MEGA_BLOB), "Mega Blob remains stationary");
        check(!ZombieRoundStats.isStationaryKind(ZombieKind.GIANT), "Giant is not stationary");
        check(!ZombieRoundStats.isStationaryKind(ZombieKind.IRON_GOLEM), "Iron Golem is not stationary");

        // World Ender 5.0 s wipe + R102 paper Old One constants unchanged.
        eq(5_000L, EndgameRules.WORLD_ENDER_WIPE_DELAY_MILLIS, "World Ender wipe delay stays 5000 ms (5.0 s)");
        eq(100L, EndgameRules.WORLD_ENDER_WIPE_DELAY_TICKS, "World Ender wipe delay stays 100 ticks");
        eq(500.0, EndgameRules.WORLD_ENDER_HEALTH, "World Ender HP stays 500");
        eq(20.0, EndgameRules.WORLD_ENDER_ARMOR, "World Ender armour stays 20");
        eq(0.5, EndgameRules.WORLD_ENDER_SPAWN_X, "World Ender fixed spawn X stays 0.5");
        eq(72.0, EndgameRules.WORLD_ENDER_SPAWN_Y, "World Ender fixed spawn Y stays 72.0");
        eq(12.5, EndgameRules.WORLD_ENDER_SPAWN_Z, "World Ender fixed spawn Z stays 12.5");
        check(!EndgameRules.isPaperOldOneRound(101), "R101 is not the paper Old One round");
        check(EndgameRules.isPaperOldOneRound(102), "R102 is the first paper Old One round");
        check(EndgameRules.isPaperOldOneRound(105), "R105 is a paper Old One round");
        check(EndgameRules.isPaperOldOneRound(103), "R103 is a paper Old One round");
        eq(900.0, EndgameRules.PAPER_OLD_ONE_HEALTH, "paper Old One HP stays 900");
        eq(1.0, EndgameRules.PAPER_OLD_ONE_ATTACK, "paper Old One attack stays 1.0");
        check(EndgameRules.isAmmoRefillRound(102), "R102 ammo refill stays on R102");

        // Sentinel remains an airdrop kind (task-39 extends to other kinds later,
        // but Sentinel must stay in the airdrop set).
        check(UfoDropRules.isAirdropKind(ZombieKind.SENTINEL), "Sentinel remains an airdrop kind");
    }
}
