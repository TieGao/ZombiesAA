package io.github.zombiesaa.core.session;

/**
 * Pure difficulty tuning from the 2026-12-23 combined feedback, with the
 * 2026-12-24 regeneration correction.
 *
 * <p><b>Regeneration is identical in EZ, Normal and RIP</b> (2026-12-24 user
 * report: "EZ 模式生命恢复全程为 2，不符合被打后从 3 降级的全模式统一规则"):
 * out of combat (3 s without real damage and not burning/poisoned/withered)
 * every mode carries Regeneration III (amplifier 2); real damage drops the
 * effect to Regeneration I (amplifier 0) immediately and restarts the 3 s
 * timer. EZ <b>no longer</b> has a Regeneration II in-combat floor: the
 * 2026-12-23 <code>EZ_COMBAT_REGEN_AMPLIFIER = 1</code> special case made EZ
 * players sit on II for the whole time they were being hit (and prevented the
 * user-visible "drop from III to I" change on damage).</p>
 *
 * <p>EZ still keeps its own difficulty bonus: permanent Resistance I (20%
 * damage reduction, amplifier 0), granted once per player per session instead
 * of being reset on the regeneration sweep. Normal and RIP share the same
 * permanent buffs; RIP adds the encounter mechanics implemented by the monster
 * runtime (pig-zombie half-health anger, Eye Hunter mobile 1.9+ bow movement,
 * the charged-creeper high-damage centre and The Old One's diamond axe roll).</p>
 *
 * <p>2026-12-24 combat-hit rewrite: any damage event on a participant with a
 * positive base damage downgrades regeneration even when armor / Resistance
 * reduce {@code getFinalDamage()} to zero (Space Blaster / The Old One hits
 * under Resistance V), see {@link #isCombatHit}.</p>
 */
public final class DifficultyRules {
    /** Regeneration III (amplifier 2) after the out-of-combat delay (all modes). */
    public static final int OUT_OF_COMBAT_REGEN_AMPLIFIER = 2;
    /** In-combat floor for every mode: Regeneration I (amplifier 0). */
    public static final int COMBAT_REGEN_AMPLIFIER = 0;
    /** No real damage for this long upgrades regeneration to III (all modes). */
    public static final long OUT_OF_COMBAT_MILLIS = 3_000L;
    /** Resistance I = amplifier 0 = 20% damage reduction (EZ only). */
    public static final int EZ_RESISTANCE_AMPLIFIER = 0;
    /** RIP The Old One diamond-axe chance: 6.66%. */
    public static final double OLD_ONE_DIAMOND_AXE_CHANCE = 0.0666;

    private DifficultyRules() {
    }

    /**
     * Regeneration amplifier after taking real damage. All three difficulties
     * use Regeneration I (amp 0): EZ's former Regeneration II floor was the
     * 2026-12-24 "EZ 全程为 2" defect and is intentionally gone.
     */
    public static int regenerationAmplifierAfterDamage(final GameDifficulty difficulty) {
        return COMBAT_REGEN_AMPLIFIER;
    }

    /** Regeneration amplifier once enough time passed without damage (all modes). */
    public static int regenerationAmplifierOutOfCombat() {
        return OUT_OF_COMBAT_REGEN_AMPLIFIER;
    }

    /**
     * The single regeneration tier rule shared by EZ, Normal and RIP:
     * Regeneration III out of combat, Regeneration I otherwise (within 3 s of
     * real damage, or while burning/poisoned/withered). Amplifier II (1) is
     * never a desired state in any difficulty.
     */
    public static int regenerationAmplifier(final GameDifficulty difficulty, final boolean outOfCombat) {
        return outOfCombat
                ? OUT_OF_COMBAT_REGEN_AMPLIFIER
                : COMBAT_REGEN_AMPLIFIER;
    }

    /**
     * Out-of-combat predicate shared by every difficulty: at least
     * {@link #OUT_OF_COMBAT_MILLIS} since the last real damage and not
     * burning, poisoned or withered. Pure JDK logic so the 3 000 ms boundary
     * is covered by the regeneration scenario self-test.
     */
    public static boolean regenerationOutOfCombat(final long now, final long lastDamageAt,
                                                  final boolean burning, final boolean poisoned,
                                                  final boolean withered) {
        return now - lastDamageAt >= OUT_OF_COMBAT_MILLIS && !burning && !poisoned && !withered;
    }

    /**
     * Permanent Resistance amplifier for the difficulty, or {@code -1} when
     * no permanent Resistance is granted. EZ asks for Resistance I (20%);
     * Normal and RIP receive no permanent Resistance.
     */
    public static int permanentResistanceAmplifier(final GameDifficulty difficulty) {
        return difficulty == GameDifficulty.EZ ? EZ_RESISTANCE_AMPLIFIER : -1;
    }

    /**
     * Whether a {@code EntityDamageEvent} is a real hit that should drop a
     * participant's regeneration to I and restart the 3 s out-of-combat timer.
     *
     * <p>Paper 26.2 resolves {@code DamageModifier.ARMOR} and
     * {@code DamageModifier.RESISTANCE} before MONITOR listeners. A player
     * carrying strong Resistance (for example Resistance V, 100% reduction in
     * Minecraft 26.2) can take <b>zero</b> final damage from a Space Blaster
     * bolt or a The Old One melee hit. The hit still happened, so the combat
     * downgrade must not be gated on {@code getFinalDamage() > 0}; the raw
     * {@code BASE} damage decides whether an uncancelled event counts.
     * Cancelled events count only when they still carry positive final damage
     * (the plugin's lethal interception cancels the event and downs the player),
     * so pure invulnerability / non-participant cancellations are ignored.</p>
     */
    public static boolean isCombatHit(final double baseDamage, final double finalDamage,
                                      final boolean cancelled) {
        if (baseDamage <= 0.0 || Double.isNaN(baseDamage) || Double.isInfinite(baseDamage)) {
            return false;
        }
        return !cancelled || finalDamage > 0.0;
    }

    /**
     * Whether EZ's permanent Resistance I should be granted on a participant's
     * first sighting in a session. It is granted at most once per player per
     * session, never re-applied or cleared on every tick, and never downgrades
     * a Resistance the player already has (e.g. a stronger manual Resistance V).
     * Normal and RIP never touch Resistance at all.
     */
    public static boolean shouldGrantPermanentResistance(final GameDifficulty difficulty,
                                                         final boolean alreadyGranted,
                                                         final boolean hasResistance) {
        return difficulty == GameDifficulty.EZ && !alreadyGranted && !hasResistance;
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
