package io.github.zombiesaa.runtime.weapon;
import io.github.zombiesaa.weapon.*;
import io.github.zombiesaa.core.content.WeaponType;

import io.github.zombiesaa.core.session.CombatRules;
import io.github.zombiesaa.core.session.GamePlayer;
import io.github.zombiesaa.core.session.GameplayOptions;
import io.github.zombiesaa.runtime.RuntimeSupport.PelletTrace;
import io.github.zombiesaa.runtime.RuntimeSupport.ShotgunTarget;
import io.github.zombiesaa.runtime.RuntimeSupport.TrackedZombie;
import io.github.zombiesaa.core.session.ShotgunPelletLedger;
import io.github.zombiesaa.core.session.ShotgunPelletLedger.TargetHit;
import org.bukkit.Location;
import org.bukkit.Particle;
import org.bukkit.Sound;
import org.bukkit.entity.Entity;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Player;
import org.bukkit.util.Vector;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import static io.github.zombiesaa.runtime.RuntimeSupport.SHOTGUN_RANGE;
import static io.github.zombiesaa.runtime.RuntimeSupport.SHOTGUN_PELLET_HITBOX;

/**
 * SHOTGUN_PELLETS: Shotgun / Ultimate Shotgun / Double Barrel Shotgun.
 *
 * <p><b>AOE blast (restored 2026-12-19 20:2x after "霰弹枪 AOE 不对 貌似被大砍了"
 * and "正面面对怪物的伤害大幅度降低了 只有从顶部打伤害才最多"):</b> every live
 * zombie inside a frontal cone of {@code getSpreadDegrees()} half-angle
 * (18° Shotgun / 14° DBSG, {@code [remake]}) and {@link SHOTGUN_RANGE} blocks
 * with line of sight is part of the blast. All pellets are distributed over
 * those targets — every target gets at least one pellet, the remainder goes to
 * the targets nearest the aim — so a point-blank head-on blast hits with the
 * full pellet count instead of losing pellets to the floor/ground angle.</p>
 *
 * <p><b>Per-pellet settlement (2026-12-19 18:0x user feedback, kept):</b>
 * each assigned pellet pays its hit gold and deals its damage individually; a
 * {@link ShotgunPelletLedger} tracks the target's projected HP, so pellets that
 * would land on a zombie already killed by the same trigger pull are void (no
 * damage, no gold — an ambushed 20 HP alien pays 5 pellets, not 10). Each
 * target's accumulated damage is applied once after the whole trigger pull, so
 * a target is never knocked back more than once.</p>
 *
 * <p><b>Per-pellet critical hits (2026-12-20 user feedback):</b> "暴击应当改成
 * 随子弹发射角度暴击 而不是指针；原作中 霰弹枪是可以打出暴击+非暴击的伤害的".
 * There is no whole-shot critical flag: every pellet samples its own spread
 * direction ({@code ctx.coneDirection(aim, spread)}) and rolls its own
 * critical / hit gold from that direction's y component
 * ({@link CombatRules#isCriticalShot(double)}, {@link CombatRules#pelletDamageFor},
 * {@link CombatRules#pelletHitGoldFor}; 0.03 threshold unchanged). 2026-12-20
 * 10:42 task-40 original mechanics: a critical pellet deals 1.5x base damage
 * (Shotgun 4.5 → 6.75, DBSG 7 → 10.5) and that full 1.5x damage IGNORES ARMOR;
 * gold is 1.5x too. One trigger pull can therefore land both critical and
 * non-critical pellets, mixing e.g. {@code +12 Gold (Critical Hit)} and
 * {@code +8 Gold} chat lines, and the damage dealt mixes full 1.5x bypass
 * pellets with flat-1.8-armor-reduced normal pellets. The final hit sound uses
 * the "any landed critical pellet" flag. The Insta Kill branch is unchanged: an
 * Insta Kill kill is never a critical, bypasses nothing (0), pays no
 * per-pellet gold, and pays the flat +50 once per dead zombie.</p>
 *
 * <p><b>2026-12-20 task-44 (impact/tracer at the real hit point):</b>
 * {@link ShotgunTarget#center()} is the hit point resolved by the bbox cone
 * query ({@code WeaponEffects.findConeTargets} / {@code ShotgunConeRules}) --
 * the exact crosshair-ray entry point when the aim ray enters the entity's
 * bounding box, otherwise the best-aligned bbox sample inside the blast. Both
 * the jittered tracers and the impact particles/smoke below use that resolved
 * point (recorded per target before damage is applied), instead of recomputing
 * {@code getHeight() * 0.55} from the zombie's location after it may already
 * have been knocked back or died. A shotgun aimed at a Giant's feet therefore
 * sparks at the feet. Pellet count, damage, critical rules and gold are
 * unchanged.</p>
 */
