package io.github.zombiesaa.zombie;

/**
 * Pure armor damage-reduction rules — the original Minecraft-1.8 style flat
 * formula, confirmed for Hypixel Zombies by the user on 2026-12-20 10:16:
 *
 * <pre>
 *   factor = min(20, max(0, armorPoints)) / 25     // 1 armor point = 4%, cap 80%
 *   final  = damage * (1 - factor)
 * </pre>
 *
 * <p><b>Original figures (user 2026-12-20 10:16):</b> 1 armor point = 4%
 * reduction, capped at 80%; leather 28%, gold 44%, chain 48%, iron 60%,
 * diamond 80%. Zombies have an innate 2 defense points plus their equipment
 * armor; the user's实测 pistol 6 → leather 4 / chain 3 / iron 2.5
 * (= 4.08 / 2.64 / 1.92 with this formula). Hypixel's original ran the
 * Minecraft-1.8 armor mechanism, where armor mitigation is flat and has no
 * toughness or damage-based attenuation.</p>
 *
 * <p><b>2026-12-20 task-40:</b> previous builds used Paper 26.2's modern
 * vanilla formula {@code min(20, max(armor/5, armor - damage/(2+toughness/4)))/25}
 * (toughness + damage attenuation), which gave leather zombies 4.8 / chain
 * 3.36 / iron 2.64 and only ~20% for a leather player — wrong for the
 * original. This class now implements the flat 1.8 rule: the {@code damage}
 * and {@code toughness} arguments are kept for API compatibility only and are
 * ignored. {@code GameManager.applySessionArmorRules} applies the same flat
 * factor to session players and tracked session zombies; ordinary hits use
 * flat armor.</p>
 *
 * <p><b>Mega Magma (G-07 custom 90-armor layer):</b> the documented values are
 * 90 armor for the king (Size 23) and {@code (Size + 1) × 3} for the chain
 * children. Under the flat rule armor 90 → capped 80% (6 damage → 1.2),
 * 48/36/24 → 80%, 12 → 48%, 6 → 24%, 3 → 12%. The ARMOR attribute stays 0 on
 * these cubes ({@code ZombieManager}) so only this custom layer applies.</p>
 *
 * <p><b>Critical hits (2026-12-20 10:42 final rule): 1.5x damage that ignores
 * armor.</b> {@link #applyArmorWithBypass(double, double, double, double)}
 * lets the critical 1.5x damage {@code b} pass in full and applies the flat
 * formula only to the remaining non-critical damage: armor 8, pistol 6 →
 * normal 4.08, fully critical 9.0 (6 × 1.5), mixed bypass 4.5 → 4.5 + 1.5 ×
 * 0.68 = 5.52; Mega Magma king armor 90, pistol 6 → normal 1.2, fully critical
 * 9.0.</p>
 *
 * <p>[remake] notes: the original's exact per-hit rounding (e.g. whether the
 * client showed 4 or 4.08) is not reproduced — we keep doubles. The flat
 * 4%/point, the 80% cap and the per-tier percentages are the user's
 * 2026-12-20 10:16 original figures; World Ender's ARMOR=20 + diamond equipment
 * also caps at 80%.</p>
 */
public final class DamageReductionRules {
    /** Cap of the effective-armor term: 20 armor points = 80% reduction. */
    public static final double MAX_EFFECTIVE_ARMOR = 20.0;
    /** Divisor that turns armor points into the removed fraction: 25 → 4% per point. */
    public static final double ARMOR_DIVISOR = 25.0;
    /** Highest reduction the armor layer can reach (20 / 25 = 80%). */
    public static final double MAX_REDUCTION_FACTOR = MAX_EFFECTIVE_ARMOR / ARMOR_DIVISOR;

    private DamageReductionRules() {
    }

    /**
     * Effective armor points for the flat 1.8 rule:
     * {@code min(20, max(0, armor))}. The {@code damage} and {@code toughness}
     * arguments are retained for API compatibility and are ignored — the
     * original 1.8 formula has no toughness and no damage-based attenuation.
     * NaN armor is treated as 0; negative armor clamps to 0.
     */
    public static double effectiveArmor(final double armor, final double damage, final double toughness) {
        if (Double.isNaN(armor)) {
            return 0.0;
        }
        return Math.min(MAX_EFFECTIVE_ARMOR, Math.max(0.0, armor));
    }

