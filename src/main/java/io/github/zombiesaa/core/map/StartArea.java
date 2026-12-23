package io.github.zombiesaa.core.map;

import java.util.Locale;

/**
 * One entry of a map's {@code start-areas:} list: the pure-data spelling of
 * "spawn areas that are always active without opening a door" (for AA:
 * {@code park_entrance}). Pure JDK.
 *
 * <p>The stored id is normalised: trimmed, lower-cased, with spaces and
 * hyphens folded to underscores. Matching against window/door areas uses the
 * same normalisation, so {@code park_entrance}, {@code Park Entrance} and
 * {@code PARK-ENTRANCE} are equivalent.</p>
 */
public record StartArea(String id) {

    public StartArea {
        if (id == null || id.isBlank()) {
            throw new IllegalArgumentException("start-area id must not be blank");
        }
        id = normalize(id);
    }

    /** Parses one {@code start-areas:} entry. */
    public static StartArea parse(final String raw) {
        return new StartArea(raw);
    }

    /** Canonical normalisation used for both configured and lookup values. */
    public static String normalize(final String raw) {
        if (raw == null) {
            return "";
        }
        return raw.trim().toLowerCase(Locale.ROOT).replace('-', '_').replace(' ', '_');
    }

    /** The normalised area id (same as {@link #id()}). */
    public String areaId() {
        return id;
    }

    /** Whether a configured window/door area name matches this start area. */
    public boolean matches(final String area) {
        final String normalized = normalize(area);
        return !normalized.isEmpty() && id.equals(normalized);
    }
}
