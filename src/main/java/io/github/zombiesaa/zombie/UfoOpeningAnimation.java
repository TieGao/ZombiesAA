package io.github.zombiesaa.zombie;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;

/**
 * R10 UFO opening model (pure JDK, no Bukkit): lime glass growth per warning
 * sound + inside-out stone hatch opening above y=103.
 *
 * <h2>2026-12-25 rework (user spec)</h2>
 * User spec (verbatim):
 * <ul>
 *   <li>「平滑石和普通石头会有由内向外的展开动画」</li>
 *   <li>「每响一次警告 玻璃长出来一段」(earlier live feedback: 「玻璃长的太快了」)</li>
 *   <li>「中间的石头从中心向四周均匀开启 露出UFO黑色出口」</li>
 *   <li>「UFO的石头在y=103之上 这里几乎没有别的干扰」</li>
 *   <li>「你应该能看到十字架的平滑石头 这是出口的明显特征」</li>
 * </ul>
 * Pristine AA capture ({@code 03_地图与玩法/外星游乐园.zip}, DataVersion 4903)
 * block-probed facts behind this model:
 * <ul>
 *   <li><b>Exit hatch at {@code y=105}</b> (above y=103): exactly
 *       {@link #HATCH_BLOCK_COUNT} = 45 solid blocks inside the dispenser
 *       ring, centred at {@code (0,105,12)}:
 *       <ul>
 *         <li>{@link #HATCH_SMOOTH_STONE_COUNT} = 13 {@code smooth_stone}
 *             blocks forming the <b>+ cross landmark</b> ({@code dx == 0 ||
 *             dz == 0});</li>
 *         <li>{@link #HATCH_STONE_COUNT} = 32 {@code stone} blocks in four
 *             symmetric quadrant petals ({@code dx != 0 && dz != 0}, 8 per
 *             quadrant).</li>
 *       </ul>
 *       The 45 footprint is {@code |dx| <= 3, |dz| <= 3} minus the four outer
 *       corners {@code (±3,±3)} (which are ring dispensers).</li>
 *   <li><b>Black exit at {@code y=107}</b>: those exact same 45 {@code (x,z)}
 *       columns hold {@code black_wool} at y=107 (45 blocks), with y=106 an
 *       air cavity between hatch and black wool (only the map's two barriers
 *       at {@code (-2,15)} and {@code (2,15)} aside). The plugin never places
 *       or removes {@code black_wool}: opening the y=105 hatch uncovers it.</li>
 *   <li><b>Glass dome below/at y=103</b>: from schematic
 *       {@code r10dymaticopen.schem} frame 0 — 155 lime stained-glass panes at
 *       world x -4..4, y 97..103, z 8..16 (top ring y=103 hangs under the 8
 *       existing iron trapdoors; centre of the ring shell is hollow).</li>
 * </ul>
 *
 * <h2>Glass: one segment per warning sound</h2>
 * {@link ElderGuardianWarningSequence} plays 15 UFO warning sounds on R10 at
 * ticks {@code 0,5,10, 40,45,50, 80,85,90, 120,125,130, 160,165,170}
 * ({@link #GLASS_SEGMENT_COUNT} = 15). Each sound grows one glass segment via
 * {@link #glassGrowthStep(int)}; segments are disjoint and strictly additive
 * (a growing segment never removes an earlier pane, so no mid-growth restore
 * flicker). Order is top rim y=103 down to bottom tip y=97; inside each Y
 * layer panes are interleaved across four diagonal 90° sectors so every
 * segment grows evenly around the whole ring rather than one side at a time.
 * Segment sizes are 10 or 11 (cumulative {@code floor(155*k/15)}), reaching
 * all 155 frame-0 panes on sound #15 at tick 170.
 *
 * <h2>Hatch: one 3-block step per warning sound (synced with glass)</h2>
 * The same 15 warning sounds also drive the y=105 hatch, so glass growth and
 * hatch opening advance together on every sound (no independent tick timer):
 * {@link #HATCH_STEP_COUNT} = 15 steps × {@link #HATCH_BLOCKS_PER_STEP} = 3
 * cells = {@link #HATCH_BLOCK_COUNT} = 45. Both {@code smooth_stone} (cross)
 * and {@code stone} (petals) are interleaved by distance: cells are ordered
 * by increasing squared radius {@code d2 = dx*dx + dz*dz} from {@code (0,12)}
 * ({@code 0,1,2,4,5,8,9,10,13}), and within each radius ring they are opened
 * as opposite pairs around the centre first (angle-sorted, then
 * {@code 0, n/2, 1, n/2+1, ...}), so every step spreads evenly around the
 * hatch instead of clearing one side or one material first. Step k (1..15) is
 * applied by {@link #hatchStep(int)} on warning sound k: sound #1 (tick 0)
 * opens the centre cell plus the two opposite cross arms (3 cells), ..., and
 * sound #15 (tick 170) opens the last 3 outer cells — all 45 hatch cells are
 * then air and the y=107 black exit is fully exposed, 30 ticks before R10
 * wave0 (200). After opening, the glass dome and open hatch stay as the R10+
 * UFO visual until round/session cleanup restores the recorded original blocks.
 *
 * <h2>Round gating & provenance</h2>
 * Opening animation and UFO warning remain <b>R10-only</b>
 * ({@link #playsOpeningAnimation(int)}, unchanged user decision 2026-12-21);
 * R11+ keeps UFO airdrops and shows the already-open static UFO (full glass
 * dome + open y=105 hatch, no animation, no warning).
 *
 * Decoded source: {@code r10dymaticopen.schem} (783 B gzip, Sponge v3,
 * DataVersion 4903, 11×21×40, palette 14, 3 poses along Z with red_wool markers
 * and 8 static iron trapdoors per pose). Generated tables below are emitted by
 * {@code tools/parse_r10_ufo_schem.py} and verified by {@link #canonicalDigest()}
 * against {@link #FRAME_DATA_SHA256}. {@link #markers()} (red_wool) and the 8
 * rim iron trapdoors are never placed. World mapping of the schematic:
 * {@code worldX = localX - 5}, {@code worldY = localY + 83},
 * {@code worldZ = frameLocalZ + 8}. This class touches no Bukkit/world state.
 */
public final class UfoOpeningAnimation {
    private UfoOpeningAnimation() {
    }

