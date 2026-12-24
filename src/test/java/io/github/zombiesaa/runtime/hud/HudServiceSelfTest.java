package io.github.zombiesaa.runtime.hud;

import io.github.zombiesaa.core.map.MapIntroProfile;
import io.github.zombiesaa.core.session.GameDifficulty;
import io.github.zombiesaa.game.RuntimeSupport;
import io.github.zombiesaa.core.session.GameSession;
import io.github.zombiesaa.hud.HudManager;
import io.github.zombiesaa.hud.PlayerHud;
import io.github.zombiesaa.runtime.GameContext;
import io.github.zombiesaa.weapon.ReloadFeedbackRules;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import net.kyori.adventure.text.format.TextDecoration;
import org.bukkit.entity.Player;
import org.bukkit.scheduler.BukkitTask;

import java.io.IOException;
import java.lang.reflect.Constructor;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.lang.reflect.Modifier;
import java.lang.reflect.RecordComponent;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Stream;

/**
 * Pure-JDK tests for R4-01: HUD instance state/behaviour moved from
 * {@code hud.HudManager} into {@link HudService} ({@code runtime.hud}) and
 * {@code MapRuntime} became a static-helper utility (R4-02 moved its instance
 * logic to {@code runtime.map.MapService}); the chain is 5 deep now.
 *
 * <p>No server is started. Reflection only loads classes; behavioural checks
 * are on the pure static helpers kept in {@code HudManager}. Source assertions
 * cover the inheritance chain, the one-time wiring, the forwarding layer and
 * the "no hud -> runtime import" rule that keeps the package graph acyclic.</p>
 */
public final class HudServiceSelfTest {

    private static int passed = 0;

    private static final String GM = "io.github.zombiesaa.game.GameManager";
    private static final String WC = "io.github.zombiesaa.weapon.WeaponCombat";
    private static final String WS = "io.github.zombiesaa.weapon.WeaponSkills";
    private static final String WE = "io.github.zombiesaa.weapon.WeaponEffects";
    private static final String ZM = "io.github.zombiesaa.zombie.ZombieManager";
    private static final String MR = "io.github.zombiesaa.map.MapRuntime";
    private static final String GRB = "io.github.zombiesaa.game.RuntimeSupport";
    private static final String HM = "io.github.zombiesaa.hud.HudManager";

