package io.github.zombiesaa.core.content;

/**
 * Pure numbers for the Yuanliu assassin-lane skill <b>Twin Hunt</b>
 * (Z2 / "断生双狩"): a short horizontal dash along the crosshair, damage to
 * enemies crossed by the path, then an endpoint burst with knockback. The
 * design document supplies dash 8 blocks over 0.15 s, 2-block-wide path
 * damage 50, endpoint radius 2.5 / damage 90 / knockback 1.0 and 4 ticks of
 * damage + knockback immunity. Collision step, vertical tolerances and
 * particle details are {@code [remake]}.
 */
public final class TwinHuntRules {
    /** Supplied: dash length in blocks. */
    public static final double DASH_DISTANCE = 8.0;
    /** Supplied: dash duration (0.15 s = 3 ticks). */
    public static final int DASH_TICKS = 3;
    /** Supplied: path width 2 blocks (half-width 1.0). */
    public static final double PATH_HALF_WIDTH = 1.0;
    /** [remake] vertical tolerance for zombies crossed by the dash path. */
    public static final double PATH_VERTICAL_TOLERANCE = 2.5;
    /** Supplied: damage to each zombie crossed by the path. */
    public static final double PATH_DAMAGE = 50.0;
    /** Supplied: endpoint AOE radius. */
    public static final double END_RADIUS = 2.5;
    /** [remake] vertical tolerance for the endpoint AOE. */
    public static final double END_VERTICAL_TOLERANCE = 3.0;
    /** Supplied: endpoint AOE damage. */
    public static final double END_DAMAGE = 90.0;
    /** Supplied: endpoint knockback strength. */
    public static final double END_KNOCKBACK = 1.0;
    /** Supplied: 4 ticks of damage and knockback immunity. */
    public static final int IMMUNITY_TICKS = 4;
    /** [remake] collision-check step along the dash path. */
    public static final double COLLISION_STEP = 0.25;

    private TwinHuntRules() {
    }
}
