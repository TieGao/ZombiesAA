package io.github.zombiesaa.components;

import io.github.zombiesaa.components.PowerUpDisplayRules;
import io.github.zombiesaa.components.PowerUpDropAssignments;
import io.github.zombiesaa.components.PowerUpHoverRules;
import io.github.zombiesaa.components.PowerUpScheduleRules;
import io.github.zombiesaa.core.content.PowerUpType;
import io.github.zombiesaa.map.BlockPos;
import io.github.zombiesaa.map.WindowDefinition;

import java.util.HashSet;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

/**
 * Pure-JDK self-test for task-52's fixed-round power-up drop mechanism:
 * <b>allocate -> kill -> drop -> cleanup</b> plus the hover-placement fix for
 * the RCON-reported {@code m4_power_up} at {@code (0.5, 3.0, 8.9)}.
 *
 * <p>It exercises {@link PowerUpDropAssignments} (the designated-monster
 * table), {@link PowerUpHoverRules} (footprint / bounded scan / fallback) and
 * re-checks that the schedule sets themselves are unchanged (boss rounds,
 * R102 both Max Ammo patterns, R55/R105 Shopping Spree, only the three core
 * power-ups are ever scheduled). No Bukkit/Paper class is loaded.</p>
 *
 * <p>Run after {@code build-plugin.ps1} compiled the main classes:</p>
 * <pre>
 * javac -encoding UTF-8 -cp plugin\target\classes -d plugin\target\test-classes ^
 *   plugin\src\test\java\io\github\zombiesaa\game\PowerUpDropSelfTest.java
 * java -cp "plugin\target\test-classes;plugin\target\classes" ^
 *   io.github.zombiesaa.game.PowerUpDropSelfTest
 * </pre>
 * <p>Prints {@code POWERUP_DROP_SELFTEST_PASS=<n>}; the first failed check
 * throws AssertionError and exits non-zero.</p>
 */
public final class PowerUpDropSelfTest {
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

    private static void eq(final Object expected, final Object actual, final String name) {
        if (!Objects.equals(expected, actual)) {
            throw new AssertionError("FAIL: " + name + " (expected=" + expected + ", actual=" + actual + ")");
        }
        passed++;
    }

    private static void near(final double expected, final double actual, final String name) {
        if (Math.abs(expected - actual) > 1e-9) {
            throw new AssertionError("FAIL: " + name + " (expected=" + expected + ", actual=" + actual + ")");
        }
        passed++;
    }

    private static UUID id(final int n) {
        return new UUID(0L, n);
    }

    public static void main(final String[] args) {
        testDesignatedOrdinals();
        testSpawnKillDropLifecycle();
        testRoundClearedCleanup();
        testZombiesClearedAndResetCleanup();
        testLegacyKillOrdinalFallback();
        testRoundReplacementAndBossRound();
        testScheduleSetsPreserved();
        testHoverRules();
        testItemDropEntityRules();
        testWindowRelocation();

        System.out.println("POWERUP_DROP_SELFTEST_PASS=" + passed);
    }

    // ------------------------------------------------------------------
    // 1. Pure designation math
    // ------------------------------------------------------------------

    private static void testDesignatedOrdinals() {
        eq(List.of(5), PowerUpDropAssignments.designatedOrdinals(10, 1),
                "1 drop in 10 monsters -> ordinal 5");
        eq(List.of(3, 6), PowerUpDropAssignments.designatedOrdinals(10, 2),
                "2 drops in 10 monsters -> ordinals 3, 6");
        eq(List.of(2, 5, 7), PowerUpDropAssignments.designatedOrdinals(10, 3),
                "3 drops in 10 monsters -> ordinals 2, 5, 7");
        eq(List.of(25, 50, 75), PowerUpDropAssignments.designatedOrdinals(100, 3),
                "3 drops in 100 monsters -> ordinals 25, 50, 75");
        eq(List.of(20, 40), PowerUpDropAssignments.designatedOrdinals(60, 2),
                "2 drops in 60 monsters -> ordinals 20, 40");
        eq(List.of(1, 2, 3), PowerUpDropAssignments.designatedOrdinals(3, 3),
                "3 drops in 3 monsters -> ordinals 1, 2, 3");
        eq(List.of(1, 2, 3), PowerUpDropAssignments.designatedOrdinals(2, 3),
                "more drops than monsters -> distinct 1..3");
        eq(List.of(1, 2, 3), PowerUpDropAssignments.designatedOrdinals(0, 3),
                "zero total -> distinct 1..3");
        eq(List.of(1), PowerUpDropAssignments.designatedOrdinals(1, 1),
                "1 drop in 1 monster -> ordinal 1");
        eq(List.of(1), PowerUpDropAssignments.designatedOrdinals(0, 1),
                "zero total, one drop -> ordinal 1");
        eq(List.of(1), PowerUpDropAssignments.designatedOrdinals(-5, 1),
                "negative total, one drop -> ordinal 1");
        eq(List.of(), PowerUpDropAssignments.designatedOrdinals(10, 0),
                "zero drops -> empty");
        eq(List.of(), PowerUpDropAssignments.designatedOrdinals(0, -2),
                "negative drops -> empty");

        // Exhaustive invariants: count, strict increase, inside 1..max(total, drops).
        for (int total = 0; total <= 40; total++) {
            for (int drops = 1; drops <= 4; drops++) {
                final List<Integer> ordinals = PowerUpDropAssignments.designatedOrdinals(total, drops);
                final int bound = Math.max(Math.max(total, 1), drops);
                eq(drops, ordinals.size(), "exhaustive: total=" + total + " drops=" + drops + " size");
                int previous = 0;
                for (final int ordinal : ordinals) {
                    check(ordinal > previous, "exhaustive: strictly increasing (total=" + total
                            + " drops=" + drops + " ordinals=" + ordinals + ")");
                    check(ordinal >= 1 && ordinal <= bound, "exhaustive: ordinal " + ordinal
                            + " inside 1.." + bound + " (total=" + total + " drops=" + drops + ")");
                    previous = ordinal;
                }
            }
        }
    }

