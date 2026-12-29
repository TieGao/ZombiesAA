package io.github.zombiesaa.runtime.zombie;

import io.github.zombiesaa.runtime.GameManager;
import io.github.zombiesaa.runtime.RuntimeSupport.WindowRuntime;
import io.github.zombiesaa.compat.CubeMobCompat;
import io.github.zombiesaa.core.session.DifficultyRules;
import io.github.zombiesaa.core.session.GameDifficulty;
import io.github.zombiesaa.core.session.GamePhase;
import io.github.zombiesaa.core.session.GamePlayer;
import io.github.zombiesaa.core.session.GameSession;
import io.github.zombiesaa.core.session.GameplayOptions;
import io.github.zombiesaa.core.session.GameplayPreset;
import io.github.zombiesaa.map.BlockPos;
import io.github.zombiesaa.map.WindowRepairRules;
import io.github.zombiesaa.core.content.ZombieKind;
import io.github.zombiesaa.zombie.AaDamageRules;
import org.bukkit.Bukkit;
import org.bukkit.FluidCollisionMode;
import org.bukkit.GameMode;
import org.bukkit.Location;
import org.bukkit.NamespacedKey;
import org.bukkit.World;
import org.bukkit.attribute.Attribute;
import org.bukkit.attribute.AttributeInstance;
import org.bukkit.attribute.AttributeModifier;
import org.bukkit.entity.AbstractSkeleton;
import org.bukkit.entity.Chicken;
import org.bukkit.entity.Entity;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Mob;
import org.bukkit.entity.Player;
import org.bukkit.entity.PigZombie;
import org.bukkit.entity.Zombie;
import org.bukkit.event.entity.CreatureSpawnEvent;
import org.bukkit.event.entity.EntityMountEvent;
import org.bukkit.event.entity.EntityTargetEvent;
import org.bukkit.event.entity.EntityTransformEvent;
import org.bukkit.potion.PotionEffect;
import org.bukkit.potion.PotionEffectType;
import org.bukkit.util.RayTraceResult;
import org.bukkit.util.Vector;
import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import io.github.zombiesaa.zombie.ZombieManager;
import io.github.zombiesaa.zombie.CubeGroundMovement;
import io.github.zombiesaa.zombie.CubeGroundRules;
import io.github.zombiesaa.zombie.CubeSpawnSafety;
import io.github.zombiesaa.zombie.HeavyMobRules;
import io.github.zombiesaa.zombie.RangedCombatRules;
import io.github.zombiesaa.zombie.StrengthRules;
import io.github.zombiesaa.zombie.VanillaMobVariants;
import io.github.zombiesaa.zombie.ZombieAppearance;
import io.github.zombiesaa.zombie.ZombieCollisionTeams;
import io.github.zombiesaa.zombie.ZombieRoundStats;
import io.github.zombiesaa.zombie.ZombieTags;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import io.github.zombiesaa.runtime.RuntimeSupport.TrackedZombie;
import io.github.zombiesaa.runtime.zombie.ZombieOperations.WaveContext;

/**
 * Zombie AI / maintenance service (R4-03d): per-tick maintenance, navigation,
 * targeting, Heavy/Giant/Iron Golem chase + melee, and the entity event hooks
 * that used to live inside ZombieManager. The live runtime is reached through
 * the {@link ZombieManager} host (no state copies).
 */
public final class ZombieAiService implements ZombieOperations.AiOperations {

    private final GameManager host;
    private final NamespacedKey pigZombieSpeedCompensationKey;
    private final Map<UUID, Integer> lastBossBarSegments = new java.util.HashMap<>();
    private static final int BOSS_BAR_SEGMENTS = 20;
    private static final double GIANT_ATTACK_RANGE = 4.5;
    private static final long GIANT_ATTACK_COOLDOWN_MILLIS = 1_000L;
    private static final double GIANT_STOP_DISTANCE = 3.0;
    private static final double GIANT_LOS_ORIGIN_HEIGHT = 2.5;
    private static final double IRON_GOLEM_ATTACK_RANGE = 2.0;
    private static final long IRON_GOLEM_ATTACK_COOLDOWN_MILLIS = 1_500L;
    private static final double IRON_GOLEM_TARGET_MAX_Y_DELTA = 4.0;

    private void updateOverheadBossBar(final UUID id, final ZombieKind kind, final LivingEntity entity) {
        if (!shouldShowBossHealthBar(id, kind, entity)) {
            return;
        }
        final AttributeInstance maxAttr = entity.getAttribute(Attribute.MAX_HEALTH);
        final double maxHp = maxAttr != null && maxAttr.getValue() > 0.0 ? maxAttr.getValue() : 1.0;
        final double hp = Math.max(0.0, entity.getHealth());
        final int redSegments = hp <= 0.0 ? 0
                : Math.min(BOSS_BAR_SEGMENTS, Math.max(1, (int) Math.ceil((hp / maxHp) * BOSS_BAR_SEGMENTS)));
        final Integer prev = lastBossBarSegments.get(id);
        if (prev != null && prev == redSegments && entity.isCustomNameVisible()) {
            return;
        }
        lastBossBarSegments.put(id, redSegments);
        entity.customName(buildBossHealthBar(redSegments));
        entity.setCustomNameVisible(true);
    }

    private boolean shouldShowBossHealthBar(final UUID id, final ZombieKind kind, final LivingEntity entity) {
        if (kind == null || entity == null) {
            return false;
        }
        if (host.megaChainCubes().contains(id)) {
            return true;
        }
        switch (kind) {
            case GIANT, GIANT_IRON, GIANT_DIAMOND, RAINBOW_GIANT,
                    MEGA_BLOB, MEGA_MAGMA, THE_OLD_ONE, WORLD_ENDER -> {
                return true;
            }
            default -> {
            }
        }
        final String profile = ZombieTags.profileIdFromTags(entity.getScoreboardTags());
        if (profile != null) {
            final String lower = profile.toLowerCase(java.util.Locale.ROOT);
            if (lower.contains("bombie") || lower.contains("inferno") || lower.contains("broodmother")
                    || lower.contains("king") || lower.contains("herobrine") || lower.contains("wither")
                    || lower.contains("warden")) {
                return !lower.contains("lil_bombie");
            }
        }
        return false;
    }

    private static Component buildBossHealthBar(final int redCount) {
        final int clamped = Math.max(0, Math.min(BOSS_BAR_SEGMENTS, redCount));
        final int grayCount = BOSS_BAR_SEGMENTS - clamped;
        final StringBuilder red = new StringBuilder(clamped);
        for (int i = 0; i < clamped; i++) {
            red.append(':');
        }
        final StringBuilder gray = new StringBuilder(grayCount);
        for (int i = 0; i < grayCount; i++) {
            gray.append(':');
        }
        return Component.text("[", NamedTextColor.DARK_GRAY)
                .append(Component.text(red.toString(), NamedTextColor.RED))
                .append(Component.text(gray.toString(), NamedTextColor.GRAY))
                .append(Component.text("]", NamedTextColor.DARK_GRAY));
    }

    public ZombieAiService(final GameManager host) {
        if (host == null) {
            throw new NullPointerException("host");
        }
        this.host = host;
        this.pigZombieSpeedCompensationKey = new NamespacedKey(host.plugin(), "aa_pig_zombie_angry_speed_compensation");
    }

    // --------------------------------------------------------------- zombies()

