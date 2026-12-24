package io.github.zombiesaa.core.map;

import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;

/**
 * Immutable shared base for {@link MapRules} implementations (R2-01): holds
 * the map-bound data/policies and implements every query once, so
 * {@code AlienArcadiumRules} and {@code Standard30MapRules} only differ in
 * the values they are constructed with (policies, flags, intro profile).
 * Pure JDK, no legacy imports.
 *
 * <p>All collections/maps are defensively copied and unmodifiable. Zombie
 * override keys are normalised exactly like {@code MapDefinition}: trimmed,
 * lower-cased, {@code -} and spaces folded to {@code _}. A missing override
 * returns {@link Optional#empty()}.</p>
 */
public abstract class MapRuleSet implements MapRules {

    private final MapKind kind;
    private final String mapId;
    private final String displayName;
    private final List<AreaDefinition> areas;
    private final List<StartArea> startAreas;
    private final Map<String, ZombieStatOverride> zombieStats;
    private final Map<io.github.zombiesaa.core.session.GameDifficulty, Map<String, ZombieStatOverride>> zombieStatsByDifficulty;
    private final Map<String, String> zombieSkins;
    private final PowerUpPolicy powerUps;
    private final HotbarPolicy hotbar;
    private final MapIntroProfile intro;
    private final boolean ufoEnabled;
    private final boolean endgameEnabled;

    /**
     * @param kind          map kind; must be a known kind
     * @param mapId         configured map id (non-blank)
     * @param displayName   configured display name (non-blank)
     * @param areas         configured areas in YAML order (null = empty)
     * @param startAreas    configured start areas (null = empty)
     * @param zombieStats   stat overrides keyed by zombie kind id (null = empty)
     * @param zombieSkins   skin overrides keyed by zombie kind id (null = empty)
     * @param powerUps      power-up policy (non-null)
     * @param hotbar        hotbar policy (non-null)
     * @param intro         intro text profile (non-null)
     * @param ufoEnabled    whether AA UFO/airdrop systems may run
     * @param endgameEnabled whether AA World Ender/Endgame may run
     */
    protected MapRuleSet(final MapKind kind, final String mapId, final String displayName,
                         final List<AreaDefinition> areas, final List<StartArea> startAreas,
                         final Map<String, ZombieStatOverride> zombieStats,
                         final Map<String, String> zombieSkins,
                         final PowerUpPolicy powerUps, final HotbarPolicy hotbar,
                         final MapIntroProfile intro,
                         final boolean ufoEnabled, final boolean endgameEnabled) {
        this(kind, mapId, displayName, areas, startAreas, zombieStats, Map.of(), zombieSkins,
                powerUps, hotbar, intro, ufoEnabled, endgameEnabled);
    }

    protected MapRuleSet(final MapKind kind, final String mapId, final String displayName,
                         final List<AreaDefinition> areas, final List<StartArea> startAreas,
                         final Map<String, ZombieStatOverride> zombieStats,
                         final Map<io.github.zombiesaa.core.session.GameDifficulty, Map<String, ZombieStatOverride>> zombieStatsByDifficulty,
                         final Map<String, String> zombieSkins,
                         final PowerUpPolicy powerUps, final HotbarPolicy hotbar,
                         final MapIntroProfile intro,
                         final boolean ufoEnabled, final boolean endgameEnabled) {
        if (kind == null || !kind.isKnown()) {
            throw new IllegalArgumentException("kind must be a known MapKind: " + kind);
        }
        this.kind = kind;
        this.mapId = requireText(mapId, "mapId");
        this.displayName = requireText(displayName, "displayName");
        this.areas = copyAreas(areas);
        this.startAreas = copyStartAreas(startAreas);
        this.zombieStats = copyStats(zombieStats);
        this.zombieStatsByDifficulty = copyDifficultyStats(zombieStatsByDifficulty);
        this.zombieSkins = copySkins(zombieSkins);
        this.powerUps = Objects.requireNonNull(powerUps, "powerUps");
        this.hotbar = Objects.requireNonNull(hotbar, "hotbar");
        this.intro = Objects.requireNonNull(intro, "intro");
        this.ufoEnabled = ufoEnabled;
        this.endgameEnabled = endgameEnabled;
    }

    private static Map<io.github.zombiesaa.core.session.GameDifficulty, Map<String, ZombieStatOverride>>
            copyDifficultyStats(final Map<io.github.zombiesaa.core.session.GameDifficulty, Map<String, ZombieStatOverride>> raw) {
        if (raw == null || raw.isEmpty()) {
            return Map.of();
        }
        final Map<io.github.zombiesaa.core.session.GameDifficulty, Map<String, ZombieStatOverride>> out =
                new java.util.EnumMap<>(io.github.zombiesaa.core.session.GameDifficulty.class);
        for (final var entry : raw.entrySet()) {
            if (entry.getKey() == null) {
                throw new IllegalArgumentException("zombieStatsByDifficulty contains a null difficulty key");
            }
            out.put(entry.getKey(), copyStats(entry.getValue()));
        }
        return Collections.unmodifiableMap(out);
    }