public final class ShotgunBehavior implements WeaponBehavior {
    @Override
    public void fire(final WeaponContext ctx, final Player player, final GamePlayer gp,
                     final WeaponType type, final Location eye, final Vector aim,
                     final Location muzzle, final long now, final int firedRounds) {
        final GameplayOptions rules = ctx.gameplayOptions();
        if (!rules.shotgunAutoAim()) {
            fireOfficialPelletRays(ctx, player, gp, type, eye, aim, muzzle, now, rules);
            return;
        }
        final List<ShotgunTarget> targets = ctx.findConeTargets(eye, aim, type.getSpreadDegrees(),
                SHOTGUN_RANGE, true);
        final int pellets = type.getPellets();
        final int usedTargets = Math.min(targets.size(), pellets);
        // 2026-12-20: no whole-shot critical flag any more. Each pellet rolls
        // its own spread direction; critical / damage / hit gold come from that
        // direction's y component (see the class Javadoc).
        final double coneRadians = Math.toRadians(type.getSpreadDegrees());
        if (usedTargets <= 0) {
            // No zombie inside the blast: draw the spread as misses through the
            // same bullet block trace, so barriers/incomplete blocks never
            // stop the visual ray or play a fake stone-hit sound.
            boolean blockSoundPlayed = false;
            for (int pellet = 0; pellet < pellets; pellet++) {
                final Vector direction = ctx.coneDirection(aim, coneRadians);
                final PelletTrace trace = ctx.tracePellet(
                        eye, direction, SHOTGUN_RANGE, SHOTGUN_PELLET_HITBOX);
                final Location endpoint = trace.endpoint();
                if (!blockSoundPlayed && trace.blockHit() != null) {
                    player.playSound(endpoint, Sound.BLOCK_STONE_HIT, 0.4f, 1.8f);
                    blockSoundPlayed = true;
                }
                ctx.drawWeaponTracer(type, muzzle, endpoint, 1.5);
            }
            ShotStats.record(ctx, player, false, false);
            return;
        }

        final int basePellets = pellets / usedTargets;
        final int extraPellets = pellets % usedTargets;
        // The runtime applies the neutral base multiplier and, when enabled,
        // the player's ULTIMATE PERK when damage is actually settled. The
        // pellet ledger has to project the same amplified damage or it would
        // count pellets that land after the target would already be dead. Keep
        // raw totals in parallel: damageZombieFromSession scales those once.
        final double outgoingDamageScale = gp == null || ctx.session() == null
                ? 1.0 : ctx.session().getOutgoingDamageMultiplier(gp.getUuid());
        final ShotgunPelletLedger ledger = new ShotgunPelletLedger();
        final Map<UUID, LivingEntity> hitEntities = new LinkedHashMap<>();
        // 2026-12-20 task-44: actual hit point per target (ShotgunTarget.center()),
        // used for tracers and for the impact particles/smoke after settlement.
        final Map<UUID, Location> hitPoints = new LinkedHashMap<>();
        // Raw (pre-multiplier) landed totals. The critical share passed to
        // damageZombieFromSession must be in the same pre-multiplier unit as
        // its damage argument; that method amplifies both by the same factor.
        final Map<UUID, Double> rawDamageByTarget = new LinkedHashMap<>();
        final Map<UUID, Double> rawCritBypassByTarget = new LinkedHashMap<>();
        // Any LANDED critical pellet in this trigger pull: only used as the
        // critical flag of the final hit sound (played when a target survived).
        boolean anyCrit = false;
        for (int i = 0; i < usedTargets; i++) {
            final ShotgunTarget target = targets.get(i);
            final LivingEntity zombie = target.entity();
            if (!zombie.isValid() || zombie.isDead() || zombie.getHealth() <= 0.0) {
                continue;
            }
            final Location hitPoint = resolvedHitPoint(target);
            final int assigned = basePellets + (i < extraPellets ? 1 : 0);
            // 2026-12-19 Insta Kill: the first pellet that lands is already
            // lethal (damageZombieFromSession boosts it to health + 1000), so
            // only that one pellet is settled on this target -- the remaining
            // assigned pellets are void straight away (no damage, no gold, no
            // "+0 Gold" line). The ledger projects the kill with the boosted
            // damage so its bookkeeping matches what actually happens, and the
            // flat +50 reward is credited + announced once per dead zombie by
            // damageZombieFromSession below (one message per zombie, never one
            // per pellet).
            if (ctx.instaKillActiveFor(zombie, now)) {
                final double instaKillDamage = zombie.getHealth() + 1_000.0;
                if (!ledger.recordHit(zombie.getUniqueId(), target.name(), zombie.getHealth(),
                        instaKillDamage, 0L)) {
                    continue; // already settled for this trigger pull
                }
                rawDamageByTarget.merge(zombie.getUniqueId(), instaKillDamage, Double::sum);
                hitEntities.putIfAbsent(zombie.getUniqueId(), zombie);
                hitPoints.putIfAbsent(zombie.getUniqueId(), hitPoint);
                // A single jittered tracer for the pellet that landed the kill.
                ctx.drawWeaponTracer(type, muzzle,
                        ctx.jitter(hitPoint, 0.18), 1.1);
                continue;
            }
            for (int pellet = 0; pellet < assigned; pellet++) {
                // Per-pellet launch direction after the shotgun's spread: THIS
                // pellet's y component decides whether it is critical — i.e.
                // its damage (1.5x), its armor bypass (that full 1.5x) and its
                // hit gold (1.5x). A single trigger pull can mix critical and
                // non-critical pellets.
                final Vector direction = ctx.coneDirection(aim, coneRadians);
                final double directionY = direction.getY();
                // 2026-12-24 stacked crit: only spread directions whose own ray
                // crosses the target's real box use its head / slime-above-center
                // position, so one cone blast still mixes crit and non-crit.
                final boolean pelletCritical = CriticalHitResolver.isCriticalAlongRay(
                        zombie, eye, direction, SHOTGUN_RANGE);
                final double pelletDamage = pelletCritical
                        ? CombatRules.criticalDamage(type.getDamage(), rules) : type.getDamage();
                final long pelletGold = CombatRules.hitGold(type.getHitGold(), pelletCritical, false, rules);
                final double pelletBypass = CombatRules.armorBypassDamage(
                        pelletDamage, pelletCritical, rules);
                if (!ledger.recordHit(zombie.getUniqueId(), target.name(), zombie.getHealth(),
                        pelletDamage * outgoingDamageScale, pelletGold)) {
                    break; // this trigger pull already killed the target: later pellets are void
                }
                rawDamageByTarget.merge(zombie.getUniqueId(), pelletDamage, Double::sum);
                hitEntities.putIfAbsent(zombie.getUniqueId(), zombie);
                hitPoints.putIfAbsent(zombie.getUniqueId(), hitPoint);
                anyCrit |= pelletCritical;
                if (pelletBypass > 0.0) {
                    // Only LANDED (recordHit == true) critical pellets add to the
                    // raw armor-bypassing share; settlement amplifies it once.
                    rawCritBypassByTarget.merge(zombie.getUniqueId(), pelletBypass, Double::sum);
                }
                // 2026-12-19 feedback: every landed pellet pays its own hit gold
                // and posts its own tellraw "+8 Gold" / "+12 Gold (Critical Hit)"
                // line (chat patchers stack them); pellets voided after a kill
                // pay/say nothing. 2026-12-20: the amount and the critical tag
                // come from THIS pellet's own direction, so the lines of one
                // blast can mix critical and non-critical values.
                // G-06 (2026-12-20): target-aware — the Insta-Kill-eligible
                // branch above is skipped for immune targets (Ghast / Giants /
                // Bosses), and this pellet then pays the normal per-pellet gold
                // even while Insta Kill is active.
                final long gold = ctx.awardHitGold(player, zombie, pelletGold, now);
                ctx.goldFeedback(player, gold, pelletCritical);
                // Each landed pellet gets a short jittered tracer towards the target.
                ctx.drawWeaponTracer(type, muzzle,
                        ctx.jitter(hitPoint, 0.18), 1.1);
            }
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
            // 2026-12-20 10:42 task-40: pass this target's landed-critical
            // bypass share (the 1.5x crit pellet damage; 0 if none landed)
            // alongside the ledger's total damage. Critical pellets ignore
            // armor; normal pellets keep the flat 1.8 armor reduction; the
            // 90-armor Mega Magma layer uses the same split.
            ctx.damageZombieFromSession(zombie, player,
                    rawDamageByTarget.getOrDefault(hit.id(), 0.0),
                    rawCritBypassByTarget.getOrDefault(hit.id(), 0.0));
            final boolean dead = !zombie.isValid() || zombie.isDead() || zombie.getHealth() <= 0.0;
            if (!dead) {
                ctx.applyBulletEffects(zombie, gp, type, now);
                anySurvivor = true;
            }
            // 2026-12-20 task-44: impact at the actual resolved hit point (feet
            // for a Giant aimed at its feet), not at 55 % of the body or at the
            // zombie's post-damage location.
            Location impact = hitPoints.get(hit.id());
            if (impact == null) {
                impact = zombie.getLocation().clone()
                        .add(0.0, zombie.getHeight() * 0.55, 0.0);
            }
            impact = impact.clone();
            ctx.spawnImpactParticles(type, impact, true);
            ctx.activeWorld().spawnParticle(Particle.SMOKE, impact, 6, 0.22, 0.28, 0.22, 0.02);
        }
        if (anySurvivor) {
            // Critical hit sound only when at least one LANDED pellet was
            // critical (and at least one target survived, as before).
            ctx.playHitSound(player, type, anyCrit);
        }
        ShotStats.record(ctx, player, !ledger.isEmpty(), anyCrit);
    }