    public void maintainZombies(final long now) {
        if (host.zombies().isEmpty()) {
            return;
        }
        // 2026-12-20 endgame G-01: R101 World Ender wipe countdown on the actionbar.
        host.tickWorldEnderWarning(now);
        boolean removed = false;
        final Iterator<Map.Entry<UUID, TrackedZombie>> iterator = host.zombies().entrySet().iterator();
        while (iterator.hasNext()) {
            final Map.Entry<UUID, TrackedZombie> entry = iterator.next();
            final UUID id = entry.getKey();
            final LivingEntity entity = entry.getValue().entity();
            // 2026-12-20 task-25: Chagluglu is a squid riding a hidden zombie
            // carrier (see attachChaglugluCarrier). The squid's own pathfinder
            // does nothing on land; the carrier does the walking. If the
            // carrier died or vanished without a death event, the squid must
            // not be left behind as a "lying flat" orphan: settle the pair
            // through this invalid branch (no kill credit / drops).
            final boolean chagluglu = entry.getValue().kind() == ZombieKind.CHAGLUGLU;
            final boolean carrierLost = chagluglu && !host.hasValidChaglugluCarrier(id);
            // 2026-12-19 18:31: one blob fell out of the map (y=-27) and soft-
            // locked the round at ZOMBIES_LEFT=1. Any tracked zombie below the
            // arena safe floor is recycled through the normal death accounting
            // (discardRemainingZombie, no kill credit / drops) instead of living
            // forever off-map.
            final boolean fallen = entity.isValid() && !entity.isDead()
                    && CubeSpawnSafety.isFallen(entity.getLocation().getY(),
                            CubeSpawnSafety.DEFAULT_SAFE_MIN_Y);
            if (!entity.isValid() || entity.isDead() || fallen || carrierLost) {
                host.clearUfoDropState(entity);
                ZombieFxService.releaseFloatingNameTag(entity);
                ZombieCollisionTeams.leave(entity);
                if ((fallen || carrierLost) && entity.isValid()) {
                    entity.remove();
                }
                // Drop the paired hidden carrier as well (no-op for every other
                // kind and when the death event already removed it).
                host.removeChaglugluCarrier(id);
                iterator.remove();
                host.nextWindowBreak().remove(id);
                host.burnUntil().remove(id);
                host.zombieNavNext().remove(id);
                host.giantNextAttackAt().remove(id);
                host.pigZombieBaseSpeed().remove(id);
                host.spawnWaveContext().remove(id);
                host.cubeNextGrowAt().remove(id);
                host.cubeGrowAttempts().remove(id);
                host.megaChainCubes().remove(id);
                host.fixedMagmaCubes().remove(id);
                host.chainLineageRoot().remove(id);
                host.clearRainbowVolleyState(id);
                host.clearMobRangedState(id, entry.getValue().kind());
                lastBossBarSegments.remove(id);
                if (host.session().getPhase() == GamePhase.RUNNING && host.session().discardRemainingZombie()) {
                    removed = true;
                }
                continue;
            }
            updateOverheadBossBar(id, entry.getValue().kind(), entity);
            // 2026-12-20 task-25: self-heal a separated pair. If the squid ever
            // got dismounted while its carrier is still alive it would float in
            // place again ("lying flat"), so re-seat it on the carrier's head.
            if (chagluglu && entity instanceof org.bukkit.entity.Squid squid
                    && squid.getVehicle() == null) {
                final Entity carrier = host.chaglugluCarrierEntity(id);
                if (carrier instanceof Mob carrierMob) {
                    if (carrier instanceof Zombie carrierZombie) {
                        VanillaMobVariants.stripIllegalMount(carrierZombie);
                    }
                    carrierMob.addPassenger(squid);
                }
            }
            // Belt-and-braces every maintenance pass: never let a tracked
            // zombie keep a vanilla jockey mount (e.g. a chicken spawned by a
            // legacy entity / external plugin() while it was already alive).
            if (entity instanceof Zombie trackedZombie) {
                VanillaMobVariants.stripIllegalMount(trackedZombie);
            }
            // 2026-12-23 user ruling: anger/attack and movement speed are
            // separate. Pig Zombies are always angry in every difficulty so
            // vanilla's target/melee goals run and they retaliate when shot
            // (no PigZombieAngerEvent suppression). The RIP-only half-health
            // special effect is a +0.05 BASE speed bump; the vanilla angry
            // modifier (minecraft:attacking +0.05) applies on its own.
            if (entry.getValue().kind() == ZombieKind.PIG_ZOMBIE
                    && entity instanceof PigZombie pig) {
                // Top up before the 400-tick anger timer expires so the pig
                // never loses vanilla's angry modifier (and our compensation
                // never sits alone) between 500 ms maintenance passes.
                if (pig.getAnger() < 200) {
                    pig.setAngry(true);
                }
                final boolean ripEnraged = DifficultyRules.pigZombieEnragesAtHalfHealth(
                        host.session().getDifficulty())
                        && pig.getHealth() <= pig.getMaxHealth() * 0.5;
                final AttributeInstance pigSpeed = pig.getAttribute(Attribute.MOVEMENT_SPEED);
                if (pigSpeed != null) {
                    final double base = host.pigZombieBaseSpeed().getOrDefault(
                            id, pigSpeed.getBaseValue());
                    final double targetBase = base
                            + (ripEnraged ? ZombieRoundStats.PIG_ZOMBIE_RIP_ENRAGE_BASE_SPEED_BONUS : 0.0);
                    if (Math.abs(pigSpeed.getBaseValue() - targetBase) > 1e-9) {
                        pigSpeed.setBaseValue(targetBase);
                    }
                    // 2026-12-23 user: non-RIP must NOT carry the +0.05 angry
                    // movement modifier. Anger is mandatory for attacking, so
                    // cancel vanilla's minecraft:attacking +0.05 with our own
                    // -0.05 ADD_VALUE modifier. Effective speed = CSV base in
                    // EZ/Normal and RIP above half; RIP <= 50% = CSV base + 0.05.
                    if (pigSpeed.getModifier(pigZombieSpeedCompensationKey) == null) {
                        pigSpeed.addTransientModifier(new AttributeModifier(
                                pigZombieSpeedCompensationKey,
                                -ZombieRoundStats.PIG_ZOMBIE_VANILLA_ANGRY_SPEED_MODIFIER,
                                AttributeModifier.Operation.ADD_NUMBER));
                    }
                }
            }
            // 2026-12-23 combined feedback: when a Magma Cube / Slime / Magma
            // Blob splits, moves or steps up and ends up inside a block, the
            // official server does NOT rescue or teleport it. Even if it
            // suffocates in the wall, it must stay where it is. The old
            // roof/stuck-in-block street relocation has therefore been removed;
            // spawn-time placement validation (not a mid-life teleport) and
            // the split bookkeeping above remain untouched.
            if (ZombieRoundStats.isFireImmune(entry.getValue().kind())) {
                // Task-36: Pig Zombie and ordinary Magma Blob (incl. fixed
                // Magma Cubes / chain children sharing kind MAGMA_BLOB) never
                // stay ignited. Clear any pre-existing/foreign fire ticks and
        // drop a stale burnUntil window even if a caller bypassed the
                // GameManager.applyBurn immunity override.
                host.burnUntil().remove(id);
                if (entity.getFireTicks() > 0) {
                    entity.setFireTicks(0);
                }
            } else {
                final long burnDeadline = host.burnUntil().getOrDefault(id, 0L);
                if (burnDeadline > 0L) {
                    if (now >= burnDeadline) {
                        host.burnUntil().remove(id);
                        if (entity.getFireTicks() > 0) {
                            entity.setFireTicks(0);
                        }
                    }
                } else if (entity.getFireTicks() > 0) {
                    // Legacy guard: only unconditionally clear fire when it was
                    // not applied by our Flamethrower (daylight/burning hazards).
                    entity.setFireTicks(0);
                }
            }
            // 2026-12-20 15:0x feedback + 15:1x clarification ("恶魂应当能够看向
            // 玩家"): a Ghast is a stationary, upside-down statue that DOES face
            // the nearest living player. Skip ALL window-breaking,
            // retargetToPlayer() and getPathfinder().moveTo() logic below so it
            // never moves, navigates or breaks boards; it keeps no mob target
            // (setTarget(null) at spawn). Its body yaw is turned every tick in
            // tickGhastVolleys() -> lookGhastAtPlayer() (this HUD-period loop
            // is too coarse for a smooth turn). Its only attack stays the
            // plugin()'s own triple volley (fireGhastFireball aims with an
            // eye -> target vector and never reads the entity rotation).
            if (entity instanceof org.bukkit.entity.Ghast) {
                continue;
            }
            // 2026-12-20 task-51: Blaze, Mega Blob and World Ender are
            // stationary like the Ghast above. Skip window breaking, target
            // selection, navigation and the cube walk driver; their damage
            // handling, HP/armour, growth/split hooks and the R101 wipe
            // warning (ticked at the top of maintainZombies) are unaffected.
            if (ZombieRoundStats.isStationaryKind(entry.getValue().kind())) {
                continue;
            }
            if (entity instanceof org.bukkit.entity.Squid squid
                    && (squid.getRemainingAir() < squid.getMaximumAir() || squid.hasGravity())) {
                // Chagluglu hovers on land (a squid floating at ~2m in the
                // original): keep its air full so a water mob cannot dry out
                // and die on its own, and keep gravity off so it stays afloat.
                squid.setRemainingAir(squid.getMaximumAir());
                squid.setGravity(false);
            }
            // M5: small blobs grow slowly (size 1→2→4→9, full Size 9 captured
            // 2026-12-20). Handled before the window-break cooldown so a blob
            // waiting on a board still grows.
            final Long cubeGrowAt = host.cubeNextGrowAt().get(id);
            if (cubeGrowAt != null && now >= cubeGrowAt) {
                host.growCube(entry.getValue(), entity, now);
            }
            // Task-39 UFO airdrop: clear the literal ufo_drop tag/PDC, restore
            // FALL_DAMAGE_MULTIPLIER and remove Slow Falling on landing. The
            // one-tick tickUfoDropStates() path normally wins the race; this
            // maintain pass is the 500 ms backup. Generic Slow Falling without
            // our tag is still cleared as before.
            final boolean ufoUnitLanded = entity.isOnGround()
                    || (entity.getVehicle() != null && entity.getVehicle().isOnGround());
            if (host.isUfoDropEntity(entity) && ufoUnitLanded) {
                host.clearUfoDropState(entity);
            } else if (entity.hasPotionEffect(PotionEffectType.SLOW_FALLING) && entity.isOnGround()) {
                entity.removePotionEffect(PotionEffectType.SLOW_FALLING);
            }
            // Hit-scan ranged volleys: Rainbow Zombie (3-bolt volley) and
            // Space Blaster / Mini Space Blaster (single high-damage bullet).
            // Independent of the window-break cooldown below, so they keep
            // firing while they wait on a board.
            host.maintainRangedVolley(entry.getValue(), entity, now);
            // 2026-12-22 user: Rainbow Zombie, Space Blaster / Mini Space
            // Blaster and Clown never melee-target. When one has a visible
            // participant inside its own ranged attack range, it holds its
            // ground and keeps shooting; otherwise the existing window /
            // chase lane below is allowed to move it closer. Vanilla target
            // acquisition is suppressed in handleEntityTarget and never set
            // here, so only the plugin()'s Pathfinder performs the chase.
            final ZombieKind engagementKind = entry.getValue().kind();
            final WindowRuntime rangedNearWin = host.nearestWindowTo(entity.getLocation(), 16.0);
            final boolean rangedStillInWindow = rangedNearWin != null
                    && isInOrOnWindowSill(rangedNearWin, entity.getLocation());
            if (!rangedStillInWindow
                    && entity instanceof org.bukkit.entity.Mob engagementMob
                    && RangedCombatRules.isRangedShooter(engagementKind)) {
                if (isEnhancedRipWindowAssault(host.session())) {
                    clearWindowSpeedBuff(engagementMob);
                }
                final Player shootTarget = host.nearestVolleyTarget(entity,
                        RangedCombatRules.attackRange(engagementKind));
                if (shootTarget != null) {
                    if (engagementMob.getTarget() != null) {
                        engagementMob.setTarget(null);
                    }
                    if (engagementMob.getPathfinder().hasPath()) {
                        engagementMob.getPathfinder().stopPathfinding();
                    }
                    continue;
                }
            }
            // 2026-12-20 15:5x "检查巨人 铁傀儡是否做好了索敌": the four Giant kinds
            // and the Iron Golem are street-only heavy chasers. They must never
            // break boards or walk to a window, so they skip the ENTIRE window
            // block below. Since 2026-12-23 Giants use the normal ground
            // PathNavigation again (Paper's Giant has no vanilla goals): issue
            // one ordinary path every 500 ms to the same nearest participant
            // that tickHeavyChasers looks at. No direct velocity is written.
            // Iron Golem keeps its vanilla nav lane here.
            final ZombieKind chaserKind = entry.getValue().kind();
            if (ZombieManager.isGiantKind(chaserKind)) {
                if (entity instanceof org.bukkit.entity.Mob mob) {
                    if (mob.getTarget() != null) {
                        mob.setTarget(null);
                    }
                    final Player chase = nearestAlivePlayerWithin(entity.getLocation(), ZombieManager.HEAVY_CHASE_RANGE);
                    if (chase == null) {
                        if (mob.getPathfinder().hasPath()) {
                            mob.getPathfinder().stopPathfinding();
                        }
                    } else if (now >= host.zombieNavNext().getOrDefault(id, 0L)) {
                        final double horizontalSq = horizontalDistanceSquared(
                                entity.getLocation(), chase.getLocation());
                        if (horizontalSq <= GIANT_STOP_DISTANCE * GIANT_STOP_DISTANCE) {
                            if (mob.getPathfinder().hasPath()) {
                                mob.getPathfinder().stopPathfinding();
                            }
                        } else {
                            // Normal block-aware ground path. If no route exists
                            // the navigator leaves us pathless; we never fall
                            // back to straight-line driving or teleporting.
                            mob.getPathfinder().moveTo(chase.getLocation(), 1.0);
                        }
                        host.zombieNavNext().put(id, now + 500L);
                    }
                }
                continue;
            }
            if (chaserKind == ZombieKind.IRON_GOLEM) {
                if (entity instanceof org.bukkit.entity.Mob mob) {
                    final Location chaseLoc = entity.getLocation();
                    final Player chase = nearestAlivePlayerWithin(chaseLoc, ZombieManager.IRON_GOLEM_FOLLOW_RANGE);
                    if (chase == null) {
                        // Nobody inside the Golem's range: drop the target and hold.
                        if (mob.getTarget() != null) {
                            mob.setTarget(null);
                        }
                        if (now >= host.zombieNavNext().getOrDefault(id, 0L)) {
                            mob.getPathfinder().stopPathfinding();
                            host.zombieNavNext().put(id, now + 500L);
                        }
                    } else {
                        if (!chase.equals(mob.getTarget())) {
                            mob.setTarget(chase);
                        }
                        if (now >= host.zombieNavNext().getOrDefault(id, 0L)) {
                            mob.getPathfinder().moveTo(chase.getLocation(), 1.0);
                            host.zombieNavNext().put(id, now + 500L);
                        }
                    }
                }
                continue;
            }
            final boolean enhancedRipAssault = isEnhancedRipWindowAssault(host.session());
            if (!enhancedRipAssault && now < host.nextWindowBreak().getOrDefault(id, 0L)) {
                continue;
            }
            final Location zombieLoc = entity.getLocation();
            final double effectiveBreakRadius = enhancedRipAssault
                    ? Math.max(host.windowBreakRadius(), 3.2)
                    : host.windowBreakRadius();
            final boolean canFitTwoBlockGap = entity.getWidth() <= 0.95 && entity.getHeight() <= 2.05;
            final boolean prefersSlipThroughGap = enhancedRipAssault
                    && canFitTwoBlockGap && ((id.hashCode() & 0x7FFFFFFF) % 10) < 7;

            boolean brokeBoardNow = false;
            if (now >= host.nextWindowBreak().getOrDefault(id, 0L)) {
                WindowRuntime nearest = null;
                int chosenIndex = -1;
                double bestDistance = effectiveBreakRadius * effectiveBreakRadius;
                for (final WindowRuntime runtime : host.windowRuntimes().values()) {
                    if (runtime.remainingIntact() == 0) {
                        continue;
                    }
                    if (prefersSlipThroughGap && findPassableGapSpot(runtime, zombieLoc) != null) {
                        continue;
                    }
                    final int index = enhancedRipAssault
                            ? pickBoardToBreak(runtime, zombieLoc)
                            : runtime.nearestIntact(zombieLoc);
                    if (index < 0) {
                        continue;
                    }
                    final BlockPos pos = runtime.positions.get(index);
                    // 2026-12-20 NamuWiki rule, shared with the repair blocker
                    // (MapRuntime.windowUnderAttack / WindowRepairRules): "can break
                    // this window" = zombie NOT on the interior side and within
                    // windowBreakRadius of an intact board. Interior zombies() chase
                    // players and no longer break (or block) the window.
                    if (!WindowRepairRules.canBreakBoard(host.isInteriorSide(runtime, zombieLoc),
                            zombieLoc.getX(), zombieLoc.getY(), zombieLoc.getZ(), pos, effectiveBreakRadius)) {
                        continue;
                    }
                    final double distance = WindowRepairRules.distanceSqToBoard(
                            zombieLoc.getX(), zombieLoc.getY(), zombieLoc.getZ(), pos);
                    if (distance <= bestDistance) {
                        bestDistance = distance;
                        nearest = runtime;
                        chosenIndex = index;
                    }
                }
                if (nearest != null && chosenIndex >= 0 && host.breakWindowBoardAt(nearest, chosenIndex)) {
                    host.nextWindowBreak().put(id, now + host.windowBreakIntervalMillis());
                    removed = true;
                    brokeBoardNow = true;
                }
            }
            if (!brokeBoardNow && entity instanceof org.bukkit.entity.Mob mob) {
                // 2026-12-22: Slime / MagmaCube kinds now use the ordinary
                // ground MoveControl + PathNavigation (see CubeGroundMovement),
                // so they take exactly the same window-approach / chase lane as
                // every other zombie. The shared board-breaking block above is
                // unchanged; tickSlimeWalking only performs their manual melee.
                // 2026-12-20 task-25: for Chagluglu the squid is only a rider —
                // the hidden zombie carrier is the entity that navigates and
                // targets (the squid's own getPathfinder().moveTo() is never
                // called: a squid's pathfinder only works in water). Everything
                // below is the same logic as for any other zombie, just applied
                // to the carrier and from the carrier's own feet position.
                final Mob navigator;
                final Location navLoc;
                if (chagluglu) {
                    final Entity carrierEntity = host.chaglugluCarrierEntity(id);
                    if (!(carrierEntity instanceof Mob carrierMob) || !carrierMob.isValid()
                            || carrierMob.isDead()) {
                        // Carrier just vanished; the invalid branch above settles
                        // the pair on the next pass. Never drive the squid itself.
                        continue;
                    }
                    navigator = carrierMob;
                    navLoc = carrierMob.getLocation();
                } else {
                    navigator = mob;
                    navLoc = entity.getLocation();
                }
                // Not touching an intact board right now. Decide by which side of
                // the nearest window the monster is on:
                //  * outside  -> walk to the nearest intact board to break it; once
                //               the window is fully broken (or has a 2-block gap in
                //               Enhanced/Enhanced+ RIP), walk through the opening
                //               to the interior trigger (pathfinding only -- never
                //               teleport the monster into the doorway);
                //  * inside   -> hunt the nearest player.
                final WindowRuntime nearWin = host.nearestWindowTo(navLoc,
                        entry.getValue().kind() == ZombieKind.BLAZE
                                ? ZombieManager.BLAZE_WINDOW_EXIT_SEARCH_RADIUS : 16.0);
                final boolean outsideOrSillForRanged = nearWin != null
                        && (!host.isInteriorSide(nearWin, navLoc)
                        || ((RangedCombatRules.isRangedShooter(entry.getValue().kind())
                        || entry.getValue().kind() == ZombieKind.EYE_HUNTER)
                        && isInOrOnWindowSill(nearWin, navLoc)));
                if (outsideOrSillForRanged) {
                    if (enhancedRipAssault) {
                        applyWindowSpeedBuff(navigator);
                        if (navigator != entity) {
                            applyWindowSpeedBuff(entity);
                        }
                    }
                    if (now >= host.zombieNavNext().getOrDefault(id, 0L)) {
                        final Location gapExit = (enhancedRipAssault && canFitTwoBlockGap)
                                ? findPassableGapSpot(nearWin, navLoc) : null;
                        if (nearWin.remainingIntact() == 0) {
                            final Location inside = host.interiorWindowSpot(nearWin);
                            if (inside != null) {
                                navigator.getPathfinder().moveTo(inside, enhancedRipAssault ? 1.15 : 1.0);
                                host.zombieNavNext().put(id, now + (enhancedRipAssault ? 350L : 500L));
                            }
                        } else if (gapExit != null && prefersSlipThroughGap) {
                            navigator.getPathfinder().moveTo(gapExit, 1.15);
                            host.zombieNavNext().put(id, now + 350L);
                        } else {
                            final int idx = enhancedRipAssault
                                    ? pickBoardToBreak(nearWin, navLoc)
                                    : nearWin.nearestIntact(navLoc);
                            if (idx >= 0) {
                                final BlockPos bp = nearWin.positions.get(idx);
                                final Location approach = exteriorBoardApproachSpot(nearWin, bp, navLoc);
                                final Location dest = approach != null
                                        ? approach
                                        : new Location(host.activeWorld(), bp.centerX(), bp.y() - 1.0, bp.centerZ());
                                navigator.getPathfinder().moveTo(dest, enhancedRipAssault ? 1.15 : 1.0);
                                host.zombieNavNext().put(id, now + (enhancedRipAssault ? 400L : 500L));
                            }
                        }
                    }
                } else {
                    if (enhancedRipAssault) {
                        clearWindowSpeedBuff(navigator);
                        if (navigator != entity) {
                            clearWindowSpeedBuff(entity);
                        }
                    }
                    retargetToPlayer(navigator, navLoc);
                    final Player chase = host.nearestAlivePlayer(navLoc);
                    if (chase != null && now >= host.zombieNavNext().getOrDefault(id, 0L)) {
                        navigator.getPathfinder().moveTo(chase.getLocation(), 1.0);
                        host.zombieNavNext().put(id, now + 500L);
                    }
                }
            }
        }
        if (removed && host.session() != null && host.session().getPhase() == GamePhase.RUNNING && host.session().isRoundClear()) {
            host.onRoundCleared();
        }
    }

