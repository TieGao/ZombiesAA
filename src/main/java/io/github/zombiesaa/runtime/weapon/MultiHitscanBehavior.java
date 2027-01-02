package io.github.zombiesaa.runtime.weapon;
import io.github.zombiesaa.weapon.*;
import io.github.zombiesaa.core.session.WeaponState;
import io.github.zombiesaa.core.content.WeaponType;

import io.github.zombiesaa.core.session.CombatRules;
import io.github.zombiesaa.core.session.GamePhase;
import io.github.zombiesaa.core.session.GamePlayer;
import io.github.zombiesaa.core.session.GameplayOptions;
import io.github.zombiesaa.runtime.RuntimeSupport.HitAccumulator;
import io.github.zombiesaa.runtime.RuntimeSupport.PelletTrace;
import io.github.zombiesaa.runtime.RuntimeSupport.TrackedZombie;
import org.bukkit.Location;
import org.bukkit.Sound;
import org.bukkit.entity.Entity;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Player;
import org.bukkit.scheduler.BukkitTask;
import org.bukkit.util.Vector;

import java.util.LinkedHashMap;
import java.util.Map;
import java.util.UUID;

/**
 * MULTI_HITSCAN: Ultimate Pistol's 2-round burst and the Rainbow Rifle's
 * 3-round (base) / 4-round (I-III) burst. One trigger pull starts the normal
 * weapon cooldown; the first projectile is already paid for by {@code tryFire},
 * and every follow-up projectile consumes exactly one magazine round at the
 * moment it fires (2026-12-19 user feedback: burst guns must lose ammunition
 * one round at a time, not the whole burst up front). Rounds are delivered one
 * per server tick (50 ms apart) so each one has its own tracer, muzzle flash,
 * sound and hit feedback. If the magazine empties mid-burst only the fired
 * projectiles are paid for and the normal auto-reload starts. Aim is re-read
 * for each follow-up round so the burst can track a moving crosshair.
 *
 * <p><b>2026-12-21 user feedback ("彩虹步枪切换走时 不会把连发全射完(原版中是会
 * 的)"):</b> the remaining rounds of a burst now <b>always finish</b> even after
 * the player switches to another hotbar slot (the original game completes the
 * burst). Previously the continuation task aborted as soon as the main-hand
 * item was no longer this exact {@link WeaponType}, so switching away cancelled
 * the last 1-3 rounds. The burst still stops early only when the session is no
 * longer RUNNING, cleanup started, the player left, they got downed, or the
 * magazine runs dry (then the normal auto-reload starts). See
 * {@link #shouldContinueBurst(boolean, boolean, boolean, boolean)}.</p>
 *
 * <p><b>Per-round critical (2026-12-20 user feedback):</b> each round's
 * critical flag comes from THAT round's own post-spread direction
 * ({@code direction.getY()}, see {@link CombatRules#isCriticalShot(double)}),
 * not from the crosshair aim. With the Rainbow Rifle's 2.5 degree spread some
 * rounds of a burst can be critical and others not; Ultimate Pistol has no
 * spread so its {@code direction == aim} and the result is unchanged.</p>
 */
public final class MultiHitscanBehavior implements WeaponBehavior {
    /**
     * Whether a started burst should keep delivering its remaining rounds on
     * this tick. 2026-12-21: a hotbar switch no longer aborts the burst (the
     * original game finishes the whole burst), so the held item / weapon type is
     * deliberately NOT part of this decision; only hard stops matter.
     *
     * @param sessionRunning session phase is {@code RUNNING}
     * @param cleaningUp     session cleanup in progress
     * @param online         player still online
     * @param downed         player is downed / dead for this round
     */
    public static boolean shouldContinueBurst(final boolean sessionRunning, final boolean cleaningUp,
                                              final boolean online, final boolean downed) {
        return sessionRunning && !cleaningUp && online && !downed;
    }

