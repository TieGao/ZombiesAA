package io.github.zombiesaa.runtime.map;
import io.github.zombiesaa.core.session.GameSession;

import io.github.zombiesaa.components.ComponentType;
import io.github.zombiesaa.hud.HudManager;
import io.github.zombiesaa.map.MapRuntime;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.title.Title;
import org.bukkit.Material;
import org.bukkit.scheduler.BukkitTask;

import java.io.IOException;
import java.lang.reflect.Constructor;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.lang.reflect.Modifier;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Stream;

/**
 * Pure-JDK tests for R4-02: the map-layer instance state/behaviour moved from
 * {@code map.MapRuntime} into {@link MapService} ({@code runtime.map}) and
 * {@code ZombieManager} now extends {@code RuntimeSupport} directly.
 *
 * <p>No server is started. Reflection only loads classes; behavioural checks
 * are on the pure static helpers kept in {@code MapRuntime}. Source assertions
 * cover the inheritance chain, the one-time wiring, the forwarding layer and
 * the "no map -> runtime import" rule that keeps the package graph acyclic.</p>
 */
public final class MapServiceSelfTest {

    private static int passed = 0;

    private static final String GM = "io.github.zombiesaa.game.GameManager";
    private static final String WC = "io.github.zombiesaa.weapon.WeaponCombat";
    private static final String WS = "io.github.zombiesaa.weapon.WeaponSkills";
    private static final String WE = "io.github.zombiesaa.weapon.WeaponEffects";
    private static final String ZM = "io.github.zombiesaa.zombie.ZombieManager";
    private static final String GRB = "io.github.zombiesaa.game.RuntimeSupport";
    private static final String MR = "io.github.zombiesaa.map.MapRuntime";
    private static final String MS = "io.github.zombiesaa.runtime.map.MapService";
    private static final String MH = "io.github.zombiesaa.runtime.map.MapHost";
    private static final String MI = "io.github.zombiesaa.runtime.map.MapInteractionService";
    private static final String WSVC = "io.github.zombiesaa.runtime.map.WindowService";
    private static final String DSERV = "io.github.zombiesaa.runtime.map.DoorService";
    private static final String CDISP = "io.github.zombiesaa.runtime.map.ComponentDisplayService";
    private static final String MSTATE = "io.github.zombiesaa.runtime.map.MapServiceState";

    private MapServiceSelfTest() {
    }

    // ------------------------------------------------------------------ helpers

    private static void check(final boolean ok, final String name) {
        if (!ok) {
            throw new AssertionError("FAIL: " + name);
        }
        passed++;
    }

    private static void eq(final Object expected, final Object actual, final String name) {
        if (!java.util.Objects.equals(expected, actual)) {
            throw new AssertionError("FAIL: " + name + " (expected=" + expected + ", actual=" + actual + ")");
        }
        passed++;
    }

    private static Class<?> load(final String fqn) {
        try {
            return Class.forName(fqn, false, MapServiceSelfTest.class.getClassLoader());
        } catch (final ClassNotFoundException ex) {
            throw new AssertionError("FAIL: missing class " + fqn);
        }
    }

    private static Class<?> typeFor(final String name) {
        return switch (name) {
            case "int" -> int.class;
            case "long" -> long.class;
            case "boolean" -> boolean.class;
            case "double" -> double.class;
            case "float" -> float.class;
            default -> load(name);
        };
    }

    private static String readSource(final Path path) {
        try {
            return Files.readString(path, StandardCharsets.UTF_8);
        } catch (final IOException ex) {
            throw new AssertionError("FAIL: cannot read source " + path.toAbsolutePath() + " (" + ex.getMessage() + ")");
        }
    }

    private static int countOccurrences(final String haystack, final String needle) {
        int count = 0;
        int from = 0;
        while (true) {
            final int at = haystack.indexOf(needle, from);
            if (at < 0) {
                return count;
            }
            count++;
            from = at + needle.length();
        }
    }

    private static Path sourceRoot() {
        // scripts/test.ps1 runs tests with the project directory (09_AA复刻) as cwd.
        final Path root = Path.of("plugin", "src", "main", "java", "io", "github", "zombiesaa");
        check(Files.isDirectory(root), "production source root resolves from the project root: " + root.toAbsolutePath());
        return root;
    }

    private static Method declared(final Class<?> type, final String name, final Class<?>... parameters) {
        try {
            return type.getDeclaredMethod(name, parameters);
        } catch (final NoSuchMethodException ex) {
            throw new AssertionError("FAIL: missing method " + type.getName() + "." + name + " (" + ex + ")");
        }
    }

    private static Set<String> methodNames(final Class<?> type) {
        final Set<String> names = new LinkedHashSet<>();
        for (final Method method : type.getDeclaredMethods()) {
            names.add(method.getName());
        }
        return names;
    }

    private static Set<String> instanceFieldNames(final Class<?> type) {
        final Set<String> names = new LinkedHashSet<>();
        for (final Field field : type.getDeclaredFields()) {
            if (!Modifier.isStatic(field.getModifiers())) {
                names.add(field.getName());
            }
        }
        return names;
    }

    private static Set<String> staticFieldNames(final Class<?> type) {
        final Set<String> names = new LinkedHashSet<>();
        for (final Field field : type.getDeclaredFields()) {
            if (Modifier.isStatic(field.getModifiers())) {
                names.add(field.getName());
            }
        }
        return names;
    }

    private static Set<String> publicMethodNames(final Class<?> type) {
        final Set<String> names = new LinkedHashSet<>();
        for (final Method method : type.getDeclaredMethods()) {
            if (Modifier.isPublic(method.getModifiers()) && !method.isSynthetic()) {
                names.add(method.getName());
            }
        }
        return names;
    }

    private static Class<?> fieldType(final Class<?> type, final String name) {
        try {
            return type.getDeclaredField(name).getType();
        } catch (final NoSuchFieldException ex) {
            throw new AssertionError("FAIL: missing field " + type.getSimpleName() + "." + name);
        }
    }

    // ------------------------------------------------- 1. inheritance chain / utility

