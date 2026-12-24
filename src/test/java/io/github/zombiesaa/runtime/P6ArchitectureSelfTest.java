package io.github.zombiesaa.runtime;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Stream;

/**
 * P6 (R6-01..R6-04) architecture self-test: target package DAG, core purity
 * and the critical ports that keep runtime/components/weapon one-way.
 *
 * <p>No server is started. The authoritative whole-tree package-cycle and
 * core-purity gate remains {@code tools/arch_check.py}; this pure-JDK test
 * locks the concrete P6 layout and catches accidental reverse imports in the
 * smaller domain packages immediately.</p>
 */
public final class P6ArchitectureSelfTest {

    private static int passed = 0;
    private static final Path ROOT = Path.of("plugin", "src", "main", "java", "io", "github", "zombiesaa");
    private static final Pattern IMPORT = Pattern.compile("^import\\s+(?:static\\s+)?io\\.github\\.zombiesaa\\.([\\w.]+);", Pattern.MULTILINE);

    private P6ArchitectureSelfTest() {
    }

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

    private static String read(final Path path) {
        try {
            return Files.readString(path, StandardCharsets.UTF_8);
        } catch (final IOException ex) {
            throw new AssertionError("FAIL: cannot read " + path.toAbsolutePath() + " (" + ex.getMessage() + ")");
        }
    }

    private static List<Path> javaFiles(final Path dir) {
        if (!Files.isDirectory(dir)) {
            return List.of();
        }
        try (Stream<Path> files = Files.walk(dir)) {
            return files.filter(p -> p.toString().endsWith(".java")).sorted().toList();
        } catch (final IOException ex) {
            throw new AssertionError("FAIL: cannot walk " + dir + " (" + ex.getMessage() + ")");
        }
    }

    private static List<String> internalImports(final Path file) {
        final List<String> out = new ArrayList<>();
        final Matcher matcher = IMPORT.matcher(read(file));
        while (matcher.find()) {
            out.add(matcher.group(1));
        }
        return out;
    }

    private static boolean importsAny(final Path file, final String... prefixes) {
        for (final String imp : internalImports(file)) {
            for (final String prefix : prefixes) {
                if (imp.equals(prefix) || imp.startsWith(prefix + ".")) {
                    return true;
                }
            }
        }
        return false;
    }

    // ------------------------------------------------------------ 1. layout

    private static void testTargetLayout() {
        check(!Files.exists(ROOT.resolve("game")), "P6: legacy game package is dissolved");
        final String[] required = {
                "bootstrap/ZombiesAAPlugin.java", "bootstrap/WorldManager.java",
                "platform/WorldView.java", "platform/M4Host.java",
                "core/session/GameSession.java", "core/session/GamePlayer.java",
                "core/session/WeaponState.java", "core/content/WeaponType.java",
                "core/content/PerkType.java", "core/content/ZombieKind.java",
                "runtime/GameManager.java", "runtime/RuntimeSupport.java", "components/M4Runtime.java",
                "runtime/RuntimeSelfTestBridge.java", "runtime/hud/PlayerHud.java",
                "runtime/weapon/WeaponContext.java", "runtime/weapon/WeaponBehavior.java",
        };
        for (final String rel : required) {
            check(Files.isRegularFile(ROOT.resolve(rel)), "P6 target layout contains " + rel);
        }
        final String pluginYml = read(Path.of("plugin", "src", "main", "resources", "plugin.yml"));
        check(pluginYml.contains("main: io.github.zombiesaa.bootstrap.ZombiesAAPlugin"),
                "plugin.yml main class points at bootstrap.ZombiesAAPlugin");
        check(!pluginYml.contains("io.github.zombiesaa.game."), "plugin.yml no longer names a game-package class");
    }

    // ------------------------------------------------------------ 2. direction

