package io.github.zombiesaa.runtime.zombie;

import io.github.zombiesaa.runtime.RuntimeSupport.TrackedZombie;
import io.github.zombiesaa.map.SpawnPointDefinition;
import io.github.zombiesaa.map.RoundDefinition;
import io.github.zombiesaa.core.content.ZombieKind;
import org.bukkit.Location;
import org.bukkit.NamespacedKey;
import org.bukkit.entity.Entity;
import org.bukkit.entity.Fireball;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Mob;
import org.bukkit.entity.Player;
import org.bukkit.entity.Projectile;
import org.bukkit.event.entity.CreatureSpawnEvent;
import org.bukkit.event.entity.EntityDamageByEntityEvent;
import org.bukkit.event.entity.EntityDeathEvent;
import org.bukkit.event.entity.EntityExplodeEvent;
import org.bukkit.event.entity.EntityMountEvent;
import org.bukkit.event.entity.EntityTargetEvent;
import org.bukkit.event.entity.EntityTransformEvent;
import org.bukkit.event.entity.ExplosionPrimeEvent;
import org.bukkit.event.entity.SlimeSplitEvent;

import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/**
 * P5: the ten focused zombie services' operation ports.
 *
 * <p>These ports were nested on {@code GameManager} during P4 while the old
 * {@code ZombieManager} inheritance chain was cut. They are pure contracts
 * between the live facade and the services; moving them into the zombie
 * package keeps the facade focused on coordination. No state lives here.</p>
 */
public final class ZombieOperations {

    private ZombieOperations() {
    }

    /** Wave context captured at spawn for wave-sensitive Iron Golem rows (HP / speed / melee Strength). */
    public record WaveContext(int waveIndex, int waveAtSeconds) {
    }

    /** Operations that GameManager calls on the focused UFO service. */
    public interface UfoOperations {
        void spawnUfoDropZombie(ZombieKind kind);

        void clearUfoRoundState();

        void setupUfoVisualsForRound();

        void startUfoOpeningAnimation(int roundNumber);

        /** Called once per UFO warning sound actually played; R10 opening grows one glass segment per call. */
        void onUfoWarningSoundPlayed(int roundNumber);

        void tickUfoDropStates();

        boolean isUfoDropEntity(Entity entity);

        void clearUfoDropState(Entity entity);

        void tickUfoVisuals();
    }

    /** Operations that GameManager calls on the focused boss service (World Ender & Herobrine). */
    public interface BossOperations {
        void resetWorldEnderState();

        Location worldEnderSpawnLocation();

        void onWorldEnderSpawned(LivingEntity boss);

        void onHerobrineSpawned(LivingEntity boss);

        void tickWorldEnderWarning(long now);

        void onWorldEnderSlain();

        void onHerobrineSlain(UUID entityId);
    }

    /** Operations that GameManager calls on the focused ranged/special-mob service. */
    public interface RangedOperations {
        boolean isManagedMobProjectile(Projectile projectile);

        String blazeGroundFireKillerNear(final Player player);

        void cancelMobRangedAttacks();

        void clearMobRangedState(final UUID id, final ZombieKind kind);

        void clearRainbowVolleyState(final UUID id);

        int damagePlayersAround(final Location center, final java.util.function.DoubleUnaryOperator damageAt, final Entity damager);

        int damagePlayersAround(final Location center, final java.util.function.DoubleUnaryOperator damageAt, final Entity damager, final boolean resetHurtCooldown);

        void detonateBlazeFireball(final Fireball fireball);

        void handleMobProjectileAttack(final EntityDamageByEntityEvent event, final Projectile projectile);

        void handleMobProjectileHit(final Projectile projectile);

        boolean isCustomBowMob(final Entity entity);

        boolean isInBlazeGroundFire(final Player player);

        boolean isInsideBlazeGroundFire(final Entity entity);

        boolean isOutsideWindow(final Location where);

        void maintainRangedVolley(final TrackedZombie tracked, final LivingEntity entity, final long now);

        Player nearestVolleyTarget(final LivingEntity shooter, final double maxDistance);

        boolean shouldCancelVanillaBlazeProjectile(final Projectile projectile);

        void tickSpecialMobs(final long now);

        void scheduleFirstVolley(final UUID id, final ZombieKind kind);

        void clearSpecialMobNextAt();
    }

    /** Operations that GameManager calls on the focused cube/slime service. */
    public interface CubeOperations {
        void growCube(final TrackedZombie tracked, final LivingEntity entity, final long now);

        void handleSlimeSplit(final SlimeSplitEvent event);

        Location pickCubeSpawnLocation(final ZombieKind kind, final Location preferred, final List<SpawnPointDefinition> points, final int index);

        Location pickMegaCubeSpawnLocation(final ZombieKind kind, final Location streetPreferred, final List<SpawnPointDefinition> points, final int index);

