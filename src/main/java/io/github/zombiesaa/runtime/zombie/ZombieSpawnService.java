package io.github.zombiesaa.runtime.zombie;

import io.github.zombiesaa.runtime.GameManager;
import io.github.zombiesaa.compat.CubeMobCompat;
import io.github.zombiesaa.core.session.DifficultyRoundRules;
import io.github.zombiesaa.core.session.DifficultyRules;
import io.github.zombiesaa.core.session.GamePhase;
import io.github.zombiesaa.core.session.GamePlayer;
import io.github.zombiesaa.core.session.GameIntroText;
import io.github.zombiesaa.core.map.MapRules;
import io.github.zombiesaa.map.RoundDefinition;
import io.github.zombiesaa.map.SpawnPointDefinition;
import io.github.zombiesaa.map.SpawnPos;
import io.github.zombiesaa.core.content.ZombieKind;
import io.github.zombiesaa.zombie.AaDamageRules;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.Sound;
import org.bukkit.World;
import org.bukkit.attribute.Attribute;
import org.bukkit.attribute.AttributeInstance;
import org.bukkit.block.Block;
import org.bukkit.entity.AbstractSkeleton;
import org.bukkit.entity.Entity;
import org.bukkit.entity.EntityType;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Mob;
import org.bukkit.entity.Player;
import org.bukkit.entity.PigZombie;
import org.bukkit.entity.Zombie;
import org.bukkit.event.entity.EntityDamageByEntityEvent;
import org.bukkit.event.entity.EntityDamageEvent;
import org.bukkit.inventory.EntityEquipment;
import org.bukkit.inventory.EquipmentSlot;
import org.bukkit.inventory.ItemStack;
import io.papermc.paper.datacomponent.DataComponentTypes;
import org.bukkit.persistence.PersistentDataType;
import org.bukkit.scheduler.BukkitTask;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.UUID;
import java.util.concurrent.ThreadLocalRandom;
import java.util.logging.Level;
import io.github.zombiesaa.zombie.ZombieManager;
import io.github.zombiesaa.zombie.CubeGroundMovement;
import io.github.zombiesaa.zombie.CubeGroundRules;
import io.github.zombiesaa.zombie.CubeSplitRules;
import io.github.zombiesaa.zombie.ElderGuardianWarningSequence;
import io.github.zombiesaa.zombie.EndgameRules;
import io.github.zombiesaa.zombie.FireballRules;
import io.github.zombiesaa.zombie.GiantWarningSequence;
import io.github.zombiesaa.zombie.HeavyMobRules;
import io.github.zombiesaa.zombie.RangedCombatRules;
import io.github.zombiesaa.zombie.SpecialMobRules;
import io.github.zombiesaa.zombie.StrengthRules;
import io.github.zombiesaa.zombie.UfoDropRules;
import io.github.zombiesaa.zombie.UfoOpeningAnimation;
import io.github.zombiesaa.zombie.VanillaMobVariants;
import io.github.zombiesaa.zombie.ZombieAppearance;
import io.github.zombiesaa.zombie.ZombieCollisionTeams;
import io.github.zombiesaa.zombie.ZombieRoundStats;
import io.github.zombiesaa.zombie.ZombieTags;
import io.github.zombiesaa.runtime.RuntimeSupport.TrackedZombie;


/**
 * Zombie spawn service (R4-03c): round/wave scheduling, giant warnings, spawn placement and spawnZombieAt; owns the spawn counters and giant warning task list.
 * Live runtime is reached through the {@link ZombieManager} host (no state copies).
 */
public final class ZombieSpawnService implements ZombieOperations.SpawnOperations {

    private final GameManager host;
    private int roundSpawnIndex;
    private int spawningWaveIndex = -1;
    private int spawningWaveAtSeconds = -1;
    /** Active RIP R106-R135 round affixes rolled once at the start of the round. */
    private List<io.github.zombiesaa.zombie.RipRoundAffix> activeRipAffixes = List.of();
    /** Shuffled Giant spawn points for the currently releasing wave (prevents stacking 2+ Giants on one spot). */
    private List<io.github.zombiesaa.map.SpawnPos> waveGiantSpawnDeck = List.of();
    private int waveGiantSpawnCursor;
    private final List<org.bukkit.scheduler.BukkitTask> giantWarningTasks = new ArrayList<>();
    private static final org.bukkit.NamespacedKey GIANT_WARNING_UNTIL_KEY =
            new org.bukkit.NamespacedKey("zombiesaa", "giant_warning_until");
    /** Per-wave kill tracking for EARLY_WAVE_ADVANCE (>95% EZ / >70% Normal / >50% RIP). */
    private final java.util.Map<UUID, Integer> waveMembership = new java.util.HashMap<>();
    private int activeWaveIndex = -1;
    private int activeWaveTotal = 0;
    private int activeWaveKilled = 0;
    /** Wave index whose EARLY_WAVE_ADVANCE already resolved (advanced or blocked); -1 = none. */
    private int earlyAdvanceDecidedWave = -1;
    private int activeRoundNumber = -1;
    private int activeWaveGeneration = -1;
    private long activeRoundStartMillis = 0L;


    public ZombieSpawnService(final GameManager host) {
        if (host == null) {
            throw new NullPointerException("host");
        }
        this.host = host;
    }

    private static void cancelTask(final BukkitTask task) {
        if (task != null) {
            try {
                task.cancel();
            } catch (final RuntimeException ignored) {
                // already cancelled
            }
        }
    }


    @Override
    public int nextRoundSpawnIndex() {
        return roundSpawnIndex++;
    }

    @Override
    public int spawningWaveIndex() {
        return spawningWaveIndex;
    }

    @Override
    public int spawningWaveAtSeconds() {
        return spawningWaveAtSeconds;
    }

    /** Plays one UFO warning sound (Elder Guardian curse, pitch 1.4) at every participant's own position. */
    private void playUfoWarningSound() {
        final boolean played = playWarningSound(Sound.ENTITY_ELDER_GUARDIAN_CURSE,
                ElderGuardianWarningSequence.VOLUME, ElderGuardianWarningSequence.PITCH);
        // 1 sound = 1 glass growth segment ("每响一次警告 玻璃长出来一段").
        // Guarded by session/phase inside playWarningSound, so glass only grows
        // on a sound that actually played, and only while R10 opening is active.
        if (played && host.session() != null) {
            host.onUfoWarningSoundPlayed(host.session().getRound());
        }
    }

    /** Plays one Giant {@code converted} warning sound (pitch 2.0) at every participant. */
    private void playGiantConvertedSound() {
        final boolean played = playWarningSound(Sound.ENTITY_ZOMBIE_VILLAGER_CONVERTED,
                GiantWarningSequence.VOLUME, GiantWarningSequence.CONVERTED_PITCH);
        if (played && host.activeWorld() != null) {
            host.activeWorld().getPersistentDataContainer().set(
                    GIANT_WARNING_UNTIL_KEY, org.bukkit.persistence.PersistentDataType.LONG,
                    System.currentTimeMillis() + 9_500L);
        }
    }

    /** Plays the Giant {@code cure} warning sound (pitch 0.5) at every participant. */
    private void playGiantCureSound() {
        final boolean played = playWarningSound(Sound.ENTITY_ZOMBIE_VILLAGER_CURE,
                GiantWarningSequence.VOLUME, GiantWarningSequence.CURE_PITCH);
        if (played && host.activeWorld() != null) {
            host.activeWorld().getPersistentDataContainer().set(
                    GIANT_WARNING_UNTIL_KEY, org.bukkit.persistence.PersistentDataType.LONG,
                    System.currentTimeMillis() + 3_500L);
        }
    }

    /**
     * Spawns one wave zombie at an explicit {@code location} with its wave
     * starting stats: task-37 small blobs spawn at NBT Size 0 (Magma Blob base
     * 50 HP; Slime base 25 HP [remake]) and grow per stage to Slime Size 8 /
     * Magma Size 9 within ~25 s. Everything else spawns at its appearance size
     * / kind stats. Does NOT touch remainingZombies (caller does).
     */
    public LivingEntity spawnWaveZombieAt(final ZombieKind kind, final Location location) {
        final LivingEntity spawned;
        if (CubeSplitRules.grows(kind)) {
            final int start = CubeSplitRules.INITIAL_GROWTH_SIZE;
            spawned = spawnZombieAt(kind, location, start, CubeSplitRules.growthHealth(kind, start),
                    CubeSplitRules.growthAttackDamage(kind, start), true);
        } else {
            spawned = spawnZombieAt(kind, location, -1, -1.0, -1.0);
        }
        // EARLY_WAVE_ADVANCE kill accounting: every zombie that belongs to a
        // released wave is registered against that wave here. This is the only
        // wave-spawn entry point (normal window spawns, R10+ UFO airdrops and
        // the World Ender all route through it), so split children created via
        // spawnZombieAt by ZombieCubeService / DeadEndMobService stay out of
        // the count and cannot inflate the kill ratio.
        if (spawned != null && spawningWaveIndex >= 0) {
            waveMembership.put(spawned.getUniqueId(), spawningWaveIndex);
        }
        return spawned;
    }

    /**
     * Picks a random Ghast ring point: one of the configured
     * {@code ghast-spawn-points} (8 points on the R=8 ring around (0,84,12)) with
     * x/z jitter ±1, requiring a clear 4×4×4 space (ghast collision box) at
     * feet..feet+3. Returns null when no candidate is clear (caller falls back
     * to the window spawn).
     */
    private Location pickGhastSpawnLocation() {
        final List<SpawnPos> pts = host.activeMap().ghastSpawnPoints();
        if (pts == null || pts.isEmpty()) {
            return null;
        }
        final ThreadLocalRandom rnd = ThreadLocalRandom.current();
        for (int attempt = 0; attempt < 24; attempt++) {
            final SpawnPos g = pts.get(rnd.nextInt(pts.size()));
            final int x = (int) Math.floor(g.x()) + rnd.nextInt(3) - 1;
            final int z = (int) Math.floor(g.z()) + rnd.nextInt(3) - 1;
            final int y = (int) Math.floor(g.y());
            boolean clear = true;
            for (int dx = -1; dx <= 1 && clear; dx++) {
                for (int dz = -1; dz <= 1 && clear; dz++) {
                    for (int dy = 0; dy <= 3; dy++) {
                        if (!host.activeWorld().getBlockAt(x + dx, y + dy, z + dz).getType().isAir()) {
                            clear = false;
                            break;
                        }
                    }
                }
            }
            if (clear) {
                // 2026-12-20 15:0x: yaw 0 / pitch 0. The old pitch 180 was an
                // attempt to flip the Ghast by spawn rotation and never worked;
                // the upside-down look is now the vanilla "Dinnerbone" name-tag
                // easter egg (see spawnZombieAt), which needs a level body.
                // 2026-12-20 15:1x: yaw 0 is only the initial facing; the Ghast
                // then turns toward the nearest living player every tick in
                // lookGhastAtPlayer(), pitch stays 0.
                return new Location(host.activeWorld(), x + 0.5, y, z + 0.5, 0.0f, 0.0f);
            }
        }
        return null;
    }