    // ------------------------------------------------------------------
    // 2. allocate -> spawn -> kill -> drop (entity-bound designated monster)
    // ------------------------------------------------------------------

    private static void testSpawnKillDropLifecycle() {
        final List<PowerUpType> r5 = PowerUpScheduleRules.dropsForRound(5, 1, 1, 1);
        eq(List.of(PowerUpType.INSTA_KILL, PowerUpType.MAX_AMMO, PowerUpType.SHOPPING_SPREE), r5,
                "R5 with patterns 1/1/1 still schedules Insta Kill + Max Ammo + Shopping Spree");

        final PowerUpDropAssignments table = new PowerUpDropAssignments();
        check(table.isEmpty() && table.round() == -1, "a fresh table has no round prepared");
        check(table.onZombieSpawned(id(1)) == null, "spawn without a prepared round binds nothing");
        check(table.onZombieKilled(id(1)) == null, "kill without a prepared round drops nothing");

        table.prepareRound(5, r5, 20);
        eq(5, table.round(), "prepared round is 5");
        eq(20, table.totalMonsters(), "prepared total is 20");
        eq(List.of(5, 10, 15), table.designatedOrdinals(), "R5 3 drops in 20 -> designated ordinals 5, 10, 15");
        eq(3, table.pendingCount(), "three assignments pending before any kill");
        eq(r5, table.pendingTypes(), "pending types keep the schedule order");
        check(table.assignments().get(0).type() == PowerUpType.INSTA_KILL, "assignment #0 is Insta Kill");
        eq(5, table.assignments().get(0).designatedOrdinal(), "assignment #0 designated ordinal 5");
        check(table.assignments().get(0).monsterId() == null, "assignment #0 has no monster before its spawn");
        check(!table.assignments().get(0).dropped(), "assignment #0 not dropped yet");

        // Spawn ordinals 1..4: none designated.
        for (int spawn = 1; spawn <= 4; spawn++) {
            check(table.onZombieSpawned(id(100 + spawn)) == null,
                    "spawn #" + spawn + " is not a designated monster");
        }
        eq(4, table.ordinalCounter(), "spawn counter is 4");
        check(table.boundMonsters().isEmpty(), "no carrier bound before spawn #5");
        eq(3, table.pendingCount(), "still three pending assignments");

        // Spawn #5 -> Insta Kill carrier.
        final UUID ikCarrier = id(105);
        check(table.onZombieSpawned(ikCarrier) == PowerUpType.INSTA_KILL,
                "designated spawn #5 is bound to Insta Kill");
        check(table.isCarrier(ikCarrier), "spawn #5 is now a carrier");
        check(ikCarrier.equals(table.assignments().get(0).monsterId()),
                "assignment #0 records the designated monster UUID");
        eq(List.of(ikCarrier), table.boundMonsters(), "one living bound carrier");
        eq(3, table.pendingCount(), "binding does not drop the power-up");

        for (int spawn = 6; spawn <= 9; spawn++) {
            check(table.onZombieSpawned(id(100 + spawn)) == null,
                    "spawn #" + spawn + " is not a designated monster");
        }
        final UUID maCarrier = id(110);
        check(table.onZombieSpawned(maCarrier) == PowerUpType.MAX_AMMO,
                "designated spawn #10 is bound to Max Ammo");
        for (int spawn = 11; spawn <= 14; spawn++) {
            check(table.onZombieSpawned(id(100 + spawn)) == null,
                    "spawn #" + spawn + " is not a designated monster");
        }
        final UUID shopCarrier = id(115);
        check(table.onZombieSpawned(shopCarrier) == PowerUpType.SHOPPING_SPREE,
                "designated spawn #15 is bound to Shopping Spree");
        for (int spawn = 16; spawn <= 20; spawn++) {
            check(table.onZombieSpawned(id(100 + spawn)) == null,
                    "spawn #" + spawn + " is not a designated monster");
        }
        eq(3, table.boundMonsters().size(), "three living designated carriers");
        eq(r5, table.pendingTypes(), "all three assignments still pending until their monsters die");

        // Killing non-designated monsters drops nothing.
        for (int spawn = 1; spawn <= 4; spawn++) {
            check(table.onZombieKilled(id(100 + spawn)) == null,
                    "killing non-designated monster #" + spawn + " drops nothing");
        }
        check(table.onZombieKilled(id(999)) == null, "killing an unknown monster drops nothing");
        check(table.onZombieKilled(null) == null, "null monster id drops nothing while spawn events are wired");
        eq(3, table.pendingCount(), "non-designated deaths leave all three assignments pending");
        eq(3, table.boundMonsters().size(), "non-designated deaths leave the three carriers alive/bound");

        // Killing designated monsters drops at their death (the type is returned
        // to the caller, which spawns it at the death location), any order, once.
        check(table.onZombieKilled(maCarrier) == PowerUpType.MAX_AMMO,
                "killing the #10 carrier drops Max Ammo");
        check(!table.isCarrier(maCarrier), "a dead carrier is no longer a carrier");
        check(table.onZombieKilled(maCarrier) == null, "the same dead carrier never drops twice");
        check(table.onZombieKilled(ikCarrier) == PowerUpType.INSTA_KILL,
                "killing the #5 carrier drops Insta Kill (any order)");
        check(table.onZombieKilled(shopCarrier) == PowerUpType.SHOPPING_SPREE,
                "killing the #15 carrier drops Shopping Spree");
        eq(0, table.pendingCount(), "all scheduled drops consumed");
        eq(List.of(), table.pendingTypes(), "no pending types after all carriers died");
        check(table.boundMonsters().isEmpty(), "no bound carriers left");
        check(table.onZombieKilled(shopCarrier) == null, "a duplicate kill after exhaustion drops nothing");
        check(table.onZombieKilled(id(105)) == null, "unknown kill after exhaustion drops nothing");
        check(table.onZombieSpawned(id(200)) == null, "spawn #21 (past all designated ordinals) binds nothing");
    }

