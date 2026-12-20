package io.github.zombiesaa.weapon;

import io.github.zombiesaa.game.CombatRules;
import io.github.zombiesaa.game.GamePhase;
import io.github.zombiesaa.game.GamePlayer;
import io.github.zombiesaa.game.GameRuntimeBase.HitAccumulator;
import io.github.zombiesaa.game.GameRuntimeBase.PelletTrace;
import io.github.zombiesaa.game.GameRuntimeBase.TrackedZombie;
import org.bukkit.Location;
import org.bukkit.Particle;
import org.bukkit.Sound;
import org.bukkit.entity.Entity;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Player;
import org.bukkit.util.Vector;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * CHAIN_LIGHTNING: Zombie Zapper. The primary target must be the zombie the
 * crosshair ray actually hits (same hitscan rule as Pistol/Rifle -- no cone
 * auto-lock). Once a primary is hit, the nearest live zombies within
 * {@code getChainRadius()} blocks chain from it, up to
 * {@code getSpecialTargets()} total (4 base / 5 ultimate). Each chained target
 * takes the full weapon damage and pays its own hit gold.
 *
 * <p><b>Critical (2026-12-20):</b> the Zombie Zapper has no spread, so the
 * projectile's own direction equals the aim vector; the critical roll keeps
 * using {@code aim.getY()} (== {@code direction.getY()}) and applies the same
 * critical outcome to every chained target: 1.5x damage (base × 1.5) that
 * ignores armor, and 1.5x gold (2026-12-20 10:42 task-40).</p>
 */
public final class ChainLightningBehavior implements WeaponBehavior {
    @Override
    public void fire(final WeaponContext ctx, final Player player, final GamePlayer gp,
                     final WeaponType type, final Location eye, final Vector aim,
                     final Location muzzle, final long now, final int firedRounds) {
        final PelletTrace primaryTrace = ctx.tracePellet(eye, aim);
        LivingEntity primary = null;
        final Entity hitEntity = primaryTrace.entityHit() == null ? null : primaryTrace.entityHit().getHitEntity();
        if (hitEntity instanceof LivingEntity living && living.isValid()
                && !living.isDead() && living.getHealth() > 0.0) {
            primary = living;
        }
        if (primary == null || !primary.isValid() || primary.isDead() || primary.getHealth() <= 0.0) {
            // No zombie under the crosshair: no auto-lock, no damage/gold/chain --
            // only the aim ray's tracer is drawn.
            ctx.drawWeaponTracer(type, muzzle, primaryTrace.endpoint(), 0.65);
            return;
        }

        final List<LivingEntity> targets = new ArrayList<>();
        targets.add(primary);
        final Location primaryLocation = primary.getLocation().clone();
        final List<Map.Entry<Double, LivingEntity>> nearby = new ArrayList<>();
        for (final TrackedZombie tracked : ctx.zombies().values()) {
            final LivingEntity other = tracked.entity();
            if (other == primary || !other.isValid() || other.isDead() || other.getHealth() <= 0.0) {
                continue;
            }
            final double distance = other.getLocation().distanceSquared(primary.getLocation());
            if (distance <= type.getChainRadius() * type.getChainRadius()) {
                nearby.add(Map.entry(distance, other));
            }
        }
        nearby.sort((a, b) -> Double.compare(a.getKey(), b.getKey()));
        for (final Map.Entry<Double, LivingEntity> entry : nearby) {
            if (targets.size() >= Math.max(1, type.getSpecialTargets())) {
                break;
            }
            targets.add(entry.getValue());
        }

        // Zero-spread weapon: direction == aim, so aim.getY() IS the projectile
        // direction's y (2026-12-20 critical follows the projectile's own
        // launch direction; identical to the previous aim-based result here).
        final boolean critical = CombatRules.isCriticalShot(aim.getY());
        // 2026-12-20 10:42 task-40: critical = 1.5x base damage, and that full
        // 1.5x damage ignores armor for every chained target; non-critical =
        // base damage with flat 1.8 armor. Gold is 1.5x too.
        final double damage = critical ? CombatRules.criticalDamage(type.getDamage()) : type.getDamage();
        final long perGold = CombatRules.hitGold(type.getHitGold(), critical, false);
        final Map<UUID, HitAccumulator> hits = new LinkedHashMap<>();
        long totalGold = 0L;
        int killCount = 0;
        boolean anyInstaKill = false;
        Location previous = eye.clone();
        for (final LivingEntity target : targets) {
            if (!target.isValid() || target.isDead() || target.getHealth() <= 0.0
                    || ctx.session() == null || ctx.session().getPhase() != GamePhase.RUNNING) {
                continue;
            }
            final TrackedZombie tracked = ctx.zombies().get(target.getUniqueId());
            final String targetName = tracked == null ? target.getName() : tracked.kind().displayName();
            final Location center = target.getLocation().clone()
                    .add(0.0, target.getHeight() * 0.55, 0.0);
            // 2026-12-19 Insta Kill: every chained zombie that dies pays the flat
            // +50 kill reward (credited + announced once per target inside
            // damageZombieFromSession) instead of the Zapper's per-target hit
            // gold / critical bonus. G-06 (2026-12-20): target-aware — a chain
            // target immune to Insta Kill (Ghast / Giants / Bosses) keeps its
            // normal per-target hit gold (and crit bonus) even while the
            // power-up is active.
            final boolean instaKill = ctx.instaKillActiveFor(target, now);
            final long gold = ctx.awardHitGold(player, target, perGold, now);
            anyInstaKill |= instaKill;
            // Every chained target shares the primary's critical flag (zero
            // spread): critical -> the full 1.5x damage bypasses armor; normal
            // -> bypass 0.
            ctx.damageZombieFromSession(target, player, damage,
                    CombatRules.armorBypassDamage(damage, critical));
            final boolean killed = !target.isValid() || target.isDead() || target.getHealth() <= 0.0;
            if (!killed) {
                ctx.applyBulletEffects(target, gp, type, now);
            }
            final HitAccumulator acc = hits.computeIfAbsent(target.getUniqueId(),
                    ignored -> new HitAccumulator(targetName));
            acc.damage += damage;
            acc.gold += gold;
            acc.projectilesHit++;
            acc.killed |= killed;
            acc.critical |= critical;
            totalGold += gold;
            if (killed) {
                killCount++;
            }
            ctx.drawParticleLine(previous, center, 0.42, Particle.ENCHANTED_HIT);
            ctx.spawnImpactParticles(type, center, true);
            previous = center;
        }
        if (!hits.isEmpty()) {
            ctx.activeWorld().playSound(primaryLocation, Sound.ENTITY_LIGHTNING_BOLT_IMPACT, 0.55f, 1.35f);
            // Insta Kill kills already printed their own "+50 Gold" lines; the
            // aggregated hit-gold line is suppressed for them (no "+0 Gold", no
            // "(Critical Hit)"). A mixed volley with a non-Insta-Kill target
            // still reports the regular hit gold it actually paid.
            if (!anyInstaKill || totalGold > 0L) {
                ctx.goldFeedback(player, totalGold, critical);
            }
        }
    }
}