    private Location exteriorBoardApproachSpot(final WindowRuntime runtime, final BlockPos bp,
                                               final Location navLoc) {
        if (runtime == null || bp == null || host.activeWorld() == null || runtime.positions.isEmpty()) {
            return null;
        }
        double cx = 0.0;
        double cz = 0.0;
        for (final BlockPos p : runtime.positions) {
            cx += p.centerX();
            cz += p.centerZ();
        }
        cx /= runtime.positions.size();
        cz /= runtime.positions.size();
        final BlockPos trigger = runtime.definition.trigger();
        double nx = trigger.centerX() - cx;
        double nz = trigger.centerZ() - cz;
        final double len = Math.hypot(nx, nz);
        if (len > 1.0e-6) {
            nx /= len;
            nz /= len;
        } else {
            nx = 0.0;
            nz = 0.0;
        }
        final double floorY = navLoc != null ? navLoc.getY() : (bp.y() - 1.0);
        return new Location(host.activeWorld(),
                bp.centerX() - nx * 1.15,
                floorY,
                bp.centerZ() - nz * 1.15);
    }

    /**
     * True when {@code loc} is either outside {@code runtime} OR still perched on its window sill
     * (less than 0.95 blocks inward past the board plane while within 2.6 blocks of the window).
     * Forces ranged mobs (Rainbow Zombie / Clown / Eye Hunter / Space Blaster) to actually step
     * off the window sill onto the arena floor before holding ground to shoot.
     */
    private boolean isInOrOnWindowSill(final WindowRuntime runtime, final Location loc) {
        if (runtime == null || loc == null) {
            return false;
        }
        if (!host.isInteriorSide(runtime, loc)) {
            return true;
        }
        if (runtime.positions.isEmpty()) {
            return false;
        }
        double cx = 0.0;
        double cz = 0.0;
        for (final BlockPos p : runtime.positions) {
            cx += p.centerX();
            cz += p.centerZ();
        }
        cx /= runtime.positions.size();
        cz /= runtime.positions.size();
        final double dx = loc.getX() - cx;
        final double dz = loc.getZ() - cz;
        if (dx * dx + dz * dz > 2.6 * 2.6) {
            return false;
        }
        final BlockPos t = runtime.definition.trigger();
        double nx = t.centerX() - cx;
        double nz = t.centerZ() - cz;
        final double len = Math.hypot(nx, nz);
        if (len < 1.0e-6) {
            return false;
        }
        return (dx * (nx / len) + dz * (nz / len)) < 0.95;
    }

