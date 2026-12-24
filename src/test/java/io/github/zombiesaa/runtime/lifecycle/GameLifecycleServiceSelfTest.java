package io.github.zombiesaa.runtime.lifecycle;

import io.github.zombiesaa.game.GameManager;
import io.github.zombiesaa.game.RuntimeSupport;
import io.github.zombiesaa.runtime.GameContext;

import java.io.IOException;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.lang.reflect.Modifier;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Arrays;
import java.util.List;
import java.util.stream.Stream;

/**
 * Pure-logic / reflection guard for the R4-06 lifecycle extraction and the
 * R4-07 composition cut. No Bukkit server is started and no GameManager is
 * constructed: the test inspects the compiled shape and source wiring.
 */
public final class GameLifecycleServiceSelfTest {

    private static int passed;

    private static void check(final boolean condition, final String label) {
        if (!condition) {
            throw new AssertionError("FAIL: " + label);
        }
        passed++;
    }

    private static void eq(final Object expected, final Object actual, final String label) {
        if (expected == null ? actual != null : !expected.equals(actual)) {
            throw new AssertionError("FAIL: " + label + " (expected=" + expected + ", actual=" + actual + ")");
        }
        passed++;
    }

    private static String read(final Path path) {
        try {
            return Files.readString(path, StandardCharsets.UTF_8);
        } catch (final IOException ex) {
            throw new AssertionError("FAIL: cannot read " + path + " (" + ex.getMessage() + ")", ex);
        }
    }

    private static int count(final String text, final String needle) {
        int n = 0;
        int at = 0;
        while ((at = text.indexOf(needle, at)) >= 0) {
            n++;
            at += needle.length();
        }
        return n;
    }

    private static Field field(final Class<?> type, final String name) {
        try {
            return type.getDeclaredField(name);
        } catch (final NoSuchFieldException ex) {
            throw new AssertionError("FAIL: missing field " + type.getName() + "." + name);
        }
    }

    private static boolean hasField(final Class<?> type, final String name) {
        try {
            type.getDeclaredField(name);
            return true;
        } catch (final NoSuchFieldException ex) {
            return false;
        }
    }

    private static Method method(final Class<?> type, final String name, final Class<?>... params) {
        try {
            return type.getDeclaredMethod(name, params);
        } catch (final NoSuchMethodException ex) {
            throw new AssertionError("FAIL: missing method " + type.getName() + "." + name + Arrays.toString(params));
        }
    }

