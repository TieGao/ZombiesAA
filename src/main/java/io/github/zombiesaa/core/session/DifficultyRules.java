package io.github.zombiesaa.core.session;

/**
 * Pure difficulty tuning for EZ / NORMAL / RIP, with the 2026-12-25
 * {@code tofix (1)} regeneration and Resistance rules.
 *
 * <p><b>Regeneration (identical in EZ, Normal and RIP):</b>
 * out of combat (3 s without actual HP damage and not burning/poisoned/withered)
 * every mode carries Regeneration III (amplifier 2). Any real damaging hit —
 * any {@code EntityDamageEvent} cause whose final damage after block / armor /
 * resistance is {@code > 0} and not cancelled — drops regeneration <b>by one
 * tier</b> (III → II → I, floor I at amplifier 0) immediately and restarts the
 * 3 s out-of-combat timer. Hits whose damage reduction reaches 100% deal no
 * actual HP damage ({@code getFinalDamage() <= 0} or a vanilla-cancelled block)
 * and therefore never downgrade regeneration.</p>
 *
 * <p><b>Official vs Enhanced sword/shield blocking:</b> the Knife's
 * {@code blocks_attacks} component blocks 50%. In Official mode
 * ({@code enhancedSwordBlock=false}) armor applies to the post-block remainder,
 * so block + armor never reaches 100% reduction and even a blocked hit still
 * downgrades regeneration. In Enhanced mode ({@code enhancedSwordBlock=true})
 * armor is computed on the pre-block base and can stack with block to 100%
 * immunity ({@code getFinalDamage() == 0}), which takes no HP and does not
 * downgrade. This replaces both the 2026-12-23 fixed EZ II floor (stayed on II
 * forever while being hit) and the 2026-12-24 immediate III→I + baseDamage&gt;0
 * rule.</p>
 *
 * <p>EZ also keeps its own difficulty bonus: permanent Resistance I (20%
 * damage reduction, amplifier 0) with its HUD potion icon visible. Normal and
 * RIP receive no permanent Resistance. RIP adds the encounter mechanics
 * implemented by the monster runtime (pig-zombie half-health anger, Eye Hunter
 * mobile 1.9+ bow movement, the charged-creeper high-damage centre and The Old
 * One's diamond axe roll).</p>
 */
public final class DifficultyRules {
    /** Regeneration III (amplifier 2) after the out-of-combat delay (all modes). */
    public static final int OUT_OF_COMBAT_REGEN_AMPLIFIER = 2;
    /** Minimum regeneration tier: Regeneration I (amplifier 0) in every mode. */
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
     * Regeneration amplifier immediately after a real damaging hit: one tier
     * below {@code currentAmplifier}, never below
     * {@link #COMBAT_REGEN_AMPLIFIER} (Regeneration I). Thus Regeneration III
     * (amp 2) becomes Regeneration II (amp 1) on the first hit and Regeneration
     * I (amp 0) on a further hit within combat. Difficulty is accepted to make
     * the shared EZ/Normal/RIP contract explicit and is intentionally unused.
     */
    public static int regenerationAmplifierAfterDamage(final GameDifficulty difficulty,
                                                       final int currentAmplifier) {
        final int bounded = Math.min(OUT_OF_COMBAT_REGEN_AMPLIFIER,
                Math.max(COMBAT_REGEN_AMPLIFIER, currentAmplifier));
        return Math.max(COMBAT_REGEN_AMPLIFIER, bounded - 1);
    }

    /** Regeneration amplifier once enough time passed without damage (all modes). */
    public static int regenerationAmplifierOutOfCombat() {
        return OUT_OF_COMBAT_REGEN_AMPLIFIER;
    }

    /**
     * Starting amplifier for the 1 s sweep / initial spawn / revive: Regeneration
     * III (amp 2) out of combat, or the Regeneration I floor (amp 0) for a fresh
     * 3 s combat window after revive / rejoin / first sighting. Subsequent hits
     * during combat are handled by
     * {@link #regenerationAmplifierAfterDamage(GameDifficulty, int)}.
     */
    public static int regenerationAmplifier(final GameDifficulty difficulty, final boolean outOfCombat) {
        return outOfCombat
                ? OUT_OF_COMBAT_REGEN_AMPLIFIER
                : COMBAT_REGEN_AMPLIFIER;
    }

    /**
     * In-combat tier maintained by the periodic sweep without clobbering a
     * stepped-down tier. Pass the player's current Regeneration amplifier (or
     * a negative value when they have none): amplifier 1 (II) and amplifier 0
     * (I) are preserved as-is, so III → II is not overwritten back to I between
     * sweeps. Missing or stale III while already marked in combat resolves to
     * the Regeneration I floor (0).
     */
    public static int inCombatRegenAmplifier(final int currentAmplifier) {
        if (currentAmplifier < COMBAT_REGEN_AMPLIFIER
                || currentAmplifier >= OUT_OF_COMBAT_REGEN_AMPLIFIER) {
            return COMBAT_REGEN_AMPLIFIER;
        }
        return currentAmplifier;
    }

    /**
     * Out-of-combat predicate shared by every difficulty: at least
     * {@link #OUT_OF_COMBAT_MILLIS} since the last real HP damage and not
     * burning, poisoned or withered. Pure JDK logic so the 3 000 ms boundary
     * is covered by live server verification.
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
     * Whether an {@code EntityDamageEvent} represents actual HP damage taken
     * by a participant and must therefore drop regeneration by one tier and
     * restart the 3 s out-of-combat timer.
     *
     * <p>On Paper 26.x, {@code getFinalDamage()} is the exact float amount
     * subtracted from the player's health in {@code actuallyHurt}, after
     * BLOCKING, ARMOR (resolved by the plugin at HIGHEST), RESISTANCE and
     * magic modifiers. So this rule works for <b>all damage types</b> (melee,
     * projectiles, explosions, fire, lava, fall, poison, etc. — the listener
     * subscribes to {@code EntityDamageEvent}, not only entity-caused hits) and
     * automatically skips:</p>
     *
     * <ul>
     *   <li>100% damage-reduced hits (e.g. Enhanced sword block + high armor
     *       stacking to full immunity, or Resistance V): {@code finalDamage <= 0};</li>
     *   <li>hits fully blocked and cancelled by vanilla before damage
     *       application, invulnerability-frame / non-participant cancellations
     *       and the plugin's own cancelled lethal-downing interception.</li>
     * </ul>
     *
     * <p>In Official mode block only removes 50% before armor is applied to the
     * remainder, so reduction never reaches 100% here and sword/shield-blocked
     * attacks still carry positive final damage and downgrade regeneration.</p>
     */
    public static boolean isCombatHit(final double finalDamage, final boolean cancelled) {
        return !cancelled && Double.isFinite(finalDamage) && finalDamage > 0.0;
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
