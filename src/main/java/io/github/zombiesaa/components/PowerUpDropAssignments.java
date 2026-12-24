package io.github.zombiesaa.components;
import io.github.zombiesaa.components.M4Runtime;
import io.github.zombiesaa.core.content.PowerUpType;

import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * Pure-JDK <b>designated-monster assignment table</b> for the fixed-round
 * power-up schedule (task-52). The old flow spawned a round's scheduled
 * Insta Kill / Max Ammo / Shopping Spree drops on the floor at round start;
 * the new flow assigns each scheduled power-up to one designated tracked
 * monster of that round and drops it <b>at that monster's death location</b>
 * when it is killed.
 *
 * <h2>Designation rule</h2>
 * {@link #prepareRound(int, List, int)} spreads the round's scheduled drops
 * evenly over the round's monster spawn order: for {@code totalMonsters}
 * tracked spawns and {@code dropCount} drops, {@link #designatedOrdinals}
 * returns strictly increasing 1-based ordinals
 * {@code floor(total * (i + 1) / (dropCount + 1))} clamped so that they are
 * distinct and inside {@code 1..total}. {@link #onZombieSpawned(UUID)} counts
 * tracked spawns (<b>including</b> split children / summoned monsters, which
 * are tracked zombies too) and binds the assignment whose ordinal matches the
 * spawning monster's UUID. {@link #onZombieKilled(UUID)} then returns the
 * bound power-up once (marking it dropped) so it can never drop twice.
 *
 * <h2>Transitional fallback</h2>
 * The spawn/kill identity hooks are wired into {@code ZombieManager} (via
 * {@code M4Runtime}), so a live round sees spawn events and uses the
 * pre-bound designated monsters. If no spawn event is ever seen (a legacy
 * caller that only has the location-only death hook, or a direct unit-test
 * scenario), {@link #onUnidentifiedZombieKilled()} (and
 * {@link #onZombieKilled(UUID)} without bound carriers) uses the
 * <b>kill order</b> as the designation: the kill counter advances through the
 * same ordinal list, so the Nth tracked kill still drops at its own death
 * location. As soon as one spawn event is seen, this fallback is disabled and
 * only a pre-bound designated monster can drop its power-up.
 *
 * <h2>Cleanup</h2>
 * {@link #reset()}, {@link #onRoundCleared()} and {@link #onZombiesCleared()}
 * drop every pending/bound assignment so a stale table can never leak into a
 * later round, a skipped round or the next session.
 */
public final class PowerUpDropAssignments {
    /**
     * One scheduled power-up of the current round and the monster designated
     * to drop it. Mutable only through {@link PowerUpDropAssignments}.
     */
    public static final class Assignment {
        private final PowerUpType type;
        private final int designatedOrdinal;
        private UUID monsterId;
        private boolean dropped;

        private Assignment(final PowerUpType type, final int designatedOrdinal) {
            this.type = type;
            this.designatedOrdinal = designatedOrdinal;
        }

        /** The scheduled power-up this assignment is for. */
        public PowerUpType type() {
            return type;
        }

        /** 1-based spawn ordinal (kill ordinal in the legacy fallback) of the designated monster. */
        public int designatedOrdinal() {
            return designatedOrdinal;
        }

        /** UUID of the designated monster once bound, or {@code null} before it spawned. */
        public UUID monsterId() {
            return monsterId;
        }

        /** True once the designated monster died and the power-up was handed out. */
        public boolean dropped() {
            return dropped;
        }
    }

    private int round = -1;
    private int totalMonsters;
    private int ordinalCounter;
    private boolean spawnEventsSeen;
    private final List<Assignment> assignments = new ArrayList<>();
    private final Map<UUID, PowerUpType> carriers = new LinkedHashMap<>();

    /**
     * Clears the whole table and returns to the "no round prepared" state.
     * Used by session end, {@code clearDrops()}, {@code clearZombies()} and
     * round skip.
     */
    public void reset() {
        round = -1;
        totalMonsters = 0;
        ordinalCounter = 0;
        spawnEventsSeen = false;
        assignments.clear();
        carriers.clear();
    }

    /**
     * Replaces the previous round's table with the scheduled power-ups of
     * {@code round}. An empty/null list (or a boss round, whose
     * {@code dropsForRound} is empty) simply leaves the table empty.
     *
     * @param round          round number these assignments belong to
     * @param scheduled      the round's scheduled drops, in table order
     * @param totalMonsters  number of tracked monsters expected in the round
     *                       (round total); values below 1 are treated as the
     *                       drop count so every drop still gets a distinct
     *                       ordinal
     */
    public void prepareRound(final int round, final List<PowerUpType> scheduled, final int totalMonsters) {
        reset();
        if (scheduled == null || scheduled.isEmpty()) {
            return;
        }
        this.round = round;
        this.totalMonsters = Math.max(0, totalMonsters);
        final List<Integer> ordinals = designatedOrdinals(this.totalMonsters, scheduled.size());
        for (int i = 0; i < scheduled.size(); i++) {
            assignments.add(new Assignment(scheduled.get(i), ordinals.get(i)));
        }
    }

    /**
     * Pure designation math: the 1-based spawn ordinals that carry the
     * {@code dropCount} scheduled power-ups of a round with
     * {@code totalMonsters} tracked spawns.
     *
     * <p>The drops are spread evenly through the round:
     * {@code floor(total * (i + 1) / (dropCount + 1))}, clamped to
     * {@code [i + 1, total - (dropCount - 1 - i)]} so the ordinals are always
     * strictly increasing and inside {@code 1..total}. A non-positive
     * {@code totalMonsters} is raised to at least {@code dropCount} (and 1),
     * so a bogus count still yields distinct ordinals {@code 1..dropCount}.
     * {@code dropCount <= 0} yields an empty list.</p>
     */
    public static List<Integer> designatedOrdinals(final int totalMonsters, final int dropCount) {
        if (dropCount <= 0) {
            return List.of();
        }
        final int total = Math.max(Math.max(totalMonsters, 1), dropCount);
        final List<Integer> ordinals = new ArrayList<>(dropCount);
        for (int i = 0; i < dropCount; i++) {
            final int min = i + 1;
            final int max = total - (dropCount - 1 - i);
            final int raw = (int) Math.floor((double) total * (i + 1) / (dropCount + 1));
            ordinals.add(Math.max(min, Math.min(max, raw)));
        }
        return List.copyOf(ordinals);
    }

    /**
     * Records one tracked monster spawn for the current round (spawn order)
     * and binds the pending assignment whose designated ordinal matches.
     *
     * @return the power-up this monster now carries, or {@code null} when it
     *         is not a designated carrier (or no round is prepared)
     */
    public PowerUpType onZombieSpawned(final UUID monsterId) {
        if (round < 0 || monsterId == null) {
            return null;
        }
        spawnEventsSeen = true;
        ordinalCounter++;
        for (final Assignment assignment : assignments) {
            if (!assignment.dropped && assignment.monsterId == null
                    && assignment.designatedOrdinal == ordinalCounter) {
                assignment.monsterId = monsterId;
                carriers.put(monsterId, assignment.type);
                return assignment.type;
            }
        }
        return null;
    }

    /**
     * Records the death of one tracked zombie. A monster pre-bound by
     * {@link #onZombieSpawned(UUID)} drops its assigned power-up here exactly
     * once; every other death returns {@code null}.
     *
     * <p>Transitional fallback: while no spawn event has been seen this round
     * (the spawn identity hooks are not wired yet), the kill itself advances
     * the ordinal counter and the matching assignment is bound to
     * {@code monsterId} and consumed immediately, so the drop still happens
     * at this kill's death location.</p>
     */
    public PowerUpType onZombieKilled(final UUID monsterId) {
        if (round < 0) {
            return null;
        }
        if (monsterId != null) {
            final PowerUpType bound = carriers.remove(monsterId);
            if (bound != null) {
                for (final Assignment assignment : assignments) {
                    if (!assignment.dropped && bound == assignment.type
                            && monsterId.equals(assignment.monsterId)) {
                        assignment.dropped = true;
                        return assignment.type;
                    }
                }
                return null;
            }
        }
        if (!spawnEventsSeen) {
            return consumeByOrdinal(monsterId);
        }
        return null;
    }

    /**
     * Transitional path only, for the old location-only death hook
     * ({@code PowerUpService.onZombieKilled(Location, double, int)}): advances
     * the kill-ordinal designation and returns the matching power-up. Returns
     * {@code null} once any spawn event has been seen this round (the table is
     * then driven by designated monster UUIDs only).
     */
    public PowerUpType onUnidentifiedZombieKilled() {
        if (round < 0 || spawnEventsSeen) {
            return null;
        }
        return consumeByOrdinal(null);
    }

    private PowerUpType consumeByOrdinal(final UUID monsterId) {
        ordinalCounter++;
        for (final Assignment assignment : assignments) {
            if (!assignment.dropped && assignment.monsterId == null
                    && assignment.designatedOrdinal == ordinalCounter) {
                assignment.monsterId = monsterId;
                assignment.dropped = true;
                return assignment.type;
            }
        }
        return null;
    }

    /**
     * Round cleared: returns the still-undropped scheduled power-ups (so the
     * service can log them) and clears the whole table. A designated monster
     * that was never killed therefore never drops after the round is over.
     */
    public List<PowerUpType> onRoundCleared() {
        final List<PowerUpType> leftover = pendingTypes();
        reset();
        return leftover;
    }

    /**
     * {@code clearZombies()}: every bound carrier and pending designation of
     * the current round is forgotten (removed zombies cannot drop any more).
     */
    public void onZombiesCleared() {
        reset();
    }

    // ------------------------------------------------------------------
    // Read-only views for logs / tests
    // ------------------------------------------------------------------

    /** Round the current table belongs to, or -1 when no round is prepared. */
    public int round() {
        return round;
    }

    /** The round total passed to {@link #prepareRound}. */
    public int totalMonsters() {
        return totalMonsters;
    }

    /** Number of tracked spawns (or fallback kills) counted this round. */
    public int ordinalCounter() {
        return ordinalCounter;
    }

    /** True once at least one spawn identity event was seen this round. */
    public boolean spawnEventsSeen() {
        return spawnEventsSeen;
    }

    /** Unmodifiable view of the round's assignments in scheduled order. */
    public List<Assignment> assignments() {
        return Collections.unmodifiableList(assignments);
    }

    /** Types of all assignments still owed (neither dropped nor cleared). */
    public List<PowerUpType> pendingTypes() {
        final List<PowerUpType> pending = new ArrayList<>();
        for (final Assignment assignment : assignments) {
            if (!assignment.dropped) {
                pending.add(assignment.type);
            }
        }
        return List.copyOf(pending);
    }

    /** Designated ordinals of the current table, in scheduled order. */
    public List<Integer> designatedOrdinals() {
        final List<Integer> ordinals = new ArrayList<>(assignments.size());
        for (final Assignment assignment : assignments) {
            ordinals.add(assignment.designatedOrdinal);
        }
        return List.copyOf(ordinals);
    }

    /** UUIDs of living designated carriers that have not dropped yet. */
    public List<UUID> boundMonsters() {
        return List.copyOf(carriers.keySet());
    }

    /** True when {@code monsterId} is a bound carrier that has not dropped yet. */
    public boolean isCarrier(final UUID monsterId) {
        return monsterId != null && carriers.containsKey(monsterId);
    }

    /** True when the current table has no assignments at all. */
    public boolean isEmpty() {
        return assignments.isEmpty();
    }

    /** Number of assignments not yet dropped. */
    public int pendingCount() {
        int pending = 0;
        for (final Assignment assignment : assignments) {
            if (!assignment.dropped) {
                pending++;
            }
        }
        return pending;
    }

    /** True when at least one assignment has not been dropped yet. */
    public boolean hasPending() {
        return pendingCount() > 0;
    }
}
