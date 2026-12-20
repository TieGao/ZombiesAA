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
 * <p>2026-12-20 user feedback ("幸运箱的也没有悬浮的箱子本体" / "物品是正悬浮在
 * 两个抽奖箱中间"): the Lucky Chest now shows</p>
 * <ul>
 *   <li>a floating <b>chest body model</b> ({@code BlockDisplay}, chest block)
 *       centred above the double chest, slowly spinning;</li>
 *   <li>the rolled / exhibited <b>reward item</b> as a no-gravity drop Item
 *       floating {@link #ITEM_ABOVE_FLOATING_CHEST} above that body;</li>
 *   <li>three <b>separate</b> single-line marker ArmorStands above the item
 *       (one per line, {@link #ROLL_LINE_SPACING} apart) instead of one
 *       multi-line custom name whose {@code Component.newline()} the client
 *       collapsed into a single line.</li>
 * </ul>
 *
 * <p>All offsets are relative to the <em>chest block Y</em> (the trigger block
 * row, e.g. 71 for the bundled Alien Arcadium double chest). For y=71 the
 * layout is: chest body 72.15, item 72.90, text lines 73.80 / 74.08 / 74.36.</p>
 */
public final class LuckyChestDisplayRules {
    /** Offset from the trigger (chest) block Y to the centre of the floating chest body. */
    public static final double FLOATING_CHEST_ABOVE_CHEST = 1.15;

    /** Offset from the floating chest body centre to the floating reward item. */
    public static final double ITEM_ABOVE_FLOATING_CHEST = 0.75;

    /** Offset from the floating reward item to the bottom-most roll text line. */
    public static final double ROLL_LINES_ABOVE_ITEM = 0.9;

    /** Vertical gap between two consecutive roll text lines (separate ArmorStands). */
    public static final double ROLL_LINE_SPACING = 0.28;

    /** Yaw (degrees) added to the floating chest body every tick for its slow spin. */
    public static final double CHEST_SPIN_DEGREES_PER_TICK = 6.0;

    /** Offset from the floating reward item to the "right-click to claim" text line. */
    public static final double CLAIM_TEXT_ABOVE_ITEM = 0.5;

    /** Volume of the chest-close sound played when the 10 s claim window expires. */
    public static final float EXPIRY_CLOSE_VOLUME = 0.9f;

    /** Pitch of the chest-close sound played when the 10 s claim window expires. */
    public static final float EXPIRY_CLOSE_PITCH = 1.1f;

    private LuckyChestDisplayRules() {
    }

    /** Y of the centre of the floating chest body above a chest block row. */
    public static double floatingChestY(final double chestBlockY) {
        return chestBlockY + FLOATING_CHEST_ABOVE_CHEST;
    }

    /** Y of the floating reward item (above the floating chest body). */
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