    /**
     * Picks one of the configured fixed Giant spawn points directly.
     *
     * <p>2026-12-22 user: the Giant fixed points are the complete spawn rule.
     * There is no ±1 jitter, no y-lift, no feet/head-air + solid-floor check
     * and no 5x5 neighbourhood clearance scan. The configured integer x/z is
     * a block column, so the entity is centred at {@code x+0.5}/{@code z+0.5};
     * y is used as the feet height. Park centre (0,72,12) is carpet, which is
     * exactly why the old air-only check could never spawn a Giant there.</p>
     */
    private Location pickFixedGiantSpawnLocation() {
        final List<io.github.zombiesaa.map.SpawnPos> pts = host.activeMap().giantSpawnPoints();
        if (pts == null || pts.isEmpty()) {
            return null;
        }
        final io.github.zombiesaa.map.SpawnPos g;
        if (!waveGiantSpawnDeck.isEmpty()) {
            g = waveGiantSpawnDeck.get(waveGiantSpawnCursor % waveGiantSpawnDeck.size());
            waveGiantSpawnCursor++;
        } else {
            g = pts.get(ThreadLocalRandom.current().nextInt(pts.size()));
        }
        return new Location(host.activeWorld(),
                (int) Math.floor(g.x()) + 0.5,
                (int) Math.floor(g.y()),
                (int) Math.floor(g.z()) + 0.5);
    }

    /**
     * Picks a street spawn column for non-Giant street mobs (Iron Golem and
     * cubes). This keeps the previous x/z ±1 jitter, feet/head-air check,
     * solid-floor check and upward y retry (at most 3 blocks). Giants do not
     * use this method; they use {@link #pickFixedGiantSpawnLocation()}.
     * Returns null when no valid column exists.
     */
    public Location pickStreetSpawnLocation() {
        final List<io.github.zombiesaa.map.SpawnPos> pts = host.activeMap().giantSpawnPoints();
        if (pts == null || pts.isEmpty()) {
            return null;
        }
        final ThreadLocalRandom rnd = ThreadLocalRandom.current();
        // Exact configured points first, then jittered attempts around them.
        for (int attempt = 0; attempt < pts.size() * 8; attempt++) {
            final io.github.zombiesaa.map.SpawnPos g = pts.get(attempt % pts.size());
            final boolean exact = attempt < pts.size();
            final int jitterX = exact ? 0 : rnd.nextInt(3) - 1;
            final int jitterZ = exact ? 0 : rnd.nextInt(3) - 1;
            final int x = (int) Math.floor(g.x()) + jitterX;
            final int z = (int) Math.floor(g.z()) + jitterZ;
            int y = (int) Math.floor(g.y());
            for (int k = 0; k < 4; k++, y++) {
                final Block feet = host.activeWorld().getBlockAt(x, y, z);
                final Block head = host.activeWorld().getBlockAt(x, y + 1, z);
                final Block below = host.activeWorld().getBlockAt(x, y - 1, z);
                if (feet.getType().isAir() && head.getType().isAir()
                        && !below.getType().isAir() && below.getType().isSolid()) {
                    return new Location(host.activeWorld(), x + 0.5, y, z + 0.5);
                }
            }
        }
        return null;
    }

    /**
     * Per-player warning playback at the player's own position (always audible).
     * Returns true when the sound was actually played (session RUNNING), false when skipped.
     */
    private boolean playWarningSound(final Sound sound, final float volume, final float pitch) {
        if (host.session() == null || host.session().getPhase() != GamePhase.RUNNING) {
            return false;
        }
        for (final GamePlayer gp : host.session().getPlayers()) {
            final Player player = Bukkit.getPlayer(gp.getUuid());
            if (player != null && player.isOnline()) {
                player.playSound(player.getLocation(), sound, volume, pitch);
            }
        }
        return true;
    }

    /** Cancels every pending UFO / Giant warning sound task of the current round. */
    public void cancelGiantWarnings() {
        for (final org.bukkit.scheduler.BukkitTask task : giantWarningTasks) {
            cancelTask(task);
        }
        giantWarningTasks.clear();
        if (host.activeWorld() != null) {
            host.activeWorld().getPersistentDataContainer().remove(GIANT_WARNING_UNTIL_KEY);
        }
    }

    /**
     * Releases one scheduled wave of the round. Runs on the main thread (the
     * delayed task or the immediate loop in {@link #spawnRound(int)}).
     */
    public void spawnWave(final int roundNumber, final int waveIndex, final int generation,
                             final long roundStartMillis) {
        if (host.session() == null || host.session().getPhase() != GamePhase.RUNNING || host.activeMap() == null
                || generation != host.waveGeneration() || host.session().getRound() != roundNumber) {
            return;
        }
        final RoundDefinition round = host.activeMap().round(roundNumber, host.session().getDifficulty(),
                host.session().isRipExtendedActive()).orElse(null);
        if (round == null || waveIndex < 0 || waveIndex >= round.waveCount()
                || waveIndex >= host.wavesReleased().length || host.wavesReleased()[waveIndex]) {
            return;
        }
        // Track each wave individually (instead of "index < wavesSpawned") so
        // a later wave firing first can never cause an earlier wave to be
        // silently dropped and its zombies() to remain in `remainingZombies`
        // forever (which would soft-lock the round).
        host.wavesReleased()[waveIndex] = true;
        host.incrementWavesSpawned();
        final io.github.zombiesaa.map.WaveDefinition wave = round.waves().get(waveIndex);
        activeWaveIndex = waveIndex;
        int wavePlannedCount = 0;
        for (final int cnt : wave.zombies().values()) {
            wavePlannedCount += Math.max(0, cnt);
        }
        activeWaveTotal = wavePlannedCount;
        activeWaveKilled = 0;
        earlyAdvanceDecidedWave = -1;
        activeRoundNumber = roundNumber;
        activeWaveGeneration = generation;
        activeRoundStartMillis = roundStartMillis;
        // Task-39 (lead-confirmed): from R10 on, wave0 of every round is
        // airdropped as a whole wave using the existing wave kinds/counts
        // unchanged (no extra squad, no multiplier). Later waves spawn
        // normally, except Sentinel, which is ALWAYS UFO-delivered in any
        // round/wave and never window-spawned (tofix3).
        // 2026-12-20 task-29: expose this wave's index / scheduled offset to
        // spawnZombieAt (Rainbow Giant sword choice: R85 last, R95 last two,
        // all R90/R100). 2026-12-21 Iron Golem authoritative table: the same
        // fields now also drive HP (4-arg maxHealth), movement speed and the
        // manual melee damage. Both spawnZombie and spawnUfoDropZombie(R10+
        // whole-wave W1 airdrops, incl. the R41/R46 W1 golems) run inside this
        // try block, so both paths see the wave context. Spawning is
        // synchronous on the main thread; the previous values are restored in
        // finally so nested / unrelated spawns are unaffected (outside
        // spawnWave the fields stay -1 = Wave 1).
        final int previousWaveIndex = spawningWaveIndex;
        final int previousWaveAtSeconds = spawningWaveAtSeconds;
        final List<io.github.zombiesaa.map.SpawnPos> previousGiantDeck = waveGiantSpawnDeck;
        final int previousGiantCursor = waveGiantSpawnCursor;
        final boolean ufoEnabled = host.currentMapRules().ufoEnabled();
        spawningWaveIndex = waveIndex;
        spawningWaveAtSeconds = wave.atSeconds();
        final List<io.github.zombiesaa.map.SpawnPos> configuredGiants = host.activeMap().giantSpawnPoints();
        if (configuredGiants != null && !configuredGiants.isEmpty()) {
            final List<io.github.zombiesaa.map.SpawnPos> shuffled = new ArrayList<>(configuredGiants);
            java.util.Collections.shuffle(shuffled, ThreadLocalRandom.current());
            waveGiantSpawnDeck = shuffled;
        } else {
            waveGiantSpawnDeck = List.of();
        }
        waveGiantSpawnCursor = 0;
        try {
            for (final ZombieKind kind : ZombieKind.values()) {
                final int count = wave.zombies().getOrDefault(kind, 0);
                for (int i = 0; i < count; i++) {
                    if (ufoEnabled && UfoDropRules.shouldAirdrop(roundNumber, waveIndex, kind)) {
                        host.spawnUfoDropZombie(kind);
                    } else {
                        spawnZombie(kind, roundSpawnIndex++);
                    }
                }
            }
        } finally {
            spawningWaveIndex = previousWaveIndex;
            spawningWaveAtSeconds = previousWaveAtSeconds;
            waveGiantSpawnDeck = previousGiantDeck;
            waveGiantSpawnCursor = previousGiantCursor;
        }
        // ETA of the next pending wave, measured from the moment this wave
        // actually fired (tracks tick lag better than start + at).
        int nextPending = -1;
        for (int j = 0; j < host.wavesReleased().length; j++) {
            if (!host.wavesReleased()[j]) {
                nextPending = j;
                break;
            }
        }
        host.setNextWaveAtMillis(nextPending < 0 ? 0L
                : System.currentTimeMillis()
                + Math.max(0L, (round.waves().get(nextPending).atSeconds() - wave.atSeconds()) * 1000L));
        host.updateHud();
        if (!host.hasPendingWaves() && host.session() != null && host.session().getPhase() == GamePhase.RUNNING
                && host.session().isRoundClear()) {
            host.onRoundCleared();
        }
    }

