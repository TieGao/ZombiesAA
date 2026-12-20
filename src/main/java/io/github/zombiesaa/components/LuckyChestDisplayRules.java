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
 * <p>2026-12-20 user feedback (merged layout): the Lucky Chest now reuses the
 * same two marker ArmorStands that MapRuntime already draws above the chest —
 * {@code Lucky Chest} (name) and {@code 1,000 Gold} (price). During a roll the
 * price line is rewritten in place to {@code <opener> is rolling...} and one
 * extra line with the current reward name is added below it; no second set of
 * roll-only title/status lines is spawned. The floating reward item and the
 * whole text stack were moved down one block so the item sits at the chest
 * mouth instead of floating high above the label.</p>
 *
 * <p>All offsets are relative to the <em>chest block Y</em> (the trigger block
 * row, e.g. 71 for the bundled Alien Arcadium double chest). 2026-12-20 15:34
 * user feedback ("Lucky Chest全息字给y提升1就完美了(默认和抽奖状态都提)"):
 * the whole hologram text stack is lifted by {@link #HOLOGRAM_TEXT_LIFT} (1.0)
 * while the floating reward item stays put. For y=71 the merged layout is:
 * floating item 71.90, rolling item-name line 72.72, static price line 73.00,
 * static name line 73.25, claim line 73.53. The old three-line roll helpers
 * ({@link #rollLineY(double, int)}, {@link #floatingItemY(double)}) are
 * retained only for the pure {@code RuntimeSelfTest} legacy assertions and are
 * no longer used by the runtime; they deliberately do NOT include the lift.</p>
 */
public final class LuckyChestDisplayRules {
    /** Legacy pre-merge layout anchor, kept only for the pure layout self-test. */
    public static final double FLOATING_CHEST_ABOVE_CHEST = 1.15;

    /** Legacy pre-merge item offset, kept only for the pure layout self-test. */
    public static final double ITEM_ABOVE_FLOATING_CHEST = 0.75;

    /** Legacy pre-merge line offset, kept only for the pure layout self-test. */
    public static final double ROLL_LINES_ABOVE_ITEM = 0.9;

    /** Vertical gap between two consecutive roll text lines (separate ArmorStands). */
    public static final double ROLL_LINE_SPACING = 0.28;

    /** Offset from the chest block Y to the floating reward item (72.9 → 71.9 for y=71). */
    public static final double ROLL_ITEM_ABOVE_CHEST = 0.9;

    /** Offset from the chest block Y to MapRuntime's static price line (solid chest row). */
    public static final double STATIC_PRICE_ABOVE_CHEST = 1.0;

    /** Offset from the chest block Y to MapRuntime's static name line. */
    public static final double STATIC_NAME_ABOVE_CHEST = 1.25;

    /**
     * Extra Y lift applied to every hologram text line (static name/price and
     * the roll item-name / claim lines derived from them), matching
     * {@code MapRuntime.LUCKY_LABEL_LIFT}. 2026-12-20 15:34 user feedback: the
     * Lucky Chest text goes up one block in both the default and roll states;
     * the floating reward item ({@link #ROLL_ITEM_ABOVE_CHEST}) is unchanged.
     */
    public static final double HOLOGRAM_TEXT_LIFT = 1.0;

    /** Gap from the static price line down to the rolling item-name line. */
    public static final double ROLL_ITEM_LINE_BELOW_PRICE = ROLL_LINE_SPACING;

    /** Gap from the static name line up to the revealed "right-click to claim" line. */
    public static final double CLAIM_TEXT_ABOVE_NAME = ROLL_LINE_SPACING;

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

    /** Y of the removed floating chest body's legacy anchor (self-test only). */
    public static double floatingChestY(final double chestBlockY) {
        return chestBlockY + FLOATING_CHEST_ABOVE_CHEST;
    }

    /** Legacy pre-merge item Y, kept only for the pure layout self-test. */
    public static double floatingItemY(final double chestBlockY) {
        return floatingChestY(chestBlockY) + ITEM_ABOVE_FLOATING_CHEST;
    }

    /** Y of the floating reward item in the merged layout (one block lower than legacy). */
    public static double rollingItemY(final double chestBlockY) {
        return chestBlockY + ROLL_ITEM_ABOVE_CHEST;
    }

    /** Y of MapRuntime's static price line (also the in-place rolling status line). */
    public static double staticPriceY(final double chestBlockY) {
        return chestBlockY + STATIC_PRICE_ABOVE_CHEST + HOLOGRAM_TEXT_LIFT;
    }

    /** Y of MapRuntime's static name line ({@code Lucky Chest}). */
    public static double staticNameY(final double chestBlockY) {
        return chestBlockY + STATIC_NAME_ABOVE_CHEST + HOLOGRAM_TEXT_LIFT;
    }

    /** Y of the roll-only reward-name line, just below the static price line. */
    public static double rollItemLineY(final double chestBlockY) {
        return staticPriceY(chestBlockY) - ROLL_ITEM_LINE_BELOW_PRICE;
    }

    /** Y of the revealed "… right-click to claim" line, just above the static name line. */
    public static double claimTextY(final double chestBlockY) {
        return staticNameY(chestBlockY) + CLAIM_TEXT_ABOVE_NAME;
    }

    /**
     * Legacy three-line roll layout (0 = bottom-most line, 2 = top line),
     * retained only for the pure {@code RuntimeSelfTest} assertion. The merged
     * runtime layout does not use this method; use {@link #rollItemLineY(double)}
     * plus {@link #staticPriceY(double)} / {@link #staticNameY(double)}.
     *
     * <p>Legacy top-to-bottom order: {@code Lucky Chest} (index 2) /
     * {@code <opener> is rolling...} (index 1) / {@code <item>} (index 0).</p>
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
