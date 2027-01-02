package io.github.zombiesaa.runtime.weapon;

import io.github.zombiesaa.core.content.ArmorTier;
import io.github.zombiesaa.core.content.ArrowBarrageRules;
import io.github.zombiesaa.core.content.CrushingLeapRules;
import io.github.zombiesaa.core.content.LingeringEchoRules;
import io.github.zombiesaa.core.content.MyriadBeamRules;
import io.github.zombiesaa.core.content.PrimordialSwordRules;
import io.github.zombiesaa.core.content.RuinousBladeRules;
import io.github.zombiesaa.core.content.TwinHuntRules;
import io.github.zombiesaa.core.content.SkillRules;
import io.github.zombiesaa.core.content.SkillType;
import io.github.zombiesaa.core.content.WeaponType;
import io.github.zombiesaa.core.content.ZombieKind;
import io.github.zombiesaa.core.content.ZombieSoakerRules;
import io.github.zombiesaa.core.session.CombatRules;
import io.github.zombiesaa.core.session.GamePhase;
import io.github.zombiesaa.core.session.GamePlayer;
import io.github.zombiesaa.core.session.GameSession;
import io.github.zombiesaa.core.session.GameplayOption;
import io.github.zombiesaa.core.session.HotbarLayout;
import io.github.zombiesaa.i18n.LocalizedText;
import io.github.zombiesaa.i18n.TextLang;
import io.github.zombiesaa.runtime.RuntimeSupport.TrackedZombie;
import io.github.zombiesaa.zombie.ZombieTags;
import net.kyori.adventure.text.format.NamedTextColor;
import org.bukkit.Bukkit;
import org.bukkit.Color;
import org.bukkit.Location;
import org.bukkit.NamespacedKey;
import org.bukkit.Particle;
import org.bukkit.Sound;
import org.bukkit.World;
import org.bukkit.enchantments.Enchantment;
import org.bukkit.attribute.Attribute;
import org.bukkit.attribute.AttributeInstance;
import org.bukkit.attribute.AttributeModifier;
import org.bukkit.FluidCollisionMode;
import org.bukkit.Material;
import org.bukkit.block.BlockFace;
import org.bukkit.block.Block;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemFlag;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.potion.PotionEffect;
import org.bukkit.potion.PotionEffectType;
import org.bukkit.scheduler.BukkitTask;
import org.bukkit.util.BoundingBox;
import org.bukkit.util.RayTraceResult;
import org.bukkit.util.Vector;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ThreadLocalRandom;

/**
 * Cast-time effects for the three Enhanced+ remake-only skills plus the
 * Yuanliu Z1 Crushing Leap, Z4 Arrow Barrage and Z3 Myriad Beam.
 *
 * <p>2027-01-02 tuning: Arrow Barrage locks the caster's view while allowing
 * horizontal air movement and fires straight (non-arcing) arrow lines; Magic
 * Armor replaces the melee weapon with a stack-free Ruinous Blade (1.5 s CD)
 * and restores the original melee item when the form ends; Myriad Beam is an
 * instant 150-degree / 6-block sector AOE with sky-blue laser links and no
 * self-slow.</p>
 *
 * <p>Every timed effect owns a Bukkit task tracked here, separate from the
 * weapon burst set. {@link #cancelEffects()} is the single cleanup hook used
 * by session teardown: it cancels all pending skill work and restores every
 * temporary armor transformation. Each task also checks the frozen session
 * round so it cannot leak damage or stat modifiers into the next round.</p>
 *
 * <p>Damage always settles through {@link WeaponHost#damageZombieFromSession}.
 * The user-supplied values live in {@link SkillRules}; Minecraft-only shape,
 * range, visual and timing choices are marked {@code [remake]} there.</p>
 */
final class SkillEffectService {
    private final WeaponHost host;
    private final Set<BukkitTask> tasks = new HashSet<>();
    private final Map<UUID, ArmorBuff> armorBuffs = new HashMap<>();
    private final Map<UUID, FrozenBulletAura> frozenBulletAuras = new HashMap<>();
    /** Per-player cooldown deadline for the Magic Armor form's stack-free Ruinous Blade. */
    private final Map<UUID, Long> magicArmorBladeReadyAtMillis = new HashMap<>();
    /** Active Arrow Barrage leaps, keyed by caster, so cleanup can land the player. */
    private final Map<UUID, ArrowBarrageCast> arrowBarrages = new HashMap<>();
    /** [remake] Vanilla player collision box used for the Arrow Barrage leap ceiling check. */
    private static final double ARROW_PLAYER_HEIGHT = 1.8;
    private static final double ARROW_PLAYER_HALF_WIDTH = 0.3;
    /** Per-player timed protection/buff windows for Z2 / Z7 / Z8 / Z9. */
    private final Map<UUID, SkillGuard> skillGuards = new HashMap<>();
    /** Players currently carrying the temporary knockback-resistance modifier. */
    private final Set<UUID> knockbackImmunePlayers = new HashSet<>();
    private NamespacedKey knockbackGuardKey;
    /** Lingering Echo speed modifiers that must be removed on finish/cancel. */
    private final Map<UUID, NamespacedKey> lingeringEchoSpeedKeys = new HashMap<>();
    /** Lingering Echo tasks per caster so a recast cancels the previous waves. */
    private final Map<UUID, BukkitTask> lingeringEchoTasks = new HashMap<>();
    /** Primordial Sword Surge wind-up tasks per caster (recast replaces the wind-up). */
    private final Map<UUID, BukkitTask> primordialChannels = new HashMap<>();
    /** Ruinous Blade charge stacks + per-player hit counter (Z9). */
    private final Map<UUID, Integer> ruinousCharges = new HashMap<>();
    private final Map<UUID, Integer> ruinousHitCounters = new HashMap<>();
    /** Makes every cast's slow modifier key unique so overlapping casts clean up independently. */
    private long slowKeySequence;
    private int iceParticleTick;

    SkillEffectService(final WeaponHost host) {
        this.host = host;
    }

    private NamespacedKey nextSlowKey(final String prefix) {
        return new NamespacedKey(host.plugin(), prefix + "_50_" + (++slowKeySequence));
    }

    /** One participant's temporary Netherite + Protection IV armor window. */
    private static final class ArmorBuff {
        private final UUID playerId;
        private final int castRound;
        private final ArmorTier armorTierAtCast;
        private final ItemStack[] savedArmor;
        private ItemStack savedMelee;
        private WeaponType savedMeleeType;
        private BukkitTask task;
        private int ticksRemaining;

        private ArmorBuff(final UUID playerId, final int castRound,
                          final ArmorTier armorTierAtCast, final ItemStack[] savedArmor,
                          final ItemStack savedMelee, final WeaponType savedMeleeType,
                          final int durationTicks) {
            this.playerId = playerId;
            this.castRound = castRound;
            this.armorTierAtCast = armorTierAtCast;
            this.savedArmor = savedArmor;
            this.savedMelee = savedMelee;
            this.savedMeleeType = savedMeleeType;
            this.ticksRemaining = durationTicks;
        }
    }

    /** /zgui / Frozen Bullets slow aura: refreshed by each hit that applies the perk. */
    private static final class FrozenBulletAura {
        private final LivingEntity target;
        private final long expiresAtMillis;

        private FrozenBulletAura(final LivingEntity target, final long expiresAtMillis) {
            this.target = target;
            this.expiresAtMillis = expiresAtMillis;
        }
    }

    /** One Arrow Barrage cast: leap state, arrow cadence and in-flight visuals. */
    private static final class ArrowBarrageCast {
        private final UUID playerId;
        private final int castRound;
        private final World world;
        private final Location start;
        private final Location sectorOrigin;
        private final Vector aimDirection;
        private final double leapHeight;
        private final float lockedYaw;
        private final float lockedPitch;
        private final boolean originalAllowFlight;
        private final boolean originalFlying;
        private final List<ArrowFlight> flights = new ArrayList<>();
        private final List<Location> fallbackTargets = new ArrayList<>();
        private BukkitTask task;
        private int elapsed;
        private int fired;
        private boolean flightEngaged;
        private boolean flightRestored;

        private ArrowBarrageCast(final UUID playerId, final int castRound, final World world,
                                 final Location start, final Vector aimDirection,
                                 final double leapHeight, final float lockedYaw,
                                 final float lockedPitch, final boolean originalAllowFlight,
                                 final boolean originalFlying) {
            this.playerId = playerId;
            this.castRound = castRound;
            this.world = world;
            this.start = start;
            this.sectorOrigin = start.clone();
            this.aimDirection = aimDirection;
            this.leapHeight = leapHeight;
            this.lockedYaw = lockedYaw;
            this.lockedPitch = lockedPitch;
            this.originalAllowFlight = originalAllowFlight;
            this.originalFlying = originalFlying;
        }
    }

    /** One purely visual arrow flying along a straight line to its locked cell. */
    private static final class ArrowFlight {
        private final World world;
        private final Location from;
        private final Location to;
        private final int startTick;
        private final int durationTicks;
        private double lastProgress;

        private ArrowFlight(final World world, final Location from, final Location to,
                            final int startTick, final int durationTicks) {
            this.world = world;
            this.from = from;
            this.to = to;
            this.startTick = startTick;
            this.durationTicks = durationTicks;
        }

        private Location pointAt(final double progress) {
            final double t = Math.max(0.0, Math.min(1.0, progress));
            final Vector point = from.toVector().add(
                    to.toVector().subtract(from.toVector()).multiply(t));
            return new Location(world, point.getX(), point.getY(), point.getZ());
        }
    }

    /** Timed protection/buff windows shared by the Yuanliu / World skills (Z2 / Z7 / Z8 / Z9). */
    private static final class SkillGuard {
        private final int castRound;
        private long invulnerableUntilMillis;
        private long knockbackImmuneUntilMillis;
        private long incomingReductionUntilMillis;
        private double incomingReductionMultiplier = 1.0;
        private long postSlashReductionUntilMillis;
        private double postSlashReductionMultiplier = 1.0;
        private long outgoingBonusUntilMillis;
        private double outgoingBonusMultiplier = 1.0;

        private SkillGuard(final int castRound) {
            this.castRound = castRound;
        }
    }

    /** One occupied single block cell counted inside the aimed sector. */
    private static final class ArrowLockCell {
        private final int x;
        private final int y;
        private final int z;
        private final double distanceSquared;
        private int count;

        private ArrowLockCell(final int x, final int y, final int z,
                              final double distanceSquared) {
            this.x = x;
            this.y = y;
            this.z = z;
            this.distanceSquared = distanceSquared;
        }
    }

    // ------------------------------------------------------------------
    // Crushing Leap (Yuanliu Z1, tank lane)
    // ------------------------------------------------------------------

    /**
     * Z1 Crushing Leap: jump to a standable landing point up to six blocks
     * ahead, then damage every live zombie within 4.5 blocks. The inner
     * 1.8-block ring takes 90 instead of 60 and gets the extra upward pop.
     * All damage goes through {@link WeaponHost#damageZombieFromSession}.
     *
     * @return true when a valid landing point was found and the smash landed
     */
    boolean castCrushingLeap(final Player player, final GamePlayer gp) {
        final GameSession session = host.session();
        final World world = host.activeWorld();
        if (player == null || gp == null || session == null || world == null
                || session.getPhase() != GamePhase.RUNNING || host.cleaningUp()
                || gp.isDowned()) {
            return false;
        }
        final Location landing = crushingLeapLanding(player);
        if (landing == null) {
            return false;
        }
        final Location start = player.getLocation().clone();
        final Vector path = landing.toVector().subtract(start.toVector());
        final double pathLength = path.length();
        if (pathLength > 0.01) {
            final int points = Math.max(1, (int) Math.ceil(pathLength / 0.55));
            for (int i = 0; i <= points; i++) {
                final double progress = i / (double) points;
                final Location point = start.clone().add(path.clone().multiply(progress));
                point.add(0.0, Math.sin(Math.PI * progress) * 1.1 + 1.0, 0.0);
                world.spawnParticle(Particle.CLOUD, point, 2, 0.12, 0.08, 0.12, 0.01);
            }
        }
        world.playSound(start, Sound.ENTITY_ENDERMAN_TELEPORT, 0.8f, 0.7f);
        player.teleport(landing);
        player.setFallDistance(0.0f);
        player.setVelocity(new Vector(0.0, 0.0, 0.0));

        final Location blastCenter = landing.clone().add(0.0, 0.5, 0.0);
        final Vector fallback = player.getEyeLocation().getDirection().clone();
        fallback.setY(0.0);
        if (fallback.lengthSquared() < 1.0e-6) {
            fallback.setX(1.0);
        }
        fallback.normalize();
        int hits = 0;
        int centerHits = 0;
        for (final TrackedZombie tracked : new ArrayList<>(host.zombies().values())) {
            final LivingEntity target = tracked.entity();
            if (!isLive(target) || target.getWorld() != world) {
                continue;
            }
            final double distance = target.getLocation().distance(blastCenter);
            if (distance > CrushingLeapRules.BLAST_RADIUS) {
                continue;
            }
            final boolean center = distance <= CrushingLeapRules.CENTER_RADIUS;
            host.damageZombieFromSession(target, player,
                    center ? CrushingLeapRules.CENTER_DAMAGE : CrushingLeapRules.EDGE_DAMAGE);
            final Vector push = target.getLocation().toVector().subtract(blastCenter.toVector());
            push.setY(0.0);
            if (push.lengthSquared() < 1.0e-6) {
                push.setX(fallback.getX());
                push.setZ(fallback.getZ());
            }
            push.normalize().multiply(CrushingLeapRules.EDGE_KNOCKBACK);
            push.setY(center ? CrushingLeapRules.CENTER_LIFT : 0.12);
            target.setVelocity(push);
            hits++;
            if (center) {
                centerHits++;
            }
        }
        spawnCrushingLeapImpact(world, blastCenter);
        host.feedback(player, TextLang.fmt(LocalizedText.lang(player),
                "Crushing Leap: {0} targets hit ({1} center).",
                "倾注一击：命中 {0} 个目标（中心 {1} 个）。",
                hits, centerHits), NamedTextColor.AQUA);
        return true;
    }

    private static void spawnCrushingLeapImpact(final World world, final Location center) {
        world.spawnParticle(Particle.EXPLOSION_EMITTER, center, 1, 0.0, 0.0, 0.0, 0.0);
        world.spawnParticle(Particle.EXPLOSION, center, 10, 2.2, 0.25, 2.2, 0.0);
        final int ringPoints = 40;
        for (int i = 0; i < ringPoints; i++) {
            final double angle = Math.PI * 2.0 * i / ringPoints;
            final double x = center.getX() + Math.cos(angle) * CrushingLeapRules.BLAST_RADIUS;
            final double z = center.getZ() + Math.sin(angle) * CrushingLeapRules.BLAST_RADIUS;
            final Location at = new Location(world, x, center.getY() + 0.15, z);
            world.spawnParticle(Particle.DUST_COLOR_TRANSITION, at, 1, 0.0, 0.0, 0.0, 0.0,
                    new Particle.DustTransition(Color.fromRGB(0x5FD8FF),
                            Color.fromRGB(0xB8F3FF), 1.15f));
            if ((i & 3) == 0) {
                world.spawnParticle(Particle.END_ROD, at, 1, 0.0, 0.04, 0.0, 0.01);
            }
        }
        world.spawnParticle(Particle.CRIT, center, 36, 2.4, 0.35, 2.4, 0.12);
        world.playSound(center, Sound.ENTITY_GENERIC_EXPLODE, 0.6f, 1.2f);
        world.playSound(center, Sound.ENTITY_IRON_GOLEM_ATTACK, 1.0f, 0.8f);
    }

    /** [remake] Search a standable landing block along the horizontal aim. */
    private static Location crushingLeapLanding(final Player player) {
        if (player == null || player.getWorld() == null) {
            return null;
        }
        final Location start = player.getLocation();
        final World world = start.getWorld();
        final Vector direction = player.getEyeLocation().getDirection().clone();
        direction.setY(0.0);
        if (direction.lengthSquared() < 1.0e-6) {
            return null;
        }
        direction.normalize();
        final int startY = start.getBlockY();
        for (double distance = CrushingLeapRules.MAX_DISTANCE;
             distance >= CrushingLeapRules.MIN_DISTANCE;
             distance -= CrushingLeapRules.LANDING_SEARCH_STEP) {
            final double x = start.getX() + direction.getX() * distance;
            final double z = start.getZ() + direction.getZ() * distance;
            final int blockX = (int) Math.floor(x);
            final int blockZ = (int) Math.floor(z);
            for (int y = startY + CrushingLeapRules.LANDING_SCAN_UP;
                 y >= startY - CrushingLeapRules.LANDING_SCAN_DOWN; y--) {
                final Block ground = world.getBlockAt(blockX, y, blockZ);
                if (ground.isPassable() || !ground.getType().isSolid()) {
                    continue;
                }
                if (!world.getBlockAt(blockX, y + 1, blockZ).isPassable()
                        || !world.getBlockAt(blockX, y + 2, blockZ).isPassable()) {
                    continue;
                }
                return new Location(world, blockX + 0.5, y + 1.0, blockZ + 0.5,
                        start.getYaw(), start.getPitch());
            }
        }
        return null;
    }

    // ------------------------------------------------------------------
    // Arrow Barrage (Yuanliu Z4, archer lane)
    // ------------------------------------------------------------------