    @Override
    public void onWaveZombieKilled(final UUID entityId) {
        if (entityId == null) {
            return;
        }
        final Integer waveIdx = waveMembership.remove(entityId);
        if (waveIdx == null || waveIdx != activeWaveIndex) {
            return;
        }
        if (host.session() == null || host.session().getPhase() != GamePhase.RUNNING
                || host.activeMap() == null || activeWaveTotal <= 0) {
            return;
        }
        if (!host.session().getGameplayOptions().earlyWaveAdvance()) {
            return;
        }
        // R135 Herobrine boss round never triggers early wave advance so O1 waves keep their scheduled timing.
        if (host.session().isRipExtendedActive()
                && activeRoundNumber == io.github.zombiesaa.zombie.EndgameRules.RIP_EXTENDED_FINAL_ROUND) {
            return;
        }
        activeWaveKilled++;
        final double threshold = switch (host.session().getDifficulty()) {
            case EZ -> 0.95;
            case NORMAL -> 0.70;
            case RIP -> 0.50;
        };
        if (((double) activeWaveKilled / activeWaveTotal) <= threshold) {
            return;
        }
        // Only one early-advance decision per wave: when the next wave is a
        // Giant the advance is refused above, and every later kill this wave
        // would otherwise re-run the whole cancel/re-schedule dance.
        if (earlyAdvanceDecidedWave == activeWaveIndex) {
            return;
        }
        earlyAdvanceDecidedWave = activeWaveIndex;
        final int roundNumber = activeRoundNumber;
        final int generation = activeWaveGeneration;
        if (generation != host.waveGeneration() || host.session().getRound() != roundNumber) {
            return;
        }
        final RoundDefinition round = host.activeMap().round(roundNumber, host.session().getDifficulty(),
                host.session().isRipExtendedActive()).orElse(null);
        if (round == null) {
            return;
        }
        final int nextIdx = activeWaveIndex + 1;
        if (nextIdx < 0 || nextIdx >= round.waveCount()
                || nextIdx >= host.wavesReleased().length || host.wavesReleased()[nextIdx]) {
            return;
        }
        // Never fast-forward INTO a Giant wave: the 9 s converted/cure warning
        // only fits when that wave keeps its original timer, and skipping it
        // would drop a Giant on the players with no warning at all.
        if (hasGiantWave(round, nextIdx)) {
            return;
        }
        // Cancel old delayed timers for remaining waves and advance immediately to nextIdx!
        for (final BukkitTask task : host.waveTasks()) {
            cancelTask(task);
        }
        host.waveTasks().clear();
        final int baseAtSec = round.waves().get(nextIdx).atSeconds();
        spawnWave(roundNumber, nextIdx, generation, activeRoundStartMillis);
        // Re-schedule all subsequent unreleased waves relative to NOW using their original inter-wave delta.
        for (int j = nextIdx + 1; j < round.waveCount(); j++) {
            if (j < host.wavesReleased().length && host.wavesReleased()[j]) {
                continue;
            }
            final int futureIdx = j;
            final long delayTicks = Math.max(1L, (round.waves().get(j).atSeconds() - baseAtSec) * 20L);
            host.waveTasks().add(Bukkit.getScheduler().runTaskLater(host.plugin(),
                    () -> spawnWave(roundNumber, futureIdx, generation, activeRoundStartMillis),
                    delayTicks));
        }
        // Re-sync Giant warnings for any unreleased Giant waves after nextIdx relative to NOW.
        rescheduleRemainingGiantWarnings(round, nextIdx, baseAtSec, generation);
    }

    private void rescheduleRemainingGiantWarnings(final RoundDefinition round, final int releasedIdx,
                                                  final int baseAtSec, final int generation) {
        cancelGiantWarnings();
        if (round == null || host.session() == null || host.session().getPhase() != GamePhase.RUNNING) {
            return;
        }
        for (int j = releasedIdx + 1; j < round.waveCount(); j++) {
            if (j < host.wavesReleased().length && host.wavesReleased()[j]) {
                continue;
            }
            final io.github.zombiesaa.map.WaveDefinition wave = round.waves().get(j);
            boolean hasGiant = false;
            for (final ZombieKind kind : wave.zombies().keySet()) {
                if (ZombieManager.isGiantKind(kind)) {
                    hasGiant = true;
                    break;
                }
            }
            if (!hasGiant) {
                continue;
            }
            final int deltaTicks = Math.max(0, (wave.atSeconds() - baseAtSec) * 20);
            if (!GiantWarningSequence.fits(deltaTicks)) {
                continue;
            }
            final int startDelay = GiantWarningSequence.startDelayTicks(deltaTicks);
            for (final int offset : GiantWarningSequence.convertedOffsets()) {
                final int delay = startDelay + offset;
                if (delay <= 0) {
                    playGiantConvertedSound();
                    continue;
                }
                giantWarningTasks.add(Bukkit.getScheduler().runTaskLater(host.plugin(), () -> {
                    if (generation != host.waveGeneration() || host.session() == null
                            || host.session().getPhase() != GamePhase.RUNNING) {
                        return;
                    }
                    playGiantConvertedSound();
                }, delay));
            }
            final int cureDelay = startDelay + GiantWarningSequence.CURE_OFFSET_TICKS;
            if (cureDelay <= 0) {
                playGiantCureSound();
            } else {
                giantWarningTasks.add(Bukkit.getScheduler().runTaskLater(host.plugin(), () -> {
                    if (generation != host.waveGeneration() || host.session() == null
                            || host.session().getPhase() != GamePhase.RUNNING) {
                        return;
                    }
                    playGiantCureSound();
                }, cureDelay));
            }
        }
    }

    /** True when the wave at {@code waveIndex} contains at least one Giant kind. */
    private static boolean hasGiantWave(final RoundDefinition round, final int waveIndex) {
        if (round == null || waveIndex < 0 || waveIndex >= round.waveCount()) {
            return false;
        }
        for (final ZombieKind kind : round.waves().get(waveIndex).zombies().keySet()) {
            if (ZombieManager.isGiantKind(kind)) {
                return true;
            }
        }
        return false;
    }

    /**
     * Sends the Mega king spawn line once to every online participant in their
     * own client language ({@link GameIntroText#languageFor(java.util.Locale)}).
     * No-op for non-Mega kinds or when nobody is online.
     */
    private void announceMegaSpawn(final ZombieKind kind) {
        final NamedTextColor color = ZombieManager.megaSpawnColor(kind);
        if (color == null) {
            return;
        }
        for (final Player player : host.onlineParticipants()) {
            if (player == null || !player.isOnline()) {
                continue;
            }
            final String message = ZombieManager.megaSpawnMessage(kind, GameIntroText.languageFor(player.locale()));
            if (message != null) {
                player.sendMessage(Component.text(message, color));
            }
        }
    }

    private static String equippedHand(final LivingEntity entity) {
        final EntityEquipment gear = entity.getEquipment();
        return gear == null ? "AIR" : gear.getItemInMainHand().getType().name();
    }

    /**
     * Spawns, configures (appearance / attributes / equipment / PDC) and tracks
     * ONE zombie at an explicit location. Does NOT touch the remaining-zombie
     * counter: the caller does (round totals already include the wave zombies();
     * a split child adds one after each successful spawn).
     *
     * @param slimeSizeOverride &ge;0 overrides the appearance's slime/magma cube size (split children use the
     *                          stage-chain size 23→15→11→7→3→1→0; -1 = use appearance)
     * @param healthOverride    &gt;0 overrides {@code kind.maxHealth()} (split children: the stage HP
     *                          {@code 900/324/144/64/16/4/1} from {@link CubeSplitRules#splitHealth(int)})
     * @param attackOverride    &gt;0 overrides {@code kind.attackDamage()} (split children: scaled by size)
     * @return the tracked living entity, or null when spawning failed (already cleaned up)
     */
    public LivingEntity spawnZombieAt(final ZombieKind kind, final Location location,
                                         final int slimeSizeOverride, final double healthOverride,
                                         final double attackOverride) {
        return spawnZombieAt(kind, location, slimeSizeOverride, healthOverride, attackOverride, false);
    }

