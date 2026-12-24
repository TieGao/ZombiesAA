package io.github.zombiesaa.runtime.zombie;

import io.github.zombiesaa.runtime.GameManager;
import io.github.zombiesaa.runtime.RuntimeSupport.TrackedZombie;
import io.github.zombiesaa.compat.CubeMobCompat;
import io.github.zombiesaa.core.session.GamePhase;
import io.github.zombiesaa.core.session.GamePlayer;
import io.github.zombiesaa.map.SpawnPointDefinition;
import io.github.zombiesaa.core.content.ZombieKind;
import io.github.zombiesaa.zombie.AaDamageRules;
import org.bukkit.Bukkit;
import org.bukkit.GameMode;
import org.bukkit.Location;
import org.bukkit.Sound;
import org.bukkit.attribute.Attribute;
import org.bukkit.attribute.AttributeInstance;
import org.bukkit.block.Block;
import org.bukkit.entity.Entity;
import org.bukkit.damage.DamageSource;
import org.bukkit.damage.DamageType;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Player;
import org.bukkit.entity.Zombie;
import org.bukkit.event.entity.EntityDamageEvent;
import org.bukkit.event.entity.SlimeSplitEvent;
import org.bukkit.persistence.PersistentDataType;
import org.bukkit.util.BoundingBox;
import org.bukkit.util.Vector;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ThreadLocalRandom;
import io.github.zombiesaa.zombie.ZombieManager;
import io.github.zombiesaa.zombie.CubeGroundMovement;
import io.github.zombiesaa.zombie.CubeGroundRules;
import io.github.zombiesaa.zombie.CubeSpawnSafety;
import io.github.zombiesaa.zombie.CubeSplitRules;
import io.github.zombiesaa.zombie.SlimePlayerPushRules;
import io.github.zombiesaa.zombie.SpecialMobRules;
import io.github.zombiesaa.zombie.ZombieAppearance;
import io.github.zombiesaa.zombie.ZombieRoundStats;

/**
 * Zombie cube / slime service (R4-03b): Cube spawn-placement helpers, cube
 * walking & push/melee, grow, split-on-death, chain lineage and the Molten /
 * Worm split helpers. Owns the former cube state maps/sets and layout
 * constants; the live runtime is reached through the {@link ZombieManager}
 * host (no state copies).
 */
public final class ZombieCubeService implements ZombieOperations.CubeOperations {

    private final GameManager host;
    private final Map<UUID, Long> cubeNextGrowAt = new HashMap<>();
    private final Map<UUID, Integer> cubeGrowAttempts = new HashMap<>();
    private final Set<UUID> megaChainCubes = new HashSet<>();
    private final Set<UUID> fixedMagmaCubes = new HashSet<>();
    private final Map<UUID, Long> slimeNextAttackAt = new HashMap<>();
    private final Map<UUID, UUID> chainLineageRoot = new HashMap<>();
    private final Map<UUID, Integer> chainLineageSpawned = new HashMap<>();
    private static final double MEGA_CUBE_SPAWN_X = 0.5;
    private static final double MEGA_CUBE_SPAWN_Y = 72.0;
    private static final double MEGA_CUBE_SPAWN_Z = 12.5;
    private static final double SLIME_ATTACK_RANGE = 2.2;
    private static final long SLIME_ATTACK_COOLDOWN_MILLIS = 1_000L;
    private static final double[] SPLIT_CHILD_SEARCH_RADII = {0.5, 1.0, 1.5, 2.0, 2.5, 3.0, 4.0};

    public Map<UUID, Long> cubeNextGrowAt() {
        return cubeNextGrowAt;
    }
    public Map<UUID, Integer> cubeGrowAttempts() {
        return cubeGrowAttempts;
    }
    public Set<UUID> megaChainCubes() {
        return megaChainCubes;
    }
    public Set<UUID> fixedMagmaCubes() {
        return fixedMagmaCubes;
    }
    public Map<UUID, Long> slimeNextAttackAt() {
        return slimeNextAttackAt;
    }
    public Map<UUID, UUID> chainLineageRoot() {
        return chainLineageRoot;
    }
    public Map<UUID, Integer> chainLineageSpawned() {
        return chainLineageSpawned;
    }

    public ZombieCubeService(final GameManager host) {
        if (host == null) {
            throw new NullPointerException("host");
        }
        this.host = host;
    }

    /**
     * [remake] Manual melee reach for a grown cube of {@code size}.
     *
     * <p>{@link #SLIME_ATTACK_RANGE} is a centre-to-centre distance tuned on a
     * Size-1 cube (hitbox half-width 0.51). A grown Magma Blob (Size 9, half
     * width 2.55), a grown Slime Blob (Size 8, half width 2.295) or the
     * 12-block Mega Magma (Size 23, half width 6.12) pushes the player so far
     * from its centre that a plain 2.2 check could never pass and the manual
     * melee would never land. The reach is therefore widened by the extra
     * hitbox half-width, keeping the same ~1.4-block surface gap as the Size-1
     * baseline. All AA cubes use this reach, including large split children.</p>
     */
    private static double cubeAttackRange(final int size) {
        final double halfWidth = 0.5 * CubeSpawnSafety.HITBOX_PER_SIZE * (Math.max(0, size) + 1);
        final double baselineHalfWidth = CubeSpawnSafety.HITBOX_PER_SIZE; // Size 1: 0.51 * (1 + 1) / 2
        return SLIME_ATTACK_RANGE + Math.max(0.0, halfWidth - baselineHalfWidth);
    }

    /**
     * Causes that count as an environmental (non-combat) death: a Mega Blob /
     * Mega Magma king or chain child dying this way must never split (the
     * 2026-12-20 15:14 cascade was driven by SUFFOCATION and CRAMMING deaths).
     * Combat kills (ENTITY_ATTACK, PROJECTILE, ...) and unknown causes keep the
     * normal 7-stage split.
     */
    private static boolean isEnvironmentalDeathCause(final EntityDamageEvent.DamageCause cause) {
        if (cause == null) {
            return false;
        }
        switch (cause) {
            case SUFFOCATION:
            case DROWNING:
            case FALL:
            case VOID:
            case CRAMMING:
            case STARVATION:
            case FIRE_TICK:
            case FIRE:
            case LAVA:
            case HOT_FLOOR:
            case CAMPFIRE:
            case MELTING:
            case FREEZE:
            case DRYOUT:
            case CONTACT:
            case FLY_INTO_WALL:
            case FALLING_BLOCK:
            case WORLD_BORDER:
            case SUICIDE:
            case KILL:
                return true;
            default:
                return false;
        }
    }

    /** Size the cube is actually spawned at: small growing blobs start at 1, else the appearance size. */
    private static int cubeSpawnSize(final ZombieKind kind) {
        if (CubeSplitRules.grows(kind)) {
            return CubeSplitRules.INITIAL_GROWTH_SIZE;
        }
        final ZombieAppearance skin = ZombieAppearance.of(kind);
        return skin == null ? 0 : skin.slimeSize();
    }