    private static String requireText(final String value, final String name) {
        if (value == null || value.isBlank()) {
            throw new IllegalArgumentException(name + " must not be blank");
        }
        return value;
    }

    private static List<AreaDefinition> copyAreas(final List<AreaDefinition> source) {
        if (source == null || source.isEmpty()) {
            return List.of();
        }
        final List<AreaDefinition> copy = new ArrayList<>(source.size());
        for (final AreaDefinition area : source) {
            if (area == null) {
                throw new IllegalArgumentException("areas contains a null area");
            }
            copy.add(area);
        }
        return List.copyOf(copy);
    }

    private static List<StartArea> copyStartAreas(final List<StartArea> source) {
        if (source == null || source.isEmpty()) {
            return List.of();
        }
        final List<StartArea> copy = new ArrayList<>(source.size());
        for (final StartArea area : source) {
            if (area == null) {
                throw new IllegalArgumentException("startAreas contains a null start area");
            }
            copy.add(area);
        }
        return List.copyOf(copy);
    }

    /** Same normalisation as {@code MapDefinition}: trim, lower-case, {@code -}/space → {@code _}. */
    private static String normalizeKind(final String raw) {
        return raw == null ? "" : raw.trim().toLowerCase(Locale.ROOT).replace('-', '_').replace(' ', '_');
    }

    private static Map<String, ZombieStatOverride> copyStats(final Map<String, ZombieStatOverride> source) {
        final Map<String, ZombieStatOverride> copy = new LinkedHashMap<>();
        if (source != null) {
            for (final Map.Entry<String, ZombieStatOverride> entry : source.entrySet()) {
                final String key = normalizeKind(entry.getKey());
                if (key.isEmpty()) {
                    throw new IllegalArgumentException("zombieStats contains a blank kind id");
                }
                if (entry.getValue() == null) {
                    throw new IllegalArgumentException("zombieStats contains a null override for '" + key + "'");
                }
                if (copy.put(key, entry.getValue()) != null) {
                    throw new IllegalArgumentException("zombieStats has duplicate kind '" + key + "'");
                }
            }
        }
        return Collections.unmodifiableMap(copy);
    }

    private static Map<String, String> copySkins(final Map<String, String> source) {
        final Map<String, String> copy = new LinkedHashMap<>();
        if (source != null) {
            for (final Map.Entry<String, String> entry : source.entrySet()) {
                final String key = normalizeKind(entry.getKey());
                if (key.isEmpty()) {
                    throw new IllegalArgumentException("zombieSkins contains a blank kind id");
                }
                final String value = entry.getValue() == null ? "" : entry.getValue().trim();
                if (value.isEmpty()) {
                    throw new IllegalArgumentException("zombieSkins '" + key + "' must not be blank");
                }
                if (copy.put(key, value) != null) {
                    throw new IllegalArgumentException("zombieSkins has duplicate kind '" + key + "'");
                }
            }
        }
        return Collections.unmodifiableMap(copy);
    }

    @Override
    public final MapKind kind() {
        return kind;
    }

    @Override
    public final String mapId() {
        return mapId;
    }

    @Override
    public final String displayName() {
        return displayName;
    }

    @Override
    public final List<AreaDefinition> areas() {
        return areas;
    }

    @Override
    public final List<StartArea> startAreas() {
        return startAreas;
    }

    @Override
    public final boolean ufoEnabled() {
        return ufoEnabled;
    }

    @Override
    public final boolean endgameEnabled() {
        return endgameEnabled;
    }

    @Override
    public final int maxRound() {
        return powerUps.maxRound();
    }

    @Override
    public final PowerUpPolicy powerUps() {
        return powerUps;
    }

    @Override
    public final HotbarPolicy hotbar() {
        return hotbar;
    }

    @Override
    public final MapIntroProfile intro() {
        return intro;
    }

    @Override
    public final Optional<ZombieStatOverride> zombieStat(final String kindId) {
        return Optional.ofNullable(zombieStats.get(normalizeKind(kindId)));
    }

    @Override
    public final Optional<ZombieStatOverride> zombieStat(
            final io.github.zombiesaa.core.session.GameDifficulty difficulty, final String kindId) {
        if (difficulty != null) {
            final Map<String, ZombieStatOverride> scoped = zombieStatsByDifficulty.get(difficulty);
            if (scoped != null && kindId != null) {
                final ZombieStatOverride hit = scoped.get(normalizeKind(kindId));
                if (hit != null) {
                    return Optional.of(hit);
                }
            }
        }
        return zombieStat(kindId);
    }

    @Override
    public final Optional<String> zombieSkin(final String kindId) {
        return Optional.ofNullable(zombieSkins.get(normalizeKind(kindId)));
    }
}