    // ------------------------------------------------------------ provenance
    /** File name of the WorldEdit schematic. */
    public static final String SCHEMATIC_FILE = "r10dymaticopen.schem";
    /** gzip size of the schematic in bytes. */
    public static final int GZIP_BYTES = 783;
    /** SHA-256 of the gzip file bytes. */
    public static final String GZIP_SHA256 = "78b756f4738993523fcce723cb55f8cae13c21a916f9b15b0a90ff5124f8446b";
    /** Size of the uncompressed NBT payload in bytes. */
    public static final int NBT_BYTES = 10_880;
    /** SHA-256 of the uncompressed NBT payload. */
    public static final String NBT_SHA256 = "ee5b638f52598cfa13add03a6d76460376519be0935990a4793db0c59257514c";
    public static final int SPONGE_VERSION = 3;
    public static final int DATA_VERSION = 4903;
    public static final int SCHEMATIC_WIDTH = 11;
    public static final int SCHEMATIC_HEIGHT = 21;
    public static final int SCHEMATIC_LENGTH = 40;
    /** Total block entries in the varint BlockData (= 11 × 21 × 40). */
    public static final int SCHEMATIC_BLOCK_COUNT = 9240;
    /** Air entries in the varint BlockData. */
    public static final int SCHEMATIC_AIR_COUNT = 8934;
    /** Palette entries: air + red_wool + 11 pane shapes + iron_trapdoor. */
    public static final int PALETTE_SIZE = 14;
    /** Distinct lime_stained_glass_pane connection shapes used (palette 2..12). */
    public static final int PANE_SHAPE_COUNT = 11;

    // ----------------------------------------------------------- frame layout
    /** Three decoded poses. */
    public static final int FRAME_COUNT = 3;
    /** Z slices per pose: frame-local z 0..8. */
    public static final int FRAME_DEPTH = 9;
    /** Z distance between pose origins: 9 content + 5 air + 1 marker = 15. */
    public static final int FRAME_STRIDE = 15;
    /** Schematic z of each pose's first slice: {0, 15, 30}. */
    public static final int[] FRAME_Z_STARTS = {0, 15, 30};
    /** Number of red_wool marker blocks (one trailing each pose). */
    public static final int MARKER_COUNT = 3;
    /** Schematic-local x of every red_wool marker. */
    public static final int MARKER_LOCAL_X = 10;
    /** Schematic-local y of every red_wool marker (below the content, y 14..20). */
    public static final int MARKER_LOCAL_Y = 13;
    /** Schematic z of the three red_wool markers: {9, 24, 39} = start + 9. */
    public static final int[] MARKER_Z = {9, 24, 39};
    /** Exact state string of the marker blocks (never placed). */
    public static final String RED_WOOL_STATE = "minecraft:red_wool";
    /** Frame-local z offset of each pose's red_wool marker. */
    public static final int MARKER_FRAME_Z = 9;

    /** Content bounds of every pose in schematic-local coordinates. */
    public static final int CONTENT_MIN_LOCAL_X = 1;
    public static final int CONTENT_MAX_LOCAL_X = 9;
    public static final int CONTENT_MIN_LOCAL_Y = 14;
    public static final int CONTENT_MAX_LOCAL_Y = 20;
    public static final int CONTENT_MIN_FRAME_Z = 0;
    public static final int CONTENT_MAX_FRAME_Z = 8;

    /** Per-frame decoded block totals: 163 / 77 / 63. */
    public static final int[] FRAME_BLOCK_COUNTS = {163, 77, 63};
    /** Per-frame lime glass pane counts (animated blocks): 155 / 69 / 55. */
    public static final int[] FRAME_PANE_COUNTS = {155, 69, 55};
    /** Per-frame rim iron trapdoor counts (static, already in the world): 8 / 8 / 8. */
    public static final int[] FRAME_TRAPDOOR_COUNTS = {8, 8, 8};
    /** Total animated lime-glass blocks across the three poses (155 + 69 + 55). */
    public static final int TOTAL_PANE_BLOCKS = 279;
    /** Total decoded frame blocks across the three poses (163 + 77 + 63). */
    public static final int TOTAL_FRAME_BLOCKS = 303;

    // ---------------------------------------------------------- world mapping
    /** world x = schematic-local x + this offset (local x=5 -> world centre x=0). */
    public static final int WORLD_X_OFFSET = -5;
    /** world y = schematic-local y + this offset (local y=20 -> world y=103; local y=14 -> y=97). */
    public static final int WORLD_Y_OFFSET = 83;
    /** world z = frame-local z + this base (frame-local z 0..8 -> world z 8..16). */
    public static final int WORLD_Z_BASE = 8;
    /** Central UFO axis: world x = 0 and world z = 12 (schematic local x=5, frame-local z=4). */
    public static final int WORLD_UFO_CENTER_X = 0;
    public static final int WORLD_UFO_CENTER_Z = 12;
    /** The original UFO bottom block at world (0, 105, 12) is smooth_stone. */
    public static final int WORLD_UFO_BOTTOM_Y = 105;
    /** Top animation layer (schematic local y=20) is world y=103, one below the y=104 bottom ring. */
    public static final int WORLD_ANIMATION_TOP_Y = 103;
    /** World bounds touched by animation content (glass panes): x -4..4, y 97..103, z 8..16. */
    public static final int WORLD_MIN_X = -4;
    public static final int WORLD_MAX_X = 4;
    public static final int WORLD_MIN_Y = 97;
    public static final int WORLD_MAX_Y = 103;
    public static final int WORLD_MIN_Z = 8;
    public static final int WORLD_MAX_Z = 16;

    // ------------------------------------------- 2026-12-25 opening timing & hatch
    /** Minecraft ticks per second (20 -> 1 tick = 50 ms). */
    public static final int TICKS_PER_SECOND = 20;

    /** Exit hatch block layer (above y=103): smooth_stone cross + stone petals. */
    public static final int HATCH_Y = 105;
    /** Black exit layer in the map (black_wool disc directly above the hatch): never touched by plugin. */
    public static final int BLACK_EXIT_Y = 107;
    /** Chebyshev radius of the hatch inside the surrounding dispenser ring (|dx|,|dz| <= 3). */
    public static final int HATCH_HALF_EXTENT = 3;
    /** Hatch footprint block count: 49 square cells minus 4 corner dispensers = 45. */
    public static final int HATCH_BLOCK_COUNT = 45;
    /** Smooth stone cross landmark count (dx == 0 or dz == 0 inside the footprint). */
    public static final int HATCH_SMOOTH_STONE_COUNT = 13;
    /** Normal stone petal count (dx != 0 and dz != 0 inside the footprint: 4 petals × 8). */
    public static final int HATCH_STONE_COUNT = 32;
    /** Hatch opening steps = exact number of UFO warning sounds (15: one step per sound, synced with glass). */
    public static final int HATCH_STEP_COUNT = ElderGuardianWarningSequence.TOTAL_SOUNDS;
    /** Hatch cells opened by one warning sound: 45 / 15 = 3. */
    public static final int HATCH_BLOCKS_PER_STEP = HATCH_BLOCK_COUNT / HATCH_STEP_COUNT;
    /** Squared radii from centre (0,12) used to order the 45 hatch cells inside -> outside. */
    public static final List<Integer> HATCH_RADII_SQ =
            List.of(0, 1, 2, 4, 5, 8, 9, 10, 13);

