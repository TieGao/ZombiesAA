package io.github.zombiesaa.weapon;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Predicate;

/**
 * Pure geometry for the shotgun-style frontal cone query used by
 * {@code WeaponEffects.findConeTargets}.
 *
 * <p><b>2026-12-20 task-44 (shotgun whiffs on a Giant's feet):</b> the old
 * query tested ONE point per entity -- {@code feet + getHeight() * 0.55}.
 * For a vanilla Giant (12 blocks tall, 3.6 wide) that point sits ~6.6 blocks
 * above the ground, so a player aiming at its feet / lower body / hips had an
 * aim direction pointing steeply DOWN while the only sample point was far
 * ABOVE the eye: the angular offset exceeded the 18-degree (Shotgun) / 14-degree
 * (DBSG) cone and the blast missed completely. The old code also located the
 * impact / tracer at that same 55 % point rather than where the shot actually
 * landed.</p>
 *
 * <p>This helper judges each entity by its <b>bounding box</b>:</p>
 * <ol>
 *   <li><b>Direct crosshair hit (exact):</b> the aim ray is intersected with
 *       the entity's bbox (slab test). When it enters the box within range the
 *       exact entry point is the hit point ({@code directHit = true}, angle 0).
 *       This alone makes a shot aimed at any part of a Giant -- sole, shin,
 *       hips, waist, chest or head -- connect.</li>
 *   <li><b>Cone splashes (multi-sample):</b> a dense grid of sample points
 *       across the bbox (10 vertical levels from feet to head, 5 x 5 horizontal
 *       offsets across width/depth) is tested against the cone half-angle and
 *       the point-blank relaxation. The best-aligned qualifying sample is the
 *       candidate hit point for targets caught by the AOE blast without being
 *       under the crosshair. This extends the old single centre point to the
 *       whole body: a target whose feet / lower body stick into the cone is in
 *       the blast just like one whose chest is.</li>
 * </ol>
 *
 * <p>All candidates are returned best-first (direct hits first, then smallest
 * angle to the aim, then nearest). {@link #firstVisible(List, Predicate)} lets
 * the caller walk that ranking and keep the first sample with line of sight.
 * The chosen candidate's coordinates are the actual hit point used for impact
 * particles and tracers.</p>
 *
 * <p>Pure Java (no Bukkit types) so it runs in the dependency-free weapon
 * self-test.</p>
 */
public final class ShotgunConeRules {
    /** Minimum eye-to-hit distance; closer samples are ignored (old single-point rule). */
    public static final double MIN_HIT_DISTANCE = 0.1;

    /** Vertical sample levels across the bbox height (midpoints: 5 %, 15 %, ... 95 %). */
    public static final int VERTICAL_LEVELS = 10;

    /** Horizontal sample columns per axis (offsets -0.85, -0.425, 0, +0.425, +0.85 half-widths). */
    public static final int HORIZONTAL_LEVELS = 5;

    /** Widest horizontal sample offset as a fraction of the bbox half-width. */
    public static final double HORIZONTAL_EDGE_FRACTION = 0.85;

    private ShotgunConeRules() {
    }

    /** Axis-aligned entity bounding box in world coordinates. */
    public record EntityBox(double minX, double maxX, double minY, double maxY, double minZ, double maxZ) {
        /** True when every bound is finite and the box has non-negative extents. */
        public boolean valid() {
            return Double.isFinite(minX) && Double.isFinite(maxX)
                    && Double.isFinite(minY) && Double.isFinite(maxY)
                    && Double.isFinite(minZ) && Double.isFinite(maxZ)
                    && maxX >= minX && maxY >= minY && maxZ >= minZ;
        }

        public double centerX() {
            return (minX + maxX) * 0.5;
        }

        public double centerZ() {
            return (minZ + maxZ) * 0.5;
        }

        public double halfWidthX() {
            return Math.max(0.0, (maxX - minX) * 0.5);
        }

        public double halfWidthZ() {
            return Math.max(0.0, (maxZ - minZ) * 0.5);
        }

        public double height() {
            return Math.max(0.0, maxY - minY);
        }
    }

    /**
     * A qualifying hit on one entity bbox.
     *
     * @param x             world x of the hit point
     * @param y             world y of the hit point
     * @param z             world z of the hit point
     * @param distance      eye-to-hit distance
     * @param angleDegrees  angle between the aim vector and the direction eye→hit
     * @param directHit     true when the aim ray itself entered the bbox (exact entry point)
     */
    public record ConeHit(double x, double y, double z, double distance, double angleDegrees, boolean directHit) {
    }

