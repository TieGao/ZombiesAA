package io.github.zombiesaa.components;
import io.github.zombiesaa.components.M4Runtime;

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
        final String spawn = readSource(
                "src/main/java/io/github/zombiesaa/runtime/zombie/ZombieSpawnService.java");
        final String life = readSource(
                "src/main/java/io/github/zombiesaa/runtime/zombie/ZombieLifecycleService.java");
        final String m4 = readSource(
                "src/main/java/io/github/zombiesaa/components/M4Runtime.java");
        final String pus = readSource(
                "src/main/java/io/github/zombiesaa/components/PowerUpService.java");
        final String pdr = readSource(
                "src/main/java/io/github/zombiesaa/components/PowerUpDisplayRules.java");

        // ---------------- Zombie spawn/lifecycle wiring ----------------
        final int beginRound = spawn.indexOf(
                "if (!host.session().beginRound(round.number(), round.totalZombies())) { return; }");
        final int roundStarted = spawn.indexOf(
                "host.m4Runtime().onRoundStartedPowerUps(round.number(), round.totalZombies());");
        check(beginRound >= 0, "ZombieManager.spawnRound still calls session.beginRound(round.number(), round.totalZombies())");
        check(roundStarted > beginRound,
                "spawnRound: onRoundStartedPowerUps(...) is called after beginRound succeeds");
        check(spawn.indexOf("host.showRoundBanner(DifficultyRoundRules.displayRound(", roundStarted) > roundStarted,
                "spawnRound: the power-up table is prepared before the round banner / waves");

        check(spawn.contains("host.m4Runtime().onZombieSpawned(trackedId, round); return living;"),
                "spawnZombieAt: every successful tracked spawn calls onZombieSpawned(trackedId, round) right before return living");
        check(spawn.indexOf("host.m4Runtime().onZombieSpawned(trackedId, round);")
                        > spawn.indexOf("zombies.put(trackedId, new TrackedZombie(living, kind));"),
                "spawnZombieAt: the spawn hook runs only after the tracked registration (not on early failures)");

        check(life.contains("host.m4Runtime().onZombieKilled(entityId, event.getEntity().getLocation().clone(), "
                        + "host.powerUpDropChance(), host.powerUpDropLifetimeSeconds());"),
                "handleEntityDeath: calls onZombieKilled(entityId, deathLocation, chance, lifetime) with the dying UUID");
        check(!life.contains("host.m4Runtime().onZombieKilled(event.getEntity().getLocation().clone(),"),
                "handleEntityDeath: the old location-only onZombieKilled(location, ...) call is gone");

        final int onRoundCleared = life.indexOf("public void onRoundCleared() {");
        final int roundClearedHook = life.indexOf("host.m4Runtime().onRoundClearedPowerUps();");
        final int startNextRound = life.indexOf("public void startNextRound() {");
        check(onRoundCleared >= 0 && roundClearedHook > onRoundCleared && roundClearedHook < startNextRound,
                "onRoundCleared: calls onRoundClearedPowerUps() after the round-clear guard (inside onRoundCleared)");

        final int clearZombies = life.indexOf("public void clearZombies() {");
        final int zombiesClearedHook = life.indexOf("host.m4Runtime().onZombiesClearedPowerUps();");
        final int downPlayerLegacy = life.indexOf("public void downPlayer(final Player player) {");
        check(clearZombies >= 0 && zombiesClearedHook > clearZombies
                        && (downPlayerLegacy < 0 || zombiesClearedHook < downPlayerLegacy),
                "clearZombies: calls onZombiesClearedPowerUps() inside clearZombies");

        final int jumpToRound = life.indexOf("public boolean jumpToRound(final int roundNumber) {");
        final int roundSkippedHook = life.indexOf("host.m4Runtime().onRoundSkippedPowerUps();");
        final int jumpClearSpawn = life.indexOf("clearZombies(); host.spawnRound(target.number());", jumpToRound);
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
        // R2-04: the per-kill random pool is no longer an AA-only constant in
        // PowerUpService; it is read from the active map's PowerUpPolicy
        // (AA keeps the same trio/order: Double Gold / Carpenter / Bonus Gold).
        check(!pus.contains("RANDOM_DROP_TYPES"),
                "PowerUpService: AA-only RANDOM_DROP_TYPES constant is gone (pool comes from the active rules)");
        check(pus.contains("final List<PowerUpType> randomPool = randomDropTypes(host.game.currentMapRules().powerUps());"),
                "PowerUpService: random-drop pool is read from the active map rules' PowerUpPolicy");
        check(pus.contains("private static List<PowerUpType> randomDropTypes(final PowerUpPolicy policy) { "
                        + "return toRuntimeTypes(policy.randomDropPool()); }"),
                "PowerUpService.randomDropTypes maps PowerUpPolicy.randomDropPool() in policy order");
        check(pus.contains("if (session == null || session.getPhase() != GamePhase.RUNNING || deathLocation == null "
                        + "|| deathLocation.getWorld() == null || dropChance <= 0.0) { return; }"),
                "PowerUpService: random drop roll still requires a RUNNING session, a world and a positive chance");
        check(pus.contains("if (!powerUpDrops.isEmpty()) {"), "PowerUpService: 'at most one unclaimed drop' gate kept");

        // ---------------- task-23: drops are real dropped Item entities ----------------
        check(pus.contains("world.spawn(hoverLoc, Item.class, d -> {"),
                "task-23: the main power-up pick-up is spawned as a real dropped Item entity");
        check(!pus.contains("world.spawn(hoverLoc, ItemDisplay.class"),
                "task-23: no static ItemDisplay is spawned for power-up drops any more");
        check(pus.contains("world.spawn(titleLoc, TextDisplay.class, t -> {"),
                "task-23: the separate floating TextDisplay title is kept");
        check(pus.contains("d.setGravity(false);") && pus.contains("d.setVelocity(new Vector(0.0, 0.0, 0.0));"),
                "task-23: Item gravity/velocity are off so it stays at the hoverLocation height (floor top + 2)");
        check(pus.contains("d.setUnlimitedLifetime(true);"),
                "task-23: Item never naturally despawns (unlimited lifetime / no age-based despawn)");
        check(pus.contains("d.setPickupDelay(PowerUpDisplayRules.VANILLA_NEVER_PICKUP_DELAY);"),
                "task-23: Item pickup delay is the vanilla never-auto-pickup sentinel (32767)");
        check(pus.contains("d.setCanMobPickup(false);"),
                "task-23: mobs cannot pick up the dropped power-up Item");
        check(pus.contains("d.setInvulnerable(true);") && pus.contains("d.setPersistent(true);"),
                "task-23: Item is invulnerable + persistent (fire/lava/explosion/chunk unload safe)");
        check(pus.contains("d.setCustomNameVisible(false);"),
                "task-23: no duplicate vanilla Item nameplate (the TextDisplay title is the only label)");
        check(pus.contains("d.setItemStack(stack);")
                        && pus.contains("d.getPersistentDataContainer().set(powerUpKey, PersistentDataType.STRING, type.getId());"),
                "task-23: dropped Item keeps the type ItemStack (display name/lore/head) and the m4_power_up PDC tag");
        check(pus.contains("powerUpDrops.put(drop.getUniqueId(), new DropState(type, expiresAt, startWhite, "
                        + "label.getUniqueId(), lang, hoverLoc.clone()));"),
                "task-23: tracking map is keyed by the dropped Item entity UUID (title UUID kept in DropState)");
        check(pus.contains("!(entity instanceof Item))")
                        && pus.contains("!(entity instanceof Item drop) || !drop.isValid()")
                        && pus.contains("!(Bukkit.getEntity(entry.getKey()) instanceof Item drop) || !drop.isValid()"),
                "task-23: prune / expiry-blink / proximity-sweep all treat the tracked entity as a real Item");
        check(pus.contains("final Location at = drop.getLocation();")
                        && pus.contains("PowerUpDisplayRules.isWithinPickupRange(at.getX(), at.getY(), at.getZ(),"),
                "task-23: manual proximity pickup uses the Item entity position (hover height)");
        check(pus.contains("private void removeDropEntity(final Item item) {"),
                "task-23: defensive EntityPickupItemEvent path removes the Item + title via removeDropEntity");
        check(pus.contains("if (!applyPowerUp(player, type, \"pickup\")) { return; }"),
                "task-23: a failed applyPowerUp (e.g. used Bonus Gold) never consumes the drop");
        check(pus.contains("sweepTagged(world.getEntitiesByClass(Item.class));")
                        && pus.contains("sweepTagged(world.getEntitiesByClass(ItemDisplay.class));")
                        && pus.contains("sweepTagged(world.getEntitiesByClass(TextDisplay.class));"),
                "task-23: cleanup sweeps tagged Items, legacy ItemDisplays and TextDisplays by PDC");
        check(m4.contains("public void onPickupPowerUp(final EntityPickupItemEvent event) { powerUps.onPickupPowerUp(event); }"),
                "M4Runtime still forwards EntityPickupItemEvent to the defensive power-up handler");
        check(pdr.contains("public static final int VANILLA_NEVER_PICKUP_DELAY = 32_767;"),
                "PowerUpDisplayRules: VANILLA_NEVER_PICKUP_DELAY = 32767");
        check(pdr.contains("public static final double ITEM_HOVER_ABOVE_FLOOR = 1.0;")
                && pdr.contains("public static final double TITLE_ABOVE_ITEM = 0.8;"),
                "PowerUpDisplayRules: one-block hover (1.0) and title offset (0.8)");
        check(pus.contains("final Location hoverLoc = hoverLocation(dropLoc);"),
                "task-23: hoverLocation (itemY = floor top + 2) still feeds the Item spawn location");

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
        // 2026-12-23 follow-up: pickup banner still goes to every online session
        // player as just the power-up's name in its theme colour (no prefix), but
        // is now rendered in the SUBTITLE slot (empty main title) with a 4 s stay.
        check(pus.contains("showPickupSubtitle(type);"),
                "pickup subtitle: ACTIVATED branch calls showPickupSubtitle(type)");
        check(!pus.contains("showPickupTitle("),
                "pickup subtitle: old main-title showPickupTitle is gone");
        check(pus.contains("private void showPickupSubtitle(final PowerUpType type) {")
                        && pus.contains("for (final GamePlayer gp : session.getPlayers()) {")
                        && pus.contains("viewer.showTitle(Title.title(Component.empty(), subtitle, times));"),
                "pickup subtitle: broadcast to every online session player as subtitle (empty main title)");
        check(pus.contains("Component.text(PowerUpPickupFeedback.title(type, lang),")
                        && pus.contains("themeColor(type), TextDecoration.BOLD);"),
                "pickup subtitle: subtitle is the power-up name in its theme colour");
        check(pus.contains("Duration.ofMillis(PowerUpPickupFeedback.TITLE_STAY_MILLIS)"),
                "pickup subtitle: stay duration comes from TITLE_STAY_MILLIS (4 s)");
        check(pus.contains("showPickupSubtitle(type);")
                        && pus.indexOf("showPickupSubtitle(type);") > pus.indexOf("if (source != null) {"),
                "pickup subtitle: shown even when source is null (not picker-gated)");

        System.out.println("POWERUP_WIRING_SELFTEST_PASS=" + passed);
    }
}