    private static void testShapeAndComposition() throws Exception {
        final Class<?> gm = Class.forName("io.github.zombiesaa.game.GameManager");
        final Class<?> rs = Class.forName("io.github.zombiesaa.game.RuntimeSupport");
        final Class<?> lifecycle = Class.forName("io.github.zombiesaa.runtime.lifecycle.GameLifecycleService");
        final Class<?> state = Class.forName("io.github.zombiesaa.runtime.lifecycle.GameLifecycleState");

        // R4-07: GameManager extends Object; RuntimeSupport is a plain composed object.
        eq(Object.class, gm.getSuperclass(), "GameManager extends Object (no runtime superclass)");
        check(Modifier.isFinal(gm.getModifiers()), "GameManager is final");
        check(GameContext.class.isAssignableFrom(gm), "GameManager still implements the GameContext read port directly");
        check(Modifier.isFinal(rs.getModifiers()), "RuntimeSupport is a final plain composition class");
        eq(Object.class, rs.getSuperclass(), "RuntimeSupport extends Object");
        check(!rs.isAssignableFrom(gm), "GameManager is not a RuntimeSupport subclass");
        check(GameContext.class.isAssignableFrom(rs), "RuntimeSupport implements GameContext");
        check(state.isAssignableFrom(rs), "RuntimeSupport implements the mutable GameLifecycleState port");
        check(state.isInterface(), "GameLifecycleState is an interface port");
        check(GameContext.class.isAssignableFrom(state), "GameLifecycleState extends GameContext");

        final Field supportField = field(gm, "support");
        eq(rs, supportField.getType(), "GameManager.support has type RuntimeSupport");
        check(Modifier.isFinal(supportField.getModifiers()), "GameManager.support is final");
        check(!Modifier.isStatic(supportField.getModifiers()), "GameManager.support is an instance field");
        final Field lifecycleField = field(gm, "lifecycleService");
        eq(lifecycle, lifecycleField.getType(), "GameManager.lifecycleService has type GameLifecycleService");
        check(Modifier.isFinal(lifecycleField.getModifiers()), "GameManager.lifecycleService is final");

        // R4-06: the lifecycle service is a standalone final service with narrow ports.
        eq(Object.class, lifecycle.getSuperclass(), "GameLifecycleService extends Object");
        check(Modifier.isFinal(lifecycle.getModifiers()), "GameLifecycleService is final");
        eq(gm, field(lifecycle, "host").getType(), "GameLifecycleService.host has type GameManager");
        eq(state, field(lifecycle, "state").getType(), "GameLifecycleService.state has type GameLifecycleState");
        check(Modifier.isFinal(field(lifecycle, "host").getModifiers())
                        && Modifier.isFinal(field(lifecycle, "state").getModifiers()),
                "GameLifecycleService host/state ports are final");
        check(!hasField(lifecycle, "session") && !hasField(lifecycle, "maps") && !hasField(lifecycle, "zombies"),
                "GameLifecycleService owns no duplicate session/map/zombie state containers");
        check(hasField(rs, "session") && hasField(rs, "snapshots")
                        && hasField(rs, "countdownTask") && hasField(rs, "windowRuntimes"),
                "RuntimeSupport remains the single owner of the shared session/timer collections");
        final Class<?> lifecycleState = Class.forName("io.github.zombiesaa.runtime.state.LifecycleState");
        eq(lifecycleState, field(rs, "lifecycleState").getType(),
                "RuntimeSupport owns the one P3 LifecycleState holder for countdown/cleaning/transition timestamps");
        check(!hasField(rs, "countdownLeft") && !hasField(rs, "cleaningUp") && !hasField(rs, "roundStartedAtMillis"),
                "the primitive lifecycle counters/flags were migrated into LifecycleState (no duplicate fields)");
        check(hasField(lifecycleState, "countdownLeft") && hasField(lifecycleState, "cleaningUp")
                        && hasField(lifecycleState, "roundStartedAtMillis"),
                "LifecycleState holds the live countdown/cleaning/round timestamps");
    }

