package io.github.zombiesaa.components;

import io.github.zombiesaa.map.BlockPos;
import io.github.zombiesaa.map.WindowDefinition;

import java.util.List;
import java.util.Optional;

/**
 * Pure-JDK rules that keep power-up drops reachable by moving any drop that
 * lands in, on, or beside a window opening onto that window's repair carpet.
 *
 * <p>The original 2026-12-19 rule only measured horizontal distance to the
 * carpet centre ({@code trigger}). That misses drops near the outer corners of
 * a window or a short distance outside the boards: a 3-wide opening can be
 * more than 3.5 blocks from the centre once the drop is just beyond either end
 * or outside the wall. The same rule also ignored Y entirely.</p>
 *
 * <p>The capture zone now has two parts:</p>
 * <ul>
 *   <li>the legacy 3.5-block radius around the repair-carpet centre; and</li>
 *   <li>3.0 blocks horizontally from the actual board/sill footprint, with a
 *       vertical band around the opening.</li>
 * </ul>
 *
 * <p>Every hit is redirected to the centre of the configured repair carpet
 * ({@code window.trigger()}), matching the original game's "drops fly out onto
 * the window carpet" behaviour.</p>
 */
public final class PowerUpWindowRules {
    /** Existing capture radius around the repair-carpet centre. */
    public static final double TRIGGER_RADIUS = 3.5;

    /**
     * Horizontal capture distance from the window's board/sill block
     * footprint. Three blocks covers both inner and outer sides of the
     * 1-block-thick wall, including the outer corners missed by the old
     * trigger-radius-only rule.
     */
    public static final double OPENING_MARGIN = 3.0;

    /** Vertical reach around the window opening/carpet so other floors are ignored. */
    public static final double VERTICAL_MARGIN = 4.0;

    /** Resolved carpet-centre target for a relocated drop. */
    public record Relocation(String windowId, double x, double y, double z) {
    }

    private PowerUpWindowRules() {
    }

    /**
     * Finds the window whose repair carpet should receive a drop at
     * {@code (x, y, z)}. Returns empty when the drop is not near a window.
     */
    public static Optional<Relocation> findRelocation(final double x, final double y, final double z,
                                                      final List<WindowDefinition> windows) {
        if (!Double.isFinite(x) || !Double.isFinite(y) || !Double.isFinite(z)
                || windows == null || windows.isEmpty()) {
            return Optional.empty();
        }
        WindowDefinition best = null;
        double bestScore = Double.POSITIVE_INFINITY;
        for (final WindowDefinition window : windows) {
            if (window == null || window.blocks().isEmpty()) {
                continue;
            }
            double minX = Double.POSITIVE_INFINITY;
            double maxX = Double.NEGATIVE_INFINITY;
            double minY = Double.POSITIVE_INFINITY;
            double maxY = Double.NEGATIVE_INFINITY;
            double minZ = Double.POSITIVE_INFINITY;
            double maxZ = Double.NEGATIVE_INFINITY;
            for (final BlockPos pos : window.blocks()) {
                minX = Math.min(minX, pos.x());
                maxX = Math.max(maxX, pos.x() + 1.0);
                minY = Math.min(minY, pos.y());
                maxY = Math.max(maxY, pos.y() + 1.0);
                minZ = Math.min(minZ, pos.z());
                maxZ = Math.max(maxZ, pos.z() + 1.0);
            }
            for (final BlockPos pos : window.sill()) {
                minX = Math.min(minX, pos.x());
                maxX = Math.max(maxX, pos.x() + 1.0);
                minY = Math.min(minY, pos.y());
                maxY = Math.max(maxY, pos.y() + 1.0);
                minZ = Math.min(minZ, pos.z());
                maxZ = Math.max(maxZ, pos.z() + 1.0);
            }
            final BlockPos trigger = window.trigger();
            final double bottom = Math.min(minY, trigger.y());
            final double top = Math.max(maxY, trigger.y() + 1.0);
            if (y < bottom - VERTICAL_MARGIN || y > top + VERTICAL_MARGIN) {
                continue;
            }
            final double triggerDistance = Math.hypot(x - trigger.centerX(), z - trigger.centerZ());
            final double openingDistance = horizontalDistanceToOpening(x, z, minX, maxX, minZ, maxZ);
            final boolean triggerHit = triggerDistance <= TRIGGER_RADIUS;
            final boolean openingHit = openingDistance <= OPENING_MARGIN;
            if (!triggerHit && !openingHit) {
                continue;
            }
            final double score = Math.min(triggerDistance, openingDistance);
            if (score < bestScore - 1e-9
                    || (Math.abs(score - bestScore) <= 1e-9
                        && (best == null || window.id().compareTo(best.id()) < 0))) {
                best = window;
                bestScore = score;
            }
        }
        if (best == null) {
            return Optional.empty();
        }
        final BlockPos trigger = best.trigger();
        return Optional.of(new Relocation(best.id(), trigger.centerX(), trigger.y() + 0.5, trigger.centerZ()));
    }

    /**
     * Horizontal distance from {@code (x, z)} to the axis-aligned footprint
     * {@code [minX,maxX] × [minZ,maxZ]}. Zero when the point is over the
     * footprint.
     */
    static double horizontalDistanceToOpening(final double x, final double z,
                                               final double minX, final double maxX,
                                               final double minZ, final double maxZ) {
        final double dx = Math.max(Math.max(minX - x, 0.0), x - maxX);
        final double dz = Math.max(Math.max(minZ - z, 0.0), z - maxZ);
        return Math.hypot(dx, dz);
    }
}
