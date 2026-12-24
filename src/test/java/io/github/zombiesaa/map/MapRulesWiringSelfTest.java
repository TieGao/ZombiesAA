package io.github.zombiesaa.map;

import io.github.zombiesaa.core.map.HotbarPolicy;
import io.github.zombiesaa.core.map.MapRules;
import io.github.zombiesaa.core.map.rules.Standard30MapRules;
import io.github.zombiesaa.core.session.GamePhase;
import io.github.zombiesaa.core.session.HotbarLayout;
import io.github.zombiesaa.core.session.InventorySlotRules;
import io.github.zombiesaa.core.session.WeaponSlotRules;
import io.github.zombiesaa.core.content.WeaponType;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.Arrays;
import java.util.List;
import java.util.regex.Pattern;

/**
 * Pure-JDK static wiring/regression check for P2 R2-04 (task-5): proves in
 * the main sources that the runtime actually consults the active map's
 * {@link MapRules} instead of AA-only static constants, and that the AA paths
 * are the un-gated fall-through when the rule flags are true:
 *
 * <ul>
 *   <li><b>ZombieManager</b>: every UFO entry (spawnRound dome/opening,
 *       spawnWave airdrop choice, spawnUfoDropZombie defensive fallback,
 *       start/finish opening animation) is behind
 *       {@code currentMapRules().ufoEnabled()}; every AA-Endgame branch
 *       (World Ender special spawn, paper Old One stats, World Ender armour /
 *       stationary handling, World Ender death + R102 refill, wipe-deadline
 *       arming) is behind {@code currentMapRules().endgameEnabled()}.</li>
 *   <li><b>PowerUpService</b>: no direct {@code PowerUpScheduleRules}
 *       dependency remains; the locked pattern, scheduled drops, clear-round
 *       gate and random-drop pool all come from the active map's
 *       {@code PowerUpPolicy}.</li>
 *   <li><b>PowerUpScheduleRules</b>: the legacy facade no longer carries AA
 *       tables; it delegates to {@code AlienArcadiumPowerUpPolicy.create()}
 *       (so existing AA tests still exercise the moved core data).</li>
 *   <li><b>GameManager / HudManager / PlayerHud / GameIntroText</b>: intro
 *       title, quote, countdown broadcast, waiting-lobby header/body, bossbar
 *       and initial sidebar objective go through {@code MapIntroProfile};
 *       the AA start message is profile-driven (map name substituted) with
 *       identical output for AA.</li>
 *   <li><b>Hotbar</b>: rules-aware {@code HotbarLayout}/{@code WeaponSlotRules}
 *       /{@code InventorySlotRules} helpers exist and the key dynamic points
 *       (loadout, HUD placeholders, quick menu, weapon shop, debug give,
 *       Lucky Chest claim snapshot, loadout guard) are wired to the active
 *       rules; legacy no-rules overloads remain AA (3 slots).</li>
 *   <li>Pure-API spot checks for the rules-aware slot logic
 *       ({@code WeaponSlotRules}, {@code InventorySlotRules},
 *       {@code HotbarLayout}) and the resolver / default AA rules.</li>
 * </ul>
 *
 * <p>Prints {@code MAP_RULES_WIRING_SELFTEST_PASS=<n>}.</p>
 */
public final class MapRulesWiringSelfTest {
    private static final Pattern WHITESPACE = Pattern.compile("\\s+");
    private static int passed = 0;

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

    private static String readSource(final String relative) {
        final Path start = Paths.get("").toAbsolutePath();
        Path dir = start;
        while (dir != null) {
            final Path[] candidates = {
                    dir.resolve(relative),
                    dir.resolve("plugin").resolve(relative),
                    dir.resolve("09_AA复刻").resolve("plugin").resolve(relative)
            };
            for (final Path candidate : candidates) {
                if (Files.isRegularFile(candidate)) {
                    try {
                        return WHITESPACE.matcher(Files.readString(candidate)).replaceAll(" ");
                    } catch (final IOException ex) {
                        throw new IllegalStateException("cannot read " + candidate, ex);
                    }
                }
            }
            dir = dir.getParent();
        }
        throw new IllegalStateException("cannot locate source '" + relative + "' from " + start);
    }

    /** Substring of {@code source} from {@code startMarker} (inclusive) to the next {@code endMarker} (exclusive). */
    private static String fromTo(final String source, final String startMarker, final String endMarker,
                                 final String name) {
        final int start = source.indexOf(startMarker);
        check(start >= 0, name + ": start marker present: " + startMarker);
        final int end = source.indexOf(endMarker, start + startMarker.length());
        check(end > start, name + ": end marker after start: " + endMarker);
        return source.substring(start, end);
    }

    private static int count(final String text, final String needle) {
        int count = 0;
        int at = 0;
        while ((at = text.indexOf(needle, at)) >= 0) {
            count++;
            at += needle.length();
        }
        return count;
    }

    // ============================================================ ZombieManager

