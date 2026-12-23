package io.github.zombiesaa.runtime;

import io.github.zombiesaa.WorldManager;
import io.github.zombiesaa.ZombiesAAPlugin;
import io.github.zombiesaa.components.M4Runtime;
import io.github.zombiesaa.components.SkillItemFactory;
import io.github.zombiesaa.core.map.MapRules;
import io.github.zombiesaa.game.GameRuntimeBase;
import io.github.zombiesaa.game.GameSession;
import io.github.zombiesaa.map.MapDefinition;
import io.github.zombiesaa.weapon.WeaponItemFactory;
import org.bukkit.Location;
import org.bukkit.World;

import java.util.Map;
import java.util.UUID;

/**
 * Read-only <b>port</b> over the one live runtime state (R3-01).
 *
 * <p><b>This is not a snapshot, DTO or second copy of any state.</b> The single
 * implementation is {@link GameRuntimeBase} (wired in phase 2), which returns
 * its existing fields / read-only views directly:</p>
 * <ul>
 *   <li>{@link #session()} and {@link #activeMap()} return the live references;
 *       {@link GameSession} stays the sole authority for economy and rounds.</li>
 *   <li>{@link #maps()} returns a live unmodifiable view of the underlying
 *       map, never a copy.</li>
 *   <li>{@link #zombies()} is the one port whose P3 implementation is reused
 *       from an existing accessor ({@code WeaponCombat.zombies()}, already
 *       required by {@code WeaponContext}); it returns the live backing map
 *       and is read-only by contract. It is deliberately not redeclared in
 *       {@code GameRuntimeBase}; see {@link #zombies()}.</li>
 *   <li>{@link #activeSpawn()} keeps the legacy defensive-clone contract of the
 *       existing accessors ({@code null}-safe, returns a copy).</li>
 *   <li>{@link #mapRules()} returns the {@link MapRules} resolved for the
 *       active map (AA defaults when no map is active).</li>
 * </ul>
 *
 * <p>There are deliberately no mutators here: P3 introduces only this port and
 * the holder skeleton. All writes remain on the existing
 * {@code GameManager} / {@code GameSession} / feature-layer paths until the P4
 * service migration moves them behind explicit services.</p>
 *
 * <p><b>Do not create a second implementation that stores copies of these
 * values.</b> The port exists so future services can depend on a narrow
 * interface while {@code GameRuntimeBase} remains the single owner of the
 * fields during the transition.</p>
 */
public interface GameContext {

    /** The owning plugin instance (live reference). */
    ZombiesAAPlugin plugin();

    /** The single world manager created by the plugin (live reference). */
    WorldManager worldManager();

    /**
     * Live read-only view of the loaded maps, keyed by configured map id in
     * load order. Never a copy; attempt to mutate throws
     * {@link UnsupportedOperationException}.
     */
    Map<String, MapDefinition> maps();

    /**
     * The active {@link GameSession}, or {@code null} when no game is running.
     * This is the authoritative session instance, not a face or a copy.
     */
    GameSession session();

    /** The active map definition, or {@code null} when no map is active. */
    MapDefinition activeMap();

    /** The world of the active session, or {@code null} when none is active. */
    World activeWorld();

    /**
     * The active spawn location, or {@code null} when none is set. Mirrors the
     * existing accessor contract: callers receive a defensive clone, so
     * mutating the returned {@link Location} never changes runtime state.
     */
    Location activeSpawn();

    /**
     * The resolved rules for the active map (the P2 {@code MapRuleResolver} /
     * current active map; AA defaults when no map is active). Never
     * {@code null}.
     */
    MapRules mapRules();

    /** The single weapon item factory (live reference). */
    WeaponItemFactory weaponItems();

    /** The single skill item factory (live reference). */
    SkillItemFactory skillItems();

    /** The single M4 runtime (live reference; never construct another one). */
    M4Runtime m4Runtime();

    /**
     * Live view of currently tracked zombies, keyed by the zombie entity UUID.
     * The key type is deliberately {@link UUID} — it matches
     * {@code GameRuntimeBase.zombies} exactly; there is no String-keyed mirror.
     *
     * <p><b>Read-only by contract.</b> Callers must not mutate the returned
     * map. For this one port P3 deliberately reuses the existing public
     * {@code WeaponCombat.zombies()} accessor (already required by
     * {@code WeaponContext}) instead of redeclaring it in
     * {@code GameRuntimeBase}; that legacy accessor returns the live backing
     * map, so it is not wrapped in {@code Collections.unmodifiableMap}.
     * Wrapping it (or replacing the accessor with a read-only view) is P4
     * cleanup and is recorded as a known limitation in the P3 report.</p>
     */
    Map<UUID, GameRuntimeBase.TrackedZombie> zombies();

    /**
     * Whether session cleanup is currently in progress. Reads the flag on the
     * live runtime; it is not latched anywhere in the runtime package.
     */
    boolean cleaningUp();
}
