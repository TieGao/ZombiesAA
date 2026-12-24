package io.github.zombiesaa.core.content;

/**
 * Pure rules for the Prison-only Rail Gun family.
 *
 * <p>2026-12-24 NamuWiki B-level per-tier table: each trigger fires
 * <b>10 bullets per shot</b> and the volley penetrates many enemies; damage
 * is 5/6/7/9 per bullet at Base/I/II/III, reserve 12/18/24/24, magazine
 * 1/2/2/2, fire 1.0/0.9/0.8/0.6 s, reload 5.0/4.0/3.2/2.0 s and hit gold 5
 * (crit 10). No source gives an official target cap for the penetration;
 * "many" is modelled as the same effectively-unlimited ray walk used by the
 * Elder Gun (it ends at the first blocking wall or when no further target
 * lies on the ray).</p>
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
