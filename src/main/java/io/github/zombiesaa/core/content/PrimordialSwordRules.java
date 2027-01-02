package io.github.zombiesaa.core.content;

/**
 * Pure numbers for the World Yuanliu skill <b>Primordial Sword Surge</b>
 * (Z7 / "原初剑流破"): a 2 s immobile, invulnerable, knockback-immune
 * wind-up followed by a 100-degree, 10-block golden sword wave that deals
 * 200 damage (2027-01-02 user tuning, up from 120), knocks targets back 1.5 blocks and leaves the caster with
 * −20% incoming damage for 3 s. Boss-class targets take ×1.5. All
 * particle choreography numbers below are {@code [remake]}.
 */
public final class PrimordialSwordRules {
    /** Supplied: 2 s wind-up (40 ticks). */
    public static final int WINDUP_TICKS = 40;
    /** Supplied: 100-degree slash sector. */
    public static final double SECTOR_ANGLE_DEGREES = 100.0;
    /** Cosine of the 50-degree half-angle. */
    public static final double SECTOR_HALF_ANGLE_COSINE =
            Math.cos(Math.toRadians(SECTOR_ANGLE_DEGREES * 0.5));
    /** Supplied: slash length 10 blocks. */
    public static final double SLASH_RANGE = 10.0;
    /** [remake] vertical tolerance for the slash sector. */
    public static final double SLASH_VERTICAL_TOLERANCE = 4.0;
    /** Supplied: slash damage 200 (2027-01-02 user tuning, up from 120). */
    public static final double SLASH_DAMAGE = 200.0;
    /** Supplied: Boss-class damage ×1.5. */
    public static final double BOSS_MULTIPLIER = 1.5;
    /** Supplied: outward knockback 1.5 blocks. */
    public static final double KNOCKBACK = 1.5;
    /** Supplied: 3 s post-slash damage reduction window. */
    public static final int POST_REDUCTION_TICKS = 60;
    /** Supplied: incoming damage −20% during the post-slash window. */
    public static final double POST_DAMAGE_MULTIPLIER = 0.8;
    /** [remake] ticks the golden slash wave keeps animating after the hit frame. */
    public static final int SLASH_VISUAL_TICKS = 10;
    /** [remake] wind-up ring visual radius around the caster. */
    public static final double CHARGE_RING_RADIUS = 1.2;
    /** [remake] wind-up ring particle points. */
    public static final int CHARGE_RING_POINTS = 10;
    /** [remake] outer edge start radius of the expanding golden arc. */
    public static final double ARC_START_RADIUS = 3.0;
    /** [remake] golden arc expansion per visual tick. */
    public static final double ARC_GROW_PER_TICK = 0.7;
    /** [remake] number of concentric golden arc layers. */
    public static final double ARC_LAYERS = 3.0;
    /** [remake] sample points per sweeping golden slash line. */
    public static final int SWEEP_LINE_SAMPLES = 11;
    /** [remake] length of each sweeping golden slash line. */
    public static final double SWEEP_LINE_LENGTH = 3.4;

    private PrimordialSwordRules() {
    }
}