    /** Glass growth segments = exact number of UFO warning sounds (15: one segment per sound). */
    public static final int GLASS_SEGMENT_COUNT = ElderGuardianWarningSequence.TOTAL_SOUNDS;
    /**
     * Tick at which the opening finishes and adopts the grown dome + open hatch
     * as static R10+ visual: one tick after the last warning sound
     * ({@link ElderGuardianWarningSequence#LEAD_TICKS} = 170) so sound #15 has
     * already placed segment #15. Wave0 stays at tick 200 (29 ticks later).
     */
    public static final int OPENING_FINISH_TICK = ElderGuardianWarningSequence.LEAD_TICKS + 1;

    /** Material name of the cross blocks at y=105. */
    public static final String HATCH_SMOOTH_STONE_MATERIAL = "smooth_stone";
    /** Material name of the petal blocks at y=105. */
    public static final String HATCH_STONE_MATERIAL = "stone";

    // ------------------------------------- R10-only opening + long-term dome
    /** The opening animation plays only when the central UFO first opens: R10. */
    public static final int OPENING_FIRST_ROUND = UfoDropRules.FROM_ROUND;
    /** R10+ every round keeps the real glass dome as its long-term visual. */
    public static final int DOME_FIRST_ROUND = UfoDropRules.FROM_ROUND;
    /** Final / long-term glass dome pose: full frame 0. */
    public static final int DOME_FRAME_INDEX = 0;
    /** Full glass dome pane count (frame 0): 155 lime glass panes. */
    public static final int DOME_PANE_COUNT = FRAME_PANE_COUNTS[DOME_FRAME_INDEX];
    /** Lowest / highest world y of the static dome (world y 97..103). */
    public static final int DOME_MIN_WORLD_Y = WORLD_MIN_Y;
    public static final int DOME_MAX_WORLD_Y = WORLD_MAX_Y;

    /** What a decoded block is: animated glass pane, static rim trapdoor, or red_wool marker. */
    public enum Kind {
        /** Animated content: place/restore these with setSessionBlock. */
        LIME_STAINED_GLASS_PANE,
        /** Static rim (already in the world, identical in every frame): recorded, never toggled. */
        IRON_TRAPDOOR,
        /** Hypixel red_wool frame marker: stripped, never placed. */
        RED_WOOL_MARKER
    }

    /**
     * One decoded block. Coordinates are schematic-local ({@code localX} 0..10,
     * {@code localY} 0..20, {@code localZ} = frame-local z 0..8; for the
     * red_wool markers {@code localZ} is {@link #MARKER_FRAME_Z} = 9) plus
     * ready-to-use world coordinates for frame blocks.
     */
    public record Block(int frame, int localX, int localY, int localZ, Kind kind, String state) {
        public Block {
            if (kind == null || state == null || state.isEmpty()) {
                throw new IllegalArgumentException("kind/state required");
            }
            if (frame < 0 || frame >= FRAME_COUNT) {
                throw new IllegalArgumentException("frame out of range: " + frame);
            }
        }

        /** World x = local x - 5 (both slime frame block and marker; markers are never placed). */
        public int worldX() {
            return localX + WORLD_X_OFFSET;
        }

        /** World y = local y + 83 (frame blocks only; markers are never placed). */
        public int worldY() {
            return localY + WORLD_Y_OFFSET;
        }

        /** World z = frame-local z + 8 (frame blocks only; markers are never placed). */
        public int worldZ() {
            return localZ + WORLD_Z_BASE;
        }

        /** Schematic z in the 40-long source: FRAME_Z_STARTS[frame] + localZ (9/24/39 for markers). */
        public int schematicZ() {
            return FRAME_Z_STARTS[frame] + localZ;
        }

        /** True for the animated lime glass panes. */
        public boolean isPane() {
            return kind == Kind.LIME_STAINED_GLASS_PANE;
        }

        /** True for the static rim iron trapdoors. */
        public boolean isTrapdoor() {
            return kind == Kind.IRON_TRAPDOOR;
        }

        /** True for the stripped red_wool marker blocks. */
        public boolean isMarker() {
            return kind == Kind.RED_WOOL_MARKER;
        }
    }

    /** One decoded pose: its blocks sorted by schematic-local (y, z, x). */
    public record Frame(int index, List<Block> blocks) {
        public Frame {
            blocks = List.copyOf(blocks);
        }

        /** All blocks of this pose (glass panes + rim trapdoors); never red_wool. */
        public int blockCount() {
            return blocks.size();
        }

        /** The animated blocks of this pose: lime glass panes only (the place/restore list). */
        public List<Block> glassPanes() {
            final List<Block> out = new ArrayList<>();
            for (final Block b : blocks) {
                if (b.isPane()) {
                    out.add(b);
                }
            }
            return List.copyOf(out);
        }

        /** The static rim trapdoors of this pose (8; identical in every pose). */
        public List<Block> rimTrapdoors() {
            final List<Block> out = new ArrayList<>();
            for (final Block b : blocks) {
                if (b.isTrapdoor()) {
                    out.add(b);
                }
            }
            return List.copyOf(out);
        }

        /** Whether this pose contains any red_wool marker (must always be false). */
        public boolean containsRedWool() {
            for (final Block b : blocks) {
                if (b.isMarker() || b.state().contains("red_wool")) {
                    return true;
                }
            }
            return false;
        }
    }

    /**
     * One hatch block in the y=105 exit hatch (pure model coordinates).
     * {@code material} is the pristine map block name ({@code smooth_stone} for
     * the + cross, {@code stone} for the four quadrant petals); {@code stepIndex}
     * is the 0-based warning step (0..14) whose sound opens this cell.
     */
    public record HatchCell(int x, int y, int z, String material, int squaredRadius, int stepIndex) {
        public HatchCell {
            if (material == null || material.isEmpty()) {
                throw new IllegalArgumentException("material required");
            }
        }

        /** True for the 13 smooth_stone blocks of the + cross landmark. */
        public boolean isSmoothStoneCross() {
            return HATCH_SMOOTH_STONE_MATERIAL.equals(material);
        }

        /** Horizontal offset from the UFO axis x=0. */
        public int dx() {
            return x - WORLD_UFO_CENTER_X;
        }

        /** Horizontal offset from the UFO axis z=12. */
        public int dz() {
            return z - WORLD_UFO_CENTER_Z;
        }
    }

