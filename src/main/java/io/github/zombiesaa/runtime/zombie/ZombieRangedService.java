package io.github.zombiesaa.runtime.zombie;

import io.github.zombiesaa.runtime.GameManager;
import io.github.zombiesaa.core.session.DifficultyRules;
import io.github.zombiesaa.core.session.GamePhase;
import io.github.zombiesaa.core.session.GamePlayer;
import io.github.zombiesaa.core.session.GameSession;
import io.github.zombiesaa.core.session.GameplayOption;
import io.github.zombiesaa.map.BlockPos;
import io.github.zombiesaa.core.content.ZombieKind;
import io.github.zombiesaa.zombie.AaDamageRules;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import org.bukkit.Bukkit;
import org.bukkit.Color;
import org.bukkit.FluidCollisionMode;
import org.bukkit.GameMode;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.Particle;
import org.bukkit.Sound;
import org.bukkit.World;
import org.bukkit.attribute.Attribute;
import org.bukkit.attribute.AttributeInstance;
import org.bukkit.attribute.AttributeModifier;
import org.bukkit.block.Block;
import org.bukkit.entity.Entity;
import org.bukkit.entity.Fireball;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Mob;
import org.bukkit.entity.Player;
import org.bukkit.entity.Projectile;
import org.bukkit.entity.Zombie;
import org.bukkit.event.entity.EntityDamageByEntityEvent;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.persistence.PersistentDataType;
import org.bukkit.potion.PotionEffect;
import org.bukkit.potion.PotionEffectType;
import org.bukkit.projectiles.ProjectileSource;
import org.bukkit.scheduler.BukkitTask;
import org.bukkit.util.RayTraceResult;
import org.bukkit.util.Vector;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Iterator;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ThreadLocalRandom;
import java.util.logging.Level;
import io.github.zombiesaa.zombie.ZombieManager;
import io.github.zombiesaa.platform.SpecialHead;
import io.github.zombiesaa.zombie.FireballRules;
import io.github.zombiesaa.zombie.RainbowArmorPalette;
import io.github.zombiesaa.zombie.RangedVolleyRules;
import io.github.zombiesaa.zombie.SpaceBlasterRules;
import io.github.zombiesaa.zombie.SpecialMobRules;
import io.github.zombiesaa.zombie.StrengthRules;
import io.github.zombiesaa.runtime.RuntimeSupport.TrackedZombie;
import io.github.zombiesaa.runtime.RuntimeSupport.WindowRuntime;
import static io.github.zombiesaa.zombie.ZombieManager.BLAZE_WINDOW_EXIT_SEARCH_RADIUS;

/**
 * Zombie ranged / special-mob service (R4-03b): the hit-scan Rainbow & Space
 * Blaster volleys, Ghast/Blaze/Eye Hunter/Clown/Charged Creeper/Fire Lord/
 * Guardian projectile & periodic behaviour (plus the rainbow-armor FX helpers).
 * Owns the former ranged/special state fields and nested state types; the live
 * runtime is reached through the {@link ZombieManager} host (no state copies).
 */
public final class ZombieRangedService implements ZombieOperations.RangedOperations {

    private final GameManager host;
    private final Map<UUID, Long> specialMobNextAt = new HashMap<>();
    private final Map<UUID, Integer> eyeHunterSeeTicks = new HashMap<>();
    private final Map<UUID, Long> eyeHunterNextShotAt = new HashMap<>();
    private final Map<UUID, UUID> clownBallHolograms = new HashMap<>();
    /** Clown TNT item UUID -> detonate-at epoch ms (0 while still in flight / not landed). */
    private final Map<UUID, Long> clownBallExplodeAt = new HashMap<>();
    /** Clown TNT item UUID -> airborne safety deadline epoch ms for starting the ground fuse. */
    private final Map<UUID, Long> clownBallAirUntil = new HashMap<>();
    private final Map<UUID, Long> clownWindupEnds = new HashMap<>();
    private final Map<UUID, Long> clownNextThrowAt = new HashMap<>();
    private final List<BlazeGroundFire> blazeGroundFires = new ArrayList<>();
    private final Map<UUID, BlazeVolleyState> blazeVolleys = new HashMap<>();
    private final NamespacedKey mobArrowKey;
    private final NamespacedKey eyeHunterSpeedLockKey;
    private final NamespacedKey clownBallKey;
    /** Per-throw ItemStack PDC id so two ground TNT items never merge into one stack. */
    private final NamespacedKey clownBallStackKey;
    private final Map<UUID, Long> rainbowVolleyNextAt = new HashMap<>();
    private final Set<UUID> rainbowVolleyInFlight = new HashSet<>();
    private final Map<UUID, Integer> rainbowVolleyTokens = new HashMap<>();
    private final Set<BukkitTask> rainbowVolleyTasks = new HashSet<>();
    private static final double CHARGED_CREEPER_TRIGGER_DISTANCE = 3.0;
    private int rainbowVolleySequence;

    private static final VolleySpec RAINBOW_VOLLEY_SPEC = new VolleySpec(
            RangedVolleyRules.VOLLEY_INTERVAL_MILLIS, RangedVolleyRules.VOLLEY_SIZE,
            RangedVolleyRules.SHOT_INTERVAL_TICKS, RangedVolleyRules.SHOT_DAMAGE,
            RangedVolleyRules.SPREAD_DEGREES, RangedVolleyRules.MAX_TARGET_DISTANCE);

    /** One Blaze ground-fire hazard created by a fireball impact. */
    private static final class BlazeGroundFire {
        private final Location center;
        private final UUID ownerId;
        private final long expiresAt;
        /** Fire block placed by this hazard (restored when it expires). */
        private final BlockPos fireBlock;
        private long nextPulseAt;

        private BlazeGroundFire(final Location center, final UUID ownerId, final long expiresAt,
                                final BlockPos fireBlock, final long nextPulseAt) {
            this.center = center.clone();
            this.ownerId = ownerId;
            this.expiresAt = expiresAt;
            this.fireBlock = fireBlock;
            this.nextPulseAt = nextPulseAt;
        }
    }

    /** Three-shot Blaze volley state (one in-flight volley per Blaze). */
    private static final class BlazeVolleyState {
        private int shotsLeft;
        private long nextShotAt;
        private long nextVolleyAt;
        private UUID targetId;
    }

    // -------------------------------------------------- hit-scan volley helpers

    /**
     * Parameters of one hit-scan volley family. Rainbow Zombie reads its
     * numbers from {@link RangedVolleyRules}, the Space Blaster family from
     * {@link SpaceBlasterRules}; the scheduler/ray-trace code below is shared.
     */
    private record VolleySpec(long intervalMillis, int volleySize, int shotIntervalTicks,
                              double shotDamage, double spreadDegrees, double maxDistance) {
        int shotDelayTicks(final int shotIndex) {
            return Math.max(0, shotIndex) * shotIntervalTicks;
        }
    }

    /** Result of one hit-scan ray: where the bolt ended and which participant (if any) it hit. */
    private record BoltTrace(Location impact, Player hitPlayer, boolean hitBlock) {
    }


    public ZombieRangedService(final GameManager host) {
        if (host == null) {
            throw new NullPointerException("host");
        }
        this.host = host;
        this.mobArrowKey = new NamespacedKey(host.plugin(), "aa_eye_hunter_arrow");
        this.clownBallKey = new NamespacedKey(host.plugin(), "aa_clown_ball");
        this.clownBallStackKey = new NamespacedKey(host.plugin(), "aa_clown_tnt_stack");
        this.eyeHunterSpeedLockKey = new NamespacedKey(host.plugin(), "aa_eye_hunter_speed_lock");
    }

    private static void cancelTask(final BukkitTask task) {
        if (task != null) {
            try {
                task.cancel();
            } catch (final RuntimeException ignored) {
                // already cancelled
            }
        }
    }

    public void scheduleFirstVolley(final UUID id, final ZombieKind kind) {
        final long now = System.currentTimeMillis();
        if (kind == ZombieKind.RAINBOW_ZOMBIE) {
            rainbowVolleyNextAt.put(id, now + RangedVolleyRules.VOLLEY_INTERVAL_MILLIS);
        } else if (SpaceBlasterRules.isSpaceBlaster(kind)) {
            rainbowVolleyNextAt.put(id, SpaceBlasterRules.nextVolleyAt(kind, now,
                    spaceBlasterTimerJitterEnabled()));
        }
    }

    /**
     * Whether the current session runs the Enhanced-only Space Blaster timer
     * jitter: the {@code space_blaster_timer_jitter} option is on in the
     * session's frozen snapshot and applies to this map (AA only). Official
     * leaves it off, which keeps the original fixed 4.5 s / 1.5 s timers.
     */
    private boolean spaceBlasterTimerJitterEnabled() {
        final GameSession session = host.session();
        return session != null
                && GameplayOption.SPACE_BLASTER_TIMER_JITTER.appliesTo(session.getMapId())
                && session.getGameplayOptions().isEnabled(GameplayOption.SPACE_BLASTER_TIMER_JITTER);
    }

    public void clearSpecialMobNextAt() {
        specialMobNextAt.clear();
    }

    /** Ink is the squid's sole attack. The hidden carrier cannot melee. */
    private boolean chaglugluInkPulse(final LivingEntity squid) {
        if (host.session() == null || host.session().getPhase() != GamePhase.RUNNING) {
            return false;
        }
        final World world = squid.getWorld();
        final Player target = nearestVolleyTarget(squid, SpecialMobRules.CHAGLUGLU_INK_RANGE);
        if (target == null || target.getWorld() != world) {
            return false;
        }
        final Location from = squid.getEyeLocation();
        final Vector delta = target.getEyeLocation().toVector().subtract(from.toVector());
        final double length = delta.length();
        if (length > 0.05) {
            final Vector step = delta.clone().normalize().multiply(0.45);
            final Location point = from.clone();
            final int count = Math.min(32, (int) Math.ceil(length / 0.45));
            for (int i = 0; i < count; i++) {
                point.add(step);
                world.spawnParticle(Particle.SQUID_INK, point, 2, 0.06, 0.06, 0.06, 0.01);
            }
        }
        world.playSound(from, Sound.ENTITY_SQUID_SQUIRT, 1.0f, 0.85f);
        final int ticks = SpecialMobRules.chaglugluInkBlindnessTicks(ThreadLocalRandom.current());
        final PotionEffect current = target.getPotionEffect(PotionEffectType.BLINDNESS);
        if (current == null || current.getDuration() < ticks) {
            target.addPotionEffect(new PotionEffect(PotionEffectType.BLINDNESS,
                    ticks, 0, false, true, true));
        }
        final int round = host.session().getRound();
        final double damage = StrengthRules.chaglugluInkDamage(round);
        if (!host.session().isAlienArcadium()) {
            target.setNoDamageTicks(0);
        }
        target.damage(damage, squid);
        host.plugin().getLogger().fine("[chagluglu] ink hit " + target.getName() + " for "
                + String.format(Locale.ROOT, "%.1f", damage)
                + " (3.0*(1+Strength/35), round " + round + ") + blindness "
                + (ticks * 50) + "ms (real 0.4-0.7 s window)");
        return true;
    }

