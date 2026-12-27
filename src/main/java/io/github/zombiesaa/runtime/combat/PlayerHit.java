package io.github.zombiesaa.runtime.combat;

import io.github.zombiesaa.core.session.CombatRules;
import io.github.zombiesaa.zombie.DamageReductionRules;
import org.bukkit.event.entity.EntityDamageEvent;
import org.bukkit.event.entity.EntityDamageEvent.DamageModifier;

/** Resolve a participant's armor and lethal threshold on the same Paper event, once. */
@SuppressWarnings("deprecation")
final class PlayerHit {
    private static final DamageModifier[] MODIFIERS = DamageModifier.values();

    private PlayerHit() {}

    /**
     * Deterministic Enhanced-sword-block guard. When a real vanilla blocking
     * modifier applied and the flat armor rule covers the whole post-block
     * remainder, cancel the hit outright instead of relying on downstream
     * modifier recomputation/rounding to end at exactly zero.
     */
    static boolean fullyBlocked(final EntityDamageEvent hit, final double armor) {
        if (hit == null || hit.isCancelled()) {
            return false;
        }
        final double blocking = hit.getDamage(DamageModifier.BLOCKING);
        if (blocking >= 0.0) {
            return false;
        }
        double beforeBlock = 0.0;
        for (final DamageModifier modifier : MODIFIERS) {
            if (modifier == DamageModifier.BLOCKING || modifier == DamageModifier.ARMOR) {
                break;
            }
            beforeBlock += hit.getDamage(modifier);
        }
        final double available = Math.max(0.0, beforeBlock + blocking);
        if (available <= 1.0e-9) {
            return true;
        }
        final double armorBase = Math.max(0.0, beforeBlock);
        final double absorbed = Math.min(available,
                armorBase * DamageReductionRules.armorReductionFactor(armor, armorBase, 0));
        return available - absorbed <= 1.0e-6;
    }

    static boolean resolve(final EntityDamageEvent hit, final double armor,
                           final boolean enhancedBlock, final double health) {
        if (hit.isCancelled()) {
            return false;
        }
        // Paper also supplies a zero ARMOR slot for armor-bypassing damage (fall,
        // poison, etc.). Only replace a mitigation the server actually applied.
        final double oldArmor = hit.getDamage(DamageModifier.ARMOR);
        if (oldArmor < 0 && armor > 0) {
            // Include hurt-window subtraction, freezing and helmet adjustments.
            // BLOCKING is the last modifier before ARMOR, and is optional.
            double beforeBlock = 0.0;
            for (final DamageModifier modifier : MODIFIERS) {
                if (modifier == DamageModifier.BLOCKING || modifier == DamageModifier.ARMOR) {
                    break;
                }
                beforeBlock += hit.getDamage(modifier);
            }
            final double block = hit.getDamage(DamageModifier.BLOCKING);
            final double available = Math.max(0, beforeBlock + block);
            final double armorBase = CombatRules.playerArmorDamageBase(beforeBlock, block, enhancedBlock);
            final double absorbed = Math.min(available, armorBase
                    * DamageReductionRules.armorReductionFactor(armor, armorBase, 0));
            hit.setDamage(DamageModifier.ARMOR, -absorbed);

            // setDamage(modifier, value) does not recompute the remaining modifiers.
            // Keep the actual resistance / enchantment percentages, then spend at
            // most the remaining hit on absorption hearts. Never create healing.
            final double oldRemaining = available + oldArmor;
            final double remaining = available - absorbed;
            final double scale = oldRemaining > 0 ? remaining / oldRemaining : 0;
            final double resistance = rescale(hit, DamageModifier.RESISTANCE, scale, remaining);
            final double magic = rescale(hit, DamageModifier.MAGIC, scale, remaining + resistance);
            rescale(hit, DamageModifier.ABSORPTION, 1, remaining + resistance + magic);
        }
        // LivingEntity.hurtServer casts final damage to float before applying it.
        return (float) hit.getFinalDamage() >= (float) health;
    }

    private static double rescale(final EntityDamageEvent hit, final DamageModifier modifier,
                                  final double scale, final double remaining) {
        final double original = hit.getDamage(modifier);
        if (original == 0) {
            return 0;
        }
        final double value = Math.max(-Math.max(0, remaining), original * scale);
        hit.setDamage(modifier, value);
        return value;
    }
}