    private static void testZombieManagerGates() {
        final String zm = readSource("src/main/java/io/github/zombiesaa/zombie/ZombieManager.java");
        final String spawn = readSource("src/main/java/io/github/zombiesaa/runtime/zombie/ZombieSpawnService.java");
        final String life = readSource("src/main/java/io/github/zombiesaa/runtime/zombie/ZombieLifecycleService.java");
        final String ufo = readSource("src/main/java/io/github/zombiesaa/runtime/zombie/ZombieUfoService.java");
        final String boss = readSource("src/main/java/io/github/zombiesaa/runtime/zombie/ZombieBossService.java");

        // ---- UFO: all call sites are gated by currentMapRules().ufoEnabled()
        check(spawn.contains("if (host.currentMapRules().ufoEnabled() && UfoDropRules.isDropRound(round.number())) {"),
                "spawnRound: R10+ UFO visuals/opening are gated by rules.ufoEnabled()");
        final int spawnRound = spawn.indexOf("public void spawnRound(final int roundNumber) {");
        final int roundGuard = spawn.indexOf(
                "if (host.currentMapRules().ufoEnabled() && UfoDropRules.isDropRound(round.number())) {", spawnRound);
        check(spawnRound >= 0 && roundGuard > spawnRound,
                "spawnRound: the ufoEnabled guard sits inside spawnRound");
        final int clearUfo = spawn.indexOf("host.clearUfoRoundState();", spawnRound);
        check(clearUfo > spawnRound && clearUfo < roundGuard,
                "spawnRound: clearUfoRoundState() still runs unconditionally before the guarded setup");

        check(spawn.contains("final boolean ufoEnabled = host.currentMapRules().ufoEnabled(); spawningWaveIndex = waveIndex;"),
                "spawnWave: reads rules.ufoEnabled() into a local before the kind loop");
        check(spawn.contains("if (ufoEnabled && UfoDropRules.shouldAirdrop(roundNumber, waveIndex, kind)) { "
                        + "host.spawnUfoDropZombie(kind); } else { spawnZombie(kind, roundSpawnIndex++); }"),
                "spawnWave: shouldAirdrop only when ufoEnabled; otherwise ordinary spawnZombie");
        check(spawn.contains("final boolean ufoEnabled = host.currentMapRules().ufoEnabled(); spawningWaveIndex = waveIndex; "
                        + "spawningWaveAtSeconds = wave.atSeconds(); try { for (final ZombieKind kind : ZombieKind.values()) {"),
                "spawnWave: the local gate is computed before the wave's kind loop");

        final String dropBody = fromTo(ufo, "public void spawnUfoDropZombie(final ZombieKind kind) {",
                "private int[] pickUfoLandingSpot()", "spawnUfoDropZombie");
        final int dropGuard = dropBody.indexOf("if (!host.currentMapRules().ufoEnabled()) {");
        final int dropGuardFallback = dropGuard < 0 ? -1
                : dropBody.indexOf("host.spawnZombie(kind, host.nextRoundSpawnIndex());", dropGuard);
        final int firstDropCall = dropBody.indexOf("UfoDropRules.");
        final int firstDropSpawn = dropBody.indexOf("host.spawnWaveZombieAt(kind, location)");
        check(dropGuard >= 0 && dropGuardFallback > dropGuard,
                "spawnUfoDropZombie: defensive !ufoEnabled() fallback to ordinary spawnZombie");
        check(firstDropCall > dropGuard && firstDropSpawn > dropGuard,
                "spawnUfoDropZombie: the defensive guard precedes every airdrop kind test / UFO spawn");
        check(dropBody.contains("if (UfoDropRules.isAirdropKind(kind)) {")
                        && dropBody.contains("spot = new int[] {UfoVisualRules.CENTER_X, UfoVisualRules.CENTER_Z}; }")
                        && count(dropBody, "host.spawnZombie(kind, host.nextRoundSpawnIndex());") == 2
                        && dropBody.contains("host.spawnWaveZombieAt(kind, location)"),
                "spawnUfoDropZombie: Sentinel fallback branch retained behind the ufoEnabled guard");

        check(ufo.contains("|| !host.currentMapRules().ufoEnabled() || !UfoDropRules.isDropRound(roundNumber) "
                        + "|| !UfoOpeningAnimation.playsOpeningAnimation(roundNumber)) {"),
                "startUfoOpeningAnimation: gated by ufoEnabled + isDropRound + R10-only opening");
        final String finishBody = fromTo(ufo, "private void finishUfoOpeningAnimation() {",
                "private void adoptUfoOpeningDomeAsStatic()", "finishUfoOpeningAnimation");
        check(finishBody.contains("|| !host.currentMapRules().ufoEnabled() || !UfoDropRules.isDropRound(roundNumber)) {"),
                "finishUfoOpeningAnimation: gated by ufoEnabled + isDropRound");
        check(count(spawn, "currentMapRules().ufoEnabled()") + count(ufo, "currentMapRules().ufoEnabled()") >= 5,
                "ZombieSpawnService/ZombieUfoService: at least five ufoEnabled() gate sites (spawnRound, spawnWave, spawnUfoDropZombie, start, finish)");

        // ---- Endgame: every AA-only branch is gated by rules.endgameEnabled()
        check(spawn.contains("if (kind == ZombieKind.WORLD_ENDER && host.currentMapRules().endgameEnabled()) { "
                        + "final LivingEntity boss = spawnWaveZombieAt(kind, host.worldEnderSpawnLocation());"),
                "spawnZombie: World Ender midfield special spawn only when endgameEnabled()");
        check(spawn.contains("final boolean paperOldOne = kind == ZombieKind.THE_OLD_ONE "
                        + "&& host.currentMapRules().endgameEnabled() && EndgameRules.isPaperOldOneRound(round);"),
                "spawnZombieAt: R102+ paper Old One stats only when endgameEnabled()");
        check(count(spawn, "if (kind == ZombieKind.WORLD_ENDER && host.currentMapRules().endgameEnabled()) {") >= 3,
                "World Ender special spawn + armour + stationary handling are all behind endgameEnabled()");
        check(life.contains("if (tracked.kind() == ZombieKind.WORLD_ENDER && host.currentMapRules().endgameEnabled()) { "
                        + "host.onWorldEnderSlain(); } else if (tracked.kind() == ZombieKind.THE_OLD_ONE "
                        + "&& host.currentMapRules().endgameEnabled() && EndgameRules.isAmmoRefillRound(host.session().getRound())) {"),
                "handleEntityDeath: World Ender death and R102 ammo refill only when endgameEnabled()");
        final String enderBody = fromTo(boss, "public void onWorldEnderSpawned(final LivingEntity boss) {",
                "private void triggerWorldEnderWipe(final UUID bossId)", "onWorldEnderSpawned");
        check(enderBody.contains("if (!host.currentMapRules().endgameEnabled()) { resetWorldEnderState(); return; }"),
                "onWorldEnderSpawned: defensive !endgameEnabled() guard never arms the wipe deadline");
        check(enderBody.indexOf("if (!host.currentMapRules().endgameEnabled())") < enderBody.indexOf("worldEnderDeadlineAt ="),
                "onWorldEnderSpawned: the endgame guard precedes the deadline / task arming");
        check(count(spawn, "currentMapRules().endgameEnabled()") + count(life, "currentMapRules().endgameEnabled()")
                        + count(boss, "currentMapRules().endgameEnabled()") >= 7,
                "ZombieSpawnService/ZombieLifecycleService/ZombieBossService: endgameEnabled() gates every World Ender / R102 branch (>=7 sites)");

        // ---- AA paths are the natural true-branch (no negation on the AA flags)
        final String allGates = zm + " " + spawn + " " + life + " " + ufo + " " + boss;
        check(!allGates.contains("!currentMapRules().ufoEnabled() &&")
                        && !allGates.contains("!host.currentMapRules().ufoEnabled() &&")
                        && !allGates.contains("!currentMapRules().endgameEnabled() &&")
                        && !allGates.contains("!host.currentMapRules().endgameEnabled() &&"),
                "ZombieManager/spawn/lifecycle/UFO/Boss: no inverted flag gates that would disable AA's active branches");
    }

