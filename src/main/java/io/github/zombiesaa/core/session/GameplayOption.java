package io.github.zombiesaa.core.session;

import java.util.Arrays;
import java.util.List;

/**
 * The independently configurable gameplay rules shown in the preparation-phase
 * settings menu. Each option carries the value used by the three presets; a
 * manual change may diverge from them and makes the session "custom".
 *
 * <p>Map-only options declare the {@link MapDifficultyRules.MapKind}s they are
 * available on. This keeps future per-map Enhanced content from appearing in
 * every map's settings menu. All options without a declared scope remain
 * shared by every map.</p>
 */
public enum GameplayOption {
    /** Enhanced keeps the combined block + armor behavior (~full immunity). */
    ENHANCED_SWORD_BLOCK("enhanced_sword_block", false, true),
    /** Enhanced lets a single Zapper shot hit the same unit 2x (base) / 3x (Ultimate). */
    ZAPPER_REPEAT_HITS("zapper_repeat_hits", false, true),
    /** Enhanced selects targets in the shotgun cone and distributes every pellet. */
    SHOTGUN_AUTO_AIM("shotgun_auto_aim", false, true),
    /** Enhanced allows Double Gold / Carpenter to drop repeatedly in one round. */
    REPEAT_ROUND_POWER_UPS("repeat_round_power_ups", false, false),
    /** Enhanced: 50% chance on the Bonus Gold round to also guarantee a Double Gold drop. */
    BONUS_GOLD_DOUBLE_GOLD_PAIR("bonus_gold_double_gold_pair", false, true),
    /** Enhanced: adaptive Lucky Chest RNG correction (bad streaks raise personal Luck; good streaks lower it). */
    LUCKY_CHEST_RNG_CORRECTION("lucky_chest_rng_correction", false, true),
    /** Off in all three presets; restores the legacy 25-degree Zapper auto-lock. */
    ZAPPER_AUTO_AIM("zapper_auto_aim", false, false),
    /** Enhanced enables the custom ULTIMATE PERK purchase and its damage bonus. */
    ULTIMATE_PERK("ultimate_perk", false, true),
    /** Enhanced uses 2.0x critical damage; Official uses the official 1.5x. */
    ENHANCED_CRIT_DAMAGE("enhanced_crit_damage", false, true),
    /** On in all three presets; when off, crits keep their multiplier but take armor normally. */
    CRIT_ARMOR_BYPASS("crit_armor_bypass", true, true),
    /**
     * Enhanced-only helper-mod convenience: append the remaining draws of a
     * finite Lucky Chest to the claim message. Official (including AA's
     * unlimited chest) never shows any remaining/attempts hint.
     */
    LUCKY_CHEST_USES_HINT("lucky_chest_uses_hint", false, true),
    /**
     * Enhanced QoL: Shift + right-clicking a revealed Lucky Chest reward (or the
     * chest itself) immediately discards it so unwanted rolls don't waste the 10 s
     * expiry wait. On by default in Enhanced / Enhanced+, and toggleable in Official.
     */
    LUCKY_CHEST_SNEAK_DISCARD("lucky_chest_sneak_discard", false, true),
    /** Optional HUD toggle: highlight AI companion tiers ([IV]/[III]/[II]/[I]) on the right sidebar. Off by default. */
    SIDEBAR_COMPANION_TIER_HIGHLIGHT("sidebar_companion_tier_highlight", false, false, false),
    /** Enhanced pace boost: advance to next wave once >70% killed (EZ >95%, RIP >50%). */
    EARLY_WAVE_ADVANCE("early_wave_advance", false, true),
    /** Enhanced+RIP pace boost: shorten inter-round rest from 10s to 6s in RIP mode. */
    FAST_ROUND_GAP("fast_round_gap", false, true),
    /** Optional RIP pace toggle: also apply 6s rest to Wave-1 Giant rounds (clips first 3-beep warning). Off by default. */
    FAST_ROUND_GAP_WAVE1_GIANT("fast_round_gap_wave1_giant", false, false, false),
    /** AA RIP reworked R61-R100 + Abyssal Overtime R106-R135 (Herobrine & Overclock). On in Enhanced+, off in Official (toggleable). */
    RIP_EXTENDED_ROUNDS("rip_extended_rounds", false, true,
            MapDifficultyRules.MapKind.ALIEN_ARCARDIUM),
    /**
     * <b>REMAKE-ONLY</b> Prison option: the Black Hole Gun's explosion awards
     * {@link io.github.zombiesaa.core.content.BlackHoleRules#REMAKE_HIT_GOLD_PER_TARGET}
     * gold per affected enemy. The original weapon has no hit gold; Official
     * therefore keeps it off and Enhanced turns this optional convenience on.
     */
    BLACK_HOLE_HIT_GOLD("black_hole_hit_gold", false, true,
            MapDifficultyRules.MapKind.PRISON),
    /**
     * <b>REMAKE-ONLY</b> Prison option: keep the older straight-line Black Hole
     * projectile (no gravity or drag, constant speed) instead of the
     * official-style ballistic approximation. It is independent from
     * {@link #BLACK_HOLE_HIT_GOLD}.
     */
    BLACK_HOLE_STRAIGHT_TRAJECTORY("black_hole_straight_trajectory", false, true,
            MapDifficultyRules.MapKind.PRISON),
    /**
     * <b>REMAKE-ONLY</b> Alien Arcadium option: Enhanced applies a uniform
     * ±0.3 s jitter to every Space Blaster / Mini Space Blaster shot timer
     * (the first shot after spawn and each subsequent shot). Official keeps
     * the original fixed 4.5 s / 1.5 s timers with no jitter.
     */
    SPACE_BLASTER_TIMER_JITTER("space_blaster_timer_jitter", false, true,
            MapDifficultyRules.MapKind.ALIEN_ARCARDIUM),
    /**
     * <b>REMAKE-ONLY / Enhanced+ only</b>: add Ice Bind to every map's Lucky
     * Chest pool while enabled. Off in Official and
     * Enhanced, on by default in Enhanced+.
     */
    SKILL_ICE_BIND("skill_ice_bind", false, false, true),
    /**
     * <b>REMAKE-ONLY / Enhanced+ only</b>: add Magic Armor to every map's
     * Lucky Chest pool while enabled. Off in Official and
     * Enhanced, on by default in Enhanced+.
     */
    SKILL_MAGIC_ARMOR("skill_magic_armor", false, false, true),
    /**
     * <b>REMAKE-ONLY / Enhanced+ only</b>: add Meteor Strike to every map's
     * Lucky Chest pool while enabled. Off in Official and
     * Enhanced, on by default in Enhanced+.
     */
    SKILL_METEOR("skill_meteor", false, false, true),
    /**
     * <b>REMAKE-ONLY / Enhanced+ only</b>: Magic Armor's later Protection IV
     * cooldown tier. When on, a participant wearing a full Protection IV armor
     * set is charged 30 s instead of the diamond-chestplate 40 s tier. The
     * current armor shop does not yet sell that set, so this option is ready
     * for the later armor tier rather than changing today's shop ladder.
     */
    MAGIC_ARMOR_PROTECTION_IV_TIER("magic_armor_protection_iv_tier", false, false, true);

