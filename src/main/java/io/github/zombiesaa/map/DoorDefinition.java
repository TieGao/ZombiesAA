package io.github.zombiesaa.map;

import java.util.List;

/**
 * A payable map door (M2 buys one door at a fixed price).
 *
 * @param id        stable config id, e.g. {@code "bumper_entry"}
 * @param name      display name, e.g. {@code "Bumper Cars"}
 * @param cost      gold price
 * @param trigger   the block the player right-clicks to pay
 * @param blocks    barrier blocks that are snapshotted and replaced with air when opened
 * @param confirmed whether the coordinates were verified against the world
 * @param evidence  where the coordinates came from
 * @param area      the map area/room this door unlocks (e.g. {@code bumper_cars});
 *                  blank means "no area gating" (kept for pre-free-roaming maps)
 * @param blockMaterials optional material per body block (aligned with {@code blocks});
 *                  used to deterministically re-seal the door at game start
 */
public record DoorDefinition(String id, String name, long cost, BlockPos trigger,
                             List<BlockPos> blocks, boolean confirmed, String evidence,
                             String area, List<String> blockMaterials) {
    public DoorDefinition {
        if (id == null || id.isBlank()) {
            throw new IllegalArgumentException("door id must not be blank");
        }
        name = name == null || name.isBlank() ? id : name;
        if (cost < 0L) {
            throw new IllegalArgumentException("door cost must be >= 0: " + cost);
        }
        if (trigger == null) {
            throw new IllegalArgumentException("door '" + id + "' has no trigger");
        }
        if (blocks == null || blocks.isEmpty()) {
            throw new IllegalArgumentException("door '" + id + "' has no barrier blocks");
        }
        blocks = List.copyOf(blocks);
        evidence = evidence == null ? "" : evidence;
        area = area == null ? "" : area.trim();
        blockMaterials = blockMaterials == null ? List.of() : List.copyOf(blockMaterials);
    }
}