    /**
     * Z4 Arrow Barrage (2026-12-30 remake; 2027-01-02 user tuning): the caster
     * leaps into the air and fires twelve straight arrow effects into the
     * 150-degree sector selected by the
     * crosshair, one every ~0.15 s. Each arrow re-locks the single block cell
     * holding the most enemies inside the sector (falling back to random spread
     * points across the sector when it is empty). On landing it deals full, non-decayed
     * AOE damage to every live session zombie within
     * {@link ArrowBarrageRules#AOE_RADIUS} and ends in a sparse firework burst.
     *
     * @return true when the leap and volley started
     */
    boolean castArrowBarrage(final Player player, final GamePlayer gp) {
        final GameSession session = host.session();
        final World world = host.activeWorld();
        if (player == null || gp == null || session == null || world == null
                || session.getPhase() != GamePhase.RUNNING || host.cleaningUp()
                || gp.isDowned() || player.getWorld() != world) {
            return false;
        }
        final UUID playerId = player.getUniqueId();
        // A second cast before the previous leap lands replaces it cleanly.
        stopArrowBarrage(playerId, true);
        final Location start = player.getLocation().clone();
        final Vector look = player.getEyeLocation().getDirection().clone();
        look.setY(0.0);
        if (look.lengthSquared() < 1.0e-6) {
            final double yaw = Math.toRadians(player.getLocation().getYaw());
            look.setX(-Math.sin(yaw));
            look.setZ(Math.cos(yaw));
            look.setY(0.0);
        }
        look.normalize();
        final double leapHeight = freeArrowLeapHeight(world, start);
        final float lockedYaw = start.getYaw();
        final float lockedPitch = ArrowBarrageRules.LOCKED_PITCH_DEGREES;
        final boolean originalAllowFlight = player.getAllowFlight();
        final boolean originalFlying = player.isFlying();
        final ArrowBarrageCast cast = new ArrowBarrageCast(playerId, session.getRound(),
                world, start, look, leapHeight, lockedYaw, lockedPitch,
                originalAllowFlight, originalFlying);
        arrowBarrages.put(playerId, cast);
        if (leapHeight > 0.0) {
            cast.flightEngaged = true;
            player.setAllowFlight(true);
            player.setFlying(true);
        }
        player.addPotionEffect(new PotionEffect(PotionEffectType.SPEED,
                ArrowBarrageRules.SPEED_DURATION_TICKS, 0, false, false, false));
        player.setFallDistance(0.0f);
        player.setVelocity(new Vector(0.0, 0.0, 0.0));
        world.playSound(start, Sound.ENTITY_ARROW_SHOOT, 0.8f, 0.85f);
        world.spawnParticle(Particle.CLOUD, center(player), 8, 0.3, 0.1, 0.3, 0.02);
        host.feedback(player, TextLang.pick(LocalizedText.lang(player),
                "Arrow Barrage: view locked (pitch 15° down), move in the air, and fire 12 straight arrows across the 150° sector.",
                "万箭齐发：视角锁定（头朝下 15°）、可空中移动，向 150° 扇形区域连射 12 支直线箭。"), NamedTextColor.AQUA);
        cast.task = schedule(() -> tickArrowBarrage(cast), 1L);
        return true;
    }

    private void tickArrowBarrage(final ArrowBarrageCast cast) {
        final GameSession session = host.session();
        final Player player = Bukkit.getPlayer(cast.playerId);
        final GamePlayer gp = session == null ? null : session.getPlayer(cast.playerId);
        if (player == null || !player.isOnline() || player.getWorld() != cast.world
                || session == null || gp == null || gp.isDowned()
                || !roundActive(cast.castRound, cast.world)) {
            stopArrowBarrage(cast.playerId, true);
            return;
        }
        cast.elapsed++;
        final int lastShotTick = ArrowBarrageRules.FIRST_SHOT_TICK
                + (ArrowBarrageRules.ARROW_COUNT - 1) * ArrowBarrageRules.SHOT_INTERVAL_TICKS;
        final int landingTick = lastShotTick + ArrowBarrageRules.LEAP_FALL_TICKS;
        if (cast.elapsed <= landingTick) {
            holdArrowLeap(cast, player);
        }
        if (cast.elapsed >= landingTick) {
            restoreArrowFlight(cast, player);
        }
        while (cast.fired < ArrowBarrageRules.ARROW_COUNT
                && cast.elapsed >= ArrowBarrageRules.FIRST_SHOT_TICK
                + cast.fired * ArrowBarrageRules.SHOT_INTERVAL_TICKS) {
            fireArrowBarrageShot(cast, player);
            cast.fired++;
        }
        advanceArrowFlights(cast);
        if (cast.fired >= ArrowBarrageRules.ARROW_COUNT && cast.flights.isEmpty()
                && cast.elapsed >= landingTick) {
            stopArrowBarrage(cast.playerId, false);
        }
    }

    /**
     * [remake] Locks the camera to the cast view and keeps the caster on the
     * leap arc while allowing horizontal WASD movement in the air. The client
     * moves a flying player freely; only Y and the locked yaw/pitch are
     * re-applied here, so the caster can reposition without turning the view.
     */
    private static void holdArrowLeap(final ArrowBarrageCast cast, final Player player) {
        final Location current = player.getLocation();
        final Vector velocity = player.getVelocity();
        final Location destination = current.clone();
        final boolean leaping = cast.leapHeight > 0.0;
        if (leaping) {
            final Location probe = new Location(cast.world,
                    current.getX(), cast.start.getY(), current.getZ());
            final double arcY = cast.start.getY()
                    + Math.min(arrowLeapLift(cast.elapsed, cast.leapHeight),
                    freeArrowLeapHeight(cast.world, probe));
            final double groundY = arrowGroundTopY(cast.world, current.getX(), current.getZ(),
                    Math.max(current.getY(), arcY) + 3.0);
            destination.setY(Math.max(arcY, groundY));
            if (!player.getAllowFlight()) {
                player.setAllowFlight(true);
            }
            if (!player.isFlying()) {
                player.setFlying(true);
            }
        }
        destination.setYaw(cast.lockedYaw);
        destination.setPitch(cast.lockedPitch);
        final boolean viewChanged = Math.abs(Math.IEEEremainder(
                current.getYaw() - cast.lockedYaw, 360.0)) > 0.01
                || Math.abs(current.getPitch() - cast.lockedPitch) > 0.01f;
        final boolean heightChanged = leaping
                && Math.abs(current.getY() - destination.getY()) > 1.0e-4;
        if (viewChanged || heightChanged) {
            player.teleport(destination);
        }
        if (leaping) {
            if (!player.isFlying()) {
                player.setFlying(true);
            }
            player.setFallDistance(0.0f);
            player.setVelocity(new Vector(velocity.getX(), 0.0, velocity.getZ()));
        }
    }

    /** Restores the caster's original flight state when the leap ends or is cancelled. */
    private static void restoreArrowFlight(final ArrowBarrageCast cast, final Player player) {
        if (!cast.flightEngaged || cast.flightRestored) {
            return;
        }
        if (player == null || !player.isOnline()) {
            return;
        }
        player.setAllowFlight(cast.originalAllowFlight);
        player.setFlying(cast.originalAllowFlight && cast.originalFlying);
        player.setFallDistance(0.0f);
        cast.flightRestored = true;
    }

    /** Top solid-block Y under the caster's current X/Z, or -infinity when there is no ground. */
    private static double arrowGroundTopY(final World world, final double x, final double z,
                                          final double fromY) {
        final RayTraceResult hit = world.rayTraceBlocks(
                new Location(world, x, fromY, z), new Vector(0.0, -1.0, 0.0), 48.0,
                FluidCollisionMode.NEVER, true);
        if (hit != null && hit.getHitBlock() != null) {
            return hit.getHitBlock().getY() + 1.0;
        }
        return Double.NEGATIVE_INFINITY;
    }

    private static double arrowLeapLift(final int elapsed, final double leapHeight) {
        if (elapsed <= 0) {
            return 0.0;
        }
        if (elapsed <= ArrowBarrageRules.LEAP_RISE_TICKS) {
            final double progress = elapsed / (double) ArrowBarrageRules.LEAP_RISE_TICKS;
            return leapHeight * Math.sin(progress * Math.PI * 0.5);
        }
        final int lastShotTick = ArrowBarrageRules.FIRST_SHOT_TICK
                + (ArrowBarrageRules.ARROW_COUNT - 1) * ArrowBarrageRules.SHOT_INTERVAL_TICKS;
        if (elapsed <= lastShotTick) {
            return leapHeight;
        }
        final double progress = Math.min(1.0,
                (elapsed - lastShotTick) / (double) ArrowBarrageRules.LEAP_FALL_TICKS);
        return leapHeight * (1.0 - progress * progress);
    }

    /** [remake] Highest contiguous lift up to LEAP_HEIGHT that keeps the player's hitbox in free air. */
    private static double freeArrowLeapHeight(final World world, final Location base) {
        double allowed = 0.0;
        for (double lift = 0.25; lift <= ArrowBarrageRules.LEAP_HEIGHT + 1.0e-9; lift += 0.25) {
            if (!arrowLeapSpaceFree(world, base, lift)) {
                break;
            }
            allowed = lift;
        }
        return allowed;
    }

    /**
     * [remake] True when the player's collision box at this lift does not overlap
     * any block collision shape. Comparing bounding boxes (instead of whole block
     * cells) keeps slabs, stairs, carpets and beds from falsely blocking the leap.
     */
    private static boolean arrowLeapSpaceFree(final World world, final Location base,
                                              final double lift) {
        final double minY = base.getY() + lift;
        final double maxY = minY + ARROW_PLAYER_HEIGHT;
        final double minX = base.getX() - ARROW_PLAYER_HALF_WIDTH;
        final double maxX = base.getX() + ARROW_PLAYER_HALF_WIDTH;
        final double minZ = base.getZ() - ARROW_PLAYER_HALF_WIDTH;
        final double maxZ = base.getZ() + ARROW_PLAYER_HALF_WIDTH;
        final int bx0 = (int) Math.floor(minX);
        final int bx1 = (int) Math.floor(maxX);
        final int bz0 = (int) Math.floor(minZ);
        final int bz1 = (int) Math.floor(maxZ);
        final int by0 = (int) Math.floor(minY);
        final int by1 = (int) Math.floor(maxY);
        for (int x = bx0; x <= bx1; x++) {
            for (int z = bz0; z <= bz1; z++) {
                for (int y = by0; y <= by1; y++) {
                    final Block block = world.getBlockAt(x, y, z);
                    if (block.isPassable()) {
                        continue;
                    }
                    final BoundingBox box = block.getBoundingBox();
                    if (box.getMaxY() <= minY + 1.0e-4 || box.getMinY() >= maxY - 1.0e-4
                            || box.getMaxX() <= minX + 1.0e-4 || box.getMinX() >= maxX - 1.0e-4
                            || box.getMaxZ() <= minZ + 1.0e-4 || box.getMinZ() >= maxZ - 1.0e-4) {
                        continue;
                    }
                    return false;
                }
            }
        }
        return true;
    }

    /** Releases one arrow effect from the caster's eye toward the locked cell. */
    private void fireArrowBarrageShot(final ArrowBarrageCast cast, final Player player) {
        final World world = cast.world;
        final Location locked = densestArrowCell(cast);
        final Location base = locked != null ? locked : fallbackArrowSectorPoint(cast);
        final ThreadLocalRandom random = ThreadLocalRandom.current();
        final double spread = ArrowBarrageRules.TARGET_SPREAD;
        final Location target = base.clone().add(
                (random.nextDouble() * 2.0 - 1.0) * spread, 0.0,
                (random.nextDouble() * 2.0 - 1.0) * spread);
        final Location eye = player.getEyeLocation();
        final Vector forward = eye.getDirection().clone().normalize();
        final Location launch = eye.clone().add(forward.multiply(0.9));
        final double dx = target.getX() - launch.getX();
        final double dy = target.getY() - launch.getY();
        final double dz = target.getZ() - launch.getZ();
        final double distance = Math.sqrt(dx * dx + dy * dy + dz * dz);
        final int duration = (int) Math.max(ArrowBarrageRules.ARROW_FLIGHT_MIN_TICKS,
                Math.min(ArrowBarrageRules.ARROW_FLIGHT_MAX_TICKS,
                        Math.ceil(distance / ArrowBarrageRules.ARROW_FLIGHT_SPEED)));
        cast.flights.add(new ArrowFlight(world, launch, target, cast.elapsed, duration));
        world.playSound(eye, Sound.ENTITY_ARROW_SHOOT, 0.9f, 0.9f + 0.04f * cast.fired);
        world.spawnParticle(Particle.CRIT, launch, 2, 0.05, 0.05, 0.05, 0.01);
        world.spawnParticle(Particle.END_ROD, launch, 1, 0.02, 0.02, 0.02, 0.0);
    }

    /** Advances every airborne arrow effect and resolves the ones that have landed. */
    private void advanceArrowFlights(final ArrowBarrageCast cast) {
        if (cast.flights.isEmpty()) {
            return;
        }
        final World world = cast.world;
        final ItemStack arrow = new ItemStack(Material.ARROW);
        for (final ArrowFlight flight : new ArrayList<>(cast.flights)) {
            final double progress = Math.min(1.0,
                    (cast.elapsed - flight.startTick) / (double) flight.durationTicks);
            final double from = flight.lastProgress;
            final int samples = Math.max(1,
                    (int) Math.ceil((progress - from) * flight.durationTicks * 2.0));
            for (int s = 1; s <= samples; s++) {
                final double point = from + (progress - from) * (s / (double) samples);
                final Location at = flight.pointAt(point);
                world.spawnParticle(Particle.ITEM, at, 1, 0.0, 0.0, 0.0, 0.0, arrow);
                world.spawnParticle(Particle.END_ROD, at, 1, 0.02, 0.02, 0.02, 0.0);
            }
            final Location head = flight.pointAt(progress);
            world.spawnParticle(Particle.CRIT, head, 2, 0.04, 0.04, 0.04, 0.01);
            flight.lastProgress = progress;
            if (progress >= 1.0 && cast.flights.remove(flight)) {
                impactArrowBarrage(cast, flight.to);
            }
        }
    }

    /** [remake] Landing AOE: full damage to every target in radius, no distance falloff. */
    private void impactArrowBarrage(final ArrowBarrageCast cast, final Location impact) {
        final Player player = Bukkit.getPlayer(cast.playerId);
        if (player == null || !player.isOnline()) {
            return;
        }
        final World world = cast.world;
        final double radiusSquared = ArrowBarrageRules.AOE_RADIUS * ArrowBarrageRules.AOE_RADIUS;
        for (final TrackedZombie tracked : new ArrayList<>(host.zombies().values())) {
            final LivingEntity target = tracked.entity();
            if (!isLive(target) || target.getWorld() != world) {
                continue;
            }
            final Location location = target.getLocation();
            final double dx = location.getX() - impact.getX();
            final double dz = location.getZ() - impact.getZ();
            if (dx * dx + dz * dz > radiusSquared
                    || Math.abs(location.getY() - impact.getY())
                    > ArrowBarrageRules.AOE_VERTICAL_TOLERANCE) {
                continue;
            }
            host.damageZombieFromSession(target, player, ArrowBarrageRules.DAMAGE_PER_ARROW);
            world.spawnParticle(Particle.ENCHANTED_HIT, center(target), 2,
                    0.2, 0.25, 0.2, 0.02);
        }
        spawnArrowImpactBurst(world, impact);
    }

    /** [remake] Sparse firework burst played where an arrow lands. */
    private static void spawnArrowImpactBurst(final World world, final Location impact) {
        world.spawnParticle(Particle.FIREWORK, impact,
                ArrowBarrageRules.IMPACT_FIREWORK_COUNT, 0.22, 0.22, 0.22, 0.05);
        world.spawnParticle(Particle.CRIT, impact,
                ArrowBarrageRules.IMPACT_SPARK_COUNT, 0.28, 0.18, 0.28, 0.04);
        world.spawnParticle(Particle.END_ROD, impact,
                ArrowBarrageRules.IMPACT_END_ROD_COUNT, 0.25, 0.25, 0.25, 0.02);
        final int points = ArrowBarrageRules.IMPACT_RING_POINTS;
        for (int i = 0; i < points; i++) {
            final double angle = Math.PI * 2.0 * i / points;
            final Location at = new Location(world,
                    impact.getX() + Math.cos(angle) * ArrowBarrageRules.IMPACT_RING_RADIUS,
                    impact.getY() + 0.35,
                    impact.getZ() + Math.sin(angle) * ArrowBarrageRules.IMPACT_RING_RADIUS);
            final Color from = (i & 1) == 0 ? Color.fromRGB(0xFFD24A) : Color.fromRGB(0x5FD8FF);
            final Color to = (i & 1) == 0 ? Color.fromRGB(0xFF8B1F) : Color.fromRGB(0xFFFFFF);
            world.spawnParticle(Particle.DUST_COLOR_TRANSITION, at, 1, 0.0, 0.0, 0.0, 0.0,
                    new Particle.DustTransition(from, to, 0.9f));
        }
        world.playSound(impact, Sound.ENTITY_FIREWORK_ROCKET_TWINKLE, 0.4f, 1.35f);
        world.playSound(impact, Sound.ENTITY_ARROW_HIT, 0.4f, 1.1f);
    }

