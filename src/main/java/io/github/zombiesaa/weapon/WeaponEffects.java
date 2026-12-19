package io.github.zombiesaa.weapon;

import io.github.zombiesaa.game.CombatRules;
import io.github.zombiesaa.game.GamePhase;
import io.github.zombiesaa.game.GamePlayer;
import io.github.zombiesaa.game.GameRules;
import io.github.zombiesaa.game.GameSession;
import io.github.zombiesaa.game.HotbarLayout;
import io.github.zombiesaa.components.M4Runtime;
import io.github.zombiesaa.game.PlayerSnapshot;

import io.github.zombiesaa.WorldManager;
import io.github.zombiesaa.ZombiesAAPlugin;
import io.github.zombiesaa.components.ArmorTier;
import io.github.zombiesaa.components.ComponentType;
import io.github.zombiesaa.components.PerkType;
import io.github.zombiesaa.components.PowerUpType;
import io.github.zombiesaa.components.SkillItemFactory;
import io.github.zombiesaa.components.SkillType;
import io.github.zombiesaa.map.BlockPos;
import io.github.zombiesaa.map.ComponentDefinition;
import io.github.zombiesaa.map.DoorDefinition;
import io.github.zombiesaa.map.MapDefinition;
import io.github.zombiesaa.map.MapLoader;
import io.github.zombiesaa.map.RoundDefinition;
import io.github.zombiesaa.map.SpawnPointDefinition;
import io.github.zombiesaa.map.SpawnPos;
import io.github.zombiesaa.map.WindowDefinition;
import io.github.zombiesaa.weapon.HeldFireCadence;
import io.github.zombiesaa.weapon.WeaponItemFactory;
import io.github.zombiesaa.weapon.WeaponFamily;
import io.github.zombiesaa.weapon.WeaponState;
import io.github.zombiesaa.weapon.WeaponType;
import io.github.zombiesaa.weapon.ShotBehavior;
import io.github.zombiesaa.zombie.ZombieKind;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import net.kyori.adventure.title.Title;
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
import org.bukkit.block.Block;
import org.bukkit.block.data.BlockData;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.AbstractSkeleton;
import org.bukkit.entity.Entity;
import org.bukkit.entity.EntityType;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Mob;
import org.bukkit.entity.Player;
import org.bukkit.entity.Projectile;
import org.bukkit.entity.Zombie;
import org.bukkit.event.Event;
import org.bukkit.event.block.Action;
import org.bukkit.event.entity.EntityDamageByEntityEvent;
import org.bukkit.event.entity.EntityDamageEvent;
import org.bukkit.event.entity.EntityDeathEvent;
import org.bukkit.event.entity.PlayerDeathEvent;
import org.bukkit.event.player.PlayerItemConsumeEvent;
import org.bukkit.event.player.PlayerItemHeldEvent;
import org.bukkit.event.player.PlayerItemDamageEvent;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.event.player.PlayerRespawnEvent;
import org.bukkit.inventory.EntityEquipment;
import org.bukkit.inventory.EquipmentSlot;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.Damageable;
import org.bukkit.persistence.PersistentDataType;
import org.bukkit.potion.PotionEffect;
import org.bukkit.potion.PotionEffectType;
import org.bukkit.projectiles.ProjectileSource;
import org.bukkit.scheduler.BukkitTask;
import org.bukkit.util.RayTraceResult;
import org.bukkit.util.Vector;

import java.io.IOException;
import java.io.InputStream;
import java.time.Duration;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.EnumMap;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.logging.Level;
import io.github.zombiesaa.game.GameRuntimeBase;
import io.github.zombiesaa.hud.HudManager;
import io.github.zombiesaa.hud.PlayerHud;
import io.github.zombiesaa.map.MapRuntime;
import io.github.zombiesaa.weapon.WeaponCombat;
import io.github.zombiesaa.zombie.ZombieManager;

/**
 * Weapon presentation layer: registry of per-family {@link WeaponFx} strategies
 * (one class per gun family in the {@code weapon} package) plus the shared
 * particle-line / cone / ray-trace helpers. Pure side effects -- no combat state.
 */
public abstract class WeaponEffects extends ZombieManager {
    private final Map<WeaponFamily, WeaponFx> familyFx = new EnumMap<>(WeaponFamily.class);