    /**
     * Internal spawn with the task-37 growing-blob flag. {@code growingBlob}
     * is true only for ordinary growing Slime Blob / Magma Blob spawns from
     * {@link #spawnWaveZombieAt}: they begin at Size 0 with the growth base
     * HP/speed/defense and a scheduled first stage. Mega chain children,
     * Molten-summoned fixed Magma Cubes and every other spawn pass false and
     * keep their own overrides.
     */
    public LivingEntity spawnZombieAt(final ZombieKind kind, final Location location,
                                       final int slimeSizeOverride, final double healthOverride,
                                       final double attackOverride, final boolean growingBlob) {
        if (host.session() == null || host.activeWorld() == null || host.activeMap() == null) {
            return null;
        }
        final MapRules mapRules = host.currentMapRules();
        final io.github.zombiesaa.core.session.GameDifficulty difficulty = host.session().getDifficulty();
        // Appearance/skin: the P7 map's zombie-skins override wins; otherwise
        // docs/AA僵尸实体与头颅方案表.md gives the base AA id. The resolved
        // appearance also chooses the entity body type before spawning.
        final ZombieAppearance appearance = ZombieOverridePolicy.appearance(mapRules, kind);
        final String profileId = ZombieOverridePolicy.profileIdFor(mapRules, kind);
        final EntityType entityType = appearance != null ? appearance.entityType()
                : (kind == ZombieKind.ALIEN ? EntityType.ZOMBIE : EntityType.SKELETON);
        // tofix3 (16:59): Alien HP follows the round anchors (R8 22, R11 25,
        // R15 30, R17 34, R50 80); other kinds use their ZombieKind value.
        final int round = host.session() == null ? 1 : host.session().getRound();
        // R102-R105 use the paper Old One with a separate melee budget.
        // R2-04: the paper-Old-One stat override is AA Endgame behaviour
        // and is gated by the active rules' endgame flag.
        final boolean paperOldOne = kind == ZombieKind.THE_OLD_ONE
                && host.currentMapRules().endgameEnabled()
                && EndgameRules.isPaperOldOneRound(round, difficulty, host.session().isRipExtendedActive());
        LivingEntity spawned = null;
        try {
            // 2026-12-22 user: remove every vanilla special variant (chicken
            // jockey, random baby, random equipment, random spawn / leader
            // attribute bonuses, door breaking, reinforcements, drowned
            // conversion, ...). World#spawnEntity() randomizes spawn data and
            // calls Zombie#finalizeSpawn; use the randomizeData=false overload
            // so finalizeSpawn never runs, then sanitize as a second line.
            //
            // 2026-12-24 baby zombie clothing regression: the whole appearance
            // (body age + sanitizer + equipment loadout + hand overrides) is
            // applied inside Paper's spawn callback, i.e. BEFORE the entity is
            // added to the world/tracking. Paper 26.2's
            // CraftRegionAccessor#addEntity runs the consumer before
            // addEntityToWorld, so the initial pairing bundle (add entity +
            // non-default synched data incl. the baby flag + attributes +
            // equipment) already carries the baby body and its clothes - the
            // same order a vanilla finalizeSpawn spawn has. Writing setBaby() /
            // applyEquipment() after world.spawn() returned paired the entity
            // as an adult with empty hands and pushed the real state into later
            // tick-driven sync rounds (dirty metadata at the end of the tick;
            // equipment only on the next tick's LivingEntity.tick() ->
            // detectEquipmentUpdates(), because slot writes never broadcast by
            // themselves). That is the "baby zombie without clothes" (head
            // visible, body armour missing) regression.
            final Entity created = VanillaMobVariants.spawnUnrandomized(host.activeWorld(), location,
                    entityType, living -> applySpawnLoadout(living, kind, appearance, profileId,
                            paperOldOne, difficulty, slimeSizeOverride));
            if (!(created instanceof LivingEntity living)) {
                if (created != null) {
                    created.remove();
                }
                return null;
            }
            spawned = living;
            // Cube size override was already applied inside applySpawnLoadout BEFORE
            // addEntityToWorld so clients never see a 1-tick Size-8/9 ghost flash when
            // Mega Blob / Mega Magma splits into smaller children (or when Size-0 blobs spawn).
            final int finalCubeSize = slimeSizeOverride >= 0 ? slimeSizeOverride
                    : (appearance != null ? appearance.slimeSize() : 0);
            // 2026-12-21 Iron Golem authoritative per-round / per-wave table:
            // pass the spawn wave context so HP is resolved by the same
            // wave-aware lookup as speed and melee (R41 W1 150 vs W2/W3 200,
            // R47/R52 W3 200 vs other waves 250, R31 W2/W3 175, ...). Other
            // kinds ignore the wave parameters; outside spawnWave both fields
            // are -1 (= Wave 1).
            final double baseMaxHp = paperOldOne ? EndgameRules.PAPER_OLD_ONE_HEALTH
                    : ZombieRoundStats.maxHealth(kind, round,
                            spawningWaveIndex, spawningWaveAtSeconds);
            final double resolvedMaxHp = healthOverride > 0.0
                    ? healthOverride
                    : (paperOldOne ? baseMaxHp
                            : ZombieOverridePolicy.maxHealth(mapRules, difficulty, kind, round, baseMaxHp));
            // Mode- & difficulty-aware World Ender max HP:
            // - Vanilla Normal/EZ: fixed 500 HP; Vanilla RIP: fixed 1000 HP
            // - Enhanced+ Normal/EZ: 1000 * 0.5 * players; Enhanced+ RIP: 1000 * 1.0 * players
            // RIP R135 Final Boss: Herobrine scales with player count (1800 * players).
            double maxHp = (kind == ZombieKind.WORLD_ENDER && healthOverride <= 0.0)
                    ? EndgameRules.worldEnderMaxHealth(
                            host.session().getRuleSet(), host.session().getPlayers().size())
                    : ((kind == ZombieKind.HEROBRINE && healthOverride <= 0.0)
                            ? EndgameRules.herobrineMaxHealth(host.session().getPlayers().size())
                            : resolvedMaxHp);
            // Resolve the rolled hand after the loadout callback, including the
            // RIP axe and the per-wave Rainbow Giant sword. Preserve map overrides.
            final double baseAttack = host.session().isAlienArcadium()
                    ? AaDamageRules.attack(kind, round, equippedHand(living))
                    : paperOldOne ? EndgameRules.PAPER_OLD_ONE_ATTACK : ZombieRoundStats.effectiveAttackDamage(kind);
            double attack = attackOverride > 0.0
                    ? attackOverride
                    : (paperOldOne ? baseAttack
                            : ZombieOverridePolicy.attackDamage(mapRules, difficulty, kind, baseAttack));
            // RIP R106-R135 round affixes apply to non-boss wave mobs.
            final boolean applyRipAffixes = !activeRipAffixes.isEmpty()
                    && kind != ZombieKind.WORLD_ENDER
                    && kind != ZombieKind.HEROBRINE
                    && healthOverride <= 0.0;
            if (applyRipAffixes) {
                if (activeRipAffixes.contains(io.github.zombiesaa.zombie.RipRoundAffix.FORTIFIED)) {
                    maxHp *= 1.15;
                }
                if (activeRipAffixes.contains(io.github.zombiesaa.zombie.RipRoundAffix.FRENZY)) {
                    attack *= 1.20;
                }
            }
            final AttributeInstance maxHealth = living.getAttribute(Attribute.MAX_HEALTH);
            if (maxHealth != null) {
                maxHealth.setBaseValue(maxHp);
            }
            // Paper/Spigot caps Attribute.MAX_HEALTH at spigot.yml settings.attribute.maxHealth.max
            // (default 1024.0). Clamp setHealth to the effective attribute ceiling so multi-player
            // World Ender (2000..4000 HP) never throws IllegalArgumentException, and record the
            // overflow ratio in PDC so incoming damage scales down to preserve exact effective HP!
            final double effectiveMaxHp = maxHealth != null ? maxHealth.getValue() : maxHp;
            final double clampedHp = Math.max(1.0, Math.min(maxHp, effectiveMaxHp));
            living.setHealth(clampedHp);
            if (maxHp > effectiveMaxHp + 1.0e-6 && effectiveMaxHp > 0.0) {
                living.getPersistentDataContainer().set(
                        new NamespacedKey("zombiesaa", "overflow_hp_scale"),
                        PersistentDataType.DOUBLE,
                        effectiveMaxHp / maxHp);
            }
            // Manual attacks and ranged-only kinds do not gain a second melee hit.
            final AttributeInstance attackDamage = living.getAttribute(Attribute.ATTACK_DAMAGE);
            if (attackDamage != null) {
                // Task-35: Rainbow Zombie is ranged-only; its normal contact /
                // melee damage must be zero. Chagluglu's squid is passive (the
                // carrier receives the same zero below). The public attack
                // table in ZombieKind stays unchanged.
                attackDamage.setBaseValue(SpecialMobRules.isMeleeDisabled(kind) ? 0.0 : attack);
            }
            final AttributeInstance movementSpeed = living.getAttribute(Attribute.MOVEMENT_SPEED);
            if (movementSpeed != null) {
                // 2026-12-22 user: a Giant is not a Zombie (Giant extends
                // Monster) and must not inherit the zombie movement-speed
                // staircase. Its base is the Giant's own vanilla speed 0.5.
                // P7: a map zombie-stats speed override, when present, applies
                // to every kind; otherwise the exact old base is kept.
                final double baseSpeed = ZombieManager.isGiantKind(kind)
                        ? HeavyMobRules.GIANT_VANILLA_MOVEMENT_SPEED
                        : (growingBlob
                                ? CubeSplitRules.growthSpeed(kind, finalCubeSize)
                                : ZombieRoundStats.movementSpeed(kind, round,
                                        spawningWaveIndex, spawningWaveAtSeconds));
                double spawnSpeed = ZombieOverridePolicy.movementSpeed(mapRules, difficulty, kind, round, baseSpeed);
                if (applyRipAffixes && activeRipAffixes.contains(io.github.zombiesaa.zombie.RipRoundAffix.SWIFT)) {
                    spawnSpeed *= 1.15;
                }
                movementSpeed.setBaseValue(spawnSpeed);
                if (kind == ZombieKind.PIG_ZOMBIE) {
                    host.pigZombieBaseSpeed().put(living.getUniqueId(), spawnSpeed);
                }
                // 2026-12-21 21:3x user CSV (movement speed final.csv): base
                // set above for EARTHWORM is the Baby Worm Base_Movement_Speed
                // 0.28 (R5-37) / 0.29 (R38-73) / 0.30 (R74-93) / 0.31 (R94+).
                // applyBody() made the body a baby Zombie, so vanilla's
                // `minecraft:baby` ADD_MULTIPLIED_BASE +0.5 modifier (x1.5;
                // Paper baby-zombie-movement-modifier 0.5) stays in place and
                // the final attribute is the CSV's Final_Movement_Speed: 0.42 /
                // 0.435 / 0.45 / 0.465. Only the small worm uses this column —
                // the adult Worm Zombie keeps its own table values. (Giants
                // take the vanilla branch above and never use this staircase.)
            }
            if (kind == ZombieKind.IRON_GOLEM) {
                // User-authoritative Iron Golem table (2026-12-21 18:30) is
                // wave-sensitive (R41 W1 vs W2/W3, R47/R52 W3, ...): keep the
                // spawn wave context so the manual melee damage lookup in
                // tickHeavyChasers uses the same row as HP / speed.
                host.putSpawnWaveContext(living.getUniqueId(), spawningWaveIndex, spawningWaveAtSeconds);
            }
            // Mega Magma stage-1 king carries the documented 90 armour cap; the
            // smaller stages get (Size+1)×3 (set when their split children spawn).
            // G-07 (2026-12-20): the vanilla ARMOR attribute cannot express more
            // than the 30-point clamp / 20-point (80%) effective cap, so the
            // attribute is kept at 0 here (no vanilla armor layer, no double
            // reduction) and the real 90-armour custom layer is applied once per
            // hit by GameManager.applySessionArmorRules (EntityDamageEvent
            // MONITOR) using CubeSplitRules.megaMagmaArmor(size) under the flat
            // 1.8 rule (90 -> capped 80%; task-40).
            if (kind == ZombieKind.MEGA_MAGMA && finalCubeSize > 0) {
                final AttributeInstance armor = living.getAttribute(Attribute.ARMOR);
                if (armor != null) {
                    armor.setBaseValue(0.0);
                }
            }
            // Task-37 ordinary growing blobs: defense grows with Size
            // (Slime 0 at every stage; Magma 3 + 3×Size -> 30). GameManager's
            // ordinary ARMOR path turns the attribute into flat-1.8 reduction:
            // Size 0 Magma 3 -> 12%, Size 9 Magma 30 -> capped 80%. Mega chain
            // children never pass growingBlob=true and keep their custom layer.
            if (growingBlob) {
                final AttributeInstance armor = living.getAttribute(Attribute.ARMOR);
                if (armor != null) {
                    armor.setBaseValue(CubeSplitRules.growthDefensePoints(kind, finalCubeSize));
                }
            }
            // 2026-12-20 endgame G-01: World Ender carries the archived 20
            // armour (plain vanilla Attribute.ARMOR; not part of the Mega Magma
            // custom-reduction family, so G-07's monitor does not touch it).
            if (kind == ZombieKind.WORLD_ENDER && host.currentMapRules().endgameEnabled()) {
                final AttributeInstance armor = living.getAttribute(Attribute.ARMOR);
                if (armor != null) {
                    armor.setBaseValue(EndgameRules.WORLD_ENDER_ARMOR);
                }
            }
            if (kind == ZombieKind.HEROBRINE && host.currentMapRules().endgameEnabled()) {
                final AttributeInstance armor = living.getAttribute(Attribute.ARMOR);
                if (armor != null) {
                    armor.setBaseValue(EndgameRules.HEROBRINE_ARMOR);
                }
                final AttributeInstance kb = living.getAttribute(Attribute.KNOCKBACK_RESISTANCE);
                if (kb != null) {
                    kb.setBaseValue(0.85);
                }
                final AttributeInstance stepHeight = living.getAttribute(Attribute.STEP_HEIGHT);
                if (stepHeight != null) {
                    stepHeight.setBaseValue(1.0);
                }
                final AttributeInstance followRange = living.getAttribute(Attribute.FOLLOW_RANGE);
                if (followRange != null) {
                    followRange.setBaseValue(64.0);
                }
            }
            if (applyRipAffixes && activeRipAffixes.contains(io.github.zombiesaa.zombie.RipRoundAffix.ARMORED)
                    && kind != ZombieKind.MEGA_MAGMA) {
                final AttributeInstance armor = living.getAttribute(Attribute.ARMOR);
                if (armor != null) {
                    armor.setBaseValue(Math.min(20.0, armor.getBaseValue() + 4.0));
                }
            }
            // P7 R7-02 DE profiles: bosses are explicitly knockback-immune
            // (DE_BB_PR §1.5); Ender Zombies too ("免疫击退" in Fandom DE).
            // AA slots are untouched because profileId is null on AA.
            if (isKnockbackImmuneProfile(profileId)) {
                final AttributeInstance kb = living.getAttribute(Attribute.KNOCKBACK_RESISTANCE);
                if (kb != null) {
                    kb.setBaseValue(1.0);
                }
            }
            // 2026-12-20 task-29: every Giant form (gold / iron / diamond /
            // rainbow) is immune to gun / skill / Puncher knockback for the
            // whole game. KNOCKBACK_RESISTANCE = 1.0 makes vanilla damage
            // knockback zero (this covers the primary melee Puncher hit, whose
            // velocity is applied by the server after our
            // EntityDamageByEntityEvent); RuntimeSupport.applyKnockback and
            // damageZombieFromSession carry the matching plugin()-side guards.
            // The Giant defence points (9/15/20/7) are NOT taken from the
            // ARMOR attribute — GameManager.applySessionArmorRules reads
            // ZombieRoundStats.defensePoints(kind) for these four kinds.
            if (ZombieRoundStats.isGiantKind(kind)) {
                final AttributeInstance knockbackResistance =
                        living.getAttribute(Attribute.KNOCKBACK_RESISTANCE);
                if (knockbackResistance != null) {
                    knockbackResistance.setBaseValue(1.0);
                }
            }
            // 2026-12-20 15:5x "检查巨人 铁傀儡是否做好了索敌": vanilla Giant keeps
            // the 0.6 default STEP_HEIGHT (Iron Golem has 1.0). The AA plaza is
            // built from 1-block-high terraces (live block probe: floor y=71 at
            // x=9..11, floor y=72 at x=7..8), and live RCON samples at R58 showed
            // two Giants standing at y=71 with zero horizontal motion while the
            // players were on the y=72 terrace. Give every Giant the Iron Golem's
            // 1.0 step height so it can walk up those single-block steps while
            // chasing. No other attribute is touched: knockback resistance stays
            // 1.0, speed / attack damage keep their ZombieKind values.
            if (ZombieManager.isGiantKind(kind)) {
                final AttributeInstance stepHeight = living.getAttribute(Attribute.STEP_HEIGHT);
                if (stepHeight != null) {
                    stepHeight.setBaseValue(1.0);
                }
            }
            // 2026-12-20 15:5x: the heavy chasers use a 64-block aggro range
            // (HEAVY_CHASE_RANGE, enforced by tickHeavyChasers / maintainZombies).
            // Vanilla target goals (Iron Golem's HurtByTargetGoal /
            // NearestAttackableTargetGoal) drop the target once it is farther
            // than FOLLOW_RANGE (Mob default 16), which would clear the forced
            // player target between 16 and 64 blocks; align the attribute with
            // the heavy chase range. Giant has no goals, so this is a no-op for
            // it today and only keeps the two families consistent.
            if (ZombieManager.isGiantKind(kind) || kind == ZombieKind.IRON_GOLEM) {
                final AttributeInstance followRange = living.getAttribute(Attribute.FOLLOW_RANGE);
                if (followRange != null) {
                    // Task-22 authoritative Iron Golem Follow Range = 16.0; the
                    // Giants keep their 64-block heavy chase range.
                    followRange.setBaseValue(ZombieManager.isGiantKind(kind)
                            ? ZombieManager.HEAVY_CHASE_RANGE : ZombieManager.IRON_GOLEM_FOLLOW_RANGE);
                }
            }
            if (living instanceof org.bukkit.entity.Ghast ghast) {
                // Original: Ghasts hang upside down in fixed spots and never move
                // on their own (only pushed by a Giant / another Ghast's fireball).
                // 2026-12-20 gap G-05: disabling the vanilla AI also disables the
                // vanilla Ghast fireball goal, so the triple-fireball attack is
                // the plugin()'s own tickGhastVolleys() (see FireballRules).
                // 2026-12-20 15:0x feedback: the upside-down look comes from the
                // vanilla "Dinnerbone" name-tag easter egg (set after the shared
                // red display name below). 2026-12-20 15:1x clarification: the
                // Ghast DOES face players again; its body yaw is turned every
                // tick by lookGhastAtPlayer() from tickGhastVolleys() while the
                // body itself still never moves / navigates / breaks windows.
                ghast.setGravity(false);
                ghast.setAI(false);
            }
            if (living instanceof org.bukkit.entity.Squid squid) {
                // Chagluglu is a squid hovering in the air in the original
                // (docs/AA僵尸实体与头颅方案表.md §3). Water mobs dry out on
                // land, so let it hover (no gravity) and keep its air topped
                // up in maintainZombies().
                squid.setGravity(false);
            }
            if (CubeMobCompat.isCube(living)) {
                // 2026-12-22 user ("完全重写史莱姆和岩浆怪走路系统 应当类似僵尸
                // 在xy移动 不可跳跃 可上一格台阶"): the vanilla cube controller
                // (CubeMobMoveControl) can only hop. Install the ordinary ground
                // MoveControl used by Zombies instead, keep AI/PathNavigation
                // live, and give every cube the zombie step height (0.6, not
                // 1.0 — a 1.0 step height made vanilla collide() snap a full
                // block in one tick, the "teleport on steps" report). Movement
                // is then the same Pathfinder lane as the other zombies()
                // (maintainZombies -> getPathfinder().moveTo every 500 ms);
                // a one-block ledge uses the zombie-style step-up hop from
                // handleEntityJump.
                living.setGravity(true);
                if (!CubeGroundRules.walksLikeZombie(kind)) {
                    // Mega Blob keeps its stationary arena-centre role; the
                    // generic stationary block below disables AI as well.
                    living.setAI(false);
                } else {
                    final CubeGroundMovement.Result groundMovement = CubeGroundMovement.install(living);
                    if (!groundMovement.success()) {
                        host.plugin().getLogger().warning("[cube] zombie-style ground movement install failed for "
                                + kind.id() + ": " + groundMovement.detail());
                        // Never leave a half-configured cube hopping around:
                        // freeze it until the deployment issue is fixed.
                        living.setAI(false);
                    }
                }
            }
            living.setRemoveWhenFarAway(false);
            living.setCanPickupItems(false);
            living.setPersistent(true);
            living.setFireTicks(0);
            // Equipment, the vanilla-spawn sanitizer, the intended baby/adult
            // age and the spawn-time hand overrides are all applied earlier, in
            // the spawn callback (applySpawnLoadout), so they are part of the
            // entity's initial tracking state. Nothing here rewrites slots
            // after the entity is already tracked.
            // 2026-12-22 user: "彻底移除怪物头上的名字 ... 使用tag".
            // CustomNameVisible=false is NOT enough: MobRenderer still draws a
            // custom-named mob's name tag while it is the crosshair pick. Every
            // monster therefore carries NO custom name; kind / damage-source
            // identity lives in scoreboard tags (see ZombieTags).
            living.customName(null);
            living.setCustomNameVisible(false);
            // 2026-12-20 15:0x feedback ("ghast没有用命名牌之类的方式倒立" +
            // "且恶魂不会看向玩家"): vanilla's Dinnerbone name-tag easter egg
            // renders any LivingEntity whose custom name is exactly "Dinnerbone"
            // (or "Grumm") upside-down (LivingEntityRenderer flips the model
            // 180° around Z). It is the ONE custom name we must keep: the client
            // renderer has no other upside-down switch. The name must be a plain
            // Component; hide its name tag even when aimed at by putting the
            // Ghast in a NameTagVisibility.NEVER scoreboard team.
            if (living instanceof org.bukkit.entity.Ghast ghast) {
                ghast.customName(Component.text("Dinnerbone"));
                ghast.setCustomNameVisible(false);
                ZombieFxService.hideFloatingNameTag(ghast);
                // Stationary upside-down statue: no awareness and no mob
                // target. No spawn pose is recorded or pinned any more — the
                // Ghast turns to face the nearest living player every tick via
                // lookGhastAtPlayer() (2026-12-20 15:1x clarification "恶魂应当
                // 能够看向玩家"), and that helper keeps pitch at 0 so the body
                // stays level and the Dinnerbone Z-flip is a clean upside-down
                // render (the old spawn-point pitch 180 is deliberately not
                // kept: it never flipped the Ghast and would fight the
                // easter-egg flip if a renderer ever applied pitch).
                ghast.setAware(false);
                ghast.setTarget(null);
            }
            // Task-21 (user 2026-12-21): Blaze behaves like a vanilla Blaze.
            // Gravity/AI/movement/hover stay enabled and a window spawn walks
            // itself out; it is no longer in isStationaryKind, so the generic
            // stationary block below never touches it.
            if (ZombieRoundStats.isStationaryKind(kind) && living instanceof Mob mob) {
                // Stationary kinds: Ghast (hovering statue), Mega Blob
                // (arena-centre king) and World Ender (R101 boss) never
                // self-move. Disable AI / awareness / target here;
                // maintainZombies() and tickSlimeWalking() also skip their
                // navigation, board-breaking and cube-walk drivers.
                // HP, armour, hit-taking, death and special schedulers remain.
                mob.setAI(false);
                mob.setAware(false);
                mob.setTarget(null);
            }
            if (kind == ZombieKind.WORLD_ENDER && host.currentMapRules().endgameEnabled()) {
                // Keep the R101 boss rooted even while taking weapon damage:
                // 1.0 resistance cancels vanilla damage knockback, while hits
                // still deal damage normally. (Unlike Giants this is only set
                // for the stationary World Ender.)
                final AttributeInstance knockbackResistance =
                        living.getAttribute(Attribute.KNOCKBACK_RESISTANCE);
                if (knockbackResistance != null) {
                    knockbackResistance.setBaseValue(1.0);
                }
            }
            if (living instanceof Mob mob && !ZombieRoundStats.isStationaryKind(kind)) {
                if (ZombieManager.isGiantKind(kind)) {
                    // 2026-12-23 user: restore normal ground pathfinding. Paper's
                    // Giant registers no goalSelector/targetSelector goals, so
                    // keeping AI + awareness on only ticks the PathNavigation
                    // and its MoveControl; the plugin() still owns target choice
                    // (target stays null) and melee in tickHeavyChasers. Walls,
                    // floors, gravity and step height work normally; 2026-12-25
                    // tofix (1) removes collision with all mobs and players via
                    // the NEVER collision rule on aa_giant (plus event guard).
                    mob.setAI(true);
                    mob.setAware(true);
                    mob.setTarget(null);
                } else {
                    mob.setAware(true);
                    if (RangedCombatRules.isRangedShooter(kind)) {
                        // 2026-12-22 user: these ranged kinds must no longer acquire
                        // melee targets. Keep their AI available for the plugin()'s
                        // own Pathfinder chase, but never hand them a vanilla mob
                        // target (which would start MeleeAttackGoal).
                        mob.setTarget(null);
                    } else if (kind == ZombieKind.BLAZE) {
                        // 2026-12-22 user: a Blaze must break a window board,
                        // walk out of the opening and only then resume normal
                        // target/chase/fire behaviour. Do not hand it a target
                        // at spawn; maintainZombies() supplies one once it is
                        // on the interior side of the window.
                        mob.setTarget(null);
                    } else {
                        final Player target = host.nearestAlivePlayer(location);
                        if (target != null) {
                            mob.setTarget(target);
                        }
                    }
                }
            }
            living.getPersistentDataContainer().set(host.zombieKey(), PersistentDataType.STRING, host.session().getId().toString());
            for (final String tag : ZombieTags.monsterTags(kind, profileId)) {
                living.addScoreboardTag(tag);
            }
            final UUID trackedId = living.getUniqueId();
            host.zombies().put(trackedId, new TrackedZombie(living, kind));
            // Family scoreboard collision teams: Giants never collide with any
            // mob or player (aa_giant NEVER), while Slime/Magma Blobs still
            // collide with each other on aa_slime. Walls, floors, block physics
            // and gravity are untouched (no noPhysics / no-gravity).
            ZombieCollisionTeams.join(living, kind);
            // Rainbow Zombie / Space Blaster family: first volley only after one
            // full interval, so a freshly spawned zombie does not instantly open
            // fire ("隔一段时间"). Deadlines are stored per entity UUID, and the
            // two Space Blaster kinds use separate per-kind intervals; the
            // ±0.3 s timer jitter is Enhanced-only (Official = fixed base).
            host.scheduleFirstVolley(trackedId, kind);
            // Task-37 ordinary growing blobs only: spawn at Size 0 and schedule
            // the first step toward that kind's cap (Slime 8 / Magma 9). Mega
            // chain children and fixed Magma Cubes never enter this branch.
            final int initialCubeSize = CubeMobCompat.isCube(living)
                    ? CubeSplitRules.nbtSize(CubeMobCompat.getApiSize(living)) : -1;
            if (growingBlob && CubeSplitRules.grows(kind)
                    && CubeMobCompat.isCube(living)
                    && CubeSplitRules.nextGrowthSize(kind, initialCubeSize) >= 0) {
                host.cubeNextGrowAt().put(trackedId, System.currentTimeMillis()
                        + CubeSplitRules.growthDelayMillis(kind, initialCubeSize));
            }
            // 2026-12-20 task-25: Chagluglu is a squid, which cannot pathfind on
            // land. Pair it with a hidden zombie carrier that carries the squid
            // on its head and does the chasing (attachChaglugluCarrier). If no
            // carrier can be created the squid is removed again and the spawn is
            // reported as failed, so the caller's discardRemainingZombie() keeps
            // the remaining-zombie count consistent.
            if (kind == ZombieKind.CHAGLUGLU && living instanceof org.bukkit.entity.Squid squid
                    && !host.attachChaglugluCarrier(squid, kind, location)) {
                host.zombies().remove(trackedId);
                if (living.isValid()) {
                    living.remove();
                }
                return null;
            }
            // Task-52: one successful tracked spawn for the round's fixed-round
            // power-up designated-monster table (split children / summoned
            // cubes also pass here and count as tracked spawns of the round).
            host.m4Runtime().onZombieSpawned(trackedId, round);
            return living;
        } catch (final RuntimeException ex) {
            host.plugin().getLogger().log(Level.WARNING, "Failed to spawn zombie " + kind + " at " + location, ex);
            ZombieCollisionTeams.leave(spawned);
            if (spawned != null && spawned.isValid() && !host.zombies().containsKey(spawned.getUniqueId())) {
                // The entity exists but never made it into the tracked map.
                // Remove it immediately so it cannot become an orphan zombie.
                spawned.remove();
            }
            return null;
        }
    }

