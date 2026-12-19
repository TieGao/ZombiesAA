package io.github.zombiesaa.mark;

import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.World;
import org.bukkit.block.Block;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.entity.Player;
import org.bukkit.plugin.java.JavaPlugin;

import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.time.OffsetDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

/**
 * Persists map-authoring marks (buildings / points / unlock points) that an
 * admin drops while standing in the world. Marks are written to
 * {@code plugins/ZombiesAA/marks.yml} so they survive restarts and can be
 * hand-edited or later converted into {@code maps/aa.yml} entries.
 *
 * <p>An admin runs {@code /zombiesmark add <category> <label>} while standing
 * where they want the mark, or {@code /zombiesmark block <category> <label>}
 * while looking at the exact block that should become a trigger (door / window
 * / machine). Each mark records both the player's standing location (x,y,z,
 * yaw, pitch) and, for the block variant, the targeted block coordinates.</p>
 */
public final class MarkManager {

    /** Categories an admin can tag. Kept deliberately small and self-explanatory. */
    public static final List<String> CATEGORIES = List.of(
            "building", "area", "spawn", "door", "window", "machine",
            "perk", "ultimate", "lucky", "power", "team", "spawnpoint", "note");

    /** One saved mark. {@code blockX/Y/Z} are only set for the block variant. */
    public record Mark(String id, String category, String label, String world,
                       double x, double y, double z, float yaw, float pitch,
                       Integer blockX, Integer blockY, Integer blockZ,
                       String createdBy, String createdAt) {

        public boolean hasBlock() {
            return blockX != null && blockY != null && blockZ != null;
        }

        public String locText() {
            return String.format(Locale.ROOT, "%.1f,%.1f,%.1f", x, y, z);
        }

        public String blockText() {
            return hasBlock() ? (blockX + "," + blockY + "," + blockZ) : "-";
        }
    }

    private static final DateTimeFormatter TIMESTAMP = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss");

    private final JavaPlugin plugin;
    private final File file;
    private final List<Mark> marks = new ArrayList<>();
    private final File doorMarksFile;
    private final Map<String, LinkedHashMap<String, String>> doorMarks = new LinkedHashMap<>();
    private final Map<UUID, String> doorCapture = new HashMap<>();

    public MarkManager(final JavaPlugin plugin) {
        this.plugin = plugin;
        this.file = new File(plugin.getDataFolder(), "marks.yml");
        this.doorMarksFile = new File(plugin.getDataFolder(), "door_marks.yml");
        load();
        loadDoorMarks();
    }

    public File file() {
        return file;
    }

    public void load() {
        marks.clear();
        if (!file.exists()) {
            return;
        }
        final YamlConfiguration cfg = YamlConfiguration.loadConfiguration(file);
        for (final Map<?, ?> raw : cfg.getMapList("marks")) {
            try {
                marks.add(new Mark(
                        str(raw.get("id")),
                        str(raw.get("category")),
                        str(raw.get("label")),
                        str(raw.get("world")),
                        dbl(raw.get("x")), dbl(raw.get("y")), dbl(raw.get("z")),
                        (float) dbl(raw.get("yaw")), (float) dbl(raw.get("pitch")),
                        integer(raw.get("block-x")), integer(raw.get("block-y")), integer(raw.get("block-z")),
                        str(raw.get("by")), str(raw.get("at"))));
            } catch (final RuntimeException ignored) {
                // Skip a single malformed entry rather than losing the whole file.
            }
        }
    }

    public void save() {
        final YamlConfiguration cfg = new YamlConfiguration();
        final List<Map<String, Object>> out = new ArrayList<>();
        for (final Mark m : marks) {
            final Map<String, Object> e = new LinkedHashMap<>();
            e.put("id", m.id());
            e.put("category", m.category());
            e.put("label", m.label());
            e.put("world", m.world());
            e.put("x", round3(m.x()));
            e.put("y", round3(m.y()));
            e.put("z", round3(m.z()));
            e.put("yaw", (double) m.yaw());
            e.put("pitch", (double) m.pitch());
            if (m.hasBlock()) {
                e.put("block-x", m.blockX());
                e.put("block-y", m.blockY());
                e.put("block-z", m.blockZ());
            }
            e.put("by", m.createdBy());
            e.put("at", m.createdAt());
            out.add(e);
        }
        cfg.set("marks", out);
        try {
            if (!plugin.getDataFolder().exists()) {
                plugin.getDataFolder().mkdirs();
            }
            cfg.save(file);
        } catch (final IOException ex) {
            plugin.getLogger().warning("Failed to save marks.yml: " + ex.getMessage());
        }
    }

