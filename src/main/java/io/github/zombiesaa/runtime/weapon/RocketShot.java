package io.github.zombiesaa.runtime.weapon;

import io.github.zombiesaa.core.content.RocketLauncherRules;
import io.github.zombiesaa.core.content.WeaponType;
import io.github.zombiesaa.core.session.GamePhase;
import io.github.zombiesaa.runtime.RuntimeSupport;
import io.github.zombiesaa.runtime.RuntimeSupport.PelletTrace;
import org.bukkit.Location;
import org.bukkit.World;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Player;
import org.bukkit.util.BoundingBox;
import org.bukkit.util.RayTraceResult;
import org.bukkit.util.Vector;

import java.util.LinkedHashMap;
import java.util.Map;
import java.util.UUID;

/**
 * One moving Rocket Launcher shot (base and Ultimate forms).
 *
 * <p>The rocket leaves the muzzle along the aim direction at
 * {@link RocketLauncherRules#PROJECTILE_SPEED} blocks per server tick (30%
 * slower than the {@link RocketLauncherRules#BASE_PROJECTILE_SPEED} reference
 * speed), in a straight line with no gravity or drag. It advances in short
 * collision substeps against live hitscan targets and bullet-blocking blocks,
 * drawing the family's existing flame/smoke tracer along every moved tick.
 * Impact or reaching the shared 32-block weapon range detonates it once.</p>
 *
 * <p>The detonation keeps the published damage model: the directly struck
 * target takes ×2 damage, other live targets inside the horizontal radius-3
 * blast circle take linear splash falloff (down to 25% at the edge, within a
 * 3-block vertical band and with line of sight). Rockets never crit, never
 * bypass armour, and never apply Flame/Frozen Bullets. Every damaged monster
 * still receives the existing flame/smoke impact-particle burst. No vanilla
 * Explosion entity is created, so blocks, fire and players are untouched.</p>
 */
final class RocketShot {
    private static final double EPSILON = 1.0e-6;

    private final WeaponContext ctx;
    private final Player player;
    private final WeaponType type;
    private final Location position;
    private final Vector velocity;
    private double distanceTravelled;
    private boolean flying = true;
    /** Live entity directly struck by the projectile, for the ×2 direct hit. */
    private LivingEntity directTarget;

    RocketShot(final WeaponContext ctx, final Player player, final WeaponType type,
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
        this.velocity = direction.normalize().multiply(RocketLauncherRules.PROJECTILE_SPEED);
    }

    /**
     * Advances the rocket by one server tick.
     *
     * @return true when the shot has finished (impact, max range) or must be
     *         cancelled because its session is no longer active
     */
    boolean tick() {
        if (!flying) {
            return true;
        }
        if (!active()) {
            return true;
        }
        final Location before = position.clone();
        final Location impact = advance();
        if (impact != null) {
            flying = false;
            detonate(impact);
            return true;
        }
        if (position.distanceSquared(before) > 0.0) {
            // Keep the family's existing flame / smoke / large-smoke trail:
            // the old hitscan drew it muzzle -> impact, now it follows the
            // moving rocket tick by tick.
            ctx.drawWeaponTracer(type, before, position.clone(), 0.55);
        }
        if (distanceTravelled >= RuntimeSupport.WEAPON_RANGE - EPSILON) {
            flying = false;
            detonate(position.clone());
            return true;
        }
        return false;
    }

    private boolean active() {
        return !ctx.isCleaningUp() && ctx.activeWorld() != null && player.isOnline()
                && ctx.session() != null && ctx.session().getPhase() == GamePhase.RUNNING;
    }

    /**
     * Moves by one server tick in collision substeps.
     *
     * @return detonation point on hitting a live target or blocking block, or
     *         null while the rocket is still flying
     */
    private Location advance() {
        final World world = ctx.activeWorld();
        final double speed = velocity.length();
        if (world == null || !(speed > EPSILON)) {
            return position.clone();
        }
        final double remaining = Math.max(0.0, RuntimeSupport.WEAPON_RANGE - distanceTravelled);
        final double stepLength = Math.min(speed, remaining);
        if (!(stepLength > EPSILON)) {
            return position.clone();
        }
        final Vector step = velocity.clone().multiply(stepLength / speed);
        final int substeps = Math.max(1, (int) Math.ceil(
                stepLength / RocketLauncherRules.PROJECTILE_SUBSTEP));
        final Vector subStep = step.clone().multiply(1.0 / substeps);
        final double subLength = subStep.length();
        final Vector subDirection = subStep.clone().normalize();
        for (int i = 0; i < substeps; i++) {
            final Location from = position.clone();
            final PelletTrace trace = ctx.tracePellet(from, subDirection, subLength,
                    RuntimeSupport.WEAPON_HITBOX);
            final double blockDistance = hitDistance(trace.blockHit(), from);
            final double entityDistance = hitDistance(trace.entityHit(), from);
            if (blockDistance <= subLength + EPSILON || entityDistance <= subLength + EPSILON) {
                if (blockDistance <= entityDistance && trace.blockHit() != null
                        && trace.blockHit().getHitPosition() != null) {
                    directTarget = null;
                    return trace.blockHit().getHitPosition().toLocation(world);
                }
                if (trace.entityHit() != null) {
                    if (trace.entityHit().getHitEntity() instanceof LivingEntity living) {
                        directTarget = living;
                    }
                    final Location endpoint = trace.endpoint() == null
                            ? from.clone().add(subDirection.clone().multiply(entityDistance))
                            : trace.endpoint().clone();
                    return endpoint;
                }
            }
            position.add(subStep);
            distanceTravelled += subLength;
        }
        return null;
    }

