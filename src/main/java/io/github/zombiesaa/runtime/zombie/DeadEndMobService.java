package io.github.zombiesaa.runtime.zombie;

import io.github.zombiesaa.core.content.ZombieKind;
import io.github.zombiesaa.map.MapDefinition;
import io.github.zombiesaa.map.BlockPos;
import io.github.zombiesaa.map.WindowDefinition;
import io.github.zombiesaa.runtime.GameManager;
import io.github.zombiesaa.runtime.RuntimeSupport.TrackedZombie;
import io.github.zombiesaa.zombie.DeadEndMobRules;
import io.github.zombiesaa.zombie.ZombieTags;
import org.bukkit.Bukkit;
import org.bukkit.GameMode;
import org.bukkit.Location;
import org.bukkit.Particle;
import org.bukkit.Sound;
import org.bukkit.World;
import org.bukkit.attribute.Attribute;
import org.bukkit.attribute.AttributeInstance;
import org.bukkit.block.Block;
import org.bukkit.entity.Arrow;
import org.bukkit.entity.Entity;
import org.bukkit.entity.Endermite;
import org.bukkit.entity.EntityType;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Player;
import org.bukkit.entity.Projectile;
import org.bukkit.entity.Silverfish;
import org.bukkit.entity.SmallFireball;
import org.bukkit.entity.Mob;
import org.bukkit.event.entity.CreatureSpawnEvent;
import org.bukkit.persistence.PersistentDataType;
import org.bukkit.FluidCollisionMode;
import org.bukkit.util.RayTraceResult;
import org.bukkit.util.Vector;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.logging.Level;

/**
 * Dead End profile behaviour driver (P7 R7-02).
 *
 * <p>Only runs on entities carrying a {@code zombiesaa_profile_<id>} scoreboard
 * tag, which {@link ZombieSpawnService} writes exclusively when the map's
 * {@code zombie-skins} override resolved a custom appearance. AA monsters
 * never carry that tag, so this service is a strict no-op on AA.</p>
 *
 * <p>Runs on the existing 1-tick {@code ZombieLifecycleService} timer (no new
 * Bukkit tasks) and is cleared from {@link ZombieLifecycleService#clearZombies()}.
 * Summons are registered in {@code host.zombies()} and counted with
 * {@code session().addRemainingZombies(...)} BEFORE the round-clear check, with
 * full rollback when the counter refuses, so they can never cause an early round
 * clear or become uncounted orphan monsters.</p>
 *
 * <p><b>Map-safety rule:</b> explosions are computed via
 * {@code host.damagePlayersAround(...)} (player-only, no block/fire damage) and
 * Inferno's "fire trail" is flame particles + a timed burn aura rather than
 * placed FIRE blocks, so no DE wooden build blocks can be burnt down.</p>
 */
public final class DeadEndMobService {
    /** [remake] Cap on live Silverfish spawned per Skelefish archer. */
    public static final int SILVERFISH_PER_ARCHER_CAP = 3;
    public static final double SILVERFISH_HP = 8.0;
    public static final double SILVERFISH_ATTACK = 1.0;
    private static final long INFERNO_TRAIL_DROP_INTERVAL_MILLIS = 250L;
    private static final int MAX_TRAIL_SPOTS = 48;

    private final GameManager host;
    private final Map<UUID, MobState> states = new HashMap<>();
    private final Map<UUID, Set<UUID>> ownedSummons = new HashMap<>();
    private final List<TrailSpot> trailSpots = new ArrayList<>();
    private final Set<UUID> liveFireballs = new HashSet<>();
    private long lastTrailDropAt;

    private static final class MobState {
        private long nextPrimaryAt;
        private long nextSummonAt;
        private long nextTrailDropAt;
        private int shotsLeft;
        private long nextShotAt;
        private long nextVolleyAt;
    }

    private record TrailSpot(UUID owner, Location location, long expiresAt) {
    }

    public DeadEndMobService(final GameManager host) {
        if (host == null) {
            throw new NullPointerException("host");
        }
        this.host = host;
    }