    private static void testFacadeDelegates() throws Exception {
        final Class<?> gm = Class.forName("io.github.zombiesaa.game.GameManager");
        final Class<?> lifecycle = Class.forName("io.github.zombiesaa.runtime.lifecycle.GameLifecycleService");
        final Class<?> sender = Class.forName("org.bukkit.command.CommandSender");
        final Class<?> player = Class.forName("org.bukkit.entity.Player");
        final Class<?> difficulty = Class.forName("io.github.zombiesaa.core.session.GameDifficulty");

        final Object[][] methods = {
                {"startGame", new Class<?>[]{sender, String.class, List.class}},
                {"stopGame", new Class<?>[]{sender}},
                {"shutdown", new Class<?>[0]},
                {"cleanupSession", new Class<?>[]{String.class}},
                {"abortSetup", new Class<?>[0]},
                {"sendStatus", new Class<?>[]{sender}},
                {"statusLines", new Class<?>[0]},
                {"forceStart", new Class<?>[]{sender}},
                {"rejoin", new Class<?>[]{sender}},
                {"forceJoin", new Class<?>[]{sender, String.class}},
                {"skipRound", new Class<?>[]{sender, Integer.class}},
                {"applySessionWorldDifficulty", new Class<?>[0]},
                {"canChooseDifficulty", new Class<?>[]{player, difficulty}},
                {"toggleGuideHidden", new Class<?>[]{player}},
                {"settingsMenu", new Class<?>[0]},
                {"loadoutProtection", new Class<?>[0]},
                {"practiceDummies", new Class<?>[0]},
                {"difficultyLeaderId", new Class<?>[0]},
                {"initialPartySize", new Class<?>[0]},
        };
        for (final Object[] entry : methods) {
            final String name = (String) entry[0];
            final Class<?>[] params = (Class<?>[]) entry[1];
            final Method gmMethod = method(gm, name, params);
            final Method svcMethod = method(lifecycle, name, params);
            check(Modifier.isPublic(gmMethod.getModifiers()), "GameManager." + name + " stays public facade API");
            check(Modifier.isPublic(svcMethod.getModifiers()), "GameLifecycleService." + name + " is public");
            eq(gmMethod.getReturnType(), svcMethod.getReturnType(), "GameManager." + name + " return type matches service");
        }

        final Path root = Path.of("plugin", "src", "main", "java", "io", "github", "zombiesaa");
        final String gmSource = read(root.resolve("game").resolve("GameManager.java"));
        final String svcSource = read(root.resolve("runtime").resolve("lifecycle").resolve("GameLifecycleService.java"));
        final String joinSource = read(root.resolve("runtime").resolve("lifecycle").resolve("GameJoinService.java"));
        final String roundSource = read(root.resolve("runtime").resolve("lifecycle").resolve("GameRoundService.java"));
        final String sessionSource = read(root.resolve("runtime").resolve("lifecycle").resolve("GameSessionService.java"));
        check(gmSource.contains("public final class GameManager implements GameContext, AdminDebugHost, HudHost, MapHost, WeaponHost {"),
                "GameManager declaration is Object-rooted with the existing host ports");
        check(!gmSource.contains("extends RuntimeSupport"), "GameManager no longer extends RuntimeSupport");
        check(gmSource.contains("private final RuntimeSupport support;"), "GameManager composes RuntimeSupport");
        check(gmSource.contains("private final GameLifecycleService lifecycleService;"), "GameManager composes GameLifecycleService");
        check(gmSource.contains("this.support = new RuntimeSupport(plugin, worldManager, this);"),
                "GameManager creates the single RuntimeSupport composition object");
        check(gmSource.contains("this.lifecycleService = new GameLifecycleService(this, support);"),
                "GameManager creates the single GameLifecycleService with host + state");
        eq(1, count(gmSource, "new RuntimeSupport("), "exactly one RuntimeSupport construction in GameManager");
        eq(1, count(gmSource, "new GameLifecycleService("), "exactly one GameLifecycleService construction in GameManager");

        for (final String delegate : new String[]{
                "return lifecycleService.startGame(sender, rawKey, requested);",
                "lifecycleService.stopGame(sender);",
                "lifecycleService.shutdown();",
                "lifecycleService.cleanupSession(reason);",
                "lifecycleService.abortSetup();",
                "return lifecycleService.statusLines();",
                "return lifecycleService.forceStart(sender);",
                "return lifecycleService.rejoin(sender);",
                "return lifecycleService.forceJoin(sender, rawTarget);",
                "lifecycleService.skipRound(sender, targetRound);",
                "return lifecycleService.settingsMenu();",
                "return lifecycleService.loadoutProtection();",
                "return lifecycleService.practiceDummies();",
                "return lifecycleService.difficultyLeaderId();",
                "return lifecycleService.initialPartySize();"}) {
            check(gmSource.contains(delegate), "GameManager facade delegates: " + delegate);
        }
        check(svcSource.contains("public boolean startGame(") && svcSource.contains("public void stopGame(")
                        && svcSource.contains("public void shutdown()") && svcSource.contains("public boolean forceJoin("),
                "GameLifecycleService declares the moved lifecycle entry points");
        check(svcSource.contains("return sessionService.startGame(sender, rawKey, requested);")
                        && svcSource.contains("return rounds.forceStart(sender);")
                        && svcSource.contains("return joins.rejoin(sender);")
                        && svcSource.contains("sessionService.cleanupSession(reason);"),
                "GameLifecycleService delegates start/stop/round/rejoin through its three collaborators");
        check(roundSource.contains("void beginCountdown()") && sessionSource.contains("private void readTimingConfig()")
                        && roundSource.contains("private void tickSession()") && joinSource.contains("public void saveRejoinState("),
                "countdown/timing/tick/rejoin logic lives in GameRoundService/GameSessionService/GameJoinService");
        check(!gmSource.contains("private void beginCountdown()") && !gmSource.contains("private void tickSession()")
                        && !gmSource.contains("private void readTimingConfig()"),
                "GameManager no longer keeps the moved lifecycle implementations");
    }