    /**
     * Volley parameters for {@code kind}, or null when the kind does not use
     * the hit-scan volley engine (Rainbow Zombie, Space Blaster, Mini Space
     * Blaster only).
     */
    private static VolleySpec volleySpec(final ZombieKind kind) {
        if (kind == ZombieKind.RAINBOW_ZOMBIE) {
            return RAINBOW_VOLLEY_SPEC;
        }
        if (SpaceBlasterRules.isSpaceBlaster(kind)) {
            return new VolleySpec(SpaceBlasterRules.volleyIntervalMillis(kind), SpaceBlasterRules.VOLLEY_SIZE,
                    SpaceBlasterRules.SHOT_INTERVAL_TICKS, SpaceBlasterRules.shotDamage(kind),
                    SpaceBlasterRules.SPREAD_DEGREES, SpaceBlasterRules.MAX_TARGET_DISTANCE);
        }
        return null;
    }

    /** Space-blaster plasma streak: cyan-to-white DUST_COLOR_TRANSITION with an END_ROD core. */
    private void drawSpaceBlasterBolt(final Location from, final Location to) {
        if (from == null || to == null || from.getWorld() == null || to.getWorld() != from.getWorld()) {
            return;
        }
        final World world = from.getWorld();
        final Vector delta = to.toVector().subtract(from.toVector());
        final double length = delta.length();
        if (length < 0.05) {
            return;
        }
        final double spacing = 0.25;
        final Vector step = delta.clone().normalize().multiply(spacing);
        final int count = (int) Math.floor(length / spacing);
        final Location point = from.clone();
        for (int i = 0; i <= count; i++) {
            point.add(step);
            world.spawnParticle(Particle.DUST_COLOR_TRANSITION, point, 1, 0.0, 0.0, 0.0, 0.0,
                    new Particle.DustTransition(Color.fromRGB(0x66E0FF), Color.fromRGB(0xFFFFFF), 1.1f));
            if (i % 3 == 0) {
                world.spawnParticle(Particle.END_ROD, point, 1, 0.0, 0.0, 0.0, 0.0);
            }
        }
    }

    /**
     * GameListener bridge for EntityDamageByEntityEvent where the damager is a
     * projectile. AA Ghasts use one controlled blast, Blaze fireballs replace
     * the direct hit, and Eye Hunter arrows keep velocity-based damage.
     */
    public void handleMobProjectileAttack(final EntityDamageByEntityEvent event,
                                          final Projectile projectile) {
        if (event == null || projectile == null) {
            return;
        }
        final var pdc = projectile.getPersistentDataContainer();
        if (host.session() != null && host.session().isAlienArcadium() && host.isGhastFireball(projectile)) {
            // One blast from ExplosionPrimeEvent, no extra vanilla direct hit.
            event.setCancelled(true);
            return;
        }
        if (pdc.has(mobArrowKey, PersistentDataType.STRING)) {
            if (!isEligiblePlayerTarget(event.getEntity())) {
                event.setCancelled(true);
            }
            return;
        }
        if (pdc.has(host.blazeFireballKey(), PersistentDataType.STRING)) {
            // Normal base is 18 HP. Replacement BASE must include difficulty.
            // Overwrite the event damage in place (killer attribution stays the
            // fireball's causing entity = the tracked Blaze) and start the 4 s
            // ground fire at the impact point.
            if (!isEligiblePlayerTarget(event.getEntity())) {
                event.setCancelled(true);
                return;
            }
            event.setDamage(host.session().isAlienArcadium()
                    ? AaDamageRules.blazeImpact(host.session().getDifficulty())
                    : FireballRules.blazeFireballDamage());
            igniteBlazeGround(projectile.getLocation().clone(), blazeOwnerIdOf(projectile));
        }
    }

    /** Removes live Clown thrown TNT items owned by {@code ownerId} (or all when null) and their holograms. */
    private void removeClownBallsOwnedBy(final UUID ownerId) {
        final String ownerText = ownerId == null ? null : ownerId.toString();
        final Iterator<UUID> iterator = clownBallExplodeAt.keySet().iterator();
        while (iterator.hasNext()) {
            final UUID itemId = iterator.next();
            clownBallAirUntil.remove(itemId);
            final Entity entity = Bukkit.getEntity(itemId);
            if (entity == null) {
                removeClownBallHologram(itemId);
                iterator.remove();
                continue;
            }
            final String rawOwner = entity.getPersistentDataContainer()
                    .get(clownBallKey, PersistentDataType.STRING);
            if (ownerText == null || ownerText.equals(rawOwner)) {
                removeClownBallHologram(itemId);
                if (entity.isValid()) {
                    entity.remove();
                }
                iterator.remove();
            }
        }
    }

    /**
     * Task-35 Eye Hunter custom 1.8-style bow loop (runs every tick from the
     * existing 1-tick task). A living tracked Eye Hunter that continuously sees
     * a live participant within 15 blocks for 20 ticks stops pathfinding/goals
     * (AI off) and fires plugin()-spawned arrows on the distance-scaled 20..60
     * tick cooldown ({@link RangedVolleyRules#eyeHunterCooldownTicks(double)}).
     * Like 1.8 EntityAIArrowAttack, the first cooldown is computed when the
     * target is acquired (so a far target waits up to 60 ticks, not a fixed
     * 20-tick grace) and is restarted after sight/range is lost.
     * When sight/range is lost its AI is restored so the normal
     * {@code maintainZombies} pathfinding walks it closer. Vanilla skeleton
     * bow shots are cancelled by {@code GameListener} -> {@link #isCustomBowMob}.
     */
    private void tickEyeHunters(final long now) {
        if (host.session() == null || host.cleaningUp() || host.session().getPhase() != GamePhase.RUNNING) {
            return;
        }
        for (final TrackedZombie tracked : new ArrayList<>(host.zombies().values())) {
            if (tracked.kind() != ZombieKind.EYE_HUNTER) {
                continue;
            }
            final LivingEntity shooter = tracked.entity();
            if (shooter == null || !shooter.isValid() || shooter.isDead()) {
                if (shooter != null) {
                    eyeHunterSeeTicks.remove(shooter.getUniqueId());
                    eyeHunterNextShotAt.remove(shooter.getUniqueId());
                }
                continue;
            }
            final UUID id = shooter.getUniqueId();
            // Must break & exit the window before rooting/shooting/locking players (prevents wall-locking in windows!)
            if (isOutsideWindow(shooter.getLocation())) {
                removeEyeHunterSpeedLock(shooter);
                eyeHunterSeeTicks.put(id, 0);
                eyeHunterNextShotAt.remove(id);
                if (shooter instanceof Mob mob) {
                    if (mob.getTarget() != null) {
                        mob.setTarget(null);
                    }
                    if (!mob.hasAI()) {
                        mob.setAI(true);
                        mob.setAware(true);
                    }
                }
                continue;
            }
            final Player target = host.nearestAlivePlayer(shooter.getLocation());
            final double distanceSq = target == null ? Double.MAX_VALUE
                    : shooter.getLocation().distanceSquared(target.getLocation());
            final boolean sees = target != null && isEligiblePlayerTarget(target)
                    && RangedVolleyRules.eyeHunterInRange(distanceSq)
                    && shooter.hasLineOfSight(target);
            if (!sees) {
                removeEyeHunterSpeedLock(shooter);
                eyeHunterSeeTicks.put(id, 0);
                eyeHunterNextShotAt.remove(id);
                if (shooter instanceof Mob mob) {
                    if (!mob.hasAI()) {
                        mob.setAI(true);
                        mob.setAware(true);
                    }
                    if (target != null && isEligiblePlayerTarget(target)
                            && !target.equals(mob.getTarget())) {
                        mob.setTarget(target);
                    }
                }
                continue;
            }
            // 2026-12-23 combined feedback: clear line of sight + ability to
            // attack grants a -100% MOVEMENT_SPEED attribute modifier using
            // add_multiplied_total (Bukkit's MULTIPLY_SCALAR_1), rooting the
            // Eye Hunter in EZ/Normal. RIP ignores this rule and keeps the
            // normal 1.9+ skeleton strafe/move-and-shoot AI (never rooted, no
            // setAI(false) either).
            if (DifficultyRules.eyeHunterHoldsStillWhenAbleToAttack(host.session().getDifficulty())) {
                applyEyeHunterSpeedLock(shooter);
            } else {
                removeEyeHunterSpeedLock(shooter);
            }
            final double distance = Math.sqrt(Math.max(0.0, distanceSq));
            if (!eyeHunterNextShotAt.containsKey(id)) {
                // 1.8 EntityAIArrowAttack: rangedAttackTime < 0 -> initial
                // cooldown = floor(distanceRatio * 40 + 20) ticks.
                eyeHunterNextShotAt.put(id, now + RangedVolleyRules.eyeHunterCooldownMillis(distance));
            }
            final int seen = Math.min(RangedVolleyRules.EYE_HUNTER_SEE_TICKS,
                    eyeHunterSeeTicks.getOrDefault(id, 0) + 1);
            eyeHunterSeeTicks.put(id, seen);
            if (shooter instanceof Mob mob) {
                if (!target.equals(mob.getTarget())) {
                    mob.setTarget(target);
                }
                // The hold-still state is expressed by the speed attribute
                // modifier above, not by disabling AI. Keep the AI available
                // so RIP retains the mobile 1.9+ bow movement and EZ/Normal
                // resumes walking immediately when line of sight is lost.
                if (!mob.hasAI()) {
                    mob.setAI(true);
                    mob.setAware(true);
                }
            }
            if (seen < RangedVolleyRules.EYE_HUNTER_SEE_TICKS) {
                continue;
            }
            if (now < eyeHunterNextShotAt.getOrDefault(id, 0L)) {
                continue;
            }
            fireEyeHunterArrow(shooter, target, distance);
            eyeHunterNextShotAt.put(id, now + RangedVolleyRules.eyeHunterCooldownMillis(distance));
        }
    }

    /**
     * One pass of the hit-scan volley state machine for Rainbow Zombie, Space
     * Blaster and Mini Space Blaster: when the zombie's cooldown has elapsed,
     * one volley is started at the nearest living participant within its
     * effective range with a clear line of sight. No-op for every other kind,
     * and never re-enters while a volley is still in flight. The actual shot
     * is delivered from a scheduled task (see {@link #startRainbowVolley}), so
     * a hit can never run while {@code maintainZombies} is iterating the
     * tracked zombies().
     */
    public void maintainRangedVolley(final TrackedZombie tracked, final LivingEntity entity,
                                        final long now) {
        if (tracked == null || entity == null) {
            return;
        }
        final VolleySpec spec = volleySpec(tracked.kind());
        if (spec == null) {
            return;
        }
        if (host.session() == null || host.session().getPhase() != GamePhase.RUNNING) {
            return;
        }
        // Ranged shooters (Rainbow Zombie / Space Blaster / Mini Space Blaster) must break & exit
        // the window room first before firing volleys!
        if (isOutsideWindow(entity.getLocation())) {
            return;
        }
        final UUID id = entity.getUniqueId();
        if (rainbowVolleyInFlight.contains(id)) {
            return; // one volley in flight per zombie (token guard against duplicates)
        }
        if (!RangedVolleyRules.ready(rainbowVolleyNextAt.getOrDefault(id, 0L), now)) {
            return;
        }
        // Move the deadline forward even if there is no target this tick, so a
        // zombie without line of sight waits a full interval instead of
        // re-checking (and potentially firing late) every 10 ticks. Every
        // Space Blaster family interval (normal and Mini) rolls a fresh
        // ±0.3 s jitter only when the Enhanced timer-jitter option is on;
        // Official keeps the fixed base interval. The Rainbow Zombie keeps
        // its fixed 5 s timer.
        final long nextDeadline = SpaceBlasterRules.isSpaceBlaster(tracked.kind())
                ? SpaceBlasterRules.nextVolleyAt(tracked.kind(), now,
                        spaceBlasterTimerJitterEnabled())
                : now + spec.intervalMillis();
        rainbowVolleyNextAt.put(id, nextDeadline);
        final Player target = nearestVolleyTarget(entity, spec.maxDistance());
        if (target == null) {
            return;
        }
        startRainbowVolley(entity, target, id, spec, tracked.kind());
    }

