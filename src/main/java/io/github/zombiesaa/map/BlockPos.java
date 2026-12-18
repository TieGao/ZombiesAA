package io.github.zombiesaa.map;

/** Immutable integer block coordinate. Pure value type (no Bukkit dependency). */
public record BlockPos(int x, int y, int z) {
    public double centerX() {
        return x + 0.5;
    }

    public double centerY() {
        return y;
    }

    public double centerZ() {
        return z + 0.5;
    }
}