    @Override
    public void fire(final WeaponContext ctx, final Player player, final GamePlayer gp,
                     final WeaponType type, final Location eye, final Vector aim,
                     final Location muzzle, final long now, final int firedRounds) {
        final WeaponState ocState = gp == null ? null
                : gp.getWeaponForSlot(player.getInventory().getHeldItemSlot(), type);
        final int ocLevel = (type == WeaponType.RAINBOW_RIFLE_III && ocState != null) ? ocState.getOverclockLevel() : 0;
        // Rainbow Rifle Overclock III: 1-tick Gatling 5-way fan (-5, -2.5, 0, +2.5, +5 deg), side rays 50% DMG, consumes 3 ammo total.
        if (ocLevel >= 3 && gp != null && ocState != null) {
            ocState.consumeAmmo(2, !gp.isInfiniteAmmoMode());
            final double[] fanAngles = {-5.0, -2.5, 0.0, 2.5, 5.0};
            for (final double angleDeg : fanAngles) {
                final Vector dir = rotateHorizontal(aim, angleDeg);
                final double dmgScale = Math.abs(angleDeg) < 0.01 ? 1.0 : 0.5;
                fireSingleRay(ctx, player, gp, type, eye, dir, muzzle, now, dmgScale);
            }
            if (ocState.getAmmoInMagazine() <= 0) {
                ctx.autoReloadAfterEmpty(player, gp, type);
            }
            return;
        }
        // Rainbow Rifle Overclock II: inherits 4-round burst, each burst shot fires a 3-way symmetric fan
        // (-2.5, 0, +2.5 deg; center 100%, sides 50%) and consumes 2 ammo per burst shot.
        if (ocLevel == 2 && gp != null && ocState != null) {
            final UUID playerId = player.getUniqueId();
            if (!ctx.beginBurst(playerId)) {
                return;
            }
            final int shots = Math.max(1, type.getPellets());
            ocState.consumeAmmo(1, !gp.isInfiniteAmmoMode()); // +1 on top of tryFire's 1 = 2 ammo
            for (final double angleDeg : new double[]{-2.5, 0.0, 2.5}) {
                fireSingleRay(ctx, player, gp, type, eye, rotateHorizontal(aim, angleDeg), muzzle,
                        now, Math.abs(angleDeg) < 0.01 ? 1.0 : 0.5);
            }
            if (shots <= 1 || ocState.getAmmoInMagazine() <= 0) {
                ctx.endBurst(playerId);
                if (ocState.getAmmoInMagazine() <= 0) {
                    ctx.autoReloadAfterEmpty(player, gp, type);
                }
                return;
            }
            final int[] fired = {1};
            final BukkitTask[] holder = new BukkitTask[1];
            holder[0] = ctx.scheduleBurst(() -> {
                if (!shouldContinueBurst(
                        ctx.session() != null && ctx.session().getPhase() == GamePhase.RUNNING,
                        ctx.isCleaningUp(), player.isOnline(), gp.isDowned())) {
                    ctx.cancelBurstTask(holder[0]);
                    ctx.endBurst(playerId);
                    return;
                }
                final WeaponState st = ocState;
                if (st == null || st.consumeAmmo(2, !gp.isInfiniteAmmoMode()) <= 0) {
                    ctx.cancelBurstTask(holder[0]);
                    ctx.endBurst(playerId);
                    ctx.autoReloadAfterEmpty(player, gp, type);
                    return;
                }
                fired[0]++;
                final Location e2 = player.getEyeLocation();
                final Vector a2 = e2.getDirection().normalize();
                final Location m2 = e2.clone().add(a2.clone().multiply(0.75));
                ctx.playGunSound(player, e2, type,
                        BurstSoundRules.burstVolumeScale(fired[0]),
                        BurstSoundRules.burstPitchScale(fired[0]));
                ctx.spawnMuzzleEffect(m2, a2, type);
                final long shotNow = System.currentTimeMillis();
                for (final double angleDeg : new double[]{-2.5, 0.0, 2.5}) {
                    fireSingleRay(ctx, player, gp, type, e2, rotateHorizontal(a2, angleDeg), m2,
                            shotNow, Math.abs(angleDeg) < 0.01 ? 1.0 : 0.5);
                }
                if (fired[0] >= shots || st.getAmmoInMagazine() <= 0) {
                    ctx.cancelBurstTask(holder[0]);
                    ctx.endBurst(playerId);
                    if (st.getAmmoInMagazine() <= 0) {
                        ctx.autoReloadAfterEmpty(player, gp, type);
                    }
                }
            });
            return;
        }
        final UUID playerId = player.getUniqueId();
        if (!ctx.beginBurst(playerId)) {
            return;
        }
        final int shots = Math.max(1, type.getPellets());
        fireOneMultiProjectile(ctx, player, gp, type, now, 1, shots, true);
        if (shots <= 1) {
            ctx.endBurst(playerId);
            return;
        }
        final int[] fired = {1};
        final BukkitTask[] holder = new BukkitTask[1];
        final BukkitTask task = ctx.scheduleBurst(() -> {
            // 2026-12-21: a weapon switch must NOT cancel the burst — the
            // original game finishes all rounds. Only hard stops abort it.
            if (!shouldContinueBurst(
                    ctx.session() != null && ctx.session().getPhase() == GamePhase.RUNNING,
                    ctx.isCleaningUp(), player.isOnline(), gp.isDowned())) {
                ctx.cancelBurstTask(holder[0]);
                ctx.endBurst(playerId);
                return;
            }
            // 2026-12-19: one magazine round is consumed per projectile, right
            // before it fires. A dry magazine stops the burst and starts the
            // normal auto-reload (only the rounds actually fired are spent).
            final WeaponState state = ocState;
            if (state == null || state.consumeAmmo(1, !gp.isInfiniteAmmoMode()) != 1) {
                ctx.cancelBurstTask(holder[0]);
                ctx.endBurst(playerId);
                ctx.autoReloadAfterEmpty(player, gp, type);
                return;
            }
            fired[0]++;
            fireOneMultiProjectile(ctx, player, gp, type, System.currentTimeMillis(), fired[0], shots, false);
            if (fired[0] >= shots) {
                ctx.cancelBurstTask(holder[0]);
                ctx.endBurst(playerId);
                if (state.getAmmoInMagazine() <= 0) {
                    ctx.autoReloadAfterEmpty(player, gp, type);
                }
            }
        });
        holder[0] = task;
    }

