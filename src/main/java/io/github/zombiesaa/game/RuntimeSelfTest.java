package io.github.zombiesaa.game;

import io.github.zombiesaa.map.BlockPos;
import io.github.zombiesaa.map.DoorDefinition;
import io.github.zombiesaa.map.MapDefinition;
import io.github.zombiesaa.map.SpawnPointDefinition;
import io.github.zombiesaa.map.WindowDefinition;
import io.github.zombiesaa.weapon.WeaponItemFactory;
import io.github.zombiesaa.weapon.WeaponType;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import org.bukkit.Bukkit;
import org.bukkit.FluidCollisionMode;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.World;
import org.bukkit.attribute.Attribute;
import org.bukkit.attribute.AttributeInstance;
import org.bukkit.block.Block;
import org.bukkit.block.data.BlockData;
import org.bukkit.entity.Entity;
import org.bukkit.entity.EntityType;
import org.bukkit.entity.Zombie;
import org.bukkit.inventory.EntityEquipment;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.persistence.PersistentDataType;
import org.bukkit.scoreboard.Criteria;
import org.bukkit.scoreboard.DisplaySlot;
import org.bukkit.scoreboard.Objective;
import org.bukkit.scoreboard.Scoreboard;
import org.bukkit.util.RayTraceResult;
import org.bukkit.util.Vector;

import java.util.ArrayList;
import java.util.List;

/**
 * Admin-only, player-free server-side self-test for the M2 Bukkit runtime.
 *
 * <p>It verifies everything that can be checked without a connected client:
 * the loaded map config and safe floor cells, item PDC round-trip, block
 * snapshot/restore, a real zombie spawn with attributes/equipment/PDC, a
 * scoreboard objective, and a block ray trace. It never claims to replace
 * client verification of HUD rendering, clicks, inventory UI or death screens.</p>
 */
final class RuntimeSelfTest {
    private RuntimeSelfTest() {
    }

