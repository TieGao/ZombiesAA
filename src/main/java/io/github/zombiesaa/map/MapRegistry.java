package io.github.zombiesaa.map;

import java.io.IOException;
import java.io.InputStream;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.function.Consumer;

/**
 * Loads an ordered list of bundled map resources ({@code maps/<id>.yml}) into
 * an immutable-by-convention registry. Pure JDK: the caller supplies the
 * resource opener ({@code plugin::getResource} in production, a fixture map in
 * tests), so this class can be exercised offline.
 *
 * <p><b>Isolation.</b> A missing resource, an {@link IOException}, or any
 * {@link RuntimeException} from parsing one map is recorded in
 * {@link #failures()} and reported as a warning; it never aborts the other
 * maps. If the only configured map is AA and it fails, the registry is simply
 * empty — the caller is responsible for reporting AA unavailable (see
 * {@code GameManager.loadMaps}).</p>
 *
 * <p><b>Ordering and duplicates.</b> {@link #loaded()} keeps the configured
 * order. Ids are trimmed and lower-cased before the resource path is built
 * ({@code maps/<id>.yml}). A duplicate entry in the configured list is ignored
 * with a warning (first occurrence wins) and no failure entry. Two different
 * resources that both declare the same {@code id:} are also resolved
 * first-wins: the second is recorded as a failure + warning and ignored, so a
 * loaded map can never be silently overwritten.</p>
 */
public final class MapRegistry {
    /** Opens a bundled resource by path (e.g. {@code maps/aa.yml}); returns null when missing. */
    @FunctionalInterface
    public interface ResourceOpener {
        InputStream open(String resourcePath) throws IOException;
    }

    /** One map that could not be loaded (missing resource, I/O error or parse error). */
    public record Failure(String requestedId, String resourcePath, String reason, Throwable cause) {
        public Failure {
            requestedId = requestedId == null ? "" : requestedId;
            resourcePath = resourcePath == null ? "" : resourcePath;
            reason = reason == null ? "" : reason;
        }
    }

    private final Map<String, MapDefinition> loaded;
    private final List<Failure> failures;
    private final List<String> warnings;

    private MapRegistry(final Map<String, MapDefinition> loaded, final List<Failure> failures,
                        final List<String> warnings) {
        this.loaded = Collections.unmodifiableMap(new LinkedHashMap<>(loaded));
        this.failures = List.copyOf(failures);
        this.warnings = List.copyOf(warnings);
    }

    /**
     * Loads every configured id in order. {@code warningSink} is optional
     * (nullable); warnings are also retained in {@link #warnings()}.
     */
    public static MapRegistry loadAll(final List<String> configuredIds, final ResourceOpener opener,
                                      final Consumer<String> warningSink) {
        final Map<String, MapDefinition> loaded = new LinkedHashMap<>();
        final List<Failure> failures = new ArrayList<>();
        final List<String> warnings = new ArrayList<>();
        final Consumer<String> sink = warningSink == null ? message -> { } : warningSink;

        if (configuredIds == null || configuredIds.isEmpty()) {
            return new MapRegistry(loaded, failures, warnings);
        }
        final Set<String> requestedSeen = new HashSet<>();
        for (final String rawId : configuredIds) {
            final String requested = rawId == null ? "" : rawId.trim().toLowerCase(Locale.ROOT);
            if (requested.isEmpty()) {
                final Failure failure = new Failure(String.valueOf(rawId), "", "map id is blank", null);
                failures.add(failure);
                warn(warnings, sink, "map '" + failure.requestedId() + "' has a blank id; skipped");
                continue;
            }
            if (!requestedSeen.add(requested)) {
                warn(warnings, sink, "maps list contains duplicate id '" + requested
                        + "' (ignored; first occurrence wins)");
                continue;
            }
            final String path = "maps/" + requested + ".yml";
            if (opener == null) {
                final Failure failure = new Failure(requested, path, "resource opener is null", null);
                failures.add(failure);
                warn(warnings, sink, "map '" + requested + "' failed to load from " + path + ": "
                        + failure.reason());
                continue;
            }
            try (InputStream in = opener.open(path)) {
                if (in == null) {
                    final Failure failure = new Failure(requested, path,
                            "resource not found (" + path + " is missing)", null);
                    failures.add(failure);
                    warn(warnings, sink, "map '" + requested + "' failed to load from " + path + ": "
                            + failure.reason());
                    continue;
                }
                final MapDefinition definition = MapLoader.load(in, warning -> {
                    warn(warnings, sink, "map '" + requested + "': " + warning);
                });
                final String loadedKey = definition.id().trim().toLowerCase(Locale.ROOT);
                if (loaded.containsKey(loadedKey)) {
                    final String reason = "duplicate map id '" + loadedKey
                            + "' (already loaded; later declaration ignored)";
                    failures.add(new Failure(requested, path, reason, null));
                    warn(warnings, sink, "map '" + requested + "' (" + path + ") failed to load: " + reason);
                    continue;
                }
                loaded.put(loadedKey, definition);
            } catch (final IOException | RuntimeException ex) {
                final String reason = ex.getClass().getSimpleName() + ": "
                        + (ex.getMessage() == null ? "" : ex.getMessage());
                failures.add(new Failure(requested, path, reason, ex));
                warn(warnings, sink, "map '" + requested + "' failed to load from " + path + ": " + reason);
            }
        }
        return new MapRegistry(loaded, failures, warnings);
    }

    /** Convenience overload that discards warnings. */
    public static MapRegistry loadAll(final List<String> configuredIds, final ResourceOpener opener) {
        return loadAll(configuredIds, opener, null);
    }

    private static void warn(final List<String> warnings, final Consumer<String> sink, final String message) {
        warnings.add(message);
        sink.accept(message);
    }

    /** Loaded maps keyed by lower-case {@code definition.id()}, in configured order. */
    public Map<String, MapDefinition> loaded() {
        return loaded;
    }

    /** Loaded definitions in configured order. */
    public List<MapDefinition> all() {
        return List.copyOf(loaded.values());
    }

    /** Lower-case loaded ids in configured order. */
    public List<String> loadedIds() {
        return List.copyOf(loaded.keySet());
    }

    /** One entry per map that could not be loaded, in configured order. */
    public List<Failure> failures() {
        return failures;
    }

    /** All warnings (unknown keys, duplicates, failures), in emit order. */
    public List<String> warnings() {
        return warnings;
    }

    /** Looks up a loaded map by id (case-insensitive); empty when absent/failed. */
    public Optional<MapDefinition> get(final String id) {
        if (id == null) {
            return Optional.empty();
        }
        return Optional.ofNullable(loaded.get(id.trim().toLowerCase(Locale.ROOT)));
    }

    /** Whether a map id loaded successfully. */
    public boolean contains(final String id) {
        return get(id).isPresent();
    }

    /** Whether no map loaded successfully. */
    public boolean isEmpty() {
        return loaded.isEmpty();
    }
}
