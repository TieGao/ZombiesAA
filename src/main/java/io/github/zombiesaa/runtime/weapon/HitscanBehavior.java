package io.github.zombiesaa.runtime.weapon;
import io.github.zombiesaa.weapon.*;
import io.github.zombiesaa.core.content.ElderGunRules;
import io.github.zombiesaa.core.content.NailGunRules;
import io.github.zombiesaa.core.content.RailGunRules;
import io.github.zombiesaa.core.content.WeaponFamily;
import io.github.zombiesaa.core.content.WeaponType;
import io.github.zombiesaa.core.content.ZombieSoakerRules;

import io.github.zombiesaa.core.session.CombatRules;
import io.github.zombiesaa.core.session.GamePhase;
import io.github.zombiesaa.core.session.GamePlayer;
import io.github.zombiesaa.core.session.GameplayOptions;
import io.github.zombiesaa.core.session.WeaponState;
import io.github.zombiesaa.runtime.RuntimeSupport.HitAccumulator;
import io.github.zombiesaa.runtime.RuntimeSupport.PelletTrace;
import io.github.zombiesaa.runtime.RuntimeSupport.TrackedZombie;
import io.github.zombiesaa.zombie.ZombieTags;
import org.bukkit.Location;
import org.bukkit.Sound;
import org.bukkit.entity.Entity;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Player;
import org.bukkit.scheduler.BukkitTask;
import org.bukkit.util.Vector;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ThreadLocalRandom;

import static io.github.zombiesaa.runtime.RuntimeSupport.WEAPON_RANGE;

/**
 * HITSCAN: one precise crosshair ray per trigger pull (Pistol, Rifle, Gold
 * Digger, Ultimate Rifle and their forms). These weapons have no spread, so
 * the projectile's own launch direction IS the aim vector; a shot whose
 * direction points upward by at least {@link CombatRules#CRIT_MIN_AIM_Y} is a
 * critical hit: 1.5x damage (base × 1.5) that ignores armor, and 1.5x hit
 * gold (2026-12-20 10:42 task-40).
 * (2026-12-20: critical is defined on the projectile's own post-spread
 * direction; for zero-spread weapons direction.y == aim.y.)
 * <p>2026-12-24 low-target headshot fix: a shot landing in the head region of
 * a short / low mob (e.g. a baby zombie) also crits even though hitting it
 * requires aiming downward from the player's eye height.</p>
 *
 * <p>P7 R7-02 Sniper penetration: the map-only {@code WeaponFamily.SNIPER}
 * forms resolve up to {@code SNIPER_PIERCE_TARGETS} (2) live targets along
 * the same ray, nearest first. Every pierced target is processed exactly like
 * a primary hit (own critical roll, damage, hit gold, bullet effects, hit
 * accumulator); the block/wall limits still bound the ray, so a wall behind
 * the first target stops the penetration. All AA families keep the original
 * single-target trace unchanged.</p>
 *
 * <p>Elder Gun (map-only Standard30 Lucky Chest beam) uses the same piercing
 * ray walk with an unlimited target limit ({@link ElderGunRules#UNLIMITED_PIERCE_TARGETS}).
 * Every surviving target it strikes is additionally stunned by
 * {@link WeaponContext#applyStun(LivingEntity, long)}; all other families
 * never call that hook.</p>
 */
