package io.github.zombiesaa.bootstrap;
import io.github.zombiesaa.core.session.GameRules;

import io.github.zombiesaa.platform.WorldView;
import org.bukkit.Bukkit;
import org.bukkit.GameRule;
import org.bukkit.Location;
import org.bukkit.World;
import org.bukkit.WorldCreator;
import org.bukkit.configuration.ConfigurationSection;

import java.io.File;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Loads the captured Zombies maps as additional Bukkit worlds.
 *
 * The Arcade Lobby is the server's level-name (main world). Every other world
 * is loaded from a populated folder in the server container, in the same way
 * the TowerWars remake loads its extra arenas.
 */
public final class WorldManager implements WorldView {
    /**
     * Fixed time of day for every configured world (18000 ticks = midnight).
     * The user confirmed in game on 2026-12-19 ("现在游戏里的时间就是我想要的了")
     * that midnight is the intended look for the Alien Arcadium scene, so the
     * time is frozen instead of drifting with the server clock.
     */
    public static final long FIXED_WORLD_TIME_TICKS = 18_000L;

    private final ZombiesAAPlugin plugin;
    private final Map<String, World> worlds = new LinkedHashMap<>();
    private final Map<String, Location> spawns = new LinkedHashMap<>();
    private final Map<String, Boolean> mainFlags = new LinkedHashMap<>();

    public WorldManager(final ZombiesAAPlugin plugin) {
        this.plugin = plugin;
    }

    public void loadConfiguredWorlds() {
        worlds.clear();
        spawns.clear();
        mainFlags.clear();

        final ConfigurationSection root = plugin.getConfig().getConfigurationSection("worlds");
        if (root == null) {
            plugin.getLogger().warning("config.yml has no 'worlds' section");
            return;
        }

        for (final String key : root.getKeys(false)) {
            final ConfigurationSection section = root.getConfigurationSection(key);
            if (section == null) {
                continue;
            }
            // ArcadeCore owns every shared lobby world (loading, spawn, time,
            // weather, protection and GameRules). Existing server configs may
            // still contain a legacy `lobby`/`main` entry; never claim it here.
            if ("lobby".equalsIgnoreCase(key) || section.getBoolean("main", false)) {
                plugin.getLogger().info("Skipping world entry '" + key
                        + "': lobby worlds are owned by ArcadeCore.");
                continue;
            }
            final String worldName = section.getString("world");
            if (worldName == null || worldName.isBlank()) {
                plugin.getLogger().warning("World entry '" + key + "' has no world name; skipping");
                continue;
            }
            if (!section.getBoolean("enabled", true)) {
                plugin.getLogger().info("World entry '" + key + "' is disabled; skipping");
                continue;
            }

            World world = Bukkit.getWorld(worldName);
            if (world == null) {
                world = loadOrReport(worldName);
            }
            if (world == null) {
                continue;
            }

            final boolean main = section.getBoolean("main", false);
            worlds.put(key, world);
            mainFlags.put(key, main);
            applyGameRules(world, key, main);
            // Freeze every world at the user-approved fixed time (2026-12-19):
            // AA is meant to play at midnight; previously only the non-main
            // worlds had the daylight cycle disabled, so the captured time
            // drifted and the scene could end up at an arbitrary hour.
            world.setTime(FIXED_WORLD_TIME_TICKS);
            world.setStorm(false);
            world.setThundering(false);

            Location spawn = readSpawn(section, world);
            if (spawn == null) {
                spawn = world.getSpawnLocation();
            } else {
                world.setSpawnLocation(spawn.getBlockX(), spawn.getBlockY(), spawn.getBlockZ());
            }
            spawns.put(key, spawn);
            plugin.getLogger().info("Ready world '" + key + "' -> " + world.getName()
                    + " (chunks=" + world.getLoadedChunks().length + ", spawn="
                    + spawn.getBlockX() + "," + spawn.getBlockY() + "," + spawn.getBlockZ()
                    + (main ? ", main" : "") + ")");
        }
    }

    private World loadOrReport(final String worldName) {
        final File worldDir = new File(plugin.getServer().getWorldContainer(), worldName);
        final boolean topLevelWorld = new File(worldDir, "level.dat").exists();
        // Paper 26.2 moves additional dimensions into
        // <main-world>/dimensions/minecraft/<lowercase-world-name>/ after the
        // first load. Accept that layout on subsequent boots as well.
        final String mainWorldName = plugin.getServer().getWorlds().isEmpty()
                ? "ArcadeLobby"
                : plugin.getServer().getWorlds().get(0).getName();
        final File mainWorldFolder = new File(plugin.getServer().getWorldContainer(), mainWorldName);
        final File migratedDimension = new File(mainWorldFolder,
                "dimensions/minecraft/" + worldName.toLowerCase(java.util.Locale.ROOT));
        final boolean migratedWorld = new File(migratedDimension, "region").isDirectory()
                || new File(migratedDimension, "data").isDirectory();
        if (!topLevelWorld && !migratedWorld) {
            plugin.getLogger().warning("World folder '" + worldDir.getPath()
                    + "' has no level.dat and no migrated dimension at '"
                    + migratedDimension.getPath()
                    + "'; skipping. The server will not generate a replacement map.");
            return null;
        }
        try {
            final World world = Bukkit.createWorld(new WorldCreator(worldName));
            if (world == null) {
                plugin.getLogger().warning("Bukkit refused to load world '" + worldName + "'");
                return null;
            }
            plugin.getLogger().info("Loaded world '" + worldName + "' from " + worldDir.getPath());
            return world;
        } catch (final RuntimeException ex) {
            plugin.getLogger().warning("Failed to load world '" + worldName + "': " + ex);
            return null;
        }
    }

    private void applyGameRules(final World world, final String key, final boolean main) {
        world.setGameRule(GameRule.DO_MOB_SPAWNING, false);
        world.setGameRule(GameRule.MOB_GRIEFING, false);
        world.setGameRule(GameRule.DO_FIRE_TICK, false);
        world.setGameRule(GameRule.KEEP_INVENTORY, true);
        // Freeze the time of day for every world (including the lobby): the
        // fixed midnight look was explicitly approved by the user.
        world.setGameRule(GameRule.DO_DAYLIGHT_CYCLE, false);
        world.setGameRule(GameRule.DO_WEATHER_CYCLE, false);
        if (!main) {
            world.setGameRule(GameRule.ANNOUNCE_ADVANCEMENTS, false);
            // All in-game healing is provided by HealthRegenManager at a fixed
            // slow rate; vanilla natural healing (especially the fast heal
            // from full-hunger saturation) must not bypass that balance.
            world.setGameRule(org.bukkit.GameRules.NATURAL_HEALTH_REGENERATION, false);
        }
    }

    private Location readSpawn(final ConfigurationSection section, final World world) {
        final List<Double> coordinates = section.getDoubleList("spawn");
        if (coordinates.size() < 3) {
            return null;
        }
        return new Location(world, coordinates.get(0), coordinates.get(1), coordinates.get(2));
    }

    public World getWorld(final String key) {
        return worlds.get(key);
    }

    public Location getSpawn(final String key) {
        final Location location = spawns.get(key);
        return location == null ? null : location.clone();
    }

    public boolean isMain(final String key) {
        return Boolean.TRUE.equals(mainFlags.get(key));
    }

    public List<String> loadedWorldKeys() {
        return new ArrayList<>(worlds.keySet());
    }

    public Map<String, World> snapshot() {
        return Collections.unmodifiableMap(worlds);
    }
}
