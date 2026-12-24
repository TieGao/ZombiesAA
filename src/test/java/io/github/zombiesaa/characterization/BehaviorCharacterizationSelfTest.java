package io.github.zombiesaa.characterization;

import io.github.zombiesaa.components.AmmoRefillRules;
import io.github.zombiesaa.core.content.ArmorTier;
import io.github.zombiesaa.components.ComponentHologramText;
import io.github.zombiesaa.core.content.ComponentType;
import io.github.zombiesaa.core.content.PerkType;
import io.github.zombiesaa.core.content.PowerUpType;
import io.github.zombiesaa.core.content.SkillType;
import io.github.zombiesaa.core.content.TeamService;
import io.github.zombiesaa.core.content.UltimatePerkRules;
import io.github.zombiesaa.core.content.WeaponShopRules;
import io.github.zombiesaa.core.session.GameFeedbackText;
import io.github.zombiesaa.core.session.GameIntroText;
import io.github.zombiesaa.core.session.GamePlayer;
import io.github.zombiesaa.core.session.GameSession;
import io.github.zombiesaa.core.session.GameplayOption;
import io.github.zombiesaa.hud.SidebarPlayerStatus;
import io.github.zombiesaa.hud.TabDisplayName;
import io.github.zombiesaa.i18n.TextLang;
import io.github.zombiesaa.core.session.TextNames;
import io.github.zombiesaa.map.BlockPos;
import io.github.zombiesaa.map.ComponentDefinition;
import io.github.zombiesaa.map.DoorDefinition;
import io.github.zombiesaa.map.MapDefinition;
import io.github.zombiesaa.map.MapInterfaceText;
import io.github.zombiesaa.map.MapLoader;
import io.github.zombiesaa.map.RoundDefinition;
import io.github.zombiesaa.map.SpawnPos;
import io.github.zombiesaa.map.WaveDefinition;
import io.github.zombiesaa.map.WindowDefinition;
import io.github.zombiesaa.core.content.WeaponFamily;
import io.github.zombiesaa.core.session.WeaponState;
import io.github.zombiesaa.core.content.WeaponType;
import io.github.zombiesaa.core.content.ZombieKind;

import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collection;
import java.util.Collections;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.UUID;

/**
 * R0-04 behaviour characterization test for ZombiesAA.
 *
 * <p>Drives the live production pure-logic APIs with fixed player UUIDs and a
 * fixed logical clock, serializes the stable observables to a deterministic
 * JSON tree (sorted object keys, fixed list order) and compares it to the
 * checked-in baseline. It is a standalone {@code main} (no JUnit) in the same
 * style as the other pure-logic self-tests.</p>
 *
 * <p>Comparison rules (see {@code docs/架构重整计划表.md} §4 R0-04 / §6.5):</p>
 * <ul>
 *   <li>baseline fields must be present and exactly equal (string, number,
 *       boolean, null);</li>
 *   <li>list lengths and element order must match exactly;</li>
 *   <li>object fields that exist only in the freshly generated result are
 *       allowed ("允许新增字段") and reported as an informational count; any
 *       added list ELEMENT is a list-length change and fails;</li>
 *   <li>on any difference the exact JSON path and both values are printed and
 *       the process exits non-zero.</li>
 * </ul>
 *
 * <p>The baseline is NEVER written in normal mode. Regeneration requires the
 * explicit {@code --update} argument or {@code ZOMBIESAA_CHARACTERIZATION_UPDATE=1}.
 * The written baseline is then re-read and verified against the live output
 * before the process exits.</p>
 *
 * <p>Run from the project directory {@code 09_AA复刻} (scripts/test.ps1 pushes
 * it), e.g.:</p>
 * <pre>
 * java -cp "plugin/target/test-classes;plugin/target/classes;..." \
 *     io.github.zombiesaa.characterization.BehaviorCharacterizationSelfTest
 * </pre>
 *
 * <p>Baseline path (default
 * {@code plugin/src/test/resources/characterization/behavior_baseline.json})
 * can be overridden with the system property
 * {@code zombiesaa.characterization.baseline} or the environment variable
 * {@code ZOMBIESAA_CHARACTERIZATION_BASELINE}.</p>
 */
public final class BehaviorCharacterizationSelfTest {
    private static final int SCHEMA_VERSION = 1;
    private static final String MAP_REL = "plugin/src/main/resources/maps/aa.yml";
    private static final String BASELINE_REL = "plugin/src/test/resources/characterization/behavior_baseline.json";
    private static final String ENV_UPDATE = "ZOMBIESAA_CHARACTERIZATION_UPDATE";
    private static final String ENV_BASELINE = "ZOMBIESAA_CHARACTERIZATION_BASELINE";
    private static final String PROP_BASELINE = "zombiesaa.characterization.baseline";
    private static final int MAX_DIFFS_PRINTED = 100;
    private static final int MAX_ADDED_PATHS_PRINTED = 20;

    private BehaviorCharacterizationSelfTest() {
    }

    public static void main(final String[] args) {
        int code;
        try {
            code = run(args);
        } catch (final Throwable failure) {
            System.err.println("BEHAVIOR_CHARACTERIZATION_ERROR=" + failure.getClass().getName() + ": "
                    + failure.getMessage());
            failure.printStackTrace(System.err);
            code = 1;
        }
        if (code != 0) {
            System.exit(code);
        }
    }

    private static int run(final String[] args) throws Exception {
        boolean update = "1".equals(System.getenv(ENV_UPDATE));
        for (final String arg : args) {
            if ("--update".equals(arg)) {
                update = true;
            } else {
                System.err.println("Unknown argument: " + arg
                        + " (usage: BehaviorCharacterizationSelfTest [--update])");
                return 2;
            }
        }
        final Path root = projectRoot();
        final Path baselinePath = baselinePath(root);
        final Map<String, Object> actual = buildSnapshot(root);
        final String actualJson = Json.write(actual);

        System.out.println("BEHAVIOR_CHARACTERIZATION_MODE=" + (update ? "update" : "compare"));
        System.out.println("BEHAVIOR_CHARACTERIZATION_BASELINE=" + baselinePath);

        if (update) {
            if (baselinePath.getParent() != null) {
                Files.createDirectories(baselinePath.getParent());
            }
            final byte[] written = actualJson.getBytes(StandardCharsets.UTF_8);
            Files.write(baselinePath, written);
            System.out.println("BEHAVIOR_CHARACTERIZATION_BASELINE_WRITTEN=" + baselinePath);
            System.out.println("BEHAVIOR_CHARACTERIZATION_SNAPSHOT_SHA256=" + sha256(written));

            // Re-read what was actually written and verify it matches the live snapshot.
            final Object reread = Json.parse(Files.readString(baselinePath, StandardCharsets.UTF_8));
            final List<String> diffs = new ArrayList<>();
            final List<String> addedPaths = new ArrayList<>();
            final int[] checks = {0};
            final int[] added = {0};
            compare(reread, actual, "", diffs, checks, added, addedPaths);
            reportAdded(added[0], addedPaths);
            if (!diffs.isEmpty()) {
                reportDiffs(diffs, "update verification");
                return 1;
            }
            System.out.println("BEHAVIOR_CHARACTERIZATION_UPDATE_VERIFY_DIFF=0");
            System.out.println("BEHAVIOR_CHARACTERIZATION_SELFTEST_PASS=" + checks[0]);
            return 0;
        }

        if (!Files.isRegularFile(baselinePath)) {
            System.err.println("BEHAVIOR_CHARACTERIZATION_FAILED=baseline_missing: " + baselinePath);
            System.err.println("Generate it explicitly with --update or " + ENV_UPDATE + "=1; "
                    + "normal runs never create or overwrite the baseline.");
            return 1;
        }

        final String baselineJson = Files.readString(baselinePath, StandardCharsets.UTF_8);
        System.out.println("BEHAVIOR_CHARACTERIZATION_BASELINE_SHA256="
                + sha256(baselineJson.getBytes(StandardCharsets.UTF_8)));

        final Object expected;
        try {
            expected = Json.parse(baselineJson);
        } catch (final IllegalArgumentException malformed) {
            System.err.println("BEHAVIOR_CHARACTERIZATION_FAILED=baseline_invalid_json: " + malformed.getMessage());
            return 1;
        }

        final List<String> diffs = new ArrayList<>();
        final List<String> addedPaths = new ArrayList<>();
        final int[] checks = {0};
        final int[] added = {0};
        compare(expected, actual, "", diffs, checks, added, addedPaths);
        reportAdded(added[0], addedPaths);

        if (!diffs.isEmpty()) {
            reportDiffs(diffs, "baseline comparison");
            return 1;
        }
        System.out.println("BEHAVIOR_CHARACTERIZATION_DIFF=0");
        System.out.println("BEHAVIOR_CHARACTERIZATION_SELFTEST_PASS=" + checks[0]);
        return 0;
    }

    private static void reportAdded(final int count, final List<String> paths) {
        System.out.println("BEHAVIOR_CHARACTERIZATION_ALLOWED_ADDED_FIELDS=" + count);
        for (final String path : paths) {
            System.out.println("ADDED_FIELD_ALLOWED " + path);
        }
    }

    private static void reportDiffs(final List<String> diffs, final String context) {
        System.err.println("BEHAVIOR_CHARACTERIZATION_MISMATCH=" + diffs.size() + " (" + context + ")");
        final int limit = Math.min(diffs.size(), MAX_DIFFS_PRINTED);
        for (int i = 0; i < limit; i++) {
            System.err.println("DIFF " + diffs.get(i));
        }
        if (diffs.size() > limit) {
            System.err.println("... and " + (diffs.size() - limit) + " more difference(s)");
        }
    }

    // ------------------------------------------------------------------
    // Path resolution / hashing
    // ------------------------------------------------------------------

    private static Path projectRoot() {
        final Path cwd = Path.of("").toAbsolutePath().normalize();
        if (Files.isRegularFile(cwd.resolve(MAP_REL))) {
            return cwd;
        }
        final Path nested = cwd.resolve("09_AA复刻");
        if (Files.isRegularFile(nested.resolve(MAP_REL))) {
            return nested;
        }
        throw new IllegalStateException("Cannot locate " + MAP_REL + " from " + cwd
                + "; run from the 09_AA复刻 project directory (scripts/test.ps1 does this)");
    }

    private static Path baselinePath(final Path root) {
        final String prop = System.getProperty(PROP_BASELINE);
        if (prop != null && !prop.isBlank()) {
            return resolveOverride(root, prop);
        }
        final String env = System.getenv(ENV_BASELINE);
        if (env != null && !env.isBlank()) {
            return resolveOverride(root, env);
        }
        return root.resolve(BASELINE_REL).normalize();
    }

    private static Path resolveOverride(final Path root, final String raw) {
        final Path p = Path.of(raw);
        return (p.isAbsolute() ? p : root.resolve(p)).toAbsolutePath().normalize();
    }

    private static String sha256(final byte[] bytes) throws Exception {
        final MessageDigest digest = MessageDigest.getInstance("SHA-256");
        final byte[] hash = digest.digest(bytes);
        final StringBuilder hex = new StringBuilder(hash.length * 2);
        for (final byte b : hash) {
            hex.append(Character.forDigit((b >> 4) & 0xf, 16));
            hex.append(Character.forDigit(b & 0xf, 16));
        }
        return hex.toString();
    }

    // ------------------------------------------------------------------
    // Snapshot root
    // ------------------------------------------------------------------

    private static Map<String, Object> buildSnapshot(final Path root) throws Exception {
        final Map<String, Object> snapshot = obj();
        snapshot.put("meta", obj(
                "schemaVersion", num(SCHEMA_VERSION),
                "suite", "R0-04",
                "generator", "io.github.zombiesaa.characterization.BehaviorCharacterizationSelfTest",
                "mapSource", MAP_REL.replace('\\', '/')));
        snapshot.put("gameSession", buildGameSession());
        snapshot.put("map", buildMap(root));
        snapshot.put("componentPurchases", buildComponentPurchases());
        snapshot.put("hudText", buildHudText());
        return snapshot;
    }

    // ------------------------------------------------------------------
    // (a) GameSession lifecycle / state transitions
    // ------------------------------------------------------------------

    private static Map<String, Object> buildGameSession() {
        final Map<String, Object> out = obj();
        final List<Object> scenarios = new ArrayList<>();
        scenarios.add(lifecycleScenario());
        scenarios.add(victoryScenario());
        scenarios.add(allDownScenario());
        out.put("scenarios", scenarios);
        return out;
    }

