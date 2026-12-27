package io.github.zombiesaa.runtime.weapon;

import io.github.zombiesaa.runtime.RuntimeSupport.PelletTrace;
import io.github.zombiesaa.runtime.RuntimeSupport.ShotgunTarget;
import io.github.zombiesaa.runtime.RuntimeSupport.TrackedZombie;
import io.github.zombiesaa.weapon.DoubleBarrelShotgunFx;
import io.github.zombiesaa.weapon.BlowDartFx;
import io.github.zombiesaa.weapon.ElderGunFx;
import io.github.zombiesaa.weapon.FlamethrowerFx;
import io.github.zombiesaa.weapon.GoldDiggerFx;
import io.github.zombiesaa.weapon.KnifeFx;
import io.github.zombiesaa.weapon.PistolFx;
import io.github.zombiesaa.weapon.PuncherFx;
import io.github.zombiesaa.weapon.RainbowRifleFx;
import io.github.zombiesaa.weapon.RifleFx;
import io.github.zombiesaa.weapon.RocketLauncherFx;
import io.github.zombiesaa.weapon.NailGunFx;
import io.github.zombiesaa.weapon.RailGunFx;
import io.github.zombiesaa.weapon.BlackHoleGunFx;
import io.github.zombiesaa.weapon.ShotgunConeRules;
import io.github.zombiesaa.weapon.ShotgunFx;
import io.github.zombiesaa.weapon.ZapperFx;
import io.github.zombiesaa.weapon.ZombieSoakerFx;
import io.github.zombiesaa.core.content.WeaponFamily;
import io.github.zombiesaa.core.content.WeaponType;
import io.github.zombiesaa.core.content.RocketLauncherRules;
import org.bukkit.Color;
import org.bukkit.FluidCollisionMode;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.Particle;
import org.bukkit.World;
import org.bukkit.block.Block;
import org.bukkit.entity.Entity;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Player;
import org.bukkit.util.BoundingBox;
import org.bukkit.util.RayTraceResult;
import org.bukkit.util.Vector;
import java.util.ArrayList;
import java.util.EnumMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import io.github.zombiesaa.weapon.WeaponFx;
import io.github.zombiesaa.weapon.WeaponFxHost;
import static io.github.zombiesaa.runtime.RuntimeSupport.WEAPON_RANGE;
import static io.github.zombiesaa.runtime.RuntimeSupport.WEAPON_HITBOX;
import static io.github.zombiesaa.runtime.RuntimeSupport.SHOTGUN_POINT_BLANK_RADIUS;
import static io.github.zombiesaa.runtime.RuntimeSupport.SHOTGUN_POINT_BLANK_MIN_DOT;
import static io.github.zombiesaa.runtime.RuntimeSupport.SHOTGUN_LINE_OF_SIGHT_MARGIN;
import static io.github.zombiesaa.runtime.RuntimeSupport.RAINBOW_DUST_COLORS;

/**
 * Weapon FX service (R4-04): the former {@code WeaponEffects} instance layer --
 * per-family {@link WeaponFx} strategy registry plus the shared particle-line /
 * ray-trace helpers. Also implements {@link WeaponFxHost} so the Fx strategies
 * can call the shared DUST/particle helpers without importing runtime classes.
 */
public final class WeaponFxService implements WeaponFxHost {

    /** Port to the one live runtime (GameManager); never a state copy. */
    private final WeaponHost host;
    /** Per-family presentation strategies; owned only by this service. */
    private final Map<WeaponFamily, WeaponFx> familyFx = new EnumMap<>(WeaponFamily.class);

