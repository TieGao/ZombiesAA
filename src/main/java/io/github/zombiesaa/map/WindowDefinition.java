package io.github.zombiesaa.map;

import java.util.List;

/**
 * A repairable window. The runtime tracks broken boards as block snapshots;
 * the pure game session only tracks the broken count.
 *
 * @param id         stable config id
 * @param area       owning area id, or empty when unknown
 * @param trigger    block right-clicked to repair one broken board
 * @param blocks     the repairable/destructible board positions (at least one);
 *                   since 2026-12-19 this is only the UPPER row of oak slabs
 * @param sill       optional decorative window sill (lower oak-slab row): never
 *                   broken by zombies and never counted in repairs. Empty for
 *                   legacy configs that put all boards in {@code blocks}.
 * @param boardBlock optional block-data string for restoring a board that is
 *                   already air at session start; blank means "use the
 *                   original live block data, then oak planks as last resort"
 * @param confirmed  whether the coordinates were verified against the world
 * @param evidence   where the coordinates came from
 */
public record WindowDefinition(String id, String area, BlockPos trigger,
                               List<BlockPos> blocks, List<BlockPos> sill, String boardBlock,
                               boolean confirmed, String evidence) {
    public WindowDefinition {
        if (id == null || id.isBlank()) {
            throw new IllegalArgumentException("window id must not be blank");
        }
        area = area == null ? "" : area;
        if (trigger == null) {
            throw new IllegalArgumentException("window '" + id + "' has no trigger");
        }
        if (blocks == null || blocks.isEmpty()) {
            throw new IllegalArgumentException("window '" + id + "' has no board blocks");
        }
        blocks = List.copyOf(blocks);
        sill = sill == null ? List.of() : List.copyOf(sill);
        boardBlock = boardBlock == null ? "" : boardBlock.trim();
        evidence = evidence == null ? "" : evidence;
    }
}