    /** [remake] Picks the single block cell with the most live zombies inside the sector. */
    private Location densestArrowCell(final ArrowBarrageCast cast) {
        final Map<Long, ArrowLockCell> cells = new HashMap<>();
        for (final TrackedZombie tracked : host.zombies().values()) {
            final LivingEntity entity = tracked.entity();
            if (!isLive(entity) || entity.getWorld() != cast.world) {
                continue;
            }
            final Location location = entity.getLocation();
            if (!inArrowSector(cast, location)) {
                continue;
            }
            final int x = (int) Math.floor(location.getX());
            final int y = (int) Math.floor(location.getY());
            final int z = (int) Math.floor(location.getZ());
            final long key = packArrowCell(x, y, z);
            ArrowLockCell cell = cells.get(key);
            if (cell == null) {
                final double dx = x + 0.5 - cast.sectorOrigin.getX();
                final double dz = z + 0.5 - cast.sectorOrigin.getZ();
                cell = new ArrowLockCell(x, y, z, dx * dx + dz * dz);
                cells.put(key, cell);
            }
            cell.count++;
        }
        ArrowLockCell best = null;
        for (final ArrowLockCell cell : cells.values()) {
            if (best == null || cell.count > best.count
                    || (cell.count == best.count
                    && cell.distanceSquared < best.distanceSquared)) {
                best = cell;
            }
        }
        if (best == null) {
            return null;
        }
        return new Location(cast.world, best.x + 0.5, best.y + 0.15, best.z + 0.5);
    }

    private static long packArrowCell(final int x, final int y, final int z) {
        return ((long) (x & 0x3FFFFFF) << 38)
                | ((long) (z & 0x3FFFFFF) << 12) | (long) (y & 0xFFF);
    }

    /** Horizontal 150° sector test: in range, inside the cone, same floor band. */
    private static boolean inArrowSector(final ArrowBarrageCast cast, final Location target) {
        final double dx = target.getX() - cast.sectorOrigin.getX();
        final double dz = target.getZ() - cast.sectorOrigin.getZ();
        final double distanceSquared = dx * dx + dz * dz;
        if (distanceSquared > ArrowBarrageRules.TARGET_RANGE * ArrowBarrageRules.TARGET_RANGE) {
            return false;
        }
        if (Math.abs(target.getY() - cast.sectorOrigin.getY())
                > ArrowBarrageRules.SECTOR_VERTICAL_TOLERANCE) {
            return false;
        }
        final double distance = Math.sqrt(distanceSquared);
        if (distance < 1.0e-4) {
            return true;
        }
        final double cosine = (dx * cast.aimDirection.getX()
                + dz * cast.aimDirection.getZ()) / distance;
        return cosine >= ArrowBarrageRules.SECTOR_HALF_ANGLE_COSINE;
    }

    /**
     * [remake] Random spread landing point used when the sector holds no
     * zombies. Each of the twelve arrows takes the next angle slice of the
     * 150-degree fan and a random distance, so the empty-sector volley lands
     * across multiple positions instead of stacking on the centre line.
     */
    private static Location fallbackArrowSectorPoint(final ArrowBarrageCast cast) {
        final int count = Math.max(1, ArrowBarrageRules.ARROW_COUNT);
        final int index = cast.fallbackTargets.size() % count;
        final double slice = Math.toRadians(ArrowBarrageRules.SECTOR_ANGLE_DEGREES / count);
        final double halfAngle = Math.toRadians(ArrowBarrageRules.SECTOR_ANGLE_DEGREES * 0.5);
        final double baseAngle = Math.atan2(cast.aimDirection.getZ(), cast.aimDirection.getX());
        final ThreadLocalRandom random = ThreadLocalRandom.current();
        final double jitter = (random.nextDouble() * 2.0 - 1.0)
                * slice * ArrowBarrageRules.FALLBACK_SLICE_JITTER;
        final double angle = baseAngle - halfAngle + slice * (index + 0.5) + jitter;
        final double distance = ArrowBarrageRules.FALLBACK_MIN_DISTANCE
                + random.nextDouble() * (ArrowBarrageRules.FALLBACK_MAX_DISTANCE
                - ArrowBarrageRules.FALLBACK_MIN_DISTANCE);
        final double x = cast.sectorOrigin.getX() + Math.cos(angle) * distance;
        final double z = cast.sectorOrigin.getZ() + Math.sin(angle) * distance;
        final RayTraceResult groundHit = cast.world.rayTraceBlocks(
                new Location(cast.world, x,
                        cast.sectorOrigin.getY() + ArrowBarrageRules.FALLBACK_GROUND_PROBE_HEIGHT, z),
                new Vector(0.0, -1.0, 0.0),
                ArrowBarrageRules.FALLBACK_GROUND_PROBE_DEPTH, FluidCollisionMode.NEVER, true);
        final Location point;
        if (groundHit != null && groundHit.getHitBlock() != null) {
            point = new Location(cast.world, x, groundHit.getHitBlock().getY() + 1.15, z);
        } else {
            point = new Location(cast.world, x, cast.sectorOrigin.getY() + 0.15, z);
        }
        cast.fallbackTargets.add(point.clone());
        return point;
    }

    /** Ends one Arrow Barrage and releases the temporary flight state. */
    private void stopArrowBarrage(final UUID playerId, final boolean restorePlayer) {
        final ArrowBarrageCast cast = arrowBarrages.remove(playerId);
        if (cast == null) {
            return;
        }
        finishTask(cast.task);
        cast.flights.clear();
        final Player player = Bukkit.getPlayer(playerId);
        // Never yank a caster who moved in the air back to the cast spot; just
        // release the temporary flight state. Round teardown / revive flows
        // handle positioning themselves.
        restoreArrowFlight(cast, player);
    }


    // ------------------------------------------------------------------
    // Myriad Beam (Yuanliu Z3, mage lane — 2027-01-02 sector AOE rework)
    // ------------------------------------------------------------------

    /**
     * Z3 Myriad Beam: instant 150-degree, 6-block sector AOE. Every live
     * session zombie in the fan takes {@link MyriadBeamRules#AOE_DAMAGE}
     * (hero-class targets take {@link MyriadBeamRules#HERO_AOE_DAMAGE}) and
     * is linked to the caster (and to the other targets) by sky-blue laser
     * lines for a short visual pulse. There is no channel and no self-slow.
     *
     * @return true when the AOE was cast
     */
    boolean castMyriadBeam(final Player player, final GamePlayer gp) {
        final GameSession session = host.session();
        final World world = host.activeWorld();
        if (player == null || gp == null || session == null || world == null
                || session.getPhase() != GamePhase.RUNNING || host.cleaningUp()
                || gp.isDowned() || player.getWorld() != world) {
            return false;
        }
        final int castRound = session.getRound();
        final Location origin = player.getEyeLocation().clone();
        final Location sectorOrigin = player.getLocation().clone();
        final Vector direction = horizontalAim(player);
        final List<LivingEntity> targets = myriadSectorTargets(world, sectorOrigin, direction);
        targets.sort((a, b) -> Double.compare(
                a.getLocation().distanceSquared(sectorOrigin),
                b.getLocation().distanceSquared(sectorOrigin)));
        final List<UUID> linkTargetIds = new ArrayList<>();
        final Map<UUID, Location> linkFallbacks = new HashMap<>();
        int hits = 0;
        for (final LivingEntity target : targets) {
            final TrackedZombie tracked = host.zombies().get(target.getUniqueId());
            final double damage = tracked != null && MyriadBeamRules.isHeroKind(tracked.kind())
                    ? MyriadBeamRules.HERO_AOE_DAMAGE : MyriadBeamRules.AOE_DAMAGE;
            final Location targetCenter = center(target);
            host.damageZombieFromSession(target, player, damage);
            world.spawnParticle(Particle.ENCHANTED_HIT, targetCenter, 6, 0.3, 0.3, 0.3, 0.03);
            world.spawnParticle(Particle.ELECTRIC_SPARK, targetCenter, 8, 0.25, 0.3, 0.25, 0.05);
            if (linkTargetIds.size() < MyriadBeamRules.MAX_LINK_VISUALS) {
                linkTargetIds.add(target.getUniqueId());
                linkFallbacks.put(target.getUniqueId(), targetCenter.clone());
            }
            hits++;
        }
        spawnMyriadSectorOutline(world, sectorOrigin, direction);
        startMyriadLinkVisuals(player, world, castRound, origin, linkTargetIds, linkFallbacks);
        world.playSound(sectorOrigin, Sound.ENTITY_EVOKER_CAST_SPELL, 1.0f, 0.8f);
        if (!linkTargetIds.isEmpty()) {
            world.playSound(sectorOrigin, Sound.BLOCK_CONDUIT_ACTIVATE, 0.6f, 1.6f);
        }
        host.feedback(player, TextLang.fmt(LocalizedText.lang(player),
                "Myriad Beam: 150° / 6-block AOE hit {0} targets.",
                "万妙之法：150° / 6 格扇形 AOE，命中 {0} 个目标。", hits), NamedTextColor.AQUA);
        return true;
    }

    /** Live session zombies inside the horizontal 150-degree, 6-block fan. */
    private List<LivingEntity> myriadSectorTargets(final World world, final Location origin,
                                                   final Vector direction) {
        final List<LivingEntity> result = new ArrayList<>();
        final double rangeSquared = MyriadBeamRules.SECTOR_RADIUS
                * MyriadBeamRules.SECTOR_RADIUS;
        for (final TrackedZombie tracked : new ArrayList<>(host.zombies().values())) {
            final LivingEntity entity = tracked.entity();
            if (!isLive(entity) || entity.getWorld() != world) {
                continue;
            }
            final Location location = entity.getLocation();
            final double dx = location.getX() - origin.getX();
            final double dz = location.getZ() - origin.getZ();
            final double distanceSquared = dx * dx + dz * dz;
            if (distanceSquared > rangeSquared
                    || Math.abs(location.getY() - origin.getY())
                    > MyriadBeamRules.SECTOR_VERTICAL_TOLERANCE) {
                continue;
            }
            if (distanceSquared > 1.0e-4) {
                final double cosine = (dx * direction.getX() + dz * direction.getZ())
                        / Math.sqrt(distanceSquared);
                if (cosine < MyriadBeamRules.SECTOR_HALF_ANGLE_COSINE) {
                    continue;
                }
            }
            result.add(entity);
        }
        return result;
    }

    /** [remake] Draws the 150-degree outer arc and both boundary spokes. */
    private static void spawnMyriadSectorOutline(final World world, final Location origin,
                                                 final Vector direction) {
        final double baseAngle = Math.atan2(direction.getZ(), direction.getX());
        final double halfAngle = Math.toRadians(MyriadBeamRules.SECTOR_ANGLE_DEGREES * 0.5);
        final double radius = MyriadBeamRules.SECTOR_RADIUS;
        final double y = origin.getY() + 0.35;
        for (int i = 0; i <= MyriadBeamRules.SECTOR_ARC_SAMPLES; i++) {
            final double angle = baseAngle - halfAngle
                    + (2.0 * halfAngle) * i / (double) MyriadBeamRules.SECTOR_ARC_SAMPLES;
            final Location at = new Location(world,
                    origin.getX() + Math.cos(angle) * radius, y,
                    origin.getZ() + Math.sin(angle) * radius);
            world.spawnParticle(Particle.DUST_COLOR_TRANSITION, at, 1, 0.0, 0.0, 0.0, 0.0,
                    new Particle.DustTransition(Color.fromRGB(0x5FD8FF),
                            Color.fromRGB(0xB8F3FF), 0.95f));
            if (i % 4 == 0) {
                world.spawnParticle(Particle.END_ROD, at, 1, 0.02, 0.03, 0.02, 0.0);
            }
        }
        for (final double side : new double[]{-1.0, 1.0}) {
            final double angle = baseAngle + side * halfAngle;
            final int steps = 14;
            for (int i = 1; i <= steps; i++) {
                final double r = radius * i / (double) steps;
                final Location at = new Location(world,
                        origin.getX() + Math.cos(angle) * r, y,
                        origin.getZ() + Math.sin(angle) * r);
                world.spawnParticle(Particle.DUST_COLOR_TRANSITION, at, 1, 0.0, 0.0, 0.0, 0.0,
                        new Particle.DustTransition(Color.fromRGB(0x5FD8FF),
                                Color.fromRGB(0xB8F3FF), 0.8f));
            }
        }
    }

    /**
     * Starts the short-lived laser-link pulse. The caster is linked to every
     * hit target and the targets are linked in a chain, so the 150-degree AOE
     * reads as a connected network rather than isolated explosions.
     */
    private void startMyriadLinkVisuals(final Player player, final World world,
                                        final int castRound, final Location origin,
                                        final List<UUID> targetIds,
                                        final Map<UUID, Location> fallbackAnchors) {
        if (targetIds.isEmpty()) {
            return;
        }
        final UUID playerId = player.getUniqueId();
        drawMyriadLinks(world, origin, myriadLinkPoints(world, targetIds, fallbackAnchors), 0);
        final int[] tick = {0};
        final BukkitTask[] task = new BukkitTask[1];
        task[0] = schedule(() -> {
            tick[0]++;
            if (!roundActive(castRound, world)) {
                finishTask(task[0]);
                return;
            }
            final Player online = Bukkit.getPlayer(playerId);
            final Location from = online != null && online.isOnline()
                    && online.getWorld() == world ? online.getEyeLocation() : origin;
            drawMyriadLinks(world, from,
                    myriadLinkPoints(world, targetIds, fallbackAnchors), tick[0]);
            if (tick[0] >= MyriadBeamRules.LINK_VISUAL_TICKS) {
                finishTask(task[0]);
            }
        }, 1L);
    }

    /** Current link endpoints; moving targets follow their entity, dead ones keep the cast snapshot. */
    private List<Location> myriadLinkPoints(final World world, final List<UUID> targetIds,
                                            final Map<UUID, Location> fallbackAnchors) {
        final List<Location> points = new ArrayList<>(targetIds.size());
        for (final UUID id : targetIds) {
            final TrackedZombie tracked = host.zombies().get(id);
            final LivingEntity entity = tracked == null ? null : tracked.entity();
            if (entity != null && isLive(entity) && entity.getWorld() == world) {
                points.add(center(entity));
            } else {
                final Location fallback = fallbackAnchors.get(id);
                if (fallback != null) {
                    points.add(fallback.clone());
                }
            }
        }
        return points;
    }

    private static void drawMyriadLinks(final World world, final Location origin,
                                        final List<Location> points, final int tick) {
        for (final Location point : points) {
            drawMyriadLink(world, origin, point, tick);
        }
        for (int i = 1; i < points.size(); i++) {
            drawMyriadLink(world, points.get(i - 1), points.get(i), tick + i);
        }
    }

    /** [remake] Sky-blue laser link with END_ROD cores and travelling sparks. */
    private static void drawMyriadLink(final World world, final Location from,
                                       final Location to, final int tick) {
        final Vector delta = to.toVector().subtract(from.toVector());
        final double length = delta.length();
        if (length < 0.05) {
            return;
        }
        final double spacing = MyriadBeamRules.LINK_SAMPLE_SPACING;
        final Vector step = delta.clone().normalize().multiply(spacing);
        final Location point = from.clone();
        final int count = (int) Math.floor(length / spacing);
        for (int i = 0; i <= count; i++) {
            world.spawnParticle(Particle.DUST_COLOR_TRANSITION, point, 1, 0.0, 0.0, 0.0, 0.0,
                    new Particle.DustTransition(Color.fromRGB(0x5FD8FF),
                            Color.fromRGB(0xFFFFFF), 1.0f));
            if ((i & 1) == 0) {
                world.spawnParticle(Particle.END_ROD, point, 1, 0.01, 0.01, 0.01, 0.0);
            }
            if ((i + tick) % 4 == 0) {
                world.spawnParticle(Particle.ELECTRIC_SPARK, point, 1,
                        0.04, 0.04, 0.04, 0.02);
            }
            point.add(step);
        }
        final double pulse = ((tick % MyriadBeamRules.LINK_VISUAL_TICKS) + 1.0)
                / MyriadBeamRules.LINK_VISUAL_TICKS;
        final Location at = from.clone().add(delta.clone().multiply(pulse));
        world.spawnParticle(Particle.FIREWORK, at, 2, 0.05, 0.05, 0.05, 0.01);
        if (tick == 0) {
            world.spawnParticle(Particle.FLASH, to, 1, 0.0, 0.0, 0.0, 0.0);
        }
    }

    // ------------------------------------------------------------------
    // Ice Bind
    // ------------------------------------------------------------------

