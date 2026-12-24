package io.github.zombiesaa.core.content;

/**
 * AA Lucky Chest skill-slot items (hotbar slot 5 / inventory index 4). Heal
 * restores 8 hearts to the user and 4 hearts to nearby players on a 30s
 * cooldown; Lightning Rod damages zombies in front on a 20s cooldown. Values
 * are the community-sourced AA figures (evidence grade E); radius/angle are
 * remake approximations documented in the M4 implementation note.
 */
public enum SkillType {
    HEAL("heal", "Heal", 30_000L),
    LIGHTNING_ROD("lightning_rod", "Lightning Rod", 20_000L);

    private final String id;
    private final String displayName;
    private final long cooldownMillis;

    SkillType(final String id, final String displayName, final long cooldownMillis) {
        this.id = id;
        this.displayName = displayName;
        this.cooldownMillis = cooldownMillis;
    }

    public String getId() {
        return id;
    }

    public String getDisplayName() {
        return displayName;
    }

    public long getCooldownMillis() {
        return cooldownMillis;
    }

    public static SkillType byId(final String id) {
        if (id == null) {
            return null;
        }
        for (final SkillType skill : values()) {
            if (skill.id.equals(id)) {
                return skill;
            }
        }
        return null;
    }
}
