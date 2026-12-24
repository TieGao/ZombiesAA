package io.github.zombiesaa.map;

import io.github.zombiesaa.core.content.ComponentType;

import java.util.List;

/**
 * Pure (JDK-only) rules for the AA Bumper Cars <b>Perk Vending Machine</b>
 * ({@code real_perk_vending_bumper}, main trigger = oak_button at 14,72,-7).
 *
 * <p>The machine body occupies x13..16 / y71..76 / z-9..-7 and the button sits
 * on its south face, i.e. the machine faces <b>+Z</b> (south in Minecraft).
 * Since 2026-12-20 15:4x the player marked the whole machine (“贩卖机整体”, 29
 * blocks) and all 29 blocks are configured as exact triggers (the main
 * trigger plus 28 {@code extra-triggers}); clicking any of them routes to the
 * vending machine. {@code radius: 0} keeps the machine exact-trigger-only:
 * clicking an unmarked adjacent block never resolves to it (see
 * {@link MapDefinition#componentAt} / {@link MapDefinition#componentNear}).
 * The interaction <b>range</b> is only about where the player may stand while
 * clicking a marked block.
 *
 * <p><b>Rule history and current union (task-25, 2026-12-21 11:xx feedback):</b>
 * <ol>
 *   <li><b>15:4x — front body-box</b> ({@link #isInFrontBox}): the player had to
 *       stand in front (+Z) of the body, within 1.5 blocks of the front panel
 *       centre plane ({@code front ∈ (-0.25, 1.5]}), inside the X footprint
 *       {@code [minX, maxX + 1]} and within 1 block vertically of the main
 *       trigger's Y. The old constants are restored verbatim from commit
 *       {@code a1f0308}: {@link #VENDING_INTERACTION_RANGE} = 1.5,
 *       {@link #VENDING_FRONT_MARGIN} = 0.25,
 *       {@link #VENDING_VERTICAL_TOLERANCE} = 1.0.</li>
 *   <li><b>2026-12-20 17:2x — touch / proximity</b> ({@link #isTouching}): the
 *       player's hitbox may touch or be within 0.25 blocks of <b>any</b>
 *       marked block from any side (front, sides, back, corners, top).
 *       “售卖机碰到方块就能买”.</li>
 *   <li><b>2026-12-21 — union</b> ({@link #isInFront}): the touch-only rule
 *       made players standing a bit farther in front (positions the old front
 *       box accepted) feel the machine was “点不动了” / “直接不给买了”.
 *       Closing time 2026-12-21 feedback: <b>either</b> the legacy front
 *       body-box <b>or</b> the new touch test passes → interaction allowed.
 *       {@code isInFront(...) = isInFrontBox(...) || isTouching(...)}.</li>
 * </ol>
 * The union is a strict superset of both rules: every old front-box position
 * (e.g. feet at 14.5, 72, -5.0 — 1.5 in front of the plane, gap 0.7 to the
 * face) and every touching side/back/corner/top position passes; clearly far
 * positions (front beyond 1.5 from the plane, more than 0.55 from a face on
 * the sides/back/top, diagonals outside both) still fail. Clicking an unmarked
 * adjacent block is still rejected by {@code componentAt}/{@code componentNear}
 * (exact-only, radius 0) independently of this range union.
 *
 * <p><b>Legacy front-box formula</b> ({@link #isInFrontBox}) for feet
 * {@code (px, py, pz)} and trigger set {@code triggers}: the first non-null
 * entry is the main trigger (its Y is the vertical anchor), while X and Z
 * bounds come from the whole set:
 * <pre>
 *   minX..maxX = x range of all non-null triggers
 *   maxZ       = largest trigger z
 *   mainY      = y of the first non-null trigger (oak_button at (14,72,-7) -> 72)
 *   front = pz - (maxZ + 0.5)                 // +Z distance from the front panel centre plane
 *   pass = front &gt; -0.25 &amp;&amp; front &lt;= 1.5   // VENDING_FRONT_MARGIN / VENDING_INTERACTION_RANGE
 *          &amp;&amp; px &gt;= minX &amp;&amp; px &lt;= maxX + 1.0 // player centre inside the body x footprint
 *          &amp;&amp; |py - mainY| &lt;= 1.0            // VENDING_VERTICAL_TOLERANCE
 * </pre>
 * For the AA machine ({@code maxZ=-7}, {@code mainY=72}, {@code minX=13},
 * {@code maxX=16}): {@code pz ∈ (-6.75, -5.0]}, {@code px ∈ [13.0, 17.0]},
 * {@code py ∈ [71.0, 73.0]}.
 *
 * <p><b>Touch formula</b> ({@link #isTouching}) for a player whose feet are
 * {@code (px, py, pz)}. The vanilla standing player hitbox is the box
 * {@code [px - 0.3, px + 0.3] × [py, py + 1.8] × [pz - 0.3, pz + 0.3]}
 * ({@link #PLAYER_HITBOX_HALF_WIDTH} / {@link #PLAYER_HITBOX_HEIGHT}); a
 * trigger block at {@code (bx, by, bz)} is the unit cube
 * {@code [bx, bx + 1] × [by, by + 1] × [bz, bz + 1]}. It passes when
 * <b>some</b> non-null trigger block satisfies, on <b>every</b> axis,
 * <pre>
 *   gap(player axis range, block axis range) &lt;= VENDING_TOUCH_TOLERANCE   // 0.25
 * </pre>
 * where {@code gap} is {@code 0} when the two ranges overlap (or merely touch)
 * and otherwise the empty space between them. So a player passes when their
 * hitbox touches a marked block or is at most 0.25 blocks away from it: the
 * player centre may be at most {@code 0.3 + 0.25 = 0.55} blocks from a marked
 * block face. Every one of the 29 marked blocks counts, on every side:
 * front (e.g. 14.5, 72, -5.5 against the oak_button block at 14,72,-7: gap
 * 0.2), left/right (13.5 or 17.5, 72, -7.5: gap 0.2), behind (14.5, 72, -9.5),
 * corners (17.5, 72, -9.5: 0.2 on X and Z) and standing on the top marked
 * layers (feet at y=77 touching the y=76 blocks). A player 0.7+ from a face
 * on the sides/back still fails the touch part.
 *
 * <p>All four {@code isInFront} overloads (ComponentDefinition / BlockPos /
 * int x,y,z / List&lt;BlockPos&gt;) evaluate the same union. The click handler
 * ({@code WeaponCombat.canUseVendingMachine} → {@code handleInteract}) and the
 * right-click prompt ({@code MapRuntime.canInteractWithComponent} →
 * {@code interactionHintFor} / {@code nearestComponent}) both call
 * {@code isInFront(component, x, y, z)}, so hint and action always agree.
 */