    // ------------------------------------------------------------------
    // 3. onRoundCleared cleanup
    // ------------------------------------------------------------------

    private static void testRoundClearedCleanup() {
        final PowerUpDropAssignments table = new PowerUpDropAssignments();
        table.prepareRound(2, List.of(PowerUpType.INSTA_KILL, PowerUpType.MAX_AMMO), 10);
        eq(List.of(3, 6), table.designatedOrdinals(), "R2-style 2 drops in 10 -> designated ordinals 3, 6");

        check(table.onZombieSpawned(id(301)) == null, "spawn #1 not designated");
        check(table.onZombieSpawned(id(302)) == null, "spawn #2 not designated");
        final UUID carrier = id(303);
        check(table.onZombieSpawned(carrier) == PowerUpType.INSTA_KILL,
                "spawn #3 is bound to Insta Kill");
        eq(2, table.pendingCount(), "two assignments pending before the round clears");

        final List<PowerUpType> leftover = table.onRoundCleared();
        eq(List.of(PowerUpType.INSTA_KILL, PowerUpType.MAX_AMMO), leftover,
                "round clear returns every still-undropped assignment");
        eq(0, table.pendingCount(), "round clear leaves no pending assignment");
        eq(-1, table.round(), "round clear resets the prepared round");
        check(table.assignments().isEmpty(), "round clear empties the assignment table");
        check(table.boundMonsters().isEmpty(), "round clear empties the carrier bindings");
        check(table.onZombieKilled(carrier) == null,
                "a designated carrier killed after its round was cleared drops nothing");
        check(table.onZombieSpawned(id(350)) == null, "spawn after round clear binds nothing");

        // A fresh round prepares a fresh table.
        table.prepareRound(3, List.of(PowerUpType.MAX_AMMO), 10);
        eq(3, table.round(), "fresh table prepared for round 3");
        eq(List.of(5), table.designatedOrdinals(), "1 drop in 10 -> ordinal 5");
        eq(1, table.pendingCount(), "fresh round has its own pending assignment");

        // Round clear after one designated monster already dropped: only the
        // still-undropped assignments are returned.
        table.prepareRound(4, List.of(PowerUpType.INSTA_KILL, PowerUpType.MAX_AMMO), 10);
        final UUID first = id(310);
        check(table.onZombieSpawned(id(311)) == null, "fresh round spawn #1 not designated");
        check(table.onZombieSpawned(id(312)) == null, "fresh round spawn #2 not designated");
        check(table.onZombieSpawned(first) == PowerUpType.INSTA_KILL, "fresh round spawn #3 carries Insta Kill");
        check(table.onZombieKilled(first) == PowerUpType.INSTA_KILL, "Insta Kill drops on its carrier's death");
        eq(List.of(PowerUpType.MAX_AMMO), table.onRoundCleared(),
                "round clear returns only the still-undropped assignment");
        check(table.onZombieKilled(id(307)) == null, "the discarded Max Ammo can never drop after clear");
    }

    // ------------------------------------------------------------------
    // 4. clearZombies + reset (session end) cleanup
    // ------------------------------------------------------------------

    private static void testZombiesClearedAndResetCleanup() {
        final PowerUpDropAssignments table = new PowerUpDropAssignments();
        table.prepareRound(5, List.of(PowerUpType.INSTA_KILL, PowerUpType.MAX_AMMO,
                PowerUpType.SHOPPING_SPREE), 20);
        for (int spawn = 1; spawn <= 4; spawn++) {
            table.onZombieSpawned(id(400 + spawn));
        }
        final UUID carrier = id(405);
        check(table.onZombieSpawned(carrier) == PowerUpType.INSTA_KILL, "spawn #5 carries Insta Kill");
        eq(1, table.boundMonsters().size(), "one bound carrier before clearZombies");

        table.onZombiesCleared();
        eq(-1, table.round(), "clearZombies resets the prepared round");
        eq(0, table.pendingCount(), "clearZombies leaves no pending assignment");
        check(table.assignments().isEmpty(), "clearZombies empties the assignment table");
        check(table.boundMonsters().isEmpty(), "clearZombies empties the carrier bindings");
        check(table.onZombieKilled(carrier) == null, "a cleared carrier never drops");
        check(table.onZombieSpawned(id(450)) == null, "spawn after clearZombies binds nothing");

        // reset() (session end) behaves the same over a bound/pending table.
        table.prepareRound(5, List.of(PowerUpType.MAX_AMMO), 10);
        final UUID other = id(455);
        for (int spawn = 1; spawn <= 4; spawn++) {
            table.onZombieSpawned(id(460 + spawn));
        }
        check(table.onZombieSpawned(other) == PowerUpType.MAX_AMMO, "spawn #5 carries Max Ammo");
        table.reset();
        eq(-1, table.round(), "reset clears the prepared round");
        eq(0, table.pendingCount(), "reset clears pending assignments");
        check(table.onZombieKilled(other) == null, "reset carrier never drops");
        check(table.onZombieSpawned(id(470)) == null, "spawn after reset binds nothing");
        check(!table.spawnEventsSeen(), "reset clears the spawn-event marker");
    }

    // ------------------------------------------------------------------
    // 5. Transitional kill-ordinal fallback (legacy location-only hook)
    // ------------------------------------------------------------------