    private HudServiceSelfTest() {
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
            return Class.forName(fqn, false, HudServiceSelfTest.class.getClassLoader());
        } catch (final ClassNotFoundException ex) {
            throw new AssertionError("FAIL: missing class " + fqn);
        }
    }

    private static Class<?> typeFor(final String name) {
        return switch (name) {
            case "int" -> int.class;
            case "long" -> long.class;
            case "boolean" -> boolean.class;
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

    // ------------------------------------------------- 1. inheritance chain / utility

    private static void testInheritanceChain() {
        final Class<?> gameManager = load(GM);
        final Class<?> weaponCombat = load(WC);
        final Class<?> zombieManager = load(ZM);
        final Class<?> mapRuntime = load(MR);
        final Class<?> base = load(GRB);
        final Class<?> hudManager = load(HM);
        final Class<?> service = load("io.github.zombiesaa.runtime.hud.HudService");
        final Class<?> host = load("io.github.zombiesaa.runtime.hud.HudHost");
        final Class<?> context = load("io.github.zombiesaa.runtime.GameContext");

        check(Modifier.isFinal(gameManager.getModifiers()), "GameManager is final");
        eq(Object.class, gameManager.getSuperclass(), "GameManager extends Object (R4-07: inheritance chain removed)");
        check(!zombieManager.isAssignableFrom(gameManager), "ZombieManager left the chain (R4-03e static-only shim)");
        eq(Object.class, zombieManager.getSuperclass(), "ZombieManager extends Object (out of the runtime chain)");
        check(!weaponCombat.isAssignableFrom(gameManager), "GameManager is not a WeaponCombat");
        eq(Object.class, mapRuntime.getSuperclass(), "MapRuntime extends Object (R4-02: static utility outside the chain)");
        check(Modifier.isFinal(mapRuntime.getModifiers()), "MapRuntime utility is final");
        check(!hudManager.isAssignableFrom(mapRuntime), "MapRuntime is not a HudManager");
        check(!hudManager.isAssignableFrom(gameManager), "GameManager is not a HudManager");

        // Full chain after R4-05 + R4-01 + R4-02 + R4-04 + R4-03e: depth 1, no
        // DebugCommands / HudManager / MapRuntime / Weapon* / ZombieManager nodes.
        final List<String> chain = new ArrayList<>();
        for (Class<?> current = gameManager; current != null; current = current.getSuperclass()) {
            chain.add(current.getName());
        }
        eq(Arrays.asList(
                        GM, "java.lang.Object"),
                chain,
                "GameManager -> Object (RuntimeSupport is composed, not inherited; R4-07)");
        eq(0, chain.size() - 2, "GameManager inheritance depth is 0 (was 5 after R4-02, 8 at P3)");
        check(!chain.contains(ZM), "ZombieManager is not in the GameManager inheritance chain (R4-03e)");
        check(!chain.contains("io.github.zombiesaa.hud.HudManager"), "HudManager is not in the GameManager chain");
        check(!chain.contains("io.github.zombiesaa.dev.DebugCommands"), "DebugCommands is not in the GameManager chain");
        check(!chain.contains("io.github.zombiesaa.map.MapRuntime"), "MapRuntime is not in the GameManager chain (R4-02)");
        check(!chain.contains("io.github.zombiesaa.weapon.WeaponCombat")
                        && !chain.contains("io.github.zombiesaa.weapon.WeaponSkills")
                        && !chain.contains("io.github.zombiesaa.weapon.WeaponEffects"),
                "WeaponCombat/WeaponSkills/WeaponEffects are not in the GameManager chain (R4-04)");

        // HudManager is a static-only utility class: no base class, no state, no instance API.
        check(Modifier.isFinal(hudManager.getModifiers()), "HudManager is final");
        eq(Object.class, hudManager.getSuperclass(), "HudManager extends Object (extends no runtime class)");
        check(!base.isAssignableFrom(hudManager), "HudManager is no longer a RuntimeSupport subclass");
        eq(0, hudManager.getDeclaredFields().length, "HudManager declares no fields (all HUD state moved to HudService)");
        final Constructor<?>[] hudCtors = hudManager.getDeclaredConstructors();
        eq(1, hudCtors.length, "HudManager has exactly one constructor");
        check(Modifier.isPrivate(hudCtors[0].getModifiers()), "HudManager constructor is private (utility class)");
        int hudStaticMethods = 0;
        int hudInstanceMethods = 0;
        for (final Method method : hudManager.getDeclaredMethods()) {
            if (Modifier.isStatic(method.getModifiers())) {
                hudStaticMethods++;
            } else {
                hudInstanceMethods++;
            }
        }
        eq(0, hudInstanceMethods, "HudManager exposes no instance methods (behaviour lives in HudService)");
        check(hudStaticMethods >= 11, "HudManager keeps its public static helper methods (" + hudStaticMethods + ")");

        // HudService is a plain final service, not part of the inheritance chain.
        check(Modifier.isFinal(service.getModifiers()), "HudService is final");
        eq(Object.class, service.getSuperclass(), "HudService extends Object (a service, not a base class)");
        check(!org.bukkit.event.Listener.class.isAssignableFrom(service), "HudService is not a Bukkit listener");
        check(!org.bukkit.event.Listener.class.isAssignableFrom(host), "HudHost is not a Bukkit listener");
        check(!org.bukkit.event.Listener.class.isAssignableFrom(hudManager), "HudManager utility is not a Bukkit listener");

        // HudHost reuses the P3 read-only context port and only adds the small HUD port.
        check(host.isInterface(), "HudHost is an interface");
        check(context.isAssignableFrom(host), "HudHost extends GameContext");
        check(host.isAssignableFrom(gameManager), "GameManager implements HudHost");
        check(context.isAssignableFrom(gameManager), "GameManager still implements GameContext");
        eq(new LinkedHashSet<>(Arrays.asList(
                        "countdownLeft", "roundTransitionPending", "wavesSpawned", "wavesTotal",
                        "hud", "putHud", "actionBarUntil", "clearActionBarUntil", "hudInteractionHint")),
                methodNames(host),
                "HudHost declares exactly the 9 minimal HUD operations");
        for (final Method method : host.getDeclaredMethods()) {
            check(Modifier.isAbstract(method.getModifiers()), "HudHost operation is abstract (no default state logic): " + method.getName());
        }

        // GameContext itself is unchanged (13 read-only methods, no mutator).
        final Set<String> contextMethods = new LinkedHashSet<>();
        for (final Method method : context.getDeclaredMethods()) {
            contextMethods.add(method.getName());
            check(!method.getName().startsWith("set") && !method.getName().startsWith("mutate"),
                    "GameContext has no mutator: " + method.getName());
        }
        eq(new LinkedHashSet<>(Arrays.asList(
                        "plugin", "worldManager", "maps", "session", "activeMap", "activeWorld",
                        "activeSpawn", "mapRules", "weaponItems", "skillItems", "m4Runtime",
                        "zombies", "cleaningUp")),
                contextMethods, "GameContext keeps its P3 method set unchanged");

        // Static API used by RuntimeSelfTest stays on HudManager with exact signatures.
        final String[][] staticNames = {
                {"reloadingActionBar"}, {"lockHunger", "org.bukkit.entity.Player"},
                {"tabNameComponent", "java.lang.String", "int"},
                {"powerUpBarView", "io.github.zombiesaa.core.session.GameSession", "long"},
                {"powerUpBarView", "java.lang.String", "io.github.zombiesaa.core.session.GameSession", "long"},
                {"powerUpBarTitle", "java.util.List", "long"},
                {"powerUpBarTitle", "java.lang.String", "java.util.List", "long"},
                {"formatPowerUpSeconds", "long"},
                {"introBossBarTitle", "java.lang.String"},
                {"introBossBarTitle", "io.github.zombiesaa.core.map.MapIntroProfile", "java.lang.String"},
                {"difficultyLabel", "io.github.zombiesaa.core.session.GameDifficulty", "boolean"}
        };
        for (final String[] entry : staticNames) {
            final Class<?>[] params = new Class<?>[entry.length - 1];
            for (int i = 1; i < entry.length; i++) {
                params[i - 1] = typeFor(entry[i]);
            }
            final Method method = declared(hudManager, entry[0], params);
            check(Modifier.isPublic(method.getModifiers()) && Modifier.isStatic(method.getModifiers()),
                    "HudManager keeps public static " + entry[0] + '/' + params.length);
        }
        // PowerUpBarView record + component names/types.
        final Class<?> view = load(HM + "$PowerUpBarView");
        check(view.isRecord(), "HudManager.PowerUpBarView is still a record");
        final RecordComponent[] components = view.getRecordComponents();
        eq(3, components.length, "PowerUpBarView has 3 components");
        eq("active", components[0].getName(), "PowerUpBarView.active");
        eq("title", components[1].getName(), "PowerUpBarView.title");
        eq("progress", components[2].getName(), "PowerUpBarView.progress");
        eq(List.class, components[0].getType(), "PowerUpBarView.active type List");
        eq(Component.class, components[1].getType(), "PowerUpBarView.title type Component");
        eq(float.class, components[2].getType(), "PowerUpBarView.progress type float");

        // The static utility must not secretly import runtime (it would close hud<->runtime).
        final Path root = sourceRoot();
        final Path hudDir = root.resolve("hud");
        int hudRuntimeImports = 0;
        try (Stream<Path> files = Files.list(hudDir)) {
            for (final Path file : files.filter(path -> path.toString().endsWith(".java")).toList()) {
                final String source = readSource(file);
                hudRuntimeImports += countOccurrences(source, "import io.github.zombiesaa.runtime");
            }
        } catch (final IOException ex) {
            throw new AssertionError("FAIL: cannot list " + hudDir + " (" + ex.getMessage() + ")");
        }
        eq(0, hudRuntimeImports, "no hud/* source imports runtime.* (runtime -> hud stays one-way, no new hud<->runtime cycle)");
    }

    // ------------------------------------------------- 2. service owns the HUD state

    private static void testServiceStateOwnership() {
        final Class<?> service = load("io.github.zombiesaa.runtime.hud.HudService");
        final Class<?> host = load("io.github.zombiesaa.runtime.hud.HudHost");
        final Class<?> base = load(GRB);
        final Class<?> sidebar = load("io.github.zombiesaa.runtime.hud.SidebarService");
        final Class<?> bossBars = load("io.github.zombiesaa.runtime.hud.BossBarService");
        final Class<?> tabNames = load("io.github.zombiesaa.runtime.hud.TabNameService");
        final Class<?> playerStatus = load("io.github.zombiesaa.runtime.hud.PlayerStatusHudService");

        // P5/R5-03: the facade keeps only orchestration + reload-indicator state;
        // the former HudManager fields now live in their focused collaborators.
        final Set<String> instanceFields = new LinkedHashSet<>();
        final Set<String> staticFields = new LinkedHashSet<>();
        for (final Field field : service.getDeclaredFields()) {
            if (Modifier.isStatic(field.getModifiers())) {
                staticFields.add(field.getName());
            } else {
                instanceFields.add(field.getName());
                check(Modifier.isPrivate(field.getModifiers()), "HudService field is private: " + field.getName());
            }
        }
        eq(new LinkedHashSet<>(Arrays.asList(
                        "host", "sidebar", "bossBars", "tabNames", "playerStatus",
                        "reloadingIndicatorPlayers", "reloadIndicatorSession")),
                instanceFields,
                "HudService facade owns host + four collaborators + reload-indicator bookkeeping");
        eq(new LinkedHashSet<String>(), staticFields, "HudService facade declares no static fields");

        try {
            final Field f = service.getDeclaredField("host");
            eq(host, f.getType(), "HudService.host has type HudHost");
            check(Modifier.isFinal(f.getModifiers()), "HudService.host is final");
            eq(java.util.Set.class, service.getDeclaredField("reloadingIndicatorPlayers").getType(), "reloadingIndicatorPlayers is a Set");
            eq(GameSession.class, service.getDeclaredField("reloadIndicatorSession").getType(), "reloadIndicatorSession is a GameSession marker");
            eq(sidebar, service.getDeclaredField("sidebar").getType(), "HudService.sidebar type is SidebarService");
            eq(bossBars, service.getDeclaredField("bossBars").getType(), "HudService.bossBars type is BossBarService");
            eq(tabNames, service.getDeclaredField("tabNames").getType(), "HudService.tabNames type is TabNameService");
            eq(playerStatus, service.getDeclaredField("playerStatus").getType(), "HudService.playerStatus type is PlayerStatusHudService");
            // Collaborator ownership: each former HudManager field has exactly one new owner.
            eq(new LinkedHashSet<>(Arrays.asList("host", "powerUpBars", "powerUpBarTask", "introBars")),
                    instanceFieldNames(bossBars), "BossBarService owns host + powerUpBars/powerUpBarTask/introBars");
            eq(new LinkedHashSet<>(Arrays.asList(
                            "SIDEBAR_DATE", "SIDEBAR_BLANK_ROW_0", "SIDEBAR_BLANK_ROW_1", "SIDEBAR_BLANK_ROW_2")),
                    staticFieldNames(sidebar), "SidebarService owns the immutable formatting constants");
            eq(new LinkedHashSet<>(Arrays.asList("host")), instanceFieldNames(sidebar), "SidebarService holds only host");
            eq(new LinkedHashSet<>(Arrays.asList("host", "tabNameUsers")), instanceFieldNames(tabNames),
                    "TabNameService owns host + tabNameUsers");
            eq(new LinkedHashSet<>(Arrays.asList("host")), instanceFieldNames(playerStatus),
                    "PlayerStatusHudService holds only host");
            eq(java.util.Map.class, bossBars.getDeclaredField("powerUpBars").getType(), "powerUpBars is a Map");
            eq(BukkitTask.class, bossBars.getDeclaredField("powerUpBarTask").getType(), "powerUpBarTask is a BukkitTask");
            eq(java.util.Map.class, bossBars.getDeclaredField("introBars").getType(), "introBars is a Map");
            eq(java.util.Set.class, tabNames.getDeclaredField("tabNameUsers").getType(), "tabNameUsers is a Set");
        } catch (final NoSuchFieldException ex) {
            throw new AssertionError("FAIL: missing HudService field: " + ex);
        }
        final Constructor<?>[] ctors = service.getDeclaredConstructors();
        eq(1, ctors.length, "HudService has exactly one constructor");
        eq(1, ctors[0].getParameterCount(), "HudService constructor takes one parameter");
        eq(host, ctors[0].getParameterTypes()[0], "HudService(HudHost) constructor");
        check(Modifier.isPublic(ctors[0].getModifiers()), "HudService(HudHost) is public");

        // Null host is rejected before any state is created.
        boolean npe = false;
        try {
            ctors[0].newInstance((Object) null);
        } catch (final ReflectiveOperationException ex) {
            npe = ex.getCause() instanceof NullPointerException;
        }
        check(npe, "HudService rejects a null host with NullPointerException");

        // Forwarders on RuntimeSupport: exact signatures + one-line delegation to the one service.
        final Path root = sourceRoot();
        final String baseSource = readSource(root.resolve("game").resolve("RuntimeSupport.java"));
        final String serviceSource = readSource(root.resolve("runtime").resolve("hud").resolve("HudService.java"));
        final String sidebarSource = readSource(root.resolve("runtime").resolve("hud").resolve("SidebarService.java"));
        final String bossBarsSource = readSource(root.resolve("runtime").resolve("hud").resolve("BossBarService.java"));
        final String tabNamesSource = readSource(root.resolve("runtime").resolve("hud").resolve("TabNameService.java"));
        final String playerStatusSource = readSource(root.resolve("runtime").resolve("hud").resolve("PlayerStatusHudService.java"));
        final String allHudSources = serviceSource + "\n" + sidebarSource + "\n" + bossBarsSource
                + "\n" + tabNamesSource + "\n" + playerStatusSource;
        final String hostSource = readSource(root.resolve("runtime").resolve("hud").resolve("HudHost.java"));
        // R4-02b: the interaction-hint logic lives in the focused MapInteractionService.
        final String mapServiceSource = readSource(root.resolve("runtime").resolve("map").resolve("MapInteractionService.java"));
        final String gmSource = readSource(root.resolve("game").resolve("GameManager.java"));
        final String lifecycleSource = readSource(root.resolve("runtime").resolve("lifecycle").resolve("GameRoundService.java"));
        final String mrSource = readSource(root.resolve("map").resolve("MapRuntime.java"));
        final String zmSource = readSource(root.resolve("zombie").resolve("ZombieManager.java"));
        final String cleanupSource = readSource(root.resolve("runtime").resolve("zombie").resolve("ZombieCleanupService.java"));

        check(baseSource.contains("protected HudService hudService;"),
                "RuntimeSupport declares the single protected HudService hudService field");
        final Field hudServiceField;
        try {
            hudServiceField = base.getDeclaredField("hudService");
        } catch (final NoSuchFieldException ex) {
            throw new AssertionError("FAIL: RuntimeSupport.hudService is missing");
        }
        eq(service, hudServiceField.getType(), "RuntimeSupport.hudService has type HudService");
        check(Modifier.isProtected(hudServiceField.getModifiers()) && !Modifier.isStatic(hudServiceField.getModifiers()),
                "hudService is a protected instance field (single live service)");
        check(!baseSource.contains("import io.github.zombiesaa.hud.HudManager;"),
                "RuntimeSupport no longer imports HudManager");
        check(baseSource.contains("import io.github.zombiesaa.runtime.hud.HudService;"),
                "RuntimeSupport imports HudService");

        final String[][] forwarders = {
                {"updateHud"}, {"updateTabNames"}, {"restoreTabNames"},
                {"updateXpBar", "org.bukkit.entity.Player", "io.github.zombiesaa.core.session.GamePlayer", "long"},
                {"syncPerkEffects", "org.bukkit.entity.Player", "io.github.zombiesaa.core.session.GamePlayer"},
                {"renderHotbarPlaceholders", "org.bukkit.entity.Player", "io.github.zombiesaa.core.session.GamePlayer"},
                {"tickPowerUpBars"}, {"clearPowerUpBars"}, {"clearPowerUpBars", "java.util.UUID"},
                {"clearIntroBars"}, {"startPowerUpBarTask"}, {"cancelPowerUpBarTask"}
        };
        for (final String[] entry : forwarders) {
            final Class<?>[] params = new Class<?>[entry.length - 1];
            for (int i = 1; i < entry.length; i++) {
                params[i - 1] = typeFor(entry[i]);
            }
            final Method method = declared(base, entry[0], params);
            check(Modifier.isProtected(method.getModifiers()), "RuntimeSupport." + entry[0] + " is protected");
            eq(void.class, method.getReturnType(), "RuntimeSupport." + entry[0] + " returns void");
            check(baseSource.contains("hudService." + entry[0] + "("),
                    "RuntimeSupport." + entry[0] + " forwards to hudService." + entry[0]);
        }
        // R4-02: MapRuntime left the chain; the base hasInteractionHint hook is
        // gone. The map-layer hint and the HudHost bridge both go through MapService.
        boolean baseHasHint = false;
        try {
            base.getDeclaredMethod("hasInteractionHint", UUID.class);
            baseHasHint = true;
        } catch (final NoSuchMethodException ignored) {
            // expected: R4-02 moved the hint into MapService
        }
        check(!baseHasHint, "RuntimeSupport no longer declares hasInteractionHint (R4-02 moved it to MapService)");
        check(!baseSource.contains("hudService.hasInteractionHint("),
                "RuntimeSupport.hasInteractionHint does not forward into HudService (prevents recursion)");
        check(mapServiceSource.contains("public boolean hasInteractionHint(final UUID playerId) {")
                        && mapServiceSource.contains("interactionHintTargets.containsKey(playerId)"),
                "MapInteractionService implements the interaction hint against its own prompt targets");
        check(gmSource.contains("return support.mapService.hasInteractionHint(playerId);"),
                "GameManager.hudInteractionHint calls MapService.hasInteractionHint (no base hook, no recursion)");
        check(mrSource.contains("public final class MapRuntime {"),
                "MapRuntime declaration: static utility class (R4-02)");
        check(!mrSource.contains("extends ") && !mrSource.contains("implements "),
                "MapRuntime utility has no extends/implements clause");
        check(mrSource.contains("public static Title doorOpenedTitle(")
                        && mrSource.contains("public static Component doorOpenedMessage(")
                        && mrSource.contains("public static Material componentDisplayIcon("),
                "MapRuntime static helper API is preserved (RuntimeSelfTest)");

        // No external field access to powerUpBarTask remains; only the two new forwarder calls.
        boolean baseHasTaskField = false;
        try {
            base.getDeclaredField("powerUpBarTask");
            baseHasTaskField = true;
        } catch (final NoSuchFieldException ignored) {
            // expected: the task field moved into HudService
        }
        check(!baseHasTaskField, "RuntimeSupport has no powerUpBarTask field");
        check(!gmSource.contains("powerUpBarTask =") && !gmSource.contains("(powerUpBarTask")
                        && !gmSource.contains("this::tickPowerUpBars"),
                "GameManager no longer touches powerUpBarTask directly or references tickPowerUpBars as a method ref");
        check(!zmSource.contains("powerUpBarTask"),
                "ZombieManager static shim no longer touches powerUpBarTask directly");
        eq(1, countOccurrences(gmSource, "startPowerUpBarTask();"),
                "GameManager exposes exactly one R4-07 compatibility wrapper for startPowerUpBarTask()");
        eq(1, countOccurrences(lifecycleSource, "host.startPowerUpBarTask();"),
                "GameRoundService.startHudTask starts the power-up bar refresh through the host wrapper once");
        check(lifecycleSource.contains("host.startPowerUpBarTask();\n        cancelTask(state.windowRepairTask());"),
                "startHudTask still starts the power-up bar refresh through startPowerUpBarTask()");
        eq(2, countOccurrences(cleanupSource, "cancelPowerUpBarTask();"),
                "ZombieCleanupService cleanup paths cancel the power-up bar refresh through cancelPowerUpBarTask() (2 sites)");
        check(bossBarsSource.contains("Bukkit.getScheduler().runTaskTimer(host.plugin(), this::tickPowerUpBars, 2L, 2L);"),
                "BossBarService.startPowerUpBarTask keeps the original scheduler call shape (plugin host, 2-tick period)");
        check(bossBarsSource.contains("powerUpBarTask = null;"),
                "BossBarService.cancelPowerUpBarTask resets its own task field");

        // Single construction / initialization order.
        eq(1, countOccurrences(gmSource, "new HudService(this)"), "GameManager constructs HudService exactly once");
        eq(1, countOccurrences(gmSource, "new HudService("), "exactly one `new HudService(` call site in GameManager");
        final int superAt = gmSource.indexOf("        this.support = new RuntimeSupport(plugin, worldManager, this);");
        final int hudAt = gmSource.indexOf("        support.hudService = new HudService(this);");
        final int debugAt = gmSource.indexOf("        this.adminDebugService = new AdminDebugService(this);");
        final int lifecycleAt = gmSource.indexOf("        this.lifecycleService = new GameLifecycleService(this, support);");
        check(superAt >= 0 && hudAt > superAt, "hudService is initialized after the RuntimeSupport composition object");
        check(debugAt > hudAt && lifecycleAt > debugAt,
                "hudService is the first service assignment after the composition object, before the debug and lifecycle services");
        check(gmSource.contains("public final class GameManager implements GameContext, AdminDebugHost, HudHost, MapHost, WeaponHost {"),
                "GameManager declaration: implements GameContext, AdminDebugHost, HudHost, MapHost, WeaponHost; extends Object");
        check(gmSource.contains("private final RuntimeSupport support;"),
                "GameManager composes the single RuntimeSupport instance");
        check(!gmSource.contains("import io.github.zombiesaa.hud.HudManager;"),
                "GameManager no longer imports HudManager (lockHunger comes via a static import)");
        check(gmSource.contains("import static io.github.zombiesaa.hud.HudManager.lockHunger;"),
                "GameManager's inherited static lockHunger call keeps compiling via a static import");
        check(gmSource.contains("public void syncPerkEffects(final Player player, final GamePlayer gp) {\n        support.syncPerkEffects(player, gp);"),
                "GameManager.syncPerkEffects forwards through the composed RuntimeSupport");
        check(gmSource.contains("public void refreshHud() {\n        updateHud();"),
                "GameManager.refreshHud() is preserved and forwards through the new base forwarder");

        // GameManager implements every HudHost method as its own public one-liner.
        final Class<?> gm = load(GM);
        final Class<?> hostClass = load("io.github.zombiesaa.runtime.hud.HudHost");
        for (final Method port : hostClass.getDeclaredMethods()) {
            final Method impl = declared(gm, port.getName(), port.getParameterTypes());
            check(Modifier.isPublic(impl.getModifiers()) && !Modifier.isStatic(impl.getModifiers()),
                    "GameManager implements HudHost." + port.getName() + " as a public instance method");
            eq(gm, impl.getDeclaringClass(), "GameManager." + port.getName() + " is declared on GameManager");
            eq(port.getReturnType(), impl.getReturnType(), "GameManager." + port.getName() + " return type matches HudHost");
        }
        for (final String call : new String[]{
                "return support.countdownLeft();", "return support.roundTransitionPending();", "return support.wavesSpawned;", "return support.wavesTotal;",
                "return support.huds.get(playerId);", "support.huds.put(playerId, hud);",
                "return support.actionBarUntil.get(playerId);", "support.actionBarUntil.remove(playerId);",
                "return support.mapService.hasInteractionHint(playerId);"}) {
            check(gmSource.contains(call), "GameManager HudHost delegate: " + call);
        }

        // The service stores no duplicate runtime state and never constructs the runtime.
        for (final String forbidden : new String[]{
                "new GameManager(", "new M4Runtime(", "new HudService(", "new DebugCommands(",
                "extends ", "implements "}) {
            check(!allHudSources.contains(forbidden), "HUD service sources must not contain: " + forbidden);
        }
        for (final String access : new String[]{
                "host.session()", "host.activeMap()", "host.plugin()", "host.weaponItems()",
                "host.skillItems()", "host.cleaningUp()", "host.mapRules()", "host.countdownLeft()",
                "host.roundTransitionPending()", "host.wavesSpawned()", "host.wavesTotal()",
                "host.hud(", "host.putHud(", "host.actionBarUntil(", "host.clearActionBarUntil(",
                "host.hudInteractionHint("}) {
            check(allHudSources.contains(access), "HUD services read live runtime via " + access);
        }
        check(!hostSource.contains("setSession") && !hostSource.contains("setActiveMap")
                        && !hostSource.contains("setMaps") && !hostSource.contains("setHuds"),
                "HudHost adds no session/map/state setters");

        // Import direction: HudService calls the pure HudManager helpers via static imports.
        for (final String helper : new String[]{
                "powerUpBarView", "reloadingActionBar", "lockHunger", "tabNameComponent",
                "introBossBarTitle", "difficultyLabel"}) {
            check(allHudSources.contains("import static io.github.zombiesaa.hud.HudManager." + helper + ";"),
                    "HUD services reuse HudManager." + helper + " through a static import");
        }
        check(!allHudSources.contains("import io.github.zombiesaa.hud.HudManager;\n")
                        || allHudSources.contains("import io.github.zombiesaa.hud.HudManager.PowerUpBarView;"),
                "HUD services' plain HudManager import is only for the nested PowerUpBarView type");

        // Production-wide: exactly one HudManager-less chain, one service construction, one runtime.
        int extendsHud = 0;
        int newHudService = 0;
        int newManager = 0;
        int newM4 = 0;
        try (Stream<Path> files = Files.walk(root)) {
            for (final Path file : files.filter(path -> path.toString().endsWith(".java")).toList()) {
                final String source = readSource(file);
                extendsHud += countOccurrences(source, "extends HudManager");
                newHudService += countOccurrences(source, "new HudService(");
                newManager += countOccurrences(source, "new GameManager(");
                newM4 += countOccurrences(source, "new M4Runtime(");
            }
        } catch (final IOException ex) {
            throw new AssertionError("FAIL: cannot walk " + root.toAbsolutePath() + " (" + ex.getMessage() + ")");
        }
        eq(0, extendsHud, "no production class extends HudManager any more");
        eq(1, newHudService, "exactly one `new HudService(` call site in production (GameManager)");
        eq(1, newManager, "still exactly one `new GameManager(` call site in production");
        eq(1, newM4, "still exactly one `new M4Runtime(` call site in production");
    }

    // ------------------------------------------------- 3. pure static helpers unchanged

    private static void testStaticHelpers() {
        // formatPowerUpSeconds: same rounding table as before (RuntimeSelfTest contract).
        eq("6.6", HudManager.formatPowerUpSeconds(6_600L), "formatPowerUpSeconds 6600 -> 6.6");
        eq("6.6", HudManager.formatPowerUpSeconds(6_543L), "formatPowerUpSeconds 6543 -> 6.6");
        eq("6.7", HudManager.formatPowerUpSeconds(6_601L), "formatPowerUpSeconds 6601 -> 6.7");
        eq("0.1", HudManager.formatPowerUpSeconds(1L), "formatPowerUpSeconds 1 -> 0.1");
        eq("10.0", HudManager.formatPowerUpSeconds(10_000L), "formatPowerUpSeconds 10000 -> 10.0");
        eq("0.0", HudManager.formatPowerUpSeconds(0L), "formatPowerUpSeconds 0 -> 0.0");
        eq("0.0", HudManager.formatPowerUpSeconds(-5L), "formatPowerUpSeconds negative -> 0.0");

        // difficultyLabel: identical AA labels.
        eq("EZ 模式", HudManager.difficultyLabel(GameDifficulty.EZ, true), "difficultyLabel EZ zh");
        eq("普通模式", HudManager.difficultyLabel(GameDifficulty.NORMAL, true), "difficultyLabel NORMAL zh");
        eq("RIP", HudManager.difficultyLabel(GameDifficulty.RIP, true), "difficultyLabel RIP zh");
        eq("EZ", HudManager.difficultyLabel(null, false), "difficultyLabel null -> EZ en");
        eq("Normal", HudManager.difficultyLabel(GameDifficulty.NORMAL, false), "difficultyLabel NORMAL en");
        eq("RIP", HudManager.difficultyLabel(GameDifficulty.RIP, false), "difficultyLabel RIP en");

        // reloadingActionBar: red bold RELOADING, exactly as before.
        eq(Component.text(ReloadFeedbackRules.RELOADING_TEXT, NamedTextColor.RED, TextDecoration.BOLD),
                HudManager.reloadingActionBar(), "reloadingActionBar keeps red bold RELOADING component");

        // powerUpBarView is still pure/null-safe.
        check(HudManager.powerUpBarView(null, 0L) == null, "powerUpBarView(null, now) -> null");
        check(HudManager.powerUpBarView("en", null, 0L) == null, "powerUpBarView(lang, null, now) -> null");

        // introBossBarTitle keeps the AA legacy facade and the profile-aware overload.
        check(HudManager.introBossBarTitle("en").equals(HudManager.introBossBarTitle(MapIntroProfile.alienArcadium(), "en")),
                "introBossBarTitle(en) legacy facade == AA profile overload");
        check(HudManager.introBossBarTitle("zh").equals(HudManager.introBossBarTitle(MapIntroProfile.alienArcadium(), "zh")),
                "introBossBarTitle(zh) legacy facade == AA profile overload");

        // tabNameComponent preserves name + space + gray kills; compare via component tree equality.
        final Component tab = HudManager.tabNameComponent("Ice_Axe", 12);
        eq(Component.text("Ice_Axe", NamedTextColor.WHITE)
                        .append(Component.text(" ", NamedTextColor.WHITE))
                        .append(Component.text("12", NamedTextColor.GRAY)),
                tab, "tabNameComponent keeps white name + space + gray kill count");
    }

    public static void main(final String[] args) {
        testInheritanceChain();
        testServiceStateOwnership();
        testStaticHelpers();
        System.out.println("HUD_SERVICE_SELFTEST_PASS=" + passed);
    }
}
