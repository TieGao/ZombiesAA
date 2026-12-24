package io.github.zombiesaa.runtime.zombie;

import io.github.zombiesaa.runtime.GameManager;
import io.github.zombiesaa.core.session.GamePhase;
import io.github.zombiesaa.runtime.RuntimeSupport.TrackedZombie;
import io.github.zombiesaa.map.BlockPos;
import io.github.zombiesaa.zombie.UfoOpeningAnimation;
import io.github.zombiesaa.core.content.ZombieKind;
import io.github.zombiesaa.zombie.UfoDropRules;
import io.github.zombiesaa.zombie.UfoVisualRules;
import org.bukkit.Bukkit;
import org.bukkit.Color;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.Particle;
import org.bukkit.attribute.Attribute;
import org.bukkit.attribute.AttributeInstance;
import org.bukkit.block.Block;
import org.bukkit.block.data.BlockData;
import org.bukkit.entity.Entity;
import org.bukkit.entity.LivingEntity;
import org.bukkit.persistence.PersistentDataType;
import org.bukkit.potion.PotionEffect;
import org.bukkit.potion.PotionEffectType;
import org.bukkit.scheduler.BukkitTask;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ThreadLocalRandom;
import io.github.zombiesaa.zombie.ZombieManager;
import static io.github.zombiesaa.zombie.ZombieManager.UFO_DROP_TAG;

/**
 * Zombie UFO service (R4-03 safe subslice): the R10+ central-UFO drop, visual
 * blocks and opening animation that used to live inside {@code ZombieManager}.
 * Owns the 10 UFO state fields + its 7 private layout constants in the shared
 * live {@link ZombieManager} host; no state is copied.
 */
public final class ZombieUfoService implements ZombieOperations.UfoOperations {

    private final GameManager host;
    private static final double UFO_DROP_Y = 101.0;
    private static final int UFO_LAND_X_MIN = -4;
    private static final int UFO_LAND_X_MAX = 4;
    private static final int UFO_LAND_Z_MIN = 7;
    private static final int UFO_LAND_Z_MAX = 13;
    private static final int UFO_LAND_FLOOR_Y = 71;
    private static final int UFO_SLOW_FALL_TICKS = 1200;

    private final Map<UUID, Double> ufoFallMultiplierOriginal = new HashMap<>();
    private final Set<BlockPos> ufoVisualBlocks = new HashSet<>();
    private final List<UfoVisualRules.Pane> ufoActivePanes = new ArrayList<>();
    private final Set<BlockPos> ufoOpeningBlocks = new HashSet<>();
    private BukkitTask ufoOpeningTask;
    private int ufoOpeningElapsedTicks;
    private int ufoOpeningFrame = -1;
    private int ufoOpeningRound = -1;
    private int ufoOpeningSequence;
    private final NamespacedKey ufoDropKey;