        void spawnMoltenSplit(final ZombieKind kind, final LivingEntity dead);

        void spawnWormVariant(final ZombieKind kind, final LivingEntity dead);

        void splitCubeOnDeath(final ZombieKind kind, final LivingEntity dead);

        void tickSlimeWalking();

        Map<UUID, Long> cubeNextGrowAt();

        Map<UUID, Integer> cubeGrowAttempts();

        Set<UUID> megaChainCubes();

        Set<UUID> fixedMagmaCubes();

        Map<UUID, Long> slimeNextAttackAt();

        Map<UUID, UUID> chainLineageRoot();

        Map<UUID, Integer> chainLineageSpawned();
    }

    /** Operations that GameManager calls on the focused spawn service. */
    public interface SpawnOperations {
        void cancelGiantWarnings();

        Location pickStreetSpawnLocation();

        void scheduleGiantWarnings(final RoundDefinition round);

        void spawnRound(final int roundNumber);

        void spawnWave(final int roundNumber, final int waveIndex, final int generation, final long roundStartMillis);

        LivingEntity spawnWaveZombieAt(final ZombieKind kind, final Location location);

        void spawnZombie(final ZombieKind kind, final int index);

        LivingEntity spawnZombieAt(final ZombieKind kind, final Location location, final int slimeSizeOverride, final double healthOverride, final double attackOverride);

        LivingEntity spawnZombieAt(final ZombieKind kind, final Location location, final int slimeSizeOverride, final double healthOverride, final double attackOverride, final boolean growingBlob);

        int nextRoundSpawnIndex();

        int spawningWaveIndex();

        int spawningWaveAtSeconds();

        void onWaveZombieKilled(final UUID entityId);
    }

    /** Operations that GameManager calls on the focused lifecycle service. */
    public interface LifecycleOperations {
        void clearZombies();

        void damageZombieFromSession(final LivingEntity target, final Player attacker, final double amount);

        void damageZombieFromSession(final LivingEntity target, final Player attacker, final double amount, final double armorBypassAmount);

        boolean detonateChargedCreeperOnPlayerHit(final LivingEntity target);

        boolean detonateChargedCreeperOnPlayerHit(final Player attacker, final LivingEntity target);

        void downPlayer(final Player player);

        void downPlayer(final Player player, final String killerName);

        void fireLordAuraPulse(final LivingEntity fireLord);

        boolean guardianLaserPulse(final LivingEntity guardian);

        void handleEntityDeath(final EntityDeathEvent event);

        void handleEntityExplode(final EntityExplodeEvent event);

        void handleExplosionPrime(final ExplosionPrimeEvent event);

        void handleGameOverAfterState(final boolean victory);

        void igniteChargedCreeper(final LivingEntity creeper);

        boolean isBlazeFireball(final Projectile projectile);

        boolean isGhastFireball(final Projectile projectile);

        boolean jumpToRound(final int roundNumber);

        String killerDisplayName(final Entity entity);

        void lookGhastAtPlayer(final org.bukkit.entity.Ghast ghast);

        void onRoundCleared();

        void showRoundBanner(final int roundNumber);

        void startNextRound();

        void tickGhastVolleys();
    }

    /** Operations that GameManager calls on the focused AI/maintenance service. */
    public interface AiOperations {
        void handleCreatureSpawn(final CreatureSpawnEvent event);

        void handleEntityJump(final com.destroystokyo.paper.event.entity.EntityJumpEvent event);

        void handleEntityMount(final EntityMountEvent event);

        void handleEntityTarget(final EntityTargetEvent event);

        /** Cancels entity-entity push collisions that involve a tracked Giant. */
        void handleEntityCollideWithEntity(
                final io.papermc.paper.event.entity.EntityCollideWithEntityEvent event);

        void handleEntityTransform(final EntityTransformEvent event);

        void maintainZombies(final long now);

        void retargetToPlayer(final Mob mob, final Location loc);

        void tickHeavyChasers();
    }

    /** Operations that GameManager calls on the focused Chagluglu carrier service. */
    public interface CarrierOperations {
        boolean attachChaglugluCarrier(final org.bukkit.entity.Squid squid, final ZombieKind kind, final Location location);

        Entity chaglugluCarrierEntity(final UUID squidId);

        NamespacedKey chaglugluCarrierKey();

        void handleChaglugluCarrierDeath(final Entity dead);

        boolean hasValidChaglugluCarrier(final UUID squidId);

        boolean isChaglugluCarrier(final Entity entity);

        void removeAllChaglugluCarriers();

        void removeChaglugluCarrier(final UUID squidId);
    }

    /** Operations that GameManager calls on the focused cleanup service. */
    public interface CleanupOperations {
        void abortSetup();

        void cleanupSession(final String reason);
    }

    /** Operations that GameManager calls on the focused FX service. */
    public interface FxOperations {
        void tickRainbowArmor();

        int rainbowArmorFrame();
    }
}
