package io.github.zombiesaa.runtime;

import io.github.zombiesaa.map.MapDefinition;
import io.github.zombiesaa.weapon.WeaponItemFactory;
import org.bukkit.NamespacedKey;
import org.bukkit.World;

import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Method;
import java.util.List;

/**
 * Thin runtime adapter that keeps {@code /zombies selftest} working while the
 * 2,900-line runtime check implementation lives in the test tree
 * ({@code io.github.zombiesaa.selftest.runtime.RuntimeSelfTest}).
 *
 * <p>The build script compiles that one diagnostic class into
 * {@code target/classes} so the deployed plugin can keep running the admin
 * selftest; a plain {@code mvn package} leaves it out and the command reports
 * an explicit unavailable line instead of crashing.</p>
 */
public final class RuntimeSelfTestBridge {
    private static final String IMPLEMENTATION = "io.github.zombiesaa.selftest.runtime.RuntimeSelfTest";

    private RuntimeSelfTestBridge() {
    }

    @SuppressWarnings("unchecked")
    public static List<String> run(final MapDefinition map, final World world,
                                   final WeaponItemFactory weapons, final NamespacedKey zombieKey) {
        try {
            final Class<?> type = Class.forName(IMPLEMENTATION);
            final Method method = type.getDeclaredMethod("run", MapDefinition.class, World.class,
                    WeaponItemFactory.class, NamespacedKey.class);
            method.setAccessible(true);
            return (List<String>) method.invoke(null, map, world, weapons, zombieKey);
        } catch (final ClassNotFoundException ex) {
            return List.of("RUNTIME_SELFTEST_UNAVAILABLE runtime selftest classes not bundled in this jar",
                    "RUNTIME_SELFTEST_PASS=0 FAIL=1");
        } catch (final NoSuchMethodException | IllegalAccessException ex) {
            return List.of("RUNTIME_SELFTEST_UNAVAILABLE " + ex.getClass().getSimpleName() + ": " + ex.getMessage(),
                    "RUNTIME_SELFTEST_PASS=0 FAIL=1");
        } catch (final InvocationTargetException ex) {
            final Throwable cause = ex.getCause() == null ? ex : ex.getCause();
            throw new IllegalStateException("Runtime self-test failed: " + cause, cause);
        }
    }
}