    /**
     * Spawn-callback loadout, run by Paper's spawn consumer <b>before</b> the
     * entity is added to the world/tracking (see
     * {@link VanillaMobVariants#spawnUnrandomized(org.bukkit.World, org.bukkit.Location, org.bukkit.entity.EntityType, java.util.function.Consumer)}).
     *
     * <p>Applies the body age, the vanilla-spawn sanitizer, the equipment
     * loadout and the spawn-time hand overrides in one place, so the entity's
     * initial pairing bundle already carries the intended (baby) body + clothes
     * - vanilla {@code finalizeSpawn} order. Everything that needs the live host
     * state (attributes, AI, target, PDC, tracking) stays in
     * {@link #spawnZombieAt}.</p>
     */
    private static boolean isKnockbackImmuneProfile(final String profileId) {
        return io.github.zombiesaa.zombie.DeadEndMobRules.isKnockbackImmuneProfile(profileId);
    }

    private void applySpawnLoadout(final LivingEntity living, final ZombieKind kind,
                                   final ZombieAppearance appearance, final String profileId,
                                   final boolean paperOldOne,
                                   final io.github.zombiesaa.core.session.GameDifficulty difficulty,
                                   final int slimeSizeOverride) {
        if (appearance != null) {
            // applyBody (baby/adult) + sanitize + cleared equipment loadout
            // (chest/legs/boots first, head last) in one call.
            appearance.applySpawnState(living);
        }
        // Apply explicit cube size override BEFORE addEntityToWorld so the initial
        // client pairing packet carries the exact child/growth size (no 1-tick Size-8/9 ghost!).
        if (slimeSizeOverride >= 0 && CubeMobCompat.isCube(living)) {
            CubeMobCompat.setApiSize(living, CubeSplitRules.apiSize(slimeSizeOverride));
        }
        if (appearance == null) {
            // Fallback for an unconfigured kind (none of the 31 kinds today).
            if (living instanceof Zombie zombie) {
                // World/capture state can produce a baby Zombie variant; M2
                // Alien must always be an adult (fast babies break pacing/aim).
                zombie.setAdult();
                zombie.setShouldBurnInDay(false);
            } else if (living instanceof AbstractSkeleton skeleton) {
                skeleton.setShouldBurnInDay(false);
            }
            // Belt-and-braces removal of any vanilla spawn randomness that
            // could still have applied to the body.
            VanillaMobVariants.sanitize(living);
            final EntityEquipment equipment = living.getEquipment();
            if (equipment != null) {
                // Vanilla spawn equipment (random armor pieces, swords, or the
                // new spear/trident variants) must never leak onto our mobs:
                // clear EVERY slot and zero all drop chances, then apply only
                // the intended loadout.
                equipment.clear();
                for (final EquipmentSlot slot : EquipmentSlot.values()) {
                    equipment.setDropChance(slot, 0.0f);
                }
                if (kind == ZombieKind.ALIEN) {
                    equipment.setHelmet(new ItemStack(Material.LEATHER_HELMET));
                } else {
                    equipment.setItemInMainHand(new ItemStack(Material.BOW));
                }
            }
        }
        if (living instanceof PigZombie pig && kind == ZombieKind.PIG_ZOMBIE) {
            // 2026-12-23 user: Pig Zombies are always actively angry and
            // attack players in every difficulty (EZ/Normal/RIP). Anger is
            // NOT the RIP half-health special effect: that is only the
            // extra +0.05 BASE speed applied in maintainZombies.
            pig.setAngry(true);
        }
        final EntityEquipment equipment = living.getEquipment();
        if (equipment == null) {
            return;
        }
        // tofix3: round-dependent melee weapon for Alien / Space Grunt
        // (wood axe → R8 stone axe → R9 iron axe; stone sword → R18 iron → R29 diamond).
        // 2026-12-20 task-29: Rainbow Giant golden sword by default, diamond
        // sword for R85's last Giant (wave index 5 / 30 s), R95's last two
        // (wave indices 4–5 / 26 s, 30 s) and all R90/R100 (spawningWave*
        // is the wave context set by spawnWave around its spawn loop).
        // Ordinary Giants keep their empty main hand (no override).
        final String weaponName = ZombieOverridePolicy.keepAppearanceHand(host.currentMapRules(), kind)
                ? ZombieOverridePolicy.profileMainHand(profileId, host.session() == null ? 1 : host.session().getRound())
                : ZombieRoundStats.mainHandForRound(kind,
                        host.session() == null ? 1 : host.session().getRound(),
                        spawningWaveIndex, spawningWaveAtSeconds);
        if (weaponName != null) {
            equipment.setItemInMainHand(new ItemStack(Material.valueOf(weaponName)));
        }
        // 2026-12-20 endgame G-01: the R102-R105 "paper Old One" holds PAPER
        // instead of the appearance's diamond sword (same head/armour/skin).
        if (paperOldOne) {
            equipment.setItemInMainHand(new ItemStack(Material.PAPER));
        }
        // 2026-12-23 combined feedback: a RIP The Old One has a 6.66%
        // chance to hold a diamond axe instead of its usual sword. The
        // R102-R105 paper Old One keeps its PAPER override.
        if (kind == ZombieKind.THE_OLD_ONE && !paperOldOne && profileId == null
                && host.session() != null
                && DifficultyRules.oldOneDiamondAxeChance(host.session().getDifficulty()) > 0.0
                && ThreadLocalRandom.current().nextDouble()
                        < DifficultyRules.oldOneDiamondAxeChance(host.session().getDifficulty())) {
            equipment.setItemInMainHand(new ItemStack(Material.DIAMOND_AXE));
        }
        if (host.session().isAlienArcadium()) {
            // AA budgets already include the weapon. Remove its modern modifiers
            // before tracking starts, including the shovel on ranged-only mobs.
            final ItemStack hand = equipment.getItemInMainHand();
            if (!hand.getType().isAir() && hand.hasData(DataComponentTypes.ATTRIBUTE_MODIFIERS)) {
                hand.unsetData(DataComponentTypes.ATTRIBUTE_MODIFIERS);
                equipment.setItemInMainHand(hand);
            }
        }
        // 彩虹皮革盔甲: these leather pieces are re-dyed every 2 ticks, and
        // each slot change replays the item's vanilla
        // equippable.equip_sound — with several Rainbow Zombies that is a
        // constant machine-gun of equip sounds (xAlign, 2026-12-19 18:14:
        // "没移除掉equippable.equip_sound组件"). Mute the equip sound on the
        // spawn items as well, so even the first frames are silent.
        if (appearance != null && appearance.rainbowArmor()) {
            ZombieFxService.muteRainbowArmorEquipSounds(equipment);
        }
    }