    /** Human-readable name for a DE profile, or null when not a DE profile. */
    public static String profileDisplayName(final String profileId) {
        if (!DeadEndMobRules.isProfileId(profileId)) {
            return null;
        }
        return switch (profileId) {
            case DeadEndMobRules.P_ZOMBIE -> "Zombie";
            case DeadEndMobRules.P_PIG_ZOMBIE -> "Pig Zombie";
            case DeadEndMobRules.P_ZOMBIE_WOLF -> "Zombie Wolf";
            case DeadEndMobRules.P_LIL_BOMBIE -> "Li'l Bombie";
            case DeadEndMobRules.P_EMPOWERED -> "Empowered Zombie";
            case DeadEndMobRules.P_FIRE_ZOMBIE -> "Fire Zombie";
            case DeadEndMobRules.P_MAGMA_ZOMBIE -> "Magma Zombie";
            case DeadEndMobRules.P_BLAZE -> "Blaze";
            case DeadEndMobRules.P_GUARDIAN_ZOMBIE -> "Guardian Zombie";
            case DeadEndMobRules.P_ENDER_ZOMBIE -> "Ender Zombie";
            case DeadEndMobRules.P_SKELEFISH -> "Skelefish";
            case DeadEndMobRules.P_BOMBIE -> "Bombie";
            case DeadEndMobRules.P_INFERNO -> "Inferno";
            case DeadEndMobRules.P_BROODMOTHER -> "Broodmother";
            default -> null;
        };
    }

    /** Drops all per-profile timers, summon-owner links, trails and leftover fireballs. */
    public void clear() {
        states.clear();
        ownedSummons.clear();
        trailSpots.clear();
        for (final UUID id : liveFireballs) {
            final Entity e = Bukkit.getEntity(id);
            if (e != null && e.isValid()) {
                e.remove();
            }
        }
        liveFireballs.clear();
    }

    private MobState stateFor(final UUID id) {
        return states.computeIfAbsent(id, ignored -> new MobState());
    }

    /** Periodic profile tick, called on the existing 1-tick lifecycle task. */
    public void tick(final long now) {
        if (host.session() == null || host.session().getPhase() != io.github.zombiesaa.core.session.GamePhase.RUNNING
                || host.activeWorld() == null) {
            return;
        }
        final Set<UUID> seen = new HashSet<>();
        for (final TrackedZombie tracked : new ArrayList<>(host.zombies().values())) {
            if (tracked == null || tracked.entity() == null) {
                continue;
            }
            final LivingEntity entity = tracked.entity();
            if (!entity.isValid() || entity.isDead()) {
                continue;
            }
            final String profile = ZombieTags.profileIdFromTags(entity.getScoreboardTags());
            if (!DeadEndMobRules.isProfileId(profile)) {
                continue;
            }
            seen.add(entity.getUniqueId());
            switch (profile) {
                case DeadEndMobRules.P_EMPOWERED -> tickEmpoweredSmoke(entity);
                case DeadEndMobRules.P_BOMBIE -> tickBombie(entity, now);
                case DeadEndMobRules.P_INFERNO -> tickInferno(entity, now);
                case DeadEndMobRules.P_GUARDIAN_ZOMBIE -> tickSingleLaser(entity, now,
                        DeadEndMobRules.GUARDIAN_LASER_INTERVAL_MILLIS,
                        DeadEndMobRules.GUARDIAN_LASER_RANGE, DeadEndMobRules.GUARDIAN_LASER_DAMAGE);
                case DeadEndMobRules.P_BROODMOTHER -> tickBroodmother(entity, now);
                default -> {
                    // Other DE profiles use vanilla melee / slot behaviour
                    // (Pig Zombie angry+fire-immune, Wolf angry, Blaze fireballs,
                    // Skelefish arrows via EYE_HUNTER slot, Fire Zombie melee burn).
                }
            }
        }
        // Prune stale per-entity timers and dead-summon ownership lists so
        // long sessions never accumulate unbounded UUID entries.
        states.keySet().retainAll(seen);
        ownedSummons.entrySet().removeIf(entry -> {
            entry.getValue().removeIf(sid -> !isAliveTracked(sid));
            return !seen.contains(entry.getKey()) && entry.getValue().isEmpty();
        });
        tickTrails(now);
        liveFireballs.removeIf(fid -> {
            final Entity e = Bukkit.getEntity(fid);
            return e == null || !e.isValid() || e.isDead() || e.getTicksLived() > 200;
        });
    }

