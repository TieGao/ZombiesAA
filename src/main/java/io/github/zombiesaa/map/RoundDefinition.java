package io.github.zombiesaa.map;

import io.github.zombiesaa.zombie.ZombieKind;

import java.util.Collections;
import java.util.EnumMap;
import java.util.Map;

/** One M2 round wave: how many of each zombie kind to spawn. */
public record RoundDefinition(int number, Map<ZombieKind, Integer> zombies) {
    public RoundDefinition {
        if (number < 1) {
            throw new IllegalArgumentException("round number must be >= 1: " + number);
        }
        if (zombies == null || zombies.isEmpty()) {
            throw new IllegalArgumentException("round " + number + " has no zombies");
        }
        final EnumMap<ZombieKind, Integer> copy = new EnumMap<>(ZombieKind.class);
        for (final Map.Entry<ZombieKind, Integer> entry : zombies.entrySet()) {
            if (entry.getKey() == null || entry.getValue() == null || entry.getValue() <= 0) {
                throw new IllegalArgumentException("round " + number + " has an invalid zombie count");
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
