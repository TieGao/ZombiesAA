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
 *
 * <p>2026-12-26 user tuning: the rocket now travels as a moving projectile
 * whose flight speed is 30% below its {@link #BASE_PROJECTILE_SPEED} reference
 * speed, and the detonation covers a horizontal circular blast of radius
 * {@link #BLAST_RADIUS} blocks ({@link #BLAST_VERTICAL_TOLERANCE} vertical
 * band). The detonation presentation is raised to vanilla TNT's large
 * explosion level plus {@link #EXPLOSION_FX_LEVEL_BONUS} further levels.
 * Every flight/geometry/visual number remains a documented {@code [remake]}
 * choice (the public sources only describe the rocket's fireball-like look
 * and area explosion).</p>
 */
public final class RocketLauncherRules {
    /**
     * [remake] Rocket blast circle radius in blocks on the horizontal plane.
     * 2026-12-26 user request: circular blast of radius 3 (was a 4-block
     * sphere).
     */
    public static final double BLAST_RADIUS = 3.0;

    /**
     * [remake] Vertical band above/below the impact plane that still belongs
     * to the horizontal blast circle (same layered-circle convention as the
     * Meteor field's horizontal radius + vertical tolerance).
     */
    public static final double BLAST_VERTICAL_TOLERANCE = 3.0;

    /**
     * [remake] Reference rocket flight speed before the requested 30% visual
     * slowdown, in blocks per server tick.
     */
    public static final double BASE_PROJECTILE_SPEED = 2.0;

    /** User-requested flight-speed reduction: 30% slower. */
    public static final double SPEED_REDUCTION = 0.30;

    /**
     * [remake] Moving rocket speed in blocks per server tick:
     * {@code 2.0 * (1 - 0.30) = 1.4} (28 blocks/second). Straight-line flight
     * with no gravity or drag, capped by the shared 32-block weapon range.
     */
    public static final double PROJECTILE_SPEED = BASE_PROJECTILE_SPEED * (1.0 - SPEED_REDUCTION);

    /**
     * [remake] Maximum travel per collision trace so the moving rocket cannot
     * tunnel through thin walls or small targets (same substep size as the
     * moving Black Hole projectile).
     */
    public static final double PROJECTILE_SUBSTEP = 0.25;

    /**
     * Vanilla TNT's large-blast presentation level (its {@code EXPLOSION_EMITTER}
     * blast with the generic explode sound at volume 4 / pitch 1). This is the
     * baseline the user asked us to reach and then exceed.
     */
    public static final int TNT_EQUIVALENT_FX_LEVEL = 4;

    /** User-requested visual uplift above the TNT-equivalent presentation. */
    public static final int EXPLOSION_FX_LEVEL_BONUS = 2;

    /** TNT-equivalent plus two further large-blast levels (4 + 2 = 6). */
    public static final int EXPLOSION_FX_LEVEL = TNT_EQUIVALENT_FX_LEVEL + EXPLOSION_FX_LEVEL_BONUS;

    /**
     * [remake] Number of large {@code EXPLOSION_EMITTER} bursts in the
     * detonation: one TNT-equivalent baseline burst plus one extra burst per
     * bonus level (3 total).
     */
    public static final int EXPLOSION_EMITTER_BURSTS = 1 + EXPLOSION_FX_LEVEL_BONUS;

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

    /**
     * Horizontal XZ gap between a point and an axis-aligned box footprint
     * (0 when the point is inside the footprint). Used for both the moving
     * rocket's circular blast membership and its horizontal splash falloff.
     */
    public static double horizontalGap(final double centerX, final double centerZ,
                                       final double minX, final double maxX,
                                       final double minZ, final double maxZ) {
        final double dx = Math.max(Math.max(minX - centerX, 0.0), centerX - maxX);
        final double dz = Math.max(Math.max(minZ - centerZ, 0.0), centerZ - maxZ);
        return Math.sqrt(dx * dx + dz * dz);
    }

    /** Vertical gap between {@code centerY} and the box's [minY, maxY] span. */
    public static double verticalGap(final double centerY, final double minY, final double maxY) {
        return Math.max(Math.max(minY - centerY, 0.0), centerY - maxY);
    }
}