    private static void testInheritanceChain() {
        final Class<?> gameManager = load(GM);
        final Class<?> weaponCombat = load(WC);
        final Class<?> zombieManager = load(ZM);
        final Class<?> base = load(GRB);
        final Class<?> mapRuntime = load(MR);
        final Class<?> mapService = load(MS);
        final Class<?> mapHost = load(MH);
        final Class<?> hudHost = load("io.github.zombiesaa.runtime.hud.HudHost");
        final Class<?> hudManager = load("io.github.zombiesaa.hud.HudManager");

        check(Modifier.isFinal(gameManager.getModifiers()), "GameManager is final");
        eq(Object.class, gameManager.getSuperclass(), "GameManager extends Object (R4-07: inheritance chain removed)");
        check(!weaponCombat.isAssignableFrom(gameManager), "GameManager is not a WeaponCombat");
        check(!zombieManager.isAssignableFrom(gameManager), "ZombieManager left the chain (R4-03e static-only shim)");
        eq(Object.class, zombieManager.getSuperclass(), "ZombieManager extends Object (out of the runtime chain)");
        check(!mapRuntime.isAssignableFrom(zombieManager), "ZombieManager is not a MapRuntime");
        check(!mapRuntime.isAssignableFrom(gameManager), "GameManager is not a MapRuntime");
        check(!hudManager.isAssignableFrom(mapRuntime), "MapRuntime is not a HudManager");

        // Full chain after R4-05 + R4-01 + R4-02 + R4-04 + R4-03e: depth 1, no
        // DebugCommands / HudManager / MapRuntime / Weapon* / ZombieManager nodes.
        final List<String> chain = new ArrayList<>();
        for (Class<?> current = gameManager; current != null; current = current.getSuperclass()) {
            chain.add(current.getName());
        }
        eq(Arrays.asList(GM, "java.lang.Object"),
                chain,
                "GameManager -> Object (RuntimeSupport is composed, not inherited; R4-07)");
        eq(0, chain.size() - 2, "GameManager inheritance depth is 0 (was 5 after R4-02, 8 at P3)");
        check(!chain.contains(ZM), "ZombieManager is not in the GameManager inheritance chain (R4-03e)");
        check(!chain.contains("io.github.zombiesaa.map.MapRuntime"), "MapRuntime is not in the GameManager chain");
        check(!chain.contains("io.github.zombiesaa.hud.HudManager"), "HudManager is not in the GameManager chain");
        check(!chain.contains("io.github.zombiesaa.dev.DebugCommands"), "DebugCommands is not in the GameManager chain");
        check(!chain.contains("io.github.zombiesaa.weapon.WeaponCombat")
                        && !chain.contains("io.github.zombiesaa.weapon.WeaponSkills")
                        && !chain.contains("io.github.zombiesaa.weapon.WeaponEffects"),
                "WeaponCombat/WeaponSkills/WeaponEffects are not in the GameManager chain (R4-04)");
        eq(1, base.getSuperclass() == Object.class ? 1 : 0, "RuntimeSupport remains a plain Object-rooted composition class");

        // MapRuntime is now a static-only utility class: no base class, no state, no instance API.
        check(Modifier.isFinal(mapRuntime.getModifiers()), "MapRuntime is final");
        eq(Object.class, mapRuntime.getSuperclass(), "MapRuntime extends Object (out of the runtime chain)");
        check(!base.isAssignableFrom(mapRuntime), "MapRuntime is no longer a RuntimeSupport subclass");
        eq(0, mapRuntime.getDeclaredFields().length, "MapRuntime declares no fields (all instance state moved to MapService)");
        final Constructor<?>[] mapCtors = mapRuntime.getDeclaredConstructors();
        eq(1, mapCtors.length, "MapRuntime has exactly one constructor");
        check(Modifier.isPrivate(mapCtors[0].getModifiers()), "MapRuntime constructor is private (utility class)");
        int mapStaticMethods = 0;
        int mapInstanceMethods = 0;
        for (final Method method : mapRuntime.getDeclaredMethods()) {
            if (Modifier.isStatic(method.getModifiers())) {
                mapStaticMethods++;
            } else {
                mapInstanceMethods++;
            }
        }
        eq(0, mapInstanceMethods, "MapRuntime exposes no instance methods (behaviour lives in MapService)");
        eq(5, mapStaticMethods, "MapRuntime keeps exactly 5 public static helpers (doorOpenedTitle/Message x2 + componentDisplayIcon)");
        for (final String[] entry : new String[][]{
                {"doorOpenedTitle", "java.lang.String", "java.lang.String"},
                {"doorOpenedTitle", "java.lang.String", "java.lang.String", "java.lang.String"},
                {"doorOpenedMessage", "java.lang.String", "java.lang.String"},
                {"doorOpenedMessage", "java.lang.String", "java.lang.String", "java.lang.String"},
                {"componentDisplayIcon", "io.github.zombiesaa.components.ComponentType", "java.lang.String"}}) {
            final Class<?>[] params = new Class<?>[entry.length - 1];
            for (int i = 1; i < entry.length; i++) {
                params[i - 1] = typeFor(entry[i]);
            }
            final Method method = declared(mapRuntime, entry[0], params);
            check(Modifier.isPublic(method.getModifiers()) && Modifier.isStatic(method.getModifiers()),
                    "MapRuntime keeps public static " + entry[0] + '/' + params.length);
        }

        // MapService is a plain final service, not part of the inheritance chain.
        check(Modifier.isFinal(mapService.getModifiers()), "MapService is final");
        eq(Object.class, mapService.getSuperclass(), "MapService extends Object (a service, not a base class)");
        check(!org.bukkit.event.Listener.class.isAssignableFrom(mapService), "MapService is not a Bukkit listener");
        check(!org.bukkit.event.Listener.class.isAssignableFrom(mapHost), "MapHost is not a Bukkit listener");
        check(!org.bukkit.event.Listener.class.isAssignableFrom(mapRuntime), "MapRuntime utility is not a Bukkit listener");

        // MapHost extends HudHost (reuses the read-only context + HUD ports) and adds only map operations.
        check(mapHost.isInterface(), "MapHost is an interface");
        check(hudHost.isAssignableFrom(mapHost), "MapHost extends HudHost");
        check(mapHost.isAssignableFrom(gameManager), "GameManager implements MapHost");
        check(hudHost.isAssignableFrom(gameManager), "GameManager still implements HudHost");
        eq(new LinkedHashSet<>(Arrays.asList(
                        "refreshHud", "feedback", "sendGoldChat", "playWorldSound", "onlineParticipants",
                        "windowBreakRadius", "blockChanges", "recordedChanges", "liveWindowRuntimes",
                        "doorHolograms", "componentDisplays", "componentLabels", "armorDisplays")),
                methodNames(mapHost),
                "MapHost declares exactly the 13 minimal map operations");
        for (final Method method : mapHost.getDeclaredMethods()) {
            check(Modifier.isAbstract(method.getModifiers()), "MapHost operation is abstract: " + method.getName());
        }
        eq(new LinkedHashSet<>(Arrays.asList(
                        "countdownLeft", "roundTransitionPending", "wavesSpawned", "wavesTotal",
                        "hud", "putHud", "actionBarUntil", "clearActionBarUntil", "hudInteractionHint")),
                methodNames(hudHost),
                "HudHost keeps its exact 9-operation set (unchanged)");

        // No map -> runtime import: runtime -> map stays one-way (no new map<->runtime cycle).
        final Path root = sourceRoot();
        final Path mapDir = root.resolve("map");
        int mapRuntimeImports = 0;
        try (Stream<Path> files = Files.list(mapDir)) {
            for (final Path file : files.filter(path -> path.toString().endsWith(".java")).toList()) {
                mapRuntimeImports += countOccurrences(readSource(file), "import io.github.zombiesaa.runtime");
            }
        } catch (final IOException ex) {
            throw new AssertionError("FAIL: cannot list " + mapDir + " (" + ex.getMessage() + ")");
        }
        eq(0, mapRuntimeImports, "no map/* source imports runtime.* (runtime -> map stays one-way; no new map<->runtime cycle)");
    }