    private static final int WINDOW_SPEED_TICKS = 25;
    private static final int WINDOW_SPEED_AMPLIFIER = 0; // Speed I

    /**
     * Enhanced / Enhanced+ AND RIP-only aggressive window assault:
     * multi-zombie concurrent breaking, Speed I inside windows, and smart 2-block gap exit.
     */
    private static boolean isEnhancedRipWindowAssault(final GameSession session) {
        if (session == null || session.getDifficulty() != GameDifficulty.RIP) {
            return false;
        }
        final GameplayOptions opts = session.getGameplayOptions();
        if (opts == null) {
            return false;
        }
        final GameplayPreset preset = opts.matchingPreset();
        if (preset == GameplayPreset.ENHANCED || preset == GameplayPreset.ENHANCED_PLUS) {
            return true;
        }
        return preset != GameplayPreset.OFFICIAL && !opts.equals(GameplayOptions.OFFICIAL);
    }

    private static void applyWindowSpeedBuff(final LivingEntity mob) {
        if (mob == null || !mob.isValid() || mob.isDead()) {
            return;
        }
        final PotionEffect existing = mob.getPotionEffect(PotionEffectType.SPEED);
        if (existing != null && (existing.getAmplifier() > WINDOW_SPEED_AMPLIFIER
                || existing.getDuration() > WINDOW_SPEED_TICKS + 10)) {
            return;
        }
        mob.addPotionEffect(new PotionEffect(
                PotionEffectType.SPEED, WINDOW_SPEED_TICKS, WINDOW_SPEED_AMPLIFIER, false, false, false));
    }

