package io.github.zombiesaa.core.content;

/**
 * Pure rules for the Prison-only Rail Gun family.
 *
 * <p>Published by {@code 02_数值表/武器资料与机制全解.md}: each trigger fires
 * <b>10 bullets per shot</b> and the volley penetrates many enemies; damage
 * is 5/6/7/9 per bullet at Base/I/II/III, total ammo 24 and III's magazine is
 * 2. No source gives an official target cap for the penetration; "many" is
 * modelled as the same effectively-unlimited ray walk used by the Elder Gun
 * (it ends at the first blocking wall or when no further target lies on the
 * ray). Non-III magazine sizes, fire cadence, reload times and hit gold are
 * documented {@code [remake]} in the catalog.</p>
 */
public final class RailGunRules {
    /** Published: each Rail Gun trigger fires ten bullets. */
    public static final int BULLETS_PER_SHOT = 10;

    /**
     * Practical target limit for the piercing volley. The ray walk exits as
     * soon as no target remains, so this sentinel does not allocate that many.
     */
    public static final int PIERCE_TARGET_LIMIT = Integer.MAX_VALUE;

    private RailGunRules() {
    }

    /** Whether {@code type} belongs to the Rail Gun upgrade chain. */
    public static boolean isRailGun(final WeaponType type) {
        return type != null && type.getFamily() == WeaponFamily.RAIL_GUN;
    }

    /**
     * Damage a single pierced target takes from one complete volley when all
     * ten bullets land: catalogue bullet damage x 10. The normal critical
     * multiplier is applied later by the hitscan path.
     */
    public static double volleyDamage(final WeaponType type) {
        if (!isRailGun(type)) {
            return type == null ? 0.0 : type.getDamage();
        }
        return type.getDamage() * Math.max(1, type.getPellets());
    }
}