    // ------------------------------------------------- 2. service owns the map state

    private static void testServiceStateOwnership() {
        final Class<?> facade = load(MS);
        final Class<?> host = load(MH);
        final Class<?> base = load(GRB);
        final Class<?> gm = load(GM);
        final Class<?> mapRuntime = load(MR);
        final Class<?> interaction = load(MI);
        final Class<?> window = load(WSVC);
        final Class<?> door = load(DSERV);
        final Class<?> component = load(CDISP);
        final Class<?> state = load(MSTATE);
        final Class<?>[] services = {interaction, window, door, component};
        final String[] serviceNames = {"MapInteractionService", "WindowService", "DoorService", "ComponentDisplayService"};

        // --- R4-02b: four focused plain final services (not subclasses, not listeners) ----------
        for (int i = 0; i < services.length; i++) {
            check(Modifier.isFinal(services[i].getModifiers()), serviceNames[i] + " is final");
            eq(Object.class, services[i].getSuperclass(), serviceNames[i] + " extends Object (a focused service, not a base class)");
            check(!org.bukkit.event.Listener.class.isAssignableFrom(services[i]), serviceNames[i] + " is not a Bukkit listener");
            check(!base.isAssignableFrom(services[i]), serviceNames[i] + " is not a RuntimeSupport subclass");
            check(!facade.isAssignableFrom(services[i]), serviceNames[i] + " is not a subclass of the facade");
            eq(1, services[i].getDeclaredConstructors().length, serviceNames[i] + " has exactly one constructor");
        }

        // --- MapServiceState: the single owner of exactly the 10 former MapRuntime instance fields
        final Set<String> stateFieldNames = new LinkedHashSet<>(Arrays.asList(
                "componentLabelTexts", "componentLabelPriceComponents", "interactionHintTargets",
                "interactionHintSession", "componentLabelPriceStands", "floatingShopDisplayComponents",
                "doorPriceHolograms", "doorHologramLanguages", "windowRepairStates", "windowRepairSession"));
        eq(stateFieldNames, instanceFieldNames(state), "MapServiceState owns exactly the 10 former MapRuntime instance fields");
        eq(0, staticFieldNames(state).size(), "MapServiceState has no static fields");
        check(Modifier.isFinal(state.getModifiers()), "MapServiceState is final");
        check(!Modifier.isPublic(state.getModifiers()), "MapServiceState is package-private (internal shared owner)");
        eq(1, state.getDeclaredConstructors().length, "MapServiceState has exactly one constructor");
        try {
            eq(java.util.Map.class, state.getDeclaredField("componentLabelTexts").getType(), "componentLabelTexts is a Map");
            eq(java.util.Map.class, state.getDeclaredField("componentLabelPriceComponents").getType(), "componentLabelPriceComponents is a Map");
            eq(java.util.Map.class, state.getDeclaredField("interactionHintTargets").getType(), "interactionHintTargets is a Map");
            eq(java.util.Map.class, state.getDeclaredField("componentLabelPriceStands").getType(), "componentLabelPriceStands is a Map");
            eq(java.util.Map.class, state.getDeclaredField("floatingShopDisplayComponents").getType(), "floatingShopDisplayComponents is a Map");
            eq(java.util.Map.class, state.getDeclaredField("doorPriceHolograms").getType(), "doorPriceHolograms is a Map");
            eq(java.util.Map.class, state.getDeclaredField("doorHologramLanguages").getType(), "doorHologramLanguages is a Map");
            eq(java.util.Map.class, state.getDeclaredField("windowRepairStates").getType(), "windowRepairStates is a Map");
            eq(io.github.zombiesaa.core.session.GameSession.class, state.getDeclaredField("interactionHintSession").getType(),
                    "interactionHintSession is a GameSession marker");
            eq(io.github.zombiesaa.core.session.GameSession.class, state.getDeclaredField("windowRepairSession").getType(),
                    "windowRepairSession is a GameSession marker");
        } catch (final NoSuchFieldException ex) {
            throw new AssertionError("FAIL: missing MapServiceState field: " + ex);
        }
        eq(0, mapRuntime.getDeclaredFields().length, "MapRuntime utility holds zero fields (no state copy left behind)");

        // --- facade: only the shared state + the four services; no direct state fields
        eq(new LinkedHashSet<>(Arrays.asList("state", "interactionService", "windowService", "doorService", "componentDisplayService")),
                instanceFieldNames(facade),
                "MapService facade declares exactly state + the 4 focused services");
        eq(0, staticFieldNames(facade).size(), "MapService facade has no static fields");
        try {
            eq(state, facade.getDeclaredField("state").getType(), "MapService.state has type MapServiceState");
            eq(interaction, facade.getDeclaredField("interactionService").getType(), "MapService.interactionService has type MapInteractionService");
            eq(window, facade.getDeclaredField("windowService").getType(), "MapService.windowService has type WindowService");
            eq(door, facade.getDeclaredField("doorService").getType(), "MapService.doorService has type DoorService");
            eq(component, facade.getDeclaredField("componentDisplayService").getType(),
                    "MapService.componentDisplayService has type ComponentDisplayService");
            for (final Field field : facade.getDeclaredFields()) {
                check(Modifier.isPrivate(field.getModifiers()) && Modifier.isFinal(field.getModifiers()),
                        "facade field is private final: " + field.getName());
            }
        } catch (final NoSuchFieldException ex) {
            throw new AssertionError("FAIL: missing MapService facade field: " + ex);
        }

        // --- each service: host + the same state (+ explicit collaborators) only; no copied state fields
        eq(new LinkedHashSet<>(Arrays.asList("host", "state")), instanceFieldNames(interaction),
                "MapInteractionService holds only host + state");
        eq(new LinkedHashSet<>(Arrays.asList("host", "state", "interactionService")), instanceFieldNames(window),
                "WindowService holds only host + state + interactionService collaborator");
        eq(new LinkedHashSet<>(Arrays.asList("host", "state", "interactionService")), instanceFieldNames(door),
                "DoorService holds only host + state + interactionService collaborator");
        eq(new LinkedHashSet<>(Arrays.asList("host", "state", "doorService")), instanceFieldNames(component),
                "ComponentDisplayService holds only host + state + doorService collaborator");
        for (final Class<?> serviceClass : services) {
            for (final Field field : serviceClass.getDeclaredFields()) {
                check(Modifier.isPrivate(field.getModifiers()) && Modifier.isFinal(field.getModifiers()),
                        serviceClass.getSimpleName() + " field is private final: " + field.getName());
            }
            eq(host, fieldType(serviceClass, "host"), serviceClass.getSimpleName() + ".host type is MapHost");
            eq(state, fieldType(serviceClass, "state"), serviceClass.getSimpleName() + ".state type is MapServiceState");
            for (final String owned : stateFieldNames) {
                boolean declared = false;
                try {
                    serviceClass.getDeclaredField(owned);
                    declared = true;
                } catch (final NoSuchFieldException ignored) {
                    // expected: no state field copies in the focused services
                }
                check(!declared, serviceClass.getSimpleName() + " does not hold a copy of state field " + owned);
            }
        }
        eq(interaction, fieldType(window, "interactionService"),
                "WindowService.interactionService type is MapInteractionService");
        eq(interaction, fieldType(door, "interactionService"),
                "DoorService.interactionService type is MapInteractionService");
        eq(door, fieldType(component, "doorService"),
                "ComponentDisplayService.doorService type is DoorService");
        eq(0, staticFieldNames(interaction).size(), "MapInteractionService has no static fields");
        eq(0, staticFieldNames(window).size(), "WindowService has no static fields");
        eq(0, staticFieldNames(door).size(), "DoorService has no static fields");
        eq(new LinkedHashSet<>(Arrays.asList("ARMOR_DISPLAY_YAW", "ARMOR_LABEL_LIFT", "LUCKY_LABEL_LIFT")),
                staticFieldNames(component),
                "ComponentDisplayService owns the 3 immutable layout constants moved from MapRuntime");
        for (final Field field : component.getDeclaredFields()) {
            if (Modifier.isStatic(field.getModifiers())) {
                check(Modifier.isFinal(field.getModifiers()), "ComponentDisplayService static field is final: " + field.getName());
                check(!java.util.Collection.class.isAssignableFrom(field.getType())
                                && !java.util.Map.class.isAssignableFrom(field.getType()),
                        "ComponentDisplayService static field is not a collection: " + field.getName());
            }
        }

        // --- constructors: exact parameter lists (host, shared state, explicit collaborators)
        try {
            check(Modifier.isPublic(interaction.getDeclaredConstructor(host, state).getModifiers()),
                    "MapInteractionService(MapHost, MapServiceState) is public");
            check(Modifier.isPublic(window.getDeclaredConstructor(host, state, interaction).getModifiers()),
                    "WindowService(MapHost, MapServiceState, MapInteractionService) is public");
            check(Modifier.isPublic(door.getDeclaredConstructor(host, state, interaction).getModifiers()),
                    "DoorService(MapHost, MapServiceState, MapInteractionService) is public");
            check(Modifier.isPublic(component.getDeclaredConstructor(host, state, door).getModifiers()),
                    "ComponentDisplayService(MapHost, MapServiceState, DoorService) is public");
            final Constructor<?> facadeCtor = facade.getDeclaredConstructor(host);
            check(Modifier.isPublic(facadeCtor.getModifiers()), "MapService(MapHost) is public");
            eq(1, facade.getDeclaredConstructors().length, "MapService has exactly one constructor");
            boolean npe = false;
            try {
                facadeCtor.newInstance((Object) null);
            } catch (final ReflectiveOperationException ex) {
                npe = ex.getCause() instanceof NullPointerException;
            }
            check(npe, "MapService rejects a null host with NullPointerException");
        } catch (final NoSuchMethodException ex) {
            throw new AssertionError("FAIL: missing expected map-service constructor: " + ex);
        }

        // --- responsibility ownership: each former MapService behaviour lives on one focused service
        eq(new LinkedHashSet<>(Arrays.asList("restoreBlocks", "setSessionBlock", "restoreSessionBlocks",
                        "hasInteractionHint", "tickInteractionHints", "floatingShopLookingAt", "cleanupArenaDecor")),
                publicMethodNames(interaction), "MapInteractionService public responsibilities");
        eq(new LinkedHashSet<>(Arrays.asList("nearestWindowTo", "isInteriorSide", "interiorWindowSpot",
                        "breakWindowBoardAt", "initWindowRuntimes", "handleWindowClick", "tickSneakRepairs", "windowUnderAttack")),
                publicMethodNames(window), "WindowService public responsibilities");
        eq(new LinkedHashSet<>(Arrays.asList("handleDoorClick", "spawnAreaOf", "isSpawnAreaActive",
                        "doorForInteraction", "doorNear", "spawnDoorHolograms", "clearDoorHolograms",
                        "removeDoorHologram", "restoreDoorBlocks")),
                publicMethodNames(door), "DoorService public responsibilities");
        eq(new LinkedHashSet<>(Arrays.asList("spawnComponentDisplays", "clearComponentDisplays",
                        "isComponentDisplayEntity", "armorShopForEntity", "floatingShopForEntity",
                        "applyArmorSet", "updateArmorDisplays", "updateComponentLabelVisibility")),
                publicMethodNames(component), "ComponentDisplayService public responsibilities");
        final Set<String> facadeExpected = new LinkedHashSet<>(Arrays.asList(
                "nearestWindowTo", "isInteriorSide", "interiorWindowSpot", "breakWindowBoardAt", "initWindowRuntimes",
                "tickSneakRepairs", "handleDoorClick", "spawnAreaOf", "isSpawnAreaActive", "doorForInteraction",
                "spawnDoorHolograms", "clearDoorHolograms", "restoreDoorBlocks", "restoreBlocks", "setSessionBlock",
                "restoreSessionBlocks", "cleanupArenaDecor", "tickInteractionHints", "floatingShopLookingAt",
                "hasInteractionHint", "spawnComponentDisplays", "clearComponentDisplays", "isComponentDisplayEntity",
                "armorShopForEntity", "floatingShopForEntity", "updateArmorDisplays", "updateComponentLabelVisibility"));
        eq(facadeExpected, publicMethodNames(facade), "MapService facade exposes exactly the 27 old entry points");

        // --- source files, line counts and thin-facade assertions
        final Path root = sourceRoot();
        final String baseSource = readSource(root.resolve("game").resolve("RuntimeSupport.java"));
        final String hostSource = readSource(root.resolve("runtime").resolve("map").resolve("MapHost.java"));
        final String gmSource = readSource(root.resolve("game").resolve("GameManager.java"));
        final String zmSource = readSource(root.resolve("zombie").resolve("ZombieManager.java"));
        final String mrSource = readSource(root.resolve("map").resolve("MapRuntime.java"));
        final String facadeSource = readSource(root.resolve("runtime").resolve("map").resolve("MapService.java"));
        final String stateSource = readSource(root.resolve("runtime").resolve("map").resolve("MapServiceState.java"));
        final String interactionSource = readSource(root.resolve("runtime").resolve("map").resolve("MapInteractionService.java"));
        final String windowSource = readSource(root.resolve("runtime").resolve("map").resolve("WindowService.java"));
        final String doorSource = readSource(root.resolve("runtime").resolve("map").resolve("DoorService.java"));
        final String componentSource = readSource(root.resolve("runtime").resolve("map").resolve("ComponentDisplayService.java"));

        final int facadeLines = facadeSource.split("\n").length;
        final int interactionLines = interactionSource.split("\n").length;
        final int windowLines = windowSource.split("\n").length;
        final int doorLines = doorSource.split("\n").length;
        final int componentLines = componentSource.split("\n").length;
        check(facadeLines <= 250, "MapService facade is thin (" + facadeLines + " lines <= 250)");
        check(interactionLines < 1000, "MapInteractionService is well below 2000 lines (" + interactionLines + ")");
        check(windowLines < 1000, "WindowService is well below 2000 lines (" + windowLines + ")");
        check(doorLines < 1000, "DoorService is well below 2000 lines (" + doorLines + ")");
        check(componentLines < 1000, "ComponentDisplayService is well below 2000 lines (" + componentLines + ")");
        check(stateSource.split("\n").length <= 120, "MapServiceState is a small state-only owner");
        check(facadeSource.contains("private final MapServiceState state = new MapServiceState();"),
                "facade creates the single MapServiceState");
        check(facadeSource.contains("this.interactionService = new MapInteractionService(host, state);")
                        && facadeSource.contains("this.windowService = new WindowService(host, state, interactionService);")
                        && facadeSource.contains("this.doorService = new DoorService(host, state, interactionService);")
                        && facadeSource.contains("this.componentDisplayService = new ComponentDisplayService(host, state, doorService);"),
                "facade wires the four services in dependency order with the shared state");
        eq(5, countOccurrences(facadeSource, "new ") - countOccurrences(facadeSource, "new NullPointerException("),
                "facade contains only the 5 construction expressions (state + 4 services)");
        eq(1, countOccurrences(facadeSource, "new NullPointerException(\"host\")"),
                "facade only creates the NPE for its host null check");
        check(!facadeSource.contains("Bukkit.") && !facadeSource.contains("Component.") && !facadeSource.contains("getBlockAt(")
                        && !facadeSource.contains(" for (") && !facadeSource.contains(" while ("),
                "facade contains no Bukkit/Adventure logic or loops");
        eq(1, countOccurrences(facadeSource, "if ("), "facade's only if is the host null check");
        check(!facadeSource.contains("static "), "facade has no static members");

        final String[][] facadeMap = {
                {"nearestWindowTo", "windowService"}, {"isInteriorSide", "windowService"}, {"interiorWindowSpot", "windowService"},
                {"breakWindowBoardAt", "windowService"}, {"initWindowRuntimes", "windowService"}, {"tickSneakRepairs", "windowService"},
                {"handleDoorClick", "doorService"}, {"spawnAreaOf", "doorService"}, {"isSpawnAreaActive", "doorService"},
                {"doorForInteraction", "doorService"}, {"spawnDoorHolograms", "doorService"}, {"clearDoorHolograms", "doorService"},
                {"restoreDoorBlocks", "doorService"}, {"restoreBlocks", "interactionService"}, {"setSessionBlock", "interactionService"},
                {"restoreSessionBlocks", "interactionService"}, {"cleanupArenaDecor", "interactionService"},
                {"tickInteractionHints", "interactionService"}, {"floatingShopLookingAt", "interactionService"},
                {"hasInteractionHint", "interactionService"}, {"spawnComponentDisplays", "componentDisplayService"},
                {"clearComponentDisplays", "componentDisplayService"}, {"isComponentDisplayEntity", "componentDisplayService"},
                {"armorShopForEntity", "componentDisplayService"}, {"floatingShopForEntity", "componentDisplayService"},
                {"updateArmorDisplays", "componentDisplayService"}, {"updateComponentLabelVisibility", "componentDisplayService"}
        };
        for (final String[] entry : facadeMap) {
            check(facadeSource.contains(entry[1] + "." + entry[0] + "("),
                    "facade delegates " + entry[0] + " to " + entry[1]);
        }

        // each state field is really used by exactly its owning service; no facade/service copies are declared
        final String[][] stateOwners = {
                {"componentLabelTexts", "ComponentDisplayService"}, {"componentLabelPriceComponents", "ComponentDisplayService"},
                {"componentLabelPriceStands", "ComponentDisplayService"}, {"floatingShopDisplayComponents", "ComponentDisplayService"},
                {"interactionHintTargets", "MapInteractionService"}, {"interactionHintSession", "MapInteractionService"},
                {"doorPriceHolograms", "DoorService"}, {"doorHologramLanguages", "DoorService"},
                {"windowRepairStates", "WindowService"}, {"windowRepairSession", "WindowService"}
        };
        final String[][] namedSources = {
                {"ComponentDisplayService", componentSource}, {"MapInteractionService", interactionSource},
                {"DoorService", doorSource}, {"WindowService", windowSource}
        };
        for (final String[] entry : stateOwners) {
            for (final String[] named : namedSources) {
                final boolean used = named[1].contains("state." + entry[0]);
                if (named[0].equals(entry[1])) {
                    check(used, entry[1] + " uses its own state." + entry[0]);
                } else {
                    check(!used, named[0] + " does not touch " + entry[1] + "'s state." + entry[0]);
                }
            }
            check(!facadeSource.contains("state." + entry[0]) && !stateSource.contains("state." + entry[0]),
                    "facade/state source does not prefix " + entry[0]);
        }

        // explicit cross-service collaborators (no duplicated logic beyond the small exact door lookup)
        check(windowSource.contains("interactionService.setSessionBlock("), "WindowService calls MapInteractionService.setSessionBlock");
        check(doorSource.contains("interactionService.setSessionBlock("), "DoorService calls MapInteractionService.setSessionBlock");
        check(doorSource.contains("ComponentDisplayService.spawnHologramLine(host, "),
                "DoorService calls the shared ComponentDisplayService.spawnHologramLine static helper");
        check(doorSource.contains("ComponentDisplayService.nearestParticipantLanguage(host, "),
                "DoorService calls the shared ComponentDisplayService.nearestParticipantLanguage static helper");
        check(componentSource.contains("doorService.updateDoorHologramTexts("),
                "ComponentDisplayService refreshes door prices through DoorService.updateDoorHologramTexts");
        check(componentSource.contains("static org.bukkit.entity.ArmorStand spawnHologramLine(final MapHost host, final Location location,"),
                "shared hologram line spawner is a package-private static helper taking the host");
        check(componentSource.contains("static String nearestParticipantLanguage(final MapHost host, final Location at) {"),
                "shared participant-language helper is a package-private static taking the host");
        check(doorSource.contains("void updateDoorHologramTexts()"), "updateDoorHologramTexts is package-private for the display service");
        check(!interactionSource.contains("doorForInteraction("),
                "MapInteractionService has no DoorService dependency (inline exact-block lookup in doorForBlock)");
        check(doorSource.contains("import static io.github.zombiesaa.map.MapRuntime.doorOpenedMessage;")
                        && doorSource.contains("import static io.github.zombiesaa.map.MapRuntime.doorOpenedTitle;"),
                "DoorService reuses MapRuntime's door message/title helpers via static imports");
        check(componentSource.contains("import static io.github.zombiesaa.map.MapRuntime.componentDisplayIcon;"),
                "ComponentDisplayService reuses MapRuntime.componentDisplayIcon via a static import");

        // Forwarders on RuntimeSupport: exact signatures + one-line delegation to the facade.
        check(baseSource.contains("protected MapService mapService;"),
                "RuntimeSupport declares the single protected MapService mapService field");
        final Field mapServiceField;
        try {
            mapServiceField = base.getDeclaredField("mapService");
        } catch (final NoSuchFieldException ex) {
            throw new AssertionError("FAIL: RuntimeSupport.mapService is missing");
        }
        eq(facade, mapServiceField.getType(), "RuntimeSupport.mapService has type MapService (the facade)");
        check(Modifier.isProtected(mapServiceField.getModifiers()) && !Modifier.isStatic(mapServiceField.getModifiers()),
                "mapService is a protected instance field (single live facade)");
        check(baseSource.contains("import io.github.zombiesaa.runtime.map.MapService;"),
                "RuntimeSupport imports MapService");
        check(!baseSource.contains("import io.github.zombiesaa.runtime.map.MapHost;"),
                "RuntimeSupport does not depend on MapHost (only GameManager implements it)");

        final String[][] forwarders = {
                {"nearestWindowTo", "WindowRuntime", "P", "org.bukkit.Location", "double"},
                {"isInteriorSide", "boolean", "P", "WindowRuntime", "org.bukkit.Location"},
                {"interiorWindowSpot", "Location", "P", "WindowRuntime"},
                {"breakWindowBoardAt", "boolean", "P", "WindowRuntime", "int"},
                {"initWindowRuntimes", "void", "P"},
                {"handleDoorClick", "void", "P", "org.bukkit.entity.Player", "io.github.zombiesaa.core.session.GamePlayer", "io.github.zombiesaa.map.DoorDefinition"},
                {"restoreBlocks", "void", "P"},
                {"setSessionBlock", "void", "P", "org.bukkit.block.Block", "org.bukkit.block.data.BlockData"},
                {"restoreSessionBlocks", "void", "P", "java.util.Set"},
                {"spawnAreaOf", "String", "P", "io.github.zombiesaa.map.SpawnPointDefinition"},
                {"isSpawnAreaActive", "boolean", "P", "java.lang.String"},
                {"tickSneakRepairs", "void", "P"},
                {"doorForInteraction", "java.util.Optional", "P", "io.github.zombiesaa.map.BlockPos"},
                {"spawnDoorHolograms", "void", "P"},
                {"clearDoorHolograms", "void", "P"},
                {"spawnComponentDisplays", "void", "P"},
                {"clearComponentDisplays", "void", "P"},
                {"isComponentDisplayEntity", "boolean", "U", "java.util.UUID"},
                {"armorShopForEntity", "io.github.zombiesaa.map.ComponentDefinition", "U", "java.util.UUID"},
                {"floatingShopForEntity", "io.github.zombiesaa.map.ComponentDefinition", "U", "java.util.UUID"},
                {"updateArmorDisplays", "void", "P"},
                {"updateComponentLabelVisibility", "void", "P"},
                {"tickInteractionHints", "void", "P"},
                {"floatingShopLookingAt", "io.github.zombiesaa.map.ComponentDefinition", "P", "org.bukkit.entity.Player", "double"},
                {"restoreDoorBlocks", "void", "P"},
                {"cleanupArenaDecor", "void", "P"}
        };
        final Class<?> windowRuntime = load("io.github.zombiesaa.game.RuntimeSupport$WindowRuntime");
        final Class<?> location = load("org.bukkit.Location");
        for (final String[] entry : forwarders) {
            final Class<?>[] params = new Class<?>[entry.length - 3];
            for (int i = 3; i < entry.length; i++) {
                params[i - 3] = switch (entry[i]) {
                    case "WindowRuntime" -> windowRuntime;
                    case "Location" -> location;
                    default -> typeFor(entry[i]);
                };
            }
            final Method method = declared(base, entry[0], params);
            check(entry[2].equals("P") ? Modifier.isProtected(method.getModifiers()) : Modifier.isPublic(method.getModifiers()),
                    "RuntimeSupport." + entry[0] + " visibility " + entry[2]);
            final Class<?> expectedReturn = switch (entry[1]) {
                case "void" -> void.class;
                case "boolean" -> boolean.class;
                case "double" -> double.class;
                case "String" -> String.class;
                case "Location" -> location;
                case "WindowRuntime" -> windowRuntime;
                default -> load(entry[1]);
            };
            eq(expectedReturn, method.getReturnType(), "RuntimeSupport." + entry[0] + " return type");
            check(baseSource.contains("mapService." + entry[0] + "("),
                    "RuntimeSupport." + entry[0] + " forwards to mapService." + entry[0]);
        }
        check(!baseSource.contains("mapService.hasInteractionHint("),
                "hasInteractionHint is not a base forwarder");
        boolean baseHasHint = false;
        try {
            base.getDeclaredMethod("hasInteractionHint", UUID.class);
            baseHasHint = true;
        } catch (final NoSuchMethodException ignored) {
            // expected: R4-02 removed the base hook; MapInteractionService owns the hint
        }
        check(!baseHasHint, "RuntimeSupport no longer declares hasInteractionHint");
        check(interactionSource.contains("public boolean hasInteractionHint(final UUID playerId) {")
                        && interactionSource.contains("state.interactionHintTargets.containsKey(playerId)"),
                "MapInteractionService.hasInteractionHint uses its own interactionHintTargets");
        check(gmSource.contains("return support.mapService.hasInteractionHint(playerId);"),
                "GameManager.hudInteractionHint calls MapService.hasInteractionHint (facade -> MapInteractionService)");
        check(!gmSource.contains("return hasInteractionHint(playerId);"),
                "GameManager.hudInteractionHint no longer calls a base hasInteractionHint hook");

        // Single construction / initialization order.
        eq(1, countOccurrences(gmSource, "new MapService(this)"), "GameManager constructs MapService exactly once");
        eq(1, countOccurrences(gmSource, "new MapService("), "exactly one `new MapService(` call site in GameManager");
        final int superAt = gmSource.indexOf("        this.support = new RuntimeSupport(plugin, worldManager, this);");
        final int hudAt = gmSource.indexOf("        support.hudService = new HudService(this);");
        final int mapAt = gmSource.indexOf("        support.mapService = new MapService(this);");
        final int debugAt = gmSource.indexOf("        this.adminDebugService = new AdminDebugService(this);");
        final int lifecycleAt = gmSource.indexOf("        this.lifecycleService = new GameLifecycleService(this, support);");
        check(superAt >= 0 && hudAt > superAt, "hudService is initialized after the RuntimeSupport composition object");
        check(mapAt > hudAt, "mapService is initialized after hudService");
        check(debugAt > mapAt && lifecycleAt > debugAt, "mapService is live before the debug and lifecycle services");
        check(gmSource.contains("public final class GameManager implements GameContext, AdminDebugHost, HudHost, MapHost, WeaponHost {"),
                "GameManager declaration: implements GameContext, AdminDebugHost, HudHost, MapHost, WeaponHost; extends Object");
        check(gmSource.contains("private final RuntimeSupport support;"),
                "GameManager composes the single RuntimeSupport instance");
        check(zmSource.contains("public final class ZombieManager {"),
                "ZombieManager declaration: standalone static-only shim (no base class)");
        check(!zmSource.contains("extends ") && !zmSource.contains("implements "),
                "ZombieManager shim has no extends/implements clause");
        check(!zmSource.contains("import io.github.zombiesaa.map.MapRuntime;"), "ZombieManager no longer imports MapRuntime");
        check(mrSource.contains("public final class MapRuntime {"), "MapRuntime declaration: static utility class");
        check(!mrSource.contains("extends ") && !mrSource.contains("implements "),
                "MapRuntime utility has no extends/implements clause");

        // GameManager implements every MapHost method as its own public method.
        final Class<?> mapHost = load(MH);
        for (final Method port : mapHost.getDeclaredMethods()) {
            final Method impl = declared(gm, port.getName(), port.getParameterTypes());
            check(Modifier.isPublic(impl.getModifiers()) && !Modifier.isStatic(impl.getModifiers()),
                    "GameManager implements MapHost." + port.getName() + " as a public instance method");
            eq(gm, impl.getDeclaringClass(), "GameManager." + port.getName() + " is declared on GameManager");
            eq(port.getReturnType(), impl.getReturnType(), "GameManager." + port.getName() + " return type matches MapHost");
        }
        for (final String call : new String[]{
                "return support.windowBreakRadius;", "return support.blockChanges;", "return support.recordedChanges;",
                "return Collections.unmodifiableMap(support.windowRuntimes);", "return support.doorHolograms;", "return support.componentDisplays;",
                "return support.componentLabels;", "return support.armorDisplays;",
                "support.feedback(player, line);", "support.sendGoldChat(player, gold, critical);",
                "support.playWorldSound(location, sound, volume, pitch);"}) {
            check(gmSource.contains(call), "GameManager MapHost delegate: " + call);
        }
        check(gmSource.contains("return Collections.unmodifiableMap(support.windowRuntimes);"),
                "GameManager.windowRuntimes() stays the unmodifiable view for AdminDebugHost");
        check(gmSource.contains("public Map<String, WindowRuntime> liveWindowRuntimes() {\n        return support.windowRuntimes;"),
                "GameManager.liveWindowRuntimes() exposes the live mutable map only for MapService");

        // No map service stores duplicate runtime state or ever constructs the runtime.
        final String[] allServiceSources = {facadeSource, stateSource, interactionSource, windowSource, doorSource, componentSource};
        for (final String source : allServiceSources) {
            for (final String forbidden : new String[]{
                    "new GameManager(", "new M4Runtime(", "new DebugCommands("}) {
                check(!source.contains(forbidden), "map service source must not contain: " + forbidden);
            }
        }
        for (final String[] named : namedSources) {
            for (final String forbidden : new String[]{"new MapService(", "new MapServiceState(", "new MapInteractionService(",
                    "new WindowService(", "new DoorService(", "new ComponentDisplayService(", "class " + named[0] + " extends "
                    + "", "class " + named[0] + " implements "}) {
                check(!named[1].contains(forbidden), named[0] + " source must not contain: " + forbidden);
            }
        }
        check(stateSource.contains("final class MapServiceState {"), "MapServiceState is a package-private final state owner");
        check(!stateSource.contains("class MapServiceState extends") && !stateSource.contains("class MapServiceState implements"),
                "MapServiceState extends/implements nothing");
        final String allServiceSource = interactionSource + windowSource + doorSource + componentSource;
        for (final String access : new String[]{
                "host.session()", "host.activeMap()", "host.activeWorld()", "host.plugin()",
                "host.weaponItems()", "host.blockChanges()", "host.recordedChanges()",
                "host.liveWindowRuntimes()", "host.doorHolograms()", "host.componentDisplays()",
                "host.componentLabels()", "host.armorDisplays()", "host.windowBreakRadius()",
                "host.refreshHud()", "host.onlineParticipants()", "host.feedback(",
                "host.sendGoldChat(", "host.playWorldSound(", "host.zombies().isEmpty()",
                "host.zombies().values()", "host.actionBarUntil("}) {
            check(allServiceSource.contains(access), "focused map services read live runtime via " + access);
        }
        check(!hostSource.contains("setSession") && !hostSource.contains("setActiveMap")
                        && !hostSource.contains("setMaps") && !hostSource.contains("setHuds")
                        && !hostSource.contains("setWindowRuntimes"),
                "MapHost adds no session/map/state setters (only live collection accessors)");

        // Production-wide: one facade/service set, no MapRuntime superclass, still one manager/runtime.
        int extendsMap = 0;
        int extendsHud = 0;
        int newMapService = 0;
        int newInteraction = 0;
        int newWindow = 0;
        int newDoor = 0;
        int newComponent = 0;
        int newState = 0;
        int newManager = 0;
        int newM4 = 0;
        try (Stream<Path> files = Files.walk(root)) {
            for (final Path file : files.filter(path -> path.toString().endsWith(".java")).toList()) {
                final String source = readSource(file);
                extendsMap += countOccurrences(source, "extends MapRuntime");
                extendsHud += countOccurrences(source, "extends HudManager");
                newMapService += countOccurrences(source, "new MapService(");
                newInteraction += countOccurrences(source, "new MapInteractionService(");
                newWindow += countOccurrences(source, "new WindowService(");
                newDoor += countOccurrences(source, "new DoorService(");
                newComponent += countOccurrences(source, "new ComponentDisplayService(");
                newState += countOccurrences(source, "new MapServiceState(");
                newManager += countOccurrences(source, "new GameManager(");
                newM4 += countOccurrences(source, "new M4Runtime(");
            }
        } catch (final IOException ex) {
            throw new AssertionError("FAIL: cannot walk " + root.toAbsolutePath() + " (" + ex.getMessage() + ")");
        }
        eq(0, extendsMap, "no production class extends MapRuntime any more");
        eq(0, extendsHud, "no production class extends HudManager any more");
        eq(1, newMapService, "exactly one `new MapService(` call site in production (GameManager)");
        eq(1, newInteraction, "exactly one `new MapInteractionService(` (facade)");
        eq(1, newWindow, "exactly one `new WindowService(` (facade)");
        eq(1, newDoor, "exactly one `new DoorService(` (facade)");
        eq(1, newComponent, "exactly one `new ComponentDisplayService(` (facade)");
        eq(1, newState, "exactly one `new MapServiceState(` (facade)");
        eq(1, newManager, "still exactly one `new GameManager(` call site in production");
        eq(1, newM4, "still exactly one `new M4Runtime(` call site in production");
    }