    private static void clearWindowSpeedBuff(final LivingEntity mob) {
        if (mob == null || !mob.isValid() || mob.isDead()) {
            return;
        }
        final PotionEffect existing = mob.getPotionEffect(PotionEffectType.SPEED);
        if (existing != null && existing.getAmplifier() == WINDOW_SPEED_AMPLIFIER
                && existing.getDuration() <= WINDOW_SPEED_TICKS) {
            mob.removePotionEffect(PotionEffectType.SPEED);
        }
    }

    private static int pickBoardToBreak(final WindowRuntime runtime, final Location loc) {
        if (runtime == null || runtime.positions.isEmpty()) {
            return -1;
        }
        int bestPartialIdx = -1;
        double bestPartialDist = Double.MAX_VALUE;
        for (int i = 0; i < runtime.positions.size(); i++) {
            if (runtime.broken[i]) {
                continue;
            }
            final BlockPos p = runtime.positions.get(i);
            boolean columnHasBroken = false;
            for (int j = 0; j < runtime.positions.size(); j++) {
                if (runtime.broken[j]) {
                    final BlockPos q = runtime.positions.get(j);
                    if (q.x() == p.x() && q.z() == p.z()) {
                        columnHasBroken = true;
                        break;
                    }
                }
            }
            if (columnHasBroken) {
                final double d = WindowRepairRules.distanceSqToBoard(loc.getX(), loc.getY(), loc.getZ(), p);
                if (d < bestPartialDist) {
                    bestPartialDist = d;
                    bestPartialIdx = i;
                }
            }
        }
        return bestPartialIdx >= 0 ? bestPartialIdx : runtime.nearestIntact(loc);
    }

    private Location findPassableGapSpot(final WindowRuntime runtime, final Location zombieLoc) {
        if (runtime == null || host.activeWorld() == null || runtime.positions.isEmpty()) {
            return null;
        }
        double cx = 0.0;
        double cz = 0.0;
        for (final BlockPos p : runtime.positions) {
            cx += p.centerX();
            cz += p.centerZ();
        }
        cx /= runtime.positions.size();
        cz /= runtime.positions.size();
        final BlockPos trigger = runtime.definition.trigger();
        double nx = trigger.centerX() - cx;
        double nz = trigger.centerZ() - cz;
        final double len = Math.hypot(nx, nz);
        if (len > 1.0e-6) {
            nx /= len;
            nz /= len;
        } else {
            nx = 0.0;
            nz = 0.0;
        }

        BlockPos bestCol = null;
        double bestDistSq = Double.MAX_VALUE;
        for (int i = 0; i < runtime.positions.size(); i++) {
            if (!runtime.broken[i]) {
                continue;
            }
            final BlockPos col = runtime.positions.get(i);
            int colTotal = 0;
            int colBroken = 0;
            for (int j = 0; j < runtime.positions.size(); j++) {
                final BlockPos q = runtime.positions.get(j);
                if (q.x() == col.x() && q.z() == col.z()) {
                    colTotal++;
                    if (runtime.broken[j]) {
                        colBroken++;
                    }
                }
            }
            if (colTotal >= 2 && colBroken == colTotal) {
                final double dx = zombieLoc.getX() - col.centerX();
                final double dz = zombieLoc.getZ() - col.centerZ();
                final double dSq = dx * dx + dz * dz;
                if (dSq < bestDistSq) {
                    bestDistSq = dSq;
                    bestCol = col;
                }
            }
        }
        if (bestCol == null) {
            return null;
        }
        return new Location(host.activeWorld(),
                bestCol.centerX() + nx * 1.4,
                trigger.y(),
                bestCol.centerZ() + nz * 1.4);
    }

    /**
     * Keeps a melee monster's target on a live player instead of another mob.
     * Ranged shooters stay deliberately target-less: they only use the
     * plugin()'s Pathfinder for movement and their own ranged target helper for
     * attacks, so a mob target can never re-enable vanilla MeleeAttackGoal.
     */
    public void retargetToPlayer(final Mob mob, final Location loc) {
        // Stationary kinds (task-51: Ghast / Blaze / Mega Blob / World Ender)
        // are never given a mob target. maintainZombies() already skips them
        // before this call; this guard keeps that invariant if the helper is
        // ever reused. (Ghast facing is done separately by lookGhastAtPlayer.)
        if (mob == null || mob instanceof org.bukkit.entity.Ghast) {
            return;
        }
        final TrackedZombie tracked = host.zombies().get(mob.getUniqueId());
        if (tracked != null && ZombieRoundStats.isStationaryKind(tracked.kind())) {
            return;
        }
        if (tracked != null && RangedCombatRules.isRangedShooter(tracked.kind())) {
            return;
        }
        final Entity current = mob.getTarget();
        if (!(current instanceof Player player) || !player.isOnline() || player.isDead()) {
            final Player next = host.nearestAlivePlayer(loc);
            if (next != null) {
                mob.setTarget(next);
            }
        }
    }

    // ------------------------- Giant / Iron Golem street chasers (2026-12-20 15:5x)

    /** Squared horizontal (XZ) centre distance between two locations in the same world. */
    private static double horizontalDistanceSquared(final Location a, final Location b) {
        final double dx = a.getX() - b.getX();
        final double dz = a.getZ() - b.getZ();
        return dx * dx + dz * dz;
    }

    /**
     * Nearest living, not-downed participant within {@code maxDistance} blocks
     * of {@code from}, or null. {@link #nearestAlivePlayer(Location)} has no
     * distance cap; the heavy chasers use this 64-block aggro range instead
     * (see {@link #HEAVY_CHASE_RANGE}).
     */
    private Player nearestAlivePlayerWithin(final Location from, final double maxDistance) {
        final Player nearest = host.nearestAlivePlayer(from);
        if (nearest == null) {
            return null;
        }
        return nearest.getLocation().distanceSquared(from) <= maxDistance * maxDistance ? nearest : null;
    }

    /**
     * Iron Golem target acquisition with the 2026-12-21 y-axis limit
     * ({@link #IRON_GOLEM_TARGET_MAX_Y_DELTA}): the nearest living, not-downed
     * participant inside the Recognition range (16.0, 3-D centre distance)
     * whose {@code |Δy|} against the golem is within the vertical band, or
     * {@code null} when nobody qualifies (the caller then clears the target and
     * stops pathfinding — the existing hold-position path). Uses
     * {@link HeavyMobRules#ironGolemCanTargetPlayer(double, double, double, double, double)}.
     */
    private Player nearestIronGolemTarget(final Location from) {
        if (host.session() == null || from == null || from.getWorld() == null) {
            return null;
        }
        Player best = null;
        double bestDistanceSq = Double.MAX_VALUE;
        for (final GamePlayer gp : host.session().getPlayers()) {
            if (gp.isDowned()) {
                continue;
            }
            final Player player = Bukkit.getPlayer(gp.getUuid());
            if (player == null || !player.isOnline() || player.isDead()
                    || (player.getGameMode() == GameMode.SPECTATOR || player.getGameMode() == GameMode.CREATIVE)
                    || player.getWorld() != from.getWorld()) {
                continue;
            }
            final Location loc = player.getLocation();
            final double dx = loc.getX() - from.getX();
            final double dy = loc.getY() - from.getY();
            final double dz = loc.getZ() - from.getZ();
            if (!HeavyMobRules.ironGolemCanTargetPlayer(dx, dy, dz,
                    ZombieManager.IRON_GOLEM_FOLLOW_RANGE, IRON_GOLEM_TARGET_MAX_Y_DELTA)) {
                continue;
            }
            final double distanceSq = dx * dx + dy * dy + dz * dz;
            if (distanceSq < bestDistanceSq) {
                bestDistanceSq = distanceSq;
                best = player;
            }
        }
        return best;
    }

