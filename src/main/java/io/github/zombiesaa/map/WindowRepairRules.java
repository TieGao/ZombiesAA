package io.github.zombiesaa.map;

import java.util.List;
import java.util.UUID;

/**
 * Pure (JDK-only) rules for Shift-to-repair windows and for the zombie
 * "can break this window" state that blocks repairs. No Bukkit/Adventure
 * types, so the pure self-tests can load it without the Paper API.
 *
 * <h2>NamuWiki original rules (2026-12-20 user-provided source)</h2>
 * <blockquote>“웅크리기를 1초동안 유지하면 창문 한 칸을 수리하고 10 골드를 얻게
 * 된다.” (Hold sneak for 1 second → repair one board and get 10 gold.)</blockquote>
 * <ul>
 *   <li><b>1 s per board, +10 G</b> — {@link #WINDOW_REPAIR_INTERVAL_MILLIS}:
 *       first board after 1 s of continuous sneaking, then one board per second
 *       while Shift stays held.</li>
 *   <li><b>the repair carpet plus one block around it</b> — the player must be
 *       within {@link #WINDOW_REPAIR_RANGE} of the window's repair trigger
 *       ({@link #withinRepairRange}): horizontal distance to the trigger block
 *       centre (x+0.5, z+0.5) at most 2.0. The AA repair carpet is 1×3 with the
 *       trigger in the middle, so the two carpet ends sit at 1.0 and the
 *       user-required “one block outside the carpet” positions sit at 2.0.
 *       The vertical tolerance around the floor above the trigger block is
 *       unchanged (standing on the carpet or on the floor right next to it
 *       both work).</li>
 *   <li><b>enemies inside do NOT block; enemies that can break the window DO</b>
 *       — “적들이 창문을 부술 수 있는 상태에서는 수리되지 않는다”. A live
 *       tracked zombie blocks a window only when it is NOT on the interior side
 *       and within the window-break radius of one of that window's intact
 *       boards ({@link #canBreakWindow}). Interior enemies and distant enemies
 *       never block. A zombie waiting out its break cooldown still counts.</li>
 *   <li><b>one repairer per window</b> — only one player can repair a given
 *       window at a time; more players crouching at the same window do not
 *       speed it up (only the owner gets the board and the +10 G). See the pure
 *       per-window state machine {@link #advanceRepair}.</li>
 * </ul>
 *
 * <p>[remake] items (no public source): the 1.5 s zombie break interval and the
 * 2.5-block break radius in config; whether a blocking zombie resets the
 * current 1 s progress (we reset) or only pauses it; the exact “Repair blocked
 * …” message text; the claim priority when the owner leaves (nearest eligible
 * sneaker, ties by participant order); non-owners being silently ignored.</p>
 */
public final class WindowRepairRules {
    /**
     * Repair reach: horizontal distance to the trigger block centre. The AA
     * repair carpet is a 1×3 row with the trigger in the middle: the two carpet
     * ends are at 1.0, and the user-required “one block outside the carpet”
     * positions are at 2.0. 2.0 is inclusive at the boundary. (NamuWiki says
     * “about 1 m”, but the actual AA map needs the surrounding ring too —
     * 2026-12-20 user correction: “站在地毯上 + 地毯外扩一格都能修”.)
     */
    public static final double WINDOW_REPAIR_RANGE = 2.0;

    /**
     * Vertical tolerance around the floor above the trigger block. The trigger
     * is a floor marker (e.g. a carpet at {@code trigger.y=71} on a stone floor
     * at y=70): standing on the carpet gives feet Y ≈ 71.0625 and standing on
     * the adjacent stone block gives feet Y = 71.0. Both are within 1.0 of
     * {@code triggerY + 1 = 72}; other floors are rejected.
     */
    public static final double WINDOW_REPAIR_VERTICAL_TOLERANCE = 1.0;

    /** NamuWiki: hold sneak for 1 second → one board repaired (+10 G). */
    public static final long WINDOW_REPAIR_INTERVAL_MILLIS = 1000L;

    private WindowRepairRules() {
    }

