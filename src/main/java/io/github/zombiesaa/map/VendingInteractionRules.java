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
 * vending machine. The former interaction was a pure block-radius lookup
 * ({@code radius: 4.0}) in {@link MapDefinition#componentNear}: any right-click
 * on a block within four blocks of the button opened the menu, including
 * clicks made from the side or while the player was pushed into a corner, so
 * the menu kept reopening. 2026-12-20 user feedback (“只能在贩卖机面板前一格触发，
 * 不在侧面触发”) then added a front check, and the 15:4x feedback (“看我标记的
 * 贩卖机整体 点击这些方块都应该能触发贩卖机”) widened that check from the
 * button column to the whole body.
 *
 * <p><b>Body-box front formula</b> for a player at feet {@code (px, py, pz)}
 * and the machine's trigger set ({@code allTriggers()}: main trigger first,
 * then the extra triggers):
 * <pre>
 *   minX..maxX = x range of all triggers        // 13..16 for the AA machine
 *   maxZ       = largest trigger z              // -7 (front-most block row)
 *   mainY      = y of the main trigger          // 72 (oak_button)
 *   front = pz - (maxZ + 0.5)                   // +Z distance from the front panel centre plane z=-6.5
 *   pass = front &gt; -0.25 &amp;&amp; front &lt;= 1.5      // VENDING_FRONT_MARGIN / VENDING_INTERACTION_RANGE
 *          &amp;&amp; px &gt;= minX &amp;&amp; px &lt;= maxX + 1.0   // player centre inside the body x footprint 13.0..17.0
 *          &amp;&amp; |py - mainY| &lt;= 1.0             // VENDING_VERTICAL_TOLERANCE
 * </pre>
 *
 * <p>The old single-button rule was a 1.5-block circle plus a 90° wedge
 * centred on the oak_button (14,72,-7): {@code dx²+dz² <= 1.5²} and
 * {@code |dx| <= front}. That only accepted players in front of the button
 * column, so a player standing in front of the right half of the machine
 * (x≈16) and clicking its marked blocks was rejected. The box rule above
 * replaces the wedge and circle with the body footprint:
 * <ul>
 *   <li><b>Depth</b>: {@code front} is measured from the front panel centre
 *       plane {@code z = maxZ + 0.5 = -6.5} (the centre of the front-most
 *       block row, which holds the button). {@code front > -0.25} keeps a
 *       player hugging the solid body face (hitbox stops at pz≈-6.7, i.e.
 *       front≈-0.2) inside the front zone instead of creating a dead zone,
 *       while a player inside/behind the body (pz ≤ -6.75) fails. This is
 *       the same physical threshold as the old {@code pz - triggerZ > 0.25}
 *       because triggerZ = maxZ = -7. {@code front <= 1.5} caps the distance
 *       at 1.5 blocks in front of the plane, i.e. pz ≤ -5.0; standing on the
 *       block directly in front (feet z=-5.5, front=1.0) passes.</li>
 *   <li><b>Lateral</b>: the player centre must lie in the body's X footprint
 *       {@code [minX, maxX + 1.0]} = [13.0, 17.0], so every column of the
 *       machine is reachable from the front while side positions
 *       (x≈12.5 / 17.5) fail. No lateral padding is added: the earlier
 *       feedback was that the interaction range was too large, and a player
 *       pressed against the side has their centre outside the footprint.</li>
 *   <li><b>Vertical</b>: unchanged, within one block of the main trigger Y
 *       (py in [71.0, 73.0]); standing on top of the machine or two floors up
 *       fails.</li>
 * </ul>
 *
 * <p>Fixed +Z is intentional: the only {@code perk_vending} component in the
 * bundled maps is this south-facing Bumper Cars machine, so no
 * {@link ComponentDefinition} schema field is added. If a future machine faces
 * another direction, add an explicit front-axis field instead of loosening
 * this rule.
 */
public final class VendingInteractionRules {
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
     * Single-block convenience overload; treats that one block as a 1×1
     * machine body (x in [tx, tx+1], front plane at tz+0.5, vertical anchor ty).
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
     * Whether feet {@code (px, py, pz)} are in front of the vending machine
     * whose exact trigger blocks are {@code triggers}. The first non-null
     * entry is the main trigger (the order returned by
     * {@link ComponentDefinition#allTriggers()}); its Y is the vertical
     * anchor, while the X and Z bounds come from the whole set. An empty or
     * null list, a list with no non-null block, or non-finite coordinates
     * return false. See the class Javadoc for the exact formula.
     */
    public static boolean isInFront(final List<BlockPos> triggers,
                                    final double px, final double py, final double pz) {
        if (triggers == null || triggers.isEmpty()) {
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
}
