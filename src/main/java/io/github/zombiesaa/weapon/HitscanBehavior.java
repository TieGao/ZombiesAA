package io.github.zombiesaa.weapon;

import io.github.zombiesaa.game.CombatRules;
import io.github.zombiesaa.game.GamePlayer;
import io.github.zombiesaa.game.GameRuntimeBase.HitAccumulator;
import io.github.zombiesaa.game.GameRuntimeBase.PelletTrace;
import io.github.zombiesaa.game.GameRuntimeBase.TrackedZombie;
import org.bukkit.Location;
import org.bukkit.Sound;
import org.bukkit.entity.Entity;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Player;
import org.bukkit.util.Vector;

import java.util.LinkedHashMap;
import java.util.Map;
import java.util.UUID;

/**
 * HITSCAN: one precise crosshair ray per trigger pull (Pistol, Rifle, Gold
 * Digger, Ultimate Rifle and their forms). A shot whose aim vector points
 * upward by at least {@link CombatRules#CRIT_MIN_AIM_Y} is a critical hit:
 * 1.5x damage and 1.5x hit gold under the documented [remake] approximation.
 */
public final class HitscanBehavior implements WeaponBehavior {
    @Override
    public void fire(final WeaponContext ctx, final Player player, final GamePlayer gp,
                     final WeaponType type, final Location eye, final Vector aim,
                     final Location muzzle, final long now, final int firedRounds) {
        final PelletTrace trace = ctx.tracePellet(eye, aim);
        final Entity hitEntity = trace.entityHit() == null ? null : trace.entityHit().getHitEntity();
        final Map<UUID, HitAccumulator> hits = new LinkedHashMap<>();
        final boolean critical = CombatRules.isCriticalShot(aim.getY());
        final double baseDamage = critical ? CombatRules.criticalDamage(type.getDamage()) : type.getDamage();
        final long baseGold = CombatRules.hitGold(type.getHitGold(), critical, false);
        long shotGold = 0L;
        int killCount = 0;
        if (hitEntity instanceof LivingEntity target && target.isValid()
                && !target.isDead() && target.getHealth() > 0.0) {
            final UUID targetId = target.getUniqueId();
            final TrackedZombie tracked = ctx.zombies().get(targetId);
            final String targetName = tracked == null ? target.getName() : tracked.kind().displayName();
            final long gold = ctx.session().awardWeaponHitGold(player.getUniqueId(), baseGold, now);
            ctx.damageZombieFromSession(target, player, baseDamage);
            final boolean killed = !target.isValid() || target.isDead() || target.getHealth() <= 0.0;
            if (!killed) {
                ctx.applyBulletEffects(target, gp, type, now);
            }
            final HitAccumulator acc = new HitAccumulator(targetName);
            acc.damage = baseDamage;
            acc.gold = gold;
            acc.pelletsHit = 1;
            acc.projectilesHit = 1;
            acc.killed = killed;
            acc.critical = critical;
            hits.put(targetId, acc);
            shotGold = gold;
            if (killed) {
                killCount = 1;
            }
            ctx.spawnImpactParticles(type, trace.endpoint(), true);
        } else if (trace.blockHit() != null && trace.blockHit().getHitPosition() != null
                && trace.blockDistance() > 0.3) {
            ctx.spawnImpactParticles(type, trace.endpoint(), false);
            player.playSound(trace.endpoint(), Sound.BLOCK_STONE_HIT, 0.4f, 1.8f);
        }
        ctx.drawWeaponTracer(type, muzzle, trace.endpoint(), 0.65);
        if (!hits.isEmpty()) {
            if (killCount < hits.size()) {
                ctx.playHitSound(player, type, critical);
            }
            ctx.goldFeedback(player, shotGold, critical);
        }
    }
}