    private boolean isAliveTracked(final UUID id) {
        final TrackedZombie t = host.zombies().get(id);
        return t != null && t.entity() != null && t.entity().isValid() && !t.entity().isDead();
    }

    // -------------------------------------------------------------- profiles

    private void tickEmpoweredSmoke(final LivingEntity entity) {
        final Location at = entity.getEyeLocation().clone().add(0.0, 0.45, 0.0);
        at.getWorld().spawnParticle(Particle.SMOKE, at, 3, 0.15, 0.12, 0.15, 0.01);
        at.getWorld().spawnParticle(Particle.LARGE_SMOKE, at, 1, 0.1, 0.1, 0.1, 0.0);
    }

    private void tickBombie(final LivingEntity boss, final long now) {
        final MobState state = stateFor(boss.getUniqueId());
        if (state.nextPrimaryAt == 0L) {
            state.nextPrimaryAt = now + DeadEndMobRules.BOMBIE_EXPLOSION_INTERVAL_MILLIS;
            state.nextSummonAt = now + DeadEndMobRules.BOMBIE_SUMMON_INTERVAL_MILLIS;
        }
        if (now >= state.nextPrimaryAt) {
            state.nextPrimaryAt = now + DeadEndMobRules.BOMBIE_EXPLOSION_INTERVAL_MILLIS;
            detonateAt(boss.getLocation(), DeadEndMobRules.BOMBIE_BLAST_RADIUS,
                    DeadEndMobRules.BOMBIE_BLAST_MAX_DAMAGE, DeadEndMobRules.BOMBIE_BLAST_MIN_DAMAGE, boss);
        }
        if (now >= state.nextSummonAt) {
            state.nextSummonAt = now + DeadEndMobRules.BOMBIE_SUMMON_INTERVAL_MILLIS;
            final int aliveOwned = aliveOwnedCount(boss.getUniqueId());
            if (aliveOwned < DeadEndMobRules.BOMBIE_SUMMON_CAP) {
                summonLilBombie(boss);
            }
        }
    }

    private void tickInferno(final LivingEntity boss, final long now) {
        final MobState state = stateFor(boss.getUniqueId());
        // 1. Fireball volley (up to 5 non-incendiary, zero-yield SmallFireballs).
        if (state.shotsLeft <= 0) {
            if (state.nextVolleyAt == 0L) {
                state.nextVolleyAt = now + DeadEndMobRules.INFERNO_VOLLEY_COOLDOWN_MILLIS / 2L;
            }
            if (now >= state.nextVolleyAt) {
                final Player target = targetInRange(boss, DeadEndMobRules.INFERNO_FIREBALL_RANGE);
                if (target != null && hasLineOfSight(boss, target)) {
                    state.shotsLeft = DeadEndMobRules.INFERNO_VOLLEY_COUNT;
                    state.nextShotAt = now;
                    state.nextVolleyAt = now + DeadEndMobRules.INFERNO_VOLLEY_COOLDOWN_MILLIS;
                } else {
                    state.nextVolleyAt = now + DeadEndMobRules.LASER_RETRY_INTERVAL_MILLIS;
                }
            }
        }
        if (state.shotsLeft > 0 && now >= state.nextShotAt) {
            final Player target = targetInRange(boss, DeadEndMobRules.INFERNO_FIREBALL_RANGE + 6.0);
            if (target != null) {
                final int shotIndex = DeadEndMobRules.INFERNO_VOLLEY_COUNT - state.shotsLeft;
                launchInfernoFireball(boss, target, shotIndex, DeadEndMobRules.INFERNO_VOLLEY_COUNT);
            }
            state.shotsLeft--;
            state.nextShotAt = now + DeadEndMobRules.INFERNO_SHOT_INTERVAL_MILLIS;
        }
        // 2. Fire trail (~2 s duration, particles + short burn aura, no real FIRE blocks).
        if (now - lastTrailDropAt >= INFERNO_TRAIL_DROP_INTERVAL_MILLIS) {
            lastTrailDropAt = now;
            trailSpots.add(new TrailSpot(boss.getUniqueId(),
                    boss.getLocation().clone(), now + DeadEndMobRules.INFERNO_TRAIL_DURATION_MILLIS));
            while (trailSpots.size() > MAX_TRAIL_SPOTS) {
                trailSpots.remove(0);
            }
        }
    }

