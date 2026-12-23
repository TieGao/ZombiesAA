package io.github.zombiesaa.map;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Optional;

/** Parsed, immutable runtime view of one {@code maps/<id>.yml} file. */
public final class MapDefinition {
    private final String id;
    private final String displayName;
    private final String world;
    private final SpawnPos spawn;
    private final boolean spawnConfirmed;
    private final String spawnNote;
    private final int maxPlayers;
    private final List<DoorDefinition> doors;
    private final List<WindowDefinition> windows;
    private final List<SpawnPointDefinition> spawnPoints;
    private final List<RoundDefinition> rounds;
    private final List<ComponentDefinition> components;
    private final List<String> luckyChestPool;
    /** 3 fixed "street" spawn points for Giant-type bosses (tofix3 + user POV 17:2x). */
    private final List<SpawnPos> giantSpawnPoints;
    /** Fixed ring points for Ghasts (street spawn, upside down, stationary; user analysis 18:0x). */
    private final List<SpawnPos> ghastSpawnPoints;

    public MapDefinition(final String id, final String displayName, final String world,
                         final SpawnPos spawn, final boolean spawnConfirmed, final String spawnNote,
                         final int maxPlayers, final List<DoorDefinition> doors,
                         final List<WindowDefinition> windows,
                         final List<SpawnPointDefinition> spawnPoints,
                         final List<RoundDefinition> rounds) {
        this(id, displayName, world, spawn, spawnConfirmed, spawnNote, maxPlayers, doors,
                windows, spawnPoints, rounds, List.of(),
                List.of("skill:heal", "skill:lightning_rod",
                        "weapon:flamethrower", "weapon:gold_digger", "weapon:puncher", "weapon:zapper",
                        "weapon:rainbow_rifle", "weapon:double_barrel_shotgun"));
    }

    public MapDefinition(final String id, final String displayName, final String world,
                         final SpawnPos spawn, final boolean spawnConfirmed, final String spawnNote,
                         final int maxPlayers, final List<DoorDefinition> doors,
                         final List<WindowDefinition> windows,
                         final List<SpawnPointDefinition> spawnPoints,
                         final List<RoundDefinition> rounds,
                         final List<ComponentDefinition> components,
                         final List<String> luckyChestPool) {
        this(id, displayName, world, spawn, spawnConfirmed, spawnNote, maxPlayers, doors,
                windows, spawnPoints, rounds, components, luckyChestPool, List.of());
    }

    public MapDefinition(final String id, final String displayName, final String world,
                         final SpawnPos spawn, final boolean spawnConfirmed, final String spawnNote,
                         final int maxPlayers, final List<DoorDefinition> doors,
                         final List<WindowDefinition> windows,
                         final List<SpawnPointDefinition> spawnPoints,
                         final List<RoundDefinition> rounds,
                         final List<ComponentDefinition> components,
                         final List<String> luckyChestPool,
                         final List<SpawnPos> giantSpawnPoints) {
        this(id, displayName, world, spawn, spawnConfirmed, spawnNote, maxPlayers, doors, windows,
                spawnPoints, rounds, components, luckyChestPool, giantSpawnPoints, List.of());
    }

    public MapDefinition(final String id, final String displayName, final String world,
                         final SpawnPos spawn, final boolean spawnConfirmed, final String spawnNote,
                         final int maxPlayers, final List<DoorDefinition> doors,
                         final List<WindowDefinition> windows,
                         final List<SpawnPointDefinition> spawnPoints,
                         final List<RoundDefinition> rounds,
                         final List<ComponentDefinition> components,
                         final List<String> luckyChestPool,
                         final List<SpawnPos> giantSpawnPoints,
                         final List<SpawnPos> ghastSpawnPoints) {
        if (id == null || id.isBlank()) {
            throw new IllegalArgumentException("map id must not be blank");
        }
        this.id = id;
        this.displayName = displayName == null || displayName.isBlank() ? id : displayName;
        this.world = world == null ? "" : world;
        if (spawn == null) {
            throw new IllegalArgumentException("map '" + id + "' has no spawn");
        }
        this.spawn = spawn;
        this.spawnConfirmed = spawnConfirmed;
        this.spawnNote = spawnNote == null ? "" : spawnNote;
        this.maxPlayers = Math.max(1, Math.min(4, maxPlayers));
        this.doors = List.copyOf(doors == null ? List.of() : doors);
        this.windows = List.copyOf(windows == null ? List.of() : windows);
        this.spawnPoints = List.copyOf(spawnPoints == null ? List.of() : spawnPoints);
        this.rounds = List.copyOf(rounds == null ? List.of() : rounds);
        this.components = List.copyOf(components == null ? List.of() : components);
        this.luckyChestPool = List.copyOf(luckyChestPool == null ? List.of() : luckyChestPool);
        this.giantSpawnPoints = List.copyOf(giantSpawnPoints == null ? List.of() : giantSpawnPoints);
        this.ghastSpawnPoints = List.copyOf(ghastSpawnPoints == null ? List.of() : ghastSpawnPoints);
    }

    public String id() {
        return id;
    }

    public String displayName() {
        return displayName;
    }

