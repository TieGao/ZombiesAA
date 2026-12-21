package io.github.zombiesaa.zombie;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;

/**
 * Dependency-free pure self-test for {@link UfoOpeningAnimation} (task-53
 * preparation). Run:
 *
 * <pre>
 *   scripts\test-ufo-opening.ps1
 * </pre>
 *
 * It never reads the schematic or the world: it asserts the embedded decode
 * (3 poses, 163/77/63 blocks, exact coordinates/states, no red_wool in any
 * frame, canonical SHA-256 digest), the world mapping anchors around the
 * central UFO (0,103,12) / bottom (0,105,12)=smooth_stone, the legacy
 * task-18 3-pass schedule bounds (2–5 ticks per pose, 20–60 ticks = 1–3 s
 * total), and the task-26 revision: opening animation only on R10 (single
 * pass shallow→middle→deep, 3 x 4 ticks = 600 ms) ending on the real decoded
 * glass dome (frame 0, 155 panes) that becomes the long-term R10+ visual,
 * with the old 8-column/43-pane pillar curtain kept only for pre-wiring
 * compatibility, no red_wool and no rim trapdoor in any place/restore list.
 *
 * The same table is re-derived from the source schematic by
 * {@code tools/parse_r10_ufo_schem.py}; the digest constant here and the one
 * printed by the script must match.
 */
public final class UfoOpeningAnimationSelfTest {
    private static int passed = 0;

    private static void check(final boolean ok, final String name) {
        if (!ok) {
            throw new AssertionError("FAIL: " + name);
        }
        passed++;
    }

    private static void eq(final long expected, final long actual, final String name) {
        if (expected != actual) {
            throw new AssertionError("FAIL: " + name + " (expected=" + expected + ", actual=" + actual + ")");
        }
        passed++;
    }

    private static void eq(final Object expected, final Object actual, final String name) {
        if (!Objects.equals(expected, actual)) {
            throw new AssertionError("FAIL: " + name + " (expected=" + expected + ", actual=" + actual + ")");
        }
        passed++;
    }

    private static <T extends Throwable> void expectThrows(final Class<T> expected, final Runnable action,
                                                           final String name) {
        try {
            action.run();
        } catch (final Throwable thrown) {
            if (expected.isInstance(thrown)) {
                passed++;
                return;
            }
            throw new AssertionError("FAIL: " + name + " threw " + thrown.getClass().getName(), thrown);
        }
        throw new AssertionError("FAIL: " + name + " did not throw " + expected.getName());
    }

    private static String worldKey(final UfoOpeningAnimation.Block b) {
        return b.worldX() + "," + b.worldY() + "," + b.worldZ();
    }

    private static List<String> sortedKeys(final List<UfoOpeningAnimation.Block> blocks) {
        final List<String> keys = new ArrayList<>();
        for (final UfoOpeningAnimation.Block b : blocks) {
            keys.add(worldKey(b));
        }
        keys.sort(Comparator.naturalOrder());
        return keys;
    }

    /** Parses the four connection booleans out of a lime_stained_glass_pane state. */
    private static boolean[] paneConnections(final String state) {
        final String prefix = "minecraft:lime_stained_glass_pane[";
        if (state == null || !state.startsWith(prefix) || !state.endsWith("]")
                || !state.contains("waterlogged=false")) {
            throw new AssertionError("FAIL: not a waterlogged=false lime pane state: " + state);
        }
        final String body = state.substring(prefix.length(), state.length() - 1);
        final String[] parts = body.split(",");
        if (parts.length != 5) {
            throw new AssertionError("FAIL: pane state must have 5 properties: " + state);
        }
        final boolean[] out = new boolean[4];
        final Set<String> seen = new HashSet<>();
        for (final String part : parts) {
            final int eqIdx = part.indexOf('=');
            if (eqIdx < 0) {
                throw new AssertionError("FAIL: malformed pane property: " + part);
            }
            final String key = part.substring(0, eqIdx);
            final String value = part.substring(eqIdx + 1);
            if (!seen.add(key)) {
                throw new AssertionError("FAIL: duplicate pane property " + key);
            }
            if ("waterlogged".equals(key)) {
                if (!"false".equals(value)) {
                    throw new AssertionError("FAIL: pane must not be waterlogged: " + state);
                }
                continue;
            }
            if (!value.equals("true") && !value.equals("false")) {
                throw new AssertionError("FAIL: pane property not boolean: " + part);
            }
            final int index = switch (key) {
                case "north" -> 0;
                case "east" -> 1;
                case "south" -> 2;
                case "west" -> 3;
                default -> throw new AssertionError("FAIL: unknown pane property " + key);
            };
            out[index] = Boolean.parseBoolean(value);
        }
        if (seen.size() != 5) {
            throw new AssertionError("FAIL: pane state missing a property: " + state);
        }
        return out;
    }

    public static void main(final String[] args) {
        testSchematicProvenance();
        testFrameLayout();
        testFrameContents();
        testNoMarkersInFrames();
        testWorldMappingAndRim();
        testCanonicalDigest();
        testTiming();
        testSwitchDiffAndRestoreModel();
        testR10OnlyOpeningAndRealDome();
        System.out.println("UFO_OPENING_SELFTEST_PASS=" + passed);
    }

    // ------------------------------------------------------------ provenance
    private static void testSchematicProvenance() {
        eq("r10dymaticopen.schem", UfoOpeningAnimation.SCHEMATIC_FILE, "schematic file name");
        eq(783, UfoOpeningAnimation.GZIP_BYTES, "gzip size 783 B");
        eq(10_880, UfoOpeningAnimation.NBT_BYTES, "uncompressed NBT size 10,880 B");
        eq("78b756f4738993523fcce723cb55f8cae13c21a916f9b15b0a90ff5124f8446b",
                UfoOpeningAnimation.GZIP_SHA256, "gzip SHA-256 matches the archived schematic");
        eq("ee5b638f52598cfa13add03a6d76460376519be0935990a4793db0c59257514c",
                UfoOpeningAnimation.NBT_SHA256, "NBT SHA-256 matches the archive");
        eq(3, UfoOpeningAnimation.SPONGE_VERSION, "Sponge Schematic v3");
        eq(4903, UfoOpeningAnimation.DATA_VERSION, "DataVersion 4903");
        eq(11, UfoOpeningAnimation.SCHEMATIC_WIDTH, "width 11");
        eq(21, UfoOpeningAnimation.SCHEMATIC_HEIGHT, "height 21");
        eq(40, UfoOpeningAnimation.SCHEMATIC_LENGTH, "length 40");
        eq(9240, UfoOpeningAnimation.SCHEMATIC_BLOCK_COUNT, "11x21x40 = 9240 block entries");
        eq(8934, UfoOpeningAnimation.SCHEMATIC_AIR_COUNT, "8934 air entries");
        eq(14, UfoOpeningAnimation.PALETTE_SIZE, "14 palette entries (air + red_wool + 11 panes + trapdoor)");
        eq(11, UfoOpeningAnimation.PANE_SHAPE_COUNT, "11 lime pane connection shapes");
        eq(9240, 8934 + UfoOpeningAnimation.TOTAL_PANE_BLOCKS + 24 + 3,
                "air + panes + rim trapdoors (3 frames) + red_wool markers = all 9240 entries");
    }