public final class VendingInteractionRules {
    // ---------------- legacy front body-box rule (restored verbatim from a1f0308)
    /**
     * Maximum +Z distance from the front panel centre plane ({@code maxZ + 0.5})
     * to the player (inclusive): the player may stand at most 1.5 blocks in
     * front of the plane, i.e. pz ≤ -5.0 for the AA machine.
     */
    public static final double VENDING_INTERACTION_RANGE = 1.5;

    /**
     * How far behind the front panel centre plane ({@code maxZ + 0.5}) the
     * player centre may be. The solid body face is at z = maxZ = -7.0, so a
     * player hugging the machine (hitbox half-width 0.3) stops at pz≈-6.7,
     * about 0.2 behind the plane: 0.25 keeps that natural hugging position
     * inside the front zone without letting a player inside the body count.
     */
    public static final double VENDING_FRONT_MARGIN = 0.25;

    /** Vertical tolerance around the main trigger Y (same floor / one block). */
    public static final double VENDING_VERTICAL_TOLERANCE = 1.0;

    // ---------------- touch / proximity rule (task-46, 2026-12-20 17:2x)
    /** Vanilla standing player hitbox half-width (0.6 blocks wide overall). */
    public static final double PLAYER_HITBOX_HALF_WIDTH = 0.3;

