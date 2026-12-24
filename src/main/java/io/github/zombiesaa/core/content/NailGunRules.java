package io.github.zombiesaa.core.content;

/**
 * Pure range rule for the map-only Nail Gun family.
 *
 * <p>The source describes an extremely short effective range ("近战外
 * 1–2 m"); no numeric block value is published. {@link #EFFECTIVE_RANGE} is a
 * documented {@code [remake]} value. Other fields are catalogued directly in
 * {@link WeaponType}: the 2026-12-24 NamuWiki B-level per-tier table gives
 * damage 1.5 / 2.5 / 3.5 / 5, reserve 350 / 650 / 900 / 1200, magazine
 * 16 / 36 / 42 / 64, fire 0.30 / 0.20 / 0.15 / 0.10 s, reload
 * 2.0 / 1.7 / 1.4 / 1.1 s and hit gold 3 (crit 5).</p>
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