    public void spawnZombie(final ZombieKind kind, final int index) {
        if (host.session() == null || host.activeWorld() == null) {
            return;
        }
        // 2026-12-20 endgame G-01: the R101 World Ender spawns at the fixed
        // midfield plaza point (EndgameRules), never at the window points.
        // R2-04: only when the active map's rules enable the AA Endgame
        // (AA = true; Standard30 = false, so a 30-round map never spawns a
        // World Ender or starts its wipe deadline).
        if (kind == ZombieKind.WORLD_ENDER && host.currentMapRules().endgameEnabled()) {
            final LivingEntity boss = spawnWaveZombieAt(kind, host.worldEnderSpawnLocation());
            if (boss == null) {
                host.plugin().getLogger().warning("[endgame] Failed to spawn World Ender at the midfield point");
                host.session().discardRemainingZombie();
                return;
            }
            host.onWorldEnderSpawned(boss);
            return;
        }
        if (kind == ZombieKind.HEROBRINE && host.currentMapRules().endgameEnabled()) {
            final LivingEntity boss = spawnWaveZombieAt(kind, host.worldEnderSpawnLocation());
            if (boss == null) {
                host.plugin().getLogger().warning("[endgame] Failed to spawn Herobrine at the midfield point");
                host.session().discardRemainingZombie();
                return;
            }
            host.onHerobrineSpawned(boss);
            return;
        }
        final List<SpawnPointDefinition> allPoints = host.activeMap().spawnPoints();
        if (allPoints.isEmpty()) {
            host.session().discardRemainingZombie();
            return;
        }
        // Only spawn in currently-active areas. Until the door/opening mechanism
        // exists this is Park Entrance only; opening a door in this session() makes
        // its area active, which also prepares the future free-roam door system.
        final List<SpawnPointDefinition> points = new ArrayList<>();
        for (final SpawnPointDefinition sp : allPoints) {
            if (host.isSpawnAreaActive(host.spawnAreaOf(sp))) {
                points.add(sp);
            }
        }
        if (points.isEmpty()) {
            points.addAll(allPoints);
        }
        final SpawnPointDefinition point = points.get(index % points.size());
        Location location = new Location(host.activeWorld(), point.x(), point.y(), point.z());
        // Giant-type bosses do NOT spawn at the windows — they spawn at one of
        // the configured fixed "street" points (Park Entrance 0,71,-10 /
        // plaza terrace 8,72,12 / Park centre 0,72,12), chosen at random. The
        // configured point is used directly: no ±1 jitter, no y-lift, no
        // clearance/neighbourhood scan (2026-12-22 user).
        //
        // 2026-12-20 11:1x user feedback: "ghast和giant是固定点位刷 golem，slime
        // 这些的只会刷街道" — Iron Golems and every cube mob (Slime/Magma Blob,
        // Mega Blob/Mega Magma) are STREET spawns too; they never spawn inside a
        // window. That is also the real fix for the "slime on the roof" report:
        // a street spawn is open air and can never climb through a window roof.
        if (ZombieManager.isGiantKind(kind) && !host.activeMap().giantSpawnPoints().isEmpty()) {
            // 2026-12-22 user: Giants use the fixed points directly. In
            // particular Park centre (0,72,12) is a light_gray_carpet block,
            // so the old feet/head-air + solid-below check (and the 5x5
            // neighbourhood clearance scan) rejected it every time.
            location = pickFixedGiantSpawnLocation();
        } else if (ZombieManager.isStreetSpawnKind(kind) && !host.activeMap().giantSpawnPoints().isEmpty()) {
            // Non-Giant street spawns (Iron Golem / cubes) keep their old
            // column-only pick; the following cube-specific branch replaces
            // it with a size-validated column.
            final Location streetLocation = pickStreetSpawnLocation();
            if (streetLocation != null) {
                location = streetLocation;
            }
        }
        // Ghasts are street spawns as well: 8 fixed points on the R=8 ring around
        // (0, 84, 12) with x/z jitter ±1 (user analysis 2026-12-19 18:0x).
        if (kind == ZombieKind.GHAST && !host.activeMap().ghastSpawnPoints().isEmpty()) {
            final Location ghastLocation = pickGhastSpawnLocation();
            if (ghastLocation != null) {
                location = ghastLocation;
            }
        }
        // Cube mobs (blob / magma_blob / mega_blob / mega_magma) need a spawn
        // column that fits their size — a tiny blob that will later grow, or a
        // 12-block Mega king, must not be dropped into a wall (2026-12-19 18:21
        // "Slime Blob suffocated in a wall"). Small cubes only use the street
        // points; the two Mega kings are pinned to the arena centre (0,72,12)
        // instead (2026-12-20 15:2x user feedback "巨型史莱姆没有刷在场地中心
        // 刷错了 应当刷在这里 /setblock 0 72 12"), falling back to the old
        // random street logic (with a WARNING) only when the centre has no room.
        if (ZombieManager.isLargeCube(kind)) {
            location = host.pickMegaCubeSpawnLocation(kind, location, points, index);
        } else if (ZombieManager.isCubeKind(kind)) {
            location = host.pickCubeSpawnLocation(kind, location, points, index);
        }
        // The wave/round total already counts this zombie; a failed spawn discards it.
        final LivingEntity spawnedZombie = spawnWaveZombieAt(kind, location);
        if (spawnedZombie == null) {
            host.session().discardRemainingZombie();
        } else if (ZombieManager.isLargeCube(kind)) {
            // 2026-12-20 16:0x user feedback: "生成大史莱姆和岩浆怪时 会有聊天信息
            // 提示 xxx已生成". Only the two Mega kings (isLargeCube) announce, and
            // only here after the entity really spawned: a failed spawn returns
        // null above (no message) and a wave is released once (wavesReleased),
            // so there is no per-retry / per-tick spam. Split children are BLOB /
            // MAGMA_BLOB, never MEGA kinds, and never reach this path anyway.
            announceMegaSpawn(kind);
        }
    }