    private static Map<String, Object> lifecycleScenario() {
        final GamePlayer ann = new GamePlayer(id(1), "Ann");
        final GamePlayer ben = new GamePlayer(id(2), "Ben");
        final GamePlayer cat = new GamePlayer(id(3), "Cat");
        final GameSession s = new GameSession("aa", List.of(ann, ben, cat));
        final List<Object> steps = new ArrayList<>();

        final Map<String, Object> out = obj();
        out.put("name", "aa-three-players-lifecycle");
        out.put("playerUuids", obj(
                "ann", ann.getUuid().toString(),
                "ben", ben.getUuid().toString(),
                "cat", cat.getUuid().toString()));
        out.put("initial", sessionState(s));

        // ---- COUNTDOWN guards ----
        sessionStep(steps, "recordZombieKill(Ann, 10) [COUNTDOWN]", num(s.recordZombieKill(ann.getUuid(), 10L, 1000L)), s);
        sessionStep(steps, "beginRound(1, 5) [COUNTDOWN]", s.beginRound(1, 5), s);
        sessionStep(steps, "markGameOver(true) [COUNTDOWN]", s.markGameOver(true), s);
        sessionStep(steps, "markPlayerDowned(Ann) [COUNTDOWN]", downResult(s.markPlayerDowned(ann.getUuid())), s);
        sessionStep(steps, "markRunning()", s.markRunning(), s);
        sessionStep(steps, "markRunning() [repeat]", s.markRunning(), s);

        // ---- multiplier + round start ----
        sessionStep(steps, "setGoldMultiplierPercent(200)", s.setGoldMultiplierPercent(200L), s);
        sessionStep(steps, "setGoldMultiplierPercent(-1)", s.setGoldMultiplierPercent(-1L), s);
        sessionStep(steps, "beginRound(0, 5)", s.beginRound(0, 5), s);
        sessionStep(steps, "beginRound(-1, 5)", s.beginRound(-1, 5), s);
        sessionStep(steps, "beginRound(1, -1)", s.beginRound(1, -1), s);
        sessionStep(steps, "beginRound(1, 6)", s.beginRound(1, 6), s);

        // ---- kill / hit / skill gold ----
        sessionStep(steps, "recordZombieKill(unknown, 10)", num(s.recordZombieKill(id(999), 10L, 1000L)), s);
        sessionStep(steps, "recordZombieKill(null, 10)", num(s.recordZombieKill(null, 10L, 1000L)), s);
        sessionStep(steps, "recordZombieKill(Ann, -5)", num(s.recordZombieKill(ann.getUuid(), -5L, 1000L)), s);
        sessionStep(steps, "recordZombieKill(Ann, 10) @200%", num(s.recordZombieKill(ann.getUuid(), 10L, 1000L)), s);
        sessionStep(steps, "awardWeaponHitGold(Ben, 7) @200%", num(s.awardWeaponHitGold(ben.getUuid(), 7L, 1000L)), s);
        sessionStep(steps, "recordZombieKill(Ben, 15) @200%", num(s.recordZombieKill(ben.getUuid(), 15L, 1000L)), s);
        sessionStep(steps, "awardSkillGold(Cat, 25) @200%", num(s.awardSkillGold(cat.getUuid(), 25L, 1000L)), s);

        // ---- doors ----
        sessionStep(steps, "tryOpenDoor(park_gate, 1500, Ann) [Ann has 20]",
                doorResult(s.tryOpenDoor("park_gate", 1500L, ann.getUuid())), s);
        ann.addGold(1480L);
        sessionStep(steps, "Ann.addGold(1480); tryOpenDoor(park_gate, 1500, Ann)",
                doorResult(s.tryOpenDoor("park_gate", 1500L, ann.getUuid())), s);
        sessionStep(steps, "tryOpenDoor(park_gate, 1500, Ann) [repeat]",
                doorResult(s.tryOpenDoor("park_gate", 1500L, ann.getUuid())), s);
        sessionStep(steps, "tryOpenDoor(blank, 0, Ann)",
                doorResult(s.tryOpenDoor("   ", 0L, ann.getUuid())), s);
        sessionStep(steps, "tryOpenDoor(free_gate, 0, Ann)",
                doorResult(s.tryOpenDoor("free_gate", 0L, ann.getUuid())), s);
        sessionStep(steps, "tryOpenDoor(far_gate, 0, unknown)",
                doorResult(s.tryOpenDoor("far_gate", 0L, id(999))), s);

        // ---- windows ----
        sessionStep(steps, "breakWindowBoard(win-1, 2)", s.breakWindowBoard("win-1", 2), s);
        sessionStep(steps, "breakWindowBoard(win-1, 2)", s.breakWindowBoard("win-1", 2), s);
        sessionStep(steps, "breakWindowBoard(win-1, 2) [third]", s.breakWindowBoard("win-1", 2), s);
        sessionStep(steps, "repairWindowBoard(win-1, 2, Ben) @200%",
                repairResult(s.repairWindowBoard("win-1", 2, ben.getUuid(), 1000L)), s);
        sessionStep(steps, "repairWindowBoard(win-1, 2, Ben) @200%",
                repairResult(s.repairWindowBoard("win-1", 2, ben.getUuid(), 1000L)), s);
        sessionStep(steps, "repairWindowBoard(win-1, 2, Ben) [no damage]",
                repairResult(s.repairWindowBoard("win-1", 2, ben.getUuid(), 1000L)), s);

        // ---- downed / dead / round-start revive ----
        sessionStep(steps, "markPlayerDowned(Ann)", downResult(s.markPlayerDowned(ann.getUuid())), s);
        sessionStep(steps, "revivePlayer(Ann)", s.revivePlayer(ann.getUuid()), s);
        sessionStep(steps, "markPlayerDowned(Ann)", downResult(s.markPlayerDowned(ann.getUuid())), s);
        sessionStep(steps, "markPlayerDead(Ann)", s.markPlayerDead(ann.getUuid()), s);
        sessionStep(steps, "isPlayerDead(Ann)", s.isPlayerDead(ann.getUuid()), s);
        sessionStep(steps, "revivePlayer(Ann) [DEAD]", s.revivePlayer(ann.getUuid()), s);
        sessionStep(steps, "reviveAllAtRoundStart()", uuidList(s.reviveAllAtRoundStart()), s);

        // ---- round 2 / counter helpers / clear / replace ----
        sessionStep(steps, "beginRound(2, 3)", s.beginRound(2, 3), s);
        sessionStep(steps, "recordZombieKill(Ann, 10) @200%", num(s.recordZombieKill(ann.getUuid(), 10L, 1000L)), s);
        sessionStep(steps, "addRemainingZombies(2)", s.addRemainingZombies(2), s);
        sessionStep(steps, "addRemainingZombies(0)", s.addRemainingZombies(0), s);
        sessionStep(steps, "discardRemainingZombie()", s.discardRemainingZombie(), s);
        sessionStep(steps, "recordZombieKill(Cat, 0) @200%", num(s.recordZombieKill(cat.getUuid(), 0L, 1000L)), s);
        sessionStep(steps, "recordZombieKill(Cat, 10) @200%", num(s.recordZombieKill(cat.getUuid(), 10L, 1000L)), s);
        sessionStep(steps, "recordZombieKill(Cat, 10) @200%", num(s.recordZombieKill(cat.getUuid(), 10L, 1000L)), s);
        sessionStep(steps, "recordZombieKill(Cat, 10) [no zombies left]",
                num(s.recordZombieKill(cat.getUuid(), 10L, 1000L)), s);
        sessionStep(steps, "beginRound(3, 0)", s.beginRound(3, 0), s);
        sessionStep(steps, "beginRound(3, 2)", s.beginRound(3, 2), s);

        // ---- game over / post-game guards ----
        sessionStep(steps, "markGameOver(false)", s.markGameOver(false), s);
        sessionStep(steps, "markGameOver(true) [repeat]", s.markGameOver(true), s);
        sessionStep(steps, "markRunning() [GAME_OVER]", s.markRunning(), s);
        sessionStep(steps, "beginRound(4, 1) [GAME_OVER]", s.beginRound(4, 1), s);
        sessionStep(steps, "recordZombieKill(Ann, 10) [GAME_OVER]",
                num(s.recordZombieKill(ann.getUuid(), 10L, 1000L)), s);
        sessionStep(steps, "awardWeaponHitGold(Ann, 10) [GAME_OVER]",
                num(s.awardWeaponHitGold(ann.getUuid(), 10L, 1000L)), s);
        sessionStep(steps, "markPlayerDowned(Ann) [GAME_OVER]", downResult(s.markPlayerDowned(ann.getUuid())), s);
        sessionStep(steps, "reviveAllAtRoundStart() [GAME_OVER]", uuidList(s.reviveAllAtRoundStart()), s);
        sessionStep(steps, "tryOpenDoor(late_gate, 0, Ann) [GAME_OVER]",
                doorResult(s.tryOpenDoor("late_gate", 0L, ann.getUuid())), s);
        sessionStep(steps, "repairWindowBoard(win-1, 2, Ben) [GAME_OVER]",
                repairResult(s.repairWindowBoard("win-1", 2, ben.getUuid(), 1000L)), s);
        sessionStep(steps, "breakWindowBoard(win-1, 2) [GAME_OVER]", s.breakWindowBoard("win-1", 2), s);
        sessionStep(steps, "addRemainingZombies(1) [GAME_OVER]", s.addRemainingZombies(1), s);

        out.put("steps", steps);
        out.put("final", sessionState(s));
        return out;
    }

    private static Map<String, Object> victoryScenario() {
        final GamePlayer vic = new GamePlayer(id(4), "Vic");
        final GameSession s = new GameSession("aa", List.of(vic));
        final List<Object> steps = new ArrayList<>();
        final Map<String, Object> out = obj();
        out.put("name", "aa-single-player-victory");
        out.put("playerUuids", obj("vic", vic.getUuid().toString()));
        out.put("initial", sessionState(s));
        sessionStep(steps, "markRunning()", s.markRunning(), s);
        sessionStep(steps, "beginRound(1, 1)", s.beginRound(1, 1), s);
        sessionStep(steps, "recordZombieKill(Vic, 10) @100%", num(s.recordZombieKill(vic.getUuid(), 10L, 1000L)), s);
        sessionStep(steps, "markGameOver(true)", s.markGameOver(true), s);
        sessionStep(steps, "markGameOver(false) [repeat]", s.markGameOver(false), s);
        sessionStep(steps, "recordZombieKill(Vic, 10) [GAME_OVER]", num(s.recordZombieKill(vic.getUuid(), 10L, 1000L)), s);
        sessionStep(steps, "beginRound(2, 1) [GAME_OVER]", s.beginRound(2, 1), s);
        out.put("steps", steps);
        out.put("final", sessionState(s));
        return out;
    }

    private static Map<String, Object> allDownScenario() {
        final GamePlayer eve = new GamePlayer(id(5), "Eve");
        final GamePlayer fay = new GamePlayer(id(6), "Fay");
        final GameSession s = new GameSession("aa", List.of(eve, fay));
        final List<Object> steps = new ArrayList<>();
        final Map<String, Object> out = obj();
        out.put("name", "aa-two-players-all-down-defeat");
        out.put("playerUuids", obj("eve", eve.getUuid().toString(), "fay", fay.getUuid().toString()));
        out.put("initial", sessionState(s));
        sessionStep(steps, "markRunning()", s.markRunning(), s);
        sessionStep(steps, "beginRound(1, 2)", s.beginRound(1, 2), s);
        sessionStep(steps, "markPlayerDowned(Eve)", downResult(s.markPlayerDowned(eve.getUuid())), s);
        sessionStep(steps, "markPlayerDowned(Eve) [repeat]", downResult(s.markPlayerDowned(eve.getUuid())), s);
        sessionStep(steps, "markPlayerDowned(Fay) [all down]", downResult(s.markPlayerDowned(fay.getUuid())), s);
        sessionStep(steps, "markPlayerDowned(Fay) [GAME_OVER]", downResult(s.markPlayerDowned(fay.getUuid())), s);
        sessionStep(steps, "reviveAllAtRoundStart() [GAME_OVER]", uuidList(s.reviveAllAtRoundStart()), s);
        sessionStep(steps, "recordZombieKill(Eve, 10) [GAME_OVER]", num(s.recordZombieKill(eve.getUuid(), 10L, 1000L)), s);
        out.put("steps", steps);
        out.put("final", sessionState(s));
        return out;
    }

    private static void sessionStep(final List<Object> steps, final String action, final Object result,
                                    final GameSession session) {
        steps.add(obj("action", action, "result", result, "state", sessionState(session)));
    }

    private static Map<String, Object> sessionState(final GameSession s) {
        final Map<String, Object> out = obj();
        out.put("phase", s.getPhase().name());
        out.put("round", num(s.getRound()));
        out.put("displayRound", num(s.getDisplayRound()));
        out.put("remainingZombies", num(s.getRemainingZombies()));
        out.put("goldMultiplierPercent", num(s.getGoldMultiplierPercent()));
        out.put("victory", s.isVictory());
        out.put("roundClear", s.isRoundClear());
        out.put("aliveCount", num(s.aliveCount()));
        out.put("allDown", s.isAllDown());
        out.put("openedDoors", new ArrayList<Object>(s.getOpenedDoors()));
        out.put("windowDamage", sortedIntMap(s.getAllWindowDamage()));
        out.put("powerOn", s.isPowerOn());
        out.put("players", playerStates(s));
        return out;
    }

    private static List<Object> playerStates(final GameSession s) {
        final List<Object> result = new ArrayList<>();
        for (final GamePlayer player : s.getPlayers()) {
            result.add(playerState(player));
        }
        return result;
    }

    private static Map<String, Object> playerState(final GamePlayer p) {
        final Map<String, Object> out = obj();
        out.put("uuid", p.getUuid().toString());
        out.put("name", p.getName());
        out.put("gold", num(p.getGold()));
        out.put("kills", num(p.getKills()));
        out.put("downed", p.isDowned());
        out.put("dead", p.isDead());
        out.put("quit", p.isQuit());
        out.put("armorTier", tierId(p));
        final List<String> perkIds = new ArrayList<>();
        for (final PerkType perk : p.getPerks()) {
            perkIds.add(perk.getId());
        }
        Collections.sort(perkIds);
        out.put("perks", new ArrayList<Object>(perkIds));
        final Map<String, Object> tiers = new LinkedHashMap<>();
        for (final String perkId : perkIds) {
            tiers.put(perkId, num(p.getPerkTier(PerkType.byId(perkId))));
        }
        out.put("perkTiers", tiers);
        out.put("maxHealth", num(p.getMaxHealth()));
        out.put("reviveDurationMillis", num(p.getReviveDurationMillis()));
        out.put("ownedWeapons", new ArrayList<Object>(ownedWeaponIds(p)));
        return out;
    }

    private static List<String> ownedWeaponIds(final GamePlayer p) {
        final List<String> ids = new ArrayList<>();
        for (final WeaponState state : p.getOwnedWeaponStates()) {
            ids.add(state.getType().getId());
        }
        Collections.sort(ids);
        return ids;
    }