    private static void testLegacyKillOrdinalFallback() {
        final PowerUpDropAssignments table = new PowerUpDropAssignments();
        table.prepareRound(5, List.of(PowerUpType.INSTA_KILL, PowerUpType.MAX_AMMO,
                PowerUpType.SHOPPING_SPREE), 20);
        eq(List.of(5, 10, 15), table.designatedOrdinals(), "legacy table designates the same ordinals");

        for (int kill = 1; kill <= 4; kill++) {
            check(table.onUnidentifiedZombieKilled() == null,
                    "legacy: kill #" + kill + " is not designated, drops nothing");
        }
        check(table.onUnidentifiedZombieKilled() == PowerUpType.INSTA_KILL,
                "legacy: kill #5 drops Insta Kill at that kill's death location");
        for (int kill = 6; kill <= 9; kill++) {
            check(table.onUnidentifiedZombieKilled() == null,
                    "legacy: kill #" + kill + " drops nothing");
        }
        check(table.onUnidentifiedZombieKilled() == PowerUpType.MAX_AMMO,
                "legacy: kill #10 drops Max Ammo");
        for (int kill = 11; kill <= 14; kill++) {
            check(table.onUnidentifiedZombieKilled() == null,
                    "legacy: kill #" + kill + " drops nothing");
        }
        check(table.onUnidentifiedZombieKilled() == PowerUpType.SHOPPING_SPREE,
                "legacy: kill #15 drops Shopping Spree");
        for (int kill = 16; kill <= 25; kill++) {
            check(table.onUnidentifiedZombieKilled() == null,
                    "legacy: no drop after all assignments are consumed (kill #" + kill + ")");
        }
        eq(0, table.pendingCount(), "legacy: pending is empty after all drops");
        check(!table.spawnEventsSeen(), "legacy: fallback stays active until a spawn event is seen");

        // The identity overload also falls back by kill order when no spawn
        // event has been seen yet (e.g. only the death hook got wired).
        final PowerUpDropAssignments deathOnly = new PowerUpDropAssignments();
        deathOnly.prepareRound(5, List.of(PowerUpType.INSTA_KILL), 10);
        for (int kill = 1; kill <= 4; kill++) {
            check(deathOnly.onZombieKilled(id(700 + kill)) == null,
                    "death-only fallback: kill #" + kill + " drops nothing");
        }
        final UUID fifth = id(705);
        check(deathOnly.onZombieKilled(fifth) == PowerUpType.INSTA_KILL,
                "death-only fallback: kill #5 drops Insta Kill");
        check(fifth.equals(deathOnly.assignments().get(0).monsterId()),
                "death-only fallback records the killed monster UUID for the record");
        check(deathOnly.onZombieKilled(fifth) == null, "death-only fallback: duplicate kill drops nothing");
        check(deathOnly.onUnidentifiedZombieKilled() == null, "death-only fallback: no further drop");

        // Once any spawn event is seen, the unidentified legacy hook is inert
        // and only the pre-bound designated carrier can drop.
        final PowerUpDropAssignments wired = new PowerUpDropAssignments();
        wired.prepareRound(5, List.of(PowerUpType.INSTA_KILL), 10);
        check(wired.onZombieSpawned(id(800)) == null, "wired: spawn #1 is not designated");
        check(wired.spawnEventsSeen(), "wired: spawn event marks the table as entity-bound");
        for (int kill = 0; kill < 12; kill++) {
            check(wired.onUnidentifiedZombieKilled() == null,
                    "wired: legacy unidentified kill #" + (kill + 1) + " never consumes an assignment");
        }
        eq(1, wired.pendingCount(), "wired: the assignment is still pending");
        for (int spawn = 2; spawn <= 4; spawn++) {
            wired.onZombieSpawned(id(800 + spawn));
        }
        final UUID carrier = id(805);
        check(wired.onZombieSpawned(carrier) == PowerUpType.INSTA_KILL, "wired: spawn #5 carries Insta Kill");
        check(wired.onZombieKilled(carrier) == PowerUpType.INSTA_KILL,
                "wired: the pre-bound carrier drops it on death");
        eq(0, wired.pendingCount(), "wired: consumed exactly once");
    }

    // ------------------------------------------------------------------
    // 6. Round replacement + boss / empty rounds
    // ------------------------------------------------------------------

    private static void testRoundReplacementAndBossRound() {
        final PowerUpDropAssignments table = new PowerUpDropAssignments();
        table.prepareRound(5, List.of(PowerUpType.INSTA_KILL), 10);
        final UUID oldCarrier = id(501);
        for (int spawn = 1; spawn <= 4; spawn++) {
            table.onZombieSpawned(id(500 + spawn));
        }
        check(table.onZombieSpawned(oldCarrier) == PowerUpType.INSTA_KILL, "round 5 carrier bound at spawn #5");

        // A new round replaces the table: old carriers can no longer drop.
        table.prepareRound(6, List.of(PowerUpType.MAX_AMMO), 10);
        eq(6, table.round(), "table now belongs to round 6");
        eq(List.of(5), table.designatedOrdinals(), "round 6 drop designated at ordinal 5");
        // First spawn of the new round marks the table entity-bound, then the
        // old round's carrier dying must not consume the new round's assignment.
        check(table.onZombieSpawned(id(601)) == null, "round 6 spawn #1 is not designated");
        check(table.onZombieKilled(oldCarrier) == null, "round 5 carrier cannot drop in round 6");
        eq(1, table.pendingCount(), "round 6 still owes its Max Ammo after the stale kill");
        for (int spawn = 2; spawn <= 4; spawn++) {
            table.onZombieSpawned(id(600 + spawn));
        }
        final UUID newCarrier = id(605);
        check(table.onZombieSpawned(newCarrier) == PowerUpType.MAX_AMMO, "round 6 spawn #5 carries Max Ammo");
        check(table.onZombieKilled(newCarrier) == PowerUpType.MAX_AMMO, "round 6 carrier drops on death");

        // A round with no scheduled items (e.g. R24 for IK/MA patterns 2/2) or
        // a boss round leaves/clears the table empty.
        table.prepareRound(24, PowerUpScheduleRules.dropsForRound(24, 2, 2, 1), 15);
        check(table.isEmpty(), "R24 with patterns 2/2/1 schedules nothing and leaves no table");
        eq(-1, table.round(), "empty scheduled round is not recorded as prepared");
        check(table.onZombieKilled(id(610)) == null, "no drop for a round with no scheduled item");
        check(table.onZombieSpawned(id(611)) == null, "no carrier for a round with no scheduled item");

        for (final int bossRound : PowerUpScheduleRules.bossRounds()) {
            table.prepareRound(bossRound, PowerUpScheduleRules.dropsForRound(bossRound, 1, 1, 1), 30);
            check(table.isEmpty(), "boss round " + bossRound + " has no assignments");
            check(table.onZombieKilled(id(620)) == null, "boss round " + bossRound + " never drops");
        }
    }

