package io.github.zombiesaa.runtime.zombie;

import io.github.zombiesaa.core.content.ZombieKind;
import io.github.zombiesaa.core.map.MapRules;
import io.github.zombiesaa.core.map.ZombieStatOverride;
import io.github.zombiesaa.zombie.ZombieAppearance;

import java.util.Optional;
import java.util.OptionalDouble;

/**
 * P7 bridge from the pure per-map override data to the spawn path.
 *
 * <p>P1/P2 added {@code zombie-stats} and {@code zombie-skins} to
 * {@link MapRules} but the runtime still used the AA-only appearance and stat
 * tables directly. These helpers apply a configured override first and fall
 * back to the supplied AA/base value, so every existing kind keeps its exact
 * behaviour while DE/BB/PR maps can reuse a kind with a different look or
 * numeric profile.</p>
 *
 * <p>This class is deliberately pure JDK: it only reads {@link MapRules},
 * {@link ZombieStatOverride}, {@link ZombieKind} and the pure lookup surface of
 * {@link ZombieAppearance}. No Bukkit entity is touched; the spawn service
 * passes the resolved values into the entity attributes/equipment.</p>
 */
public final class ZombieOverridePolicy {
    private ZombieOverridePolicy() {
    }

    /**
     * Effective max health at {@code round}: map override (floor table) first,
     * then {@code base}. {@code rules == null} or no matching stat entry keeps
     * the base value unchanged.
     */
    public static double maxHealth(final MapRules rules, final ZombieKind kind,
                                   final int round, final double base) {
        final Optional<ZombieStatOverride> stat = stat(rules, kind);
        if (stat.isPresent()) {
            final OptionalDouble value = stat.get().hp(round);
            if (value.isPresent()) {
                return value.getAsDouble();
            }
        }
        return base;
    }

    /** Effective melee attack: map override first, then {@code base}. */
    public static double attackDamage(final MapRules rules, final ZombieKind kind, final double base) {
        final Optional<ZombieStatOverride> stat = stat(rules, kind);
        if (stat.isPresent()) {
            final OptionalDouble value = stat.get().attackValue();
            if (value.isPresent()) {
                return value.getAsDouble();
            }
        }
        return base;
    }

    /**
     * Effective movement speed at {@code round}: map override (floor table)
     * first, then {@code base} (the AA per-round/wave step or a cube growth
     * value, or the Giant vanilla base).
     */
    public static double movementSpeed(final MapRules rules, final ZombieKind kind,
                                       final int round, final double base) {
        final Optional<ZombieStatOverride> stat = stat(rules, kind);
        if (stat.isPresent()) {
            final OptionalDouble value = stat.get().speed(round);
            if (value.isPresent()) {
                return value.getAsDouble();
            }
        }
        return base;
    }

    /**
     * Appearance for a spawn: a valid {@code zombie-skins} override (id or
     * alias) wins; an absent/unknown override falls back to the kind's base
     * appearance. Invalid override ids never remove a spawn.
     */
    public static ZombieAppearance appearance(final MapRules rules, final ZombieKind kind) {
        final ZombieAppearance base = ZombieAppearance.of(kind);
        if (rules == null || kind == null) {
            return base;
        }
        final Optional<String> skin = rules.zombieSkin(kind.id());
        if (skin.isPresent()) {
            final ZombieAppearance chosen = ZombieAppearance.byId(skin.get());
            if (chosen != null) {
                return chosen;
            }
        }
        return base;
    }

    private static Optional<ZombieStatOverride> stat(final MapRules rules, final ZombieKind kind) {
        if (rules == null || kind == null) {
            return Optional.empty();
        }
        return rules.zombieStat(kind.id());
    }
}
