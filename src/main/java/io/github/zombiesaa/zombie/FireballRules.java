package io.github.zombiesaa.zombie;

/**
 * Pure rules for the two plugin-controlled explosion attacks added for the
 * 2026-12-20 gap review <b>G-04 (Charged Creeper)</b> and <b>G-05 (Ghast
 * triple fireball)</b>.
 *
 * <p><b>Every number here is an explicit {@code [remake]} choice.</b> The
 * local AA data archive publishes no explosion radius / damage for Charged
 * Creeper and no volley cadence / damage for the Ghast; the values below were
 * picked to be playable and clearly bounded, not to claim original parity.
 * They live in one pure-JDK class so the self-test can pin them and so a later
 * data drop only has to change this file.</p>
 *
 * <ul>
 *   <li><b>Ghast volley (G-05)</b>: one volley every 4.5 s, three fireballs per
 *       volley, 4 ticks between shots, 48 block target range. Each fireball is
 *       a non-incendiary {@code LargeFireball}; its explosion is fully
 *       plugin-controlled (no blocks, no fire) and deals a linear fall-off
 *       {@link #GHAST_FIREBALL_MAX_DAMAGE}..{@link #GHAST_FIREBALL_MIN_DAMAGE}
 *       to players inside {@link #GHAST_FIREBALL_EXPLOSION_RADIUS}.</li>
 *   <li><b>Charged Creeper (G-04)</b>: the vanilla charged explosion (radius
 *       6, vanilla damage) is replaced by a controlled blast of radius
 *       {@link #CREEPER_EXPLOSION_RADIUS} that deals
 *       {@link #CREEPER_MAX_DAMAGE} at the centre falling linearly to
 *       {@link #CREEPER_MIN_DAMAGE} at the edge; no block damage, no fire, no
 *       damage to other session zombies.</li>
 * </ul>
 */
public final class FireballRules {
    // ---------------------------------------------------------------
    // G-05: Ghast triple fireball volley [remake]
    // ---------------------------------------------------------------

    /** [remake] time from a volley's first shot to the next volley's first shot. */
    public static final long GHAST_VOLLEY_INTERVAL_MILLIS = 4_500L;
    /** [remake] fireballs per volley (the requested "triple" fireball). */
    public static final int GHAST_VOLLEY_SIZE = 3;
    /** [remake] delay between two fireballs inside one volley. */
    public static final int GHAST_SHOT_INTERVAL_TICKS = 4;
    /** [remake] same delay in milliseconds (50 ms per server tick). */
    public static final long GHAST_SHOT_INTERVAL_MILLIS = GHAST_SHOT_INTERVAL_TICKS * 50L;
    /** [remake] a Ghast only fires at a living participant within this many blocks. */
    public static final double GHAST_TARGET_RANGE = 48.0;
    /** [remake] how long a due volley waits before re-checking for a target in range. */
    public static final long GHAST_RETRY_MILLIS = 250L;
    /** [remake] grace period after a Ghast is first seen before its first volley (it does not fire the instant it spawns). */
    public static final long GHAST_FIRST_VOLLEY_DELAY_MILLIS = 1_500L;
    /** [remake] initial fireball velocity in blocks per tick (vanilla drag/acceleration still applies). */
    public static final double GHAST_FIREBALL_SPEED = 1.0;
    /** [remake] spawn offset from the Ghast's eye along the aim direction. */
    public static final double GHAST_FIREBALL_SPAWN_OFFSET = 1.0;
    /** [remake] yaw fan between the three shots: shots 0/1/2 aim at -4 deg / 0 deg / +4 deg. */
    public static final double GHAST_SPREAD_DEGREES = 4.0;
    /** [remake] player-damage radius of one Ghast fireball explosion. */
    public static final double GHAST_FIREBALL_EXPLOSION_RADIUS = 2.5;
    /** [remake] player damage at the centre of one Ghast fireball explosion. */
    public static final double GHAST_FIREBALL_MAX_DAMAGE = 10.0;
    /** [remake] player damage at the edge of one Ghast fireball explosion. */
    public static final double GHAST_FIREBALL_MIN_DAMAGE = 4.0;

    // ---------------------------------------------------------------
    // G-04: Charged Creeper detonation [remake]
    // ---------------------------------------------------------------

    /** [remake] player-damage radius (vanilla charged creeper radius is 6.0). */
    public static final double CREEPER_EXPLOSION_RADIUS = 4.0;
    /** [remake] player damage at the centre of the Charged Creeper blast. */
    public static final double CREEPER_MAX_DAMAGE = 18.0;
    /** [remake] player damage at the edge of the Charged Creeper blast. */
    public static final double CREEPER_MIN_DAMAGE = 6.0;

    private FireballRules() {
    }

    /**
     * Yaw offset in degrees for volley shot {@code shotIndex} (0-based, within
     * {@link #GHAST_VOLLEY_SIZE}). The fan is centred: for the triple volley
     * shot 0 = -4 deg, shot 1 = 0 deg, shot 2 = +4 deg.
     */
    public static double ghastSpreadYawDegrees(final int shotIndex) {
        if (GHAST_VOLLEY_SIZE <= 1) {
            return 0.0;
        }
        final double middle = (GHAST_VOLLEY_SIZE - 1) / 2.0;
        return (shotIndex - middle) * GHAST_SPREAD_DEGREES;
    }

    /**
     * Player damage of one Ghast fireball explosion at {@code distance} blocks
     * from the impact point: {@link #GHAST_FIREBALL_MAX_DAMAGE} at the centre
     * falling linearly to {@link #GHAST_FIREBALL_MIN_DAMAGE} at
     * {@link #GHAST_FIREBALL_EXPLOSION_RADIUS}; {@code 0} outside the radius
     * (and for negative / NaN input).
     */
    public static double ghastFireballDamage(final double distance) {
        return linearFalloff(distance, GHAST_FIREBALL_EXPLOSION_RADIUS,
                GHAST_FIREBALL_MAX_DAMAGE, GHAST_FIREBALL_MIN_DAMAGE);
    }

    /**
     * Player damage of the Charged Creeper detonation at {@code distance}
     * blocks from the creeper: {@link #CREEPER_MAX_DAMAGE} at the centre
     * falling linearly to {@link #CREEPER_MIN_DAMAGE} at
     * {@link #CREEPER_EXPLOSION_RADIUS}; {@code 0} outside the radius (and for
     * negative / NaN input).
     */
    public static double creeperExplosionDamage(final double distance) {
        return linearFalloff(distance, CREEPER_EXPLOSION_RADIUS,
                CREEPER_MAX_DAMAGE, CREEPER_MIN_DAMAGE);
    }

    /** True when {@code distance} is a non-negative value inside {@code radius}. */
    public static boolean withinRadius(final double distance, final double radius) {
        return !Double.isNaN(distance) && distance >= 0.0 && distance <= radius;
    }

    private static double linearFalloff(final double distance, final double radius,
                                        final double maxDamage, final double minDamage) {
        if (!withinRadius(distance, radius)) {
            return 0.0;
        }
        if (radius <= 0.0) {
            return maxDamage;
        }
        final double t = distance / radius;
        return maxDamage - (maxDamage - minDamage) * t;
    }
}