    private void tickTrails(final long now) {
        final Iterator<TrailSpot> it = trailSpots.iterator();
        while (it.hasNext()) {
            final TrailSpot spot = it.next();
            if (now >= spot.expiresAt() || !isAliveTracked(spot.owner())) {
                it.remove();
                continue;
            }
            final Location loc = spot.location();
            loc.getWorld().spawnParticle(Particle.FLAME, loc.clone().add(0.0, 0.15, 0.0),
                    4, 0.35, 0.08, 0.35, 0.01);
            final TrackedZombie owner = host.zombies().get(spot.owner());
            if (owner != null) {
                host.damagePlayersAround(loc, distance -> distance <= DeadEndMobRules.INFERNO_TRAIL_RADIUS
                        ? DeadEndMobRules.INFERNO_TRAIL_DAMAGE : 0.0, owner.entity());
                // Keep players standing on a trail point burning for a brief moment.
                for (final Player p : host.onlineParticipants()) {
                    if (p != null && p.isOnline() && p.getWorld() == loc.getWorld()
                            && p.getLocation().distanceSquared(loc) <= DeadEndMobRules.INFERNO_TRAIL_RADIUS * DeadEndMobRules.INFERNO_TRAIL_RADIUS
                            && !p.isDead() && p.getGameMode() != GameMode.SPECTATOR && p.getGameMode() != GameMode.CREATIVE) {
                        p.setFireTicks(Math.max(p.getFireTicks(), DeadEndMobRules.INFERNO_TRAIL_BURN_TICKS));
                    }
                }
            }
        }
    }

    private void tickSingleLaser(final LivingEntity shooter, final long now,
                                 final long intervalMillis, final double range, final double damage) {
        final MobState state = stateFor(shooter.getUniqueId());
        if (state.nextPrimaryAt == 0L) {
            state.nextPrimaryAt = now + intervalMillis;
        }
        if (now >= state.nextPrimaryAt) {
            final Player target = targetInRange(shooter, range);
            if (target != null && fireLaserAt(shooter, target, damage)) {
                state.nextPrimaryAt = now + intervalMillis;
            } else {
                state.nextPrimaryAt = now + DeadEndMobRules.LASER_RETRY_INTERVAL_MILLIS;
            }
        }
    }

    private void tickBroodmother(final LivingEntity boss, final long now) {
        final MobState state = stateFor(boss.getUniqueId());
        if (state.nextPrimaryAt == 0L) {
            state.nextPrimaryAt = now + DeadEndMobRules.BROODMOTHER_LASER_INTERVAL_MILLIS;
        }
        if (now < state.nextPrimaryAt) {
            return;
        }
        int fired = 0;
        for (final Player player : new ArrayList<>(host.onlineParticipants())) {
            if (!isTargetable(player, boss.getWorld(), DeadEndMobRules.BROODMOTHER_LASER_RANGE, boss)) {
                continue;
            }
            if (fireLaserAt(boss, player, DeadEndMobRules.BROODMOTHER_LASER_DAMAGE)) {
                fired++;
            }
        }
        // Sourced rule: shoots ALL attackable players simultaneously. If none
        // are in range, retry shortly instead of waiting a whole interval.
        state.nextPrimaryAt = fired > 0
                ? now + DeadEndMobRules.BROODMOTHER_LASER_INTERVAL_MILLIS
                : now + DeadEndMobRules.LASER_RETRY_INTERVAL_MILLIS;
    }

    private boolean fireLaserAt(final LivingEntity shooter, final Player target, final double damage) {
        final Location eye = shooter.getEyeLocation();
        final Location aim = target.getLocation().clone().add(0.0,
                Math.max(0.2, target.getEyeHeight() * 0.55), 0.0);
        final Vector delta = aim.toVector().subtract(eye.toVector());
        final double distance = delta.length();
        if (distance < 1.0e-4) {
            return false;
        }
        final Vector direction = delta.clone().multiply(1.0 / distance);
        final RayTraceResult blockHit = shooter.getWorld().rayTraceBlocks(eye, direction, distance,
                FluidCollisionMode.NEVER, true);
        if (blockHit != null && blockHit.getHitPosition().distance(eye.toVector()) < distance - 0.25) {
            return false;
        }
        final int steps = Math.max(1, (int) Math.ceil(distance * 2.0));
        for (int i = 0; i <= steps; i++) {
            final Location point = eye.clone().add(direction.clone().multiply(distance * i / (double) steps));
            shooter.getWorld().spawnParticle(Particle.END_ROD, point, 1, 0.0, 0.0, 0.0, 0.0);
        }
        shooter.getWorld().spawnParticle(Particle.CRIT, aim, 5, 0.15, 0.15, 0.15, 0.0);
        shooter.getWorld().playSound(eye, Sound.ENTITY_GUARDIAN_ATTACK, 0.8f, 1.0f);
        target.setNoDamageTicks(0);
        target.damage(damage, shooter);
        return true;
    }

