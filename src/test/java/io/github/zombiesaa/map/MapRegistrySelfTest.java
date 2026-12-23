package io.github.zombiesaa.map;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;

/**
 * Pure-logic tests for {@link MapRegistry} (R1-04): ordered resource loading,
 * per-map failure isolation (missing resource / IOException / parse error /
 * runtime exception), unknown-key warning propagation, duplicate-id rules and
 * the empty registry left when AA is the only configured map and fails.
 */
public final class MapRegistrySelfTest {
    private static int passed = 0;

    private static void check(final boolean ok, final String name) {
        if (!ok) {
            throw new AssertionError("FAIL: " + name);
        }
        passed++;
    }

    private static void eq(final long expected, final long actual, final String name) {
        if (expected != actual) {
            throw new AssertionError("FAIL: " + name + " (expected=" + expected + ", actual=" + actual + ")");
        }
        passed++;
    }

    private static void eq(final Object expected, final Object actual, final String name) {
        if (!Objects.equals(expected, actual)) {
            throw new AssertionError("FAIL: " + name + " (expected=" + expected + ", actual=" + actual + ")");
        }
        passed++;
    }

    private static MapRegistry.ResourceOpener opener(final Map<String, Object> resources,
                                                    final List<String> requestedPaths) {
        return path -> {
            requestedPaths.add(path);
            final Object value = resources.get(path);
            if (value == null) {
                return null;
            }
            if (value instanceof IOException io) {
                throw io;
            }
            if (value instanceof RuntimeException runtime) {
                throw runtime;
            }
            return new ByteArrayInputStream(String.valueOf(value).getBytes(StandardCharsets.UTF_8));
        };
    }

    private static String yaml(final String id, final String displayName) {
        return String.join("\n",
                "id: " + id,
                "display-name: " + displayName,
                "world: TestWorld",
                "spawn: {x: 0, y: 64, z: 0}",
                "rounds:",
                "- round: 1",
                "  zombies: {alien: 2}");
    }

    private static boolean hasWarning(final List<String> warnings, final String fragment) {
        for (final String warning : warnings) {
            if (warning != null && warning.contains(fragment)) {
                return true;
            }
        }
        return false;
    }

    private static void testOrderedLoadingAndMissingIsolation() {
        final Map<String, Object> resources = new LinkedHashMap<>();
        resources.put("maps/aa.yml", yaml("aa", "Alien Arcadium"));
        resources.put("maps/de.yml", yaml("de", "Dead End"));
        final List<String> paths = new ArrayList<>();
        final List<String> warnings = new ArrayList<>();
        final MapRegistry registry = MapRegistry.loadAll(List.of("aa", "broken", "de"),
                opener(resources, paths), warnings::add);

        eq(List.of("aa", "de"), registry.loadedIds(), "loaded ids keep configured order, missing map skipped");
        eq(2, registry.loaded().size(), "loaded map count");
        eq(2, registry.all().size(), "all() returns loaded definitions");
        eq(List.of("aa", "de"), registry.all().stream().map(MapDefinition::id).toList(),
                "definitions ordered by configured list");
        eq(List.of("maps/aa.yml", "maps/broken.yml", "maps/de.yml"), paths,
                "resource paths opened in configured order as maps/<id>.yml");
        eq(1, registry.failures().size(), "one failure recorded for the missing map");
        final MapRegistry.Failure failure = registry.failures().get(0);
        eq("broken", failure.requestedId(), "failure keeps requested id");
        eq("maps/broken.yml", failure.resourcePath(), "failure keeps resource path");
        check(failure.reason().contains("not found"), "missing failure reason mentions not found");
        check(failure.cause() == null, "missing resource failure has no exception cause");
        check(hasWarning(warnings, "broken"), "missing map warning names the map");
        eq(warnings, registry.warnings(), "retained warnings equal sink warnings");
        eq(1, warnings.size(), "one warning emitted for the missing map");
        check(registry.contains("AA") && registry.contains("de"), "contains is case-insensitive");
        eq("Dead End", registry.get(" DE ").orElseThrow().displayName(), "get trims/lower-cases id");
        check(registry.get("broken").isEmpty() && registry.get(null).isEmpty(), "failed/absent lookups are empty");
        check(!registry.isEmpty(), "registry with loaded maps is not empty");
    }