    /**
     * Freezes every live session zombie in the active world for 5 seconds,
     * deals 75% maximum-health damage to fire-type zombies at cast, then
     * applies a 50% movement-speed slow for another 5 seconds.
     *
     * @return whether at least one zombie was present (the caster's cooldown
     *         should only start on a successful cast)
     */
    boolean castIceBind(final Player player, final GamePlayer gp) {
        final GameSession session = host.session();
        final World world = host.activeWorld();
        if (player == null || session == null || world == null
                || session.getPhase() != GamePhase.RUNNING || host.cleaningUp()) {
            return false;
        }
        final List<LivingEntity> targets = liveSessionZombies(world);
        if (targets.isEmpty()) {
            return false;
        }
        final int castRound = session.getRound();
        final NamespacedKey slowKey = nextSlowKey("skill_ice_bind_slow");
        int fireHits = 0;
        for (final LivingEntity target : targets) {
            final TrackedZombie tracked = host.zombies().get(target.getUniqueId());
            if (tracked == null || !isFireTarget(tracked.kind(), target)) {
                continue;
            }
            final double damage = maxHealth(target)
                    * SkillRules.ICE_BIND_FIRE_MAX_HEALTH_FRACTION;
            if (damage > 0.0) {
                fireHits++;
                host.damageZombieFromSession(target, player, damage);
            }
        }

        final List<LivingEntity> frozen = new ArrayList<>();
        for (final LivingEntity target : targets) {
            if (!isLive(target)) {
                continue;
            }
            frozen.add(target);
            target.addPotionEffect(new PotionEffect(PotionEffectType.SLOWNESS,
                    SkillRules.ICE_BIND_FREEZE_TICKS, SkillRules.ICE_BIND_ROOT_AMPLIFIER,
                    false, false, false));
            target.setVelocity(new Vector(0.0, 0.0, 0.0));
            world.spawnParticle(Particle.SNOWFLAKE, center(target),
                    SkillRules.ICE_FROZEN_PARTICLE_COUNT,
                    0.35, 0.5, 0.35, 0.01);
        }
        world.playSound(player.getLocation(), Sound.BLOCK_GLASS_BREAK, 1.0f, 0.75f);
        host.feedback(player, TextLang.fmt(LocalizedText.lang(player),
                "Ice Bind: froze {0} zombies; fire burst hit {1}.",
                "冰封：全场冻结 {0} 只怪物；火焰系爆发命中 {1} 只。",
                frozen.size(), fireHits), NamedTextColor.AQUA);

        final int[] elapsed = {0};
        final BukkitTask[] task = new BukkitTask[1];
        task[0] = schedule(() -> {
            elapsed[0]++;
            final boolean emitIcePulse = elapsed[0]
                    % SkillRules.ICE_VISUAL_INTERVAL_TICKS == 0;
            if (!roundActive(castRound, world)) {
                removeSlow(frozen, slowKey);
                finishTask(task[0]);
                return;
            }
            if (elapsed[0] <= SkillRules.ICE_BIND_FREEZE_TICKS) {
                for (final LivingEntity target : frozen) {
                    if (isLive(target)) {
                        target.setVelocity(new Vector(0.0, 0.0, 0.0));
                    }
                }
                if (elapsed[0] == SkillRules.ICE_BIND_FREEZE_TICKS) {
                    for (final LivingEntity target : frozen) {
                        if (!isLive(target)) {
                            continue;
                        }
                        // Leave the root Slowness to expire naturally; a later
                        // overlapping cast may have refreshed it for longer.
                        applySlow(target, slowKey, -0.5);
                    }
                }
                if (emitIcePulse) {
                    for (final LivingEntity target : frozen) {
                        if (isLive(target)) {
                            spawnIceParticles(target, true);
                        }
                    }
                }
            } else if (emitIcePulse) {
                for (final LivingEntity target : frozen) {
                    if (isLive(target)) {
                        spawnIceParticles(target, false);
                    }
                }
            }
            if (elapsed[0] >= SkillRules.ICE_BIND_FREEZE_TICKS
                    + SkillRules.ICE_BIND_SLOW_TICKS) {
                removeSlow(frozen, slowKey);
                finishTask(task[0]);
            }
        }, 1L);
        return true;
    }

    /** Refreshes the Frozen Bullets slow aura for its 4s Slowness window. */
    void applyFrozenBulletsAura(final LivingEntity target, final long now) {
        if (target == null || !isLive(target)) {
            return;
        }
        frozenBulletAuras.put(target.getUniqueId(), new FrozenBulletAura(target,
                now + Math.max(0L, CombatRules.FROZEN_BULLETS_DURATION_MILLIS)));
    }

    /**
     * Driven by the existing 1-tick weapon task. The slow aura uses exactly
     * 25% of the Ice Bind frozen-phase particle count per pulse and stops when
     * the 4s Frozen Bullets window expires or the target dies/leaves.
     */
    void tickFrozenBulletAuras(final long now) {
        final GameSession session = host.session();
        if (session == null || session.getPhase() != GamePhase.RUNNING || host.cleaningUp()) {
            frozenBulletAuras.clear();
            return;
        }
        if (frozenBulletAuras.isEmpty()) {
            return;
        }
        iceParticleTick++;
        final boolean emit = iceParticleTick % SkillRules.ICE_VISUAL_INTERVAL_TICKS == 0;
        for (final UUID id : new ArrayList<>(frozenBulletAuras.keySet())) {
            final FrozenBulletAura aura = frozenBulletAuras.get(id);
            if (aura == null) {
                continue;
            }
            if (now >= aura.expiresAtMillis || !isLive(aura.target)) {
                frozenBulletAuras.remove(id);
                continue;
            }
            if (emit) {
                spawnIceParticles(aura.target, false);
            }
        }
    }

    private static void spawnIceParticles(final LivingEntity target, final boolean frozen) {
        final int count = frozen ? SkillRules.ICE_FROZEN_PARTICLE_COUNT
                : SkillRules.ICE_SLOW_PARTICLE_COUNT;
        target.getWorld().spawnParticle(Particle.SNOWFLAKE, center(target), count,
                0.35, 0.55, 0.35, 0.01);
    }

    // ------------------------------------------------------------------
    // Magic Armor
    // ------------------------------------------------------------------

    /**
     * Applies the 12-second full Netherite + Protection IV armor set and the
     * upgraded Undying Demonic Form (不灭魔躯) windows: incoming damage ×0.7,
     * outgoing damage ×1.3, knockback + slow immunity. The caster's melee
     * weapon is swapped for a temporary Ruinous Blade item (no Ruinous Edge
     * stacks, 1.5 s cooldown) and restored when the form ends. Returns the
     * cooldown calculated from the pre-cast armor tier / Protection IV tier
     * (kept unchanged).
     *
     * @return cooldown in milliseconds, or {@code -1} when there is no running session
     */
    long castMagicArmor(final Player player, final GamePlayer gp) {
        final GameSession session = host.session();
        final World world = host.activeWorld();
        if (player == null || gp == null || session == null || world == null
                || session.getPhase() != GamePhase.RUNNING || host.cleaningUp()) {
            return -1L;
        }
        final UUID playerId = player.getUniqueId();
        finishArmorBuff(playerId);
        final boolean protectionTierEnabled =
                GameplayOption.MAGIC_ARMOR_PROTECTION_IV_TIER.appliesTo(session.getMapId())
                        && session.getGameplayOptions().isEnabled(
                        GameplayOption.MAGIC_ARMOR_PROTECTION_IV_TIER);
        final long cooldown = SkillRules.magicArmorCooldownMillis(gp.getArmorTier(),
                hasFullProtectionFourArmor(player), protectionTierEnabled);
        final ItemStack savedMelee = cloneOrNull(
                player.getInventory().getItem(HotbarLayout.MELEE_SLOT));
        final WeaponType savedMeleeType = host.weaponItems().weaponOf(savedMelee);
        final ArmorBuff buff = new ArmorBuff(playerId, session.getRound(), gp.getArmorTier(),
                snapshotArmor(player), savedMelee, savedMeleeType,
                SkillRules.MAGIC_ARMOR_DURATION_TICKS);
        applyMagicArmorSet(player);
        applyMagicArmorBlade(player);
        armorBuffs.put(playerId, buff);
        final long formUntil = System.currentTimeMillis()
                + (SkillRules.MAGIC_ARMOR_DURATION_TICKS + 2) * 50L;
        grantFormIncomingReduction(player, formUntil, SkillRules.MAGIC_ARMOR_INCOMING_MULTIPLIER);
        grantOutgoingBonus(player, formUntil, SkillRules.MAGIC_ARMOR_OUTGOING_MULTIPLIER);
        grantKnockbackImmunity(player, formUntil);
        world.spawnParticle(Particle.SOUL_FIRE_FLAME, center(player), 36, 0.65, 0.9, 0.65, 0.025);
        world.spawnParticle(Particle.END_ROD, center(player), 16, 0.45, 0.75, 0.45, 0.015);
        spawnDarkDemonicRing(world, player.getLocation().clone().add(0.0, 0.2, 0.0));
        world.playSound(player.getLocation(), Sound.ITEM_ARMOR_EQUIP_NETHERITE, 1.25f, 0.75f);
        world.playSound(player.getLocation(), Sound.BLOCK_RESPAWN_ANCHOR_CHARGE, 0.65f, 1.15f);
        world.playSound(player.getLocation(), Sound.ENTITY_WITHER_SPAWN, 0.35f, 1.4f);
        host.feedback(player, TextLang.fmt(LocalizedText.lang(player),
                "Magic Armor (Undying Demonic Form): Netherite + Prot IV for 12s (CD {0}s), -30% damage taken, +30% damage dealt, knockback/slow immune. Melee replaced by Ruinous Blade (no stacks, 1.5s CD).",
                "魔铠·不灭魔躯：下界合金甲 + 保护 IV，持续 12 秒（冷却 {0} 秒）；受伤 -30%、伤害 +30%、免疫击退与减速。近战武器替换为破灭刃击（无需被动，1.5 秒冷却）。",
                cooldown / 1000L), NamedTextColor.DARK_PURPLE);
        buff.task = schedule(() -> tickArmorBuff(buff), 1L);
        return cooldown;
    }

    /** Swaps the melee slot to the temporary Ruinous Blade item (stack-free). */
    private void applyMagicArmorBlade(final Player player) {
        player.getInventory().setItem(HotbarLayout.MELEE_SLOT,
                host.skillItems().createMagicArmorBlade(LocalizedText.lang(player)));
    }

    /** Restores the melee weapon saved when Magic Armor was cast. */
    private void restoreMagicArmorBlade(final Player player, final ArmorBuff buff) {
        final ItemStack current = player.getInventory().getItem(HotbarLayout.MELEE_SLOT);
        if (host.skillItems().isMagicArmorBlade(current)
                || current == null || current.getType().isAir()) {
            player.getInventory().setItem(HotbarLayout.MELEE_SLOT, cloneOrNull(buff.savedMelee));
        }
    }

    /** Base melee type behind the Magic Armor blade item (for left-click swings). */
    WeaponType magicArmorBladeBaseWeapon(final Player player) {
        if (player == null) {
            return null;
        }
        final ArmorBuff buff = armorBuffs.get(player.getUniqueId());
        return buff == null ? null : buff.savedMeleeType;
    }

    /**
     * Magic Armor's stack-free Ruinous Blade: right-clicking the temporary
     * melee blade locks the nearest live zombie within 12 blocks and dashes.
     * It ignores Ruinous Edge charges and has its own 1.5-second cooldown,
     * independent from the Magic Armor skill cooldown.
     *
     * @return true when the right-click was consumed (dash, cooldown, or no target)
     */
    boolean tryUseMagicArmorBlade(final Player player, final GamePlayer gp) {
        if (player == null) {
            return false;
        }
        final UUID playerId = player.getUniqueId();
        final ArmorBuff buff = armorBuffs.get(playerId);
        if (buff == null) {
            return false;
        }
        final GameSession session = host.session();
        final World world = host.activeWorld();
        if (session == null || world == null || session.getPhase() != GamePhase.RUNNING
                || session.getRound() != buff.castRound || host.cleaningUp()
                || gp == null || gp.isDowned() || player.getWorld() != world
                || player.isDead() || player.getHealth() <= 0.0) {
            finishArmorBuff(playerId);
            return false;
        }
        final long now = System.currentTimeMillis();
        final Long readyAt = magicArmorBladeReadyAtMillis.get(playerId);
        if (readyAt != null && now < readyAt) {
            if (player.isOnline()) {
                final long remaining = readyAt - now;
                host.feedback(player, TextLang.fmt(LocalizedText.lang(player),
                        "Ruinous Blade cooldown: {0}s",
                        "破灭刃击冷却中：{0} 秒",
                        Math.max(1L, (remaining + 999L) / 1000L)), NamedTextColor.YELLOW);
            }
            return true;
        }
        final LivingEntity target = nearestRuinousTarget(player, world);
        if (target == null) {
            host.feedback(player, TextLang.pick(LocalizedText.lang(player),
                    "Ruinous Blade: no target within 12 blocks.",
                    "破灭刃击：12 格内没有可锁定的敌人。"), NamedTextColor.YELLOW);
            return true;
        }
        if (!startRuinousBladeDash(player, gp, session, world, target)) {
            return false;
        }
        magicArmorBladeReadyAtMillis.put(playerId,
                now + SkillRules.MAGIC_ARMOR_BLADE_COOLDOWN_MILLIS);
        return true;
    }

    private void tickArmorBuff(final ArmorBuff buff) {
        final Player player = Bukkit.getPlayer(buff.playerId);
        final GameSession session = host.session();
        final GamePlayer gp = session == null ? null : session.getPlayer(buff.playerId);
        if (player == null || !player.isOnline() || session == null
                || session.getPhase() != GamePhase.RUNNING
                || session.getRound() != buff.castRound || host.cleaningUp()
                || gp == null || gp.isDowned()) {
            finishArmorBuff(buff.playerId);
            return;
        }
        buff.ticksRemaining--;
        if (buff.ticksRemaining <= 0) {
            finishArmorBuff(buff.playerId);
            return;
        }
        // Keep the temporary Ruinous Blade in slot 1 throughout the form. If a
        // new melee weapon was acquired meanwhile, remember it as the restore
        // target before re-applying the blade.
        final ItemStack currentMelee = player.getInventory().getItem(HotbarLayout.MELEE_SLOT);
        if (!host.skillItems().isMagicArmorBlade(currentMelee)) {
            if (currentMelee == null || currentMelee.getType().isAir()) {
                applyMagicArmorBlade(player);
            } else {
                final WeaponType newType = host.weaponItems().weaponOf(currentMelee);
                if (newType != null && newType.isMelee()) {
                    buff.savedMelee = currentMelee.clone();
                    buff.savedMeleeType = newType;
                    applyMagicArmorBlade(player);
                }
                // An unexpected non-melee item is left untouched instead of
                // overwriting the saved melee weapon snapshot.
            }
        }
        final long now = System.currentTimeMillis();
        // Rolling windows keep the Undying Demonic Form buffs in sync with the
        // tick-counted duration even under server lag.
        grantFormIncomingReduction(player, now + 150L, SkillRules.MAGIC_ARMOR_INCOMING_MULTIPLIER);
        grantOutgoingBonus(player, now + 150L, SkillRules.MAGIC_ARMOR_OUTGOING_MULTIPLIER);
        grantKnockbackImmunity(player, now + 150L);
        // Undying Demonic Form is immune to slowing: shed Slowness every tick.
        if (player.hasPotionEffect(PotionEffectType.SLOWNESS)) {
            player.removePotionEffect(PotionEffectType.SLOWNESS);
        }
        // Keep the remaining duration visible in the action bar throughout the
        // buff (refresh faster than the 0.5s HUD clear pass).
        if (buff.ticksRemaining % 5 == 0) {
            final String remaining = String.format(Locale.ROOT, "%.1f",
                    buff.ticksRemaining / 20.0);
            host.feedback(player, TextLang.pick(LocalizedText.lang(player),
                    "Magic Armor: " + remaining + "s",
                    "魔铠：" + remaining + " 秒"), NamedTextColor.DARK_PURPLE);
        }
        // Persistent soul-fire body aura while the armor transformation is up.
        if ((buff.ticksRemaining & 1) == 0) {
            player.getWorld().spawnParticle(Particle.SOUL_FIRE_FLAME, center(player),
                    4, 0.35, 0.65, 0.35, 0.015);
        }
        if (buff.ticksRemaining % SkillRules.MAGIC_ARMOR_AURA_INTERVAL_TICKS == 0) {
            player.getWorld().spawnParticle(Particle.DUST_COLOR_TRANSITION, center(player),
                    2, 0.45, 0.7, 0.45, 0.0,
                    new Particle.DustTransition(Color.fromRGB(0x7A0A0A),
                            Color.fromRGB(0x1A1A1A), 1.0f));
        }
    }

    /** Ends Magic Armor for a quitting player before the rejoin inventory snapshot is taken. */
    void endMagicArmorForPlayer(final Player player) {
        if (player == null) {
            return;
        }
        finishArmorBuff(player.getUniqueId(), player);
    }

    private void finishArmorBuff(final UUID playerId) {
        finishArmorBuff(playerId, Bukkit.getPlayer(playerId));
    }

    private void finishArmorBuff(final UUID playerId, final Player knownPlayer) {
        final ArmorBuff buff = armorBuffs.remove(playerId);
        if (buff == null) {
            return;
        }
        finishTask(buff.task);
        final Player player = knownPlayer != null ? knownPlayer : Bukkit.getPlayer(playerId);
        if (player == null) {
            clearFormBuffs(playerId);
            return;
        }
        clearFormBuffs(player);
        final GameSession session = host.session();
        final GamePlayer gp = session == null ? null : session.getPlayer(playerId);
        if (gp == null || buff.armorTierAtCast == gp.getArmorTier()) {
            restoreArmorSnapshot(player, buff.savedArmor);
        } else if (gp.getArmorTier() == null) {
            // Armor was explicitly cleared while the buff was active; do not
            // leave the temporary Netherite set behind.
            player.getInventory().setHelmet(null);
            player.getInventory().setChestplate(null);
            player.getInventory().setLeggings(null);
            player.getInventory().setBoots(null);
        } else {
            // A purchase while the buff was active changed the authoritative
            // armor tier; restore that newer set instead of the stale snapshot.
            host.m4Runtime().applyArmor(player, gp);
        }
        restoreMagicArmorBlade(player, buff);
    }

