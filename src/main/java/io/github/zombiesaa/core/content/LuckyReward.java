package io.github.zombiesaa.core.content;
import io.github.zombiesaa.core.content.SkillType;

import io.github.zombiesaa.core.content.WeaponType;
import io.github.zombiesaa.core.content.WeaponFamily;

/**
 * One token in the map's {@code lucky-chest-pool}. Supported syntax:
 * {@code weapon:<WeaponType id>} and {@code skill:<SkillType id>}. Unknown or
 * malformed tokens are rejected while loading the map.
 */
public record LuckyReward(Kind kind, String id) {
    public enum Kind {
        WEAPON,
        SKILL
    }

    public LuckyReward {
        if (kind == null || id == null || id.isBlank()) {
            throw new IllegalArgumentException("lucky reward needs a kind and id");
        }
    }

    public static LuckyReward parse(final String token) {
        if (token == null) {
            throw new IllegalArgumentException("lucky-chest-pool contains null");
        }
        final String trimmed = token.trim();
        final int colon = trimmed.indexOf(':');
        if (colon <= 0 || colon == trimmed.length() - 1) {
            throw new IllegalArgumentException("lucky reward must be 'weapon:<id>' or 'skill:<id>': " + token);
        }
        final String prefix = trimmed.substring(0, colon).toLowerCase();
        final String id = trimmed.substring(colon + 1).trim();
        return switch (prefix) {
            case "weapon" -> {
                final WeaponType type = WeaponType.byId(id);
                // AA's Lucky Chest pool includes the melee Puncher family in
                // addition to firearms; Knife stays excluded.
                final boolean eligible = type != null
                        && (type.isFirearm() || type.getFamily() == WeaponFamily.PUNCHER);
                if (!eligible) {
                    throw new IllegalArgumentException("unknown/non-firearm weapon in lucky pool: " + token);
                }
                yield new LuckyReward(Kind.WEAPON, id);
            }
            case "skill" -> {
                if (SkillType.byId(id) == null) {
                    throw new IllegalArgumentException("unknown skill in lucky pool: " + token);
                }
                yield new LuckyReward(Kind.SKILL, id);
            }
            default -> throw new IllegalArgumentException("unknown lucky reward prefix: " + token);
        };
    }

    public String token() {
        return (kind == Kind.WEAPON ? "weapon:" : "skill:") + id;
    }
}