    /**
     * Fraction of the incoming damage removed by the armor layer, in
     * {@code [0, 0.8]}: {@code effectiveArmor(...) / 25} — 4% per armor point,
     * capped at 80%, independent of damage and toughness. Examples: armor
     * 7 → 0.28 (leather player), 11 → 0.44, 12 → 0.48, 15 → 0.60,
     * 16 → 0.64, 17 → 0.68, 18 → 0.72, 20 → 0.80; zombie totals 8 → 0.32,
     * 14 → 0.56, 17 → 0.68; Mega Magma 48/90 → 0.80, 12 → 0.48, 6 → 0.24,
     * 3 → 0.12.
     */
    public static double armorReductionFactor(final double armor, final double damage, final double toughness) {
        return effectiveArmor(armor, damage, toughness) / ARMOR_DIVISOR;
    }

    /**
     * Damage left after the flat armor layer: {@code damage × (1 - factor)}.
     * Zero, negative or NaN damage stays 0; armor 8 turns a 6-damage hit into
     * 4.08, armor 17 into 1.92, armor 20 into 1.2, armor 3 turns 10 damage into
     * 8.8, and armor 20 leaves 20 of 100 damage. Damage and toughness do not
     * change the factor.
     */
    public static double applyArmor(final double armor, final double damage, final double toughness) {
        if (Double.isNaN(damage) || damage <= 0.0) {
            return 0.0;
        }
        return damage * (1.0 - armorReductionFactor(armor, damage, toughness));
    }

    /**
     * Armor mitigation for a hit that carries an armor-bypassing (critical)
     * share — final 2026-12-20 10:42 rule: a critical hit is 1.5x damage and
     * that full 1.5x amount ignores armor.
     *
     * <p>{@code bypassDamage} is the critical share of {@code damage} (the
     * ×1.5 critical damage): it lands in full ({@code b}), while only the
     * remaining {@code damage - b} goes through the flat 1.8 armor formula.
     * Used for the Mega Magma 90-armor custom layer and the ordinary
     * tracked-zombie path ({@code GameManager.applySessionArmorRules}):
     * armor 8, pistol 6 → normal 4.08 / fully critical 9.0 (bypass 9) / mixed
     * bypass 4.5 → 4.5 + 1.5 × 0.68 = 5.52; Mega Magma king armor 90, pistol 6
     * → normal 1.2 / fully critical 9.0; Shotgun 3 critical (6.75 each = 20.25)
     * + 3 normal (4.5 each = 13.5) pellets = 33.75 total damage, 20.25 bypass,
     * on armor 8 → 20.25 + 13.5 × 0.68 = 29.43. {@code bypassDamage == 0}
     * reproduces {@link #applyArmor} exactly.</p>
     *
     * <p>Formula: {@code b = min(max(0, damage), max(0, bypassDamage));
     * return b + applyArmor(armor, damage - b, toughness);}</p>
     */
    public static double applyArmorWithBypass(final double armor, final double damage,
                                              final double toughness, final double bypassDamage) {
        final double d = Math.max(0.0, Double.isNaN(damage) ? 0.0 : damage);
        final double b = Math.min(d, Math.max(0.0, bypassDamage));
        return b + applyArmor(armor, d - b, toughness);
    }

    /** Armor value of a Mega Magma family cube at NBT {@code size} (the king is 90). */
    public static double megaMagmaArmor(final int size) {
        return CubeSplitRules.megaMagmaArmor(size);
    }

    /**
     * Damage a Mega Magma family cube at NBT {@code size} actually takes from a
     * raw hit of {@code damage} with the given armor toughness (ignored by the
     * flat rule).
     */
    public static double megaMagmaDamageAfterArmor(final int size, final double damage, final double toughness) {
        return applyArmor(megaMagmaArmor(size), damage, toughness);
    }
}
