package io.github.zombiesaa.runtime;

/**
 * Thrown by {@link ServiceRegistry#require(Class)} when no service is
 * registered under the requested exact type key.
 */
public final class ServiceNotFoundException extends RuntimeException {

    private static final long serialVersionUID = 1L;

    public ServiceNotFoundException(final String message) {
        super(message);
    }
}
