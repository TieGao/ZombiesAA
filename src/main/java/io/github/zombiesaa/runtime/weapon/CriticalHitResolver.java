package io.github.zombiesaa.runtime.weapon;

import io.github.zombiesaa.core.session.CombatRules;
import io.github.zombiesaa.core.session.CombatRules.BoxBounds;
import org.bukkit.Location;
import org.bukkit.entity.EntityType;
import org.bukkit.entity.LivingEntity;
import org.bukkit.util.BoundingBox;
import org.bukkit.util.Vector;

/**
 * Bukkit bridge between a weapon behavior's ray / hit point and the pure
 * {@link CombatRules} critical rules (stacked 2026-12-24 crit model).
 *
 * <p>A landed shot is critical when <b>any</b> of the three stacked rules holds:
 * <ol>
 *   <li>original launch direction upward ({@code direction.y >= 0.03},
 *       {@code CRIT_MIN_AIM_Y} unchanged);</li>
 *   <li>impact point lies in the target's head region (top 30 % for boxes up to
 *       1.40 m tall, top 15 % for taller boxes such as standing zombies —
 *       enables headshots on normal zombies when shooting down from high
 *       ground, and on baby zombies whose heads are below eye height);</li>
 *   <li>target is a slime or magma cube and the hit is above its hitbox center
 *       + 0.5 blocks ("为史莱姆新增规则: 大于中心0.5必定暴击").</li>
 * </ol></p>
 *
 * <p>Impact height is taken from the ray's entry on the target's
 * <b>unexpanded</b> bounding box (avoiding the vertical offset of the 0.35 m
 * hitscan forgiveness shell); only when the ray merely grazes the expanded
 * shell and misses the real box does it fall back to the trace's resolved hit
 * point clamped into the box. Stateless, final, static-only utility.</p>
 */
public final class CriticalHitResolver {
    private CriticalHitResolver() {
    }

    /**
     * Unexpanded bounding box of {@code target} as pure bounds; falls back to
     * location / width / height when {@code getBoundingBox()} is unavailable
     * (e.g. lightweight proxies in unit tests).
     */
    public static BoxBounds boundsOf(final LivingEntity target) {
        if (target == null) {
            return new BoxBounds(0.0, 0.0, 0.0, 0.0, 0.0, 0.0);
        }
        final BoundingBox box = target.getBoundingBox();
        if (box != null && Double.isFinite(box.getMinY()) && Double.isFinite(box.getMaxY())
                && box.getMaxY() - box.getMinY() > 1.0e-4) {
            return new BoxBounds(box.getMinX(), box.getMinY(), box.getMinZ(),
                    box.getMaxX(), box.getMaxY(), box.getMaxZ());
        }
        final Location feet = target.getLocation();
        final double height = Math.max(0.0, target.getHeight());
        final double halfWidth = Math.max(0.05, target.getWidth()) * 0.5;
        return new BoxBounds(feet.getX() - halfWidth, feet.getY(), feet.getZ() - halfWidth,
                feet.getX() + halfWidth, feet.getY() + height, feet.getZ() + halfWidth);
    }

    /** Slime rule applies to slime cubes and their magma-cube counterparts. */
    public static boolean isSlimeEntity(final LivingEntity target) {
        if (target == null) {
            return false;
        }
        final EntityType type = target.getType();
        return type == EntityType.SLIME || type == EntityType.MAGMA_CUBE;
    }

    /**
     * Full stacked critical flag for a projectile that already resolved to
     * {@code target}: direction upward, OR head-region hit (any height), OR
     * slime/magma hit above {@code centerY + 0.5}.
     */
    public static boolean isCriticalShot(final LivingEntity target, final Location eye,
                                         final Vector direction, final Location fallbackHitPoint,
                                         final double maxRange) {
        final double directionY = direction != null ? direction.getY() : 0.0;
        if (CombatRules.isCriticalShot(directionY)) {
            return true;
        }
        if (target == null || eye == null || direction == null) {
            return false;
        }
        final BoxBounds box = boundsOf(target);
        final double hitY = resolveHitY(eye, direction, box, fallbackHitPoint, maxRange);
        return !Double.isNaN(hitY)
                && CombatRules.isCriticalShot(directionY, hitY, box, isSlimeEntity(target));
    }

    /**
     * Strict ray-only full rule for per-pellet spread directions in the
     * Shotgun cone (auto-aim) path: only pellets whose own sampled ray crosses
     * the target's real box can use its head / above-center position; rays
     * missing the real box keep only the upward direction rule, preserving
     * per-blast mixing of critical and non-critical pellets.
     */
    public static boolean isCriticalAlongRay(final LivingEntity target, final Location eye,
                                             final Vector direction, final double maxRange) {
        if (target == null || eye == null || direction == null) {
            return false;
        }
        final double directionY = direction.getY();
        if (CombatRules.isCriticalShot(directionY)) {
            return true;
        }
        final BoxBounds box = boundsOf(target);
        final double entryY = rayEntryY(eye, direction, box, maxRange);
        return !Double.isNaN(entryY)
                && CombatRules.isCriticalShot(directionY, entryY, box, isSlimeEntity(target));
    }

    /**
     * Positional rules only (head region OR slime above center+0.5), without
     * the projectile direction roll. Flamethrower combines this with its
     * sampled jet-spray direction roll.
     */
    public static boolean isAreaCrit(final LivingEntity target, final Location eye,
                                     final Vector direction, final Location fallbackHitPoint,
                                     final double maxRange) {
        if (target == null || eye == null || direction == null) {
            return false;
        }
        final BoxBounds box = boundsOf(target);
        final double hitY = resolveHitY(eye, direction, box, fallbackHitPoint, maxRange);
        if (Double.isNaN(hitY)) {
            return false;
        }
        return CombatRules.isHeadshotZone(hitY, box)
                || (isSlimeEntity(target) && CombatRules.isSlimeAboveCenterCrit(hitY, box));
    }

    private static double resolveHitY(final Location eye, final Vector direction, final BoxBounds box,
                                      final Location fallbackHitPoint, final double maxRange) {
        final double entryY = rayEntryY(eye, direction, box, maxRange);
        if (!Double.isNaN(entryY)) {
            return entryY;
        }
        if (fallbackHitPoint == null || !Double.isFinite(fallbackHitPoint.getY())) {
            return Double.NaN;
        }
        return Math.max(box.minY(), Math.min(box.maxY(), fallbackHitPoint.getY()));
    }

    private static double rayEntryY(final Location eye, final Vector direction,
                                    final BoxBounds box, final double maxRange) {
        return CombatRules.rayBoxEntryY(
                eye.getX(), eye.getY(), eye.getZ(),
                direction.getX(), direction.getY(), direction.getZ(), box, maxRange);
    }
}