    /** Rainbow rifle-style streak: DUST_COLOR_TRANSITION advancing along the bolt. */
    private void drawRainbowBolt(final Location from, final Location to, final int shotIndex) {
        if (from == null || to == null || from.getWorld() == null || to.getWorld() != from.getWorld()) {
            return;
        }
        final World world = from.getWorld();
        final Vector delta = to.toVector().subtract(from.toVector());
        final double length = delta.length();
        if (length < 0.05) {
            return;
        }
        final double spacing = 0.35;
        final Vector step = delta.clone().normalize().multiply(spacing);
        final int count = (int) Math.floor(length / spacing);
        final Location point = from.clone();
        for (int i = 0; i <= count; i++) {
            point.add(step);
            final int frame = host.rainbowArmorFrame() + shotIndex * 20 + i * 6;
            world.spawnParticle(Particle.DUST_COLOR_TRANSITION, point, 1, 0.0, 0.0, 0.0, 0.0,
                    new Particle.DustTransition(
                            Color.fromRGB(RainbowArmorPalette.colorAt(frame)),
                            Color.fromRGB(RainbowArmorPalette.colorAt(frame + 8)), 0.9f));
        }
    }

    /**
     * Nearest living participant within {@code maxDistance} blocks of
     * {@code shooter} that it has a clear line of sight to, or null.
     */
    public Player nearestVolleyTarget(final LivingEntity shooter, final double maxDistance) {
        if (host.session() == null || shooter == null) {
            return null;
        }
        final Location from = shooter.getLocation();
        final double maxDistanceSq = maxDistance * maxDistance;
        Player best = null;
        double bestDistanceSq = Double.MAX_VALUE;
        for (final GamePlayer gp : host.session().getPlayers()) {
            if (gp.isDowned()) {
                continue;
            }
            final Player player = Bukkit.getPlayer(gp.getUuid());
            if (player == null || !player.isOnline() || player.isDead()
                    || (player.getGameMode() == GameMode.SPECTATOR || player.getGameMode() == GameMode.CREATIVE)) {
                continue;
            }
            if (player.getWorld() != from.getWorld()) {
                continue;
            }
            final double distanceSq = player.getLocation().distanceSquared(from);
            if (!(distanceSq <= maxDistanceSq) || distanceSq >= bestDistanceSq) {
                continue;
            }
            if (!shooter.hasLineOfSight(player)) {
                continue;
            }
            bestDistanceSq = distanceSq;
            best = player;
        }
        return best;
    }

    /**
     * Ticks Blaze ground-fire patches: every 0.5 s each living participant
     * inside the 1.0-block fire footprint takes 1.0 HP (2.0 HP/s) attributed to
     * the owning Blaze; at 4.0 s the placed Fire block is restored/extinguished.
     * A patch whose Blaze died / left tracking is cleared immediately.
     */
    private void tickBlazeGroundFires(final long now) {
        if (blazeGroundFires.isEmpty()) {
            return;
        }
        for (final BlazeGroundFire fire : new ArrayList<>(blazeGroundFires)) {
            if (!blazeGroundFires.contains(fire)) {
                continue;
            }
            if (now >= fire.expiresAt || host.session() == null
                    || host.session().getPhase() != GamePhase.RUNNING) {
                restoreBlazeFireBlock(fire);
                blazeGroundFires.remove(fire);
                continue;
            }
            final LivingEntity owner = liveTrackedOwner(fire.ownerId, ZombieKind.BLAZE);
            final World world = fire.center.getWorld();
            if (owner == null || world == null) {
                restoreBlazeFireBlock(fire);
                blazeGroundFires.remove(fire);
                continue;
            }
            if (now >= fire.nextPulseAt) {
                fire.nextPulseAt = now + FireballRules.BLAZE_GROUND_FIRE_PULSE_MILLIS;
                for (final GamePlayer gp : host.session().getPlayers()) {
                    if (gp.isDowned()) {
                        continue;
                    }
                    final Player player = Bukkit.getPlayer(gp.getUuid());
                    if (player == null || !player.isOnline() || player.isDead()
                            || player.getWorld() != world
                            || (player.getGameMode() == GameMode.SPECTATOR || player.getGameMode() == GameMode.CREATIVE)) {
                        continue;
                    }
                    if (!FireballRules.isInBlazeGroundFire(
                            player.getLocation().distance(fire.center))) {
                        continue;
                    }
                    if (!host.session().isAlienArcadium()) {
                        player.setNoDamageTicks(0);
                    }
                    player.setFireTicks(Math.max(player.getFireTicks(),
                            FireballRules.BLAZE_GROUND_FIRE_FIRE_TICKS));
                    host.blazeBurnAttributedUntil().put(player.getUniqueId(),
                            now + FireballRules.BLAZE_GROUND_FIRE_FIRE_TICKS * 50L + 500L);
                    player.damage(FireballRules.BLAZE_GROUND_FIRE_DAMAGE, owner);
                    if (host.session() == null || host.session().getPhase() != GamePhase.RUNNING) {
                        return;
                    }
                }
            }
        }
    }

    /**
     * Clown TNT throw (2026-12-25 {@code tofix (1)}): spawns one unpickupable
     * {@link org.bukkit.entity.Item} showing the supplied "Coffee TNT" player
     * head and lobs it toward ground level at {@code target}'s feet over
     * {@link SpecialMobRules#CLOWN_TNT_FLIGHT_TICKS} ticks. It does NOT explode
     * on impact and does not explode in mid-air at release+1 s: once the item
     * touches ground ({@code isOnGround()}), {@link #tickClownBalls} starts a
     * random 1.0–2.0 s fuse (accompanied by lava particles) and detonates it
     * through {@link #explodeClownBallItem}. No primed-TNT entity or vanilla
     * explosion is involved, and a per-throw ItemStack PDC key prevents two
     * landed TNT items from merging into one stack. A {@code TextDisplay}
     * hologram follows the item.
     */
    private boolean throwClownBall(final LivingEntity clown, final Player target, final long now) {
        final World world = clown.getWorld();
        if (target == null || target.getWorld() != world) {
            return false;
        }
        final Location eye = clown.getEyeLocation();
        // Aim at ground level (the player's feet / floor) so the item lands on
        // the floor rather than air-bursting at chest height.
        final Location aim = target.getLocation().clone();
        final Vector delta = aim.toVector().subtract(eye.toVector());
        if (delta.length() < 0.25) {
            return false;
        }
        final Location spawn = eye.clone().add(delta.clone().normalize().multiply(0.7));
        final Vector velocity = clownTntVelocity(spawn, aim);
        final UUID ownerId = clown.getUniqueId();
        // 2026-12-24 user: the thrown item is the same "Coffee TNT" player
        // head as the Clown's held item (profile + custom_name "dummy").
        final ItemStack tntStack = SpecialHead.COFFEE_TNT.createItem();
        final ItemMeta tntMeta = tntStack.getItemMeta();
        tntMeta.getPersistentDataContainer().set(clownBallKey,
                PersistentDataType.STRING, ownerId.toString());
        tntMeta.getPersistentDataContainer().set(clownBallStackKey,
                PersistentDataType.STRING, UUID.randomUUID().toString());
        tntStack.setItemMeta(tntMeta);
        try {
            final org.bukkit.entity.Item tnt = world.spawn(spawn,
                    org.bukkit.entity.Item.class, item -> {
                        item.setItemStack(tntStack);
                        item.setPickupDelay(Short.MAX_VALUE);
                        item.setCanPlayerPickup(false);
                        item.setCanMobPickup(false);
                        item.setWillAge(false);
                        item.setUnlimitedLifetime(true);
                        item.getPersistentDataContainer().set(clownBallKey,
                                PersistentDataType.STRING, ownerId.toString());
            });
            tnt.setVelocity(velocity);
            // 0 = still in flight; the random 1-2 s fuse is rolled on landing.
            clownBallExplodeAt.put(tnt.getUniqueId(), 0L);
            clownBallAirUntil.put(tnt.getUniqueId(),
                    now + SpecialMobRules.CLOWN_TNT_MAX_AIR_TICKS * 50L);
            spawnClownBallHologram(tnt);
            return true;
        } catch (final RuntimeException ex) {
            host.plugin().getLogger().log(Level.WARNING, "Could not launch Clown thrown TNT item", ex);
            return false;
        }
    }

    /** Vertical distance a body launched at {@code vy} travels over {@code ticks} (drag + gravity). */
    private static double tntVerticalTravel(final double vy, final int ticks,
                                            final double drag, final double gravity) {
        double velocity = vy;
        double travelled = 0.0;
        for (int i = 0; i < ticks; i++) {
            velocity *= drag;
            velocity -= gravity;
            travelled += velocity;
        }
        return travelled;
    }

    /**
     * True while {@code where} is on the exterior side of any known window
     * within the generous 64-block exit search radius. A Blaze is held in its
     * board-breaking/walk-out phase until it has genuinely crossed into the
     * building; once inside (or in a debug arena with no window nearby) its
     * normal target, chase and fire behaviour runs.
     */
    public boolean isOutsideWindow(final Location where) {
        if (where == null) {
            return false;
        }
        final WindowRuntime window = host.nearestWindowTo(where, BLAZE_WINDOW_EXIT_SEARCH_RADIUS);
        if (window == null) {
            return false;
        }
        if (!host.isInteriorSide(window, where)) {
            return true;
        }
        // Also treat mobs still perched on the window sill (within 0.9 blocks inward of the board
        // plane and within 2.5 blocks laterally of the window) as not yet exited into the arena!
        if (window.positions.isEmpty()) {
            return false;
        }
        double cx = 0.0;
        double cz = 0.0;
        for (final BlockPos p : window.positions) {
            cx += p.centerX();
            cz += p.centerZ();
        }
        cx /= window.positions.size();
        cz /= window.positions.size();
        final double dx = where.getX() - cx;
        final double dz = where.getZ() - cz;
        if (dx * dx + dz * dz > 2.6 * 2.6) {
            return false;
        }
        final BlockPos t = window.definition.trigger();
        double nx = t.centerX() - cx;
        double nz = t.centerZ() - cz;
        final double len = Math.hypot(nx, nz);
        if (len < 1.0e-6) {
            return false;
        }
        return (dx * (nx / len) + dz * (nz / len)) < 0.95;
    }

    /**
     * Applies the Eye Hunter's -100% movement-speed modifier with
     * {@code add_multiplied_total} semantics. In the Bukkit enum this is
     * {@link AttributeModifier.Operation#MULTIPLY_SCALAR_1}; the total speed
     * becomes {@code speed * (1 - 1.0) = 0}.
     */
    private void applyEyeHunterSpeedLock(final LivingEntity shooter) {
        if (shooter == null) {
            return;
        }
        final AttributeInstance speed = shooter.getAttribute(Attribute.MOVEMENT_SPEED);
        if (speed == null || speed.getModifier(eyeHunterSpeedLockKey) != null) {
            return;
        }
        speed.addTransientModifier(new AttributeModifier(eyeHunterSpeedLockKey, -1.0,
                AttributeModifier.Operation.MULTIPLY_SCALAR_1));
    }