    /**
     * 2026-12-20 16:0x: a cube footprint cell counts as free when the block has
     * no collision at all ({@link Block#isPassable()}: air, grass, flowers, ...)
     * or is only a flat decoration lying on the floor — a non-suffocating block
     * whose collision boxes are all at most
     * {@link CubeSpawnSafety#FLAT_DECORATION_MAX_HEIGHT} blocks tall (carpets,
     * pressure plates, buttons, thin snow). The AA plaza's original map has
     * light_gray_carpet ring decorations inside the Mega kings' 13×13×13
     * centre footprint; the strict passable-only check rejected the whole
     * centre (a carpet has a 1/16-block collision box, so {@code isPassable()}
     * is false) and sent the kings back to the random street spawn. Real
     * obstacles — walls, slabs, stairs, fences and every suffocating block —
     * still block the footprint exactly as before.
     */
    private static boolean cubeFootprintPassable(final Block block) {
        if (block.isPassable()) {
            return true;
        }
        if (block.isSuffocating()) {
            return false;
        }
        final org.bukkit.util.VoxelShape shape = block.getCollisionShape();
        if (shape == null) {
            return true;
        }
        for (final org.bukkit.util.BoundingBox box : shape.getBoundingBoxes()) {
            if (!CubeSpawnSafety.isFlatDecoration(box.getHeight())) {
                return false;
            }
        }
        return true;
    }

    /** The last damage cause that killed {@code dead}, or null when unknown. */
    private static EntityDamageEvent.DamageCause splitDeathCause(final LivingEntity dead) {
        final EntityDamageEvent last = dead.getLastDamageCause();
        return last == null ? null : last.getCause();
    }

    /**
     * 2026-12-20 16:0x diagnostics (read-only): explains why
     * {@link #findCubeSpace(Location, int, boolean)} rejected the arena centre,
     * one entry per upward-relocation candidate (up=0..MAX_RELOCATE_UP_BLOCKS):
     * either the missing solid floor under the centre column or the first few
     * non-passable blocks inside the edge×height×edge footprint. Only called
     * when the centre is obstructed or rejected, so the scan costs nothing on a
     * normal spawn. Never modifies the world.
     */
    private String describeCubeObstruction(final Location origin, final int size) {
        if (origin == null || host.activeWorld() == null) {
            return "no world";
        }
        final int edge = CubeSpawnSafety.edgeBlocks(size);
        final int half = CubeSpawnSafety.halfWidthBlocks(size);
        final int height = CubeSpawnSafety.heightBlocks(size);
        final int baseX = (int) Math.floor(origin.getX());
        final int baseY = (int) Math.floor(origin.getY());
        final int baseZ = (int) Math.floor(origin.getZ());
        final int lo = -half;
        final int hi = edge - 1 - half;
        final StringBuilder out = new StringBuilder();
        for (int up = 0; up <= CubeSpawnSafety.MAX_RELOCATE_UP_BLOCKS; up++) {
            final int feetY = baseY + up;
            if (out.length() > 0) {
                out.append("; ");
            }
            out.append("up=").append(up).append(' ');
            final Block below = host.activeWorld().getBlockAt(baseX, feetY - 1, baseZ);
            if (below.getType().isAir() || !below.getType().isSolid()) {
                out.append("no solid floor at (").append(baseX).append(',').append(feetY - 1).append(',')
                        .append(baseZ).append(")=").append(below.getType().name());
                continue;
            }
            int blocked = 0;
            final StringBuilder examples = new StringBuilder();
            for (int dy = 0; dy < height; dy++) {
                for (int dz = lo; dz <= hi; dz++) {
                    for (int dx = lo; dx <= hi; dx++) {
                        final Block block = host.activeWorld().getBlockAt(baseX + dx, feetY + dy, baseZ + dz);
                        if (!cubeFootprintPassable(block)) {
                            blocked++;
                            if (blocked <= 3) {
                                if (examples.length() > 0) {
                                    examples.append(", ");
                                }
                                examples.append('(').append(baseX + dx).append(',').append(feetY + dy)
                                        .append(',').append(baseZ + dz).append(")=")
                                        .append(block.getType().name());
                            }
                        }
                    }
                }
            }
            if (blocked == 0) {
                out.append("footprint passable");
            } else {
                out.append(blocked).append(" blocked cell(s): ").append(examples);
            }
        }
        return out.toString();
    }

    /**
     * Whether there is a solid ceiling within
     * {@link CubeSpawnSafety#CEILING_SCAN_BLOCKS} blocks above {@code topY}:
     * an interior spawn must be under a roof, not under the open sky (the roof
     * itself and any outdoor column are open-sky from a spawn footprint).
     */
    private boolean hasCeilingAbove(final int centerX, final int topY, final int centerZ) {
        if (host.activeWorld() == null) {
            return false;
        }
        final boolean[] solid = new boolean[CubeSpawnSafety.CEILING_SCAN_BLOCKS];
        for (int i = 0; i < solid.length; i++) {
            final Block block = host.activeWorld().getBlockAt(centerX, topY + i, centerZ);
            solid[i] = !block.getType().isAir() && block.getType().isSolid();
        }
        return CubeSpawnSafety.hasCeiling(solid);
    }

    /**
     * Restores the player-facing part of slime/Magma Cube collision that the
     * team rule intentionally removes. Cube-vs-cube collision is native and
     * Cube-vs-Giant is intentionally absent; neither is handled here. Every
     * tick, each living participant overlapping any tracked cube receives a
     * capped horizontal velocity nudge away from it (see
     * {@link SlimePlayerPushRules}). Y velocity is never changed, no teleport
     * or block bypass is used, and existing horizontal velocity (including
     * hit knockback and player input) is kept except for raising its outward
     * component to the small requested speed.
     */
    private void pushPlayersAwayFromCubes() {
        if (host.session() == null || host.cleaningUp() || host.session().getPhase() != GamePhase.RUNNING
                || host.zombies().isEmpty()) {
            return;
        }
        final List<LivingEntity> cubes = new ArrayList<>();
        for (final TrackedZombie tracked : host.zombies().values()) {
            final LivingEntity entity = tracked.entity();
            if (CubeMobCompat.isCube(entity)
                    && CubeGroundRules.isCubeKind(tracked.kind())
                    && entity.isValid() && !entity.isDead()) {
                cubes.add(entity);
            }
        }
        if (cubes.isEmpty()) {
            return;
        }
        for (final GamePlayer gp : host.session().getPlayers()) {
            if (gp == null || gp.isDowned()) {
                continue;
            }
            final Player player = Bukkit.getPlayer(gp.getUuid());
            if (player == null || !player.isOnline() || player.isDead()
                    || !player.isValid()) {
                continue;
            }
            final GameMode mode = player.getGameMode();
            if (mode == GameMode.SPECTATOR || mode == GameMode.CREATIVE) {
                continue;
            }
            final Vector current = player.getVelocity();
            double vx = current.getX();
            double vz = current.getZ();
            boolean changed = false;
            final BoundingBox playerBox = player.getBoundingBox();
            for (final LivingEntity cube : cubes) {
                if (!cube.isValid() || cube.isDead() || cube.getWorld() != player.getWorld()) {
                    continue;
                }
                final SlimePlayerPushRules.Push push = SlimePlayerPushRules.outwardPush(
                        toPushBox(cube.getBoundingBox()), toPushBox(playerBox));
                if (!push.active()) {
                    continue;
                }
                final double[] next = SlimePlayerPushRules.applyPush(vx, vz, push);
                if (next[0] != vx || next[1] != vz) {
                    vx = next[0];
                    vz = next[1];
                    changed = true;
                }
            }
            if (changed) {
                player.setVelocity(new Vector(vx, current.getY(), vz));
            }
        }
    }