public final class HitscanBehavior implements WeaponBehavior {
    @Override
    public void fire(final WeaponContext ctx, final Player player, final GamePlayer gp,
                     final WeaponType type, final Location eye, final Vector aim,
                     final Location muzzle, final long now, final int firedRounds) {
        fireSingleHitscan(ctx, player, gp, type, eye, aim, muzzle, now);

        // Gold Digger V Overclock burst & 50% free bonus shot mechanics:
        // - OC I: 50% chance free 2nd shot (0 extra ammo)
        // - OC II: guaranteed 2nd shot (1 extra ammo) + 50% chance free 3rd shot
        // - OC III: guaranteed 2nd & 3rd shot (2 extra ammo) + 50% chance free 4th shot
        if (type == WeaponType.GOLD_DIGGER_V && gp != null) {
            final WeaponState st = gp.getWeaponForSlot(player.getInventory().getHeldItemSlot(), type);
            final int oc = st == null ? 0 : st.getOverclockLevel();
            if (oc > 0) {
                final int paidFollowups = oc == 1 ? 0 : (oc == 2 ? 1 : 2);
                final boolean freeBonus = ThreadLocalRandom.current().nextBoolean();
                final int totalFollowups = paidFollowups + (freeBonus ? 1 : 0);
                if (totalFollowups > 0) {
                    final UUID playerId = player.getUniqueId();
                    if (!ctx.beginBurst(playerId)) {
                        return;
                    }
                    final int[] step = {0};
                    final BukkitTask[] holder = new BukkitTask[1];
                    holder[0] = ctx.scheduleBurst(() -> {
                        if (!MultiHitscanBehavior.shouldContinueBurst(
                                ctx.session() != null && ctx.session().getPhase() == GamePhase.RUNNING,
                                ctx.isCleaningUp(), player.isOnline(), gp.isDowned())) {
                            ctx.cancelBurstTask(holder[0]);
                            ctx.endBurst(playerId);
                            return;
                        }
                        step[0]++;
                        final WeaponState cur = st;
                        final boolean consumes = step[0] <= paidFollowups;
                        if (consumes && (cur == null || cur.consumeAmmo(1, !gp.isInfiniteAmmoMode()) != 1)) {
                            ctx.cancelBurstTask(holder[0]);
                            ctx.endBurst(playerId);
                            ctx.autoReloadAfterEmpty(player, gp, type);
                            return;
                        }
                        final Location e2 = player.getEyeLocation();
                        final Vector a2 = e2.getDirection().normalize();
                        final Location m2 = e2.clone().add(a2.clone().multiply(0.75));
                        ctx.playGunSound(player, e2, type,
                                BurstSoundRules.burstVolumeScale(step[0] + 1),
                                BurstSoundRules.burstPitchScale(step[0] + 1));
                        ctx.spawnMuzzleEffect(m2, a2, type);
                        fireSingleHitscan(ctx, player, gp, type, e2, a2, m2, System.currentTimeMillis());
                        if (step[0] >= totalFollowups) {
                            ctx.cancelBurstTask(holder[0]);
                            ctx.endBurst(playerId);
                            if (cur != null && cur.getAmmoInMagazine() <= 0) {
                                ctx.autoReloadAfterEmpty(player, gp, type);
                            }
                        }
                    });
                }
            }
        }
    }