    // ============================================================ PowerUp

    private static void testPowerUpWiring() {
        final String pus = readSource("src/main/java/io/github/zombiesaa/components/PowerUpService.java");
        final String facade = readSource("src/main/java/io/github/zombiesaa/components/PowerUpScheduleRules.java");
        final String policy = readSource(
                "src/main/java/io/github/zombiesaa/core/map/rules/AlienArcadiumPowerUpPolicy.java");

        // PowerUpService no longer references the AA-only static schedule.
        check(!pus.contains("PowerUpScheduleRules"), "PowerUpService: no PowerUpScheduleRules reference remains");
        check(!pus.contains("RANDOM_DROP_TYPES"), "PowerUpService: AA-only RANDOM_DROP_TYPES constant is gone");
        check(pus.contains("private PowerUpPattern schedulePattern;"),
                "PowerUpService: locked schedule field is the pure core PowerUpPattern");
        check(pus.contains("schedulePattern = host.game.currentMapRules().powerUps().rollPattern(ThreadLocalRandom.current());"),
                "PowerUpService.ensurePatternLocked: rolls the pattern from the active map's PowerUpPolicy");
        check(pus.contains("final List<PowerUpType> randomPool = randomDropTypes(host.game.currentMapRules().powerUps());"),
                "PowerUpService.trySpawnDropOnKill: random-drop pool comes from the active rules");
        check(pus.contains("private static List<PowerUpType> randomDropTypes(final PowerUpPolicy policy) { "
                        + "return toRuntimeTypes(policy.randomDropPool()); }"),
                "PowerUpService.randomDropTypes: maps PowerUpPolicy.randomDropPool() through the single kind->type translator");

        final String prepare = fromTo(pus, "private void prepareRoundSchedule(final GameSession session, final int round, "
                        + "final int totalZombies, final String source) {",
                "private void maybeApplyRoundSchedule(final GameSession session)", "prepareRoundSchedule");
        check(prepare.contains("final MapRules mapRules = host.game.currentMapRules(); "
                        + "final PowerUpPolicy powerUps = mapRules.powerUps(); "
                        + "final PowerUpPattern pattern = ensurePatternLocked(session);"),
                "prepareRoundSchedule: resolves the active MapRules / PowerUpPolicy / locked pattern");
        check(prepare.contains("if (powerUps.clearsPowerUps(round)) {"),
                "prepareRoundSchedule: clear-round gate uses PowerUpPolicy.clearsPowerUps (not AA isBossRound)");
        check(!prepare.contains("isBossRound(round)) { final int cleared"),
                "prepareRoundSchedule: does not gate clearing on isBossRound (Standard30 R5/15/25 must clear)");
        check(prepare.contains("final List<PowerUpType> scheduled = toRuntimeTypes(powerUps.dropsForRound(round, pattern));"),
                "prepareRoundSchedule: scheduled drops come from the active policy for the locked pattern");
        check(prepare.contains("\" is a \" + (mapRules.isBossRound(round) ? \"boss\" : \"clear\") + \" round: no scheduled drops, cleared \""),
                "prepareRoundSchedule: clear log keeps AA's exact 'boss round' wording and says 'clear round' for Standard30 pseudo-boss rounds");
        check(prepare.contains("host.plugin.getLogger().info(\"[powerup] round \" + round + \" schedule (instaKill=\" "
                        + "+ pattern.instaKillPattern() + \", maxAmmo=\" + pattern.maxAmmoPattern() + \", shopping=\" "
                        + "+ pattern.shoppingPattern() + \") assigned \""),
                "prepareRoundSchedule: AA schedule log fields/format preserved (shopping=0 for Standard30)");
        check(pus.contains("private static List<PowerUpType> toRuntimeTypes(final List<PowerUpKind> kinds) {"),
                "PowerUpService: single PowerUpKind -> PowerUpType translation helper");

        // Legacy facade delegates to the moved core policy instead of duplicating tables.
        check(facade.contains("AlienArcadiumPowerUpPolicy.create()"),
                "PowerUpScheduleRules: facade uses AlienArcadiumPowerUpPolicy.create()");
        check(facade.contains("return policy().clearsPowerUps(round);"),
                "PowerUpScheduleRules.isBossRound delegates to the core policy");
        check(facade.contains("final PowerUpPattern rolled = policy().rollPattern(random);"),
                "PowerUpScheduleRules.rollPattern delegates to the core policy");
        check(facade.contains("return policy().instaKillRounds(new PowerUpPattern(instaKillPattern, 1, 1));")
                        && facade.contains("return policy().maxAmmoRounds(new PowerUpPattern(1, maxAmmoPattern, 1));")
                        && facade.contains("return policy().shoppingSpreeRounds(new PowerUpPattern(1, 1, shoppingPattern));"),
                "PowerUpScheduleRules round-table getters delegate to the core policy");
        check(facade.contains("final List<PowerUpKind> kinds = policy().dropsForRound(round, "
                        + "new PowerUpPattern(instaKillPattern, maxAmmoPattern, shoppingPattern));"),
                "PowerUpScheduleRules.dropsForRound maps core kinds back to PowerUpType");
        check(!facade.contains("List.of(25, 35, 56, 57, 101)") && !facade.contains("List.of(2, 5, 8, 11, 14, 17, 20, 23)"),
                "PowerUpScheduleRules: AA round tables are no longer duplicated in the legacy class");
        check(policy.contains("public static AlienArcadiumPowerUpPolicy create() { return new AlienArcadiumPowerUpPolicy(); }"),
                "AlienArcadiumPowerUpPolicy: factory-only API (no INSTANCE singleton field)");
        check(!policy.contains("static final AlienArcadiumPowerUpPolicy INSTANCE"),
                "AlienArcadiumPowerUpPolicy: static INSTANCE field removed (arch guard)");

        // AA behaviour preserved at the facade boundary: policy still has 12 patterns / 5 boss rounds.
        check(policy.contains("List.of(25, 35, 56, 57, 101)"), "core AA policy owns the five boss rounds");
        check(policy.contains("new PowerUpPattern(random.nextInt(2) + 1, random.nextInt(2) + 1, random.nextInt(3) + 1)"),
                "core AA policy keeps the historical three-draw roll order");
    }

