package io.github.zombiesaa.runtime.admin;

import io.github.zombiesaa.WorldManager;
import io.github.zombiesaa.ZombiesAAPlugin;
import io.github.zombiesaa.components.PerkType;
import io.github.zombiesaa.game.GamePlayer;
import io.github.zombiesaa.game.GameSession;
import io.github.zombiesaa.weapon.WeaponCombat;
import io.github.zombiesaa.map.MapDefinition;
import io.github.zombiesaa.runtime.GameContext;
import io.github.zombiesaa.weapon.WeaponItemFactory;
import net.kyori.adventure.text.format.NamedTextColor;
import org.bukkit.Location;
import org.bukkit.NamespacedKey;
import org.bukkit.World;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Player;

import java.io.IOException;
import java.lang.reflect.Constructor;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.lang.reflect.Modifier;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Stream;

/**
 * Pure-JDK tests for R4-05: the former {@code DebugCommands} base class moved
 * into {@link AdminDebugService} ({@code runtime.admin}) and {@code GameManager}
 * now extends {@code WeaponCombat} directly, implementing
 * {@link AdminDebugHost} as the narrow port to the one live runtime.
 *
 * <p>No server is started. Reflection is only used to load classes (never to
 * initialise them); all behavioural checks are on pure helpers
 * ({@code formatLoc}/{@code formatDamage}/{@code perkLabel}) and on source
 * wiring.</p>
 */
public final class AdminDebugServiceSelfTest {

    private static int passed = 0;

    /** The 16 public debug entry points used by ZombiesCommand, in source order. */
    private static final String[] DEBUG_ENTRIES = {
            "debugGold", "debugGiveWeapon", "debugUpgradeWeapon", "debugGiveSkill",
            "debugBuyPerk", "debugGrantPerk", "debugRefill", "debugKillZombies",
            "debugSetRound", "debugDown", "debugRevive", "debugBreakWindow",
            "debugCubeProbe", "debugPowerUp", "debugMachine", "debugDropPowerUp"
    };

    private static final Class<?>[][] DEBUG_SIGNATURES = {
            {CommandSender.class, String.class, long.class},
            {CommandSender.class, String.class, String.class, String.class},
            {CommandSender.class, String.class},
            {CommandSender.class, String.class, String.class},
            {CommandSender.class, String.class, String.class},
            {CommandSender.class, String.class, String.class},
            {CommandSender.class, String.class},
            {CommandSender.class, String.class},
            {CommandSender.class, int.class},
            {CommandSender.class, String.class},
            {CommandSender.class, String.class},
            {CommandSender.class, String.class},
            {CommandSender.class, String.class},
            {CommandSender.class, String.class, String.class},
            {CommandSender.class, String.class, String.class, String.class},
            {CommandSender.class, String.class, String.class}
    };

    private AdminDebugServiceSelfTest() {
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
            return Class.forName(fqn, false, AdminDebugServiceSelfTest.class.getClassLoader());
        } catch (final ClassNotFoundException ex) {
            throw new AssertionError("FAIL: missing class " + fqn);
        }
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

    private static List<String> declaredMethodNames(final Class<?> type) {
        final List<String> names = new ArrayList<>();
        for (final Method method : type.getDeclaredMethods()) {
            names.add(method.getName());
        }
        return names;
    }

    private static Path sourceRoot() {
        // scripts/test.ps1 runs the tests with the project directory (09_AA复刻) as cwd.
        final Path root = Path.of("plugin", "src", "main", "java", "io", "github", "zombiesaa");
        check(Files.isDirectory(root), "production source root resolves from the project root: " + root.toAbsolutePath());
        return root;
    }

    private static Path testRoot() {
        final Path root = Path.of("plugin", "src", "test", "java");
        check(Files.isDirectory(root), "test source root resolves from the project root: " + root.toAbsolutePath());
        return root;
    }

    // ------------------------------------------------- 1. inheritance chain (R4-05)

