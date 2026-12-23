package io.github.zombiesaa.runtime.map;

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
 * {@code ZombieManager} now extends {@code GameRuntimeBase} directly.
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
    private static final String GRB = "io.github.zombiesaa.game.GameRuntimeBase";
    private static final String MR = "io.github.zombiesaa.map.MapRuntime";
    private static final String MS = "io.github.zombiesaa.runtime.map.MapService";
    private static final String MH = "io.github.zombiesaa.runtime.map.MapHost";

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
        eq(weaponCombat, gameManager.getSuperclass(), "GameManager extends WeaponCombat directly");
        eq(base, zombieManager.getSuperclass(), "ZombieManager extends GameRuntimeBase directly (MapRuntime skipped)");
        check(!mapRuntime.isAssignableFrom(zombieManager), "ZombieManager is not a MapRuntime");
        check(!mapRuntime.isAssignableFrom(gameManager), "GameManager is not a MapRuntime");
        check(!hudManager.isAssignableFrom(mapRuntime), "MapRuntime is not a HudManager");

        // Full chain after R4-05 + R4-01 + R4-02: depth 5, no DebugCommands/HudManager/MapRuntime node.
        final List<String> chain = new ArrayList<>();
        for (Class<?> current = gameManager; current != null; current = current.getSuperclass()) {
            chain.add(current.getName());
        }
        eq(Arrays.asList(GM, WC, WS, WE, ZM, GRB, "java.lang.Object"),
                chain,
                "GameManager -> WeaponCombat -> WeaponSkills -> WeaponEffects -> ZombieManager -> GameRuntimeBase -> Object");
        eq(5, chain.size() - 2, "GameManager inheritance depth is 5 (was 6 after R4-01, 8 at P3)");
        check(!chain.contains("io.github.zombiesaa.map.MapRuntime"), "MapRuntime is not in the GameManager chain");
        check(!chain.contains("io.github.zombiesaa.hud.HudManager"), "HudManager is not in the GameManager chain");
        check(!chain.contains("io.github.zombiesaa.dev.DebugCommands"), "DebugCommands is not in the GameManager chain");
        eq(1, base.getSuperclass() == Object.class ? 1 : 0, "GameRuntimeBase remains the chain root above Object");

        // MapRuntime is now a static-only utility class: no base class, no state, no instance API.
        check(Modifier.isFinal(mapRuntime.getModifiers()), "MapRuntime is final");
        eq(Object.class, mapRuntime.getSuperclass(), "MapRuntime extends Object (out of the runtime chain)");
        check(!base.isAssignableFrom(mapRuntime), "MapRuntime is no longer a GameRuntimeBase subclass");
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
        final Class<?> service = load(MS);
        final Class<?> host = load(MH);
        final Class<?> base = load(GRB);
        final Class<?> gm = load(GM);
        final Class<?> mapRuntime = load(MR);

        // Exactly host + the 10 former MapRuntime instance fields; nothing else is stored.
        final Set<String> instanceFields = new LinkedHashSet<>();
        final Set<String> staticFields = new LinkedHashSet<>();
        for (final Field field : service.getDeclaredFields()) {
            if (Modifier.isStatic(field.getModifiers())) {
                staticFields.add(field.getName());
            } else {
                instanceFields.add(field.getName());
                check(Modifier.isPrivate(field.getModifiers()), "MapService field is private: " + field.getName());
            }
        }
        eq(new LinkedHashSet<>(Arrays.asList(
                        "host", "componentLabelTexts", "componentLabelPriceComponents",
                        "interactionHintTargets", "interactionHintSession", "componentLabelPriceStands",
                        "floatingShopDisplayComponents", "doorPriceHolograms", "doorHologramLanguages",
                        "windowRepairStates", "windowRepairSession")),
                instanceFields,
                "MapService owns exactly host + the 10 former MapRuntime instance fields");
        eq(new LinkedHashSet<>(Arrays.asList("ARMOR_DISPLAY_YAW", "ARMOR_LABEL_LIFT", "LUCKY_LABEL_LIFT")),
                staticFields, "MapService static fields are only the 3 immutable constants moved from MapRuntime");
        for (final Field field : service.getDeclaredFields()) {
            if (Modifier.isStatic(field.getModifiers())) {
                check(Modifier.isFinal(field.getModifiers()), "MapService static field is final: " + field.getName());
                check(!java.util.Collection.class.isAssignableFrom(field.getType())
                                && !java.util.Map.class.isAssignableFrom(field.getType()),
                        "MapService static field is not a collection: " + field.getName());
            }
        }
        try {
            final Field f = service.getDeclaredField("host");
            eq(host, f.getType(), "MapService.host has type MapHost");
            check(Modifier.isFinal(f.getModifiers()), "MapService.host is final");
            eq(java.util.Map.class, service.getDeclaredField("componentLabelTexts").getType(), "componentLabelTexts is a Map");
            eq(java.util.Map.class, service.getDeclaredField("interactionHintTargets").getType(), "interactionHintTargets is a Map");
            eq(java.util.Map.class, service.getDeclaredField("componentLabelPriceStands").getType(), "componentLabelPriceStands is a Map");
            eq(java.util.Map.class, service.getDeclaredField("floatingShopDisplayComponents").getType(), "floatingShopDisplayComponents is a Map");
            eq(java.util.Map.class, service.getDeclaredField("doorPriceHolograms").getType(), "doorPriceHolograms is a Map");
            eq(java.util.Map.class, service.getDeclaredField("doorHologramLanguages").getType(), "doorHologramLanguages is a Map");
            eq(java.util.Map.class, service.getDeclaredField("windowRepairStates").getType(), "windowRepairStates is a Map");
            eq(io.github.zombiesaa.game.GameSession.class, service.getDeclaredField("interactionHintSession").getType(),
                    "interactionHintSession is a GameSession marker");
            eq(io.github.zombiesaa.game.GameSession.class, service.getDeclaredField("windowRepairSession").getType(),
                    "windowRepairSession is a GameSession marker");
        } catch (final NoSuchFieldException ex) {
            throw new AssertionError("FAIL: missing MapService field: " + ex);
        }
        eq(0, mapRuntime.getDeclaredFields().length, "MapRuntime utility holds zero fields (no state copy left behind)");

        final Constructor<?>[] ctors = service.getDeclaredConstructors();
        eq(1, ctors.length, "MapService has exactly one constructor");
        eq(1, ctors[0].getParameterCount(), "MapService constructor takes one parameter");
        eq(host, ctors[0].getParameterTypes()[0], "MapService(MapHost) constructor");
        check(Modifier.isPublic(ctors[0].getModifiers()), "MapService(MapHost) is public");
        boolean npe = false;
        try {
            ctors[0].newInstance((Object) null);
        } catch (final ReflectiveOperationException ex) {
            npe = ex.getCause() instanceof NullPointerException;
        }
        check(npe, "MapService rejects a null host with NullPointerException");

        // Forwarders on GameRuntimeBase: exact signatures + one-line delegation to the one service.
        final Path root = sourceRoot();
        final String baseSource = readSource(root.resolve("game").resolve("GameRuntimeBase.java"));
        final String serviceSource = readSource(root.resolve("runtime").resolve("map").resolve("MapService.java"));
        final String hostSource = readSource(root.resolve("runtime").resolve("map").resolve("MapHost.java"));
        final String gmSource = readSource(root.resolve("game").resolve("GameManager.java"));
        final String zmSource = readSource(root.resolve("zombie").resolve("ZombieManager.java"));
        final String mrSource = readSource(root.resolve("map").resolve("MapRuntime.java"));

        check(baseSource.contains("protected MapService mapService;"),
                "GameRuntimeBase declares the single protected MapService mapService field");
        final Field mapServiceField;
        try {
            mapServiceField = base.getDeclaredField("mapService");
        } catch (final NoSuchFieldException ex) {
            throw new AssertionError("FAIL: GameRuntimeBase.mapService is missing");
        }
        eq(service, mapServiceField.getType(), "GameRuntimeBase.mapService has type MapService");
        check(Modifier.isProtected(mapServiceField.getModifiers()) && !Modifier.isStatic(mapServiceField.getModifiers()),
                "mapService is a protected instance field (single live service)");
        check(baseSource.contains("import io.github.zombiesaa.runtime.map.MapService;"),
                "GameRuntimeBase imports MapService");
        check(baseSource.contains("import io.github.zombiesaa.runtime.map.MapHost;") == false,
                "GameRuntimeBase does not depend on MapHost (only GameManager implements it)");

        // {name, returnType, visibility, params...}; visibility P=protected, U=public
        final String[][] forwarders = {
                {"nearestWindowTo", "WindowRuntime", "P", "org.bukkit.Location", "double"},
                {"isInteriorSide", "boolean", "P", "WindowRuntime", "org.bukkit.Location"},
                {"interiorWindowSpot", "Location", "P", "WindowRuntime"},
                {"breakWindowBoardAt", "boolean", "P", "WindowRuntime", "int"},
                {"initWindowRuntimes", "void", "P"},
                {"handleDoorClick", "void", "P", "org.bukkit.entity.Player", "io.github.zombiesaa.game.GamePlayer", "io.github.zombiesaa.map.DoorDefinition"},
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
        final Class<?> windowRuntime = load("io.github.zombiesaa.game.GameRuntimeBase$WindowRuntime");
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
                    "GameRuntimeBase." + entry[0] + " visibility " + entry[2]);
            final Class<?> expectedReturn = switch (entry[1]) {
                case "void" -> void.class;
                case "boolean" -> boolean.class;
                case "double" -> double.class;
                case "String" -> String.class;
                case "Location" -> location;
                case "WindowRuntime" -> windowRuntime;
                default -> load(entry[1]);
            };
            eq(expectedReturn, method.getReturnType(), "GameRuntimeBase." + entry[0] + " return type");
            check(baseSource.contains("mapService." + entry[0] + "("),
                    "GameRuntimeBase." + entry[0] + " forwards to mapService." + entry[0]);
        }
        check(!baseSource.contains("mapService.hasInteractionHint("),
                "hasInteractionHint is not a base forwarder");
        boolean baseHasHint = false;
        try {
            base.getDeclaredMethod("hasInteractionHint", UUID.class);
            baseHasHint = true;
        } catch (final NoSuchMethodException ignored) {
            // expected: R4-02 removed the base hook; MapService owns the hint
        }
        check(!baseHasHint, "GameRuntimeBase no longer declares hasInteractionHint");
        check(serviceSource.contains("public boolean hasInteractionHint(final UUID playerId) {")
                        && serviceSource.contains("interactionHintTargets.containsKey(playerId)"),
                "MapService.hasInteractionHint uses its own interactionHintTargets");
        check(gmSource.contains("return mapService.hasInteractionHint(playerId);"),
                "GameManager.hudInteractionHint calls MapService.hasInteractionHint");
        check(!gmSource.contains("return hasInteractionHint(playerId);"),
                "GameManager.hudInteractionHint no longer calls a base hasInteractionHint hook");

        // Single construction / initialization order.
        eq(1, countOccurrences(gmSource, "new MapService(this)"), "GameManager constructs MapService exactly once");
        eq(1, countOccurrences(gmSource, "new MapService("), "exactly one `new MapService(` call site in GameManager");
        final int superAt = gmSource.indexOf("        super(plugin, worldManager);");
        final int hudAt = gmSource.indexOf("        this.hudService = new HudService(this);");
        final int mapAt = gmSource.indexOf("        this.mapService = new MapService(this);");
        final int debugAt = gmSource.indexOf("        this.adminDebugService = new AdminDebugService(this);");
        final int settingsAt = gmSource.indexOf("        this.settingsMenu = new GameSettingsMenu(this, plugin);");
        check(superAt >= 0 && hudAt > superAt, "hudService is initialized after super(plugin, worldManager)");
        check(mapAt > hudAt, "mapService is initialized after hudService");
        check(debugAt > mapAt && settingsAt > debugAt, "mapService is live before the debug service and the rest of the constructor");
        check(gmSource.contains("public final class GameManager extends WeaponCombat implements AdminDebugHost, HudHost, MapHost {"),
                "GameManager declaration: extends WeaponCombat implements AdminDebugHost, HudHost, MapHost");
        check(zmSource.contains("public abstract class ZombieManager extends GameRuntimeBase {"),
                "ZombieManager declaration: extends GameRuntimeBase");
        check(!zmSource.contains("extends MapRuntime"), "ZombieManager no longer extends MapRuntime");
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
                "return windowBreakRadius;", "return blockChanges;", "return recordedChanges;",
                "return windowRuntimes;", "return doorHolograms;", "return componentDisplays;",
                "return componentLabels;", "return armorDisplays;",
                "super.feedback(player, line);", "super.sendGoldChat(player, gold, critical);",
                "super.playWorldSound(location, sound, volume, pitch);"}) {
            check(gmSource.contains(call), "GameManager MapHost delegate: " + call);
        }
        check(gmSource.contains("return Collections.unmodifiableMap(windowRuntimes);"),
                "GameManager.windowRuntimes() stays the unmodifiable view for AdminDebugHost");
        check(gmSource.contains("public Map<String, WindowRuntime> liveWindowRuntimes() {\n        return windowRuntimes;"),
                "GameManager.liveWindowRuntimes() exposes the live mutable map only for MapService");

        // MapService stores no duplicate runtime state and never constructs the runtime.
        for (final String forbidden : new String[]{
                "new GameManager(", "new M4Runtime(", "new MapService(", "new DebugCommands("}) {
            check(!serviceSource.contains(forbidden), "MapService source must not contain: " + forbidden);
        }
        check(serviceSource.contains("public final class MapService {"),
                "MapService declaration: plain final service class");
        check(!serviceSource.contains("class MapService extends") && !serviceSource.contains("class MapService implements"),
                "MapService extends/implements nothing (a service, not a base class)");
        for (final String access : new String[]{
                "host.session()", "host.activeMap()", "host.activeWorld()", "host.plugin()",
                "host.weaponItems()", "host.blockChanges()", "host.recordedChanges()",
                "host.liveWindowRuntimes()", "host.doorHolograms()", "host.componentDisplays()",
                "host.componentLabels()", "host.armorDisplays()", "host.windowBreakRadius()",
                "host.refreshHud()", "host.onlineParticipants()", "host.feedback(",
                "host.sendGoldChat(", "host.playWorldSound(", "host.zombies().isEmpty()",
                "host.zombies().values()", "host.actionBarUntil("}) {
            check(serviceSource.contains(access), "MapService reads live runtime via " + access);
        }
        check(serviceSource.contains("import static io.github.zombiesaa.map.MapRuntime.doorOpenedMessage;")
                        && serviceSource.contains("import static io.github.zombiesaa.map.MapRuntime.doorOpenedTitle;")
                        && serviceSource.contains("import static io.github.zombiesaa.map.MapRuntime.componentDisplayIcon;"),
                "MapService reuses MapRuntime's 3 static helpers via static imports");
        check(!hostSource.contains("setSession") && !hostSource.contains("setActiveMap")
                        && !hostSource.contains("setMaps") && !hostSource.contains("setHuds")
                        && !hostSource.contains("setWindowRuntimes"),
                "MapHost adds no session/map/state setters (only live collection accessors)");

        // Production-wide: one MapService, no MapRuntime superclass, still one manager/runtime.
        int extendsMap = 0;
        int extendsHud = 0;
        int newMapService = 0;
        int newManager = 0;
        int newM4 = 0;
        try (Stream<Path> files = Files.walk(root)) {
            for (final Path file : files.filter(path -> path.toString().endsWith(".java")).toList()) {
                final String source = readSource(file);
                extendsMap += countOccurrences(source, "extends MapRuntime");
                extendsHud += countOccurrences(source, "extends HudManager");
                newMapService += countOccurrences(source, "new MapService(");
                newManager += countOccurrences(source, "new GameManager(");
                newM4 += countOccurrences(source, "new M4Runtime(");
            }
        } catch (final IOException ex) {
            throw new AssertionError("FAIL: cannot walk " + root.toAbsolutePath() + " (" + ex.getMessage() + ")");
        }
        eq(0, extendsMap, "no production class extends MapRuntime any more");
        eq(0, extendsHud, "no production class extends HudManager any more");
        eq(1, newMapService, "exactly one `new MapService(` call site in production (GameManager)");
        eq(1, newManager, "still exactly one `new GameManager(` call site in production");
        eq(1, newM4, "still exactly one `new M4Runtime(` call site in production");
    }

    // ------------------------------------------------- 3. pure static helpers unchanged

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
        testStaticHelpers();
        System.out.println("MAP_SERVICE_SELFTEST_PASS=" + passed);
    }
}
