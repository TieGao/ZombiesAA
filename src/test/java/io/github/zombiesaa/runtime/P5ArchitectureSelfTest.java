package io.github.zombiesaa.runtime;

import java.io.IOException;
import java.lang.reflect.Field;
import java.lang.reflect.Modifier;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import java.util.stream.Stream;

/**
 * P5 (R5-01..R5-04 + R5-05 facade slimming) architecture self-test.
 *
 * <p>No server is started. It locks the M4 outcomes: every production class is
 * below 2000 physical lines, the GameManager facade is below 2000 lines, the
 * HUD collaborators are each below 500 lines and the lifecycle collaborators
 * are each below 800 lines. It also checks the responsibility boundaries of
 * the new services so later edits cannot silently move the old implementations
 * back into the facades.</p>
 */
public final class P5ArchitectureSelfTest {

    private static int passed = 0;
    private static final Path ROOT = Path.of("plugin", "src", "main", "java", "io", "github", "zombiesaa");
    private static final Path HUD = ROOT.resolve("runtime").resolve("hud");
    private static final Path LIFE = ROOT.resolve("runtime").resolve("lifecycle");

    private P5ArchitectureSelfTest() {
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

    private static int lines(final Path path) {
        return read(path).split("\n").length;
    }

    private static int count(final String haystack, final String needle) {
        int n = 0;
        for (int at = haystack.indexOf(needle); at >= 0; at = haystack.indexOf(needle, at + needle.length())) {
            n++;
        }
        return n;
    }

    private static Class<?> load(final String fqn) {
        try {
            return Class.forName(fqn, false, P5ArchitectureSelfTest.class.getClassLoader());
        } catch (final ClassNotFoundException ex) {
            throw new AssertionError("FAIL: missing class " + fqn);
        }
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

    private static List<Path> javaFiles(final Path dir) {
        try (Stream<Path> files = Files.walk(dir)) {
            return files.filter(p -> p.toString().endsWith(".java")).sorted().toList();
        } catch (final IOException ex) {
            throw new AssertionError("FAIL: cannot walk " + dir + " (" + ex.getMessage() + ")");
        }
    }

    // ------------------------------------------------------------ 1. global budget

    private static void testGlobalLineBudget() {
        final List<String> over = new ArrayList<>();
        int classes = 0;
        for (final Path file : javaFiles(ROOT)) {
            classes++;
            final int n = lines(file);
            if (n > 2000) {
                over.add(ROOT.relativize(file) + "=" + n);
            }
        }
        check(classes >= 240, "P5 production source class count is complete (" + classes + ")");
        eq(List.of(), over, "M4: every production class is <= 2000 physical lines");
        eq(0, count(read(ROOT.resolve("runtime").resolve("GameManager.java")), "public interface "),
                "GameManager no longer carries nested zombie operation ports");
        eq(0, count(read(ROOT.resolve("runtime").resolve("GameManager.java")), "public record WaveContext"),
                "GameManager no longer carries WaveContext");
    }

    // ------------------------------------------------------------ 2. GameManager facade

    private static void testGameManagerFacade() {
        final Path gmPath = ROOT.resolve("runtime").resolve("GameManager.java");
        final String gm = read(gmPath);
        final String combat = read(ROOT.resolve("runtime").resolve("combat").resolve("PlayerCombatService.java"));
        final String diagnostics = read(ROOT.resolve("runtime").resolve("RuntimeDiagnosticsService.java"));
        final String ops = read(ROOT.resolve("runtime").resolve("zombie").resolve("ZombieOperations.java"));

        check(lines(gmPath) < 2000, "R5-05: GameManager facade is below 2000 lines (" + lines(gmPath) + ")");
        check(lines(gmPath) > 1500, "GameManager still holds the real host/facade glue (" + lines(gmPath) + ")");
        check(gm.contains("private final PlayerCombatService combatService;"),
                "GameManager composes PlayerCombatService once");
        check(gm.contains("private final RuntimeDiagnosticsService diagnosticsService;"),
                "GameManager composes RuntimeDiagnosticsService once");
        eq(1, count(gm, "new PlayerCombatService(this)"), "GameManager constructs PlayerCombatService exactly once");
        eq(1, count(gm, "new RuntimeDiagnosticsService(this)"), "GameManager constructs RuntimeDiagnosticsService exactly once");
        for (final String delegate : new String[]{
                "combatService.handleEntityDamageByEntity(event);",
                "combatService.applySessionArmorRules(event);",
                "combatService.handlePlayerDeath(event);",
                "combatService.handlePlayerRespawn(event);",
                "combatService.handlePlayerQuit(player);",
                "combatService.preparePlayer(player, spawn);",
                "combatService.applyInGameLoadout(player);",
                "combatService.applyPreGameLoadout(player, gp);",
                "combatService.restoreAllBrokenWindows();",
                "diagnosticsService.runRuntimeSelfTest(sender);"}) {
            check(gm.contains(delegate), "GameManager facade delegates: " + delegate);
        }
        check(!gm.contains("event.setKeepInventory(true)") && !gm.contains("event.setDroppedExp(0)")
                        && !gm.contains("final double armorBase = CombatRules.playerArmorDamageBase")
                        && !gm.contains("for (int gunSlot = 2; gunSlot <= gunSlotCount; gunSlot++)"),
                "GameManager no longer keeps the moved combat/armor/loadout implementations");
        check(!gm.contains("new M4Runtime(") && !gm.contains("new GameManager("),
                "GameManager constructs no M4Runtime and no second GameManager");
        check(gm.contains("private final RuntimeSupport support;")
                        && gm.contains("private final GameLifecycleService lifecycleService;"),
                "GameManager still composes RuntimeSupport and the lifecycle facade");

        check(lines(ROOT.resolve("runtime").resolve("combat").resolve("PlayerCombatService.java")) < 1000,
                "PlayerCombatService is below 1000 lines");
        check(combat.contains("public final class PlayerCombatService {"),
                "PlayerCombatService is a plain final service");
        check(!combat.contains("extends ") && !combat.contains("implements "),
                "PlayerCombatService has no extends/implements clause");
        eq(new LinkedHashSet<>(Arrays.asList("host")), instanceFieldNames(load("io.github.zombiesaa.runtime.combat.PlayerCombatService")),
                "PlayerCombatService holds only the live GameManager host");
        check(combat.contains("host.session()") && combat.contains("host.m4Runtime()")
                        && combat.contains("host.damageZombieFromSession(") && combat.contains("host.broadcast("),
                "PlayerCombatService reads/writes the single live runtime through host accessors");
        check(!combat.contains("new GameManager(") && !combat.contains("new M4Runtime(")
                        && !combat.contains("new RuntimeSupport("),
                "PlayerCombatService constructs no manager/runtime");

        check(lines(ROOT.resolve("runtime").resolve("RuntimeDiagnosticsService.java")) < 200,
                "RuntimeDiagnosticsService is a small diagnostic helper");
        check(diagnostics.contains("public final class RuntimeDiagnosticsService {")
                        && diagnostics.contains("host.plugin().getLogger()")
                        && !diagnostics.contains("new GameManager("),
                "RuntimeDiagnosticsService reads the facade and constructs no manager");

        check(ops.contains("public final class ZombieOperations {"), "ZombieOperations is the port holder");
        eq(10, count(ops, "    public interface "), "ZombieOperations declares exactly 10 operation interfaces");
        eq(1, count(ops, "public record WaveContext("), "ZombieOperations declares WaveContext once");
        check(ops.contains("private ZombieOperations()"), "ZombieOperations has a private utility constructor");
        check(ops.contains("public interface UfoOperations") && ops.contains("public interface FxOperations"),
                "ZombieOperations keeps the UFO..FX operation contracts");
        check(gm.contains("import io.github.zombiesaa.runtime.zombie.ZombieOperations;"),
                "GameManager imports the extracted zombie operation ports");
    }

    // ------------------------------------------------------------ 3. HUD split

    private static void testHudSplit() {
        final Path servicePath = HUD.resolve("HudService.java");
        final String service = read(servicePath);
        check(lines(servicePath) < 500, "R5-03: HudService facade is below 500 lines (" + lines(servicePath) + ")");
        check(service.contains("public final class HudService {"), "HudService remains the public HUD entry point");
        check(service.contains("private final SidebarService sidebar;")
                        && service.contains("private final BossBarService bossBars;")
                        && service.contains("private final TabNameService tabNames;")
                        && service.contains("private final PlayerStatusHudService playerStatus;"),
                "HudService composes all four focused HUD collaborators");
        eq(new LinkedHashSet<>(Arrays.asList(
                        "host", "sidebar", "bossBars", "tabNames", "playerStatus",
                        "reloadingIndicatorPlayers", "reloadIndicatorSession")),
                instanceFieldNames(load("io.github.zombiesaa.runtime.hud.HudService")),
                "HudService facade keeps only host, collaborators and reload bookkeeping");

        final String[][] collaborators = {
                {"SidebarService", "updateSidebar", "host"},
                {"BossBarService", "tickPowerUpBars", "host,powerUpBars,powerUpBarTask,introBars"},
                {"TabNameService", "updateTabNames", "host,tabNameUsers"},
                {"PlayerStatusHudService", "updateXpBar", "host"},
        };
        for (final String[] entry : collaborators) {
            final Path path = HUD.resolve(entry[0] + ".java");
            final String src = read(path);
            final Class<?> type = load("io.github.zombiesaa.runtime.hud." + entry[0]);
            check(lines(path) < 500, entry[0] + " is below 500 lines (" + lines(path) + ")");
            check(Modifier.isFinal(type.getModifiers()), entry[0] + " is final");
            check(!Modifier.isPublic(type.getModifiers()), entry[0] + " is package-private");
            eq(Object.class, type.getSuperclass(), entry[0] + " extends Object");
            check(!src.contains("extends ") && !src.contains("implements "),
                    entry[0] + " has no extends/implements clause");
            check(src.contains(entry[1] + "("), entry[0] + " owns " + entry[1]);
            final Set<String> expected = new LinkedHashSet<>(Arrays.asList(entry[2].split(",")));
            eq(expected, instanceFieldNames(type), entry[0] + " field ownership");
        }
        final String sidebar = read(HUD.resolve("SidebarService.java"));
        final String bossBars = read(HUD.resolve("BossBarService.java"));
        final String tabNames = read(HUD.resolve("TabNameService.java"));
        final String playerStatus = read(HUD.resolve("PlayerStatusHudService.java"));
        check(sidebar.contains("final List<String> lines = new ArrayList<>();")
                        && sidebar.contains("hud.update(lines);")
                        && sidebar.contains("activeMap.areaNameAt("),
                "SidebarService owns the sidebar lines and writes them to the PlayerHud");
        check(bossBars.contains("powerUpBars") && bossBars.contains("introBars")
                        && bossBars.contains("this::tickPowerUpBars"),
                "BossBarService owns the merged power-up and intro bossbars");
        check(tabNames.contains("tabNameUsers") && tabNames.contains("player.playerListName("),
                "TabNameService owns Tab kill-count names");
        check(playerStatus.contains("HotbarLayout.lastGunSlot(currentMapRules(), hasExtraWeapon)")
                        && playerStatus.contains("WeaponCooldownRules.progress(")
                        && playerStatus.contains("PotionEffectType.SPEED"),
                "PlayerStatusHudService owns XP-bar, perk effects and hotbar placeholders");
        check(!service.contains("private void updatePowerUpBar(") && !service.contains("private void updateIntroBar(")
                        && !service.contains("formatGold(")
                        && !service.contains("HotbarLayout.lastGunSlot(")
                        && !service.contains("HotbarPlaceholders.gunSlot(")
                        && !service.contains("Bukkit.getScheduler().runTaskTimer"),
                "HudService no longer keeps the moved rendering implementations");
    }

    // ------------------------------------------------------------ 4. lifecycle split

    private static void testLifecycleSplit() {
        final Path facadePath = LIFE.resolve("GameLifecycleService.java");
        final String facade = read(facadePath);
        check(lines(facadePath) < 800, "R5-04: GameLifecycleService facade is below 800 lines (" + lines(facadePath) + ")");
        check(facade.contains("public final class GameLifecycleService {"),
                "GameLifecycleService remains the public lifecycle entry point");
        check(facade.contains("private final GameJoinService joins;")
                        && facade.contains("private final GameRoundService rounds;")
                        && facade.contains("private final GameSessionService sessionService;"),
                "GameLifecycleService composes Join/Round/Session collaborators");
        check(facade.contains("this.joins = new GameJoinService(host, state, settingsMenu, this::cleanupSession);")
                        && facade.contains("this.rounds = new GameRoundService(host, state, settingsMenu, practiceDummies,")
                        && facade.contains("this.sessionService = new GameSessionService(host, state, settingsMenu, practiceDummies, joins, rounds);"),
                "GameLifecycleService wires the three collaborators once");

        final String[][] collaborators = {
                {"GameJoinService", "lobbyReturnTasks", "rejoinInventories"},
                {"GameRoundService", "introQuoteIndex", "ghastVolleyTask"},
                {"GameSessionService", "worldDifficultyBeforeSession", "cleanupSession"},
        };
        for (final String[] entry : collaborators) {
            final Path path = LIFE.resolve(entry[0] + ".java");
            final String src = read(path);
            final Class<?> type = load("io.github.zombiesaa.runtime.lifecycle." + entry[0]);
            check(lines(path) < 800, entry[0] + " is below 800 lines (" + lines(path) + ")");
            check(Modifier.isFinal(type.getModifiers()), entry[0] + " is final");
            check(!Modifier.isPublic(type.getModifiers()), entry[0] + " is package-private");
            eq(Object.class, type.getSuperclass(), entry[0] + " extends Object");
            check(!src.contains("extends ") && !src.contains("implements "),
                    entry[0] + " has no extends/implements clause");
            check(src.contains(entry[1]) && src.contains(entry[2]),
                    entry[0] + " owns its focused state/behaviour");
        }
        eq(new LinkedHashSet<>(Arrays.asList("host", "state", "settingsMenu", "cleanupSession",
                        "lobbyReturnTasks", "hiddenGuides", "difficultyLeaderId", "initialPartySize", "rejoinInventories")),
                instanceFieldNames(load("io.github.zombiesaa.runtime.lifecycle.GameJoinService")),
                "GameJoinService owns host/state/resources + lobby/guide/difficulty/rejoin state");
        eq(new LinkedHashSet<>(Arrays.asList("host", "state", "settingsMenu", "practiceDummies",
                        "cancelLobbyReturns", "applyWorldDifficulty", "introQuoteIndex", "ghastVolleyTask", "heavyChaserTask")),
                instanceFieldNames(load("io.github.zombiesaa.runtime.lifecycle.GameRoundService")),
                "GameRoundService owns host/state/resources + round flow and task handles");
        eq(new LinkedHashSet<>(Arrays.asList("host", "state", "settingsMenu", "practiceDummies",
                        "joins", "rounds", "worldDifficultyBeforeSession")),
                instanceFieldNames(load("io.github.zombiesaa.runtime.lifecycle.GameSessionService")),
                "GameSessionService owns host/state/resources + world difficulty + collaborators");

        check(facade.contains("return sessionService.startGame(sender, rawKey, requested);")
                        && facade.contains("return joins.rejoin(sender);")
                        && facade.contains("return rounds.forceStart(sender);")
                        && facade.contains("public List<String> statusLines() {"),
                "GameLifecycleService keeps its public facade delegates and status snapshot");
        check(!facade.contains("state.setSession(") && !facade.contains("state.setActiveMap(")
                        && !facade.contains("host.preparePlayer("),
                "GameLifecycleService facade no longer holds the moved session/join implementations");
        check(read(LIFE.resolve("GameJoinService.java")).contains("private record RejoinState("),
                "RejoinState lives with GameJoinService");
        check(read(LIFE.resolve("GameRoundService.java")).contains("private void tickSession()"),
                "tickSession lives with GameRoundService");
        check(read(LIFE.resolve("GameSessionService.java")).contains("private void readTimingConfig()"),
                "readTimingConfig lives with GameSessionService");
        check(read(LIFE.resolve("GameRoundService.java")).contains("host.startPowerUpBarTask();"),
                "GameRoundService.startHudTask still starts the HUD power-up refresh");
    }

    // ------------------------------------------------------------ 5. R5-01/R5-02 budget

    private static void testZombieAndMapBudgets() {
        final String[] zombies = {
                "ZombieUfoService", "ZombieBossService", "ZombieRangedService", "ZombieCubeService",
                "ZombieSpawnService", "ZombieLifecycleService", "ZombieAiService",
                "ZombieCarrierService", "ZombieCleanupService", "ZombieFxService"};
        for (final String name : zombies) {
            final int n = lines(ROOT.resolve("runtime").resolve("zombie").resolve(name + ".java"));
            check(n < 2000, "R5-01: " + name + " stays below 2000 lines (" + n + ")");
        }
        final String[] maps = {"MapService", "MapInteractionService", "DoorService", "WindowService", "ComponentDisplayService"};
        for (final String name : maps) {
            final int n = lines(ROOT.resolve("runtime").resolve("map").resolve(name + ".java"));
            check(n <= 1000, "R5-02: " + name + " stays at or below 1000 lines (" + n + ")");
        }
        check(lines(ROOT.resolve("runtime").resolve("RuntimeSupport.java")) < 2000,
                "RuntimeSupport remains below 2000 lines");
        check(lines(ROOT.resolve("core").resolve("session").resolve("GameSession.java")) < 2000,
                "GameSession remains below 2000 lines");
    }

    public static void main(final String[] args) {
        testGlobalLineBudget();
        testGameManagerFacade();
        testHudSplit();
        testLifecycleSplit();
        testZombieAndMapBudgets();
        System.out.println("P5_ARCHITECTURE_SELFTEST_PASS=" + passed);
    }
}
