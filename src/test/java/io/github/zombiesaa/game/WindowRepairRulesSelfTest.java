package io.github.zombiesaa.game;

import io.github.zombiesaa.map.BlockPos;
import io.github.zombiesaa.map.WindowRepairRules;
import io.github.zombiesaa.map.WindowRepairRules.RepairOutcome;
import io.github.zombiesaa.map.WindowRepairRules.RepairState;
import io.github.zombiesaa.map.WindowRepairRules.RepairTick;

import java.util.HashSet;
import java.util.List;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;

/**
 * Dependency-free self-test for the 2026-12-20 NamuWiki window-repair rules
 * ({@link WindowRepairRules}): 2.0 repair reach (the 1×3 repair carpet plus one
 * block around it), the "can break this window"
 * blocker (interior/distant enemies never block), and the per-window single
 * owner + 1 s board timer (multi-player squatting does not speed it up).
 *
 * <p>JDK only: run with plugin/target/classes on the classpath (no Paper API).
 * See scripts/test-windowrepair.ps1.</p>
 */
public final class WindowRepairRulesSelfTest {
    private static int passed = 0;

    private static void check(final boolean ok, final String name) {
        if (!ok) {
            throw new AssertionError("FAIL: " + name);
        }
        passed++;
    }

    private static void eq(final Object expected, final Object actual, final String name) {
        if (!Objects.equals(expected, actual)) {
            throw new AssertionError("FAIL: " + name + " (expected=" + expected + ", actual=" + actual + ")");
        }
        passed++;
    }

    private static UUID id(final int n) {
        return new UUID(0L, 5_000L + n);
    }

    public static void main(final String[] args) {
        testRepairRange();
        testBreakReach();
        testOccupancyAndTimer();
        System.out.println("WINDOW_REPAIR_SELFTEST_PASS=" + passed);
    }

    // ------------------------------------------------------------------ range

    private static void testRepairRange() {
        // AA repair carpet at (-14,71,7): 3D centre (-13.5, 71.5, 7.5); stone floor
        // at y=70; the carpet row continues along z: (-14,71,6), (-14,71,7),
        // (-14,71,8). 2026-12-20 user correction: repairing must also work one
        // block outside either end of that 1×3 carpet (z=5 and z=9).
        eq(2.0, WindowRepairRules.WINDOW_REPAIR_RANGE,
                "repair range constant is 2.0 blocks (carpet + one block around it)");
        eq(1000L, WindowRepairRules.WINDOW_REPAIR_INTERVAL_MILLIS, "repair interval is 1 s per board");

        check(WindowRepairRules.withinRepairRange(-13.5, 71.0625, 7.5, -14, 71, 7),
                "standing on the centre repair carpet (feet 71.0625) is in range");
        check(WindowRepairRules.withinRepairRange(-13.0, 71.0625, 7.5, -14, 71, 7),
                "carpet edge (0.5 horizontal) is in range");
        check(WindowRepairRules.withinRepairRange(-12.5, 71.0, 7.5, -14, 71, 7),
                "standing on the adjacent stone block centre (1.0 horizontal) is in range");
        check(WindowRepairRules.withinRepairRange(-11.5, 71.0, 7.5, -14, 71, 7),
                "2.0 blocks from the trigger centre (inclusive boundary) is in range");
        check(!WindowRepairRules.withinRepairRange(-11.4, 71.0, 7.5, -14, 71, 7),
                "2.1 blocks from the trigger centre is out of range");
        check(WindowRepairRules.withinRepairRange(-13.5, 71.0625, 6.5, -14, 71, 7),
                "far carpet end along -z (1.0) is in range");
        check(WindowRepairRules.withinRepairRange(-13.5, 71.0, 9.5, -14, 71, 7),
                "one block beyond the +z carpet end (2.0) is in range");
        check(WindowRepairRules.withinRepairRange(-13.5, 71.0, 5.5, -14, 71, 7),
                "one block beyond the -z carpet end (2.0) is in range");
        check(!WindowRepairRules.withinRepairRange(-13.5, 71.0, 9.6, -14, 71, 7),
                "2.1 blocks beyond the trigger centre along z is out of range");
        check(!WindowRepairRules.withinRepairRange(-13.5, 73.5, 7.5, -14, 71, 7),
                "a player on another floor (feet 73.5) is out of range");
        check(!WindowRepairRules.withinRepairRange(-13.5, 70.0, 7.5, -14, 71, 7),
                "a player one floor below (feet 70.0) is out of range");
        check(WindowRepairRules.withinRepairRange(0.5, 72.0625, 0.5, 0, 72, 0),
                "trigger at y=72: standing on its carpet (feet 72.0625) is in range");
        check(WindowRepairRules.withinRepairRange(1.5, 73.0, 0.5, 0, 72, 0),
                "trigger at y=72: adjacent floor block centre (feet 73.0, 1.0 horizontal) is in range");
        check(WindowRepairRules.withinRepairRange(2.5, 73.0, 0.5, 0, 72, 0),
                "trigger at y=72: 2.0 blocks horizontally is in range");
        check(!WindowRepairRules.withinRepairRange(2.6, 73.0, 0.5, 0, 72, 0),
                "trigger at y=72: 2.1 blocks horizontally is out of range");
        check(!WindowRepairRules.withinRepairRange(0.5, 74.5, 0.5, 0, 72, 0),
                "trigger at y=72: two floors above is out of range");
    }