    /**
     * Official/non-auto-targeting path: every pellet is an independent ray
     * inside the weapon's spread cone. Only pellets whose ray hits a live
     * zombie settle damage/gold; the pellet ledger still voids hits after the
     * target would already have died from this trigger pull.
     */
    private void fireOfficialPelletRays(final WeaponContext ctx, final Player player,
                                        final GamePlayer gp, final WeaponType type,
                                        final Location eye, final Vector aim,
                                        final Location muzzle, final long now,
                                        final GameplayOptions rules) {
        final int pellets = type.getPellets();
        final double coneRadians = Math.toRadians(type.getSpreadDegrees());
        final double outgoingDamageScale = gp == null || ctx.session() == null
                ? 1.0 : ctx.session().getOutgoingDamageMultiplier(gp.getUuid());
        final ShotgunPelletLedger ledger = new ShotgunPelletLedger();
        final Map<UUID, LivingEntity> hitEntities = new LinkedHashMap<>();
        final Map<UUID, Location> hitPoints = new LinkedHashMap<>();
        final Map<UUID, Double> rawDamageByTarget = new LinkedHashMap<>();
        final Map<UUID, Double> rawCritBypassByTarget = new LinkedHashMap<>();
        boolean anyCrit = false;
        boolean blockSoundPlayed = false;

        for (int pellet = 0; pellet < pellets; pellet++) {
            final Vector direction = ctx.coneDirection(aim, coneRadians);
            final PelletTrace trace = ctx.tracePellet(
                    eye, direction, SHOTGUN_RANGE, SHOTGUN_PELLET_HITBOX);
            final Entity entityHit = trace.entityHit() == null ? null : trace.entityHit().getHitEntity();
            if (entityHit instanceof LivingEntity target && target.isValid()
                    && !target.isDead() && target.getHealth() > 0.0) {
                final TrackedZombie tracked = ctx.zombies().get(target.getUniqueId());
                final String targetName = tracked == null ? target.getName() : tracked.kind().displayName();
                final Location hitPoint = trace.endpoint() == null
                        ? target.getLocation().clone().add(0.0, target.getHeight() * 0.55, 0.0)
                        : trace.endpoint().clone();
                if (ctx.instaKillActiveFor(target, now)) {
                    final double instaKillDamage = target.getHealth() + 1_000.0;
                    if (ledger.recordHit(target.getUniqueId(), targetName, target.getHealth(),
                            instaKillDamage, 0L)) {
                        rawDamageByTarget.merge(target.getUniqueId(), instaKillDamage, Double::sum);
                        hitEntities.putIfAbsent(target.getUniqueId(), target);
                        hitPoints.putIfAbsent(target.getUniqueId(), hitPoint);
                    }
                } else {
                    // 2026-12-24 stacked crit: per-pellet ray crits on upward direction,
                    // head-region hit (any height) or slime above-center hit.
                    final boolean pelletCritical = CriticalHitResolver.isCriticalShot(
                            target, eye, direction, hitPoint, SHOTGUN_RANGE);
                    final double pelletDamage = pelletCritical
                            ? CombatRules.criticalDamage(type.getDamage(), rules) : type.getDamage();
                    final long pelletGold = CombatRules.hitGold(type.getHitGold(), pelletCritical, false, rules);
                    if (ledger.recordHit(target.getUniqueId(), targetName, target.getHealth(),
                            pelletDamage * outgoingDamageScale, pelletGold)) {
                        rawDamageByTarget.merge(target.getUniqueId(), pelletDamage, Double::sum);
                        hitEntities.putIfAbsent(target.getUniqueId(), target);
                        hitPoints.putIfAbsent(target.getUniqueId(), hitPoint);
                        anyCrit |= pelletCritical;
                        final double pelletBypass = CombatRules.armorBypassDamage(
                                pelletDamage, pelletCritical, rules);
                        if (pelletBypass > 0.0) {
                            rawCritBypassByTarget.merge(target.getUniqueId(), pelletBypass, Double::sum);
                        }
                        final long gold = ctx.awardHitGold(player, target, pelletGold, now);
                        ctx.goldFeedback(player, gold, pelletCritical);
                    }
                }
            } else if (!blockSoundPlayed && trace.blockHit() != null
                    && trace.blockDistance() > 0.3) {
                player.playSound(trace.endpoint(), Sound.BLOCK_STONE_HIT, 0.4f, 1.8f);
                blockSoundPlayed = true;
            }
            ctx.drawWeaponTracer(type, muzzle, trace.endpoint(), 1.5);
        }
        if (ledger.isEmpty()) {
            ShotStats.record(ctx, player, false, false);
            return;
        }
        boolean anySurvivor = false;
        for (final TargetHit hit : ledger.targets()) {
            final LivingEntity zombie = hitEntities.get(hit.id());
            if (zombie == null) {
                continue;
            }
            ctx.damageZombieFromSession(zombie, player,
                    rawDamageByTarget.getOrDefault(hit.id(), 0.0),
                    rawCritBypassByTarget.getOrDefault(hit.id(), 0.0));
            final boolean dead = !zombie.isValid() || zombie.isDead() || zombie.getHealth() <= 0.0;
            if (!dead) {
                ctx.applyBulletEffects(zombie, gp, type, now);
                anySurvivor = true;
            }
            Location impact = hitPoints.get(hit.id());
            if (impact == null) {
                impact = zombie.getLocation().clone()
                        .add(0.0, zombie.getHeight() * 0.55, 0.0);
            }
            impact = impact.clone();
            ctx.spawnImpactParticles(type, impact, true);
            ctx.activeWorld().spawnParticle(Particle.SMOKE, impact, 6, 0.22, 0.28, 0.22, 0.02);
        }
        if (anySurvivor) {
            ctx.playHitSound(player, type, anyCrit);
        }
        ShotStats.record(ctx, player, true, anyCrit);
    }

    /**
     * Actual hit point resolved by the bbox cone query; the 55 %-height torso
     * fallback only covers a legacy/synthetic target whose {@code center()} is
     * null.
     */
    private static Location resolvedHitPoint(final ShotgunTarget target) {
        final Location center = target.center();
        if (center != null) {
            return center.clone();
        }
        final LivingEntity zombie = target.entity();
        return zombie.getLocation().clone().add(0.0, zombie.getHeight() * 0.55, 0.0);
    }
}
