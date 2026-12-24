package io.github.zombiesaa.map;

import io.github.zombiesaa.core.session.TextNames;

import java.util.List;

/**
 * Alien Arcadium's four-room star topology, used for the sidebar's area line
 * ("副行显示区域"): Park Entrance is the hub; Bumper Cars / Ferris Wheel /
 * Roller Coaster are the three 1500 G side rooms.
 *
 * <p>Boxes are block-coordinate interior bounds from
 * {@code docs/AA点位补证_M1b.md} §3 (windows 5/2/2/2 confirmed the partition).
 * Side rooms are listed first with their door-side wall excluded, so the
 * overlap with Park Entrance near each door resolves to Park Entrance until
 * the player is actually inside the side room. Anything outside the four
 * interiors falls back to the nearest room centre.</p>
 */
public final class AARegions {
    public static final String PARK_ENTRANCE = "Park Entrance";
    public static final String BUMPER_CARS = "Bumper Cars";
    public static final String FERRIS_WHEEL = "Ferris Wheel";
    public static final String ROLLER_COASTER = "Roller Coaster";

    private record Room(String name, int minX, int maxX, int minZ, int maxZ) {
        boolean contains(final int blockX, final int blockZ) {
            return blockX >= minX && blockX <= maxX && blockZ >= minZ && blockZ <= maxZ;
        }

        double centerX() {
            return (minX + maxX + 1) / 2.0;
        }

        double centerZ() {
            return (minZ + maxZ + 1) / 2.0;
        }
    }

    private static final List<Room> ROOMS = List.of(
            new Room(BUMPER_CARS, 15, 28, -9, 7),
            new Room(FERRIS_WHEEL, 15, 22, 16, 39),
            new Room(ROLLER_COASTER, -24, -15, 20, 34),
            new Room(PARK_ENTRANCE, -14, 14, -15, 28));

    private AARegions() {
    }

    /** Display name of the room containing {@code (x, z)}; Park Entrance as the fallback. */
    public static String areaAt(final double x, final double z) {
        final int blockX = (int) Math.floor(x);
        final int blockZ = (int) Math.floor(z);
        Room nearest = null;
        double nearestDistance = Double.MAX_VALUE;
        for (final Room room : ROOMS) {
            if (room.contains(blockX, blockZ)) {
                return room.name();
            }
            final double dx = x - room.centerX();
            final double dz = z - room.centerZ();
            final double distance = dx * dx + dz * dz;
            if (distance < nearestDistance) {
                nearestDistance = distance;
                nearest = room;
            }
        }
        return nearest == null ? PARK_ENTRANCE : nearest.name();
    }

    /** task-49: area name in the requested language ({@code Park Entrance} / {@code 公园入口}). */
    public static String areaAt(final double x, final double z, final String lang) {
        return TextNames.area(areaAt(x, z), lang);
    }

    /** The four room names (Park Entrance first, then the three paid side rooms). */
    public static List<String> names() {
        return List.of(PARK_ENTRANCE, BUMPER_CARS, FERRIS_WHEEL, ROLLER_COASTER);
    }

    /** task-49: the four room names in the requested language, in the same order as {@link #names()}. */
    public static List<String> names(final String lang) {
        return names().stream().map(name -> TextNames.area(name, lang)).toList();
    }
}