    private void launchInfernoFireball(final LivingEntity boss, final Player target,
                                       final int shotIndex, final int totalShots) {
        final Location eye = boss.getEyeLocation();
        final Location aim = target.getLocation().clone().add(0.0,
                Math.max(0.2, target.getEyeHeight() * 0.5), 0.0);
        Vector direction = aim.toVector().subtract(eye.toVector());
        if (direction.lengthSquared() < 1.0e-6) {
            return;
        }
        direction.normalize();
        final double yaw = Math.toRadians(DeadEndMobRules.fanAngleDegrees(shotIndex, totalShots, 16.0));
        final double cos = Math.cos(yaw);
        final double sin = Math.sin(yaw);
        direction = new Vector(direction.getX() * cos - direction.getZ() * sin,
                direction.getY(), direction.getX() * sin + direction.getZ() * cos);
        final Location spawn = eye.clone().add(direction.clone().multiply(0.8));
        try {
            final SmallFireball fireball = boss.getWorld().spawn(spawn, SmallFireball.class, f -> {
                f.setShooter(boss);
                f.setIsIncendiary(false);
                f.setYield(0.0f); // zero explosion yield: never breaks or burns map blocks
            });
            fireball.setVelocity(direction.clone().multiply(1.35));
            liveFireballs.add(fireball.getUniqueId());
        } catch (final RuntimeException ex) {
            host.plugin().getLogger().log(Level.WARNING, "Could not launch Inferno fireball", ex);
        }
    }

    // ------------------------------------------------------- events / damage

    /** Called for every non-downed player hit by an entity; only profile-tagged attackers react. */
    /** Combined hook from {@code GameManager} for uncancelled, non-lethal player hits. */
    public void onPlayerHitEvent(final org.bukkit.event.entity.EntityDamageByEntityEvent event, final Player victim) {
        if (event == null || victim == null) {
            return;
        }
        if (event.getDamager() instanceof LivingEntity attacker) {
            onPlayerHit(attacker, victim);
        } else if (event.getDamager() instanceof Projectile projectile) {
            onPlayerProjectileHit(projectile, victim);
        }
    }

    public void onPlayerHit(final LivingEntity attacker, final Player victim) {
        if (attacker == null || victim == null) {
            return;
        }
        final String profile = ZombieTags.profileIdFromTags(attacker.getScoreboardTags());
        if (DeadEndMobRules.P_FIRE_ZOMBIE.equals(profile)) {
            victim.setFireTicks(Math.max(victim.getFireTicks(), DeadEndMobRules.FIRE_ZOMBIE_BURN_TICKS));
        } else if (DeadEndMobRules.P_INFERNO.equals(profile)) {
            victim.setFireTicks(Math.max(victim.getFireTicks(), DeadEndMobRules.INFERNO_BURN_TICKS));
        }
    }

    /** Called when an arrow/projectile damages a player (non-downed, uncancelled). */
    public void onPlayerProjectileHit(final Projectile projectile, final Player victim) {
        if (projectile == null || victim == null || !(projectile instanceof Arrow)) {
            return;
        }
        final Entity shooterEntity = projectile.getShooter() instanceof Entity e ? e : null;
        if (!(shooterEntity instanceof LivingEntity shooter)) {
            return;
        }
        final String profile = ZombieTags.profileIdFromTags(shooter.getScoreboardTags());
        if (!DeadEndMobRules.P_SKELEFISH.equals(profile)) {
            return;
        }
        // Source: Skelefish arrows summon Silverfish on hit. Capped per archer.
        if (aliveOwnedCount(shooter.getUniqueId()) >= SILVERFISH_PER_ARCHER_CAP) {
            return;
        }
        final Location at = safeNearbyLocation(victim.getLocation(), 1.2);
        final UUID spawned = spawnVanillaTracked(Silverfish.class, at,
                SILVERFISH_HP, SILVERFISH_ATTACK, "zombiesaa_summon_silverfish");
        if (spawned != null) {
            ownSummon(shooter.getUniqueId(), spawned);
        }
    }