    private static void testServiceStateAndSource() {
        final Path root = Path.of("plugin", "src", "main", "java", "io", "github", "zombiesaa");
        final String svcSource = read(root.resolve("runtime").resolve("lifecycle").resolve("GameLifecycleService.java"));
        final String joinSource = read(root.resolve("runtime").resolve("lifecycle").resolve("GameJoinService.java"));
        final String roundSource = read(root.resolve("runtime").resolve("lifecycle").resolve("GameRoundService.java"));
        final String sessionSource = read(root.resolve("runtime").resolve("lifecycle").resolve("GameSessionService.java"));
        final String allLifecycleSources = svcSource + "\n" + joinSource + "\n" + roundSource + "\n" + sessionSource;
        final String gmSource = read(root.resolve("game").resolve("GameManager.java"));
        final String rsSource = read(root.resolve("game").resolve("RuntimeSupport.java"));

        // Lifecycle-only ownership moved out of GameManager; P5 distributes it
        // across the facade and its three focused collaborators (single owner each).
        for (final String field : new String[]{
                "private final GameSettingsMenu settingsMenu;",
                "private final LoadoutProtectionListener loadoutProtection;",
                "private final PracticeDummyManager practiceDummies;"}) {
            check(svcSource.contains(field), "GameLifecycleService owns lifecycle resource: " + field);
        }
        for (final String field : new String[]{
                "private final Map<UUID, BukkitTask> lobbyReturnTasks = new HashMap<>();",
                "private final Set<UUID> hiddenGuides = new HashSet<>();",
                "private UUID difficultyLeaderId;",
                "private int initialPartySize = 1;",
                "private final Map<UUID, RejoinState> rejoinInventories = new LinkedHashMap<>();"}) {
            check(joinSource.contains(field), "GameJoinService owns lifecycle-only state: " + field);
        }
        check(sessionSource.contains("private Difficulty worldDifficultyBeforeSession;"),
                "GameSessionService owns the pre-session world difficulty");
        for (final String field : new String[]{
                "private int introQuoteIndex;",
                "private BukkitTask ghastVolleyTask;",
                "private BukkitTask heavyChaserTask;"}) {
            check(roundSource.contains(field), "GameRoundService owns lifecycle-only state: " + field);
        }
        check(joinSource.contains("private record RejoinState("), "RejoinState moved to GameJoinService");
        check(!gmSource.contains("private final GameSettingsMenu settingsMenu;")
                        && !gmSource.contains("private final Map<UUID, RejoinState> rejoinInventories")
                        && !gmSource.contains("private int introQuoteIndex;")
                        && !gmSource.contains("private BukkitTask ghastVolleyTask;"),
                "GameManager no longer declares the lifecycle-only fields (single owner)");

        // The service uses only its host/state ports; it never builds a runtime or reaches into RuntimeSupport fields.
        check(!allLifecycleSources.contains("support."), "lifecycle services do not bypass the state port via support.*");
        check(allLifecycleSources.contains("state.setSession(") && allLifecycleSources.contains("state.session()")
                        && allLifecycleSources.contains("state.liveWindowRuntimes()") && allLifecycleSources.contains("state.setCountdownLeft(")
                        && allLifecycleSources.contains("state.setHudTask(") && allLifecycleSources.contains("state.setActiveMap("),
                "lifecycle services read/write shared state through GameLifecycleState");
        check(allLifecycleSources.contains("host.currentMapRules()") && allLifecycleSources.contains("host.preparePlayer(")
                        && allLifecycleSources.contains("host.broadcast(") && allLifecycleSources.contains("host.spawnRound(")
                        && allLifecycleSources.contains("host.performSessionCleanup(") && allLifecycleSources.contains("host.updateHud()"),
                "lifecycle services call the facade/host callbacks for remaining domains");
        check(!allLifecycleSources.contains("new GameManager(") && !allLifecycleSources.contains("new M4Runtime(")
                        && !allLifecycleSources.contains("new RuntimeSupport(") && !allLifecycleSources.contains("new GameLifecycleService("),
                "lifecycle services construct no manager/runtime/service");
        check(!allLifecycleSources.contains("extends ") && !allLifecycleSources.contains("implements "),
                "lifecycle services have no extends/implements clause");

        // RuntimeSupport carries the single state port implementations.
        for (final String method : new String[]{
                "public void setSession(", "public void setActiveMap(", "public void setActiveWorld(",
                "public void setActiveSpawn(", "public Map<UUID, PlayerSnapshot> snapshots()",
                "public Map<UUID, PlayerHud> huds()", "public Map<String, WindowRuntime> liveWindowRuntimes()",
                "public int countdownLeft()", "public void setCountdownLeft(", "public BukkitTask countdownTask()",
                "public void setCountdownTask(", "public BukkitTask roundTask()", "public void setRoundTask(",
                "public boolean hasPendingWaves()", "public void resetWaveState()"}) {
            check(rsSource.contains(method), "RuntimeSupport implements state port method: " + method);
        }
        check(rsSource.contains("public final class RuntimeSupport implements GameContext, GameLifecycleState {"),
                "RuntimeSupport declaration: plain final class implementing GameContext + GameLifecycleState");

        // Sizes: P5/R5-04 splits the lifecycle service into a facade + 3
        // collaborators, each below 800 lines; GameManager is now below 2000.
        final int svcLines = svcSource.split("\n").length;
        final int joinLines = joinSource.split("\n").length;
        final int roundLines = roundSource.split("\n").length;
        final int sessionLines = sessionSource.split("\n").length;
        final int rsLines = rsSource.split("\n").length;
        final int gmLines = gmSource.split("\n").length;
        check(svcLines < 800, "GameLifecycleService facade stays below 800 lines (" + svcLines + ")");
        check(joinLines < 800, "GameJoinService stays below 800 lines (" + joinLines + ")");
        check(roundLines < 800, "GameRoundService stays below 800 lines (" + roundLines + ")");
        check(sessionLines < 800, "GameSessionService stays below 800 lines (" + sessionLines + ")");
        check(rsLines < 2000, "RuntimeSupport stays below 2000 lines (" + rsLines + ")");
        check(gmLines < 2000, "GameManager facade is below 2000 lines (" + gmLines + ")");

        // Production-wide: no class extends RuntimeSupport / GameRuntimeBase any more.
        int extendsRuntimeSupport = 0;
        int extendsOldBase = 0;
        try (Stream<Path> files = Files.walk(root)) {
            for (final Path file : files.filter(p -> p.toString().endsWith(".java")).toList()) {
                final String source = read(file);
                extendsRuntimeSupport += count(source, "extends RuntimeSupport");
                extendsOldBase += count(source, "extends GameRuntimeBase");
            }
        } catch (final IOException ex) {
            throw new AssertionError("FAIL: cannot walk " + root.toAbsolutePath() + " (" + ex.getMessage() + ")", ex);
        }
        eq(0, extendsRuntimeSupport, "no production class extends RuntimeSupport");
        eq(0, extendsOldBase, "no production class references the removed GameRuntimeBase superclass");
        check(!Files.exists(root.resolve("game").resolve("GameRuntimeBase.java")),
                "GameRuntimeBase.java no longer exists; RuntimeSupport.java is the single composition class");
    }

    public static void main(final String[] args) throws Exception {
        testShapeAndComposition();
        testFacadeDelegates();
        testServiceStateAndSource();
        System.out.println("GAME_LIFECYCLE_SELFTEST_PASS=" + passed);
    }
}
