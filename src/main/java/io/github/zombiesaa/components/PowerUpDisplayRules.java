package io.github.zombiesaa.components;

/**
 * Pure-JDK geometry / pickup rules for the power-up hover display.
 *
 * <p>2026-12-20 user ruling: a PowerUp is <b>not</b> a floor drop — the visual
 * item must hover a fixed <b>two blocks</b> above the collision surface, with
 * its title as a separate floating line just above the item. The runtime
 * ({@link PowerUpService}) maps these numbers to a no-gravity
 * {@code ItemDisplay} (item model) plus a {@code TextDisplay} (ALL-CAPS bold
 * theme-coloured title, last-10-s white blink). This class stays pure JDK so
 * the layout can be checked without a running Paper server.</p>
 *
 * <p>Vertical layout for a floor whose collision top is {@code y}: item centre
 * {@code y + 2.0}, title {@code y + 2.8} (0.8 blocks above the item, inside the
 * requested 0.6–1.0 range).</p>
 *
 * <p>Pickup is a per-HUD-tick proximity test ({@link #isWithinPickupRange})
 * because {@code ItemDisplay} entities are not {@code Item} entities and do not
 * fire {@code EntityPickupItemEvent}. The vertical bounds mimic vanilla item
 * pickup reach: a player standing on the floor below a 2-block-high display can
 * still claim it.</p>
 */
public final class PowerUpDisplayRules {
    /** [remake] §1: the item hovers two blocks above the collision surface. */
    public static final double ITEM_HOVER_ABOVE_FLOOR = 2.0;

    /** The floating title sits 0.8 blocks above the item centre (spec: 0.6–1.0). */
    public static final double TITLE_ABOVE_ITEM = 0.8;

    /**
     * Uniform scale of the floating {@code TextDisplay} title. The display
     * entity default is 1.0; 2026-12-20 user feedback ("所有悬浮字要缩小一些")
     * shrinks the power-up title to 0.85 without making it hard to read.
     */
    public static final double TITLE_TEXT_SCALE = 0.85;

    /** Horizontal pickup radius around the display (blocks). */
    public static final double PICKUP_RADIUS_XZ = 1.75;

    /** How far below the display a player may stand and still pick it up. */
    public static final double PICKUP_RANGE_BELOW = 0.6;

    /** How far above the player's feet the display may be and still be picked up. */
    public static final double PICKUP_RANGE_ABOVE = 2.4;

    private PowerUpDisplayRules() {
    }

    /**
     * Y of the floating item centre above a collision surface whose top is
     * {@code floorTopY}.
     */
    public static double itemY(final double floorTopY) {
        return floorTopY + ITEM_HOVER_ABOVE_FLOOR;
    }

    /**
     * Y of the floating title above a collision surface whose top is
     * {@code floorTopY}.
     */
    public static double titleY(final double floorTopY) {
        return itemY(floorTopY) + TITLE_ABOVE_ITEM;
    }

    /**
     * True when the display at {@code (itemX, itemY, itemZ)} is within walking
     * pickup reach of a player standing at {@code (playerX, playerY, playerZ)}
     * (player Y is the feet position, as returned by
     * {@code Player#getLocation()}).
     */
    public static boolean isWithinPickupRange(final double itemX, final double itemY, final double itemZ,
                                              final double playerX, final double playerY, final double playerZ) {
        final double dx = itemX - playerX;
        final double dz = itemZ - playerZ;
        if (dx * dx + dz * dz > PICKUP_RADIUS_XZ * PICKUP_RADIUS_XZ) {
            return false;
        }
        final double dy = itemY - playerY;
        return dy >= -PICKUP_RANGE_BELOW && dy <= PICKUP_RANGE_ABOVE;
    }
}
