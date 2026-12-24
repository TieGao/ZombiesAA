package io.github.zombiesaa.runtime.weapon;

import io.github.zombiesaa.core.content.BlackHoleRules;
import io.github.zombiesaa.core.content.WeaponType;
import io.github.zombiesaa.core.session.GamePhase;
import io.github.zombiesaa.core.session.GameSession;
import io.github.zombiesaa.core.session.GameplayOption;
import io.github.zombiesaa.runtime.RuntimeSupport;
import io.github.zombiesaa.runtime.RuntimeSupport.PelletTrace;
import org.bukkit.Location;
import org.bukkit.World;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Player;
import org.bukkit.potion.PotionEffect;
import org.bukkit.potion.PotionEffectType;
import org.bukkit.util.RayTraceResult;
import org.bukkit.util.Vector;

import java.util.LinkedHashMap;
import java.util.Map;
import java.util.UUID;

/**
 * One Black Hole Gun shot: a moving projectile followed by a persistent
 * seven-second gravity well.
 *
 * <p>Published mechanics: the projectile has an initial velocity, explodes
 * once for 20 HP, pulls enemies toward the impact and restricts their movement
 * for about seven seconds (bosses included). There is no periodic damage and,
 * in the official rules, no hit gold. A separate Enhanced-only
 * {@link GameplayOption#BLACK_HOLE_HIT_GOLD} adds remake gold per target hit
 * by the one-time explosion on the maps where that option is available.</p>
 *
 * <p>[remake] choices: ballistic flight at
 * {@link BlackHoleRules#PROJECTILE_SPEED} with per-tick gravity/drag, a
 * 32-block weapon-range cap (the shared runtime weapon reach), collision
 * substeps, the seven-block field radius, per-tick pull strength/falloff,
 * high-level Slowness root, and the field continuing to capture live targets
 * that enter the radius after the explosion. The independent Enhanced option
 * {@link GameplayOption#BLACK_HOLE_STRAIGHT_TRAJECTORY} keeps the older
 * constant-speed straight line (no gravity or drag). The per-target damage is
 * settled exactly once at detonation; the ticking field only pulls/roots and
 * never deals damage or gold again.</p>
 */
final class BlackHoleShot {
    private static final double EPSILON = 1.0e-6;

    private final WeaponContext ctx;
    private final Player player;
    private final WeaponType type;
    private final Location position;
    private final Vector velocity;
    private final boolean straightTrajectory;
    private double distanceTravelled;
    private int fieldTicksRemaining;
    private boolean flying = true;

    BlackHoleShot(final WeaponContext ctx, final Player player, final WeaponType type,
                  final Location muzzle, final Vector aim) {
        this.ctx = ctx;
        this.player = player;
        this.type = type;
        this.position = muzzle.clone();
        final Vector direction = aim == null ? new Vector(0.0, 0.0, 1.0) : aim.clone();
        if (direction.lengthSquared() < EPSILON) {
            direction.setX(0.0);
            direction.setY(0.0);
            direction.setZ(1.0);
        }
        this.velocity = direction.normalize().multiply(BlackHoleRules.PROJECTILE_SPEED);
        final GameSession session = ctx.session();
        this.straightTrajectory = session != null
                && GameplayOption.BLACK_HOLE_STRAIGHT_TRAJECTORY.appliesTo(session.getMapId())
                && ctx.gameplayOptions().isEnabled(GameplayOption.BLACK_HOLE_STRAIGHT_TRAJECTORY);
    }

    /** @return true when this shot has finished or must be cancelled. */
    boolean tick() {
        if (!active()) {
            return true;
        }
        if (flying) {
            final Location impact = advance();
            if (impact == null) {
                if (distanceTravelled < RuntimeSupport.WEAPON_RANGE) {
                    applyFlightPhysics();
                    return false;
                }
                detonate(position.clone());
            } else {
                detonate(impact);
            }
            flying = false;
            return fieldTicksRemaining <= 0;
        }
        if (fieldTicksRemaining <= 0) {
            return true;
        }
        tickField(fieldTicksRemaining);
        fieldTicksRemaining--;
        return fieldTicksRemaining <= 0;
    }

    private boolean active() {
        return !ctx.isCleaningUp() && ctx.activeWorld() != null && player.isOnline()
                && ctx.session() != null && ctx.session().getPhase() == GamePhase.RUNNING;
    }

    /**
     * Moves by one server tick in collision substeps.
     *
     * @return the detonation point when the projectile hits a live target or
     *         a bullet-blocking block; {@code null} when it is still flying.
     */
    private Location advance() {
        final World world = ctx.activeWorld();
        final double stepLength = velocity.length();
        if (world == null || !(stepLength > EPSILON)) {
            return position.clone();
        }
        final int substeps = Math.max(1, (int) Math.ceil(
                stepLength / BlackHoleRules.PROJECTILE_SUBSTEP));
        final Vector subStep = velocity.clone().multiply(1.0 / substeps);
        final double subLength = subStep.length();
        final Vector subDirection = subStep.clone().normalize();
        for (int i = 0; i < substeps; i++) {
            final Location from = position.clone();
            final PelletTrace trace = ctx.tracePellet(from, subDirection, subLength,
                    RuntimeSupport.WEAPON_HITBOX);
            final double blockDistance = hitDistance(trace.blockHit(), from);
            final double entityDistance = trace.entityHit() == null
                    ? Double.POSITIVE_INFINITY : hitDistance(trace.entityHit(), from);
            if (blockDistance <= subLength + EPSILON || entityDistance <= subLength + EPSILON) {
                if (blockDistance <= entityDistance && trace.blockHit() != null
                        && trace.blockHit().getHitPosition() != null) {
                    return trace.blockHit().getHitPosition().toLocation(world);
                }
                if (trace.entityHit() != null && trace.endpoint() != null) {
                    return trace.endpoint().clone();
                }
            }
            position.add(subStep);
            distanceTravelled += subLength;
            ctx.spawnProjectileEffect(type, position.clone());
        }
        return null;
    }