    /**
     * Adds a mark at the player's current location.
     *
     * @param targetedBlock when true, also records the block the player is
     *                      looking at (up to 8 blocks) as the trigger block.
     */
    public Mark add(final String category, final String label, final Player player, final boolean targetedBlock) {
        final String cat = category.toLowerCase(Locale.ROOT);
        final Location loc = player.getLocation();
        Integer bx = null;
        Integer by = null;
        Integer bz = null;
        if (targetedBlock) {
            final Block block = player.getTargetBlockExact(8);
            if (block != null && block.getType() != Material.AIR) {
                bx = block.getX();
                by = block.getY();
                bz = block.getZ();
            }
        }
        final Mark mark = new Mark(
                nextId(cat), cat, label,
                loc.getWorld() == null ? "?" : loc.getWorld().getName(),
                loc.getX(), loc.getY(), loc.getZ(), loc.getYaw(), loc.getPitch(),
                bx, by, bz, player.getName(), OffsetDateTime.now().format(TIMESTAMP));
        marks.add(mark);
        save();
        return mark;
    }

    private String nextId(final String category) {
        int max = 0;
        final String prefix = category + "-";
        for (final Mark m : marks) {
            if (m.id().startsWith(prefix)) {
                try {
                    max = Math.max(max, Integer.parseInt(m.id().substring(prefix.length())));
                } catch (final NumberFormatException ignored) {
                    // Non-numeric suffix; ignore for numbering.
                }
            }
        }
        return prefix + (max + 1);
    }

    public List<Mark> list(final String categoryOrAll) {
        if (categoryOrAll == null || categoryOrAll.isBlank() || "all".equalsIgnoreCase(categoryOrAll)) {
            return List.copyOf(marks);
        }
        return marks.stream().filter(m -> m.category().equalsIgnoreCase(categoryOrAll)).toList();
    }

    public Optional<Mark> find(final String id) {
        if (id == null) {
            return Optional.empty();
        }
        return marks.stream().filter(m -> m.id().equalsIgnoreCase(id)).findFirst();
    }

    public boolean remove(final String id) {
        final Optional<Mark> match = find(id);
        if (match.isEmpty()) {
            return false;
        }
        marks.remove(match.get());
        save();
        return true;
    }

    public int clear(final String categoryOrAll) {
        if (categoryOrAll == null || categoryOrAll.isBlank() || "all".equalsIgnoreCase(categoryOrAll)) {
            final int n = marks.size();
            marks.clear();
            save();
            return n;
        }
        final int before = marks.size();
        marks.removeIf(m -> m.category().equalsIgnoreCase(categoryOrAll));
        final int n = before - marks.size();
        if (n > 0) {
            save();
        }
        return n;
    }

    public Location toLocation(final Mark mark) {
        final World world = mark.world() == null ? null : Bukkit.getWorld(mark.world());
        if (world == null) {
            return null;
        }
        return new Location(world, mark.x(), mark.y(), mark.z(), mark.yaw(), mark.pitch());
    }

    /** Comma list of the valid categories, for help text and completion. */
    public static String categoriesText() {
        return String.join(", ", CATEGORIES);
    }

    private static double round3(final double v) {
        return Math.round(v * 1000.0) / 1000.0;
    }

    private static String str(final Object o) {
        return o == null ? "" : String.valueOf(o);
    }

    private static double dbl(final Object o) {
        return o instanceof final Number n ? n.doubleValue() : 0.0;
    }

    private static Integer integer(final Object o) {
        if (o instanceof final Number n) {
            return n.intValue();
        }
        if (o == null) {
            return null;
        }
        try {
            return Integer.valueOf(String.valueOf(o).trim());
        } catch (final NumberFormatException ex) {
            return null;
        }
    }

    // ---------------------------------------------------------- door marking

    /** Starts recording every block {@code player} breaks as a body block of {@code doorId}. */
    public void beginDoorCapture(final Player player, final String doorId) {
        doorCapture.put(player.getUniqueId(), doorId.toLowerCase(Locale.ROOT));
    }

    public boolean isCapturing(final Player player) {
        return doorCapture.containsKey(player.getUniqueId());
    }

    public String capturingDoor(final Player player) {
        return doorCapture.get(player.getUniqueId());
    }