    private static void testInheritanceChain() {
        final Class<?> gameManager = load("io.github.zombiesaa.game.GameManager");
        final Class<?> debugCommands = load("io.github.zombiesaa.dev.DebugCommands");
        final Class<?> weaponCombat = load("io.github.zombiesaa.weapon.WeaponCombat");
        final Class<?> zombieManager = load("io.github.zombiesaa.zombie.ZombieManager");
        final Class<?> service = load("io.github.zombiesaa.runtime.admin.AdminDebugService");
        final Class<?> host = load("io.github.zombiesaa.runtime.admin.AdminDebugHost");
        final Class<?> context = load("io.github.zombiesaa.runtime.GameContext");

        check(Modifier.isFinal(gameManager.getModifiers()), "GameManager is final");
        eq(Object.class, gameManager.getSuperclass(),
                "GameManager extends Object (R4-07: inheritance chain removed)");
        check(!zombieManager.isAssignableFrom(gameManager), "ZombieManager left the chain (R4-03e static-only shim)");
        eq(Object.class, zombieManager.getSuperclass(), "ZombieManager extends Object (out of the runtime chain)");
        check(!weaponCombat.isAssignableFrom(gameManager), "GameManager is not a WeaponCombat");
        check(!debugCommands.isAssignableFrom(gameManager), "GameManager is not a DebugCommands");
        check(!weaponCombat.isAssignableFrom(debugCommands), "DebugCommands no longer extends WeaponCombat");
        eq(Object.class, debugCommands.getSuperclass(), "DebugCommands extends Object (no runtime chain)");
        check(Modifier.isFinal(debugCommands.getModifiers()), "DebugCommands shim is final");
        check(Modifier.isFinal(service.getModifiers()), "AdminDebugService is final");
        eq(Object.class, service.getSuperclass(), "AdminDebugService extends Object (a service, not a base class)");

        // The full chain (R4-05 + R4-01 + R4-02 + R4-04 + R4-03e): DebugCommands,
        // HudManager, MapRuntime, Weapon* and ZombieManager no longer remain on it;
        // GameManager depth 8 (P3) -> 1 now (RuntimeSupport directly).
        final List<String> chain = new ArrayList<>();
        for (Class<?> current = gameManager; current != null; current = current.getSuperclass()) {
            chain.add(current.getName());
        }
        eq(Arrays.asList(
                        "io.github.zombiesaa.game.GameManager",
                        "java.lang.Object"),
                chain,
                "GameManager -> Object (no runtime superclass; RuntimeSupport is composed)");
        eq(0, chain.size() - 2, "GameManager inheritance depth is 0 (was 8 at P3)");
        check(!chain.contains("io.github.zombiesaa.zombie.ZombieManager"),
                "ZombieManager is not in the GameManager inheritance chain (R4-03e static-only shim)");
        check(!chain.contains("io.github.zombiesaa.dev.DebugCommands"),
                "DebugCommands is not in the GameManager inheritance chain");
        check(!chain.contains("io.github.zombiesaa.hud.HudManager"),
                "HudManager is not in the GameManager inheritance chain (R4-01)");
        check(!chain.contains("io.github.zombiesaa.map.MapRuntime"),
                "MapRuntime is not in the GameManager inheritance chain (R4-02)");
        check(!chain.contains("io.github.zombiesaa.weapon.WeaponCombat")
                        && !chain.contains("io.github.zombiesaa.weapon.WeaponSkills")
                        && !chain.contains("io.github.zombiesaa.weapon.WeaponEffects"),
                "WeaponCombat/WeaponSkills/WeaponEffects are not in the GameManager chain (R4-04)");
        // Host port reuses the P3 read-only context; it is not a state holder.
        check(host.isInterface(), "AdminDebugHost is an interface");
        check(context.isAssignableFrom(host), "AdminDebugHost extends GameContext (reuses the P3 read-only port)");
        check(host.isAssignableFrom(gameManager), "GameManager implements AdminDebugHost");
        check(context.isAssignableFrom(gameManager), "GameManager still implements GameContext");
        check(!org.bukkit.event.Listener.class.isAssignableFrom(host), "AdminDebugHost is not a Bukkit listener");
        check(!org.bukkit.event.Listener.class.isAssignableFrom(service), "AdminDebugService is not a Bukkit listener");
        check(!org.bukkit.event.Listener.class.isAssignableFrom(debugCommands), "DebugCommands shim is not a Bukkit listener");

        // P3 GameContext keeps its read-only shape (13 getters, no mutators, no new setters).
        final Set<String> contextMethods = new LinkedHashSet<>();
        for (final Method method : context.getDeclaredMethods()) {
            contextMethods.add(method.getName());
        }
        eq(new LinkedHashSet<>(Arrays.asList(
                        "plugin", "worldManager", "maps", "session", "activeMap", "activeWorld",
                        "activeSpawn", "mapRules", "weaponItems", "skillItems", "m4Runtime",
                        "zombies", "cleaningUp")),
                contextMethods,
                "GameContext keeps its P3 method set unchanged (read-only port)");
        for (final Method method : context.getDeclaredMethods()) {
            check(!method.getName().startsWith("set") && !method.getName().startsWith("mutate"),
                    "GameContext has no mutator method: " + method.getName());
        }

        // Constructor/host wiring stays as specified.
        try {
            final Constructor<?> ctor = gameManager.getConstructor(ZombiesAAPlugin.class, WorldManager.class);
            check(Modifier.isPublic(ctor.getModifiers()), "GameManager(ZombiesAAPlugin, WorldManager) constructor is public");
            final Constructor<?> hostCtor = service.getConstructor(AdminDebugHost.class);
            check(Modifier.isPublic(hostCtor.getModifiers()), "AdminDebugService(AdminDebugHost) constructor is public");
            check(debugCommands.getConstructor(AdminDebugHost.class) != null,
                    "DebugCommands shim keeps a constructor taking an AdminDebugHost");
        } catch (final NoSuchMethodException ex) {
            throw new AssertionError("FAIL: missing expected constructor: " + ex);
        }

        // Static API used by RuntimeSelfTestBridge is untouched.
        try {
            final Method run = load("io.github.zombiesaa.dev.RuntimeSelfTestBridge")
                    .getMethod("run", MapDefinition.class, World.class, WeaponItemFactory.class, NamespacedKey.class);
            check(Modifier.isStatic(run.getModifiers()) && Modifier.isPublic(run.getModifiers()),
                    "RuntimeSelfTestBridge.run static API is unchanged");
        } catch (final NoSuchMethodException ex) {
            throw new AssertionError("FAIL: RuntimeSelfTestBridge.run signature changed: " + ex);
        }
    }