    /** [remake] Dark-red demonic ring played when the upgraded Magic Armor bursts on. */
    private static void spawnDarkDemonicRing(final World world, final Location center) {
        final int points = 16;
        final double radius = SkillRules.MAGIC_ARMOR_RING_RADIUS;
        for (int i = 0; i < points; i++) {
            final double angle = Math.PI * 2.0 * i / points;
            final Location at = new Location(world,
                    center.getX() + Math.cos(angle) * radius,
                    center.getY() + 0.15,
                    center.getZ() + Math.sin(angle) * radius);
            world.spawnParticle(Particle.DUST_COLOR_TRANSITION, at, 1, 0.0, 0.0, 0.0, 0.0,
                    new Particle.DustTransition(Color.fromRGB(0x7A0A0A),
                            Color.fromRGB(0x1A1A1A), 1.2f));
            if ((i & 3) == 0) {
                world.spawnParticle(Particle.SOUL_FIRE_FLAME, at, 1, 0.02, 0.05, 0.02, 0.01);
            }
        }
    }

    private static ItemStack[] snapshotArmor(final Player player) {
        return new ItemStack[]{
                cloneOrNull(player.getInventory().getHelmet()),
                cloneOrNull(player.getInventory().getChestplate()),
                cloneOrNull(player.getInventory().getLeggings()),
                cloneOrNull(player.getInventory().getBoots())
        };
    }

    private static ItemStack cloneOrNull(final ItemStack item) {
        return item == null ? null : item.clone();
    }

    private static void restoreArmorSnapshot(final Player player, final ItemStack[] armor) {
        if (armor == null || armor.length != 4) {
            return;
        }
        player.getInventory().setHelmet(cloneOrNull(armor[0]));
        player.getInventory().setChestplate(cloneOrNull(armor[1]));
        player.getInventory().setLeggings(cloneOrNull(armor[2]));
        player.getInventory().setBoots(cloneOrNull(armor[3]));
    }

    private static void applyMagicArmorSet(final Player player) {
        player.getInventory().setHelmet(protectionFourPiece(org.bukkit.Material.NETHERITE_HELMET));
        player.getInventory().setChestplate(protectionFourPiece(org.bukkit.Material.NETHERITE_CHESTPLATE));
        player.getInventory().setLeggings(protectionFourPiece(org.bukkit.Material.NETHERITE_LEGGINGS));
        player.getInventory().setBoots(protectionFourPiece(org.bukkit.Material.NETHERITE_BOOTS));
    }

    private static ItemStack protectionFourPiece(final org.bukkit.Material material) {
        final ItemStack item = new ItemStack(material);
        final ItemMeta meta = item.getItemMeta();
        if (meta != null) {
            meta.setUnbreakable(true);
            meta.addEnchant(Enchantment.PROTECTION,
                    SkillRules.MAGIC_ARMOR_PROTECTION_LEVEL, true);
            meta.addItemFlags(ItemFlag.HIDE_UNBREAKABLE, ItemFlag.HIDE_ATTRIBUTES);
            item.setItemMeta(meta);
        }
        return item;
    }

    /** True only when all four worn armor pieces carry Protection IV or better. */
    static boolean hasFullProtectionFourArmor(final Player player) {
        if (player == null) {
            return false;
        }
        final ItemStack[] pieces = {
                player.getInventory().getHelmet(),
                player.getInventory().getChestplate(),
                player.getInventory().getLeggings(),
                player.getInventory().getBoots()
        };
        for (final ItemStack piece : pieces) {
            if (piece == null || piece.getType().isAir()
                    || piece.getEnchantmentLevel(Enchantment.PROTECTION)
                    < SkillRules.MAGIC_ARMOR_PROTECTION_LEVEL) {
                return false;
            }
        }
        return true;
    }

    // ------------------------------------------------------------------
    // Meteor Strike
    // ------------------------------------------------------------------

    /**
     * Drops the Nether-Star meteor field at the point the player is aiming at.
     * Every live session zombie inside the 5-block radius and vertical band
     * gets a 50% movement-speed slow; a 40-damage pulse lands every second for
     * ten seconds. Targets entering later are picked up on the next check tick,
     * and targets leaving lose the slow.
     *
     * @return whether the field was placed (a valid aimed location was found)
     */
    boolean castMeteor(final Player player, final GamePlayer gp) {
        final GameSession session = host.session();
        final World world = host.activeWorld();
        if (player == null || gp == null || session == null || world == null
                || session.getPhase() != GamePhase.RUNNING || host.cleaningUp()) {
            return false;
        }
        final Location center = aimedGroundPoint(player,
                SkillRules.METEOR_TARGET_RANGE, SkillRules.METEOR_MIN_TARGET_DISTANCE);
        if (center == null) {
            return false;
        }
        final int castRound = session.getRound();
        final NamespacedKey slowKey = nextSlowKey("skill_meteor_slow");
        final int[] elapsed = {0};
        final Map<UUID, LivingEntity> slowed = new HashMap<>();
        final BukkitTask[] task = new BukkitTask[1];
        world.playSound(center, Sound.ENTITY_BLAZE_SHOOT, 1.1f, 0.55f);
        world.playSound(player.getLocation(), Sound.ENTITY_ENDERMAN_TELEPORT, 0.55f, 0.75f);
        host.feedback(player, TextLang.pick(LocalizedText.lang(player),
                "Meteor Strike: 5-block field placed for 10s.",
                "陨星：已在前方落点展开半径 5 格的陨星场，持续 10 秒。"),
                NamedTextColor.LIGHT_PURPLE);
        task[0] = schedule(() -> {
            elapsed[0] += SkillRules.METEOR_CHECK_TICKS;
            if (!roundActive(castRound, world)) {
                removeSlow(new ArrayList<>(slowed.values()), slowKey);
                finishTask(task[0]);
                return;
            }
            final Map<UUID, LivingEntity> inField = liveZombiesInMeteorField(world, center);
            for (final Map.Entry<UUID, LivingEntity> entry
                    : new ArrayList<>(slowed.entrySet())) {
                if (!inField.containsKey(entry.getKey()) || !isLive(entry.getValue())) {
                    removeSlow(entry.getValue(), slowKey);
                    slowed.remove(entry.getKey());
                }
            }
            for (final LivingEntity target : inField.values()) {
                applySlow(target, slowKey, -0.5);
                slowed.put(target.getUniqueId(), target);
            }
            spawnMeteorVisual(world, center);
            if (elapsed[0] % SkillRules.METEOR_PULSE_TICKS == 0) {
                for (final LivingEntity target : inField.values()) {
                    if (!isLive(target)) {
                        continue;
                    }
                    host.damageZombieFromSession(target, player,
                            SkillRules.METEOR_DAMAGE_PER_SECOND);
                }
                world.playSound(center, Sound.ENTITY_BLAZE_SHOOT, 0.7f, 1.25f);
            }
            if (elapsed[0] >= SkillRules.METEOR_DURATION_TICKS) {
                removeSlow(new ArrayList<>(slowed.values()), slowKey);
                slowed.clear();
                finishTask(task[0]);
            }
        }, SkillRules.METEOR_CHECK_TICKS);
        return true;
    }

    /** [remake] Ground-clamped crosshair target shared by meteor / thrown sword. */
    private static Location aimedGroundPoint(final Player player, final double maxRange,
                                             final double minFallbackDistance) {
        final World world = player.getWorld();
        final Location eye = player.getEyeLocation();
        final Vector direction = eye.getDirection().clone().normalize();
        final RayTraceResult blockHit = world.rayTraceBlocks(eye, direction,
                maxRange, FluidCollisionMode.NEVER, true);
        final Location aimed;
        if (blockHit != null && blockHit.getHitBlock() != null) {
            aimed = blockHit.getHitBlock().getRelative(BlockFace.UP).getLocation()
                    .add(0.5, 0.0, 0.5);
        } else {
            final double distance = Math.max(minFallbackDistance, maxRange);
            aimed = eye.clone().add(direction.multiply(distance));
        }
        // If the aim ends in air, drop a short ground probe below it so the
        // field sits on the floor rather than halfway up a wall.
        final Location probeFrom = aimed.clone().add(0.0, 3.0, 0.0);
        final RayTraceResult groundHit = world.rayTraceBlocks(probeFrom,
                new Vector(0.0, -1.0, 0.0), 32.0, FluidCollisionMode.NEVER, true);
        if (groundHit != null && groundHit.getHitBlock() != null) {
            return groundHit.getHitBlock().getRelative(BlockFace.UP).getLocation()
                    .add(0.5, 0.0, 0.5);
        }
        return aimed;
    }

    private static boolean inMeteorField(final LivingEntity target, final Location center) {
        final double dx = target.getLocation().getX() - center.getX();
        final double dz = target.getLocation().getZ() - center.getZ();
        final double dy = target.getLocation().getY() - center.getY();
        return dx * dx + dz * dz <= SkillRules.METEOR_RADIUS * SkillRules.METEOR_RADIUS
                && Math.abs(dy) <= SkillRules.METEOR_VERTICAL_TOLERANCE;
    }

    private Map<UUID, LivingEntity> liveZombiesInMeteorField(final World world,
                                                              final Location center) {
        final Map<UUID, LivingEntity> result = new HashMap<>();
        for (final TrackedZombie tracked : host.zombies().values()) {
            final LivingEntity entity = tracked.entity();
            if (isLive(entity) && entity.getWorld() == world
                    && inMeteorField(entity, center)) {
                result.put(entity.getUniqueId(), entity);
            }
        }
        return result;
    }

    private static void spawnMeteorVisual(final World world, final Location center) {
        final ThreadLocalRandom random = ThreadLocalRandom.current();
        final ItemStack star = new ItemStack(Material.NETHER_STAR);
        final double cloudY = center.getY() + SkillRules.METEOR_FALL_HEIGHT;
        // Thin cloud ring at the (now 5-block-high) fall ceiling.
        for (int i = 0; i < 3; i++) {
            final double angle = random.nextDouble() * Math.PI * 2.0;
            final double radius = Math.sqrt(random.nextDouble())
                    * SkillRules.METEOR_RADIUS * 0.75;
            world.spawnParticle(Particle.CLOUD, new Location(world,
                    center.getX() + Math.cos(angle) * radius, cloudY,
                    center.getZ() + Math.sin(angle) * radius),
                    1, 0.06, 0.02, 0.06, 0.0);
        }
        // Two Nether-star heads per tick (40/s, up from 4 per 5 ticks = 16/s),
        // each with a short downward trail so the falling motion is readable.
        for (int i = 0; i < 2; i++) {
            final double angle = random.nextDouble() * Math.PI * 2.0;
            final double radius = Math.sqrt(random.nextDouble()) * SkillRules.METEOR_RADIUS;
            final double x = center.getX() + Math.cos(angle) * radius;
            final double z = center.getZ() + Math.sin(angle) * radius;
            final double y = cloudY - (1.0 + random.nextDouble() * 0.9);
            for (int trail = 0; trail < 3; trail++) {
                final Location at = new Location(world, x, y - trail * 0.55, z);
                world.spawnParticle(Particle.ITEM, at, 1, 0.02, 0.03, 0.02, 0.0, star);
                if (trail == 0) {
                    world.spawnParticle(Particle.END_ROD, at, 1, 0.0, 0.02, 0.0, 0.01);
                }
            }
        }
    }

    // ------------------------------------------------------------------
    // Shared protection / buff state helpers (Z2 / Z7 / Z8 / Z9)
    // ------------------------------------------------------------------

    private SkillGuard guardFor(final Player player, final int castRound) {
        final SkillGuard existing = skillGuards.get(player.getUniqueId());
        if (existing != null && existing.castRound == castRound) {
            return existing;
        }
        final SkillGuard fresh = new SkillGuard(castRound);
        skillGuards.put(player.getUniqueId(), fresh);
        return fresh;
    }

    private SkillGuard activeGuard(final Player player) {
        if (player == null || host.cleaningUp()) {
            return null;
        }
        final SkillGuard guard = skillGuards.get(player.getUniqueId());
        if (guard == null) {
            return null;
        }
        final GameSession session = host.session();
        return session != null && session.getPhase() == GamePhase.RUNNING
                && session.getRound() == guard.castRound ? guard : null;
    }

    boolean isSkillInvulnerable(final Player player) {
        final SkillGuard guard = activeGuard(player);
        return guard != null && System.currentTimeMillis() < guard.invulnerableUntilMillis;
    }

    double incomingDamageMultiplier(final Player player) {
        final SkillGuard guard = activeGuard(player);
        if (guard == null) {
            return 1.0;
        }
        final long now = System.currentTimeMillis();
        double multiplier = 1.0;
        if (now < guard.incomingReductionUntilMillis) {
            multiplier *= guard.incomingReductionMultiplier;
        }
        if (now < guard.postSlashReductionUntilMillis) {
            multiplier *= guard.postSlashReductionMultiplier;
        }
        return multiplier;
    }

    double outgoingDamageMultiplier(final Player player) {
        final SkillGuard guard = activeGuard(player);
        if (guard == null || System.currentTimeMillis() >= guard.outgoingBonusUntilMillis) {
            return 1.0;
        }
        return guard.outgoingBonusMultiplier;
    }

    private void grantInvulnerability(final Player player, final long untilMillis) {
        final GameSession session = host.session();
        if (session == null) {
            return;
        }
        final SkillGuard guard = guardFor(player, session.getRound());
        guard.invulnerableUntilMillis = Math.max(guard.invulnerableUntilMillis, untilMillis);
    }

    private void grantKnockbackImmunity(final Player player, final long untilMillis) {
        final GameSession session = host.session();
        if (session == null) {
            return;
        }
        final SkillGuard guard = guardFor(player, session.getRound());
        guard.knockbackImmuneUntilMillis = Math.max(guard.knockbackImmuneUntilMillis, untilMillis);
        final AttributeInstance resistance = player.getAttribute(Attribute.KNOCKBACK_RESISTANCE);
        if (resistance == null) {
            return;
        }
        if (resistance.getModifier(knockbackGuardKey()) == null) {
            resistance.addTransientModifier(new AttributeModifier(knockbackGuardKey(),
                    1.0, AttributeModifier.Operation.ADD_NUMBER));
        }
        knockbackImmunePlayers.add(player.getUniqueId());
    }

    private void refreshKnockbackImmunity(final Player player) {
        if (player == null) {
            return;
        }
        final SkillGuard guard = activeGuard(player);
        if (guard != null && System.currentTimeMillis() < guard.knockbackImmuneUntilMillis) {
            return;
        }
        final AttributeInstance resistance = player.getAttribute(Attribute.KNOCKBACK_RESISTANCE);
        if (resistance != null) {
            resistance.removeModifier(knockbackGuardKey());
        }
        knockbackImmunePlayers.remove(player.getUniqueId());
    }

    private NamespacedKey knockbackGuardKey() {
        if (knockbackGuardKey == null) {
            knockbackGuardKey = new NamespacedKey(host.plugin(), "skill_guard_knockback");
        }
        return knockbackGuardKey;
    }

    /** Ends the short-lived dash/channel protection windows and clears the knockback modifier. */
    private void clearShortProtection(final Player player) {
        if (player == null) {
            return;
        }
        final SkillGuard guard = skillGuards.get(player.getUniqueId());
        if (guard != null) {
            guard.invulnerableUntilMillis = 0L;
            guard.knockbackImmuneUntilMillis = 0L;
        }
        refreshKnockbackImmunity(player);
    }

    /** Magic Armor form incoming reduction (independent window; does not touch Z7's window). */
    private void grantFormIncomingReduction(final Player player, final long untilMillis,
                                            final double multiplier) {
        final GameSession session = host.session();
        if (session == null) {
            return;
        }
        final SkillGuard guard = guardFor(player, session.getRound());
        guard.incomingReductionUntilMillis = untilMillis;
        guard.incomingReductionMultiplier = multiplier;
    }

    /** Z7 post-slash incoming reduction (independent window; multiplies with any form window). */
    private void grantPostSlashReduction(final Player player, final long untilMillis,
                                         final double multiplier) {
        final GameSession session = host.session();
        if (session == null) {
            return;
        }
        final SkillGuard guard = guardFor(player, session.getRound());
        guard.postSlashReductionUntilMillis = untilMillis;
        guard.postSlashReductionMultiplier = multiplier;
    }

    private void grantOutgoingBonus(final Player player, final long untilMillis,
                                    final double multiplier) {
        final GameSession session = host.session();
        if (session == null) {
            return;
        }
        final SkillGuard guard = guardFor(player, session.getRound());
        guard.outgoingBonusUntilMillis = untilMillis;
        guard.outgoingBonusMultiplier = multiplier;
    }

    /** Ends the rolling Undying Form windows (called by the form task or cleanup). */
    private void clearFormBuffs(final Player player) {
        if (player == null) {
            return;
        }
        clearFormBuffs(player.getUniqueId());
        refreshKnockbackImmunity(player);
    }

