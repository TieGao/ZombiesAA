package io.github.zombiesaa.map;

import java.util.List;

/**
 * Ray-volume hit rules for floating-item shops (Armor Shop, Ammo Refill and
 * the two weapon shops).
 *
 * <p>2026-12-23 user clarification: the only purchasable space is the two
 * vertically stacked air cells directly above each shop's quartz stair (for
 * example (6,72,27) and (6,73,27) for the armor shop). There is no clickable
 * block in those cells, so the old radius-based block lookup cannot express
 * the rule. Instead the player's look ray is intersected with exactly these
 * unit-cell boxes. Clicking an arbitrary block on the platform no longer
 * matches. The same helper is used by the click handler and the actionbar
 * prompt so they cannot disagree.</p>
 */
public final class FloatingShopInteractionRules {
    /**
     * Maximum distance from the player's eye to the first hit on an
     * interaction cell. Matches vanilla survival block reach; entity hitboxes
     * remain separately limited by the server's own 3.0-block entity reach.
     */
    public static final double MAX_INTERACTION_REACH = 4.5;

    private FloatingShopInteractionRules() {
    }

    /** True when a component is configured to use explicit floating-shop aim cells. */
    public static boolean usesAimCells(final ComponentDefinition component) {
        return component != null && !component.interactionCells().isEmpty();
    }

    /** True when {@code pos} is one of the component's explicit interaction cells. */
    public static boolean isAimCell(final ComponentDefinition component, final BlockPos pos) {
        return usesAimCells(component) && pos != null && component.interactionCells().contains(pos);
    }

    /**
     * Distance along the ray to the nearest of {@code cells}, or positive
     * infinity if none is hit within {@code maxDistance}. Each cell is the
     * closed unit cube [x,x+1] x [y,y+1] x [z,z+1]. The direction is normalized
     * here, so callers may pass an unnormalized look vector. An origin already
     * inside a cell returns 0.
     */
    public static double rayHitDistance(final List<BlockPos> cells, final double originX,
                                        final double originY, final double originZ,
                                        final double directionX, final double directionY,
                                        final double directionZ, final double maxDistance) {
        if (cells == null || cells.isEmpty() || !Double.isFinite(maxDistance) || maxDistance < 0.0
                || !(Double.isFinite(originX) && Double.isFinite(originY) && Double.isFinite(originZ)
                && Double.isFinite(directionX) && Double.isFinite(directionY) && Double.isFinite(directionZ))) {
            return Double.POSITIVE_INFINITY;
        }
        final double length = Math.sqrt(directionX * directionX
                + directionY * directionY + directionZ * directionZ);
        if (length < 1.0e-12) {
            return Double.POSITIVE_INFINITY;
        }
        final double dx = directionX / length;
        final double dy = directionY / length;
        final double dz = directionZ / length;
        double best = Double.POSITIVE_INFINITY;
        for (final BlockPos cell : cells) {
            if (cell == null) {
                continue;
            }
            final double hit = rayCellDistance(originX, originY, originZ, dx, dy, dz, cell, maxDistance);
            if (hit < best) {
                best = hit;
            }
        }
        return best;
    }

    /** Component overload of {@link #rayHitDistance(List, double, double, double, double, double, double, double)}. */
    public static double rayHitDistance(final ComponentDefinition component, final double originX,
                                        final double originY, final double originZ,
                                        final double directionX, final double directionY,
                                        final double directionZ, final double maxDistance) {
        if (component == null) {
            return Double.POSITIVE_INFINITY;
        }
        return rayHitDistance(component.interactionCells(), originX, originY, originZ,
                directionX, directionY, directionZ, maxDistance);
    }

    /**
     * Returns the nearest component whose configured aim cells are hit by the
     * ray, or null. Ties keep the component order in {@code components}.
     */
    public static ComponentDefinition firstHit(final List<ComponentDefinition> components,
                                              final double originX, final double originY,
                                              final double originZ, final double directionX,
                                              final double directionY, final double directionZ,
                                              final double maxDistance) {
        if (components == null) {
            return null;
        }
        ComponentDefinition best = null;
        double bestDistance = Double.POSITIVE_INFINITY;
        for (final ComponentDefinition component : components) {
            if (!usesAimCells(component)) {
                continue;
            }
            final double distance = rayHitDistance(component, originX, originY, originZ,
                    directionX, directionY, directionZ, maxDistance);
            if (distance <= maxDistance && distance < bestDistance) {
                bestDistance = distance;
                best = component;
            }
        }
        return best;
    }

    /** Standard slab test against one closed unit cube. */
    private static double rayCellDistance(final double ox, final double oy, final double oz,
                                          final double dx, final double dy, final double dz,
                                          final BlockPos cell, final double maxDistance) {
        final double[] origin = {ox, oy, oz};
        final double[] direction = {dx, dy, dz};
        final int[] min = {cell.x(), cell.y(), cell.z()};
        double tMin = 0.0;
        double tMax = maxDistance;
        for (int axis = 0; axis < 3; axis++) {
            if (Math.abs(direction[axis]) < 1.0e-12) {
                if (origin[axis] < min[axis] || origin[axis] > min[axis] + 1.0) {
                    return Double.POSITIVE_INFINITY;
                }
                continue;
            }
            double a = (min[axis] - origin[axis]) / direction[axis];
            double b = (min[axis] + 1.0 - origin[axis]) / direction[axis];
            if (a > b) {
                final double swap = a;
                a = b;
                b = swap;
            }
            if (a > tMin) {
                tMin = a;
            }
            if (b < tMax) {
                tMax = b;
            }
            if (tMin > tMax) {
                return Double.POSITIVE_INFINITY;
            }
        }
        return tMin <= maxDistance ? tMin : Double.POSITIVE_INFINITY;
    }
}