    /**
     * Cancels every task-35 ranged/caster attack artifact: pending hit-scan
     * volleys, tracked arrows / juggling balls / Blaze fireballs (and legacy
     * Ghast fireballs), Clown balls' deadlines, Blaze ground-fire patches and
     * all special-mob timers. Called at round clear and from
     * {@link #clearZombies()} on jump / game over / cleanup.
     */
    public void cancelMobRangedAttacks() {
        cancelRainbowVolleys();
        eyeHunterSeeTicks.clear();
        eyeHunterNextShotAt.clear();
        for (final BlazeGroundFire fire : new ArrayList<>(blazeGroundFires)) {
            restoreBlazeFireBlock(fire);
        }
        for (final UUID itemId : new ArrayList<>(clownBallExplodeAt.keySet())) {
            removeClownBallHologram(itemId);
            final Entity item = Bukkit.getEntity(itemId);
            if (item != null && item.isValid()) {
                item.remove();
            }
        }
        clownBallExplodeAt.clear();
        clownBallAirUntil.clear();
        clownBallHolograms.clear();
        clownWindupEnds.clear();
        clownNextThrowAt.clear();
        blazeVolleys.clear();
        blazeGroundFires.clear();
        host.blazeBurnAttributedUntil().clear();
        specialMobNextAt.clear();
        if (host.activeWorld() == null) {
            return;
        }
        for (final Entity entity : new ArrayList<>(host.activeWorld().getEntities())) {
            if (entity instanceof final Fireball fireball && host.isGhastFireball(fireball)) {
                fireball.remove();
            } else if (entity instanceof Projectile projectile && isManagedMobProjectile(projectile)) {
                projectile.remove();
            }
        }
    }

    /**
     * Traces one hit-scan bolt from {@code shooter}'s eyes toward {@code target}'s
     * eyes with {@code spreadDegrees} of random spread. The ray stops at the
     * first solid block; the first live session() participant within 0.45 blocks
     * of the remaining line is the one hit (so a player standing in the bullet
     * path takes the hit, as the Space Blaster source describes). Returns null
     * only when the aim vector is degenerate. Shared by the Rainbow Zombie
     * bolt and the Space Blaster / Mini Space Blaster bullet.
     */
    private BoltTrace traceHitScanBolt(final LivingEntity shooter, final Player target,
                                       final double spreadDegrees, final double maxDistance) {
        final World world = shooter.getWorld();
        final Location eye = shooter.getEyeLocation();
        final Vector aim = target.getEyeLocation().toVector().subtract(eye.toVector());
        if (aim.lengthSquared() < 1.0E-6) {
            return null;
        }
        final Vector direction = ZombieFxService.spreadDirection(aim.normalize(), spreadDegrees);
        final RayTraceResult blockHit = world.rayTraceBlocks(eye, direction, maxDistance,
                FluidCollisionMode.NEVER, true);
        final double reach = blockHit == null ? maxDistance
                : Math.max(0.0, blockHit.getHitPosition().distance(eye.toVector()));
        final RayTraceResult playerHit = world.rayTraceEntities(eye, direction, reach, 0.45,
                entity -> entity instanceof Player candidate && isVolleyTarget(candidate));
        if (playerHit != null && playerHit.getHitEntity() instanceof Player hit
                && isVolleyTarget(hit)) {
            return new BoltTrace(playerHit.getHitPosition().toLocation(world), hit, false);
        }
        if (blockHit != null) {
            return new BoltTrace(blockHit.getHitPosition().toLocation(world), null, true);
        }
        return new BoltTrace(eye.clone().add(direction.clone().multiply(maxDistance)), null, false);
    }

    /**
     * Task-21 Clown throw loop (every tick): 0.5 s wind-up then one juggling
     * ball, 3.5 s between throws, 14.0 block range / 2.0 block minimum
     * distance, 3.5 block blast with the authoritative Strength falloff.
     */
    private void tickClownThrows(final long now) {
        clownWindupEnds.keySet().removeIf(id -> !host.zombies().containsKey(id));
        clownNextThrowAt.keySet().removeIf(id -> !host.zombies().containsKey(id));
        for (final TrackedZombie tracked : new ArrayList<>(host.zombies().values())) {
            if (tracked.kind() != ZombieKind.CLOWN) {
                continue;
            }
            final LivingEntity clown = tracked.entity();
            if (clown == null || !clown.isValid() || clown.isDead()) {
                continue;
            }
            final UUID id = clown.getUniqueId();
            if (isOutsideWindow(clown.getLocation())) {
                clownWindupEnds.remove(id);
                continue;
            }
            final Long windupEnd = clownWindupEnds.get(id);
            if (windupEnd != null) {
                if (now < windupEnd) {
                    continue;
                }
                clownWindupEnds.remove(id);
                final Player target = nearestVolleyTarget(clown, SpecialMobRules.CLOWN_THROW_RANGE);
                if (target != null
                        && clown.getLocation().distance(target.getLocation())
                        >= SpecialMobRules.CLOWN_THROW_MIN_DISTANCE) {
                    throwClownBall(clown, target, now);
                }
                clownNextThrowAt.put(id, now + SpecialMobRules.CLOWN_THROW_INTERVAL_MILLIS);
                continue;
            }
            final long nextAt = clownNextThrowAt.computeIfAbsent(id,
                    ignored -> now + SpecialMobRules.CLOWN_THROW_INTERVAL_MILLIS);
            if (now < nextAt) {
                continue;
            }
            final Player target = nearestVolleyTarget(clown, SpecialMobRules.CLOWN_THROW_RANGE);
            if (target == null
                    || clown.getLocation().distance(target.getLocation())
                    < SpecialMobRules.CLOWN_THROW_MIN_DISTANCE) {
                clownNextThrowAt.put(id, now + SpecialMobRules.CLOWN_THROW_RETRY_MILLIS);
                continue;
            }
            clownWindupEnds.put(id, now + SpecialMobRules.CLOWN_THROW_WINDUP_MILLIS);
            if (host.session() == null || host.session().getPhase() != GamePhase.RUNNING) {
                return;
            }
        }
    }

    /**
     * 1-tick scheduler for the two periodic special-mob effects (G-02), called
     * from the end of {@link #tickGhastVolleys()} so it shares the existing
     * per-session() 1-tick task and is cancelled by the existing cleanup paths.
     * A newly seen Fire Lord / Guardian gets one full interval of grace before
     * its first pulse (no instant hit on spawn).
     */
    public void tickSpecialMobs(final long now) {
        if (host.session() == null || host.cleaningUp() || host.activeWorld() == null
                || host.session().getPhase() != GamePhase.RUNNING) {
            return;
        }
        final Iterator<Map.Entry<UUID, Long>> stateIterator = specialMobNextAt.entrySet().iterator();
        while (stateIterator.hasNext()) {
            final Map.Entry<UUID, Long> entry = stateIterator.next();
            final TrackedZombie tracked = host.zombies().get(entry.getKey());
            final LivingEntity entity = tracked == null ? null : tracked.entity();
            final boolean special = tracked != null && isPeriodicSpecialKind(tracked.kind());
            if (!special || entity == null || !entity.isValid() || entity.isDead()) {
                stateIterator.remove();
            }
        }
        // Task-35: Eye Hunter custom 1.8-style bow AI runs every tick.
        tickEyeHunters(now);
        if (host.session() == null || host.session().getPhase() != GamePhase.RUNNING) {
            return;
        }
        // Task-21: the three authoritative caster/ranged mobs now run every
        // tick through their own small state machines.
        tickChaglugluInk(now);
        tickBlazeVolleys(now);
        tickClownThrows(now);
        tickChargedCreepers(now);
        if (host.session() == null || host.session().getPhase() != GamePhase.RUNNING) {
            return;
        }
        // Snapshot the entries: a damage pulse can down the last player and
        // synchronously clear zombies() / timers (game over). Iterating the live
        // map/list there would throw ConcurrentModificationException.
        for (final Map.Entry<UUID, TrackedZombie> entry : new ArrayList<>(host.zombies().entrySet())) {
            final TrackedZombie tracked = entry.getValue();
            final ZombieKind kind = tracked.kind();
            if (!isPeriodicSpecialKind(kind)) {
                continue;
            }
            final LivingEntity entity = tracked.entity();
            if (entity == null || !entity.isValid() || entity.isDead()) {
                continue;
            }
            // P7 R7-02: entities carrying a per-map profile tag (DE) run their
            // profile laser/aura in DeadEndMobService instead of AA's Fire Lord
            // aura / Guardian laser slot behaviour.
            if (io.github.zombiesaa.zombie.ZombieTags.profileIdFromTags(entity.getScoreboardTags()) != null) {
                continue;
            }
            final long interval = periodicSpecialIntervalMillis(kind);
            final long nextAt = specialMobNextAt.computeIfAbsent(entry.getKey(), id -> now + interval);
            if (now < nextAt) {
                continue;
            }
            final long nextDeadline;
            if (kind == ZombieKind.FIRE_LORD) {
                host.fireLordAuraPulse(entity);
                nextDeadline = now + SpecialMobRules.FIRE_LORD_AURA_INTERVAL_MILLIS;
            } else if (kind == ZombieKind.GUARDIAN_ZOMBIE) {
                final boolean fired = host.guardianLaserPulse(entity);
                nextDeadline = now + (fired
                        ? SpecialMobRules.GUARDIAN_LASER_INTERVAL_MILLIS
                        : SpecialMobRules.GUARDIAN_LASER_RETRY_MILLIS);
            } else {
                continue;
            }
            if (host.session() == null || host.session().getPhase() != GamePhase.RUNNING) {
                return;
            }
            specialMobNextAt.put(entry.getKey(), nextDeadline);
        }
        tickBlazeGroundFires(now);
        if (host.session() == null || host.session().getPhase() != GamePhase.RUNNING) {
            return;
        }
        tickClownBalls(now);
    }

    /** Owner UUID stored on a tagged Blaze fireball, or null. */
    private UUID blazeOwnerIdOf(final Projectile projectile) {
        if (projectile == null) {
            return null;
        }
        final String raw = projectile.getPersistentDataContainer()
                .get(host.blazeFireballKey(), PersistentDataType.STRING);
        if (raw == null) {
            return null;
        }
        try {
            return UUID.fromString(raw);
        } catch (final IllegalArgumentException ignored) {
            return null;
        }
    }

    /** True for a tagged task-35 mob projectile (Eye Hunter arrow / Blaze fireball). */
    public boolean isManagedMobProjectile(final Projectile projectile) {
        if (projectile == null) {
            return false;
        }
        final var pdc = projectile.getPersistentDataContainer();
        return pdc.has(mobArrowKey, PersistentDataType.STRING)
                || pdc.has(host.blazeFireballKey(), PersistentDataType.STRING);
    }