    /**
     * Whether a player with feet at ({@code px, py, pz}) is within the repair
     * reach of the trigger block ({@code triggerX/Y/Z}): horizontal distance
     * to the trigger block centre (x+0.5, z+0.5) ≤ 2.0 and feet Y
     * within {@link #WINDOW_REPAIR_VERTICAL_TOLERANCE} of the floor above the
     * trigger block ({@code triggerY + 1}).
     *
     * <p>Verified geometry of the AA repair carpets: trigger
     * {@code light_gray_carpet} at (-14,71,7), floor block below at y=70,
     * carpet row along z at (-14,71,6), (-14,71,7), (-14,71,8), air at
     * (-13,71,7) over a stone floor at y=70. Standing on the carpet: feet Y ≈
     * 71.0625, |Δ to 72| = 0.9375 → in range when horizontal distance ≤ 2.0.
     * The far carpet ends are 1.0 away from the trigger centre, and the block
     * just past either end (-14,71,5) / (-14,71,9) has feet Y = 71.0,
     * |Δ| = 1.0 and horizontal distance 2.0 → in range (inclusive). Standing
     * one block further away (3.0) or on another floor → out of range.</p>
     */
    public static boolean withinRepairRange(final double px, final double py, final double pz,
                                            final int triggerX, final int triggerY, final int triggerZ) {
        final double dx = px - (triggerX + 0.5);
        final double dz = pz - (triggerZ + 0.5);
        if (dx * dx + dz * dz > WINDOW_REPAIR_RANGE * WINDOW_REPAIR_RANGE) {
            return false;
        }
        final double floorY = triggerY + 1.0;
        return Math.abs(py - floorY) <= WINDOW_REPAIR_VERTICAL_TOLERANCE;
    }

    /**
     * Squared distance from a zombie with feet at ({@code zx, zy, zz}) to one
     * window board, using the window-break loop's formula: board block centre
     * X/Z and board base Y ({@code dy = zy - board.y()}). Shared by the break
     * loop and the repair-blocking predicate so both always agree.
     */
    public static double distanceSqToBoard(final double zx, final double zy, final double zz,
                                           final BlockPos board) {
        final double dx = zx - board.centerX();
        final double dy = zy - board.y();
        final double dz = zz - board.centerZ();
        return dx * dx + dy * dy + dz * dz;
    }

    /** Whether a zombie is within {@code breakRadius} of {@code board} (inclusive). */
    public static boolean withinBreakReach(final double zx, final double zy, final double zz,
                                           final BlockPos board, final double breakRadius) {
        if (board == null || breakRadius < 0.0) {
            return false;
        }
        return distanceSqToBoard(zx, zy, zz, board) <= breakRadius * breakRadius;
    }

    /**
     * 2026-12-20 NamuWiki "can break this window" state for one zombie and one
     * intact board: the zombie must be on the EXTERIOR side
     * ({@code zombieOnInteriorSide == false}) and within {@code breakRadius} of
     * the board. Interior zombies and zombies out of reach never count. The
     * zombie's break cooldown does not matter — it still counts while waiting.
     */
    public static boolean canBreakBoard(final boolean zombieOnInteriorSide,
                                        final double zx, final double zy, final double zz,
                                        final BlockPos board, final double breakRadius) {
        return !zombieOnInteriorSide && withinBreakReach(zx, zy, zz, board, breakRadius);
    }

    /**
     * Same "can break this window" state against every intact board of one
     * window: true when the zombie is not on the interior side and within
     * {@code breakRadius} of at least one intact board in {@code intactBoards}.
     * This is the predicate the repair loop uses to decide whether the window is
     * currently blocked ({@code MapRuntime.windowUnderAttack}).
     */
    public static boolean canBreakWindow(final boolean zombieOnInteriorSide,
                                         final double zx, final double zy, final double zz,
                                         final List<BlockPos> intactBoards, final double breakRadius) {
        if (zombieOnInteriorSide || intactBoards == null || intactBoards.isEmpty() || breakRadius < 0.0) {
            return false;
        }
        for (final BlockPos board : intactBoards) {
            if (canBreakBoard(false, zx, zy, zz, board, breakRadius)) {
                return true;
            }
        }
        return false;
    }

    // ------------------------------------------------------------------
    // Per-window occupation + 1 s board timer (pure state machine)
    // ------------------------------------------------------------------

    /** What the caller should do for one window on this tick. */
    public enum RepairOutcome {
        /** Nobody is sneaking in range (and no blocker): nothing to do. */
        IDLE,
        /** Somebody owns the window: the 1 s preamble / wait for the board timer. */
        WAITING,
        /** One board is due now for {@code actor} (the owner): repair it, pay +10 G. */
        REPAIR,
        /** A can-break zombie blocks this window: no repair, progress reset. */
        BLOCKED
    }

