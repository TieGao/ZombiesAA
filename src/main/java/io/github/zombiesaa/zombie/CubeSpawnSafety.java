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

    /**
     * How many blocks upward a spawning cube may be relocated to find room.
     * 2026-12-20 11:0x: this used to be 8, which let a blocked window column
     * walk straight up through the Park Entrance roof and drop the slime on
     * the roof ("仍然会出现史莱姆刷在房顶上的问题"). Interior window spawns are
     * now capped at {@link #MAX_RELOCATE_UP_BLOCKS_INTERIOR}.
     */
    public static final int MAX_RELOCATE_UP_BLOCKS = 2;

    /** Upward relocation budget for an interior (window) spawn: at most 2 blocks. */
    public static final int MAX_RELOCATE_UP_BLOCKS_INTERIOR = 2;

    /**
     * How many blocks above a spawn footprint's top are scanned for a solid
     * ceiling. An interior spawn must find at least one solid block in that
     * band; an open-sky column (a roof or the outdoors) is rejected.
     */
    public static final int CEILING_SCAN_BLOCKS = 6;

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

    /**
     * Whether {@code candidateFeetY} is inside the allowed interior band around
     * the spawn point's own floor: at most one block down and at most
     * {@link #MAX_RELOCATE_UP_BLOCKS_INTERIOR} blocks up. This is what stops a
     * blocked window column from climbing onto the roof.
     */
    public static boolean withinInteriorBand(final int originFeetY, final int candidateFeetY) {
        return candidateFeetY >= originFeetY - 1
                && candidateFeetY <= originFeetY + MAX_RELOCATE_UP_BLOCKS_INTERIOR;
    }

    /**
     * 2026-12-20 16:0x: tallest collision box (in blocks) that still counts as a
     * flat floor decoration a cube may occupy when spawning / growing (carpet
     * 0.0625, pressure plate 0.0625, button 0.125, snow layer 1 0.125). Slabs
     * (0.5), stairs, fences (1.5) and full walls are above it and still block
     * the footprint. The AA plaza's original map has light_gray_carpet ring
     * decorations inside the Mega kings' 13x13x13 centre footprint; without
     * this tolerance {@code Block.isPassable()} (empty collision shape only)
     * rejects the whole centre and the kings fall back to the street.
     */
    public static final double FLAT_DECORATION_MAX_HEIGHT = 0.2;

    /**
     * Whether a non-passable block whose collision boxes are all at most
     * {@code maxCollisionHeight} blocks tall counts as a flat floor decoration
     * for the cube footprint checks ({@link #hasRoom(boolean[], int, int)}).
     */
    public static boolean isFlatDecoration(final double maxCollisionHeight) {
        return maxCollisionHeight <= FLAT_DECORATION_MAX_HEIGHT;
    }

    /**
     * True when at least one layer of {@code solidAbove} is solid — i.e. the
     * column has a ceiling and is indoors. A null or empty array (nothing
     * scanned, or open sky) is {@code false}.
     */
    public static boolean hasCeiling(final boolean[] solidAbove) {
        if (solidAbove == null) {
            return false;
        }
        for (final boolean solid : solidAbove) {
            if (solid) {
                return true;
            }
        }
        return false;
    }

    /** True while a blocked growth still has retries left. */
    public static boolean withinGrowRetryBudget(final int attempts) {
        return attempts < MAX_GROW_RETRIES;
    }
}
