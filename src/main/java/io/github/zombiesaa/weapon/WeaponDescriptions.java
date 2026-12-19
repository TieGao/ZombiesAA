package io.github.zombiesaa.weapon;

import java.util.List;
import java.util.Objects;

/**
 * In-game flavor description (item tooltip lore) for every weapon family.
 * Pure: no Bukkit types, so the catalog can be unit-tested without a server.
 *
 * <p>Text provenance is {@code 02_数值表/武器描述文本原文.md}: the 2017 game
 * text is used where it exists (Pistol short 26.2 form, Shotgun, Rifle,
 * Flamethrower); the remaining families use the NamuWiki English flavor text,
 * which the source table marks as a paraphrase. Ultimate-only wording
 * (Pistol "2 bullets at once") applies to the ultimate form; the other
 * upgraded tiers keep their family description.</p>
 */
public final class WeaponDescriptions {
    private WeaponDescriptions() {
    }

    /** Flavor line(s) for {@code type}; never empty. */
    public static List<String> forType(final WeaponType type) {
        Objects.requireNonNull(type, "type");
        return switch (type.getFamily()) {
            case KNIFE -> List.of(
                    "This is your default melee weapon. It is not recommended for general use.");
            case PISTOL -> type == WeaponType.PISTOL_ULTIMATE
                    ? List.of("This is your starter gun. Fires 2 bullets at once.")
                    : List.of("This is your starter gun. You're gonna want to upgrade this at some point.");
            case RIFLE -> List.of("Shoots at a faster rate than the Pistol.");
            case SHOTGUN -> List.of("Shoots a barrage of bullets. Good for close range combat.");
            case FLAMETHROWER -> List.of("Sprays fire on enemies. Less effective on fire zombies.");
            case GOLD_DIGGER -> List.of("This gun pursues gold. You can reinforce it multiple times!");
            case PUNCHER -> List.of(
                    "Deals damage to enemies in a small radius and knocks them back when not on cooldown.");
            case ZAPPER -> List.of("When fired at an enemy, nearby enemies are electrified.");
            case RAINBOW_RIFLE -> List.of("Fires several colors.");
            case DOUBLE_BARREL_SHOTGUN -> List.of(
                    "Fires twice in quick succession, dealing heavy damage at close range.");
        };
    }
}
