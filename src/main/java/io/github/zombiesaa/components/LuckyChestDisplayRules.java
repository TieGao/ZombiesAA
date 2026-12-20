package io.github.zombiesaa.components;

import io.github.zombiesaa.map.BlockPos;

import java.util.List;

/**
 * Pure geometry / presentation constants for the Lucky Chest's floating display.
 *
 * <p>No Bukkit types: the whole layout is exercised by
 * {@code RuntimeSelfTest#lucky.display.layout} without a server. The runtime
 * ({@link LuckyChestClaimService}) turns these numbers into actual entities.</p>
 *
 * <p>2026-12-20 user feedback: the Lucky Chest shows</p>
 * <ul>
 *   <li>the rolled / exhibited <b>reward item</b> as a no-gravity drop Item
 *       floating {@link #ITEM_ABOVE_FLOATING_CHEST} above the virtual anchor
 *       where the old chest body used to be;</li>
 *   <li>three <b>separate</b> single-line marker ArmorStands above the item
 *       (one per line, {@link #ROLL_LINE_SPACING} apart) instead of one
 *       multi-line custom name whose {@code Component.newline()} the client
 *       collapsed into a single line.</li>
 * </ul>
 *
 * <p>2026-12-20 later feedback: the floating {@code BlockDisplay} chest body
 * and its per-tick spin animation were removed — the original Lucky Chest has
 * no rotating chest model. {@link #FLOATING_CHEST_ABOVE_CHEST} therefore only
 * survives as a stable vertical anchor for {@link #floatingItemY(double)} and
 * the pure-geometry self-test; no entity is spawned at that Y any more.</p>
 *
 * <p>All offsets are relative to the <em>chest block Y</em> (the trigger block
 * row, e.g. 71 for the bundled Alien Arcadium double chest). For y=71 the
 * layout is: item 72.90, text lines 73.80 / 74.08 / 74.36 (the old chest body
 * anchor 72.15 is unused).</p>
 */
public final class LuckyChestDisplayRules {
    /**
     * Legacy vertical anchor of the removed floating chest body, relative to
     * the trigger (chest) block Y. No entity is spawned here any more; the
     * constant is kept so {@link #floatingItemY(double)} and the pure-layout
     * self-test retain their stable item height.
     */
    public static final double FLOATING_CHEST_ABOVE_CHEST = 1.15;

    /** Offset from the (virtual) chest-body anchor to the floating reward item. */
    public static final double ITEM_ABOVE_FLOATING_CHEST = 0.75;

    /** Offset from the floating reward item to the bottom-most roll text line. */
    public static final double ROLL_LINES_ABOVE_ITEM = 0.9;

    /** Vertical gap between two consecutive roll text lines (separate ArmorStands). */
    public static final double ROLL_LINE_SPACING = 0.28;

    /**
     * Legacy spin step, now always {@code 0}: the rotating chest animation was
     * removed on 2026-12-20 together with the {@code BlockDisplay} chest body.
     * No runtime code reads this value; it is retained (at 0, i.e. no spin) so
     * older pure self-test code still compiles.
     */
    @Deprecated
    public static final double CHEST_SPIN_DEGREES_PER_TICK = 0.0;

    /** Offset from the floating reward item to the "right-click to claim" text line. */
    public static final double CLAIM_TEXT_ABOVE_ITEM = 0.5;

    /** Volume of the chest-close sound played when the 10 s claim window expires. */
    public static final float EXPIRY_CLOSE_VOLUME = 0.9f;

    /** Pitch of the chest-close sound played when the 10 s claim window expires. */
    public static final float EXPIRY_CLOSE_PITCH = 1.1f;

    private LuckyChestDisplayRules() {
    }

    /** Y of the removed floating chest body's anchor (kept for item layout math). */
    public static double floatingChestY(final double chestBlockY) {
        return chestBlockY + FLOATING_CHEST_ABOVE_CHEST;
    }

    /** Y of the floating reward item (above the removed chest body's anchor). */
    public static double floatingItemY(final double chestBlockY) {
        return floatingChestY(chestBlockY) + ITEM_ABOVE_FLOATING_CHEST;
    }

    /**
     * Y of the {@code lineIndex}-th roll text line counted <b>from the bottom</b>
     * (0 = bottom-most line, 2 = top line). Lines are strictly increasing with
     * {@link #ROLL_LINE_SPACING} between neighbours.
     *
     * <p>The runtime lays the sign out top-to-bottom as {@code Lucky Chest}
     * (index 2) / {@code <opener> is rolling...} (index 1) / {@code <item>}
     * (index 0), matching the original stacked-name order.</p>
     *
     * @throws IllegalArgumentException if {@code lineIndex} is outside 0..2
     */
    public static double rollLineY(final double chestBlockY, final int lineIndex) {
        if (lineIndex < 0 || lineIndex > 2) {
            throw new IllegalArgumentException("roll line index must be 0..2: " + lineIndex);
        }
        return floatingItemY(chestBlockY)
                + ROLL_LINES_ABOVE_ITEM
                + lineIndex * ROLL_LINE_SPACING;
    }

    /**
     * Average of {@link BlockPos#centerX()} over the given trigger blocks
     * (the double chest's horizontal centre). Returns {@code 0.0} for a null or
     * empty list so callers never divide by zero.
     */
    public static double averageCenterX(final List<BlockPos> blocks) {
        if (blocks == null || blocks.isEmpty()) {
            return 0.0;
        }
        double sum = 0.0;
        for (final BlockPos block : blocks) {
            sum += block.centerX();
        }
        return sum / blocks.size();
    }

    /**
     * Average of {@link BlockPos#centerZ()} over the given trigger blocks.
     * Returns {@code 0.0} for a null or empty list.
     */
    public static double averageCenterZ(final List<BlockPos> blocks) {
        if (blocks == null || blocks.isEmpty()) {
            return 0.0;
        }
        double sum = 0.0;
        for (final BlockPos block : blocks) {
            sum += block.centerZ();
        }
        return sum / blocks.size();
    }

    /**
     * Average {@link BlockPos#y()} (the chest block row) over the given trigger
     * blocks. Returns {@code 0.0} for a null or empty list.
     */
    public static double averageBlockY(final List<BlockPos> blocks) {
        if (blocks == null || blocks.isEmpty()) {
            return 0.0;
        }
        double sum = 0.0;
        for (final BlockPos block : blocks) {
            sum += block.y();
        }
        return sum / blocks.size();
    }
}