    // ------------------------------------------------------------------
    // 7. Schedule sets themselves are preserved (task-52 boundary)
    // ------------------------------------------------------------------

    private static void testScheduleSetsPreserved() {
        eq(List.of(25, 35, 56, 57, 101), PowerUpScheduleRules.bossRounds(),
                "boss round set unchanged (25, 35, 56, 57, 101)");
        for (final int bossRound : PowerUpScheduleRules.bossRounds()) {
            for (int ik = 1; ik <= 2; ik++) {
                for (int ma = 1; ma <= 2; ma++) {
                    for (int shop = 1; shop <= 3; shop++) {
                        check(PowerUpScheduleRules.dropsForRound(bossRound, ik, ma, shop).isEmpty(),
                                "boss R" + bossRound + " has no scheduled drops for patterns "
                                        + ik + "/" + ma + "/" + shop);
                    }
                }
            }
        }
        eq(List.of(PowerUpType.MAX_AMMO), PowerUpScheduleRules.dropsForRound(102, 1, 1, 1),
                "R102 keeps Max Ammo for maxAmmo pattern 1");
        eq(List.of(PowerUpType.MAX_AMMO), PowerUpScheduleRules.dropsForRound(102, 2, 2, 3),
                "R102 keeps Max Ammo for maxAmmo pattern 2");
        eq(List.of(PowerUpType.SHOPPING_SPREE), PowerUpScheduleRules.dropsForRound(55, 1, 1, 1),
                "R55 keeps Shopping Spree (shopping pattern 1, [remake] unchanged)");
        eq(List.of(PowerUpType.SHOPPING_SPREE), PowerUpScheduleRules.dropsForRound(105, 1, 1, 1),
                "R105 keeps Shopping Spree (shopping pattern 1, [remake] unchanged)");
        check(PowerUpScheduleRules.dropsForRound(24, 2, 2, 1).isEmpty(),
                "R24 with IK pattern 2 and MA pattern 2 is still empty (R24 removed from IK pattern 2)");
        eq(List.of(PowerUpType.INSTA_KILL), PowerUpScheduleRules.dropsForRound(23, 1, 1, 1),
                "R23 still has Insta Kill (IK pattern 1's last round)");
        eq(List.of(PowerUpType.INSTA_KILL), PowerUpScheduleRules.dropsForRound(21, 2, 2, 1),
                "R21 still has Insta Kill (IK pattern 2's last round)");

        // The schedule only ever yields the three core types: the random trio
        // (Double Gold / Carpenter / Bonus Gold) is never scheduled, there are
        // no duplicates, and at most 3 drops per round.
        final Set<PowerUpType> core = Set.of(PowerUpType.INSTA_KILL, PowerUpType.MAX_AMMO,
                PowerUpType.SHOPPING_SPREE);
        final Set<PowerUpType> randomOnly = Set.of(PowerUpType.DOUBLE_GOLD, PowerUpType.CARPENTER,
                PowerUpType.BONUS_GOLD);
        for (int round = PowerUpScheduleRules.MIN_ROUND; round <= PowerUpScheduleRules.MAX_ROUND; round++) {
            for (int ik = 1; ik <= 2; ik++) {
                for (int ma = 1; ma <= 2; ma++) {
                    for (int shop = 1; shop <= 3; shop++) {
                        final List<PowerUpType> drops = PowerUpScheduleRules.dropsForRound(round, ik, ma, shop);
                        check(drops.size() <= 3, "R" + round + " schedules at most 3 drops");
                        final Set<PowerUpType> unique = new HashSet<>(drops);
                        check(unique.size() == drops.size(), "R" + round + " has no duplicate scheduled drops");
                        for (final PowerUpType type : drops) {
                            check(core.contains(type), "R" + round + " scheduled drop " + type
                                    + " is one of the three core power-ups");
                            check(!randomOnly.contains(type), "R" + round + " never schedules random-only " + type);
                        }
                    }
                }
            }
        }
    }

    // ------------------------------------------------------------------
    // 8. Hover-placement fix (task-52 y=3.0 anomaly + world/footprint fallback)
    // ------------------------------------------------------------------