    // ----------------------------------------------------------- frame layout
    private static void testFrameLayout() {
        eq(3, UfoOpeningAnimation.FRAME_COUNT, "3 decoded poses");
        eq(9, UfoOpeningAnimation.FRAME_DEPTH, "9 z-slices per pose");
        eq(15, UfoOpeningAnimation.FRAME_STRIDE, "pose stride 15 (9 content + 5 air + 1 marker)");
        check(Arrays.equals(new int[] {0, 15, 30}, UfoOpeningAnimation.FRAME_Z_STARTS),
                "frame starts 0 / 15 / 30");
        eq(3, UfoOpeningAnimation.MARKER_COUNT, "3 red_wool markers");
        eq(10, UfoOpeningAnimation.MARKER_LOCAL_X, "marker x = 10");
        eq(13, UfoOpeningAnimation.MARKER_LOCAL_Y, "marker y = 13");
        check(Arrays.equals(new int[] {9, 24, 39}, UfoOpeningAnimation.MARKER_Z),
                "marker z = 9 / 24 / 39");
        eq(9, UfoOpeningAnimation.MARKER_FRAME_Z, "marker sits 9 slices after the pose start");
        eq("minecraft:red_wool", UfoOpeningAnimation.RED_WOOL_STATE, "marker state is plain red_wool");
        eq(1, UfoOpeningAnimation.CONTENT_MIN_LOCAL_X, "content min local x 1");
        eq(9, UfoOpeningAnimation.CONTENT_MAX_LOCAL_X, "content max local x 9");
        eq(14, UfoOpeningAnimation.CONTENT_MIN_LOCAL_Y, "content min local y 14");
        eq(20, UfoOpeningAnimation.CONTENT_MAX_LOCAL_Y, "content max local y 20");
        eq(0, UfoOpeningAnimation.CONTENT_MIN_FRAME_Z, "content min frame-local z 0");
        eq(8, UfoOpeningAnimation.CONTENT_MAX_FRAME_Z, "content max frame-local z 8");
        eq(3L, (long) UfoOpeningAnimation.frames().size(), "frames() exposes 3 poses");
        eq(0, UfoOpeningAnimation.frame(0).index(), "frame(0) index");
        eq(1, UfoOpeningAnimation.frame(1).index(), "frame(1) index");
        eq(2, UfoOpeningAnimation.frame(2).index(), "frame(2) index");
        check(Arrays.equals(new int[] {163, 77, 63}, UfoOpeningAnimation.FRAME_BLOCK_COUNTS),
                "per-frame totals 163 / 77 / 63");
        check(Arrays.equals(new int[] {155, 69, 55}, UfoOpeningAnimation.FRAME_PANE_COUNTS),
                "per-frame pane counts 155 / 69 / 55");
        check(Arrays.equals(new int[] {8, 8, 8}, UfoOpeningAnimation.FRAME_TRAPDOOR_COUNTS),
                "per-frame rim trapdoor counts 8 / 8 / 8");
        eq(279, UfoOpeningAnimation.TOTAL_PANE_BLOCKS, "279 animated glass panes in total");
        eq(303, UfoOpeningAnimation.TOTAL_FRAME_BLOCKS, "303 decoded frame blocks in total");
    }

    // --------------------------------------------------------- frame contents
    private static void testFrameContents() {
        final int[] expectedPanes = {155, 69, 55};
        final int[] expectedTraps = {8, 8, 8};
        final int[] expectedTotals = {163, 77, 63};
        // Glass panes per schematic-local y (14..20); world y = local y + 83.
        final int[][] expectedPanesByLocalY = {
                {3, 15, 19, 25, 29, 32, 32},   // frame 0: world y 97..103
                {0, 0, 0, 3, 10, 24, 32},     // frame 1: world y 100..103
                {0, 0, 0, 0, 4, 20, 31},      // frame 2: world y 101..103
        };
        final int[] expectedTopLayerPanes = {32, 32, 31};
        final int[] expectedWorldYMin = {97, 100, 101};
        final int[] expectedWorldYMax = {103, 103, 103};
        final String trapdoorState = "minecraft:iron_trapdoor[facing=north,half=top,open=false,powered=false,waterlogged=false]";

        final List<UfoOpeningAnimation.Frame> frames = UfoOpeningAnimation.frames();
        for (int fi = 0; fi < 3; fi++) {
            final UfoOpeningAnimation.Frame frame = frames.get(fi);
            final List<UfoOpeningAnimation.Block> blocks = frame.blocks();
            final List<UfoOpeningAnimation.Block> panes = frame.glassPanes();
            final List<UfoOpeningAnimation.Block> traps = frame.rimTrapdoors();
            eq(expectedTotals[fi], frame.blockCount(), "frame " + fi + " block count");
            eq(expectedTotals[fi], blocks.size(), "frame " + fi + " blocks() size");
            eq(expectedPanes[fi], panes.size(), "frame " + fi + " glass pane count");
            eq(expectedTraps[fi], traps.size(), "frame " + fi + " rim trapdoor count");
            eq(expectedTotals[fi], panes.size() + traps.size(), "frame " + fi + " = panes + trapdoors (no other kind)");
            check(!frame.containsRedWool(), "frame " + fi + " contains no red_wool");

            final int[] byLocalY = new int[7];
            final int[] byWorldY = new int[7];
            final Set<String> positions = new HashSet<>();
            final Set<String> paneStates = new HashSet<>();
            for (final UfoOpeningAnimation.Block b : blocks) {
                check(!b.isMarker(), "frame " + fi + " block is not a marker: " + b);
                check(!b.state().contains("red_wool"), "frame " + fi + " block state has no red_wool: " + b.state());
                check(b.frame() == fi, "frame " + fi + " block records its frame index");
                check(b.localX() >= 1 && b.localX() <= 9, "frame " + fi + " local x in 1..9: " + b.localX());
                check(b.localY() >= 14 && b.localY() <= 20, "frame " + fi + " local y in 14..20: " + b.localY());
                check(b.localZ() >= 0 && b.localZ() <= 8, "frame " + fi + " local z in 0..8: " + b.localZ());
                check(b.schematicZ() == UfoOpeningAnimation.FRAME_Z_STARTS[fi] + b.localZ(),
                        "frame " + fi + " schematic z = start + local z");
                check(b.worldX() == b.localX() - 5, "frame " + fi + " world x = local x - 5");
                check(b.worldY() == b.localY() + 83, "frame " + fi + " world y = local y + 83");
                check(b.worldZ() == b.localZ() + 8, "frame " + fi + " world z = local z + 8");
                check(b.worldX() >= -4 && b.worldX() <= 4, "frame " + fi + " world x in -4..4");
                check(b.worldY() >= expectedWorldYMin[fi] && b.worldY() <= expectedWorldYMax[fi],
                        "frame " + fi + " world y in " + expectedWorldYMin[fi] + ".." + expectedWorldYMax[fi]
                                + " (got " + b.worldY() + ")");
                check(b.worldZ() >= 8 && b.worldZ() <= 16, "frame " + fi + " world z in 8..16");
                check(positions.add(b.worldX() + "," + b.worldY() + "," + b.worldZ()),
                        "frame " + fi + " has no duplicate world position " + worldKey(b));
                if (b.isPane()) {
                    check(b.kind() == UfoOpeningAnimation.Kind.LIME_STAINED_GLASS_PANE, "pane kind");
                    final boolean[] conn = paneConnections(b.state());
                    check(conn.length == 4, "pane state has 4 connection booleans");
                    check(b.state().equals(b.state().trim()) && b.state().startsWith("minecraft:"),
                            "pane state is a canonical namespaced string");
                    paneStates.add(b.state());
                    byLocalY[b.localY() - 14]++;
                    byWorldY[b.worldY() - 97]++;
                } else {
                    check(b.isTrapdoor() && b.kind() == UfoOpeningAnimation.Kind.IRON_TRAPDOOR,
                            "non-pane frame block is an iron trapdoor");
                    eq(trapdoorState, b.state(), "frame " + fi + " trapdoor state is canonical north/top/closed");
                    eq(20, b.localY(), "frame " + fi + " trapdoor sits on local y=20");
                    eq(103, b.worldY(), "frame " + fi + " trapdoor sits on world y=103");
                }
            }
            check(Arrays.equals(expectedPanesByLocalY[fi], byLocalY),
                    "frame " + fi + " glass panes per local y (14..20): " + Arrays.toString(byLocalY));
            check(byWorldY[expectedWorldYMin[fi] - 97] > 0,
                    "frame " + fi + " has panes at its lowest world y " + expectedWorldYMin[fi]);
            eq(expectedPanes[fi], sum(byWorldY), "frame " + fi + " pane count via world-y histogram");
            eq(expectedTopLayerPanes[fi], byLocalY[6],
                    "frame " + fi + " top layer local y=20 pane count is 32/32/31");
            eq(11, paneStates.size(), "frame " + fi + " uses all 11 lime pane connection shapes");

            // Sorted by (localY, localZ, localX) as emitted by the parser.
            for (int i = 1; i < blocks.size(); i++) {
                final UfoOpeningAnimation.Block a = blocks.get(i - 1);
                final UfoOpeningAnimation.Block b = blocks.get(i);
                final boolean ordered = a.localY() < b.localY()
                        || (a.localY() == b.localY() && a.localZ() < b.localZ())
                        || (a.localY() == b.localY() && a.localZ() == b.localZ() && a.localX() < b.localX());
                check(ordered, "frame " + fi + " blocks sorted by (localY, localZ, localX) at index " + i);
            }
        }
        // Top layer local y=20 -> world y=103: 32 + 32 + 31 panes; y=19 -> 102: 32 + 24 + 20.
        eq(95, panesAtWorldY(103), "world y=103 panes 32+32+31 = 95");
        eq(76, panesAtWorldY(102), "world y=102 panes 32+24+20 = 76");
        eq(43, panesAtWorldY(101), "world y=101 panes 29+10+4 = 43");
        eq(28, panesAtWorldY(100), "world y=100 panes 25+3 = 28");
        eq(19, panesAtWorldY(99), "world y=99 panes = 19");
        eq(15, panesAtWorldY(98), "world y=98 panes = 15");
        eq(3, panesAtWorldY(97), "world y=97 panes = 3");
        eq(279, panesAtWorldY(97) + panesAtWorldY(98) + panesAtWorldY(99) + panesAtWorldY(100)
                + panesAtWorldY(101) + panesAtWorldY(102) + panesAtWorldY(103),
                "world-y histogram sums to 279");

        // Global lists.
        eq(279L, (long) UfoOpeningAnimation.animatedBlocks().size(), "animatedBlocks() = 279 panes only");
        eq(303L, (long) UfoOpeningAnimation.allFrameBlocks().size(), "allFrameBlocks() = 303 (panes + rim)");
        eq(8L, (long) UfoOpeningAnimation.worldRimTrapdoors().size(), "worldRimTrapdoors() = 8 unique rim blocks");
        for (final UfoOpeningAnimation.Block b : UfoOpeningAnimation.animatedBlocks()) {
            check(b.isPane(), "animatedBlocks() contains only lime glass panes: " + b);
            check(!b.state().contains("red_wool") && !b.state().contains("trapdoor"),
                    "animatedBlocks() never contains a marker or trapdoor: " + b.state());
            check(b.worldY() >= UfoOpeningAnimation.WORLD_MIN_Y && b.worldY() <= UfoOpeningAnimation.WORLD_MAX_Y,
                    "animated block world y inside 97..103");
        }
        // Per-pane-shape usage across all frames (11 shapes, all present).
        final Map<String, Integer> shapeUsage = new HashMap<>();
        for (final UfoOpeningAnimation.Block b : UfoOpeningAnimation.animatedBlocks()) {
            shapeUsage.merge(b.state(), 1, Integer::sum);
        }
        eq(11L, (long) shapeUsage.size(), "11 distinct lime pane states across all frames");
        final Map<String, Integer> expectedShapeUsage = new LinkedHashMapBuilder()
                .put("minecraft:lime_stained_glass_pane[east=false,north=false,south=false,waterlogged=false,west=true]", 21)
                .put("minecraft:lime_stained_glass_pane[east=false,north=false,south=true,waterlogged=false,west=false]", 19)
                .put("minecraft:lime_stained_glass_pane[east=false,north=false,south=true,waterlogged=false,west=true]", 32)
                .put("minecraft:lime_stained_glass_pane[east=false,north=true,south=false,waterlogged=false,west=false]", 16)
                .put("minecraft:lime_stained_glass_pane[east=false,north=true,south=false,waterlogged=false,west=true]", 33)
                .put("minecraft:lime_stained_glass_pane[east=false,north=true,south=true,waterlogged=false,west=false]", 25)
                .put("minecraft:lime_stained_glass_pane[east=true,north=false,south=false,waterlogged=false,west=false]", 24)
                .put("minecraft:lime_stained_glass_pane[east=true,north=false,south=false,waterlogged=false,west=true]", 34)
                .put("minecraft:lime_stained_glass_pane[east=true,north=false,south=true,waterlogged=false,west=false]", 30)
                .put("minecraft:lime_stained_glass_pane[east=true,north=true,south=false,waterlogged=false,west=false]", 32)
                .put("minecraft:lime_stained_glass_pane[east=true,north=true,south=true,waterlogged=false,west=true]", 13)
                .build();
        eq(expectedShapeUsage, shapeUsage, "per-pane-state usage counts match the decoded schematic");
        // Connection booleans of the straight cross shape: all four true.
        final boolean[] cross = paneConnections(
                "minecraft:lime_stained_glass_pane[east=true,north=true,south=true,waterlogged=false,west=true]");
        check(cross[0] && cross[1] && cross[2] && cross[3], "cross pane shape has N/E/S/W all connected");
        // The single west-only shape really is west-only.
        final boolean[] westOnly = paneConnections(
                "minecraft:lime_stained_glass_pane[east=false,north=false,south=false,waterlogged=false,west=true]");
        check(!westOnly[0] && !westOnly[1] && !westOnly[2] && westOnly[3], "west-only pane state is west-only");
    }

