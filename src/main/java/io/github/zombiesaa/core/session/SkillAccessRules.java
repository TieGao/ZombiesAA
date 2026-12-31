package io.github.zombiesaa.core.session;

import io.github.zombiesaa.core.content.SkillType;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

/**
 * Maps the new skills to their per-session switches and augments each map's
 * configured Lucky Chest pool only while the corresponding switch is enabled.
 * This gate deliberately controls the lucky pool only: a skill item obtained
 * directly through the debug panel remains usable even when its switch is off.
 * Heal / Lightning Rod keep their original map-configured pool membership.
 */
public final class SkillAccessRules {
    private SkillAccessRules() {
    }

    /** The switch that unlocks {@code skill}; {@code null} for the original AA skills. */
    public static GameplayOption optionFor(final SkillType skill) {
        if (skill == null) {
            return null;
        }
        return switch (skill) {
            case HEAL, LIGHTNING_ROD -> null;
            case ICE_BIND -> GameplayOption.SKILL_ICE_BIND;
            case MAGIC_ARMOR -> GameplayOption.SKILL_MAGIC_ARMOR;
            case METEOR -> GameplayOption.SKILL_METEOR;
            // Yuanliu / World skills Z1-Z5, Z7-Z9 are currently reachable
            // through /zgui and the debug skill command; their Lucky Chest pool
            // integration is still a design-document open item, so they have no
            // per-session switch.
            case CRUSHING_LEAP, ARROW_BARRAGE, MYRIAD_BEAM, TWIN_HUNT,
                    LINGERING_ECHO, PRIMORDIAL_SWORD_SURGE, RUINOUS_BLADE -> null;
        };
    }

    /** Whether a new-skill lucky-pool token may be added for this map/snapshot. */
    public static boolean isLuckyPoolEligible(final GameplayOptions options, final String mapId,
                                              final SkillType skill) {
        if (options == null || skill == null) {
            return false;
        }
        final GameplayOption option = optionFor(skill);
        return option == null || (option.appliesTo(mapId) && options.isEnabled(option));
    }

    /**
     * Returns the configured pool plus every enabled new-skill token that is
     * not already present. Ordering is preserved so existing map pools and
     * roll displays stay stable.
     */
    public static List<String> augmentLuckyPool(final GameplayOptions options, final String mapId,
                                                final List<String> configuredPool) {
        final Set<String> result = new LinkedHashSet<>();
        if (configuredPool != null) {
            result.addAll(configuredPool);
        }
        for (final SkillType skill : SkillType.values()) {
            if (optionFor(skill) != null && isLuckyPoolEligible(options, mapId, skill)) {
                result.add("skill:" + skill.getId());
            }
        }
        return new ArrayList<>(result);
    }
}
