package io.github.zombiesaa.zombie;

/**
 * Pure logic for the Rainbow Zombie's periodic multi-shot volley
 * (2026-12-19 18:12-18:15 user feedback: the Rainbow Zombie should fire
 * "隔一段时间射击多发子弹、间隔很大" instead of continuously shooting).
 *
 * <p>The original game has a Rainbow Zombie armed with a rainbow rifle; this
 * project previously had no ranged attack for it at all, so the volley is a
 * fresh <strong>[remake]</strong> behaviour. The numbers below are the
 * requested remake values and are all placeholders until official data is
 * available:</p>
 * <ul>
 *   <li>one volley every 5.0 s (100 ticks) — a long gap between volleys;</li>
 *   <li>3 arrows per volley;</li>
 *   <li>4 ticks (200 ms) between arrows inside a volley;</li>
 *   <li>3.0 damage per arrow (deliberately low — must never one-shot a player);</li>
 *   <li>arrow speed 1.8;</li>
 *   <li>2° random spread per arrow;</li>
 *   <li>only fires at the nearest living participant within 12 blocks and only
 *       with a clear line of sight.</li>
 * </ul>
 *
 * <p>Kept free of Bukkit types on purpose so it can be exercised by pure-JDK
 * unit tests / self-tests, matching the other {@code zombie/} rule classes
 * ({@link CubeSplitRules}, {@link RainbowArmorPalette}).</p>
 */
public final class RangedVolleyRules {
    /** [remake] interval between two volleys of the same zombie: 5.0 s. */
    public static final long VOLLEY_INTERVAL_MILLIS = 5_000L;

    /** [remake] arrows fired per volley. */
    public static final int VOLLEY_SIZE = 3;

    /** [remake] delay between arrows inside one volley: 4 ticks = 200 ms. */
    public static final int SHOT_INTERVAL_TICKS = 4;

    /** [remake] damage of a single volley arrow (low; cannot one-shot a player). */
    public static final double SHOT_DAMAGE = 3.0;

    /** [remake] arrow launch speed (blocks/tick). */
    public static final double ARROW_SPEED = 1.8;

    /** [remake] per-arrow random spread half-angle in degrees. */
    public static final double SPREAD_DEGREES = 2.0;

    /** [remake] maximum distance (blocks) at which a target is acquired. */
    public static final double MAX_TARGET_DISTANCE = 12.0;

    /** Squared form of {@link #MAX_TARGET_DISTANCE} for cheap distance checks. */
    public static final double MAX_TARGET_DISTANCE_SQ = MAX_TARGET_DISTANCE * MAX_TARGET_DISTANCE;

    private RangedVolleyRules() {
    }

    /** Number of arrows delivered by one volley. */
    public static int volleySize() {
        return VOLLEY_SIZE;
    }

    /** Ticks between two arrows inside one volley. */
    public static int shotIntervalTicks() {
        return SHOT_INTERVAL_TICKS;
    }

    /** Milliseconds between two volleys of the same zombie. */
    public static long volleyIntervalMillis() {
        return VOLLEY_INTERVAL_MILLIS;
    }

    /** Damage dealt by a single volley arrow. */
    public static double shotDamage() {
        return SHOT_DAMAGE;
    }

    /** Arrow launch speed in blocks/tick. */
    public static double arrowSpeed() {
        return ARROW_SPEED;
    }

    /** Per-arrow random spread half-angle in degrees. */
    public static double spreadDegrees() {
        return SPREAD_DEGREES;
    }

    /** Maximum target distance in blocks. */
    public static double maxTargetDistance() {
        return MAX_TARGET_DISTANCE;
    }

    /**
     * True when a volley is due at {@code nowMillis} given the zombie's
     * {@code nextVolleyAtMillis} deadline. A deadline of 0 (never fired) is
     * treated as ready.
     */
    public static boolean ready(final long nextVolleyAtMillis, final long nowMillis) {
        return nowMillis >= nextVolleyAtMillis;
    }

    /** Deadline of the next volley when one fires at {@code nowMillis}. */
    public static long nextVolleyAt(final long nowMillis) {
        return nowMillis + VOLLEY_INTERVAL_MILLIS;
    }

    /** True when a squared distance is inside the acquisition radius. */
    public static boolean inRange(final double distanceSquared) {
        return distanceSquared >= 0.0 && distanceSquared <= MAX_TARGET_DISTANCE_SQ;
    }

    /**
     * Scheduler delay (ticks) for shot {@code shotIndex} (0-based) inside one
     * volley: 0, 4, 8 … for {@link #SHOT_INTERVAL_TICKS} = 4.
     */
    public static int shotDelayTicks(final int shotIndex) {
        return Math.max(0, shotIndex) * SHOT_INTERVAL_TICKS;
    }
}