    private static Map<String, Object> sortedIntMap(final Map<String, Integer> source) {
        final List<String> keys = new ArrayList<>(source.keySet());
        Collections.sort(keys);
        final Map<String, Object> out = new LinkedHashMap<>();
        for (final String key : keys) {
            out.put(key, num(source.get(key)));
        }
        return out;
    }

    private static Map<String, Object> downResult(final GameSession.DownResult r) {
        return obj("justDowned", r.justDowned(), "allDown", r.allDown());
    }

    private static Map<String, Object> doorResult(final GameSession.DoorResult r) {
        return obj("outcome", r.outcome().name(), "cost", num(r.cost()), "remainingGold", num(r.remainingGold()));
    }

    private static Map<String, Object> repairResult(final GameSession.WindowRepairResult r) {
        return obj("outcome", r.outcome().name(), "reward", num(r.reward()),
                "brokenBoards", num(r.brokenBoards()));
    }

    private static List<Object> uuidList(final List<UUID> uuids) {
        final List<Object> out = new ArrayList<>();
        for (final UUID uuid : uuids) {
            out.add(uuid.toString());
        }
        return out;
    }

    // ------------------------------------------------------------------
    // (b) MapLoader loading the bundled aa.yml
    // ------------------------------------------------------------------

    private static Map<String, Object> buildMap(final Path root) throws Exception {
        final Path mapPath = root.resolve(MAP_REL);
        if (!Files.isRegularFile(mapPath)) {
            throw new IllegalStateException("Bundled map file is missing: " + mapPath);
        }
        final MapDefinition map;
        try (InputStream in = Files.newInputStream(mapPath)) {
            map = MapLoader.load(in);
        }
        final Map<String, Object> out = obj();
        out.put("source", MAP_REL.replace('\\', '/'));
        out.put("id", map.id());
        out.put("displayName", map.displayName());
        out.put("world", map.world());
        out.put("maxPlayers", num(map.maxPlayers()));
        out.put("spawnConfirmed", map.spawnConfirmed());
        out.put("spawnNote", map.spawnNote());
        out.put("spawn", spawnPos(map.spawn()));
        out.put("counts", obj(
                "doors", num(map.doors().size()),
                "windows", num(map.windows().size()),
                "spawnPoints", num(map.spawnPoints().size()),
                "rounds", num(map.rounds().size()),
                "components", num(map.components().size()),
                "giantSpawnPoints", num(map.giantSpawnPoints().size()),
                "ghastSpawnPoints", num(map.ghastSpawnPoints().size()),
                "luckyChestPool", num(map.luckyChestPool().size())));
        out.put("luckyChestPool", new ArrayList<Object>(map.luckyChestPool()));
        out.put("defaultLuckyChestPool", new ArrayList<Object>(MapLoader.defaultLuckyChestPool()));
        out.put("luckyChestPoolIsDefault", map.luckyChestPool().equals(MapLoader.defaultLuckyChestPool()));
        out.put("giantSpawnPoints", spawnPosList(map.giantSpawnPoints()));
        out.put("ghastSpawnPoints", spawnPosList(map.ghastSpawnPoints()));

        // Rounds: sorted by round number; waves sorted by at-seconds; zombie
        // kinds sorted by stable id so YAML/enum ordering can never leak in.
        final List<RoundDefinition> rounds = new ArrayList<>(map.rounds());
        rounds.sort(Comparator.comparingInt(RoundDefinition::number));
        final List<Object> roundsOut = new ArrayList<>();
        for (final RoundDefinition round : rounds) {
            final List<WaveDefinition> waves = new ArrayList<>(round.waves());
            waves.sort(Comparator.comparingInt(WaveDefinition::atSeconds));
            final List<Object> wavesOut = new ArrayList<>();
            for (final WaveDefinition wave : waves) {
                wavesOut.add(obj(
                        "atSeconds", num(wave.atSeconds()),
                        "totalZombies", num(wave.totalZombies()),
                        "zombies", sortedZombieMap(wave.zombies())));
            }
            roundsOut.add(obj(
                    "number", num(round.number()),
                    "waveCount", num(round.waveCount()),
                    "totalZombies", num(round.totalZombies()),
                    "lastWaveSeconds", num(round.lastWaveSeconds()),
                    "note", round.note(),
                    "waves", wavesOut));
        }
        out.put("rounds", roundsOut);
        out.put("maxRound", num(map.maxRound()));

        // Doors: sorted by stable id.
        final List<DoorDefinition> doors = new ArrayList<>(map.doors());
        doors.sort(Comparator.comparing(DoorDefinition::id));
        final List<Object> doorsOut = new ArrayList<>();
        for (final DoorDefinition door : doors) {
            doorsOut.add(obj(
                    "id", door.id(),
                    "name", door.name(),
                    "cost", num(door.cost()),
                    "trigger", block(door.trigger()),
                    "blockCount", num(door.blocks().size()),
                    "confirmed", door.confirmed(),
                    "area", door.area(),
                    "blockMaterials", new ArrayList<Object>(door.blockMaterials())));
        }
        out.put("doors", doorsOut);

        // Windows: sorted by stable id.
        final List<WindowDefinition> windows = new ArrayList<>(map.windows());
        windows.sort(Comparator.comparing(WindowDefinition::id));
        final List<Object> windowsOut = new ArrayList<>();
        for (final WindowDefinition window : windows) {
            windowsOut.add(obj(
                    "id", window.id(),
                    "area", window.area(),
                    "trigger", block(window.trigger()),
                    "boardCount", num(window.blocks().size()),
                    "sillCount", num(window.sill().size()),
                    "boardBlock", window.boardBlock(),
                    "confirmed", window.confirmed()));
        }
        out.put("windows", windowsOut);

        // Components: sorted by stable id; trigger lists sorted by coordinates.
        final List<ComponentDefinition> components = new ArrayList<>(map.components());
        components.sort(Comparator.comparing(ComponentDefinition::id));
        final List<Object> componentsOut = new ArrayList<>();
        final Map<String, Integer> typeCounts = new TreeMap<>();
        for (final ComponentDefinition component : components) {
            typeCounts.merge(component.type().getId(), 1, Integer::sum);
            final List<BlockPos> extras = new ArrayList<>(component.extraTriggers());
            extras.sort(BLOCK_ORDER);
            final List<BlockPos> cells = new ArrayList<>(component.interactionCells());
            cells.sort(BLOCK_ORDER);
            componentsOut.add(obj(
                    "id", component.id(),
                    "type", component.type().getId(),
                    "name", component.name(),
                    "trigger", block(component.trigger()),
                    "perkId", component.perkId(),
                    "weaponId", component.weaponId(),
                    "cost", num(component.cost()),
                    "uses", num(component.uses()),
                    "radius", num(component.radius()),
                    "extraTriggers", blockList(extras),
                    "allTriggerCount", num(component.allTriggers().size()),
                    "interactionCells", blockList(cells),
                    "requiresPower", component.requiresPower(),
                    "confirmed", component.confirmed()));
        }
        out.put("components", componentsOut);
        final Map<String, Object> typeCountOut = new LinkedHashMap<>();
        for (final Map.Entry<String, Integer> entry : typeCounts.entrySet()) {
            typeCountOut.put(entry.getKey(), num(entry.getValue()));
        }
        out.put("componentTypeCounts", typeCountOut);

        // Lookup behaviour on the loaded data (sorted/deterministic probes).
        final List<Object> doorLookups = new ArrayList<>();
        for (final DoorDefinition door : doors) {
            doorLookups.add(obj("id", door.id(), "doorAtTrigger", map.doorAt(door.trigger())
                    .map(DoorDefinition::id).orElse(null)));
        }
        out.put("doorLookups", doorLookups);

        final List<Object> windowLookups = new ArrayList<>();
        for (final WindowDefinition window : windows) {
            windowLookups.add(obj("id", window.id(), "windowForInteractionTrigger",
                    map.windowForInteraction(window.trigger()).map(WindowDefinition::id).orElse(null)));
        }
        out.put("windowLookups", windowLookups);

        final List<Object> componentTriggerLookups = new ArrayList<>();
        for (final ComponentDefinition component : components) {
            final List<Object> triggers = new ArrayList<>();
            for (final BlockPos trigger : component.allTriggers()) {
                triggers.add(obj("pos", block(trigger), "resolvesTo",
                        map.componentAt(trigger).map(ComponentDefinition::id).orElse(null)));
            }
            componentTriggerLookups.add(obj("id", component.id(), "triggers", triggers));
        }
        out.put("componentTriggerLookups", componentTriggerLookups);

        final int[][] nearProbeCoords = {
                {14, 72, -6}, {21, 72, 30}, {6, 72, 28}, {-14, 72, 13}, {4, 72, -3}, {0, 64, 0}
        };
        final List<Object> nearProbes = new ArrayList<>();
        for (final int[] probe : nearProbeCoords) {
            final BlockPos pos = new BlockPos(probe[0], probe[1], probe[2]);
            nearProbes.add(obj("pos", block(pos), "componentNear",
                    map.componentNear(pos).map(ComponentDefinition::id).orElse(null)));
        }
        out.put("componentNearProbes", nearProbes);

        out.put("nullLookups", obj(
                "doorAt", map.doorAt(null).map(DoorDefinition::id).orElse(null),
                "windowForInteraction", map.windowForInteraction(null).map(WindowDefinition::id).orElse(null),
                "componentAt", map.componentAt(null).map(ComponentDefinition::id).orElse(null),
                "componentNear", map.componentNear(null).map(ComponentDefinition::id).orElse(null),
                "component", map.component(null).map(ComponentDefinition::id).orElse(null)));

        final List<Object> roundLookups = new ArrayList<>();
        for (final int number : new int[]{1, 2, 5, 10, 20, 30, 40, 41, 60, 61, 100, 105, 106, 999}) {
            final RoundDefinition round = map.round(number).orElse(null);
            roundLookups.add(obj(
                    "number", num(number),
                    "present", round != null,
                    "waveCount", round == null ? null : num(round.waveCount()),
                    "totalZombies", round == null ? null : num(round.totalZombies())));
        }
        out.put("roundLookups", roundLookups);
        return out;
    }

    private static final Comparator<BlockPos> BLOCK_ORDER = Comparator
            .comparingInt(BlockPos::x)
            .thenComparingInt(BlockPos::y)
            .thenComparingInt(BlockPos::z);

    private static Map<String, Object> block(final BlockPos pos) {
        return obj("x", num(pos.x()), "y", num(pos.y()), "z", num(pos.z()));
    }

    private static List<Object> blockList(final List<BlockPos> blocks) {
        final List<Object> out = new ArrayList<>();
        for (final BlockPos pos : blocks) {
            out.add(block(pos));
        }
        return out;
    }

    private static Map<String, Object> spawnPos(final SpawnPos pos) {
        return obj(
                "x", num(pos.x()),
                "y", num(pos.y()),
                "z", num(pos.z()),
                "yaw", num(pos.yaw()),
                "pitch", num(pos.pitch()));
    }

    private static List<Object> spawnPosList(final List<SpawnPos> positions) {
        final List<Object> out = new ArrayList<>();
        for (final SpawnPos pos : positions) {
            out.add(spawnPos(pos));
        }
        return out;
    }

    private static Map<String, Object> sortedZombieMap(final Map<ZombieKind, Integer> zombies) {
        final List<ZombieKind> kinds = new ArrayList<>(zombies.keySet());
        kinds.sort(Comparator.comparing(ZombieKind::id));
        final Map<String, Object> out = new LinkedHashMap<>();
        for (final ZombieKind kind : kinds) {
            out.put(kind.id(), num(zombies.get(kind)));
        }
        return out;
    }

    // ------------------------------------------------------------------
    // (c) component purchase rules / calculations
    // ------------------------------------------------------------------

    private static Map<String, Object> buildComponentPurchases() {
        final Map<String, Object> out = obj();
        out.put("armorLadder", armorLadder());
        out.put("armorFlow", armorFlow());
        out.put("perkTable", perkTable());
        out.put("perkFlow", perkFlow());
        out.put("ultimateTable", ultimateTable());
        out.put("ultimateFlow", ultimateFlow());
        out.put("weaponTable", weaponTable());
        out.put("weaponFlow", weaponFlow());
        out.put("ammoRefillTable", ammoRefillTable());
        out.put("teamServiceTable", teamServiceTable());
        out.put("teamServiceFlow", teamServiceFlow());
        return out;
    }

    private static List<Object> armorLadder() {
        final List<Object> rows = new ArrayList<>();
        for (final ArmorTier tier : ArmorTier.values()) {
            final ArmorTier next = ArmorTier.next(tier);
            rows.add(obj(
                    "id", tier.getId(),
                    "displayName", tier.getDisplayName(),
                    "purchaseDisplayName", tier.purchaseDisplayName(),
                    "cost", num(tier.getCost()),
                    "order", num(tier.getOrder()),
                    "next", next == null ? null : next.getId()));
        }
        return rows;
    }

    private static Map<String, Object> armorFlow() {
        final GamePlayer pat = new GamePlayer(id(10), "Pat");
        final GameSession s = new GameSession("aa", List.of(pat));
        final List<Object> steps = new ArrayList<>();
        steps.add(armorStep("tryBuyNextArmor(Pat) [COUNTDOWN]", s, pat.getUuid(), pat));
        steps.add(obj("action", "markRunning()", "result", s.markRunning(),
                "armorTier", tierId(pat), "gold", num(pat.getGold())));
        steps.add(armorStep("tryBuyNextArmor(Pat) [0 gold]", s, pat.getUuid(), pat));
        pat.addGold(138_500L);
        steps.add(obj("action", "Pat.addGold(138500)", "result", true,
                "armorTier", tierId(pat), "gold", num(pat.getGold())));
        for (int i = 0; i < ArmorTier.values().length; i++) {
            steps.add(armorStep("tryBuyNextArmor(Pat) [step " + (i + 1) + "]", s, pat.getUuid(), pat));
        }
        steps.add(armorStep("tryBuyNextArmor(Pat) [maxed]", s, pat.getUuid(), pat));
        steps.add(armorStep("tryBuyNextArmor(unknown) [maxed]", s, id(999), pat));
        return obj(
                "name", "aa-armor-ladder-purchase-flow",
                "playerUuid", pat.getUuid().toString(),
                "steps", steps,
                "final", obj("armorTier", tierId(pat), "gold", num(pat.getGold()),
                        "fullDiamondArmor", pat.hasFullDiamondArmor()));
    }

