package io.github.zombiesaa.runtime.weapon;

import io.github.zombiesaa.core.session.CombatRules;
import io.github.zombiesaa.core.session.CombatRules.BoxBounds;
import org.bukkit.Location;
import org.bukkit.entity.LivingEntity;
import org.bukkit.util.BoundingBox;
import org.bukkit.util.Vector;

/**
 * Bukkit bridge between a weapon behavior's ray / hit point and the pure
 * {@link CombatRules} critical rules, including the 2026-12-24 low-target
 * headshot fix ("目前低矮僵尸被打击是无法爆头的").
 *
 * <p>Why this is needed: short mobs (baby zombies ~0.975 m tall, small slimes,
 * etc.) stand far below the player's 1.62 m eye height, so every trajectory
 * that actually intersects their hitbox points downward ({@code dir.y < 0}).
 * Under the pure upward-angle rule ({@code dir.y >= 0.03}) they could never be
 * crit / headshot. Here we compute the real impact height on the target's
 * <b>unexpanded</b> bounding box (avoiding the vertical offset of the 0.35 m
 * hitscan forgiveness shell) and delegate to
 * {@link CombatRules#isCriticalShot(double, double, CombatRules.BoxBounds)}.</p>
 *
 * <p>Stateless, final, static-only utility; no server state is touched.</p>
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

    /**
     * Critical flag for a projectile that already resolved to {@code target}:
     * true on an upward trajectory ({@code direction.y >= 0.03}, unchanged) or
     * on a low-target head-region hit. When the ray only grazed the expanded
     * hitscan shell and missed the unexpanded box, {@code fallbackHitPoint}
     * (typically {@code trace.endpoint()}) is clamped into the box vertically.
     */
    public static boolean isCriticalShot(final LivingEntity target, final Location eye,
                                         final Vector direction, final Location fallbackHitPoint,
                                         final double maxRange) {
        if (direction != null && CombatRules.isCriticalShot(direction.getY())) {
            return true;
        }
        return isLowTargetHeadshot(target, eye, direction, fallbackHitPoint, maxRange);
    }

    /**
     * Only the low-target head-region part of the rule (callers that combine
     * their own projectile-direction roll, e.g. Flamethrower sampled jet spray
     * combined with crosshair-aimed headshots, use this directly).
     */
    public static boolean isLowTargetHeadshot(final LivingEntity target, final Location eye,
                                              final Vector direction, final Location fallbackHitPoint,
                                              final double maxRange) {
        if (target == null || eye == null || direction == null) {
            return false;
        }
        final BoxBounds box = boundsOf(target);
        if (!CombatRules.isLowCritTarget(box.height())) {
            return false;
        }
        final double entryY = rayEntryY(eye, direction, box, maxRange);
        if (!Double.isNaN(entryY)) {
            return CombatRules.isHeadshotZone(entryY, box);
        }
        if (fallbackHitPoint == null) {
            return false;
        }
        final double fallbackY = Math.max(box.minY(), Math.min(box.maxY(), fallbackHitPoint.getY()));
        return CombatRules.isHeadshotZone(fallbackY, box);
    }

    /**
     * Strict ray-only low-target headshot check for per-pellet spread
     * directions in the Shotgun cone (auto-aim) path, where a cone-sampled
     * pellet is assigned to {@code target} even when its own ray does not
     * cross the real box. Only pellets whose ray actually cross the head
     * region gain the headshot flag, so a blast still mixes critical and
     * non-critical pellets.
     */
    public static boolean isLowTargetHeadshotAlongRay(final LivingEntity target, final Location eye,
                                                      final Vector direction, final double maxRange) {
        if (target == null || eye == null || direction == null) {
            return false;
        }
        final BoxBounds box = boundsOf(target);
        if (!CombatRules.isLowCritTarget(box.height())) {
            return false;
        }
        final double entryY = rayEntryY(eye, direction, box, maxRange);
        return !Double.isNaN(entryY) && CombatRules.isHeadshotZone(entryY, box);
    }

    private static double rayEntryY(final Location eye, final Vector direction,
                                    final BoxBounds box, final double maxRange) {
        return CombatRules.rayBoxEntryY(
                eye.getX(), eye.getY(), eye.getZ(),
                direction.getX(), direction.getY(), direction.getZ(), box, maxRange);
    }
}