    private static double hitDistance(final RayTraceResult hit, final Location from) {
        return hit == null || hit.getHitPosition() == null
                ? Double.POSITIVE_INFINITY : hit.getHitPosition().distance(from.toVector());
    }

    /** One-time blast settlement; presentation first, then the shared session damage helpers. */
    private void detonate(final Location center) {
        final Location blast = center.clone();
        ctx.spawnExplosionEffect(type, blast);

        final Map<UUID, LivingEntity> targets = new LinkedHashMap<>();
        if (directTarget != null && isLive(directTarget)) {
            targets.put(directTarget.getUniqueId(), directTarget);
        }
        for (final LivingEntity areaTarget : ctx.findCircularBlastTargets(blast,
                RocketLauncherRules.BLAST_RADIUS, RocketLauncherRules.BLAST_VERTICAL_TOLERANCE)) {
            if (isLive(areaTarget)) {
                targets.putIfAbsent(areaTarget.getUniqueId(), areaTarget);
            }
        }

        final long now = System.currentTimeMillis();
        long totalGold = 0L;
        boolean anyHit = false;
        boolean anySurvived = false;
        boolean anyInstaKill = false;
        for (final LivingEntity target : targets.values()) {
            final boolean direct = directTarget != null
                    && directTarget.getUniqueId().equals(target.getUniqueId());
            final double damage = direct
                    ? RocketLauncherRules.directDamage(type)
                    : RocketLauncherRules.splashDamage(type, splashDistance(blast, target));
            if (damage <= 0.0) {
                continue;
            }
            final boolean instaKill = ctx.instaKillActiveFor(target, now);
            final long gold = ctx.awardHitGold(player, target, type.getHitGold(), now);
            // No critical share: the full damage is subject to normal flat
            // armour. The 3-arg overload also passes this through the normal
            // player-count / ULTIMATE outgoing multiplier and Insta Kill.
            ctx.damageZombieFromSession(target, player, damage);
            final boolean killed = !isLive(target);
            anyHit = true;
            anyInstaKill |= instaKill;
            anySurvived |= !killed;
            totalGold += gold;
            // Keep the current flame-particle monster-hit presentation: every
            // damaged target (direct or splash) still gets the family impact
            // burst through RocketLauncherFx.impact.
            ctx.spawnImpactParticles(type, targetCenter(target), true);
        }

        if (anyHit) {
            if (anySurvived) {
                ctx.playHitSound(player, type, false);
            }
            if (!anyInstaKill) {
                ctx.goldFeedback(player, totalGold, false);
            }
        }
        ShotStats.record(ctx, player, anyHit, false);
    }

    private static boolean isLive(final LivingEntity entity) {
        return entity != null && entity.isValid() && !entity.isDead() && entity.getHealth() > 0.0;
    }

    private static Location targetCenter(final LivingEntity target) {
        final Location feet = target.getLocation();
        return feet.clone().add(0.0, target.getHeight() * 0.5, 0.0);
    }

    /**
     * Horizontal XZ gap from the blast center to the target's bounding box
     * footprint; the same measure used by the circular blast query.
     */
    private static double splashDistance(final Location center, final LivingEntity target) {
        if (center == null || target == null || center.getWorld() == null) {
            return Double.POSITIVE_INFINITY;
        }
        final BoundingBox box = target.getBoundingBox();
        if (box == null || box.getMaxY() - box.getMinY() <= 1.0e-4) {
            final Location at = target.getLocation();
            final double dx = at.getX() - center.getX();
            final double dz = at.getZ() - center.getZ();
            return Math.max(0.0, Math.sqrt(dx * dx + dz * dz) - target.getWidth() * 0.5);
        }
        return RocketLauncherRules.horizontalGap(center.getX(), center.getZ(),
                box.getMinX(), box.getMaxX(), box.getMinZ(), box.getMaxZ());
    }
}