    /** Death hooks for DE profile mobs; runs BEFORE the round-clear check. */
    public void onProfileDeath(final String profileId, final LivingEntity dead) {
        if (profileId == null || dead == null) {
            return;
        }
        final UUID deadId = dead.getUniqueId();
        states.remove(deadId);
        ownedSummons.remove(deadId);
        for (final Map.Entry<UUID, Set<UUID>> entry : ownedSummons.entrySet()) {
            entry.getValue().remove(deadId);
        }
        trailSpots.removeIf(t -> t.owner().equals(deadId));

        switch (profileId) {
            case DeadEndMobRules.P_LIL_BOMBIE -> detonateAt(dead.getLocation(),
                    DeadEndMobRules.LIL_BOMBIE_BLAST_RADIUS,
                    DeadEndMobRules.LIL_BOMBIE_BLAST_MAX_DAMAGE,
                    DeadEndMobRules.LIL_BOMBIE_BLAST_MIN_DAMAGE, dead);
            case DeadEndMobRules.P_MAGMA_ZOMBIE -> onMagmaZombieDeath(dead);
            case DeadEndMobRules.P_ENDER_ZOMBIE -> onEnderZombieDeath(dead);
            default -> {
                // All other DE profiles have no custom death mechanic.
            }
        }
    }

    private void onMagmaZombieDeath(final LivingEntity dead) {
        final Location base = dead.getLocation();
        double nearestWindow = Double.POSITIVE_INFINITY;
        final MapDefinition map = host.activeMap();
        if (map != null) {
            final List<double[]> anchors = new ArrayList<>();
            for (final WindowDefinition w : map.windows()) {
                final BlockPos trig = w.trigger();
                anchors.add(new double[]{trig.x(), trig.y(), trig.z()});
                for (final BlockPos b : w.blocks()) {
                    anchors.add(new double[]{b.x(), b.y(), b.z()});
                }
            }
            nearestWindow = DeadEndMobRules.nearestWindowDistance(base.getX(), base.getY(), base.getZ(), anchors);
        }
        if (!DeadEndMobRules.shouldSplitMagma(nearestWindow)) {
            // Sourced rule: killed inside a window -> no magma cube split.
            return;
        }
        for (int i = 0; i < DeadEndMobRules.MAGMA_SPLIT_COUNT; i++) {
            final double[] off = DeadEndMobRules.splitOffset(i, 0.7, i * 1.9);
            final Location raw = base.clone().add(off[0], 0.0, off[1]);
            final LivingEntity child = host.spawnZombieAt(ZombieKind.MAGMA_BLOB, raw,
                    DeadEndMobRules.MAGMA_CHILD_SIZE,
                    DeadEndMobRules.MAGMA_CHILD_HP, DeadEndMobRules.MAGMA_CHILD_ATTACK);
            if (child == null) {
                continue;
            }
            // Do not let a spawned child carry a DE profile tag even if a
            // map happened to map magma_blob (our DE yml does not).
            child.getScoreboardTags().removeIf(t -> t != null
                    && t.startsWith(ZombieTags.PROFILE_PREFIX));
            if (!countSummonOrRollback(child, ZombieKind.MAGMA_BLOB)) {
                continue;
            }
            host.fixedMagmaCubes().add(child.getUniqueId());
        }
    }

    private void onEnderZombieDeath(final LivingEntity dead) {
        for (int i = 0; i < DeadEndMobRules.ENDER_SUMMON_COUNT; i++) {
            final double[] off = DeadEndMobRules.splitOffset(i, 0.6, i * 2.4);
            final Location at = safeNearbyLocation(dead.getLocation().clone().add(off[0], 0.0, off[1]), 1.0);
            final UUID spawned = spawnVanillaTracked(Endermite.class, at,
                    DeadEndMobRules.ENDERMITE_HP, DeadEndMobRules.ENDERMITE_ATTACK,
                    "zombiesaa_summon_endermite");
            if (spawned != null) {
                // Endermite kills resolve display name to "Endermite" via entity name override tag fallback.
            }
        }
    }

