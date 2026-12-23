package io.github.zombiesaa.core.map;

import java.util.Collections;
import java.util.Locale;
import java.util.Map;
import java.util.NavigableMap;
import java.util.Optional;
import java.util.OptionalDouble;
import java.util.TreeMap;

/**
 * Per-map override of one zombie kind's stats, keyed by the existing
 * {@code ZombieKind} id (for example {@code alien}). Pure JDK data model only:
 * P1 parses and exposes it; wiring it into zombie spawning is a later phase.
 *
 * <p><b>Floor semantics.</b> {@code hp-by-round} and {@code speed-by-round} are
 * step tables: a lookup at round {@code r} returns the value of the greatest
 * configured key {@code <= r} (the "floor entry"). A round below the first
 * configured key has no override (empty). There is no interpolation and no
 * nearest-round rounding. The tables are sorted, unmodifiable copies of the
 * input and never change after construction.</p>
 *
 * <p>{@code attack} and {@code displayName} are optional; {@code null} /
 * blank means "inherit the base value". {@link #attack()} returns the nullable
 * scalar; {@link #attackValue()} is the OptionalDouble view.
 * {@link #displayName()} returns {@code ""} when absent and
 * {@link #displayNameValue()} returns an Optional.</p>
 */
public record ZombieStatOverride(String kindId,
                                 NavigableMap<Integer, Double> hpByRound,
                                 NavigableMap<Integer, Double> speedByRound,
                                 Double attack,
                                 String displayName) {

    public ZombieStatOverride {
        if (kindId == null || kindId.isBlank()) {
            throw new IllegalArgumentException("zombie-stats kind must not be blank");
        }
        kindId = kindId.trim().toLowerCase(Locale.ROOT).replace('-', '_').replace(' ', '_');
        hpByRound = copyTable(hpByRound, "hp", false);
        speedByRound = copyTable(speedByRound, "speed", true);
        if (attack != null && (!Double.isFinite(attack) || attack < 0.0)) {
            throw new IllegalArgumentException("zombie-stats '" + kindId + "' attack must be finite and >= 0, got "
                    + attack);
        }
        displayName = displayName == null ? "" : displayName.trim();
    }

    private static NavigableMap<Integer, Double> copyTable(final NavigableMap<Integer, Double> raw,
                                                           final String field, final boolean allowZero) {
        final TreeMap<Integer, Double> copy = new TreeMap<>();
        if (raw != null) {
            for (final Map.Entry<Integer, Double> entry : raw.entrySet()) {
                final Integer round = entry.getKey();
                if (round == null || round < 1) {
                    throw new IllegalArgumentException("zombie-stats " + field + " round must be >= 1: " + round);
                }
                final Double value = entry.getValue();
                if (value == null || !Double.isFinite(value) || value < 0.0 || (!allowZero && value == 0.0)) {
                    throw new IllegalArgumentException("zombie-stats " + field + "[" + round
                            + "] must be a finite " + (allowZero ? ">= 0" : "> 0") + " number, got " + value);
                }
                copy.put(round, value);
            }
        }
        return Collections.unmodifiableNavigableMap(copy);
    }

    /** HP override at {@code round} using floorEntry semantics; empty below the first key. */
    public OptionalDouble hp(final int round) {
        return floor(hpByRound, round);
    }

    /** Movement-speed override at {@code round} using floorEntry semantics; empty below the first key. */
    public OptionalDouble speed(final int round) {
        return floor(speedByRound, round);
    }

    /** Optional scalar attack override (empty = inherit base). */
    public OptionalDouble attackValue() {
        return attack == null ? OptionalDouble.empty() : OptionalDouble.of(attack);
    }

    /** Whether an attack override is present. */
    public boolean hasAttack() {
        return attack != null;
    }

    /** Optional display-name override (empty = inherit the base kind display name). */
    public Optional<String> displayNameValue() {
        return displayName.isEmpty() ? Optional.empty() : Optional.of(displayName);
    }

    private static OptionalDouble floor(final NavigableMap<Integer, Double> table, final int round) {
        final Map.Entry<Integer, Double> entry = table.floorEntry(round);
        return entry == null ? OptionalDouble.empty() : OptionalDouble.of(entry.getValue());
    }
}