    // ------------------------------------------------- decoded block tables
    // BEGIN GENERATED DATA (tools/parse_r10_ufo_schem.py --emit-java)
    // Generated by tools/parse_r10_ufo_schem.py --emit-java -- do not edit by hand.
    // PANE_STATES: the 11 lime_stained_glass_pane shapes, palette indices 2..12.
    private static final String[] PANE_STATES = {
            "minecraft:lime_stained_glass_pane[east=false,north=false,south=false,waterlogged=false,west=true]",
            "minecraft:lime_stained_glass_pane[east=false,north=false,south=true,waterlogged=false,west=false]",
            "minecraft:lime_stained_glass_pane[east=false,north=false,south=true,waterlogged=false,west=true]",
            "minecraft:lime_stained_glass_pane[east=false,north=true,south=false,waterlogged=false,west=false]",
            "minecraft:lime_stained_glass_pane[east=false,north=true,south=false,waterlogged=false,west=true]",
            "minecraft:lime_stained_glass_pane[east=false,north=true,south=true,waterlogged=false,west=false]",
            "minecraft:lime_stained_glass_pane[east=true,north=false,south=false,waterlogged=false,west=false]",
            "minecraft:lime_stained_glass_pane[east=true,north=false,south=false,waterlogged=false,west=true]",
            "minecraft:lime_stained_glass_pane[east=true,north=false,south=true,waterlogged=false,west=false]",
            "minecraft:lime_stained_glass_pane[east=true,north=true,south=false,waterlogged=false,west=false]",
            "minecraft:lime_stained_glass_pane[east=true,north=true,south=true,waterlogged=false,west=true]",
    };
    private static final String IRON_TRAPDOOR_STATE = "minecraft:iron_trapdoor[facing=north,half=top,open=false,powered=false,waterlogged=false]";
    // frame 0: 163 blocks (155 panes + 8 trapdoors), sorted by localY, localZ, localX.
    private static final int[] FRAME_0_BLOCKS = {
             7, 14, 0,  1,
             3, 14, 1, 10,
             7, 14, 1,  3,
             3, 15, 0,  1,
             6, 15, 0,  6,
             7, 15, 0,  2,
             2, 15, 1,  6,
             3, 15, 1,  4,
             7, 15, 1,  9,
             8, 15, 1,  0,
             1, 15, 3, 10,
             1, 15, 6,  6,
             2, 15, 6,  0,
             8, 15, 6,  8,
             9, 15, 6,  0,
             8, 15, 7,  3,
             4, 15, 8,  6,
             5, 15, 8,  0,
             3, 16, 0,  1,
             6, 16, 0,  6,
             7, 16, 0,  2,
             2, 16, 1,  6,
             3, 16, 1,  4,
             7, 16, 1,  9,
             8, 16, 1,  0,
             1, 16, 3,  1,
             1, 16, 4,  3,
             9, 16, 4,  1,
             9, 16, 5,  5,
             1, 16, 6,  6,
             2, 16, 6,  2,
             8, 16, 6,  8,
             9, 16, 6,  4,
             2, 16, 7,  3,
             8, 16, 7,  3,
             4, 16, 8,  6,
             5, 16, 8,  0,
             3, 17, 0,  1,
             5, 17, 0,  6,
             6, 17, 0,  7,
             7, 17, 0,  2,
             2, 17, 1,  8,
             3, 17, 1,  4,
             7, 17, 1,  9,
             8, 17, 1,  2,
             2, 17, 2,  3,
             8, 17, 2,  9,
             9, 17, 2,  0,
             1, 17, 3,  1,
             1, 17, 4,  3,
             9, 17, 4,  1,
             9, 17, 5,  5,
             1, 17, 6,  6,
             2, 17, 6,  2,
             8, 17, 6,  8,
             9, 17, 6,  4,
             2, 17, 7,  9,
             3, 17, 7,  0,
             8, 17, 7,  3,
             4, 17, 8,  6,
             5, 17, 8,  7,
             6, 17, 8,  0,
             3, 18, 0,  8,
             4, 18, 0,  7,
             5, 18, 0,  7,
             6, 18, 0,  7,
             7, 18, 0,  2,
             2, 18, 1,  8,
             3, 18, 1,  4,
             7, 18, 1,  9,
             8, 18, 1,  2,
             1, 18, 2,  8,
             2, 18, 2,  4,
             8, 18, 2,  9,
             9, 18, 2,  0,
             1, 18, 3,  5,
             1, 18, 4,  3,
             9, 18, 4,  1,
             9, 18, 5,  5,
             1, 18, 6,  6,
             2, 18, 6,  2,
             8, 18, 6,  8,
             9, 18, 6,  4,
             2, 18, 7,  9,
             3, 18, 7,  2,
             7, 18, 7,  6,
             8, 18, 7,  4,
             3, 18, 8,  9,
             4, 18, 8,  7,
             5, 18, 8,  7,
             6, 18, 8,  0,
             3, 19, 0,  8,
             4, 19, 0,  7,
             5, 19, 0,  7,
             6, 19, 0,  7,
             7, 19, 0,  2,
             2, 19, 1,  8,
             3, 19, 1,  4,
             7, 19, 1,  9,
             8, 19, 1,  2,
             1, 19, 2,  8,
             2, 19, 2,  4,
             8, 19, 2,  9,
             9, 19, 2,  2,
             1, 19, 3,  5,
             9, 19, 3,  5,
             1, 19, 4,  5,
             9, 19, 4,  5,
             1, 19, 5,  5,
             9, 19, 5,  5,
             1, 19, 6,  9,
             2, 19, 6,  2,
             8, 19, 6,  8,
             9, 19, 6,  4,
             2, 19, 7,  9,
             3, 19, 7,  2,
             7, 19, 7,  8,
             8, 19, 7,  4,
             3, 19, 8,  9,
             4, 19, 8,  7,
             5, 19, 8,  7,
             6, 19, 8,  7,
             7, 19, 8,  4,
             2, 20, 0, 11,   // trapdoor
             3, 20, 0,  8,
             4, 20, 0,  7,
             5, 20, 0,  7,
             6, 20, 0,  7,
             7, 20, 0,  2,
             8, 20, 0, 11,   // trapdoor
             1, 20, 1, 11,   // trapdoor
             2, 20, 1,  8,
             3, 20, 1,  4,
             7, 20, 1,  9,
             8, 20, 1,  2,
             9, 20, 1, 11,   // trapdoor
             1, 20, 2,  8,
             2, 20, 2,  4,
             8, 20, 2,  9,
             9, 20, 2,  2,
             1, 20, 3,  5,
             9, 20, 3,  5,
             1, 20, 4,  5,
             9, 20, 4,  5,
             1, 20, 5,  5,
             9, 20, 5,  5,
             1, 20, 6,  9,
             2, 20, 6,  2,
             8, 20, 6,  8,
             9, 20, 6,  4,
             1, 20, 7, 11,   // trapdoor
             2, 20, 7,  9,
             3, 20, 7,  2,
             7, 20, 7,  8,
             8, 20, 7,  4,
             9, 20, 7, 11,   // trapdoor
             2, 20, 8, 11,   // trapdoor
             3, 20, 8,  9,
             4, 20, 8,  7,
             5, 20, 8,  7,
             6, 20, 8,  7,
             7, 20, 8,  4,
             8, 20, 8, 11,   // trapdoor
    };
    // frame 1: 77 blocks (69 panes + 8 trapdoors), sorted by localY, localZ, localX.
    private static final int[] FRAME_1_BLOCKS = {
             4, 17, 0, 10,
             6, 17, 0, 10,
             7, 17, 8, 10,
             3, 18, 0,  6,
             4, 18, 0,  0,
             6, 18, 0,  6,
             7, 18, 0,  0,
             1, 18, 2, 10,
             8, 18, 2, 10,
             9, 18, 4, 10,
             8, 18, 6, 10,
             6, 18, 8,  6,
             7, 18, 8,  0,
             3, 19, 0,  6,
             4, 19, 0,  7,
             5, 19, 0,  7,
             6, 19, 0,  7,
             7, 19, 0,  0,
             2, 19, 1, 10,
             8, 19, 1,  1,
             1, 19, 2,  1,
             8, 19, 2,  9,
             9, 19, 2,  0,
             1, 19, 3,  3,
             9, 19, 4,  1,
             1, 19, 5,  1,
             9, 19, 5,  3,
             1, 19, 6,  3,
             8, 19, 6,  1,
             2, 19, 7,  6,
             3, 19, 7,  2,
             7, 19, 7,  8,
             8, 19, 7,  4,
             3, 19, 8,  9,
             4, 19, 8,  0,
             6, 19, 8,  6,
             7, 19, 8,  4,
             2, 20, 0, 11,   // trapdoor
             3, 20, 0,  8,
             4, 20, 0,  7,
             5, 20, 0,  7,
             6, 20, 0,  7,
             7, 20, 0,  2,
             8, 20, 0, 11,   // trapdoor
             1, 20, 1, 11,   // trapdoor
             2, 20, 1,  8,
             3, 20, 1,  4,
             7, 20, 1,  9,
             8, 20, 1,  2,
             9, 20, 1, 11,   // trapdoor
             1, 20, 2,  8,
             2, 20, 2,  4,
             8, 20, 2,  9,
             9, 20, 2,  2,
             1, 20, 3,  5,
             9, 20, 3,  5,
             1, 20, 4,  5,
             9, 20, 4,  5,
             1, 20, 5,  5,
             9, 20, 5,  5,
             1, 20, 6,  9,
             2, 20, 6,  2,
             8, 20, 6,  8,
             9, 20, 6,  4,
             1, 20, 7, 11,   // trapdoor
             2, 20, 7,  9,
             3, 20, 7,  2,
             7, 20, 7,  8,
             8, 20, 7,  4,
             9, 20, 7, 11,   // trapdoor
             2, 20, 8, 11,   // trapdoor
             3, 20, 8,  9,
             4, 20, 8,  7,
             5, 20, 8,  7,
             6, 20, 8,  7,
             7, 20, 8,  4,
             8, 20, 8, 11,   // trapdoor
    };
    // frame 2: 63 blocks (55 panes + 8 trapdoors), sorted by localY, localZ, localX.
    private static final int[] FRAME_2_BLOCKS = {
             3, 18, 0,  6,
             4, 18, 0,  0,
             6, 18, 0, 10,
             1, 18, 2, 10,
             3, 19, 0,  6,
             4, 19, 0,  0,
             6, 19, 0,  6,
             7, 19, 0,  0,
             2, 19, 1, 10,
             8, 19, 1,  1,
             1, 19, 2,  1,
             8, 19, 2,  3,
             1, 19, 3,  3,
             1, 19, 5,  1,
             1, 19, 6,  3,
             8, 19, 6,  1,
             2, 19, 7,  6,
             3, 19, 7,  2,
             7, 19, 7,  8,
             8, 19, 7,  4,
             3, 19, 8,  9,
             4, 19, 8,  0,
             6, 19, 8,  6,
             7, 19, 8,  4,
             2, 20, 0, 11,   // trapdoor
             3, 20, 0,  8,
             4, 20, 0,  7,
             5, 20, 0,  7,
             6, 20, 0,  7,
             7, 20, 0,  2,
             8, 20, 0, 11,   // trapdoor
             1, 20, 1, 11,   // trapdoor
             2, 20, 1,  8,
             3, 20, 1,  4,
             7, 20, 1,  9,
             8, 20, 1,  2,
             9, 20, 1, 11,   // trapdoor
             1, 20, 2,  8,
             2, 20, 2,  4,
             8, 20, 2,  9,
             9, 20, 2,  2,
             1, 20, 3,  5,
             9, 20, 3,  3,
             1, 20, 4,  5,
             1, 20, 5,  5,
             9, 20, 5,  1,
             1, 20, 6,  9,
             2, 20, 6,  2,
             8, 20, 6,  8,
             9, 20, 6,  4,
             1, 20, 7, 11,   // trapdoor
             2, 20, 7,  9,
             3, 20, 7,  2,
             7, 20, 7,  8,
             8, 20, 7,  4,
             9, 20, 7, 11,   // trapdoor
             2, 20, 8, 11,   // trapdoor
             3, 20, 8,  9,
             4, 20, 8,  7,
             5, 20, 8,  7,
             6, 20, 8,  7,
             7, 20, 8,  4,
             8, 20, 8, 11,   // trapdoor
    };
    private static final String FRAME_DATA_SHA256 = "ff3877cab3359948a6918fc010b09eddaf7cbd5e2cd26c4317ee069143092546";
    // END GENERATED DATA

