package io.github.zombiesaa.game;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.regex.Pattern;

/**
 * Pure-JDK static wiring check for task-52's fixed-round power-up drop
 * mechanism (the runtime hook may be hard to exercise without a live server,
 * so this test pins the wiring itself in the source):
 *
 * <ul>
 *   <li>{@code ZombieManager}: round-start hook after {@code beginRound},
 *       spawn hook immediately before the successful {@code return living;},
 *       {@code handleEntityDeath} passes the entity UUID (old location-only
 *       call gone), {@code onRoundCleared}, {@code clearZombies} and
 *       {@code jumpToRound}/{@code clearZombies}/{@code spawnRound} cleanup
 *       ordering;</li>
 *   <li>{@code M4Runtime}: the six facade wrappers delegate to
 *       {@code PowerUpService} and the legacy location-only kill overload is
 *       kept;</li>
 *   <li>{@code PowerUpService}: no round-start floor spawn remains, the hover
 *       block-Y fix + designated-monster assignment remain, and the i18n-dev
 *       language overloads / DropState.lang are preserved.</li>
 * </ul>
 *
 * <p>Source lookup walks up from the working directory and also checks the
 * {@code plugin/} and {@code 09_AA复刻/plugin/} sub-directories, so it works
 * whether run from the project root, {@code plugin/}, or the workspace root.
 * Prints {@code POWERUP_WIRING_SELFTEST_PASS=<n>}.</p>
 */
public final class PowerUpWiringSelfTest {
    private static final Pattern WHITESPACE = Pattern.compile("\\s+");
    private static int passed = 0;