    /** Vanilla standing player hitbox height in blocks. */
    public static final double PLAYER_HITBOX_HEIGHT = 1.8;

    /**
     * Extra gap allowed between the player hitbox and a marked trigger block
     * on every axis, inclusive. {@code 0} would be exact hitbox contact; 0.25
     * keeps the natural “standing on the block next to the machine” position
     * (gap 0.2) inside while rejecting a player a full block away from a face
     * (gap ≥ 0.7). The player centre is at most 0.55 blocks from a block face.
     */
    public static final double VENDING_TOUCH_TOLERANCE = 0.25;

    /**
     * 2026-12-21 22:24 (user: “售货机打不开 … 售货机的完整方块我都标记了 让这些
     * 方块都可以被右键交互并打开贩卖机窗口”): the click handler no longer
     * applies any standing-position gate — a right-click on ANY of the 29
     * marked trigger blocks opens the menu. This constant is only the
     * proximity radius for the actionbar prompt (“Right-click to open!”) and
     * for the nearest-component hint scan; it never blocks a click. [remake]
     * prompt radius only.
     */
    public static final double VENDING_HINT_RANGE = 6.0;

    private VendingInteractionRules() {
    }

    /**
     * 2026-12-21 22:24: whether a right-click on a Perk Vending Machine
     * trigger block may open the menu. True for every vending component: the
     * player's position is no longer part of the click gate (the previous
     * front-box / touch union rejected clicks while standing slightly farther
     * from the machine, on the upper level, or mid-jump). Callers still check
     * session RUNNING / participant / not downed. Non-vending components are
     * never handled here (false).
     */
    public static boolean isClickable(final ComponentDefinition component) {
        return component != null && component.type() == ComponentType.PERK_VENDING;
    }

    /**
     * 2026-12-21 23:3x regression fix: the click gate used by
     * {@code WeaponCombat.handleInteract} for EVERY component type. Only the
     * Perk Vending Machine gets a position check, and that check is now
     * position-independent ({@link #isClickable}), so every non-null component
     * click is allowed through to its handler (weapon shops / rifle / shotgun,
     * Ultimate Machine, Lucky Chest, ammo refill, team machine, perk machine,
     * power switch). The batch-6 change accidentally returned
     * {@code isClickable(component)} directly from the shared gate, which is
     * false for every non-vending type and silently swallowed all weapon-shop
     * clicks ("霰弹枪和步枪当前都无法购买了"). This helper keeps that rule in
     * one pure, testable place.
     */
    public static boolean allowsComponentClick(final ComponentDefinition component) {
        if (component == null) {
            return false;
        }
        return component.type() != ComponentType.PERK_VENDING || isClickable(component);
    }

    /**
     * True when {@code (px, py, pz)} is within {@code range} blocks of any
     * non-null trigger block cube of {@code component} (nearest-point distance
     * to the cube). Used only for showing the actionbar hint — never for the
     * click gate. Non-vending components / null / empty trigger lists /
     * non-finite coordinates return false.
     */
    public static boolean isNearAnyTrigger(final ComponentDefinition component,
                                           final double px, final double py, final double pz,
                                           final double range) {
        if (component == null || component.type() != ComponentType.PERK_VENDING
                || !Double.isFinite(px) || !Double.isFinite(py) || !Double.isFinite(pz)
                || !Double.isFinite(range) || range <= 0.0) {
            return false;
        }
        final double rangeSq = range * range;
        for (final BlockPos trigger : component.allTriggers()) {
            if (trigger == null) {
                continue;
            }
            final double dx = pointToRange(px, trigger.x(), trigger.x() + 1.0);
            final double dy = pointToRange(py, trigger.y(), trigger.y() + 1.0);
            final double dz = pointToRange(pz, trigger.z(), trigger.z() + 1.0);
            if (dx * dx + dy * dy + dz * dz <= rangeSq) {
                return true;
            }
        }
        return false;
    }