    /** Ballistic default: apply gravity and drag after moving; Enhanced straight line keeps both off. */
    private void applyFlightPhysics() {
        if (straightTrajectory) {
            return;
        }
        velocity.multiply(BlackHoleRules.PROJECTILE_DRAG);
        velocity.setY(velocity.getY() - BlackHoleRules.PROJECTILE_GRAVITY);
    }

    private static double hitDistance(final RayTraceResult hit, final Location from) {
        return hit == null || hit.getHitPosition() == null
                ? Double.POSITIVE_INFINITY : hit.getHitPosition().distance(from.toVector());
    }

    /** One-time explosion damage, then the seven-second pull/root field. */
    private void detonate(final Location center) {
        final Location blast = center.clone();
        ctx.spawnExplosionEffect(type, blast);

        final GameSession session = ctx.session();
        long baseHitGold = 0L;
        if (session != null
                && GameplayOption.BLACK_HOLE_HIT_GOLD.appliesTo(session.getMapId())
                && ctx.gameplayOptions().isEnabled(GameplayOption.BLACK_HOLE_HIT_GOLD)) {
            baseHitGold = BlackHoleRules.REMAKE_HIT_GOLD_PER_TARGET;
        }

        final Map<UUID, LivingEntity> targets = new LinkedHashMap<>();
        for (final LivingEntity target : ctx.findBlastTargets(blast, BlackHoleRules.RADIUS)) {
            if (isLive(target)) {
                targets.putIfAbsent(target.getUniqueId(), target);
            }
        }

        final long now = System.currentTimeMillis();
        long totalGold = 0L;
        boolean anyHit = false;
        boolean anySurvived = false;
        for (final LivingEntity target : targets.values()) {
            if (!isLive(target)) {
                continue;
            }
            final long gold = ctx.awardHitGold(player, target, baseHitGold, now);
            // 20 HP explosion damage, once. No crit, no armor-bypass share, no
            // Flame/Frozen bullets, and the field below never damages again.
            ctx.damageZombieFromSession(target, player, type.getDamage());
            anyHit = true;
            totalGold += gold;
            if (!isLive(target)) {
                continue;
            }
            anySurvived = true;
            root(target, BlackHoleRules.ROOT_DURATION_TICKS);
            pullToward(target, blast);
            ctx.spawnImpactParticles(type, targetCenter(target), true);
        }

        if (anyHit) {
            if (anySurvived) {
                ctx.playHitSound(player, type, false);
            }
            if (totalGold > 0L) {
                ctx.goldFeedback(player, totalGold, false);
            }
        }
        ShotStats.record(ctx, player, anyHit, false);
        fieldTicksRemaining = Math.max(0, BlackHoleRules.ROOT_DURATION_TICKS - 1);
    }

    /** Continues the pull/root for the remaining lifetime without applying damage or gold. */
    private void tickField(final int durationTicks) {
        for (final LivingEntity target : ctx.findBlastTargets(position, BlackHoleRules.RADIUS)) {
            if (!isLive(target)) {
                continue;
            }
            root(target, durationTicks);
            pullToward(target, position);
        }
        if ((durationTicks & 1) == 0) {
            ctx.spawnGravityFieldEffect(type, position.clone());
        }
    }

    private static void root(final LivingEntity target, final int durationTicks) {
        // Bosses are deliberately included: the official 2024-06-26 patch
        // explicitly made the Black Hole projectile pull in Boss zombies.
        target.addPotionEffect(new PotionEffect(PotionEffectType.SLOWNESS, durationTicks,
                BlackHoleRules.ROOT_SLOWNESS_AMPLIFIER, false, false, false));
    }

    private static void pullToward(final LivingEntity target, final Location center) {
        final Vector delta = center.toVector().subtract(target.getLocation().toVector());
        delta.setY(0.0);
        final double distance = delta.length();
        final Vector current = target.getVelocity();
        if (distance < BlackHoleRules.PULL_STOP_DISTANCE) {
            // Hold at the centre without freezing vertical motion/gravity.
            target.setVelocity(new Vector(0.0, current.getY(), 0.0));
            return;
        }
        final double speed = Math.min(BlackHoleRules.PULL_STRENGTH, distance * BlackHoleRules.PULL_GAIN);
        delta.multiply(speed / distance);
        // Preserve the entity's vertical motion; the published pull is toward
        // the impact and our [remake] implementation moves targets horizontally.
        delta.setY(current.getY());
        target.setVelocity(delta);
    }

    private static boolean isLive(final LivingEntity entity) {
        return entity != null && entity.isValid() && !entity.isDead() && entity.getHealth() > 0.0;
    }

    private static Location targetCenter(final LivingEntity target) {
        return target.getLocation().clone().add(0.0, target.getHeight() * 0.5, 0.0);
    }
}
