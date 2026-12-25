package io.github.zombiesaa.core.session;

/**
 * Immutable snapshot of the twelve per-session gameplay switches.
 *
 * <p>Defaults intentionally match {@link GameplayPreset#OFFICIAL}. The two
 * preset constants are the only places that define quick-switch defaults; all
 * runtime systems read the session snapshot rather than the global config.</p>
 */
public record GameplayOptions(
        boolean enhancedSwordBlock,
        boolean zapperRepeatHits,
        boolean shotgunAutoAim,
        boolean repeatRoundPowerUps,
        boolean zapperAutoAim,
        boolean ultimatePerk,
        boolean enhancedCritDamage,
        boolean critArmorBypass,
        boolean luckyChestUsesHint,
        boolean blackHoleHitGold,
        boolean blackHoleStraightTrajectory,
        boolean spaceBlasterTimerJitter) {

    /** Official/default: all local conveniences off; critical armor bypass stays on. */
    public static final GameplayOptions OFFICIAL = fromPreset(GameplayPreset.OFFICIAL);
    /** Enhanced/current: all local conveniences on except Zapper auto-aim; crits are 2.0x. */
    public static final GameplayOptions ENHANCED = fromPreset(GameplayPreset.ENHANCED);

    public static GameplayOptions fromPreset(final GameplayPreset preset) {
        final GameplayPreset resolved = preset == null ? GameplayPreset.OFFICIAL : preset;
        return new GameplayOptions(
                GameplayOption.ENHANCED_SWORD_BLOCK.valueIn(resolved),
                GameplayOption.ZAPPER_REPEAT_HITS.valueIn(resolved),
                GameplayOption.SHOTGUN_AUTO_AIM.valueIn(resolved),
                GameplayOption.REPEAT_ROUND_POWER_UPS.valueIn(resolved),
                GameplayOption.ZAPPER_AUTO_AIM.valueIn(resolved),
                GameplayOption.ULTIMATE_PERK.valueIn(resolved),
                GameplayOption.ENHANCED_CRIT_DAMAGE.valueIn(resolved),
                GameplayOption.CRIT_ARMOR_BYPASS.valueIn(resolved),
                GameplayOption.LUCKY_CHEST_USES_HINT.valueIn(resolved),
                GameplayOption.BLACK_HOLE_HIT_GOLD.valueIn(resolved),
                GameplayOption.BLACK_HOLE_STRAIGHT_TRAJECTORY.valueIn(resolved),
                GameplayOption.SPACE_BLASTER_TIMER_JITTER.valueIn(resolved));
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
            case ZAPPER_AUTO_AIM -> zapperAutoAim;
            case ULTIMATE_PERK -> ultimatePerk;
            case ENHANCED_CRIT_DAMAGE -> enhancedCritDamage;
            case CRIT_ARMOR_BYPASS -> critArmorBypass;
            case LUCKY_CHEST_USES_HINT -> luckyChestUsesHint;
            case BLACK_HOLE_HIT_GOLD -> blackHoleHitGold;
            case BLACK_HOLE_STRAIGHT_TRAJECTORY -> blackHoleStraightTrajectory;
            case SPACE_BLASTER_TIMER_JITTER -> spaceBlasterTimerJitter;
        };
    }

    /** Returns a copy with one switch changed; unchanged values return this record. */
    public GameplayOptions with(final GameplayOption option, final boolean enabled) {
        if (option == null || isEnabled(option) == enabled) {
            return this;
        }
        return switch (option) {
            case ENHANCED_SWORD_BLOCK -> new GameplayOptions(enabled, zapperRepeatHits,
                    shotgunAutoAim, repeatRoundPowerUps, zapperAutoAim, ultimatePerk,
                    enhancedCritDamage, critArmorBypass, luckyChestUsesHint, blackHoleHitGold,
                    blackHoleStraightTrajectory, spaceBlasterTimerJitter);
            case ZAPPER_REPEAT_HITS -> new GameplayOptions(enhancedSwordBlock, enabled,
                    shotgunAutoAim, repeatRoundPowerUps, zapperAutoAim, ultimatePerk,
                    enhancedCritDamage, critArmorBypass, luckyChestUsesHint, blackHoleHitGold,
                    blackHoleStraightTrajectory, spaceBlasterTimerJitter);
            case SHOTGUN_AUTO_AIM -> new GameplayOptions(enhancedSwordBlock, zapperRepeatHits,
                    enabled, repeatRoundPowerUps, zapperAutoAim, ultimatePerk,
                    enhancedCritDamage, critArmorBypass, luckyChestUsesHint, blackHoleHitGold,
                    blackHoleStraightTrajectory, spaceBlasterTimerJitter);
            case REPEAT_ROUND_POWER_UPS -> new GameplayOptions(enhancedSwordBlock, zapperRepeatHits,
                    shotgunAutoAim, enabled, zapperAutoAim, ultimatePerk,
                    enhancedCritDamage, critArmorBypass, luckyChestUsesHint, blackHoleHitGold,
                    blackHoleStraightTrajectory, spaceBlasterTimerJitter);
            case ZAPPER_AUTO_AIM -> new GameplayOptions(enhancedSwordBlock, zapperRepeatHits,
                    shotgunAutoAim, repeatRoundPowerUps, enabled, ultimatePerk,
                    enhancedCritDamage, critArmorBypass, luckyChestUsesHint, blackHoleHitGold,
                    blackHoleStraightTrajectory, spaceBlasterTimerJitter);
            case ULTIMATE_PERK -> new GameplayOptions(enhancedSwordBlock, zapperRepeatHits,
                    shotgunAutoAim, repeatRoundPowerUps, zapperAutoAim, enabled,
                    enhancedCritDamage, critArmorBypass, luckyChestUsesHint, blackHoleHitGold,
                    blackHoleStraightTrajectory, spaceBlasterTimerJitter);
            case ENHANCED_CRIT_DAMAGE -> new GameplayOptions(enhancedSwordBlock, zapperRepeatHits,
                    shotgunAutoAim, repeatRoundPowerUps, zapperAutoAim, ultimatePerk,
                    enabled, critArmorBypass, luckyChestUsesHint, blackHoleHitGold,
                    blackHoleStraightTrajectory, spaceBlasterTimerJitter);
            case CRIT_ARMOR_BYPASS -> new GameplayOptions(enhancedSwordBlock, zapperRepeatHits,
                    shotgunAutoAim, repeatRoundPowerUps, zapperAutoAim, ultimatePerk,
                    enhancedCritDamage, enabled, luckyChestUsesHint, blackHoleHitGold,
                    blackHoleStraightTrajectory, spaceBlasterTimerJitter);
            case LUCKY_CHEST_USES_HINT -> new GameplayOptions(enhancedSwordBlock, zapperRepeatHits,
                    shotgunAutoAim, repeatRoundPowerUps, zapperAutoAim, ultimatePerk,
                    enhancedCritDamage, critArmorBypass, enabled, blackHoleHitGold,
                    blackHoleStraightTrajectory, spaceBlasterTimerJitter);
            case BLACK_HOLE_HIT_GOLD -> new GameplayOptions(enhancedSwordBlock, zapperRepeatHits,
                    shotgunAutoAim, repeatRoundPowerUps, zapperAutoAim, ultimatePerk,
                    enhancedCritDamage, critArmorBypass, luckyChestUsesHint, enabled,
                    blackHoleStraightTrajectory, spaceBlasterTimerJitter);
            case BLACK_HOLE_STRAIGHT_TRAJECTORY -> new GameplayOptions(enhancedSwordBlock,
                    zapperRepeatHits, shotgunAutoAim, repeatRoundPowerUps, zapperAutoAim,
                    ultimatePerk, enhancedCritDamage, critArmorBypass, luckyChestUsesHint,
                    blackHoleHitGold, enabled, spaceBlasterTimerJitter);
            case SPACE_BLASTER_TIMER_JITTER -> new GameplayOptions(enhancedSwordBlock,
                    zapperRepeatHits, shotgunAutoAim, repeatRoundPowerUps, zapperAutoAim,
                    ultimatePerk, enhancedCritDamage, critArmorBypass, luckyChestUsesHint,
                    blackHoleHitGold, blackHoleStraightTrajectory, enabled);
        };
    }

    /** Returns a copy with the given toggle inverted. */
    public GameplayOptions toggle(final GameplayOption option) {
        if (option == null) {
            return this;
        }
        return with(option, !isEnabled(option));
    }

    /** OFFICIAL / ENHANCED when all switches match, otherwise {@code null} (custom). */
    public GameplayPreset matchingPreset() {
        if (equals(OFFICIAL)) {
            return GameplayPreset.OFFICIAL;
        }
        if (equals(ENHANCED)) {
            return GameplayPreset.ENHANCED;
        }
        return null;
    }
}
