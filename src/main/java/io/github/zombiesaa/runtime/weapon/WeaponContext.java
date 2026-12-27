package io.github.zombiesaa.runtime.weapon;
import io.github.zombiesaa.weapon.*;
import io.github.zombiesaa.core.content.WeaponType;

import io.github.zombiesaa.core.session.GamePlayer;
import io.github.zombiesaa.core.session.GameplayOptions;
import io.github.zombiesaa.runtime.RuntimeSupport.HitAccumulator;
import io.github.zombiesaa.runtime.RuntimeSupport.PelletTrace;
import io.github.zombiesaa.runtime.RuntimeSupport.ShotgunTarget;
import io.github.zombiesaa.runtime.RuntimeSupport.TrackedZombie;
import io.github.zombiesaa.core.session.GameSession;
import org.bukkit.Location;
import org.bukkit.Particle;
import org.bukkit.World;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Player;
import org.bukkit.scheduler.BukkitTask;
import org.bukkit.util.Vector;

import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * The slice of the weapon runtime that a {@link WeaponBehavior} may use:
 * shared session state, hit/feedback helpers, ray/cone queries and burst-task
 * bookkeeping. Implemented by {@link WeaponCombat} (the feature host), so
 * each shot-behavior class can stay stateless and focused on its delivery
 * model (hitscan, shotgun cone, multi-round burst, chain lightning, flame jet).
 */
public interface WeaponContext {
    GameSession session();

    /**
     * Frozen switches of the current session. Fake/legacy contexts without a
     * session fall back to the official preset.
     */
    default GameplayOptions gameplayOptions() {
        final GameSession current = session();
        return current == null ? GameplayOptions.OFFICIAL : current.getGameplayOptions();
    }

    boolean isCleaningUp();

    World activeWorld();

    Map<UUID, TrackedZombie> zombies();

    WeaponItemFactory weaponItems();

    /** Registers a multi-round burst for the player; false when one is already running. */
    boolean beginBurst(UUID playerId);

    void endBurst(UUID playerId);

    /** Schedules the per-tick burst task and tracks it for session cleanup. */
    BukkitTask scheduleBurst(Runnable task);

    /** Cancels a burst task and removes it from the tracked burst set. */
    void cancelBurstTask(BukkitTask task);

    /**
     * Schedules a weapon-owned repeating task (for example the Black Hole Gun
     * projectile / seven-second field) and tracks it for session cleanup.
     */
    BukkitTask scheduleWeaponTask(Runnable task, long periodTicks);

    /** Cancels a weapon-owned repeating task and removes it from cleanup tracking. */
    void cancelWeaponTask(BukkitTask task);

    void damageZombieFromSession(LivingEntity target, Player attacker, double amount);

    /**
     * Damage from a weapon/skill hit whose critical share must ignore armor
     * (2026-12-20 10:42 task-40: a critical hit deals 1.5x base damage and that
     * full 1.5x amount bypasses armor; non-critical hits take the flat 1.8
     * armor rule min(20, armor)/25).
     * {@code armorBypassAmount} is the critical (×1.5) damage of this hit
     * (0 for a non-critical hit); it is clamped to {@code [0, amount]} and
     * lands in full, while only the remaining share is reduced by flat armor /
     * the Mega Magma 90-armor custom layer. Implemented by the inherited public
     * {@code RuntimeSupport.damageZombieFromSession(target, attacker, amount,
     * armorBypassAmount)} — WeaponCombat must NOT override this method (it
     * would recurse).
     */
    void damageZombieFromSession(LivingEntity target, Player attacker, double amount, double armorBypassAmount);

    /**
     * True when Insta Kill would turn a hit on {@code target} into a kill at
     * {@code now}: the session is RUNNING, the target is a tracked session
     * zombie, the Insta Kill power-up is active and the zombie is NOT immune
     * ({@code InstaKillRules.isImmune}: Ghast / Giants / Bosses are immune,
     * G-06). Behaviors use this to decide whether the flat per-kill reward
     * replaces their own per-projectile / per-pellet hit gold and its chat
     * feedback; the flat Insta Kill kill reward (+50, multiplied by Double
     * Gold) is credited and announced once per dead zombie inside
     * {@link #damageZombieFromSession}.
     */
    boolean instaKillActiveFor(LivingEntity target, long now);

    /**
     * Target-aware weapon hit gold for one landed hit (G-06, 2026-12-20):
     * returns the gold actually credited at {@code now} — 0 when Insta Kill
     * one-shots this tracked zombie (its reward is the flat per-kill +50) and
     * the normal per-hit / critical hit gold (Double Gold included) otherwise,
     * including for Insta-Kill-immune targets (Ghast / Giants / Bosses) while
     * the power-up is active.
     */
    long awardHitGold(Player player, LivingEntity target, long baseGold, long now);

    void applyBulletEffects(LivingEntity target, GamePlayer gp, WeaponType type, long now);

    /**
     * Starts the normal automatic reload when a burst runs out of rounds in the
     * middle of its follow-up projectiles (2026-12-19: multi-round bursts now
     * consume one magazine round per fired projectile, so the burst task itself
     * has to trigger the auto-reload when the magazine hits zero).
     */
    void autoReloadAfterEmpty(Player player, GamePlayer gp, WeaponType type);

    void applyBurn(LivingEntity target, long now);

    /**
     * Chat hit feedback for regular (non-Insta-Kill) hit gold:
     * {@code +<gold> Gold} (+ " (Critical Hit)"). Insta Kill kills never go
     * through this helper: their {@code +<reward> Gold} line is sent by the
     * runtime's centralized kill payout, without the critical tag.
     */
    void goldFeedback(Player player, long gold, boolean critical);