    /**
     * 1-tick driver for the street-only heavy melee chasers: the four Giant
     * kinds (GIANT / GIANT_IRON / GIANT_DIAMOND / RAINBOW_GIANT) and IRON_GOLEM.
     *
     * <p>2026-12-20 15:5x user feedback "检查巨人 铁傀儡是否做好了索敌". Both
     * families are spawned on the street, never at a window, and hunt the
     * nearest living participant inside {@link #HEAVY_CHASE_RANGE}. Giant
     * movement is normal ground PathNavigation issued from maintainZombies()
     * (2026-12-23 user: restore pathfinding; no wall-ignoring direct drive);
     * this 1-tick pass still owns looking at the player's eyes/head (not legs),
     * stopping an in-progress path at the melee stop distance, and manual
     * melee. 2026-12-25 tofix (1): Giants never collide with players or with
     * any other monster (slimes included — aa_giant NEVER plus the collision
     * event guard below); walls, floors, blocks and gravity still apply. Iron
     * Golem keeps its vanilla pathfinding lane from maintainZombies().</p>
     *
     * <ul>
     *   <li><b>Iron Golem</b> — task-22: vanilla chase AI is kept (Follow Range
     *       16.0), but the hit itself is manual so the authoritative numbers
     *       apply exactly: 2.2-block reach, 1.5 s cooldown, damage
     *       {@code max(1.0, Strength/100)} = 1.0–2.0 HP from the
     *       user-authoritative 18-row per-round / per-wave carry-forward table
     *       (2026-12-21 18:30)
     *       ({@link StrengthRules#ironGolemMeleeDamage(int, int, int)}) and
     *       knockback Vy 0.8 / Vxz 0.4 blocks/tick. The {@code ATTACK_DAMAGE}
     *       attribute stays 0.0 (xAlign Attack Power 0.0), so the vanilla
     *       MeleeAttackGoal cannot duplicate the hit. The target is forced here
     *       every tick because the vanilla
     *       {@code NearestAttackableTargetGoal<Mob>} would otherwise switch the
     *       target to a nearby hostile mob.</li>
     *   <li><b>Giant</b> — no vanilla target, but ground PathNavigation is
     *       active again (Paper's Giant registers no goals). The navigator
     *       follows walkable nodes around walls and other blocks; there is no
     *       straight-line velocity override and no teleport fallback when no
     *       path exists. Collision with every other entity (slimes, all other
     *       mobs and players) is removed via {@link ZombieCollisionTeams}
     *       ({@code aa_giant} NEVER) and {@link #handleEntityCollideWithEntity};
     *       normal gravity and block collision always apply. The Giant's own
     *       vanilla MOVEMENT_SPEED attribute (0.5) is not inherited from the
     *       zombie staircase. Its body/head look yaw/pitch faces the player's
     *       eye/head (never the feet/legs) when not pathing; while pathing,
     *       MoveControl owns yRot so the Giant does not crab-walk sideways.
     *       Inside
     *       {@link #GIANT_ATTACK_RANGE}
     *       (horizontal centre distance, 4.5 blocks) it lands a manual hit for
     *       the AA spawn budget (legacy fallback 18.0 = 50.0 base
     *       Attack Power − 8 × 4.0 Weakness) once per
     *       {@link #GIANT_ATTACK_COOLDOWN_MILLIS} on <b>every</b> surviving
     *       participant in range whose chest-to-eye ray is unobstructed
     *       (task-38 multi-target; candidates filtered by the pure
     *       {@link HeavyMobRules#giantMeleeTargets}) through
     *       {@code victim.damage(damage, giant)} — the normal player damage
     *       path (armour, knock-down in {@code GameManager.handleEntityDamage},
     *       killer name from the tracked Giant kind). A downed / dead /
     *       spectator / other-world player is never hit, and a wall blocks only
     *       the players behind it.</li>
     * </ul>
     *
     * <p>No player inside range: the target is dropped and the Giant's path is
     * stopped / Golem stops pathing (stays where it is). Never touches Ghast,
     * Chagluglu, cube mobs or ordinary zombies().</p>
     */
    public void tickHeavyChasers() {
        if (host.session() == null || host.cleaningUp() || host.session().getPhase() != GamePhase.RUNNING
                || host.zombies().isEmpty()) {
            return;
        }
        final long now = System.currentTimeMillis();
        // Task-38: snapshot the tracked values. A Giant's multi-target melee
        // sweep can down the last surviving player, which synchronously flips
        // the session() to GAME_OVER and calls clearZombies() (zombies().clear());
        // iterating the live map here would throw ConcurrentModificationException.
        for (final TrackedZombie tracked : new ArrayList<>(host.zombies().values())) {
            if (host.session() == null || host.session().getPhase() != GamePhase.RUNNING) {
                break;
            }
            final ZombieKind kind = tracked.kind();
            final boolean giant = ZombieManager.isGiantKind(kind);
            if (!giant && kind != ZombieKind.IRON_GOLEM) {
                continue;
            }
            final LivingEntity entity = tracked.entity();
            if (!(entity instanceof org.bukkit.entity.Mob mob)
                    || entity.isDead() || !entity.isValid()) {
                continue;
            }
            final Location from = entity.getLocation();
            // Task-22: Iron Golem Follow Range is the authoritative 16.0 (the
            // Giants keep the 64-block heavy chase range). 2026-12-21 21:xx
            // user: the Iron Golem's acquisition also has a vertical (y) band
            // — never lock onto players on another floor / above the ceiling.
            final Player target = giant
                    ? nearestAlivePlayerWithin(from, ZombieManager.HEAVY_CHASE_RANGE)
                    : nearestIronGolemTarget(from);
            if (target == null) {
                // No living participant within HEAVY_CHASE_RANGE: drop the
                // target and cancel any path. No manual velocity is written.
                if (mob.getTarget() != null) {
                    mob.setTarget(null);
                }
                if (mob.getPathfinder().hasPath()) {
                    mob.getPathfinder().stopPathfinding();
                }
                continue;
            }
            if (!giant) {
                // Force the nearest living player every tick. The Iron Golem's vanilla
                // targetSelector (NearestAttackableTargetGoal<Mob>) otherwise picks a
                // nearby zombie, and a downed player is a spectator that the plain
                // "is the current target an online player" check would keep.
                if (!target.equals(mob.getTarget())) {
                    mob.setTarget(target);
                }
                // ---- Task-22 Iron Golem manual melee ----
                // Vanilla chase movement stays enabled (MeleeAttackGoal /
                // MoveTowardsTargetGoal); the hit itself is manual so the real
                // 2.2-block reach, 1.5 s cooldown, max(1.0, Strength/100) damage
                // and the authoritative Vy 0.8 / Vxz 0.4 knockback apply exactly.
                // The damage uses the spawn wave context captured in
                // spawnWaveContext() and the user-authoritative 18-row
                // carry-forward table (2026-12-21 18:30) via
                // StrengthRules.ironGolemMeleeDamage; without a context the
                // lookup falls back to Wave 1.
                if (!entity.isOnGround()) {
                    continue;
                }
                final double horizontalSq = horizontalDistanceSquared(from, target.getLocation());
                if (horizontalSq > IRON_GOLEM_ATTACK_RANGE * IRON_GOLEM_ATTACK_RANGE) {
                    continue;
                }
                if (!giantMeleeLineOfSight(entity, target)) {
                    continue;
                }
                final long next = host.giantNextAttackAt().getOrDefault(entity.getUniqueId(), 0L);
                if (now < next) {
                    continue;
                }
                final WaveContext context = host.spawnWaveContext().get(entity.getUniqueId());
                final double damage = StrengthRules.ironGolemMeleeDamage(
                        host.session().getRound(),
                        context == null ? -1 : context.waveIndex(),
                        context == null ? -1 : context.waveAtSeconds());
                host.giantNextAttackAt().put(entity.getUniqueId(),
                        now + IRON_GOLEM_ATTACK_COOLDOWN_MILLIS);
                target.damage(damage, entity);
                if (host.session() != null && host.session().getPhase() == GamePhase.RUNNING
                        && target.isOnline() && !target.isDead()
                        && target.getGameMode() != GameMode.SPECTATOR && target.getGameMode() != GameMode.CREATIVE
                        && target.getWorld() == entity.getWorld()) {
                    final HeavyMobRules.Velocity pushed = HeavyMobRules.ironGolemKnockbackVelocity(
                            target.getX() - from.getX(), target.getZ() - from.getZ());
                    if (pushed.y() != 0.0) {
                        target.setVelocity(new Vector(pushed.x(), pushed.y(), pushed.z()));
                    }
                }
                continue;
            }
            // ---- Giant: plugin()-owned target/melee, normal ground navigation ----
            // Keep the vanilla target unset (the plugin() chooses whom to chase
            // and hit). Do NOT clear the PathNavigation here: maintainZombies
            // issues an ordinary block-aware path twice a second.
            if (mob.getTarget() != null) {
                mob.setTarget(null);
            }
            // Look at the player's eyes/head, never the feet/legs — but ONLY
            // when the Giant is not following a path. 2026-12-25 tofix (1)
            // ("巨人存在左右漂移的漏洞"): CraftEntity.setRotation calls NMS
            // forceSetRotation -> setYRot + setYHeadRot + setOldRot, stomping
            // the path-node yaw every tick. MoveControl then lerps from that
            // yanked yaw (rotlerp max 90 deg) and Mob.setSpeed feeds zza into
            // travel/moveRelative, which rotates zza by getYRot() — making the
            // Giant crab-walk / drift left and right around its path nodes.
            // Let MoveControl own yRot while a path is active; face the player's
            // eyes whenever stopped (inside GIANT_STOP_DISTANCE or pathless).
            if (!mob.getPathfinder().hasPath()) {
                final Location eye = entity.getEyeLocation();
                final Location lookTarget = target.getEyeLocation();
                final HeavyMobRules.GiantLookAngles lookAngles = HeavyMobRules.giantLookAngles(
                        lookTarget.getX() - eye.getX(),
                        lookTarget.getY() - eye.getY(),
                        lookTarget.getZ() - eye.getZ());
                entity.setRotation(lookAngles.yaw(), lookAngles.pitch());
            }
            // Once inside the melee stop distance do not let an old path keep
            // pushing the Giant into the player; the next maintainZombies pass
            // also sees the distance and issues no replacement path. Outside
            // that distance PathNavigation/MoveControl owns all movement.
            final double horizontalSq = horizontalDistanceSquared(from, target.getLocation());
            if (horizontalSq <= GIANT_STOP_DISTANCE * GIANT_STOP_DISTANCE
                    && mob.getPathfinder().hasPath()) {
                mob.getPathfinder().stopPathfinding();
            }
            // ---- Giant: manual melee (vanilla Giant has no attack goal) ----
            // Task-38: multi-target sweep. Every surviving participant inside
            // GIANT_ATTACK_RANGE whose chest->eye ray is unobstructed takes the
            // same 18.0 hit once per swing (the old code damaged only the
            // nearest player). The candidate inputs are gathered up-front and
            // filtered by the pure HeavyMobRules.giantMeleeTargets(...) table.
            // Cooldown check before the per-player ray traces: a Giant that is
            // still cooling down does no candidate work (same outcome as the
            // old order, where the checks only preceded the cooldown gate).
            if (!entity.isOnGround()) {
                continue;
            }
            final long next = host.giantNextAttackAt().getOrDefault(entity.getUniqueId(), 0L);
            if (now < next) {
                continue;
            }
            final List<HeavyMobRules.GiantMeleeCandidate> candidates = new ArrayList<>();
            final List<Player> candidatePlayers = new ArrayList<>();
            for (final GamePlayer gp : host.session().getPlayers()) {
                final Player candidate = Bukkit.getPlayer(gp.getUuid());
                if (candidate == null) {
                    continue;
                }
                final boolean alive = !gp.isDowned() && !candidate.isDead() && candidate.isOnline()
                        && candidate.getGameMode() != GameMode.SPECTATOR && candidate.getGameMode() != GameMode.CREATIVE
                        && candidate.getWorld() == entity.getWorld();
                final double dx = candidate.getX() - from.getX();
                final double dz = candidate.getZ() - from.getZ();
                final boolean lineOfSight = alive
                        && HeavyMobRules.withinGiantMeleeRange(dx, dz, GIANT_ATTACK_RANGE)
                        && giantMeleeLineOfSight(entity, candidate);
                candidates.add(new HeavyMobRules.GiantMeleeCandidate(candidatePlayers.size(),
                        dx, dz, alive, lineOfSight));
                candidatePlayers.add(candidate);
            }
            final List<Integer> hitIndexes = HeavyMobRules.giantMeleeTargets(GIANT_ATTACK_RANGE, candidates);
            if (hitIndexes.isEmpty()) {
                continue;
            }
            host.giantNextAttackAt().put(entity.getUniqueId(), now + GIANT_ATTACK_COOLDOWN_MILLIS);
            // Snapshot the spawn-time budget once for the entire sweep. This
            // includes the wave's weapon roll and any configured attack override.
            final GameSession sweepSession = host.session();
            final AttributeInstance attack = entity.getAttribute(Attribute.ATTACK_DAMAGE);
            final double swing = !sweepSession.isAlienArcadium() ? ZombieRoundStats.GIANT_MELEE_DAMAGE
                    : attack != null ? attack.getBaseValue()
                    : AaDamageRules.attack(kind, sweepSession.getRound(), "AIR");
            for (final int hitIndex : hitIndexes) {
                if (host.session() == null || host.session() != sweepSession
                        || host.session().getPhase() != GamePhase.RUNNING) {
                    break;
                }
                final Player victim = candidatePlayers.get(hitIndex);
                final GamePlayer victimGp = sweepSession.getPlayer(victim.getUniqueId());
                // Re-check the victim after earlier hits in this same swing.
                if (victimGp == null || victimGp.isDowned() || victim.isDead() || !victim.isOnline()
                        || victim.getGameMode() == GameMode.SPECTATOR || victim.getGameMode() == GameMode.CREATIVE
                        || victim.getWorld() != entity.getWorld()) {
                    continue;
                }
                victim.damage(swing, entity);
            }
        }
        host.giantNextAttackAt().keySet().removeIf(id -> !host.zombies().containsKey(id));
    }