    // ------------------------------------------------- 2. service state ownership

    private static void testServiceHoldsNoState() {
        final Class<?> service = load("io.github.zombiesaa.runtime.admin.AdminDebugService");
        final Class<?> host = load("io.github.zombiesaa.runtime.admin.AdminDebugHost");

        // The only field is the host port: no session/maps/weapon/zombie copies.
        final Field[] fields = service.getDeclaredFields();
        eq(1, fields.length, "AdminDebugService declares exactly one field");
        eq("host", fields[0].getName(), "the single service field is the host port");
        eq(host, fields[0].getType(), "the host field has type AdminDebugHost");
        check(Modifier.isFinal(fields[0].getModifiers()), "the host port is final (bound once in the constructor)");
        check(!Modifier.isStatic(fields[0].getModifiers()), "AdminDebugService has no static state");
        for (final Class<?> stateType : new Class<?>[]{GameSession.class, Map.class, List.class, Set.class}) {
            if (stateType.isAssignableFrom(fields[0].getType())) {
                throw new AssertionError("FAIL: AdminDebugService field holds state type " + stateType);
            }
        }

        // Shim: same idea, the service delegate is its only field.
        final Class<?> shim = load("io.github.zombiesaa.dev.DebugCommands");
        final Field[] shimFields = shim.getDeclaredFields();
        eq(1, shimFields.length, "DebugCommands shim declares exactly one field (the service delegate)");
        eq(service, shimFields[0].getType(), "DebugCommands shim field is the AdminDebugService delegate");
        check(Modifier.isFinal(shimFields[0].getModifiers()), "DebugCommands shim delegate is final");

        final Path root = sourceRoot();
        final String serviceSource = readSource(root.resolve("runtime").resolve("admin").resolve("AdminDebugService.java"));
        final String hostSource = readSource(root.resolve("runtime").resolve("admin").resolve("AdminDebugHost.java"));
        final String shimSource = readSource(root.resolve("dev").resolve("DebugCommands.java"));
        final String managerSource = readSource(root.resolve("game").resolve("GameManager.java"));

        for (final String label : new String[]{"AdminDebugService", "AdminDebugHost", "DebugCommands shim"}) {
            final String source = label.equals("AdminDebugService") ? serviceSource
                    : label.equals("AdminDebugHost") ? hostSource : shimSource;
            check(!source.contains("new GameManager("), label + " never creates a GameManager");
            check(!source.contains("new M4Runtime("), label + " never creates an M4Runtime");
        }

        // The service reads live state only through the host port: every former
        // inherited field/method access goes through host.*, none by bare name.
        for (final String access : new String[]{
                "host.session()", "host.activeMap()", "host.plugin()", "host.weaponItems()",
                "host.skillItems()", "host.m4Runtime()", "host.zombies().values()",
                "host.mapRules()", "host.refreshHud()", "host.syncPerkEffects(",
                "host.windowRuntimes()", "host.breakWindowBoardAt(",
                "host.onlineParticipants()", "host.jumpToRound(", "host.downPlayer(target)",
                "host.damageZombieFromSession(", "host.feedback("}) {
            check(serviceSource.contains(access), "AdminDebugService reads live state through " + access);
        }
        check(!serviceSource.contains("extends WeaponCombat"), "AdminDebugService does not extend WeaponCombat");
        check(!serviceSource.contains("implements GameContext"), "AdminDebugService does not fake a second GameContext");
        check(!serviceSource.contains("class GameManager"), "AdminDebugService does not declare a GameManager");
        check(!serviceSource.contains("class M4Runtime"), "AdminDebugService does not declare an M4Runtime");
        check(!serviceSource.contains("implements AdminDebugHost"), "AdminDebugService is not itself the host");
        check(serviceSource.contains("public final class AdminDebugService {"), "AdminDebugService is a plain final service class");

        // AdminDebugHost only adds the minimal operation port on top of GameContext.
        check(hostSource.contains("public interface AdminDebugHost extends GameContext {"),
                "AdminDebugHost source extends GameContext");
        for (final Method method : host.getDeclaredMethods()) {
            check(method.getDeclaringClass() == host, "AdminDebugHost declares its own operation: " + method.getName());
        }
        final Set<String> hostOps = new LinkedHashSet<>();
        for (final Method method : host.getDeclaredMethods()) {
            hostOps.add(method.getName());
        }
        eq(new LinkedHashSet<>(Arrays.asList(
                        "refreshHud", "syncPerkEffects", "feedback", "onlineParticipants",
                        "jumpToRound", "downPlayer", "breakWindowBoardAt", "windowRuntimes",
                        "damageZombieFromSession")),
                hostOps,
                "AdminDebugHost adds exactly the 9 minimal runtime operations");
        check(!hostSource.contains("setSession") && !hostSource.contains("setActiveMap")
                        && !hostSource.contains("setMaps"),
                "AdminDebugHost adds no state mutators");

        // GameManager keeps the single M4Runtime construction in RuntimeSupport.
        eq(1, countOccurrences(managerSource, "new AdminDebugService(this)"),
                "GameManager constructs the AdminDebugService exactly once");
        eq(1, countOccurrences(managerSource, "new AdminDebugService("),
                "GameManager has exactly one AdminDebugService construction site");
        check(!managerSource.contains("new M4Runtime("), "GameManager still never constructs M4Runtime itself");
        check(!managerSource.contains("import io.github.zombiesaa.dev.DebugCommands;"),
                "GameManager no longer imports DebugCommands");
        check(managerSource.contains("public final class GameManager implements GameContext, AdminDebugHost, HudHost, MapHost, WeaponHost {"),
                "GameManager declaration: implements GameContext, AdminDebugHost, HudHost, MapHost, WeaponHost; extends Object");
        check(managerSource.contains("private final RuntimeSupport support;"),
                "GameManager composes the single RuntimeSupport instance instead of extending it");
        check(managerSource.contains("private final AdminDebugService adminDebugService;"),
                "GameManager has one private final AdminDebugService field");
        final int superAt = managerSource.indexOf("        this.support = new RuntimeSupport(plugin, worldManager, this);");
        final int serviceAt = managerSource.indexOf("        this.adminDebugService = new AdminDebugService(this);");
        final int lifecycleAt = managerSource.indexOf("        this.lifecycleService = new GameLifecycleService(this, support);");
        check(superAt >= 0 && serviceAt > superAt, "adminDebugService is initialised after the RuntimeSupport composition object");
        check(lifecycleAt > serviceAt, "adminDebugService is live before the lifecycle service (which owns the settings menu) is constructed");
        check(managerSource.contains("return Collections.unmodifiableMap(support.windowRuntimes);"),
                "windowRuntimes() exposes a live unmodifiable view, not a copy");

        // Source-wide: no class anywhere extends DebugCommands any more.
        int extendsDebug = 0;
        int debugImports = 0;
        try (Stream<Path> files = Files.walk(root)) {
            for (final Path file : files.filter(path -> path.toString().endsWith(".java")).toList()) {
                final String source = readSource(file);
                extendsDebug += countOccurrences(source, "extends DebugCommands");
                debugImports += countOccurrences(source, "import io.github.zombiesaa.dev.DebugCommands;");
            }
        } catch (final IOException ex) {
            throw new AssertionError("FAIL: cannot walk " + root.toAbsolutePath() + " (" + ex.getMessage() + ")");
        }
        eq(0, extendsDebug, "no production class extends DebugCommands");
        eq(0, debugImports, "no production class imports DebugCommands");
    }

