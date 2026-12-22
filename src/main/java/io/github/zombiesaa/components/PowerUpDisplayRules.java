package io.github.zombiesaa.components;

/**
 * Pure-JDK geometry / pickup rules for the power-up hover drop.
 *
 * <p>2026-12-22 user ruling: PowerUps must spawn on the ground (not float in
 * the sky). The item rests just above the collision surface, with its title as
 * a separate floating line just above the item. 2026-12-21 task-23: the main item is a real dropped
 * {@code Item} entity (naturally rotating / bobbing dropped-item render), not a
 * static {@code ItemDisplay}; gravity/velocity are off so it stays at this
 * height, and the runtime ({@link PowerUpService}) pairs it with a
 * {@code TextDisplay} (ALL-CAPS bold theme-coloured title, last-10-s white
 * blink). This class stays pure JDK so the layout can be checked without a
 * running Paper server.</p>
 *
 * <p>Vertical layout for a floor whose collision top is {@code y}: item centre
 * {@code y + 0.25} (a dropped-item rests on the floor), title {@code y + 1.05}
 * (0.8 blocks above the item).</p>
 *
 * <p>Pickup is a per-HUD-tick proximity test ({@link #isWithinPickupRange}).
 * The dropped Item's pickup delay is pinned to
 * {@link #VANILLA_NEVER_PICKUP_DELAY} (32767), the vanilla "never auto-pickup"
 * sentinel: the vanilla pickup loop skips it (and mobs are barred with
 * {@code canMobPickup=false}), so only eligible session participants claimed
 * by the service's sweep can take it — no vanilla auto-attract, no lobby
 * visitor / mob stealing, no double pickup. The vertical bounds mimic vanilla
 * item pickup reach: a player standing on the floor beside/under the
 * ground-level drop can claim it.</p>
 */
public final class PowerUpDisplayRules {
    /** 2026-12-22: dropped item rests on the collision surface (0.25 = item half-height). */
    public static final double ITEM_HOVER_ABOVE_FLOOR = 0.25;

    /**
     * Vanilla "never auto-pickup" pickup delay for the dropped power-up
     * {@code Item} (task-23). Paper clamps {@code Item#setPickupDelay(int)} to
     * {@code 32767}, and the server special-cases exactly 32767: the delay is
     * never decremented and player pickup is refused. The runtime sets it so
     * the vanilla pickup loop never claims or scatters the drop; the manual
     * proximity sweep in {@link PowerUpService} is the single claim path.
     */
    public static final int VANILLA_NEVER_PICKUP_DELAY = 32_767;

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