    /**
     * Line of sight for a Giant's manual melee: a block ray from the Giant's
     * chest ({@link #GIANT_LOS_ORIGIN_HEIGHT} blocks above its feet) to the
     * target's eyes. The vanilla eye-to-eye
     * {@link LivingEntity#hasLineOfSight(Entity)} starts ~8.7 blocks up for a
     * Giant and would let it hit over low walls, so the chest ray is used.
     */
    private static boolean giantMeleeLineOfSight(final LivingEntity giant, final Player target) {
        if (giant.getWorld() != target.getWorld()) {
            return false;
        }
        final Location origin = giant.getLocation().add(0.0, GIANT_LOS_ORIGIN_HEIGHT, 0.0);
        final Vector direction = target.getEyeLocation().toVector().subtract(origin.toVector());
        final double distance = direction.length();
        if (distance < 1.0E-4) {
            return true;
        }
        final RayTraceResult hit = giant.getWorld().rayTraceBlocks(origin,
                direction.multiply(1.0 / distance), distance, org.bukkit.FluidCollisionMode.NEVER, true);
        return hit == null
                || hit.getHitPosition().distanceSquared(origin.toVector()) >= distance * distance - 1.0E-4;
    }

    /**
     * 2026-12-20 15:5x: keeps the heavy chasers' target on a player. A tracked
     * Giant never holds any vanilla target (plugin()-owned target/melee), and an
     * Iron Golem may not acquire a non-player target; the 1-tick
     * {@link #tickHeavyChasers()} task finds the nearest participant itself and
     * sets the Iron Golem target. Without this the Iron Golem's vanilla
     * {@code NearestAttackableTargetGoal<Mob>}
     * (randomInterval 5, FOLLOW_RANGE 16) picks a nearby hostile mob and
     * {@code MeleeAttackGoal} briefly chases that mob instead of the player.
     * Stationary kinds (task-51: Ghast / Blaze / Mega Blob / World Ender) also
     * cancel non-null target acquisitions, so no vanilla goal can give them a
     * target after spawn. Rainbow Zombie, Space Blaster / Mini Space Blaster
     * and Clown also cancel every non-null target acquisition (2026-12-22):
     * their movement is plugin()-driven via Pathfinder, so vanilla
     * MeleeAttackGoal and target goals must never start. Other zombies(),
     * target=null (forget) and target=Player events are untouched.
     */
    public void handleEntityTarget(final EntityTargetEvent event) {
        if (host.session() == null || host.cleaningUp() || event == null) {
            return;
        }
        final TrackedZombie tracked = host.zombies().get(event.getEntity().getUniqueId());
        if (tracked == null) {
            return;
        }
        final ZombieKind kind = tracked.kind();
        if (ZombieRoundStats.isStationaryKind(kind)) {
            if (event.getTarget() != null) {
                event.setCancelled(true);
            }
            return;
        }
        if (RangedCombatRules.isRangedShooter(kind)) {
            if (event.getTarget() != null) {
                event.setCancelled(true);
            }
            return;
        }
        if ((kind == ZombieKind.BLAZE || kind == ZombieKind.EYE_HUNTER)
                && host.isOutsideWindow(event.getEntity().getLocation())) {
            // While still outside an intact/broken window (or perched on its sill),
            // Blaze & Eye Hunter may only break boards and walk out — never lock
            // onto a player through the wall!
            if (event.getTarget() != null) {
                event.setCancelled(true);
            }
            return;
        }
        if (ZombieManager.isGiantKind(kind)) {
            // Giants use normal PathNavigation but never hold a vanilla mob
            // target. tickHeavyChasers finds the nearest participant itself;
            // target=null (forget) stays allowed so that clearing always works.
            if (event.getTarget() != null) {
                event.setCancelled(true);
            }
            return;
        }
        if (kind != ZombieKind.IRON_GOLEM) {
            return;
        }
        final Entity target = event.getTarget();
        if (target != null && !(target instanceof Player)) {
            event.setCancelled(true);
        }
    }

