package io.github.zombiesaa.zombie;

/**
 * Pure (no-Bukkit) geometry / safety rules for the AA cube mobs (Slime Blob,
 * Magma Blob, Mega Blob, Mega Magma), introduced for the 2026-12-19 18:21–18:31
 * live bugs:
 *
 * <ul>
 *   <li><b>Growth suffocation.</b> A small blob grows size 1→2→4 every 5 s;
 *   {@code setSize} enlarges its bounding box instantly. If it is standing in a
 *   confined window corner it suffocates ("Slime Blob suffocated in a wall").
 *   Before growing, the runtime checks that the next size's block footprint is
 *   entirely passable with a solid floor (see {@link #hasRoom}); if not, it
 *   delays growth (with a bounded retry budget) instead of growing into a wall.</li>
 *   <li><b>Void fall.</b> One blob fell out of the map to y=-27 and soft-locked
 *   the round at ZOMBIES_LEFT=1. {@link #isFallen} gives the height threshold
 *   below which a tracked zombie is considered lost and is recycled through the
 *   normal death accounting.</li>
 * </ul>
 *
 * <p>All values are simple approximations of the vanilla cube hitbox
 * ({@code edge = ceil(0.51 × (Size + 1))}) — a compact 1-block-granularity
 * check is enough to stop the reported suffocation without over-constraining
 * arena spawns.</p>
 */
public final class CubeSpawnSafety {
    /** Vanilla cube hitbox: width/height = 0.51 × (NBT Size + 1). */
    public static final double HITBOX_PER_SIZE = 0.51;

    /**
     * Arena floor is at y≈71 (AA map). A tracked zombie below this Y has fallen
     * out of the playable area; the reported escapee was at y=-27. This is well
     * below any legitimate walkable surface of the map.
     */
    public static final double DEFAULT_SAFE_MIN_Y = 50.0;

    /** How many blocks upward a growing/spawning cube may be relocated to find room. */
    public static final int MAX_RELOCATE_UP_BLOCKS = 8;

    /** After this many failed growth space checks the zombie stops trying to grow. */
    public static final int MAX_GROW_RETRIES = 20;

    /** Delay between two growth space re-checks while blocked. */
    public static final long GROW_RETRY_MILLIS = 1500L;

    private CubeSpawnSafety() {
    }

    /**
     * Number of blocks along one horizontal axis and vertically that a cube of
     * {@code size} needs: {@code ceil(0.51 × (size + 1))}. Size 1→2, 2→2, 4→3,
     * 8→5, 23→13.
     */
    public static int edgeBlocks(final int size) {
        final int s = Math.max(0, size);
        return Math.max(1, (int) Math.ceil(HITBOX_PER_SIZE * (s + 1)));
    }

    /** Number of blocks on each side of the centre column: {@code edgeBlocks / 2}. */
    public static int halfWidthBlocks(final int size) {
        return edgeBlocks(size) / 2;
    }

    /** Number of vertical block layers the hitbox occupies (same as {@link #edgeBlocks}). */
    public static int heightBlocks(final int size) {
        return edgeBlocks(size);
    }

    /** Number of cells in a {@code edge × height × edge} occupancy grid. */
    public static int cellCount(final int edge, final int height) {
        return edge * height * edge;
    }

    /** Flat index (dx, dz, dy) into the {@code edge × height × edge} grid. */
    public static int index(final int dx, final int dz, final int dy, final int edge) {
        return (dy * edge + dz) * edge + dx;
    }

    /**
     * True when every cell of the {@code edge × height × edge} occupancy grid is
     * passable (air / non-solid). {@code passable} is indexed with
     * {@link #index(int, int, int, int)}; a null or too-short array is "no room".
     */
    public static boolean hasRoom(final boolean[] passable, final int edge, final int height) {
        if (passable == null) {
            return false;
        }
        final int need = cellCount(edge, height);
        if (passable.length < need) {
            return false;
        }
        for (int i = 0; i < need; i++) {
            if (!passable[i]) {
                return false;
            }
        }
        return true;
    }

    /** True when {@code y} is below the safe arena floor (the zombie has fallen out). */
    public static boolean isFallen(final double y, final double safeMinY) {
        return y < safeMinY;
    }

    /** True while a blocked growth still has retries left. */
    public static boolean withinGrowRetryBudget(final int attempts) {
        return attempts < MAX_GROW_RETRIES;
    }
}