    public WeaponFxService(final WeaponHost host) {
        if (host == null) {
            throw new NullPointerException("host");
        }
        this.host = host;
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
        // P7 R7-02: map-only Standard30 Sniper presentation.
        familyFx.put(WeaponFamily.SNIPER, new io.github.zombiesaa.weapon.SniperFx());
        // Weapon-first phase: map-only Standard30 Rocket Launcher presentation.
        familyFx.put(WeaponFamily.ROCKET_LAUNCHER, new RocketLauncherFx());
        // Weapon-first phase: map-only Standard30 Elder Gun presentation.
        familyFx.put(WeaponFamily.ELDER_GUN, new ElderGunFx());
        // Weapon-first phase: map-only Standard30 Zombie Soaker presentation.
        familyFx.put(WeaponFamily.ZOMBIE_SOAKER, new ZombieSoakerFx());
        // Weapon-first phase: map-only Standard30 Blow Dart presentation.
        familyFx.put(WeaponFamily.BLOW_DART, new BlowDartFx());
        // Weapon-first phase: Prison Nail Gun presentation.
        familyFx.put(WeaponFamily.NAIL_GUN, new NailGunFx());
        // Weapon-first phase: Prison Rail Gun presentation.
        familyFx.put(WeaponFamily.RAIL_GUN, new RailGunFx());
        // Weapon-first phase: Prison Black Hole Gun presentation.
        familyFx.put(WeaponFamily.BLACK_HOLE_GUN, new BlackHoleGunFx());
        // Prison Bowler/Baller is a melee family; reuse the melee-no-ranged-FX strategy.
        familyFx.put(WeaponFamily.BOWLER, new PuncherFx());
    }

/** The presentation strategy for a weapon form's family, or null for unknown families. */
    public WeaponFx fx(final WeaponType type) {
        return type == null ? null : familyFx.get(type.getFamily());
    }

    public void playGunSound(final Player player, final Location eye, final WeaponType type) {
        playGunSound(player, eye, type, 1.0f);
    }

    public void playGunSound(final Player player, final Location eye, final WeaponType type,
                              final float volumeScale) {
        final WeaponFx fx = fx(type);
        if (fx != null) {
            fx.gunSound(player, eye, Math.max(0.0f, volumeScale));
        }
    }

    /**
     * Burst-aware gun sound: {@code pitchScale} shifts the family sound so the
     * follow-up rounds of one trigger pull are heard separately (2026-12-20
     * 10:53, see {@link BurstSoundRules}). Families whose capture fixes the
     * burst pitch (Rainbow Rifle) ignore it.
     */
    public void playGunSound(final Player player, final Location eye, final WeaponType type,
                              final float volumeScale, final float pitchScale) {
        final WeaponFx fx = fx(type);
        if (fx != null) {
            fx.gunSound(player, eye, Math.max(0.0f, volumeScale), pitchScale);
        }
    }

    public void playHitSound(final Player player, final WeaponType type, final boolean critical) {
        final WeaponFx fx = fx(type);
        if (fx != null) {
            fx.hitSound(player, critical);
        }
    }

    public void spawnMuzzleEffect(final Location muzzle, final Vector direction, final WeaponType type) {
        if (host.activeWorld() == null) {
            return;
        }
        final WeaponFx fx = fx(type);
        if (fx == null) {
            return;
        }
        final Location flash = muzzle.clone().add(direction.clone().multiply(0.25));
        fx.muzzle(this, host.activeWorld(), flash);
    }