    private void summonLilBombie(final LivingEntity boss) {
        final Location spawnAt = safeNearbyLocation(boss.getLocation(), 1.5);
        final LivingEntity child = host.spawnZombieAt(ZombieKind.DA_BOMB, spawnAt, -1, -1.0, -1.0);
        if (child == null) {
            return;
        }
        if (countSummonOrRollback(child, ZombieKind.DA_BOMB)) {
            ownSummon(boss.getUniqueId(), child.getUniqueId());
            boss.getWorld().spawnParticle(Particle.CLOUD, spawnAt.clone().add(0.0, 0.5, 0.0), 10, 0.3, 0.3, 0.3, 0.02);
            boss.getWorld().playSound(spawnAt, Sound.ENTITY_ZOMBIE_AMBIENT, 0.8f, 1.3f);
        }
    }

    // ---------------------------------------------------------- spawn helpers

    private void detonateAt(final Location center, final double radius,
                            final double maxDamage, final double minDamage, final Entity source) {
        final World world = center.getWorld();
        if (world == null) {
            return;
        }
        // Players only, zero block breaking, zero fire placement (same engine rule as AA Da Bomb).
        host.damagePlayersAround(center, distance -> DeadEndMobRules.blastDamage(
                distance, radius, maxDamage, minDamage), source);
        world.spawnParticle(Particle.EXPLOSION, center.clone().add(0.0, 0.5, 0.0), 1, 0.0, 0.0, 0.0, 0.0);
        world.spawnParticle(Particle.LARGE_SMOKE, center.clone().add(0.0, 0.6, 0.0), 12, 0.9, 0.6, 0.9, 0.04);
        world.playSound(center, Sound.ENTITY_GENERIC_EXPLODE, 1.0f, 1.0f);
    }

    private void ownSummon(final UUID owner, final UUID summon) {
        ownedSummons.computeIfAbsent(owner, ignored -> new HashSet<>()).add(summon);
    }

    private int aliveOwnedCount(final UUID owner) {
        final Set<UUID> ids = ownedSummons.get(owner);
        if (ids == null || ids.isEmpty()) {
            return 0;
        }
        ids.removeIf(id -> !isAliveTracked(id));
        return ids.size();
    }

    /**
     * Registers a freshly spawned tracked entity into the session's remaining
     * zombie counter; rolls back tracking and removes the entity when the
     * counter refuses (game already over / cleaning up).
     */
    private boolean countSummonOrRollback(final LivingEntity entity, final ZombieKind kind) {
        if (host.session() == null) {
            host.zombies().remove(entity.getUniqueId());
            if (entity.isValid()) {
                entity.remove();
            }
            return false;
        }
        if (!host.session().addRemainingZombies(1)) {
            host.zombies().remove(entity.getUniqueId());
            host.removeChaglugluCarrier(entity.getUniqueId());
            host.clearRainbowVolleyState(entity.getUniqueId());
            host.clearMobRangedState(entity.getUniqueId(), kind);
            if (entity.isValid()) {
                entity.remove();
            }
            return false;
        }
        return true;
    }