    private static int panesAtWorldY(final int worldY) {
        int n = 0;
        for (final UfoOpeningAnimation.Block b : UfoOpeningAnimation.animatedBlocks()) {
            if (b.worldY() == worldY) {
                n++;
            }
        }
        return n;
    }

    private static int sum(final int[] values) {
        int s = 0;
        for (final int v : values) {
            s += v;
        }
        return s;
    }

    /** Tiny ordered-map builder so expected shape usage stays readable in source order. */
    private static final class LinkedHashMapBuilder {
        private final Map<String, Integer> map = new java.util.LinkedHashMap<>();

        LinkedHashMapBuilder put(final String key, final int value) {
            map.put(key, value);
            return this;
        }

        Map<String, Integer> build() {
            return map;
        }
    }

    // ---------------------------------------------------------- marker rules
    private static void testNoMarkersInFrames() {
        final List<UfoOpeningAnimation.Block> markers = UfoOpeningAnimation.markers();
        eq(3L, (long) markers.size(), "markers() exposes the 3 red_wool blocks");
        final int[] markerWorldZ = {9, 24, 39};
        for (int i = 0; i < 3; i++) {
            final UfoOpeningAnimation.Block m = markers.get(i);
            check(m.isMarker(), "marker " + i + " is RED_WOOL_MARKER");
            eq(UfoOpeningAnimation.Kind.RED_WOOL_MARKER, m.kind(), "marker " + i + " kind");
            eq("minecraft:red_wool", m.state(), "marker " + i + " state");
            eq(i, m.frame(), "marker " + i + " frame index");
            eq(10, m.localX(), "marker " + i + " local x = 10 (outside the content x 1..9)");
            eq(13, m.localY(), "marker " + i + " local y = 13 (below the content y 14..20)");
            eq(9, m.localZ(), "marker " + i + " is 9 slices into the frame slot");
            eq(markerWorldZ[i], m.schematicZ(), "marker " + i + " schematic z = " + markerWorldZ[i]);
        }
        // No frame may contain a red_wool state, and no animation block may
        // share a position with a marker.
        final Set<String> markerKeys = new HashSet<>();
        for (final UfoOpeningAnimation.Block m : markers) {
            markerKeys.add(m.schematicZ() + ":" + m.localX() + ":" + m.localY());
        }
        for (final UfoOpeningAnimation.Frame frame : UfoOpeningAnimation.frames()) {
            check(!frame.containsRedWool(), "frame " + frame.index() + " containsRedWool() is false");
            for (final UfoOpeningAnimation.Block b : frame.blocks()) {
                check(!b.isMarker(), "frame block is never a marker");
                check(!b.state().contains("red_wool"), "frame block state never mentions red_wool");
                check(!markerKeys.contains(b.schematicZ() + ":" + b.localX() + ":" + b.localY()),
                        "frame block position never equals a red_wool marker position");
            }
        }
        for (final UfoOpeningAnimation.Block b : UfoOpeningAnimation.animatedBlocks()) {
            check(!b.isMarker() && !b.state().contains("red_wool"),
                    "animatedBlocks() excludes every red_wool marker");
        }
        // The 8 static rim trapdoors stay untouched: no animated pane ever
        // occupies a rim position in any pose.
        final Set<String> rimKeys = new HashSet<>(sortedKeys(UfoOpeningAnimation.worldRimTrapdoors()));
        eq(8L, (long) rimKeys.size(), "8 distinct static rim trapdoor positions");
        for (final UfoOpeningAnimation.Block b : UfoOpeningAnimation.animatedBlocks()) {
            check(!rimKeys.contains(b.worldX() + "," + b.worldY() + "," + b.worldZ()),
                    "animated pane never overlaps a static rim trapdoor at " + worldKey(b));
        }
        for (final UfoOpeningAnimation.Frame frame : UfoOpeningAnimation.frames()) {
            for (final UfoOpeningAnimation.Block b : frame.glassPanes()) {
                check(!rimKeys.contains(b.worldX() + "," + b.worldY() + "," + b.worldZ()),
                        "frame " + frame.index() + " pane never overlaps a static rim trapdoor");
            }
        }
        // Sanity: the marker block is *not* in any of the lists the runtime uses for placement.
        for (final UfoOpeningAnimation.Block b : UfoOpeningAnimation.allFrameBlocks()) {
            check(b.kind() == UfoOpeningAnimation.Kind.LIME_STAINED_GLASS_PANE
                            || b.kind() == UfoOpeningAnimation.Kind.IRON_TRAPDOOR,
                    "allFrameBlocks() holds only panes/trapdoors, no markers");
        }
    }