    public float reloadPitch(final WeaponType type) {
        final WeaponFx fx = fx(type);
        return fx == null ? WeaponFx.RELOAD_PITCH : fx.reloadPitch();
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

    /** Presentation-only Rocket Launcher explosion (no vanilla Explosion entity). */
    public void spawnExplosionEffect(final Location center, final WeaponType type) {
        if (host.activeWorld() == null || center == null) {
            return;
        }
        final WeaponFx fx = fx(type);
        if (fx != null) {
            fx.explosion(this, host.activeWorld(), center);
        }
    }

    /** Presentation-only moving Black Hole projectile trail. */
    public void spawnProjectileEffect(final Location at, final WeaponType type) {
        if (host.activeWorld() == null || at == null) {
            return;
        }
        final WeaponFx fx = fx(type);
        if (fx != null) {
            fx.projectile(this, host.activeWorld(), at);
        }
    }

    /** Presentation-only ongoing Black Hole field pulse. */
    public void spawnGravityFieldEffect(final Location center, final WeaponType type) {
        if (host.activeWorld() == null || center == null) {
            return;
        }
        final WeaponFx fx = fx(type);
        if (fx != null) {
            fx.field(this, host.activeWorld(), center);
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

    /** DUST line with a fixed colour (golden placeholder for Gold Digger). */
    public void drawDustLine(final Location from, final Location to, final double spacing,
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
    public void drawRainbowDustLine(final Location from, final Location to, final double spacing) {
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
    public void spawnDustBurst(final Location at, final Color color, final float size,
                                final int count, final double spread) {
        if (at == null || at.getWorld() == null) {
            return;
        }
        at.getWorld().spawnParticle(Particle.DUST, at, count, spread, spread, spread, 0.0,
                new Particle.DustOptions(color, size));
    }

    /** A compact burst of colour-transition DUST (Rainbow muzzle/impact). */
    public void spawnRainbowDustBurst(final Location at, final int count, final double spread) {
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

    /**
     * Every live tracked zombie inside a frontal cone / point-blank blast with
     * line of sight, nearest the aim first.
     *
     * <p><b>2026-12-20 task-44 (shotgun whiffs on a Giant's feet):</b> the old
     * query sampled ONE point per entity at {@code feet + height * 0.55}. A
     * Giant is 12 blocks tall, so that point was ~6.6 blocks above the ground:
     * aiming at its feet / lower body / hips points steeply DOWN while the
     * sample sat far ABOVE the eye, outside the 18° (Shotgun) / 14° (DBSG) cone
     * and beyond point-blank range. The whole bounding box is now tested via
     * {@link ShotgunConeRules}: a direct crosshair-ray / bbox entry gives the
     * exact hit point, otherwise the best-aligned bbox sample (feet … head,
     * across width/depth) inside the cone is used. The same bbox multi-sampling
     * also lets normal-size zombies() be hit at the legs or head, not just at
     * 55 % of their height.</p>
     *
     * <p>The returned {@link ShotgunTarget#center()} is the <b>resolved actual
     * hit point</b> (not the body centre): {@link ShotgunBehavior} draws its
     * tracers and impact particles there, and {@code distance}/{@code angleDegrees}
     * are measured to that point. Line of sight is traced from the eye to each
     * ranked candidate in order (same occluder rules and 0.75-block margin as
     * before); the first visible candidate wins.</p>
     */
    public List<ShotgunTarget> findConeTargets(final Location eye, final Vector aim,
                                                final double halfAngleDegrees, final double range,
                                                final boolean pointBlankRelaxed) {
        final List<ShotgunTarget> result = new ArrayList<>();
        for (final TrackedZombie tracked : host.zombies().values()) {
            addConeTarget(result, tracked.entity(), tracked.kind().displayName(),
                    eye, aim, halfAngleDegrees, range, pointBlankRelaxed);
        }
        // 2026-12-24 regression fix: COUNTDOWN Practice Dummies are not tracked
        // session zombies(), but cone weapons must still be able to hit them.
        for (final LivingEntity extra : host.extraWeaponTargets()) {
            if (extra == null) {
                continue;
            }
            final String name = extra.getName() == null ? "Practice Dummy" : extra.getName();
            addConeTarget(result, extra, name, eye, aim, halfAngleDegrees, range, pointBlankRelaxed);
        }
        result.sort((a, b) -> {
            final int byAngle = Double.compare(a.angleDegrees(), b.angleDegrees());
            return byAngle != 0 ? byAngle : Double.compare(a.distance(), b.distance());
        });
        return result;
    }

    /**
     * Live tracked zombies / practice dummies inside a spherical blast around
     * {@code center}, nearest-first. Uses the closest point of each entity's
     * bounding box for range and its box centre for the line-of-sight check;
     * the same occluding-block trace as bullets applies, so walls stop the
     * explosion while barriers/incomplete blocks do not.
     */
    public List<LivingEntity> findBlastTargets(final Location center, final double radius) {
        final List<LivingEntity> result = new ArrayList<>();
        if (center == null || center.getWorld() == null || !(radius > 0.0)) {
            return result;
        }
        for (final TrackedZombie tracked : host.zombies().values()) {
            addBlastTarget(result, tracked.entity(), center, radius);
        }
        for (final LivingEntity extra : host.extraWeaponTargets()) {
            addBlastTarget(result, extra, center, radius);
        }
        result.sort((a, b) -> Double.compare(blastDistance(center, a), blastDistance(center, b)));
        return result;
    }

    private void addBlastTarget(final List<LivingEntity> result, final LivingEntity entity,
                                final Location center, final double radius) {
        if (entity == null || !isHitscanTarget(entity)) {
            return;
        }
        if (blastDistance(center, entity) > radius) {
            return;
        }
        final BoundingBox box = entity.getBoundingBox();
        final Location targetCenter = box != null
                ? new Location(center.getWorld(),
                        (box.getMinX() + box.getMaxX()) * 0.5,
                        (box.getMinY() + box.getMaxY()) * 0.5,
                        (box.getMinZ() + box.getMaxZ()) * 0.5)
                : entity.getLocation().clone().add(0.0, entity.getHeight() * 0.5, 0.0);
        if (pointVisible(center, targetCenter)) {
            result.add(entity);
        }
    }

    private static double blastDistance(final Location center, final LivingEntity entity) {
        final BoundingBox box = entity.getBoundingBox();
        if (box == null || box.getMaxY() - box.getMinY() <= 1.0e-4) {
            final Location at = entity.getLocation();
            final double dx = at.getX() - center.getX();
            final double dy = at.getY() + entity.getHeight() * 0.5 - center.getY();
            final double dz = at.getZ() - center.getZ();
            return Math.max(0.0, Math.sqrt(dx * dx + dy * dy + dz * dz) - entity.getWidth() * 0.5);
        }
        final double dx = Math.max(Math.max(box.getMinX() - center.getX(), 0.0),
                center.getX() - box.getMaxX());
        final double dy = Math.max(Math.max(box.getMinY() - center.getY(), 0.0),
                center.getY() - box.getMaxY());
        final double dz = Math.max(Math.max(box.getMinZ() - center.getZ(), 0.0),
                center.getZ() - box.getMaxZ());
        return Math.sqrt(dx * dx + dy * dy + dz * dz);
    }

    /**
     * Rocket Launcher circular blast query: live tracked zombies / practice
     * dummies whose bounding-box footprint lies within the horizontal circle
     * of {@code radius} around {@code center} and whose vertical gap from the
     * blast plane is at most {@code verticalTolerance}. Uses the same line of
     * sight trace as the spherical blast above, nearest-first by horizontal
     * gap (the same distance the splash falloff uses).
     */
    public List<LivingEntity> findCircularBlastTargets(final Location center, final double radius,
                                                         final double verticalTolerance) {
        final List<LivingEntity> result = new ArrayList<>();
        if (center == null || center.getWorld() == null || !(radius > 0.0) || !(verticalTolerance >= 0.0)) {
            return result;
        }
        for (final TrackedZombie tracked : host.zombies().values()) {
            addCircularBlastTarget(result, tracked.entity(), center, radius, verticalTolerance);
        }
        for (final LivingEntity extra : host.extraWeaponTargets()) {
            addCircularBlastTarget(result, extra, center, radius, verticalTolerance);
        }
        result.sort((a, b) -> Double.compare(circularBlastDistance(center, a), circularBlastDistance(center, b)));
        return result;
    }

    private void addCircularBlastTarget(final List<LivingEntity> result, final LivingEntity entity,
                                        final Location center, final double radius,
                                        final double verticalTolerance) {
        if (entity == null || !isHitscanTarget(entity)) {
            return;
        }
        if (circularBlastDistance(center, entity) > radius
                || circularBlastVerticalGap(center, entity) > verticalTolerance) {
            return;
        }
        final BoundingBox box = entity.getBoundingBox();
        final Location targetCenter = box != null
                ? new Location(center.getWorld(),
                        (box.getMinX() + box.getMaxX()) * 0.5,
                        (box.getMinY() + box.getMaxY()) * 0.5,
                        (box.getMinZ() + box.getMaxZ()) * 0.5)
                : entity.getLocation().clone().add(0.0, entity.getHeight() * 0.5, 0.0);
        if (pointVisible(center, targetCenter)) {
            result.add(entity);
        }
    }

    /** Horizontal XZ gap between the blast center and the entity's bounding-box footprint. */
    private static double circularBlastDistance(final Location center, final LivingEntity entity) {
        final BoundingBox box = entity.getBoundingBox();
        if (box != null && box.getMaxY() - box.getMinY() > 1.0e-4) {
            return RocketLauncherRules.horizontalGap(center.getX(), center.getZ(),
                    box.getMinX(), box.getMaxX(), box.getMinZ(), box.getMaxZ());
        }
        final Location at = entity.getLocation();
        final double half = Math.max(0.0, entity.getWidth() * 0.5);
        return RocketLauncherRules.horizontalGap(center.getX(), center.getZ(),
                at.getX() - half, at.getX() + half, at.getZ() - half, at.getZ() + half);
    }

    /** Vertical gap between the blast plane and the entity's bounding-box [minY, maxY]. */
    private static double circularBlastVerticalGap(final Location center, final LivingEntity entity) {
        final BoundingBox box = entity.getBoundingBox();
        if (box != null && box.getMaxY() - box.getMinY() > 1.0e-4) {
            return RocketLauncherRules.verticalGap(center.getY(), box.getMinY(), box.getMaxY());
        }
        final double feetY = entity.getLocation().getY();
        return RocketLauncherRules.verticalGap(center.getY(), feetY, feetY + Math.max(0.1, entity.getHeight()));
    }

    private boolean pointVisible(final Location from, final Location target) {
        final Vector to = new Vector(target.getX() - from.getX(),
                target.getY() - from.getY(), target.getZ() - from.getZ());
        final double distance = to.length();
        if (distance < 1.0e-6) {
            return true;
        }
        final Vector unit = to.clone().multiply(1.0 / distance);
        final RayTraceResult blockHit = traceOccludingBlock(from, unit, distance);
        if (blockHit != null && blockHit.getHitPosition() != null) {
            final double blockDistance = blockHit.getHitPosition().distance(from.toVector());
            if (blockDistance < distance - SHOTGUN_LINE_OF_SIGHT_MARGIN) {
                return false;
            }
        }
        return true;
    }

    private void addConeTarget(final List<ShotgunTarget> result, final LivingEntity entity,
                               final String displayName, final Location eye, final Vector aim,
                               final double halfAngleDegrees, final double range,
                               final boolean pointBlankRelaxed) {
        if (entity == null || !entity.isValid() || entity.isDead() || entity.getHealth() <= 0.0) {
            return;
        }
        final List<ShotgunConeRules.ConeHit> ranked = ShotgunConeRules.rankHits(
                eye.getX(), eye.getY(), eye.getZ(),
                aim.getX(), aim.getY(), aim.getZ(),
                halfAngleDegrees, range, pointBlankRelaxed,
                SHOTGUN_POINT_BLANK_RADIUS, SHOTGUN_POINT_BLANK_MIN_DOT,
                entityBox(entity));
        if (ranked.isEmpty()) {
            return;
        }
        final ShotgunConeRules.ConeHit hit = ShotgunConeRules.firstVisible(ranked,
                candidate -> coneHitVisible(eye, candidate));
        if (hit == null) {
            return;
        }
        final Location hitPoint = new Location(entity.getWorld(), hit.x(), hit.y(), hit.z());
        result.add(new ShotgunTarget(entity, displayName,
                hit.distance(), hit.angleDegrees(), hitPoint));
    }

    /**
     * Entity bounding box for the cone query (2026-12-20 task-44). Paper's
     * {@link LivingEntity#getBoundingBox()} already carries the real Giant
     * dimensions (12 x 3.6); the {@code getHeight()/getWidth()} fallback only
     * covers an entity without a usable box.
     */
    private static ShotgunConeRules.EntityBox entityBox(final LivingEntity entity) {
        final BoundingBox box = entity.getBoundingBox();
        if (box != null && box.getMaxY() - box.getMinY() > 1.0e-4) {
            return new ShotgunConeRules.EntityBox(box.getMinX(), box.getMaxX(),
                    box.getMinY(), box.getMaxY(), box.getMinZ(), box.getMaxZ());
        }
        final Location feet = entity.getLocation();
        final double half = Math.max(0.15, entity.getWidth() * 0.5);
        final double height = Math.max(0.1, entity.getHeight());
        return new ShotgunConeRules.EntityBox(feet.getX() - half, feet.getX() + half,
                feet.getY(), feet.getY() + height, feet.getZ() - half, feet.getZ() + half);
    }

    /**
     * Line of sight from the eye to one ranked cone candidate (eye → actual
     * candidate point). Only a real blocking hit closer than
     * {@code distance - SHOTGUN_LINE_OF_SIGHT_MARGIN} hides the target;
     * barriers and incomplete blocks never stop the shared bullet trace.
     */
    private boolean coneHitVisible(final Location eye, final ShotgunConeRules.ConeHit candidate) {
        final Vector to = new Vector(candidate.x() - eye.getX(),
                candidate.y() - eye.getY(), candidate.z() - eye.getZ());
        final double distance = to.length();
        if (distance < 1.0e-6) {
            return true;
        }
        final Vector toUnit = to.clone().multiply(1.0 / distance);
        final RayTraceResult blockHit = traceOccludingBlock(eye, toUnit, distance);
        if (blockHit != null && blockHit.getHitPosition() != null) {
            final double blockDistance = blockHit.getHitPosition().distance(eye.toVector());
            if (blockDistance < distance - SHOTGUN_LINE_OF_SIGHT_MARGIN) {
                return false;
            }
        }
        return true;
    }

    /**
     * Resolves one projectile's block and entity ray. For entities behind a
     * wall the block hit shortens the entity ray, so only the nearest valid
     * target in front of the first blocking block can be hit. Barriers and
     * incomplete blocks are never treated as blocking hits. Block-only hits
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
     * Only live tracked session zombies() and live extra weapon targets (the
     * COUNTDOWN Practice Dummies) are candidates: dead or zero-health entities
     * are filtered out so a pellet can never land on a corpse.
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
        final RayTraceResult entityHit = host.activeWorld().rayTraceEntities(eye, direction, range,
                hitbox, this::isHitscanTarget);
        Location endpoint = eye.clone().add(direction.clone().multiply(range));
        if (entityHit != null && entityHit.getHitPosition() != null) {
            endpoint = entityHit.getHitPosition().toLocation(host.activeWorld());
        } else if (blockHit != null && blockHit.getHitPosition() != null && blockDistance > 0.3) {
            endpoint = blockHit.getHitPosition().toLocation(host.activeWorld());
        }
        return new PelletTrace(entityHit, blockHit, blockDistance, endpoint);
    }

    /**
     * Piercing hitscan trace (Sniper two targets; Elder Gun unlimited): walks
     * the same hitscan ray and returns up to {@code maxTargets} live targets
     * nearest-first. The ray still stops at the first blocking block, so a
     * wall behind the first target ends the penetration. When no entity is hit
     * the returned list is the single plain {@link #tracePellet} result
     * (block-only feedback). The initial capacity is capped because Elder Gun
     * passes {@code Integer.MAX_VALUE}; the loop exits as soon as the ray has
     * no further target.
     */
    public List<PelletTrace> tracePelletPiercing(final Location eye, final Vector direction,
                                                 final double maxRange, final double hitbox,
                                                 final int maxTargets) {
        final int limit = Math.max(1, maxTargets);
        final PelletTrace first = tracePellet(eye, direction, maxRange, hitbox);
        if (first.entityHit() == null || first.entityHit().getHitEntity() == null) {
            return List.of(first);
        }
        final boolean blockStops = first.blockHit() != null && first.blockHit().getHitPosition() != null
                && first.blockDistance() > 0.3;
        final double limitedRange = blockStops ? Math.min(maxRange, first.blockDistance()) : maxRange;
        final List<PelletTrace> result = new ArrayList<>(Math.min(limit, 16));
        final Set<UUID> alreadyHit = new HashSet<>();
        for (int i = 0; i < limit; i++) {
            final RayTraceResult hit = host.activeWorld().rayTraceEntities(eye, direction, limitedRange,
                    hitbox, entity -> isHitscanTarget(entity) && !alreadyHit.contains(entity.getUniqueId()));
            if (hit == null || hit.getHitEntity() == null || hit.getHitPosition() == null) {
                break;
            }
            alreadyHit.add(hit.getHitEntity().getUniqueId());
            result.add(new PelletTrace(hit, first.blockHit(), first.blockDistance(),
                    hit.getHitPosition().toLocation(host.activeWorld())));
        }
        return result.isEmpty() ? List.of(first) : List.copyOf(result);
    }

    /**
     * Hitscan target predicate: live tracked session() zombies(), plus the
     * non-tracked Practice Dummies exposed by {@link WeaponHost#isExtraWeaponTarget(Entity)}
     * (the P4-04 extraction had dropped the old {@code GameManager} override,
     * making the pre-game targets unshootable). Other live mobs are never shot.
     */
    public boolean isHitscanTarget(final Entity entity) {
        return entity != null && entity.isValid() && !entity.isDead()
                && entity instanceof LivingEntity living && living.getHealth() > 0.0
                && (host.zombies().containsKey(entity.getUniqueId())
                    || host.isExtraWeaponTarget(entity));
    }

    /**
     * Blocks a bullet passes through unconditionally: {@link Material#BARRIER},
     * wooden planks / slabs, and every <b>non-occluding</b> block (stairs,
     * slabs, fences, trapdoors, glass, ...). They keep their collision box for
     * movement but never terminate a hitscan ray. Other full occluding cubes
     * still block the shot.
     *
     * <p>2026-12-24 ruling: barrier and incomplete blocks are both
     * shoot-through without exception. This supersedes the earlier
     * barrier/map-door immunity: map doors and barriers also pass bullets
     * when their material is accepted here. Only a material rejected by this
     * predicate stops a shot.</p>
     */
    private static boolean ignoresBullet(final Material type) {
        if (type == null) {
            return false;
        }
        if (type == Material.BARRIER) {
            return true;
        }
        final String name = type.name();
        return name.endsWith("_PLANKS") || name.endsWith("_SLAB") || !type.isOccluding();
    }

    /**
     * First block along {@code direction} that actually stops a bullet.
     * Barriers, planks, slabs and other non-occluding blocks are skipped and
     * the trace continues just past them until a real blocking block or
     * {@code maxRange}. There is no pass-count cap: any thickness of barrier
     * or incomplete blocks is crossed without changing world collision.
     */
    private RayTraceResult traceOccludingBlock(final Location eye, final Vector direction,
                                               final double maxRange) {
        Location from = eye.clone();
        double travelled = 0.0;
        while (true) {
            final double remaining = maxRange - travelled;
            if (remaining <= 0.05) {
                return null;
            }
            final RayTraceResult hit = host.activeWorld().rayTraceBlocks(from, direction, remaining,
                    FluidCollisionMode.NEVER, true);
            if (hit == null || hit.getHitPosition() == null || hit.getHitBlock() == null) {
                return null;
            }
            final Block hitBlock = hit.getHitBlock();
            if (!ignoresBullet(hitBlock.getType())) {
                return hit;
            }
            from = hit.getHitPosition().toLocation(host.activeWorld()).add(direction.clone().multiply(0.02));
            travelled = from.toVector().distance(eye.toVector());
        }
    }
}
