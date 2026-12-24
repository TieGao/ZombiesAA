package io.github.zombiesaa.core.content;

/**
 * Pure rules for the Prison-only Black Hole Gun.
 *
 * <p>Published by the local data: 2150 G, 20 damage, 8 ammo, no upgrades,
 * pulls/limits movement of nearby enemies for about 7 seconds including
 * bosses. The pull radius and strength are not published; the constants here
 * are documented {@code [remake]} values. The implementation applies one
 * strong pull impulse at detonation plus a 7 s heavy Slowness root, not a
 * continuous pull every tick.</p>
 */
public final class BlackHoleRules {
    /** [remake] pull/root radius in blocks. */
    public static final double RADIUS = 7.0;

    /** Published: about 7 seconds of movement restriction. */
    public static final long ROOT_DURATION_MILLIS = 7_000L;

    /** 7 s in server ticks. */
    public static final int ROOT_DURATION_TICKS = (int) (ROOT_DURATION_MILLIS / 50L);

    /** [remake] high Slowness amplifier to root the targets. */
    public static final int ROOT_SLOWNESS_AMPLIFIER = 250;

    /** [remake] one-shot velocity component toward the impact point. */
    public static final double PULL_STRENGTH = 0.60;

    /** [remake] small upward component so the pull is visible on flat ground. */
    public static final double PULL_UP = 0.15;

    private BlackHoleRules() {
    }

    /** Whether {@code type} is the Black Hole Gun. */
    public static boolean isBlackHoleGun(final WeaponType type) {
        return type != null && type.getFamily() == WeaponFamily.BLACK_HOLE_GUN;
    }
}