    // ---------------------------------------------------- world anchor mapping
    private static void testWorldMappingAndRim() {
        eq(-5, UfoOpeningAnimation.WORLD_X_OFFSET, "world x offset -5");
        eq(83, UfoOpeningAnimation.WORLD_Y_OFFSET, "world y offset +83");
        eq(8, UfoOpeningAnimation.WORLD_Z_BASE, "world z base 8");
        eq(0, UfoOpeningAnimation.WORLD_UFO_CENTER_X, "UFO axis x = 0");
        eq(12, UfoOpeningAnimation.WORLD_UFO_CENTER_Z, "UFO axis z = 12");
        eq(105, UfoOpeningAnimation.WORLD_UFO_BOTTOM_Y, "UFO bottom block world y = 105 (0,105,12)=smooth_stone");
        eq(103, UfoOpeningAnimation.WORLD_ANIMATION_TOP_Y, "animation top layer world y = 103 (below the y=104 ring)");
        eq(-4, UfoOpeningAnimation.WORLD_MIN_X, "world min x -4");
        eq(4, UfoOpeningAnimation.WORLD_MAX_X, "world max x 4");
        eq(97, UfoOpeningAnimation.WORLD_MIN_Y, "world min y 97");
        eq(103, UfoOpeningAnimation.WORLD_MAX_Y, "world max y 103");
        eq(8, UfoOpeningAnimation.WORLD_MIN_Z, "world min z 8");
        eq(16, UfoOpeningAnimation.WORLD_MAX_Z, "world max z 16");

        // The 8 world iron trapdoors that exist at y=103 (read from the saved
        // world) are exactly the rim block of every decoded pose.
        final List<String> expectedRim = List.of(
                "-3,103,16", "-3,103,8", "-4,103,15", "-4,103,9",
                "3,103,16", "3,103,8", "4,103,15", "4,103,9");
        eq(expectedRim, sortedKeys(UfoOpeningAnimation.worldRimTrapdoors()),
                "frame-0 rim trapdoors map onto the 8 existing world trapdoors at y=103");
        eq(expectedRim, sortedKeys(UfoOpeningAnimation.frame(1).rimTrapdoors()),
                "frame-1 rim maps to the same 8 world positions");
        eq(expectedRim, sortedKeys(UfoOpeningAnimation.frame(2).rimTrapdoors()),
                "frame-2 rim maps to the same 8 world positions");
        // All three frames share the identical rim state.
        for (final UfoOpeningAnimation.Block b : UfoOpeningAnimation.worldRimTrapdoors()) {
            eq("minecraft:iron_trapdoor[facing=north,half=top,open=false,powered=false,waterlogged=false]",
                    b.state(), "static rim trapdoor state");
            eq(103, b.worldY(), "static rim world y = 103");
            eq(20, b.localY(), "static rim local y = 20");
        }

        // Schematic-local content bounds -> world content bounds for all frames.
        int minX = Integer.MAX_VALUE;
        int maxX = Integer.MIN_VALUE;
        int minY = Integer.MAX_VALUE;
        int maxY = Integer.MIN_VALUE;
        int minZ = Integer.MAX_VALUE;
        int maxZ = Integer.MIN_VALUE;
        for (final UfoOpeningAnimation.Block b : UfoOpeningAnimation.animatedBlocks()) {
            minX = Math.min(minX, b.worldX());
            maxX = Math.max(maxX, b.worldX());
            minY = Math.min(minY, b.worldY());
            maxY = Math.max(maxY, b.worldY());
            minZ = Math.min(minZ, b.worldZ());
            maxZ = Math.max(maxZ, b.worldZ());
        }
        eq(-4, minX, "animated world min x");
        eq(4, maxX, "animated world max x");
        eq(97, minY, "animated world min y");
        eq(103, maxY, "animated world max y");
        eq(8, minZ, "animated world min z");
        eq(16, maxZ, "animated world max z");

        // The hollow dome's top rim: local (5,20,0) is a pane on the UFO axis
        // column (world x=0, z=8, y=103); local (1,20,4) is the west rim cell at
        // world z=12 (the UFO's centre z).
        final UfoOpeningAnimation.Block axisFirst = findLocal(UfoOpeningAnimation.frame(0), 5, 20, 0);
        check(axisFirst != null && axisFirst.isPane(), "frame 0 local (5,20,0) is a glass pane");
        eq(0, axisFirst.worldX(), "axis block world x=0");
        eq(8, axisFirst.worldZ(), "axis block world z=8");
        eq(103, axisFirst.worldY(), "axis block world y=103");
        final UfoOpeningAnimation.Block westAtCentreZ = findLocal(UfoOpeningAnimation.frame(0), 1, 20, 4);
        check(westAtCentreZ != null && westAtCentreZ.isPane(), "frame 0 local (1,20,4) is a glass pane");
        eq(-4, westAtCentreZ.worldX(), "west rim world x=-4");
        eq(12, westAtCentreZ.worldZ(), "west rim block sits on the centre z=12");
        eq(103, westAtCentreZ.worldY(), "west rim block world y=103");
        // The 'north-most' and 'south-most' frame-0 content rows are at world z 8 and 16.
        final UfoOpeningAnimation.Block firstRow = findLocal(UfoOpeningAnimation.frame(0), 3, 20, 0);
        check(firstRow != null && firstRow.isPane(), "frame 0 local (3,20,0) is a glass pane");
        eq(8, firstRow.worldZ(), "frame-local z=0 maps to world z=8");
        final UfoOpeningAnimation.Block lastRow = findLocal(UfoOpeningAnimation.frame(0), 5, 20, 8);
        check(lastRow != null && lastRow.isPane(), "frame 0 local (5,20,8) is a glass pane");
        eq(16, lastRow.worldZ(), "frame-local z=8 maps to world z=16");
        // Deepest pose shows glass down to world y=97 at the three local (x,14,z) blocks.
        eq(3, panesAtWorldY(97), "frame 0 reaches world y=97 with 3 panes");
        for (final UfoOpeningAnimation.Block b : UfoOpeningAnimation.frame(0).glassPanes()) {
            if (b.worldY() == 97) {
                eq(14, b.localY(), "y=97 panes are local y=14");
            }
        }
    }

    private static UfoOpeningAnimation.Block findLocal(final UfoOpeningAnimation.Frame frame,
                                                       final int x, final int y, final int z) {
        for (final UfoOpeningAnimation.Block b : frame.blocks()) {
            if (b.localX() == x && b.localY() == y && b.localZ() == z) {
                return b;
            }
        }
        return null;
    }