    /** Block-column key (block X/Y/Z) used to keep one split's children apart. */
    private static String splitColumnKey(final Location location) {
        return (int) Math.floor(location.getX()) + ":" + (int) Math.floor(location.getY())
                + ":" + (int) Math.floor(location.getZ());
    }

    /**
     * Task-37 ordinary small-blob growth: a Slime Blob grows NBT Size
     * 0→1→…→8 (150 HP full) and a Magma Blob 0→1→…→9 (250 HP full, defense
     * 3→30), one size per stage within ~25 s via
     * {@link CubeSplitRules#growthDelayMillis(ZombieKind, int)}. Each stage
     * updates size/hitbox, MAX_HEALTH + current health, ATTACK_DAMAGE,
     * MOVEMENT_SPEED and ARMOR (defense) together; melee knockback is derived
     * from the current size in tickSlimeWalking. Mega chain children and the
     * fixed Molten-summoned Magma Cube are flagged and never grow here. Called
     * from maintainZombies when the scheduled time has come.
     */
    public void growCube(final TrackedZombie tracked, final LivingEntity entity, final long now) {
        final UUID id = entity.getUniqueId();
        if (!CubeMobCompat.isCube(entity)) {
            cubeNextGrowAt.remove(id);
            return;
        }
        final ZombieKind kind = tracked.kind();
        if (!CubeSplitRules.grows(kind) || megaChainCubes.contains(id) || fixedMagmaCubes.contains(id)) {
            // Chain children and fixed Magma Cubes never follow growth curves.
            cubeNextGrowAt.remove(id);
            cubeGrowAttempts.remove(id);
            return;
        }
        final int currentSize = CubeSplitRules.nbtSize(CubeMobCompat.getApiSize(entity));
        final int next = CubeSplitRules.nextGrowthSize(kind, currentSize);
        if (next < 0) {
            cubeNextGrowAt.remove(id);
            cubeGrowAttempts.remove(id);
            return;
        }
        // 2026-12-22 user rule: the official server has no custom suffocation
        // check, so growth is never delayed/blocked by a footprint scan. The
        // cube simply grows at its current position; the old findCubeSpace +
        // retry-budget path made blobs stop before their maximum size.
        final double healthBefore = entity.getHealth();
        final AttributeInstance oldMaxHealth = entity.getAttribute(Attribute.MAX_HEALTH);
        final double oldMaxHealthValue = oldMaxHealth != null
                ? oldMaxHealth.getBaseValue() : healthBefore;
        cubeGrowAttempts.remove(id);
        // setSize resets vanilla size-derived stats; apply our overrides after it.
        CubeMobCompat.setApiSize(entity, CubeSplitRules.apiSize(next));
        final double maxHp = CubeSplitRules.growthHealth(kind, next);
        final AttributeInstance maxHealth = entity.getAttribute(Attribute.MAX_HEALTH);
        if (maxHealth != null) {
            maxHealth.setBaseValue(maxHp);
        }
        // 2026-12-22: do NOT refill the cube. Keep missing HP and only add the
        // HP gained by this growth step (e.g. 50/100 -> 90/140 for +40 max).
        entity.setHealth(CubeSplitRules.healthAfterGrowth(
                healthBefore, oldMaxHealthValue, maxHp));
        final AttributeInstance attack = entity.getAttribute(Attribute.ATTACK_DAMAGE);
        if (attack != null) {
            attack.setBaseValue(CubeSplitRules.growthAttackDamage(kind, next));
        }
        final AttributeInstance movementSpeed = entity.getAttribute(Attribute.MOVEMENT_SPEED);
        if (movementSpeed != null) {
            movementSpeed.setBaseValue(CubeSplitRules.growthSpeed(kind, next));
        }
        // Task-37 defense: Slime 0 at every stage; Magma 3 + 3×Size -> 30 at
        // Size 9. Ordinary ARMOR path (GameManager.applySessionArmorRules)
        // reads this attribute and applies flat-1.8 reduction (max 80%).
        final AttributeInstance armor = entity.getAttribute(Attribute.ARMOR);
        if (armor != null) {
            armor.setBaseValue(CubeSplitRules.growthDefensePoints(kind, next));
        }
        if (CubeSplitRules.nextGrowthSize(kind, next) >= 0) {
            cubeNextGrowAt.put(id, now + CubeSplitRules.growthDelayMillis(kind, next));
        } else {
            cubeNextGrowAt.remove(id);
            cubeGrowAttempts.remove(id);
        }
        host.playWorldSound(entity.getLocation(), kind == ZombieKind.MAGMA_BLOB
                        ? Sound.ENTITY_MAGMA_CUBE_SQUISH : Sound.ENTITY_SLIME_SQUISH,
                0.4f, 0.75f + next * 0.12f);
    }

    /** Rainbow Zombie volley parameters (unchanged: 5.0 s, 3 bolts, 4 ticks, 3.0 dmg, 2°, 12 blocks). */



