    // ------------------------------------------------- 3. 16 entry points / forwarding

    private static void testDebugEntryPointsForward() {
        final Class<?> gameManager = load("io.github.zombiesaa.game.GameManager");
        final Class<?> service = load("io.github.zombiesaa.runtime.admin.AdminDebugService");
        final Class<?> shim = load("io.github.zombiesaa.dev.DebugCommands");
        final Path root = sourceRoot();
        final String managerSource = readSource(root.resolve("game").resolve("GameManager.java"));
        final String serviceSource = readSource(root.resolve("runtime").resolve("admin").resolve("AdminDebugService.java"));
        final String shimSource = readSource(root.resolve("dev").resolve("DebugCommands.java"));
        final String commandSource = readSource(root.resolve("command").resolve("ZombiesCommand.java"));

        eq(16, DEBUG_ENTRIES.length, "test table lists the 16 public debug entry points");
        eq(16, countOccurrences(serviceSource, "    public void debug"), "AdminDebugService declares 16 public debug methods");
        eq(16, countOccurrences(shimSource, "adminDebugService.debug"), "DebugCommands shim delegates all 16 entry points");

        for (int i = 0; i < DEBUG_ENTRIES.length; i++) {
            final String name = DEBUG_ENTRIES[i];
            final Class<?>[] parameters = DEBUG_SIGNATURES[i];

            final Method onManager;
            final Method onService;
            final Method onShim;
            try {
                onManager = gameManager.getMethod(name, parameters);
                onService = service.getMethod(name, parameters);
                onShim = shim.getMethod(name, parameters);
            } catch (final NoSuchMethodException ex) {
                throw new AssertionError("FAIL: missing debug entry point " + name + signature(parameters) + " (" + ex + ")");
            }
            check(Modifier.isPublic(onManager.getModifiers()) && !Modifier.isStatic(onManager.getModifiers()),
                    "GameManager has public instance entry " + name + signature(parameters));
            eq(gameManager, onManager.getDeclaringClass(), name + " is declared on GameManager (not inherited)");

            check(Modifier.isPublic(onService.getModifiers()) && !Modifier.isStatic(onService.getModifiers()),
                    "AdminDebugService has public instance entry " + name + signature(parameters));
            eq(service, onService.getDeclaringClass(), name + " is declared on AdminDebugService");

            check(Modifier.isPublic(onShim.getModifiers()), "DebugCommands shim still has " + name + signature(parameters));

            // GameManager forwards to the service, not to super / another runtime.
            check(managerSource.contains("        adminDebugService." + name + "("),
                    "GameManager." + name + " forwards to adminDebugService");
            check(!managerSource.contains("super." + name + "("),
                    "GameManager." + name + " does not call super." + name);

            // ZombiesCommand still calls the same public GameManager entry.
            eq(1, countOccurrences(commandSource, "gameManager." + name + "("),
                    "ZombiesCommand still calls gameManager." + name + " exactly once");
        }
        eq(16, countOccurrences(commandSource, "gameManager.debug"),
                "ZombiesCommand has exactly the 16 original debug call sites");

        // The shim has no inherited DebugCommands behaviour of its own beyond delegation.
        final int shimLines = shimSource.split("\n").length;
        check(shimLines < 160, "DebugCommands shim is thin (" + shimLines + " lines; was 821)");
        check(!shimSource.contains("private static void i18nSend"), "DebugCommands shim contains no old helper bodies");
        check(!shimSource.contains("gp.addGold(amount);") && !shimSource.contains("i18nSend("),
                "DebugCommands shim contains no old debug body / i18n helper calls (delegates only)");
        check(!shimSource.contains("extends ") && !shimSource.contains("implements "),
                "DebugCommands shim has no extends/implements clause at all");
        check(shimSource.contains("public final class DebugCommands {"), "DebugCommands shim declaration");
    }

