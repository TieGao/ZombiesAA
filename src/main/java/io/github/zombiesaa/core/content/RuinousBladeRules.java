package io.github.zombiesaa.core.content;

/**
 * Pure numbers for the World Kai charge skill <b>Ruinous Blade</b>
 * (Z9 / "破灭刃击"): requires 3 "Ruinous Edge" stacks, locks the nearest
 * zombie/Boss within 12 blocks and dashes up to 10 blocks. The first
 * segment deals 70 damage along the path; the endpoint bursts for 120 in a
 * 3-block radius with 1.0 knockback. Boss-class targets take ×1.5; the
 * whole 0.4 s dash is invulnerable and knockback-immune. Charge sources
 * (design "simplified"): kill +1 (Boss/elite +2), every 6 session hits +1.
 * Path-corridor geometry and hit cadence are {@code [remake]}.
 */
public final class RuinousBladeRules {
    /** Supplied: 3 Ruinous Edge stacks required to cast. */
    public static final int REQUIRED_CHARGES = 3;
    /** Supplied: maximum stored stacks. */
    public static final int MAX_CHARGES = 3;
    /** Supplied: auto-lock radius around the caster. */
    public static final double LOCK_RANGE = 12.0;
    /** Supplied: maximum dash distance. */
    public static final double DASH_DISTANCE = 10.0;
    /** Supplied: 0.4 s dash (8 ticks). */
    public static final int DASH_TICKS = 8;
    /** [remake] path corridor half-width. */
    public static final double PATH_HALF_WIDTH = 2.0;
    /** [remake] path vertical tolerance. */
    public static final double PATH_VERTICAL_TOLERANCE = 3.5;
    /** Supplied: first-segment path damage 70. */
    public static final double PATH_DAMAGE = 70.0;
    /** Supplied: endpoint AOE radius 3 blocks. */
    public static final double END_RADIUS = 3.0;
    /** [remake] endpoint vertical tolerance. */
    public static final double END_VERTICAL_TOLERANCE = 4.0;
    /** Supplied: endpoint AOE damage 120. */
    public static final double END_DAMAGE = 120.0;
    /** Supplied: Boss-class damage ×1.5 (stand-in for breaking a red cast). */
    public static final double BOSS_MULTIPLIER = 1.5;
    /** Supplied: endpoint knockback 1.0. */
    public static final double END_KNOCKBACK = 1.0;
    /** Supplied: kill grant 1 stack. */
    public static final int KILL_CHARGE = 1;
    /** Supplied: Boss/elite kill grant 2 stacks. */
    public static final int BOSS_KILL_CHARGE = 2;
    /** Supplied: every 6 skill hits grant 1 stack. */
    public static final int HITS_PER_CHARGE = 6;
    /** [remake] collision-check step along the dash path. */
    public static final double COLLISION_STEP = 0.25;

    private RuinousBladeRules() {
    }
}