    private static final List<Frame> FRAMES;
    private static final List<Block> MARKERS;
    private static final List<Block> ANIMATED_BLOCKS;
    private static final List<Block> RIM_TRAPDOORS;
    private static final List<Block> ALL_FRAME_BLOCKS;
    private static final List<List<Block>> GLASS_GROWTH_STEPS;
    private static final List<List<HatchCell>> HATCH_STEPS;

    static {
        final int[][] tables = {FRAME_0_BLOCKS, FRAME_1_BLOCKS, FRAME_2_BLOCKS};
        final List<Frame> frames = new ArrayList<>(FRAME_COUNT);
        for (int f = 0; f < FRAME_COUNT; f++) {
            final int[] table = tables[f];
            if (table.length % 4 != 0) {
                throw new IllegalStateException("frame " + f + " table length " + table.length + " not a multiple of 4");
            }
            final List<Block> blocks = new ArrayList<>(table.length / 4);
            for (int i = 0; i < table.length; i += 4) {
                final int x = table[i];
                final int y = table[i + 1];
                final int z = table[i + 2];
                final int stateId = table[i + 3];
                final Kind kind;
                final String state;
                if (stateId == PANE_STATES.length) {
                    kind = Kind.IRON_TRAPDOOR;
                    state = IRON_TRAPDOOR_STATE;
                } else if (stateId >= 0 && stateId < PANE_STATES.length) {
                    kind = Kind.LIME_STAINED_GLASS_PANE;
                    state = PANE_STATES[stateId];
                } else {
                    throw new IllegalStateException("frame " + f + " block " + (i / 4) + " has bad state id " + stateId);
                }
                blocks.add(new Block(f, x, y, z, kind, state));
            }
            frames.add(new Frame(f, blocks));
        }
        FRAMES = List.copyOf(frames);

        final List<Block> markers = new ArrayList<>(MARKER_COUNT);
        for (int f = 0; f < MARKER_COUNT; f++) {
            markers.add(new Block(f, MARKER_LOCAL_X, MARKER_LOCAL_Y, MARKER_FRAME_Z,
                    Kind.RED_WOOL_MARKER, RED_WOOL_STATE));
        }
        MARKERS = List.copyOf(markers);

        final List<Block> animated = new ArrayList<>(TOTAL_PANE_BLOCKS);
        final List<Block> rim = new ArrayList<>(FRAMES.get(0).rimTrapdoors());
        final List<Block> all = new ArrayList<>(TOTAL_FRAME_BLOCKS);
        for (final Frame frame : FRAMES) {
            for (final Block b : frame.blocks()) {
                all.add(b);
                if (b.isPane()) {
                    animated.add(b);
                }
            }
        }
        ANIMATED_BLOCKS = List.copyOf(animated);
        RIM_TRAPDOORS = List.copyOf(rim);
        ALL_FRAME_BLOCKS = List.copyOf(all);
        HATCH_STEPS = buildHatchSteps();
        GLASS_GROWTH_STEPS = buildGlassGrowthSteps();
    }