    /**
     * Ranks every hit candidate on {@code box} for one cone query.
     *
     * @param eyeX                eye x
     * @param eyeY                eye y
     * @param eyeZ                eye z
     * @param aimX                aim x (need not be normalised)
     * @param aimY                aim y
     * @param aimZ                aim z
     * @param halfAngleDegrees    cone half-angle in degrees
     * @param range               maximum eye-to-hit distance
     * @param pointBlankRelaxed   whether the close-range angular relaxation applies
     * @param pointBlankRadius    relaxed radius in blocks
     * @param pointBlankMinDot    minimum dot (aim · direction) inside the relaxed radius
     * @param box                 entity bounding box
     * @return candidates best-first (empty when nothing qualifies)
     */
    public static List<ConeHit> rankHits(final double eyeX, final double eyeY, final double eyeZ,
                                         final double aimX, final double aimY, final double aimZ,
                                         final double halfAngleDegrees, final double range,
                                         final boolean pointBlankRelaxed,
                                         final double pointBlankRadius, final double pointBlankMinDot,
                                         final EntityBox box) {
        final List<ConeHit> hits = new ArrayList<>();
        if (box == null || !box.valid() || !(range > 0.0)) {
            return hits;
        }
        final double aimLength = Math.sqrt(aimX * aimX + aimY * aimY + aimZ * aimZ);
        if (!(aimLength > 1.0e-9)) {
            return hits;
        }
        final double ax = aimX / aimLength;
        final double ay = aimY / aimLength;
        final double az = aimZ / aimLength;
        final double coneCos = Math.cos(Math.toRadians(Math.max(0.0, Math.min(180.0, halfAngleDegrees))));

        // 1) Exact direct hit: the crosshair ray itself enters the entity bbox.
        final double entry = rayBoxEntry(eyeX, eyeY, eyeZ, ax, ay, az, box);
        if (entry <= range) {
            final double directDistance = Math.max(MIN_HIT_DISTANCE, entry);
            hits.add(new ConeHit(
                    eyeX + ax * directDistance,
                    eyeY + ay * directDistance,
                    eyeZ + az * directDistance,
                    directDistance, 0.0, true));
        }

        // 2) Cone splashes: dense multi-sampling over the whole bounding box.
        final double height = box.height();
        final double centerX = box.centerX();
        final double centerZ = box.centerZ();
        final double halfX = box.halfWidthX();
        final double halfZ = box.halfWidthZ();
        for (int vy = 0; vy < VERTICAL_LEVELS; vy++) {
            final double y = box.minY() + height * ((vy + 0.5) / VERTICAL_LEVELS);
            for (int ix = 0; ix < HORIZONTAL_LEVELS; ix++) {
                final double fx = HORIZONTAL_LEVELS == 1 ? 0.0
                        : ((ix / (double) (HORIZONTAL_LEVELS - 1)) * 2.0 - 1.0) * HORIZONTAL_EDGE_FRACTION;
                final double x = centerX + fx * halfX;
                for (int iz = 0; iz < HORIZONTAL_LEVELS; iz++) {
                    final double fz = HORIZONTAL_LEVELS == 1 ? 0.0
                            : ((iz / (double) (HORIZONTAL_LEVELS - 1)) * 2.0 - 1.0) * HORIZONTAL_EDGE_FRACTION;
                    final double z = centerZ + fz * halfZ;
                    final double dx = x - eyeX;
                    final double dy = y - eyeY;
                    final double dz = z - eyeZ;
                    final double distance = Math.sqrt(dx * dx + dy * dy + dz * dz);
                    if (distance < MIN_HIT_DISTANCE || distance > range) {
                        continue;
                    }
                    final double dot = (dx * ax + dy * ay + dz * az) / distance;
                    final boolean inCone = dot >= coneCos;
                    final boolean pointBlank = pointBlankRelaxed
                            && distance <= pointBlankRadius && dot >= pointBlankMinDot;
                    if (!inCone && !pointBlank) {
                        continue;
                    }
                    final double angle = Math.toDegrees(Math.acos(Math.max(-1.0, Math.min(1.0, dot))));
                    hits.add(new ConeHit(x, y, z, distance, angle, false));
                }
            }
        }
        hits.sort((a, b) -> {
            if (a.directHit() != b.directHit()) {
                return a.directHit() ? -1 : 1;
            }
            final int byAngle = Double.compare(a.angleDegrees(), b.angleDegrees());
            return byAngle != 0 ? byAngle : Double.compare(a.distance(), b.distance());
        });
        return hits;
    }

    /** First candidate in rank order accepted by {@code visible}; null when none is. */
    public static ConeHit firstVisible(final List<ConeHit> ranked, final Predicate<ConeHit> visible) {
        if (ranked == null) {
            return null;
        }
        if (visible == null) {
            return ranked.isEmpty() ? null : ranked.get(0);
        }
        for (final ConeHit hit : ranked) {
            if (visible.test(hit)) {
                return hit;
            }
        }
        return null;
    }

    /**
     * Slab ray/AABB intersection. Returns the distance along a unit direction
     * to the first box boundary (0.0 when the origin is already inside the box),
     * or {@code POSITIVE_INFINITY} when the ray misses.
     */
    public static double rayBoxEntry(final double originX, final double originY, final double originZ,
                                     final double directionX, final double directionY, final double directionZ,
                                     final EntityBox box) {
        if (box == null || !box.valid()) {
            return Double.POSITIVE_INFINITY;
        }
        double tMin = 0.0;
        double tMax = Double.POSITIVE_INFINITY;
        final double[] origin = {originX, originY, originZ};
        final double[] direction = {directionX, directionY, directionZ};
        final double[] min = {box.minX(), box.minY(), box.minZ()};
        final double[] max = {box.maxX(), box.maxY(), box.maxZ()};
        for (int axis = 0; axis < 3; axis++) {
            final double o = origin[axis];
            final double d = direction[axis];
            if (Math.abs(d) < 1.0e-12) {
                if (o < min[axis] || o > max[axis]) {
                    return Double.POSITIVE_INFINITY;
                }
                continue;
            }
            double t1 = (min[axis] - o) / d;
            double t2 = (max[axis] - o) / d;
            if (t1 > t2) {
                final double swap = t1;
                t1 = t2;
                t2 = swap;
            }
            tMin = Math.max(tMin, t1);
            tMax = Math.min(tMax, t2);
            if (tMin > tMax) {
                return Double.POSITIVE_INFINITY;
            }
        }
        if (tMax < 0.0) {
            return Double.POSITIVE_INFINITY;
        }
        return tMin;
    }
}
