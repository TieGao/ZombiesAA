package io.github.zombiesaa.zombie;

import java.util.ArrayList;
import java.util.List;

/**
 * Pure geometry/density rules for the task-39 UFO visuals (R10+).
 *
 * <p><b>Task-26 revision (2026-12-21 09:2x feedback):</b> the long-term R10+
 * visual is now the <b>real decoded glass dome</b> from
 * {@code r10dymaticopen.schem} ({@link UfoOpeningAnimation#domeBlocks()}, 155
 * lime glass panes, world x -4..4 / y 97..103 / z 8..16), not the old
 * 8-column / 43-pane thin pillar curtain the user called “一个shit”.
 * {@link #domePanes()} / {@link #domePanePositions()} are the replacement
 * static pane set (each pane keeps its decoded connection state);
 * {@link #domeContains(int, int, int)} answers membership for cleanup/diff.
 * The old task-39 pillar/corner geometry below stays available <b>only</b> so
 * the pre-task-26 ZombieManager wiring keeps compiling/running until the
 * task-26 runtime wiring lands; that wiring must switch to the dome methods.
 * The 8 {@code smooth_stone} anchors at y=104 ({@link #smoothStonePositions()})
 * and the green dust particle rule are kept unchanged (anchors sit above the
 * dome box, no collision).
 *
 * <p>Only values already supplied by the task docs are encoded here:
 * <ul>
 *   <li>UFO centre (0,103,12), bottom beam starts at y=104 (HANDOFF §26.3-B /
 *       task-39);</li>
 *   <li>eight legacy task-39 anchor columns at y=104 ({@link #smoothStonePositions()}) —
 *       2026-12-25 note: these 8 positions are REAL dispensers in the map's
 *       y=104 ring and are no longer overwritten with smooth_stone by
 *       {@code ZombieUfoService}; they remain here only as conservative pure
 *       drop-footprint exclusion points, and y=104 stays the drop-clearance
 *       ceiling below the real y=105 exit hatch ({@link UfoOpeningAnimation#HATCH_Y});</li>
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

    /** One long-term dome pane: world position plus its decoded block state. */
    public record DomePane(int x, int y, int z, String state) {
        public DomePane {
            if (state == null || !state.startsWith("minecraft:lime_stained_glass_pane[")) {
                throw new IllegalArgumentException("dome pane state must be lime_stained_glass_pane: " + state);
            }
        }

        /** Position-only view (compatible with the legacy curtain/particle loops). */
        public Pane pane() {
            return new Pane(x, y, z);
        }
    }

    // ------------------------------------- task-26: real dome long-term visual
    /** Static R10+ dome pane count: frame 0 of the decoded schematic (155). */
    public static final int DOME_PANE_COUNT = UfoOpeningAnimation.DOME_PANE_COUNT;
    /** Dome world bounds: x -4..4, y 97..103, z 8..16 under the UFO bottom (0,105,12). */
    public static final int DOME_MIN_X = UfoOpeningAnimation.WORLD_MIN_X;
    public static final int DOME_MAX_X = UfoOpeningAnimation.WORLD_MAX_X;
    public static final int DOME_MIN_Y = UfoOpeningAnimation.WORLD_MIN_Y;
    public static final int DOME_MAX_Y = UfoOpeningAnimation.WORLD_MAX_Y;
    public static final int DOME_MIN_Z = UfoOpeningAnimation.WORLD_MIN_Z;
    public static final int DOME_MAX_Z = UfoOpeningAnimation.WORLD_MAX_Z;

    /**
     * task-37: highest world y a UFO airdrop column must stay clear of. The
     * decoded dome spans y=97..103 and the eight {@code smooth_stone} anchors
     * sit at y=104, so a drop column has to be air from the arena floor all the
     * way through y=104 ({@code max(DOME_MAX_Y, SMOOTH_STONE_Y)}). Before this
     * fix the runtime only checked up to the drop feet height y=101, so a pane
     * at y=102/103 or an anchor at y=104 was never tested and a dropped mob
     * could spawn embedded in the dome shell ("卡在飞碟的玻璃片上").
     */
    public static final int DROP_CLEARANCE_TOP_Y = Math.max(DOME_MAX_Y, SMOOTH_STONE_Y);

    /**
     * task-37: horizontal footprint radius (in blocks) that must stay free of
     * the dome shell for a drop. A 3x3 footprint (radius 1) is the smallest
     * square that fits the widest ordinary airdrop body (a 1.4-block Iron
     * Golem), so it can fall through a real hole in the dome instead of
     * wedging on the glass rim.
     */
    public static final int DROP_FOOTPRINT_RADIUS = 1;
    /** First round with the long-term dome visual (R10). */
    public static final int DOME_FIRST_ROUND = UfoOpeningAnimation.DOME_FIRST_ROUND;
    /** Round whose opening animation ends on the dome (R10 only). */
    public static final int OPENING_ROUND = UfoOpeningAnimation.OPENING_FIRST_ROUND;

    private static final List<DomePane> DOME_PANES = buildDomePanes();

    private static List<DomePane> buildDomePanes() {
        final List<UfoOpeningAnimation.Block> blocks = UfoOpeningAnimation.domeBlocks();
        if (blocks.size() != DOME_PANE_COUNT) {
            throw new IllegalStateException("dome pane count " + blocks.size() + " != " + DOME_PANE_COUNT);
        }
        final List<DomePane> out = new ArrayList<>(blocks.size());
        for (final UfoOpeningAnimation.Block b : blocks) {
            if (!b.isPane() || b.isMarker() || b.isTrapdoor()
                    || b.state().contains("red_wool")) {
                throw new IllegalStateException("dome must contain only lime glass panes: " + b);
            }
            if (b.worldX() < DOME_MIN_X || b.worldX() > DOME_MAX_X
                    || b.worldY() < DOME_MIN_Y || b.worldY() > DOME_MAX_Y
                    || b.worldZ() < DOME_MIN_Z || b.worldZ() > DOME_MAX_Z) {
                throw new IllegalStateException("dome pane outside its box: " + b);
            }
            out.add(new DomePane(b.worldX(), b.worldY(), b.worldZ(), b.state()));
        }
        return List.copyOf(out);
    }

    /** The long-term R10+ dome panes (155, with decoded connection states). */
    public static List<DomePane> domePanes() {
        return DOME_PANES;
    }

    /** Position-only view of {@link #domePanes()} for particle/legacy loops. */
    public static List<Pane> domePanePositions() {
        final List<Pane> out = new ArrayList<>(DOME_PANES.size());
        for (final DomePane pane : DOME_PANES) {
            out.add(pane.pane());
        }
        return List.copyOf(out);
    }

    /** True when the dome occupies the given world block position. */
    public static boolean domeContains(final int x, final int y, final int z) {
        for (final DomePane pane : DOME_PANES) {
            if (pane.x() == x && pane.y() == y && pane.z() == z) {
                return true;
            }
        }
        return false;
    }

    /**
     * task-37: true when the dome shell or one of the eight {@code smooth_stone}
     * anchors occupies world column {@code (x,z)} at any y in
     * {@code [fromY, toY]}. Pure geometry over the frozen dome tables; the
     * runtime also tests the live world blocks (which include any placed pane),
     * but this lets the drop-clearance rule be unit tested without a world.
     */
    public static boolean domeOrAnchorInColumn(final int x, final int z,
                                               final int fromY, final int toY) {
        for (final DomePane pane : DOME_PANES) {
            if (pane.x() == x && pane.z() == z && pane.y() >= fromY && pane.y() <= toY) {
                return true;
            }
        }
        for (final Point anchor : smoothStonePositions()) {
            if (anchor.x() == x && anchor.z() == z
                    && anchor.y() >= fromY && anchor.y() <= toY) {
                return true;
            }
        }
        return false;
    }

    /**
     * task-37: true when the {@link #DROP_FOOTPRINT_RADIUS}-sized square
     * centred on column {@code (x,z)} is free of dome panes and anchors through
     * the whole dome band {@code [DOME_MIN_Y, DROP_CLEARANCE_TOP_Y]} (y=97..104).
     * This is the geometric condition a UFO drop column must satisfy so a wide
     * mob (Iron Golem) can fall straight through the dome instead of landing on
     * a glass pane. Pure: it reasons only about the decoded dome geometry.
     */
    public static boolean dropFootprintClearOfDome(final int x, final int z) {
        for (int dx = -DROP_FOOTPRINT_RADIUS; dx <= DROP_FOOTPRINT_RADIUS; dx++) {
            for (int dz = -DROP_FOOTPRINT_RADIUS; dz <= DROP_FOOTPRINT_RADIUS; dz++) {
                if (domeOrAnchorInColumn(x + dx, z + dz, DOME_MIN_Y, DROP_CLEARANCE_TOP_Y)) {
                    return false;
                }
            }
        }
        return true;
    }

    /** Whether round {@code roundNumber} keeps the long-term dome (R10+). */
    public static boolean hasDomeVisual(final int roundNumber) {
        return UfoOpeningAnimation.hasDomeVisual(roundNumber);
    }

    /** Whether the opening animation plays for {@code roundNumber} (R10 only). */
    public static boolean playsOpeningAnimation(final int roundNumber) {
        return UfoOpeningAnimation.playsOpeningAnimation(roundNumber);
    }

    /**
     * The legacy task-39 thin pillar curtain shares some positions with the
     * real dome (overlap measured from both frozen tables); used by tests to
     * document why the old curtain is being replaced rather than layered.
     */
    public static int legacyCurtainDomeOverlap() {
        int n = 0;
        for (final Pane pane : defaultPanePositions()) {
            if (domeContains(pane.x(), pane.y(), pane.z())) {
                n++;
            }
        }
        return n;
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

    /**
     * LEGACY task-39 thin pillar curtain (8 anchor columns × up to 8 layers =
     * 43 panes). Superseded by the real decoded dome in task-26
     * ({@link #domePanes()}); kept only so the pre-task-26 ZombieManager wiring
     * still compiles and runs unchanged until task-26 wiring replaces it.
     * Do not use for new code.
     */
    public static List<Pane> defaultPanePositions() {
        return panePositions(BEAM_HEIGHT_DEFAULT);
    }

    /** Lowest pane y for {@code beamHeight} layers (default 8 -> y=96). */
    public static int bottomPaneY(final int beamHeight) {
        final int height = Math.max(1, beamHeight);
        return BEAM_START_Y - 1 - (height - 1);
    }
}