    /**
     * 2026-12-25 tofix (1) belt-and-braces collision guard: Paper fires
     * {@code EntityCollideWithEntityEvent} inside {@code Entity.push(Entity)}
     * right before the two entities exchange push velocity. Cancelling it for
     * any pair that contains a tracked Giant ensures Giants never push or get
     * pushed by players, slimes or any other mob even if a push happens outside
     * the normal {@code pushEntities} team-filtered loop (or before a private
     * HUD scoreboard mirror arrives). Slime-vs-slime and every non-Giant pair
     * are deliberately left untouched so slimes keep colliding with each other.
     */
    @Override
    public void handleEntityCollideWithEntity(
            final io.papermc.paper.event.entity.EntityCollideWithEntityEvent event) {
        if (event == null || event.isCancelled() || host.zombies().isEmpty()) {
            return;
        }
        for (final Entity entity : event.getEntities()) {
            if (entity == null) {
                continue;
            }
            final TrackedZombie tracked = host.zombies().get(entity.getUniqueId());
            if (tracked != null && ZombieManager.isGiantKind(tracked.kind())) {
                event.setCancelled(true);
                return;
            }
        }
    }

    /**
     * 2026-12-22 user: remove all vanilla special zombie variants. This event
     * bridge blocks the vanilla spawn reasons that create them while a game
     * world is active: JOCKEY / MOUNT (the chicken a baby zombie mounts) and
     * REINFORCEMENTS (a damaged zombie summoning another zombie). Our own
     * monsters are all spawned with SpawnReason.CUSTOM and are not affected.
     */
    public void handleCreatureSpawn(final CreatureSpawnEvent event) {
        if (event == null || host.activeWorld() == null || event.getLocation() == null
                || event.getLocation().getWorld() != host.activeWorld()) {
            return;
        }
        final CreatureSpawnEvent.SpawnReason reason = event.getSpawnReason();
        final boolean jockeyChicken = event.getEntity() instanceof Chicken chicken
                && chicken.isChickenJockey();
        if (reason == CreatureSpawnEvent.SpawnReason.JOCKEY
                || reason == CreatureSpawnEvent.SpawnReason.REINFORCEMENTS
                || (reason == CreatureSpawnEvent.SpawnReason.MOUNT && jockeyChicken)) {
            event.setCancelled(true);
            host.plugin().getLogger().fine("[variants] blocked vanilla spawn "
                    + event.getEntityType() + " reason=" + reason);
        }
    }

    /**
     * A zombie must never end up riding a chicken (including an already
     * existing chicken picked by vanilla's jockey logic). Cancelling the mount
     * event is the second layer behind never calling finalizeSpawn.
     */
    public void handleEntityMount(final EntityMountEvent event) {
        if (event == null || host.activeWorld() == null) {
            return;
        }
        final Entity mount = event.getMount();
        if (mount == null || mount.getWorld() != host.activeWorld()) {
            return;
        }
        if (mount instanceof Chicken chicken
                && (chicken.isChickenJockey() || event.getEntity() instanceof Zombie)) {
            event.setCancelled(true);
        }
    }

    /**
     * Keeps the plugin()'s intended monster bodies: a ZOMBIE must not convert
     * into Drowned while in water and a Skeleton must not turn into a Stray.
     * Those transformations are vanilla special variants not present in the
     * round table.
     */
    public void handleEntityTransform(final EntityTransformEvent event) {
        if (event == null || host.activeWorld() == null) {
            return;
        }
        final Entity entity = event.getEntity();
        if (entity == null || entity.getWorld() != host.activeWorld()) {
            return;
        }
        final EntityTransformEvent.TransformReason reason = event.getTransformReason();
        if ((entity instanceof Zombie && reason == EntityTransformEvent.TransformReason.DROWNED)
                || (entity instanceof AbstractSkeleton
                        && reason == EntityTransformEvent.TransformReason.FROZEN)) {
            event.setCancelled(true);
        }
    }

    /**
     * 2026-12-21 20:4x user: "限制da bomb和the old one的跳跃能力". Both are baby
     * zombie bodies (see {@code ZombieAppearance}) whose vanilla pathfinder
     * hops up 1-block ledges while chasing. Paper fires
     * {@code EntityJumpEvent} right before {@code jumpFromGround()}; cancelling
     * it for a tracked Da Bomb / The Old One removes their jump ability while
     * keeping their normal walking, targeting, melee and all other zombie
     * behaviour untouched.
     *
     * <p><b>2026-12-22 follow-up ("史莱姆/岩浆怪移动上台阶时会瞬移 而正确的应当为
     * 僵尸正常走路那样走上去"):</b> cube kinds are handled here too, but not by
     * freezing them. The first rewrite set STEP_HEIGHT 1.0, so vanilla
     * {@code Entity#collide} auto-stepped a full block in one tick (the
     * teleport). Cubes now keep the zombie step height 0.6 and the ordinary
     * ground MoveControl asks for a jump at a one-block ledge — the same
     * trigger a zombie uses. We cancel the cube's own {@code jumpFromGround}
     * (MagmaCube would add 0.1×Size to the jump power and rocket away) and
     * apply the flat zombie jump velocity ({@link CubeGroundRules#STEP_UP_JUMP_POWER})
     * instead, so Slime and MagmaCube rise over several ticks and land on the
     * step exactly like a walking zombie. Flat ground never fires this event:
     * cubes still never hop-walk. The cube rule also covers untracked cube
     * bodies (e.g. the {@code /zombies() debug cubeprobe} entities outside a
     * session()), so every Slime / MagmaCube uses the zombie step-up hop.</p>
     */
    public void handleEntityJump(final com.destroystokyo.paper.event.entity.EntityJumpEvent event) {
        if (event == null) {
            return;
        }
        final LivingEntity jumper = event.getEntity();
        if (jumper == null) {
            return;
        }
        final TrackedZombie tracked = host.session() != null && !host.cleaningUp()
                ? host.zombies().get(jumper.getUniqueId()) : null;
        if (tracked != null) {
            if (tracked.kind() == ZombieKind.DA_BOMB || tracked.kind() == ZombieKind.THE_OLD_ONE) {
                event.setCancelled(true);
                return;
            }
            if (!CubeGroundRules.isCubeKind(tracked.kind())) {
                return;
            }
        } else if (!CubeMobCompat.isCube(jumper)) {
            return;
        }
        // Slime / MagmaCube: suppress the cube's own jumpFromGround (MagmaCube
        // scales it by Size: 0.42 + 0.1×Size) and give the zombie's flat
        // step-up hop in the same tick instead. Tracked or not (probes too).
        event.setCancelled(true);
        CubeGroundMovement.applyZombieStepJump(jumper);
    }
}