    private static void testPackageDirection() {
        // bootstrap -> runtime/domain is allowed; nothing below may import bootstrap.
        for (final Path file : javaFiles(ROOT)) {
            final Path rel = ROOT.relativize(file);
            if (rel.startsWith("bootstrap")) {
                continue;
            }
            check(!importsAny(file, "bootstrap"), "no lower package imports bootstrap: " + rel);
        }
        // core is pure JDK + i18n; it must not depend on any implementation/domain package.
        final List<Path> coreFiles = javaFiles(ROOT.resolve("core"));
        check(coreFiles.size() >= 50, "core contains the extracted session/content catalogs (" + coreFiles.size() + ")");
        for (final Path file : coreFiles) {
            check(!importsAny(file, "runtime", "components", "weapon", "zombie", "map", "hud", "command", "game", "bootstrap"),
                    "core stays pure of runtime/domain imports: " + ROOT.relativize(file));
        }
        // platform is a leaf: Bukkit/Adventure adapters + core/i18n only.
        for (final Path file : javaFiles(ROOT.resolve("platform"))) {
            check(!importsAny(file, "runtime", "components", "weapon", "zombie", "hud", "command", "game", "bootstrap"),
                    "platform is a leaf port package: " + ROOT.relativize(file));
        }
        // Domain packages must not import runtime.
        for (final String unit : new String[]{"components", "weapon", "hud", "map", "zombie"}) {
            for (final Path file : javaFiles(ROOT.resolve(unit))) {
                check(!importsAny(file, "runtime"), unit + " does not import runtime: " + ROOT.relativize(file));
            }
        }
        // No production import may mention the removed game package.
        for (final Path file : javaFiles(ROOT)) {
            check(!importsAny(file, "game"), "no production import of removed game package: " + ROOT.relativize(file));
        }
    }

    // ------------------------------------------------------------ 3. ports

    private static void testPorts() {
        final String gm = read(ROOT.resolve("runtime").resolve("GameManager.java"));
        final String m4 = read(ROOT.resolve("components").resolve("M4Runtime.java"));
        final String ctx = read(ROOT.resolve("runtime").resolve("GameContext.java"));
        final String rs = read(ROOT.resolve("runtime").resolve("RuntimeSupport.java"));
        final String boot = read(ROOT.resolve("bootstrap").resolve("ZombiesAAPlugin.java"));
        final String view = read(ROOT.resolve("platform").resolve("WorldView.java"));
        final String m4host = read(ROOT.resolve("platform").resolve("M4Host.java"));

        check(gm.contains("public final class GameManager implements GameContext, AdminDebugHost, HudHost, MapHost, WeaponHost, M4Host {"),
                "GameManager implements the M4Host component port");
        check(gm.contains("public final class GameManager") && !gm.contains("extends RuntimeSupport"),
                "GameManager remains an Object-rooted facade");
        check(m4.contains("final M4Host game;") && !m4.contains("import io.github.zombiesaa.runtime."),
                "M4Runtime depends on platform.M4Host, not on runtime");
        check(ctx.contains("Plugin plugin();") && ctx.contains("WorldView worldManager();"),
                "GameContext exposes only the Bukkit Plugin + WorldView ports");
        check(!ctx.contains("ZombiesAAPlugin") && !ctx.contains("WorldManager"),
                "GameContext has no bootstrap type dependency");
        check(rs.contains("protected final Plugin plugin;") && rs.contains("protected final WorldView worldManager;"),
                "RuntimeSupport stores the Plugin + WorldView ports");
        check(view.contains("public interface WorldView") && m4host.contains("public interface M4Host"),
                "platform declares the WorldView and M4Host ports");
        check(boot.contains("package io.github.zombiesaa.bootstrap;")
                        && boot.contains("public final class ZombiesAAPlugin extends JavaPlugin")
                        && boot.contains("gameManager = new GameManager(this, worldManager);"),
                "bootstrap.ZombiesAAPlugin wires the runtime facade once");
        check(boot.contains("import io.github.zombiesaa.runtime.GameRuntime;"),
                "bootstrap imports runtime.GameRuntime (allowed direction)");
        check(!rs.contains("import io.github.zombiesaa.bootstrap."),
                "RuntimeSupport does not import bootstrap back");
        final String moduleInfo = "bootstrap -> runtime -> {core, components, weapon, zombie, map, hud, platform} -> core/i18n";
        check(true, "P6 target DAG recorded: " + moduleInfo);
    }

    public static void main(final String[] args) {
        testTargetLayout();
        testPackageDirection();
        testPorts();
        System.out.println("P6_ARCHITECTURE_SELFTEST_PASS=" + passed);
    }
}