    // ============================================================ Intro wiring

    private static void testIntroWiring() {
        final String gm = readSource("src/main/java/io/github/zombiesaa/runtime/GameManager.java");
        final String hud = readSource("src/main/java/io/github/zombiesaa/hud/HudManager.java");
        final String hudService = readSource("src/main/java/io/github/zombiesaa/runtime/hud/HudService.java");
        final String sidebar = readSource("src/main/java/io/github/zombiesaa/runtime/hud/SidebarService.java");
        final String bossBars = readSource("src/main/java/io/github/zombiesaa/runtime/hud/BossBarService.java");
        final String ph = readSource("src/main/java/io/github/zombiesaa/runtime/hud/PlayerHud.java");
        final String git = readSource("src/main/java/io/github/zombiesaa/core/session/GameIntroText.java");
        final String base = readSource("src/main/java/io/github/zombiesaa/runtime/RuntimeSupport.java");
        final String lifecycle = readSource("src/main/java/io/github/zombiesaa/runtime/lifecycle/GameLifecycleService.java");
        final String lifecycleSession = readSource("src/main/java/io/github/zombiesaa/runtime/lifecycle/GameSessionService.java");
        final String lifecycleRound = readSource("src/main/java/io/github/zombiesaa/runtime/lifecycle/GameRoundService.java");

        check(base.contains("public MapRules currentMapRules() { return MapRuleResolver.forMap(activeMap); }"),
                "RuntimeSupport.currentMapRules(): active-map rules via resolver, no copied state (used by the composed GameLifecycleService)");
        check(base.contains("import io.github.zombiesaa.map.MapRuleResolver;"), "RuntimeSupport imports the resolver adapter");

        // GameLifecycleService intro paths (moved from GameManager by R4-06)
        check(lifecycleSession.contains("final MapIntroProfile startIntro = host.currentMapRules().intro();"),
                "GameSessionService.startGame: start broadcast intro profile comes from the active rules");
        check(lifecycleSession.contains("\"{0}: {1} player(s) starting at {2}.\", \"{0}：{1} 名玩家正在开始游戏（地图：{2}）。\", "
                        + "startIntro.mapName(lang), corePlayers.size(), startIntro.mapName(lang))"),
                "GameSessionService.startGame: both map-name slots use the profile (AA output unchanged, Standard30 shows its own name)");
        check(!lifecycleSession.contains("GameIntroText.mapNameFor("),
                "GameSessionService: no direct GameIntroText.mapNameFor call remains (intro map names come from the rules profile)");
        check(lifecycleRound.contains("introQuoteIndex = ThreadLocalRandom.current().nextInt(host.currentMapRules().intro().quoteCount());"),
                "GameRoundService.beginCountdown: quote index range comes from the active intro profile");
        check(lifecycleRound.contains("final MapIntroProfile intro = host.currentMapRules().intro(); final Title.Times times = Title.Times.times("),
                "GameRoundService.showIntroTitle: resolves the active intro profile");
        check(lifecycleRound.contains("Component.text(intro.title(lang), NamedTextColor.RED), "
                        + "Component.text(intro.quoteFor(lang, introQuoteIndex), NamedTextColor.GRAY), times);"),
                "GameRoundService.showIntroTitle: title + quote come from the profile, colors/timing unchanged");
        check(lifecycleRound.contains("final MapIntroProfile intro = host.currentMapRules().intro(); for (final Player player : host.onlineParticipants()) { "
                        + "final String lang = GameIntroText.languageFor(player.locale()); "
                        + "player.sendMessage(Component.text(intro.startBroadcast(lang, state.countdownLeft()), NamedTextColor.YELLOW));"),
                "GameRoundService.broadcastIntroStart: countdown sentence comes from the active profile (AA byte-identical)");
        check(!lifecycleRound.contains("GameIntroText.title(") && !lifecycleRound.contains("GameIntroText.quoteFor(")
                        && !lifecycleRound.contains("GameIntroText.startBroadcast("),
                "GameRoundService: no direct GameIntroText title/quote/startBroadcast call remains");
        check(lifecycleRound.contains("final MapIntroProfile intro = host.currentMapRules().intro();")
                        && count(lifecycleRound, "currentMapRules().intro()") >= 3,
                "GameRoundService: intro title, broadcast and start message all use currentMapRules().intro()");

        // HudManager keeps the pure static intro title helper; since R4-01 the
        // updateHud/updateIntroBar instance paths live in runtime.hud.HudService.
        check(hud.contains("import io.github.zombiesaa.core.map.MapIntroProfile;"), "HudManager imports the pure intro profile");
        check(hudService.contains("hud = new PlayerHud(player, currentMapRules().intro());"),
                "HudService.updateHud: creates PlayerHud with the active intro profile");
        check(sidebar.contains("final MapIntroProfile intro = currentMapRules().intro(); sidebarHeader = "
                        + "Component.text(intro.lobbyHeader(introLang), NamedTextColor.GOLD)")
                        && sidebar.contains(".decorate(TextDecoration.BOLD); lines.addAll(intro.waitingLobbyBodyLines("),
                "SidebarService: COUNTDOWN sidebar header comes from the active intro profile");
        check(sidebar.contains("lines.addAll(intro.waitingLobbyBodyLines( introLang, LocalDate.now().format(SIDEBAR_DATE), "
                        + "players.size(), activeMap == null ? players.size() : activeMap.maxPlayers(), Math.max(0, countdownLeft)));"),
                "SidebarService: COUNTDOWN sidebar body uses the profile's own map names (no mapId/AA-name arguments)");
        check(!sidebar.contains("GameIntroText.waitingLobbyBodyLines(") && !sidebar.contains("GameIntroText.lobbyHeader("),
                "SidebarService: no direct GameIntroText lobby-header/body call remains");
        check(sidebar.contains("sidebarHeader = Component.text(currentMapRules().intro().lobbyHeader(language), NamedTextColor.GOLD)"),
                "SidebarService: RUNNING sidebar header also comes from the active profile");
        check(hud.contains("public static Component introBossBarTitle(final MapIntroProfile intro, final String language) {"),
                "HudManager: rules-aware introBossBarTitle(profile, lang) overload exists");
        check(hud.contains("final String text = profile.bossBarText(language);"),
                "HudManager.introBossBarTitle: bossbar text comes from the profile");
        check(bossBars.contains("final MapIntroProfile intro = currentMapRules().intro(); if (existing == null) { "
                        + "final BossBar bar = BossBar.bossBar(introBossBarTitle(intro, language), 1.0f, BossBar.Color.PINK, "
                        + "BossBar.Overlay.PROGRESS);"),
                "BossBarService.updateIntroBar: PINK bossbar uses the active profile's title");
        check(bossBars.contains("existing.bar.name(introBossBarTitle(intro, language));"),
                "BossBarService.updateIntroBar: language-change refresh also uses the profile");
        check(hud.contains("public static Component introBossBarTitle(final String language) {")
                        && hud.contains("return introBossBarTitle(MapIntroProfile.alienArcadium(), language); }"),
                "HudManager.introBossBarTitle(lang): legacy two-arg method kept as the AA-profile facade");

        // PlayerHud
        check(ph.contains("import io.github.zombiesaa.core.map.MapIntroProfile;"), "PlayerHud imports the pure intro profile");
        check(ph.contains("public PlayerHud(final Player player, final MapIntroProfile intro) {"),
                "PlayerHud: rules-aware constructor exists");
        check(ph.contains("Component.text(profile.lobbyHeader(language), NamedTextColor.GOLD)"),
                "PlayerHud: initial objective name comes from the supplied profile");
        check(ph.contains("public PlayerHud(final Player player) {")
                        && ph.contains("this(player, MapIntroProfile.alienArcadium()); }"),
                "PlayerHud: legacy single-arg constructor kept as the AA-profile facade");

        // GameIntroText: AA facade delegates to the profile (single source of AA text data).
        check(git.contains("import io.github.zombiesaa.core.map.MapIntroProfile;"), "GameIntroText imports MapIntroProfile");
        check(git.contains("public static final String TITLE_EN = MapIntroProfile.TITLE_EN;")
                        && git.contains("public static final List<String> QUOTES_EN = MapIntroProfile.QUOTES_EN;")
                        && git.contains("public static final String AA_MAP_NAME_ZH = MapIntroProfile.AA_MAP_NAME_ZH;"),
                "GameIntroText: AA text constants alias MapIntroProfile (same values)");
        check(git.contains("return MapIntroProfile.alienArcadium().title(lang);")
                        && git.contains("return MapIntroProfile.alienArcadium().lobbyHeader(lang);")
                        && git.contains("return MapIntroProfile.alienArcadium().bossBarText(lang);")
                        && git.contains("return MapIntroProfile.alienArcadium().quotes(lang);")
                        && git.contains("return MapIntroProfile.alienArcadium().quoteFor(lang, index);")
                        && git.contains("return MapIntroProfile.startBroadcastText(lang, countdownSeconds);"),
                "GameIntroText: AA text methods delegate to MapIntroProfile.alienArcadium()");
        check(git.contains("return MapIntroProfile.waitingLobbyBodyLines(lang, date, mapNameFor(lang, mapId, mapDisplayName), "
                        + "players, maxPlayers, countdownLeft);"),
                "GameIntroText.waitingLobbyBodyLines: legacy mapId rule resolved first, single body layout in MapIntroProfile");
    }