    /**
     * Manual melee driver for every cube-mob zombie (Slime + MagmaCube kinds).
     *
     * <p><b>2026-12-22 user ("完全重写史莱姆和岩浆怪走路系统 应当类似僵尸 在xy移动
     * 不可跳跃 可上一格台阶"):</b> walking is no longer implemented here. Every
     * cube spawns with the ordinary ground {@code MoveControl} +
     * {@code PathNavigation} (see {@link CubeGroundMovement}) and is driven by
     * the same 500 ms {@code getPathfinder().moveTo(...)} lane as the other
     * zombies() in {@link #maintainZombies}; no hop velocity and no positive Y
     * impulse is ever applied. This 1-tick pass keeps only the original cube
     * melee: nearest reachable participant, per-kind reach (hitbox-widened for
     * grown blobs, see {@link #cubeAttackRange(int)}), one hit per second,
     * line-of-sight and the damage / flat-knockback tables.</p>
     *
     * <p>Mega Blob is stationary (task-51) but keeps its in-range manual melee;
     * it is the only cube whose body yaw is written here (facing its target),
     * because it never receives a PathNavigation path.</p>
     */
    public void tickSlimeWalking() {
        if (host.session() == null || host.cleaningUp() || host.session().getPhase() != GamePhase.RUNNING
                || host.zombies().isEmpty()) {
            return;
        }
        final long now = System.currentTimeMillis();
        final boolean aa = host.session().isAlienArcadium();
        for (final TrackedZombie tracked : new ArrayList<>(host.zombies().values())) {
            if (host.session() == null || host.session().getPhase() != GamePhase.RUNNING) {
                return;
            }
            final LivingEntity entity = tracked.entity();
            if (!CubeMobCompat.isCube(entity) || entity.isDead() || !entity.isValid()) {
                continue;
            }
            final LivingEntity cube = entity;
            final ZombieKind kind = tracked.kind();
            if (!ZombieManager.isCubeKind(kind)) {
                continue;
            }
            final boolean stationary = ZombieRoundStats.isStationaryKind(kind);
            final boolean chainCube = megaChainCubes.contains(cube.getUniqueId());
            final boolean fixedMagmaCube = fixedMagmaCubes.contains(cube.getUniqueId());
            final Player target = nearestSlimeTarget(cube);
            if (target == null) {
                continue;
            }
            final Location from = cube.getLocation();
            final Vector delta = target.getLocation().toVector().subtract(from.toVector());
            if (stationary) {
                // Mega Blob never gets a path; keep it facing its target.
                cube.setRotation((float) Math.toDegrees(Math.atan2(-delta.getX(), delta.getZ())), 0.0f);
            }
            // Task-37: grown Slime Blobs also use the hitbox-widened reach so a
            // Size 8 body (half-width 2.295) can still land its manual melee;
            // Mega Blob / chain Slime children keep the old reach/SIZE rules.
            final boolean magma = cube instanceof org.bukkit.entity.MagmaCube;
            final boolean growingSlime = !magma && !stationary && !chainCube
                    && kind == ZombieKind.BLOB;
            final int cubeSize = CubeSplitRules.nbtSize(CubeMobCompat.getApiSize(cube));
            final double attackRange = (aa || magma || growingSlime)
                    ? cubeAttackRange(cubeSize) : SLIME_ATTACK_RANGE;
            if (delta.lengthSquared() > attackRange * attackRange) {
                continue;
            }
            final GamePlayer gp = host.session().getPlayer(target.getUniqueId());
            if (gp == null || gp.isDowned() || target.isDead() || !target.isOnline()
                    || target.getGameMode() == GameMode.SPECTATOR || target.getGameMode() == GameMode.CREATIVE
                    || !cube.hasLineOfSight(target)) {
                continue;
            }
            final long next = slimeNextAttackAt.getOrDefault(cube.getUniqueId(), 0L);
            if (now < next) {
                continue;
            }
            slimeNextAttackAt.put(cube.getUniqueId(), now + SLIME_ATTACK_COOLDOWN_MILLIS);
            final boolean splitOrBoss = chainCube || kind == ZombieKind.MEGA_MAGMA || stationary;
            final double knockback = fixedMagmaCube ? CubeSplitRules.MAGMA_CUBE_KNOCKBACK
                    : splitOrBoss ? 0 : CubeSplitRules.growthKnockback(kind, cubeSize);
            if (aa) {
                // Same difficulty scaling and attribution as mob_attack, but
                // distinguish our 1 s swing from vanilla per-tick contact.
                final DamageSource source = DamageSource.builder(DamageType.MOB_ATTACK_NO_AGGRO)
                        .withDirectEntity(cube).withCausingEntity(cube).build();
                target.damage(AaDamageRules.cube(kind, host.session().getRound(),
                        cubeSize, chainCube, fixedMagmaCube), source);
            } else {
                final double damage = fixedMagmaCube ? CubeSplitRules.MAGMA_CUBE_MELEE_DAMAGE
                        : splitOrBoss ? CubeSplitRules.meleeAttackDamage(kind)
                        : CubeSplitRules.growthAttackDamage(kind, cubeSize);
                target.damage(damage, cube);
            }
            if (host.session() == null || host.session().getPhase() != GamePhase.RUNNING) {
                return;
            }
            if (knockback > 0.0
                    && target.isOnline() && !target.isDead()
                    && target.getGameMode() != GameMode.SPECTATOR && target.getGameMode() != GameMode.CREATIVE
                    && target.getWorld() == cube.getWorld()) {
                applyCubeKnockback(cube, target, knockback);
            }
        }
        slimeNextAttackAt.keySet().removeIf(id -> !host.zombies().containsKey(id));
        // Team rule PUSH_OTHER_TEAMS (MC-87984: only same-team collisions)
        // removed the cubes' native collision with players. Apply the bounded
        // outward impulse after the manual melee/knockback above so a newly
        // applied hit knockback is preserved rather than overwritten.
        pushPlayersAwayFromCubes();
    }

    /**
     * Returns a safe {@link Location} (feet position) for a cube of {@code size},
     * starting at {@code origin} and searching up to
     * {@link CubeSpawnSafety#MAX_RELOCATE_UP_BLOCKS} blocks upward for a column
     * whose {@code edge × height × edge} cube footprint is passable and whose
     * feet block has a solid floor. Returns null when no column fits.
     */
    private Location findCubeSpace(final Location origin, final int size) {
        return findCubeSpace(origin, size, false);
    }

    /**
     * Space search with the 2026-12-20 11:0x roof fix:
     *
     * <ul>
     *   <li>{@code requireInterior == true} (every window / park-entrance
     *       spawn): only the interior band ({@link CubeSpawnSafety#withinInteriorBand}:
     *       at most 2 blocks up from the spawn point's floor) is considered, and
     *       the column must have a solid ceiling within
     *       {@link CubeSpawnSafety#CEILING_SCAN_BLOCKS} blocks above the
     *       footprint's top. That prevents a blocked window from climbing
     *       through the roof.</li>
     *   <li>{@code requireInterior == false} (only the 12-block Mega kings on
     *       the open street points): no ceiling requirement, but the upward
     *       relocation is still capped at {@code MAX_RELOCATE_UP_BLOCKS}.</li>
     * </ul>
     */
    private Location findCubeSpace(final Location origin, final int size, final boolean requireInterior) {
        if (origin == null || host.activeWorld() == null) {
            return null;
        }
        final int edge = CubeSpawnSafety.edgeBlocks(size);
        final int half = CubeSpawnSafety.halfWidthBlocks(size);
        final int height = CubeSpawnSafety.heightBlocks(size);
        final int baseX = (int) Math.floor(origin.getX());
        final int baseY = (int) Math.floor(origin.getY());
        final int baseZ = (int) Math.floor(origin.getZ());
        for (int up = 0; up <= CubeSpawnSafety.MAX_RELOCATE_UP_BLOCKS; up++) {
            final int feetY = baseY + up;
            if (requireInterior && !CubeSpawnSafety.withinInteriorBand(baseY, feetY)) {
                break;
            }
            if (cubeColumnClear(baseX, feetY, baseZ, edge, half, height)
                    && (!requireInterior || hasCeilingAbove(baseX, feetY + height, baseZ))) {
                return new Location(host.activeWorld(), baseX + 0.5, feetY, baseZ + 0.5,
                        origin.getYaw(), origin.getPitch());
            }
        }
        return null;
    }