    static List<String> run(final MapDefinition map, final World world,
                            final WeaponItemFactory weapons, final NamespacedKey zombieKey) {
        final List<String> lines = new ArrayList<>();
        final int[] counts = {0, 0}; // pass, fail

        check(lines, counts, "map.id", "aa".equals(map.id()), "map.id=" + map.id());
        check(lines, counts, "map.world", world.getName().equals(map.world()),
                "configured=" + map.world() + " loaded=" + world.getName());
        check(lines, counts, "map.rounds", map.maxRound() >= 1,
                "maxRound=" + map.maxRound() + " rounds=" + map.rounds().size());
        check(lines, counts, "map.doors.nonempty", !map.doors().isEmpty(), "doors=" + map.doors().size());
        check(lines, counts, "map.windows.nonempty", !map.windows().isEmpty(), "windows=" + map.windows().size());
        check(lines, counts, "map.spawnpoints.nonempty", !map.spawnPoints().isEmpty(),
                "spawnPoints=" + map.spawnPoints().size());
        if (map.spawnPoints().isEmpty()) {
            // A malformed config must produce FAIL lines, not an uncaught
            // IndexOutOfBoundsException from the spawn/raytrace sections.
            counts[1]++;
            lines.add("RUNTIME_SELFTEST_PASS=" + counts[0] + " FAIL=" + counts[1]);
            return lines;
        }

        for (final DoorDefinition door : map.doors()) {
            check(lines, counts, "door." + door.id() + ".trigger_not_in_blocks",
                    !door.blocks().contains(door.trigger()), "trigger=" + door.trigger());
        }
        for (final WindowDefinition window : map.windows()) {
            check(lines, counts, "window." + window.id() + ".trigger_not_in_blocks",
                    !window.blocks().contains(window.trigger()), "trigger=" + window.trigger());
        }

        final Block spawnBlock = world.getBlockAt(floor(map.spawn().x()), floor(map.spawn().y()), floor(map.spawn().z()));
        check(lines, counts, "spawn.feet_air", spawnBlock.getType().isAir(), "block=" + spawnBlock.getType());
        final Block spawnHead = world.getBlockAt(floor(map.spawn().x()), floor(map.spawn().y()) + 1, floor(map.spawn().z()));
        check(lines, counts, "spawn.head_air", spawnHead.getType().isAir(), "block=" + spawnHead.getType());
        final Block spawnBelow = world.getBlockAt(floor(map.spawn().x()), floor(map.spawn().y()) - 1, floor(map.spawn().z()));
        check(lines, counts, "spawn.floor_solid", !spawnBelow.getType().isAir(), "block=" + spawnBelow.getType());

        for (int i = 0; i < map.spawnPoints().size(); i++) {
            final SpawnPointDefinition point = map.spawnPoints().get(i);
            final int bx = floor(point.x());
            final int by = floor(point.y());
            final int bz = floor(point.z());
            final Block feet = world.getBlockAt(bx, by, bz);
            final Block head = world.getBlockAt(bx, by + 1, bz);
            final Block below = world.getBlockAt(bx, by - 1, bz);
            check(lines, counts, "spawnpoint." + i + ".feet_air", feet.getType().isAir(),
                    point.x() + "," + point.y() + "," + point.z() + " block=" + feet.getType());
            check(lines, counts, "spawnpoint." + i + ".head_air", head.getType().isAir(), "block=" + head.getType());
            check(lines, counts, "spawnpoint." + i + ".floor_solid", !below.getType().isAir(),
                    "block=" + below.getType());
        }

        // Item PDC / material / display round-trip.
        for (final WeaponType type : WeaponType.values()) {
            final ItemStack item = weapons.create(type);
            final Material expectedMaterial = switch (type) {
                case KNIFE -> Material.IRON_SWORD;
                case PISTOL -> Material.WOODEN_HOE;
                case RIFLE -> Material.STONE_HOE;
                case SHOTGUN -> Material.IRON_HOE;
            };
            final boolean material = item.getType() == expectedMaterial;
            check(lines, counts, "item." + type.getId() + ".material", material, "material=" + item.getType());
            check(lines, counts, "item." + type.getId() + ".pdc_roundtrip",
                    weapons.weaponOf(item) == type, "weaponOf=" + weapons.weaponOf(item));
            final ItemMeta meta = item.getItemMeta();
            check(lines, counts, "item." + type.getId() + ".meta",
                    meta != null && meta.hasDisplayName() && meta.hasLore() && meta.isUnbreakable(),
                    meta == null ? "meta=null" : "display=" + meta.hasDisplayName()
                            + " lore=" + meta.hasLore() + " unbreakable=" + meta.isUnbreakable());
        }

        // Block snapshot -> AIR -> exact BlockData restore (one window board and one door block).
        final List<BlockPos> blockTargets = new ArrayList<>();
        if (!map.windows().isEmpty()) {
            blockTargets.add(map.windows().get(0).blocks().get(0));
        }
        if (!map.doors().isEmpty()) {
            blockTargets.add(map.doors().get(0).blocks().get(0));
        }
        for (int i = 0; i < blockTargets.size(); i++) {
            final BlockPos pos = blockTargets.get(i);
            final Block block = world.getBlockAt(pos.x(), pos.y(), pos.z());
            final BlockData before = block.getBlockData().clone();
            final boolean wasAir = block.getType().isAir();
            try {
                block.setBlockData(Material.AIR.createBlockData(), false);
                final boolean cleared = block.getType().isAir();
                block.setBlockData(before.clone(), false);
                final boolean restored = block.getBlockData().equals(before);
                check(lines, counts, "block." + i + ".snapshot_restore",
                        !wasAir && cleared && restored,
                        pos + " before=" + before.getMaterial() + " cleared=" + cleared + " restored=" + restored);
            } catch (final RuntimeException ex) {
                block.setBlockData(before.clone(), false);
                check(lines, counts, "block." + i + ".snapshot_restore", false, ex.toString());
            }
        }

        // Real zombie spawn with the same shape of configuration as production.
        final SpawnPointDefinition point = map.spawnPoints().get(0);
        final Location location = new Location(world, point.x(), point.y(), point.z());
        Zombie spawned = null;
        try {
            world.getChunkAt(location);
            final Entity created = world.spawnEntity(location, EntityType.ZOMBIE);
            check(lines, counts, "zombie.spawn_entity", created instanceof Zombie,
                    "created=" + (created == null ? "null" : created.getType()));
            if (created instanceof Zombie zombie) {
                spawned = zombie;
                zombie.setAdult();
                zombie.setShouldBurnInDay(false);
                final AttributeInstance maxHealth = zombie.getAttribute(Attribute.MAX_HEALTH);
                if (maxHealth != null) {
                    maxHealth.setBaseValue(20.0);
                }
                zombie.setHealth(20.0);
                zombie.setRemoveWhenFarAway(false);
                zombie.setCanPickupItems(false);
                zombie.setPersistent(true);
                final EntityEquipment equipment = zombie.getEquipment();
                if (equipment != null) {
                    equipment.setHelmet(new ItemStack(Material.LEATHER_HELMET));
                    equipment.setHelmetDropChance(0.0f);
                }
                zombie.customName(Component.text("SelfTest Zombie", NamedTextColor.RED));
                zombie.setCustomNameVisible(true);
                zombie.getPersistentDataContainer().set(zombieKey, PersistentDataType.STRING, "selftest");
                final String tag = zombie.getPersistentDataContainer().get(zombieKey, PersistentDataType.STRING);
                final AttributeInstance attrs = zombie.getAttribute(Attribute.MAX_HEALTH);
                check(lines, counts, "zombie.max_health", attrs != null && Math.abs(attrs.getValue() - 20.0) < 0.0001,
                        "value=" + (attrs == null ? "null" : attrs.getValue()));
                check(lines, counts, "zombie.pdc_roundtrip", "selftest".equals(tag), "tag=" + tag);
                check(lines, counts, "zombie.helmet",
                        zombie.getEquipment() != null && zombie.getEquipment().getHelmet() != null
                                && zombie.getEquipment().getHelmet().getType() == Material.LEATHER_HELMET,
                        "helmet=" + (zombie.getEquipment() == null || zombie.getEquipment().getHelmet() == null
                                ? "null" : zombie.getEquipment().getHelmet().getType()));
                check(lines, counts, "zombie.health", Math.abs(zombie.getHealth() - 20.0) < 0.0001,
                        "health=" + zombie.getHealth());
                check(lines, counts, "zombie.adult", zombie.isAdult(), "isBaby=" + zombie.isBaby());
            }
        } catch (final RuntimeException ex) {
            check(lines, counts, "zombie.spawn_entity", false, ex.toString());
        } finally {
            if (spawned != null && spawned.isValid()) {
                spawned.remove();
            }
        }

        // Scoreboard API objects (server-side; rendering still needs a client).
        try {
            final Scoreboard board = Bukkit.getScoreboardManager().getNewScoreboard();
            final Objective objective = board.registerNewObjective("aa_selftest", Criteria.DUMMY,
                    Component.text("SELFTEST", NamedTextColor.GOLD));
            objective.setDisplaySlot(DisplaySlot.SIDEBAR);
            objective.numberFormat(io.papermc.paper.scoreboard.numbers.NumberFormat.blank());
            objective.getScore("selftest_line_1").setScore(2);
            objective.getScore("selftest_line_2").setScore(1);
            final boolean added = board.getEntries().contains("selftest_line_1")
                    && board.getEntries().contains("selftest_line_2");
            final int score = objective.getScore("selftest_line_1").getScore();
            board.resetScores("selftest_line_1");
            final boolean removed = !board.getEntries().contains("selftest_line_1");
            check(lines, counts, "scoreboard.api", added && score == 2 && removed,
                    "added=" + added + " score=" + score + " removed=" + removed);
        } catch (final RuntimeException ex) {
            check(lines, counts, "scoreboard.api", false, ex.toString());
        }

        // Ray trace should at least execute without throwing from the spawn eye position.
        try {
            final Location eye = new Location(world, map.spawn().x(), map.spawn().y() + 1.62, map.spawn().z());
            final RayTraceResult blockHit = world.rayTraceBlocks(eye, new Vector(-1, 0, 0), 32.0,
                    FluidCollisionMode.NEVER, true);
            final RayTraceResult entityHit = world.rayTraceEntities(eye, new Vector(-1, 0, 0), 32.0, 0.35,
                    entity -> false);
            check(lines, counts, "raytrace.api", entityHit == null,
                    "blockHit=" + (blockHit != null && blockHit.getHitBlock() != null
                            ? blockHit.getHitBlock().getType() : "none"));
        } catch (final RuntimeException ex) {
            check(lines, counts, "raytrace.api", false, ex.toString());
        }

        lines.add("RUNTIME_SELFTEST_PASS=" + counts[0] + " FAIL=" + counts[1]);
        return lines;
    }

    private static void check(final List<String> lines, final int[] counts,
                              final String name, final boolean ok, final String detail) {
        if (ok) {
            counts[0]++;
        } else {
            counts[1]++;
        }
        lines.add("RUNTIME_CHECK " + name + "=" + (ok ? "PASS" : "FAIL") + " " + detail);
    }

    private static int floor(final double value) {
        return (int) Math.floor(value);
    }
}
