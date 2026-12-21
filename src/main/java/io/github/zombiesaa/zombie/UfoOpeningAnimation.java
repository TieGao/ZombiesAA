package io.github.zombiesaa.zombie;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

/**
 * Decoded <b>R10 UFO opening animation</b> (task-18 / task-53) — pure JDK
 * (no Bukkit, no NBT library), so the whole table and timing rule can be
 * asserted by an offline self-test.
 *
 * <h2>Source</h2>
 * WorldEdit schematic {@code r10dymaticopen.schem} (783 B gzip, Sponge
 * Schematic v3, DataVersion 4903, uncompressed NBT 10,880 B, 11 × 21 × 40 =
 * 9,240 block entries, palette 14, no block entities). Decoded and validated
 * by {@code tools/parse_r10_ufo_schem.py}; the block tables below are emitted
 * by that script ({@code --emit-java}) and checked against
 * {@link #FRAME_DATA_SHA256} via {@link #canonicalDigest()}.
 *
 * <h2>What the schematic contains</h2>
 * It is <b>not</b> a single animation snapshot: it holds three alternative
 * poses ("frames") of the same dome-like lime-glass curtain, laid side by
 * side along Z, each followed by a {@code minecraft:red_wool} marker block:
 * <pre>
 *   frame 0: z  0.. 8   red_wool at (x=10, y=13, z= 9)   deepest dome
 *   frame 1: z 15..23   red_wool at (x=10, y=13, z=24)   middle pose
 *   frame 2: z 30..38   red_wool at (x=10, y=13, z=39)   shallowest pose
 * </pre>
 * So {@link #FRAME_COUNT} = 3, {@link #FRAME_DEPTH} = 9 z-slices per pose and
 * {@link #FRAME_STRIDE} = 15 (= 9 content + 5 air + 1 marker). The
 * {@code red_wool} blocks (3) are Hypixel <b>markers only</b>: they are
 * stripped from every frame, returned separately by {@link #markers()} and
 * must never be placed. Every frame keeps only the lime-glass content:
 * <ul>
 *   <li>{@code minecraft:lime_stained_glass_pane[...]} — the animated blocks.
 *       The schematic uses 11 distinct connection shapes (all four
 *       {@code east/north/south/west} booleans, {@code waterlogged=false}),
 *       kept verbatim in {@link #PANE_STATES}. Counts: 155 / 69 / 55
 *       (total 279).</li>
 *   <li>{@code minecraft:iron_trapdoor[facing=north,half=top,open=false,
 *       powered=false,waterlogged=false]} — 8 per frame, all on local y=20,
 *       identical in all three frames. The bundled world already contains
 *       exactly these 8 trapdoors at world y=103 (same state, same x/z), so
 *       they are the static rim: they are recorded in
 *       {@link Frame#blocks()} / {@link Frame#rimTrapdoors()} for fidelity
 *       but are <b>not</b> part of {@link #animatedBlocks()} (the
 *       place/restore set is the glass panes only).</li>
 * </ul>
 * Per-frame totals: 163 / 77 / 63 blocks (panes 155/69/55 + trapdoors 8/8/8).
 * Glass panes per schematic-local Y (14..20):
 * frame 0 = {3, 15, 19, 25, 29, 32, 32}; frame 1 = {0, 0, 0, 3, 10, 24, 32};
 * frame 2 = {0, 0, 0, 0, 4, 20, 31}. The three poses share the top rim and
 * get progressively shallower (deep → middle → shallow in schematic order;
 * whether that is the play direction is a [remake] choice — reverse
 * {@link #frames()} if the opposite looks right in game).
 *
 * <h2>World placement (1:1 against the saved world, 2026-12-20)</h2>
 * Checked against {@code ArcadeLobby/dimensions/minecraft/zombiesaa/region}
 * ({@code r.-1.0.mca}, {@code r.0.0.mca}):
 * <pre>
 *   world x = local x - 5               local x  1..9   -> world x -4..4 (centre x = 0)
 *   world y = local y + 83              local y 14..20  -> world y 97..103
 *   world z = frame-local z + 8         local z  0..8   -> world z  8..16 (centre z = 12)
 * </pre>
 * Anchors that pin this mapping:
 * <ul>
 *   <li>the original UFO bottom block at world {@code (0,105,12)} is
 *       {@code smooth_stone}; world y=104 is the bottom ring with the opening
 *       inside x -3..3 / z 9..15, and y=103 holds the 8 iron trapdoors;</li>
 *   <li>the schematic's frame-0 local y=20 trapdoors map to exactly those 8
 *       world positions and states: (-3,8) (3,8) (-4,9) (4,9) (-4,15) (4,15)
 *       (-3,16) (3,16) at y=103, hence local y=20 ↔ world y=103 and
 *       frame-local z=0 ↔ world z=8;</li>
 *   <li>the whole box world x[-5..5] y[97..103] z[8..16] is otherwise air
 *       (nothing is overwritten except the already-identical rim trapdoors).</li>
 * </ul>
 * {@link Block#worldX()}, {@link Block#worldY()}, {@link Block#worldZ()}
 * apply this mapping to each decoded block; {@link #animatedBlocks()} is the
 * exact ordered place/restore list (279 glass panes, frame order, sorted by
 * localY, localZ, localX).
 *
 * <h2>Task-26 revision (2026-12-21 09:2x feedback): R10-only opening + real dome</h2>
 * The user complained “r11了还播放一次开启动画” and “这个开启动画可以返工了
 * 一个shit” (the old long-term 43-pane 8-column curtain). The revised design:
 * <ul>
 *   <li><b>Opening plays only on R10</b> — {@link #playsOpeningAnimation(int)}
 *       is true only for {@link #OPENING_FIRST_ROUND} (10); R11+ never plays
 *       the animation.</li>
 *   <li><b>Single pass, shallow → middle → deep</b> —
 *       {@link #OPENING_SEQUENCE_FRAMES} = {2, 1, 0}, each pose
 *       {@link #OPENING_TICKS_PER_FRAME} = 4 ticks:
 *       {@link #openingSchedule()} = 12 ticks = 600 ms
 *       ({@link #openingTotalTicks()} / {@link #openingDurationMillis()}).</li>
 *   <li><b>The full decoded dome is the long-term R10+ visual</b> —
 *       {@link #domeFrame()} / {@link #domeBlocks()} = frame 0, the deepest
 *       pose with all {@link #DOME_PANE_COUNT} = 155 lime glass panes. Because
 *       the opening ends on frame 0, the last pose can be adopted as the static
 *       dome without a restore/re-place flicker
 *       ({@link #panesToRestoreWhenDomeTakesOver(int)} is empty for frame 0).</li>
 *   <li><b>Cleanup</b> — {@link #domePanesToRestoreOnCleanup()} lists exactly
 *       the animation's own dome panes for selective
 *       {@code restoreSessionBlocks}; the three red_wool markers and the 8
 *       static rim trapdoors are never in any place/restore list.</li>
 * </ul>
 *
 * <h2>Legacy 3-pass schedule (task-18, kept until the task-26 runtime wiring)</h2>
 * Task-18 needed 2–5 ticks/frame AND 1–3 s total, which a single 3-pose pass
 * cannot satisfy, so {@link #defaultSchedule()} was 3 passes × 3 poses × 4
 * ticks = {@link #defaultTotalTicks()} = 36 ticks = 1.8 s. It is kept only so
 * the current ZombieManager wiring keeps compiling and behaves unchanged until
 * task-26 is wired; the new runtime wiring must switch to
 * {@link #openingSchedule()} + {@link #playsOpeningAnimation(int)}. Everything
 * else is plain data: {@link #schedule(int, int)}, {@link #totalTicks(List)},
 * {@link #withinTaskBounds(List)} (task-18 bounds) and
 * {@link #frameAtTick(List, long)} ({@code -1} once finished).
 *
 * <h2>Runtime wiring (task-26, after monster-dev releases ZombieManager)</h2>
 * Planned wiring — not done in this class (pure data only):
 * <ol>
 *   <li>{@code spawnRound}: play the opening only when
 *       {@link #playsOpeningAnimation(round)}; on every other R10+ round place
 *       the static dome directly (no animation).</li>
 *   <li>Opening: place each {@link Step} frame's {@link Frame#glassPanes()} via
 *       {@code MapRuntime.setSessionBlock(...)}, restoring the previous pose's
 *       dropped panes through {@link #panesToRestoreOnSwitch(int, int)} and the
 *       runtime's own recorded position set only.</li>
 *   <li>End of opening (tick {@link #openingTotalTicks()}): do NOT clear frame 0
 *       — adopt those panes as the static dome (or clear and re-place
 *       {@link #domeBlocks()}; both are pure-data neutral).</li>
 *   <li>Round end / jump / cleanup: {@link #domePanesToRestoreOnCleanup()} via
 *       selective rollback. Keep the 8 smooth_stone anchors (y=104), green
 *       particles and all task-39 mechanics/warning/airdrop timings
 *       unchanged.</li>
 *   <li>Replace the legacy 8-column pillar curtain in
 *       {@code UfoVisualRules.defaultPanePositions()} with
 *       {@code UfoVisualRules.domePanePositions()}/${@code domePanes()}.</li>
 * </ol>
 * Never place {@link #markers()}; the static rim trapdoors are already in the
 * world and untouched. This class does not touch any world/Bukkit state.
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

    // ------------------------------------------------------- timing ([remake])
    /** Minimum ticks a single pose may stay on screen (task-18 bound). */
    public static final int MIN_FRAME_TICKS = 2;
    /** Maximum ticks a single pose may stay on screen (task-18 bound). */
    public static final int MAX_FRAME_TICKS = 5;
    /** Minecraft ticks per second (20 -> 1 tick = 50 ms). */
    public static final int TICKS_PER_SECOND = 20;
    /** Task-18 total-duration lower bound: 1 s = 20 ticks. */
    public static final int MIN_TOTAL_TICKS = 20;
    /** Task-18 total-duration upper bound: 3 s = 60 ticks. */
    public static final int MAX_TOTAL_TICKS = 60;
    /** Default number of passes over the 3 decoded poses (see class javadoc). */
    public static final int DEFAULT_PASSES = 3;
    /** Default ticks each pose stays on screen (2..5). */
    public static final int DEFAULT_TICKS_PER_FRAME = 4;
    /** Default total: 3 passes × 3 frames × 4 ticks = 36 ticks = 1.8 s. */
    public static final int DEFAULT_TOTAL_TICKS = DEFAULT_PASSES * FRAME_COUNT * DEFAULT_TICKS_PER_FRAME;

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

    /** One scheduled pose change: after {@code ticks} ticks, show pose {@code frameIndex}. */
    public record Step(int ticks, int frameIndex) {
        public Step {
            if (ticks < 1) {
                throw new IllegalArgumentException("ticks must be >= 1: " + ticks);
            }
            if (frameIndex < 0 || frameIndex >= FRAME_COUNT) {
                throw new IllegalArgumentException("frameIndex out of range: " + frameIndex);
            }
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
    private static final List<Step> DEFAULT_SCHEDULE;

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
        DEFAULT_SCHEDULE = schedule(DEFAULT_PASSES, DEFAULT_TICKS_PER_FRAME);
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

    /**
     * Task-53 runtime diff helper: the glass panes of {@code fromFrame} that
     * must be restored (selected rollback, original block data via
     * {@code MapRuntime.restoreSessionBlocks}) when switching the display to
     * {@code toFrame}, because the new pose does not keep a pane at that
     * position. Panes present in both poses keep their recorded original and
     * are simply re-stated to the new pose's block data (no restore). When
     * {@code toFrame < 0} (animation finished) every pane of {@code fromFrame}
     * is returned; {@code fromFrame < 0} returns an empty list.
     *
     * <p>Only glass panes are ever returned: red_wool markers and the static
     * iron-trapdoor rim are never part of the animation's restore set.</p>
     */
    public static List<Block> panesToRestoreOnSwitch(final int fromFrame, final int toFrame) {
        if (fromFrame < 0 || fromFrame >= FRAME_COUNT) {
            return List.of();
        }
        final List<Block> fromPanes = FRAMES.get(fromFrame).glassPanes();
        if (toFrame < 0) {
            return fromPanes;
        }
        if (toFrame >= FRAME_COUNT) {
            return List.of();
        }
        final java.util.Set<String> keep = new java.util.HashSet<>();
        for (final Block b : FRAMES.get(toFrame).glassPanes()) {
            keep.add(b.worldX() + "," + b.worldY() + "," + b.worldZ());
        }
        final List<Block> out = new ArrayList<>();
        for (final Block b : fromPanes) {
            if (!keep.contains(b.worldX() + "," + b.worldY() + "," + b.worldZ())) {
                out.add(b);
            }
        }
        return List.copyOf(out);
    }

    /**
     * Whether a glass pane of {@code fromFrame} exists at the same world
     * position in {@code toFrame} (possibly with different connection state).
     * Used by the runtime diff/tests: shared positions are re-stated, not
     * restored and re-recorded.
     */
    public static boolean sharesPanePosition(final int fromFrame, final int toFrame,
                                             final Block pane) {
        if (pane == null || fromFrame < 0 || fromFrame >= FRAME_COUNT
                || toFrame < 0 || toFrame >= FRAME_COUNT) {
            return false;
        }
        for (final Block b : FRAMES.get(toFrame).glassPanes()) {
            if (b.worldX() == pane.worldX() && b.worldY() == pane.worldY()
                    && b.worldZ() == pane.worldZ()) {
                return true;
            }
        }
        return false;
    }

    // ------------------------------------- task-26: R10-only opening + long-term dome
    /** The opening animation plays only when the central UFO first opens: R10. */
    public static final int OPENING_FIRST_ROUND = UfoDropRules.FROM_ROUND;
    /** R10+ every round keeps the real glass dome as its long-term visual. */
    public static final int DOME_FIRST_ROUND = UfoDropRules.FROM_ROUND;
    /**
     * R10 single-pass pose order: shallow (frame 2) → middle (frame 1) → deep /
     * full dome (frame 0). The UFO "opens" from the flattest ring outward and
     * ends on the complete decoded dome, which then stays as the long-term
     * R10+ visual. (The schematic stores the poses deep→middle→shallow; the
     * playback order is reversed for the opening semantic — [remake].)
     */
    public static final int[] OPENING_SEQUENCE_FRAMES = {2, 1, 0};
    /** Ticks each opening pose is shown: 4 × 3 poses = 12 ticks (0.6 s). */
    public static final int OPENING_TICKS_PER_FRAME = 4;
    /** Total R10 opening duration: 3 poses × 4 ticks = 12 ticks = 600 ms. */
    public static final int OPENING_TOTAL_TICKS = OPENING_SEQUENCE_FRAMES.length * OPENING_TICKS_PER_FRAME;
    /** The pose kept as the long-term R10+ dome: the deepest/full frame. */
    public static final int DOME_FRAME_INDEX = 0;
    /** Static dome pane count (frame 0): 155 lime glass panes. */
    public static final int DOME_PANE_COUNT = FRAME_PANE_COUNTS[DOME_FRAME_INDEX];
    /** Lowest / highest world y of the static dome (world y 97..103). */
    public static final int DOME_MIN_WORLD_Y = WORLD_MIN_Y;
    public static final int DOME_MAX_WORLD_Y = WORLD_MAX_Y;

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
     * The static long-term dome panes: frame 0's 155 lime glass panes (the
     * complete decoded dome). Placed once for R10+ and restored only at a
     * round/session boundary; never the red_wool markers or the static rim
     * trapdoors.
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

    /**
     * The R10 opening schedule: one pass, frames
     * {@link #OPENING_SEQUENCE_FRAMES} (shallow → middle → deep), each held
     * {@link #OPENING_TICKS_PER_FRAME} ticks. 9 → 12 ticks (600 ms), and it
     * ends exactly on the long-term dome pose (frame 0), so the runtime can
     * adopt the last pose as the static dome instead of removing it.
     */
    public static List<Step> openingSchedule() {
        final List<Step> steps = new ArrayList<>(OPENING_SEQUENCE_FRAMES.length);
        for (final int frame : OPENING_SEQUENCE_FRAMES) {
            steps.add(new Step(OPENING_TICKS_PER_FRAME, frame));
        }
        return List.copyOf(steps);
    }

    /** R10 opening duration in ticks (12). */
    public static int openingTotalTicks() {
        return OPENING_TOTAL_TICKS;
    }

    /** R10 opening duration in milliseconds (600). */
    public static long openingDurationMillis() {
        return OPENING_TOTAL_TICKS * 1000L / TICKS_PER_SECOND;
    }

    /**
     * Panes the runtime must restore (selective rollback of its own positions)
     * when the opening finishes on {@code fromFrame} and the static dome
     * (frame 0) takes over. The opening's last pose is usually already frame 0
     * → empty list (the panes can be adopted as the dome without a restore
     * flicker). Switching from a shallower pose restores the extra panes.
     */
    public static List<Block> panesToRestoreWhenDomeTakesOver(final int fromFrame) {
        return panesToRestoreOnSwitch(fromFrame, DOME_FRAME_INDEX);
    }

    /**
     * Panes the runtime must restore when clearing the static dome / leaving
     * R10+ visuals (all {@link #domeBlocks()} panes at their own recorded
     * positions). Equivalent to {@code panesToRestoreOnSwitch(0, -1)}.
     */
    public static List<Block> domePanesToRestoreOnCleanup() {
        return panesToRestoreOnSwitch(DOME_FRAME_INDEX, -1);
    }

    // ----------------------------------------------------------------- timing
    /**
     * Builds a schedule: {@code passes} repetitions of poses 0, 1, 2, each
     * held for {@code ticksPerFrame} ticks. No range restriction beyond
     * positive values so alternative timings can be compared; use
     * {@link #withinTaskBounds(List)} to check the task-18 bounds (2–5
     * ticks/pose and 20–60 ticks total).
     */
    public static List<Step> schedule(final int passes, final int ticksPerFrame) {
        if (passes < 1) {
            throw new IllegalArgumentException("passes must be >= 1: " + passes);
        }
        if (ticksPerFrame < 1) {
            throw new IllegalArgumentException("ticksPerFrame must be >= 1: " + ticksPerFrame);
        }
        final List<Step> steps = new ArrayList<>(passes * FRAME_COUNT);
        for (int p = 0; p < passes; p++) {
            for (int f = 0; f < FRAME_COUNT; f++) {
                steps.add(new Step(ticksPerFrame, f));
            }
        }
        return List.copyOf(steps);
    }

    /**
     * Default playback ([remake]): 3 passes of the 3 poses at 4 ticks each =
     * 9 steps, 36 ticks = 1.8 s. Satisfies both task-18 bounds (each step
     * 2–5 ticks, total 20–60 ticks).
     */
    public static List<Step> defaultSchedule() {
        return DEFAULT_SCHEDULE;
    }

    /** Sum of the step durations in ticks (0 for a null/empty schedule). */
    public static int totalTicks(final List<Step> schedule) {
        if (schedule == null) {
            return 0;
        }
        int total = 0;
        for (final Step step : schedule) {
            total += step.ticks();
        }
        return total;
    }

    /** Duration of a schedule in milliseconds (1 tick = 50 ms). */
    public static long durationMillis(final List<Step> schedule) {
        return totalTicks(schedule) * 1000L / TICKS_PER_SECOND;
    }

    /**
     * Task-18 bounds: every step holds a pose for {@link #MIN_FRAME_TICKS}..
     * {@link #MAX_FRAME_TICKS} ticks (2–5) AND the whole schedule lasts
     * {@link #MIN_TOTAL_TICKS}..{@link #MAX_TOTAL_TICKS} ticks (20–60 = 1–3 s).
     * An empty schedule fails.
     */
    public static boolean withinTaskBounds(final List<Step> schedule) {
        if (schedule == null || schedule.isEmpty()) {
            return false;
        }
        for (final Step step : schedule) {
            if (step.ticks() < MIN_FRAME_TICKS || step.ticks() > MAX_FRAME_TICKS) {
                return false;
            }
        }
        final int total = totalTicks(schedule);
        return total >= MIN_TOTAL_TICKS && total <= MAX_TOTAL_TICKS;
    }

    /**
     * Default total duration in ticks (36 = 1.8 s) — the tick at which the
     * animation is finished and every placed pane should be removed again.
     */
    public static int defaultTotalTicks() {
        return DEFAULT_TOTAL_TICKS;
    }

    /** Default total duration in milliseconds (1800 ms). */
    public static long defaultDurationMillis() {
        return DEFAULT_TOTAL_TICKS * 1000L / TICKS_PER_SECOND;
    }

    /**
     * Pose index to display at relative tick {@code tick} (0-based, while the
     * animation runs): {@code 0..2}, or {@code -1} when {@code tick} is
     * negative or at/after {@link #totalTicks(List)} (finished).
     */
    public static int frameAtTick(final List<Step> schedule, final long tick) {
        if (schedule == null || tick < 0L) {
            return -1;
        }
        long cursor = 0L;
        for (final Step step : schedule) {
            cursor += step.ticks();
            if (tick < cursor) {
                return step.frameIndex();
            }
        }
        return -1;
    }

    /** {@link #frameAtTick(List, long)} using {@link #defaultSchedule()}. */
    public static int frameAtTick(final long tick) {
        return frameAtTick(DEFAULT_SCHEDULE, tick);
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