    /**
     * Molten Zombie death split (G-02; task-37 authority): spawn 3 small fixed
     * Magma Cubes. There is no separate {@code magma_cube} kind, so they use
     * {@link ZombieKind#MAGMA_BLOB} at fixed NBT Size 2 [remake] and are
     * flagged in {@link #fixedMagmaCubes}: 60 HP, defense 6, fast movement
     * (0.42), manual melee 2/3 and flat hit knockback 0.45 [remake], never
     * growing and never splitting. They are NOT ordinary growth blobs and NOT
     * Mega chain children. Scattered 0.4-0.8 blocks around the death spot;
     * each successful child is tracked with the session() PDC and added to
     * remaining zombies() FIRST (rolled back if the counter refuses), so a Molten
     * dying as the last zombie keeps the round alive until all 3 are killed.
     */
    public void spawnMoltenSplit(final ZombieKind kind, final LivingEntity dead) {
        if (kind != ZombieKind.MOLTEN_ZOMBIE || dead == null || host.session() == null
                || host.session().getPhase() != GamePhase.RUNNING) {
            return;
        }
        final Location base = dead.getLocation().clone();
        if (base.getWorld() == null) {
            return;
        }
        final int size = SpecialMobRules.MOLTEN_SPLIT_SIZE;
        final double childHealth = CubeSplitRules.MAGMA_CUBE_HEALTH;
        final double childAttack = CubeSplitRules.MAGMA_CUBE_MELEE_DAMAGE;
        final ThreadLocalRandom random = ThreadLocalRandom.current();
        int spawned = 0;
        for (int i = 0; i < SpecialMobRules.MOLTEN_SPLIT_COUNT; i++) {
            final double angle = SpecialMobRules.moltenSplitAngleRadians(i) + random.nextDouble() * 0.6;
            final double radius = SpecialMobRules.moltenSplitOffset(random.nextDouble());
            final Location raw = base.clone().add(Math.cos(angle) * radius, 0.0, Math.sin(angle) * radius);
            // Best-effort: relocate to a column that fits the child's Size 2 body
            // instead of spawning it inside a wall/window frame.
            final Location safe = findCubeSpace(raw, size);
            final LivingEntity child = host.spawnZombieAt(ZombieKind.MAGMA_BLOB,
                    safe != null ? safe : raw, size, childHealth, childAttack);
            if (child == null) {
                continue;
            }
            // Count the child FIRST; undo everything if the counter refuses.
            if (!host.session().addRemainingZombies(1)) {
                host.zombies().remove(child.getUniqueId());
                host.removeChaglugluCarrier(child.getUniqueId());
                cubeNextGrowAt.remove(child.getUniqueId());
                cubeGrowAttempts.remove(child.getUniqueId());
                host.clearRainbowVolleyState(child.getUniqueId());
                if (child.isValid()) {
                    child.remove();
                }
                continue;
            }
            final UUID childId = child.getUniqueId();
            fixedMagmaCubes.add(childId);
            cubeNextGrowAt.remove(childId);
            cubeGrowAttempts.remove(childId);
            // Fixed Magma Cube stats (task-37): 60 HP / defense 6 / fast 0.42.
            final AttributeInstance childSpeed = child.getAttribute(Attribute.MOVEMENT_SPEED);
            if (childSpeed != null) {
                childSpeed.setBaseValue(CubeSplitRules.MAGMA_CUBE_SPEED);
            }
            final AttributeInstance childArmor = child.getAttribute(Attribute.ARMOR);
            if (childArmor != null) {
                childArmor.setBaseValue(CubeSplitRules.MAGMA_CUBE_DEFENSE);
            }
            child.setVelocity(new Vector(Math.cos(angle) * 0.16, 0.20, Math.sin(angle) * 0.16));
            spawned++;
        }
        if (spawned > 0) {
            host.playWorldSound(base, Sound.ENTITY_MAGMA_CUBE_SQUISH,
                    0.55f, 0.9f + random.nextFloat() * 0.25f);
            host.plugin().getLogger().fine("[molten] Molten Zombie split into " + spawned + "/"
                    + SpecialMobRules.MOLTEN_SPLIT_COUNT + " fixed Magma Cube (MAGMA_BLOB kind) at Size "
                    + size + " (60 HP, defense 6)");
        }
    }

    /**
     * Finds a street spawn column that fits a cube of {@code kind}'s spawn size.
     *
     * <p>2026-12-20 11:1x user feedback: "golem，slime 这些的只会刷街道" — cube
     * mobs are street spawns and never come out of a window. The preferred
     * location is already one of the three street points; the other street
     * points are tried next. Nothing is ever lifted upward (that is how slimes
     * ended up on the roof), and inside window points are never used.</p>
     */
    public Location pickCubeSpawnLocation(final ZombieKind kind, final Location preferred,
                                           final List<SpawnPointDefinition> points, final int index) {
        final int size = cubeSpawnSize(kind);
        if (size <= 0) {
            return preferred;
        }
        // Street spawn: open air, so no interior/ceiling requirement.
        Location safe = findCubeSpace(preferred, size, false);
        if (safe != null) {
            return safe;
        }
        // Try every other configured street point (a 12-block king needs one of
        // the open plaza points; small blobs usually fit the first one already).
        for (int attempt = 0; attempt < 8 && !host.activeMap().giantSpawnPoints().isEmpty(); attempt++) {
            final Location street = host.pickStreetSpawnLocation();
            if (street == null) {
                continue;
            }
            safe = findCubeSpace(street, size, false);
            if (safe != null) {
                return safe;
            }
        }
        // Nothing validated: stay at the preferred street point's own floor (never
        // lift) and let the growth/suffocation guards deal with a cramped column.
        host.plugin().getLogger().fine("[cube] no street column for " + kind.id()
                + " near " + preferred + "; spawning at the street point floor");
        return new Location(host.activeWorld(), preferred.getX(), preferred.getY(), preferred.getZ(),
                preferred.getYaw(), preferred.getPitch());
    }

