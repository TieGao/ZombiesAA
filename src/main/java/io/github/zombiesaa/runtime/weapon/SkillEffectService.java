package io.github.zombiesaa.runtime.weapon;

import io.github.zombiesaa.core.content.ArmorTier;
import io.github.zombiesaa.core.content.ArrowBarrageRules;
import io.github.zombiesaa.core.content.CrushingLeapRules;
import io.github.zombiesaa.core.content.MyriadBeamRules;
import io.github.zombiesaa.core.content.SkillRules;
import io.github.zombiesaa.core.content.WeaponType;
import io.github.zombiesaa.core.content.ZombieKind;
import io.github.zombiesaa.core.content.ZombieSoakerRules;
import io.github.zombiesaa.core.session.CombatRules;
import io.github.zombiesaa.core.session.GamePhase;
import io.github.zombiesaa.core.session.GamePlayer;
import io.github.zombiesaa.core.session.GameSession;
import io.github.zombiesaa.core.session.GameplayOption;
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
    private final Map<UUID, Long> swordReadyAtMillis = new HashMap<>();
    /** Active Myriad Beam channel task per caster. */
    private final Map<UUID, BukkitTask> channelTasks = new HashMap<>();
    /** Active Myriad Beam self-slow modifier key per caster. */
    private final Map<UUID, NamespacedKey> channelSlowKeys = new HashMap<>();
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
        private BukkitTask task;
        private int ticksRemaining;

        private ArmorBuff(final UUID playerId, final int castRound,
                          final ArmorTier armorTierAtCast, final ItemStack[] savedArmor,
                          final int durationTicks) {
            this.playerId = playerId;
            this.castRound = castRound;
            this.armorTierAtCast = armorTierAtCast;
            this.savedArmor = savedArmor;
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
     * Z4 Arrow Barrage: lock the aimed ground area for 0.3 s, then fire seven
     * waves every 0.35 s. Each wave deals 15 to every live zombie in the
     * 4-block circle (10% double-damage arrows). Speed I (+20%) is active for
     * the barrage window.
     *
     * @return true when the area was locked and the task started
     */
    boolean castArrowBarrage(final Player player, final GamePlayer gp) {
        final GameSession session = host.session();
        final World world = host.activeWorld();
        if (player == null || gp == null || session == null || world == null
                || session.getPhase() != GamePhase.RUNNING || host.cleaningUp()
                || gp.isDowned()) {
            return false;
        }
        final Location center = aimedGroundPoint(player, ArrowBarrageRules.TARGET_RANGE,
                ArrowBarrageRules.MIN_TARGET_DISTANCE);
        if (center == null) {
            return false;
        }
        final int castRound = session.getRound();
        player.addPotionEffect(new PotionEffect(PotionEffectType.SPEED,
                ArrowBarrageRules.SPEED_DURATION_TICKS, 0, false, false, false));
        world.playSound(player.getLocation(), Sound.ENTITY_ARROW_SHOOT, 0.8f, 0.9f);
        host.feedback(player, TextLang.pick(LocalizedText.lang(player),
                "Arrow Barrage: area locked for 7 volleys.",
                "万箭齐发：已锁定区域，连续落下 7 轮箭雨。"), NamedTextColor.AQUA);
        final int[] elapsed = {0};
        final int[] waves = {0};
        final BukkitTask[] task = new BukkitTask[1];
        task[0] = schedule(() -> {
            elapsed[0]++;
            if (!roundActive(castRound, world) || !player.isOnline()
                    || player.getWorld() != world || gp.isDowned()) {
                finishTask(task[0]);
                return;
            }
            if (waves[0] < ArrowBarrageRules.WAVES
                    && elapsed[0] >= ArrowBarrageRules.INITIAL_DELAY_TICKS
                    + waves[0] * ArrowBarrageRules.WAVE_INTERVAL_TICKS) {
                fireArrowBarrageWave(world, center, player, waves[0]);
                waves[0]++;
            }
            final int lastWaveTick = ArrowBarrageRules.INITIAL_DELAY_TICKS
                    + (ArrowBarrageRules.WAVES - 1) * ArrowBarrageRules.WAVE_INTERVAL_TICKS;
            if (waves[0] >= ArrowBarrageRules.WAVES && elapsed[0] >= lastWaveTick + 2) {
                finishTask(task[0]);
            }
        }, 1L);
        return true;
    }

    private void fireArrowBarrageWave(final World world, final Location center,
                                      final Player player, final int waveIndex) {
        final List<LivingEntity> targets = liveZombiesInArea(world, center,
                ArrowBarrageRules.RADIUS, ArrowBarrageRules.VERTICAL_TOLERANCE);
        for (final LivingEntity target : targets) {
            double damage = ArrowBarrageRules.DAMAGE_PER_WAVE;
            if (ThreadLocalRandom.current().nextDouble() < ArrowBarrageRules.CRIT_CHANCE) {
                damage *= ArrowBarrageRules.CRIT_MULTIPLIER;
            }
            host.damageZombieFromSession(target, player, damage);
            world.spawnParticle(Particle.ENCHANTED_HIT, center(target),
                    6, 0.3, 0.35, 0.3, 0.05);
        }
        final ThreadLocalRandom random = ThreadLocalRandom.current();
        for (int i = 0; i < 12; i++) {
            final double angle = random.nextDouble() * Math.PI * 2.0;
            final double radius = Math.sqrt(random.nextDouble()) * ArrowBarrageRules.RADIUS;
            final double x = center.getX() + Math.cos(angle) * radius;
            final double z = center.getZ() + Math.sin(angle) * radius;
            world.spawnParticle(Particle.END_ROD,
                    new Location(world, x, center.getY() + 4.0, z), 1, 0.04, 0.05, 0.04, 0.01);
            world.spawnParticle(Particle.CRIT,
                    new Location(world, x, center.getY() + 0.2, z), 1, 0.05, 0.02, 0.05, 0.02);
        }
        world.playSound(center, Sound.ENTITY_ARROW_SHOOT, 0.9f, 0.85f + waveIndex * 0.05f);
        world.playSound(center, Sound.ENTITY_ARROW_HIT, 0.45f, 1.2f);
    }

    // ------------------------------------------------------------------
    // Myriad Beam (Yuanliu Z3, mage lane, second-generation structure)
    // ------------------------------------------------------------------

    /**
     * Z3 Myriad Beam: four-second channeled beam. A hero-class target within
     * 8 blocks is pulled toward the beam and hit by five energy bolts (40 to
     * the hero, 25 splash to ordinary zombies); ordinary zombies take 12 per
     * 0.5 s beam pulse plus 8 from each of up to six side laser links.
     *
     * @return true when the channel started
     */
    boolean castMyriadBeam(final Player player, final GamePlayer gp) {
        final GameSession session = host.session();
        final World world = host.activeWorld();
        if (player == null || gp == null || session == null || world == null
                || session.getPhase() != GamePhase.RUNNING || host.cleaningUp()
                || gp.isDowned()) {
            return false;
        }
        final UUID playerId = player.getUniqueId();
        stopMyriadBeam(playerId);
        final NamespacedKey slowKey = nextSlowKey("skill_myriad_beam_slow");
        applySlow(player, slowKey, MyriadBeamRules.SELF_SLOW_SCALAR);
        channelSlowKeys.put(playerId, slowKey);
        final int castRound = session.getRound();
        final int[] elapsed = {0};
        final LivingEntity[] lockedHero = {findNearestHeroTarget(player, world)};
        final BukkitTask[] task = new BukkitTask[1];
        world.playSound(player.getLocation(), Sound.ENTITY_EVOKER_CAST_SPELL, 1.0f, 0.8f);
        host.feedback(player, TextLang.pick(LocalizedText.lang(player),
                "Myriad Beam: channeling for 4s.",
                "万妙之法：引导光束 4 秒。"), NamedTextColor.AQUA);
        task[0] = schedule(() -> {
            elapsed[0]++;
            if (!roundActive(castRound, world) || !player.isOnline()
                    || player.getWorld() != world || gp.isDowned()) {
                stopMyriadBeam(playerId);
                return;
            }
            final Location origin = player.getEyeLocation();
            final Vector direction = origin.getDirection().clone().normalize();
            final Location end = origin.clone().add(direction.clone()
                    .multiply(MyriadBeamRules.BEAM_LENGTH));
            drawMyriadBeam(world, origin, end);
            if (lockedHero[0] == null || !isLive(lockedHero[0])
                    || lockedHero[0].getWorld() != world) {
                lockedHero[0] = findNearestHeroTarget(player, world);
            }
            if (lockedHero[0] != null && isLive(lockedHero[0])) {
                pullHeroTowardBeam(lockedHero[0], origin, direction);
                if (elapsed[0] % MyriadBeamRules.ENERGY_BOLT_INTERVAL_TICKS == 0
                        && elapsed[0] <= MyriadBeamRules.ENERGY_BOLT_INTERVAL_TICKS
                        * MyriadBeamRules.ENERGY_BOLT_COUNT) {
                    fireMyriadEnergyBolt(world, player, lockedHero[0], origin, direction);
                }
            }
            if (elapsed[0] % MyriadBeamRules.NORMAL_PULSE_INTERVAL_TICKS == 0) {
                final List<LivingEntity> beamTargets = normalTargetsInBeam(world, origin, direction);
                for (final LivingEntity target : beamTargets) {
                    host.damageZombieFromSession(target, player,
                            MyriadBeamRules.NORMAL_BEAM_DAMAGE);
                }
                fireMyriadLaserLinks(world, player, origin, direction, beamTargets);
            }
            if (elapsed[0] >= MyriadBeamRules.DURATION_TICKS) {
                stopMyriadBeam(playerId);
            }
        }, 1L);
        channelTasks.put(playerId, task[0]);
        return true;
    }

    private LivingEntity findNearestHeroTarget(final Player player, final World world) {
        if (player == null || world == null) {
            return null;
        }
        final Location eye = player.getEyeLocation();
        double best = MyriadBeamRules.HERO_LOCK_RADIUS * MyriadBeamRules.HERO_LOCK_RADIUS;
        LivingEntity result = null;
        for (final TrackedZombie tracked : host.zombies().values()) {
            final LivingEntity entity = tracked.entity();
            if (!isLive(entity) || entity.getWorld() != world
                    || !MyriadBeamRules.isHeroKind(tracked.kind())) {
                continue;
            }
            final double distance = entity.getLocation().distanceSquared(eye);
            if (distance <= best) {
                best = distance;
                result = entity;
            }
        }
        return result;
    }

    private void pullHeroTowardBeam(final LivingEntity target, final Location origin,
                                    final Vector direction) {
        if (!isLive(target)) {
            return;
        }
        final Location targetCenter = center(target);
        final Location beamPoint = closestPointOnBeam(origin, direction, targetCenter);
        final Vector pull = beamPoint.toVector().subtract(target.getLocation().toVector());
        pull.setY(0.0);
        if (pull.lengthSquared() < 1.0e-6) {
            return;
        }
        if (pull.length() > MyriadBeamRules.HERO_PULL_PER_TICK) {
            pull.normalize().multiply(MyriadBeamRules.HERO_PULL_PER_TICK);
        }
        final Location moved = target.getLocation().clone().add(pull);
        moved.setYaw(target.getLocation().getYaw());
        moved.setPitch(target.getLocation().getPitch());
        target.teleport(moved);
    }

    private void fireMyriadEnergyBolt(final World world, final Player player,
                                      final LivingEntity hero, final Location origin,
                                      final Vector direction) {
        final Location impact = center(hero);
        final Location beamPoint = closestPointOnBeam(origin, direction, impact);
        drawMyriadTrail(world, beamPoint, impact);
        world.spawnParticle(Particle.EXPLOSION, impact, 3, 0.8, 0.35, 0.8, 0.0);
        world.spawnParticle(Particle.FLASH, impact, 1, 0.0, 0.0, 0.0, 0.0);
        world.playSound(impact, Sound.ENTITY_GENERIC_EXPLODE, 0.7f, 1.2f);
        host.damageZombieFromSession(hero, player, MyriadBeamRules.ENERGY_BOLT_HERO_DAMAGE);
        final double radiusSquared = MyriadBeamRules.ENERGY_BOLT_AOE_RADIUS
                * MyriadBeamRules.ENERGY_BOLT_AOE_RADIUS;
        for (final TrackedZombie tracked : new ArrayList<>(host.zombies().values())) {
            final LivingEntity target = tracked.entity();
            if (target == hero || !isLive(target) || target.getWorld() != world
                    || MyriadBeamRules.isHeroKind(tracked.kind())) {
                continue;
            }
            if (target.getLocation().distanceSquared(impact) <= radiusSquared) {
                host.damageZombieFromSession(target, player,
                        MyriadBeamRules.ENERGY_BOLT_NORMAL_DAMAGE);
            }
        }
    }

    private static void drawMyriadBeam(final World world, final Location origin,
                                       final Location end) {
        final Vector delta = end.toVector().subtract(origin.toVector());
        final double length = delta.length();
        if (length < 0.05) {
            return;
        }
        final Vector step = delta.clone().normalize().multiply(0.45);
        final Location point = origin.clone();
        final int count = (int) Math.floor(length / 0.45);
        for (int i = 0; i <= count; i++) {
            point.add(step);
            world.spawnParticle(Particle.DUST_COLOR_TRANSITION, point, 1, 0.0, 0.0, 0.0, 0.0,
                    new Particle.DustTransition(Color.fromRGB(0x5FD8FF),
                            Color.fromRGB(0xB8F3FF), 1.0f));
            if ((i & 1) == 0) {
                world.spawnParticle(Particle.END_ROD, point, 1, 0.02, 0.02, 0.02, 0.01);
            }
        }
    }

    private static void drawMyriadTrail(final World world, final Location from,
                                        final Location to) {
        final Vector delta = to.toVector().subtract(from.toVector());
        final double length = delta.length();
        if (length < 0.05) {
            return;
        }
        final Vector step = delta.clone().normalize().multiply(0.35);
        final Location point = from.clone();
        final int count = (int) Math.floor(length / 0.35);
        for (int i = 0; i <= count; i++) {
            point.add(step);
            world.spawnParticle(Particle.DUST_COLOR_TRANSITION, point, 1, 0.0, 0.0, 0.0, 0.0,
                    new Particle.DustTransition(Color.fromRGB(0x5FD8FF),
                            Color.fromRGB(0xFFFFFF), 0.9f));
            if ((i & 1) == 0) {
                world.spawnParticle(Particle.DRAGON_BREATH, point, 1, 0.02, 0.02, 0.02, 0.01);
            }
        }
        world.spawnParticle(Particle.FIREWORK, to, 12, 0.3, 0.3, 0.3, 0.02);
    }

    private void fireMyriadLaserLinks(final World world, final Player player,
                                      final Location origin, final Vector direction,
                                      final List<LivingEntity> beamTargets) {
        final List<LivingEntity> candidates = new ArrayList<>();
        for (final TrackedZombie tracked : new ArrayList<>(host.zombies().values())) {
            final LivingEntity entity = tracked.entity();
            if (!isLive(entity) || entity.getWorld() != world
                    || MyriadBeamRules.isHeroKind(tracked.kind())
                    || beamTargets.contains(entity)) {
                continue;
            }
            if (distanceToBeam(center(entity), origin, direction) <= MyriadBeamRules.LINK_RANGE) {
                candidates.add(entity);
            }
        }
        candidates.sort((a, b) -> Double.compare(distanceToBeam(center(a), origin, direction),
                distanceToBeam(center(b), origin, direction)));
        final int count = Math.min(MyriadBeamRules.MAX_LINK_TARGETS, candidates.size());
        for (int i = 0; i < count; i++) {
            final LivingEntity target = candidates.get(i);
            final Location from = closestPointOnBeam(origin, direction, center(target));
            drawMyriadTrail(world, from, center(target));
            host.damageZombieFromSession(target, player, MyriadBeamRules.NORMAL_LINK_DAMAGE);
        }
        if (count > 0) {
            world.playSound(origin, Sound.BLOCK_CONDUIT_ACTIVATE, 0.5f, 1.6f);
        }
    }

    private List<LivingEntity> normalTargetsInBeam(final World world, final Location origin,
                                                   final Vector direction) {
        final List<LivingEntity> result = new ArrayList<>();
        for (final TrackedZombie tracked : new ArrayList<>(host.zombies().values())) {
            final LivingEntity entity = tracked.entity();
            if (!isLive(entity) || entity.getWorld() != world
                    || MyriadBeamRules.isHeroKind(tracked.kind())) {
                continue;
            }
            final double distance = distanceToBeam(center(entity), origin, direction);
            if (distance <= MyriadBeamRules.BEAM_WIDTH * 0.5) {
                result.add(entity);
            }
        }
        return result;
    }

    private static double distanceToBeam(final Location point, final Location origin,
                                         final Vector direction) {
        final Vector unit = direction.clone().normalize();
        final Vector relative = point.toVector().subtract(origin.toVector());
        final double t = Math.max(0.0, Math.min(MyriadBeamRules.BEAM_LENGTH,
                relative.dot(unit)));
        final Vector closest = origin.toVector().add(unit.multiply(t));
        return point.toVector().distance(closest);
    }

    private static Location closestPointOnBeam(final Location origin, final Vector direction,
                                               final Location point) {
        final Vector unit = direction.clone().normalize();
        final Vector relative = point.toVector().subtract(origin.toVector());
        final double t = Math.max(0.0, Math.min(MyriadBeamRules.BEAM_LENGTH,
                relative.dot(unit)));
        return origin.clone().add(unit.multiply(t));
    }

    private void stopMyriadBeam(final UUID playerId) {
        final BukkitTask task = channelTasks.remove(playerId);
        if (task != null) {
            finishTask(task);
        }
        final NamespacedKey key = channelSlowKeys.remove(playerId);
        if (key != null) {
            final Player player = Bukkit.getPlayer(playerId);
            if (player != null) {
                removeSlow(player, key);
            }
        }
    }

    private List<LivingEntity> liveZombiesInArea(final World world, final Location center,
                                                 final double radius,
                                                 final double verticalTolerance) {
        final double radiusSquared = radius * radius;
        final List<LivingEntity> result = new ArrayList<>();
        for (final TrackedZombie tracked : new ArrayList<>(host.zombies().values())) {
            final LivingEntity entity = tracked.entity();
            if (!isLive(entity) || entity.getWorld() != world) {
                continue;
            }
            if (entity.getLocation().distanceSquared(center) <= radiusSquared
                    && Math.abs(entity.getLocation().getY() - center.getY())
                    <= verticalTolerance) {
                result.add(entity);
            }
        }
        return result;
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
     * Applies the 8-second full Netherite + Protection IV armor set and returns
     * the cooldown calculated from the pre-cast armor tier / Protection IV tier.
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
        final ArmorBuff buff = new ArmorBuff(playerId, session.getRound(), gp.getArmorTier(),
                snapshotArmor(player), SkillRules.MAGIC_ARMOR_DURATION_TICKS);
        applyMagicArmorSet(player);
        armorBuffs.put(playerId, buff);
        world.spawnParticle(Particle.SOUL_FIRE_FLAME, center(player), 36, 0.65, 0.9, 0.65, 0.025);
        world.spawnParticle(Particle.END_ROD, center(player), 16, 0.45, 0.75, 0.45, 0.015);
        world.playSound(player.getLocation(), Sound.ITEM_ARMOR_EQUIP_NETHERITE, 1.25f, 0.75f);
        world.playSound(player.getLocation(), Sound.BLOCK_RESPAWN_ANCHOR_CHARGE, 0.65f, 1.15f);
        host.feedback(player, TextLang.fmt(LocalizedText.lang(player),
                "Magic Armor: Netherite + Protection IV for 8s (CD {0}s). Right-click melee: throw giant sword (2s CD).",
                "魔铠：下界合金甲 + 保护 IV，持续 8 秒（冷却 {0} 秒）。近战右键：掷出巨剑（2 秒冷却）。",
                cooldown / 1000L), NamedTextColor.DARK_PURPLE);
        buff.task = schedule(() -> tickArmorBuff(buff), 1L);
        return cooldown;
    }

    /**
     * Magic Armor special (not the skill cast itself): right-click while
     * holding a melee weapon hurls the giant sword at the aimed ground point.
     * It has its own 2-second cooldown, independent from the skill cooldown.
     *
     * @return true when the right-click was consumed (thrown, cooling down, or
     *         the stale buff cleanup path ran)
     */
    boolean tryUseGiantSword(final Player player, final GamePlayer gp, final WeaponType weapon) {
        if (player == null || weapon == null || !weapon.isMelee()) {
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
                || gp == null || gp.isDowned()) {
            finishArmorBuff(playerId);
            return false;
        }
        final long now = System.currentTimeMillis();
        final Long readyAt = swordReadyAtMillis.get(playerId);
        if (readyAt != null && now < readyAt) {
            if (player.isOnline()) {
                final long remaining = readyAt - now;
                host.feedback(player, TextLang.fmt(LocalizedText.lang(player),
                        "Giant sword cooldown: {0}s",
                        "巨剑冷却中：{0} 秒",
                        Math.max(1L, (remaining + 999L) / 1000L)), NamedTextColor.YELLOW);
            }
            return true;
        }
        final Location impact = aimedGroundPoint(player,
                SkillRules.MAGIC_ARMOR_SWORD_THROW_RANGE,
                SkillRules.MAGIC_ARMOR_SWORD_MIN_TARGET_DISTANCE);
        swordReadyAtMillis.put(playerId, now + SkillRules.MAGIC_ARMOR_SWORD_COOLDOWN_MILLIS);
        final Location eye = player.getEyeLocation();
        final Location origin = eye.clone().add(eye.getDirection().normalize().multiply(0.75));
        world.playSound(player.getLocation(), Sound.ENTITY_ARROW_SHOOT, 0.9f, 0.55f);
        final int castRound = buff.castRound;
        final int[] elapsed = {0};
        final BukkitTask[] task = new BukkitTask[1];
        task[0] = schedule(() -> {
            elapsed[0]++;
            if (!roundActive(castRound, world) || !armorBuffs.containsKey(playerId)) {
                finishTask(task[0]);
                return;
            }
            final double progress = Math.min(1.0, elapsed[0]
                    / (double) SkillRules.MAGIC_ARMOR_SWORD_THROW_TICKS);
            spawnThrownSword(world, origin, impact, progress);
            if (elapsed[0] >= SkillRules.MAGIC_ARMOR_SWORD_THROW_TICKS) {
                impactGiantSword(player, world, impact);
                finishTask(task[0]);
            }
        }, 1L);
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
    }

    private void finishArmorBuff(final UUID playerId) {
        final ArmorBuff buff = armorBuffs.remove(playerId);
        if (buff == null) {
            return;
        }
        finishTask(buff.task);
        final Player player = Bukkit.getPlayer(playerId);
        if (player == null || !player.isOnline()) {
            return;
        }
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

    private static Location thrownSwordPoint(final Location origin, final Location impact,
                                             final double progress) {
        final double t = Math.max(0.0, Math.min(1.0, progress));
        final Location end = impact.clone().add(0.0, 0.8, 0.0);
        final double x = origin.getX() + (end.getX() - origin.getX()) * t;
        final double z = origin.getZ() + (end.getZ() - origin.getZ()) * t;
        final double y = origin.getY() + (end.getY() - origin.getY()) * t
                + Math.sin(Math.PI * t) * SkillRules.MAGIC_ARMOR_SWORD_ARC_HEIGHT;
        return new Location(impact.getWorld(), x, y, z);
    }

    private static void spawnThrownSword(final World world, final Location origin,
                                         final Location impact, final double progress) {
        final Location at = thrownSwordPoint(origin, impact, progress);
        world.spawnParticle(Particle.ITEM, at, 4, 0.08, 0.08, 0.08, 0.0,
                new ItemStack(Material.NETHERITE_SWORD));
        world.spawnParticle(Particle.END_ROD, at, 3, 0.05, 0.05, 0.05, 0.01);
        world.spawnParticle(Particle.CRIT, at, 2, 0.08, 0.08, 0.08, 0.02);
    }

    private void impactGiantSword(final Player player, final World world,
                                  final Location impact) {
        final Location ground = impact.clone().add(0.0, 0.8, 0.0);
        world.spawnParticle(Particle.SWEEP_ATTACK, ground, 18, 1.9, 0.35, 1.9, 0.0);
        world.spawnParticle(Particle.EXPLOSION, ground, 2, 1.4, 0.2, 1.4, 0.0);
        world.playSound(ground, Sound.ENTITY_IRON_GOLEM_ATTACK, 1.15f, 0.72f);
        world.playSound(ground, Sound.ITEM_TRIDENT_THUNDER, 0.65f, 1.5f);
        final double radius = SkillRules.MAGIC_ARMOR_SWORD_RADIUS;
        final double radiusSquared = radius * radius;
        int hits = 0;
        for (final TrackedZombie tracked : new ArrayList<>(host.zombies().values())) {
            final LivingEntity target = tracked.entity();
            if (!isLive(target) || target.getWorld() != world
                    || target.getLocation().distanceSquared(impact) > radiusSquared) {
                continue;
            }
            host.damageZombieFromSession(target, player,
                    SkillRules.MAGIC_ARMOR_SWORD_DAMAGE,
                    SkillRules.MAGIC_ARMOR_SWORD_DAMAGE);
            hits++;
        }
        if (hits > 0) {
            host.feedback(player, TextLang.fmt(LocalizedText.lang(player),
                    "Giant sword: {0} targets hit for 100 armor-ignoring damage.",
                    "巨剑：命中 {0} 个目标，造成 100 点无视护甲伤害。", hits), NamedTextColor.GOLD);
        }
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
        swordReadyAtMillis.clear();
        iceParticleTick = 0;
        for (final UUID playerId : new ArrayList<>(channelTasks.keySet())) {
            stopMyriadBeam(playerId);
        }
        for (final UUID playerId : new ArrayList<>(channelSlowKeys.keySet())) {
            stopMyriadBeam(playerId);
        }
        for (final UUID playerId : new ArrayList<>(armorBuffs.keySet())) {
            finishArmorBuff(playerId);
        }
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
