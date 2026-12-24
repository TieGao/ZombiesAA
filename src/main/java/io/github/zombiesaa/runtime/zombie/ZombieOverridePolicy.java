package io.github.zombiesaa.runtime.zombie;

import io.github.zombiesaa.core.content.ZombieKind;
import io.github.zombiesaa.core.map.MapRules;
import io.github.zombiesaa.core.map.ZombieStatOverride;
import io.github.zombiesaa.core.session.GameDifficulty;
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
        return maxHealth(rules, null, kind, round, base);
    }

    /** Difficulty-aware variant of {@link #maxHealth(MapRules, ZombieKind, int, double)}. */
    public static double maxHealth(final MapRules rules, final GameDifficulty difficulty,
                                   final ZombieKind kind, final int round, final double base) {
        final Optional<ZombieStatOverride> stat = stat(rules, difficulty, kind);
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
        return attackDamage(rules, null, kind, base);
    }

    /** Difficulty-aware variant of {@link #attackDamage(MapRules, ZombieKind, double)}. */
    public static double attackDamage(final MapRules rules, final GameDifficulty difficulty,
                                      final ZombieKind kind, final double base) {
        final Optional<ZombieStatOverride> stat = stat(rules, difficulty, kind);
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
        return movementSpeed(rules, null, kind, round, base);
    }

    /** Difficulty-aware variant of {@link #movementSpeed(MapRules, ZombieKind, int, double)}. */
    public static double movementSpeed(final MapRules rules, final GameDifficulty difficulty,
                                       final ZombieKind kind, final int round, final double base) {
        final Optional<ZombieStatOverride> stat = stat(rules, difficulty, kind);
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

    /** Whether a valid {@code zombie-skins} override (appearance id exists) applies to {@code kind}. */
    public static boolean hasSkinOverride(final MapRules rules, final ZombieKind kind) {
        return rules != null && kind != null
                && rules.zombieSkin(kind.id()).map(ZombieAppearance::byId).isPresent();
    }

    /**
     * Effective main-hand material for a profile-overridden appearance:
     * when {@code rules} overrides {@code kind}'s skin, AA's round-dependent
     * Alien/SpaceGrunt weapon override is skipped so the override skin's own
     * hand item survives. Returns {@code null} when the AA default weapon table
     * may run (AA behaviour unchanged).
     */
    public static boolean keepAppearanceHand(final MapRules rules, final ZombieKind kind) {
        return hasSkinOverride(rules, kind);
    }

    /**
     * Profile-specific main hand progression (DE only, keyed by resolved profile
     * id): DE Zombie wood axe (R1-7) -> stone axe (R8) -> iron axe (R9+);
     * Empowered Zombie diamond axe (R1-19) -> diamond sword (R20+ [remake]
     * switch round, source only says diamond axe -> diamond sword).
     * Returns null to keep the appearance's mainHand.
     */
    public static String profileMainHand(final String profileId, final int round) {
        if (profileId == null) {
            return null;
        }
        final int r = Math.max(1, round);
        return switch (profileId) {
            case "de_zombie" -> r >= 9 ? "IRON_AXE" : (r >= 8 ? "STONE_AXE" : "WOODEN_AXE");
            case "de_empowered_zombie" -> r >= 20 ? "DIAMOND_SWORD" : "DIAMOND_AXE";
            default -> null;
        };
    }

    /**
     * Resolved profile id for a spawn: the canonical appearance id when a
     * {@code zombie-skins} override resolved to an appearance, otherwise null
     * (AA path — no profile tags, no DE profile behaviors).
     */
    public static String profileIdFor(final MapRules rules, final ZombieKind kind) {
        final ZombieAppearance appearance = appearance(rules, kind);
        if (hasSkinOverride(rules, kind) && appearance != null) {
            return appearance.id();
        }
        return null;
    }

    private static Optional<ZombieStatOverride> stat(final MapRules rules, final ZombieKind kind) {
        if (rules == null || kind == null) {
            return Optional.empty();
        }
        return rules.zombieStat(kind.id());
    }

    private static Optional<ZombieStatOverride> stat(final MapRules rules,
                                                     final GameDifficulty difficulty,
                                                     final ZombieKind kind) {
        if (rules == null || kind == null) {
            return Optional.empty();
        }
        return difficulty == null ? rules.zombieStat(kind.id()) : rules.zombieStat(difficulty, kind.id());
    }
}
