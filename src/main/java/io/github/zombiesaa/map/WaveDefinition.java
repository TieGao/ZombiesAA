package io.github.zombiesaa.map;

import io.github.zombiesaa.core.content.ZombieKind;

import java.util.Collections;
import java.util.EnumMap;
import java.util.Map;

/**
 * One wave of an Alien Arcadium round: the monsters released at
 * {@link #atSeconds()} seconds <em>after the round starts</em>.
 *
 * <p>The archived table
 * ({@code 02_数值表/AA全回合刷怪表.md}, "波次生成延迟（秒）") lists the wave
 * offsets of a round as {@code 10s - 13s - 16s - 19s}. These are the
 * cumulative times from the round start at which each wave appears (not
 * gaps between consecutive waves): the original game releases wave 1 at
 * t+10s, wave 2 at t+13s, ... — see {@code 02_数值表/全地图刷怪机制.md} §0.1
 * for the cumulative interpretation. {@code atSeconds == 0} means "released
 * the moment the round begins", which is how legacy single-wave M2 rounds
 * behaved.</p>
 */
public record WaveDefinition(int atSeconds, Map<ZombieKind, Integer> zombies) {

    public WaveDefinition {
        if (atSeconds < 0) {
            throw new IllegalArgumentException("wave offset must be >= 0: " + atSeconds);
        }
        if (zombies == null || zombies.isEmpty()) {
            throw new IllegalArgumentException("wave at " + atSeconds + "s has no zombies");
        }
        final EnumMap<ZombieKind, Integer> copy = new EnumMap<>(ZombieKind.class);
        for (final Map.Entry<ZombieKind, Integer> entry : zombies.entrySet()) {
            if (entry.getKey() == null || entry.getValue() == null || entry.getValue() <= 0) {
                throw new IllegalArgumentException("wave at " + atSeconds + "s has an invalid zombie count");
            }
            copy.put(entry.getKey(), entry.getValue());
        }
        zombies = Collections.unmodifiableMap(copy);
    }

    public int totalZombies() {
        int total = 0;
        for (final int count : zombies.values()) {
            total += count;
        }
        return total;
    }
}