    protected WeaponEffects(final ZombiesAAPlugin plugin, final WorldManager worldManager) {
        super(plugin, worldManager);
        familyFx.put(WeaponFamily.KNIFE, new KnifeFx());
        familyFx.put(WeaponFamily.PISTOL, new PistolFx());
        familyFx.put(WeaponFamily.RIFLE, new RifleFx());
        familyFx.put(WeaponFamily.SHOTGUN, new ShotgunFx());
        familyFx.put(WeaponFamily.FLAMETHROWER, new FlamethrowerFx());
        familyFx.put(WeaponFamily.GOLD_DIGGER, new GoldDiggerFx());
        familyFx.put(WeaponFamily.PUNCHER, new PuncherFx());
        familyFx.put(WeaponFamily.ZAPPER, new ZapperFx());
        familyFx.put(WeaponFamily.RAINBOW_RIFLE, new RainbowRifleFx());
        familyFx.put(WeaponFamily.DOUBLE_BARREL_SHOTGUN, new DoubleBarrelShotgunFx());
    }

    /** The presentation strategy for a weapon form's family, or null for unknown families. */
    protected WeaponFx fx(final WeaponType type) {
        return type == null ? null : familyFx.get(type.getFamily());
    }

    protected void playGunSound(final Player player, final Location eye, final WeaponType type) {
        playGunSound(player, eye, type, 1.0f);
    }

    public void playGunSound(final Player player, final Location eye, final WeaponType type,
                              final float volumeScale) {
        final WeaponFx fx = fx(type);
        if (fx != null) {
            fx.gunSound(player, eye, Math.max(0.0f, volumeScale));
        }
    }

    public void playHitSound(final Player player, final WeaponType type, final boolean critical) {
        final WeaponFx fx = fx(type);
        if (fx != null) {
            fx.hitSound(player, critical);
        }
    }

    public void spawnMuzzleEffect(final Location muzzle, final Vector direction, final WeaponType type) {
        if (activeWorld == null) {
            return;
        }
        final WeaponFx fx = fx(type);
        if (fx == null) {
            return;
        }
        final Location flash = muzzle.clone().add(direction.clone().multiply(0.25));
        fx.muzzle(this, activeWorld, flash);
    }

    protected float reloadPitch(final WeaponType type) {
        final WeaponFx fx = fx(type);
        return fx == null ? 1.30f : fx.reloadPitch();
    }

    public void spawnImpactParticles(final WeaponType type, final Location hit, final boolean entity) {
        if (hit == null || hit.getWorld() == null) {
            return;
        }
        final World world = hit.getWorld();
        final WeaponFx fx = fx(type);
        if (fx == null) {
            return;
        }
        fx.impact(this, world, hit, entity);
        if (entity && fx.damageIndicator()) {
            world.spawnParticle(Particle.DAMAGE_INDICATOR, hit.clone().add(0.0, 0.35, 0.0),
                    2, 0.18, 0.18, 0.18, 0.03);
        }
    }

    public void drawWeaponTracer(final WeaponType type, final Location from, final Location to,
                                  final double spacingHint) {
        if (from == null || to == null || from.getWorld() == null || to.getWorld() != from.getWorld()) {
            return;
        }
        final double spacing = Math.max(0.25, spacingHint);
        final WeaponFx fx = fx(type);
        if (fx != null) {
            fx.tracer(this, from, to, spacing);
        }
    }

    protected static Location jitterLocation(final Location center, final double radius) {
        return center.clone().add(
                (Math.random() - 0.5) * 2.0 * radius,
                (Math.random() - 0.5) * 2.0 * radius,
                (Math.random() - 0.5) * 2.0 * radius);
    }

    protected static Vector randomConeDirection(final Vector aim, final double coneAngleRadians) {
        final double angle = coneAngleRadians * Math.sqrt(Math.random());
        final double roll = Math.random() * Math.PI * 2.0;
        final Vector reference = Math.abs(aim.getY()) > 0.99
                ? new Vector(1.0, 0.0, 0.0) : new Vector(0.0, 1.0, 0.0);
        final Vector right = aim.clone().crossProduct(reference).normalize();
        final Vector up = right.clone().crossProduct(aim).normalize();
        return aim.clone().multiply(Math.cos(angle))
                .add(right.multiply(Math.cos(roll) * Math.sin(angle)))
                .add(up.multiply(Math.sin(roll) * Math.sin(angle)))
                .normalize();
    }

    /** DUST line with a fixed colour (golden placeholder for Gold Digger). */
    protected void drawDustLine(final Location from, final Location to, final double spacing,
                              final Color color, final float size) {
        if (from == null || to == null || from.getWorld() == null || to.getWorld() != from.getWorld()) {
            return;
        }
        final World world = from.getWorld();
        final Vector delta = to.toVector().subtract(from.toVector());
        final double length = delta.length();
        if (length < 0.05) {
            return;
        }
        final Vector step = delta.clone().normalize().multiply(spacing);
        final int count = (int) Math.floor(length / spacing);
        final Location point = from.clone();
        final Particle.DustOptions dust = new Particle.DustOptions(color, size);
        for (int i = 0; i <= count; i++) {
            point.add(step);
            world.spawnParticle(Particle.DUST, point, 1, 0.0, 0.0, 0.0, 0.0, dust);
        }
    }