    /** Records one broken block (its exact BlockData) under the active door. Returns count or -1. */
    public int captureBlock(final Player player, final Block block) {
        final String doorId = doorCapture.get(player.getUniqueId());
        if (doorId == null) {
            return -1;
        }
        final String key = block.getX() + "," + block.getY() + "," + block.getZ();
        final LinkedHashMap<String, String> m =
                doorMarks.computeIfAbsent(doorId, k -> new LinkedHashMap<>());
        m.put(key, block.getBlockData().getAsString());
        saveDoorMarks();
        return m.size();
    }

    /** Stops capturing; returns a summary (or null if not capturing). */
    public String stopDoorCapture(final Player player) {
        final String doorId = doorCapture.remove(player.getUniqueId());
        if (doorId == null) {
            return null;
        }
        final LinkedHashMap<String, String> m = doorMarks.getOrDefault(doorId, new LinkedHashMap<>());
        return doorId + " (" + m.size() + " blocks)";
    }

    public Map<String, Integer> doorMarkCounts() {
        final Map<String, Integer> out = new LinkedHashMap<>();
        for (final Map.Entry<String, LinkedHashMap<String, String>> e : doorMarks.entrySet()) {
            out.put(e.getKey(), e.getValue().size());
        }
        return out;
    }

    public LinkedHashMap<String, String> doorMarksFor(final String doorId) {
        return doorMarks.getOrDefault(doorId == null ? "" : doorId.toLowerCase(Locale.ROOT),
                new LinkedHashMap<>());
    }

    public void clearDoorMarks(final String doorId) {
        doorMarks.remove(doorId == null ? "" : doorId.toLowerCase(Locale.ROOT));
        saveDoorMarks();
    }

    /** Door ids from the bundled map (for completion) plus any already-marked ids. */
    public List<String> doorIds() {
        final List<String> out = new ArrayList<>();
        try (InputStream in = plugin.getResource("maps/aa.yml")) {
            if (in != null) {
                final YamlConfiguration cfg = new YamlConfiguration();
                cfg.load(new InputStreamReader(in, StandardCharsets.UTF_8));
                for (final Map<?, ?> m : cfg.getMapList("doors")) {
                    final Object id = m.get("id");
                    if (id != null) {
                        out.add(String.valueOf(id));
                    }
                }
            }
        } catch (final Exception ignored) {
            // completion only
        }
        for (final String k : doorMarks.keySet()) {
            if (!out.contains(k)) {
                out.add(k);
            }
        }
        return out;
    }

    private void loadDoorMarks() {
        doorMarks.clear();
        if (!doorMarksFile.exists()) {
            return;
        }
        final YamlConfiguration cfg = YamlConfiguration.loadConfiguration(doorMarksFile);
        for (final Map<?, ?> raw : cfg.getMapList("door-marks")) {
            final String door = str(raw.get("door"));
            if (door.isBlank()) {
                continue;
            }
            final int x = (int) dbl(raw.get("x"));
            final int y = (int) dbl(raw.get("y"));
            final int z = (int) dbl(raw.get("z"));
            final String block = str(raw.get("block"));
            doorMarks.computeIfAbsent(door.toLowerCase(Locale.ROOT), k -> new LinkedHashMap<>())
                    .put(x + "," + y + "," + z, block);
        }
    }

    private void saveDoorMarks() {
        final YamlConfiguration cfg = new YamlConfiguration();
        final List<Map<String, Object>> list = new ArrayList<>();
        for (final Map.Entry<String, LinkedHashMap<String, String>> de : doorMarks.entrySet()) {
            for (final Map.Entry<String, String> be : de.getValue().entrySet()) {
                final String[] p = be.getKey().split(",");
                final Map<String, Object> e = new LinkedHashMap<>();
                e.put("door", de.getKey());
                e.put("x", Integer.parseInt(p[0]));
                e.put("y", Integer.parseInt(p[1]));
                e.put("z", Integer.parseInt(p[2]));
                e.put("block", be.getValue());
                list.add(e);
            }
        }
        cfg.set("door-marks", list);
        try {
            if (!plugin.getDataFolder().exists()) {
                plugin.getDataFolder().mkdirs();
            }
            cfg.save(doorMarksFile);
        } catch (final IOException ex) {
            plugin.getLogger().warning("Failed to save door_marks.yml: " + ex.getMessage());
        }
    }
}