    private void fireSingleHitscan(final WeaponContext ctx, final Player player, final GamePlayer gp,
                                   final WeaponType type, final Location eye, final Vector aim,
                                   final Location muzzle, final long now) {
        final boolean elder = type.getFamily() == WeaponFamily.ELDER_GUN;
        final boolean soaker = type.getFamily() == WeaponFamily.ZOMBIE_SOAKER;
        final boolean blowDart = type.getFamily() == WeaponFamily.BLOW_DART;
        final boolean nailGun = type.getFamily() == WeaponFamily.NAIL_GUN;
        final boolean railGun = type.getFamily() == WeaponFamily.RAIL_GUN;
        final double hitRange = nailGun ? NailGunRules.EFFECTIVE_RANGE : WEAPON_RANGE;
        final boolean piercing = type.getFamily() == WeaponFamily.SNIPER || elder || railGun;
        final List<PelletTrace> traces = railGun
                ? ctx.tracePelletPiercing(eye, aim, RailGunRules.PIERCE_TARGET_LIMIT)
                : elder
                ? ctx.tracePelletPiercing(eye, aim, ElderGunRules.UNLIMITED_PIERCE_TARGETS)
                : piercing ? ctx.tracePelletPiercing(eye, aim)
                : List.of(ctx.tracePellet(eye, aim, hitRange));
        final Map<UUID, HitAccumulator> hits = new LinkedHashMap<>();
        // Zero-spread weapon: the projectile's own direction equals the aim
        // vector, so aim.getY() IS the projectile direction's y (2026-12-20
        // critical follows the projectile's own launch direction). Inside
        // the hit branch it is OR'd with the low-target headshot rule.
        boolean critical = CombatRules.isCriticalShot(aim.getY());
        boolean anyCritical = critical;
        final GameplayOptions rules = ctx.gameplayOptions();
        long shotGold = 0L;
        int killCount = 0;
        boolean instaKillHit = false;
        boolean anyEntityHit = false;
        for (final PelletTrace trace : traces) {
            final Entity hitEntity = trace.entityHit() == null ? null : trace.entityHit().getHitEntity();
            if (hitEntity instanceof LivingEntity target && target.isValid()
                    && !target.isDead() && target.getHealth() > 0.0) {
                anyEntityHit = true;
                critical = CriticalHitResolver.isCriticalShot(target, eye, aim,
                        trace.endpoint(), hitRange);
                anyCritical |= critical;
                // 2026-12-20 10:42 task-40: a critical hit deals 1.5x base damage and
                // that full 1.5x damage ignores armor; non-critical hits take the flat
                // 1.8 armor. Gold is 1.5x too.
                final long baseGold = CombatRules.hitGold(type.getHitGold(), critical, false, rules);
                final UUID targetId = target.getUniqueId();
                final TrackedZombie tracked = ctx.zombies().get(targetId);
                final String targetName = tracked == null ? target.getName() : tracked.kind().displayName();
                // Zombie Soaker: 3x (base) / 4x (Ultimate) damage vs fire-type
                // targets only. The fire multiplier applies BEFORE the normal
                // crit multiplication; hit gold stays the published 5 and is
                // not multiplied by the elemental bonus.
                final boolean fireTarget = soaker && ZombieSoakerRules.isFireTarget(
                        tracked == null ? null : tracked.kind(),
                        ZombieTags.profileIdFromTags(target.getScoreboardTags()));
                final double baseDamage = railGun
                        ? RailGunRules.volleyDamage(type)
                        : soaker ? ZombieSoakerRules.damageAgainst(type, fireTarget) : type.getDamage();
                final double damage = critical
                        ? CombatRules.criticalDamage(baseDamage, rules) : baseDamage;
                // 2026-12-19 Insta Kill: every hit is lethal and pays the flat +50
                // kill reward (awarded + announced inside damageZombieFromSession)
                // instead of this weapon's per-hit / critical hit gold.
                // G-06 (2026-12-20): target-aware — an immune target (Ghast /
                // Giants / Bosses, instaKill == false) keeps its normal per-hit /
                // critical hit gold even while Insta Kill is active.
                final boolean instaKill = ctx.instaKillActiveFor(target, now);
                final long gold = ctx.awardHitGold(player, target, baseGold, now);
                // Critical: the full 1.5x critical damage bypasses armor (flat 1.8
                // armor + Mega Magma 90); non-critical: 0 bypass, flat armor applies.
                ctx.damageZombieFromSession(target, player, damage,
                        CombatRules.armorBypassDamage(damage, critical, rules));
                final boolean killed = !target.isValid() || target.isDead() || target.getHealth() <= 0.0;
                if (!killed) {
                    ctx.applyBulletEffects(target, gp, type, now);
                    if (elder) {
                        ctx.applyStun(target, now);
                    }
                    if (blowDart) {
                        ctx.applyBlowDartEffects(player, target, now);
                    }
                }
                instaKillHit |= instaKill;
                final HitAccumulator acc = new HitAccumulator(targetName);
                acc.damage = damage;
                acc.gold = gold;
                acc.pelletsHit = 1;
                acc.projectilesHit = 1;
                acc.killed = killed;
                acc.critical = critical;
                hits.put(targetId, acc);
                shotGold += gold;
                if (killed) {
                    killCount++;
                }
                ctx.spawnImpactParticles(type, trace.endpoint(), true);
            } else if (trace.entityHit() == null && trace.blockHit() != null
                    && trace.blockHit().getHitPosition() != null
                    && trace.blockDistance() > 0.3) {
                ctx.spawnImpactParticles(type, trace.endpoint(), false);
                player.playSound(trace.endpoint(), Sound.BLOCK_STONE_HIT, 0.4f, 1.8f);
            }
        }
        final Location endpoint = traces.get(traces.size() - 1).endpoint();
        ctx.drawWeaponTracer(type, muzzle, endpoint, 0.65);
        if (!hits.isEmpty()) {
            if (killCount < hits.size()) {
                ctx.playHitSound(player, type, anyCritical);
            }
            // Insta Kill kills already printed their own "+50 Gold" line; never
            // follow them with "+0 Gold" or a "(Critical Hit)" tag.
            if (!instaKillHit) {
                ctx.goldFeedback(player, shotGold, anyCritical);
            }
        }
        ShotStats.record(ctx, player, anyEntityHit, anyCritical);
    }
}
