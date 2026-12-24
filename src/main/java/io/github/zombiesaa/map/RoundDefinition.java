package io.github.zombiesaa.map;

import io.github.zombiesaa.core.content.ZombieKind;

import java.util.ArrayList;
import java.util.Collections;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;

/**
 * One Alien Arcadium round: an ordered list of {@link WaveDefinition}s that
 * are released at fixed offsets from the round start.
 *
 * <p>M5 (rounds 1–30) uses the archived full-round table
 * ({@code 02_数值表/AA全回合刷怪表.md}) as its structural source: the total
 * monster count, the wave count, the wave offsets and the monster types of
 * each round come from that table. The table records only a few per-kind /
 * per-wave counts explicitly (R5, R7, giant placements, R25, R26, ...); the
 * remaining per-kind split is a documented, deterministic "复刻暂定" estimate
 * (see {@code docs/M5前三十回合刷怪.md}). Those numbers live in
 * {@code maps/aa.yml}, never in this class.</p>
 *
 * <p>The two-argument constructor is the legacy M2 form: one wave released
 * immediately at the start of the round.</p>
 */
public record RoundDefinition(int number, List<WaveDefinition> waves, String note) {

    public RoundDefinition {
        if (number < 1) {
            throw new IllegalArgumentException("round number must be >= 1: " + number);
        }
        if (waves == null || waves.isEmpty()) {
            throw new IllegalArgumentException("round " + number + " has no waves");
        }
        final List<WaveDefinition> copy = new ArrayList<>(waves.size());
        int previous = -1;
        for (final WaveDefinition wave : waves) {
            if (wave == null) {
                throw new IllegalArgumentException("round " + number + " has a null wave");
            }
            if (wave.atSeconds() < previous) {
                throw new IllegalArgumentException("round " + number
                        + " waves must be ordered by ascending at-seconds (" + wave.atSeconds()
                        + " after " + previous + ")");
            }
            previous = wave.atSeconds();
            copy.add(wave);
        }
        waves = List.copyOf(copy);
        if (note == null) {
            note = "";
        }
    }

    /** Legacy M2 form: a single wave released the moment the round starts. */
    public RoundDefinition(final int number, final Map<ZombieKind, Integer> zombies) {
        this(number, List.of(new WaveDefinition(0, zombies)), "");
    }

    /** Multi-wave round without a note. */
    public RoundDefinition(final int number, final List<WaveDefinition> waves) {
        this(number, waves, "");
    }

    /** Total monsters of the round (sum of every wave). */
    public int totalZombies() {
        int total = 0;
        for (final WaveDefinition wave : waves) {
            total += wave.totalZombies();
        }
        return total;
    }

    /**
     * All monsters of the round aggregated over its waves, in
     * {@link ZombieKind} declaration order. Derived, never stored.
     */
    public Map<ZombieKind, Integer> zombies() {
        final EnumMap<ZombieKind, Integer> total = new EnumMap<>(ZombieKind.class);
        for (final WaveDefinition wave : waves) {
            for (final Map.Entry<ZombieKind, Integer> entry : wave.zombies().entrySet()) {
                total.merge(entry.getKey(), entry.getValue(), Integer::sum);
            }
        }
        return Collections.unmodifiableMap(total);
    }

    /** Number of waves in this round. */
    public int waveCount() {
        return waves.size();
    }

    /** Seconds from round start at which the last wave is released. */
    public int lastWaveSeconds() {
        return waves.get(waves.size() - 1).atSeconds();
    }
}
