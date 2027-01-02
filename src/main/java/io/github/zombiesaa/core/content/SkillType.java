package io.github.zombiesaa.core.content;

/**
 * Lucky Chest skill-slot items (hotbar slot 5 / inventory index 4). Heal and
 * Lightning Rod are the original AA skills; Ice Bind, Magic Armor and Meteor
 * are Enhanced+ remake-only skills gated by
 * {@link io.github.zombiesaa.core.session.SkillAccessRules}. Magic Armor's
 * effective cooldown is computed from the caster's armor tier at cast time,
 * so its enum value is the 100-second default (none / Leather).
 *
 * <p>Crushing Leap is the first Yuanliu tank-lane skill (Z1). It is appended
 * after the original five enum values to keep their ordinals/ids stable.</p>
 */
public enum SkillType {
    HEAL("heal", "Heal", 30_000L),
    LIGHTNING_ROD("lightning_rod", "Lightning Rod", 20_000L),
    ICE_BIND("ice_bind", "Ice Bind", 40_000L),
    MAGIC_ARMOR("magic_armor", "Magic Armor", 100_000L),
    METEOR("meteor", "Meteor Strike", 45_000L),
    /** Z1 tank-lane Yuanliu ultimate: leap to a landing point and smash. */
    CRUSHING_LEAP("crushing_leap", "Crushing Leap", 25_000L),
    /** Z4 archer-lane Yuanliu ultimate: leap and fire 8 arrow effects into the aimed 150° sector. */
    ARROW_BARRAGE("arrow_barrage", "Arrow Barrage", 25_000L),
    /** Z3 mage-lane Yuanliu ultimate: 150-degree / 6-block sector AOE with laser links. */
    MYRIAD_BEAM("myriad_beam", "Myriad Beam", 30_000L),
    /** Z2 assassin-lane Yuanliu ultimate: Twin Hunt dash. */
    TWIN_HUNT("twin_hunt", "Twin Hunt", 20_000L),
    /** Z5 support-lane Yuanliu ultimate: Lingering Echo sound waves. */
    LINGERING_ECHO("lingering_echo", "Lingering Echo", 25_000L),
    /** Z7 World Yuanliu ultimate: Primordial Sword Surge. */
    PRIMORDIAL_SWORD_SURGE("primordial_sword_surge", "Primordial Sword Surge", 45_000L),
    /** Z9 World Kai charge skill: Ruinous Blade (3 Ruinous Edge stacks; 1s cast guard only). */
    RUINOUS_BLADE("ruinous_blade", "Ruinous Blade", 1_000L);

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
