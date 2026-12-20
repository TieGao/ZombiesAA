package io.github.zombiesaa.map;

import io.github.zombiesaa.components.ComponentType;

/**
 * Pure (JDK-only) rules for the AA Bumper Cars <b>Perk Vending Machine</b>
 * ({@code real_perk_vending_bumper}, trigger = oak_button at 14,72,-7).
 *
 * <p>The machine body occupies x13..16 / y72..75 / z-9..-8 and the button sits
 * on its south face, i.e. the machine faces <b>+Z</b> (south in Minecraft).
 * The old interaction was a pure block-radius lookup ({@code radius: 4.0}) in
 * {@link MapDefinition#componentNear}: any right-click on a block within four
 * blocks of the button opened the menu, including clicks made from the side or
 * while the player was pushed into a corner, so the menu kept reopening. This
 * rule adds the missing “stand in front of the panel” part (2026-12-20 user
 * feedback: “只能在贩卖机面板前一格触发，不在侧面触发”).
 *
 * <p><b>Front formula</b> for a player at feet {@code (px, py, pz)} and trigger
 * block {@code (tx, ty, tz)}:
 * <pre>
 *   dx = px - (tx + 0.5)       // lateral offset from the button centre
 *   front = pz - tz            // +Z distance from the machine's body face
 *   pass = front &gt; 0.25        // south/front side; 0.25 avoids a hugging dead zone
 *          &amp;&amp; dx*dx + dz*dz &lt;= 1.5*1.5   // dz = pz - (tz + 0.5), at most one block
 *          &amp;&amp; |dx| &lt;= front              // inside a 90° wedge toward +Z
 *          &amp;&amp; |py - ty| &lt;= 1.0            // same floor / one-block tolerance
 * </pre>
 * The wedge term is what rejects pure side clicks: at a side position the
 * lateral offset is much larger than the front offset, even when the 1.5-block
 * circle would still reach. Standing on the block directly in front (e.g.
 * player feet 72.0 at z=-5.5 for the AA machine) gives {@code dx=0, dz=1.0}
 * and passes; standing beside the machine or behind it never does. The small
 * 0.25 front margin exists because the player hitbox (0.6 wide) stops about
 * 0.3 south of the solid body face, i.e. a player pressed against the machine
 * has {@code pz ≈ tz + 0.3}: a strict {@code pz > tz + 0.5} check would make
 * that natural hugging position a dead zone even though the button is in
 * reach.
 *
 * <p>Fixed +Z is intentional: the only {@code perk_vending} component in the
 * bundled maps is this south-facing Bumper Cars machine, so no
 * {@link ComponentDefinition} schema field is added. If a future machine faces
 * another direction, add an explicit front-axis field instead of loosening
 * this rule.
 */
public final class VendingInteractionRules {
    /** Maximum horizontal distance from the trigger block centre to the player. */
    public static final double VENDING_INTERACTION_RANGE = 1.5;

    /**
     * Minimum +Z distance from the trigger block's north face (the machine body
     * face): 0.25 keeps a player pressed against the machine (hitbox stops at
     * about +0.3) inside the front zone instead of creating a dead zone.
     */
    public static final double VENDING_FRONT_MARGIN = 0.25;

    /** Vertical tolerance around the trigger block Y (same floor / one block). */
    public static final double VENDING_VERTICAL_TOLERANCE = 1.0;

    /** Lateral offset must not exceed the +Z offset (a 90° wedge centred on +Z). */
    public static final double VENDING_FRONT_SLOPE = 1.0;

    private VendingInteractionRules() {
    }

    /** Convenience overload for a component; false for every non-vending type. */
    public static boolean isInFront(final ComponentDefinition component,
                                    final double px, final double py, final double pz) {
        if (component == null || component.type() != ComponentType.PERK_VENDING) {
            return false;
        }
        return isInFront(component.trigger(), px, py, pz);
    }

    /** Convenience overload for a trigger block. */
    public static boolean isInFront(final BlockPos trigger,
                                    final double px, final double py, final double pz) {
        if (trigger == null) {
            return false;
        }
        return isInFront(trigger.x(), trigger.y(), trigger.z(), px, py, pz);
    }

    /**
     * Whether feet {@code (px, py, pz)} are in front of the south-facing
     * vending panel anchored at block {@code (triggerX, triggerY, triggerZ)}.
     * See the class Javadoc for the exact formula; +Z is the machine's front.
     * Non-finite coordinates fail the comparisons and return false.
     */
    public static boolean isInFront(final int triggerX, final int triggerY, final int triggerZ,
                                    final double px, final double py, final double pz) {
        final double dx = px - (triggerX + 0.5);
        final double front = pz - triggerZ; // +Z = south = machine front
        if (!(front > VENDING_FRONT_MARGIN)) {
            return false;
        }
        final double dz = pz - (triggerZ + 0.5);
        if (dx * dx + dz * dz > VENDING_INTERACTION_RANGE * VENDING_INTERACTION_RANGE) {
            return false;
        }
        if (Math.abs(dx) > front * VENDING_FRONT_SLOPE) {
            return false;
        }
        return Math.abs(py - triggerY) <= VENDING_VERTICAL_TOLERANCE;
    }
}
