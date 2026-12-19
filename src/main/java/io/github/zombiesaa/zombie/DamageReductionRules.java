package io.github.zombiesaa.zombie;

/**
 * Pure vanilla-style armor damage-reduction rules used for the Mega Magma
 * custom mitigation (gap G-07, 2026-12-20). JDK-only so the dependency-free
 * self-tests can exercise the numbers without the Paper API.
 *
 * <p>Minecraft's armor layer removes the fraction</p>
 *
 * <pre>
 *   reduction = min(20, max(armor / 5, armor - damage / (2 + toughness / 4))) / 25
 * </pre>
 *
 * <p>of the incoming damage (0..0.8, i.e. up to 80%), where {@code armor} is
 * the armor-point value, {@code damage} the raw hit and {@code toughness} the
 * armor-toughness attribute (0 when absent). The effective armor is capped at
 * 20 points, which is why Mega Magma's documented 90 armour cannot be
 * expressed through the vanilla {@code Attribute.ARMOR} (its reduction stops
 * at the same 80% as 20 points and the attribute itself is clamped to 30).</p>
 *
 * <p>G-07 solution: the vanilla {@code ARMOR} attribute of tracked Mega Magma
 * family cubes is set to 0 in {@code ZombieManager} (no vanilla armor layer
 * applies, so the two layers can never stack), and
 * {@code GameManager.applyMegaMagmaReduction} applies this formula exactly
 * once to the base damage of every {@code EntityDamageEvent} aimed at a
 * tracked Mega Magma / magma chain child. Armor comes from
 * {@link CubeSplitRules#megaMagmaArmor(int)}: the king (NBT Size 23) has 90
 * armor, a smaller chain stage has {@code (Size + 1) × 3}.</p>
 *
 * <p>Worked numbers (toughness 0): armor 90 &rarr; effective 20 &rarr;
 * reduction 0.80 (80%); armor 20 with tiny damage &rarr; 0.80 (drops to 0.16
 * at 100 damage because effective armor becomes armor/5 = 4); armor 48 (Size
 * 15 child) &rarr; 0.80; armor 3 (Size 0 child) &rarr; 0.024 (2.4%).</p>
 */
public final class DamageReductionRules {
    /** Vanilla cap of the effective-armor term: 20 armor points = 80% reduction. */
    public static final double MAX_EFFECTIVE_ARMOR = 20.0;
    /** Vanilla divisor that turns effective armor into the removed fraction. */
    public static final double ARMOR_DIVISOR = 25.0;
    /** Highest reduction the armor layer can reach (20 / 25 = 80%). */
    public static final double MAX_REDUCTION_FACTOR = MAX_EFFECTIVE_ARMOR / ARMOR_DIVISOR;

    private DamageReductionRules() {
    }

    /**
     * Effective armor points of the vanilla formula in {@code [0, 20]}:
     * {@code min(20, max(armor / 5, armor - damage / (2 + toughness / 4)))}.
     * Negative armor / damage / toughness are clamped to 0; zero armor gives 0.
     */
    public static double effectiveArmor(final double armor, final double damage, final double toughness) {
        final double a = Math.max(0.0, armor);
        if (a <= 0.0) {
            return 0.0;
        }
        final double d = Math.max(0.0, damage);
        final double t = Math.max(0.0, toughness);
        final double byDamage = a - d / (2.0 + t / 4.0);
        return Math.min(MAX_EFFECTIVE_ARMOR, Math.max(a / 5.0, byDamage));
    }

    /**
     * Fraction of the incoming damage removed by the armor layer, in
     * {@code [0, 0.8]}: {@code effectiveArmor(...) / 25}. Armor 90 with damage
     * 6 and toughness 0 gives 0.8 (80% reduction); armor 3 gives 0.024.
     */
    public static double armorReductionFactor(final double armor, final double damage, final double toughness) {
        return effectiveArmor(armor, damage, toughness) / ARMOR_DIVISOR;
    }

    /**
     * Damage left after the armor layer: {@code damage × (1 - factor)}.
     * Zero or negative damage stays 0; armor 90 turns a 6-damage hit into 1.2.
     */
    public static double applyArmor(final double armor, final double damage, final double toughness) {
        final double d = Math.max(0.0, damage);
        if (d <= 0.0) {
            return 0.0;
        }
        return d * (1.0 - armorReductionFactor(armor, d, toughness));
    }

    /** Armor value of a Mega Magma family cube at NBT {@code size} (the king is 90). */
    public static double megaMagmaArmor(final int size) {
        return CubeSplitRules.megaMagmaArmor(size);
    }

    /**
     * Damage a Mega Magma family cube at NBT {@code size} actually takes from a
     * raw hit of {@code damage} with the given armor toughness.
     */
    public static double megaMagmaDamageAfterArmor(final int size, final double damage, final double toughness) {
        return applyArmor(megaMagmaArmor(size), damage, toughness);
    }
}
