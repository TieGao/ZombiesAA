package io.github.zombiesaa.map;

/**
 * A double-precision Bukkit-style location (feet position + view angles).
 * Coordinates remain pure data here so the map config can be unit-tested
 * without a running server.
 */
public record SpawnPos(double x, double y, double z, float yaw, float pitch) {
}