    /**
     * Starts one volley against {@code target}: {@code spec.volleySize()} bolts,
     * each scheduled {@code spec.shotIntervalTicks()} ticks after the previous
     * one (Rainbow Zombie: 3 rainbow bolts, 4 ticks apart; Space Blaster /
     * Mini Space Blaster: 1 bullet, 0 tick delay). A per-zombie token
     * invalidates every pending shot when the zombie dies / the round changes
     * / the session() is cleaned up, and the tracked-entity check in the task
     * makes sure a dead or removed Space Blaster never fires posthumously.
     */
    private void startRainbowVolley(final LivingEntity shooter, final Player target, final UUID id,
                                    final VolleySpec spec, final ZombieKind kind) {
        rainbowVolleyInFlight.add(id);
        final int token = ++rainbowVolleySequence;
        rainbowVolleyTokens.put(id, token);
        final int generation = host.waveGeneration();
        // [remake] light visual/audio cue for the Rainbow volley start. The
        // Space Blaster family has no wind-up: its muzzle spark and blaster
        // sound play with the single shot in fireSpaceBlasterBolt().
        if (kind == ZombieKind.RAINBOW_ZOMBIE) {
            final Location eye = shooter.getEyeLocation();
            shooter.getWorld().spawnParticle(Particle.DUST, eye, 10, 0.25, 0.25, 0.25,
                    new Particle.DustOptions(
                            Color.fromRGB(RainbowArmorPalette.colorAt(host.rainbowArmorFrame())), 1.0f));
            host.playWorldSound(eye, Sound.ENTITY_FIREWORK_ROCKET_LAUNCH, 0.45f, 1.6f);
        }
        for (int i = 0; i < spec.volleySize(); i++) {
            final int shotIndex = i;
            final BukkitTask[] holder = new BukkitTask[1];
            holder[0] = Bukkit.getScheduler().runTaskLater(host.plugin(), () -> {
                rainbowVolleyTasks.remove(holder[0]);
                if (generation != host.waveGeneration() || host.session() == null
                        || host.session().getPhase() != GamePhase.RUNNING) {
                    finishRainbowVolley(id, token);
                    return;
                }
                final TrackedZombie tracked = host.zombies().get(id);
                if (tracked == null || !tracked.entity().isValid() || tracked.entity().isDead()) {
                    finishRainbowVolley(id, token);
                    return;
                }
                final Integer current = rainbowVolleyTokens.get(id);
                if (current == null || current.intValue() != token) {
                    return;
                }
                if (!target.isOnline() || target.isDead()
                        || target.getGameMode() == GameMode.SPECTATOR || target.getGameMode() == GameMode.CREATIVE
                        || tracked.entity().getWorld() != target.getWorld()) {
                    finishRainbowVolley(id, token);
                    return;
                }
                if (kind == ZombieKind.RAINBOW_ZOMBIE) {
                    fireRainbowBolt(tracked.entity(), target, shotIndex);
                } else {
                    fireSpaceBlasterBolt(tracked.entity(), target, spec, kind);
                }
                if (shotIndex >= spec.volleySize() - 1) {
                    finishRainbowVolley(id, token);
                }
            }, spec.shotDelayTicks(i));
            rainbowVolleyTasks.add(holder[0]);
        }
    }

    /**
     * Detonates one tagged Clown thrown TNT item: authoritative radius 3.5
     * with {@code max × max(0.3, 1 − d/3.5)} player-only damage (max =
     * {@code 3.0×(1+Strength/20)} for the current round), explosion
     * particles/sound (including lava particles), no block damage and no
     * damage to other session() zombies(). Called by {@link #tickClownBalls}
     * only after the item has landed and its random 1.0–2.0 s post-landing
     * fuse has expired. The item entity is removed and the blast is fully
     * custom — no primed TNT or vanilla explosion event is involved.
     */
    private void explodeClownBallItem(final org.bukkit.entity.Item tntItem) {
        if (tntItem == null) {
            return;
        }
        final UUID itemId = tntItem.getUniqueId();
        clownBallExplodeAt.remove(itemId);
        clownBallAirUntil.remove(itemId);
        removeClownBallHologram(itemId);
        final World world = tntItem.getWorld();
        final Location center = tntItem.getLocation().clone();
        final String rawOwner = tntItem.getPersistentDataContainer()
                .get(clownBallKey, PersistentDataType.STRING);
        LivingEntity owner = null;
        if (rawOwner != null) {
            try {
                final UUID ownerId = UUID.fromString(rawOwner);
                final Entity ownerEntity = Bukkit.getEntity(ownerId);
                final TrackedZombie ownerTracked = host.zombies().get(ownerId);
                if (ownerEntity instanceof LivingEntity living && living.isValid() && !living.isDead()
                        && ownerTracked != null && ownerTracked.kind() == ZombieKind.CLOWN) {
                    owner = living;
                }
            } catch (final IllegalArgumentException ignored) {
                owner = null;
            }
        }
        if (tntItem.isValid()) {
            tntItem.remove();
        }
        if (owner == null || world == null || host.session() == null
                || host.session().getPhase() != GamePhase.RUNNING) {
            return;
        }
        final int round = host.session().getRound();
        // 2026-12-22 user: Clown blasts no longer ignore invulnerability
        // frames. Do NOT reset noDamageTicks here: vanilla then keeps the
        // strongest blast inside the window and drops weaker/equal ones,
        // while any unrelated damage source's i-frames also stay intact.
        damagePlayersAround(center, d -> StrengthRules.clownBallDamage(d, round), owner, false);
        world.spawnParticle(Particle.EXPLOSION, center.clone().add(0.0, 0.3, 0.0), 1, 0.0, 0.0, 0.0, 0.0);
        world.spawnParticle(Particle.FLAME, center, 12, 1.0, 0.35, 1.0, 0.03);
        world.spawnParticle(Particle.LARGE_SMOKE, center, 8, 0.8, 0.35, 0.8, 0.025);
        world.spawnParticle(Particle.LAVA, center.clone().add(0.0, 0.2, 0.0), 10, 0.35, 0.15, 0.35, 0.0);
        world.playSound(center, Sound.ENTITY_GENERIC_EXPLODE, 1.0f, 1.05f);
        host.plugin().getLogger().fine("[clown] thrown TNT item exploded at " + center.getBlockX() + ","
                + center.getBlockY() + "," + center.getBlockZ()
                + " (radius " + StrengthRules.CLOWN_BALL_RADIUS + ", max "
                + String.format(Locale.ROOT, "%.2f", StrengthRules.clownBallMaxDamage(round))
                + " at round " + round + ", player-only)");
    }

    /**
     * Controlled Blaze fireball impact (task-21): no block-breaking explosion
     * (vanilla prime cancelled) and no monster damage; the impact starts the
     * authoritative 4.0 s ground fire below the hit point. Player direct hits
     * are handled at 18.0 HP on Normal in {@code handleMobProjectileAttack}.
     */
    public void detonateBlazeFireball(final Fireball fireball) {
        if (fireball == null) {
            return;
        }
        final Location center = fireball.getLocation().clone();
        final World world = center.getWorld();
        if (world == null) {
            return;
        }
        final String rawOwner = fireball.getPersistentDataContainer()
                .get(host.blazeFireballKey(), PersistentDataType.STRING);
        UUID ownerId = null;
        if (rawOwner != null) {
            try {
                ownerId = UUID.fromString(rawOwner);
            } catch (final IllegalArgumentException ignored) {
                ownerId = null;
            }
        }
        LivingEntity shooter = liveTrackedOwner(ownerId, ZombieKind.BLAZE);
        if (shooter == null) {
            final ProjectileSource source = fireball.getShooter();
            if (source instanceof LivingEntity living && living.isValid() && !living.isDead()) {
                final TrackedZombie tracked = host.zombies().get(living.getUniqueId());
                if (tracked != null && tracked.kind() == ZombieKind.BLAZE) {
                    shooter = living;
                    if (ownerId == null) {
                        ownerId = living.getUniqueId();
                    }
                }
            }
        }
        if (shooter == null) {
            // Owner died / round no longer has it: no post-death blast.
            return;
        }
        if (ownerId == null) {
            ownerId = shooter.getUniqueId();
        }
        igniteBlazeGround(center, ownerId);
        world.spawnParticle(Particle.SMALL_FLAME, center, 8, 0.35, 0.25, 0.35, 0.02);
        world.spawnParticle(Particle.SMOKE, center, 5, 0.3, 0.2, 0.3, 0.02);
        world.playSound(center, Sound.ENTITY_GENERIC_EXPLODE, 0.7f, 1.3f);
        host.plugin().getLogger().fine("[blaze] fireball landed at " + center.getBlockX() + ","
                + center.getBlockY() + "," + center.getBlockZ()
                + " (ground fire " + FireballRules.BLAZE_GROUND_FIRE_DURATION_MILLIS
                + " ms, 1.0 HP/0.5 s, player-only)");
    }

    /** True when {@code player} stands inside one of the Blaze ground-fire patches. */
    public boolean isInBlazeGroundFire(final Player player) {
        return isInsideBlazeGroundFire(player);
    }

    /** GameListener bridge: ProjectileHitEvent for our tagged Blaze fireballs (Clown throws a TNT item, not a projectile). */
    public void handleMobProjectileHit(final Projectile projectile) {
        if (projectile == null) {
            return;
        }
        if (projectile.getPersistentDataContainer()
                .has(host.blazeFireballKey(), PersistentDataType.STRING)) {
            // Task-21: a Blaze fireball landing starts the 4 s ground fire at
            // the first solid floor (deduplicated with the damage bridge).
            igniteBlazeGround(projectile.getLocation().clone(), blazeOwnerIdOf(projectile));
        }
    }

    /** Removes only the plugin()'s hold-still modifier, restoring normal movement. */
    private void removeEyeHunterSpeedLock(final LivingEntity shooter) {
        if (shooter == null) {
            return;
        }
        final AttributeInstance speed = shooter.getAttribute(Attribute.MOVEMENT_SPEED);
        if (speed != null && speed.getModifier(eyeHunterSpeedLockKey) != null) {
            speed.removeModifier(eyeHunterSpeedLockKey);
        }
    }

    /** True when {@code entity} is a tracked Eye Hunter whose vanilla bow shots are replaced by our arrow scheduler. */
    public boolean isCustomBowMob(final Entity entity) {
        if (entity == null) {
            return false;
        }
        final TrackedZombie tracked = host.zombies().get(entity.getUniqueId());
        return tracked != null && tracked.kind() == ZombieKind.EYE_HUNTER;
    }

    /** Cyan/white impact burst for a Space Blaster bullet (hit-scan, so the hit needs its own cue). */
    private void spawnSpaceBlasterBurst(final Location at) {
        if (at == null || at.getWorld() == null) {
            return;
        }
        final World world = at.getWorld();
        world.spawnParticle(Particle.DUST_COLOR_TRANSITION, at, 10, 0.22, 0.22, 0.22, 0.0,
                new Particle.DustTransition(Color.fromRGB(0x66E0FF), Color.fromRGB(0xFFFFFF), 1.0f));
        world.spawnParticle(Particle.END_ROD, at, 5, 0.18, 0.18, 0.18, 0.02);
        world.spawnParticle(Particle.CRIT, at, 4, 0.2, 0.2, 0.2, 0.05);
    }