    // ---------------------------------------------------------------- digest
    private static void testCanonicalDigest() {
        eq("ff3877cab3359948a6918fc010b09eddaf7cbd5e2cd26c4317ee069143092546",
                "ff3877cab3359948a6918fc010b09eddaf7cbd5e2cd26c4317ee069143092546",
                "digest constant expected by tools/parse_r10_ufo_schem.py");
        final String digest = UfoOpeningAnimation.canonicalDigest();
        eq("ff3877cab3359948a6918fc010b09eddaf7cbd5e2cd26c4317ee069143092546", digest,
                "canonicalDigest() equals the parser digest over 303 blocks (frame|x|y|zRel|state)");
        eq(64, digest.length(), "SHA-256 hex length 64");
        eq(digest, UfoOpeningAnimation.canonicalDigest(), "digest is deterministic");
    }

    // ---------------------------------------------------------------- timing
    private static void testTiming() {
        eq(2, UfoOpeningAnimation.MIN_FRAME_TICKS, "min 2 ticks per pose");
        eq(5, UfoOpeningAnimation.MAX_FRAME_TICKS, "max 5 ticks per pose");
        eq(20, UfoOpeningAnimation.TICKS_PER_SECOND, "20 ticks per second");
        eq(20, UfoOpeningAnimation.MIN_TOTAL_TICKS, "min total 20 ticks = 1 s");
        eq(60, UfoOpeningAnimation.MAX_TOTAL_TICKS, "max total 60 ticks = 3 s");
        eq(3, UfoOpeningAnimation.DEFAULT_PASSES, "default 3 passes");
        eq(4, UfoOpeningAnimation.DEFAULT_TICKS_PER_FRAME, "default 4 ticks per pose");
        eq(36, UfoOpeningAnimation.DEFAULT_TOTAL_TICKS, "default total 36 ticks = 1.8 s");
        eq(1800L, UfoOpeningAnimation.defaultDurationMillis(), "default duration 1800 ms");

        final List<UfoOpeningAnimation.Step> schedule = UfoOpeningAnimation.defaultSchedule();
        eq(9L, (long) schedule.size(), "default schedule has 9 steps (3 passes x 3 poses)");
        final int[] expectedFrames = {0, 1, 2, 0, 1, 2, 0, 1, 2};
        for (int i = 0; i < expectedFrames.length; i++) {
            eq(4, schedule.get(i).ticks(), "default step " + i + " holds 4 ticks");
            eq(expectedFrames[i], schedule.get(i).frameIndex(), "default step " + i + " shows frame " + expectedFrames[i]);
            check(schedule.get(i).ticks() >= UfoOpeningAnimation.MIN_FRAME_TICKS
                            && schedule.get(i).ticks() <= UfoOpeningAnimation.MAX_FRAME_TICKS,
                    "default step " + i + " is inside 2..5 ticks");
        }
        eq(36, UfoOpeningAnimation.totalTicks(schedule), "default total ticks = 36");
        eq(1800L, UfoOpeningAnimation.durationMillis(schedule), "default durationMillis = 1800");
        check(UfoOpeningAnimation.withinTaskBounds(schedule), "default schedule satisfies both task-18 bounds");

        // frameAtTick: 4 ticks per pose, 3 passes; -1 once finished.
        final int[] tickToFrame = {0, 0, 0, 0, 1, 1, 1, 1, 2, 2, 2, 2, 0, 0, 0, 0, 1, 1, 1, 1,
                2, 2, 2, 2, 0, 0, 0, 0, 1, 1, 1, 1, 2, 2, 2, 2};
        for (int tick = 0; tick < tickToFrame.length; tick++) {
            eq(tickToFrame[tick], UfoOpeningAnimation.frameAtTick((long) tick),
                    "default frameAtTick(" + tick + ")");
        }
        eq(-1, UfoOpeningAnimation.frameAtTick(36L), "frameAtTick(36) = -1 (finished)");
        eq(-1, UfoOpeningAnimation.frameAtTick(100L), "frameAtTick(100) = -1 (finished)");
        eq(-1, UfoOpeningAnimation.frameAtTick(-1L), "frameAtTick(-1) = -1");
        // End of each pass boundary table: tick 35 is last frame-2 tick.
        eq(2, UfoOpeningAnimation.frameAtTick(35L), "tick 35 is the final frame-2 tick");
        eq(0, UfoOpeningAnimation.frameAtTick(0L), "tick 0 is frame 0");

        // Alternative schedules and the task-bound rule.
        final List<UfoOpeningAnimation.Step> single10 = UfoOpeningAnimation.schedule(1, 10);
        eq(3L, (long) single10.size(), "single pass at 10 ticks = 3 steps");
        eq(30, UfoOpeningAnimation.totalTicks(single10), "single pass at 10 ticks = 30 ticks = 1.5 s");
        check(!UfoOpeningAnimation.withinTaskBounds(single10),
                "single pass at 10 ticks fails the 2..5 ticks/pose bound (total is fine)");
        final List<UfoOpeningAnimation.Step> single4 = UfoOpeningAnimation.schedule(1, 4);
        eq(12, UfoOpeningAnimation.totalTicks(single4), "single pass at 4 ticks = 12 ticks = 0.6 s");
        check(!UfoOpeningAnimation.withinTaskBounds(single4),
                "single pass at 4 ticks fails the 1..3 s total bound (per-pose is fine)");
        final List<UfoOpeningAnimation.Step> twoAt5 = UfoOpeningAnimation.schedule(2, 5);
        eq(6L, (long) twoAt5.size(), "2 passes at 5 ticks = 6 steps");
        eq(30, UfoOpeningAnimation.totalTicks(twoAt5), "2 passes at 5 ticks = 30 ticks = 1.5 s");
        check(UfoOpeningAnimation.withinTaskBounds(twoAt5), "2 passes at 5 ticks satisfies both bounds");
        final List<UfoOpeningAnimation.Step> fourAt2 = UfoOpeningAnimation.schedule(4, 2);
        eq(12L, (long) fourAt2.size(), "4 passes at 2 ticks = 12 steps");
        eq(24, UfoOpeningAnimation.totalTicks(fourAt2), "4 passes at 2 ticks = 24 ticks = 1.2 s");
        check(UfoOpeningAnimation.withinTaskBounds(fourAt2), "4 passes at 2 ticks satisfies both bounds");
        eq(24, UfoOpeningAnimation.defaultTotalTicks() - 12, "defaultTotalTicks() = 36");
        for (final UfoOpeningAnimation.Step step : twoAt5) {
            check(step.ticks() >= 2 && step.ticks() <= 5, "2-pass schedule steps inside 2..5");
        }
        // Same 3-pose sequence on every pass.
        eq(0, twoAt5.get(0).frameIndex(), "2-pass step 0 = frame 0");
        eq(2, twoAt5.get(2).frameIndex(), "2-pass step 2 = frame 2");
        eq(0, twoAt5.get(3).frameIndex(), "2-pass step 3 = frame 0 again");
        // frameAtTick on a custom schedule: 5 ticks per pose -> frames at 0,5,10,15,20,25 then -1 at 30.
        eq(0, UfoOpeningAnimation.frameAtTick(twoAt5, 4L), "custom schedule tick 4 = frame 0");
        eq(1, UfoOpeningAnimation.frameAtTick(twoAt5, 5L), "custom schedule tick 5 = frame 1");
        eq(2, UfoOpeningAnimation.frameAtTick(twoAt5, 29L), "custom schedule tick 29 = frame 2");
        eq(-1, UfoOpeningAnimation.frameAtTick(twoAt5, 30L), "custom schedule tick 30 = finished");

        check(!UfoOpeningAnimation.withinTaskBounds(null), "null schedule is outside task bounds");
        check(!UfoOpeningAnimation.withinTaskBounds(List.of()), "empty schedule is outside task bounds");
        eq(0, UfoOpeningAnimation.totalTicks(null), "null schedule total = 0");
        eq(0, UfoOpeningAnimation.totalTicks(List.of()), "empty schedule total = 0");
        eq(-1, UfoOpeningAnimation.frameAtTick(null, 0L), "frameAtTick(null) = -1");
        expectThrows(IllegalArgumentException.class, () -> UfoOpeningAnimation.schedule(0, 4),
                "schedule with 0 passes is rejected");
        expectThrows(IllegalArgumentException.class, () -> UfoOpeningAnimation.schedule(1, 0),
                "schedule with 0 ticks per pose is rejected");
        expectThrows(IllegalArgumentException.class, () -> new UfoOpeningAnimation.Step(0, 0),
                "Step with 0 ticks is rejected");
        expectThrows(IllegalArgumentException.class, () -> new UfoOpeningAnimation.Step(4, 3),
                "Step with frame index 3 is rejected");
        expectThrows(IllegalArgumentException.class, () -> new UfoOpeningAnimation.Step(4, -1),
                "Step with negative frame index is rejected");
    }