    private void clearFormBuffs(final UUID playerId) {
        final SkillGuard guard = skillGuards.get(playerId);
        if (guard != null) {
            guard.incomingReductionUntilMillis = 0L;
            guard.outgoingBonusUntilMillis = 0L;
            guard.knockbackImmuneUntilMillis = 0L;
        }
    }

    /** [remake] Horizontal aim unit vector from the player's crosshair, falling back to body yaw. */
    private static Vector horizontalAim(final Player player) {
        final Vector look = player.getEyeLocation().getDirection().clone();
        look.setY(0.0);
        if (look.lengthSquared() < 1.0e-6) {
            final double yaw = Math.toRadians(player.getLocation().getYaw());
            look.setX(-Math.sin(yaw));
            look.setZ(Math.cos(yaw));
            look.setY(0.0);
        }
        return look.normalize();
    }

    private static double square(final double value) {
        return value * value;
    }

    /** [remake] Horizontal distance from a point to a 2D segment. */
    private static double horizontalDistanceToSegment(final double px, final double pz,
            final double ax, final double az, final double bx, final double bz) {
        final double abx = bx - ax;
        final double abz = bz - az;
        final double lengthSquared = abx * abx + abz * abz;
        if (lengthSquared < 1.0e-9) {
            return Math.sqrt(square(px - ax) + square(pz - az));
        }
        final double t = Math.max(0.0, Math.min(1.0,
                ((px - ax) * abx + (pz - az) * abz) / lengthSquared));
        final double cx = ax + abx * t;
        final double cz = az + abz * t;
        return Math.sqrt(square(px - cx) + square(pz - cz));
    }

    /** [remake] Collision-checked horizontal dash endpoint (never through walls). */
    private static Location clampDashDestination(final World world, final Location start,
            final Vector direction, final double maxDistance, final double stepSize) {
        final Vector unit = direction.clone();
        unit.setY(0.0);
        if (unit.lengthSquared() < 1.0e-6) {
            return start.clone();
        }
        unit.normalize();
        final double step = Math.max(0.05, stepSize);
        final Vector offset = unit.multiply(step);
        final int steps = (int) Math.floor(maxDistance / step);
        Location last = start.clone();
        for (int i = 1; i <= steps; i++) {
            final Location candidate = start.clone().add(offset.clone().multiply(i));
            candidate.setY(start.getY());
            if (!arrowLeapSpaceFree(world, candidate, 0.0)) {
                break;
            }
            last = candidate;
        }
        return last;
    }

    /** [remake] Live session zombies crossed by a horizontal corridor segment. */
    private List<LivingEntity> liveZombiesInCorridor(final World world, final Location from,
            final Location to, final double halfWidth, final double verticalTolerance) {
        final List<LivingEntity> result = new ArrayList<>();
        for (final TrackedZombie tracked : new ArrayList<>(host.zombies().values())) {
            final LivingEntity entity = tracked.entity();
            if (!isLive(entity) || entity.getWorld() != world) {
                continue;
            }
            final Location location = entity.getLocation();
            if (Math.abs(location.getY() - from.getY()) > verticalTolerance) {
                continue;
            }
            if (horizontalDistanceToSegment(location.getX(), location.getZ(),
                    from.getX(), from.getZ(), to.getX(), to.getZ()) <= halfWidth) {
                result.add(entity);
            }
        }
        return result;
    }

    private static void pushAwayHorizontally(final LivingEntity target, final Location origin,
            final double strength) {
        final Vector push = target.getLocation().toVector().subtract(origin.toVector());
        push.setY(0.0);
        if (push.lengthSquared() < 1.0e-6) {
            push.setX(1.0);
            push.setZ(0.0);
        }
        push.normalize().multiply(strength);
        push.setY(0.12);
        target.setVelocity(push);
    }

    private static void healPlayer(final Player player, final double amount) {
        if (player == null || amount <= 0.0 || player.isDead()) {
            return;
        }
        final AttributeInstance max = player.getAttribute(Attribute.MAX_HEALTH);
        final double cap = max == null ? 20.0 : max.getValue();
        player.setHealth(Math.min(cap, player.getHealth() + amount));
    }

    // ------------------------------------------------------------------
    // Z2 Twin Hunt (Yuanliu assassin lane)
    // ------------------------------------------------------------------

    /**
     * Z2 Twin Hunt: dash up to 8 blocks along the crosshair over 3 ticks
     * (0.15 s), dealing 50 to every zombie crossed by the 2-block-wide path,
     * then 90 in a 2.5-block endpoint burst with 1.0 knockback. The first
     * 4 ticks are damage- and knockback-immune.
     *
     * @return true when the dash started
     */
    boolean castTwinHunt(final Player player, final GamePlayer gp) {
        final GameSession session = host.session();
        final World world = host.activeWorld();
        if (player == null || gp == null || session == null || world == null
                || session.getPhase() != GamePhase.RUNNING || host.cleaningUp()
                || gp.isDowned() || player.getWorld() != world
                || player.isDead() || player.getHealth() <= 0.0) {
            return false;
        }
        final int castRound = session.getRound();
        final Location start = player.getLocation().clone();
        final Vector aim = horizontalAim(player);
        final Location destination = clampDashDestination(world, start, aim,
                TwinHuntRules.DASH_DISTANCE, TwinHuntRules.COLLISION_STEP);
        final long now = System.currentTimeMillis();
        final long until = now + 600L;
        grantInvulnerability(player, until);
        grantKnockbackImmunity(player, until);
        player.setFallDistance(0.0f);
        player.setVelocity(new Vector(0.0, 0.0, 0.0));
        world.playSound(start, Sound.ENTITY_PLAYER_ATTACK_SWEEP, 1.2f, 1.0f);
        world.playSound(start, Sound.ENTITY_ENDERMAN_TELEPORT, 0.5f, 1.6f);
        host.feedback(player, TextLang.pick(LocalizedText.lang(player),
                "Twin Hunt: dash and tear through the path.",
                "断生双狩：展爪突进，撕裂路径与终点。"), NamedTextColor.AQUA);
        final List<LivingEntity> pathTargets = liveZombiesInCorridor(world, start, destination,
                TwinHuntRules.PATH_HALF_WIDTH, TwinHuntRules.PATH_VERTICAL_TOLERANCE);
        for (final LivingEntity target : pathTargets) {
            host.damageZombieFromSession(target, player, TwinHuntRules.PATH_DAMAGE);
            world.spawnParticle(Particle.SWEEP_ATTACK, center(target), 2, 0.25, 0.2, 0.25, 0.0);
            world.spawnParticle(Particle.CRIT, center(target), 4, 0.25, 0.25, 0.25, 0.04);
        }
        spawnTwinHuntPath(world, start, destination);
        final int[] elapsed = {0};
        final BukkitTask[] task = new BukkitTask[1];
        task[0] = schedule(() -> {
            elapsed[0]++;
            final long tickNow = System.currentTimeMillis();
            if (!roundActive(castRound, world) || !player.isOnline()
                    || player.getWorld() != world || gp.isDowned()) {
                finishTask(task[0]);
                clearShortProtection(player);
                return;
            }
            if (elapsed[0] <= TwinHuntRules.DASH_TICKS) {
                final double progress = elapsed[0] / (double) TwinHuntRules.DASH_TICKS;
                final Location at = start.clone().add(
                        (destination.getX() - start.getX()) * progress, 0.0,
                        (destination.getZ() - start.getZ()) * progress);
                at.setY(destination.getY());
                at.setYaw(player.getLocation().getYaw());
                at.setPitch(player.getLocation().getPitch());
                player.teleport(at);
                player.setFallDistance(0.0f);
                player.setVelocity(new Vector(0.0, 0.0, 0.0));
                grantInvulnerability(player, tickNow + 150L);
                grantKnockbackImmunity(player, tickNow + 150L);
                world.spawnParticle(Particle.SWEEP_ATTACK, at.clone().add(0.0, 1.0, 0.0),
                        2, 0.2, 0.2, 0.2, 0.0);
            }
            if (elapsed[0] == TwinHuntRules.DASH_TICKS) {
                landTwinHunt(player, world, destination);
            }
            if (elapsed[0] >= TwinHuntRules.IMMUNITY_TICKS) {
                clearShortProtection(player);
                finishTask(task[0]);
            }
        }, 1L);
        return true;
    }

    private void landTwinHunt(final Player player, final World world, final Location impact) {
        final double radiusSquared = TwinHuntRules.END_RADIUS * TwinHuntRules.END_RADIUS;
        int hits = 0;
        for (final TrackedZombie tracked : new ArrayList<>(host.zombies().values())) {
            final LivingEntity target = tracked.entity();
            if (!isLive(target) || target.getWorld() != world) {
                continue;
            }
            final Location location = target.getLocation();
            final double dx = location.getX() - impact.getX();
            final double dz = location.getZ() - impact.getZ();
            if (dx * dx + dz * dz > radiusSquared
                    || Math.abs(location.getY() - impact.getY())
                    > TwinHuntRules.END_VERTICAL_TOLERANCE) {
                continue;
            }
            host.damageZombieFromSession(target, player, TwinHuntRules.END_DAMAGE);
            if (isLive(target)) {
                pushAwayHorizontally(target, impact, TwinHuntRules.END_KNOCKBACK);
            }
            world.spawnParticle(Particle.CRIT, center(target), 8, 0.3, 0.35, 0.3, 0.08);
            hits++;
        }
        final Location burst = impact.clone().add(0.0, 0.6, 0.0);
        world.spawnParticle(Particle.SWEEP_ATTACK, burst, 18, 1.8, 0.25, 1.8, 0.0);
        world.spawnParticle(Particle.CRIT, impact.clone().add(0.0, 0.8, 0.0),
                24, 1.2, 0.4, 1.2, 0.1);
        world.spawnParticle(Particle.EXPLOSION, burst, 1, 0.3, 0.1, 0.3, 0.0);
        world.playSound(impact, Sound.ENTITY_PLAYER_ATTACK_SWEEP, 1.0f, 1.15f);
        if (hits > 0) {
            host.feedback(player, TextLang.fmt(LocalizedText.lang(player),
                    "Twin Hunt: {0} targets hit at the endpoint.",
                    "断生双狩：终点命中 {0} 个目标。", hits), NamedTextColor.AQUA);
        }
    }

    private static void spawnTwinHuntPath(final World world, final Location from,
                                          final Location to) {
        final Vector delta = to.toVector().subtract(from.toVector());
        final double length = delta.length();
        if (length < 0.05) {
            return;
        }
        final Vector step = delta.clone().normalize().multiply(0.4);
        final Location point = from.clone().add(0.0, 1.0, 0.0);
        final int count = (int) Math.floor(length / 0.4);
        for (int i = 0; i <= count; i++) {
            world.spawnParticle(Particle.DUST_COLOR_TRANSITION, point, 1, 0.0, 0.0, 0.0, 0.0,
                    new Particle.DustTransition(Color.fromRGB(0x5FD8FF),
                            Color.fromRGB(0xB8F3FF), 1.0f));
            if (i % 3 == 0) {
                world.spawnParticle(Particle.CRIT, point, 1, 0.1, 0.1, 0.1, 0.02);
            }
            point.add(step);
        }
    }
    // ------------------------------------------------------------------
    // Z5 Lingering Echo (Yuanliu support lane)
    // ------------------------------------------------------------------

    /**
     * Z5 Lingering Echo: +25% speed for 3 s and eight sound waves fired along
     * the crosshair every 0.25 s (10 blocks long, 2.5 wide). Each wave deals
     * 8 damage, reflects once off a wall for ×0.75 damage, heals the caster
     * 1.5 HP when it hits at least one enemy, and heals teammates it crosses
     * (+2 HP) within 6 blocks of the caster.
     *
     * @return true when the cast started
     */
    boolean castLingeringEcho(final Player player, final GamePlayer gp) {
        final GameSession session = host.session();
        final World world = host.activeWorld();
        if (player == null || gp == null || session == null || world == null
                || session.getPhase() != GamePhase.RUNNING || host.cleaningUp()
                || gp.isDowned() || player.getWorld() != world
                || player.isDead() || player.getHealth() <= 0.0) {
            return false;
        }
        final int castRound = session.getRound();
        final UUID playerId = player.getUniqueId();
        stopLingeringEcho(playerId);
        final NamespacedKey speedKey = nextSlowKey("skill_lingering_echo_speed");
        applySlow(player, speedKey, LingeringEchoRules.SPEED_BONUS_SCALAR);
        lingeringEchoSpeedKeys.put(playerId, speedKey);
        world.playSound(player.getLocation(), Sound.BLOCK_NOTE_BLOCK_CHIME, 0.8f, 0.8f);
        host.feedback(player, TextLang.pick(LocalizedText.lang(player),
                "Lingering Echo: 8 sound waves along your aim.",
                "余音绕梁：沿准星连发 8 道音浪。"), NamedTextColor.AQUA);
        fireLingeringEchoWave(world, player, 0);
        final int[] elapsed = {0};
        final int[] wavesFired = {1};
        final BukkitTask[] task = new BukkitTask[1];
        task[0] = schedule(() -> {
            elapsed[0]++;
            if (!roundActive(castRound, world) || !player.isOnline()
                    || player.getWorld() != world || gp.isDowned()) {
                stopLingeringEcho(playerId);
                finishTask(task[0]);
                return;
            }
            final int due = Math.min(LingeringEchoRules.WAVE_COUNT,
                    1 + elapsed[0] / LingeringEchoRules.WAVE_INTERVAL_TICKS);
            while (wavesFired[0] < due) {
                fireLingeringEchoWave(world, player, wavesFired[0]);
                wavesFired[0]++;
            }
            if (elapsed[0] >= LingeringEchoRules.SPEED_DURATION_TICKS) {
                stopLingeringEcho(playerId);
                finishTask(task[0]);
            }
        }, 1L);
        lingeringEchoTasks.put(playerId, task[0]);
        return true;
    }

    private void stopLingeringEcho(final UUID playerId) {
        final BukkitTask running = lingeringEchoTasks.remove(playerId);
        if (running != null) {
            finishTask(running);
        }
        final NamespacedKey key = lingeringEchoSpeedKeys.remove(playerId);
        if (key == null) {
            return;
        }
        final Player player = Bukkit.getPlayer(playerId);
        if (player != null) {
            removeSlow(player, key);
        }
    }

    private void fireLingeringEchoWave(final World world, final Player player,
                                       final int waveIndex) {
        final Location origin = player.getEyeLocation().clone();
        final Vector direction = horizontalAim(player);
        final RayTraceResult hit = world.rayTraceBlocks(origin.clone(),
                direction.clone(), LingeringEchoRules.WAVE_LENGTH,
                FluidCollisionMode.NEVER, true);
        double firstLength = LingeringEchoRules.WAVE_LENGTH;
        Location bouncePoint = null;
        Vector reflected = null;
        if (hit != null && hit.getHitBlock() != null && hit.getHitBlockFace() != null
                && hit.getHitPosition() != null) {
            final Vector position = hit.getHitPosition();
            final double dx = position.getX() - origin.getX();
            final double dz = position.getZ() - origin.getZ();
            firstLength = Math.max(0.0, Math.min(LingeringEchoRules.WAVE_LENGTH,
                    Math.sqrt(dx * dx + dz * dz)));
            bouncePoint = new Location(world, position.getX(), origin.getY(), position.getZ());
            final Vector normal = hit.getHitBlockFace().getDirection();
            final Vector horizontalNormal = new Vector(normal.getX(), 0.0, normal.getZ());
            if (horizontalNormal.lengthSquared() > 1.0e-6) {
                horizontalNormal.normalize();
                final Vector bounce = direction.clone().subtract(
                        horizontalNormal.clone().multiply(2.0 * direction.dot(horizontalNormal)));
                bounce.setY(0.0);
                if (bounce.lengthSquared() > 1.0e-6) {
                    reflected = bounce.normalize();
                } else {
                    bouncePoint = null;
                }
            } else {
                bouncePoint = null;
            }
        }
        final Location firstEnd = origin.clone().add(direction.clone().multiply(firstLength));
        final double remaining = Math.max(0.0,
                LingeringEchoRules.WAVE_LENGTH - firstLength);
        Location secondEnd = null;
        if (bouncePoint != null && reflected != null && remaining > 0.2) {
            double bounceLength = remaining;
            final RayTraceResult bounceHit = world.rayTraceBlocks(bouncePoint.clone(),
                    reflected.clone(), remaining, FluidCollisionMode.NEVER, true);
            if (bounceHit != null && bounceHit.getHitBlock() != null
                    && bounceHit.getHitPosition() != null) {
                final Vector position = bounceHit.getHitPosition();
                bounceLength = Math.max(0.0, Math.min(remaining, Math.sqrt(
                        square(position.getX() - bouncePoint.getX())
                                + square(position.getZ() - bouncePoint.getZ()))));
            }
            secondEnd = bouncePoint.clone().add(reflected.clone().multiply(bounceLength));
        }
        final Set<UUID> hitOnce = new HashSet<>();
        int hits = damageEchoSegment(world, origin, firstEnd, player, hitOnce,
                LingeringEchoRules.WAVE_DAMAGE);
        if (secondEnd != null) {
            hits += damageEchoSegment(world, bouncePoint, secondEnd, player, hitOnce,
                    LingeringEchoRules.WAVE_DAMAGE * LingeringEchoRules.REFLECT_DAMAGE_FACTOR);
        }
        if (hits > 0) {
            healPlayer(player, Math.min(LingeringEchoRules.SELF_HEAL_WAVE_CAP,
                    LingeringEchoRules.SELF_HEAL_PER_WAVE));
            world.spawnParticle(Particle.HEART,
                    player.getLocation().clone().add(0.0, 2.1, 0.0), 3, 0.3, 0.25, 0.3, 0.01);
        }
        healLingeringEchoAllies(world, player, origin, firstEnd, bouncePoint, secondEnd);
        drawLingeringEchoWave(world, origin, firstEnd, bouncePoint, secondEnd, waveIndex);
        world.playSound(origin, Sound.BLOCK_NOTE_BLOCK_CHIME, 0.9f, 0.8f + waveIndex * 0.1f);
    }