    public String world() {
        return world;
    }

    public SpawnPos spawn() {
        return spawn;
    }

    public boolean spawnConfirmed() {
        return spawnConfirmed;
    }

    public String spawnNote() {
        return spawnNote;
    }

    public int maxPlayers() {
        return maxPlayers;
    }

    public List<DoorDefinition> doors() {
        return doors;
    }

    public List<WindowDefinition> windows() {
        return windows;
    }

    public List<SpawnPointDefinition> spawnPoints() {
        return spawnPoints;
    }

    public List<RoundDefinition> rounds() {
        return rounds;
    }

    /** M4 machine/switch trigger definitions, in YAML order. */
    public List<ComponentDefinition> components() {
        return components;
    }

    /** Lucky Chest reward tokens ({@code weapon:<id>} / {@code skill:<id>}). */
    public List<String> luckyChestPool() {
        return luckyChestPool;
    }

    /** Fixed Giant "street" spawn points (empty = giants use the normal window spawn points). */
    public List<SpawnPos> giantSpawnPoints() {
        return giantSpawnPoints;
    }

    /** Fixed Ghast ring points (empty = ghasts use the normal window spawn points). */
    public List<SpawnPos> ghastSpawnPoints() {
        return ghastSpawnPoints;
    }

    public Optional<DoorDefinition> doorAt(final BlockPos pos) {
        if (pos == null) {
            return Optional.empty();
        }
        for (final DoorDefinition door : doors) {
            if (door.trigger().equals(pos)) {
                return Optional.of(door);
            }
        }
        return Optional.empty();
    }

    /**
     * Finds the M4 component whose main trigger or one of its
     * {@code extra-triggers} is exactly {@code pos}. Extra triggers route to
     * the same component (e.g. both halves of a double chest).
     */
    public Optional<ComponentDefinition> componentAt(final BlockPos pos) {
        if (pos == null) {
            return Optional.empty();
        }
        for (final ComponentDefinition component : components) {
            if (component.matchesTrigger(pos)) {
                return Optional.of(component);
            }
        }
        return Optional.empty();
    }

    /**
     * Area-trigger lookup for right-clicks on blocks that are not an exact
     * trigger: returns the nearest component with {@code radius > 0} whose main
     * trigger block center is within its configured radius of {@code pos}'s
     * block center (center-to-center Euclidean distance). Inclusive at the
     * boundary ({@code distance <= radius}); equal distances keep the first
     * component in YAML order. Components with radius 0 are never returned, so
     * exact-only machines such as the Ultimate Machine cannot be triggered
     * from a nearby block.
     */
    public Optional<ComponentDefinition> componentNear(final BlockPos pos) {
        if (pos == null) {
            return Optional.empty();
        }
        ComponentDefinition best = null;
        double bestDistSq = Double.POSITIVE_INFINITY;
        for (final ComponentDefinition component : components) {
            final double radius = component.radius();
            if (radius <= 0.0 || !component.interactionCells().isEmpty()) {
                continue;
            }
            // Block centers are (x+0.5, y+0.5, z+0.5) for both the trigger and
            // the clicked block, so the squared center distance equals the
            // squared difference of the integer coordinates.
            final double dx = component.trigger().x() - pos.x();
            final double dy = component.trigger().y() - pos.y();
            final double dz = component.trigger().z() - pos.z();
            final double distSq = dx * dx + dy * dy + dz * dz;
            if (distSq <= radius * radius && distSq < bestDistSq) {
                bestDistSq = distSq;
                best = component;
            }
        }
        return Optional.ofNullable(best);
    }

    /** Finds a configured component by its stable id. */
    public Optional<ComponentDefinition> component(final String componentId) {
        if (componentId == null) {
            return Optional.empty();
        }
        for (final ComponentDefinition component : components) {
            if (component.id().equals(componentId)) {
                return Optional.of(component);
            }
        }
        return Optional.empty();
    }

    /**
     * Finds a window whose repair trigger or one of whose board blocks was
     * clicked. Clicking a surviving board is accepted as a convenience so a
     * partially broken window can still be repaired from the remaining boards.
     */
    public Optional<WindowDefinition> windowForInteraction(final BlockPos pos) {
        if (pos == null) {
            return Optional.empty();
        }
        for (final WindowDefinition window : windows) {
            if (window.trigger().equals(pos) || window.blocks().contains(pos)) {
                return Optional.of(window);
            }
        }
        return Optional.empty();
    }

    public Optional<RoundDefinition> round(final int number) {
        for (final RoundDefinition round : rounds) {
            if (round.number() == number) {
                return Optional.of(round);
            }
        }
        return Optional.empty();
    }

    public int maxRound() {
        int max = 0;
        for (final RoundDefinition round : rounds) {
            max = Math.max(max, round.number());
        }
        return max;
    }

    /** Ordered list of configured rounds (by number) for runtime spawning. */
    public List<RoundDefinition> orderedRounds() {
        final List<RoundDefinition> result = new ArrayList<>(rounds);
        result.sort((a, b) -> Integer.compare(a.number(), b.number()));
        return Collections.unmodifiableList(result);
    }
}