    /**
     * One round of a multi-projectile burst. Independent hitscan trace through
     * the weapon's spread fan; each landed round pays its own hit gold and
     * shows its own hit feedback. Follow-up rounds also play a short shot
     * sound and muzzle flash.
     */
    private void fireOneMultiProjectile(final WeaponContext ctx, final Player player, final GamePlayer gp,
                                        final WeaponType type, final long now, final int shotIndex,
                                        final int shotTotal, final boolean firstShot) {
        if (ctx.session() == null || ctx.session().getPhase() != GamePhase.RUNNING || gp.isDowned()) {
            return;
        }
        final Location eye = player.getEyeLocation();
        final Vector aim = eye.getDirection().normalize();
        final Location muzzle = eye.clone().add(aim.clone().multiply(0.75));
        final Vector direction = type.getSpreadDegrees() > 0.0
                ? ctx.coneDirection(aim, Math.toRadians(type.getSpreadDegrees())) : aim;
        final PelletTrace trace = ctx.tracePellet(eye, direction);
        final Entity hitEntity = trace.entityHit() == null ? null : trace.entityHit().getHitEntity();
        final boolean shotHit = hitEntity instanceof LivingEntity shotTarget && shotTarget.isValid()
                && !shotTarget.isDead() && shotTarget.getHealth() > 0.0;
        boolean shotCritical = false;
        if (!firstShot) {
            // 2026-12-20 10:53 user feedback ("手枪超进化后 二连发应当有两次音效
            // 实机听感只有一次"): every follow-up round now plays the family
            // sound at FULL volume with a slightly lower pitch (BurstSoundRules),
            // so the two shots of one trigger pull are heard separately. The
            // rounds are also spaced 2 ticks (100 ms) apart — see
            // RuntimeSupport.MULTI_SHOT_BURST_TICKS.
            ctx.playGunSound(player, eye, type,
                    BurstSoundRules.burstVolumeScale(shotIndex),
                    BurstSoundRules.burstPitchScale(shotIndex));
            ctx.spawnMuzzleEffect(muzzle, direction, type);
        }
        if (hitEntity instanceof LivingEntity target && target.isValid()
                && !target.isDead() && target.getHealth() > 0.0) {
            // 2026-12-20: this round's critical follows THIS round's own launch
            // direction (after the spread fan), plus the 2026-12-24 low-target
            // head-region rule when this round lands in a short mob's head.
            final boolean critical = CriticalHitResolver.isCriticalShot(target, eye, direction,
                    trace.endpoint(), io.github.zombiesaa.runtime.RuntimeSupport.WEAPON_RANGE);
            shotCritical = critical;
            // 2026-12-20 10:42 task-40: critical = 1.5x base damage, and that full
            // 1.5x damage ignores armor; non-critical = base damage with flat 1.8
            // armor. Gold is 1.5x too.
            final GameplayOptions rules = ctx.gameplayOptions();
            final double damage = critical
                    ? CombatRules.criticalDamage(type.getDamage(), rules) : type.getDamage();
            final long perGold = CombatRules.hitGold(type.getHitGold(), critical, false, rules);
            final TrackedZombie tracked = ctx.zombies().get(target.getUniqueId());
            final String targetName = tracked == null ? target.getName() : tracked.kind().displayName();
            // 2026-12-19 Insta Kill: each projectile that kills a zombie pays the
            // flat +50 kill reward (credits + chat line come from the
            // centralized payout in damageZombieFromSession) rather than this
            // round's per-projectile / critical hit gold. Follow-up rounds that
            // trace a corpse do not reach this branch, so each dead zombie is
            // paid exactly once per burst.
            // G-06 (2026-12-20): target-aware — an immune target (Ghast /
            // Giants / Bosses, instaKill == false) keeps its normal per-hit /
            // critical hit gold even while Insta Kill is active.
            final boolean instaKill = ctx.instaKillActiveFor(target, now);
            final long gold = ctx.awardHitGold(player, target, perGold, now);
            // Critical round: the full 1.5x critical damage bypasses armor;
            // normal round: bypass 0, flat 1.8 armor applies.
            ctx.damageZombieFromSession(target, player, damage,
                    CombatRules.armorBypassDamage(damage, critical, rules));
            final boolean killed = !target.isValid() || target.isDead() || target.getHealth() <= 0.0;
            if (!killed) {
                ctx.applyBulletEffects(target, gp, type, now);
            }
            final HitAccumulator acc = new HitAccumulator(targetName);
            acc.damage = damage;
            acc.gold = gold;
            acc.projectilesHit = 1;
            acc.killed = killed;
            acc.critical = critical;
            final Map<UUID, HitAccumulator> one = new LinkedHashMap<>();
            one.put(target.getUniqueId(), acc);
            ctx.spawnImpactParticles(type, trace.endpoint(), true);
            if (!killed) {
                ctx.playHitSound(player, type, critical);
            }
            // Insta Kill kills printed their own "+50 Gold" line already; no
            // "+0 Gold" and no "(Critical Hit)" tag for them.
            if (!instaKill) {
                ctx.goldFeedback(player, gold, critical);
            }
        } else if (trace.blockHit() != null && trace.blockHit().getHitPosition() != null
                && trace.blockDistance() > 0.3) {
            ctx.spawnImpactParticles(type, trace.endpoint(), false);
            player.playSound(trace.endpoint(), Sound.BLOCK_STONE_HIT, 0.4f, 1.8f);
        }
        ctx.drawWeaponTracer(type, muzzle, trace.endpoint(), 0.65);
        ShotStats.record(ctx, player, shotHit, shotCritical);
    }

