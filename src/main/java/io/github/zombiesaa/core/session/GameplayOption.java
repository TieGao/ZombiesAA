package io.github.zombiesaa.core.session;

/**
 * The independently configurable gameplay rules shown in the preparation-phase
 * settings menu. Each option carries the value used by the two presets; a
 * manual change may diverge from both and makes the session "custom".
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
    LUCKY_CHEST_USES_HINT("lucky_chest_uses_hint", false, true);

    private final String id;
    private final boolean officialValue;
    private final boolean enhancedValue;

    GameplayOption(final String id, final boolean officialValue, final boolean enhancedValue) {
        this.id = id;
        this.officialValue = officialValue;
        this.enhancedValue = enhancedValue;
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
