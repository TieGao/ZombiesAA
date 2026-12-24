package io.github.zombiesaa.runtime.weapon;

import io.github.zombiesaa.core.content.BlackHoleRules;
import io.github.zombiesaa.core.content.WeaponType;
import io.github.zombiesaa.core.session.GamePlayer;
import io.github.zombiesaa.runtime.RuntimeSupport.PelletTrace;
import org.bukkit.Location;
import org.bukkit.entity.Entity;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Player;
import org.bukkit.potion.PotionEffect;
import org.bukkit.potion.PotionEffectType;
import org.bukkit.util.Vector;

import java.util.LinkedHashMap;
import java.util.Map;
import java.util.UUID;

/**
 * BLACK_HOLE: Prison-only Black Hole Gun.
 *
 * <p>A hitscan ray finds the impact point. Every live tracked zombie (and
 * practice dummy) with line of sight inside {@link BlackHoleRules#RADIUS}
 * takes the published 20 non-critical damage, is rooted by a high-level
 * Slowness for about seven seconds (bosses included), and receives one pull
 * impulse toward the impact point. The pull is one impulse plus a long root,
 * not a per-tick gravity simulation; radius/strength are [remake].</p>
 *
 * <p>No critical hit is possible and no Armour-bypass share is passed.
 * Frozen/Flame Bullet perks are not applied. The presentation is purely
 * particles/sound via {@link WeaponContext#spawnExplosionEffect}; no vanilla
 * Explosion entity, block damage, fire, or player damage is produced.</p>
 */
public final class BlackHoleBehavior implements WeaponBehavior {
    @Override
    public void fire(final WeaponContext ctx, final Player player, final GamePlayer gp,
                     final WeaponType type, final Location eye, final Vector aim,
                     final Location muzzle, final long now, final int firedRounds) {
        final PelletTrace impact = ctx.tracePellet(eye, aim);
        final Location center = impact.endpoint();
        ctx.drawWeaponTracer(type, muzzle, center, 0.80);
        ctx.spawnExplosionEffect(type, center);

        final Map<UUID, LivingEntity> targets = new LinkedHashMap<>();
        final Entity hitEntity = impact.entityHit() == null ? null : impact.entityHit().getHitEntity();
        final UUID directId = hitEntity instanceof LivingEntity living && isLive(living)
                ? living.getUniqueId() : null;
        if (directId != null) {
            targets.put(directId, (LivingEntity) hitEntity);
        }
        for (final LivingEntity areaTarget : ctx.findBlastTargets(center, BlackHoleRules.RADIUS)) {
            if (isLive(areaTarget)) {
                targets.putIfAbsent(areaTarget.getUniqueId(), areaTarget);
            }
        }

        long totalGold = 0L;
        boolean anyHit = false;
        boolean anySurvived = false;
        boolean anyInstaKill = false;
        for (final LivingEntity target : targets.values()) {
            if (!isLive(target)) {
                continue;
            }
            final boolean instaKill = ctx.instaKillActiveFor(target, now);
            final long gold = ctx.awardHitGold(player, target, type.getHitGold(), now);
            // Published 20 damage; no crit, no armor-bypass share. The 3-arg
            // overload still applies the normal outgoing multiplier/armour.
            ctx.damageZombieFromSession(target, player, type.getDamage());
            anyHit = true;
            anyInstaKill |= instaKill;
            totalGold += gold;
            if (!isLive(target)) {
                continue;
            }
            anySurvived = true;
            // 7 s root, bosses included (no stun-immunity check by design).
            target.addPotionEffect(new PotionEffect(PotionEffectType.SLOWNESS,
                    BlackHoleRules.ROOT_DURATION_TICKS, BlackHoleRules.ROOT_SLOWNESS_AMPLIFIER,
                    false, false, false));
            pullToward(target, center);
            ctx.spawnImpactParticles(type, targetCenter(target), true);
        }

        if (anyHit) {
            if (anySurvived) {
                ctx.playHitSound(player, type, false);
            }
            // NamuWiki B table: no hit gold for the Black Hole Gun (hitGold=0);
            // do not print a "+0 Gold" line when nothing was awarded.
            if (totalGold > 0L && !anyInstaKill) {
                ctx.goldFeedback(player, totalGold, false);
            }
        }
        ShotStats.record(ctx, player, anyHit, false);
    }

    private static boolean isLive(final LivingEntity entity) {
        return entity != null && entity.isValid() && !entity.isDead() && entity.getHealth() > 0.0;
    }

    private static Location targetCenter(final LivingEntity target) {
        return target.getLocation().clone().add(0.0, target.getHeight() * 0.5, 0.0);
    }

    private static void pullToward(final LivingEntity target, final Location center) {
        final Vector delta = center.toVector().subtract(target.getLocation().toVector());
        delta.setY(0.0);
        if (delta.lengthSquared() < 0.09) {
            return; // already on the impact point
        }
        delta.normalize().multiply(BlackHoleRules.PULL_STRENGTH);
        delta.setY(BlackHoleRules.PULL_UP);
        target.setVelocity(delta);
    }
}