    private static String signature(final Class<?>[] parameters) {
        final List<String> names = new ArrayList<>();
        for (final Class<?> parameter : parameters) {
            names.add(parameter.getSimpleName());
        }
        return "(" + String.join(", ", names) + ")";
    }

    // ------------------------------------------------- 4. pure helpers / i18n

    private static void testPureHelpersAndI18n() {
        // formatDamage was inherited from RuntimeSupport; same pure rule.
        eq("10", AdminDebugService.formatDamage(10.0), "formatDamage whole number -> integer text");
        eq("12.5", AdminDebugService.formatDamage(12.5), "formatDamage fractional -> one decimal");
        eq("10", AdminDebugService.formatDamage(10.00001), "formatDamage near-integer tolerance kept");
        eq("0", AdminDebugService.formatDamage(0.0), "formatDamage zero");

        // formatLoc kept the ROOT-locale %.2f/%.2f/%.2f shape.
        eq("1.23/5.00/-2.35", AdminDebugService.formatLoc(new Location(null, 1.234, 5.0, -2.345)),
                "formatLoc formats x/y/z with two decimals and ROOT locale");
        eq("0.00/0.00/0.00", AdminDebugService.formatLoc(new Location(null, 0, 0, 0)),
                "formatLoc zero location");

        // perkLabel kept its bilingual tier suffix.
        eq("Speed", AdminDebugService.perkLabel(PerkType.SPEED, 1, "en"),
                "perkLabel non-tiered EN -> display name only");
        eq("速度", AdminDebugService.perkLabel(PerkType.SPEED, 1, "zh"),
                "perkLabel non-tiered ZH -> localized name only");
        eq("Extra Health Tier 3", AdminDebugService.perkLabel(PerkType.EXTRA_HEALTH, 3, "en"),
                "perkLabel tiered EN -> '<name> Tier N'");
        eq("额外生命 第 3 阶", AdminDebugService.perkLabel(PerkType.EXTRA_HEALTH, 3, "zh"),
                "perkLabel tiered ZH -> '<name> 第 N 阶'");
        eq("额外生命 第 3 阶", AdminDebugService.perkLabel(PerkType.EXTRA_HEALTH, 3, "zh_CN"),
                "perkLabel accepts full Chinese locale tags");
        eq("Ultimate Tier 2", AdminDebugService.perkLabel(PerkType.ULTIMATE, 2, "en"),
                "perkLabel ULTIMATE is tiered too");

        // i18n helper methods still exist (moved private helpers, not deleted).
        final Class<?> service = load("io.github.zombiesaa.runtime.admin.AdminDebugService");
        try {
            service.getDeclaredMethod("i18nSend", CommandSender.class, NamedTextColor.class, String.class, String.class);
            service.getDeclaredMethod("i18nSendf", CommandSender.class, NamedTextColor.class, String.class, String.class, Object[].class);
            service.getDeclaredMethod("i18nFeedback", Player.class, NamedTextColor.class, String.class, String.class);
            service.getDeclaredMethod("i18nFeedbackf", Player.class, NamedTextColor.class, String.class, String.class, Object[].class);
            service.getDeclaredMethod("debugTarget", CommandSender.class, String.class);
        } catch (final NoSuchMethodException ex) {
            throw new AssertionError("FAIL: an i18n/debugTarget helper is missing from AdminDebugService: " + ex);
        }
        passed += 5;

        final Path root = sourceRoot();
        final String serviceSource = readSource(root.resolve("runtime").resolve("admin").resolve("AdminDebugService.java"));
        // The bilingual user-facing text is moved verbatim (spot checks on distinct paths).
        check(serviceSource.contains("\"No RUNNING game to add gold to.\", \"当前没有进行中的对局，无法添加金币。\""),
                "debugGold bilingual text moved verbatim");
        check(serviceSource.contains("\"No RUNNING game to change the round in.\",")
                        && serviceSource.contains("\"当前没有进行中的对局，无法更改回合。\""),
                "debugSetRound bilingual text moved verbatim");
        check(serviceSource.contains("\"Admin test kill triggered for {0} zombie(s), credited to {1}.\""),
                "debugKillZombies bilingual text moved verbatim");
        check(serviceSource.contains("TextLang.fmt(LocalizedText.lang(target), en, zh, args)"),
                "i18nFeedbackf still formats through TextLang.fmt");
    }

