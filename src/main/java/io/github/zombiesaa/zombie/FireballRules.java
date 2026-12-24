package io.github.zombiesaa.zombie;

import io.github.zombiesaa.core.session.GameDifficulty;

/**
 * Pure rules for the two plugin-controlled explosion attacks added for the
 * 2026-12-20 gap review <b>G-04 (Charged Creeper)</b> and <b>G-05 (Ghast
 * triple fireball)</b>.
 *
 * <p><b>Every number here is an explicit {@code [remake]} choice.</b> The
 * local AA data archive publishes no explosion radius / damage for Charged
 * Creeper and no volley cadence / damage for the Ghast; the values below were
 * picked to be playable and clearly bounded, not to claim original parity.
 * They live in one pure-JDK class so the rules can be checked directly and so a later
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
 *       {@link #CREEPER_MAX_DAMAGE} × {@link #CREEPER_DAMAGE_MULTIPLIER} at
 *       the centre falling linearly to {@link #CREEPER_MIN_DAMAGE} × the
 *       multiplier at the edge (2026-12-22 ×3 balance); no block damage, no fire, no
 *       damage to other session zombies.</li>
 *   <li><b>Blaze fireball (task-21 / task-28, authoritative 2026-12-21).</b>
 *       User values: fireball direct hit {@code 6.0 × (1 + 250/125) = 18.0}
 *       ({@link StrengthRules#blazeFireballDamage()}), 3 fireballs per volley
 *       0.3 s apart, 5.0 s volley cooldown, spread ±12°, 24.0 block range, and a
 *       4.0 s ground fire (real Fire block placed at the impact, extinguished
 *       at the end) dealing 2.0 HP/s = 1.0 HP per 0.5 s pulse. Blaze behaves
 *       like a vanilla Blaze (AI/movement/hover) and walks itself out of a
 *       window; it is no longer a stationary turret.</li>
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
    /**
     * 2026-12-22 user balance: the Charged Creeper blast's damage multiplier
     * is x3 (centre 18 -> 54, edge 6 -> 18 before armor). Its fuse/footing
     * behaviour and radius are unchanged.
     */
    public static final double CREEPER_DAMAGE_MULTIPLIER = 3.0;
    /**
     * 2026-12-23 combined feedback: in RIP the Charged Creeper's centre blast
     * must be lethal to a 40+ HP player in full diamond armour. A full diamond
     * set has 20 armour points -> 80% flat reduction, and the RIP HARD world
     * difficulty multiplies non-player mob damage by 1.5. The pre-armor base
     * therefore has to be at least 40 / 0.2 / 1.5 = 133.33; 200 gives a
     * 300-damage centre on HARD and 60 damage after full-diamond armour,
     * enough to down the 60 HP Extra Health maximum. The edge falls to 60
     * (18 after full-diamond armour on HARD).
     */
    public static final double CREEPER_RIP_MAX_DAMAGE = 200.0;
    /** RIP player damage at the edge before armor / HARD-difficulty scaling. */
    public static final double CREEPER_RIP_MIN_DAMAGE = 60.0;

    // ================================================== task-21 Blaze (authoritative)
    // User 2026-12-21 11:05: Attack Power 6.0, fixed Strength 250 (8-bit signed
    // overflow), HP 80, defence 0; speed is vanilla 0.23 (2026-12-22 fix) and
    // behaviour is like a vanilla Blaze but
    // walks itself out of a window. Fireball/ground-fire numbers below are the
    // user-supplied values; the launch speed 1.0 is the vanilla blaze fireball
    // physics baseline (no user number was given for projectile speed).
    // ==================================================
    /** Three fireballs per volley (user). */
    public static final int BLAZE_VOLLEY_SIZE = 3;
    /** 0.3 s between the three fireballs of one volley (user: 6 ticks). */
    public static final long BLAZE_SHOT_INTERVAL_MILLIS = 300L;
    /** Same interval in ticks (50 ms per tick). */
    public static final int BLAZE_SHOT_INTERVAL_TICKS = 6;
    /** 5.0 s volley cooldown (user). */
    public static final long BLAZE_VOLLEY_INTERVAL_MILLIS = 5_000L;
    /** Short retry when no visible participant is in range (does not reset the volley CD). */
    public static final long BLAZE_RETRY_MILLIS = 250L;
    /** Target/attack range 24.0 blocks (user). */
    public static final double BLAZE_RANGE = 24.0;
    /** Spread ±12° per fireball (user). */
    public static final double BLAZE_SPREAD_DEGREES = 12.0;
    /** Vanilla blaze fireball physics baseline (blocks/tick); no user number exists. */
    public static final double BLAZE_FIREBALL_SPEED = 1.0;
    /** Ground fire duration after impact (user): 4.0 s. */
    public static final long BLAZE_GROUND_FIRE_DURATION_MILLIS = 4_000L;
    /** Ground fire damage pulse (user): 1.0 HP every 0.5 s = 2.0 HP/s. */
    public static final long BLAZE_GROUND_FIRE_PULSE_MILLIS = 500L;
    /** Damage per ground-fire pulse (user: 1.0 HP / 0.5 s). */
    public static final double BLAZE_GROUND_FIRE_DAMAGE = 1.0;
    /** Fire ticks refreshed by one ground-fire pulse (0.5 s). */
    public static final int BLAZE_GROUND_FIRE_FIRE_TICKS = 10;
    /** Ground-fire damage radius around the placed Fire block (no user value; one-block fire footprint). */
    public static final double BLAZE_GROUND_FIRE_RADIUS = 1.0;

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
        return CREEPER_DAMAGE_MULTIPLIER * linearFalloff(distance, CREEPER_EXPLOSION_RADIUS,
                CREEPER_MAX_DAMAGE, CREEPER_MIN_DAMAGE);
    }

    /**
     * Difficulty-aware Charged Creeper damage. EZ and Normal keep the existing
     * balanced falloff (and the world difficulty scales that final damage);
     * RIP uses the dedicated lethal-centre falloff above.
     */
    public static double creeperExplosionDamage(final double distance, final GameDifficulty difficulty) {
        if (difficulty == GameDifficulty.RIP) {
            return linearFalloff(distance, CREEPER_EXPLOSION_RADIUS,
                    CREEPER_RIP_MAX_DAMAGE, CREEPER_RIP_MIN_DAMAGE);
        }
        return creeperExplosionDamage(distance);
    }

    /** True when a participant at {@code distance} is inside the Blaze's real 24.0-block range. */
    public static boolean isInBlazeTargetRange(final double distance) {
        return withinRadius(distance, BLAZE_RANGE);
    }

    /** Blaze fireball direct-hit damage: {@code 6.0 × (1 + 250/125) = 18.0} (user value via {@link StrengthRules}). */
    public static double blazeFireballDamage() {
        return StrengthRules.blazeFireballDamage();
    }

    /** True when a random spread sample {@code degreesFromAim} is inside the ±12° cone. */
    public static boolean isWithinBlazeSpread(final double degreesFromAim) {
        return Double.isFinite(degreesFromAim) && Math.abs(degreesFromAim) <= BLAZE_SPREAD_DEGREES;
    }

    /** Deterministic fan yaw for volley shot {@code shotIndex}: -12° / 0° / +12° for the triple volley. */
    public static double blazeSpreadYawDegrees(final int shotIndex) {
        if (BLAZE_VOLLEY_SIZE <= 1) {
            return 0.0;
        }
        final double middle = (BLAZE_VOLLEY_SIZE - 1) / 2.0;
        return (shotIndex - middle) * BLAZE_SPREAD_DEGREES;
    }

    /** True inside the real ground-fire damage footprint around the placed Fire block. */
    public static boolean isInBlazeGroundFire(final double distance) {
        return withinRadius(distance, BLAZE_GROUND_FIRE_RADIUS);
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