    // ------------------------------------------------------------ break reach

    private static void testBreakReach() {
        final BlockPos board = new BlockPos(-15, 73, 6); // centre X/Z (-14.5, 6.5), base Y 73
        eq(2.25, WindowRepairRules.distanceSqToBoard(-16.0, 73.0, 6.5, board),
                "board distance^2 = dx^2+dy^2+dz^2 with base Y (1.5^2 = 2.25)");
        check(WindowRepairRules.canBreakBoard(false, -16.0, 73.0, 6.5, board, 2.5),
                "exterior zombie 1.5 blocks from an intact board can break it");
        check(!WindowRepairRules.canBreakBoard(true, -16.0, 73.0, 6.5, board, 2.5),
                "interior zombie at the same spot does NOT count (can repair with enemies inside)");
        check(WindowRepairRules.canBreakBoard(false, -17.0, 73.0, 6.5, board, 2.5),
                "break reach is inclusive at exactly 2.5 blocks");
        check(!WindowRepairRules.canBreakBoard(false, -17.1, 73.0, 6.5, board, 2.5),
                "exterior zombie 2.6 blocks away cannot break / does not block");
        check(!WindowRepairRules.canBreakBoard(false, -25.0, 73.0, 6.5, board, 2.5),
                "distant exterior zombie does not block");
        check(!WindowRepairRules.canBreakBoard(false, -16.0, 76.0, 6.5, board, 2.5),
                "zombie 3 blocks above the board is out of reach");
        check(!WindowRepairRules.canBreakBoard(false, -16.0, 73.0, 6.5, board, 0.0),
                "zero break radius can never reach a board");

        // One window: 3x2 intact boards at x=-15, y=73/74, z=6/7/8.
        final List<BlockPos> intact = List.of(
                new BlockPos(-15, 73, 6), new BlockPos(-15, 73, 7), new BlockPos(-15, 73, 8),
                new BlockPos(-15, 74, 6), new BlockPos(-15, 74, 7), new BlockPos(-15, 74, 8));
        check(WindowRepairRules.canBreakWindow(false, -16.5, 73.0, 7.5, intact, 2.5),
                "exterior zombie within 2.5 of an intact board is a can-break blocker");
        check(!WindowRepairRules.canBreakWindow(true, -16.5, 73.0, 7.5, intact, 2.5),
                "interior zombie next to the same boards does NOT block (window still repairable)");
        check(!WindowRepairRules.canBreakWindow(false, -25.0, 73.0, 7.5, intact, 2.5),
                "distant exterior zombie does not block");
        check(!WindowRepairRules.canBreakWindow(false, -16.5, 73.0, 7.5, List.of(), 2.5),
                "fully broken window (no intact boards) is never blocked");
        check(!WindowRepairRules.canBreakWindow(false, -16.5, 73.0, 7.5, null, 2.5),
                "null intact-board list is never blocked");
        // Only one intact board remains far from the zombie; the boards it stands
        // next to are already broken and therefore do not count.
        final List<BlockPos> farIntactOnly = List.of(new BlockPos(-15, 74, 8));
        check(!WindowRepairRules.canBreakWindow(false, -16.0, 73.0, 6.5, farIntactOnly, 2.5),
                "already broken boards do not count: only intact boards within reach block");
        // Cooldown is deliberately not part of the pure predicate (no clock):
        // MapRuntime.windowUnderAttack never consults nextWindowBreak, so a
        // zombie waiting out its 1.5 s cooldown at the boards still blocks.
        check(WindowRepairRules.canBreakWindow(false, -16.0, 73.0, 7.5, intact, 2.5),
                "a zombie at the boards still counts while its break cooldown runs");
    }

