package io.github.zombiesaa.core.content;

/**
 * Pure rules for the map-only Elder Gun family.
 *
 * <p>Published by {@code 02_数值表/武器资料与机制全解.md}: the Elder Gun
 * fires a straight long beam that penetrates multiple enemies without a
 * target limit and stuns every surviving target. The Dead End monster table
 * also marks the <b>Ender Zombie</b> as immune to Elder Gun's stun.</p>
 *
 * <p>No source publishes a stun duration, particle id, beam colour or the
 * exact slowness level. {@link #STUN_DURATION_MILLIS} and
 * {@link #STUN_SLOWNESS_AMPLIFIER} are therefore documented
 * {@code [remake]} tuning values, kept in this one pure class so the runtime
 * and tests share them.</p>
 */
public final class ElderGunRules {
    /** [remake] how long a landed Elder Gun beam stuns a target. */
    public static final long STUN_DURATION_MILLIS = 1_500L;

    /** The stun duration in server ticks (20 ticks = 1 s). */
    public static final int STUN_DURATION_TICKS = (int) (STUN_DURATION_MILLIS / 50L);

    /**
     * [remake] Slowness amplifier that brings a zombie to a standstill without
     * toggling its AI off (so we never have to guess/restore a previously
     * stationary Blaze/Ghast state).
     */
    public static final int STUN_SLOWNESS_AMPLIFIER = 250;

    /** Profile id of the DE Ender Zombie (zombie-skins override on THE_OLD_ONE). */
    public static final String ENDER_ZOMBIE_PROFILE = "de_ender_zombie";

    /**
     * Practical value for "unlimited" piercing: the runtime ray walk stops as
     * soon as no further target is hit, so no unbounded allocation is needed.
     */
    public static final int UNLIMITED_PIERCE_TARGETS = Integer.MAX_VALUE;

    private ElderGunRules() {
    }

    /** Whether {@code type} is an Elder Gun form. */
    public static boolean isElderGun(final WeaponType type) {
        return type != null && type.getFamily() == WeaponFamily.ELDER_GUN;
    }

    /**
     * Whether a spawn's normalised map-profile id is the DE Ender Zombie,
     * which the monster table says is immune to Elder Gun's stun. A null /
     * unknown profile is an ordinary stunnable target.
     */
    public static boolean isStunImmuneProfile(final String profileId) {
        return profileId != null
                && ENDER_ZOMBIE_PROFILE.equals(profileId.trim().toLowerCase(java.util.Locale.ROOT));
    }

    /** Whether the stun portion applies to a target with {@code profileId}. */
    public static boolean canStunProfile(final String profileId) {
        return !isStunImmuneProfile(profileId);
    }
}