    // -------------------------------------------------------------- accessors
    /** The three decoded poses in schematic order (deep -> middle -> shallow). */
    public static List<Frame> frames() {
        return FRAMES;
    }

    /** One decoded pose by index 0..2. */
    public static Frame frame(final int index) {
        return FRAMES.get(index);
    }

    /** The three stripped red_wool marker blocks; never place these. */
    public static List<Block> markers() {
        return MARKERS;
    }

    /**
     * Every block the opening animation may place/restore, in apply order:
     * the 279 lime glass panes of frames 0, 1, 2 (never red_wool, never the
     * static rim trapdoors). Use {@link Block#worldX()}/{@link Block#worldY()}/
     * {@link Block#worldZ()} for the target block and {@link Block#state()}
     * for the exact block state (e.g. {@code Bukkit.createBlockData(state)}).
     */
    public static List<Block> animatedBlocks() {
        return ANIMATED_BLOCKS;
    }

    /** All decoded frame blocks including the static rim trapdoors (303 = 279 panes + 24 trapdoors). */
    public static List<Block> allFrameBlocks() {
        return ALL_FRAME_BLOCKS;
    }

    /**
     * The 8 static rim trapdoors (frame 0; the identical frame-1/frame-2 copies
     * are in {@link #allFrameBlocks()}). Already present in the world at y=103.
     */
    public static List<Block> worldRimTrapdoors() {
        return RIM_TRAPDOORS;
    }

    /** True only for R10: the opening animation is a one-off first-open. */
    public static boolean playsOpeningAnimation(final int roundNumber) {
        return roundNumber == OPENING_FIRST_ROUND;
    }

    /** True for every R10+ round: the real glass dome stays as the UFO visual. */
    public static boolean hasDomeVisual(final int roundNumber) {
        return roundNumber >= DOME_FIRST_ROUND;
    }

    /** The long-term dome pose (frame 0, deepest/full dome). */
    public static Frame domeFrame() {
        return FRAMES.get(DOME_FRAME_INDEX);
    }

    /**
     * All 155 lime glass panes of the full grown dome (frame 0, with their exact
     * decoded connection states). Never red_wool markers or rim trapdoors.
     */
    public static List<Block> domeBlocks() {
        return domeFrame().glassPanes();
    }

    /** Whether {@code pane}'s world position belongs to the static dome. */
    public static boolean isDomePosition(final Block pane) {
        if (pane == null) {
            return false;
        }
        for (final Block b : domeBlocks()) {
            if (b.worldX() == pane.worldX() && b.worldY() == pane.worldY()
                    && b.worldZ() == pane.worldZ()) {
                return true;
            }
        }
        return false;
    }

    /** Panes of the long-term glass dome restored on static dome cleanup (reference list). */
    public static List<Block> domePanesToRestoreOnCleanup() {
        return domeBlocks();
    }

    // --------------------------------------------- 15 warning-synced glass steps
    /** Number of glass growth segments (15 = number of UFO warning sounds). */
    public static int glassSegmentCount() {
        return GLASS_GROWTH_STEPS.size();
    }

    /** Reference sound offsets (ticks from round start): 0,5,10,...,170. Runtime advances on actual sound playback. */
    public static int[] glassSegmentReferenceTicks() {
        return ElderGuardianWarningSequence.offsets();
    }

    /** The 15 disjoint glass delta segments: sound #1 adds step 1, ..., sound #15 adds step 15. */
    public static List<List<Block>> glassGrowthSteps() {
        return GLASS_GROWTH_STEPS;
    }

    /**
     * Glass delta segment added by warning sound number {@code soundNumber}
     * (1-based, 1..15). Out-of-range returns an empty list.
     */
    public static List<Block> glassGrowthStep(final int soundNumber) {
        if (soundNumber < 1 || soundNumber > GLASS_GROWTH_STEPS.size()) {
            return List.of();
        }
        return GLASS_GROWTH_STEPS.get(soundNumber - 1);
    }

    /**
     * Cumulative glass panes visible after {@code soundsPlayed} warning sounds
     * (clamped to 0..15). After 15 sounds this is the full 155-pane dome.
     */
    public static List<Block> glassPanesAfterSegments(final int soundsPlayed) {
        final int n = Math.max(0, Math.min(GLASS_GROWTH_STEPS.size(), soundsPlayed));
        final List<Block> out = new ArrayList<>(DOME_PANE_COUNT);
        for (int i = 0; i < n; i++) {
            out.addAll(GLASS_GROWTH_STEPS.get(i));
        }
        return List.copyOf(out);
    }