    /**
     * Spawns a vanilla non-Zombie summon (Silverfish / Endermite) inside Paper's
     * pre-world-add consumer, then registers it in {@code host.zombies()} (with
     * {@link ZombieKind#ALIEN} as a neutral tracking bucket) and session counter.
     * Tracked in {@code host.zombies()}, so {@code clearZombies()} removes it on
     * every cleanup / round end.
     */
    private <T extends LivingEntity & org.bukkit.entity.Monster> UUID spawnVanillaTracked(
            final Class<T> type, final Location location, final double health, final double attack,
            final String extraTag) {
        if (host.session() == null || host.activeWorld() == null) {
            return null;
        }
        try {
            final T entity = host.activeWorld().spawn(location, type,
                    CreatureSpawnEvent.SpawnReason.CUSTOM, false, living -> {
                        living.setPersistent(true);
                        living.setRemoveWhenFarAway(false);
                        living.setCustomName(null);
                        living.setCustomNameVisible(false);
                        living.setFireTicks(0);
                        if (living.getEquipment() != null) {
                            living.getEquipment().clear();
                        }
                        final AttributeInstance maxHp = living.getAttribute(Attribute.MAX_HEALTH);
                        if (maxHp != null) {
                            maxHp.setBaseValue(health);
                        }
                        living.setHealth(health);
                        final AttributeInstance dmg = living.getAttribute(Attribute.ATTACK_DAMAGE);
                        if (dmg != null) {
                            dmg.setBaseValue(attack);
                        }
                        living.getPersistentDataContainer().set(host.zombieKey(), PersistentDataType.STRING,
                                host.session().getId().toString());
                        living.addScoreboardTag(ZombieTags.MONSTER);
                        living.addScoreboardTag(ZombieTags.kindTag(ZombieKind.ALIEN));
                        living.addScoreboardTag(extraTag);
                    });
            if (entity == null) {
                return null;
            }
            host.zombies().put(entity.getUniqueId(), new TrackedZombie(entity, ZombieKind.ALIEN));
            if (!countSummonOrRollback(entity, ZombieKind.ALIEN)) {
                return null;
            }
            if (entity instanceof Mob mob) {
                final Player target = host.nearestAlivePlayer(entity.getLocation());
                if (target != null) {
                    mob.setTarget(target);
                }
            }
            return entity.getUniqueId();
        } catch (final RuntimeException ex) {
            host.plugin().getLogger().log(Level.WARNING, "Failed to spawn Dead End summon " + type.getSimpleName(), ex);
            return null;
        }
    }

    private Location safeNearbyLocation(final Location origin, final double maxRadius) {
        final World world = origin.getWorld();
        final double baseX = origin.getX();
        final double baseY = origin.getY();
        final double baseZ = origin.getZ();
        for (int attempt = 0; attempt < 8; attempt++) {
            final double angle = attempt * (Math.PI / 4.0);
            final double r = attempt % 2 == 0 ? maxRadius : maxRadius * 0.5;
            final double x = baseX + Math.cos(angle) * r;
            final double z = baseZ + Math.sin(angle) * r;
            final Block block = world.getBlockAt((int) Math.floor(x), (int) Math.floor(baseY), (int) Math.floor(z));
            final Block above = world.getBlockAt(block.getX(), block.getY() + 1, block.getZ());
            final Block below = world.getBlockAt(block.getX(), block.getY() - 1, block.getZ());
            if (block.getType().isAir() && above.getType().isAir() && below.getType().isSolid()) {
                return new Location(world, block.getX() + 0.5, block.getY(), block.getZ() + 0.5);
            }
        }
        return origin.clone();
    }

    // -------------------------------------------------------------- targeting

    private boolean isTargetable(final Player player, final World world,
                                 final double range, final LivingEntity from) {
        if (player == null || !player.isOnline() || !player.isValid() || player.isDead()
                || player.getGameMode() == GameMode.SPECTATOR || player.getGameMode() == GameMode.CREATIVE
                || player.getWorld() != world || host.session() == null
                || host.session().getPlayer(player.getUniqueId()) == null
                || host.session().getPlayer(player.getUniqueId()).isDowned()) {
            return false;
        }
        return from.getLocation().distanceSquared(player.getLocation()) <= range * range;
    }

    private Player targetInRange(final LivingEntity shooter, final double range) {
        Player best = null;
        double bestDist = Double.MAX_VALUE;
        for (final Player p : host.onlineParticipants()) {
            if (!isTargetable(p, shooter.getWorld(), range, shooter)) {
                continue;
            }
            final double d = p.getLocation().distanceSquared(shooter.getLocation());
            if (d < bestDist) {
                bestDist = d;
                best = p;
            }
        }
        return best;
    }

    private boolean hasLineOfSight(final LivingEntity shooter, final Player target) {
        final Location eye = shooter.getEyeLocation();
        final Vector dir = target.getEyeLocation().toVector().subtract(eye.toVector());
        final double dist = dir.length();
        if (dist < 1.0e-4) {
            return true;
        }
        final RayTraceResult hit = shooter.getWorld().rayTraceBlocks(eye, dir.clone().multiply(1.0 / dist),
                dist, FluidCollisionMode.NEVER, true);
        return hit == null || hit.getHitPosition().distance(eye.toVector()) >= dist - 0.25;
    }
}