    /**
     * Task-21 Blaze volley loop (every tick). Each Blaze fires a 3-shot volley
     * 0.3 s apart with ±12° spread; after the third shot the next volley is
     * 5.0 s away. Range 24.0 blocks, line of sight required. Vanilla Blaze
     * fireballs are cancelled by {@code GameListener} so only this controlled
     * path damages players (18.0 direct hit on Normal + 4 s ground fire).
     */
    private void tickBlazeVolleys(final long now) {
        blazeVolleys.keySet().removeIf(id -> {
            final TrackedZombie tracked = host.zombies().get(id);
            return tracked == null || tracked.kind() != ZombieKind.BLAZE
                    || tracked.entity() == null || !tracked.entity().isValid()
                    || tracked.entity().isDead();
        });
        for (final TrackedZombie tracked : new ArrayList<>(host.zombies().values())) {
            if (tracked.kind() != ZombieKind.BLAZE) {
                continue;
            }
            final LivingEntity blaze = tracked.entity();
            if (blaze == null || !blaze.isValid() || blaze.isDead()) {
                continue;
            }
            final UUID id = blaze.getUniqueId();
            if (isOutsideWindow(blaze.getLocation())) {
                // Still outside a window: only finish breaking out. Cancel any
                // in-flight volley state; once inside a new state starts after
                // the normal short retry delay.
                blazeVolleys.remove(id);
                continue;
            }
            final BlazeVolleyState state = blazeVolleys.computeIfAbsent(id,
                    ignored -> new BlazeVolleyState());
            if (state.shotsLeft > 0) {
                if (now < state.nextShotAt) {
                    continue;
                }
                final Player target = Bukkit.getPlayer(state.targetId);
                if (!isEligiblePlayerTarget(target) || target.getWorld() != blaze.getWorld()
                        || blaze.getLocation().distanceSquared(target.getLocation())
                        > FireballRules.BLAZE_RANGE * FireballRules.BLAZE_RANGE) {
                    state.shotsLeft = 0;
                    state.targetId = null;
                    state.nextShotAt = now + FireballRules.BLAZE_RETRY_MILLIS;
                    continue;
                }
                final int shotIndex = FireballRules.BLAZE_VOLLEY_SIZE - state.shotsLeft;
                fireBlazeFireball(blaze, target, shotIndex);
                state.shotsLeft--;
                if (state.shotsLeft <= 0) {
                    state.targetId = null;
                    state.nextShotAt = state.nextVolleyAt;
                } else {
                    state.nextShotAt = now + FireballRules.BLAZE_SHOT_INTERVAL_MILLIS;
                }
            } else {
                if (state.nextVolleyAt <= 0L) {
                    state.nextVolleyAt = now + FireballRules.BLAZE_RETRY_MILLIS;
                    continue;
                }
                if (now < state.nextVolleyAt) {
                    continue;
                }
                final Player target = nearestVolleyTarget(blaze, FireballRules.BLAZE_RANGE);
                if (target == null) {
                    state.nextVolleyAt = now + FireballRules.BLAZE_RETRY_MILLIS;
                    continue;
                }
                state.shotsLeft = FireballRules.BLAZE_VOLLEY_SIZE;
                state.targetId = target.getUniqueId();
                state.nextVolleyAt = now + FireballRules.BLAZE_VOLLEY_INTERVAL_MILLIS;
                state.nextShotAt = now;
            }
            if (host.session() == null || host.session().getPhase() != GamePhase.RUNNING) {
                return;
            }
        }
    }

    /**
     * Drops every task-35 ranged/caster state for one zombie that died or was
     * removed, and removes any still-in-flight projectile it owns. Called in
     * addition to {@link #clearRainbowVolleyState(UUID)} from the death /
     * invalid-entity paths so a dead Eye Hunter / Blaze / Clown cannot leave a
     * live arrow, fireball or juggling ball behind.
     */
    public void clearMobRangedState(final UUID id, final ZombieKind kind) {
        specialMobNextAt.remove(id);
        host.removeSpawnWaveContext(id);
        clownWindupEnds.remove(id);
        clownNextThrowAt.remove(id);
        blazeVolleys.remove(id);
        if (kind == ZombieKind.EYE_HUNTER) {
            eyeHunterSeeTicks.remove(id);
            eyeHunterNextShotAt.remove(id);
            removeTaggedProjectiles(mobArrowKey, id);
        } else if (kind == ZombieKind.BLAZE) {
            removeTaggedProjectiles(host.blazeFireballKey(), id);
            for (final BlazeGroundFire fire : new ArrayList<>(blazeGroundFires)) {
                if (id.equals(fire.ownerId)) {
                    restoreBlazeFireBlock(fire);
                }
            }
            blazeGroundFires.removeIf(fire -> id.equals(fire.ownerId));
            host.blazeBurnAttributedUntil().clear();
        } else if (kind == ZombieKind.CLOWN) {
            removeClownBallsOwnedBy(id);
        }
    }

    /**
     * Per-tick Clown TNT item driver (2026-12-25 {@code tofix (1)}): while the
     * item is still in flight ({@code detonateAt == 0}), wait for it to touch
     * ground (or the {@link SpecialMobRules#CLOWN_TNT_MAX_AIR_TICKS} airborne
     * safety cap); landing only <b>starts</b> a random 1.0–2.0 s fuse — it does
     * not explode on landing. During that fuse lava particles appear around
     * the item, and once the fuse expires the custom player-only blast runs.
     * The hologram follows the item entity throughout, and missing/invalid
     * items are cleaned out of both tracking maps.
     */
    private void tickClownBalls(final long now) {
        if (clownBallExplodeAt.isEmpty() || host.session() == null
                || host.session().getPhase() != GamePhase.RUNNING) {
            return;
        }
        final long currentTick = Bukkit.getCurrentTick();
        for (final UUID itemId : new ArrayList<>(clownBallExplodeAt.keySet())) {
            final Entity entity = Bukkit.getEntity(itemId);
            if (!(entity instanceof org.bukkit.entity.Item tntItem)
                    || !tntItem.isValid() || tntItem.isDead()) {
                clownBallExplodeAt.remove(itemId);
                clownBallAirUntil.remove(itemId);
                removeClownBallHologram(itemId);
                continue;
            }
            final Long stored = clownBallExplodeAt.get(itemId);
            long detonateAt = stored == null ? 0L : stored;
            if (detonateAt <= 0L) {
                final long airUntil = clownBallAirUntil.getOrDefault(itemId, Long.MAX_VALUE);
                if (SpecialMobRules.clownTntStartsGroundFuse(tntItem.isOnGround(), now, airUntil)) {
                    final int fuseTicks = SpecialMobRules.clownTntGroundFuseTicks(
                            ThreadLocalRandom.current());
                    detonateAt = now + fuseTicks * 50L;
                    clownBallExplodeAt.put(itemId, detonateAt);
                    clownBallAirUntil.remove(itemId);
                    // Small lava puff on touchdown to mark where the bomb landed.
                    tntItem.getWorld().spawnParticle(Particle.LAVA,
                            tntItem.getLocation().clone().add(0.0, 0.15, 0.0),
                            4, 0.2, 0.05, 0.2, 0.0);
                }
            } else if (now >= detonateAt) {
                explodeClownBallItem(tntItem);
                continue;
            }
            // Lava fuse embers while counting down after landing.
            if (detonateAt > 0L
                    && currentTick % SpecialMobRules.CLOWN_TNT_FUSE_PARTICLE_INTERVAL_TICKS == 0L) {
                tntItem.getWorld().spawnParticle(Particle.LAVA,
                        tntItem.getLocation().clone().add(0.0, 0.15, 0.0),
                        2, 0.2, 0.05, 0.2, 0.0);
            }
            followClownBallHologram(itemId, tntItem);
        }
    }

    /** Small rainbow impact burst (no arrow entity, so the hit needs its own cue). */
    private void spawnRainbowBoltBurst(final Location at) {
        if (at == null || at.getWorld() == null) {
            return;
        }
        for (int i = 0; i < 8; i++) {
            final int frame = host.rainbowArmorFrame() + i * 12;
            at.getWorld().spawnParticle(Particle.DUST_COLOR_TRANSITION, at, 1, 0.25, 0.25, 0.25, 0.0,
                    new Particle.DustTransition(
                            Color.fromRGB(RainbowArmorPalette.colorAt(frame)),
                            Color.fromRGB(RainbowArmorPalette.colorAt(frame + 10)), 1.0f));
        }
    }

    /** First-pulse grace / retry cadence for the periodic special-mob timer. */
    private static long periodicSpecialIntervalMillis(final ZombieKind kind) {
        if (kind == ZombieKind.FIRE_LORD) {
            return SpecialMobRules.FIRE_LORD_AURA_INTERVAL_MILLIS;
        }
        return SpecialMobRules.GUARDIAN_LASER_INTERVAL_MILLIS;
    }

    /**
     * Task-21 Chagluglu ink loop (every tick): real trigger range 8.0 blocks
     * with LOS, 6.0 s cooldown, damage {@code 3.0×(1+Strength/35)} and the real
     * 0.4–0.7 s blindness window. The squid's hidden carrier has zero melee
     * damage, so ink is its only attack.
     */
    private void tickChaglugluInk(final long now) {
        for (final TrackedZombie tracked : new ArrayList<>(host.zombies().values())) {
            if (tracked.kind() != ZombieKind.CHAGLUGLU) {
                continue;
            }
            final LivingEntity squid = tracked.entity();
            if (squid == null || !squid.isValid() || squid.isDead()) {
                continue;
            }
            final UUID id = squid.getUniqueId();
            final long nextAt = specialMobNextAt.computeIfAbsent(id,
                    ignored -> now + SpecialMobRules.CHAGLUGLU_INK_INTERVAL_MILLIS);
            if (now < nextAt) {
                continue;
            }
            final boolean fired = chaglugluInkPulse(squid);
            specialMobNextAt.put(id, now + (fired
                    ? SpecialMobRules.CHAGLUGLU_INK_INTERVAL_MILLIS
                    : SpecialMobRules.CHAGLUGLU_INK_RETRY_MILLIS));
            if (host.session() == null || host.session().getPhase() != GamePhase.RUNNING) {
                return;
            }
        }
    }

    /** Removes tagged projectile entities belonging to {@code ownerId} (or all when null). */
    private void removeTaggedProjectiles(final NamespacedKey key, final UUID ownerId) {
        if (host.activeWorld() == null || key == null) {
            return;
        }
        final String ownerText = ownerId == null ? null : ownerId.toString();
        for (final Entity entity : new ArrayList<>(host.activeWorld().getEntities())) {
            if (!(entity instanceof Projectile projectile)) {
                continue;
            }
            final var pdc = projectile.getPersistentDataContainer();
            if (!pdc.has(key, PersistentDataType.STRING)) {
                continue;
            }
            if (ownerText != null && !ownerText.equals(pdc.get(key, PersistentDataType.STRING))) {
                continue;
            }
            projectile.remove();
        }
    }

    /** Clears the in-flight token of a volley (Rainbow or Space Blaster family) when its last shot (or an abort) is reached. */
    private void finishRainbowVolley(final UUID id, final int token) {
        final Integer current = rainbowVolleyTokens.get(id);
        if (current != null && current.intValue() == token) {
            rainbowVolleyTokens.remove(id);
            rainbowVolleyInFlight.remove(id);
        }
    }

    /** Whether {@code player} is a live, not-downed participant this volley may hit. */
    private boolean isVolleyTarget(final Player player) {
        if (host.session() == null || player == null || player.isDead() || !player.isOnline()
                || (player.getGameMode() == GameMode.SPECTATOR || player.getGameMode() == GameMode.CREATIVE)) {
            return false;
        }
        final GamePlayer gp = host.session().getPlayer(player.getUniqueId());
        return gp != null && !gp.isDowned();
    }

