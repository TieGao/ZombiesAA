package io.github.zombiesaa.components;

import io.github.zombiesaa.map.BlockPos;
import io.github.zombiesaa.map.SpawnPointDefinition;
import io.github.zombiesaa.map.WindowDefinition;

import java.util.ArrayList;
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
 * <p>The 2026-12-23 revision added the actual board/sill footprint with a
 * vertical band around the opening.</p>
 *
 * <p>2026-12-25: window zombies do not spawn in the opening. Every window has
 * a configured spawn point several blocks outside it (in AA up to 7.5 blocks
 * from the opening and 9.2 blocks from the carpet centre) and walks from
 * there through the opening. A power-up carrier killed on that approach (at
 * the spawn point itself or on the way in) landed outside both older capture
 * circles, leaving an unreachable drop. Every spawn point that belongs to a
 * window now also contributes a 3-block-wide corridor to the capture zone, so
 * a drop anywhere on the window zombie's approach is moved to the same repair
 * carpet.</p>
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

    /**
     * Horizontal capture distance from the straight walk path between a
     * window's spawn point and its opening centre (2026-12-25). Covers the
     * spawn point, the whole approach and slight path/drift variation.
     */
    public static final double SPAWN_PATH_MARGIN = 3.0;

    /**
     * Largest horizontal distance between a configured window spawn point and
     * the window opening for the point to be trusted as that window's
     * approach. AA/DE/BB spawn points are 1.5-7.5 blocks from their opening;
     * 16 leaves headroom while rejecting stale cross-map/cross-room ids (some
     * Prison skeleton spawn rows still carry a far-away window id).
     */
    public static final double MAX_SPAWN_LINK_DISTANCE = 16.0;

    /**
     * Vertical tolerance when deciding whether a spawn point belongs to a
     * window: AA/DE/BB spawn points are at most one block above/below the
     * trigger, verified Prison pairs at most two; unrelated floor ids are
     * eight blocks away.
     */
    public static final double SPAWN_LINK_VERTICAL_MARGIN = 2.0;

    /** Resolved carpet-centre target for a relocated drop. */
    public record Relocation(String windowId, double x, double y, double z) {
    }

    private PowerUpWindowRules() {
    }

    /**
     * Finds the window whose repair carpet should receive a drop at
     * {@code (x, y, z)}. Returns empty when the drop is not near a window.
     *
     * <p>Kept for callers that only have the window list; the window-zombie
     * approach corridors are only available through the spawn-point
     * overload.</p>
     */
    public static Optional<Relocation> findRelocation(final double x, final double y, final double z,
                                                      final List<WindowDefinition> windows) {
        return findRelocation(x, y, z, windows, List.of());
    }

    /**
     * Finds the window whose repair carpet should receive a drop at
     * {@code (x, y, z)}. The capture zone is the union of the carpet trigger
     * radius, the board/sill opening footprint margin and the spawn-point
     * approach corridors of the windows.
     *
     * @param windows     all windows of the active map
     * @param spawnPoints all configured zombie spawn points of the active map
     *                    (used to attach each window-zombie approach to its
     *                    window; may be null/empty)
     */
    public static Optional<Relocation> findRelocation(final double x, final double y, final double z,
                                                      final List<WindowDefinition> windows,
                                                      final List<SpawnPointDefinition> spawnPoints) {
        if (!Double.isFinite(x) || !Double.isFinite(y) || !Double.isFinite(z)
                || windows == null || windows.isEmpty()) {
            return Optional.empty();
        }
        final List<WindowGeometry> geometries = new ArrayList<>(windows.size());
        for (final WindowDefinition window : windows) {
            if (window == null || window.blocks().isEmpty()) {
                continue;
            }
            geometries.add(new WindowGeometry(window));
        }
        if (geometries.isEmpty()) {
            return Optional.empty();
        }
        attachSpawnPoints(geometries, spawnPoints);

        WindowGeometry best = null;
        double bestScore = Double.POSITIVE_INFINITY;
        for (final WindowGeometry geometry : geometries) {
            if (y < geometry.bottom - VERTICAL_MARGIN || y > geometry.top + VERTICAL_MARGIN) {
                continue;
            }
            final double triggerDistance = Math.hypot(x - geometry.triggerX, z - geometry.triggerZ);
            final double openingDistance = geometry.openingDistance(x, z);
            final double spawnPathDistance = geometry.spawnPathDistance(x, z);
            final boolean triggerHit = triggerDistance <= TRIGGER_RADIUS;
            final boolean openingHit = openingDistance <= OPENING_MARGIN;
            final boolean spawnPathHit = spawnPathDistance <= SPAWN_PATH_MARGIN;
            if (!triggerHit && !openingHit && !spawnPathHit) {
                continue;
            }
            final double score = Math.min(triggerDistance,
                    Math.min(openingDistance, spawnPathDistance));
            if (score < bestScore - 1e-9
                    || (Math.abs(score - bestScore) <= 1e-9
                        && (best == null || geometry.window.id().compareTo(best.window.id()) < 0))) {
                best = geometry;
                bestScore = score;
            }
        }
        if (best == null) {
            return Optional.empty();
        }
        final BlockPos trigger = best.window.trigger();
        return Optional.of(new Relocation(best.window.id(),
                trigger.centerX(), trigger.y() + 0.5, trigger.centerZ()));
    }

    /**
     * Attaches every configured spawn point to the window whose approach it
     * belongs to. A spawn point's declared {@code windowId} is preferred while
     * it is geometrically plausible (same floor band and within
     * {@link #MAX_SPAWN_LINK_DISTANCE} horizontally of the opening); otherwise
     * the nearest plausible window is used. The geometric guard is required
     * for map skeletons whose spawn rows still carry a stale/far window id.
     */
    private static void attachSpawnPoints(final List<WindowGeometry> windows,
                                          final List<SpawnPointDefinition> spawnPoints) {
        if (spawnPoints == null || spawnPoints.isEmpty()) {
            return;
        }
        for (final SpawnPointDefinition spawn : spawnPoints) {
            if (spawn == null || !Double.isFinite(spawn.x())
                    || !Double.isFinite(spawn.y()) || !Double.isFinite(spawn.z())) {
                continue;
            }
            WindowGeometry target = null;
            for (final WindowGeometry window : windows) {
                if (window.window.id().equals(spawn.windowId())
                        && window.acceptsSpawn(spawn)) {
                    target = window;
                    break;
                }
            }
            if (target == null) {
                double bestDistance = Double.POSITIVE_INFINITY;
                for (final WindowGeometry window : windows) {
                    if (!window.acceptsSpawn(spawn)) {
                        continue;
                    }
                    final double distance = window.openingDistance(spawn.x(), spawn.z());
                    if (distance < bestDistance - 1e-9
                            || (Math.abs(distance - bestDistance) <= 1e-9
                                && (target == null
                                    || window.window.id().compareTo(target.window.id()) < 0))) {
                        target = window;
                        bestDistance = distance;
                    }
                }
            }
            if (target != null) {
                target.spawnPoints.add(new double[]{spawn.x(), spawn.z()});
            }
        }
    }

    /** Pre-computed axis-aligned window footprint plus its approach spawn points. */
    private static final class WindowGeometry {
        private final WindowDefinition window;
        private final double minX;
        private final double maxX;
        private final double minZ;
        private final double maxZ;
        private final double bottom;
        private final double top;
        private final double triggerX;
        private final double triggerZ;
        private final double openingCenterX;
        private final double openingCenterZ;
        private final List<double[]> spawnPoints = new ArrayList<>();

        private WindowGeometry(final WindowDefinition window) {
            this.window = window;
            double loX = Double.POSITIVE_INFINITY;
            double hiX = Double.NEGATIVE_INFINITY;
            double loY = Double.POSITIVE_INFINITY;
            double hiY = Double.NEGATIVE_INFINITY;
            double loZ = Double.POSITIVE_INFINITY;
            double hiZ = Double.NEGATIVE_INFINITY;
            for (final BlockPos pos : window.blocks()) {
                loX = Math.min(loX, pos.x());
                hiX = Math.max(hiX, pos.x() + 1.0);
                loY = Math.min(loY, pos.y());
                hiY = Math.max(hiY, pos.y() + 1.0);
                loZ = Math.min(loZ, pos.z());
                hiZ = Math.max(hiZ, pos.z() + 1.0);
            }
            for (final BlockPos pos : window.sill()) {
                loX = Math.min(loX, pos.x());
                hiX = Math.max(hiX, pos.x() + 1.0);
                loY = Math.min(loY, pos.y());
                hiY = Math.max(hiY, pos.y() + 1.0);
                loZ = Math.min(loZ, pos.z());
                hiZ = Math.max(hiZ, pos.z() + 1.0);
            }
            this.minX = loX;
            this.maxX = hiX;
            this.minZ = loZ;
            this.maxZ = hiZ;
            final BlockPos trigger = window.trigger();
            this.bottom = Math.min(loY, trigger.y());
            this.top = Math.max(hiY, trigger.y() + 1.0);
            this.triggerX = trigger.centerX();
            this.triggerZ = trigger.centerZ();
            this.openingCenterX = (loX + hiX) * 0.5;
            this.openingCenterZ = (loZ + hiZ) * 0.5;
        }

        private boolean acceptsSpawn(final SpawnPointDefinition spawn) {
            return spawn.y() >= bottom - SPAWN_LINK_VERTICAL_MARGIN
                    && spawn.y() <= top + SPAWN_LINK_VERTICAL_MARGIN
                    && openingDistance(spawn.x(), spawn.z()) <= MAX_SPAWN_LINK_DISTANCE;
        }

        private double openingDistance(final double x, final double z) {
            return horizontalDistanceToOpening(x, z, minX, maxX, minZ, maxZ);
        }

        private double spawnPathDistance(final double x, final double z) {
            double best = Double.POSITIVE_INFINITY;
            for (final double[] spawn : spawnPoints) {
                best = Math.min(best, horizontalDistanceToSegment(x, z,
                        spawn[0], spawn[1], openingCenterX, openingCenterZ));
            }
            return best;
        }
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

    /**
     * Horizontal distance from {@code (x, z)} to the line segment
     * {@code (ax,az)-(bx,bz)}. Zero when the point is on the segment.
     */
    static double horizontalDistanceToSegment(final double x, final double z,
                                               final double ax, final double az,
                                               final double bx, final double bz) {
        final double vx = bx - ax;
        final double vz = bz - az;
        final double lengthSquared = vx * vx + vz * vz;
        double t = 0.0;
        if (lengthSquared > 1e-12) {
            t = ((x - ax) * vx + (z - az) * vz) / lengthSquared;
            t = Math.max(0.0, Math.min(1.0, t));
        }
        return Math.hypot(x - (ax + t * vx), z - (az + t * vz));
    }
}