    void playHitSound(Player player, WeaponType type, boolean critical);

    void spawnImpactParticles(WeaponType type, Location hit, boolean entity);

    void drawWeaponTracer(WeaponType type, Location from, Location to, double spacing);

    void playGunSound(Player player, Location eye, WeaponType type, float volumeScale);

    /**
     * Burst follow-up gun sound with an extra pitch multiplier so each round of
     * one trigger pull is audible on its own (2026-12-20 10:53: the Ultimate
     * Pistol's second shot was not heard). See {@link BurstSoundRules}.
     */
    void playGunSound(Player player, Location eye, WeaponType type, float volumeScale, float pitchScale);

    void spawnMuzzleEffect(Location muzzle, Vector direction, WeaponType type);

    /**
     * Presentation-only detonation effect at {@code center} (Rocket Launcher).
     * Default is a no-op so lightweight behaviour-test contexts stay valid.
     */
    default void spawnExplosionEffect(final WeaponType type, final Location center) {
    }

    /** Presentation-only moving projectile trail (Black Hole Gun). */
    default void spawnProjectileEffect(final WeaponType type, final Location at) {
    }

    /** Presentation-only ongoing field pulse (Black Hole Gun's seven-second well). */
    default void spawnGravityFieldEffect(final WeaponType type, final Location center) {
    }

    void drawParticleLine(Location from, Location to, double spacing, Particle particle);

    /**
     * Zapper discharge sound at the primary target's location
     * ({@code ENTITY_LIGHTNING_BOLT_IMPACT}, volume 0.55, pitch 1.35).
     * Routed through the context so {@link ChainLightningBehavior} does not
     * touch the Bukkit {@code Sound} registry enum directly and stays
     * unit-testable without a server (2026-12-20 task-47).
     */
    default void playChainLightningSound(Location location) {
    }

    PelletTrace tracePellet(Location eye, Vector direction);

    PelletTrace tracePellet(Location eye, Vector direction, double maxRange);

    /** Hitscan trace with an explicit maximum range and per-ray entity hitbox radius. */
    PelletTrace tracePellet(Location eye, Vector direction, double maxRange, double hitbox);

    /**
     * Piercing hitscan trace (P7 R7-02 Sniper): nearest-first live targets
     * along the ray, up to {@code SNIPER_PIERCE_TARGETS}. The default keeps
     * non-piercing contexts on the plain single-target trace.
     */
    default List<PelletTrace> tracePelletPiercing(final Location eye, final Vector direction) {
        return List.of(tracePellet(eye, direction));
    }

    /**
     * Piercing hitscan trace with a caller-supplied target limit (Elder Gun
     * passes {@link io.github.zombiesaa.core.content.ElderGunRules#UNLIMITED_PIERCE_TARGETS}).
     * Defaults to the Sniper two-target query for lightweight fake contexts.
     */
    default List<PelletTrace> tracePelletPiercing(final Location eye, final Vector direction,
                                                  final int maxTargets) {
        return tracePelletPiercing(eye, direction);
    }

    /**
     * Elder Gun hit stun. No-op by default for lightweight behaviour-test
     * contexts; the real runtime applies Slowness unless the target's profile
     * is stun-immune.
     */
    default void applyStun(final LivingEntity target, final long now) {
    }

    /**
     * Blow Dart hit rider: periodic poison damage + Slowness on a surviving
     * target. No-op by default for lightweight behaviour-test contexts.
     */
    default void applyBlowDartEffects(final Player attacker, final LivingEntity target, final long now) {
    }

    /**
     * Frontal cone / point-blank blast query (Shotgun AOE, Flamethrower and
     * Lightning Rod aim-assist). Since 2026-12-20 task-44 each zombie is judged
     * by its whole bounding box (direct crosshair-ray entry or bbox
     * multi-sampling) instead of a single 55 %-height point, so a Giant's feet
     * and lower body are hittable. {@link ShotgunTarget#center()} is the
     * resolved actual hit point (used for tracer/impact); {@code distance} and
     * {@code angleDegrees} are measured to that point.
     */
    List<ShotgunTarget> findConeTargets(Location eye, Vector aim, double halfAngleDegrees,
                                        double range, boolean pointBlankRelaxed);

    /**
     * Live tracked zombies (and practice dummies) inside the spherical blast
     * around {@code center}, with line of sight from the impact point. Used by
     * {@link ExplosiveBehavior} (Rocket Launcher); the default is empty so
     * lightweight behaviour-test contexts remain valid.
     */
    default List<LivingEntity> findBlastTargets(final Location center, final double radius) {
        return List.of();
    }

    /**
     * Live tracked zombies (and practice dummies) inside the Rocket Launcher's
     * horizontal circular blast: the horizontal gap from {@code center} to the
     * target's bounding-box footprint is at most {@code radius} and its
     * vertical gap is at most {@code verticalTolerance}, with line of sight
     * from the impact point. Used by {@link RocketShot}; the default is empty
     * so lightweight behaviour-test contexts remain valid.
     */
    default List<LivingEntity> findCircularBlastTargets(final Location center, final double radius,
                                                         final double verticalTolerance) {
        return List.of();
    }

    Location jitter(Location center, double radius);

    Vector coneDirection(Vector aim, double coneAngleRadians);

    /** Unused helper alias kept for behavior code that builds accumulator maps. */
    default Map<UUID, HitAccumulator> newHitMap() {
        return new java.util.LinkedHashMap<>();
    }
}