    // ------------------------------------------------- 5. arch guard expectations

    private static void testArchGuardExpectations() {
        final Path root = sourceRoot();
        int productionManagers = 0;
        int productionM4 = 0;
        try (Stream<Path> files = Files.walk(root)) {
            for (final Path file : files.filter(path -> path.toString().endsWith(".java")).toList()) {
                final String source = readSource(file);
                productionManagers += countOccurrences(source, "new GameManager(");
                productionM4 += countOccurrences(source, "new M4Runtime(");
            }
        } catch (final IOException ex) {
            throw new AssertionError("FAIL: cannot walk " + root.toAbsolutePath() + " (" + ex.getMessage() + ")");
        }
        eq(1, productionManagers, "still exactly one `new GameManager(` call site in production");
        eq(1, productionM4, "still exactly one `new M4Runtime(` call site in production");

        // No new mutable static state / singleton was introduced in the new package.
        final String hostSource = readSource(root.resolve("runtime").resolve("admin").resolve("AdminDebugHost.java"));
        final String serviceSource = readSource(root.resolve("runtime").resolve("admin").resolve("AdminDebugService.java"));
        for (final String source : new String[]{hostSource, serviceSource}) {
            check(!source.contains(" INSTANCE") && !source.contains("static final Map") && !source.contains("static final Set")
                            && !source.contains("static final List"),
                    "new runtime.admin source has no static mutable collection/singleton");
        }
    }

    // -------------------------------------------------------------------- main

    public static void main(final String[] args) {
        testInheritanceChain();
        testServiceHoldsNoState();
        testDebugEntryPointsForward();
        testPureHelpersAndI18n();
        testArchGuardExpectations();
        System.out.println("ADMIN_DEBUG_SERVICE_SELFTEST_PASS=" + passed);
    }
}
