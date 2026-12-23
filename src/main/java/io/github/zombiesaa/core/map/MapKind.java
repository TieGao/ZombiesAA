package io.github.zombiesaa.core.map;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Optional;

/**
 * The four Zombies maps this plugin is being prepared for. Pure JDK data: no
 * Bukkit, no runtime, no dependency on the legacy {@code io.github.zombiesaa.map}
 * or {@code io.github.zombiesaa.game} packages.
 *
 * <p><b>Ids.</b> Each kind has one canonical id
 * ({@code alien_arcadium}, {@code dead_end}, {@code bad_blood}, {@code prison})
 * and the short aliases {@code aa}, {@code de}, {@code bb}, {@code pr}. Lookups
 * are case-insensitive and tolerate {@code -}, {@code _} and spaces
 * ({@code dead-end}, {@code DeadEnd}, {@code DEAD_END} all resolve to {@link #DE}).
 * The canonical ids and aliases are also accepted as map ids by
 * {@link #fromMapId(String)}; that is the only automatic inference the map
 * loader performs when a yml omits {@code kind}.</p>
 *
 * <p><b>Unknown semantics.</b> {@link #find(String)} returns an
 * {@link Optional} and is the strict query. {@link #byId(String)} and
 * {@link #fromMapId(String)} return {@link #UNKNOWN} for anything that is not
 * a recognised kind/map id. {@link #UNKNOWN} is never a valid explicit
 * {@code kind:} in a map yml (the loader rejects it); it exists so legacy
 * constructor-created {@code MapDefinition}s whose id is not a known alias can
 * still carry a non-null kind.</p>
 */
public enum MapKind {
    /** Alien Arcadium (canonical id {@code alien_arcadium}, alias {@code aa}). */
    AA("alien_arcadium", "aa", "alienarcadium"),
    /** Dead End (canonical id {@code dead_end}, alias {@code de}). */
    DE("dead_end", "de", "deadend"),
    /** Bad Blood (canonical id {@code bad_blood}, alias {@code bb}). */
    BB("bad_blood", "bb", "badblood"),
    /** Prison (canonical id {@code prison}, alias {@code pr}). */
    PR("prison", "pr"),
    /** Sentinel for unrecognised / absent values; see the class javadoc. */
    UNKNOWN("unknown");

    private final String canonicalId;
    private final List<String> aliases;

    MapKind(final String canonicalId, final String... extraAliases) {
        this.canonicalId = canonicalId;
        final List<String> all = new ArrayList<>();
        all.add(canonicalId);
        all.add(canonicalId.replace("_", ""));
        for (final String alias : extraAliases) {
            all.add(alias);
        }
        this.aliases = List.copyOf(all);
    }

    /** Canonical id, e.g. {@code alien_arcadium}. */
    public String canonicalId() {
        return canonicalId;
    }

    /** Short display/command alias: {@code aa}, {@code de}, {@code bb}, {@code pr} (or {@code unknown}). */
    public String shortId() {
        return switch (this) {
            case AA -> "aa";
            case DE -> "de";
            case BB -> "bb";
            case PR -> "pr";
            case UNKNOWN -> "unknown";
        };
    }

    /** Canonical id plus every accepted alias (including the no-underscore canonical form). */
    public List<String> aliases() {
        return aliases;
    }

    /** Whether this is one of the four real maps (i.e. not {@link #UNKNOWN}). */
    public boolean isKnown() {
        return this != UNKNOWN;
    }

    /** Lower-case, trimmed form with {@code -} and spaces folded to {@code _}. */
    public static String normalize(final String raw) {
        if (raw == null) {
            return "";
        }
        return raw.trim().toLowerCase(Locale.ROOT).replace('-', '_').replace(' ', '_');
    }

    /**
     * Strict lookup: returns the matching kind, or {@link Optional#empty()} for
     * null, blank or unrecognised input. {@link #UNKNOWN} is never returned.
     */
    public static Optional<MapKind> find(final String raw) {
        final String normalized = normalize(raw);
        if (normalized.isEmpty()) {
            return Optional.empty();
        }
        final String compact = normalized.replace("_", "");
        for (final MapKind kind : values()) {
            if (kind == UNKNOWN) {
                continue;
            }
            for (final String alias : kind.aliases) {
                final String normalizedAlias = normalize(alias);
                if (normalizedAlias.equals(normalized)
                        || normalizedAlias.replace("_", "").equals(compact)) {
                    return Optional.of(kind);
                }
            }
        }
        return Optional.empty();
    }

    /**
     * Lenient lookup: returns the matching kind or {@link #UNKNOWN}. Callers
     * that validate user/config input must treat {@code UNKNOWN} as invalid.
     */
    public static MapKind byId(final String raw) {
        return find(raw).orElse(UNKNOWN);
    }

    /**
     * Infers a kind from a map id (the yml {@code id:} value) using only the
     * known canonical ids and short aliases; unknown ids yield {@link #UNKNOWN}
     * and the strict loader then requires an explicit {@code kind:}.
     */
    public static MapKind fromMapId(final String mapId) {
        return find(mapId).orElse(UNKNOWN);
    }
}