    /**
     * Mega Blob / Mega Magma 7-stage death split (user live data 2026-12-19
     * 18:2x, {@code docs/AA_MegaBlob分裂7阶段.md}): NBT Size
     * 23 → 15 → 11 → 7 → 3 → 1 → 0, HP 900 / 324 / 144 / 64 / 16 / 4 / 1,
     * 2–4 children per death, Size 0 is terminal (no further split).
     *
     * <p>Children are spawned as the family kind ({@code BLOB} for Mega Blob,
     * {@code MAGMA_BLOB} for Mega Magma) and flagged in {@link #megaChainCubes}
     * so they continue the chain instead of taking the small-blob growth path.
     * Every child is PDC-tagged by {@link #spawnZombieAt}, tracked, added to
     * {@code remainingZombies} in the same tick (so the round cannot clear
     * early) and removed by {@link #clearZombies()} on cleanup. Mega Magma
     * stages also get the documented {@code (Size+1)×3} armour.</p>
     *
     * <p>Small {@code blob}/{@code magma_blob} and this chain are decoupled: a
     * king's children are flagged and never grow; an ordinary blob grows from
     * Size 0 to its cap (Slime 8 / Magma 9, task-37) and never splits. Paper's
     * own delayed split ({@code SlimeSplitEvent}) is still cancelled for every
     * tagged cube.</p>
    *
    * <p>2026-12-20 15:14 cascade fix: a split child is only spawned at a column
    * validated by {@link #findCubeSpace(Location, int)} — first the preferred
    * ring spot around the dead cube, then {@link #SPLIT_CHILD_SEARCH_RADII}
    * around {@code base} (8 directions). No validated column means the child is
    * skipped completely (no spawn, no {@code remainingZombies} increment, no
    * {@link #megaChainCubes} flag). Kings and chain children that die from an
    * environmental cause (suffocation, cramming, fall, void, fire, ...) never
    * split again; only combat kills continue the 7-stage chain. The children's
    * spawn velocity is horizontal only (Y = 0).</p>
     */
    public void splitCubeOnDeath(final ZombieKind kind, final LivingEntity dead) {
        if (dead == null) {
            return;
        }
        final UUID deadId = dead.getUniqueId();
        final boolean chainChild = megaChainCubes.remove(deadId);
        // Lineage bookkeeping (2026-12-21 22:2x): for a chain child this is the
        // Mega king's UUID; for the king itself it is null and the king becomes
        // the lineage root. Removed here because this cube is dead either way.
        final UUID previousLineageRoot = chainLineageRoot.remove(deadId);
        if (host.session() == null || host.session().getPhase() != GamePhase.RUNNING) {
            return;
        }
        if (!chainChild && !CubeSplitRules.splitsOnDeath(kind)) {
            return; // only the kings + their flagged chain children split
        }
        // 2026-12-20 15:14 incident (17,913 suffocation + 1,506 cramming deaths):
        // a king or chain child that died from the environment must not split
        // again, or every suffocating child spawns 2–4 more children inside the
        // same wall. The chain flag was already removed above. Combat kills
        // (player weapons, Iron Golem melee, projectiles, ...) keep the chain.
        final EntityDamageEvent.DamageCause deathCause = splitDeathCause(dead);
        if (isEnvironmentalDeathCause(deathCause)) {
            host.plugin().getLogger().fine("[cube] " + kind.id() + " at " + dead.getLocation()
                    + " died from " + deathCause + " (environmental); split skipped");
            return;
        }
        if (!CubeMobCompat.isCube(dead)) {
            return; // covers both Slime and MagmaCube on every supported version
        }
        // The cube getSize() is internal (1..127), i.e. NBT Size + 1 (on
        // 26.1.x Slime#getSize, on 26.2+ AbstractCubeMob#getSize; the compat
        // bridge hides that). Every CubeSplitRules table uses the NBT Size. In
        // particular an NBT Size-0 cube reads back as 1: without this conversion
        // nextSplitSize(1) returned 0 and re-created API-size-1 children forever.
        final int parentSize = CubeSplitRules.nbtSize(CubeMobCompat.getApiSize(dead));
        if (parentSize <= CubeSplitRules.TERMINAL_SIZE) {
            return;
        }
        final int childSize = CubeSplitRules.nextSplitSize(parentSize);
        if (childSize < 0) {
            return; // terminal stage (Size 0), or a size that is not on the chain
        }
        // 2026-12-21 22:2x user: "岩浆怪 史莱姆分裂仍未修复 ... 还在有丝分裂".
        // First the hard lineage budget: every cube ever born from this king
        // (all generations) is counted; once MAX_CHAIN_DESCENDANTS is reached
        // the dying cube simply dies — no child, no remainingZombies change, so
        // the round still clears. This is what actually ends the multiplication
        // (the live-only cap below could never bound the total kills).
        final UUID lineageRoot = previousLineageRoot != null ? previousLineageRoot : deadId;
        final int alreadyBorn = chainLineageSpawned.getOrDefault(lineageRoot, 0);
        final int remainingBudget = CubeSplitRules.MAX_CHAIN_DESCENDANTS - alreadyBorn;
        if (remainingBudget <= 0) {
            host.plugin().getLogger().fine("[cube] " + kind.id() + " at " + dead.getLocation()
                    + " split skipped: lineage budget "
                    + CubeSplitRules.MAX_CHAIN_DESCENDANTS + " exhausted");
            return;
        }
        // Live-population cap [remake]: once this many chain cubes (king +
        // flagged children) are alive, the remaining splits of this death are
        // skipped and the dying cube just dies normally.
        if (liveChainCubes() >= CubeSplitRules.MAX_LIVE_CHAIN_CUBES) {
            host.plugin().getLogger().fine("[cube] " + kind.id() + " at " + dead.getLocation()
                    + " split skipped: live chain cube cap "
                    + CubeSplitRules.MAX_LIVE_CHAIN_CUBES + " reached");
            return;
        }
        final boolean magmaFamily = kind == ZombieKind.MEGA_MAGMA || kind == ZombieKind.MAGMA_BLOB;
        final ZombieKind childKind = magmaFamily ? ZombieKind.MAGMA_BLOB : ZombieKind.BLOB;
        final ThreadLocalRandom random = ThreadLocalRandom.current();
        // 2026-12-21 22:2x: fixed 2 children per death (was the vanilla 2–4
        // roll), trimmed by the remaining lineage budget.
        final int count = Math.min(CubeSplitRules.CHILDREN_PER_SPLIT, remainingBudget);
        final Location base = dead.getLocation().clone();
        final double childHealth = CubeSplitRules.splitHealth(childSize);
        final AttributeInstance parentAttackAttr = dead.getAttribute(Attribute.ATTACK_DAMAGE);
        final double parentAttack = parentAttackAttr != null ? parentAttackAttr.getValue() : kind.attackDamage();
        // attackOverride must be > 0 to be applied, so a terminal size-0 child
        // gets a negligible 0.01 instead of falling back to the full kind value.
        final double childAttack = Math.max(0.01,
                CubeSplitRules.scaledAttackDamage(parentAttack, parentSize, childSize));
        int spawned = 0;
        int skipped = 0;
        final Set<String> usedSplitColumns = new HashSet<>();
        for (int i = 0; i < count; i++) {
            final double angle = Math.PI * 2.0 * i / count + random.nextDouble() * 0.6;
            final double radius = 0.3 + random.nextDouble() * 0.6;
            final Location childLocation = base.clone().add(Math.cos(angle) * radius, 0.0, Math.sin(angle) * radius);
            // 2026-12-20 15:14 incident: NEVER spawn at an unvalidated location.
            // The preferred ring spot is used when findCubeSpace accepts it;
            // otherwise the search fans out around `base`. No column at all ->
            // skip the child completely: no spawn, no remaining-zombie count and
            // no chain flag, so it can never suffocate and split again.
            final Location safeChild = findSplitChildSpace(base, childLocation, childSize, usedSplitColumns);
            if (safeChild == null) {
                skipped++;
                continue;
            }
            final LivingEntity child = host.spawnZombieAt(childKind, safeChild, childSize, childHealth, childAttack);
            if (child == null) {
                continue;
            }
            if (liveChainCubes() > CubeSplitRules.MAX_LIVE_CHAIN_CUBES) {
                // Another split in the same tick filled the cap: drop this one.
                host.zombies().remove(child.getUniqueId());
                if (child.isValid()) {
                    child.remove();
                }
                continue;
            }
            // Flag the chain child and make sure it never takes the growth path.
            megaChainCubes.add(child.getUniqueId());
            chainLineageRoot.put(child.getUniqueId(), lineageRoot);
            cubeNextGrowAt.remove(child.getUniqueId());
            cubeGrowAttempts.remove(child.getUniqueId());
            if (magmaFamily) {
                // G-07: same as the king -- vanilla ARMOR stays 0; the custom
                // (Size+1)×3 armour reduction is applied by
                // GameManager.applySessionArmorRules.
                final AttributeInstance armor = child.getAttribute(Attribute.ARMOR);
                if (armor != null) {
                    armor.setBaseValue(0.0);
                }
            }
            // Count the child FIRST: spawnZombieAt already put it in `zombies()`,
            // so an uncounted tracked child would be a leak. If the counter
            // refuses, undo the spawn.
            if (!host.session().addRemainingZombies(1)) {
                host.zombies().remove(child.getUniqueId());
                host.removeChaglugluCarrier(child.getUniqueId());
                megaChainCubes.remove(child.getUniqueId());
                chainLineageRoot.remove(child.getUniqueId());
                if (child.isValid()) {
                    child.remove();
                }
                continue;
            }
            // The child is accepted and counted in remainingZombies -> it uses
            // one unit of the lineage budget.
            chainLineageSpawned.merge(lineageRoot, 1, Integer::sum);
            // Vanilla-like pop, horizontal only: the old +0.22 upward kick pushed
            // children into ceilings/walls (suffocation). Keep the small outward
            // nudge along the ground.
            child.setVelocity(new Vector(Math.cos(angle) * 0.18, 0.0, Math.sin(angle) * 0.18));
            spawned++;
        }
        if (skipped > 0) {
            host.plugin().getLogger().fine("[cube] split of " + kind.id() + " at " + base + " (child size "
                    + childSize + "): spawned " + spawned + ", skipped " + skipped + " of " + count
                    + " child(ren) — no validated column");
        }
        if (spawned > 0) {
            host.playWorldSound(base, magmaFamily
                            ? Sound.ENTITY_MAGMA_CUBE_SQUISH_SMALL : Sound.ENTITY_SLIME_SQUISH_SMALL,
                    0.55f, 0.9f + random.nextFloat() * 0.25f);
        }
        if (spawned > 0 || skipped > 0) {
            host.plugin().getLogger().fine("[cube] split " + kind.id() + " size " + parentSize + " -> "
                    + childSize + ": spawned=" + spawned + " skipped=" + skipped
                    + " live=" + liveChainCubes() + " lineageBorn="
                    + chainLineageSpawned.getOrDefault(lineageRoot, 0));
        }
    }

