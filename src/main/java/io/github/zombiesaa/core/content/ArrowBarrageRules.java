package io.github.zombiesaa.core.content;

/**
 * Pure numbers for the Yuanliu archer-lane skill <b>Arrow Barrage</b>
 * (Z4 / "万箭齐发", 2026-12-30 remake; 2027-01-02 user tuning): the caster
 * leaps into the air, cannot rotate the camera but can move horizontally in
 * the air, has the head pitch fixed 15 degrees downward (Minecraft pitch
 * +15.0), and fires twelve arrow effects at the 150-degree sector selected by
 * the crosshair at cast time, roughly one arrow every 0.15 s. Every arrow
 * locks the single block cell holding the most enemies inside that sector
 * (falling back to random spread points across the sector when it is empty),
 * flies along a straight particle line from the caster to the locked cell and deals full,
 * non-decaying AOE damage around its landing point, where a sparse firework
 * burst plays.
 *
 * <p>The 150-degree sector angle, the twelve arrows and their ~0.15 s cadence
 * come from the user's 2026-12-30 remake specification. Sector range, AOE
 * radius, per-arrow damage, leap height/cadence and every visual/timing
 * detail are {@code [remake]} choices.</p>
 */
public final class ArrowBarrageRules {
    /** Total horizontal sector angle chosen by the pointer (user: 150°). */
    public static final double SECTOR_ANGLE_DEGREES = 150.0;
    /** Cosine of the sector half-angle (75°), used for the sector membership test. */
    public static final double SECTOR_HALF_ANGLE_COSINE =
            Math.cos(Math.toRadians(SECTOR_ANGLE_DEGREES * 0.5));
    /** Supplied (2027-01-02): auto-target range of the sector expanded to 20 blocks. */
    public static final double TARGET_RANGE = 20.0;
    /** [remake] Vertical tolerance for enemies counted inside the sector. */
    public static final double SECTOR_VERTICAL_TOLERANCE = 4.0;
    /** Number of arrows fired per cast (user 2027-01-02: 12, up from 8). */
    public static final int ARROW_COUNT = 12;
    /** Gap between consecutive arrows in ticks (3 ticks = 0.15 s, user). */
    public static final int SHOT_INTERVAL_TICKS = 3;
    /** [remake] Ticks after the cast starts before the first arrow is released. */
    public static final int FIRST_SHOT_TICK = 6;
    /** [remake] Ticks used to rise to the leap apex. */
    public static final int LEAP_RISE_TICKS = 5;
    /** [remake] Leap apex height above the cast position. */
    public static final double LEAP_HEIGHT = 2.5;
    /** [remake] Ticks used to descend after the last arrow is released. */
    public static final int LEAP_FALL_TICKS = 6;
    /** [remake] Minimum arrow visual flight duration in ticks. */
    public static final int ARROW_FLIGHT_MIN_TICKS = 4;
    /** [remake] Maximum arrow visual flight duration in ticks. */
    public static final int ARROW_FLIGHT_MAX_TICKS = 12;
    /** [remake] Arrow visual travel speed in blocks per tick. */
    public static final double ARROW_FLIGHT_SPEED = 2.0;
    /** [remake] Small random spread around the locked cell centre. */
    public static final double TARGET_SPREAD = 0.3;
    /** [remake] Minimum distance of a random fallback point when the sector is empty. */
    public static final double FALLBACK_MIN_DISTANCE = 4.0;
    /** [remake] Maximum distance of a random fallback point (the full sector radius). */
    public static final double FALLBACK_MAX_DISTANCE = TARGET_RANGE;
    /** [remake] Fraction of one angle slice that the random fallback jitter may use. */
    public static final double FALLBACK_SLICE_JITTER = 0.35;
    /** [remake] Height above the caster used to probe the ground under a fallback point. */
    public static final double FALLBACK_GROUND_PROBE_HEIGHT = 4.0;
    /** [remake] Maximum downward ground probe distance for a fallback point. */
    public static final double FALLBACK_GROUND_PROBE_DEPTH = 20.0;
    /** Supplied (2027-01-02): head pitch locked 15 degrees downward (Minecraft pitch +15). */
    public static final float LOCKED_PITCH_DEGREES = 15.0f;
    /** [remake] Horizontal AOE radius of one arrow; damage is never decayed. */
    public static final double AOE_RADIUS = 3.0;
    /** [remake] Vertical tolerance of one arrow's AOE. */
    public static final double AOE_VERTICAL_TOLERANCE = 4.0;
    /** Full damage each arrow deals to every zombie in its AOE (no falloff). */
    public static final double DAMAGE_PER_ARROW = 15.0;
    /** [remake] Sparse firework burst particles per landing arrow. */
    public static final int IMPACT_FIREWORK_COUNT = 4;
    /** [remake] Sparse firework burst sparks per landing arrow. */
    public static final int IMPACT_SPARK_COUNT = 3;
    /** [remake] Sparse firework burst ember particles per landing arrow. */
    public static final int IMPACT_END_ROD_COUNT = 2;
    /** [remake] Sparse coloured ring points per landing arrow. */
    public static final int IMPACT_RING_POINTS = 6;
    /** [remake] Coloured ring radius of one landing burst. */
    public static final double IMPACT_RING_RADIUS = 1.0;
    /** [remake] Extra movement speed window; Speed I (20%) for 49 ticks. */
    public static final int SPEED_DURATION_TICKS = 49;

    private ArrowBarrageRules() {
    }
}