    private static Map<String, Object> armorStep(final String action, final GameSession s,
                                                 final UUID playerUuid, final GamePlayer player) {
        final GameSession.ArmorPurchaseResult r = s.tryBuyNextArmor(playerUuid);
        return obj(
                "action", action,
                "result", obj(
                        "outcome", r.outcome().name(),
                        "tier", r.tier() == null ? null : r.tier().getId(),
                        "cost", num(r.cost()),
                        "remainingGold", num(r.remainingGold())),
                "armorTier", tierId(player),
                "gold", num(player.getGold()));
    }

    private static List<Object> perkTable() {
        final List<Object> rows = new ArrayList<>();
        // R0-04 snapshot is the AA catalog: P7 map-only perks (FLAME_BULLETS,
        // EXTRA_WEAPON) are filtered out so the frozen baseline stays identical.
        for (final PerkType perk : PerkType.aaValues()) {
            final List<Object> costs = new ArrayList<>();
            for (int tier = 0; tier <= perk.maxTier(); tier++) {
                costs.add(obj(
                        "currentTier", num(tier),
                        "players1", num(perk.costForNextTier(tier, 1)),
                        "players2", num(perk.costForNextTier(tier, 2)),
                        "players3", num(perk.costForNextTier(tier, 3)),
                        "players4", num(perk.costForNextTier(tier, 4))));
            }
            rows.add(obj(
                    "id", perk.getId(),
                    "displayName", perk.getDisplayName(),
                    "baseCost", num(perk.getBaseCost()),
                    "tiered", perk.isTiered(),
                    "maxTier", num(perk.maxTier()),
                    "costsByTier", costs));
        }
        return new ArrayList<Object>(rows);
    }

    private static Map<String, Object> perkFlow() {
        final GamePlayer pam = new GamePlayer(id(11), "Pam");
        final GameSession s = new GameSession("aa", List.of(pam));
        final List<Object> steps = new ArrayList<>();
        final Map<String, Object> out = obj();
        out.put("name", "aa-perk-purchase-flow");
        out.put("playerUuid", pam.getUuid().toString());

        steps.add(perkStep("tryBuyPerk(SPEED) [COUNTDOWN]", s, pam, PerkType.SPEED, null));
        steps.add(obj("action", "markRunning()", "result", s.markRunning(),
                "ownedPerks", sortedPerkIds(pam), "gold", num(pam.getGold())));
        steps.add(perkStep("tryBuyPerk(null) [RUNNING]", s, pam, null, null));
        steps.add(perkStep("tryBuyPerk(unknown, SPEED)", s, pam, PerkType.SPEED, id(999)));
        steps.add(perkStep("tryBuyPerk(SPEED) [0 gold]", s, pam, PerkType.SPEED, null));

        pam.addGold(2_000_000L);
        steps.add(obj("action", "Pam.addGold(2000000)", "result", true,
                "ownedPerks", sortedPerkIds(pam), "gold", num(pam.getGold())));

        steps.add(perkStep("tryBuyPerk(SPEED)", s, pam, PerkType.SPEED, null));
        steps.add(perkStep("tryBuyPerk(SPEED) [repeat]", s, pam, PerkType.SPEED, null));
        steps.add(perkStep("tryBuyPerk(FROZEN_BULLETS)", s, pam, PerkType.FROZEN_BULLETS, null));
        steps.add(perkStep("tryBuyPerk(QUICK_FIRE)", s, pam, PerkType.QUICK_FIRE, null));
        steps.add(perkStep("tryBuyPerk(QUICK_REVIVE) [3 slots full]", s, pam, PerkType.QUICK_REVIVE, null));
        steps.add(perkStep("tryBuyPerkReplacing(QUICK_REVIVE, QUICK_REVIVE)", s, pam,
                PerkType.QUICK_REVIVE, PerkType.QUICK_REVIVE));
        steps.add(perkStep("tryBuyPerkReplacing(QUICK_REVIVE, EXTRA_HEALTH) [not owned]", s, pam,
                PerkType.QUICK_REVIVE, PerkType.EXTRA_HEALTH));
        steps.add(perkStep("tryBuyPerkReplacing(QUICK_REVIVE, SPEED) [already owned]", s, pam,
                PerkType.QUICK_REVIVE, PerkType.SPEED));
        steps.add(perkStep("tryBuyPerkReplacing(QUICK_REVIVE, SPEED)", s, pam,
                PerkType.QUICK_REVIVE, PerkType.SPEED));
        steps.add(perkStep("tryBuyPerk(EXTRA_HEALTH) [3 slots full]", s, pam, PerkType.EXTRA_HEALTH, null));
        steps.add(perkStep("tryBuyPerkReplacing(EXTRA_HEALTH, QUICK_FIRE)", s, pam,
                PerkType.EXTRA_HEALTH, PerkType.QUICK_FIRE));
        for (int tier = 2; tier <= PerkType.MAX_EXTRA_HEALTH_TIER; tier++) {
            steps.add(perkStep("tryBuyPerk(EXTRA_HEALTH) [tier " + tier + "]", s, pam, PerkType.EXTRA_HEALTH, null));
        }
        steps.add(perkStep("tryBuyPerk(EXTRA_HEALTH) [maxed]", s, pam, PerkType.EXTRA_HEALTH, null));
        steps.add(perkStep("tryBuyPerkReplacing(SPEED, EXTRA_HEALTH)", s, pam,
                PerkType.SPEED, PerkType.EXTRA_HEALTH));

        out.put("steps", steps);
        out.put("final", obj(
                "gold", num(pam.getGold()),
                "ownedPerks", sortedPerkIds(pam),
                "extraHealthTier", num(pam.getExtraHealthTier()),
                "maxHealth", num(pam.getMaxHealth())));
        out.put("invalidReplacementOnFreshPlayer", freshReplacementProbe());
        return out;
    }

    private static Map<String, Object> freshReplacementProbe() {
        final GamePlayer rae = new GamePlayer(id(12), "Rae");
        final GameSession s = new GameSession("aa", List.of(rae));
        final boolean running = s.markRunning();
        rae.addGold(10_000L);
        final GameSession.PerkPurchaseResult r = s.tryBuyPerkReplacing(
                rae.getUuid(), PerkType.SPEED, PerkType.QUICK_FIRE);
        return obj(
                "name", "replacement-without-full-set",
                "markRunning", running,
                "result", perkResult(r),
                "ownedPerks", sortedPerkIds(rae),
                "gold", num(rae.getGold()));
    }

    private static Map<String, Object> perkStep(final String action, final GameSession s,
                                                final GamePlayer player, final PerkType perk,
                                                final Object targetMarker) {
        // targetMarker is a UUID only for the unknown-player probe; the
        // replacement target is parsed from the action's second argument.
        final UUID target = targetMarker instanceof UUID ? (UUID) targetMarker : player.getUuid();
        final GameSession.PerkPurchaseResult r;
        if (action.startsWith("tryBuyPerkReplacing(")) {
            final PerkType replaced = parseReplacement(action);
            r = s.tryBuyPerkReplacing(target, perk, replaced);
        } else {
            r = s.tryBuyPerk(target, perk);
        }
        return obj(
                "action", action,
                "result", perkResult(r),
                "ownedPerks", sortedPerkIds(player),
                "extraHealthTier", num(player.getExtraHealthTier()),
                "maxHealth", num(player.getMaxHealth()),
                "gold", num(player.getGold()));
    }

    private static PerkType parseReplacement(final String action) {
        // "tryBuyPerkReplacing(NEW, REPLACED)..." -> REPLACED is the second token.
        final int open = action.indexOf('(');
        final int comma = action.indexOf(',', open);
        final int close = action.indexOf(')', comma);
        final String token = action.substring(comma + 1, close).trim();
        return PerkType.byId(token.toLowerCase(Locale.ROOT));
    }

    private static Map<String, Object> perkResult(final GameSession.PerkPurchaseResult r) {
        return obj(
                "outcome", r.outcome().name(),
                "perk", r.perk() == null ? null : r.perk().getId(),
                "tier", num(r.tier()),
                "cost", num(r.cost()),
                "remainingGold", num(r.remainingGold()));
    }

    private static List<Object> sortedPerkIds(final GamePlayer p) {
        final List<String> ids = new ArrayList<>();
        for (final PerkType perk : p.getPerks()) {
            ids.add(perk.getId());
        }
        Collections.sort(ids);
        return new ArrayList<Object>(ids);
    }

    private static Map<String, Object> ultimateTable() {
        final List<Object> prices = new ArrayList<>();
        final List<Object> bonuses = new ArrayList<>();
        for (int count = 1; count <= 4; count++) {
            final List<Object> nextTierCosts = new ArrayList<>();
            long total = 0L;
            for (int tier = 0; tier < UltimatePerkRules.MAX_TIER; tier++) {
                final long cost = UltimatePerkRules.nextTierCost(count, tier);
                nextTierCosts.add(num(cost));
                total += cost;
            }
            prices.add(obj(
                    "playerCount", num(count),
                    "nextTierCosts", nextTierCosts,
                    "maxedCost", num(UltimatePerkRules.nextTierCost(count, UltimatePerkRules.MAX_TIER)),
                    "totalCost", num(total)));
            final List<Object> percents = new ArrayList<>();
            for (int tier = 0; tier <= UltimatePerkRules.MAX_TIER; tier++) {
                percents.add(num(UltimatePerkRules.bonusPercent(count, tier)));
            }
            bonuses.add(obj("playerCount", num(count), "bonusPercentByTier", percents));
        }
        return obj(
                "playerCountClamp", obj(
                        "negative", num(UltimatePerkRules.playerCount(-3)),
                        "zero", num(UltimatePerkRules.playerCount(0)),
                        "five", num(UltimatePerkRules.playerCount(5))),
                "priceRows", prices,
                "bonusRows", bonuses);
    }

    private static Map<String, Object> ultimateFlow() {
        final GamePlayer uma = new GamePlayer(id(13), "Uma");
        final GamePlayer ned = new GamePlayer(id(14), "Ned");
        final GamePlayer zoe = new GamePlayer(id(15), "Zoe");
        final GamePlayer ivy = new GamePlayer(id(16), "Ivy");
        final List<Object> steps = new ArrayList<>();
        final Map<String, Object> out = obj();
        out.put("name", "aa-ultimate-perk-flow");
        out.put("playerUuids", obj(
                "uma", uma.getUuid().toString(),
                "ned", ned.getUuid().toString(),
                "zoe", zoe.getUuid().toString(),
                "ivy", ivy.getUuid().toString()));

        // Official defaults: ULTIMATE PERK is disabled by the gameplay switch.
        final GameSession disabled = new GameSession("aa", List.of(uma));
        disabled.markRunning();
        final GameSession.PerkPurchaseResult disabledResult = disabled.tryBuyPerk(uma.getUuid(), PerkType.ULTIMATE);
        out.put("disabledByDefault", obj(
                "ultimateOptionEnabled", disabled.isGameplayOptionEnabled(GameplayOption.ULTIMATE_PERK),
                "result", perkResult(disabledResult),
                "gold", num(uma.getGold())));

        // Enabled session with four participants: price scales with live count.
        final GameSession s = new GameSession("aa", List.of(uma, ned, zoe, ivy));
        out.put("setUltimateOption", s.setGameplayOption(GameplayOption.ULTIMATE_PERK, true));
        out.put("ultimateOptionEnabled", s.isGameplayOptionEnabled(GameplayOption.ULTIMATE_PERK));
        steps.add(obj("action", "markRunning()", "result", s.markRunning(),
                "effectivePlayerCount", num(s.getEffectivePlayerCount()),
                "ultimateOptionEnabled", s.isGameplayOptionEnabled(GameplayOption.ULTIMATE_PERK)));

        steps.add(obj("action", "tryBuyPerk(ULTIMATE) [no armor, 0 gold]",
                "result", perkResult(s.tryBuyPerk(uma.getUuid(), PerkType.ULTIMATE)),
                "ownedPerks", sortedPerkIds(uma), "gold", num(uma.getGold())));

        uma.addGold(2_000_000L);
        steps.add(obj("action", "Uma.addGold(2000000)", "result", true,
                "ownedPerks", sortedPerkIds(uma), "gold", num(uma.getGold())));
        final List<Object> armorSteps = new ArrayList<>();
        for (int i = 0; i < ArmorTier.values().length; i++) {
            armorSteps.add(armorStep("tryBuyNextArmor(Uma) [step " + (i + 1) + "]", s, uma.getUuid(), uma));
        }
        steps.add(obj("action", "tryBuyNextArmor(Uma) x7 -> full diamond",
                "armorTier", tierId(uma), "fullDiamondArmor", uma.hasFullDiamondArmor(),
                "gold", num(uma.getGold()), "armorSteps", armorSteps));

        for (int tier = 1; tier <= UltimatePerkRules.MAX_TIER; tier++) {
            steps.add(obj("action", "tryBuyPerk(ULTIMATE) [tier " + tier + "]",
                    "result", perkResult(s.tryBuyPerk(uma.getUuid(), PerkType.ULTIMATE)),
                    "ownedPerks", sortedPerkIds(uma),
                    "ultimateTier", num(uma.getUltimatePerkTier()),
                    "gold", num(uma.getGold())));
        }
        steps.add(obj("action", "tryBuyPerk(ULTIMATE) [maxed]",
                "result", perkResult(s.tryBuyPerk(uma.getUuid(), PerkType.ULTIMATE)),
                "ownedPerks", sortedPerkIds(uma),
                "ultimateTier", num(uma.getUltimatePerkTier()),
                "gold", num(uma.getGold())));

        // Damage multiplier scales with the live non-quit participant count.
        final List<Object> damageRows = new ArrayList<>();
        damageRows.add(obj("activePlayers", num(s.getEffectivePlayerCount()),
                "multiplier", num(s.getOutgoingDamageMultiplier(uma.getUuid()))));
        ned.markQuit();
        damageRows.add(obj("activePlayers", num(s.getEffectivePlayerCount()),
                "multiplier", num(s.getOutgoingDamageMultiplier(uma.getUuid()))));
        zoe.markQuit();
        damageRows.add(obj("activePlayers", num(s.getEffectivePlayerCount()),
                "multiplier", num(s.getOutgoingDamageMultiplier(uma.getUuid()))));
        ivy.markQuit();
        damageRows.add(obj("activePlayers", num(s.getEffectivePlayerCount()),
                "multiplier", num(s.getOutgoingDamageMultiplier(uma.getUuid()))));
        steps.add(obj("action", "quit participants one by one (Ned, Zoe, Ivy)", "result", true,
                "damageMultiplierRows", damageRows));

        out.put("steps", steps);
        out.put("final", obj(
                "gold", num(uma.getGold()),
                "ownedPerks", sortedPerkIds(uma),
                "ultimateTier", num(uma.getUltimatePerkTier()),
                "effectivePlayerCount", num(s.getEffectivePlayerCount()),
                "outgoingDamageMultiplier", num(s.getOutgoingDamageMultiplier(uma.getUuid()))));
        return out;
    }

