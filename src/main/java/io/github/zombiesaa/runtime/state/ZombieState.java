package io.github.zombiesaa.runtime.state;

import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;

/**
 * Future data shape for round-wave spawn bookkeeping and per-zombie status
 * deadlines (R3-02).
 *
 * <p><b>Not wired yet.</b> No production class reads or writes this holder in
 * P3; the fields of {@code GameRuntimeBase} and {@code ZombieManager} remain
 * the only live state. This holder covers only the representative wave/round
 * spawn subgroup — the tracked-zombie map, AI timers, special-mob timers,
 * entity handles and wave scheduler tasks stay in the live layers (see the P3
 * mapping document).</p>
 *
 * <p>Source mapping:</p>
 * <ul>
 *   <li>{@code waveGeneration}, {@code roundSpawnIndex} &lt;-
 *       {@code ZombieManager.waveGeneration}, {@code ZombieManager.roundSpawnIndex}</li>
 *   <li>{@code spawningWaveIndex}, {@code spawningWaveAtSeconds} &lt;-
 *       {@code ZombieManager.spawningWaveIndex}, {@code ZombieManager.spawningWaveAtSeconds}</li>
 *   <li>{@code wavesSpawned}, {@code wavesTotal}, {@code wavesReleased},
 *       {@code nextWaveAtMillis} &lt;- the same named fields of
 *       {@code GameRuntimeBase}</li>
 *   <li>{@code burnUntil} &lt;- {@code GameRuntimeBase.burnUntil}
 *       (zombie UUID -> Flamethrower burn deadline)</li>
 * </ul>
 *
 * <p>Invariants: {@code 0 <= wavesSpawned <= wavesTotal};
 * {@code wavesReleased.length == wavesTotal}; {@code wavesSpawned} equals the
 * number of {@code true} entries in {@code wavesReleased}; wall-clock fields
 * are {@code >= 0} ({@code 0} means "none"); {@code spawningWaveIndex} and
 * {@code spawningWaveAtSeconds} are {@code -1} when not spawning. Collection
 * getters return live unmodifiable views; the released-flag array getter
 * returns a defensive copy. No field is ever null.</p>
 */
public final class ZombieState {

    private int waveGeneration;
    private int wavesSpawned;
    private int wavesTotal;
    private boolean[] wavesReleased = new boolean[0];
    private long nextWaveAtMillis;
    private int roundSpawnIndex;
    private int spawningWaveIndex = -1;
    private int spawningWaveAtSeconds = -1;
    private final Map<UUID, Long> burnUntil = new LinkedHashMap<>();

    public int getWaveGeneration() {
        return waveGeneration;
    }

    public int getWavesSpawned() {
        return wavesSpawned;
    }

    public int getWavesTotal() {
        return wavesTotal;
    }

    /** Defensive copy of the per-wave released flags (length == {@code wavesTotal}). */
    public boolean[] getWavesReleased() {
        return wavesReleased.clone();
    }

    public long getNextWaveAtMillis() {
        return nextWaveAtMillis;
    }

    /** @throws IllegalArgumentException if {@code nextWaveAtMillis} is negative */
    public void setNextWaveAtMillis(final long nextWaveAtMillis) {
        if (nextWaveAtMillis < 0L) {
            throw new IllegalArgumentException("nextWaveAtMillis must be >= 0, got " + nextWaveAtMillis);
        }
        this.nextWaveAtMillis = nextWaveAtMillis;
    }

    public int getRoundSpawnIndex() {
        return roundSpawnIndex;
    }

    /** Returns the next spawn index and increments it (mirrors {@code roundSpawnIndex++}). */
    public int nextSpawnIndex() {
        return roundSpawnIndex++;
    }

    public int getSpawningWaveIndex() {
        return spawningWaveIndex;
    }

    public int getSpawningWaveAtSeconds() {
        return spawningWaveAtSeconds;
    }