    /**
     * Display name of the Blaze whose ground fire is burning/covering
     * {@code player} (within the patch radius plus a small exit margin), or
     * null. Used only to attribute an otherwise "Unknown" fire-tick down.
     */
    public String blazeGroundFireKillerNear(final Player player) {
        if (player == null || blazeGroundFires.isEmpty()) {
            return null;
        }
        final Location location = player.getLocation();
        for (final BlazeGroundFire fire : blazeGroundFires) {
            if (fire.center.getWorld() != location.getWorld()) {
                continue;
            }
            if (liveTrackedOwner(fire.ownerId, ZombieKind.BLAZE) == null) {
                continue;
            }
            if (location.distance(fire.center)
                    <= FireballRules.BLAZE_GROUND_FIRE_RADIUS + 0.75) {
                return ZombieKind.BLAZE.displayName();
            }
        }
        return null;
    }

    /** Spawns the quiet hologram symbol that follows one thrown TNT item. */
    private void spawnClownBallHologram(final Entity ball) {
        if (ball == null) {
            return;
        }
        try {
            final org.bukkit.entity.TextDisplay display = ball.getWorld().spawn(
                    ball.getLocation().clone().add(0.0, 0.8, 0.0),
                    org.bukkit.entity.TextDisplay.class, d -> {
                        d.text(Component.text(SpecialMobRules.CLOWN_BALL_HOLOGRAM_TEXT,
                                NamedTextColor.RED));
                        d.setBillboard(org.bukkit.entity.Display.Billboard.CENTER);
                        d.setSeeThrough(true);
                        d.setGravity(false);
                        d.setInvulnerable(true);
                        d.setPersistent(false);
                    });
            clownBallHolograms.put(ball.getUniqueId(), display.getUniqueId());
        } catch (final RuntimeException ex) {
            host.plugin().getLogger().log(Level.FINE, "Could not spawn Clown TNT hologram", ex);
        }
    }

    /**
     * Task-21 Charged Creeper proximity trigger (every tick): a live tracked
     * Charged Creeper within {@link #CHARGED_CREEPER_TRIGGER_DISTANCE} (3.0
     * blocks, vanilla creeper trigger range) of an eligible participant
     * detonates immediately at its own position. Player weapon/projectile hits
     * are handled elsewhere. No chain reaction.
     */
    private void tickChargedCreepers(final long now) {
        for (final TrackedZombie tracked : new ArrayList<>(host.zombies().values())) {
            if (tracked.kind() != ZombieKind.CHARGED_CREEPER) {
                continue;
            }
            final LivingEntity creeper = tracked.entity();
            if (creeper == null || !creeper.isValid() || creeper.isDead()) {
                continue;
            }
            final Player near = nearestVolleyTarget(creeper, CHARGED_CREEPER_TRIGGER_DISTANCE);
            if (near == null) {
                continue;
            }
            // 2026-12-21 20:4x: a nearby player lights the uninterruptible
            // 1.5 s swelling fuse instead of an instant detonation.
            host.igniteChargedCreeper(creeper);
            if (host.session() == null || host.session().getPhase() != GamePhase.RUNNING) {
                return;
            }
        }
    }

    /**
     * One Blaze fireball launch (task-21 authoritative): a vanilla-style
     * {@code SmallFireball} (tagged, non-incendiary, yield 0) aimed at
     * {@code target} with the ±12° spread. Vanilla block/fire explosion is
     * suppressed; {@link #handleExplosionPrime} routes it to
     * {@link #detonateBlazeFireball} (ground fire only). Direct player hits are
     * resolved at 18.0 HP on Normal by the projectile bridge.
     */
    private boolean fireBlazeFireball(final LivingEntity blaze, final Player target,
                                      final int shotIndex) {
        final World world = blaze.getWorld();
        if (target == null || target.getWorld() != world) {
            return false;
        }
        final Location eye = blaze.getEyeLocation();
        final Location aim = target.getLocation().clone().add(0.0,
                Math.max(0.2, target.getHeight() * 0.55), 0.0);
        Vector direction = aim.toVector().subtract(eye.toVector());
        if (direction.lengthSquared() < 1.0E-6) {
            return false;
        }
        direction.normalize();
        direction = ZombieFxService.spreadDirection(direction, FireballRules.BLAZE_SPREAD_DEGREES);
        final Location spawn = eye.clone().add(direction.clone().multiply(0.8));
        try {
            final org.bukkit.entity.SmallFireball fireball = world.spawn(spawn,
                    org.bukkit.entity.SmallFireball.class, f -> {
                f.setShooter(blaze);
                f.setIsIncendiary(false);
                f.setYield(0.0f);
                f.getPersistentDataContainer().set(host.blazeFireballKey(),
                        PersistentDataType.STRING, blaze.getUniqueId().toString());
            });
            fireball.setVelocity(direction.clone().multiply(FireballRules.BLAZE_FIREBALL_SPEED));
            world.playSound(eye, Sound.ENTITY_BLAZE_SHOOT, 1.0f,
                    0.95f + ThreadLocalRandom.current().nextFloat() * 0.1f);
            return true;
        } catch (final RuntimeException ex) {
            host.plugin().getLogger().log(Level.WARNING, "Could not launch Blaze fireball", ex);
            return false;
        }
    }

    /**
     * Fires one Space Blaster / Mini Space Blaster bullet (2026-12-20 16:0x
     * feedback: same bullet style as the Rainbow Zombie but higher single-hit
     * damage). Hit-scan with no projectile entity, {@link SpaceBlasterRules#SPREAD_DEGREES}
     * (0°, source: 100% hit rate inside range) and the AA round budget
     * or the map fallback from SpaceBlasterRules. The ray stops at the
     * first solid block and hits the first live session() participant on the
     * line (another participant in the bullet path takes the hit); damage goes
     * through {@link Player#damage(double, org.bukkit.entity.Entity)} with the
     * zombie as damager, so armor, downing and the "Space Blaster" / "Mini
     * Space Blaster" knock-down attribution use the normal pipeline. Visuals:
     * cyan-to-white dust streak + END_ROD core, muzzle spark, cyan/white
     * impact burst. Sound: {@link Sound#ENTITY_BLAZE_SHOOT} at a high pitch so
     * it reads as a blaster, distinct from Rainbow's firework blast.
     */
    private void fireSpaceBlasterBolt(final LivingEntity shooter, final Player target,
                                      final VolleySpec spec, final ZombieKind kind) {
        final BoltTrace bolt = traceHitScanBolt(shooter, target, spec.spreadDegrees(), spec.maxDistance());
        if (bolt == null) {
            return;
        }
        final World world = shooter.getWorld();
        final Location eye = shooter.getEyeLocation();
        // [remake] muzzle spark at the Space Core's eye.
        world.spawnParticle(Particle.END_ROD, eye, 3, 0.05, 0.05, 0.05, 0.01);
        if (bolt.hitPlayer() != null) {
            final double damage = host.session().isAlienArcadium()
                    ? AaDamageRules.bolt(kind, host.session().getRound()) : spec.shotDamage();
            bolt.hitPlayer().damage(damage, shooter);
            spawnSpaceBlasterBurst(bolt.impact());
        } else if (bolt.hitBlock()) {
            spawnSpaceBlasterBurst(bolt.impact());
        }
        drawSpaceBlasterBolt(eye, bolt.impact());
        host.playWorldSound(eye, Sound.ENTITY_BLAZE_SHOOT, 0.6f, 1.55f);
    }

    /** Live tracked Blaze that fired {@code projectile}, or null when it died. */
    private LivingEntity blazeShooterOf(final Projectile projectile) {
        final LivingEntity owner = liveTrackedOwner(blazeOwnerIdOf(projectile), ZombieKind.BLAZE);
        if (owner != null) {
            return owner;
        }
        final ProjectileSource source = projectile == null ? null : projectile.getShooter();
        if (source instanceof LivingEntity living && living.isValid() && !living.isDead()) {
            final TrackedZombie tracked = host.zombies().get(living.getUniqueId());
            if (tracked != null && tracked.kind() == ZombieKind.BLAZE) {
                return living;
            }
        }
        return null;
    }

    /** Kinds driven by the shared periodic {@link #specialMobNextAt} timer (Fire Lord / Guardian only). */
    private static boolean isPeriodicSpecialKind(final ZombieKind kind) {
        return kind == ZombieKind.FIRE_LORD || kind == ZombieKind.GUARDIAN_ZOMBIE;
    }

    /** Live, online, non-downed session() participant in the current world. */
    private boolean isEligiblePlayerTarget(final Entity entity) {
        if (!(entity instanceof Player player) || host.session() == null || host.cleaningUp()
                || host.session().getPhase() != GamePhase.RUNNING || !player.isOnline()
                || player.isDead() || (player.getGameMode() == GameMode.SPECTATOR || player.getGameMode() == GameMode.CREATIVE)) {
            return false;
        }
        final GamePlayer gp = host.session().getPlayer(player.getUniqueId());
        return gp != null && !gp.isDowned() && player.getWorld() == host.activeWorld();
    }

    /**
     * Task-21: true for a warp-native Blaze {@code SmallFireball} fired by a
     * tracked Blaze that is NOT one of our tagged fireballs. The vanilla Blaze
     * AI keeps its movement/hover (user: behaves like a vanilla Blaze) but its
     * own fireball attack must be cancelled so only the authoritative 3-shot
     * volley damages players.
     */
    public boolean shouldCancelVanillaBlazeProjectile(final Projectile projectile) {
        if (!(projectile instanceof org.bukkit.entity.SmallFireball smallFireball)) {
            return false;
        }
        if (smallFireball.getPersistentDataContainer()
                .has(host.blazeFireballKey(), PersistentDataType.STRING)) {
            return false;
        }
        final ProjectileSource source = smallFireball.getShooter();
        if (!(source instanceof LivingEntity living)) {
            return false;
        }
        final TrackedZombie tracked = host.zombies().get(living.getUniqueId());
        return tracked != null && tracked.kind() == ZombieKind.BLAZE;
    }

    /**
     * Fires one rainbow bolt. 2026-12-19 feedback ("彩虹僵尸应射出类似玩家的
     * 特效 而不是箭矢"): the volley is now a player-rifle-style hit-scan with a
     * rainbow dust streak instead of a visible {@code Arrow} entity.
     *
     * <p>The bolt ray travels from the zombie's eyes toward the target, stops
     * at the first solid block, and hits the first session() participant on the
     * line. Damage goes through {@link Player#damage(double, org.bukkit.entity.Entity)}
     * with the zombie as damager, so the normal player-damage pipeline (armor,
     * downing, damage feedback) is unchanged.</p>
     */
    private void fireRainbowBolt(final LivingEntity shooter, final Player target, final int shotIndex) {
        final BoltTrace bolt = traceHitScanBolt(shooter, target,
                RangedVolleyRules.SPREAD_DEGREES, RangedVolleyRules.MAX_TARGET_DISTANCE);
        if (bolt == null) {
            return;
        }
        final Location eye = shooter.getEyeLocation();
        if (bolt.hitPlayer() != null) {
            final double damage = host.session().isAlienArcadium()
                    ? AaDamageRules.bolt(ZombieKind.RAINBOW_ZOMBIE, host.session().getRound())
                    : RangedVolleyRules.SHOT_DAMAGE;
            bolt.hitPlayer().damage(damage, shooter);
            spawnRainbowBoltBurst(bolt.impact());
        } else if (bolt.hitBlock()) {
            spawnRainbowBoltBurst(bolt.impact());
        }
        drawRainbowBolt(eye, bolt.impact(), shotIndex);
        host.playWorldSound(eye, Sound.ENTITY_FIREWORK_ROCKET_BLAST, 0.35f, 1.9f);
    }