    private static List<Object> weaponTable() {
        final List<Object> rows = new ArrayList<>();
        // AA 27-form catalog only; map-only Standard30 forms (Sniper) are not
        // part of the frozen R0-04 baseline.
        for (final WeaponType type : WeaponType.aaEntries()) {
            final WeaponType next = type.nextUpgrade();
            rows.add(obj(
                    "id", type.getId(),
                    "displayName", type.getDisplayName(),
                    "family", type.getFamily().getId(),
                    "damage", num(type.getDamage()),
                    "pellets", num(type.getPellets()),
                    "hitGold", num(type.getHitGold()),
                    "magazineSize", num(type.getMagazineSize()),
                    "reserveAmmo", num(type.getReserveAmmo()),
                    "fireIntervalMillis", num(type.getFireIntervalMillis()),
                    "reloadMillis", num(type.getReloadMillis()),
                    "melee", type.isMelee(),
                    "firearm", type.isFirearm(),
                    "infiniteAmmo", type.isInfiniteAmmo(),
                    "upgradeLevel", num(type.getUpgradeLevel()),
                    "upgradeCost", num(type.getUpgradeCost()),
                    "nextUpgrade", next == null ? null : next.getId(),
                    "shopWeapon", WeaponShopRules.isShopWeapon(type)));
        }
        return rows;
    }

    private static Map<String, Object> weaponFlow() {
        final GamePlayer wes = new GamePlayer(id(21), "Wes");
        final GameSession s = new GameSession("aa", List.of(wes));
        final List<Object> steps = new ArrayList<>();
        final Map<String, Object> out = obj();
        out.put("name", "aa-weapon-shop-and-ultimate-machine-flow");
        out.put("playerUuid", wes.getUuid().toString());
        out.put("initialOwnedWeapons", new ArrayList<Object>(ownedWeaponIds(wes)));

        steps.add(weaponStep("tryBuyWeapon(null, 500) [COUNTDOWN]", s.tryBuyWeapon(wes.getUuid(), null, 500L), wes));
        steps.add(weaponStep("tryBuyWeapon(RIFLE_ULTIMATE, 500) [COUNTDOWN]",
                s.tryBuyWeapon(wes.getUuid(), WeaponType.RIFLE_ULTIMATE, 500L), wes));
        steps.add(weaponStep("tryBuyWeapon(KNIFE, 500) [COUNTDOWN]",
                s.tryBuyWeapon(wes.getUuid(), WeaponType.KNIFE, 500L), wes));
        steps.add(weaponStep("tryBuyWeapon(RIFLE, -1) [COUNTDOWN]",
                s.tryBuyWeapon(wes.getUuid(), WeaponType.RIFLE, -1L), wes));
        steps.add(weaponStep("tryBuyWeapon(RIFLE, 500) [COUNTDOWN]",
                s.tryBuyWeapon(wes.getUuid(), WeaponType.RIFLE, 500L), wes));
        steps.add(obj("action", "markRunning()", "result", s.markRunning(),
                "gold", num(wes.getGold()), "ownedWeapons", new ArrayList<Object>(ownedWeaponIds(wes))));
        steps.add(weaponStep("tryBuyWeapon(RIFLE, 500) [unknown player]",
                s.tryBuyWeapon(id(999), WeaponType.RIFLE, 500L), wes));
        steps.add(weaponStep("tryBuyWeapon(FLAMETHROWER, 500) [0 gold]",
                s.tryBuyWeapon(wes.getUuid(), WeaponType.FLAMETHROWER, 500L), wes));
        wes.addGold(3000L);
        steps.add(obj("action", "Wes.addGold(3000)", "result", true,
                "gold", num(wes.getGold()), "ownedWeapons", new ArrayList<Object>(ownedWeaponIds(wes))));
        steps.add(weaponStep("tryBuyWeapon(RIFLE, 500) [base Rifle state already owned]",
                s.tryBuyWeapon(wes.getUuid(), WeaponType.RIFLE, 500L), wes));
        steps.add(weaponStep("tryBuyWeapon(FLAMETHROWER, 500)",
                s.tryBuyWeapon(wes.getUuid(), WeaponType.FLAMETHROWER, 500L), wes));

        steps.add(upgradeStep("tryUpgradeWeapon(RIFLE)", s.tryUpgradeWeapon(wes.getUuid(), WeaponType.RIFLE), wes));
        steps.add(upgradeStep("tryUpgradeWeapon(RIFLE_ULTIMATE) [max tier]",
                s.tryUpgradeWeapon(wes.getUuid(), WeaponType.RIFLE_ULTIMATE), wes));
        steps.add(upgradeStep("tryUpgradeWeapon(KNIFE) [not upgradable]",
                s.tryUpgradeWeapon(wes.getUuid(), WeaponType.KNIFE), wes));
        steps.add(upgradeStep("tryUpgradeWeapon(null) [invalid]",
                s.tryUpgradeWeapon(wes.getUuid(), null), wes));
        steps.add(upgradeStep("tryUpgradeWeapon(RIFLE, unknown player)",
                s.tryUpgradeWeapon(id(999), WeaponType.RIFLE), wes));
        steps.add(upgradeStep("tryUpgradeWeapon(GOLD_DIGGER) [500 gold]",
                s.tryUpgradeWeapon(wes.getUuid(), WeaponType.GOLD_DIGGER), wes));
        wes.addGold(500L);
        steps.add(obj("action", "Wes.addGold(500)", "result", true, "gold", num(wes.getGold()),
                "ownedWeapons", new ArrayList<Object>(ownedWeaponIds(wes))));
        steps.add(upgradeStep("tryUpgradeWeapon(GOLD_DIGGER) [1000 gold]",
                s.tryUpgradeWeapon(wes.getUuid(), WeaponType.GOLD_DIGGER), wes));
        wes.addGold(500L);
        steps.add(obj("action", "Wes.addGold(500)", "result", true, "gold", num(wes.getGold()),
                "ownedWeapons", new ArrayList<Object>(ownedWeaponIds(wes))));
        steps.add(upgradeStep("tryUpgradeWeapon(GOLD_DIGGER) [1500 gold]",
                s.tryUpgradeWeapon(wes.getUuid(), WeaponType.GOLD_DIGGER), wes));

        out.put("steps", steps);
        out.put("final", obj(
                "gold", num(wes.getGold()),
                "ownedWeapons", new ArrayList<Object>(ownedWeaponIds(wes)),
                "rifleUltimateMagazine", num(wes.getWeapon(WeaponType.RIFLE_ULTIMATE).getAmmoInMagazine()),
                "rifleUltimateReserve", num(wes.getWeapon(WeaponType.RIFLE_ULTIMATE).getReserveAmmo()),
                "flamethrowerMagazine", num(wes.getWeapon(WeaponType.FLAMETHROWER).getAmmoInMagazine()),
                "goldDiggerIMagazine", num(wes.getWeapon(WeaponType.GOLD_DIGGER_I).getAmmoInMagazine())));
        return out;
    }

    private static Map<String, Object> weaponStep(final String action, final GameSession.WeaponPurchaseResult r,
                                                  final GamePlayer player) {
        return obj(
                "action", action,
                "result", obj(
                        "outcome", r.outcome().name(),
                        "weapon", r.weapon() == null ? null : r.weapon().getId(),
                        "cost", num(r.cost()),
                        "remainingGold", num(r.remainingGold())),
                "gold", num(player.getGold()),
                "ownedWeapons", new ArrayList<Object>(ownedWeaponIds(player)));
    }

    private static Map<String, Object> upgradeStep(final String action, final GameSession.UpgradeResult r,
                                                   final GamePlayer player) {
        return obj(
                "action", action,
                "result", obj(
                        "outcome", r.outcome().name(),
                        "previous", r.previous() == null ? null : r.previous().getId(),
                        "upgraded", r.upgraded() == null ? null : r.upgraded().getId(),
                        "cost", num(r.cost()),
                        "remainingGold", num(r.remainingGold())),
                "gold", num(player.getGold()),
                "ownedWeapons", new ArrayList<Object>(ownedWeaponIds(player)));
    }

    private static Map<String, Object> ammoRefillTable() {
        final List<Object> byRound = new ArrayList<>();
        for (final int round : new int[]{-5, 0, 1, 20, 21, 40, 41, 60, 100, 105}) {
            byRound.add(obj(
                    "round", num(round),
                    "cost", num(AmmoRefillRules.costForRound(round)),
                    "priceLabel", AmmoRefillRules.priceLabel(round)));
        }
        final List<Object> eligibility = new ArrayList<>();
        for (final WeaponType type : WeaponType.aaEntries()) {
            eligibility.add(obj("id", type.getId(), "eligible", AmmoRefillRules.isEligible(type)));
        }
        return obj(
                "byRound", byRound,
                "earlyLastRound", num(AmmoRefillRules.EARLY_LAST_ROUND),
                "midLastRound", num(AmmoRefillRules.MID_LAST_ROUND),
                "earlyRoundCost", num(AmmoRefillRules.EARLY_ROUND_COST),
                "midRoundCost", num(AmmoRefillRules.MID_ROUND_COST),
                "lateRoundCost", num(AmmoRefillRules.LATE_ROUND_COST),
                "weaponShopRefillCost", num(AmmoRefillRules.WEAPON_SHOP_REFILL_COST),
                "weaponEligibility", eligibility);
    }

    private static List<Object> teamServiceTable() {
        final List<Object> rows = new ArrayList<>();
        for (final TeamService service : TeamService.values()) {
            rows.add(obj(
                    "id", service.getId(),
                    "displayName", service.getDisplayName(),
                    "baseCost", num(service.getBaseCost())));
        }
        return rows;
    }

    private static Map<String, Object> teamServiceFlow() {
        final GamePlayer drew = new GamePlayer(id(22), "Drew");
        final GameSession s = new GameSession("aa", List.of(drew));
        final List<Object> steps = new ArrayList<>();
        final Map<String, Object> out = obj();
        out.put("name", "aa-team-machine-flow");
        out.put("playerUuid", drew.getUuid().toString());

        steps.add(obj("action", "tryUseTeamService(DRAGONS_WRATH) [COUNTDOWN]",
                "result", teamResult(s.tryUseTeamService(drew.getUuid(), TeamService.DRAGONS_WRATH)),
                "gold", num(drew.getGold()), "dragonsWrathUses", num(s.getDragonsWrathUses())));
        steps.add(obj("action", "markRunning()", "result", s.markRunning(),
                "dragonsWrathCost", num(s.getDragonsWrathCost()), "gold", num(drew.getGold())));
        steps.add(obj("action", "tryUseTeamService(null) [invalid]",
                "result", teamResult(s.tryUseTeamService(drew.getUuid(), null)),
                "gold", num(drew.getGold())));
        drew.addGold(10_000L);
        steps.add(obj("action", "Drew.addGold(10000)", "result", true, "gold", num(drew.getGold())));
        steps.add(obj("action", "tryUseTeamService(unknown, AMMO_SUPPLY)",
                "result", teamResult(s.tryUseTeamService(id(999), TeamService.AMMO_SUPPLY)),
                "gold", num(drew.getGold())));
        steps.add(obj("action", "tryUseTeamService(FULL_REVIVE) [nobody downed]",
                "result", teamResult(s.tryUseTeamService(drew.getUuid(), TeamService.FULL_REVIVE)),
                "gold", num(drew.getGold())));
        steps.add(obj("action", "tryUseTeamService(DRAGONS_WRATH) [use 1]",
                "result", teamResult(s.tryUseTeamService(drew.getUuid(), TeamService.DRAGONS_WRATH)),
                "gold", num(drew.getGold()), "dragonsWrathUses", num(s.getDragonsWrathUses()),
                "nextDragonsWrathCost", num(s.getDragonsWrathCost())));
        steps.add(obj("action", "tryUseTeamService(DRAGONS_WRATH) [use 2]",
                "result", teamResult(s.tryUseTeamService(drew.getUuid(), TeamService.DRAGONS_WRATH)),
                "gold", num(drew.getGold()), "dragonsWrathUses", num(s.getDragonsWrathUses()),
                "nextDragonsWrathCost", num(s.getDragonsWrathCost())));
        steps.add(obj("action", "tryUseTeamService(DRAGONS_WRATH) [use 3, insufficient]",
                "result", teamResult(s.tryUseTeamService(drew.getUuid(), TeamService.DRAGONS_WRATH)),
                "gold", num(drew.getGold()), "dragonsWrathUses", num(s.getDragonsWrathUses()),
                "nextDragonsWrathCost", num(s.getDragonsWrathCost())));
        steps.add(obj("action", "tryUseTeamService(AMMO_SUPPLY)",
                "result", teamResult(s.tryUseTeamService(drew.getUuid(), TeamService.AMMO_SUPPLY)),
                "gold", num(drew.getGold()), "dragonsWrathUses", num(s.getDragonsWrathUses())));

        out.put("steps", steps);
        out.put("final", obj("gold", num(drew.getGold()),
                "dragonsWrathUses", num(s.getDragonsWrathUses()),
                "dragonsWrathCost", num(s.getDragonsWrathCost())));
        return out;
    }

