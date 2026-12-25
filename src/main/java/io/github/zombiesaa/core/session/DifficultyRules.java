package io.github.zombiesaa.core.session;

/**
 * Pure difficulty tuning for EZ / NORMAL / RIP, with the 2026-12-25
 * regeneration and Resistance rules.
 *
 * <p><b>Regeneration (2026-12-25 latest):</b>
 * out of combat (3 s without actual HP damage and not burning/poisoned/withered)
 * every mode carries Regeneration III (amplifier 2). Any real damaging hit —
 * any {@code EntityDamageEvent} cause whose final damage after block / armor /
 * resistance is {@code > 0} and not cancelled — immediately sets the
 * difficulty's combat tier: <b>EZ Regeneration II (amplifier 1)</b> and
 * <b>NORMAL / RIP Regeneration I (amplifier 0)</b>, and restarts the 3 s
 * out-of-combat timer. The drop is direct, not one tier per hit: repeated hits
 * in combat keep the same per-difficulty tier. Hits whose damage reduction
 * reaches 100% deal no actual HP damage ({@code getFinalDamage() <= 0} or a
 * vanilla-cancelled block) and therefore never change regeneration.</p>
 *
 * <p><b>Official vs Enhanced sword/shield blocking:</b> the Knife's
 * {@code blocks_attacks} component blocks 50%. In Official mode
 * ({@code enhancedSwordBlock=false}) armor applies to the post-block remainder,
 * so block + armor never reaches 100% reduction and even a blocked hit still
 * changes regeneration. In Enhanced mode ({@code enhancedSwordBlock=true})
 * armor is computed on the pre-block base and can stack with block to 100%
 * immunity ({@code getFinalDamage() == 0}), which takes no HP and does not
 * change regeneration. This replaces the 2026-12-24 immediate III→I +
 * baseDamage&gt;0 rule and the interim III→II→I stepping rule.</p>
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
    /** Regeneration I (amplifier 0): the NORMAL / RIP combat tier. */
    public static final int COMBAT_REGEN_AMPLIFIER = 0;
    /** Regeneration II (amplifier 1): the EZ combat tier after a real hit. */
    public static final int EZ_COMBAT_REGEN_AMPLIFIER = 1;
    /** No real damage for this long upgrades regeneration to III (all modes). */
    public static final long OUT_OF_COMBAT_MILLIS = 3_000L;
    /** Resistance I = amplifier 0 = 20% damage reduction (EZ only). */
    public static final int EZ_RESISTANCE_AMPLIFIER = 0;
    /** RIP The Old One diamond-axe chance: 6.66%. */
    public static final double OLD_ONE_DIAMOND_AXE_CHANCE = 0.0666;

    private DifficultyRules() {
    }

    /**
     * In-combat Regeneration amplifier for the difficulty: EZ keeps
     * Regeneration II (amp 1), NORMAL and RIP use Regeneration I (amp 0).
     * Every real hit resolves directly to this tier (no III → II → I stepping).
     */
    public static int combatRegenerationAmplifier(final GameDifficulty difficulty) {
        return difficulty == GameDifficulty.EZ
                ? EZ_COMBAT_REGEN_AMPLIFIER : COMBAT_REGEN_AMPLIFIER;
    }

    /**
     * Regeneration amplifier immediately after a real damaging hit: EZ
     * Regeneration II (amp 1), NORMAL/RIP Regeneration I (amp 0). This is a
     * direct drop to the difficulty's combat tier, not a one-tier step.
     */
    public static int regenerationAmplifierAfterDamage(final GameDifficulty difficulty) {
        return combatRegenerationAmplifier(difficulty);
    }

    /** Regeneration amplifier once enough time passed without damage (all modes). */
    public static int regenerationAmplifierOutOfCombat() {
        return OUT_OF_COMBAT_REGEN_AMPLIFIER;
    }

    /**
     * Starting amplifier for the 1 s sweep / initial spawn / revive: Regeneration
     * III (amp 2) out of combat, or the difficulty's combat tier for a fresh
     * 3 s combat window after revive / rejoin / first sighting (EZ II, NORMAL
     * and RIP I). Subsequent hits during combat are handled by
     * {@link #regenerationAmplifierAfterDamage(GameDifficulty)}.
     */
    public static int regenerationAmplifier(final GameDifficulty difficulty, final boolean outOfCombat) {
        return outOfCombat
                ? OUT_OF_COMBAT_REGEN_AMPLIFIER
                : combatRegenerationAmplifier(difficulty);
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
     * by a participant and must therefore set the difficulty's combat
     * regeneration tier and restart the 3 s out-of-combat timer.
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
     * attacks still carry positive final damage and change regeneration.</p>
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