    private static void check(final boolean ok, final String name) {
        if (!ok) {
            throw new AssertionError("FAIL: " + name);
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

    public static void main(final String[] args) {
        final String zm = readSource(
                "src/main/java/io/github/zombiesaa/zombie/ZombieManager.java");
        final String m4 = readSource(
                "src/main/java/io/github/zombiesaa/components/M4Runtime.java");
        final String pus = readSource(
                "src/main/java/io/github/zombiesaa/components/PowerUpService.java");

        // ---------------- ZombieManager wiring ----------------
        final int beginRound = zm.indexOf(
                "if (!session.beginRound(round.number(), round.totalZombies())) { return; }");
        final int roundStarted = zm.indexOf(
                "m4Runtime.onRoundStartedPowerUps(round.number(), round.totalZombies());");
        check(beginRound >= 0, "ZombieManager.spawnRound still calls session.beginRound(round.number(), round.totalZombies())");
        check(roundStarted > beginRound,
                "spawnRound: onRoundStartedPowerUps(...) is called after beginRound succeeds");
        check(zm.indexOf("showRoundBanner(round.number());") > roundStarted,
                "spawnRound: the power-up table is prepared before the round banner / waves");

        check(zm.contains("m4Runtime.onZombieSpawned(trackedId, round); return living;"),
                "spawnZombieAt: every successful tracked spawn calls onZombieSpawned(trackedId, round) right before return living");
        check(zm.indexOf("m4Runtime.onZombieSpawned(trackedId, round);")
                        > zm.indexOf("zombies.put(trackedId, new TrackedZombie(living, kind));"),
                "spawnZombieAt: the spawn hook runs only after the tracked registration (not on early failures)");

        check(zm.contains("m4Runtime.onZombieKilled(entityId, event.getEntity().getLocation().clone(), "
                        + "powerUpDropChance, powerUpDropLifetimeSeconds);"),
                "handleEntityDeath: calls onZombieKilled(entityId, deathLocation, chance, lifetime) with the dying UUID");
        check(!zm.contains("m4Runtime.onZombieKilled(event.getEntity().getLocation().clone(),"),
                "handleEntityDeath: the old location-only onZombieKilled(location, ...) call is gone");

        final int onRoundCleared = zm.indexOf("protected void onRoundCleared() {");
        final int roundClearedHook = zm.indexOf("m4Runtime.onRoundClearedPowerUps();");
        final int startNextRound = zm.indexOf("protected void startNextRound() {");
        check(onRoundCleared >= 0 && roundClearedHook > onRoundCleared && roundClearedHook < startNextRound,
                "onRoundCleared: calls onRoundClearedPowerUps() after the round-clear guard (inside onRoundCleared)");

        final int clearZombies = zm.indexOf("protected void clearZombies() {");
        final int zombiesClearedHook = zm.indexOf("m4Runtime.onZombiesClearedPowerUps();");
        final int downPlayerLegacy = zm.indexOf("protected void downPlayer(final Player player) {");
        check(clearZombies >= 0 && zombiesClearedHook > clearZombies
                        && (downPlayerLegacy < 0 || zombiesClearedHook < downPlayerLegacy),
                "clearZombies: calls onZombiesClearedPowerUps() inside clearZombies");

        final int jumpToRound = zm.indexOf("protected boolean jumpToRound(final int roundNumber) {");
        final int roundSkippedHook = zm.indexOf("m4Runtime.onRoundSkippedPowerUps();");
        final int jumpClearSpawn = zm.indexOf("clearZombies(); spawnRound(target.number());", jumpToRound);
        check(jumpToRound >= 0 && roundSkippedHook > jumpToRound && jumpClearSpawn > roundSkippedHook,
                "jumpToRound (skipround): calls onRoundSkippedPowerUps() before clearZombies() + spawnRound(target)");

        // ---------------- M4Runtime facade wrappers ----------------
        check(m4.contains("public void onRoundStartedPowerUps(final int round, final int totalZombies) { "
                        + "try { powerUps.onRoundStarted(round, totalZombies);"),
                "M4Runtime.onRoundStartedPowerUps delegates to PowerUpService.onRoundStarted");
        check(m4.contains("public void onZombieSpawned(final UUID entityId, final int round) { "
                        + "try { powerUps.onZombieSpawned(entityId, round);"),
                "M4Runtime.onZombieSpawned delegates to PowerUpService.onZombieSpawned");
        check(m4.contains("public void onZombieKilled(final UUID entityId, final Location deathLocation, "
                        + "final double dropChance, final int lifetimeSeconds) { "
                        + "try { powerUps.onZombieKilled(entityId, deathLocation, dropChance, lifetimeSeconds);"),
                "M4Runtime.onZombieKilled(UUID, Location, double, int) delegates to the identity overload");
        check(m4.contains("public List<PowerUpType> onRoundClearedPowerUps() { "
                        + "try { return powerUps.onRoundCleared();"),
                "M4Runtime.onRoundClearedPowerUps delegates to PowerUpService.onRoundCleared");
        check(m4.contains("public void onZombiesClearedPowerUps() { "
                        + "try { powerUps.onZombiesCleared();"),
                "M4Runtime.onZombiesClearedPowerUps delegates to PowerUpService.onZombiesCleared");
        check(m4.contains("public void onRoundSkippedPowerUps() { "
                        + "try { powerUps.onRoundSkipped();"),
                "M4Runtime.onRoundSkippedPowerUps delegates to PowerUpService.onRoundSkipped");
        check(m4.contains("public void onZombieKilled(final Location deathLocation, final double dropChance, "
                        + "final int lifetimeSeconds) { try { powerUps.onZombieKilled(deathLocation, dropChance, lifetimeSeconds);"),
                "M4Runtime keeps the legacy location-only onZombieKilled(Location, double, int) overload");

        // ---------------- PowerUpService: mechanism + preserved i18n ----------------
        check(!pus.contains("safeDropSpot"), "PowerUpService: no round-start floor-spawn helper remains");
        check(!pus.contains("DROP_SPOT_OFFSETS"), "PowerUpService: old DROP_SPOT_OFFSETS table removed");
        check(pus.contains("private final PowerUpDropAssignments dropAssignments = new PowerUpDropAssignments();"),
                "PowerUpService: holds the designated-monster assignment table");
        check(pus.contains("final double worldTop = y + box.getMaxY();"),
                "PowerUpService.hoverLocation: adds the block Y to block-relative collision boxes (y=3.0 fix)");
        check(pus.contains("dropAssignments.onZombieKilled(entityId)"),
                "PowerUpService.onZombieKilled(UUID,...): consumes the designated-monster assignment by UUID");
        check(pus.contains("PowerUpType scheduled = dropAssignments.onUnidentifiedZombieKilled();"),
                "PowerUpService: keeps the transitional kill-ordinal fallback for the legacy hook");
        check(pus.contains("spawnPowerUpDrop(deathLocation, scheduled, lifetimeSeconds);"),
                "PowerUpService: a scheduled drop spawns at the monster's death location");
        check(pus.contains("onRoundStarted(final int round, final int totalZombies) {")
                        && pus.contains("onZombieSpawned(final UUID entityId, final int round) {")
                        && pus.contains("onRoundCleared() {") && pus.contains("onZombiesCleared() {")
                        && pus.contains("onRoundSkipped() {"),
                "PowerUpService exposes onRoundStarted/onZombieSpawned/onRoundCleared/onZombiesCleared/onRoundSkipped");
        check(pus.contains("RANDOM_DROP_TYPES = List.of( PowerUpType.DOUBLE_GOLD, PowerUpType.CARPENTER, "
                        + "PowerUpType.BONUS_GOLD)"),
                "PowerUpService: random trio remains Double Gold / Carpenter / Bonus Gold");
        check(pus.contains("if (session == null || session.getPhase() != GamePhase.RUNNING || deathLocation == null "
                        + "|| deathLocation.getWorld() == null || dropChance <= 0.0) { return; }"),
                "PowerUpService: random drop roll still requires a RUNNING session, a world and a positive chance");
        check(pus.contains("if (!powerUpDrops.isEmpty()) {"), "PowerUpService: 'at most one unclaimed drop' gate kept");

        // i18n-dev's task-49 additions must survive this wiring pass.
        check(pus.contains("pickupAnnouncement(final String lang, final String playerName, "
                        + "final PowerUpType type) {"),
                "i18n preserved: pickupAnnouncement(lang, playerName, type) overload");
        check(pus.contains("dropTitle(final String lang, final PowerUpType type, final boolean whiteFlash) {"),
                "i18n preserved: dropTitle(lang, type, whiteFlash) overload");
        check(pus.contains("private final String lang;") && pus.contains("this.lang = TextLang.normalize(lang);"),
                "i18n preserved: DropState.lang");
        check(pus.contains("dropLanguage(dropLoc)") && pus.contains("dropTitle(state.lang, state.type, whiteFlash)"),
                "i18n preserved: spawn-time drop language + stored-language blink refresh");

        System.out.println("POWERUP_WIRING_SELFTEST_PASS=" + passed);
    }
}
