package io.github.zombiesaa.core.content;

/**
 * Pure damage rules for the map-only Rocket Launcher family.
 *
 * <p>Published by {@code 02_数值表/武器资料与机制全解.md}: the rocket is an
 * area-of-effect explosion, its direct explosion hit deals ×2 damage, it can
 * never score a critical hit, and it does not apply bullet elemental effects
 * (Frozen Bullets / Flame Bullets). The tables publish no blast radius or
 * splash falloff, so those two values are documented {@code [remake]}
 * choices kept in this one place.</p>
 */
public final class RocketLauncherRules {
    /** Blast radius in blocks. [remake]: source only says "area explosion". */
    public static final double BLAST_RADIUS = 4.0;

    /** The direct explosion hit deals double the catalogue damage (published ×2). */
    public static final double DIRECT_HIT_DAMAGE_MULTIPLIER = 2.0;

    /** Splash damage fraction at the outer edge of the blast. [remake]. */
    public static final double EDGE_SPLASH_FRACTION = 0.25;

    private RocketLauncherRules() {
    }

    /** Whether {@code type} is a Rocket Launcher form. */
    public static boolean isRocket(final WeaponType type) {
        return type != null && type.getShotBehavior() == ShotBehavior.EXPLOSIVE;
    }

    /**
     * Damage for the entity directly struck by the rocket. Never critical;
     * the runtime applies armour reduction to the whole amount.
     */
    public static double directDamage(final WeaponType type) {
        if (!isRocket(type)) {
            return 0.0;
        }
        return type.getDamage() * DIRECT_HIT_DAMAGE_MULTIPLIER;
    }

    /**
     * Splash fraction at {@code distance} from the impact point: full damage
     * at the centre and a linear falloff to {@link #EDGE_SPLASH_FRACTION} at
     * {@link #BLAST_RADIUS}; zero outside the radius. [remake].
     */
    public static double splashFraction(final double distance) {
        if (!(distance >= 0.0) || distance > BLAST_RADIUS) {
            return 0.0;
        }
        final double t = Math.min(1.0, distance / BLAST_RADIUS);
        return 1.0 - (1.0 - EDGE_SPLASH_FRACTION) * t;
    }

    /** Splash damage for target {@code distance} blocks from the impact point. */
    public static double splashDamage(final WeaponType type, final double distance) {
        if (!isRocket(type)) {
            return 0.0;
        }
        return type.getDamage() * splashFraction(distance);
    }
}