    private static void testHoverRules() {
        // --- footprint samples ---
        final List<PowerUpHoverRules.HorizontalOffset> offsets = PowerUpHoverRules.footprintOffsets();
        eq(9, offsets.size(), "hover footprint has 9 samples");
        boolean hasCenter = false;
        boolean hasLeft = false;
        boolean hasRight = false;
        for (final PowerUpHoverRules.HorizontalOffset offset : offsets) {
            check(Double.isFinite(offset.dx()) && Double.isFinite(offset.dz()), "footprint offset is finite");
            check(Math.abs(offset.dx()) <= PowerUpHoverRules.FOOTPRINT_HALF_WIDTH + 1e-9,
                    "footprint dx within half width");
            check(Math.abs(offset.dz()) <= PowerUpHoverRules.FOOTPRINT_HALF_WIDTH + 1e-9,
                    "footprint dz within half width");
            if (offset.dx() == 0.0 && offset.dz() == 0.0) {
                hasCenter = true;
            }
            if (offset.dx() < 0.0) {
                hasLeft = true;
            }
            if (offset.dx() > 0.0) {
                hasRight = true;
            }
        }
        check(hasCenter, "footprint includes the origin sample (0, 0)");
        check(hasLeft && hasRight, "footprint samples both sides horizontally");

        // The RCON position (0.5, 72.0, 8.9) is on block z=8's boundary; the
        // footprint must reach the neighbouring block column z=9 that holds the
        // real floor the player is actually standing on.
        boolean reachesFloorColumn = false;
        boolean reachesOtherColumn = false;
        for (final PowerUpHoverRules.HorizontalOffset offset : offsets) {
            final int bx = (int) Math.floor(0.5 + offset.dx());
            final int bz = (int) Math.floor(8.9 + offset.dz());
            if (bx == 0 && bz == 9) {
                reachesFloorColumn = true;
            }
            if (bx == 0 && bz == 8) {
                reachesOtherColumn = true;
            }
        }
        check(reachesFloorColumn, "footprint at spawn (0.5, 8.9) checks block column z=9 (the real floor)");
        check(reachesOtherColumn, "footprint at spawn (0.5, 8.9) still checks block column z=8");

        // --- accepted surface window ---
        check(PowerUpHoverRules.acceptableSurface(72.0, 72.0), "floor top 72.0 at origin y=72 is acceptable");
        check(PowerUpHoverRules.acceptableSurface(72.0, 72.0625),
                "carpet top 72.0625 (inside the tolerance) is acceptable");
        check(PowerUpHoverRules.acceptableSurface(72.0, 72.6), "tolerance upper boundary 72.6 is inclusive");
        check(!PowerUpHoverRules.acceptableSurface(72.0, 72.61), "surface above the tolerance is rejected");
        check(PowerUpHoverRules.acceptableSurface(72.0, 8.0), "max-drop lower boundary 8.0 is inclusive");
        check(!PowerUpHoverRules.acceptableSurface(72.0, 7.99), "surface below MAX_FLOOR_DISTANCE is rejected");
        check(!PowerUpHoverRules.acceptableSurface(72.0, 1.0),
                "world-bottom floor top 1.0 is NOT acceptable for an origin at y=72");
        check(!PowerUpHoverRules.acceptableSurface(72.0, Double.NaN), "NaN surface is rejected");
        check(!PowerUpHoverRules.acceptableSurface(Double.NaN, 72.0), "NaN origin is rejected");
        check(!PowerUpHoverRules.acceptableSurface(72.0, Double.POSITIVE_INFINITY),
                "infinite surface is rejected");
        check(!PowerUpHoverRules.acceptableSurface(72.0, Double.NEGATIVE_INFINITY),
                "negative infinite surface is rejected");

        // --- selectFloorTop / hoverItemY ---
        eq(72.0, PowerUpHoverRules.selectFloorTop(72.0, 72.0, true), "selectFloorTop keeps an acceptable floor");
        eq(72.0, PowerUpHoverRules.selectFloorTop(72.0, 1.0, true),
                "selectFloorTop rejects the world-bottom floor and falls back to origin Y");
        eq(72.0, PowerUpHoverRules.selectFloorTop(72.0, 72.0, false),
                "selectFloorTop falls back to origin Y when no surface was found");

        eq(73.0, PowerUpHoverRules.hoverItemY(72.0, 72.0, true),
                "normal floor -> item hovers at 73.0 (1 block)");
        eq(73.0, PowerUpHoverRules.hoverItemY(72.0, 72.0, false),
                "no surface found -> item hovers at itemY(origin=72) = 73.0");
        eq(73.0, PowerUpHoverRules.hoverItemY(72.0, 1.0, true),
                "the old world-bottom result (top 1.0) is ignored -> 73.0");
        // Root cause of the RCON y=3.0: Block#getCollisionShape() returns
        // block-relative boxes, so the old scan's box.getMaxY() = 1.0 became
        // itemY(1.0) = 3.0 for every full floor block. The runtime fix adds the
        // block Y before these world-space rules (block y=71 + 1.0 = 72.0).
        eq(2.0, PowerUpDisplayRules.itemY(1.0),
                "old raw local box top 1.0 now gives itemY(1.0) = 2.0, not the old 3.0");
        eq(73.0, PowerUpHoverRules.hoverItemY(72.0, 1.0, true),
                "the raw local top 1.0 is not a world-space floor top -> ignored -> 73.0");
        eq(73.0, PowerUpHoverRules.hoverItemY(72.0, 72.0, true),
                "with the block Y added (71 + 1.0 = 72.0) a full floor block -> 73.0");
        check(PowerUpHoverRules.hoverItemY(72.0, 1.0, true) != 2.0,
                "a rejected raw top never produces the old y=3.0 anomaly");
        eq(73.0, PowerUpHoverRules.hoverItemY(75.0, 72.0, true),
                "mid-air death at y=75 anchors on the floor top 72 -> 73.0");
        eq(73.0625, PowerUpHoverRules.hoverItemY(72.0625, 72.0625, true),
                "carpet floor top 72.0625 -> 73.0625");
        eq(96.0, PowerUpHoverRules.hoverItemY(95.0, 95.0, true), "higher floor y=95 -> 96.0");
        eq(61.0, PowerUpHoverRules.hoverItemY(60.0, 60.0, false),
                "death over a void at y=60 anchors at the death spot -> 61.0 (not world bottom)");
        eq(73.0, PowerUpHoverRules.hoverItemY(72.0, 80.0, true),
                "a surface above the tolerance is ignored -> itemY(origin) = 73.0");

        // --- bounded downward scan window ---
        eq(8, PowerUpHoverRules.lowestScanY(72.0, -64), "scan window for y=72 in a min -64 world starts at 8");
        eq(11, PowerUpHoverRules.lowestScanY(75.5, -64), "scan window for y=75.5 starts at 11");
        eq(-64, PowerUpHoverRules.lowestScanY(0.0, -64), "scan window for y=0 reaches world min");
        eq(-64, PowerUpHoverRules.lowestScanY(-60.0, -64), "scan window clamps to the world min height");
        check(PowerUpHoverRules.lowestScanY(72.0, -64) >= 8,
                "y=72 scan never descends to the world-bottom floor (1)");
        check(PowerUpHoverRules.MAX_FLOOR_DISTANCE >= 32.0 && PowerUpHoverRules.MAX_FLOOR_DISTANCE <= 128.0,
                "MAX_FLOOR_DISTANCE covers dome-height deaths but stays bounded");
    }