    private static List<List<Block>> buildGlassGrowthSteps() {
        final Map<Integer, List<Block>> byWorldY = new TreeMap<>(Comparator.reverseOrder());
        for (final Block pane : domeBlocks()) {
            byWorldY.computeIfAbsent(pane.worldY(), k -> new ArrayList<>()).add(pane);
        }
        final List<Block> ordered = new ArrayList<>(DOME_PANE_COUNT);
        for (final List<Block> layer : byWorldY.values()) {
            final List<List<Block>> sectors = new ArrayList<>(4);
            for (int s = 0; s < 4; s++) {
                sectors.add(new ArrayList<>());
            }
            for (final Block pane : layer) {
                final int dx = pane.worldX() - WORLD_UFO_CENTER_X;
                final int dz = pane.worldZ() - WORLD_UFO_CENTER_Z;
                sectors.get(sectorIndex(dx, dz)).add(pane);
            }
            for (int s = 0; s < 4; s++) {
                final int sector = s;
                sectors.get(s).sort((a, b) -> {
                    final int cmp = Double.compare(sectorAngleOffset(a, sector), sectorAngleOffset(b, sector));
                    if (cmp != 0) {
                        return cmp;
                    }
                    final int ra = squaredOffsetRadius(a);
                    final int rb = squaredOffsetRadius(b);
                    if (ra != rb) {
                        return Integer.compare(ra, rb);
                    }
                    final int cx = Integer.compare(a.worldX(), b.worldX());
                    return cx != 0 ? cx : Integer.compare(a.worldZ(), b.worldZ());
                });
            }
            int maxSectorSize = 0;
            for (final List<Block> sector : sectors) {
                maxSectorSize = Math.max(maxSectorSize, sector.size());
            }
            for (int i = 0; i < maxSectorSize; i++) {
                for (int s = 0; s < 4; s++) {
                    if (i < sectors.get(s).size()) {
                        ordered.add(sectors.get(s).get(i));
                    }
                }
            }
        }
        if (ordered.size() != DOME_PANE_COUNT) {
            throw new IllegalStateException("glass growth order lost panes: " + ordered.size());
        }
        final List<List<Block>> steps = new ArrayList<>(GLASS_SEGMENT_COUNT);
        for (int k = 0; k < GLASS_SEGMENT_COUNT; k++) {
            final int from = DOME_PANE_COUNT * k / GLASS_SEGMENT_COUNT;
            final int to = DOME_PANE_COUNT * (k + 1) / GLASS_SEGMENT_COUNT;
            steps.add(List.copyOf(ordered.subList(from, to)));
        }
        return List.copyOf(steps);
    }

    /**
     * Integer-only quadrant of a (dx,dz) offset bounded by the four diagonals:
     * sector 0 around +X, 1 around +Z, 2 around -X, 3 around -Z. Boundary rays
     * belong deterministically to one sector; (0,0) never occurs on the shell.
     */
    private static int sectorIndex(final int dx, final int dz) {
        final int p = dx + dz;
        final int q = dx - dz;
        if (p >= 0 && q > 0) {
            return 0;
        }
        if (p > 0 && q <= 0) {
            return 1;
        }
        if (p <= 0 && q < 0) {
            return 2;
        }
        return 3;
    }

    /** Angle in [0, 2π) measured from the sector's starting diagonal (sector s starts at s*π/2 − π/4). */
    private static double sectorAngleOffset(final Block pane, final int sector) {
        final double twoPi = 2.0 * Math.PI;
        final double start = sector * (Math.PI / 2.0) - (Math.PI / 4.0);
        double offset = Math.atan2(pane.worldZ() - WORLD_UFO_CENTER_Z,
                pane.worldX() - WORLD_UFO_CENTER_X) - start;
        offset %= twoPi;
        if (offset < 0.0) {
            offset += twoPi;
        }
        return offset;
    }

    private static int squaredOffsetRadius(final Block pane) {
        final int dx = pane.worldX() - WORLD_UFO_CENTER_X;
        final int dz = pane.worldZ() - WORLD_UFO_CENTER_Z;
        return dx * dx + dz * dz;
    }

    // ------------------------------------------- y=105 stone hatch opening model
    /** Number of warning-synced hatch steps (15, same as warning sounds / glass segments). */
    public static int hatchStepCount() {
        return HATCH_STEPS.size();
    }

    /**
     * The 15 warning-synced hatch steps in opening order (inside -> outside):
     * step 1 opens on warning sound #1, ..., step 15 on sound #15.
     */
    public static List<List<HatchCell>> hatchSteps() {
        return HATCH_STEPS;
    }

    /**
     * Hatch cells opened by warning sound number {@code soundNumber} (1-based,
     * 1..15, synced 1:1 with {@link #glassGrowthStep(int)}). Out-of-range
     * returns an empty list.
     */
    public static List<HatchCell> hatchStep(final int soundNumber) {
        if (soundNumber < 1 || soundNumber > HATCH_STEPS.size()) {
            return List.of();
        }
        return HATCH_STEPS.get(soundNumber - 1);
    }

    /** All 45 y=105 hatch cells (13 smooth_stone cross + 32 stone petals). */
    public static List<HatchCell> hatchCells() {
        final List<HatchCell> out = new ArrayList<>(HATCH_BLOCK_COUNT);
        for (final List<HatchCell> step : HATCH_STEPS) {
            out.addAll(step);
        }
        return List.copyOf(out);
    }

    /**
     * Cumulative hatch cells opened after {@code soundsPlayed} warning sounds
     * (clamped to 0..15). After 15 sounds this is all 45 hatch cells; after 1
     * sound it is the centre plus the two opposite cross arms (3 cells).
     */
    public static List<HatchCell> hatchCellsAfterSteps(final int soundsPlayed) {
        final int n = Math.max(0, Math.min(HATCH_STEPS.size(), soundsPlayed));
        final List<HatchCell> out = new ArrayList<>(HATCH_BLOCK_COUNT);
        for (int i = 0; i < n; i++) {
            out.addAll(HATCH_STEPS.get(i));
        }
        return List.copyOf(out);
    }

    /** True when (x,y,z) is one of the 45 y=105 hatch cells. */
    public static boolean isHatchCell(final int x, final int y, final int z) {
        if (y != HATCH_Y) {
            return false;
        }
        final int dx = Math.abs(x - WORLD_UFO_CENTER_X);
        final int dz = Math.abs(z - WORLD_UFO_CENTER_Z);
        return dx <= HATCH_HALF_EXTENT && dz <= HATCH_HALF_EXTENT
                && !(dx == HATCH_HALF_EXTENT && dz == HATCH_HALF_EXTENT);
    }

