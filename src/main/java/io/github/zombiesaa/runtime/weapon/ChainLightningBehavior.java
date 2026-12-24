package io.github.zombiesaa.runtime.weapon;
import io.github.zombiesaa.weapon.*;
import io.github.zombiesaa.core.content.WeaponType;

import io.github.zombiesaa.core.session.CombatRules;
import io.github.zombiesaa.core.session.GamePhase;
import io.github.zombiesaa.core.session.GamePlayer;
import io.github.zombiesaa.core.session.GameplayOptions;
import io.github.zombiesaa.runtime.RuntimeSupport;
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
 * {@code getSpecialTargets()} total (4 base / 5 ultimate).
 *
 * <p><b>2026-12-20 task-47 (bounces always fill to 4 / 5 hits):</b> the
 * trigger pull always lands {@code specialTargets} hits. With enough living
 * candidates in range that is one full-damage hit on each of 4 / 5 different
 * targets (primary, then nearest first). With fewer candidates the chain no
 * longer fizzles out: it keeps bouncing round-robin over only the living
 * candidates (A→B→A→B…, or A→A→A→A for a lone zombie) until the hit count is
 * spent. A target killed by a bounce is removed from the rotation at once and
 * is never hit again; the remaining hits keep cycling over the survivors, and
 * the chain only stops early when no living candidate is left. Every bounce
 * deals the full weapon damage (critical: 1.5x bypassing armor) and pays the
 * full hit gold; kills are counted once per distinct target. The rotation and
 * kill ledger live in pure {@link ChainLightningRules}.</p>
 *
 * <p><b>2026-12-22 per-target cap:</b> one unit may receive at most
 * <b>2</b> hits from a base Zapper and <b>3</b> from the Ultimate Zapper per
 * trigger pull. Multi-target volleys keep the full 4 / 5 hit budget by
 * spreading hits over different units; a lone unit simply stops at its cap
 * (2 / 3 hits), instead of taking all 4 / 5 bounces.</p>
 *
 * <p><b>2026-12-21 19:4x fix (repeated-bounce damage loss):</b> every bounce
 * of one trigger pull lands in the same tick, so after the first
 * {@code target.damage(...)} vanilla's hurt-invulnerability
 * ({@code noDamageTicks} / {@code lastHurt}) silently dropped every later
 * bounce onto the same zombie — the 4 / 5 segments played, gold and hit
 * counts were right, but with fewer targets the repeated hits dealt no
 * damage. Each bounce now calls {@code target.setNoDamageTicks(0)} right
 * before {@link WeaponContext#damageZombieFromSession}, so A A A A and
 * A B A B deal all 4 / 5 full-damage hits (the same reset the Chagluglu ink
 * and Guardian laser paths use).</p>
 *
 * <p><b>Critical (2026-12-20):</b> the Zombie Zapper has no spread, so the
 * projectile's own direction equals the aim vector; the critical roll uses
 * {@code aim.getY()} (== {@code direction.getY()}), plus the 2026-12-24
 * low-target head-region rule on the primary target, and applies the same
 * critical outcome to every chained target: 1.5x damage (base × 1.5) that
 * ignores armor, and 1.5x gold (2026-12-20 10:42 task-40).</p>
 */
public final class ChainLightningBehavior implements WeaponBehavior {
    @Override
    public void fire(final WeaponContext ctx, final Player player, final GamePlayer gp,
                     final WeaponType type, final Location eye, final Vector aim,
                     final Location muzzle, final long now, final int firedRounds) {
        final GameplayOptions rules = ctx.gameplayOptions();
        final PelletTrace primaryTrace = ctx.tracePellet(eye, aim);
        LivingEntity primary = null;
        Location primaryHitPoint = null;
        final Entity hitEntity = primaryTrace.entityHit() == null ? null : primaryTrace.entityHit().getHitEntity();
        if (hitEntity instanceof LivingEntity living && living.isValid()
                && !living.isDead() && living.getHealth() > 0.0) {
            primary = living;
            primaryHitPoint = primaryTrace.endpoint();
        }
        if (primary == null && rules.zapperAutoAim()) {
            // Optional legacy fallback (off in both presets): if the crosshair
            // ray misses, lock the nearest visible zombie inside a 25-degree
            // frontal cone. findConeTargets sorts by angle, so pick nearest by
            // its returned eye-to-hit distance explicitly.
            ShotgunTarget nearest = null;
            final List<ShotgunTarget> candidates = ctx.findConeTargets(eye, aim,
                    ChainLightningRules.AUTO_AIM_HALF_ANGLE_DEGREES,
                    RuntimeSupport.WEAPON_RANGE, false);
            for (final ShotgunTarget candidate : candidates) {
                if (candidate != null && (nearest == null || candidate.distance() < nearest.distance())) {
                    nearest = candidate;
                }
            }
            if (nearest != null) {
                primary = nearest.entity();
                primaryHitPoint = nearest.center();
            }
        }
        if (primary == null || !primary.isValid() || primary.isDead() || primary.getHealth() <= 0.0) {
            // No zombie under the crosshair and auto-aim is off (or found
            // nothing): no damage/gold/chain, only the aim ray's tracer.
            ctx.drawWeaponTracer(type, muzzle, primaryTrace.endpoint(), 0.65);
            return;
        }

        // 2026-12-20 task-47: pool = primary + nearest living zombies inside the
        // chain radius, capped at the Zapper's total hit count (4 base / 5
        // ultimate). The loop below keeps bouncing over this pool until that
        // many hits have landed or every candidate is dead.
        final int totalHits = ChainLightningRules.hitCount(type.getSpecialTargets());
        final List<LivingEntity> pool = new ArrayList<>();
        pool.add(primary);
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
            if (pool.size() >= totalHits) {
                break;
            }
            pool.add(entry.getValue());
        }

        // Zero-spread weapon: direction == aim, so aim.getY() IS the projectile
        // direction's y (2026-12-20 critical follows the projectile's own
        // launch direction). 2026-12-24: OR'd with a head-region hit on a
        // low/short primary target; chained targets keep sharing primary's flag.
        final boolean critical = CriticalHitResolver.isCriticalShot(
                primary, eye, aim, primaryHitPoint, RuntimeSupport.WEAPON_RANGE);
        // 2026-12-20 10:42 task-40: critical = 1.5x base damage, and that full
        // 1.5x damage ignores armor for every chained target; non-critical =
        // base damage with flat 1.8 armor. Gold is 1.5x too.
        final double damage = critical
                ? CombatRules.criticalDamage(type.getDamage(), rules) : type.getDamage();
        final long perGold = CombatRules.hitGold(type.getHitGold(), critical, false);
        final Map<UUID, HitAccumulator> hits = new LinkedHashMap<>();
        // 2026-12-20 task-47: round-robin rotation over the living candidates
        // plus a distinct-target kill ledger (a target dying on a bounce is
        // removed from the rotation and counted once).
        // 2026-12-22 user rule: a single unit may absorb at most 2 (base) /
        // 3 (Ultimate) Zapper hits per trigger pull. The total 4 / 5 hit budget
        // is unchanged for multi-target volleys; with too few targets the
        // rotation simply runs dry once each survivor is capped.
        final ChainLightningRules.BounceRotation rotation = new ChainLightningRules.BounceRotation(
                pool.size(), ChainLightningRules.maxHitsPerTarget(type, rules.zapperRepeatHits()));
        final ChainLightningRules.KillLedger kills = new ChainLightningRules.KillLedger();
        long totalGold = 0L;
        boolean anyInstaKill = false;
        Location previous = eye.clone();
        int delivered = 0;
        while (delivered < totalHits) {
            if (ctx.session() == null || ctx.session().getPhase() != GamePhase.RUNNING) {
                break;
            }
            final int poolIndex = rotation.next();
            if (poolIndex < 0) {
                break; // no living candidate left to bounce to
            }
            final LivingEntity target = pool.get(poolIndex);
            if (!target.isValid() || target.isDead() || target.getHealth() <= 0.0) {
                // Died before its turn: strike it from the rotation and try the next one.
                rotation.remove(poolIndex);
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
            //
            // 2026-12-21 19:4x user feedback ("对于4个以下目标的弹射弹到同一个
            // 怪物貌似会丢伤害"): all bounces of one trigger pull happen in the
            // SAME tick. After the first target.damage(...) vanilla leaves the
            // mob with ~20 hurt-invulnerability ticks and lastHurt == our
            // amount, so every later same-tick hit with amount <= lastHurt is
            // dropped (A A A A / A B A B only landed the first hit on each
            // target). Clear the hurt cooldown right before every bounce so
            // each of the 4 / 5 segments deals its full damage (same reset the
            // Chagluglu ink and Guardian laser paths use before target.damage).
            // The central RuntimeSupport.damageZombieFromSession now also
            // sends the bundled `zombiesaa:weapon` damage type (listed in
            // #minecraft:bypasses_cooldown) so all weapon hits skip the hurt
            // cooldown; this local reset keeps the Zapper's own guarantee and
            // is what the invulnerability-modelling M3 fake test pins down.
            target.setNoDamageTicks(0);
            ctx.damageZombieFromSession(target, player, damage,
                    CombatRules.armorBypassDamage(damage, critical, rules));
            final boolean killed = !target.isValid() || target.isDead() || target.getHealth() <= 0.0;
            if (killed) {
                // Dead targets leave the rotation immediately: later bounces go
                // to the remaining living candidates (or stop when none is left).
                rotation.remove(poolIndex);
                kills.recordKill(target.getUniqueId());
            } else {
                rotation.recordHit(poolIndex);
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
            ctx.drawParticleLine(previous, center, 0.42, Particle.ENCHANTED_HIT);
            ctx.spawnImpactParticles(type, center, true);
            previous = center;
            delivered++;
        }
        // Distinct targets killed by this trigger pull (each target dies at most
        // once, so repeated bounces never count the same kill twice).
        final int killCount = kills.killCount();
        if (!hits.isEmpty()) {
            // 2026-12-20 task-47: same ENTITY_LIGHTNING_BOLT_IMPACT (0.55 / 1.35)
            // through the context so the behavior stays pure-test friendly.
            ctx.playChainLightningSound(primaryLocation);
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