    /**
     * Rainbow Rifle trail: redstone dust with from→to colour transitions.
     * The palette advances along the line so every point changes hue, giving
     * a color-changing streak without using ENTITY_EFFECT (potion) particles.
     */
    protected void drawRainbowDustLine(final Location from, final Location to, final double spacing) {
        if (from == null || to == null || from.getWorld() == null || to.getWorld() != from.getWorld()) {
            return;
        }
        final World world = from.getWorld();
        final Vector delta = to.toVector().subtract(from.toVector());
        final double length = delta.length();
        if (length < 0.05) {
            return;
        }
        final Vector step = delta.clone().normalize().multiply(spacing);
        final int count = (int) Math.floor(length / spacing);
        final Location point = from.clone();
        for (int i = 0; i <= count; i++) {
            point.add(step);
            final int a = i % RAINBOW_DUST_COLORS.length;
            final int b = (i + 2) % RAINBOW_DUST_COLORS.length;
            world.spawnParticle(Particle.DUST_COLOR_TRANSITION, point, 1, 0.0, 0.0, 0.0, 0.0,
                    new Particle.DustTransition(RAINBOW_DUST_COLORS[a], RAINBOW_DUST_COLORS[b], 1.0f));
        }
    }

    /** A compact burst of fixed-colour DUST (Gold Digger muzzle/impact). */
    protected void spawnDustBurst(final Location at, final Color color, final float size,
                                final int count, final double spread) {
        if (at == null || at.getWorld() == null) {
            return;
        }
        at.getWorld().spawnParticle(Particle.DUST, at, count, spread, spread, spread, 0.0,
                new Particle.DustOptions(color, size));
    }

    /** A compact burst of colour-transition DUST (Rainbow muzzle/impact). */
    protected void spawnRainbowDustBurst(final Location at, final int count, final double spread) {
        if (at == null || at.getWorld() == null) {
            return;
        }
        final World world = at.getWorld();
        for (int i = 0; i < count; i++) {
            final int a = i % RAINBOW_DUST_COLORS.length;
            final int b = (i + 2) % RAINBOW_DUST_COLORS.length;
            world.spawnParticle(Particle.DUST_COLOR_TRANSITION, at, 1, spread, spread, spread, 0.0,
                    new Particle.DustTransition(RAINBOW_DUST_COLORS[a], RAINBOW_DUST_COLORS[b], 1.0f));
        }
    }

    /** Draws any particle (electric sparks, flame, end rods) along a line between two points. */
    public void drawParticleLine(final Location from, final Location to, final double spacing,
                                  final Particle particle) {
        if (from == null || to == null || from.getWorld() == null || to.getWorld() != from.getWorld()) {
            return;
        }
        final World world = from.getWorld();
        final Vector delta = to.toVector().subtract(from.toVector());
        final double length = delta.length();
        if (length < 0.05) {
            return;
        }
        final Vector step = delta.clone().normalize().multiply(spacing);
        final int count = (int) Math.floor(length / spacing);
        final Location point = from.clone();
        for (int i = 0; i <= count; i++) {
            point.add(step);
            world.spawnParticle(particle, point, 1, 0.0, 0.0, 0.0, 0.0);
        }
    }

    /** Every live tracked zombie inside a frontal cone with line of sight, nearest the aim first. */
    public List<ShotgunTarget> findConeTargets(final Location eye, final Vector aim,
                                                final double halfAngleDegrees, final double range,
                                                final boolean pointBlankRelaxed) {
        final double coneCos = Math.cos(Math.toRadians(halfAngleDegrees));
        final List<ShotgunTarget> result = new ArrayList<>();
        for (final TrackedZombie tracked : zombies.values()) {
            final LivingEntity entity = tracked.entity();
            if (!entity.isValid() || entity.isDead() || entity.getHealth() <= 0.0) {
                continue;
            }
            final Location center = entity.getLocation().clone().add(0.0, entity.getHeight() * 0.55, 0.0);
            final Vector to = center.toVector().subtract(eye.toVector());
            final double distance = to.length();
            if (distance < 0.1 || distance > range) {
                continue;
            }
            final Vector toUnit = to.clone().normalize();
            final double dot = aim.dot(toUnit);
            final boolean inCone = dot >= coneCos;
            final boolean pointBlank = pointBlankRelaxed
                    && distance <= SHOTGUN_POINT_BLANK_RADIUS
                    && dot >= SHOTGUN_POINT_BLANK_MIN_DOT;
            if (!inCone && !pointBlank) {
                continue;
            }
            final RayTraceResult blockHit = traceOccludingBlock(eye, toUnit, distance);
            if (blockHit != null && blockHit.getHitPosition() != null) {
                final double blockDistance = blockHit.getHitPosition().distance(eye.toVector());
                if (blockDistance < distance - SHOTGUN_LINE_OF_SIGHT_MARGIN) {
                    continue;
                }
            }
            final double angle = Math.toDegrees(Math.acos(Math.max(-1.0, Math.min(1.0, dot))));
            result.add(new ShotgunTarget(entity, tracked.kind().displayName(), distance, angle, center));
        }
        result.sort((a, b) -> {
            final int byAngle = Double.compare(a.angleDegrees(), b.angleDegrees());
            return byAngle != 0 ? byAngle : Double.compare(a.distance(), b.distance());
        });
        return result;
    }