    // ------------------------------------------------- 3. pure static helpers unchanged

    /**
     * Minimal dynamic MapHost stub for the independent-construction test: every
     * primitive returns its zero value, collections return fresh empty mutable
     * instances, everything else null. No server/Bukkit state is read.
     */
    private static MapHost stubHost() {
        return (MapHost) java.lang.reflect.Proxy.newProxyInstance(
                MapHost.class.getClassLoader(), new Class<?>[]{MapHost.class}, (proxy, method, args) -> {
                    final Class<?> returnType = method.getReturnType();
                    if (returnType == boolean.class) {
                        return false;
                    }
                    if (returnType == int.class) {
                        return 0;
                    }
                    if (returnType == long.class) {
                        return 0L;
                    }
                    if (returnType == double.class) {
                        return 0.0;
                    }
                    if (java.util.Map.class.isAssignableFrom(returnType)) {
                        return new java.util.HashMap<>();
                    }
                    if (java.util.List.class.isAssignableFrom(returnType)) {
                        return new java.util.ArrayList<>();
                    }
                    if (java.util.Set.class.isAssignableFrom(returnType)) {
                        return new java.util.HashSet<>();
                    }
                    return null;
                });
    }

    /**
     * Each focused service can be constructed on its own with (host, shared
     * state, explicit collaborator) and invoked without the facade / a server.
     */
    private static void testFocusedServicesIndependentConstruction() {
        final MapHost host = stubHost();
        final MapServiceState state = new MapServiceState();
        final MapInteractionService interaction = new MapInteractionService(host, state);
        final WindowService window = new WindowService(host, state, interaction);
        final DoorService door = new DoorService(host, state, interaction);
        final ComponentDisplayService component = new ComponentDisplayService(host, state, door);
        check(interaction != null && window != null && door != null && component != null,
                "all four focused services construct independently with host + shared state");

        final UUID id = UUID.randomUUID();
        check(!interaction.hasInteractionHint(id), "fresh MapInteractionService has no hint target");
        check(!interaction.hasInteractionHint(null), "hasInteractionHint(null) is false");
        state.interactionHintTargets.put(id, "test-target");
        check(interaction.hasInteractionHint(id),
                "MapInteractionService reads the live shared MapServiceState.interactionHintTargets");
        state.interactionHintTargets.clear();

        // With a null-session/empty stub host these public operations are harmless no-ops.
        window.tickSneakRepairs();
        door.clearDoorHolograms();
        component.clearComponentDisplays();
        interaction.tickInteractionHints();
        check(state.doorPriceHolograms.isEmpty() && state.doorHologramLanguages.isEmpty(),
                "DoorService.clearDoorHolograms clears only its own shared state fields");
        check(state.componentLabelTexts.isEmpty() && state.componentLabelPriceComponents.isEmpty()
                        && state.componentLabelPriceStands.isEmpty() && state.floatingShopDisplayComponents.isEmpty(),
                "ComponentDisplayService.clearComponentDisplays clears only its own shared state fields");
        check(state.windowRepairStates.isEmpty() && state.windowRepairSession == null,
                "WindowService.tickSneakRepairs leaves the shared repair state untouched when no session is running");
        check(state.interactionHintTargets.isEmpty() && state.interactionHintSession == null,
                "MapInteractionService.tickInteractionHints leaves its state untouched when no session is running");
    }