    private int damageEchoSegment(final World world, final Location from, final Location to,
            final Player caster, final Set<UUID> alreadyHit, final double damage) {
        int hits = 0;
        for (final TrackedZombie tracked : new ArrayList<>(host.zombies().values())) {
            final LivingEntity entity = tracked.entity();
            if (!isLive(entity) || entity.getWorld() != world
                    || alreadyHit.contains(entity.getUniqueId())) {
                continue;
            }
            final Location location = entity.getLocation();
            if (Math.abs(location.getY() - from.getY())
                    > LingeringEchoRules.WAVE_VERTICAL_TOLERANCE) {
                continue;
            }
            if (horizontalDistanceToSegment(location.getX(), location.getZ(),
                    from.getX(), from.getZ(), to.getX(), to.getZ())
                    > LingeringEchoRules.WAVE_WIDTH * 0.5) {
                continue;
            }
            alreadyHit.add(entity.getUniqueId());
            host.damageZombieFromSession(entity, caster, damage);
            world.spawnParticle(Particle.ENCHANTED_HIT, center(entity), 4, 0.2, 0.3, 0.2, 0.02);
            hits++;
        }
        return hits;
    }

    private int healLingeringEchoAllies(final World world, final Player caster,
            final Location origin, final Location firstEnd, final Location bouncePoint,
            final Location secondEnd) {
        int healed = 0;
        for (final GamePlayer other : host.session().getPlayers()) {
            if (other.getUuid().equals(caster.getUniqueId()) || other.isDowned()) {
                continue;
            }
            final Player ally = Bukkit.getPlayer(other.getUuid());
            if (ally == null || !ally.isOnline() || ally.isDead()
                    || ally.getWorld() != world) {
                continue;
            }
            if (ally.getLocation().distanceSquared(caster.getLocation())
                    > LingeringEchoRules.ALLY_RANGE * LingeringEchoRules.ALLY_RANGE) {
                continue;
            }
            final double padding = LingeringEchoRules.ALLY_CORRIDOR_PADDING;
            final Location location = ally.getLocation();
            if (Math.abs(location.getY() - origin.getY())
                    > LingeringEchoRules.WAVE_VERTICAL_TOLERANCE) {
                continue;
            }
            boolean crossed = horizontalDistanceToSegment(location.getX(), location.getZ(),
                    origin.getX(), origin.getZ(), firstEnd.getX(), firstEnd.getZ())
                    <= LingeringEchoRules.WAVE_WIDTH * 0.5 + padding;
            if (!crossed && bouncePoint != null && secondEnd != null) {
                crossed = horizontalDistanceToSegment(location.getX(), location.getZ(),
                        bouncePoint.getX(), bouncePoint.getZ(),
                        secondEnd.getX(), secondEnd.getZ())
                        <= LingeringEchoRules.WAVE_WIDTH * 0.5 + padding;
            }
            if (!crossed) {
                continue;
            }
            healPlayer(ally, LingeringEchoRules.ALLY_HEAL_PER_WAVE);
            ally.playSound(ally.getLocation(), Sound.ENTITY_PLAYER_LEVELUP, 0.4f, 1.6f);
            world.spawnParticle(Particle.HEART,
                    ally.getLocation().clone().add(0.0, 2.0, 0.0), 4, 0.3, 0.25, 0.3, 0.01);
            healed++;
        }
        return healed;
    }

    private static void drawLingeringEchoWave(final World world, final Location origin,
            final Location firstEnd, final Location bouncePoint, final Location secondEnd,
            final int waveIndex) {
        drawEchoLine(world, origin, firstEnd, waveIndex);
        if (bouncePoint != null && secondEnd != null) {
            drawEchoLine(world, bouncePoint, secondEnd, waveIndex);
            world.spawnParticle(Particle.NOTE,
                    bouncePoint.clone().add(0.0, 0.4, 0.0), 5, 0.25, 0.25, 0.25, 0.6);
        }
    }

    private static void drawEchoLine(final World world, final Location from,
            final Location to, final int waveIndex) {
        final Vector delta = to.toVector().subtract(from.toVector());
        final double length = delta.length();
        if (length < 0.05) {
            return;
        }
        final Vector step = delta.clone().normalize().multiply(0.45);
        final Location point = from.clone();
        final int count = (int) Math.floor(length / 0.45);
        for (int i = 0; i <= count; i++) {
            final double travelled = i * 0.45;
            final Location note = point.clone().add(0.0,
                    Math.sin((travelled + waveIndex) * 0.9) * 0.25, 0.0);
            world.spawnParticle(Particle.NOTE, note, 1, 0.18, 0.18, 0.18, 0.45);
            world.spawnParticle(Particle.DUST_COLOR_TRANSITION, point, 1, 0.0, 0.0, 0.0, 0.0,
                    new Particle.DustTransition(Color.fromRGB(0x5FD8FF),
                            Color.fromRGB(0xFFD24A), 0.9f));
            point.add(step);
        }
        world.spawnParticle(Particle.NOTE, to.clone().add(0.0, 0.1, 0.0), 3, 0.2, 0.2, 0.2, 0.7);
    }

    // ------------------------------------------------------------------
    // Z7 Primordial Sword Surge (World Yuanliu)
    // ------------------------------------------------------------------

    /**
     * Z7 Primordial Sword Surge: a 2 s rooted, invulnerable, knockback-immune
     * wind-up; then a 100-degree, 10-block golden slash dealing 200 damage
     * (Boss-class ×1.5) with 1.5 knockback. The caster takes −20% damage for
     * the following 3 s. The slash direction is the crosshair at the end of
     * the wind-up. If the wind-up is interrupted before the slash, the
     * cooldown is refunded.
     *
     * @return true when the channel started
     */
    boolean castPrimordialSwordSurge(final Player player, final GamePlayer gp) {
        final GameSession session = host.session();
        final World world = host.activeWorld();
        if (player == null || gp == null || session == null || world == null
                || session.getPhase() != GamePhase.RUNNING || host.cleaningUp()
                || gp.isDowned() || player.getWorld() != world
                || player.isDead() || player.getHealth() <= 0.0) {
            return false;
        }
        final int castRound = session.getRound();
        final UUID playerId = player.getUniqueId();
        stopPrimordialChannel(playerId);
        final Location anchor = player.getLocation().clone();
        final long now = System.currentTimeMillis();
        grantInvulnerability(player, now + 600L);
        grantKnockbackImmunity(player, now + 600L);
        world.playSound(anchor, Sound.ENTITY_WARDEN_SONIC_CHARGE, 0.8f, 0.8f);
        world.playSound(anchor, Sound.BLOCK_BEACON_ACTIVATE, 0.9f, 0.9f);
        host.feedback(player, TextLang.pick(LocalizedText.lang(player),
                "Primordial Sword Surge: charging the golden sword wave...",
                "原初剑流破：蓄力金色剑波中……"), NamedTextColor.GOLD);
        final Vector[] slashDirection = {horizontalAim(player)};
        final int[] elapsed = {0};
        final boolean[] slashed = {false};
        final BukkitTask[] task = new BukkitTask[1];
        task[0] = schedule(() -> {
            elapsed[0]++;
            final long tickNow = System.currentTimeMillis();
            if (!roundActive(castRound, world) || !player.isOnline()
                    || player.getWorld() != world || gp.isDowned()) {
                primordialChannels.remove(playerId, task[0]);
                finishTask(task[0]);
                clearShortProtection(player);
                if (!slashed[0] && gp.getSkill() == SkillType.PRIMORDIAL_SWORD_SURGE) {
                    gp.clearSkillCooldown();
                }
                return;
            }
            if (elapsed[0] <= PrimordialSwordRules.WINDUP_TICKS) {
                holdCastingAnchor(player, anchor);
                grantInvulnerability(player, tickNow + 150L);
                grantKnockbackImmunity(player, tickNow + 150L);
                spawnPrimordialCharge(world, anchor, elapsed[0]);
                if (elapsed[0] == PrimordialSwordRules.WINDUP_TICKS / 2) {
                    world.playSound(anchor, Sound.BLOCK_BEACON_ACTIVATE, 1.0f, 1.2f);
                }
                if (elapsed[0] == PrimordialSwordRules.WINDUP_TICKS) {
                    slashed[0] = true;
                    slashDirection[0] = performPrimordialSlash(player, world, anchor);
                }
                return;
            }
            spawnPrimordialSlashWave(world, anchor, slashDirection[0],
                    elapsed[0] - PrimordialSwordRules.WINDUP_TICKS);
            if (elapsed[0] >= PrimordialSwordRules.WINDUP_TICKS
                    + PrimordialSwordRules.SLASH_VISUAL_TICKS) {
                primordialChannels.remove(playerId, task[0]);
                finishTask(task[0]);
            }
        }, 1L);
        primordialChannels.put(playerId, task[0]);
        return true;
    }

    /** Cancels an in-flight Primordial wind-up (recast / cleanup) and drops its protection. */
    private void stopPrimordialChannel(final UUID playerId) {
        final BukkitTask running = primordialChannels.remove(playerId);
        if (running == null) {
            return;
        }
        finishTask(running);
        final Player online = Bukkit.getPlayer(playerId);
        if (online != null) {
            clearShortProtection(online);
        }
    }

    private static void holdCastingAnchor(final Player player, final Location anchor) {
        final Location destination = anchor.clone();
        destination.setYaw(player.getLocation().getYaw());
        destination.setPitch(player.getLocation().getPitch());
        if (player.getLocation().distanceSquared(destination) > 1.0e-6) {
            player.teleport(destination);
        }
        player.setFallDistance(0.0f);
        player.setVelocity(new Vector(0.0, 0.0, 0.0));
    }

    private static void spawnPrimordialCharge(final World world, final Location anchor,
                                              final int tick) {
        final int points = PrimordialSwordRules.CHARGE_RING_POINTS;
        final double radius = PrimordialSwordRules.CHARGE_RING_RADIUS;
        final double spin = tick * 0.35;
        for (int i = 0; i < points; i++) {
            final double angle = spin + Math.PI * 2.0 * i / points;
            final Location at = new Location(world,
                    anchor.getX() + Math.cos(angle) * radius,
                    anchor.getY() + 0.15 + (i % 2) * 0.12,
                    anchor.getZ() + Math.sin(angle) * radius);
            world.spawnParticle(Particle.DUST_COLOR_TRANSITION, at, 1, 0.0, 0.0, 0.0, 0.0,
                    new Particle.DustTransition(Color.fromRGB(0x5FD8FF),
                            Color.fromRGB(0xFFD24A), 1.0f));
        }
        world.spawnParticle(Particle.END_ROD, anchor.clone().add(0.0, 1.2, 0.0),
                2, 0.2, 0.5, 0.2, 0.02);
        if (tick % 6 == 0) {
            world.playSound(anchor, Sound.BLOCK_BEACON_AMBIENT, 0.5f, 1.0f + tick * 0.01f);
        }
    }

    private Vector performPrimordialSlash(final Player player, final World world,
                                          final Location anchor) {
        final Vector direction = horizontalAim(player);
        final double range = PrimordialSwordRules.SLASH_RANGE;
        final double rangeSquared = range * range;
        int hits = 0;
        for (final TrackedZombie tracked : new ArrayList<>(host.zombies().values())) {
            final LivingEntity target = tracked.entity();
            if (!isLive(target) || target.getWorld() != world) {
                continue;
            }
            final Location location = target.getLocation();
            final double dx = location.getX() - anchor.getX();
            final double dz = location.getZ() - anchor.getZ();
            final double distanceSquared = dx * dx + dz * dz;
            if (distanceSquared > rangeSquared
                    || Math.abs(location.getY() - anchor.getY())
                    > PrimordialSwordRules.SLASH_VERTICAL_TOLERANCE) {
                continue;
            }
            if (distanceSquared > 1.0e-4) {
                final double cosine = (dx * direction.getX() + dz * direction.getZ())
                        / Math.sqrt(distanceSquared);
                if (cosine < PrimordialSwordRules.SECTOR_HALF_ANGLE_COSINE) {
                    continue;
                }
            }
            double damage = PrimordialSwordRules.SLASH_DAMAGE;
            if (MyriadBeamRules.isHeroKind(tracked.kind())) {
                damage *= PrimordialSwordRules.BOSS_MULTIPLIER;
            }
            host.damageZombieFromSession(target, player, damage);
            if (isLive(target)) {
                pushAwayHorizontally(target, anchor, PrimordialSwordRules.KNOCKBACK);
            }
            world.spawnParticle(Particle.ENCHANTED_HIT, center(target), 6, 0.3, 0.3, 0.3, 0.03);
            world.spawnParticle(Particle.FLASH, center(target), 1, 0.0, 0.0, 0.0, 0.0);
            hits++;
        }
        final long now = System.currentTimeMillis();
        grantPostSlashReduction(player, now + PrimordialSwordRules.POST_REDUCTION_TICKS * 50L,
                PrimordialSwordRules.POST_DAMAGE_MULTIPLIER);
        clearShortProtection(player);
        world.playSound(anchor, Sound.ENTITY_PLAYER_ATTACK_STRONG, 1.0f, 1.0f);
        world.playSound(anchor, Sound.ENTITY_WARDEN_SONIC_BOOM, 1.3f, 0.6f);
        host.feedback(player, TextLang.fmt(LocalizedText.lang(player),
                "Primordial Sword Surge: {0} targets hit.",
                "原初剑流破：命中 {0} 个目标。", hits), NamedTextColor.GOLD);
        return direction;
    }

    private static void spawnPrimordialSlashWave(final World world, final Location origin,
            final Vector direction, final int visualTick) {
        final double baseAngle = Math.atan2(direction.getZ(), direction.getX());
        final double halfAngle = Math.toRadians(PrimordialSwordRules.SECTOR_ANGLE_DEGREES * 0.5);
        final double radius = Math.min(PrimordialSwordRules.SLASH_RANGE,
                PrimordialSwordRules.ARC_START_RADIUS
                        + visualTick * PrimordialSwordRules.ARC_GROW_PER_TICK);
        final int arcPoints = 22;
        for (int layer = 0; layer < (int) PrimordialSwordRules.ARC_LAYERS; layer++) {
            final double layerRadius = Math.max(0.5, radius - layer * 0.55);
            for (int i = 0; i <= arcPoints; i++) {
                final double angle = baseAngle - halfAngle
                        + (2.0 * halfAngle) * i / (double) arcPoints;
                final Location at = new Location(world,
                        origin.getX() + Math.cos(angle) * layerRadius,
                        origin.getY() + 0.9,
                        origin.getZ() + Math.sin(angle) * layerRadius);
                world.spawnParticle(Particle.DUST_COLOR_TRANSITION, at, 1, 0.0, 0.0, 0.0, 0.0,
                        new Particle.DustTransition(Color.fromRGB(0xFFD24A),
                                Color.fromRGB(0xFF8B1F), 1.15f - layer * 0.28f));
                if (layer == 0 && (i % 3 == 0)) {
                    world.spawnParticle(Particle.FLAME, at, 1, 0.02, 0.02, 0.02, 0.0);
                }
            }
        }
        if (visualTick % 2 == 0) {
            final double sweep = Math.min(1.0,
                    visualTick / (double) PrimordialSwordRules.SLASH_VISUAL_TICKS);
            final double sweepAngle = baseAngle - halfAngle + 2.0 * halfAngle * sweep;
            final int samples = PrimordialSwordRules.SWEEP_LINE_SAMPLES;
            final double startRadius = PrimordialSwordRules.SLASH_RANGE
                    - PrimordialSwordRules.SWEEP_LINE_LENGTH;
            for (int s = 0; s < samples; s++) {
                final double r = startRadius + PrimordialSwordRules.SWEEP_LINE_LENGTH
                        * s / (double) (samples - 1);
                final Location at = new Location(world,
                        origin.getX() + Math.cos(sweepAngle) * r,
                        origin.getY() + 0.9,
                        origin.getZ() + Math.sin(sweepAngle) * r);
                world.spawnParticle(Particle.DUST_COLOR_TRANSITION, at, 1, 0.0, 0.0, 0.0, 0.0,
                        new Particle.DustTransition(Color.fromRGB(0xFFF2A8),
                                Color.fromRGB(0xFF8B1F), 1.0f));
                if (s == samples - 1) {
                    world.spawnParticle(Particle.FLAME, at, 2, 0.05, 0.05, 0.05, 0.0);
                    world.spawnParticle(Particle.SMALL_FLAME, at, 1, 0.03, 0.03, 0.03, 0.0);
                } else if (s == 0) {
                    world.spawnParticle(Particle.CRIT, at, 2, 0.05, 0.05, 0.05, 0.02);
                }
            }
            world.spawnParticle(Particle.SWEEP_ATTACK, origin.clone().add(0.0, 1.0, 0.0),
                    1, 0.2, 0.1, 0.2, 0.0);
        }
    }