    private static Map<String, Object> teamResult(final GameSession.TeamServiceResult r) {
        final List<Object> revived = new ArrayList<>();
        for (final UUID uuid : r.revivedPlayers()) {
            revived.add(uuid.toString());
        }
        return obj(
                "outcome", r.outcome().name(),
                "service", r.service() == null ? null : r.service().getId(),
                "cost", num(r.cost()),
                "remainingGold", num(r.remainingGold()),
                "revivedPlayers", revived);
    }

    // ------------------------------------------------------------------
    // (d) HUD / localized text outputs
    // ------------------------------------------------------------------

    private static Map<String, Object> buildHudText() {
        final Map<String, Object> out = obj();

        // ---- sidebar non-alive status labels ----
        final List<Object> sidebar = new ArrayList<>();
        for (final boolean chinese : new boolean[]{false, true}) {
            for (final boolean dead : new boolean[]{false, true}) {
                for (final boolean downed : new boolean[]{false, true}) {
                    for (final boolean quit : new boolean[]{false, true}) {
                        sidebar.add(obj(
                                "chinese", chinese, "dead", dead, "downed", downed, "quit", quit,
                                "label", SidebarPlayerStatus.label(chinese, dead, downed, quit)));
                    }
                }
            }
        }
        out.put("sidebarStatus", sidebar);

        // ---- tab-list display names ----
        final List<Object> tab = new ArrayList<>();
        final String[] tabNames = {"Ice_Axe", "Ice_Axe", "Ice_Axe", "", "玩家", null};
        final int[] tabKills = {12, 0, -3, 5, 7, 0};
        for (int i = 0; i < tabNames.length; i++) {
            tab.add(obj(
                    "name", tabNames[i],
                    "kills", num(tabKills[i]),
                    "displayName", TabDisplayName.tabDisplayName(tabNames[i], tabKills[i]),
                    "clampedKills", num(TabDisplayName.clampedKills(tabKills[i]))));
        }
        out.put("tabDisplayName", obj(
                "cases", tab,
                "plainNameNull", TabDisplayName.plainName(null),
                "plainNameNormal", TabDisplayName.plainName("Ice_Axe")));

        // ---- language selection ----
        final List<Object> locales = new ArrayList<>();
        locales.add(obj("locale", "zh_CN", "language", TextLang.languageFor(Locale.SIMPLIFIED_CHINESE)));
        locales.add(obj("locale", "zh_TW", "language", TextLang.languageFor(Locale.TRADITIONAL_CHINESE)));
        locales.add(obj("locale", "en_US", "language", TextLang.languageFor(Locale.US)));
        locales.add(obj("locale", "en_GB", "language", TextLang.languageFor(Locale.UK)));
        locales.add(obj("locale", "ja_JP", "language", TextLang.languageFor(Locale.JAPAN)));
        locales.add(obj("locale", null, "language", TextLang.languageFor(null)));
        out.put("languageForLocale", locales);

        final List<Object> normalized = new ArrayList<>();
        for (final String tag : new String[]{"en", "EN", "zh", "ZH", "zh_CN", "zh-TW", "zh-Hans",
                "fr", "", "   ", "zhx", null}) {
            normalized.add(obj(
                    "tag", tag,
                    "normalize", TextLang.normalize(tag),
                    "isChinese", TextLang.isChinese(tag),
                    "pick", TextLang.pick(tag, "E", "Z")));
        }
        out.put("normalizeLanguage", normalized);
        out.put("formatProbe", obj(
                "en", TextLang.fmt("en", "Hello {0}, round {1} / {2}", "你好 {0}，第 {1} 回合 / {2}", "Ada", 7),
                "zh", TextLang.fmt("zh", "Hello {0}, round {1} / {2}", "你好 {0}，第 {1} 回合 / {2}", "Ada", 7),
                "missingArg", TextLang.format("{0} and {9}", "x"),
                "nullPattern", TextLang.format(null, "x")));

        out.put("intro", buildIntroText());
        out.put("mapInterface", buildMapInterfaceText());
        out.put("gameFeedback", buildGameFeedbackText());
        out.put("textNames", buildTextNames());
        out.put("holograms", buildHologramTable());
        return out;
    }

    private static Map<String, Object> buildIntroText() {
        final Map<String, Object> intro = obj();
        intro.put("title", obj("en", GameIntroText.title("en"), "zh", GameIntroText.title("zh")));
        intro.put("lobbyHeader", obj("en", GameIntroText.lobbyHeader("en"), "zh", GameIntroText.lobbyHeader("zh")));
        intro.put("bossBarText", obj("en", GameIntroText.bossBarText("en"), "zh", GameIntroText.bossBarText("zh")));
        intro.put("quotes", obj(
                "en", new ArrayList<Object>(GameIntroText.quotes("en")),
                "zh", new ArrayList<Object>(GameIntroText.quotes("zh"))));

        final List<Object> quoteFor = new ArrayList<>();
        for (final int index : new int[]{0, 1, 2, 3, 4, -1, -2}) {
            quoteFor.add(obj(
                    "index", num(index),
                    "en", GameIntroText.quoteFor("en", index),
                    "zh", GameIntroText.quoteFor("zh", index)));
        }
        intro.put("quoteFor", quoteFor);

        intro.put("waitingLobbyBodyLines", obj(
                "en", new ArrayList<Object>(GameIntroText.waitingLobbyBodyLines(
                        "en", "12/19/26", "aa", "Alien Arcadium", 4, 4, 17)),
                "zh", new ArrayList<Object>(GameIntroText.waitingLobbyBodyLines(
                        "zh", "12/19/26", "aa", "Alien Arcadium", 1, 4, 20))));

        final List<Object> mapNames = new ArrayList<>();
        final String[][] mapNameCases = {
                {"en", "aa", "Alien Arcadium"},
                {"zh", "aa", "Alien Arcadium"},
                {"zh", "deadend", "Dead End"},
                {"zh", "prison", "Prison"},
                {"zh", "aa", null},
                {"en", "aa", null}
        };
        for (final String[] c : mapNameCases) {
            mapNames.add(obj(
                    "lang", c[0], "mapId", c[1], "displayName", c[2],
                    "result", GameIntroText.mapNameFor(c[0], c[1], c[2])));
        }
        intro.put("mapNameFor", mapNames);

        final List<Object> starts = new ArrayList<>();
        final Object[][] startCases = {
                {"en", 30}, {"en", 20}, {"en", 5}, {"en", 1},
                {"zh", 30}, {"zh", 20}, {"zh", 5}, {"zh", 0}, {"zh", -3}
        };
        for (final Object[] c : startCases) {
            starts.add(obj(
                    "lang", c[0], "seconds", num((Integer) c[1]),
                    "text", GameIntroText.startBroadcast((String) c[0], (Integer) c[1])));
        }
        intro.put("startBroadcast", starts);

        final List<Object> schedules = new ArrayList<>();
        for (final int seconds : new int[]{30, 60, 20, 15, 10, 7, 5, 3, 1, 0, -5}) {
            schedules.add(obj(
                    "seconds", num(seconds),
                    "schedule", intList(GameIntroText.countdownAnnouncementSchedule(seconds))));
        }
        intro.put("countdownAnnouncementSchedule", schedules);

        final List<Object> timings = new ArrayList<>();
        for (final int seconds : new int[]{30, 5, 4, 3, 2, 1, 0, -5}) {
            final GameIntroText.TitleTiming t = GameIntroText.introTitleTiming(seconds);
            timings.add(obj(
                    "seconds", num(seconds),
                    "fadeInMillis", num(t.fadeInMillis()),
                    "stayMillis", num(t.stayMillis()),
                    "fadeOutMillis", num(t.fadeOutMillis()),
                    "totalMillis", num(t.totalMillis())));
        }
        intro.put("introTitleTiming", timings);

        final List<Object> tickProbes = new ArrayList<>();
        for (final int left : new int[]{6, 5, 1, 0, -1}) {
            tickProbes.add(obj(
                    "secondsLeft", num(left),
                    "tickSound", GameIntroText.isCountdownTickSoundSecond(left),
                    "announce", GameIntroText.isCountdownAnnouncementSecond(left)));
        }
        intro.put("countdownProbes", tickProbes);
        intro.put("constants", obj(
                "quoteCount", num(GameIntroText.quoteCount()),
                "countdownTickLastSeconds", num(GameIntroText.COUNTDOWN_TICK_SOUND_LAST_SECONDS),
                "introTitleFadeInMillis", num(GameIntroText.INTRO_TITLE_FADE_IN_MILLIS),
                "introTitleStayMillis", num(GameIntroText.INTRO_TITLE_STAY_MILLIS),
                "introTitleFadeOutMillis", num(GameIntroText.INTRO_TITLE_FADE_OUT_MILLIS),
                "introTitleTotalMillis", num(GameIntroText.INTRO_TITLE_TOTAL_MILLIS),
                "countdownAnnounceSeconds", intList(GameIntroText.COUNTDOWN_ANNOUNCE_SECONDS)));
        return intro;
    }

    private static Map<String, Object> buildMapInterfaceText() {
        final Map<String, Object> mi = obj();
        final List<Object> hints = new ArrayList<>();
        for (final ComponentType type : ComponentType.values()) {
            hints.add(obj(
                    "type", type.getId(),
                    "en", MapInterfaceText.componentHint(type, "en"),
                    "zh", MapInterfaceText.componentHint(type, "zh")));
        }
        mi.put("componentHints", hints);

        mi.put("prompts", obj(
                "en", obj(
                        "door", MapInterfaceText.doorPrompt("en"),
                        "window", MapInterfaceText.windowPrompt("en"),
                        "repairing", MapInterfaceText.repairing("en"),
                        "repairStoppedOutOfRange", MapInterfaceText.repairStoppedOutOfRange("en"),
                        "repairStoppedSneak", MapInterfaceText.repairStoppedSneak("en"),
                        "windowFullyRepaired", MapInterfaceText.windowFullyRepaired("en"),
                        "repairBlockedByEnemies", MapInterfaceText.repairBlockedByEnemies("en")),
                "zh", obj(
                        "door", MapInterfaceText.doorPrompt("zh"),
                        "window", MapInterfaceText.windowPrompt("zh"),
                        "repairing", MapInterfaceText.repairing("zh"),
                        "repairStoppedOutOfRange", MapInterfaceText.repairStoppedOutOfRange("zh"),
                        "repairStoppedSneak", MapInterfaceText.repairStoppedSneak("zh"),
                        "windowFullyRepaired", MapInterfaceText.windowFullyRepaired("zh"),
                        "repairBlockedByEnemies", MapInterfaceText.repairBlockedByEnemies("zh"))));

        final List<Object> roundTitles = new ArrayList<>();
        for (final int round : new int[]{1, 3, 20, 41, 105}) {
            roundTitles.add(obj(
                    "round", num(round),
                    "en", MapInterfaceText.roundTitle(round, "en"),
                    "zh", MapInterfaceText.roundTitle(round, "zh")));
        }
        mi.put("roundTitle", roundTitles);
        mi.put("gameOverTitle", obj(
                "en", MapInterfaceText.gameOverTitle("en"),
                "zh", MapInterfaceText.gameOverTitle("zh")));
        final List<Object> subtitles = new ArrayList<>();
        for (final int round : new int[]{1, 17, 105}) {
            subtitles.add(obj(
                    "round", num(round),
                    "en", MapInterfaceText.gameOverSubtitle(round, "en"),
                    "zh", MapInterfaceText.gameOverSubtitle(round, "zh")));
        }
        mi.put("gameOverSubtitle", subtitles);
        final List<Object> isChinese = new ArrayList<>();
        for (final String lang : new String[]{"en", "EN", "zh", "ZH", "zh_CN", "", "fr", null}) {
            isChinese.add(obj("lang", lang, "isChinese", MapInterfaceText.isChinese(lang)));
        }
        mi.put("isChinese", isChinese);
        return mi;
    }