    /**
     * Pure per-window repair state: at most one owner and that owner's single
     * 1-second board timer. 2026-12-20 NamuWiki: only ONE player can repair a
     * window at a time; more kneeling players do not make it faster.
     *
     * @param owner              current owner's UUID, or null when nobody owns it
     * @param nextRepairAtMillis the owner's next board deadline (0 when no timer)
     * @param blockedNotified    whether the blocking message was already sent
     *                           while the window stays blocked
     */
    public record RepairState(UUID owner, long nextRepairAtMillis, boolean blockedNotified) {
        public static final RepairState NONE = new RepairState(null, 0L, false);
    }

    /**
     * Result of {@link #advanceRepair} for one window/tick.
     *
     * @param state          next state to store for the window
     * @param outcome        what the caller should do this tick
     * @param actor          the owner (REPAIR/WAITING) or the player to notify
     *                       once when blocked (BLOCKED + notifyBlocked)
     * @param started        true on the tick a player just claimed the window
     *                       (play the crouch sound; the 1 s preamble starts)
     * @param notifyBlocked  true on the single tick a blocker starts blocking
     *                       while somebody was trying to repair
     */
    public record RepairTick(RepairState state, RepairOutcome outcome, UUID actor,
                             boolean started, boolean notifyBlocked) {
    }

    /**
     * Advances one window's repair state by one tick.
     *
     * <p><b>Owner</b>: the current owner is kept while they are still eligible
     * ({@code eligibleByPriority} is the list of participants who are sneaking,
     * not downed and within {@link #withinRepairRange} of this window, ordered
     * nearest first with participant order as the tie-break). Other players
     * never take over while the owner is eligible — they are silently ignored
     * (no progress, no gold). When the owner leaves the list the window is
     * released and handed to the first eligible candidate, whose 1 s timer
     * starts fresh.</p>
     *
     * <p><b>Timer</b>: only the owner's timer exists, so four players squatting
     * at the same window still repair exactly one board per second and only the
     * owner is returned as {@code actor}. A new owner waits 1 s
     * ({@link #WINDOW_REPAIR_INTERVAL_MILLIS}) before the first board; after
     * every {@link RepairOutcome#REPAIR} the deadline moves 1 s forward.</p>
     *
     * <p><b>Blocking</b> ({@code blocked == true}, i.e. a can-break zombie as in
     * {@link #canBreakWindow}): nobody repairs and the owner/progress is reset
     * (the next unblocked attempt starts a fresh 1 s preamble — [remake]; the
     * original does not say whether progress pauses or resets). The first tick
     * of a blocking episode notifies one player once ({@code notifyBlocked});
     * further blocked ticks do not repeat the message.</p>
     *
     * @param previous           the window's state before this tick (null = none)
     * @param eligibleByPriority eligible sneaker ids, nearest first (may be empty/null)
     * @param blocked            whether a live tracked zombie can break this window
     * @param now                caller-provided wall-clock millis
     */
    public static RepairTick advanceRepair(final RepairState previous,
                                           final List<UUID> eligibleByPriority,
                                           final boolean blocked,
                                           final long now) {
        final RepairState prev = previous == null ? RepairState.NONE : previous;
        final List<UUID> candidates = eligibleByPriority == null ? List.of() : eligibleByPriority;
        if (blocked) {
            final UUID target = prev.owner() != null && candidates.contains(prev.owner())
                    ? prev.owner()
                    : (candidates.isEmpty() ? null : candidates.get(0));
            final boolean notify = target != null && !prev.blockedNotified();
            final boolean notified = target != null || prev.blockedNotified();
            return new RepairTick(new RepairState(null, 0L, notified),
                    RepairOutcome.BLOCKED, target, false, notify);
        }
        if (candidates.isEmpty()) {
            return new RepairTick(RepairState.NONE, RepairOutcome.IDLE, null, false, false);
        }
        final UUID owner;
        final boolean started;
        if (prev.owner() != null && candidates.contains(prev.owner())) {
            owner = prev.owner();
            started = false;
        } else {
            owner = candidates.get(0);
            started = true;
        }
        final long deadline = started || prev.nextRepairAtMillis() <= 0L
                ? now + WINDOW_REPAIR_INTERVAL_MILLIS
                : prev.nextRepairAtMillis();
        if (!started && now >= deadline) {
            return new RepairTick(new RepairState(owner, now + WINDOW_REPAIR_INTERVAL_MILLIS, false),
                    RepairOutcome.REPAIR, owner, false, false);
        }
        return new RepairTick(new RepairState(owner, deadline, false),
                RepairOutcome.WAITING, owner, started, false);
    }
}
