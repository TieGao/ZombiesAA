package io.github.zombiesaa.runtime.weapon;

import io.github.zombiesaa.core.content.RocketLauncherRules;
import io.github.zombiesaa.core.content.WeaponType;
import io.github.zombiesaa.core.session.GamePlayer;
import io.github.zombiesaa.runtime.RuntimeSupport.PelletTrace;
import org.bukkit.Location;
import org.bukkit.entity.Entity;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Player;
import org.bukkit.util.BoundingBox;
import org.bukkit.util.Vector;

import java.util.LinkedHashMap;
import java.util.Map;
import java.util.UUID;

/**
 * EXPLOSIVE: Rocket Launcher / Ultimate Rocket Launcher.
 *
 * <p>The rocket is a single hitscan ray that detonates at the first blocking
 * block or entity (or at weapon range). The explosion hurts every live tracked
 * zombie with line of sight to the impact point. The entity directly struck
 * takes the published ×2 damage; other targets take base damage with a linear
 * center-to-edge falloff. Blast radius and falloff are documented
 * {@code [remake]} values in {@link RocketLauncherRules}.</p>
 *
 * <p>Rockets are deliberately outside the critical-hit system: every hit uses
 * the non-critical path and zero armour bypass. They also never call
 * {@code applyBulletEffects}, so Frozen Bullets / Flame Bullets do not attach
 * to an explosion. The vanilla explosion entity is never created, so there is
 * no block destruction, fire, or player damage.</p>
 */
public final class ExplosiveBehavior implements WeaponBehavior {
    @Override
    public void fire(final WeaponContext ctx, final Player player, final GamePlayer gp,
                     final WeaponType type, final Location eye, final Vector aim,
                     final Location muzzle, final long now, final int firedRounds) {
        final PelletTrace impact = ctx.tracePellet(eye, aim);
        final Location center = impact.endpoint();
        ctx.drawWeaponTracer(type, muzzle, center, 0.85);
        ctx.spawnExplosionEffect(type, center);

        final Map<UUID, LivingEntity> targets = new LinkedHashMap<>();
        final Entity hitEntity = impact.entityHit() == null ? null : impact.entityHit().getHitEntity();
        final UUID directId = hitEntity instanceof LivingEntity living && isLive(living)
                ? living.getUniqueId() : null;
        if (directId != null) {
            targets.put(directId, (LivingEntity) hitEntity);
        }
        // The runtime query includes the direct target too; putIfAbsent keeps
        // one entry per zombie even when the blast touches a whole group.
        for (final LivingEntity areaTarget : ctx.findBlastTargets(center, RocketLauncherRules.BLAST_RADIUS)) {
            if (isLive(areaTarget)) {
                targets.putIfAbsent(areaTarget.getUniqueId(), areaTarget);
            }
        }

        long totalGold = 0L;
        boolean anyHit = false;
        boolean anySurvived = false;
        boolean anyInstaKill = false;
        for (final LivingEntity target : targets.values()) {
            final boolean direct = directId != null && directId.equals(target.getUniqueId());
            final double damage = direct
                    ? RocketLauncherRules.directDamage(type)
                    : RocketLauncherRules.splashDamage(type, distanceTo(center, target));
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

    private static double distanceTo(final Location center, final LivingEntity target) {
        if (center == null || target == null || center.getWorld() == null) {
            return Double.POSITIVE_INFINITY;
        }
        final BoundingBox box = target.getBoundingBox();
        if (box == null || box.getMaxY() - box.getMinY() <= 1.0e-4) {
            final Location at = target.getLocation();
            final double dx = at.getX() - center.getX();
            final double dy = at.getY() + target.getHeight() * 0.5 - center.getY();
            final double dz = at.getZ() - center.getZ();
            return Math.max(0.0, Math.sqrt(dx * dx + dy * dy + dz * dz) - target.getWidth() * 0.5);
        }
        // Closest point on the real bounding box, not the feet/centre point:
        // a Giant whose feet are caught by the blast must take splash damage too.
        final double dx = Math.max(Math.max(box.getMinX() - center.getX(), 0.0),
                center.getX() - box.getMaxX());
        final double dy = Math.max(Math.max(box.getMinY() - center.getY(), 0.0),
                center.getY() - box.getMaxY());
        final double dz = Math.max(Math.max(box.getMinZ() - center.getZ(), 0.0),
                center.getZ() - box.getMaxZ());
        return Math.sqrt(dx * dx + dy * dy + dz * dz);
    }

}
