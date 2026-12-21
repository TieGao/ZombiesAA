package io.github.zombiesaa.zombie;

import java.util.ArrayList;
import java.util.List;

/**
 * Pure-JDK self-test for task-38 Boss / elite rules:
 * <ul>
 *   <li>{@link HeavyMobRules} — Giant melee multi-target candidate filter
 *       (all living, in-range, unobstructed players; no wall hits; no damage
 *       when nobody is eligible) and the pending-authority Iron Golem
 *       knockback math (task-21 authoritative Vy 0.8 / Vxz 0.4);</li>
 *   <li>{@link ZombieRoundStats#isGunKnockbackImmune(ZombieKind)} — the four
 *       Giants plus The Old One only (plugin-side for The Old One: it stays
 *       outside {@code isGiantKind}, so Giant-only rules are unaffected);</li>
 *   <li>regression pins for unchanged values (Giant 18.0 / Iron Golem manual
 *       1.0–2.0 melee · table 0.0 / Rainbow Giant defence 7 / World Ender
 *       stationary (Blaze is mobile after task-21) /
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
        testIronGolemKnockback();
        testIronGolemVerticalAggroBand();
        testGiantSpawnClearance();
        testUnchangedEliteValues();

        System.out.println("HEAVY_MOB_RULES_SELFTEST_PASS=" + passed);
    }

    // ------------------------------------------------------------------
    // 2026-12-21: Iron Golem target acquisition has a vertical (y) band
    // ------------------------------------------------------------------

    private static void testIronGolemVerticalAggroBand() {
        final double range = 16.0;
        final double maxY = 4.0;
        check(HeavyMobRules.ironGolemCanTargetPlayer(5.0, 0.0, 0.0, range, maxY),
                "Iron Golem: same-level player inside Recognition is targetable");
        check(HeavyMobRules.ironGolemCanTargetPlayer(0.0, 3.9, 0.0, range, maxY),
                "Iron Golem: player 3.9 blocks above is still inside the vertical band");
        check(HeavyMobRules.ironGolemCanTargetPlayer(0.0, -3.9, 0.0, range, maxY),
                "Iron Golem: player just below the golem within band is targetable");
        check(!HeavyMobRules.ironGolemCanTargetPlayer(0.0, 4.1, 0.0, range, maxY),
                "Iron Golem: player 4.1 blocks above is NOT targetable (y-axis limit)");
        check(!HeavyMobRules.ironGolemCanTargetPlayer(0.0, -4.1, 0.0, range, maxY),
                "Iron Golem: player 4.1 blocks below is NOT targetable (y-axis limit)");
        check(!HeavyMobRules.ironGolemCanTargetPlayer(0.0, 10.0, 0.0, range, maxY),
                "Iron Golem: player on another floor (dy 10) is NOT targetable even within 3-D range");
        check(!HeavyMobRules.ironGolemCanTargetPlayer(16.1, 0.0, 0.0, range, maxY),
                "Iron Golem: horizontal distance beyond Recognition 16 is NOT targetable");
        check(HeavyMobRules.ironGolemCanTargetPlayer(15.9, 1.0, 0.0, range, maxY),
                "Iron Golem: player at 15.9 blocks with dy 1 stays targetable");
        check(!HeavyMobRules.ironGolemCanTargetPlayer(Double.NaN, 0.0, 0.0, range, maxY),
                "Iron Golem: NaN offset is never targetable");
        check(!HeavyMobRules.ironGolemCanTargetPlayer(1.0, 0.0, 1.0, 0.0, maxY),
                "Iron Golem: non-positive range is never targetable");
        check(!HeavyMobRules.ironGolemCanTargetPlayer(0.0, 0.0, 0.0, range, -1.0),
                "Iron Golem: negative vertical band is never targetable");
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
    // Iron Golem knockback — task-21 authoritative Vy 0.8 / Vxz 0.4
    // ------------------------------------------------------------------

    private static void testIronGolemKnockback() {
        check(HeavyMobRules.IRON_GOLEM_KNOCKBACK_ENABLED,
                "Iron Golem knockback is enabled with the authoritative vector");
        eq(0.8, StrengthRules.IRON_GOLEM_KNOCKBACK_Y, "Vy = 0.8 blocks/tick");
        eq(0.4, StrengthRules.IRON_GOLEM_KNOCKBACK_XZ, "Vxz = 0.4 blocks/tick");

        // Direction (3,4) is length 5: horizontal components are 0.4 * 3/5, 0.4 * 4/5.
        final HeavyMobRules.Velocity pushed = HeavyMobRules.ironGolemKnockbackVelocity(3.0, 4.0);
        eq(0.24, pushed.x(), "horizontal x = 0.4 * 3/5");
        eq(0.32, pushed.z(), "horizontal z = 0.4 * 4/5");
        eq(0.8, pushed.y(), "vertical launch Vy = 0.8 (vanilla base 0.4 + golem 0.4)");
        final double horizontalLength = Math.hypot(pushed.x(), pushed.z());
        check(Math.abs(horizontalLength - 0.4) < 1e-9,
                "horizontal knockback magnitude is exactly the ordinary 0.4 (never 1.45)");

        final HeavyMobRules.Velocity zeroDir = HeavyMobRules.ironGolemKnockbackVelocity(0.0, 0.0);
        eq(0.0, zeroDir.x(), "zero-length direction: no x push");
        eq(0.0, zeroDir.y(), "zero-length direction: no y push");
        eq(0.0, zeroDir.z(), "zero-length direction: no z push");

        final HeavyMobRules.Velocity nanDir =
                HeavyMobRules.ironGolemKnockbackVelocity(Double.NaN, 1.0);
        eq(0.0, nanDir.x(), "NaN direction: no x push");
        eq(0.0, nanDir.y(), "NaN direction: no y push");
        eq(0.0, nanDir.z(), "NaN direction: no z push");

        // Sweep directions: horizontal magnitude stays 0.4 and Vy stays 0.8.
        for (int i = 1; i <= 10; i++) {
            final HeavyMobRules.Velocity v =
                    HeavyMobRules.ironGolemKnockbackVelocity(Math.cos(i), Math.sin(i));
            check(Math.abs(Math.hypot(v.x(), v.z()) - 0.4) < 1e-9,
                    "sweep " + i + ": horizontal knockback stays 0.4");
            eq(0.8, v.y(), "sweep " + i + ": vertical knockback stays 0.8");
        }
    }

    // ------------------------------------------------------------------
    // task-36: Giant spawn clearance at the Park Entrance east window
    // ------------------------------------------------------------------

    /**
     * Decoded-geometry model of the area around aa.yml's plaza Giant spawn
     * point (10,71,12) and the Park Entrance east window win_parkentrance_e1
     * (x=15, y=73..74, z=9..11): the raised 1-block terrace at x=7..8
     * (y=71, top 72), and the east window's overhead box - red_terracotta /
     * red_wool at y=74..76 and barrier up to y=86 over x=12..16, z=8..16.
     * Everything else is open air. Values are the original capture's
     * collision tops (world Y).
     */
    private static HeavyMobRules.GiantSpawnProbe eastWindowProbe() {
        return (x, y, z) -> {
            if (x >= 12 && x <= 16 && z >= 8 && z <= 16 && y >= 74 && y <= 86) {
                return y + 1.0; // red wool / terracotta (74..76) + barrier (75..86)
            }
            if (x >= 7 && x <= 8 && z >= 9 && z <= 16 && y == 71) {
                return 72.0; // 1-block raised terrace (steppable)
            }
            return Double.NEGATIVE_INFINITY;
        };
    }

    private static void testGiantSpawnClearance() {
        // Pinned vanilla Giant hitbox / step height (already documented in
        // HANDOFF 43.5 and verify D6: "3.6 x 10.8").
        eq(3.6, HeavyMobRules.GIANT_HITBOX_WIDTH, "Giant hitbox width stays vanilla 3.6");
        eq(10.8, HeavyMobRules.GIANT_HITBOX_HEIGHT, "Giant hitbox height stays vanilla 10.8");
        eq(1.0, HeavyMobRules.GIANT_STEP_HEIGHT, "Giant step height stays the spawn attribute 1.0");

        final HeavyMobRules.GiantSpawnProbe east = eastWindowProbe();

        // The plaza spawn point (10,71,12) +/-1 with +0.5 centring: the x=10.5
        // and x=11.5 jitter columns put the 3.6-wide hitbox into the east
        // window's overhead box -> rejected. Only the 3 x=9.5 columns (which
        // merely graze the steppable terrace) are clear.
        eq(3, countGiantColumnsClear(east, 10, 12, 71),
                "plaza spawn: exactly the 3 x=9.5 jitter columns are Giant-clear");
        for (int dz = -1; dz <= 1; dz++) {
            final double z = 12 + dz + 0.5;
            check(HeavyMobRules.giantSpawnClear(east, 9.5, 71.0, z),
                    "plaza spawn: x=9.5, z=" + z + " is clear (steppable terrace only)");
            check(!HeavyMobRules.giantSpawnClear(east, 10.5, 71.0, z),
                    "plaza spawn: x=10.5, z=" + z + " is blocked by the east-window box");
            check(!HeavyMobRules.giantSpawnClear(east, 11.5, 71.0, z),
                    "plaza spawn: x=11.5, z=" + z + " is blocked by the east-window box");
        }

        // Observed live wedged / suffocated positions (2026-12-21 19:33 and
        // 20:02 sessions) are rejected by the same check.
        check(!HeavyMobRules.giantSpawnClear(east, 10.80, 71.0, 13.20),
                "live wedged Giant (10.80,71,13.20) is not a valid spawn column");
        check(!HeavyMobRules.giantSpawnClear(east, 11.20, 71.0, 11.99),
                "live suffocated Giant (11.20,71,11.99) is not a valid spawn column");
        // The x=10.2 boundary (hitbox east face exactly at x=12.0, grazing the
        // steppable terrace) is the closest *clear* column: a Giant driven
        // there is not wedged, it merely cannot enter the low window alcove.
        check(HeavyMobRules.giantSpawnClear(east, 10.20, 71.0, 12.47),
                "boundary column (10.20,71,12.47) is clear (not overlapping the box)");

        // The first other two street points stay fully usable: Park Entrance
        // north (0,71,-10) and Mid (0,72,12), all 9 jitter columns each.
        eq(9, countGiantColumnsClear(east, 0, -10, 71),
                "park-north Giant spawn: all 9 jitter columns are clear");
        eq(9, countGiantColumnsClear(east, 0, 12, 72),
                "mid Giant spawn: all 9 jitter columns are clear");

        // The nearest alternative clear column is the terrace at (8.5,72,12.5)
        // (2 blocks west); it is the same plaza area and is accepted.
        check(HeavyMobRules.giantSpawnClear(east, 8.50, 72.0, 12.50),
                "plaza terrace column (8.50,72,12.50) is clear");

        // Precise hitbox edge: at x=10.2 the east face is exactly x=12.0
        // (touching the barrier cell, not intersecting it) -> clear; 0.1
        // further east enters the barrier cell -> blocked.
        check(HeavyMobRules.giantSpawnClear(east, 10.20, 71.0, 10.0),
                "x=10.2 (hitbox east face exactly touching x=12) is clear");
        check(!HeavyMobRules.giantSpawnClear(east, 10.30, 71.0, 10.0),
                "x=10.3 (hitbox enters the barrier cell) is blocked");

        // Step rule: a full block at feet level (top = feet + 1.0) is
        // steppable -> clear; a full block one level higher (top = feet + 2)
        // is not -> blocked.
        final HeavyMobRules.GiantSpawnProbe oneStep = (x, y, z) ->
                (y == 71 && x == 0 && z == 0) ? 72.0 : Double.NEGATIVE_INFINITY;
        check(HeavyMobRules.giantSpawnClear(oneStep, 0.5, 71.0, 0.5),
                "1-block step at feet level is steppable and does not block the spawn");
        final HeavyMobRules.GiantSpawnProbe twoHigh = (x, y, z) ->
                (y == 72 && x == 0 && z == 0) ? 73.0 : Double.NEGATIVE_INFINITY;
        check(!HeavyMobRules.giantSpawnClear(twoHigh, 0.5, 71.0, 0.5),
                "full block at feet+1 (2 above the floor) blocks the spawn");

        // Vertical extent: a block at feet+10 (y=81, top 82) intersects the
        // 10.8-high hitbox; the same block at y=82 does not.
        final HeavyMobRules.GiantSpawnProbe top81 = (x, y, z) ->
                (x == 0 && y == 81 && z == -10) ? 82.0 : Double.NEGATIVE_INFINITY;
        final HeavyMobRules.GiantSpawnProbe top82 = (x, y, z) ->
                (x == 0 && y == 82 && z == -10) ? 83.0 : Double.NEGATIVE_INFINITY;
        check(!HeavyMobRules.giantSpawnClear(top81, 0.5, 71.0, -10.5),
                "block at feet+10 intersects the 10.8 hitbox");
        check(HeavyMobRules.giantSpawnClear(top82, 0.5, 71.0, -10.5),
                "block at feet+11 is above the 10.8 hitbox");

        // Empty world column and null / non-finite input.
        final HeavyMobRules.GiantSpawnProbe empty = (x, y, z) -> Double.NEGATIVE_INFINITY;
        check(HeavyMobRules.giantSpawnClear(empty, 0.5, 71.0, -10.5), "open-air column is clear");
        check(!HeavyMobRules.giantSpawnClear(null, 0.5, 71.0, -10.5), "null probe is not clear");
        check(!HeavyMobRules.giantSpawnClear(empty, Double.NaN, 71.0, -10.5),
                "NaN centre is not clear");
        check(!HeavyMobRules.giantSpawnClear(empty, 0.5, Double.NEGATIVE_INFINITY, -10.5),
                "non-finite feet Y is not clear");
    }

    /** Counts how many of the 9 +/-1 jitter columns around (gx, gy, gz) pass giantSpawnClear. */
    private static int countGiantColumnsClear(final HeavyMobRules.GiantSpawnProbe probe,
                                              final int gx, final int gz, final double feetY) {
        int clear = 0;
        for (int dx = -1; dx <= 1; dx++) {
            for (int dz = -1; dz <= 1; dz++) {
                if (HeavyMobRules.giantSpawnClear(probe, gx + dx + 0.5, feetY, gz + dz + 0.5)) {
                    clear++;
                }
            }
        }
        return clear;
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

        // Iron Golem: xAlign table 0.0; manual melee 1.0–2.0 from Strength,
        // which comes from the user-authoritative 18-row per-round / per-wave
        // carry-forward table (2026-12-21 18:30).
        eq(0.0, ZombieKind.IRON_GOLEM.attackDamage(), "Iron Golem xAlign Attack Power table value stays 0.0");
        eq(0.0, ZombieRoundStats.effectiveAttackDamage(ZombieKind.IRON_GOLEM),
                "Iron Golem ATTACK_DAMAGE attribute stays 0.0 (manual melee)");
        eq(1.0, StrengthRules.ironGolemMeleeDamage(31, 1, 22), "Iron Golem melee floor 1.0 at R31 W2");
        eq(2.0, StrengthRules.ironGolemMeleeDamage(54, -1, -1), "Iron Golem melee cap 2.0 at R54");
        eq(1.2, StrengthRules.ironGolemMeleeDamage(41, 1, 21), "Iron Golem R41 W2 melee 1.2");
        eq(1.0, StrengthRules.ironGolemMeleeDamage(41, 0, 10), "Iron Golem R41 W1 melee 1.0");
        eq(1.2, StrengthRules.ironGolemMeleeDamage(47, 2, 30), "Iron Golem R47 W3 melee 1.2");
        eq(1.2, StrengthRules.ironGolemMeleeDamage(52, 2, 34), "Iron Golem R52 W3 melee 1.2");
        eq(1.44, StrengthRules.ironGolemMeleeDamage(78, -1, -1), "Iron Golem R78 melee 1.44");

        // Rainbow Giant defence 7 -> 28% under the flat 1.8 formula.
        eq(7.0, ZombieRoundStats.RAINBOW_GIANT_DEFENSE, "Rainbow Giant defence points stay 7.0");
        eq(7.0, ZombieRoundStats.defensePoints(ZombieKind.RAINBOW_GIANT), "defensePoints(Rainbow Giant) = 7.0");
        eq(0.28, DamageReductionRules.armorReductionFactor(7.0, 6.0, 0.0),
                "Rainbow Giant defence 7 -> 28% flat 1.8 reduction");
        eq(9.0, ZombieRoundStats.defensePoints(ZombieKind.GIANT), "gold Giant defence stays 9.0");
        eq(15.0, ZombieRoundStats.defensePoints(ZombieKind.GIANT_IRON), "iron Giant defence stays 15.0");
        eq(20.0, ZombieRoundStats.defensePoints(ZombieKind.GIANT_DIAMOND), "diamond Giant defence stays 20.0");

        // World Ender / Ghast / Mega Blob fixed; task-21 made Blaze mobile.
        check(!ZombieRoundStats.isStationaryKind(ZombieKind.BLAZE),
                "Blaze is no longer stationary (task-21 vanilla-like behaviour)");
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
