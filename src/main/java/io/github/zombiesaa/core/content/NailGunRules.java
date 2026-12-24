package io.github.zombiesaa.core.content;

/**
 * Pure range rule for the map-only Nail Gun family.
 *
 * <p>The source describes an extremely short effective range ("近战外
 * 1–2 m"); no numeric block value is published. {@link #EFFECTIVE_RANGE} is a
 * documented {@code [remake]} value. Other fields are catalogued directly in
 * {@link WeaponType}; the published damage tiers are 1.5 / 2.5 / 3.5 / 5 and
 * the published total ammo is 1200. Magazine size, fire cadence for lower
 * tiers and reload times not present in the source are also marked
 * {@code [remake]} in the catalog Javadoc.</p>
 */
public final class NailGunRules {
    /** [remake] effective hitscan range in blocks. */
    public static final double EFFECTIVE_RANGE = 2.5;

    private NailGunRules() {
    }

    /** Whether {@code type} belongs to the Nail Gun upgrade chain. */
    public static boolean isNailGun(final WeaponType type) {
        return type != null && type.getFamily() == WeaponFamily.NAIL_GUN;
    }
}