    // ------------------------------------------------------------------
    // Z9 Ruinous Blade (World Kai charge skill)
    // ------------------------------------------------------------------

    /** Kill hook: +1 Ruinous Edge stack (+2 for Boss/elite) for a Z9-equipped participant. */
    void onZombieKilledForSkill(final Player killer, final ZombieKind kind) {
        if (killer == null || host.cleaningUp() || host.session() == null) {
            return;
        }
        final GamePlayer gp = host.session().getPlayer(killer.getUniqueId());
        if (gp == null || gp.isDowned() || gp.getSkill() != SkillType.RUINOUS_BLADE) {
            return;
        }
        final int gain = MyriadBeamRules.isHeroKind(kind)
                ? RuinousBladeRules.BOSS_KILL_CHARGE : RuinousBladeRules.KILL_CHARGE;
        addRuinousCharge(killer, gain);
    }

    /**
     * Session damage hook: every HITS_PER_CHARGE hits on a Z9-equipped player's
     * target grant one Ruinous Edge stack. Magic Armor's replaced melee blade
     * is explicitly stack-free (1.5 s cooldown only), so the form no longer
     * grants Ruinous Edge stacks on hit.
     */
    void onSessionDamageDealt(final Player attacker) {
        if (attacker == null || host.cleaningUp() || host.session() == null) {
            return;
        }
        final GamePlayer gp = host.session().getPlayer(attacker.getUniqueId());
        if (gp == null || gp.isDowned()) {
            return;
        }
        if (gp.getSkill() != SkillType.RUINOUS_BLADE) {
            return;
        }
        final int hits = ruinousHitCounters.merge(attacker.getUniqueId(), 1, Integer::sum);
        if (hits >= RuinousBladeRules.HITS_PER_CHARGE) {
            ruinousHitCounters.put(attacker.getUniqueId(), 0);
            addRuinousCharge(attacker, 1);
        }
    }

    private void addRuinousCharge(final Player player, final int amount) {
        if (player == null || amount <= 0 || host.cleaningUp()) {
            return;
        }
        final UUID id = player.getUniqueId();
        final int current = ruinousCharges.getOrDefault(id, 0);
        final int updated = Math.min(RuinousBladeRules.MAX_CHARGES, current + amount);
        if (updated == current) {
            return;
        }
        ruinousCharges.put(id, updated);
        host.feedback(player, TextLang.fmt(LocalizedText.lang(player),
                "Ruinous Edge: {0}/3",
                "极刃涌动：{0}/3", updated), NamedTextColor.DARK_RED);
        player.playSound(player.getLocation(), Sound.BLOCK_NOTE_BLOCK_PLING, 0.5f,
                1.0f + updated * 0.15f);
    }

    /**
     * Z9 Ruinous Blade: requires 3 Ruinous Edge stacks. Locks the nearest live
     * zombie within 12 blocks and dashes up to 10 blocks (collision-checked,
     * 0.4 s, invulnerable + knockback-immune). Path damage 70; endpoint AOE
     * radius 3 for 120 + 1.0 knockback; Boss-class targets take ×1.5.
     *
     * @return true when the dash started
     */
    boolean castRuinousBlade(final Player player, final GamePlayer gp) {
        final GameSession session = host.session();
        final World world = host.activeWorld();
        if (player == null || gp == null || session == null || world == null
                || session.getPhase() != GamePhase.RUNNING || host.cleaningUp()
                || gp.isDowned() || player.getWorld() != world
                || player.isDead() || player.getHealth() <= 0.0) {
            return false;
        }
        final UUID playerId = player.getUniqueId();
        final int charges = ruinousCharges.getOrDefault(playerId, 0);
        if (charges < RuinousBladeRules.REQUIRED_CHARGES) {
            host.feedback(player, TextLang.fmt(LocalizedText.lang(player),
                    "Ruinous Blade: Ruinous Edge {0}/3 — not ready.",
                    "破灭刃击：极刃涌动 {0}/3，尚未满层。", charges), NamedTextColor.YELLOW);
            player.playSound(player.getLocation(), Sound.ENTITY_VILLAGER_NO, 0.6f, 1.0f);
            return false;
        }
        final LivingEntity target = nearestRuinousTarget(player, world);
        if (target == null) {
            host.feedback(player, TextLang.pick(LocalizedText.lang(player),
                    "Ruinous Blade: no target within 12 blocks.",
                    "破灭刃击：12 格内没有可锁定的敌人。"), NamedTextColor.YELLOW);
            return false;
        }
        ruinousCharges.put(playerId, 0);
        ruinousHitCounters.put(playerId, 0);
        return startRuinousBladeDash(player, gp, session, world, target);
    }

    /**
     * Shared Ruinous Blade dash used by the Z9 skill and by the stack-free
     * Magic Armor melee replacement. Callers own their charge / cooldown rules.
     */
    private boolean startRuinousBladeDash(final Player player, final GamePlayer gp,
                                          final GameSession session, final World world,
                                          final LivingEntity target) {
        if (target == null || !isLive(target) || target.getWorld() != world) {
            return false;
        }
        final int castRound = session.getRound();
        final Location start = player.getLocation().clone();
        final Vector direction = target.getLocation().toVector().subtract(start.toVector());
        direction.setY(0.0);
        if (direction.lengthSquared() < 1.0e-6) {
            direction.setX(1.0);
            direction.setZ(0.0);
        }
        direction.normalize();
        final double horizontalDistance = Math.sqrt(
                square(target.getLocation().getX() - start.getX())
                        + square(target.getLocation().getZ() - start.getZ()));
        final double dashDistance = Math.min(RuinousBladeRules.DASH_DISTANCE,
                Math.max(1.0, horizontalDistance));
        final Location destination = clampDashDestination(world, start, direction,
                dashDistance, RuinousBladeRules.COLLISION_STEP);
        final long now = System.currentTimeMillis();
        grantInvulnerability(player, now + 800L);
        grantKnockbackImmunity(player, now + 800L);
        player.setVelocity(new Vector(0.0, 0.0, 0.0));
        player.setFallDistance(0.0f);
        world.playSound(start, Sound.ENTITY_PLAYER_ATTACK_SWEEP, 1.0f, 0.8f);
        world.playSound(start, Sound.ENTITY_ENDER_DRAGON_GROWL, 0.4f, 1.2f);
        host.feedback(player, TextLang.pick(LocalizedText.lang(player),
                "Ruinous Blade: strike!",
                "破灭刃击：突进斩击！"), NamedTextColor.DARK_RED);
        final List<LivingEntity> pathTargets = liveZombiesInCorridor(world, start, destination,
                RuinousBladeRules.PATH_HALF_WIDTH, RuinousBladeRules.PATH_VERTICAL_TOLERANCE);
        for (final LivingEntity pathTarget : pathTargets) {
            final TrackedZombie tracked = host.zombies().get(pathTarget.getUniqueId());
            double damage = RuinousBladeRules.PATH_DAMAGE;
            if (tracked != null && MyriadBeamRules.isHeroKind(tracked.kind())) {
                damage *= RuinousBladeRules.BOSS_MULTIPLIER;
            }
            host.damageZombieFromSession(pathTarget, player, damage);
            world.spawnParticle(Particle.SWEEP_ATTACK, center(pathTarget), 2, 0.3, 0.25, 0.3, 0.0);
        }
        spawnRuinousDashTrail(world, start, destination);
        final int[] elapsed = {0};
        final BukkitTask[] task = new BukkitTask[1];
        task[0] = schedule(() -> {
            elapsed[0]++;
            final long tickNow = System.currentTimeMillis();
            if (!roundActive(castRound, world) || !player.isOnline()
                    || player.getWorld() != world || gp.isDowned()) {
                finishTask(task[0]);
                clearShortProtection(player);
                return;
            }
            if (elapsed[0] <= RuinousBladeRules.DASH_TICKS) {
                final double progress = elapsed[0] / (double) RuinousBladeRules.DASH_TICKS;
                final Location at = start.clone().add(
                        (destination.getX() - start.getX()) * progress, 0.0,
                        (destination.getZ() - start.getZ()) * progress);
                at.setY(destination.getY());
                at.setYaw(player.getLocation().getYaw());
                at.setPitch(player.getLocation().getPitch());
                player.teleport(at);
                player.setFallDistance(0.0f);
                player.setVelocity(new Vector(0.0, 0.0, 0.0));
                grantInvulnerability(player, tickNow + 150L);
                grantKnockbackImmunity(player, tickNow + 150L);
                world.spawnParticle(Particle.DUST_COLOR_TRANSITION,
                        at.clone().add(0.0, 1.0, 0.0), 3, 0.2, 0.3, 0.2, 0.0,
                        new Particle.DustTransition(Color.fromRGB(0x7A0A0A),
                                Color.fromRGB(0x1A1A1A), 1.1f));
            }
            if (elapsed[0] == RuinousBladeRules.DASH_TICKS) {
                landRuinousBlade(player, world, destination);
                clearShortProtection(player);
                finishTask(task[0]);
            }
        }, 1L);
        return true;
    }

    private LivingEntity nearestRuinousTarget(final Player player, final World world) {
        final Location origin = player.getLocation();
        LivingEntity best = null;
        double bestDistanceSquared = RuinousBladeRules.LOCK_RANGE * RuinousBladeRules.LOCK_RANGE;
        for (final TrackedZombie tracked : host.zombies().values()) {
            final LivingEntity entity = tracked.entity();
            if (!isLive(entity) || entity.getWorld() != world) {
                continue;
            }
            final double distanceSquared = entity.getLocation().distanceSquared(origin);
            if (distanceSquared <= bestDistanceSquared) {
                bestDistanceSquared = distanceSquared;
                best = entity;
            }
        }
        return best;
    }

    private void landRuinousBlade(final Player player, final World world, final Location impact) {
        final double radiusSquared = RuinousBladeRules.END_RADIUS * RuinousBladeRules.END_RADIUS;
        int hits = 0;
        for (final TrackedZombie tracked : new ArrayList<>(host.zombies().values())) {
            final LivingEntity target = tracked.entity();
            if (!isLive(target) || target.getWorld() != world) {
                continue;
            }
            final Location location = target.getLocation();
            final double dx = location.getX() - impact.getX();
            final double dz = location.getZ() - impact.getZ();
            if (dx * dx + dz * dz > radiusSquared
                    || Math.abs(location.getY() - impact.getY())
                    > RuinousBladeRules.END_VERTICAL_TOLERANCE) {
                continue;
            }
            double damage = RuinousBladeRules.END_DAMAGE;
            if (MyriadBeamRules.isHeroKind(tracked.kind())) {
                damage *= RuinousBladeRules.BOSS_MULTIPLIER;
            }
            host.damageZombieFromSession(target, player, damage);
            if (isLive(target)) {
                pushAwayHorizontally(target, impact, RuinousBladeRules.END_KNOCKBACK);
            }
            world.spawnParticle(Particle.CRIT, center(target), 8, 0.3, 0.35, 0.3, 0.08);
            hits++;
        }
        final Location burst = impact.clone().add(0.0, 0.8, 0.0);
        world.spawnParticle(Particle.SWEEP_ATTACK, burst, 16, 2.4, 0.3, 2.4, 0.0);
        world.spawnParticle(Particle.DUST_COLOR_TRANSITION, burst, 18, 2.0, 0.35, 2.0, 0.0,
                new Particle.DustTransition(Color.fromRGB(0x7A0A0A),
                        Color.fromRGB(0x1A1A1A), 1.25f));
        world.spawnParticle(Particle.CRIT, burst, 20, 1.6, 0.4, 1.6, 0.1);
        world.playSound(impact, Sound.ENTITY_GENERIC_EXPLODE, 0.5f, 0.8f);
        if (hits > 0) {
            host.feedback(player, TextLang.fmt(LocalizedText.lang(player),
                    "Ruinous Blade: {0} targets hit at the endpoint.",
                    "破灭刃击：终点命中 {0} 个目标。", hits), NamedTextColor.DARK_RED);
        }
    }

    private static void spawnRuinousDashTrail(final World world, final Location from,
                                              final Location to) {
        final Vector delta = to.toVector().subtract(from.toVector());
        final double length = delta.length();
        if (length < 0.05) {
            return;
        }
        final Vector step = delta.clone().normalize().multiply(0.4);
        final Location point = from.clone().add(0.0, 1.0, 0.0);
        final int count = (int) Math.floor(length / 0.4);
        for (int i = 0; i <= count; i++) {
            world.spawnParticle(Particle.SWEEP_ATTACK, point, 1, 0.15, 0.15, 0.15, 0.0);
            world.spawnParticle(Particle.DUST_COLOR_TRANSITION, point, 1, 0.0, 0.0, 0.0, 0.0,
                    new Particle.DustTransition(Color.fromRGB(0x7A0A0A),
                            Color.fromRGB(0x1A1A1A), 1.0f));
            point.add(step);
        }
    }
    // ------------------------------------------------------------------
    // Timed task helpers
    // ------------------------------------------------------------------

    private BukkitTask schedule(final Runnable body, final long periodTicks) {
        final long period = Math.max(1L, periodTicks);
        final BukkitTask scheduled = Bukkit.getScheduler()
                .runTaskTimer(host.plugin(), body, period, period);
        tasks.add(scheduled);
        return scheduled;
    }

    private void finishTask(final BukkitTask task) {
        if (task == null) {
            return;
        }
        try {
            task.cancel();
        } catch (final RuntimeException ignored) {
            // Already cancelled.
        }
        tasks.remove(task);
    }

    /** Session-teardown hook: cancel every pending timed skill effect. */
    void cancelEffects() {
        frozenBulletAuras.clear();
        magicArmorBladeReadyAtMillis.clear();
        iceParticleTick = 0;
        for (final UUID playerId : new ArrayList<>(arrowBarrages.keySet())) {
            stopArrowBarrage(playerId, true);
        }
        for (final UUID playerId : new ArrayList<>(armorBuffs.keySet())) {
            finishArmorBuff(playerId);
        }
        for (final UUID playerId : new ArrayList<>(lingeringEchoSpeedKeys.keySet())) {
            stopLingeringEcho(playerId);
        }
        for (final UUID playerId : new ArrayList<>(knockbackImmunePlayers)) {
            final Player player = Bukkit.getPlayer(playerId);
            if (player == null) {
                continue;
            }
            final AttributeInstance resistance = player.getAttribute(Attribute.KNOCKBACK_RESISTANCE);
            if (resistance != null) {
                resistance.removeModifier(knockbackGuardKey());
            }
        }
        knockbackImmunePlayers.clear();
        skillGuards.clear();
        ruinousCharges.clear();
        ruinousHitCounters.clear();
        lingeringEchoTasks.clear();
        primordialChannels.clear();
        for (final BukkitTask task : new ArrayList<>(tasks)) {
            finishTask(task);
        }
        tasks.clear();
    }

    private boolean roundActive(final int castRound, final World world) {
        final GameSession session = host.session();
        return !host.cleaningUp() && session != null
                && session.getPhase() == GamePhase.RUNNING
                && session.getRound() == castRound
                && host.activeWorld() == world;
    }

    // ------------------------------------------------------------------
    // Entity / attribute helpers
    // ------------------------------------------------------------------

    private List<LivingEntity> liveSessionZombies(final World world) {
        final List<LivingEntity> result = new ArrayList<>();
        for (final TrackedZombie tracked : host.zombies().values()) {
            final LivingEntity entity = tracked.entity();
            if (isLive(entity) && entity.getWorld() == world) {
                result.add(entity);
            }
        }
        return result;
    }

    private static boolean isLive(final LivingEntity entity) {
        return entity != null && entity.isValid() && !entity.isDead()
                && entity.getHealth() > 0.0;
    }

    private static boolean isFireTarget(final ZombieKind kind, final LivingEntity target) {
        return ZombieSoakerRules.isFireTarget(kind,
                ZombieTags.profileIdFromTags(target.getScoreboardTags()));
    }

    private static double maxHealth(final LivingEntity target) {
        final AttributeInstance max = target.getAttribute(Attribute.MAX_HEALTH);
        return max == null ? target.getHealth() : max.getValue();
    }

    private static Location center(final LivingEntity target) {
        return target.getLocation().clone().add(0.0, target.getHeight() * 0.5, 0.0);
    }

    private static void applySlow(final LivingEntity target, final NamespacedKey key,
                                  final double scalar) {
        final AttributeInstance speed = target.getAttribute(Attribute.MOVEMENT_SPEED);
        if (speed != null && speed.getModifier(key) == null) {
            speed.addTransientModifier(new AttributeModifier(key, scalar,
                    AttributeModifier.Operation.MULTIPLY_SCALAR_1));
        }
    }

    private static void removeSlow(final List<LivingEntity> targets, final NamespacedKey key) {
        for (final LivingEntity target : targets) {
            if (target == null) {
                continue;
            }
            try {
                final AttributeInstance speed = target.getAttribute(Attribute.MOVEMENT_SPEED);
                if (speed != null) {
                    speed.removeModifier(key);
                }
            } catch (final RuntimeException ignored) {
                // Entity already removed during cleanup.
            }
        }
    }

    private static void removeSlow(final LivingEntity target, final NamespacedKey key) {
        removeSlow(List.of(target), key);
    }
}