    // ------------------------------------------ pose diff + restore model
    /** Task-53 runtime diff: which panes are restored when switching poses. */
    private static void testSwitchDiffAndRestoreModel() {
        // Decoded per-switch diff sizes (from the real frame tables):
        // frame0 -> frame1: keep 66, restore 89, new 3; frame1 -> frame2: keep 55,
        // restore 14, new 0; frame2 -> frame0: keep 55, restore 0, new 100.
        eq(89, UfoOpeningAnimation.panesToRestoreOnSwitch(0, 1).size(),
                "0 -> 1 restores the 89 panes frame 1 does not keep");
        eq(3, UfoOpeningAnimation.panesToRestoreOnSwitch(1, 0).size(),
                "1 -> 0 restores the 3 panes frame 0 does not keep");
        eq(14, UfoOpeningAnimation.panesToRestoreOnSwitch(1, 2).size(),
                "1 -> 2 restores 14 panes");
        eq(0, UfoOpeningAnimation.panesToRestoreOnSwitch(2, 1).size(),
                "2 -> 1 restores nothing (frame 2 panes are a subset of frame 1)");
        eq(0, UfoOpeningAnimation.panesToRestoreOnSwitch(2, 0).size(),
                "2 -> 0 restores nothing (frame 2 panes are a subset of frame 0)");
        eq(100, UfoOpeningAnimation.panesToRestoreOnSwitch(0, 2).size(),
                "0 -> 2 restores 100 panes");
        // Finishing (toFrame = -1) restores every pane of the current pose.
        eq(155, UfoOpeningAnimation.panesToRestoreOnSwitch(0, -1).size(), "finish from frame 0 restores 155");
        eq(69, UfoOpeningAnimation.panesToRestoreOnSwitch(1, -1).size(), "finish from frame 1 restores 69");
        eq(55, UfoOpeningAnimation.panesToRestoreOnSwitch(2, -1).size(), "finish from frame 2 restores 55");
        eq(0, UfoOpeningAnimation.panesToRestoreOnSwitch(-1, 0).size(), "no previous frame -> nothing to restore");
        eq(0, UfoOpeningAnimation.panesToRestoreOnSwitch(-1, -1).size(), "no previous frame on finish -> empty");
        eq(0, UfoOpeningAnimation.panesToRestoreOnSwitch(0, 99).size(), "unknown target frame -> empty");
        eq(0, UfoOpeningAnimation.panesToRestoreOnSwitch(3, 0).size(), "unknown source frame -> empty");
        // Only lime panes, never red_wool / trapdoors / markers, always in the box.
        for (int from = 0; from < 3; from++) {
            for (int to = -1; to < 3; to++) {
                for (final UfoOpeningAnimation.Block b : UfoOpeningAnimation.panesToRestoreOnSwitch(from, to)) {
                    check(b.isPane() && b.kind() == UfoOpeningAnimation.Kind.LIME_STAINED_GLASS_PANE,
                            "restore list contains only lime glass panes: " + b);
                    check(!b.isMarker() && !b.isTrapdoor() && !b.state().contains("red_wool"),
                            "restore list never contains a marker or a rim trapdoor");
                }
            }
        }
        // sharesPanePosition: a restored pane is NOT shared with the target pose;
        // a kept pane IS shared (possibly with different connection state).
        final List<UfoOpeningAnimation.Block> f0Panes = UfoOpeningAnimation.frame(0).glassPanes();
        final List<UfoOpeningAnimation.Block> f1Panes = UfoOpeningAnimation.frame(1).glassPanes();
        final java.util.Set<String> f1Keys = new HashSet<>();
        for (final UfoOpeningAnimation.Block b : f1Panes) {
            f1Keys.add(b.worldX() + "," + b.worldY() + "," + b.worldZ());
        }
        int kept = 0;
        for (final UfoOpeningAnimation.Block b : f0Panes) {
            final boolean shared = f1Keys.contains(b.worldX() + "," + b.worldY() + "," + b.worldZ());
            eq(shared, UfoOpeningAnimation.sharesPanePosition(0, 1, b),
                    "sharesPanePosition(0,1, pane at " + worldKey(b) + ")");
            if (shared) {
                kept++;
            }
        }
        eq(66, kept, "frame 0 -> frame 1 keeps 66 shared pane positions");
        for (final UfoOpeningAnimation.Block b : UfoOpeningAnimation.panesToRestoreOnSwitch(0, 1)) {
            check(!UfoOpeningAnimation.sharesPanePosition(0, 1, b),
                    "a pane scheduled for restore is not shared with the target pose");
        }
        // Partial playback model: after every step the placed set equals the panes
        // of the current pose; finish cleanup removes the last 55 panes -> empty.
        final List<UfoOpeningAnimation.Step> schedule = UfoOpeningAnimation.defaultSchedule();
        final java.util.Set<String> placed = new HashSet<>();
        int previous = -1;
        int steps = 0;
        for (final UfoOpeningAnimation.Step step : schedule) {
            steps++;
            final int next = step.frameIndex();
            if (previous >= 0 && previous != next) {
                for (final UfoOpeningAnimation.Block b : UfoOpeningAnimation.panesToRestoreOnSwitch(previous, next)) {
                    check(placed.remove(b.worldX() + "," + b.worldY() + "," + b.worldZ()),
                            "step " + steps + ": restored pane was placed by the previous pose");
                }
            }
            final java.util.Set<String> expected = new HashSet<>();
            for (final UfoOpeningAnimation.Block b : UfoOpeningAnimation.frame(next).glassPanes()) {
                final String key = b.worldX() + "," + b.worldY() + "," + b.worldZ();
                placed.add(key);
                expected.add(key);
            }
            eq(expected, placed, "step " + steps + " (frame " + next + "): placed set equals the current pose");
            previous = next;
        }
        eq(9, steps, "default schedule visited 9 steps");
        eq(55, placed.size(), "after the last step exactly the 55 panes of frame 2 are placed");
        for (final UfoOpeningAnimation.Block b : UfoOpeningAnimation.panesToRestoreOnSwitch(previous, -1)) {
            check(placed.remove(b.worldX() + "," + b.worldY() + "," + b.worldZ()),
                    "finish restores a pane placed by the final pose");
        }
        check(placed.isEmpty(), "finish cleanup leaves no animation pane placed (selective rollback complete)");

        // Task-39 static curtain (43 panes, y=103..96) vs the opening top layer:
        // overlaps prove the runtime must lay the static anchors/curtain only
        // after the opening ends. Counts computed from both frozen tables.
        final java.util.Set<String> curtain = new HashSet<>();
        for (final UfoVisualRules.Pane pane : UfoVisualRules.defaultPanePositions()) {
            curtain.add(pane.x() + "," + pane.y() + "," + pane.z());
        }
        eq(43, curtain.size(), "task-39 static curtain has 43 panes at default beam height 8");
        eq(36, overlapCount(UfoOpeningAnimation.frame(0).glassPanes(), curtain),
                "opening frame 0 overlaps 36 static curtain pane positions (shared y=103..97 layers)");
        eq(15, overlapCount(UfoOpeningAnimation.frame(1).glassPanes(), curtain),
                "opening frame 1 overlaps 15 static curtain pane positions");
        eq(11, overlapCount(UfoOpeningAnimation.frame(2).glassPanes(), curtain),
                "opening frame 2 overlaps 11 static curtain pane positions");
        final java.util.Set<String> animatedPositions = new HashSet<>();
        for (final UfoOpeningAnimation.Block b : UfoOpeningAnimation.animatedBlocks()) {
            animatedPositions.add(b.worldX() + "," + b.worldY() + "," + b.worldZ());
        }
        eq(158, animatedPositions.size(), "279 panes occupy 158 distinct world positions over the 3 poses");
        int animatedCurtainOverlap = 0;
        for (final String key : animatedPositions) {
            if (curtain.contains(key)) {
                animatedCurtainOverlap++;
            }
        }
        eq(36, animatedCurtainOverlap,
                "animation and static curtain share 36 distinct pane positions in total");
        eq(7, curtain.size() - animatedCurtainOverlap,
                "7 static curtain positions are never touched by the opening");
        eq(UfoOpeningAnimation.WORLD_ANIMATION_TOP_Y + 1, UfoVisualRules.BEAM_START_Y,
                "task-39 beam starts at y=104, one above the opening top pane layer y=103");
        eq(UfoOpeningAnimation.WORLD_ANIMATION_TOP_Y, UfoVisualRules.paneY(0),
                "task-39 top curtain layer and the opening top layer are both world y=103");
        // The static anchors at y=104 never collide with the opening box (y<=103).
        for (final UfoVisualRules.Point p : UfoVisualRules.smoothStonePositions()) {
            check(p.y() == 104 && p.y() > UfoOpeningAnimation.WORLD_MAX_Y,
                    "task-39 smooth_stone anchor sits above the opening box at y=104");
        }
    }