    // ============================================================ Hotbar wiring

    private static void testHotbarWiring() {
        final String hl = readSource("src/main/java/io/github/zombiesaa/core/session/HotbarLayout.java");
        final String wsr = readSource("src/main/java/io/github/zombiesaa/core/session/WeaponSlotRules.java");
        final String isr = readSource("src/main/java/io/github/zombiesaa/core/session/InventorySlotRules.java");
        final String lpl = readSource("src/main/java/io/github/zombiesaa/runtime/LoadoutProtectionListener.java");
        final String gm = readSource("src/main/java/io/github/zombiesaa/runtime/GameManager.java");
        final String combat = readSource("src/main/java/io/github/zombiesaa/runtime/combat/PlayerCombatService.java");
        final String hud = readSource("src/main/java/io/github/zombiesaa/hud/HudManager.java");
        final String hudService = readSource("src/main/java/io/github/zombiesaa/runtime/hud/HudService.java");
        final String playerStatus = readSource("src/main/java/io/github/zombiesaa/runtime/hud/PlayerStatusHudService.java");
        final String quick = readSource("src/main/java/io/github/zombiesaa/command/QuickMenu.java");
        final String shop = readSource("src/main/java/io/github/zombiesaa/components/WeaponShopMachine.java");
        // R4-05: debugGiveWeapon moved from dev/DebugCommands to
        // runtime/admin/AdminDebugService; it reads the active rules through the
        // read-only GameContext port (host.mapRules(), same currentMapRules()).
        final String debug = readSource("src/main/java/io/github/zombiesaa/runtime/admin/AdminDebugService.java");
        final String chest = readSource("src/main/java/io/github/zombiesaa/components/LuckyChestClaimService.java");

        // HotbarLayout rules-aware API + legacy AA constants.
        check(hl.contains("public static final int GUN_SLOT_COUNT = 3;"), "HotbarLayout: legacy GUN_SLOT_COUNT=3 constant kept");
        check(hl.contains("public static int gunSlotCount(final MapRules rules, final boolean hasExtraWeapon) { "
                        + "return policy(rules).gunSlotCount(hasExtraWeapon); }"),
                "HotbarLayout.gunSlotCount(rules, hasExtraWeapon) exists");
        check(hl.contains("public static int lastGunSlot(final MapRules rules, final boolean hasExtraWeapon) { "
                        + "return policy(rules).lastGunSlot(hasExtraWeapon); }"),
                "HotbarLayout.lastGunSlot(rules, hasExtraWeapon) exists");
        check(hl.contains("public static boolean isGunSlot(final int slot, final MapRules rules, final boolean hasExtraWeapon) { "
                        + "return policy(rules).isGunSlot(slot, hasExtraWeapon); }"),
                "HotbarLayout.isGunSlot(slot, rules, hasExtraWeapon) exists");
        check(hl.contains("public static boolean isWeaponSlot(final int slot, final MapRules rules, final boolean hasExtraWeapon) { "
                        + "return policy(rules).isWeaponSlot(slot, hasExtraWeapon); }"),
                "HotbarLayout.isWeaponSlot(slot, rules, hasExtraWeapon) exists");
        check(hl.contains("private static HotbarPolicy policy(final MapRules rules) { return rules == null ? "
                        + "HotbarPolicy.alienArcadium() : rules.hotbar(); }"),
                "HotbarLayout: null rules safely default to AA HotbarPolicy");
        check(hl.contains("public static boolean isGunSlot(final int slot) { return isGunSlot(slot, null, false); }"),
                "HotbarLayout.isGunSlot(slot): legacy no-rules method remains AA (3 slots)");

        // Pure logic: rules-aware slot helpers behave for AA vs Standard30.
        final MapRules aa = MapRuleResolver.defaultRules();
        final MapRules s30 = Standard30MapRules.forKind(io.github.zombiesaa.core.map.MapKind.DE);
        check(HotbarLayout.isGunSlot(3, aa, false) && HotbarLayout.isGunSlot(1, aa, false) && HotbarLayout.isGunSlot(3, aa, true),
                "HotbarLayout: AA has gun slots 1..3 with or without Extra Weapon");
        check(HotbarLayout.isGunSlot(2, s30, false) && !HotbarLayout.isGunSlot(3, s30, false)
                        && HotbarLayout.isGunSlot(3, s30, true),
                "HotbarLayout: Standard30 slots 1..2 by default, slot 3 only with Extra Weapon");
        eq(2, HotbarLayout.gunSlotCount(s30, false), "HotbarLayout.gunSlotCount(Standard30,false) = 2");
        eq(3, HotbarLayout.gunSlotCount(s30, true), "HotbarLayout.gunSlotCount(Standard30,true) = 3");
        eq(2, HotbarLayout.lastGunSlot(s30, false), "HotbarLayout.lastGunSlot(Standard30,false) = 2");
        eq(3, HotbarLayout.lastGunSlot(s30, true), "HotbarLayout.lastGunSlot(Standard30,true) = 3");
        eq(3, HotbarLayout.gunSlotCount(aa, false), "HotbarLayout.gunSlotCount(AA,false) = 3");
        eq(3, HotbarLayout.gunSlotCount(null, false), "HotbarLayout.gunSlotCount(null,false) = 3 (AA default)");
        check(HotbarPolicy.SKILL_SLOT == 4 && HotbarPolicy.alienArcadium().isSkillSlot(4)
                        && HotbarPolicy.standard30().isSkillSlot(4),
                "skill slot stays fixed at 4 for AA and Standard30");

        // WeaponSlotRules: rules-aware overload + legacy AA default.
        check(wsr.contains("public static int chooseGunSlot(final List<WeaponType> gunSlots, final int heldSlot, "
                        + "final MapRules rules, final boolean hasExtraWeapon) {"),
                "WeaponSlotRules.chooseGunSlot(slots, held, rules, hasExtraWeapon) exists");
        check(wsr.contains("final HotbarPolicy hotbar = rules == null ? HotbarPolicy.alienArcadium() : rules.hotbar(); "
                        + "final int count = Math.min(hotbar.gunSlotCount(hasExtraWeapon), gunSlots.size());"),
                "WeaponSlotRules: count bounded by the active rules' gunSlotCount");
        check(wsr.contains("public static int chooseGunSlot(final List<WeaponType> gunSlots, final int heldSlot) {")
                        && wsr.contains("return chooseGunSlot(gunSlots, heldSlot, null, false); }"),
                "WeaponSlotRules: legacy two-arg method kept as AA delegate");
        final List<WeaponType> emptyGuns = Arrays.asList(null, null, null);
        final List<WeaponType> secondEmpty = Arrays.asList(WeaponType.PISTOL, null, null);
        final List<WeaponType> full2 = Arrays.asList(WeaponType.PISTOL, WeaponType.PISTOL, null);
        final List<WeaponType> full3 = Arrays.asList(WeaponType.PISTOL, WeaponType.PISTOL, WeaponType.PISTOL);
        eq(1, WeaponSlotRules.chooseGunSlot(emptyGuns, 0, s30, false), "WeaponSlotRules: empty Standard30 inventory -> slot 1");
        eq(2, WeaponSlotRules.chooseGunSlot(secondEmpty, 0, s30, false),
                "WeaponSlotRules: Standard30 fills the second (last) gun slot, never slot 3");
        eq(-1, WeaponSlotRules.chooseGunSlot(full2, 3, s30, false),
                "WeaponSlotRules: Standard30 with both gun slots full does not hand out/replace slot 3");
        eq(-1, WeaponSlotRules.chooseGunSlot(full2, 0, s30, false),
                "WeaponSlotRules: Standard30 both guns full while holding non-gun -> -1");
        eq(3, WeaponSlotRules.chooseGunSlot(full3, 3, aa, false),
                "WeaponSlotRules: AA still allows replacing the gun in held slot 3");
        eq(-1, WeaponSlotRules.chooseGunSlot(full3, 0, aa, false),
                "WeaponSlotRules: AA three guns full while holding non-gun -> -1 (legacy)");
        eq(3, WeaponSlotRules.chooseGunSlot(full2, 3, s30, true),
                "WeaponSlotRules: Standard30 with Extra Weapon (true) can use slot 3");
        eq(1, WeaponSlotRules.chooseGunSlot(emptyGuns, 0, s30, true),
                "WeaponSlotRules: Standard30 with Extra Weapon still fills lowest empty first");

        // InventorySlotRules: HotbarPolicy-aware overload + legacy AA default.
        check(isr.contains("public static boolean isGunSlot(final int slot, final HotbarPolicy hotbar) {"),
                "InventorySlotRules.isGunSlot(slot, hotbar) exists");
        check(isr.contains("public static boolean allowedAt(final ItemKind kind, final int slot, final GamePhase phase, "
                        + "final HotbarPolicy hotbar) {"),
                "InventorySlotRules.allowedAt(..., hotbar) exists");
        check(isr.contains("public static ClickAction decideClick(final ItemKind cursorKind, final ItemKind slotKind, "
                        + "final int hotbarSlot, final GamePhase phase, final HotbarPolicy hotbar) {"),
                "InventorySlotRules.decideClick(..., hotbar) exists");
        check(InventorySlotRules.allowedAt(InventorySlotRules.ItemKind.GUN, 3, GamePhase.RUNNING, HotbarPolicy.standard30()) == false,
                "InventorySlotRules: Standard30 rejects a gun in index 3");
        check(InventorySlotRules.allowedAt(InventorySlotRules.ItemKind.GUN, 2, GamePhase.RUNNING, HotbarPolicy.standard30()),
                "InventorySlotRules: Standard30 accepts a gun in index 2");
        check(InventorySlotRules.allowedAt(InventorySlotRules.ItemKind.GUN, 3, GamePhase.RUNNING, HotbarPolicy.alienArcadium()),
                "InventorySlotRules: AA still accepts a gun in index 3");
        eq(InventorySlotRules.ClickAction.RETURN_CURSOR_GUN,
                InventorySlotRules.decideClick(InventorySlotRules.ItemKind.GUN, InventorySlotRules.ItemKind.EMPTY, 3,
                        GamePhase.RUNNING, HotbarPolicy.standard30()),
                "InventorySlotRules.decideClick: cursor gun into Standard30 index 3 is returned, not placed");
        eq(InventorySlotRules.ClickAction.ALLOW,
                InventorySlotRules.decideClick(InventorySlotRules.ItemKind.GUN, InventorySlotRules.ItemKind.EMPTY, 3,
                        GamePhase.RUNNING, HotbarPolicy.alienArcadium()),
                "InventorySlotRules.decideClick: AA cursor gun into index 3 still allowed");
        eq(InventorySlotRules.ClickAction.ALLOW,
                InventorySlotRules.decideClick(InventorySlotRules.ItemKind.GUN, InventorySlotRules.ItemKind.EMPTY, 1,
                        GamePhase.RUNNING, HotbarPolicy.standard30()),
                "InventorySlotRules.decideClick: Standard30 cursor gun into index 1 allowed");

        // P7 R7-02 Extra Weapon: every runtime caller now passes the player's
        // EXTRA_WEAPON perk flag instead of a hard-coded false (AA is still 3
        // gun slots either way; Standard30 becomes 2 -> 3 with the perk).
        check(combat.contains("final int gunSlotCount = HotbarLayout.gunSlotCount(rules, hasExtraWeapon);") &&
                        combat.contains("for (int gunSlot = 2; gunSlot <= gunSlotCount; gunSlot++) { "
                                + "player.getInventory().setItem(HotbarLayout.FIRST_GUN_SLOT + gunSlot - 1, "
                                + "HotbarPlaceholders.gunSlot(gunSlot, language)); }"),
                "PlayerCombatService.applyInGameLoadout: gun placeholders bounded by HotbarLayout.gunSlotCount(rules, hasExtraWeapon) (AA unchanged, Standard30 2 or 3 with Extra Weapon)");
        check(combat.contains("applyInGameLoadout:") || combat.indexOf("HotbarLayout.gunSlotCount(rules, hasExtraWeapon)") <
                        combat.indexOf("HotbarPlaceholders.skillSlot(language)"),
                "PlayerCombatService.applyInGameLoadout: gun-slot loop runs before the fixed skill slot (index 4 unchanged)");
        check(playerStatus.contains("final int lastGunSlot = HotbarLayout.lastGunSlot(currentMapRules(), hasExtraWeapon); "
                        + "for (int slot = HotbarLayout.FIRST_GUN_SLOT; slot <= lastGunSlot; slot++) {"),
                "PlayerStatusHudService.renderHotbarPlaceholders: gun placeholder loop bounded by the active rules + Extra Weapon");
        check(quick.contains("final int gunSlotCount = HotbarLayout.gunSlotCount(mapRules, hasExtraWeapon);"),
                "QuickMenu.findWeaponSlot: candidate list sized by the active rules + Extra Weapon");
        check(quick.contains("WeaponSlotRules.chooseGunSlot(gunSlots, player.getInventory().getHeldItemSlot(), mapRules, hasExtraWeapon);"),
                "QuickMenu.findWeaponSlot: uses the rules-aware chooseGunSlot overload");
        check(shop.contains("final int gunSlotCount = HotbarLayout.gunSlotCount(mapRules, hasExtraWeapon);"),
                "WeaponShopMachine.findFreeGunSlot: candidate list sized by the active rules + Extra Weapon");
        check(shop.contains("WeaponSlotRules.chooseGunSlot(gunSlots, player.getInventory().getHeldItemSlot(), mapRules, hasExtraWeapon);"),
                "WeaponShopMachine.findFreeGunSlot: uses the rules-aware chooseGunSlot overload");
        check(debug.contains("final io.github.zombiesaa.core.map.MapRules mapRules = host.mapRules();"),
                "AdminDebugService.debugGiveWeapon: resolves the active rules through GameContext.mapRules()");
        check(debug.contains("if (!HotbarLayout.isWeaponSlot(slot, mapRules, hasExtraWeapon)"),
                "AdminDebugService.debugGiveWeapon: explicit slot validation uses the rules-aware weapon-slot test");
        check(debug.contains("final int gunSlotCount = HotbarLayout.gunSlotCount(mapRules, hasExtraWeapon);")
                        && debug.contains("WeaponSlotRules.chooseGunSlot( gunSlots, target.getInventory().getHeldItemSlot(), mapRules, hasExtraWeapon);"),
                "AdminDebugService.debugGiveWeapon: auto slot choice uses the active rules + Extra Weapon");
        check(chest.contains("final int gunSlotCount = HotbarLayout.gunSlotCount(host.game.currentMapRules(), hasExtraWeapon); "
                        + "final List<WeaponType> guns = new ArrayList<>(gunSlotCount); for (int slot = HotbarLayout.FIRST_GUN_SLOT; "
                        + "slot < HotbarLayout.FIRST_GUN_SLOT + gunSlotCount; slot++) {"),
                "LuckyChestClaimService.inventoryOf: claim snapshot is bounded by the active rules + Extra Weapon");
        check(lpl.contains("final HotbarPolicy hotbar = game.currentMapRules().hotbar(); "
                        + "final GamePlayer clickPlayer = session.getPlayer(player.getUniqueId()); "
                        + "final boolean hasExtraWeapon = clickPlayer != null && clickPlayer.hasPerk("
                        + "io.github.zombiesaa.core.content.PerkType.EXTRA_WEAPON); "
                        + "InventorySlotRules.ClickAction action = InventorySlotRules.decideClick( cursorKind, slotKind, hotbarSlot, "
                        + "session.getPhase(), hotbar, hasExtraWeapon);"),
                "LoadoutProtectionListener.onInventoryClick: guard uses the active HotbarPolicy + Extra Weapon");
        check(lpl.contains("InventorySlotRules.allowedAt(slotKind, targetHotbar, session.getPhase(), hotbar, hasExtraWeapon) "
                        + "&& InventorySlotRules.allowedAt(targetKind, sourceHotbar, session.getPhase(), hotbar, hasExtraWeapon)"),
                "LoadoutProtectionListener.handleNumberKey: both allowedAt checks use the active HotbarPolicy + Extra Weapon");
        check(lpl.contains("final int lastGunSlot = HotbarLayout.lastGunSlot(game.currentMapRules(), hasExtraWeapon);"),
                "LoadoutProtectionListener.returnCursorGunToGunSlot: return target bounded by the active rules + Extra Weapon");
        check(lpl.contains("if (HotbarLayout.isGunSlot(slot, rules, hasExtraWeapon)) { continue; }"),
                "LoadoutProtectionListener.purgeStrayGunPlaceholders: stray check uses the active rules + Extra Weapon");
        check(isr.contains("public static boolean isGunSlot(final int slot, final HotbarPolicy hotbar, final boolean hasExtraWeapon) {")
                        && isr.contains("public static boolean allowedAt(final ItemKind kind, final int slot, final GamePhase phase, "
                        + "final HotbarPolicy hotbar, final boolean hasExtraWeapon) {")
                        && isr.contains("public static ClickAction decideClick(final ItemKind cursorKind, final ItemKind slotKind, "
                        + "final int hotbarSlot, final GamePhase phase, final HotbarPolicy hotbar, final boolean hasExtraWeapon) {"),
                "InventorySlotRules exposes the hasExtraWeapon overloads (P7 R7-02)");
        check(InventorySlotRules.allowedAt(InventorySlotRules.ItemKind.GUN, 3, GamePhase.RUNNING,
                        HotbarPolicy.standard30(), true),
                "InventorySlotRules: Standard30 + Extra Weapon accepts a gun in index 3");
        check(!InventorySlotRules.allowedAt(InventorySlotRules.ItemKind.GUN, 3, GamePhase.RUNNING,
                        HotbarPolicy.standard30(), false),
                "InventorySlotRules: Standard30 without Extra Weapon still rejects index 3");
        eq(InventorySlotRules.ClickAction.ALLOW,
                InventorySlotRules.decideClick(InventorySlotRules.ItemKind.GUN, InventorySlotRules.ItemKind.EMPTY, 3,
                        GamePhase.RUNNING, HotbarPolicy.standard30(), true),
                "InventorySlotRules.decideClick: Standard30 + Extra Weapon places a cursor gun into index 3");
        eq(InventorySlotRules.ClickAction.RETURN_CURSOR_GUN,
                InventorySlotRules.decideClick(InventorySlotRules.ItemKind.GUN, InventorySlotRules.ItemKind.EMPTY, 3,
                        GamePhase.RUNNING, HotbarPolicy.standard30(), false),
                "InventorySlotRules.decideClick: Standard30 without Extra Weapon still returns a cursor gun from index 3");
        check(InventorySlotRules.allowedAt(InventorySlotRules.ItemKind.GUN, 3, GamePhase.RUNNING,
                        HotbarPolicy.alienArcadium(), false),
                "InventorySlotRules: AA index 3 remains a gun slot without any perk");
    }

    // ============================================================ main

    public static void main(final String[] args) {
        testZombieManagerGates();
        testPowerUpWiring();
        testIntroWiring();
        testHotbarWiring();
        System.out.println("MAP_RULES_WIRING_SELFTEST_PASS=" + passed);
    }
}