    private static void testStaticHelpers() {
        final Component doorLine = MapRuntime.doorOpenedMessage("Steve", "Bumper Cars");
        final Component doorExpected = Component.text("Steve", net.kyori.adventure.text.format.NamedTextColor.AQUA)
                .append(Component.text(" opened ", net.kyori.adventure.text.format.NamedTextColor.GRAY))
                .append(Component.text("Bumper Cars", net.kyori.adventure.text.format.NamedTextColor.GREEN,
                        net.kyori.adventure.text.format.TextDecoration.BOLD))
                .append(Component.text("!", net.kyori.adventure.text.format.NamedTextColor.GRAY));
        check(doorLine.equals(doorExpected), "doorOpenedMessage keeps the exact EN segments/colours");
        check(doorLine.equals(MapRuntime.doorOpenedMessage("Steve", "Bumper Cars", "en")),
                "doorOpenedMessage two-arg facade equals the EN overload");
        check(!doorLine.equals(MapRuntime.doorOpenedMessage("Steve", "Bumper Cars", "zh")),
                "doorOpenedMessage zh overload is localised differently");
        final Title doorBanner = MapRuntime.doorOpenedTitle("Steve", "Bumper Cars");
        check(doorBanner.title().equals(Component.empty()), "doorOpenedTitle keeps the empty big title");
        check(doorBanner.subtitle().equals(doorExpected), "doorOpenedTitle subtitle equals the door message");
        check(Duration.ofMillis(500).equals(doorBanner.times().fadeIn())
                        && Duration.ofMillis(3000).equals(doorBanner.times().stay())
                        && Duration.ofMillis(500).equals(doorBanner.times().fadeOut()),
                "doorOpenedTitle keeps the 500/3000/500 ms timing");
        check(doorBanner.times().fadeIn().plus(doorBanner.times().stay())
                        .plus(doorBanner.times().fadeOut()).equals(Duration.ofSeconds(4)),
                "doorOpenedTitle total duration stays 4 s");

        // componentDisplayIcon: same pure table as RuntimeSelfTest.
        check(MapRuntime.componentDisplayIcon(null, "") == null, "componentDisplayIcon(null) -> null");
        check(MapRuntime.componentDisplayIcon(ComponentType.ULTIMATE_MACHINE, "") == null,
                "componentDisplayIcon(ULTIMATE_MACHINE) -> null (no drop item)");
        check(MapRuntime.componentDisplayIcon(ComponentType.ARMOR_SHOP, "") == null,
                "componentDisplayIcon(ARMOR_SHOP) -> null");
        check(MapRuntime.componentDisplayIcon(ComponentType.LUCKY_CHEST, "") == null,
                "componentDisplayIcon(LUCKY_CHEST) -> null");
        check(MapRuntime.componentDisplayIcon(ComponentType.PERK_MACHINE, "") != null,
                "componentDisplayIcon(PERK_MACHINE) -> non-null");
        check(MapRuntime.componentDisplayIcon(ComponentType.PERK_VENDING, "") != null,
                "componentDisplayIcon(PERK_VENDING) -> non-null");
        check(MapRuntime.componentDisplayIcon(ComponentType.TEAM_MACHINE, "") != null,
                "componentDisplayIcon(TEAM_MACHINE) -> non-null");
        check(MapRuntime.componentDisplayIcon(ComponentType.POWER_SWITCH, "") != null,
                "componentDisplayIcon(POWER_SWITCH) -> non-null");
        check(MapRuntime.componentDisplayIcon(ComponentType.AMMO_REFILL, "") != null,
                "componentDisplayIcon(AMMO_REFILL) -> non-null");
        check(MapRuntime.componentDisplayIcon(ComponentType.WEAPON_SHOP, "rifle") != null,
                "componentDisplayIcon(WEAPON_SHOP, rifle) -> a real gun icon");
        check(MapRuntime.componentDisplayIcon(ComponentType.WEAPON_SHOP, "no_such_weapon") == Material.CHEST,
                "componentDisplayIcon(WEAPON_SHOP, unknown) falls back to CHEST");
    }

    public static void main(final String[] args) {
        testInheritanceChain();
        testServiceStateOwnership();
        testFocusedServicesIndependentConstruction();
        testStaticHelpers();
        System.out.println("MAP_SERVICE_SELFTEST_PASS=" + passed);
    }
}
