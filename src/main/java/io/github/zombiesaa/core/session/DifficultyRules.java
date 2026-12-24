package io.github.zombiesaa.core.session;

/**
 * Pure difficulty tuning from the 2026-12-23 combined feedback.
 *
 * <p>EZ gives Resistance I (20% damage reduction, amplifier 0) and an
 * out-of-combat Regeneration III that drops only to Regeneration II on damage.
 * Normal and RIP drop to Regeneration I on damage. Normal and RIP share the
 * same permanent buffs; RIP adds the encounter mechanics implemented by the
 * monster runtime (pig-zombie half-health anger, Eye Hunter mobile 1.9+ bow
 * movement, the charged-creeper high-damage centre and The Old One's diamond
 * axe roll).</p>
 */
public final class DifficultyRules {
    /** Regeneration III (amplifier 2) after the out-of-combat delay. */
    public static final int OUT_OF_COMBAT_REGEN_AMPLIFIER = 2;
    /** EZ's in-combat floor: Regeneration II (amplifier 1). */
    public static final int EZ_COMBAT_REGEN_AMPLIFIER = 1;
    /** Normal/RIP in-combat floor: Regeneration I (amplifier 0). */
    public static final int STANDARD_COMBAT_REGEN_AMPLIFIER = 0;
    /** Resistance I = amplifier 0 = 20% damage reduction (EZ only). */
    public static final int EZ_RESISTANCE_AMPLIFIER = 0;
    /** RIP The Old One diamond-axe chance: 6.66%. */
    public static final double OLD_ONE_DIAMOND_AXE_CHANCE = 0.0666;

    private DifficultyRules() {
    }

    /** Regeneration amplifier after taking real damage. */
    public static int regenerationAmplifierAfterDamage(final GameDifficulty difficulty) {
        return difficulty == GameDifficulty.EZ
                ? EZ_COMBAT_REGEN_AMPLIFIER : STANDARD_COMBAT_REGEN_AMPLIFIER;
    }

    /** Regeneration amplifier once enough time passed without damage. */
    public static int regenerationAmplifierOutOfCombat() {
        return OUT_OF_COMBAT_REGEN_AMPLIFIER;
    }

    /**
     * Permanent Resistance amplifier for the difficulty, or {@code -1} when
     * no permanent Resistance is granted. EZ asks for Resistance I (20%);
     * Normal and RIP receive no permanent Resistance.
     */
    public static int permanentResistanceAmplifier(final GameDifficulty difficulty) {
        return difficulty == GameDifficulty.EZ ? EZ_RESISTANCE_AMPLIFIER : -1;
    }

    /** Probability that a RIP The Old One spawn rolls a diamond axe. */
    public static double oldOneDiamondAxeChance(final GameDifficulty difficulty) {
        return difficulty == GameDifficulty.RIP ? OLD_ONE_DIAMOND_AXE_CHANCE : 0.0;
    }

    /**
     * Whether pig zombies gain the RIP-only half-health special effect (+0.05
     * base movement speed). Pig zombies are always angry/attacking in every
     * difficulty; this flag only gates the extra speed bump.
     */
    public static boolean pigZombieEnragesAtHalfHealth(final GameDifficulty difficulty) {
        return difficulty == GameDifficulty.RIP;
    }

    /**
     * Whether an Eye Hunter with clear sight and an attack opportunity is
     * rooted by the -100% movement-speed attribute modifier. RIP ignores the
     * root and uses the mobile 1.9+ skeleton movement style.
     */
    public static boolean eyeHunterHoldsStillWhenAbleToAttack(final GameDifficulty difficulty) {
        return difficulty != GameDifficulty.RIP;
    }
}
