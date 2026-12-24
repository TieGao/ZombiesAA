package io.github.zombiesaa.platform;

import org.bukkit.Location;
import org.bukkit.World;

import java.util.List;
import java.util.Map;

/**
 * P6 (R6-01/R6-04): the narrow world access used by runtime/lower layers.
 *
 * <p>Implemented by the bootstrap {@code WorldView}; lower packages depend
 * on this small port instead of importing the bootstrap package, which keeps
 * the bootstrap -> runtime -> domain direction acyclic.</p>
 */
public interface WorldView {

    /** Live loaded-world snapshot (key -> Bukkit world). */
    Map<String, World> snapshot();

    /** Spawn location for a world key, or null when unknown. */
    Location getSpawn(String key);

    /** Whether the given key is the server's main world. */
    boolean isMain(String key);

    /** Keys of all currently loaded configured worlds. */
    List<String> loadedWorldKeys();

    /** Reloads configured worlds from the plugin configuration. */
    void loadConfiguredWorlds();
}