    private static void testParseFailureIsolation() {
        final Map<String, Object> resources = new LinkedHashMap<>();
        resources.put("maps/aa.yml", yaml("aa", "Alien Arcadium"));
        resources.put("maps/bad.yml", String.join("\n",
                "id: bad_map",
                "kind: de",
                "spawn: {x: 0, y: 64, z: 0}",
                "rounds:",
                "- round: 1",
                "  zombies: {alien: 2}"));
        resources.put("maps/after.yml", String.join("\n",
                "id: custom_after",
                "kind: de",
                "display-name: After",
                "world: TestWorld",
                "spawn: {x: 0, y: 64, z: 0}",
                "rounds:",
                "- round: 1",
                "  zombies: {alien: 3}"));
        final List<String> paths = new ArrayList<>();
        final List<String> warnings = new ArrayList<>();
        final MapRegistry registry = MapRegistry.loadAll(List.of("bad", "aa", "after"),
                opener(resources, paths), warnings::add);

        eq(List.of("aa", "custom_after"), registry.loadedIds(),
                "parse-failing map isolated; later maps still load (key = definition.id)");
        eq(1, registry.failures().size(), "one parse failure recorded");
        final MapRegistry.Failure failure = registry.failures().get(0);
        eq("bad", failure.requestedId(), "parse failure requested id");
        eq("maps/bad.yml", failure.resourcePath(), "parse failure resource path");
        check(failure.reason().contains("IllegalArgumentException"), "parse failure reason names the exception type");
        check(failure.reason().contains("world"), "parse failure reason includes the missing key path");
        check(failure.cause() instanceof IllegalArgumentException, "parse failure cause is the loader exception");
        check(hasWarning(warnings, "bad") && hasWarning(warnings, "world"),
                "parse failure warning names the map and the key");
        eq(3, paths.size(), "all configured maps were attempted");
    }

    private static void testIoAndRuntimeIsolation() {
        final Map<String, Object> resources = new LinkedHashMap<>();
        resources.put("maps/io.yml", new IOException("disk boom"));
        resources.put("maps/rt.yml", new IllegalStateException("runtime boom"));
        resources.put("maps/aa.yml", yaml("aa", "Alien Arcadium"));
        final List<String> paths = new ArrayList<>();
        final List<String> warnings = new ArrayList<>();
        final MapRegistry registry = MapRegistry.loadAll(List.of("io", "rt", "aa"),
                opener(resources, paths), warnings::add);

        eq(List.of("aa"), registry.loadedIds(), "AA still loads after IO and runtime failures");
        eq(2, registry.failures().size(), "IO and runtime failures recorded separately");
        eq("io", registry.failures().get(0).requestedId(), "IO failure requested id");
        check(registry.failures().get(0).cause() instanceof IOException, "IO failure keeps cause");
        check(registry.failures().get(0).reason().contains("disk boom"), "IO failure reason carries message");
        eq("rt", registry.failures().get(1).requestedId(), "runtime failure requested id");
        check(registry.failures().get(1).cause() instanceof IllegalStateException, "runtime failure keeps cause");
        check(registry.failures().get(1).reason().contains("runtime boom"),
                "runtime failure reason carries message");
        check(hasWarning(warnings, "io") && hasWarning(warnings, "rt"),
                "IO and runtime failures both warn with map ids");
        eq(3, paths.size(), "all configured maps attempted after failures");
    }

    private static void testUnknownKeyWarningsProxied() {
        final Map<String, Object> resources = new LinkedHashMap<>();
        resources.put("maps/de.yml", yaml("de", "Dead End") + "\noops: 1\n");
        final List<String> paths = new ArrayList<>();
        final List<String> warnings = new ArrayList<>();
        final MapRegistry registry = MapRegistry.loadAll(List.of("de"), opener(resources, paths), warnings::add);
        eq(List.of("de"), registry.loadedIds(), "map with unknown key still loads");
        eq(List.of(), registry.failures(), "unknown key is a warning, not a failure");
        eq(1, warnings.size(), "unknown key produces one warning");
        check(warnings.get(0).contains("de"), "proxied warning names the map id");
        check(warnings.get(0).contains("oops"), "proxied warning carries the unknown key path");
        eq(warnings, registry.warnings(), "proxied warnings retained in registry");
    }