    /** True when the {@code edge × height × edge} footprint is free and the block below is solid. */
    private boolean cubeColumnClear(final int centerX, final int feetY, final int centerZ,
                                    final int edge, final int half, final int height) {
        if (host.activeWorld() == null) {
            return false;
        }
        final Block below = host.activeWorld().getBlockAt(centerX, feetY - 1, centerZ);
        if (below.getType().isAir() || !below.getType().isSolid()) {
            return false;
        }
        final int lo = -half;
        final int hi = edge - 1 - half;
        final boolean[] passable = new boolean[CubeSpawnSafety.cellCount(edge, height)];
        for (int dy = 0; dy < height; dy++) {
            for (int dz = lo; dz <= hi; dz++) {
                for (int dx = lo; dx <= hi; dx++) {
                    final Block block = host.activeWorld().getBlockAt(centerX + dx, feetY + dy, centerZ + dz);
                    passable[CubeSpawnSafety.index(dx - lo, dz - lo, dy, edge)] = cubeFootprintPassable(block);
                }
            }
        }
        return CubeSpawnSafety.hasRoom(passable, edge, height);
    }

    /**
     * Nearest live, not-downed participant the walking slime should approach.
     *
     * <p><b>2026-12-21 20:0x user ("史莱姆寻路有问题 修正它"):</b> the glide has no
     * pathfinder (vanilla AI is off) — it only slides in a straight line toward
     * this target. Picking the nearest player by raw 3D distance could lock a
     * slime onto a player on another floor or behind a wall, so it pushed into
     * the wall forever. Now a target the glide can actually reach is preferred:
     * roughly the same level (within one 1-block terrace, ±1.5 y) and in direct
     * line of sight. If no participant satisfies that, the old nearest-player
     * fallback is kept (so a slime never idles when the only player is on a
     * ledge / behind a window — the shared window-breaking still applies).</p>
     */
    private Player nearestSlimeTarget(final LivingEntity slime) {
        if (host.session() == null || slime == null) {
            return null;
        }
        Player best = null;
        double bestDistanceSq = Double.MAX_VALUE;
        Player fallback = null;
        double fallbackDistanceSq = Double.MAX_VALUE;
        for (final GamePlayer gp : host.session().getPlayers()) {
            if (gp.isDowned()) {
                continue;
            }
            final Player player = Bukkit.getPlayer(gp.getUuid());
            if (player == null || !player.isOnline() || player.isDead()
                    || (player.getGameMode() == GameMode.SPECTATOR || player.getGameMode() == GameMode.CREATIVE)
                    || player.getWorld() != slime.getWorld()) {
                continue;
            }
            final double distanceSq = player.getLocation().distanceSquared(slime.getLocation());
            if (distanceSq < fallbackDistanceSq) {
                fallbackDistanceSq = distanceSq;
                fallback = player;
            }
            final double deltaY = player.getLocation().getY() - slime.getLocation().getY();
            if (Math.abs(deltaY) > 1.5) {
                continue; // another floor / unreachable ledge for a straight-line glide
            }
            if (!slime.hasLineOfSight(player)) {
                continue; // wall / closed window in between: don't push at the wall
            }
            if (distanceSq < bestDistanceSq) {
                bestDistanceSq = distanceSq;
                best = player;
            }
        }
        return best != null ? best : fallback;
    }

    /**
     * 2026-12-20 15:2x user feedback: "巨型史莱姆没有刷在场地中心 刷错了 应当刷在这里
     * /setblock 0 72 12". The two gigantic cube kings (Mega Blob / Mega Magma, R25/
     * R56 etc.) spawn at the fixed arena-centre block (0,72,12) → feet
     * {@code (0.5, 72.0, 12.5)}. There is NO random street point and NO ±1 jitter.
     *
     * <p>The 13×13×13 footprint is still validated by
     * {@link #findCubeSpace(Location, int, boolean)} ({@code requireInterior=false}):
     * if the centre column is obstructed the search may nudge the spawn up to
     * {@link CubeSpawnSafety#MAX_RELOCATE_UP_BLOCKS} blocks upward (logged). If no
     * column at the centre fits at all, the original random street logic
     * ({@link #pickCubeSpawnLocation}) is used as a fallback and a WARNING is
     * logged.</p>
     */
    public Location pickMegaCubeSpawnLocation(final ZombieKind kind, final Location streetPreferred,
                                               final List<SpawnPointDefinition> points, final int index) {
        final Location center = new Location(host.activeWorld(), MEGA_CUBE_SPAWN_X, MEGA_CUBE_SPAWN_Y,
                MEGA_CUBE_SPAWN_Z);
        final int size = cubeSpawnSize(kind);
        if (size <= 0) {
            return center;
        }
        final Location safe = findCubeSpace(center, size, false);
        if (safe != null) {
            if (safe.getBlockY() != (int) Math.floor(MEGA_CUBE_SPAWN_Y)) {
                host.plugin().getLogger().info("[cube] arena centre (0,72,12) is obstructed for " + kind.id()
                        + " (size " + size + "): " + describeCubeObstruction(center, size)
                        + "; nudged up to y=" + safe.getBlockY());
            } else {
                host.plugin().getLogger().fine("[cube] " + kind.id() + " spawns at the arena centre (0,72,12)");
            }
            return safe;
        }
        final int edge = CubeSpawnSafety.edgeBlocks(size);
        host.plugin().getLogger().warning("[cube] arena centre (0,72,12) has no room for " + kind.id()
                + " (size " + size + ", footprint " + edge + "x" + CubeSpawnSafety.heightBlocks(size)
                + "x" + edge + "); reason: " + describeCubeObstruction(center, size)
                + "; falling back to the random street spawn");
        final Location fallback = pickCubeSpawnLocation(kind, streetPreferred, points, index);
        host.plugin().getLogger().info("[cube] " + kind.id() + " fallback spawn column: ("
                + fallback.getBlockX() + "," + fallback.getBlockY() + "," + fallback.getBlockZ() + ")");
        return fallback;
    }

