package io.github.zombiesaa.weapon;

import io.github.zombiesaa.game.CombatRules;
import io.github.zombiesaa.game.GamePlayer;
import io.github.zombiesaa.game.GameRuntimeBase.PelletTrace;
import io.github.zombiesaa.game.GameRuntimeBase.TrackedZombie;
import io.github.zombiesaa.game.ShotgunPelletLedger;
import io.github.zombiesaa.game.ShotgunPelletLedger.TargetHit;
import org.bukkit.Location;
import org.bukkit.Particle;
import org.bukkit.Sound;
import org.bukkit.entity.Entity;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Player;
import org.bukkit.util.Vector;

import java.util.LinkedHashMap;
import java.util.Map;
import java.util.UUID;

import static io.github.zombiesaa.game.GameRuntimeBase.SHOTGUN_PELLET_HITBOX;
import static io.github.zombiesaa.game.GameRuntimeBase.SHOTGUN_RANGE;

/**
 * SHOTGUN_PELLETS: Shotgun / Ultimate Shotgun / Double Barrel Shotgun. Each
 * pellet is fired as its own ray inside the {@code getSpreadDegrees()}
 * half-angle fan up to {@code SHOTGUN_RANGE} blocks; a pellet only lands when
 * its ray actually hits a live tracked zombie, so gold is paid per connecting
 * pellet instead of for merely having a zombie somewhere in a cone.
 *
 * <p>{@link ShotgunPelletLedger} tracks each target's projected HP so pellets
 * that hit a zombie already killed by this same trigger pull are void (no
 * damage, no gold). Each target's accumulated damage is applied once, after the
 * whole trigger pull settles, so a target can never be knocked back more than
 * once per shot.
 */
public final class ShotgunBehavior implements WeaponBehavior {
    @Override
    public void fire(final WeaponContext ctx, final Player player, final GamePlayer gp,
                     final WeaponType type, final Location eye, final Vector aim,
                     final Location muzzle, final long now, final int firedRounds) {
        final int pellets = type.getPellets();
        final boolean critical = CombatRules.isCriticalShot(aim.getY());
        final double pelletDamage = critical
                ? CombatRules.criticalDamage(type.getDamage()) : type.getDamage();
        final long pelletGold = CombatRules.hitGold(type.getHitGold(), critical, false);
        final double spread = Math.toRadians(type.getSpreadDegrees());
        final ShotgunPelletLedger ledger = new ShotgunPelletLedger();
        final Map<UUID, LivingEntity> hitEntities = new LinkedHashMap<>();
        boolean blockSoundPlayed = false;
        for (int pellet = 0; pellet < pellets; pellet++) {
            final Vector direction = ctx.coneDirection(aim, spread);
            final PelletTrace trace = ctx.tracePellet(eye, direction, SHOTGUN_RANGE,
                    SHOTGUN_PELLET_HITBOX);
            final Entity entityHit = trace.entityHit() == null ? null : trace.entityHit().getHitEntity();
            if (entityHit instanceof LivingEntity living && living.isValid()
                    && !living.isDead() && living.getHealth() > 0.0) {
                final TrackedZombie tracked = ctx.zombies().get(living.getUniqueId());
                final String targetName = tracked == null
                        ? living.getName() : tracked.kind().displayName();
                if (ledger.recordHit(living.getUniqueId(), targetName, living.getHealth(),
                        pelletDamage, pelletGold)) {
                    hitEntities.putIfAbsent(living.getUniqueId(), living);
                }
            } else if (!blockSoundPlayed && trace.blockHit() != null
                    && trace.blockDistance() > 0.3) {
                player.playSound(trace.endpoint(), Sound.BLOCK_STONE_HIT, 0.4f, 1.8f);
                blockSoundPlayed = true;
            }
            ctx.drawWeaponTracer(type, muzzle, trace.endpoint(), 1.5);
        }
        if (ledger.isEmpty()) {
            return;
        }
        boolean anySurvivor = false;
        for (final TargetHit hit : ledger.targets()) {
            final LivingEntity zombie = hitEntities.get(hit.id());
            if (zombie == null) {
                continue;
            }
            ctx.damageZombieFromSession(zombie, player, hit.damage());
            final boolean dead = !zombie.isValid() || zombie.isDead() || zombie.getHealth() <= 0.0;
            if (!dead) {
                ctx.applyBulletEffects(zombie, gp, type, now);
                anySurvivor = true;
            }
            final Location impact = zombie.getLocation().clone()
                    .add(0.0, zombie.getHeight() * 0.55, 0.0);
            ctx.spawnImpactParticles(type, impact, true);
            ctx.activeWorld().spawnParticle(Particle.SMOKE, impact, 6, 0.22, 0.28, 0.22, 0.02);
        }
        if (anySurvivor) {
            ctx.playHitSound(player, type, critical);
        }
        ctx.goldFeedback(player, ledger.totalGold(), critical);
    }
}