    /** UFO-dropped ordinary zombie UUID -> original FALL_DAMAGE_MULTIPLIER base value to restore. */
    /** Session block positions changed by the R10+ transient UFO visuals (restored selectively). */
    /** Actual lime pane positions currently present (used as the only green-dust particle positions). */
    /**
     * Task-53 opening animation: session() block positions currently occupied by
     * the animation's own lime glass panes (the selective-restore set only).
     */
    /** Task-53 opening animation: per-tick driver task; null when not playing. */
    /** Task-53 opening animation: ticks elapsed since round start (0..35 while playing). */
    /** Task-53 opening animation: currently displayed pose 0..2, or -1 when none. */
    /** Task-53 opening animation: round whose opening is playing (-1 = none). */
    /** Task-53 opening animation: incremented on every start/clear (stale-task guard). */
    /** PDC ownership marker for a UFO-dropped zombie (companion to the literal scoreboard tag). */

    /**
     * M5 wave scheduler. The round total counts every wave, and
     * {@link GameSession#beginRound(int, int)} sets "remaining zombies()" to
     * that full total up front. Each wave of {@code round.waves()} is then
     * released at its own offset from the round start:
     * <ul>
     *   <li>{@code at == 0} waves spawn immediately (legacy M2 behaviour);</li>
     *   <li>every other wave is a delayed task ({@code at * 20} ticks).</li>
     * </ul>
     * Because the remaining counter already includes not-yet-released waves,
     * the round can never clear before its last wave has spawned; kills and
     * discard/failure paths only ever decrement it. {@link #onRoundCleared()}
     * additionally refuses to fire while waves are still pending.
     */
    public void spawnRound(final int roundNumber) {
        if (host.session() == null || host.session().getPhase() != GamePhase.RUNNING || host.activeMap() == null) {
            return;
        }
        // 2026-12-20 endgame G-01: a new round always starts with no pending
        // R101 wipe (a stale one-shot from an aborted / jumped round is cancelled).
        host.resetWorldEnderState();
        final RoundDefinition round = host.activeMap().round(roundNumber, host.session().getDifficulty(),
                host.session().isRipExtendedActive()).orElse(null);
        if (round == null) {
            if (host.session().markGameOver(true)) {
                host.handleGameOverAfterState(true);
            }
            return;
        }
        if (!host.session().beginRound(round.number(), round.totalZombies())) {
            return;
        }
        // Task-52: prepare this round's fixed-round power-up designated-monster
        // table before any wave/zombie spawns (so the first waves already bind
        // to the right spawn ordinals; the PowerUpService HUD-tick fallback is
        // then a no-op for this round). Nothing is dropped on the floor here.
        host.m4Runtime().onRoundStartedPowerUps(round.number(), round.totalZombies());
        // 2026-12-20 screenshot fidelity: every new round opens with the red
        // "ROUND <N>" / "第<N>回合" banner plus the Wither spawn roar for the
        // whole team. Round 1 now comes from here too (the old duplicate
        // "Alien + Eye Hunter are incoming" subtitle was removed).
        // EZ on AA displays the moved endgame source rounds 101-105 as 71-75.
        host.showRoundBanner(DifficultyRoundRules.displayRound(host.activeMap().id(),
                host.session().getDifficulty(), round.number()));
        // 2026-12-19 §26.3-A: the new round brings back everyone who was still
        // downed or DEAD (25 s revive window expired) from the previous round:
        // at activeSpawn, full health, ADVENTURE, armor restored, corpse removed.
        // Done before any zombie of this round spawns so the revived player
        // never appears next to a freshly spawned mob.
        final int revivedAtRoundStart = host.m4Runtime().reviveAtRoundStart(
                host.activeSpawn() == null ? null : host.activeSpawn().clone());
        if (revivedAtRoundStart > 0) {
            host.broadcastLocalized(lang -> Component.text(EndgameRules.roundAutoRevivedBroadcast(
                    round.number(), revivedAtRoundStart, lang), NamedTextColor.GREEN));
        }
        // Roll RIP R106-R135 round affixes (1 affix R106-R115, 2 affixes R116-R135).
        if (host.session().isRipExtendedActive() && round.number() >= 106) {
            if (round.number() == io.github.zombiesaa.core.session.WeaponState.OVERCLOCK_UNLOCK_ROUND) {
                host.broadcastLocalized(lang -> Component.text(
                        io.github.zombiesaa.i18n.TextLang.pick(lang,
                                "§d§l[ABYSSAL UNLOCK] §5Overclock (Ultimate Machine) & 4th Hidden Perk (Perk Vending) are now unlocked!",
                                "§d§l[深渊解封] §5超限强化（终极机器）与第 4 隐藏 Perk 槽（增益售货机）现已解锁！")));
            }
            activeRipAffixes = io.github.zombiesaa.zombie.RipRoundAffix.rollForRound(
                    round.number(), activeRipAffixes, ThreadLocalRandom.current());
            if (!activeRipAffixes.isEmpty()) {
                final List<io.github.zombiesaa.zombie.RipRoundAffix> announced = activeRipAffixes;
                for (final io.github.zombiesaa.zombie.RipRoundAffix affix : announced) {
                    host.broadcastLocalized(lang -> {
                        final Component tooltip = Component.text(affix.displayName(lang), NamedTextColor.LIGHT_PURPLE)
                                .append(Component.newline())
                                .append(Component.text(affix.description(lang), NamedTextColor.GRAY));
                        return Component.text(
                                        io.github.zombiesaa.i18n.TextLang.pick(lang, "[Abyssal Affix] ", "[深渊词条] "),
                                        NamedTextColor.DARK_PURPLE)
                                .append(Component.text(affix.displayName(lang), NamedTextColor.YELLOW)
                                        .hoverEvent(net.kyori.adventure.text.event.HoverEvent.showText(tooltip)));
                    });
                }
            }
        } else {
            activeRipAffixes = List.of();
        }
        host.cancelWaveTasks();
        host.cancelRoundTask();
        host.incrementWaveGeneration();
        host.setWavesTotal(round.waveCount());
        host.resetWavesSpawned();
        host.resetWavesReleased(round.waveCount());
        roundSpawnIndex = 0;
        final int generation = host.waveGeneration();
        final long now = System.currentTimeMillis();
        host.setRoundStartedAtMillis(now);
        if (host.roundsClockStartedAtMillis() <= 0L) {
            // 2026-12-20 15:0x feedback: the every-10-rounds "clear time" is the
            // cumulative time of ALL rounds cleared so far, not just the current
            // round. Stamp the clock once when round 1 of this game actually
            // starts; later rounds (and debug jumpToRound) must not overwrite it.
            // resetWaveState() clears it on new game / cleanup / game over / abort.
            host.setRoundsClockStartedAtMillis(now);
        }
        final long roundStartMillis = host.roundStartedAtMillis();
        // Task-39: R10+ central UFO visuals are transient per round. Clear any
        // stale UFO visual state first (selective restore only).
        // 2026-12-25 rework: the opening animation plays ONLY on R10 and runs
        // with the UFO warning sequence (every warning sound on ticks 0..170
        // grows one glass segment AND opens one 3-cell step of the y=105
        // smooth_stone cross + stone hatch, inside-out; sound #15 at tick 170
        // completes the 45-cell opening and exposes the y=107 black_wool exit).
        // At tick 171 the grown dome and open hatch are adopted without restore
        // flicker. R11+ never replays the animation and places the already-open
        // static UFO (155-pane glass dome + open y=105 hatch) directly.
        // Warning sounds (UFO 0..170 R10 only, Giant own sequence), wave0 (200)
        // and all airdrop mechanics are untouched.
        host.clearUfoRoundState();
        // R2-04: the AA R10+ central-UFO system only runs when the active
        // map's rules allow it (AA = true; Standard30 = false, so a 30-round
        // map gets neither the dome visuals, the opening animation nor the
        // R10 Elder Guardian warning schedule).
        if (host.currentMapRules().ufoEnabled() && UfoDropRules.isDropRound(round.number())) {
            if (UfoOpeningAnimation.playsOpeningAnimation(round.number())) {
                host.startUfoOpeningAnimation(round.number());
            } else {
                host.setupUfoVisualsForRound();
            }
        }
        waveMembership.clear();
        activeWaveIndex = -1;
        activeWaveTotal = 0;
        activeWaveKilled = 0;
        earlyAdvanceDecidedWave = -1;
        activeRoundNumber = round.number();
        activeWaveGeneration = generation;
        activeRoundStartMillis = roundStartMillis;
        // Enhanced + RIP pace boost: shorten 10s inter-round rest (wave0.atSeconds) to 6s
        // (skipping R10 so the 8.5s UFO opening animation plays completely, and skipping
        // Wave-1 Giant rounds unless FAST_ROUND_GAP_WAVE1_GIANT is explicitly enabled).
        final boolean allowWave1GiantFastRest = host.session() != null
                && host.session().getGameplayOptions().fastRoundGapWave1Giant();
        final boolean fastRipRest = host.session() != null
                && host.session().getGameplayOptions().fastRoundGap()
                && host.session().getDifficulty() == io.github.zombiesaa.core.session.GameDifficulty.RIP
                && !(host.session().isRipExtendedActive()
                        && round.number() == io.github.zombiesaa.zombie.EndgameRules.RIP_EXTENDED_FINAL_ROUND)
                && !UfoOpeningAnimation.playsOpeningAnimation(round.number())
                && !round.waves().isEmpty()
                && round.waves().get(0).atSeconds() >= 10
                && (allowWave1GiantFastRest || !hasGiantWave(round, 0));
        final int leadReductionSec = fastRipRest ? 4 : 0;
        final int firstWaveSec = Math.max(0, round.waves().get(0).atSeconds() - leadReductionSec);
        host.setNextWaveAtMillis(firstWaveSec > 0
                ? roundStartMillis + firstWaveSec * 1000L
                : 0L);
        for (int i = 0; i < round.waveCount(); i++) {
            final int waveIndex = i;
            final int atSeconds = Math.max(0, round.waves().get(i).atSeconds() - leadReductionSec);
            if (atSeconds <= 0) {
                spawnWave(round.number(), waveIndex, generation, roundStartMillis);
            } else {
                host.waveTasks().add(Bukkit.getScheduler().runTaskLater(host.plugin(),
                        () -> spawnWave(round.number(), waveIndex, generation, roundStartMillis),
                        atSeconds * 20L));
            }
        }
        // Task-28 / user 2026-12-21 12:12: UFO and Giant warnings are TWO
        // different sound sets, scheduled independently (never de-duplicated
        // against each other). User 2026-12-21 19:28: the UFO opening animation
        // + warning play ONLY on R10. UFO = Elder Guardian 15-sound at round
        // tick 0 (R10 only; R11+ airdrops stay silent); Giant = old converted
        // x6 + cure sequence ending on the Giant wave (waves with waveAtTicks
        // >= 180 only).
        scheduleGiantWarnings(round, leadReductionSec);
        host.updateHud();
        if (host.session() != null && host.session().getPhase() == GamePhase.RUNNING && host.session().isRoundClear()
                && !host.hasPendingWaves()) {
            host.onRoundCleared();
        }
    }

