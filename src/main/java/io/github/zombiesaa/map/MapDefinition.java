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

    public MapDefinition(final String id, final String displayName, final String world,
                         final SpawnPos spawn, final boolean spawnConfirmed, final String spawnNote,
                         final int maxPlayers, final List<DoorDefinition> doors,
                         final List<WindowDefinition> windows,
                         final List<SpawnPointDefinition> spawnPoints,
                         final List<RoundDefinition> rounds) {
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
