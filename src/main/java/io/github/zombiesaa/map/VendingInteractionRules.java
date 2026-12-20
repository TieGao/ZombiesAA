package io.github.zombiesaa.map;

import io.github.zombiesaa.components.ComponentType;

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
 *
 * <p><b>2026-12-20 17:2x feedback (“售卖机碰到方块就能买”):</b> the interaction
 * range is now a pure <b>touch / proximity</b> test against any one of the
 * marked trigger blocks. It replaces the 15:4x front-only box rule
 * ({@code front ∈ (-0.25, 1.5]}, {@code px ∈ [13, 17]}, {@code |py - 72| ≤ 1.0}),
 * which rejected a player hugging the machine from the side, the back or a
 * corner even though that player was literally touching a marked block. The
 * method names keep the historical {@code isInFront} spelling for source
 * compatibility with {@code WeaponCombat} and {@code MapRuntime}; the
 * direction-specific (+Z front) logic is gone.
 *
 * <p><b>Touch formula</b> for a player whose feet are {@code (px, py, pz)}.
 * The vanilla standing player hitbox is the box
 * {@code [px - 0.3, px + 0.3] × [py, py + 1.8] × [pz - 0.3, pz + 0.3]}
 * ({@link #PLAYER_HITBOX_HALF_WIDTH} / {@link #PLAYER_HITBOX_HEIGHT}); a
 * trigger block at {@code (bx, by, bz)} is the unit cube
 * {@code [bx, bx + 1] × [by, by + 1] × [bz, bz + 1]}. The rule passes when
 * <b>some</b> non-null trigger block satisfies, on <b>every</b> axis,
 * <pre>
 *   gap(player axis range, block axis range) &lt;= VENDING_TOUCH_TOLERANCE   // 0.25
 * </pre>
 * where {@code gap} is {@code 0} when the two ranges overlap (or merely touch)
 * and otherwise the empty space between them. So a player passes when their
 * hitbox touches a marked block or is at most 0.25 blocks away from it: the
 * player centre may be at most {@code 0.3 + 0.25 = 0.55} blocks from a marked
 * block face. That tolerance absorbs client/server position jitter and lets a
 * player standing at the centre of the block directly next to the machine
 * (centre 0.5 from the face, gap 0.2) trigger. A player a full block away from
 * the face in front (gap 0.7) or two blocks away does not.
 *
 * <p>Every one of the marked blocks counts, on every side:
 * <ul>
 *   <li><b>Front (+Z)</b>: hugging the front face or standing on the adjacent
 *       block in front of a marked block passes (e.g. feet at 14.5, 72, -5.5
 *       against the oak_button block at 14,72,-7: gap 0.2).</li>
 *   <li><b>Sides (±X)</b>: e.g. feet at 13.5, 72, -7.5 (left, gap 0.2 to the
 *       x=14 marked column) or 17.5, 72, -7.5 (right, gap 0.2 to the x=16
 *       marked column) pass.</li>
 *   <li><b>Back (-Z)</b>: e.g. feet at 14.5, 72, -9.5 (gap 0.2 to the z=-9
 *       marked row) pass.</li>
 *   <li><b>Corners / diagonals</b>: the gap test is per axis, so a player
 *       touching a marked corner from the diagonal (e.g. 17.5, 72, -9.5: 0.2
 *       on X and 0.2 on Z) passes as well.</li>
 *   <li><b>Top / bottom</b>: the 1.8-block body spans several marked layers, so
 *       standing on the top marked blocks (feet at y=77 touching the y=76
 *       blocks) passes too; a player hovering clearly above them does not.</li>
 * </ul>
 *
 * <p>The rule is intentionally independent of which block was clicked: the
 * click handler already requires an exact marked block (see
 * {@code WeaponCombat.handleInteract} and {@code MapRuntime.componentFor}).
 * The same function drives the right-click actionbar prompt
 * ({@code MapRuntime.interactionHintFor} / {@code nearestComponent}), so hint
 * and action always agree.
 */
public final class VendingInteractionRules {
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

    private VendingInteractionRules() {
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
     * Whether feet {@code (px, py, pz)} touch (or are within
     * {@link #VENDING_TOUCH_TOLERANCE} of) any marked trigger block of the
     * vending machine whose exact trigger blocks are {@code triggers}. All
     * entries are treated equally: the historical “first non-null entry is the
     * main trigger” special case is gone, so side, back, corner, top and
     * extra-trigger blocks count exactly like the oak_button. An empty or null
     * list, a list with no non-null block, or non-finite coordinates return
     * false. See the class Javadoc for the exact formula.
     */
    public static boolean isInFront(final List<BlockPos> triggers,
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
