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
import org.bukkit.util.BoundingBox;
import org.bukkit.util.Vector;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ThreadLocalRandom;
import io.github.zombiesaa.zombie.ZombieManager;
import static io.github.zombiesaa.zombie.ZombieManager.UFO_DROP_TAG;

/**
 * Zombie UFO service: the R10+ central-UFO drop, transient visual blocks and
 * R10 opening animation. Owns its UFO state fields locally in the shared live
 * {@link ZombieManager} host; block changes go through session block recording
 * and are restored selectively.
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
    /** Positions owned by the running opening (grown glass panes + opened y=105 hatch cells). */
    private final Set<BlockPos> ufoOpeningBlocks = new HashSet<>();
    private BukkitTask ufoOpeningTask;
    private int ufoOpeningTicks;
    private int ufoOpeningSoundsPlayed;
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
        final Location location = new Location(host.activeWorld(),
                spot[0] + 0.5,
                UFO_DROP_Y,
                spot[1] + 0.5);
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
     * top panes at y=102/103 and the y=104 bottom ring were never inspected —
     * a column with panes only in those top layers passed, the mob spawned at
     * y=101 inside the dome shell and its head / wide body stuck in the glass.
     * The column is now required to be air from y=72 through y=104
     * ({@link UfoVisualRules#SMOOTH_STONE_Y}, one below the y=105 exit hatch);
     * additionally a 3x3 footprint around the landing column must be air across
     * the dome band (y=97..104, {@link UfoOpeningAnimation#DOME_MIN_WORLD_Y}..104)
     * so wide bodies (Iron Golem 1.4 wide) cannot overlap ring panes either.</p>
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
        // Prefer spots tight around the UFO center (within 1 block) so mobs drop straight down
        // the middle of the shaft and never drift onto hanging glass panes along the rim.
        final List<int[]> inner = new ArrayList<>();
        for (final int[] s : spots) {
            if (Math.abs(s[0] - UfoVisualRules.CENTER_X) <= 1
                    && Math.abs(s[1] - UfoVisualRules.CENTER_Z) <= 1) {
                inner.add(s);
            }
        }
        final List<int[]> pool = inner.isEmpty() ? spots : inner;
        return pool.get(ThreadLocalRandom.current().nextInt(pool.size()));
    }

    /** True when every block from y=72 through the y=104 ring layer is air. */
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
     * the entire UFO dome + hanging glass curtain band (y=85..104), so neither wide bodies
     * nor drifting wolves can snag on hanging lime stained glass panes below y=97.
     */
    private boolean isClearUfoDropFootprint(final int x, final int z) {
        if (host.activeWorld() == null) {
            return false;
        }
        final int minY = Math.min(85, UfoOpeningAnimation.DOME_MIN_WORLD_Y);
        for (int dx = -1; dx <= 1; dx++) {
            for (int dz = -1; dz <= 1; dz++) {
                if (dx == 0 && dz == 0) {
                    continue;
                }
                for (int y = minY; y <= UfoVisualRules.SMOOTH_STONE_Y; y++) {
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
     * Changes one transient static UFO visual block through {@code setSessionBlock}
     * and remembers its position for selective rollback. Never touches positions
     * owned by the running opening animation or by another system, and never
     * overwrites foreign non-air blocks with decorative glass panes.
     */
    private boolean setUfoVisualBlock(final Block block, final BlockData data) {
        if (block == null || data == null) {
            return false;
        }
        final BlockPos pos = new BlockPos(block.getX(), block.getY(), block.getZ());
        final boolean owned = ufoVisualBlocks.contains(pos);
        if (ufoOpeningBlocks.contains(pos) || (!owned && host.recordedChanges().contains(pos))) {
            return false;
        }
        if (block.getBlockData().equals(data)) {
            ufoVisualBlocks.add(pos);
            return true;
        }
        if (!owned && data.getMaterial() == Material.LIME_STAINED_GLASS_PANE
                && !block.getType().isAir()) {
            return false;
        }
        host.setSessionBlock(block, data);
        ufoVisualBlocks.add(pos);
        return true;
    }

    /**
     * Static R10+ UFO visual (used on R11+; R10 opening adopts the identical
     * final state without flicker): full 155-pane lime glass dome below/at
     * y=103 plus the y=105 exit hatch already open (45 cells set to air,
     * uncovering the map's real 45 black_wool blocks at y=107). The surrounding
     * y=104 dispenser/quartz ring and the 8 iron trapdoors at y=103 are never
     * overwritten — the old task-39 "8 smooth_stone anchors" overwrote 8 real
     * ring dispensers at y=104 and are removed. {@code black_wool} is never
     * placed or removed by us: opening the y=105 hatch uncovers it. All changed
     * positions are tracked in {@link #ufoVisualBlocks} for selective restore.
     */
    public void setupUfoVisualsForRound() {
        if (host.session() == null || host.activeWorld() == null || host.session().getPhase() != GamePhase.RUNNING) {
            return;
        }
        clearUfoOpeningAnimation();
        clearUfoVisuals();
        final int panes = placeStaticGlassDome();
        final int hatchOpened = openStaticHatch();
        host.plugin().getLogger().fine("[ufo] open UFO static visual active for round "
                + (host.session() == null ? "?" : host.session().getRound())
                + ": glassDomePanes=" + panes + "/" + UfoVisualRules.DOME_PANE_COUNT
                + " openHatchCells=" + hatchOpened + "/" + UfoOpeningAnimation.HATCH_BLOCK_COUNT
                + " (y=105 hatch open -> y=107 black exit uncovered)");
    }

    /** Places the 155 decoded lime glass dome panes as static visuals and populates particle panes. */
    private int placeStaticGlassDome() {
        for (final UfoVisualRules.DomePane pane : UfoVisualRules.domePanes()) {
            final Block block = host.activeWorld().getBlockAt(pane.x(), pane.y(), pane.z());
            final BlockData paneData = Bukkit.createBlockData(pane.state());
            if (setUfoVisualBlock(block, paneData)) {
                final UfoVisualRules.Pane p = pane.pane();
                if (!ufoActivePanes.contains(p)) {
                    ufoActivePanes.add(p);
                }
            }
        }
        return ufoActivePanes.size();
    }

    /** Opens all 45 y=105 hatch cells to air (static state), recording their original stone/smooth_stone. */
    private int openStaticHatch() {
        final BlockData airData = Material.AIR.createBlockData();
        int opened = 0;
        for (final UfoOpeningAnimation.HatchCell cell : UfoOpeningAnimation.hatchCells()) {
            final Block block = host.activeWorld().getBlockAt(cell.x(), cell.y(), cell.z());
            if (setUfoVisualBlock(block, airData)) {
                opened++;
            }
        }
        return opened;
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
     * Clears all transient UFO state (R10 opening animation, R10+ static open
     * visual, tags, fall protection, Slow Falling) for a round boundary (round
     * clear, jump/skip, game over, abort, cleanup, new round). Both block sets
     * restore only their own recorded positions through {@code restoreSessionBlocks}
     * (including hatch cells, whose recorded originals are the map's real
     * {@code smooth_stone} cross and {@code stone} petals); the global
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
            if (entity == null || !entity.isValid() || entity.isDead()) {
                continue;
            }
            // Final safety-net fallback: if any airborne/UFO-zone mob's bounding box intersects
            // a lime stained glass pane (e.g. wide Iron Golem or Wolf snagging on the dome),
            // teleport it 1 block toward the UFO drop center (0.5, 100.0, 12.5) (`tp ^^^1`).
            if (entity.getLocation().getY() >= 85.0 && nudgeOutOfUfoLimeGlassPane(entity)) {
                entity.setFallDistance(0.0f);
                continue;
            }
            if (!isUfoDropEntity(entity)) {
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

    /**
     * Checks whether the entity's bounding box (with a slight 0.08-block margin for panes
     * underfoot) intersects any {@link Material#LIME_STAINED_GLASS_PANE}. If so, teleports
     * the entity 1 block toward the UFO drop center {@code (0.5, 100.0, 12.5)} (equivalent
     * to facing the UFO center and running {@code tp ^^^1}).
     */
    private boolean nudgeOutOfUfoLimeGlassPane(final LivingEntity entity) {
        final org.bukkit.World world = entity.getWorld();
        if (world == null) {
            return false;
        }
        final BoundingBox box = entity.getBoundingBox().clone().expand(0.08, 0.08, 0.08);
        final int minX = (int) Math.floor(box.getMinX());
        final int maxX = (int) Math.floor(box.getMaxX());
        final int minY = (int) Math.floor(box.getMinY());
        final int maxY = (int) Math.floor(box.getMaxY());
        final int minZ = (int) Math.floor(box.getMinZ());
        final int maxZ = (int) Math.floor(box.getMaxZ());
        boolean stuckInPane = false;
        outer:
        for (int bx = minX; bx <= maxX; bx++) {
            for (int by = minY; by <= maxY; by++) {
                for (int bz = minZ; bz <= maxZ; bz++) {
                    if (world.getBlockAt(bx, by, bz).getType() == Material.LIME_STAINED_GLASS_PANE) {
                        stuckInPane = true;
                        break outer;
                    }
                }
            }
        }
        if (!stuckInPane) {
            return false;
        }
        final Location loc = entity.getLocation();
        final double centerX = UfoVisualRules.CENTER_X + 0.5;
        final double centerY = 100.0;
        final double centerZ = UfoVisualRules.CENTER_Z + 0.5;
        final Vector toCenter = new Vector(
                centerX - loc.getX(),
                centerY - loc.getY(),
                centerZ - loc.getZ());
        final Vector step = toCenter.lengthSquared() > 1.0e-4
                ? toCenter.normalize()
                : new Vector(0.0, -1.0, 0.0);
        final Location dest = loc.clone().add(step);
        entity.teleport(dest);
        return true;
    }

    // ------------------------------------------ 2026-12-25 R10 opening animation

    /**
     * Plays the R10 UFO opening (R10 only; {@link UfoOpeningAnimation#playsOpeningAnimation(int)}):
     * <ul>
     *   <li><b>Glass grows one segment per warning sound</b> — driven by
     *       {@link #onUfoWarningSoundPlayed(int)} called from
     *       {@code ZombieSpawnService.playUfoWarningSound()}. 15 sounds at ticks
     *       0..170 -> 15 additive segments (no mid-growth pane removal), growing
     *       from the top y=103 rim down to the y=97 tip into the full 155-pane dome.</li>
     *   <li><b>Hatch opens inside-out, synced with the warnings</b> — the same
     *       15 warning sounds drive the 45 blocks at {@code y=105} (13
     *       {@code smooth_stone} cross + 32 {@code stone} petals, above y=103):
     *       3 cells per sound, 15 steps × 3 = 45 (inside -> outside by squared
     *       radius, opposite pairs first within each radius ring). Sound #1
     *       opens the centre + two opposite cross arms; sound #15 opens the
     *       last 3 outer cells. Opened cells become air via {@code setSessionBlock}
     *       (original stone/smooth_stone recorded for restore), uncovering the
     *       map's real {@code black_wool} exit at y=107 without touching black_wool.
     *       No independent tick timer drives the hatch.</li>
     *   <li><b>Warning/airdrop timing unchanged</b> — UFO warning stays on ticks
     *       0..170 (Giant warnings separate); animation adopts the finished
     *       state at tick {@link UfoOpeningAnimation#OPENING_FINISH_TICK} (171),
     *       before R10 wave0 at tick 200.</li>
     * </ul>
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
        clearUfoVisuals(); // opening starts on pristine UFO blocks (closed hatch, no old dome)
        final int token = ++ufoOpeningSequence;
        ufoOpeningRound = roundNumber;
        ufoOpeningTicks = 0;
        ufoOpeningSoundsPlayed = 0;
        // Nothing is opened here: the first warning sound (played synchronously at
        // tick 0 by scheduleGiantWarnings) grows glass segment #1 and opens hatch
        // step #1 together; sound #15 (tick 170) completes both.
        host.plugin().getLogger().fine("[ufo] opening animation started for round " + roundNumber
                + ": glass segments=" + UfoOpeningAnimation.glassSegmentCount()
                + " (1 per warning sound, 0..170t); hatch y=105 steps="
                + UfoOpeningAnimation.hatchStepCount() + " ("
                + UfoOpeningAnimation.HATCH_BLOCKS_PER_STEP
                + " cells per warning sound, inside-out, completes on sound #15)"
                + " (adopt at " + UfoOpeningAnimation.OPENING_FINISH_TICK + "t, wave0 200t, R10 only)");
        ufoOpeningTask = Bukkit.getScheduler().runTaskTimer(host.plugin(), () -> {
            if (token != ufoOpeningSequence) {
                return; // superseded or cancelled by a round boundary
            }
            if (host.session() == null || host.cleaningUp() || host.session().getPhase() != GamePhase.RUNNING
                    || host.session().getRound() != roundNumber || ufoOpeningRound != roundNumber) {
                clearUfoOpeningAnimation();
                return;
            }
            ufoOpeningTicks++;
            if (ufoOpeningTicks >= UfoOpeningAnimation.OPENING_FINISH_TICK) {
                finishUfoOpeningAnimation();
            }
        }, 1L, 1L);
    }

    /**
     * Advances the opening on one UFO warning sound that actually played:
     * grows glass segment {@code n} and opens hatch step {@code n} together
     * (both 1..15, 1:1 with the sound). No-op outside the active R10 opening
     * (e.g. R11+, after finish, or after round cleanup), so stray warnings can
     * never spawn unowned glass or open the hatch.
     */
    @Override
    public void onUfoWarningSoundPlayed(final int roundNumber) {
        if (ufoOpeningTask == null || roundNumber < 0 || ufoOpeningRound != roundNumber
                || host.session() == null || host.cleaningUp() || host.activeWorld() == null
                || host.session().getPhase() != GamePhase.RUNNING
                || host.session().getRound() != roundNumber
                || !UfoOpeningAnimation.playsOpeningAnimation(roundNumber)) {
            return;
        }
        if (ufoOpeningSoundsPlayed >= UfoOpeningAnimation.glassSegmentCount()) {
            return;
        }
        ufoOpeningSoundsPlayed++;
        applyUfoOpeningGlassSegment(ufoOpeningSoundsPlayed);
        applyUfoOpeningHatchStep(ufoOpeningSoundsPlayed);
    }

    /**
     * Adds glass growth segment {@code soundNumber} (1-based): strictly additive
     * placement (never removes earlier panes during growth), keeping exact
     * decoded connection states. Never places red_wool or rim trapdoors and
     * never steals a position recorded by another system.
     */
    private void applyUfoOpeningGlassSegment(final int soundNumber) {
        if (host.activeWorld() == null) {
            return;
        }
        for (final UfoOpeningAnimation.Block pane : UfoOpeningAnimation.glassGrowthStep(soundNumber)) {
            final BlockPos pos = new BlockPos(pane.worldX(), pane.worldY(), pane.worldZ());
            final boolean owned = ufoOpeningBlocks.contains(pos);
            if (!owned && host.recordedChanges().contains(pos)) {
                continue; // another system's session block: never steal
            }
            final Block block = host.activeWorld().getBlockAt(pos.x(), pos.y(), pos.z());
            if (!owned && !block.getType().isAir()) {
                continue; // never overwrite a non-air block with decorative glass
            }
            final BlockData data = Bukkit.createBlockData(pane.state());
            if (!block.getBlockData().equals(data)) {
                host.setSessionBlock(block, data); // records original air on first write
            }
            ufoOpeningBlocks.add(pos);
        }
        refreshOpeningGlassParticles();
    }

    /**
     * Opens hatch step {@code soundNumber} (1-based, 1..15; 3 cells): sets those
     * {@code smooth_stone} / {@code stone} hatch blocks at y=105 to air,
     * uncovering the y=107 black_wool exit inside-out. Never restores opened
     * cells during opening (hatch only opens further).
     */
    private void applyUfoOpeningHatchStep(final int soundNumber) {
        if (host.activeWorld() == null) {
            return;
        }
        final BlockData airData = Material.AIR.createBlockData();
        for (final UfoOpeningAnimation.HatchCell cell : UfoOpeningAnimation.hatchStep(soundNumber)) {
            final BlockPos pos = new BlockPos(cell.x(), cell.y(), cell.z());
            final boolean owned = ufoOpeningBlocks.contains(pos);
            if (!owned && host.recordedChanges().contains(pos)) {
                continue; // another system's session block: never steal
            }
            final Block block = host.activeWorld().getBlockAt(pos.x(), pos.y(), pos.z());
            if (!block.getBlockData().equals(airData)) {
                host.setSessionBlock(block, airData); // records original smooth_stone/stone
            }
            ufoOpeningBlocks.add(pos);
        }
    }

    /** Keeps green dust particles only on glass panes actually placed so far (grows with the glass). */
    private void refreshOpeningGlassParticles() {
        ufoActivePanes.clear();
        for (final UfoOpeningAnimation.Block b
                : UfoOpeningAnimation.glassPanesAfterSegments(ufoOpeningSoundsPlayed)) {
            final BlockPos pos = new BlockPos(b.worldX(), b.worldY(), b.worldZ());
            if (ufoOpeningBlocks.contains(pos)) {
                ufoActivePanes.add(new UfoVisualRules.Pane(b.worldX(), b.worldY(), b.worldZ()));
            }
        }
    }

    /**
     * Opening end (tick 171, after the 15th warning sound at tick 170): ensures
     * all 15 glass segments and all 15 hatch steps are applied (safety net if a
     * warning callback was skipped), then adopts the owned blocks as the static
     * UFO visual without restoring or re-placing (zero flicker). Session/round
     * mismatch rolls back the animation's own blocks instead.
     */
    private void finishUfoOpeningAnimation() {
        final int roundNumber = ufoOpeningRound;
        final int elapsed = ufoOpeningTicks;
        if (host.session() == null || host.cleaningUp() || host.session().getPhase() != GamePhase.RUNNING
                || host.session().getRound() != roundNumber
                || !host.currentMapRules().ufoEnabled()
                || !UfoDropRules.isDropRound(roundNumber)) {
            clearUfoOpeningAnimation();
            return;
        }
        for (int s = ufoOpeningSoundsPlayed + 1; s <= UfoOpeningAnimation.glassSegmentCount(); s++) {
            applyUfoOpeningGlassSegment(s);
            applyUfoOpeningHatchStep(s);
        }
        ufoOpeningSoundsPlayed = UfoOpeningAnimation.glassSegmentCount();
        refreshOpeningGlassParticles();
        final int grownPanes = ufoActivePanes.size();
        final int adoptedPositions = ufoOpeningBlocks.size();
        adoptUfoOpeningAsStatic();
        host.plugin().getLogger().fine("[ufo] opening finished at tick " + elapsed
                + " for round " + roundNumber + ": glassSegments="
                + UfoOpeningAnimation.glassSegmentCount() + ", glassPanes=" + grownPanes
                + "/" + UfoOpeningAnimation.DOME_PANE_COUNT
                + ", hatch open (y=105 uncovered -> y=107 black exit visible); adopted "
                + adoptedPositions + " positions as static UFO visual (y=104 dispensers untouched)");
    }

    /**
     * Transfers ownership of grown glass + opened hatch positions from
     * {@link #ufoOpeningBlocks} to {@link #ufoVisualBlocks} (and cancels the
     * timer task) WITHOUT restoring them, so round-end cleanup still restores
     * exactly those positions through {@code restoreSessionBlocks}.
     */
    private void adoptUfoOpeningAsStatic() {
        endUfoOpeningTask();
        ufoVisualBlocks.addAll(ufoOpeningBlocks);
        ufoOpeningBlocks.clear();
        ufoOpeningTicks = 0;
        ufoOpeningSoundsPlayed = 0;
        ufoOpeningRound = -1;
    }

    /** Cancels the opening task and bumps the token, WITHOUT restoring any block. */
    private void endUfoOpeningTask() {
        ufoOpeningSequence++;
        cancelTask(ufoOpeningTask);
        ufoOpeningTask = null;
    }

    /**
     * Cancels the opening-animation task (if any), restores ONLY positions it
     * recorded in {@link #ufoOpeningBlocks} (grown glass back to air, opened
     * hatch back to original smooth_stone/stone via {@code restoreSessionBlocks})
     * and clears its state. Never calls global {@code restoreBlocks()} and never
     * touches other systems' blocks. Idempotent; called from
     * {@link #clearUfoRoundState()} and before {@link #setupUfoVisualsForRound()}.
     */
    private void clearUfoOpeningAnimation() {
        endUfoOpeningTask();
        final Set<BlockPos> stale = new HashSet<>(ufoOpeningBlocks);
        if (!stale.isEmpty() && host.activeWorld() != null) {
            host.restoreSessionBlocks(stale);
        }
        ufoOpeningBlocks.clear();
        ufoActivePanes.clear();
        ufoOpeningTicks = 0;
        ufoOpeningSoundsPlayed = 0;
        ufoOpeningRound = -1;
    }
}
