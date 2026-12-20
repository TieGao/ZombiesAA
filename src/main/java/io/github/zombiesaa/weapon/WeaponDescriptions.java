package io.github.zombiesaa.weapon;

import java.util.List;
import java.util.ArrayList;
import java.util.Locale;
import java.util.Objects;

/**
 * In-game flavor description (item tooltip lore) for every weapon family.
 * Pure: no Bukkit types, so the catalog can be unit-tested without a server.
 *
 * <p>Text provenance is the A-level 2026-12-20 client capture
 * ({@code 06_资料来源/2026-12-20_三份抓包数据整理归类.md} §1.2): every
 * captured gun row is verbatim. Knife and Puncher have no capture and keep
 * their previous descriptions (the captured Practice Gun is not part of this
 * 27-form catalog). Ultimate-only wording (Pistol "2 bullets at once") applies
 * to the ultimate form; the other upgraded tiers keep their family
 * description.</p>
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
            case RIFLE -> List.of("Shoots with a high rate of fire.");
            case SHOTGUN -> List.of("Shoots a barrage of bullets. Good for close range combat.");
            case FLAMETHROWER -> List.of("Sprays fire on enemies. Less effective on fire zombies.");
            case GOLD_DIGGER -> List.of("This gun craves Gold. Can be upgraded many times!");
            case PUNCHER -> List.of(
                    "Deals damage to enemies in a small radius and knocks them back when not on cooldown.");
            case ZAPPER -> List.of("When you shoot an enemy, nearby enemies are electrified.");
            case RAINBOW_RIFLE -> List.of("Shoots a burst of color.");
            case DOUBLE_BARREL_SHOTGUN -> List.of(
                    "Shoots two blasts in quick succession, dealing heavy damage close range.");
        };
    }

    /**
     * Tooltip stat block, matching the 2026-12-20 client capture format
     * ({@code ▪ Damage: 6.0 HP / ▪ Ammo / ▪ Clip Ammo / ▪ Fire Rate / ▪ Reload},
     * plus {@code ▪ Bullets Per Burst} for the Rainbow Rifle).
     * Melee (Knife/Puncher) has unlimited ammo, so it only shows damage and
     * swing rate. Values come from {@link WeaponType}; shotguns show the
     * per-pellet damage, like the original.
     */
    public static List<String> statLines(final WeaponType type) {
        Objects.requireNonNull(type, "type");
        final List<String> lines = new ArrayList<>(6);
        lines.add("▪ Damage: " + String.format(Locale.ROOT, "%.1f", type.getDamage()) + " HP");
        if (!type.isInfiniteAmmo()) {
            lines.add("▪ Ammo: " + type.getReserveAmmo());
            lines.add("▪ Clip Ammo: " + type.getMagazineSize());
        }
        lines.add("▪ Fire Rate: " + seconds(type.getFireIntervalMillis(), true) + "s");
        if (type.getReloadMillis() > 0L) {
            lines.add("▪ Reload: " + seconds(type.getReloadMillis(), false) + "s");
        }
        // 2026-12-20 Rainbow tooltip: a sixth line after Reload. The base form
        // is 3; upgraded forms report their real 4-pellet burst.
        if (type.getFamily() == WeaponFamily.RAINBOW_RIFLE) {
            lines.add("▪ Bullets Per Burst: " + type.getPellets());
        }
        return List.copyOf(lines);
    }

    /** Control hints below the stat block (left reload / right shoot, left attack for melee). */
    public static List<String> controlLines(final WeaponType type) {
        Objects.requireNonNull(type, "type");
        return type.isMelee()
                ? List.of("LEFT-CLICK to attack.")
                : List.of("LEFT-CLICK to reload.", "RIGHT-CLICK to shoot.");
    }

    /**
     * Formats milliseconds as seconds. Fire rate always keeps two decimals
     * ({@code 0.50s}, {@code 0.20s}, {@code 1.40s}) to match the original 26.2
     * client capture and the user's 2026-12-20 Rifle/Shotgun screenshots, where
     * every Fire Rate value has two decimals even above one second; reload
     * keeps one decimal ({@code 1.5s}).
     */
    private static String seconds(final long millis, final boolean twoDecimals) {
        final double value = millis / 1000.0;
        return String.format(Locale.ROOT, twoDecimals ? "%.2f" : "%.1f", value);
    }
}
