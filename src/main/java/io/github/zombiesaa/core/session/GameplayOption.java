package io.github.zombiesaa.core.session;

import java.util.Arrays;
import java.util.List;

/**
 * The independently configurable gameplay rules shown in the preparation-phase
 * settings menu. Each option carries the value used by the two presets; a
 * manual change may diverge from both and makes the session "custom".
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
    REPEAT_ROUND_POWER_UPS("repeat_round_power_ups", false, true),
    /** Off in both presets; restores the legacy 25-degree Zapper auto-lock. */
    ZAPPER_AUTO_AIM("zapper_auto_aim", false, false),
    /** Enhanced enables the custom ULTIMATE PERK purchase and its damage bonus. */
    ULTIMATE_PERK("ultimate_perk", false, true),
    /** Enhanced uses 2.0x critical damage; Official uses the official 1.5x. */
    ENHANCED_CRIT_DAMAGE("enhanced_crit_damage", false, true),
    /** On in both presets; when off, crits keep their multiplier but take armor normally. */
    CRIT_ARMOR_BYPASS("crit_armor_bypass", true, true),
    /**
     * Enhanced-only helper-mod convenience: append the remaining draws of a
     * finite Lucky Chest to the claim message. Official (including AA's
     * unlimited chest) never shows any remaining/attempts hint.
     */
    LUCKY_CHEST_USES_HINT("lucky_chest_uses_hint", false, true),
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
            MapDifficultyRules.MapKind.ALIEN_ARCARDIUM);

    private final String id;
    private final boolean officialValue;
    private final boolean enhancedValue;
    private final List<MapDifficultyRules.MapKind> maps;

    GameplayOption(final String id, final boolean officialValue, final boolean enhancedValue,
                   final MapDifficultyRules.MapKind... maps) {
        this.id = id;
        this.officialValue = officialValue;
        this.enhancedValue = enhancedValue;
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

    public boolean valueIn(final GameplayPreset preset) {
        return preset == GameplayPreset.ENHANCED ? enhancedValue : officialValue;
    }

    /** Whether this option belongs to the settings shown for {@code mapId}. */
    public boolean appliesTo(final String mapId) {
        return maps.isEmpty() || maps.contains(MapDifficultyRules.kindOf(mapId));
    }

    /** Map-applicable options in declaration/menu order. */
    public static List<GameplayOption> forMap(final String mapId) {
        return Arrays.stream(values()).filter(option -> option.appliesTo(mapId)).toList();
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
