package io.github.zombiesaa.core.content;

/**
 * Rules for the Prison-only Black Hole Gun.
 *
 * <p>Published (A/B): the gun launches a black-particle projectile with an
 * initial velocity. On impact it explodes <b>once</b> for 20 HP, then pulls the
 * affected enemies toward the blast point and restricts their movement for
 * about seven seconds, bosses included. The attraction itself deals no
 * periodic damage. The original weapon has no hit gold and is the only
 * non-upgradable weapon.</p>
 *
 * <p>The exact projectile speed/flight model, blast and pull radius, pull
 * strength, root amplifier and whether the field captures enemies that enter
 * after the explosion are not published. The constants below are therefore
 * documented {@code [remake]} choices. The official-style default uses a
 * gravity/drag projectile approximation; the independent Enhanced option
 * {@link io.github.zombiesaa.core.session.GameplayOption#BLACK_HOLE_STRAIGHT_TRAJECTORY}
 * switches gravity and drag off and keeps the older constant-speed straight
 * line. The explosion deals its damage only once, and the seven-second field
 * re-applies a pull and the root to reachable targets in range; no
 * damage-over-time is attached to the field.</p>
 */
public final class BlackHoleRules {
    /** [remake] explosion / pull / root radius in blocks. */
    public static final double RADIUS = 7.0;

    /** Published: about 7 seconds of movement restriction. */
    public static final long ROOT_DURATION_MILLIS = 7_000L;

    /** 7 s in server ticks. */
    public static final int ROOT_DURATION_TICKS = (int) (ROOT_DURATION_MILLIS / 50L);

    /** [remake] high Slowness amplifier used to root the targets. */
    public static final int ROOT_SLOWNESS_AMPLIFIER = 250;

    /** [remake] initial projectile velocity in blocks per server tick. */
    public static final double PROJECTILE_SPEED = 1.5;

    /** [remake] gravity in blocks per tick squared (vanilla-snowball-like). */
    public static final double PROJECTILE_GRAVITY = 0.03;

    /** [remake] per-tick velocity retention (vanilla-snowball-like 0.99). */
    public static final double PROJECTILE_DRAG = 0.99;

    /**
     * [remake] maximum travel per collision trace. Smaller substeps keep the
     * moving projectile from tunnelling through thin walls or small targets.
     */
    public static final double PROJECTILE_SUBSTEP = 0.25;

    /**
     * [remake] per-tick pull velocity cap in blocks per tick. The pull is
     * horizontal and is re-applied while the seven-second field is active.
     */
    public static final double PULL_STRENGTH = 0.35;

    /**
     * [remake] proportional pull gain: at short range the requested velocity
     * is {@code distance * PULL_GAIN}, capped by {@link #PULL_STRENGTH}.
     */
    public static final double PULL_GAIN = 0.35;

    /** [remake] targets closer than this are held at the centre without jitter. */
    public static final double PULL_STOP_DISTANCE = 0.20;

    /**
     * {@code [remake only]} Optional Enhanced convenience gold per enemy hit
     * by the one-time explosion. The official Black Hole Gun awards no hit
     * gold (its catalogue hit-gold value is 0); only a session with
     * {@link io.github.zombiesaa.core.session.GameplayOption#BLACK_HOLE_HIT_GOLD}
     * enabled and applicable to its map uses this value.
     */
    public static final long REMAKE_HIT_GOLD_PER_TARGET = 20L;

    private BlackHoleRules() {
    }

    /** Whether {@code type} is the Black Hole Gun. */
    public static boolean isBlackHoleGun(final WeaponType type) {
        return type != null && type.getFamily() == WeaponFamily.BLACK_HOLE_GUN;
    }
}
