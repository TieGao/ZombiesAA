package io.github.zombiesaa.zombie;

import java.util.ArrayList;
import java.util.List;

/**
 * Pure geometry/density rules for the task-39 UFO visuals (R10+).
 *
 * <p>Only values already supplied by the task docs are encoded here:
 * <ul>
 *   <li>UFO centre (0,103,12), bottom beam starts at y=104 (HANDOFF §26.3-B /
 *       task-39);</li>
 *   <li>eight {@code smooth_stone} anchors at y=104: four corners
 *       (±3,104,9/15) plus four edge midpoints (±4,104,12), (0,104,8/16)
 *       (lead-confirmed geometry);</li>
 *   <li>{@code beam_height} default = 8, kept as a constant here because
 *       maps/aa.yml / MapLoader / MapDefinition are intentionally out of scope
 *       for task-39 (task-53/map-dev owns map-schema changes);</li>
 *   <li>lime stained-glass pane curtain "top dense, middle ~60%, bottom ~30%":
 *       this rule uses the given approximate densities 100% / 60% / 30% by
 *       depth third. With the eight anchor columns that gives 8 panes on each
 *       top layer, round(0.6×8)=5 on each middle layer and round(0.3×8)=2 on
 *       each bottom layer;</li>
 *   <li>the eight anchor columns are the only horizontal curtain positions;
 *       the anchors themselves occupy y=104, so panes hang from y=103 downward
 *       for {@code beam_height} layers (y=103..96 at default 8);</li>
 *   <li>green dust particles are emitted only at actual pane positions by the
 *       runtime; RGB 0x00FF00 is a pure-green visual default (the sources say
 *       only "green dust", no exact RGB value).</li>
 * </ul>
 *
 * <p>No block state is touched here; {@code ZombieManager} places/removes
 * through {@code MapRuntime.setSessionBlock} and selective restoration.</p>
 */
public final class UfoVisualRules {
    /** UFO centre x (same axis as UfoOpeningAnimation.WORLD_UFO_CENTER_X). */
    public static final int CENTER_X = 0;
    /** UFO centre y from the task spec. */
    public static final int CENTER_Y = 103;
    /** UFO centre z (same axis as UfoOpeningAnimation.WORLD_UFO_CENTER_Z). */
    public static final int CENTER_Z = 12;
    /** Beam hangs from the y=104 layer below the smooth_stone bottom at y=105. */
    public static final int BEAM_START_Y = 104;
    /** Constant default beam height; no map-schema key is added by task-39. */
    public static final int BEAM_HEIGHT_DEFAULT = 8;
    /** smooth_stone anchor y coordinate. */
    public static final int SMOOTH_STONE_Y = 104;
    /** Given top density: 100%. */
    public static final double TOP_DENSITY = 1.0;
    /** Given middle density: ~60%. */
    public static final double MIDDLE_DENSITY = 0.6;
    /** Given bottom density: ~30%. */
    public static final double BOTTOM_DENSITY = 0.3;
    /** Pure-green dust default RGB; sources give no exact RGB. */
    public static final int PARTICLE_COLOR_RGB = 0x00FF00;

    /** The eight anchor columns as {x,z}: four corners (±3,9/15) and four edge midpoints. */
    private static final int[][] ANCHOR_XZ = {
            {-3, 9}, {3, 9}, {-3, 15}, {3, 15},
            {-4, 12}, {4, 12}, {0, 8}, {0, 16}
    };

    private UfoVisualRules() {
    }

    /** One block coordinate. */
    public record Point(int x, int y, int z) {
    }

    /** One lime glass pane position. */
    public record Pane(int x, int y, int z) {
    }

    /** The eight smooth_stone anchor blocks at y=104 (defensive new list). */
    public static List<Point> smoothStonePositions() {
        final List<Point> out = new ArrayList<>(ANCHOR_XZ.length);
        for (final int[] xz : ANCHOR_XZ) {
            out.add(new Point(xz[0], SMOOTH_STONE_Y, xz[1]));
        }
        return out;
    }

    /** Anchor columns in order as {x,z} defensive copies. */
    public static int[][] anchorColumns() {
        final int[][] copy = new int[ANCHOR_XZ.length][2];
        for (int i = 0; i < ANCHOR_XZ.length; i++) {
            copy[i][0] = ANCHOR_XZ[i][0];
            copy[i][1] = ANCHOR_XZ[i][1];
        }
        return copy;
    }

    /** Number of anchor/curtain columns (8). */
    public static int columnCount() {
        return ANCHOR_XZ.length;
    }

    /**
     * Pane density at {@code layerIndex} (0 = top pane layer y=103) for a
     * curtain of {@code beamHeight} pane layers. Top third 1.0, middle third
     * 0.6, bottom third 0.3; invalid height returns 0.
     */
    public static double densityAtLayer(final int layerIndex, final int beamHeight) {
        if (beamHeight <= 0) {
            return 0.0;
        }
        final int layer = Math.max(0, Math.min(beamHeight - 1, layerIndex));
        final int third = (layer * 3) / beamHeight;
        if (third == 0) {
            return TOP_DENSITY;
        }
        if (third == 1) {
            return MIDDLE_DENSITY;
        }
        return BOTTOM_DENSITY;
    }

    /** Pane count on one layer: round(density(8 columns)). */
    public static int paneCountAtLayer(final int layerIndex, final int beamHeight) {
        if (beamHeight <= 0) {
            return 0;
        }
        return (int) Math.round(ANCHOR_XZ.length * densityAtLayer(layerIndex, beamHeight));
    }

    /** World y of pane {@code layerIndex}: anchors at y=104, panes hang y=103 downward. */
    public static int paneY(final int layerIndex) {
        return BEAM_START_Y - 1 - Math.max(0, layerIndex);
    }

    /**
     * All lime-pane positions for {@code beamHeight} layers (clamped to at
     * least one layer): each layer picks {@link #paneCountAtLayer} columns
     * evenly from the eight anchor columns, rotating the starting column by
     * the layer index so sparse lower layers are distributed around the ring
     * instead of all clustering on one side.
     */
    public static List<Pane> panePositions(final int beamHeight) {
        final int height = Math.max(1, beamHeight);
        final List<Pane> out = new ArrayList<>();
        for (int layer = 0; layer < height; layer++) {
            final int count = paneCountAtLayer(layer, height);
            final int start = layer % ANCHOR_XZ.length;
            for (int i = 0; i < count; i++) {
                final int[] xz = ANCHOR_XZ[(start + i) % ANCHOR_XZ.length];
                out.add(new Pane(xz[0], paneY(layer), xz[1]));
            }
        }
        return out;
    }

    /** Positions for the default constant beam height (8). */
    public static List<Pane> defaultPanePositions() {
        return panePositions(BEAM_HEIGHT_DEFAULT);
    }

    /** Lowest pane y for {@code beamHeight} layers (default 8 -> y=96). */
    public static int bottomPaneY(final int beamHeight) {
        final int height = Math.max(1, beamHeight);
        return BEAM_START_Y - 1 - (height - 1);
    }
}
