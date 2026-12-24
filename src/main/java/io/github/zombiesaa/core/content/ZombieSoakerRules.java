package io.github.zombiesaa.core.content;

import java.util.EnumSet;
import java.util.Locale;
import java.util.Set;

/**
 * Pure rules for the map-only Zombie Soaker family.
 *
 * <p>Published by {@code 02_数值表/武器数值表.md} and the weapon description:
 * base form deals <b>3x</b> damage to fire zombies, Ultimate <b>4x</b>.
 * Everything else uses the published single-target hitscan damage (5 / 8)
 * and hit gold (5). The exact membership of "fire zombies" is not enumerated
 * by the source; the kind/profile sets below are a documented
 * {@code [remake]} grouping of the fire-immune / fire-themed monsters in the
 * local data (Pig Zombie, Magma family, Blaze, Fire Lord, Molten Zombie and
 * the DE Fire / Magma / Blaze / Inferno / Pig Zombie profiles).</p>
 *
 * <p>When a map-profile tag is present ({@code de_*}) the profile decides,
 * not its reuse slot: for example DE Bombie uses the MOLTEN_ZOMBIE slot but
 * profile {@code de_bombie}, so it is deliberately NOT fire-type. Future BB
 * profiles can be added to the set without changing the combat path.</p>
 */
public final class ZombieSoakerRules {
    /** Base form multiplier against a fire target (published 3x). */
    public static final double BASE_FIRE_MULTIPLIER = 3.0;

    /** Ultimate form multiplier against a fire target (published 4x). */
    public static final double ULTIMATE_FIRE_MULTIPLIER = 4.0;

    private static final Set<String> FIRE_PROFILES = Set.of(
            "de_fire_zombie",
            "de_magma_zombie",
            "de_blaze",
            "de_inferno",
            "de_pig_zombie");

    private static final Set<ZombieKind> FIRE_KINDS = EnumSet.of(
            ZombieKind.PIG_ZOMBIE,
            ZombieKind.MAGMA_BLOB,
            ZombieKind.MEGA_MAGMA,
            ZombieKind.BLAZE,
            ZombieKind.FIRE_LORD,
            ZombieKind.MOLTEN_ZOMBIE);

    private ZombieSoakerRules() {
    }

    /** Whether {@code type} is a Zombie Soaker form. */
    public static boolean isSoaker(final WeaponType type) {
        return type != null && type.getFamily() == WeaponFamily.ZOMBIE_SOAKER;
    }

    /**
     * Fire-target multiplier for {@code type}: 3 base / 4 Ultimate; 1 for
     * every other weapon (keeps the helper safe to call unconditionally).
     */
    public static double fireMultiplier(final WeaponType type) {
        if (!isSoaker(type)) {
            return 1.0;
        }
        return type == WeaponType.ZOMBIE_SOAKER_ULTIMATE
                ? ULTIMATE_FIRE_MULTIPLIER : BASE_FIRE_MULTIPLIER;
    }

    /**
     * Whether a tracked zombie is a fire target. A non-null map-profile id
     * wins over the reused {@link ZombieKind} slot; otherwise the base kind
     * sets above apply.
     */
    public static boolean isFireTarget(final ZombieKind kind, final String profileId) {
        if (profileId != null && !profileId.isBlank()) {
            return FIRE_PROFILES.contains(profileId.trim().toLowerCase(Locale.ROOT));
        }
        return kind != null && FIRE_KINDS.contains(kind);
    }

    /**
     * Final base damage before critical multiplication for {@code type}
     * against a target with the given fire status. Non-Soaker forms always
     * return their catalogue damage.
     */
    public static double damageAgainst(final WeaponType type, final boolean fireTarget) {
        if (!isSoaker(type)) {
            return type == null ? 0.0 : type.getDamage();
        }
        return type.getDamage() * (fireTarget ? fireMultiplier(type) : 1.0);
    }
}