    // ------------------------------------------------------------------
    // 9. task-23: real dropped Item entity rules (hover height + no auto pickup)
    // ------------------------------------------------------------------

    /**
     * Pins the pure constants that back the 2026-12-21 task-23 change from a
     * static {@code ItemDisplay} to a real dropped {@code Item} entity:
     *
     * <ul>
     *   <li>the Item hovers 2.0 blocks above the floor top (item centre
     *       {@code floorTop + 2.0}, title 0.8 above it) — the same hover height
     *       fix as task-52, applied to the Item entity's spawn Y;</li>
     *   <li>its pickup delay is the vanilla "never auto-pickup" sentinel
     *       {@code 32767} (Paper clamps {@code setPickupDelay(int)} to
     *       {@code Math.min(ticks, 32767)} and the server special-cases 32767 as
     *       never decremented / never player-pickable), so the dropped Item is
     *       never auto-consumed by vanilla pickup or mobs — only the service's
     *       proximity sweep claims it;</li>
     *   <li>the existing proximity reach still lets a player standing on the
     *       floor below the 2-block-high Item claim it.</li>
     * </ul>
     */
    private static void testItemDropEntityRules() {
        eq(32_767L, (long) PowerUpDisplayRules.VANILLA_NEVER_PICKUP_DELAY,
                "task-23: dropped power-up Item pickup delay is the vanilla never-pickup sentinel 32767");
        eq((long) Short.MAX_VALUE, (long) PowerUpDisplayRules.VANILLA_NEVER_PICKUP_DELAY,
                "task-23: 32767 is Short.MAX_VALUE (Paper clamp + server special case)");
        check(PowerUpDisplayRules.VANILLA_NEVER_PICKUP_DELAY > 0,
                "task-23: the never-pickup delay is a positive pickup-blocking value");

        eq(1.0, PowerUpDisplayRules.ITEM_HOVER_ABOVE_FLOOR,
                "2026-12-22: the dropped Item floats one block above the floor top");
        check(Math.abs(PowerUpDisplayRules.itemY(72.0) - 73.0) < 1e-9,
                "floor top 72 -> Item spawn Y 73.0 (one-block hover)");
        check(Math.abs(PowerUpDisplayRules.titleY(72.0) - 73.8) < 1e-9,
                "floating TextDisplay title stays at item + 0.8 = 73.8");
        check(Math.abs(PowerUpHoverRules.hoverItemY(72.0, 72.0, true) - 73.0) < 1e-9,
                "hoverLocation result 73.0 feeds the Item spawn directly");
        check(Math.abs(PowerUpHoverRules.hoverItemY(72.0, 1.0, true) - 73.0) < 1e-9,
                "the block-Y fix still yields 73.0 (never the old y=3.0)");

        // Player standing on the floor below a one-block-high Item at y=73.0.
        check(PowerUpDisplayRules.isWithinPickupRange(0.5, 73.0, 0.5, 0.5, 72.0, 0.5),
                "a player standing on the floor can claim the ground-level drop");
        check(PowerUpDisplayRules.isWithinPickupRange(0.0, 73.0, 0.0, 1.7, 72.0, 0.0),
                "task-23: horizontal 1.7 blocks (inside the 1.75 radius) is claimable");
        check(!PowerUpDisplayRules.isWithinPickupRange(0.0, 73.0, 0.0, 1.8, 72.0, 0.0),
                "task-23: horizontal 1.8 blocks (outside the 1.75 radius) is rejected");
        check(!PowerUpDisplayRules.isWithinPickupRange(0.0, 73.0, 0.0, 0.0, 69.0, 0.0),
                "a player far below the ground-level item is outside the pickup reach");
        check(!PowerUpDisplayRules.isWithinPickupRange(0.0, 73.0, 0.0, 0.0, 75.0, 0.0),
                "a player above the item beyond pickup reach is outside the pickup reach");
        eq(1.75, PowerUpDisplayRules.PICKUP_RADIUS_XZ,
                "task-23: the manual proximity pickup radius is unchanged (1.75)");
        eq(2.4, PowerUpDisplayRules.PICKUP_RANGE_ABOVE,
                "task-23: the manual pickup upward reach is unchanged (2.4: 2-block-high Item pickable)");
    }

    // ------------------------------------------------------------------
    // 10. 2026-12-23: drops near windows always land on the repair carpet
    // ------------------------------------------------------------------

