package io.github.zombiesaa.core.session;

import java.util.EnumSet;

/**
 * Immutable snapshot of the twenty-one per-session gameplay switches.
 *
 * <p>Defaults intentionally match {@link GameplayPreset#OFFICIAL}. The three
 * preset constants are the only places that define quick-switch defaults; all
 * runtime systems read the session snapshot rather than the global config.</p>
 */
public record GameplayOptions(
        boolean enhancedSwordBlock, boolean zapperRepeatHits, boolean shotgunAutoAim,
        boolean repeatRoundPowerUps, boolean bonusGoldDoubleGoldPair,
        boolean luckyChestRngCorrection, boolean zapperAutoAim, boolean ultimatePerk,
        boolean enhancedCritDamage, boolean critArmorBypass, boolean luckyChestUsesHint,
        boolean luckyChestSneakDiscard, boolean sidebarCompanionTierHighlight,
        boolean earlyWaveAdvance, boolean fastRoundGap, boolean fastRoundGapWave1Giant,
        boolean ripExtendedRounds,
        boolean blackHoleHitGold, boolean blackHoleStraightTrajectory,
        boolean spaceBlasterTimerJitter, boolean skillIceBind, boolean skillMagicArmor,
        boolean skillMeteor, boolean magicArmorProtectionIvTier) {

    /** Official/default: all local conveniences off; critical armor bypass stays on. */
    public static final GameplayOptions OFFICIAL = fromPreset(GameplayPreset.OFFICIAL);
    /** Enhanced/current: all local conveniences on except Zapper auto-aim; crits are 2.0x. */
    public static final GameplayOptions ENHANCED = fromPreset(GameplayPreset.ENHANCED);
    /** Enhanced plus the new remake-only skills and Magic Armor's Protection IV tier. */
    public static final GameplayOptions ENHANCED_PLUS = fromPreset(GameplayPreset.ENHANCED_PLUS);

    public static GameplayOptions fromPreset(final GameplayPreset preset) {
        final GameplayPreset resolved = preset == null ? GameplayPreset.OFFICIAL : preset;
        final EnumSet<GameplayOption> enabled = EnumSet.noneOf(GameplayOption.class);
        for (final GameplayOption option : GameplayOption.values()) {
            if (option.valueIn(resolved)) {
                enabled.add(option);
            }
        }
        return fromEnabledSet(enabled);
    }

    public boolean isEnabled(final GameplayOption option) {
        if (option == null) {
            return false;
        }
        return switch (option) {
            case ENHANCED_SWORD_BLOCK -> enhancedSwordBlock;
            case ZAPPER_REPEAT_HITS -> zapperRepeatHits;
            case SHOTGUN_AUTO_AIM -> shotgunAutoAim;
            case REPEAT_ROUND_POWER_UPS -> repeatRoundPowerUps;
            case BONUS_GOLD_DOUBLE_GOLD_PAIR -> bonusGoldDoubleGoldPair;
            case LUCKY_CHEST_RNG_CORRECTION -> luckyChestRngCorrection;
            case ZAPPER_AUTO_AIM -> zapperAutoAim;
            case ULTIMATE_PERK -> ultimatePerk;
            case ENHANCED_CRIT_DAMAGE -> enhancedCritDamage;
            case CRIT_ARMOR_BYPASS -> critArmorBypass;
            case LUCKY_CHEST_USES_HINT -> luckyChestUsesHint;
            case LUCKY_CHEST_SNEAK_DISCARD -> luckyChestSneakDiscard;
            case SIDEBAR_COMPANION_TIER_HIGHLIGHT -> sidebarCompanionTierHighlight;
            case EARLY_WAVE_ADVANCE -> earlyWaveAdvance;
            case FAST_ROUND_GAP -> fastRoundGap;
            case FAST_ROUND_GAP_WAVE1_GIANT -> fastRoundGapWave1Giant;
            case RIP_EXTENDED_ROUNDS -> ripExtendedRounds;
            case BLACK_HOLE_HIT_GOLD -> blackHoleHitGold;
            case BLACK_HOLE_STRAIGHT_TRAJECTORY -> blackHoleStraightTrajectory;
            case SPACE_BLASTER_TIMER_JITTER -> spaceBlasterTimerJitter;
            case SKILL_ICE_BIND -> skillIceBind;
            case SKILL_MAGIC_ARMOR -> skillMagicArmor;
            case SKILL_METEOR -> skillMeteor;
            case MAGIC_ARMOR_PROTECTION_IV_TIER -> magicArmorProtectionIvTier;
        };
    }

    /** Returns a copy with one switch changed; unchanged values return this record. */
    public GameplayOptions with(final GameplayOption option, final boolean enabled) {
        if (option == null || isEnabled(option) == enabled) {
            return this;
        }
        final EnumSet<GameplayOption> enabledOptions = EnumSet.noneOf(GameplayOption.class);
        for (final GameplayOption candidate : GameplayOption.values()) {
            if (isEnabled(candidate)) {
                enabledOptions.add(candidate);
            }
        }
        if (enabled) {
            enabledOptions.add(option);
        } else {
            enabledOptions.remove(option);
        }
        return fromEnabledSet(enabledOptions);
    }

    /** Single constructor bridge for the enum-backed enabled set. */
    private static GameplayOptions fromEnabledSet(final EnumSet<GameplayOption> enabled) {
        return new GameplayOptions(
                enabled.contains(GameplayOption.ENHANCED_SWORD_BLOCK),
                enabled.contains(GameplayOption.ZAPPER_REPEAT_HITS),
                enabled.contains(GameplayOption.SHOTGUN_AUTO_AIM),
                enabled.contains(GameplayOption.REPEAT_ROUND_POWER_UPS),
                enabled.contains(GameplayOption.BONUS_GOLD_DOUBLE_GOLD_PAIR),
                enabled.contains(GameplayOption.LUCKY_CHEST_RNG_CORRECTION),
                enabled.contains(GameplayOption.ZAPPER_AUTO_AIM),
                enabled.contains(GameplayOption.ULTIMATE_PERK),
                enabled.contains(GameplayOption.ENHANCED_CRIT_DAMAGE),
                enabled.contains(GameplayOption.CRIT_ARMOR_BYPASS),
                enabled.contains(GameplayOption.LUCKY_CHEST_USES_HINT),
                enabled.contains(GameplayOption.LUCKY_CHEST_SNEAK_DISCARD),
                enabled.contains(GameplayOption.SIDEBAR_COMPANION_TIER_HIGHLIGHT),
                enabled.contains(GameplayOption.EARLY_WAVE_ADVANCE),
                enabled.contains(GameplayOption.FAST_ROUND_GAP),
                enabled.contains(GameplayOption.FAST_ROUND_GAP_WAVE1_GIANT),
                enabled.contains(GameplayOption.RIP_EXTENDED_ROUNDS),
                enabled.contains(GameplayOption.BLACK_HOLE_HIT_GOLD),
                enabled.contains(GameplayOption.BLACK_HOLE_STRAIGHT_TRAJECTORY),
                enabled.contains(GameplayOption.SPACE_BLASTER_TIMER_JITTER),
                enabled.contains(GameplayOption.SKILL_ICE_BIND),
                enabled.contains(GameplayOption.SKILL_MAGIC_ARMOR),
                enabled.contains(GameplayOption.SKILL_METEOR),
                enabled.contains(GameplayOption.MAGIC_ARMOR_PROTECTION_IV_TIER));
    }

    /** Returns a copy with the given toggle inverted. */
    public GameplayOptions toggle(final GameplayOption option) {
        if (option == null) {
            return this;
        }
        return with(option, !isEnabled(option));
    }

    /** Three preset states when all switches match, otherwise {@code null} (custom). */
    public GameplayPreset matchingPreset() {
        if (equals(OFFICIAL)) {
            return GameplayPreset.OFFICIAL;
        }
        if (equals(ENHANCED)) {
            return GameplayPreset.ENHANCED;
        }
        if (equals(ENHANCED_PLUS)) {
            return GameplayPreset.ENHANCED_PLUS;
        }
        return null;
    }
}