    /**
     * Resolves one projectile's block and entity ray. For entities behind a
     * wall the block hit shortens the entity ray, so only the nearest valid
     * target in front of the first solid block can be hit. Block-only hits
     * are reported only when the block is farther than 0.3 blocks (same
     * tolerance as the M2 Pistol implementation).
     */
    public PelletTrace tracePellet(final Location eye, final Vector direction) {
        return tracePellet(eye, direction, WEAPON_RANGE);
    }

    /** Same hitscan trace with an explicit maximum range (Flamethrower jet uses its 8-block flame range). */
    public PelletTrace tracePellet(final Location eye, final Vector direction, final double maxRange) {
        return tracePellet(eye, direction, maxRange, WEAPON_HITBOX);
    }

    /**
     * Hitscan trace with an explicit maximum range and entity hitbox radius.
     * Only live tracked zombies are candidates: dead or zero-health entities are
     * filtered out so a pellet can never land on a corpse.
     */
    public PelletTrace tracePellet(final Location eye, final Vector direction, final double maxRange,
                                   final double hitbox) {
        double range = maxRange;
        final RayTraceResult blockHit = traceOccludingBlock(eye, direction, range);
        double blockDistance = -1.0;
        if (blockHit != null && blockHit.getHitPosition() != null) {
            blockDistance = blockHit.getHitPosition().distance(eye.toVector());
            if (blockDistance > 0.3) {
                range = Math.min(range, blockDistance);
            }
        }
        final RayTraceResult entityHit = activeWorld.rayTraceEntities(eye, direction, range,
                hitbox, entity -> entity.isValid() && !entity.isDead()
                        && entity instanceof LivingEntity living && living.getHealth() > 0.0
                        && zombies.containsKey(entity.getUniqueId()));
        Location endpoint = eye.clone().add(direction.clone().multiply(range));
        if (entityHit != null && entityHit.getHitPosition() != null) {
            endpoint = entityHit.getHitPosition().toLocation(activeWorld);
        } else if (blockHit != null && blockHit.getHitPosition() != null && blockDistance > 0.3) {
            endpoint = blockHit.getHitPosition().toLocation(activeWorld);
        }
        return new PelletTrace(entityHit, blockHit, blockDistance, endpoint);
    }

    /**
     * Bullet-blocking rule (2026-12-19 19:38 "枪不应该能被木板半砖阻挡" + newest
     * feedback "子弹允许穿过不完整方块，如楼梯、台阶等，速通玩家用这个穿墙打怪"):
     * wooden planks / slabs (window barricades and sill) and every
     * <b>non-occluding</b> block (stairs, slabs, fences, trapdoors, glass, ...)
     * keep their collision box for movement but no longer terminate a hitscan
     * ray. Full opaque cubes still block the shot.
     */
    private static boolean ignoresBullet(final Material type) {
        if (type == null) {
            return false;
        }
        final String name = type.name();
        return name.endsWith("_PLANKS") || name.endsWith("_SLAB") || !type.isOccluding();
    }

    /**
     * First block hit along {@code direction} that actually stops a bullet.
     * Wooden planks and slabs are skipped: the trace continues just past them
     * (max 12 passes) until a real occluder or {@code maxRange} is reached.
     */
    private RayTraceResult traceOccludingBlock(final Location eye, final Vector direction,
                                                final double maxRange) {
        Location from = eye.clone();
        double travelled = 0.0;
        for (int pass = 0; pass < 12; pass++) {
            final double remaining = maxRange - travelled;
            if (remaining <= 0.05) {
                return null;
            }
            final RayTraceResult hit = activeWorld.rayTraceBlocks(from, direction, remaining,
                    FluidCollisionMode.NEVER, true);
            if (hit == null || hit.getHitPosition() == null || hit.getHitBlock() == null) {
                return null;
            }
            if (!ignoresBullet(hit.getHitBlock().getType())) {
                return hit;
            }
            from = hit.getHitPosition().toLocation(activeWorld).add(direction.clone().multiply(0.02));
            travelled = from.toVector().distance(eye.toVector());
        }
        return null;
    }
}