    private static void testWindowRelocation() {
        final WindowDefinition w2 = new WindowDefinition(
                "win_parkentrance_w2", "park_entrance",
                new BlockPos(-14, 71, 17),
                List.of(
                        new BlockPos(-15, 73, 16), new BlockPos(-15, 74, 16),
                        new BlockPos(-15, 73, 17), new BlockPos(-15, 74, 17),
                        new BlockPos(-15, 73, 18), new BlockPos(-15, 74, 18)),
                List.of(), "", true, "test");
        final WindowDefinition w1 = new WindowDefinition(
                "win_parkentrance_w1", "park_entrance",
                new BlockPos(-14, 71, 7),
                List.of(
                        new BlockPos(-15, 73, 6), new BlockPos(-15, 74, 6),
                        new BlockPos(-15, 73, 7), new BlockPos(-15, 74, 7),
                        new BlockPos(-15, 73, 8), new BlockPos(-15, 74, 8)),
                List.of(), "", true, "test");
        final WindowDefinition bumper = new WindowDefinition(
                "win_bumper_n1", "bumper_cars",
                new BlockPos(25, 72, -9),
                List.of(
                        new BlockPos(24, 74, -10), new BlockPos(24, 75, -10),
                        new BlockPos(25, 74, -10), new BlockPos(25, 75, -10),
                        new BlockPos(26, 74, -10), new BlockPos(26, 75, -10)),
                List.of(), "", true, "test");
        final WindowDefinition withSill = new WindowDefinition(
                "win_parkentrance_n1", "park_entrance",
                new BlockPos(-6, 71, -3),
                List.of(
                        new BlockPos(-7, 73, -4), new BlockPos(-7, 74, -4),
                        new BlockPos(-7, 73, -3), new BlockPos(-7, 74, -3),
                        new BlockPos(-7, 73, -2), new BlockPos(-7, 74, -2)),
                List.of(new BlockPos(-7, 72, -4), new BlockPos(-7, 72, -3), new BlockPos(-7, 72, -2)),
                "", true, "test");
        final List<WindowDefinition> windows = List.of(w1, w2, bumper, withSill);

        // Drop physically inside the window opening (logged 00:58:12 example).
        final PowerUpWindowRules.Relocation inside = PowerUpWindowRules
                .findRelocation(-15.45, 72.0, 16.5, windows).orElseThrow();
        eq("win_parkentrance_w2", inside.windowId(), "inside w2 opening selects w2");
        near(-13.5, inside.x(), "w2 relocation lands on the repair carpet centre X");
        near(71.5, inside.y(), "w2 relocation uses the carpet block Y + 0.5");
        near(17.5, inside.z(), "w2 relocation lands on the repair carpet centre Z");

        // Outer corner/ledge case the old 3.5-trigger-radius rule missed:
        // distance from the trigger centre is ~3.81, but it is only 2 blocks
        // from the board footprint.
        final Optional<PowerUpWindowRules.Relocation> outerCorner =
                PowerUpWindowRules.findRelocation(-17.0, 72.0, 16.0, windows);
        check(outerCorner.isPresent(), "drop at the outer window corner is captured by opening footprint");
        eq("win_parkentrance_w2", outerCorner.get().windowId(), "outer corner relocates to w2 carpet");

        // Outside the window along its width (z below the board span).
        final Optional<PowerUpWindowRules.Relocation> outsideWidth =
                PowerUpWindowRules.findRelocation(-16.5, 72.0, 15.2, windows);
        check(outsideWidth.isPresent(), "drop just outside the window width is relocated");
        eq("win_parkentrance_w2", outsideWidth.get().windowId(), "outside-width drop uses w2 carpet");

        // Same opening at the second row / different drop Y still hits.
        check(PowerUpWindowRules.findRelocation(-15.0, 74.2, 18.4, windows).isPresent(),
                "drop on the upper row of the opening still relocates");

        // Three blocks from the footprint is inclusive; 3.2 is outside.
        check(PowerUpWindowRules.findRelocation(-18.0, 72.0, 17.5, windows).isPresent(),
                "opening margin 3.0 is inclusive");
        check(PowerUpWindowRules.findRelocation(-18.2, 72.0, 17.5, windows).isEmpty(),
                "drop 3.2 blocks from the opening stays where it fell");

        // Far inside the room / other floors are not pulled onto the carpet.
        check(PowerUpWindowRules.findRelocation(-9.0, 72.0, 17.5, windows).isEmpty(),
                "drop well inside the room is not relocated");
        check(PowerUpWindowRules.findRelocation(-16.0, 85.0, 17.5, windows).isEmpty(),
                "drop far above the window is not relocated to the floor below");

        // Trigger centre maps to itself (no-op).
        final PowerUpWindowRules.Relocation atTrigger = PowerUpWindowRules
                .findRelocation(-13.5, 72.0, 17.5, windows).orElseThrow();
        eq("win_parkentrance_w2", atTrigger.windowId(), "drop on the carpet keeps w2");
        near(-13.5, atTrigger.x(), "trigger centre X unchanged");
        near(17.5, atTrigger.z(), "trigger centre Z unchanged");

        // Multiple windows: the closest opening/carpet wins.
        final PowerUpWindowRules.Relocation nearW1 = PowerUpWindowRules
                .findRelocation(-15.45, 72.0, 8.2, windows).orElseThrow();
        eq("win_parkentrance_w1", nearW1.windowId(), "drop near w1 selects w1, not w2");
        near(-13.5, nearW1.x(), "w1 target X");
        near(7.5, nearW1.z(), "w1 target Z");

        // Bumper Cars window is one block higher: target Y follows its trigger.
        final PowerUpWindowRules.Relocation bumperDrop = PowerUpWindowRules
                .findRelocation(24.0, 74.0, -10.5, windows).orElseThrow();
        eq("win_bumper_n1", bumperDrop.windowId(), "bumper window selects win_bumper_n1");
        near(25.5, bumperDrop.x(), "bumper target X");
        near(72.5, bumperDrop.y(), "bumper target uses trigger y=72 + 0.5");
        near(-8.5, bumperDrop.z(), "bumper target Z");

        // Sill blocks are part of the opening footprint/vertical band.
        check(PowerUpWindowRules.findRelocation(-7.2, 72.5, -3.0, windows).isPresent(),
                "special n1 window with a sill is captured");

        // Defensive inputs.
        check(PowerUpWindowRules.findRelocation(Double.NaN, 72.0, 17.5, windows).isEmpty(),
                "NaN drop coordinates are rejected");
        check(PowerUpWindowRules.findRelocation(-15.45, 72.0, 16.5, List.of()).isEmpty(),
                "empty window list returns no relocation");
        check(PowerUpWindowRules.findRelocation(-15.45, 72.0, 16.5, null).isEmpty(),
                "null window list returns no relocation");
        near(0.0, PowerUpWindowRules.horizontalDistanceToOpening(-15.0, 17.0, -15.0, -14.0, 16.0, 19.0),
                "point over the opening footprint has zero horizontal distance");
        near(2.0, PowerUpWindowRules.horizontalDistanceToOpening(-17.0, 17.0, -15.0, -14.0, 16.0, 19.0),
                "point two blocks outside the opening footprint has distance 2");
    }
}
