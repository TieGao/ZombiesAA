package io.github.zombiesaa.components;

import java.util.ArrayList;
import java.util.List;

/**
 * Pure-JDK hover-placement rules for the power-up {@code ItemDisplay}
 * (task-52 fix for the 2026-12-20 RCON report: a scheduled drop's
 * {@code m4_power_up} ItemDisplay was found at {@code (0.5, 3.0, 8.9)} instead
 * of hovering around the y=72 spawn floor).
 *
 * <p><b>Root cause of the y=3 anomaly (RCON: a scheduled drop's
 * {@code m4_power_up} ItemDisplay at {@code (0.5, 3.0, 8.9)} instead of
 * hovering near the y=72 spawn floor):</b> {@code Block#getCollisionShape()}
 * returns its bounding boxes <b>relative to the block</b> (vanilla
 * {@code BlockCollisions} moves them by {@code BlockPos}; Paper's
 * {@code CraftBlock}/{@code VoxelShape} wrapper returns them unshifted). The
 * old {@code hoverLocation} read {@code box.getMaxY()} as an absolute top: a
 * full floor block always gave 1.0, so {@code PowerUpDisplayRules.itemY(1.0)}
 * put the display at y=3.0 for <b>every</b> drop. The runtime fix adds the
 * scanned block's {@code y} ({@code worldTop = blockY + box.getMaxY()}) before
 * applying these rules, so the values here are world-space collision tops
 * (e.g. 72.0 for the block at y=71).</p>
 *
 * <p><b>Additional guards pinned here:</b> the old code scanned a single block
 * column straight down with no distance limit. The round-start drop origin
 * {@code (0.5, 72.0, 8.9)} sits on the boundary of block z=8, and the column
 * {@code (0, 8)} has no floor near y=72; a single-column scan could fall
 * through to the world's bottom floor. The new scan samples a small horizontal
 * footprint around the drop point (the entity's half-width,
 * {@value #FOOTPRINT_HALF_WIDTH} blocks in each direction, so a point at
 * z=8.9 also looks at block z=9), only descends at most
 * {@value #MAX_FLOOR_DISTANCE} blocks below the origin, and only accepts a
 * world top within {@code [originY - MAX_FLOOR_DISTANCE, originY +
 * SURFACE_TOLERANCE]} (the tolerance keeps carpets/slabs the mob is standing
 * on). When no acceptable floor exists, the item anchors to the drop origin
 * itself ({@code itemY(originY)}) instead of the world bottom. The scheduled
 * drops themselves now appear at kill positions, which usually sit on a real
 * floor; the footprint/fallback still protects edge and mid-air deaths.</p>
 */
public final class PowerUpHoverRules {
    /** Horizontal footprint sampled around the drop point (entity half-width, blocks). */
    public static final double FOOTPRINT_HALF_WIDTH = 0.3;

    /**
     * Never chase a floor more than this many blocks below the drop origin.
     * 2026-12-22: widened from 8 to 64 so a mid-air kill (e.g. a UFO/dome
     * height y≈101) still anchors to the arena floor at y≈72 instead of
     * leaving the drop in the sky.
     */
    public static final double MAX_FLOOR_DISTANCE = 64.0;

    /** Collision tops up to this far above the origin are accepted (slabs / carpets). */
    public static final double SURFACE_TOLERANCE = 0.6;

    /**
     * One horizontal sample offset around the drop point. The 9 samples
     * {@code (-0.3, 0, +0.3) × (-0.3, 0, +0.3)} cover the entity's footprint
     * and the neighbouring block columns at a block boundary.
     */
    public record HorizontalOffset(double dx, double dz) {
    }

    private static final List<HorizontalOffset> FOOTPRINT = buildFootprint();

    private PowerUpHoverRules() {
    }

    private static List<HorizontalOffset> buildFootprint() {
        final double[] samples = {-FOOTPRINT_HALF_WIDTH, 0.0, FOOTPRINT_HALF_WIDTH};
        final List<HorizontalOffset> offsets = new ArrayList<>(samples.length * samples.length);
        for (final double dx : samples) {
            for (final double dz : samples) {
                offsets.add(new HorizontalOffset(dx, dz));
            }
        }
        return List.copyOf(offsets);
    }

    /** The 9 immutable horizontal sample offsets around a drop point. */
    public static List<HorizontalOffset> footprintOffsets() {
        return FOOTPRINT;
    }

    /**
     * True when a collision top is a usable floor for a drop whose origin is
     * at {@code originY}: it must be at most {@link #SURFACE_TOLERANCE} above
     * the origin (a slab/carpet the mob stands on) and at most
     * {@link #MAX_FLOOR_DISTANCE} below it. Non-finite values are rejected.
     */
    public static boolean acceptableSurface(final double originY, final double surfaceTop) {
        if (!Double.isFinite(originY) || !Double.isFinite(surfaceTop)) {
            return false;
        }
        return surfaceTop <= originY + SURFACE_TOLERANCE
                && surfaceTop >= originY - MAX_FLOOR_DISTANCE;
    }

    /**
     * Picks the floor top the display should hover above: the best accepted
     * collision top when one was found, otherwise the origin's own Y (the
     * death spot) — never a world-bottom floor far below the action.
     */
    public static double selectFloorTop(final double originY, final double bestSurfaceTop,
                                        final boolean surfaceFound) {
        if (surfaceFound && acceptableSurface(originY, bestSurfaceTop)) {
            return bestSurfaceTop;
        }
        return originY;
    }

    /**
     * Item-display Y for a drop at {@code originY}: {@code itemY(floorTop)}
     * for the selected floor, or {@code itemY(originY)} when no acceptable
     * floor was found. (Old bug: a world-bottom top of 1.0 yielded 3.0.)
     */
    public static double hoverItemY(final double originY, final double bestSurfaceTop,
                                    final boolean surfaceFound) {
        return PowerUpDisplayRules.itemY(selectFloorTop(originY, bestSurfaceTop, surfaceFound));
    }

    /**
     * Lowest block Y the downward scan has to inspect for {@code originY}
     * (clamped to the world's minimum height): the scan never has to walk the
     * whole column to the world bottom again.
     */
    public static int lowestScanY(final double originY, final int worldMinHeight) {
        return Math.max(worldMinHeight, (int) Math.floor(originY - MAX_FLOOR_DISTANCE));
    }
}
