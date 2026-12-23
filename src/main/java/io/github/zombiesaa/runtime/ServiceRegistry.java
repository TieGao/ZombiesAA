package io.github.zombiesaa.runtime;

import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;

/**
 * Explicit, type-keyed service registry (R3-01).
 *
 * <p>Plain {@link LinkedHashMap} storage with <b>no reflection, no scanning, no
 * static state and no singleton</b>. One registry instance is owned by a
 * {@link GameRuntime}; it is populated explicitly during construction and may
 * be extended through {@link #register(Class, Object)} before services start
 * using each other. Lookup is by <b>exact type key</b> (the passed
 * {@code type} object), never by assignability or hierarchy search: a service
 * registered under {@code CharSequence.class} is not found under
 * {@code String.class}. The same instance may be registered under several
 * keys if different consumers need different ports.</p>
 *
 * <p><b>Semantics</b></p>
 * <ul>
 *   <li>{@link #register(Class, Object)} rejects {@code null} type/service,
 *       rejects a service that is not an instance of {@code type}
 *       ({@link IllegalArgumentException}), and rejects a duplicate type key
 *       ({@link IllegalStateException}) so an accidental second registration
 *       cannot silently replace a service (R3 red line: no duplicate
 *       registrations / listeners).</li>
 *   <li>{@link #replace(Class, Object)} is the only way to overwrite an
 *       existing key; it still validates the type and returns the previous
 *       instance. Replacing an absent key is rejected
 *       ({@link IllegalStateException}) — use {@code register}.</li>
 *   <li>{@link #require(Class)} throws {@link ServiceNotFoundException} (a
 *       {@link RuntimeException}) when the key is absent.</li>
 *   <li>{@link #find(Class)} returns {@link Optional#empty()} when absent.</li>
 *   <li>{@link #types()} returns an immutable snapshot copy of the registered
 *       keys in registration order.</li>
 *   <li>{@link #clear()} removes every registration (mainly for tests and
 *       shutdown); the registry stays usable afterwards.</li>
 * </ul>
 *
 * <p>Not thread-safe: the registry is populated and read on the server main
 * thread only, like the rest of the runtime.</p>
 */
public final class ServiceRegistry {

    private final Map<Class<?>, Object> services = new LinkedHashMap<>();

    /**
     * Registers {@code service} under the exact key {@code type}.
     *
     * @throws NullPointerException     if {@code type} or {@code service} is null
     * @throws IllegalArgumentException if {@code service} is not an instance of {@code type}
     * @throws IllegalStateException    if a service is already registered under {@code type}
     */
    public <T> void register(final Class<T> type, final T service) {
        put(type, service, false);
    }

    /**
     * Explicitly replaces the service already registered under {@code type}.
     *
     * @return the previous service instance (never {@code null})
     * @throws NullPointerException     if {@code type} or {@code service} is null
     * @throws IllegalArgumentException if {@code service} is not an instance of {@code type}
     * @throws IllegalStateException    if nothing is registered under {@code type}
     */
    public <T> T replace(final Class<T> type, final T service) {
        return put(type, service, true);
    }

    private <T> T put(final Class<T> type, final T service, final boolean replaceExisting) {
        if (type == null) {
            throw new NullPointerException("type must not be null");
        }
        if (service == null) {
            throw new NullPointerException("service must not be null for type " + type.getName());
        }
        if (!type.isInstance(service)) {
            throw new IllegalArgumentException("Service " + service.getClass().getName()
                    + " is not an instance of registered type " + type.getName());
        }
        final boolean present = services.containsKey(type);
        if (present && !replaceExisting) {
            throw new IllegalStateException("Service type already registered: " + type.getName()
                    + " (use replace(type, service) to replace it explicitly)");
        }
        if (!present && replaceExisting) {
            throw new IllegalStateException("No service registered for type " + type.getName()
                    + "; use register(type, service) first");
        }
        final Object previous = services.put(type, service);
        return previous == null ? null : type.cast(previous);
    }

    /**
     * Returns the service registered under the exact key {@code type}.
     *
     * @throws NullPointerException     if {@code type} is null
     * @throws ServiceNotFoundException if no service is registered under {@code type}
     */
    public <T> T require(final Class<T> type) {
        if (type == null) {
            throw new NullPointerException("type must not be null");
        }
        final Object service = services.get(type);
        if (service == null) {
            throw new ServiceNotFoundException("No service registered for type " + type.getName());
        }
        return type.cast(service);
    }

    /**
     * Returns the service registered under the exact key {@code type}, if any.
     *
     * @throws NullPointerException if {@code type} is null
     */
    public <T> Optional<T> find(final Class<T> type) {
        if (type == null) {
            throw new NullPointerException("type must not be null");
        }
        final Object service = services.get(type);
        return service == null ? Optional.empty() : Optional.of(type.cast(service));
    }

    /** Whether a service is registered under the exact key {@code type}. */
    public boolean contains(final Class<?> type) {
        Objects.requireNonNull(type, "type must not be null");
        return services.containsKey(type);
    }

    /**
     * Immutable snapshot of the registered type keys in registration order.
     * Mutating the returned set is impossible; later registrations are not
     * reflected in a previously returned snapshot.
     */
    public Set<Class<?>> types() {
        return Collections.unmodifiableSet(new LinkedHashSet<>(services.keySet()));
    }

    /** Number of registered type keys. */
    public int size() {
        return services.size();
    }

    /** Removes every registration; the registry remains usable. */
    public void clear() {
        services.clear();
    }
}
