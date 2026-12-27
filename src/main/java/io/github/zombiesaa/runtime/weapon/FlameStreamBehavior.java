package io.github.zombiesaa.runtime.weapon;
import io.github.zombiesaa.weapon.*;
import io.github.zombiesaa.core.content.WeaponType;

import io.github.zombiesaa.core.session.CombatRules;
import io.github.zombiesaa.core.session.GamePlayer;
import io.github.zombiesaa.core.session.GameplayOptions;
import io.github.zombiesaa.runtime.RuntimeSupport.HitAccumulator;
import io.github.zombiesaa.runtime.RuntimeSupport.PelletTrace;
import io.github.zombiesaa.runtime.RuntimeSupport.ShotgunTarget;
import io.github.zombiesaa.runtime.RuntimeSupport.TrackedZombie;
import org.bukkit.Location;
import org.bukkit.Particle;
import org.bukkit.entity.Entity;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Player;
import org.bukkit.util.Vector;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * FLAME_STREAM: Flamethrower short-range single-target jet. Only the nearest
 * aimed zombie in the 8-block flame range takes 2 damage per trigger pull and
 * is ignited for the documented [remake] burn duration; 4 gold is paid per
 * landed jet hit. Intentionally NOT a multi-target cone: spraying a crowd with
 * full damage made Flamethrower feel like a shotgun rather than AA's weakest
 * gun.
 *
 * <p><b>Per-jet critical (2026-12-20 user feedback):</b> the critical roll
 * follows the jet's own launch direction, not the crosshair aim. Each trigger
 * pull samples ONE random direction inside the weapon's spread cone
 * ({@code ctx.coneDirection(aim, spread)}), and that sampled direction's y
 * component decides critical / hit gold ({@link CombatRules#isCriticalShot(double)}).
 * 2026-12-20 10:42 task-40: a critical jet deals 1.5x damage (base 2 → 3)
 * while IGNORING ARMOR, and its hit gold is 1.5x (4 → 6 G). The
 * direct aim trace and the aim-assist fan below are unchanged, so targeting
 * behaves exactly as before.</p>
 */
public final class FlameStreamBehavior implements WeaponBehavior {
    @Override
    public void fire(final WeaponContext ctx, final Player player, final GamePlayer gp,
                     final WeaponType type, final Location eye, final Vector aim,
                     final Location muzzle, final long now, final int firedRounds) {
        final double range = type.getFlameRange();
        final PelletTrace trace = ctx.tracePellet(eye, aim, range);
        LivingEntity target = null;
        Location targetPoint = null;
        final Entity directHit = trace.entityHit() == null ? null : trace.entityHit().getHitEntity();
        if (directHit instanceof LivingEntity living && living.isValid()
                && !living.isDead() && living.getHealth() > 0.0) {
            target = living;
            targetPoint = trace.endpoint();
        }
        if (target == null) {
            // Narrow aim-assist fan: still resolves at most ONE target.
            final List<ShotgunTarget> candidates = ctx.findConeTargets(eye, aim, type.getSpreadDegrees(),
                    range, true);
            if (!candidates.isEmpty()) {
                target = candidates.get(0).entity();
                targetPoint = candidates.get(0).center();
            }
        }
        final Location endpoint;
        if (target != null) {
            endpoint = target.getLocation().clone().add(0.0, target.getHeight() * 0.55, 0.0);
        } else {
            endpoint = trace.endpoint();
        }
        // Pure flame particles only: the user described Flamethrower as
        // "单纯火焰粒子", so this jet has no smoke/CRIT/crossbow layers.
        ctx.drawWeaponTracer(type, muzzle, endpoint, 0.4);
        ctx.activeWorld().spawnParticle(Particle.FLAME, endpoint, 6, 0.18, 0.22, 0.18, 0.02);
        if (target == null || !target.isValid() || target.isDead() || target.getHealth() <= 0.0) {
            ShotStats.record(ctx, player, false, false);
            return;
        }
        // 2026-12-20 user feedback: critical follows the projectile's own launch
        // angle. A flamethrower trigger pull is a jet inside its spread cone
        // (12°), so sample ONE random cone direction for this jet and roll
        // critical / damage / hit gold from THAT direction's y component.
        // Targeting above (direct aim trace + aim-assist fan) is unchanged:
        // a level-aimed jet can crit when the sampled spray tilts upward, and
        // an upward-aimed jet can fail the crit when the sample is flat/down.
        final double spreadRadians = Math.toRadians(type.getSpreadDegrees());
        final Vector jetDirection = spreadRadians > 0.0
                ? ctx.coneDirection(aim, spreadRadians) : aim;
        final double jetDirectionY = jetDirection.getY();
        // 2026-12-24 stacked crit: the sampled jet spray keeps its launch
        // direction roll, and pointing the crosshair into the target's head
        // region (any height) or slime above-center zone also crits.
        final boolean critical = CombatRules.isCriticalShot(jetDirectionY)
                || CriticalHitResolver.isAreaCrit(target, eye, aim, targetPoint, range);
        final GameplayOptions rules = ctx.gameplayOptions();
        final double damage = critical
                ? CombatRules.criticalDamage(type.getDamage(), rules) : type.getDamage();
        // 2026-12-20 10:42 task-40: critical = 1.5x damage (2 -> 3) and that
        // full 1.5x damage ignores armor; non-critical = 2 with flat 1.8 armor.
        final double armorBypass = CombatRules.armorBypassDamage(damage, critical, rules);
        final long perJetGold = CombatRules.hitGold(type.getHitGold(), critical, false, rules);
        // 2026-12-19 Insta Kill: the jet is lethal and pays the flat +50 kill
        // reward (credited + announced inside damageZombieFromSession) instead
        // of the Flamethrower's per-hit / critical hit gold.
        // G-06 (2026-12-20): target-aware — an immune target (Ghast / Giants /
        // Bosses) keeps its normal per-hit / critical hit gold and takes only
        // the normal jet damage while Insta Kill is active.
        final boolean instaKill = ctx.instaKillActiveFor(target, now);
        final long gold = ctx.awardHitGold(player, target, perJetGold, now);
        ctx.damageZombieFromSession(target, player, damage, armorBypass);
        final boolean killed = !target.isValid() || target.isDead() || target.getHealth() <= 0.0;
        if (!killed) {
            ctx.applyBurn(target, now);
        }
        final TrackedZombie tracked = ctx.zombies().get(target.getUniqueId());
        final String targetName = tracked == null ? target.getName() : tracked.kind().displayName();
        final HitAccumulator acc = new HitAccumulator(targetName);
        acc.damage = damage;
        acc.gold = gold;
        acc.projectilesHit = 1;
        acc.killed = killed;
        acc.critical = critical;
        final Map<UUID, HitAccumulator> one = new LinkedHashMap<>();
        one.put(target.getUniqueId(), acc);
        ctx.spawnImpactParticles(type, endpoint, true);
        if (!killed) {
            ctx.playHitSound(player, type, critical);
        }
        // Insta Kill kills already printed their own "+50 Gold" line; no
        // "+0 Gold" and no "(Critical Hit)" tag for them.
        if (!instaKill) {
            ctx.goldFeedback(player, gold, critical);
        }
        ShotStats.record(ctx, player, true, critical);
    }
}
