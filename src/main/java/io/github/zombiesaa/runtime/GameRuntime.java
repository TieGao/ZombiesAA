package io.github.zombiesaa.runtime;

import java.util.Objects;
import java.util.Optional;

/**
 * Composition-root skeleton for the new runtime (R3-01/R3-03).
 *
 * <p>Constructed from the <b>existing single</b> {@code GameManager} instance
 * (which implements {@link GameContext}) by {@code ZombiesAAPlugin}; this
 * class never creates a manager, a session, a map cache, a listener or an
 * {@code M4Runtime}. It only owns:</p>
 * <ul>
 *   <li>the one {@link GameContext} reference (the live runtime port), and</li>
 *   <li>one {@link ServiceRegistry}, pre-populated with
 *       {@code GameContext.class -> context} and
 *       {@code GameRuntime.class -> this} at construction time.</li>
 * </ul>
 *
 * <p>No business logic lives here in P3 and no session/map/world/field is
 * copied. {@link #context()} always returns the same instance passed to the
 * constructor. The only legal way to add further services is
 * {@code services().register(...)} / {@code register(...)} on this runtime's
 * registry.</p>
 *
 * <p>Deliberate dependency direction: this class imports neither
 * {@code ZombiesAAPlugin} nor {@code GameManager}; the plugin wires the
 * runtime. (The transitional package cycle {@code game <-> runtime} and
 * {@code root <-> runtime} comes from {@code GameRuntimeBase implements
 * GameContext} and the plugin field, not from this class.)</p>
 */
public final class GameRuntime {

    private final GameContext context;
    private final ServiceRegistry services = new ServiceRegistry();

    /**
     * Creates the runtime around the existing live context.
     *
     * @param context the single {@code GameManager}/{@code GameRuntimeBase}
     *                instance acting as the runtime port; must not be null
     */
    public GameRuntime(final GameContext context) {
        this.context = Objects.requireNonNull(context, "context must not be null");
        services.register(GameContext.class, context);
        services.register(GameRuntime.class, this);
    }

    /** The one live context passed at construction (never a copy). */
    public GameContext context() {
        return context;
    }

    /** The registry owned by this runtime (live reference, never a copy). */
    public ServiceRegistry services() {
        return services;
    }

    /** Registers an additional service on this runtime's registry. */
    public <T> void register(final Class<T> type, final T service) {
        services.register(type, service);
    }

    /** Required service lookup; throws {@link ServiceNotFoundException} when absent. */
    public <T> T require(final Class<T> type) {
        return services.require(type);
    }

    /** Optional service lookup. */
    public <T> Optional<T> find(final Class<T> type) {
        return services.find(type);
    }
}