    private final String id;
    private final boolean officialValue;
    private final boolean enhancedValue;
    private final boolean enhancedPlusValue;
    private final List<MapDifficultyRules.MapKind> maps;

    GameplayOption(final String id, final boolean officialValue, final boolean enhancedValue,
                   final MapDifficultyRules.MapKind... maps) {
        this(id, officialValue, enhancedValue, enhancedValue, maps);
    }

    GameplayOption(final String id, final boolean officialValue, final boolean enhancedValue,
                   final boolean enhancedPlusValue,
                   final MapDifficultyRules.MapKind... maps) {
        this.id = id;
        this.officialValue = officialValue;
        this.enhancedValue = enhancedValue;
        this.enhancedPlusValue = enhancedPlusValue;
        this.maps = List.copyOf(Arrays.asList(maps));
    }

    public String getId() {
        return id;
    }

    public boolean officialValue() {
        return officialValue;
    }

    public boolean enhancedValue() {
        return enhancedValue;
    }

    public boolean enhancedPlusValue() {
        return enhancedPlusValue;
    }

    public boolean valueIn(final GameplayPreset preset) {
        if (preset == null) {
            return officialValue;
        }
        return switch (preset) {
            case OFFICIAL -> officialValue;
            case ENHANCED -> enhancedValue;
            case ENHANCED_PLUS -> enhancedPlusValue;
        };
    }

    /** Exactly one settings-menu category for this option. */
    public GameplayOptionCategory category() {
        return switch (this) {
            case REPEAT_ROUND_POWER_UPS, BONUS_GOLD_DOUBLE_GOLD_PAIR,
                    LUCKY_CHEST_RNG_CORRECTION, ENHANCED_CRIT_DAMAGE, CRIT_ARMOR_BYPASS,
                    LUCKY_CHEST_USES_HINT, LUCKY_CHEST_SNEAK_DISCARD,
                    SIDEBAR_COMPANION_TIER_HIGHLIGHT,
                    EARLY_WAVE_ADVANCE, FAST_ROUND_GAP,
                    FAST_ROUND_GAP_WAVE1_GIANT,
                    RIP_EXTENDED_ROUNDS -> GameplayOptionCategory.GAMEPLAY;
            case ENHANCED_SWORD_BLOCK, ZAPPER_REPEAT_HITS, SHOTGUN_AUTO_AIM,
                    ZAPPER_AUTO_AIM, BLACK_HOLE_HIT_GOLD, BLACK_HOLE_STRAIGHT_TRAJECTORY,
                    SPACE_BLASTER_TIMER_JITTER -> GameplayOptionCategory.WEAPON;
            case ULTIMATE_PERK -> GameplayOptionCategory.PERK;
            case SKILL_ICE_BIND, SKILL_MAGIC_ARMOR, SKILL_METEOR,
                    MAGIC_ARMOR_PROTECTION_IV_TIER -> GameplayOptionCategory.SKILL;
        };
    }

    /** Whether this option belongs to the settings shown for {@code mapId}. */
    public boolean appliesTo(final String mapId) {
        return maps.isEmpty() || maps.contains(MapDifficultyRules.kindOf(mapId));
    }

    /** Map-applicable options in declaration/menu order. */
    public static List<GameplayOption> forMap(final String mapId) {
        return Arrays.stream(values()).filter(option -> option.appliesTo(mapId)).toList();
    }

    /** Map-applicable options of one category, in declaration/menu order. */
    public static List<GameplayOption> forMapAndCategory(final String mapId,
                                                         final GameplayOptionCategory category) {
        return Arrays.stream(values())
                .filter(option -> option.category() == category)
                .filter(option -> option.appliesTo(mapId))
                .toList();
    }

    public static GameplayOption byId(final String raw) {
        if (raw == null) {
            return null;
        }
        final String normalized = raw.trim().toLowerCase(java.util.Locale.ROOT);
        for (final GameplayOption option : values()) {
            if (option.id.equals(normalized)) {
                return option;
            }
        }
        return null;
    }
}