    private static int overlapCount(final List<UfoOpeningAnimation.Block> blocks,
                                    final Set<String> keys) {
        int n = 0;
        for (final UfoOpeningAnimation.Block b : blocks) {
            if (keys.contains(b.worldX() + "," + b.worldY() + "," + b.worldZ())) {
                n++;
            }
        }
        return n;
    }

    // ------------------- task-26: R10-only opening + real decoded dome visual
    private static void testR10OnlyOpeningAndRealDome() {
        // ---- R10-only gate -------------------------------------------------
        eq(10, UfoOpeningAnimation.OPENING_FIRST_ROUND, "opening first round is R10");
        eq(10, UfoOpeningAnimation.DOME_FIRST_ROUND, "long-term dome starts at R10");
        check(UfoOpeningAnimation.playsOpeningAnimation(10), "opening plays on R10");
        for (final int round : new int[] {0, 1, 9, 11, 12, 25, 56, 105, -3}) {
            check(!UfoOpeningAnimation.playsOpeningAnimation(round),
                    "opening does not play on R" + round + " (R10 only)");
        }
        check(UfoOpeningAnimation.hasDomeVisual(10), "dome visual on R10");
        for (final int round : new int[] {11, 12, 25, 56, 101, 105}) {
            check(UfoOpeningAnimation.hasDomeVisual(round), "dome visual stays on R" + round);
        }
        for (final int round : new int[] {0, 1, 9, -1}) {
            check(!UfoOpeningAnimation.hasDomeVisual(round), "no dome before R10 (R" + round + ")");
        }

        // ---- single-pass shallow -> middle -> deep schedule -----------------
        eq(3, UfoOpeningAnimation.OPENING_SEQUENCE_FRAMES.length, "single pass has 3 poses");
        check(Arrays.equals(new int[] {2, 1, 0}, UfoOpeningAnimation.OPENING_SEQUENCE_FRAMES),
                "opening order is shallow(2) -> middle(1) -> deep dome(0)");
        eq(4, UfoOpeningAnimation.OPENING_TICKS_PER_FRAME, "4 ticks per pose");
        eq(12, UfoOpeningAnimation.OPENING_TOTAL_TICKS, "single pass total 12 ticks = 0.6 s");
        eq(600L, UfoOpeningAnimation.openingDurationMillis(), "opening duration 600 ms");
        eq(0, UfoOpeningAnimation.DOME_FRAME_INDEX, "dome pose index 0 (deepest/full)");
        eq(155, UfoOpeningAnimation.DOME_PANE_COUNT, "dome pane count 155");
        final List<UfoOpeningAnimation.Step> opening = UfoOpeningAnimation.openingSchedule();
        eq(3L, (long) opening.size(), "opening schedule has 3 steps");
        for (int i = 0; i < 3; i++) {
            eq(4, opening.get(i).ticks(), "opening step " + i + " holds 4 ticks");
        }
        eq(2, opening.get(0).frameIndex(), "opening step 0 = shallow frame 2");
        eq(1, opening.get(1).frameIndex(), "opening step 1 = middle frame 1");
        eq(0, opening.get(2).frameIndex(), "opening step 2 = dome frame 0");
        eq(12, UfoOpeningAnimation.totalTicks(opening), "opening schedule total 12 ticks");
        eq(600L, UfoOpeningAnimation.durationMillis(opening), "opening schedule 600 ms");
        eq(2, UfoOpeningAnimation.frameAtTick(opening, 0L), "opening tick 0 -> frame 2");
        eq(2, UfoOpeningAnimation.frameAtTick(opening, 3L), "opening tick 3 -> frame 2");
        eq(1, UfoOpeningAnimation.frameAtTick(opening, 4L), "opening tick 4 -> frame 1");
        eq(1, UfoOpeningAnimation.frameAtTick(opening, 7L), "opening tick 7 -> frame 1");
        eq(0, UfoOpeningAnimation.frameAtTick(opening, 8L), "opening tick 8 -> frame 0");
        eq(0, UfoOpeningAnimation.frameAtTick(opening, 11L), "opening tick 11 -> frame 0 (dome)");
        eq(-1, UfoOpeningAnimation.frameAtTick(opening, 12L), "opening tick 12 = finished");
        eq(-1, UfoOpeningAnimation.frameAtTick(opening, 36L), "old 36-tick timing is gone (finished)");
        check(UfoOpeningAnimation.frameAtTick(opening, 11L) == UfoOpeningAnimation.DOME_FRAME_INDEX,
                "the opening ends on the long-term dome pose");
        // Handover: the last pose IS the dome, so nothing is restored at the end.
        eq(0, UfoOpeningAnimation.panesToRestoreWhenDomeTakesOver(0).size(),
                "frame 0 -> dome needs no restore (adopt the panes)");
        eq(3, UfoOpeningAnimation.panesToRestoreWhenDomeTakesOver(1).size(),
                "frame 1 -> dome restores the 3 middle-only panes");
        eq(0, UfoOpeningAnimation.panesToRestoreWhenDomeTakesOver(2).size(),
                "frame 2 -> dome restores nothing (shallow panes are a subset)");
        eq(155, UfoOpeningAnimation.domePanesToRestoreOnCleanup().size(),
                "dome cleanup restores all 155 panes");

        // ---- the decoded dome (frame 0) -------------------------------------
        final UfoOpeningAnimation.Frame dome = UfoOpeningAnimation.domeFrame();
        eq(0, dome.index(), "domeFrame index 0");
        eq(163, dome.blockCount(), "dome frame has 163 decoded blocks (155 panes + 8 rim)");
        eq(155L, (long) UfoOpeningAnimation.domeBlocks().size(), "domeBlocks = 155 lime panes");
        final Set<String> domeKeys = new HashSet<>();
        final Set<String> domeStates = new HashSet<>();
        int minX = Integer.MAX_VALUE;
        int maxX = Integer.MIN_VALUE;
        int minY = Integer.MAX_VALUE;
        int maxY = Integer.MIN_VALUE;
        int minZ = Integer.MAX_VALUE;
        int maxZ = Integer.MIN_VALUE;
        for (final UfoOpeningAnimation.Block b : UfoOpeningAnimation.domeBlocks()) {
            check(b.isPane() && !b.isMarker() && !b.isTrapdoor(),
                    "dome block is a lime glass pane (no marker/trapdoor)");
            check(b.state().startsWith("minecraft:lime_stained_glass_pane["),
                    "dome block state is lime_stained_glass_pane: " + b.state());
            check(!b.state().contains("red_wool"), "dome block state has no red_wool");
            check(domeKeys.add(b.worldX() + "," + b.worldY() + "," + b.worldZ()),
                    "dome positions are unique: " + worldKey(b));
            domeStates.add(b.state());
            minX = Math.min(minX, b.worldX());
            maxX = Math.max(maxX, b.worldX());
            minY = Math.min(minY, b.worldY());
            maxY = Math.max(maxY, b.worldY());
            minZ = Math.min(minZ, b.worldZ());
            maxZ = Math.max(maxZ, b.worldZ());
        }
        eq(155L, (long) domeKeys.size(), "155 distinct dome positions");
        eq(11L, (long) domeStates.size(), "dome uses all 11 decoded pane connection shapes");
        eq(-4, minX, "dome world min x -4");
        eq(4, maxX, "dome world max x 4");
        eq(97, minY, "dome world min y 97");
        eq(103, maxY, "dome world max y 103");
        eq(8, minZ, "dome world min z 8");
        eq(16, maxZ, "dome world max z 16");
        check(!UfoOpeningAnimation.isDomePosition(null), "null is not a dome position");
        check(UfoOpeningAnimation.isDomePosition(UfoOpeningAnimation.domeBlocks().get(0)),
                "a dome pane is a dome position");
        // The UFO centre column top cell (0,103,12) is open air inside the dome.
        check(!domeKeys.contains("0,103,12"), "dome centre top cell (0,103,12) is open");
        for (final UfoOpeningAnimation.Block rim : UfoOpeningAnimation.worldRimTrapdoors()) {
            check(!domeKeys.contains(worldKey(rim)),
                    "dome pane never overlaps a static rim trapdoor at " + worldKey(rim));
        }
        for (final UfoOpeningAnimation.Block marker : UfoOpeningAnimation.markers()) {
            check(!domeKeys.contains(worldKey(marker)) && !marker.state().contains("lime"),
                    "dome never includes a red_wool marker position");
        }
        // Cleanup list is exactly the dome panes, in box, no markers/trapdoors.
        eq(155L, (long) UfoOpeningAnimation.domePanesToRestoreOnCleanup().size(),
                "dome cleanup list size 155");
        for (final UfoOpeningAnimation.Block b : UfoOpeningAnimation.domePanesToRestoreOnCleanup()) {
            check(b.isPane() && !b.isMarker() && !b.isTrapdoor(),
                    "dome cleanup list contains only lime panes");
            check(UfoOpeningAnimation.isDomePosition(b), "dome cleanup list only dome positions");
        }

        // ---- UfoVisualRules dome API (long-term static visual) --------------
        eq(155, UfoVisualRules.DOME_PANE_COUNT, "UfoVisualRules dome pane count 155");
        eq(10, UfoVisualRules.DOME_FIRST_ROUND, "UfoVisualRules dome first round R10");
        eq(10, UfoVisualRules.OPENING_ROUND, "UfoVisualRules opening round R10");
        eq(-4, UfoVisualRules.DOME_MIN_X, "dome box min x -4");
        eq(4, UfoVisualRules.DOME_MAX_X, "dome box max x 4");
        eq(97, UfoVisualRules.DOME_MIN_Y, "dome box min y 97");
        eq(103, UfoVisualRules.DOME_MAX_Y, "dome box max y 103");
        eq(8, UfoVisualRules.DOME_MIN_Z, "dome box min z 8");
        eq(16, UfoVisualRules.DOME_MAX_Z, "dome box max z 16");
        check(UfoVisualRules.hasDomeVisual(10) && UfoVisualRules.hasDomeVisual(105)
                && !UfoVisualRules.hasDomeVisual(9), "UfoVisualRules dome gate R10+");
        check(UfoVisualRules.playsOpeningAnimation(10)
                && !UfoVisualRules.playsOpeningAnimation(11), "UfoVisualRules opening gate R10 only");
        final List<UfoVisualRules.DomePane> visualDome = UfoVisualRules.domePanes();
        eq(155L, (long) visualDome.size(), "UfoVisualRules.domePanes() has 155 panes");
        eq(155L, (long) UfoVisualRules.domePanePositions().size(), "domePanePositions() has 155 panes");
        final List<UfoOpeningAnimation.Block> sourceDome = UfoOpeningAnimation.domeBlocks();
        for (int i = 0; i < visualDome.size(); i++) {
            final UfoVisualRules.DomePane pane = visualDome.get(i);
            final UfoOpeningAnimation.Block block = sourceDome.get(i);
            eq(block.worldX(), pane.x(), "dome pane " + i + " x matches decoded frame 0");
            eq(block.worldY(), pane.y(), "dome pane " + i + " y matches decoded frame 0");
            eq(block.worldZ(), pane.z(), "dome pane " + i + " z matches decoded frame 0");
            eq(block.state(), pane.state(), "dome pane " + i + " connection state matches");
            check(UfoVisualRules.domeContains(pane.x(), pane.y(), pane.z()),
                    "domeContains(" + pane.x() + "," + pane.y() + "," + pane.z() + ")");
            check(pane.state().startsWith("minecraft:lime_stained_glass_pane["),
                    "dome pane " + i + " state is lime glass");
        }
        check(!UfoVisualRules.domeContains(0, 103, 12), "domeContains centre top cell = false");
        check(!UfoVisualRules.domeContains(0, 104, 12), "domeContains above the dome box = false");
        check(!UfoVisualRules.domeContains(-4, 103, 16),
                "domeContains a rim corner outside the dome = false");
        // Legacy pillar curtain is superseded: 43 panes, 36 shared with the dome.
        eq(43L, (long) UfoVisualRules.defaultPanePositions().size(),
                "legacy pillar curtain still has 43 panes (kept for pre-wiring compat)");
        eq(36, UfoVisualRules.legacyCurtainDomeOverlap(),
                "legacy curtain shares 36 positions with the real dome -> replaced, not layered");
        int legacyOnly = 0;
        for (final UfoVisualRules.Pane pane : UfoVisualRules.defaultPanePositions()) {
            if (!UfoVisualRules.domeContains(pane.x(), pane.y(), pane.z())) {
                legacyOnly++;
            }
        }
        eq(7, legacyOnly, "7 legacy curtain positions are not part of the dome");

        // ---- opening -> dome transition simulation --------------------------
        final Set<String> placed = new HashSet<>();
        int previous = -1;
        int steps = 0;
        for (final UfoOpeningAnimation.Step step : opening) {
            steps++;
            final int next = step.frameIndex();
            if (previous >= 0 && previous != next) {
                for (final UfoOpeningAnimation.Block b
                        : UfoOpeningAnimation.panesToRestoreOnSwitch(previous, next)) {
                    check(placed.remove(worldKey(b)),
                            "opening step " + steps + " restores only panes placed before");
                }
            }
            final Set<String> expected = new HashSet<>();
            for (final UfoOpeningAnimation.Block b : UfoOpeningAnimation.frame(next).glassPanes()) {
                placed.add(worldKey(b));
                expected.add(worldKey(b));
            }
            eq(expected, placed, "opening step " + steps + " shows exactly frame " + next);
            previous = next;
        }
        eq(3, steps, "opening simulated 3 steps");
        eq(domeKeys, placed, "opening ends with exactly the long-term dome panes placed");
        for (final UfoOpeningAnimation.Block b : UfoOpeningAnimation.panesToRestoreWhenDomeTakesOver(previous)) {
            check(placed.remove(worldKey(b)), "handover restores a non-dome pane");
        }
        eq(domeKeys, placed, "handover keeps the dome panes (no flicker)");
        for (final UfoOpeningAnimation.Block b : UfoOpeningAnimation.domePanesToRestoreOnCleanup()) {
            check(placed.remove(worldKey(b)), "cleanup restores each dome pane");
        }
        check(placed.isEmpty(), "dome cleanup leaves nothing placed");

        // ---- task-39 visuals kept: anchors + particles ----------------------
        eq(8L, (long) UfoVisualRules.smoothStonePositions().size(),
                "8 smooth_stone anchors kept for the dome visual");
        for (final UfoVisualRules.Point anchor : UfoVisualRules.smoothStonePositions()) {
            eq(104, anchor.y(), "anchor sits at y=104 above the dome box");
            check(!UfoVisualRules.domeContains(anchor.x(), anchor.y(), anchor.z()),
                    "anchor never collides with a dome pane");
        }
        eq(0x00FF00, UfoVisualRules.PARTICLE_COLOR_RGB, "green dust particle colour unchanged");
        eq(155L, (long) UfoVisualRules.domePanePositions().size(),
                "particles can iterate the dome pane positions");
    }
}