    private static Vector rotateHorizontal(final Vector aim, final double degrees) {
        if (Math.abs(degrees) < 1e-6) {
            return aim.clone().normalize();
        }
        final double rad = Math.toRadians(degrees);
        final double cos = Math.cos(rad);
        final double sin = Math.sin(rad);
        final double nx = aim.getX() * cos - aim.getZ() * sin;
        final double nz = aim.getX() * sin + aim.getZ() * cos;
        return new Vector(nx, aim.getY(), nz).normalize();
    }

    private void fireSingleRay(final WeaponContext ctx, final Player player, final GamePlayer gp,
                               final WeaponType type, final Location eye, final Vector direction,
                               final Location muzzle, final long now, final double damageScale) {
        final PelletTrace trace = ctx.tracePellet(eye, direction);
        final Entity hitEntity = trace.entityHit() == null ? null : trace.entityHit().getHitEntity();
        final boolean shotHit = hitEntity instanceof LivingEntity shotTarget && shotTarget.isValid()
                && !shotTarget.isDead() && shotTarget.getHealth() > 0.0;
        boolean shotCritical = false;
        if (hitEntity instanceof LivingEntity target && target.isValid()
                && !target.isDead() && target.getHealth() > 0.0) {
            final boolean critical = CriticalHitResolver.isCriticalShot(target, eye, direction,
                    trace.endpoint(), io.github.zombiesaa.runtime.RuntimeSupport.WEAPON_RANGE);
            shotCritical = critical;
            final GameplayOptions rules = ctx.gameplayOptions();
            final double baseDmg = type.getDamage() * damageScale;
            final double damage = critical ? CombatRules.criticalDamage(baseDmg, rules) : baseDmg;
            final long perGold = CombatRules.hitGold(type.getHitGold(), critical, false, rules);
            final boolean instaKill = ctx.instaKillActiveFor(target, now);
            final long gold = ctx.awardHitGold(player, target, perGold, now);
            ctx.damageZombieFromSession(target, player, damage,
                    CombatRules.armorBypassDamage(damage, critical, rules));
            final boolean killed = !target.isValid() || target.isDead() || target.getHealth() <= 0.0;
            if (!killed) {
                ctx.applyBulletEffects(target, gp, type, now);
                ctx.playHitSound(player, type, critical);
            }
            ctx.spawnImpactParticles(type, trace.endpoint(), true);
            if (!instaKill) {
                ctx.goldFeedback(player, gold, critical);
            }
        } else if (trace.blockHit() != null && trace.blockHit().getHitPosition() != null
                && trace.blockDistance() > 0.3) {
            ctx.spawnImpactParticles(type, trace.endpoint(), false);
            player.playSound(trace.endpoint(), Sound.BLOCK_STONE_HIT, 0.4f, 1.8f);
        }
        ctx.drawWeaponTracer(type, muzzle, trace.endpoint(), 0.65);
        ShotStats.record(ctx, player, shotHit, shotCritical);
    }
}