    /** Keeps one ball's hologram above the ball; removes it when the ball is gone. */
    private void followClownBallHologram(final UUID ballId, final Entity ball) {
        final UUID hologramId = clownBallHolograms.get(ballId);
        if (hologramId == null) {
            return;
        }
        final Entity hologram = Bukkit.getEntity(hologramId);
        if (hologram == null || !hologram.isValid()) {
            clownBallHolograms.remove(ballId);
            return;
        }
        if (ball == null || !ball.isValid()) {
            hologram.remove();
            clownBallHolograms.remove(ballId);
            return;
        }
        hologram.teleport(ball.getLocation().clone().add(0.0, 0.8, 0.0));
    }

    /** True when {@code entity} stands inside one of the Blaze ground-fire patches. */
    public boolean isInsideBlazeGroundFire(final Entity entity) {
        if (entity == null || blazeGroundFires.isEmpty()) {
            return false;
        }
        for (final BlazeGroundFire fire : blazeGroundFires) {
            if (fire.center.getWorld() != entity.getWorld()) {
                continue;
            }
            if (FireballRules.isInBlazeGroundFire(entity.getLocation().distance(fire.center))) {
                return true;
            }
        }
        return false;
    }

    /** Restores a ground-fire patch's Fire block through the selective session() rollback. */
    private void restoreBlazeFireBlock(final BlazeGroundFire fire) {
        if (fire == null || fire.fireBlock == null || host.activeWorld() == null) {
            return;
        }
        try {
            host.restoreSessionBlocks(Set.of(fire.fireBlock));
        } catch (final RuntimeException ex) {
            host.plugin().getLogger().log(Level.FINE, "Could not extinguish Blaze ground fire at "
                    + fire.fireBlock, ex);
        }
    }

    /** AA blasts share the victim's ordinary hurt window, even across different attackers. */
    public int damagePlayersAround(final Location center, final java.util.function.DoubleUnaryOperator damageAt,
                                    final Entity damager) {
        return damagePlayersAround(center, damageAt, damager,
                host.session() != null && !host.session().isAlienArcadium());
    }

    /**
     * Shared player-only blast helper. When {@code resetHurtCooldown} is
     * false the normal vanilla hurt-immunity window is respected (used by
     * Clown, which must not bypass i-frames); no hit is forced through and
     * vanilla's higher-hit-replaces-lower logic leaves only the highest blast
     * of the window as the effective damage.
     */
    public int damagePlayersAround(final Location center, final java.util.function.DoubleUnaryOperator damageAt,
                                    final Entity damager, final boolean resetHurtCooldown) {
        final World world = center.getWorld();
        if (world == null || host.session() == null) {
            return 0;
        }
        int hit = 0;
        for (final GamePlayer gp : host.session().getPlayers()) {
            if (host.session() == null || host.session().getPhase() != GamePhase.RUNNING) {
                break;
            }
            if (gp.isDowned()) {
                continue;
            }
            final Player player = Bukkit.getPlayer(gp.getUuid());
            if (player == null || !player.isOnline() || player.isDead() || player.getWorld() != world) {
                continue;
            }
            final double distance = player.getLocation().distance(center);
            final double damage = damageAt.applyAsDouble(distance);
            if (damage <= 0.0) {
                continue;
            }
            if (resetHurtCooldown) {
                player.setNoDamageTicks(0);
            }
            if (damager != null) {
                player.damage(damage, damager);
            } else {
                player.damage(damage);
            }
            hit++;
        }
        return hit;
    }

    /**
     * Starts the authoritative 4.0 s ground fire at the first solid floor
     * below {@code impact}: a <b>real {@code Material.FIRE} block</b> is placed
     * through {@code setSessionBlock} (so it is restored at expiry and by the
     * global session() rollback) and tracked for the 2.0 HP/s (1.0 per 0.5 s)
     * player-only burn pulse. Expiry removes the fire block.
     */
    private void igniteBlazeGround(final Location impact, final UUID ownerId) {
        if (impact == null || impact.getWorld() == null || ownerId == null || host.activeWorld() == null) {
            return;
        }
        for (final BlazeGroundFire existing : blazeGroundFires) {
            if (ownerId.equals(existing.ownerId)
                    && existing.center.getWorld() == impact.getWorld()
                    && existing.center.distance(impact) <= 2.0) {
                return; // same fireball hit resolves via multiple events; keep one patch
            }
        }
        final World world = impact.getWorld();
        final int x = (int) Math.floor(impact.getX());
        final int z = (int) Math.floor(impact.getZ());
        final int startY = (int) Math.floor(impact.getY());
        for (int y = startY; y >= startY - 5; y--) {
            final Block below = world.getBlockAt(x, y - 1, z);
            final Block at = world.getBlockAt(x, y, z);
            final Block above = world.getBlockAt(x, y + 1, z);
            if (below.getType().isSolid() && !at.getType().isSolid() && !above.getType().isSolid()) {
                final long now = System.currentTimeMillis();
                final Location center = new Location(world, x + 0.5, y, z + 0.5);
                final BlockPos firePos = new BlockPos(x, y, z);
                // Place the real Fire block (recorded for restoration). If
                // another owner already recorded this position (window / door
                // / task-53), do not steal it and do not create a patch there.
                if (host.recordedChanges().contains(firePos)) {
                    return;
                }
                host.setSessionBlock(at, Material.FIRE.createBlockData());
                blazeGroundFires.add(new BlazeGroundFire(center, ownerId,
                        now + FireballRules.BLAZE_GROUND_FIRE_DURATION_MILLIS, firePos, now));
                return;
            }
        }
    }

    /** Removes the hologram attached to one ball (detonation / cleanup). */
    private void removeClownBallHologram(final UUID ballId) {
        final UUID hologramId = clownBallHolograms.remove(ballId);
        if (hologramId == null) {
            return;
        }
        final Entity hologram = Bukkit.getEntity(hologramId);
        if (hologram != null && hologram.isValid()) {
            hologram.remove();
        }
    }

    /**
     * Spawns one tagged, non-pickup Eye Hunter arrow toward {@code target}:
     * real 1.8 skeleton launch speed 1.6 with no plugin()-added spread. The
     * AA coefficient depends on range and round. Paper resolves the hit using
     * actual arrow speed, then the participant's flat armor applies.
     */
    private void fireEyeHunterArrow(final LivingEntity shooter, final Player target,
                                    final double distance) {
        final World world = shooter.getWorld();
        final Location eye = shooter.getEyeLocation();
        final Location aim = target.getEyeLocation().clone().add(0.0,
                RangedVolleyRules.eyeHunterAimLift(distance), 0.0);
        Vector direction = aim.toVector().subtract(eye.toVector());
        if (direction.lengthSquared() < 1.0E-6) {
            return;
        }
        direction.normalize();
        try {
            final org.bukkit.entity.Arrow arrow = world.spawnArrow(
                    eye.clone(), direction,
                    (float) RangedVolleyRules.EYE_HUNTER_ARROW_SPEED, 0.0f,
                    org.bukkit.entity.Arrow.class);
            arrow.setShooter(shooter);
            arrow.setDamage(host.session().isAlienArcadium()
                    ? AaDamageRules.arrowCoefficient(host.session().getRound(), distance)
                    : RangedVolleyRules.eyeHunterArrowBaseDamage(distance));
            arrow.setCritical(false);
            arrow.setKnockbackStrength(0);
            arrow.setPickupStatus(org.bukkit.entity.AbstractArrow.PickupStatus.DISALLOWED);
            arrow.getPersistentDataContainer().set(mobArrowKey, PersistentDataType.STRING,
                    shooter.getUniqueId().toString());
            world.playSound(eye, Sound.ENTITY_SKELETON_SHOOT, 1.0f,
                    0.95f + ThreadLocalRandom.current().nextFloat() * 0.1f);
        } catch (final RuntimeException ex) {
            host.plugin().getLogger().log(Level.WARNING, "Could not launch Eye Hunter arrow", ex);
        }
    }

    /**
     * Tracks one live tracked zombie owner of {@code kind}, or null when it is
     * dead/gone. Used to stop fireballs/hazards immediately with their owner.
     */
    private LivingEntity liveTrackedOwner(final UUID id, final ZombieKind kind) {
        if (id == null) {
            return null;
        }
        final TrackedZombie tracked = host.zombies().get(id);
        if (tracked == null || tracked.kind() != kind) {
            return null;
        }
        final LivingEntity living = tracked.entity();
        return living != null && living.isValid() && !living.isDead() ? living : null;
    }

    /**
     * Drops all volley bookkeeping for a zombie that died / was removed.
     * Covers Rainbow Zombie and the Space Blaster family alike: both store
     * their next-shot deadline in the shared {@link #rainbowVolleyNextAt} map.
     */
    public void clearRainbowVolleyState(final UUID id) {
        rainbowVolleyNextAt.remove(id);
        rainbowVolleyInFlight.remove(id);
        rainbowVolleyTokens.remove(id);
    }

    /**
     * Ballistic launch velocity that carries a thrown item (per-tick drag 0.98
     * and gravity 0.04) from {@code spawn} down to the ground-level point
     * {@code aim} in about {@link SpecialMobRules#CLOWN_TNT_FLIGHT_TICKS} ticks
     * so it lands on the floor. Horizontal speed comes from the closed-form
     * per-tick drag sum; the vertical component is found by a short bisection
     * against the exact per-tick integration. [remake] — the user gave no
     * numeric throw data; post-landing explosion timing is random 1–2 s, not
     * tied to this flight time.
     */
    private Vector clownTntVelocity(final Location spawn, final Location aim) {
        final int ticks = SpecialMobRules.CLOWN_TNT_FLIGHT_TICKS;
        final double drag = 0.98;
        final double gravity = 0.04;
        final double dx = aim.getX() - spawn.getX();
        final double dy = aim.getY() - spawn.getY();
        final double dz = aim.getZ() - spawn.getZ();
        double dragSum = 0.0;
        double factor = 1.0;
        for (int i = 0; i < ticks; i++) {
            dragSum += factor;
            factor *= drag;
        }
        final double horizontal = dragSum <= 0.0 ? 0.0 : 1.0 / dragSum;
        final double vx = dx * horizontal;
        final double vz = dz * horizontal;
        double low = -4.0;
        double high = 4.0;
        for (int iteration = 0; iteration < 40; iteration++) {
            final double mid = (low + high) * 0.5;
            if (tntVerticalTravel(mid, ticks, drag, gravity) < dy) {
                low = mid;
            } else {
                high = mid;
            }
        }
        final double vy = (low + high) * 0.5;
        return new Vector(vx, vy, vz);
    }

    /** Cancels every pending volley shot and forgets all volley state for Rainbow + Space Blaster family (round end / cleanup / stop). */
    protected void cancelRainbowVolleys() {
        for (final BukkitTask task : rainbowVolleyTasks) {
            cancelTask(task);
        }
        rainbowVolleyTasks.clear();
        rainbowVolleyInFlight.clear();
        rainbowVolleyTokens.clear();
        rainbowVolleyNextAt.clear();
    }
}