    /**
     * Task-28: independent UFO and Giant warning schedulers (user 2026-12-21
     * 12:12 "UFO和巨人的声音不是同一套").
     *
     * <ul>
     *   <li><b>UFO</b> (<b>R10 only</b>; user 2026-12-21 19:28): {@link ElderGuardianWarningSequence}
     *       — {@code entity.elder_guardian.curse}, pitch 1.4, volume 1.0, 15
     *       sounds at offsets 0..170, starting at round tick 0. With wave0 at
     *       200 ticks the sequence is done at 170 and 30 ticks stay silent.
     *       R11+ rounds keep the airdrop and static dome but schedule no UFO
     *       warning (the opening animation is R10-only as well).</li>
     *   <li><b>Giant</b>: the original {@link GiantWarningSequence} —
     *       {@code entity.zombie_villager.converted} ×6 at pitch 2.0
     *       (0/20/40/80/100/120) plus {@code zombie_villager.cure} at pitch 0.5
     *       (+180 = spawn moment). Only waves with {@code waveAtTicks >= 180}
     *       can carry the full 9 s lead; earlier waves are skipped. One warning
     *       per qualifying Giant wave.</li>
     * </ul>
     *
     * <p>The two sets are scheduled side by side without any cross-deduplication;
     * both use {@link #giantWarningTasks} so round end / cleanup cancels
     * everything, and every task is generation-guarded.</p>
     */
    public void scheduleGiantWarnings(final RoundDefinition round) {
        scheduleGiantWarnings(round, 0);
    }

    public void scheduleGiantWarnings(final RoundDefinition round, final int leadReductionSec) {
        cancelGiantWarnings();
        if (round == null || host.session() == null || host.session().getPhase() != GamePhase.RUNNING) {
            return;
        }
        final int generation = host.waveGeneration();
        // ---- UFO warning (R10 only; R11+ airdrop rounds are silent) ----
        for (final int start : ElderGuardianWarningSequence.planUfoWarningStarts(round.number())) {
            for (final int offset : ElderGuardianWarningSequence.offsets()) {
                final int delay = start + offset;
                if (delay <= 0) {
                    // Tick 0 sound is played synchronously at round start so
                    // R10's first play is exactly t=0 (not next-tick delay).
                    playUfoWarningSound();
                    continue;
                }
                giantWarningTasks.add(Bukkit.getScheduler().runTaskLater(host.plugin(), () -> {
                    if (generation != host.waveGeneration() || host.session() == null
                            || host.session().getPhase() != GamePhase.RUNNING) {
                        return;
                    }
                    playUfoWarningSound();
                }, delay));
            }
        }
        // ---- Giant warning (independent old converted/cure sequence) ----
        for (final io.github.zombiesaa.map.WaveDefinition wave : round.waves()) {
            boolean hasGiant = false;
            for (final ZombieKind kind : wave.zombies().keySet()) {
                if (ZombieManager.isGiantKind(kind)) {
                    hasGiant = true;
                    break;
                }
            }
            if (!hasGiant) {
                continue;
            }
            final int originalWaveAtTicks = wave.atSeconds() * 20;
            final int waveAtTicks = Math.max(0, wave.atSeconds() - leadReductionSec) * 20;
            if (!GiantWarningSequence.fits(originalWaveAtTicks) || waveAtTicks <= 0) {
                continue;
            }
            // Keep exact vanilla cadence anchored to the Giant spawn moment:
            // when fast RIP rest trims 10s -> 6s (120t), startDelay is -60t so
            // the first 3-beep burst (-60/-40/-20t) is cleanly clipped and the
            // remaining 3-beep burst plays at 20/40/60t (1/2/3s) + cure at 120t.
            final int startDelay = GiantWarningSequence.startDelayTicks(waveAtTicks);
            for (final int offset : GiantWarningSequence.convertedOffsets()) {
                final int delay = startDelay + offset;
                if (delay < 0) {
                    continue;
                }
                if (delay == 0) {
                    playGiantConvertedSound();
                    continue;
                }
                giantWarningTasks.add(Bukkit.getScheduler().runTaskLater(host.plugin(), () -> {
                    if (generation != host.waveGeneration() || host.session() == null
                            || host.session().getPhase() != GamePhase.RUNNING) {
                        return;
                    }
                    playGiantConvertedSound();
                }, delay));
            }
            final int cureDelay = startDelay + GiantWarningSequence.CURE_OFFSET_TICKS;
            if (cureDelay <= 0) {
                playGiantCureSound();
            } else {
                giantWarningTasks.add(Bukkit.getScheduler().runTaskLater(host.plugin(), () -> {
                    if (generation != host.waveGeneration() || host.session() == null
                            || host.session().getPhase() != GamePhase.RUNNING) {
                        return;
                    }
                    playGiantCureSound();
                }, cureDelay));
            }
        }
    }
}