    /** Distance from one scalar to the closed range [min, max]; 0 when inside. */
    private static double pointToRange(final double value, final double min, final double max) {
        if (value < min) {
            return min - value;
        }
        if (value > max) {
            return value - max;
        }
        return 0.0;
    }

    /** Convenience overload for a component; false for every non-vending type. */
    public static boolean isInFront(final ComponentDefinition component,
                                    final double px, final double py, final double pz) {
        if (component == null || component.type() != ComponentType.PERK_VENDING) {
            return false;
        }
        return isInFront(component.allTriggers(), px, py, pz);
    }

    /**
     * Single-block convenience overload; treats that one block as the whole
     * machine body (see {@link #isInFront(List, double, double, double)}).
     */
    public static boolean isInFront(final BlockPos trigger,
                                    final double px, final double py, final double pz) {
        if (trigger == null) {
            return false;
        }
        return isInFront(List.of(trigger), px, py, pz);
    }

    /** Single-block convenience overload; see {@link #isInFront(BlockPos, double, double, double)}. */
    public static boolean isInFront(final int triggerX, final int triggerY, final int triggerZ,
                                    final double px, final double py, final double pz) {
        return isInFront(List.of(new BlockPos(triggerX, triggerY, triggerZ)), px, py, pz);
    }

    /**
     * Whether feet {@code (px, py, pz)} may interact with the vending machine
     * whose exact trigger blocks are {@code triggers}: the <b>union</b> of
     * <ul>
     *   <li>the legacy 15:4x front body-box ({@link #isInFrontBox} —
     *       {@code front ∈ (-0.25, 1.5]}, {@code px ∈ [minX, maxX + 1]},
     *       {@code |py - mainY| ≤ 1.0}), and</li>
     *   <li>the 2026-12-20 17:2x touch/proximity test against any marked
     *       trigger block ({@link #isTouching} — hitbox gap ≤ 0.25 on every
     *       axis, any side / corner / top).</li>
     * </ul>
     * Either rule passing allows the interaction (task-25, 2026-12-21).
     * Empty/null lists, lists with only null blocks, null triggers and
     * non-finite coordinates return false. See the class Javadoc for both
     * exact formulas.
     */
    public static boolean isInFront(final List<BlockPos> triggers,
                                    final double px, final double py, final double pz) {
        return isInFrontBox(triggers, px, py, pz) || isTouching(triggers, px, py, pz);
    }

    /** Component overload of {@link #isInFrontBox}; false for every non-vending type. */
    public static boolean isInFrontBox(final ComponentDefinition component,
                                       final double px, final double py, final double pz) {
        if (component == null || component.type() != ComponentType.PERK_VENDING) {
            return false;
        }
        return isInFrontBox(component.allTriggers(), px, py, pz);
    }

    /** Component overload of {@link #isTouching}; false for every non-vending type. */
    public static boolean isTouching(final ComponentDefinition component,
                                     final double px, final double py, final double pz) {
        if (component == null || component.type() != ComponentType.PERK_VENDING) {
            return false;
        }
        return isTouching(component.allTriggers(), px, py, pz);
    }