    private static List<Object> buildGameFeedbackText() {
        final List<Object> rows = new ArrayList<>();
        for (final String lang : new String[]{"en", "zh"}) {
            final GameFeedbackText.OutOfAmmoParts parts = GameFeedbackText.outOfAmmoParts(lang);
            rows.add(obj(
                    "lang", lang,
                    "notEnoughGold", GameFeedbackText.notEnoughGold(lang),
                    "outOfAmmoFull", GameFeedbackText.outOfAmmoFull(lang),
                    "outOfAmmoParts", obj(
                            "prefix", parts.prefix(),
                            "maxAmmo", parts.maxAmmo(),
                            "powerUp", parts.powerUp(),
                            "middle", parts.middle(),
                            "wallShop", parts.wallShop(),
                            "suffix", parts.suffix()),
                    "goldLine", GameFeedbackText.goldLine(lang, 50L, false),
                    "goldLineCritical", GameFeedbackText.goldLine(lang, 50L, true),
                    "goldLineSource", GameFeedbackText.goldLine(lang, 50L, false,
                            GameFeedbackText.lightningRodSource(lang)),
                    "goldLineCriticalSource", GameFeedbackText.goldLine(lang, 120L, true, "Rifle"),
                    "goldLineNegative", GameFeedbackText.goldLine(lang, -5L, false),
                    "weaponPurchaseLine", GameFeedbackText.weaponPurchaseLine("Flamethrower", lang),
                    "ammoRefillLine", GameFeedbackText.ammoRefillLine("Rifle", lang),
                    "armorPurchaseLine", GameFeedbackText.armorPurchaseLine("Leather Armor", lang),
                    "ultimateUpgradeTargetSingle",
                    GameFeedbackText.ultimateUpgradeTarget(WeaponType.RIFLE_ULTIMATE, lang),
                    "ultimateUpgradeTargetDoubleBarrel",
                    GameFeedbackText.ultimateUpgradeTarget(WeaponType.DOUBLE_BARREL_SHOTGUN_II, lang),
                    "ultimateUpgradeTargetGoldDigger",
                    GameFeedbackText.ultimateUpgradeTarget(WeaponType.GOLD_DIGGER_III, lang),
                    "ultimateUpgradeLine",
                    GameFeedbackText.ultimateUpgradeLine(WeaponType.RIFLE, WeaponType.RIFLE_ULTIMATE, lang),
                    "ultimateUpgradeLineGoldDigger",
                    GameFeedbackText.ultimateUpgradeLine(WeaponType.GOLD_DIGGER, WeaponType.GOLD_DIGGER_I, lang),
                    "lightningRodStrikeLineSingle", GameFeedbackText.lightningRodStrikeLine(1, "Worm", lang),
                    "lightningRodStrikeLineMulti", GameFeedbackText.lightningRodStrikeLine(3, "Zombie", lang),
                    "lightningRodTargetWorm",
                    GameFeedbackText.lightningRodTargetName(ZombieKind.WORM_ZOMBIE, "x", lang),
                    "lightningRodTargetKind", GameFeedbackText.lightningRodTargetName(ZombieKind.ALIEN, "x", lang),
                    "lightningRodTargetFallback", GameFeedbackText.lightningRodTargetName(null, "Walker", lang),
                    "lightningRodTargetUnknown", GameFeedbackText.lightningRodTargetName(null, null, lang)));
        }
        return rows;
    }

    private static Map<String, Object> buildTextNames() {
        final Map<String, Object> tn = obj();

        final List<Object> weapons = new ArrayList<>();
        for (final WeaponType type : WeaponType.aaEntries()) {
            weapons.add(obj(
                    "id", type.getId(),
                    "en", TextNames.weapon(type, "en"),
                    "zh", TextNames.weapon(type, "zh")));
        }
        tn.put("weapons", weapons);

        final List<Object> families = new ArrayList<>();
        for (final WeaponFamily family : WeaponFamily.aaFamilies()) {
            families.add(obj(
                    "id", family.getId(),
                    "en", TextNames.weaponFamily(family, "en"),
                    "zh", TextNames.weaponFamily(family, "zh")));
        }
        tn.put("weaponFamilies", families);

        final List<Object> perks = new ArrayList<>();
        for (final PerkType perk : PerkType.aaValues()) {
            perks.add(obj(
                    "id", perk.getId(),
                    "en", TextNames.perk(perk, "en"),
                    "zh", TextNames.perk(perk, "zh"),
                    "descriptionEn", TextNames.perkDescription(perk, "en"),
                    "descriptionZh", TextNames.perkDescription(perk, "zh")));
        }
        tn.put("perks", perks);

        final List<Object> skills = new ArrayList<>();
        for (final SkillType skill : SkillType.values()) {
            skills.add(obj(
                    "id", skill.getId(),
                    "en", TextNames.skill(skill, "en"),
                    "zh", TextNames.skill(skill, "zh")));
        }
        tn.put("skills", skills);

        final List<Object> armor = new ArrayList<>();
        for (final ArmorTier tier : ArmorTier.values()) {
            armor.add(obj(
                    "id", tier.getId(),
                    "en", TextNames.armor(tier, "en"),
                    "zh", TextNames.armor(tier, "zh"),
                    "purchaseEn", TextNames.armorPurchase(tier, "en"),
                    "purchaseZh", TextNames.armorPurchase(tier, "zh")));
        }
        tn.put("armor", armor);

        final List<Object> powerUps = new ArrayList<>();
        for (final PowerUpType type : PowerUpType.values()) {
            powerUps.add(obj(
                    "id", type.getId(),
                    "en", TextNames.powerUp(type, "en"),
                    "zh", TextNames.powerUp(type, "zh")));
        }
        tn.put("powerUps", powerUps);

        final List<Object> teamServices = new ArrayList<>();
        for (final TeamService service : TeamService.values()) {
            teamServices.add(obj(
                    "id", service.getId(),
                    "en", TextNames.teamService(service, "en"),
                    "zh", TextNames.teamService(service, "zh")));
        }
        tn.put("teamServices", teamServices);

        final List<Object> zombies = new ArrayList<>();
        for (final ZombieKind kind : ZombieKind.values()) {
            zombies.add(obj(
                    "id", kind.id(),
                    "en", TextNames.zombie(kind, "en"),
                    "zh", TextNames.zombie(kind, "zh")));
        }
        tn.put("zombies", zombies);

        final List<Object> areas = new ArrayList<>();
        for (final String area : new String[]{"Park Entrance", "Bumper Cars", "Ferris Wheel",
                "Roller Coaster", "Unknown", "Custom Room", "", null}) {
            areas.add(obj(
                    "area", area,
                    "en", TextNames.area(area, "en"),
                    "zh", TextNames.area(area, "zh")));
        }
        tn.put("areas", areas);
        return tn;
    }

    private static Map<String, Object> buildHologramTable() {
        final Map<String, Object> h = obj();
        final List<Object> byType = new ArrayList<>();
        for (final ComponentType type : ComponentType.values()) {
            final ComponentDefinition def = hologramDefinition(type);
            byType.add(obj(
                    "type", type.getId(),
                    "en", hologram(ComponentHologramText.hologram(def, null, 0, 1, false, "en")),
                    "zh", hologram(ComponentHologramText.hologram(def, null, 0, 1, false, "zh")),
                    "legacyText", ComponentHologramText.text(def, ArmorTier.IRON_SET, 0, 60)));
        }
        h.put("byType", byType);

        // Ammo Refill follows the round bracket.
        final List<Object> ammoRows = new ArrayList<>();
        for (final int round : new int[]{0, 1, 20, 21, 40, 41, 60, 105}) {
            final ComponentDefinition def = hologramDefinition(ComponentType.AMMO_REFILL);
            ammoRows.add(obj(
                    "round", num(round),
                    "en", hologram(ComponentHologramText.hologram(def, null, 0, round, false, "en")),
                    "zh", hologram(ComponentHologramText.hologram(def, null, 0, round, false, "zh"))));
        }
        h.put("ammoRefillByRound", ammoRows);

        // Armor shop follows the nearest player's next ladder tier.
        final List<Object> armorRows = new ArrayList<>();
        final ArmorTier[] armorStates = {null, ArmorTier.LEATHER_SET, ArmorTier.GOLD_SET, ArmorTier.IRON_SET,
                ArmorTier.DIAMOND_BOOTS, ArmorTier.DIAMOND_HELMET, ArmorTier.DIAMOND_LEGGINGS,
                ArmorTier.DIAMOND_CHESTPLATE};
        for (final ArmorTier tier : armorStates) {
            final ComponentDefinition def = hologramDefinition(ComponentType.ARMOR_SHOP);
            armorRows.add(obj(
                    "armorTier", tier == null ? null : tier.getId(),
                    "en", hologram(ComponentHologramText.hologram(def, tier, 0, 1, false, "en")),
                    "zh", hologram(ComponentHologramText.hologram(def, tier, 0, 1, false, "zh"))));
        }
        h.put("armorShopByTier", armorRows);

        // Perk machine: Extra Health tiers + a normal single-tier perk.
        final List<Object> perkRows = new ArrayList<>();
        for (final int tier : new int[]{0, 1, 2, 5, 9, 10}) {
            final ComponentDefinition def = hologramDefinition(ComponentType.PERK_MACHINE, "extra_health", "");
            perkRows.add(obj(
                    "perkId", "extra_health", "extraHealthTier", num(tier),
                    "en", hologram(ComponentHologramText.hologram(def, null, tier, 1, false, "en")),
                    "zh", hologram(ComponentHologramText.hologram(def, null, tier, 1, false, "zh"))));
        }
        final ComponentDefinition speedDef = hologramDefinition(ComponentType.PERK_MACHINE, "speed", "");
        perkRows.add(obj(
                "perkId", "speed", "extraHealthTier", num(0),
                "en", hologram(ComponentHologramText.hologram(speedDef, null, 0, 1, false, "en")),
                "zh", hologram(ComponentHologramText.hologram(speedDef, null, 0, 1, false, "zh"))));
        h.put("perkMachine", perkRows);

        // Weapon shop: every valid shop weapon, owned vs not owned, both languages.
        final List<Object> weaponRows = new ArrayList<>();
        for (final WeaponType type : WeaponType.aaEntries()) {
            if (!WeaponShopRules.isShopWeapon(type)) {
                continue;
            }
            final ComponentDefinition def = new ComponentDefinition(
                    "hologram_weapon_shop_" + type.getId(), ComponentType.WEAPON_SHOP,
                    "Weapon Shop", new BlockPos(0, 64, 0), "", type.getId(), 500L, 0, 0.0,
                    List.of(), false, true, "");
            weaponRows.add(obj(
                    "weapon", type.getId(),
                    "notOwnedEn", hologram(ComponentHologramText.hologram(def, null, 0, 1, false, "en")),
                    "ownedEn", hologram(ComponentHologramText.hologram(def, null, 0, 1, true, "en")),
                    "notOwnedZh", hologram(ComponentHologramText.hologram(def, null, 0, 1, false, "zh")),
                    "ownedZh", hologram(ComponentHologramText.hologram(def, null, 0, 1, true, "zh"))));
        }
        h.put("weaponShop", weaponRows);
        return h;
    }

    private static ComponentDefinition hologramDefinition(final ComponentType type) {
        switch (type) {
            case PERK_MACHINE:
                return hologramDefinition(type, "speed", "");
            case WEAPON_SHOP:
                return hologramDefinition(type, "", "rifle");
            case LUCKY_CHEST:
                return new ComponentDefinition("hologram_" + type.getId(), type, "Armor Shop (Park Entrance)",
                        new BlockPos(0, 64, 0), "", "", 1000L, 0, 0.0,
                        List.of(), false, true, "");
            default:
                return hologramDefinition(type, "", "");
        }
    }

    private static ComponentDefinition hologramDefinition(final ComponentType type, final String perkId,
                                                         final String weaponId) {
        final long cost = type == ComponentType.WEAPON_SHOP ? 500L : 0L;
        return new ComponentDefinition("hologram_" + type.getId(), type, "Armor Shop (Park Entrance)",
                new BlockPos(0, 64, 0), perkId, weaponId, cost, 0, 0.0,
                List.of(), false, true, "");
    }

    private static Map<String, Object> hologram(final ComponentHologramText.Hologram holo) {
        return obj(
                "name", holo.name(),
                "price", holo.price(),
                "purpleName", holo.purpleName(),
                "plainText", holo.plainText());
    }

    // ------------------------------------------------------------------
    // JSON tree helpers
    // ------------------------------------------------------------------

    static Map<String, Object> obj(final Object... keyValues) {
        if ((keyValues.length & 1) != 0) {
            throw new IllegalArgumentException("obj() requires key/value pairs");
        }
        final Map<String, Object> map = new LinkedHashMap<>();
        for (int i = 0; i < keyValues.length; i += 2) {
            final String key = (String) keyValues[i];
            if (map.containsKey(key)) {
                throw new IllegalArgumentException("duplicate snapshot key: " + key);
            }
            map.put(key, keyValues[i + 1]);
        }
        return map;
    }

    static JNum num(final long value) {
        return new JNum(Long.toString(value));
    }

    static JNum num(final int value) {
        return new JNum(Integer.toString(value));
    }

    static JNum num(final double value) {
        if (Double.isNaN(value) || Double.isInfinite(value)) {
            throw new IllegalArgumentException("non-finite number cannot enter the snapshot: " + value);
        }
        return new JNum(Double.toString(value));
    }

    static JNum num(final float value) {
        if (Float.isNaN(value) || Float.isInfinite(value)) {
            throw new IllegalArgumentException("non-finite number cannot enter the snapshot: " + value);
        }
        return new JNum(Float.toString(value));
    }

    static List<Object> intList(final int[] values) {
        final List<Object> out = new ArrayList<>();
        for (final int value : values) {
            out.add(num(value));
        }
        return out;
    }

    static List<Object> intList(final Collection<Integer> values) {
        final List<Object> out = new ArrayList<>();
        for (final Integer value : values) {
            out.add(num(value));
        }
        return out;
    }

    private static UUID id(final int n) {
        return new UUID(0L, 9000L + n);
    }

    private static String tierId(final GamePlayer p) {
        return p.getArmorTier() == null ? null : p.getArmorTier().getId();
    }

    /** Exact JSON number token: equality is exact textual equality of the token. */
    static final class JNum {
        final String raw;

        JNum(final String raw) {
            this.raw = raw;
        }

        @Override
        public boolean equals(final Object other) {
            return other instanceof JNum && raw.equals(((JNum) other).raw);
        }

        @Override
        public int hashCode() {
            return raw.hashCode();
        }