    /**
     * Reference positions of the 45 map {@code black_wool} exit blocks at y=107
     * (same 45 (x,z) columns as the hatch, 1:1). The runtime NEVER places or
     * removes black_wool — clearing the hatch simply uncovers these blocks.
     */
    public static List<HatchCell> blackExitCells() {
        final List<HatchCell> out = new ArrayList<>(HATCH_BLOCK_COUNT);
        for (final HatchCell c : hatchCells()) {
            out.add(new HatchCell(c.x(), BLACK_EXIT_Y, c.z(), "black_wool", c.squaredRadius(), c.stepIndex()));
        }
        return List.copyOf(out);
    }

    /** Total opening duration in ticks until static takeover (171 ticks = 8.55 s; wave0 at 200). */
    public static int openingTotalTicks() {
        return OPENING_FINISH_TICK;
    }

    /** Total opening duration in milliseconds (8550 ms). */
    public static long openingDurationMillis() {
        return OPENING_FINISH_TICK * 1000L / TICKS_PER_SECOND;
    }

    private static List<List<HatchCell>> buildHatchSteps() {
        // 1) Gather the 45 cells by squared distance from (0,12), inner -> outer.
        final Map<Integer, List<int[]>> byRadius = new TreeMap<>();
        for (int dx = -HATCH_HALF_EXTENT; dx <= HATCH_HALF_EXTENT; dx++) {
            for (int dz = -HATCH_HALF_EXTENT; dz <= HATCH_HALF_EXTENT; dz++) {
                if (Math.abs(dx) == HATCH_HALF_EXTENT && Math.abs(dz) == HATCH_HALF_EXTENT) {
                    continue; // outer four corners are ring dispensers, never touched
                }
                final int d2 = dx * dx + dz * dz;
                if (!HATCH_RADII_SQ.contains(d2)) {
                    throw new IllegalStateException("unexpected hatch squared radius " + d2);
                }
                byRadius.computeIfAbsent(d2, k -> new ArrayList<>()).add(new int[] {dx, dz});
            }
        }
        // 2) Within each constant-radius ring, sort by angle around the centre and
        //    open opposite pairs first (0, n/2, 1, n/2+1, ...) so every step is
        //    spread around the hatch instead of clearing one side first.
        final List<HatchCell> ordered = new ArrayList<>(HATCH_BLOCK_COUNT);
        for (final Map.Entry<Integer, List<int[]>> entry : byRadius.entrySet()) {
            final int d2 = entry.getKey();
            final List<int[]> ring = entry.getValue();
            ring.sort((a, b) -> {
                final int cmp = Double.compare(normalizedAngle(a[0], a[1]), normalizedAngle(b[0], b[1]));
                if (cmp != 0) {
                    return cmp;
                }
                final int cx = Integer.compare(a[0], b[0]);
                return cx != 0 ? cx : Integer.compare(a[1], b[1]);
            });
            final int n = ring.size();
            for (int i = 0; i < n; i++) {
                final int[] off = ring.get(i % 2 == 0 ? i / 2 : n / 2 + i / 2);
                final int dx = off[0];
                final int dz = off[1];
                final String material = (dx == 0 || dz == 0)
                        ? HATCH_SMOOTH_STONE_MATERIAL : HATCH_STONE_MATERIAL;
                ordered.add(new HatchCell(
                        WORLD_UFO_CENTER_X + dx, HATCH_Y, WORLD_UFO_CENTER_Z + dz,
                        material, d2, -1));
            }
        }
        if (ordered.size() != HATCH_BLOCK_COUNT) {
            throw new IllegalStateException("hatch cell order lost cells: " + ordered.size());
        }
        // 3) Slice the inside -> outside order into 15 warning-synced steps of 3.
        final List<List<HatchCell>> steps = new ArrayList<>(HATCH_STEP_COUNT);
        int crossCount = 0;
        int stoneCount = 0;
        for (int s = 0; s < HATCH_STEP_COUNT; s++) {
            final int from = HATCH_BLOCKS_PER_STEP * s;
            final List<HatchCell> step = new ArrayList<>(HATCH_BLOCKS_PER_STEP);
            for (int i = 0; i < HATCH_BLOCKS_PER_STEP; i++) {
                final HatchCell c = ordered.get(from + i);
                step.add(new HatchCell(c.x(), c.y(), c.z(), c.material(), c.squaredRadius(), s));
                if (c.isSmoothStoneCross()) {
                    crossCount++;
                } else {
                    stoneCount++;
                }
            }
            steps.add(List.copyOf(step));
        }
        if (crossCount != HATCH_SMOOTH_STONE_COUNT || stoneCount != HATCH_STONE_COUNT) {
            throw new IllegalStateException("hatch model count mismatch: cross=" + crossCount
                    + " stone=" + stoneCount);
        }
        return List.copyOf(steps);
    }

    /** Angle of (dx,dz) around the centre in [0, 2π), starting from +X and turning towards +Z. */
    private static double normalizedAngle(final int dx, final int dz) {
        double angle = Math.atan2(dz, dx);
        if (angle < 0.0) {
            angle += 2.0 * Math.PI;
        }
        return angle;
    }

    // ---------------------------------------------------------------- digest
    /**
     * SHA-256 of the canonical decoded table: for each frame in order, one
     * line {@code frame|localX|localY|frameLocalZ|state\n} per block sorted
     * by (localY, localZ, localX). Must equal {@link #FRAME_DATA_SHA256};
     * {@code tools/parse_r10_ufo_schem.py} computes the same digest straight
     * from the schematic, so a mismatch proves the embedded table drifted.
     */
    public static String canonicalDigest() {
        final StringBuilder sb = new StringBuilder(TOTAL_FRAME_BLOCKS * 80);
        for (int f = 0; f < FRAME_COUNT; f++) {
            final List<Block> sorted = new ArrayList<>(FRAMES.get(f).blocks());
            sorted.sort(Comparator.comparingInt(Block::localY)
                    .thenComparingInt(Block::localZ)
                    .thenComparingInt(Block::localX));
            for (final Block b : sorted) {
                sb.append(f).append('|')
                        .append(b.localX()).append('|')
                        .append(b.localY()).append('|')
                        .append(b.localZ()).append('|')
                        .append(b.state()).append('\n');
            }
        }
        return sha256Hex(sb.toString());
    }

    private static String sha256Hex(final String text) {
        try {
            final MessageDigest md = MessageDigest.getInstance("SHA-256");
            final byte[] hash = md.digest(text.getBytes(StandardCharsets.UTF_8));
            final StringBuilder hex = new StringBuilder(hash.length * 2);
            for (final byte v : hash) {
                hex.append(Character.forDigit((v >> 4) & 0xF, 16));
                hex.append(Character.forDigit(v & 0xF, 16));
            }
            return hex.toString();
        } catch (final NoSuchAlgorithmException ex) {
            throw new IllegalStateException("SHA-256 unavailable", ex);
        }
    }
}