    /**
     * Number of live Mega-chain cubes (the two kings plus every flagged chain
     * child) currently tracked. Used by the 2026-12-21 server-safety cap in
     * {@link #splitCubeOnDeath}.
     */
    private int liveChainCubes() {
        int count = 0;
        for (final TrackedZombie tracked : host.zombies().values()) {
            final ZombieKind kind = tracked.kind();
            if (kind == ZombieKind.MEGA_BLOB || kind == ZombieKind.MEGA_MAGMA) {
                count++;
            } else if (megaChainCubes.contains(tracked.entity() == null
                    ? null : tracked.entity().getUniqueId())) {
                count++;
            }
        }
        return count;
    }

    /**
     * M5 (16:0x): Worm Zombie death → one Earthworm, the small baby-zombie
     * variant with the Sandworm head (appearance id {@code earthworm}).
     * Spawned synchronously at the death location (also when it dies inside a
     * window), tracked with the session() PDC and counted in remainingZombies
     * like a split child, so the round cannot clear before it is killed.
     * Earthworms are ordinary tracked zombies() and do not spawn anything
     * themselves.
     */
    public void spawnWormVariant(final ZombieKind kind, final LivingEntity dead) {
        if (host.session() == null || host.session().getPhase() != GamePhase.RUNNING || dead == null) {
            return;
        }
        if (kind != ZombieKind.WORM_ZOMBIE) {
            return;
        }
        final Location base = dead.getLocation().clone();
        final LivingEntity worm = host.spawnZombieAt(ZombieKind.EARTHWORM, base, -1, -1.0, -1.0);
        if (worm == null) {
            return;
        }
        if (!host.session().addRemainingZombies(1)) {
            host.zombies().remove(worm.getUniqueId());
            host.removeChaglugluCarrier(worm.getUniqueId());
            if (worm.isValid()) {
                worm.remove();
            }
            return;
        }
        final ThreadLocalRandom random = ThreadLocalRandom.current();
        worm.setVelocity(new Vector((random.nextDouble() - 0.5) * 0.15, 0.12,
                (random.nextDouble() - 0.5) * 0.15));
    }

    /**
     * [remake] Task-37 outgoing flat hit knockback for ordinary growing blobs
     * and fixed Magma Cubes: pushes the struck player horizontally away from
     * the cube by the stage's impulse with zero vertical component (flat, no
     * launch). Strength comes from {@link CubeSplitRules#growthKnockback}
     * (Slime 0.10→0.55, Magma 0.15→0.70) or the fixed Magma Cube 0.45.
     */
    private static void applyCubeKnockback(final LivingEntity cube, final Player target,
                                           final double strength) {
        if (cube == null || target == null || strength <= 0.0) {
            return;
        }
        final Vector away = target.getLocation().toVector().subtract(cube.getLocation().toVector());
        away.setY(0.0);
        if (away.lengthSquared() < 1.0E-6) {
            return;
        }
        away.normalize().multiply(strength);
        target.setVelocity(new Vector(away.getX(), 0.0, away.getZ()));
    }

    /**
     * Validated spawn column for one split child (2026-12-20 15:14 cascade fix):
     * the preferred ring spot around the dead cube when
     * {@link #findCubeSpace(Location, int)} accepts it, otherwise eight compass
     * directions at {@link #SPLIT_CHILD_SEARCH_RADII}. Columns already handed to
     * an earlier child of the same split are skipped so the 2–4 children do not
     * all pile onto one fallback column. Returns {@code null} when nothing fits
     * — the caller then skips the child instead of spawning it in a wall.
     */
    private Location findSplitChildSpace(final Location base, final Location preferred,
                                         final int childSize, final Set<String> usedColumns) {
        final Location first = findCubeSpace(preferred, childSize);
        if (first != null && usedColumns.add(splitColumnKey(first))) {
            return first;
        }
        for (final double radius : SPLIT_CHILD_SEARCH_RADII) {
            for (int dir = 0; dir < 8; dir++) {
                final double heading = Math.PI * 2.0 * dir / 8.0;
                final Location candidate = base.clone().add(
                        Math.cos(heading) * radius, 0.0, Math.sin(heading) * radius);
                final Location safe = findCubeSpace(candidate, childSize);
                if (safe != null && usedColumns.add(splitColumnKey(safe))) {
                    return safe;
                }
            }
        }
        return null;
    }

    /**
     * Paper's own late split ({@code SlimeSplitEvent}, fired ~20 ticks after
     * death from {@code tickDeath} → {@code remove}) must NOT run for our
     * tagged cube mobs: {@link #splitCubeOnDeath(ZombieKind, LivingEntity)}
     * has already spawned this round's tracked children synchronously.
     * Letting vanilla run too would split the same death twice and its
     * children would carry no PDC (untracked by our weapons and cleanup).
     * Checked on the PDC rather than on the {@code zombies()} map (the parent is
     * already untracked at split time); this also covers a death that is
     * completed after the session() was cleaned up. Non-tagged slimes (if any)
     * are untouched.
     */
    public void handleSlimeSplit(final SlimeSplitEvent event) {
        // Route through EntityEvent#getEntity(): SlimeSplitEvent's own
        // covariant getter returns Slime on 26.1.x but AbstractCubeMob on
        // 26.2+, so its descriptor must not be referenced statically.
        final Entity entity = CubeMobCompat.slimeSplitEntity(event);
        if (entity == null) {
            return;
        }
        if (entity.getPersistentDataContainer().has(host.zombieKey(), PersistentDataType.STRING)) {
            event.setCancelled(true);
        }
    }

    private static SlimePlayerPushRules.Box toPushBox(final BoundingBox box) {
        return new SlimePlayerPushRules.Box(box.getMinX(), box.getMinY(), box.getMinZ(),
                box.getMaxX(), box.getMaxY(), box.getMaxZ());
    }
}