        @Override
        public String toString() {
            return raw;
        }
    }

    // ------------------------------------------------------------------
    // Deep comparison
    // ------------------------------------------------------------------

    /**
     * Compares the baseline tree ({@code expected}) with the live tree
     * ({@code actual}). Object keys missing or different in actual fail;
     * actual-only object keys are allowed and counted; list length and order
     * are strict.
     */
    static void compare(final Object expected, final Object actual, final String path,
                        final List<String> diffs, final int[] checks, final int[] added,
                        final List<String> addedPaths) {
        if (expected instanceof Map<?, ?> expectedMap) {
            if (!(actual instanceof Map<?, ?> actualMap)) {
                diffs.add(at(path) + "TYPE_CHANGED baseline=object actual=" + typeName(actual));
                return;
            }
            checks[0]++;
            for (final Map.Entry<?, ?> entry : expectedMap.entrySet()) {
                final String key = String.valueOf(entry.getKey());
                final String child = path.isEmpty() ? key : path + "." + key;
                if (!actualMap.containsKey(key)) {
                    diffs.add(at(child) + "MISSING_FIELD baseline=" + preview(entry.getValue()));
                    continue;
                }
                compare(entry.getValue(), actualMap.get(key), child, diffs, checks, added, addedPaths);
            }
            for (final Object key : actualMap.keySet()) {
                final String keyText = String.valueOf(key);
                if (!expectedMap.containsKey(keyText)) {
                    added[0]++;
                    if (addedPaths.size() < MAX_ADDED_PATHS_PRINTED) {
                        addedPaths.add(path.isEmpty() ? keyText : path + "." + keyText);
                    }
                }
            }
            return;
        }
        if (expected instanceof List<?> expectedList) {
            if (!(actual instanceof List<?> actualList)) {
                diffs.add(at(path) + "TYPE_CHANGED baseline=array actual=" + typeName(actual));
                return;
            }
            if (expectedList.size() != actualList.size()) {
                diffs.add(at(path) + "LIST_LENGTH_CHANGED baseline=" + expectedList.size()
                        + " actual=" + actualList.size());
                return;
            }
            checks[0]++;
            for (int i = 0; i < expectedList.size(); i++) {
                compare(expectedList.get(i), actualList.get(i), path + "[" + i + "]",
                        diffs, checks, added, addedPaths);
            }
            return;
        }
        checks[0]++;
        final boolean equal;
        if (expected == null) {
            equal = actual == null;
        } else {
            equal = expected.equals(actual);
        }
        if (!equal) {
            final String kind = (expected == null || actual == null
                    || !sameJsonType(expected, actual)) ? "TYPE_CHANGED " : "CHANGED ";
            diffs.add(at(path) + kind + "baseline=" + preview(expected) + " actual=" + preview(actual));
        }
    }

    private static boolean sameJsonType(final Object a, final Object b) {
        if (a instanceof String) {
            return b instanceof String;
        }
        if (a instanceof JNum) {
            return b instanceof JNum;
        }
        if (a instanceof Boolean) {
            return b instanceof Boolean;
        }
        return a == null ? b == null : (a instanceof Map) == (b instanceof Map) && (a instanceof List) == (b instanceof List);
    }

    private static String at(final String path) {
        return (path.isEmpty() ? "$" : path) + ": ";
    }

    private static String typeName(final Object value) {
        if (value == null) {
            return "null";
        }
        if (value instanceof Map) {
            return "object";
        }
        if (value instanceof List) {
            return "array";
        }
        if (value instanceof String) {
            return "string";
        }
        if (value instanceof JNum) {
            return "number";
        }
        if (value instanceof Boolean) {
            return "boolean";
        }
        return value.getClass().getSimpleName();
    }

    private static String preview(final Object value) {
        if (value == null) {
            return "null";
        }
        if (value instanceof String text) {
            return "\"" + truncate(text, 160) + "\"";
        }
        if (value instanceof JNum || value instanceof Boolean) {
            return String.valueOf(value);
        }
        if (value instanceof Map<?, ?> map) {
            return "{object with " + map.size() + " field(s)}";
        }
        if (value instanceof List<?> list) {
            return "[array with " + list.size() + " item(s)]";
        }
        return String.valueOf(value);
    }

    private static String truncate(final String text, final int max) {
        return text.length() <= max ? text : text.substring(0, max) + "…(" + text.length() + " chars)";
    }

    // ------------------------------------------------------------------
    // Minimal deterministic JSON writer + parser (JDK only, no Gson)
    // ------------------------------------------------------------------

    static final class Json {
        private Json() {
        }

        /** Pretty JSON: sorted object keys, 2-space indent, trailing newline. */
        static String write(final Object value) {
            final StringBuilder sb = new StringBuilder(1 << 16);
            writeValue(sb, value, 0);
            sb.append('\n');
            return sb.toString();
        }

        private static void writeValue(final StringBuilder sb, final Object value, final int depth) {
            if (value == null) {
                sb.append("null");
                return;
            }
            if (value instanceof String text) {
                writeString(sb, text);
                return;
            }
            if (value instanceof JNum number) {
                sb.append(number.raw);
                return;
            }
            if (value instanceof Boolean flag) {
                sb.append(flag ? "true" : "false");
                return;
            }
            if (value instanceof Map<?, ?> map) {
                if (map.isEmpty()) {
                    sb.append("{}");
                    return;
                }
                final Map<String, Object> sorted = new TreeMap<>();
                for (final Map.Entry<?, ?> entry : map.entrySet()) {
                    sorted.put(String.valueOf(entry.getKey()), entry.getValue());
                }
                sb.append("{\n");
                int i = 0;
                for (final Map.Entry<String, Object> entry : sorted.entrySet()) {
                    indent(sb, depth + 1);
                    writeString(sb, entry.getKey());
                    sb.append(": ");
                    writeValue(sb, entry.getValue(), depth + 1);
                    sb.append(++i < sorted.size() ? ",\n" : "\n");
                }
                indent(sb, depth);
                sb.append('}');
                return;
            }
            if (value instanceof List<?> list) {
                if (list.isEmpty()) {
                    sb.append("[]");
                    return;
                }
                sb.append("[\n");
                for (int i = 0; i < list.size(); i++) {
                    indent(sb, depth + 1);
                    writeValue(sb, list.get(i), depth + 1);
                    sb.append(i + 1 < list.size() ? ",\n" : "\n");
                }
                indent(sb, depth);
                sb.append(']');
                return;
            }
            throw new IllegalArgumentException("Unsupported JSON value type: " + value.getClass().getName());
        }

        private static void indent(final StringBuilder sb, final int depth) {
            for (int i = 0; i < depth; i++) {
                sb.append("  ");
            }
        }

        private static void writeString(final StringBuilder sb, final String text) {
            sb.append('"');
            for (int i = 0; i < text.length(); i++) {
                final char c = text.charAt(i);
                switch (c) {
                    case '"' -> sb.append("\\\"");
                    case '\\' -> sb.append("\\\\");
                    case '\b' -> sb.append("\\b");
                    case '\f' -> sb.append("\\f");
                    case '\n' -> sb.append("\\n");
                    case '\r' -> sb.append("\\r");
                    case '\t' -> sb.append("\\t");
                    default -> {
                        if (c < 0x20) {
                            sb.append(String.format(Locale.ROOT, "\\u%04x", (int) c));
                        } else {
                            sb.append(c);
                        }
                    }
                }
            }
            sb.append('"');
        }

        static Object parse(final String text) {
            final Parser parser = new Parser(text);
            final Object value = parser.parseDocument();
            return value;
        }

        private static final class Parser {
            private final String text;
            private int pos;

            Parser(final String text) {
                this.text = text;
            }

            Object parseDocument() {
                skipWhitespace();
                if (pos >= text.length()) {
                    throw error("empty JSON document");
                }
                final Object value = parseValue();
                skipWhitespace();
                if (pos != text.length()) {
                    throw error("trailing characters after JSON value");
                }
                return value;
            }

            private Object parseValue() {
                skipWhitespace();
                if (pos >= text.length()) {
                    throw error("unexpected end of input");
                }
                final char c = text.charAt(pos);
                if (c == '{') {
                    return parseObject();
                }
                if (c == '[') {
                    return parseArray();
                }
                if (c == '"') {
                    return parseString();
                }
                if (c == 't') {
                    expectLiteral("true");
                    return Boolean.TRUE;
                }
                if (c == 'f') {
                    expectLiteral("false");
                    return Boolean.FALSE;
                }
                if (c == 'n') {
                    expectLiteral("null");
                    return null;
                }
                if (c == '-' || (c >= '0' && c <= '9')) {
                    return parseNumber();
                }
                throw error("unexpected character '" + c + "'");
            }

            private Map<String, Object> parseObject() {
                pos++; // '{'
                final Map<String, Object> map = new LinkedHashMap<>();
                skipWhitespace();
                if (pos < text.length() && text.charAt(pos) == '}') {
                    pos++;
                    return map;
                }
                while (true) {
                    skipWhitespace();
                    if (pos >= text.length() || text.charAt(pos) != '"') {
                        throw error("expected object key string");
                    }
                    final String key = parseString();
                    skipWhitespace();
                    if (pos >= text.length() || text.charAt(pos) != ':') {
                        throw error("expected ':' after object key");
                    }
                    pos++;
                    final Object value = parseValue();
                    if (map.containsKey(key)) {
                        throw error("duplicate object key: " + key);
                    }
                    map.put(key, value);
                    skipWhitespace();
                    if (pos >= text.length()) {
                        throw error("unterminated object");
                    }
                    final char c = text.charAt(pos++);
                    if (c == '}') {
                        return map;
                    }
                    if (c != ',') {
                        throw error("expected ',' or '}' in object");
                    }
                }
            }

            private List<Object> parseArray() {
                pos++; // '['
                final List<Object> list = new ArrayList<>();
                skipWhitespace();
                if (pos < text.length() && text.charAt(pos) == ']') {
                    pos++;
                    return list;
                }
                while (true) {
                    list.add(parseValue());
                    skipWhitespace();
                    if (pos >= text.length()) {
                        throw error("unterminated array");
                    }
                    final char c = text.charAt(pos++);
                    if (c == ']') {
                        return list;
                    }
                    if (c != ',') {
                        throw error("expected ',' or ']' in array");
                    }
                }
            }

            private String parseString() {
                pos++; // opening quote
                final StringBuilder sb = new StringBuilder();
                while (pos < text.length()) {
                    final char c = text.charAt(pos++);
                    if (c == '"') {
                        return sb.toString();
                    }
                    if (c == '\\') {
                        if (pos >= text.length()) {
                            throw error("unterminated escape");
                        }
                        final char esc = text.charAt(pos++);
                        switch (esc) {
                            case '"' -> sb.append('"');
                            case '\\' -> sb.append('\\');
                            case '/' -> sb.append('/');
                            case 'b' -> sb.append('\b');
                            case 'f' -> sb.append('\f');
                            case 'n' -> sb.append('\n');
                            case 'r' -> sb.append('\r');
                            case 't' -> sb.append('\t');
                            case 'u' -> {
                                if (pos + 4 > text.length()) {
                                    throw error("truncated unicode escape");
                                }
                                final String hex = text.substring(pos, pos + 4);
                                pos += 4;
                                try {
                                    sb.append((char) Integer.parseInt(hex, 16));
                                } catch (final NumberFormatException ex) {
                                    throw error("invalid unicode escape: \\u" + hex);
                                }
                            }
                            default -> throw error("invalid escape: \\" + esc);
                        }
                    } else {
                        sb.append(c);
                    }
                }
                throw error("unterminated string");
            }

            private JNum parseNumber() {
                final int start = pos;
                if (text.charAt(pos) == '-') {
                    pos++;
                }
                if (pos >= text.length()) {
                    throw error("invalid number");
                }
                if (text.charAt(pos) == '0') {
                    pos++;
                } else if (text.charAt(pos) >= '1' && text.charAt(pos) <= '9') {
                    while (pos < text.length() && text.charAt(pos) >= '0' && text.charAt(pos) <= '9') {
                        pos++;
                    }
                } else {
                    throw error("invalid number");
                }
                if (pos < text.length() && text.charAt(pos) == '.') {
                    pos++;
                    final int digits = pos;
                    while (pos < text.length() && text.charAt(pos) >= '0' && text.charAt(pos) <= '9') {
                        pos++;
                    }
                    if (pos == digits) {
                        throw error("invalid number fraction");
                    }
                }
                if (pos < text.length() && (text.charAt(pos) == 'e' || text.charAt(pos) == 'E')) {
                    pos++;
                    if (pos < text.length() && (text.charAt(pos) == '+' || text.charAt(pos) == '-')) {
                        pos++;
                    }
                    final int digits = pos;
                    while (pos < text.length() && text.charAt(pos) >= '0' && text.charAt(pos) <= '9') {
                        pos++;
                    }
                    if (pos == digits) {
                        throw error("invalid number exponent");
                    }
                }
                return new JNum(text.substring(start, pos));
            }

            private void expectLiteral(final String literal) {
                if (!text.startsWith(literal, pos)) {
                    throw error("expected '" + literal + "'");
                }
                pos += literal.length();
            }

            private void skipWhitespace() {
                while (pos < text.length()) {
                    final char c = text.charAt(pos);
                    if (c == ' ' || c == '\n' || c == '\r' || c == '\t') {
                        pos++;
                    } else {
                        break;
                    }
                }
            }

            private IllegalArgumentException error(final String message) {
                return new IllegalArgumentException(message + " at offset " + pos
                        + " (line " + lineAt(pos) + ")");
            }

            private int lineAt(final int offset) {
                int line = 1;
                for (int i = 0; i < offset && i < text.length(); i++) {
                    if (text.charAt(i) == '\n') {
                        line++;
                    }
                }
                return line;
            }
        }
    }
}