    public ZombieUfoService(final GameManager host) {
        if (host == null) {
            throw new NullPointerException("host");
        }
        this.host = host;
        this.ufoDropKey = new NamespacedKey(host.plugin(), "aa_ufo_drop");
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

    public void spawnUfoDropZombie(final ZombieKind kind) {
        if (host.session() == null || host.activeWorld() == null) {
            return;
        }
        // R2-04 defensive gate: no UFO delivery path may run on a map whose
        // rules disable the central UFO (Standard30). AA never reaches this
        // branch because ufoEnabled() is true. Fall back to the ordinary
        // spawn path so the round's remaining count stays consistent.
        if (!host.currentMapRules().ufoEnabled()) {
            host.spawnZombie(kind, host.nextRoundSpawnIndex());
            return;
        }
        int[] spot = pickUfoLandingSpot();
        if (spot == null) {
            if (UfoDropRules.isAirdropKind(kind)) {
                // Sentinel must NEVER fall back to a window spawn (tofix3: only
                // UFO). With no validated landing column, keep it in the sky
                // directly on the existing UFO axis (0,?,12) and let Slow
                // Falling deliver it; the count compensation path stays intact.
                spot = new int[] {UfoVisualRules.CENTER_X, UfoVisualRules.CENTER_Z};
            } else {
                // Task-39 confirmed: ordinary wave0 fallback keeps the existing
                // spawnZombie fallback / remaining-count compensation semantics.
                host.spawnZombie(kind, host.nextRoundSpawnIndex());
                return;
            }
        }
        final ThreadLocalRandom random = ThreadLocalRandom.current();
        final Location location = new Location(host.activeWorld(),
                spot[0] + 0.5 + (random.nextDouble() - 0.5) * 0.3,
                UFO_DROP_Y,
                spot[1] + 0.5 + (random.nextDouble() - 0.5) * 0.3);
        final LivingEntity living = host.spawnWaveZombieAt(kind, location);
        if (living == null) {
            host.session().discardRemainingZombie();
            return;
        }
        // Task-39: every dropped monster carries the literal temporary ufo_drop
        // scoreboard tag (plus a PDC ownership marker). Ordinary monsters get
        // fall damage immunity via FALL_DAMAGE_MULTIPLIER=0; Sentinel keeps the
        // existing Slow Falling delivery (never fall immunity multiplier).
        living.addScoreboardTag(UFO_DROP_TAG);
        living.getPersistentDataContainer().set(ufoDropKey, PersistentDataType.STRING,
                host.session() == null ? "1" : String.valueOf(host.session().getRound()));
        if (UfoDropRules.isAirdropKind(kind)) {
            living.addPotionEffect(new PotionEffect(PotionEffectType.SLOW_FALLING,
                    UFO_SLOW_FALL_TICKS, 0, false, false, true));
        } else {
            protectUfoDropFall(living);
        }
        host.plugin().getLogger().fine("[ufo] dropped " + kind.id() + " at "
                + String.format(Locale.ROOT, "%.2f,%.2f,%.2f",
                location.getX(), location.getY(), location.getZ()));
    }

    /**
     * A clear landing column under the central UFO, or null.
     *
     * <p>Task-21 fix for "史莱姆 R10+ 空投卡在玻璃柱/不会动": the previous check
     * only looked at y=72..73, so a column whose drop path or landing spot was
     * blocked by the UFO glass curtain / dome still passed and the monster
     * landed inside a glass block. The whole descent now has to be clear:
     * solid floor at y=71 plus <b>air from y=72 up to the spawn height
     * {@link #UFO_DROP_Y}</b> (101). This is generic: any placed UFO glass /
     * dome block in the column excludes it, independent of how the visuals are
     * implemented.</p>
     *
     * <p><b>2026-12-21 20:0x user feedback ("史莱姆 magma cube 铁傀儡会卡在飞碟
     * 上 / 卡在飞碟的玻璃片上"):</b> the check only reached y=101, so the dome's
     * top panes at y=102/103 and the smooth_stone anchors at y=104 were never
     * inspected — a column with panes only in those top layers passed, the mob
     * spawned at y=101 inside the dome shell and its head / wide body stuck in
     * the glass. The column is now required to be air from y=72 through the
     * anchors (y=104, {@link UfoVisualRules#SMOOTH_STONE_Y}); additionally a
     * 3x3 footprint around the landing column must be air across the dome band
     * (y=97..104, {@link UfoOpeningAnimation#DOME_MIN_WORLD_Y}..anchors) so
     * wide bodies (Iron Golem 1.4 wide) cannot overlap ring panes either.</p>
     */
    private int[] pickUfoLandingSpot() {
        final List<int[]> spots = new ArrayList<>();
        for (int x = UFO_LAND_X_MIN; x <= UFO_LAND_X_MAX; x++) {
            for (int z = UFO_LAND_Z_MIN; z <= UFO_LAND_Z_MAX; z++) {
                final Block floor = host.activeWorld().getBlockAt(x, UFO_LAND_FLOOR_Y, z);
                if (floor.getType().isSolid() && !floor.getType().isAir()
                        && isClearUfoDropColumn(x, z)
                        && UfoVisualRules.dropFootprintClearOfDome(x, z)
                        && isClearUfoDropFootprint(x, z)) {
                    spots.add(new int[] {x, z});
                }
            }
        }
        if (spots.isEmpty()) {
            return null;
        }
        return spots.get(ThreadLocalRandom.current().nextInt(spots.size()));
    }

    /** True when every block from y=72 through the y=104 dome anchors is air. */
    private boolean isClearUfoDropColumn(final int x, final int z) {
        if (host.activeWorld() == null) {
            return false;
        }
        final int top = UfoVisualRules.SMOOTH_STONE_Y;
        for (int y = UFO_LAND_FLOOR_Y + 1; y <= top; y++) {
            if (!host.activeWorld().getBlockAt(x, y, z).getType().isAir()) {
                return false;
            }
        }
        return true;
    }

    /**
     * True when the 3x3 columns around the landing column are all air across
     * the dome band (y=97..104). A 2.9-wide body can be dropped at the centre
     * of this footprint without overlapping ring panes or the y=104 anchors.
     */
    private boolean isClearUfoDropFootprint(final int x, final int z) {
        if (host.activeWorld() == null) {
            return false;
        }
        for (int dx = -1; dx <= 1; dx++) {
            for (int dz = -1; dz <= 1; dz++) {
                if (dx == 0 && dz == 0) {
                    continue;
                }
                for (int y = UfoOpeningAnimation.DOME_MIN_WORLD_Y;
                     y <= UfoVisualRules.SMOOTH_STONE_Y; y++) {
                    if (!host.activeWorld().getBlockAt(x + dx, y, z + dz).getType().isAir()) {
                        return false;
                    }
                }
            }
        }
        return true;
    }

    /** Original FALL_DAMAGE_MULTIPLIER base -> 0 for an ordinary (non-Sentinel) UFO drop. */
    private void protectUfoDropFall(final LivingEntity living) {
        if (living == null) {
            return;
        }
        final AttributeInstance fallAttribute = living.getAttribute(Attribute.FALL_DAMAGE_MULTIPLIER);
        if (fallAttribute == null) {
            return;
        }
        final UUID id = living.getUniqueId();
        if (!ufoFallMultiplierOriginal.containsKey(id)) {
            ufoFallMultiplierOriginal.put(id, fallAttribute.getBaseValue());
        }
        fallAttribute.setBaseValue(0.0);
    }

    /** True while {@code entity} carries the temporary literal ufo_drop tag or its PDC owner marker. */
    public boolean isUfoDropEntity(final Entity entity) {
        if (entity == null) {
            return false;
        }
        return entity.getScoreboardTags().contains(UFO_DROP_TAG)
                || entity.getPersistentDataContainer().has(ufoDropKey, PersistentDataType.STRING);
    }

    /**
     * Clears all temporary airdrop state from one entity: removes the literal
     * ufo_drop tag and PDC marker, restores the saved FALL_DAMAGE_MULTIPLIER
     * base for ordinary drops and removes the Sentinel Slow Falling effect.
     * Safe/no-op for entities that are not UFO drops.
     */
    public void clearUfoDropState(final Entity entity) {
        if (entity == null || !isUfoDropEntity(entity)) {
            return;
        }
        if (entity.getScoreboardTags().contains(UFO_DROP_TAG)) {
            entity.removeScoreboardTag(UFO_DROP_TAG);
        }
        entity.getPersistentDataContainer().remove(ufoDropKey);
        final Double original = ufoFallMultiplierOriginal.remove(entity.getUniqueId());
        if (original != null && entity instanceof LivingEntity living) {
            final AttributeInstance fallAttribute = living.getAttribute(Attribute.FALL_DAMAGE_MULTIPLIER);
            if (fallAttribute != null) {
                fallAttribute.setBaseValue(original);
            }
        }
        if (entity instanceof LivingEntity living) {
            if (living.hasPotionEffect(PotionEffectType.SLOW_FALLING)) {
                living.removePotionEffect(PotionEffectType.SLOW_FALLING);
            }
            living.setFallDistance(0.0f);
        }
    }

    /** Clears temporary airdrop state from every tagged/PDC-owned entity in the active world. */
    private void clearAllUfoDropStates() {
        if (host.activeWorld() != null) {
            for (final Entity entity : new ArrayList<>(host.activeWorld().getEntities())) {
                if (isUfoDropEntity(entity)) {
                    clearUfoDropState(entity);
                }
            }
        }
        ufoFallMultiplierOriginal.clear();
    }

    /**
     * Changes one transient UFO visual block through {@code setSessionBlock}
     * and remembers its position for selective rollback. Skips positions
     * already recorded by another owner (windows/doors/task-53) and no-op
     * changes, so the UFO cleanup never steals another system's saved block.
     */
    private boolean setUfoVisualBlock(final Block block, final BlockData data) {
        if (block == null || data == null) {
            return false;
        }
        final BlockPos pos = new BlockPos(block.getX(), block.getY(), block.getZ());
        if (host.recordedChanges().contains(pos)) {
            return false;
        }
        if (block.getBlockData().equals(data)) {
            return false;
        }
        host.setSessionBlock(block, data);
        ufoVisualBlocks.add(pos);
        return true;
    }

    /**
     * R10+ static UFO visual (task-39 geometry + task-26 real dome): the eight
     * {@code smooth_stone} anchors at y=104 (four corners ±3,9/15 + four edge
     * midpoints ±4,12 and 0,8/16) plus the <b>decoded glass dome</b>
     * ({@link UfoVisualRules#domePanes()}, 155 lime panes at world x -4..4 /
     * y 97..103 / z 8..16, each with its decoded connection state). This
     * replaces the old 43-pane 8-column pillar curtain (“一个shit” feedback) and
     * is used directly on every R11+ round (no animation) and as the take-over
     * target after R10's opening. Every changed block goes through
     * {@link #setUfoVisualBlock} (setSessionBlock + own position set) and is
     * tracked in {@link #ufoVisualBlocks} for selective restore only.
     */
    public void setupUfoVisualsForRound() {
        if (host.session() == null || host.activeWorld() == null || host.session().getPhase() != GamePhase.RUNNING) {
            return;
        }
        clearUfoVisuals();
        final int stones = placeUfoAnchors();
        int panes = 0;
        for (final UfoVisualRules.DomePane pane : UfoVisualRules.domePanes()) {
            final Block block = host.activeWorld().getBlockAt(pane.x(), pane.y(), pane.z());
            final BlockData paneData = Bukkit.createBlockData(pane.state());
            if (block.getBlockData().equals(paneData)) {
                ufoActivePanes.add(pane.pane());
                panes++;
            } else if (block.getType().isAir() && setUfoVisualBlock(block, paneData)) {
                ufoActivePanes.add(pane.pane());
                panes++;
            }
        }
        host.plugin().getLogger().fine("[ufo] dome visual active for round "
                + (host.session() == null ? "?" : host.session().getRound()) + ": anchors=" + stones
                + " domePanes=" + panes + "/" + UfoVisualRules.DOME_PANE_COUNT
                + " (decoded r10dymaticopen dome, R10+ long-term visual)");
    }

    /**
     * Places the eight task-39 {@code smooth_stone} anchors at y=104 through
     * {@link #setUfoVisualBlock} and returns how many are present. Anchors sit
     * above the dome box, so they never collide with a pane.
     */
    private int placeUfoAnchors() {
        final BlockData stoneData = Material.SMOOTH_STONE.createBlockData();
        int stones = 0;
        for (final UfoVisualRules.Point point : UfoVisualRules.smoothStonePositions()) {
            final Block block = host.activeWorld().getBlockAt(point.x(), point.y(), point.z());
            if (block.getBlockData().equals(stoneData)) {
                stones++;
            } else if (setUfoVisualBlock(block, stoneData)) {
                stones++;
            }
        }
        return stones;
    }

    /** Restores only this round's UFO blocks via MapRuntime selective rollback and clears particle positions. */
    private void clearUfoVisuals() {
        if (!ufoVisualBlocks.isEmpty() && host.activeWorld() != null) {
            host.restoreSessionBlocks(ufoVisualBlocks);
        }
        ufoVisualBlocks.clear();
        ufoActivePanes.clear();
    }

    /**
     * Clears all transient UFO state (task-26 R10 opening animation, task-39/
     * task-26 static dome + anchors, tags, fall protection, Slow Falling) for a
     * round boundary (round clear, jump/skip, game over, abort, cleanup, new
     * round). Both block layers restore only their own recorded positions
     * through {@code restoreSessionBlocks} (the opening set and the static
     * visual set, which includes adopted R10 dome panes); the global
     * {@code restoreBlocks()} is never used here.
     */
    public void clearUfoRoundState() {
        clearUfoOpeningAnimation();
        clearUfoVisuals();
        clearAllUfoDropStates();
    }

    /** One green dust particle per actual lime-pane position; never at empty sampled coordinates. */
    public void tickUfoVisuals() {
        if (ufoActivePanes.isEmpty() || host.activeWorld() == null || host.session() == null
                || host.session().getPhase() != GamePhase.RUNNING) {
            return;
        }
        final Particle.DustOptions dust = new Particle.DustOptions(
                Color.fromRGB(UfoVisualRules.PARTICLE_COLOR_RGB), 1.0f);
        for (final UfoVisualRules.Pane pane : ufoActivePanes) {
            host.activeWorld().spawnParticle(Particle.DUST,
                    new Location(host.activeWorld(), pane.x() + 0.5, pane.y() + 0.5, pane.z() + 0.5),
                    1, 0.0, 0.0, 0.0, 0.0, dust);
        }
    }

    /**
     * One-tick landing/state sweep for UFO drops: while airborne, ordinary
     * drops keep fall distance cleared as belt-and-braces beside the
     * FALL_DAMAGE_MULTIPLIER=0 attribute; on landing (or Sentinel ground
     * contact) clear the tag/PDC, restore the original fall multiplier and
     * remove Slow Falling. Runs only while RUNNING; death/invalid/clear paths
     * also call {@link #clearUfoDropState(Entity)}.
     */
    public void tickUfoDropStates() {
        if (host.session() == null || host.cleaningUp() || host.activeWorld() == null
                || host.session().getPhase() != GamePhase.RUNNING) {
            return;
        }
        for (final TrackedZombie tracked : new ArrayList<>(host.zombies().values())) {
            final LivingEntity entity = tracked.entity();
            if (entity == null || !entity.isValid() || entity.isDead()
                    || !isUfoDropEntity(entity)) {
                continue;
            }
            final boolean landed = entity.isOnGround()
                    || (entity.getVehicle() != null && entity.getVehicle().isOnGround());
            if (landed) {
                clearUfoDropState(entity);
            } else if (entity.getFallDistance() > 0.0f) {
                entity.setFallDistance(0.0f);
            }
        }
    }

    // ------------------------------------------ task-26 R10 opening animation

    /**
     * Task-26: plays the one-off R10 "UFO opening" at round start.
     *
     * <p>Only R10 reaches this method ({@link #spawnRound} gates on
     * {@link UfoOpeningAnimation#playsOpeningAnimation(int)}); R11+ places the
     * static dome directly. Decoded from {@code r10dymaticopen.schem}: a single
     * pass shallow → middle → deep, 4 ticks per pose = 12 ticks = 0.6 s
     * ({@link UfoOpeningAnimation#openingSchedule()}), ending exactly on the
     * long-term dome pose (frame 0). Only lime stained-glass panes are placed
     * (never the three red_wool markers, never the static iron-trapdoor rim),
     * each via {@code MapRuntime.setSessionBlock} and tracked in
     * {@link #ufoOpeningBlocks} for selective rollback.</p>
     *
     * <p>The 8 smooth_stone anchors are placed when the opening finishes (they
     * would be hidden by nothing during the 0.6 s animation). Warning-timing
     * contract untouched: the UFO Elder Guardian sequence stays on ticks 0..170
     * (Giant uses its own converted/cure sequence), wave0 of R10 keeps its 200
     * ticks (30 of silence after the warning); the 12-tick opening leaves 188
     * ticks before wave0.</p>
     */
    public void startUfoOpeningAnimation(final int roundNumber) {
        clearUfoOpeningAnimation();
        if (host.session() == null || host.activeWorld() == null || host.cleaningUp()
                || host.session().getPhase() != GamePhase.RUNNING
                || !host.currentMapRules().ufoEnabled()
                || !UfoDropRules.isDropRound(roundNumber)
                || !UfoOpeningAnimation.playsOpeningAnimation(roundNumber)) {
            return;
        }
        final List<UfoOpeningAnimation.Step> schedule = UfoOpeningAnimation.openingSchedule();
        final int token = ++ufoOpeningSequence;
        ufoOpeningRound = roundNumber;
        ufoOpeningElapsedTicks = 0;
        applyUfoOpeningFrame(UfoOpeningAnimation.frameAtTick(schedule, 0L));
        host.plugin().getLogger().fine("[ufo] opening animation started for round " + roundNumber
                + ": poses=" + UfoOpeningAnimation.OPENING_SEQUENCE_FRAMES.length
                + " (shallow->middle->deep) ticks/pose="
                + UfoOpeningAnimation.OPENING_TICKS_PER_FRAME + " total="
                + UfoOpeningAnimation.openingTotalTicks() + "t (R10 only) domePanes="
                + UfoOpeningAnimation.DOME_PANE_COUNT);
        ufoOpeningTask = Bukkit.getScheduler().runTaskTimer(host.plugin(), () -> {
            if (token != ufoOpeningSequence) {
                return; // superseded or cancelled by a round boundary
            }
            if (host.session() == null || host.cleaningUp() || host.session().getPhase() != GamePhase.RUNNING
                    || host.session().getRound() != roundNumber || ufoOpeningRound != roundNumber) {
                clearUfoOpeningAnimation();
                return;
            }
            ufoOpeningElapsedTicks++;
            final int frame = UfoOpeningAnimation.frameAtTick(schedule, ufoOpeningElapsedTicks);
            if (frame < 0) {
                finishUfoOpeningAnimation();
                return;
            }
            if (frame != ufoOpeningFrame) {
                applyUfoOpeningFrame(frame);
            }
        }, 1L, 1L);
    }

    /**
     * Task-53: switches the displayed opening pose. The diff keeps shared
     * positions recorded (only their block data is re-stated) and selectively
     * restores the panes that the new pose no longer uses
     * ({@link UfoOpeningAnimation#panesToRestoreOnSwitch(int, int)} through
     * {@code restoreSessionBlocks}), so it never touches task-39 static
     * visuals, window boards, doors or any other session() block. Positions
     * already booked by another system are skipped; the three red_wool markers
     * and the rim trapdoors are never part of any list handled here.
     */
    private void applyUfoOpeningFrame(final int frameIndex) {
        if (host.activeWorld() == null || frameIndex < 0 || frameIndex >= UfoOpeningAnimation.FRAME_COUNT) {
            return;
        }
        final List<UfoOpeningAnimation.Block> panes = UfoOpeningAnimation.frame(frameIndex).glassPanes();
        final Map<BlockPos, UfoOpeningAnimation.Block> next = new LinkedHashMap<>();
        for (final UfoOpeningAnimation.Block pane : panes) {
            next.put(new BlockPos(pane.worldX(), pane.worldY(), pane.worldZ()), pane);
        }
        // 1) Selectively restore panes of the previous pose that the new pose
        //    does not keep (owned positions only -> never another system's block).
        final Set<BlockPos> stale = new HashSet<>();
        if (ufoOpeningFrame >= 0 && ufoOpeningFrame != frameIndex) {
            for (final UfoOpeningAnimation.Block b
                    : UfoOpeningAnimation.panesToRestoreOnSwitch(ufoOpeningFrame, frameIndex)) {
                final BlockPos pos = new BlockPos(b.worldX(), b.worldY(), b.worldZ());
                if (ufoOpeningBlocks.contains(pos)) {
                    stale.add(pos);
                }
            }
        }
        // Defensive: any position we still own that the next pose does not use.
        for (final BlockPos pos : ufoOpeningBlocks) {
            if (!next.containsKey(pos)) {
                stale.add(pos);
            }
        }
        if (!stale.isEmpty()) {
            host.restoreSessionBlocks(stale);
            ufoOpeningBlocks.removeAll(stale);
        }
        // 2) Place / re-state the new pose's panes. setSessionBlock records the
        //    ORIGINAL block data only on the first write of a position, so a
        //    shared position keeps its pre-animation original across poses.
        for (final Map.Entry<BlockPos, UfoOpeningAnimation.Block> entry : next.entrySet()) {
            final BlockPos pos = entry.getKey();
            final boolean owned = ufoOpeningBlocks.contains(pos);
            if (!owned && host.recordedChanges().contains(pos)) {
                continue; // another system's session block at this position: never steal it
            }
            final Block block = host.activeWorld().getBlockAt(pos.x(), pos.y(), pos.z());
            final BlockData data = Bukkit.createBlockData(entry.getValue().state());
            if (block.getBlockData().equals(data)) {
                continue;
            }
            host.setSessionBlock(block, data);
            ufoOpeningBlocks.add(pos);
        }
        ufoOpeningFrame = frameIndex;
    }

    /**
     * Task-26: the R10 opening reached its last tick (round tick 12). The
     * final pose is already the long-term dome pose, so instead of restoring it
     * and re-placing the same 155 panes (which would flicker), the animation's
     * panes are <b>adopted</b> as the static dome: ownership moves from
     * {@link #ufoOpeningBlocks} to {@link #ufoVisualBlocks}, the particle list
     * switches to the dome positions and the 8 smooth_stone anchors are placed.
     * If the last frame is not the dome pose (defensive), the animation is
     * rolled back and {@link #setupUfoVisualsForRound()} places the dome
     * normally. Does nothing if the session()/round changed in between.
     */
    private void finishUfoOpeningAnimation() {
        final int roundNumber = ufoOpeningRound;
        final int elapsed = ufoOpeningElapsedTicks;
        final int frame = ufoOpeningFrame;
        if (host.session() == null || host.cleaningUp() || host.session().getPhase() != GamePhase.RUNNING
                || host.session().getRound() != roundNumber
                || !host.currentMapRules().ufoEnabled()
                || !UfoDropRules.isDropRound(roundNumber)) {
            clearUfoOpeningAnimation();
            return;
        }
        if (frame != UfoOpeningAnimation.DOME_FRAME_INDEX) {
            clearUfoOpeningAnimation();
            setupUfoVisualsForRound();
            host.plugin().getLogger().fine("[ufo] opening finished at tick " + elapsed
                    + " from non-dome pose " + frame + "; dome re-placed for round " + roundNumber);
            return;
        }
        adoptUfoOpeningDomeAsStatic();
        final int stones = placeUfoAnchors();
        host.plugin().getLogger().fine("[ufo] opening finished at tick " + elapsed
                + "; adopted " + ufoVisualBlocks.size() + " dome blocks as the R10+ static visual"
                + " (anchors=" + stones + ")");
    }

    /**
     * Task-26: turns the opening's final dome panes into the static R10+ dome
     * without restoring/replacing them. Cancels the task, transfers the owned
     * positions to {@link #ufoVisualBlocks} (so round-end cleanup restores
     * exactly these blocks) and rebuilds the particle list from
     * {@link UfoVisualRules#domePanePositions()}.
     */
    private void adoptUfoOpeningDomeAsStatic() {
        endUfoOpeningTask();
        ufoVisualBlocks.addAll(ufoOpeningBlocks);
        ufoOpeningBlocks.clear();
        ufoActivePanes.clear();
        ufoActivePanes.addAll(UfoVisualRules.domePanePositions());
        ufoOpeningFrame = -1;
        ufoOpeningElapsedTicks = 0;
        ufoOpeningRound = -1;
    }

    /** Cancels the opening task and bumps the token, WITHOUT restoring any block. */
    private void endUfoOpeningTask() {
        ufoOpeningSequence++;
        cancelTask(ufoOpeningTask);
        ufoOpeningTask = null;
    }

    /**
     * Task-53: cancels the opening-animation task (if any), restores ONLY the
     * session() block positions it recorded in {@link #ufoOpeningBlocks}
     * (through {@code restoreSessionBlocks}) and clears its state. It never
     * calls the global {@code restoreBlocks()} and never touches the task-39
     * visual set, window boards or doors. Idempotent; called from
     * {@link #clearUfoRoundState()} so round clear / jump / skip / game over /
     * abort / cleanup / next round all roll the animation back.
     */
    private void clearUfoOpeningAnimation() {
        endUfoOpeningTask();
        final Set<BlockPos> stale = new HashSet<>(ufoOpeningBlocks);
        if (!stale.isEmpty() && host.activeWorld() != null) {
            host.restoreSessionBlocks(stale);
        }
        ufoOpeningBlocks.clear();
        ufoOpeningFrame = -1;
        ufoOpeningElapsedTicks = 0;
        ufoOpeningRound = -1;
    }
}