    /**
     * Legacy 15:4x front body-box rule, restored verbatim from commit
     * {@code a1f0308}: the first non-null trigger is the main trigger (its Y
     * anchors the vertical tolerance); {@code minX/maxX/maxZ} come from all
     * non-null triggers; {@code front = pz - (maxZ + 0.5)} must be in
     * {@code (-VENDING_FRONT_MARGIN, VENDING_INTERACTION_RANGE]};
     * {@code px ∈ [minX, maxX + 1.0]}; {@code |py - mainY| ≤ VENDING_VERTICAL_TOLERANCE}.
     * Returns false for null/empty/all-null lists or non-finite coordinates
     * (NaN/±Infinity). For the AA machine this is
     * {@code pz ∈ (-6.75, -5.0]}, {@code px ∈ [13.0, 17.0]}, {@code py ∈ [71.0, 73.0]}.
     */
    public static boolean isInFrontBox(final List<BlockPos> triggers,
                                       final double px, final double py, final double pz) {
        if (triggers == null || triggers.isEmpty()
                || !Double.isFinite(px) || !Double.isFinite(py) || !Double.isFinite(pz)) {
            return false;
        }
        int minX = Integer.MAX_VALUE;
        int maxX = Integer.MIN_VALUE;
        int maxZ = Integer.MIN_VALUE;
        int mainY = 0;
        boolean haveMain = false;
        for (final BlockPos trigger : triggers) {
            if (trigger == null) {
                continue;
            }
            if (!haveMain) {
                mainY = trigger.y();
                haveMain = true;
            }
            minX = Math.min(minX, trigger.x());
            maxX = Math.max(maxX, trigger.x());
            maxZ = Math.max(maxZ, trigger.z());
        }
        if (!haveMain) {
            return false;
        }
        // +Z = south = machine front. The front panel centre plane is the
        // centre of the front-most block row: maxZ + 0.5 (-6.5 for AA).
        final double front = pz - (maxZ + 0.5);
        if (!(front > -VENDING_FRONT_MARGIN) || !(front <= VENDING_INTERACTION_RANGE)) {
            return false;
        }
        // The player centre must lie inside the body's X footprint
        // (minX..maxX+1: 13.0..17.0 for AA); side positions fail.
        if (!(px >= minX && px <= maxX + 1.0)) {
            return false;
        }
        return Math.abs(py - mainY) <= VENDING_VERTICAL_TOLERANCE;
    }

    /**
     * 2026-12-20 17:2x touch / proximity rule: feet {@code (px, py, pz)} pass
     * when the player hitbox {@code [px±0.3] × [py, py+1.8] × [pz±0.3]} touches
     * — or is within {@link #VENDING_TOUCH_TOLERANCE} (0.25) blocks of — any
     * non-null trigger block cube on every axis (all entries treated equally;
     * side, back, corner, top and extra-trigger blocks count like the
     * oak_button). Null/empty lists, all-null lists and non-finite coordinates
     * return false.
     */
    public static boolean isTouching(final List<BlockPos> triggers,
                                     final double px, final double py, final double pz) {
        if (triggers == null || triggers.isEmpty()
                || !Double.isFinite(px) || !Double.isFinite(py) || !Double.isFinite(pz)) {
            return false;
        }
        final double minPx = px - PLAYER_HITBOX_HALF_WIDTH;
        final double maxPx = px + PLAYER_HITBOX_HALF_WIDTH;
        final double maxPy = py + PLAYER_HITBOX_HEIGHT;
        final double minPz = pz - PLAYER_HITBOX_HALF_WIDTH;
        final double maxPz = pz + PLAYER_HITBOX_HALF_WIDTH;
        for (final BlockPos trigger : triggers) {
            if (trigger == null) {
                continue;
            }
            if (boxGap(minPx, maxPx, trigger.x(), trigger.x() + 1.0) <= VENDING_TOUCH_TOLERANCE
                    && boxGap(py, maxPy, trigger.y(), trigger.y() + 1.0) <= VENDING_TOUCH_TOLERANCE
                    && boxGap(minPz, maxPz, trigger.z(), trigger.z() + 1.0) <= VENDING_TOUCH_TOLERANCE) {
                return true;
            }
        }
        return false;
    }

    /** Empty space between two 1-D ranges; 0 when they overlap or touch. */
    private static double boxGap(final double minA, final double maxA,
                                 final double minB, final double maxB) {
        if (maxA < minB) {
            return minB - maxA;
        }
        if (maxB < minA) {
            return minA - maxB;
        }
        return 0.0;
    }
}