    // ------------------------------------------------- occupancy + 1 s timer

    private static void testOccupancyAndTimer() {
        final UUID a = id(1);
        final UUID b = id(2);
        final UUID c = id(3);
        final UUID d = id(4);
        final List<UUID> four = List.of(a, b, c, d);

        // ---- first tick: the first (nearest) eligible sneaker claims the window ----
        final RepairTick first = WindowRepairRules.advanceRepair(null, four, false, 0L);
        eq(RepairOutcome.WAITING, first.outcome(), "first tick: owner claimed, waiting for the 1 s preamble");
        eq(a, first.actor(), "first tick: first (nearest) candidate A becomes the owner");
        eq(true, first.started(), "first tick: started flag for the crouch sound");
        eq(a, first.state().owner(), "state stores the single owner A");
        eq(1000L, first.state().nextRepairAtMillis(), "first board due after 1 s");
        eq(false, first.state().blockedNotified(), "no blocked flag when not blocked");

        RepairTick tick = WindowRepairRules.advanceRepair(first.state(), four, false, 500L);
        eq(RepairOutcome.WAITING, tick.outcome(), "t=0.5 s: still waiting");
        eq(false, tick.started(), "t=0.5 s: owner already started (no new crouch sound)");
        eq(a, tick.actor(), "t=0.5 s: owner still A");
        eq(1000L, tick.state().nextRepairAtMillis(), "t=0.5 s: deadline unchanged");

        tick = WindowRepairRules.advanceRepair(tick.state(), four, false, 1000L);
        eq(RepairOutcome.REPAIR, tick.outcome(), "t=1.0 s: first board is due");
        eq(a, tick.actor(), "t=1.0 s: only owner A repairs / gets the +10 G");
        eq(2000L, tick.state().nextRepairAtMillis(), "next board due one second later");

        tick = WindowRepairRules.advanceRepair(tick.state(), four, false, 1500L);
        eq(RepairOutcome.WAITING, tick.outcome(), "t=1.5 s: waiting for the next second");
        eq(a, tick.actor(), "t=1.5 s: owner still A");

        tick = WindowRepairRules.advanceRepair(tick.state(), four, false, 2000L);
        eq(RepairOutcome.REPAIR, tick.outcome(), "t=2.0 s: second board due");
        eq(a, tick.actor(), "t=2.0 s: still only A");

        // ---- 4 players squatting at one window for 3 s -> still 3 boards, all A ----
        RepairState sim = RepairState.NONE;
        int repairs = 0;
        final Set<UUID> actors = new HashSet<>();
        for (long t = 0L; t <= 3000L; t += 100L) {
            final RepairTick step = WindowRepairRules.advanceRepair(sim, four, false, t);
            sim = step.state();
            if (step.outcome() == RepairOutcome.REPAIR) {
                repairs++;
                actors.add(step.actor());
            }
            if (step.started() && step.outcome() != RepairOutcome.WAITING) {
                throw new AssertionError("FAIL: started=true outside WAITING at t=" + t);
            }
        }
        eq(3, repairs, "4 players for 3 s at one window -> only 3 boards (1/s total, no speed-up)");
        eq(Set.of(a), actors, "only the single owner A ever gets a board / the +10 G");
        eq(4000L, sim.nextRepairAtMillis(), "after the t=3.0 s board the next deadline is t=4.0 s");

        // ---- owner leaves: next candidate B takes over with a fresh 1 s preamble ----
        final RepairTick afterLeave = WindowRepairRules.advanceRepair(sim, List.of(b, c, d), false, 3100L);
        eq(RepairOutcome.WAITING, afterLeave.outcome(), "A left -> B claims, waiting a fresh 1 s");
        eq(b, afterLeave.actor(), "A left -> next candidate B becomes owner");
        eq(true, afterLeave.started(), "new owner B starts a fresh preamble");
        eq(4100L, afterLeave.state().nextRepairAtMillis(), "B's first board due 1 s after claiming");
        final RepairTick bTime = WindowRepairRules.advanceRepair(afterLeave.state(), List.of(b, c, d), false, 4100L);
        eq(RepairOutcome.REPAIR, bTime.outcome(), "t+1 s: B repairs the board");
        eq(b, bTime.actor(), "B gets the board / +10 G");

        // ---- an existing owner is never stolen by a re-ordered candidate list ----
        final RepairTick kept = WindowRepairRules.advanceRepair(bTime.state(), List.of(c, a, b), false, 4200L);
        eq(RepairOutcome.WAITING, kept.outcome(), "owner kept even if candidates reorder");
        eq(b, kept.actor(), "owner B is not stolen by a new nearest sneaker");
        eq(b, kept.state().owner(), "state still names B as the single owner");

        // ---- nobody sneaking in range -> IDLE, owner released ----
        final RepairTick idle = WindowRepairRules.advanceRepair(kept.state(), List.of(), false, 4300L);
        eq(RepairOutcome.IDLE, idle.outcome(), "nobody sneaking in range -> IDLE");
        eq(null, idle.actor(), "IDLE has no actor");
        eq(null, idle.state().owner(), "IDLE releases the owner");
        eq(RepairState.NONE, WindowRepairRules.advanceRepair(null, null, false, 0L).state(),
                "null candidates -> IDLE / RepairState.NONE");

        // ---- blocked by a can-break zombie: no repair, progress reset, one message ----
        final RepairTick blocked1 = WindowRepairRules.advanceRepair(first.state(), four, true, 500L);
        eq(RepairOutcome.BLOCKED, blocked1.outcome(), "can-break zombie blocks the repair");
        eq(a, blocked1.actor(), "blocked notification goes to the previous owner A");
        eq(true, blocked1.notifyBlocked(), "first blocked tick notifies once");
        eq(false, blocked1.started(), "blocked tick never starts a repair");
        eq(null, blocked1.state().owner(), "blocked resets the owner");
        eq(0L, blocked1.state().nextRepairAtMillis(), "blocked resets the 1 s timer");

        final RepairTick blocked2 = WindowRepairRules.advanceRepair(blocked1.state(), four, true, 600L);
        eq(RepairOutcome.BLOCKED, blocked2.outcome(), "still blocked next tick");
        eq(false, blocked2.notifyBlocked(), "blocked message is not repeated every tick");

        final RepairTick unblocked = WindowRepairRules.advanceRepair(blocked2.state(), four, false, 1000L);
        eq(RepairOutcome.WAITING, unblocked.outcome(), "unblocked -> fresh 1 s preamble");
        eq(true, unblocked.started(), "re-claim after unblocking counts as a new start");
        eq(2000L, unblocked.state().nextRepairAtMillis(), "fresh deadline 1 s after re-claim");
        eq(a, unblocked.state().owner(), "A re-claims the window after unblocking");

        // --- blocked while nobody had started yet: nearest sneaker told once ---
        final RepairTick blockedIdle = WindowRepairRules.advanceRepair(RepairState.NONE, four, true, 0L);
        eq(RepairOutcome.BLOCKED, blockedIdle.outcome(), "blocked while nobody started -> BLOCKED");
        eq(a, blockedIdle.actor(), "blocked message goes to the nearest sneaker");
        eq(true, blockedIdle.notifyBlocked(), "first blocked tick with a candidate notifies once");
        final RepairTick blockedIdle2 = WindowRepairRules.advanceRepair(blockedIdle.state(), four, true, 100L);
        eq(false, blockedIdle2.notifyBlocked(), "second blocked tick is silent");

        // --- blocked with no sneaker nearby: no actor, no message ---
        final RepairTick blockedNobody = WindowRepairRules.advanceRepair(RepairState.NONE, List.of(), true, 0L);
        eq(RepairOutcome.BLOCKED, blockedNobody.outcome(), "blocked with nobody nearby -> BLOCKED");
        eq(null, blockedNobody.actor(), "no actor to notify when nobody is sneaking");
        eq(false, blockedNobody.notifyBlocked(), "nobody -> no notification");
    }
}