    /**
     * Sets the wave currently being spawned, or resets it to "not spawning"
     * with {@code (-1, -1)}.
     *
     * @throws IllegalArgumentException if either value is {@code < -1}
     */
    public void setSpawningWave(final int waveIndex, final int atSeconds) {
        if (waveIndex < -1) {
            throw new IllegalArgumentException("waveIndex must be >= -1, got " + waveIndex);
        }
        if (atSeconds < -1) {
            throw new IllegalArgumentException("atSeconds must be >= -1, got " + atSeconds);
        }
        this.spawningWaveIndex = waveIndex;
        this.spawningWaveAtSeconds = atSeconds;
    }

    /**
     * Starts a round: bumps {@code waveGeneration} (invalidating callbacks
     * from the previous round), resets spawn progress and allocates the
     * released flags for {@code totalWaves} waves.
     *
     * @throws IllegalArgumentException if {@code totalWaves} is negative
     */
    public void beginRound(final int totalWaves) {
        if (totalWaves < 0) {
            throw new IllegalArgumentException("totalWaves must be >= 0, got " + totalWaves);
        }
        waveGeneration++;
        wavesTotal = totalWaves;
        wavesSpawned = 0;
        wavesReleased = new boolean[totalWaves];
        roundSpawnIndex = 0;
        nextWaveAtMillis = 0L;
        spawningWaveIndex = -1;
        spawningWaveAtSeconds = -1;
    }

    /**
     * Marks one wave of the current round as released and increments
     * {@code wavesSpawned} the first time each index is marked.
     *
     * @return {@code true} if this call released the wave, {@code false} if it
     *         had already been released (idempotent, counter unchanged)
     * @throws IndexOutOfBoundsException if {@code waveIndex} is outside
     *         {@code [0, wavesTotal)}
     */
    public boolean markWaveReleased(final int waveIndex) {
        if (waveIndex < 0 || waveIndex >= wavesReleased.length) {
            throw new IndexOutOfBoundsException("waveIndex " + waveIndex
                    + " out of bounds for wavesTotal=" + wavesTotal);
        }
        if (wavesReleased[waveIndex]) {
            return false;
        }
        wavesReleased[waveIndex] = true;
        wavesSpawned++;
        return true;
    }

    /** Whether the current round still has waves waiting to be released. */
    public boolean hasPendingWaves() {
        return wavesSpawned < wavesTotal;
    }

    /** Unmodifiable view: zombie UUID -> deadline until which Flamethrower burn ticks are allowed. */
    public Map<UUID, Long> getBurnUntil() {
        return Collections.unmodifiableMap(burnUntil);
    }

    /** Burn deadline for one zombie, or {@code 0} when none was recorded. */
    public long getBurnUntil(final UUID zombieId) {
        return burnUntil.getOrDefault(Objects.requireNonNull(zombieId, "zombieId must not be null"), 0L);
    }

    /** @throws NullPointerException if {@code zombieId} is null; IllegalArgumentException if {@code untilMillis < 0} */
    public void setBurnUntil(final UUID zombieId, final long untilMillis) {
        Objects.requireNonNull(zombieId, "zombieId must not be null");
        if (untilMillis < 0L) {
            throw new IllegalArgumentException("untilMillis must be >= 0, got " + untilMillis);
        }
        burnUntil.put(zombieId, untilMillis);
    }

    public void removeBurnUntil(final UUID zombieId) {
        burnUntil.remove(Objects.requireNonNull(zombieId, "zombieId must not be null"));
    }

    /** Restores every field to its fresh-session default (not spawning, no waves, no timers). */
    public void resetForNewSession() {
        waveGeneration = 0;
        wavesSpawned = 0;
        wavesTotal = 0;
        wavesReleased = new boolean[0];
        nextWaveAtMillis = 0L;
        roundSpawnIndex = 0;
        spawningWaveIndex = -1;
        spawningWaveAtSeconds = -1;
        burnUntil.clear();
    }
}