    private static void testDuplicateRules() {
        // Duplicate configured entries: first occurrence wins, only opened once, warnings only.
        final Map<String, Object> resources = new LinkedHashMap<>();
        resources.put("maps/aa.yml", yaml("aa", "Alien Arcadium"));
        final List<String> paths = new ArrayList<>();
        final List<String> warnings = new ArrayList<>();
        final MapRegistry once = MapRegistry.loadAll(List.of("aa", "AA", " aa "),
                opener(resources, paths), warnings::add);
        eq(List.of("aa"), once.loadedIds(), "duplicate configured ids load the map once");
        eq(List.of("maps/aa.yml"), paths, "duplicate configured id opens the resource only once");
        eq(List.of(), once.failures(), "duplicate configured entry is a warning, not a failure");
        eq(2, warnings.size(), "one warning per duplicate configured entry");
        check(hasWarning(warnings, "duplicate id 'aa'"), "duplicate configured id warning is explicit");
        eq("Alien Arcadium", once.get("aa").orElseThrow().displayName(), "first occurrence wins");

        // Two different resources declaring the same id: first loaded wins, second is a failure + warning.
        final Map<String, Object> sameId = new LinkedHashMap<>();
        sameId.put("maps/first.yml", yaml("aa", "First Definition"));
        sameId.put("maps/second.yml", yaml("aa", "Second Definition"));
        final List<String> paths2 = new ArrayList<>();
        final List<String> warnings2 = new ArrayList<>();
        final MapRegistry collision = MapRegistry.loadAll(List.of("first", "second"),
                opener(sameId, paths2), warnings2::add);
        eq(List.of("aa"), collision.loadedIds(), "loaded key is definition.id(), not the requested filename");
        eq("First Definition", collision.get("aa").orElseThrow().displayName(),
                "first resource wins; second never silently overwrites the loaded map");
        eq(1, collision.failures().size(), "second resource with duplicate definition id is a failure");
        eq("second", collision.failures().get(0).requestedId(), "duplicate-definition failure requested id");
        check(collision.failures().get(0).reason().contains("duplicate map id 'aa'"),
                "duplicate-definition failure reason is explicit");
        check(hasWarning(warnings2, "second") && hasWarning(warnings2, "duplicate map id 'aa'"),
                "duplicate-definition warning names resource and id");
        eq(2, paths2.size(), "both colliding resources were attempted");
    }

    private static void testBlankEntryAndAaOnlyFailure() {
        final Map<String, Object> resources = new LinkedHashMap<>();
        resources.put("maps/aa.yml", yaml("aa", "Alien Arcadium"));
        final List<String> paths = new ArrayList<>();
        final List<String> warnings = new ArrayList<>();
        final MapRegistry registry = MapRegistry.loadAll(List.of("", "aa"),
                opener(resources, paths), warnings::add);
        eq(List.of("aa"), registry.loadedIds(), "blank entry skipped, later map loads");
        eq(1, registry.failures().size(), "blank entry recorded as failure");
        eq("", registry.failures().get(0).requestedId(), "blank failure requested id");
        check(registry.failures().get(0).reason().contains("blank"), "blank failure reason mentions blank");
        check(hasWarning(warnings, "blank id"), "blank entry warning emitted");

        // AA as the only configured map and missing: registry is empty; caller reports AA unavailable.
        final List<String> warnings2 = new ArrayList<>();
        final MapRegistry aaOnly = MapRegistry.loadAll(List.of("aa"),
                opener(new LinkedHashMap<>(), new ArrayList<>()), warnings2::add);
        check(aaOnly.isEmpty(), "AA-only failure leaves the registry empty");
        eq(1, aaOnly.failures().size(), "AA-only failure recorded");
        eq("aa", aaOnly.failures().get(0).requestedId(), "AA-only failure requested id");
        check(aaOnly.get("aa").isEmpty() && !aaOnly.contains("aa"), "AA is not available after failure");
        check(hasWarning(warnings2, "aa"), "AA-only failure warning names AA");
    }

    private static void testEmptyInputsAndOverload() {
        final List<String> paths = new ArrayList<>();
        final List<String> warnings = new ArrayList<>();
        final MapRegistry empty = MapRegistry.loadAll(List.of(), opener(new LinkedHashMap<>(), paths), warnings::add);
        check(empty.isEmpty(), "empty configured list loads nothing");
        eq(0, empty.failures().size(), "empty list has no failures");
        eq(0, empty.warnings().size(), "empty list has no warnings");
        eq(0, paths.size(), "empty list opens nothing");

        final MapRegistry nullList = MapRegistry.loadAll(null, opener(new LinkedHashMap<>(), paths), warnings::add);
        check(nullList.isEmpty(), "null configured list behaves as empty");

        final Map<String, Object> resources = new LinkedHashMap<>();
        resources.put("maps/aa.yml", yaml("aa", "Alien Arcadium"));
        final MapRegistry noSink = MapRegistry.loadAll(List.of("aa"), opener(resources, new ArrayList<>()));
        eq(List.of("aa"), noSink.loadedIds(), "no-sink overload loads maps");
    }

    public static void main(final String[] args) {
        testOrderedLoadingAndMissingIsolation();
        testParseFailureIsolation();
        testIoAndRuntimeIsolation();
        testUnknownKeyWarningsProxied();
        testDuplicateRules();
        testBlankEntryAndAaOnlyFailure();
        testEmptyInputsAndOverload();
        System.out.println("MAP_REGISTRY_SELFTEST_PASS=" + passed);
    }
}
