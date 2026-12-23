package io.github.zombiesaa.core.map;

import java.util.Locale;

/**
 * One named rectangular area of a map in integer block coordinates
 * ({@code minX..maxX}, {@code minZ..maxZ}, both ends inclusive). Pure JDK data.
 *
 * <p>The AA four-room entries in {@code maps/aa.yml} reproduce the legacy
 * {@code io.github.zombiesaa.map.AARegions} data exactly:</p>
 * <ul>
 *   <li>{@code bumper_cars}: 15..28 / -9..7, "Bumper Cars" / "碰碰车"</li>
 *   <li>{@code ferris_wheel}: 15..22 / 16..39, "Ferris Wheel" / "摩天轮"</li>
 *   <li>{@code roller_coaster}: -24..-15 / 20..34, "Roller Coaster" / "过山车"</li>
 *   <li>{@code park_entrance}: -14..14 / -15..28, "Park Entrance" / "公园入口"</li>
 * </ul>
 *
 * <p>Centres use the same asymmetry as the legacy room record:
 * {@code (min + max + 1) / 2.0}. {@link #displayName(String)} uses the same
 * Chinese-language test as the legacy i18n helpers ({@code zh}, {@code zh_*},
 * {@code zh-*}) without importing them, so this class stays JDK-only.</p>
 */
public record AreaDefinition(String id, String name, String nameZh,
                             int minX, int maxX, int minZ, int maxZ) {

    public AreaDefinition {
        if (id == null || id.isBlank()) {
            throw new IllegalArgumentException("area id must not be blank");
        }
        id = id.trim();
        if (name == null || name.isBlank()) {
            name = id;
        } else {
            name = name.trim();
        }
        if (nameZh == null || nameZh.isBlank()) {
            nameZh = name;
        } else {
            nameZh = nameZh.trim();
        }
        if (minX > maxX) {
            throw new IllegalArgumentException("area '" + id + "' has min-x " + minX + " > max-x " + maxX);
        }
        if (minZ > maxZ) {
            throw new IllegalArgumentException("area '" + id + "' has min-z " + minZ + " > max-z " + maxZ);
        }
    }

    /** Inclusive compare on floor(blockX/blockZ) coordinates. */
    public boolean contains(final int blockX, final int blockZ) {
        return blockX >= minX && blockX <= maxX && blockZ >= minZ && blockZ <= maxZ;
    }

    /** Inclusive compare for a world position; floors both axes first. */
    public boolean contains(final double x, final double z) {
        return contains((int) Math.floor(x), (int) Math.floor(z));
    }

    /** X of the legacy room centre: {@code (minX + maxX + 1) / 2.0}. */
    public double centerX() {
        return (minX + maxX + 1) / 2.0;
    }

    /** Z of the legacy room centre: {@code (minZ + maxZ + 1) / 2.0}. */
    public double centerZ() {
        return (minZ + maxZ + 1) / 2.0;
    }

    /**
     * Player-visible name: Chinese ({@code zh}, {@code zh_CN}, {@code zh-TW}, ...)
     * selects {@link #nameZh}; every other value (including null) selects
     * {@link #name}. Identical rule to the plugin's i18n helpers.
     */
    public String displayName(final String lang) {
        return isChinese(lang) ? nameZh : name;
    }

    private static boolean isChinese(final String langOrTag) {
        if (langOrTag == null) {
            return false;
        }
        final String lower = langOrTag.trim().toLowerCase(Locale.ROOT);
        return "zh".equals(lower) || lower.startsWith("zh_") || lower.startsWith("zh-");
    }
}
